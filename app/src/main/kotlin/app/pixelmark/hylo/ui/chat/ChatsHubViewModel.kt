package app.pixelmark.hylo.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.ChatOrganizationDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.dao.SessionTranscriptCacheDao
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.ChatFolderEntity
import app.pixelmark.hylo.core.database.entity.ChatTagEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.entity.SessionTagCrossRefEntity
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.genui.state.toGenUiGatewayTarget
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.PendingConnectionOperation
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.network.bulkDeleteSessions
import app.pixelmark.hylo.core.network.countEmptySessions
import java.util.Locale
import app.pixelmark.hylo.core.network.deleteEmptySessions
import app.pixelmark.hylo.core.network.listSessionsWithLegacyFallback as engineListSessionsWithLegacyFallback
import app.pixelmark.hylo.core.network.mutateSessionArchiveWithRetry
import app.pixelmark.hylo.core.network.mutateSessionWithConflictRetry
import app.pixelmark.hylo.core.network.searchSessions
import app.pixelmark.hylo.core.network.sendRpc
import app.pixelmark.hylo.core.protocol.CanonicalClientIdentity
import app.pixelmark.hylo.core.protocol.CanonicalCreateParams
import app.pixelmark.hylo.core.protocol.CanonicalListParams
import app.pixelmark.hylo.core.protocol.CanonicalListResult
import app.pixelmark.hylo.core.protocol.CanonicalSessionListRow
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.ConnectionTargetKinds
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.InboxListParams
import app.pixelmark.hylo.core.protocol.InboxListResult
import app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.protocol.SessionArchiveParams
import app.pixelmark.hylo.core.protocol.SessionArchiveResult
import app.pixelmark.hylo.core.protocol.SessionDeleteParams
import app.pixelmark.hylo.core.protocol.SessionDeleteResult
import app.pixelmark.hylo.core.protocol.SessionMutateParams
import app.pixelmark.hylo.core.protocol.SessionMutateResult
import app.pixelmark.hylo.core.protocol.SessionSearchHit
import app.pixelmark.hylo.core.protocol.SessionTitleParams
import app.pixelmark.hylo.core.protocol.SessionTitleResult
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import app.pixelmark.hylo.ui.common.GatewayErrorMapper
import app.pixelmark.hylo.ui.common.HubNotice
import app.pixelmark.hylo.ui.common.HubRecoveryAction
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToLong

private const val SESSIONS_CHANGED_DEBOUNCE_MS = 1_200L

