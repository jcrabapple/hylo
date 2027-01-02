package app.pixelmark.hylo.core.designsystem.color

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class HyloPaletteCacheRegressionTest {

    @Before
    fun resetCaches() {
        HyloPaletteEngine.clearColorSchemeCacheForTesting()
        HyloSyntaxPalette.clearCacheForTesting()
    }

    @Test
    fun buildColorScheme_cachesIdenticalKeysAndSkipsRecomputation() {
        val first = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.IrisRelay,
            darkTheme = false,
            amoledBlack = false,
        )
        assertEquals(1, HyloPaletteEngine.buildColorSchemeComputeCount.get())

        repeat(50) {
            val cached = HyloPaletteEngine.buildColorScheme(
                seed = HyloColorTokens.IrisRelay,
                darkTheme = false,
                amoledBlack = false,
            )
            assertSame(first, cached)
        }
        assertEquals(1, HyloPaletteEngine.buildColorSchemeComputeCount.get())

        // Different darkTheme or amoledBlack or seed triggers a new computation.
        val dark = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.IrisRelay,
            darkTheme = true,
            amoledBlack = false,
        )
        val amoled = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.IrisRelay,
            darkTheme = true,
            amoledBlack = true,
        )
        val copper = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.CopperSpark,
            darkTheme = false,
            amoledBlack = false,
        )
        assertNotSame(first, dark)
        assertNotSame(dark, amoled)
        assertNotSame(first, copper)
        assertEquals(4, HyloPaletteEngine.buildColorSchemeComputeCount.get())
    }

    @Test
    fun buildColorScheme_evictsLeastRecentlyUsedBeyondBound() {
        val capacity = HyloPaletteEngine.MAX_COLOR_SCHEME_CACHE_ENTRIES
        val firstSeed = Color(0xFF102030.toInt())
        val firstScheme = HyloPaletteEngine.buildColorScheme(firstSeed, darkTheme = true)
        assertEquals(1, HyloPaletteEngine.buildColorSchemeComputeCount.get())

        // Insert `capacity` more distinct seeds so `firstSeed` is evicted.
        for (i in 1..capacity) {
            val seed = Color((0xFF102030 + i * 7).toInt())
            HyloPaletteEngine.buildColorScheme(seed, darkTheme = true)
        }
        assertEquals(capacity + 1, HyloPaletteEngine.buildColorSchemeComputeCount.get())

        // Requesting `firstSeed` again must recompute because it was evicted.
        val recomputed = HyloPaletteEngine.buildColorScheme(firstSeed, darkTheme = true)
        assertNotSame(firstScheme, recomputed)
        assertEquals(firstScheme.toString(), recomputed.toString())
        assertEquals(capacity + 2, HyloPaletteEngine.buildColorSchemeComputeCount.get())
    }

    @Test
    fun buildColorScheme_isThreadSafeUnderConcurrentAccess() {
        val seeds = listOf(
            HyloColorTokens.IrisRelay,
            HyloColorTokens.CopperSpark,
            HyloColorTokens.OchreSignal,
            HyloColorTokens.JadeCanopy,
        )
        val pool = Executors.newFixedThreadPool(4)
        try {
            val tasks = (0 until 32).map { idx ->
                Callable {
                    val seed = seeds[idx % seeds.size]
                    val dark = (idx / seeds.size) % 2 == 0
                    HyloPaletteEngine.buildColorScheme(seed = seed, darkTheme = dark)
                }
            }
            val results = pool.invokeAll(tasks).map { it.get() }
            assertEquals(32, results.size)
            // After warm-up, repeated calls for all 8 combinations must hit cache with 0 new computes.
            val before = HyloPaletteEngine.buildColorSchemeComputeCount.get()
            for (seed in seeds) {
                HyloPaletteEngine.buildColorScheme(seed = seed, darkTheme = false)
                HyloPaletteEngine.buildColorScheme(seed = seed, darkTheme = true)
            }
            assertEquals(before, HyloPaletteEngine.buildColorSchemeComputeCount.get())
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun fromColorScheme_cachesByNineReadTokensAndRecomputesWhenAnyReadTokenChanges() {
        val base = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.IrisRelay,
            darkTheme = true,
        )
        val first = HyloSyntaxPalette.fromColorScheme(base)
        assertEquals(1, HyloSyntaxPalette.fromColorSchemeComputeCount.get())

        // Identical scheme hits cache.
        repeat(20) {
            assertSame(first, HyloSyntaxPalette.fromColorScheme(base))
        }
        assertEquals(1, HyloSyntaxPalette.fromColorSchemeComputeCount.get())

        // Modifying an unrelated token (secondary) still hits cache.
        val modifiedUnrelated = base.copy(secondary = Color.Magenta)
        assertSame(first, HyloSyntaxPalette.fromColorScheme(modifiedUnrelated))
        assertEquals(1, HyloSyntaxPalette.fromColorSchemeComputeCount.get())

        // Modifying each of the 9 read tokens must miss cache and recompute.
        val variants = listOf(
            base.copy(surface = Color(0xFF111111.toInt())),
            base.copy(surfaceContainerLow = Color(0xFF121212.toInt())),
            base.copy(surfaceContainer = Color(0xFF131313.toInt())),
            base.copy(onSurface = Color(0xFFEFEFEF.toInt())),
            base.copy(onSurfaceVariant = Color(0xFFCCCCCC.toInt())),
            base.copy(primary = Color(0xFF4488FF.toInt())),
            base.copy(primaryContainer = Color(0xFF223355.toInt())),
            base.copy(tertiary = Color(0xFF55BB77.toInt())),
            base.copy(error = Color(0xFFFF5566.toInt())),
        )
        for ((idx, variant) in variants.withIndex()) {
            val palette = HyloSyntaxPalette.fromColorScheme(variant)
            assertNotSame(first, palette)
            assertEquals(2 + idx, HyloSyntaxPalette.fromColorSchemeComputeCount.get())
        }
    }

    @Test
    fun fromColorScheme_evictsLeastRecentlyUsedBeyondBound() {
        val capacity = HyloSyntaxPalette.MAX_CACHE_ENTRIES
        val base = HyloPaletteEngine.buildColorScheme(HyloColorTokens.HyloSignatureSeed, darkTheme = true)
        val firstScheme = base.copy(primary = Color(0xFF203040.toInt()))
        val firstPalette = HyloSyntaxPalette.fromColorScheme(firstScheme)
        assertEquals(1, HyloSyntaxPalette.fromColorSchemeComputeCount.get())

        for (i in 1..capacity) {
            val variant = base.copy(primary = Color((0xFF203040 + i * 11).toInt()))
            HyloSyntaxPalette.fromColorScheme(variant)
        }
        assertEquals(capacity + 1, HyloSyntaxPalette.fromColorSchemeComputeCount.get())

        val recomputed = HyloSyntaxPalette.fromColorScheme(firstScheme)
        assertEquals(firstPalette, recomputed)
        assertEquals(capacity + 2, HyloSyntaxPalette.fromColorSchemeComputeCount.get())
    }

    @Test
    fun fromColorScheme_isThreadSafeUnderConcurrentAccess() {
        val schemes = listOf(
            HyloPaletteEngine.buildColorScheme(HyloColorTokens.IrisRelay, darkTheme = false),
            HyloPaletteEngine.buildColorScheme(HyloColorTokens.IrisRelay, darkTheme = true),
            HyloPaletteEngine.buildColorScheme(HyloColorTokens.CopperSpark, darkTheme = false),
            HyloPaletteEngine.buildColorScheme(HyloColorTokens.CopperSpark, darkTheme = true),
        )
        val pool = Executors.newFixedThreadPool(4)
        try {
            val tasks = (0 until 32).map { idx ->
                Callable {
                    HyloSyntaxPalette.fromColorScheme(schemes[idx % schemes.size])
                }
            }
            val results = pool.invokeAll(tasks).map { it.get() }
            assertEquals(32, results.size)
            val before = HyloSyntaxPalette.fromColorSchemeComputeCount.get()
            for (scheme in schemes) {
                HyloSyntaxPalette.fromColorScheme(scheme)
            }
            assertEquals(before, HyloSyntaxPalette.fromColorSchemeComputeCount.get())
            assertTrue(before >= schemes.size)
        } finally {
            pool.shutdownNow()
        }
    }
}
