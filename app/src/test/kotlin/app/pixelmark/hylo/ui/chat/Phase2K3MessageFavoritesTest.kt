package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.MessageFavoritesRepository
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.CanonicalSnapshotInfo
import app.pixelmark.hylo.core.protocol.TranscriptMessage
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.shell.StudioDeckViewModel
import java.io.File
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class Phase2K3MessageFavoritesTest {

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
    private lateinit var favoritesRepository: MessageFavoritesRepository
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private val createdThreadVms = mutableListOf<ChatThreadViewModel>()
    private val createdDeckVms = mutableListOf<StudioDeckViewModel>()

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

        val favFile = File(tempFolder.newFolder("k3_favs"), "favorites.preferences_pb")
        val prefsFile = File(tempFolder.newFolder("k3_prefs"), "prefs.preferences_pb")
        favoritesRepository = MessageFavoritesRepository(
            PreferenceDataStoreFactory.create(scope = engineScope, produceFile = { favFile }),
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
                    machineId = "m-k3",
                    displayName = "Host K3",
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
        createdThreadVms.forEach { it.viewModelScope.cancel() }
        createdThreadVms.clear()
        createdDeckVms.forEach { it.viewModelScope.cancel() }
        createdDeckVms.clear()
        sessionEngine.disconnect()
        collectorScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun newThreadVm(): ChatThreadViewModel {
        val vm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope),
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
            messageFavoritesRepository = favoritesRepository,
        )
        createdThreadVms += vm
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
    fun computeTimelineMessageIds_matchesAcrossLiveKeysAndReloadedTranscriptKeys() {
        val liveTimeline = listOf(
            TimelineItem.UserMessage(itemKey = "user_sub_1", text = "Explain Hylo"),
            TimelineItem.AssistantTurn(
                itemKey = "turn_live_abc",
                turnId = "live_abc",
                parts = listOf(
                    AssistantTurnPart.ProseSegment(
                        partId = "p1",
                        segmentIndex = 0,
                        rawText = "Hylo is a native Android client for Hermes.",
                        isSealed = true,
                    ),
                ),
            ),
            TimelineItem.AssistantTurn(
                itemKey = "turn_live_dup",
                turnId = "live_dup",
                parts = listOf(
                    AssistantTurnPart.ProseSegment(
                        partId = "p2",
                        segmentIndex = 0,
                        rawText = "Hylo is a native Android client for Hermes.",
                        isSealed = true,
                    ),
                ),
            ),
        )
        val reloadedTimeline = listOf(
            TimelineItem.UserMessage(itemKey = "snap_usr_10", text = "Explain Hylo", rowId = 10L),
            TimelineItem.AssistantTurn(
                itemKey = "snap_ast_11",
                turnId = "snap_ast_11",
                parts = listOf(
                    AssistantTurnPart.ProseSegment(
                        partId = "sp1",
                        segmentIndex = 0,
                        rawText = "Hylo is a native Android client for Hermes.",
                        isSealed = true,
                    ),
                ),
            ),
            TimelineItem.AssistantTurn(
                itemKey = "tx_ast_12",
                turnId = "tx_ast_12",
                parts = listOf(
                    AssistantTurnPart.ProseSegment(
                        partId = "sp2",
                        segmentIndex = 0,
                        rawText = "Hylo is a native Android client for Hermes.",
                        isSealed = true,
                    ),
                ),
            ),
        )

        val liveIds = computeTimelineMessageIds(liveTimeline)
        val reloadedIds = computeTimelineMessageIds(reloadedTimeline)
        assertEquals(liveIds["user_sub_1"], reloadedIds["snap_usr_10"])
        assertEquals(liveIds["turn_live_abc"], reloadedIds["snap_ast_11"])
        assertEquals(liveIds["turn_live_dup"], reloadedIds["tx_ast_12"])
        assertTrue(liveIds["turn_live_abc"] != liveIds["turn_live_dup"])
    }

    @Test
    fun chatThreadViewModel_starPersistsAcrossFreshVmAndUnstarsCleanly() {
        val vm1 = newThreadVm()
        val snapshot = CanonicalSnapshot(
            sessionId = "sess-k3-1",
            storedSessionId = "sess-k3-1",
            info = CanonicalSnapshotInfo(title = "Architecture notes"),
            messages = listOf(
                TranscriptMessage(role = "user", text = "How does Hylo persist drafts?", rowId = 1L),
                TranscriptMessage(role = "assistant", text = "In a dedicated DataStore.", rowId = 2L),
            ),
        )
        vm1.openCreatedSession("m-k3", "default", snapshot)
        awaitCondition("timeline populated") { vm1.uiState.value.timeline.size == 2 }

        val assistantItem = vm1.uiState.value.timeline.first { it is TimelineItem.AssistantTurn }
        val expectedMsgId = computeTimelineMessageIds(vm1.uiState.value.timeline)[assistantItem.itemKey]
        assertNotNull(expectedMsgId)

        vm1.toggleStarMessage(assistantItem.itemKey)
        awaitCondition("star reflected in vm1 uiState") {
            expectedMsgId in vm1.uiState.value.starredMessageIds
        }

        // Fresh ViewModel loading the same session should retain the starred status.
        val vm2 = newThreadVm()
        vm2.openCreatedSession("m-k3", "default", snapshot)
        awaitCondition("star restored in vm2") {
            expectedMsgId in vm2.uiState.value.starredMessageIds &&
                vm2.uiState.value.sessionStarredMessages.singleOrNull()?.sessionTitle == "Architecture notes"
        }

        vm2.toggleStarMessage(assistantItem.itemKey)
        awaitCondition("unstar reflected in vm2") {
            expectedMsgId !in vm2.uiState.value.starredMessageIds
        }
    }

    @Test
    fun studioDeckViewModel_removeMachinePurgesFavoritesForRemovedHost() {
        runBlocking {
            favoritesRepository.toggleFavorite(
                StarredMessageRecord(
                    machineId = "m-k3",
                    profileName = "default",
                    sessionId = "s-1",
                    sessionTitle = "Chat 1",
                    messageId = "fp:assistant:1111:0",
                    role = "assistant",
                    excerpt = "Save me",
                    fullMarkdown = "Save me",
                ),
            )
            favoritesRepository.toggleFavorite(
                StarredMessageRecord(
                    machineId = "m-other",
                    profileName = "default",
                    sessionId = "s-2",
                    sessionTitle = "Other chat",
                    messageId = "fp:assistant:2222:0",
                    role = "assistant",
                    excerpt = "Keep me",
                    fullMarkdown = "Keep me",
                ),
            )
        }
        val deckVm = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = sessionEngine.connectionState,
            connectAction = {},
            reconnectAction = {},
            savedStateHandle = SavedStateHandle(),
            messageFavoritesRepository = favoritesRepository,
        )
        createdDeckVms += deckVm
        collectorScope.launch { deckVm.uiState.collect { } }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        deckVm.removeMachine("m-k3")
        awaitCondition("removed machine favorites purged") {
            val all = runBlocking { favoritesRepository.favorites.first() }
            all.none { it.machineId == "m-k3" } && all.any { it.machineId == "m-other" }
        }
    }

    @Test
    fun starredMessagesSheet_emptyStateExpansionAndCallbacksWork() {
        composeTestRule.setContent {
            HyloExpressiveTheme {
                StarredMessagesSheet(
                    title = "Starred replies",
                    subtitle = "0 starred",
                    favorites = emptyList(),
                    showSessionTitle = true,
                    onUnstar = {},
                    onDismiss = {},
                )
            }
        }
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_STARRED_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithText("No starred replies yet").assertIsDisplayed()
    }

    @Test
    fun starredMessagesSheet_expandsSavedCopyAndInvokesOpenAndUnstar() {
        var opened: StarredMessageRecord? = null
        var unstarred: StarredMessageRecord? = null
        val rec = StarredMessageRecord(
            machineId = "m-k3",
            profileName = "default",
            sessionId = "sess-old",
            sessionTitle = "Release Retro",
            messageId = "fp:assistant:deadbeef:0",
            role = "assistant",
            excerpt = "Short excerpt summary",
            fullMarkdown = "Full saved **markdown** copy body",
            starredAtMs = 100L,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                StarredMessagesSheet(
                    title = "Starred in chat",
                    subtitle = "1 starred",
                    favorites = listOf(rec),
                    showSessionTitle = true,
                    isMessageLoadedInCurrentThread = { false },
                    onOpenSession = { opened = it },
                    onUnstar = { unstarred = it },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Release Retro").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_STARRED_VIEW_COPY_PREFIX}${rec.messageId}").performClick()
        composeTestRule.onNodeWithText("Hide saved copy").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_STARRED_OPEN_SESSION_PREFIX}${rec.messageId}").performClick()
        assertEquals(rec.messageId, opened?.messageId)
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_STARRED_UNSTAR_PREFIX}${rec.messageId}").performClick()
        assertEquals(rec.messageId, unstarred?.messageId)
        assertFalse(opened == null)
    }
}
