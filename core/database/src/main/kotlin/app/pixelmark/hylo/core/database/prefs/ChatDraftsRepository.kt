package app.pixelmark.hylo.core.database.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import app.pixelmark.hylo.core.database.di.ChatDraftsDataStore
import app.pixelmark.hylo.core.protocol.CanonicalAttachment
import app.pixelmark.hylo.core.protocol.HyloJson
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Process-death-safe draft attachment metadata. Intentionally excludes raw external `content://`
 * URIs whose read permissions expire across process restarts.
 */
@Serializable
data class PersistedDraftAttachment(
    val localId: String,
    val displayName: String,
    val mime: String,
    val cachedLocalFilePath: String? = null,
    val remoteAttachment: CanonicalAttachment? = null,
    val isFileAttachment: Boolean = false,
    val sizeBytes: Long? = null,
    val fileRefText: String? = null,
) {
    val isEligibleForPersistence: Boolean
        get() = remoteAttachment != null ||
            !fileRefText.isNullOrBlank() ||
            !cachedLocalFilePath.isNullOrBlank()
}

@Serializable
data class PersistedChatDraft(
    val text: String = "",
    val attachments: List<PersistedDraftAttachment> = emptyList(),
    val updatedAtEpochMs: Long = 0L,
)

/**
 * Dedicated DataStore repository for per-chat unsent drafts so debounced typing never triggers
 * `UserPreferences` emissions or root shell recomposition.
 */
@Singleton
class ChatDraftsRepository @Inject constructor(
    @param:ChatDraftsDataStore private val dataStore: DataStore<Preferences>,
) {
    val drafts: Flow<Map<String, PersistedChatDraft>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> decodeDrafts(prefs[KEY_CHAT_DRAFTS_JSON]) }

    suspend fun getDraft(
        machineId: String,
        profileName: String,
        sessionId: String,
        alternateSessionId: String? = null,
    ): PersistedChatDraft? {
        if (machineId.isBlank() || sessionId.isBlank()) return null
        val snapshot = drafts.first()
        val primaryKey = draftKey(machineId, profileName, sessionId)
        snapshot[primaryKey]?.let { return it }
        val alt = alternateSessionId?.trim()?.takeIf { it.isNotEmpty() && it != sessionId.trim() }
        return alt?.let { snapshot[draftKey(machineId, profileName, it)] }
    }

    suspend fun saveDraft(
        machineId: String,
        profileName: String,
        sessionId: String,
        text: String,
        attachments: List<PersistedDraftAttachment> = emptyList(),
        updatedAtEpochMs: Long = System.currentTimeMillis(),
    ) {
        if (machineId.isBlank() || sessionId.isBlank()) return
        val key = draftKey(machineId, profileName, sessionId)
        val clampedText = truncateUtf8Bytes(text, MAX_DRAFT_BYTES)
        val eligibleAttachments = attachments.filter { it.isEligibleForPersistence }

        dataStore.edit { prefs ->
            val updated = LinkedHashMap(decodeDrafts(prefs[KEY_CHAT_DRAFTS_JSON]))
            updated.remove(key)
            if (clampedText.isNotEmpty() || eligibleAttachments.isNotEmpty()) {
                updated[key] = PersistedChatDraft(
                    text = clampedText,
                    attachments = eligibleAttachments,
                    updatedAtEpochMs = updatedAtEpochMs,
                )
            }
            while (updated.size > MAX_DRAFT_ENTRIES) {
                val oldestKey = updated.keys.firstOrNull() ?: break
                updated.remove(oldestKey)
            }
            if (updated.isEmpty()) {
                prefs.remove(KEY_CHAT_DRAFTS_JSON)
            } else {
                prefs[KEY_CHAT_DRAFTS_JSON] = encodeDrafts(updated)
            }
        }
    }

    suspend fun clearDraft(
        machineId: String,
        profileName: String,
        sessionId: String,
        alternateSessionId: String? = null,
    ) {
        if (machineId.isBlank() || sessionId.isBlank()) return
        val primaryKey = draftKey(machineId, profileName, sessionId)
        val altKey = alternateSessionId
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it != sessionId.trim() }
            ?.let { draftKey(machineId, profileName, it) }

        dataStore.edit { prefs ->
            val updated = LinkedHashMap(decodeDrafts(prefs[KEY_CHAT_DRAFTS_JSON]))
            var changed = updated.remove(primaryKey) != null
            if (altKey != null) {
                changed = (updated.remove(altKey) != null) || changed
            }
            if (changed) {
                if (updated.isEmpty()) {
                    prefs.remove(KEY_CHAT_DRAFTS_JSON)
                } else {
                    prefs[KEY_CHAT_DRAFTS_JSON] = encodeDrafts(updated)
                }
            }
        }
    }

    suspend fun clearDraftsForMachine(machineId: String) {
        val trimmedMachine = machineId.trim()
        if (trimmedMachine.isEmpty()) return
        val prefix = "$trimmedMachine::"
        dataStore.edit { prefs ->
            val updated = LinkedHashMap(decodeDrafts(prefs[KEY_CHAT_DRAFTS_JSON]))
            val beforeSize = updated.size
            updated.keys.removeAll { it.startsWith(prefix) }
            if (updated.size != beforeSize) {
                if (updated.isEmpty()) {
                    prefs.remove(KEY_CHAT_DRAFTS_JSON)
                } else {
                    prefs[KEY_CHAT_DRAFTS_JSON] = encodeDrafts(updated)
                }
            }
        }
    }

    companion object {
        const val MAX_DRAFT_ENTRIES: Int = 50
        const val MAX_DRAFT_BYTES: Int = 16 * 1024

        private val KEY_CHAT_DRAFTS_JSON = stringPreferencesKey("chat_drafts_json")
        private val DRAFTS_SERIALIZER = MapSerializer(
            String.serializer(),
            PersistedChatDraft.serializer(),
        )

        fun normalizeProfile(profileName: String): String =
            profileName.trim().lowercase().ifBlank { "default" }

        fun draftKey(
            machineId: String,
            profileName: String,
            sessionId: String,
        ): String = "${machineId.trim()}::${normalizeProfile(profileName)}::${sessionId.trim()}"

        /**
         * Truncates [text] so its UTF-8 encoding is at most [maxBytes] bytes without splitting
         * surrogate pairs or multi-byte code points.
         */
        fun truncateUtf8Bytes(
            text: String,
            maxBytes: Int = MAX_DRAFT_BYTES,
        ): String {
            if (maxBytes <= 0 || text.isEmpty()) return ""
            if (text.toByteArray(Charsets.UTF_8).size <= maxBytes) return text

            var usedBytes = 0
            var endIndex = 0
            while (endIndex < text.length) {
                val cp = text.codePointAt(endIndex)
                val cpBytes = when {
                    cp <= 0x7F -> 1
                    cp <= 0x7FF -> 2
                    cp <= 0xFFFF -> 3
                    else -> 4
                }
                if (usedBytes + cpBytes > maxBytes) break
                usedBytes += cpBytes
                endIndex += Character.charCount(cp)
            }
            return text.substring(0, endIndex)
        }

        private fun decodeDrafts(raw: String?): Map<String, PersistedChatDraft> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                HyloJson.decodeFromString(DRAFTS_SERIALIZER, raw)
            }.getOrDefault(emptyMap())
        }

        private fun encodeDrafts(map: Map<String, PersistedChatDraft>): String =
            HyloJson.encodeToString(DRAFTS_SERIALIZER, map)
    }
}
