package app.pixelmark.hylo.demo

import android.content.Context
import android.os.Looper
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import app.pixelmark.hylo.coil.HardenedCoilImageLoader
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.prefs.ChatDraftsRepository
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.LastActiveSessionRecord
import app.pixelmark.hylo.core.database.prefs.MessageFavoritesRepository
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.NousPortalClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.demo.DemoAwareWebSocketFactory
import app.pixelmark.hylo.core.network.demo.DemoBlockingDns
import app.pixelmark.hylo.core.network.demo.DemoGatewayBackend
import app.pixelmark.hylo.core.network.demo.DemoInboxBackend
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.network.demo.DemoModeState
import app.pixelmark.hylo.core.network.demo.DemoOfflineBlockedException
import app.pixelmark.hylo.core.network.di.NetworkModule
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.core.security.LoopbackPkceServer
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncEntryPoint
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncWorker
import app.pixelmark.hylo.ui.chat.ChatLinkPreviewRepository
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import app.pixelmark.hylo.ui.onboarding.OnboardingContent
import app.pixelmark.hylo.ui.onboarding.OnboardingTestTags
import app.pixelmark.hylo.ui.onboarding.OnboardingUiState
import app.pixelmark.hylo.ui.onboarding.OnboardingViewModel
import app.pixelmark.hylo.ui.shell.StudioDeckShell
import app.pixelmark.hylo.ui.shell.StudioDeckTestTags
import app.pixelmark.hylo.ui.shell.StudioDeckUiState
import app.pixelmark.hylo.ui.shell.StudioDeckViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class OfflineDemoModeIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: HyloDatabase
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private lateinit var chatDraftsRepository: ChatDraftsRepository
    private lateinit var messageFavoritesRepository: MessageFavoritesRepository
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var demoModeState: DemoModeState
    private lateinit var demoGatewayBackend: DemoGatewayBackend
    private lateinit var demoInboxBackend: DemoInboxBackend
    private lateinit var dnsCallCount: AtomicInteger
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var genUiBoardRepository: GenUiBoardRepository
    private lateinit var gatewaySessionEngine: GatewaySessionEngine
    private lateinit var controller: DemoModeController
    private lateinit var scope: CoroutineScope
    private lateinit var testRootName: String

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testRootName = "demo_test_${UUID.randomUUID().toString().replace("-", "")}"

        db = Room.inMemoryDatabaseBuilder(context, HyloDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        preferencesRepository = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(context.filesDir, "${testRootName}_prefs.preferences_pb") },
            ),
        )
        chatDraftsRepository = ChatDraftsRepository(
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(context.filesDir, "${testRootName}_drafts.preferences_pb") },
            ),
        )
        messageFavoritesRepository = MessageFavoritesRepository(
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(context.filesDir, "${testRootName}_favs.preferences_pb") },
            ),
        )
        credentialVault = InMemoryCredentialVault()
        demoModeState = DemoModeState(initialActive = false)
        demoGatewayBackend = DemoGatewayBackend(streamChunkDelayMs = 0L)
        demoInboxBackend = DemoInboxBackend()
        dnsCallCount = AtomicInteger(0)

        validator = EndpointSecurityValidator.withNetworkBlockGuard(
            isNetworkBlocked = { demoModeState.isActive },
            dnsResolver = { host ->
                dnsCallCount.incrementAndGet()
                throw UnknownHostException("Delegate DNS blocked in test ($host)")
            },
        )
        okHttpClient = NetworkModule.provideOkHttpClient(
            endpointSecurityValidator = validator,
            demoModeState = demoModeState,
            demoGatewayBackend = demoGatewayBackend,
            demoInboxBackend = demoInboxBackend,
        ).newBuilder()
            .dns(
                DemoBlockingDns(
                    demoModeState = demoModeState,
                    delegate = object : Dns {
                        override fun lookup(hostname: String): List<InetAddress> {
                            dnsCallCount.incrementAndGet()
                            throw UnknownHostException("Delegate DNS blocked in test ($hostname)")
                        }
                    },
                ),
            )
            .build()

        val nousClient = NousPortalClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
        )
        val refreshCoordinator = TokenRefreshCoordinator(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
            cloudPassMinter = { nousClient.mintCloudAgentPassForRefresh(it) },
        )
        restClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = refreshCoordinator,
        )
        genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = scope)
        gatewaySessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = db.machineDao(),
            agentProfileDao = db.agentProfileDao(),
            scope = scope,
            webSocketFactory = DemoAwareWebSocketFactory(
                realFactory = okHttpClient,
                demoState = demoModeState,
                demoGatewayBackend = demoGatewayBackend,
                scope = scope,
            ),
        )
        controller = DemoModeController(
            appContext = context,
            database = db,
            preferencesRepository = preferencesRepository,
            chatDraftsRepository = chatDraftsRepository,
            messageFavoritesRepository = messageFavoritesRepository,
            genUiBoardRepository = genUiBoardRepository,
            gatewaySessionEngine = gatewaySessionEngine,
            credentialVault = credentialVault,
            demoModeState = demoModeState,
            demoGatewayBackend = demoGatewayBackend,
            demoInboxBackend = demoInboxBackend,
            liveUpdateManager = null,
        )
    }

    @After
    fun tearDown() {
        HyloBackgroundSyncWorker.entryPointOverride = null
        HyloBackgroundSyncWorker.isAppInForegroundOverride = null
        gatewaySessionEngine.disconnect()
        scope.cancel()
        db.close()
    }

    @Test
    fun t1App_linkPreviewAndCoilBlockRemoteFetchesInDemoMode(): Unit = runBlocking {
        val mockServer = MockWebServer()
        mockServer.enqueue(MockResponse().setResponseCode(200).setBody("<html><title>Leak</title></html>"))
        mockServer.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            demoModeState.setActive(true)
            val linkRepo = ChatLinkPreviewRepository(
                okHttpClient = okHttpClient,
                allowLoopbackForTests = true,
                appContext = context,
                baseDns = okHttpClient.dns,
                demoModeState = demoModeState,
            )
            assertNull(linkRepo.fetchPreview("https://example.com/release-notes"))

            val callFactory = HardenedCoilImageLoader.createCallFactory(
                sharedOkHttpClient = okHttpClient,
                allowPrivateCleartextProvider = { false },
                pairedOriginProvider = { null },
            )
            try {
                callFactory.newCall(
                    Request.Builder().url("https://example.com/avatar.png").build(),
                ).execute()
                fail("Expected Coil callFactory to block remote URL in demo mode")
            } catch (expected: IOException) {
                assertTrue(
                    expected is DemoOfflineBlockedException ||
                        expected.message.orEmpty().contains("blocked", ignoreCase = true),
                )
            }

            assertEquals(0, mockServer.requestCount)
            assertEquals(0, dnsCallCount.get())
        } finally {
            mockServer.shutdown()
        }
    }

    @Test
    fun t5_enterDemoModeSeedsAllSurfacesAndZeroKeystoreSecrets(): Unit = runBlocking {
        controller.enterDemoMode()

        assertTrue(demoModeState.isActive)
        assertTrue(preferencesRepository.preferences.first().isDemoModeActive)
        assertFalse(preferencesRepository.preferences.first().postConnectionPermissionPromptPending)
        assertNull(credentialVault.getCredentials(DemoModeConstants.DEMO_MACHINE_ID))
        assertNull(credentialVault.getInboxCredentials(DemoModeConstants.DEMO_MACHINE_ID))

        val machines = db.machineDao().listMachines()
        assertEquals(1, machines.size)
        assertEquals(DemoModeConstants.DEMO_MACHINE_ID, machines.single().machineId)
        assertEquals(DemoModeConstants.DEMO_MACHINE_DISPLAY_NAME, machines.single().displayName)

        val profiles = db.agentProfileDao().getProfilesForMachine(DemoModeConstants.DEMO_MACHINE_ID)
        assertEquals(4, profiles.size)
        assertEquals(setOf("default", "research", "ops", "design"), profiles.map { it.profileName }.toSet())

        val activeSessions = db.sessionSummaryDao().observeActiveRosterAllProfiles(DemoModeConstants.DEMO_MACHINE_ID).first()
        val archivedSessions = db.sessionSummaryDao().observeArchivedRosterAllProfiles(DemoModeConstants.DEMO_MACHINE_ID).first()
        assertEquals(5, activeSessions.size + archivedSessions.size)

        val cachedBrief = db.sessionTranscriptCacheDao().get(
            DemoModeConstants.DEMO_MACHINE_ID,
            "default",
            DemoModeConstants.SESSION_BRIEF_ID,
        )
        assertNotNull(cachedBrief)

        val inboxServer = db.hermesInboxDao().getServer(DemoModeConstants.DEMO_MACHINE_ID)
        assertNotNull(inboxServer)
        val resultsItems = db.hermesInboxDao().observeItemsByLane(
            DemoModeConstants.DEMO_MACHINE_ID,
            InboxItemEntity.LANE_RESULTS,
            Double.MAX_VALUE / 2.0,
        ).first()
        val deliveryItems = db.hermesInboxDao().observeItemsByLane(
            DemoModeConstants.DEMO_MACHINE_ID,
            InboxItemEntity.LANE_DELIVERY,
            Double.MAX_VALUE / 2.0,
        ).first()
        val activityItems = db.hermesInboxDao().observeItemsByLane(
            DemoModeConstants.DEMO_MACHINE_ID,
            InboxItemEntity.LANE_ACTIVITY,
            Double.MAX_VALUE / 2.0,
        ).first()
        assertEquals(9, resultsItems.size + deliveryItems.size + activityItems.size)
        val allDemoItems = resultsItems + deliveryItems + activityItems
        assertEquals(
            "Grouped cron pair must share demo-cron-docs-drift",
            2,
            allDemoItems.count { it.lane == InboxItemEntity.LANE_RESULTS && it.groupKey == "demo-cron-docs-drift" },
        )
        assertTrue(
            "Expected a woken demo item",
            allDemoItems.any { it.wokeAtEpochSec != null && !it.read },
        )
        val archivedItems = db.hermesInboxDao().observeArchivedItems(DemoModeConstants.DEMO_MACHINE_ID).first()
        assertEquals(1, archivedItems.size)
        assertEquals(14, inboxServer?.autoArchiveDays)
        assertEquals(3, db.hermesInboxDao().observeJobRules(DemoModeConstants.DEMO_MACHINE_ID).first().size)
        assertEquals(2, db.hermesInboxDao().observeSchedules(DemoModeConstants.DEMO_MACHINE_ID).first().size)
        assertEquals(3, db.hermesInboxDao().observeNotificationEvents(DemoModeConstants.DEMO_MACHINE_ID).first().size)

        withTimeout(5_000L) {
            gatewaySessionEngine.connectionState.first { it is ConnectionStatus.Connected }
        }
    }

    @Test
    fun t6_exitDemoModePerformsZeroResidueWipe(): Unit = runBlocking {
        controller.enterDemoMode()
        withTimeout(5_000L) {
            gatewaySessionEngine.connectionState.first { it is ConnectionStatus.Connected }
        }

        // Create user-initiated demo state across drafts, favorites, prefs, and GenUI board cache
        chatDraftsRepository.saveDraft(
            machineId = DemoModeConstants.DEMO_MACHINE_ID,
            profileName = "default",
            sessionId = DemoModeConstants.SESSION_BRIEF_ID,
            text = "Unsent demo draft",
        )
        messageFavoritesRepository.toggleFavorite(
            StarredMessageRecord(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                profileName = "default",
                sessionId = DemoModeConstants.SESSION_BRIEF_ID,
                messageId = "msg-104",
                role = "assistant",
                excerpt = "Ship the 25% canary",
                fullMarkdown = "Ship the 25% canary",
                sessionTitle = "Release readiness & launch board",
            ),
        )
        preferencesRepository.setPinnedTodayBoard(DemoModeConstants.DEMO_GENUI_BOARD_ID, "default")
        preferencesRepository.setLastActiveSession(
            LastActiveSessionRecord(
                machineId = DemoModeConstants.DEMO_MACHINE_ID,
                profileName = "default",
                sessionId = DemoModeConstants.SESSION_BRIEF_ID,
                title = "Release readiness & launch board",
                model = "demo-reasoner-large",
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
        val demoMachine = db.machineDao().getMachineById(DemoModeConstants.DEMO_MACHINE_ID)!!
        genUiBoardRepository.loadOrRefreshBoard(
            target = app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget(
                machineId = demoMachine.machineId,
                baseUrl = demoMachine.baseUrl,
                allowPrivateCleartext = demoMachine.allowPrivateCleartext,
                profile = "default",
            ),
            blockId = DemoModeConstants.DEMO_GENUI_BOARD_ID,
        )

        // Exit demo mode
        controller.exitDemoMode()

        assertFalse(demoModeState.isActive)
        val prefs = preferencesRepository.preferences.first()
        assertFalse(prefs.isDemoModeActive)
        assertNull(prefs.pinnedTodayBoardId)
        assertNull(prefs.lastActiveSession)
        assertTrue(gatewaySessionEngine.connectionState.value is ConnectionStatus.Disconnected)

        // Verify zero rows in every Room table including FTS
        assertTrue(db.machineDao().listMachines().isEmpty())
        assertTrue(db.agentProfileDao().getProfilesForMachine(DemoModeConstants.DEMO_MACHINE_ID).isEmpty())
        assertTrue(db.sessionSummaryDao().observeActiveRosterAllProfiles(DemoModeConstants.DEMO_MACHINE_ID).first().isEmpty())
        assertTrue(db.sessionSummaryDao().observeArchivedRosterAllProfiles(DemoModeConstants.DEMO_MACHINE_ID).first().isEmpty())
        assertNull(
            db.sessionTranscriptCacheDao().get(
                DemoModeConstants.DEMO_MACHINE_ID,
                "default",
                DemoModeConstants.SESSION_BRIEF_ID,
            ),
        )
        assertTrue(db.chatOrganizationDao().listFoldersForMachine(DemoModeConstants.DEMO_MACHINE_ID).isEmpty())
        assertTrue(db.chatOrganizationDao().listTagsForMachine(DemoModeConstants.DEMO_MACHINE_ID).isEmpty())
        assertNull(db.hermesInboxDao().getServer(DemoModeConstants.DEMO_MACHINE_ID))
        assertTrue(
            db.hermesInboxDao().observeItemsByLane(
                DemoModeConstants.DEMO_MACHINE_ID,
                InboxItemEntity.LANE_RESULTS,
                Double.MAX_VALUE / 2.0,
            ).first().isEmpty(),
        )
        assertTrue(db.hermesInboxDao().searchItems(DemoModeConstants.DEMO_MACHINE_ID, "canary", limit = 20).isEmpty())

        // Verify DataStore residue wiped
        assertNull(chatDraftsRepository.getDraft(DemoModeConstants.DEMO_MACHINE_ID, "default", DemoModeConstants.SESSION_BRIEF_ID))
        assertTrue(messageFavoritesRepository.observeForMachine(DemoModeConstants.DEMO_MACHINE_ID).first().isEmpty())
    }

    private suspend fun awaitMainUntil(timeoutMs: Long = 3_000L, predicate: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            if (System.currentTimeMillis() >= deadline) {
                fail("Timed out after ${timeoutMs}ms waiting for condition")
            }
            kotlinx.coroutines.delay(10L)
        }
    }

    @Test
    fun t7_antiMixingGuardPreventsCoexistence(): Unit = runBlocking {
        controller.enterDemoMode()

        val shellVm = StudioDeckViewModel(
            machineDao = db.machineDao(),
            agentProfileDao = db.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = gatewaySessionEngine.connectionState,
            connectAction = { gatewaySessionEngine.connect(it, force = false) },
            reconnectAction = { gatewaySessionEngine.reconnect() },
            disconnectAction = { gatewaySessionEngine.disconnect() },
            demoModeController = controller,
        )
        val uiCollector = launch { shellVm.uiState.collect {} }
        try {
            awaitMainUntil { shellVm.uiState.value.isDemoModeActive }

            // Calling requestAddMachine while in demo opens the exit-demo confirmation dialog, not AddNewMachine
            shellVm.requestAddMachine()
            awaitMainUntil { shellVm.uiState.value.isExitDemoDialogOpen }
            assertNull(shellVm.uiState.value.onboardingOverlay)

            // Calling removeMachine(DEMO_MACHINE_ID) performs full exit wipe
            shellVm.removeMachine(DemoModeConstants.DEMO_MACHINE_ID)
            awaitMainUntil { !demoModeState.isActive && db.machineDao().listMachines().isEmpty() }
            assertFalse(demoModeState.isActive)
            assertTrue(db.machineDao().listMachines().isEmpty())
        } finally {
            uiCollector.cancel()
        }

        // Also test belt-and-suspenders guard in OnboardingViewModel when demo is active
        controller.enterDemoMode()
        assertNotNull(db.machineDao().getMachineById(DemoModeConstants.DEMO_MACHINE_ID))
        val onboardingVm = OnboardingViewModel(
            restClient = restClient,
            endpointSecurityValidator = validator,
            loopbackPkceServer = LoopbackPkceServer(),
            credentialVault = credentialVault,
            machineDao = db.machineDao(),
            gatewaySessionEngine = gatewaySessionEngine,
            nousPortalClient = NousPortalClient(okHttpClient, credentialVault, validator),
            preferencesRepository = preferencesRepository,
            demoModeController = controller,
            demoModeState = demoModeState,
        )
        onboardingVm.enterDemoMode()
        awaitMainUntil { demoModeState.isActive }
        assertTrue(demoModeState.isActive)
    }

    @Test
    fun t8_workManagerSkipsDemoMachineWithZeroNetwork(): Unit = runBlocking {
        controller.enterDemoMode()

        HyloBackgroundSyncWorker.isAppInForegroundOverride = { false }
        HyloBackgroundSyncWorker.entryPointOverride = object : HyloBackgroundSyncEntryPoint {
            override fun machineDao(): MachineDao = db.machineDao()
            override fun agentProfileDao(): AgentProfileDao = db.agentProfileDao()
            override fun preferencesRepository(): HyloPreferencesRepository = preferencesRepository
            override fun genUiBoardRepository(): GenUiBoardRepository = genUiBoardRepository
            override fun gatewaySessionEngine(): GatewaySessionEngine = gatewaySessionEngine
        }

        val worker = TestListenableWorkerBuilder.from(context, HyloBackgroundSyncWorker::class.java).build()
        val result = worker.doWork()
        assertTrue(result is ListenableWorker.Result.Success)
        assertEquals(0, dnsCallCount.get())
    }

    @Test
    fun t9_onboardingTryDemoVisibilityAndShellIndicatorExitFlow() {
        var tryDemoTaps = 0
        var showBack by androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            HyloExpressiveTheme {
                OnboardingContent(
                    uiState = OnboardingUiState(),
                    snackbarHostState = SnackbarHostState(),
                    onUrlChanged = {},
                    onDisplayNameChanged = {},
                    onToggleAdvancedOptions = {},
                    onAllowPrivateCleartextChanged = {},
                    onCheckHost = {},
                    onSelectProvider = {},
                    onCancelPkce = {},
                    onOpenSessionTokenSheet = {},
                    onDismissSessionTokenSheet = {},
                    onSessionTokenChanged = {},
                    onToggleSessionTokenVisibility = {},
                    onVerifySessionToken = {},
                    onNavigateBack = if (showBack) ({}) else null,
                    onTryDemo = { tryDemoTaps++ },
                )
            }
        }

        composeRule.onNodeWithTag(OnboardingTestTags.TRY_DEMO_BUTTON).assertIsDisplayed()
        composeRule.onNodeWithText("Try demo").assertIsDisplayed()
        composeRule.onNodeWithTag(OnboardingTestTags.TRY_DEMO_BUTTON).performClick()
        assertEquals(1, tryDemoTaps)

        // Overlay onboarding hides Try demo
        showBack = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OnboardingTestTags.TRY_DEMO_BUTTON).assertDoesNotExist()
    }

    @Test
    fun t9b_studioDeckShellDisplaysCalmDemoIndicatorAndExitDialog() {
        val demoMachine = app.pixelmark.hylo.core.network.demo.DemoGatewaySeedData.buildDemoMachine()
        var exitDialogOpen by androidx.compose.runtime.mutableStateOf(false)
        var confirmed = false
        composeRule.setContent {
            HyloExpressiveTheme {
                StudioDeckShell(
                    uiState = StudioDeckUiState(
                        isInitialLoadComplete = true,
                        machines = listOf(demoMachine),
                        primaryMachine = demoMachine,
                        connectionStatus = ConnectionStatus.Connected(
                            machineId = demoMachine.machineId,
                            runtime = null,
                            usedClientHello = true,
                        ),
                        currentDestination = TopLevelDestination.CHATS,
                        isExitDemoDialogOpen = exitDialogOpen,
                    ),
                    onSelectDestination = {},
                    onSelectAgentProfile = {},
                    onOpenAgentSwitcher = {},
                    onDismissAgentSwitcher = {},
                    onOpenAppearanceSheet = {},
                    onDismissAppearanceSheet = {},
                    onOpenMachineSheet = {},
                    onDismissMachineSheet = {},
                    onSelectPrimaryMachine = {},
                    onThemeModeChange = {},
                    onPaletteSourceChange = {},
                    onAmoledDarkChange = {},
                    onCalmerMotionChange = {},
                    onReconnect = {},
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                    onRequestExitDemo = { exitDialogOpen = true },
                    onConfirmExitDemo = { confirmed = true },
                    onDismissExitDemoDialog = { exitDialogOpen = false },
                )
            }
        }

        composeRule.onNodeWithTag(StudioDeckTestTags.DEMO_MODE_INDICATOR).assertIsDisplayed()
        composeRule.onNodeWithText("Demo mode · Offline").assertIsDisplayed()
        composeRule.onNodeWithTag(StudioDeckTestTags.CONNECTION_BANNER).assertDoesNotExist()
        composeRule.onNodeWithTag(StudioDeckTestTags.POST_CONNECTION_PERMISSION_PROMPT).assertDoesNotExist()

        composeRule.onNodeWithTag(StudioDeckTestTags.EXIT_DEMO_BUTTON).performClick()
        composeRule.onNodeWithTag(StudioDeckTestTags.EXIT_DEMO_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithText("Keep demo").assertIsDisplayed()
        composeRule.onNodeWithTag(StudioDeckTestTags.EXIT_DEMO_CONFIRM_BUTTON).performClick()
        assertTrue(confirmed)
    }
}
