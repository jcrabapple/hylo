package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.PendingSubmissionDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.dao.SessionTranscriptCacheDao
import app.pixelmark.hylo.core.database.dao.SessionTranscriptCacheKey
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionStatus
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity
import app.pixelmark.hylo.core.database.prefs.ChatDraftsRepository
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.LastActiveSessionRecord
import app.pixelmark.hylo.core.database.prefs.MessageFavoritesRepository
import app.pixelmark.hylo.core.database.prefs.PersistedDraftAttachment
import app.pixelmark.hylo.core.database.prefs.QuickPhrase
import app.pixelmark.hylo.core.database.prefs.QuickPhraseKind
import app.pixelmark.hylo.core.database.prefs.QuickPhrasesRepository
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.genui.parser.GenUiDirectiveParser
import app.pixelmark.hylo.core.genui.parser.MessageSegment
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.genui.state.LivingBoardOccurrence
import app.pixelmark.hylo.core.genui.state.toGenUiGatewayTarget
import app.pixelmark.hylo.core.network.BrowserStreamClientFactory
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.network.di.GatewayEngineScope
import app.pixelmark.hylo.core.network.getGatewayConfig
import app.pixelmark.hylo.core.network.sendRpc
import app.pixelmark.hylo.core.network.uploadChatFile
import app.pixelmark.hylo.ui.agents.AgentsStudioViewModel
import app.pixelmark.hylo.core.protocol.ApprovalResult
import app.pixelmark.hylo.core.protocol.AttachedImageResult
import app.pixelmark.hylo.core.protocol.BrowserHandoffResult
import app.pixelmark.hylo.core.protocol.CanonicalAttachment
import app.pixelmark.hylo.core.protocol.CanonicalPendingAdmission
import app.pixelmark.hylo.core.protocol.CanonicalResumeParams
import app.pixelmark.hylo.core.protocol.CanonicalSessionRef
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.CanonicalSubmitParams
import app.pixelmark.hylo.core.protocol.ClarifyResult
import app.pixelmark.hylo.core.protocol.CompleteSlashParams
import app.pixelmark.hylo.core.protocol.CompleteSlashResult
import app.pixelmark.hylo.core.protocol.ConnectionAnswer
import app.pixelmark.hylo.core.protocol.FileAttachParams
import app.pixelmark.hylo.core.protocol.FileAttachResult
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayEventEnvelope
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.ImageAttachBytesParams
import app.pixelmark.hylo.core.protocol.ImageDetachParams
import app.pixelmark.hylo.core.protocol.ImageDetachResult
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.core.protocol.InboxListParams
import app.pixelmark.hylo.core.protocol.InboxListResult
import app.pixelmark.hylo.core.protocol.InboxReadParams
import app.pixelmark.hylo.core.protocol.InboxReadResult
import app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.core.protocol.ModelOptionsParams
import app.pixelmark.hylo.core.protocol.ModelOptionsResult
import app.pixelmark.hylo.core.protocol.PromptReplaceQueuedParams
import app.pixelmark.hylo.core.protocol.PromptResumeQueueParams
import app.pixelmark.hylo.core.protocol.PromptSideAgentParams
import app.pixelmark.hylo.core.protocol.PromptSideAgentResult
import app.pixelmark.hylo.core.protocol.PromptSteerQueuedParams
import app.pixelmark.hylo.core.protocol.PromptSubmitResult
import app.pixelmark.hylo.core.protocol.ReasoningEffortLadder
import app.pixelmark.hylo.core.protocol.RollbackDiffParams
import app.pixelmark.hylo.core.protocol.RollbackDiffResult
import app.pixelmark.hylo.core.protocol.RollbackListParams
import app.pixelmark.hylo.core.protocol.RollbackListResult
import app.pixelmark.hylo.core.protocol.RollbackRestoreParams
import app.pixelmark.hylo.core.protocol.RollbackRestoreResult
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.protocol.SessionContextBreakdownParams
import app.pixelmark.hylo.core.protocol.SessionContextBreakdownResult
import app.pixelmark.hylo.core.protocol.SessionExportParams
import app.pixelmark.hylo.core.protocol.SessionExportResult
import app.pixelmark.hylo.core.protocol.SessionInterruptParams
import app.pixelmark.hylo.core.protocol.SessionMutateParams
import app.pixelmark.hylo.core.protocol.SessionMutateResult
import app.pixelmark.hylo.core.protocol.SessionSteerParams
import app.pixelmark.hylo.core.protocol.SessionSteerResult
import app.pixelmark.hylo.core.protocol.SessionTitleParams
import app.pixelmark.hylo.core.protocol.SessionTitleResult
import app.pixelmark.hylo.core.protocol.SessionUndoParams
import app.pixelmark.hylo.core.protocol.SessionUndoResult
import app.pixelmark.hylo.core.protocol.SlashCompletionItem
import app.pixelmark.hylo.core.protocol.StoredTranscriptParams
import app.pixelmark.hylo.core.protocol.StoredTranscriptResult
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import app.pixelmark.hylo.core.protocol.SubagentIdParams
import app.pixelmark.hylo.core.protocol.SubagentInterruptResult
import app.pixelmark.hylo.core.protocol.SubagentSnapshot
import app.pixelmark.hylo.core.protocol.SubagentSteerParams
import app.pixelmark.hylo.core.protocol.SubagentSteerResult
import app.pixelmark.hylo.core.protocol.SubagentTailResult
import app.pixelmark.hylo.core.protocol.TranscriptMessage
import app.pixelmark.hylo.core.protocol.Usage
import app.pixelmark.hylo.core.protocol.ValueResult
import app.pixelmark.hylo.ui.common.GatewayErrorMapper
import app.pixelmark.hylo.ui.common.HubNotice
import app.pixelmark.hylo.ui.common.HubRecoveryAction
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

private data class SessionDraftKey(
    val machineId: String,
    val profileName: String,
    val sessionId: String,
)

private data class ActiveThreadWorkingState(
    val machineId: String = "",
    val profileName: String = "default",
    val activeSessionId: String? = null,
    val storedSessionId: String? = null,
    val sessionTitle: String = "",
    val modelLabel: String = "",
    val isCreatingSession: Boolean = false,
    val isLoadingTranscript: Boolean = false,
    val isShowingCachedTranscript: Boolean = false,
    val cachedTranscriptUpdatedAtEpochMs: Long? = null,
    val transcriptLoadError: String? = null,
    val isLoadingOlderTranscript: Boolean = false,
    val nextTranscriptCursor: String? = null,
    val isRunning: Boolean = false,
    val waitingStartedAtMs: Long? = null,
    val waitElapsedSeconds: Int? = null,
    val isTurnStalled: Boolean = false,
    val fallbackCandidates: List<FallbackModelCandidate> = emptyList(),
    val pendingDeferredSwitch: PendingDeferredSwitch? = null,
    val authorityEpoch: Long = 0L,
    val sessionRevision: Long = 0L,
    val executionGeneration: Long = 0L,
    val queueHeld: Boolean? = null,
    val pendingAdmissions: List<CanonicalPendingAdmission> = emptyList(),
    val optimisticTurnAdmissionIds: Set<String> = emptySet(),
    val timeline: List<TimelineItem> = emptyList(),
    val draftText: String = "",
    val draftAttachments: List<DraftImageAttachment> = emptyList(),
    val isHydratingDraft: Boolean = false,
    val usageSummary: ContextUsageSummary = ContextUsageSummary(),
    val dismissedRequestIds: Set<String> = emptySet(),
    val browserHandoffAutoOpen: BrowserHandoffAutoOpen? = null,
    val statusCaption: String? = null,
    val notice: HubNotice? = null,
    val modelProviders: List<ModelOptionProvider> = emptyList(),
    val activeProviderSlug: String = "",
    val reasoningEffort: String = "",
    val reasoningEffortWire: String = "",
    val isLoadingModels: Boolean = false,
    val isSwitchingModel: Boolean = false,
    val isSwitchingReasoning: Boolean = false,
    val pendingExpensiveModelConfirmation: PendingModelSwitchConfirmation? = null,
    val slashSuggestions: List<SlashCompletionItem> = emptyList(),
    val slashReplaceFrom: Int? = null,
    val contextBreakdown: SessionContextBreakdownResult? = null,
    val isLoadingContextBreakdown: Boolean = false,
    val isCompactingContext: Boolean = false,
    val rollbackState: RollbackListResult? = null,
    val isLoadingCheckpoints: Boolean = false,
    val isRestoringCheckpoint: Boolean = false,
    val exportedMarkdownEvent: SessionExportResult? = null,
    val routineDeliveries: List<InboxItem> = emptyList(),
    val unreadRoutineCount: Int = 0,
    val sessionCwd: String? = null,
    val sessionWorkspace: String? = null,
    val sessionProjectName: String? = null,
    val activeSubagents: List<SubagentSnapshot> = emptyList(),
    val armedInstruction: QuickPhrase? = null,
    val pendingScrollToMessageId: String? = null,
    val pendingScrollToRowId: Long? = null,
    val isFindBarOpen: Boolean = false,
    val findQuery: String = "",
    val findCommittedQuery: String = "",
    val findMatches: List<ChatFindMatch> = emptyList(),
    val findActiveMatchIndex: Int = -1,
    val findFocusPulseNonce: Int = 0,
    val isAutoSearchingOlderForFind: Boolean = false,
)

internal fun appendSnippetToDraft(
    existingDraft: String,
    snippetContent: String,
): String {
    if (snippetContent.isEmpty()) return existingDraft
    if (existingDraft.isEmpty()) return snippetContent
    return if (existingDraft.endsWith('\n') || existingDraft.endsWith(' ')) {
        "$existingDraft$snippetContent"
    } else {
        "$existingDraft\n$snippetContent"
    }
}

internal fun composePromptWithInstruction(
    instruction: QuickPhrase?,
    userText: String,
): String {
    val cleanInstruction = instruction?.content?.trim().orEmpty()
    if (cleanInstruction.isEmpty() || userText.isBlank()) return userText
    return "[Instruction: $cleanInstruction]\n\n$userText"
}

