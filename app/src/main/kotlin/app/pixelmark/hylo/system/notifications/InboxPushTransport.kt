package app.pixelmark.hylo.system.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.pixelmark.hylo.MainActivity
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.dao.HermesInboxDao
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxSeenDeliveryEntity
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.network.inbox.InboxPushPayloadDto
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncWorker
import kotlinx.coroutines.CancellationException
import java.security.MessageDigest

/**
 * Shared UnifiedPush transport contract used across both `foss` and `play` flavors.
 *
 * Backed by [HyloUnifiedPushTransport] (zero-GMS UnifiedPush distributor broadcasts +
 * RFC 8291 `aes128gcm` E2EE + 49-byte HMAC-SHA256 wake-tickle frames for Hermes Gateway
 * and Hermes Inbox).
 */
interface InboxPushTransport {
    val isSupported: Boolean

    fun findInstalledDistributors(context: Context): List<String>

    fun readConfiguredDistributor(context: Context): String?

    fun registerDistributor(
        context: Context,
        machineId: String,
        distributorPackage: String? = null,
    ): Boolean

    fun unregisterDistributor(
        context: Context,
        distributorPackage: String? = null,
    )
}

/**
 * Pure protocol-level validation helpers for UnifiedPush broadcasts and HTTPS endpoints.
 *
 * Kept free of broadcast receivers or Play-restricted APIs so unit tests run identically
 * across both `foss` and `play` build variants.
 */
object InboxUnifiedPushValidator {
    private const val MAX_ENDPOINT_LENGTH: Int = 1000

    /**
     * Authorizes an incoming UnifiedPush connector broadcast using:
     * 1. Constant-time comparison of the 128-bit per-install instance token.
     * 2. API 34+ `sentFromPackage` match against the configured distributor package when known.
     */
    fun isAuthorizedBroadcast(
        expectedToken: String?,
        expectedDistributor: String?,
        receivedToken: String?,
        senderPackage: String?,
    ): Boolean {
        val expected = expectedToken?.trim().orEmpty()
        val received = receivedToken?.trim().orEmpty()
        if (expected.isEmpty() || received.isEmpty()) return false
        val tokenMatches = MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            received.toByteArray(Charsets.UTF_8),
        )
        if (!tokenMatches) return false
        val distributor = expectedDistributor?.trim().orEmpty()
        if (distributor.isNotEmpty() && !senderPackage.isNullOrBlank() && senderPackage != distributor) {
            return false
        }
        return true
    }

    /**
     * Validates that a distributor-supplied UnifiedPush endpoint is a clean HTTPS URL with:
     * - `https://` scheme
     * - length <= 1000 characters
     * - non-blank host
     * - no embedded userinfo credentials (`user:pass@` or `@`)
     * - no URL fragment (`#...` or trailing `#`)
     * - no whitespace or control characters
     */
    fun isValidHttpsEndpoint(endpoint: String): Boolean {
        if (endpoint.isEmpty() || endpoint.length > MAX_ENDPOINT_LENGTH) return false
        if (!endpoint.startsWith("https://", ignoreCase = true)) return false
        if (endpoint.contains('#')) return false
        if (endpoint.any { it.isWhitespace() || it.isISOControl() }) return false
        val uri = runCatching { endpoint.toUri() }.getOrNull() ?: return false
        val authority = uri.encodedAuthority.orEmpty()
        if (authority.isEmpty() || '@' in authority) return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            !uri.host.isNullOrBlank() &&
            uri.userInfo.isNullOrBlank() &&
            uri.fragment.isNullOrBlank()
    }
}

/**
 * Decoupled background scheduling helper for Hermes Inbox outbox flushes and delta syncs.
 *
 * Stage 3 wiring can register dedicated inbox workers via [onEnqueueMutationFlush] and
 * [onEnqueueDeltaSync]. When unset (e.g. cold receiver launch or tests), falls back to
 * enqueuing a unique one-shot WorkManager job (expedited on Android 12+).
 */
