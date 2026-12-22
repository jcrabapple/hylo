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
class MessageFavoritesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun toggleScopeIsolationAndClearForMachine_workCleanly() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val file = File(tempFolder.newFolder("fav_iso"), "favorites.preferences_pb")
        val ds = PreferenceDataStoreFactory.create(scope = dsScope, produceFile = { file })
        val repo = MessageFavoritesRepository(ds)

        val r1 = StarredMessageRecord(
            machineId = "m-1",
            profileName = "Default",
            sessionId = "s-1",
            sessionTitle = "First",
            messageId = "fp:assistant:aaaa:0",
            role = "assistant",
            excerpt = "## Heading **bold** [docs](https://example.com) ::blocks{id=\"12345678\"}",
            fullMarkdown = "## Heading **bold** [docs](https://example.com)",
            starredAtMs = 10L,
        )
        val r2 = r1.copy(machineId = "m-1", profileName = "coder", sessionId = "s-2", messageId = "fp:assistant:bbbb:0", starredAtMs = 20L)
        val r3 = r1.copy(machineId = "m-2", profileName = "default", sessionId = "s-1", messageId = "fp:assistant:aaaa:0", starredAtMs = 30L)

        assertTrue(repo.toggleFavorite(r1))
        assertTrue(repo.toggleFavorite(r2))
        assertTrue(repo.toggleFavorite(r3))

        val session1 = repo.observeForSession("m-1", "default", "s-1").first()
        assertEquals(1, session1.size)
        assertEquals("Heading bold docs", session1.first().excerpt)

        val machine1 = repo.observeForMachine("m-1").first()
        assertEquals(2, machine1.size)

        // Toggle off r1
        assertFalse(repo.toggleFavorite(r1))
        assertTrue(repo.observeForSession("m-1", "default", "s-1").first().isEmpty())

        // Re-add r1 and purge machine m-1 only
        assertTrue(repo.toggleFavorite(r1))
        repo.clearForMachine("m-1")
        assertTrue(repo.observeForMachine("m-1").first().isEmpty())
        assertEquals(1, repo.observeForMachine("m-2").first().size)
    }

    @Test
    fun capEvictionAndClamping_enforceBoundsAndUtf8Safety() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val file = File(tempFolder.newFolder("fav_cap"), "favorites.preferences_pb")
        val ds = PreferenceDataStoreFactory.create(scope = dsScope, produceFile = { file })
        val repo = MessageFavoritesRepository(ds)

        val oversizedMd = "x".repeat(15_000) + "🚀".repeat(500)
        val oversizedExcerpt = "e".repeat(1_500)
        repo.toggleFavorite(
            StarredMessageRecord(
                machineId = "m-1",
                profileName = "default",
                sessionId = "s-1",
                messageId = "msg-big",
                role = "assistant",
                excerpt = oversizedExcerpt,
                fullMarkdown = oversizedMd,
                starredAtMs = 1L,
            ),
        )
        val big = repo.favorites.first().first()
        assertEquals(MessageFavoritesRepository.MAX_EXCERPT_CHARS, big.excerpt.length)
        assertTrue(
            big.fullMarkdown.toByteArray(Charsets.UTF_8).size <=
                MessageFavoritesRepository.MAX_FULL_MARKDOWN_BYTES,
        )
        assertFalse(Character.isHighSurrogate(big.fullMarkdown.last()))

        // Insert MAX_FAVORITES more so msg-big (oldest, starredAtMs=1) is evicted.
        for (i in 2..MessageFavoritesRepository.MAX_FAVORITES + 1) {
            repo.toggleFavorite(
                StarredMessageRecord(
                    machineId = "m-1",
                    profileName = "default",
                    sessionId = "s-1",
                    messageId = "msg-$i",
                    role = "assistant",
                    excerpt = "Item $i",
                    fullMarkdown = "Item $i",
                    starredAtMs = i.toLong(),
                ),
            )
        }
        val all = repo.favorites.first()
        assertEquals(MessageFavoritesRepository.MAX_FAVORITES, all.size)
        assertFalse(all.any { it.messageId == "msg-big" })
        assertEquals("msg-${MessageFavoritesRepository.MAX_FAVORITES + 1}", all.first().messageId)
    }

    @Test
    fun regexConstants_compileWithEscapedBracesForAndroidIcuSafety() {
        val candidateFields = (
            MessageFavoritesRepository::class.java.declaredFields.toList() +
                MessageFavoritesRepository.Companion::class.java.declaredFields.toList()
            ).filter { Regex::class.java.isAssignableFrom(it.type) }
        assertTrue(candidateFields.isNotEmpty())
        candidateFields.forEach { field ->
            field.isAccessible = true
            val receiver = if (java.lang.reflect.Modifier.isStatic(field.modifiers)) {
                null
            } else {
                MessageFavoritesRepository.Companion
            }
            val regex = field.get(receiver) as Regex
            // Ensure no unescaped '}' appears outside character classes or quantifiers.
            val pattern = regex.pattern
            var inCharClass = false
            for (i in pattern.indices) {
                val ch = pattern[i]
                val escaped = i > 0 && pattern[i - 1] == '\\'
                if (!escaped && ch == '[') inCharClass = true
                if (!escaped && ch == ']') inCharClass = false
                if (!inCharClass && ch == '}' && !escaped) {
                    val quantifierPrefix = pattern.substring(0, i)
                    assertTrue(
                        "Unescaped '}' in ${field.name}: $pattern",
                        quantifierPrefix.contains('{') && !quantifierPrefix.endsWith("\\{"),
                    )
                }
            }
        }
    }
}
