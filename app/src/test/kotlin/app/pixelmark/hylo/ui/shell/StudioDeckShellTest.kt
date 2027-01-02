package app.pixelmark.hylo.ui.shell

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.MainActivity
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.color.HyloPaletteEngine
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.core.security.LoopbackPkceServer
import app.pixelmark.hylo.system.intent.HyloSystemAction
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import app.pixelmark.hylo.ui.onboarding.OnboardingViewModel
import app.pixelmark.hylo.ui.settings.AppSettingsSubScreen
import app.pixelmark.hylo.ui.settings.AppSettingsTestTags
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class StudioDeckShellTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: HyloDatabase
    private lateinit var prefsScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var preferencesRepository: HyloPreferencesRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = HyloDatabase.buildInMemory(context)
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val prefsFile = File(tempFolder.newFolder("datastore"), "test_user_prefs.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(
            scope = prefsScope,
            produceFile = { prefsFile },
        )
        preferencesRepository = HyloPreferencesRepository(dataStore)
    }

    @After
    fun tearDown() {
        prefsScope.cancel()
        database.close()
    }

    private fun awaitMainLooper(
        timeoutMillis: Long = 5_000,
        predicate: () -> Boolean,
    ) {
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            predicate()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }

    private suspend fun seedPrimaryMachineAndAgents(
        displayName: String = "studio-host",
    ): MachineEntity {
        val machine = MachineEntity(
            machineId = "machine-1",
            displayName = displayName,
            baseUrl = "https://hermes.snakepit.us",
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = false,
            activeProfileName = "default",
            isPrimary = true,
            lastConnectedAtEpochMs = 1_797_270_000_000L,
            createdAtEpochMs = 1_797_260_000_000L,
        )
        database.machineDao().upsertAsPrimary(machine)
        database.agentProfileDao().upsertAll(
            listOf(
                AgentProfileEntity(
                    machineId = machine.machineId,
                    profileName = "default",
                    displayName = "Default",
                    description = "Primary generalist profile",
                    modelName = "claude-opus-4-6",
                    providerName = "anthropic",
                    seedColorArgb = HyloColorTokens.IrisRelay.toArgb(),
                    shapeId = "COOKIE_9",
                    isActiveOnHost = true,
                    updatedAtEpochMs = 1_797_270_000_000L,
                ),
                AgentProfileEntity(
                    machineId = machine.machineId,
                    profileName = "researcher",
                    displayName = "Researcher",
                    description = "Deep research specialist",
                    modelName = "gemini-3-pro",
                    providerName = "google",
                    seedColorArgb = HyloColorTokens.JadeCanopy.toArgb(),
                    shapeId = "CLOVER_4",
                    isActiveOnHost = false,
                    updatedAtEpochMs = 1_797_270_000_000L,
                ),
            ),
        )
        return machine
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun compactWidth360dp_rendersShortNavigationBarHidesWideRailAndNavigatesFourEmptyHubs() {
        val machine = runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = machine.machineId),
        )
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(
                darkTheme = false,
                paletteSource = state.resolvedPaletteSource,
                amoledBlack = state.preferences.amoledDark,
                calmerMotion = state.preferences.calmerMotion,
                animatePaletteTransition = false,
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
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                )
            }
        }

        awaitMainLooper { viewModel.uiState.value.primaryMachine != null }

        // Compact 360dp shows ShortNavigationBar and hides WideNavigationRail
        composeTestRule.onNodeWithTag(StudioDeckTestTags.SHORT_NAV).assertIsDisplayed()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.WIDE_RAIL).assertDoesNotExist()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.CONNECTION_BANNER).assertDoesNotExist()

        // Detached top bar enforces >= 48.dp touch bounds on leading pill and trailing avatar
        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.MACHINE_CONNECTION_PILL)
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        composeTestRule
            .onNodeWithContentDescription("Active agent: Default. Switch agent")
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        // Verify Chats empty hub copy
        composeTestRule.onNodeWithText("Ready when you are").assertIsDisplayed()

        // Navigate across Agents, Routines, and Host hubs and verify exact Atelier Switchboard copy
        composeTestRule.onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${TopLevelDestination.AGENTS.name}")
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("2 profiles synced").assertIsDisplayed()

        composeTestRule.onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${TopLevelDestination.ROUTINES.name}")
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Schedules stand by").assertIsDisplayed()
        composeTestRule.onNodeWithText("hermes-gateway-v1").assertIsDisplayed()

        composeTestRule.onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${TopLevelDestination.HOST.name}")
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Appearance & motion").assertIsDisplayed()
        composeTestRule.onNodeWithText("Add machine").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h700dp")
    fun ultraCompact320dp_detachedTopBarSlotsNeverOverlapAndPreserve48dpTargets() {
        val machine = runBlocking {
            seedPrimaryMachineAndAgents(displayName = "workstation-tailscale-prod.snakepit.ts.net")
        }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = machine.machineId),
        )
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )
        viewModel.selectDestination(TopLevelDestination.ROUTINES)

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(animatePaletteTransition = false) {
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
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                )
            }
        }

        awaitMainLooper { viewModel.uiState.value.primaryMachine != null }

        val pillBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.MACHINE_CONNECTION_PILL)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot
        val titleBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.HUB_TITLE)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.TOP_BAR_ACTIVE_AGENT_SUBTITLE)
            .assertIsDisplayed()
        val avatarBounds = composeTestRule
            .onNodeWithContentDescription("Active agent: Default. Switch agent")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot
        val settingsBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.TOP_BAR_SETTINGS_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot

        assertTrue(
            "Expected machine pill (${pillBounds.right}) not to overlap center hub title (${titleBounds.left})",
            pillBounds.right <= titleBounds.left + 0.5f,
        )
        assertTrue(
            "Expected center hub title (${titleBounds.right}) not to overlap settings button (${settingsBounds.left})",
            titleBounds.right <= settingsBounds.left + 0.5f,
        )
        assertTrue(
            "Expected settings button (${settingsBounds.right}) not to overlap agent avatar (${avatarBounds.left})",
            settingsBounds.right <= avatarBounds.left + 0.5f,
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h700dp")
    fun ultraCompact320dp_classicModeChatsBalancesLeadingAndTrailingButtonsWithoutOverlap() {
        val machine = runBlocking {
            seedPrimaryMachineAndAgents(displayName = "studio-host")
        }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = machine.machineId),
        )
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(animatePaletteTransition = false) {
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
                    onOpenSettings = { viewModel.openSettings() },
                    onSelectSettingsSubScreen = viewModel::selectSettingsSubScreen,
                    onDismissSettings = viewModel::dismissSettings,
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                )
            }
        }

        awaitMainLooper { viewModel.uiState.value.primaryMachine != null }

        val pillBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.MACHINE_CONNECTION_PILL)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot
        val guideBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.TOP_BAR_MODE_GUIDE_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot
        val titleBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.HUB_TITLE)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val settingsBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.TOP_BAR_SETTINGS_BUTTON)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot
        val avatarBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.TOP_BAR_AVATAR)
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot

        assertTrue(pillBounds.right <= guideBounds.left + 0.5f)
        assertTrue(guideBounds.right <= titleBounds.left + 0.5f)
        assertTrue(titleBounds.right <= settingsBounds.left + 0.5f)
        assertTrue(settingsBounds.right <= avatarBounds.left + 0.5f)

        val topBarCenter = (pillBounds.left + avatarBounds.right) / 2f
        assertTrue(
            "Expected Chats title centered symmetrically on 320dp (topBarCenter=$topBarCenter, titleCenter=${titleBounds.center.x})",
            kotlin.math.abs(topBarCenter - titleBounds.center.x) <= 1.5f,
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h900dp")
    fun expandedWidth840dp_rendersWideNavigationRailHidesShortNavAndSupportsRailControls() {
        val machine = runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = machine.machineId),
        )
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(animatePaletteTransition = false) {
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
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                )
            }
        }

        awaitMainLooper { viewModel.uiState.value.primaryMachine != null }

        composeTestRule.onNodeWithTag(StudioDeckTestTags.WIDE_RAIL).assertIsDisplayed()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.SHORT_NAV).assertDoesNotExist()

        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.RAIL_TOGGLE_BUTTON)
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.RAIL_SETTINGS_BUTTON)
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        // Verify symmetric hub title centering across balanced outer slots on >= 600dp
        val pillBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.MACHINE_CONNECTION_PILL)
            .fetchSemanticsNode()
            .boundsInRoot
        val titleBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.HUB_TITLE)
            .fetchSemanticsNode()
            .boundsInRoot
        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.TOP_BAR_ACTIVE_AGENT_SUBTITLE)
            .assertIsDisplayed()
        val avatarBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.TOP_BAR_AVATAR)
            .fetchSemanticsNode()
            .boundsInRoot
        val topBarCenter = (pillBounds.left + avatarBounds.right) / 2f
        val titleCenter = titleBounds.center.x
        assertTrue(
            "Expected hub title centered symmetrically on 840dp (topBarCenter=$topBarCenter, titleCenter=$titleCenter)",
            kotlin.math.abs(topBarCenter - titleCenter) <= 1.5f,
        )

        // Verify singular pluralization ("1 profile synced") when host has a single profile
        runBlocking {
            database.agentProfileDao().deleteProfilesNotIn(machine.machineId, listOf("default"))
        }
        awaitMainLooper { viewModel.uiState.value.profiles.size == 1 }
        composeTestRule.onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${TopLevelDestination.AGENTS.name}")
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("1 profile synced").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun reauthRequiredAndReconnectingStates_showNonBlockingBannerWhileKeepingCachedHubsInteractive() {
        val machine = runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.ReauthRequired(
                machineId = machine.machineId,
                reason = "Refresh token expired. Sign in again.",
            ),
        )
        val reconnectClicks = AtomicInteger(0)
        val reauthMachineRequested = AtomicReference<MachineEntity?>(null)

        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = { reconnectClicks.incrementAndGet() },
        )

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(animatePaletteTransition = false) {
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
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = { target -> reauthMachineRequested.set(target) },
                    onRequestAddMachine = {},
                )
            }
        }

        awaitMainLooper { viewModel.uiState.value.primaryMachine != null }

        // Inline non-blocking ReauthRequired banner renders with >= 48.dp "Sign in again" CTA
        composeTestRule.onNodeWithTag(StudioDeckTestTags.CONNECTION_BANNER).assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.BANNER_REAUTH_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(machine.machineId, reauthMachineRequested.get()?.machineId)

        // Cached hubs remain completely interactive beneath the banner
        composeTestRule.onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${TopLevelDestination.AGENTS.name}")
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("2 profiles synced").assertIsDisplayed()

        // Transitioning to Reconnecting switches CTA to one-tap "Reconnect"
        connectionFlow.value = ConnectionStatus.Reconnecting(
            machineId = machine.machineId,
            attempt = 2,
            lastError = "Socket closed",
        )
        awaitMainLooper { viewModel.uiState.value.connectionStatus is ConnectionStatus.Reconnecting }

        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.BANNER_RECONNECT_BUTTON)
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, reconnectClicks.get())
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun selectingSiblingAgentInSwitcherSheet_updatesActiveProfileShiftsHctPaletteAndTogglesCalmerMotion() {
        val machine = runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = machine.machineId),
        )
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )

        var observedPrimary: Color = Color.Unspecified
        var observedMotionScheme: MotionScheme? = null

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(
                darkTheme = false,
                paletteSource = state.resolvedPaletteSource,
                amoledBlack = state.preferences.amoledDark,
                calmerMotion = state.preferences.calmerMotion,
            ) {
                observedPrimary = MaterialTheme.colorScheme.primary
                observedMotionScheme = MaterialTheme.motionScheme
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
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                )
            }
        }

        awaitMainLooper {
            viewModel.uiState.value.primaryMachine != null &&
                viewModel.uiState.value.profiles.size == 2
        }

        val expectedIrisPrimary = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.IrisRelay,
            darkTheme = false,
            amoledBlack = false,
        ).primary
        val expectedJadePrimary = HyloPaletteEngine.buildColorScheme(
            seed = HyloColorTokens.JadeCanopy,
            darkTheme = false,
            amoledBlack = false,
        ).primary
        assertNotEquals(expectedIrisPrimary, expectedJadePrimary)
        assertEquals(expectedIrisPrimary, observedPrimary)
        assertEquals(MotionScheme.expressive(), observedMotionScheme)

        // Open AgentSwitcherSheet from trailing AgentPolygonAvatar
        composeTestRule
            .onNodeWithContentDescription("Active agent: Default. Switch agent")
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.AGENT_SWITCHER_SHEET_HEADER)
            .assertIsDisplayed()

        // AgentSwitcherSheet is focused on agent switching — no Appearance & motion footer
        composeTestRule
            .onNodeWithText("Appearance & motion")
            .assertDoesNotExist()
        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.CALMER_MOTION_SWITCH)
            .assertDoesNotExist()

        // Select sibling agent "researcher" (JadeCanopy HCT seed)
        composeTestRule
            .onNodeWithTag("${StudioDeckTestTags.AGENT_ROW_PREFIX}researcher")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        awaitMainLooper {
            viewModel.uiState.value.activeProfileName == "researcher"
        }

        assertEquals(expectedJadePrimary, observedPrimary)
        composeTestRule
            .onNodeWithContentDescription("Active agent: Researcher. Switch agent")
            .assertIsDisplayed()

        runBlocking {
            assertEquals("researcher", database.machineDao().getPrimaryMachine()?.activeProfileName)
        }
    }

    @Test
    fun mainActivity_authCompleteDeepLinkMatcher_acceptsCanonicalBounceAndRejectsUnrelatedIntents() {
        val validBounce = Intent(Intent.ACTION_VIEW, Uri.parse("hylo://auth-complete"))
        assertTrue(MainActivity.isAuthCompleteIntent(validBounce))

        val wrongHost = Intent(Intent.ACTION_VIEW, Uri.parse("hylo://other-route"))
        assertFalse(MainActivity.isAuthCompleteIntent(wrongHost))

        val wrongScheme = Intent(Intent.ACTION_VIEW, Uri.parse("https://auth-complete"))
        assertFalse(MainActivity.isAuthCompleteIntent(wrongScheme))

        assertFalse(MainActivity.isAuthCompleteIntent(null))
    }

    @Test
    fun onboardingOverlayRequests_surviveIdempotentReapplicationAcrossRotationWithoutWipingDraft() {
        val machine = runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = machine.machineId),
        )
        val deckViewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )
        val collectJob = prefsScope.launch {
            deckViewModel.uiState.collect {}
        }

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator()
        val okHttp = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(okHttp, vault, validator)
        val restClient = HermesGatewayRestClient(okHttp, vault, validator, refreshCoordinator)
        val sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttp,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = prefsScope,
        )
        val onboardingViewModel = OnboardingViewModel(
            restClient = restClient,
            endpointSecurityValidator = validator,
            loopbackPkceServer = LoopbackPkceServer(),
            credentialVault = vault,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
        )

        // Initial cold-start null request is idempotent across rotation after user types a draft URL
        onboardingViewModel.applyOverlayRequest(requestId = null, existingMachine = null)
        onboardingViewModel.onUrlChanged("https://draft.snakepit.us")
        onboardingViewModel.applyOverlayRequest(requestId = null, existingMachine = null)
        assertEquals("https://draft.snakepit.us", onboardingViewModel.uiState.value.urlInput)

        // Explicit Reauth request configures for target machine and stays idempotent across rotation
        deckViewModel.requestReauth(machine)
        awaitMainLooper { deckViewModel.uiState.value.onboardingOverlay != null }
        val reauthReq = deckViewModel.uiState.value.onboardingOverlay as OnboardingOverlayRequest.ReauthMachine
        onboardingViewModel.applyOverlayRequest(
            requestId = reauthReq.requestId,
            existingMachine = reauthReq.machine,
        )
        assertEquals(machine.machineId, onboardingViewModel.uiState.value.reauthMachineId)
        assertEquals(machine.baseUrl, onboardingViewModel.uiState.value.urlInput)

        onboardingViewModel.onUrlChanged("https://edited-reauth.snakepit.us")
        onboardingViewModel.applyOverlayRequest(
            requestId = reauthReq.requestId,
            existingMachine = reauthReq.machine,
        )
        assertEquals("https://edited-reauth.snakepit.us", onboardingViewModel.uiState.value.urlInput)

        // Dismissing overlay clears StudioDeckUiState.onboardingOverlay cleanly
        deckViewModel.dismissOnboardingOverlay()
        awaitMainLooper { deckViewModel.uiState.value.onboardingOverlay == null }
        collectJob.cancel()
        sessionEngine.disconnect()
    }

    @Test
    fun removeMachine_disconnectsClearsVaultDeletesMachineAndPromotesNextPrimary() {
        val m1 = MachineEntity(
            machineId = "m-rm-1",
            displayName = "Host One",
            baseUrl = "https://one.snakepit.us",
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = false,
            activeProfileName = "default",
            isPrimary = true,
            lastConnectedAtEpochMs = 1_700_000_000_000L,
            createdAtEpochMs = 1_700_000_000_000L,
        )
        val m2 = MachineEntity(
            machineId = "m-rm-2",
            displayName = "Host Two",
            baseUrl = "https://two.snakepit.us",
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = false,
            activeProfileName = "default",
            isPrimary = false,
            lastConnectedAtEpochMs = 1_700_000_001_000L,
            createdAtEpochMs = 1_700_000_001_000L,
        )
        runBlocking {
            database.machineDao().upsertAsPrimary(m1)
            database.machineDao().upsert(m2)
        }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = m1.machineId),
        )
        var disconnectCalls = 0
        val clearedIds = mutableListOf<String>()
        val switchedIds = mutableListOf<String>()
        val deckViewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = { switchedIds.add(it) },
            reconnectAction = {},
            disconnectAction = { disconnectCalls++ },
            onClearMachineCredentials = { clearedIds.add(it) },
        )

        deckViewModel.removeMachine(m1.machineId)
        awaitMainLooper {
            switchedIds.contains("m-rm-2") &&
                runBlocking { database.machineDao().getMachineById(m1.machineId) == null }
        }

        assertEquals(1, disconnectCalls)
        assertEquals(listOf("m-rm-1"), clearedIds)
        val promoted = runBlocking { database.machineDao().getMachineById(m2.machineId) }
        assertTrue("Remaining machine should be promoted to primary", promoted?.isPrimary == true)
        assertEquals("m-rm-2", switchedIds.last())
        assertEquals(1, switchedIds.count { it == "m-rm-2" })
    }

    @Test
    fun pendingSystemAction_queuesAndConsumesIdempotently() {
        runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected)
        val deckViewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )

        deckViewModel.submitSystemAction(HyloSystemAction.SelectDestination(TopLevelDestination.HOST))
        val queued = deckViewModel.pendingSystemAction.value
        assertEquals(HyloSystemAction.SelectDestination(TopLevelDestination.HOST), queued?.action)

        // Mismatched eventId does not clear the queued action
        deckViewModel.consumeSystemAction(-999L)
        assertEquals(queued, deckViewModel.pendingSystemAction.value)

        // Matching eventId consumes cleanly
        deckViewModel.consumeSystemAction(queued!!.eventId)
        assertEquals(null, deckViewModel.pendingSystemAction.value)
    }

    @Test
    fun destinationSelection_persistsAndRestoresViaSavedStateHandle() {
        runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected)
        val savedStateHandle = SavedStateHandle(
            mapOf("studio_destination" to TopLevelDestination.ROUTINES.name),
        )
        val deckViewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
            savedStateHandle = savedStateHandle,
        )

        assertEquals(TopLevelDestination.ROUTINES, deckViewModel.uiState.value.currentDestination)
        val collectJob = prefsScope.launch {
            deckViewModel.uiState.collect { }
        }
        try {
            awaitMainLooper {
                deckViewModel.uiState.value.isInitialLoadComplete
            }
            assertEquals(TopLevelDestination.ROUTINES, deckViewModel.uiState.value.currentDestination)

            deckViewModel.selectDestination(TopLevelDestination.HOST)
            awaitMainLooper {
                deckViewModel.uiState.value.currentDestination == TopLevelDestination.HOST
            }
            assertEquals(TopLevelDestination.HOST.name, savedStateHandle.get<String>("studio_destination"))
            assertEquals(TopLevelDestination.HOST, deckViewModel.uiState.value.currentDestination)
        } finally {
            collectJob.cancel()
        }
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun topBar_replacesAgentSwitcherInBotModeChatsAndShowsModeGuideTooltip() {
        runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Connected(machineId = "m-1"))
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )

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
                    onDismissSettings = viewModel::dismissSettings,
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onAppModeChange = viewModel::setAppMode,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                )
            }
        }

        awaitMainLooper {
            viewModel.uiState.value.primaryMachine != null &&
                viewModel.uiState.value.profiles.size == 2
        }

        // 1. Classic Mode on Chats: '?' mode guide on inner left, Settings on inner right, avatar on outer right, centered title
        val classicPillBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.MACHINE_CONNECTION_PILL)
            .fetchSemanticsNode()
            .boundsInRoot
        val classicGuideBounds = composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_MODE_GUIDE_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot
        val classicTitleBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.HUB_TITLE)
            .fetchSemanticsNode()
            .boundsInRoot
        val classicSettingsBounds = composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_SETTINGS_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot
        val classicAvatarBounds = composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_AVATAR)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_APPEARANCE_BUTTON)
            .assertDoesNotExist()
        assertTrue(classicPillBounds.right <= classicGuideBounds.left + 0.5f)
        assertTrue(classicGuideBounds.right <= classicTitleBounds.left + 0.5f)
        assertTrue(classicTitleBounds.right <= classicSettingsBounds.left + 0.5f)
        assertTrue(classicSettingsBounds.right <= classicAvatarBounds.left + 0.5f)
        val classicTopBarCenter = (classicPillBounds.left + classicAvatarBounds.right) / 2f
        assertTrue(
            "Expected Classic Chats title centered on 412dp (topBarCenter=$classicTopBarCenter, titleCenter=${classicTitleBounds.center.x})",
            kotlin.math.abs(classicTopBarCenter - classicTitleBounds.center.x) <= 1.5f,
        )

        // 2. Open '?' Mode Guide -> verifies Classic Mode Teammates chips tip, switches tab to Bot Mode, switches app mode
        composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_MODE_GUIDE_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.MODE_GUIDE_SHEET).assertIsDisplayed()
        composeTestRule.onNodeWithText("Teammates chips").assertIsDisplayed()

        composeTestRule.onNodeWithTag("${StudioDeckTestTags.MODE_GUIDE_TAB_PREFIX}${AppExperienceMode.BOT_FIRST.name}")
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("All bots in one dashboard").assertIsDisplayed()

        composeTestRule.onNodeWithTag(StudioDeckTestTags.MODE_GUIDE_SWITCH_BUTTON).performClick()
        awaitMainLooper { viewModel.uiState.value.preferences.appMode == AppExperienceMode.BOT_FIRST }
        composeTestRule.waitForIdle()

        // 3. Bot Mode on Chats: single-agent switcher avatar is hidden; persistent Settings + '?' guide shown with centered title
        composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_AVATAR).assertDoesNotExist()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_APPEARANCE_BUTTON).assertDoesNotExist()
        val botPillBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.MACHINE_CONNECTION_PILL)
            .fetchSemanticsNode()
            .boundsInRoot
        val botGuideBounds = composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_MODE_GUIDE_BUTTON)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val botTitleBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.HUB_TITLE)
            .fetchSemanticsNode()
            .boundsInRoot
        val botSettingsBounds = composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_SETTINGS_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(botPillBounds.right <= botGuideBounds.left + 0.5f)
        assertTrue(botGuideBounds.right <= botTitleBounds.left + 0.5f)
        assertTrue(botTitleBounds.right <= botSettingsBounds.left + 0.5f)
        val botTopBarCenter = (botPillBounds.left + botSettingsBounds.right) / 2f
        assertTrue(
            "Expected Bot Mode Chats title centered on 412dp (topBarCenter=$botTopBarCenter, titleCenter=${botTitleBounds.center.x})",
            kotlin.math.abs(botTopBarCenter - botTitleBounds.center.x) <= 1.5f,
        )
        composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_SETTINGS_BUTTON).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.ROOT).assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_APPEARANCE_ROW).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.CALMER_MOTION_SWITCH).assertIsDisplayed()

        // Dismiss Appearance sheet and Settings, then switch to Agents tab while still in Bot Mode:
        // Agent Switcher remains available on Agents/Routines/Host while persistent Settings stays visible
        viewModel.dismissAppearanceSheet()
        viewModel.dismissSettings()
        viewModel.selectDestination(TopLevelDestination.AGENTS)
        awaitMainLooper { viewModel.uiState.value.currentDestination == TopLevelDestination.AGENTS }
        composeTestRule.waitForIdle()
        val agentsPillBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.MACHINE_CONNECTION_PILL)
            .fetchSemanticsNode()
            .boundsInRoot
        val agentsTitleBounds = composeTestRule
            .onNodeWithTag(StudioDeckTestTags.HUB_TITLE)
            .fetchSemanticsNode()
            .boundsInRoot
        val agentsSettingsBounds = composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_SETTINGS_BUTTON)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val agentsAvatarBounds = composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_AVATAR)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        composeTestRule.onNodeWithTag(StudioDeckTestTags.TOP_BAR_MODE_GUIDE_BUTTON).assertDoesNotExist()
        assertTrue(agentsPillBounds.right <= agentsTitleBounds.left + 0.5f)
        assertTrue(agentsTitleBounds.right <= agentsSettingsBounds.left + 0.5f)
        assertTrue(agentsSettingsBounds.right <= agentsAvatarBounds.left + 0.5f)
        val agentsTopBarCenter = (agentsPillBounds.left + agentsAvatarBounds.right) / 2f
        assertTrue(
            "Expected Agents title centered on 412dp (topBarCenter=$agentsTopBarCenter, titleCenter=${agentsTitleBounds.center.x})",
            kotlin.math.abs(agentsTopBarCenter - agentsTitleBounds.center.x) <= 1.5f,
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h900dp")
    fun openSettingsWithSubScreen_rendersAndroid16SystemAndSelectDestinationClearsSubScreenAndError() {
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected),
            connectAction = {},
            reconnectAction = {},
            appContext = ApplicationProvider.getApplicationContext<Context>(),
            startKeepAliveService = { false },
        )

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(animatePaletteTransition = false) {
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
                    onOpenSettings = { viewModel.openSettings() },
                    onSelectSettingsSubScreen = viewModel::selectSettingsSubScreen,
                    onDismissSettings = viewModel::dismissSettings,
                    onSystemReliabilityAction = viewModel::applySystemReliabilityAction,
                    onClearSettingsError = viewModel::clearSettingsError,
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                )
            }
        }

        composeTestRule.runOnIdle {
            viewModel.openSettings(AppSettingsSubScreen.NOTIFICATIONS)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN).assertIsDisplayed()

        // Switching hub via rail closes Settings, resets subScreen, and clears error state
        viewModel.applySystemReliabilityAction(
            app.pixelmark.hylo.ui.host.SystemReliabilityAction.SetKeepTeammateAlertsLive(true),
        )
        awaitMainLooper { viewModel.uiState.value.settingsErrorMessage != null }
        viewModel.selectDestination(TopLevelDestination.ROUTINES)
        awaitMainLooper { !viewModel.uiState.value.isSettingsOpen }
        assertEquals(null, viewModel.uiState.value.settingsSubScreen)
        assertEquals(null, viewModel.uiState.value.settingsErrorMessage)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun postConnectionPermissionPrompt_showsWhenMissingUpdatesOnResumeAndPersistsDismissal() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context as Application
        val powerManager = context.getSystemService(PowerManager::class.java)
        Shadows.shadowOf(powerManager).setIgnoringBatteryOptimizations(context.packageName, false)
        Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        val machine = runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = machine.machineId),
        )
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(
                darkTheme = false,
                paletteSource = state.resolvedPaletteSource,
                amoledBlack = state.preferences.amoledDark,
                calmerMotion = state.preferences.calmerMotion,
                animatePaletteTransition = false,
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
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                    onDismissPermissionPrompt = viewModel::dismissPostConnectionPermissionPrompt,
                )
            }
        }

        awaitMainLooper { viewModel.uiState.value.primaryMachine != null }

        // Pre-seeded paired machine does not show the prompt until onboarding completes
        composeTestRule.onNodeWithTag(StudioDeckTestTags.POST_CONNECTION_PERMISSION_PROMPT).assertDoesNotExist()

        viewModel.onOnboardingComplete()
        awaitMainLooper { viewModel.uiState.value.preferences.postConnectionPermissionPromptPending }

        composeTestRule.onNodeWithTag(StudioDeckTestTags.POST_CONNECTION_PERMISSION_PROMPT).assertIsDisplayed()
        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.PERMISSION_PROMPT_NOTIFICATIONS_BUTTON)
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.PERMISSION_PROMPT_BATTERY_BUTTON)
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeTestRule
            .onNodeWithTag(StudioDeckTestTags.PERMISSION_PROMPT_DISMISS_BUTTON)
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)

        // Grant POST_NOTIFICATIONS and resume -> notifications CTA disappears while battery CTA remains
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        composeTestRule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        composeTestRule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(StudioDeckTestTags.POST_CONNECTION_PERMISSION_PROMPT).assertIsDisplayed()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.PERMISSION_PROMPT_NOTIFICATIONS_BUTTON).assertDoesNotExist()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.PERMISSION_PROMPT_BATTERY_BUTTON).assertIsDisplayed()

        // Dismissing persists the preference and leaves hubs accessible
        composeTestRule.onNodeWithTag(StudioDeckTestTags.PERMISSION_PROMPT_DISMISS_BUTTON).performClick()
        awaitMainLooper { viewModel.uiState.value.preferences.postConnectionPermissionPromptDismissed }

        composeTestRule.onNodeWithTag(StudioDeckTestTags.POST_CONNECTION_PERMISSION_PROMPT).assertDoesNotExist()

        // Subsequent onboarding completion (e.g., adding another machine) does not re-show dismissed prompt
        viewModel.onOnboardingComplete()
        composeTestRule.waitForIdle()
        assertFalse(runBlocking { preferencesRepository.preferences.first().postConnectionPermissionPromptPending })
        assertFalse(viewModel.uiState.value.preferences.postConnectionPermissionPromptPending)
        composeTestRule.onNodeWithTag(StudioDeckTestTags.POST_CONNECTION_PERMISSION_PROMPT).assertDoesNotExist()

        composeTestRule
            .onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${TopLevelDestination.AGENTS.name}")
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("2 profiles synced").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp")
    fun postConnectionPermissionPrompt_hidesAutomaticallyWhenPermissionsGrantedOnResume() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context as Application
        val powerManager = context.getSystemService(PowerManager::class.java)
        Shadows.shadowOf(powerManager).setIgnoringBatteryOptimizations(context.packageName, false)
        Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        val machine = runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = machine.machineId),
        )
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(
                darkTheme = false,
                paletteSource = state.resolvedPaletteSource,
                amoledBlack = state.preferences.amoledDark,
                calmerMotion = state.preferences.calmerMotion,
                animatePaletteTransition = false,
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
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                    onDismissPermissionPrompt = viewModel::dismissPostConnectionPermissionPrompt,
                    onClearPermissionPromptPending = viewModel::clearPostConnectionPermissionPromptPending,
                )
            }
        }

        awaitMainLooper { viewModel.uiState.value.primaryMachine != null }
        viewModel.onOnboardingComplete()
        awaitMainLooper { viewModel.uiState.value.preferences.postConnectionPermissionPromptPending }
        composeTestRule.onNodeWithTag(StudioDeckTestTags.POST_CONNECTION_PERMISSION_PROMPT).assertIsDisplayed()

        // Grant both permissions and resume -> prompt hides and clears pending flag without marking dismissed
        Shadows.shadowOf(powerManager).setIgnoringBatteryOptimizations(context.packageName, true)
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        composeTestRule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        composeTestRule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        composeTestRule.waitForIdle()

        awaitMainLooper { !viewModel.uiState.value.preferences.postConnectionPermissionPromptPending }
        composeTestRule.onNodeWithTag(StudioDeckTestTags.POST_CONNECTION_PERMISSION_PROMPT).assertDoesNotExist()
        assertFalse(viewModel.uiState.value.preferences.postConnectionPermissionPromptDismissed)
    }

    @Test
    @Config(sdk = [32], qualifiers = "w360dp-h800dp")
    fun postConnectionPermissionPrompt_onApi32HidesAlertsButtonAndShowsBatteryOnly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val powerManager = context.getSystemService(PowerManager::class.java)
        Shadows.shadowOf(powerManager).setIgnoringBatteryOptimizations(context.packageName, false)

        val machine = runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = machine.machineId),
        )
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(
                darkTheme = false,
                paletteSource = state.resolvedPaletteSource,
                amoledBlack = state.preferences.amoledDark,
                calmerMotion = state.preferences.calmerMotion,
                animatePaletteTransition = false,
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
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                    onDismissPermissionPrompt = viewModel::dismissPostConnectionPermissionPrompt,
                    onClearPermissionPromptPending = viewModel::clearPostConnectionPermissionPromptPending,
                )
            }
        }

        awaitMainLooper { viewModel.uiState.value.primaryMachine != null }
        viewModel.onOnboardingComplete()
        awaitMainLooper { viewModel.uiState.value.preferences.postConnectionPermissionPromptPending }

        composeTestRule.onNodeWithTag(StudioDeckTestTags.POST_CONNECTION_PERMISSION_PROMPT).assertIsDisplayed()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.PERMISSION_PROMPT_NOTIFICATIONS_BUTTON).assertDoesNotExist()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.PERMISSION_PROMPT_BATTERY_BUTTON)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h900dp")
    fun postConnectionPermissionPrompt_onExpandedTabletDisplaysResponsiveActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context as Application
        val powerManager = context.getSystemService(PowerManager::class.java)
        Shadows.shadowOf(powerManager).setIgnoringBatteryOptimizations(context.packageName, false)
        Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        val machine = runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = machine.machineId),
        )
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
        )

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(
                darkTheme = false,
                paletteSource = state.resolvedPaletteSource,
                amoledBlack = state.preferences.amoledDark,
                calmerMotion = state.preferences.calmerMotion,
                animatePaletteTransition = false,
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
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                    onDismissPermissionPrompt = viewModel::dismissPostConnectionPermissionPrompt,
                    onClearPermissionPromptPending = viewModel::clearPostConnectionPermissionPromptPending,
                )
            }
        }

        awaitMainLooper { viewModel.uiState.value.primaryMachine != null }
        viewModel.onOnboardingComplete()
        awaitMainLooper { viewModel.uiState.value.preferences.postConnectionPermissionPromptPending }

        composeTestRule.onNodeWithTag(StudioDeckTestTags.POST_CONNECTION_PERMISSION_PROMPT).assertIsDisplayed()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.PERMISSION_PROMPT_NOTIFICATIONS_BUTTON).assertIsDisplayed()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.PERMISSION_PROMPT_BATTERY_BUTTON).assertIsDisplayed()
        composeTestRule.onNodeWithTag(StudioDeckTestTags.PERMISSION_PROMPT_DISMISS_BUTTON).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h700dp")
    fun ultraCompact320dp_fiveTabBottomBarNeverOverlapsAndPreserves48dpTargetsAndInboxNav() {
        val machine = runBlocking { seedPrimaryMachineAndAgents() }
        val connectionFlow = MutableStateFlow<ConnectionStatus>(
            ConnectionStatus.Connected(machineId = machine.machineId),
        )
        val attentionFlow = MutableStateFlow(2)
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = connectionFlow,
            connectAction = {},
            reconnectAction = {},
            pendingAttentionCountFlow = attentionFlow,
        )

        composeTestRule.setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            HyloExpressiveTheme(animatePaletteTransition = false) {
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
                    onSelectPrimaryMachine = viewModel::switchPrimaryMachine,
                    onThemeModeChange = viewModel::setThemeMode,
                    onPaletteSourceChange = viewModel::setPaletteSource,
                    onAmoledDarkChange = viewModel::setAmoledDark,
                    onCalmerMotionChange = viewModel::setCalmerMotion,
                    onLinkPreviewsChange = viewModel::setLinkPreviewsEnabled,
                    onReconnect = viewModel::reconnect,
                    onRequestReauth = {},
                    onRequestAddMachine = {},
                )
            }
        }

        awaitMainLooper { viewModel.uiState.value.primaryMachine != null && viewModel.uiState.value.pendingAttentionCount == 2 }
        assertEquals(
            listOf(
                TopLevelDestination.CHATS,
                TopLevelDestination.INBOX,
                TopLevelDestination.AGENTS,
                TopLevelDestination.ROUTINES,
                TopLevelDestination.HOST,
            ),
            viewModel.uiState.value.visibleDestinations,
        )

        val navBounds = TopLevelDestination.entries.map { dest ->
            dest to composeTestRule
                .onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${dest.name}")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .fetchSemanticsNode()
                .boundsInRoot
        }
        for (i in 0 until navBounds.lastIndex) {
            val (leftDest, leftBox) = navBounds[i]
            val (rightDest, rightBox) = navBounds[i + 1]
            assertTrue(
                "Expected $leftDest (${leftBox.right}) not to overlap $rightDest (${rightBox.left})",
                leftBox.right <= rightBox.left + 0.5f,
            )
        }

        composeTestRule.onNodeWithTag("${StudioDeckTestTags.NAV_ITEM_PREFIX}${TopLevelDestination.INBOX.name}")
            .performClick()
        composeTestRule.waitForIdle()
        assertEquals(TopLevelDestination.INBOX, viewModel.uiState.value.currentDestination)
    }
}
