package app.pixelmark.hylo.core.genui.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.model.ChartKind
import app.pixelmark.hylo.core.genui.model.ChartSeriesSpec
import app.pixelmark.hylo.core.genui.model.GenUiAlign
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.SourceItemSpec
import app.pixelmark.hylo.core.genui.model.StructuredTableCell
import app.pixelmark.hylo.core.genui.model.StructuredTableRow
import app.pixelmark.hylo.core.genui.model.TableColumnKind
import app.pixelmark.hylo.core.genui.model.TableColumnSpec
import app.pixelmark.hylo.core.genui.model.TableSourceChip
import app.pixelmark.hylo.core.genui.parser.GenUiBlockParser
import app.pixelmark.hylo.core.genui.state.GenUiBoardStateHolder
import app.pixelmark.hylo.core.genui.theme.rememberGenUiColorPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h1200dp")
class GenUiR3ComposeHardeningTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun gen04_and_a5_markdownMathBlock_handlesUnboundedWidthAndMergesSemantics() {
        val formula = """\frac{a + b}{c + d}"""
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Box(modifier = Modifier.wrapContentWidth(unbounded = true)) {
                    GenUiMarkdownFallbackView(markdown = "$$\n$formula\n$$")
                }
            }
        }
        composeTestRule.waitForIdle()
        val mathNode = composeTestRule
            .onNodeWithContentDescription("Math formula: $formula")
            .assertIsDisplayed()
            .fetchSemanticsNode()
        assertTrue(
            "Expected mergeDescendants semantics on RenderGenUiMathBlock",
            mathNode.config.getOrNull(SemanticsProperties.Text) != null ||
                mathNode.children.isEmpty(),
        )
    }

    @Test
    fun med09_extremeDoubleSpanChartsAndSparklineRenderAndTapWithoutCrash() {
        val extremeChart = GenUiBlock.Chart(
            kind = ChartKind.AREA,
            title = "Extreme Span",
            xLabels = listOf("Lo", "Zero", "Hi"),
            series = listOf(ChartSeriesSpec(name = "S", data = listOf(-1e308, 0.0, 1e308))),
            path = "extreme0",
        )
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column {
                    GenUiChartBlockView(chart = extremeChart, isExpanded = false)
                    GenUiSparklineCanvas(
                        points = listOf(-1e308, 0.0, 1e308),
                        color = androidx.compose.ui.graphics.Color.Blue,
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_chart_canvas_extreme0").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("genui_chart_tooltip_extreme0").assertIsDisplayed()
    }

    @Test
    fun med10_simulateDots_nestedFlowSteps_clickableTilesUrl_andTableSourcesChipsWork() {
        val openedUrls = mutableListOf<String>()
        val boardJson = """
            {
              "version": 1,
              "blocks": [
                {
                  "type": "tiles",
                  "items": [
                    {"title": "Open Docs", "url": "https://docs.example.com"}
                  ]
                },
                {
                  "type": "simulate",
                  "title": "Queue Dots",
                  "t": {"name": "step", "to": 4, "step": 1},
                  "view": {"kind": "dots", "per": 10, "piles": [{"name": "Active", "formula": "step * 10 + 10"}]}
                },
                {
                  "type": "flow",
                  "id": "pipeline",
                  "nodes": [
                    {"id": "n1", "label": "Ingest", "note": "First stage note"},
                    {"id": "n2", "label": "Index", "note": "Second stage note"}
                  ]
                },
                {
                  "type": "section",
                  "title": "Walkthrough Container",
                  "open": true,
                  "children": [
                    {
                      "type": "steps",
                      "for": "pipeline",
                      "items": [
                        {"title": "Step One", "node": "n1"},
                        {"title": "Step Two", "node": "n2"}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsed = GenUiBlockParser.parseJson(boardJson)
        val stateHolder = GenUiBoardStateHolder(blockId = "12345678", onScheduleStatePut = {})
        val tableWithSources = GenUiBlock.StructuredTable(
            caption = "Citations",
            columns = listOf(
                TableColumnSpec(id = "item", label = "Item"),
                TableColumnSpec(id = "srcs", label = "Sources", kind = TableColumnKind.SOURCES),
            ),
            rows = listOf(
                StructuredTableRow(
                    cells = mapOf("item" to StructuredTableCell(text = "Alpha")),
                    sources = listOf(TableSourceChip(label = "Ref 1", url = "https://ref1.example.com")),
                ),
            ),
            stateKey = "tbl_src",
            path = "4",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val palette = rememberGenUiColorPalette()
                Column {
                    for (block in parsed.blocks) {
                        GenUiSingleBlockRenderer(
                            block = block,
                            allBlocksOnBoard = parsed.blocks,
                            stateHolder = stateHolder,
                            availableWidth = 380.dp,
                            isExpanded = false,
                            palette = palette,
                            onSendPrompt = {},
                            onPrefillComposer = null,
                            onOpenUrl = { openedUrls += it },
                        )
                    }
                    GenUiStructuredTableView(
                        table = tableWithSources,
                        stateHolder = stateHolder,
                        onSendPrompt = {},
                        onOpenUrl = { openedUrls += it },
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        // 1. Tile with "url" opens URL
        composeTestRule.onNodeWithText("Open Docs").performClick()
        // 2. Simulate renders DOTS view
        composeTestRule.onNodeWithTag("genui_sim_dots_1").assertIsDisplayed()
        // 3. Flow <-> Steps works across Section container
        composeTestRule.onNodeWithText("First stage note").assertIsDisplayed()
        composeTestRule.onNodeWithText("Next").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Second stage note").assertIsDisplayed()
        // 4. Table SOURCES chip opens URL
        composeTestRule.onNodeWithText("Ref 1").performClick()

        assertEquals(
            listOf("https://docs.example.com/", "https://ref1.example.com"),
            openedUrls,
        )
    }

    @Test
    fun a4_genUiClickableLinksEnforce48dpMinWidthAndMinHeight() {
        val stateHolder = GenUiBoardStateHolder(blockId = "87654321", onScheduleStatePut = {})
        val linkBlock = GenUiBlock.Link(label = "Go", url = "https://go.example.com", path = "0")
        val sourceBlock = GenUiBlock.Source(
            items = listOf(SourceItemSpec(label = "A", url = "https://a.example.com")),
            path = "1",
        )
        val tableBlock = GenUiBlock.StructuredTable(
            columns = listOf(
                TableColumnSpec(id = "l", label = "Link", kind = TableColumnKind.LINK, align = GenUiAlign.LEFT),
            ),
            rows = listOf(
                StructuredTableRow(
                    cells = mapOf("l" to StructuredTableCell(text = "X", url = "https://x.example.com")),
                ),
            ),
            stateKey = "tbl_link",
            path = "2",
        )
        val all = listOf(linkBlock, sourceBlock, tableBlock)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                val palette = rememberGenUiColorPalette()
                Column {
                    for (b in all) {
                        GenUiSingleBlockRenderer(
                            block = b,
                            allBlocksOnBoard = all,
                            stateHolder = stateHolder,
                            availableWidth = 380.dp,
                            isExpanded = false,
                            palette = palette,
                            onSendPrompt = {},
                            onPrefillComposer = null,
                            onOpenUrl = {},
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Go").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithText("A").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithText("X").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun gen03_extremeSliderFormAndCalculatorRenderSafelyWithoutNaNCrash() {
        val parsed = GenUiBlockParser.parseJson(
            """
            {
              "version": 1,
              "blocks": [
                {
                  "type": "form",
                  "id": "extform",
                  "fields": [
                    {"id": "s1", "label": "BigFormSlider", "kind": "slider", "min": -1e308, "max": 1e308, "step": 1e308, "value": 1e308}
                  ]
                },
                {
                  "type": "calculator",
                  "inputs": [
                    {"id": "x", "label": "BigCalcSlider", "min": -1e308, "max": 1e308, "step": 1e308, "value": 0.0}
                  ],
                  "outputs": [{"label": "Out", "formula": "x * 2"}]
                }
              ]
            }
            """.trimIndent(),
        )
        val holder = GenUiBoardStateHolder(blockId = "abcdef01", onScheduleStatePut = {})
        composeTestRule.setContent {
            HyloExpressiveTheme {
                val palette = rememberGenUiColorPalette()
                Column {
                    for (b in parsed.blocks) {
                        GenUiSingleBlockRenderer(
                            block = b,
                            allBlocksOnBoard = parsed.blocks,
                            stateHolder = holder,
                            availableWidth = 380.dp,
                            isExpanded = false,
                            palette = palette,
                            onSendPrompt = {},
                            onPrefillComposer = null,
                            onOpenUrl = {},
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("BigFormSlider").assertIsDisplayed()
        composeTestRule.onNodeWithText("BigCalcSlider").assertIsDisplayed()
    }
}
