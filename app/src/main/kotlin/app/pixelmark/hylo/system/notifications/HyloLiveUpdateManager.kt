package app.pixelmark.hylo.system.notifications

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationKey
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.PendingConnectionOperation
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.network.ServerRequestTransport
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.network.di.GatewayEngineScope
import app.pixelmark.hylo.core.network.getCronJobRuns
import app.pixelmark.hylo.core.network.listCronJobs
import app.pixelmark.hylo.core.network.listEventTriggerDeliveries
import app.pixelmark.hylo.core.network.listEventTriggers
import app.pixelmark.hylo.core.network.sendRpc
import app.pixelmark.hylo.core.protocol.ApprovalRequestParams
import app.pixelmark.hylo.core.protocol.CronChangedPayload
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.GatewayPushPayloadDto
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.core.protocol.InboxListParams
import app.pixelmark.hylo.core.protocol.InboxListResult
import app.pixelmark.hylo.core.protocol.ServerRequestMethods
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.protocol.TriggersChangedPayload
import kotlinx.serialization.json.JsonPrimitive
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.ui.common.UserAvatarStorage
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

enum class LiveTurnStage(val label: String, val defaultProgress: Int) {
    THINKING("Thinking", 25),
    TOOL_RUNNING("Running tools", 55),
    STREAMING("Writing reply", 82),
    SUBAGENT("Subagent active", 65),
    BROWSER_HANDOFF("Browser takeover", 78),
}

data class LiveTurnSnapshot(
    val machineId: String = "",
    val profileName: String = "default",
    val sessionId: String = "",
    val title: String = "",
    val stage: LiveTurnStage = LiveTurnStage.THINKING,
    val detail: String = "",
    val progress: Int = 25,
    val activeSubagents: Int = 0,
    val toolCount: Int = 0,
    val isRoutine: Boolean = false,
    val routineKey: String? = null,
) {
    val shortChipText: String
        get() = when {
            activeSubagents > 0 -> "${activeSubagents} sub"
            stage == LiveTurnStage.TOOL_RUNNING -> "Tools"
            stage == LiveTurnStage.STREAMING -> "Reply"
            stage == LiveTurnStage.BROWSER_HANDOFF -> "Handoff"
            else -> "Hermes"
        }
}

