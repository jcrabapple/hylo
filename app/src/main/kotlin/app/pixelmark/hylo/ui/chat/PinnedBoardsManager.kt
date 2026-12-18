package app.pixelmark.hylo.ui.chat

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.genui.state.GenUiBoardLoadState
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.genui.state.LivingBriefSnapshotExtractor
import app.pixelmark.hylo.core.genui.state.LivingBriefWidgetSnapshot
import app.pixelmark.hylo.core.genui.state.toGenUiGatewayTarget
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.putProfilePinnedBoard
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.system.widget.HyloWidgetUpdater
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists and refreshes Phase 5 pinned Living Boards (`P5-5B`).
 *
 * - **Teammate pin:** local Room write (`AgentProfileDao.updatePinnedBoard`) first, then a
 *   best-effort `PUT /api/profiles/{name}/pinned-board`. A stock gateway (`404`/`405`/`501`/`-32601`,
 *   or any transport failure) never fails the local pin.
 * - **Today pin:** `pinnedTodayBoardId` + `pinnedTodayBoardProfile` in DataStore plus a bounded
 *   [LivingBriefWidgetSnapshot] JSON cache for the Home Widget.
 * - Every pin, unpin and in-place refresh requests a debounced widget refresh.
 */
@Singleton
class PinnedBoardsManager internal constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val preferencesRepository: HyloPreferencesRepository,
    private val genUiBoardRepository: GenUiBoardRepository,
    private val restClient: HermesGatewayRestClient?,
    private val requestWidgetRefresh: () -> Unit,
    private val clock: () -> Long,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        preferencesRepository: HyloPreferencesRepository,
        genUiBoardRepository: GenUiBoardRepository,
        restClient: HermesGatewayRestClient,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        preferencesRepository = preferencesRepository,
        genUiBoardRepository = genUiBoardRepository,
        restClient = restClient,
        requestWidgetRefresh = { HyloWidgetUpdater.refreshAllWidgetsAsync(context) },
        clock = System::currentTimeMillis,
    )

    /** Pins [blockId] to [profileName]'s teammate card. Returns `true` when the gateway accepted the sync. */
    suspend fun pinToTeammate(
        machineId: String,
        profileName: String,
        blockId: String,
    ): Boolean {
        val cleanId = blockId.trim().lowercase()
        if (machineId.isBlank() || profileName.isBlank() || cleanId.isEmpty()) return false
        agentProfileDao.updatePinnedBoard(machineId, profileName, cleanId, clock())
        val synced = syncRemote(machineId, profileName, cleanId)
        cacheFallbackBriefIfNoTodayBoard(machineId, profileName, cleanId)
        requestWidgetRefresh()
        return synced
    }

    suspend fun unpinFromTeammate(machineId: String, profileName: String): Boolean {
        if (machineId.isBlank() || profileName.isBlank()) return false
        val previous = agentProfileDao.getProfile(machineId, profileName)?.pinnedBoardId
        agentProfileDao.updatePinnedBoard(machineId, profileName, null, clock())
        val synced = syncRemote(machineId, profileName, null)
        val prefs = preferencesRepository.preferences.first()
        if (prefs.pinnedTodayBoardId == null && previous != null && cachedSnapshot(prefs.cachedLivingBriefJson)?.blockId == previous) {
            preferencesRepository.clearCachedLivingBriefJson()
        }
        requestWidgetRefresh()
        return synced
    }

    /** Pins [blockId] as the Today board and seeds the cached widget snapshot when it is loadable. */
    suspend fun pinToToday(
        machineId: String,
        profileName: String,
        blockId: String,
    ) {
        val cleanId = blockId.trim().lowercase()
        if (cleanId.isEmpty()) return
        preferencesRepository.setPinnedTodayBoard(cleanId, profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME })
        val target = targetFor(machineId, profileName)
        if (target != null) {
            cacheSnapshotFromHolder(target, cleanId, profileName, isTodayBoard = true)
        }
        requestWidgetRefresh()
    }

    suspend fun unpinFromToday() {
        preferencesRepository.clearPinnedTodayBoard()
        requestWidgetRefresh()
    }

    /**
     * Refreshes [blockId] in place (`forceRefresh = true`, never clearing a `Ready` state) and, when it
     * is the active Today board or the fallback primary pinned board, updates the cached widget snapshot.
     */
    suspend fun refreshPinnedBoard(
        target: GenUiGatewayTarget,
        blockId: String,
        profileName: String,
    ) {
        try {
            genUiBoardRepository.loadOrRefreshBoard(target, blockId, forceRefresh = true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return
        }
        onPinnedBoardLoaded(target, blockId, profileName)
    }

    /** Called whenever a pinned board becomes `Ready` or refreshes in place. */
    suspend fun onPinnedBoardLoaded(
        target: GenUiGatewayTarget,
        blockId: String,
        profileName: String,
    ) {
        val prefs = preferencesRepository.preferences.first()
        val cleanId = blockId.trim().lowercase()
        val isToday = prefs.pinnedTodayBoardId == cleanId &&
            (prefs.pinnedTodayBoardProfile == null || prefs.pinnedTodayBoardProfile == profileName)
        val isFallback = prefs.pinnedTodayBoardId == null &&
            agentProfileDao.getProfile(target.machineId, profileName)?.pinnedBoardId == cleanId
        if (!isToday && !isFallback) return
        if (cacheSnapshotFromHolder(target, cleanId, profileName, isTodayBoard = isToday)) {
            requestWidgetRefresh()
        }
    }

    suspend fun targetFor(machineId: String, profileName: String): GenUiGatewayTarget? =
        machineDao.getMachineById(machineId)?.toGenUiGatewayTarget(profileOverride = profileName)

    private suspend fun cacheFallbackBriefIfNoTodayBoard(
        machineId: String,
        profileName: String,
        blockId: String,
    ) {
        if (preferencesRepository.preferences.first().pinnedTodayBoardId != null) return
        val target = targetFor(machineId, profileName) ?: return
        cacheSnapshotFromHolder(target, blockId, profileName, isTodayBoard = false)
    }

    private suspend fun cacheSnapshotFromHolder(
        target: GenUiGatewayTarget,
        blockId: String,
        profileName: String,
        isTodayBoard: Boolean,
    ): Boolean {
        val ready = genUiBoardRepository.stateHolderFor(target, blockId).loadState.value
            as? GenUiBoardLoadState.Ready ?: return false
        val snapshot = LivingBriefSnapshotExtractor.extract(
            board = ready.board,
            blockId = blockId,
            profileName = profileName,
            updatedAtEpochMs = clock(),
            isTodayBoard = isTodayBoard,
        )
        preferencesRepository.setCachedLivingBriefJson(
            Json.encodeToString(LivingBriefWidgetSnapshot.serializer(), snapshot),
        )
        return true
    }

    private fun cachedSnapshot(json: String?): LivingBriefWidgetSnapshot? =
        json?.let { runCatching { Json.decodeFromString(LivingBriefWidgetSnapshot.serializer(), it) }.getOrNull() }

    private suspend fun syncRemote(machineId: String, profileName: String, blockId: String?): Boolean {
        val client = restClient ?: return false
        return try {
            val machine = machineDao.getMachineById(machineId) ?: return false
            client.putProfilePinnedBoard(machine, profileName, blockId).getOrDefault(false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        /**
         * Profiles named by a `cron.changed` / `sessions.changed` push, or `null` when the event carries
         * no profile hint (broadcast: every pinned board refreshes). Non-matching events return `emptySet()`.
         */
        fun touchedProfiles(event: GatewayEvent): Set<String>? = when (event) {
            is GatewayEvent.CronChanged -> {
                val p = event.payload
                val named = buildSet {
                    p.profiles?.let { addAll(it) }
                    p.profile?.takeIf { it.isNotBlank() }?.let { add(it) }
                }.filter { it.isNotBlank() }.toSet()
                named.ifEmpty { null }
            }

            is GatewayEvent.SessionsChanged -> {
                val p = event.payload
                val named = buildSet {
                    p.profiles?.let { addAll(it) }
                    p.changes?.forEach { change -> if (change.profile.isNotBlank()) add(change.profile) }
                }.filter { it.isNotBlank() }.toSet()
                named.ifEmpty { null }
            }

            else -> emptySet()
        }

        fun isPinnedBoardRefreshEvent(event: GatewayEvent): Boolean =
            event is GatewayEvent.CronChanged || event is GatewayEvent.SessionsChanged

        /** `true` when [event] should refresh a pinned board owned by [profileName]. */
        fun eventTouchesProfile(event: GatewayEvent, profileName: String): Boolean {
            if (!isPinnedBoardRefreshEvent(event)) return false
            val touched = touchedProfiles(event) ?: return true
            return profileName in touched
        }
    }
}
