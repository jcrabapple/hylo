package app.pixelmark.hylo.ui.chat

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import app.pixelmark.hylo.core.protocol.CanonicalAttachment
import app.pixelmark.hylo.core.protocol.PromptSubmitResult
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

internal data class InFlightPromptRecord(
    val submissionId: String,
    val machineId: String,
    val profileName: String,
    val sessionId: String,
    val storedSessionId: String? = null,
    val text: String,
    val attachments: List<CanonicalAttachment>,
    val queued: Boolean,
    val createdAtEpochMs: Long,
    val userRowId: Long? = null,
    val resultSessionId: String? = null,
) {
    fun matchesSession(
        machineId: String,
        activeSessionId: String?,
        storedSessionId: String?,
    ): Boolean {
        if (this.machineId != machineId) return false
        val candidateIds = buildSet {
            if (sessionId.isNotBlank()) add(sessionId)
            this@InFlightPromptRecord.storedSessionId?.takeIf { it.isNotBlank() }?.let { add(it) }
            resultSessionId?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        if (candidateIds.isEmpty()) return false
        return (!activeSessionId.isNullOrBlank() && activeSessionId in candidateIds) ||
            (!storedSessionId.isNullOrBlank() && storedSessionId in candidateIds)
    }
}

internal sealed interface ChatSessionSyncEvent {
    val originId: String
    val machineId: String
    val profileName: String
    val sessionId: String
    val storedSessionId: String?

    fun matchesSession(
        machineId: String,
        activeSessionId: String?,
        storedSessionId: String?,
    ): Boolean {
        if (this.machineId != machineId) return false
        val candidateIds = buildSet {
            if (this@ChatSessionSyncEvent.sessionId.isNotBlank()) add(this@ChatSessionSyncEvent.sessionId)
            this@ChatSessionSyncEvent.storedSessionId?.takeIf { it.isNotBlank() }?.let { add(it) }
            if (this@ChatSessionSyncEvent is PromptAdmitted) {
                result.ref?.sessionId?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
        if (candidateIds.isEmpty()) return false
        return (!activeSessionId.isNullOrBlank() && activeSessionId in candidateIds) ||
            (!storedSessionId.isNullOrBlank() && storedSessionId in candidateIds)
    }

    data class PromptAdmitted(
        override val originId: String,
        override val machineId: String,
        override val profileName: String,
        override val sessionId: String,
        override val storedSessionId: String?,
        val submissionId: String,
        val text: String,
        val attachments: List<CanonicalAttachment>,
        val queued: Boolean,
        val result: PromptSubmitResult,
    ) : ChatSessionSyncEvent

    data class SteerMessageSent(
        override val originId: String,
        override val machineId: String,
        override val profileName: String,
        override val sessionId: String,
        override val storedSessionId: String?,
        val text: String,
        val promotedAdmissionId: String? = null,
        val authorityEpoch: Long? = null,
        val executionGeneration: Long? = null,
    ) : ChatSessionSyncEvent

    data class QueuedAdmissionReplaced(
        override val originId: String,
        override val machineId: String,
        override val profileName: String,
        override val sessionId: String,
        override val storedSessionId: String?,
        val admissionId: String,
        val updatedText: String,
    ) : ChatSessionSyncEvent

    data class SideAgentPromptSent(
        override val originId: String,
        override val machineId: String,
        override val profileName: String,
        override val sessionId: String,
        override val storedSessionId: String?,
        val rawPrompt: String,
        val statusCaption: String,
    ) : ChatSessionSyncEvent

    data class TranscriptReloadRequested(
        override val originId: String,
        override val machineId: String,
        override val profileName: String,
        override val sessionId: String,
        override val storedSessionId: String?,
    ) : ChatSessionSyncEvent
}

/**
 * Process-wide singleton coordinator synchronizing live user prompt submissions, steer/side-agent
 * messages, and history mutations across distinct [ChatThreadViewModel] instances (such as
 * `MainActivity` full chat and `HyloBubbleChatActivity` Android Conversation Bubbles) and
 * background notification quick replies.
 *
 * Hermes Gateway `message.start` events omit `display_text` for normal user prompts, so each
 * surface relies on client-side prompt dispatch metadata to render user messages immediately.
 * Centralizing in-flight tracking and admitted prompt events here ensures every open surface for
 * the same session stays in sync and prevents duplicate outbox dispatch on reconnect.
 */
@Singleton
class ChatSessionSyncCoordinator @Inject constructor() {

    private val inFlightSubmissionIds: MutableSet<String> =
        Collections.synchronizedSet(LinkedHashSet())
    private val inFlightDispatchedPrompts = ConcurrentHashMap<String, InFlightPromptRecord>()
    private val recentAdmittedLock = Any()
    private val recentAdmittedPrompts = LinkedHashMap<String, RecentAdmittedPrompt>()

    private val _events = MutableSharedFlow<ChatSessionSyncEvent>(extraBufferCapacity = 64)
    internal val events: SharedFlow<ChatSessionSyncEvent> = _events.asSharedFlow()

    private data class RecentAdmittedPrompt(
        val record: InFlightPromptRecord,
        val admittedAtEpochMs: Long,
    )

    internal fun tryBeginDispatch(record: InFlightPromptRecord): Boolean {
        if (!inFlightSubmissionIds.add(record.submissionId)) {
            return false
        }
        inFlightDispatchedPrompts[record.submissionId] = record
        return true
    }

    internal fun finishDispatch(submissionId: String) {
        inFlightDispatchedPrompts.remove(submissionId)
        inFlightSubmissionIds.remove(submissionId)
    }

    internal fun publishPromptAdmitted(
        originId: String,
        record: InFlightPromptRecord,
        result: PromptSubmitResult,
        isQueuedOutcome: Boolean,
        nowEpochMs: Long = System.currentTimeMillis(),
    ) {
        val admittedRecord = record.copy(
            userRowId = result.userRowId ?: record.userRowId,
            resultSessionId = result.ref?.sessionId?.takeIf { it.isNotBlank() } ?: record.resultSessionId,
        )
        if (!isQueuedOutcome) {
            synchronized(recentAdmittedLock) {
                pruneExpiredAdmittedLocked(nowEpochMs)
                recentAdmittedPrompts[admittedRecord.submissionId] = RecentAdmittedPrompt(
                    record = admittedRecord,
                    admittedAtEpochMs = nowEpochMs,
                )
                while (recentAdmittedPrompts.size > MAX_RECENT_ADMITTED_PROMPTS) {
                    val oldestKey = recentAdmittedPrompts.keys.firstOrNull() ?: break
                    recentAdmittedPrompts.remove(oldestKey)
                }
            }
        }
        _events.tryEmit(
            ChatSessionSyncEvent.PromptAdmitted(
                originId = originId,
                machineId = admittedRecord.machineId,
                profileName = admittedRecord.profileName,
                sessionId = admittedRecord.sessionId,
                storedSessionId = admittedRecord.storedSessionId,
                submissionId = admittedRecord.submissionId,
                text = admittedRecord.text,
                attachments = admittedRecord.attachments,
                queued = admittedRecord.queued,
                result = result,
            ),
        )
    }

    internal fun publishSteerMessageSent(
        originId: String,
        machineId: String,
        profileName: String,
        sessionId: String,
        storedSessionId: String?,
        text: String,
        promotedAdmissionId: String? = null,
        authorityEpoch: Long? = null,
        executionGeneration: Long? = null,
    ) {
        _events.tryEmit(
            ChatSessionSyncEvent.SteerMessageSent(
                originId = originId,
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                storedSessionId = storedSessionId,
                text = text,
                promotedAdmissionId = promotedAdmissionId,
                authorityEpoch = authorityEpoch,
                executionGeneration = executionGeneration,
            ),
        )
    }

    internal fun publishQueuedAdmissionReplaced(
        originId: String,
        machineId: String,
        profileName: String,
        sessionId: String,
        storedSessionId: String?,
        admissionId: String,
        updatedText: String,
    ) {
        _events.tryEmit(
            ChatSessionSyncEvent.QueuedAdmissionReplaced(
                originId = originId,
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                storedSessionId = storedSessionId,
                admissionId = admissionId,
                updatedText = updatedText,
            ),
        )
    }

    internal fun publishSideAgentPromptSent(
        originId: String,
        machineId: String,
        profileName: String,
        sessionId: String,
        storedSessionId: String?,
        rawPrompt: String,
        statusCaption: String,
    ) {
        _events.tryEmit(
            ChatSessionSyncEvent.SideAgentPromptSent(
                originId = originId,
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                storedSessionId = storedSessionId,
                rawPrompt = rawPrompt,
                statusCaption = statusCaption,
            ),
        )
    }

    internal fun publishTranscriptReloadRequested(
        originId: String,
        machineId: String,
        profileName: String,
        sessionId: String,
        storedSessionId: String?,
    ) {
        synchronized(recentAdmittedLock) {
            val iter = recentAdmittedPrompts.entries.iterator()
            while (iter.hasNext()) {
                val rec = iter.next().value.record
                if (rec.matchesSession(machineId, sessionId, storedSessionId)) {
                    iter.remove()
                }
            }
        }
        _events.tryEmit(
            ChatSessionSyncEvent.TranscriptReloadRequested(
                originId = originId,
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                storedSessionId = storedSessionId,
            ),
        )
    }

    internal fun recentAdmittedSubmissionIdsForSession(
        machineId: String,
        activeSessionId: String?,
        storedSessionId: String?,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Set<String> = synchronized(recentAdmittedLock) {
        pruneExpiredAdmittedLocked(nowEpochMs)
        recentAdmittedPrompts.values
            .asSequence()
            .map { it.record }
            .filter { rec ->
                !rec.queued && rec.matchesSession(machineId, activeSessionId, storedSessionId)
            }
            .mapTo(LinkedHashSet()) { it.submissionId }
    }

    internal fun findPendingPromptForSession(
        machineId: String,
        activeSessionId: String?,
        storedSessionId: String?,
        excludeSubmissionIds: Set<String>,
        excludeRowIds: Set<Long> = emptySet(),
        includeRecentAdmitted: Boolean = true,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): InFlightPromptRecord? {
        val inFlightMatch = inFlightDispatchedPrompts.values
            .filter { rec ->
                !rec.queued &&
                    rec.submissionId !in excludeSubmissionIds &&
                    (rec.userRowId == null || rec.userRowId !in excludeRowIds) &&
                    rec.matchesSession(machineId, activeSessionId, storedSessionId)
            }
            .minByOrNull { it.createdAtEpochMs }
        if (inFlightMatch != null) return inFlightMatch
        if (!includeRecentAdmitted) return null

        return synchronized(recentAdmittedLock) {
            pruneExpiredAdmittedLocked(nowEpochMs)
            recentAdmittedPrompts.values
                .asSequence()
                .map { it.record }
                .filter { rec ->
                    !rec.queued &&
                        rec.submissionId !in excludeSubmissionIds &&
                        (rec.userRowId == null || rec.userRowId !in excludeRowIds) &&
                        rec.matchesSession(machineId, activeSessionId, storedSessionId)
                }
                .minByOrNull { it.createdAtEpochMs }
        }
    }

    private fun pruneExpiredAdmittedLocked(nowEpochMs: Long) {
        val iter = recentAdmittedPrompts.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (nowEpochMs - entry.value.admittedAtEpochMs > RECENT_ADMITTED_TTL_MS) {
                iter.remove()
            }
        }
    }

    companion object {
        private const val MAX_RECENT_ADMITTED_PROMPTS: Int = 32
        private const val RECENT_ADMITTED_TTL_MS: Long = 30_000L
    }
}
