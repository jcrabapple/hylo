package app.pixelmark.hylo.core.genui.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.color.PaletteSource
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.state.GenUiBoardDataSource
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiBoardStateHolder
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.genui.state.LivingBoardOccurrence
import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.GenUiAckResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.protocol.GenUiMarkdownResponse
import app.pixelmark.hylo.core.protocol.GenUiVersionEntry
import app.pixelmark.hylo.core.protocol.GenUiVersionsResponse
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h1200dp")
class GenUiBoardComposeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val testTarget = GenUiGatewayTarget(
        machineId = "machine-1",
        baseUrl = "https://gateway.example.com",
        allowPrivateCleartext = false,
        profile = "coder",
    )

    @Test
    fun boardHost_rendersInteractiveChecklistActionsFollowUpsAndFormWithPromptDispatchAndStatePut() {
        val putStates = CopyOnWriteArrayList<JsonObject>()
        val sentPrompts = CopyOnWriteArrayList<String>()

        val boardJson = """
            {
              "version": 1,
              "follow_ups": [
                {"label": "Drill into APAC", "run": "Break down APAC revenue"},
                {"label": "Malicious reset", "run": "/reset"}
              ],
              "blocks": [
                {"type": "heading", "text": "Launch Readiness"},
                {"type": "checklist", "title": "Pre-flight", "items": ["Tag release", "Verify backups", "Announce"]},
                {"type": "actions", "items": [
                  {"label": "Compare peers", "run": "Compare against top 3 peers"},
                  {"label": "Bad shell", "run": "!whoami"}
                ]},
                {"type": "form", "id": "trip", "title": "Trip Plan", "fields": [
                  {"id": "city", "label": "City", "kind": "text", "required": true},
                  {"id": "pace", "label": "Pace", "kind": "radio", "options": ["Relaxed", "Packed"], "value": "Relaxed"}
                ]}
              ]
            }
        """.trimIndent()

        val repository = createTestRepository(
            boards = mutableMapOf("7f3a09bc" to decodeBoard(boardJson)),
            onStatePut = { _, state -> putStates += state },
        )
        val registry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme(
                paletteSource = PaletteSource.AgentSeed(HyloColorTokens.CopperSpark.toArgb()),
            ) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GenUiBoardHost(
                        blockId = "7f3a09bc",
                        sessionId = "sess-1",
                        occurrenceKey = "msg_1",
                        target = testTarget,
                        repository = repository,
                        livingRegistry = registry,
                        onSendPrompt = { sentPrompts += it },
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Launch Readiness").assertExists()
        composeTestRule.onNodeWithText("0 of 3 done").assertExists()

        // Unsafe follow_up and unsafe action button must NEVER appear
        composeTestRule.onAllNodesWithText("Malicious reset").fetchSemanticsNodes().let {
            assertTrue("Unsafe follow-up chip must be stripped", it.isEmpty())
        }
        composeTestRule.onAllNodesWithText("Bad shell").fetchSemanticsNodes().let {
            assertTrue("Unsafe action button must be stripped", it.isEmpty())
        }

        // 1. Tap checklist item 1 ("Verify backups") -> updates UI and sends PUT /blocks/7f3a09bc/state
        composeTestRule
            .onNodeWithTag("genui_checklist_item_1_1")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("1 of 3 done").assertExists()
        composeTestRule.onNodeWithTag("genui_checklist_item_1_1").assertIsOn()
        assertEquals(1, putStates.size)
        assertEquals(
            listOf(1),
            putStates.single()["1"]!!.jsonArray.map { it.jsonPrimitive.content.toInt() },
        )

        // 2. Tap action button & follow-up chip -> dispatches exact safe prompts
        composeTestRule
            .onNodeWithTag("genui_action_btn_2_0")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule
            .onNodeWithTag("genui_followup_chip_0")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(
            listOf("Compare against top 3 peers", "Break down APAC revenue"),
            sentPrompts.toList(),
        )

        // 3. Fill required form field & submit -> dispatches structured Form prompt
        composeTestRule
            .onNodeWithTag("genui_form_field_trip_city")
            .performScrollTo()
            .performTextInput("Kyoto")
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag("genui_form_submit_trip")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(3, sentPrompts.size)
        assertEquals(
            "Form: Trip Plan (trip)\nCity: Kyoto\nPace: Relaxed",
            sentPrompts.last(),
        )
    }

    @Test
    fun boardHost_recalculatesCalculatorFormulasRendersAllChartKindsAndHandlesNarrow320dpTableFilterSortPick() {
        val sentPrompts = CopyOnWriteArrayList<String>()
        val boardJson = """
            {
              "version": 1,
              "blocks": [
                {"type": "kpis", "items": [
                  {"label": "MRR", "value": 124000, "unit": "USD", "previous": 110000, "trend": [95000, 110000, 124000]},
                  {"label": "Churn", "value": 1.8, "unit": "%", "previous": 2.1, "invert_tone": true}
                ]},
                {"type": "calculator", "title": "Seat Pricing",
                 "inputs": [{"id": "seats", "label": "Seats", "min": 1, "max": 20, "step": 1, "value": 4}],
                 "outputs": [{"label": "Monthly Total", "formula": "seats * 25", "unit": "USD"}],
                 "chart": {"kind": "line", "unit": "USD", "x": {"name": "m", "from": 1, "to": 6, "step": 1},
                           "series": [{"name": "Cumulative", "formula": "seats * 25 * m"}]}},
                {"type": "table", "caption": "Vendors", "filterable": true, "interactive": true,
                 "columns": [
                   {"id": "vendor", "label": "Vendor"},
                   {"id": "spend", "label": "Spend", "kind": "currency", "unit": "$"}
                 ],
                 "rows": [
                   {"vendor": "Cloudflare", "spend": 450},
                   {"vendor": "Fastly", "spend": 1200},
                   {"vendor": "Bunny", "spend": 90}
                 ],
                 "aggregates": [{"column": "spend", "op": "sum", "label": "Total"}]},
                {"type": "chart", "kind": "donut", "title": "Mix", "x": ["Edge", "DB"], "series": [{"name": "Share", "data": [70, 30]}]},
                {"type": "chart", "kind": "hbar", "title": "Latency", "x": ["IAD", "FRA"], "series": [{"name": "p95", "data": [18, 34]}]}
              ]
            }
        """.trimIndent()

        val repository = createTestRepository(
            boards = mutableMapOf("c41c0123" to decodeBoard(boardJson)),
        )
        val registry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme(
                darkTheme = true,
                amoledBlack = true,
                paletteSource = PaletteSource.AgentSeed(HyloColorTokens.JadeCanopy.toArgb()),
            ) {
                // Constrain to narrow 320.dp phone width (`DIRECTION-wave2-chat.md` §4.C)
                Box(
                    modifier = Modifier
                        .width(320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    GenUiBoardHost(
                        blockId = "c41c0123",
                        sessionId = "sess-narrow",
                        occurrenceKey = "msg_1",
                        target = testTarget,
                        repository = repository,
                        livingRegistry = registry,
                        onSendPrompt = { sentPrompts += it },
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        // Initial calculator output: 4 * 25 = 100 USD
        composeTestRule.onNodeWithText("100 USD").assertExists()

        // Update calculator input directly via shared live stateHolder -> live recomputation to 10 * 25 = 250 USD
        val holder = repository.stateHolderFor(testTarget, "c41c0123")
        composeTestRule.runOnIdle {
            val calcBlock = (holder.loadState.value as app.pixelmark.hylo.core.genui.state.GenUiBoardLoadState.Ready)
                .board.blocks.filterIsInstance<app.pixelmark.hylo.core.genui.model.GenUiBlock.Calculator>().single()
            holder.updateCalculatorInput(calcBlock.stateKey, calcBlock.inputs, "seats", 10.0)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("250 USD").assertExists()

        // Tap chart canvas -> reveals interactive tooltip readout card
        composeTestRule.onNodeWithTag("genui_chart_canvas_3").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_chart_tooltip_3").assertExists()

        // Filter interactive table for "Cloudflare", select row, then clear filter and send selected row
        composeTestRule.onNodeWithTag("genui_table_search_2").performScrollTo().performTextInput("Cloud")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Cloudflare").assertExists()
        assertEquals(0, composeTestRule.onAllNodesWithText("Fastly").fetchSemanticsNodes().size)

        // Toggle row selection on the filtered row via stateHolder / UI checkbox
        composeTestRule.runOnIdle {
            val tableBlock = (holder.loadState.value as app.pixelmark.hylo.core.genui.state.GenUiBoardLoadState.Ready)
                .board.blocks.filterIsInstance<app.pixelmark.hylo.core.genui.model.GenUiBlock.StructuredTable>().single()
            val cloudflareKey = app.pixelmark.hylo.core.genui.state.GenUiBoardStateHolder.computeStructuredRowKey(
                tableBlock.rows.first(),
                tableBlock.columns,
            )
            holder.updateTableState(tableBlock.stateKey, tableBlock.initialPage) {
                it.copy(selectedRowKeys = setOf(cloudflareKey))
            }
        }
        composeTestRule.waitForIdle()

        // Clear search filter and sort by Spend column header
        composeTestRule.onNodeWithTag("genui_table_search_2").performTextReplacement("")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Spend").performClick()
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag("genui_table_send_selected_2")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(
            "Vendors:\nVendor | Spend\nCloudflare | $450",
            sentPrompts.single(),
        )
    }

    @Test
    fun livingBoardAndFullScreenExpand_preserveLiveStateAcrossExpandCollapseAndRenderDuplicateJumpPillOnUpdate() {
        val jumpedToKeys = CopyOnWriteArrayList<String>()
        val v1Json = """
            {
              "version": 1,
              "blocks": [
                {"type": "heading", "text": "Sprint Board v1"},
                {"type": "checklist", "title": "Tasks", "items": ["Design", "Build"]},
                {"type": "tabs", "tabs": [
                  {"label": "Overview", "children": [{"type": "text", "text": "Overview panel"}]},
                  {"label": "Notes", "children": [{"type": "text", "text": "Notes panel"}]}
                ]},
                {"type": "form", "id": "draftform", "fields": [
                  {"id": "memo", "label": "Memo", "kind": "text"}
                ]}
              ]
            }
        """.trimIndent()
        val v2Json = """
            {
              "version": 2,
              "blocks": [
                {"type": "heading", "text": "Sprint Board v2"},
                {"type": "checklist", "title": "Tasks", "items": ["Design", "Build"]},
                {"type": "tabs", "tabs": [
                  {"label": "Overview", "children": [{"type": "text", "text": "Overview panel"}]},
                  {"label": "Notes", "children": [{"type": "text", "text": "Notes panel updated"}]}
                ]},
                {"type": "form", "id": "draftform", "fields": [
                  {"id": "memo", "label": "Memo", "kind": "text"}
                ]}
              ]
            }
        """.trimIndent()

        val serverBoards = mutableMapOf("a1b2c3d4" to decodeBoard(v1Json))
        val repository = createTestRepository(boards = serverBoards)
        val registry = GenUiLivingBoardRegistry()
        var showSecondOccurrence by mutableStateOf(false)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GenUiBoardHost(
                        blockId = "a1b2c3d4",
                        sessionId = "sess-live",
                        occurrenceKey = "turn_1",
                        target = testTarget,
                        repository = repository,
                        livingRegistry = registry,
                        onSendPrompt = {},
                        onJumpToOwner = { jumpedToKeys += it },
                    )
                    if (showSecondOccurrence) {
                        GenUiBoardHost(
                            blockId = "a1b2c3d4",
                            sessionId = "sess-live",
                            occurrenceKey = "turn_2",
                            target = testTarget,
                            repository = repository,
                            livingRegistry = registry,
                            onSendPrompt = {},
                            onJumpToOwner = { jumpedToKeys += it },
                        )
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Sprint Board v1").assertExists()

        // Mutate state inline: tick checklist item 0, switch to Tab 1 ("Notes"), type form draft
        composeTestRule.onNodeWithTag("genui_checklist_item_1_0").performClick()
        composeTestRule.onNodeWithTag("genui_tab_2_1").performClick()
        composeTestRule.onNodeWithTag("genui_form_field_draftform_memo").performTextInput("Inline draft")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Notes panel").assertExists()

        // Open Full-Screen Expand dialog -> verify all live state is already present inside dialog!
        composeTestRule
            .onNodeWithTag("genui_expand_a1b2c3d4")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        val inDialog = hasAnyAncestor(hasTestTag("genui_fullscreen_dialog_a1b2c3d4"))
        composeTestRule.onNodeWithTag("genui_fullscreen_dialog_a1b2c3d4").assertExists()
        composeTestRule.onNodeWithText("Board #a1b2c3d4").assertExists()

        // Verify inline state (1 of 2 done, Tab 1 "Notes panel", form "Inline draft") is live inside the dialog!
        composeTestRule.onNode(hasText("1 of 2 done") and inDialog).assertExists()
        composeTestRule.onNode(hasText("Notes panel") and inDialog).assertExists()
        composeTestRule.onNode(hasText("Inline draft") and inDialog).assertExists()

        // Mutate state strictly INSIDE Full-Screen Expand dialog: tick second checklist item & edit form draft
        composeTestRule
            .onNode(hasTestTag("genui_checklist_item_1_1") and inDialog)
            .performScrollTo()
            .performClick()
        composeTestRule
            .onNode(hasTestTag("genui_form_field_draftform_memo") and inDialog)
            .performScrollTo()
            .performTextReplacement("Edited in fullscreen")
        composeTestRule.waitForIdle()

        // Collapse full-screen dialog -> verify changes made in dialog survived back inline!
        composeTestRule
            .onNodeWithTag("genui_collapse_a1b2c3d4")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        assertFalse(repository.stateHolderFor(testTarget, "a1b2c3d4").isExpandedFullScreen.value)
        composeTestRule.onNodeWithText("All done").assertExists()
        composeTestRule.onNodeWithText("Notes panel").assertExists()
        composeTestRule.onNodeWithText("Edited in fullscreen").assertExists()

        // Now server updates board to v2 and a second ::blocks{id="a1b2c3d4"} arrives in turn_2!
        serverBoards["a1b2c3d4"] = decodeBoard(v2Json)
        composeTestRule.runOnIdle {
            showSecondOccurrence = true
        }
        composeTestRule.waitForIdle()

        // Owner refreshed in place to v2 WHILE preserving active Tab 1 ("Notes panel updated"), checklist ticks, and draft!
        composeTestRule.onNodeWithText("Sprint Board v2").assertExists()
        composeTestRule.onNodeWithText("Notes panel updated").assertExists()
        composeTestRule.onNodeWithText("All done").assertExists()
        composeTestRule.onNodeWithText("Edited in fullscreen").assertExists()
        composeTestRule.onNodeWithText("Live").assertExists()

        // Second tag rendered compact "Updated above · v2" jump pill and routes taps to turn_1
        composeTestRule
            .onNodeWithTag("genui_jump_pill_a1b2c3d4")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Updated above · v2").assertExists()
        assertEquals(listOf("turn_1"), jumpedToKeys.toList())
    }

    @Test
    fun streamingPlaceholderAndMarkdownFallback_renderCleanlyWithoutRawJson() {
        val repository = createTestRepository(
            boards = mutableMapOf(
                "deadbeef" to decodeBoard("""{"version":1,"blocks":[{"type":"unknown_alien_block"}]}"""),
            ),
            markdowns = mapOf(
                "deadbeef" to "### Fallback Summary\n\n- Clean item 1\n- Clean item 2",
            ),
        )
        val registry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column {
                    GenUiStreamingPlaceholderCard()
                    GenUiBoardHost(
                        blockId = "deadbeef",
                        sessionId = "sess-fallback",
                        occurrenceKey = "msg_fallback",
                        target = testTarget,
                        repository = repository,
                        livingRegistry = registry,
                        onSendPrompt = {},
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_streaming_placeholder").assertExists()
        composeTestRule.onNodeWithText("Drawing board...").assertExists()
        composeTestRule.onNodeWithTag("genui_markdown_fallback_deadbeef").assertExists()
        composeTestRule.onNodeWithText("Fallback Summary").assertExists()
        assertEquals(0, composeTestRule.onAllNodesWithText("unknown_alien_block").fetchSemanticsNodes().size)
    }

    @Test
    fun boardHost_integratesOverRealHermesGatewayRestClientForVersionSwitchingAndPutState() {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val recordedPutBodies = CopyOnWriteArrayList<String>()
            val putLatch = CountDownLatch(1)
            val version1Latch = CountDownLatch(1)

            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val auth = request.getHeader("Authorization")
                    if (auth != "Bearer test-session-token") {
                        return MockResponse().setResponseCode(401).setBody("""{"detail":"Unauthorized"}""")
                    }
                    return when {
                        request.method == "GET" && request.path == "/api/plugins/hermes-genui/blocks/7f3a09bc?version=1&profile=coder" -> {
                            version1Latch.countDown()
                            MockResponse().setResponseCode(200).setBody(
                                """{"version":1,"blocks":[{"type":"heading","text":"Archived Version 1"}]}""",
                            )
                        }
                        request.method == "GET" && request.path == "/api/plugins/hermes-genui/blocks/7f3a09bc?profile=coder" ->
                            MockResponse().setResponseCode(200).setBody(
                                """{"version":2,"blocks":[{"type":"heading","text":"Current Version 2"},{"type":"checklist","items":["Ship APK"]}]}""",
                            )
                        request.method == "GET" && request.path == "/api/plugins/hermes-genui/blocks/7f3a09bc/versions?profile=coder" ->
                            MockResponse().setResponseCode(200).setBody(
                                """{"versions":[{"version":1,"current":false},{"version":2,"current":true}]}""",
                            )
                        request.method == "GET" && request.path == "/api/plugins/hermes-genui/blocks/7f3a09bc/state?profile=coder" ->
                            MockResponse().setResponseCode(200).setBody("""{"state":{}}""")
                        request.method == "PUT" && request.path == "/api/plugins/hermes-genui/blocks/7f3a09bc/state?profile=coder" -> {
                            recordedPutBodies += request.body.readUtf8()
                            putLatch.countDown()
                            MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                        }
                        else -> MockResponse().setResponseCode(404).setBody("""{"detail":"Not found"}""")
                    }
                }
            }

            val vault = InMemoryCredentialVault()
            kotlinx.coroutines.runBlocking {
                vault.saveSessionToken("m-http", "test-session-token")
            }
            val validator = EndpointSecurityValidator()
            val okHttp = OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
            val restClient = HermesGatewayRestClient(
                okHttpClient = okHttp,
                credentialVault = vault,
                endpointSecurityValidator = validator,
                tokenRefreshCoordinator = TokenRefreshCoordinator(okHttp, vault, validator),
            )
            val repository = GenUiBoardRepository(
                restClient = restClient,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                statePutDebounceMs = 20L,
            )
            val registry = GenUiLivingBoardRegistry()
            val httpTarget = GenUiGatewayTarget(
                machineId = "m-http",
                baseUrl = "http://127.0.0.1:${server.port}",
                allowPrivateCleartext = true,
                profile = "coder",
            )

            composeTestRule.setContent {
                HyloExpressiveTheme {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        GenUiBoardHost(
                            blockId = "7f3a09bc",
                            sessionId = "sess-http",
                            occurrenceKey = "turn_1",
                            target = httpTarget,
                            repository = repository,
                            livingRegistry = registry,
                            onSendPrompt = {},
                        )
                    }
                }
            }

            composeTestRule.waitUntil(timeoutMillis = 5_000L) {
                composeTestRule.onAllNodesWithText("Current Version 2").fetchSemanticsNodes().isNotEmpty()
            }

            // Toggle checklist item -> verifies real authenticated PUT /blocks/7f3a09bc/state
            composeTestRule.onNodeWithTag("genui_checklist_item_1_0").performScrollTo().performClick()
            assertTrue("Expected PUT /state over HTTP", putLatch.await(5, TimeUnit.SECONDS))
            assertTrue(recordedPutBodies.single().contains("[0]"))

            // Open version dropdown badge -> switch to v1 (`?version=1`)
            composeTestRule.onNodeWithTag("genui_version_badge_7f3a09bc").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("v1").performClick()

            assertTrue("Expected GET ?version=1 over HTTP", version1Latch.await(5, TimeUnit.SECONDS))
            composeTestRule.waitUntil(timeoutMillis = 5_000L) {
                composeTestRule.onAllNodesWithText("Archived Version 1").fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun boardHost_recomposesOwnershipWhenOlderHistoryOccurrenceIsPrepended() {
        val boards = mutableMapOf(
            "7f3a09bc" to decodeBoard(
                """{"version":2,"blocks":[{"type":"heading","text":"Ordered Living Board"}]}""",
            ),
        )
        val repository = createTestRepository(boards)
        val registry = GenUiLivingBoardRegistry()
        var occurrenceKeys by mutableStateOf(listOf("turn_2"))
        val jumpedToOwners = CopyOnWriteArrayList<String>()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    for (occurrenceKey in occurrenceKeys) {
                        key(occurrenceKey) {
                            Box(modifier = Modifier.testTag("slot_$occurrenceKey")) {
                                GenUiBoardHost(
                                    blockId = "7f3a09bc",
                                    sessionId = "sess-order",
                                    occurrenceKey = occurrenceKey,
                                    target = testTarget,
                                    repository = repository,
                                    livingRegistry = registry,
                                    onSendPrompt = {},
                                    onJumpToOwner = { ownerKey -> jumpedToOwners += ownerKey },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Initially only the newer page (turn_2) is composed -> it renders the live board.
        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            composeTestRule.onAllNodesWithText("Ordered Living Board").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNode(
            hasTestTag("genui_board_container_7f3a09bc") and hasAnyAncestor(hasTestTag("slot_turn_2")),
        ).assertExists()

        // Prepend older turn_1 and sync transcript order -> turn_1 takes ownership and turn_2
        // recomposes into the "Updated above" duplicate jump pill pointing at turn_1.
        composeTestRule.runOnUiThread {
            occurrenceKeys = listOf("turn_1", "turn_2")
            registry.syncOrderedOccurrences(
                sessionId = "sess-order",
                orderedOccurrences = listOf(
                    LivingBoardOccurrence(occurrenceKey = "turn_1", blockId = "7f3a09bc"),
                    LivingBoardOccurrence(occurrenceKey = "turn_2", blockId = "7f3a09bc"),
                ),
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNode(
            hasTestTag("genui_board_container_7f3a09bc") and hasAnyAncestor(hasTestTag("slot_turn_1")),
        ).assertExists()
        composeTestRule.onNode(
            hasTestTag("genui_jump_pill_7f3a09bc") and hasAnyAncestor(hasTestTag("slot_turn_2")),
        ).performScrollTo().performClick()
        assertEquals(listOf("turn_1"), jumpedToOwners)
    }

    private fun decodeBoard(raw: String): GenUiBoardResponse =
        HyloJson.decodeFromString(GenUiBoardResponse.serializer(), raw)

    private fun createTestRepository(
        boards: MutableMap<String, GenUiBoardResponse>,
        markdowns: Map<String, String> = emptyMap(),
        onStatePut: (String, JsonObject) -> Unit = { _, _ -> },
    ): GenUiBoardRepository {
        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(
                target: GenUiGatewayTarget,
                blockId: String,
                version: Int?,
            ): GenUiBoardResponse = boards[blockId] ?: throw IOException("HTTP 404")

            override suspend fun getBoardState(
                target: GenUiGatewayTarget,
                blockId: String,
            ): GenUiBoardStatePayload = GenUiBoardStatePayload()

            override suspend fun putBoardState(
                target: GenUiGatewayTarget,
                blockId: String,
                state: JsonObject,
            ): GenUiAckResponse {
                onStatePut(blockId, state)
                return GenUiAckResponse(ok = true)
            }

            override suspend fun getBoardVersions(
                target: GenUiGatewayTarget,
                blockId: String,
            ): GenUiVersionsResponse {
                val ver = boards[blockId]?.version ?: 1
                return GenUiVersionsResponse(
                    versions = (1..ver).map { v -> GenUiVersionEntry(version = v, current = v == ver) },
                )
            }

            override suspend fun getBoardMarkdown(
                target: GenUiGatewayTarget,
                blockId: String,
                version: Int?,
            ): GenUiMarkdownResponse {
                val md = markdowns[blockId] ?: throw IOException("No markdown")
                return GenUiMarkdownResponse(markdown = md)
            }
        }
        return GenUiBoardRepository(
            dataSource = dataSource,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            statePutDebounceMs = 0L,
        )
    }

    @Test
    fun emptyStepsAndLayersBlocks_renderSafelyWithoutCoerceInCrash() {
        val stateHolder = GenUiBoardStateHolder(blockId = "e1e2e3e4", onScheduleStatePut = {})
        val emptySteps = GenUiBlock.Steps(
            title = "Empty walkthrough",
            items = emptyList(),
            stateKey = "steps_0",
            path = "0",
        )
        val emptyLayers = GenUiBlock.Layers(
            title = "Empty layers",
            layers = emptyList(),
            stateKey = "layers_0",
            path = "1",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = false) {
                Column {
                    GenUiStepsBlockView(steps = emptySteps, stateHolder = stateHolder)
                    GenUiLayersBlockView(layers = emptyLayers, stateHolder = stateHolder)
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun boardHost_unavailableRetryButtonDisablesAndShowsRetryingUntilRecovered() {
        val retryGate = CompletableDeferred<GenUiBoardResponse>()
        var attempts = 0
        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?): GenUiBoardResponse {
                return if (++attempts == 1) {
                    throw GatewayNetworkException(GatewayNetworkError.Timeout("Timed out"))
                } else {
                    retryGate.await()
                }
            }

            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String) = GenUiBoardStatePayload()
            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) = GenUiAckResponse(true)
            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) = GenUiVersionsResponse()
            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) = GenUiMarkdownResponse("")
        }
        val repository = GenUiBoardRepository(
            dataSource = dataSource,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            statePutDebounceMs = 0L,
        )
        val registry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                GenUiBoardHost(
                    blockId = "f1f2f3f4",
                    sessionId = "sess-retry",
                    occurrenceKey = "turn_1",
                    target = testTarget,
                    repository = repository,
                    livingRegistry = registry,
                    onSendPrompt = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Request timed out. Check your connection and retry.").assertExists()
        composeTestRule.onNodeWithTag("genui_retry_f1f2f3f4").assertIsEnabled()
        composeTestRule.onNodeWithText("Retry").assertExists()

        // Tap Retry -> button disables and switches label to "Retrying..."
        composeTestRule.onNodeWithTag("genui_retry_f1f2f3f4").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_retry_f1f2f3f4").assertIsNotEnabled()
        composeTestRule.onNodeWithText("Retrying...").assertExists()

        // Complete retry -> board recovers to Ready
        retryGate.complete(decodeBoard("""{"version":1,"blocks":[{"type":"heading","text":"Recovered Board"}]}"""))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Recovered Board").assertExists()
    }

    @Test
    fun boardHost_versionSwitchShowsRefreshingIndicatorAndDisablesVersionBadge() {
        val version1Gate = CompletableDeferred<GenUiBoardResponse>()
        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?): GenUiBoardResponse {
                if (version == 1) return version1Gate.await()
                return decodeBoard("""{"version":2,"blocks":[{"type":"heading","text":"Version Two"}]}""")
            }

            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String) = GenUiBoardStatePayload()
            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) = GenUiAckResponse(true)
            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) = GenUiVersionsResponse(
                versions = listOf(
                    GenUiVersionEntry(version = 1, current = false),
                    GenUiVersionEntry(version = 2, current = true),
                ),
            )
            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) = GenUiMarkdownResponse("")
        }
        val repository = GenUiBoardRepository(
            dataSource = dataSource,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            statePutDebounceMs = 0L,
        )
        val registry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                GenUiBoardHost(
                    blockId = "a2b3c4d5",
                    sessionId = "sess-ver",
                    occurrenceKey = "turn_1",
                    target = testTarget,
                    repository = repository,
                    livingRegistry = registry,
                    onSendPrompt = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Version Two").assertExists()
        composeTestRule.onNodeWithTag("genui_version_badge_a2b3c4d5").assertIsEnabled().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("v1").performClick()
        composeTestRule.waitForIdle()

        // While v1 fetch is in flight, badge is disabled and compact spinner is shown
        composeTestRule.onNodeWithTag("genui_version_badge_a2b3c4d5").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("genui_refreshing_a2b3c4d5").assertExists()

        // Complete v1 fetch -> spinner clears, badge re-enables, and v1 content renders
        version1Gate.complete(decodeBoard("""{"version":1,"blocks":[{"type":"heading","text":"Version One"}]}"""))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Version One").assertExists()
        composeTestRule.onNodeWithTag("genui_version_badge_a2b3c4d5").assertIsEnabled()
        composeTestRule.onNodeWithTag("genui_refreshing_a2b3c4d5").assertDoesNotExist()
    }

    @Test
    fun boardHost_copyMarkdownShowsCopiedAndFailedFeedbackAndSupportsCompactOverflow() {
        var markdownResult: String? = "# Exported Board"
        val copiedPayloads = CopyOnWriteArrayList<String>()
        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?) =
                decodeBoard("""{"version":2,"blocks":[{"type":"heading","text":"Launch Readiness"}]}""")
            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String) = GenUiBoardStatePayload()
            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) = GenUiAckResponse(true)
            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) = GenUiVersionsResponse(
                versions = listOf(
                    GenUiVersionEntry(version = 1, current = false),
                    GenUiVersionEntry(version = 2, current = true),
                ),
            )
            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?): GenUiMarkdownResponse {
                val md = markdownResult ?: throw IOException("export failed")
                return GenUiMarkdownResponse(markdown = md)
            }
        }
        val repository = GenUiBoardRepository(
            dataSource = dataSource,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            statePutDebounceMs = 0L,
        )
        val registry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column {
                    // Wide board with inline Copy icon
                    GenUiBoardHost(
                        blockId = "11223344",
                        sessionId = "sess-copy-wide",
                        occurrenceKey = "turn_wide",
                        target = testTarget,
                        repository = repository,
                        livingRegistry = registry,
                        onSendPrompt = {},
                        onCopyMarkdown = { copiedPayloads += it },
                    )
                    // Compact < 420dp board with overflow menu where Copy is folded inside overflow
                    Box(modifier = Modifier.width(320.dp)) {
                        GenUiBoardHost(
                            blockId = "55667788",
                            sessionId = "sess-copy-compact",
                            occurrenceKey = "turn_compact",
                            target = testTarget,
                            repository = repository,
                            livingRegistry = registry,
                            onSendPrompt = {},
                            onCopyMarkdown = { copiedPayloads += it },
                            onPinToToday = {},
                        )
                    }
                }
            }
        }

        composeTestRule.waitForIdle()

        // 1. Inline Copy success -> displays "Copied", then resets after 2s
        composeTestRule.onNodeWithTag("genui_copy_markdown_11223344").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_copy_status_11223344").assertExists()
        composeTestRule.onNodeWithText("Copied").assertExists()
        assertEquals(listOf("# Exported Board"), copiedPayloads.toList())

        composeTestRule.mainClock.advanceTimeBy(2_100L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_copy_status_11223344").assertDoesNotExist()
        composeTestRule.onNodeWithTag("genui_copy_markdown_11223344").assertExists()

        // 2. Inline Copy failure -> displays "Copy failed", then resets after 2s
        markdownResult = null
        composeTestRule.onNodeWithTag("genui_copy_markdown_11223344").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_copy_status_11223344").assertExists()
        composeTestRule.onNodeWithText("Copy failed").assertExists()

        composeTestRule.mainClock.advanceTimeBy(2_100L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_copy_status_11223344").assertDoesNotExist()

        // 3. Compact width overflow Copy -> still shows inline "Copied" confirmation in footer
        markdownResult = "# Compact Export"
        composeTestRule.onNodeWithTag("genui_more_55667788").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_copy_markdown_55667788").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_copy_status_55667788").assertExists()
        composeTestRule.onNodeWithText("Copied").assertExists()
        assertEquals(listOf("# Exported Board", "# Compact Export"), copiedPayloads.toList())
    }
}
