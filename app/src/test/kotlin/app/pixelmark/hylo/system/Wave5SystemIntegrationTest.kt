package app.pixelmark.hylo.system

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableString
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.ForegroundActivityTracker
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionStatus
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.ApprovalRequestParams
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.ClarifyQuestion
import app.pixelmark.hylo.core.protocol.ClarifyRequestParams
import app.pixelmark.hylo.core.protocol.CronChangedPayload
import app.pixelmark.hylo.core.protocol.ErrorPayload
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.MessageCompletePayload
import app.pixelmark.hylo.core.protocol.MessageDeltaPayload
import app.pixelmark.hylo.core.protocol.MessageStartPayload
import app.pixelmark.hylo.core.protocol.SecretRequestParams
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.protocol.SideAgentCompletePayload
import app.pixelmark.hylo.core.protocol.SubagentEventPayload
import app.pixelmark.hylo.core.protocol.SudoRequestParams
import app.pixelmark.hylo.core.protocol.ToolStartPayload
import app.pixelmark.hylo.core.protocol.VaultUnlockRequestParams
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.system.intent.HyloSystemAction
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.system.notifications.HyloNotificationActionReceiver
import app.pixelmark.hylo.system.notifications.LiveTurnSnapshot
import app.pixelmark.hylo.system.notifications.LiveTurnStage
import app.pixelmark.hylo.system.tile.HyloQuickSettingsTileService
import app.pixelmark.hylo.system.widget.HyloWidgetUpdater
import app.pixelmark.hylo.system.widget.WidgetSnapshot
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Wave5SystemIntegrationTest {

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var liveUpdateManager: HyloLiveUpdateManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        okHttpClient = OkHttpClient()
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
        liveUpdateManager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
        )
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        engineScope.cancel()
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun liveUpdateManagerTracksTurnLifecycleAndSubagentsAndPostsChannels() {
        val application = context as android.app.Application
        Shadows.shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)

        liveUpdateManager.ensureChannelsCreated()
        assertNotNull(notificationManager.getNotificationChannel(HyloLiveUpdateManager.CHANNEL_LIVE_UPDATES))
        assertNotNull(notificationManager.getNotificationChannel(HyloLiveUpdateManager.CHANNEL_APPROVALS))

        // MessageStart -> Thinking
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-42",
            event = GatewayEvent.MessageStart(MessageStartPayload(displayText = "Analyzing repo")),
        )
        assertEquals(LiveTurnStage.THINKING, liveUpdateManager.activeTurn.value?.stage)
        val notif1 = shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
        assertNotNull(notif1)
        assertTrue((notif1.flags and Notification.FLAG_ONGOING_EVENT) != 0)

        // ToolStart -> Running tools
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-42",
            event = GatewayEvent.ToolStart(ToolStartPayload(toolId = "t1", name = "terminal")),
        )
        assertEquals(LiveTurnStage.TOOL_RUNNING, liveUpdateManager.activeTurn.value?.stage)
        assertEquals(1, liveUpdateManager.activeTurn.value?.toolCount)

        // MessageDelta -> Streaming
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-42",
            event = GatewayEvent.MessageDelta(MessageDeltaPayload(text = "Done.")),
        )
        assertEquals(LiveTurnStage.STREAMING, liveUpdateManager.activeTurn.value?.stage)

        // Subagent start keeps live update alive even after main MessageComplete
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-42",
            event = GatewayEvent.SubagentActivity(
                kind = GatewayEvent.EVENT_SUBAGENT_START,
                payload = SubagentEventPayload(subagentId = "sub-1", goal = "Verify lint"),
            ),
        )
        assertEquals(1, liveUpdateManager.activeTurn.value?.activeSubagents)

        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-42",
            event = GatewayEvent.MessageComplete(MessageCompletePayload(text = "Done.")),
        )
        assertNotNull(liveUpdateManager.activeTurn.value)

        // Completing subagent clears the ongoing Live Update notification
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-42",
            event = GatewayEvent.SubagentActivity(
                kind = GatewayEvent.EVENT_SUBAGENT_COMPLETE,
                payload = SubagentEventPayload(subagentId = "sub-1", status = "completed"),
            ),
        )
        assertNull(liveUpdateManager.activeTurn.value)
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID))
    }

    @Test
    fun approvalAndSecretServerRequestsPostAndCancelNotificationsWithoutLeakingSecrets() {
        val application = context as android.app.Application
        Shadows.shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)

        val approvalReq = PendingServerRequest(
            id = "req-approve-1",
            rawId = JsonPrimitive("req-approve-1"),
            machineId = "m-1",
            sessionId = "sess-1",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(
                    sessionId = "sess-1",
                    requestId = "req-approve-1",
                    command = "rm -rf /tmp/cache",
                ),
            ),
            receivedAtEpochMs = 1_797_300_000_000L,
        )
        val secretReq = PendingServerRequest(
            id = "req-secret-2",
            rawId = JsonPrimitive("req-secret-2"),
            machineId = "m-1",
            sessionId = "sess-1",
            method = "secret",
            payload = ServerRequestPayload.Secret(
                SecretRequestParams(
                    sessionId = "sess-1",
                    prompt = "SUPER_SENSITIVE_TOKEN_PROMPT",
                ),
            ),
            receivedAtEpochMs = 1_797_300_000_000L,
        )

        liveUpdateManager.syncApprovalAlerts(listOf(approvalReq, secretReq))

        val approvalNotif = shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-approve-1"))
        val secretNotif = shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-secret-2"))
        assertNotNull(approvalNotif)
        assertNotNull(secretNotif)
        assertEquals("Approval needed", approvalNotif.extras.getString(Notification.EXTRA_TITLE))
        val secretText = secretNotif.extras.getString(Notification.EXTRA_TEXT).orEmpty()
        assertFalse(secretText.contains("SUPER_SENSITIVE_TOKEN_PROMPT"))

        // Answering removes both alerts
        liveUpdateManager.syncApprovalAlerts(emptyList())
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-approve-1")))
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-secret-2")))
    }

    @Test
    fun systemIntentsParseShareSheetTextImagesAndDeepLinksAndClearOnceConsumed() {
        val textShare = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Android 16 Docs")
            putExtra(Intent.EXTRA_TEXT, "https://developer.android.com/live-updates")
        }
        val parsedText = HyloSystemIntents.parseSystemAction(context, textShare) as HyloSystemAction.StartNewChat
        assertEquals(
            "Android 16 Docs\nhttps://developer.android.com/live-updates",
            parsedText.initialText,
        )
        assertTrue(parsedText.sharedImageUris.isEmpty())
        assertTrue(parsedText.requiresConfirmation)
        HyloSystemIntents.clearConsumedSystemAction(textShare)
        assertNull(HyloSystemIntents.parseSystemAction(context, textShare))

        val imageUri = Uri.parse("content://media/external/images/media/77")
        val imageShare = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, imageUri)
        }
        val parsedImage = HyloSystemIntents.parseSystemAction(context, imageShare) as HyloSystemAction.StartNewChat
        assertEquals(listOf(imageUri), parsedImage.sharedImageUris)
        assertTrue(parsedImage.requiresConfirmation)

        val multiShare = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(imageUri))
            putExtra(Intent.EXTRA_TEXT, "Inspect these screenshots")
        }
        val parsedMulti = HyloSystemIntents.parseSystemAction(context, multiShare) as HyloSystemAction.StartNewChat
        assertEquals("Inspect these screenshots", parsedMulti.initialText)
        assertEquals(listOf(imageUri), parsedMulti.sharedImageUris)
        assertTrue(parsedMulti.requiresConfirmation)

        val openSession = HyloSystemIntents.openSessionIntent(
            context = context,
            machineId = "m-1",
            profileName = "coder",
            sessionId = "sess-99",
            title = "Refactor",
        )
        val parsedSession = HyloSystemIntents.parseSystemAction(context, openSession) as HyloSystemAction.OpenSession
        assertEquals("m-1", parsedSession.machineId)
        assertEquals("coder", parsedSession.profileName)
        assertEquals("sess-99", parsedSession.sessionId)

        val openRoutines = HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.ROUTINES)
        val parsedDest = HyloSystemIntents.parseSystemAction(context, openRoutines) as HyloSystemAction.SelectDestination
        assertEquals(TopLevelDestination.ROUTINES, parsedDest.destination)
    }

    @Test
    fun homeScreenWidgetsInflateM3ERemoteViewsForQuickLauncherAndRecentChats() = runBlocking {
        val snapshot = WidgetSnapshot(
            hostDisplayName = "Snakepit Host",
            activeProfileName = "architect",
            machineId = "m-1",
            recentSessions = listOf(
                SessionSummaryEntity(
                    machineId = "m-1",
                    profileName = "architect",
                    sessionId = "s-1",
                    title = "Design Wave 5",
                    preview = "Live updates + widgets",
                    lastReply = "",
                    model = "gemini-4",
                    cwd = "/tmp",
                    source = "webapp",
                    messageCount = 6,
                    isRunning = true,
                    isPinned = false,
                    isArchived = false,
                    lastActiveAtEpochMs = 1_797_300_000_000L,
                    updatedAtEpochMs = 1_797_300_000_000L,
                ),
            ),
        )

        val quickViews = HyloWidgetUpdater.buildQuickLauncherViews(context, snapshot)
        val quickInflated = quickViews.apply(context, FrameLayout(context))
        assertEquals("Snakepit Host", quickInflated.findViewById<TextView>(R.id.widget_host_title).text.toString())
        assertEquals("@architect", quickInflated.findViewById<TextView>(R.id.widget_profile_subtitle).text.toString())

        val recentsViews = HyloWidgetUpdater.buildRecentChatsViews(context, snapshot)
        val recentsInflated = recentsViews.apply(context, FrameLayout(context))
        assertEquals(View.GONE, recentsInflated.findViewById<View>(R.id.widget_recents_empty).visibility)
        val row1 = recentsInflated.findViewById<TextView>(R.id.widget_recents_row_1)
        assertEquals(View.VISIBLE, row1.visibility)
        assertEquals("● Design Wave 5", row1.text.toString())
        assertEquals(View.GONE, recentsInflated.findViewById<View>(R.id.widget_recents_row_2).visibility)

        // Empty snapshot renders empty prompt cleanly
        val emptyViews = HyloWidgetUpdater.buildRecentChatsViews(context, WidgetSnapshot())
        val emptyInflated = emptyViews.apply(context, FrameLayout(context))
        assertEquals(View.VISIBLE, emptyInflated.findViewById<View>(R.id.widget_recents_empty).visibility)
    }

    @Test
    fun manifestDeclaresQuickSettingsTileWidgetsAndAndroid16NotificationPermissions() {
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS or
                android.content.pm.PackageManager.GET_SERVICES or
                android.content.pm.PackageManager.GET_RECEIVERS,
        )
        val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(android.Manifest.permission.POST_NOTIFICATIONS in permissions)
        assertTrue("android.permission.POST_PROMOTED_NOTIFICATIONS" in permissions)

        val services = pkgInfo.services?.map { it.name }.orEmpty()
        assertTrue(services.any { it.endsWith("HyloQuickSettingsTileService") })

        val receivers = pkgInfo.receivers?.map { it.name }.orEmpty()
        assertTrue(receivers.any { it.endsWith("HyloQuickLauncherWidgetProvider") })
        assertTrue(receivers.any { it.endsWith("HyloRecentChatsWidgetProvider") })
        assertTrue(receivers.any { it.endsWith("HyloNotificationActionReceiver") })
    }

    @Test
    fun liveUpdateManager_skipsReplaysSeparatesConcurrentSessionsAndClearsOnError() {
        val application = context as android.app.Application
        Shadows.shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)

        // Replayed events never trigger notifications
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-replay",
            event = GatewayEvent.MessageStart(MessageStartPayload(displayText = "Replayed turn")),
            isReplay = true,
        )
        assertNull(liveUpdateManager.activeTurn.value)
        assertTrue(shadowNm.allNotifications.isEmpty())

        // Two concurrent runs hold distinct notification IDs without overwriting each other
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-a",
            event = GatewayEvent.MessageStart(MessageStartPayload(displayText = "Turn A")),
        )
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-b",
            event = GatewayEvent.MessageStart(MessageStartPayload(displayText = "Turn B")),
        )
        assertEquals(2, shadowNm.allNotifications.size)
        assertNotNull(shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID))

        // GatewayEvent.Error for sess-a clears only sess-a, promoting sess-b as activeTurn
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-a",
            event = GatewayEvent.Error(ErrorPayload(message = "stream error")),
        )
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID))
        assertEquals(1, shadowNm.allNotifications.size)
        assertEquals("sess-b", liveUpdateManager.activeTurn.value?.sessionId)

        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-b",
            event = GatewayEvent.MessageComplete(MessageCompletePayload(text = "Done")),
        )
        assertNull(liveUpdateManager.activeTurn.value)
        assertTrue(shadowNm.allNotifications.isEmpty())
    }

    @Test
    fun liveUpdateManager_suppressesApprovalAlertsWhileForegroundedAndPostsWhenBackgrounded() {
        val application = context as android.app.Application
        Shadows.shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)

        val req = PendingServerRequest(
            id = "req-fg-1",
            rawId = JsonPrimitive("req-fg-1"),
            machineId = "m-1",
            sessionId = "sess-fg",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(sessionId = "sess-fg", requestId = "req-fg-1", command = "ls -la"),
            ),
            receivedAtEpochMs = 1_797_300_000_000L,
        )

        liveUpdateManager.setAppInForeground(true)
        liveUpdateManager.syncApprovalAlerts(listOf(req))
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId(req.id)))

        liveUpdateManager.setAppInForeground(false)
        assertNotNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId(req.id)))

        liveUpdateManager.setAppInForeground(true)
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId(req.id)))
    }

    @Test
    fun systemIntents_capsSharedTextMergesSubjectAndRejectsBlankSessionId() {
        val hugeText = "A".repeat(20_000)
        val shareSingle = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, hugeText)
        }
        val parsedSingle = HyloSystemIntents.parseSystemAction(context, shareSingle) as HyloSystemAction.StartNewChat
        assertEquals(HyloSystemIntents.MAX_SHARED_TEXT_CHARS, parsedSingle.initialText?.length)

        val shareMulti = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_SUBJECT, "Crash log")
            putExtra(Intent.EXTRA_TEXT, hugeText)
        }
        val parsedMulti = HyloSystemIntents.parseSystemAction(context, shareMulti) as HyloSystemAction.StartNewChat
        assertTrue(parsedMulti.initialText?.startsWith("Crash log\n") == true)
        assertEquals(HyloSystemIntents.MAX_SHARED_TEXT_CHARS, parsedMulti.initialText?.length)

        val blankSession = HyloSystemIntents.openSessionIntent(
            context = context,
            machineId = "m-1",
            profileName = "default",
            sessionId = "   ",
        )
        assertNull(HyloSystemIntents.parseSystemAction(context, blankSession))
    }

    @Test
    fun wave6_notificationActionsGateHighRiskAndSupportClarifyAndCronChannels() {
        val application = context as android.app.Application
        Shadows.shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)

        liveUpdateManager.ensureChannelsCreated()
        val channelIds = shadowNm.notificationChannels.map { (it as android.app.NotificationChannel).id }.toSet()
        assertTrue(HyloLiveUpdateManager.CHANNEL_CRON_BACKGROUND in channelIds)
        assertTrue(HyloLiveUpdateManager.CHANNEL_CHAT_REPLIES in channelIds)
        assertTrue(HyloLiveUpdateManager.CHANNEL_ROUTINE_APPROVALS in channelIds)

        val lowRiskReq = PendingServerRequest(
            id = "req-low",
            rawId = JsonPrimitive("req-low"),
            machineId = "m-1",
            sessionId = "sess-1",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(
                    sessionId = "sess-1",
                    requestId = "req-low",
                    command = "ls -la",
                    risk = "low",
                ),
            ),
            receivedAtEpochMs = 1_797_300_000_000L,
        )
        val highRiskReq = PendingServerRequest(
            id = "req-high",
            rawId = JsonPrimitive("req-high"),
            machineId = "m-1",
            sessionId = "sess-1",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(
                    sessionId = "sess-1",
                    requestId = "req-high",
                    command = "rm -rf /",
                    risk = "high",
                ),
            ),
            receivedAtEpochMs = 1_797_300_000_000L,
        )
        val smartDeniedReq = PendingServerRequest(
            id = "req-smart",
            rawId = JsonPrimitive("req-smart"),
            machineId = "m-1",
            sessionId = "sess-1",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(
                    sessionId = "sess-1",
                    requestId = "req-smart",
                    command = "chmod 777 /",
                    smartDenied = true,
                ),
            ),
            receivedAtEpochMs = 1_797_300_000_000L,
        )
        val sudoReq = PendingServerRequest(
            id = "req-sudo",
            rawId = JsonPrimitive("req-sudo"),
            machineId = "m-1",
            sessionId = "sess-1",
            method = "sudo",
            payload = ServerRequestPayload.Sudo(SudoRequestParams(sessionId = "sess-1", command = "id")),
            receivedAtEpochMs = 1_797_300_000_000L,
        )
        val vaultReq = PendingServerRequest(
            id = "req-vault",
            rawId = JsonPrimitive("req-vault"),
            machineId = "m-1",
            sessionId = "sess-1",
            method = "vault.unlock_prompt",
            payload = ServerRequestPayload.VaultUnlock(
                VaultUnlockRequestParams(sessionId = "sess-1", backend = "1p", displayName = "1P"),
            ),
            receivedAtEpochMs = 1_797_300_000_000L,
        )
        val singleClarifyReq = PendingServerRequest(
            id = "req-clarify-1",
            rawId = JsonPrimitive("req-clarify-1"),
            machineId = "m-1",
            sessionId = "sess-1",
            method = "clarify",
            payload = ServerRequestPayload.Clarify(
                ClarifyRequestParams(
                    sessionId = "sess-1",
                    questions = listOf(
                        ClarifyQuestion(qid = "q1", question = "Which env?", choices = listOf("staging", "prod")),
                    ),
                ),
            ),
            receivedAtEpochMs = 1_797_300_000_000L,
        )
        val multiClarifyReq = PendingServerRequest(
            id = "req-clarify-multi",
            rawId = JsonPrimitive("req-clarify-multi"),
            machineId = "m-1",
            sessionId = "sess-1",
            method = "clarify",
            payload = ServerRequestPayload.Clarify(
                ClarifyRequestParams(
                    sessionId = "sess-1",
                    questions = listOf(
                        ClarifyQuestion(qid = "q1", question = "Env?", multiSelect = true),
                    ),
                ),
            ),
            receivedAtEpochMs = 1_797_300_000_000L,
        )

        val lowNotif = liveUpdateManager.buildApprovalNotification(lowRiskReq)
        assertEquals(2, NotificationCompat.getActionCount(lowNotif))
        assertEquals("Approve once", NotificationCompat.getAction(lowNotif, 0)?.title?.toString())
        assertEquals("Deny", NotificationCompat.getAction(lowNotif, 1)?.title?.toString())

        assertEquals(0, NotificationCompat.getActionCount(liveUpdateManager.buildApprovalNotification(highRiskReq)))
        assertEquals(0, NotificationCompat.getActionCount(liveUpdateManager.buildApprovalNotification(smartDeniedReq)))
        assertEquals(0, NotificationCompat.getActionCount(liveUpdateManager.buildApprovalNotification(sudoReq)))
        assertEquals(0, NotificationCompat.getActionCount(liveUpdateManager.buildApprovalNotification(vaultReq)))

        val clarifyNotif = liveUpdateManager.buildApprovalNotification(singleClarifyReq)
        assertEquals(1, NotificationCompat.getActionCount(clarifyNotif))
        val clarifyAction = NotificationCompat.getAction(clarifyNotif, 0)!!
        assertEquals("Reply", clarifyAction.title?.toString())
        assertEquals(1, clarifyAction.remoteInputs?.size)
        assertEquals(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY, clarifyAction.remoteInputs?.first()?.resultKey)

        assertEquals(0, NotificationCompat.getActionCount(liveUpdateManager.buildApprovalNotification(multiClarifyReq)))
    }

    @Test
    fun wave6_notificationReceiverEnforcesTokenHighRiskGuardAndDispatchesResponses() {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val receivedClientMessages = CopyOnWriteArrayList<String>()
        val activeSocketRef = java.util.concurrent.atomic.AtomicReference<WebSocket?>(null)
        val wsReady = CountDownLatch(1)

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                activeSocketRef.set(webSocket)
                webSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{}}}""")
                wsReady.countDown()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                val id = frame["id"]?.jsonPrimitive?.content
                val method = frame["method"]?.jsonPrimitive?.content
                if (id != null && method != null) {
                    when (method) {
                        GatewayMethods.CLIENT_CAPABILITIES ->
                            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""")
                        GatewayMethods.RUNTIME_DESCRIBE ->
                            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"authority_epoch":1}}""")
                        GatewayMethods.PROFILES_LIST ->
                            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"profiles":[]}}""")
                        GatewayMethods.PROMPT_SUBMIT -> {
                            receivedClientMessages += text
                            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"status":"accepted"}}""")
                        }
                    }
                } else if (id != null) {
                    receivedClientMessages += text
                }
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_notif","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(listener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        val localClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .build()
        val refresh = TokenRefreshCoordinator(localClient, vault, validator)
        val rest = HermesGatewayRestClient(localClient, vault, validator, refresh)
        val engine = GatewaySessionEngine(
            okHttpClient = localClient,
            restClient = rest,
            tokenRefreshCoordinator = refresh,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )

        try {
            runBlocking {
                val machine = MachineEntity(
                    machineId = "m-notif",
                    displayName = "Notif Host",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.NATIVE_PKCE,
                    authProviderName = "nous",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                )
                database.machineDao().upsertAsPrimary(machine)
                vault.saveNativeTokens(machine.machineId, "at_notif", "rt_notif")
            }

            engine.connect("m-notif")
            assertTrue(wsReady.await(5, TimeUnit.SECONDS))
            val connectDeadline = System.currentTimeMillis() + 5_000L
            while (engine.connectionState.value !is ConnectionStatus.Connected &&
                System.currentTimeMillis() < connectDeadline
            ) {
                Thread.sleep(20)
            }
            assertTrue(engine.connectionState.value is ConnectionStatus.Connected)
            val ws = activeSocketRef.get()!!

            ws.send("""{"jsonrpc":"2.0","id":"sr-low","method":"approval","params":{"session_id":"s1","request_id":"sr-low","command":"echo ok","risk":"low"}}""")
            ws.send("""{"jsonrpc":"2.0","id":"sr-high","method":"approval","params":{"session_id":"s1","request_id":"sr-high","command":"rm -rf /","risk":"high"}}""")
            ws.send("""{"jsonrpc":"2.0","id":"sr-clr","method":"clarify","params":{"session_id":"s1","questions":[{"qid":"q1","question":"Pick?"}]}}""")

            val deadline = System.currentTimeMillis() + 5_000L
            while (engine.pendingServerRequests.value.size < 3 && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertEquals(3, engine.pendingServerRequests.value.size)

            val receiver = HyloNotificationActionReceiver().apply {
                gatewaySessionEngine = engine
                engineScope = this@Wave5SystemIntegrationTest.engineScope
            }

            runBlocking {
                // 1. Unsigned / wrong-token intent must be rejected
                val forged = HyloSystemIntents.notificationApprovalIntent(context, "sr-low", 5201, true).apply {
                    putExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN, "wrong-token")
                }
                assertFalse(receiver.handleAction(context, forged))
                assertTrue(receivedClientMessages.isEmpty())

                // 2. High-risk approval must never approve one-tap even with valid token
                val highApprove = HyloSystemIntents.notificationApprovalIntent(context, "sr-high", 5202, true)
                assertFalse(receiver.handleAction(context, highApprove))
                assertTrue(receivedClientMessages.isEmpty())

                // 3. Valid signed low-risk ONCE approval succeeds
                val lowApprove = HyloSystemIntents.notificationApprovalIntent(context, "sr-low", 5201, true)
                assertTrue(receiver.handleAction(context, lowApprove))

                // 4. Valid signed single-question Clarify RemoteInput succeeds
                val clarifyIntent = HyloSystemIntents.notificationClarifyReplyIntent(context, "sr-clr", "q1", 5203)
                val clarifyBundle = Bundle().apply {
                    putCharSequence(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY, "staging")
                }
                assertTrue(receiver.handleAction(context, clarifyIntent, clarifyBundle))

                // 5. Valid signed Quick-Reply dispatches prompt.submit
                val quickIntent = HyloSystemIntents.notificationQuickReplyIntent(context, "m-notif", "default", "s1", 5401)
                val quickBundle = Bundle().apply {
                    putCharSequence(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY, "Looks good, proceed")
                }
                assertTrue(receiver.handleAction(context, quickIntent, quickBundle))
            }

            val msgDeadline = System.currentTimeMillis() + 5_000L
            while (receivedClientMessages.size < 3 && System.currentTimeMillis() < msgDeadline) {
                Thread.sleep(20)
            }
            assertTrue(receivedClientMessages.any { it.contains("\"id\":\"sr-low\"") && it.contains("\"once\"") })
            assertTrue(receivedClientMessages.any { it.contains("\"id\":\"sr-clr\"") && it.contains("\"staging\"") })
            assertTrue(receivedClientMessages.any { it.contains(GatewayMethods.PROMPT_SUBMIT) && it.contains("Looks good, proceed") })
        } finally {
            engine.disconnect()
            activeSocketRef.get()?.close(1000, "done")
            localClient.dispatcher.executorService.shutdown()
            localClient.connectionPool.evictAll()
            server.shutdown()
        }
    }

    @Test
    fun wave6_cronBackgroundAndMessageCompleteAlertsRespectSeparatedToggles() {
        val application = context as android.app.Application
        Shadows.shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)

        // Disable both routine updates and chat replies -> nothing posts
        liveUpdateManager.setPreferencesForTest(
            app.pixelmark.hylo.core.database.prefs.UserPreferences(
                chatRepliesNotificationsEnabled = false,
                routineNotificationMode = app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode.OFF,
            ),
        )
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-cron",
            event = GatewayEvent.CronChanged(
                CronChangedPayload(
                    profile = "ops",
                    jobId = "job-1",
                    jobName = "Morning Brief",
                    status = "completed",
                    preview = "Summary ready",
                    executionId = "exec-1",
                ),
            ),
        )
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-bg",
            event = GatewayEvent.BackgroundComplete(SideAgentCompletePayload(taskId = "bg-1", text = "**Done**")),
        )
        assertTrue(shadowNm.allNotifications.isEmpty())

        // Enable both -> specific routine notification and active chat notifications post on separate channels
        liveUpdateManager.setPreferencesForTest(
            app.pixelmark.hylo.core.database.prefs.UserPreferences(
                chatRepliesNotificationsEnabled = true,
                routineNotificationMode = app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode.ALL,
            ),
        )
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-cron",
            event = GatewayEvent.CronChanged(
                CronChangedPayload(
                    profile = "ops",
                    jobId = "job-1",
                    jobName = "Morning Brief",
                    status = "completed",
                    preview = "3 items reviewed",
                    executionId = "exec-2",
                ),
            ),
        )
        val expectedCronId = HyloLiveUpdateManager.routineNotificationId("cron:ops:job-1:exec-2")
        val routineNotif = shadowNm.getNotification(expectedCronId)
        assertNotNull(routineNotif)
        assertEquals("@ops · Morning Brief", routineNotif.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("3 items reviewed", routineNotif.extras.getString(Notification.EXTRA_TEXT))

        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-bg",
            event = GatewayEvent.BackgroundComplete(
                SideAgentCompletePayload(taskId = "bg-1", text = "**Report** `ready`"),
            ),
        )
        val bgNotif = shadowNm.getNotification(HyloLiveUpdateManager.completionNotificationId("bg:bg-1"))
        assertNotNull(bgNotif)
        assertEquals(HyloLiveUpdateManager.CHANNEL_CHAT_REPLIES, bgNotif.channelId)
        assertFalse(bgNotif.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("**"))

        liveUpdateManager.setAppInForeground(false)
        liveUpdateManager.publishLiveUpdate(
            LiveTurnSnapshot(
                machineId = "m-1",
                profileName = "default",
                sessionId = "sess-bg-reply",
                title = "Build check",
                stage = LiveTurnStage.STREAMING,
            ),
        )
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-bg-reply",
            event = GatewayEvent.MessageComplete(MessageCompletePayload(text = "All tests green.")),
        )
        val replyNotif = shadowNm.getNotification(
            HyloLiveUpdateManager.completionNotificationId("reply:m-1:sess-bg-reply"),
        )
        assertNotNull(replyNotif)
        assertEquals(HyloLiveUpdateManager.CHANNEL_CHAT_REPLIES, replyNotif.channelId)
        assertEquals(1, NotificationCompat.getActionCount(replyNotif))
        assertEquals("Reply", NotificationCompat.getAction(replyNotif, 0)?.title?.toString())
    }

    @Test
    fun batteryOptimizationIntentBuilder_targetsAppDetailsOrSystemSettingsListWithoutRestrictedPermission() {
        val requestIntent = HyloLiveUpdateManager.buildBatteryOptimizationSettingsIntent(
            context = context,
            isAlreadyIgnoring = false,
        )
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, requestIntent.action)
        assertEquals("package:${context.packageName}", requestIntent.data?.toString())
        assertTrue((requestIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

        val listIntent = HyloLiveUpdateManager.buildBatteryOptimizationSettingsIntent(
            context = context,
            isAlreadyIgnoring = true,
        )
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, listIntent.action)
        assertNull(listIntent.data)
        assertTrue((listIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun liveUpdateBurstThrottlingCoalescesRapidToolEventsAndCancelsFlushOnClear() {
        val application = context as android.app.Application
        Shadows.shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)

        var nowMs = 10_000L
        val testDispatcher = StandardTestDispatcher()
        val testScope = TestScope(testDispatcher)
        val throttledManager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = testScope,
            monotonicClockMs = { nowMs },
        )

        // 1. Leading edge: MessageStart posts immediately
        throttledManager.handleGatewayEvent(
            sessionId = "sess-burst",
            event = GatewayEvent.MessageStart(MessageStartPayload(displayText = "Thinking hard")),
        )
        val initialNotif = shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
        assertNotNull(initialNotif)
        assertEquals("Thinking hard", initialNotif.extras.getString(Notification.EXTRA_TEXT))

        // 2. Burst of 4 rapid ToolStart events within 8ms is coalesced (does not post immediately)
        for (i in 1..4) {
            nowMs += 2L
            throttledManager.handleGatewayEvent(
                sessionId = "sess-burst",
                event = GatewayEvent.ToolStart(ToolStartPayload(toolId = "t-$i", name = "tool_$i")),
            )
        }
        assertEquals(
            "Thinking hard",
            shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
                ?.extras?.getString(Notification.EXTRA_TEXT),
        )

        // 3. After the 500ms throttle window elapses, a single trailing flush posts the latest tool state
        nowMs += HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS
        testScope.advanceTimeBy(HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS)
        testScope.runCurrent()
        assertEquals(
            "Running tool_4",
            shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
                ?.extras?.getString(Notification.EXTRA_TEXT),
        )

        // 4. Clearing a turn cancels any pending trailing flush so no stale notification resurrects
        nowMs += 10L
        throttledManager.handleGatewayEvent(
            sessionId = "sess-burst",
            event = GatewayEvent.ToolStart(ToolStartPayload(toolId = "t-5", name = "tool_5")),
        )
        throttledManager.handleGatewayEvent(
            sessionId = "sess-burst",
            event = GatewayEvent.MessageComplete(MessageCompletePayload(text = "Finished")),
        )
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID))

        nowMs += HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS
        testScope.advanceTimeBy(HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS)
        testScope.runCurrent()
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID))
        testScope.cancel()
    }

    @Test
    fun cronAndBackgroundAlertsSuppressInForegroundAndDeduplicateSpecificRuns() {
        val application = context as android.app.Application
        Shadows.shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)

        var nowMs = 50_000L
        val manager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
            monotonicClockMs = { nowMs },
        )
        manager.setCronNotificationsEnabledForTest(true)

        // Foreground suppresses CronChanged and BackgroundComplete alerts
        manager.setAppInForeground(true)
        manager.handleGatewayEvent(
            sessionId = "sess-fg",
            event = GatewayEvent.CronChanged(
                CronChangedPayload(
                    profile = "ops",
                    jobId = "job-fg",
                    jobName = "Health Check",
                    status = "completed",
                    executionId = "exec-fg",
                ),
            ),
        )
        manager.handleGatewayEvent(
            sessionId = "sess-fg",
            event = GatewayEvent.BackgroundComplete(SideAgentCompletePayload(taskId = "bg-fg", text = "Done")),
        )
        assertTrue(shadowNm.allNotifications.isEmpty())

        // Background posts specific per-run notification with FLAG_ONLY_ALERT_ONCE and deduplicates identical runs
        manager.setAppInForeground(false)
        manager.handleGatewayEvent(
            sessionId = "sess-bg",
            event = GatewayEvent.CronChanged(
                CronChangedPayload(
                    profile = "ops",
                    jobId = "job-digest",
                    jobName = "Daily Digest",
                    status = "completed",
                    preview = "First summary",
                    executionId = "exec-100",
                ),
            ),
        )
        val firstId = HyloLiveUpdateManager.routineNotificationId("cron:ops:job-digest:exec-100")
        val firstCron = shadowNm.getNotification(firstId)
        assertNotNull(firstCron)
        assertTrue((firstCron.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0)
        assertEquals("@ops · Daily Digest", firstCron.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("First summary", firstCron.extras.getString(Notification.EXTRA_TEXT))

        // Duplicate delivery of the same executionId is ignored
        manager.handleGatewayEvent(
            sessionId = "sess-bg",
            event = GatewayEvent.CronChanged(
                CronChangedPayload(
                    profile = "ops",
                    jobId = "job-digest",
                    jobName = "Daily Digest",
                    status = "completed",
                    preview = "Duplicate summary",
                    executionId = "exec-100",
                ),
            ),
        )
        assertEquals(
            "First summary",
            shadowNm.getNotification(firstId)?.extras?.getString(Notification.EXTRA_TEXT),
        )

        // Distinct routine gets its own notification ID without overwriting the first
        manager.handleGatewayEvent(
            sessionId = "sess-bg",
            event = GatewayEvent.CronChanged(
                CronChangedPayload(
                    profile = "radar",
                    jobId = "job-watch",
                    jobName = "Price Watch",
                    status = "failed",
                    error = "HTTP 503 upstream",
                    executionId = "exec-101",
                ),
            ),
        )
        val secondId = HyloLiveUpdateManager.routineNotificationId("cron:radar:job-watch:exec-101")
        assertNotEquals(firstId, secondId)
        assertNotNull(shadowNm.getNotification(firstId))
        val secondCron = shadowNm.getNotification(secondId)
        assertNotNull(secondCron)
        assertEquals("@radar · Price Watch failed", secondCron.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("HTTP 503 upstream", secondCron.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun notificationQuickReply_failureKeepsNotificationAndQueuesOutbox_andColdStartReconnects() {
        val application = context as android.app.Application
        Shadows.shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)
        liveUpdateManager.ensureChannelsCreated()

        // Part 1: Failed Quick Reply keeps the notification visible and persists in PendingSubmissionDao
        runBlocking {
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-fail",
                    displayName = "Offline Host",
                    baseUrl = "https://offline.invalid",
                    authKind = AuthKind.NATIVE_PKCE,
                    authProviderName = "nous",
                    allowPrivateCleartext = false,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )
        }
        val dummyFailureNotif = Notification.Builder(context, HyloLiveUpdateManager.CHANNEL_CRON_BACKGROUND)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle("Reply ready")
            .setContentText("Tap reply")
            .build()
        notificationManager.notify(5499, dummyFailureNotif)
        assertNotNull(shadowNm.getNotification(5499))

        val offlineReceiver = HyloNotificationActionReceiver().apply {
            gatewaySessionEngine = sessionEngine
            engineScope = this@Wave5SystemIntegrationTest.engineScope
            pendingSubmissionDao = database.pendingSubmissionDao()
            coldStartConnectTimeoutMs = 150L
        }
        val offlineIntent = HyloSystemIntents.notificationQuickReplyIntent(
            context = context,
            machineId = "m-fail",
            profileName = "default",
            sessionId = "s-fail",
            notificationId = 5499,
        )
        val offlineBundle = Bundle().apply {
            putCharSequence(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY, "Retry later please")
        }
        val offlineSent = runBlocking { offlineReceiver.handleAction(context, offlineIntent, offlineBundle) }
        assertFalse(offlineSent)
        assertNotNull(shadowNm.getNotification(5499))

        val queuedOutbox = runBlocking {
            database.pendingSubmissionDao().listByStatusForSession(
                machineId = "m-fail",
                profileName = "default",
                sessionId = "s-fail",
                status = PendingSubmissionStatus.PENDING,
            )
        }
        assertEquals(1, queuedOutbox.size)
        assertEquals("Retry later please", queuedOutbox.single().text)

        // Part 2: Cold start Quick Reply while Disconnected connects first, submits prompt, and cancels notification
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val receivedClientMessages = CopyOnWriteArrayList<String>()
        val activeSocketRef = java.util.concurrent.atomic.AtomicReference<WebSocket?>(null)
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                activeSocketRef.set(webSocket)
                webSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{}}}""")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                val id = frame["id"]?.jsonPrimitive?.content
                val method = frame["method"]?.jsonPrimitive?.content
                if (id != null && method != null) {
                    when (method) {
                        GatewayMethods.CLIENT_CAPABILITIES ->
                            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""")
                        GatewayMethods.RUNTIME_DESCRIBE ->
                            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"authority_epoch":1}}""")
                        GatewayMethods.PROFILES_LIST ->
                            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"profiles":[]}}""")
                        GatewayMethods.PROMPT_SUBMIT -> {
                            receivedClientMessages += text
                            webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"status":"accepted"}}""")
                        }
                    }
                }
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_cold","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(listener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        val localClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .build()
        val refresh = TokenRefreshCoordinator(localClient, vault, validator)
        val rest = HermesGatewayRestClient(localClient, vault, validator, refresh)
        val coldEngine = GatewaySessionEngine(
            okHttpClient = localClient,
            restClient = rest,
            tokenRefreshCoordinator = refresh,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )

        try {
            runBlocking {
                val machine = MachineEntity(
                    machineId = "m-cold",
                    displayName = "Cold Host",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.NATIVE_PKCE,
                    authProviderName = "nous",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 2_000L,
                )
                database.machineDao().upsertAsPrimary(machine)
                vault.saveNativeTokens(machine.machineId, "at_cold", "rt_cold")
            }

            assertTrue(coldEngine.connectionState.value is ConnectionStatus.Disconnected)
            notificationManager.notify(5501, dummyFailureNotif)
            assertNotNull(shadowNm.getNotification(5501))

            val coldReceiver = HyloNotificationActionReceiver().apply {
                gatewaySessionEngine = coldEngine
                engineScope = this@Wave5SystemIntegrationTest.engineScope
                pendingSubmissionDao = database.pendingSubmissionDao()
                coldStartConnectTimeoutMs = 3_000L
            }
            val coldIntent = HyloSystemIntents.notificationQuickReplyIntent(
                context = context,
                machineId = "m-cold",
                profileName = "default",
                sessionId = "s-cold",
                notificationId = 5501,
            )
            val coldBundle = Bundle().apply {
                putCharSequence(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY, "Cold start reply")
            }
            val coldSent = runBlocking { coldReceiver.handleAction(context, coldIntent, coldBundle) }
            assertTrue(coldSent)
            assertNull(shadowNm.getNotification(5501))
            assertTrue(
                receivedClientMessages.any {
                    it.contains(GatewayMethods.PROMPT_SUBMIT) && it.contains("Cold start reply")
                },
            )
        } finally {
            coldEngine.disconnect()
            activeSocketRef.get()?.close(1000, "done")
            localClient.dispatcher.executorService.shutdown()
            localClient.connectionPool.evictAll()
            server.shutdown()
        }
    }

    @Test
    fun subagentCompletionPreservesParentTurnAndDefersBackgroundReply() {
        val application = context as android.app.Application
        Shadows.shadowOf(application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)

        var nowMs = 10_000L
        val manager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
            monotonicClockMs = { nowMs },
        )

        // 1. Active main turn moves THINKING -> TOOL_RUNNING("shell") -> SUBAGENT -> restored TOOL_RUNNING("shell")
        manager.handleGatewayEvent(
            sessionId = "sess-sub",
            event = GatewayEvent.MessageStart(MessageStartPayload(displayText = "Thinking")),
        )
        nowMs += HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS
        manager.handleGatewayEvent(
            sessionId = "sess-sub",
            event = GatewayEvent.ToolStart(ToolStartPayload(toolId = "t-shell", name = "shell")),
        )
        nowMs += HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS
        manager.handleGatewayEvent(
            sessionId = "sess-sub",
            event = GatewayEvent.SubagentActivity(
                kind = GatewayEvent.EVENT_SUBAGENT_START,
                payload = SubagentEventPayload(subagentId = "sub-1", goal = "Search logs"),
            ),
        )
        assertEquals(LiveTurnStage.SUBAGENT, manager.activeTurn.value?.stage)
        assertEquals(
            "Search logs",
            shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
                ?.extras?.getString(Notification.EXTRA_TEXT),
        )

        nowMs += HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS
        manager.handleGatewayEvent(
            sessionId = "sess-sub",
            event = GatewayEvent.SubagentActivity(
                kind = GatewayEvent.EVENT_SUBAGENT_COMPLETE,
                payload = SubagentEventPayload(subagentId = "sub-1", status = "completed"),
            ),
        )
        val restoredNotif = shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID)
        assertNotNull(restoredNotif)
        assertEquals(LiveTurnStage.TOOL_RUNNING, manager.activeTurn.value?.stage)
        assertEquals("Running shell", restoredNotif?.extras?.getString(Notification.EXTRA_TEXT))

        nowMs += HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS
        manager.handleGatewayEvent(
            sessionId = "sess-sub",
            event = GatewayEvent.MessageComplete(MessageCompletePayload(text = "Done")),
        )
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID))

        // 2. MessageComplete before final subagent finishes defers background reply notification until last subagent ends
        nowMs += HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS
        manager.setAppInForeground(false)
        manager.setCronNotificationsEnabledForTest(true)
        manager.publishLiveUpdate(
            LiveTurnSnapshot(
                machineId = "m-sub",
                profileName = "default",
                sessionId = "sess-sub-bg",
                title = "Build check",
                stage = LiveTurnStage.STREAMING,
            ),
        )
        nowMs += HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS
        manager.handleGatewayEvent(
            sessionId = "sess-sub-bg",
            event = GatewayEvent.SubagentActivity(
                kind = GatewayEvent.EVENT_SUBAGENT_START,
                payload = SubagentEventPayload(subagentId = "sub-2", goal = "Verify artifacts"),
            ),
        )
        nowMs += HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS
        manager.handleGatewayEvent(
            sessionId = "sess-sub-bg",
            event = GatewayEvent.MessageComplete(MessageCompletePayload(text = "Final answer")),
        )
        assertNotNull(shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID))
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.completionNotificationId("reply:m-sub:sess-sub-bg")))

        nowMs += HyloLiveUpdateManager.LIVE_UPDATE_MIN_INTERVAL_MS
        manager.handleGatewayEvent(
            sessionId = "sess-sub-bg",
            event = GatewayEvent.SubagentActivity(
                kind = GatewayEvent.EVENT_SUBAGENT_COMPLETE,
                payload = SubagentEventPayload(subagentId = "sub-2", status = "completed"),
            ),
        )
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID))
        val deferredReply = shadowNm.getNotification(
            HyloLiveUpdateManager.completionNotificationId("reply:m-sub:sess-sub-bg"),
        )
        assertNotNull(deferredReply)
        assertTrue(deferredReply.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("Final answer"))
    }

    @Test
    fun parseSystemAction_supportsSpannableTextFiltersMimeAndCapsMultipleImages() {
        val textShare = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, SpannableString("Subject"))
            putExtra(Intent.EXTRA_TEXT, SpannableString("Body text"))
        }
        val textAction = HyloSystemIntents.parseSystemAction(context, textShare) as? HyloSystemAction.StartNewChat
        assertNotNull(textAction)
        assertEquals("Subject\nBody text", textAction?.initialText)
        assertTrue(textAction?.requiresConfirmation == true)

        val pdfUri = Uri.parse("content://external.provider/report.pdf")
        val pdfShare = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdfUri)
        }
        val pdfAction = HyloSystemIntents.parseSystemAction(context, pdfShare) as? HyloSystemAction.StartNewChat
        assertNotNull(pdfAction)
        assertEquals(listOf(pdfUri), pdfAction?.sharedFileUris)
        assertTrue(pdfAction?.sharedImageUris?.isEmpty() == true)
        assertTrue(pdfAction?.requiresConfirmation == true)

        val textFileUri = Uri.parse("content://external.provider/notes.md")
        val textFileShare = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_STREAM, textFileUri)
        }
        val textFileAction = HyloSystemIntents.parseSystemAction(context, textFileShare) as? HyloSystemAction.StartNewChat
        assertNotNull(textFileAction)
        assertEquals(listOf(textFileUri), textFileAction?.sharedFileUris)

        val jsonUri = Uri.parse("content://external.provider/config.json")
        val jsonShare = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, jsonUri)
        }
        val jsonAction = HyloSystemIntents.parseSystemAction(context, jsonShare) as? HyloSystemAction.StartNewChat
        assertNotNull(jsonAction)
        assertEquals(listOf(jsonUri), jsonAction?.sharedFileUris)

        val audioUri = Uri.parse("content://external.provider/voice.m4a")
        val audioShare = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mp4"
            putExtra(Intent.EXTRA_STREAM, audioUri)
        }
        val audioAction = HyloSystemIntents.parseSystemAction(context, audioShare) as? HyloSystemAction.StartNewChat
        assertNotNull(audioAction)
        assertEquals(listOf(audioUri), audioAction?.sharedFileUris)

        val unsupportedShare = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, Uri.parse("content://external.provider/archive.zip"))
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, unsupportedShare))

        val internalPdfShare = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, Uri.parse("content://${context.packageName}.fileprovider/private.pdf"))
        }
        assertNull(HyloSystemIntents.parseSystemAction(context, internalPdfShare))

        val sixImages = ArrayList(
            (1..6).map { Uri.parse("content://external.provider/img/$it.jpg") },
        )
        val multiShare = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, sixImages)
        }
        val multiAction = HyloSystemIntents.parseSystemAction(context, multiShare) as? HyloSystemAction.StartNewChat
        assertNotNull(multiAction)
        assertEquals(HyloSystemIntents.MAX_SHARED_IMAGES, multiAction?.sharedImageUris?.size)
        assertEquals(2, multiAction?.droppedImageCount)

        val fivePdfs = ArrayList(
            (1..5).map { Uri.parse("content://external.provider/doc/$it.pdf") },
        )
        val multiPdfShare = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "application/pdf"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, fivePdfs)
        }
        val multiPdfAction = HyloSystemIntents.parseSystemAction(context, multiPdfShare) as? HyloSystemAction.StartNewChat
        assertNotNull(multiPdfAction)
        assertEquals(HyloSystemIntents.MAX_SHARED_IMAGES, multiPdfAction?.sharedFileUris?.size)
        assertEquals(1, multiPdfAction?.droppedFileCount)
    }

    @Test
    fun notificationAndPendingIntentRanges_areStrictlyDisjoint() {
        val liveUpdateRange =
            HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_ID..HyloLiveUpdateManager.LIVE_UPDATE_NOTIFICATION_MAX_ID
        val cronRange = HyloLiveUpdateManager.CRON_CHANGED_NOTIFICATION_ID..HyloLiveUpdateManager.CRON_CHANGED_NOTIFICATION_ID
        val qsTileRange = HyloQuickSettingsTileService.REQUEST_CODE_QS_TILE..HyloQuickSettingsTileService.REQUEST_CODE_QS_TILE
        val widgetQuickCodes = listOf(
            HyloWidgetUpdater.REQ_QUICK_NEW_CHAT,
            HyloWidgetUpdater.REQ_QUICK_AGENTS,
            HyloWidgetUpdater.REQ_QUICK_ROUTINES,
            HyloWidgetUpdater.REQ_QUICK_HOST,
            HyloWidgetUpdater.REQ_RECENTS_NEW_CHAT,
        )
        val widgetRecentsRange = HyloWidgetUpdater.REQ_RECENTS_ROW_BASE..(HyloWidgetUpdater.REQ_RECENTS_ROW_BASE + 15)
        val approvalRange =
            HyloLiveUpdateManager.APPROVAL_NOTIFICATION_BASE_ID..(HyloLiveUpdateManager.APPROVAL_NOTIFICATION_BASE_ID + 0x0FFF)
        val approvalActionRange = (approvalRange.first * 10 + 1)..(approvalRange.last * 10 + 3)
        val completionRange =
            HyloLiveUpdateManager.COMPLETION_NOTIFICATION_BASE_ID..(HyloLiveUpdateManager.COMPLETION_NOTIFICATION_BASE_ID + 0x0FFF)
        val completionActionRange = (completionRange.first * 10 + 4)..(completionRange.last * 10 + 4)
        val routineRange =
            HyloLiveUpdateManager.ROUTINE_NOTIFICATION_BASE_ID..(HyloLiveUpdateManager.ROUTINE_NOTIFICATION_BASE_ID + 0x0FFF)

        val namedRanges = listOf(
            "liveUpdate" to liveUpdateRange,
            "cron" to cronRange,
            "qsTile" to qsTileRange,
            "widgetQuick" to (widgetQuickCodes.min()..widgetQuickCodes.max()),
            "widgetRecents" to widgetRecentsRange,
            "approval" to approvalRange,
            "approvalActions" to approvalActionRange,
            "completion" to completionRange,
            "completionActions" to completionActionRange,
            "routine" to routineRange,
        )
        assertEquals(widgetQuickCodes.size, widgetQuickCodes.toSet().size)
        for (i in namedRanges.indices) {
            for (j in i + 1 until namedRanges.size) {
                val (nameA, rangeA) = namedRanges[i]
                val (nameB, rangeB) = namedRanges[j]
                val overlaps = maxOf(rangeA.first, rangeB.first) <= minOf(rangeA.last, rangeB.last)
                assertFalse("Ranges $nameA ($rangeA) and $nameB ($rangeB) overlap", overlaps)
            }
        }
        assertTrue(HyloLiveUpdateManager.approvalNotificationId("req-alpha") in approvalRange)
        assertTrue(HyloLiveUpdateManager.completionNotificationId("reply:m1:s1") in completionRange)
    }

    @Test
    fun foregroundActivityTracker_ignoresConfigChangeRotationAndTracksRealBackgrounding() {
        class RotatingActivity(var rotating: Boolean = false) : android.app.Activity() {
            override fun isChangingConfigurations(): Boolean = rotating
        }

        val transitions = mutableListOf<Boolean>()
        val tracker = ForegroundActivityTracker { inForeground -> transitions.add(inForeground) }
        assertFalse(tracker.isForeground)

        val first = RotatingActivity()
        tracker.onActivityStarted(first)
        assertTrue(tracker.isForeground)
        assertEquals(listOf(true), transitions)

        // Configuration change rotation stops old activity with isChangingConfigurations == true
        first.rotating = true
        tracker.onActivityStopped(first)
        assertTrue(tracker.isForeground)
        assertEquals(listOf(true), transitions)

        val recreated = RotatingActivity()
        tracker.onActivityStarted(recreated)
        assertTrue(tracker.isForeground)
        assertEquals(listOf(true), transitions)

        // Real backgrounding stops with isChangingConfigurations == false (counter decremented during rotation)
        tracker.onActivityStopped(recreated)
        assertFalse(tracker.isForeground)
        assertEquals(listOf(true, false), transitions)

        tracker.onActivityStarted(recreated)
        assertTrue(tracker.isForeground)
        assertEquals(listOf(true, false, true), transitions)
    }
}
