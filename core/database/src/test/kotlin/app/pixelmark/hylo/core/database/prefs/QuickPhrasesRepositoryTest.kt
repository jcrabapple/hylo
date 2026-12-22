package app.pixelmark.hylo.core.database.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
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
class QuickPhrasesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun starterSeed_emitsOnceAndDeletingAllDoesNotReseed() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val file = File(tempFolder.newFolder("qp_seed"), "qp.preferences_pb")
        val ds = PreferenceDataStoreFactory.create(scope = dsScope, produceFile = { file })
        val repo = QuickPhrasesRepository(ds)

        val initial = repo.phrases.first()
        assertEquals(QuickPhrasesRepository.DEFAULT_STARTER_PHRASES.size, initial.size)
        assertTrue(initial.any { it.kind == QuickPhraseKind.INSTRUCTION })
        assertTrue(initial.any { it.kind == QuickPhraseKind.SNIPPET })
        // Pinned items sort before unpinned items
        assertTrue(initial.first().isPinned)

        initial.forEach { repo.deletePhrase(it.id) }
        val afterDeleteAll = repo.phrases.first()
        assertTrue(afterDeleteAll.isEmpty())

        repo.ensureSeeded()
        assertTrue(repo.phrases.first().isEmpty())
    }

    @Test
    fun crudClampingPinAndMove_persistCleanly() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val file = File(tempFolder.newFolder("qp_crud"), "qp.preferences_pb")
        val ds = PreferenceDataStoreFactory.create(scope = dsScope, produceFile = { file })
        val repo = QuickPhrasesRepository(ds)

        // Delete starters so ordering assertions are crystal clear
        repo.phrases.first().forEach { repo.deletePhrase(it.id) }

        val longTitle = "T".repeat(120)
        val hugeEmojiContent = "a".repeat(1_500) + "🔥".repeat(400)
        repo.savePhrase(
            QuickPhrase(
                id = "p-1",
                title = longTitle,
                content = hugeEmojiContent,
                kind = QuickPhraseKind.INSTRUCTION,
                isPinned = false,
            ),
            nowEpochMs = 100L,
        )
        repo.savePhrase(
            QuickPhrase(
                id = "p-2",
                title = "Second snippet",
                content = "Check git diff first",
                kind = QuickPhraseKind.SNIPPET,
                isPinned = false,
            ),
            nowEpochMs = 200L,
        )

        val afterAdd = repo.phrases.first()
        assertEquals(listOf("p-1", "p-2"), afterAdd.map { it.id })
        assertEquals(QuickPhrasesRepository.MAX_PHRASE_TITLE_CHARS, afterAdd[0].title.length)
        assertTrue(
            afterAdd[0].content.toByteArray(Charsets.UTF_8).size <=
                QuickPhrasesRepository.MAX_PHRASE_CONTENT_BYTES,
        )
        assertFalse(Character.isHighSurrogate(afterAdd[0].content.last()))
        assertEquals(QuickPhraseKind.INSTRUCTION, afterAdd[0].kind)
        assertEquals(QuickPhraseKind.SNIPPET, afterAdd[1].kind)

        // Move p-2 up ahead of p-1
        repo.movePhrase("p-2", moveUp = true)
        assertEquals(listOf("p-2", "p-1"), repo.phrases.first().map { it.id })

        // Pin p-1 so it jumps to top
        repo.togglePinned("p-1", nowEpochMs = 300L)
        assertEquals(listOf("p-1", "p-2"), repo.phrases.first().map { it.id })
        assertTrue(repo.phrases.first().first().isPinned)

        // Update p-2
        repo.savePhrase(
            QuickPhrase(
                id = "p-2",
                title = "Updated snippet",
                content = "Updated content",
                kind = QuickPhraseKind.SNIPPET,
                isPinned = false,
            ),
            nowEpochMs = 400L,
        )
        assertEquals("Updated snippet", repo.phrases.first().first { it.id == "p-2" }.title)
    }

    @Test
    fun maxPhrasesCap_evictsOldestUnpinnedFirst() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val file = File(tempFolder.newFolder("qp_cap"), "qp.preferences_pb")
        val ds = PreferenceDataStoreFactory.create(scope = dsScope, produceFile = { file })
        val repo = QuickPhrasesRepository(ds)

        repo.phrases.first().forEach { repo.deletePhrase(it.id) }

        // Entry 1 is oldest overall, but pinned; entry 2 is oldest unpinned and should be evicted.
        repo.savePhrase(
            QuickPhrase(
                id = "item-1",
                title = "Pinned oldest",
                content = "Keep me",
                kind = QuickPhraseKind.INSTRUCTION,
                isPinned = true,
            ),
            nowEpochMs = 1L,
        )
        for (i in 2..QuickPhrasesRepository.MAX_PHRASES + 1) {
            repo.savePhrase(
                QuickPhrase(
                    id = "item-$i",
                    title = "Item $i",
                    content = "Body $i",
                    kind = QuickPhraseKind.SNIPPET,
                    isPinned = false,
                ),
                nowEpochMs = i.toLong(),
            )
        }

        val result = repo.phrases.first()
        assertEquals(QuickPhrasesRepository.MAX_PHRASES, result.size)
        assertTrue(result.any { it.id == "item-1" })
        assertFalse(result.any { it.id == "item-2" })
        assertTrue(result.any { it.id == "item-${QuickPhrasesRepository.MAX_PHRASES + 1}" })
    }
}
