package app.pixelmark.hylo.core.database.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import app.pixelmark.hylo.core.database.di.QuickPhrasesDataStore
import app.pixelmark.hylo.core.protocol.HyloJson
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
enum class QuickPhraseKind {
    SNIPPET,
    INSTRUCTION,
}

@Serializable
data class QuickPhrase(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val kind: QuickPhraseKind = QuickPhraseKind.SNIPPET,
    val isPinned: Boolean = false,
    val sortOrder: Int = 0,
    val updatedAtEpochMs: Long = 0L,
)

/**
 * Dedicated DataStore repository for lightweight composer snippets and single-turn instruction
 * framing cards, intentionally separated from `UserPreferences` and `RoutineTemplatesRepository`.
 */
@Singleton
class QuickPhrasesRepository @Inject constructor(
    @param:QuickPhrasesDataStore private val dataStore: DataStore<Preferences>,
) {
    val phrases: Flow<List<QuickPhrase>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> resolveSortedPhrases(prefs) }

    suspend fun ensureSeeded() {
        dataStore.edit { prefs ->
            if (prefs[KEY_QUICK_PHRASES_SEEDED] != true && prefs[KEY_QUICK_PHRASES_JSON] == null) {
                prefs[KEY_QUICK_PHRASES_JSON] = encodePhrases(DEFAULT_STARTER_PHRASES)
                prefs[KEY_QUICK_PHRASES_SEEDED] = true
            }
        }
    }

    suspend fun savePhrase(
        phrase: QuickPhrase,
        nowEpochMs: Long = System.currentTimeMillis(),
    ) {
        val cleanTitle = clampTitle(phrase.title)
        val cleanContent = ChatDraftsRepository.truncateUtf8Bytes(
            text = phrase.content.trim(),
            maxBytes = MAX_PHRASE_CONTENT_BYTES,
        )
        if (cleanTitle.isEmpty() || cleanContent.isEmpty()) return
        val cleanId = phrase.id.trim().ifBlank { UUID.randomUUID().toString() }
        val timestamp = if (phrase.updatedAtEpochMs > 0L) phrase.updatedAtEpochMs else nowEpochMs

        dataStore.edit { prefs ->
            val current = resolveMutablePhrases(prefs)
            val existingIdx = current.indexOfFirst { it.id == cleanId }
            if (existingIdx >= 0) {
                val existing = current[existingIdx]
                current[existingIdx] = existing.copy(
                    title = cleanTitle,
                    content = cleanContent,
                    kind = phrase.kind,
                    isPinned = phrase.isPinned,
                    updatedAtEpochMs = timestamp,
                )
            } else {
                val nextOrder = (current.maxOfOrNull { it.sortOrder } ?: -1) + 1
                current.add(
                    QuickPhrase(
                        id = cleanId,
                        title = cleanTitle,
                        content = cleanContent,
                        kind = phrase.kind,
                        isPinned = phrase.isPinned,
                        sortOrder = nextOrder,
                        updatedAtEpochMs = timestamp,
                    ),
                )
            }
            val bounded = evictIfOverLimit(current)
            prefs[KEY_QUICK_PHRASES_JSON] = encodePhrases(bounded)
            prefs[KEY_QUICK_PHRASES_SEEDED] = true
        }
    }

    suspend fun deletePhrase(id: String) {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return
        dataStore.edit { prefs ->
            val current = resolveMutablePhrases(prefs)
            val next = current.filterNot { it.id == cleanId }
            prefs[KEY_QUICK_PHRASES_JSON] = encodePhrases(next)
            prefs[KEY_QUICK_PHRASES_SEEDED] = true
        }
    }

    suspend fun togglePinned(
        id: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ) {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return
        dataStore.edit { prefs ->
            val current = resolveMutablePhrases(prefs)
            val idx = current.indexOfFirst { it.id == cleanId }
            if (idx >= 0) {
                val existing = current[idx]
                current[idx] = existing.copy(
                    isPinned = !existing.isPinned,
                    updatedAtEpochMs = nowEpochMs,
                )
                prefs[KEY_QUICK_PHRASES_JSON] = encodePhrases(current)
                prefs[KEY_QUICK_PHRASES_SEEDED] = true
            }
        }
    }

    suspend fun movePhrase(
        id: String,
        moveUp: Boolean,
    ) {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return
        dataStore.edit { prefs ->
            val current = resolveMutablePhrases(prefs)
            val target = current.firstOrNull { it.id == cleanId } ?: return@edit
            val group = current
                .filter { it.isPinned == target.isPinned }
                .sortedWith(GROUP_COMPARATOR)
                .toMutableList()
            val pos = group.indexOfFirst { it.id == cleanId }
            val swapPos = if (moveUp) pos - 1 else pos + 1
            if (pos < 0 || swapPos !in group.indices) return@edit

            val temp = group[pos]
            group[pos] = group[swapPos]
            group[swapPos] = temp

            val updatedById = group.mapIndexed { index, item ->
                item.id to item.copy(sortOrder = index)
            }.toMap()
            val next = current.map { updatedById[it.id] ?: it }
            prefs[KEY_QUICK_PHRASES_JSON] = encodePhrases(next)
            prefs[KEY_QUICK_PHRASES_SEEDED] = true
        }
    }

    suspend fun restorePhrases(
        imported: List<QuickPhrase>,
        replace: Boolean,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Int {
        val sanitized = imported.mapNotNull { phrase ->
            val cleanTitle = clampTitle(phrase.title)
            val cleanContent = ChatDraftsRepository.truncateUtf8Bytes(
                text = phrase.content.trim(),
                maxBytes = MAX_PHRASE_CONTENT_BYTES,
            )
            if (cleanTitle.isEmpty() || cleanContent.isEmpty()) {
                null
            } else {
                val cleanId = phrase.id.trim().ifBlank { UUID.randomUUID().toString() }
                phrase.copy(
                    id = cleanId,
                    title = cleanTitle,
                    content = cleanContent,
                    updatedAtEpochMs = if (phrase.updatedAtEpochMs > 0L) phrase.updatedAtEpochMs else nowEpochMs,
                )
            }
        }
        dataStore.edit { prefs ->
            val target = if (replace) {
                sanitized.associateBy { it.id }.values.toMutableList()
            } else {
                val merged = LinkedHashMap<String, QuickPhrase>()
                resolveMutablePhrases(prefs).forEach { merged[it.id] = it }
                sanitized.forEach { merged[it.id] = it }
                merged.values.toMutableList()
            }
            val bounded = evictIfOverLimit(target)
            prefs[KEY_QUICK_PHRASES_JSON] = encodePhrases(bounded)
            prefs[KEY_QUICK_PHRASES_SEEDED] = true
        }
        return sanitized.size
    }

    companion object {
        const val MAX_PHRASES: Int = 30
        const val MAX_PHRASE_CONTENT_BYTES: Int = 2 * 1024
        const val MAX_PHRASE_TITLE_CHARS: Int = 60

        private val KEY_QUICK_PHRASES_JSON = stringPreferencesKey("quick_phrases_json")
        private val KEY_QUICK_PHRASES_SEEDED = booleanPreferencesKey("quick_phrases_seeded")
        private val PHRASES_SERIALIZER = ListSerializer(QuickPhrase.serializer())

        private val GROUP_COMPARATOR: Comparator<QuickPhrase> =
            compareBy<QuickPhrase> { it.sortOrder }
                .thenByDescending { it.updatedAtEpochMs }

        private val SORT_COMPARATOR: Comparator<QuickPhrase> =
            compareByDescending<QuickPhrase> { it.isPinned }
                .then(GROUP_COMPARATOR)

        val DEFAULT_STARTER_PHRASES: List<QuickPhrase> = listOf(
            QuickPhrase(
                id = "starter_concise",
                title = "Concise",
                content = "Keep your answer concise, direct, and easy to scan.",
                kind = QuickPhraseKind.INSTRUCTION,
                isPinned = true,
                sortOrder = 0,
            ),
            QuickPhrase(
                id = "starter_cite_sources",
                title = "Cite sources",
                content = "Cite exact file paths, line numbers, or URLs for every factual claim.",
                kind = QuickPhraseKind.INSTRUCTION,
                isPinned = true,
                sortOrder = 1,
            ),
            QuickPhrase(
                id = "starter_code_diff_only",
                title = "Code diff only",
                content = "Respond with only the minimal code diff or patch needed.",
                kind = QuickPhraseKind.INSTRUCTION,
                isPinned = false,
                sortOrder = 2,
            ),
            QuickPhrase(
                id = "starter_summarize_this",
                title = "Summarize this",
                content = "Summarize the key points and action items from the following:\n",
                kind = QuickPhraseKind.SNIPPET,
                isPinned = false,
                sortOrder = 3,
            ),
            QuickPhrase(
                id = "starter_explain_error",
                title = "Explain error",
                content = "Explain what caused this error and give the smallest safe fix:\n",
                kind = QuickPhraseKind.SNIPPET,
                isPinned = false,
                sortOrder = 4,
            ),
        )

        fun clampTitle(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.length <= MAX_PHRASE_TITLE_CHARS) return trimmed
            val end = if (Character.isHighSurrogate(trimmed[MAX_PHRASE_TITLE_CHARS - 1])) {
                MAX_PHRASE_TITLE_CHARS - 1
            } else {
                MAX_PHRASE_TITLE_CHARS
            }
            return trimmed.substring(0, end).trimEnd()
        }

        private fun resolveSortedPhrases(prefs: Preferences): List<QuickPhrase> =
            resolveMutablePhrases(prefs).sortedWith(SORT_COMPARATOR)

        private fun resolveMutablePhrases(prefs: Preferences): MutableList<QuickPhrase> {
            val raw = prefs[KEY_QUICK_PHRASES_JSON]
            return if (prefs[KEY_QUICK_PHRASES_SEEDED] != true && raw == null) {
                DEFAULT_STARTER_PHRASES.toMutableList()
            } else {
                decodePhrases(raw).toMutableList()
            }
        }

        private fun evictIfOverLimit(phrases: MutableList<QuickPhrase>): List<QuickPhrase> {
            while (phrases.size > MAX_PHRASES) {
                val oldestUnpinned = phrases
                    .filterNot { it.isPinned }
                    .minByOrNull { it.updatedAtEpochMs }
                val victim = oldestUnpinned ?: phrases.minByOrNull { it.updatedAtEpochMs } ?: break
                phrases.remove(victim)
            }
            return phrases
        }

        private fun decodePhrases(raw: String?): List<QuickPhrase> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                HyloJson.decodeFromString(PHRASES_SERIALIZER, raw)
            }.getOrDefault(emptyList())
        }

        private fun encodePhrases(list: List<QuickPhrase>): String =
            HyloJson.encodeToString(PHRASES_SERIALIZER, list)
    }
}
