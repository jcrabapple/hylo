package app.pixelmark.hylo.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.prefs.EffectiveChatDisplaySettings
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class AssistantTurnStreamingCopyableTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var scope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder().build()
        val refresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refresh)
    }

    @After
    fun tearDown() {
        scope.cancel()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun assistantTurnBlock_exposesCopyTextActionRowAndLinkPreviewsWhenStreamingFinishes() {
        val turnKey = "a_stream_1"
        val url = "https://example.com/docs"
        val parts = listOf(
            AssistantTurnPart.ProseSegment(
                partId = "p_0",
                segmentIndex = 0,
                rawText = "  First paragraph with link $url  ",
                isSealed = false,
            ),
            AssistantTurnPart.ToolGroup(
                partId = "tg_0",
                tools = listOf(ToolCallItem(id = "tool_1", name = "search")),
            ),
            AssistantTurnPart.ProseSegment(
                partId = "p_1",
                segmentIndex = 1,
                rawText = "  Second paragraph summary.  ",
                isSealed = false,
            ),
        )
        val expectedCopyText = "First paragraph with link $url\n\nSecond paragraph summary."

        var turnState by mutableStateOf(
            TimelineItem.AssistantTurn(
                itemKey = turnKey,
                turnId = "turn_stream_1",
                isTurnStreaming = true,
                parts = parts,
            ),
        )
        val copiedRef = AtomicReference<String?>(null)
        val readAloudRef = AtomicReference<String?>(null)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                AssistantTurnBlock(
                    turn = turnState,
                    sessionId = "sess-1",
                    genUiTarget = null,
                    genUiRepository = GenUiBoardRepository(restClient = restClient, scope = scope),
                    genUiLivingRegistry = GenUiLivingBoardRegistry(),
                    isLatestAssistantTurn = true,
                    displaySettings = EffectiveChatDisplaySettings(showLinkPreviews = true),
                    onCopyTurn = { copiedRef.set(it) },
                    onToggleReadAloud = { readAloudRef.set(it) },
                    onSendGenUiPrompt = {},
                    onPrefillComposer = {},
                    onJumpToOwner = {},
                )
            }
        }

        // While streaming: action row and link preview strip are hidden.
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}$turnKey").assertDoesNotExist()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_READ_ALOUD_PREFIX}$turnKey").assertDoesNotExist()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_LINK_PREVIEW_PREFIX}0").assertDoesNotExist()

        // Flip isTurnStreaming from true -> false.
        composeTestRule.runOnIdle {
            turnState = turnState.copy(
                isTurnStreaming = false,
                parts = parts.map { part ->
                    if (part is AssistantTurnPart.ProseSegment) part.copy(isSealed = true) else part
                },
            )
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            runCatching {
                composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_LINK_PREVIEW_PREFIX}0").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // Link preview strip and action buttons appear immediately and deliver exact copyableText.
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_LINK_PREVIEW_PREFIX}0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}$turnKey").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_READ_ALOUD_PREFIX}$turnKey").assertIsDisplayed().performClick()

        assertEquals(expectedCopyText, copiedRef.get())
        assertEquals(expectedCopyText, readAloudRef.get())
    }

    @Test
    fun olderAssistantTurn_clickRevealsActionRowAfterStreamingFinishes() {
        val turnKey = "a_older_1"
        var turnState by mutableStateOf(
            TimelineItem.AssistantTurn(
                itemKey = turnKey,
                turnId = "turn_older_1",
                isTurnStreaming = true,
                parts = listOf(
                    AssistantTurnPart.ProseSegment(
                        partId = "p_old",
                        segmentIndex = 0,
                        rawText = "Older turn content",
                        isSealed = false,
                    ),
                ),
            ),
        )
        val copiedRef = AtomicReference<String?>(null)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                AssistantTurnBlock(
                    turn = turnState,
                    sessionId = "sess-1",
                    genUiTarget = null,
                    genUiRepository = GenUiBoardRepository(restClient = restClient, scope = scope),
                    genUiLivingRegistry = GenUiLivingBoardRegistry(),
                    isLatestAssistantTurn = false,
                    onCopyTurn = { copiedRef.set(it) },
                    onSendGenUiPrompt = {},
                    onPrefillComposer = {},
                    onJumpToOwner = {},
                )
            }
        }

        // Complete streaming on an older turn; action row stays collapsed until clicked.
        composeTestRule.runOnIdle {
            turnState = turnState.copy(isTurnStreaming = false)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}$turnKey").assertDoesNotExist()

        // Tapping the older turn reveals the action row and copies the exact text.
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_ASSISTANT_TURN_PREFIX}$turnKey").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}$turnKey").assertIsDisplayed().performClick()
        assertEquals("Older turn content", copiedRef.get())
    }
}
