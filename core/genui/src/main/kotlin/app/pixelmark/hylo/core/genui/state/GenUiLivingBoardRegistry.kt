package app.pixelmark.hylo.core.genui.state

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
sealed interface LivingBoardRole {
    data object Owner : LivingBoardRole

    @Immutable
    data class DuplicatePointer(
        val ownerOccurrenceKey: String,
    ) : LivingBoardRole
}

/** One `::blocks{id="..."}` tag as it appears in a transcript, paired with the board it points at. */
@Immutable
data class LivingBoardOccurrence(
    val occurrenceKey: String,
    val blockId: String,
)

/**
 * Per-conversation registry enforcing `hermes-genui` Living Board single-live-view semantics (`W2-D7`).
 *
 * - The first occurrence (`occurrenceKey`) of a `blockId` inside a `sessionId` **in transcript
 *   order** claims ownership and renders the interactive live board.
 * - Any subsequent tag with the same `blockId` in that conversation triggers an in-place refresh
 *   pulse on the owner and renders a compact `"Updated above · vN"` jump pill pointing back to
 *   `ownerOccurrenceKey`.
 * - Ownership is derived by [syncOrderedOccurrences] from the transcript in reading order, so
 *   `LazyColumn` composition order (a newest page composed before an older one, or a recycled row)
 *   can never decide it. [registerOccurrence] only claims ownership for an address no transcript
 *   has described yet.
 */
@Singleton
class GenUiLivingBoardRegistry @Inject constructor() {

    private data class AddressKey(
        val sessionId: String,
        val blockId: String,
    )

    private class AddressRecord(
        var ownerOccurrenceKey: String,
    ) {
        val seenDuplicateKeys: MutableSet<String> = LinkedHashSet()
        val refreshPulse = MutableStateFlow(0)
        val knownVersion = MutableStateFlow(1)
        val ownershipVersion = MutableStateFlow(0)
    }

    private val lock = Any()
    private val records = ConcurrentHashMap<AddressKey, AddressRecord>()

    /**
     * Returns the role of [occurrenceKey] for `([sessionId], [blockId])`, registering it first when
     * this address has never been described.
     */
    fun registerOccurrence(
        sessionId: String,
        blockId: String,
        occurrenceKey: String,
    ): LivingBoardRole {
        val key = AddressKey(sessionId = sessionId, blockId = blockId.trim().lowercase())
        synchronized(lock) {
            val existing = records[key]
            if (existing == null) {
                records[key] = AddressRecord(ownerOccurrenceKey = occurrenceKey)
                return LivingBoardRole.Owner
            }
            if (existing.ownerOccurrenceKey.isBlank()) {
                existing.ownerOccurrenceKey = occurrenceKey
                existing.ownershipVersion.value += 1
                return LivingBoardRole.Owner
            }
            if (existing.ownerOccurrenceKey == occurrenceKey) {
                return LivingBoardRole.Owner
            }
            if (existing.seenDuplicateKeys.add(occurrenceKey)) {
                existing.refreshPulse.value += 1
            }
            return LivingBoardRole.DuplicatePointer(ownerOccurrenceKey = existing.ownerOccurrenceKey)
        }
    }

    /**
     * Re-derives ownership for every board address in [sessionId] from [orderedOccurrences], given in
     * transcript reading order: the earliest occurrence of each block owns the live board and every
     * later occurrence of that block becomes a pointer to it. Addresses with no occurrence in the
     * list are dropped. A newly seen later tag pulses the owner so it refreshes in place.
     */
    fun syncOrderedOccurrences(
        sessionId: String,
        orderedOccurrences: List<LivingBoardOccurrence>,
    ) {
        val keysByBlock = LinkedHashMap<String, MutableList<String>>()
        for (occurrence in orderedOccurrences) {
            val blockId = occurrence.blockId.trim().lowercase()
            if (blockId.isEmpty()) continue
            keysByBlock.getOrPut(blockId) { mutableListOf() }.add(occurrence.occurrenceKey)
        }

        synchronized(lock) {
            records.keys.removeAll { it.sessionId == sessionId && it.blockId !in keysByBlock }
            for ((blockId, orderedKeys) in keysByBlock) {
                val key = AddressKey(sessionId = sessionId, blockId = blockId)
                val existing = records[key]
                val record = existing ?: AddressRecord(ownerOccurrenceKey = "").also { records[key] = it }
                val earliest = orderedKeys.first()
                val previousOwner = record.ownerOccurrenceKey

                record.seenDuplicateKeys.retainAll(orderedKeys)
                if (previousOwner.isNotBlank() && previousOwner != earliest && previousOwner in orderedKeys) {
                    record.seenDuplicateKeys.add(previousOwner)
                }
                record.seenDuplicateKeys.remove(earliest)
                for (later in orderedKeys.drop(1)) {
                    if (existing != null && record.seenDuplicateKeys.add(later)) {
                        record.refreshPulse.value += 1
                    }
                }

                if (previousOwner != earliest) {
                    record.ownerOccurrenceKey = earliest
                    record.ownershipVersion.value += 1
                }
            }
        }
    }

