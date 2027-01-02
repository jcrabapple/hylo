package app.pixelmark.hylo.core.designsystem.motion

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import app.pixelmark.hylo.core.designsystem.component.HyloFloatingBottomBar
import app.pixelmark.hylo.core.designsystem.component.HyloNavBarItem
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HyloMotionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun spatialPillSpecs_resolveFromMaterialThemeMotionSchemeAndSwitchOnCalmerMotion() {
        var calmerMotion by mutableStateOf(false)
        var observedSpecs: HyloMotion.SpatialPillSpecs? = null
        var expectedLead: Any? = null
        var expectedTrail: Any? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(calmerMotion = calmerMotion, animatePaletteTransition = false) {
                observedSpecs = HyloMotion.spatialPillSpecs()
                expectedLead = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
                expectedTrail = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
                Text("Pill specs")
            }
        }

        composeTestRule.waitForIdle()
        val expressiveSpecs = observedSpecs
        assertNotNull(expressiveSpecs)
        assertEquals(expectedLead, expressiveSpecs!!.lead)
        assertEquals(expectedTrail, expressiveSpecs.trail)
        assertNotEquals(expressiveSpecs.lead, expressiveSpecs.trail)

        composeTestRule.runOnIdle {
            calmerMotion = true
        }
        composeTestRule.waitForIdle()

        val standardSpecs = observedSpecs!!
        assertEquals(expectedLead, standardSpecs.lead)
        assertEquals(expectedTrail, standardSpecs.trail)
        assertNotEquals(expressiveSpecs.lead, standardSpecs.lead)
        assertNotEquals(expressiveSpecs.trail, standardSpecs.trail)
    }

    @Test
    fun disclosureAndAccordionHelpers_fallbackToFadeOnlyUnderCalmerMotion() {
        var calmerMotion by mutableStateOf(false)
        var observedDisclosureEnter: EnterTransition? = null
        var observedDisclosureExit: ExitTransition? = null
        var observedAccordionEnter: EnterTransition? = null
        var observedAccordionExit: ExitTransition? = null
        var expectedFadeIn: EnterTransition? = null
        var expectedFadeOut: ExitTransition? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(calmerMotion = calmerMotion, animatePaletteTransition = false) {
                observedDisclosureEnter = HyloMotion.disclosureEnter()
                observedDisclosureExit = HyloMotion.disclosureExit()
                observedAccordionEnter = HyloMotion.accordionEnter()
                observedAccordionExit = HyloMotion.accordionExit()
                expectedFadeIn = fadeIn(animationSpec = HyloMotion.effectsFast())
                expectedFadeOut = fadeOut(animationSpec = HyloMotion.effectsFast())
                Text("Transitions")
            }
        }

        composeTestRule.waitForIdle()
        assertNotEquals(expectedFadeIn, observedDisclosureEnter)
        assertNotEquals(expectedFadeOut, observedDisclosureExit)
        assertNotEquals(expectedFadeIn, observedAccordionEnter)
        assertNotEquals(expectedFadeOut, observedAccordionExit)

        composeTestRule.runOnIdle {
            calmerMotion = true
        }
        composeTestRule.waitForIdle()

        assertEquals(expectedFadeIn, observedDisclosureEnter)
        assertEquals(expectedFadeOut, observedDisclosureExit)
        assertEquals(expectedFadeIn, observedAccordionEnter)
        assertEquals(expectedFadeOut, observedAccordionExit)
    }

    @Test
    fun floatingBottomBar_switchesTabsUnderBothExpressiveAndCalmerMotion() {
        val navItems = listOf(
            HyloNavBarItem(
                key = "chats",
                label = "Chats",
                selectedIcon = Icons.AutoMirrored.Filled.Chat,
                unselectedIcon = Icons.AutoMirrored.Outlined.Chat,
                testTag = "motion_nav_chats",
            ),
            HyloNavBarItem(
                key = "host",
                label = "Host",
                selectedIcon = Icons.Filled.Dns,
                unselectedIcon = Icons.Outlined.Dns,
                testTag = "motion_nav_host",
            ),
        )
        var calmerMotion by mutableStateOf(false)
        var selectedIndex by mutableIntStateOf(0)

        composeTestRule.setContent {
            HyloExpressiveTheme(calmerMotion = calmerMotion, animatePaletteTransition = false) {
                HyloFloatingBottomBar(
                    items = navItems,
                    selectedIndex = selectedIndex,
                    onSelectIndex = { selectedIndex = it },
                    modifier = Modifier.testTag("motion_floating_bar"),
                )
            }
        }

        composeTestRule.onNodeWithTag("motion_floating_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("motion_nav_host").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, selectedIndex)

        composeTestRule.runOnIdle {
            calmerMotion = true
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("motion_nav_chats").performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, selectedIndex)
    }
}
