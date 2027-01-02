package app.pixelmark.hylo.ui.common

import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WindowSecureGuardRootTest {

    @Test
    fun rootRecentsGuard_keepsFlagSecureActiveAfterSecretSheetsOpenAndClose() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        val window = activity.window

        assertEquals(0, WindowSecureGuard.activeCountForTest(window))
        assertFalse(isFlagSecureSet(window))

        // 1. Root Hide-from-Recents / App Lock shield acquires FLAG_SECURE.
        WindowSecureGuard.acquire(window)
        assertEquals(1, WindowSecureGuard.activeCountForTest(window))
        assertTrue(isFlagSecureSet(window))

        // 2. EnvSecretsSubPane and SecretVaultSheet mount and acquire FLAG_SECURE.
        WindowSecureGuard.acquire(window)
        WindowSecureGuard.acquire(window)
        assertEquals(3, WindowSecureGuard.activeCountForTest(window))
        assertTrue(isFlagSecureSet(window))

        // 3. Closing both secret sheets releases their refs but MUST NOT clear root FLAG_SECURE.
        WindowSecureGuard.release(window)
        WindowSecureGuard.release(window)
        assertEquals(1, WindowSecureGuard.activeCountForTest(window))
        assertTrue(isFlagSecureSet(window))

        // 4. Disabling Hide from Recents / unlocking releases final root ref and clears FLAG_SECURE.
        WindowSecureGuard.release(window)
        assertEquals(0, WindowSecureGuard.activeCountForTest(window))
        assertFalse(isFlagSecureSet(window))
    }

    private fun isFlagSecureSet(window: android.view.Window): Boolean =
        (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
}
