package app.pixelmark.hylo.system.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import app.pixelmark.hylo.core.database.dao.HermesInboxDao
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxPendingMutationEntity
import app.pixelmark.hylo.core.network.inbox.HermesInboxJson
import app.pixelmark.hylo.core.network.inbox.InboxBulkMutationRequest
import app.pixelmark.hylo.core.network.inbox.InboxMutationRequest
import app.pixelmark.hylo.core.network.di.GatewayEngineScope
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.security.MessageDigest
import javax.inject.Inject

/**
 * Offline-first [BroadcastReceiver] (`android:exported="false"`) for Hermes Inbox inline
 * notification shade actions:
 * - [ACTION_MARK_READ] (single item or digest bulk `memberItemIds`)
 * - [ACTION_ARCHIVE] (single item or digest bulk `memberItemIds`)
 * - [ACTION_SNOOZE_1H] (`snoozedUntilEpochSec = nowSec + 3600`)
 * - [ACTION_MUTE_JOB_4H] (`InboxJobRuleEntity.mutedUntilEpochSec = nowSec + 14400`)
 *
 * Strictly verifies [HyloSystemIntents.EXTRA_INTERNAL_TOKEN] in constant time
 * ([MessageDigest.isEqual]), applies optimistic mutations into Room + the crash-durable
 * [InboxPendingMutationEntity] outbox, cancels the OS notification immediately, and triggers
 * an expedited WorkManager flush via [InboxSyncTrigger.enqueueMutationFlush].
 */
