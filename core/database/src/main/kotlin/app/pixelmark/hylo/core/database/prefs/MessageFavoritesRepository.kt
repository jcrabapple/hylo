package app.pixelmark.hylo.core.database.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import app.pixelmark.hylo.core.database.di.MessageFavoritesDataStore
import app.pixelmark.hylo.core.protocol.HyloJson
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class StarredMessageRecord(
    val machineId: String,
    val profileName: String,
    val sessionId: String,
    val sessionTitle: String = "",
    val messageId: String,
    val role: String,
    val excerpt: String,
    val fullMarkdown: String,
    val starredAtMs: Long = 0L,
    val rowId: Long? = null,
)

/**
 * Dedicated DataStore repository for starred messages (`K3`), bounded to [MAX_FAVORITES] via
 * oldest eviction on `starredAtMs` and completely isolated from `UserPreferences`.
 */
@Singleton
class MessageFavoritesRepository @Inject constructor(
    @param:MessageFavoritesDataStore private val dataStore: DataStore<Preferences>,
) {
    val favorites: Flow<List<StarredMessageRecord>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            decodeFavorites(prefs[KEY_MESSAGE_FAVORITES_JSON])
                .sortedByDescending { it.starredAtMs }
        }

    fun observeForMachine(machineId: String): Flow<List<StarredMessageRecord>> {
        val cleanMachine = machineId.trim()
        return favorites.map { list ->
            if (cleanMachine.isEmpty()) emptyList()
            else list.filter { it.machineId == cleanMachine }
        }
    }

    fun observeForSession(
        machineId: String,
        profileName: String,
        sessionId: String,
        alternateSessionId: String? = null,
    ): Flow<List<StarredMessageRecord>> {
        val cleanMachine = machineId.trim()
        val cleanProfile = ChatDraftsRepository.normalizeProfile(profileName)
        val primarySid = sessionId.trim()
        val altSid = alternateSessionId?.trim()?.takeIf { it.isNotEmpty() && it != primarySid }
        return favorites.map { list ->
            if (cleanMachine.isEmpty() || primarySid.isEmpty()) {
                emptyList()
            } else {
                list.filter { record ->
                    record.machineId == cleanMachine &&
                        ChatDraftsRepository.normalizeProfile(record.profileName) == cleanProfile &&
                        (record.sessionId == primarySid || (altSid != null && record.sessionId == altSid))
                }
            }
        }
    }

    suspend fun toggleFavorite(
        record: StarredMessageRecord,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val cleanMachine = record.machineId.trim()
        val cleanProfile = ChatDraftsRepository.normalizeProfile(record.profileName)
        val cleanSession = record.sessionId.trim()
        val cleanMessageId = record.messageId.trim()
        if (cleanMachine.isEmpty() || cleanSession.isEmpty() || cleanMessageId.isEmpty()) {
            return false
        }
        val targetKey = favoriteKey(cleanMachine, cleanProfile, cleanSession, cleanMessageId)
        var added = false
        dataStore.edit { prefs ->
            val current = decodeFavorites(prefs[KEY_MESSAGE_FAVORITES_JSON]).toMutableList()
            val existingIdx = current.indexOfFirst {
                favoriteKey(it.machineId, it.profileName, it.sessionId, it.messageId) == targetKey
            }
            if (existingIdx >= 0) {
                current.removeAt(existingIdx)
                added = false
            } else {
                val clampedMarkdown = ChatDraftsRepository.truncateUtf8Bytes(
                    text = record.fullMarkdown.trim(),
                    maxBytes = MAX_FULL_MARKDOWN_BYTES,
                )
                val cleanExcerpt = sanitizeExcerpt(
                    record.excerpt.ifBlank { record.fullMarkdown },
                )
                current.add(
                    StarredMessageRecord(
                        machineId = cleanMachine,
                        profileName = cleanProfile,
                        sessionId = cleanSession,
                        sessionTitle = record.sessionTitle.trim(),
                        messageId = cleanMessageId,
                        role = record.role.trim().lowercase().ifBlank { "assistant" },
                        excerpt = cleanExcerpt,
                        fullMarkdown = clampedMarkdown,
                        starredAtMs = if (record.starredAtMs > 0L) record.starredAtMs else nowEpochMs,
                        rowId = record.rowId,
                    ),
                )
                added = true
            }
            val bounded = current
                .sortedByDescending { it.starredAtMs }
                .take(MAX_FAVORITES)
            if (bounded.isEmpty()) {
                prefs.remove(KEY_MESSAGE_FAVORITES_JSON)
            } else {
                prefs[KEY_MESSAGE_FAVORITES_JSON] = encodeFavorites(bounded)
            }
        }
        return added
    }

    suspend fun removeFavorite(
        machineId: String,
        profileName: String,
        sessionId: String,
        messageId: String,
    ) {
        val cleanMachine = machineId.trim()
        val cleanProfile = ChatDraftsRepository.normalizeProfile(profileName)
        val cleanSession = sessionId.trim()
        val cleanMessageId = messageId.trim()
        if (cleanMachine.isEmpty() || cleanSession.isEmpty() || cleanMessageId.isEmpty()) return
        val targetKey = favoriteKey(cleanMachine, cleanProfile, cleanSession, cleanMessageId)
        dataStore.edit { prefs ->
            val current = decodeFavorites(prefs[KEY_MESSAGE_FAVORITES_JSON])
            val next = current.filterNot {
                favoriteKey(it.machineId, it.profileName, it.sessionId, it.messageId) == targetKey
            }
            if (next.size != current.size) {
                if (next.isEmpty()) {
                    prefs.remove(KEY_MESSAGE_FAVORITES_JSON)
                } else {
                    prefs[KEY_MESSAGE_FAVORITES_JSON] = encodeFavorites(next)
                }
            }
        }
    }

    suspend fun clearForMachine(machineId: String) {
        val cleanMachine = machineId.trim()
        if (cleanMachine.isEmpty()) return
        dataStore.edit { prefs ->
            val current = decodeFavorites(prefs[KEY_MESSAGE_FAVORITES_JSON])
            val next = current.filterNot { it.machineId == cleanMachine }
            if (next.size != current.size) {
                if (next.isEmpty()) {
                    prefs.remove(KEY_MESSAGE_FAVORITES_JSON)
                } else {
                    prefs[KEY_MESSAGE_FAVORITES_JSON] = encodeFavorites(next)
                }
            }
        }
    }

    suspend fun restoreFavorites(
        imported: List<StarredMessageRecord>,
        replace: Boolean,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Int {
        val sanitized = imported.mapNotNull { record ->
            val cleanMachine = record.machineId.trim()
            val cleanProfile = ChatDraftsRepository.normalizeProfile(record.profileName)
            val cleanSession = record.sessionId.trim()
            val cleanMessageId = record.messageId.trim()
            if (cleanMachine.isEmpty() || cleanSession.isEmpty() || cleanMessageId.isEmpty()) {
                null
            } else {
                val clampedMarkdown = ChatDraftsRepository.truncateUtf8Bytes(
                    text = record.fullMarkdown.trim(),
                    maxBytes = MAX_FULL_MARKDOWN_BYTES,
                )
                val cleanExcerpt = sanitizeExcerpt(
                    record.excerpt.ifBlank { record.fullMarkdown },
                )
                StarredMessageRecord(
                    machineId = cleanMachine,
                    profileName = cleanProfile,
                    sessionId = cleanSession,
                    sessionTitle = record.sessionTitle.trim(),
                    messageId = cleanMessageId,
                    role = record.role.trim().lowercase().ifBlank { "assistant" },
                    excerpt = cleanExcerpt,
                    fullMarkdown = clampedMarkdown,
                    starredAtMs = if (record.starredAtMs > 0L) record.starredAtMs else nowEpochMs,
                    rowId = record.rowId,
                )
            }
        }
        dataStore.edit { prefs ->
            val merged = LinkedHashMap<String, StarredMessageRecord>()
            if (!replace) {
                decodeFavorites(prefs[KEY_MESSAGE_FAVORITES_JSON]).forEach { existing ->
                    merged[favoriteKey(existing.machineId, existing.profileName, existing.sessionId, existing.messageId)] =
                        existing
                }
            }
            sanitized.forEach { record ->
                merged[favoriteKey(record.machineId, record.profileName, record.sessionId, record.messageId)] =
                    record
            }
            val bounded = merged.values
                .sortedByDescending { it.starredAtMs }
                .take(MAX_FAVORITES)
            if (bounded.isEmpty()) {
                prefs.remove(KEY_MESSAGE_FAVORITES_JSON)
            } else {
                prefs[KEY_MESSAGE_FAVORITES_JSON] = encodeFavorites(bounded)
            }
        }
        return sanitized.size
    }

    companion object {
        const val MAX_FAVORITES: Int = 200
        const val MAX_EXCERPT_CHARS: Int = 1_000
        const val MAX_FULL_MARKDOWN_BYTES: Int = 16 * 1024

        private val KEY_MESSAGE_FAVORITES_JSON = stringPreferencesKey("message_favorites_json")
        private val FAVORITES_SERIALIZER = ListSerializer(StarredMessageRecord.serializer())

        // Escape literal '}' for Android ART ICU PatternNative.compileImpl safety.
        internal val BLOCK_DIRECTIVE_REGEX = Regex("::blocks\\{[^\\}]*\\}")
        internal val MEDIA_LINE_REGEX = Regex("(?m)^\\s*MEDIA:.*$")
        internal val LINK_REGEX = Regex("\\[([^\\]]+)\\]\\([^\\)]+\\)")
        internal val HEADING_PREFIX_REGEX = Regex("(?m)^\\s{0,3}#{1,6}\\s+")
        internal val WHITESPACE_REGEX = Regex("\\s+")

        fun favoriteKey(
            machineId: String,
            profileName: String,
            sessionId: String,
            messageId: String,
        ): String = "${machineId.trim()}::${ChatDraftsRepository.normalizeProfile(profileName)}::${sessionId.trim()}::${messageId.trim()}"

        fun sanitizeExcerpt(
            raw: String,
            maxChars: Int = MAX_EXCERPT_CHARS,
        ): String {
            if (raw.isBlank() || maxChars <= 0) return ""
            val cleaned = raw
                .replace(BLOCK_DIRECTIVE_REGEX, " ")
                .replace(MEDIA_LINE_REGEX, " ")
                .replace(LINK_REGEX, "$1")
                .replace(HEADING_PREFIX_REGEX, "")
                .replace("**", "")
                .replace("__", "")
                .replace("~~", "")
                .replace("*", "")
                .replace("`", "")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
            if (cleaned.length <= maxChars) return cleaned
            val end = if (Character.isHighSurrogate(cleaned[maxChars - 1])) {
                maxChars - 1
            } else {
                maxChars
            }
            return cleaned.substring(0, end).trimEnd()
        }

        private fun decodeFavorites(raw: String?): List<StarredMessageRecord> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                HyloJson.decodeFromString(FAVORITES_SERIALIZER, raw)
            }.getOrDefault(emptyList())
        }

        private fun encodeFavorites(list: List<StarredMessageRecord>): String =
            HyloJson.encodeToString(FAVORITES_SERIALIZER, list)
    }
}
