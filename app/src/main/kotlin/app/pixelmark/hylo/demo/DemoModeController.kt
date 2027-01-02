package app.pixelmark.hylo.demo

import android.content.Context
import androidx.room.withTransaction
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.prefs.ChatDraftsRepository
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.MessageFavoritesRepository
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.demo.DemoGatewayBackend
import app.pixelmark.hylo.core.network.demo.DemoGatewaySeedData
import app.pixelmark.hylo.core.network.demo.DemoInboxBackend
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.network.demo.DemoModeState
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncScheduler
import app.pixelmark.hylo.system.sync.HyloTeammateKeepAliveService
import app.pixelmark.hylo.system.widget.HyloWidgetUpdater
import app.pixelmark.hylo.system.widget.WidgetInboxCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates atomic entry into and zero-residue exit from Offline Demo Mode (`PLAN` D4).
 */
@Singleton
class DemoModeController internal constructor(
    private val appContext: Context?,
    private val database: HyloDatabase,
    private val preferencesRepository: HyloPreferencesRepository,
    private val chatDraftsRepository: ChatDraftsRepository,
    private val messageFavoritesRepository: MessageFavoritesRepository,
    private val genUiBoardRepository: GenUiBoardRepository,
    private val gatewaySessionEngine: GatewaySessionEngine,
    private val credentialVault: CredentialVault,
    private val demoModeState: DemoModeState,
    private val demoGatewayBackend: DemoGatewayBackend,
    private val demoInboxBackend: DemoInboxBackend,
    private val liveUpdateManager: HyloLiveUpdateManager? = null,
    private val nowEpochMs: () -> Long = { System.currentTimeMillis() },
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        database: HyloDatabase,
        preferencesRepository: HyloPreferencesRepository,
        chatDraftsRepository: ChatDraftsRepository,
        messageFavoritesRepository: MessageFavoritesRepository,
        genUiBoardRepository: GenUiBoardRepository,
        gatewaySessionEngine: GatewaySessionEngine,
        credentialVault: CredentialVault,
        demoModeState: DemoModeState,
        demoGatewayBackend: DemoGatewayBackend,
        demoInboxBackend: DemoInboxBackend,
        liveUpdateManager: HyloLiveUpdateManager,
    ) : this(
        appContext = context,
        database = database,
        preferencesRepository = preferencesRepository,
        chatDraftsRepository = chatDraftsRepository,
        messageFavoritesRepository = messageFavoritesRepository,
        genUiBoardRepository = genUiBoardRepository,
        gatewaySessionEngine = gatewaySessionEngine,
        credentialVault = credentialVault,
        demoModeState = demoModeState,
        demoGatewayBackend = demoGatewayBackend,
        demoInboxBackend = demoInboxBackend,
        liveUpdateManager = liveUpdateManager,
        nowEpochMs = { System.currentTimeMillis() },
    )

    private val mutex = Mutex()

    suspend fun enterDemoMode() {
        mutex.withLock {
            val nowMs = nowEpochMs()
            gatewaySessionEngine.disconnect()
            demoGatewayBackend.reset()
            demoInboxBackend.reset()

            // Arm fail-closed isolation FIRST before writing demo rows or connecting.
            demoModeState.setActive(true)
            preferencesRepository.setDemoModeActive(true)

            appContext?.let { ctx ->
                runCatching { HyloBackgroundSyncScheduler.cancel(ctx) }
                runCatching { HyloTeammateKeepAliveService.markStopRequestedAndStop(ctx) }
            }

            val inboxSeed = demoInboxBackend.buildRoomSeedData(nowMs)
            database.withTransaction {
                wipeDemoRoomRows()
                database.machineDao().upsertAsPrimary(DemoGatewaySeedData.buildDemoMachine(nowMs))
                database.agentProfileDao().upsertAll(DemoGatewaySeedData.buildAgentProfileEntities(nowMs))
                database.chatOrganizationDao().upsertFolder(DemoGatewaySeedData.buildChatFolderEntity(nowMs))
                database.chatOrganizationDao().upsertTag(DemoGatewaySeedData.buildChatTagEntity(nowMs))
                database.sessionSummaryDao().upsertAllRaw(DemoGatewaySeedData.buildSessionSummaryEntities(nowMs))
                database.chatOrganizationDao().attachTag(DemoGatewaySeedData.buildSessionTagCrossRef())
                for (transcript in DemoGatewaySeedData.buildTranscriptCacheEntities(nowMs)) {
                    database.sessionTranscriptCacheDao().upsert(transcript)
                }

                val inboxDao = database.hermesInboxDao()
                inboxDao.upsertServer(inboxSeed.server)
                inboxDao.upsertItems(inboxSeed.items)
                inboxDao.upsertJobRules(inboxSeed.jobRules)
                inboxDao.upsertSchedules(inboxSeed.schedules)
                inboxDao.upsertNotificationEvents(inboxSeed.notificationEvents)
            }

            gatewaySessionEngine.connect(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                force = true,
            )
        }
    }

    suspend fun exitDemoMode() {
        mutex.withLock {
            val machineId = DemoModeConstants.DEMO_MACHINE_ID
            gatewaySessionEngine.disconnect()
            gatewaySessionEngine.clearMachineWatermarks(machineId)
            liveUpdateManager?.clearMachineState(machineId)
            genUiBoardRepository.clearMachine(machineId)

            val hasRemainingRealMachines = database.withTransaction {
                wipeDemoRoomRows()
                database.machineDao().listMachines().any { it.machineId != machineId }
            }

            chatDraftsRepository.clearDraftsForMachine(machineId)
            messageFavoritesRepository.clearForMachine(machineId)
            preferencesRepository.clearLastActiveSession(machineId)
            if (!hasRemainingRealMachines) {
                preferencesRepository.clearPinnedTodayBoard()
                preferencesRepository.clearAllChatDisplayOverrides()
                preferencesRepository.clearAllRoutineAlertOverrides()
            }

            appContext?.let { ctx ->
                WidgetInboxCache.clearMachine(ctx, machineId)
                HyloWidgetUpdater.refreshAllWidgetsAsync(ctx)
            }

            runCatching { credentialVault.deleteCredentials(machineId) }
            runCatching { credentialVault.deleteInboxCredentials(machineId) }

            demoGatewayBackend.reset()
            demoInboxBackend.reset()

            // Clear demo flags LAST so network egress remains fail-closed throughout teardown.
            preferencesRepository.setDemoModeActive(false)
            demoModeState.setActive(false)
        }
    }

    private suspend fun wipeDemoRoomRows() {
        val machineId = DemoModeConstants.DEMO_MACHINE_ID
        val inboxDao = database.hermesInboxDao()
        inboxDao.deletePendingMutationsForMachine(machineId)
        inboxDao.deleteAllItemsForMachine(machineId)
        inboxDao.deleteSeenDeliveriesForMachine(machineId)
        inboxDao.deleteJobRulesForMachine(machineId)
        inboxDao.deleteSchedulesForMachine(machineId)
        inboxDao.deleteNotificationEventsForMachine(machineId)
        inboxDao.deleteServer(machineId)

        database.chatOrganizationDao().deleteAllForMachine(machineId)
        database.sessionTranscriptCacheDao().deleteAllForMachine(machineId)
        database.pendingSubmissionDao().deleteAllForMachine(machineId)
        database.sessionSummaryDao().deleteAllForMachine(machineId)
        database.agentProfileDao().deleteAllForMachine(machineId)
        database.machineDao().deleteAndPromoteNextPrimary(machineId)
    }
}
