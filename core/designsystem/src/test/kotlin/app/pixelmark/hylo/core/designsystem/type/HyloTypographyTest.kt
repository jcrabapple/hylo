package app.pixelmark.hylo.core.designsystem.type

import android.content.Context
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.shape.HyloShapes
import app.pixelmark.hylo.core.designsystem.shape.full

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HyloTypographyTest {

    private data class StylePair(
        val name: String,
        val base: TextStyle,
        val emphasized: TextStyle,
        val expectedEmphasizedWeight: Int,
        val expectedEmphasizedWidth: Float,
        val expectedEmphasizedRoundness: Float,
        val expectsCraftFeatures: Boolean,
    )

    @Test
    fun allFifteenBaseAndEmphasizedPairs_preserveExactFontSizeLineHeightAndTracking() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val typography = HyloTypography.create(context.assets)

        val pairs = listOf(
            StylePair("displayLarge", typography.displayLarge, typography.displayLargeEmphasized, 800, 125f, 80f, true),
            StylePair("displayMedium", typography.displayMedium, typography.displayMediumEmphasized, 800, 125f, 80f, true),
            StylePair("displaySmall", typography.displaySmall, typography.displaySmallEmphasized, 800, 125f, 80f, true),
            StylePair("headlineLarge", typography.headlineLarge, typography.headlineLargeEmphasized, 800, 125f, 80f, true),
            StylePair("headlineMedium", typography.headlineMedium, typography.headlineMediumEmphasized, 800, 125f, 80f, true),
            StylePair("headlineSmall", typography.headlineSmall, typography.headlineSmallEmphasized, 800, 125f, 80f, true),
            StylePair("titleLarge", typography.titleLarge, typography.titleLargeEmphasized, 700, 100f, 35f, true),
            StylePair("titleMedium", typography.titleMedium, typography.titleMediumEmphasized, 700, 100f, 35f, true),
            StylePair("titleSmall", typography.titleSmall, typography.titleSmallEmphasized, 700, 100f, 35f, true),
            StylePair("bodyLarge", typography.bodyLarge, typography.bodyLargeEmphasized, 650, 100f, 35f, false),
            StylePair("bodyMedium", typography.bodyMedium, typography.bodyMediumEmphasized, 650, 100f, 35f, false),
            StylePair("bodySmall", typography.bodySmall, typography.bodySmallEmphasized, 650, 100f, 35f, false),
            StylePair("labelLarge", typography.labelLarge, typography.labelLargeEmphasized, 700, 100f, 35f, false),
            StylePair("labelMedium", typography.labelMedium, typography.labelMediumEmphasized, 700, 100f, 35f, false),
            StylePair("labelSmall", typography.labelSmall, typography.labelSmallEmphasized, 700, 100f, 35f, false),
        )

        assertEquals(15, pairs.size)

        for (pair in pairs) {
            assertEquals("${pair.name} fontSize drift", pair.base.fontSize, pair.emphasized.fontSize)
            assertEquals("${pair.name} lineHeight drift", pair.base.lineHeight, pair.emphasized.lineHeight)
            assertEquals("${pair.name} letterSpacing drift", pair.base.letterSpacing, pair.emphasized.letterSpacing)

            val baseWeight = pair.base.fontWeight
            val emphasizedWeight = pair.emphasized.fontWeight
            assertNotNull("${pair.name} base fontWeight missing", baseWeight)
            assertNotNull("${pair.name} emphasized fontWeight missing", emphasizedWeight)
            assertTrue(
                "${pair.name} emphasized weight (${emphasizedWeight!!.weight}) must exceed base (${baseWeight!!.weight})",
                emphasizedWeight.weight > baseWeight.weight,
            )
            assertEquals(
                "${pair.name} emphasized weight mismatch",
                pair.expectedEmphasizedWeight,
                emphasizedWeight.weight,
            )

            if (pair.expectsCraftFeatures) {
                assertEquals("ss02, dlig", pair.base.fontFeatureSettings)
                assertEquals("ss02, dlig", pair.emphasized.fontFeatureSettings)
            }

            assertVariationAxes(
                label = "${pair.name} base",
                style = pair.base,
                expectedWeight = baseWeight.weight,
                expectedWidth = 100f,
                expectedRoundness = 0f,
            )
            assertVariationAxes(
                label = "${pair.name} emphasized",
                style = pair.emphasized,
                expectedWeight = pair.expectedEmphasizedWeight,
                expectedWidth = pair.expectedEmphasizedWidth,
                expectedRoundness = pair.expectedEmphasizedRoundness,
            )
        }
    }

    @Test
    fun bundledGoogleSansFlexAndJetBrainsMonoFonts_arePresentAndConfigured() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = context.assets.open(HyloTypography.GOOGLE_SANS_FLEX_ASSET_PATH).use { it.readBytes() }
        assertTrue("Expected bundled GoogleSansFlex.ttf > 1MB, was ${bytes.size}", bytes.size > 1_000_000)

        val googleOfl = context.assets.open("fonts/OFL-GoogleSansFlex.txt").bufferedReader(Charsets.UTF_8).use {
            it.readText()
        }
        assertTrue(googleOfl.contains("Copyright 2015 Google LLC"))
        assertTrue(googleOfl.contains("SIL OPEN FONT LICENSE Version 1.1"))

        val jetBrainsOfl = context.assets.open("fonts/OFL-JetBrainsMono.txt").bufferedReader(Charsets.UTF_8).use {
            it.readText()
        }
        assertTrue(jetBrainsOfl.contains("JetBrains Mono Project Authors"))
        assertTrue(jetBrainsOfl.contains("SIL OPEN FONT LICENSE Version 1.1"))

        val monoFamily = HyloMonoFontFamily as FontListFontFamily
        val weights = monoFamily.fonts.filterIsInstance<ResourceFont>().map { it.weight }.toSet()
        assertEquals(setOf(FontWeight.Normal, FontWeight.Medium), weights)
    }

    @Test
    fun nineStepExpressiveShapeScale_matchesAtelierSwitchboardRadii() {
        assertEquals(RoundedCornerShape(4.dp), HyloShapes.extraSmall)
        assertEquals(RoundedCornerShape(8.dp), HyloShapes.small)
        assertEquals(RoundedCornerShape(12.dp), HyloShapes.medium)
        assertEquals(RoundedCornerShape(16.dp), HyloShapes.large)
        assertEquals(RoundedCornerShape(20.dp), HyloShapes.largeIncreased)
        assertEquals(RoundedCornerShape(28.dp), HyloShapes.extraLarge)
        assertEquals(RoundedCornerShape(32.dp), HyloShapes.extraLargeIncreased)
        assertEquals(RoundedCornerShape(48.dp), HyloShapes.extraExtraLarge)
        assertEquals(CircleShape, HyloShapes.full)
        assertEquals(16.dp, HyloShapeTokens.nestedCornerRadius(outerRadius = 32.dp, padding = 16.dp))
        assertEquals(4.dp, HyloShapeTokens.nestedCornerRadius(outerRadius = 12.dp, padding = 16.dp))
    }

    private fun assertVariationAxes(
        label: String,
        style: TextStyle,
        expectedWeight: Int,
        expectedWidth: Float,
        expectedRoundness: Float,
    ) {
        val family = style.fontFamily as? FontListFontFamily
        assertNotNull("$label must use FontListFontFamily backed by GoogleSansFlex.ttf", family)
        val fonts = family!!.fonts
        val androidFont = if (label.endsWith("emphasized")) {
            fonts.single() as AndroidFont
        } else {
            val weights = fonts.map { it.weight.weight }.toSet()
            assertEquals("$label must register 400..700 variable weights", setOf(400, 500, 600, 700), weights)
            fonts.first { it.weight.weight == expectedWeight } as AndroidFont
        }
        val settingsByAxis = androidFont.variationSettings.settings.associate { it.axisName to it.toVariationValue(null) }
        assertEquals("$label wght axis", expectedWeight.toFloat(), settingsByAxis["wght"] ?: -1f, 0.01f)
        assertEquals("$label wdth axis", expectedWidth, settingsByAxis["wdth"] ?: -1f, 0.01f)
        assertEquals("$label ROND axis", expectedRoundness, settingsByAxis["ROND"] ?: -1f, 0.01f)
    }
}
