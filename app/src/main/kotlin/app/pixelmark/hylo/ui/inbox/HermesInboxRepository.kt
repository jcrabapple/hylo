package app.pixelmark.hylo.ui.inbox

import app.pixelmark.hylo.core.database.dao.HermesInboxDao
import app.pixelmark.hylo.core.database.dao.INBOX_DEFAULT_LIST_LIMIT
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxItemListRow
import app.pixelmark.hylo.core.database.entity.InboxListItem
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxNotificationEventEntity
import app.pixelmark.hylo.core.database.entity.InboxPendingMutationEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiClient
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiException
import app.pixelmark.hylo.core.network.inbox.HermesInboxJson
import app.pixelmark.hylo.core.network.inbox.HermesInboxSseClient
import app.pixelmark.hylo.core.network.inbox.HermesInboxSseEvent
import app.pixelmark.hylo.core.network.inbox.InboxBulkMutationRequest
import app.pixelmark.hylo.core.network.inbox.InboxDiffDto
import app.pixelmark.hylo.core.network.inbox.InboxDigestFlushResponse
import app.pixelmark.hylo.core.network.inbox.InboxDndRequest
import app.pixelmark.hylo.core.network.inbox.InboxItemDetailDto
import app.pixelmark.hylo.core.network.inbox.InboxItemListDto
import app.pixelmark.hylo.core.network.inbox.InboxJobDto
import app.pixelmark.hylo.core.network.inbox.InboxJobRuleDto
import app.pixelmark.hylo.core.network.inbox.InboxJobRuleUpdateRequest
import app.pixelmark.hylo.core.network.inbox.InboxJobsResponse
import app.pixelmark.hylo.core.network.inbox.InboxMuteRequest
import app.pixelmark.hylo.core.network.inbox.InboxMutationRequest
import app.pixelmark.hylo.core.network.inbox.InboxNotificationEventDto
import app.pixelmark.hylo.core.network.inbox.InboxNotificationsResponse
import app.pixelmark.hylo.core.network.inbox.InboxRulesResponse
import app.pixelmark.hylo.core.network.inbox.InboxRulesUpdateRequest
import app.pixelmark.hylo.core.network.inbox.InboxScheduleDto
import app.pixelmark.hylo.core.network.inbox.InboxScheduleUpdateRequest
import app.pixelmark.hylo.core.network.inbox.InboxSecretRedactor
import app.pixelmark.hylo.core.network.inbox.InboxServerConfig
import app.pixelmark.hylo.core.network.inbox.InboxSummaryResponse
import app.pixelmark.hylo.core.network.inbox.InboxSyncHintKind
import app.pixelmark.hylo.core.security.CredentialVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class PendingJobRuleMutationPayload(
    val profileName: String,
    val jobId: String,
    val update: InboxJobRuleUpdateRequest,
)

private data class PostDeltaMetadata(
    val summary: InboxSummaryResponse?,
    val rules: InboxRulesResponse?,
    val jobs: InboxJobsResponse?,
    val notifications: InboxNotificationsResponse?,
)

/**
 * Offline-first repository coordinating per-machine `hermes-inbox` v2.7+ pairing, delta sync,
 * crash-durable outbox replay, item detail caching, notification rules, and foreground SSE.
 *
 * Tokens and Cloudflare Access secrets live exclusively in [CredentialVault]; metadata and
 * cached items live in Room via [HermesInboxDao].
 */
