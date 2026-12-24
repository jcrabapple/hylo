package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.LAST_ACTIVE_SESSION_MAX_AGE_MS
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.ChatDraftsRepository
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.LastActiveSessionRecord
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalAttachment
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.CanonicalSnapshotInfo
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.resolveColdStartResumeTarget
import app.pixelmark.hylo.ui.host.ChatSettingsAction
import app.pixelmark.hylo.ui.settings.ChatSettingsSubScreen
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.shell.StudioDeckViewModel
import java.io.File
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class Phase1B1DraftsAndResumeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var draftsRepository: ChatDraftsRepository
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private val createdViewModels = mutableListOf<ChatThreadViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(404)
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        val draftsFile = File(tempFolder.newFolder("b1_drafts"), "drafts.preferences_pb")
        val prefsFile = File(tempFolder.newFolder("b1_prefs"), "prefs.preferences_pb")
        draftsRepository = ChatDraftsRepository(
            PreferenceDataStoreFactory.create(scope = engineScope, produceFile = { draftsFile }),
        )
        preferencesRepository = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(scope = engineScope, produceFile = { prefsFile }),
        )

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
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
        )

        runBlocking {
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-b1",
                    displayName = "Host B1",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "token",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )
        }
    }

    @After
    fun tearDown() {
        createdViewModels.forEach { it.viewModelScope.cancel() }
        createdViewModels.clear()
        sessionEngine.disconnect()
        collectorScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun newThreadVm(
        nowMs: Long = 5_000L,
        draftDebounceMs: Long = 0L,
    ): ChatThreadViewModel {
        val vm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope),
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
            chatDraftsRepository = draftsRepository,
            preferencesRepository = preferencesRepository,
            draftDebounceMs = draftDebounceMs,
            clockMs = { nowMs },
            draftPersistScope = engineScope,
        )
        createdViewModels += vm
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
        if (!predicate()) throw AssertionError("Timed out waiting for: $description")
    }

    @Test
    fun draftPersistence_restoresAcrossFreshViewModelInstanceAndClearsOnSend() {
        val vm1 = newThreadVm(nowMs = 10_000L)
        vm1.openExistingSession("m-b1", "default", "sess-1", fallbackTitle = "Draft Chat")
        vm1.onDraftChanged("unsent draft text")
        vm1.flushCurrentDraft()

        awaitCondition("draft persisted in dedicated DataStore") {
            runBlocking { draftsRepository.getDraft("m-b1", "default", "sess-1")?.text == "unsent draft text" }
        }
        awaitCondition("lastActiveSession persisted") {
            runBlocking {
                preferencesRepository.preferences.first().lastActiveSession?.sessionId == "sess-1"
            }
        }

        // Simulate process recreation with a brand-new ViewModel instance.
        val vm2 = newThreadVm(nowMs = 11_000L)
        vm2.openExistingSession("m-b1", "default", "sess-1", fallbackTitle = "Draft Chat")
        awaitCondition("draft restored in fresh ViewModel") {
            vm2.uiState.value.draftText == "unsent draft text"
        }

        vm2.closeActiveSession()
        awaitCondition("explicit close clears lastActiveSession") {
            runBlocking { preferencesRepository.preferences.first().lastActiveSession == null }
        }
    }

    @Test
    fun pendingNewSessionDraft_migratesToRealSessionIdOnAttach() {
        val vm = newThreadVm(nowMs = 20_000L)
        vm.openPendingNewSession(machineId = "m-b1", profileName = "default")
        vm.onDraftChanged("typed while connecting")

        val snapshot = CanonicalSnapshot(
            sessionId = "real-sess-99",
            storedSessionId = "real-sess-99",
            info = CanonicalSnapshotInfo(title = "Fresh chat", model = "claude-sonnet-4-5"),
        )
        vm.attachPendingCreatedSession("m-b1", "default", snapshot)

        awaitCondition("uiState reflects attached session and preserved draft") {
            vm.uiState.value.activeSessionId == "real-sess-99" &&
                vm.uiState.value.draftText == "typed while connecting"
        }
        awaitCondition("migrated pending draft persisted under real sessionId") {
            runBlocking {
                draftsRepository.getDraft("m-b1", "default", "real-sess-99")?.text == "typed while connecting"
            }
        }
    }

    @Test
    fun processDeathAttachmentFilter_dropsRawContentUrisAndMissingFiles() {
        val existingCacheFile = File(tempFolder.newFolder("b1_cache"), "photo.jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3))
        }
        val missingFile = File(existingCacheFile.parentFile, "missing.jpg")
        val remote = CanonicalAttachment(path = "/remote/pic.png", mime = "image/png")

        val input = listOf(
            DraftImageAttachment(
                localId = "content_uri",
                displayName = "external.jpg",
                mime = "image/jpeg",
                previewUriString = "content://com.android.providers.media.documents/document/42",
                isUploading = false,
            ),
            DraftImageAttachment(
                localId = "uploading",
                displayName = "busy.jpg",
                mime = "image/jpeg",
                previewUriString = Uri.fromFile(existingCacheFile).toString(),
                isUploading = true,
            ),
            DraftImageAttachment(
                localId = "missing_file",
                displayName = "gone.jpg",
                mime = "image/jpeg",
                previewUriString = Uri.fromFile(missingFile).toString(),
                isUploading = false,
            ),
            DraftImageAttachment(
                localId = "valid_cache",
                displayName = "photo.jpg",
                mime = "image/jpeg",
                previewUriString = Uri.fromFile(existingCacheFile).toString(),
                isUploading = false,
            ),
            DraftImageAttachment(
                localId = "valid_remote",
                displayName = "pic.png",
                mime = "image/png",
                previewUriString = "content://expired/uri",
                remoteAttachment = remote,
                isUploading = false,
            ),
        )

        val persisted = ChatThreadViewModel.toPersistedAttachments(input)
        assertEquals(listOf("valid_cache", "valid_remote"), persisted.map { it.localId })
        assertNull(persisted.first { it.localId == "valid_remote" }.cachedLocalFilePath)
        assertEquals(
            existingCacheFile.absolutePath,
            persisted.first { it.localId == "valid_cache" }.cachedLocalFilePath,
        )

        val restored = ChatThreadViewModel.fromPersistedAttachments(persisted)
        assertEquals(listOf("valid_cache", "valid_remote"), restored.map { it.localId })
        assertNotNull(restored.first { it.localId == "valid_cache" }.previewUriString)
        assertNull(restored.first { it.localId == "valid_remote" }.previewUriString)
    }

    @Test
    fun resolveColdStartResumeTarget_respectsDeepLinksToggleMachineAndAge() {
        val now = 1_000_000_000L
        val record = LastActiveSessionRecord(
            machineId = "m-b1",
            profileName = "coder",
            sessionId = "s-7",
            title = "Resume me",
            model = "claude-sonnet-4-5",
            updatedAtEpochMs = now - 60_000L,
        )
        val prefsOn = UserPreferences(resumeLastChatEnabled = true, lastActiveSession = record)

        // Clean cold start resumes.
        assertEquals(
            record,
            resolveColdStartResumeTarget(
                allowColdStartResume = true,
                hasPendingSystemAction = false,
                primaryMachineId = "m-b1",
                preferences = prefsOn,
                nowEpochMs = now,
            ),
        )
        // Explicit deep link / pending action overrides resume.
        assertNull(
            resolveColdStartResumeTarget(
                allowColdStartResume = true,
                hasPendingSystemAction = true,
                primaryMachineId = "m-b1",
                preferences = prefsOn,
                nowEpochMs = now,
            ),
        )
        // Launched from history / config change / explicit intent blocks resume.
        assertNull(
            resolveColdStartResumeTarget(
                allowColdStartResume = false,
                hasPendingSystemAction = false,
                primaryMachineId = "m-b1",
                preferences = prefsOn,
                nowEpochMs = now,
            ),
        )
        // Toggle off blocks resume.
        assertNull(
            resolveColdStartResumeTarget(
                allowColdStartResume = true,
                hasPendingSystemAction = false,
                primaryMachineId = "m-b1",
                preferences = prefsOn.copy(resumeLastChatEnabled = false),
                nowEpochMs = now,
            ),
        )
        // Mismatched machine blocks resume.
        assertNull(
            resolveColdStartResumeTarget(
                allowColdStartResume = true,
                hasPendingSystemAction = false,
                primaryMachineId = "other-machine",
                preferences = prefsOn,
                nowEpochMs = now,
            ),
        )
        // Stale record beyond max age blocks resume.
        assertNull(
            resolveColdStartResumeTarget(
                allowColdStartResume = true,
                hasPendingSystemAction = false,
                primaryMachineId = "m-b1",
                preferences = prefsOn.copy(
                    lastActiveSession = record.copy(updatedAtEpochMs = now - LAST_ACTIVE_SESSION_MAX_AGE_MS - 1L),
                ),
                nowEpochMs = now,
            ),
        )
    }

    @Test
    fun removeMachine_purgesPersistedDraftsAndLastActiveSessionForRemovedMachine() = runBlocking {
        draftsRepository.saveDraft("m-b1", "default", "s1", "delete me", updatedAtEpochMs = 1L)
        draftsRepository.saveDraft("m-keep", "default", "s2", "keep me", updatedAtEpochMs = 2L)
        preferencesRepository.setLastActiveSession(
            LastActiveSessionRecord("m-b1", "default", "s1", updatedAtEpochMs = 1L),
        )

        val deckVm = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = MutableStateFlow(ConnectionStatus.Disconnected),
            connectAction = {},
            reconnectAction = {},
            chatDraftsRepository = draftsRepository,
        )
        deckVm.removeMachine("m-b1")

        awaitCondition("m-b1 drafts and lastActiveSession cleared") {
            runBlocking {
                draftsRepository.getDraft("m-b1", "default", "s1") == null &&
                    preferencesRepository.preferences.first().lastActiveSession == null
            }
        }
        assertEquals("keep me", draftsRepository.getDraft("m-keep", "default", "s2")?.text)
        deckVm.viewModelScope.cancel()
    }

    @Test
    fun chatSettingsSubScreen_rendersAndTogglesResumeLastChatSwitch() {
        val actions = mutableListOf<ChatSettingsAction>()
        composeTestRule.setContent {
            var enabled by remember { mutableStateOf(true) }
            HyloExpressiveTheme(animatePaletteTransition = false) {
                ChatSettingsSubScreen(
                    preferences = UserPreferences(resumeLastChatEnabled = enabled),
                    onAction = { action ->
                        actions += action
                        if (action is ChatSettingsAction.SetResumeLastChat) {
                            enabled = action.enabled
                        }
                    },
                    onBack = {},
                    calmerMotion = true,
                    categoryBackEdge = 0,
                    categoryBackProgress = 0f,
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.CHAT_RESUME_LAST_CHAT_SWITCH))

        composeTestRule
            .onNodeWithTag(HostControlTestTags.CHAT_RESUME_LAST_CHAT_SWITCH)
            .assertIsDisplayed()
            .assertIsOn()
            .performClick()

        composeTestRule.waitForIdle()
        assertTrue(actions.contains(ChatSettingsAction.SetResumeLastChat(false)))

        composeTestRule
            .onNodeWithTag(HostControlTestTags.CHAT_RESUME_LAST_CHAT_SWITCH)
            .assertIsOff()
    }

    @Test
    fun coldStartChatThreadScreen_doesNotWipePersistedDraftBeforeAsyncHydration() {
        runBlocking {
            draftsRepository.saveDraft(
                machineId = "m-b1",
                profileName = "default",
                sessionId = "sess-cold",
                text = "survives swipe away",
                updatedAtEpochMs = 10_000L,
            )
        }
        val vm = newThreadVm(nowMs = 11_000L, draftDebounceMs = 50L)

        composeTestRule.setContent {
            val state by vm.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(animatePaletteTransition = false) {
                ChatThreadScreen(
                    uiState = state,
                    genUiRepository = vm.genUiBoardRepository,
                    genUiLivingRegistry = vm.genUiLivingBoardRegistry,
                    isExpandedWidth = false,
                    showBackButton = true,
                    onFlushDraft = vm::flushCurrentDraft,
                    onNavigateBack = {},
                    onDraftChanged = vm::onDraftChanged,
                    onSendPrompt = { _, _ -> },
                    onRetryOutbox = {},
                    onStopTurn = {},
                    onSteerTurn = {},
                    onUndoLastTurn = {},
                    onLoadOlderTranscript = {},
                    onSteerQueuedAdmission = {},
                    onReplaceQueuedAdmission = { _, _ -> },
                    onResumeHeldQueue = {},
                    onAttachPhotos = {},
                    onRemoveAttachment = {},
                    onRenameSession = {},
                    onArchiveSession = {},
                    onDeleteSession = {},
                    onOpenAgentSwitcher = {},
                    onRespondApproval = { _, _ -> },
                    onRespondClarify = { _, _ -> },
                    onRespondSecret = { _, _ -> },
                    onRejectSecret = {},
                )
            }
        }

        vm.openExistingSession(
            machineId = "m-b1",
            profileName = "default",
            sessionId = "sess-cold",
            fallbackTitle = "Cold Chat",
            isAutoResume = true,
        )
        // Wait well beyond the 50ms debounce window so any spurious empty echo would have wiped DataStore.
        Thread.sleep(180L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()

        awaitCondition("draft hydrated into UI state after cold start") {
            vm.uiState.value.draftText == "survives swipe away"
        }
        assertEquals(
            "survives swipe away",
            runBlocking { draftsRepository.getDraft("m-b1", "default", "sess-cold")?.text },
        )
    }

    @Test
    fun swipeAwayTeardown_flushesPendingDebouncedDraftBeyondViewModelScope() {
        val vm = newThreadVm(nowMs = 20_000L, draftDebounceMs = 5_000L)
        vm.openExistingSession("m-b1", "default", "sess-swipe", fallbackTitle = "Swipe Chat")
        awaitCondition("session opened") { vm.uiState.value.activeSessionId == "sess-swipe" }
        vm.onDraftChanged("typed right before swipe")
        vm.flushCurrentDraft()
        vm.viewModelScope.cancel()

        awaitCondition("flushed draft survives viewModelScope cancellation") {
            runBlocking {
                draftsRepository.getDraft("m-b1", "default", "sess-swipe")?.text == "typed right before swipe"
            }
        }
    }
}