/**
 * Coordinates Android 16 Live Updates (`Notification.ProgressStyle` + promoted ongoing notifications)
 * for in-flight turns & active subagents, plus separated notifications for:
 * - Live active chat replies ([CHANNEL_CHAT_REPLIES])
 * - Live active chat approvals & prompts ([CHANNEL_APPROVALS])
 * - Specific per-routine updates & failures ([CHANNEL_ROUTINES])
 * - Routine approvals & prompts ([CHANNEL_ROUTINE_APPROVALS])
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class HyloLiveUpdateManager private constructor(
    private val context: Context,
    private val machineDao: MachineDao,
    private val sessionSummaryDao: SessionSummaryDao?,
    private val restClient: HermesGatewayRestClient?,
    private val gatewaySessionEngine: GatewaySessionEngine,
    private val scope: CoroutineScope,
    private val preferencesRepository: HyloPreferencesRepository?,
    private val monotonicClockMs: () -> Long,
    private val routineHydrationDebounceMs: Long,
    private val ioDispatcher: CoroutineDispatcher,
    @Suppress("UNUSED_PARAMETER") unusedConstructorTag: Boolean,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        machineDao: MachineDao,
        sessionSummaryDao: SessionSummaryDao,
        restClient: HermesGatewayRestClient,
        gatewaySessionEngine: GatewaySessionEngine,
        @GatewayEngineScope scope: CoroutineScope,
        preferencesRepository: HyloPreferencesRepository,
    ) : this(
        context = context,
        machineDao = machineDao,
        sessionSummaryDao = sessionSummaryDao,
        restClient = restClient,
        gatewaySessionEngine = gatewaySessionEngine,
        scope = scope,
        preferencesRepository = preferencesRepository,
        monotonicClockMs = { SystemClock.elapsedRealtime() },
        routineHydrationDebounceMs = ROUTINE_HYDRATION_DEBOUNCE_MS,
        ioDispatcher = Dispatchers.IO,
        unusedConstructorTag = false,
    )

    internal constructor(
        context: Context,
        machineDao: MachineDao,
        gatewaySessionEngine: GatewaySessionEngine,
        scope: CoroutineScope,
        monotonicClockMs: () -> Long = { SystemClock.elapsedRealtime() },
        sessionSummaryDao: SessionSummaryDao? = null,
        restClient: HermesGatewayRestClient? = null,
        preferencesRepository: HyloPreferencesRepository? = null,
        routineHydrationDebounceMs: Long = ROUTINE_HYDRATION_DEBOUNCE_MS,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(
        context = context,
        machineDao = machineDao,
        sessionSummaryDao = sessionSummaryDao,
        restClient = restClient,
        gatewaySessionEngine = gatewaySessionEngine,
        scope = scope,
        preferencesRepository = preferencesRepository,
        monotonicClockMs = monotonicClockMs,
        routineHydrationDebounceMs = routineHydrationDebounceMs,
        ioDispatcher = ioDispatcher,
        unusedConstructorTag = true,
    )

    private val notificationManager: NotificationManager =
        context.getSystemService(NotificationManager::class.java)

    private data class LiveRunEntry(
        val notificationId: Int,
        val snapshot: LiveTurnSnapshot,
        val activeSubagentIds: MutableSet<String> = LinkedHashSet(),
        val previewTextTail: String = "",
        val hasActiveMainTurn: Boolean = true,
        val parentStage: LiveTurnStage = snapshot.stage,
        val parentDetail: String = snapshot.detail,
        val parentProgress: Int = snapshot.progress,
        val pendingReplyTitle: String? = null,
        val pendingReplySummary: String? = null,
        val handoffActive: Boolean = false,
        val preHandoffSnapshot: LiveTurnSnapshot? = null,
    )

    private data class LiveNotificationThrottleState(
        var lastPostedAtMs: Long = Long.MIN_VALUE,
        var lastPostedSnapshot: LiveTurnSnapshot? = null,
        var pendingSnapshot: LiveTurnSnapshot? = null,
        var flushJob: Job? = null,
    )

    internal data class RoutineSessionMeta(
        val routineKey: String?,
        val routineName: String,
        val profileName: String,
    )

    private data class CronJobWatermark(
        val lastRunAt: String?,
        val lastStatus: String?,
        val lastError: String?,
        val lastDeliveryError: String?,
        val failureStreak: Int,
        val state: String,
    )

    private data class TriggerWatermark(
        val lastTriggeredAt: String?,
        val lastStatus: String?,
        val lastError: String?,
    )

    private val _activeTurn = MutableStateFlow<LiveTurnSnapshot?>(null)
    val activeTurn: StateFlow<LiveTurnSnapshot?> = _activeTurn.asStateFlow()

    private val runLock = Any()
    private val activeRuns = LinkedHashMap<String, LiveRunEntry>()

    private val liveNotifyLock = Any()
    private val liveNotifyStates = HashMap<Int, LiveNotificationThrottleState>()

    private val approvalLock = Any()
    private val appInForeground = AtomicBoolean(false)
    private val visibleBubbleSessions = ConcurrentHashMap.newKeySet<Pair<String, String>>()
    private val preferencesRef = AtomicReference(UserPreferences())
    private var latestPendingRequests: List<PendingServerRequest> = emptyList()
    private val notifiedRequestIds = LinkedHashSet<String>()
    private var latestPendingConnections: List<PendingConnectionOperation> = emptyList()
    private val notifiedConnectionOpIds = LinkedHashSet<String>()

    private val routineLock = Any()
    private val replyDedupLock = Any()
    private val notifiedChatReplyKeys = LinkedHashSet<String>()
    private val routineSessionMetaById = ConcurrentHashMap<String, RoutineSessionMeta>()
    private val dbRoutineSessionIds = ConcurrentHashMap.newKeySet<String>()
    private val cronWatermarksByMachine = HashMap<String, HashMap<String, CronJobWatermark>>()
    private val triggerWatermarksByMachine = HashMap<String, HashMap<String, TriggerWatermark>>()
    private val notifiedRunKeys = LinkedHashSet<String>()
    private val pendingCronProfiles = LinkedHashSet<String>()
    private val pendingTriggerProfiles = LinkedHashSet<String>()
    private var cronHydrationJob: Job? = null
    private var triggerHydrationJob: Job? = null
    private var baselineSeedJob: Job? = null

    @Volatile
    private var primaryMachine: MachineEntity? = null
    private var observerJob: Job? = null

    fun ensureChannelsCreated() {
        val liveChannel = NotificationChannel(
            CHANNEL_LIVE_UPDATES,
            "Live Agent Progress",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Ongoing Android 16 Live Updates for in-flight turns and active subagents."
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }

        val chatRepliesChannel = NotificationChannel(
            CHANNEL_CHAT_REPLIES,
            "Chat Replies",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Replies and side tasks from live active chats while Hylo is in the background."
            setShowBadge(true)
            setAllowBubbles(true)
        }

        val approvalChannel = NotificationChannel(
            CHANNEL_APPROVALS,
            "Chat Approvals & Prompts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Command approvals, clarifications, credentials, and browser handoffs from active chats."
            enableVibration(true)
            setShowBadge(true)
        }

        val routinesChannel = NotificationChannel(
            CHANNEL_CRON_BACKGROUND,
            "Routine Updates",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Specific alerts for scheduled routines and event triggers you choose to follow."
            setShowBadge(true)
        }

        val routineApprovalsChannel = NotificationChannel(
            CHANNEL_ROUTINE_APPROVALS,
            "Routine Approvals & Prompts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Approval, clarification, credential, and browser takeover prompts from routines."
            enableVibration(true)
            setShowBadge(true)
        }

        notificationManager.createNotificationChannel(liveChannel)
        notificationManager.createNotificationChannel(chatRepliesChannel)
        notificationManager.createNotificationChannel(approvalChannel)
        notificationManager.createNotificationChannel(routinesChannel)
        notificationManager.createNotificationChannel(routineApprovalsChannel)
    }

    fun startObserving() {
        if (observerJob != null) return
        ensureChannelsCreated()

        observerJob = scope.launch {
            launch {
                machineDao.observePrimaryMachine().collect { machine ->
                    val previousMachineId = primaryMachine?.machineId
                    primaryMachine = machine
                    if (machine != null && machine.machineId != previousMachineId) {
                        if (gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected) {
                            launchBaselineSeed(machine)
                        }
                    }
                }
            }
            sessionSummaryDao?.let { dao ->
                launch {
                    machineDao.observePrimaryMachine()
                        .map { it?.machineId }
                        .distinctUntilChanged()
                        .flatMapLatest { machineId ->
                            if (machineId.isNullOrBlank()) {
                                flowOf(emptyList())
                            } else {
                                dao.observeActiveRosterAllProfiles(machineId)
                            }
                        }
                        .collect { rows ->
                            val nextRoutineIds = HashSet<String>()
                            for (row in rows) {
                                if (isRoutineSource(row.source) || isRoutineSessionId(row.sessionId)) {
                                    nextRoutineIds.add(row.sessionId)
                                    val cleanTitle = row.title.trim()
                                    if (cleanTitle.isNotEmpty() && !routineSessionMetaById.containsKey(row.sessionId)) {
                                        routineSessionMetaById[row.sessionId] = RoutineSessionMeta(
                                            routineKey = null,
                                            routineName = cleanTitle,
                                            profileName = row.profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME },
                                        )
                                    }
                                }
                            }
                            dbRoutineSessionIds.clear()
                            dbRoutineSessionIds.addAll(nextRoutineIds)
                        }
                }
            }
            preferencesRepository?.let { repo ->
                launch {
                    repo.preferences.collect { prefs ->
                        val previous = preferencesRef.getAndSet(prefs)
                        if (
                            previous.chatApprovalsNotificationsEnabled != prefs.chatApprovalsNotificationsEnabled ||
                            previous.routineApprovalsNotificationsEnabled != prefs.routineApprovalsNotificationsEnabled
                        ) {
                            syncApprovalAlerts(latestPendingRequests)
                            syncConnectionAlerts(latestPendingConnections)
                        }
                    }
                }
            }
            launch {
                gatewaySessionEngine.events.collect { envelope ->
                    handleGatewayEvent(
                        sessionId = envelope.sessionId.orEmpty(),
                        event = envelope.event,
                        isReplay = envelope.isReplay,
                    )
                }
            }
            launch {
                gatewaySessionEngine.connectionState.collect { status ->
                    when (status) {
                        is ConnectionStatus.Connected -> {
                            primaryMachine?.let { launchBaselineSeed(it) }
                        }
                        is ConnectionStatus.Disconnected,
                        is ConnectionStatus.ReauthRequired,
                        -> clearLiveUpdate()
                        else -> Unit
                    }
                }
            }
            launch {
                gatewaySessionEngine.pendingServerRequests.collect { requests ->
                    syncApprovalAlerts(requests)
                }
            }
            launch {
                gatewaySessionEngine.pendingConnectionOperations.collect { operations ->
                    syncConnectionAlerts(operations)
                }
            }
        }
    }

    fun isAppInForeground(): Boolean = appInForeground.get()

    fun setBubbleSessionVisible(
        machineId: String,
        sessionId: String,
        visible: Boolean,
    ) {
        val cleanMachine = machineId.trim()
        val cleanSession = sessionId.trim()
        if (cleanMachine.isEmpty() || cleanSession.isEmpty()) return
        val key = cleanMachine to cleanSession
        if (visible) {
            visibleBubbleSessions.add(key)
        } else {
            visibleBubbleSessions.remove(key)
        }
        syncApprovalAlerts(latestPendingRequests)
        syncConnectionAlerts(latestPendingConnections)
    }

    internal fun isSessionVisibleInBubble(
        machineId: String,
        sessionId: String,
    ): Boolean {
        val cleanMachine = machineId.trim()
        val cleanSession = sessionId.trim()
        if (cleanMachine.isEmpty() || cleanSession.isEmpty()) return false
        return visibleBubbleSessions.contains(cleanMachine to cleanSession)
    }

    fun setAppInForeground(inForeground: Boolean) {
        val changed = appInForeground.getAndSet(inForeground) != inForeground
        if (!changed) return
        synchronized(approvalLock) {
            if (inForeground) {
                notifiedRequestIds.toList().forEach { requestId ->
                    notificationManager.cancel(approvalNotificationId(requestId))
                }
                notifiedRequestIds.clear()
                notifiedConnectionOpIds.toList().forEach { opId ->
                    notificationManager.cancel(connectionNotificationId(opId))
                }
                notifiedConnectionOpIds.clear()
            } else {
                latestPendingRequests.forEach { req ->
                    if (req.id !in notifiedRequestIds && shouldPostApprovalAlert(req)) {
                        postApprovalAlert(req)
                        notifiedRequestIds.add(req.id)
                    }
                }
                latestPendingConnections.forEach { op ->
                    if (op.opId !in notifiedConnectionOpIds && shouldPostConnectionAlert(op)) {
                        postConnectionAlert(op)
                        notifiedConnectionOpIds.add(op.opId)
                    }
                }
            }
        }
    }

    internal fun handleGatewayEvent(
        sessionId: String,
        event: GatewayEvent,
        isReplay: Boolean = false,
    ) {
        if (isReplay) return
        val machine = primaryMachine
        val machineId = machine?.machineId.orEmpty()
        if (DemoModeConstants.isDemoMachineId(machineId)) return
        val fallbackProfile = machine?.activeProfileName?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
            ?: MachineEntity.DEFAULT_PROFILE_NAME
        val profile = sessionId.takeIf { it.isNotBlank() && machineId.isNotBlank() }
            ?.let { sid ->
                gatewaySessionEngine.getSessionWatermark(machineId, sid)
                    ?.profileName
                    ?.takeIf { it.isNotBlank() }
            }
            ?: routineSessionMetaById[sessionId]?.profileName?.takeIf { it.isNotBlank() }
            ?: fallbackProfile

        when (event) {
            is GatewayEvent.MessageStart -> {
                if (sessionId.isBlank()) return
                val existingSubagents = synchronized(runLock) { activeRuns[sessionId]?.activeSubagentIds?.size ?: 0 }
                val hintRoutine = isRoutineHint(event.payload.displayKind) ||
                    isRoutineHint(event.payload.notificationCategory)
                val routineMeta = routineSessionMetaById[sessionId]
                val isRoutine = hintRoutine || isRoutineSession(sessionId, extraHint = null)
                val resolvedTitle = when {
                    routineMeta != null && routineMeta.routineName.isNotBlank() ->
                        "@$profile · ${routineMeta.routineName}"
                    else -> "@$profile · Working"
                }
                val snapshot = LiveTurnSnapshot(
                    machineId = machineId,
                    profileName = profile,
                    sessionId = sessionId,
                    title = resolvedTitle,
                    stage = LiveTurnStage.THINKING,
                    detail = event.payload.displayText?.takeIf { it.isNotBlank() } ?: "Thinking…",
                    progress = LiveTurnStage.THINKING.defaultProgress,
                    activeSubagents = existingSubagents,
                    isRoutine = isRoutine,
                    routineKey = routineMeta?.routineKey,
                )
                publishLiveUpdateForSession(sessionId, snapshot)
            }

            is GatewayEvent.ToolStart -> {
                val targetKey = sessionId.ifBlank { primaryActiveSessionKey() ?: return }
                val current = synchronized(runLock) { activeRuns[targetKey]?.snapshot } ?: LiveTurnSnapshot(
                    machineId = machineId,
                    profileName = profile,
                    sessionId = targetKey,
                    title = "@$profile · Working",
                    isRoutine = isRoutineSession(targetKey),
                    routineKey = routineSessionMetaById[targetKey]?.routineKey,
                )
                val nextCount = current.toolCount + 1
                val updated = current.copy(
                    sessionId = targetKey,
                    stage = LiveTurnStage.TOOL_RUNNING,
                    detail = "Running ${event.payload.name.ifBlank { "tool" }}",
                    toolCount = nextCount,
                    progress = (40 + (nextCount * 6)).coerceAtMost(75),
                )
                publishLiveUpdateForSession(targetKey, updated)
            }

            is GatewayEvent.ToolProgress -> {
                val targetKey = sessionId.ifBlank { primaryActiveSessionKey() } ?: return
                val current = synchronized(runLock) { activeRuns[targetKey]?.snapshot } ?: return
                val pct = event.payload.percent?.coerceIn(30, 80) ?: current.progress
                val msg = event.payload.message?.takeIf { it.isNotBlank() }
                    ?: "Running ${event.payload.name.ifBlank { "tool" }}"
                publishLiveUpdateForSession(
                    targetKey,
                    current.copy(stage = LiveTurnStage.TOOL_RUNNING, detail = msg, progress = pct),
                )
            }

            is GatewayEvent.MessageDelta -> {
                val targetKey = sessionId.ifBlank { primaryActiveSessionKey() } ?: return
                val deltaChunk = event.payload.text.orEmpty()
                val updated = synchronized(runLock) {
                    val current = activeRuns[targetKey] ?: return@synchronized null
                    val mergedTail = if (deltaChunk.isNotEmpty()) {
                        (current.previewTextTail + deltaChunk).takeLast(MAX_NOTIFICATION_PREVIEW_CHARS)
                    } else {
                        current.previewTextTail
                    }
                    val stageChanged = current.snapshot.stage != LiveTurnStage.STREAMING
                    val nextSnapshot = if (stageChanged) {
                        current.snapshot.copy(
                            stage = LiveTurnStage.STREAMING,
                            detail = "Streaming response…",
                            progress = LiveTurnStage.STREAMING.defaultProgress,
                        )
                    } else {
                        current.snapshot
                    }
                    activeRuns[targetKey] = current.copy(
                        snapshot = nextSnapshot,
                        previewTextTail = mergedTail,
                        hasActiveMainTurn = true,
                        parentStage = LiveTurnStage.STREAMING,
                        parentDetail = if (stageChanged) nextSnapshot.detail else current.parentDetail,
                        parentProgress = if (stageChanged) nextSnapshot.progress else current.parentProgress,
                    )
                    if (stageChanged) {
                        refreshPrimaryActiveTurnLocked()
                        current.notificationId to nextSnapshot
                    } else {
                        null
                    }
                }
                if (updated != null) {
                    notifyLiveUpdate(updated.first, updated.second)
                }
            }

            is GatewayEvent.SessionTitle -> {
                val matchedKey = synchronized(runLock) {
                    val candidates = buildList {
                        addAll(event.payload.candidateSessionIds())
                        if (sessionId.isNotBlank()) add(sessionId)
                    }
                    candidates.firstOrNull { activeRuns.containsKey(it) } ?: primaryActiveSessionKey()
                } ?: return
                val current = synchronized(runLock) { activeRuns[matchedKey]?.snapshot } ?: return
                val sanitizedTitle = event.payload.title.trim()
                if (sanitizedTitle.isNotEmpty()) {
                    publishLiveUpdateForSession(matchedKey, current.copy(title = sanitizedTitle))
                }
            }

            is GatewayEvent.SubagentActivity -> {
                val payload = event.payload
                val targetKey = sessionId.ifBlank { primaryActiveSessionKey() ?: "_subagent" }
                val subKey = payload.subagentId?.takeIf { it.isNotBlank() }
                    ?: payload.delegationId?.takeIf { it.isNotBlank() }
                    ?: payload.childSessionId?.takeIf { it.isNotBlank() }
                    ?: payload.goal.takeIf { it.isNotBlank() }?.let { "goal:$it" }
                    ?: "idx:${payload.taskIndex}"
                val isCompleted = event.kind == GatewayEvent.EVENT_SUBAGENT_COMPLETE ||
                    payload.status in setOf("completed", "failed", "error", "interrupted", "timeout")

                var shouldClear = false
                var deferredReply: Triple<String, String, LiveTurnSnapshot>? = null
                var snapshotToPublish: LiveTurnSnapshot? = null
                var notificationIdToPublish = LIVE_UPDATE_NOTIFICATION_ID

                synchronized(runLock) {
                    val existing = activeRuns[targetKey]
                    val subIds = existing?.activeSubagentIds?.let { LinkedHashSet(it) } ?: LinkedHashSet()
                    if (isCompleted) {
                        if (!subIds.remove(subKey) && subIds.isNotEmpty() &&
                            payload.subagentId.isNullOrBlank() && payload.delegationId.isNullOrBlank() && payload.childSessionId.isNullOrBlank()
                        ) {
                            subIds.iterator().let {
                                if (it.hasNext()) {
                                    it.next()
                                    it.remove()
                                }
                            }
                        }
                    } else {
                        subIds.add(subKey)
                    }

                    val base = existing?.snapshot ?: LiveTurnSnapshot(
                        machineId = machineId,
                        profileName = profile,
                        sessionId = targetKey.takeUnless { it == "_subagent" }.orEmpty(),
                        title = "@$profile · Subagent",
                        isRoutine = isRoutineSession(targetKey),
                        routineKey = routineSessionMetaById[targetKey]?.routineKey,
                    )
                    val parentActive = existing?.hasActiveMainTurn ?: false
                    val savedParentStage = existing?.parentStage ?: base.stage
                    val savedParentDetail = existing?.parentDetail ?: base.detail
                    val savedParentProgress = existing?.parentProgress ?: base.progress

                    if (isCompleted && subIds.isEmpty()) {
                        if (!parentActive) {
                            shouldClear = true
                            val replySummary = existing?.pendingReplySummary
                            if (!replySummary.isNullOrBlank()) {
                                deferredReply = Triple(
                                    existing.pendingReplyTitle?.takeIf { it.isNotBlank() } ?: "Hermes replied",
                                    replySummary,
                                    base,
                                )
                            }
                        } else {
                            val restoredStage = if (savedParentStage == LiveTurnStage.SUBAGENT) {
                                LiveTurnStage.THINKING
                            } else {
                                savedParentStage
                            }
                            val restoredSnapshot = base.copy(
                                stage = restoredStage,
                                detail = savedParentDetail.ifBlank { "Working…" },
                                progress = savedParentProgress,
                                activeSubagents = 0,
                            )
                            val nid = existing.notificationId
                            activeRuns[targetKey] = LiveRunEntry(
                                notificationId = nid,
                                snapshot = restoredSnapshot,
                                activeSubagentIds = subIds,
                                previewTextTail = existing.previewTextTail,
                                hasActiveMainTurn = true,
                                parentStage = restoredStage,
                                parentDetail = restoredSnapshot.detail,
                                parentProgress = restoredSnapshot.progress,
                                handoffActive = existing.handoffActive,
                                preHandoffSnapshot = existing.preHandoffSnapshot,
                            )
                            notificationIdToPublish = nid
                            snapshotToPublish = restoredSnapshot
                            refreshPrimaryActiveTurnLocked()
                        }
                    } else {
                        val goalSnippet = payload.goal.takeIf { it.isNotBlank() }?.take(64)
                            ?: payload.toolName?.let { "Tool: $it" }
                            ?: "Subagent active"
                        val updated = base.copy(
                            stage = LiveTurnStage.SUBAGENT,
                            detail = goalSnippet,
                            activeSubagents = subIds.size,
                            progress = LiveTurnStage.SUBAGENT.defaultProgress,
                        )
                        val nid = existing?.notificationId ?: allocateNotificationIdLocked(targetKey)
                        activeRuns[targetKey] = LiveRunEntry(
                            notificationId = nid,
                            snapshot = updated,
                            activeSubagentIds = subIds,
                            previewTextTail = existing?.previewTextTail.orEmpty(),
                            hasActiveMainTurn = parentActive,
                            parentStage = savedParentStage,
                            parentDetail = savedParentDetail,
                            parentProgress = savedParentProgress,
                            pendingReplyTitle = existing?.pendingReplyTitle,
                            pendingReplySummary = existing?.pendingReplySummary,
                            handoffActive = existing?.handoffActive ?: false,
                            preHandoffSnapshot = existing?.preHandoffSnapshot,
                        )
                        notificationIdToPublish = nid
                        snapshotToPublish = updated
                        refreshPrimaryActiveTurnLocked()
                    }
                }

                val toPublish = snapshotToPublish
                if (shouldClear) {
                    clearSessionLiveUpdate(targetKey)
                    val deferred = deferredReply
                    if (deferred != null) {
                        val resolvedMachineId = deferred.third.machineId.ifBlank { machineId }
                        val resolvedProfile = deferred.third.profileName.ifBlank { profile }
                        val resolvedSessionId = deferred.third.sessionId.ifBlank { targetKey }
                        maybePostSessionReplyNotification(
                            machineId = resolvedMachineId,
                            profileName = resolvedProfile,
                            sessionId = resolvedSessionId,
                            title = deferred.first,
                            summary = deferred.second,
                            isRoutineHint = deferred.third.isRoutine,
                            routineKeyHint = deferred.third.routineKey,
                            isFailure = false,
                        )
                    }
                } else if (toPublish != null) {
                    notifyLiveUpdate(notificationIdToPublish, toPublish)
                }
            }

            is GatewayEvent.MessageComplete -> {
                val targetKey = sessionId.ifBlank { primaryActiveSessionKey() } ?: return
                var removedNotificationId: Int? = null
                var replyPayload: Pair<LiveTurnSnapshot, Pair<String, String>>? = null
                var snapshotToNotify: Pair<Int, LiveTurnSnapshot>? = null
                val isFailure = !event.payload.error.isNullOrBlank() || isFailureStatus(event.payload.status)

                synchronized(runLock) {
                    val current = activeRuns[targetKey] ?: return
                    val resolvedMachineId = current.snapshot.machineId.ifBlank { machineId }
                    val resolvedProfile = current.snapshot.profileName.ifBlank { profile }
                    val resolvedSessionId = current.snapshot.sessionId.ifBlank { targetKey }
                    val canNotifyReply = resolvedMachineId.isNotBlank() &&
                        resolvedSessionId.isNotBlank() &&
                        event.payload.paused != true &&
                        event.payload.error.isNullOrBlank()
                    val summary = if (canNotifyReply) {
                        stripMarkdownForNotification(
                            event.payload.text.ifBlank { current.previewTextTail },
                        ).ifBlank { "Reply ready." }
                    } else {
                        null
                    }

                    if (current.activeSubagentIds.isEmpty()) {
                        activeRuns.remove(targetKey)
                        refreshPrimaryActiveTurnLocked()
                        removedNotificationId = current.notificationId
                        if (summary != null) {
                            val resolvedSnapshot = current.snapshot.copy(
                                machineId = resolvedMachineId,
                                profileName = resolvedProfile,
                                sessionId = resolvedSessionId,
                            )
                            replyPayload = resolvedSnapshot to (
                                current.snapshot.title.ifBlank { "Hermes replied" } to summary
                                )
                        }
                    } else {
                        val pendingTitle = current.snapshot.title.ifBlank { "Hermes replied" }
                        val updatedSnapshot = current.snapshot.copy(
                            stage = LiveTurnStage.SUBAGENT,
                            detail = "${current.activeSubagentIds.size} subagent(s) still running",
                            progress = LiveTurnStage.SUBAGENT.defaultProgress,
                        )
                        activeRuns[targetKey] = current.copy(
                            snapshot = updatedSnapshot,
                            hasActiveMainTurn = false,
                            pendingReplyTitle = pendingTitle,
                            pendingReplySummary = summary,
                        )
                        refreshPrimaryActiveTurnLocked()
                        snapshotToNotify = current.notificationId to updatedSnapshot
                    }
                }

                if (removedNotificationId != null) {
                    cancelPendingLiveUpdate(removedNotificationId)
                    notificationManager.cancel(removedNotificationId)
                    val reply = replyPayload
                    if (reply != null) {
                        val snap = reply.first
                        maybePostSessionReplyNotification(
                            machineId = snap.machineId,
                            profileName = snap.profileName,
                            sessionId = snap.sessionId,
                            title = reply.second.first,
                            summary = reply.second.second,
                            isRoutineHint = snap.isRoutine,
                            routineKeyHint = snap.routineKey,
                            isFailure = isFailure,
                        )
                    }
                } else if (snapshotToNotify != null) {
                    notifyLiveUpdate(snapshotToNotify.first, snapshotToNotify.second)
                }
            }

            is GatewayEvent.BackgroundComplete -> {
                if (appInForeground.get() || !canPostNotifications(context)) return
                val isRoutine = isRoutineSession(sessionId)
                val routineMeta = sessionId.takeIf { it.isNotBlank() }?.let { routineSessionMetaById[it] }
                val prefs = preferencesRef.get()
                if (isRoutine) {
                    if (!prefs.shouldNotifyRoutine(routineMeta?.routineKey, isFailure = false)) return
                } else {
                    if (!prefs.chatRepliesNotificationsEnabled) return
                }

                ensureChannelsCreated()
                val summary = stripMarkdownForNotification(event.payload.text)
                    .ifBlank { stripMarkdownForNotification(event.payload.question.orEmpty()) }
                    .ifBlank { "Background task finished." }
                val questionSnippet = stripMarkdownForNotification(
                    event.payload.question.orEmpty(),
                    maxChars = 48,
                )
                val resolvedTitle = when {
                    routineMeta != null && routineMeta.routineName.isNotBlank() ->
                        "@$profile · ${routineMeta.routineName}"
                    questionSnippet.isNotBlank() -> "@$profile · $questionSnippet"
                    else -> "@$profile · Background task"
                }
                val tapIntent = if (machineId.isNotBlank() && sessionId.isNotBlank() && !sessionId.startsWith("cron_output:")) {
                    HyloSystemIntents.openSessionIntent(
                        context = context,
                        machineId = machineId,
                        profileName = profile,
                        sessionId = sessionId,
                        title = resolvedTitle,
                    )
                } else {
                    HyloSystemIntents.openDestinationIntent(
                        context,
                        if (isRoutine) TopLevelDestination.ROUTINES else TopLevelDestination.CHATS,
                    )
                }
                val channelId = if (isRoutine) CHANNEL_CRON_BACKGROUND else CHANNEL_CHAT_REPLIES
                val groupKey = if (isRoutine) GROUP_ROUTINES else GROUP_CHAT_REPLIES
                val notifId = completionNotificationId(
                    "bg:${event.payload.taskId.ifBlank { sessionId.ifBlank { "default" } }}",
                )
                postNotificationSafely(
                    notifId,
                    buildStatusAlertNotification(
                        channelId = channelId,
                        title = resolvedTitle,
                        body = summary,
                        tapIntent = tapIntent,
                        notificationId = notifId,
                        groupKey = groupKey,
                        onlyAlertOnce = true,
                    ),
                )
            }

            is GatewayEvent.CronChanged -> {
                handleCronChangedEvent(
                    machine = machine,
                    fallbackProfile = fallbackProfile,
                    payload = event.payload,
                )
            }

            is GatewayEvent.TriggersChanged -> {
                handleTriggersChangedEvent(
                    machine = machine,
                    fallbackProfile = fallbackProfile,
                    payload = event.payload,
                )
            }

            is GatewayEvent.Error -> {
                if (sessionId.isNotBlank()) {
                    clearSessionLiveUpdate(sessionId)
                } else {
                    clearLiveUpdate()
                }
            }

            else -> Unit
        }
    }

    private fun maybePostSessionReplyNotification(
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        summary: String,
        isRoutineHint: Boolean,
        routineKeyHint: String?,
        isFailure: Boolean,
    ): Boolean {
        if (appInForeground.get() || !canPostNotifications(context)) return false
        if (machineId.isBlank() || sessionId.isBlank()) return false

        val routineMeta = routineSessionMetaById[sessionId]
        val isRoutine = isRoutineHint || isRoutineSession(sessionId)
        val prefs = preferencesRef.get()

        if (isRoutine) {
            val routineKey = routineKeyHint ?: routineMeta?.routineKey
            if (!prefs.shouldNotifyRoutine(routineKey, isFailure = isFailure)) return false
            val dedupKey = "routine_reply:$machineId:$sessionId"
            if (!markRunNotified(dedupKey)) return false
            ensureChannelsCreated()
            val resolvedName = routineMeta?.routineName?.takeIf { it.isNotBlank() }
                ?: title.removePrefix("@$profileName · ").ifBlank { "Routine" }
            val formattedTitle = formatRoutineNotificationTitle(
                profileName = profileName,
                routineName = resolvedName,
                isFailure = isFailure,
            )
            val tapIntent = if (!sessionId.startsWith("cron_output:")) {
                HyloSystemIntents.openSessionIntent(
                    context = context,
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    title = resolvedName,
                )
            } else {
                HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.ROUTINES)
            }
            val notifId = routineNotificationId(dedupKey)
            postNotificationSafely(
                notifId,
                buildStatusAlertNotification(
                    channelId = CHANNEL_CRON_BACKGROUND,
                    title = formattedTitle,
                    body = summary,
                    tapIntent = tapIntent,
                    notificationId = notifId,
                    groupKey = GROUP_ROUTINES,
                    onlyAlertOnce = true,
                ),
            )
            return true
        }

        if (!prefs.chatRepliesNotificationsEnabled) return false
        if (isSessionVisibleInBubble(machineId, sessionId)) return false
        if (!markChatReplyNotified(machineId, sessionId, summary)) return false
        ensureChannelsCreated()
        val notifId = completionNotificationId("reply:$machineId:$sessionId")
        val notification = if (prefs.chatBubblesEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            buildBubbleChatNotification(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                title = title,
                summary = summary,
                notificationId = notifId,
            )
        } else {
            buildBackgroundReplyNotification(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                title = title,
                summary = summary,
                notificationId = notifId,
            )
        }
        postNotificationSafely(notifId, notification)
        return true
    }

    /**
     * Routes a decrypted RFC 8291 Hermes Gateway push payload to the appropriate notification
     * channel (`CHANNEL_APPROVALS`, `CHANNEL_ROUTINE_APPROVALS`, `CHANNEL_CHAT_REPLIES`, or
     * `CHANNEL_CRON_BACKGROUND`) with lockscreen redaction (`VISIBILITY_PRIVATE`), inline shade
     * actions targeting [HyloNotificationActionReceiver], and WebSocket/push deduplication.
     *
     * Returns `true` if a new Android notification was posted, or `false` if suppressed as a
     * duplicate, foregrounded, invalid, or disabled by user preferences.
     */
    fun handleGatewayPushPayload(
        machineId: String,
        payload: GatewayPushPayloadDto,
    ): Boolean {
        val cleanMachineId = payload.machineId?.trim()?.takeIf { it.isNotEmpty() }
            ?: machineId.trim()
        if (cleanMachineId.isEmpty() || DemoModeConstants.isDemoMachineId(cleanMachineId)) return false
        if (appInForeground.get() || !canPostNotifications(context)) return false

        val cleanProfile = payload.profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        val normalizedKind = payload.kind.trim().lowercase()

        return when (normalizedKind) {
            GatewayPushPayloadDto.KIND_APPROVAL,
            GatewayPushPayloadDto.KIND_TOOL_APPROVAL,
            GatewayPushPayloadDto.KIND_ROUTINE_APPROVAL,
            -> {
                val requestId = payload.requestId?.trim()?.takeIf { it.isNotEmpty() }
                    ?: payload.eventId.trim().takeIf { it.isNotEmpty() }
                    ?: return false
                val isRoutineApproval = normalizedKind == GatewayPushPayloadDto.KIND_ROUTINE_APPROVAL ||
                    !payload.routineKey.isNullOrBlank()
                val sessionId = payload.sessionId.trim().ifBlank {
                    if (isRoutineApproval) "cron:$requestId" else ""
                }
                if (isRoutineApproval && sessionId.isNotBlank()) {
                    routineSessionMetaById[sessionId] = RoutineSessionMeta(
                        routineKey = payload.routineKey?.trim()?.takeIf { it.isNotEmpty() },
                        routineName = payload.routineName?.trim()?.takeIf { it.isNotEmpty() }
                            ?: payload.title.trim().ifBlank { "Routine" },
                        profileName = cleanProfile,
                    )
                }
                val request = PendingServerRequest(
                    id = requestId,
                    rawId = JsonPrimitive(requestId),
                    machineId = cleanMachineId,
                    sessionId = sessionId,
                    method = ServerRequestMethods.APPROVAL,
                    payload = ServerRequestPayload.Approval(
                        ApprovalRequestParams(
                            sessionId = sessionId,
                            requestId = requestId,
                            command = payload.command.orEmpty(),
                            description = payload.description?.takeIf { it.isNotBlank() } ?: payload.text,
                            toolName = payload.toolName,
                            risk = payload.risk,
                            smartDenied = payload.smartDenied,
                        ),
                    ),
                    receivedAtEpochMs = if (payload.ts > 0L) payload.ts else System.currentTimeMillis(),
                    transport = ServerRequestTransport.CanonicalControl(
                        executionGeneration = 0L,
                        profileName = cleanProfile,
                    ),
                )
                synchronized(approvalLock) {
                    if (appInForeground.get() || !canPostNotifications(context)) return false
                    if (requestId in notifiedRequestIds) return false
                    if (!shouldPostApprovalAlert(request)) return false
                    postApprovalAlert(request)
                    notifiedRequestIds.add(requestId)
                    true
                }
            }

            GatewayPushPayloadDto.KIND_CHAT_REPLY,
            GatewayPushPayloadDto.KIND_MESSAGE_COMPLETE,
            -> {
                val sessionId = payload.sessionId.trim()
                if (sessionId.isEmpty()) return false
                val title = payload.title.trim().ifBlank {
                    if (!cleanProfile.equals("default", ignoreCase = true)) {
                        "@$cleanProfile · Hermes replied"
                    } else {
                        "Hermes replied"
                    }
                }
                val summary = stripMarkdownForNotification(payload.text).ifBlank { "Reply ready." }
                maybePostSessionReplyNotification(
                    machineId = cleanMachineId,
                    profileName = cleanProfile,
                    sessionId = sessionId,
                    title = title,
                    summary = summary,
                    isRoutineHint = false,
                    routineKeyHint = null,
                    isFailure = payload.isFailure,
                )
            }

            GatewayPushPayloadDto.KIND_ROUTINE,
            GatewayPushPayloadDto.KIND_ROUTINE_ALERT,
            -> {
                val sessionId = payload.sessionId.trim().ifBlank {
                    val key = payload.routineKey?.trim()?.takeIf { it.isNotEmpty() }
                        ?: payload.eventId.trim().takeIf { it.isNotEmpty() }
                        ?: "push"
                    "cron_output:$key"
                }
                val title = payload.routineName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: payload.title.trim().ifBlank { "Routine" }
                val summary = stripMarkdownForNotification(payload.text).ifBlank {
                    if (payload.isFailure) "Routine failed." else "Routine completed."
                }
                maybePostSessionReplyNotification(
                    machineId = cleanMachineId,
                    profileName = cleanProfile,
                    sessionId = sessionId,
                    title = title,
                    summary = summary,
                    isRoutineHint = true,
                    routineKeyHint = payload.routineKey?.trim()?.takeIf { it.isNotEmpty() },
                    isFailure = payload.isFailure,
                )
            }

            else -> false
        }
    }

    /**
     * Posts unread reply notifications fetched during an expedited Gateway wake-tickle sync,
     * deduplicating against live WebSocket and encrypted push deliveries.
     */
    fun postGatewayWakeUnreadReplies(
        machineId: String,
        profileName: String,
        items: List<InboxItem>,
    ): Int {
        val cleanMachineId = machineId.trim()
        if (cleanMachineId.isEmpty() || DemoModeConstants.isDemoMachineId(cleanMachineId)) return 0
        if (appInForeground.get() || !canPostNotifications(context)) return 0
        val cleanProfile = profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        var postedCount = 0
        for (item in items) {
            if (!item.unread) continue
            val sid = item.sessionId.trim()
            if (sid.isEmpty()) continue
            val isRoutine = item.jobId.isNotBlank() || isRoutineSession(sid)
            val title = item.jobName.trim().ifBlank {
                if (!cleanProfile.equals("default", ignoreCase = true)) {
                    "@$cleanProfile · Hermes replied"
                } else {
                    "Hermes replied"
                }
            }
            val summary = stripMarkdownForNotification(item.preview).ifBlank { "Reply ready." }
            val posted = maybePostSessionReplyNotification(
                machineId = cleanMachineId,
                profileName = cleanProfile,
                sessionId = sid,
                title = title,
                summary = summary,
                isRoutineHint = isRoutine,
                routineKeyHint = item.jobId.takeIf { it.isNotBlank() }?.let {
                    RoutineNotificationKey.cron(cleanProfile, it)
                },
                isFailure = false,
            )
            if (posted) postedCount++
        }
        return postedCount
    }

    private fun markChatReplyNotified(
        machineId: String,
        sessionId: String,
        summary: String,
    ): Boolean {
        val fingerprint = hashReplyFingerprint(summary)
        val key = "reply:$machineId:$sessionId:$fingerprint"
        return synchronized(replyDedupLock) {
            if (key in notifiedChatReplyKeys) return false
            notifiedChatReplyKeys.add(key)
            while (notifiedChatReplyKeys.size > MAX_NOTIFIED_RUN_KEYS) {
                val oldest = notifiedChatReplyKeys.firstOrNull() ?: break
                notifiedChatReplyKeys.remove(oldest)
            }
            true
        }
    }

    private fun hashReplyFingerprint(summary: String): String {
        val normalized = summary.trim().replace(Regex("\\s+"), " ")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString(separator = "") { b -> "%02x".format(b) }
    }

    private fun handleCronChangedEvent(
        machine: MachineEntity?,
        fallbackProfile: String,
        payload: CronChangedPayload,
    ) {
        val hasDirectRoutineDetails = !payload.jobId.isNullOrBlank() || !payload.jobName.isNullOrBlank()
        if (hasDirectRoutineDetails) {
            handleEnrichedCronChanged(machine, fallbackProfile, payload)
            return
        }
        // Stock gateway payload only contains `profiles` / `broadcast_id`.
        // Never post a vague "Scheduled routine update" notification — instead hydrate
        // specific finished/failed routine runs via REST + inbox.list against our baseline.
        if (machine == null || restClient == null) return
        synchronized(routineLock) {
            payload.profiles
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.let { pendingCronProfiles.addAll(it) }
            cronHydrationJob?.cancel()
            cronHydrationJob = scope.launch {
                if (routineHydrationDebounceMs > 0L) {
                    delay(routineHydrationDebounceMs)
                }
                val profilesFilter = synchronized(routineLock) {
                    val snapshot = pendingCronProfiles.toSet()
                    pendingCronProfiles.clear()
                    snapshot
                }
                hydrateAndNotifyCronChanges(machine, profilesFilter)
            }
        }
    }

    private fun handleEnrichedCronChanged(
        machine: MachineEntity?,
        fallbackProfile: String,
        payload: CronChangedPayload,
    ) {
        val normalizedAction = payload.action?.trim()?.lowercase().orEmpty()
        val normalizedStatus = payload.status?.trim()?.lowercase().orEmpty()
        if (normalizedAction in NON_RUN_ACTIONS || normalizedStatus in IN_PROGRESS_STATUSES) {
            return
        }

        val resolvedProfile = payload.profile?.trim()?.takeIf { it.isNotBlank() }
            ?: payload.profiles?.firstOrNull { it.isNotBlank() }?.trim()
            ?: fallbackProfile
        val resolvedJobId = payload.jobId?.trim().orEmpty()
        val resolvedName = payload.jobName?.trim()?.takeIf { it.isNotBlank() }
            ?: resolvedJobId.ifBlank { "Scheduled routine" }
        val routineKey = resolvedJobId.takeIf { it.isNotBlank() }?.let {
            RoutineNotificationKey.cron(resolvedProfile, it)
        }
        val runSessionId = payload.runSessionId?.trim()?.takeIf { it.isNotBlank() }
            ?: payload.sessionId?.trim()?.takeIf { it.isNotBlank() }
        if (!runSessionId.isNullOrBlank()) {
            recordRoutineSessionMeta(
                sessionId = runSessionId,
                routineKey = routineKey,
                routineName = resolvedName,
                profileName = resolvedProfile,
            )
        }

        if (appInForeground.get() || !canPostNotifications(context)) return

        val isFailure = !payload.error.isNullOrBlank() || isFailureStatus(normalizedStatus)
        val prefs = preferencesRef.get()
        if (!prefs.shouldNotifyRoutine(routineKey, isFailure = isFailure)) return

        val runToken = payload.executionId?.takeIf { it.isNotBlank() }
            ?: runSessionId
            ?: payload.broadcastId?.takeIf { it.isNotBlank() }
            ?: normalizedStatus.ifBlank { "run" }
        val dedupKey = "cron:${RoutineNotificationKey.normalizeProfile(resolvedProfile)}:${resolvedJobId.ifBlank { resolvedName }}:$runToken"
        if (!markRunNotified(dedupKey)) return

        val body = if (isFailure) {
            stripMarkdownForNotification(payload.error.orEmpty())
                .ifBlank { stripMarkdownForNotification(payload.preview.orEmpty()) }
                .ifBlank { "Routine run failed." }
        } else {
            stripMarkdownForNotification(payload.preview.orEmpty())
                .ifBlank { "Completed." }
        }
        postRoutineRunNotification(
            machineId = machine?.machineId.orEmpty(),
            profileName = resolvedProfile,
            routineName = resolvedName,
            body = body,
            isFailure = isFailure,
            runSessionId = runSessionId,
            dedupKey = dedupKey,
        )
    }

    private fun handleTriggersChangedEvent(
        machine: MachineEntity?,
        fallbackProfile: String,
        payload: TriggersChangedPayload,
    ) {
        val hasDirectDetails = !payload.triggerId.isNullOrBlank() || !payload.triggerName.isNullOrBlank()
        if (hasDirectDetails) {
            handleEnrichedTriggersChanged(machine, fallbackProfile, payload)
            return
        }
        if (machine == null || restClient == null) return
        synchronized(routineLock) {
            payload.profiles
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.let { pendingTriggerProfiles.addAll(it) }
            triggerHydrationJob?.cancel()
            triggerHydrationJob = scope.launch {
                if (routineHydrationDebounceMs > 0L) {
                    delay(routineHydrationDebounceMs)
                }
                val profilesFilter = synchronized(routineLock) {
                    val snapshot = pendingTriggerProfiles.toSet()
                    pendingTriggerProfiles.clear()
                    snapshot
                }
                hydrateAndNotifyTriggerChanges(machine, profilesFilter)
            }
        }
    }

    private fun handleEnrichedTriggersChanged(
        machine: MachineEntity?,
        fallbackProfile: String,
        payload: TriggersChangedPayload,
    ) {
        val normalizedAction = payload.action?.trim()?.lowercase().orEmpty()
        val normalizedStatus = payload.status?.trim()?.lowercase().orEmpty()
        if (normalizedAction in NON_RUN_ACTIONS || normalizedStatus in IN_PROGRESS_STATUSES) {
            return
        }

        val resolvedProfile = payload.profile?.trim()?.takeIf { it.isNotBlank() }
            ?: payload.profiles?.firstOrNull { it.isNotBlank() }?.trim()
            ?: fallbackProfile
        val resolvedTriggerId = payload.triggerId?.trim().orEmpty()
        val resolvedName = payload.triggerName?.trim()?.takeIf { it.isNotBlank() }
            ?: resolvedTriggerId.ifBlank { "Event trigger" }
        val routineKey = resolvedTriggerId.takeIf { it.isNotBlank() }?.let {
            RoutineNotificationKey.trigger(resolvedProfile, it)
        }
        val runSessionId = payload.runSessionId?.trim()?.takeIf { it.isNotBlank() }
            ?: payload.sessionId?.trim()?.takeIf { it.isNotBlank() }
        if (!runSessionId.isNullOrBlank()) {
            recordRoutineSessionMeta(
                sessionId = runSessionId,
                routineKey = routineKey,
                routineName = resolvedName,
                profileName = resolvedProfile,
            )
        }

        if (appInForeground.get() || !canPostNotifications(context)) return

        val isFailure = !payload.error.isNullOrBlank() || isFailureStatus(normalizedStatus)
        val prefs = preferencesRef.get()
        if (!prefs.shouldNotifyRoutine(routineKey, isFailure = isFailure)) return

        val runToken = payload.deliveryId?.takeIf { it.isNotBlank() }
            ?: runSessionId
            ?: payload.broadcastId?.takeIf { it.isNotBlank() }
            ?: normalizedStatus.ifBlank { "delivery" }
        val dedupKey = "trigger:${RoutineNotificationKey.normalizeProfile(resolvedProfile)}:${resolvedTriggerId.ifBlank { resolvedName }}:$runToken"
        if (!markRunNotified(dedupKey)) return

        val body = if (isFailure) {
            stripMarkdownForNotification(payload.error.orEmpty())
                .ifBlank { stripMarkdownForNotification(payload.preview.orEmpty()) }
                .ifBlank { "Trigger run failed." }
        } else {
            stripMarkdownForNotification(payload.preview.orEmpty())
                .ifBlank { "Triggered and completed." }
        }
        postRoutineRunNotification(
            machineId = machine?.machineId.orEmpty(),
            profileName = resolvedProfile,
            routineName = resolvedName,
            body = body,
            isFailure = isFailure,
            runSessionId = runSessionId,
            dedupKey = dedupKey,
        )
    }

    private fun launchBaselineSeed(machine: MachineEntity) {
        if (DemoModeConstants.isDemoMachineId(machine.machineId)) return
        if (restClient == null) return
        baselineSeedJob?.cancel()
        baselineSeedJob = scope.launch {
            seedRoutineBaselines(machine)
        }
    }

    internal suspend fun seedRoutineBaselines(machine: MachineEntity) {
        val client = restClient ?: return
        try {
            val jobs = client.listCronJobs(machine, profile = "all")
            synchronized(routineLock) {
                val map = cronWatermarksByMachine.getOrPut(machine.machineId) { HashMap() }
                for (job in jobs) {
                    val key = RoutineNotificationKey.cron(job.effectiveProfile, job.id)
                    map[key] = job.toWatermark()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Best-effort baseline seed; offline/legacy hosts stay silent.
        }

        try {
            val triggers = client.listEventTriggers(machine, profile = "all").triggers
            synchronized(routineLock) {
                val map = triggerWatermarksByMachine.getOrPut(machine.machineId) { HashMap() }
                for (trigger in triggers) {
                    val key = RoutineNotificationKey.trigger(trigger.effectiveProfile, trigger.id)
                    map[key] = trigger.toWatermark()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Hosts without event_triggers_v1 return 404/501 — ignore cleanly.
        }

        // Seed known routine session metadata from active profile inbox (best-effort).
        try {
            val activeProfile = machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
            val inbox = gatewaySessionEngine.sendRpc<InboxListParams, InboxListResult>(
                machineId = machine.machineId,
                method = GatewayMethods.INBOX_LIST,
                params = InboxListParams(profile = activeProfile, limit = 25),
            )
            for (item in inbox.items) {
                if (item.sessionId.isNotBlank()) {
                    recordRoutineSessionMeta(
                        sessionId = item.sessionId,
                        routineKey = item.jobId.takeIf { it.isNotBlank() }?.let {
                            RoutineNotificationKey.cron(activeProfile, it)
                        },
                        routineName = item.jobName.ifBlank { item.jobId },
                        profileName = activeProfile,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Ignore when disconnected or unsupported.
        }
    }

    internal suspend fun hydrateAndNotifyCronChanges(
        machine: MachineEntity,
        profilesFilter: Set<String> = emptySet(),
    ) {
        if (DemoModeConstants.isDemoMachineId(machine.machineId)) return
        val client = restClient ?: return
        val jobs = try {
            client.listCronJobs(machine, profile = "all")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return
        }

        val changedJobs = ArrayList<Pair<CronJobItem, Boolean>>()
        synchronized(routineLock) {
            val existingMap = cronWatermarksByMachine[machine.machineId]
            if (existingMap == null) {
                // First time seeing this machine's jobs — seed baseline silently without spamming old runs.
                val fresh = HashMap<String, CronJobWatermark>(jobs.size)
                for (job in jobs) {
                    fresh[RoutineNotificationKey.cron(job.effectiveProfile, job.id)] = job.toWatermark()
                }
                cronWatermarksByMachine[machine.machineId] = fresh
                return
            }

            val nextKeys = HashSet<String>(jobs.size)
            for (job in jobs) {
                val key = RoutineNotificationKey.cron(job.effectiveProfile, job.id)
                nextKeys.add(key)
                val prev = existingMap[key]
                val next = job.toWatermark()
                existingMap[key] = next

                if (profilesFilter.isNotEmpty() &&
                    profilesFilter.none { it.equals(job.effectiveProfile, ignoreCase = true) }
                ) {
                    continue
                }
                if (job.state.equals("running", ignoreCase = true)) {
                    continue
                }

                val isFailure = isCronJobFailure(job)
                val runTimestampAdvanced = !next.lastRunAt.isNullOrBlank() && next.lastRunAt != prev?.lastRunAt
                val failureNewlyRecorded = isFailure && (
                    next.failureStreak > (prev?.failureStreak ?: 0) ||
                        (!next.lastError.isNullOrBlank() && next.lastError != prev?.lastError) ||
                        (!next.lastDeliveryError.isNullOrBlank() && next.lastDeliveryError != prev?.lastDeliveryError)
                    )
                if (runTimestampAdvanced || failureNewlyRecorded) {
                    changedJobs.add(job to isFailure)
                }
            }
            existingMap.keys.retainAll(nextKeys)
        }

        if (changedJobs.isEmpty()) return
        if (appInForeground.get() || !canPostNotifications(context)) return

        val prefs = preferencesRef.get()
        val inboxCacheByProfile = HashMap<String, List<InboxItem>>()

        for ((job, isFailure) in changedJobs) {
            val profile = job.effectiveProfile
            val routineKey = RoutineNotificationKey.cron(profile, job.id)
            if (!prefs.shouldNotifyRoutine(routineKey, isFailure = isFailure)) {
                continue
            }

            val runMarker = job.lastRunAt?.takeIf { it.isNotBlank() }
                ?: "err:${job.failureStreak}:${job.lastError.orEmpty().hashCode()}"
            val dedupKey = "cron:${RoutineNotificationKey.normalizeProfile(profile)}:${job.id}:$runMarker"
            if (!markRunNotified(dedupKey)) continue

            // Hydrate preview text and resumable session ID only for routines that will actually notify.
            val inboxItems = inboxCacheByProfile.getOrPut(profile) {
                try {
                    gatewaySessionEngine.sendRpc<InboxListParams, InboxListResult>(
                        machineId = machine.machineId,
                        method = GatewayMethods.INBOX_LIST,
                        params = InboxListParams(profile = profile, limit = 25),
                    ).items
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            val matchedInbox = inboxItems.firstOrNull { item ->
                item.jobId == job.id && !item.running
            }
            var preview = matchedInbox?.preview.orEmpty()
            var runSessionId = matchedInbox?.sessionId?.takeIf { it.isNotBlank() }

            if (preview.isBlank() || runSessionId.isNullOrBlank()) {
                val latestRun = try {
                    client.getCronJobRuns(
                        machine = machine,
                        jobId = job.id,
                        profile = profile,
                        limit = 1,
                    ).runs.firstOrNull()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    null
                }
                if (latestRun != null) {
                    if (preview.isBlank()) {
                        preview = latestRun.preview.orEmpty()
                    }
                    if (runSessionId.isNullOrBlank() && latestRun.canOpenInChat) {
                        runSessionId = latestRun.id
                    }
                }
            }

            if (!runSessionId.isNullOrBlank()) {
                recordRoutineSessionMeta(
                    sessionId = runSessionId,
                    routineKey = routineKey,
                    routineName = job.displayTitle,
                    profileName = profile,
                )
            }

            val body = if (isFailure) {
                stripMarkdownForNotification(
                    job.lastError?.takeIf { it.isNotBlank() }
                        ?: job.lastDeliveryError?.takeIf { it.isNotBlank() }
                        ?: preview,
                ).ifBlank { "Routine run failed." }
            } else {
                stripMarkdownForNotification(preview)
                    .ifBlank {
                        val sched = job.scheduleDisplay.trim()
                        if (sched.isNotEmpty()) "Finished · $sched" else "Finished."
                    }
            }

            postRoutineRunNotification(
                machineId = machine.machineId,
                profileName = profile,
                routineName = job.displayTitle,
                body = body,
                isFailure = isFailure,
                runSessionId = runSessionId,
                dedupKey = dedupKey,
            )
        }
    }

    internal suspend fun hydrateAndNotifyTriggerChanges(
        machine: MachineEntity,
        profilesFilter: Set<String> = emptySet(),
    ) {
        val client = restClient ?: return
        val triggers = try {
            client.listEventTriggers(machine, profile = "all").triggers
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return
        }

        val changedTriggers = ArrayList<Pair<EventTriggerItem, Boolean>>()
        synchronized(routineLock) {
            val existingMap = triggerWatermarksByMachine[machine.machineId]
            if (existingMap == null) {
                val fresh = HashMap<String, TriggerWatermark>(triggers.size)
                for (trigger in triggers) {
                    fresh[RoutineNotificationKey.trigger(trigger.effectiveProfile, trigger.id)] =
                        trigger.toWatermark()
                }
                triggerWatermarksByMachine[machine.machineId] = fresh
                return
            }

            val nextKeys = HashSet<String>(triggers.size)
            for (trigger in triggers) {
                val key = RoutineNotificationKey.trigger(trigger.effectiveProfile, trigger.id)
                nextKeys.add(key)
                val prev = existingMap[key]
                val next = trigger.toWatermark()
                existingMap[key] = next

                if (profilesFilter.isNotEmpty() &&
                    profilesFilter.none { it.equals(trigger.effectiveProfile, ignoreCase = true) }
                ) {
                    continue
                }
                val isFailure = isFailureStatus(trigger.lastStatus) || !trigger.lastError.isNullOrBlank()
                val triggeredAdvanced = !next.lastTriggeredAt.isNullOrBlank() &&
                    next.lastTriggeredAt != prev?.lastTriggeredAt
                val errorChanged = isFailure && !next.lastError.isNullOrBlank() && next.lastError != prev?.lastError
                if (triggeredAdvanced || errorChanged) {
                    changedTriggers.add(trigger to isFailure)
                }
            }
            existingMap.keys.retainAll(nextKeys)
        }

        if (changedTriggers.isEmpty()) return
        if (appInForeground.get() || !canPostNotifications(context)) return

        val prefs = preferencesRef.get()
        for ((trigger, isFailure) in changedTriggers) {
            val profile = trigger.effectiveProfile
            val routineKey = RoutineNotificationKey.trigger(profile, trigger.id)
            if (!prefs.shouldNotifyRoutine(routineKey, isFailure = isFailure)) continue

            val marker = trigger.lastTriggeredAt?.takeIf { it.isNotBlank() }
                ?: "err:${trigger.lastError.orEmpty().hashCode()}"
            val dedupKey = "trigger:${RoutineNotificationKey.normalizeProfile(profile)}:${trigger.id}:$marker"
            if (!markRunNotified(dedupKey)) continue

            val latestDelivery = try {
                client.listEventTriggerDeliveries(machine, trigger.id, limit = 1)
                    .deliveries
                    .firstOrNull()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }

            val runSessionId = latestDelivery?.runSessionId?.takeIf { it.isNotBlank() }
            if (!runSessionId.isNullOrBlank()) {
                recordRoutineSessionMeta(
                    sessionId = runSessionId,
                    routineKey = routineKey,
                    routineName = trigger.displayTitle,
                    profileName = profile,
                )
            }

            val effectiveFailure = isFailure || isFailureStatus(latestDelivery?.status)
            val body = if (effectiveFailure) {
                stripMarkdownForNotification(
                    trigger.lastError?.takeIf { it.isNotBlank() }
                        ?: latestDelivery?.reason?.takeIf { it.isNotBlank() }
                        ?: latestDelivery?.summary.orEmpty(),
                ).ifBlank { "Event trigger failed." }
            } else {
                stripMarkdownForNotification(
                    latestDelivery?.summary?.takeIf { it.isNotBlank() }
                        ?: latestDelivery?.reason.orEmpty(),
                ).ifBlank { "Triggered via ${trigger.sourceDisplayLabel.lowercase()}." }
            }

            postRoutineRunNotification(
                machineId = machine.machineId,
                profileName = profile,
                routineName = trigger.displayTitle,
                body = body,
                isFailure = effectiveFailure,
                runSessionId = runSessionId,
                dedupKey = dedupKey,
            )
        }
    }

    private fun postRoutineRunNotification(
        machineId: String,
        profileName: String,
        routineName: String,
        body: String,
        isFailure: Boolean,
        runSessionId: String?,
        dedupKey: String,
    ) {
        ensureChannelsCreated()
        val title = formatRoutineNotificationTitle(
            profileName = profileName,
            routineName = routineName,
            isFailure = isFailure,
        )
        val canOpenSession = machineId.isNotBlank() &&
            !runSessionId.isNullOrBlank() &&
            !runSessionId.startsWith("cron_output:")
        val tapIntent = if (canOpenSession) {
            HyloSystemIntents.openSessionIntent(
                context = context,
                machineId = machineId,
                profileName = profileName,
                sessionId = runSessionId.orEmpty(),
                title = routineName,
            )
        } else {
            HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.ROUTINES)
        }
        val notifId = routineNotificationId(dedupKey)
        postNotificationSafely(
            notifId,
            buildStatusAlertNotification(
                channelId = CHANNEL_CRON_BACKGROUND,
                title = title,
                body = body,
                tapIntent = tapIntent,
                notificationId = notifId,
                groupKey = GROUP_ROUTINES,
                onlyAlertOnce = true,
            ),
        )
    }

    internal fun syncApprovalAlerts(pendingRequests: List<PendingServerRequest>) {
        synchronized(approvalLock) {
            latestPendingRequests = pendingRequests
            val currentById = pendingRequests.associateBy { it.id }

            // Cancel notifications for answered/dismissed requests OR newly disabled categories.
            val toCancel = notifiedRequestIds.filter { requestId ->
                val req = currentById[requestId]
                req == null || !shouldPostApprovalAlert(req)
            }
            toCancel.forEach { requestId ->
                notificationManager.cancel(approvalNotificationId(requestId))
                notifiedRequestIds.remove(requestId)
            }

            if (appInForeground.get()) {
                reconcileBrowserHandoffStages(pendingRequests)
                return
            }

            // Notify any newly arrived (or newly enabled) interactive requests while backgrounded.
            pendingRequests.forEach { req ->
                if (req.id !in notifiedRequestIds && shouldPostApprovalAlert(req)) {
                    postApprovalAlert(req)
                    notifiedRequestIds.add(req.id)
                }
            }
            reconcileBrowserHandoffStages(pendingRequests)
        }
    }

    internal fun syncConnectionAlerts(pendingOperations: List<PendingConnectionOperation>) {
        synchronized(approvalLock) {
            latestPendingConnections = pendingOperations
            val currentByOpId = pendingOperations.associateBy { it.opId }

            val toCancel = notifiedConnectionOpIds.filter { opId ->
                val op = currentByOpId[opId]
                op == null || !shouldPostConnectionAlert(op)
            }
            toCancel.forEach { opId ->
                notificationManager.cancel(connectionNotificationId(opId))
                notifiedConnectionOpIds.remove(opId)
            }

            if (appInForeground.get()) {
                return
            }

            pendingOperations.forEach { op ->
                if (op.opId !in notifiedConnectionOpIds && shouldPostConnectionAlert(op)) {
                    postConnectionAlert(op)
                    notifiedConnectionOpIds.add(op.opId)
                }
            }
        }
    }

    /**
     * Reflects active `browser.handoff` server requests in in-flight Live Update progress
     * (`LiveTurnStage.BROWSER_HANDOFF`) and restores the prior stage once the handoff resolves.
     */
    private fun reconcileBrowserHandoffStages(pendingRequests: List<PendingServerRequest>) {
        val handoffBySession = pendingRequests
            .mapNotNull { req ->
                val params = (req.payload as? ServerRequestPayload.BrowserHandoff)?.params ?: return@mapNotNull null
                val sid = req.sessionId.ifBlank { params.sessionId }
                if (sid.isBlank()) null else sid to params
            }
            .associate { it.first to it.second }

        val toNotify = ArrayList<Pair<Int, LiveTurnSnapshot>>()
        synchronized(runLock) {
            var primaryChanged = false
            for ((sessionKey, entry) in activeRuns.entries) {
                val handoff = handoffBySession[sessionKey]
                if (handoff != null && !entry.handoffActive) {
                    val preSnapshot = entry.snapshot
                    val updated = preSnapshot.copy(
                        stage = LiveTurnStage.BROWSER_HANDOFF,
                        detail = "Browser takeover needed · ${handoff.displayOrigin.ifBlank { "remote browser" }}",
                        progress = LiveTurnStage.BROWSER_HANDOFF.defaultProgress,
                    )
                    activeRuns[sessionKey] = entry.copy(
                        snapshot = updated,
                        handoffActive = true,
                        preHandoffSnapshot = preSnapshot,
                    )
                    primaryChanged = true
                    toNotify.add(entry.notificationId to updated)
                } else if (handoff == null && entry.handoffActive) {
                    val restored = entry.preHandoffSnapshot ?: entry.snapshot.copy(
                        stage = entry.parentStage,
                        detail = entry.parentDetail,
                        progress = entry.parentProgress,
                    )
                    activeRuns[sessionKey] = entry.copy(
                        snapshot = restored,
                        handoffActive = false,
                        preHandoffSnapshot = null,
                    )
                    primaryChanged = true
                    toNotify.add(entry.notificationId to restored)
                }
            }
            if (primaryChanged) {
                refreshPrimaryActiveTurnLocked()
            }
        }
        toNotify.forEach { (notificationId, snapshot) ->
            notifyLiveUpdate(notificationId, snapshot)
        }
    }

    private fun shouldPostApprovalAlert(request: PendingServerRequest): Boolean {
        if (isSessionVisibleInBubble(request.machineId, request.sessionId)) return false
        val prefs = preferencesRef.get()
        return if (isRoutineRequest(request)) {
            prefs.routineApprovalsNotificationsEnabled
        } else {
            prefs.chatApprovalsNotificationsEnabled
        }
    }

    private fun shouldPostConnectionAlert(operation: PendingConnectionOperation): Boolean {
        val sid = operation.sessionId.ifBlank { operation.storedSessionId }
        if (isSessionVisibleInBubble(operation.machineId, sid)) return false
        val prefs = preferencesRef.get()
        return if (isRoutineSession(sid)) {
            prefs.routineApprovalsNotificationsEnabled
        } else {
            prefs.chatApprovalsNotificationsEnabled
        }
    }

    internal fun isRoutineRequest(request: PendingServerRequest): Boolean {
        val ownerHint = (request.payload as? ServerRequestPayload.Clarify)?.params?.owner
        return isRoutineSession(request.sessionId, extraHint = ownerHint)
    }

    internal fun isRoutineSession(
        sessionId: String,
        extraHint: String? = null,
    ): Boolean {
        if (isRoutineHint(extraHint)) return true
        if (sessionId.isBlank()) return false
        if (isRoutineSessionId(sessionId)) return true
        if (routineSessionMetaById.containsKey(sessionId)) return true
        if (sessionId in dbRoutineSessionIds) return true
        val liveRoutine = synchronized(runLock) { activeRuns[sessionId]?.snapshot?.isRoutine == true }
        return liveRoutine
    }

    internal fun recordRoutineSessionMeta(
        sessionId: String,
        routineKey: String?,
        routineName: String,
        profileName: String,
    ) {
        if (sessionId.isBlank()) return
        if (routineSessionMetaById.size >= MAX_TRACKED_ROUTINE_SESSIONS &&
            !routineSessionMetaById.containsKey(sessionId)
        ) {
            val firstKey = routineSessionMetaById.keys.firstOrNull()
            if (firstKey != null) {
                routineSessionMetaById.remove(firstKey)
            }
        }
        routineSessionMetaById[sessionId] = RoutineSessionMeta(
            routineKey = routineKey,
            routineName = routineName.trim(),
            profileName = profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME },
        )
    }

    private fun markRunNotified(dedupKey: String): Boolean = synchronized(routineLock) {
        if (dedupKey in notifiedRunKeys) return false
        notifiedRunKeys.add(dedupKey)
        while (notifiedRunKeys.size > MAX_NOTIFIED_RUN_KEYS) {
            val oldest = notifiedRunKeys.firstOrNull() ?: break
            notifiedRunKeys.remove(oldest)
        }
        true
    }

    fun publishLiveUpdate(snapshot: LiveTurnSnapshot) {
        val key = snapshot.sessionId.ifBlank { "_default" }
        publishLiveUpdateForSession(key, snapshot)
    }

    private fun publishLiveUpdateForSession(sessionKey: String, snapshot: LiveTurnSnapshot) {
        val notificationId: Int
        val publishedSnapshot: LiveTurnSnapshot
        synchronized(runLock) {
            val existing = activeRuns[sessionKey]
            notificationId = existing?.notificationId ?: allocateNotificationIdLocked(sessionKey)
            val subIds = existing?.activeSubagentIds?.let { LinkedHashSet(it) } ?: LinkedHashSet()
            val isParentStage = snapshot.stage != LiveTurnStage.SUBAGENT
            val handoffActive = existing?.handoffActive == true
            val preserveHandoff = handoffActive && snapshot.stage != LiveTurnStage.BROWSER_HANDOFF
            val effectiveSnapshot = if (preserveHandoff && existing != null) existing.snapshot else snapshot
            val preHandoff = if (preserveHandoff) snapshot else existing?.preHandoffSnapshot
            activeRuns[sessionKey] = LiveRunEntry(
                notificationId = notificationId,
                snapshot = effectiveSnapshot,
                activeSubagentIds = subIds,
                previewTextTail = existing?.previewTextTail.orEmpty(),
                hasActiveMainTurn = true,
                parentStage = if (isParentStage) snapshot.stage else (existing?.parentStage ?: snapshot.stage),
                parentDetail = if (isParentStage) snapshot.detail else (existing?.parentDetail ?: snapshot.detail),
                parentProgress = if (isParentStage) snapshot.progress else (existing?.parentProgress ?: snapshot.progress),
                pendingReplyTitle = null,
                pendingReplySummary = null,
                handoffActive = handoffActive,
                preHandoffSnapshot = preHandoff,
            )
            refreshPrimaryActiveTurnLocked()
            publishedSnapshot = effectiveSnapshot
        }
        notifyLiveUpdate(notificationId, publishedSnapshot)
    }

    private fun notifyLiveUpdate(notificationId: Int, snapshot: LiveTurnSnapshot) {
        if (!canPostNotifications(context)) return
        var snapshotToPostNow: LiveTurnSnapshot? = null
        synchronized(liveNotifyLock) {
            val state = liveNotifyStates.getOrPut(notificationId) { LiveNotificationThrottleState() }
            if (
                state.pendingSnapshot == snapshot ||
                (state.pendingSnapshot == null && state.lastPostedSnapshot == snapshot)
            ) {
                return
            }
            val now = monotonicClockMs()
            val elapsed = if (state.lastPostedAtMs == Long.MIN_VALUE) {
                Long.MAX_VALUE
            } else {
                (now - state.lastPostedAtMs).coerceAtLeast(0L)
            }
            if (elapsed >= LIVE_UPDATE_MIN_INTERVAL_MS && state.flushJob == null) {
                state.lastPostedAtMs = now
                state.lastPostedSnapshot = snapshot
                state.pendingSnapshot = null
                snapshotToPostNow = snapshot
            } else {
                state.pendingSnapshot = snapshot
                if (state.flushJob == null) {
                    val delayMs = (LIVE_UPDATE_MIN_INTERVAL_MS - elapsed)
                        .coerceIn(1L, LIVE_UPDATE_MIN_INTERVAL_MS)
                    state.flushJob = scope.launch {
                        delay(delayMs)
                        flushPendingLiveUpdate(notificationId)
                    }
                }
            }
        }
        snapshotToPostNow?.let { postLiveUpdateImmediate(notificationId, it) }
    }

    private fun flushPendingLiveUpdate(notificationId: Int) {
        val toPost: LiveTurnSnapshot? = synchronized(liveNotifyLock) {
            val state = liveNotifyStates[notificationId] ?: return
            state.flushJob = null
            val pending = state.pendingSnapshot ?: return
            state.pendingSnapshot = null
            val stillActive = synchronized(runLock) {
                activeRuns.values.any { it.notificationId == notificationId }
            }
            if (!stillActive || state.lastPostedSnapshot == pending) {
                null
            } else {
                state.lastPostedAtMs = monotonicClockMs()
                state.lastPostedSnapshot = pending
                pending
            }
        }
        if (toPost != null) {
            postLiveUpdateImmediate(notificationId, toPost)
        }
    }

    private fun postLiveUpdateImmediate(notificationId: Int, snapshot: LiveTurnSnapshot) {
        if (!canPostNotifications(context)) return
        ensureChannelsCreated()
        val notification = buildLiveUpdateNotification(snapshot, notificationId)
        postNotificationSafely(notificationId, notification)
    }

    private fun cancelPendingLiveUpdate(notificationId: Int) {
        synchronized(liveNotifyLock) {
            liveNotifyStates.remove(notificationId)?.flushJob?.cancel()
        }
    }

    private fun cancelAllPendingLiveUpdates() {
        synchronized(liveNotifyLock) {
            liveNotifyStates.values.forEach { it.flushJob?.cancel() }
            liveNotifyStates.clear()
        }
    }

    private fun clearSessionLiveUpdate(sessionKey: String) {
        val removedId: Int? = synchronized(runLock) {
            val entry = activeRuns.remove(sessionKey)
            refreshPrimaryActiveTurnLocked()
            entry?.notificationId
        }
        if (removedId != null) {
            cancelPendingLiveUpdate(removedId)
            notificationManager.cancel(removedId)
        }
    }

    fun clearMachineState(machineId: String) {
        if (machineId.isBlank()) return
        synchronized(routineLock) {
            cronWatermarksByMachine.remove(machineId)
            triggerWatermarksByMachine.remove(machineId)
        }
        val removedIds: List<Int> = synchronized(runLock) {
            val ids = activeRuns.entries
                .filter { it.value.snapshot.machineId == machineId }
                .map { it.value.notificationId }
            activeRuns.entries.removeAll { it.value.snapshot.machineId == machineId }
            refreshPrimaryActiveTurnLocked()
            ids
        }
        removedIds.forEach { notificationManager.cancel(it) }
    }

    fun clearLiveUpdate() {
        val idsToCancel: List<Int> = synchronized(runLock) {
            val ids = activeRuns.values.map { it.notificationId }
            activeRuns.clear()
            _activeTurn.value = null
            ids
        }
        cancelAllPendingLiveUpdates()
        if (idsToCancel.isEmpty()) {
            notificationManager.cancel(LIVE_UPDATE_NOTIFICATION_ID)
        } else {
            idsToCancel.forEach { notificationManager.cancel(it) }
        }
    }

    private fun primaryActiveSessionKey(): String? = synchronized(runLock) {
        activeRuns.entries.firstOrNull { it.value.notificationId == LIVE_UPDATE_NOTIFICATION_ID }?.key
            ?: activeRuns.keys.lastOrNull()
    }

    private fun refreshPrimaryActiveTurnLocked() {
        val primary = activeRuns.values.firstOrNull { it.notificationId == LIVE_UPDATE_NOTIFICATION_ID }
            ?: activeRuns.values.lastOrNull()
        _activeTurn.value = primary?.snapshot
    }

    private fun allocateNotificationIdLocked(sessionKey: String): Int {
        val used = activeRuns.values.mapTo(HashSet()) { it.notificationId }
        if (LIVE_UPDATE_NOTIFICATION_ID !in used) {
            return LIVE_UPDATE_NOTIFICATION_ID
        }
        if (used.size >= LIVE_UPDATE_NOTIFICATION_MAX_ID - LIVE_UPDATE_NOTIFICATION_ID + 1) {
            return LIVE_UPDATE_NOTIFICATION_ID
        }
        var candidate = LIVE_UPDATE_NOTIFICATION_ID + 1 + ((sessionKey.hashCode() and 0x7FFF) % 90)
        while (candidate in used) {
            candidate = if (candidate >= LIVE_UPDATE_NOTIFICATION_MAX_ID) {
                LIVE_UPDATE_NOTIFICATION_ID + 1
            } else {
                candidate + 1
            }
        }
        return candidate
    }

    fun postApprovalAlert(request: PendingServerRequest) {
        if (appInForeground.get() || !canPostNotifications(context)) return
        if (!shouldPostApprovalAlert(request)) return
        ensureChannelsCreated()
        val notification = buildApprovalNotification(request)
        postNotificationSafely(approvalNotificationId(request.id), notification)
    }

    fun postConnectionAlert(operation: PendingConnectionOperation) {
        if (appInForeground.get() || !canPostNotifications(context)) return
        if (!shouldPostConnectionAlert(operation)) return
        ensureChannelsCreated()
        val notification = buildConnectionNotification(operation)
        postNotificationSafely(connectionNotificationId(operation.opId), notification)
    }

    /**
     * Strictly tap-to-open alert for `connection.request` (no quick-approve actions, matching
     * `Sudo`/`Secret`/`Vault*` since MCP installs and credentials require full in-app review).
     */
    internal fun buildConnectionNotification(operation: PendingConnectionOperation): Notification {
        val sid = operation.sessionId.ifBlank { operation.storedSessionId }
        val isRoutine = isRoutineSession(sid)
        val routineMeta = routineSessionMetaById[sid]
        val resolvedProfile = operation.profileName?.takeIf { it.isNotBlank() }
            ?: sid.takeIf { it.isNotBlank() && operation.machineId.isNotBlank() }
                ?.let { id ->
                    gatewaySessionEngine.getSessionWatermark(operation.machineId, id)
                        ?.profileName
                        ?.takeIf { it.isNotBlank() }
                }
            ?: routineMeta?.profileName?.takeIf { it.isNotBlank() }
            ?: primaryMachine?.activeProfileName?.ifBlank { "default" }
            ?: "default"

        val baseTitle = "Connection approval needed"
        val title = when {
            isRoutine && routineMeta != null && routineMeta.routineName.isNotBlank() ->
                "@$resolvedProfile · ${routineMeta.routineName} — $baseTitle"
            isRoutine -> "@$resolvedProfile · Routine — $baseTitle"
            !resolvedProfile.equals("default", ignoreCase = true) ->
                "@$resolvedProfile · $baseTitle"
            else -> baseTitle
        }
        val body = if (operation.hasSecretFields) {
            "Tap to review connection approval and securely enter credentials in Hylo."
        } else {
            "Tap to review in Hylo: ${operation.primaryTargetSummary.take(96)}"
        }

        val notifId = connectionNotificationId(operation.opId)
        val channelId = if (isRoutine) CHANNEL_ROUTINE_APPROVALS else CHANNEL_APPROVALS
        val groupKey = if (isRoutine) GROUP_ROUTINE_APPROVALS else GROUP_CHAT_APPROVALS
        val tapIntent = HyloSystemIntents.openSessionIntent(
            context = context,
            machineId = operation.machineId,
            profileName = resolvedProfile,
            sessionId = sid,
            title = title,
        )
        val contentIntent = HyloSystemIntents.activityPendingIntent(
            context = context,
            requestCode = notifId,
            intent = tapIntent,
        )

        return NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setGroup(groupKey)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                buildPublicNotification(
                    channelId = channelId,
                    publicText = "Action required in Hylo",
                    category = NotificationCompat.CATEGORY_MESSAGE,
                ),
            )
            .setContentIntent(contentIntent)
            .build()
    }

    private fun buildPublicNotification(
        channelId: String,
        publicText: String,
        category: String,
    ): Notification = NotificationCompat.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_hylo_notification)
        .setContentTitle("Hylo")
        .setContentText(publicText)
        .setCategory(category)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .build()

    internal fun buildLiveUpdateNotification(
        snapshot: LiveTurnSnapshot,
        notificationId: Int = LIVE_UPDATE_NOTIFICATION_ID,
    ): Notification {
        val tapIntent = if (snapshot.sessionId.isNotBlank()) {
            HyloSystemIntents.openSessionIntent(
                context = context,
                machineId = snapshot.machineId,
                profileName = snapshot.profileName,
                sessionId = snapshot.sessionId,
                title = snapshot.title,
            )
        } else {
            HyloSystemIntents.newChatIntent(context, profileOverride = snapshot.profileName)
        }
        val contentIntent = HyloSystemIntents.activityPendingIntent(
            context = context,
            requestCode = notificationId,
            intent = tapIntent,
        )

        val publicVersion = buildPublicNotification(
            channelId = CHANNEL_LIVE_UPDATES,
            publicText = "Agent turn active",
            category = NotificationCompat.CATEGORY_PROGRESS,
        )

        return if (Build.VERSION.SDK_INT >= 36) {
            buildAndroid16LiveUpdateNotification(snapshot, contentIntent, publicVersion)
        } else {
            NotificationCompat.Builder(context, CHANNEL_LIVE_UPDATES)
                .setSmallIcon(R.drawable.ic_hylo_notification)
                .setContentTitle(snapshot.title.ifBlank { "Hermes is working" })
                .setContentText(snapshot.detail.ifBlank { snapshot.stage.label })
                .setSubText(snapshot.shortChipText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setProgress(100, snapshot.progress.coerceIn(0, 100), false)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
                .setContentIntent(contentIntent)
                .build()
        }
    }

    @RequiresApi(36)
    private fun buildAndroid16LiveUpdateNotification(
        snapshot: LiveTurnSnapshot,
        contentIntent: android.app.PendingIntent,
        publicVersion: Notification,
    ): Notification {
        val progressStyle = Notification.ProgressStyle()
            .setStyledByProgress(true)
            .setProgress(snapshot.progress.coerceIn(0, 100))
            .addProgressSegment(
                Notification.ProgressStyle.Segment(34).setColor(COLOR_SEGMENT_THINKING),
            )
            .addProgressSegment(
                Notification.ProgressStyle.Segment(38).setColor(COLOR_SEGMENT_TOOLS),
            )
            .addProgressSegment(
                Notification.ProgressStyle.Segment(28).setColor(COLOR_SEGMENT_STREAMING),
            )

        return Notification.Builder(context, CHANNEL_LIVE_UPDATES)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(snapshot.title.ifBlank { "Hermes is working" })
            .setContentText(snapshot.detail.ifBlank { snapshot.stage.label })
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addExtras(Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })
            .setShortCriticalText(snapshot.shortChipText)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setStyle(progressStyle)
            .setContentIntent(contentIntent)
            .build()
    }

    internal fun buildApprovalNotification(request: PendingServerRequest): Notification {
        val isRoutine = isRoutineRequest(request)
        val routineMeta = routineSessionMetaById[request.sessionId]
        val resolvedProfile = request.sessionId.takeIf { it.isNotBlank() && request.machineId.isNotBlank() }
            ?.let { sid ->
                gatewaySessionEngine.getSessionWatermark(request.machineId, sid)
                    ?.profileName
                    ?.takeIf { it.isNotBlank() }
            }
            ?: (request.transport as? ServerRequestTransport.CanonicalControl)
                ?.profileName
                ?.takeIf { it.isNotBlank() }
            ?: (request.payload as? ServerRequestPayload.BrowserHandoff)
                ?.params
                ?.profile
                ?.takeIf { it.isNotBlank() }
            ?: routineMeta?.profileName?.takeIf { it.isNotBlank() }
            ?: primaryMachine?.activeProfileName?.ifBlank { "default" }
            ?: "default"

        val (baseTitle, body) = when (val payload = request.payload) {
            is ServerRequestPayload.Approval -> {
                val cmdSnippet = payload.params.command.take(96).ifBlank { payload.params.description.take(96) }
                "Approval needed" to cmdSnippet.ifBlank { "Hermes requested permission to run a command." }
            }
            is ServerRequestPayload.Clarify -> {
                val firstQuestion = payload.params.questions.firstOrNull()?.question.orEmpty()
                "Hermes has a question" to firstQuestion.take(120).ifBlank { "Input needed to continue." }
            }
            is ServerRequestPayload.Sudo -> {
                "Privileged command prompt" to "Tap to respond securely to a sudo authentication prompt in Hylo."
            }
            is ServerRequestPayload.Secret -> {
                // Never place secret values or sensitive metadata in notification text.
                "Secret input requested" to "Tap to securely provide credentials in Hylo."
            }
            is ServerRequestPayload.VaultCode,
            is ServerRequestPayload.VaultUnlock,
            is ServerRequestPayload.VaultSaveLogin,
            -> {
                "Vault action requested" to "Tap to complete the protected vault request in Hylo."
            }
            is ServerRequestPayload.BrowserHandoff -> {
                val target = payload.params.displayOrigin.ifBlank { "remote browser" }
                "Browser takeover needed" to "Tap to take control of $target in Hylo."
            }
            is ServerRequestPayload.Unsupported -> {
                "Action required" to "Open Hylo to respond to ${request.method}."
            }
        }

        val title = when {
            isRoutine && routineMeta != null && routineMeta.routineName.isNotBlank() ->
                "@$resolvedProfile · ${routineMeta.routineName} — $baseTitle"
            isRoutine -> "@$resolvedProfile · Routine — $baseTitle"
            !resolvedProfile.equals("default", ignoreCase = true) ->
                "@$resolvedProfile · $baseTitle"
            else -> baseTitle
        }

        val notifId = approvalNotificationId(request.id)
        val browserHandoffPayload = request.payload as? ServerRequestPayload.BrowserHandoff
        val channelId = when {
            browserHandoffPayload != null -> CHANNEL_APPROVALS
            isRoutine -> CHANNEL_ROUTINE_APPROVALS
            else -> CHANNEL_APPROVALS
        }
        val groupKey = when {
            browserHandoffPayload != null -> GROUP_CHAT_APPROVALS
            isRoutine -> GROUP_ROUTINE_APPROVALS
            else -> GROUP_CHAT_APPROVALS
        }
        val tapIntent = if (browserHandoffPayload != null) {
            HyloSystemIntents.openBrowserHandoffIntent(
                context = context,
                machineId = request.machineId,
                profileName = resolvedProfile,
                sessionId = request.sessionId,
                requestId = request.id,
                browserSessionId = browserHandoffPayload.params.browserSessionId,
                title = title,
            )
        } else {
            HyloSystemIntents.openSessionIntent(
                context = context,
                machineId = request.machineId,
                profileName = resolvedProfile,
                sessionId = request.sessionId,
                title = title,
            )
        }
        val contentIntent = HyloSystemIntents.activityPendingIntent(
            context = context,
            requestCode = notifId,
            intent = tapIntent,
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setGroup(groupKey)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                buildPublicNotification(
                    channelId = channelId,
                    publicText = "Action required in Hylo",
                    category = NotificationCompat.CATEGORY_MESSAGE,
                ),
            )
            .setContentIntent(contentIntent)

        when (val payload = request.payload) {
            is ServerRequestPayload.Approval -> {
                // High-risk, `Always`, `Sudo`, `Secret`, and `Vault*` always remain tap-to-open only.
                if (!payload.params.isHighRiskApproval()) {
                    val approveIntent = HyloSystemIntents.broadcastPendingIntent(
                        context = context,
                        requestCode = notifId * 10 + 1,
                        intent = HyloSystemIntents.notificationApprovalIntent(
                            context = context,
                            requestId = request.id,
                            notificationId = notifId,
                            approveOnce = true,
                            machineId = request.machineId,
                            profileName = resolvedProfile,
                            sessionId = request.sessionId,
                        ),
                        mutable = false,
                    )
                    val denyIntent = HyloSystemIntents.broadcastPendingIntent(
                        context = context,
                        requestCode = notifId * 10 + 2,
                        intent = HyloSystemIntents.notificationApprovalIntent(
                            context = context,
                            requestId = request.id,
                            notificationId = notifId,
                            approveOnce = false,
                            machineId = request.machineId,
                            profileName = resolvedProfile,
                            sessionId = request.sessionId,
                        ),
                        mutable = false,
                    )
                    builder.addAction(
                        NotificationCompat.Action.Builder(0, "Approve once", approveIntent)
                            .setAuthenticationRequired(true)
                            .build(),
                    )
                    builder.addAction(
                        NotificationCompat.Action.Builder(0, "Deny", denyIntent)
                            .setAuthenticationRequired(true)
                            .build(),
                    )
                }
            }

            is ServerRequestPayload.Clarify -> {
                val singleQuestion = payload.params.questions.singleOrNull()
                if (singleQuestion != null && !singleQuestion.multiSelect) {
                    val remoteInput = RemoteInput.Builder(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY)
                        .setLabel(singleQuestion.question.take(40).ifBlank { "Reply" })
                        .apply {
                            val quickChoices = singleQuestion.choices
                                ?.filter { it.isNotBlank() }
                                ?.take(5)
                                ?.map { it.take(48) }
                                ?.toTypedArray()
                            if (!quickChoices.isNullOrEmpty()) {
                                setChoices(quickChoices)
                            }
                        }
                        .build()
                    val replyPendingIntent = HyloSystemIntents.broadcastPendingIntent(
                        context = context,
                        requestCode = notifId * 10 + 3,
                        intent = HyloSystemIntents.notificationClarifyReplyIntent(
                            context = context,
                            requestId = request.id,
                            questionId = singleQuestion.qid,
                            notificationId = notifId,
                            machineId = request.machineId,
                            profileName = resolvedProfile,
                            sessionId = request.sessionId,
                        ),
                        mutable = true,
                    )
                    builder.addAction(
                        NotificationCompat.Action.Builder(0, "Reply", replyPendingIntent)
                            .addRemoteInput(remoteInput)
                            .setAllowGeneratedReplies(false)
                            .setAuthenticationRequired(true)
                            .build(),
                    )
                }
            }

            else -> Unit
        }

        return builder.build()
    }

    internal fun buildBackgroundReplyNotification(
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        summary: String,
        notificationId: Int = completionNotificationId("reply:$machineId:$sessionId"),
    ): Notification {
        val tapIntent = HyloSystemIntents.openSessionIntent(
            context = context,
            machineId = machineId,
            profileName = profileName,
            sessionId = sessionId,
            title = title,
        )
        val contentIntent = HyloSystemIntents.activityPendingIntent(
            context = context,
            requestCode = notificationId,
            intent = tapIntent,
        )
        val remoteInput = RemoteInput.Builder(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY)
            .setLabel("Quick reply")
            .build()
        val replyPendingIntent = HyloSystemIntents.broadcastPendingIntent(
            context = context,
            requestCode = notificationId * 10 + 4,
            intent = HyloSystemIntents.notificationQuickReplyIntent(
                context = context,
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                notificationId = notificationId,
            ),
            mutable = true,
        )

        return NotificationCompat.Builder(context, CHANNEL_CHAT_REPLIES)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(title)
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setGroup(GROUP_CHAT_REPLIES)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                buildPublicNotification(
                    channelId = CHANNEL_CHAT_REPLIES,
                    publicText = "New reply in Hylo",
                    category = NotificationCompat.CATEGORY_MESSAGE,
                ),
            )
            .setContentIntent(contentIntent)
            .addAction(
                NotificationCompat.Action.Builder(0, "Reply", replyPendingIntent)
                    .addRemoteInput(remoteInput)
                    .setAllowGeneratedReplies(false)
                    .setAuthenticationRequired(true)
                    .build(),
            )
            .build()
    }

    internal fun pushBubbleConversationShortcut(
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        model: String = "",
    ): String {
        val cleanProfile = profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        val shortcutId = bubbleShortcutId(machineId, cleanProfile, sessionId)
        val displayTitle = title.trim().ifBlank { "@$cleanProfile" }
        val shortLabel = displayTitle.take(MAX_SHORTCUT_SHORT_LABEL_CHARS)
        val longLabel = displayTitle.take(MAX_SHORTCUT_LONG_LABEL_CHARS)
        val avatarIcon = IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        val person = Person.Builder()
            .setKey(shortcutId)
            .setName(shortLabel)
            .setIcon(avatarIcon)
            .setImportant(true)
            .build()
        val shortcutIntent = HyloSystemIntents.openSessionIntent(
            context = context,
            machineId = machineId,
            profileName = cleanProfile,
            sessionId = sessionId,
            title = displayTitle,
            model = model,
        )
        val shortcut = ShortcutInfoCompat.Builder(context, shortcutId)
            .setShortLabel(shortLabel)
            .setLongLabel(longLabel)
            .setIcon(avatarIcon)
            .setIntent(shortcutIntent)
            .setCategories(setOf(SHORTCUT_CATEGORY_CONVERSATION))
            .setLongLived(true)
            .setPerson(person)
            .build()
        runCatching {
            ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
        }
        return shortcutId
    }

    internal fun buildBubbleChatNotification(
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        summary: String,
        model: String = "",
        notificationId: Int = completionNotificationId("reply:$machineId:$sessionId"),
        sdkInt: Int = Build.VERSION.SDK_INT,
        bubblesAllowedOverride: Boolean? = null,
        autoExpandBubble: Boolean = false,
        suppressNotification: Boolean = false,
    ): Notification {
        val cleanProfile = profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        val shortcutId = bubbleShortcutId(machineId, cleanProfile, sessionId)
        val displayTitle = title.trim().ifBlank { "@$cleanProfile" }
        val displaySummary = summary.trim().ifBlank { "Reply ready." }
        val avatarIcon = IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        val userProfile = preferencesRef.get().userProfile
        val selfAvatarBitmap = UserAvatarStorage.decodeNotificationAvatarBitmap(
            context = context,
            avatarFilePath = userProfile.avatarFilePath,
        )
        val selfUser = Person.Builder()
            .setKey("hylo_user")
            .setName(userProfile.resolvedDisplayName)
            .apply {
                if (selfAvatarBitmap != null) {
                    setIcon(IconCompat.createWithBitmap(selfAvatarBitmap))
                }
            }
            .build()
        val person = Person.Builder()
            .setKey(shortcutId)
            .setName(displayTitle.take(MAX_SHORTCUT_SHORT_LABEL_CHARS))
            .setIcon(avatarIcon)
            .setImportant(true)
            .build()
        val messagingStyle = NotificationCompat.MessagingStyle(selfUser)
            .setConversationTitle(displayTitle)
            .addMessage(displaySummary, System.currentTimeMillis(), person)

        val tapIntent = HyloSystemIntents.openSessionIntent(
            context = context,
            machineId = machineId,
            profileName = cleanProfile,
            sessionId = sessionId,
            title = displayTitle,
            model = model,
        )
        val contentIntent = HyloSystemIntents.activityPendingIntent(
            context = context,
            requestCode = notificationId,
            intent = tapIntent,
        )
        val remoteInput = RemoteInput.Builder(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY)
            .setLabel("Quick reply")
            .build()
        val replyPendingIntent = HyloSystemIntents.broadcastPendingIntent(
            context = context,
            requestCode = notificationId * 10 + 4,
            intent = HyloSystemIntents.notificationQuickReplyIntent(
                context = context,
                machineId = machineId,
                profileName = cleanProfile,
                sessionId = sessionId,
                notificationId = notificationId,
            ),
            mutable = true,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_CHAT_REPLIES)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(displayTitle)
            .setContentText(displaySummary)
            .setStyle(messagingStyle)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setGroup(GROUP_CHAT_REPLIES)
            .setOnlyAlertOnce(true)
            .setAutoCancel(!autoExpandBubble)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                buildPublicNotification(
                    channelId = CHANNEL_CHAT_REPLIES,
                    publicText = "New reply in Hylo",
                    category = NotificationCompat.CATEGORY_MESSAGE,
                ),
            )
            .setContentIntent(contentIntent)
            .addAction(
                NotificationCompat.Action.Builder(0, "Reply", replyPendingIntent)
                    .addRemoteInput(remoteInput)
                    .setAllowGeneratedReplies(false)
                    .setAuthenticationRequired(true)
                    .build(),
            )

        val attachBubbleMetadata = sdkInt >= Build.VERSION_CODES.R && bubblesAllowedOverride != false
        if (attachBubbleMetadata) {
            pushBubbleConversationShortcut(
                machineId = machineId,
                profileName = cleanProfile,
                sessionId = sessionId,
                title = displayTitle,
                model = model,
            )
            val bubblePendingIntent = HyloSystemIntents.bubbleChatPendingIntent(
                context = context,
                requestCode = notificationId * 10 + 5,
                machineId = machineId,
                profileName = cleanProfile,
                sessionId = sessionId,
                title = displayTitle,
                model = model,
            )
            val bubbleMetadata = NotificationCompat.BubbleMetadata.Builder(bubblePendingIntent, avatarIcon)
                .setDesiredHeight(BUBBLE_DESIRED_HEIGHT_DP)
                .setAutoExpandBubble(autoExpandBubble)
                .setSuppressNotification(suppressNotification)
                .build()
            builder
                .setBubbleMetadata(bubbleMetadata)
                .setShortcutId(shortcutId)
                .addPerson(person)
        }

        return builder.build()
    }

    fun openSessionAsBubble(
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        model: String = "",
        summary: String = "Chat ready in bubble",
    ): Boolean {
        if (machineId.isBlank() || sessionId.isBlank()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        if (!canPostNotifications(context)) return false
        ensureChannelsCreated()
        val allowedBySystem = areBubblesSupportedAndAllowed(context)
        val allowAllBubbles = areAllBubblesAllowed(context)
        val notifId = completionNotificationId("reply:$machineId:$sessionId")
        scope.launch(ioDispatcher) {
            val notification = buildBubbleChatNotification(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                title = title,
                summary = summary,
                model = model,
                notificationId = notifId,
                autoExpandBubble = allowedBySystem,
                suppressNotification = allowAllBubbles,
            )
            postNotificationSafely(notifId, notification)
        }
        return allowedBySystem
    }

    internal fun buildStatusAlertNotification(
        channelId: String,
        title: String,
        body: String,
        tapIntent: Intent,
        notificationId: Int,
        groupKey: String,
        onlyAlertOnce: Boolean = true,
    ): Notification {
        val contentIntent = HyloSystemIntents.activityPendingIntent(
            context = context,
            requestCode = notificationId,
            intent = tapIntent,
        )
        return NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setGroup(groupKey)
            .setOnlyAlertOnce(onlyAlertOnce)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                buildPublicNotification(
                    channelId = channelId,
                    publicText = "Hylo status update",
                    category = NotificationCompat.CATEGORY_STATUS,
                ),
            )
            .setContentIntent(contentIntent)
            .build()
    }

    private fun postNotificationSafely(notificationId: Int, notification: Notification) {
        if (DemoModeConstants.isDemoMachineId(primaryMachine?.machineId)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        try {
            notificationManager.notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission revoked or notification policy blocked the post; ignore safely.
        }
    }

    internal fun setPreferencesForTest(preferences: UserPreferences) {
        preferencesRef.set(preferences)
        syncApprovalAlerts(latestPendingRequests)
        syncConnectionAlerts(latestPendingConnections)
    }

    internal fun setPrimaryMachineForTest(machine: MachineEntity?) {
        primaryMachine = machine
    }

    internal fun setCronNotificationsEnabledForTest(enabled: Boolean) {
        val current = preferencesRef.get()
        preferencesRef.set(
            current.copy(
                cronNotificationsEnabled = enabled,
                routineNotificationMode = if (enabled) {
                    RoutineNotificationMode.ALL
                } else {
                    RoutineNotificationMode.OFF
                },
            ),
        )
    }

    fun canPostPromotedLiveUpdates(): Boolean = if (Build.VERSION.SDK_INT >= 36) {
        notificationManager.canPostPromotedNotifications()
    } else {
        canPostNotifications(context)
    }

    private fun CronJobItem.toWatermark(): CronJobWatermark = CronJobWatermark(
        lastRunAt = lastRunAt?.trim()?.takeIf { it.isNotEmpty() },
        lastStatus = lastStatus?.trim()?.takeIf { it.isNotEmpty() },
        lastError = lastError?.trim()?.takeIf { it.isNotEmpty() },
        lastDeliveryError = lastDeliveryError?.trim()?.takeIf { it.isNotEmpty() },
        failureStreak = failureStreak,
        state = state.trim(),
    )

    private fun EventTriggerItem.toWatermark(): TriggerWatermark = TriggerWatermark(
        lastTriggeredAt = lastTriggeredAt?.trim()?.takeIf { it.isNotEmpty() },
        lastStatus = lastStatus?.trim()?.takeIf { it.isNotEmpty() },
        lastError = lastError?.trim()?.takeIf { it.isNotEmpty() },
    )

    companion object {
        const val CHANNEL_LIVE_UPDATES: String = "hylo_live_updates"
        const val CHANNEL_CHAT_REPLIES: String = "hylo_chat_replies"
        const val CHANNEL_APPROVALS: String = "hylo_approvals"
        const val CHANNEL_CRON_BACKGROUND: String = "hylo_cron_background"
        const val CHANNEL_ROUTINES: String = CHANNEL_CRON_BACKGROUND
        const val CHANNEL_ROUTINE_APPROVALS: String = "hylo_routine_approvals"

        private const val GROUP_CHAT_REPLIES: String = "app.pixelmark.hylo.group.CHAT_REPLIES"
        private const val GROUP_CHAT_APPROVALS: String = "app.pixelmark.hylo.group.CHAT_APPROVALS"
        private const val GROUP_ROUTINES: String = "app.pixelmark.hylo.group.ROUTINES"
        private const val GROUP_ROUTINE_APPROVALS: String = "app.pixelmark.hylo.group.ROUTINE_APPROVALS"

        const val LIVE_UPDATE_NOTIFICATION_ID: Int = 5100
        internal const val LIVE_UPDATE_NOTIFICATION_MAX_ID: Int = 5199
        internal const val APPROVAL_NOTIFICATION_BASE_ID: Int = 10_000
        const val CRON_CHANGED_NOTIFICATION_ID: Int = 5300
        internal const val COMPLETION_NOTIFICATION_BASE_ID: Int = 20_000
        internal const val ROUTINE_NOTIFICATION_BASE_ID: Int = 30_000
        private const val MAX_NOTIFICATION_PREVIEW_CHARS: Int = 240
        private const val MAX_NOTIFIED_RUN_KEYS: Int = 256
        private const val MAX_TRACKED_ROUTINE_SESSIONS: Int = 256
        internal const val MAX_BUBBLE_SHORTCUT_ID_LENGTH: Int = 120
        private const val SHORTCUT_CATEGORY_CONVERSATION: String = "android.shortcut.conversation"
        private const val MAX_SHORTCUT_SHORT_LABEL_CHARS: Int = 40
        private const val MAX_SHORTCUT_LONG_LABEL_CHARS: Int = 80
        internal const val BUBBLE_DESIRED_HEIGHT_DP: Int = 600
        internal const val LIVE_UPDATE_MIN_INTERVAL_MS: Long = 500L
        internal const val CRON_ALERT_MIN_INTERVAL_MS: Long = 2_000L
        internal const val ROUTINE_HYDRATION_DEBOUNCE_MS: Long = 350L
        private const val EXTRA_REQUEST_PROMOTED_ONGOING: String = "android.requestPromotedOngoing"

        private val COLOR_SEGMENT_THINKING: Int = "#6246EA".toColorInt()
        private val COLOR_SEGMENT_TOOLS: Int = "#007A87".toColorInt()
        private val COLOR_SEGMENT_STREAMING: Int = "#1F7A5A".toColorInt()

        private val ROUTINE_SESSION_SOURCES = setOf(
            "cron",
            "cron_output",
            "trigger",
            "event_trigger",
            "routine",
            "automation",
        )

        private val NON_RUN_ACTIONS = setOf(
            "created",
            "updated",
            "edited",
            "paused",
            "resumed",
            "deleted",
            "removed",
            "cancelled",
            "canceled",
            "started",
            "running",
            "queued",
            "heartbeat",
            "schedule_updated",
            "noop",
        )

        private val IN_PROGRESS_STATUSES = setOf(
            "running",
            "started",
            "in_progress",
            "queued",
            "pending",
        )

        private val FAILURE_STATUSES = setOf(
            "error",
            "failed",
            "failure",
            "timeout",
            "timed_out",
            "crashed",
        )

        fun approvalNotificationId(requestId: String): Int =
            APPROVAL_NOTIFICATION_BASE_ID + (requestId.hashCode() and 0x0FFF)

        fun connectionNotificationId(opId: String): Int =
            approvalNotificationId("conn:$opId")

        fun completionNotificationId(key: String): Int =
            COMPLETION_NOTIFICATION_BASE_ID + (key.hashCode() and 0x0FFF)

        fun routineNotificationId(key: String): Int =
            ROUTINE_NOTIFICATION_BASE_ID + (key.hashCode() and 0x0FFF)

        internal fun bubbleShortcutId(
            machineId: String,
            profileName: String,
            sessionId: String,
        ): String {
            val cleanMachine = sanitizeShortcutSegment(machineId)
            val cleanProfile = sanitizeShortcutSegment(profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME })
            val cleanSession = sanitizeShortcutSegment(sessionId)
            val raw = "hylo_bubble:$cleanMachine:$cleanProfile:$cleanSession"
            if (raw.length <= MAX_BUBBLE_SHORTCUT_ID_LENGTH) return raw
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$machineId\u0000$profileName\u0000$sessionId".toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(16)
            val prefixBudget = (MAX_BUBBLE_SHORTCUT_ID_LENGTH - digest.length - 1).coerceAtLeast(1)
            return "${raw.take(prefixBudget)}:$digest"
        }

        private fun sanitizeShortcutSegment(raw: String): String =
            raw.trim()
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { "default" }

        fun areBubblesSupportedAndAllowed(
            context: Context,
            sdkInt: Int = Build.VERSION.SDK_INT,
            bubblesAllowedOverride: Boolean? = null,
        ): Boolean {
            if (sdkInt < Build.VERSION_CODES.R) return false
            if (bubblesAllowedOverride != null) return bubblesAllowedOverride
            val nm = context.getSystemService(NotificationManager::class.java) ?: return false
            return when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    isBubblePreferenceAllowedApi31(nm)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                    isBubblesAllowedApi30(nm)
                else -> false
            }
        }

        @RequiresApi(Build.VERSION_CODES.S)
        private fun isBubblePreferenceAllowedApi31(nm: NotificationManager): Boolean =
            nm.bubblePreference != NotificationManager.BUBBLE_PREFERENCE_NONE

        @RequiresApi(Build.VERSION_CODES.R)
        private fun isBubblesAllowedApi30(nm: NotificationManager): Boolean =
            nm.areBubblesAllowed()

        fun areAllBubblesAllowed(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
            val nm = context.getSystemService(NotificationManager::class.java) ?: return false
            return when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    nm.bubblePreference == NotificationManager.BUBBLE_PREFERENCE_ALL
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                    isBubblesAllowedApi30(nm)
                else -> false
            }
        }

        fun bubblePreferenceStatusLabel(context: Context): String {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                return "Requires Android 11 or newer"
            }
            val nm = context.getSystemService(NotificationManager::class.java)
                ?: return "Off in Android — tap to enable bubbles for Hylo"
            return when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> when (nm.bubblePreference) {
                    NotificationManager.BUBBLE_PREFERENCE_ALL -> "All conversations can bubble"
                    NotificationManager.BUBBLE_PREFERENCE_SELECTED -> "Selected conversations can bubble"
                    else -> "Off in Android — tap to enable bubbles for Hylo"
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    if (isBubblesAllowedApi30(nm)) {
                        "Allowed in Android"
                    } else {
                        "Off in Android — tap to enable bubbles for Hylo"
                    }
                }
                else -> "Requires Android 11 or newer"
            }
        }

        internal fun isRoutineSessionId(sessionId: String): Boolean {
            val lower = sessionId.trim().lowercase()
            return lower.startsWith("cron_") ||
                lower.startsWith("cron:") ||
                lower.startsWith("cron_output:") ||
                lower.startsWith("trigger_") ||
                lower.startsWith("trigger:") ||
                lower.startsWith("routine_") ||
                lower.startsWith("routine:")
        }

        internal fun isRoutineSource(source: String?): Boolean =
            source?.trim()?.lowercase() in ROUTINE_SESSION_SOURCES

        internal fun isRoutineHint(hint: String?): Boolean {
            val lower = hint?.trim()?.lowercase().orEmpty()
            if (lower.isEmpty()) return false
            return lower.contains("cron") ||
                lower.contains("routine") ||
                lower.contains("trigger") ||
                lower.contains("automation")
        }

        internal fun isFailureStatus(status: String?): Boolean =
            status?.trim()?.lowercase() in FAILURE_STATUSES

        internal fun isCronJobFailure(job: CronJobItem): Boolean =
            isFailureStatus(job.lastStatus) ||
                job.state.equals("error", ignoreCase = true) ||
                !job.lastError.isNullOrBlank() ||
                !job.lastDeliveryError.isNullOrBlank()

        internal fun formatRoutineNotificationTitle(
            profileName: String,
            routineName: String,
            isFailure: Boolean,
        ): String {
            val cleanProfile = profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
            val cleanName = routineName.trim().ifBlank { "Routine" }
            return if (isFailure) {
                "@$cleanProfile · $cleanName failed"
            } else {
                "@$cleanProfile · $cleanName"
            }
        }

        internal fun stripMarkdownForNotification(
            raw: String,
            maxChars: Int = MAX_NOTIFICATION_PREVIEW_CHARS,
        ): String {
            if (raw.isBlank()) return ""
            var cleaned = raw
                .replace(Regex("```[a-zA-Z0-9_-]*"), " ")
                .replace(Regex("(?m)^\\s*MEDIA:.*$"), " ")
                .replace(Regex("!\\[([^\\]]*)]\\([^)]+\\)"), "$1")
                .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
                .replace(Regex("`([^`]*)`"), "$1")
                .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
                .replace(Regex("(?m)^\\s{0,3}>\\s?"), "")
                .replace("**", "")
                .replace("__", "")
                .replace("~~", "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.length > maxChars) {
                cleaned = cleaned.take(maxChars - 1).trimEnd() + "…"
            }
            return cleaned
        }

        fun canPostNotifications(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }

        fun buildChannelSettingsIntent(
            context: Context,
            channelId: String,
        ): Intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        fun buildAppNotificationsSettingsIntent(context: Context): Intent =
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

        fun buildAppBubbleSettingsIntent(context: Context): Intent {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                return buildAppNotificationsSettingsIntent(context)
            }
            return Intent(Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }

        fun openAppBubbleSettings(context: Context) {
            runCatching {
                context.startActivity(buildAppBubbleSettingsIntent(context))
            }.onFailure {
                runCatching {
                    context.startActivity(buildAppNotificationsSettingsIntent(context))
                }
            }
        }

        fun buildPromotedNotificationsSettingsIntent(context: Context): Intent =
            if (Build.VERSION.SDK_INT >= 36) {
                Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

        fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
            val powerManager = context.getSystemService(PowerManager::class.java)
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)

        fun buildBatteryOptimizationSettingsIntent(
            context: Context,
            isAlreadyIgnoring: Boolean = isIgnoringBatteryOptimizations(context),
        ): Intent {
            val intent = if (!isAlreadyIgnoring) {
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:${context.packageName}".toUri(),
                )
            } else {
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            }
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return intent
        }

        fun openBatteryOptimizationSettings(context: Context): Boolean {
            val candidates = listOf(
                buildBatteryOptimizationSettingsIntent(context),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:${context.packageName}".toUri(),
                ).apply {
                    if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
            return candidates.any { candidate ->
                runCatching { context.startActivity(candidate) }.isSuccess
            }
        }
    }
}
