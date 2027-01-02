package app.pixelmark.hylo.system.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.genui.state.GenUiBoardLoadState
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.LivingBriefSnapshotExtractor
import app.pixelmark.hylo.core.genui.state.LivingBriefWidgetSnapshot
import app.pixelmark.hylo.core.genui.state.toGenUiGatewayTarget
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.network.sendRpc
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.InboxListParams
import app.pixelmark.hylo.core.protocol.InboxListResult
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.system.notifications.InboxSyncTrigger
import app.pixelmark.hylo.system.widget.HyloWidgetUpdater
import app.pixelmark.hylo.system.widget.WidgetInboxCache
import app.pixelmark.hylo.ui.inbox.HermesInboxRepository

/**
 * Hilt entry point used by [HyloBackgroundSyncWorker].
 *
 * The worker itself MUST keep the exact reflective framework constructor
 * `(Context, WorkerParameters)` — no Hilt constructor injection — because WorkManager
 * instantiates workers reflectively. Dependencies are resolved through this entry point.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface HyloBackgroundSyncEntryPoint {
    fun machineDao(): MachineDao
    fun agentProfileDao(): AgentProfileDao
    fun preferencesRepository(): HyloPreferencesRepository
    fun genUiBoardRepository(): GenUiBoardRepository
    fun gatewaySessionEngine(): GatewaySessionEngine
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface HyloForegroundStateEntryPoint {
    fun liveUpdateManager(): HyloLiveUpdateManager
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface HyloInboxSyncEntryPoint {
    fun hermesInboxRepository(): HermesInboxRepository
}

/**
 * Tier 5A periodic background sync (15-minute floor via [HyloBackgroundSyncScheduler]).
 *
 * Best-effort refresh of:
 * - `inbox.list` unread counts per teammate (cached for the Teammates Quick-DM widget)
 * - the pinned Today/profile Living Board snapshot (`cachedLivingBriefJson`)
 * - all Hylo Home Widgets
 *
 * Never throws unhandled exceptions; returns [Result.retry] only while attempts remain
 * (`runAttemptCount + 1 < MAX_ATTEMPTS`).
 */
class HyloBackgroundSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val entryPoint = resolveEntryPoint() ?: return Result.success()
        return try {
            performSync(entryPoint)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            if (runAttemptCount + 1 < MAX_ATTEMPTS) Result.retry() else Result.success()
        }
    }

    private fun resolveEntryPoint(): HyloBackgroundSyncEntryPoint? {
        entryPointOverride?.let { return it }
        return runCatching {
            EntryPointAccessors.fromApplication(
                applicationContext.applicationContext,
                HyloBackgroundSyncEntryPoint::class.java,
            )
        }.getOrNull()
    }

    private suspend fun performSync(entryPoint: HyloBackgroundSyncEntryPoint): Result {
        val machine = runCatching { entryPoint.machineDao().getPrimaryMachine() }.getOrNull()
            ?: return Result.success()
        if (DemoModeConstants.isDemoMachineId(machine.machineId)) return Result.success()
        if (machine.baseUrl.isBlank()) return Result.success()

        val isExplicitInboxFlush = tags.contains(InboxSyncTrigger.TAG_MUTATION_FLUSH) ||
            tags.contains(InboxSyncTrigger.TAG_DELTA_SYNC)
        val isGatewayWakeSync = tags.contains(InboxSyncTrigger.TAG_GATEWAY_WAKE_SYNC)

        val prefs = runCatching { entryPoint.preferencesRepository().preferences.first() }.getOrNull()
            ?: return Result.success()
        if (prefs.isDemoModeActive) return Result.success()

        // Best-effort Hermes Inbox reconciliation & offline outbox flush (always runs for explicit
        // shade-action flushes / push tickles, and during periodic background sync when paired).
        if (isExplicitInboxFlush || prefs.backgroundPeriodicSyncEnabled) {
            runCatching {
                val inboxRepo = EntryPointAccessors.fromApplication(
                    applicationContext.applicationContext,
                    HyloInboxSyncEntryPoint::class.java,
                ).hermesInboxRepository()
                withTimeoutOrNull(12_000L) {
                    inboxRepo.syncNow(
                        machineId = machine.machineId,
                        includeRulesAndEvents = !tags.contains(InboxSyncTrigger.TAG_MUTATION_FLUSH),
                    )
                }
            }
        }

        if (!prefs.backgroundPeriodicSyncEnabled && !isGatewayWakeSync) return Result.success()

        val profiles = runCatching {
            entryPoint.agentProfileDao().getProfilesForMachine(machine.machineId)
        }.getOrDefault(emptyList())
        val activeProfile = machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        val profileNames = profiles.map { it.profileName }.ifEmpty { listOf(activeProfile) }

        val engine = runCatching { entryPoint.gatewaySessionEngine() }.getOrNull()
        val openedForSync = engine != null && engine.connectionState.value is ConnectionStatus.Disconnected
        try {
            if (engine != null) {
                ensureConnected(engine, machine)
            }

            if (
                engine != null &&
                engine.connectionState.value is ConnectionStatus.Connected &&
                engine.activeMachineId.value == machine.machineId
            ) {
                val liveUpdateManager = if (isGatewayWakeSync) resolveLiveUpdateManager() else null
                if (liveUpdateManager != null) {
                    runCatching {
                        liveUpdateManager.syncApprovalAlerts(engine.pendingServerRequests.value)
                    }
                    runCatching {
                        liveUpdateManager.syncConnectionAlerts(engine.pendingConnectionOperations.value)
                    }
                }
                val existingCounts = WidgetInboxCache.readCounts(applicationContext, machine.machineId)
                val unreadCounts = LinkedHashMap<String, Int>()
                var anyInboxSuccess = false
                for (name in profileNames.take(12)) {
                    val fetchedResult = try {
                        engine.sendRpc<InboxListParams, InboxListResult>(
                            machineId = machine.machineId,
                            method = GatewayMethods.INBOX_LIST,
                            params = InboxListParams(profile = name, limit = 20),
                        ).also { anyInboxSuccess = true }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        null
                    }
                    val fetchedCount = fetchedResult?.unreadCount ?: (existingCounts[name] ?: 0)
                    if (fetchedCount > 0) unreadCounts[name] = fetchedCount
                    if (liveUpdateManager != null && fetchedResult != null && fetchedResult.items.isNotEmpty()) {
                        runCatching {
                            liveUpdateManager.postGatewayWakeUnreadReplies(
                                machineId = machine.machineId,
                                profileName = name,
                                items = fetchedResult.items,
                            )
                        }
                    }
                }
                if (anyInboxSuccess) {
                    WidgetInboxCache.updateCounts(applicationContext, machine.machineId, unreadCounts)
                }
            }

            val repository = entryPoint.genUiBoardRepository()
            val todayBoardId = prefs.pinnedTodayBoardId
            val fallbackProfile = profiles.firstOrNull { !it.pinnedBoardId.isNullOrBlank() }
            val isTodayBoard = !todayBoardId.isNullOrBlank()
            val boardId = todayBoardId ?: fallbackProfile?.pinnedBoardId
            val boardProfile = if (isTodayBoard) {
                prefs.pinnedTodayBoardProfile?.takeIf { it.isNotBlank() } ?: activeProfile
            } else {
                fallbackProfile?.profileName ?: activeProfile
            }
            if (!boardId.isNullOrBlank()) {
                try {
                    val target = machine.toGenUiGatewayTarget(profileOverride = boardProfile)
                    repository.loadOrRefreshBoard(target, boardId, forceRefresh = true)
                    val ready = repository.stateHolderFor(target, boardId).loadState.value
                        as? GenUiBoardLoadState.Ready
                    if (ready != null) {
                        val snapshot = LivingBriefSnapshotExtractor.extract(
                            board = ready.board,
                            blockId = boardId,
                            profileName = boardProfile,
                            isTodayBoard = isTodayBoard,
                        )
                        entryPoint.preferencesRepository().setCachedLivingBriefJson(
                            Json.encodeToString(LivingBriefWidgetSnapshot.serializer(), snapshot),
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    // Best-effort Living Brief refresh; keep the cached snapshot on failure.
                }
            }

            HyloWidgetUpdater.refreshAllWidgetsNow(applicationContext)
            return Result.success()
        } finally {
            if (engine != null && openedForSync) {
                val appInForeground = resolveAppInForeground()
                if (!prefs.keepTeammateAlertsLiveEnabled && !appInForeground) {
                    runCatching { engine.disconnect() }
                }
            }
        }
    }

    private fun resolveLiveUpdateManager(): HyloLiveUpdateManager? {
        liveUpdateManagerOverride?.let { return it }
        return runCatching {
            EntryPointAccessors.fromApplication(
                applicationContext.applicationContext,
                HyloForegroundStateEntryPoint::class.java,
            ).liveUpdateManager()
        }.getOrNull()
    }

    private fun resolveAppInForeground(): Boolean {
        isAppInForegroundOverride?.let { return it.invoke() }
        return resolveLiveUpdateManager()?.isAppInForeground() ?: false
    }

    private suspend fun ensureConnected(engine: GatewaySessionEngine, machine: MachineEntity) {
        when (engine.connectionState.value) {
            is ConnectionStatus.Connected,
            is ConnectionStatus.ReauthRequired,
            -> return
            is ConnectionStatus.Disconnected -> {
                runCatching { engine.connect(machine.machineId, force = false) }
            }
            is ConnectionStatus.Connecting,
            is ConnectionStatus.Reconnecting,
            -> Unit
        }
        withTimeoutOrNull(connectTimeoutMs) {
            engine.connectionState.first {
                it is ConnectionStatus.Connected || it is ConnectionStatus.ReauthRequired
            }
        }
    }

    companion object {
        const val MAX_ATTEMPTS: Int = 3
        const val CONNECT_TIMEOUT_MS: Long = 8_000L

        /** Test seam for the mandatory WorkManager framework-path test. */
        @Volatile
        internal var entryPointOverride: HyloBackgroundSyncEntryPoint? = null

        @Volatile
        internal var connectTimeoutMs: Long = CONNECT_TIMEOUT_MS

        @Volatile
        internal var isAppInForegroundOverride: (() -> Boolean)? = null

        @Volatile
        internal var liveUpdateManagerOverride: HyloLiveUpdateManager? = null
    }
}
