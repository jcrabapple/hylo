package app.pixelmark.hylo.core.network

import app.pixelmark.hylo.core.protocol.GatewayEvent

/**
 * Per-session `(turn_id, segment, offset)` UTF-16 streaming delta deduplicator and segment sealer (`W2-D4`),
 * aligned with Hermes Desktop's `segment-identity.ts` contract (`tui_gateway/stream_segments.py`).
 *
 * - Drops duplicate re-sent `message.delta` chunks where `offset + text.length <= cursor.end` or `segment < cursor.segment`.
 * - Slices partially overlapping `message.delta` chunks to emit only the unseen UTF-16 suffix.
 * - Seals segments on `message.delta(text = null)` or `message.interim`, dropping duplicate seals for an
 *   already-sealed `(turn_id, segment)`.
 * - Passes unstamped legacy frames through unchanged.
 */
class StreamDeltaDeduplicator(
    private val maxTrackedSessions: Int = DEFAULT_MAX_TRACKED_SESSIONS,
) {
    data class SegmentCursor(
        val turnId: String,
        val segment: Int,
        val end: Int,
    )

    private val lock = Any()
    private val cursors = object : LinkedHashMap<String, SegmentCursor>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SegmentCursor>?): Boolean =
            size > maxTrackedSessions
    }

    fun filterEvent(
        machineId: String,
        sessionId: String?,
        event: GatewayEvent,
    ): GatewayEvent? {
        if (sessionId.isNullOrBlank()) {
            return event
        }
        val key = keyFor(machineId, sessionId)

        return when (event) {
            is GatewayEvent.MessageStart -> {
                val turnId = event.payload.turnId?.takeIf { it.isNotBlank() } ?: return event
                synchronized(lock) {
                    val existing = cursors[key]
                    if (existing == null || existing.turnId != turnId) {
                        cursors[key] = SegmentCursor(turnId = turnId, segment = 0, end = 0)
                    }
                }
                event
            }

            is GatewayEvent.MessageDelta -> filterMessageDelta(key, event)

            is GatewayEvent.MessageInterim -> filterMessageInterim(key, event)

            else -> event
        }
    }

    fun getCursor(machineId: String, sessionId: String): SegmentCursor? = synchronized(lock) {
        cursors[keyFor(machineId, sessionId)]
    }

    fun resetSession(machineId: String, sessionId: String) {
        synchronized(lock) {
            cursors.remove(keyFor(machineId, sessionId))
        }
    }

    fun clearMachine(machineId: String) {
        val prefix = "$machineId\u0000"
        synchronized(lock) {
            val iterator = cursors.keys.iterator()
            while (iterator.hasNext()) {
                if (iterator.next().startsWith(prefix)) {
                    iterator.remove()
                }
            }
        }
    }

    private fun filterMessageDelta(
        key: String,
        event: GatewayEvent.MessageDelta,
    ): GatewayEvent.MessageDelta? {
        val payload = event.payload
        val turnId = payload.turnId?.takeIf { it.isNotBlank() }
        val segment = payload.segment?.takeIf { it >= 0 }
        val text = payload.text

        if (text == null) {
            // Reply segment boundary seal
            if (turnId == null || segment == null) {
                return event
            }
            return synchronized(lock) {
                val current = cursors[key]
                if (current != null && current.turnId == turnId && segment < current.segment) {
                    null
                } else {
                    cursors[key] = SegmentCursor(turnId = turnId, segment = segment + 1, end = 0)
                    event
                }
            }
        }

        if (text.isEmpty()) {
            return null
        }
        if (turnId == null || segment == null) {
            return event
        }

        val offset = (payload.offset ?: 0).coerceAtLeast(0)
        val end = offset + text.length

        return synchronized(lock) {
            val current = cursors[key]
            when {
                current == null || current.turnId != turnId || segment > current.segment -> {
                    cursors[key] = SegmentCursor(turnId = turnId, segment = segment, end = end)
                    event
                }

                segment < current.segment || end <= current.end -> {
                    null
                }

                else -> {
                    val sliceStart = (current.end - offset).coerceAtLeast(0)
                    cursors[key] = current.copy(end = end)
                    if (sliceStart == 0) {
                        event
                    } else {
                        GatewayEvent.MessageDelta(
                            payload = payload.copy(
                                text = text.substring(sliceStart),
                                offset = maxOf(offset, current.end),
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun filterMessageInterim(
        key: String,
        event: GatewayEvent.MessageInterim,
    ): GatewayEvent.MessageInterim? {
        val payload = event.payload
        val turnId = payload.turnId?.takeIf { it.isNotBlank() }
        val segment = payload.segment?.takeIf { it >= 0 }
        if (turnId == null || segment == null) {
            return event
        }
        return synchronized(lock) {
            val current = cursors[key]
            if (current != null && current.turnId == turnId && segment < current.segment) {
                null
            } else {
                cursors[key] = SegmentCursor(turnId = turnId, segment = segment + 1, end = 0)
                event
            }
        }
    }

    private fun keyFor(machineId: String, sessionId: String): String =
        "$machineId\u0000$sessionId"

    companion object {
        const val DEFAULT_MAX_TRACKED_SESSIONS: Int = 256
    }
}
