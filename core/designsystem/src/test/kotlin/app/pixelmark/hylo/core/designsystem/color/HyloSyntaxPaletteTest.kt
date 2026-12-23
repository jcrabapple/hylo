package app.pixelmark.hylo.core.designsystem.color

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HyloSyntaxPaletteTest {

    private val allSeeds: List<Pair<String, Color>> = listOf(
        "Signature" to HyloColorTokens.HyloSignatureSeed,
        "IrisRelay" to HyloColorTokens.IrisRelay,
        "CopperSpark" to HyloColorTokens.CopperSpark,
        "OchreSignal" to HyloColorTokens.OchreSignal,
        "MossStudio" to HyloColorTokens.MossStudio,
        "JadeCanopy" to HyloColorTokens.JadeCanopy,
        "PetrolTeal" to HyloColorTokens.PetrolTeal,
        "PlumEditorial" to HyloColorTokens.PlumEditorial,
        "SlateDaemon" to HyloColorTokens.SlateDaemon,
    )

    @Test
    fun allSeedsAndSurfaceModes_meetWcagContrastTargets() {
        val modes = listOf(
            Triple("light", false, false),
            Triple("dark", true, false),
            Triple("amoled", true, true),
        )

        for ((seedName, seedColor) in allSeeds) {
            for ((modeName, isDark, isAmoled) in modes) {
                val scheme = HyloPaletteEngine.buildColorScheme(
                    seed = seedColor,
                    darkTheme = isDark,
                    amoledBlack = isAmoled,
                )
                val palette = HyloSyntaxPalette.fromColorScheme(scheme)
                val label = "$seedName/$modeName"

                val primaryTokens = listOf(
                    "keyword" to palette.keyword,
                    "string" to palette.string,
                    "type" to palette.type,
                    "function" to palette.function,
                    "number" to palette.number,
                    "diffAdded" to palette.diffAdded,
                    "diffRemoved" to palette.diffRemoved,
                )
                for ((tokenName, color) in primaryTokens) {
                    val ratio = HyloPaletteEngine.contrastRatio(color, palette.background)
                    assertTrue(
                        "$label $tokenName contrast vs background was $ratio (expected >= 5.0)",
                        ratio >= 5.0,
                    )
                }

                val annotationRatio = HyloPaletteEngine.contrastRatio(palette.annotation, palette.background)
                assertTrue(
                    "$label annotation contrast vs background was $annotationRatio (expected >= 4.8)",
                    annotationRatio >= 4.8,
                )

                val commentRatio = HyloPaletteEngine.contrastRatio(palette.comment, palette.background)
                assertTrue(
                    "$label comment contrast vs background was $commentRatio (expected >= 4.5)",
                    commentRatio >= 4.5,
                )

                val punctuationRatio = HyloPaletteEngine.contrastRatio(palette.punctuation, palette.background)
                assertTrue(
                    "$label punctuation contrast vs background was $punctuationRatio (expected >= 4.5)",
                    punctuationRatio >= 4.5,
                )

                val inlineBackdrops = listOf(
                    "surface" to scheme.surface,
                    "surfaceContainer" to scheme.surfaceContainer,
                    "inlineBgOverSurface" to palette.inlineCodeBackground.compositeOver(scheme.surface),
                    "inlineBgOverSurfaceContainer" to palette.inlineCodeBackground.compositeOver(scheme.surfaceContainer),
                )
                for ((bgName, bg) in inlineBackdrops) {
                    val ratio = HyloPaletteEngine.contrastRatio(palette.inlineCodeInk, bg)
                    assertTrue(
                        "$label inlineCodeInk contrast vs $bgName was $ratio (expected >= 5.0)",
                        ratio >= 5.0,
                    )
                }
            }
        }
    }

    @Test
    fun distinctAgentSeeds_produceDistinctKeywordAndInlineCodeColors() {
        val iris = HyloSyntaxPalette.fromColorScheme(
            HyloPaletteEngine.buildColorScheme(HyloColorTokens.IrisRelay, darkTheme = true),
        )
        val copper = HyloSyntaxPalette.fromColorScheme(
            HyloPaletteEngine.buildColorScheme(HyloColorTokens.CopperSpark, darkTheme = true),
        )
        val jade = HyloSyntaxPalette.fromColorScheme(
            HyloPaletteEngine.buildColorScheme(HyloColorTokens.JadeCanopy, darkTheme = true),
        )

        assertNotEquals(iris.keyword, copper.keyword)
        assertNotEquals(iris.keyword, jade.keyword)
        assertNotEquals(copper.keyword, jade.keyword)

        assertNotEquals(iris.inlineCodeInk, copper.inlineCodeInk)
        assertNotEquals(iris.inlineCodeInk, jade.inlineCodeInk)
        assertNotEquals(copper.inlineCodeInk, jade.inlineCodeInk)
    }
}
