package app.pixelmark.hylo.core.genui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.materialkolor.hct.Hct
import com.materialkolor.ktx.toColor
import com.materialkolor.ktx.toHct

/**
 * Agent-derived chart & semantic palette for `:core:genui` (`W2-D7`,
 * `docs/creative/DIRECTION-wave2-chat.md` §4.B).
 *
 * - Categorical `chartSeries` inherits the active Agent's HCT `primary`, `tertiary`, and `secondary`
 *   followed by `+140°`, `+215°`, and `+290°` HCT rotations clamped outside the `350°..18°` red error wedge.
 * - Semantic `good` (`148°`), `warn` (`44°`), and `bad` (`colorScheme.error`, `#BA1A1A`) remain invariant
 *   and unmistakable across all 8 Agent seeds (`CopperSpark`, `OchreSignal`, `IrisRelay`, etc.).
 */
@Immutable
data class GenUiColorPalette(
    val isDark: Boolean,
    val chartSeries: List<Color>,
    val good: Color,
    val goodContainer: Color,
    val onGoodContainer: Color,
    val warn: Color,
    val warnContainer: Color,
    val onWarnContainer: Color,
    val bad: Color,
    val badContainer: Color,
    val onBadContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val tip: Color,
    val tipContainer: Color,
    val onTipContainer: Color,
) {
    fun seriesColor(index: Int): Color =
        chartSeries[index.mod(chartSeries.size)]

    companion object {
        private const val ERROR_RED_WEDGE_LOW_END: Double = 18.0
        private const val ERROR_RED_WEDGE_HIGH_START: Double = 350.0

        fun fromColorScheme(colorScheme: ColorScheme): GenUiColorPalette {
            val dark = colorScheme.surface.luminance() < 0.5f
            val primaryHct = colorScheme.primary.toHct()

            val series4 = rotatedSeriesColor(
                baseHue = primaryHct.hue,
                offsetDegrees = 140.0,
                chroma = 48.0,
                tone = if (dark) 76.0 else 44.0,
            )
            val series5 = rotatedSeriesColor(
                baseHue = primaryHct.hue,
                offsetDegrees = 215.0,
                chroma = 44.0,
                tone = if (dark) 78.0 else 42.0,
            )
            val series6 = rotatedSeriesColor(
                baseHue = primaryHct.hue,
                offsetDegrees = 290.0,
                chroma = 42.0,
                tone = if (dark) 74.0 else 46.0,
            )

            val good = Hct.from(148.0, 46.0, if (dark) 76.0 else 36.0).toColor()
            val goodContainer = Hct.from(148.0, 32.0, if (dark) 20.0 else 92.0).toColor()
            val onGoodContainer = Hct.from(148.0, 40.0, if (dark) 90.0 else 18.0).toColor()

            val warn = Hct.from(44.0, 54.0, if (dark) 80.0 else 40.0).toColor()
            val warnContainer = Hct.from(44.0, 36.0, if (dark) 22.0 else 92.0).toColor()
            val onWarnContainer = Hct.from(44.0, 44.0, if (dark) 92.0 else 18.0).toColor()

            return GenUiColorPalette(
                isDark = dark,
                chartSeries = listOf(
                    colorScheme.primary,
                    colorScheme.tertiary,
                    colorScheme.secondary,
                    series4,
                    series5,
                    series6,
                ),
                good = good,
                goodContainer = goodContainer,
                onGoodContainer = onGoodContainer,
                warn = warn,
                warnContainer = warnContainer,
                onWarnContainer = onWarnContainer,
                bad = colorScheme.error,
                badContainer = colorScheme.errorContainer,
                onBadContainer = colorScheme.onErrorContainer,
                info = colorScheme.primary,
                infoContainer = colorScheme.primaryContainer,
                onInfoContainer = colorScheme.onPrimaryContainer,
                tip = colorScheme.secondary,
                tipContainer = colorScheme.secondaryContainer,
                onTipContainer = colorScheme.onSecondaryContainer,
            )
        }

        internal fun clampHueClearOfErrorWedge(rawHue: Double): Double {
            val normalized = ((rawHue % 360.0) + 360.0) % 360.0
            return when {
                normalized >= 346.0 -> 346.0
                normalized <= 22.0 -> {
                    // Split midpoint of [350..360, 0..18] (center ~ 4 deg) with 4 deg sRGB quantization margin.
                    if (normalized < 4.0) 346.0 else 22.0
                }
                else -> normalized
            }
        }

        private fun rotatedSeriesColor(
            baseHue: Double,
            offsetDegrees: Double,
            chroma: Double,
            tone: Double,
        ): Color {
            val safeHue = clampHueClearOfErrorWedge(baseHue + offsetDegrees)
            return Hct.from(safeHue, chroma, tone).toColor()
        }
    }
}

@Composable
fun rememberGenUiColorPalette(
    colorScheme: ColorScheme = MaterialTheme.colorScheme,
): GenUiColorPalette = remember(colorScheme) {
    GenUiColorPalette.fromColorScheme(colorScheme)
}
