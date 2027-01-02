package app.pixelmark.hylo.core.genui

import com.materialkolor.ktx.toHct
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.color.HyloPaletteEngine
import app.pixelmark.hylo.core.genui.math.GenUiFormulaEvaluator
import app.pixelmark.hylo.core.genui.model.CalcChartSeriesFormulaSpec
import app.pixelmark.hylo.core.genui.model.CalcChartSpec
import app.pixelmark.hylo.core.genui.model.ChartKind
import app.pixelmark.hylo.core.genui.model.ChartSeriesSpec
import app.pixelmark.hylo.core.genui.model.FormFieldKind
import app.pixelmark.hylo.core.genui.model.FormFieldSpec
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.ScatterPointSpec
import app.pixelmark.hylo.core.genui.model.SimPileSpec
import app.pixelmark.hylo.core.genui.model.SimTimeSpec
import app.pixelmark.hylo.core.genui.model.WaterfallPointSpec
import app.pixelmark.hylo.core.genui.ui.evaluateLiveCalculatorChart
import app.pixelmark.hylo.core.genui.ui.evaluateSimulateChart
import app.pixelmark.hylo.core.genui.ui.evaluateSimulatePileValues
import app.pixelmark.hylo.core.genui.ui.preparseCalcChartFormulas
import app.pixelmark.hylo.core.genui.ui.preparseSimulatePileFormulas
import app.pixelmark.hylo.core.genui.parser.GenUiBlockParser
import app.pixelmark.hylo.core.genui.parser.GenUiDirectiveParser
import app.pixelmark.hylo.core.genui.parser.MessageSegment
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.core.genui.state.GenUiBoardDataSource
import app.pixelmark.hylo.core.genui.state.GenUiBoardLoadState
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiBoardStateHolder
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.genui.state.LivingBoardRole
import app.pixelmark.hylo.core.genui.theme.GenUiColorPalette
import app.pixelmark.hylo.core.protocol.GenUiAckResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.protocol.GenUiMarkdownResponse
import app.pixelmark.hylo.core.protocol.GenUiVersionEntry
import app.pixelmark.hylo.core.protocol.GenUiVersionsResponse
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.PluginCardDirectivePayload
import app.pixelmark.hylo.core.protocol.PluginCardPayload
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class GenUiCoreEngineTest {

    @Test
    fun directiveParser_splitsInterleavedProseStreamingTrailerPluginCardAndStripsBrokenTags() {
        val prose = """
            Here is your Q4 breakdown:

            ::blocks{id="7f3a09bc"}

            And the regional comparison:
            ::blocks{id="A1B2C3D4"}
            ::blocks{id="not-valid-hex"}
            Closing summary paragraph.
        """.trimIndent()

        val segments = GenUiDirectiveParser.parse(prose, isStreaming = false)
        assertEquals(
            listOf(
                MessageSegment.Markdown("Here is your Q4 breakdown:"),
                MessageSegment.GenUiBoard("7f3a09bc"),
                MessageSegment.Markdown("And the regional comparison:"),
                MessageSegment.GenUiBoard("a1b2c3d4"),
                MessageSegment.Markdown("Closing summary paragraph."),
            ),
            segments,
        )

        // Streaming partial trailer becomes GenUiStreamingPlaceholder without leaking raw fragment
        val streaming = "Calculating metrics...\n::blocks{id=\"7f3a"
        val streamingSegments = GenUiDirectiveParser.parse(streaming, isStreaming = true)
        assertEquals(
            listOf(
                MessageSegment.Markdown("Calculating metrics..."),
                MessageSegment.GenUiStreamingPlaceholder("::blocks{id=\"7f3a"),
            ),
            streamingSegments,
        )

        // Inside fenced code blocks, literal ::blocks tags remain part of the code snippet
        val fenced = """
            Example directive:
            ```markdown
            ::blocks{id="12345678"}
            ```
        """.trimIndent()
        val fencedSegments = GenUiDirectiveParser.parse(fenced, isStreaming = false)
        assertEquals(1, fencedSegments.size)
        assertTrue(fencedSegments.single() is MessageSegment.Markdown)
        assertTrue((fencedSegments.single() as MessageSegment.Markdown).text.contains("::blocks{id=\"12345678\"}"))

        // plugin.card directive extraction
        val cardSegment = GenUiDirectiveParser.parsePluginCard(
            PluginCardPayload(
                pluginId = "hermes-genui",
                cardId = "card-1",
                directive = PluginCardDirectivePayload(
                    name = "blocks",
                    attrs = mapOf("id" to "deadbeef"),
                ),
            ),
        )
        assertEquals(MessageSegment.GenUiBoard("deadbeef"), cardSegment)
    }

    @Test
    fun safetyFilter_enforcesHttpHttpsOnlyUrlsAndShowBlocksPromptRules() {
        assertEquals("https://example.com/photo.jpg", GenUiSafetyFilter.sanitizeHttpUrl("https://example.com/photo.jpg"))
        assertEquals("http://192.168.1.10:8080/chart.png", GenUiSafetyFilter.sanitizeHttpUrl("http://192.168.1.10:8080/chart.png"))
        assertNull(GenUiSafetyFilter.sanitizeHttpUrl("http://192.168.1.10:8080/chart.png", httpsOnly = true))

        for (unsafeUrl in listOf(
            "javascript:alert(1)",
            "JAVASCRIPT:fetch('https://evil.invalid')",
            "file:///etc/passwd",
            "data:text/html;base64,PHNjcmlwdD4=",
            "content://com.android.contacts/contacts",
            "intent://scan/#Intent;scheme=zxing;end",
            "//evil.example.com/x.png",
            "\u200Bjavascript:alert(1)",
            "",
        )) {
            assertNull("Expected URL '$unsafeUrl' to be rejected", GenUiSafetyFilter.sanitizeHttpUrl(unsafeUrl))
        }

        // Unsafe prompts (commands, shell escapes, @-references, and zero-width disguised prefixes)
        for (unsafePrompt in listOf(
            "/reset",
            "  /clear  ",
            "!rm -rf /",
            "@file:/etc/hosts",
            "Summarise @url:https://internal.local",
            "Inspect @diff now",
            "Commit @staged changes",
            "@mention_at_start",
            "\u200B/reset",
            "\u200D!whoami",
            "\uFEFF@file:secret.txt",
        )) {
            assertFalse("Expected prompt '$unsafePrompt' to be refused", GenUiSafetyFilter.isSafePromptToRun(unsafePrompt))
            assertNull(GenUiSafetyFilter.sanitizePromptToRun(unsafePrompt))
        }

        // Safe natural-language prompts
        for (safePrompt in listOf(
            "Plan day 2 in Kyoto",
            "Email name@example.com with the summary",
            "Meet @ 5pm tomorrow",
            "Compare Q3 vs Q4 margin",
        )) {
            assertTrue("Expected prompt '$safePrompt' to be allowed", GenUiSafetyFilter.isSafePromptToRun(safePrompt))
            assertEquals(safePrompt, GenUiSafetyFilter.sanitizePromptToRun(safePrompt))
        }
    }

    @Test
    fun formulaEvaluator_evaluatesMathFunctionsVariablesPrecedenceAndBoundsSafely() {
        val vars = mapOf("p" to 4_000_000.0, "r" to 8.5, "n" to 20.0, "x" to 9.0)

        assertEquals(6.5, GenUiFormulaEvaluator.evaluate("2 + 3 * (4 - 1) / 2")!!, 1e-9)
        assertEquals(-4.0, GenUiFormulaEvaluator.evaluate("-2 ^ 2")!!, 1e-9)
        assertEquals(512.0, GenUiFormulaEvaluator.evaluate("2 ^ 3 ^ 2")!!, 1e-9)
        assertEquals(0.5, GenUiFormulaEvaluator.evaluate("2 ^ -1")!!, 1e-9)

        // All required math functions
        assertEquals(3.0, GenUiFormulaEvaluator.evaluate("min(7, 3, 9)", vars)!!, 1e-9)
        assertEquals(9.0, GenUiFormulaEvaluator.evaluate("max(7, 3, x)", vars)!!, 1e-9)
        assertEquals(12.5, GenUiFormulaEvaluator.evaluate("abs(-12.5)")!!, 1e-9)
        assertEquals(2.35, GenUiFormulaEvaluator.evaluate("round(2.346, 2)")!!, 1e-9)
        assertEquals(3.0, GenUiFormulaEvaluator.evaluate("floor(3.9)")!!, 1e-9)
        assertEquals(4.0, GenUiFormulaEvaluator.evaluate("ceil(3.1)")!!, 1e-9)
        assertEquals(3.0, GenUiFormulaEvaluator.evaluate("sqrt(x)", vars)!!, 1e-9)
        assertEquals(81.0, GenUiFormulaEvaluator.evaluate("pow(x, 2)", vars)!!, 1e-9)
        assertEquals(3.0, GenUiFormulaEvaluator.evaluate("log(8, 2)")!!, 1e-9)
        assertEquals(1.0, GenUiFormulaEvaluator.evaluate("log(exp(1))")!!, 1e-9)

        // Conditional lazy branch & financial helper parity with hermes-genui formula.ts
        assertEquals(0.0, GenUiFormulaEvaluator.evaluate("if(0 == 0, 0, 1 / 0)")!!, 1e-9)
        assertEquals(34712.93, GenUiFormulaEvaluator.evaluate("round(emi(p, r, n), 2)", vars)!!, 0.05)

        // Safe failure to null on errors, hostile depth, division by zero, or unauthorized calls
        assertNull(GenUiFormulaEvaluator.evaluate("10 / 0"))
        assertNull(GenUiFormulaEvaluator.evaluate("sqrt(-4)"))
        assertNull(GenUiFormulaEvaluator.evaluate("log(0)"))
        assertNull(GenUiFormulaEvaluator.evaluate("unknownVar + 1", vars))
        assertNull(GenUiFormulaEvaluator.evaluate("System.exit(1)"))
        assertNull(GenUiFormulaEvaluator.evaluate("fetch(p)", vars))

        val deeplyNested = "(".repeat(35) + "1" + ")".repeat(35)
        assertNull(GenUiFormulaEvaluator.evaluate(deeplyNested))

        // Intermediate NaN/Infinity must never crash round() or distort if() semantics
        assertNull(GenUiFormulaEvaluator.evaluate("round(1, (-1) ^ 0.5)"))
        assertNull(GenUiFormulaEvaluator.evaluate("round(pow(-1, 0.5), 2)"))
        assertNull(GenUiFormulaEvaluator.evaluate("if((-1) ^ 0.5, 1, 2)"))
        assertNull(GenUiFormulaEvaluator.evaluate("0 * exp(1000)"))
    }

    @Test
    fun formulaEvaluator_parseOrNullAndAstEvaluateMatchStringOverloadAcrossEdgeCases() {
        val vars = mapOf("p" to 2_500_000.0, "r" to 7.5, "n" to 15.0, "x" to 10.0)

        // Exact 300-character formula (MAX_FORMULA_LENGTH) with >100 tokens and trailing whitespace
        val core300 = "max(x, x + 1, x + 2, x + 3, x + 4, x + 5, x + 6, x + 7, x + 8, x + 9) + " +
            "min(x, x + 1, x + 2, x + 3, x + 4, x + 5, x + 6, x + 7, x + 8, x + 9) + " +
            "max(x, x + 1, x + 2, x + 3, x + 4, x + 5, x + 6, x + 7, x + 8, x + 9)"
        val maxLenFormula = core300 + " ".repeat(GenUiFormulaEvaluator.MAX_FORMULA_LENGTH - core300.length)
        assertEquals(GenUiFormulaEvaluator.MAX_FORMULA_LENGTH, maxLenFormula.length)

        val validExpressions = listOf(
            "2 + 3 * (4 - 1) / 2",
            "  2 + 3 * x \t\n  ",
            "round(emi(p, r, n), 2)   ",
            "if(x >= 10, balance(p, r, n, 5), 0)\t ",
            maxLenFormula,
        )
        for (expr in validExpressions) {
            val ast = GenUiFormulaEvaluator.parseOrNull(expr)
            assertNotNull("Expected valid AST for '$expr'", ast)
            val fromString = GenUiFormulaEvaluator.evaluate(expr, vars)
            val fromAst = GenUiFormulaEvaluator.evaluate(ast!!, vars)
            assertNotNull("Expected non-null evaluation for '$expr'", fromString)
            assertEquals("AST evaluation must match String overload for '$expr'", fromString, fromAst)
        }
        assertEquals(48.0, GenUiFormulaEvaluator.evaluate(maxLenFormula, vars)!!, 1e-9)

        // Blank, null, invalid syntax, and >300-char formulas must fail cleanly to null
        val invalidExpressions = listOf(
            null,
            "",
            "   ",
            "\t\n  ",
            "2 + * 3",
            "(1 + 2",
            "1 + 2)",
            "1 + @ 2",
            "unknownFn(1)",
            "1 2",
            "$maxLenFormula ", // 301 chars > MAX_FORMULA_LENGTH
        )
        for (expr in invalidExpressions) {
            assertNull("Expected null AST for '$expr'", GenUiFormulaEvaluator.parseOrNull(expr))
            assertNull("Expected null result for '$expr'", GenUiFormulaEvaluator.evaluate(expr, vars))
        }
    }

    @Test
    fun liveCalculatorChartAndSimulate_preparsedEvaluationMatchesBaselineAndHandlesInvalidFormulas() {
        val inputs = mapOf("p" to 500_000.0, "r" to 7.25, "n" to 20.0)
        val chartSpec = CalcChartSpec(
            kind = ChartKind.LINE,
            xVarName = "yr",
            fromExpr = "0",
            toExpr = "n",
            stepExpr = "1",
            labelTemplate = "Y{yr}",
            unit = "USD",
            series = listOf(
                CalcChartSeriesFormulaSpec(name = "Balance", formula = "balance(p, r, n, yr)"),
                CalcChartSeriesFormulaSpec(name = "Principal", formula = "principal_paid(p, r, n, yr)"),
                CalcChartSeriesFormulaSpec(name = "Interest", formula = "interest_paid(p, r, n, yr)"),
            ),
        )
        val parsedChart = preparseCalcChartFormulas(chartSpec)
        val liveChart = evaluateLiveCalculatorChart(chartSpec, inputs, "calc_0", parsedChart)
        assertNotNull(liveChart)
        assertEquals(21, liveChart!!.xLabels.size)
        assertEquals("Y0", liveChart.xLabels.first())
        assertEquals("Y20", liveChart.xLabels.last())

        // Verify exact parity against String-overload evaluation with per-point map copies
        for ((seriesIdx, sSpec) in chartSpec.series.withIndex()) {
            val actualData = liveChart.series[seriesIdx].data
            for (yr in 0..20) {
                val expected = GenUiFormulaEvaluator.evaluate(
                    sSpec.formula,
                    inputs + ("yr" to yr.toDouble()),
                )
                assertEquals(
                    "Mismatch in series '${sSpec.name}' at yr=$yr",
                    expected,
                    actualData[yr],
                )
            }
        }

        // Invalid chart bounds must return null
        val invalidFromSpec = chartSpec.copy(fromExpr = "1 +")
        assertNull(evaluateLiveCalculatorChart(invalidFromSpec, inputs, "calc_bad_from"))
        val invalidToSpec = chartSpec.copy(toExpr = "bad(")
        assertNull(evaluateLiveCalculatorChart(invalidToSpec, inputs, "calc_bad_to"))
        val invalidStepSpec = chartSpec.copy(stepExpr = "   ")
        assertNull(evaluateLiveCalculatorChart(invalidStepSpec, inputs, "calc_bad_step"))

        // Single invalid series formula emits null data points without affecting sibling series
        val partialInvalidChartSpec = chartSpec.copy(
            series = listOf(
                CalcChartSeriesFormulaSpec(name = "Broken", formula = "1 + * 2"),
                CalcChartSeriesFormulaSpec(name = "Balance", formula = "balance(p, r, n, yr)"),
            ),
        )
        val partialChart = evaluateLiveCalculatorChart(partialInvalidChartSpec, inputs, "calc_partial")
        assertNotNull(partialChart)
        assertTrue(partialChart!!.series[0].data.all { it == null })
        assertEquals(21, partialChart.series[0].data.size)
        assertTrue(partialChart.series[1].data.all { it != null })

        // Simulation pile values and simChart parity + invalid pile handling
        val simulate = GenUiBlock.Simulate(
            title = "Growth",
            unit = "USD",
            timeAxis = SimTimeSpec(varName = "t", to = 20.0, step = 1.0, unit = "yr"),
            fixedValues = mapOf("base" to 1000.0),
            piles = listOf(
                SimPileSpec(name = "Conservative", formula = "base * (1.05 ^ t)"),
                SimPileSpec(name = "Aggressive", formula = "base * (1.10 ^ t)"),
                SimPileSpec(name = "Broken", formula = "base * ("),
            ),
            stateKey = "sim_0",
            path = "0",
        )
        val baseVars = simulate.fixedValues
        val parsedPiles = preparseSimulatePileFormulas(simulate.piles)

        val pileValues = evaluateSimulatePileValues(
            piles = simulate.piles,
            parsedPileAsts = parsedPiles,
            baseVars = baseVars,
            timeVarName = simulate.timeAxis.varName,
            currentT = 10.0,
        )
        assertEquals(
            GenUiFormulaEvaluator.evaluate("base * (1.05 ^ t)", baseVars + ("t" to 10.0)),
            pileValues[0].second,
        )
        assertEquals(
            GenUiFormulaEvaluator.evaluate("base * (1.10 ^ t)", baseVars + ("t" to 10.0)),
            pileValues[1].second,
        )
        assertNull(pileValues[2].second)

        val simChart = evaluateSimulateChart(
            simulate = simulate,
            parsedPileAsts = parsedPiles,
            baseVars = baseVars,
            currentStep = 20,
        )
        assertEquals(21, simChart.xLabels.size)
        for (step in 0..20) {
            val tVal = step.toDouble()
            assertEquals(
                GenUiFormulaEvaluator.evaluate("base * (1.05 ^ t)", baseVars + ("t" to tVal)),
                simChart.series[0].data[step],
            )
            assertEquals(
                GenUiFormulaEvaluator.evaluate("base * (1.10 ^ t)", baseVars + ("t" to tVal)),
                simChart.series[1].data[step],
            )
            assertNull(simChart.series[2].data[step])
        }
    }

    @Test
    fun preparsedChartAndSimulateEvaluation_outperformsStringReparsingInTimingCheck() {
        val inputs = mapOf("p" to 4_000_000.0, "r" to 8.5, "n" to 20.0)
        val chartSpec = CalcChartSpec(
            kind = ChartKind.LINE,
            xVarName = "yr",
            fromExpr = "0",
            toExpr = "20",
            stepExpr = "0.25",
            labelTemplate = "{yr}y",
            unit = "USD",
            series = listOf(
                CalcChartSeriesFormulaSpec("Balance", "balance(p, r, n, yr)"),
                CalcChartSeriesFormulaSpec("Principal", "principal_paid(p, r, n, yr)"),
                CalcChartSeriesFormulaSpec("Interest", "interest_paid(p, r, n, yr)"),
            ),
        )
        val parsedChart = preparseCalcChartFormulas(chartSpec)

        fun evalChartBaseline(): List<List<Double?>> {
            val budget = GenUiFormulaEvaluator.OperationBudget(10_000)
            val from = GenUiFormulaEvaluator.evaluate(chartSpec.fromExpr, inputs, budget)!!
            val to = GenUiFormulaEvaluator.evaluate(chartSpec.toExpr, inputs, budget)!!
            val step = GenUiFormulaEvaluator.evaluate(chartSpec.stepExpr, inputs, budget)!!
            val xPoints = mutableListOf<Double>()
            var c = from
            while (c <= to + 1e-9 && xPoints.size < 120) {
                xPoints += c
                c += step
            }
            return chartSpec.series.map { s ->
                xPoints.map { xVal ->
                    GenUiFormulaEvaluator.evaluate(s.formula, inputs + (chartSpec.xVarName to xVal), budget)
                }
            }
        }

        // Verify identical outputs before timing
        val baselineChartData = evalChartBaseline()
        val preparsedChartData = evaluateLiveCalculatorChart(chartSpec, inputs, "bench", parsedChart)!!
            .series.map { it.data }
        assertEquals(baselineChartData, preparsedChartData)

        // Warm up JIT
        repeat(15) {
            evalChartBaseline()
            evaluateLiveCalculatorChart(chartSpec, inputs, "bench", parsedChart)
        }

        val chartIterations = 80
        val chartBaselineStart = System.nanoTime()
        repeat(chartIterations) { evalChartBaseline() }
        val chartBaselineNanos = System.nanoTime() - chartBaselineStart

        val chartPreparsedStart = System.nanoTime()
        repeat(chartIterations) {
            evaluateLiveCalculatorChart(chartSpec, inputs, "bench", parsedChart)
        }
        val chartPreparsedNanos = System.nanoTime() - chartPreparsedStart

        assertTrue(
            "Expected pre-parsed chart evaluation (${chartPreparsedNanos / 1_000_000.0} ms) " +
                "to be faster than string reparsing (${chartBaselineNanos / 1_000_000.0} ms)",
            chartPreparsedNanos < chartBaselineNanos,
        )

        // Simulation tick benchmark
        val simulate = GenUiBlock.Simulate(
            title = "Portfolio",
            unit = "USD",
            timeAxis = SimTimeSpec(varName = "t", to = 40.0, step = 1.0, unit = "yr"),
            fixedValues = mapOf("p" to 10_000.0, "m" to 500.0, "r" to 8.0),
            piles = listOf(
                SimPileSpec("Invested", "p + m * 12 * t"),
                SimPileSpec("Compounded", "p * ((1 + r / 100) ^ t) + sip(m, r, t)"),
                SimPileSpec("Gain", "max(0, p * ((1 + r / 100) ^ t) + sip(m, r, t) - (p + m * 12 * t))"),
            ),
            stateKey = "sim_bench",
            path = "bench",
        )
        val baseVars = simulate.fixedValues
        val parsedPiles = preparseSimulatePileFormulas(simulate.piles)

        fun evalSimBaseline(step: Int): List<List<Double?>> {
            val maxStepShown = step.coerceAtLeast(1)
            val sampleStride = (maxStepShown / 40).coerceAtLeast(1)
            val stepIndices = (0..maxStepShown step sampleStride).toList()
            return simulate.piles.map { pile ->
                stepIndices.map { idx ->
                    GenUiFormulaEvaluator.evaluate(
                        pile.formula,
                        baseVars + (simulate.timeAxis.varName to idx * simulate.timeAxis.step),
                    )
                }
            }
        }

        assertEquals(
            evalSimBaseline(40),
            evaluateSimulateChart(simulate, parsedPiles, baseVars, 40).series.map { it.data },
        )

        repeat(15) {
            evalSimBaseline(40)
            evaluateSimulateChart(simulate, parsedPiles, baseVars, 40)
        }

        val simIterations = 120
        val simBaselineStart = System.nanoTime()
        repeat(simIterations) { evalSimBaseline(40) }
        val simBaselineNanos = System.nanoTime() - simBaselineStart

        val simPreparsedStart = System.nanoTime()
        repeat(simIterations) { evaluateSimulateChart(simulate, parsedPiles, baseVars, 40) }
        val simPreparsedNanos = System.nanoTime() - simPreparsedStart

        assertTrue(
            "Expected pre-parsed simulation evaluation (${simPreparsedNanos / 1_000_000.0} ms) " +
                "to be faster than string reparsing (${simBaselineNanos / 1_000_000.0} ms)",
            simPreparsedNanos < simBaselineNanos,
        )
    }

    @Test
    fun blockParser_parsesAllHermesGenUiBlockFamiliesTolerantlyAndFlagsUnsupportedTypes() {
        val rawBoardJson = """
            {
              "version": 2,
              "updated_at": "2026-12-14T15:30:00Z",
              "links": [{"id": "aabbccdd", "note": "Prior quarter"}],
              "follow_ups": [
                {"label": "Drill into APAC", "run": "Break down APAC revenue"},
                {"label": "Sneaky slash", "run": "/reset"}
              ],
              "blocks": [
                {"type": "heading", "text": "Executive Summary", "level": 1},
                {"type": "text", "text": "Revenue grew **14%** year-over-year."},
                {"type": "callout", "title": "Heads up", "text": "FX headwinds in Q4", "tone": "warn"},
                {"type": "divider", "label": "Metrics"},
                {"type": "badge", "text": "Verified", "tone": "good"},
                {"type": "stat", "label": "ARR", "value": 72275, "unit": "USD", "previous": 70223, "trend": [65000, 68000, 70223, 72275]},
                {"type": "bar", "label": "Quota", "value": 82, "max": 100, "unit": "%"},
                {"type": "link", "text": " SEC Filing", "url": "https://sec.gov/filing"},
                {"type": "button", "label": "Compare peers", "run": "Compare against top 3 peers"},
                {"type": "image", "url": "https://example.com/map.png", "caption": "Coverage"},
                {"type": "source", "items": [{"label": "Ledger", "url": "https://example.com/ledger", "kind": "tool", "accessed": "2026-12-14"}]},
                {"type": "kpis", "items": [{"label": "Margin", "value": 18.6, "unit": "%", "previous": 19.5}]},
                {"type": "list", "ranked": true, "items": [{"title": "North America", "value": "$42M", "bar": 70}]},
                {"type": "table", "caption": "Legacy", "columns": ["Region", "Rev"], "rows": [["NA", 42], ["EU", null]]},
                {"type": "table", "caption": "Structured", "filterable": true, "interactive": true,
                 "columns": [{"id": "sku", "label": "SKU"}, {"id": "rev", "label": "Rev", "kind": "currency", "unit": "$"}],
                 "rows": [{"sku": "A1", "rev": 1200}], "aggregates": [{"column": "rev", "op": "sum"}]},
                {"type": "chart", "kind": "combo", "title": "Bookings", "x": ["Q1", "Q2"], "series": [{"name": "Plan", "data": [10, 12]}, {"name": "Actual", "data": [11, 15]}]},
                {"type": "chart", "kind": "scatter", "series": [{"name": "Efficiency", "points": [{"x": 10, "y": 24.5, "label": "A"}]}]},
                {"type": "chart", "kind": "waterfall", "points": [{"label": "Gross", "value": 120, "total": true}, {"label": "Returns", "value": -15}]},
                {"type": "chart", "kind": "range", "points": [{"label": "Mon", "low": 18, "high": 30, "now": 24}]},
                {"type": "heatmap", "rows": ["NA"], "cols": ["Q1", "Q2"], "values": [[4.2, -1.1]]},
                {"type": "progress", "title": "Migration", "value": 88, "goal": 100, "unit": "%", "shape": "gauge", "thresholds": [{"at": 60, "tone": "good"}, {"at": 85, "tone": "warn"}, {"at": 100, "tone": "bad"}]},
                {"type": "streak", "label": "Deploy streak", "count": 14, "week": [true, true, true, true, true, false, true]},
                {"type": "timeline", "title": "Rollout", "groups": [{"label": "Day 1", "items": [{"time": "09:00", "title": "Canary"}]}]},
                {"type": "calendar", "date": "2026-12-14", "events": [{"title": "Standup", "start": "09:30"}]},
                {"type": "upnext", "items": [{"date": "2026-12-15", "title": "Invoice due", "state": "soon"}]},
                {"type": "weather", "place": "New York", "temp": 42, "condition": "Clear", "high": 46, "low": 34},
                {"type": "flow", "id": "pipe", "nodes": [{"id": "ingest", "label": "Ingest"}, {"id": "index", "label": "Index"}]},
                {"type": "steps", "for": "pipe", "items": [{"title": "Step 1", "node": "ingest"}, {"title": "Step 2", "node": "index"}]},
                {"type": "layers", "layers": [{"id": "l1", "label": "Storage"}, {"id": "l2", "label": "Compute"}]},
                {"type": "flip", "cards": [{"front": "RPO?", "back": "5 minutes"}]},
                {"type": "images", "images": [{"url": "https://example.com/1.jpg", "caption": "Rack"}, {"url": "javascript:evil()", "caption": "Dropped"}]},
                {"type": "checklist", "title": "Launch", "items": ["Tag release", {"text": "Smoke test", "done": true}]},
                {"type": "actions", "items": [{"label": "Export report", "run": "Summarize for board"}]},
                {"type": "tiles", "items": [{"title": "Option A", "run": "Pick Option A"}, {"title": "Option B", "run": "Pick Option B"}]},
                {"type": "form", "id": "prefs", "title": "Config", "fields": [{"id": "env", "label": "Env", "kind": "radio", "options": ["staging", "prod"]}]},
                {"type": "calculator", "inputs": [{"id": "qty", "min": 1, "max": 10, "value": 3}], "outputs": [{"label": "Cost", "formula": "qty * 25"}]},
                {"type": "simulate", "t": {"name": "yr", "to": 10, "step": 1}, "values": {"P": 100}, "view": {"kind": "chart", "piles": [{"name": "Growth", "formula": "P * (1.1 ^ yr)"}]}},
                {"type": "section", "title": "Appendix", "children": [
                  {"type": "row", "children": [{"type": "badge", "text": "A"}]},
                  {"type": "columns", "children": [{"type": "text", "text": "Col 1"}]},
                  {"type": "grid", "children": [{"type": "badge", "text": "G1"}]},
                  {"type": "tabs", "tabs": [
                    {"label": "Tab 1", "children": [{"type": "text", "text": "One"}]},
                    {"label": "Tab 2", "children": [{"type": "text", "text": "Two"}]}
                  ]}
                ]}
              ]
            }
        """.trimIndent()

        val board = GenUiBlockParser.parseJson(rawBoardJson)
        assertFalse(board.hasUnsupportedBlocks)
        assertEquals(2, board.version)
        assertEquals(1, board.links.size)
        // Unsafe "/reset" follow_up was filtered out, keeping only the safe one
        assertEquals(1, board.followUps.size)
        assertEquals("Drill into APAC", board.followUps.single().label)
        assertEquals(38, board.blocks.size)

        // Verify images block dropped javascript:evil() while keeping https://example.com/1.jpg
        val imagesBlock = board.blocks.filterIsInstance<GenUiBlock.Images>().single()
        assertEquals(1, imagesBlock.images.size)
        assertEquals("https://example.com/1.jpg", imagesBlock.images.single().url)

        // Verify chart kind parsing
        assertEquals(ChartKind.COMBO, board.blocks.filterIsInstance<GenUiBlock.Chart>().first().kind)

        // Unknown block triggers Unsupported node
        val unsupportedBoard = GenUiBlockParser.parseJson("""{"blocks":[{"type":"quantum_holodeck"}]}""")
        assertTrue(unsupportedBoard.hasUnsupportedBlocks)
        assertTrue(unsupportedBoard.blocks.single() is GenUiBlock.Unsupported)
    }

    @Test
    fun colorPalette_keepsAllChartSeriesClearOfErrorRedWedgeAcrossAllAgentSeeds() {
        for (seed in HyloColorTokens.CuratedAgentSeeds) {
            for (dark in listOf(false, true)) {
                val scheme = HyloPaletteEngine.buildColorScheme(seed = seed, darkTheme = dark)
                val palette = GenUiColorPalette.fromColorScheme(scheme)
                assertEquals(6, palette.chartSeries.size)
                // Rotated series 4..6 (indices 3..5) must be strictly clamped outside [350..360, 0..18]
                for (idx in 3..5) {
                    val hue = palette.chartSeries[idx].toHct().hue
                    assertTrue(
                        "Rotated series[$idx] hue=$hue for seed=$seed dark=$dark entered red error wedge",
                        hue in 18.5..349.5,
                    )
                }
            }
        }
    }

    @Test
    fun colorPalette_reusesHyloSemanticColorsAcrossLightDarkAndAmoledModes() {
        val modes = listOf(
            Triple(false, false, "light"),
            Triple(true, false, "dark"),
            Triple(true, true, "amoled"),
        )
        for (seed in HyloColorTokens.CuratedAgentSeeds) {
            for ((dark, amoled, modeLabel) in modes) {
                val scheme = HyloPaletteEngine.buildColorScheme(
                    seed = seed,
                    darkTheme = dark,
                    amoledBlack = amoled,
                )
                val expectedSemantic = HyloPaletteEngine.buildSemanticColors(
                    colorScheme = scheme,
                    darkTheme = dark,
                    amoledBlack = amoled,
                )
                val palette = GenUiColorPalette.fromColorScheme(scheme)
                assertEquals("$modeLabel good", expectedSemantic.success, palette.good)
                assertEquals("$modeLabel goodContainer", expectedSemantic.successContainer, palette.goodContainer)
                assertEquals("$modeLabel onGoodContainer", expectedSemantic.onSuccessContainer, palette.onGoodContainer)
                assertEquals("$modeLabel warn", expectedSemantic.warning, palette.warn)
                assertEquals("$modeLabel warnContainer", expectedSemantic.warningContainer, palette.warnContainer)
                assertEquals("$modeLabel onWarnContainer", expectedSemantic.onWarningContainer, palette.onWarnContainer)
                assertEquals("$modeLabel bad", expectedSemantic.error, palette.bad)
                assertEquals("$modeLabel badContainer", expectedSemantic.errorContainer, palette.badContainer)
                assertEquals("$modeLabel onBadContainer", expectedSemantic.onErrorContainer, palette.onBadContainer)
            }
        }
    }

    @Test
    fun repositoryAndLivingRegistry_coalesceDebouncedChecklistStatePutsEnforce20KbCapAndFallbackToMarkdown() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repoScope = TestScope(dispatcher)
        val target = GenUiGatewayTarget(
            machineId = "m1",
            baseUrl = "https://gateway.example.com",
            allowPrivateCleartext = false,
            profile = "coder",
        )

        val putPayloads = mutableListOf<JsonObject>()
        val boardsOnServer = mutableMapOf(
            "7f3a09bc" to HyloJson.decodeFromString(
                GenUiBoardResponse.serializer(),
                """
                {
                  "version": 1,
                  "blocks": [
                    {"type": "checklist", "title": "Pack", "items": ["Passport", "Charger", "Adapter"]},
                    {"type": "include", "id": "11223344"}
                  ]
                }
                """.trimIndent(),
            ),
            "11223344" to HyloJson.decodeFromString(
                GenUiBoardResponse.serializer(),
                """
                {
                  "version": 1,
                  "blocks": [
                    {"type": "text", "text": "Included note"},
                    {"type": "include", "id": "7f3a09bc"}
                  ]
                }
                """.trimIndent(),
            ),
            "badb10cc" to HyloJson.decodeFromString(
                GenUiBoardResponse.serializer(),
                """
                {
                  "version": 1,
                  "blocks": [
                    {"type": "future_widget_v99", "foo": "bar"}
                  ]
                }
                """.trimIndent(),
            ),
        )

        val fakeDataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(
                target: GenUiGatewayTarget,
                blockId: String,
                version: Int?,
            ): GenUiBoardResponse =
                boardsOnServer[blockId] ?: throw IOException("HTTP 404")

            override suspend fun getBoardState(
                target: GenUiGatewayTarget,
                blockId: String,
            ): GenUiBoardStatePayload = GenUiBoardStatePayload()

            override suspend fun putBoardState(
                target: GenUiGatewayTarget,
                blockId: String,
                state: JsonObject,
            ): GenUiAckResponse {
                putPayloads += state
                return GenUiAckResponse(ok = true)
            }

            override suspend fun getBoardVersions(
                target: GenUiGatewayTarget,
                blockId: String,
            ): GenUiVersionsResponse = GenUiVersionsResponse(
                versions = listOf(GenUiVersionEntry(version = 1, current = true)),
            )

            override suspend fun getBoardMarkdown(
                target: GenUiGatewayTarget,
                blockId: String,
                version: Int?,
            ): GenUiMarkdownResponse = when (blockId) {
                "badb10cc" -> GenUiMarkdownResponse("**Clean Markdown Fallback**")
                "40440400" -> GenUiMarkdownResponse("**Recovered 404 Markdown**")
                else -> throw IOException("No markdown")
            }
        }

        val repository = GenUiBoardRepository(
            dataSource = fakeDataSource,
            scope = repoScope,
            statePutDebounceMs = 250L,
        )

        // 1. Load board with recursive include + cycle guard (7f3a09bc -> 11223344 -> 7f3a09bc cycle skipped!)
        val holder = repository.loadOrRefreshBoard(target, "7f3a09bc")
        val ready = holder.loadState.value as GenUiBoardLoadState.Ready
        assertEquals(2, ready.board.blocks.size)
        val checklist = ready.board.blocks.first() as GenUiBlock.Checklist
        assertTrue(ready.board.blocks[1] is GenUiBlock.Text)

        // 2. Rapid checklist taps coalesce into ONE PUT after 250ms debounce
        holder.toggleChecklistItem(checklist, 0)
        advanceTimeBy(100L)
        holder.toggleChecklistItem(checklist, 2)
        advanceTimeBy(200L)
        assertEquals("Should still be debouncing at 200ms after second tap", 0, putPayloads.size)

        advanceTimeBy(60L)
        runCurrent()
        assertEquals(1, putPayloads.size)
        val savedTicks = putPayloads.single()["0"]!!.jsonArray.map { it.jsonPrimitive.content.toInt() }
        assertEquals(listOf(0, 2), savedTicks)

        // 3. Oversize > 20 KB state payload is capped and skipped without crashing
        val hugeState = buildJsonObject {
            put("oversize", JsonPrimitive("x".repeat(22_000)))
        }
        holder.applyRemoteBoardState(hugeState, ready.board)
        holder.toggleChecklistItem(checklist, 1)
        advanceTimeBy(300L)
        runCurrent()
        assertEquals(1, putPayloads.size)
        assertEquals(1, repository.droppedOversizeStateWrites)

        // 4. Unsupported block and 404 board fall back cleanly to /markdown
        val unsupportedHolder = repository.loadOrRefreshBoard(target, "badb10cc")
        val mdState1 = unsupportedHolder.loadState.value as GenUiBoardLoadState.MarkdownFallback
        assertEquals("**Clean Markdown Fallback**", mdState1.markdown)

        val missingHolder = repository.loadOrRefreshBoard(target, "40440400")
        val mdState2 = missingHolder.loadState.value as GenUiBoardLoadState.MarkdownFallback
        assertEquals("**Recovered 404 Markdown**", mdState2.markdown)

        // 5. Living Board Registry: first occurrence owns, duplicate occurrence triggers refresh pulse
        val registry = GenUiLivingBoardRegistry()
        assertEquals(
            LivingBoardRole.Owner,
            registry.registerOccurrence(sessionId = "s1", blockId = "7f3a09bc", occurrenceKey = "msg_1"),
        )
        assertEquals(0, registry.observeRefreshPulse("s1", "7f3a09bc").value)

        val dupRole = registry.registerOccurrence(sessionId = "s1", blockId = "7f3a09bc", occurrenceKey = "msg_2")
        assertEquals(LivingBoardRole.DuplicatePointer("msg_1"), dupRole)
        assertEquals(1, registry.observeRefreshPulse("s1", "7f3a09bc").value)

        // Re-registering same occurrenceKey on recomposition does NOT double-increment refresh pulse
        assertEquals(
            LivingBoardRole.DuplicatePointer("msg_1"),
            registry.registerOccurrence(sessionId = "s1", blockId = "7f3a09bc", occurrenceKey = "msg_2"),
        )
        assertEquals(1, registry.observeRefreshPulse("s1", "7f3a09bc").value)
    }

    @Test
    fun repository_rethrowsCancellationSerializesConcurrentLoadsAndNamespacesIncludedChecklists() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repoScope = TestScope(dispatcher)
        val target = GenUiGatewayTarget(
            machineId = "m1",
            baseUrl = "https://gateway.example.com",
            allowPrivateCleartext = false,
            profile = "default",
        )

        val slowBoardGate = CompletableDeferred<Unit>()
        val slowStateGate = CompletableDeferred<Unit>()
        val fastBoard = HyloJson.decodeFromString(
            GenUiBoardResponse.serializer(),
            """
            {
              "version": 2,
              "blocks": [
                {"type": "checklist", "title": "Tasks", "items": ["A"]},
                {"type": "checklist", "title": "Tasks", "items": ["A"]},
                {"type": "include", "id": "22334455"}
              ]
            }
            """.trimIndent(),
        )
        val includedBoard = HyloJson.decodeFromString(
            GenUiBoardResponse.serializer(),
            """
            {
              "version": 1,
              "blocks": [
                {"type": "checklist", "title": "Tasks", "items": ["A"]}
              ]
            }
            """.trimIndent(),
        )
        val slowBoard = HyloJson.decodeFromString(
            GenUiBoardResponse.serializer(),
            """{"version": 1, "blocks": [{"type": "text", "text": "Stale v1"}]}""",
        )

        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?): GenUiBoardResponse {
                return when {
                    blockId == "22334455" -> includedBoard
                    version == 1 -> {
                        slowBoardGate.await()
                        slowBoard
                    }
                    else -> fastBoard
                }
            }

            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String): GenUiBoardStatePayload {
                if (blockId == "aaaa1111") {
                    slowStateGate.await()
                }
                return GenUiBoardStatePayload()
            }

            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) =
                GenUiAckResponse(ok = true)

            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) =
                GenUiVersionsResponse(
                    versions = listOf(
                        GenUiVersionEntry(version = 1, current = false),
                        GenUiVersionEntry(version = 2, current = true),
                    ),
                )

            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) =
                throw IOException("no markdown")
        }

        val repo = GenUiBoardRepository(dataSource = dataSource, scope = repoScope, statePutDebounceMs = 0L)

        // 1. Cancelled getBoardState must rethrow CancellationException rather than caching Ready
        val cancelJob = launch {
            repo.loadOrRefreshBoard(target, "aaaa1111")
        }
        runCurrent()
        cancelJob.cancel()
        runCurrent()
        assertTrue(repo.stateHolderFor(target, "aaaa1111").loadState.value is GenUiBoardLoadState.Loading)

        // 2. Slower stale load must not overwrite newer forceRefresh load
        val slowDeferred = async { repo.loadOrRefreshBoard(target, "bbbb2222", forceRefresh = true, version = 1) }
        runCurrent()
        val fastHolder = repo.loadOrRefreshBoard(target, "bbbb2222", forceRefresh = true, version = null)
        val fastReady = fastHolder.loadState.value as GenUiBoardLoadState.Ready
        assertEquals(2, fastReady.board.version)

        slowBoardGate.complete(Unit)
        slowDeferred.await()
        val afterSlow = fastHolder.loadState.value as GenUiBoardLoadState.Ready
        assertEquals(2, afterSlow.board.version)

        // 3. Duplicate checklists and included checklists have distinct stateKey and identityStateKey
        val checklists = afterSlow.board.blocks.filterIsInstance<GenUiBlock.Checklist>()
        assertEquals(3, checklists.size)
        assertEquals(3, checklists.map { it.stateKey }.toSet().size)
        assertEquals(3, checklists.map { it.identityStateKey }.toSet().size)
    }

    @Test
    fun parseBoard_extractsIso8601CalendarAndUpNextDatesAndHeadersStructuredTable() {
        val parsed = GenUiBlockParser.parseJson(
            """
            {
              "version": 1,
              "blocks": [
                {
                  "type": "calendar",
                  "date": "2026-12-16T10:30:00Z",
                  "week": [{"date": "2026-12-17T00:00:00Z", "busy": true}],
                  "events": [{"title": "Standup", "start": "09:30"}]
                },
                {
                  "type": "upnext",
                  "items": [{"date": "2026-12-20T09:15:00Z", "title": "Release"}]
                },
                {
                  "type": "table",
                  "filterable": true,
                  "headers": [{"id": "svc", "label": "Service"}],
                  "rows": [{"svc": "gateway"}]
                }
              ]
            }
            """.trimIndent(),
        )
        val calendar = parsed.blocks[0] as GenUiBlock.Calendar
        assertEquals("2026-12-16", calendar.dateIso)
        assertEquals(listOf("2026-12-17"), calendar.week.map { it.dateIso })

        val upNext = parsed.blocks[1] as GenUiBlock.UpNext
        assertEquals("2026-12-20", upNext.items.single().dateIso)

        val table = parsed.blocks[2] as GenUiBlock.StructuredTable
        assertEquals(listOf("Service"), table.columns.map { it.label })
    }

    @Test
    fun stateHolder_currentFormValuesIsPure_andChartsLegendScatterWaterfallMatchProjection() {
        val holder = GenUiBoardStateHolder(blockId = "f1a2b3c4", onScheduleStatePut = {})
        val form = GenUiBlock.Form(
            id = "intake",
            title = "Intake",
            fields = listOf(
                FormFieldSpec(
                    id = "name",
                    kind = FormFieldKind.TEXT,
                    label = "Name",
                    initialText = "Ada",
                    required = true,
                ),
            ),
            stateKey = "intake_0",
            path = "0",
        )
        val values = holder.currentFormValues(form)
        assertEquals(1, values.size)
        assertTrue(holder.canSubmitForm(form))
        assertTrue("currentFormValues/canSubmitForm must not mutate formDrafts", holder.formDrafts.isEmpty())

        val palette = GenUiColorPalette.fromColorScheme(
            HyloPaletteEngine.buildColorScheme(
                seed = HyloColorTokens.CuratedAgentSeeds.first(),
                darkTheme = false,
            ),
        )
        val pieChart = GenUiBlock.Chart(
            kind = ChartKind.PIE,
            xLabels = listOf("Zero", "Alpha", "Beta"),
            series = listOf(ChartSeriesSpec(name = "Mix", data = listOf(0.0, 40.0, 60.0))),
            path = "p1",
        )
        val legend = app.pixelmark.hylo.core.genui.ui.buildLegendItems(pieChart, palette)
        assertEquals(listOf(1, 2), legend.map { it.dataIndex })

        val scatter = GenUiBlock.Chart(
            kind = ChartKind.SCATTER,
            series = listOf(
                ChartSeriesSpec(
                    name = "Pts",
                    scatterPoints = listOf(
                        ScatterPointSpec(x = 0.5, y = 0.0, label = "Low"),
                        ScatterPointSpec(x = 0.5, y = 100.0, label = "High"),
                    ),
                ),
            ),
            path = "s1",
        )
        val scatterExtent = app.pixelmark.hylo.core.genui.ui.computeChartNumericExtent(scatter)!!
        // Top half hit picks High (y=100, index 1); bottom half hit picks Low (y=0, index 0)
        assertEquals(
            1,
            app.pixelmark.hylo.core.genui.ui.resolveTappedBucket(
                chart = scatter,
                tapOffset = Offset(100f, 10f),
                canvasSize = IntSize(200, 200),
                extent = scatterExtent,
            ),
        )
        assertEquals(
            0,
            app.pixelmark.hylo.core.genui.ui.resolveTappedBucket(
                chart = scatter,
                tapOffset = Offset(100f, 190f),
                canvasSize = IntSize(200, 200),
                extent = scatterExtent,
            ),
        )

        val waterfall = GenUiBlock.Chart(
            kind = ChartKind.WATERFALL,
            xLabels = listOf("Start", "Drop", "Net"),
            series = listOf(
                ChartSeriesSpec(
                    name = "Delta",
                    waterfallPoints = listOf(
                        WaterfallPointSpec("Start", 100.0, isTotal = false),
                        WaterfallPointSpec("Drop", -40.0, isTotal = false),
                        WaterfallPointSpec("Net", null, isTotal = true),
                    ),
                ),
            ),
            path = "w1",
        )
        val wfBars = app.pixelmark.hylo.core.genui.ui.computeWaterfallBars(waterfall.series.single().waterfallPoints)
        assertEquals(60.0, wfBars.last().end, 1e-6)
        assertEquals(100.0, app.pixelmark.hylo.core.genui.ui.computeChartNumericExtent(waterfall)!!.second, 1e-6)
    }
}