private data class LocalRosterTransientState(
    val searchQuery: String = "",
    val showCronSessions: Boolean = false,
    val showBotSessions: Boolean = false,
    val showChannelsOnly: Boolean = false,
    val showOtherProfiles: Boolean = false,
    val showArchivedSessions: Boolean = false,
    val isLoading: Boolean = false,
    val isManualRefreshing: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val nextCursor: String? = null,
    val isCreatingSession: Boolean = false,
    val notice: HubNotice? = null,
    val remoteSearchResults: List<SessionSummaryEntity> = emptyList(),
    val remoteSearchSnippets: Map<String, String> = emptyMap(),
    val localTranscriptMatchKeys: Set<String> = emptySet(),
    val localSearchSnippets: Map<String, String> = emptyMap(),
    val isSearchingRemote: Boolean = false,
    val isSelectionMode: Boolean = false,
    val selectedSessionKeys: Set<String> = emptySet(),
    val isBulkOperating: Boolean = false,
    val emptySessionsCount: Int = 0,
    val unreadInboxCountByProfile: Map<String, Int> = emptyMap(),
    val openingTeammateProfile: String? = null,
    val showHiddenBots: Boolean = false,
    val showAttentionOnly: Boolean = false,
    val focusedBotProfile: String? = null,
    val collapsedBotProfiles: Set<String> = emptySet(),
    val appModeOverride: AppExperienceMode? = null,
    val pinnedTodayBoardId: String? = null,
    val pinnedTodayBoardProfile: String? = null,
    val isTodaySheetOpen: Boolean = false,
    val isTodayBoardRefreshing: Boolean = false,
    val todayBoardRefreshedThisSession: Boolean = false,
    val selectedFolderId: String? = null,
    val selectedTagIds: Set<String> = emptySet(),
    val selectedProjectId: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class ChatsHubViewModel private constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val sessionSummaryDao: SessionSummaryDao,
    private val sessionTranscriptCacheDao: SessionTranscriptCacheDao?,
    private val gatewaySessionEngine: GatewaySessionEngine,
    private val genUiLivingBoardRegistry: GenUiLivingBoardRegistry,
    private val restClient: HermesGatewayRestClient?,
    private val preferencesRepository: HyloPreferencesRepository?,
    private val pinnedBoardsManager: PinnedBoardsManager?,
    private val chatOrganizationDao: ChatOrganizationDao?,
    @Suppress("UNUSED_PARAMETER") unusedConstructorTag: Boolean,
) : ViewModel() {

    @Inject
    constructor(
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        sessionSummaryDao: SessionSummaryDao,
        sessionTranscriptCacheDao: SessionTranscriptCacheDao,
        chatOrganizationDao: ChatOrganizationDao,
        gatewaySessionEngine: GatewaySessionEngine,
        genUiLivingBoardRegistry: GenUiLivingBoardRegistry,
        restClient: HermesGatewayRestClient,
        preferencesRepository: HyloPreferencesRepository,
        pinnedBoardsManager: PinnedBoardsManager,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        sessionSummaryDao = sessionSummaryDao,
        sessionTranscriptCacheDao = sessionTranscriptCacheDao,
        gatewaySessionEngine = gatewaySessionEngine,
        genUiLivingBoardRegistry = genUiLivingBoardRegistry,
        restClient = restClient,
        preferencesRepository = preferencesRepository,
        pinnedBoardsManager = pinnedBoardsManager,
        chatOrganizationDao = chatOrganizationDao,
        unusedConstructorTag = false,
    )

    internal constructor(
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        sessionSummaryDao: SessionSummaryDao,
        gatewaySessionEngine: GatewaySessionEngine,
        genUiLivingBoardRegistry: GenUiLivingBoardRegistry,
        preferencesRepository: HyloPreferencesRepository? = null,
        pinnedBoardsManager: PinnedBoardsManager? = null,
        chatOrganizationDao: ChatOrganizationDao? = null,
        sessionTranscriptCacheDao: SessionTranscriptCacheDao? = null,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        sessionSummaryDao = sessionSummaryDao,
        sessionTranscriptCacheDao = sessionTranscriptCacheDao,
        gatewaySessionEngine = gatewaySessionEngine,
        genUiLivingBoardRegistry = genUiLivingBoardRegistry,
        restClient = null,
        preferencesRepository = preferencesRepository,
        pinnedBoardsManager = pinnedBoardsManager,
        chatOrganizationDao = chatOrganizationDao,
        unusedConstructorTag = true,
    )

    internal constructor(
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        sessionSummaryDao: SessionSummaryDao,
        gatewaySessionEngine: GatewaySessionEngine,
        genUiLivingBoardRegistry: GenUiLivingBoardRegistry,
        restClient: HermesGatewayRestClient,
        chatOrganizationDao: ChatOrganizationDao? = null,
        sessionTranscriptCacheDao: SessionTranscriptCacheDao? = null,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        sessionSummaryDao = sessionSummaryDao,
        sessionTranscriptCacheDao = sessionTranscriptCacheDao,
        gatewaySessionEngine = gatewaySessionEngine,
        genUiLivingBoardRegistry = genUiLivingBoardRegistry,
        restClient = restClient,
        preferencesRepository = null,
        pinnedBoardsManager = null,
        chatOrganizationDao = chatOrganizationDao,
        unusedConstructorTag = true,
    )

    private val transientState = MutableStateFlow(LocalRosterTransientState())
    private var manualRefreshJob: Job? = null
    private var backgroundRefreshJob: Job? = null
    private val teammateCoordinator = CanonicalTeammateCoordinator(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        gatewaySessionEngine = gatewaySessionEngine,
        sessionSummaryDao = sessionSummaryDao,
    )
    private val primaryMachineFlow: StateFlow<MachineEntity?> = machineDao.observePrimaryMachine()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null,
        )

    private val profilesFlow = primaryMachineFlow
        .map { it?.machineId }
        .distinctUntilChanged()
        .flatMapLatest { machineId ->
            if (machineId.isNullOrBlank()) {
                flowOf(emptyList<AgentProfileEntity>())
            } else {
                agentProfileDao.observeProfilesForMachine(machineId)
            }
        }

    private val effectiveAppModeFlow = combine(
        preferencesRepository?.preferences?.map { it.appMode } ?: flowOf(AppExperienceMode.CLASSIC),
        transientState.map { it.appModeOverride }.distinctUntilChanged(),
    ) { prefMode, overrideMode ->
        overrideMode ?: prefMode
    }.distinctUntilChanged()

    private val activeRosterFlow = combine(
        primaryMachineFlow.map { machine ->
            machine?.let { it.machineId to it.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME } }
        }.distinctUntilChanged(),
        combine(
            transientState.map {
                RosterObserveFlags(
                    showOtherProfiles = it.showOtherProfiles,
                    showArchived = it.showArchivedSessions,
                    focusedBotProfile = it.focusedBotProfile,
                    isSearching = it.searchQuery.trim().isNotEmpty(),
                )
            }.distinctUntilChanged(),
            effectiveAppModeFlow,
        ) { filters, appMode ->
            RosterObserveConfig(
                showOtherProfiles = filters.showOtherProfiles,
                showArchived = filters.showArchived,
                focusedBotProfile = filters.focusedBotProfile,
                appMode = appMode,
                isSearching = filters.isSearching,
            )
        }.distinctUntilChanged(),
    ) { target, cfg ->
        target to cfg
    }.flatMapLatest { (target, cfg) ->
        if (target == null) {
            flowOf(emptyList())
        } else if (cfg.focusedBotProfile != null) {
            when {
                cfg.isSearching -> sessionSummaryDao.observeRosterIncludingArchived(
                    machineId = target.first,
                    profileName = cfg.focusedBotProfile,
                )
                cfg.showArchived -> sessionSummaryDao.observeArchivedRoster(
                    machineId = target.first,
                    profileName = cfg.focusedBotProfile,
                )
                else -> sessionSummaryDao.observeActiveRoster(
                    machineId = target.first,
                    profileName = cfg.focusedBotProfile,
                )
            }
        } else {
            val multiProfile = cfg.showOtherProfiles || cfg.appMode == AppExperienceMode.BOT_FIRST
            when {
                cfg.isSearching && multiProfile -> sessionSummaryDao.observeRosterIncludingArchivedAllProfiles(
                    machineId = target.first,
                )
                cfg.isSearching -> sessionSummaryDao.observeRosterIncludingArchived(
                    machineId = target.first,
                    profileName = target.second,
                )
                cfg.showArchived && multiProfile -> sessionSummaryDao.observeArchivedRosterAllProfiles(
                    machineId = target.first,
                )
                cfg.showArchived -> sessionSummaryDao.observeArchivedRoster(
                    machineId = target.first,
                    profileName = target.second,
                )
                multiProfile -> sessionSummaryDao.observeActiveRosterAllProfiles(
                    machineId = target.first,
                )
                else -> sessionSummaryDao.observeActiveRoster(
                    machineId = target.first,
                    profileName = target.second,
                )
            }
        }
    }

    private val organizationFlow = primaryMachineFlow
        .map { it?.machineId }
        .distinctUntilChanged()
        .flatMapLatest { machineId ->
            val dao = chatOrganizationDao
            if (machineId.isNullOrBlank() || dao == null) {
                flowOf(LocalOrganizationSnapshot())
            } else {
                combine(
                    dao.observeFoldersForMachine(machineId),
                    dao.observeTagsForMachine(machineId),
                    dao.observeTagLinksForMachine(machineId),
                ) { folders, tags, links ->
                    val tagIdsByKey = HashMap<String, MutableSet<String>>()
                    for (link in links) {
                        val key = chatsSessionCompositeKey(link.profileName, link.sessionId)
                        tagIdsByKey.getOrPut(key) { LinkedHashSet() }.add(link.tagId)
                    }
                    LocalOrganizationSnapshot(
                        folders = folders,
                        tags = tags,
                        tagIdsBySessionKey = tagIdsByKey.mapValues { it.value.toSet() },
                    )
                }
            }
        }

    val uiState: StateFlow<ChatsHubUiState> = combine(
        combine(primaryMachineFlow, effectiveAppModeFlow) { machine, appMode -> machine to appMode },
        combine(profilesFlow, organizationFlow) { profiles, org -> profiles to org },
        activeRosterFlow,
        transientState,
        combine(
            gatewaySessionEngine.pendingServerRequests,
            gatewaySessionEngine.pendingConnectionOperations,
        ) { reqs, conns -> reqs to conns },
    ) { (primaryMachine, appMode), (profiles, organization), allActiveSessions, transient, (pendingRequests, pendingConnections) ->
        val profileName = primaryMachine?.activeProfileName
            ?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
            ?: MachineEntity.DEFAULT_PROFILE_NAME
        val activeProfile = profiles.firstOrNull { it.profileName == profileName }
            ?: profiles.firstOrNull()
        val displayName = activeProfile?.displayLabel()
            ?: AgentProfileEntity.formatDefaultProfileDisplayName(profileName)
        val shapeId = AgentShapeId.fromIdOrDefault(
            activeProfile?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(profileName),
        )

        val localByKey = allActiveSessions.associateBy {
            chatsSessionCompositeKey(it.profileName, it.sessionId)
        }
        val queryTrimmed = transient.searchQuery.trim()
        val focusedBot = transient.focusedBotProfile?.takeIf { appMode == AppExperienceMode.BOT_FIRST }
        val canonicalSessionKeys = profiles.mapNotNullTo(HashSet()) { p ->
            p.canonicalSessionId?.trim()?.takeIf { it.isNotEmpty() }?.let { sid ->
                chatsSessionCompositeKey(p.profileName, sid)
            }
        }
        val validFolderIds = organization.folders.mapTo(HashSet()) { it.folderId }
        val activeSelectedFolderId = transient.selectedFolderId?.takeIf { it in validFolderIds }
        val matchingFolderIds: Set<String>? = activeSelectedFolderId?.let { selectedId ->
            buildSet {
                add(selectedId)
                organization.folders
                    .filter { it.parentFolderId == selectedId }
                    .forEach { add(it.folderId) }
            }
        }
        val validTagIds = organization.tags.mapTo(HashSet()) { it.tagId }
        val activeSelectedTagIds = transient.selectedTagIds.filterTo(LinkedHashSet()) { it in validTagIds }
        val availableProjects = allActiveSessions
            .mapNotNull { row ->
                val pid = row.projectId?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val pname = row.projectName?.trim()?.takeIf { it.isNotEmpty() } ?: pid
                CachedGatewayProject(projectId = pid, projectName = pname)
            }
            .distinctBy { it.projectId }
            .sortedBy { it.projectName.lowercase(Locale.ROOT) }
        val validProjectIds = availableProjects.mapTo(HashSet()) { it.projectId }
        val activeSelectedProjectId = transient.selectedProjectId?.takeIf { it in validProjectIds }
        val hasOrganizationFilter = activeSelectedFolderId != null ||
            activeSelectedTagIds.isNotEmpty() ||
            activeSelectedProjectId != null

        fun matchesOrganizationFilters(row: SessionSummaryEntity): Boolean {
            if (matchingFolderIds != null && row.folderId !in matchingFolderIds) {
                return false
            }
            if (activeSelectedTagIds.isNotEmpty()) {
                val sessionTags = organization.tagIdsBySessionKey[
                    chatsSessionCompositeKey(row.profileName, row.sessionId),
                ].orEmpty()
                if (!sessionTags.containsAll(activeSelectedTagIds)) {
                    return false
                }
            }
            if (activeSelectedProjectId != null && row.projectId != activeSelectedProjectId) {
                return false
            }
            return true
        }

        val categoryFiltered = allActiveSessions.filter { row ->
            val profileMatches = when {
                focusedBot != null -> row.profileName == focusedBot
                appMode == AppExperienceMode.BOT_FIRST -> true
                else -> transient.showOtherProfiles || row.profileName == profileName
            }
            val cronAllowed = transient.showCronSessions || !SessionCategoryClassifier.isCron(row)
            val isCanonicalTeammate = chatsSessionCompositeKey(row.profileName, row.sessionId) in canonicalSessionKeys
            val isChannelSession = SessionCategoryClassifier.isExternalChannel(row)
            val isGroupRoom = row.title.trim().startsWith("Group:", ignoreCase = true)
            val botAllowed = isCanonicalTeammate ||
                isChannelSession ||
                (!isGroupRoom && !SessionCategoryClassifier.isInternalAutomated(row))
            val channelsMatch = !transient.showChannelsOnly || isChannelSession
            profileMatches && cronAllowed && botAllowed && channelsMatch && matchesOrganizationFilters(row)
        }
        val filtered = if (queryTrimmed.isEmpty()) {
            categoryFiltered
        } else {
            val localMatches = categoryFiltered.filter { row ->
                val key = chatsSessionCompositeKey(row.profileName, row.sessionId)
                key in transient.localTranscriptMatchKeys ||
                    row.title.contains(queryTrimmed, ignoreCase = true) ||
                    row.preview.contains(queryTrimmed, ignoreCase = true) ||
                    row.lastReply.contains(queryTrimmed, ignoreCase = true) ||
                    row.gitBranch?.contains(queryTrimmed, ignoreCase = true) == true ||
                    row.cwd?.contains(queryTrimmed, ignoreCase = true) == true ||
                    row.projectName?.contains(queryTrimmed, ignoreCase = true) == true ||
                    row.profileName.contains(queryTrimmed, ignoreCase = true) ||
                    row.sessionId.contains(queryTrimmed, ignoreCase = true)
            }
            val remoteMatches = transient.remoteSearchResults.mapNotNull { hitRow ->
                val key = chatsSessionCompositeKey(hitRow.profileName, hitRow.sessionId)
                val merged = localByKey[key]?.let { existing ->
                    hitRow.copy(
                        isPinned = existing.isPinned,
                        isArchived = existing.isArchived,
                        gitBranch = hitRow.gitBranch ?: existing.gitBranch,
                        cwd = hitRow.cwd ?: existing.cwd,
                        workspace = hitRow.workspace ?: existing.workspace,
                        lastReadAtEpochMs = existing.lastReadAtEpochMs,
                        folderId = existing.folderId,
                        projectId = existing.projectId,
                        projectName = existing.projectName,
                    )
                } ?: hitRow
                val profileMatches = when {
                    focusedBot != null -> merged.profileName == focusedBot
                    appMode == AppExperienceMode.BOT_FIRST -> true
                    else -> transient.showOtherProfiles || merged.profileName == profileName
                }
                val cronAllowed = transient.showCronSessions || !SessionCategoryClassifier.isCron(merged)
                val isCanonicalTeammate = chatsSessionCompositeKey(merged.profileName, merged.sessionId) in canonicalSessionKeys
                val isChannelSession = SessionCategoryClassifier.isExternalChannel(merged)
                val isGroupRoom = merged.title.trim().startsWith("Group:", ignoreCase = true)
                val botAllowed = isCanonicalTeammate ||
                    isChannelSession ||
                    (!isGroupRoom && !SessionCategoryClassifier.isInternalAutomated(merged))
                val channelsMatch = !transient.showChannelsOnly || isChannelSession
                if (profileMatches && cronAllowed && botAllowed && channelsMatch && matchesOrganizationFilters(merged)) {
                    merged
                } else {
                    null
                }
            }
            if (remoteMatches.isEmpty()) {
                localMatches
            } else {
                val mergedByKey = LinkedHashMap<String, SessionSummaryEntity>()
                for (row in remoteMatches) {
                    mergedByKey[chatsSessionCompositeKey(row.profileName, row.sessionId)] = row
                }
                for (row in localMatches) {
                    mergedByKey.putIfAbsent(chatsSessionCompositeKey(row.profileName, row.sessionId), row)
                }
                mergedByKey.values.toList()
            }
        }

        val attentionItems = buildAttentionItems(
            machineId = primaryMachine?.machineId.orEmpty(),
            fallbackProfile = profileName,
            pendingRequests = pendingRequests,
            pendingConnections = pendingConnections,
            sessions = allActiveSessions,
        )

        val attentionCountByProfile = attentionItems.groupingBy { it.profileName }.eachCount()
        val runningProfiles = allActiveSessions
            .filter { it.isRunning }
            .mapTo(HashSet()) { it.profileName }
        val teammates = profiles
            .sortedWith(
                compareBy<AgentProfileEntity>(
                    { it.profileName != profileName },
                    { it.profileName != MachineEntity.DEFAULT_PROFILE_NAME },
                    { it.displayLabel().lowercase(Locale.ROOT) },
                ),
            )
            .map { profile ->
                TeammateChipState(
                    profile = profile,
                    isRunning = profile.profileName in runningProfiles,
                    unreadInboxCount = transient.unreadInboxCountByProfile[profile.profileName] ?: 0,
                    pendingAttentionCount = attentionCountByProfile[profile.profileName] ?: 0,
                    isActiveProfile = profile.profileName == profileName,
                )
            }

        val botGroups = if (appMode == AppExperienceMode.BOT_FIRST) {
            val allByProfile = categoryFiltered.groupBy { it.profileName }
            val filteredByProfile = filtered.groupBy { it.profileName }
            profiles
                .filter { transient.showHiddenBots || !it.isHidden }
                .mapNotNull { profile ->
                    val allProfileSessions = allByProfile[profile.profileName].orEmpty()
                    val matchedProfileSessions = filteredByProfile[profile.profileName].orEmpty()
                    val botNameMatches = queryTrimmed.isNotEmpty() && (
                        profile.displayLabel().contains(queryTrimmed, ignoreCase = true) ||
                            profile.profileName.contains(queryTrimmed, ignoreCase = true)
                        )
                    if (hasOrganizationFilter && matchedProfileSessions.isEmpty()) {
                        return@mapNotNull null
                    }
                    if (queryTrimmed.isNotEmpty() && matchedProfileSessions.isEmpty() && !botNameMatches) {
                        return@mapNotNull null
                    }
                    val displayPool = if (queryTrimmed.isNotEmpty() && matchedProfileSessions.isEmpty() && botNameMatches) {
                        allProfileSessions
                    } else if (queryTrimmed.isNotEmpty()) {
                        matchedProfileSessions
                    } else {
                        allProfileSessions
                    }
                    val previewCap = when {
                        queryTrimmed.isNotEmpty() -> 10
                        profile.isPinned || profile.profileName == MachineEntity.DEFAULT_PROFILE_NAME -> 5
                        else -> 3
                    }
                    val unreadInbox = transient.unreadInboxCountByProfile[profile.profileName] ?: 0
                    val pendingAttention = attentionCountByProfile[profile.profileName] ?: 0
                    val isRunning = profile.profileName in runningProfiles
                    val hasUnreadSession = allProfileSessions.any {
                        it.lastReadAtEpochMs > 0L && it.lastActiveAtEpochMs > it.lastReadAtEpochMs
                    }
                    val hasUnread = unreadInbox > 0 || hasUnreadSession
                    if (transient.showAttentionOnly && !isRunning && !hasUnread && pendingAttention == 0) {
                        return@mapNotNull null
                    }
                    val latestActivityMs = maxOf(
                        allProfileSessions.maxOfOrNull { it.lastActiveAtEpochMs } ?: 0L,
                        profile.canonicalSessionLastActiveMs ?: 0L,
                    )
                    BotRosterGroup(
                        profile = profile,
                        recentSessions = displayPool.take(previewCap),
                        totalSessionCount = displayPool.size,
                        isRunning = isRunning,
                        hasUnread = hasUnread,
                        unreadInboxCount = unreadInbox,
                        pendingAttentionCount = pendingAttention,
                        latestActivityMs = latestActivityMs,
                        isCollapsed = profile.profileName in transient.collapsedBotProfiles,
                    )
                }
                .sortedWith(
                    compareBy<BotRosterGroup>(
                        { !it.profile.isPinned },
                        { -it.latestActivityMs },
                        { it.profile.profileName != MachineEntity.DEFAULT_PROFILE_NAME },
                        { it.profile.displayLabel().lowercase(Locale.ROOT) },
                    ),
                )
        } else {
            emptyList()
        }

        val focusedBotDisplayName = focusedBot?.let { focusedName ->
            profiles.firstOrNull { it.profileName == focusedName }?.displayLabel()
                ?: AgentProfileEntity.formatDefaultProfileDisplayName(focusedName)
        }

        ChatsHubUiState(
            machineId = primaryMachine?.machineId.orEmpty(),
            machineDisplayName = primaryMachine?.displayName ?: "Hermes host",
            activeProfileName = profileName,
            activeAgentDisplayName = displayName,
            activeAgentShapeId = shapeId,
            appMode = appMode,
            profiles = profiles,
            teammates = teammates,
            botGroups = botGroups,
            hiddenBotCount = profiles.count { it.isHidden },
            showHiddenBots = transient.showHiddenBots,
            showAttentionOnly = transient.showAttentionOnly,
            focusedBotProfile = focusedBot,
            focusedBotDisplayName = focusedBotDisplayName,
            openingTeammateProfile = transient.openingTeammateProfile,
            searchQuery = transient.searchQuery,
            showCronSessions = transient.showCronSessions,
            showBotSessions = transient.showBotSessions,
            showChannelsOnly = transient.showChannelsOnly,
            showOtherProfiles = transient.showOtherProfiles,
            showArchivedSessions = transient.showArchivedSessions,
            pinnedSessions = filtered.filter { it.isPinned },
            sessions = filtered,
            isLoading = transient.isLoading,
            isManualRefreshing = transient.isManualRefreshing,
            isLoadingOlder = transient.isLoadingOlder,
            nextCursor = transient.nextCursor,
            isCreatingSession = transient.isCreatingSession,
            notice = transient.notice,
            attentionItems = attentionItems,
            searchSnippetsByKey = if (queryTrimmed.isNotEmpty()) {
                buildMap {
                    putAll(transient.localSearchSnippets)
                    if (queryTrimmed.length >= 2) {
                        putAll(transient.remoteSearchSnippets)
                    }
                }
            } else {
                emptyMap()
            },
            isSearchingRemote = transient.isSearchingRemote,
            isSelectionMode = transient.isSelectionMode,
            selectedSessionKeys = transient.selectedSessionKeys,
            isBulkOperating = transient.isBulkOperating,
            emptySessionsCount = transient.emptySessionsCount,
            pinnedTodayBoardId = transient.pinnedTodayBoardId,
            pinnedTodayBoardProfile = transient.pinnedTodayBoardProfile,
            pinnedTodayBoardTarget = transient.pinnedTodayBoardId?.let {
                primaryMachine?.toGenUiGatewayTarget(
                    profileOverride = transient.pinnedTodayBoardProfile ?: profileName,
                )
            },
            isTodaySheetOpen = transient.isTodaySheetOpen && transient.pinnedTodayBoardId != null,
            isTodayBoardRefreshing = transient.isTodayBoardRefreshing,
            todayBoardRefreshedThisSession = transient.todayBoardRefreshedThisSession,
            folders = organization.folders,
            tags = organization.tags,
            tagIdsBySessionKey = organization.tagIdsBySessionKey,
            availableProjects = availableProjects,
            selectedFolderId = activeSelectedFolderId,
            selectedTagIds = activeSelectedTagIds,
            selectedProjectId = activeSelectedProjectId,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatsHubUiState(),
    )

    init {
        // Reset transient roster state whenever the active primary machine changes (APP-05).
        viewModelScope.launch {
            primaryMachineFlow
                .map { it?.machineId }
                .distinctUntilChanged()
                .collect {
                    manualRefreshJob?.cancel()
                    backgroundRefreshJob?.cancel()
                    transientState.update { state ->
                        state.copy(
                            isManualRefreshing = false,
                            selectedSessionKeys = emptySet(),
                            isSelectionMode = false,
                            focusedBotProfile = null,
                            nextCursor = null,
                            isLoadingOlder = false,
                            emptySessionsCount = 0,
                            remoteSearchResults = emptyList(),
                            remoteSearchSnippets = emptyMap(),
                            localTranscriptMatchKeys = emptySet(),
                            localSearchSnippets = emptyMap(),
                            unreadInboxCountByProfile = emptyMap(),
                            notice = null,
                            selectedFolderId = null,
                            selectedTagIds = emptySet(),
                            selectedProjectId = null,
                        )
                    }
                }
        }

        // Refresh live + stored sessions whenever machine, mode, query, or Connected status settles.
        viewModelScope.launch {
            val fetchTargetFlow = combine(
                primaryMachineFlow,
                effectiveAppModeFlow,
                transientState.map { it.focusedBotProfile }.distinctUntilChanged(),
            ) { machine, appMode, focusedBot ->
                when {
                    machine == null -> null
                    appMode == AppExperienceMode.BOT_FIRST -> machine.machineId to (focusedBot ?: "__bot_first__")
                    else -> machine.machineId to machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                }
            }.distinctUntilChanged()

            combine(
                fetchTargetFlow,
                gatewaySessionEngine.connectionState.map { it is ConnectionStatus.Connected }.distinctUntilChanged(),
                transientState
                    .map { it.searchQuery.trim() }
                    .distinctUntilChanged()
                    .debounce { query -> if (query.isEmpty()) 0L else 180L },
                combine(
                    transientState.map {
                        Triple(it.showOtherProfiles, it.showHiddenBots, it.focusedBotProfile)
                    }.distinctUntilChanged(),
                    effectiveAppModeFlow,
                ) { flags, appMode ->
                    RosterFetchModeConfig(
                        appMode = appMode,
                        showOtherProfiles = flags.first,
                        showHiddenBots = flags.second,
                        focusedBotProfile = flags.third,
                    )
                }.distinctUntilChanged(),
                profilesFlow.map { list -> list.map { it.profileName to it.isHidden } }.distinctUntilChanged(),
            ) { target, isConnected, query, modeCfg, profileEntries ->
                RosterFetchRequest(
                    target = target,
                    isConnected = isConnected,
                    query = query,
                    appMode = modeCfg.appMode,
                    showOtherProfiles = modeCfg.showOtherProfiles,
                    showHiddenBots = modeCfg.showHiddenBots,
                    focusedBotProfile = modeCfg.focusedBotProfile,
                    profileNames = profileEntries
                        .filter { modeCfg.showHiddenBots || !it.second || modeCfg.appMode != AppExperienceMode.BOT_FIRST }
                        .map { it.first },
                )
            }.collectLatest { req ->
                val machine = primaryMachineFlow.value
                if (req.target != null && req.isConnected) {
                    val primaryProfile = req.focusedBotProfile
                        ?: machine?.activeProfileName?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                        ?: MachineEntity.DEFAULT_PROFILE_NAME
                    val siblingProfiles = when {
                        req.focusedBotProfile != null -> emptyList()
                        req.appMode == AppExperienceMode.BOT_FIRST -> req.profileNames.filterNot { it == primaryProfile }
                        req.showOtherProfiles -> req.profileNames.filterNot { it == primaryProfile }
                        else -> emptyList()
                    }
                    fetchAndMergeRoster(
                        machineId = req.target.first,
                        profileName = primaryProfile,
                        query = req.query.takeIf { it.isNotBlank() },
                        siblingProfiles = siblingProfiles,
                    )
                    refreshTeammateInboxCounts(
                        machineId = req.target.first,
                        profileNames = req.profileNames.ifEmpty { listOf(primaryProfile) },
                    )
                } else {
                    backgroundRefreshJob?.cancel()
                    transientState.update { it.copy(isLoading = false, isManualRefreshing = false) }
                }
            }
        }

        // Local cached transcript search (works online and offline, including archived sessions).
        viewModelScope.launch {
            combine(
                primaryMachineFlow,
                transientState
                    .map { it.searchQuery.trim() }
                    .distinctUntilChanged()
                    .debounce { query -> if (query.isEmpty()) 0L else 100L },
                combine(
                    transientState.map { it.showOtherProfiles to it.focusedBotProfile }.distinctUntilChanged(),
                    effectiveAppModeFlow,
                ) { flags, appMode -> Triple(flags.first, flags.second, appMode) }.distinctUntilChanged(),
            ) { machine, query, modeTuple ->
                LocalTranscriptSearchTrigger(
                    machine = machine,
                    query = query,
                    showOtherProfiles = modeTuple.first,
                    focusedBotProfile = modeTuple.second,
                    appMode = modeTuple.third,
                )
            }.collectLatest { trigger ->
                val cacheDao = sessionTranscriptCacheDao
                val machine = trigger.machine
                if (cacheDao == null || machine == null || trigger.query.isEmpty()) {
                    transientState.update {
                        if (it.localTranscriptMatchKeys.isEmpty() && it.localSearchSnippets.isEmpty()) {
                            it
                        } else {
                            it.copy(
                                localTranscriptMatchKeys = emptySet(),
                                localSearchSnippets = emptyMap(),
                            )
                        }
                    }
                    return@collectLatest
                }
                try {
                    val profileParam = when {
                        trigger.focusedBotProfile != null -> trigger.focusedBotProfile
                        trigger.appMode == AppExperienceMode.BOT_FIRST || trigger.showOtherProfiles -> null
                        else -> machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                    }
                    val candidates = cacheDao.searchForMachine(
                        machineId = machine.machineId,
                        query = trigger.query,
                        profileName = profileParam,
                    )
                    val (matchedKeys, snippets) = withContext(Dispatchers.Default) {
                        extractLocalTranscriptSearchMatches(
                            entries = candidates,
                            query = trigger.query,
                        )
                    }
                    transientState.update {
                        it.copy(
                            localTranscriptMatchKeys = matchedKeys,
                            localSearchSnippets = snippets,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    transientState.update {
                        it.copy(
                            localTranscriptMatchKeys = emptySet(),
                            localSearchSnippets = emptyMap(),
                        )
                    }
                }
            }
        }

        // Backend FTS5 + session-ID search when query is >= 2 chars (`W6`).
        viewModelScope.launch {
            combine(
                primaryMachineFlow,
                gatewaySessionEngine.connectionState.map { it is ConnectionStatus.Connected }.distinctUntilChanged(),
                transientState
                    .map { it.searchQuery.trim() }
                    .distinctUntilChanged()
                    .debounce { query -> if (query.length < 2) 0L else 250L },
                combine(
                    transientState.map { it.showOtherProfiles to it.focusedBotProfile }.distinctUntilChanged(),
                    effectiveAppModeFlow,
                ) { flags, appMode -> Triple(flags.first, flags.second, appMode) }.distinctUntilChanged(),
            ) { machine, isConnected, query, modeTuple ->
                RemoteSearchTrigger(
                    machine = machine,
                    isConnected = isConnected,
                    query = query,
                    showOtherProfiles = modeTuple.first,
                    focusedBotProfile = modeTuple.second,
                    appMode = modeTuple.third,
                )
            }.collectLatest { trigger ->
                val client = restClient
                val machine = trigger.machine
                if (client == null || machine == null || !trigger.isConnected || trigger.query.length < 2) {
                    transientState.update {
                        it.copy(
                            remoteSearchResults = emptyList(),
                            remoteSearchSnippets = emptyMap(),
                            isSearchingRemote = false,
                        )
                    }
                    return@collectLatest
                }
                transientState.update { it.copy(isSearchingRemote = true) }
                try {
                    val profileParam = when {
                        trigger.focusedBotProfile != null -> trigger.focusedBotProfile
                        trigger.appMode == AppExperienceMode.BOT_FIRST || trigger.showOtherProfiles -> null
                        else -> machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                    }
                    val resp = client.searchSessions(
                        machine = machine,
                        query = trigger.query,
                        limit = 30,
                        profile = profileParam,
                    )
                    val now = System.currentTimeMillis()
                    val snippets = LinkedHashMap<String, String>()
                    val mapped = resp.results.mapNotNull { hit ->
                        val sid = hit.effectiveSessionId().trim()
                        if (sid.isEmpty()) return@mapNotNull null
                        val prof = hit.profile.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                        val key = chatsSessionCompositeKey(prof, sid)
                        val cleanSnippet = hit.snippet?.let(::sanitizeSearchSnippet)?.takeIf { it.isNotBlank() }
                        if (cleanSnippet != null) {
                            snippets[key] = cleanSnippet
                        }
                        mapSearchHitToEntity(
                            machineId = machine.machineId,
                            hit = hit,
                            fallbackEpochMs = now,
                        )
                    }
                    transientState.update {
                        it.copy(
                            remoteSearchResults = mapped,
                            remoteSearchSnippets = snippets,
                            isSearchingRemote = false,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    transientState.update {
                        it.copy(
                            remoteSearchResults = emptyList(),
                            remoteSearchSnippets = emptyMap(),
                            isSearchingRemote = false,
                        )
                    }
                }
            }
        }

        // React to live gateway events that mutate session titles, running badges, or roster changes.
        viewModelScope.launch {
            preferencesRepository?.preferences?.collect { prefs ->
                transientState.update {
                    it.copy(
                        pinnedTodayBoardId = prefs.pinnedTodayBoardId,
                        pinnedTodayBoardProfile = prefs.pinnedTodayBoardProfile,
                        isTodaySheetOpen = it.isTodaySheetOpen && prefs.pinnedTodayBoardId != null,
                    )
                }
            }
        }

        viewModelScope.launch {
            gatewaySessionEngine.controlEvents.collect { envelope ->
                refreshTodayBoardIfEventTouchesIt(envelope.event)
                val machine = primaryMachineFlow.value ?: return@collect
                val machineId = machine.machineId
                val profileName = machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                val sid = envelope.sessionId.orEmpty()

                when (val event = envelope.event) {
                    is GatewayEvent.SessionTitle -> {
                        val sanitized = SessionTitleGenerator.sanitizeTitle(event.payload.title)
                        val targetProfile = event.payload.profile?.takeIf { it.isNotBlank() }
                        val candidateIds = buildSet {
                            addAll(event.payload.candidateSessionIds())
                            if (sid.isNotBlank()) add(sid)
                        }
                        if (sanitized.isNotEmpty() && candidateIds.isNotEmpty()) {
                            for (targetSid in candidateIds) {
                                if (targetProfile != null) {
                                    sessionSummaryDao.updateTitle(
                                        machineId = machineId,
                                        profileName = targetProfile,
                                        sessionId = targetSid,
                                        title = sanitized,
                                    )
                                } else {
                                    sessionSummaryDao.updateTitleAcrossProfiles(
                                        machineId = machineId,
                                        sessionId = targetSid,
                                        title = sanitized,
                                    )
                                }
                            }
                        }
                    }

                    is GatewayEvent.Unknown -> {
                        if ((event.name == "session.updated" || event.name == "session.info") && sid.isNotBlank()) {
                            val obj = event.rawPayload as? JsonObject
                            val rawTitle = (obj?.get("title") as? JsonPrimitive)?.contentOrNull
                                ?: ((obj?.get("payload") as? JsonObject)?.get("title") as? JsonPrimitive)?.contentOrNull
                            val sanitized = rawTitle?.let(SessionTitleGenerator::sanitizeTitle).orEmpty()
                            if (sanitized.isNotEmpty() && !SessionTitleGenerator.isUntitledSessionTitle(sanitized, sid)) {
                                val targetProfile = (obj?.get("profile") as? JsonPrimitive)?.contentOrNull
                                    ?.takeIf { it.isNotBlank() }
                                if (targetProfile != null) {
                                    sessionSummaryDao.updateTitle(
                                        machineId = machineId,
                                        profileName = targetProfile,
                                        sessionId = sid,
                                        title = sanitized,
                                    )
                                } else {
                                    sessionSummaryDao.updateTitleAcrossProfiles(
                                        machineId = machineId,
                                        sessionId = sid,
                                        title = sanitized,
                                    )
                                }
                            }
                        }
                    }

                    is GatewayEvent.MessageStart -> {
                        if (sid.isNotBlank()) {
                            val wmProfile = gatewaySessionEngine.getSessionWatermark(machineId, sid)
                                ?.profileName
                                ?.takeIf { it.isNotBlank() }
                            if (wmProfile != null) {
                                sessionSummaryDao.setRunning(
                                    machineId = machineId,
                                    profileName = wmProfile,
                                    sessionId = sid,
                                    isRunning = true,
                                )
                            } else {
                                sessionSummaryDao.setRunningAcrossProfiles(
                                    machineId = machineId,
                                    sessionId = sid,
                                    isRunning = true,
                                )
                            }
                        }
                    }

                    is GatewayEvent.MessageComplete -> {
                        if (sid.isNotBlank()) {
                            val wmProfile = gatewaySessionEngine.getSessionWatermark(machineId, sid)
                                ?.profileName
                                ?.takeIf { it.isNotBlank() }
                            if (wmProfile != null) {
                                sessionSummaryDao.setRunning(
                                    machineId = machineId,
                                    profileName = wmProfile,
                                    sessionId = sid,
                                    isRunning = false,
                                )
                            } else {
                                sessionSummaryDao.setRunningAcrossProfiles(
                                    machineId = machineId,
                                    sessionId = sid,
                                    isRunning = false,
                                )
                            }
                        }
                    }

                    is GatewayEvent.SessionsChanged -> {
                        val currentUi = uiState.value
                        val changes = event.payload.changes.orEmpty()
                        for (change in changes) {
                            val changeProfile = change.profile.ifBlank { profileName }
                            for (deletedId in change.deletedIds.orEmpty()) {
                                sessionSummaryDao.deleteSession(machineId, changeProfile, deletedId)
                                clearCanonicalSessionIfDeleted(machineId, changeProfile, deletedId)
                            }
                        }
                        if (gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected) {
                            val siblingProfiles = if (currentUi.appMode == AppExperienceMode.BOT_FIRST) {
                                currentUi.profiles
                                    .filter { currentUi.showHiddenBots || !it.isHidden }
                                    .map { it.profileName }
                                    .filterNot { it == profileName }
                            } else {
                                emptyList()
                            }
                            backgroundRefreshJob?.cancel()
                            backgroundRefreshJob = viewModelScope.launch {
                                delay(SESSIONS_CHANGED_DEBOUNCE_MS)
                                if (gatewaySessionEngine.connectionState.value !is ConnectionStatus.Connected) {
                                    return@launch
                                }
                                fetchAndMergeRoster(
                                    machineId = machineId,
                                    profileName = profileName,
                                    query = transientState.value.searchQuery.trim().takeIf { it.isNotBlank() },
                                    siblingProfiles = siblingProfiles,
                                    userInitiated = false,
                                )
                            }
                        }
                    }

                    is GatewayEvent.CronChanged -> {
                        if (gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected) {
                            val profileNames = uiState.value.profiles
                                .map { it.profileName }
                                .ifEmpty { listOf(profileName) }
                            refreshTeammateInboxCounts(
                                machineId = machineId,
                                profileNames = profileNames,
                            )
                        }
                    }

                    else -> Unit
                }
            }
        }
    }

    // ── Phase 5: pinned "Today" Living Board (`P5-D3`) ─────────────────────────────────────────

    /** Opens the `Today` sheet (deep link `OpenLivingBoard(isTodayBoard = true)` or pill tap). */
    fun openTodaySheet() {
        transientState.update { it.copy(isTodaySheetOpen = true) }
    }

    fun dismissTodaySheet() {
        transientState.update { it.copy(isTodaySheetOpen = false) }
    }

    /** Refreshes the Today board in place (`forceRefresh = true`, no `Ready` flash). */
    fun refreshTodayBoard() {
        val manager = pinnedBoardsManager ?: return
        val snapshot = transientState.value
        val boardId = snapshot.pinnedTodayBoardId ?: return
        val machine = primaryMachineFlow.value ?: return
        val profile = snapshot.pinnedTodayBoardProfile
            ?: machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        if (snapshot.isTodayBoardRefreshing) return
        val target = machine.toGenUiGatewayTarget(profileOverride = profile)
        viewModelScope.launch {
            transientState.update { it.copy(isTodayBoardRefreshing = true) }
            try {
                manager.refreshPinnedBoard(target, boardId, profile)
                transientState.update { it.copy(todayBoardRefreshedThisSession = true) }
            } finally {
                transientState.update { it.copy(isTodayBoardRefreshing = false) }
            }
        }
    }

    /** Persists the freshly loaded Today board into the cached widget snapshot. */
    fun onTodayBoardLoaded() {
        val manager = pinnedBoardsManager ?: return
        val snapshot = transientState.value
        val boardId = snapshot.pinnedTodayBoardId ?: return
        val machine = primaryMachineFlow.value ?: return
        val profile = snapshot.pinnedTodayBoardProfile
            ?: machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        viewModelScope.launch {
            manager.onPinnedBoardLoaded(
                target = machine.toGenUiGatewayTarget(profileOverride = profile),
                blockId = boardId,
                profileName = profile,
            )
        }
    }

    fun unpinTodayBoard() {
        val manager = pinnedBoardsManager ?: return
        transientState.update { it.copy(isTodaySheetOpen = false) }
        viewModelScope.launch { manager.unpinFromToday() }
    }

    /** Pins an in-transcript board to Today (`Pin to Today`, `P5-D1`). */
    fun pinBoardToToday(blockId: String, profileName: String) {
        val manager = pinnedBoardsManager ?: return
        val machineId = primaryMachineFlow.value?.machineId ?: return
        viewModelScope.launch { manager.pinToToday(machineId, profileName, blockId) }
    }

    /** Pins an in-transcript board to [profileName]'s teammate card (`Pin to Teammate`, `P5-D1`). */
    fun pinBoardToTeammate(blockId: String, profileName: String) {
        val manager = pinnedBoardsManager ?: return
        val machineId = primaryMachineFlow.value?.machineId ?: return
        viewModelScope.launch { manager.pinToTeammate(machineId, profileName, blockId) }
    }

    fun unpinBoardFromTeammate(profileName: String) {
        val manager = pinnedBoardsManager ?: return
        val machineId = primaryMachineFlow.value?.machineId ?: return
        viewModelScope.launch { manager.unpinFromTeammate(machineId, profileName) }
    }

    fun repinTodayBoard(boardId: String, profileName: String) {
        val manager = pinnedBoardsManager ?: return
        val machineId = primaryMachineFlow.value?.machineId ?: return
        viewModelScope.launch { manager.pinToToday(machineId, profileName, boardId) }
    }

    private fun refreshTodayBoardIfEventTouchesIt(event: GatewayEvent) {
        val snapshot = transientState.value
        if (snapshot.pinnedTodayBoardId == null) return
        val profile = snapshot.pinnedTodayBoardProfile
            ?: primaryMachineFlow.value?.activeProfileName?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
            ?: return
        if (PinnedBoardsManager.eventTouchesProfile(event, profile)) {
            refreshTodayBoard()
        }
    }

    fun onSearchQueryChanged(query: String) {
        transientState.update {
            if (query.trim().length < 2) {
                it.copy(
                    searchQuery = query,
                    remoteSearchResults = emptyList(),
                    remoteSearchSnippets = emptyMap(),
                    isSearchingRemote = false,
                )
            } else {
                it.copy(searchQuery = query)
            }
        }
    }

    fun clearSearchQuery() {
        transientState.update {
            it.copy(
                searchQuery = "",
                remoteSearchResults = emptyList(),
                remoteSearchSnippets = emptyMap(),
                isSearchingRemote = false,
            )
        }
    }

    /**
     * Opens or creates the canonical persistent DM thread for [profile] in one tap
     * (Teammate Mode Phase 1) and invokes [onOpened] with the resolved session target.
     */
    fun openTeammateThread(
        profile: AgentProfileEntity,
        onOpened: (TeammateThreadTarget) -> Unit,
    ) {
        val machineId = primaryMachineFlow.value?.machineId?.takeIf { it.isNotBlank() }
            ?: profile.machineId.takeIf { it.isNotBlank() }
            ?: return
        if (transientState.value.openingTeammateProfile == profile.profileName) return
        viewModelScope.launch {
            transientState.update {
                it.copy(
                    openingTeammateProfile = profile.profileName,
                    notice = null,
                )
            }
            try {
                val target = teammateCoordinator.resolveOrCreateCanonicalThread(
                    machineId = machineId,
                    profile = profile,
                )
                transientState.update { it.copy(openingTeammateProfile = null) }
                onOpened(target)
            } catch (cancelled: CancellationException) {
                transientState.update { it.copy(openingTeammateProfile = null) }
                throw cancelled
            } catch (err: Throwable) {
                transientState.update {
                    it.copy(
                        openingTeammateProfile = null,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to open @${profile.profileName} chat. Please try again.",
                            retryAction = { openTeammateThread(profile, onOpened) },
                        ),
                    )
                }
            }
        }
    }

    private suspend fun refreshTeammateInboxCounts(
        machineId: String,
        profileNames: List<String>,
    ) {
        val targets = profileNames.distinct().take(12)
        if (targets.isEmpty()) return
        val counts = LinkedHashMap<String, Int>()
        coroutineScope {
            val jobs = targets.map { name ->
                name to async {
                    try {
                        gatewaySessionEngine.sendRpc<InboxListParams, InboxListResult>(
                            machineId = machineId,
                            method = GatewayMethods.INBOX_LIST,
                            params = InboxListParams(profile = name, limit = 20),
                        ).unreadCount
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        0
                    }
                }
            }
            for ((name, deferred) in jobs) {
                val count = deferred.await()
                if (count > 0) {
                    counts[name] = count
                }
            }
        }
        transientState.update { it.copy(unreadInboxCountByProfile = counts) }
    }

    fun toggleShowCronSessions() {
        transientState.update { it.copy(showCronSessions = !it.showCronSessions) }
    }

    fun toggleShowBotSessions() {
        transientState.update { it.copy(showBotSessions = !it.showBotSessions) }
    }

    fun toggleShowChannelsOnly() {
        transientState.update { it.copy(showChannelsOnly = !it.showChannelsOnly) }
    }

    fun toggleShowOtherProfiles() {
        transientState.update { it.copy(showOtherProfiles = !it.showOtherProfiles) }
    }

    fun toggleShowArchivedSessions() {
        transientState.update { it.copy(showArchivedSessions = !it.showArchivedSessions) }
    }

    fun toggleBotPinned(profileName: String) {
        val current = uiState.value
        val machineId = current.machineId.takeIf { it.isNotBlank() } ?: return
        val existing = current.profiles.firstOrNull { it.profileName == profileName } ?: return
        viewModelScope.launch {
            agentProfileDao.setPinned(
                machineId = machineId,
                profileName = profileName,
                isPinned = !existing.isPinned,
            )
        }
    }

    fun toggleBotHidden(profileName: String) {
        val current = uiState.value
        val machineId = current.machineId.takeIf { it.isNotBlank() } ?: return
        val existing = current.profiles.firstOrNull { it.profileName == profileName } ?: return
        val nextHidden = !existing.isHidden
        if (nextHidden && transientState.value.focusedBotProfile == profileName) {
            transientState.update { it.copy(focusedBotProfile = null) }
        }
        viewModelScope.launch {
            agentProfileDao.setHidden(
                machineId = machineId,
                profileName = profileName,
                isHidden = nextHidden,
            )
        }
    }

    fun toggleBotCollapsed(profileName: String) {
        transientState.update { state ->
            val updated = if (profileName in state.collapsedBotProfiles) {
                state.collapsedBotProfiles - profileName
            } else {
                state.collapsedBotProfiles + profileName
            }
            state.copy(collapsedBotProfiles = updated)
        }
    }

    fun toggleShowHiddenBots() {
        transientState.update { it.copy(showHiddenBots = !it.showHiddenBots) }
    }

    fun toggleShowAttentionOnly() {
        transientState.update { it.copy(showAttentionOnly = !it.showAttentionOnly) }
    }

    fun focusBotSessions(profileName: String?) {
        val cleanProfile = profileName?.trim()?.takeIf { it.isNotEmpty() }
        transientState.update { it.copy(focusedBotProfile = cleanProfile) }
    }

    fun markSessionRead(session: SessionSummaryEntity) {
        viewModelScope.launch {
            sessionSummaryDao.markRead(
                machineId = session.machineId,
                profileName = session.profileName,
                sessionId = session.sessionId,
                readAtEpochMs = maxOf(System.currentTimeMillis(), session.lastActiveAtEpochMs),
            )
        }
    }

    internal fun setAppModeOverrideForTesting(mode: AppExperienceMode?) {
        transientState.update { it.copy(appModeOverride = mode) }
    }

    fun dismissStatusNotice() {
        transientState.update { it.copy(notice = null) }
    }

    fun enterSelectionMode(initialSession: SessionSummaryEntity) {
        val key = chatsSessionCompositeKey(initialSession.profileName, initialSession.sessionId)
        transientState.update {
            it.copy(
                isSelectionMode = true,
                selectedSessionKeys = setOf(key),
            )
        }
    }

    fun toggleSessionSelected(session: SessionSummaryEntity) {
        val key = chatsSessionCompositeKey(session.profileName, session.sessionId)
        transientState.update { state ->
            val updated = if (key in state.selectedSessionKeys) {
                state.selectedSessionKeys - key
            } else {
                state.selectedSessionKeys + key
            }
            state.copy(selectedSessionKeys = updated)
        }
    }

    fun selectAllVisibleSessions() {
        val visibleKeys = uiState.value.sessions.mapTo(LinkedHashSet()) {
            chatsSessionCompositeKey(it.profileName, it.sessionId)
        }
        transientState.update { it.copy(selectedSessionKeys = visibleKeys) }
    }

    fun exitSelectionMode() {
        transientState.update {
            it.copy(
                isSelectionMode = false,
                selectedSessionKeys = emptySet(),
            )
        }
    }

    // ── Local Folders, Tags & Gateway Project Filters ────────────────────────────────────────

    fun selectFolderFilter(folderId: String?) {
        transientState.update { state ->
            val next = if (folderId != null && state.selectedFolderId == folderId) null else folderId
            state.copy(selectedFolderId = next)
        }
    }

    fun toggleTagFilter(tagId: String) {
        if (tagId.isBlank()) return
        transientState.update { state ->
            val next = if (tagId in state.selectedTagIds) {
                state.selectedTagIds - tagId
            } else {
                state.selectedTagIds + tagId
            }
            state.copy(selectedTagIds = next)
        }
    }

    fun selectProjectFilter(projectId: String?) {
        transientState.update { state ->
            val next = if (projectId != null && state.selectedProjectId == projectId) null else projectId
            state.copy(selectedProjectId = next)
        }
    }

    fun clearOrganizationFilters() {
        transientState.update {
            it.copy(
                selectedFolderId = null,
                selectedTagIds = emptySet(),
                selectedProjectId = null,
            )
        }
    }

    fun createFolder(name: String, parentFolderId: String? = null) {
        val trimmed = name.trim()
        val machineId = uiState.value.machineId
        val dao = chatOrganizationDao ?: return
        if (trimmed.isEmpty() || machineId.isBlank()) return
        viewModelScope.launch {
            val existing = dao.listFoldersForMachine(machineId)
            // Enforce one-level parent nesting: if requested parent already has a parent, attach to its root.
            val resolvedParentId = parentFolderId?.let { requestedId ->
                val parent = existing.firstOrNull { it.folderId == requestedId }
                if (parent == null) null else parent.parentFolderId ?: parent.folderId
            }
            val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val now = System.currentTimeMillis()
            dao.upsertFolder(
                ChatFolderEntity(
                    folderId = UUID.randomUUID().toString(),
                    machineId = machineId,
                    name = trimmed,
                    parentFolderId = resolvedParentId,
                    sortOrder = nextOrder,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                ),
            )
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        val trimmed = newName.trim()
        val dao = chatOrganizationDao ?: return
        if (folderId.isBlank() || trimmed.isEmpty()) return
        viewModelScope.launch {
            dao.renameFolder(folderId = folderId, name = trimmed)
        }
    }

    fun moveFolderOrder(folderId: String, direction: Int) {
        val machineId = uiState.value.machineId
        val dao = chatOrganizationDao ?: return
        if (folderId.isBlank() || machineId.isBlank() || direction == 0) return
        viewModelScope.launch {
            val folders = dao.listFoldersForMachine(machineId)
            val target = folders.firstOrNull { it.folderId == folderId } ?: return@launch
            val siblings = folders.filter { it.parentFolderId == target.parentFolderId }.toMutableList()
            val idx = siblings.indexOfFirst { it.folderId == folderId }
            val newIdx = (idx + if (direction > 0) 1 else -1).coerceIn(0, siblings.lastIndex)
            if (idx < 0 || idx == newIdx) return@launch
            val moved = siblings.removeAt(idx)
            siblings.add(newIdx, moved)
            // Flatten all folders preserving sibling order
            val orderedIds = buildList {
                val roots = if (target.parentFolderId == null) {
                    siblings
                } else {
                    folders.filter { it.parentFolderId == null }
                }
                for (root in roots) {
                    add(root.folderId)
                    val children = if (target.parentFolderId == root.folderId) {
                        siblings
                    } else {
                        folders.filter { it.parentFolderId == root.folderId }
                    }
                    children.forEach { add(it.folderId) }
                }
            }
            dao.reorderFolders(orderedFolderIds = orderedIds)
        }
    }

    fun deleteFolder(folderId: String) {
        val dao = chatOrganizationDao ?: return
        if (folderId.isBlank()) return
        viewModelScope.launch {
            dao.deleteFolder(folderId)
            transientState.update { state ->
                if (state.selectedFolderId == folderId) state.copy(selectedFolderId = null) else state
            }
        }
    }

    fun createTag(name: String) {
        val trimmed = name.trim()
        val machineId = uiState.value.machineId
        val dao = chatOrganizationDao ?: return
        if (trimmed.isEmpty() || machineId.isBlank()) return
        viewModelScope.launch {
            val existing = dao.listTagsForMachine(machineId)
            if (existing.any { it.name.equals(trimmed, ignoreCase = true) }) return@launch
            val now = System.currentTimeMillis()
            dao.upsertTag(
                ChatTagEntity(
                    tagId = UUID.randomUUID().toString(),
                    machineId = machineId,
                    name = trimmed,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                ),
            )
        }
    }

    fun renameTag(tagId: String, newName: String) {
        val trimmed = newName.trim()
        val dao = chatOrganizationDao ?: return
        if (tagId.isBlank() || trimmed.isEmpty()) return
        viewModelScope.launch {
            dao.renameTag(tagId = tagId, name = trimmed)
        }
    }

    fun deleteTag(tagId: String) {
        val dao = chatOrganizationDao ?: return
        if (tagId.isBlank()) return
        viewModelScope.launch {
            dao.deleteTag(tagId)
            transientState.update { state ->
                if (tagId in state.selectedTagIds) {
                    state.copy(selectedTagIds = state.selectedTagIds - tagId)
                } else {
                    state
                }
            }
        }
    }

    fun assignSessionFolder(session: SessionSummaryEntity, folderId: String?) {
        viewModelScope.launch {
            sessionSummaryDao.setFolder(
                machineId = session.machineId,
                profileName = session.profileName,
                sessionId = session.sessionId,
                folderId = folderId,
            )
        }
    }

    fun toggleSessionTag(session: SessionSummaryEntity, tagId: String) {
        val dao = chatOrganizationDao ?: return
        if (tagId.isBlank()) return
        viewModelScope.launch {
            val currentTagIds = dao.listTagIdsForSession(
                machineId = session.machineId,
                profileName = session.profileName,
                sessionId = session.sessionId,
            )
            if (tagId in currentTagIds) {
                dao.detachTag(
                    machineId = session.machineId,
                    profileName = session.profileName,
                    sessionId = session.sessionId,
                    tagId = tagId,
                )
            } else {
                dao.attachTag(
                    SessionTagCrossRefEntity(
                        machineId = session.machineId,
                        profileName = session.profileName,
                        sessionId = session.sessionId,
                        tagId = tagId,
                    ),
                )
            }
        }
    }

    fun bulkAssignFolderToSelected(folderId: String?) {
        val current = uiState.value
        val selectedKeys = current.selectedSessionKeys
        val targets = current.sessions.filter {
            chatsSessionCompositeKey(it.profileName, it.sessionId) in selectedKeys
        }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            targets.groupBy { it.machineId to it.profileName }.forEach { (key, rows) ->
                sessionSummaryDao.setFolderForSessions(
                    machineId = key.first,
                    profileName = key.second,
                    sessionIds = rows.map { it.sessionId },
                    folderId = folderId,
                )
            }
            exitSelectionMode()
        }
    }

    fun bulkApplyTagToSelected(tagId: String, attach: Boolean) {
        val dao = chatOrganizationDao ?: return
        if (tagId.isBlank()) return
        val current = uiState.value
        val selectedKeys = current.selectedSessionKeys
        val targets = current.sessions.filter {
            chatsSessionCompositeKey(it.profileName, it.sessionId) in selectedKeys
        }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            if (attach) {
                dao.attachTags(
                    targets.map { session ->
                        SessionTagCrossRefEntity(
                            machineId = session.machineId,
                            profileName = session.profileName,
                            sessionId = session.sessionId,
                            tagId = tagId,
                        )
                    },
                )
            } else {
                targets.groupBy { it.machineId to it.profileName }.forEach { (key, rows) ->
                    dao.detachTagFromSessions(
                        machineId = key.first,
                        profileName = key.second,
                        sessionIds = rows.map { it.sessionId },
                        tagId = tagId,
                    )
                }
            }
        }
    }

    fun bulkArchiveSelected(
        archive: Boolean = true,
        onSessionsClosed: (Set<String>) -> Unit = {},
    ) {
        val current = uiState.value
        if (current.machineId.isBlank() || current.isBulkOperating) return
        val selectedKeys = current.selectedSessionKeys
        val targets = current.sessions.filter {
            chatsSessionCompositeKey(it.profileName, it.sessionId) in selectedKeys
        }
        if (targets.isEmpty()) {
            exitSelectionMode()
            return
        }

        viewModelScope.launch {
            transientState.update { it.copy(isBulkOperating = true, notice = null) }
            val closedIds = LinkedHashSet<String>()
            val nowMs = System.currentTimeMillis()
            targets.groupBy { it.machineId to it.profileName }.forEach { (key, rows) ->
                sessionSummaryDao.setArchivedForSessions(
                    machineId = key.first,
                    profileName = key.second,
                    sessionIds = rows.map { it.sessionId },
                    isArchived = archive,
                    updatedAtEpochMs = nowMs,
                )
            }
            if (archive) {
                targets.forEach { closedIds += it.sessionId }
            }
            val semaphore = Semaphore(BULK_RPC_CONCURRENCY)
            val hostSyncFailures = coroutineScope {
                targets.map { session ->
                    async {
                        semaphore.withPermit {
                            gatewaySessionEngine.mutateSessionArchiveWithRetry(
                                machineId = session.machineId,
                                profileName = session.profileName,
                                sessionId = session.sessionId,
                                archived = archive,
                                maxRetries = 3,
                            )
                        }
                    }
                }.awaitAll().count { synced -> !synced }
            }
            if (closedIds.isNotEmpty()) {
                onSessionsClosed(closedIds)
            }
            val verb = if (archive) "Archived" else "Restored"
            val noticeText = if (hostSyncFailures > 0) {
                "$verb ${targets.size} chat(s); $hostSyncFailures host sync issue(s)"
            } else {
                "$verb ${targets.size} chat(s)"
            }
            transientState.update {
                it.copy(
                    isBulkOperating = false,
                    isSelectionMode = false,
                    selectedSessionKeys = emptySet(),
                    notice = if (hostSyncFailures > 0) {
                        HubNotice.error(
                            message = noticeText,
                            recoveryAction = HubRecoveryAction.RETRY,
                            retryAction = { refreshRoster() },
                        )
                    } else {
                        HubNotice.info(noticeText)
                    },
                )
            }
        }
    }

    fun bulkDeleteSelected(
        onSessionsClosed: (Set<String>) -> Unit = {},
    ) {
        val current = uiState.value
        val machine = primaryMachineFlow.value
        val machineId = current.machineId.ifBlank { machine?.machineId.orEmpty() }
        if (machineId.isBlank() || current.isBulkOperating) return
        val selectedKeys = current.selectedSessionKeys
        val targets = current.sessions.filter {
            chatsSessionCompositeKey(it.profileName, it.sessionId) in selectedKeys
        }
        if (targets.isEmpty()) {
            exitSelectionMode()
            return
        }

        viewModelScope.launch {
            transientState.update { it.copy(isBulkOperating = true, notice = null) }
            val deletedIds = LinkedHashSet<String>()
            val skippedActive = LinkedHashSet<String>()
            var totalDeleted = 0
            var hadErrors = false

            val groupedByProfile = targets.groupBy { it.profileName }
            for ((profile, profileTargets) in groupedByProfile) {
                val ids = profileTargets.map { it.sessionId }.distinct()
                val client = restClient
                var fallbackToRpcIds: List<String> = emptyList()
                if (client != null && machine != null) {
                    val remainingFallbackIds = mutableListOf<String>()
                    for (chunk in ids.chunked(500)) {
                        try {
                            val res = client.bulkDeleteSessions(
                                machine = machine,
                                ids = chunk,
                                profile = profile,
                            )
                            val skippedSet = res.skippedActive.toSet()
                            skippedActive += skippedSet
                            val removedFromChunk = chunk.filterNot { it in skippedSet }
                            deletedIds += removedFromChunk
                            totalDeleted += res.deleted
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (err: Throwable) {
                            val httpErr = (err as? GatewayNetworkException)?.error as? GatewayNetworkError.HttpStatus
                            if (httpErr?.statusCode == 404) {
                                remainingFallbackIds += chunk
                            } else {
                                hadErrors = true
                            }
                        }
                    }
                    fallbackToRpcIds = remainingFallbackIds
                } else {
                    fallbackToRpcIds = ids
                }

                for (sid in fallbackToRpcIds) {
                    when (deleteSingleSessionViaRpc(machineId, profile, sid)) {
                        BulkSingleDeleteOutcome.Deleted -> {
                            deletedIds += sid
                            totalDeleted++
                        }

                        BulkSingleDeleteOutcome.SkippedActive -> skippedActive += sid
                        BulkSingleDeleteOutcome.Failed -> hadErrors = true
                    }
                }

                for (sid in deletedIds) {
                    if (profileTargets.any { it.sessionId == sid }) {
                        sessionSummaryDao.deleteSession(machineId, profile, sid)
                        clearCanonicalSessionIfDeleted(machineId, profile, sid)
                        gatewaySessionEngine.removeSessionCursor(machineId, sid)
                        genUiLivingBoardRegistry.clearSession(sid)
                    }
                }
            }

            if (deletedIds.isNotEmpty()) {
                onSessionsClosed(deletedIds)
            }
            val noticeText = buildString {
                append("Deleted $totalDeleted chat(s)")
                if (skippedActive.isNotEmpty()) {
                    append(" · ${skippedActive.size} active kept")
                }
                if (hadErrors && deletedIds.isEmpty()) {
                    clear()
                    append("Unable to delete selected chats while offline or busy")
                }
            }
            transientState.update {
                it.copy(
                    isBulkOperating = false,
                    isSelectionMode = false,
                    selectedSessionKeys = emptySet(),
                    notice = if (hadErrors && deletedIds.isEmpty()) {
                        HubNotice.error(
                            message = noticeText,
                            recoveryAction = HubRecoveryAction.RECONNECT,
                        )
                    } else {
                        HubNotice.info(noticeText)
                    },
                )
            }
        }
    }

    fun pruneEmptySessions() {
        val current = uiState.value
        val machine = primaryMachineFlow.value ?: return
        val client = restClient ?: return
        if (current.isBulkOperating) return

        val targetProfile = current.focusedBotProfile ?: current.activeProfileName
        viewModelScope.launch {
            transientState.update { it.copy(isBulkOperating = true, notice = null) }
            try {
                val res = client.deleteEmptySessions(machine, profile = targetProfile)
                transientState.update {
                    it.copy(
                        isBulkOperating = false,
                        emptySessionsCount = 0,
                        notice = HubNotice.info(
                            if (res.deleted > 0) {
                                "Removed ${res.deleted} empty chat(s)"
                            } else {
                                "No empty chats to remove"
                            },
                        ),
                    )
                }
                refreshRoster()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                transientState.update {
                    it.copy(
                        isBulkOperating = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to clean up empty chats. Please try again.",
                            retryAction = { pruneEmptySessions() },
                        ),
                    )
                }
            }
        }
    }

    fun refreshRoster() {
        val current = uiState.value
        if (current.machineId.isBlank()) return
        val primaryProfile = current.focusedBotProfile ?: current.activeProfileName
        val siblingProfiles = when {
            current.focusedBotProfile != null -> emptyList()
            current.appMode == AppExperienceMode.BOT_FIRST -> current.profiles
                .filter { current.showHiddenBots || !it.isHidden }
                .map { it.profileName }
                .filterNot { it == primaryProfile }
            current.showOtherProfiles -> current.profiles
                .map { it.profileName }
                .filterNot { it == primaryProfile }
            else -> emptyList()
        }
        manualRefreshJob?.cancel()
        backgroundRefreshJob?.cancel()
        transientState.update { it.copy(notice = it.notice?.takeUnless { n -> n.isError }) }
        manualRefreshJob = viewModelScope.launch {
            fetchAndMergeRoster(
                machineId = current.machineId,
                profileName = primaryProfile,
                query = current.searchQuery.trim().takeIf { it.isNotBlank() },
                siblingProfiles = siblingProfiles,
                userInitiated = true,
            )
        }
    }

    fun loadOlderSessions() {
        val current = uiState.value
        val targetProfile = current.focusedBotProfile ?: current.activeProfileName
        val cursor = current.nextCursor?.takeIf { it.isNotBlank() } ?: return
        if (current.machineId.isBlank() || current.isLoadingOlder) return

        viewModelScope.launch {
            transientState.update { it.copy(isLoadingOlder = true, notice = it.notice?.takeUnless { n -> n.isError }) }
            try {
                val page = listSessionsWithLegacyFallback(
                    machineId = current.machineId,
                    params = CanonicalListParams(
                        profile = targetProfile,
                        scope = "stored",
                        picker = true,
                        limit = DEFAULT_PAGE_LIMIT,
                        query = current.searchQuery.trim().takeIf { it.isNotBlank() },
                        cursor = cursor,
                    ),
                )
                val now = System.currentTimeMillis()
                sessionSummaryDao.mergeProfileSync(
                    machineId = current.machineId,
                    profileName = targetProfile,
                    pruneMissing = false,
                ) { existingById ->
                    page.sessions
                        .filter { it.effectiveSessionId.isNotBlank() }
                        .map { row ->
                            mergeRowWithExisting(
                                machineId = current.machineId,
                                profileName = targetProfile,
                                storedRow = row,
                                liveRow = null,
                                existing = existingById[row.effectiveSessionId],
                                nowEpochMs = now,
                            )
                        }
                }
                transientState.update {
                    it.copy(
                        isLoadingOlder = false,
                        nextCursor = page.nextCursor?.takeIf { c -> c.isNotBlank() },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                transientState.update {
                    it.copy(
                        isLoadingOlder = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to load older sessions. Please try again.",
                            retryAction = { loadOlderSessions() },
                        ),
                    )
                }
            }
        }
    }

    fun togglePin(session: SessionSummaryEntity) {
        val nextPinned = !session.isPinned
        viewModelScope.launch {
            sessionSummaryDao.setPinned(
                machineId = session.machineId,
                profileName = session.profileName,
                sessionId = session.sessionId,
                isPinned = nextPinned,
            )
            try {
                sendRosterMutationWithConflictRetry(
                    machineId = session.machineId,
                    profileName = session.profileName,
                    sessionId = session.sessionId,
                    operation = "sidebar",
                    payload = JsonObject(mapOf("pinned" to JsonPrimitive(nextPinned))),
                    includeGeneration = false,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Local pin persists even when the session is stored-only or socket is offline.
            }
        }
    }

    fun archiveSession(
        session: SessionSummaryEntity,
        onArchived: ((String) -> Unit)? = null,
    ) {
        archiveSessionById(
            machineId = session.machineId,
            sessionId = session.sessionId,
            profileName = session.profileName,
            onArchived = onArchived,
        )
    }

    fun unarchiveSession(session: SessionSummaryEntity) {
        archiveSessionById(
            machineId = session.machineId,
            sessionId = session.sessionId,
            profileName = session.profileName,
            archived = false,
        )
    }

    fun archiveSessionById(
        sessionId: String,
        profileName: String,
        machineId: String = uiState.value.machineId.ifBlank { primaryMachineFlow.value?.machineId.orEmpty() },
        archived: Boolean = true,
        onArchived: ((String) -> Unit)? = null,
    ) {
        if (machineId.isBlank() || sessionId.isBlank()) return
        val actionPast = if (archived) "Archived" else "Restored"
        viewModelScope.launch {
            transientState.update { it.copy(notice = it.notice?.takeUnless { n -> n.isError }) }
            sessionSummaryDao.setArchived(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                isArchived = archived,
            )
            if (archived) {
                onArchived?.invoke(sessionId)
            }
            val synced = gatewaySessionEngine.mutateSessionArchiveWithRetry(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                archived = archived,
                maxRetries = 3,
            )
            if (!synced) {
                transientState.update {
                    it.copy(
                        notice = HubNotice.error(
                            message = "$actionPast locally, but host sync failed.",
                            recoveryAction = HubRecoveryAction.RETRY,
                            retryAction = {
                                archiveSessionById(sessionId, profileName, machineId, archived, onArchived = null)
                            },
                        ),
                    )
                }
            }
        }
    }

    fun renameSession(
        sessionId: String,
        profileName: String,
        newTitle: String,
    ) {
        val trimmed = newTitle.trim()
        val machineId = uiState.value.machineId.ifBlank { primaryMachineFlow.value?.machineId.orEmpty() }
        if (machineId.isBlank() || sessionId.isBlank() || trimmed.isEmpty()) return

        viewModelScope.launch {
            transientState.update { it.copy(notice = it.notice?.takeUnless { n -> n.isError }) }
            sessionSummaryDao.updateTitle(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                title = trimmed,
            )
            try {
                val res = sendRosterMutationWithConflictRetry(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    operation = "rename",
                    payload = JsonObject(mapOf("title" to JsonPrimitive(trimmed))),
                    includeGeneration = false,
                )
                val confirmedTitle = res.title?.trim().orEmpty()
                if (confirmedTitle.isNotEmpty()) {
                    sessionSummaryDao.updateTitle(
                        machineId = machineId,
                        profileName = profileName,
                        sessionId = sessionId,
                        title = confirmedTitle,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
                if (rpcEx.rpcError.code == JsonRpcErrorCodes.METHOD_NOT_FOUND) {
                    try {
                        val legacyRes = gatewaySessionEngine.sendRpc<SessionTitleParams, SessionTitleResult>(
                            machineId = machineId,
                            method = GatewayMethods.SESSION_TITLE,
                            params = SessionTitleParams(
                                sessionId = sessionId,
                                profile = profileName,
                                title = trimmed,
                            ),
                        )
                        if (legacyRes.title.isNotBlank()) {
                            sessionSummaryDao.updateTitle(
                                machineId = machineId,
                                profileName = profileName,
                                sessionId = sessionId,
                                title = legacyRes.title,
                            )
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (legacyErr: Throwable) {
                        transientState.update {
                            it.copy(
                                notice = GatewayErrorMapper.map(
                                    throwable = legacyErr,
                                    fallbackMessage = "Failed to rename session. Please try again.",
                                    retryAction = { renameSession(sessionId, profileName, newTitle) },
                                ),
                            )
                        }
                    }
                } else {
                    transientState.update {
                        it.copy(
                            notice = GatewayErrorMapper.map(
                                throwable = rpcEx,
                                fallbackMessage = "Failed to rename session. Please try again.",
                                retryAction = { renameSession(sessionId, profileName, newTitle) },
                            ),
                        )
                    }
                }
            } catch (err: Throwable) {
                transientState.update {
                    it.copy(
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Failed to rename session. Please try again.",
                            retryAction = { renameSession(sessionId, profileName, newTitle) },
                        ),
                    )
                }
            }
        }
    }

    fun deleteSession(
        sessionId: String,
        profileName: String,
        onDeleted: ((String) -> Unit)? = null,
    ) {
        val machineId = uiState.value.machineId.ifBlank { primaryMachineFlow.value?.machineId.orEmpty() }
        if (machineId.isBlank() || sessionId.isBlank()) return

        viewModelScope.launch {
            transientState.update { it.copy(notice = it.notice?.takeUnless { n -> n.isError }) }
            var remoteDeleteSucceeded = false
            var errorNotice: HubNotice? = null
            try {
                sendRosterMutationWithConflictRetry(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    operation = "delete",
                    payload = JsonObject(emptyMap()),
                    includeGeneration = true,
                )
                remoteDeleteSucceeded = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
                val reason = rpcEx.errorReason()
                when {
                    rpcEx.rpcError.code == JsonRpcErrorCodes.METHOD_NOT_FOUND -> {
                        try {
                            gatewaySessionEngine.sendRpc<SessionDeleteParams, SessionDeleteResult>(
                                machineId = machineId,
                                method = GatewayMethods.SESSION_DELETE,
                                params = SessionDeleteParams(
                                    sessionId = sessionId,
                                    profile = profileName,
                                ),
                            )
                            remoteDeleteSucceeded = true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (legacyErr: Throwable) {
                            val legacyRpc = legacyErr as? GatewaySessionEngine.GatewayRpcException
                            val legacyReason = legacyRpc?.errorReason()
                            errorNotice = if (legacyRpc?.rpcError?.code == 4023 ||
                                legacyReason == "cannot delete an active session"
                            ) {
                                HubNotice.error("Can't delete a chat while it is running. Stop the turn first.")
                            } else {
                                GatewayErrorMapper.map(
                                    throwable = legacyErr,
                                    fallbackMessage = "Unable to delete session. Please try again.",
                                    retryAction = { deleteSession(sessionId, profileName, onDeleted) },
                                )
                            }
                        }
                    }

                    reason == "not_found" || rpcEx.rpcError.code == 4007 -> {
                        remoteDeleteSucceeded = true
                    }

                    reason == "session_busy" || rpcEx.rpcError.code == 4023 -> {
                        errorNotice = HubNotice.error(
                            message = "Can't delete a chat while it is running. Stop the turn first.",
                        )
                    }

                    reason == "session_pinned" -> {
                        errorNotice = HubNotice.error(
                            message = "Unpin this session before deleting it.",
                        )
                    }

                    else -> {
                        errorNotice = GatewayErrorMapper.map(
                            throwable = rpcEx,
                            fallbackMessage = "Unable to delete session. Please try again.",
                            retryAction = { deleteSession(sessionId, profileName, onDeleted) },
                        )
                    }
                }
            } catch (err: Throwable) {
                errorNotice = GatewayErrorMapper.map(
                    throwable = err,
                    fallbackMessage = "Unable to delete session while offline.",
                    retryAction = { deleteSession(sessionId, profileName, onDeleted) },
                )
            }

            if (!remoteDeleteSucceeded) {
                transientState.update { it.copy(notice = errorNotice) }
                return@launch
            }

            sessionSummaryDao.deleteSession(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
            )
            clearCanonicalSessionIfDeleted(machineId, profileName, sessionId)
            gatewaySessionEngine.removeSessionCursor(machineId, sessionId)
            genUiLivingBoardRegistry.clearSession(sessionId)
            transientState.update { it.copy(notice = null) }
            onDeleted?.invoke(sessionId)
        }
    }

    private enum class BulkSingleDeleteOutcome {
        Deleted,
        SkippedActive,
        Failed,
    }

    private suspend fun deleteSingleSessionViaRpc(
        machineId: String,
        profileName: String,
        sessionId: String,
    ): BulkSingleDeleteOutcome = try {
        sendRosterMutationWithConflictRetry(
            machineId = machineId,
            profileName = profileName,
            sessionId = sessionId,
            operation = "delete",
            payload = JsonObject(emptyMap()),
            includeGeneration = true,
        )
        BulkSingleDeleteOutcome.Deleted
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
        val reason = rpcEx.errorReason()
        when {
            rpcEx.rpcError.code == JsonRpcErrorCodes.METHOD_NOT_FOUND -> {
                try {
                    gatewaySessionEngine.sendRpc<SessionDeleteParams, SessionDeleteResult>(
                        machineId = machineId,
                        method = GatewayMethods.SESSION_DELETE,
                        params = SessionDeleteParams(
                            sessionId = sessionId,
                            profile = profileName,
                        ),
                    )
                    BulkSingleDeleteOutcome.Deleted
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (legacyErr: Throwable) {
                    val legacyRpc = legacyErr as? GatewaySessionEngine.GatewayRpcException
                    val legacyReason = legacyRpc?.errorReason()
                    if (legacyRpc?.rpcError?.code == 4023 ||
                        legacyReason == "cannot delete an active session"
                    ) {
                        BulkSingleDeleteOutcome.SkippedActive
                    } else {
                        BulkSingleDeleteOutcome.Failed
                    }
                }
            }

            reason == "not_found" || rpcEx.rpcError.code == 4007 -> BulkSingleDeleteOutcome.Deleted
            reason == "session_busy" || rpcEx.rpcError.code == 4023 -> BulkSingleDeleteOutcome.SkippedActive
            else -> BulkSingleDeleteOutcome.Failed
        }
    } catch (_: Throwable) {
        BulkSingleDeleteOutcome.Failed
    }

    private suspend fun sendRosterMutationWithConflictRetry(
        machineId: String,
        profileName: String,
        sessionId: String,
        operation: String,
        payload: JsonObject,
        includeGeneration: Boolean = false,
    ): SessionMutateResult = gatewaySessionEngine.mutateSessionWithConflictRetry(
        machineId = machineId,
        profileName = profileName,
        sessionId = sessionId,
        operation = operation,
        payload = payload,
        includeGeneration = includeGeneration,
        maxRetries = 3,
    )

    private fun GatewaySessionEngine.GatewayRpcException.errorReason(): String {
        val errorData = rpcError.data as? JsonObject
        return (errorData?.get("reason") as? JsonPrimitive)?.contentOrNull ?: rpcError.message
    }

    /**
     * Creates a new canonical Hermes session passing `source = "gui"` and `client = webapp/hylo`
     * (`W2-D2`) so `hermes-genui` activates native `::blocks{id="..."}` inline drawing automatically.
     */
    fun createNewChat(
        profileOverride: String? = null,
        onError: () -> Unit = {},
        onCreated: (machineId: String, profileName: String, snapshot: CanonicalSnapshot) -> Unit,
    ) {
        val current = uiState.value
        val fallbackMachine = primaryMachineFlow.value
        val machineId = current.machineId.ifBlank { fallbackMachine?.machineId.orEmpty() }
        if (machineId.isBlank() || current.isCreatingSession) {
            onError()
            return
        }
        val baseProfile = current.activeProfileName.takeIf { current.machineId.isNotBlank() }
            ?: fallbackMachine?.activeProfileName
            ?: MachineEntity.DEFAULT_PROFILE_NAME
        val targetProfile = (profileOverride ?: baseProfile)
            .trim()
            .ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }

        viewModelScope.launch {
            transientState.update { it.copy(isCreatingSession = true, notice = null) }
            try {
                if (targetProfile != current.activeProfileName) {
                    machineDao.updateActiveProfile(machineId, targetProfile)
                }
                val clientIdentity = CanonicalClientIdentity(
                    name = "Hylo",
                    version = BuildConfig.VERSION_NAME,
                    kind = CanonicalClientIdentity.DEFAULT_KIND,
                ).normalizedForGateway()

                val snapshot = gatewaySessionEngine.sendRpc<CanonicalCreateParams, CanonicalSnapshot>(
                    machineId = machineId,
                    method = GatewayMethods.SESSION_CREATE,
                    params = CanonicalCreateParams(
                        profile = targetProfile,
                        source = CanonicalCreateParams.DEFAULT_DRAWING_SOURCE,
                        client = clientIdentity,
                    ),
                    timeoutMs = SESSION_CREATE_TIMEOUT_MS,
                )
                val now = System.currentTimeMillis()
                val summary = SessionSummaryEntity(
                    machineId = machineId,
                    profileName = targetProfile,
                    sessionId = snapshot.sessionId,
                    title = snapshot.info.title.orEmpty().ifBlank { "New chat" },
                    preview = "",
                    lastReply = "",
                    model = snapshot.info.model.orEmpty(),
                    source = snapshot.info.source?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
                        ?: CanonicalCreateParams.DEFAULT_DRAWING_SOURCE,
                    gitBranch = snapshot.info.branch?.takeIf { it.isNotBlank() },
                    cwd = snapshot.info.cwd?.takeIf { it.isNotBlank() },
                    messageCount = snapshot.messageCount,
                    isRunning = snapshot.running,
                    isPinned = false,
                    isArchived = false,
                    lastActiveAtEpochMs = now,
                    updatedAtEpochMs = now,
                )
                sessionSummaryDao.upsert(summary)
                transientState.update { it.copy(isCreatingSession = false) }
                onCreated(machineId, targetProfile, snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                onError()
                transientState.update {
                    it.copy(
                        isCreatingSession = false,
                        notice = GatewayErrorMapper.map(
                            throwable = err,
                            fallbackMessage = "Unable to start a new chat. Please try again.",
                            retryAction = { createNewChat(profileOverride, onError, onCreated) },
                        ),
                    )
                }
            }
        }
    }

    internal suspend fun fetchAndMergeRoster(
        machineId: String,
        profileName: String,
        query: String?,
        siblingProfiles: List<String> = emptyList(),
        userInitiated: Boolean = false,
    ) {
        val showCenterSpinner = !userInitiated && uiState.value.sessions.isEmpty()
        transientState.update { state ->
            state.copy(
                isLoading = if (showCenterSpinner) true else state.isLoading,
                isManualRefreshing = if (userInitiated) true else state.isManualRefreshing,
            )
        }
        try {
            val distinctSiblings = siblingProfiles
                .asSequence()
                .filter { it.isNotBlank() && it != profileName }
                .distinct()
                .toList()
            val primaryNextCursor = if (distinctSiblings.isEmpty()) {
                fetchAndMergeSingleProfile(
                    machineId = machineId,
                    profileName = profileName,
                    query = query,
                    autoBackfillInteractive = query.isNullOrBlank(),
                )
            } else {
                coroutineScope {
                    val primaryDeferred = async {
                        fetchAndMergeSingleProfile(
                            machineId = machineId,
                            profileName = profileName,
                            query = query,
                            autoBackfillInteractive = query.isNullOrBlank(),
                        )
                    }
                    val siblingSemaphore = Semaphore(MAX_CONCURRENT_SIBLING_FETCHES)
                    distinctSiblings.forEach { sibling ->
                        launch {
                            siblingSemaphore.withPermit {
                                try {
                                    fetchAndMergeSingleProfile(
                                        machineId = machineId,
                                        profileName = sibling,
                                        query = query,
                                        autoBackfillInteractive = false,
                                    )
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Throwable) {
                                    // Isolate sibling failures so primary and healthy siblings still update.
                                }
                            }
                        }
                    }
                    primaryDeferred.await()
                }
            }
            transientState.update {
                it.copy(
                    isLoading = false,
                    isManualRefreshing = if (userInitiated) false else it.isManualRefreshing,
                    nextCursor = primaryNextCursor,
                )
            }
            if (query.isNullOrBlank()) {
                val client = restClient
                val machine = primaryMachineFlow.value
                if (client != null && machine != null && machine.machineId == machineId) {
                    val emptyCount = runCatching {
                        client.countEmptySessions(machine, profile = profileName).count
                    }.getOrNull()
                    if (emptyCount != null) {
                        transientState.update { it.copy(emptySessionsCount = emptyCount) }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            transientState.update {
                it.copy(
                    notice = GatewayErrorMapper.map(
                        throwable = err,
                        fallbackMessage = "Unable to refresh sessions. Please try again.",
                        retryAction = { refreshRoster() },
                    ),
                )
            }
        } finally {
            transientState.update {
                it.copy(
                    isLoading = false,
                    isManualRefreshing = if (userInitiated) false else it.isManualRefreshing,
                )
            }
        }
    }

    internal var listSessionsOverride: (suspend (String, CanonicalListParams) -> CanonicalListResult)? = null

    private suspend fun listSessionsWithLegacyFallback(
        machineId: String,
        params: CanonicalListParams,
    ): CanonicalListResult =
        listSessionsOverride?.invoke(machineId, params)
            ?: gatewaySessionEngine.engineListSessionsWithLegacyFallback(machineId, params)

    private suspend fun fetchAndMergeSingleProfile(
        machineId: String,
        profileName: String,
        query: String?,
        autoBackfillInteractive: Boolean,
    ): String? {
        val (firstStoredResult, liveResult) = coroutineScope {
            val storedDeferred = async {
                listSessionsWithLegacyFallback(
                    machineId = machineId,
                    params = CanonicalListParams(
                        profile = profileName,
                        scope = "stored",
                        picker = true,
                        limit = DEFAULT_PAGE_LIMIT,
                        query = query,
                    ),
                )
            }
            val liveDeferred = async {
                runCatching {
                    listSessionsWithLegacyFallback(
                        machineId = machineId,
                        params = CanonicalListParams(
                            profile = profileName,
                            scope = "live",
                            picker = true,
                            query = query,
                        ),
                    )
                }.getOrDefault(CanonicalListResult(sessions = emptyList(), scope = "live"))
            }
            storedDeferred.await() to liveDeferred.await()
        }

        val allStoredRows = ArrayList<CanonicalSessionListRow>(firstStoredResult.sessions)
        var cursor = firstStoredResult.nextCursor?.takeIf { it.isNotBlank() }

        // Hosts with busy cron schedules can fill the newest rows with cron runs; page forward a
        // few batches automatically so interactive chats stay visible by default.
        if (autoBackfillInteractive) {
            var extraPages = 0
            while (
                cursor != null &&
                extraPages < MAX_AUTO_BACKFILL_PAGES &&
                allStoredRows.count { row ->
                    !SessionCategoryClassifier.isCron(row.source, row.effectiveSessionId) &&
                        !SessionCategoryClassifier.isBot(row.source, row.title)
                } < TARGET_INITIAL_INTERACTIVE_COUNT
            ) {
                val nextPage = runCatching {
                    listSessionsWithLegacyFallback(
                        machineId = machineId,
                        params = CanonicalListParams(
                            profile = profileName,
                            scope = "stored",
                            picker = true,
                            limit = DEFAULT_PAGE_LIMIT,
                            query = query,
                            cursor = cursor,
                        ),
                    )
                }.getOrNull() ?: break
                if (nextPage.sessions.isEmpty()) {
                    cursor = null
                    break
                }
                allStoredRows += nextPage.sessions
                cursor = nextPage.nextCursor?.takeIf { it.isNotBlank() }
                extraPages++
            }
        }

        val now = System.currentTimeMillis()
        val storedById = allStoredRows
            .filter { it.effectiveSessionId.isNotBlank() }
            .associateBy { it.effectiveSessionId }
        val liveById = liveResult.sessions
            .filter { it.effectiveSessionId.isNotBlank() }
            .associateBy { it.effectiveSessionId }

        val orderedIds = LinkedHashSet<String>().apply {
            addAll(liveById.keys)
            addAll(storedById.keys)
        }

        val isFullRosterSync = query.isNullOrBlank() && cursor == null
        val protectedCanonicalId = agentProfileDao.getProfile(machineId, profileName)
            ?.canonicalSessionId
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        sessionSummaryDao.mergeProfileSync(
            machineId = machineId,
            profileName = profileName,
            pruneMissing = isFullRosterSync,
            protectedSessionIds = setOfNotNull(protectedCanonicalId),
        ) { existingById ->
            orderedIds.map { sid ->
                mergeRowWithExisting(
                    machineId = machineId,
                    profileName = profileName,
                    storedRow = storedById[sid],
                    liveRow = liveById[sid],
                    existing = existingById[sid],
                    nowEpochMs = now,
                )
            }
        }
        return cursor
    }

    private suspend fun clearCanonicalSessionIfDeleted(
        machineId: String,
        profileName: String,
        deletedSessionId: String,
    ) {
        if (deletedSessionId.isBlank()) return
        val existingCanonical = agentProfileDao.getProfile(machineId, profileName)
            ?.canonicalSessionId
            ?.trim()
        if (existingCanonical == deletedSessionId) {
            agentProfileDao.updateCanonicalSession(
                machineId = machineId,
                profileName = profileName,
                sessionId = null,
                title = null,
                lastActiveMs = null,
            )
        }
    }

    internal fun mergeRowWithExisting(
        machineId: String,
        profileName: String,
        storedRow: CanonicalSessionListRow?,
        liveRow: CanonicalSessionListRow?,
        existing: SessionSummaryEntity?,
        nowEpochMs: Long,
    ): SessionSummaryEntity {
        val primary = liveRow ?: storedRow!!
        val fallback = storedRow ?: liveRow!!
        val sid = primary.effectiveSessionId

        val resolvedTitle = primary.title.ifBlank { fallback.title }.ifBlank { existing?.title.orEmpty() }
        val resolvedPreview = primary.preview?.takeIf { it.isNotBlank() }
            ?: fallback.preview?.takeIf { it.isNotBlank() }
            ?: existing?.preview.orEmpty()
        val resolvedLastReply = primary.lastReply?.takeIf { it.isNotBlank() }
            ?: fallback.lastReply?.takeIf { it.isNotBlank() }
            ?: existing?.lastReply.orEmpty()
        val resolvedModel = primary.model?.takeIf { it.isNotBlank() }
            ?: fallback.model?.takeIf { it.isNotBlank() }
            ?: existing?.model.orEmpty()
        val resolvedSource = primary.source?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            ?: fallback.source?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            ?: existing?.source
        val resolvedWorkspace = primary.workspace?.takeIf { it.isNotBlank() }
            ?: fallback.workspace?.takeIf { it.isNotBlank() }
            ?: existing?.workspace
        val resolvedBranch = primary.gitBranch?.takeIf { it.isNotBlank() }
            ?: fallback.gitBranch?.takeIf { it.isNotBlank() }
            ?: existing?.gitBranch
        val resolvedCwd = primary.cwd?.takeIf { it.isNotBlank() }
            ?: fallback.cwd?.takeIf { it.isNotBlank() }
            ?: existing?.cwd
        val resolvedMsgCount = maxOf(
            liveRow?.messageCount ?: 0,
            storedRow?.messageCount ?: 0,
            existing?.messageCount ?: 0,
        )
        val resolvedRunning = (liveRow?.running == true) || (storedRow?.running == true)
        val resolvedPinned = liveRow?.pinned ?: storedRow?.pinned ?: existing?.isPinned ?: false
        val resolvedArchived = liveRow?.archived ?: storedRow?.archived ?: existing?.isArchived ?: false

        val activeSeconds = listOfNotNull(
            liveRow?.lastActiveAt,
            storedRow?.lastActiveAt,
            liveRow?.startedAt,
            storedRow?.startedAt,
        ).maxOrNull()
        val resolvedLastActiveMs = activeSeconds?.let { (it * 1_000.0).roundToLong() }
            ?: existing?.lastActiveAtEpochMs
            ?: nowEpochMs

        return SessionSummaryEntity(
            machineId = machineId,
            profileName = profileName,
            sessionId = sid,
            title = resolvedTitle,
            preview = resolvedPreview,
            lastReply = resolvedLastReply,
            model = resolvedModel,
            source = resolvedSource,
            gitBranch = resolvedBranch,
            cwd = resolvedCwd,
            messageCount = resolvedMsgCount,
            isRunning = resolvedRunning,
            isPinned = resolvedPinned,
            isArchived = resolvedArchived,
            lastActiveAtEpochMs = resolvedLastActiveMs,
            updatedAtEpochMs = nowEpochMs,
            workspace = resolvedWorkspace,
            lastReadAtEpochMs = existing?.lastReadAtEpochMs ?: resolvedLastActiveMs,
            folderId = existing?.folderId,
            projectId = existing?.projectId,
            projectName = existing?.projectName,
        )
    }

    companion object {
        const val DEFAULT_PAGE_LIMIT: Int = 200
        const val SESSION_CREATE_TIMEOUT_MS: Long = 30_000L
        const val BULK_RPC_CONCURRENCY: Int = 6
        private const val TARGET_INITIAL_INTERACTIVE_COUNT: Int = 15
        private const val MAX_AUTO_BACKFILL_PAGES: Int = 3
        internal const val MAX_CONCURRENT_SIBLING_FETCHES: Int = 4
    }
}

private val HTML_TAG_REGEX = Regex("<[^>]+>")
private val MULTI_WHITESPACE_REGEX = Regex("\\s+")

private fun sanitizeSearchSnippet(raw: String): String =
    HTML_TAG_REGEX.replace(raw, "")
        .replace(MULTI_WHITESPACE_REGEX, " ")
        .trim()
        .take(160)

internal fun extractLocalTranscriptSearchMatches(
    entries: List<SessionTranscriptCacheEntity>,
    query: String,
): Pair<Set<String>, Map<String, String>> {
    val needle = query.trim()
    if (needle.isEmpty() || entries.isEmpty()) return emptySet<String>() to emptyMap()
    val matchedKeys = LinkedHashSet<String>()
    val snippets = LinkedHashMap<String, String>()
    for (entry in entries) {
        val rows = entry.decodeRows()
        if (rows.isEmpty()) continue
        var matchedSnippet: String? = null
        for (row in rows) {
            val fields = extractSearchableTranscriptTexts(row)
            for (field in fields) {
                if (field.contains(needle, ignoreCase = true)) {
                    matchedSnippet = buildLocalSearchSnippet(field, needle)
                    break
                }
            }
            if (matchedSnippet != null) break
        }
        if (matchedSnippet != null) {
            val key = chatsSessionCompositeKey(entry.profileName, entry.sessionId)
            matchedKeys.add(key)
            if (matchedSnippet.isNotBlank()) {
                snippets[key] = matchedSnippet
            }
        }
    }
    return matchedKeys to snippets
}

private fun extractSearchableTranscriptTexts(row: StoredTranscriptRow): List<String> {
    val texts = ArrayList<String>(3)
    row.text?.takeIf { it.isNotBlank() }?.let(texts::add)
    row.reasoning?.takeIf { it.isNotBlank() }?.let(texts::add)
    extractJsonTextValues(row.content, texts)
    return texts
}

private fun extractJsonTextValues(
    element: JsonElement?,
    out: MutableList<String>,
) {
    when (element) {
        null -> Unit
        is JsonPrimitive -> {
            if (element.isString) {
                element.contentOrNull?.takeIf { it.isNotBlank() }?.let(out::add)
            }
        }
        is JsonArray -> {
            for (child in element) {
                extractJsonTextValues(child, out)
            }
        }
        is JsonObject -> {
            for (value in element.values) {
                extractJsonTextValues(value, out)
            }
        }
    }
}

private fun buildLocalSearchSnippet(
    rawText: String,
    query: String,
): String {
    val normalized = sanitizeSearchSnippet(rawText)
    if (normalized.isEmpty()) return ""
    val normalizedFull = HTML_TAG_REGEX.replace(rawText, "")
        .replace(MULTI_WHITESPACE_REGEX, " ")
        .trim()
    val idx = normalizedFull.indexOf(query, ignoreCase = true)
    if (idx < 0 || normalizedFull.length <= 160) {
        return normalizedFull.take(160)
    }
    val start = (idx - 48).coerceAtLeast(0)
    val end = (start + 156).coerceAtMost(normalizedFull.length)
    val prefix = if (start > 0) "…" else ""
    val suffix = if (end < normalizedFull.length) "…" else ""
    return (prefix + normalizedFull.substring(start, end).trim() + suffix).take(160)
}

private fun mapSearchHitToEntity(
    machineId: String,
    hit: SessionSearchHit,
    fallbackEpochMs: Long,
): SessionSummaryEntity {
    val sid = hit.effectiveSessionId().trim()
    val prof = hit.profile.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
    val activeSec = hit.lastActive ?: hit.sessionStarted ?: hit.startedAt
    val lastActiveMs = activeSec?.let { (it * 1_000.0).roundToLong() } ?: fallbackEpochMs
    val preview = hit.preview?.takeIf { it.isNotBlank() }
        ?: hit.snippet?.let(::sanitizeSearchSnippet).orEmpty()
    return SessionSummaryEntity(
        machineId = machineId,
        profileName = prof,
        sessionId = sid,
        title = hit.title?.takeIf { it.isNotBlank() } ?: sid.take(12),
        preview = preview,
        lastReply = "",
        model = hit.model.orEmpty(),
        source = hit.source?.trim()?.lowercase()?.takeIf { it.isNotBlank() },
        gitBranch = null,
        cwd = null,
        messageCount = hit.messageCount,
        isRunning = hit.isActive,
        isPinned = false,
        isArchived = hit.archived,
        lastActiveAtEpochMs = lastActiveMs,
        updatedAtEpochMs = fallbackEpochMs,
        lastReadAtEpochMs = lastActiveMs,
    )
}

private fun buildAttentionItems(
    machineId: String,
    fallbackProfile: String,
    pendingRequests: List<PendingServerRequest>,
    pendingConnections: List<PendingConnectionOperation> = emptyList(),
    sessions: List<SessionSummaryEntity>,
): List<AttentionSessionItem> {
    if (pendingRequests.isEmpty() && pendingConnections.isEmpty()) return emptyList()
    val bySessionId = sessions.associateBy { it.sessionId }
    val requestItems = pendingRequests
        .filter { req -> req.machineId.isBlank() || machineId.isBlank() || req.machineId == machineId }
        .mapNotNull { req ->
            val sid = req.sessionId.ifBlank { req.payload.sessionId }.trim()
            if (sid.isEmpty()) return@mapNotNull null
            val matched = bySessionId[sid]
            val profile = matched?.profileName?.ifBlank { fallbackProfile } ?: fallbackProfile
            val title = matched?.title?.ifBlank { null } ?: "Session ${sid.take(8)}"
            val (badge, summary, highRisk) = when (val payload = req.payload) {
                is ServerRequestPayload.Approval -> {
                    val hr = payload.params.isHighRiskApproval()
                    val cmd = payload.params.command.ifBlank { payload.params.description }
                        .ifBlank { payload.params.path ?: payload.params.host ?: "Permission needed" }
                    Triple(if (hr) "HIGH RISK" else "APPROVAL", cmd.take(96), hr)
                }
                is ServerRequestPayload.Clarify -> {
                    val q = payload.params.questions.firstOrNull()?.question.orEmpty()
                        .ifBlank { "Agent asked a question" }
                    Triple("QUESTION", q.take(96), false)
                }
                is ServerRequestPayload.Sudo -> Triple("SUDO", "Sudo authentication requested", true)
                is ServerRequestPayload.Secret -> Triple("SECRET", "Credential input requested", true)
                is ServerRequestPayload.VaultCode,
                is ServerRequestPayload.VaultUnlock,
                is ServerRequestPayload.VaultSaveLogin,
                -> Triple("VAULT", "Vault authentication requested", true)
                is ServerRequestPayload.BrowserHandoff -> {
                    val reason = payload.params.reason.ifBlank { "Take control needed" }
                    Triple("BROWSER", "${payload.params.displayOrigin} · $reason".take(96), true)
                }
                is ServerRequestPayload.Unsupported -> Triple("ACTION", "Respond to ${req.method}", false)
            }
            AttentionSessionItem(
                requestId = req.id,
                machineId = req.machineId.ifBlank { machineId },
                profileName = profile,
                sessionId = sid,
                title = title,
                badgeLabel = badge,
                summary = summary,
                isHighRisk = highRisk,
            )
        }
    val connectionItems = pendingConnections
        .filter { op -> op.machineId.isBlank() || machineId.isBlank() || op.machineId == machineId }
        .mapNotNull { op ->
            val sid = op.sessionId.ifBlank { op.storedSessionId }.trim()
            if (sid.isEmpty()) return@mapNotNull null
            val matched = bySessionId[sid]
                ?: op.storedSessionId.takeIf { it.isNotBlank() }?.let { bySessionId[it] }
            val profile = matched?.profileName?.ifBlank { null }
                ?: op.profileName?.takeIf { it.isNotBlank() }
                ?: fallbackProfile
            val title = matched?.title?.ifBlank { null } ?: "Session ${sid.take(8)}"
            val isElevated = op.hasSecretFields || op.targets.any { it.kind == ConnectionTargetKinds.MCP }
            AttentionSessionItem(
                requestId = "conn:${op.opId}",
                machineId = op.machineId.ifBlank { machineId },
                profileName = profile,
                sessionId = sid,
                title = title,
                badgeLabel = "CONNECTION",
                summary = op.primaryTargetSummary.take(96),
                isHighRisk = isElevated,
            )
        }
    return (requestItems + connectionItems).sortedByDescending { it.isHighRisk }
}

private data class RosterObserveFlags(
    val showOtherProfiles: Boolean,
    val showArchived: Boolean,
    val focusedBotProfile: String?,
    val isSearching: Boolean,
)

private data class RosterObserveConfig(
    val showOtherProfiles: Boolean,
    val showArchived: Boolean,
    val focusedBotProfile: String?,
    val appMode: AppExperienceMode,
    val isSearching: Boolean,
)

private data class LocalTranscriptSearchTrigger(
    val machine: MachineEntity?,
    val query: String,
    val showOtherProfiles: Boolean,
    val focusedBotProfile: String?,
    val appMode: AppExperienceMode,
)

private data class RosterFetchModeConfig(
    val appMode: AppExperienceMode,
    val showOtherProfiles: Boolean,
    val showHiddenBots: Boolean,
    val focusedBotProfile: String?,
)

private data class RosterFetchRequest(
    val target: Pair<String, String>?,
    val isConnected: Boolean,
    val query: String,
    val appMode: AppExperienceMode,
    val showOtherProfiles: Boolean,
    val showHiddenBots: Boolean,
    val focusedBotProfile: String?,
    val profileNames: List<String>,
)

private data class RemoteSearchTrigger(
    val machine: MachineEntity?,
    val isConnected: Boolean,
    val query: String,
    val showOtherProfiles: Boolean,
    val focusedBotProfile: String?,
    val appMode: AppExperienceMode,
)

private data class LocalOrganizationSnapshot(
    val folders: List<ChatFolderEntity> = emptyList(),
    val tags: List<ChatTagEntity> = emptyList(),
    val tagIdsBySessionKey: Map<String, Set<String>> = emptyMap(),
)
