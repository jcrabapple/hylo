package app.pixelmark.hylo.core.designsystem.color

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.ktx.toColor
import com.materialkolor.ktx.toHct
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.min

/**
 * Three-tier HCT palette source (`D3`).
 */
sealed interface PaletteSource {
    /** Android 12+ (`API 31+`) system wallpaper dynamic color, falling back to [Signature] on API 29-30. */
    data object Dynamic : PaletteSource

    /** Static Hylo house Cobalt-Indigo HCT palette (`#4B5CC4`). */
    data object Signature : PaletteSource

    /** Per-agent HCT palette generated from the active agent's chosen seed color. */
    data class AgentSeed(val argb: Int) : PaletteSource {
        constructor(color: Color) : this(color.toArgb())

        val seedColor: Color
            get() = Color(argb)
    }
}

/**
 * Builds M3 Expressive [ColorScheme] instances across [PaletteSource] tiers with WCAG AA (`>= 4.5:1`),
 * light-container WCAG AAA (`>= 7.0:1`, HCT tone 30 on tone 90), and AMOLED Black guarantees (`D3`).
 */
object HyloPaletteEngine {
    private const val WCAG_AA_NORMAL: Double = 4.5
    private const val WCAG_AAA_CONTAINER: Double = 7.0
    internal const val MAX_COLOR_SCHEME_CACHE_ENTRIES: Int = 64

    private data class PaletteCacheKey(
        val seedArgb: Int,
        val darkTheme: Boolean,
        val amoledBlack: Boolean,
    )

