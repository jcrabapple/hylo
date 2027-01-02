package app.pixelmark.hylo.core.designsystem.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Repeatable JVM microbenchmark measuring wall-clock time for repeated
 * [HyloPaletteEngine.buildColorScheme] and [HyloSyntaxPalette.fromColorScheme] calls.
 */
class HyloPaletteCacheBenchmarkTest {

    private val eightAgentSeeds = listOf(
        HyloColorTokens.IrisRelay,
        HyloColorTokens.CopperSpark,
        HyloColorTokens.OchreSignal,
        HyloColorTokens.MossStudio,
        HyloColorTokens.JadeCanopy,
        HyloColorTokens.PetrolTeal,
        HyloColorTokens.PlumEditorial,
        HyloColorTokens.SlateDaemon,
    )

    @Test
    fun benchmark_buildColorScheme_and_fromColorScheme_repeatedCalls() {
        val iterations = 1_000

        // Warm up JIT with a small untimed pass.
        repeat(8) { index ->
            val seed = eightAgentSeeds[index % eightAgentSeeds.size]
            val scheme = HyloPaletteEngine.buildColorScheme(
                seed = seed,
                darkTheme = index % 2 == 0,
                amoledBlack = false,
            )
            HyloSyntaxPalette.fromColorScheme(scheme)
        }

        // Benchmark 1,000 repeated buildColorScheme calls across 8 agent seeds.
        val buildStartNs = System.nanoTime()
        var lastScheme = HyloPaletteEngine.buildColorScheme(
            seed = eightAgentSeeds.first(),
            darkTheme = false,
            amoledBlack = false,
        )
        repeat(iterations) { i ->
            val seed = eightAgentSeeds[i % eightAgentSeeds.size]
            val darkTheme = (i / eightAgentSeeds.size) % 2 == 1
            lastScheme = HyloPaletteEngine.buildColorScheme(
                seed = seed,
                darkTheme = darkTheme,
                amoledBlack = false,
            )
        }
        val buildElapsedMs = (System.nanoTime() - buildStartNs) / 1_000_000.0
        assertNotNull(lastScheme)

        // Prepare light and dark schemes for fromColorScheme benchmark.
        val lightAndDarkSchemes = listOf(
            HyloPaletteEngine.buildColorScheme(HyloColorTokens.HyloSignatureSeed, darkTheme = false),
            HyloPaletteEngine.buildColorScheme(HyloColorTokens.HyloSignatureSeed, darkTheme = true),
            HyloPaletteEngine.buildColorScheme(HyloColorTokens.IrisRelay, darkTheme = false),
            HyloPaletteEngine.buildColorScheme(HyloColorTokens.IrisRelay, darkTheme = true),
        )

        // Benchmark 1,000 repeated fromColorScheme calls across light and dark schemes.
        val syntaxStartNs = System.nanoTime()
        var lastPalette = HyloSyntaxPalette.fromColorScheme(lightAndDarkSchemes.first())
        repeat(iterations) { i ->
            val scheme = lightAndDarkSchemes[i % lightAndDarkSchemes.size]
            lastPalette = HyloSyntaxPalette.fromColorScheme(scheme)
        }
        val syntaxElapsedMs = (System.nanoTime() - syntaxStartNs) / 1_000_000.0
        assertNotNull(lastPalette)
        assertEquals(lightAndDarkSchemes[(iterations - 1) % lightAndDarkSchemes.size].surfaceContainerLow, lastPalette.background)

        println(
            "HyloPaletteCacheBenchmark: " +
                "buildColorScheme(${iterations}x across ${eightAgentSeeds.size} seeds)=${"%.3f".format(buildElapsedMs)} ms, " +
                "fromColorScheme(${iterations}x across light/dark)=${"%.3f".format(syntaxElapsedMs)} ms",
        )
    }
}