@Singleton
class HermesInboxRepository internal constructor(
    private val dao: HermesInboxDao,
    private val credentialVault: CredentialVault,
    private val apiClient: HermesInboxApiClient,
    private val sseClient: HermesInboxSseClient,
    private val nowEpochMs: () -> Long,
    private val backgroundDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    @Inject
    constructor(
        dao: HermesInboxDao,
        credentialVault: CredentialVault,
        okHttpClient: OkHttpClient,
    ) : this(
        dao = dao,
        credentialVault = credentialVault,
        apiClient = HermesInboxApiClient(baseOkHttpClient = okHttpClient),
        sseClient = HermesInboxSseClient(baseOkHttpClient = okHttpClient),
        nowEpochMs = { System.currentTimeMillis() },
        backgroundDispatcher = Dispatchers.Default,
    )

    internal constructor(
        dao: HermesInboxDao,
        credentialVault: CredentialVault,
    ) : this(
        dao = dao,
        credentialVault = credentialVault,
        okHttpClient = defaultInboxOkHttpClient(),
    )

    private val outboxMutexes = ConcurrentHashMap<String, Mutex>()
    private val deltaSyncMutexes = ConcurrentHashMap<String, Mutex>()
    private val activeDeltaFlushedItemIds = ConcurrentHashMap<String, MutableSet<Long>>()
    private val autoArchiveLockedByMachine = ConcurrentHashMap<String, MutableStateFlow<Boolean>>()

    private fun outboxMutexFor(machineId: String): Mutex =
        outboxMutexes.computeIfAbsent(machineId) { Mutex() }

    private fun deltaSyncMutexFor(machineId: String): Mutex =
        deltaSyncMutexes.computeIfAbsent(machineId) { Mutex() }

    private fun autoArchiveLockedFlowFor(machineId: String): MutableStateFlow<Boolean> =
        autoArchiveLockedByMachine.computeIfAbsent(machineId) { MutableStateFlow(false) }

    private fun currentEpochSec(): Double = nowEpochMs() / 1_000.0

    // ── Reactive Room Observation ─────────────────────────────────────────

    fun observeServer(machineId: String): Flow<InboxServerEntity?> =
        dao.observeServer(machineId)

    fun observeAutoArchiveLocked(machineId: String): Flow<Boolean> =
        autoArchiveLockedFlowFor(machineId).asStateFlow()

    fun observeUnreadCounts(
        machineId: String,
        nowSec: Double = currentEpochSec(),
    ): Flow<app.pixelmark.hylo.core.database.dao.InboxUnreadCounts> =
        dao.observeUnreadCounts(machineId, nowSec)

    fun observeUnreadCountsByProfile(
        machineId: String,
        nowSec: Double = currentEpochSec(),
    ): Flow<List<app.pixelmark.hylo.core.database.dao.InboxProfileUnreadCount>> =
        dao.observeUnreadCountsByProfile(machineId, nowSec)

    fun observeNextSnoozeExpiry(
        machineId: String,
        nowSec: Double = currentEpochSec(),
    ): Flow<Double?> = dao.observeNextSnoozeExpiry(machineId, nowSec)

    fun observeDistinctProfiles(machineId: String): Flow<List<String>> =
        dao.observeDistinctProfiles(machineId)

    fun observeUnreadInboxCount(
        machineId: String,
        nowSec: Double = currentEpochSec(),
    ): Flow<Int> = dao.observeUnreadInboxCount(machineId, nowSec)

    fun observeUnreadDigestsCount(
        machineId: String,
        nowSec: Double = currentEpochSec(),
    ): Flow<Int> = dao.observeUnreadDigestsCount(machineId, nowSec)

    fun observeUnreadAttentionCount(
        machineId: String,
        nowSec: Double = currentEpochSec(),
    ): Flow<Int> = dao.observeUnreadCounts(machineId, nowSec)
        .map { it.attentionUnread }

    fun observeUnreadExplicitItems(
        machineId: String,
        limit: Int = 20,
        nowSec: Double = currentEpochSec(),
    ): Flow<List<InboxItemListRow>> = dao.observeUnreadExplicitItems(
        machineId = machineId,
        nowSec = nowSec,
        limit = limit,
    )

    fun observeItems(
        machineId: String,
        lane: String,
        filter: String = FILTER_ALL,
        profile: String? = null,
        searchQuery: String = "",
        nowSec: Double = currentEpochSec(),
        typeFilter: String? = null,
        limit: Int = INBOX_DEFAULT_LIST_LIMIT,
    ): Flow<List<InboxItemListRow>> {
        val normalizedLane = lane.trim().lowercase(Locale.ROOT)
        val normalizedFilter = filter.trim().lowercase(Locale.ROOT)
        val normalizedType = typeFilter?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() && it != "all" }
        val normalizedProfile = profile?.trim()?.takeIf { it.isNotEmpty() && !it.equals("all", ignoreCase = true) }
        val trimmedQuery = searchQuery.trim()
        val safeLimit = limit.coerceAtLeast(1)

        val hasExtraPredicates = normalizedProfile != null ||
            trimmedQuery.isNotEmpty() ||
            (normalizedType != null && normalizedLane != InboxItemEntity.LANE_ACTIVITY)

        if (!hasExtraPredicates) {
            return when (normalizedLane) {
                InboxItemEntity.LANE_DELIVERY -> when (normalizedFilter) {
                    FILTER_STARRED -> dao.observeStarredItemsByLane(machineId, InboxItemEntity.LANE_DELIVERY, nowSec, safeLimit)
                    FILTER_ARCHIVE -> dao.observeArchivedItemsByLane(machineId, InboxItemEntity.LANE_DELIVERY, safeLimit)
                    FILTER_DIGESTS, FILTER_REPORTS, FILTER_BRIEFINGS -> dao.observeFilteredItems(
                        machineId = machineId,
                        lane = normalizedLane,
                        filter = normalizedFilter,
                        profile = null,
                        typeFilter = null,
                        searchQuery = "",
                        nowSec = nowSec,
                        limit = safeLimit,
                    )
                    else -> dao.observeDigests(machineId, nowSec, safeLimit)
                }

                InboxItemEntity.LANE_ACTIVITY -> when (normalizedFilter) {
                    FILTER_ATTENTION -> dao.observeAttentionItemsByLane(machineId, InboxItemEntity.LANE_ACTIVITY, nowSec, safeLimit)
                    FILTER_STARRED -> dao.observeStarredItemsByLane(machineId, InboxItemEntity.LANE_ACTIVITY, nowSec, safeLimit)
                    FILTER_ARCHIVE -> dao.observeArchivedItemsByLane(machineId, InboxItemEntity.LANE_ACTIVITY, safeLimit)
                    FILTER_SNOOZED -> dao.observeFilteredItems(
                        machineId = machineId,
                        lane = normalizedLane,
                        filter = normalizedFilter,
                        profile = null,
                        typeFilter = null,
                        searchQuery = "",
                        nowSec = nowSec,
                        limit = safeLimit,
                    )
                    else -> dao.observeItemsByLane(machineId, InboxItemEntity.LANE_ACTIVITY, nowSec, safeLimit)
                }

                else -> when (normalizedFilter) {
                    FILTER_ATTENTION -> dao.observeAttentionItems(machineId, nowSec, safeLimit)
                    FILTER_STARRED -> dao.observeStarredExplicitItems(machineId, nowSec, safeLimit)
                    FILTER_SNOOZED -> dao.observeSnoozedItems(machineId, nowSec, safeLimit)
                    FILTER_ARCHIVE -> dao.observeArchivedExplicitItems(machineId, safeLimit)
                    FILTER_UNREAD,
                    FILTER_KANBAN,
                    FILTER_FILES,
                    FILTER_DIGESTS,
                    FILTER_REPORTS,
                    FILTER_BRIEFINGS,
                    -> dao.observeFilteredItems(
                        machineId = machineId,
                        lane = normalizedLane,
                        filter = normalizedFilter,
                        profile = null,
                        typeFilter = null,
                        searchQuery = "",
                        nowSec = nowSec,
                        limit = safeLimit,
                    )
                    else -> dao.observeUnifiedInboxItems(machineId, nowSec, safeLimit)
                }
            }
        }

        return dao.observeFilteredItems(
            machineId = machineId,
            lane = normalizedLane,
            filter = normalizedFilter,
            profile = normalizedProfile,
            typeFilter = normalizedType,
            searchQuery = trimmedQuery,
            nowSec = nowSec,
            limit = safeLimit,
        )
    }

    fun observeItemDetail(
        machineId: String,
        remoteId: Long,
    ): Flow<InboxItemEntity?> = dao.observeItemByRemoteId(machineId, remoteId)

    fun observeJobRules(machineId: String): Flow<List<InboxJobRuleEntity>> =
        dao.observeJobRules(machineId)

    fun observeSchedules(machineId: String): Flow<List<InboxScheduleEntity>> =
        dao.observeSchedules(machineId)

    fun observeNotificationEvents(
        machineId: String,
        limit: Int = 100,
    ): Flow<List<InboxNotificationEventEntity>> = dao.observeNotificationEvents(machineId, limit)

    fun observePendingMutationCount(machineId: String): Flow<Int> =
        dao.observePendingMutationCount(machineId)

    // ── Pairing & Unpairing ───────────────────────────────────────────────

    suspend fun pairServer(
        machineId: String,
        serverUrl: String,
        pairCode: String,
        deviceName: String,
        allowInsecureLanHttp: Boolean = false,
        cfAccessId: String? = null,
        cfAccessSecret: String? = null,
    ): Result<InboxServerEntity> {
        val cleanMachineId = machineId.trim()
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        val cleanCode = pairCode.trim()
        val cleanDeviceName = deviceName.trim().ifBlank { "Hylo Android" }
        val cleanCfId = cfAccessId?.trim()?.takeIf { it.isNotEmpty() }
        val cleanCfSecret = cfAccessSecret?.trim()?.takeIf { it.isNotEmpty() }

        if (cleanMachineId.isEmpty()) {
            return Result.failure(IllegalArgumentException("Machine ID is required to pair Hermes Inbox"))
        }
        if (normalizedUrl.isEmpty()) {
            return Result.failure(IllegalArgumentException("Server URL is required"))
        }
        if (cleanCode.isEmpty()) {
            return Result.failure(IllegalArgumentException("Pairing code is required"))
        }

        return try {
            val pairResponse = apiClient.pair(
                baseUrl = normalizedUrl,
                pairCode = cleanCode,
                deviceName = cleanDeviceName,
                allowInsecureLanHttp = allowInsecureLanHttp,
                cfAccessId = cleanCfId,
                cfAccessSecret = cleanCfSecret,
                tz = TimeZone.getDefault().id,
            )

            if (!DemoModeConstants.isDemoMachineId(cleanMachineId)) {
                credentialVault.saveInboxDeviceToken(
                    machineId = cleanMachineId,
                    deviceToken = pairResponse.deviceToken,
                )
                if (cleanCfId != null && cleanCfSecret != null) {
                    credentialVault.saveInboxCfAccess(
                        machineId = cleanMachineId,
                        clientId = cleanCfId,
                        clientSecret = cleanCfSecret,
                    )
                } else {
                    credentialVault.clearInboxCfAccess(cleanMachineId)
                }
            }

            val serverEntity = InboxServerEntity(
                machineId = cleanMachineId,
                serverUrl = normalizedUrl,
                deviceId = pairResponse.id,
                deviceName = cleanDeviceName,
                allowInsecureLanHttp = allowInsecureLanHttp,
                hasCfAccess = cleanCfId != null && cleanCfSecret != null,
                lastSyncRev = 0L,
                rulesVersion = 1,
                lastSyncedAtEpochMs = 0L,
                lastSyncError = null,
                pushEnabled = false,
                pushCryptoMode = pairResponse.pushCrypto.ifBlank { "aes128gcm" },
            )
            dao.upsertServer(serverEntity)

            // Best-effort initial sync; pairing remains persisted even if the first sync hiccups.
            syncNow(cleanMachineId, includeRulesAndEvents = true)

            Result.success(dao.getServer(cleanMachineId) ?: serverEntity)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    suspend fun unpairServer(machineId: String): Result<Unit> {
        return try {
            val isDemo = DemoModeConstants.isDemoMachineId(machineId)
            val server = dao.getServer(machineId)
            val config = server?.let { buildServerConfig(machineId, it) }
            if (!isDemo && server != null && config != null && server.deviceId.isNotBlank() && !config.bearerToken.isNullOrBlank()) {
                try {
                    apiClient.revokeDevice(
                        deviceId = server.deviceId,
                        serverConfig = config,
                    )
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Throwable) {
                    // Best-effort remote revoke: local credentials and DB rows are always wiped.
                }
            }

            if (!isDemo) {
                credentialVault.deleteInboxCredentials(machineId)
            }
            clearPendingMutations(machineId)
            dao.deleteAllItemsForMachine(machineId)
            dao.deleteSeenDeliveriesForMachine(machineId)
            dao.deleteJobRulesForMachine(machineId)
            dao.deleteSchedulesForMachine(machineId)
            dao.deleteNotificationEventsForMachine(machineId)
            dao.deleteServer(machineId)
            Result.success(Unit)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    // ── Delta Sync & Outbox Replay ────────────────────────────────────────

    suspend fun syncNow(
        machineId: String,
        includeRulesAndEvents: Boolean = true,
    ): Result<Unit> {
        val (server, config) = deltaSyncMutexFor(machineId).withLock {
            val server = dao.getServer(machineId)
                ?: return Result.failure(
                    IllegalStateException("Hermes Inbox is not paired for machine $machineId"),
                )
            val config = buildServerConfig(machineId, server)
            if (config.bearerToken.isNullOrBlank()) {
                val err = HermesInboxApiException.Unauthorized(
                    message = "Hermes Inbox device token is missing; pair again",
                )
                recordSyncError(server, err)
                return Result.failure(err)
            }

            val flushedDuringDelta = ConcurrentHashMap.newKeySet<Long>()
            try {
                // 1. Flush crash-durable offline mutation outbox before pulling deltas,
                //    then release outboxMutexFor so user triage actions can flush concurrently
                //    with multi-page delta fetches.
                outboxMutexFor(machineId).withLock {
                    flushPendingMutationsLocked(machineId, config)
                    activeDeltaFlushedItemIds[machineId] = flushedDuringDelta
                }

                // 2. Bounded delta sync loop over GET /api/sync?since_rev=...
                var cursorRev = server.lastSyncRev
                var rulesVersion = server.rulesVersion
                var rehydratedForRules = false
                var pages = 0
                while (pages < MAX_SYNC_PAGES) {
                    pages++
                    val response = apiClient.sync(
                        sinceRev = cursorRev,
                        limit = SYNC_PAGE_LIMIT,
                        serverConfig = config,
                    )
                    if (
                        !rehydratedForRules &&
                        server.lastSyncRev > 0L &&
                        cursorRev > 0L &&
                        response.rulesVersion != server.rulesVersion
                    ) {
                        rehydratedForRules = true
                        cursorRev = 0L
                        rulesVersion = response.rulesVersion
                        continue
                    }
                    if (response.items.isNotEmpty()) {
                        dao.mergeSyncedItemsPage(
                            machineId = machineId,
                            remoteIds = response.items.map { it.id },
                            protectedIds = flushedDuringDelta,
                        ) { pendingItemIds, existingByRemoteId ->
                            response.items.map { dto ->
                                mapListDtoToEntity(
                                    machineId = machineId,
                                    dto = dto,
                                    existing = existingByRemoteId[dto.id],
                                    preserveLocalFlags = dto.id in pendingItemIds,
                                )
                            }
                        }
                    }
                    if (response.gone.isNotEmpty()) {
                        dao.deleteItemsByRemoteIds(machineId, response.gone)
                    }

                    val advancedRev = maxOf(cursorRev, response.nextRev)
                    rulesVersion = response.rulesVersion
                    val stalled = response.more &&
                        advancedRev == cursorRev &&
                        response.items.isEmpty() &&
                        response.gone.isEmpty()
                    cursorRev = advancedRev
                    if (!response.more || stalled) {
                        break
                    }
                }

                dao.updateSyncCursor(
                    machineId = machineId,
                    lastSyncRev = cursorRev,
                    rulesVersion = rulesVersion,
                    lastSyncedAtEpochMs = nowEpochMs(),
                    lastSyncError = null,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (throwable: Throwable) {
                recordSyncError(server, throwable)
                return Result.failure(throwable)
            } finally {
                activeDeltaFlushedItemIds.remove(machineId, flushedDuringDelta)
            }

            server to config
        }

        // 3. Concurrent post-delta metadata fan-out outside deltaSyncMutexFor(machineId) so
        // subsequent syncs and offline outbox flushes do not block behind optional HTTP fetches.
        return try {
            val metadata = coroutineScope {
                val summaryDeferred = async {
                    tryOptionalApi { apiClient.getSummary(serverConfig = config) }
                }
                val rulesDeferred = if (includeRulesAndEvents) {
                    async { tryOptionalApi { apiClient.getRules(serverConfig = config) } }
                } else {
                    null
                }
                val jobsDeferred = if (includeRulesAndEvents) {
                    async { tryOptionalApi { apiClient.getJobs(serverConfig = config) } }
                } else {
                    null
                }
                val notificationsDeferred = if (includeRulesAndEvents) {
                    async {
                        tryOptionalApi {
                            apiClient.getNotifications(since = 0L, limit = 100, serverConfig = config)
                        }
                    }
                } else {
                    null
                }
                PostDeltaMetadata(
                    summary = summaryDeferred.await(),
                    rules = rulesDeferred?.await(),
                    jobs = jobsDeferred?.await(),
                    notifications = notificationsDeferred?.await(),
                )
            }

            // Skip persistence if the server was unpaired while post-delta HTTP calls were in flight.
            var currentServer = dao.getServer(machineId) ?: return Result.success(Unit)

            // 4. Persist fetched metadata in deterministic order: summary -> jobs -> rules/schedules -> notifications.
            metadata.summary?.let { summary ->
                val autoArchive = summary.autoArchive
                dao.updateAutoArchiveDays(
                    machineId = machineId,
                    autoArchiveDays = autoArchive?.days,
                )
                autoArchiveLockedFlowFor(machineId).value = autoArchive?.locked == true
            }
            metadata.summary?.notify?.let { notify ->
                val hasPendingMuteAll = dao.hasPendingMutationOfKind(
                    machineId = machineId,
                    kind = InboxPendingMutationEntity.KIND_MUTE_ALL,
                )
                val latestServer = dao.getServer(machineId) ?: currentServer
                dao.updateNotifySummary(
                    machineId = machineId,
                    muteAllUntilEpochSec = if (hasPendingMuteAll) {
                        latestServer.muteAllUntilEpochSec
                    } else {
                        notify.muteAllUntil
                    },
                    dndHard = notify.dndHard,
                    quietBreakthrough = latestServer.quietBreakthrough,
                    heldQuietCount = notify.heldQuiet,
                    heldDigestCount = notify.heldDigest,
                    nextDigestAtEpochSec = notify.digestNextAt,
                )
                currentServer = dao.getServer(machineId) ?: latestServer
            }

            if (includeRulesAndEvents) {
                val rulesResponse = metadata.rules
                val jobsResponse = metadata.jobs
                val notificationsResponse = metadata.notifications

                val rulesByJobKey: Map<Pair<String, String>, InboxJobRuleDto> = rulesResponse
                    ?.jobs
                    ?.associateBy { rule ->
                        rule.profile.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME } to rule.jobId
                    }
                    .orEmpty()

                val jobNamesByKey = LinkedHashMap<Pair<String, String>, String>()
                if (jobsResponse != null) {
                    val nowMs = nowEpochMs()
                    val mappedJobs = jobsResponse.jobs.map { jobDto ->
                        val profileKey = jobDto.profile.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                        jobNamesByKey[profileKey to jobDto.id] = jobDto.name
                        mapJobDtoToEntity(
                            machineId = machineId,
                            dto = jobDto,
                            ruleOverride = rulesByJobKey[profileKey to jobDto.id],
                            nowMs = nowMs,
                        )
                    }
                    val hasPendingJobRule = dao.hasPendingMutationOfKind(
                        machineId = machineId,
                        kind = InboxPendingMutationEntity.KIND_JOB_RULE,
                    )
                    if (!hasPendingJobRule) {
                        dao.replaceJobRules(machineId, mappedJobs)
                    }
                }

                if (rulesResponse != null) {
                    val mappedSchedules = rulesResponse.schedules.map { scheduleDto ->
                        mapScheduleDtoToEntity(machineId, scheduleDto)
                    }
                    dao.replaceSchedules(machineId, mappedSchedules)

                    val hasPendingMuteAll = dao.hasPendingMutationOfKind(
                        machineId = machineId,
                        kind = InboxPendingMutationEntity.KIND_MUTE_ALL,
                    )
                    val latestServer = dao.getServer(machineId) ?: currentServer
                    dao.updateNotifySummary(
                        machineId = machineId,
                        muteAllUntilEpochSec = if (hasPendingMuteAll) {
                            latestServer.muteAllUntilEpochSec
                        } else {
                            rulesResponse.muteAllUntil ?: latestServer.muteAllUntilEpochSec
                        },
                        dndHard = rulesResponse.dnd.hard,
                        quietBreakthrough = rulesResponse.global.quietBreakthrough.ifBlank {
                            latestServer.quietBreakthrough
                        },
                        heldQuietCount = latestServer.heldQuietCount,
                        heldDigestCount = rulesResponse.digestPreview?.count ?: latestServer.heldDigestCount,
                        nextDigestAtEpochSec = rulesResponse.digestPreview?.nextAt ?: latestServer.nextDigestAtEpochSec,
                    )
                }

                if (notificationsResponse != null) {
                    val mappedEvents = notificationsResponse.events.map { eventDto ->
                        mapNotificationEventDtoToEntity(
                            machineId = machineId,
                            dto = eventDto,
                            jobNamesByKey = jobNamesByKey,
                        )
                    }
                    dao.replaceNotificationEvents(machineId, mappedEvents)
                }
            }

            Result.success(Unit)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            recordSyncError(server, throwable)
            Result.failure(throwable)
        }
    }

    // ── Item Detail Fetching & Caching ────────────────────────────────────

    suspend fun fetchItemDetail(
        machineId: String,
        remoteId: Long,
    ): Result<InboxItemEntity> {
        val server = dao.getServer(machineId)
            ?: return Result.failure(
                IllegalStateException("Hermes Inbox is not paired for machine $machineId"),
            )
        val config = buildServerConfig(machineId, server)
        if (config.bearerToken.isNullOrBlank()) {
            return Result.failure(
                HermesInboxApiException.Unauthorized(message = "Missing Hermes Inbox device token"),
            )
        }

        return try {
            val detail = apiClient.getItemDetail(itemId = remoteId, serverConfig = config)
            val saved = dao.mergeFetchedItemDetail(
                machineId = machineId,
                remoteId = remoteId,
            ) { hasPendingItemMutation, existing ->
                mapDetailDtoToEntity(
                    machineId = machineId,
                    dto = detail,
                    existing = existing,
                    preserveLocalFlags = hasPendingItemMutation,
                )
            }
            Result.success(saved)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    // ── Offline-First Item Mutations ──────────────────────────────────────

    suspend fun setItemRead(
        machineId: String,
        remoteId: Long,
        read: Boolean,
    ): Result<Unit> = enqueueItemStateMutation(
        machineId = machineId,
        remoteId = remoteId,
        request = InboxMutationRequest(read = read),
        transformLocal = { item ->
            val nextWoke = if (read) null else item.wokeAtEpochSec
            item.copy(
                read = read,
                wokeAtEpochSec = nextWoke,
                effectiveSortSec = InboxItemEntity.computeEffectiveSortSec(item.tsEpochSec, nextWoke),
            )
        },
    )

    suspend fun setItemStarred(
        machineId: String,
        remoteId: Long,
        starred: Boolean,
    ): Result<Unit> = enqueueItemStateMutation(
        machineId = machineId,
        remoteId = remoteId,
        request = InboxMutationRequest(starred = starred),
        transformLocal = { item -> item.copy(starred = starred) },
    )

    suspend fun setItemArchived(
        machineId: String,
        remoteId: Long,
        archived: Boolean,
    ): Result<Unit> = enqueueItemStateMutation(
        machineId = machineId,
        remoteId = remoteId,
        request = InboxMutationRequest(archived = archived),
        transformLocal = { item ->
            val nextWoke = if (archived) null else item.wokeAtEpochSec
            item.copy(
                archived = archived,
                snoozedUntilEpochSec = if (archived) null else item.snoozedUntilEpochSec,
                wokeAtEpochSec = nextWoke,
                autoArchiveExempt = if (!archived) true else item.autoArchiveExempt,
                effectiveSortSec = InboxItemEntity.computeEffectiveSortSec(item.tsEpochSec, nextWoke),
            )
        },
    )

    suspend fun snoozeItem(
        machineId: String,
        remoteId: Long,
        snoozedUntilEpochSec: Double?,
    ): Result<Unit> {
        val cleanUntil = snoozedUntilEpochSec?.takeIf { it.isFinite() && it > 0.0 }
        val request = if (cleanUntil == null) {
            InboxMutationRequest(clearSnooze = true)
        } else {
            InboxMutationRequest(snoozedUntil = cleanUntil)
        }
        return enqueueItemStateMutation(
            machineId = machineId,
            remoteId = remoteId,
            request = request,
            transformLocal = { item ->
                val nextWoke = if (cleanUntil != null) null else item.wokeAtEpochSec
                item.copy(
                    snoozedUntilEpochSec = cleanUntil,
                    wokeAtEpochSec = nextWoke,
                    autoArchiveExempt = if (cleanUntil == null) true else item.autoArchiveExempt,
                    effectiveSortSec = InboxItemEntity.computeEffectiveSortSec(item.tsEpochSec, nextWoke),
                )
            },
        )
    }

    suspend fun bulkMutateItems(
        machineId: String,
        remoteIds: List<Long>,
        action: String,
        snoozedUntilEpochSec: Double? = null,
    ): Result<Int> {
        val distinctIds = remoteIds.distinct()
        if (distinctIds.isEmpty()) return Result.success(0)
        val normalizedAction = action.trim().lowercase(Locale.ROOT)
        val cleanUntil = if (normalizedAction == "snooze") {
            snoozedUntilEpochSec?.takeIf { it.isFinite() && it > 0.0 }
        } else {
            null
        }
        if (normalizedAction == "snooze" && cleanUntil == null) {
            return Result.failure(IllegalArgumentException("Snooze action requires a valid future timestamp"))
        }
        return try {
            distinctIds.chunked(BULK_MUTATION_MAX_IDS).forEach { chunk ->
                val bulkRequest = InboxBulkMutationRequest(
                    action = normalizedAction,
                    ids = chunk,
                    snoozedUntil = cleanUntil,
                )
                val mutation = InboxPendingMutationEntity(
                    machineId = machineId,
                    remoteItemId = null,
                    kind = InboxPendingMutationEntity.KIND_BULK_ACTION,
                    payloadJson = bulkRequest.toJsonObject().toString(),
                    createdAtEpochMs = nowEpochMs(),
                )
                dao.applyBulkActionAndEnqueueMutation(
                    machineId = machineId,
                    action = normalizedAction,
                    remoteIds = chunk,
                    snoozedUntilEpochSec = cleanUntil,
                    mutation = mutation,
                )
            }
            tryFlushPendingMutations(machineId)
            Result.success(distinctIds.size)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    suspend fun markReadByRemoteIds(
        machineId: String,
        remoteIds: List<Long>,
    ): Result<Int> = bulkMutateItems(
        machineId = machineId,
        remoteIds = remoteIds,
        action = "read",
    )

    suspend fun markAllReadInLane(
        machineId: String,
        lane: String,
    ): Result<Unit> {
        val normalizedLane = lane.trim().lowercase(Locale.ROOT)
        return try {
            val nowSec = currentEpochSec()
            val targetIds = when (normalizedLane) {
                InboxItemEntity.LANE_DELIVERY ->
                    dao.getUnreadRemoteIdsInLane(machineId, InboxItemEntity.LANE_DELIVERY, nowSec)
                InboxItemEntity.LANE_ACTIVITY ->
                    dao.getUnreadRemoteIdsInLane(machineId, InboxItemEntity.LANE_ACTIVITY, nowSec)
                else ->
                    dao.getUnreadRemoteIdsInLane(machineId, InboxItemEntity.LANE_RESULTS, nowSec) +
                        dao.getUnreadRemoteIdsInLane(machineId, InboxItemEntity.LANE_DELIVERY, nowSec)
            }
            markReadByRemoteIds(machineId, targetIds).map { }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    // ── Notification Rule Mutations ───────────────────────────────────────

    suspend fun muteAll(
        machineId: String,
        durationSeconds: Double?,
    ): Result<Unit> {
        return try {
            val cleanDuration = durationSeconds?.takeIf { it > 0.0 }
            val optimisticUntil = cleanDuration?.let { currentEpochSec() + it }
            val server = dao.getServer(machineId)
            if (server != null) {
                dao.updateNotifySummary(
                    machineId = machineId,
                    muteAllUntilEpochSec = optimisticUntil,
                    dndHard = server.dndHard,
                    quietBreakthrough = server.quietBreakthrough,
                    heldQuietCount = server.heldQuietCount,
                    heldDigestCount = server.heldDigestCount,
                    nextDigestAtEpochSec = server.nextDigestAtEpochSec,
                )
            }

            val muteRequest = if (cleanDuration == null) {
                InboxMuteRequest(clear = true)
            } else {
                InboxMuteRequest(forSeconds = cleanDuration)
            }
            dao.enqueueMutation(
                InboxPendingMutationEntity(
                    machineId = machineId,
                    remoteItemId = null,
                    kind = InboxPendingMutationEntity.KIND_MUTE_ALL,
                    payloadJson = HermesInboxJson.encodeToString(
                        InboxMuteRequest.serializer(),
                        muteRequest,
                    ),
                    createdAtEpochMs = nowEpochMs(),
                ),
            )
            tryFlushPendingMutations(machineId)
            Result.success(Unit)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    suspend fun setHardDnd(
        machineId: String,
        enabled: Boolean,
    ): Result<Unit> {
        val server = dao.getServer(machineId)
            ?: return Result.failure(
                IllegalStateException("Hermes Inbox is not paired for machine $machineId"),
            )
        val config = buildServerConfig(machineId, server)
        dao.updateNotifySummary(
            machineId = machineId,
            muteAllUntilEpochSec = server.muteAllUntilEpochSec,
            dndHard = enabled,
            quietBreakthrough = server.quietBreakthrough,
            heldQuietCount = server.heldQuietCount,
            heldDigestCount = server.heldDigestCount,
            nextDigestAtEpochSec = server.nextDigestAtEpochSec,
        )

        return try {
            apiClient.setDnd(
                request = InboxDndRequest(
                    hard = enabled,
                    clear = !enabled && server.muteAllUntilEpochSec == null,
                ),
                serverConfig = config,
            )
            Result.success(Unit)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            dao.updateNotifySummary(
                machineId = machineId,
                muteAllUntilEpochSec = server.muteAllUntilEpochSec,
                dndHard = server.dndHard,
                quietBreakthrough = server.quietBreakthrough,
                heldQuietCount = server.heldQuietCount,
                heldDigestCount = server.heldDigestCount,
                nextDigestAtEpochSec = server.nextDigestAtEpochSec,
            )
            Result.failure(throwable)
        }
    }

    suspend fun setQuietBreakthrough(
        machineId: String,
        level: String,
    ): Result<Unit> {
        val cleanLevel = level.trim().ifBlank { "critical" }
        val server = dao.getServer(machineId)
            ?: return Result.failure(
                IllegalStateException("Hermes Inbox is not paired for machine $machineId"),
            )
        val config = buildServerConfig(machineId, server)
        dao.updateNotifySummary(
            machineId = machineId,
            muteAllUntilEpochSec = server.muteAllUntilEpochSec,
            dndHard = server.dndHard,
            quietBreakthrough = cleanLevel,
            heldQuietCount = server.heldQuietCount,
            heldDigestCount = server.heldDigestCount,
            nextDigestAtEpochSec = server.nextDigestAtEpochSec,
        )

        return try {
            apiClient.updateRules(
                request = InboxRulesUpdateRequest(quietBreakthrough = cleanLevel),
                serverConfig = config,
            )
            Result.success(Unit)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            dao.updateNotifySummary(
                machineId = machineId,
                muteAllUntilEpochSec = server.muteAllUntilEpochSec,
                dndHard = server.dndHard,
                quietBreakthrough = server.quietBreakthrough,
                heldQuietCount = server.heldQuietCount,
                heldDigestCount = server.heldDigestCount,
                nextDigestAtEpochSec = server.nextDigestAtEpochSec,
            )
            Result.failure(throwable)
        }
    }

    suspend fun updateSchedules(
        machineId: String,
        schedules: List<InboxScheduleEntity>,
    ): Result<Unit> {
        val previous = dao.observeSchedules(machineId).first()
        val server = dao.getServer(machineId)
        val normalized = schedules.map { it.copy(machineId = machineId) }
        return try {
            dao.replaceSchedules(machineId, normalized)
            if (server != null) {
                val config = buildServerConfig(machineId, server)
                val previousById = previous.associateBy { it.scheduleId }
                val changed = normalized.filter { candidate ->
                    val old = previousById[candidate.scheduleId]
                    old == null ||
                        old.enabled != candidate.enabled ||
                        old.startMinute != candidate.startMinute ||
                        old.endMinute != candidate.endMinute ||
                        old.weekdayMask != candidate.weekdayMask ||
                        old.timezone != candidate.timezone ||
                        old.label != candidate.label
                }
                for (schedule in changed) {
                    apiClient.updateSchedule(
                        scheduleId = schedule.scheduleId,
                        request = InboxScheduleUpdateRequest(
                            enabled = schedule.enabled,
                            startMin = schedule.startMinute,
                            endMin = schedule.endMinute,
                            days = schedule.weekdayMask,
                            tz = schedule.timezone.ifBlank { null },
                            name = schedule.label.ifBlank { null },
                        ),
                        serverConfig = config,
                    )
                }
            }
            Result.success(Unit)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            dao.replaceSchedules(machineId, previous)
            Result.failure(throwable)
        }
    }

    suspend fun flushDigestNow(machineId: String): Result<InboxDigestFlushResponse> {
        val server = dao.getServer(machineId)
            ?: return Result.failure(
                IllegalStateException("Hermes Inbox is not paired for machine $machineId"),
            )
        val config = buildServerConfig(machineId, server)
        return try {
            val response = apiClient.flushDigest(serverConfig = config)
            dao.updateNotifySummary(
                machineId = machineId,
                muteAllUntilEpochSec = server.muteAllUntilEpochSec,
                dndHard = server.dndHard,
                quietBreakthrough = server.quietBreakthrough,
                heldQuietCount = server.heldQuietCount,
                heldDigestCount = 0,
                nextDigestAtEpochSec = server.nextDigestAtEpochSec,
            )
            Result.success(response)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    suspend fun updateJobRule(
        machineId: String,
        profileName: String,
        jobId: String,
        update: InboxJobRuleUpdateRequest,
    ): Result<Unit> {
        return try {
            val existing = dao.getJobRule(machineId, profileName, jobId)
            if (existing != null) {
                val updatedRule = applyJobRuleUpdate(
                    existing = existing,
                    update = update,
                    nowSec = currentEpochSec(),
                    nowMs = nowEpochMs(),
                )
                dao.upsertJobRule(updatedRule)
            }

            val payload = PendingJobRuleMutationPayload(
                profileName = profileName,
                jobId = jobId,
                update = update,
            )
            dao.enqueueMutation(
                InboxPendingMutationEntity(
                    machineId = machineId,
                    remoteItemId = null,
                    kind = InboxPendingMutationEntity.KIND_JOB_RULE,
                    payloadJson = HermesInboxJson.encodeToString(
                        PendingJobRuleMutationPayload.serializer(),
                        payload,
                    ),
                    createdAtEpochMs = nowEpochMs(),
                ),
            )
            tryFlushPendingMutations(machineId)
            Result.success(Unit)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    // ── Foreground SSE ────────────────────────────────────────────────────

    fun startForegroundSse(
        machineId: String,
        scope: CoroutineScope,
    ): Job = scope.launch(backgroundDispatcher) {
        val syncSignal = Channel<Unit>(Channel.CONFLATED)
        val pendingIncludeRulesAndEvents = AtomicBoolean(false)

        fun requestCoalescedSync(includeRulesAndEvents: Boolean) {
            if (includeRulesAndEvents) {
                pendingIncludeRulesAndEvents.set(true)
            }
            syncSignal.trySend(Unit)
        }

        val syncWorker = launch {
            for (signal in syncSignal) {
                val includeRules = pendingIncludeRulesAndEvents.getAndSet(false)
                syncNow(machineId, includeRulesAndEvents = includeRules)
            }
        }

        try {
            var lastEventId: Long? = null
            var backoffMs = SSE_INITIAL_BACKOFF_MS

            while (isActive) {
                val server = dao.getServer(machineId) ?: break
                val config = buildServerConfig(machineId, server)
                if (config.bearerToken.isNullOrBlank()) {
                    break
                }

                var stopReconnects = false
                try {
                    sseClient.observeEvents(
                        lastEventId = lastEventId,
                        serverConfig = config,
                    ).collect { event ->
                        when (event) {
                            is HermesInboxSseEvent.Connected -> {
                                backoffMs = SSE_INITIAL_BACKOFF_MS
                                event.cursor?.let { lastEventId = it }
                                val latestRev = event.rev
                                val cachedServer = dao.getServer(machineId)
                                if (latestRev != null && cachedServer != null && latestRev > cachedServer.lastSyncRev) {
                                    requestCoalescedSync(includeRulesAndEvents = false)
                                }
                            }

                            is HermesInboxSseEvent.SyncHint -> {
                                backoffMs = SSE_INITIAL_BACKOFF_MS
                                event.eventId?.let { lastEventId = it }
                                val includeRules = event.kind == InboxSyncHintKind.RULES ||
                                    event.kind == InboxSyncHintKind.NOTIFICATION
                                requestCoalescedSync(includeRulesAndEvents = includeRules)
                            }

                            is HermesInboxSseEvent.Ping -> Unit

                            is HermesInboxSseEvent.Error -> {
                                if (event.cause is HermesInboxApiException.Unauthorized ||
                                    event.cause is HermesInboxApiException.SecurityBlocked
                                ) {
                                    stopReconnects = true
                                }
                            }

                            is HermesInboxSseEvent.Disconnected -> Unit
                        }
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Throwable) {
                    // Transient stream failure; loop retries with exponential backoff.
                }

                if (stopReconnects || !isActive) {
                    break
                }
                delay(backoffMs)
                backoffMs = (backoffMs * 2L).coerceAtMost(SSE_MAX_BACKOFF_MS)
            }
        } finally {
            syncSignal.close()
            syncWorker.cancel()
        }
    }

    // ── Internal Helpers ──────────────────────────────────────────────────

    private suspend fun enqueueItemStateMutation(
        machineId: String,
        remoteId: Long,
        request: InboxMutationRequest,
        transformLocal: (InboxItemEntity) -> InboxItemEntity,
    ): Result<Unit> {
        return try {
            val mutation = InboxPendingMutationEntity(
                machineId = machineId,
                remoteItemId = remoteId,
                kind = InboxPendingMutationEntity.KIND_ITEM_STATE,
                payloadJson = HermesInboxJson.encodeToString(
                    InboxMutationRequest.serializer(),
                    request,
                ),
                createdAtEpochMs = nowEpochMs(),
            )
            dao.applyItemStateAndEnqueueMutation(
                machineId = machineId,
                remoteId = remoteId,
                mutation = mutation,
                transformLocal = transformLocal,
            )
            tryFlushPendingMutations(machineId)
            Result.success(Unit)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        }
    }

    private suspend fun tryFlushPendingMutations(machineId: String) {
        outboxMutexFor(machineId).withLock {
            val server = dao.getServer(machineId) ?: return
            val config = buildServerConfig(machineId, server)
            if (config.bearerToken.isNullOrBlank()) return
            try {
                flushPendingMutationsLocked(machineId, config)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                // Offline or transient server failure: mutations stay queued in Room for next sync.
            }
        }
    }

    private suspend fun flushPendingMutationsLocked(
        machineId: String,
        config: InboxServerConfig,
    ) {
        while (true) {
            val batch = dao.getPendingMutations(machineId, limit = OUTBOX_BATCH_LIMIT)
            if (batch.isEmpty()) break

            for (mutation in batch) {
                try {
                    replaySingleMutation(machineId, mutation, config)
                    activeDeltaFlushedItemIds[machineId]?.let { flushedIds ->
                        val affectedIds = extractAffectedItemIds(mutation)
                        if (affectedIds.isNotEmpty()) {
                            flushedIds.addAll(affectedIds)
                        }
                    }
                    dao.deleteMutation(mutation.mutationId)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (httpError: HermesInboxApiException.HttpError) {
                    if (httpError.statusCode in PERMANENT_CLIENT_ERROR_CODES) {
                        dao.deleteMutation(mutation.mutationId)
                    } else {
                        dao.markMutationAttempt(
                            mutationId = mutation.mutationId,
                            lastError = InboxSecretRedactor.redact(httpError.message ?: "HTTP ${httpError.statusCode}"),
                        )
                        throw httpError
                    }
                } catch (throwable: Throwable) {
                    dao.markMutationAttempt(
                        mutationId = mutation.mutationId,
                        lastError = InboxSecretRedactor.redact(throwable.message ?: "Mutation replay failed"),
                    )
                    throw throwable
                }
            }

            if (batch.size < OUTBOX_BATCH_LIMIT) {
                break
            }
        }
    }

    private fun extractAffectedItemIds(mutation: InboxPendingMutationEntity): List<Long> {
        mutation.remoteItemId?.let { return listOf(it) }
        if (mutation.kind == InboxPendingMutationEntity.KIND_BULK_READ ||
            mutation.kind == InboxPendingMutationEntity.KIND_BULK_ACTION
        ) {
            return runCatching {
                HermesInboxJson.decodeFromString(
                    InboxBulkMutationRequest.serializer(),
                    mutation.payloadJson,
                ).ids.orEmpty()
            }.getOrDefault(emptyList())
        }
        return emptyList()
    }

    private suspend fun replaySingleMutation(
        machineId: String,
        mutation: InboxPendingMutationEntity,
        config: InboxServerConfig,
    ) {
        when (mutation.kind) {
            InboxPendingMutationEntity.KIND_ITEM_STATE -> {
                val remoteId = mutation.remoteItemId ?: return
                val request = runCatching {
                    HermesInboxJson.decodeFromString(
                        InboxMutationRequest.serializer(),
                        mutation.payloadJson,
                    )
                }.getOrNull() ?: return
                apiClient.mutateItem(
                    itemId = remoteId,
                    request = request,
                    serverConfig = config,
                )
            }

            InboxPendingMutationEntity.KIND_BULK_READ -> {
                val request = runCatching {
                    HermesInboxJson.decodeFromString(
                        InboxBulkMutationRequest.serializer(),
                        mutation.payloadJson,
                    )
                }.getOrNull() ?: return
                apiClient.bulkMutate(
                    request = request,
                    serverConfig = config,
                )
            }

            InboxPendingMutationEntity.KIND_BULK_ACTION -> {
                val request = runCatching {
                    HermesInboxJson.decodeFromString(
                        InboxBulkMutationRequest.serializer(),
                        mutation.payloadJson,
                    )
                }.getOrNull() ?: return
                val action = request.action.trim().lowercase(Locale.ROOT)
                val isSnoozeAction = action == "snooze" || action == "unsnooze"
                if (action == "snooze") {
                    val targetSec = request.snoozedUntil
                    if (targetSec == null || !targetSec.isFinite() || targetSec <= currentEpochSec()) {
                        // Drop expired snooze mutation cleanly so delta sync reconciles server state.
                        return
                    }
                }
                val serverSupportsBulkSnooze = if (isSnoozeAction) {
                    dao.getServer(machineId)?.supportsBulkSnooze
                } else {
                    null
                }
                if (isSnoozeAction && serverSupportsBulkSnooze == false) {
                    replayBulkSnoozePerItem(request = request, config = config)
                    return
                }
                try {
                    apiClient.bulkMutate(
                        request = request,
                        serverConfig = config,
                    )
                    if (isSnoozeAction && serverSupportsBulkSnooze != true) {
                        dao.updateSupportsBulkSnooze(machineId, true)
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (httpError: HermesInboxApiException.HttpError) {
                    if (isSnoozeAction &&
                        (httpError.statusCode == 400 || httpError.statusCode == 422) &&
                        isUnsupportedBulkSnoozeError(httpError.responseBody)
                    ) {
                        dao.updateSupportsBulkSnooze(machineId, false)
                        replayBulkSnoozePerItem(request = request, config = config)
                    } else {
                        throw httpError
                    }
                }
            }

            InboxPendingMutationEntity.KIND_JOB_RULE -> {
                val payload = runCatching {
                    HermesInboxJson.decodeFromString(
                        PendingJobRuleMutationPayload.serializer(),
                        mutation.payloadJson,
                    )
                }.getOrNull() ?: return
                apiClient.setJobRule(
                    profile = payload.profileName,
                    jobId = payload.jobId,
                    request = payload.update,
                    serverConfig = config,
                )
            }

            InboxPendingMutationEntity.KIND_MUTE_ALL -> {
                val request = runCatching {
                    HermesInboxJson.decodeFromString(
                        InboxMuteRequest.serializer(),
                        mutation.payloadJson,
                    )
                }.getOrNull() ?: return
                val response = apiClient.muteAll(
                    request = request,
                    serverConfig = config,
                )
                val server = dao.getServer(machineId)
                if (server != null) {
                    val resolvedMuteUntil = if (request.clear) {
                        null
                    } else {
                        response.muteAllUntil ?: server.muteAllUntilEpochSec
                    }
                    dao.updateNotifySummary(
                        machineId = machineId,
                        muteAllUntilEpochSec = resolvedMuteUntil,
                        dndHard = server.dndHard,
                        quietBreakthrough = server.quietBreakthrough,
                        heldQuietCount = server.heldQuietCount,
                        heldDigestCount = server.heldDigestCount,
                        nextDigestAtEpochSec = server.nextDigestAtEpochSec,
                    )
                }
            }
        }
    }

    private suspend fun replayBulkSnoozePerItem(
        request: InboxBulkMutationRequest,
        config: InboxServerConfig,
    ) {
        val targetIds = request.ids.orEmpty().distinct()
        if (targetIds.isEmpty()) return
        val action = request.action.trim().lowercase(Locale.ROOT)
        val perItemRequest = if (action == "unsnooze") {
            InboxMutationRequest(clearSnooze = true)
        } else {
            val targetSec = request.snoozedUntil
                ?.takeIf { it.isFinite() && it > currentEpochSec() }
                ?: return
            InboxMutationRequest(snoozedUntil = targetSec)
        }
        for (itemId in targetIds) {
            try {
                apiClient.mutateItem(
                    itemId = itemId,
                    request = perItemRequest,
                    serverConfig = config,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (httpError: HermesInboxApiException.HttpError) {
                if (httpError.statusCode == 404 || httpError.statusCode == 410) {
                    continue
                }
                throw httpError
            }
        }
    }

    private fun isUnsupportedBulkSnoozeError(responseBody: String): Boolean {
        val lower = responseBody.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return true
        val isSnoozeValueError = lower.contains("snoozed_until") ||
            lower.contains("past") ||
            lower.contains("expired") ||
            lower.contains("future") ||
            lower.contains("timestamp") ||
            lower.contains("clock")
        if (isSnoozeValueError) return false
        return lower.contains("bad action") ||
            lower.contains("unknown") ||
            lower.contains("unsupported") ||
            lower.contains("invalid action") ||
            lower.contains("invalid_action")
    }

    private suspend fun clearPendingMutations(machineId: String) {
        while (true) {
            val pending = dao.getPendingMutations(machineId, limit = OUTBOX_BATCH_LIMIT)
            if (pending.isEmpty()) break
            for (mutation in pending) {
                dao.deleteMutation(mutation.mutationId)
            }
        }
    }

    private suspend fun buildServerConfig(
        machineId: String,
        server: InboxServerEntity,
    ): InboxServerConfig {
        if (DemoModeConstants.isDemoMachineId(machineId)) {
            return InboxServerConfig(
                baseUrl = server.serverUrl,
                bearerToken = DemoModeConstants.DEMO_SENTINEL_TOKEN,
                allowInsecureLanHttp = false,
            )
        }
        val credentials = credentialVault.getInboxCredentials(machineId)
        return InboxServerConfig(
            baseUrl = server.serverUrl,
            bearerToken = credentials?.deviceToken,
            cfAccessClientId = credentials?.cfAccess?.clientId,
            cfAccessClientSecret = credentials?.cfAccess?.clientSecret,
            allowInsecureLanHttp = server.allowInsecureLanHttp,
        )
    }

    private suspend fun recordSyncError(
        server: InboxServerEntity,
        throwable: Throwable,
    ) {
        val redactedMessage = InboxSecretRedactor.redact(
            throwable.message?.takeIf { it.isNotBlank() } ?: throwable::class.java.simpleName,
        )
        dao.updateSyncCursor(
            machineId = server.machineId,
            lastSyncRev = server.lastSyncRev,
            rulesVersion = server.rulesVersion,
            lastSyncedAtEpochMs = server.lastSyncedAtEpochMs,
            lastSyncError = redactedMessage,
        )
    }

    private suspend inline fun <T> tryOptionalApi(block: () -> T): T? =
        try {
            block()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            null
        }

    private fun mapListDtoToEntity(
        machineId: String,
        dto: InboxItemListDto,
        existing: InboxItemEntity?,
        preserveLocalFlags: Boolean = false,
    ): InboxItemEntity {
        val classifiedLane = classifyLane(
            source = dto.source,
            dtoLane = dto.lane,
            noise = dto.noise,
        )
        val category = extractCategory(dto.extra, dto.source)
        val local = if (preserveLocalFlags) existing else null
        return InboxItemEntity(
            localId = existing?.localId ?: 0L,
            machineId = machineId,
            remoteId = dto.id,
            source = dto.source,
            sourceRef = existing?.sourceRef.orEmpty(),
            lane = classifiedLane,
            category = category,
            title = dto.title,
            summary = dto.summary,
            body = existing?.body,
            bodyContentType = existing?.bodyContentType ?: InboxItemEntity.BODY_TYPE_MARKDOWN,
            status = dto.status,
            attention = dto.attention != 0,
            noise = dto.noise != 0,
            groupKey = dto.groupKey,
            groupLabel = dto.groupLabel,
            profileName = dto.profile.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME },
            tsEpochSec = dto.ts,
            read = local?.read ?: (dto.read != 0),
            starred = local?.starred ?: (dto.starred != 0),
            archived = local?.archived ?: (dto.archived != 0),
            snoozedUntilEpochSec = if (local != null) local.snoozedUntilEpochSec else dto.snoozedUntil?.takeIf { it > 0.0 },
            model = dto.model ?: existing?.model,
            costUsd = dto.costUsd ?: existing?.costUsd,
            tokensIn = existing?.tokensIn,
            tokensOut = existing?.tokensOut,
            diffJson = existing?.diffJson,
            extraJson = dto.extra.toString(),
            rev = dto.rev ?: existing?.rev ?: 0L,
            touchAtEpochSec = dto.touchAt ?: dto.ts,
            hasFullBody = existing?.hasFullBody ?: false,
            wokeAtEpochSec = if (local != null) local.wokeAtEpochSec else dto.wokeAt?.takeIf { it > 0.0 },
            readAtEpochSec = dto.readAt?.takeIf { it > 0.0 } ?: existing?.readAtEpochSec,
            autoArchiveExempt = local?.autoArchiveExempt ?: (dto.autoArchiveExempt?.let { it != 0 } ?: false),
            effectiveSortSec = InboxItemEntity.computeEffectiveSortSec(
                tsEpochSec = dto.ts,
                wokeAtEpochSec = if (local != null) local.wokeAtEpochSec else dto.wokeAt?.takeIf { it > 0.0 },
            ),
        )
    }

    private fun mapDetailDtoToEntity(
        machineId: String,
        dto: InboxItemDetailDto,
        existing: InboxItemEntity?,
        preserveLocalFlags: Boolean = false,
    ): InboxItemEntity {
        val classifiedLane = existing?.lane ?: classifyLane(
            source = dto.source,
            dtoLane = null,
            noise = dto.noise,
        )
        val category = extractCategory(dto.extra, dto.source)
        val bodyContentType = detectBodyContentType(dto.body, dto.extra)
        val diffJson = dto.diff?.let { diff ->
            HermesInboxJson.encodeToString(InboxDiffDto.serializer(), diff)
        }
        val local = if (preserveLocalFlags) existing else null
        return InboxItemEntity(
            localId = existing?.localId ?: 0L,
            machineId = machineId,
            remoteId = dto.id,
            source = dto.source,
            sourceRef = dto.sourceRef,
            lane = classifiedLane,
            category = category,
            title = dto.title,
            summary = dto.summary,
            body = dto.body,
            bodyContentType = bodyContentType,
            status = dto.status,
            attention = dto.attention != 0,
            noise = dto.noise != 0,
            groupKey = dto.groupKey,
            groupLabel = dto.groupLabel,
            profileName = dto.profile.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME },
            tsEpochSec = dto.ts,
            read = local?.read ?: (dto.read != 0),
            starred = local?.starred ?: (dto.starred != 0),
            archived = local?.archived ?: (dto.archived != 0),
            snoozedUntilEpochSec = if (local != null) local.snoozedUntilEpochSec else dto.snoozedUntil?.takeIf { it > 0.0 },
            model = dto.model ?: existing?.model,
            costUsd = dto.costUsd ?: existing?.costUsd,
            tokensIn = dto.tokensIn,
            tokensOut = dto.tokensOut,
            diffJson = diffJson,
            extraJson = dto.extra.toString(),
            rev = existing?.rev ?: 0L,
            touchAtEpochSec = existing?.touchAtEpochSec ?: dto.ts,
            hasFullBody = true,
            wokeAtEpochSec = if (local != null) local.wokeAtEpochSec else dto.wokeAt?.takeIf { it > 0.0 },
            readAtEpochSec = dto.readAt?.takeIf { it > 0.0 } ?: existing?.readAtEpochSec,
            autoArchiveExempt = local?.autoArchiveExempt ?: (dto.autoArchiveExempt?.let { it != 0 } ?: false),
            effectiveSortSec = InboxItemEntity.computeEffectiveSortSec(
                tsEpochSec = dto.ts,
                wokeAtEpochSec = if (local != null) local.wokeAtEpochSec else dto.wokeAt?.takeIf { it > 0.0 },
            ),
        )
    }

    private fun mapJobDtoToEntity(
        machineId: String,
        dto: InboxJobDto,
        ruleOverride: InboxJobRuleDto?,
        nowMs: Long,
    ): InboxJobRuleEntity {
        val manualClassOverride = ruleOverride?.classOverride
            ?: if (dto.classSource.equals("manual", ignoreCase = true) || dto.jobClass != dto.inferredClass) {
                dto.jobClass
            } else {
                null
            }
        return InboxJobRuleEntity(
            machineId = machineId,
            profileName = dto.profile.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME },
            jobId = dto.id,
            jobName = dto.name,
            scheduleDisplay = dto.schedule.orEmpty(),
            deliverDisplay = dto.deliver.orEmpty(),
            inferredClass = dto.inferredClass,
            classOverride = manualClassOverride,
            classReason = dto.classReason,
            classConfidence = dto.classConfidence,
            mode = dto.mode,
            mutedUntilEpochSec = dto.muteUntil,
            alwaysPushFailures = dto.alwaysPushFailures ?: true,
            collapseRepeatAlerts = dto.collapseRepeatAlerts,
            excludeNoise = dto.excludeNoise,
            runs24h = dto.stats24h.runs,
            failed24h = dto.stats24h.failed,
            cost30dUsd = dto.stats.cost30dUsd.takeIf { it > 0.0 },
            lastStatus = dto.lastStatus,
            failureStreak = dto.failureStreak,
            updatedAtEpochMs = ruleOverride?.updatedAt?.takeIf { it > 0.0 }?.let { (it * 1_000.0).toLong() } ?: nowMs,
        )
    }

    private fun mapScheduleDtoToEntity(
        machineId: String,
        dto: InboxScheduleDto,
    ): InboxScheduleEntity = InboxScheduleEntity(
        machineId = machineId,
        scheduleId = dto.id,
        kind = dto.type,
        label = dto.name,
        enabled = dto.enabled,
        startMinute = dto.startMin,
        endMinute = dto.endMin,
        weekdayMask = dto.days,
        timezone = dto.tz.ifBlank { "UTC" },
        slotMinute = if (dto.type == InboxScheduleEntity.KIND_DIGEST) dto.startMin else null,
    )

    private fun mapNotificationEventDtoToEntity(
        machineId: String,
        dto: InboxNotificationEventDto,
        jobNamesByKey: Map<Pair<String, String>, String>,
    ): InboxNotificationEventEntity {
        val resolvedLabel = dto.jobId?.let { jobId ->
            val profileKey = dto.profile?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                ?: MachineEntity.DEFAULT_PROFILE_NAME
            jobNamesByKey[profileKey to jobId]
        } ?: dto.source
        return InboxNotificationEventEntity(
            machineId = machineId,
            eventId = dto.id,
            itemId = dto.itemId,
            profileName = dto.profile,
            jobId = dto.jobId,
            jobLabel = resolvedLabel,
            title = dto.title,
            channel = dto.channel,
            decision = dto.decision,
            reason = dto.reason,
            createdAtEpochSec = dto.createdAt,
        )
    }

    private fun applyJobRuleUpdate(
        existing: InboxJobRuleEntity,
        update: InboxJobRuleUpdateRequest,
        nowSec: Double,
        nowMs: Long,
    ): InboxJobRuleEntity {
        if (update.reset) {
            return existing.copy(
                classOverride = null,
                mode = InboxJobRuleEntity.MODE_FAILURES,
                mutedUntilEpochSec = null,
                alwaysPushFailures = true,
                collapseRepeatAlerts = true,
                excludeNoise = true,
                updatedAtEpochMs = nowMs,
            )
        }
        val reqClassOverride = update.classOverride
        val reqMode = update.mode
        val reqMuteForSeconds = update.muteForSeconds
        val reqMuteUntil = update.muteUntil
        val reqAlwaysPushFailures = update.alwaysPushFailures
        val nextClassOverride = when {
            update.clearClassOverride -> null
            reqClassOverride != null -> reqClassOverride
            else -> existing.classOverride
        }
        val nextMode = when {
            update.clearMode -> InboxJobRuleEntity.MODE_FAILURES
            reqMode != null -> reqMode
            else -> existing.mode
        }
        val nextMuteUntil = when {
            update.clearMute -> null
            reqMuteForSeconds != null -> nowSec + reqMuteForSeconds
            reqMuteUntil != null -> reqMuteUntil
            else -> existing.mutedUntilEpochSec
        }
        val nextAlwaysPushFailures = when {
            update.clearAlwaysPushFailures -> true
            reqAlwaysPushFailures != null -> reqAlwaysPushFailures
            else -> existing.alwaysPushFailures
        }
        return existing.copy(
            classOverride = nextClassOverride,
            mode = nextMode,
            mutedUntilEpochSec = nextMuteUntil,
            alwaysPushFailures = nextAlwaysPushFailures,
            collapseRepeatAlerts = update.collapseRepeatAlerts ?: existing.collapseRepeatAlerts,
            excludeNoise = update.excludeNoise ?: existing.excludeNoise,
            updatedAtEpochMs = nowMs,
        )
    }

    companion object {
        const val FILTER_ALL: String = "all"
        const val FILTER_UNREAD: String = "unread"
        const val FILTER_ATTENTION: String = "attention"
        const val FILTER_KANBAN: String = "kanban"
        const val FILTER_FILES: String = "files"
        const val FILTER_STARRED: String = "starred"
        const val FILTER_SNOOZED: String = "snoozed"
        const val FILTER_ARCHIVE: String = "archive"
        const val FILTER_DIGESTS: String = "digests"
        const val FILTER_REPORTS: String = "reports"
        const val FILTER_BRIEFINGS: String = "briefings"

        const val TYPE_DIGEST: String = "digest"
        const val TYPE_REPORT: String = "report"
        const val TYPE_BRIEFING: String = "briefing"
        const val TYPE_KANBAN: String = "kanban"
        const val TYPE_FILES: String = "files"
        const val TYPE_ROUTINE: String = "routine"

        private const val BULK_MUTATION_MAX_IDS: Int = 5_000
        private const val SYNC_PAGE_LIMIT: Int = 200
        private const val MAX_SYNC_PAGES: Int = 25
        private const val OUTBOX_BATCH_LIMIT: Int = 100
        private const val FTS_SEARCH_LIMIT: Int = 200
        private const val SSE_INITIAL_BACKOFF_MS: Long = 1_000L
        private const val SSE_MAX_BACKOFF_MS: Long = 30_000L
        private const val MAX_CHAT_BODY_CHARS: Int = 2_000
        private const val MAX_ERROR_CHARS: Int = 1_200
        private const val MAX_OUTPUT_CHARS: Int = 1_500

        private val PERMANENT_CLIENT_ERROR_CODES = setOf(400, 404, 405, 409, 410, 422)
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val EXCESS_BLANK_LINES_REGEX = Regex("\\n{3,}")

        private fun defaultInboxOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        internal fun classifyLane(
            source: String,
            dtoLane: String?,
            noise: Int,
        ): String {
            val normalizedSource = source.trim().lowercase(Locale.ROOT)
            val normalizedDtoLane = dtoLane?.trim()?.lowercase(Locale.ROOT)
            return when {
                normalizedDtoLane == InboxItemEntity.LANE_ACTIVITY -> InboxItemEntity.LANE_ACTIVITY
                normalizedDtoLane == InboxItemEntity.LANE_DELIVERY -> InboxItemEntity.LANE_DELIVERY
                normalizedSource == "delivery" -> InboxItemEntity.LANE_DELIVERY
                normalizedDtoLane == InboxItemEntity.LANE_RESULTS -> InboxItemEntity.LANE_RESULTS
                noise != 0 -> InboxItemEntity.LANE_ACTIVITY
                else -> InboxItemEntity.LANE_RESULTS
            }
        }

        internal fun extractCategory(
            extra: JsonObject,
            source: String,
        ): String {
            val extraCategory = (extra["category"] as? JsonPrimitive)
                ?.contentOrNull
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            return extraCategory ?: source
        }

        internal fun detectBodyContentType(
            body: String,
            extra: JsonObject = JsonObject(emptyMap()),
        ): String {
            val declared = (extra["content_type"] as? JsonPrimitive)?.contentOrNull
                ?: (extra["contentType"] as? JsonPrimitive)?.contentOrNull
                ?: (extra["mime_type"] as? JsonPrimitive)?.contentOrNull
            val lowerDeclared = declared?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (lowerDeclared.contains("html")) {
                return InboxItemEntity.BODY_TYPE_HTML
            }
            if (lowerDeclared == "text/plain" || lowerDeclared == "plain") {
                return InboxItemEntity.BODY_TYPE_PLAIN
            }

            val trimmedLower = body.trimStart().lowercase(Locale.ROOT)
            return if (
                trimmedLower.startsWith("<html") ||
                trimmedLower.startsWith("<!doctype") ||
                trimmedLower.startsWith("<div") ||
                trimmedLower.startsWith("<table") ||
                trimmedLower.startsWith("<style")
            ) {
                InboxItemEntity.BODY_TYPE_HTML
            } else {
                InboxItemEntity.BODY_TYPE_MARKDOWN
            }
        }

        internal fun isDigestItem(item: InboxListItem): Boolean =
            item.lane == InboxItemEntity.LANE_DELIVERY

        internal fun matchesContentType(item: InboxListItem, type: String): Boolean {
            val cat = item.category.trim().lowercase(Locale.ROOT)
            val src = item.source.trim().lowercase(Locale.ROOT)
            return when (type.trim().lowercase(Locale.ROOT)) {
                TYPE_DIGEST, "digests" -> cat == "digest" || cat == "digests" || (src == "delivery" && (cat.isEmpty() || cat == "delivery"))
                TYPE_REPORT, "reports" -> cat == "report" || cat == "reports"
                TYPE_BRIEFING, "briefings" -> cat == "briefing" || cat == "briefings"
                TYPE_KANBAN -> src == "kanban" || cat == "kanban"
                TYPE_FILES, "file", "artifact", "artifacts" ->
                    src == "artifact" || src == "artifacts" || src == "file" || src == "files" ||
                        cat == "artifact" || cat == "file" || cat == "files"
                TYPE_ROUTINE, "cron", "scheduler" ->
                    src == "cron" || src == "scheduler" || cat == "cron" || cat == "routine" || cat == "scheduler"
                else -> true
            }
        }

        /**
         * Builds a concise, context-rich Hylo chat prompt for discussing an inbox report, digest,
         * or attention item with the active agent.
         */
        fun buildDiscussInChatPrompt(item: InboxListItem): String {
            val kindLabel = when {
                item.category.equals("digest", ignoreCase = true) -> "digest"
                item.category.equals("report", ignoreCase = true) -> "report"
                item.category.equals("briefing", ignoreCase = true) -> "briefing"
                item.lane == InboxItemEntity.LANE_DELIVERY -> "delivery"
                else -> "inbox item"
            }
            val cleanTitle = item.title.trim().ifBlank { "Untitled $kindLabel" }

            return buildString {
                append("Let's discuss this Hermes Inbox ")
                append(kindLabel)
                append(": \"")
                append(cleanTitle)
                append("\".")

                val metaParts = buildList {
                    if (item.source.isNotBlank()) add("Source: ${item.source}")
                    if (item.groupLabel.isNotBlank()) add("Group: ${item.groupLabel}")
                    if (item.profileName.isNotBlank()) add("Profile: ${item.profileName}")
                    if (item.status.isNotBlank()) add("Status: ${item.status}")
                    if (item.attention) add("Needs attention")
                }
                if (metaParts.isNotEmpty()) {
                    append("\n\n")
                    append(metaParts.joinToString(separator = " · "))
                }

                val cleanSummary = item.summary.trim()
                if (cleanSummary.isNotEmpty()) {
                    append("\n\nSummary:\n")
                    append(cleanSummary)
                }

                val fullEntity = item as? InboxItemEntity
                val rawBody = fullEntity?.body?.trim().orEmpty()
                if (rawBody.isNotEmpty()) {
                    val readableBody = if (fullEntity?.bodyContentType == InboxItemEntity.BODY_TYPE_HTML) {
                        stripHtmlTags(rawBody)
                    } else {
                        rawBody
                    }
                    if (readableBody.isNotEmpty()) {
                        append("\n\nDetails:\n")
                        append(truncateWithEllipsis(readableBody, MAX_CHAT_BODY_CHARS))
                    }
                }

                append("\n\n")
                val isAlert = item.attention ||
                    item.status.equals("error", ignoreCase = true) ||
                    item.status.equals("failed", ignoreCase = true)
                if (isAlert) {
                    append("Please diagnose what needs attention and recommend concrete next steps.")
                } else {
                    append("Please highlight the key takeaways and suggest any follow-up actions.")
                }
            }
        }

        /**
         * Builds a concise, context-rich Hylo chat prompt for investigating a failing or noisy
         * scheduled Hermes routine.
         */
        fun buildInvestigateRoutinePrompt(
            jobName: String,
            schedule: String,
            errorText: String?,
            lastOutput: String?,
        ): String {
            val cleanName = jobName.trim().ifBlank { "Unnamed routine" }
            val cleanSchedule = schedule.trim()
            val cleanError = errorText?.trim().orEmpty()
            val cleanOutput = lastOutput?.trim().orEmpty()

            return buildString {
                append("Please investigate the Hermes routine \"")
                append(cleanName)
                append("\".")

                if (cleanSchedule.isNotEmpty()) {
                    append("\nSchedule: ")
                    append(cleanSchedule)
                }

                if (cleanError.isNotEmpty()) {
                    append("\n\nLast error:\n")
                    append(truncateWithEllipsis(cleanError, MAX_ERROR_CHARS))
                }

                if (cleanOutput.isNotEmpty()) {
                    append("\n\nRecent output:\n")
                    append(truncateWithEllipsis(cleanOutput, MAX_OUTPUT_CHARS))
                }

                append("\n\nDiagnose the likely root cause, check whether a script or config update is needed, and propose a concrete fix.")
            }
        }

        private fun stripHtmlTags(html: String): String =
            HTML_TAG_REGEX.replace(html, " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .lines()
                .joinToString("\n") { it.trim() }
                .let { EXCESS_BLANK_LINES_REGEX.replace(it, "\n\n") }
                .trim()

        private fun truncateWithEllipsis(text: String, maxChars: Int): String {
            if (text.length <= maxChars) return text
            return text.take(maxChars).trimEnd() + "\n… [truncated]"
        }
    }
}