@AndroidEntryPoint
class InboxNotificationActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var hermesInboxDao: HermesInboxDao

    @Inject
    @GatewayEngineScope
    lateinit var engineScope: CoroutineScope

    internal var clockMs: () -> Long = { System.currentTimeMillis() }

    override fun onReceive(context: Context, intent: Intent) {
        if (!verifyInternalToken(context, intent)) return
        val pendingResult = goAsync()
        engineScope.launch {
            try {
                withTimeoutOrNull(ACTION_TIMEOUT_MS) {
                    handleAction(context, intent)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handleAction(
        context: Context,
        intent: Intent,
    ): Boolean {
        if (!verifyInternalToken(context, intent)) return false

        val action = intent.action?.trim().orEmpty()
        val machineId = intent.getStringExtra(EXTRA_MACHINE_ID)?.trim().orEmpty()
        if (action.isEmpty() || machineId.isEmpty()) return false

        val remoteItemId = intent.getLongExtra(EXTRA_REMOTE_ITEM_ID, -1L)
        val memberItemIds = intent.getLongArrayExtra(EXTRA_MEMBER_ITEM_IDS)
            ?.filter { it > 0L }
            ?.distinct()
            .orEmpty()
        val profileName = intent.getStringExtra(EXTRA_PROFILE_NAME)?.trim().orEmpty()
        val jobId = intent.getStringExtra(EXTRA_JOB_ID)?.trim().orEmpty()
        val jobName = intent.getStringExtra(EXTRA_JOB_NAME)?.trim().orEmpty()
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        val notificationTag = intent.getStringExtra(EXTRA_NOTIFICATION_TAG)?.trim()?.takeIf { it.isNotEmpty() }

        val nowMs = clockMs()
        val nowSec = nowMs / 1_000.0

        val applied = try {
            when (action) {
                ACTION_MARK_READ -> applyMarkRead(
                    machineId = machineId,
                    remoteItemId = remoteItemId,
                    memberItemIds = memberItemIds,
                    nowMs = nowMs,
                )

                ACTION_ARCHIVE -> applyArchive(
                    machineId = machineId,
                    remoteItemId = remoteItemId,
                    memberItemIds = memberItemIds,
                    nowMs = nowMs,
                )

                ACTION_SNOOZE_1H -> applySnooze1h(
                    machineId = machineId,
                    remoteItemId = remoteItemId,
                    nowMs = nowMs,
                    nowSec = nowSec,
                )

                ACTION_MUTE_JOB_4H -> applyMuteJob4h(
                    machineId = machineId,
                    profileName = profileName,
                    jobId = jobId,
                    jobName = jobName,
                    nowMs = nowMs,
                    nowSec = nowSec,
                )

                else -> false
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        }

        if (!applied) return false

        if (notificationId > 0) {
            runCatching {
                val manager = NotificationManagerCompat.from(context)
                if (notificationTag != null) {
                    manager.cancel(notificationTag, notificationId)
                } else {
                    manager.cancel(notificationId)
                }
            }
        }

        InboxSyncTrigger.enqueueMutationFlush(context, machineId)
        return true
    }

    private suspend fun applyMarkRead(
        machineId: String,
        remoteItemId: Long,
        memberItemIds: List<Long>,
        nowMs: Long,
    ): Boolean {
        if (memberItemIds.isNotEmpty()) {
            for (itemId in memberItemIds) {
                val existing = hermesInboxDao.getItemByRemoteId(machineId, itemId)
                if (existing != null) {
                    hermesInboxDao.updateItemLocalState(
                        machineId = machineId,
                        remoteId = itemId,
                        read = true,
                        starred = existing.starred,
                        archived = existing.archived,
                        snoozedUntilEpochSec = existing.snoozedUntilEpochSec,
                    )
                }
            }
            val payloadJson = HermesInboxJson.encodeToString(
                InboxBulkMutationRequest.serializer(),
                InboxBulkMutationRequest(action = "read", ids = memberItemIds),
            )
            hermesInboxDao.enqueueMutation(
                InboxPendingMutationEntity(
                    machineId = machineId,
                    remoteItemId = null,
                    kind = InboxPendingMutationEntity.KIND_BULK_READ,
                    payloadJson = payloadJson,
                    createdAtEpochMs = nowMs,
                ),
            )
            return true
        }

        if (remoteItemId <= 0L) return false
        val existing = hermesInboxDao.getItemByRemoteId(machineId, remoteItemId)
        if (existing != null) {
            hermesInboxDao.updateItemLocalState(
                machineId = machineId,
                remoteId = remoteItemId,
                read = true,
                starred = existing.starred,
                archived = existing.archived,
                snoozedUntilEpochSec = existing.snoozedUntilEpochSec,
            )
        }
        hermesInboxDao.enqueueMutation(
            InboxPendingMutationEntity(
                machineId = machineId,
                remoteItemId = remoteItemId,
                kind = InboxPendingMutationEntity.KIND_ITEM_STATE,
                payloadJson = InboxMutationRequest(read = true).toJsonObject().toString(),
                createdAtEpochMs = nowMs,
            ),
        )
        return true
    }

    private suspend fun applyArchive(
        machineId: String,
        remoteItemId: Long,
        memberItemIds: List<Long>,
        nowMs: Long,
    ): Boolean {
        if (memberItemIds.isNotEmpty()) {
            for (itemId in memberItemIds) {
                val existing = hermesInboxDao.getItemByRemoteId(machineId, itemId)
                if (existing != null) {
                    hermesInboxDao.updateItemLocalState(
                        machineId = machineId,
                        remoteId = itemId,
                        read = existing.read,
                        starred = existing.starred,
                        archived = true,
                        snoozedUntilEpochSec = existing.snoozedUntilEpochSec,
                    )
                }
            }
            val payloadJson = HermesInboxJson.encodeToString(
                InboxBulkMutationRequest.serializer(),
                InboxBulkMutationRequest(action = "archive", ids = memberItemIds),
            )
            hermesInboxDao.enqueueMutation(
                InboxPendingMutationEntity(
                    machineId = machineId,
                    remoteItemId = null,
                    kind = InboxPendingMutationEntity.KIND_BULK_READ,
                    payloadJson = payloadJson,
                    createdAtEpochMs = nowMs,
                ),
            )
            return true
        }

        if (remoteItemId <= 0L) return false
        val existing = hermesInboxDao.getItemByRemoteId(machineId, remoteItemId)
        if (existing != null) {
            hermesInboxDao.updateItemLocalState(
                machineId = machineId,
                remoteId = remoteItemId,
                read = existing.read,
                starred = existing.starred,
                archived = true,
                snoozedUntilEpochSec = existing.snoozedUntilEpochSec,
            )
        }
        hermesInboxDao.enqueueMutation(
            InboxPendingMutationEntity(
                machineId = machineId,
                remoteItemId = remoteItemId,
                kind = InboxPendingMutationEntity.KIND_ITEM_STATE,
                payloadJson = InboxMutationRequest(archived = true).toJsonObject().toString(),
                createdAtEpochMs = nowMs,
            ),
        )
        return true
    }

    private suspend fun applySnooze1h(
        machineId: String,
        remoteItemId: Long,
        nowMs: Long,
        nowSec: Double,
    ): Boolean {
        if (remoteItemId <= 0L) return false
        val snoozedUntil = nowSec + SNOOZE_1H_SECONDS
        val existing = hermesInboxDao.getItemByRemoteId(machineId, remoteItemId)
        if (existing != null) {
            hermesInboxDao.updateItemLocalState(
                machineId = machineId,
                remoteId = remoteItemId,
                read = existing.read,
                starred = existing.starred,
                archived = existing.archived,
                snoozedUntilEpochSec = snoozedUntil,
            )
        }
        hermesInboxDao.enqueueMutation(
            InboxPendingMutationEntity(
                machineId = machineId,
                remoteItemId = remoteItemId,
                kind = InboxPendingMutationEntity.KIND_ITEM_STATE,
                payloadJson = InboxMutationRequest(snoozedUntil = snoozedUntil).toJsonObject().toString(),
                createdAtEpochMs = nowMs,
            ),
        )
        return true
    }

    private suspend fun applyMuteJob4h(
        machineId: String,
        profileName: String,
        jobId: String,
        jobName: String,
        nowMs: Long,
        nowSec: Double,
    ): Boolean {
        if (profileName.isEmpty() || jobId.isEmpty()) return false
        val mutedUntil = nowSec + MUTE_4H_SECONDS
        val existing = hermesInboxDao.getJobRule(machineId, profileName, jobId)
        val updated = (existing ?: InboxJobRuleEntity(
            machineId = machineId,
            profileName = profileName,
            jobId = jobId,
            jobName = jobName.ifBlank { jobId },
        )).copy(
            mutedUntilEpochSec = mutedUntil,
            updatedAtEpochMs = nowMs,
        )
        hermesInboxDao.upsertJobRule(updated)

        val payloadJson = buildJsonObject {
            put("profile", JsonPrimitive(profileName))
            put("job_id", JsonPrimitive(jobId))
            put("mute_for", JsonPrimitive(MUTE_4H_SECONDS.toLong()))
            put("mute_until", JsonPrimitive(mutedUntil))
        }.toString()
        hermesInboxDao.enqueueMutation(
            InboxPendingMutationEntity(
                machineId = machineId,
                remoteItemId = null,
                kind = InboxPendingMutationEntity.KIND_JOB_RULE,
                payloadJson = payloadJson,
                createdAtEpochMs = nowMs,
            ),
        )
        return true
    }

    companion object {
        const val ACTION_MARK_READ: String = "app.pixelmark.hylo.action.INBOX_MARK_READ"
        const val ACTION_ARCHIVE: String = "app.pixelmark.hylo.action.INBOX_ARCHIVE"
        const val ACTION_SNOOZE_1H: String = "app.pixelmark.hylo.action.INBOX_SNOOZE_1H"
        const val ACTION_MUTE_JOB_4H: String = "app.pixelmark.hylo.action.INBOX_MUTE_JOB_4H"

        const val EXTRA_MACHINE_ID: String = "app.pixelmark.hylo.extra.INBOX_MACHINE_ID"
        const val EXTRA_REMOTE_ITEM_ID: String = "app.pixelmark.hylo.extra.INBOX_REMOTE_ITEM_ID"
        const val EXTRA_MEMBER_ITEM_IDS: String = "app.pixelmark.hylo.extra.INBOX_MEMBER_ITEM_IDS"
        const val EXTRA_PROFILE_NAME: String = "app.pixelmark.hylo.extra.INBOX_PROFILE_NAME"
        const val EXTRA_JOB_ID: String = "app.pixelmark.hylo.extra.INBOX_JOB_ID"
        const val EXTRA_JOB_NAME: String = "app.pixelmark.hylo.extra.INBOX_JOB_NAME"
        const val EXTRA_NOTIFICATION_ID: String = "app.pixelmark.hylo.extra.INBOX_NOTIFICATION_ID"
        const val EXTRA_NOTIFICATION_TAG: String = "app.pixelmark.hylo.extra.INBOX_NOTIFICATION_TAG"

        const val ACTION_TIMEOUT_MS: Long = 6_000L
        const val SNOOZE_1H_SECONDS: Double = 3_600.0
        const val MUTE_4H_SECONDS: Double = 14_400.0

        internal fun verifyInternalToken(context: Context, intent: Intent): Boolean {
            val provided = intent.getStringExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN)
                ?.takeIf { it.isNotEmpty() }
                ?: return false
            val expected = HyloSystemIntents.getOrCreateInternalToken(context)
            if (expected.isEmpty()) return false
            return MessageDigest.isEqual(
                provided.toByteArray(Charsets.UTF_8),
                expected.toByteArray(Charsets.UTF_8),
            )
        }

        fun createSignedActionIntent(
            context: Context,
            action: String,
            machineId: String,
            remoteItemId: Long? = null,
            memberItemIds: List<Long> = emptyList(),
            profileName: String? = null,
            jobId: String? = null,
            jobName: String? = null,
            notificationId: Int = -1,
            notificationTag: String? = null,
            eventId: Long = 0L,
        ): Intent = Intent(context, InboxNotificationActionReceiver::class.java).apply {
            this.action = action
            val targetId = remoteItemId ?: eventId
            data = "hylo://inbox/action/${Uri.encode(action)}/${Uri.encode(machineId)}/$targetId".toUri()
            putExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN, HyloSystemIntents.getOrCreateInternalToken(context))
            putExtra(EXTRA_MACHINE_ID, machineId)
            if (remoteItemId != null && remoteItemId > 0L) {
                putExtra(EXTRA_REMOTE_ITEM_ID, remoteItemId)
            }
            if (memberItemIds.isNotEmpty()) {
                putExtra(EXTRA_MEMBER_ITEM_IDS, memberItemIds.toLongArray())
            }
            if (!profileName.isNullOrBlank()) {
                putExtra(EXTRA_PROFILE_NAME, profileName)
            }
            if (!jobId.isNullOrBlank()) {
                putExtra(EXTRA_JOB_ID, jobId)
            }
            if (!jobName.isNullOrBlank()) {
                putExtra(EXTRA_JOB_NAME, jobName)
            }
            if (notificationId > 0) {
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
            if (!notificationTag.isNullOrBlank()) {
                putExtra(EXTRA_NOTIFICATION_TAG, notificationTag)
            }
        }
    }
}
