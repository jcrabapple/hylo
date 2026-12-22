package app.pixelmark.hylo.core.database.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import app.pixelmark.hylo.core.protocol.CanonicalAttachment
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class ChatDraftsAndResumePreferencesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newDraftsRepo(scope: TestScope, name: String): ChatDraftsRepository {
        val file = File(tempFolder.newFolder(name), "$name.preferences_pb")
        val ds = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        return ChatDraftsRepository(ds)
    }

    private fun newPrefsRepo(scope: TestScope, name: String): HyloPreferencesRepository {
        val file = File(tempFolder.newFolder(name), "$name.preferences_pb")
        val ds = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        return HyloPreferencesRepository(ds)
    }

    @Test
    fun chatDrafts_saveRestoreIsolateByProfileAliasAndClear() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val repo = newDraftsRepo(dsScope, "drafts_basic")

        repo.saveDraft("m1", "Coder", "s1", "hello coder", updatedAtEpochMs = 100L)
        repo.saveDraft("m1", "default", "s1", "hello default", updatedAtEpochMs = 110L)
        repo.saveDraft("m2", "coder", "s1", "hello m2", updatedAtEpochMs = 120L)

        assertEquals("hello coder", repo.getDraft("m1", "coder", "s1")?.text)
        assertEquals("hello default", repo.getDraft("m1", "default", "s1")?.text)
        assertEquals("hello m2", repo.getDraft("m2", "coder", "s1")?.text)
        assertEquals(
            "hello coder",
            repo.getDraft("m1", "coder", "runtime-s1", alternateSessionId = "s1")?.text,
        )

        repo.clearDraft("m1", "coder", "runtime-s1", alternateSessionId = "s1")
        assertNull(repo.getDraft("m1", "coder", "s1"))
        assertEquals("hello default", repo.getDraft("m1", "default", "s1")?.text)

        repo.clearDraftsForMachine("m1")
        assertNull(repo.getDraft("m1", "default", "s1"))
        assertEquals("hello m2", repo.getDraft("m2", "coder", "s1")?.text)
    }

    @Test
    fun chatDrafts_clampUtf8BytesSafelyWithoutSplittingEmoji() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val repo = newDraftsRepo(dsScope, "drafts_clamp")

        val emoji = "\uD83D\uDE80" // 4 UTF-8 bytes
        val longText = "a".repeat(ChatDraftsRepository.MAX_DRAFT_BYTES - 2) + emoji + "tail"
        repo.saveDraft("m1", "default", "s1", longText, updatedAtEpochMs = 1L)

        val saved = repo.getDraft("m1", "default", "s1")
        assertNotNull(saved)
        val savedBytes = saved!!.text.toByteArray(Charsets.UTF_8)
        assertTrue(savedBytes.size <= ChatDraftsRepository.MAX_DRAFT_BYTES)
        assertFalse(saved.text.endsWith('\uD83D'))
        assertEquals("a".repeat(ChatDraftsRepository.MAX_DRAFT_BYTES - 2), saved.text)
    }

    @Test
    fun chatDrafts_lruEvictsOldestBeyondMaxEntriesAndRefreshesTouchedEntry() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val repo = newDraftsRepo(dsScope, "drafts_lru")

        for (i in 1..ChatDraftsRepository.MAX_DRAFT_ENTRIES) {
            repo.saveDraft("m1", "default", "s$i", "draft $i", updatedAtEpochMs = i.toLong())
        }
        // Touch s1 so s2 becomes the least recently updated entry.
        repo.saveDraft("m1", "default", "s1", "draft 1 refreshed", updatedAtEpochMs = 999L)
        repo.saveDraft("m1", "default", "s51", "draft 51", updatedAtEpochMs = 1000L)

        val all = repo.drafts.first()
        assertEquals(ChatDraftsRepository.MAX_DRAFT_ENTRIES, all.size)
        assertEquals("draft 1 refreshed", repo.getDraft("m1", "default", "s1")?.text)
        assertNull(repo.getDraft("m1", "default", "s2"))
        assertEquals("draft 51", repo.getDraft("m1", "default", "s51")?.text)
    }

    @Test
    fun chatDrafts_filterIneligibleAttachmentsAndDeleteEmptyEntries() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val repo = newDraftsRepo(dsScope, "drafts_attachments")

        val remote = CanonicalAttachment(path = "/tmp/a.png", mime = "image/png")
        repo.saveDraft(
            machineId = "m1",
            profileName = "default",
            sessionId = "s1",
            text = "",
            attachments = listOf(
                PersistedDraftAttachment(localId = "bad", displayName = "bad.jpg", mime = "image/jpeg"),
                PersistedDraftAttachment(
                    localId = "good_remote",
                    displayName = "a.png",
                    mime = "image/png",
                    remoteAttachment = remote,
                ),
                PersistedDraftAttachment(
                    localId = "good_cache",
                    displayName = "cam.jpg",
                    mime = "image/jpeg",
                    cachedLocalFilePath = "/data/cache/cam.jpg",
                ),
            ),
        )

        val saved = repo.getDraft("m1", "default", "s1")
        assertNotNull(saved)
        assertEquals(listOf("good_remote", "good_cache"), saved!!.attachments.map { it.localId })

        repo.saveDraft("m1", "default", "s1", text = "", attachments = emptyList())
        assertNull(repo.getDraft("m1", "default", "s1"))
    }

    @Test
    fun resumePreferences_defaultOnRoundTripAndSelectiveMachineClear() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val repo = newPrefsRepo(dsScope, "resume_prefs")

        repo.preferences.test {
            val initial = awaitItem()
            assertTrue(initial.resumeLastChatEnabled)
            assertFalse(initial.chatBubblesEnabled)
            assertNull(initial.lastActiveSession)

            repo.setChatBubblesEnabled(true)
            assertTrue(awaitItem().chatBubblesEnabled)

            repo.setChatBubblesEnabled(false)
            assertFalse(awaitItem().chatBubblesEnabled)

            repo.setResumeLastChatEnabled(false)
            assertFalse(awaitItem().resumeLastChatEnabled)

            val record = LastActiveSessionRecord(
                machineId = " m1 ",
                profileName = " coder ",
                sessionId = " sess-42 ",
                title = "Fix build",
                model = "claude-sonnet-4-5",
                updatedAtEpochMs = 123_456L,
            )
            repo.setLastActiveSession(record)
            val saved = awaitItem().lastActiveSession
            assertEquals("m1", saved?.machineId)
            assertEquals("coder", saved?.profileName)
            assertEquals("sess-42", saved?.sessionId)
            assertEquals("Fix build", saved?.title)

            repo.clearLastActiveSession(machineId = "m2")
            expectNoEvents()

            repo.clearLastActiveSession(machineId = "m1")
            assertNull(awaitItem().lastActiveSession)

            cancelAndIgnoreRemainingEvents()
        }
    }
}