    private val colorSchemeCacheLock = Any()
    private val colorSchemeCache = object : LinkedHashMap<PaletteCacheKey, ColorScheme>(
        MAX_COLOR_SCHEME_CACHE_ENTRIES,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<PaletteCacheKey, ColorScheme>?,
        ): Boolean = size > MAX_COLOR_SCHEME_CACHE_ENTRIES
    }

    internal val buildColorSchemeComputeCount: AtomicInteger = AtomicInteger(0)

    internal fun clearColorSchemeCacheForTesting() {
        synchronized(colorSchemeCacheLock) {
            colorSchemeCache.clear()
        }
        buildColorSchemeComputeCount.set(0)
    }

    fun buildColorScheme(
        seed: Color,
        darkTheme: Boolean,
        amoledBlack: Boolean = false,
    ): ColorScheme {
        val key = PaletteCacheKey(
            seedArgb = seed.toArgb(),
            darkTheme = darkTheme,
            amoledBlack = amoledBlack,
        )
        synchronized(colorSchemeCacheLock) {
            colorSchemeCache[key]
        }?.let { return it }

        val computed = computeColorScheme(
            seed = seed,
            darkTheme = darkTheme,
            amoledBlack = amoledBlack,
        )
        return synchronized(colorSchemeCacheLock) {
            colorSchemeCache[key] ?: computed.also { colorSchemeCache[key] = it }
        }
    }

    private fun computeColorScheme(
        seed: Color,
        darkTheme: Boolean,
        amoledBlack: Boolean,
    ): ColorScheme {
        buildColorSchemeComputeCount.incrementAndGet()
        val rawScheme = dynamicColorScheme(
            seedColor = seed,
            isDark = darkTheme,
            isAmoled = false,
            error = HyloColorTokens.PinnedErrorSeed,
            style = PaletteStyle.TonalSpot,
        )
        return enforceExpressiveContrastAndSurfaces(
            scheme = rawScheme,
            darkTheme = darkTheme,
            amoledBlack = amoledBlack,
        )
    }

    fun resolveColorScheme(
        paletteSource: PaletteSource,
        darkTheme: Boolean,
        amoledBlack: Boolean = false,
        context: Context? = null,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): ColorScheme {
        return when (paletteSource) {
            PaletteSource.Signature -> buildColorScheme(
                seed = HyloColorTokens.HyloSignatureSeed,
                darkTheme = darkTheme,
                amoledBlack = amoledBlack,
            )

            is PaletteSource.AgentSeed -> buildColorScheme(
                seed = paletteSource.seedColor,
                darkTheme = darkTheme,
                amoledBlack = amoledBlack,
            )

            PaletteSource.Dynamic -> {
                // `sdkInt` defaults to Build.VERSION.SDK_INT in production and is injectable for tests.
                if (context != null && sdkInt >= Build.VERSION_CODES.S) {
                    val dynamicBase = resolveDynamicBaseScheme(context = context, darkTheme = darkTheme)
                    enforceExpressiveContrastAndSurfaces(
                        scheme = dynamicBase,
                        darkTheme = darkTheme,
                        amoledBlack = amoledBlack,
                    )
                } else {
                    buildColorScheme(
                        seed = HyloColorTokens.HyloSignatureSeed,
                        darkTheme = darkTheme,
                        amoledBlack = amoledBlack,
                    )
                }
            }
        }
    }

    @Composable
    fun rememberHyloColorScheme(
        paletteSource: PaletteSource,
        darkTheme: Boolean,
        amoledBlack: Boolean = false,
    ): ColorScheme {
        val context = LocalContext.current
        return remember(paletteSource, darkTheme, amoledBlack, context) {
            resolveColorScheme(
                paletteSource = paletteSource,
                darkTheme = darkTheme,
                amoledBlack = amoledBlack,
                context = context,
            )
        }
    }

    @SuppressLint("NewApi")
    private fun resolveDynamicBaseScheme(context: Context, darkTheme: Boolean): ColorScheme =
        if (darkTheme) {
            dynamicDarkColorScheme(context)
        } else {
            dynamicLightColorScheme(context)
        }

    internal fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = foreground.luminance().toDouble()
        val l2 = background.luminance().toDouble()
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun enforceExpressiveContrastAndSurfaces(
        scheme: ColorScheme,
        darkTheme: Boolean,
        amoledBlack: Boolean,
    ): ColorScheme {
        return if (!darkTheme) {
            enforceLightExpressiveScheme(scheme)
        } else {
            enforceDarkExpressiveScheme(scheme, amoledBlack = amoledBlack)
        }
    }

    private fun enforceLightExpressiveScheme(scheme: ColorScheme): ColorScheme {
        // Light mode M3E invariant: container HCT tone >= 90, onContainer HCT tone <= 30, >= 7.0:1 AAA.
        val primaryContainer = clampHctTone(scheme.primaryContainer, minTone = 90.0, maxTone = 98.0)
        val onPrimaryContainer = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onPrimaryContainer, minTone = 0.0, maxTone = 30.0),
            backgrounds = listOf(primaryContainer),
            minRatio = WCAG_AAA_CONTAINER,
            preferDarkForeground = true,
        )

        val secondaryContainer = clampHctTone(scheme.secondaryContainer, minTone = 90.0, maxTone = 98.0)
        val onSecondaryContainer = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onSecondaryContainer, minTone = 0.0, maxTone = 30.0),
            backgrounds = listOf(secondaryContainer),
            minRatio = WCAG_AAA_CONTAINER,
            preferDarkForeground = true,
        )

        val tertiaryContainer = clampHctTone(scheme.tertiaryContainer, minTone = 90.0, maxTone = 98.0)
        val onTertiaryContainer = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onTertiaryContainer, minTone = 0.0, maxTone = 30.0),
            backgrounds = listOf(tertiaryContainer),
            minRatio = WCAG_AAA_CONTAINER,
            preferDarkForeground = true,
        )

        val errorContainer = clampHctTone(scheme.errorContainer, minTone = 90.0, maxTone = 98.0)
        val onErrorContainer = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onErrorContainer, minTone = 0.0, maxTone = 30.0),
            backgrounds = listOf(errorContainer),
            minRatio = WCAG_AAA_CONTAINER,
            preferDarkForeground = true,
        )

        val primary = clampHctTone(scheme.primary, minTone = 0.0, maxTone = 40.0)
        val onPrimary = ensureContrastAgainstAll(
            foreground = scheme.onPrimary,
            backgrounds = listOf(primary),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = false,
        )

        val secondary = clampHctTone(scheme.secondary, minTone = 0.0, maxTone = 40.0)
        val onSecondary = ensureContrastAgainstAll(
            foreground = scheme.onSecondary,
            backgrounds = listOf(secondary),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = false,
        )

        val tertiary = clampHctTone(scheme.tertiary, minTone = 0.0, maxTone = 40.0)
        val onTertiary = ensureContrastAgainstAll(
            foreground = scheme.onTertiary,
            backgrounds = listOf(tertiary),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = false,
        )

        val error = clampHctTone(scheme.error, minTone = 0.0, maxTone = 40.0)
        val onError = ensureContrastAgainstAll(
            foreground = scheme.onError,
            backgrounds = listOf(error),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = false,
        )

        val allSurfaces = listOf(
            scheme.surface,
            scheme.surfaceContainerLowest,
            scheme.surfaceContainerLow,
            scheme.surfaceContainer,
            scheme.surfaceContainerHigh,
            scheme.surfaceContainerHighest,
        )
        val onBackground = ensureContrastAgainstAll(
            foreground = scheme.onBackground,
            backgrounds = listOf(scheme.background),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = true,
        )
        val onSurface = ensureContrastAgainstAll(
            foreground = scheme.onSurface,
            backgrounds = allSurfaces,
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = true,
        )
        val onSurfaceVariant = ensureContrastAgainstAll(
            foreground = scheme.onSurfaceVariant,
            backgrounds = allSurfaces + scheme.surfaceVariant,
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = true,
        )

        return scheme.copy(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            error = error,
            onError = onError,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer,
            onBackground = onBackground,
            onSurface = onSurface,
            onSurfaceVariant = onSurfaceVariant,
        )
    }

    private fun enforceDarkExpressiveScheme(
        scheme: ColorScheme,
        amoledBlack: Boolean,
    ): ColorScheme {
        // Dark mode M3E invariant: container HCT tone <= 30, onContainer HCT tone >= 80, >= 4.5:1 AA.
        val primaryContainer = clampHctTone(scheme.primaryContainer, minTone = 12.0, maxTone = 30.0)
        val onPrimaryContainer = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onPrimaryContainer, minTone = 80.0, maxTone = 98.0),
            backgrounds = listOf(primaryContainer),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = false,
        )

        val secondaryContainer = clampHctTone(scheme.secondaryContainer, minTone = 12.0, maxTone = 30.0)
        val onSecondaryContainer = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onSecondaryContainer, minTone = 80.0, maxTone = 98.0),
            backgrounds = listOf(secondaryContainer),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = false,
        )

        val tertiaryContainer = clampHctTone(scheme.tertiaryContainer, minTone = 12.0, maxTone = 30.0)
        val onTertiaryContainer = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onTertiaryContainer, minTone = 80.0, maxTone = 98.0),
            backgrounds = listOf(tertiaryContainer),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = false,
        )

        val errorContainer = clampHctTone(scheme.errorContainer, minTone = 12.0, maxTone = 30.0)
        val onErrorContainer = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onErrorContainer, minTone = 80.0, maxTone = 98.0),
            backgrounds = listOf(errorContainer),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = false,
        )

        val primary = clampHctTone(scheme.primary, minTone = 75.0, maxTone = 95.0)
        val onPrimary = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onPrimary, minTone = 0.0, maxTone = 25.0),
            backgrounds = listOf(primary),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = true,
        )

        val secondary = clampHctTone(scheme.secondary, minTone = 75.0, maxTone = 95.0)
        val onSecondary = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onSecondary, minTone = 0.0, maxTone = 25.0),
            backgrounds = listOf(secondary),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = true,
        )

        val tertiary = clampHctTone(scheme.tertiary, minTone = 75.0, maxTone = 95.0)
        val onTertiary = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onTertiary, minTone = 0.0, maxTone = 25.0),
            backgrounds = listOf(tertiary),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = true,
        )

        val error = clampHctTone(scheme.error, minTone = 75.0, maxTone = 95.0)
        val onError = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onError, minTone = 0.0, maxTone = 25.0),
            backgrounds = listOf(error),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = true,
        )

        val background = if (amoledBlack) HyloColorTokens.AmoledBackground else clampHctTone(scheme.background, maxTone = 8.0)
        val surface = if (amoledBlack) HyloColorTokens.AmoledSurface else clampHctTone(scheme.surface, maxTone = 8.0)
        val surfaceContainerLowest = if (amoledBlack) {
            HyloColorTokens.AmoledSurfaceContainerLowest
        } else {
            clampHctTone(scheme.surfaceContainerLowest, maxTone = 6.0)
        }
        val surfaceContainerLow = if (amoledBlack) {
            HyloColorTokens.AmoledSurfaceContainerLow
        } else {
            clampHctTone(scheme.surfaceContainerLow, minTone = 9.0, maxTone = 12.0)
        }
        val surfaceContainer = if (amoledBlack) {
            HyloColorTokens.AmoledSurfaceContainer
        } else {
            clampHctTone(scheme.surfaceContainer, minTone = 11.0, maxTone = 14.0)
        }
        val surfaceContainerHigh = if (amoledBlack) {
            HyloColorTokens.AmoledSurfaceContainerHigh
        } else {
            clampHctTone(scheme.surfaceContainerHigh, minTone = 15.0, maxTone = 19.0)
        }
        val surfaceContainerHighest = if (amoledBlack) {
            HyloColorTokens.AmoledSurfaceContainerHighest
        } else {
            clampHctTone(scheme.surfaceContainerHighest, minTone = 20.0, maxTone = 24.0)
        }
        val surfaceVariant = clampHctTone(scheme.surfaceVariant, minTone = 20.0, maxTone = 30.0)
        val outlineVariant = if (amoledBlack) HyloColorTokens.AmoledOutlineVariant else scheme.outlineVariant

        val allSurfaces = listOf(
            surface,
            surfaceContainerLowest,
            surfaceContainerLow,
            surfaceContainer,
            surfaceContainerHigh,
            surfaceContainerHighest,
        )

        val onBackground = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onBackground, minTone = 85.0, maxTone = 98.0),
            backgrounds = listOf(background),
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = false,
        )
        val onSurface = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onSurface, minTone = 85.0, maxTone = 98.0),
            backgrounds = allSurfaces,
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = false,
        )
        val onSurfaceVariant = ensureContrastAgainstAll(
            foreground = clampHctTone(scheme.onSurfaceVariant, minTone = 75.0, maxTone = 95.0),
            backgrounds = allSurfaces + surfaceVariant,
            minRatio = WCAG_AA_NORMAL,
            preferDarkForeground = false,
        )

        return scheme.copy(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            error = error,
            onError = onError,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            outlineVariant = outlineVariant,
        )
    }

    private fun clampHctTone(
        color: Color,
        minTone: Double = 0.0,
        maxTone: Double = 100.0,
    ): Color {
        val hct = color.toHct()
        val clamped = hct.tone.coerceIn(minTone, maxTone)
        return if (clamped == hct.tone) {
            color
        } else {
            hct.withTone(clamped).toColor()
        }
    }

    private fun ensureContrastAgainstAll(
        foreground: Color,
        backgrounds: List<Color>,
        minRatio: Double,
        preferDarkForeground: Boolean,
    ): Color {
        if (backgrounds.all { bg -> contrastRatio(foreground, bg) >= minRatio }) {
            return foreground
        }
        val baseHct = foreground.toHct()
        var currentTone = baseHct.tone
        val step = if (preferDarkForeground) -1.0 else 1.0

        repeat(101) {
            currentTone = (currentTone + step).coerceIn(0.0, 100.0)
            val candidate = baseHct.withTone(currentTone).toColor()
            if (backgrounds.all { bg -> contrastRatio(candidate, bg) >= minRatio }) {
                return candidate
            }
            if (currentTone == 0.0 || currentTone == 100.0) {
                return@repeat
            }
        }

        val extreme = if (preferDarkForeground) Color.Black else Color.White
        if (backgrounds.all { bg -> contrastRatio(extreme, bg) >= minRatio }) {
            return extreme
        }
        val opposite = if (preferDarkForeground) Color.White else Color.Black
        return if (
            backgrounds.minOf { bg -> contrastRatio(opposite, bg) } >
            backgrounds.minOf { bg -> contrastRatio(extreme, bg) }
        ) {
            opposite
        } else {
            extreme
        }
    }
}
