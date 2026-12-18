package app.pixelmark.hylo.core.designsystem.color

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.max
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HyloPaletteContrastTest {

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = fg.luminance().toDouble()
        val l2 = bg.luminance().toDouble()
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun assertCoreSurfaceAndRoleAa(label: String, scheme: ColorScheme) {
        val corePairs = listOf(
            "primary" to (scheme.onPrimary to scheme.primary),
            "secondary" to (scheme.onSecondary to scheme.secondary),
            "tertiary" to (scheme.onTertiary to scheme.tertiary),
            "error" to (scheme.onError to scheme.error),
            "primaryContainer" to (scheme.onPrimaryContainer to scheme.primaryContainer),
            "secondaryContainer" to (scheme.onSecondaryContainer to scheme.secondaryContainer),
            "tertiaryContainer" to (scheme.onTertiaryContainer to scheme.tertiaryContainer),
            "errorContainer" to (scheme.onErrorContainer to scheme.errorContainer),
            "background" to (scheme.onBackground to scheme.background),
            "surface" to (scheme.onSurface to scheme.surface),
            "surfaceVariant" to (scheme.onSurfaceVariant to scheme.surfaceVariant),
            "surfaceContainerLowest" to (scheme.onSurface to scheme.surfaceContainerLowest),
            "surfaceContainerLow" to (scheme.onSurface to scheme.surfaceContainerLow),
            "surfaceContainer" to (scheme.onSurface to scheme.surfaceContainer),
            "surfaceContainerHigh" to (scheme.onSurface to scheme.surfaceContainerHigh),
            "surfaceContainerHighest" to (scheme.onSurface to scheme.surfaceContainerHighest),
            "onSurfaceVariant/surface" to (scheme.onSurfaceVariant to scheme.surface),
            "onSurfaceVariant/surfaceContainerHigh" to (scheme.onSurfaceVariant to scheme.surfaceContainerHigh),
        )
        for ((role, pair) in corePairs) {
            val ratio = contrastRatio(pair.first, pair.second)
            assertTrue(
                "$label -> $role WCAG AA failed (ratio=$ratio < 4.5)",
                ratio >= 4.5,
            )
        }
    }

    @Test
    fun curatedPaletteTokens_matchAtelierSwitchboardSpecAndDefaultMapping() {
        assertEquals(Color(0xFF4B5CC4), HyloColorTokens.HyloSignatureSeed)
        assertEquals(8, HyloColorTokens.CuratedAgentSeeds.size)
        assertEquals(
            listOf(
                Color(0xFF6246EA),
                Color(0xFFD15B24),
                Color(0xFFB86B00),
                Color(0xFF4B7A1F),
                Color(0xFF1F7A5A),
                Color(0xFF007A87),
                Color(0xFF9E2A6B),
                Color(0xFF4F5D75),
            ),
            HyloColorTokens.CuratedAgentSeeds,
        )
        assertEquals(HyloColorTokens.IrisRelay, HyloColorTokens.defaultSeedForProfile("default"))
        assertNotEquals(
            HyloColorTokens.HyloSignatureSeed,
            HyloColorTokens.defaultSeedForProfile("default"),
        )
        val coderSeed = HyloColorTokens.defaultSeedForProfile("coder")
        assertTrue(coderSeed in HyloColorTokens.CuratedAgentSeeds)
        assertEquals(coderSeed, HyloColorTokens.defaultSeedForProfile("coder"))
    }

    @Test
    fun lightSchemes_enforceExpressiveTone30ContainersClearingAaaAndCoreAa() {
        val seeds = HyloColorTokens.CuratedAgentSeeds + HyloColorTokens.HyloSignatureSeed
        for (seed in seeds) {
            val label = "light(seed=0x${Integer.toHexString(seed.toArgb())})"
            val scheme = HyloPaletteEngine.buildColorScheme(
                seed = seed,
                darkTheme = false,
                amoledBlack = false,
            )
            assertTrue(
                "$label primaryContainer AAA failed",
                contrastRatio(scheme.onPrimaryContainer, scheme.primaryContainer) >= 7.0,
            )
            assertTrue(
                "$label secondaryContainer AAA failed",
                contrastRatio(scheme.onSecondaryContainer, scheme.secondaryContainer) >= 7.0,
            )
            assertTrue(
                "$label tertiaryContainer AAA failed",
                contrastRatio(scheme.onTertiaryContainer, scheme.tertiaryContainer) >= 7.0,
            )
            assertTrue(
                "$label errorContainer AAA failed",
                contrastRatio(scheme.onErrorContainer, scheme.errorContainer) >= 7.0,
            )
            assertCoreSurfaceAndRoleAa(label, scheme)
        }
    }

    @Test
    fun darkAndAmoledSchemes_clearWcagAaAndApplyExactAmoledSurfaceRamp() {
        val seeds = HyloColorTokens.CuratedAgentSeeds + HyloColorTokens.HyloSignatureSeed
        for (amoled in listOf(false, true)) {
            for (seed in seeds) {
                val label = "dark(amoled=$amoled, seed=0x${Integer.toHexString(seed.toArgb())})"
                val scheme = HyloPaletteEngine.buildColorScheme(
                    seed = seed,
                    darkTheme = true,
                    amoledBlack = amoled,
                )
                if (amoled) {
                    assertEquals(Color.Black, scheme.background)
                    assertEquals(Color.Black, scheme.surface)
                    assertEquals(Color.Black, scheme.surfaceContainerLowest)
                    assertEquals(Color(0xFF0A0A0C), scheme.surfaceContainerLow)
                    assertEquals(Color(0xFF121216), scheme.surfaceContainer)
                    assertEquals(Color(0xFF1A1A20), scheme.surfaceContainerHigh)
                    assertEquals(Color(0xFF2A2A34), scheme.outlineVariant)
                }
                assertCoreSurfaceAndRoleAa(label, scheme)
            }
        }
    }

    @Test
    fun paletteSources_resolveSignatureAgentSeedAndDynamicWithApi29Fallback() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val signatureLight = HyloPaletteEngine.resolveColorScheme(
            paletteSource = PaletteSource.Signature,
            darkTheme = false,
            amoledBlack = false,
            context = context,
        )
        val dynamicApi29Fallback = HyloPaletteEngine.resolveColorScheme(
            paletteSource = PaletteSource.Dynamic,
            darkTheme = false,
            amoledBlack = false,
            context = context,
            sdkInt = Build.VERSION_CODES.Q,
        )
        assertEquals(signatureLight.primary, dynamicApi29Fallback.primary)
        assertEquals(signatureLight.primaryContainer, dynamicApi29Fallback.primaryContainer)

        val dynamicApi34Light = HyloPaletteEngine.resolveColorScheme(
            paletteSource = PaletteSource.Dynamic,
            darkTheme = false,
            amoledBlack = false,
            context = context,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
        )
        assertTrue(
            contrastRatio(dynamicApi34Light.onPrimaryContainer, dynamicApi34Light.primaryContainer) >= 7.0,
        )
        assertCoreSurfaceAndRoleAa("dynamicApi34Light", dynamicApi34Light)

        val dynamicApi34Amoled = HyloPaletteEngine.resolveColorScheme(
            paletteSource = PaletteSource.Dynamic,
            darkTheme = true,
            amoledBlack = true,
            context = context,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
        )
        assertEquals(Color.Black, dynamicApi34Amoled.surface)
        assertCoreSurfaceAndRoleAa("dynamicApi34Amoled", dynamicApi34Amoled)

        val agentScheme = HyloPaletteEngine.resolveColorScheme(
            paletteSource = PaletteSource.AgentSeed(HyloColorTokens.CopperSpark.toArgb()),
            darkTheme = false,
            amoledBlack = false,
            context = context,
        )
        assertNotEquals(signatureLight.primary, agentScheme.primary)
        assertNotEquals(agentScheme.primary, agentScheme.error)
        assertCoreSurfaceAndRoleAa("agentCopperSpark", agentScheme)
    }
}
