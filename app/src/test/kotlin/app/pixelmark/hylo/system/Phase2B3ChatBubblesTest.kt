package app.pixelmark.hylo.system

import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.core.app.NotificationCompat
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
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.ForegroundActivityTracker
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.ApprovalRequestParams
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.ui.chat.ChatTestTags
import app.pixelmark.hylo.ui.chat.ChatThreadScreen
import app.pixelmark.hylo.ui.chat.ChatThreadUiState
import app.pixelmark.hylo.ui.chat.HyloBubbleChatActivity
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.host.NotificationSettingsAction
import app.pixelmark.hylo.ui.settings.NotificationSettingsSubScreen
import java.io.File
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class Phase2B3ChatBubblesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var server: MockWebServer
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var engineScope: CoroutineScope
    private lateinit var manager: HyloLiveUpdateManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        database = Room.inMemoryDatabaseBuilder(context, HyloDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .build()
        val tokenRefresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, tokenRefresh)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = tokenRefresh,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
        val machine = MachineEntity(
            machineId = "m-1",
            displayName = "Test Host",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "",
            allowPrivateCleartext = true,
            activeProfileName = "coder",
            isPrimary = true,
            createdAtEpochMs = 1_797_300_000_000L,
        )
        runBlocking {
            database.machineDao().upsertAsPrimary(machine)
            vault.saveSessionToken(machine.machineId, "tok_b3_test")
        }
        manager = HyloLiveUpdateManager(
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
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        server.shutdown()
        database.close()
    }

    @Test
    fun bubbleShortcutId_isDeterministicBoundedAndScopedByMachineProfileSession() {
        val a1 = HyloLiveUpdateManager.bubbleShortcutId("m-1", "coder", "sess-1")
        val a2 = HyloLiveUpdateManager.bubbleShortcutId("m-1", "coder", "sess-1")
        assertEquals(a1, a2)
        assertNotEquals(a1, HyloLiveUpdateManager.bubbleShortcutId("m-2", "coder", "sess-1"))
        assertNotEquals(a1, HyloLiveUpdateManager.bubbleShortcutId("m-1", "ops", "sess-1"))
        assertNotEquals(a1, HyloLiveUpdateManager.bubbleShortcutId("m-1", "coder", "sess-2"))

        val longA = HyloLiveUpdateManager.bubbleShortcutId("machine-" + "x".repeat(60), "profile-" + "y".repeat(40), "sess-alpha-" + "z".repeat(60))
        val longB = HyloLiveUpdateManager.bubbleShortcutId("machine-" + "x".repeat(60), "profile-" + "y".repeat(40), "sess-beta-" + "z".repeat(60))
        assertTrue(longA.length <= HyloLiveUpdateManager.MAX_BUBBLE_SHORTCUT_ID_LENGTH)
        assertTrue(longB.length <= HyloLiveUpdateManager.MAX_BUBBLE_SHORTCUT_ID_LENGTH)
        assertNotEquals(longA, longB)
    }

    @Test
    fun buildBubbleChatNotification_api34IncludesMessagingStylePersonSec01AndMutableSignedBubbleIntent() {
        val notification = manager.buildBubbleChatNotification(
            machineId = "m-1",
            profileName = "coder",
            sessionId = "sess-42",
            title = "@coder · Confidential Build",
            summary = "Secret token rotated",
            model = "claude-sonnet-4-5",
            sdkInt = 34,
            bubblesAllowedOverride = true,
            autoExpandBubble = true,
            suppressNotification = true,
        )

        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        val expectedShortcutId = HyloLiveUpdateManager.bubbleShortcutId("m-1", "coder", "sess-42")
        assertNotNull(style)
        assertEquals("@coder · Confidential Build", style!!.conversationTitle.toString())
        assertEquals("You", style.user.name.toString())
        assertEquals(1, style.messages.size)
        assertEquals("Secret token rotated", style.messages[0].text.toString())
        assertTrue(style.messages[0].person?.isImportant == true)
        assertEquals(expectedShortcutId, style.messages[0].person?.key)

        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertNotNull(notification.publicVersion)
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.publicVersion!!.visibility)
        val publicText = notification.publicVersion!!.extras.getString(Notification.EXTRA_TEXT).orEmpty()
        assertEquals("New reply in Hylo", publicText)
        assertFalse(publicText.contains("Secret"))
        assertFalse(publicText.contains("Confidential"))

        val replyAction = NotificationCompat.getAction(notification, 0)
        assertNotNull(replyAction)
        assertTrue(replyAction!!.isAuthenticationRequired)
        assertFalse(replyAction.allowGeneratedReplies)

        assertEquals(expectedShortcutId, notification.shortcutId)

        val bubble = notification.bubbleMetadata
        assertNotNull(bubble)
        assertEquals(HyloLiveUpdateManager.BUBBLE_DESIRED_HEIGHT_DP, bubble!!.desiredHeight)
        assertTrue(bubble.autoExpandBubble)
        assertTrue(bubble.isNotificationSuppressed)

        val bubblePi = bubble.intent
        assertNotNull(bubblePi)
        val shadowPi = Shadows.shadowOf(bubblePi)
        assertTrue(
            "API 31+ BubbleMetadata PendingIntent must include FLAG_MUTABLE",
            (shadowPi.flags and PendingIntent.FLAG_MUTABLE) != 0,
        )
        val savedIntent = shadowPi.savedIntent
        assertEquals(HyloBubbleChatActivity::class.java.name, savedIntent.component?.className)
        assertEquals(HyloSystemIntents.ACTION_OPEN_BUBBLE_CHAT, savedIntent.action)
        val parsed = HyloSystemIntents.parseBubbleChatIntent(context, savedIntent)
        assertNotNull(parsed)
        assertEquals("m-1", parsed!!.machineId)
        assertEquals("coder", parsed.profileName)
        assertEquals("sess-42", parsed.sessionId)
    }

    @Test
    fun buildBubbleChatNotification_fallsBackCleanlyOnApi29OrWhenBubblesDisallowed() {
        val api29Notif = manager.buildBubbleChatNotification(
            machineId = "m-1",
            profileName = "coder",
            sessionId = "sess-29",
            title = "@coder · Older OS",
            summary = "Reply on API 29",
            sdkInt = 29,
            bubblesAllowedOverride = true,
        )
        assertNull(api29Notif.bubbleMetadata)
        assertNull(api29Notif.shortcutId)
        assertNotNull(api29Notif.contentIntent)
        assertEquals(Notification.VISIBILITY_PRIVATE, api29Notif.visibility)

        val disallowedNotif = manager.buildBubbleChatNotification(
            machineId = "m-1",
            profileName = "coder",
            sessionId = "sess-off",
            title = "@coder · Disallowed",
            summary = "User disabled bubbles",
            sdkInt = 34,
            bubblesAllowedOverride = false,
        )
        assertNull(disallowedNotif.bubbleMetadata)
        assertNull(disallowedNotif.shortcutId)
        assertNotNull(disallowedNotif.contentIntent)
        assertEquals(Notification.VISIBILITY_PRIVATE, disallowedNotif.visibility)
    }

    @Test
    fun bubbleLaunchSecurity_rejectsUnsignedOrMalformedIntentsAndManifestStaysUnexported() {
        val unsignedIntent = Intent(context, HyloBubbleChatActivity::class.java).apply {
            action = HyloSystemIntents.ACTION_OPEN_BUBBLE_CHAT
            putExtra(HyloSystemIntents.EXTRA_MACHINE_ID, "m-1")
            putExtra(HyloSystemIntents.EXTRA_PROFILE_NAME, "coder")
            putExtra(HyloSystemIntents.EXTRA_SESSION_ID, "sess-1")
        }
        assertNull(HyloSystemIntents.parseBubbleChatIntent(context, unsignedIntent))
        assertNull(HyloBubbleChatActivity.resolveAuthorizedLaunch(context, unsignedIntent))

        val wrongActionIntent = HyloSystemIntents.openSessionIntent(context, "m-1", "coder", "sess-1")
        assertNull(HyloSystemIntents.parseBubbleChatIntent(context, wrongActionIntent))

        val blankSessionIntent = HyloSystemIntents.bubbleChatIntent(context, "m-1", "coder", "   ")
        assertNull(HyloSystemIntents.parseBubbleChatIntent(context, blankSessionIntent))

        val signedIntent = HyloSystemIntents.bubbleChatIntent(context, "m-1", "coder", "sess-ok", "Title")
        val parsed = HyloBubbleChatActivity.resolveAuthorizedLaunch(context, signedIntent)
        assertNotNull(parsed)
        assertEquals("sess-ok", parsed!!.sessionId)

        val activityController = Robolectric.buildActivity(HyloBubbleChatActivity::class.java, unsignedIntent).create()
        assertTrue(
            "Unsigned HyloBubbleChatActivity launch must finish immediately",
            activityController.get().isFinishing,
        )

        val activityInfo = context.packageManager.getActivityInfo(
            ComponentName(context, HyloBubbleChatActivity::class.java),
            0,
        )
        assertFalse("HyloBubbleChatActivity must stay unexported", activityInfo.exported)
        assertEquals(ActivityInfo.DOCUMENT_LAUNCH_ALWAYS, activityInfo.documentLaunchMode)
    }

    @Test
    fun foregroundActivityTrackerAndBubbleVisibility_isolateSuppressionToVisibleBubbledSession() {
        val transitions = mutableListOf<Boolean>()
        val tracker = ForegroundActivityTracker { inForeground -> transitions.add(inForeground) }
        val bubbleController = Robolectric.buildActivity(
            HyloBubbleChatActivity::class.java,
            Intent(context, HyloBubbleChatActivity::class.java),
        )
        val bubbleActivity = bubbleController.get()
        tracker.onActivityStarted(bubbleActivity)
        assertFalse(tracker.isForeground)
        assertTrue(transitions.isEmpty())
        tracker.onActivityStopped(bubbleActivity)
        assertFalse(tracker.isForeground)
        assertTrue(transitions.isEmpty())

        val normalActivity = Activity()
        tracker.onActivityStarted(normalActivity)
        assertTrue(tracker.isForeground)
        assertEquals(listOf(true), transitions)
        tracker.onActivityStopped(normalActivity)
        assertFalse(tracker.isForeground)
        assertEquals(listOf(true, false), transitions)

        val nm = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(nm)
        val reqA = PendingServerRequest(
            id = "req-sess-a",
            rawId = JsonPrimitive("req-sess-a"),
            machineId = "m-1",
            sessionId = "sess-a",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(sessionId = "sess-a", requestId = "req-sess-a", command = "ls", risk = "low"),
            ),
            receivedAtEpochMs = 1_000L,
        )
        val reqB = PendingServerRequest(
            id = "req-sess-b",
            rawId = JsonPrimitive("req-sess-b"),
            machineId = "m-1",
            sessionId = "sess-b",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(sessionId = "req-sess-b", requestId = "req-sess-b", command = "pwd", risk = "low"),
            ),
            receivedAtEpochMs = 1_000L,
        )

        manager.setAppInForeground(false)
        manager.syncApprovalAlerts(listOf(reqA, reqB))
        assertNotNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-sess-a")))
        assertNotNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-sess-b")))

        manager.setBubbleSessionVisible("m-1", "sess-a", visible = true)
        assertNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-sess-a")))
        assertNotNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-sess-b")))

        manager.setBubbleSessionVisible("m-1", "sess-a", visible = false)
        assertNotNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-sess-a")))
        assertNotNull(shadowNm.getNotification(HyloLiveUpdateManager.approvalNotificationId("req-sess-b")))
    }

    @Test
    fun notificationSettings_chatBubblesTogglePersistsWhenSupported() {
        val prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dsFile = File(tempFolder.newFolder("b3_prefs"), "b3.preferences_pb")
            val ds = PreferenceDataStoreFactory.create(scope = prefsScope, produceFile = { dsFile })
            val prefsRepo = HyloPreferencesRepository(ds)

            composeTestRule.setContent {
                HyloExpressiveTheme {
                    val prefs by prefsRepo.preferences.collectAsStateWithLifecycle(UserPreferences())
                    NotificationSettingsSubScreen(
                        preferences = prefs,
                        cronJobs = emptyList(),
                        eventTriggers = emptyList(),
                        isLoadingRoutines = false,
                        onAction = { action ->
                            if (action is NotificationSettingsAction.SetChatBubblesEnabled) {
                                prefsScope.launch { prefsRepo.setChatBubblesEnabled(action.enabled) }
                            }
                        },
                        onBack = {},
                        calmerMotion = true,
                        categoryBackEdge = 0,
                        categoryBackProgress = 0f,
                    )
                }
            }

            composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
                .performScrollToNode(hasTestTag(HostControlTestTags.NOTIF_CHAT_BUBBLES_SWITCH))
            composeTestRule.onNodeWithTag(HostControlTestTags.NOTIF_CHAT_BUBBLES_SWITCH)
                .assertIsDisplayed()
                .performClick()
            composeTestRule.waitUntil(timeoutMillis = 3_000L) {
                runBlocking { prefsRepo.preferences.first().chatBubblesEnabled }
            }
            assertTrue(runBlocking { prefsRepo.preferences.first().chatBubblesEnabled })
            composeTestRule.onNodeWithTag(HostControlTestTags.NOTIFICATIONS_SETTINGS_SCREEN)
                .performScrollToNode(hasTestTag(HostControlTestTags.NOTIF_CHAT_BUBBLES_SYSTEM_ROW))
            composeTestRule.onNodeWithTag(HostControlTestTags.NOTIF_CHAT_BUBBLES_SYSTEM_ROW)
                .assertIsDisplayed()
        } finally {
            prefsScope.cancel()
        }
    }

    @Test
    fun chatThreadOverflow_openAsBubbleInvokesCallbackAndShowsSnackbarOnFailure() {
        val calls = AtomicInteger(0)
        val genUiRepo = GenUiBoardRepository(restClient = restClient, scope = engineScope)
        val genUiRegistry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m-1",
                        profileName = "coder",
                        activeSessionId = "sess-ui",
                        storedSessionId = "sess-ui",
                        sessionTitle = "Bubble Test",
                        modelLabel = "gpt-4o",
                        agentDisplayName = "Coder",
                    ),
                    genUiRepository = genUiRepo,
                    genUiLivingRegistry = genUiRegistry,
                    isExpandedWidth = false,
                    showBackButton = true,
                    canOpenAsBubble = true,
                    onOpenAsBubble = {
                        calls.incrementAndGet()
                        false
                    },
                    onNavigateBack = {},
                    onDraftChanged = {},
                    onSendPrompt = { _, _ -> },
                    onRetryOutbox = {},
                    onStopTurn = {},
                    onSteerTurn = {},
                    onUndoLastTurn = {},
                    onLoadOlderTranscript = {},
                    onSteerQueuedAdmission = {},
                    onReplaceQueuedAdmission = { _, _ -> },
                    onResumeHeldQueue = {},
                    onAttachPhotos = {},
                    onRemoveAttachment = {},
                    onRenameSession = {},
                    onArchiveSession = {},
                    onDeleteSession = {},
                    onOpenAgentSwitcher = {},
                    onRespondApproval = { _, _ -> },
                    onRespondClarify = { _, _ -> },
                    onRespondSecret = { _, _ -> },
                    onRejectSecret = {},
                )
            }
        }

        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_AGENT_OVERFLOW_AVATAR).performClick()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_MENU_OPEN_AS_BUBBLE)
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(1, calls.get())
        composeTestRule.onNodeWithText("Enable bubbles for Hylo in Android settings").assertIsDisplayed()
        composeTestRule.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun bubbleSettingsIntentAndDeadlockRegistration_workWhenSystemPreferenceIsNone() {
        val intent = HyloLiveUpdateManager.buildAppBubbleSettingsIntent(context)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS, intent.action)
        assertEquals(context.packageName, intent.getStringExtra(Settings.EXTRA_APP_PACKAGE))

        val nm = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(nm)
        // Default Robolectric bubblePreference is BUBBLE_PREFERENCE_NONE (0).
        assertEquals(NotificationManager.BUBBLE_PREFERENCE_NONE, nm.bubblePreference)

        val opened = manager.openSessionAsBubble(
            machineId = "m-1",
            profileName = "coder",
            sessionId = "sess-register",
            title = "@coder · Register Bubble",
            summary = "Ready to bubble",
        )
        assertFalse(
            "openSessionAsBubble must return false while Android bubblePreference is NONE",
            opened,
        )

        val channel = nm.getNotificationChannel(HyloLiveUpdateManager.CHANNEL_CHAT_REPLIES)
        assertNotNull(channel)
        assertTrue("Chat Replies channel must allow bubbles", channel.canBubble())

        val notifId = HyloLiveUpdateManager.completionNotificationId("reply:m-1:sess-register")
        var posted = shadowNm.getNotification(notifId)
        val deadline = System.currentTimeMillis() + 3_000L
        while (posted == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(10L)
            posted = shadowNm.getNotification(notifId)
        }
        assertNotNull("Must post valid bubble notification to register capability with Android", posted)
        assertNotNull(posted!!.bubbleMetadata)
        assertFalse(posted.bubbleMetadata!!.autoExpandBubble)
        assertEquals(
            HyloLiveUpdateManager.bubbleShortcutId("m-1", "coder", "sess-register"),
            posted.shortcutId,
        )
    }
}
