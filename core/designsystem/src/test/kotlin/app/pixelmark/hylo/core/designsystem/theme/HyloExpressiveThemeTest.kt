package app.pixelmark.hylo.core.designsystem.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.color.HyloPaletteEngine
import app.pixelmark.hylo.core.designsystem.color.HyloSemanticColors
import app.pixelmark.hylo.core.designsystem.color.HyloSyntaxPalette
import app.pixelmark.hylo.core.designsystem.color.LocalHyloSemanticColors
import app.pixelmark.hylo.core.designsystem.color.LocalHyloSyntaxPalette
import app.pixelmark.hylo.core.designsystem.color.PaletteSource
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloContainedLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapes

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HyloExpressiveThemeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun calmerMotionToggle_switchesMaterialThemeBetweenExpressiveAndStandardMotionSchemes() {
        var calmerMotion by mutableStateOf(false)
        var observedScheme: MotionScheme? = null
        var observedSpatialSpec: FiniteAnimationSpec<Float>? = null
        var observedEffectsSpec: FiniteAnimationSpec<Color>? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(calmerMotion = calmerMotion) {
                observedScheme = MaterialTheme.motionScheme
                observedSpatialSpec = HyloMotion.spatialDefault()
                observedEffectsSpec = HyloMotion.effectsDefault()
                Text("Motion check")
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(MotionScheme.expressive(), observedScheme)
        val expressiveSpatial = observedSpatialSpec
        assertNotNull(expressiveSpatial)
        assertNotNull(observedEffectsSpec)

        composeTestRule.runOnIdle {
            calmerMotion = true
        }
        composeTestRule.waitForIdle()

        assertEquals(MotionScheme.standard(), observedScheme)
        assertNotEquals(MotionScheme.expressive(), observedScheme)
        assertNotEquals(expressiveSpatial, observedSpatialSpec)
    }

    @Test
    fun paletteSourceAndAmoledSwitch_updatesMaterialThemeColorSchemeAndInstallsShapesAndType() {
        var darkTheme by mutableStateOf(false)
        var paletteSource by mutableStateOf<PaletteSource>(
            PaletteSource.AgentSeed(HyloColorTokens.IrisRelay.toArgb()),
        )
        var amoledBlack by mutableStateOf(false)
        var observedPrimary: Color = Color.Unspecified
        var observedSurface: Color = Color.Unspecified
        var observedError: Color = Color.Unspecified
        var observedOnError: Color = Color.Unspecified
        var observedErrorContainer: Color = Color.Unspecified
        var observedOnErrorContainer: Color = Color.Unspecified
        var observedSemantic: HyloSemanticColors? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(
                darkTheme = darkTheme,
                paletteSource = paletteSource,
                amoledBlack = amoledBlack,
            ) {
                observedPrimary = MaterialTheme.colorScheme.primary
                observedSurface = MaterialTheme.colorScheme.surface
                observedError = MaterialTheme.colorScheme.error
                observedOnError = MaterialTheme.colorScheme.onError
                observedErrorContainer = MaterialTheme.colorScheme.errorContainer
                observedOnErrorContainer = MaterialTheme.colorScheme.onErrorContainer
                observedSemantic = LocalHyloSemanticColors.current
                assertEquals(HyloShapes.extraLargeIncreased, MaterialTheme.shapes.extraLargeIncreased)
                Text(
                    text = "Studio Deck",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            }
        }

        composeTestRule.waitForIdle()
        val expectedLightIris = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.IrisRelay,
            darkTheme = false,
            amoledBlack = false,
        )
        val expectedLightIrisSemantic = HyloPaletteEngine.buildSemanticColors(
            colorScheme = expectedLightIris,
            darkTheme = false,
            amoledBlack = false,
        )
        assertEquals(expectedLightIris.primary, observedPrimary)
        assertEquals(expectedLightIris.error, observedError)
        assertEquals(expectedLightIris.onError, observedOnError)
        assertEquals(expectedLightIris.errorContainer, observedErrorContainer)
        assertEquals(expectedLightIris.onErrorContainer, observedOnErrorContainer)
        assertEquals(expectedLightIrisSemantic, observedSemantic)

        composeTestRule.runOnIdle {
            darkTheme = true
        }
        composeTestRule.waitForIdle()
        val expectedDarkIris = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.IrisRelay,
            darkTheme = true,
            amoledBlack = false,
        )
        val expectedDarkIrisSemantic = HyloPaletteEngine.buildSemanticColors(
            colorScheme = expectedDarkIris,
            darkTheme = true,
            amoledBlack = false,
        )
        assertEquals(expectedDarkIris.primary, observedPrimary)
        assertNotEquals(Color.Black, observedSurface)
        assertEquals(expectedDarkIris.error, observedError)
        assertEquals(expectedDarkIris.onError, observedOnError)
        assertEquals(expectedDarkIris.errorContainer, observedErrorContainer)
        assertEquals(expectedDarkIris.onErrorContainer, observedOnErrorContainer)
        assertNotEquals(expectedLightIris.errorContainer, observedErrorContainer)
        assertEquals(expectedDarkIrisSemantic, observedSemantic)

        composeTestRule.runOnIdle {
            paletteSource = PaletteSource.AgentSeed(HyloColorTokens.JadeCanopy.toArgb())
            amoledBlack = true
        }
        composeTestRule.waitForIdle()

        val expectedJadeScheme = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.JadeCanopy,
            darkTheme = true,
            amoledBlack = true,
        )
        val expectedJadeSemantic = HyloPaletteEngine.buildSemanticColors(
            colorScheme = expectedJadeScheme,
            darkTheme = true,
            amoledBlack = true,
        )
        assertEquals(expectedJadeScheme.primary, observedPrimary)
        assertEquals(Color.Black, observedSurface)
        assertEquals(expectedJadeSemantic, observedSemantic)
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Test
    fun agentPolygonAvatar_enforces48dpMinimumTouchBoundsSemanticsAndMorphAcrossAll12Shapes() {
        assertEquals(12, AgentShapeId.entries.size)
        val density = Density(1f)
        val sampleSize = Size(100f, 100f)
        for (shapeId in AgentShapeId.entries) {
            assertFalse(
                "Active morph for $shapeId must preserve polygonal identity (never Circle or Square)",
                shapeId.isCollapsedToCircleOrSquareOnActive(),
            )
            val restOutline = shapeId.createMorphShape(0f).createOutline(sampleSize, LayoutDirection.Ltr, density)
            val activeOutline = shapeId.createMorphShape(1f).createOutline(sampleSize, LayoutDirection.Ltr, density)
            assertTrue(restOutline is Outline.Generic && !restOutline.path.isEmpty)
            assertTrue(activeOutline is Outline.Generic && !activeOutline.path.isEmpty)
        }
        var activeShape by mutableStateOf(AgentShapeId.COOKIE_9)
        var clickedCount = 0

        composeTestRule.setContent {
            HyloExpressiveTheme {
                FlowRow {
                    for (shapeId in AgentShapeId.entries) {
                        val description = "Active agent: ${shapeId.name}. Switch agent"
                        AgentPolygonAvatar(
                            shapeId = shapeId,
                            contentDescription = description,
                            modifier = Modifier.testTag("avatar_${shapeId.name}"),
                            monogram = shapeId.name.take(1),
                            active = (shapeId == activeShape),
                            visualSize = 36.dp,
                            onClick = {
                                activeShape = shapeId
                                clickedCount++
                            },
                        )
                    }
                }
            }
        }

        composeTestRule.waitForIdle()

        for (shapeId in AgentShapeId.entries) {
            val description = "Active agent: ${shapeId.name}. Switch agent"
            composeTestRule
                .onNodeWithContentDescription(description)
                .assertExists()
                .assertHasClickAction()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .performClick()
            composeTestRule.waitForIdle()
            assertEquals(shapeId, activeShape)
        }

        assertEquals(12, clickedCount)
    }

    @Test
    fun loadingIndicatorPrimitives_composeWithAccessibleSemantics() {
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column {
                    HyloLoadingIndicator(
                        modifier = Modifier.testTag("plain_loader"),
                        contentDescription = "Checking gateway",
                    )
                    HyloContainedLoadingIndicator(
                        modifier = Modifier.testTag("contained_loader"),
                        contentDescription = "Probing host",
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("plain_loader").assertExists()
        composeTestRule.onNodeWithContentDescription("Checking gateway").assertExists()
        composeTestRule.onNodeWithTag("contained_loader").assertExists()
        composeTestRule.onNodeWithContentDescription("Probing host").assertExists()
    }

    @Test
    fun localHyloSyntaxPalette_isSharedAcrossChildrenAndNotRecomputedPerAnimationFrame() {
        HyloPaletteEngine.clearColorSchemeCacheForTesting()
        HyloSyntaxPalette.clearCacheForTesting()

        var darkTheme by mutableStateOf(false)
        var paletteSource by mutableStateOf<PaletteSource>(
            PaletteSource.AgentSeed(HyloColorTokens.IrisRelay.toArgb()),
        )
        val observedChild1 = mutableListOf<HyloSyntaxPalette>()
        val observedChild2 = mutableListOf<HyloSyntaxPalette>()
        val observedChild3 = mutableListOf<HyloSyntaxPalette>()

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            HyloExpressiveTheme(
                darkTheme = darkTheme,
                paletteSource = paletteSource,
                animatePaletteTransition = true,
            ) {
                Column {
                    observedChild1.add(LocalHyloSyntaxPalette.current)
                    Text("Block 1")
                    observedChild2.add(LocalHyloSyntaxPalette.current)
                    Text("Block 2")
                    observedChild3.add(LocalHyloSyntaxPalette.current)
                    Text("Block 3")
                }
            }
        }
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()

        // All 3 child blocks share the exact same instance and triggered only 1 syntax palette solve.
        assertEquals(1, HyloSyntaxPalette.fromColorSchemeComputeCount.get())
        assertSame(observedChild1.last(), observedChild2.last())
        assertSame(observedChild1.last(), observedChild3.last())

        // Switch both paletteSource and darkTheme while animatePaletteTransition = true.
        composeTestRule.runOnIdle {
            paletteSource = PaletteSource.AgentSeed(HyloColorTokens.CopperSpark.toArgb())
            darkTheme = true
        }

        // Advance frame-by-frame across the color animation.
        repeat(20) {
            composeTestRule.mainClock.advanceTimeBy(16L)
        }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        // Only 1 additional syntax palette solve occurred for the new target theme,
        // NOT once per animation frame and NOT once per child block.
        assertEquals(2, HyloSyntaxPalette.fromColorSchemeComputeCount.get())
        val expectedDarkCopper = HyloSyntaxPalette.fromColorScheme(
            HyloPaletteEngine.buildColorScheme(
                seed = HyloColorTokens.CopperSpark,
                darkTheme = true,
                amoledBlack = false,
            ),
        )
        assertSame(expectedDarkCopper, observedChild1.last())
        assertSame(observedChild1.last(), observedChild2.last())
        assertSame(observedChild1.last(), observedChild3.last())
        // Expected lookup itself hit the cache and did not trigger a 3rd computation.
        assertEquals(2, HyloSyntaxPalette.fromColorSchemeComputeCount.get())
    }
}
