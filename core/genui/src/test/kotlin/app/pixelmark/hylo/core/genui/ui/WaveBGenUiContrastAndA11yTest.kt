package app.pixelmark.hylo.core.genui.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.model.ChartKind
import app.pixelmark.hylo.core.genui.model.ChartSeriesSpec
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.theme.GenUiColorPalette
import app.pixelmark.hylo.core.genui.theme.rememberGenUiColorPalette
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WaveBGenUiContrastAndA11yTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun heatmapCellColors_meetWcagAaAcrossLightDarkAndAmoledPalettes() {
        val configs = listOf(
            Triple("Light", false, false),
            Triple("Dark", true, false),
            Triple("AMOLED", true, true),
        )
        val intensities = listOf(0.12f, 0.5f, 0.85f)

        val darkState = mutableStateOf(false)
        val amoledState = mutableStateOf(false)
        var capturedScheme: ColorScheme? = null
        var capturedPalette: GenUiColorPalette? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(
                darkTheme = darkState.value,
                amoledBlack = amoledState.value,
                animatePaletteTransition = false,
            ) {
                capturedScheme = MaterialTheme.colorScheme
                capturedPalette = rememberGenUiColorPalette()
            }
        }

        for ((label, dark, amoled) in configs) {
            composeTestRule.runOnIdle {
                darkState.value = dark
                amoledState.value = amoled
            }
            composeTestRule.waitForIdle()

            val scheme = requireNotNull(capturedScheme) { "Missing ColorScheme for $label" }
            val palette = requireNotNull(capturedPalette) { "Missing GenUiColorPalette for $label" }

            val (missingBg, missingFg) = resolveHeatmapCellColors(
                intensity = 0f,
                isNegative = false,
                isMissing = true,
                surfaceBase = scheme.surfaceContainerLow,
                missingFill = scheme.surfaceContainerHighest,
                primaryFill = scheme.primary,
                warnFill = palette.warn,
                onSurface = scheme.onSurface,
                onPrimary = scheme.onPrimary,
            )
            val missingRatio = wcagContrastRatio(missingBg, missingFg)
            assertTrue(
                "$label missing cell contrast $missingRatio < 4.5",
                missingRatio >= 4.5f,
            )

            for (intensity in intensities) {
                for (isNegative in listOf(false, true)) {
                    val (bg, fg) = resolveHeatmapCellColors(
                        intensity = intensity,
                        isNegative = isNegative,
                        isMissing = false,
                        surfaceBase = scheme.surfaceContainerLow,
                        missingFill = scheme.surfaceContainerHighest,
                        primaryFill = scheme.primary,
                        warnFill = palette.warn,
                        onSurface = scheme.onSurface,
                        onPrimary = scheme.onPrimary,
                    )
                    val ratio = wcagContrastRatio(bg, fg)
                    assertTrue(
                        "$label cell (neg=$isNegative, intensity=$intensity) contrast $ratio < 4.5",
                        ratio >= 4.5f,
                    )
                }
            }
        }
    }

    @Test
    fun genUiChartBlockView_exposesCustomAccessibilityActionsAndUpdatesStateDescription() {
        val chart = GenUiBlock.Chart(
            title = "CPU Usage",
            kind = ChartKind.LINE,
            unit = "%",
            xLabels = listOf("Mon", "Tue", "Wed"),
            series = listOf(
                ChartSeriesSpec(name = "Host", data = listOf(22.0, 48.0, 61.0)),
            ),
            path = "metrics.cpu",
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                GenUiChartBlockView(chart = chart, isExpanded = false)
            }
        }

        val canvasTag = "genui_chart_canvas_metrics.cpu"
        val initialNode = composeTestRule.onNodeWithTag(canvasTag).fetchSemanticsNode()
        val initialActions = initialNode.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertTrue(initialActions.any { it.label == "Next data point" })
        assertTrue(initialActions.any { it.label == "Previous data point" })
        assertFalse(initialActions.any { it.label == "Clear selection" })
        assertNull(initialNode.config.getOrNull(SemanticsProperties.StateDescription))

        composeTestRule.runOnIdle {
            val next = composeTestRule.onNodeWithTag(canvasTag)
                .fetchSemanticsNode()
                .config.getOrNull(SemanticsActions.CustomActions)
                ?.first { it.label == "Next data point" }
            assertNotNull(next)
            assertTrue(next!!.action())
        }
        composeTestRule.waitForIdle()

        val firstSelectedNode = composeTestRule.onNodeWithTag(canvasTag).fetchSemanticsNode()
        val firstState = firstSelectedNode.config.getOrNull(SemanticsProperties.StateDescription)
        assertNotNull(firstState)
        assertTrue("Expected stateDescription '$firstState' to contain Mon", firstState!!.contains("Mon"))
        assertTrue(
            firstSelectedNode.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
                .any { it.label == "Clear selection" },
        )

        composeTestRule.runOnIdle {
            val next = composeTestRule.onNodeWithTag(canvasTag)
                .fetchSemanticsNode()
                .config.getOrNull(SemanticsActions.CustomActions)
                ?.first { it.label == "Next data point" }
            assertTrue(next!!.action())
        }
        composeTestRule.waitForIdle()

        val secondState = composeTestRule.onNodeWithTag(canvasTag)
            .fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.StateDescription)
        assertNotNull(secondState)
        assertTrue("Expected stateDescription '$secondState' to contain Tue", secondState!!.contains("Tue"))

        composeTestRule.runOnIdle {
            val clear = composeTestRule.onNodeWithTag(canvasTag)
                .fetchSemanticsNode()
                .config.getOrNull(SemanticsActions.CustomActions)
                ?.first { it.label == "Clear selection" }
            assertTrue(clear!!.action())
        }
        composeTestRule.waitForIdle()

        val clearedState = composeTestRule.onNodeWithTag(canvasTag)
            .fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.StateDescription)
        assertNull(clearedState)
    }
}
