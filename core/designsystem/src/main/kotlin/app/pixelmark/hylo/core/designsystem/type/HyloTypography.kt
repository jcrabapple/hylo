package app.pixelmark.hylo.core.designsystem.type

import android.content.res.AssetManager
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.pixelmark.hylo.core.designsystem.R

/**
 * Bundled `JetBrains Mono` monospace family (`400` Regular, `500` Medium) for technical strings:
 * gateway URLs, ports, latency badges, HTTP/WS codes, and `@profile` slugs (`D4`).
 */
val HyloMonoFontFamily: FontFamily = FontFamily(
    Font(resId = R.font.jetbrains_mono_regular, weight = FontWeight.Normal),
    Font(resId = R.font.jetbrains_mono_medium, weight = FontWeight.Medium),
)

/**
 * 30-style M3 Expressive variable typography system (`15` baseline + `15` `*Emphasized` twins)
 * backed by bundled `GoogleSansFlex.ttf` (`wght`, `wdth`, `ROND` axes + `"ss02, dlig"` OpenType
 * features) with zero layout-metric drift (`D4`, `docs/creative/DIRECTION-wave1-m3e.md`).
 */
object HyloTypography {
    const val GOOGLE_SANS_FLEX_ASSET_PATH: String = "fonts/GoogleSansFlex.ttf"
    const val CRAFT_FONT_FEATURE_SETTINGS: String = "ss02, dlig"

    private const val BASE_WIDTH: Float = 100f
    private const val BASE_ROUNDNESS: Float = 0f

    private const val HERO_EMPHASIZED_WEIGHT: Int = 800
    private const val HERO_EMPHASIZED_WIDTH: Float = 125f
    private const val HERO_EMPHASIZED_ROUNDNESS: Float = 80f

    private const val UI_TITLE_LABEL_EMPHASIZED_WEIGHT: Int = 700
    private const val UI_BODY_EMPHASIZED_WEIGHT: Int = 650
    private const val UI_EMPHASIZED_WIDTH: Float = 100f
    private const val UI_EMPHASIZED_ROUNDNESS: Float = 35f

    /** Fallback 30-style scale when an Android [AssetManager] is unavailable. */
    val Default: Typography by lazy { create(assetManager = null) }

    @Composable
    fun rememberTypography(): Typography {
        val assetManager = LocalContext.current.assets
        return remember(assetManager) {
            create(assetManager)
        }
    }

    fun variationSettings(
        weight: Int,
        width: Float,
        roundness: Float,
    ): FontVariation.Settings = FontVariation.Settings(
        FontVariation.weight(weight),
        FontVariation.width(width),
        FontVariation.Setting("ROND", roundness),
    )

