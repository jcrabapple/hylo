package app.pixelmark.hylo.ui.chat

import android.content.Context
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.CanonicalSessionListRow
import app.pixelmark.hylo.core.protocol.KanbanBoardMeta
import app.pixelmark.hylo.core.protocol.KanbanColumnSnapshot
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.chat.voice.VoiceMicTriggerButton
import app.pixelmark.hylo.ui.routines.KanbanBoardPane
import app.pixelmark.hylo.ui.routines.RoutinesTestTags
import app.pixelmark.hylo.ui.routines.RoutinesUiState
import app.pixelmark.hylo.ui.routines.RoutinesViewModel
import java.net.InetAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WaveBPolishAndA11yTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun chatsHubMergeRowWithExisting_syncsServerArchivedState() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val database = HyloDatabase.buildInMemory(context)
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val okHttpClient = OkHttpClient()
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        val sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
        val vm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            restClient = restClient,
        )

        try {
            val existingUnarchived = SessionSummaryEntity(
                machineId = "m-1",
                profileName = "default",
                sessionId = "s-1",
                title = "Local Copy",
                preview = "",
                lastReply = "",
                model = "gemini/gemini-4-hydrogen",
                isArchived = false,
                lastActiveAtEpochMs = 1_000L,
                updatedAtEpochMs = 1_000L,
            )
            val archivedFromServer = vm.mergeRowWithExisting(
                machineId = "m-1",
                profileName = "default",
                storedRow = CanonicalSessionListRow(
                    sessionId = "s-1",
                    title = "Server Archived",
                    archived = true,
                ),
                liveRow = null,
                existing = existingUnarchived,
                nowEpochMs = 2_000L,
            )
            assertTrue(archivedFromServer.isArchived)

            val restoredOnLive = vm.mergeRowWithExisting(
                machineId = "m-1",
                profileName = "default",
                storedRow = CanonicalSessionListRow(
                    sessionId = "s-1",
                    title = "Stored Archived",
                    archived = true,
                ),
                liveRow = CanonicalSessionListRow(
                    sessionId = "s-1",
                    title = "Server Restored",
                    archived = false,
                ),
                existing = archivedFromServer,
                nowEpochMs = 3_000L,
            )
            assertFalse(restoredOnLive.isArchived)
        } finally {
            vm.viewModelScope.cancel()
            engineScope.cancel()
            database.close()
            okHttpClient.dispatcher.executorService.shutdown()
            okHttpClient.connectionPool.evictAll()
        }
    }

    @Test
    fun voiceMicTriggerButton_exposesButtonRoleContentDescriptionAndClickAction() {
        var tapped = false
        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                VoiceMicTriggerButton(
                    onTapStart = { tapped = true },
                    onHoldStart = {},
                    onSlideLock = {},
                    onSlideCancel = {},
                    onHoldRelease = {},
                )
            }
        }

        val micNode = composeTestRule.onNodeWithContentDescription("Voice dictation")
        micNode.assertIsDisplayed()
        val semantics = micNode.fetchSemanticsNode().config
        assertEquals(Role.Button, semantics.getOrNull(SemanticsProperties.Role))
        assertNotNull(semantics.getOrNull(SemanticsActions.OnClick))

        micNode.performClick()
        assertTrue(tapped)
    }

    @Test
    fun chatThreadScreen_displaysStatusCaptionPillWhenNonBlank() {
        val boardScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val okHttpClient = OkHttpClient()
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        val boardRepo = GenUiBoardRepository(restClient = restClient, scope = boardScope)
        val livingRegistry = GenUiLivingBoardRegistry()

        try {
            composeTestRule.setContent {
                HyloExpressiveTheme(darkTheme = true, animatePaletteTransition = false) {
                    ChatThreadScreen(
                        uiState = ChatThreadUiState(
                            machineId = "m1",
                            profileName = "default",
                            activeSessionId = "sess-status-1",
                            agentDisplayName = "Default",
                            agentShapeId = AgentShapeId.COOKIE_9,
                            statusCaption = "Searching workspace files…",
                        ),
                        genUiRepository = boardRepo,
                        genUiLivingRegistry = livingRegistry,
                        isExpandedWidth = false,
                        showBackButton = true,
                        onNavigateBack = {},
                        onDraftChanged = {},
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

            val pill = composeTestRule.onNodeWithTag("chat_status_caption_pill")
            pill.assertIsDisplayed()
            assertEquals(
                LiveRegionMode.Polite,
                pill.fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion),
            )
            composeTestRule.onNodeWithText("Searching workspace files…").assertIsDisplayed()
        } finally {
            boardScope.cancel()
            okHttpClient.dispatcher.executorService.shutdown()
            okHttpClient.connectionPool.evictAll()
        }
    }

    @Test
    fun kanbanBoardPane_hidesBoardSelectorChipRowWhenSingleBoardAndShowsWhenMultiple() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val database = HyloDatabase.buildInMemory(context)
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val okHttpClient = OkHttpClient()
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        val sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
        val vm = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        try {
            val stateFlow = androidx.compose.runtime.mutableStateOf(
                RoutinesUiState(
                    activeBoardSlug = "main",
                    kanbanBoards = listOf(KanbanBoardMeta(slug = "main", name = "Main")),
                    kanbanColumns = listOf(KanbanColumnSnapshot(name = "todo")),
                ),
            )

            composeTestRule.setContent {
                HyloExpressiveTheme(animatePaletteTransition = false) {
                    KanbanBoardPane(
                        uiState = stateFlow.value,
                        viewModel = vm,
                        onOpenSession = { _, _, _, _, _ -> },
                    )
                }
            }

            composeTestRule
                .onNodeWithTag("${RoutinesTestTags.KANBAN_BOARD_CHIP_PREFIX}main")
                .assertDoesNotExist()

            composeTestRule.runOnIdle {
                stateFlow.value = stateFlow.value.copy(
                    kanbanBoards = listOf(
                        KanbanBoardMeta(slug = "main", name = "Main"),
                        KanbanBoardMeta(slug = "ops", name = "Ops"),
                    ),
                )
            }
            composeTestRule.waitForIdle()

            composeTestRule
                .onNodeWithTag("${RoutinesTestTags.KANBAN_BOARD_CHIP_PREFIX}main")
                .assertIsDisplayed()
            composeTestRule
                .onNodeWithTag("${RoutinesTestTags.KANBAN_BOARD_CHIP_PREFIX}ops")
                .assertIsDisplayed()
        } finally {
            vm.viewModelScope.cancel()
            engineScope.cancel()
            database.close()
            okHttpClient.dispatcher.executorService.shutdown()
            okHttpClient.connectionPool.evictAll()
        }
    }
}