    /** Increments whenever the owner of this address changes, so composables can re-read their role. */
    fun observeOwnershipVersion(
        sessionId: String,
        blockId: String,
    ): StateFlow<Int> {
        val record = synchronized(lock) {
            records.getOrPut(addressKey(sessionId, blockId)) { AddressRecord(ownerOccurrenceKey = "") }
        }
        return record.ownershipVersion.asStateFlow()
    }

    fun observeRefreshPulse(
        sessionId: String,
        blockId: String,
    ): StateFlow<Int> {
        val record = synchronized(lock) {
            records.getOrPut(addressKey(sessionId, blockId)) { AddressRecord(ownerOccurrenceKey = "") }
        }
        return record.refreshPulse.asStateFlow()
    }

    fun observeKnownVersion(
        sessionId: String,
        blockId: String,
    ): StateFlow<Int> {
        val record = synchronized(lock) {
            records.getOrPut(addressKey(sessionId, blockId)) { AddressRecord(ownerOccurrenceKey = "") }
        }
        return record.knownVersion.asStateFlow()
    }

    fun recordKnownVersion(
        sessionId: String,
        blockId: String,
        version: Int,
    ) {
        if (version < 1) return
        synchronized(lock) {
            val record = records[addressKey(sessionId, blockId)] ?: return
            if (version > record.knownVersion.value) {
                record.knownVersion.value = version
            }
        }
    }

    /**
     * Reconciles known occurrences (e.g., after `session.undo` or `reset = true`). When the owner
     * is gone, the earliest remaining occurrence in [activeOccurrenceKeys] iteration order is
     * promoted.
     */
    fun retainOccurrences(
        sessionId: String,
        activeOccurrenceKeys: Set<String>,
    ) {
        synchronized(lock) {
            val iterator = records.entries.iterator()
            while (iterator.hasNext()) {
                val (key, record) = iterator.next()
                if (key.sessionId != sessionId) continue
                record.seenDuplicateKeys.retainAll(activeOccurrenceKeys)
                if (record.ownerOccurrenceKey !in activeOccurrenceKeys) {
                    val promoted = activeOccurrenceKeys.firstOrNull { it in record.seenDuplicateKeys }
                    if (promoted != null) {
                        record.seenDuplicateKeys.remove(promoted)
                        record.ownerOccurrenceKey = promoted
                        record.ownershipVersion.value += 1
                    } else {
                        iterator.remove()
                    }
                }
            }
        }
    }

    fun clearSession(sessionId: String) {
        synchronized(lock) {
            records.keys.removeIf { it.sessionId == sessionId }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            records.clear()
        }
    }

    private fun addressKey(sessionId: String, blockId: String): AddressKey =
        AddressKey(sessionId = sessionId, blockId = blockId.trim().lowercase())

    companion object {
        const val PINNED_PROFILE_SCOPE_PREFIX: String = "pinned::profile::"
        const val PINNED_TODAY_SCOPE: String = "pinned::today"

        fun pinnedProfileSessionKey(profileName: String): String {
            val normalized = profileName.trim().lowercase().ifBlank { "default" }
            return "$PINNED_PROFILE_SCOPE_PREFIX$normalized"
        }

        fun isPinnedScope(sessionId: String): Boolean {
            val trimmed = sessionId.trim()
            return trimmed == PINNED_TODAY_SCOPE ||
                (trimmed.startsWith(PINNED_PROFILE_SCOPE_PREFIX) &&
                    trimmed.length > PINNED_PROFILE_SCOPE_PREFIX.length)
        }
    }
}