object InboxSyncTrigger {
    const val TAG_MUTATION_FLUSH: String = "hylo_inbox_mutation_flush"
    const val TAG_DELTA_SYNC: String = "hylo_inbox_delta_sync"
    const val TAG_GATEWAY_WAKE_SYNC: String = "hylo_gateway_wake_sync"
    const val UNIQUE_WORK_MUTATION_FLUSH: String = "hylo_inbox_mutation_flush"
    const val UNIQUE_WORK_DELTA_SYNC: String = "hylo_inbox_delta_sync"
    const val UNIQUE_WORK_GATEWAY_WAKE_SYNC: String = "hylo_gateway_wake_sync"
    const val KEY_MACHINE_ID: String = "machine_id"
    const val KEY_INBOX_TRIGGER: String = "inbox_trigger"

    @Volatile
    var onEnqueueMutationFlush: ((Context, String) -> Unit)? = null

    @Volatile
    var onEnqueueDeltaSync: ((Context, String) -> Unit)? = null

    @Volatile
    var onEnqueueGatewayWakeSync: ((Context, String) -> Unit)? = null

    fun enqueueMutationFlush(context: Context, machineId: String) {
        if (DemoModeConstants.isDemoMachineId(machineId)) return
        val hook = onEnqueueMutationFlush
        if (hook != null) {
            runCatching { hook.invoke(context.applicationContext, machineId) }
            return
        }
        enqueueOneShotWork(
            context = context,
            uniqueWorkName = UNIQUE_WORK_MUTATION_FLUSH,
            tag = TAG_MUTATION_FLUSH,
            machineId = machineId,
        )
    }

    fun enqueueDeltaSync(context: Context, machineId: String) {
        if (DemoModeConstants.isDemoMachineId(machineId)) return
        val hook = onEnqueueDeltaSync
        if (hook != null) {
            runCatching { hook.invoke(context.applicationContext, machineId) }
            return
        }
        enqueueOneShotWork(
            context = context,
            uniqueWorkName = UNIQUE_WORK_DELTA_SYNC,
            tag = TAG_DELTA_SYNC,
            machineId = machineId,
        )
    }

    /**
     * Enqueues an expedited one-shot [HyloBackgroundSyncWorker] run in response to a verified
     * 49-byte Hermes Gateway wake-tickle frame so pending approvals and unread replies are
     * fetched from [GatewaySessionEngine] and posted via [HyloLiveUpdateManager].
     */
    fun enqueueGatewayWakeSync(context: Context, machineId: String) {
        if (DemoModeConstants.isDemoMachineId(machineId)) return
        val hook = onEnqueueGatewayWakeSync
        if (hook != null) {
            runCatching { hook.invoke(context.applicationContext, machineId) }
            return
        }
        enqueueOneShotWork(
            context = context,
            uniqueWorkName = UNIQUE_WORK_GATEWAY_WAKE_SYNC,
            tag = TAG_GATEWAY_WAKE_SYNC,
            machineId = machineId,
        )
    }

    private fun enqueueOneShotWork(
        context: Context,
        uniqueWorkName: String,
        tag: String,
        machineId: String,
    ) {
        runCatching {
            val builder = OneTimeWorkRequestBuilder<HyloBackgroundSyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .addTag(tag)
                .setInputData(
                    workDataOf(
                        KEY_MACHINE_ID to machineId,
                        KEY_INBOX_TRIGGER to tag,
                    ),
                )
            // Expedited JobScheduler execution on API 31+ needs no foreground service (Play-safe).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                uniqueWorkName,
                ExistingWorkPolicy.REPLACE,
                builder.build(),
            )
        }
    }
}

/**
 * Posts deduplicated, lockscreen-redacted (`VISIBILITY_PRIVATE`) Hermes Inbox notifications across
 * the 5 canonical channels with signed `MainActivity` deep-links and up to 3 offline-first signed
 * shade actions targeting [InboxNotificationActionReceiver].
 */
object InboxNotificationPoster {
    const val CHANNEL_ALERTS_FAILURES: String = "alerts_failures"
    const val CHANNEL_CRON_RESULTS: String = "cron_results"
    const val CHANNEL_DIGESTS: String = "digests"
    const val CHANNEL_ARTIFACTS_FILES: String = "artifacts_files"
    const val CHANNEL_SYNC_HEALTH: String = "sync_health"