internal fun mergeAppendedDraftText(
    existing: String,
    incoming: String,
): String {
    val cleanIncoming = incoming.trim()
    if (cleanIncoming.isEmpty()) return existing
    if (existing.isBlank()) return cleanIncoming
    return "$existing\n$cleanIncoming"
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatThreadViewModel internal constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val sessionSummaryDao: SessionSummaryDao,
    private val pendingSubmissionDao: PendingSubmissionDao,
    private val gatewaySessionEngine: GatewaySessionEngine,
    val genUiBoardRepository: GenUiBoardRepository,
    val genUiLivingBoardRegistry: GenUiLivingBoardRegistry,
    private val photoAttachmentEncoder: PhotoAttachmentEncoder,
    private val submissionIdProvider: () -> String = { UUID.randomUUID().toString() },
    private val autoTitleInitialGraceMs: Long = DEFAULT_AUTO_TITLE_INITIAL_GRACE_MS,
    private val autoTitlePendingTimeoutMs: Long = DEFAULT_AUTO_TITLE_PENDING_TIMEOUT_MS,
    private val cameraCaptureEncoder: CameraCaptureEncoder? = photoAttachmentEncoder as? CameraCaptureEncoder,
    private val restClient: HermesGatewayRestClient? = null,
    private val fileAttachmentReader: FileAttachmentReader? = null,
    private val cachedFileAttachmentReader: CachedFileAttachmentReader? = fileAttachmentReader as? CachedFileAttachmentReader,
    private val cameraCaptureCleanup: (String?) -> Unit = {},
    private val sharedMediaCleanup: (String?) -> Unit = {},
    val browserStreamClientFactory: BrowserStreamClientFactory? = null,
    private val chatDraftsRepository: ChatDraftsRepository? = null,
    private val preferencesRepository: HyloPreferencesRepository? = null,
    private val draftDebounceMs: Long = DEFAULT_DRAFT_DEBOUNCE_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val waitStallThresholdSeconds: Int = DEFAULT_WAIT_STALL_THRESHOLD_SECONDS,
    private val waitTickIntervalMs: Long = DEFAULT_WAIT_TICK_INTERVAL_MS,
    private val draftPersistScope: CoroutineScope? = null,
    private val quickPhrasesRepository: QuickPhrasesRepository? = null,
    private val messageFavoritesRepository: MessageFavoritesRepository? = null,
    private val sessionSyncCoordinator: ChatSessionSyncCoordinator = ChatSessionSyncCoordinator(),
    private val sessionTranscriptCacheDao: SessionTranscriptCacheDao? = null,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val deltaBatchIntervalMs: Long = DEFAULT_DELTA_BATCH_INTERVAL_MS,
) : ViewModel() {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        sessionSummaryDao: SessionSummaryDao,
        pendingSubmissionDao: PendingSubmissionDao,
        sessionTranscriptCacheDao: SessionTranscriptCacheDao,
        gatewaySessionEngine: GatewaySessionEngine,
        genUiBoardRepository: GenUiBoardRepository,
        genUiLivingBoardRegistry: GenUiLivingBoardRegistry,
        restClient: HermesGatewayRestClient,
        browserStreamClientFactory: BrowserStreamClientFactory,
        chatDraftsRepository: ChatDraftsRepository,
        preferencesRepository: HyloPreferencesRepository,
        @GatewayEngineScope draftPersistScope: CoroutineScope,
        quickPhrasesRepository: QuickPhrasesRepository,
        messageFavoritesRepository: MessageFavoritesRepository,
        sessionSyncCoordinator: ChatSessionSyncCoordinator,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        sessionSummaryDao = sessionSummaryDao,
        pendingSubmissionDao = pendingSubmissionDao,
        gatewaySessionEngine = gatewaySessionEngine,
        genUiBoardRepository = genUiBoardRepository,
        genUiLivingBoardRegistry = genUiLivingBoardRegistry,
        photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        restClient = restClient,
        fileAttachmentReader = AndroidFileAttachmentReader(context),
        cameraCaptureCleanup = { CameraCaptureStorage.deleteIfInsideCameraCaptureDir(context.applicationContext, it) },
        sharedMediaCleanup = { CameraCaptureStorage.deleteIfInsideSharedMediaDir(context.applicationContext, it) },
        browserStreamClientFactory = browserStreamClientFactory,
        chatDraftsRepository = chatDraftsRepository,
        preferencesRepository = preferencesRepository,
        draftPersistScope = draftPersistScope,
        quickPhrasesRepository = quickPhrasesRepository,
        messageFavoritesRepository = messageFavoritesRepository,
        sessionSyncCoordinator = sessionSyncCoordinator,
        sessionTranscriptCacheDao = sessionTranscriptCacheDao,
    )

    private val fallbackCleanupScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + ioDispatcher)
    }

    private fun dispatchCameraCaptureCleanup(path: String?) {
        if (path.isNullOrBlank()) return
        val targetScope = draftPersistScope ?: fallbackCleanupScope
        targetScope.launch(ioDispatcher) {
            cameraCaptureCleanup(path)
        }
    }

    private fun dispatchSharedMediaCleanup(path: String?) {
        if (path.isNullOrBlank()) return
        val targetScope = draftPersistScope ?: fallbackCleanupScope
        targetScope.launch(ioDispatcher) {
            sharedMediaCleanup(path)
        }
    }

    private val syncOriginId: String = UUID.randomUUID().toString()
    private val workingState = MutableStateFlow(ActiveThreadWorkingState())
    private val draftsBySession = ConcurrentHashMap<SessionDraftKey, String>()
    private val attachmentsBySession = ConcurrentHashMap<SessionDraftKey, List<DraftImageAttachment>>()
    private val appliedSubmissionIds: MutableSet<String> =
        Collections.synchronizedSet(LinkedHashSet())
    private val syntheticIdCounter = AtomicLong(0L)
    private var attachJob: Job? = null
    private var olderTranscriptJob: Job? = null
    private var regenerateJob: Job? = null
    private var autoTitleJob: Job? = null
    private var slashCompleteJob: Job? = null
    private var draftPersistJob: Job? = null
    private var waitTimerJob: Job? = null
    private var findDebounceJob: Job? = null
    private var findAutoSearchJob: Job? = null
    private val attachmentUploadJobs = ConcurrentHashMap<String, Job>()
    private val transcriptCacheWriteJobs = ConcurrentHashMap<SessionTranscriptCacheKey, Job>()
    private val timelineRowRangesByKey = ConcurrentHashMap<String, LongRange>()
    private val messageIdCache = TimelineMessageIdCache()
    private val boardOccurrenceCache = TimelineBoardOccurrenceCache()

    private enum class DeltaKind { PROSE, REASONING }

    private data class DeltaBufferKey(
        val kind: DeltaKind,
        val turnId: String?,
        val segment: Int?,
    )

    private class PendingDeltaBatch(
        val sessionId: String,
    ) {
        val buffers: LinkedHashMap<DeltaBufferKey, StringBuilder> = LinkedHashMap()
        var authorityEpoch: Long? = null
        var executionGeneration: Long? = null
        var hasContent: Boolean = false
        var lastDeltaWasReasoning: Boolean = false
        var activeTurnId: String? = null
    }

    private val deltaBatchLock = Any()
    private var pendingDeltaBatch: PendingDeltaBatch? = null
    private var deltaFlushJob: Job? = null
    private val deltaFlushCount = AtomicLong(0L)
    private val timelineCopyCount = AtomicLong(0L)

    private var lastSubmissionIdsTimelineRef: List<TimelineItem>? = null
    private var lastTimelineSubmissionIds: Set<String> = emptySet()
    private val submissionIdsComputeCount = AtomicLong(0L)
    private var lastSessionFavoritesRef: List<StarredMessageRecord>? = null
    private var lastStarredMessageIds: Set<String> = emptySet()
    private val starredIdsComputeCount = AtomicLong(0L)

    internal var transcriptWorkObserverForTesting: ((operation: String, threadName: String) -> Unit)? = null

    internal fun boardOccurrenceResolveCountForTesting(): Int =
        boardOccurrenceCache.resolveCallCountForTesting()

    internal fun boardOccurrenceParseCountForTesting(): Int =
        boardOccurrenceCache.turnExtractionCountForTesting()

    internal fun deltaFlushCountForTesting(): Long = deltaFlushCount.get()

    internal fun timelineCopyCountForTesting(): Long = timelineCopyCount.get()

    internal fun submissionIdsComputeCountForTesting(): Long = submissionIdsComputeCount.get()

    internal fun starredIdsComputeCountForTesting(): Long = starredIdsComputeCount.get()

    internal fun messageIdTailFastPathCountForTesting(): Int =
        messageIdCache.tailFastPathCountForTesting()

    internal fun boardOccurrenceTailFastPathCountForTesting(): Int =
        boardOccurrenceCache.tailFastPathCountForTesting()
    private val attachmentEncodeSemaphore = Semaphore(1)
    private val outboxRetryCounts = ConcurrentHashMap<String, Int>()

    /**
     * Child scope for session-bound RPCs (branch/compress/restore/model/attach/etc.). Cancelled and
     * replaced on every session/host/profile switch so stale responses can never write into or
     * navigate the newly active session (APP-02).
     */
    private var sessionScopeJob: Job = SupervisorJob(viewModelScope.coroutineContext[Job])
    private var sessionScope: CoroutineScope = CoroutineScope(viewModelScope.coroutineContext + sessionScopeJob)

    private fun resetSessionScope() {
        flushPendingDeltas()
        messageIdCache.clear()
        boardOccurrenceCache.clear()
        lastSubmissionIdsTimelineRef = null
        lastTimelineSubmissionIds = emptySet()
        lastSessionFavoritesRef = null
        lastStarredMessageIds = emptySet()
        sessionScopeJob.cancel()
        attachmentUploadJobs.values.forEach { it.cancel() }
        attachmentUploadJobs.clear()
        attachJob?.cancel()
        olderTranscriptJob?.cancel()
        regenerateJob?.cancel()
        autoTitleJob?.cancel()
        slashCompleteJob?.cancel()
        waitTimerJob?.cancel()
        waitTimerJob = null
        findDebounceJob?.cancel()
        findDebounceJob = null
        findAutoSearchJob?.cancel()
        findAutoSearchJob = null
        val abandonedPreviews = mutableSetOf<String>()
        workingState.update { state ->
            val remaining = state.draftAttachments.filterNot { att ->
                if (att.isUploading) {
                    att.previewUriString?.let { abandonedPreviews += it }
                    true
                } else {
                    false
                }
            }
            if (remaining.size == state.draftAttachments.size) {
                state
            } else {
                state.copy(draftAttachments = remaining)
            }
        }
        attachmentsBySession.replaceAll { _, list ->
            list.filterNot { att ->
                if (att.isUploading) {
                    att.previewUriString?.let { abandonedPreviews += it }
                    true
                } else {
                    false
                }
            }
        }
        attachmentsBySession.entries.filter { it.value.isEmpty() }.map { it.key }.forEach {
            attachmentsBySession.remove(it)
        }
        abandonedPreviews.forEach(::dispatchCameraCaptureCleanup)
        sessionScopeJob = SupervisorJob(viewModelScope.coroutineContext[Job])
        sessionScope = CoroutineScope(viewModelScope.coroutineContext + sessionScopeJob)
    }
    private val restoredFailedSubmissionIds: MutableSet<String> =
        Collections.synchronizedSet(LinkedHashSet())
    private val autoTitleAttemptedSessionIds: MutableSet<String> =
        Collections.synchronizedSet(LinkedHashSet())
    private val manuallyRenamedSessionIds: MutableSet<String> =
        Collections.synchronizedSet(LinkedHashSet())
    private val manualRenameTitlesBySession = ConcurrentHashMap<String, String>()

    private val primaryMachineFlow = machineDao.observePrimaryMachine()

    private val profilesFlow = primaryMachineFlow
        .map { it?.machineId }
        .distinctUntilChanged()
        .flatMapLatest { machineId ->
            if (machineId.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                agentProfileDao.observeProfilesForMachine(machineId)
            }
        }

    private data class OutboxObserveCoords(
        val machineId: String,
        val profileName: String,
        val activeSessionId: String,
        val storedSessionId: String,
    )

    private val outboxForActiveSessionFlow = workingState
        .map { state ->
            val sid = state.activeSessionId
            if (state.machineId.isBlank() || sid.isNullOrBlank()) {
                null
            } else {
                OutboxObserveCoords(
                    machineId = state.machineId,
                    profileName = state.profileName,
                    activeSessionId = sid,
                    storedSessionId = state.storedSessionId?.takeIf { it.isNotBlank() } ?: sid,
                )
            }
        }
        .distinctUntilChanged()
        .flatMapLatest { coords ->
            if (coords == null) {
                flowOf(emptyList())
            } else {
                pendingSubmissionDao.observeForSessionIds(
                    machineId = coords.machineId,
                    profileName = coords.profileName,
                    primarySessionId = coords.activeSessionId,
                    secondarySessionId = coords.storedSessionId,
                )
            }
        }

    private val sessionFavoritesFlow: Flow<List<StarredMessageRecord>> = workingState
        .map { state ->
            val sid = state.activeSessionId
            if (state.machineId.isBlank() || sid.isNullOrBlank()) {
                null
            } else {
                OutboxObserveCoords(
                    machineId = state.machineId,
                    profileName = state.profileName,
                    activeSessionId = sid,
                    storedSessionId = state.storedSessionId?.takeIf { it.isNotBlank() } ?: sid,
                )
            }
        }
        .distinctUntilChanged()
        .flatMapLatest { coords ->
            val repo = messageFavoritesRepository
            if (coords == null || repo == null) {
                flowOf(emptyList())
            } else {
                repo.observeForSession(
                    machineId = coords.machineId,
                    profileName = coords.profileName,
                    sessionId = coords.storedSessionId,
                    alternateSessionId = coords.activeSessionId,
                )
            }
        }

    private val quickPhrasesFlow: Flow<List<QuickPhrase>> =
        quickPhrasesRepository?.phrases ?: flowOf(emptyList())

    val uiState: StateFlow<ChatThreadUiState> = combine(
        combine(primaryMachineFlow, profilesFlow, quickPhrasesFlow) { machine, profiles, phrases ->
            Triple(machine, profiles, phrases)
        },
        workingState,
        combine(outboxForActiveSessionFlow, sessionFavoritesFlow) { outbox, favs -> outbox to favs },
        gatewaySessionEngine.connectionState,
        combine(
            gatewaySessionEngine.pendingServerRequests,
            gatewaySessionEngine.pendingConnectionOperations,
        ) { serverRequests, connectionOps -> serverRequests to connectionOps },
    ) { (primaryMachine, profiles, quickPhrases), work, (outboxRows, sessionFavorites), connectionStatus, (serverRequests, connectionOps) ->
        val resolvedMachineId = work.machineId.ifBlank { primaryMachine?.machineId.orEmpty() }
        val resolvedProfileName = work.profileName.ifBlank {
            primaryMachine?.activeProfileName?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                ?: MachineEntity.DEFAULT_PROFILE_NAME
        }
        val matchingProfile = profiles.firstOrNull { it.profileName == resolvedProfileName }
            ?: profiles.firstOrNull()
        val agentDisplayName = matchingProfile?.displayName?.takeIf { it.isNotBlank() }
            ?: resolvedProfileName.replaceFirstChar { it.uppercase() }
        val agentShapeId = AgentShapeId.fromIdOrDefault(
            matchingProfile?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(resolvedProfileName),
        )
        val effectiveModel = work.modelLabel.ifBlank {
            matchingProfile?.modelName.orEmpty()
        }

        val genUiTarget = primaryMachine
            ?.takeIf { it.machineId == resolvedMachineId }
            ?.toGenUiGatewayTarget(profileOverride = resolvedProfileName)

        val activeSid = work.activeSessionId
        val storedSid = work.storedSessionId
        val canonicalId = matchingProfile?.canonicalSessionId?.takeIf { it.isNotBlank() }
        val isCanonicalTeammateThread = canonicalId != null &&
            (canonicalId == activeSid || canonicalId == storedSid)
        val matchingRequests = if (activeSid.isNullOrBlank()) {
            emptyList()
        } else {
            serverRequests.filter { req ->
                req.id !in work.dismissedRequestIds &&
                    req.machineId == resolvedMachineId &&
                    (req.sessionId.isBlank() || req.sessionId == activeSid || req.sessionId == storedSid)
            }
        }

        val inlineRequests = matchingRequests.filter { req ->
            req.payload is ServerRequestPayload.Approval ||
                req.payload is ServerRequestPayload.Clarify ||
                req.payload is ServerRequestPayload.BrowserHandoff ||
                req.payload is ServerRequestPayload.Unsupported
        }
        val firstSecretRequest = matchingRequests.firstOrNull { req ->
            req.payload is ServerRequestPayload.Sudo ||
                req.payload is ServerRequestPayload.Secret ||
                req.payload is ServerRequestPayload.VaultCode ||
                req.payload is ServerRequestPayload.VaultUnlock ||
                req.payload is ServerRequestPayload.VaultSaveLogin
        }
        val matchingConnections = if (activeSid.isNullOrBlank()) {
            emptyList()
        } else {
            connectionOps.filter { op ->
                op.machineId == resolvedMachineId && (
                    op.sessionId.isBlank() ||
                        op.sessionId == activeSid ||
                        op.sessionId == storedSid ||
                        (op.storedSessionId.isNotBlank() &&
                            (op.storedSessionId == activeSid || op.storedSessionId == storedSid))
                    )
            }
        }

        val timelineSubmissionIds = resolveTimelineSubmissionIds(work.timeline)
        val messageIdsByItemKey = messageIdCache.resolve(work.timeline)
        val starredMessageIds = resolveStarredMessageIds(sessionFavorites)

        ChatThreadUiState(
            machineId = resolvedMachineId,
            activeMachine = primaryMachine?.takeIf { it.machineId == resolvedMachineId } ?: primaryMachine,
            profileName = resolvedProfileName,
            activeSessionId = activeSid,
            storedSessionId = storedSid,
            sessionTitle = work.sessionTitle.ifBlank { "New chat" },
            modelLabel = effectiveModel,
            agentDisplayName = agentDisplayName,
            agentShapeId = agentShapeId,
            genUiTarget = genUiTarget,
            connectionStatus = connectionStatus,
            isCreatingSession = work.isCreatingSession,
            isLoadingTranscript = work.isLoadingTranscript,
            isShowingCachedTranscript = work.isShowingCachedTranscript,
            cachedTranscriptUpdatedAtEpochMs = work.cachedTranscriptUpdatedAtEpochMs,
            transcriptLoadError = work.transcriptLoadError,
            isLoadingOlderTranscript = work.isLoadingOlderTranscript,
            nextTranscriptCursor = work.nextTranscriptCursor,
            isRunning = work.isRunning,
            waitElapsedSeconds = work.waitElapsedSeconds,
            isTurnStalled = work.isTurnStalled,
            fallbackCandidates = work.fallbackCandidates,
            pendingDeferredSwitch = work.pendingDeferredSwitch,
            authorityEpoch = work.authorityEpoch,
            executionGeneration = work.executionGeneration,
            queueHeld = work.queueHeld,
            pendingAdmissions = work.pendingAdmissions,
            timeline = work.timeline,
            messageIdsByItemKey = messageIdsByItemKey,
            pendingOutbox = outboxRows.filter {
                it.status == PendingSubmissionStatus.PENDING &&
                    it.submissionId !in timelineSubmissionIds
            },
            draftText = work.draftText,
            draftAttachments = work.draftAttachments,
            usageSummary = work.usageSummary.copy(
                model = work.usageSummary.model.ifBlank { effectiveModel },
            ),
            inlineServerRequests = inlineRequests,
            inlineConnectionOperations = matchingConnections,
            browserHandoffAutoOpen = work.browserHandoffAutoOpen,
            activeSecretRequest = firstSecretRequest,
            statusCaption = work.statusCaption,
            notice = work.notice,
            modelProviders = work.modelProviders,
            activeProviderSlug = work.activeProviderSlug,
            reasoningEffort = work.reasoningEffort,
            reasoningEffortWire = work.reasoningEffortWire,
            isLoadingModels = work.isLoadingModels,
            isSwitchingModel = work.isSwitchingModel,
            isSwitchingReasoning = work.isSwitchingReasoning,
            pendingExpensiveModelConfirmation = work.pendingExpensiveModelConfirmation,
            slashSuggestions = work.slashSuggestions,
            slashReplaceFrom = work.slashReplaceFrom,
            contextBreakdown = work.contextBreakdown,
            isLoadingContextBreakdown = work.isLoadingContextBreakdown,
            isCompactingContext = work.isCompactingContext,
            rollbackState = work.rollbackState,
            isLoadingCheckpoints = work.isLoadingCheckpoints,
            isRestoringCheckpoint = work.isRestoringCheckpoint,
            exportedMarkdownEvent = work.exportedMarkdownEvent,
            isCanonicalTeammateThread = isCanonicalTeammateThread,
            routineDeliveries = if (isCanonicalTeammateThread) work.routineDeliveries else emptyList(),
            unreadRoutineCount = if (isCanonicalTeammateThread) work.unreadRoutineCount else 0,
            sessionCwd = work.sessionCwd,
            sessionWorkspace = work.sessionWorkspace,
            sessionProjectName = work.sessionProjectName,
            availableProfiles = profiles,
            activeSubagents = work.activeSubagents,
            quickPhrases = quickPhrases,
            armedInstruction = work.armedInstruction,
            starredMessageIds = starredMessageIds,
            sessionStarredMessages = sessionFavorites,
            pendingScrollToMessageId = work.pendingScrollToMessageId,
            pendingScrollToRowId = work.pendingScrollToRowId,
            isFindBarOpen = work.isFindBarOpen,
            findQuery = work.findQuery,
            findCommittedQuery = work.findCommittedQuery,
            findMatches = work.findMatches,
            findActiveMatchIndex = work.findActiveMatchIndex,
            findFocusPulseNonce = work.findFocusPulseNonce,
            isAutoSearchingOlderForFind = work.isAutoSearchingOlderForFind,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatThreadUiState(),
    )

    init {
        // Living Board ownership follows transcript order, never LazyColumn composition order
        // (`W2-D7`): an older page prepended after a later tag composed must still take ownership.
        viewModelScope.launch {
            workingState
                .map { state -> state.activeSessionId to state.timeline }
                .distinctUntilChanged { old, new -> old.first == new.first && old.second === new.second }
                .map { (sessionId, timeline) -> sessionId to boardOccurrenceCache.resolve(timeline) }
                .distinctUntilChanged()
                .collect { (sessionId, occurrences) ->
                    if (!sessionId.isNullOrBlank()) {
                        genUiLivingBoardRegistry.syncOrderedOccurrences(sessionId, occurrences)
                    }
                }
        }

        // Apply live streaming events for the currently open session.
        viewModelScope.launch {
            gatewaySessionEngine.events.collect { envelope ->
                enqueueOrHandleIncomingEventEnvelope(envelope)
            }
        }

        // Sync user-sent prompts, steers, side-agent commands, and transcript mutations from sibling
        // ViewModel instances (e.g., HyloBubbleChatActivity <-> MainActivity) and notification replies.
        viewModelScope.launch {
            sessionSyncCoordinator.events.collect { syncEvent ->
                handleSessionSyncEvent(syncEvent)
            }
        }

        // Load routine deliveries whenever viewing a teammate's canonical DM thread.
        viewModelScope.launch {
            combine(
                uiState.map {
                    Triple(
                        it.machineId,
                        it.profileName,
                        it.isCanonicalTeammateThread,
                    )
                }.distinctUntilChanged(),
                gatewaySessionEngine.connectionState.map { it is ConnectionStatus.Connected }.distinctUntilChanged(),
            ) { target, connected ->
                target to connected
            }.collect { (target, connected) ->
                val (machineId, profileName, isCanonical) = target
                if (connected && isCanonical && machineId.isNotBlank() && profileName.isNotBlank()) {
                    refreshRoutineDeliveries(machineId = machineId, profileName = profileName)
                } else if (!isCanonical) {
                    workingState.update {
                        if (it.routineDeliveries.isEmpty() && it.unreadRoutineCount == 0) {
                            it
                        } else {
                            it.copy(routineDeliveries = emptyList(), unreadRoutineCount = 0)
                        }
                    }
                }
            }
        }

        // Keep live chat header title synced with Room `session_summaries` updates (renames, roster sync, server events).
        viewModelScope.launch {
            workingState
                .map { state ->
                    val sid = state.storedSessionId?.takeIf { it.isNotBlank() } ?: state.activeSessionId
                    if (state.machineId.isBlank() || sid.isNullOrBlank()) {
                        null
                    } else {
                        Triple(state.machineId, state.profileName, sid)
                    }
                }
                .distinctUntilChanged()
                .flatMapLatest { coords ->
                    if (coords == null) {
                        flowOf(null)
                    } else {
                        sessionSummaryDao.observeSession(
                            machineId = coords.first,
                            profileName = coords.second,
                            sessionId = coords.third,
                        )
                    }
                }
                .collect { summary ->
                    if (summary == null) return@collect
                    val rawTitle = summary.title
                    val sanitized = SessionTitleGenerator.sanitizeTitle(rawTitle)
                    val canUpdateTitle = !SessionTitleGenerator.isUntitledSessionTitle(sanitized, summary.sessionId) &&
                        manualRenameTitlesBySession[summary.sessionId]?.let { it == sanitized } != false
                    workingState.update { state ->
                        val matchesSession = state.machineId == summary.machineId &&
                            state.profileName == summary.profileName &&
                            (state.storedSessionId == summary.sessionId || state.activeSessionId == summary.sessionId)
                        if (!matchesSession) return@update state
                        val nextTitle = if (canUpdateTitle) sanitized else state.sessionTitle
                        val nextCwd = state.sessionCwd?.takeIf { it.isNotBlank() }
                            ?: summary.cwd?.takeIf { it.isNotBlank() }
                        val nextWorkspace = state.sessionWorkspace?.takeIf { it.isNotBlank() }
                            ?: summary.workspace?.takeIf { it.isNotBlank() }
                        if (
                            state.sessionTitle == nextTitle &&
                            state.sessionCwd == nextCwd &&
                            state.sessionWorkspace == nextWorkspace
                        ) {
                            state
                        } else {
                            state.copy(
                                sessionTitle = nextTitle,
                                sessionCwd = nextCwd,
                                sessionWorkspace = nextWorkspace,
                            )
                        }
                    }
                }
        }

        // Reload full transcript if client.hello or session.events.since flags snapshot_required / replay_epoch change.
        viewModelScope.launch {
            gatewaySessionEngine.snapshotReloadRequired.collect { reloadSignal ->
                val cur = workingState.value
                if (
                    reloadSignal.machineId == cur.machineId &&
                    (reloadSignal.sessionId == cur.activeSessionId || reloadSignal.sessionId == cur.storedSessionId)
                ) {
                    val sid = cur.activeSessionId ?: return@collect
                    reloadSessionSnapshotAndTranscript(
                        machineId = cur.machineId,
                        profileName = cur.profileName,
                        sessionId = sid,
                    )
                }
            }
        }

        // Automatically flush crash-durable Room outbox (`PendingSubmissionEntity`) with exact `submissionId` on connect!
        viewModelScope.launch {
            gatewaySessionEngine.connectionState.collect { status ->
                if (status is ConnectionStatus.Connected) {
                    val cur = workingState.value
                    val activeSid = cur.activeSessionId
                    if (cur.machineId == status.machineId && !activeSid.isNullOrBlank()) {
                        // Re-bind socket subscription seamlessly on reconnect and re-hydrate missed turns
                        // if client.hello replay was skipped or the local timeline is empty.
                        launch {
                            try {
                                val resumed = gatewaySessionEngine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
                                    machineId = status.machineId,
                                    method = GatewayMethods.SESSION_RESUME,
                                    params = CanonicalResumeParams(
                                        sessionId = activeSid,
                                        profile = cur.profileName,
                                        omitMessages = true,
                                    ),
                                )
                                applySnapshotMetadata(resumed)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Throwable) {
                                // Fallback transcript reload below handles re-hydration.
                            }
                            val latest = workingState.value
                            if (
                                !status.usedClientHello ||
                                latest.timeline.isEmpty() ||
                                latest.isShowingCachedTranscript ||
                                latest.transcriptLoadError != null
                            ) {
                                reloadSessionSnapshotAndTranscript(
                                    machineId = status.machineId,
                                    profileName = cur.profileName,
                                    sessionId = activeSid,
                                )
                            }
                        }
                    }
                    flushPendingOutboxForMachine(status.machineId)
                }
            }
        }

        // Clear active thread ONLY when primary machine switches or active agent profile explicitly
        // transitions away (never close on initial flow replay when inspecting another profile's session).
        viewModelScope.launch {
            var previousTarget: Pair<String, String>? = null
            primaryMachineFlow
                .map { m ->
                    m?.let {
                        it.machineId to it.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                    }
                }
                .distinctUntilChanged()
                .collect { target ->
                    val prev = previousTarget
                    previousTarget = target
                    val cur = workingState.value
                    if (
                        prev != null &&
                        target != null &&
                        cur.machineId.isNotBlank() &&
                        !cur.activeSessionId.isNullOrBlank() &&
                        (target.first != cur.machineId || (prev.second != target.second && target.second != cur.profileName))
                    ) {
                        closeActiveSession()
                    }
                }
        }
    }

    fun openPendingNewSession(
        machineId: String,
        profileName: String,
    ) {
        if (machineId.isBlank()) return
        resetSessionScope()
        persistCurrentDraft()
        appliedSubmissionIds.clear()
        timelineRowRangesByKey.clear()
        workingState.value = ActiveThreadWorkingState(
            machineId = machineId,
            profileName = profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME },
            sessionTitle = "New chat",
            isCreatingSession = true,
        )
    }

    fun cancelPendingNewSession() {
        val cur = workingState.value
        if (!cur.isCreatingSession || !cur.activeSessionId.isNullOrBlank()) return
        resetSessionScope()
        workingState.value = ActiveThreadWorkingState(
            machineId = cur.machineId,
            profileName = cur.profileName,
        )
    }

    fun attachPendingCreatedSession(
        machineId: String,
        profileName: String,
        snapshot: CanonicalSnapshot,
    ) {
        val cur = workingState.value
        if (
            !cur.isCreatingSession ||
            !cur.activeSessionId.isNullOrBlank() ||
            cur.machineId != machineId ||
            cur.profileName != profileName
        ) {
            return
        }
        val preservedDraft = cur.draftText
        val preservedAttachments = cur.draftAttachments
        openCreatedSession(
            machineId = machineId,
            profileName = profileName,
            snapshot = snapshot,
            draftTextOverride = preservedDraft,
            draftAttachmentsOverride = preservedAttachments,
        )
        if (preservedDraft.isNotEmpty() || preservedAttachments.isNotEmpty()) {
            persistDraftNow(
                machineId = machineId,
                profileName = profileName,
                sessionId = canonicalDraftSessionId(snapshot.sessionId, snapshot.storedSessionId) ?: snapshot.sessionId,
                text = preservedDraft,
                attachments = preservedAttachments,
            )
        }
    }

    fun openCreatedSession(
        machineId: String,
        profileName: String,
        snapshot: CanonicalSnapshot,
        draftTextOverride: String? = null,
        draftAttachmentsOverride: List<DraftImageAttachment>? = null,
    ) {
        resetSessionScope()
        persistCurrentDraft()
        appliedSubmissionIds.clear()

        val sid = snapshot.sessionId
        val key = SessionDraftKey(machineId, profileName, sid)
        val restoredDraft = draftTextOverride ?: draftsBySession[key].orEmpty()
        val restoredAttachments = draftAttachmentsOverride ?: attachmentsBySession[key].orEmpty()
        val shouldHydrateDraft = chatDraftsRepository != null &&
            draftTextOverride == null &&
            draftAttachmentsOverride == null &&
            restoredDraft.isEmpty() &&
            restoredAttachments.isEmpty()
        val initialMessages = snapshot.displayMessages ?: snapshot.messages
        val mappedInitial = mapTranscriptMessagesToTimelineWithRanges(initialMessages)
        timelineRowRangesByKey.clear()
        timelineRowRangesByKey.putAll(mappedInitial.rowIdRangesByKey)

        workingState.value = ActiveThreadWorkingState(
            machineId = machineId,
            profileName = profileName,
            activeSessionId = sid,
            storedSessionId = snapshot.storedSessionId.ifBlank { sid },
            sessionTitle = SessionTitleGenerator.sanitizeTitle(snapshot.info.title.orEmpty()).ifBlank { "New chat" },
            modelLabel = snapshot.info.model.orEmpty(),
            isCreatingSession = false,
            isLoadingTranscript = false,
            isLoadingOlderTranscript = false,
            nextTranscriptCursor = null,
            isRunning = snapshot.running,
            authorityEpoch = snapshot.authorityEpoch,
            sessionRevision = snapshot.revision,
            executionGeneration = snapshot.executionGeneration,
            queueHeld = snapshot.queueHeld,
            pendingAdmissions = filterDisplayableQueuedAdmissions(
                rawPending = snapshot.pending,
                isSessionRunning = snapshot.running,
                queueHeld = snapshot.queueHeld,
            ),
            timeline = mappedInitial.items,
            draftText = restoredDraft,
            draftAttachments = restoredAttachments,
            isHydratingDraft = shouldHydrateDraft,
            usageSummary = snapshot.info.usage?.toContextUsageSummary(
                contextLengthOverride = snapshot.info.contextLength,
                modelOverride = snapshot.info.model,
            ) ?: ContextUsageSummary(
                contextMaxTokens = snapshot.info.contextLength,
                model = snapshot.info.model.orEmpty(),
            ),
            activeProviderSlug = snapshot.info.provider.orEmpty(),
            reasoningEffort = ReasoningEffortLadder.normalizeForDisplay(snapshot.info.reasoningEffort),
            reasoningEffortWire = ReasoningEffortLadder.normalizeForDisplay(snapshot.info.reasoningEffortWire),
            sessionCwd = snapshot.info.cwd?.takeIf { it.isNotBlank() },
            sessionProjectName = snapshot.info.project
                ?.let { it.name.ifBlank { it.slug } }
                ?.takeIf { it.isNotBlank() },
        )
        recordLastActiveSession(
            machineId = machineId,
            profileName = profileName,
            sessionId = snapshot.storedSessionId.ifBlank { sid },
            title = workingState.value.sessionTitle,
            model = workingState.value.modelLabel,
        )
        snapshot.info.project?.let { projectRef ->
            persistSessionProjectToRoom(
                machineId = machineId,
                profileName = profileName,
                activeSessionId = sid,
                storedSessionId = snapshot.storedSessionId.takeIf { it.isNotBlank() },
                projectId = projectRef.id.ifBlank { projectRef.slug }.ifBlank { projectRef.name },
                projectName = projectRef.name.ifBlank { projectRef.slug }.ifBlank { projectRef.id },
            )
        }
        if (shouldHydrateDraft) {
            hydratePersistedDraftAsync(
                machineId = machineId,
                profileName = profileName,
                sessionId = canonicalDraftSessionId(sid, snapshot.storedSessionId) ?: sid,
                alternateSessionId = sid.takeIf { snapshot.storedSessionId.isNotBlank() && snapshot.storedSessionId != it },
            )
        }
        sessionScope.launch {
            restoreFailedSubmissionsForSession(machineId, profileName, sid)
        }
        refreshFallbackCandidatesAsync(machineId, profileName, sid)
    }

    fun openExistingSession(
        machineId: String,
        profileName: String,
        sessionId: String,
        fallbackTitle: String = "",
        fallbackModel: String = "",
        isAutoResume: Boolean = false,
        initialFindQuery: String? = null,
        appendedDraftText: String? = null,
    ) {
        if (machineId.isBlank() || sessionId.isBlank()) return
        val normalizedHandedOffQuery = initialFindQuery?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedAppendedText = appendedDraftText?.trim()?.takeIf { it.isNotEmpty() }
        val cur = workingState.value
        if (
            cur.machineId == machineId &&
            cur.profileName == profileName &&
            cur.activeSessionId == sessionId &&
            !cur.isLoadingTranscript &&
            cur.transcriptLoadError == null
        ) {
            if (normalizedHandedOffQuery != null) {
                startHandedOffFind(normalizedHandedOffQuery)
            }
            if (normalizedAppendedText != null) {
                val key = SessionDraftKey(machineId, profileName, sessionId)
                workingState.update { state ->
                    if (state.machineId != machineId ||
                        state.profileName != profileName ||
                        state.activeSessionId != sessionId
                    ) {
                        return@update state
                    }
                    val merged = mergeAppendedDraftText(state.draftText, normalizedAppendedText)
                    draftsBySession[key] = merged
                    state.copy(draftText = merged)
                }
                persistCurrentDraft()
            }
            return
        }

        resetSessionScope()
        persistCurrentDraft()
        appliedSubmissionIds.clear()

        val key = SessionDraftKey(machineId, profileName, sessionId)
        val restoredDraft = draftsBySession[key].orEmpty()
        val restoredAttachments = attachmentsBySession[key].orEmpty()
        val initialDraft = if (normalizedAppendedText != null) {
            mergeAppendedDraftText(restoredDraft, normalizedAppendedText).also { merged ->
                draftsBySession[key] = merged
            }
        } else {
            restoredDraft
        }
        val shouldHydrateDraft = chatDraftsRepository != null &&
            restoredDraft.isEmpty() &&
            restoredAttachments.isEmpty()

        workingState.value = ActiveThreadWorkingState(
            machineId = machineId,
            profileName = profileName,
            activeSessionId = sessionId,
            storedSessionId = sessionId,
            sessionTitle = SessionTitleGenerator.sanitizeTitle(fallbackTitle).ifBlank { "New chat" },
            modelLabel = fallbackModel,
            isLoadingTranscript = true,
            draftText = initialDraft,
            draftAttachments = restoredAttachments,
            isHydratingDraft = shouldHydrateDraft,
            isFindBarOpen = normalizedHandedOffQuery != null,
            findQuery = normalizedHandedOffQuery.orEmpty(),
            findCommittedQuery = normalizedHandedOffQuery.orEmpty(),
        )

        if (shouldHydrateDraft) {
            hydratePersistedDraftAsync(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                alternateSessionId = null,
                pendingAppendedText = normalizedAppendedText,
            )
        } else if (normalizedAppendedText != null) {
            persistCurrentDraft()
        }
        if (!isAutoResume) {
            recordLastActiveSession(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                title = workingState.value.sessionTitle,
                model = fallbackModel,
            )
        }

        attachJob = sessionScope.launch {
            if (isAutoResume) {
                val cached = runCatching {
                    sessionSummaryDao.getSession(
                        machineId = machineId,
                        profileName = profileName,
                        sessionId = sessionId,
                    )
                }.getOrNull()
                if (cached?.isArchived == true) {
                    closeAutoResumedSessionSilently(machineId, profileName, sessionId)
                    return@launch
                }
            }
            hydrateCachedTranscriptIfAvailable(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
            )
            reloadSessionSnapshotAndTranscript(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                isAutoResume = isAutoResume,
            )
            if (workingState.value.activeSessionId.isNullOrBlank()) {
                return@launch
            }
            if (normalizedHandedOffQuery != null) {
                evaluateHandedOffFindQuery(normalizedHandedOffQuery)
            }
            restoreFailedSubmissionsForSession(machineId, profileName, sessionId)
            flushPendingOutboxForMachine(machineId)
        }
        refreshFallbackCandidatesAsync(machineId, profileName, sessionId)
    }

    fun retryLoadTranscript() {
        val cur = workingState.value
        val machineId = cur.machineId
        val sessionId = cur.activeSessionId
        if (machineId.isBlank() || sessionId.isNullOrBlank()) return
        workingState.update { state ->
            if (state.machineId == machineId && state.activeSessionId == sessionId) {
                state.copy(
                    isLoadingTranscript = state.timeline.isEmpty(),
                    transcriptLoadError = null,
                )
            } else {
                state
            }
        }
        attachJob?.cancel()
        attachJob = sessionScope.launch {
            reloadSessionSnapshotAndTranscript(
                machineId = machineId,
                profileName = cur.profileName,
                sessionId = sessionId,
            )
        }
    }

    fun closeActiveSession() {
        resetSessionScope()
        persistCurrentDraft()
        appliedSubmissionIds.clear()
        viewModelScope.launch {
            preferencesRepository?.clearLastActiveSession()
        }
        workingState.update {
            ActiveThreadWorkingState(
                machineId = it.machineId,
                profileName = it.profileName,
            )
        }
    }

    fun markRoutineDeliveryRead(sessionId: String) {
        val state = workingState.value
        val machineId = state.machineId
        val profileName = state.profileName
        if (machineId.isBlank() || sessionId.isBlank()) return
        workingState.update { cur ->
            val updated = cur.routineDeliveries.map { item ->
                if (item.sessionId == sessionId) item.copy(unread = false) else item
            }
            cur.copy(
                routineDeliveries = updated,
                unreadRoutineCount = updated.count { it.unread },
            )
        }
        viewModelScope.launch {
            runCatching {
                gatewaySessionEngine.sendRpc<InboxReadParams, InboxReadResult>(
                    machineId = machineId,
                    method = GatewayMethods.INBOX_READ,
                    params = InboxReadParams(
                        profile = profileName,
                        sessionId = sessionId,
                        read = true,
                    ),
                )
            }
        }
    }

    fun markAllRoutineDeliveriesRead() {
        val unreadIds = workingState.value.routineDeliveries
            .filter { it.unread && it.sessionId.isNotBlank() }
            .map { it.sessionId }
        if (unreadIds.isEmpty()) return
        val state = workingState.value
        val machineId = state.machineId
        val profileName = state.profileName
        workingState.update { cur ->
            cur.copy(
                routineDeliveries = cur.routineDeliveries.map { it.copy(unread = false) },
                unreadRoutineCount = 0,
            )
        }
        viewModelScope.launch {
            for (sid in unreadIds) {
                runCatching {
                    gatewaySessionEngine.sendRpc<InboxReadParams, InboxReadResult>(
                        machineId = machineId,
                        method = GatewayMethods.INBOX_READ,
                        params = InboxReadParams(
                            profile = profileName,
                            sessionId = sid,
                            read = true,
                        ),
                    )
                }
            }
        }
    }

    private suspend fun refreshRoutineDeliveries(
        machineId: String,
        profileName: String,
    ) {
        try {
            val result = gatewaySessionEngine.sendRpc<InboxListParams, InboxListResult>(
                machineId = machineId,
                method = GatewayMethods.INBOX_LIST,
                params = InboxListParams(profile = profileName, limit = 15),
            )
            val current = workingState.value
            if (current.machineId == machineId && current.profileName == profileName) {
                workingState.update {
                    it.copy(
                        routineDeliveries = result.items,
                        unreadRoutineCount = result.unreadCount,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Legacy hosts without inbox.list keep the strip cleanly hidden.
        }
    }

    fun onDraftChanged(nextDraft: String) {
        val currentState = workingState.value
        if (nextDraft == currentState.draftText) return
        var shouldClearFailed = false
        var clearedMachineId = ""
        var clearedProfileName = ""
        var clearedSessionId = ""
        workingState.update { cur ->
            val sid = cur.activeSessionId
            if (!sid.isNullOrBlank() && cur.machineId.isNotBlank()) {
                val key = SessionDraftKey(cur.machineId, cur.profileName, sid)
                val storedKey = cur.storedSessionId
                    ?.takeIf { it.isNotBlank() && it != sid }
                    ?.let { SessionDraftKey(cur.machineId, cur.profileName, it) }
                if (nextDraft.isNotEmpty()) {
                    draftsBySession[key] = nextDraft
                    if (storedKey != null) draftsBySession[storedKey] = nextDraft
                } else {
                    draftsBySession.remove(key)
                    if (storedKey != null) draftsBySession.remove(storedKey)
                    if (cur.draftText.isNotEmpty() && cur.draftAttachments.isEmpty()) {
                        shouldClearFailed = true
                        clearedMachineId = cur.machineId
                        clearedProfileName = cur.profileName
                        clearedSessionId = sid
                    }
                }
            }
            cur.copy(
                draftText = nextDraft,
                isHydratingDraft = false,
            )
        }
        val afterState = workingState.value
        val persistSid = canonicalDraftSessionId(afterState.activeSessionId, afterState.storedSessionId)
        if (!persistSid.isNullOrBlank() && afterState.machineId.isNotBlank()) {
            schedulePersistedDraftSave(
                machineId = afterState.machineId,
                profileName = afterState.profileName,
                sessionId = persistSid,
                text = nextDraft,
                attachments = afterState.draftAttachments,
            )
        }
        if (shouldClearFailed) {
            viewModelScope.launch {
                pendingSubmissionDao.deleteByStatusForSession(
                    machineId = clearedMachineId,
                    profileName = clearedProfileName,
                    sessionId = clearedSessionId,
                    status = PendingSubmissionStatus.FAILED_NON_ADMITTED,
                )
            }
        }
        slashCompleteJob?.cancel()
        val trimmedStart = nextDraft.trimStart()
        val activeSid = currentState.activeSessionId
        if (
            trimmedStart.startsWith("/") &&
            !nextDraft.contains('\n') &&
            trimmedStart.length <= 120 &&
            currentState.machineId.isNotBlank() &&
            !activeSid.isNullOrBlank()
        ) {
            val machineId = currentState.machineId
            val profileName = currentState.profileName
            slashCompleteJob = sessionScope.launch {
                delay(140L)
                try {
                    val result = gatewaySessionEngine.sendRpc<CompleteSlashParams, CompleteSlashResult>(
                        machineId = machineId,
                        method = GatewayMethods.COMPLETE_SLASH,
                        params = CompleteSlashParams(
                            text = trimmedStart,
                            sessionId = activeSid,
                            profile = profileName,
                        ),
                    )
                    workingState.update { cur ->
                        if (cur.machineId == machineId && cur.activeSessionId == activeSid && cur.draftText == nextDraft) {
                            cur.copy(
                                slashSuggestions = result.items.take(8),
                                slashReplaceFrom = result.replaceFrom,
                            )
                        } else {
                            cur
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    workingState.update { cur ->
                        if (cur.machineId == machineId && cur.activeSessionId == activeSid && cur.draftText == nextDraft) {
                            cur.copy(slashSuggestions = emptyList(), slashReplaceFrom = null)
                        } else {
                            cur
                        }
                    }
                }
            }
        } else {
            workingState.update {
                if (it.slashSuggestions.isEmpty() && it.slashReplaceFrom == null) it
                else it.copy(slashSuggestions = emptyList(), slashReplaceFrom = null)
            }
        }
    }

    fun applySlashSuggestion(item: SlashCompletionItem) {
        val cur = workingState.value
        val replacement = item.text.ifBlank { item.display }.trim()
        if (replacement.isEmpty()) return
        val replaceFrom = cur.slashReplaceFrom?.coerceIn(0, cur.draftText.length) ?: 0
        val prefix = cur.draftText.take(replaceFrom)
        val updatedDraft = "$prefix$replacement "
        onDraftChanged(updatedDraft)
        dismissSlashSuggestions()
    }

    fun applyQuickPhrase(phrase: QuickPhrase) {
        when (phrase.kind) {
            QuickPhraseKind.SNIPPET -> {
                val updated = appendSnippetToDraft(workingState.value.draftText, phrase.content)
                onDraftChanged(updated)
            }
            QuickPhraseKind.INSTRUCTION -> {
                workingState.update { it.copy(armedInstruction = phrase) }
            }
        }
    }

    fun clearArmedInstruction() {
        workingState.update { it.copy(armedInstruction = null) }
    }

    fun saveQuickPhrase(phrase: QuickPhrase) {
        val repo = quickPhrasesRepository ?: return
        viewModelScope.launch {
            repo.savePhrase(phrase)
        }
    }

    fun deleteQuickPhrase(id: String) {
        val repo = quickPhrasesRepository ?: return
        if (workingState.value.armedInstruction?.id == id) {
            clearArmedInstruction()
        }
        viewModelScope.launch {
            repo.deletePhrase(id)
        }
    }

    fun togglePinQuickPhrase(id: String) {
        val repo = quickPhrasesRepository ?: return
        viewModelScope.launch {
            repo.togglePinned(id)
        }
    }

    fun moveQuickPhrase(id: String, moveUp: Boolean) {
        val repo = quickPhrasesRepository ?: return
        viewModelScope.launch {
            repo.movePhrase(id, moveUp)
        }
    }

    fun toggleStarMessage(itemKey: String) {
        val repo = messageFavoritesRepository ?: return
        flushPendingDeltas()
        val cur = workingState.value
        val machineId = cur.machineId
        val sid = canonicalDraftSessionId(cur.activeSessionId, cur.storedSessionId) ?: return
        if (machineId.isBlank()) return
        val item = cur.timeline.firstOrNull { it.itemKey == itemKey } ?: return
        val messageId = messageIdCache.resolve(cur.timeline)[itemKey] ?: return
        val markdown = extractTimelineItemMarkdown(item).takeIf { it.isNotBlank() } ?: return
        val role = when (item) {
            is TimelineItem.UserMessage -> "user"
            is TimelineItem.AssistantTurn -> "assistant"
            is TimelineItem.CompactionDivider -> return
        }
        val rowId = (item as? TimelineItem.UserMessage)?.rowId ?: timelineRowRangesByKey[itemKey]?.first
        val record = StarredMessageRecord(
            machineId = machineId,
            profileName = cur.profileName,
            sessionId = sid,
            sessionTitle = cur.sessionTitle,
            messageId = messageId,
            role = role,
            excerpt = markdown,
            fullMarkdown = markdown,
            rowId = rowId,
        )
        viewModelScope.launch {
            repo.toggleFavorite(record)
        }
    }

    fun unstarMessage(record: StarredMessageRecord) {
        val repo = messageFavoritesRepository ?: return
        viewModelScope.launch {
            repo.removeFavorite(
                machineId = record.machineId,
                profileName = record.profileName,
                sessionId = record.sessionId,
                messageId = record.messageId,
            )
        }
    }

    fun requestScrollToStarredMessage(
        messageId: String,
        rowId: Long? = null,
    ) {
        if (messageId.isBlank() && rowId == null) return
        workingState.update {
            it.copy(
                pendingScrollToMessageId = messageId.takeIf { id -> id.isNotBlank() },
                pendingScrollToRowId = rowId,
            )
        }
    }

    fun consumePendingScrollTarget() {
        workingState.update {
            if (it.pendingScrollToMessageId == null && it.pendingScrollToRowId == null) {
                it
            } else {
                it.copy(
                    pendingScrollToMessageId = null,
                    pendingScrollToRowId = null,
                )
            }
        }
    }

    fun openFindBar() {
        workingState.update { state ->
            if (state.isFindBarOpen) state else state.copy(isFindBarOpen = true)
        }
    }

    fun closeFindBar() {
        findDebounceJob?.cancel()
        findDebounceJob = null
        findAutoSearchJob?.cancel()
        findAutoSearchJob = null
        workingState.update { state ->
            if (
                !state.isFindBarOpen &&
                state.findQuery.isEmpty() &&
                state.findCommittedQuery.isEmpty() &&
                state.findMatches.isEmpty() &&
                !state.isAutoSearchingOlderForFind
            ) {
                state
            } else {
                state.copy(
                    isFindBarOpen = false,
                    findQuery = "",
                    findCommittedQuery = "",
                    findMatches = emptyList(),
                    findActiveMatchIndex = -1,
                    isAutoSearchingOlderForFind = false,
                )
            }
        }
    }

    fun updateFindQuery(query: String) {
        flushPendingDeltas()
        findDebounceJob?.cancel()
        findDebounceJob = null
        findAutoSearchJob?.cancel()
        findAutoSearchJob = null

        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            workingState.update { state ->
                state.copy(
                    isFindBarOpen = true,
                    findQuery = query,
                    findCommittedQuery = "",
                    findMatches = emptyList(),
                    findActiveMatchIndex = -1,
                    isAutoSearchingOlderForFind = false,
                )
            }
            return
        }

        workingState.update { state ->
            state.copy(
                isFindBarOpen = true,
                findQuery = query,
                isAutoSearchingOlderForFind = false,
            )
        }

        findDebounceJob = sessionScope.launch {
            delay(FIND_DEBOUNCE_MS)
            applyFindQueryMatches(
                committedQuery = trimmed,
                selectNewest = true,
                triggerScrollAndPulse = true,
            )
        }
    }

    fun stepToPreviousFindMatch() {
        navigateFindMatch(step = -1)
    }

    fun stepToNextFindMatch() {
        navigateFindMatch(step = 1)
    }

    private fun navigateFindMatch(step: Int) {
        workingState.update { state ->
            val matches = state.findMatches
            if (!state.isFindBarOpen || matches.isEmpty()) return@update state
            val currentIdx = if (state.findActiveMatchIndex in matches.indices) {
                state.findActiveMatchIndex
            } else {
                matches.lastIndex
            }
            val nextIdx = ((currentIdx + step) % matches.size + matches.size) % matches.size
            val target = matches[nextIdx]
            state.copy(
                findActiveMatchIndex = nextIdx,
                findFocusPulseNonce = state.findFocusPulseNonce + 1,
                pendingScrollToMessageId = target.messageId,
                pendingScrollToRowId = target.rowId,
            )
        }
    }

    private fun startHandedOffFind(query: String) {
        findDebounceJob?.cancel()
        findDebounceJob = null
        findAutoSearchJob?.cancel()
        workingState.update { state ->
            state.copy(
                isFindBarOpen = true,
                findQuery = query,
                findCommittedQuery = query,
            )
        }
        findAutoSearchJob = sessionScope.launch {
            evaluateHandedOffFindQuery(query)
        }
    }

    private suspend fun evaluateHandedOffFindQuery(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val initialMatches = applyFindQueryMatches(
            committedQuery = trimmed,
            selectNewest = true,
            triggerScrollAndPulse = true,
        )
        if (initialMatches.isNotEmpty()) return

        var pagesFetched = 0
        workingState.update { state ->
            if (!state.isFindBarOpen || state.findCommittedQuery != trimmed) return@update state
            state.copy(isAutoSearchingOlderForFind = true)
        }
        try {
            while (pagesFetched < MAX_FIND_AUTO_LOAD_OLDER_PAGES) {
                val snapshot = workingState.value
                if (!snapshot.isFindBarOpen || snapshot.findCommittedQuery != trimmed) return
                if (snapshot.nextTranscriptCursor.isNullOrBlank()) break
                val loaded = loadOlderTranscriptPageInternal(showErrorNotice = false)
                if (!loaded) break
                pagesFetched += 1
                val current = workingState.value
                if (!current.isFindBarOpen || current.findCommittedQuery != trimmed) return
                if (current.findMatches.isNotEmpty()) {
                    // Focus newest match in the newly loaded page and scroll to it.
                    val targetIdx = current.findActiveMatchIndex.takeIf { it in current.findMatches.indices }
                        ?: current.findMatches.lastIndex
                    val target = current.findMatches[targetIdx]
                    workingState.update { state ->
                        if (!state.isFindBarOpen || state.findCommittedQuery != trimmed) return@update state
                        state.copy(
                            findActiveMatchIndex = targetIdx,
                            findFocusPulseNonce = state.findFocusPulseNonce + 1,
                            pendingScrollToMessageId = target.messageId,
                            pendingScrollToRowId = target.rowId,
                            isAutoSearchingOlderForFind = false,
                        )
                    }
                    return
                }
            }
        } finally {
            workingState.update { state ->
                if (!state.isAutoSearchingOlderForFind) state else state.copy(isAutoSearchingOlderForFind = false)
            }
        }
    }

    private fun applyFindQueryMatches(
        committedQuery: String,
        selectNewest: Boolean,
        triggerScrollAndPulse: Boolean,
    ): List<ChatFindMatch> {
        var resolvedMatches: List<ChatFindMatch> = emptyList()
        workingState.update { state ->
            if (!state.isFindBarOpen) return@update state
            val messageIds = messageIdCache.resolve(state.timeline)
            val matches = computeTimelineFindMatches(
                timeline = state.timeline,
                query = committedQuery,
                messageIdsByItemKey = messageIds,
            )
            resolvedMatches = matches
            val nextIdx = if (matches.isEmpty()) {
                -1
            } else if (selectNewest) {
                matches.lastIndex
            } else {
                resolveAnchoredFindMatchIndex(
                    previousMatches = state.findMatches,
                    previousActiveIndex = state.findActiveMatchIndex,
                    newMatches = matches,
                    selectNewestWhenUnanchored = true,
                )
            }
            val target = matches.getOrNull(nextIdx)
            state.copy(
                findCommittedQuery = committedQuery,
                findMatches = matches,
                findActiveMatchIndex = nextIdx,
                findFocusPulseNonce = if (triggerScrollAndPulse && target != null) {
                    state.findFocusPulseNonce + 1
                } else {
                    state.findFocusPulseNonce
                },
                pendingScrollToMessageId = if (triggerScrollAndPulse && target != null) {
                    target.messageId
                } else {
                    state.pendingScrollToMessageId
                },
                pendingScrollToRowId = if (triggerScrollAndPulse && target != null) {
                    target.rowId
                } else {
                    state.pendingScrollToRowId
                },
            )
        }
        return resolvedMatches
    }

    fun dismissSlashSuggestions() {
        slashCompleteJob?.cancel()
        workingState.update {
            it.copy(slashSuggestions = emptyList(), slashReplaceFrom = null)
        }
    }

    fun dismissStatusNotice() {
        workingState.update { it.copy(notice = null) }
    }

    /**
     * Loads older paginated history via `session.transcript`, honoring `reset = true` by replacing
     * local transcript rows (`W2-D3`).
     */
    fun loadOlderTranscript() {
        val cur = workingState.value
        val machineId = cur.machineId
        val sid = cur.storedSessionId ?: cur.activeSessionId ?: return
        val cursor = cur.nextTranscriptCursor?.takeIf { it.isNotBlank() } ?: return
        if (machineId.isBlank() || cur.isLoadingOlderTranscript) return

        olderTranscriptJob?.cancel()
        olderTranscriptJob = sessionScope.launch {
            loadOlderTranscriptPageInternal(showErrorNotice = true)
        }
    }

    private suspend fun loadOlderTranscriptPageInternal(
        showErrorNotice: Boolean,
    ): Boolean {
        val cur = workingState.value
        val machineId = cur.machineId
        val activeSid = cur.activeSessionId
        val sid = cur.storedSessionId ?: activeSid ?: return false
        val profileName = cur.profileName
        val cursor = cur.nextTranscriptCursor?.takeIf { it.isNotBlank() } ?: return false
        if (machineId.isBlank() || cur.isLoadingOlderTranscript) return false

        workingState.update { state ->
            if (!state.matchesSession(machineId, activeSid, sid)) return@update state
            state.copy(isLoadingOlderTranscript = true)
        }
        return try {
            val result = gatewaySessionEngine.sendRpc<StoredTranscriptParams, StoredTranscriptResult>(
                machineId = machineId,
                method = GatewayMethods.SESSION_TRANSCRIPT,
                params = StoredTranscriptParams(
                    sessionId = sid,
                    profile = profileName,
                    cursor = cursor,
                    limit = DEFAULT_TRANSCRIPT_LIMIT,
                    order = "latest",
                ),
            )
            val mappedPage = withContext(defaultDispatcher) {
                transcriptWorkObserverForTesting?.invoke(
                    "pagination.normalizeChronologicalOrder",
                    Thread.currentThread().name,
                )
                val normalizedRows = normalizeChronologicalOrder(result.rows)
                transcriptWorkObserverForTesting?.invoke(
                    "pagination.mapStoredRowsToTimelineWithRanges",
                    Thread.currentThread().name,
                )
                mapStoredRowsToTimelineWithRanges(normalizedRows, keyPrefix = "hist_${cursor.hashCode()}")
            }

            workingState.update { state ->
                if (!state.matchesSession(machineId, activeSid, sid)) return@update state
                val updatedTimeline = if (result.reset) {
                    val activeStreamingTail = if (state.isRunning) {
                        state.timeline.lastOrNull()
                            ?.takeIf { it is TimelineItem.AssistantTurn && it.isTurnStreaming }
                    } else {
                        null
                    }
                    if (activeStreamingTail != null) {
                        mappedPage.items + activeStreamingTail
                    } else {
                        mappedPage.items
                    }
                } else {
                    val existingRanges = state.timeline.mapNotNull { item ->
                        when (item) {
                            is TimelineItem.UserMessage -> item.rowId?.let { it..it }
                            else -> timelineRowRangesByKey[item.itemKey]
                        }
                    }.toMutableList()
                    val dedupedOlder = mappedPage.items.filter { item ->
                        val range = mappedPage.rowIdRangesByKey[item.itemKey]
                            ?: (item as? TimelineItem.UserMessage)?.rowId?.let { it..it }
                        if (range == null) return@filter true
                        val overlaps = existingRanges.any { existing ->
                            range.first <= existing.last && existing.first <= range.last
                        }
                        if (!overlaps) existingRanges += range
                        !overlaps
                    }
                    dedupedOlder + state.timeline
                }

                val keptKeys = updatedTimeline.mapTo(HashSet()) { it.itemKey }
                timelineRowRangesByKey.keys.retainAll(keptKeys)
                mappedPage.rowIdRangesByKey.forEach { (key, range) ->
                    if (key in keptKeys) timelineRowRangesByKey[key] = range
                }

                val effectiveSid = state.activeSessionId.orEmpty()
                if (result.reset && effectiveSid.isNotBlank()) {
                    genUiLivingBoardRegistry.retainOccurrences(
                        sessionId = effectiveSid,
                        activeOccurrenceKeys = boardOccurrenceCache.resolveKeys(updatedTimeline),
                    )
                }

                val activeFindQuery = state.findCommittedQuery.trim()
                if (state.isFindBarOpen && activeFindQuery.isNotEmpty()) {
                    val hadNoMatches = state.findMatches.isEmpty()
                    val messageIds = messageIdCache.resolve(updatedTimeline)
                    val updatedMatches = computeTimelineFindMatches(
                        timeline = updatedTimeline,
                        query = activeFindQuery,
                        messageIdsByItemKey = messageIds,
                    )
                    val anchoredIdx = resolveAnchoredFindMatchIndex(
                        previousMatches = state.findMatches,
                        previousActiveIndex = state.findActiveMatchIndex,
                        newMatches = updatedMatches,
                        selectNewestWhenUnanchored = true,
                    )
                    val newlyFoundTarget = if (hadNoMatches && updatedMatches.isNotEmpty()) {
                        updatedMatches.getOrNull(anchoredIdx)
                    } else {
                        null
                    }
                    state.copy(
                        isLoadingOlderTranscript = false,
                        timeline = updatedTimeline,
                        nextTranscriptCursor = result.nextCursor?.takeIf { it.isNotBlank() },
                        findMatches = updatedMatches,
                        findActiveMatchIndex = anchoredIdx,
                        findFocusPulseNonce = if (newlyFoundTarget != null) {
                            state.findFocusPulseNonce + 1
                        } else {
                            state.findFocusPulseNonce
                        },
                        pendingScrollToMessageId = newlyFoundTarget?.messageId ?: state.pendingScrollToMessageId,
                        pendingScrollToRowId = newlyFoundTarget?.rowId ?: state.pendingScrollToRowId,
                    )
                } else {
                    state.copy(
                        isLoadingOlderTranscript = false,
                        timeline = updatedTimeline,
                        nextTranscriptCursor = result.nextCursor?.takeIf { it.isNotBlank() },
                    )
                }
            }
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            workingState.update { state ->
                if (!state.matchesSession(machineId, activeSid, sid)) return@update state
                state.copy(
                    isLoadingOlderTranscript = false,
                    notice = if (showErrorNotice) {
                        GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to load older history. Please try again.",
                            retryAction = { loadOlderTranscript() },
                        )
                    } else {
                        state.notice
                    },
                )
            }
            false
        }
    }

    /**
     * Non-destructively fetches the stored transcript to hydrate the full untruncated output of a
     * truncated tool call on demand. Never re-runs the tool.
     */
    fun loadFullToolOutput(tool: ToolCallItem) {
        val cur = workingState.value
        val machineId = cur.machineId
        val activeSid = cur.activeSessionId
        val sid = cur.storedSessionId ?: activeSid ?: return
        val profileName = cur.profileName
        if (machineId.isBlank()) return
        if (tool.isLoadingFullOutput) return
        val currentTool = cur.timeline.findToolItem(targetToolId = tool.id, targetRowId = tool.rowId)
        if (currentTool?.isLoadingFullOutput == true) return

        workingState.update { state ->
            if (!state.matchesSession(machineId, activeSid, sid)) return@update state
            state.copy(
                timeline = state.timeline.updateToolItem(
                    targetToolId = tool.id,
                    targetRowId = tool.rowId,
                ) { existing ->
                    existing.copy(
                        isLoadingFullOutput = true,
                        fullOutputError = null,
                    )
                },
            )
        }

        sessionScope.launch {
            val result = runCatchingNonCancellation {
                gatewaySessionEngine.sendRpc<StoredTranscriptParams, StoredTranscriptResult>(
                    machineId = machineId,
                    method = GatewayMethods.SESSION_TRANSCRIPT,
                    params = StoredTranscriptParams(
                        sessionId = sid,
                        profile = profileName,
                        limit = FULL_TOOL_OUTPUT_TRANSCRIPT_LIMIT,
                        order = "latest",
                    ),
                )
            }

            result.fold(
                onSuccess = { transcript ->
                    val matchedRow = transcript.rows.firstOrNull { row ->
                        val isToolRow = row.role.equals("tool", ignoreCase = true) ||
                            row.rowKind.equals("tool", ignoreCase = true)
                        if (!isToolRow) return@firstOrNull false
                        val matchesCallId = tool.id.isNotBlank() &&
                            !row.toolCallId.isNullOrBlank() &&
                            row.toolCallId == tool.id
                        val matchesRowId = tool.rowId != null &&
                            row.rowId != null &&
                            row.rowId == tool.rowId
                        matchesCallId || matchesRowId
                    }
                    val fetchedText = matchedRow
                        ?.let { extractMessageText(it.text, it.content) }
                        ?.takeIf { it.isNotBlank() }

                    workingState.update { state ->
                        if (!state.matchesSession(machineId, activeSid, sid)) return@update state
                        state.copy(
                            timeline = state.timeline.updateToolItem(
                                targetToolId = tool.id,
                                targetRowId = tool.rowId,
                            ) { existing ->
                                val baseline = existing.outputPreview.orEmpty()
                                val hasFullerOutput = fetchedText != null && (
                                    fetchedText.length > baseline.length ||
                                        (matchedRow.truncated != true && fetchedText != baseline)
                                    )
                                if (hasFullerOutput) {
                                    existing.copy(
                                        fullOutput = fetchedText,
                                        outputTruncated = false,
                                        isLoadingFullOutput = false,
                                        fullOutputError = null,
                                    )
                                } else {
                                    existing.copy(
                                        isLoadingFullOutput = false,
                                        fullOutputError = SERVER_PREVIEW_ONLY_MESSAGE,
                                    )
                                }
                            },
                        )
                    }
                },
                onFailure = { err ->
                    val mapped = GatewayErrorMapper.map(
                        throwable = err,
                        fallbackMessage = "Couldn't load full tool output. Please try again.",
                    )
                    workingState.update { state ->
                        if (!state.matchesSession(machineId, activeSid, sid)) return@update state
                        state.copy(
                            timeline = state.timeline.updateToolItem(
                                targetToolId = tool.id,
                                targetRowId = tool.rowId,
                            ) { existing ->
                                existing.copy(
                                    isLoadingFullOutput = false,
                                    fullOutputError = mapped.message,
                                )
                            },
                        )
                    }
                },
            )
        }
    }

    /**
     * Enqueues a prompt in the crash-durable Room outbox (`PendingSubmissionEntity`, `W2-D5`)
     * with a client-generated `submission_id` and dispatches `prompt.submit`.
     *
     * Used by both the Floating Composer Dock AND `GenUiBoardHost(onSendPrompt = ...)` (`W2-D7`).
     */
    fun sendPrompt(
        textOverride: String? = null,
        queued: Boolean = false,
        attachmentsOverride: List<CanonicalAttachment>? = null,
    ) {
        val cur = workingState.value
        val machineId = cur.machineId
        val sessionId = cur.activeSessionId ?: return
        if (machineId.isBlank()) return

        val fromComposer = textOverride == null && attachmentsOverride == null
        val rawPromptText = (textOverride ?: cur.draftText).trim()
        val attachments = attachmentsOverride ?: if (fromComposer) {
            cur.draftAttachments.mapNotNull { it.remoteAttachment }
        } else {
            emptyList()
        }
        val fileRefs = if (fromComposer) {
            cur.draftAttachments.mapNotNull { it.fileRefText?.takeIf { ref -> ref.isNotBlank() } }
        } else {
            emptyList()
        }
        val rawCombinedText = buildString {
            if (fileRefs.isNotEmpty()) {
                append(fileRefs.joinToString("\n"))
                if (rawPromptText.isNotEmpty()) {
                    append("\n\n")
                }
            }
            append(rawPromptText)
        }
        val previewPathsToCleanup = if (fromComposer) {
            cur.draftAttachments.mapNotNull { it.previewUriString }
        } else {
            emptyList()
        }
        if (rawCombinedText.isEmpty() && attachments.isEmpty()) return

        // Intercept `/btw <question>` and `/bg` / `/background <task>` side-agent commands
        // while attachments are empty.
        if (attachments.isEmpty() && fileRefs.isEmpty()) {
            val sideAgentCmd = parseSideAgentCommand(rawCombinedText)
            if (sideAgentCmd != null) {
                dispatchSideAgentCommand(
                    machineId = machineId,
                    profileName = cur.profileName,
                    sessionId = sessionId,
                    method = sideAgentCmd.first,
                    body = sideAgentCmd.second,
                    rawPrompt = rawCombinedText,
                    clearComposer = fromComposer,
                )
                return
            }
        }

        val effectiveUserText = if (fromComposer && rawPromptText.isNotEmpty()) {
            composePromptWithInstruction(cur.armedInstruction, rawPromptText)
        } else {
            rawPromptText
        }
        val promptText = buildString {
            if (fileRefs.isNotEmpty()) {
                append(fileRefs.joinToString("\n"))
                if (effectiveUserText.isNotEmpty()) {
                    append("\n\n")
                }
            }
            append(effectiveUserText)
        }

        val submissionId = submissionIdProvider()
        val attachmentsJson = HyloJson.encodeToString(
            ListSerializer(CanonicalAttachment.serializer()),
            attachments,
        )
        val now = System.currentTimeMillis()
        val entity = PendingSubmissionEntity(
            submissionId = submissionId,
            machineId = machineId,
            profileName = cur.profileName,
            sessionId = sessionId,
            text = promptText,
            attachmentPathsJson = attachmentsJson,
            queued = queued,
            status = PendingSubmissionStatus.PENDING,
            createdAtEpochMs = now,
        )

        if (fromComposer) {
            val draftKey = SessionDraftKey(machineId, cur.profileName, sessionId)
            draftsBySession.remove(draftKey)
            attachmentsBySession.remove(draftKey)
            draftPersistJob?.cancel()
            val storedAlt = cur.storedSessionId
            viewModelScope.launch {
                chatDraftsRepository?.clearDraft(
                    machineId = machineId,
                    profileName = cur.profileName,
                    sessionId = sessionId,
                    alternateSessionId = storedAlt,
                )
            }
            workingState.update {
                it.copy(
                    draftText = "",
                    draftAttachments = emptyList(),
                    armedInstruction = null,
                    notice = null,
                )
            }
            previewPathsToCleanup.forEach(::dispatchCameraCaptureCleanup)
        }

        viewModelScope.launch {
            if (fromComposer) {
                pendingSubmissionDao.deleteByStatusForSession(
                    machineId = machineId,
                    profileName = cur.profileName,
                    sessionId = sessionId,
                    status = PendingSubmissionStatus.FAILED_NON_ADMITTED,
                )
            }
            val stored = pendingSubmissionDao.enqueueIdempotent(entity)
            dispatchOutboxEntity(stored)
        }
    }

    fun retryPendingOutbox() {
        val machineId = workingState.value.machineId
        if (machineId.isBlank()) return
        viewModelScope.launch {
            flushPendingOutboxForMachine(machineId)
        }
    }

    /**
     * Interrupts the active running turn (`session.interrupt`), passing `hold_queue = true` so
     * queued prompts pause safely (`W2-D6`).
     */
    fun stopTurn() {
        val cur = workingState.value
        val machineId = cur.machineId
        val sid = cur.activeSessionId ?: return
        if (machineId.isBlank()) return
        clearWaitState()
        workingState.update { state ->
            if (state.machineId != machineId || state.activeSessionId != sid) return@update state
            state.copy(
                waitingStartedAtMs = null,
                waitElapsedSeconds = null,
                isTurnStalled = false,
                pendingDeferredSwitch = null,
            )
        }

        viewModelScope.launch {
            try {
                val params = SessionInterruptParams(
                    sessionId = sid,
                    executionGeneration = cur.executionGeneration.takeIf { it > 0L },
                    holdQueue = true,
                    profile = cur.profileName,
                )
                val interruptRes = try {
                    gatewaySessionEngine.sendRpc<SessionInterruptParams, JsonElement>(
                        machineId = machineId,
                        method = GatewayMethods.SESSION_INTERRUPT,
                        params = params,
                    )
                } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
                    if (rpcEx.rpcError.code == JsonRpcErrorCodes.INVALID_PARAMS) {
                        gatewaySessionEngine.sendRpc<SessionInterruptParams, JsonElement>(
                            machineId = machineId,
                            method = GatewayMethods.SESSION_INTERRUPT,
                            params = params.copy(holdQueue = null),
                        )
                    } else {
                        throw rpcEx
                    }
                }
                val demoNoticeMessage = if (DemoModeConstants.isDemoMachineId(machineId)) {
                    (interruptRes as? JsonObject)
                        ?.get("message")
                        ?.let { (it as? JsonPrimitive)?.contentOrNull }
                        ?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
                workingState.update { state ->
                    if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                    val nextNotice = demoNoticeMessage?.let { HubNotice.info(it) } ?: state.notice
                    if (state.pendingAdmissions.isNotEmpty()) {
                        state.copy(queueHeld = true, notice = nextNotice)
                    } else if (demoNoticeMessage != null) {
                        state.copy(notice = nextNotice)
                    } else {
                        state
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to interrupt turn. Please try again.",
                            retryAction = { stopTurn() },
                        ),
                    )
                }
            }
        }
    }

    /**
     * Steers an actively running turn (`session.steer`, `W2-D6`).
     */
    fun steerTurn(textOverride: String? = null) {
        val cur = workingState.value
        val machineId = cur.machineId
        val profileName = cur.profileName
        val sid = cur.activeSessionId ?: return
        if (machineId.isBlank()) return
        val fromComposer = textOverride == null
        val rawSteerText = (textOverride ?: cur.draftText).trim()
        val fileRefs = if (fromComposer) {
            cur.draftAttachments.mapNotNull { it.fileRefText?.takeIf { ref -> ref.isNotBlank() } }
        } else {
            emptyList()
        }
        val effectiveSteerBody = if (fromComposer && rawSteerText.isNotEmpty()) {
            composePromptWithInstruction(cur.armedInstruction, rawSteerText)
        } else {
            rawSteerText
        }
        val steerText = buildString {
            if (fileRefs.isNotEmpty()) {
                append(fileRefs.joinToString("\n"))
                if (effectiveSteerBody.isNotEmpty()) {
                    append("\n\n")
                }
            }
            append(effectiveSteerBody)
        }
        if (steerText.isEmpty()) return

        if (fromComposer) {
            val key = SessionDraftKey(machineId, profileName, sid)
            draftsBySession.remove(key)
            val consumedPreviews = cur.draftAttachments
                .filter { !it.fileRefText.isNullOrBlank() }
                .mapNotNull { it.previewUriString }
            if (fileRefs.isNotEmpty()) {
                val remainingAttachments = cur.draftAttachments.filter { it.fileRefText.isNullOrBlank() }
                if (remainingAttachments.isEmpty()) {
                    attachmentsBySession.remove(key)
                } else {
                    attachmentsBySession[key] = remainingAttachments
                }
            }
            workingState.update { state ->
                if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                val remainingAttachments = if (fileRefs.isNotEmpty()) {
                    state.draftAttachments.filter { it.fileRefText.isNullOrBlank() }
                } else {
                    state.draftAttachments
                }
                state.copy(
                    draftText = "",
                    draftAttachments = remainingAttachments,
                    armedInstruction = null,
                    notice = state.notice?.takeUnless { n -> n.isError },
                )
            }
            consumedPreviews.forEach(::dispatchCameraCaptureCleanup)
        } else {
            workingState.update { state ->
                if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                state.copy(notice = state.notice?.takeUnless { n -> n.isError })
            }
        }

        sessionScope.launch {
            try {
                val result = gatewaySessionEngine.sendRpc<SessionSteerParams, SessionSteerResult>(
                    machineId = machineId,
                    method = GatewayMethods.SESSION_STEER,
                    params = SessionSteerParams(
                        sessionId = sid,
                        executionGeneration = cur.executionGeneration,
                        text = steerText,
                        profile = profileName,
                    ),
                )
                workingState.update { state ->
                    if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                    val settledTimeline = state.timeline.settleStreamingTurns()
                    val steerItemKey = settledTimeline.uniqueItemKey("steer")
                    state.copy(
                        authorityEpoch = result.authorityEpoch ?: state.authorityEpoch,
                        executionGeneration = result.executionGeneration ?: state.executionGeneration,
                        draftText = if (!fromComposer && state.draftText == steerText) {
                            draftsBySession.remove(SessionDraftKey(machineId, profileName, sid))
                            ""
                        } else {
                            state.draftText
                        },
                        notice = state.notice?.takeUnless { n -> n.isError },
                        timeline = settledTimeline + TimelineItem.UserMessage(
                            itemKey = steerItemKey,
                            text = steerText,
                            isSteer = true,
                        ),
                    )
                }
                sessionSyncCoordinator.publishSteerMessageSent(
                    originId = syncOriginId,
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sid,
                    storedSessionId = workingState.value.storedSessionId ?: cur.storedSessionId,
                    text = steerText,
                    authorityEpoch = result.authorityEpoch,
                    executionGeneration = result.executionGeneration,
                )
            } catch (cancelled: CancellationException) {
                if (fromComposer) {
                    val draftKey = SessionDraftKey(machineId, profileName, sid)
                    workingState.update { state ->
                        if (state.machineId != machineId || state.activeSessionId != sid) {
                            if (draftsBySession[draftKey].isNullOrBlank()) {
                                draftsBySession[draftKey] = steerText
                            }
                            state
                        } else if (state.draftText.isBlank()) {
                            draftsBySession[draftKey] = steerText
                            state.copy(draftText = steerText)
                        } else {
                            state
                        }
                    }
                }
                throw cancelled
            } catch (err: Throwable) {
                val draftKey = SessionDraftKey(machineId, profileName, sid)
                val mapped = GatewayErrorMapper.map(
                    throwable = err,
                    fallbackMessage = "Failed to steer turn. Please try again.",
                    retryAction = { steerTurn(steerText) },
                )
                workingState.update { state ->
                    if (state.machineId != machineId || state.activeSessionId != sid) {
                        if (fromComposer && draftsBySession[draftKey].isNullOrBlank()) {
                            draftsBySession[draftKey] = steerText
                        }
                        return@update state
                    }
                    if (fromComposer && state.draftText.isBlank()) {
                        draftsBySession[draftKey] = steerText
                        state.copy(
                            draftText = steerText,
                            notice = mapped,
                        )
                    } else {
                        state.copy(notice = mapped)
                    }
                }
            }
        }
    }

    /**
     * Undoes the last user turn when idle via canonical `session.mutate(operation = "rewind")`,
     * falling back to legacy `session.undo` on `-32601` or missing `rowId` (`W2-D6`).
     */
    fun undoLastTurn() {
        val cur = workingState.value
        val sid = cur.activeSessionId ?: return
        if (cur.machineId.isBlank() || cur.isRunning) return

        val lastUserMsg = cur.timeline.lastOrNull { it is TimelineItem.UserMessage } as? TimelineItem.UserMessage
        val targetRowId = lastUserMsg?.rowId
        if (targetRowId != null) {
            rewindToUserMessage(rowId = targetRowId, prefillText = null, allowLegacyUndoFallback = true)
            return
        }

        sessionScope.launch {
            try {
                val result = gatewaySessionEngine.sendRpc<SessionUndoParams, SessionUndoResult>(
                    machineId = cur.machineId,
                    method = GatewayMethods.SESSION_UNDO,
                    params = SessionUndoParams(
                        sessionId = sid,
                        profile = cur.profileName,
                    ),
                )
                if (result.removed > 0) {
                    sessionSyncCoordinator.publishTranscriptReloadRequested(
                        originId = syncOriginId,
                        machineId = cur.machineId,
                        profileName = cur.profileName,
                        sessionId = sid,
                        storedSessionId = workingState.value.storedSessionId ?: cur.storedSessionId,
                    )
                    reloadSessionSnapshotAndTranscript(
                        machineId = cur.machineId,
                        profileName = cur.profileName,
                        sessionId = sid,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(cur.machineId, sid)) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to undo turn. Please try again.",
                            retryAction = { undoLastTurn() },
                        ),
                    )
                }
            }
        }
    }

    fun rewindToUserMessage(
        rowId: Long,
        prefillText: String? = null,
        allowLegacyUndoFallback: Boolean = false,
    ) {
        val cur = workingState.value
        val sid = cur.activeSessionId ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        if (cur.isRunning) {
            workingState.update {
                it.copy(
                    notice = HubNotice.info("Stop the active turn before rewinding conversation history."),
                )
            }
            return
        }

        sessionScope.launch {
            try {
                val res = sendSessionMutationWithConflictRetry(
                    machineId = machineId,
                    profileName = cur.profileName,
                    sessionId = sid,
                    operation = "rewind",
                    initialRevision = cur.sessionRevision,
                    initialGeneration = cur.executionGeneration,
                    payload = JsonObject(mapOf("target_message_id" to JsonPrimitive(rowId))),
                )
                workingState.update { state ->
                    if (state.activeSessionId != sid) return@update state
                    state.copy(
                        sessionRevision = res.revision ?: state.sessionRevision,
                        executionGeneration = res.executionGeneration ?: state.executionGeneration,
                        notice = HubNotice.info(
                            if (prefillText != null) "Turn rewound. Edit your prompt below." else "Rewound last turn.",
                        ),
                    )
                }
                sessionSyncCoordinator.publishTranscriptReloadRequested(
                    originId = syncOriginId,
                    machineId = machineId,
                    profileName = cur.profileName,
                    sessionId = sid,
                    storedSessionId = workingState.value.storedSessionId ?: cur.storedSessionId,
                )
                reloadSessionSnapshotAndTranscript(
                    machineId = machineId,
                    profileName = cur.profileName,
                    sessionId = sid,
                )
                if (prefillText != null) {
                    onDraftChanged(prefillText)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
                if (allowLegacyUndoFallback && rpcEx.rpcError.code == JsonRpcErrorCodes.METHOD_NOT_FOUND) {
                    try {
                        val result = gatewaySessionEngine.sendRpc<SessionUndoParams, SessionUndoResult>(
                            machineId = machineId,
                            method = GatewayMethods.SESSION_UNDO,
                            params = SessionUndoParams(sessionId = sid, profile = cur.profileName),
                        )
                        if (result.removed > 0) {
                            sessionSyncCoordinator.publishTranscriptReloadRequested(
                                originId = syncOriginId,
                                machineId = machineId,
                                profileName = cur.profileName,
                                sessionId = sid,
                                storedSessionId = workingState.value.storedSessionId ?: cur.storedSessionId,
                            )
                            reloadSessionSnapshotAndTranscript(machineId, cur.profileName, sid)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (err: Throwable) {
                        workingState.update { state ->
                            if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                            state.copy(
                                notice = GatewayErrorMapper.map(
                                    throwable = err,
                                    fallbackMessage = "Failed to undo turn. Please try again.",
                                    retryAction = { rewindToUserMessage(rowId, prefillText, allowLegacyUndoFallback) },
                                ),
                            )
                        }
                    }
                } else {
                    workingState.update { state ->
                        if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                        state.copy(
                            notice = GatewayErrorMapper.map(
                                throwable = rpcEx,
                                fallbackMessage = "Unable to rewind turn. Please try again.",
                                retryAction = { rewindToUserMessage(rowId, prefillText, allowLegacyUndoFallback) },
                            ),
                        )
                    }
                }
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to rewind turn. Please try again.",
                            retryAction = { rewindToUserMessage(rowId, prefillText, allowLegacyUndoFallback) },
                        ),
                    )
                }
            }
        }
    }

    fun regenerateLastTurn() {
        val cur = workingState.value
        val sid = cur.activeSessionId ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        val profileName = cur.profileName
        if (cur.isRunning) return
        val lastUserMsg = cur.timeline.lastOrNull { it is TimelineItem.UserMessage } as? TimelineItem.UserMessage
            ?: return
        val targetRowId = lastUserMsg.rowId ?: return
        val replayText = lastUserMsg.text.trim()
        val replayAttachments = lastUserMsg.attachments
        if (replayText.isEmpty() && replayAttachments.isEmpty()) return

        regenerateJob?.cancel()
        regenerateJob = sessionScope.launch {
            try {
                val res = sendSessionMutationWithConflictRetry(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sid,
                    operation = "rewind",
                    initialRevision = cur.sessionRevision,
                    initialGeneration = cur.executionGeneration,
                    payload = JsonObject(mapOf("target_message_id" to JsonPrimitive(targetRowId))),
                )
                workingState.update { state ->
                    if (state.machineId != machineId || state.profileName != profileName || state.activeSessionId != sid) {
                        return@update state
                    }
                    state.copy(
                        sessionRevision = res.revision ?: state.sessionRevision,
                        executionGeneration = res.executionGeneration ?: state.executionGeneration,
                    )
                }
                sessionSyncCoordinator.publishTranscriptReloadRequested(
                    originId = syncOriginId,
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sid,
                    storedSessionId = workingState.value.storedSessionId ?: cur.storedSessionId,
                )
                reloadSessionSnapshotAndTranscript(machineId, profileName, sid)
                val postReload = workingState.value
                val stillOnTargetSession = postReload.machineId == machineId &&
                    postReload.profileName == profileName &&
                    (postReload.activeSessionId == sid || postReload.storedSessionId == sid)
                if (!stillOnTargetSession) return@launch
                sendPrompt(
                    textOverride = replayText,
                    queued = false,
                    attachmentsOverride = replayAttachments,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to regenerate turn. Please try again.",
                            retryAction = { regenerateLastTurn() },
                        ),
                    )
                }
            }
        }
    }

    fun steerQueuedAdmission(admissionId: String) {
        val cur = workingState.value
        val machineId = cur.machineId
        val profileName = cur.profileName
        val sid = cur.activeSessionId ?: return
        if (machineId.isBlank() || admissionId.isBlank()) return

        sessionScope.launch {
            try {
                gatewaySessionEngine.sendRpc<PromptSteerQueuedParams, JsonElement>(
                    machineId = machineId,
                    method = GatewayMethods.PROMPT_STEER_QUEUED,
                    params = PromptSteerQueuedParams(
                        sessionId = sid,
                        admissionId = admissionId,
                        profile = profileName,
                    ),
                )
                var promotedTextForSync: String? = null
                workingState.update { state ->
                    if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                    val promoted = state.pendingAdmissions.firstOrNull { it.admissionId == admissionId }
                    promotedTextForSync = promoted?.text?.takeIf { it.isNotBlank() }
                    val remaining = state.pendingAdmissions.filterNot { it.admissionId == admissionId }
                    val updatedTimeline = if (promoted != null && promoted.text.isNotBlank()) {
                        val settledTimeline = state.timeline.settleStreamingTurns()
                        settledTimeline + TimelineItem.UserMessage(
                            itemKey = settledTimeline.uniqueItemKey("steered_$admissionId"),
                            text = promoted.text,
                            isSteer = true,
                        )
                    } else {
                        state.timeline
                    }
                    state.copy(
                        pendingAdmissions = remaining,
                        timeline = updatedTimeline,
                    )
                }
                promotedTextForSync?.let { promotedText ->
                    sessionSyncCoordinator.publishSteerMessageSent(
                        originId = syncOriginId,
                        machineId = machineId,
                        profileName = profileName,
                        sessionId = sid,
                        storedSessionId = workingState.value.storedSessionId ?: cur.storedSessionId,
                        text = promotedText,
                        promotedAdmissionId = admissionId,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to steer queued prompt. Please try again.",
                            retryAction = { steerQueuedAdmission(admissionId) },
                        ),
                    )
                }
            }
        }
    }

    fun replaceQueuedAdmission(
        admissionId: String,
        updatedText: String,
    ) {
        val cur = workingState.value
        val machineId = cur.machineId
        val profileName = cur.profileName
        val sid = cur.activeSessionId ?: return
        val trimmed = updatedText.trim()
        if (machineId.isBlank() || admissionId.isBlank() || trimmed.isEmpty()) return

        val replacementSubmissionId = submissionIdProvider()
        sessionScope.launch {
            try {
                gatewaySessionEngine.sendRpc<PromptReplaceQueuedParams, JsonElement>(
                    machineId = machineId,
                    method = GatewayMethods.PROMPT_REPLACE_QUEUED,
                    params = PromptReplaceQueuedParams(
                        sessionId = sid,
                        admissionId = admissionId,
                        submissionId = replacementSubmissionId,
                        text = trimmed,
                        profile = profileName,
                    ),
                )
                workingState.update { state ->
                    if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                    state.copy(
                        pendingAdmissions = state.pendingAdmissions.map { adm ->
                            if (adm.admissionId == admissionId) adm.copy(text = trimmed) else adm
                        },
                    )
                }
                sessionSyncCoordinator.publishQueuedAdmissionReplaced(
                    originId = syncOriginId,
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sid,
                    storedSessionId = workingState.value.storedSessionId ?: cur.storedSessionId,
                    admissionId = admissionId,
                    updatedText = trimmed,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to update queued prompt. Please try again.",
                            retryAction = { replaceQueuedAdmission(admissionId, updatedText) },
                        ),
                    )
                }
            }
        }
    }

    fun resumeHeldQueue() {
        val cur = workingState.value
        val machineId = cur.machineId
        val profileName = cur.profileName
        val sid = cur.activeSessionId ?: return
        if (machineId.isBlank()) return

        sessionScope.launch {
            try {
                gatewaySessionEngine.sendRpc<PromptResumeQueueParams, JsonElement>(
                    machineId = machineId,
                    method = GatewayMethods.PROMPT_RESUME_QUEUE,
                    params = PromptResumeQueueParams(
                        sessionId = sid,
                        profile = profileName,
                    ),
                )
                workingState.update { state ->
                    if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                    state.copy(queueHeld = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to resume queue. Please try again.",
                            retryAction = { resumeHeldQueue() },
                        ),
                    )
                }
            }
        }
    }

    fun attachPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val cur = workingState.value
        val sid = cur.activeSessionId ?: return
        val machineId = cur.machineId
        val profileName = cur.profileName
        if (machineId.isBlank()) return

        // The draft holds at most MAX_DRAFT_ATTACHMENTS items across every pick, not per pick.
        val remainingSlots = (MAX_DRAFT_ATTACHMENTS - cur.draftAttachments.size).coerceAtLeast(0)
        if (remainingSlots == 0) {
            workingState.update {
                it.copy(notice = HubNotice.error("A prompt can carry at most $MAX_DRAFT_ATTACHMENTS images"))
            }
            return
        }

        for (uri in uris.take(remainingSlots)) {
            launchImageAttachmentUpload(
                machineId = machineId,
                profileName = profileName,
                sid = sid,
                initialName = "photo.jpg",
                initialMime = "image/jpeg",
                previewUriString = uri.toString(),
                encodeBlock = { photoAttachmentEncoder.encode(uri) },
            )
        }
    }

    fun attachCameraPhoto(file: File) {
        val cur = workingState.value
        val sid = cur.activeSessionId ?: return
        val machineId = cur.machineId
        val profileName = cur.profileName
        if (machineId.isBlank()) return
        val previewUri = Uri.fromFile(file).toString()
        val encoder = cameraCaptureEncoder
        if (encoder == null) {
            dispatchCameraCaptureCleanup(previewUri)
            workingState.update {
                it.copy(
                    notice = HubNotice.error("Camera capture is unavailable on this client"),
                )
            }
            return
        }
        val remainingSlots = (MAX_DRAFT_ATTACHMENTS - cur.draftAttachments.size).coerceAtLeast(0)
        if (remainingSlots == 0) {
            dispatchCameraCaptureCleanup(previewUri)
            workingState.update {
                it.copy(notice = HubNotice.error("A prompt can carry at most $MAX_DRAFT_ATTACHMENTS images"))
            }
            return
        }

        launchImageAttachmentUpload(
            machineId = machineId,
            profileName = profileName,
            sid = sid,
            initialName = file.name.ifBlank { "camera.jpg" },
            initialMime = "image/jpeg",
            previewUriString = previewUri,
            encodeBlock = { encoder.encodeCameraCapture(file) },
            onErrorCleanup = { dispatchCameraCaptureCleanup(previewUri) },
        )
    }

    fun attachFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val cur = workingState.value
        val sid = cur.activeSessionId ?: return
        val machineId = cur.machineId
        val profileName = cur.profileName
        if (machineId.isBlank()) return

        val reader = fileAttachmentReader
        val client = restClient
        if (reader == null || client == null) {
            workingState.update {
                it.copy(
                    notice = HubNotice.error("File attachments require an active REST client"),
                )
            }
            return
        }

        val remainingSlots = (MAX_DRAFT_ATTACHMENTS - cur.draftAttachments.size).coerceAtLeast(0)
        if (remainingSlots == 0) {
            workingState.update {
                it.copy(notice = HubNotice.error("A prompt can carry at most $MAX_DRAFT_ATTACHMENTS attachments"))
            }
            return
        }

        for (uri in uris.take(remainingSlots)) {
            val fallbackName = uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.takeIf { it.isNotBlank() }
                ?: "file"
            launchFileAttachmentUpload(
                machineId = machineId,
                profileName = profileName,
                sid = sid,
                client = client,
                initialName = fallbackName,
                initialMime = "application/octet-stream",
                readBlock = { reader.read(uri) },
                retryAction = { attachFiles(listOf(uri)) },
            )
        }
    }

    fun attachCachedFiles(files: List<CachedSharedFileSpec>) {
        if (files.isEmpty()) return
        val cur = workingState.value
        val sid = cur.activeSessionId
        val machineId = cur.machineId
        val profileName = cur.profileName
        if (sid.isNullOrBlank() || machineId.isBlank()) {
            files.forEach { dispatchSharedMediaCleanup(it.path) }
            return
        }

        val reader = cachedFileAttachmentReader
        val client = restClient
        if (reader == null || client == null) {
            files.forEach { dispatchSharedMediaCleanup(it.path) }
            workingState.update {
                it.copy(
                    notice = HubNotice.error("File attachments require an active REST client"),
                )
            }
            return
        }

        val remainingSlots = (MAX_DRAFT_ATTACHMENTS - cur.draftAttachments.size).coerceAtLeast(0)
        if (remainingSlots == 0) {
            files.forEach { dispatchSharedMediaCleanup(it.path) }
            workingState.update {
                it.copy(notice = HubNotice.error("A prompt can carry at most $MAX_DRAFT_ATTACHMENTS attachments"))
            }
            return
        }

        val toAttach = files.take(remainingSlots)
        files.drop(remainingSlots).forEach { dispatchSharedMediaCleanup(it.path) }
        for (spec in toAttach) {
            launchFileAttachmentUpload(
                machineId = machineId,
                profileName = profileName,
                sid = sid,
                client = client,
                initialName = spec.displayName.ifBlank { "file" },
                initialMime = spec.mimeType.ifBlank { "application/octet-stream" },
                readBlock = { reader.readCachedFile(spec) },
                onFinallyCleanup = { dispatchSharedMediaCleanup(spec.path) },
            )
        }
    }

    private fun launchFileAttachmentUpload(
        machineId: String,
        profileName: String,
        sid: String,
        client: HermesGatewayRestClient,
        initialName: String,
        initialMime: String,
        readBlock: suspend () -> EncodedFileAttachment,
        retryAction: (() -> Unit)? = null,
        onFinallyCleanup: () -> Unit = {},
    ) {
        val localId = "att_${syntheticIdCounter.incrementAndGet()}"
        val placeholder = DraftImageAttachment(
            localId = localId,
            displayName = initialName,
            mime = initialMime,
            previewUriString = null,
            isUploading = true,
            isFileAttachment = true,
        )
        updateDraftAttachments(machineId, profileName, sid) { it + placeholder }

        val uploadJob = sessionScope.launch {
            try {
                val encoded = attachmentEncodeSemaphore.withPermit {
                    readBlock()
                }
                updateDraftAttachments(machineId, profileName, sid) { list ->
                    list.map { item ->
                        if (item.localId == localId) {
                            item.copy(
                                displayName = encoded.displayName,
                                mime = encoded.mime,
                                sizeBytes = encoded.sizeBytes,
                            )
                        } else {
                            item
                        }
                    }
                }

                val machine = machineDao.getMachineById(machineId)
                    ?: machineDao.getPrimaryMachine()
                    ?: throw IllegalStateException("Machine configuration not found")

                val uploadRes = client.uploadChatFile(
                    machine = machine,
                    fileName = encoded.displayName,
                    bytes = encoded.bytes,
                    mimeType = encoded.mime,
                    profile = profileName,
                )
                if (!uploadRes.ok || uploadRes.path.isBlank()) {
                    throw IllegalStateException("Gateway rejected file upload")
                }

                val attachRes = gatewaySessionEngine.sendRpc<FileAttachParams, FileAttachResult>(
                    machineId = machineId,
                    method = GatewayMethods.FILE_ATTACH,
                    params = FileAttachParams(
                        sessionId = sid,
                        profile = profileName,
                        path = uploadRes.path,
                        name = encoded.displayName,
                        stagedUpload = uploadRes.stagedUpload,
                    ),
                )
                if (!attachRes.attached) {
                    throw IllegalStateException(attachRes.message ?: "Gateway rejected file attachment")
                }

                val resolvedRefText = attachRes.refText.takeIf { it.isNotBlank() }
                    ?: attachRes.refPath.takeIf { it.isNotBlank() }?.let { "@file:$it" }
                    ?: attachRes.path.takeIf { it.isNotBlank() }?.let { "@file:$it" }
                    ?: "@file:${uploadRes.path}"

                updateDraftAttachments(machineId, profileName, sid) { list ->
                    list.map { item ->
                        if (item.localId == localId) {
                            item.copy(
                                displayName = attachRes.name.takeIf { it.isNotBlank() } ?: encoded.displayName,
                                mime = encoded.mime,
                                sizeBytes = encoded.sizeBytes,
                                isUploading = false,
                                fileRefText = resolvedRefText,
                            )
                        } else {
                            item
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                updateDraftAttachments(machineId, profileName, sid) { list ->
                    list.filterNot { it.localId == localId }
                }
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to attach file. Please try again.",
                            retryAction = retryAction,
                        ),
                    )
                }
            } finally {
                onFinallyCleanup()
                attachmentUploadJobs.remove(localId)
            }
        }
        attachmentUploadJobs[localId] = uploadJob
    }

    private fun launchImageAttachmentUpload(
        machineId: String,
        profileName: String,
        sid: String,
        initialName: String,
        initialMime: String,
        previewUriString: String,
        encodeBlock: suspend () -> EncodedPhotoAttachment,
        onErrorCleanup: () -> Unit = {},
    ) {
        val localId = "att_${syntheticIdCounter.incrementAndGet()}"
        val placeholder = DraftImageAttachment(
            localId = localId,
            displayName = initialName,
            mime = initialMime,
            previewUriString = previewUriString,
            isUploading = true,
        )
        updateDraftAttachments(machineId, profileName, sid) { it + placeholder }

        val uploadJob = sessionScope.launch {
            try {
                val encoded = attachmentEncodeSemaphore.withPermit {
                    encodeBlock()
                }
                val attached = gatewaySessionEngine.sendRpc<ImageAttachBytesParams, AttachedImageResult>(
                    machineId = machineId,
                    method = GatewayMethods.IMAGE_ATTACH_BYTES,
                    params = ImageAttachBytesParams(
                        sessionId = sid,
                        profile = profileName,
                        contentBase64 = encoded.base64Data,
                        filename = encoded.displayName,
                        ext = encoded.ext,
                    ),
                )
                val remotePath = attached.path?.takeIf { it.isNotBlank() }
                if (!attached.attached || remotePath == null) {
                    throw IllegalStateException(attached.message ?: "Gateway rejected attachment")
                }
                val remote = CanonicalAttachment(
                    path = remotePath,
                    mime = attached.mime ?: encoded.mime,
                )
                updateDraftAttachments(machineId, profileName, sid) { list ->
                    list.map { item ->
                        if (item.localId == localId) {
                            item.copy(
                                displayName = attached.name ?: encoded.displayName,
                                mime = remote.mime,
                                isUploading = false,
                                remoteAttachment = remote,
                            )
                        } else {
                            item
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                onErrorCleanup()
                updateDraftAttachments(machineId, profileName, sid) { list ->
                    list.filterNot { it.localId == localId }
                }
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to attach image. Please try again.",
                        ),
                    )
                }
            } finally {
                attachmentUploadJobs.remove(localId)
            }
        }
        attachmentUploadJobs[localId] = uploadJob
    }

    fun removeDraftAttachment(localId: String) {
        attachmentUploadJobs.remove(localId)?.cancel()
        val cur = workingState.value
        val sid = cur.activeSessionId ?: return
        val target = cur.draftAttachments.firstOrNull { it.localId == localId } ?: return
        updateDraftAttachments(cur.machineId, cur.profileName, sid) { list ->
            list.filterNot { it.localId == localId }
        }
        val postRemoval = workingState.value
        if (
            postRemoval.machineId == cur.machineId &&
            postRemoval.profileName == cur.profileName &&
            postRemoval.activeSessionId == sid &&
            postRemoval.draftText.isBlank() &&
            postRemoval.draftAttachments.isEmpty()
        ) {
            val machineIdToClear = cur.machineId
            val profileToClear = cur.profileName
            viewModelScope.launch {
                pendingSubmissionDao.deleteByStatusForSession(
                    machineId = machineIdToClear,
                    profileName = profileToClear,
                    sessionId = sid,
                    status = PendingSubmissionStatus.FAILED_NON_ADMITTED,
                )
            }
        }
        dispatchCameraCaptureCleanup(target.previewUriString)
        val remotePath = target.remoteAttachment?.path
        val machineId = cur.machineId
        val profileName = cur.profileName
        if (!target.isFileAttachment && !remotePath.isNullOrBlank() && machineId.isNotBlank()) {
            viewModelScope.launch {
                try {
                    gatewaySessionEngine.sendRpc<ImageDetachParams, ImageDetachResult>(
                        machineId = machineId,
                        method = GatewayMethods.IMAGE_DETACH,
                        params = ImageDetachParams(
                            sessionId = sid,
                            path = remotePath,
                            profile = profileName,
                        ),
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    // Best-effort remote detach after local removal.
                }
            }
        }
    }

    fun updateLocalTitle(newTitle: String) {
        val sanitized = SessionTitleGenerator.sanitizeTitle(newTitle)
        if (sanitized.isEmpty()) return
        autoTitleJob?.cancel()
        val cur = workingState.value
        cur.activeSessionId?.takeIf { it.isNotBlank() }?.let { id ->
            manuallyRenamedSessionIds.add(id)
            manualRenameTitlesBySession[id] = sanitized
        }
        cur.storedSessionId?.takeIf { it.isNotBlank() }?.let { id ->
            manuallyRenamedSessionIds.add(id)
            manualRenameTitlesBySession[id] = sanitized
        }
        workingState.update { it.copy(sessionTitle = sanitized) }
        val activeSid = cur.storedSessionId?.takeIf { it.isNotBlank() } ?: cur.activeSessionId
        if (!activeSid.isNullOrBlank() && cur.machineId.isNotBlank()) {
            recordLastActiveSession(
                machineId = cur.machineId,
                profileName = cur.profileName,
                sessionId = activeSid,
                title = sanitized,
                model = cur.modelLabel,
            )
        }
        persistSessionTitleToRoom(
            machineId = cur.machineId,
            profileName = cur.profileName,
            activeSessionId = cur.activeSessionId,
            storedSessionId = cur.storedSessionId,
            title = sanitized,
        )
    }

    // ── server_requests Responders (`W2-D8`) ──────────────────────────────────────────────────────

    fun respondApproval(
        requestId: String,
        result: ApprovalResult,
    ) {
        gatewaySessionEngine.respondServerRequest(
            id = requestId,
            result = result,
            serializer = ApprovalResult.serializer(),
        )
    }

    fun respondClarify(
        requestId: String,
        result: ClarifyResult,
    ) {
        gatewaySessionEngine.respondServerRequest(
            id = requestId,
            result = result,
            serializer = ClarifyResult.serializer(),
        )
    }

    fun declineUnsupportedServerRequest(requestId: String) {
        gatewaySessionEngine.rejectServerRequest(
            id = requestId,
            code = JsonRpcErrorCodes.NOT_SHOWN,
            message = "not shown on Android",
        )
    }

    fun respondConnectionOperation(
        opId: String,
        answer: ConnectionAnswer,
    ) {
        val cur = workingState.value
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        val sessionId = cur.activeSessionId?.takeIf { it.isNotBlank() }
            ?: cur.storedSessionId?.takeIf { it.isNotBlank() }
            ?: return
        val profileName = cur.profileName
        sessionScope.launch {
            try {
                gatewaySessionEngine.respondConnectionOperation(
                    machineId = machineId,
                    sessionId = sessionId,
                    opId = opId,
                    answer = answer,
                    profile = profileName,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sessionId)) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Could not submit connection response. Please try again.",
                            retryAction = { respondConnectionOperation(opId, answer) },
                        ),
                    )
                }
            }
        }
    }

    fun wakeAndRefreshConnectionOperation(opId: String) {
        val cur = workingState.value
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        val sessionId = cur.activeSessionId?.takeIf { it.isNotBlank() }
            ?: cur.storedSessionId?.takeIf { it.isNotBlank() }
            ?: return
        val profileName = cur.profileName
        sessionScope.launch {
            runCatching {
                gatewaySessionEngine.wakeConnectionOperation(
                    machineId = machineId,
                    sessionId = sessionId,
                    opId = opId,
                    profile = profileName,
                )
            }
            runCatching {
                gatewaySessionEngine.getConnectionOperationStatus(
                    machineId = machineId,
                    sessionId = sessionId,
                    opId = opId,
                    profile = profileName,
                )
            }
        }
    }

    fun respondSecretValue(
        requestId: String,
        result: ValueResult,
    ) {
        gatewaySessionEngine.respondServerRequest(
            id = requestId,
            result = result,
            serializer = ValueResult.serializer(),
        )
    }

    /** Marks [requestId] / [browserSessionId] to auto-open `LiveBrowserSheet` once it is pending (`P5-5B`). */
    fun requestBrowserHandoffAutoOpen(
        sessionId: String,
        requestId: String,
        browserSessionId: String,
    ) {
        if (sessionId.isBlank() || (requestId.isBlank() && browserSessionId.isBlank())) return
        workingState.update {
            it.copy(
                browserHandoffAutoOpen = BrowserHandoffAutoOpen(
                    sessionId = sessionId,
                    requestId = requestId,
                    browserSessionId = browserSessionId,
                ),
            )
        }
    }

    /** Posts a non-error status caption in the Active Chat (e.g. `Pinned to Today`). */
    fun postInfoNotice(message: String) {
        workingState.update { it.copy(notice = HubNotice.info(message)) }
    }

    fun consumeBrowserHandoffAutoOpen() {
        workingState.update { it.copy(browserHandoffAutoOpen = null) }
    }

    fun respondBrowserHandoff(
        requestId: String,
        result: BrowserHandoffResult,
    ) {
        val sent = gatewaySessionEngine.respondServerRequest(
            id = requestId,
            result = result,
            serializer = BrowserHandoffResult.serializer(),
        )
        if (!sent) {
            workingState.update { it.copy(dismissedRequestIds = it.dismissedRequestIds + requestId) }
        }
    }

    fun rejectSecretRequest(requestId: String) {
        val sentOverSocket = gatewaySessionEngine.rejectServerRequest(
            id = requestId,
            code = JsonRpcErrorCodes.INTERNAL_ERROR,
            message = "User cancelled",
        )
        if (!sentOverSocket) {
            workingState.update { it.copy(dismissedRequestIds = it.dismissedRequestIds + requestId) }
        }
    }

    // ── Private Helpers: Outbox, Attach & Streaming Event Reducer ─────────────────────────────────

    private suspend fun flushPendingOutboxForMachine(machineId: String) {
        val pendingList = pendingSubmissionDao.listPendingForMachine(
            machineId = machineId,
            status = PendingSubmissionStatus.PENDING,
        )
        for (entity in pendingList) {
            dispatchOutboxEntity(entity)
        }
    }

    private suspend fun dispatchOutboxEntity(entity: PendingSubmissionEntity) {
        val decodedAttachments = runCatching {
            HyloJson.decodeFromString(
                ListSerializer(CanonicalAttachment.serializer()),
                entity.attachmentPathsJson,
            )
        }.getOrDefault(emptyList())
        val curSnapshot = workingState.value
        val resolvedStoredSid = curSnapshot.storedSessionId?.takeIf {
            it.isNotBlank() &&
                curSnapshot.machineId == entity.machineId &&
                (curSnapshot.activeSessionId == entity.sessionId || curSnapshot.storedSessionId == entity.sessionId)
        }
        val inFlightRecord = InFlightPromptRecord(
            submissionId = entity.submissionId,
            machineId = entity.machineId,
            profileName = entity.profileName,
            sessionId = entity.sessionId,
            storedSessionId = resolvedStoredSid,
            text = entity.text,
            attachments = decodedAttachments,
            queued = entity.queued,
            createdAtEpochMs = entity.createdAtEpochMs,
        )
        if (!sessionSyncCoordinator.tryBeginDispatch(inFlightRecord)) {
            return
        }
        try {
            val result = gatewaySessionEngine.sendRpc<CanonicalSubmitParams, PromptSubmitResult>(
                machineId = entity.machineId,
                method = GatewayMethods.PROMPT_SUBMIT,
                params = CanonicalSubmitParams(
                    sessionId = entity.sessionId,
                    profile = entity.profileName.takeIf { it.isNotBlank() },
                    text = entity.text,
                    submissionId = entity.submissionId,
                    queued = if (entity.queued) true else null,
                    attachments = decodedAttachments.takeIf { it.isNotEmpty() },
                    clarifyBatch = true,
                ),
            )

            outboxRetryCounts.remove(entity.submissionId)

            val isQueuedOutcome = applyAdmittedPromptResult(
                machineId = entity.machineId,
                profileName = entity.profileName,
                sessionId = entity.sessionId,
                storedSessionId = resolvedStoredSid,
                submissionId = entity.submissionId,
                text = entity.text,
                attachments = decodedAttachments,
                queued = entity.queued,
                result = result,
            )
            sessionSyncCoordinator.publishPromptAdmitted(
                originId = syncOriginId,
                record = inFlightRecord,
                result = result,
                isQueuedOutcome = isQueuedOutcome,
                nowEpochMs = clockMs(),
            )

            // Delete from Room outbox AFTER workingState includes the admitted UserMessage so
            // uiState never emits an intermediate frame where pendingOutbox disappears before
            // the user row enters timeline (which previously caused tailItemKey to revert to the
            // prior assistant turn and scroll the chat back up).
            pendingSubmissionDao.deleteById(entity.submissionId)
            pendingSubmissionDao.deleteByStatusForSession(
                machineId = entity.machineId,
                profileName = entity.profileName,
                sessionId = entity.sessionId,
                status = PendingSubmissionStatus.FAILED_NON_ADMITTED,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
            failOutboxSubmission(
                entity = entity,
                decodedAttachments = decodedAttachments,
                notice = GatewayErrorMapper.map(
                    throwable = rpcEx,
                    fallbackMessage = "Prompt could not be sent. Returned to draft.",
                ),
            )
        } catch (_: SerializationException) {
            failOutboxSubmission(
                entity = entity,
                decodedAttachments = decodedAttachments,
                notice = HubNotice.error(
                    message = "Gateway returned a malformed response. Prompt returned to draft.",
                    technicalDetails = "Response parsing failed",
                ),
            )
        } catch (_: IOException) {
            // Transient IOException / disconnected socket (`W2-D5`): retry up to MAX_OUTBOX_RETRIES
            // with the exact `submissionId`, then fail cleanly and restore draft.
            val attempts = outboxRetryCounts.merge(entity.submissionId, 1, Int::plus) ?: 1
            if (attempts >= MAX_OUTBOX_RETRIES) {
                failOutboxSubmission(
                    entity = entity,
                    decodedAttachments = decodedAttachments,
                    notice = HubNotice.error(
                        message = "Could not send prompt after $MAX_OUTBOX_RETRIES attempts. Returned to draft.",
                        recoveryAction = HubRecoveryAction.RECONNECT,
                    ),
                )
            }
        } catch (err: Throwable) {
            failOutboxSubmission(
                entity = entity,
                decodedAttachments = decodedAttachments,
                notice = GatewayErrorMapper.map(
                    throwable = err,
                    fallbackMessage = "Prompt could not be sent. Returned to draft.",
                ),
            )
        } finally {
            sessionSyncCoordinator.finishDispatch(entity.submissionId)
        }
    }

    private fun applyAdmittedPromptResult(
        machineId: String,
        profileName: String,
        sessionId: String,
        storedSessionId: String?,
        submissionId: String,
        text: String,
        attachments: List<CanonicalAttachment>,
        queued: Boolean,
        result: PromptSubmitResult,
    ): Boolean {
        var resolvedIsQueuedOutcome = queued
        var matchedTargetSession = false
        workingState.update { state ->
            val resultSessionId = result.ref?.sessionId?.takeIf { it.isNotBlank() }
            val candidateSessionIds = buildSet {
                if (sessionId.isNotBlank()) add(sessionId)
                storedSessionId?.takeIf { it.isNotBlank() }?.let { add(it) }
                resultSessionId?.let { add(it) }
            }
            val matchesTarget = state.machineId == machineId && (
                (!state.activeSessionId.isNullOrBlank() && state.activeSessionId in candidateSessionIds) ||
                    (!state.storedSessionId.isNullOrBlank() && state.storedSessionId in candidateSessionIds)
                )
            if (!matchesTarget) {
                return@update state
            }
            matchedTargetSession = true
            val subIdxOnTimeline = state.timeline.indexOfLast {
                it is TimelineItem.UserMessage && it.submissionId == submissionId
            }
            val alreadyOnTimeline = subIdxOnTimeline >= 0
            val alreadyCompletedAfterUser = alreadyOnTimeline &&
                state.timeline.drop(subIdxOnTimeline + 1).any {
                    it is TimelineItem.AssistantTurn && !it.isTurnStreaming
                }
            val isQueuedOutcome = !alreadyOnTimeline && (
                queued || (
                    result.status == "queued" && (
                        state.isRunning ||
                            state.queueHeld == true ||
                            state.pendingAdmissions.isNotEmpty()
                        )
                    )
                )
            resolvedIsQueuedOutcome = isQueuedOutcome
            val effectiveAdmissionId = if (isQueuedOutcome) {
                result.admissionId?.takeIf { it.isNotBlank() } ?: "queued_$submissionId"
            } else {
                null
            }
            val admittedNormalId = if (!isQueuedOutcome && !alreadyOnTimeline) {
                result.admissionId?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val nextOptimisticIds = if (admittedNormalId != null) {
                state.optimisticTurnAdmissionIds + admittedNormalId
            } else {
                state.optimisticTurnAdmissionIds
            }
            val nextAdmissions = if (isQueuedOutcome && effectiveAdmissionId != null) {
                val alreadyListed = state.pendingAdmissions.any { it.admissionId == effectiveAdmissionId }
                if (alreadyListed) {
                    state.pendingAdmissions
                } else {
                    state.pendingAdmissions + CanonicalPendingAdmission(
                        admissionId = effectiveAdmissionId,
                        ref = result.ref ?: CanonicalSessionRef(
                            profileId = profileName,
                            sessionId = sessionId,
                        ),
                        sequence = result.sequence ?: 0L,
                        status = "queued",
                        authorityEpoch = result.authorityEpoch ?: state.authorityEpoch,
                        executionGeneration = result.executionGeneration,
                        text = text,
                    )
                }
            } else {
                state.pendingAdmissions
            }

            val nextTimeline = if (!isQueuedOutcome) {
                insertOrMergeAdmittedUserMessage(
                    timeline = state.timeline,
                    candidate = TimelineItem.UserMessage(
                        itemKey = state.timeline.uniqueItemKey("user_$submissionId"),
                        text = text,
                        attachments = attachments,
                        rowId = result.userRowId,
                        submissionId = submissionId,
                    ),
                )
            } else {
                state.timeline
            }

            val nextRunning = when {
                state.isRunning -> true
                isQueuedOutcome || alreadyCompletedAfterUser -> false
                else -> true
            }
            val startWaitingNow = !state.isRunning && nextRunning && !hasStreamingOutput(state.timeline)
            state.copy(
                isRunning = nextRunning,
                waitingStartedAtMs = if (startWaitingNow) state.waitingStartedAtMs ?: clockMs() else state.waitingStartedAtMs,
                waitElapsedSeconds = if (startWaitingNow) state.waitElapsedSeconds ?: 0 else state.waitElapsedSeconds,
                isTurnStalled = if (startWaitingNow) false else state.isTurnStalled,
                authorityEpoch = result.authorityEpoch ?: state.authorityEpoch,
                executionGeneration = result.executionGeneration ?: state.executionGeneration,
                pendingAdmissions = nextAdmissions,
                optimisticTurnAdmissionIds = nextOptimisticIds,
                timeline = nextTimeline,
            )
        }
        if (matchedTargetSession) {
            appliedSubmissionIds.add(submissionId)
        }
        if (workingState.value.waitingStartedAtMs != null && workingState.value.isRunning) {
            startWaitTimerIfNeeded()
        }
        return resolvedIsQueuedOutcome
    }

    private fun handleSessionSyncEvent(event: ChatSessionSyncEvent) {
        if (event.originId == syncOriginId) return
        val cur = workingState.value
        if (!event.matchesSession(cur.machineId, cur.activeSessionId, cur.storedSessionId)) {
            return
        }
        when (event) {
            is ChatSessionSyncEvent.PromptAdmitted -> {
                applyAdmittedPromptResult(
                    machineId = event.machineId,
                    profileName = event.profileName,
                    sessionId = event.sessionId,
                    storedSessionId = event.storedSessionId,
                    submissionId = event.submissionId,
                    text = event.text,
                    attachments = event.attachments,
                    queued = event.queued,
                    result = event.result,
                )
            }

            is ChatSessionSyncEvent.SteerMessageSent -> {
                workingState.update { state ->
                    if (!event.matchesSession(state.machineId, state.activeSessionId, state.storedSessionId)) {
                        return@update state
                    }
                    val settledTimeline = state.timeline.settleStreamingTurns()
                    val remainingAdmissions = if (!event.promotedAdmissionId.isNullOrBlank()) {
                        state.pendingAdmissions.filterNot { it.admissionId == event.promotedAdmissionId }
                    } else {
                        state.pendingAdmissions
                    }
                    val itemKeyBase = event.promotedAdmissionId?.takeIf { it.isNotBlank() }
                        ?.let { "steered_$it" }
                        ?: "steer"
                    state.copy(
                        authorityEpoch = event.authorityEpoch ?: state.authorityEpoch,
                        executionGeneration = event.executionGeneration ?: state.executionGeneration,
                        pendingAdmissions = remainingAdmissions,
                        timeline = settledTimeline + TimelineItem.UserMessage(
                            itemKey = settledTimeline.uniqueItemKey(itemKeyBase),
                            text = event.text,
                            isSteer = true,
                        ),
                    )
                }
            }

            is ChatSessionSyncEvent.QueuedAdmissionReplaced -> {
                workingState.update { state ->
                    if (!event.matchesSession(state.machineId, state.activeSessionId, state.storedSessionId)) {
                        return@update state
                    }
                    state.copy(
                        pendingAdmissions = state.pendingAdmissions.map { adm ->
                            if (adm.admissionId == event.admissionId) {
                                adm.copy(text = event.updatedText)
                            } else {
                                adm
                            }
                        },
                    )
                }
            }

            is ChatSessionSyncEvent.SideAgentPromptSent -> {
                workingState.update { state ->
                    if (!event.matchesSession(state.machineId, state.activeSessionId, state.storedSessionId)) {
                        return@update state
                    }
                    val settledTimeline = state.timeline.settleStreamingTurns()
                    state.copy(
                        timeline = settledTimeline + TimelineItem.UserMessage(
                            itemKey = settledTimeline.uniqueItemKey("side"),
                            text = event.rawPrompt,
                        ),
                        statusCaption = event.statusCaption,
                    )
                }
            }

            is ChatSessionSyncEvent.TranscriptReloadRequested -> {
                val targetSid = cur.activeSessionId ?: event.sessionId
                val targetProfile = cur.profileName.ifBlank { event.profileName }
                sessionScope.launch {
                    reloadSessionSnapshotAndTranscript(
                        machineId = cur.machineId,
                        profileName = targetProfile,
                        sessionId = targetSid,
                    )
                }
            }
        }
    }

    private suspend fun failOutboxSubmission(
        entity: PendingSubmissionEntity,
        decodedAttachments: List<CanonicalAttachment>,
        errorMessage: String,
    ) = failOutboxSubmission(
        entity = entity,
        decodedAttachments = decodedAttachments,
        notice = HubNotice.error(errorMessage),
    )

    private suspend fun failOutboxSubmission(
        entity: PendingSubmissionEntity,
        decodedAttachments: List<CanonicalAttachment>,
        notice: HubNotice,
    ) {
        outboxRetryCounts.remove(entity.submissionId)
        pendingSubmissionDao.markFailedNonAdmitted(entity.submissionId)
        restoredFailedSubmissionIds.add(entity.submissionId)
        val draftKey = SessionDraftKey(entity.machineId, entity.profileName, entity.sessionId)
        workingState.update { state ->
            val isOpenSession = state.matchesSession(
                machineId = entity.machineId,
                activeSessionId = entity.sessionId,
                storedSessionId = entity.sessionId,
            )
            val baseDraft = if (isOpenSession) state.draftText else draftsBySession[draftKey].orEmpty()
            val restoredDraft = if (baseDraft.isBlank()) {
                entity.text
            } else {
                "${entity.text}\n$baseDraft"
            }
            draftsBySession[draftKey] = restoredDraft
            val restoredAttachments = (attachmentsBySession[draftKey].orEmpty() + restoredDraftAttachments(decodedAttachments))
                .take(MAX_DRAFT_ATTACHMENTS)
            if (restoredAttachments.isNotEmpty()) {
                attachmentsBySession[draftKey] = restoredAttachments
            }
            if (!isOpenSession) {
                state.copy(
                    notice = HubNotice.error(
                        message = "A queued prompt for another chat could not be sent and was returned to that chat's draft.",
                    ),
                )
            } else {
                state.copy(
                    draftText = restoredDraft,
                    draftAttachments = restoredAttachments,
                    notice = notice,
                )
            }
        }
    }

    private suspend fun restoreFailedSubmissionsForSession(
        machineId: String,
        profileName: String,
        sessionId: String,
    ) {
        val failedRows = pendingSubmissionDao.listByStatusForSession(
            machineId = machineId,
            profileName = profileName,
            sessionId = sessionId,
            status = PendingSubmissionStatus.FAILED_NON_ADMITTED,
        ).filter { it.submissionId !in restoredFailedSubmissionIds }
        if (failedRows.isEmpty()) return

        val draftKey = SessionDraftKey(machineId, profileName, sessionId)
        val decodedTexts = mutableListOf<String>()
        val decodedDraftAttachments = mutableListOf<DraftImageAttachment>()
        for (row in failedRows) {
            restoredFailedSubmissionIds.add(row.submissionId)
            val text = row.text.trim()
            if (text.isNotEmpty()) {
                decodedTexts += text
            }
            val parsedAttachments = runCatching {
                HyloJson.decodeFromString(
                    ListSerializer(CanonicalAttachment.serializer()),
                    row.attachmentPathsJson,
                )
            }.getOrDefault(emptyList())
            decodedDraftAttachments += restoredDraftAttachments(parsedAttachments)
        }
        val combinedFailedText = decodedTexts.joinToString("\n")
        if (combinedFailedText.isBlank() && decodedDraftAttachments.isEmpty()) return

        workingState.update { state ->
            val isOpenSession = state.matchesSession(
                machineId = machineId,
                activeSessionId = sessionId,
                storedSessionId = sessionId,
            )
            val baseDraft = if (isOpenSession) state.draftText else draftsBySession[draftKey].orEmpty()
            val mergedDraft = when {
                combinedFailedText.isBlank() -> baseDraft
                baseDraft.isBlank() -> combinedFailedText
                else -> "$combinedFailedText\n$baseDraft"
            }
            if (mergedDraft.isNotEmpty()) {
                draftsBySession[draftKey] = mergedDraft
            }
            val baseAttachments = if (isOpenSession) state.draftAttachments else attachmentsBySession[draftKey].orEmpty()
            val mergedAttachments = (baseAttachments + decodedDraftAttachments).take(MAX_DRAFT_ATTACHMENTS)
            if (mergedAttachments.isNotEmpty()) {
                attachmentsBySession[draftKey] = mergedAttachments
            }
            if (!isOpenSession) {
                state
            } else {
                state.copy(
                    draftText = mergedDraft,
                    draftAttachments = mergedAttachments,
                    notice = HubNotice.info("Restored unsent message to composer"),
                )
            }
        }
    }

    private fun ActiveThreadWorkingState.matchesSession(
        machineId: String,
        activeSessionId: String?,
        storedSessionId: String? = null,
    ): Boolean {
        if (this.machineId != machineId) return false
        val matchesActive = !activeSessionId.isNullOrBlank() && this.activeSessionId == activeSessionId
        val matchesStored = !storedSessionId.isNullOrBlank() &&
            (this.storedSessionId == storedSessionId || this.activeSessionId == storedSessionId)
        return matchesActive || matchesStored
    }

    private suspend fun hydrateCachedTranscriptIfAvailable(
        machineId: String,
        profileName: String,
        sessionId: String,
    ) {
        val cacheDao = sessionTranscriptCacheDao ?: return
        val accessedAtEpochMs = clockMs()
        val cachedEntry = try {
            withContext(ioDispatcher) {
                cacheDao.getAndTouch(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    accessedAtEpochMs = accessedAtEpochMs,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        } ?: return
        val mappedPage = withContext(defaultDispatcher) {
            transcriptWorkObserverForTesting?.invoke(
                "hydrate.decodeRows",
                Thread.currentThread().name,
            )
            val cachedRows = cachedEntry.decodeRows()
            if (cachedRows.isEmpty()) return@withContext null
            transcriptWorkObserverForTesting?.invoke(
                "hydrate.normalizeChronologicalOrder",
                Thread.currentThread().name,
            )
            val normalizedRows = normalizeChronologicalOrder(cachedRows)
            transcriptWorkObserverForTesting?.invoke(
                "hydrate.mapStoredRowsToTimelineWithRanges",
                Thread.currentThread().name,
            )
            mapStoredRowsToTimelineWithRanges(normalizedRows, keyPrefix = "cache")
        } ?: return
        if (mappedPage.items.isEmpty()) return

        workingState.update { cur ->
            if (
                cur.machineId != machineId ||
                cur.activeSessionId != sessionId ||
                cur.timeline.isNotEmpty()
            ) {
                return@update cur
            }
            val keptKeys = mappedPage.items.mapTo(HashSet()) { it.itemKey }
            timelineRowRangesByKey.keys.retainAll(keptKeys)
            mappedPage.rowIdRangesByKey.forEach { (key, range) ->
                if (key in keptKeys) timelineRowRangesByKey[key] = range
            }
            genUiLivingBoardRegistry.retainOccurrences(
                sessionId = sessionId,
                activeOccurrenceKeys = boardOccurrenceCache.resolveKeys(mappedPage.items),
            )
            val cachedTitle = cachedEntry.sessionTitle
            val resolvedTitle = if (cur.sessionTitle == "New chat" && !cachedTitle.isNullOrBlank()) {
                SessionTitleGenerator.sanitizeTitle(cachedTitle).ifBlank { cur.sessionTitle }
            } else {
                cur.sessionTitle
            }
            val resolvedModel = cur.modelLabel.ifBlank { cachedEntry.modelLabel.orEmpty() }
            cur.copy(
                sessionTitle = resolvedTitle,
                modelLabel = resolvedModel,
                isLoadingTranscript = false,
                isShowingCachedTranscript = true,
                cachedTranscriptUpdatedAtEpochMs = cachedEntry.cachedAtEpochMs,
                transcriptLoadError = null,
                timeline = mappedPage.items,
            )
        }
    }

    private fun launchPersistTranscriptCache(
        machineId: String,
        profileName: String,
        sessionId: String,
        rows: List<StoredTranscriptRow>,
        nextCursor: String?,
        sessionTitle: String?,
        modelLabel: String?,
    ) {
        val cacheDao = sessionTranscriptCacheDao ?: return
        val nowMs = clockMs()
        val rowsSnapshot = rows.toList()
        val key = SessionTranscriptCacheKey(
            machineId = machineId,
            profileName = profileName,
            sessionId = sessionId,
        )
        val previousJob = transcriptCacheWriteJobs[key]
        previousJob?.cancel()
        val writeScope = draftPersistScope ?: viewModelScope
        val job = writeScope.launch(context = defaultDispatcher, start = CoroutineStart.LAZY) {
            try {
                previousJob?.join()
                if (rowsSnapshot.isEmpty()) {
                    withContext(ioDispatcher) {
                        cacheDao.deleteSession(
                            machineId = machineId,
                            profileName = profileName,
                            sessionId = sessionId,
                        )
                    }
                } else {
                    transcriptWorkObserverForTesting?.invoke(
                        "persist.fromRows",
                        Thread.currentThread().name,
                    )
                    val entry = SessionTranscriptCacheEntity.fromRows(
                        machineId = machineId,
                        profileName = profileName,
                        sessionId = sessionId,
                        rows = rowsSnapshot,
                        nextCursor = nextCursor,
                        sessionTitle = sessionTitle,
                        modelLabel = modelLabel,
                        cachedAtEpochMs = nowMs,
                        lastAccessedAtEpochMs = nowMs,
                    )
                    withContext(ioDispatcher) {
                        cacheDao.upsertAndEvict(entry = entry)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Best-effort cache persistence; never disrupt active session state.
            }
        }
        transcriptCacheWriteJobs[key] = job
        job.invokeOnCompletion {
            transcriptCacheWriteJobs.remove(key, job)
        }
        job.start()
    }

    private fun mapTranscriptLoadErrorMessage(error: Throwable): String {
        if (gatewaySessionEngine.connectionState.value !is ConnectionStatus.Connected) {
            return "You're offline. Connect to your gateway and tap Retry to load this conversation."
        }
        return GatewayErrorMapper.map(
            throwable = error,
            fallbackMessage = "Couldn't load this conversation from the gateway. Tap Retry to try again.",
        ).message
    }

    private suspend fun reloadSessionSnapshotAndTranscript(
        machineId: String,
        profileName: String,
        sessionId: String,
        isAutoResume: Boolean = false,
    ) {
        var resolvedRuntimeId = sessionId
        var resolvedStoredId = sessionId
        var resumeRpcFailed = false
        var transcriptRpcFailed = false

        try {
            val snapshot = gatewaySessionEngine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
                machineId = machineId,
                method = GatewayMethods.SESSION_RESUME,
                params = CanonicalResumeParams(
                    sessionId = sessionId,
                    profile = profileName,
                    omitMessages = true,
                ),
            )
            resolvedRuntimeId = snapshot.sessionId.ifBlank { sessionId }
            resolvedStoredId = snapshot.storedSessionId.ifBlank { resolvedRuntimeId }
            applySnapshotMetadata(snapshot)
            if (
                (resolvedRuntimeId != sessionId || resolvedStoredId != sessionId) &&
                workingState.value.draftText.isEmpty() &&
                workingState.value.draftAttachments.isEmpty()
            ) {
                hydratePersistedDraftAsync(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = resolvedStoredId,
                    alternateSessionId = resolvedRuntimeId,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
            resumeRpcFailed = true
        } catch (_: Throwable) {
            // Offline or stored-only session: still attempt session.transcript if connected.
        }

        try {
            val transcript = gatewaySessionEngine.sendRpc<StoredTranscriptParams, StoredTranscriptResult>(
                machineId = machineId,
                method = GatewayMethods.SESSION_TRANSCRIPT,
                params = StoredTranscriptParams(
                    sessionId = resolvedStoredId,
                    profile = profileName,
                    order = "latest",
                    limit = DEFAULT_TRANSCRIPT_LIMIT,
                ),
            )
            val (normalizedRows, mappedPage) = withContext(defaultDispatcher) {
                transcriptWorkObserverForTesting?.invoke(
                    "reload.normalizeChronologicalOrder",
                    Thread.currentThread().name,
                )
                val normalized = normalizeChronologicalOrder(transcript.rows)
                transcriptWorkObserverForTesting?.invoke(
                    "reload.mapStoredRowsToTimelineWithRanges",
                    Thread.currentThread().name,
                )
                val mapped = mapStoredRowsToTimelineWithRanges(normalized, keyPrefix = "tr")
                normalized to mapped
            }

            var titleToCache: String? = null
            var modelToCache: String? = null
            workingState.update { cur ->
                if (cur.machineId != machineId || (cur.activeSessionId != sessionId && cur.activeSessionId != resolvedRuntimeId)) {
                    return@update cur
                }
                titleToCache = cur.sessionTitle.takeIf { it.isNotBlank() && it != "New chat" }
                modelToCache = cur.modelLabel.takeIf { it.isNotBlank() }
                val isSessionRunning = transcript.running ?: cur.isRunning
                val recentAdmittedSubIds = sessionSyncCoordinator.recentAdmittedSubmissionIdsForSession(
                    machineId = machineId,
                    activeSessionId = resolvedRuntimeId,
                    storedSessionId = resolvedStoredId,
                    nowEpochMs = clockMs(),
                )
                var mergedTimeline = mergeTranscriptWithUnpersistedTail(
                    mappedItems = mappedPage.items,
                    currentTimeline = cur.timeline,
                    isSessionRunning = isSessionRunning,
                    recentAdmittedSubmissionIds = recentAdmittedSubIds,
                )
                val mappedSubIds = mergedTimeline
                    .mapNotNull { (it as? TimelineItem.UserMessage)?.submissionId }
                    .toSet()
                val mappedRowIds = mergedTimeline
                    .mapNotNull { (it as? TimelineItem.UserMessage)?.rowId }
                    .toSet()
                val pendingFromCoordinator = sessionSyncCoordinator.findPendingPromptForSession(
                    machineId = machineId,
                    activeSessionId = resolvedRuntimeId,
                    storedSessionId = resolvedStoredId,
                    excludeSubmissionIds = mappedSubIds,
                    excludeRowIds = mappedRowIds,
                    includeRecentAdmitted = isSessionRunning || recentAdmittedSubIds.isNotEmpty(),
                    nowEpochMs = clockMs(),
                )
                if (pendingFromCoordinator != null) {
                    val lastUser = mergedTimeline.lastOrNull { it is TimelineItem.UserMessage } as? TimelineItem.UserMessage
                    val alreadyAtTail = lastUser != null && (
                        (pendingFromCoordinator.userRowId != null && lastUser.rowId == pendingFromCoordinator.userRowId) ||
                            lastUser.text.trim() == pendingFromCoordinator.text.trim()
                        )
                    if (!alreadyAtTail) {
                        mergedTimeline = insertOrMergeAdmittedUserMessage(
                            timeline = mergedTimeline,
                            candidate = TimelineItem.UserMessage(
                                itemKey = mergedTimeline.uniqueItemKey("user_${pendingFromCoordinator.submissionId}"),
                                text = pendingFromCoordinator.text,
                                attachments = pendingFromCoordinator.attachments,
                                rowId = pendingFromCoordinator.userRowId,
                                submissionId = pendingFromCoordinator.submissionId,
                            ),
                        )
                    }
                    appliedSubmissionIds.add(pendingFromCoordinator.submissionId)
                }
                val keptKeys = mergedTimeline.mapTo(HashSet()) { it.itemKey }
                timelineRowRangesByKey.keys.retainAll(keptKeys)
                mappedPage.rowIdRangesByKey.forEach { (key, range) ->
                    if (key in keptKeys) timelineRowRangesByKey[key] = range
                }
                genUiLivingBoardRegistry.retainOccurrences(
                    sessionId = resolvedRuntimeId,
                    activeOccurrenceKeys = boardOccurrenceCache.resolveKeys(mergedTimeline),
                )
                cur.copy(
                    activeSessionId = resolvedRuntimeId,
                    storedSessionId = resolvedStoredId,
                    isLoadingTranscript = false,
                    isShowingCachedTranscript = false,
                    cachedTranscriptUpdatedAtEpochMs = null,
                    transcriptLoadError = null,
                    isRunning = transcript.running ?: cur.isRunning,
                    timeline = mergedTimeline,
                    nextTranscriptCursor = transcript.nextCursor?.takeIf { it.isNotBlank() },
                )
            }

            launchPersistTranscriptCache(
                machineId = machineId,
                profileName = profileName,
                sessionId = resolvedStoredId,
                rows = normalizedRows,
                nextCursor = transcript.nextCursor,
                sessionTitle = titleToCache,
                modelLabel = modelToCache,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
            transcriptRpcFailed = true
            if (isAutoResume && resumeRpcFailed) {
                launchPersistTranscriptCache(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    rows = emptyList(),
                    nextCursor = null,
                    sessionTitle = null,
                    modelLabel = null,
                )
                closeAutoResumedSessionSilently(machineId, profileName, sessionId)
                return
            }
            val errorMessage = mapTranscriptLoadErrorMessage(rpcEx)
            workingState.update { cur ->
                if (cur.machineId == machineId && (cur.activeSessionId == sessionId || cur.activeSessionId == resolvedRuntimeId)) {
                    if (cur.timeline.isNotEmpty()) {
                        cur.copy(
                            isLoadingTranscript = false,
                            transcriptLoadError = null,
                        )
                    } else {
                        cur.copy(
                            isLoadingTranscript = false,
                            isShowingCachedTranscript = false,
                            cachedTranscriptUpdatedAtEpochMs = null,
                            transcriptLoadError = errorMessage,
                        )
                    }
                } else {
                    cur
                }
            }
        } catch (error: Throwable) {
            val errorMessage = mapTranscriptLoadErrorMessage(error)
            workingState.update { cur ->
                if (cur.machineId == machineId && (cur.activeSessionId == sessionId || cur.activeSessionId == resolvedRuntimeId)) {
                    if (cur.timeline.isNotEmpty()) {
                        cur.copy(
                            isLoadingTranscript = false,
                            transcriptLoadError = null,
                        )
                    } else {
                        cur.copy(
                            isLoadingTranscript = false,
                            isShowingCachedTranscript = false,
                            cachedTranscriptUpdatedAtEpochMs = null,
                            transcriptLoadError = errorMessage,
                        )
                    }
                } else {
                    cur
                }
            }
        }
    }

    private fun closeAutoResumedSessionSilently(
        machineId: String,
        profileName: String,
        sessionId: String,
    ) {
        draftPersistJob?.cancel()
        viewModelScope.launch {
            preferencesRepository?.clearLastActiveSession(machineId)
        }
        workingState.update { cur ->
            if (cur.machineId == machineId && cur.activeSessionId == sessionId) {
                ActiveThreadWorkingState(
                    machineId = machineId,
                    profileName = profileName,
                )
            } else {
                cur
            }
        }
    }

    private fun applySnapshotMetadata(snapshot: CanonicalSnapshot) {
        var resolvedTitleToPersist: Triple<String, String?, String?>? = null
        var resolvedProjectToPersist: Pair<Pair<String, String>, Pair<String?, String?>>? = null
        var profileForPersist = MachineEntity.DEFAULT_PROFILE_NAME
        var machineForPersist = ""

        workingState.update { cur ->
            val matches = cur.activeSessionId == snapshot.sessionId ||
                cur.activeSessionId == snapshot.storedSessionId ||
                cur.storedSessionId == snapshot.storedSessionId
            if (!matches) return@update cur

            val resolvedRuntimeId = snapshot.sessionId.ifBlank { cur.activeSessionId.orEmpty() }
            val resolvedStoredId = snapshot.storedSessionId.ifBlank { resolvedRuntimeId }
            val snapshotSanitizedTitle = snapshot.info.title?.let(SessionTitleGenerator::sanitizeTitle).orEmpty()
            val hasValidSnapshotTitle = snapshotSanitizedTitle.isNotEmpty() &&
                !SessionTitleGenerator.isUntitledSessionTitle(snapshotSanitizedTitle, resolvedRuntimeId, resolvedStoredId)
            val manualLockedTitle = manualRenameTitlesBySession[resolvedStoredId]
                ?: manualRenameTitlesBySession[resolvedRuntimeId]
            val resolvedTitle = when {
                manualLockedTitle != null -> manualLockedTitle
                hasValidSnapshotTitle -> snapshotSanitizedTitle
                else -> cur.sessionTitle
            }
            if (hasValidSnapshotTitle && manualLockedTitle == null) {
                machineForPersist = cur.machineId
                profileForPersist = cur.profileName
                resolvedTitleToPersist = Triple(snapshotSanitizedTitle, resolvedRuntimeId, resolvedStoredId)
            }
            val resolvedModel = snapshot.info.model?.takeIf { it.isNotBlank() } ?: cur.modelLabel
            val resolvedProvider = snapshot.info.provider?.takeIf { it.isNotBlank() } ?: cur.activeProviderSlug
            val resolvedEffort = snapshot.info.reasoningEffort?.let { ReasoningEffortLadder.normalizeForDisplay(it) }
                ?: cur.reasoningEffort
            val resolvedWireEffort = snapshot.info.reasoningEffortWire?.let { ReasoningEffortLadder.normalizeForDisplay(it) }
                ?: cur.reasoningEffortWire
            val resolvedUsage = snapshot.info.usage?.toContextUsageSummary(
                contextLengthOverride = snapshot.info.contextLength,
                modelOverride = resolvedModel,
            ) ?: cur.usageSummary.copy(
                contextMaxTokens = snapshot.info.contextLength ?: cur.usageSummary.contextMaxTokens,
                model = resolvedModel,
            )
            val resolvedCwd = snapshot.info.cwd?.takeIf { it.isNotBlank() } ?: cur.sessionCwd
            val resolvedProject = snapshot.info.project
                ?.let { it.name.ifBlank { it.slug } }
                ?.takeIf { it.isNotBlank() }
                ?: cur.sessionProjectName
            snapshot.info.project?.let { projectRef ->
                val pId = projectRef.id.ifBlank { projectRef.slug }.ifBlank { projectRef.name }.trim()
                val pName = projectRef.name.ifBlank { projectRef.slug }.ifBlank { projectRef.id }.trim()
                if (pId.isNotEmpty() && pName.isNotEmpty()) {
                    machineForPersist = cur.machineId
                    profileForPersist = cur.profileName
                    resolvedProjectToPersist = (pId to pName) to (resolvedRuntimeId to resolvedStoredId)
                }
            }

            cur.copy(
                activeSessionId = resolvedRuntimeId,
                storedSessionId = resolvedStoredId,
                sessionTitle = resolvedTitle,
                modelLabel = resolvedModel,
                activeProviderSlug = resolvedProvider,
                reasoningEffort = resolvedEffort,
                reasoningEffortWire = resolvedWireEffort,
                isRunning = snapshot.running,
                authorityEpoch = snapshot.authorityEpoch,
                sessionRevision = snapshot.revision,
                executionGeneration = snapshot.executionGeneration,
                queueHeld = snapshot.queueHeld,
                pendingAdmissions = filterDisplayableQueuedAdmissions(
                    rawPending = snapshot.pending,
                    isSessionRunning = snapshot.running,
                    queueHeld = snapshot.queueHeld,
                ),
                optimisticTurnAdmissionIds = emptySet(),
                usageSummary = resolvedUsage,
                sessionCwd = resolvedCwd,
                sessionProjectName = resolvedProject,
            )
        }
        resolvedTitleToPersist?.let { (title, runtimeSid, storedSid) ->
            persistSessionTitleToRoom(
                machineId = machineForPersist,
                profileName = profileForPersist,
                activeSessionId = runtimeSid,
                storedSessionId = storedSid,
                title = title,
            )
            val curAfter = workingState.value
            val sidForResume = storedSid?.takeIf { it.isNotBlank() } ?: runtimeSid
            if (!sidForResume.isNullOrBlank() && machineForPersist.isNotBlank()) {
                recordLastActiveSession(
                    machineId = machineForPersist,
                    profileName = profileForPersist,
                    sessionId = sidForResume,
                    title = title,
                    model = curAfter.modelLabel,
                )
            }
        }
        resolvedProjectToPersist?.let { (projectPair, idPair) ->
            persistSessionProjectToRoom(
                machineId = machineForPersist,
                profileName = profileForPersist,
                activeSessionId = idPair.first,
                storedSessionId = idPair.second,
                projectId = projectPair.first,
                projectName = projectPair.second,
            )
        }
    }

    private fun resolveTimelineSubmissionIds(timeline: List<TimelineItem>): Set<String> {
        val prevTimeline = lastSubmissionIdsTimelineRef
        if (timeline === prevTimeline) return lastTimelineSubmissionIds
        if (prevTimeline != null &&
            prevTimeline.sharesPrefixWith(timeline) &&
            prevTimeline.lastOrNull() !is TimelineItem.UserMessage &&
            timeline.lastOrNull() !is TimelineItem.UserMessage
        ) {
            lastSubmissionIdsTimelineRef = timeline
            return lastTimelineSubmissionIds
        }
        submissionIdsComputeCount.incrementAndGet()
        val computed = timeline
            .mapNotNull { (it as? TimelineItem.UserMessage)?.submissionId }
            .toSet()
        lastSubmissionIdsTimelineRef = timeline
        lastTimelineSubmissionIds = computed
        return computed
    }

    private fun resolveStarredMessageIds(sessionFavorites: List<StarredMessageRecord>): Set<String> {
        if (sessionFavorites === lastSessionFavoritesRef) return lastStarredMessageIds
        starredIdsComputeCount.incrementAndGet()
        val computed = sessionFavorites.mapTo(HashSet()) { it.messageId }
        lastSessionFavoritesRef = sessionFavorites
        lastStarredMessageIds = computed
        return computed
    }

    private fun enqueueOrHandleIncomingEventEnvelope(envelope: GatewayEventEnvelope) {
        val evt = envelope.event
        val isBatchableEvent = (evt is GatewayEvent.MessageDelta && evt.payload.text != null) ||
            evt is GatewayEvent.ReasoningDelta ||
            evt is GatewayEvent.ThinkingDelta

        if (!isBatchableEvent || !envelope.admissionId.isNullOrBlank()) {
            flushPendingDeltas()
            handleIncomingEventEnvelope(envelope)
            return
        }

        val cur = workingState.value
        val activeSid = cur.activeSessionId ?: return
        val envSid = envelope.sessionId
        val matchesActive = !envSid.isNullOrBlank() &&
            (envSid == activeSid || envSid == cur.storedSessionId)
        if (!matchesActive) return

        val kind: DeltaKind
        val turnId: String?
        val segment: Int?
        val text: String
        when (evt) {
            is GatewayEvent.MessageDelta -> {
                kind = DeltaKind.PROSE
                turnId = evt.payload.turnId?.takeIf { it.isNotBlank() }
                segment = evt.payload.segment
                text = evt.payload.text!!
            }
            is GatewayEvent.ReasoningDelta -> {
                kind = DeltaKind.REASONING
                turnId = null
                segment = null
                text = evt.payload.text
            }
            is GatewayEvent.ThinkingDelta -> {
                kind = DeltaKind.REASONING
                turnId = null
                segment = null
                text = evt.payload.text
            }
        }

        var needsFlushBeforeAppend = false
        synchronized(deltaBatchLock) {
            val existing = pendingDeltaBatch
            if (existing != null &&
                (
                    existing.sessionId != activeSid ||
                        (turnId != null && existing.activeTurnId != null && existing.activeTurnId != turnId)
                    )
            ) {
                needsFlushBeforeAppend = true
            }
        }
        if (needsFlushBeforeAppend) {
            flushPendingDeltas()
        }

        var shouldFlushImmediately = false
        var shouldScheduleTimer = false
        synchronized(deltaBatchLock) {
            val batch = pendingDeltaBatch ?: PendingDeltaBatch(activeSid).also { pendingDeltaBatch = it }
            val key = DeltaBufferKey(kind = kind, turnId = turnId, segment = segment)
            val sb = batch.buffers.getOrPut(key) { StringBuilder() }
            sb.append(text)
            if (text.isNotEmpty()) {
                batch.hasContent = true
            }
            batch.lastDeltaWasReasoning = (kind == DeltaKind.REASONING)
            if (turnId != null) {
                batch.activeTurnId = turnId
            }
            envelope.authorityEpoch?.let { batch.authorityEpoch = it }
            envelope.executionGeneration?.let { batch.executionGeneration = it }

            if (deltaBatchIntervalMs <= 0L) {
                shouldFlushImmediately = true
            } else if (deltaFlushJob == null || deltaFlushJob?.isActive != true) {
                shouldScheduleTimer = true
                deltaFlushJob = viewModelScope.launch(defaultDispatcher) {
                    delay(deltaBatchIntervalMs)
                    flushPendingDeltas(cancelScheduledJob = false)
                }
            }
        }

        if (shouldFlushImmediately && !shouldScheduleTimer) {
            flushPendingDeltas()
        }
    }

    internal fun flushPendingDeltas(cancelScheduledJob: Boolean = true) {
        val batch: PendingDeltaBatch?
        val jobToCancel: Job?
        synchronized(deltaBatchLock) {
            batch = pendingDeltaBatch
            pendingDeltaBatch = null
            jobToCancel = deltaFlushJob
            deltaFlushJob = null
        }
        if (cancelScheduledJob) {
            jobToCancel?.cancel()
        }
        if (batch == null || batch.buffers.isEmpty()) return

        val cur = workingState.value
        if (cur.activeSessionId != batch.sessionId) return

        deltaFlushCount.incrementAndGet()
        workingState.update { state ->
            if (state.activeSessionId != batch.sessionId) return@update state
            val nextAuthority = batch.authorityEpoch ?: state.authorityEpoch
            val nextGen = batch.executionGeneration ?: state.executionGeneration
            val preferredTurnId = batch.activeTurnId
            val updatedState = state.copy(
                authorityEpoch = nextAuthority,
                executionGeneration = nextGen,
            ).updateActiveStreamingTurn(preferredTurnId = preferredTurnId) { turn ->
                var currentTurn = turn
                var reasoningBuilder: StringBuilder? = null
                for ((key, sb) in batch.buffers) {
                    val chunk = sb.toString()
                    when (key.kind) {
                        DeltaKind.PROSE -> {
                            val segIdx = key.segment ?: currentTurn.currentProseSegmentIndex()
                            currentTurn = currentTurn.appendProseDelta(segmentIndex = segIdx, delta = chunk)
                        }
                        DeltaKind.REASONING -> {
                            if (chunk.isNotEmpty()) {
                                val rb = reasoningBuilder ?: StringBuilder(currentTurn.reasoning.length + chunk.length)
                                    .append(currentTurn.reasoning)
                                    .also { reasoningBuilder = it }
                                rb.append(chunk)
                            }
                        }
                    }
                }
                val nextReasoning = reasoningBuilder?.toString() ?: currentTurn.reasoning
                currentTurn.copy(
                    reasoning = nextReasoning,
                    isReasoningStreaming = batch.lastDeltaWasReasoning,
                )
            }
            updatedState.copy(
                isRunning = true,
                waitingStartedAtMs = if (batch.hasContent) null else state.waitingStartedAtMs,
                waitElapsedSeconds = if (batch.hasContent) null else state.waitElapsedSeconds,
                isTurnStalled = if (batch.hasContent) false else state.isTurnStalled,
            )
        }

        val afterEventState = workingState.value
        if (afterEventState.waitingStartedAtMs != null && afterEventState.isRunning) {
            startWaitTimerIfNeeded()
        } else if (waitTimerJob?.isActive == true &&
            (afterEventState.waitingStartedAtMs == null || !afterEventState.isRunning)
        ) {
            waitTimerJob?.cancel()
            waitTimerJob = null
        }
    }

    private fun handleIncomingEventEnvelope(envelope: GatewayEventEnvelope) {
        val cur = workingState.value
        val evt = envelope.event
        if (evt is GatewayEvent.CronChanged) {
            val snapshotState = uiState.value
            if (
                snapshotState.isCanonicalTeammateThread &&
                snapshotState.machineId.isNotBlank() &&
                snapshotState.profileName.isNotBlank() &&
                gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected
            ) {
                viewModelScope.launch {
                    refreshRoutineDeliveries(
                        machineId = snapshotState.machineId,
                        profileName = snapshotState.profileName,
                    )
                }
            }
            return
        }
        val activeSid = cur.activeSessionId ?: return
        val envSid = envelope.sessionId
        val payloadSessionIds = when (evt) {
            is GatewayEvent.SessionTitle -> evt.payload.candidateSessionIds()
            else -> emptySet()
        }
        val matchesActive = if (!envSid.isNullOrBlank()) {
            envSid == activeSid ||
                envSid == cur.storedSessionId ||
                activeSid in payloadSessionIds ||
                (!cur.storedSessionId.isNullOrBlank() && cur.storedSessionId in payloadSessionIds)
        } else {
            activeSid in payloadSessionIds ||
                (!cur.storedSessionId.isNullOrBlank() && cur.storedSessionId in payloadSessionIds) ||
                evt is GatewayEvent.BtwComplete ||
                evt is GatewayEvent.BackgroundComplete
        }
        if (!matchesActive) return

        val admittedId = envelope.admissionId
        workingState.update { state ->
            val nextAuthority = envelope.authorityEpoch ?: state.authorityEpoch
            val nextGen = envelope.executionGeneration ?: state.executionGeneration
            val matchedQueued = if (!admittedId.isNullOrBlank()) {
                state.pendingAdmissions.firstOrNull { it.admissionId == admittedId }
            } else {
                null
            }
            val nextAdmissions = if (!admittedId.isNullOrBlank()) {
                state.pendingAdmissions.filterNot { it.admissionId == admittedId }
            } else {
                state.pendingAdmissions
            }

            val baseUpdated = state.copy(
                authorityEpoch = nextAuthority,
                executionGeneration = nextGen,
                pendingAdmissions = nextAdmissions,
            )

            reduceSessionEvent(
                state = baseUpdated,
                envelope = envelope,
                promotedAdmission = matchedQueued,
            )
        }

        if (!admittedId.isNullOrBlank() && cur.machineId.isNotBlank()) {
            viewModelScope.launch {
                pendingSubmissionDao.deleteByAdmissionId(cur.machineId, activeSid, admittedId)
            }
        }

        val updatedState = workingState.value
        val eventTitle = extractTitleFromIncomingEvent(
            event = evt,
            activeSessionId = updatedState.activeSessionId,
            storedSessionId = updatedState.storedSessionId,
        )
        if (eventTitle != null) {
            autoTitleJob?.cancel()
            updatedState.activeSessionId?.takeIf { it.isNotBlank() }?.let { manualRenameTitlesBySession.remove(it) }
            updatedState.storedSessionId?.takeIf { it.isNotBlank() }?.let { manualRenameTitlesBySession.remove(it) }
            val resolvedProfile = (evt as? GatewayEvent.SessionTitle)?.payload?.profile
                ?.takeIf { it.isNotBlank() }
                ?: updatedState.profileName
            persistSessionTitleToRoom(
                machineId = updatedState.machineId,
                profileName = resolvedProfile,
                activeSessionId = updatedState.activeSessionId,
                storedSessionId = updatedState.storedSessionId,
                title = eventTitle,
            )
        }

        val afterEventState = workingState.value
        if (afterEventState.waitingStartedAtMs != null && afterEventState.isRunning) {
            startWaitTimerIfNeeded()
        } else if (waitTimerJob?.isActive == true &&
            (afterEventState.waitingStartedAtMs == null || !afterEventState.isRunning)
        ) {
            waitTimerJob?.cancel()
            waitTimerJob = null
        }

        if (evt is GatewayEvent.MessageComplete) {
            maybeScheduleAutoSessionTitle(machineId = updatedState.machineId)
            var deferredToApply: PendingDeferredSwitch? = null
            val targetMachineId = updatedState.machineId
            val targetProfile = updatedState.profileName
            val targetSid = updatedState.activeSessionId
            workingState.update { state ->
                val queued = state.pendingDeferredSwitch
                if (queued == null || !queued.hasAny || state.activeSessionId != targetSid) {
                    state
                } else {
                    deferredToApply = queued
                    state.copy(pendingDeferredSwitch = null)
                }
            }
            val queued = deferredToApply
            if (queued != null && !targetSid.isNullOrBlank() && targetMachineId.isNotBlank()) {
                sessionScope.launch {
                    queued.modelId?.trim()?.takeIf { it.isNotEmpty() }?.let { nextModel ->
                        executeSessionModelSwitch(
                            machineId = targetMachineId,
                            profileName = targetProfile,
                            sessionId = targetSid,
                            trimmedModel = nextModel,
                            providerSlug = queued.providerSlug,
                            confirmToken = null,
                        )
                    }
                    if (queued.hasReasoningOverride) {
                        executeReasoningEffortSwitch(
                            machineId = targetMachineId,
                            profileName = targetProfile,
                            sessionId = targetSid,
                            wireEffort = queued.reasoningEffort,
                        )
                    }
                }
            }
        }
    }

    private fun reduceSessionEvent(
        state: ActiveThreadWorkingState,
        envelope: GatewayEventEnvelope,
        promotedAdmission: CanonicalPendingAdmission? = null,
    ): ActiveThreadWorkingState {
        return when (val event = envelope.event) {
            is GatewayEvent.MessageStart -> {
                val existingSubIds = state.timeline
                    .mapNotNull { (it as? TimelineItem.UserMessage)?.submissionId }
                    .toSet()
                val existingRowIds = state.timeline
                    .mapNotNull { (it as? TimelineItem.UserMessage)?.rowId }
                    .toSet()
                val excludedSubIds = existingSubIds + synchronized(appliedSubmissionIds) { appliedSubmissionIds.toSet() }
                val matchingInFlight = if (promotedAdmission == null) {
                    sessionSyncCoordinator.findPendingPromptForSession(
                        machineId = state.machineId,
                        activeSessionId = state.activeSessionId,
                        storedSessionId = state.storedSessionId,
                        excludeSubmissionIds = excludedSubIds,
                        excludeRowIds = existingRowIds,
                        nowEpochMs = clockMs(),
                    )
                } else {
                    null
                }
                val fallbackQueued = if (
                    promotedAdmission == null &&
                    event.payload.displayText.isNullOrBlank() &&
                    matchingInFlight == null &&
                    state.pendingAdmissions.isNotEmpty() &&
                    state.timeline.lastOrNull() !is TimelineItem.UserMessage
                ) {
                    state.pendingAdmissions.first()
                } else {
                    null
                }

                val startPromptText = promotedAdmission?.text?.takeIf { it.isNotBlank() }
                    ?: event.payload.displayText?.takeIf { it.isNotBlank() }
                    ?: matchingInFlight?.text?.takeIf { it.isNotBlank() }
                    ?: fallbackQueued?.text?.takeIf { it.isNotBlank() }
                val startAttachments = matchingInFlight?.attachments.orEmpty()
                val tailMessage = when (val last = state.timeline.lastOrNull()) {
                    is TimelineItem.UserMessage -> last
                    is TimelineItem.AssistantTurn -> if (last.isTurnStreaming) {
                        state.timeline.getOrNull(state.timeline.lastIndex - 1) as? TimelineItem.UserMessage
                    } else {
                        null
                    }
                    else -> null
                }
                val isDistinctInFlightSubmission = matchingInFlight != null &&
                    tailMessage?.submissionId != null &&
                    tailMessage.submissionId != matchingInFlight.submissionId
                val alreadyHasStartPrompt = (
                    matchingInFlight != null && matchingInFlight.submissionId in existingSubIds
                    ) || (
                    !isDistinctInFlightSubmission &&
                        !startPromptText.isNullOrBlank() &&
                        tailMessage?.text?.trim() == startPromptText.trim()
                    )

                val timelineWithPromotedUser = if (
                    (!startPromptText.isNullOrBlank() || startAttachments.isNotEmpty()) &&
                    !alreadyHasStartPrompt
                ) {
                    matchingInFlight?.submissionId?.let { appliedSubmissionIds.add(it) }
                    val userCandidate = TimelineItem.UserMessage(
                        itemKey = if (matchingInFlight != null) {
                            state.timeline.uniqueItemKey("user_${matchingInFlight.submissionId}")
                        } else {
                            state.timeline.uniqueItemKey("user_start_${envelope.seq ?: syntheticIdCounter.incrementAndGet()}")
                        },
                        text = startPromptText.orEmpty(),
                        attachments = startAttachments,
                        rowId = matchingInFlight?.userRowId,
                        submissionId = matchingInFlight?.submissionId,
                    )
                    val lastItem = state.timeline.lastOrNull()
                    if (lastItem is TimelineItem.AssistantTurn && lastItem.isTurnStreaming) {
                        state.timeline.dropLast(1) + userCandidate + lastItem
                    } else {
                        state.timeline + userCandidate
                    }
                } else {
                    matchingInFlight?.submissionId?.let { appliedSubmissionIds.add(it) }
                    state.timeline
                }

                val cleanedAdmissions = when {
                    fallbackQueued != null -> state.pendingAdmissions.drop(1)
                    promotedAdmission == null &&
                        matchingInFlight == null &&
                        event.payload.displayText.isNullOrBlank() &&
                        state.pendingAdmissions.firstOrNull()?.text?.isBlank() == true &&
                        tailMessage?.attachments?.isNotEmpty() == true -> {
                        state.pendingAdmissions.drop(1)
                    }
                    promotedAdmission == null &&
                        !event.payload.displayText.isNullOrBlank() &&
                        state.pendingAdmissions.isNotEmpty() -> {
                        val displayTrimmed = event.payload.displayText!!.trim()
                        val matchIdx = state.pendingAdmissions.indexOfFirst { it.text.trim() == displayTrimmed }
                        if (matchIdx >= 0) {
                            state.pendingAdmissions.filterIndexed { i, _ -> i != matchIdx }
                        } else {
                            state.pendingAdmissions
                        }
                    }
                    else -> state.pendingAdmissions
                }

                val turnId = event.payload.turnId?.takeIf { it.isNotBlank() }
                    ?: "live_turn_${envelope.seq ?: syntheticIdCounter.incrementAndGet()}"
                val settledPrior = timelineWithPromotedUser.settleStreamingTurns(exceptTurnId = turnId)
                val hasMatchingTurn = settledPrior.any {
                    it is TimelineItem.AssistantTurn && it.isTurnStreaming && it.turnId == turnId
                } || settledPrior.lastOrNull().let {
                    it is TimelineItem.AssistantTurn && it.turnId == turnId
                }
                val nextTimeline = if (hasMatchingTurn) {
                    settledPrior
                } else {
                    settledPrior + TimelineItem.AssistantTurn(
                        itemKey = settledPrior.uniqueItemKey("turn_$turnId"),
                        turnId = turnId,
                        isTurnStreaming = true,
                    )
                }
                val nextOptimisticIds = state.optimisticTurnAdmissionIds.let { ids ->
                    val envAdm = envelope.admissionId
                    when {
                        !envAdm.isNullOrBlank() -> ids - envAdm
                        matchingInFlight != null || promotedAdmission != null || ids.size <= 1 -> emptySet()
                        else -> ids
                    }
                }
                val startWaiting = !hasStreamingOutput(nextTimeline)
                state.copy(
                    isRunning = true,
                    waitingStartedAtMs = if (startWaiting) state.waitingStartedAtMs ?: clockMs() else null,
                    waitElapsedSeconds = if (startWaiting) state.waitElapsedSeconds ?: 0 else null,
                    isTurnStalled = if (startWaiting) state.isTurnStalled else false,
                    statusCaption = null,
                    pendingAdmissions = cleanedAdmissions,
                    optimisticTurnAdmissionIds = nextOptimisticIds,
                    timeline = nextTimeline,
                )
            }

            is GatewayEvent.MessageDelta -> {
                val payload = event.payload
                val targetTurnId = payload.turnId?.takeIf { it.isNotBlank() }
                val hasContent = !payload.text.isNullOrEmpty()
                state.updateActiveStreamingTurn(preferredTurnId = targetTurnId) { turn ->
                    val segIdx = payload.segment ?: turn.currentProseSegmentIndex()
                    if (payload.text == null) {
                        turn.sealProseSegment(segIdx)
                    } else {
                        turn.appendProseDelta(segmentIndex = segIdx, delta = payload.text!!).copy(
                            isReasoningStreaming = false,
                        )
                    }
                }.copy(
                    isRunning = true,
                    waitingStartedAtMs = if (hasContent) null else state.waitingStartedAtMs,
                    waitElapsedSeconds = if (hasContent) null else state.waitElapsedSeconds,
                    isTurnStalled = if (hasContent) false else state.isTurnStalled,
                )
            }

            is GatewayEvent.MessageInterim -> {
                val payload = event.payload
                val targetTurnId = payload.turnId?.takeIf { it.isNotBlank() }
                val hasContent = payload.text.isNotEmpty()
                state.updateActiveStreamingTurn(preferredTurnId = targetTurnId) { turn ->
                    val segIdx = payload.segment ?: turn.currentProseSegmentIndex()
                    val updated = if (!payload.alreadyStreamed && payload.text.isNotEmpty()) {
                        turn.appendProseDelta(segmentIndex = segIdx, delta = payload.text)
                    } else {
                        turn
                    }
                    updated.sealProseSegment(segIdx).copy(isReasoningStreaming = false)
                }.copy(
                    isRunning = true,
                    waitingStartedAtMs = if (hasContent) null else state.waitingStartedAtMs,
                    waitElapsedSeconds = if (hasContent) null else state.waitElapsedSeconds,
                    isTurnStalled = if (hasContent) false else state.isTurnStalled,
                )
            }

            is GatewayEvent.ReasoningDelta -> {
                val hasContent = event.payload.text.isNotEmpty()
                state.updateActiveStreamingTurn { turn ->
                    turn.copy(
                        reasoning = turn.reasoning + event.payload.text,
                        isReasoningStreaming = true,
                    )
                }.copy(
                    isRunning = true,
                    waitingStartedAtMs = if (hasContent) null else state.waitingStartedAtMs,
                    waitElapsedSeconds = if (hasContent) null else state.waitElapsedSeconds,
                    isTurnStalled = if (hasContent) false else state.isTurnStalled,
                )
            }

            is GatewayEvent.ThinkingDelta -> {
                val hasContent = event.payload.text.isNotEmpty()
                state.updateActiveStreamingTurn { turn ->
                    turn.copy(
                        reasoning = turn.reasoning + event.payload.text,
                        isReasoningStreaming = true,
                    )
                }.copy(
                    isRunning = true,
                    waitingStartedAtMs = if (hasContent) null else state.waitingStartedAtMs,
                    waitElapsedSeconds = if (hasContent) null else state.waitElapsedSeconds,
                    isTurnStalled = if (hasContent) false else state.isTurnStalled,
                )
            }

            is GatewayEvent.ReasoningAvailable -> {
                state.updateActiveStreamingTurn { turn ->
                    val nextReasoning = if (event.payload.text.isNotBlank()) {
                        event.payload.text
                    } else {
                        turn.reasoning
                    }
                    turn.copy(
                        reasoning = nextReasoning,
                        isReasoningStreaming = false,
                    )
                }
            }

            is GatewayEvent.ToolGenerating -> {
                val toolName = event.payload.name.ifBlank { "tool" }
                state.updateActiveStreamingTurn { turn ->
                    turn.sealTrailingProse().upsertToolInTrailingGroup(
                        candidate = ToolCallItem(
                            id = "gen_$toolName",
                            name = toolName,
                            status = ToolExecutionStatus.GENERATING,
                            startedAtMs = System.currentTimeMillis(),
                        ),
                        matchGeneratingByName = true,
                    ).copy(isReasoningStreaming = false)
                }.copy(
                    isRunning = true,
                    waitingStartedAtMs = null,
                    waitElapsedSeconds = null,
                    isTurnStalled = false,
                )
            }

            is GatewayEvent.ToolStart -> {
                val p = event.payload
                val pingMeta = parseAgentPingMeta(
                    toolName = p.name,
                    args = p.args,
                    argsText = p.argsText,
                )
                val delegateMeta = parseDelegateTaskMeta(
                    toolName = p.name,
                    args = p.args,
                    argsText = p.argsText,
                )
                val argSummary = p.preview?.takeIf { it.isNotBlank() }
                    ?: pingMeta?.question?.takeIf { it.isNotBlank() }
                    ?: delegateMeta?.tasks?.firstOrNull()?.goal?.takeIf { it.isNotBlank() }
                    ?: summarizeToolArgs(p.args, p.argsText)
                val resolvedId = p.toolId.ifBlank { "tool_${syntheticIdCounter.incrementAndGet()}" }
                state.updateActiveStreamingTurn { turn ->
                    turn.sealTrailingProse().upsertToolInTrailingGroup(
                        candidate = ToolCallItem(
                            id = resolvedId,
                            name = p.name.ifBlank { "tool" },
                            argSummary = argSummary,
                            status = ToolExecutionStatus.RUNNING,
                            pingMeta = pingMeta,
                            startedAtMs = System.currentTimeMillis(),
                            inputText = formatToolInputText(p.args, p.argsText),
                            delegateMeta = delegateMeta,
                        ),
                        matchGeneratingByName = true,
                    ).copy(isReasoningStreaming = false)
                }.copy(
                    isRunning = true,
                    waitingStartedAtMs = null,
                    waitElapsedSeconds = null,
                    isTurnStalled = false,
                )
            }

            is GatewayEvent.ToolProgress -> {
                val p = event.payload
                state.updateActiveStreamingTurn { turn ->
                    turn.updateMatchingTool(toolId = p.toolId, toolName = p.name) { existing ->
                        existing.copy(
                            progressPercent = p.percent ?: existing.progressPercent,
                            outputPreview = p.message?.takeIf { it.isNotBlank() } ?: existing.outputPreview,
                        )
                    }
                }.copy(
                    waitingStartedAtMs = null,
                    waitElapsedSeconds = null,
                    isTurnStalled = false,
                )
            }

            is GatewayEvent.ToolComplete -> {
                val p = event.payload
                val isPing = isAgentPingToolName(p.name)
                val summaryText = if (isPing) {
                    extractAgentPingReply(
                        result = p.result,
                        resultText = p.resultText,
                        summary = p.summary,
                    )
                } else {
                    p.summary?.takeIf { it.isNotBlank() }
                        ?: p.resultText?.takeIf { it.isNotBlank() }
                        ?: summarizeJsonResult(p.result)
                }
                val failed = isToolErrorResult(p.result)
                val memoryNote = if (failed) null else detectMemoryOrSkillUpdate(toolName = p.name)
                val completedPingMeta = parseAgentPingMeta(
                    toolName = p.name,
                    args = p.args,
                    argsText = null,
                    result = p.result,
                )
                val completedDelegateMeta = parseDelegateTaskMeta(
                    toolName = p.name,
                    args = p.args,
                    argsText = null,
                    result = p.result,
                    resultText = p.resultText,
                )
                state.updateActiveStreamingTurn { turn ->
                    val updatedTurn = turn.updateMatchingTool(toolId = p.toolId, toolName = p.name) { existing ->
                        val previewText = summaryText ?: existing.outputPreview
                        val truncated = isLiveToolOutputTruncated(
                            result = p.result,
                            outputPreview = previewText,
                        )
                        existing.copy(
                            status = if (failed) ToolExecutionStatus.FAILED else ToolExecutionStatus.COMPLETED,
                            durationSeconds = p.durationSeconds ?: existing.durationSeconds,
                            outputPreview = previewText,
                            pingMeta = mergeAgentPingMeta(existing.pingMeta, completedPingMeta),
                            inputText = existing.inputText ?: formatToolInputText(p.args, null),
                            inlineDiff = p.inlineDiff?.takeIf { it.isNotBlank() } ?: existing.inlineDiff,
                            delegateMeta = mergeDelegateTaskMeta(existing.delegateMeta, completedDelegateMeta),
                            outputTruncated = existing.outputTruncated || truncated,
                        )
                    }
                    updatedTurn.copy(
                        memoryUpdateNote = mergeMemoryUpdateNote(updatedTurn.memoryUpdateNote, memoryNote),
                    )
                }
            }

            is GatewayEvent.PluginCard -> {
                val parsedBoard = GenUiDirectiveParser.parsePluginCard(event)
                if (parsedBoard != null) {
                    state.updateActiveStreamingTurn { turn ->
                        turn.appendPluginBoardIfAbsent(parsedBoard.blockId)
                    }
                } else {
                    state
                }
            }

            is GatewayEvent.MessageComplete -> {
                val p = event.payload
                p.persistedTurn?.submissionId?.takeIf { it.isNotBlank() }?.let { settledSubId ->
                    viewModelScope.launch {
                        pendingSubmissionDao.deleteById(settledSubId)
                    }
                }

                val updatedUsage = p.usage?.toContextUsageSummary(
                    contextLengthOverride = state.usageSummary.contextMaxTokens,
                    modelOverride = state.modelLabel,
                ) ?: state.usageSummary

                val targetIdxInitial = state.timeline.indexOfLast {
                    it is TimelineItem.AssistantTurn && it.isTurnStreaming
                }.takeIf { it >= 0 } ?: state.timeline.lastIndex.takeIf {
                    it >= 0 && state.timeline[it] is TimelineItem.AssistantTurn
                } ?: -1
                val baseState = if (targetIdxInitial < 0 && (p.text.isNotBlank() || !p.error.isNullOrBlank())) {
                    state.updateActiveStreamingTurn { it }
                } else {
                    state
                }
                val targetIdx = if (targetIdxInitial >= 0) targetIdxInitial else baseState.timeline.lastIndex

                val nextTimeline = baseState.timeline.mapIndexed { idx, item ->
                    if (idx == targetIdx && item is TimelineItem.AssistantTurn) {
                        var settled = item.settleStreamingTurn()
                        val existingProse = settled.concatenatedProse()
                        if (p.text.isNotBlank()) {
                            if (existingProse.isBlank() || p.responseTransformed == true) {
                                settled = settled.replaceOrAppendFinalProse(
                                    finalText = p.text,
                                    replaceExisting = p.responseTransformed == true || existingProse.isBlank(),
                                )
                            } else {
                                // Reconcile any ::blocks{id="..."} directives in final text not yet seen in deltas
                                val streamedIds = GenUiDirectiveParser.parse(existingProse, isStreaming = false)
                                    .filterIsInstance<MessageSegment.GenUiBoard>()
                                    .map { it.blockId }
                                    .toSet()
                                val finalIds = GenUiDirectiveParser.parse(p.text, isStreaming = false)
                                    .filterIsInstance<MessageSegment.GenUiBoard>()
                                    .map { it.blockId }
                                for (bid in finalIds) {
                                    if (bid !in streamedIds) {
                                        settled = settled.appendPluginBoardIfAbsent(bid)
                                    }
                                }
                            }
                        }
                        if (settled.reasoning.isBlank() && !p.reasoning.isNullOrBlank()) {
                            settled = settled.copy(reasoning = p.reasoning!!)
                        }
                        val errText = p.error?.takeIf { it.isNotBlank() }
                            ?: p.failureReason?.takeIf { it.isNotBlank() }
                        if (errText != null) {
                            settled = settled.copy(turnError = errText)
                        }
                        settled
                    } else if (item is TimelineItem.AssistantTurn && item.isTurnStreaming) {
                        item.settleStreamingTurn()
                    } else {
                        item
                    }
                }

                baseState.copy(
                    isRunning = false,
                    waitingStartedAtMs = null,
                    waitElapsedSeconds = null,
                    isTurnStalled = false,
                    usageSummary = updatedUsage,
                    statusCaption = null,
                    pendingAdmissions = filterDisplayableQueuedAdmissions(
                        rawPending = baseState.pendingAdmissions,
                        isSessionRunning = false,
                        queueHeld = baseState.queueHeld,
                    ),
                    optimisticTurnAdmissionIds = emptySet(),
                    timeline = nextTimeline,
                )
            }

            is GatewayEvent.SessionTitle -> {
                val sanitized = SessionTitleGenerator.sanitizeTitle(event.payload.title)
                if (sanitized.isNotEmpty() &&
                    !SessionTitleGenerator.isUntitledSessionTitle(sanitized, state.activeSessionId, state.storedSessionId)
                ) {
                    state.copy(sessionTitle = sanitized)
                } else {
                    state
                }
            }

            is GatewayEvent.SessionUsage -> {
                val p = event.payload
                val nextModel = p.model?.takeIf { it.isNotBlank() } ?: state.modelLabel
                val usedCtx = p.contextTokens ?: p.usage?.contextUsed ?: p.lastPromptTokens
                val maxCtx = p.contextLength ?: p.configContextLength ?: p.usage?.contextMax ?: state.usageSummary.contextMaxTokens
                val pct = p.usage?.contextPercent ?: if (usedCtx != null && maxCtx != null && maxCtx > 0L) {
                    ((usedCtx * 100L) / maxCtx).toInt().coerceIn(0, 100)
                } else {
                    state.usageSummary.contextPercent
                }
                val mergedFallbacks = p.fallbackModel?.trim()?.takeIf { it.isNotEmpty() }?.let { fm ->
                    val existing = state.fallbackCandidates
                    if (existing.any { it.modelId.equals(fm, ignoreCase = true) }) {
                        existing
                    } else {
                        listOf(FallbackModelCandidate(modelId = fm)) + existing
                    }
                } ?: state.fallbackCandidates
                state.copy(
                    modelLabel = nextModel,
                    fallbackCandidates = mergedFallbacks,
                    usageSummary = ContextUsageSummary(
                        contextPercent = pct,
                        contextUsedTokens = usedCtx ?: state.usageSummary.contextUsedTokens,
                        contextMaxTokens = maxCtx,
                        promptTokens = p.promptTokens ?: p.inputTokens ?: p.usage?.prompt ?: state.usageSummary.promptTokens,
                        completionTokens = p.completionTokens ?: p.outputTokens ?: p.usage?.completion ?: state.usageSummary.completionTokens,
                        model = nextModel,
                    ),
                )
            }

            is GatewayEvent.StatusUpdate -> {
                val memoryNote = detectMemoryOrSkillUpdate(
                    toolName = null,
                    eventKind = event.payload.kind,
                )
                val timelineWithNote = attachMemoryNoteToLatestTurn(state.timeline, memoryNote)
                val nextTimeline = if (event.payload.kind.contains("compact", ignoreCase = true)) {
                    timelineWithNote + TimelineItem.CompactionDivider(
                        itemKey = timelineWithNote.uniqueItemKey("compact"),
                    )
                } else {
                    timelineWithNote
                }
                state.copy(
                    statusCaption = event.payload.text.takeIf { it.isNotBlank() },
                    timeline = nextTimeline,
                )
            }

            is GatewayEvent.Error -> {
                state.copy(
                    isRunning = false,
                    waitingStartedAtMs = null,
                    waitElapsedSeconds = null,
                    isTurnStalled = false,
                    pendingDeferredSwitch = null,
                    optimisticTurnAdmissionIds = emptySet(),
                    notice = GatewayErrorMapper.mapRawErrorMessage(
                        raw = event.payload.message,
                        fallbackMessage = "Gateway error",
                        recoveryAction = HubRecoveryAction.RECONNECT,
                    ),
                )
            }

            is GatewayEvent.Notice -> {
                state.copy(
                    statusCaption = event.payload.message.takeIf { it.isNotBlank() },
                )
            }

            is GatewayEvent.BtwComplete -> {
                val p = event.payload
                val markdown = buildString {
                    append("### Side note (/btw)\n")
                    if (!p.question.isNullOrBlank()) {
                        append("> ${p.question}\n\n")
                    }
                    append(p.text.trim())
                }
                val itemKey = state.timeline.uniqueItemKey(
                    "btw_${p.taskId.ifBlank { syntheticIdCounter.incrementAndGet().toString() }}",
                )
                state.copy(
                    timeline = state.timeline + TimelineItem.AssistantTurn(
                        itemKey = itemKey,
                        turnId = itemKey,
                        parts = listOf(
                            AssistantTurnPart.ProseSegment(
                                partId = "${itemKey}_prose",
                                segmentIndex = 0,
                                rawText = markdown,
                                isSealed = true,
                            ),
                        ),
                    ),
                    statusCaption = null,
                    notice = HubNotice.info("Side answer ready"),
                )
            }

            is GatewayEvent.BackgroundComplete -> {
                val p = event.payload
                val itemKey = state.timeline.uniqueItemKey(
                    "bg_${p.taskId.ifBlank { syntheticIdCounter.incrementAndGet().toString() }}",
                )
                state.copy(
                    timeline = state.timeline + TimelineItem.AssistantTurn(
                        itemKey = itemKey,
                        turnId = itemKey,
                        parts = listOf(
                            AssistantTurnPart.ProseSegment(
                                partId = "${itemKey}_prose",
                                segmentIndex = 0,
                                rawText = "### Background task\n${p.text.trim()}",
                                isSealed = true,
                            ),
                        ),
                    ),
                    statusCaption = null,
                    notice = HubNotice.info("Background task finished"),
                )
            }

            is GatewayEvent.SubagentActivity -> {
                val p = event.payload
                val sid = p.subagentId?.takeIf { it.isNotBlank() }
                    ?: p.childSessionId?.takeIf { it.isNotBlank() }
                    ?: p.delegationId?.takeIf { it.isNotBlank() }?.let { "${it}_${p.taskIndex}" }
                if (sid == null) {
                    state
                } else {
                    val derivedStatus = p.status?.takeIf { it.isNotBlank() } ?: when (event.kind) {
                        GatewayEvent.EVENT_SUBAGENT_COMPLETE -> "completed"
                        GatewayEvent.EVENT_SUBAGENT_SPAWN_REQUESTED -> "queued"
                        else -> "running"
                    }
                    val existingIdx = state.activeSubagents.indexOfFirst { it.subagentId == sid }
                    val prev = state.activeSubagents.getOrNull(existingIdx)
                    val updated = SubagentSnapshot(
                        subagentId = sid,
                        parentId = p.parentId ?: prev?.parentId,
                        depth = p.depth ?: prev?.depth,
                        goal = p.goal.takeIf { it.isNotBlank() } ?: prev?.goal,
                        delegationId = p.delegationId ?: prev?.delegationId,
                        model = p.model ?: prev?.model,
                        startedAt = prev?.startedAt ?: (System.currentTimeMillis() / 1000.0),
                        status = derivedStatus,
                        toolCount = p.toolCount ?: prev?.toolCount,
                        lastTool = p.toolName?.takeIf { it.isNotBlank() }
                            ?: p.text?.takeIf { it.isNotBlank() }
                            ?: p.summary?.takeIf { it.isNotBlank() }
                            ?: prev?.lastTool,
                        acceptingSteer = prev?.acceptingSteer,
                        childSessionId = p.childSessionId ?: prev?.childSessionId,
                        ownerAgentSessionId = prev?.ownerAgentSessionId ?: state.activeSessionId,
                    )
                    val nextList = if (existingIdx >= 0) {
                        state.activeSubagents.toMutableList().apply { set(existingIdx, updated) }
                    } else {
                        state.activeSubagents + updated
                    }
                    state.copy(activeSubagents = nextList)
                }
            }

            is GatewayEvent.Unknown -> {
                reduceUnknownSessionEvent(state, event)
            }

            else -> state
        }
    }

    private fun reduceUnknownSessionEvent(
        state: ActiveThreadWorkingState,
        event: GatewayEvent.Unknown,
    ): ActiveThreadWorkingState {
        val obj = event.rawPayload as? JsonObject ?: return state
        val nextRev = (obj["revision"] as? JsonPrimitive)?.longOrNull ?: state.sessionRevision
        val nextGen = (obj["execution_generation"] as? JsonPrimitive)?.longOrNull ?: state.executionGeneration
        val eventEffort = (obj["reasoning_effort"] as? JsonPrimitive)?.contentOrNull
            ?: (obj["effort"] as? JsonPrimitive)?.contentOrNull
        val eventEffortWire = (obj["reasoning_effort_wire"] as? JsonPrimitive)?.contentOrNull
        return when (event.name) {
            "session.updated" -> {
                val status = (obj["status"] as? JsonPrimitive)?.contentOrNull
                val model = (obj["model"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                val provider = (obj["provider"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                when (status) {
                    "confirmation_required" -> {
                        val confirmToken = (obj["confirm"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        val targetModel = (obj["target_model"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                            ?: ((obj["payload"] as? JsonObject)?.get("model") as? JsonPrimitive)?.contentOrNull
                            ?: state.modelLabel
                        val targetProvider = (obj["target_provider"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                            ?: ((obj["payload"] as? JsonObject)?.get("provider") as? JsonPrimitive)?.contentOrNull
                        val promptMsg = (obj["confirm_message"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                            ?: "Switch this chat to $targetModel?"
                        val committedModel = (obj["committed_model"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                            ?: state.modelLabel
                        val committedProvider = (obj["committed_provider"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                            ?: state.activeProviderSlug
                        state.copy(
                            sessionRevision = nextRev,
                            executionGeneration = nextGen,
                            modelLabel = committedModel,
                            activeProviderSlug = committedProvider,
                            usageSummary = state.usageSummary.copy(model = committedModel),
                            pendingExpensiveModelConfirmation = PendingModelSwitchConfirmation(
                                modelId = targetModel,
                                providerSlug = targetProvider,
                                message = promptMsg,
                                confirmToken = confirmToken,
                            ),
                        )
                    }

                    "refused" -> {
                        val reason = (obj["reason"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        val revertedModel = model ?: state.modelLabel
                        state.copy(
                            sessionRevision = nextRev,
                            executionGeneration = nextGen,
                            modelLabel = revertedModel,
                            activeProviderSlug = provider ?: state.activeProviderSlug,
                            usageSummary = state.usageSummary.copy(model = revertedModel),
                            notice = reason?.let { HubNotice.error("Model switch refused: $it") } ?: state.notice,
                        )
                    }

                    else -> {
                        val nextModel = model ?: state.modelLabel
                        val eventTitle = extractTitleFromJsonPayload(obj, state.activeSessionId, state.storedSessionId)
                        state.copy(
                            sessionRevision = nextRev,
                            executionGeneration = nextGen,
                            sessionTitle = eventTitle ?: state.sessionTitle,
                            modelLabel = nextModel,
                            activeProviderSlug = provider ?: state.activeProviderSlug,
                            reasoningEffort = eventEffort?.let { ReasoningEffortLadder.normalizeForDisplay(it) }
                                ?: state.reasoningEffort,
                            reasoningEffortWire = eventEffortWire?.let { ReasoningEffortLadder.normalizeForDisplay(it) }
                                ?: state.reasoningEffortWire,
                            usageSummary = state.usageSummary.copy(model = nextModel),
                        )
                    }
                }
            }

            "session.info" -> {
                val model = (obj["model"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                val provider = (obj["provider"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                val nextModel = model ?: state.modelLabel
                val eventTitle = extractTitleFromJsonPayload(obj, state.activeSessionId, state.storedSessionId)
                val nextQueueHeld = if ("queue_held" in obj) {
                    (obj["queue_held"] as? JsonPrimitive)?.booleanOrNull
                } else {
                    state.queueHeld
                }
                val serverRunning = (obj["running"] as? JsonPrimitive)?.booleanOrNull
                val decodedPending = (obj["pending"] as? JsonArray)?.let { pendingEl ->
                    runCatching {
                        HyloJson.decodeFromJsonElement(
                            ListSerializer(CanonicalPendingAdmission.serializer()),
                            pendingEl,
                        )
                    }.getOrNull()
                }
                val nextOptimisticIds = if (nextQueueHeld == true) {
                    emptySet()
                } else if (decodedPending != null) {
                    val stillBootingQueuedIds = decodedPending
                        .asSequence()
                        .filter { it.status == "queued" }
                        .map { it.admissionId }
                        .toSet()
                    state.optimisticTurnAdmissionIds intersect stillBootingQueuedIds
                } else {
                    state.optimisticTurnAdmissionIds
                }
                val hasBootingOptimistic = nextQueueHeld != true &&
                    nextOptimisticIds.isNotEmpty() &&
                    decodedPending != null &&
                    decodedPending.any { it.status == "queued" && it.admissionId in nextOptimisticIds }
                val nextRunning = when {
                    serverRunning == true -> true
                    serverRunning == false && hasBootingOptimistic -> true
                    serverRunning == false -> false
                    else -> state.isRunning
                }
                val nextPending = if (decodedPending != null) {
                    filterDisplayableQueuedAdmissions(
                        rawPending = decodedPending,
                        isSessionRunning = serverRunning == true,
                        queueHeld = nextQueueHeld,
                        optimisticTurnAdmissionIds = nextOptimisticIds,
                    )
                } else {
                    state.pendingAdmissions
                }
                state.copy(
                    sessionRevision = nextRev,
                    executionGeneration = nextGen,
                    sessionTitle = eventTitle ?: state.sessionTitle,
                    modelLabel = nextModel,
                    activeProviderSlug = provider ?: state.activeProviderSlug,
                    reasoningEffort = eventEffort?.let { ReasoningEffortLadder.normalizeForDisplay(it) }
                        ?: state.reasoningEffort,
                    reasoningEffortWire = eventEffortWire?.let { ReasoningEffortLadder.normalizeForDisplay(it) }
                        ?: state.reasoningEffortWire,
                    usageSummary = state.usageSummary.copy(model = nextModel),
                    isRunning = nextRunning,
                    queueHeld = nextQueueHeld,
                    pendingAdmissions = nextPending,
                    optimisticTurnAdmissionIds = nextOptimisticIds,
                )
            }

            else -> {
                val toolName = (obj["tool"] as? JsonPrimitive)?.contentOrNull
                    ?: (obj["name"] as? JsonPrimitive)?.contentOrNull
                val memoryNote = detectMemoryOrSkillUpdate(
                    toolName = toolName,
                    eventKind = event.name,
                )
                if (memoryNote != null) {
                    state.copy(timeline = attachMemoryNoteToLatestTurn(state.timeline, memoryNote))
                } else {
                    state
                }
            }
        }
    }

    private fun List<TimelineItem>.settleStreamingTurns(
        exceptTurnId: String? = null,
    ): List<TimelineItem> = map { item ->
        if (item is TimelineItem.AssistantTurn && item.isTurnStreaming && item.turnId != exceptTurnId) {
            item.settleStreamingTurn()
        } else {
            item
        }
    }

    private fun List<TimelineItem>.uniqueItemKey(baseKey: String): String {
        var candidate = baseKey
        while (any { it.itemKey == candidate }) {
            candidate = "${baseKey}_${syntheticIdCounter.incrementAndGet()}"
        }
        return candidate
    }

    private fun ActiveThreadWorkingState.updateActiveStreamingTurn(
        preferredTurnId: String? = null,
        transform: (TimelineItem.AssistantTurn) -> TimelineItem.AssistantTurn,
    ): ActiveThreadWorkingState {
        val matchIdx = when {
            preferredTurnId != null -> {
                timeline.indexOfLast {
                    it is TimelineItem.AssistantTurn && it.isTurnStreaming && it.turnId == preferredTurnId
                }.takeIf { it >= 0 }
                    ?: timeline.indexOfLast { it is TimelineItem.AssistantTurn && it.isTurnStreaming }.takeIf { it >= 0 }
                    ?: timeline.lastIndex.takeIf { idx ->
                        val tail = timeline.getOrNull(idx)
                        tail is TimelineItem.AssistantTurn && tail.turnId == preferredTurnId
                    }
                    ?: -1
            }
            else -> timeline.indexOfLast { it is TimelineItem.AssistantTurn && it.isTurnStreaming }
        }
        return if (matchIdx >= 0) {
            val matched = timeline[matchIdx] as TimelineItem.AssistantTurn
            val updated = transform(matched)
            val nextTimeline = if (matchIdx == timeline.lastIndex) {
                timeline.replaceTail(updated)
            } else {
                timelineCopyCount.incrementAndGet()
                timeline.mapIndexed { idx, item ->
                    if (idx == matchIdx) updated else item
                }
            }
            copy(timeline = nextTimeline)
        } else {
            val turnId = preferredTurnId ?: "live_turn_${syntheticIdCounter.incrementAndGet()}"
            val created = transform(
                TimelineItem.AssistantTurn(
                    itemKey = timeline.uniqueItemKey("turn_$turnId"),
                    turnId = turnId,
                    isTurnStreaming = true,
                ),
            )
            timelineCopyCount.incrementAndGet()
            copy(timeline = timeline + created)
        }
    }

    private fun canonicalDraftSessionId(
        activeSessionId: String?,
        storedSessionId: String?,
    ): String? = storedSessionId?.takeIf { it.isNotBlank() }
        ?: activeSessionId?.takeIf { it.isNotBlank() }

    private fun persistCurrentDraft() {
        flushCurrentDraft()
    }

    fun flushCurrentDraft() {
        val cur = workingState.value
        if (cur.isHydratingDraft && cur.draftText.isEmpty() && cur.draftAttachments.isEmpty()) {
            return
        }
        draftPersistJob?.cancel()
        val persistSid = canonicalDraftSessionId(cur.activeSessionId, cur.storedSessionId) ?: return
        if (cur.machineId.isBlank()) return
        val activeSid = cur.activeSessionId
        val keys = buildSet {
            add(SessionDraftKey(cur.machineId, cur.profileName, persistSid))
            if (!activeSid.isNullOrBlank()) {
                add(SessionDraftKey(cur.machineId, cur.profileName, activeSid))
            }
        }
        keys.forEach { key ->
            if (cur.draftText.isNotEmpty()) {
                draftsBySession[key] = cur.draftText
            } else {
                draftsBySession.remove(key)
            }
            if (cur.draftAttachments.isNotEmpty()) {
                attachmentsBySession[key] = cur.draftAttachments
            } else {
                attachmentsBySession.remove(key)
            }
        }
        persistDraftNow(
            machineId = cur.machineId,
            profileName = cur.profileName,
            sessionId = persistSid,
            text = cur.draftText,
            attachments = cur.draftAttachments,
        )
    }

    private fun schedulePersistedDraftSave(
        machineId: String,
        profileName: String,
        sessionId: String,
        text: String,
        attachments: List<DraftImageAttachment>,
    ) {
        val repo = chatDraftsRepository ?: return
        if (machineId.isBlank() || sessionId.isBlank()) return
        draftPersistJob?.cancel()
        draftPersistJob = viewModelScope.launch {
            if (draftDebounceMs > 0L) delay(draftDebounceMs)
            repo.saveDraft(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                text = text,
                attachments = toPersistedAttachments(attachments),
                updatedAtEpochMs = clockMs(),
            )
        }
    }

    private fun persistDraftNow(
        machineId: String,
        profileName: String,
        sessionId: String,
        text: String,
        attachments: List<DraftImageAttachment>,
    ) {
        val repo = chatDraftsRepository ?: return
        if (machineId.isBlank() || sessionId.isBlank()) return
        val persistedAttachments = toPersistedAttachments(attachments)
        (draftPersistScope ?: viewModelScope).launch {
            withContext(NonCancellable) {
                repo.saveDraft(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    text = text,
                    attachments = persistedAttachments,
                    updatedAtEpochMs = clockMs(),
                )
            }
        }
    }

    private fun hydratePersistedDraftAsync(
        machineId: String,
        profileName: String,
        sessionId: String,
        alternateSessionId: String?,
        pendingAppendedText: String? = null,
    ) {
        val repo = chatDraftsRepository ?: return
        sessionScope.launch {
            try {
                val saved = repo.getDraft(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    alternateSessionId = alternateSessionId,
                )
                if (saved == null) {
                    if (!pendingAppendedText.isNullOrBlank()) {
                        persistCurrentDraft()
                    }
                    return@launch
                }
                val restoredAttachments = fromPersistedAttachments(saved.attachments)
                if (saved.text.isEmpty() && restoredAttachments.isEmpty()) {
                    if (!pendingAppendedText.isNullOrBlank()) {
                        persistCurrentDraft()
                    }
                    return@launch
                }
                var restored = false
                var mergedWithAppended = false
                workingState.update { state ->
                    val sameSession = state.machineId == machineId &&
                        state.profileName == profileName &&
                        (state.activeSessionId == sessionId ||
                            state.storedSessionId == sessionId ||
                            (!alternateSessionId.isNullOrBlank() &&
                                (state.activeSessionId == alternateSessionId ||
                                    state.storedSessionId == alternateSessionId)))
                    if (!sameSession) return@update state
                    if (pendingAppendedText == null) {
                        if (state.draftText.isNotEmpty() || state.draftAttachments.isNotEmpty()) {
                            return@update state
                        }
                        restored = true
                        val primaryKey = SessionDraftKey(machineId, profileName, sessionId)
                        if (saved.text.isNotEmpty()) draftsBySession[primaryKey] = saved.text
                        if (restoredAttachments.isNotEmpty()) attachmentsBySession[primaryKey] = restoredAttachments
                        state.activeSessionId?.takeIf { it.isNotBlank() && it != sessionId }?.let { activeSid ->
                            val activeKey = SessionDraftKey(machineId, profileName, activeSid)
                            if (saved.text.isNotEmpty()) draftsBySession[activeKey] = saved.text
                            if (restoredAttachments.isNotEmpty()) attachmentsBySession[activeKey] = restoredAttachments
                        }
                        state.copy(
                            draftText = saved.text,
                            draftAttachments = restoredAttachments,
                            isHydratingDraft = false,
                        )
                    } else {
                        val canMergeText = state.draftText == pendingAppendedText || state.draftText.isEmpty()
                        val mergedText = if (canMergeText && saved.text.isNotEmpty()) {
                            mergeAppendedDraftText(saved.text, state.draftText)
                        } else {
                            state.draftText
                        }
                        val mergedAttachments = if (state.draftAttachments.isEmpty()) {
                            restoredAttachments
                        } else {
                            state.draftAttachments
                        }
                        mergedWithAppended = true
                        val primaryKey = SessionDraftKey(machineId, profileName, sessionId)
                        if (mergedText.isNotEmpty()) draftsBySession[primaryKey] = mergedText
                        if (mergedAttachments.isNotEmpty()) attachmentsBySession[primaryKey] = mergedAttachments
                        state.activeSessionId?.takeIf { it.isNotBlank() && it != sessionId }?.let { activeSid ->
                            val activeKey = SessionDraftKey(machineId, profileName, activeSid)
                            if (mergedText.isNotEmpty()) draftsBySession[activeKey] = mergedText
                            if (mergedAttachments.isNotEmpty()) attachmentsBySession[activeKey] = mergedAttachments
                        }
                        state.copy(
                            draftText = mergedText,
                            draftAttachments = mergedAttachments,
                            isHydratingDraft = false,
                        )
                    }
                }
                if (restored) {
                    draftPersistJob?.cancel()
                } else if (mergedWithAppended) {
                    persistCurrentDraft()
                }
            } finally {
                workingState.update { state ->
                    val sameSession = state.machineId == machineId &&
                        state.profileName == profileName &&
                        (state.activeSessionId == sessionId ||
                            state.storedSessionId == sessionId ||
                            (!alternateSessionId.isNullOrBlank() &&
                                (state.activeSessionId == alternateSessionId ||
                                    state.storedSessionId == alternateSessionId)))
                    if (sameSession && state.isHydratingDraft) {
                        state.copy(isHydratingDraft = false)
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun recordLastActiveSession(
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        model: String,
    ) {
        val repo = preferencesRepository ?: return
        if (machineId.isBlank() || sessionId.isBlank()) return
        val record = LastActiveSessionRecord(
            machineId = machineId,
            profileName = profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME },
            sessionId = sessionId,
            title = title,
            model = model,
            updatedAtEpochMs = clockMs(),
        )
        viewModelScope.launch {
            repo.setLastActiveSession(record)
        }
    }

    private fun updateDraftAttachments(
        machineId: String,
        profileName: String,
        sessionId: String,
        updater: (List<DraftImageAttachment>) -> List<DraftImageAttachment>,
    ) {
        val key = SessionDraftKey(machineId, profileName, sessionId)
        var textToPersist: String? = null
        var attachmentsToPersist: List<DraftImageAttachment> = emptyList()
        workingState.update { state ->
            if (state.machineId == machineId && state.profileName == profileName && state.activeSessionId == sessionId) {
                val next = updater(state.draftAttachments)
                attachmentsBySession[key] = next
                textToPersist = state.draftText
                attachmentsToPersist = next
                state.copy(draftAttachments = next)
            } else {
                val existing = attachmentsBySession[key].orEmpty()
                val next = updater(existing)
                attachmentsBySession[key] = next
                textToPersist = draftsBySession[key].orEmpty()
                attachmentsToPersist = next
                state
            }
        }
        textToPersist?.let { draftText ->
            val persistSid = canonicalDraftSessionId(
                workingState.value.activeSessionId,
                workingState.value.storedSessionId,
            ) ?: sessionId
            schedulePersistedDraftSave(
                machineId = machineId,
                profileName = profileName,
                sessionId = persistSid,
                text = draftText,
                attachments = attachmentsToPersist,
            )
        }
    }

    fun loadAvailableModels(refresh: Boolean = false) {
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        val profileName = cur.profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        refreshFallbackCandidatesAsync(machineId, profileName, sid)

        sessionScope.launch {
            workingState.update { it.copy(isLoadingModels = true) }
            try {
                val res = gatewaySessionEngine.sendRpc<ModelOptionsParams, ModelOptionsResult>(
                    machineId = machineId,
                    method = GatewayMethods.MODEL_OPTIONS,
                    params = ModelOptionsParams(
                        profile = profileName,
                        sessionId = sid,
                        refresh = if (refresh) true else null,
                    ),
                )
                val sortedProviders = res.providers
                    .filter { it.models.isNotEmpty() || !it.featuredModels.isNullOrEmpty() }
                    .sortedWith(
                        compareByDescending<ModelOptionProvider> { it.isCurrent == true }
                            .thenByDescending { it.authenticated == true }
                            .thenBy { it.name.lowercase() },
                    )
                workingState.update { state ->
                    if (state.activeSessionId != sid) return@update state
                    state.copy(
                        modelProviders = sortedProviders,
                        activeProviderSlug = res.provider.ifBlank { state.activeProviderSlug },
                        modelLabel = res.model.ifBlank { state.modelLabel },
                        isLoadingModels = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (state.activeSessionId != sid) return@update state
                    state.copy(
                        isLoadingModels = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to load models. Please try again.",
                            retryAction = { loadAvailableModels(refresh = refresh) },
                        ),
                    )
                }
            }
        }
    }

    /**
     * Switches the model for the **current chat session only** via canonical revision-fenced
     * `session.mutate(operation = "model")`, leaving the owning profile's default model untouched
     * so every future new chat under that profile still starts with its default model.
     */
    fun selectSessionModel(
        modelId: String,
        providerSlug: String? = null,
        confirmToken: String? = null,
        immediateBypass: Boolean = false,
    ) {
        val trimmedModel = modelId.trim()
        if (trimmedModel.isEmpty()) return
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        val profileName = cur.profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }

        if (cur.isRunning && !immediateBypass && confirmToken == null) {
            workingState.update { state ->
                if (state.activeSessionId != sid) return@update state
                val matchesCurrent = trimmedModel.equals(state.modelLabel.trim(), ignoreCase = true) &&
                    (providerSlug.isNullOrBlank() || providerSlug.equals(state.activeProviderSlug, ignoreCase = true))
                val updated = if (matchesCurrent) {
                    state.pendingDeferredSwitch?.copy(modelId = null, providerSlug = null)?.takeIf { it.hasAny }
                } else {
                    (state.pendingDeferredSwitch ?: PendingDeferredSwitch()).copy(
                        modelId = trimmedModel,
                        providerSlug = providerSlug?.takeIf { it.isNotBlank() },
                    )
                }
                state.copy(pendingDeferredSwitch = updated)
            }
            return
        }

        sessionScope.launch {
            executeSessionModelSwitch(
                machineId = machineId,
                profileName = profileName,
                sessionId = sid,
                trimmedModel = trimmedModel,
                providerSlug = providerSlug,
                confirmToken = confirmToken,
            )
        }
    }

    fun clearPendingDeferredSwitch() {
        workingState.update {
            if (it.pendingDeferredSwitch == null) it else it.copy(pendingDeferredSwitch = null)
        }
    }

    fun tryFallbackModelNow(): Boolean {
        val candidate = uiState.value.nextFallbackCandidate ?: return false
        switchModelImmediatelyFromStall(
            modelId = candidate.modelId,
            providerSlug = candidate.providerSlug,
        )
        return true
    }

    fun switchModelImmediatelyFromStall(
        modelId: String,
        providerSlug: String? = null,
    ) {
        val trimmedModel = modelId.trim()
        if (trimmedModel.isEmpty()) return
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        val profileName = cur.profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }

        clearWaitState()
        workingState.update { state ->
            if (state.machineId != machineId || state.activeSessionId != sid) return@update state
            state.copy(
                waitingStartedAtMs = null,
                waitElapsedSeconds = null,
                isTurnStalled = false,
                pendingDeferredSwitch = null,
            )
        }

        sessionScope.launch {
            try {
                val params = SessionInterruptParams(
                    sessionId = sid,
                    executionGeneration = cur.executionGeneration.takeIf { it > 0L },
                    holdQueue = true,
                    profile = profileName,
                )
                try {
                    gatewaySessionEngine.sendRpc<SessionInterruptParams, JsonElement>(
                        machineId = machineId,
                        method = GatewayMethods.SESSION_INTERRUPT,
                        params = params,
                    )
                } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
                    if (rpcEx.rpcError.code == JsonRpcErrorCodes.INVALID_PARAMS) {
                        gatewaySessionEngine.sendRpc<SessionInterruptParams, JsonElement>(
                            machineId = machineId,
                            method = GatewayMethods.SESSION_INTERRUPT,
                            params = params.copy(holdQueue = null),
                        )
                    } else {
                        throw rpcEx
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Continue with explicit model switch even if interrupt returned an error.
            }
            workingState.update { state ->
                if (state.machineId != machineId || state.activeSessionId != sid) return@update state
                state.copy(isRunning = false)
            }
            executeSessionModelSwitch(
                machineId = machineId,
                profileName = profileName,
                sessionId = sid,
                trimmedModel = trimmedModel,
                providerSlug = providerSlug,
                confirmToken = null,
            )
        }
    }

    private suspend fun executeSessionModelSwitch(
        machineId: String,
        profileName: String,
        sessionId: String,
        trimmedModel: String,
        providerSlug: String?,
        confirmToken: String?,
    ) {
        val cur = workingState.value
        val payload = buildModelMutationPayload(
            modelId = trimmedModel,
            providerSlug = providerSlug,
            confirmToken = confirmToken,
        )

        workingState.update {
            it.copy(
                isSwitchingModel = true,
                pendingExpensiveModelConfirmation = null,
                notice = null,
            )
        }
        try {
            val res = sendModelMutationWithConflictRetry(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                initialRevision = cur.sessionRevision,
                initialGeneration = cur.executionGeneration,
                payload = payload,
            )
            if (res.status == "confirmation_required" || res.confirmRequired == true) {
                val targetModel = res.targetModel?.takeIf { it.isNotBlank() } ?: trimmedModel
                val targetProvider = res.targetProvider?.takeIf { it.isNotBlank() } ?: providerSlug
                val promptMsg = res.confirmMessage?.takeIf { it.isNotBlank() }
                    ?: res.warning?.takeIf { it.isNotBlank() }
                    ?: "Switch this chat to $targetModel?"
                workingState.update { state ->
                    if (state.activeSessionId != sessionId) return@update state
                    state.copy(
                        sessionRevision = res.revision ?: state.sessionRevision,
                        executionGeneration = res.executionGeneration ?: state.executionGeneration,
                        isSwitchingModel = false,
                        pendingExpensiveModelConfirmation = PendingModelSwitchConfirmation(
                            modelId = targetModel,
                            providerSlug = targetProvider,
                            message = promptMsg,
                            confirmToken = res.confirm?.takeIf { it.isNotBlank() },
                        ),
                    )
                }
                return
            }

            val resolvedModel = res.model?.takeIf { it.isNotBlank() } ?: trimmedModel
            val resolvedProvider = res.provider?.takeIf { it.isNotBlank() }
                ?: providerSlug?.takeIf { it.isNotBlank() }
            val notice = when {
                !res.warning.isNullOrBlank() -> res.warning
                !res.note.isNullOrBlank() -> res.note
                res.status == "deferred" -> "Model set to $resolvedModel for the next turn."
                else -> null
            }
            workingState.update { state ->
                if (state.activeSessionId != sessionId) return@update state
                state.copy(
                    sessionRevision = res.revision ?: state.sessionRevision,
                    executionGeneration = res.executionGeneration ?: state.executionGeneration,
                    modelLabel = resolvedModel,
                    activeProviderSlug = resolvedProvider ?: state.activeProviderSlug,
                    reasoningEffort = res.effort?.let { ReasoningEffortLadder.normalizeForDisplay(it) }
                        ?: state.reasoningEffort,
                    usageSummary = state.usageSummary.copy(model = resolvedModel),
                    isSwitchingModel = false,
                    notice = notice?.let(HubNotice::info),
                )
            }
            val storedSid = cur.storedSessionId?.takeIf { it.isNotBlank() } ?: sessionId
            sessionSummaryDao.updateModel(
                machineId = machineId,
                profileName = profileName,
                sessionId = storedSid,
                model = resolvedModel,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            workingState.update { state ->
                if (state.activeSessionId != sessionId) return@update state
                state.copy(
                    isSwitchingModel = false,
                    notice = GatewayErrorMapper.map(
                        throwable = err,
                        fallbackMessage = "Unable to switch model. Please try again.",
                        retryAction = { selectSessionModel(trimmedModel, providerSlug) },
                    ),
                )
            }
        }
    }

    /**
     * Switches thinking / reasoning effort for the current chat via canonical
     * `session.mutate(operation = "reasoning", payload = {"effort": effort | null})`.
     * Passing `null` or `""` resets to the profile default. `"auto"` is never sent on the wire.
     */
    fun selectReasoningEffort(
        effort: String?,
        immediateBypass: Boolean = false,
    ) {
        val normalized = ReasoningEffortLadder.normalizeForDisplay(effort)
        if (normalized == "auto") {
            workingState.update {
                it.copy(
                    notice = HubNotice.info("Use Default or a specific effort level."),
                )
            }
            return
        }
        val wireEffort = normalized.takeIf { it.isNotEmpty() }
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        val profileName = cur.profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }

        if (cur.isRunning && !immediateBypass) {
            workingState.update { state ->
                if (state.activeSessionId != sid) return@update state
                val updated = (state.pendingDeferredSwitch ?: PendingDeferredSwitch()).copy(
                    reasoningEffort = wireEffort,
                    hasReasoningOverride = true,
                )
                state.copy(pendingDeferredSwitch = updated)
            }
            return
        }

        sessionScope.launch {
            executeReasoningEffortSwitch(
                machineId = machineId,
                profileName = profileName,
                sessionId = sid,
                wireEffort = wireEffort,
            )
        }
    }

    private suspend fun executeReasoningEffortSwitch(
        machineId: String,
        profileName: String,
        sessionId: String,
        wireEffort: String?,
    ) {
        val cur = workingState.value
        val payload = JsonObject(
            mapOf("effort" to (wireEffort?.let(::JsonPrimitive) ?: JsonNull)),
        )
        workingState.update { it.copy(isSwitchingReasoning = true, notice = null) }
        try {
            val res = sendSessionMutationWithConflictRetry(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                operation = "reasoning",
                initialRevision = cur.sessionRevision,
                initialGeneration = cur.executionGeneration,
                payload = payload,
            )
            val resolvedEffort = ReasoningEffortLadder.normalizeForDisplay(res.effort ?: wireEffort)
            val notice = when {
                !res.warning.isNullOrBlank() -> res.warning
                !res.note.isNullOrBlank() -> res.note
                res.status == "deferred" ->
                    "Thinking set to ${ReasoningEffortLadder.shortLabel(resolvedEffort)} for the next turn."
                else -> null
            }
            workingState.update { state ->
                if (state.activeSessionId != sessionId) return@update state
                state.copy(
                    sessionRevision = res.revision ?: state.sessionRevision,
                    executionGeneration = res.executionGeneration ?: state.executionGeneration,
                    reasoningEffort = resolvedEffort,
                    reasoningEffortWire = if (res.status == "deferred") state.reasoningEffortWire else "",
                    isSwitchingReasoning = false,
                    notice = notice?.let(HubNotice::info),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            workingState.update { state ->
                if (state.activeSessionId != sessionId) return@update state
                state.copy(
                    isSwitchingReasoning = false,
                    notice = GatewayErrorMapper.map(
                        throwable = err,
                        fallbackMessage = "Unable to switch thinking level. Please try again.",
                        retryAction = { selectReasoningEffort(wireEffort) },
                    ),
                )
            }
        }
    }

    private fun hasStreamingOutput(timeline: List<TimelineItem>): Boolean {
        val activeTurn = timeline.lastOrNull {
            it is TimelineItem.AssistantTurn && it.isTurnStreaming
        } as? TimelineItem.AssistantTurn ?: return false
        if (activeTurn.isReasoningStreaming) return true
        return activeTurn.parts.any { part ->
            when (part) {
                is AssistantTurnPart.ProseSegment -> part.rawText.isNotBlank()
                is AssistantTurnPart.ToolGroup -> part.tools.any { it.isRunning }
                is AssistantTurnPart.PluginBoard -> true
            }
        }
    }

    private fun clearWaitState() {
        waitTimerJob?.cancel()
        waitTimerJob = null
    }

    private fun startWaitTimerIfNeeded() {
        if (waitTimerJob?.isActive == true) return
        waitTimerJob = sessionScope.launch {
            var lastTickMs = clockMs()
            while (true) {
                val interval = waitTickIntervalMs.coerceAtLeast(10L)
                delay(interval)
                val nowMs = clockMs()
                val deltaMs = (nowMs - lastTickMs).coerceAtLeast(0L)
                lastTickMs = nowMs

                var shouldStop = false
                workingState.update { state ->
                    val startedAt = state.waitingStartedAtMs
                    if (!state.isRunning || startedAt == null || hasStreamingOutput(state.timeline)) {
                        shouldStop = true
                        return@update if (startedAt != null || state.waitElapsedSeconds != null || state.isTurnStalled) {
                            state.copy(
                                waitingStartedAtMs = null,
                                waitElapsedSeconds = null,
                                isTurnStalled = false,
                            )
                        } else {
                            state
                        }
                    }

                    val hasPendingPromptForSession = gatewaySessionEngine.pendingServerRequests.value.any { req ->
                        req.id !in state.dismissedRequestIds &&
                            req.machineId == state.machineId &&
                            (req.sessionId.isBlank() ||
                                req.sessionId == state.activeSessionId ||
                                req.sessionId == state.storedSessionId)
                    } || gatewaySessionEngine.pendingConnectionOperations.value.any { op ->
                        op.machineId == state.machineId &&
                            (op.sessionId.isBlank() ||
                                op.sessionId == state.activeSessionId ||
                                op.sessionId == state.storedSessionId ||
                                (op.storedSessionId.isNotBlank() &&
                                    (op.storedSessionId == state.activeSessionId ||
                                        op.storedSessionId == state.storedSessionId)))
                    }
                    if (hasPendingPromptForSession) {
                        // Pause stall detection while waiting on user action (Approval, Clarify, BrowserHandoff, Secret).
                        return@update state.copy(
                            waitingStartedAtMs = startedAt + deltaMs,
                            isTurnStalled = false,
                        )
                    }

                    val elapsedSec = ((nowMs - startedAt) / 1_000L).toInt().coerceAtLeast(0)
                    state.copy(
                        waitElapsedSeconds = elapsedSec,
                        isTurnStalled = elapsedSec >= waitStallThresholdSeconds,
                    )
                }
                if (shouldStop) {
                    waitTimerJob = null
                    break
                }
            }
        }
    }

    private fun refreshFallbackCandidatesAsync(
        machineId: String,
        profileName: String,
        sessionId: String,
    ) {
        val client = restClient ?: return
        sessionScope.launch {
            val machine = primaryMachineFlow.first()?.takeIf { it.machineId == machineId } ?: return@launch
            val config = runCatching { client.getGatewayConfig(machine, profileName) }.getOrNull() ?: return@launch
            val parsed = AgentsStudioViewModel.parseFallbackProviders(config)
                .mapNotNull { entry ->
                    val modelId = entry.model.trim()
                    if (modelId.isEmpty()) {
                        null
                    } else {
                        FallbackModelCandidate(
                            modelId = modelId,
                            providerSlug = entry.provider.trim().takeIf { it.isNotEmpty() },
                        )
                    }
                }
            if (parsed.isEmpty()) return@launch
            workingState.update { state ->
                if (state.machineId != machineId || state.activeSessionId != sessionId) {
                    return@update state
                }
                val merged = buildList {
                    addAll(state.fallbackCandidates)
                    parsed.forEach { candidate ->
                        if (none { it.modelId.equals(candidate.modelId, ignoreCase = true) }) {
                            add(candidate)
                        }
                    }
                }
                state.copy(fallbackCandidates = merged)
            }
        }
    }

    fun loadContextBreakdown() {
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return

        sessionScope.launch {
            workingState.update { it.copy(isLoadingContextBreakdown = true) }
            try {
                val breakdown = gatewaySessionEngine.sendRpc<SessionContextBreakdownParams, SessionContextBreakdownResult>(
                    machineId = machineId,
                    method = GatewayMethods.SESSION_CONTEXT_BREAKDOWN,
                    params = SessionContextBreakdownParams(
                        sessionId = sid,
                        profile = cur.profileName,
                    ),
                )
                workingState.update { state ->
                    if (state.activeSessionId != sid) return@update state
                    state.copy(
                        contextBreakdown = breakdown,
                        isLoadingContextBreakdown = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        isLoadingContextBreakdown = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to load context breakdown. Please try again.",
                            retryAction = { loadContextBreakdown() },
                        ),
                    )
                }
            }
        }
    }

    fun compressSession(focus: String? = null) {
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        if (cur.isCompactingContext) return

        val payload = JsonObject(
            buildMap {
                focus?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    put("focus", JsonPrimitive(it))
                }
            },
        )

        sessionScope.launch {
            workingState.update { state ->
                if (!state.matchesSession(machineId, sid)) return@update state
                state.copy(isCompactingContext = true, notice = null)
            }
            try {
                val res = sendSessionMutationWithConflictRetry(
                    machineId = machineId,
                    profileName = cur.profileName,
                    sessionId = sid,
                    operation = "compress",
                    initialRevision = cur.sessionRevision,
                    initialGeneration = cur.executionGeneration,
                    payload = payload,
                )
                workingState.update { state ->
                    if (state.activeSessionId != sid) return@update state
                    state.copy(
                        sessionRevision = res.revision ?: state.sessionRevision,
                        executionGeneration = res.executionGeneration ?: state.executionGeneration,
                        isCompactingContext = false,
                        notice = HubNotice.info(res.summary?.takeIf { it.isNotBlank() } ?: "Context compacted."),
                    )
                }
                sessionSyncCoordinator.publishTranscriptReloadRequested(
                    originId = syncOriginId,
                    machineId = machineId,
                    profileName = cur.profileName,
                    sessionId = sid,
                    storedSessionId = workingState.value.storedSessionId ?: cur.storedSessionId,
                )
                reloadSessionSnapshotAndTranscript(machineId, cur.profileName, sid)
                loadContextBreakdown()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        isCompactingContext = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to compact context. Please try again.",
                            retryAction = { compressSession(focus) },
                        ),
                    )
                }
            }
        }
    }

    fun branchSession(
        title: String? = null,
        fromRowId: Long? = null,
        prefillText: String? = null,
    ) {
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        val targetUserOrdinal = if (fromRowId != null) {
            cur.timeline.filterIsInstance<TimelineItem.UserMessage>()
                .indexOfFirst { it.rowId == fromRowId }
        } else {
            -1
        }
        val expectedPrefillTrimmed = prefillText?.trim().orEmpty()

        val titleOnlyPayload = JsonObject(
            buildMap {
                title?.trim()?.takeIf { it.isNotEmpty() }?.let { put("title", JsonPrimitive(it)) }
            },
        )
        val branchPayload = if (fromRowId != null) {
            JsonObject(titleOnlyPayload + ("target_message_id" to JsonPrimitive(fromRowId)))
        } else {
            titleOnlyPayload
        }
        sessionScope.launch {
            try {
                val res = try {
                    sendSessionMutationWithConflictRetry(
                        machineId = machineId,
                        profileName = cur.profileName,
                        sessionId = sid,
                        operation = "branch",
                        initialRevision = cur.sessionRevision,
                        initialGeneration = cur.executionGeneration,
                        payload = branchPayload,
                    )
                } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
                    if (fromRowId != null &&
                        rpcEx.rpcError.code in setOf(JsonRpcErrorCodes.INVALID_PARAMS, 4000, 4001)
                    ) {
                        sendSessionMutationWithConflictRetry(
                            machineId = machineId,
                            profileName = cur.profileName,
                            sessionId = sid,
                            operation = "branch",
                            initialRevision = cur.sessionRevision,
                            initialGeneration = cur.executionGeneration,
                            payload = titleOnlyPayload,
                        )
                    } else {
                        throw rpcEx
                    }
                }
                if (!workingState.value.matchesSession(machineId, sid)) return@launch
                val branchId = res.branchedSessionId?.takeIf { it.isNotBlank() }
                if (branchId != null) {
                    openExistingSession(
                        machineId = machineId,
                        profileName = cur.profileName,
                        sessionId = branchId,
                        fallbackTitle = "${cur.sessionTitle} (Branch)",
                        fallbackModel = cur.modelLabel,
                    )
                    if (fromRowId != null) {
                        reloadSessionSnapshotAndTranscript(
                            machineId = machineId,
                            profileName = cur.profileName,
                            sessionId = branchId,
                        )
                        val branchState = workingState.value
                        val onBranch = branchState.machineId == machineId &&
                            (branchState.activeSessionId == branchId || branchState.storedSessionId == branchId)
                        if (onBranch) {
                            val branchUsers = branchState.timeline.filterIsInstance<TimelineItem.UserMessage>()
                            val matchedBranchUser = branchUsers.getOrNull(targetUserOrdinal)?.takeIf { candidate ->
                                candidate.rowId != null &&
                                    (expectedPrefillTrimmed.isEmpty() || candidate.text.trim() == expectedPrefillTrimmed)
                            }
                            if (matchedBranchUser?.rowId != null) {
                                rewindToUserMessage(
                                    rowId = matchedBranchUser.rowId,
                                    prefillText = prefillText,
                                )
                            } else if (prefillText != null) {
                                onDraftChanged(prefillText)
                            }
                        }
                    }
                    workingState.update { state ->
                        if (state.machineId == machineId && (state.activeSessionId == branchId || state.storedSessionId == branchId)) {
                            state.copy(notice = HubNotice.info("Branched conversation"))
                        } else {
                            state
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to branch conversation. Please try again.",
                            retryAction = { branchSession(title, fromRowId, prefillText) },
                        ),
                    )
                }
            }
        }
    }

    suspend fun loadSubagentTail(subagentId: String): SubagentTailResult? {
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return null
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return null
        val targetId = subagentId.trim().takeIf { it.isNotEmpty() } ?: return null
        return try {
            gatewaySessionEngine.sendRpc<SubagentIdParams, SubagentTailResult>(
                machineId = machineId,
                method = GatewayMethods.SUBAGENT_TAIL,
                params = SubagentIdParams(
                    sessionId = sid,
                    subagentId = targetId,
                    profile = cur.profileName,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
    }

    fun interruptSubagent(subagentId: String) {
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        val targetId = subagentId.trim().takeIf { it.isNotEmpty() } ?: return
        sessionScope.launch {
            try {
                gatewaySessionEngine.sendRpc<SubagentIdParams, SubagentInterruptResult>(
                    machineId = machineId,
                    method = GatewayMethods.SUBAGENT_INTERRUPT,
                    params = SubagentIdParams(
                        sessionId = sid,
                        subagentId = targetId,
                        profile = cur.profileName,
                    ),
                )
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        activeSubagents = state.activeSubagents.map { snap ->
                            if (snap.subagentId == targetId) snap.copy(status = "interrupted") else snap
                        },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to stop subagent. Please try again.",
                            retryAction = { interruptSubagent(subagentId) },
                        ),
                    )
                }
            }
        }
    }

    fun steerSubagent(subagentId: String, text: String) {
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        val targetId = subagentId.trim().takeIf { it.isNotEmpty() } ?: return
        val trimmedText = text.trim().takeIf { it.isNotEmpty() } ?: return
        sessionScope.launch {
            try {
                gatewaySessionEngine.sendRpc<SubagentSteerParams, SubagentSteerResult>(
                    machineId = machineId,
                    method = GatewayMethods.SUBAGENT_STEER,
                    params = SubagentSteerParams(
                        sessionId = sid,
                        subagentId = targetId,
                        text = trimmedText,
                        profile = cur.profileName,
                    ),
                )
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(notice = HubNotice.info("Steer sent to subagent"))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to steer subagent. Please try again.",
                            retryAction = { steerSubagent(subagentId, text) },
                        ),
                    )
                }
            }
        }
    }

    suspend fun loadCheckpointDiff(hash: String): RollbackDiffResult? {
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return null
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return null
        val targetHash = hash.trim().takeIf { it.isNotEmpty() } ?: return null
        return try {
            gatewaySessionEngine.sendRpc<RollbackDiffParams, RollbackDiffResult>(
                machineId = machineId,
                method = GatewayMethods.ROLLBACK_DIFF,
                params = RollbackDiffParams(
                    sessionId = sid,
                    hash = targetHash,
                    profile = cur.profileName,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
    }

    fun loadCheckpoints() {
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return

        sessionScope.launch {
            workingState.update { state ->
                if (!state.matchesSession(machineId, sid)) return@update state
                state.copy(isLoadingCheckpoints = true)
            }
            try {
                val res = gatewaySessionEngine.sendRpc<RollbackListParams, RollbackListResult>(
                    machineId = machineId,
                    method = GatewayMethods.ROLLBACK_LIST,
                    params = RollbackListParams(sessionId = sid, profile = cur.profileName),
                )
                workingState.update { state ->
                    if (state.activeSessionId != sid) return@update state
                    state.copy(rollbackState = res, isLoadingCheckpoints = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        isLoadingCheckpoints = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to load checkpoints. Please try again.",
                            retryAction = { loadCheckpoints() },
                        ),
                    )
                }
            }
        }
    }

    fun restoreCheckpoint(hash: String, includeUserEdits: Boolean = false) {
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return
        if (hash.isBlank() || cur.isRestoringCheckpoint) return

        sessionScope.launch {
            workingState.update { state ->
                if (!state.matchesSession(machineId, sid)) return@update state
                state.copy(isRestoringCheckpoint = true, notice = null)
            }
            try {
                val res = gatewaySessionEngine.sendRpc<RollbackRestoreParams, RollbackRestoreResult>(
                    machineId = machineId,
                    method = GatewayMethods.ROLLBACK_RESTORE,
                    params = RollbackRestoreParams(
                        sessionId = sid,
                        hash = hash,
                        all = includeUserEdits,
                        profile = cur.profileName,
                    ),
                )
                val notice = if (res.success) {
                    "Restored ${res.restoredFiles.size} file(s) to checkpoint ${hash.take(8)}"
                } else {
                    res.error ?: res.reason ?: "Checkpoint restore declined"
                }
                workingState.update { state ->
                    if (state.activeSessionId != sid) return@update state
                    state.copy(
                        isRestoringCheckpoint = false,
                        notice = if (res.success) {
                            HubNotice.info(notice)
                        } else {
                            HubNotice.error(notice)
                        },
                    )
                }
                if (res.success) {
                    sessionSyncCoordinator.publishTranscriptReloadRequested(
                        originId = syncOriginId,
                        machineId = machineId,
                        profileName = cur.profileName,
                        sessionId = sid,
                        storedSessionId = workingState.value.storedSessionId ?: cur.storedSessionId,
                    )
                    reloadSessionSnapshotAndTranscript(machineId, cur.profileName, sid)
                    loadCheckpoints()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        isRestoringCheckpoint = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to restore checkpoint. Please try again.",
                            retryAction = { restoreCheckpoint(hash, includeUserEdits) },
                        ),
                    )
                }
            }
        }
    }

    fun exportSessionMarkdown() {
        val cur = workingState.value
        val sid = cur.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        val machineId = cur.machineId.takeIf { it.isNotBlank() } ?: return

        sessionScope.launch {
            try {
                val exported = gatewaySessionEngine.sendRpc<SessionExportParams, SessionExportResult>(
                    machineId = machineId,
                    method = GatewayMethods.SESSION_EXPORT,
                    params = SessionExportParams(
                        sessionId = sid,
                        profile = cur.profileName,
                        format = "markdown",
                    ),
                )
                workingState.update { state ->
                    if (state.activeSessionId != sid) return@update state
                    state.copy(exportedMarkdownEvent = exported)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sid)) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to export conversation. Please try again.",
                            retryAction = { exportSessionMarkdown() },
                        ),
                    )
                }
            }
        }
    }

    fun consumeExportedMarkdown() {
        workingState.update { it.copy(exportedMarkdownEvent = null) }
    }

    private fun parseSideAgentCommand(promptText: String): Pair<String, String>? {
        val trimmed = promptText.trim()
        return when {
            trimmed.startsWith("/btw ", ignoreCase = true) -> {
                GatewayMethods.PROMPT_BTW to trimmed.drop(5).trim()
            }
            trimmed.startsWith("/background ", ignoreCase = true) -> {
                GatewayMethods.PROMPT_BACKGROUND to trimmed.drop(12).trim()
            }
            trimmed.startsWith("/bg ", ignoreCase = true) -> {
                GatewayMethods.PROMPT_BACKGROUND to trimmed.drop(4).trim()
            }
            else -> null
        }?.takeIf { it.second.isNotEmpty() }
    }

    private fun dispatchSideAgentCommand(
        machineId: String,
        profileName: String,
        sessionId: String,
        method: String,
        body: String,
        rawPrompt: String,
        clearComposer: Boolean,
    ) {
        if (clearComposer) {
            val draftKey = SessionDraftKey(machineId, profileName, sessionId)
            draftsBySession.remove(draftKey)
            draftPersistJob?.cancel()
            val storedAlt = workingState.value.storedSessionId
            viewModelScope.launch {
                chatDraftsRepository?.clearDraft(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    alternateSessionId = storedAlt,
                )
            }
            workingState.update {
                it.copy(
                    draftText = "",
                    slashSuggestions = emptyList(),
                    slashReplaceFrom = null,
                    notice = null,
                )
            }
        }
        sessionScope.launch {
            try {
                gatewaySessionEngine.sendRpc<PromptSideAgentParams, PromptSideAgentResult>(
                    machineId = machineId,
                    method = method,
                    params = PromptSideAgentParams(
                        sessionId = sessionId,
                        text = body,
                        profile = profileName,
                    ),
                )
                val label = if (method == GatewayMethods.PROMPT_BTW) {
                    "Asked /btw in background..."
                } else {
                    "Background task started..."
                }
                workingState.update { state ->
                    if (state.activeSessionId != sessionId) return@update state
                    val settledTimeline = state.timeline.settleStreamingTurns()
                    state.copy(
                        timeline = settledTimeline + TimelineItem.UserMessage(
                            itemKey = settledTimeline.uniqueItemKey("side"),
                            text = rawPrompt,
                        ),
                        statusCaption = label,
                    )
                }
                sessionSyncCoordinator.publishSideAgentPromptSent(
                    originId = syncOriginId,
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    storedSessionId = workingState.value.storedSessionId,
                    rawPrompt = rawPrompt,
                    statusCaption = label,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                workingState.update { state ->
                    if (!state.matchesSession(machineId, sessionId)) return@update state
                    state.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to start side agent command. Please try again.",
                            retryAction = {
                                dispatchSideAgentCommand(
                                    machineId = machineId,
                                    profileName = profileName,
                                    sessionId = sessionId,
                                    method = method,
                                    body = body,
                                    rawPrompt = rawPrompt,
                                    clearComposer = false,
                                )
                            },
                        ),
                    )
                }
            }
        }
    }

    private suspend fun sendModelMutationWithConflictRetry(
        machineId: String,
        profileName: String,
        sessionId: String,
        initialRevision: Long,
        initialGeneration: Long,
        payload: JsonObject,
    ): SessionMutateResult = sendSessionMutationWithConflictRetry(
        machineId = machineId,
        profileName = profileName,
        sessionId = sessionId,
        operation = "model",
        initialRevision = initialRevision,
        initialGeneration = initialGeneration,
        payload = payload,
    )

    private suspend fun sendSessionMutationWithConflictRetry(
        machineId: String,
        profileName: String,
        sessionId: String,
        operation: String,
        initialRevision: Long,
        initialGeneration: Long,
        payload: JsonObject,
    ): SessionMutateResult {
        suspend fun sendOnce(expectedRevision: Long, expectedGeneration: Long): SessionMutateResult =
            gatewaySessionEngine.sendRpc(
                machineId = machineId,
                method = GatewayMethods.SESSION_MUTATE,
                params = SessionMutateParams(
                    sessionId = sessionId,
                    requestId = submissionIdProvider(),
                    expectedRevision = expectedRevision,
                    operation = operation,
                    payload = payload,
                    expectedGeneration = expectedGeneration,
                    profile = profileName,
                ),
            )

        return try {
            sendOnce(initialRevision, initialGeneration)
        } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
            val errorData = rpcEx.rpcError.data as? JsonObject
            val reason = (errorData?.get("reason") as? JsonPrimitive)?.contentOrNull
                ?: rpcEx.rpcError.message
            if (reason != "revision_conflict" && reason != "stale_generation") {
                throw rpcEx
            }
            var freshRevision = (errorData?.get("revision") as? JsonPrimitive)?.longOrNull
            var freshGeneration = (errorData?.get("execution_generation") as? JsonPrimitive)?.longOrNull
            if (freshRevision == null || freshGeneration == null) {
                val snapshot = gatewaySessionEngine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
                    machineId = machineId,
                    method = GatewayMethods.SESSION_RESUME,
                    params = CanonicalResumeParams(
                        sessionId = sessionId,
                        profile = profileName,
                        omitMessages = true,
                    ),
                )
                applySnapshotMetadata(snapshot)
                freshRevision = snapshot.revision
                freshGeneration = snapshot.executionGeneration
            } else {
                workingState.update { state ->
                    if (state.activeSessionId != sessionId) return@update state
                    state.copy(
                        sessionRevision = freshRevision,
                        executionGeneration = freshGeneration,
                    )
                }
            }
            sendOnce(freshRevision, freshGeneration)
        }
    }

    fun confirmPendingExpensiveModelSwitch() {
        val pending = workingState.value.pendingExpensiveModelConfirmation ?: return
        selectSessionModel(
            modelId = pending.modelId,
            providerSlug = pending.providerSlug,
            confirmToken = pending.confirmToken,
        )
    }

    fun dismissPendingExpensiveModelSwitch() {
        workingState.update { it.copy(pendingExpensiveModelConfirmation = null) }
    }

    private fun persistSessionTitleToRoom(
        machineId: String,
        profileName: String,
        activeSessionId: String?,
        storedSessionId: String?,
        title: String,
    ) {
        if (machineId.isBlank() || title.isBlank()) return
        val ids = listOfNotNull(
            activeSessionId?.takeIf { it.isNotBlank() },
            storedSessionId?.takeIf { it.isNotBlank() },
        ).distinct()
        if (ids.isEmpty()) return
        val resolvedProfile = profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        viewModelScope.launch {
            for (id in ids) {
                sessionSummaryDao.updateTitle(
                    machineId = machineId,
                    profileName = resolvedProfile,
                    sessionId = id,
                    title = title,
                )
            }
        }
    }

    private fun persistSessionProjectToRoom(
        machineId: String,
        profileName: String,
        activeSessionId: String?,
        storedSessionId: String?,
        projectId: String,
        projectName: String,
    ) {
        val trimmedId = projectId.trim()
        val trimmedName = projectName.trim()
        if (machineId.isBlank() || trimmedId.isEmpty() || trimmedName.isEmpty()) return
        val ids = listOfNotNull(
            activeSessionId?.takeIf { it.isNotBlank() },
            storedSessionId?.takeIf { it.isNotBlank() },
        ).distinct()
        if (ids.isEmpty()) return
        val resolvedProfile = profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        viewModelScope.launch {
            for (id in ids) {
                sessionSummaryDao.updateProject(
                    machineId = machineId,
                    profileName = resolvedProfile,
                    sessionId = id,
                    projectId = trimmedId,
                    projectName = trimmedName,
                )
            }
        }
    }

    private fun extractTitleFromIncomingEvent(
        event: GatewayEvent,
        activeSessionId: String?,
        storedSessionId: String?,
    ): String? = when (event) {
        is GatewayEvent.SessionTitle -> SessionTitleGenerator.sanitizeTitle(event.payload.title)
            .takeIf { it.isNotEmpty() && !SessionTitleGenerator.isUntitledSessionTitle(it, activeSessionId, storedSessionId) }
        is GatewayEvent.Unknown -> if (event.name == "session.updated" || event.name == "session.info") {
            (event.rawPayload as? JsonObject)?.let { obj ->
                extractTitleFromJsonPayload(obj, activeSessionId, storedSessionId)
            }
        } else {
            null
        }
        else -> null
    }

    private fun extractTitleFromJsonPayload(
        obj: JsonObject,
        activeSessionId: String?,
        storedSessionId: String?,
    ): String? {
        val raw = (obj["title"] as? JsonPrimitive)?.contentOrNull
            ?: ((obj["payload"] as? JsonObject)?.get("title") as? JsonPrimitive)?.contentOrNull
            ?: return null
        val sanitized = SessionTitleGenerator.sanitizeTitle(raw)
        return sanitized.takeIf {
            it.isNotEmpty() && !SessionTitleGenerator.isUntitledSessionTitle(it, activeSessionId, storedSessionId)
        }
    }

    private fun maybeScheduleAutoSessionTitle(machineId: String) {
        val state = workingState.value
        val runtimeSid = state.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        if (machineId.isBlank() || state.machineId != machineId) return
        val storedSid = state.storedSessionId?.takeIf { it.isNotBlank() } ?: runtimeSid
        if (runtimeSid in manuallyRenamedSessionIds || storedSid in manuallyRenamedSessionIds) return
        if (runtimeSid in autoTitleAttemptedSessionIds || storedSid in autoTitleAttemptedSessionIds) return
        if (!SessionTitleGenerator.isUntitledSessionTitle(state.sessionTitle, runtimeSid, storedSid)) return

        val firstUserMsg = state.timeline
            .filterIsInstance<TimelineItem.UserMessage>()
            .firstOrNull { it.text.isNotBlank() || it.attachments.isNotEmpty() }
            ?: return
        val latestTurn = state.timeline.filterIsInstance<TimelineItem.AssistantTurn>().lastOrNull()
        if (latestTurn != null &&
            !latestTurn.turnError.isNullOrBlank() &&
            latestTurn.concatenatedProse().isBlank() &&
            latestTurn.parts.none { it is AssistantTurnPart.PluginBoard }
        ) {
            return
        }

        autoTitleAttemptedSessionIds.add(runtimeSid)
        autoTitleAttemptedSessionIds.add(storedSid)
        autoTitleJob?.cancel()
        autoTitleJob = sessionScope.launch {
            triggerAutomaticSessionTitle(
                machineId = machineId,
                profileName = state.profileName,
                runtimeSessionId = runtimeSid,
                storedSessionId = storedSid,
                firstUserPrompt = firstUserMsg.text,
                firstPromptHasAttachments = firstUserMsg.attachments.isNotEmpty(),
            )
        }
    }

    private suspend fun triggerAutomaticSessionTitle(
        machineId: String,
        profileName: String,
        runtimeSessionId: String,
        storedSessionId: String,
        firstUserPrompt: String,
        firstPromptHasAttachments: Boolean,
    ) {
        fun stillNeedsAutoTitle(): Boolean {
            val cur = workingState.value
            val sameSession = cur.machineId == machineId &&
                (cur.activeSessionId == runtimeSessionId || cur.storedSessionId == storedSessionId)
            val manuallyRenamed = runtimeSessionId in manuallyRenamedSessionIds ||
                storedSessionId in manuallyRenamedSessionIds
            return sameSession &&
                !manuallyRenamed &&
                SessionTitleGenerator.isUntitledSessionTitle(cur.sessionTitle, runtimeSessionId, storedSessionId)
        }

        if (autoTitleInitialGraceMs > 0L) {
            delay(autoTitleInitialGraceMs)
        }
        if (!stillNeedsAutoTitle()) return

        val resolvedProfile = profileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        val serverResult = try {
            gatewaySessionEngine.sendRpc<SessionTitleParams, SessionTitleResult>(
                machineId = machineId,
                method = GatewayMethods.SESSION_TITLE,
                params = SessionTitleParams(
                    sessionId = storedSessionId,
                    profile = resolvedProfile,
                    title = null,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }

        if (serverResult != null) {
            val serverTitle = SessionTitleGenerator.sanitizeTitle(serverResult.title)
            if (serverTitle.isNotEmpty() &&
                !SessionTitleGenerator.isUntitledSessionTitle(serverTitle, runtimeSessionId, storedSessionId)
            ) {
                applyAutoTitleIfEligible(
                    machineId = machineId,
                    profileName = resolvedProfile,
                    runtimeSessionId = runtimeSessionId,
                    storedSessionId = storedSessionId,
                    title = serverTitle,
                    requireUntitled = true,
                )
                return
            }
            if (serverResult.pending == true) {
                withTimeoutOrNull(autoTitlePendingTimeoutMs) {
                    workingState.first { st ->
                        val differentSession = st.machineId != machineId ||
                            (st.activeSessionId != runtimeSessionId && st.storedSessionId != storedSessionId)
                        val manuallyRenamed = runtimeSessionId in manuallyRenamedSessionIds ||
                            storedSessionId in manuallyRenamedSessionIds
                        differentSession ||
                            manuallyRenamed ||
                            !SessionTitleGenerator.isUntitledSessionTitle(st.sessionTitle, runtimeSessionId, storedSessionId)
                    }
                }
                if (!stillNeedsAutoTitle()) return
            }
        }

        if (!stillNeedsAutoTitle()) return
        val fallbackTitle = SessionTitleGenerator.generateFallbackTitle(
            userPrompt = firstUserPrompt,
            hasAttachments = firstPromptHasAttachments,
        )
        if (fallbackTitle.isEmpty()) return

        val applied = applyAutoTitleIfEligible(
            machineId = machineId,
            profileName = resolvedProfile,
            runtimeSessionId = runtimeSessionId,
            storedSessionId = storedSessionId,
            title = fallbackTitle,
            requireUntitled = true,
        )
        if (!applied) return

        val hostConfirmed = persistAutoTitleToHostBestEffort(
            machineId = machineId,
            profileName = resolvedProfile,
            sessionId = storedSessionId,
            title = fallbackTitle,
        )
        if (!hostConfirmed.isNullOrBlank() && hostConfirmed != fallbackTitle) {
            applyAutoTitleIfEligible(
                machineId = machineId,
                profileName = resolvedProfile,
                runtimeSessionId = runtimeSessionId,
                storedSessionId = storedSessionId,
                title = hostConfirmed,
                requireUntitled = false,
            )
        }
    }

    private fun applyAutoTitleIfEligible(
        machineId: String,
        profileName: String,
        runtimeSessionId: String,
        storedSessionId: String,
        title: String,
        requireUntitled: Boolean,
    ): Boolean {
        val sanitized = SessionTitleGenerator.sanitizeTitle(title)
        if (sanitized.isEmpty()) return false
        var updated = false
        workingState.update { cur ->
            val sameSession = cur.machineId == machineId &&
                (cur.activeSessionId == runtimeSessionId || cur.storedSessionId == storedSessionId)
            val manuallyRenamed = runtimeSessionId in manuallyRenamedSessionIds ||
                storedSessionId in manuallyRenamedSessionIds
            if (!sameSession || manuallyRenamed) return@update cur
            if (requireUntitled &&
                !SessionTitleGenerator.isUntitledSessionTitle(cur.sessionTitle, runtimeSessionId, storedSessionId)
            ) {
                return@update cur
            }
            updated = true
            cur.copy(sessionTitle = sanitized)
        }
        if (updated) {
            persistSessionTitleToRoom(
                machineId = machineId,
                profileName = profileName,
                activeSessionId = runtimeSessionId,
                storedSessionId = storedSessionId,
                title = sanitized,
            )
        }
        return updated
    }

    private suspend fun persistAutoTitleToHostBestEffort(
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
    ): String? {
        return try {
            val cur = workingState.value
            val res = sendSessionMutationWithConflictRetry(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                operation = "rename",
                initialRevision = cur.sessionRevision,
                initialGeneration = cur.executionGeneration,
                payload = JsonObject(mapOf("title" to JsonPrimitive(title))),
            )
            res.title?.let(SessionTitleGenerator::sanitizeTitle)?.takeIf { it.isNotEmpty() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
            if (rpcEx.rpcError.code == JsonRpcErrorCodes.METHOD_NOT_FOUND) {
                try {
                    val legacy = gatewaySessionEngine.sendRpc<SessionTitleParams, SessionTitleResult>(
                        machineId = machineId,
                        method = GatewayMethods.SESSION_TITLE,
                        params = SessionTitleParams(
                            sessionId = sessionId,
                            profile = profileName,
                            title = title,
                        ),
                    )
                    SessionTitleGenerator.sanitizeTitle(legacy.title).takeIf { it.isNotEmpty() }
                } catch (innerCancelled: CancellationException) {
                    throw innerCancelled
                } catch (_: Throwable) {
                    null
                }
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    override fun onCleared() {
        synchronized(deltaBatchLock) {
            pendingDeltaBatch = null
            deltaFlushJob?.cancel()
            deltaFlushJob = null
        }
        if (draftPersistJob?.isActive == true) {
            flushCurrentDraft()
        }
        draftPersistJob?.cancel()
        sessionScopeJob.cancel()
        attachmentUploadJobs.values.forEach { it.cancel() }
        attachmentUploadJobs.clear()
        val previewPaths = LinkedHashSet<String>()
        attachmentsBySession.values.forEach { list ->
            list.mapNotNullTo(previewPaths) { it.previewUriString }
        }
        workingState.value.draftAttachments.mapNotNullTo(previewPaths) { it.previewUriString }
        previewPaths.forEach(::dispatchCameraCaptureCleanup)
        attachmentsBySession.clear()
        draftsBySession.clear()
        super.onCleared()
    }

    companion object {
        const val DEFAULT_TRANSCRIPT_LIMIT: Int = 100
        const val FIND_DEBOUNCE_MS: Long = 150L
        const val MAX_FIND_AUTO_LOAD_OLDER_PAGES: Int = 5
        const val FULL_TOOL_OUTPUT_TRANSCRIPT_LIMIT: Int = 200
        const val SERVER_PREVIEW_ONLY_MESSAGE: String =
            "Server only saved a preview for this tool call."
        const val MAX_DRAFT_ATTACHMENTS: Int = 4
        const val MAX_OUTBOX_RETRIES: Int = 5
        const val DEFAULT_AUTO_TITLE_INITIAL_GRACE_MS: Long = 450L
        const val DEFAULT_AUTO_TITLE_PENDING_TIMEOUT_MS: Long = 8_000L
        const val DEFAULT_DRAFT_DEBOUNCE_MS: Long = 300L
        const val DEFAULT_WAIT_STALL_THRESHOLD_SECONDS: Int = 60
        const val DEFAULT_WAIT_TICK_INTERVAL_MS: Long = 1_000L
        const val DEFAULT_DELTA_BATCH_INTERVAL_MS: Long = 16L

        internal fun extractSafeCachedLocalFilePath(previewUriString: String?): String? {
            val raw = previewUriString?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (raw.startsWith("content://", ignoreCase = true)) return null
            val path = when {
                raw.startsWith("file://", ignoreCase = true) -> runCatching { Uri.parse(raw).path }.getOrNull()
                raw.startsWith("/") -> raw
                else -> null
            } ?: return null
            return path.takeIf { File(it).isFile }
        }

        internal fun toPersistedAttachments(
            attachments: List<DraftImageAttachment>,
        ): List<PersistedDraftAttachment> = attachments.mapNotNull { att ->
            if (att.isUploading) return@mapNotNull null
            val cachedPath = extractSafeCachedLocalFilePath(att.previewUriString)
            val candidate = PersistedDraftAttachment(
                localId = att.localId,
                displayName = att.displayName,
                mime = att.mime,
                cachedLocalFilePath = cachedPath,
                remoteAttachment = att.remoteAttachment,
                isFileAttachment = att.isFileAttachment,
                sizeBytes = att.sizeBytes,
                fileRefText = att.fileRefText,
            )
            candidate.takeIf { it.isEligibleForPersistence }
        }

        internal fun fromPersistedAttachments(
            persisted: List<PersistedDraftAttachment>,
        ): List<DraftImageAttachment> = persisted.mapNotNull { item ->
            val validCachePath = item.cachedLocalFilePath?.takeIf { File(it).isFile }
            if (item.remoteAttachment == null && item.fileRefText.isNullOrBlank() && validCachePath == null) {
                return@mapNotNull null
            }
            DraftImageAttachment(
                localId = item.localId,
                displayName = item.displayName,
                mime = item.mime,
                previewUriString = validCachePath?.let { Uri.fromFile(File(it)).toString() },
                isUploading = false,
                remoteAttachment = item.remoteAttachment,
                isFileAttachment = item.isFileAttachment,
                sizeBytes = item.sizeBytes,
                fileRefText = item.fileRefText,
            )
        }

        /**
         * Builds the canonical `session.mutate(operation = "model")` payload. Every entry must be
         * a non-empty string per Hermes's `ModelPick` validator (`persistence/authority/runtime.py`).
         */
        fun buildModelMutationPayload(
            modelId: String,
            providerSlug: String? = null,
            confirmToken: String? = null,
        ): JsonObject = JsonObject(
            buildMap {
                put("model", JsonPrimitive(modelId.trim()))
                providerSlug?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    put("provider", JsonPrimitive(it))
                }
                confirmToken?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    put("confirm", JsonPrimitive(it))
                }
            },
        )

        /** Rebuilds composer entries for attachments that were already uploaded. */
        fun restoredDraftAttachments(attachments: List<CanonicalAttachment>): List<DraftImageAttachment> =
            attachments.mapIndexedNotNull { idx, remote ->
                remote.path.takeIf { it.isNotBlank() }?.let { path ->
                    DraftImageAttachment(
                        localId = "restored_${idx}_${path.hashCode()}",
                        displayName = path.substringAfterLast('/').ifBlank { "image" },
                        mime = remote.mime.ifBlank { "image/jpeg" },
                        isUploading = false,
                        remoteAttachment = remote,
                    )
                }
            }
    }
}

// ── Pure Transcript & Turn-Segment Reducers ──────────────────────────────────────────────────────

internal fun insertOrMergeAdmittedUserMessage(
    timeline: List<TimelineItem>,
    candidate: TimelineItem.UserMessage,
): List<TimelineItem> {
    fun mergeUser(existing: TimelineItem.UserMessage): TimelineItem.UserMessage = existing.copy(
        rowId = candidate.rowId ?: existing.rowId,
        submissionId = existing.submissionId ?: candidate.submissionId,
        attachments = existing.attachments.ifEmpty { candidate.attachments },
    )

    if (candidate.rowId != null) {
        val rowIdx = timeline.indexOfLast { (it as? TimelineItem.UserMessage)?.rowId == candidate.rowId }
        if (rowIdx >= 0) {
            return timeline.toMutableList().apply {
                this[rowIdx] = mergeUser(this[rowIdx] as TimelineItem.UserMessage)
            }
        }
    }

    if (!candidate.submissionId.isNullOrBlank()) {
        val subIdx = timeline.indexOfLast {
            (it as? TimelineItem.UserMessage)?.submissionId == candidate.submissionId
        }
        if (subIdx >= 0) {
            return timeline.toMutableList().apply {
                this[subIdx] = mergeUser(this[subIdx] as TimelineItem.UserMessage)
            }
        }
    }

    val lastItem = timeline.lastOrNull()
    val candidateTrimmed = candidate.text.trim()
    val tailUserIdx = when {
        lastItem is TimelineItem.UserMessage -> timeline.lastIndex
        lastItem is TimelineItem.AssistantTurn && lastItem.isTurnStreaming &&
            timeline.getOrNull(timeline.lastIndex - 1) is TimelineItem.UserMessage -> timeline.lastIndex - 1
        else -> -1
    }
    if (tailUserIdx >= 0) {
        val tailUser = timeline[tailUserIdx] as TimelineItem.UserMessage
        if (tailUser.rowId == null && tailUser.text.trim() == candidateTrimmed) {
            return timeline.toMutableList().apply {
                this[tailUserIdx] = mergeUser(tailUser)
            }
        }
    }

    return if (lastItem is TimelineItem.AssistantTurn && lastItem.isTurnStreaming) {
        timeline.dropLast(1) + candidate + lastItem
    } else {
        timeline + candidate
    }
}

internal fun mergeTranscriptWithUnpersistedTail(
    mappedItems: List<TimelineItem>,
    currentTimeline: List<TimelineItem>,
    isSessionRunning: Boolean = false,
    recentAdmittedSubmissionIds: Set<String> = emptySet(),
): List<TimelineItem> {
    val lastItem = currentTimeline.lastOrNull() ?: return mappedItems
    val existingRowIds = mappedItems.mapNotNull { (it as? TimelineItem.UserMessage)?.rowId }.toSet()
    val lastMappedUser = mappedItems.lastOrNull { it is TimelineItem.UserMessage } as? TimelineItem.UserMessage

    fun unpersistedUserOrNull(item: TimelineItem?): TimelineItem.UserMessage? {
        val user = item as? TimelineItem.UserMessage ?: return null
        if (user.rowId != null && user.rowId in existingRowIds) return null
        val isFreshLocal = user.rowId == null ||
            (isSessionRunning && user.submissionId != null) ||
            (user.submissionId != null && user.submissionId in recentAdmittedSubmissionIds)
        if (!isFreshLocal) return null
        val alreadyAtTranscriptTail = lastMappedUser != null &&
            ((user.rowId != null && user.rowId == lastMappedUser.rowId) ||
                lastMappedUser.text.trim() == user.text.trim())
        return if (alreadyAtTranscriptTail) null else user
    }

    return if (isSessionRunning && lastItem is TimelineItem.AssistantTurn && lastItem.isTurnStreaming) {
        val precedingUser = unpersistedUserOrNull(currentTimeline.getOrNull(currentTimeline.lastIndex - 1))
        if (precedingUser != null) mappedItems + precedingUser + lastItem else mappedItems + lastItem
    } else {
        val trailingUser = unpersistedUserOrNull(lastItem)
        if (trailingUser != null) mappedItems + trailingUser else mappedItems
    }
}

internal fun normalizeChronologicalOrder(rows: List<StoredTranscriptRow>): List<StoredTranscriptRow> {
    if (rows.size < 2) return rows
    val firstId = rows.first().rowId
    val lastId = rows.last().rowId
    if (firstId != null && lastId != null && firstId != lastId) {
        return if (firstId > lastId) rows.asReversed() else rows
    }
    val firstTs = rows.first().timestamp
    val lastTs = rows.last().timestamp
    if (firstTs != null && lastTs != null && firstTs > lastTs) {
        return rows.asReversed()
    }
    return rows
}

internal data class TimelineMappingResult(
    val items: List<TimelineItem>,
    val rowIdRangesByKey: Map<String, LongRange>,
)

internal fun mapStoredRowsToTimeline(
    rows: List<StoredTranscriptRow>,
    keyPrefix: String,
): List<TimelineItem> = mapStoredRowsToTimelineWithRanges(rows, keyPrefix).items

internal fun mapStoredRowsToTimelineWithRanges(
    rows: List<StoredTranscriptRow>,
    keyPrefix: String,
): TimelineMappingResult {
    val items = mutableListOf<TimelineItem>()
    val rowIdRangesByKey = mutableMapOf<String, LongRange>()
    var pendingAssistantParts = mutableListOf<AssistantTurnPart>()
    var pendingReasoning = ""
    var pendingTurnKey = ""
    var pendingMemoryNote: String? = null
    var pendingTurnFirstRowId: Long? = null
    var pendingTurnLastRowId: Long? = null
    var counter = 0
    val seenKeys = HashSet<String>()

    fun nextUniqueKey(baseKey: String): String {
        var candidate = baseKey
        while (!seenKeys.add(candidate)) {
            candidate = "${baseKey}_${counter++}"
        }
        return candidate
    }

    fun flushAssistantTurn() {
        if (pendingAssistantParts.isEmpty() && pendingReasoning.isBlank()) {
            pendingTurnFirstRowId = null
            pendingTurnLastRowId = null
            return
        }
        val turnKey = nextUniqueKey(pendingTurnKey.ifBlank { "${keyPrefix}_ast_${counter++}" })
        items += TimelineItem.AssistantTurn(
            itemKey = turnKey,
            turnId = pendingTurnKey.ifBlank { "hist_${counter}" },
            reasoning = pendingReasoning,
            isReasoningStreaming = false,
            isTurnStreaming = false,
            parts = pendingAssistantParts.toList(),
            memoryUpdateNote = pendingMemoryNote,
        )
        val first = pendingTurnFirstRowId
        val last = pendingTurnLastRowId
        if (first != null && last != null) {
            rowIdRangesByKey[turnKey] = minOf(first, last)..maxOf(first, last)
        }
        pendingAssistantParts = mutableListOf()
        pendingReasoning = ""
        pendingTurnKey = ""
        pendingMemoryNote = null
        pendingTurnFirstRowId = null
        pendingTurnLastRowId = null
    }

    fun noteTurnRowId(rowId: Long?) {
        if (rowId == null) return
        if (pendingTurnFirstRowId == null) pendingTurnFirstRowId = rowId
        pendingTurnLastRowId = rowId
    }

    for ((idx, row) in rows.withIndex()) {
        val stableId = row.rowId?.toString() ?: "${idx}_${counter++}"
        if (row.rowKind == "compaction" || row.displayKind == "compaction") {
            flushAssistantTurn()
            val itemKey = nextUniqueKey("${keyPrefix}_compact_$stableId")
            items += TimelineItem.CompactionDivider(
                itemKey = itemKey,
                compactedMessages = row.compactedMessages,
            )
            row.rowId?.let { rowIdRangesByKey[itemKey] = it..it }
            continue
        }

        val effectiveRole = when {
            row.role.isNotBlank() -> row.role.lowercase()
            row.rowKind.equals("tool", ignoreCase = true) -> "tool"
            else -> ""
        }
        when (effectiveRole) {
            "user" -> {
                flushAssistantTurn()
                val text = extractMessageText(row.text, row.content)
                val attachments = extractStoredUserAttachments(row.content, row.text)
                if (text.isNotBlank() || attachments.isNotEmpty()) {
                    val itemKey = nextUniqueKey("${keyPrefix}_usr_$stableId")
                    items += TimelineItem.UserMessage(
                        itemKey = itemKey,
                        text = text,
                        attachments = attachments,
                        rowId = row.rowId,
                    )
                    row.rowId?.let { rowIdRangesByKey[itemKey] = it..it }
                }
            }

            "tool" -> {
                noteTurnRowId(row.rowId)
                if (pendingTurnKey.isBlank()) {
                    pendingTurnKey = "${keyPrefix}_ast_$stableId"
                }
                val resolvedToolName = row.name?.takeIf { it.isNotBlank() }
                    ?: row.labels?.firstOrNull()?.name?.takeIf { it.isNotBlank() }
                    ?: "tool"
                pendingMemoryNote = mergeMemoryUpdateNote(
                    existing = pendingMemoryNote,
                    detected = detectMemoryOrSkillUpdate(toolName = resolvedToolName),
                )
                val pingMeta = parseAgentPingMeta(
                    toolName = resolvedToolName,
                    args = row.args,
                    argsText = row.context,
                    result = row.content,
                )
                val delegateMeta = parseDelegateTaskMeta(
                    toolName = resolvedToolName,
                    args = row.args,
                    argsText = row.context,
                    result = row.content,
                    resultText = row.text,
                )
                val resolvedOutput = if (pingMeta != null) {
                    extractAgentPingReply(
                        result = row.content,
                        resultText = row.text?.takeIf { it.isNotBlank() },
                        summary = null,
                    ) ?: extractMessageText(row.text, row.content).takeIf { it.isNotBlank() }
                } else {
                    extractMessageText(row.text, row.content).takeIf { it.isNotBlank() }
                }
                val toolItem = ToolCallItem(
                    id = row.toolCallId?.takeIf { it.isNotBlank() } ?: "tool_$stableId",
                    name = resolvedToolName,
                    argSummary = pingMeta?.question?.takeIf { it.isNotBlank() }
                        ?: delegateMeta?.tasks?.firstOrNull()?.goal?.takeIf { it.isNotBlank() }
                        ?: summarizeToolArgs(row.args, row.context),
                    status = if ((pingMeta != null || delegateMeta != null) && isToolErrorResult(row.content)) {
                        ToolExecutionStatus.FAILED
                    } else {
                        ToolExecutionStatus.COMPLETED
                    },
                    outputPreview = resolvedOutput,
                    pingMeta = pingMeta,
                    inputText = formatToolInputText(row.args, row.context),
                    delegateMeta = delegateMeta,
                    rowId = row.rowId,
                    outputTruncated = row.truncated == true,
                )
                val lastPart = pendingAssistantParts.lastOrNull()
                if (lastPart is AssistantTurnPart.ToolGroup) {
                    pendingAssistantParts[pendingAssistantParts.lastIndex] =
                        lastPart.copy(tools = lastPart.tools + toolItem)
                } else {
                    pendingAssistantParts += AssistantTurnPart.ToolGroup(
                        partId = "${pendingTurnKey}_tg_${pendingAssistantParts.size}",
                        tools = listOf(toolItem),
                    )
                }
            }

            "assistant" -> {
                noteTurnRowId(row.rowId)
                if (pendingTurnKey.isBlank()) {
                    pendingTurnKey = "${keyPrefix}_ast_$stableId"
                }
                if (!row.reasoning.isNullOrBlank()) {
                    pendingReasoning = if (pendingReasoning.isBlank()) {
                        row.reasoning!!
                    } else {
                        "$pendingReasoning\n${row.reasoning}"
                    }
                }
                val text = extractMessageText(row.text, row.content)
                if (text.isNotBlank()) {
                    pendingAssistantParts += AssistantTurnPart.ProseSegment(
                        partId = "${pendingTurnKey}_p_${pendingAssistantParts.size}",
                        segmentIndex = pendingAssistantParts.count { it is AssistantTurnPart.ProseSegment },
                        rawText = text,
                        isSealed = true,
                    )
                }
            }
        }
    }

    flushAssistantTurn()
    return TimelineMappingResult(items = items, rowIdRangesByKey = rowIdRangesByKey)
}

internal fun mapTranscriptMessagesToTimeline(messages: List<TranscriptMessage>): List<TimelineItem> =
    mapTranscriptMessagesToTimelineWithRanges(messages).items

internal fun mapTranscriptMessagesToTimelineWithRanges(messages: List<TranscriptMessage>): TimelineMappingResult {
    val storedRows = messages.mapIndexed { index, msg ->
        StoredTranscriptRow(
            rowKind = if (msg.displayKind == "compaction") "compaction" else "message",
            role = msg.role,
            text = msg.text,
            content = msg.content,
            toolCallId = msg.toolCallId,
            timestamp = msg.timestamp,
            rowId = msg.rowId ?: index.toLong(),
            displayKind = msg.displayKind,
            displayMetadata = msg.displayMetadata,
            name = msg.name,
            context = msg.context,
            args = msg.args,
            labels = msg.labels,
            reasoning = msg.reasoning,
        )
    }
    return mapStoredRowsToTimelineWithRanges(storedRows, keyPrefix = "snap")
}

internal fun collectBoardOccurrenceKeys(timeline: List<TimelineItem>): Set<String> =
    collectBoardOccurrences(timeline).mapTo(LinkedHashSet()) { it.occurrenceKey }

/** Every `::blocks{...}` occurrence in the timeline, in transcript reading order. */
internal fun collectBoardOccurrences(timeline: List<TimelineItem>): List<LivingBoardOccurrence> {
    val occurrences = ArrayList<LivingBoardOccurrence>()
    for (item in timeline) {
        if (item is TimelineItem.AssistantTurn) {
            for (part in item.parts) {
                when (part) {
                    is AssistantTurnPart.ProseSegment -> {
                        // Deltas re-run this on every timeline change; skip prose that cannot hold a tag.
                        if (!part.rawText.contains(GenUiDirectiveParser.DIRECTIVE_PREFIX)) continue
                        val segments = GenUiDirectiveParser.parse(
                            text = part.rawText,
                            isStreaming = item.isTurnStreaming && !part.isSealed,
                        )
                        segments.forEachIndexed { segIdx, seg ->
                            if (seg is MessageSegment.GenUiBoard) {
                                occurrences += LivingBoardOccurrence(
                                    occurrenceKey = "${part.partId}_seg_${segIdx}_${seg.blockId}",
                                    blockId = seg.blockId,
                                )
                            }
                        }
                    }
                    is AssistantTurnPart.PluginBoard -> {
                        occurrences += LivingBoardOccurrence(
                            occurrenceKey = "${part.partId}_plugin_${part.blockId}",
                            blockId = part.blockId,
                        )
                    }
                    is AssistantTurnPart.ToolGroup -> Unit
                }
            }
        }
    }
    return occurrences
}

private fun TimelineItem.AssistantTurn.currentProseSegmentIndex(): Int {
    val lastProse = parts.lastOrNull() as? AssistantTurnPart.ProseSegment
    if (lastProse != null && !lastProse.isSealed) {
        return lastProse.segmentIndex
    }
    val maxExisting = parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
        .maxOfOrNull { it.segmentIndex }
    return if (maxExisting == null) 0 else maxExisting + 1
}

private fun TimelineItem.AssistantTurn.appendProseDelta(
    segmentIndex: Int,
    delta: String,
): TimelineItem.AssistantTurn {
    if (delta.isEmpty()) return this
    val existingIdx = parts.indexOfLast {
        it is AssistantTurnPart.ProseSegment && it.segmentIndex == segmentIndex && !it.isSealed
    }
    val updatedParts = if (existingIdx >= 0) {
        parts.toMutableList().apply {
            val target = this[existingIdx] as AssistantTurnPart.ProseSegment
            this[existingIdx] = target.withAppendedDelta(delta)
        }
    } else {
        parts + AssistantTurnPart.ProseSegment(
            partId = "${itemKey}_p_${parts.size}_s$segmentIndex",
            segmentIndex = segmentIndex,
            rawText = delta,
            isSealed = false,
        )
    }
    return copy(parts = updatedParts)
}

private fun TimelineItem.AssistantTurn.sealProseSegment(segmentIndex: Int): TimelineItem.AssistantTurn =
    copy(
        parts = parts.map { part ->
            if (part is AssistantTurnPart.ProseSegment && part.segmentIndex == segmentIndex) {
                part.copy(isSealed = true)
            } else {
                part
            }
        },
    )

private fun TimelineItem.AssistantTurn.sealTrailingProse(): TimelineItem.AssistantTurn {
    val last = parts.lastOrNull() as? AssistantTurnPart.ProseSegment ?: return this
    if (last.isSealed) return this
    return copy(parts = parts.dropLast(1) + last.copy(isSealed = true))
}

private fun TimelineItem.AssistantTurn.upsertToolInTrailingGroup(
    candidate: ToolCallItem,
    matchGeneratingByName: Boolean,
): TimelineItem.AssistantTurn {
    val last = parts.lastOrNull()
    if (last is AssistantTurnPart.ToolGroup) {
        val existingTools = last.tools.toMutableList()
        val matchIdx = existingTools.indexOfLast { existing ->
            existing.id == candidate.id ||
                (matchGeneratingByName &&
                    existing.status == ToolExecutionStatus.GENERATING &&
                    existing.name == candidate.name)
        }
        if (matchIdx >= 0) {
            existingTools[matchIdx] = candidate
        } else {
            existingTools += candidate
        }
        return copy(parts = parts.dropLast(1) + last.copy(tools = existingTools))
    }
    return copy(
        parts = parts + AssistantTurnPart.ToolGroup(
            partId = "${itemKey}_tg_${parts.size}",
            tools = listOf(candidate),
        ),
    )
}

private fun TimelineItem.AssistantTurn.updateMatchingTool(
    toolId: String,
    toolName: String,
    updater: (ToolCallItem) -> ToolCallItem,
): TimelineItem.AssistantTurn {
    var matched = false
    val updatedParts = parts.asReversed().map { part ->
        if (!matched && part is AssistantTurnPart.ToolGroup) {
            val revTools = part.tools.asReversed().toMutableList()
            val idx = revTools.indexOfFirst { t ->
                (toolId.isNotBlank() && t.id == toolId) ||
                    (toolId.isBlank() && toolName.isNotBlank() && t.name == toolName && t.isRunning)
            }.let { firstMatch ->
                if (firstMatch >= 0) {
                    firstMatch
                } else {
                    revTools.indexOfFirst { t -> t.isRunning && (toolName.isBlank() || t.name == toolName) }
                }
            }
            if (idx >= 0) {
                matched = true
                revTools[idx] = updater(revTools[idx])
                part.copy(tools = revTools.asReversed())
            } else {
                part
            }
        } else {
            part
        }
    }.asReversed()
    return copy(parts = updatedParts)
}

private fun TimelineItem.AssistantTurn.appendPluginBoardIfAbsent(
    blockId: String,
): TimelineItem.AssistantTurn {
    val normalized = blockId.trim().lowercase()
    val alreadyPresent = parts.any { part ->
        when (part) {
            is AssistantTurnPart.PluginBoard -> part.blockId == normalized
            is AssistantTurnPart.ProseSegment ->
                GenUiDirectiveParser.parse(part.rawText, isStreaming = false)
                    .any { it is MessageSegment.GenUiBoard && it.blockId == normalized }
            is AssistantTurnPart.ToolGroup -> false
        }
    }
    if (alreadyPresent) return this
    return copy(
        parts = parts + AssistantTurnPart.PluginBoard(
            partId = "${itemKey}_pb_${parts.size}",
            blockId = normalized,
        ),
    )
}

private fun TimelineItem.AssistantTurn.settleStreamingTurn(): TimelineItem.AssistantTurn = copy(
    isTurnStreaming = false,
    isReasoningStreaming = false,
    parts = parts.map { part ->
        when (part) {
            is AssistantTurnPart.ProseSegment -> part.copy(isSealed = true)
            is AssistantTurnPart.ToolGroup -> part.copy(
                tools = part.tools.map { tool ->
                    if (tool.isRunning) tool.copy(status = ToolExecutionStatus.COMPLETED) else tool
                },
            )
            is AssistantTurnPart.PluginBoard -> part
        }
    },
)

private fun TimelineItem.AssistantTurn.concatenatedProse(): String =
    parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
        .joinToString("\n") { it.rawText }

private fun TimelineItem.AssistantTurn.replaceOrAppendFinalProse(
    finalText: String,
    replaceExisting: Boolean,
): TimelineItem.AssistantTurn {
    val nonProse = if (replaceExisting) {
        parts.filterNot { it is AssistantTurnPart.ProseSegment }
    } else {
        parts
    }
    return copy(
        parts = nonProse + AssistantTurnPart.ProseSegment(
            partId = "${itemKey}_p_final",
            segmentIndex = currentProseSegmentIndex(),
            rawText = finalText,
            isSealed = true,
        ),
    )
}

private fun Usage.toContextUsageSummary(
    contextLengthOverride: Long?,
    modelOverride: String?,
): ContextUsageSummary = ContextUsageSummary(
    contextPercent = contextPercent,
    contextUsedTokens = contextUsed ?: prompt.takeIf { it > 0L },
    contextMaxTokens = contextMax ?: contextLengthOverride,
    promptTokens = if (prompt > 0L) prompt else input,
    completionTokens = if (completion > 0L) completion else output,
    model = model.ifBlank { modelOverride.orEmpty() },
)

private fun extractMessageText(
    directText: String?,
    content: JsonElement?,
): String {
    if (!directText.isNullOrEmpty()) return directText
    return when (content) {
        null -> ""
        is JsonPrimitive -> content.contentOrNull.orEmpty()
        is JsonArray -> content.mapNotNull { part ->
            val obj = part as? JsonObject ?: return@mapNotNull null
            val type = (obj["type"] as? JsonPrimitive)?.contentOrNull
            if (type == null || type == "text" || type == "input_text" || type == "output_text") {
                (obj["text"] as? JsonPrimitive)?.contentOrNull
            } else {
                null
            }
        }.joinToString("\n")
        else -> ""
    }
}

internal fun extractStoredUserAttachments(
    content: JsonElement?,
    directText: String?,
): List<CanonicalAttachment> {
    val result = mutableListOf<CanonicalAttachment>()
    val seenPaths = mutableSetOf<String>()

    fun addAttachment(rawPath: String?, rawMime: String?, fallbackMime: String) {
        val cleanPath = rawPath?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (!seenPaths.add(cleanPath)) return
        val mime = rawMime?.trim()?.takeIf { it.isNotEmpty() }
            ?: guessAttachmentMime(cleanPath, fallbackMime)
        result += CanonicalAttachment(path = cleanPath, mime = mime)
    }

    if (content is JsonArray) {
        for (element in content) {
            val obj = element as? JsonObject ?: continue
            val type = (obj["type"] as? JsonPrimitive)?.contentOrNull?.lowercase().orEmpty()
            when (type) {
                "image_url", "input_image" -> {
                    val imageUrlElem = obj["image_url"]
                    val url = when (imageUrlElem) {
                        is JsonObject -> (imageUrlElem["url"] as? JsonPrimitive)?.contentOrNull
                        is JsonPrimitive -> imageUrlElem.contentOrNull
                        else -> (obj["url"] as? JsonPrimitive)?.contentOrNull
                            ?: (obj["path"] as? JsonPrimitive)?.contentOrNull
                    }
                    val mime = (obj["mime"] as? JsonPrimitive)?.contentOrNull
                        ?: (obj["mime_type"] as? JsonPrimitive)?.contentOrNull
                        ?: (obj["media_type"] as? JsonPrimitive)?.contentOrNull
                    addAttachment(url, mime, fallbackMime = "image/*")
                }
                "image" -> {
                    val path = (obj["path"] as? JsonPrimitive)?.contentOrNull
                        ?: (obj["url"] as? JsonPrimitive)?.contentOrNull
                        ?: (obj["source"] as? JsonObject)?.let { src ->
                            (src["url"] as? JsonPrimitive)?.contentOrNull
                                ?: (src["path"] as? JsonPrimitive)?.contentOrNull
                                ?: (src["data"] as? JsonPrimitive)?.contentOrNull?.let { data ->
                                    val mt = (src["media_type"] as? JsonPrimitive)?.contentOrNull ?: "image/png"
                                    if (data.startsWith("data:")) data else "data:$mt;base64,$data"
                                }
                        }
                    val mime = (obj["mime"] as? JsonPrimitive)?.contentOrNull
                        ?: (obj["mime_type"] as? JsonPrimitive)?.contentOrNull
                        ?: (obj["source"] as? JsonObject)?.let { (it["media_type"] as? JsonPrimitive)?.contentOrNull }
                    addAttachment(path, mime, fallbackMime = "image/*")
                }
                "media", "file" -> {
                    val path = (obj["path"] as? JsonPrimitive)?.contentOrNull
                        ?: (obj["url"] as? JsonPrimitive)?.contentOrNull
                    val mime = (obj["mime"] as? JsonPrimitive)?.contentOrNull
                        ?: (obj["mime_type"] as? JsonPrimitive)?.contentOrNull
                    addAttachment(path, mime, fallbackMime = "application/octet-stream")
                }
            }
        }
    }

    val mediaLines = directText ?: (content as? JsonPrimitive)?.contentOrNull
    if (!mediaLines.isNullOrBlank()) {
        for (line in mediaLines.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("MEDIA:", ignoreCase = true)) {
                val path = trimmed.substringAfter(':').trim()
                addAttachment(path, rawMime = null, fallbackMime = "application/octet-stream")
            }
        }
    }
    return result
}

private fun guessAttachmentMime(path: String, fallback: String): String {
    if (path.startsWith("data:", ignoreCase = true)) {
        return path.substringAfter(':').substringBefore(';').substringBefore(',').ifBlank { fallback }
    }
    val lower = path.substringBefore('?').substringBefore('#').lowercase()
    return when {
        lower.endsWith(".png") -> "image/png"
        lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
        lower.endsWith(".webp") -> "image/webp"
        lower.endsWith(".gif") -> "image/gif"
        lower.endsWith(".svg") -> "image/svg+xml"
        lower.endsWith(".pdf") -> "application/pdf"
        else -> fallback
    }
}

private fun summarizeToolArgs(
    args: JsonObject?,
    fallback: String?,
): String {
    if (args != null && args.isNotEmpty()) {
        val pairs = args.entries.take(2).map { (k, v) ->
            val rawVal = when (v) {
                is JsonPrimitive -> v.content
                else -> v.toString()
            }.replace('\n', ' ').take(48)
            "$k=$rawVal"
        }
        return pairs.joinToString(", ")
    }
    return fallback?.trim()?.replace('\n', ' ')?.take(72).orEmpty()
}

private fun formatToolInputText(
    args: JsonObject?,
    fallback: String?,
): String? {
    if (args != null && args.isNotEmpty()) {
        return args.entries.joinToString("\n") { (k, v) ->
            val value = when (v) {
                is JsonPrimitive -> v.content
                else -> v.toString()
            }
            "$k: $value"
        }.take(4_000)
    }
    return fallback?.trim()?.takeIf { it.isNotEmpty() }?.take(4_000)
}

internal fun parseDelegateTaskMeta(
    toolName: String,
    args: JsonObject?,
    argsText: String?,
    result: JsonElement? = null,
    resultText: String? = null,
): DelegateTaskMeta? {
    if (!isDelegateTaskToolName(toolName)) return null
    val resolvedArgs = args ?: argsText
        ?.trim()
        ?.takeIf { it.startsWith("{") }
        ?.let { raw -> runCatching { HyloJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() }
    val resolvedResult = (result as? JsonObject) ?: resultText
        ?.trim()
        ?.takeIf { it.startsWith("{") }
        ?.let { raw -> runCatching { HyloJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() }

    fun JsonObject?.firstString(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key ->
            (this?.get(key) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }

    val tasks = mutableListOf<DelegateSubtaskItem>()
    val resultTasks = (resolvedResult?.get("results") as? JsonArray)
        ?: (resolvedResult?.get("tasks") as? JsonArray)
    val argTasks = resolvedArgs?.get("tasks") as? JsonArray

    val maxCount = maxOf(argTasks?.size ?: 0, resultTasks?.size ?: 0)
    if (maxCount > 0) {
        for (index in 0 until maxCount) {
            val aObj = argTasks?.getOrNull(index) as? JsonObject
            val rObj = resultTasks?.getOrNull(index) as? JsonObject
            val goal = rObj.firstString("goal", "task", "prompt")
                ?: aObj.firstString("goal", "task", "prompt")
                ?: "Subagent task ${index + 1}"
            val statusStr = rObj.firstString("status")?.lowercase()
            val status = when {
                statusStr == "failed" || statusStr == "error" || !rObj.firstString("error").isNullOrBlank() ->
                    ToolExecutionStatus.FAILED
                statusStr == "completed" || statusStr == "done" || statusStr == "ok" || rObj != null ->
                    ToolExecutionStatus.COMPLETED
                else -> ToolExecutionStatus.RUNNING
            }
            val subId = rObj.firstString("subagent_id", "id")
            val childSid = rObj.firstString("child_session_id", "session_id", "transcript_id")
            tasks += DelegateSubtaskItem(
                key = subId ?: childSid ?: "subtask_$index",
                goal = goal,
                subagentId = subId,
                childSessionId = childSid,
                model = rObj.firstString("model") ?: aObj.firstString("model"),
                status = status,
                summary = rObj.firstString("summary", "result", "output", "error"),
                durationSeconds = (rObj?.get("duration_s") as? JsonPrimitive)?.doubleOrNull,
                toolCount = (rObj?.get("tool_count") as? JsonPrimitive)?.intOrNull,
            )
        }
    } else {
        val singleGoal = resolvedResult.firstString("goal", "task", "prompt")
            ?: resolvedArgs.firstString("goal", "task", "prompt")
            ?: argsText?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("{") }
        if (singleGoal != null) {
            val statusStr = resolvedResult.firstString("status")?.lowercase()
            val status = when {
                statusStr == "failed" || statusStr == "error" || !resolvedResult.firstString("error").isNullOrBlank() ->
                    ToolExecutionStatus.FAILED
                statusStr == "completed" || statusStr == "done" || statusStr == "ok" || resolvedResult != null ->
                    ToolExecutionStatus.COMPLETED
                else -> ToolExecutionStatus.RUNNING
            }
            val subId = resolvedResult.firstString("subagent_id", "id")
            val childSid = resolvedResult.firstString("child_session_id", "session_id", "transcript_id")
            tasks += DelegateSubtaskItem(
                key = subId ?: childSid ?: "subtask_0",
                goal = singleGoal,
                subagentId = subId,
                childSessionId = childSid,
                model = resolvedResult.firstString("model") ?: resolvedArgs.firstString("model"),
                status = status,
                summary = resolvedResult.firstString("summary", "result", "output", "error")
                    ?: resultText?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("{") },
                durationSeconds = (resolvedResult?.get("duration_s") as? JsonPrimitive)?.doubleOrNull,
                toolCount = (resolvedResult?.get("tool_count") as? JsonPrimitive)?.intOrNull,
            )
        }
    }
    return DelegateTaskMeta(tasks = tasks)
}

internal fun mergeDelegateTaskMeta(
    existing: DelegateTaskMeta?,
    incoming: DelegateTaskMeta?,
): DelegateTaskMeta? {
    if (existing == null) return incoming
    if (incoming == null) return existing
    if (incoming.tasks.isEmpty()) return existing
    if (existing.tasks.isEmpty()) return incoming
    val merged = incoming.tasks.mapIndexed { idx, inc ->
        val prev = existing.tasks.firstOrNull {
            (inc.subagentId != null && it.subagentId == inc.subagentId) ||
                (inc.childSessionId != null && it.childSessionId == inc.childSessionId) ||
                it.goal == inc.goal
        } ?: existing.tasks.getOrNull(idx)
        if (prev == null) inc
        else inc.copy(
            goal = inc.goal.ifBlank { prev.goal },
            subagentId = inc.subagentId ?: prev.subagentId,
            childSessionId = inc.childSessionId ?: prev.childSessionId,
            model = inc.model ?: prev.model,
            summary = inc.summary ?: prev.summary,
            durationSeconds = inc.durationSeconds ?: prev.durationSeconds,
            toolCount = inc.toolCount ?: prev.toolCount,
        )
    }
    return DelegateTaskMeta(tasks = merged)
}

private fun summarizeJsonResult(element: JsonElement?): String? {
    if (element == null) return null
    return when (element) {
        is JsonPrimitive -> element.contentOrNull?.take(240)
        is JsonObject -> {
            val preferred = (element["summary"] as? JsonPrimitive)?.contentOrNull
                ?: (element["output"] as? JsonPrimitive)?.contentOrNull
                ?: (element["message"] as? JsonPrimitive)?.contentOrNull
                ?: (element["error"] as? JsonPrimitive)?.contentOrNull
            (preferred ?: element.toString()).take(240)
        }
        else -> element.toString().take(240)
    }
}

internal fun parseAgentPingMeta(
    toolName: String,
    args: JsonObject?,
    argsText: String?,
    result: JsonElement? = null,
): AgentPingToolMeta? {
    if (!isAgentPingToolName(toolName)) return null
    val resolvedArgs = args ?: argsText
        ?.trim()
        ?.takeIf { it.startsWith("{") }
        ?.let { raw -> runCatching { HyloJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() }
    val resultObj = result as? JsonObject

    fun JsonObject?.firstString(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key ->
            (this?.get(key) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }

    val targetProfile = resolvedArgs.firstString("target_profile", "target", "profile", "teammate")
        ?: resultObj.firstString("target_profile", "target", "profile", "teammate")
        ?: "teammate"
    val question = resolvedArgs.firstString("question", "prompt", "message")
        ?: argsText?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("{") }
        ?: ""
    val contextSummary = resolvedArgs.firstString("context_summary", "context")
    val readOnly = ((resolvedArgs?.get("read_only") ?: resultObj?.get("read_only")) as? JsonPrimitive)?.let { prim ->
        prim.booleanOrNull ?: prim.contentOrNull?.lowercase()?.let { raw ->
            when (raw) {
                "false", "0", "no" -> false
                "true", "1", "yes" -> true
                else -> null
            }
        }
    } ?: true
    val callChain = ((resultObj?.get("call_chain") ?: resolvedArgs?.get("call_chain")) as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { item -> item.isNotEmpty() } }
        .orEmpty()
    val pingSessionId = resultObj.firstString("ping_session_id")
        ?: resolvedArgs.firstString("ping_session_id")

    return AgentPingToolMeta(
        targetProfile = targetProfile,
        question = question,
        contextSummary = contextSummary,
        readOnly = readOnly,
        callChain = callChain,
        pingSessionId = pingSessionId,
    )
}

internal fun mergeAgentPingMeta(
    existing: AgentPingToolMeta?,
    incoming: AgentPingToolMeta?,
): AgentPingToolMeta? {
    if (existing == null) return incoming
    if (incoming == null) return existing
    val resolvedTarget = when {
        existing.targetProfile.isNotBlank() && existing.targetProfile != "teammate" -> existing.targetProfile
        incoming.targetProfile.isNotBlank() -> incoming.targetProfile
        else -> existing.targetProfile
    }
    return AgentPingToolMeta(
        targetProfile = resolvedTarget,
        question = existing.question.ifBlank { incoming.question },
        contextSummary = existing.contextSummary ?: incoming.contextSummary,
        readOnly = existing.readOnly && incoming.readOnly,
        callChain = if (incoming.callChain.isNotEmpty()) incoming.callChain else existing.callChain,
        pingSessionId = incoming.pingSessionId ?: existing.pingSessionId,
    )
}

internal fun extractAgentPingReply(
    result: JsonElement?,
    resultText: String?,
    summary: String?,
): String? {
    val resultObj = (result as? JsonObject) ?: resultText
        ?.trim()
        ?.takeIf { it.startsWith("{") }
        ?.let { raw -> runCatching { HyloJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() }
    if (resultObj != null) {
        val preferred = listOf("reply", "answer", "response", "text", "summary", "output", "message", "error")
            .firstNotNullOfOrNull { key ->
                (resultObj[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            }
        if (preferred != null) return preferred.take(1_200)
    }
    val rawText = resultText?.trim()?.takeIf { it.isNotEmpty() }
        ?: summary?.trim()?.takeIf { it.isNotEmpty() }
        ?: (result as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    return rawText?.take(1_200)
}

private fun isToolErrorResult(element: JsonElement?): Boolean {
    val obj = element as? JsonObject ?: return false
    val err = (obj["error"] as? JsonPrimitive)?.contentOrNull
    val exitCode = (obj["exit_code"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
    return !err.isNullOrBlank() || (exitCode != null && exitCode != 0)
}

private val MEMORY_UPDATE_TOOL_NAMES = setOf(
    "memory",
    "save_memory",
    "memory_save",
    "memory_update",
    "update_memory",
    "curate_memory",
    "user_memory",
)

private val SKILL_UPDATE_TOOL_NAMES = setOf(
    "skill_manage",
    "skills_manage",
    "manage_skills",
    "skill_create",
    "skill_update",
    "save_skill",
)

internal fun detectMemoryOrSkillUpdate(
    toolName: String?,
    eventKind: String? = null,
): String? {
    val normalizedTool = toolName.orEmpty().trim().lowercase()
    val normalizedKind = eventKind.orEmpty().trim().lowercase()
    val isMemory = normalizedTool in MEMORY_UPDATE_TOOL_NAMES ||
        (normalizedKind.isNotBlank() && "memory" in normalizedKind)
    val isSkill = normalizedTool in SKILL_UPDATE_TOOL_NAMES ||
        (normalizedKind.isNotBlank() && "skill" in normalizedKind)
    return when {
        isMemory && isSkill -> "Updated memory & skills"
        isMemory -> "Updated memory"
        isSkill -> "Updated skills"
        else -> null
    }
}

internal fun mergeMemoryUpdateNote(
    existing: String?,
    detected: String?,
): String? {
    val a = existing?.takeIf { it.isNotBlank() } ?: return detected?.takeIf { it.isNotBlank() }
    val b = detected?.takeIf { it.isNotBlank() } ?: return a
    val hasMemory = a.contains("memory", ignoreCase = true) || b.contains("memory", ignoreCase = true)
    val hasSkills = a.contains("skill", ignoreCase = true) || b.contains("skill", ignoreCase = true)
    return when {
        hasMemory && hasSkills -> "Updated memory & skills"
        hasMemory -> "Updated memory"
        hasSkills -> "Updated skills"
        else -> b
    }
}

private fun attachMemoryNoteToLatestTurn(
    timeline: List<TimelineItem>,
    note: String?,
): List<TimelineItem> {
    if (note.isNullOrBlank()) return timeline
    val last = timeline.lastOrNull() as? TimelineItem.AssistantTurn ?: return timeline
    val merged = mergeMemoryUpdateNote(last.memoryUpdateNote, note)
    if (merged == last.memoryUpdateNote) return timeline
    return timeline.dropLast(1) + last.copy(memoryUpdateNote = merged)
}

private suspend inline fun <T> runCatchingNonCancellation(
    crossinline block: suspend () -> T,
): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (err: Throwable) {
    Result.failure(err)
}

private val TOOL_OUTPUT_TRUNCATED_TAIL_REGEX = Regex(
    """(?:\[|\()(?:\d+\s+)?(?:more\s+)?(?:chars?|characters?|lines?|bytes?)\s+(?:truncated|omitted|hidden)(?:\]|\))\s*$""",
)

internal fun isLiveToolOutputTruncated(
    result: JsonElement?,
    outputPreview: String?,
): Boolean {
    val obj = result as? JsonObject
    if (obj != null) {
        if ((obj["truncated"] as? JsonPrimitive)?.booleanOrNull == true) return true
        if ((obj["output_truncated"] as? JsonPrimitive)?.booleanOrNull == true) return true
    }
    val trimmed = outputPreview?.trimEnd() ?: return false
    if (trimmed.isEmpty()) return false
    val lower = trimmed.lowercase()
    if (
        lower.endsWith("[truncated]") ||
        lower.endsWith("(truncated)") ||
        lower.endsWith("... [truncated]") ||
        lower.endsWith("… [truncated]") ||
        lower.contains("[output truncated") ||
        lower.contains("... (truncated") ||
        TOOL_OUTPUT_TRUNCATED_TAIL_REGEX.containsMatchIn(lower)
    ) {
        return true
    }
    return trimmed.length >= 160 && (trimmed.endsWith("…") || trimmed.endsWith("..."))
}

private fun List<TimelineItem>.findToolItem(
    targetToolId: String,
    targetRowId: Long?,
): ToolCallItem? {
    for (item in this) {
        if (item !is TimelineItem.AssistantTurn) continue
        for (part in item.parts) {
            if (part !is AssistantTurnPart.ToolGroup) continue
            for (tool in part.tools) {
                val matchesId = targetToolId.isNotBlank() && tool.id == targetToolId
                val matchesRow = targetRowId != null && tool.rowId == targetRowId
                if (matchesId || matchesRow) return tool
            }
        }
    }
    return null
}

private fun List<TimelineItem>.updateToolItem(
    targetToolId: String,
    targetRowId: Long?,
    updater: (ToolCallItem) -> ToolCallItem,
): List<TimelineItem> {
    var changed = false
    val next = map { item ->
        if (item !is TimelineItem.AssistantTurn) return@map item
        var turnChanged = false
        val updatedParts = item.parts.map { part ->
            if (part !is AssistantTurnPart.ToolGroup) return@map part
            var groupChanged = false
            val updatedTools = part.tools.map { existing ->
                val matchesId = targetToolId.isNotBlank() && existing.id == targetToolId
                val matchesRow = targetRowId != null && existing.rowId == targetRowId
                if (matchesId || matchesRow) {
                    val updated = updater(existing)
                    if (updated != existing) {
                        groupChanged = true
                        turnChanged = true
                        changed = true
                    }
                    updated
                } else {
                    existing
                }
            }
            if (groupChanged) part.copy(tools = updatedTools) else part
        }
        if (turnChanged) item.copy(parts = updatedParts) else item
    }
    return if (changed) next else this
}

internal fun filterDisplayableQueuedAdmissions(
    rawPending: List<CanonicalPendingAdmission>,
    isSessionRunning: Boolean,
    queueHeld: Boolean?,
    optimisticTurnAdmissionIds: Set<String> = emptySet(),
): List<CanonicalPendingAdmission> {
    val hasRunningOrBlocking = isSessionRunning ||
        rawPending.any { it.status == "started" || it.status == "unknown" }
    val queuedOnly = rawPending.filter { adm ->
        adm.status == "queued" && adm.steering != true
    }
    if (queuedOnly.isEmpty()) return emptyList()
    if (!hasRunningOrBlocking && queueHeld != true) {
        if (queuedOnly.size == 1) return emptyList()
        return queuedOnly.filterNot { it.admissionId in optimisticTurnAdmissionIds }
    }
    return queuedOnly
}
