package app.pixelmark.hylo.system.notifications

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.RemoteInput
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import app.pixelmark.hylo.core.database.dao.PendingSubmissionDao
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionStatus
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.di.GatewayEngineScope
import app.pixelmark.hylo.core.network.sendRpc
import app.pixelmark.hylo.core.protocol.ApprovalChoice
import app.pixelmark.hylo.core.protocol.ApprovalResult
import app.pixelmark.hylo.core.protocol.CanonicalResumeParams
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.CanonicalSubmitParams
import app.pixelmark.hylo.core.protocol.ClarifyResult
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.PromptSubmitResult
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.ui.chat.ChatSessionSyncCoordinator
import app.pixelmark.hylo.ui.chat.InFlightPromptRecord
import java.util.UUID
import javax.inject.Inject

/**
 * Handles inline notification actions (`Approve once` / `Deny`, inline `Clarify` reply,
 * and background completion `RemoteInput` quick-reply) authenticated by [HyloSystemIntents.EXTRA_INTERNAL_TOKEN].
 */
@AndroidEntryPoint
class HyloNotificationActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var gatewaySessionEngine: GatewaySessionEngine

    @Inject
    @GatewayEngineScope
    lateinit var engineScope: CoroutineScope

    @Inject
    lateinit var pendingSubmissionDao: PendingSubmissionDao

    @Inject
    lateinit var chatSessionSyncCoordinator: ChatSessionSyncCoordinator

    internal var coldStartConnectTimeoutMs: Long = 4_500L

    override fun onReceive(context: Context, intent: Intent) {
        if (!HyloSystemIntents.hasValidInternalToken(context, intent)) return
        val remoteResults = RemoteInput.getResultsFromIntent(intent)
        val pendingResult = goAsync()
        engineScope.launch {
            try {
                withTimeoutOrNull(8_500L) {
                    handleAction(context, intent, remoteResults)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun ensureConnectedForColdStart(
        targetMachineId: String?,
        expectedRequestId: String? = null,
        sessionId: String? = null,
        profileName: String? = null,
    ) {
        val currentStatus = gatewaySessionEngine.connectionState.value
        val needsTargetSwitch = !targetMachineId.isNullOrBlank() &&
            gatewaySessionEngine.activeMachineId.value != targetMachineId
        if (currentStatus is ConnectionStatus.Disconnected || needsTargetSwitch) {
            if (!targetMachineId.isNullOrBlank()) {
                gatewaySessionEngine.connect(machineId = targetMachineId, force = false)
            } else {
                gatewaySessionEngine.reconnect()
            }
            withTimeoutOrNull(coldStartConnectTimeoutMs) {
                gatewaySessionEngine.connectionState.first { status ->
                    (status is ConnectionStatus.Connected &&
                        (targetMachineId.isNullOrBlank() || status.machineId == targetMachineId)) ||
                        status is ConnectionStatus.ReauthRequired
                }
            }
        } else if (currentStatus is ConnectionStatus.Connecting || currentStatus is ConnectionStatus.Reconnecting) {
            withTimeoutOrNull(coldStartConnectTimeoutMs) {
                gatewaySessionEngine.connectionState.first { status ->
                    status is ConnectionStatus.Connected || status is ConnectionStatus.ReauthRequired
                }
            }
        }

        if (
            expectedRequestId != null &&
            gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected &&
            gatewaySessionEngine.pendingServerRequests.value.none {
                it.id == expectedRequestId && (targetMachineId == null || it.machineId == targetMachineId)
            }
        ) {
            val resolvedMachineId = targetMachineId
                ?: (gatewaySessionEngine.connectionState.value as? ConnectionStatus.Connected)?.machineId
                ?: gatewaySessionEngine.activeMachineId.value
            if (!resolvedMachineId.isNullOrBlank() && !sessionId.isNullOrBlank()) {
                try {
                    gatewaySessionEngine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
                        machineId = resolvedMachineId,
                        method = GatewayMethods.SESSION_RESUME,
                        params = CanonicalResumeParams(
                            sessionId = sessionId,
                            profile = profileName?.takeIf { it.isNotBlank() } ?: "default",
                            omitMessages = true,
                        ),
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    // Best-effort hydration; fall back to waiting briefly on pendingServerRequests below.
                }
            }
            if (gatewaySessionEngine.pendingServerRequests.value.none {
                    it.id == expectedRequestId && (targetMachineId == null || it.machineId == targetMachineId)
                }
            ) {
                withTimeoutOrNull(1_500L) {
                    gatewaySessionEngine.pendingServerRequests.first { list ->
                        list.any {
                            it.id == expectedRequestId && (targetMachineId == null || it.machineId == targetMachineId)
                        }
                    }
                }
            }
        }
    }

    internal suspend fun handleAction(
        context: Context,
        intent: Intent,
        remoteInputResults: Bundle? = RemoteInput.getResultsFromIntent(intent),
    ): Boolean {
        if (!HyloSystemIntents.hasValidInternalToken(context, intent)) return false
        val notificationId = intent.getIntExtra(HyloSystemIntents.EXTRA_NOTIFICATION_ID, -1)
        val notificationManager = context.getSystemService(NotificationManager::class.java)

        return when (intent.action) {
            HyloSystemIntents.ACTION_NOTIFICATION_APPROVAL -> {
                val requestId = intent.getStringExtra(HyloSystemIntents.EXTRA_REQUEST_ID)?.trim().orEmpty()
                if (requestId.isEmpty()) return false
                val approveOnce = intent.getBooleanExtra(HyloSystemIntents.EXTRA_APPROVED_ONCE, false)

                val targetMachineId = intent.getStringExtra(HyloSystemIntents.EXTRA_MACHINE_ID)?.trim()?.takeIf { it.isNotBlank() }
                val profileName = intent.getStringExtra(HyloSystemIntents.EXTRA_PROFILE_NAME)?.trim()?.takeIf { it.isNotBlank() }
                val sessionId = intent.getStringExtra(HyloSystemIntents.EXTRA_SESSION_ID)?.trim()?.takeIf { it.isNotBlank() }
                ensureConnectedForColdStart(
                    targetMachineId = targetMachineId,
                    expectedRequestId = requestId,
                    sessionId = sessionId,
                    profileName = profileName,
                )

                val pending = gatewaySessionEngine.pendingServerRequests.value
                    .firstOrNull {
                        it.id == requestId && (targetMachineId == null || it.machineId == targetMachineId)
                    }
                    ?.payload as? ServerRequestPayload.Approval
                    ?: return false

                // Security invariant: never allow one-tap notification approval on high-risk commands.
                if (approveOnce && pending.params.isHighRiskApproval()) {
                    return false
                }

                val sent = gatewaySessionEngine.respondServerRequest(
                    id = requestId,
                    result = ApprovalResult(
                        choice = if (approveOnce) ApprovalChoice.ONCE else ApprovalChoice.DENY,
                    ),
                    serializer = ApprovalResult.serializer(),
                )
                if (sent && notificationId > 0) {
                    notificationManager?.cancel(notificationId)
                }
                sent
            }

            HyloSystemIntents.ACTION_NOTIFICATION_CLARIFY_REPLY -> {
                val requestId = intent.getStringExtra(HyloSystemIntents.EXTRA_REQUEST_ID)?.trim().orEmpty()
                val questionId = intent.getStringExtra(HyloSystemIntents.EXTRA_QUESTION_ID)?.trim().orEmpty()
                val replyText = remoteInputResults
                    ?.getCharSequence(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                if (requestId.isEmpty() || questionId.isEmpty() || replyText.isEmpty()) return false

                val targetMachineId = intent.getStringExtra(HyloSystemIntents.EXTRA_MACHINE_ID)?.trim()?.takeIf { it.isNotBlank() }
                val profileName = intent.getStringExtra(HyloSystemIntents.EXTRA_PROFILE_NAME)?.trim()?.takeIf { it.isNotBlank() }
                val sessionId = intent.getStringExtra(HyloSystemIntents.EXTRA_SESSION_ID)?.trim()?.takeIf { it.isNotBlank() }
                ensureConnectedForColdStart(
                    targetMachineId = targetMachineId,
                    expectedRequestId = requestId,
                    sessionId = sessionId,
                    profileName = profileName,
                )

                val pending = gatewaySessionEngine.pendingServerRequests.value
                    .firstOrNull {
                        it.id == requestId && (targetMachineId == null || it.machineId == targetMachineId)
                    }
                    ?.payload as? ServerRequestPayload.Clarify
                    ?: return false
                val question = pending.params.questions.singleOrNull() ?: return false
                if (question.multiSelect || question.qid != questionId) return false

                val sent = gatewaySessionEngine.respondServerRequest(
                    id = requestId,
                    result = ClarifyResult(answers = mapOf(questionId to replyText)),
                    serializer = ClarifyResult.serializer(),
                )
                if (sent && notificationId > 0) {
                    notificationManager?.cancel(notificationId)
                }
                sent
            }

            HyloSystemIntents.ACTION_NOTIFICATION_QUICK_REPLY -> {
                val machineId = intent.getStringExtra(HyloSystemIntents.EXTRA_MACHINE_ID)?.trim().orEmpty()
                val profileName = intent.getStringExtra(HyloSystemIntents.EXTRA_PROFILE_NAME)
                    ?.trim()
                    ?.ifBlank { "default" }
                    ?: "default"
                val sessionId = intent.getStringExtra(HyloSystemIntents.EXTRA_SESSION_ID)?.trim().orEmpty()
                val replyText = remoteInputResults
                    ?.getCharSequence(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                if (machineId.isEmpty() || sessionId.isEmpty() || replyText.isEmpty()) return false

                ensureConnectedForColdStart(targetMachineId = machineId)

                val submissionId = UUID.randomUUID().toString()
                val syncRecord = InFlightPromptRecord(
                    submissionId = submissionId,
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    storedSessionId = sessionId,
                    text = replyText,
                    attachments = emptyList(),
                    queued = false,
                    createdAtEpochMs = System.currentTimeMillis(),
                )
                val syncRegistered = ::chatSessionSyncCoordinator.isInitialized &&
                    chatSessionSyncCoordinator.tryBeginDispatch(syncRecord)
                val sent = try {
                    val result = gatewaySessionEngine.sendRpc<CanonicalSubmitParams, PromptSubmitResult>(
                        machineId = machineId,
                        method = GatewayMethods.PROMPT_SUBMIT,
                        params = CanonicalSubmitParams(
                            sessionId = sessionId,
                            profile = profileName,
                            text = replyText,
                            submissionId = submissionId,
                        ),
                    )
                    if (::chatSessionSyncCoordinator.isInitialized) {
                        chatSessionSyncCoordinator.publishPromptAdmitted(
                            originId = "notification_quick_reply",
                            record = syncRecord,
                            result = result,
                            isQueuedOutcome = false,
                        )
                    }
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    false
                } finally {
                    if (syncRegistered) {
                        chatSessionSyncCoordinator.finishDispatch(submissionId)
                    }
                }
                if (sent) {
                    if (notificationId > 0) {
                        notificationManager?.cancel(notificationId)
                    }
                } else if (::pendingSubmissionDao.isInitialized) {
                    try {
                        pendingSubmissionDao.enqueueIdempotent(
                            PendingSubmissionEntity(
                                submissionId = submissionId,
                                machineId = machineId,
                                profileName = profileName,
                                sessionId = sessionId,
                                text = replyText,
                                attachmentPathsJson = "[]",
                                queued = false,
                                status = PendingSubmissionStatus.PENDING,
                                createdAtEpochMs = System.currentTimeMillis(),
                            ),
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        // Best-effort outbox persistence; skip if machine row was concurrently deleted.
                    }
                }
                sent
            }

            else -> false
        }
    }
}
