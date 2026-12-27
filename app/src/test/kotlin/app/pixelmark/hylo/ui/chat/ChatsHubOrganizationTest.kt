package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.ChatFolderEntity
import app.pixelmark.hylo.core.database.entity.ChatTagEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.CanonicalSnapshotInfo
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.ProjectRef
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.io.File
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class ChatsHubOrganizationTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var prefsScope: CoroutineScope
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var server: MockWebServer
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val rpcHandlerRef = AtomicReference<((WebSocket, JsonObject) -> Boolean)?>(null)
    private val createdViewModels = mutableListOf<ChatsHubViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        val prefsFile = File(tempFolder.newFolder("org_prefs"), "org.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(
            scope = prefsScope,
            produceFile = { prefsFile },
        )
        preferencesRepository = HyloPreferencesRepository(dataStore)

        vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host ->
            listOf(InetAddress.getByName(host))
        }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
            initialBackoffMs = 25L,
            maxBackoffMs = 50L,
            jitterFactorProvider = { 0.0 },
        )

        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trackedSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":false}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                if (rpcHandlerRef.get()?.invoke(webSocket, frame) == true) return
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-org","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                    )
                }
            }
        }

        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_org","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun tearDown() {
        trackedSockets.forEach { runCatching { it.close(1000, "teardown") } }
        sessionEngine.disconnect()
        collectorScope.cancel()
        createdViewModels.forEach { it.viewModelScope.cancel() }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        prefsScope.cancel()
        runCatching { server.shutdown() }
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    private fun sampleSession(
        profileName: String,
        sessionId: String,
        title: String,
        lastActiveAtEpochMs: Long = 5_000L,
        isArchived: Boolean = false,
        folderId: String? = null,
        projectId: String? = null,
        projectName: String? = null,
    ): SessionSummaryEntity = SessionSummaryEntity(
        machineId = "m1",
        profileName = profileName,
        sessionId = sessionId,
        title = title,
        preview = "Preview for $title",
        lastReply = "Reply for $title",
        model = "gemini-4-carbon",
        lastActiveAtEpochMs = lastActiveAtEpochMs,
        updatedAtEpochMs = lastActiveAtEpochMs,
        isArchived = isArchived,
        folderId = folderId,
        projectId = projectId,
        projectName = projectName,
    )

    private fun seedMachineAndSessions() = runBlocking {
        val baseUrl = server.url("/").toString().trimEnd('/')
        database.machineDao().upsertAsPrimary(
            MachineEntity(
                machineId = "m1",
                displayName = "Primary Host",
                baseUrl = baseUrl,
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
        )
        vault.saveNativeTokens("m1", accessToken = "at_org", refreshToken = "rt_org")
        database.agentProfileDao().upsert(
            AgentProfileEntity(
                machineId = "m1",
                profileName = "default",
                displayName = "Hermes",
                description = "Primary assistant",
                modelName = "gemini-4-carbon",
                providerName = "google",
                seedColorArgb = AgentIdentityDefaults.defaultSeedArgbForProfile("default"),
                shapeId = AgentIdentityDefaults.defaultShapeIdForProfile("default"),
                isActiveOnHost = true,
                updatedAtEpochMs = 1_000L,
            ),
        )
        database.agentProfileDao().upsert(
            AgentProfileEntity(
                machineId = "m1",
                profileName = "coder",
                displayName = "Coder",
                description = "Code specialist",
                modelName = "gemini-4-carbon",
                providerName = "google",
                seedColorArgb = AgentIdentityDefaults.defaultSeedArgbForProfile("coder"),
                shapeId = AgentIdentityDefaults.defaultShapeIdForProfile("coder"),
                isActiveOnHost = true,
                updatedAtEpochMs = 1_000L,
            ),
        )
        database.sessionSummaryDao().upsertAll(
            listOf(
                sampleSession(
                    profileName = "default",
                    sessionId = "s1",
                    title = "Deploy API gateway",
                    lastActiveAtEpochMs = 5_000L,
                    projectId = "proj-core",
                    projectName = "Hermes Core",
                ),
                sampleSession(
                    profileName = "default",
                    sessionId = "s2",
                    title = "Review database schema",
                    lastActiveAtEpochMs = 4_000L,
                    projectId = "proj-core",
                    projectName = "Hermes Core",
                ),
                sampleSession(
                    profileName = "coder",
                    sessionId = "s3",
                    title = "Fix mobile navigation",
                    lastActiveAtEpochMs = 3_000L,
                    projectId = "proj-mobile",
                    projectName = "Hylo Android",
                ),
                sampleSession(
                    profileName = "default",
                    sessionId = "s4",
                    title = "Archived retrospective",
                    lastActiveAtEpochMs = 2_000L,
                    isArchived = true,
                ),
            ),
        )
    }

    private fun createHubViewModel(): ChatsHubViewModel {
        val vm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            preferencesRepository = preferencesRepository,
            chatOrganizationDao = database.chatOrganizationDao(),
        )
        createdViewModels.add(vm)
        collectorScope.launch { vm.uiState.collect { } }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return vm
    }

    private fun awaitCondition(description: String, timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Timed out waiting for: $description", predicate())
    }

    @Test
    fun folderCrud_oneLevelNesting_reorder_filterIncludesChildren_andDeleteKeepsSessions() {
        seedMachineAndSessions()
        val vm = createHubViewModel()
        vm.toggleShowOtherProfiles()
        awaitCondition("initial sessions loaded") {
            vm.uiState.value.sessions.map { it.sessionId }.containsAll(listOf("s1", "s2", "s3"))
        }

        vm.createFolder(name = "Work")
        awaitCondition("Work folder created") {
            vm.uiState.value.folders.any { it.name == "Work" }
        }
        val work = vm.uiState.value.folders.first { it.name == "Work" }

        vm.createFolder(name = "Personal")
        awaitCondition("Personal folder created") {
            vm.uiState.value.folders.any { it.name == "Personal" }
        }
        val personal = vm.uiState.value.folders.first { it.name == "Personal" }
        assertTrue(work.sortOrder < personal.sortOrder)

        // Move Personal up before Work
        vm.moveFolderOrder(personal.folderId, direction = -1)
        awaitCondition("Personal moved before Work") {
            val roots = vm.uiState.value.folders.filter { it.parentFolderId == null }
            roots.firstOrNull()?.folderId == personal.folderId
        }

        // Create child folder under Work
        vm.createFolder(name = "Backend", parentFolderId = work.folderId)
        awaitCondition("Backend child folder created") {
            vm.uiState.value.folders.any { it.name == "Backend" && it.parentFolderId == work.folderId }
        }
        val backend = vm.uiState.value.folders.first { it.name == "Backend" }

        // Attempt to create a grandchild under Backend -> clamped to Backend's root parent (Work)
        vm.createFolder(name = "Grandchild", parentFolderId = backend.folderId)
        awaitCondition("Grandchild clamped to Work root parent") {
            vm.uiState.value.folders.any { it.name == "Grandchild" && it.parentFolderId == work.folderId }
        }

        // Rename Work -> Engineering
        vm.renameFolder(work.folderId, "Engineering")
        awaitCondition("Work renamed to Engineering") {
            vm.uiState.value.folders.any { it.folderId == work.folderId && it.name == "Engineering" }
        }

        // Assign s1 to Engineering (parent) and s2 to Backend (child)
        val s1 = vm.uiState.value.sessions.first { it.sessionId == "s1" }
        val s2 = vm.uiState.value.sessions.first { it.sessionId == "s2" }
        vm.assignSessionFolder(s1, work.folderId)
        vm.assignSessionFolder(s2, backend.folderId)
        awaitCondition("folder assignments visible in state") {
            vm.uiState.value.sessions.firstOrNull { it.sessionId == "s1" }?.folderId == work.folderId &&
                vm.uiState.value.sessions.firstOrNull { it.sessionId == "s2" }?.folderId == backend.folderId
        }

        // Filtering by parent folder includes both parent (s1) and child (s2), excludes unassigned (s3)
        vm.selectFolderFilter(work.folderId)
        awaitCondition("parent folder filter matches parent + child") {
            vm.uiState.value.sessions.map { it.sessionId }.toSet() == setOf("s1", "s2")
        }

        // Filtering by child folder matches only s2
        vm.selectFolderFilter(backend.folderId)
        awaitCondition("child folder filter matches only child") {
            vm.uiState.value.sessions.map { it.sessionId } == listOf("s2")
        }

        // Deleting Backend keeps s2 in Room (folderId == null) and clears active filter
        vm.deleteFolder(backend.folderId)
        awaitCondition("Backend deleted and s2 remains visible unfiltered") {
            vm.uiState.value.selectedFolderId == null &&
                vm.uiState.value.folders.none { it.folderId == backend.folderId } &&
                vm.uiState.value.sessions.any { it.sessionId == "s2" && it.folderId == null }
        }
    }

    @Test
    fun tagsAndProjectFilters_composeWithSearchArchiveAndBotFirstGroups() {
        seedMachineAndSessions()
        val vm = createHubViewModel()
        vm.toggleShowOtherProfiles()
        awaitCondition("sessions loaded") {
            vm.uiState.value.sessions.size == 3
        }

        // Available projects derived from Room cached ProjectRef metadata
        assertEquals(
            setOf("proj-core", "proj-mobile"),
            vm.uiState.value.availableProjects.map { it.projectId }.toSet(),
        )

        // Create tags + case-insensitive duplicate guard
        vm.createTag("urgent")
        awaitCondition("urgent tag created") { vm.uiState.value.tags.any { it.name == "urgent" } }
        vm.createTag("URGENT")
        vm.createTag("release")
        awaitCondition("release tag created") { vm.uiState.value.tags.any { it.name == "release" } }
        assertEquals(2, vm.uiState.value.tags.size)

        val urgent = vm.uiState.value.tags.first { it.name == "urgent" }
        val release = vm.uiState.value.tags.first { it.name == "release" }

        val s1 = vm.uiState.value.sessions.first { it.sessionId == "s1" }
        val s2 = vm.uiState.value.sessions.first { it.sessionId == "s2" }
        val s3 = vm.uiState.value.sessions.first { it.sessionId == "s3" }

        // Attach tags: s1 has [urgent, release], s2 has [urgent], s3 has [release]
        vm.toggleSessionTag(s1, urgent.tagId)
        vm.toggleSessionTag(s1, release.tagId)
        vm.toggleSessionTag(s2, urgent.tagId)
        vm.toggleSessionTag(s3, release.tagId)
        awaitCondition("tags attached") {
            vm.uiState.value.tagIdsBySessionKey[chatsSessionCompositeKey("default", "s1")]?.size == 2 &&
                vm.uiState.value.tagIdsBySessionKey[chatsSessionCompositeKey("default", "s2")]?.size == 1 &&
                vm.uiState.value.tagIdsBySessionKey[chatsSessionCompositeKey("coder", "s3")]?.size == 1
        }

        // Single tag filter: urgent -> s1, s2
        vm.toggleTagFilter(urgent.tagId)
        awaitCondition("single tag filter") {
            vm.uiState.value.sessions.map { it.sessionId }.toSet() == setOf("s1", "s2")
        }

        // Multi-tag intersection: urgent + release -> only s1
        vm.toggleTagFilter(release.tagId)
        awaitCondition("multi-tag intersection") {
            vm.uiState.value.sessions.map { it.sessionId } == listOf("s1")
        }

        // Clear and filter by Gateway project + search query
        vm.clearOrganizationFilters()
        vm.selectProjectFilter("proj-core")
        awaitCondition("project filter") {
            vm.uiState.value.sessions.map { it.sessionId }.toSet() == setOf("s1", "s2")
        }
        vm.onSearchQueryChanged("schema")
        awaitCondition("project + search composition") {
            vm.uiState.value.sessions.map { it.sessionId } == listOf("s2")
        }

        // Switch to Bot-First mode: botGroups also reflect project filter
        vm.clearSearchQuery()
        vm.setAppModeOverrideForTesting(AppExperienceMode.BOT_FIRST)
        vm.selectProjectFilter("proj-mobile")
        awaitCondition("Bot-First groups filtered by project") {
            val groups = vm.uiState.value.botGroups
            groups.size == 1 &&
                groups.first().profile.profileName == "coder" &&
                groups.first().recentSessions.map { it.sessionId } == listOf("s3")
        }
    }

    @Test
    fun bulkOrganization_andGatewayRosterUpsertPreserveLocalMetadata() {
        seedMachineAndSessions()
        val vm = createHubViewModel()
        vm.toggleShowOtherProfiles()
        awaitCondition("sessions loaded") { vm.uiState.value.sessions.size == 3 }

        vm.createFolder("Sprint 42")
        vm.createTag("triaged")
        awaitCondition("folder and tag ready") {
            vm.uiState.value.folders.any { it.name == "Sprint 42" } &&
                vm.uiState.value.tags.any { it.name == "triaged" }
        }
        val sprintFolder = vm.uiState.value.folders.first { it.name == "Sprint 42" }
        val triagedTag = vm.uiState.value.tags.first { it.name == "triaged" }

        val s1 = vm.uiState.value.sessions.first { it.sessionId == "s1" }
        val s2 = vm.uiState.value.sessions.first { it.sessionId == "s2" }
        val s3 = vm.uiState.value.sessions.first { it.sessionId == "s3" }

        // Bulk assign folder to s1 & s3
        vm.enterSelectionMode(s1)
        vm.toggleSessionSelected(s3)
        awaitCondition("two sessions selected for bulk folder") {
            vm.uiState.value.selectedSessionKeys.size == 2
        }
        vm.bulkAssignFolderToSelected(sprintFolder.folderId)
        awaitCondition("bulk folder applied and selection mode exited") {
            !vm.uiState.value.isSelectionMode &&
                vm.uiState.value.sessions.first { it.sessionId == "s1" }.folderId == sprintFolder.folderId &&
                vm.uiState.value.sessions.first { it.sessionId == "s3" }.folderId == sprintFolder.folderId
        }

        // Bulk apply tag to s1 & s2
        vm.enterSelectionMode(s1)
        vm.toggleSessionSelected(s2)
        awaitCondition("two sessions selected for bulk tag") {
            vm.uiState.value.selectedSessionKeys.size == 2
        }
        vm.bulkApplyTagToSelected(triagedTag.tagId, attach = true)
        awaitCondition("bulk tag applied") {
            triagedTag.tagId in vm.uiState.value.tagIdsBySessionKey[chatsSessionCompositeKey("default", "s1")].orEmpty() &&
                triagedTag.tagId in vm.uiState.value.tagIdsBySessionKey[chatsSessionCompositeKey("default", "s2")].orEmpty()
        }
        vm.exitSelectionMode()

        // Simulate a Gateway roster refresh overwriting title/preview with null local fields
        runBlocking {
            database.sessionSummaryDao().upsertAll(
                listOf(
                    sampleSession(
                        profileName = "default",
                        sessionId = "s1",
                        title = "Deploy API gateway (synced)",
                        lastActiveAtEpochMs = 9_000L,
                        folderId = null,
                        projectId = null,
                        projectName = null,
                    ),
                ),
            )
        }

        awaitCondition("synced row preserves local folder, project, and tags") {
            val refreshed = vm.uiState.value.sessions.firstOrNull { it.sessionId == "s1" }
            refreshed != null &&
                refreshed.title == "Deploy API gateway (synced)" &&
                refreshed.folderId == sprintFolder.folderId &&
                refreshed.projectId == "proj-core" &&
                refreshed.projectName == "Hermes Core" &&
                triagedTag.tagId in vm.uiState.value.tagIdsBySessionKey[chatsSessionCompositeKey("default", "s1")].orEmpty()
        }
    }

    @Test
    fun chatThreadSnapshot_persistsGatewayProjectRefIntoRoomAndChatsHub() {
        seedMachineAndSessions()
        runBlocking {
            database.sessionSummaryDao().upsert(
                sampleSession(
                    profileName = "default",
                    sessionId = "sess-proj",
                    title = "Investigate Gateway project",
                    lastActiveAtEpochMs = 6_000L,
                ),
            )
        }

        sessionEngine.connect("m1", force = true)
        awaitCondition("sessionEngine connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }

        val genUiRepo = GenUiBoardRepository(restClient = restClient, scope = engineScope)
        val genUiRegistry = GenUiLivingBoardRegistry()
        val threadVm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = genUiRepo,
            genUiLivingBoardRegistry = genUiRegistry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        )
        val hubVm = createHubViewModel()
        collectorScope.launch { threadVm.uiState.collect { } }
        try {
            val snapshot = CanonicalSnapshot(
                sessionId = "sess-proj",
                info = CanonicalSnapshotInfo(
                    title = "Investigate Gateway project",
                    project = ProjectRef(
                        id = "proj-hermes-gw",
                        slug = "hermes-gw",
                        name = "Hermes Gateway",
                        primaryPath = "/srv/hermes-gw",
                    ),
                ),
                messages = emptyList(),
            )
            threadVm.openCreatedSession("m1", "default", snapshot)

            awaitCondition("Room session updated with Gateway ProjectRef") {
                val entity = runBlocking {
                    database.sessionSummaryDao().observeSession("m1", "default", "sess-proj").first()
                }
                entity?.projectId == "proj-hermes-gw" && entity.projectName == "Hermes Gateway"
            }
            awaitCondition("ChatsHub surfaces cached Gateway project chip") {
                hubVm.uiState.value.availableProjects.any {
                    it.projectId == "proj-hermes-gw" && it.projectName == "Hermes Gateway"
                }
            }
        } finally {
            threadVm.viewModelScope.cancel()
        }
    }

    @Test
    fun classicModeUi_rendersOrganizationFilterChipsAndRowBadges() {
        val folder = ChatFolderEntity(
            folderId = "f-work",
            machineId = "m1",
            name = "Work",
            sortOrder = 0,
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 1_000L,
        )
        val tag = ChatTagEntity(
            tagId = "t-urgent",
            machineId = "m1",
            name = "urgent",
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 1_000L,
        )
        val session = sampleSession(
            profileName = "default",
            sessionId = "s-ui-1",
            title = "Ship local folders",
            folderId = folder.folderId,
            projectId = "proj-hylo",
            projectName = "Hylo",
        )
        val profile = AgentProfileEntity(
            machineId = "m1",
            profileName = "default",
            displayName = "Hermes",
            description = "Primary",
            modelName = "gemini-4-carbon",
            providerName = "google",
            seedColorArgb = AgentIdentityDefaults.defaultSeedArgbForProfile("default"),
            shapeId = AgentIdentityDefaults.defaultShapeIdForProfile("default"),
            isActiveOnHost = true,
            updatedAtEpochMs = 1_000L,
        )

        val classicState = ChatsHubUiState(
            machineId = "m1",
            appMode = AppExperienceMode.CLASSIC,
            activeProfileName = "default",
            profiles = listOf(profile),
            sessions = listOf(session),
            folders = listOf(folder),
            tags = listOf(tag),
            tagIdsBySessionKey = mapOf(chatsSessionCompositeKey("default", "s-ui-1") to setOf(tag.tagId)),
            availableProjects = listOf(CachedGatewayProject("proj-hylo", "Hylo")),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatsHubScreen(
                    uiState = classicState,
                    selectedSessionId = null,
                    isTwoPaneBench = false,
                    onSearchQueryChanged = {},
                    onClearSearchQuery = {},
                    onOpenSession = {},
                    onTogglePin = {},
                    onArchiveSession = {},
                    onRenameSession = { _, _, _ -> },
                    onDeleteSession = { _, _ -> },
                    onLoadOlderSessions = {},
                    onCreateNewChat = {},
                    onOpenAgentSwitcher = {},
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_MANAGE_ORGANIZATION_CHIP).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHATS_FILTER_FOLDER_PREFIX}f-work").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHATS_FILTER_TAG_PREFIX}t-urgent").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHATS_FILTER_PROJECT_PREFIX}proj-hylo").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Ship local folders").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Hylo").assertCountEquals(2)
    }

    @Test
    fun botModeUi_rendersOrganizationBadgesAndFilterSheetChips() {
        val folder = ChatFolderEntity(
            folderId = "f-work",
            machineId = "m1",
            name = "Work",
            sortOrder = 0,
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 1_000L,
        )
        val tag = ChatTagEntity(
            tagId = "t-urgent",
            machineId = "m1",
            name = "urgent",
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 1_000L,
        )
        val session = sampleSession(
            profileName = "default",
            sessionId = "s-bot-1",
            title = "Bot mode organized thread",
            folderId = folder.folderId,
            projectId = "proj-hylo",
            projectName = "Hylo",
        )
        val profile = AgentProfileEntity(
            machineId = "m1",
            profileName = "default",
            displayName = "Hermes",
            description = "Primary",
            modelName = "gemini-4-carbon",
            providerName = "google",
            seedColorArgb = AgentIdentityDefaults.defaultSeedArgbForProfile("default"),
            shapeId = AgentIdentityDefaults.defaultShapeIdForProfile("default"),
            isActiveOnHost = true,
            updatedAtEpochMs = 1_000L,
        )

        val botState = ChatsHubUiState(
            machineId = "m1",
            appMode = AppExperienceMode.BOT_FIRST,
            activeProfileName = "default",
            profiles = listOf(profile),
            sessions = listOf(session),
            botGroups = listOf(
                BotRosterGroup(
                    profile = profile,
                    recentSessions = listOf(session),
                    totalSessionCount = 1,
                    isCollapsed = false,
                    isRunning = false,
                    hasUnread = false,
                    pendingAttentionCount = 0,
                    latestActivityMs = 5_000L,
                ),
            ),
            folders = listOf(folder),
            tags = listOf(tag),
            tagIdsBySessionKey = mapOf(chatsSessionCompositeKey("default", "s-bot-1") to setOf(tag.tagId)),
            availableProjects = listOf(CachedGatewayProject("proj-hylo", "Hylo")),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatsHubScreen(
                    uiState = botState,
                    selectedSessionId = null,
                    isTwoPaneBench = false,
                    onSearchQueryChanged = {},
                    onClearSearchQuery = {},
                    onOpenSession = {},
                    onTogglePin = {},
                    onArchiveSession = {},
                    onRenameSession = { _, _, _ -> },
                    onDeleteSession = { _, _ -> },
                    onLoadOlderSessions = {},
                    onCreateNewChat = {},
                    onOpenAgentSwitcher = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Bot mode organized thread").assertIsDisplayed()
        composeTestRule.onNodeWithText("Work").assertIsDisplayed()
        composeTestRule.onNodeWithText("Hylo").assertIsDisplayed()

        // Open Bot Mode Filter Sheet and verify organization chips are present
        composeTestRule.onNodeWithTag(ChatTestTags.BOT_MODE_FILTER_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHATS_FILTER_FOLDER_PREFIX}f-work").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHATS_FILTER_TAG_PREFIX}t-urgent").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHATS_FILTER_PROJECT_PREFIX}proj-hylo").assertIsDisplayed()
    }
}
