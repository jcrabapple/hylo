package app.pixelmark.hylo.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h700dp")
class EssentialsM3ePrimitivesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun floatingBottomBar_rendersAt320dpWith48dpTargetsAndSwitchesSelection() {
        val navItems = listOf(
            HyloNavBarItem(
                key = "chats",
                label = "Chats",
                selectedIcon = Icons.AutoMirrored.Filled.Chat,
                unselectedIcon = Icons.AutoMirrored.Outlined.Chat,
                testTag = "nav_CHATS",
            ),
            HyloNavBarItem(
                key = "agents",
                label = "Agents",
                selectedIcon = Icons.Filled.Hub,
                unselectedIcon = Icons.Outlined.Hub,
                testTag = "nav_AGENTS",
            ),
            HyloNavBarItem(
                key = "routines",
                label = "Routines",
                selectedIcon = Icons.Filled.Schedule,
                unselectedIcon = Icons.Outlined.Schedule,
                testTag = "nav_ROUTINES",
            ),
            HyloNavBarItem(
                key = "host",
                label = "Host",
                selectedIcon = Icons.Filled.Dns,
                unselectedIcon = Icons.Outlined.Dns,
                testTag = "nav_HOST",
            ),
        )
        var selectedIndex by mutableIntStateOf(0)

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HyloFloatingBottomBar(
                    items = navItems,
                    selectedIndex = selectedIndex,
                    onSelectIndex = { selectedIndex = it },
                    modifier = Modifier.testTag("floating_bar"),
                )
            }
        }

        composeTestRule.onNodeWithTag("floating_bar").assertIsDisplayed()
        navItems.forEach { item ->
            composeTestRule
                .onNodeWithTag(item.testTag!!)
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }

        composeTestRule.onNodeWithTag("nav_HOST").performClick()
        composeTestRule.waitForIdle()
        assertEquals(3, selectedIndex)
    }

    @Test
    fun expandableSection_displaysCountBadgeAndTogglesBodyVisibility() {
        var expanded by mutableStateOf(false)

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HyloExpandableSection(
                    title = "Top Tools",
                    itemCount = 4,
                    expanded = expanded,
                    onToggleExpand = { expanded = !expanded },
                    icon = Icons.Rounded.Tune,
                ) {
                    HyloSegmentedCardItem {
                        Text(
                            text = "terminal · 42",
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithText("Top Tools").assertIsDisplayed()
        composeTestRule.onNodeWithText("4").assertIsDisplayed()
        composeTestRule.onNodeWithText("terminal · 42").assertDoesNotExist()

        composeTestRule.onNodeWithText("Top Tools").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("terminal · 42").assertIsDisplayed()
    }

    @Test
    fun connectedButtonGroup_exposesRadioRoleAndSelectsOption() {
        val options = listOf("7d", "30d", "90d")
        var selected by mutableStateOf("30d")

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                HyloConnectedButtonGroup(
                    items = options,
                    selectedItem = selected,
                    onSelect = { selected = it },
                    labelProvider = { it },
                    itemTestTag = { "opt_$it" },
                )
            }
        }

        composeTestRule
            .onNodeWithTag("opt_7d")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .performClick()

        composeTestRule.waitForIdle()
        assertEquals("7d", selected)
    }

    @Test
    fun segmentedCardGroupAndSegmentedDropdownMenu_dispatchClicks() {
        var cardClicks by mutableIntStateOf(0)
        var menuClicks by mutableIntStateOf(0)
        var menuExpanded by mutableStateOf(false)

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                Column {
                    HyloSegmentedCardGroup {
                        HyloSegmentedCardItem(
                            onClick = { cardClicks++ },
                            modifier = Modifier.testTag("card_item"),
                        ) {
                            Text("Row 1", modifier = Modifier.padding(12.dp))
                        }
                    }

                    Box {
                        Button(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("open_menu"),
                        ) {
                            Text("Menu")
                        }
                        HyloSegmentedDropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            HyloSegmentedMenuItem(
                                text = "Rename item",
                                icon = Icons.Rounded.Edit,
                                onClick = {
                                    menuExpanded = false
                                    menuClicks++
                                },
                                modifier = Modifier.testTag("menu_rename"),
                            )
                        }
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("card_item").performClick()
        composeTestRule.onNodeWithTag("open_menu").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("menu_rename").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, cardClicks)
        assertEquals(1, menuClicks)
    }

    @Test
    fun categoryIconBadge_usesDistinctHarmonizedTintsInLightAndDarkModes() {
        val (lightAgentBg, lightAgentFg) = resolveCategoryBadgeColors("agent", isLight = true)
        val (lightSecurityBg, _) = resolveCategoryBadgeColors("security", isLight = true)
        val (darkAgentBg, darkAgentFg) = resolveCategoryBadgeColors("agent", isLight = false)
        assertNotEquals(lightAgentBg, lightSecurityBg)
        assertNotEquals(lightAgentBg, darkAgentBg)
        assertNotEquals(lightAgentFg, darkAgentFg)

        var darkMode by mutableStateOf(false)
        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = darkMode, animatePaletteTransition = false) {
                Row {
                    HyloCategoryIconBadge(
                        categoryKey = "agent",
                        icon = Icons.Rounded.Memory,
                        modifier = Modifier.testTag("badge_agent"),
                    )
                    HyloCategoryIconBadge(
                        categoryKey = "security",
                        icon = Icons.Rounded.Security,
                        modifier = Modifier.testTag("badge_security"),
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("badge_agent").assertIsDisplayed()
        composeTestRule.onNodeWithTag("badge_security").assertIsDisplayed()

        darkMode = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("badge_agent").assertIsDisplayed()
        composeTestRule.onNodeWithTag("badge_security").assertIsDisplayed()
    }

    @Test
    fun backdropState_invalidateIncrementsDrawTick() {
        var latestTick = -1L

        composeTestRule.setContent {
            val backdropState = rememberHyloBackdropState()
            latestTick = backdropState.drawTick
            Button(
                onClick = { backdropState.invalidate() },
                modifier = Modifier.testTag("invalidate_backdrop"),
            ) {
                Text("Invalidate")
            }
        }

        val initialTick = latestTick
        composeTestRule.onNodeWithTag("invalidate_backdrop").performClick()
        composeTestRule.waitForIdle()
        assertEquals(initialTick + 1L, latestTick)
    }

    @Test
    fun floatingBottomBarAndComposerBar_renderWithFrostedBackdropState() {
        val navItems = listOf(
            HyloNavBarItem(
                key = "chats",
                label = "Chats",
                selectedIcon = Icons.AutoMirrored.Filled.Chat,
                unselectedIcon = Icons.AutoMirrored.Outlined.Chat,
                testTag = "frosted_nav_CHATS",
            ),
            HyloNavBarItem(
                key = "host",
                label = "Host",
                selectedIcon = Icons.Filled.Dns,
                unselectedIcon = Icons.Outlined.Dns,
                testTag = "frosted_nav_HOST",
            ),
        )
        var selectedIndex by mutableIntStateOf(0)

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                val backdropState = rememberHyloBackdropState()
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .hyloBackdropSource(state = backdropState),
                    ) {
                        Text("Backdrop scroll item", modifier = Modifier.padding(16.dp))
                    }
                    HyloFloatingComposerBar(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(16.dp)
                            .testTag("frosted_composer"),
                        backdropState = backdropState,
                    ) {
                        Text("Ask Default...", modifier = Modifier.padding(8.dp))
                    }
                    Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                        HyloFloatingBottomBar(
                            items = navItems,
                            selectedIndex = selectedIndex,
                            onSelectIndex = { selectedIndex = it },
                            modifier = Modifier.testTag("frosted_bar"),
                            backdropState = backdropState,
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("frosted_composer").assertIsDisplayed()
        composeTestRule.onNodeWithText("Ask Default...").assertIsDisplayed()
        composeTestRule.onNodeWithTag("frosted_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("frosted_nav_HOST").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, selectedIndex)
    }

    @Test
    fun centeredSegmentedMenu_rendersInDialogWithHeaderSpotlightAndActions() {
        var expanded by mutableStateOf(true)
        var actionClicks by mutableIntStateOf(0)
        var spotlightDuringOpen: Any? = null

        composeTestRule.setContent {
            HyloExpressiveTheme(animatePaletteTransition = false) {
                spotlightDuringOpen = LocalHyloSpotlightMenuState.current.activeKey
                HyloCenteredSegmentedMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    title = "Gateway Throughput",
                    subtitle = "@default · 4 msgs",
                    spotlightKey = "sess_1",
                    modifier = Modifier.testTag("centered_menu"),
                ) {
                    HyloSegmentedMenuItem(
                        text = "Rename",
                        icon = Icons.Rounded.Edit,
                        onClick = {
                            expanded = false
                            actionClicks += 1
                        },
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNode(isDialog()).assertIsDisplayed()
        composeTestRule.onNodeWithTag("centered_menu").assertIsDisplayed()
        composeTestRule.onNodeWithText("Gateway Throughput").assertIsDisplayed()
        composeTestRule.onNodeWithText("@default · 4 msgs").assertIsDisplayed()
        assertEquals("sess_1", spotlightDuringOpen)

        composeTestRule.onNodeWithText("Rename").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, actionClicks)
        composeTestRule.onNodeWithTag("centered_menu").assertDoesNotExist()
        assertEquals(null, spotlightDuringOpen)
    }

    @Test
    fun darkAndAmoledThemes_provideLightContentColorAcrossContainers() {
        var amoledBlack by mutableStateOf(false)
        var rootContentColor = Color.Unspecified
        var groupContentColor = Color.Unspecified
        var cardItemContentColor = Color.Unspecified
        var alphaRowContentColor = Color.Unspecified

        composeTestRule.setContent {
            HyloExpressiveTheme(
                darkTheme = true,
                amoledBlack = amoledBlack,
                animatePaletteTransition = false,
            ) {
                rootContentColor = LocalContentColor.current
                Column {
                    HyloConnectedButtonGroup(
                        items = listOf("7d", "30d"),
                        selectedItem = "7d",
                        onSelect = {},
                        labelProvider = { it },
                        itemTestTag = { "dark_opt_$it" },
                    )
                    HyloSegmentedCardGroup {
                        groupContentColor = LocalContentColor.current
                        HyloSegmentedCardItem {
                            cardItemContentColor = LocalContentColor.current
                            Text("Dark Card Item", modifier = Modifier.padding(12.dp))
                        }
                    }
                    HyloRichSegmentedCard(
                        index = 0,
                        count = 1,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                    ) {
                        alphaRowContentColor = LocalContentColor.current
                        Text("Unread Inbox Item", modifier = Modifier.padding(12.dp))
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        assertTrue("Expected light root ink in dark theme, got $rootContentColor", rootContentColor.luminance() > 0.5f)
        assertTrue("Expected light group ink in dark theme, got $groupContentColor", groupContentColor.luminance() > 0.5f)
        assertTrue("Expected light item ink in dark theme, got $cardItemContentColor", cardItemContentColor.luminance() > 0.5f)
        assertTrue("Expected light alpha row ink in dark theme, got $alphaRowContentColor", alphaRowContentColor.luminance() > 0.5f)
        composeTestRule.onNodeWithTag("dark_opt_7d").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dark_opt_30d").assertIsDisplayed()

        amoledBlack = true
        composeTestRule.waitForIdle()
        assertTrue("Expected light root ink in AMOLED theme, got $rootContentColor", rootContentColor.luminance() > 0.5f)
        assertTrue("Expected light item ink in AMOLED theme, got $cardItemContentColor", cardItemContentColor.luminance() > 0.5f)
    }

    @Test
    fun segmentedListGroup_rendersNativeSegmentedListItemsAcrossLightDarkAndAmoled() {
        var darkTheme by mutableStateOf(false)
        var amoledBlack by mutableStateOf(false)
        var clicks by mutableIntStateOf(0)
        var checked by mutableStateOf(false)

        composeTestRule.setContent {
            HyloExpressiveTheme(
                darkTheme = darkTheme,
                amoledBlack = amoledBlack,
                animatePaletteTransition = false,
            ) {
                HyloSegmentedListGroup {
                    SegmentedListItem(
                        onClick = { clicks++ },
                        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                        colors = HyloSegmentedListDefaults.colors(),
                        modifier = Modifier
                            .hyloSegmentedListItem(index = 0, count = 2)
                            .testTag("native_seg_action"),
                        supportingContent = { Text("Opens settings") },
                    ) {
                        Text("Action row")
                    }
                    SegmentedListItem(
                        checked = checked,
                        onCheckedChange = { checked = it },
                        shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                        colors = HyloSegmentedListDefaults.colors(),
                        modifier = Modifier
                            .hyloSegmentedListItem(index = 1, count = 2)
                            .testTag("native_seg_toggle"),
                    ) {
                        Text("Toggle row")
                    }
                }
            }
        }

        // Light theme
        composeTestRule
            .onNodeWithTag("native_seg_action")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule
            .onNodeWithTag("native_seg_toggle")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, clicks)
        assertTrue(checked)

        // Dark theme
        darkTheme = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("native_seg_action").assertIsDisplayed()
        composeTestRule.onNodeWithTag("native_seg_toggle").assertIsDisplayed()

        // AMOLED Black theme
        amoledBlack = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("native_seg_action").assertIsDisplayed()
        composeTestRule.onNodeWithTag("native_seg_toggle").assertIsDisplayed()
    }

    @Test
    fun segmentedDropdownMenu_supportsLabeledSectionsAndTrailingBadges() {
        var switchClicks = 0
        var deleteClicks = 0
        var expanded by mutableStateOf(false)

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = false) {
                Box {
                    Button(
                        onClick = { expanded = true },
                        modifier = Modifier.testTag("open_sectioned_menu"),
                    ) {
                        Text("Open")
                    }
                    HyloSegmentedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                    ) {
                        HyloSegmentedMenuSection(
                            title = "View",
                            showTopDivider = false,
                            headerTestTag = "section_view",
                        ) {
                            HyloSegmentedMenuItem(
                                text = "Starred in chat",
                                icon = Icons.Rounded.Edit,
                                trailingBadge = "3",
                                onClick = { expanded = false },
                            )
                        }
                        HyloSegmentedMenuSection(
                            title = "Agent & context",
                            showTopDivider = true,
                            headerTestTag = "section_agent",
                        ) {
                            HyloSegmentedMenuItem(
                                text = "Switch agent",
                                icon = Icons.Rounded.Edit,
                                onClick = {
                                    expanded = false
                                    switchClicks++
                                },
                            )
                        }
                        HyloSegmentedMenuSection(
                            title = "Danger",
                            showTopDivider = true,
                            headerTestTag = "section_danger",
                        ) {
                            HyloSegmentedMenuItem(
                                text = "Delete",
                                icon = Icons.Rounded.Edit,
                                isDestructive = true,
                                onClick = {
                                    expanded = false
                                    deleteClicks++
                                },
                            )
                        }
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("open_sectioned_menu").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("section_view").assertIsDisplayed()
        composeTestRule.onNodeWithText("VIEW").assertIsDisplayed()
        composeTestRule.onNodeWithTag("section_agent").assertIsDisplayed()
        composeTestRule.onNodeWithText("AGENT & CONTEXT").assertIsDisplayed()
        composeTestRule.onNodeWithTag("section_danger").assertIsDisplayed()
        composeTestRule.onNodeWithText("DANGER").assertIsDisplayed()
        composeTestRule.onNodeWithText("Starred in chat").assertIsDisplayed()
        composeTestRule.onNodeWithText("3").assertIsDisplayed()
        composeTestRule.onNodeWithText("Switch agent").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, switchClicks)

        composeTestRule.onNodeWithTag("open_sectioned_menu").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Delete").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, deleteClicks)
    }
}
