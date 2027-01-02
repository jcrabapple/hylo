package app.pixelmark.hylo.core.designsystem.color

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.materialkolor.hct.Hct
import com.materialkolor.ktx.toColor
import com.materialkolor.ktx.toHct
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Material 3 Expressive theme-matched syntax highlighting palette (`core/designsystem`).
 *
 * Derives every token hue harmonically from [ColorScheme.primary] (and [ColorScheme.tertiary]
 * when sufficiently separated from primary) in HCT space, then steps each token's HCT tone until
 * WCAG contrast targets are guaranteed against [background] (`surfaceContainerLow`) and all inline
 * code backdrop combinations across Light, Dark, AMOLED, all 8 Agent Seeds, Signature, and Dynamic
 * Wallpaper palettes.
 */
@Immutable
data class HyloSyntaxPalette(
    val background: Color,
    val plain: Color,
    val keyword: Color,
    val string: Color,
    val type: Color,
    val function: Color,
    val number: Color,
    val annotation: Color,
    val comment: Color,
    val punctuation: Color,
    val diffAdded: Color,
    val diffRemoved: Color,
    val inlineCodeBackground: Color,
    val inlineCodeInk: Color,
) {
    companion object {
        private const val MIN_PRIMARY_TOKEN_CONTRAST: Double = 5.0
        private const val MIN_ANNOTATION_CONTRAST: Double = 4.8
        private const val MIN_SECONDARY_CONTRAST: Double = 4.5
        private const val MIN_TERTIARY_HUE_SEPARATION_DEG: Double = 32.0
        internal const val MAX_CACHE_ENTRIES: Int = 64

        private data class SyntaxPaletteCacheKey(
            val surface: Color,
            val surfaceContainerLow: Color,
            val surfaceContainer: Color,
            val onSurface: Color,
            val onSurfaceVariant: Color,
            val primary: Color,
            val primaryContainer: Color,
            val tertiary: Color,
            val error: Color,
        )

        private val cacheLock = Any()
        private val paletteCache = object : LinkedHashMap<SyntaxPaletteCacheKey, HyloSyntaxPalette>(
            MAX_CACHE_ENTRIES,
            0.75f,
            true,
        ) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<SyntaxPaletteCacheKey, HyloSyntaxPalette>?,
            ): Boolean = size > MAX_CACHE_ENTRIES
        }

        internal val fromColorSchemeComputeCount: AtomicInteger = AtomicInteger(0)

        internal fun clearCacheForTesting() {
            synchronized(cacheLock) {
                paletteCache.clear()
            }
            fromColorSchemeComputeCount.set(0)
        }

        fun fromColorScheme(colorScheme: ColorScheme): HyloSyntaxPalette {
            val key = SyntaxPaletteCacheKey(
                surface = colorScheme.surface,
                surfaceContainerLow = colorScheme.surfaceContainerLow,
                surfaceContainer = colorScheme.surfaceContainer,
                onSurface = colorScheme.onSurface,
                onSurfaceVariant = colorScheme.onSurfaceVariant,
                primary = colorScheme.primary,
                primaryContainer = colorScheme.primaryContainer,
                tertiary = colorScheme.tertiary,
                error = colorScheme.error,
            )
            synchronized(cacheLock) {
                paletteCache[key]
            }?.let { return it }

            val computed = computeFromColorScheme(colorScheme)
            return synchronized(cacheLock) {
                paletteCache[key] ?: computed.also { paletteCache[key] = it }
            }
        }

        private fun computeFromColorScheme(colorScheme: ColorScheme): HyloSyntaxPalette {
            fromColorSchemeComputeCount.incrementAndGet()
            val isDark = colorScheme.surface.luminance() < 0.5f
            val background = colorScheme.surfaceContainerLow
            val plain = colorScheme.onSurface
            val primaryHct = colorScheme.primary.toHct()
            val tertiaryHct = colorScheme.tertiary.toHct()
            val preferDarkForeground = !isDark

            val keywordHue = normalizeHue(primaryHct.hue)
            val stringHue = if (hueDistance(tertiaryHct.hue, primaryHct.hue) >= MIN_TERTIARY_HUE_SEPARATION_DEG) {
                normalizeHue(tertiaryHct.hue)
            } else {
                normalizeHue(primaryHct.hue + 60.0)
            }
            val annotationHue = normalizeHue(primaryHct.hue + 105.0)
            val functionHue = normalizeHue(primaryHct.hue + 155.0)
            val numberHue = normalizeHue(primaryHct.hue + 220.0)
            val typeHue = normalizeHue(primaryHct.hue + 300.0)

            val keyword = solveTokenColor(
                hue = keywordHue,
                chroma = if (isDark) 46.0 else 48.0,
                initialTone = if (isDark) 82.0 else 36.0,
                backgrounds = listOf(background),
                minRatio = MIN_PRIMARY_TOKEN_CONTRAST,
                preferDarkForeground = preferDarkForeground,
            )
            val string = solveTokenColor(
                hue = stringHue,
                chroma = if (isDark) 42.0 else 46.0,
                initialTone = if (isDark) 80.0 else 34.0,
                backgrounds = listOf(background),
                minRatio = MIN_PRIMARY_TOKEN_CONTRAST,
                preferDarkForeground = preferDarkForeground,
            )
            val type = solveTokenColor(
                hue = typeHue,
                chroma = if (isDark) 40.0 else 44.0,
                initialTone = if (isDark) 83.0 else 37.0,
                backgrounds = listOf(background),
                minRatio = MIN_PRIMARY_TOKEN_CONTRAST,
                preferDarkForeground = preferDarkForeground,
            )
            val function = solveTokenColor(
                hue = functionHue,
                chroma = if (isDark) 42.0 else 46.0,
                initialTone = if (isDark) 81.0 else 35.0,
                backgrounds = listOf(background),
                minRatio = MIN_PRIMARY_TOKEN_CONTRAST,
                preferDarkForeground = preferDarkForeground,
            )
            val number = solveTokenColor(
                hue = numberHue,
                chroma = if (isDark) 44.0 else 46.0,
                initialTone = if (isDark) 82.0 else 36.0,
                backgrounds = listOf(background),
                minRatio = MIN_PRIMARY_TOKEN_CONTRAST,
                preferDarkForeground = preferDarkForeground,
            )
            val annotation = solveTokenColor(
                hue = annotationHue,
                chroma = if (isDark) 42.0 else 46.0,
                initialTone = if (isDark) 80.0 else 36.0,
                backgrounds = listOf(background),
                minRatio = MIN_ANNOTATION_CONTRAST,
                preferDarkForeground = preferDarkForeground,
            )
            val comment = solveTokenColor(
                hue = keywordHue,
                chroma = 10.0,
                initialTone = if (isDark) 64.0 else 46.0,
                backgrounds = listOf(background),
                minRatio = MIN_SECONDARY_CONTRAST,
                preferDarkForeground = preferDarkForeground,
            )
            val punctuation = ensureContrastAgainstAll(
                foreground = colorScheme.onSurfaceVariant,
                backgrounds = listOf(background),
                minRatio = MIN_SECONDARY_CONTRAST,
                preferDarkForeground = preferDarkForeground,
            )
            val diffAdded = solveTokenColor(
                hue = 148.0,
                chroma = if (isDark) 46.0 else 48.0,
                initialTone = if (isDark) 80.0 else 34.0,
                backgrounds = listOf(background),
                minRatio = MIN_PRIMARY_TOKEN_CONTRAST,
                preferDarkForeground = preferDarkForeground,
            )
            val diffRemoved = ensureContrastAgainstAll(
                foreground = colorScheme.error,
                backgrounds = listOf(background),
                minRatio = MIN_PRIMARY_TOKEN_CONTRAST,
                preferDarkForeground = preferDarkForeground,
            )

            val inlineCodeBackground = colorScheme.primaryContainer.copy(
                alpha = if (isDark) 0.42f else 0.55f,
            )
            val inlineCodeInk = solveTokenColor(
                hue = keywordHue,
                chroma = if (isDark) 44.0 else 48.0,
                initialTone = if (isDark) 84.0 else 34.0,
                backgrounds = listOf(
                    colorScheme.surface,
                    colorScheme.surfaceContainer,
                    inlineCodeBackground.compositeOver(colorScheme.surface),
                    inlineCodeBackground.compositeOver(colorScheme.surfaceContainer),
                ),
                minRatio = MIN_PRIMARY_TOKEN_CONTRAST,
                preferDarkForeground = preferDarkForeground,
            )

            return HyloSyntaxPalette(
                background = background,
                plain = plain,
                keyword = keyword,
                string = string,
                type = type,
                function = function,
                number = number,
                annotation = annotation,
                comment = comment,
                punctuation = punctuation,
                diffAdded = diffAdded,
                diffRemoved = diffRemoved,
                inlineCodeBackground = inlineCodeBackground,
                inlineCodeInk = inlineCodeInk,
            )
        }

        private fun normalizeHue(hue: Double): Double = ((hue % 360.0) + 360.0) % 360.0

        private fun hueDistance(a: Double, b: Double): Double {
            val diff = abs(normalizeHue(a) - normalizeHue(b))
            return minOf(diff, 360.0 - diff)
        }

        private fun solveTokenColor(
            hue: Double,
            chroma: Double,
            initialTone: Double,
            backgrounds: List<Color>,
            minRatio: Double,
            preferDarkForeground: Boolean,
        ): Color {
            val base = Hct.from(normalizeHue(hue), chroma, initialTone.coerceIn(0.0, 100.0)).toColor()
            return ensureContrastAgainstAll(
                foreground = base,
                backgrounds = backgrounds,
                minRatio = minRatio,
                preferDarkForeground = preferDarkForeground,
            )
        }

        private fun ensureContrastAgainstAll(
            foreground: Color,
            backgrounds: List<Color>,
            minRatio: Double,
            preferDarkForeground: Boolean,
        ): Color {
            if (backgrounds.all { bg -> HyloPaletteEngine.contrastRatio(foreground, bg) >= minRatio }) {
                return foreground
            }
            val baseHct = foreground.toHct()
            var currentTone = baseHct.tone
            val step = if (preferDarkForeground) -1.0 else 1.0

            repeat(101) {
                currentTone = (currentTone + step).coerceIn(0.0, 100.0)
                val candidate = baseHct.withTone(currentTone).toColor()
                if (backgrounds.all { bg -> HyloPaletteEngine.contrastRatio(candidate, bg) >= minRatio }) {
                    return candidate
                }
                if (currentTone == 0.0 || currentTone == 100.0) {
                    return@repeat
                }
            }

            val extreme = if (preferDarkForeground) Color.Black else Color.White
            if (backgrounds.all { bg -> HyloPaletteEngine.contrastRatio(extreme, bg) >= minRatio }) {
                return extreme
            }
            val opposite = if (preferDarkForeground) Color.White else Color.Black
            return if (
                backgrounds.minOf { bg -> HyloPaletteEngine.contrastRatio(opposite, bg) } >
                backgrounds.minOf { bg -> HyloPaletteEngine.contrastRatio(extreme, bg) }
            ) {
                opposite
            } else {
                extreme
            }
        }
    }
}

/**
 * CompositionLocal propagating the theme's [HyloSyntaxPalette] down the tree so markdown blocks
 * and code cards share a single syntax palette per target theme without recomputing contrast loops.
 */
val LocalHyloSyntaxPalette: ProvidableCompositionLocal<HyloSyntaxPalette> = compositionLocalOf {
    HyloSyntaxPalette.fromColorScheme(
        HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.HyloSignatureSeed,
            darkTheme = false,
        ),
    )
}

@Composable
fun rememberHyloSyntaxPalette(
    colorScheme: ColorScheme = MaterialTheme.colorScheme,
): HyloSyntaxPalette = remember(colorScheme) {
    HyloSyntaxPalette.fromColorScheme(colorScheme)
}