    const val ACTION_OPEN_INBOX: String = "app.pixelmark.hylo.action.OPEN_INBOX"
    const val EXTRA_OPEN_INBOX_MACHINE_ID: String = "app.pixelmark.hylo.extra.OPEN_INBOX_MACHINE_ID"
    const val EXTRA_OPEN_INBOX_ITEM_ID: String = "app.pixelmark.hylo.extra.OPEN_INBOX_ITEM_ID"
    const val EXTRA_OPEN_INBOX_LANE: String = "app.pixelmark.hylo.extra.OPEN_INBOX_LANE"
    const val EXTRA_OPEN_INBOX_BATCH_ID: String = "app.pixelmark.hylo.extra.OPEN_INBOX_BATCH_ID"

    const val PUBLIC_LOCKSCREEN_TITLE: String = "Hermes Inbox"
    const val PUBLIC_LOCKSCREEN_TEXT: String = "New Hermes Inbox update"

    const val LANE_ATTENTION: String = "attention"

    private const val SERVER_VERB_READ: String = "read"
    private const val SERVER_VERB_ARCHIVE: String = "archive"
    private const val SERVER_VERB_SNOOZE_1H: String = "snooze1h"
    private const val SERVER_VERB_MUTE_4H: String = "mute4h"
    private const val SERVER_VERB_MARK_ALL_READ: String = "mark_all_read"
    private const val SERVER_VERB_ARCHIVE_ALL: String = "archive_all"
    private const val SERVER_VERB_OPEN_DIGEST: String = "open_digest"

    private const val NOTIF_ID_NAMESPACE_BIT: Int = 0x4000_0000
    private const val NOTIF_ID_MASK: Long = 0x3FFF_FFFFL

    data class ChannelSpec(
        val id: String,
        val name: String,
        val description: String,
        val importance: Int,
    )

    val ALL_CHANNELS: List<ChannelSpec> = listOf(
        ChannelSpec(
            id = CHANNEL_ALERTS_FAILURES,
            name = "Alerts & Failures",
            description = "Failed cron runs, overdue jobs, delivery errors, lost delegations, and urgent notes.",
            importance = NotificationManager.IMPORTANCE_HIGH,
        ),
        ChannelSpec(
            id = CHANNEL_CRON_RESULTS,
            name = "Cron Results",
            description = "Explicit scheduled job results, snooze returns, and kanban updates.",
            importance = NotificationManager.IMPORTANCE_DEFAULT,
        ),
        ChannelSpec(
            id = CHANNEL_DIGESTS,
            name = "Scheduled Digests",
            description = "Scheduled digest bundles and quiet-hours wake-up summaries.",
            importance = NotificationManager.IMPORTANCE_DEFAULT,
        ),
        ChannelSpec(
            id = CHANNEL_ARTIFACTS_FILES,
            name = "Files & Artifacts",
            description = "Shared chat media files and kanban deliverables.",
            importance = NotificationManager.IMPORTANCE_LOW,
        ),
        ChannelSpec(
            id = CHANNEL_SYNC_HEALTH,
            name = "Source & Sync Health",
            description = "Unreadable Hermes stores and background sync health warnings.",
            importance = NotificationManager.IMPORTANCE_MIN,
        ),
    )

    fun ensureChannelsCreated(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        for (spec in ALL_CHANNELS) {
            val channel = NotificationChannel(spec.id, spec.name, spec.importance).apply {
                description = spec.description
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun normalizeChannelId(raw: String?): String =
        ALL_CHANNELS.firstOrNull { it.id == raw }?.id ?: CHANNEL_CRON_RESULTS

    fun dedupKeyForEvent(eventId: Long): String = "evt-$eventId"

    fun tagForEvent(eventId: Long): String = dedupKeyForEvent(eventId)

    fun notificationIdForEvent(eventId: Long): Int {
        val low = (eventId and NOTIF_ID_MASK).toInt().coerceAtLeast(1)
        return NOTIF_ID_NAMESPACE_BIT or low
    }

    fun resolveLane(channelId: String, payload: InboxPushPayloadDto): String = when {
        channelId == CHANNEL_DIGESTS || payload.batch != null -> InboxItemEntity.LANE_DELIVERY
        channelId == CHANNEL_ALERTS_FAILURES -> LANE_ATTENTION
        channelId == CHANNEL_SYNC_HEALTH -> InboxItemEntity.LANE_ACTIVITY
        else -> InboxItemEntity.LANE_RESULTS
    }

    /**
     * Builds a signed [MainActivity] tap-to-open intent targeting the specific inbox item,
     * digest batch, or lane.
     */
    fun openInboxIntent(
        context: Context,
        machineId: String,
        remoteItemId: Long? = null,
        lane: String = InboxItemEntity.LANE_RESULTS,
        batchId: Long? = null,
    ): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_OPEN_INBOX
        data = buildOpenInboxUri(
            machineId = machineId,
            remoteItemId = remoteItemId,
            lane = lane,
            batchId = batchId,
        )
        addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP,
        )
        putExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN, HyloSystemIntents.getOrCreateInternalToken(context))
        putExtra(EXTRA_OPEN_INBOX_MACHINE_ID, machineId)
        if (remoteItemId != null && remoteItemId > 0L) {
            putExtra(EXTRA_OPEN_INBOX_ITEM_ID, remoteItemId)
        }
        putExtra(EXTRA_OPEN_INBOX_LANE, lane)
        if (batchId != null && batchId > 0L) {
            putExtra(EXTRA_OPEN_INBOX_BATCH_ID, batchId)
        }
    }

