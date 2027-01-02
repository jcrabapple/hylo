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
import app.pixelmark.hylo.core.database.di.RoutineTemplatesDataStore
import app.pixelmark.hylo.core.protocol.HyloJson
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class SavedRoutineVariable(
    val name: String,
    val label: String,
    val defaultValue: String = "",
    val required: Boolean = true,
)

@Serializable
data class SavedRoutineTemplate(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val promptTemplate: String,
    val defaultProfileName: String = "default",
    val variables: List<SavedRoutineVariable> = emptyList(),
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
)

/**
 * Global (cross-host) DataStore repository for user-saved manual routine templates with
 * fill-in-the-blank variables, bounded to [MAX_TEMPLATES] via LRU eviction on `updatedAtEpochMs`.
 */
@Singleton
class RoutineTemplatesRepository @Inject constructor(
    @param:RoutineTemplatesDataStore private val dataStore: DataStore<Preferences>,
) {
    val templates: Flow<List<SavedRoutineTemplate>> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            decodeTemplates(prefs[KEY_ROUTINE_TEMPLATES_JSON])
                .sortedByDescending { it.updatedAtEpochMs }
        }

    suspend fun saveTemplate(
        template: SavedRoutineTemplate,
        nowEpochMs: Long = System.currentTimeMillis(),
    ) {
        val cleanName = template.name.trim()
        val cleanPrompt = template.promptTemplate.trim()
        if (cleanName.isEmpty() || cleanPrompt.isEmpty()) return
        val cleanId = template.id.trim().ifBlank { UUID.randomUUID().toString() }
        val cleanProfile = template.defaultProfileName.trim().ifBlank { "default" }
        dataStore.edit { prefs ->
            val current = decodeTemplates(prefs[KEY_ROUTINE_TEMPLATES_JSON]).toMutableList()
            val existingIdx = current.indexOfFirst { it.id == cleanId }
            val createdAt = if (existingIdx >= 0 && current[existingIdx].createdAtEpochMs > 0L) {
                current[existingIdx].createdAtEpochMs
            } else if (template.createdAtEpochMs > 0L) {
                template.createdAtEpochMs
            } else {
                nowEpochMs
            }
            val updatedEntry = template.copy(
                id = cleanId,
                name = cleanName,
                promptTemplate = cleanPrompt,
                defaultProfileName = cleanProfile,
                createdAtEpochMs = createdAt,
                updatedAtEpochMs = if (template.updatedAtEpochMs > 0L) template.updatedAtEpochMs else nowEpochMs,
            )
            if (existingIdx >= 0) {
                current.removeAt(existingIdx)
            }
            current.add(updatedEntry)
            val bounded = current
                .sortedByDescending { it.updatedAtEpochMs }
                .take(MAX_TEMPLATES)
            prefs[KEY_ROUTINE_TEMPLATES_JSON] = encodeTemplates(bounded)
        }
    }

    suspend fun deleteTemplate(id: String) {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return
        dataStore.edit { prefs ->
            val current = decodeTemplates(prefs[KEY_ROUTINE_TEMPLATES_JSON])
            val next = current.filterNot { it.id == cleanId }
            if (next.size != current.size) {
                if (next.isEmpty()) {
                    prefs.remove(KEY_ROUTINE_TEMPLATES_JSON)
                } else {
                    prefs[KEY_ROUTINE_TEMPLATES_JSON] = encodeTemplates(next)
                }
            }
        }
    }

    suspend fun restoreTemplates(
        imported: List<SavedRoutineTemplate>,
        replace: Boolean,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Int {
        val sanitized = imported.mapNotNull { template ->
            val cleanName = template.name.trim()
            val cleanPrompt = template.promptTemplate.trim()
            if (cleanName.isEmpty() || cleanPrompt.isEmpty()) {
                null
            } else {
                val cleanId = template.id.trim().ifBlank { UUID.randomUUID().toString() }
                val cleanProfile = template.defaultProfileName.trim().ifBlank { "default" }
                val createdAt = if (template.createdAtEpochMs > 0L) template.createdAtEpochMs else nowEpochMs
                val updatedAt = if (template.updatedAtEpochMs > 0L) template.updatedAtEpochMs else nowEpochMs
                template.copy(
                    id = cleanId,
                    name = cleanName,
                    promptTemplate = cleanPrompt,
                    defaultProfileName = cleanProfile,
                    createdAtEpochMs = createdAt,
                    updatedAtEpochMs = updatedAt,
                )
            }
        }
        dataStore.edit { prefs ->
            val merged = LinkedHashMap<String, SavedRoutineTemplate>()
            if (!replace) {
                decodeTemplates(prefs[KEY_ROUTINE_TEMPLATES_JSON]).forEach { existing ->
                    merged[existing.id] = existing
                }
            }
            sanitized.forEach { template ->
                merged[template.id] = template
            }
            val bounded = merged.values
                .sortedByDescending { it.updatedAtEpochMs }
                .take(MAX_TEMPLATES)
            if (bounded.isEmpty()) {
                prefs.remove(KEY_ROUTINE_TEMPLATES_JSON)
            } else {
                prefs[KEY_ROUTINE_TEMPLATES_JSON] = encodeTemplates(bounded)
            }
        }
        return sanitized.size
    }

    companion object {
        const val MAX_TEMPLATES: Int = 50
        private val KEY_ROUTINE_TEMPLATES_JSON = stringPreferencesKey("routine_templates_json")
        private val TEMPLATES_SERIALIZER = ListSerializer(SavedRoutineTemplate.serializer())

        private fun decodeTemplates(raw: String?): List<SavedRoutineTemplate> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                HyloJson.decodeFromString(TEMPLATES_SERIALIZER, raw)
            }.getOrDefault(emptyList())
        }

        private fun encodeTemplates(list: List<SavedRoutineTemplate>): String =
            HyloJson.encodeToString(TEMPLATES_SERIALIZER, list)
    }
}
