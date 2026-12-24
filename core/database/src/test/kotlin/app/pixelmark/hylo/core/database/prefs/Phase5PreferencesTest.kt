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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class Phase5PreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun phase5Preferences_emitDefaultsAndRoundTripMutationsAndClears() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val dsFile = File(tempFolder.newFolder("datastore_p5"), "phase5_prefs.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { dsFile },
        )
        val repository = HyloPreferencesRepository(dataStore)

        repository.preferences.test {
            val initial = awaitItem()
            assertNull(initial.pinnedTodayBoardId)
            assertNull(initial.pinnedTodayBoardProfile)
            assertNull(initial.cachedLivingBriefJson)
            assertFalse(initial.keepTeammateAlertsLiveEnabled)
            assertTrue(initial.backgroundPeriodicSyncEnabled)

            repository.setPinnedTodayBoard(boardId = " 7f3a09bc ", profileName = " coder ")
            val afterPin = awaitItem()
            assertEquals("7f3a09bc", afterPin.pinnedTodayBoardId)
            assertEquals("coder", afterPin.pinnedTodayBoardProfile)

            val briefJson = """{"title":"Morning Brief","blockId":"7f3a09bc","profileName":"coder","updatedAtEpochMs":1000}"""
            repository.setCachedLivingBriefJson(briefJson)
            assertEquals(briefJson, awaitItem().cachedLivingBriefJson)

            repository.setKeepTeammateAlertsLiveEnabled(true)
            assertTrue(awaitItem().keepTeammateAlertsLiveEnabled)

            repository.setBackgroundPeriodicSyncEnabled(false)
            assertFalse(awaitItem().backgroundPeriodicSyncEnabled)

            repository.clearCachedLivingBriefJson()
            val afterClearCache = awaitItem()
            assertNull(afterClearCache.cachedLivingBriefJson)
            assertEquals("7f3a09bc", afterClearCache.pinnedTodayBoardId)

            repository.setCachedLivingBriefJson(briefJson)
            assertEquals(briefJson, awaitItem().cachedLivingBriefJson)

            repository.clearPinnedTodayBoard()
            val afterClearToday = awaitItem()
            assertNull(afterClearToday.pinnedTodayBoardId)
            assertNull(afterClearToday.pinnedTodayBoardProfile)
            assertNull(afterClearToday.cachedLivingBriefJson)

            repository.toggleStarredModel("anthropic::claude-opus-4-6")
            assertEquals(listOf("anthropic::claude-opus-4-6"), awaitItem().starredModels)
            repository.toggleStarredModel("openrouter::google/gemini-3-pro")
            assertEquals(
                listOf("openrouter::google/gemini-3-pro", "anthropic::claude-opus-4-6"),
                awaitItem().starredModels,
            )
            repository.toggleStarredModel("anthropic::claude-opus-4-6")
            assertEquals(listOf("openrouter::google/gemini-3-pro"), awaitItem().starredModels)

            assertFalse(initial.postConnectionPermissionPromptPending)
            assertFalse(initial.postConnectionPermissionPromptDismissed)

            repository.markPostConnectionPermissionPromptPending()
            val afterPending = awaitItem()
            assertTrue(afterPending.postConnectionPermissionPromptPending)
            assertFalse(afterPending.postConnectionPermissionPromptDismissed)

            repository.clearPostConnectionPermissionPromptPending()
            val afterClearPending = awaitItem()
            assertFalse(afterClearPending.postConnectionPermissionPromptPending)
            assertFalse(afterClearPending.postConnectionPermissionPromptDismissed)

            repository.markPostConnectionPermissionPromptPending()
            assertTrue(awaitItem().postConnectionPermissionPromptPending)

            repository.setPostConnectionPermissionPromptDismissed(true)
            val afterDismiss = awaitItem()
            assertTrue(afterDismiss.postConnectionPermissionPromptDismissed)
            assertFalse(afterDismiss.postConnectionPermissionPromptPending)

            // Dismissal wins: marking pending again is a no-op once dismissed.
            repository.markPostConnectionPermissionPromptPending()
            expectNoEvents()

            cancelAndIgnoreRemainingEvents()
        }
    }
}
