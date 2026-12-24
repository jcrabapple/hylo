package app.pixelmark.hylo.system

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationKey
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.ApprovalRequestParams
import app.pixelmark.hylo.core.protocol.CronChangedPayload
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.MessageCompletePayload
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.protocol.TriggersChangedPayload
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.system.intent.HyloSystemAction
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.system.notifications.LiveTurnSnapshot
import app.pixelmark.hylo.system.notifications.LiveTurnStage
import app.pixelmark.hylo.ui.host.HostControlScreen
import app.pixelmark.hylo.ui.host.HostControlTab
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.settings.AppSettingsScreen
import app.pixelmark.hylo.ui.settings.AppSettingsTestTags
import app.pixelmark.hylo.ui.host.HostControlViewModel
import app.pixelmark.hylo.ui.host.NotificationSettingsAction
import app.pixelmark.hylo.ui.routines.RoutinesHubScreen
import app.pixelmark.hylo.ui.routines.RoutinesTestTags
import app.pixelmark.hylo.ui.routines.RoutinesViewModel
import java.io.File
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoutineAndChatNotificationsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var server: MockWebServer
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var credentialVault: InMemoryCredentialVault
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

        credentialVault = InMemoryCredentialVault()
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
            machineId = "m-notif",
            displayName = "Test Host",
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
            credentialVault.saveSessionToken(machine.machineId, "tok_notif_test")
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

    @Test
    fun activeChatVsRoutine_repliesAndApprovalsAreIndependentlyGatedAndChanneled() {
        val nm = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(nm)

        val manager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
            sessionSummaryDao = database.sessionSummaryDao(),
            restClient = restClient,
            routineHydrationDebounceMs = 0L,
        )
        manager.setPrimaryMachineForTest(machine)
        manager.setAppInForeground(false)

        val chatApproval = PendingServerRequest(
            id = "req-chat-1",
            rawId = JsonPrimitive("req-chat-1"),
            machineId = machine.machineId,
            sessionId = "sess-live-chat",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(sessionId = "sess-live-chat", requestId = "req-chat-1", command = "git status"),
            ),
            receivedAtEpochMs = 1_797_300_001_000L,
        )
        val routineApproval = PendingServerRequest(
            id = "req-routine-1",
            rawId = JsonPrimitive("req-routine-1"),
            machineId = machine.machineId,
            sessionId = "cron_backup_run_7",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(sessionId = "cron_backup_run_7", requestId = "req-routine-1", command = "rsync /data"),
            ),
            receivedAtEpochMs = 1_797_300_002_000L,
        )
        manager.recordRoutineSessionMeta(
            sessionId = "cron_backup_run_7",
            routineKey = RoutineNotificationKey.cron("ops", "job-backup"),
            routineName = "Nightly Backup",
            profileName = "ops",
        )

        // 1. Disable routine notifications & routine approvals, keep live chat enabled
        manager.setPreferencesForTest(
            UserPreferences(
                chatRepliesNotificationsEnabled = true,
                chatApprovalsNotificationsEnabled = true,
                routineNotificationMode = RoutineNotificationMode.OFF,
                routineApprovalsNotificationsEnabled = false,
            ),
        )
        manager.syncApprovalAlerts(listOf(chatApproval, routineApproval))

        val chatApprovalNotif = shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-chat-1"))
        assertNotNull(chatApprovalNotif)
        assertEquals(HyloLiveUpdateManager.CHANNEL_APPROVALS, chatApprovalNotif.channelId)
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-routine-1")))

        // Active chat reply still posts even though routineNotificationMode == OFF
        manager.publishLiveUpdate(
            LiveTurnSnapshot(
                machineId = machine.machineId,
                profileName = "default",
                sessionId = "sess-live-chat",
                title = "Fix build",
                stage = LiveTurnStage.STREAMING,
            ),
        )
        manager.handleGatewayEvent(
            sessionId = "sess-live-chat",
            event = GatewayEvent.MessageComplete(MessageCompletePayload(text = "Build is fixed.")),
        )
        val chatReplyNotif = shadowNm.getNotification(
            HyloLiveUpdateManager.completionNotificationId("reply:${machine.machineId}:sess-live-chat"),
        )
        assertNotNull(chatReplyNotif)
        assertEquals(HyloLiveUpdateManager.CHANNEL_CHAT_REPLIES, chatReplyNotif.channelId)

        // 2. Flip: enable routine approvals, disable chat approvals -> routine posts on CHANNEL_ROUTINE_APPROVALS, chat cancels!
        manager.setPreferencesForTest(
            UserPreferences(
                chatRepliesNotificationsEnabled = false,
                chatApprovalsNotificationsEnabled = false,
                routineNotificationMode = RoutineNotificationMode.SELECTED_ONLY,
                routineApprovalsNotificationsEnabled = true,
            ),
        )
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-chat-1")))
        val routineApprovalNotif = shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-routine-1"))
        assertNotNull(routineApprovalNotif)
        assertEquals(HyloLiveUpdateManager.CHANNEL_ROUTINE_APPROVALS, routineApprovalNotif.channelId)
        assertEquals(
            "@ops · Nightly Backup — Approval needed",
            routineApprovalNotif.extras.getString(Notification.EXTRA_TITLE),
        )
    }

    @Test
    fun stockCronChangedHydration_suppressesSilentAndNonRunUpdatesAndPostsSpecificRunAlerts() = runBlocking {
        val nm = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(nm)

        val jobsJsonRef = AtomicReference(
            """
            [
              {
                "id": "job-silent",
                "name": "Silent Cache Sweep",
                "schedule_display": "every 15m",
                "enabled": true,
                "state": "scheduled",
                "last_run_at": "2026-12-17T08:00:00Z",
                "last_status": "ok",
                "deliver": "local",
                "profile": "ops"
              },
              {
                "id": "job-brief",
                "name": "Morning Brief",
                "schedule_display": "0 8 * * *",
                "enabled": true,
                "state": "scheduled",
                "last_run_at": "2026-12-17T08:00:00Z",
                "last_status": "ok",
                "deliver": "inbox",
                "profile": "radar"
              },
              {
                "id": "job-backup",
                "name": "Nightly Backup",
                "schedule_display": "0 2 * * *",
                "enabled": true,
                "state": "scheduled",
                "last_run_at": "2026-12-17T02:00:00Z",
                "last_status": "ok",
                "deliver": "local",
                "profile": "ops"
              }
            ]
            """.trimIndent(),
        )

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path?.startsWith("/api/cron/jobs/job-brief/runs") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "runs": [
                            {
                              "id": "sess-brief-run-42",
                              "source": "cron",
                              "cron_job_id": "job-brief",
                              "preview": "**3 PRs merged** and 1 release note drafted."
                            }
                          ],
                          "limit": 1
                        }
                        """.trimIndent(),
                    )
                request.path?.startsWith("/api/cron/jobs") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(jobsJsonRef.get())
                request.path?.startsWith("/api/triggers") == true -> MockResponse().setResponseCode(404)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val briefKey = RoutineNotificationKey.cron("radar", "job-brief")
        val backupKey = RoutineNotificationKey.cron("ops", "job-backup")
        val manager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
            restClient = restClient,
            routineHydrationDebounceMs = 0L,
        )
        manager.setPrimaryMachineForTest(machine)
        manager.setAppInForeground(false)
        manager.setPreferencesForTest(
            UserPreferences(
                routineNotificationMode = RoutineNotificationMode.SELECTED_ONLY,
                routineAlertOverrides = mapOf(
                    briefKey to RoutineAlertOverride.ALWAYS,
                    backupKey to RoutineAlertOverride.FAILURES_ONLY,
                ),
            ),
        )

        // 1. Seed baseline -> zero notifications posted for historical runs
        manager.seedRoutineBaselines(machine)
        assertTrue(shadowNm.allNotifications.isEmpty())

        // 2. Non-run CronChanged (no job advanced last_run_at) -> zero notifications (never generic!)
        manager.hydrateAndNotifyCronChanges(machine)
        assertTrue(shadowNm.allNotifications.isEmpty())

        // 3. Silent routine completes + Backup succeeds (FAILURES_ONLY) -> STILL zero notifications!
        jobsJsonRef.set(
            """
            [
              {
                "id": "job-silent",
                "name": "Silent Cache Sweep",
                "schedule_display": "every 15m",
                "enabled": true,
                "state": "scheduled",
                "last_run_at": "2026-12-17T08:15:00Z",
                "last_status": "ok",
                "deliver": "local",
                "profile": "ops"
              },
              {
                "id": "job-brief",
                "name": "Morning Brief",
                "schedule_display": "0 8 * * *",
                "enabled": true,
                "state": "scheduled",
                "last_run_at": "2026-12-17T08:00:00Z",
                "last_status": "ok",
                "deliver": "inbox",
                "profile": "radar"
              },
              {
                "id": "job-backup",
                "name": "Nightly Backup",
                "schedule_display": "0 2 * * *",
                "enabled": true,
                "state": "scheduled",
                "last_run_at": "2026-12-17T08:15:00Z",
                "last_status": "ok",
                "deliver": "local",
                "profile": "ops"
              }
            ]
            """.trimIndent(),
        )
        manager.hydrateAndNotifyCronChanges(machine)
        assertTrue(shadowNm.allNotifications.isEmpty())

        // 4. Morning Brief finishes (ALWAYS) AND Nightly Backup fails (FAILURES_ONLY) -> both post specific alerts!
        jobsJsonRef.set(
            """
            [
              {
                "id": "job-silent",
                "name": "Silent Cache Sweep",
                "schedule_display": "every 15m",
                "enabled": true,
                "state": "scheduled",
                "last_run_at": "2026-12-17T08:30:00Z",
                "last_status": "ok",
                "deliver": "local",
                "profile": "ops"
              },
              {
                "id": "job-brief",
                "name": "Morning Brief",
                "schedule_display": "0 8 * * *",
                "enabled": true,
                "state": "scheduled",
                "last_run_at": "2026-12-17T08:30:00Z",
                "last_status": "ok",
                "deliver": "inbox",
                "profile": "radar"
              },
              {
                "id": "job-backup",
                "name": "Nightly Backup",
                "schedule_display": "0 2 * * *",
                "enabled": true,
                "state": "error",
                "last_run_at": "2026-12-17T08:30:00Z",
                "last_status": "error",
                "last_error": "Disk full on /mnt/backup",
                "failure_streak": 1,
                "deliver": "local",
                "profile": "ops"
              }
            ]
            """.trimIndent(),
        )
        manager.hydrateAndNotifyCronChanges(machine)

        assertEquals(2, shadowNm.allNotifications.size)
        val briefNotifId = HyloLiveUpdateManager.routineNotificationId("cron:radar:job-brief:2026-12-17T08:30:00Z")
        val briefNotif = shadowNm.getNotification(briefNotifId)
        assertNotNull(briefNotif)
        assertEquals("@radar · Morning Brief", briefNotif.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("3 PRs merged and 1 release note drafted.", briefNotif.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(HyloLiveUpdateManager.CHANNEL_ROUTINES, briefNotif.channelId)
        val briefTapIntent = Shadows.shadowOf(briefNotif.contentIntent).savedIntent
        val parsedTap = HyloSystemIntents.parseSystemAction(context, briefTapIntent) as? HyloSystemAction.OpenSession
        assertNotNull(parsedTap)
        assertEquals("sess-brief-run-42", parsedTap?.sessionId)
        assertEquals("radar", parsedTap?.profileName)

        val backupNotifId = HyloLiveUpdateManager.routineNotificationId("cron:ops:job-backup:2026-12-17T08:30:00Z")
        val backupNotif = shadowNm.getNotification(backupNotifId)
        assertNotNull(backupNotif)
        assertEquals("@ops · Nightly Backup failed", backupNotif.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Disk full on /mnt/backup", backupNotif.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun enrichedCronAndTriggersEvents_suppressNonRunActions() {
        val nm = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(nm)

        val manager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
        )
        manager.setPrimaryMachineForTest(machine)
        manager.setAppInForeground(false)
        manager.setPreferencesForTest(
            UserPreferences(routineNotificationMode = RoutineNotificationMode.ALL),
        )

        // Paused / updated / started cron actions produce zero notifications
        listOf("paused", "updated", "started", "deleted").forEach { action ->
            manager.handleGatewayEvent(
                sessionId = "",
                event = GatewayEvent.CronChanged(
                    CronChangedPayload(
                        profile = "ops",
                        jobId = "job-1",
                        jobName = "Health Check",
                        action = action,
                    ),
                ),
            )
        }
        manager.handleGatewayEvent(
            sessionId = "",
            event = GatewayEvent.TriggersChanged(
                TriggersChangedPayload(
                    profile = "ops",
                    triggerId = "trg-1",
                    triggerName = "GitHub Issues",
                    action = "paused",
                ),
            ),
        )
        assertTrue(shadowNm.allNotifications.isEmpty())

        // Completed trigger run posts specific alert
        manager.handleGatewayEvent(
            sessionId = "",
            event = GatewayEvent.TriggersChanged(
                TriggersChangedPayload(
                    profile = "ops",
                    triggerId = "trg-1",
                    triggerName = "GitHub Issues",
                    status = "completed",
                    preview = "Triaged issue #412",
                    deliveryId = "del-412",
                ),
            ),
        )
        val triggerNotif = shadowNm.getNotification(
            HyloLiveUpdateManager.routineNotificationId("trigger:ops:trg-1:del-412"),
        )
        assertNotNull(triggerNotif)
        assertEquals("@ops · GitHub Issues", triggerNotif.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Triaged issue #412", triggerNotif.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun notificationSettingsSubScreen_separatesChatAndRoutineControlsAndSavesPerRoutineOverrides() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path?.startsWith("/api/config/schema") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"fields":{},"category_order":[]}""")
                request.path?.startsWith("/api/config/issues") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"issues":[]}""")
                request.path?.startsWith("/api/config") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{}""")
                request.path?.startsWith("/api/cron/jobs") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        [
                          {
                            "id": "job-morning",
                            "name": "Morning Brief",
                            "schedule_display": "0 8 * * *",
                            "enabled": true,
                            "state": "scheduled",
                            "deliver": "inbox",
                            "profile": "radar"
                          }
                        ]
                        """.trimIndent(),
                    )
                request.path?.startsWith("/api/triggers") == true -> MockResponse().setResponseCode(404)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dsFile = File(context.filesDir, "notif_ui_test_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = prefsScope, produceFile = { dsFile })
        val preferencesRepository = HyloPreferencesRepository(dataStore)
        val viewModel = HostControlViewModel(
            machineDao = database.machineDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(UserPreferences())
                AppSettingsScreen(
                    userPreferences = prefs,
                    notificationCronJobs = uiState.notificationCronJobs,
                    notificationEventTriggers = uiState.notificationEventTriggers,
                    isLoadingNotificationRoutines = uiState.isLoadingNotificationRoutines,
                    onBack = {},
                    onOpenAppearanceSheet = {},
                    onAppModeChange = {},
                    onChatSettingsAction = {},
                    onNotificationSettingsAction = { action ->
                        prefsScope.launch {
                            when (action) {
                                is NotificationSettingsAction.SetChatRepliesEnabled ->
                                    preferencesRepository.setChatRepliesNotificationsEnabled(action.enabled)
                                is NotificationSettingsAction.SetChatApprovalsEnabled ->
                                    preferencesRepository.setChatApprovalsNotificationsEnabled(action.enabled)
                                is NotificationSettingsAction.SetChatBubblesEnabled ->
                                    preferencesRepository.setChatBubblesEnabled(action.enabled)
                                is NotificationSettingsAction.SetRoutineNotificationMode ->
                                    preferencesRepository.setRoutineNotificationMode(action.mode)
                                is NotificationSettingsAction.SetRoutineApprovalsEnabled ->
                                    preferencesRepository.setRoutineApprovalsNotificationsEnabled(action.enabled)
                                is NotificationSettingsAction.SetRoutineAlertOverride ->
                                    preferencesRepository.setRoutineAlertOverride(action.routineKey, action.override)
                                NotificationSettingsAction.ClearAllRoutineAlertOverrides ->
                                    preferencesRepository.clearAllRoutineAlertOverrides()
                            }
                        }
                    },
                    onSystemReliabilityAction = {},
                    onRefreshNotificationRoutines = viewModel::refreshNotificationRoutines,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(AppSettingsTestTags.MENU_LIST)
            .performScrollToNode(hasTestTag(HostControlTestTags.APP_NOTIFICATIONS_ROW))
        composeTestRule.onNodeWithTag(HostControlTestTags.APP_NOTIFICATIONS_ROW).performClick()
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN).assertIsDisplayed()

        // Toggle chat replies off, leave chat approvals on
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIF_CHAT_REPLIES_SWITCH).performClick()
        waitUntil { runBlocking { !preferencesRepository.preferences.first().chatRepliesNotificationsEnabled } }
        assertTrue(runBlocking { preferencesRepository.preferences.first().chatApprovalsNotificationsEnabled })

        // Toggle routine approvals off independently of chat approvals
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.NOTIF_ROUTINE_APPROVALS_SWITCH))
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIF_ROUTINE_APPROVALS_SWITCH).performClick()
        waitUntil { runBlocking { !preferencesRepository.preferences.first().routineApprovalsNotificationsEnabled } }
        assertTrue(runBlocking { preferencesRepository.preferences.first().chatApprovalsNotificationsEnabled })

        // Wait for routine list to hydrate and set per-routine override -> Always notify
        val routineKey = RoutineNotificationKey.cron("radar", "job-morning")
        waitUntil { viewModel.uiState.value.notificationCronJobs.isNotEmpty() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.NOTIF_ROUTINE_ROW_PREFIX}$routineKey"))
        composeTestRule.onNodeWithTag("${HostControlTestTags.NOTIF_ROUTINE_ROW_PREFIX}$routineKey").performClick()
        composeTestRule.onNodeWithText("Always notify").performClick()
        waitUntil {
            runBlocking {
                preferencesRepository.preferences.first().routineAlertOverrideFor(routineKey) ==
                    RoutineAlertOverride.ALWAYS
            }
        }

        prefsScope.cancel()
    }

    @Test
    fun routinesHub_allowsPerRoutineAndGlobalAlertControlsDirectlyOnCards() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path?.startsWith("/api/cron/jobs") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        [
                          {
                            "id": "job-digest",
                            "name": "Evening Digest",
                            "schedule_display": "0 18 * * *",
                            "enabled": true,
                            "state": "scheduled",
                            "deliver": "inbox",
                            "profile": "default"
                          }
                        ]
                        """.trimIndent(),
                    )
                request.path?.startsWith("/api/cron/delivery-targets") == true -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"targets":[]}""")
                request.path?.startsWith("/api/triggers") == true -> MockResponse().setResponseCode(404)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val viewModel = RoutinesViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
        )

        composeTestRule.setContent {
            HyloExpressiveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                RoutinesHubScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onOpenSession = { _, _, _, _, _ -> },
                )
            }
        }

        waitUntil { viewModel.uiState.value.cronJobs.isNotEmpty() }
        composeTestRule.waitForIdle()

        // Tap per-routine alert button -> choose Always notify
        composeTestRule.onNodeWithTag("${RoutinesTestTags.CRON_ALERT_BUTTON_PREFIX}job-digest").performClick()
        composeTestRule.onNodeWithText("Always notify").performClick()
        val key = RoutineNotificationKey.cron("default", "job-digest")
        waitUntil { viewModel.uiState.value.routineAlertOverrideFor(key) == RoutineAlertOverride.ALWAYS }

        // Tap global alerts policy chip -> switch to Failures only
        composeTestRule.onNodeWithTag(RoutinesTestTags.ROUTINE_ALERTS_POLICY_CHIP).performClick()
        composeTestRule.onNodeWithText("Failures only").performClick()
        waitUntil { viewModel.uiState.value.routineNotificationMode == RoutineNotificationMode.FAILURES_ONLY }
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        composeTestRule.waitUntil(timeoutMillis = timeoutMs) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            predicate()
        }
    }
}
