package app.pixelmark.hylo.ui.settings

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationKey
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.network.inbox.InboxJobRuleUpdateRequest
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.host.NotificationSettingsAction
import app.pixelmark.hylo.ui.inbox.HermesInboxUiState
import app.pixelmark.hylo.ui.inbox.InboxHubBindings
import app.pixelmark.hylo.ui.inbox.JobRuleSheetTestTags
import app.pixelmark.hylo.ui.inbox.buildDefaultInboxJobRuleDraft
import app.pixelmark.hylo.ui.inbox.formatInboxJobRuleBadgeLabel
import app.pixelmark.hylo.ui.inbox.isInboxJobRuleAlertActive
import app.pixelmark.hylo.ui.routines.RoutinesHubScreen
import app.pixelmark.hylo.ui.routines.RoutinesLayoutMode
import app.pixelmark.hylo.ui.routines.RoutinesTestTags
import app.pixelmark.hylo.ui.routines.RoutinesUiState
import app.pixelmark.hylo.ui.routines.RoutinesViewModel
import app.pixelmark.hylo.ui.routines.RoutinesWideTestTags
import app.pixelmark.hylo.ui.routines.RoutinesWideWorkspace
import app.pixelmark.hylo.ui.routines.SelectedRoutineItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class PairedRoutineAlertsUnificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var server: MockWebServer
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var engineScope: CoroutineScope
    private lateinit var machine: MachineEntity

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        database = Room.inMemoryDatabaseBuilder(context, HyloDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        val credentialVault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .build()
        val tokenRefresh = TokenRefreshCoordinator(okHttpClient, credentialVault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, credentialVault, validator, tokenRefresh)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = tokenRefresh,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
        machine = MachineEntity(
            machineId = "m-paired",
            displayName = "Paired Host",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_797_300_000_000L,
        )
        runBlocking {
            database.machineDao().upsertAsPrimary(machine)
            credentialVault.saveSessionToken(machine.machineId, "tok_paired_test")
        }
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        engineScope.cancel()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        server.shutdown()
        database.close()
    }

    private fun pairedServerEntity(
        muteAllUntilEpochSec: Double? = null,
        dndHard: Boolean = false,
    ): InboxServerEntity = InboxServerEntity(
        machineId = machine.machineId,
        serverUrl = "https://inbox.example",
        deviceId = "dev-1",
        deviceName = "Pixel",
        muteAllUntilEpochSec = muteAllUntilEpochSec,
        dndHard = dndHard,
    )

    @Test
    fun badgeFormattingAndDraftBuilder_coverModesAndTempMuteState() {
        val job = CronJobItem(
            id = "job-draft",
            name = "Draft Routine",
            scheduleDisplay = "0 9 * * *",
            deliver = JsonPrimitive("inbox"),
            profileName = "ops",
        )
        val draft = buildDefaultInboxJobRuleDraft(machineId = "m1", job = job)
        assertEquals("m1", draft.machineId)
        assertEquals("ops", draft.profileName)
        assertEquals("job-draft", draft.jobId)
        assertEquals("Draft Routine", draft.jobName)
        assertEquals("0 9 * * *", draft.scheduleDisplay)
        assertEquals(InboxJobRuleEntity.MODE_FAILURES, draft.mode)

        val now = 1_800_000_000.0
        assertEquals("Failures", formatInboxJobRuleBadgeLabel(null, now))
        assertTrue(isInboxJobRuleAlertActive(null, now))

        assertEquals("Immediate", formatInboxJobRuleBadgeLabel(draft.copy(mode = InboxJobRuleEntity.MODE_IMMEDIATE), now))
        assertEquals("Digest", formatInboxJobRuleBadgeLabel(draft.copy(mode = InboxJobRuleEntity.MODE_DIGEST), now))
        assertEquals("Failures", formatInboxJobRuleBadgeLabel(draft.copy(mode = InboxJobRuleEntity.MODE_FAILURES), now))
        assertEquals("Inbox only", formatInboxJobRuleBadgeLabel(draft.copy(mode = InboxJobRuleEntity.MODE_INBOX_ONLY), now))

        val quietRule = draft.copy(mode = InboxJobRuleEntity.MODE_QUIET)
        assertEquals("Muted", formatInboxJobRuleBadgeLabel(quietRule, now))
        assertFalse(isInboxJobRuleAlertActive(quietRule, now))

        val activeTempMute = draft.copy(mode = InboxJobRuleEntity.MODE_IMMEDIATE, mutedUntilEpochSec = now + 3600.0)
        assertEquals("Muted", formatInboxJobRuleBadgeLabel(activeTempMute, now))
        assertFalse(isInboxJobRuleAlertActive(activeTempMute, now))

        val expiredTempMute = draft.copy(mode = InboxJobRuleEntity.MODE_IMMEDIATE, mutedUntilEpochSec = now - 60.0)
        assertEquals("Immediate", formatInboxJobRuleBadgeLabel(expiredTempMute, now))
        assertTrue(isInboxJobRuleAlertActive(expiredTempMute, now))
    }

    @Test
    fun pairedNotificationSettings_routesCronToJobRuleSheet_collapsesLocalFallback_andKeepsTriggersLocal() {
        val cachedJob = CronJobItem(
            id = "job-brief",
            name = "Morning Brief",
            scheduleDisplay = "0 8 * * *",
            deliver = JsonPrimitive("inbox"),
            profileName = "radar",
        )
        val uncachedJob = CronJobItem(
            id = "job-audit",
            name = "Nightly Audit",
            scheduleDisplay = "0 2 * * *",
            deliver = JsonPrimitive("local"),
            profileName = "ops",
        )
        val trigger = EventTriggerItem(
            id = "trig-pr",
            name = "PR Opened",
            source = "github",
            profile = "reviewer",
            deliver = "local",
        )
        val cachedRule = InboxJobRuleEntity(
            machineId = machine.machineId,
            profileName = "radar",
            jobId = "job-brief",
            jobName = "Morning Brief",
            scheduleDisplay = "0 8 * * *",
            deliverDisplay = "inbox",
            mode = InboxJobRuleEntity.MODE_DIGEST,
        )

        val ruleUpdates = mutableListOf<Triple<String, String, InboxJobRuleUpdateRequest>>()
        val localActions = mutableListOf<NotificationSettingsAction>()
        val bindings = InboxHubBindings(
            uiState = HermesInboxUiState(
                isPaired = true,
                server = pairedServerEntity(),
                jobRules = listOf(cachedRule),
            ),
            onUpdateJobRule = { profile, jobId, req ->
                ruleUpdates += Triple(profile, jobId, req)
            },
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                NotificationSettingsSubScreen(
                    preferences = UserPreferences(routineNotificationMode = RoutineNotificationMode.SELECTED_ONLY),
                    cronJobs = listOf(cachedJob, uncachedJob),
                    eventTriggers = listOf(trigger),
                    isLoadingRoutines = false,
                    onAction = { localActions += it },
                    onBack = {},
                    calmerMotion = true,
                    categoryBackEdge = 0,
                    categoryBackProgress = 0f,
                    inboxBindings = bindings,
                )
            }
        }

        // 1. Legacy local ROUTINES & TRIGGERS radio group is collapsed by default behind labeled toggle
        assertTrue(
            composeTestRule.onAllNodesWithText("ROUTINES & TRIGGERS").fetchSemanticsNodes().isEmpty(),
        )
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.NOTIF_LOCAL_FALLBACK_TOGGLE))
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIF_LOCAL_FALLBACK_TOGGLE).assertIsDisplayed()
        composeTestRule.onNodeWithText("Local fallback & event triggers").assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIF_ROUTINE_APPROVALS_SWITCH).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${HostControlTestTags.NOTIF_ROUTINE_MODE_PREFIX}${RoutineNotificationMode.ALL.name}")
            .assertDoesNotExist()

        // Expanding the toggle reveals the local fallback radio group
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIF_LOCAL_FALLBACK_TOGGLE).performClick()
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.NOTIF_ROUTINE_MODE_PREFIX}${RoutineNotificationMode.FAILURES_ONLY.name}"))
        composeTestRule.onNodeWithTag("${HostControlTestTags.NOTIF_ROUTINE_MODE_PREFIX}${RoutineNotificationMode.FAILURES_ONLY.name}")
            .assertIsDisplayed()
            .performClick()
        assertTrue(localActions.any { it == NotificationSettingsAction.SetRoutineNotificationMode(RoutineNotificationMode.FAILURES_ONLY) })

        // 2. Paired helper copy describes Hermes Inbox sync
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(
                hasText(
                    "Scheduled routine alerts sync with Hermes Inbox across both Settings and the Routines tab.",
                    substring = true,
                ),
            )
        composeTestRule.onNodeWithText(
            "Scheduled routine alerts sync with Hermes Inbox across both Settings and the Routines tab.",
            substring = true,
        ).assertIsDisplayed()

        // 3. Cached scheduled routine shows synced "Digest" badge and opens JobRuleBottomSheet
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.NOTIF_ROUTINE_ROW_PREFIX}${RoutineNotificationKey.cron("radar", "job-brief")}"))
        composeTestRule.onNodeWithText("Digest").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${HostControlTestTags.NOTIF_ROUTINE_ROW_PREFIX}${RoutineNotificationKey.cron("radar", "job-brief")}")
            .performClick()
        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.SHEET_ROOT).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${JobRuleSheetTestTags.MODE_OPTION_PREFIX}${InboxJobRuleEntity.MODE_IMMEDIATE}")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.SAVE_BUTTON)
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, ruleUpdates.size)
        assertEquals("radar", ruleUpdates[0].first)
        assertEquals("job-brief", ruleUpdates[0].second)
        assertEquals(InboxJobRuleEntity.MODE_IMMEDIATE, ruleUpdates[0].third.mode)

        // 4. Uncached scheduled routine constructs a default draft rule and dispatches onUpdateJobRule
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.NOTIF_ROUTINE_ROW_PREFIX}${RoutineNotificationKey.cron("ops", "job-audit")}"))
        composeTestRule.onNodeWithText("Failures").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${HostControlTestTags.NOTIF_ROUTINE_ROW_PREFIX}${RoutineNotificationKey.cron("ops", "job-audit")}")
            .performClick()
        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.SHEET_ROOT).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${JobRuleSheetTestTags.MODE_OPTION_PREFIX}${InboxJobRuleEntity.MODE_DIGEST}")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.SAVE_BUTTON)
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(2, ruleUpdates.size)
        assertEquals("ops", ruleUpdates[1].first)
        assertEquals("job-audit", ruleUpdates[1].second)
        assertEquals(InboxJobRuleEntity.MODE_DIGEST, ruleUpdates[1].third.mode)
        assertFalse(localActions.any { it is NotificationSettingsAction.SetRoutineAlertOverride })

        // 5. Event trigger continues to open local RoutineAlertOverrideSheet and dispatches SetRoutineAlertOverride
        val triggerKey = RoutineNotificationKey.trigger("reviewer", "trig-pr")
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.NOTIF_ROUTINE_ROW_PREFIX}$triggerKey"))
        composeTestRule.onNodeWithTag("${HostControlTestTags.NOTIF_ROUTINE_ROW_PREFIX}$triggerKey")
            .performClick()
        composeTestRule.onNodeWithText("Always notify").performClick()
        composeTestRule.waitForIdle()

        assertTrue(
            localActions.any {
                it == NotificationSettingsAction.SetRoutineAlertOverride(triggerKey, RoutineAlertOverride.ALWAYS)
            },
        )
    }

    @Test
    fun unpairedNotificationSettings_keepsLocalPolicyExpandedAndOpensOverrideSheet() {
        val job = CronJobItem(
            id = "job-local",
            name = "Local Backup",
            scheduleDisplay = "0 3 * * *",
            deliver = JsonPrimitive("local"),
            profileName = "ops",
        )
        val localActions = mutableListOf<NotificationSettingsAction>()
        val unpairedBindings = InboxHubBindings(
            uiState = HermesInboxUiState(server = null),
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                NotificationSettingsSubScreen(
                    preferences = UserPreferences(routineNotificationMode = RoutineNotificationMode.SELECTED_ONLY),
                    cronJobs = listOf(job),
                    eventTriggers = emptyList(),
                    isLoadingRoutines = false,
                    onAction = { localActions += it },
                    onBack = {},
                    calmerMotion = true,
                    categoryBackEdge = 0,
                    categoryBackProgress = 0f,
                    inboxBindings = unpairedBindings,
                )
            }
        }

        // Unpaired shows ROUTINES & TRIGGERS expanded and no Local fallback toggle
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.NOTIF_ROUTINE_MODE_PREFIX}${RoutineNotificationMode.SELECTED_ONLY.name}"))
        composeTestRule.onNodeWithText("ROUTINES & TRIGGERS").assertIsDisplayed()
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIF_LOCAL_FALLBACK_TOGGLE).assertDoesNotExist()

        // Tapping cron routine opens local RoutineAlertOverrideSheet
        val routineKey = RoutineNotificationKey.cron("ops", "job-local")
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.NOTIF_ROUTINE_ROW_PREFIX}$routineKey"))
        composeTestRule.onNodeWithTag("${HostControlTestTags.NOTIF_ROUTINE_ROW_PREFIX}$routineKey").performClick()
        composeTestRule.onNodeWithText("Always notify").performClick()
        composeTestRule.waitForIdle()

        assertTrue(
            localActions.any {
                it == NotificationSettingsAction.SetRoutineAlertOverride(routineKey, RoutineAlertOverride.ALWAYS)
            },
        )
    }

    @Test
    fun pairedRoutinesHub_showsSyncedBadges_routesCronAndHeaderChipToHermesInbox_andTriggersLocal() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path?.startsWith("/api/cron/jobs") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        [
                          {
                            "id": "job-cached",
                            "name": "Morning Brief",
                            "schedule_display": "0 8 * * *",
                            "enabled": true,
                            "state": "scheduled",
                            "deliver": "inbox",
                            "profile": "radar"
                          },
                          {
                            "id": "job-draft",
                            "name": "Nightly Audit",
                            "schedule_display": "0 2 * * *",
                            "enabled": true,
                            "state": "scheduled",
                            "deliver": "local",
                            "profile": "ops"
                          }
                        ]
                        """.trimIndent(),
                    )
                request.path?.startsWith("/api/cron/delivery-targets") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"targets":[]}""")
                request.path?.startsWith("/api/triggers") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "triggers": [
                            {
                              "id": "trig-hook",
                              "name": "Deploy Webhook",
                              "source": "webhook",
                              "profile": "ops",
                              "enabled": true,
                              "deliver": "local"
                            }
                          ]
                        }
                        """.trimIndent(),
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val viewModel = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        val cachedRule = InboxJobRuleEntity(
            machineId = machine.machineId,
            profileName = "radar",
            jobId = "job-cached",
            jobName = "Morning Brief",
            mode = InboxJobRuleEntity.MODE_DIGEST,
        )
        val ruleUpdates = mutableListOf<Triple<String, String, InboxJobRuleUpdateRequest>>()
        var openedNotificationSettings = false

        val bindings = InboxHubBindings(
            uiState = HermesInboxUiState(
                isPaired = true,
                server = pairedServerEntity(),
                jobRules = listOf(cachedRule),
            ),
            onUpdateJobRule = { profile, jobId, req ->
                ruleUpdates += Triple(profile, jobId, req)
            },
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                RoutinesHubScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenSession = { _, _, _, _, _ -> },
                    inboxBindings = bindings,
                    onOpenNotificationSettings = { openedNotificationSettings = true },
                )
            }
        }

        waitUntil { viewModel.uiState.value.cronJobs.size == 2 }
        composeTestRule.waitForIdle()

        // 1. Header alerts chip routes to Hermes Inbox rules (Notification Settings), not local RoutineGlobalPolicySheet
        composeTestRule.onNodeWithTag(RoutinesTestTags.ROUTINE_ALERTS_POLICY_CHIP).performClick()
        composeTestRule.waitForIdle()
        assertTrue(openedNotificationSettings)
        assertTrue(composeTestRule.onAllNodesWithText("Routine Alert Settings").fetchSemanticsNodes().isEmpty())

        // 2. Cached cron card shows synced "Digest" badge
        composeTestRule.onNodeWithText("Digest").assertIsDisplayed()

        // 3. Uncached cron card shows default "Failures" badge and opens JobRuleBottomSheet (draft) on click
        composeTestRule.onNodeWithTag("${RoutinesTestTags.CRON_ALERT_BUTTON_PREFIX}job-draft").performClick()
        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.SHEET_ROOT).assertIsDisplayed()
        composeTestRule.onNodeWithTag("${JobRuleSheetTestTags.MODE_OPTION_PREFIX}${InboxJobRuleEntity.MODE_QUIET}")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag(JobRuleSheetTestTags.SAVE_BUTTON)
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, ruleUpdates.size)
        assertEquals("ops", ruleUpdates[0].first)
        assertEquals("job-draft", ruleUpdates[0].second)
        assertEquals(InboxJobRuleEntity.MODE_QUIET, ruleUpdates[0].third.mode)

        // 4. Event trigger still opens local RoutineAlertOverrideSheet
        composeTestRule.onNodeWithTag("${RoutinesTestTags.TRIGGER_ALERT_BUTTON_PREFIX}trig-hook").performClick()
        composeTestRule.onNodeWithText("Always notify").performClick()
        val triggerKey = RoutineNotificationKey.trigger("ops", "trig-hook")
        waitUntil { viewModel.uiState.value.routineAlertOverrideFor(triggerKey) == RoutineAlertOverride.ALWAYS }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1280dp-h900dp")
    fun pairedRoutinesWideWorkspace_rendersSyncedBadgeAndRoutesDetailAlertsToCronCallback() {
        val job = CronJobItem(
            id = "job-wide-paired",
            name = "Weekly Digest",
            prompt = "Summarize weekly metrics.",
            scheduleDisplay = "0 9 * * 1",
            profileName = "ops",
        )
        val rule = InboxJobRuleEntity(
            machineId = machine.machineId,
            profileName = "ops",
            jobId = "job-wide-paired",
            jobName = "Weekly Digest",
            mode = InboxJobRuleEntity.MODE_DIGEST,
        )
        val uiState = RoutinesUiState(
            machine = machine,
            cronJobs = listOf(job),
            routineNotificationMode = RoutineNotificationMode.SELECTED_ONLY,
        )

        var configuredCronJob: CronJobItem? = null
        var localAlertKey: String? = null

        composeTestRule.setContent {
            HyloExpressiveTheme {
                RoutinesWideWorkspace(
                    layoutMode = RoutinesLayoutMode.THREE_PANE,
                    uiState = uiState,
                    selectedItem = SelectedRoutineItem.CronJob(job),
                    hasActiveFilters = false,
                    isEventsFilter = false,
                    onClearFilters = {},
                    onTriggerJob = {},
                    onPauseOrResumeJob = {},
                    onConfigureAlerts = { localAlertKey = it },
                    isPairedInbox = true,
                    findPairedJobRule = { profile, jobId ->
                        if (profile == "ops" && jobId == "job-wide-paired") rule else null
                    },
                    onConfigureCronAlerts = { configuredCronJob = it },
                    onEditJob = {},
                    onCancelJob = {},
                    onDeleteJob = {},
                    onRefreshJobRuns = {},
                    onTestTrigger = {},
                    onPauseOrResumeTrigger = {},
                    onEditTrigger = {},
                    onRotateTriggerSecret = {},
                    onDeleteTrigger = {},
                    onRefreshTriggerDeliveries = {},
                    onOpenSession = { _, _, _, _, _ -> },
                    listPane = { mod ->
                        Box(modifier = mod) {
                            Text("List Pane")
                        }
                    },
                )
            }
        }

        composeTestRule.onNodeWithTag(RoutinesWideTestTags.DETAIL_ACTION_ALERTS).assertIsDisplayed()
        composeTestRule.onNodeWithText("Alerts · Digest").assertIsDisplayed()
        composeTestRule.onNodeWithTag(RoutinesWideTestTags.DETAIL_ACTION_ALERTS).performClick()

        assertNotNull(configuredCronJob)
        assertEquals("job-wide-paired", configuredCronJob?.id)
        assertEquals(null, localAlertKey)
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        composeTestRule.waitUntil(timeoutMillis = timeoutMs) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            predicate()
        }
    }
}
