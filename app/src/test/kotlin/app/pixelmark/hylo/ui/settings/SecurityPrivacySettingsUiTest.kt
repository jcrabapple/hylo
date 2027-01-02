package app.pixelmark.hylo.ui.settings

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.prefs.AppLockTimeout
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.security.AndroidBiometricAuthenticator
import app.pixelmark.hylo.security.AppLockAuthenticator
import app.pixelmark.hylo.security.BiometricAuthResult
import app.pixelmark.hylo.security.LocalAppLockAuthenticator
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.security.AppLockShieldScreen
import app.pixelmark.hylo.ui.shell.StudioDeckViewModel
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class SecurityPrivacySettingsUiTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var prefsScope: CoroutineScope
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private val mountedViewModels = mutableListOf<StudioDeckViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dsFile = File(context.filesDir, "security_settings_ui_${System.nanoTime()}.preferences_pb")
        preferencesRepository = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(scope = prefsScope, produceFile = { dsFile }),
        )
    }

    @After
    fun tearDown() {
        mountedViewModels.forEach { it.viewModelScope.cancel() }
        prefsScope.cancel()
        database.close()
    }

    @Test
    fun securityPrivacyRowOpensSubScreenAndRequiresBiometricConfirmationForAppLockToggle() {
        val fakeAuthenticator = FakeAppLockAuthenticator(
            available = true,
            nextResult = BiometricAuthResult.Cancelled,
        )
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected),
            connectAction = {},
            reconnectAction = {},
            appContext = context,
        ).also { mountedViewModels += it }

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalAppLockAuthenticator provides fakeAuthenticator) {
                HyloExpressiveTheme(darkTheme = true) {
                    AppSettingsScreen(
                        userPreferences = state.preferences,
                        onBack = {},
                        onOpenAppearanceSheet = {},
                        onAppModeChange = {},
                        onChatSettingsAction = {},
                        onNotificationSettingsAction = {},
                        onSystemReliabilityAction = {},
                        onSecurityPrivacySettingsAction = viewModel::applySecurityPrivacySettingsAction,
                        activeSubScreen = state.settingsSubScreen,
                        onSelectSubScreen = viewModel::selectSettingsSubScreen,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        // Scroll to Security & Privacy row in App Settings and open it
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_SECURITY_PRIVACY_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_SECURITY_PRIVACY_ROW)
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        // Verify Security & Privacy sub-screen controls & lock screen preview card
        composeTestRule.onNodeWithTag(HostControlTestTags.SECURITY_PRIVACY_SCREEN).assertIsDisplayed()
        composeTestRule.onNodeWithText("Security & Privacy").assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.SECURITY_APP_LOCK_SWITCH).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.SECURITY_HIDE_RECENTS_SWITCH).assertIsDisplayed()

        // Cancel biometric prompt -> App Lock remains false
        composeTestRule.onNodeWithTag(HostControlTestTags.SECURITY_APP_LOCK_SWITCH).performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, fakeAuthenticator.authenticateCallCount)
        assertFalse(runBlocking { preferencesRepository.preferences.first().appLockEnabled })

        // Approve biometric prompt -> App Lock becomes true
        fakeAuthenticator.nextResult = BiometricAuthResult.Success
        composeTestRule.onNodeWithTag(HostControlTestTags.SECURITY_APP_LOCK_SWITCH).performClick()
        waitUntil { runBlocking { preferencesRepository.preferences.first().appLockEnabled } }
        assertTrue(runBlocking { preferencesRepository.preferences.first().appLockEnabled })

        // Cancel biometric prompt when disabling -> App Lock remains true
        fakeAuthenticator.nextResult = BiometricAuthResult.Cancelled
        composeTestRule.onNodeWithTag(HostControlTestTags.SECURITY_APP_LOCK_SWITCH).performClick()
        composeTestRule.waitForIdle()
        assertTrue(runBlocking { preferencesRepository.preferences.first().appLockEnabled })

        // Approve biometric prompt when disabling -> App Lock becomes false
        fakeAuthenticator.nextResult = BiometricAuthResult.Success
        composeTestRule.onNodeWithTag(HostControlTestTags.SECURITY_APP_LOCK_SWITCH).performClick()
        waitUntil { runBlocking { !preferencesRepository.preferences.first().appLockEnabled } }
        assertFalse(runBlocking { preferencesRepository.preferences.first().appLockEnabled })

        // Timeout chip selection persists
        composeTestRule.onNodeWithTag("${HostControlTestTags.SECURITY_LOCK_TIMEOUT_PREFIX}${AppLockTimeout.FIVE_MINUTES.name}")
            .performClick()
        waitUntil { runBlocking { preferencesRepository.preferences.first().appLockTimeout == AppLockTimeout.FIVE_MINUTES } }
        assertEquals(AppLockTimeout.FIVE_MINUTES, runBlocking { preferencesRepository.preferences.first().appLockTimeout })

        // Hide from Recents switch persists
        composeTestRule.onNodeWithTag(HostControlTestTags.SECURITY_HIDE_RECENTS_SWITCH).performClick()
        waitUntil { runBlocking { preferencesRepository.preferences.first().hideFromRecentsEnabled } }
        assertTrue(runBlocking { preferencesRepository.preferences.first().hideFromRecentsEnabled })

        // Lock screen preview card is visible
        composeTestRule.onNodeWithTag(HostControlTestTags.SECURITY_PRIVACY_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.SECURITY_LOCK_PREVIEW_CARD))
        composeTestRule.onNodeWithTag(HostControlTestTags.SECURITY_LOCK_PREVIEW_CARD).assertIsDisplayed()
        composeTestRule.onNodeWithText("Hylo is locked").assertIsDisplayed()
    }

    @Test
    fun appLockToggle_whenNoDeviceScreenLockSet_showsClearMessageAndStaysDisabled() {
        val fakeAuthenticator = FakeAppLockAuthenticator(
            available = false,
            nextResult = BiometricAuthResult.Unavailable(AndroidBiometricAuthenticator.NO_SCREEN_LOCK_MESSAGE),
        )
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected),
            connectAction = {},
            reconnectAction = {},
            appContext = context,
        ).also { mountedViewModels += it }

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalAppLockAuthenticator provides fakeAuthenticator) {
                HyloExpressiveTheme(darkTheme = true) {
                    AppSettingsScreen(
                        userPreferences = state.preferences,
                        onBack = {},
                        onOpenAppearanceSheet = {},
                        onAppModeChange = {},
                        onChatSettingsAction = {},
                        onNotificationSettingsAction = {},
                        onSystemReliabilityAction = {},
                        onSecurityPrivacySettingsAction = viewModel::applySecurityPrivacySettingsAction,
                        initialSubScreen = AppSettingsSubScreen.SECURITY_AND_PRIVACY,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.SECURITY_APP_LOCK_SWITCH).performClick()
        composeTestRule.waitForIdle()

        assertEquals(0, fakeAuthenticator.authenticateCallCount)
        assertFalse(runBlocking { preferencesRepository.preferences.first().appLockEnabled })
        composeTestRule.onNodeWithText(AndroidBiometricAuthenticator.NO_SCREEN_LOCK_MESSAGE).assertIsDisplayed()
    }

    @Test
    fun appLockShieldScreen_unlocksOnBiometricSuccess() {
        val fakeAuthenticator = FakeAppLockAuthenticator(
            available = true,
            nextResult = BiometricAuthResult.Success,
        )
        var unlocked = false

        composeTestRule.setContent {
            CompositionLocalProvider(LocalAppLockAuthenticator provides fakeAuthenticator) {
                HyloExpressiveTheme(darkTheme = true) {
                    AppLockShieldScreen(
                        onUnlocked = { unlocked = true },
                        autoTriggerPrompt = false,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_LOCK_SHIELD_SCREEN).assertIsDisplayed()
        composeTestRule.onNodeWithText("Hylo is locked").assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_LOCK_UNLOCK_BUTTON).performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, fakeAuthenticator.authenticateCallCount)
        assertTrue(unlocked)
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(25L)
        }
        throw AssertionError("Timed out waiting for condition")
    }

    private class FakeAppLockAuthenticator(
        private val available: Boolean,
        var nextResult: BiometricAuthResult,
    ) : AppLockAuthenticator {
        var authenticateCallCount: Int = 0
            private set

        override fun canAuthenticate(context: Context): Boolean = available

        override fun authenticate(
            context: Context,
            title: String,
            subtitle: String,
            onResult: (BiometricAuthResult) -> Unit,
        ) {
            authenticateCallCount += 1
            onResult(nextResult)
        }
    }
}
