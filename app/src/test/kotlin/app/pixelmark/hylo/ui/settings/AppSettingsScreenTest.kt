package app.pixelmark.hylo.ui.settings

import android.content.Context
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import app.pixelmark.hylo.ui.shell.StudioDeckShell
import app.pixelmark.hylo.ui.shell.StudioDeckTestTags
import app.pixelmark.hylo.ui.shell.StudioDeckViewModel
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class AppSettingsScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var prefsScope: CoroutineScope
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private val mountedViewModels = mutableListOf<StudioDeckViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dsFile = File(context.filesDir, "app_settings_test_${System.nanoTime()}.preferences_pb")
        preferencesRepository = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(scope = prefsScope, produceFile = { dsFile }),
        )
    }

    @After
    fun tearDown() {
        mountedViewModels.forEach { it.viewModelScope.cancel() }
        prefsScope.cancel()
        database.close()
    }

    @Test
    fun settingsWorksWithoutConnectedHostAndConsolidatesLinkPreviewsToggle() {
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected),
            connectAction = {},
            reconnectAction = {},
            appContext = context,
        ).also { mountedViewModels += it }

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(
                darkTheme = false,
                paletteSource = state.resolvedPaletteSource,
                amoledBlack = state.preferences.amoledDark,
                calmerMotion = state.preferences.calmerMotion,
            ) {
                StudioDeckShell(
                    uiState = state,
                    onSelectDestination = viewModel::selectDestination,
                    onSelectAgentProfile = viewModel::selectAgentProfile,
                    onOpenAgentSwitcher = viewModel::openAgentSwitcher,
                    onDismissAgentSwitcher = viewModel::dismissAgentSwitcher,
                    onOpenAppearanceSheet = viewModel::openAppearanceSheet,
                    onDismissAppearanceSheet = viewModel::dismissAppearanceSheet,
                    onOpenMachineSheet = viewModel::openMachineDiagnosticsSheet,
                    onDismissMachineSheet = viewModel::dismissMachineDiagnosticsSheet,
                    onOpenSettings = viewModel::openSettings,
                    onSelectSettingsSubScreen = viewModel::selectSettingsSubScreen,
                    onDismissSettings = viewModel::dismissSettings,
                    onSystemReliabilityAction = viewModel::applySystemReliabilityAction,
                    onClearSettingsError = viewModel::clearSettingsError,
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onAppModeChange = viewModel::setAppMode,
                    onChatSettingsAction = viewModel::applyChatSettingsAction,
                    onNotificationSettingsAction = viewModel::applyNotificationSettingsAction,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        // No connected host, yet persistent top-bar Settings button works across every hub
        for (hub in TopLevelDestination.entries) {
            composeTestRule
                .onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${hub.name}")
                .performClick()
            composeTestRule.waitForIdle()
            composeTestRule
                .onNodeWithTag(StudioDeckTestTags.TOP_BAR_SETTINGS_BUTTON)
                .assertIsDisplayed()
                .assertHasClickAction()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }

        // Open AppSettingsScreen from the top bar
        composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_SETTINGS_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.ROOT).assertIsDisplayed()

        // Duplicate top-level link previews toggle, Android 16 System, and top-level Battery optimization are removed
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_LINK_PREVIEWS_SWITCH).assertDoesNotExist()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_ANDROID16_ROW).assertDoesNotExist()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_BATTERY_OPTIMIZATION_ROW).assertDoesNotExist()

        // All 6 local settings entries are accessible without a connected host
        val expectedRows = listOf(
            HostControlTestTags.APP_MODE_ROW,
            HostControlTestTags.APP_APPEARANCE_ROW,
            HostControlTestTags.APP_CHAT_SETTINGS_ROW,
            HostControlTestTags.APP_NOTIFICATIONS_ROW,
            HostControlTestTags.APP_HOME_WIDGETS_ROW,
            HostControlTestTags.APP_ABOUT_ROW,
        )
        expectedRows.forEach { tag ->
            composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
                .performScrollToNode(hasTestTag(tag))
            composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
        }

        // On API 34 (< 36), Live Updates Settings row is absent inside Notifications & background
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_NOTIFICATIONS_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_NOTIFICATIONS_ROW).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_SYSTEM_BATTERY_OPTIMIZATION_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_SYSTEM_BATTERY_OPTIMIZATION_ROW).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_LIVE_UPDATES_ROW).assertDoesNotExist()
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_CATEGORY_BACK).performClick()
        composeTestRule.waitForIdle()

        // AppearanceSheet no longer has duplicate Link previews toggle
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_APPEARANCE_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_APPEARANCE_ROW).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.CALMER_MOTION_SWITCH).assertIsDisplayed()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.LINK_PREVIEWS_SWITCH).assertDoesNotExist()

        // Toggle Calmer Motion on to verify calmer transitions inside AppSettingsScreen sub-screens
        composeTestRule.onNodeWithTag(StudioDeckTestTags.CALMER_MOTION_SWITCH).performClick()
        waitUntil { runBlocking { preferencesRepository.preferences.first().calmerMotion } }
        viewModel.dismissAppearanceSheet()
        composeTestRule.waitForIdle()

        // Canonical Link previews toggle lives in ChatSettingsSubScreen
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_CHAT_SETTINGS_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_CHAT_SETTINGS_ROW).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.CHAT_DEFAULT_LINKS_SWITCH))
        assertTrue(runBlocking { preferencesRepository.preferences.first().linkPreviewsEnabled })
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_DEFAULT_LINKS_SWITCH).performClick()
        waitUntil { runBlocking { !preferencesRepository.preferences.first().linkPreviewsEnabled } }
        assertFalse(runBlocking { preferencesRepository.preferences.first().linkPreviewsEnabled })

        // Back from Chat sub-screen returns to AppSettingsScreen root
        composeTestRule.onNodeWithTag(HostControlTestTags.CONFIG_CATEGORY_BACK).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST).assertIsDisplayed()

        // Back from AppSettingsScreen root closes Settings
        composeTestRule.onNodeWithTag(AppSettingsTestTags.BACK_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.ROOT).assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h900dp")
    fun tabletWideRail_settingsItemOpensAppSettingsScreenAndHubSwitchDismissesIt() {
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected),
            connectAction = {},
            reconnectAction = {},
            appContext = context,
        ).also { mountedViewModels += it }

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(
                darkTheme = false,
                paletteSource = state.resolvedPaletteSource,
                amoledBlack = state.preferences.amoledDark,
                calmerMotion = state.preferences.calmerMotion,
            ) {
                StudioDeckShell(
                    uiState = state,
                    onSelectDestination = viewModel::selectDestination,
                    onSelectAgentProfile = viewModel::selectAgentProfile,
                    onOpenAgentSwitcher = viewModel::openAgentSwitcher,
                    onDismissAgentSwitcher = viewModel::dismissAgentSwitcher,
                    onOpenAppearanceSheet = viewModel::openAppearanceSheet,
                    onDismissAppearanceSheet = viewModel::dismissAppearanceSheet,
                    onOpenMachineSheet = viewModel::openMachineDiagnosticsSheet,
                    onDismissMachineSheet = viewModel::dismissMachineDiagnosticsSheet,
                    onOpenSettings = viewModel::openSettings,
                    onSelectSettingsSubScreen = viewModel::selectSettingsSubScreen,
                    onDismissSettings = viewModel::dismissSettings,
                    onSystemReliabilityAction = viewModel::applySystemReliabilityAction,
                    onClearSettingsError = viewModel::clearSettingsError,
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onAppModeChange = viewModel::setAppMode,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        // Rail exposes Settings (not Appearance)
        composeTestRule.onNodeWithTag(StudioDeckTestTags.RAIL_APPEARANCE_BUTTON).assertDoesNotExist()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.RAIL_SETTINGS_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.ROOT).assertIsDisplayed()
        composeTestRule.onNodeWithText("APP SETTINGS").assertIsDisplayed()

        // Selecting a hub on the rail closes AppSettingsScreen and switches hub
        composeTestRule.onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${TopLevelDestination.ROUTINES.name}")
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.ROOT).assertDoesNotExist()
        assertEquals(TopLevelDestination.ROUTINES, viewModel.uiState.value.currentDestination)
        assertEquals(AppExperienceMode.CLASSIC, viewModel.uiState.value.preferences.appMode)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h800dp")
    fun api36_notificationsAndBackground_showsLiveUpdatesSettingsAndOpensPromotedIntent() {
        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = false) {
                AppSettingsScreen(
                    userPreferences = UserPreferences(),
                    onBack = {},
                    onOpenAppearanceSheet = {},
                    onAppModeChange = {},
                    onChatSettingsAction = {},
                    onNotificationSettingsAction = {},
                    onSystemReliabilityAction = {},
                    initialSubScreen = AppSettingsSubScreen.NOTIFICATIONS,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_LIVE_UPDATES_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_LIVE_UPDATES_ROW)
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        val startedIntent = Shadows.shadowOf(composeTestRule.activity).nextStartedActivity
        assertEquals(
            Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS,
            startedIntent?.action,
        )
    }

    @Test
    fun showInboxInNavSwitch_hidesInboxTabAndFallsBackFromInboxToRoutinesWithoutClosingSettings() {
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected),
            connectAction = {},
            reconnectAction = {},
            appContext = context,
        ).also { mountedViewModels += it }

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(
                darkTheme = false,
                paletteSource = state.resolvedPaletteSource,
                amoledBlack = state.preferences.amoledDark,
                calmerMotion = state.preferences.calmerMotion,
            ) {
                StudioDeckShell(
                    uiState = state,
                    onSelectDestination = viewModel::selectDestination,
                    onSelectAgentProfile = viewModel::selectAgentProfile,
                    onOpenAgentSwitcher = viewModel::openAgentSwitcher,
                    onDismissAgentSwitcher = viewModel::dismissAgentSwitcher,
                    onOpenAppearanceSheet = viewModel::openAppearanceSheet,
                    onDismissAppearanceSheet = viewModel::dismissAppearanceSheet,
                    onOpenMachineSheet = viewModel::openMachineDiagnosticsSheet,
                    onDismissMachineSheet = viewModel::dismissMachineDiagnosticsSheet,
                    onOpenSettings = viewModel::openSettings,
                    onSelectSettingsSubScreen = viewModel::selectSettingsSubScreen,
                    onDismissSettings = viewModel::dismissSettings,
                    onShowInboxTabInNavChange = viewModel::setShowInboxTabInNav,
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onAppModeChange = viewModel::setAppMode,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(5, viewModel.uiState.value.visibleDestinations.size)
        assertTrue(TopLevelDestination.INBOX in viewModel.uiState.value.visibleDestinations)

        composeTestRule
            .onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${TopLevelDestination.INBOX.name}")
            .assertIsDisplayed()
            .performClick()
        waitUntil { viewModel.uiState.value.currentDestination == TopLevelDestination.INBOX }

        composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_SETTINGS_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_SHOW_INBOX_NAV_SWITCH))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_SHOW_INBOX_NAV_SWITCH).performClick()

        waitUntil {
            !viewModel.uiState.value.preferences.showInboxTabInNav &&
                viewModel.uiState.value.currentDestination == TopLevelDestination.ROUTINES
        }
        assertTrue(viewModel.uiState.value.isSettingsOpen)
        assertFalse(TopLevelDestination.INBOX in viewModel.uiState.value.visibleDestinations)

        composeTestRule.onNodeWithTag(AppSettingsTestTags.BACK_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${TopLevelDestination.INBOX.name}")
            .assertDoesNotExist()
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(25L)
        }
        throw AssertionError("Timed out waiting for condition")
    }
}
