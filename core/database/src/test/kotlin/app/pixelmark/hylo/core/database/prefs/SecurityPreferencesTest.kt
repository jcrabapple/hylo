package app.pixelmark.hylo.core.database.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SecurityPreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun securityPreferences_defaultOffAndRoundTripMutations() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val dsFile = File(tempFolder.newFolder("datastore_security"), "security_prefs.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { dsFile },
        )
        val repository = HyloPreferencesRepository(dataStore)

        repository.preferences.test {
            val initial = awaitItem()
            assertFalse(initial.appLockEnabled)
            assertEquals(AppLockTimeout.ONE_MINUTE, initial.appLockTimeout)
            assertFalse(initial.hideFromRecentsEnabled)

            repository.setAppLockEnabled(true)
            assertTrue(awaitItem().appLockEnabled)

            for (timeout in listOf(
                AppLockTimeout.IMMEDIATELY,
                AppLockTimeout.FIVE_MINUTES,
                AppLockTimeout.FIFTEEN_MINUTES,
                AppLockTimeout.ONE_MINUTE,
            )) {
                repository.setAppLockTimeout(timeout)
                assertEquals(timeout, awaitItem().appLockTimeout)
            }

            repository.setHideFromRecentsEnabled(true)
            assertTrue(awaitItem().hideFromRecentsEnabled)

            repository.setAppLockEnabled(false)
            assertFalse(awaitItem().appLockEnabled)

            repository.setHideFromRecentsEnabled(false)
            assertFalse(awaitItem().hideFromRecentsEnabled)

            cancelAndIgnoreRemainingEvents()
        }
    }
}