    fun create(assetManager: AssetManager? = null): Typography {
        val baseFamily = googleSansFlexMultiWeightFamily(
            assetManager = assetManager,
            weights = listOf(400, 500, 600, 700),
            width = BASE_WIDTH,
            roundness = BASE_ROUNDNESS,
        )
        val heroEmphasizedFamily = googleSansFlexFamily(
            assetManager = assetManager,
            weight = HERO_EMPHASIZED_WEIGHT,
            width = HERO_EMPHASIZED_WIDTH,
            roundness = HERO_EMPHASIZED_ROUNDNESS,
        )
        val uiTitleLabelEmphasizedFamily = googleSansFlexFamily(
            assetManager = assetManager,
            weight = UI_TITLE_LABEL_EMPHASIZED_WEIGHT,
            width = UI_EMPHASIZED_WIDTH,
            roundness = UI_EMPHASIZED_ROUNDNESS,
        )
        val uiBodyEmphasizedFamily = googleSansFlexFamily(
            assetManager = assetManager,
            weight = UI_BODY_EMPHASIZED_WEIGHT,
            width = UI_EMPHASIZED_WIDTH,
            roundness = UI_EMPHASIZED_ROUNDNESS,
        )

        val heroWeight = FontWeight(HERO_EMPHASIZED_WEIGHT)
        val uiTitleLabelWeight = FontWeight(UI_TITLE_LABEL_EMPHASIZED_WEIGHT)
        val uiBodyWeight = FontWeight(UI_BODY_EMPHASIZED_WEIGHT)

        // 15 baseline M3 styles
        val displayLarge = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 57.sp,
            lineHeight = 64.sp,
            letterSpacing = (-0.25).sp,
            fontFeatureSettings = CRAFT_FONT_FEATURE_SETTINGS,
        )
        val displayMedium = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 45.sp,
            lineHeight = 52.sp,
            letterSpacing = 0.sp,
            fontFeatureSettings = CRAFT_FONT_FEATURE_SETTINGS,
        )
        val displaySmall = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 36.sp,
            lineHeight = 44.sp,
            letterSpacing = 0.sp,
            fontFeatureSettings = CRAFT_FONT_FEATURE_SETTINGS,
        )

        val headlineLarge = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 32.sp,
            lineHeight = 40.sp,
            letterSpacing = 0.sp,
            fontFeatureSettings = CRAFT_FONT_FEATURE_SETTINGS,
        )
        val headlineMedium = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 28.sp,
            lineHeight = 36.sp,
            letterSpacing = 0.sp,
            fontFeatureSettings = CRAFT_FONT_FEATURE_SETTINGS,
        )
        val headlineSmall = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 24.sp,
            lineHeight = 32.sp,
            letterSpacing = 0.sp,
            fontFeatureSettings = CRAFT_FONT_FEATURE_SETTINGS,
        )

        val titleLarge = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            letterSpacing = 0.sp,
            fontFeatureSettings = CRAFT_FONT_FEATURE_SETTINGS,
        )
        val titleMedium = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.15.sp,
            fontFeatureSettings = CRAFT_FONT_FEATURE_SETTINGS,
        )
        val titleSmall = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.1.sp,
            fontFeatureSettings = CRAFT_FONT_FEATURE_SETTINGS,
        )

        val bodyLarge = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.5.sp,
        )
        val bodyMedium = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.25.sp,
        )
        val bodySmall = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.4.sp,
        )

        val labelLarge = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            letterSpacing = 0.1.sp,
        )
        val labelMedium = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.5.sp,
        )
        val labelSmall = TextStyle(
            fontFamily = baseFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.5.sp,
        )

        // 15 *Emphasized twins (identical fontSize, lineHeight, letterSpacing -> zero layout shift)
        return Typography(
            displayLarge = displayLarge,
            displayMedium = displayMedium,
            displaySmall = displaySmall,
            headlineLarge = headlineLarge,
            headlineMedium = headlineMedium,
            headlineSmall = headlineSmall,
            titleLarge = titleLarge,
            titleMedium = titleMedium,
            titleSmall = titleSmall,
            bodyLarge = bodyLarge,
            bodyMedium = bodyMedium,
            bodySmall = bodySmall,
            labelLarge = labelLarge,
            labelMedium = labelMedium,
            labelSmall = labelSmall,
            displayLargeEmphasized = displayLarge.copy(
                fontFamily = heroEmphasizedFamily,
                fontWeight = heroWeight,
            ),
            displayMediumEmphasized = displayMedium.copy(
                fontFamily = heroEmphasizedFamily,
                fontWeight = heroWeight,
            ),
            displaySmallEmphasized = displaySmall.copy(
                fontFamily = heroEmphasizedFamily,
                fontWeight = heroWeight,
            ),
            headlineLargeEmphasized = headlineLarge.copy(
                fontFamily = heroEmphasizedFamily,
                fontWeight = heroWeight,
            ),
            headlineMediumEmphasized = headlineMedium.copy(
                fontFamily = heroEmphasizedFamily,
                fontWeight = heroWeight,
            ),
            headlineSmallEmphasized = headlineSmall.copy(
                fontFamily = heroEmphasizedFamily,
                fontWeight = heroWeight,
            ),
            titleLargeEmphasized = titleLarge.copy(
                fontFamily = uiTitleLabelEmphasizedFamily,
                fontWeight = uiTitleLabelWeight,
            ),
            titleMediumEmphasized = titleMedium.copy(
                fontFamily = uiTitleLabelEmphasizedFamily,
                fontWeight = uiTitleLabelWeight,
            ),
            titleSmallEmphasized = titleSmall.copy(
                fontFamily = uiTitleLabelEmphasizedFamily,
                fontWeight = uiTitleLabelWeight,
            ),
            bodyLargeEmphasized = bodyLarge.copy(
                fontFamily = uiBodyEmphasizedFamily,
                fontWeight = uiBodyWeight,
            ),
            bodyMediumEmphasized = bodyMedium.copy(
                fontFamily = uiBodyEmphasizedFamily,
                fontWeight = uiBodyWeight,
            ),
            bodySmallEmphasized = bodySmall.copy(
                fontFamily = uiBodyEmphasizedFamily,
                fontWeight = uiBodyWeight,
            ),
            labelLargeEmphasized = labelLarge.copy(
                fontFamily = uiTitleLabelEmphasizedFamily,
                fontWeight = uiTitleLabelWeight,
            ),
            labelMediumEmphasized = labelMedium.copy(
                fontFamily = uiTitleLabelEmphasizedFamily,
                fontWeight = uiTitleLabelWeight,
            ),
            labelSmallEmphasized = labelSmall.copy(
                fontFamily = uiTitleLabelEmphasizedFamily,
                fontWeight = uiTitleLabelWeight,
            ),
        )
    }

    private fun googleSansFlexMultiWeightFamily(
        assetManager: AssetManager?,
        weights: List<Int>,
        width: Float,
        roundness: Float,
    ): FontFamily {
        if (assetManager == null) {
            return FontFamily.SansSerif
        }
        return FontFamily(
            weights.map { weight ->
                Font(
                    path = GOOGLE_SANS_FLEX_ASSET_PATH,
                    assetManager = assetManager,
                    weight = FontWeight(weight),
                    variationSettings = variationSettings(
                        weight = weight,
                        width = width,
                        roundness = roundness,
                    ),
                )
            },
        )
    }

    private fun googleSansFlexFamily(
        assetManager: AssetManager?,
        weight: Int,
        width: Float,
        roundness: Float,
    ): FontFamily {
        if (assetManager == null) {
            return FontFamily.SansSerif
        }
        return FontFamily(
            Font(
                path = GOOGLE_SANS_FLEX_ASSET_PATH,
                assetManager = assetManager,
                weight = FontWeight(weight),
                variationSettings = variationSettings(
                    weight = weight,
                    width = width,
                    roundness = roundness,
                ),
            ),
        )
    }
}
