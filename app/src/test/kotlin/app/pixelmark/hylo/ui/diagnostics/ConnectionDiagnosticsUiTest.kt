package app.pixelmark.hylo.ui.diagnostics

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.ConnectionDiagnosticsReport
import app.pixelmark.hylo.core.network.DiagnosticFailureCategory
import app.pixelmark.hylo.core.network.DiagnosticStageId
import app.pixelmark.hylo.core.network.DiagnosticStageResult
import app.pixelmark.hylo.core.network.DiagnosticStageStatus
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.settings.AppSettingsScreen
import app.pixelmark.hylo.ui.settings.AppSettingsSubScreen
import app.pixelmark.hylo.ui.settings.AppSettingsTestTags
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class ConnectionDiagnosticsUiTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun sampleMachine(
        id: String = "m-1",
        name: String = "prod-hermes.internal",
        url: String = "https://hermes.example.com",
    ): MachineEntity = MachineEntity(
        machineId = id,
        displayName = name,
        baseUrl = url,
        authKind = AuthKind.SESSION_TOKEN,
        authProviderName = "session",
        allowPrivateCleartext = false,
        isPrimary = id == "m-1",
        createdAtEpochMs = 1_700_000_000_000L,
    )

    @Test
    fun settingsShowsConnectionDiagnosticsRowAndNavigatesToSubScreen() {
        var openedSubScreen: AppSettingsSubScreen? = null
        var openCallbackCount = 0
        val machine = sampleMachine()

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                AppSettingsScreen(
                    userPreferences = UserPreferences(),
                    onBack = {},
                    onOpenAppearanceSheet = {},
                    onAppModeChange = {},
                    onChatSettingsAction = {},
                    onNotificationSettingsAction = {},
                    onSystemReliabilityAction = {},
                    connectionDiagnosticsState = ConnectionDiagnosticsUiState(
                        machines = listOf(machine),
                        selectedMachineId = machine.machineId,
                    ),
                    onOpenConnectionDiagnostics = { openCallbackCount++ },
                    onSelectSubScreen = null,
                )
            }
        }

        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_CONNECTION_DIAGNOSTICS_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_CONNECTION_DIAGNOSTICS_ROW)
            .assertIsDisplayed()
            .performClick()

        composeTestRule.waitForIdle()
        assertEquals(1, openCallbackCount)
        composeTestRule.onNodeWithTag(HostControlTestTags.CONNECTION_DIAGNOSTICS_SCREEN)
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("prod-hermes.internal").assertIsDisplayed()
        assertEquals(null, openedSubScreen)
    }

    @Test
    fun stageCardsRenderPassedFailedRemediationAndCopyRedactedSummary() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val machine = sampleMachine()
        val report = ConnectionDiagnosticsReport(
            machineId = machine.machineId,
            hostDisplayName = machine.displayName,
            baseUrl = machine.baseUrl,
            startedAtEpochMs = 1_735_689_600_000L,
            completedAtEpochMs = 1_735_689_600_250L,
            isRunning = false,
            stages = listOf(
                DiagnosticStageResult(
                    stage = DiagnosticStageId.REACHABILITY,
                    status = DiagnosticStageStatus.PASSED,
                    elapsedMs = 42L,
                    detail = "Hermes v0.9.4",
                ),
                DiagnosticStageResult(
                    stage = DiagnosticStageId.SIGN_IN,
                    status = DiagnosticStageStatus.PASSED,
                    elapsedMs = 68L,
                    detail = "Authenticated",
                ),
                DiagnosticStageResult(
                    stage = DiagnosticStageId.LIVE_STREAM,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = 110L,
                    detail = "Upgrade rejected",
                    failureCategory = DiagnosticFailureCategory.WS_UPGRADE_REJECTED,
                    statusBadge = "HTTP 426",
                    httpStatusCode = 426,
                    remediation = "Reverse proxy did not forward WebSocket Upgrade headers for /api/ws. Enable Upgrade and Connection headers on your proxy.",
                ),
            ),
        )
        var rerunCount = 0

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ConnectionDiagnosticsContent(
                    state = ConnectionDiagnosticsUiState(
                        machines = listOf(machine),
                        selectedMachineId = machine.machineId,
                        report = report,
                    ),
                    onSelectMachine = {},
                    onRunCheck = { rerunCount++ },
                )
            }
        }

        composeTestRule.onNodeWithTag("${ConnectionDiagnosticsTestTags.STAGE_CARD_PREFIX}REACHABILITY")
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("42 ms").assertIsDisplayed()
        composeTestRule.onNodeWithText("68 ms").assertIsDisplayed()
        composeTestRule.onNodeWithText("HTTP 426").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ConnectionDiagnosticsTestTags.REMEDIATION_BOX_PREFIX}LIVE_STREAM")
            .assertIsDisplayed()

        composeTestRule.onNodeWithTag(ConnectionDiagnosticsTestTags.COPY_SUMMARY_BUTTON)
            .assertIsEnabled()
            .performClick()

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertNotNull(copied)
        assertTrue(copied!!.contains("prod-hermes.internal"))
        assertTrue(copied.contains("HTTP 426"))
        assertTrue(copied.contains("1. Reachability & TLS: Passed"))
        assertFalse(copied.contains("Bearer "))

        composeTestRule.onNodeWithTag(ConnectionDiagnosticsTestTags.RERUN_BUTTON)
            .assertIsEnabled()
            .performClick()
        assertEquals(1, rerunCount)
    }

    @Test
    fun stage2AuthFailureShowsSignInAgainPromptAndSkipsStage3() {
        val machine = sampleMachine()
        var reauthMachine: MachineEntity? = null
        val report = ConnectionDiagnosticsReport(
            machineId = machine.machineId,
            hostDisplayName = machine.displayName,
            baseUrl = machine.baseUrl,
            startedAtEpochMs = 1_735_689_600_000L,
            completedAtEpochMs = 1_735_689_600_100L,
            isRunning = false,
            stages = listOf(
                DiagnosticStageResult(
                    stage = DiagnosticStageId.REACHABILITY,
                    status = DiagnosticStageStatus.PASSED,
                    elapsedMs = 31L,
                    detail = "Hermes v0.9.4",
                ),
                DiagnosticStageResult(
                    stage = DiagnosticStageId.SIGN_IN,
                    status = DiagnosticStageStatus.FAILED,
                    elapsedMs = 55L,
                    detail = "Session expired",
                    failureCategory = DiagnosticFailureCategory.SESSION_EXPIRED,
                    statusBadge = "HTTP 401",
                    httpStatusCode = 401,
                    remediation = "Your saved session expired or was revoked. Sign in again or update the deployment session token.",
                    suggestsReauth = true,
                ),
                DiagnosticStageResult(
                    stage = DiagnosticStageId.LIVE_STREAM,
                    status = DiagnosticStageStatus.SKIPPED,
                    detail = "Skipped after Stage 2 failure",
                ),
            ),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme(darkTheme = true) {
                ConnectionDiagnosticsContent(
                    state = ConnectionDiagnosticsUiState(
                        machines = listOf(machine),
                        selectedMachineId = machine.machineId,
                        report = report,
                    ),
                    onSelectMachine = {},
                    onRunCheck = {},
                    onSignInAgain = { reauthMachine = it },
                )
            }
        }

        composeTestRule.onNodeWithText("HTTP 401").assertIsDisplayed()
        composeTestRule.onNodeWithText("Skipped").assertIsDisplayed()
        composeTestRule.onNodeWithTag(ConnectionDiagnosticsTestTags.SIGN_IN_AGAIN_BUTTON)
            .assertIsDisplayed()
            .performClick()

        assertEquals(machine.machineId, reauthMachine?.machineId)
    }

    @Test
    fun hostControlDiagnosticsCardShowsTestConnectionButtonEnabledEvenWhenBusyOrOffline() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = app.pixelmark.hylo.core.database.HyloDatabase.buildInMemory(context)
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
        )
        try {
            val vault = app.pixelmark.hylo.core.security.InMemoryCredentialVault()
            val validator = app.pixelmark.hylo.core.security.EndpointSecurityValidator()
            val okHttp = okhttp3.OkHttpClient()
            val refresh = app.pixelmark.hylo.core.network.TokenRefreshCoordinator(
                okHttpClient = okHttp,
                credentialVault = vault,
                endpointSecurityValidator = validator,
            )
            val restClient = app.pixelmark.hylo.core.network.HermesGatewayRestClient(
                okHttpClient = okHttp,
                credentialVault = vault,
                endpointSecurityValidator = validator,
                tokenRefreshCoordinator = refresh,
            )
            val engine = app.pixelmark.hylo.core.network.GatewaySessionEngine(
                okHttpClient = okHttp,
                restClient = restClient,
                tokenRefreshCoordinator = refresh,
                endpointSecurityValidator = validator,
                credentialVault = vault,
                machineDao = db.machineDao(),
                agentProfileDao = db.agentProfileDao(),
                scope = scope,
            )
            val vm = app.pixelmark.hylo.ui.host.HostControlViewModel(
                machineDao = db.machineDao(),
                restClient = restClient,
                gatewaySessionEngine = engine,
                appContext = context,
            )

            var diagnosticsOpened = 0
            val busyOfflineState = app.pixelmark.hylo.ui.host.HostControlUiState(
                machine = sampleMachine(),
                selectedTab = app.pixelmark.hylo.ui.host.HostControlTab.OPS,
                opsSubMode = app.pixelmark.hylo.ui.host.OpsSubMode.MAINTENANCE,
                isBusy = true,
            )

            composeTestRule.setContent {
                HyloExpressiveTheme(darkTheme = true) {
                    app.pixelmark.hylo.ui.host.HostControlScreen(
                        uiState = busyOfflineState,
                        viewModel = vm,
                        onOpenAppearanceSheet = {},
                        onOpenMachineSheet = {},
                        onRequestAddMachine = {},
                        onLaunchExternalUrl = {},
                        onOpenConnectionDiagnostics = { diagnosticsOpened++ },
                    )
                }
            }

            composeTestRule.onNodeWithTag(HostControlTestTags.OPS_TEST_CONNECTION_BUTTON)
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()

            assertEquals(1, diagnosticsOpened)
        } finally {
            scope.cancel()
            db.close()
        }
    }
}
