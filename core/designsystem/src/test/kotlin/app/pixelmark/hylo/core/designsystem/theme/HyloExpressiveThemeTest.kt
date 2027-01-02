package app.pixelmark.hylo.core.designsystem.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.ColorScheme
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
import app.pixelmark.hylo.core.designsystem.spacing.HyloSpacing
import app.pixelmark.hylo.core.designsystem.spacing.LocalHyloSpacing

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

    @Test
    fun expressiveTheme_provides4dpBasedHyloSpacingAndSupportsCustomOverrides() {
        val defaultSpacing = HyloSpacing.Default
        assertEquals(4.dp, defaultSpacing.extraSmall)
        assertEquals(8.dp, defaultSpacing.small)
        assertEquals(12.dp, defaultSpacing.medium)
        assertEquals(16.dp, defaultSpacing.large)
        assertEquals(24.dp, defaultSpacing.extraLarge)
        assertEquals(32.dp, defaultSpacing.extraExtraLarge)
        assertEquals(16.dp, defaultSpacing.screenHorizontal)
        assertEquals(16.dp, defaultSpacing.containerPadding)
        assertEquals(24.dp, defaultSpacing.sectionGap)
        assertEquals(8.dp, defaultSpacing.itemGap)

        var spacing by mutableStateOf(HyloSpacing.Default)
        var observedSpacing: HyloSpacing? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(
                spacing = spacing,
                animatePaletteTransition = false,
            ) {
                observedSpacing = LocalHyloSpacing.current
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(HyloSpacing.Default, observedSpacing)

        val compactSpacing = HyloSpacing(screenHorizontal = 12.dp, containerPadding = 12.dp)
        composeTestRule.runOnIdle {
            spacing = compactSpacing
        }
        composeTestRule.waitForIdle()
        assertEquals(compactSpacing, observedSpacing)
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

    @Test
    fun paletteTransition_animatesInverseSurfaceAndFixedRolesMidTransitionAndSettlesAll48Roles() {
        composeTestRule.mainClock.autoAdvance = false

        var darkTheme by mutableStateOf(false)
        var paletteSource by mutableStateOf<PaletteSource>(
            PaletteSource.AgentSeed(HyloColorTokens.IrisRelay.toArgb()),
        )
        var amoledBlack by mutableStateOf(false)
        var observedScheme: ColorScheme? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(
                darkTheme = darkTheme,
                paletteSource = paletteSource,
                amoledBlack = amoledBlack,
                animatePaletteTransition = true,
            ) {
                observedScheme = MaterialTheme.colorScheme
            }
        }

        composeTestRule.mainClock.advanceTimeBy(1_000L)
        composeTestRule.waitForIdle()

        val startScheme = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.IrisRelay,
            darkTheme = false,
            amoledBlack = false,
        )
        assertAll48RolesEqual(startScheme, requireNotNull(observedScheme))

        composeTestRule.runOnIdle {
            darkTheme = true
            paletteSource = PaletteSource.AgentSeed(HyloColorTokens.JadeCanopy.toArgb())
            amoledBlack = true
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(48L)
        composeTestRule.waitForIdle()

        val targetScheme = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.JadeCanopy,
            darkTheme = true,
            amoledBlack = true,
        )
        val midScheme = requireNotNull(observedScheme)
        val startRoles = startScheme.allRoleValues()
        val targetRoles = targetScheme.allRoleValues()
        val midRoles = midScheme.allRoleValues()

        val newlyAnimatedRoleNames = listOf(
            "inversePrimary",
            "inverseSurface",
            "inverseOnSurface",
            "surfaceTint",
            "surfaceDim",
            "surfaceBright",
            "primaryFixed",
            "primaryFixedDim",
            "onPrimaryFixed",
            "onPrimaryFixedVariant",
            "secondaryFixed",
            "secondaryFixedDim",
            "onSecondaryFixed",
            "onSecondaryFixedVariant",
            "tertiaryFixed",
            "tertiaryFixedDim",
            "onTertiaryFixed",
            "onTertiaryFixedVariant",
        )
        for (role in newlyAnimatedRoleNames) {
            val startColor = startRoles.getValue(role)
            val targetColor = targetRoles.getValue(role)
            val midColor = midRoles.getValue(role)
            if (startColor != targetColor) {
                assertNotEquals("Role '$role' should have moved away from start mid-transition", startColor, midColor)
                assertNotEquals("Role '$role' should not have snapped to target mid-transition", targetColor, midColor)
            } else {
                assertEquals("Role '$role' with identical start and target should remain unchanged", targetColor, midColor)
            }
        }
        assertEquals(targetScheme.scrim, midScheme.scrim)

        composeTestRule.mainClock.advanceTimeBy(1_000L)
        composeTestRule.waitForIdle()

        assertAll48RolesEqual(targetScheme, requireNotNull(observedScheme))
    }

    @Test
    fun paletteTransition_sameSeedLightToDark_keepsUnchangedRolesStableAndSettlesAll48Roles() {
        composeTestRule.mainClock.autoAdvance = false

        var darkTheme by mutableStateOf(false)
        var observedScheme: ColorScheme? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(
                darkTheme = darkTheme,
                paletteSource = PaletteSource.AgentSeed(HyloColorTokens.IrisRelay.toArgb()),
                animatePaletteTransition = true,
            ) {
                observedScheme = MaterialTheme.colorScheme
            }
        }

        composeTestRule.mainClock.advanceTimeBy(1_000L)
        composeTestRule.waitForIdle()

        val lightScheme = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.IrisRelay,
            darkTheme = false,
            amoledBlack = false,
        )
        val darkScheme = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.IrisRelay,
            darkTheme = true,
            amoledBlack = false,
        )
        assertAll48RolesEqual(lightScheme, requireNotNull(observedScheme))

        composeTestRule.runOnIdle {
            darkTheme = true
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(48L)
        composeTestRule.waitForIdle()

        val midRoles = requireNotNull(observedScheme).allRoleValues()
        val lightRoles = lightScheme.allRoleValues()
        val darkRoles = darkScheme.allRoleValues()

        for (role in listOf("inversePrimary", "inverseSurface", "inverseOnSurface", "surfaceTint", "surfaceDim", "surfaceBright")) {
            val startColor = lightRoles.getValue(role)
            val targetColor = darkRoles.getValue(role)
            val midColor = midRoles.getValue(role)
            assertNotEquals("Expected '$role' to differ between light and dark", startColor, targetColor)
            assertNotEquals("Role '$role' should interpolate away from light start", startColor, midColor)
            assertNotEquals("Role '$role' should not snap to dark target mid-transition", targetColor, midColor)
        }

        // Fixed roles and scrim are identical across light/dark for one seed and stay at target.
        for ((role, startColor) in lightRoles) {
            val targetColor = darkRoles.getValue(role)
            if (startColor == targetColor) {
                assertEquals("Identical role '$role' should stay at target without motion", targetColor, midRoles.getValue(role))
            }
        }

        composeTestRule.mainClock.advanceTimeBy(1_000L)
        composeTestRule.waitForIdle()

        assertAll48RolesEqual(darkScheme, requireNotNull(observedScheme))
    }

    @Test
    fun paletteTransition_disabled_snapsAll48RolesImmediately() {
        composeTestRule.mainClock.autoAdvance = false

        var darkTheme by mutableStateOf(false)
        var paletteSource by mutableStateOf<PaletteSource>(
            PaletteSource.AgentSeed(HyloColorTokens.IrisRelay.toArgb()),
        )
        var amoledBlack by mutableStateOf(false)
        var observedScheme: ColorScheme? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(
                darkTheme = darkTheme,
                paletteSource = paletteSource,
                amoledBlack = amoledBlack,
                animatePaletteTransition = false,
            ) {
                observedScheme = MaterialTheme.colorScheme
            }
        }

        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()

        composeTestRule.runOnIdle {
            darkTheme = true
            paletteSource = PaletteSource.AgentSeed(HyloColorTokens.JadeCanopy.toArgb())
            amoledBlack = true
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()

        val expectedTarget = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.JadeCanopy,
            darkTheme = true,
            amoledBlack = true,
        )
        assertAll48RolesEqual(expectedTarget, requireNotNull(observedScheme))
    }

    @Test
    fun paletteTransition_rapidMidAnimationRetarget_settlesAll48RolesToFinalTarget() {
        composeTestRule.mainClock.autoAdvance = false

        var darkTheme by mutableStateOf(false)
        var paletteSource by mutableStateOf<PaletteSource>(
            PaletteSource.AgentSeed(HyloColorTokens.IrisRelay.toArgb()),
        )
        var observedScheme: ColorScheme? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(
                darkTheme = darkTheme,
                paletteSource = paletteSource,
                animatePaletteTransition = true,
            ) {
                observedScheme = MaterialTheme.colorScheme
            }
        }

        composeTestRule.mainClock.advanceTimeBy(1_000L)
        composeTestRule.waitForIdle()

        composeTestRule.runOnIdle {
            darkTheme = true
            paletteSource = PaletteSource.AgentSeed(HyloColorTokens.JadeCanopy.toArgb())
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(48L)
        composeTestRule.waitForIdle()

        // Rapidly retarget mid-animation to a third palette.
        composeTestRule.runOnIdle {
            darkTheme = false
            paletteSource = PaletteSource.Signature
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(1_000L)
        composeTestRule.waitForIdle()

        val expectedFinal = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.HyloSignatureSeed,
            darkTheme = false,
            amoledBlack = false,
        )
        assertAll48RolesEqual(expectedFinal, requireNotNull(observedScheme))
    }

    @Test
    fun animateHyloColorScheme_interpolatesAll48RolesIncludingScrim() {
        composeTestRule.mainClock.autoAdvance = false

        val startScheme = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.IrisRelay,
            darkTheme = false,
            amoledBlack = false,
        ).copy(scrim = Color(0xFF101010))
        val targetScheme = uniformColorScheme(Color(0xFFE8D0B8))

        var currentTarget by mutableStateOf(startScheme)
        var observedScheme: ColorScheme? = null

        composeTestRule.setContent {
            observedScheme = animateHyloColorScheme(
                target = currentTarget,
                effectsSpec = MotionScheme.expressive().defaultEffectsSpec(),
            )
        }

        composeTestRule.mainClock.advanceTimeBy(1_000L)
        composeTestRule.waitForIdle()
        assertAll48RolesEqual(startScheme, requireNotNull(observedScheme))

        composeTestRule.runOnIdle {
            currentTarget = targetScheme
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(48L)
        composeTestRule.waitForIdle()

        val startRoles = startScheme.allRoleValues()
        val targetRoles = targetScheme.allRoleValues()
        val midRoles = requireNotNull(observedScheme).allRoleValues()
        assertEquals(48, midRoles.size)

        for ((role, startColor) in startRoles) {
            val targetColor = targetRoles.getValue(role)
            val midColor = midRoles.getValue(role)
            assertNotEquals("Test setup requires distinct start/target for '$role'", startColor, targetColor)
            assertNotEquals("Role '$role' should move away from start mid-transition", startColor, midColor)
            assertNotEquals("Role '$role' should not snap to target mid-transition", targetColor, midColor)
        }

        composeTestRule.mainClock.advanceTimeBy(1_000L)
        composeTestRule.waitForIdle()
        assertAll48RolesEqual(targetScheme, requireNotNull(observedScheme))
    }

    private fun assertAll48RolesEqual(expected: ColorScheme, actual: ColorScheme) {
        val expectedRoles = expected.allRoleValues()
        val actualRoles = actual.allRoleValues()
        assertEquals(48, expectedRoles.size)
        assertEquals(48, actualRoles.size)
        for ((role, expectedColor) in expectedRoles) {
            assertEquals("ColorScheme role '$role' mismatch", expectedColor, actualRoles.getValue(role))
        }
    }

    private fun uniformColorScheme(color: Color): ColorScheme = ColorScheme(
        primary = color,
        onPrimary = color,
        primaryContainer = color,
        onPrimaryContainer = color,
        inversePrimary = color,
        secondary = color,
        onSecondary = color,
        secondaryContainer = color,
        onSecondaryContainer = color,
        tertiary = color,
        onTertiary = color,
        tertiaryContainer = color,
        onTertiaryContainer = color,
        background = color,
        onBackground = color,
        surface = color,
        onSurface = color,
        surfaceVariant = color,
        onSurfaceVariant = color,
        surfaceTint = color,
        inverseSurface = color,
        inverseOnSurface = color,
        error = color,
        onError = color,
        errorContainer = color,
        onErrorContainer = color,
        outline = color,
        outlineVariant = color,
        scrim = color,
        surfaceBright = color,
        surfaceDim = color,
        surfaceContainer = color,
        surfaceContainerHigh = color,
        surfaceContainerHighest = color,
        surfaceContainerLow = color,
        surfaceContainerLowest = color,
        primaryFixed = color,
        primaryFixedDim = color,
        onPrimaryFixed = color,
        onPrimaryFixedVariant = color,
        secondaryFixed = color,
        secondaryFixedDim = color,
        onSecondaryFixed = color,
        onSecondaryFixedVariant = color,
        tertiaryFixed = color,
        tertiaryFixedDim = color,
        onTertiaryFixed = color,
        onTertiaryFixedVariant = color,
    )

    private fun ColorScheme.allRoleValues(): Map<String, Color> = linkedMapOf(
        "primary" to primary,
        "onPrimary" to onPrimary,
        "primaryContainer" to primaryContainer,
        "onPrimaryContainer" to onPrimaryContainer,
        "inversePrimary" to inversePrimary,
        "secondary" to secondary,
        "onSecondary" to onSecondary,
        "secondaryContainer" to secondaryContainer,
        "onSecondaryContainer" to onSecondaryContainer,
        "tertiary" to tertiary,
        "onTertiary" to onTertiary,
        "tertiaryContainer" to tertiaryContainer,
        "onTertiaryContainer" to onTertiaryContainer,
        "background" to background,
        "onBackground" to onBackground,
        "surface" to surface,
        "onSurface" to onSurface,
        "surfaceVariant" to surfaceVariant,
        "onSurfaceVariant" to onSurfaceVariant,
        "surfaceTint" to surfaceTint,
        "inverseSurface" to inverseSurface,
        "inverseOnSurface" to inverseOnSurface,
        "error" to error,
        "onError" to onError,
        "errorContainer" to errorContainer,
        "onErrorContainer" to onErrorContainer,
        "outline" to outline,
        "outlineVariant" to outlineVariant,
        "scrim" to scrim,
        "surfaceBright" to surfaceBright,
        "surfaceDim" to surfaceDim,
        "surfaceContainer" to surfaceContainer,
        "surfaceContainerHigh" to surfaceContainerHigh,
        "surfaceContainerHighest" to surfaceContainerHighest,
        "surfaceContainerLow" to surfaceContainerLow,
        "surfaceContainerLowest" to surfaceContainerLowest,
        "primaryFixed" to primaryFixed,
        "primaryFixedDim" to primaryFixedDim,
        "onPrimaryFixed" to onPrimaryFixed,
        "onPrimaryFixedVariant" to onPrimaryFixedVariant,
        "secondaryFixed" to secondaryFixed,
        "secondaryFixedDim" to secondaryFixedDim,
        "onSecondaryFixed" to onSecondaryFixed,
        "onSecondaryFixedVariant" to onSecondaryFixedVariant,
        "tertiaryFixed" to tertiaryFixed,
        "tertiaryFixedDim" to tertiaryFixedDim,
        "onTertiaryFixed" to onTertiaryFixed,
        "onTertiaryFixedVariant" to onTertiaryFixedVariant,
    )
}
