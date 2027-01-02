package app.pixelmark.hylo.security

import android.os.Build
import androidx.biometric.BiometricManager
import app.pixelmark.hylo.core.database.prefs.AppLockTimeout
import app.pixelmark.hylo.system.intent.HyloSystemAction
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLockControllerTest {

    @Test
    fun coldStart_withAppLockDisabled_unlocksAndFlushesPendingActionImmediately() {
        var nowMs = 1_000L
        val controller = AppLockController(clockElapsedMs = { nowMs })
        val pendingAction = HyloSystemAction.SelectDestination(TopLevelDestination.ROUTINES)

        // Action arriving before preferences load is deferred until initialization completes.
        assertNull(controller.enqueueOrReturnImmediate(pendingAction))
        assertEquals(1, controller.pendingDeferredActionCountForTest())

        controller.syncPreferences(appLockEnabled = false, appLockTimeout = AppLockTimeout.ONE_MINUTE)

        assertTrue(controller.state.value.isInitialized)
        assertFalse(controller.state.value.isLocked)
        assertEquals(listOf(pendingAction), controller.drainDeferredSystemActions())
        assertEquals(0, controller.pendingDeferredActionCountForTest())
    }

    @Test
    fun coldStart_withAppLockEnabled_locksAndDefersDeepLinksUntilUnlock() {
        var nowMs = 5_000L
        val controller = AppLockController(clockElapsedMs = { nowMs })
        val notificationAction = HyloSystemAction.OpenSession(
            machineId = "m1",
            profileName = "coder",
            sessionId = "s42",
        )
        val shareAction = HyloSystemAction.StartNewChat(
            initialText = "Review this patch",
            requiresConfirmation = true,
        )

        // Notification deep link arrives during cold start.
        assertNull(controller.enqueueOrReturnImmediate(notificationAction))
        assertFalse(controller.enqueueOrReturnImmediateAuthBounce())

        // Preferences load with App Lock enabled -> remains locked and holds queued actions.
        controller.syncPreferences(appLockEnabled = true, appLockTimeout = AppLockTimeout.FIVE_MINUTES)
        assertTrue(controller.state.value.isLocked)
        assertTrue(controller.drainDeferredSystemActions().isEmpty())
        assertFalse(controller.consumeDeferredAuthBounce())

        // Another share intent arrives while locked -> also deferred.
        assertNull(controller.enqueueOrReturnImmediate(shareAction))
        assertEquals(2, controller.pendingDeferredActionCountForTest())

        // Unlock succeeds -> actions flush in FIFO order.
        controller.onUnlockSucceeded()
        assertFalse(controller.state.value.isLocked)
        assertTrue(controller.consumeDeferredAuthBounce())
        assertEquals(listOf(notificationAction, shareAction), controller.drainDeferredSystemActions())
        assertEquals(0, controller.pendingDeferredActionCountForTest())

        // Subsequent intents while unlocked dispatch immediately.
        val immediate = HyloSystemAction.SelectDestination(TopLevelDestination.HOST)
        assertEquals(immediate, controller.enqueueOrReturnImmediate(immediate))
    }

    @Test
    fun backgroundTimeout_staysUnlockedWithinGraceWindowAndLocksAfterExpiration() {
        var nowMs = 10_000L
        val controller = AppLockController(clockElapsedMs = { nowMs })
        controller.syncPreferences(appLockEnabled = true, appLockTimeout = AppLockTimeout.ONE_MINUTE)
        controller.onUnlockSucceeded()
        assertFalse(controller.state.value.isLocked)

        // Brief switch (59s < 60s) -> stays unlocked.
        controller.onAppBackgrounded()
        nowMs += 59_999L
        controller.onAppForegrounded()
        assertFalse(controller.state.value.isLocked)

        // Switch exceeding 1 minute (60s >= 60s) -> re-locks.
        controller.onAppBackgrounded()
        nowMs += 60_000L
        controller.onAppForegrounded()
        assertTrue(controller.state.value.isLocked)
    }

    @Test
    fun backgroundTimeout_immediatelyLocksEvenWithZeroElapsedTime() {
        var nowMs = 20_000L
        val controller = AppLockController(clockElapsedMs = { nowMs })
        controller.syncPreferences(appLockEnabled = true, appLockTimeout = AppLockTimeout.IMMEDIATELY)
        controller.onUnlockSucceeded()
        assertFalse(controller.state.value.isLocked)

        controller.onAppBackgrounded()
        controller.onAppForegrounded()
        assertTrue(controller.state.value.isLocked)
    }

    @Test
    fun backgroundTimeout_fiveAndFifteenMinuteBoundaries() {
        assertFalse(AppLockController.shouldLockAfterBackground(299_999L, AppLockTimeout.FIVE_MINUTES))
        assertTrue(AppLockController.shouldLockAfterBackground(300_000L, AppLockTimeout.FIVE_MINUTES))
        assertFalse(AppLockController.shouldLockAfterBackground(899_999L, AppLockTimeout.FIFTEEN_MINUTES))
        assertTrue(AppLockController.shouldLockAfterBackground(900_000L, AppLockTimeout.FIFTEEN_MINUTES))
    }

    @Test
    fun notificationTapArrivingAfterTimeoutBeforeOnStart_locksAndDefersAction() {
        var nowMs = 100_000L
        val controller = AppLockController(clockElapsedMs = { nowMs })
        controller.syncPreferences(appLockEnabled = true, appLockTimeout = AppLockTimeout.ONE_MINUTE)
        controller.onUnlockSucceeded()

        controller.onAppBackgrounded()
        nowMs += 120_000L

        // onNewIntent arrives before onAppForegrounded(): must still detect timeout and defer!
        val tapAction = HyloSystemAction.OpenSession(
            machineId = "m1",
            profileName = "coder",
            sessionId = "s99",
        )
        assertNull(controller.enqueueOrReturnImmediate(tapAction))
        assertTrue(controller.state.value.isLocked)
        assertEquals(1, controller.pendingDeferredActionCountForTest())

        controller.onUnlockSucceeded()
        assertEquals(listOf(tapAction), controller.drainDeferredSystemActions())
    }

    @Test
    fun authPromptInProgress_doesNotTriggerSpuriousBackgroundLock() {
        var nowMs = 50_000L
        val controller = AppLockController(clockElapsedMs = { nowMs })
        controller.syncPreferences(appLockEnabled = true, appLockTimeout = AppLockTimeout.IMMEDIATELY)
        controller.onUnlockSucceeded()

        // System credential activity briefly stops MainActivity while confirming Settings toggle.
        controller.beginAuthenticationPrompt()
        controller.onAppBackgrounded()
        nowMs += 5_000L
        controller.onAppForegrounded()
        controller.endAuthenticationPrompt()

        assertFalse(controller.state.value.isLocked)
    }

    @Test
    fun biometricAuthenticator_handlesApi29AndApi30PlusAllowedAuthenticators() {
        val api29Auth = AndroidBiometricAuthenticator.allowedAuthenticatorsForSdk(Build.VERSION_CODES.Q)
        assertEquals(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            api29Auth,
        )

        val api30Auth = AndroidBiometricAuthenticator.allowedAuthenticatorsForSdk(Build.VERSION_CODES.R)
        assertTrue((api30Auth and BiometricManager.Authenticators.BIOMETRIC_STRONG) != 0)
        assertTrue((api30Auth and BiometricManager.Authenticators.BIOMETRIC_WEAK) != 0)
        assertTrue((api30Auth and BiometricManager.Authenticators.DEVICE_CREDENTIAL) != 0)

        val prompt29 = AndroidBiometricAuthenticator.buildPromptInfo(
            title = "Unlock Hylo",
            subtitle = "Verify identity",
            sdkInt = Build.VERSION_CODES.Q,
        )
        val prompt34 = AndroidBiometricAuthenticator.buildPromptInfo(
            title = "Unlock Hylo",
            subtitle = "Verify identity",
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
        )
        assertNotNull(prompt29)
        assertNotNull(prompt34)
    }
}