    /**
     * Enforces cross-transport deduplication via [HermesInboxDao.markDeliverySeenIfNew] and posts
     * the Android notification if and only if `evt-<eventId>` has not been seen yet.
     *
     * Returns `true` if this event was new and dispatched to the OS notification manager, or
     * `false` if it was invalid or suppressed as a duplicate.
     */
    suspend fun post(
        context: Context,
        hermesInboxDao: HermesInboxDao,
        machineId: String,
        payload: InboxPushPayloadDto,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val cleanMachineId = machineId.trim()
        if (cleanMachineId.isEmpty() || payload.id <= 0L || payload.title.isBlank()) {
            return false
        }

        val dedupKey = dedupKeyForEvent(payload.id)
        val insertedRowId = try {
            hermesInboxDao.markDeliverySeenIfNew(
                InboxSeenDeliveryEntity(
                    machineId = cleanMachineId,
                    dedupKey = dedupKey,
                    seenAtEpochMs = nowMs,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return false
        }
        if (insertedRowId <= 0L) {
            return false
        }

        ensureChannelsCreated(context)
        val notification = buildNotification(context, cleanMachineId, payload)
        val notifTag = tagForEvent(payload.id)
        val notifId = notificationIdForEvent(payload.id)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            try {
                NotificationManagerCompat.from(context).notify(notifTag, notifId, notification)
            } catch (_: SecurityException) {
                // Permission revoked mid-flight; degrade safely without crash.
            }
        }
        return true
    }

    /**
     * Constructs the lockscreen-redacted [Notification] for [payload] with up to 3 signed
     * offline-first shade actions.
     */
    fun buildNotification(
        context: Context,
        machineId: String,
        payload: InboxPushPayloadDto,
    ): Notification {
        val channelId = normalizeChannelId(payload.ch)
        val notifTag = tagForEvent(payload.id)
        val notifId = notificationIdForEvent(payload.id)
        val lane = resolveLane(channelId, payload)

        val contentIntent = openInboxIntent(
            context = context,
            machineId = machineId,
            remoteItemId = payload.item,
            lane = lane,
            batchId = payload.batch,
        )
        val contentPending = PendingIntent.getActivity(
            context,
            notifId,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val publicVersion = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(PUBLIC_LOCKSCREEN_TITLE)
            .setContentText(PUBLIC_LOCKSCREEN_TEXT)
            .build()

        val groupKey = "hylo_inbox:$machineId:$channelId"
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(payload.title.take(140))
            .setContentText(payload.text.take(240))
            .setSubText(payload.job?.let { job -> "${job.n.ifBlank { job.id }} · ${job.p}" })
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setGroup(groupKey)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setCategory(
                when (channelId) {
                    CHANNEL_ALERTS_FAILURES -> NotificationCompat.CATEGORY_ERROR
                    CHANNEL_DIGESTS -> NotificationCompat.CATEGORY_STATUS
                    else -> NotificationCompat.CATEGORY_MESSAGE
                },
            )

        if (channelId == CHANNEL_DIGESTS || payload.batch != null) {
            val style = NotificationCompat.InboxStyle().setBigContentTitle(payload.title.take(140))
            payload.text
                .split(";")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(5)
                .forEach { style.addLine(it) }
            builder.setStyle(style)
        } else if (payload.text.isNotBlank()) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(payload.text.take(300)))
        }

        val allowedVerbs = when {
            channelId == CHANNEL_DIGESTS || payload.batch != null -> listOf(
                SERVER_VERB_MARK_ALL_READ,
                SERVER_VERB_ARCHIVE_ALL,
                SERVER_VERB_OPEN_DIGEST,
            )
            channelId == CHANNEL_ALERTS_FAILURES -> listOf(
                SERVER_VERB_READ,
                SERVER_VERB_SNOOZE_1H,
                SERVER_VERB_MUTE_4H,
            )
            else -> listOf(
                SERVER_VERB_READ,
                SERVER_VERB_ARCHIVE,
                SERVER_VERB_MUTE_4H,
            )
        }

        val effectiveVerbs = payload.actions
            .ifEmpty { allowedVerbs }
            .filter { it in allowedVerbs }
            .distinct()
            .take(3)

        for ((index, verb) in effectiveVerbs.withIndex()) {
            if (verb == SERVER_VERB_OPEN_DIGEST) {
                builder.addAction(0, "Open Digest", contentPending)
                continue
            }

            val (receiverAction, label, isDigestBulk) = when (verb) {
                SERVER_VERB_READ -> Triple(InboxNotificationActionReceiver.ACTION_MARK_READ, "Mark Read", false)
                SERVER_VERB_ARCHIVE -> Triple(InboxNotificationActionReceiver.ACTION_ARCHIVE, "Archive", false)
                SERVER_VERB_SNOOZE_1H -> Triple(InboxNotificationActionReceiver.ACTION_SNOOZE_1H, "Snooze 1h", false)
                SERVER_VERB_MUTE_4H -> Triple(InboxNotificationActionReceiver.ACTION_MUTE_JOB_4H, "Mute 4h", false)
                SERVER_VERB_MARK_ALL_READ -> Triple(InboxNotificationActionReceiver.ACTION_MARK_READ, "Mark All Read", true)
                SERVER_VERB_ARCHIVE_ALL -> Triple(InboxNotificationActionReceiver.ACTION_ARCHIVE, "Archive All", true)
                else -> continue
            }

            val payloadItem = payload.item
            val payloadJob = payload.job
            if (!isDigestBulk &&
                (verb == SERVER_VERB_READ || verb == SERVER_VERB_ARCHIVE || verb == SERVER_VERB_SNOOZE_1H) &&
                (payloadItem == null || payloadItem <= 0L)
            ) {
                continue
            }
            if (verb == SERVER_VERB_MUTE_4H && (payloadJob == null || payloadJob.id.isBlank())) {
                continue
            }
            if (isDigestBulk && payload.memberItemIds.none { it > 0L }) {
                continue
            }

            val actionIntent = InboxNotificationActionReceiver.createSignedActionIntent(
                context = context,
                action = receiverAction,
                machineId = machineId,
                remoteItemId = if (isDigestBulk) null else payloadItem,
                memberItemIds = if (isDigestBulk) payload.memberItemIds else emptyList(),
                profileName = payloadJob?.p,
                jobId = payloadJob?.id,
                jobName = payloadJob?.n,
                notificationId = notifId,
                notificationTag = notifTag,
                eventId = payload.id,
            )
            val requestCode = computeActionRequestCode(notifId, index)
            val actionPending = PendingIntent.getBroadcast(
                context,
                requestCode,
                actionIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, label, actionPending)
        }

        return builder.build()
    }

    private fun computeActionRequestCode(notifId: Int, index: Int): Int {
        val mixed = (notifId * 31) xor (index + 1)
        return (mixed and 0x7FFF_FFFF).coerceAtLeast(1)
    }

    private fun buildOpenInboxUri(
        machineId: String,
        remoteItemId: Long?,
        lane: String,
        batchId: Long?,
    ): Uri {
        val encodedMachine = Uri.encode(machineId)
        val encodedLane = Uri.encode(lane)
        val raw = when {
            batchId != null && batchId > 0L ->
                "hylo://inbox/$encodedMachine/digest/$batchId?lane=$encodedLane"
            remoteItemId != null && remoteItemId > 0L ->
                "hylo://inbox/$encodedMachine/item/$remoteItemId?lane=$encodedLane"
            else ->
                "hylo://inbox/$encodedMachine/lane/$encodedLane"
        }
        return raw.toUri()
    }
}
