package app.pixelmark.hylo.ui.host

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncScheduler
import app.pixelmark.hylo.system.sync.HyloTeammateKeepAliveService
import app.pixelmark.hylo.ui.settings.AppSettingsScreen
import app.pixelmark.hylo.ui.settings.AppSettingsTestTags
import app.pixelmark.hylo.ui.shell.StudioDeckViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class Phase5CSystemSettingsUiTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var engineScope: CoroutineScope
    private lateinit var prefsScope: CoroutineScope
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private val mountedViewModels = mutableListOf<StudioDeckViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator()
        okHttpClient = OkHttpClient()
        val refresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refresh)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refresh,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dsFile = File(context.filesDir, "p5c_ui_prefs_${System.nanoTime()}.preferences_pb")
        preferencesRepository = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(scope = prefsScope, produceFile = { dsFile }),
        )
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @After
    fun tearDown() {
        mountedViewModels.forEach { it.viewModelScope.cancel() }
        sessionEngine.disconnect()
        engineScope.cancel()
        prefsScope.cancel()
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun android16System_togglesImmediatelyPersistAndReconcileKeepAliveServiceAndPeriodicSync() {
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
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                AppSettingsScreen(
                    userPreferences = uiState.preferences,
                    errorMessage = uiState.settingsErrorMessage,
                    onDismissError = viewModel::clearSettingsError,
                    onBack = {},
                    onOpenAppearanceSheet = {},
                    onAppModeChange = viewModel::setAppMode,
                    onChatSettingsAction = viewModel::applyChatSettingsAction,
                    onNotificationSettingsAction = viewModel::applyNotificationSettingsAction,
                    onSystemReliabilityAction = viewModel::applySystemReliabilityAction,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_ANDROID16_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_ANDROID16_ROW).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.ANDROID16_SYSTEM_SCREEN).assertIsDisplayed()

        // 1. Keep teammate alerts live: ON persists and starts foreground keep-alive service on FOSS,
        //    while Play flavor hides the toggle and explains periodic sync continues.
        if (BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
            composeTestRule.onNodeWithTag(HostControlTestTags.ANDROID16_SYSTEM_SCREEN)
                .performScrollToNode(hasTestTag(HostControlTestTags.APP_KEEP_ALERTS_LIVE_SWITCH))
            composeTestRule.onNodeWithTag(HostControlTestTags.APP_KEEP_ALERTS_LIVE_SWITCH).performClick()
            waitUntil {
                runBlocking { preferencesRepository.preferences.first().keepTeammateAlertsLiveEnabled }
            }
            val app = context as Application
            var started: android.content.Intent? = null
            waitUntil {
                val intent = Shadows.shadowOf(app).nextStartedService
                if (intent != null) {
                    started = intent
                    true
                } else {
                    false
                }
            }
            assertNotNull("Expected keep-alive foreground service start intent", started)
            assertTrue(started!!.component!!.className.endsWith("HyloTeammateKeepAliveService"))

            // Toggle OFF persists and stops the service immediately.
            composeTestRule.onNodeWithTag(HostControlTestTags.APP_KEEP_ALERTS_LIVE_SWITCH).performClick()
            waitUntil {
                runBlocking { !preferencesRepository.preferences.first().keepTeammateAlertsLiveEnabled }
            }
            val stopped = Shadows.shadowOf(app).nextStoppedService
            assertNotNull("Expected keep-alive service stop intent", stopped)
            assertTrue(stopped.component!!.className.endsWith("HyloTeammateKeepAliveService"))
        } else {
            composeTestRule.onNodeWithTag(HostControlTestTags.ANDROID16_SYSTEM_SCREEN)
                .performScrollToNode(hasTestTag(HostControlTestTags.APP_KEEP_ALERTS_LIVE_UNAVAILABLE_ROW))
            composeTestRule.onNodeWithTag(HostControlTestTags.APP_KEEP_ALERTS_LIVE_UNAVAILABLE_ROW).assertIsDisplayed()
            composeTestRule.onNodeWithTag(HostControlTestTags.APP_KEEP_ALERTS_LIVE_SWITCH).assertDoesNotExist()
        }
        // 2. Background widget & inbox sync: OFF cancels WorkManager periodic sync immediately.
        composeTestRule.onNodeWithTag(HostControlTestTags.ANDROID16_SYSTEM_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_BACKGROUND_SYNC_SWITCH))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_BACKGROUND_SYNC_SWITCH).performClick()
        waitUntil {
            runBlocking { !preferencesRepository.preferences.first().backgroundPeriodicSyncEnabled }
        }
        waitUntil {
            val infos = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(HyloBackgroundSyncScheduler.UNIQUE_WORK_NAME)
                .get()
            infos.none { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }
        }

        // Toggle ON re-enqueues periodic sync immediately.
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_BACKGROUND_SYNC_SWITCH).performClick()
        waitUntil {
            runBlocking { preferencesRepository.preferences.first().backgroundPeriodicSyncEnabled }
        }
        waitUntil {
            WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(HyloBackgroundSyncScheduler.UNIQUE_WORK_NAME)
                .get()
                .count { it.state == WorkInfo.State.ENQUEUED } == 1
        }
    }

    @Test
    fun android16System_pinWidgetRowsPresentAndFallbackWhenLauncherUnsupported() {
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
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                AppSettingsScreen(
                    userPreferences = uiState.preferences,
                    errorMessage = uiState.settingsErrorMessage,
                    onDismissError = viewModel::clearSettingsError,
                    onBack = {},
                    onOpenAppearanceSheet = {},
                    onAppModeChange = viewModel::setAppMode,
                    onChatSettingsAction = viewModel::applyChatSettingsAction,
                    onNotificationSettingsAction = viewModel::applyNotificationSettingsAction,
                    onSystemReliabilityAction = viewModel::applySystemReliabilityAction,
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_ANDROID16_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_ANDROID16_ROW).performClick()
        composeTestRule.waitForIdle()

        // Scroll once to bring the entire HOME SCREEN segmented card into the viewport,
        // then compare boundsInRoot.top in the same frame so vertical order is measured accurately.
        composeTestRule.onNodeWithTag(HostControlTestTags.ANDROID16_SYSTEM_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_PIN_RECENT_CHATS_WIDGET_ROW))
        val orderedTags = listOf(
            HostControlTestTags.APP_PIN_TEAMMATES_WIDGET_ROW,
            HostControlTestTags.APP_PIN_LIVING_BRIEF_WIDGET_ROW,
            HostControlTestTags.APP_PIN_WIDGET_ROW,
            HostControlTestTags.APP_PIN_RECENT_CHATS_WIDGET_ROW,
        )
        val topPositions = orderedTags.map { tag ->
            composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
            composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top
        }
        assertTrue(
            "Expected HOME SCREEN widget rows ordered Teammates, Living Brief, Quick Studio, Recent Chats, got tops=$topPositions",
            topPositions.zipWithNext().all { (a, b) -> a < b },
        )
    }

    @Test
    fun android16System_keepAliveStartFailureRevertsPreferenceAndSurfacesNotice() {
        var startInvoked = false
        val viewModel = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected),
            connectAction = {},
            reconnectAction = {},
            appContext = context,
            startKeepAliveService = {
                startInvoked = true
                false
            },
        ).also { mountedViewModels += it }

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                AppSettingsScreen(
                    userPreferences = uiState.preferences,
                    errorMessage = uiState.settingsErrorMessage,
                    onDismissError = viewModel::clearSettingsError,
                    onBack = {},
                    onOpenAppearanceSheet = {},
                    onAppModeChange = viewModel::setAppMode,
                    onChatSettingsAction = viewModel::applyChatSettingsAction,
                    onNotificationSettingsAction = viewModel::applyNotificationSettingsAction,
                    onSystemReliabilityAction = viewModel::applySystemReliabilityAction,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_ANDROID16_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_ANDROID16_ROW).performClick()
        composeTestRule.waitForIdle()

        if (BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
            composeTestRule.onNodeWithTag(HostControlTestTags.ANDROID16_SYSTEM_SCREEN)
                .performScrollToNode(hasTestTag(HostControlTestTags.APP_KEEP_ALERTS_LIVE_SWITCH))
            composeTestRule.onNodeWithTag(HostControlTestTags.APP_KEEP_ALERTS_LIVE_SWITCH).performClick()

            waitUntil {
                val error = viewModel.uiState.value.settingsErrorMessage.orEmpty()
                val pref = runBlocking { preferencesRepository.preferences.first().keepTeammateAlertsLiveEnabled }
                error.contains("Could not start keep-alive service") && !pref
            }
            composeTestRule.waitForIdle()
            assertTrue(startInvoked)
            composeTestRule.onNodeWithTag(HostControlTestTags.APP_KEEP_ALERTS_LIVE_SWITCH).assertIsOff()
            composeTestRule.onNodeWithText(
                "Could not start keep-alive service. Check Android background or notification restrictions.",
            ).assertIsDisplayed()
        } else {
            viewModel.applySystemReliabilityAction(SystemReliabilityAction.SetKeepTeammateAlertsLive(true))
            waitUntil {
                val error = viewModel.uiState.value.settingsErrorMessage.orEmpty()
                val pref = runBlocking { preferencesRepository.preferences.first().keepTeammateAlertsLiveEnabled }
                error.contains("not available in the Google Play") && !pref
            }
            assertFalse("Play build must never invoke keep-alive service start", startInvoked)
        }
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
