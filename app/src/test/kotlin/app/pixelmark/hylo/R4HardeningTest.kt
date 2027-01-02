package app.pixelmark.hylo

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.Notification
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import app.pixelmark.hylo.coil.HardenedCoilImageLoader
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.genui.state.LivingBriefKpiSnapshot
import app.pixelmark.hylo.core.genui.state.LivingBriefLineSnapshot
import app.pixelmark.hylo.core.genui.state.LivingBriefWidgetSnapshot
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
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.system.intent.HyloSystemAction
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.system.notifications.HyloNotificationActionReceiver
import app.pixelmark.hylo.system.notifications.LiveTurnSnapshot
import app.pixelmark.hylo.system.notifications.LiveTurnStage
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncEntryPoint
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncWorker
import app.pixelmark.hylo.system.sync.HyloKeepAliveActionReceiver
import app.pixelmark.hylo.system.sync.HyloTeammateKeepAliveService
import app.pixelmark.hylo.system.widget.HyloWidgetUpdater
import app.pixelmark.hylo.system.widget.WidgetInboxCache
import app.pixelmark.hylo.system.widget.WidgetSnapshot
import app.pixelmark.hylo.ui.agents.AgentsStudioViewModel
import app.pixelmark.hylo.ui.chat.AndroidFileAttachmentReader
import app.pixelmark.hylo.ui.chat.AndroidPhotoAttachmentEncoder
import app.pixelmark.hylo.ui.chat.AuthenticatedGatewayMediaLoader
import app.pixelmark.hylo.ui.chat.BoundedResponseBodyInterceptor
import app.pixelmark.hylo.ui.chat.ChatLinkPreviewRepository
import app.pixelmark.hylo.ui.chat.ChatTestTags
import app.pixelmark.hylo.ui.chat.ChatThreadViewModel
import app.pixelmark.hylo.ui.chat.ChatsHubViewModel
import app.pixelmark.hylo.ui.chat.DecodedGatewayMedia
import app.pixelmark.hylo.ui.chat.GatewayMediaLoader
import app.pixelmark.hylo.ui.chat.LocalGatewayMediaLoader
import app.pixelmark.hylo.ui.chat.LocalLinkPreviewsEnabled
import app.pixelmark.hylo.ui.chat.MarkdownContent
import app.pixelmark.hylo.ui.chat.PinnedBoardsManager
import app.pixelmark.hylo.ui.chat.isPublicPreviewAddress
import app.pixelmark.hylo.ui.common.EnforceCurrentWindowsFlagSecure
import app.pixelmark.hylo.ui.routines.DraftSkillReviewSheet
import app.pixelmark.hylo.ui.routines.DraftSkillReviewState
import app.pixelmark.hylo.ui.routines.RoutinesTestTags
import app.pixelmark.hylo.ui.shell.StudioDeckViewModel
import app.pixelmark.hylo.ui.shell.routePhaseFiveAction
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp")
class R4HardeningTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var prefsScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private lateinit var genUiBoardRepository: GenUiBoardRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        vault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .build()
        val refresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refresh)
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
        val dsFile = File(context.filesDir, "r4_prefs_${System.nanoTime()}.preferences_pb")
        preferencesRepository = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(
                scope = prefsScope,
                produceFile = { dsFile },
            ),
        )
        genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope)
    }

    @After
    fun tearDown() {
        HyloBackgroundSyncWorker.entryPointOverride = null
        HyloBackgroundSyncWorker.connectTimeoutMs = HyloBackgroundSyncWorker.CONNECT_TIMEOUT_MS
        HyloBackgroundSyncWorker.isAppInForegroundOverride = null
        sessionEngine.disconnect()
        engineScope.cancel()
        prefsScope.cancel()
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    @Test
    fun sec01_allInlineActionsRequireAuthAndAllFourBuildersRedactLockscreenPublicVersion() {
        val manager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
        )

        val liveNotif = manager.buildLiveUpdateNotification(
            LiveTurnSnapshot(
                machineId = "m-1",
                profileName = "coder",
                sessionId = "sess-secret",
                title = "@coder · Secret project",
                stage = LiveTurnStage.TOOL_RUNNING,
                detail = "Reading /etc/shadow",
                progress = 55,
            ),
        )
        assertEquals(Notification.VISIBILITY_PRIVATE, liveNotif.visibility)
        assertNotNull(liveNotif.publicVersion)
        assertEquals(Notification.VISIBILITY_PUBLIC, liveNotif.publicVersion!!.visibility)
        assertEquals("Agent turn active", liveNotif.publicVersion!!.extras.getString(Notification.EXTRA_TEXT))
        assertFalse(liveNotif.publicVersion!!.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("shadow"))

        val approvalReq = PendingServerRequest(
            id = "req-sec-1",
            rawId = JsonPrimitive("req-sec-1"),
            machineId = "m-1",
            sessionId = "sess-1",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(
                    sessionId = "sess-1",
                    requestId = "req-sec-1",
                    command = "cat ~/.ssh/id_ed25519",
                    risk = "low",
                ),
            ),
            receivedAtEpochMs = 1_000L,
        )
        val approvalNotif = manager.buildApprovalNotification(approvalReq)
        assertEquals(Notification.VISIBILITY_PRIVATE, approvalNotif.visibility)
        assertNotNull(approvalNotif.publicVersion)
        assertEquals(Notification.VISIBILITY_PUBLIC, approvalNotif.publicVersion!!.visibility)
        assertEquals("Action required in Hylo", approvalNotif.publicVersion!!.extras.getString(Notification.EXTRA_TEXT))
        assertFalse(approvalNotif.publicVersion!!.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("id_ed25519"))
        assertEquals(0, NotificationCompat.getActionCount(approvalNotif.publicVersion!!))
        assertEquals(2, NotificationCompat.getActionCount(approvalNotif))
        for (i in 0 until NotificationCompat.getActionCount(approvalNotif)) {
            val action = NotificationCompat.getAction(approvalNotif, i)!!
            assertTrue("Action '${action.title}' must require authentication", action.isAuthenticationRequired)
        }

        val clarifyReq = PendingServerRequest(
            id = "req-clr-1",
            rawId = JsonPrimitive("req-clr-1"),
            machineId = "m-1",
            sessionId = "sess-1",
            method = "clarify",
            payload = ServerRequestPayload.Clarify(
                ClarifyRequestParams(
                    sessionId = "sess-1",
                    questions = listOf(ClarifyQuestion(qid = "q1", question = "Secret deploy target?")),
                ),
            ),
            receivedAtEpochMs = 1_000L,
        )
        val clarifyNotif = manager.buildApprovalNotification(clarifyReq)
        assertEquals(Notification.VISIBILITY_PRIVATE, clarifyNotif.visibility)
        assertEquals("Action required in Hylo", clarifyNotif.publicVersion!!.extras.getString(Notification.EXTRA_TEXT))
        assertTrue(NotificationCompat.getAction(clarifyNotif, 0)!!.isAuthenticationRequired)

        val replyNotif = manager.buildBackgroundReplyNotification(
            machineId = "m-1",
            profileName = "coder",
            sessionId = "sess-1",
            title = "@coder · Confidential",
            summary = "API key rotated to xyz",
        )
        assertEquals(Notification.VISIBILITY_PRIVATE, replyNotif.visibility)
        assertNotNull(replyNotif.publicVersion)
        assertEquals(Notification.VISIBILITY_PUBLIC, replyNotif.publicVersion!!.visibility)
        assertEquals("New reply in Hylo", replyNotif.publicVersion!!.extras.getString(Notification.EXTRA_TEXT))
        assertFalse(replyNotif.publicVersion!!.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("xyz"))
        assertTrue(NotificationCompat.getAction(replyNotif, 0)!!.isAuthenticationRequired)

        val statusNotif = manager.buildStatusAlertNotification(
            channelId = HyloLiveUpdateManager.CHANNEL_CRON_BACKGROUND,
            title = "@ops · Payroll Sync",
            body = "Exported 42 records",
            tapIntent = HyloSystemIntents.newChatIntent(context),
            notificationId = 31001,
            groupKey = "g",
        )
        assertEquals(Notification.VISIBILITY_PRIVATE, statusNotif.visibility)
        assertNotNull(statusNotif.publicVersion)
        assertEquals(Notification.VISIBILITY_PUBLIC, statusNotif.publicVersion!!.visibility)
        assertEquals("Hylo status update", statusNotif.publicVersion!!.extras.getString(Notification.EXTRA_TEXT))
        assertFalse(statusNotif.publicVersion!!.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("Payroll"))
    }

    @Test
    @Config(sdk = [36])
    fun sec01_sdk36LiveUpdateBuilderAlsoSetsPrivateVisibilityAndPublicVersion() {
        val manager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
        )
        val notif = manager.buildLiveUpdateNotification(
            LiveTurnSnapshot(
                machineId = "m-1",
                profileName = "coder",
                sessionId = "sess-36",
                title = "Confidential Task",
                stage = LiveTurnStage.STREAMING,
                detail = "Writing secret summary",
                progress = 80,
            ),
        )
        assertEquals(Notification.VISIBILITY_PRIVATE, notif.visibility)
        assertNotNull(notif.publicVersion)
        assertEquals("Agent turn active", notif.publicVersion!!.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun sec02_gatewayMediaLoaderBlocksCrossOriginMediaAndPrivateProxyTargets_andMarkdownGatesExternalImages() {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val mediaPaths = CopyOnWriteArrayList<String>()
        val proxyPaths = CopyOnWriteArrayList<String>()
        val pngBytes = createPngBytes()
        val pngBase64 = Base64.encodeToString(pngBytes, Base64.NO_WRAP)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/media/proxy?") -> {
                        proxyPaths += path
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"data_url":"data:image/png;base64,$pngBase64"}""")
                    }
                    path.startsWith("/api/media?") -> {
                        mediaPaths += path
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"data_url":"data:image/png;base64,$pngBase64"}""")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        try {
            runBlocking {
                val machine = MachineEntity(
                    machineId = "m-sec02",
                    displayName = "Sec02 Host",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1L,
                )
                database.machineDao().upsertAsPrimary(machine)
                vault.saveSessionToken(machine.machineId, "tok_sec02")

                val loader = AuthenticatedGatewayMediaLoader(database.machineDao(), restClient)
                // Cross-origin /api/media, /api/fs/read-data-url, /api/fs/download, and /api/files/download bypass must be blocked
                assertNull(loader.loadMedia("https://evil.example/api/media?path=/etc/passwd"))
                assertNull(loader.loadMedia("http://evil.example/api/media?path=/etc/passwd"))
                assertNull(loader.loadMedia("https://evil.example/api/fs/read-data-url?path=/etc/passwd"))
                assertNull(loader.loadMedia("http://evil.example/api/fs/read-data-url?path=/etc/passwd"))
                assertNull(loader.loadFile("https://evil.example/api/fs/download?path=/etc/passwd"))
                assertNull(loader.loadFile("http://evil.example/api/fs/download?path=/etc/passwd"))
                assertNull(loader.loadFile("https://evil.example/api/files/download?path=/etc/passwd"))
                assertNull(loader.loadFile("https://evil.example/api/fs/read-data-url?path=/etc/passwd"))
                assertNull(loader.loadFile("file://evil.example/share/secret.xlsx"))
                assertNull(loader.loadFile("file:///tmp/..%2f..%2fetc/passwd"))
                assertNull(loader.loadMedia("file://evil.example/share/secret.png"))
                assertNull(loader.loadMedia("file:///tmp/..%2f..%2fetc/passwd"))
                assertTrue("Cross-origin /api/media must never hit gateway media endpoint", mediaPaths.isEmpty())

                // /api/media/proxy SSRF vectors must be blocked
                assertNull(loader.loadMedia("/api/media/proxy?url=http://169.254.169.254/latest/meta-data/"))
                assertNull(loader.loadMedia("/api/media/proxy?url=https://192.168.1.1/admin"))
                assertNull(loader.loadMedia("/api/media/proxy?url=https://[64:ff9b::c0a8:0101]/admin"))
                assertNull(loader.loadMedia("https://10.0.0.5/secret.png"))
                assertNull(loader.loadMedia("https://198.18.0.1/secret.png"))
                assertNull(loader.loadMedia("http://127.0.0.1:${server.port}/api/media/proxy?url=http://169.254.169.254/"))
                assertTrue("Blocked proxy targets must never hit /api/media/proxy", proxyPaths.isEmpty())

                // Paired origin /api/media and public https:// proxy remain allowed
                assertNotNull(loader.loadMedia("http://127.0.0.1:${server.port}/api/media?path=/tmp/ok.png"))
                assertEquals(1, mediaPaths.size)
                assertNotNull(loader.loadMedia("https://cdn.example.com/public.png"))
                assertEquals(1, proxyPaths.size)
            }

            // MarkdownRemoteMediaBlock respects linkPreviewsEnabled = false for cross-origin images
            val loadCalls = CopyOnWriteArrayList<String>()
            val fakeLoader = GatewayMediaLoader { source ->
                loadCalls += source
                val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
                DecodedGatewayMedia(
                    bitmap = bmp.asImageBitmap(),
                    rawBytes = pngBytes,
                    mime = "image/png",
                )
            }
            composeTestRule.setContent {
                HyloExpressiveTheme {
                    CompositionLocalProvider(
                        LocalGatewayMediaLoader provides fakeLoader,
                        LocalLinkPreviewsEnabled provides false,
                    ) {
                        MarkdownContent(
                            markdown = "![Tracker](https://attacker.example/pixel.png)",
                            onOpenUrl = {},
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()
            assertTrue("Cross-origin image must NOT auto-load when link previews are disabled", loadCalls.isEmpty())
            composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEDIA_TAP_TO_LOAD_PREFIX}md_0")
                .assertIsDisplayed()
                .performClick()
            composeTestRule.waitUntil(3_000L) { loadCalls.size == 1 }
            composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MEDIA_IMAGE_PREFIX}md_0").assertIsDisplayed()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun sec03_draftSkillReviewSheetSecuresContextWrapperAndChildSheetWindowAndExcludesMarkdownFromSavedState() {
        val capturedDialogWindow = AtomicReference<android.view.Window?>(null)
        val saveableRegistry = SaveableStateRegistry(restoredValues = null) { true }
        val wrappedContext = object : ContextWrapper(composeTestRule.activity) {}

        composeTestRule.setContent {
            HyloExpressiveTheme {
                CompositionLocalProvider(
                    LocalContext provides wrappedContext,
                    LocalSaveableStateRegistry provides saveableRegistry,
                ) {
                    // Also verify EnforceCurrentWindowsFlagSecure secures a DialogWindowProvider child
                    Dialog(onDismissRequest = {}) {
                        EnforceCurrentWindowsFlagSecure()
                        val view = LocalView.current
                        var cursor = view.parent
                        while (cursor != null) {
                            if (cursor is DialogWindowProvider) {
                                capturedDialogWindow.set(cursor.window)
                                break
                            }
                            cursor = cursor.parent
                        }
                        Box {}
                    }

                    DraftSkillReviewSheet(
                        draft = DraftSkillReviewState(
                            recordingId = "rec_sec03",
                            origin = "https://vault.example.com",
                            profileName = "ops",
                            skillName = "login-flow",
                            skillCategory = "browser",
                            skillMarkdown = "INITIAL_UNSAVED_DRAFT",
                            suggestedRoutineName = "Run",
                            suggestedSchedule = "0 9 * * *",
                            suggestedPrompt = "Run",
                        ),
                        deliveryTargets = listOf("local"),
                        isBusy = false,
                        onDismiss = {},
                        onSaveSkill = { _, _, _, _, _, _, _, _ -> },
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        val activityFlags = composeTestRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE
        assertTrue("Activity window must have FLAG_SECURE even via ContextWrapper", activityFlags != 0)

        val dialogWin = capturedDialogWindow.get()
        assertNotNull("Dialog window should be captured", dialogWin)
        val dialogFlags = dialogWin!!.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE
        assertTrue("DialogWindowProvider window must have FLAG_SECURE", dialogFlags != 0)

        // Also assert FLAG_SECURE directly on DraftSkillReviewSheet's own ModalBottomSheet dialog window
        val sheetRootView = (composeTestRule.onNodeWithTag(RoutinesTestTags.DRAFT_SKILL_SHEET)
            .fetchSemanticsNode().root as? androidx.compose.ui.platform.ViewRootForTest)?.view
        assertNotNull("DraftSkillReviewSheet ViewRootForTest.view should be present", sheetRootView)
        var sheetDialogWindow: android.view.Window? = null
        var sheetParent = sheetRootView?.parent
        while (sheetParent != null) {
            if (sheetParent is DialogWindowProvider) {
                sheetDialogWindow = sheetParent.window
                break
            }
            sheetParent = sheetParent.parent
        }
        assertNotNull("DraftSkillReviewSheet must host a child DialogWindowProvider window", sheetDialogWindow)
        assertTrue(
            "DraftSkillReviewSheet ModalBottomSheet dialog window must have FLAG_SECURE",
            (sheetDialogWindow!!.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0,
        )

        // Mutate skillMarkdown and assert it is NOT persisted into savedInstanceState
        composeTestRule.onNodeWithTag(RoutinesTestTags.DRAFT_SKILL_MARKDOWN_INPUT)
            .performTextReplacement("TOP_SECRET_CREDENTIAL_IN_DRAFT")
        composeTestRule.waitForIdle()

        val savedBundleValues = saveableRegistry.performSave()
        val serializedSaved = savedBundleValues.values.flatten().joinToString("|")
        assertFalse(
            "skillMarkdown must never enter SaveableStateRegistry / savedInstanceState",
            serializedSaved.contains("TOP_SECRET_CREDENTIAL_IN_DRAFT"),
        )
    }

    @Test
    fun sec04_ssrfGuardEnforcesGlobalUnicastIpv6AndFullIpv4ReservedRanges() {
        val blocked = listOf(
            // NAT64 RFC 6052 / RFC 8215
            "64:ff9b::192.168.1.1",
            "64:ff9b::10.0.0.1",
            "64:ff9b::169.254.169.254",
            "64:ff9b:1::100.64.0.1",
            // SIIT
            "::ffff:0:127.0.0.1",
            // Teredo, Benchmarking, Documentation, 6to4, Discard
            "2001::1",
            "2001:2::1",
            "2001:db8::1",
            "2002:7f00:1::1",
            "100::1",
            // IPv4 benchmarking/TUN & TEST-NET & IETF protocol assignments
            "198.18.0.1",
            "198.19.255.254",
            "192.0.0.1",
            "192.0.2.1",
            "198.51.100.1",
            "203.0.113.1",
        )
        for (ip in blocked) {
            val addr = InetAddress.getByName(ip)
            assertFalse("Expected $ip to be blocked", isPublicPreviewAddress(addr))
        }

        val allowed = listOf(
            "93.184.216.34",
            "1.1.1.1",
            "2606:4700:4700::1111",
            "2001:4860:4860::8888",
        )
        for (ip in allowed) {
            val addr = InetAddress.getByName(ip)
            assertTrue("Expected $ip to be allowed", isPublicPreviewAddress(addr))
        }

        val callFactory = HardenedCoilImageLoader.createCallFactory(
            sharedOkHttpClient = okHttpClient,
            allowPrivateCleartextProvider = { false },
        )
        for (url in listOf("https://[64:ff9b::c0a8:0101]/x.png", "https://198.18.0.5/x.png")) {
            try {
                callFactory.newCall(Request.Builder().url(url).build()).execute().close()
                fail("Expected HardenedCoilImageLoader to block $url")
            } catch (_: IOException) {
                // Expected
            }
        }
    }

    @Test
    fun sys02_coldStartInlineApprovalAndClarifyHydrateViaSessionResume() {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val receivedMessages = CopyOnWriteArrayList<String>()
        val resumeCount = AtomicInteger(0)
        val activeSocketRef = AtomicReference<WebSocket?>(null)

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                activeSocketRef.set(webSocket)
                webSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{}}}""")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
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
                        GatewayMethods.SESSION_RESUME -> {
                            resumeCount.incrementAndGet()
                            webSocket.send(
                                """
                                {
                                  "jsonrpc":"2.0",
                                  "id":"$id",
                                  "result":{
                                    "session_id":"sess-cold-1",
                                    "prompts":[
                                      {
                                        "prompt_id":"sr-cold-app",
                                        "kind":"approval",
                                        "session_id":"sess-cold-1",
                                        "command":"echo hello",
                                        "risk":"low"
                                      },
                                      {
                                        "prompt_id":"sr-cold-clr",
                                        "kind":"clarify",
                                        "session_id":"sess-cold-1",
                                        "questions":[{"qid":"q1","question":"Pick?"}]
                                      }
                                    ]
                                  }
                                }
                                """.trimIndent(),
                            )
                        }
                        else -> receivedMessages += text
                    }
                } else if (id != null) {
                    receivedMessages += text
                }
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_sys02","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(listener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        try {
            runBlocking {
                val machine = MachineEntity(
                    machineId = "m-cold-sys02",
                    displayName = "Cold Host",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "",
                    allowPrivateCleartext = true,
                    activeProfileName = "ops",
                    isPrimary = true,
                    createdAtEpochMs = 1L,
                )
                database.machineDao().upsertAsPrimary(machine)
                vault.saveSessionToken(machine.machineId, "tok_sys02")

                val manager = HyloLiveUpdateManager(
                    context = context,
                    machineDao = database.machineDao(),
                    gatewaySessionEngine = sessionEngine,
                    scope = engineScope,
                )
                manager.setPrimaryMachineForTest(machine)
                val builtNotif = manager.buildApprovalNotification(
                    PendingServerRequest(
                        id = "sr-cold-app",
                        rawId = JsonPrimitive("sr-cold-app"),
                        machineId = "m-cold-sys02",
                        sessionId = "sess-cold-1",
                        method = "approval",
                        payload = ServerRequestPayload.Approval(
                            ApprovalRequestParams(
                                sessionId = "sess-cold-1",
                                requestId = "sr-cold-app",
                                command = "echo hello",
                                risk = "low",
                            ),
                        ),
                        receivedAtEpochMs = 1_000L,
                    ),
                )
                val approveIntent = Shadows.shadowOf(NotificationCompat.getAction(builtNotif, 0)!!.actionIntent).savedIntent
                assertEquals("m-cold-sys02", approveIntent.getStringExtra(HyloSystemIntents.EXTRA_MACHINE_ID))
                assertEquals("ops", approveIntent.getStringExtra(HyloSystemIntents.EXTRA_PROFILE_NAME))
                assertEquals("sess-cold-1", approveIntent.getStringExtra(HyloSystemIntents.EXTRA_SESSION_ID))

                assertTrue(sessionEngine.connectionState.value is ConnectionStatus.Disconnected)
                val receiver = HyloNotificationActionReceiver().apply {
                    gatewaySessionEngine = sessionEngine
                    engineScope = this@R4HardeningTest.engineScope
                    coldStartConnectTimeoutMs = 4_000L
                }
                assertTrue(receiver.handleAction(context, approveIntent))
                assertTrue("Expected cold start to invoke session.resume", resumeCount.get() >= 1)

                val clarifyIntent = HyloSystemIntents.notificationClarifyReplyIntent(
                    context = context,
                    requestId = "sr-cold-clr",
                    questionId = "q1",
                    notificationId = 5204,
                    machineId = "m-cold-sys02",
                    profileName = "ops",
                    sessionId = "sess-cold-1",
                )
                val clarifyBundle = Bundle().apply {
                    putCharSequence(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY, "prod")
                }
                assertTrue(receiver.handleAction(context, clarifyIntent, clarifyBundle))
            }

            val deadline = System.currentTimeMillis() + 4_000L
            while (receivedMessages.size < 2 && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertTrue(receivedMessages.any { it.contains(GatewayMethods.APPROVAL_RESPOND) && it.contains("sr-cold-app") })
            assertTrue(receivedMessages.any { it.contains(GatewayMethods.CLARIFY_RESPOND) && it.contains("prod") })
        } finally {
            sessionEngine.disconnect()
            activeSocketRef.get()?.close(1000, "done")
            runCatching { server.shutdown() }
        }
    }

    @Test
    fun sys03_backgroundSyncWorkerAwaitsConnectionFetchesInboxAndDisconnectsWhenOpenedForSync() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val activeSocketRef = AtomicReference<WebSocket?>(null)

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                activeSocketRef.set(webSocket)
                webSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{}}}""")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                when (method) {
                    GatewayMethods.CLIENT_CAPABILITIES ->
                        webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""")
                    GatewayMethods.RUNTIME_DESCRIBE ->
                        webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"authority_epoch":1}}""")
                    GatewayMethods.PROFILES_LIST ->
                        webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"profiles":[]}}""")
                    GatewayMethods.INBOX_LIST ->
                        webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"items":[],"unread_count":4}}""")
                }
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_sys03","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(listener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        try {
            runBlocking {
                val machine = MachineEntity(
                    machineId = "m-sys03",
                    displayName = "Sync Box",
                    baseUrl = "http://127.0.0.1:${server.port}",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1L,
                )
                database.machineDao().upsertAsPrimary(machine)
                vault.saveSessionToken(machine.machineId, "tok_sys03")
                preferencesRepository.setKeepTeammateAlertsLiveEnabled(false)

                HyloBackgroundSyncWorker.isAppInForegroundOverride = { false }
                HyloBackgroundSyncWorker.entryPointOverride = object : HyloBackgroundSyncEntryPoint {
                    override fun machineDao(): MachineDao = database.machineDao()
                    override fun agentProfileDao(): AgentProfileDao = database.agentProfileDao()
                    override fun preferencesRepository(): HyloPreferencesRepository = preferencesRepository
                    override fun genUiBoardRepository(): GenUiBoardRepository = genUiBoardRepository
                    override fun gatewaySessionEngine(): GatewaySessionEngine = sessionEngine
                }

                assertTrue(sessionEngine.connectionState.value is ConnectionStatus.Disconnected)
                val worker = TestListenableWorkerBuilder.from(context, HyloBackgroundSyncWorker::class.java).build()
                val result = worker.doWork()
                assertTrue(result is ListenableWorker.Result.Success)
                assertEquals(
                    "Worker must await Connected and update unread counts from Disconnected state",
                    mapOf("default" to 4),
                    WidgetInboxCache.readCounts(context, "m-sys03"),
                )
                assertTrue(
                    "Worker must disconnect engine when openedForSync && !keepAlive && !foreground",
                    sessionEngine.connectionState.value is ConnectionStatus.Disconnected,
                )
            }
        } finally {
            sessionEngine.disconnect()
            activeSocketRef.get()?.close(1000, "done")
            runCatching { server.shutdown() }
        }
    }

    @Test
    fun med03_boundedPreviewInterceptorCapsStreamsAndDataUrlParserAvoidsFullRegex() {
        val repo = ChatLinkPreviewRepository(okHttpClient = okHttpClient, allowLoopbackForTests = true)
        assertEquals(15_000, repo.previewClient.callTimeoutMillis)

        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = MockResponse()
                    .setResponseCode(200)
                    .setBody("A".repeat(4096))
            }
            val cappedClient = okHttpClient.newBuilder()
                .addInterceptor(BoundedResponseBodyInterceptor(maxBytes = 1024L))
                .build()
            try {
                cappedClient.newCall(Request.Builder().url(server.url("/big")).build()).execute().use { resp ->
                    resp.body!!.string()
                }
                fail("Expected BoundedResponseBodyInterceptor to reject oversized response")
            } catch (_: IOException) {
                // Expected
            } finally {
                cappedClient.dispatcher.executorService.shutdown()
                cappedClient.connectionPool.evictAll()
            }
        } finally {
            server.shutdown()
        }

        val parsed = AuthenticatedGatewayMediaLoader.parseImageDataUrlHeader("data:image/png;charset=utf-8;base64,iVBORw==")
        assertEquals("image/png" to "data:image/png;charset=utf-8;base64,".length, parsed)
        assertNull(AuthenticatedGatewayMediaLoader.parseImageDataUrlHeader("data:image/svg+xml;base64,PHN2Zy8+"))
        assertNull(AuthenticatedGatewayMediaLoader.parseImageDataUrlHeader("data:text/plain;base64,SGVsbG8="))
    }

    @Test
    fun med04_fileAttachmentReaderRejectsMultiUserSelfAuthorityContentUris() {
        val reader = AndroidFileAttachmentReader(context)
        val badUris = listOf(
            Uri.parse("file:///tmp/secret.txt"),
            Uri.parse("content://${context.packageName}.fileprovider/private/secret.txt"),
            Uri.parse("content://0@${context.packageName}.fileprovider/private/secret.txt"),
            Uri.parse("content://10@${context.packageName}/vault.enc"),
        )
        for (bad in badUris) {
            try {
                runBlocking { reader.read(bad) }
                fail("Expected AndroidFileAttachmentReader to reject $bad")
            } catch (_: IOException) {
                // Expected
            }
        }
    }

    @Test
    fun med12_phaseFiveRouterPreservesColdStartActionsAndSwitchesPrimaryMachineForCrossMachineHandoff() {
        val m1 = MachineEntity(
            machineId = "m-1",
            displayName = "Host 1",
            baseUrl = "https://one.example",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "",
            allowPrivateCleartext = false,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1L,
        )
        val m2 = m1.copy(machineId = "m-2", displayName = "Host 2", isPrimary = false)
        val profile = AgentProfileEntity(
            machineId = "m-1",
            profileName = "coder",
            displayName = "Coder",
            description = "",
            modelName = "m",
            providerName = "p",
            seedColorArgb = 0,
            shapeId = "COOKIE_9",
            isActiveOnHost = true,
            updatedAtEpochMs = 1L,
            canonicalSessionId = "canon-coder",
        )
        runBlocking {
            database.machineDao().upsertAsPrimary(m1)
            database.machineDao().upsert(m2)
            database.agentProfileDao().upsertAll(listOf(profile))
        }

        val switchedMachines = CopyOnWriteArrayList<String>()
        val deck = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            connectionStateFlow = MutableStateFlow(ConnectionStatus.Connected("m-1")),
            connectAction = { switchedMachines += it },
            reconnectAction = {},
        )
        val boardRepo = GenUiBoardRepository(restClient, engineScope)
        val livingRegistry = GenUiLivingBoardRegistry()
        val pinnedMgr = PinnedBoardsManager(
            context = context,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            genUiBoardRepository = boardRepo,
            restClient = restClient,
        )
        val hub = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = livingRegistry,
            preferencesRepository = preferencesRepository,
            pinnedBoardsManager = pinnedMgr,
        )
        val thread = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = boardRepo,
            genUiLivingBoardRegistry = livingRegistry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        )
        val agents = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            pinnedBoardsManager = pinnedMgr,
        )

        // 1. Cold start: blank primaryMachineId or empty availableProfiles returns false for OpenTeammate & OpenLivingBoard
        try {
            assertFalse(
                routePhaseFiveAction(
                    action = HyloSystemAction.OpenTeammate("m-1", "coder", "canon-coder"),
                    primaryMachineId = "",
                    availableProfiles = emptyList(),
                    deck = deck,
                    chatsHub = hub,
                    chatThread = thread,
                    agents = agents,
                ),
            )
            assertFalse(
                routePhaseFiveAction(
                    action = HyloSystemAction.OpenTeammate("m-1", "coder", "canon-coder"),
                    primaryMachineId = "m-1",
                    availableProfiles = emptyList(),
                    deck = deck,
                    chatsHub = hub,
                    chatThread = thread,
                    agents = agents,
                ),
            )
            assertFalse(
                routePhaseFiveAction(
                    action = HyloSystemAction.OpenLivingBoard("m-1", "coder", "b-1", isTodayBoard = true),
                    primaryMachineId = "m-1",
                    availableProfiles = emptyList(),
                    deck = deck,
                    chatsHub = hub,
                    chatThread = thread,
                    agents = agents,
                ),
            )

            // 2. Cross-machine OpenBrowserHandoff switches primaryMachine instead of dialing m-1
            assertFalse(
                routePhaseFiveAction(
                    action = HyloSystemAction.OpenBrowserHandoff(
                        machineId = "m-2",
                        profileName = "coder",
                        sessionId = "sess-m2",
                        requestId = "req-m2",
                        browserSessionId = "bs-m2",
                    ),
                    primaryMachineId = "m-1",
                    availableProfiles = listOf(profile),
                    deck = deck,
                    chatsHub = hub,
                    chatThread = thread,
                    agents = agents,
                ),
            )
            assertNull("Must not open m-2 session while primary machine is still m-1", thread.uiState.value.activeSessionId)
            composeTestRule.waitUntil(3_000L) {
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                switchedMachines.contains("m-2")
            }
            assertTrue("Cross-machine OpenBrowserHandoff must switch primaryMachine to m-2", switchedMachines.contains("m-2"))
        } finally {
            deck.viewModelScope.cancel()
            hub.viewModelScope.cancel()
            thread.viewModelScope.cancel()
            agents.viewModelScope.cancel()
        }
    }

    @Test
    fun med17_keepAliveStopRaceGuardAndWidgetsXmlAndTalkBackDescriptions() {
        // 1. Cold-start Turn Off race guard
        val genBeforeStop = HyloTeammateKeepAliveService.reconcileGeneration()
        val receiver = HyloKeepAliveActionReceiver().apply {
            preferencesRepository = this@R4HardeningTest.preferencesRepository
            engineScope = this@R4HardeningTest.engineScope
        }
        receiver.onReceive(context, HyloSystemIntents.notificationKeepAliveStopIntent(context))
        assertFalse(
            "Stale boot reconcile must abort when Turn off was already triggered",
            HyloTeammateKeepAliveService.reconcileIfUnchanged(
                context = context,
                enabled = true,
                expectedGeneration = genBeforeStop,
            ),
        )

        // 1b. Foreground entry reconciles keep-alive service respecting BuildConfig.ENABLE_KEEP_ALIVE_FGS
        val app = context as Application
        Shadows.shadowOf(app).clearStartedServices()
        val tracker = ForegroundActivityTracker { inForeground ->
            if (inForeground && BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
                HyloTeammateKeepAliveService.reconcile(context, true)
            }
        }
        tracker.onActivityStarted(composeTestRule.activity)
        val startedOnForeground = Shadows.shadowOf(app).nextStartedService
        if (BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
            assertNotNull("Expected FGS reconcile on foreground entry in foss flavor", startedOnForeground)
            assertTrue(startedOnForeground.component!!.className.endsWith("HyloTeammateKeepAliveService"))
        } else {
            assertNull("Play flavor must never start keep-alive FGS on foreground entry", startedOnForeground)
        }

        // 2. Widget provider XML heights prevent bottom 48dp clipping
        val quickAttrs = readWidgetXmlAttrs(R.xml.widget_hylo_quick_launcher_info)
        assertTrue((parseDp(quickAttrs["minHeight"]) ?: 0) >= 184)
        assertTrue((quickAttrs["targetCellHeight"]?.toIntOrNull() ?: 0) >= 3)

        val recentsAttrs = readWidgetXmlAttrs(R.xml.widget_hylo_recent_chats_info)
        assertTrue((parseDp(recentsAttrs["minHeight"]) ?: 0) >= 244)
        assertTrue((recentsAttrs["targetCellHeight"]?.toIntOrNull() ?: 0) >= 4)

        // 3. Semantic contentDescriptions across all 4 Home Widgets
        val snapshot = WidgetSnapshot(
            hostDisplayName = "Aurora",
            activeProfileName = "coder",
            machineId = "m-1",
            recentSessions = listOf(
                SessionSummaryEntity(
                    machineId = "m-1",
                    profileName = "coder",
                    sessionId = "s-run",
                    title = "Deploy Check",
                    preview = "",
                    lastReply = "",
                    model = "m",
                    cwd = "/",
                    source = "webapp",
                    messageCount = 1,
                    isRunning = true,
                    isPinned = false,
                    isArchived = false,
                    lastActiveAtEpochMs = 1L,
                    updatedAtEpochMs = 1L,
                ),
            ),
            profiles = listOf(
                AgentProfileEntity(
                    machineId = "m-1",
                    profileName = "coder",
                    displayName = "Coder",
                    description = "",
                    modelName = "m",
                    providerName = "p",
                    seedColorArgb = Color.BLUE,
                    shapeId = "COOKIE_9",
                    isActiveOnHost = true,
                    updatedAtEpochMs = 1L,
                    canonicalSessionId = "c-1",
                ),
                AgentProfileEntity(
                    machineId = "m-1",
                    profileName = "ops",
                    displayName = "Ops",
                    description = "",
                    modelName = "m",
                    providerName = "p",
                    seedColorArgb = Color.GREEN,
                    shapeId = "COOKIE_9",
                    isActiveOnHost = true,
                    updatedAtEpochMs = 1L,
                    canonicalSessionId = "c-2",
                ),
            ),
            runningProfiles = setOf("coder"),
            unreadByProfile = mapOf("ops" to 3),
            pendingAttentionByProfile = mapOf("coder" to 1),
            livingBrief = LivingBriefWidgetSnapshot(
                title = "Today",
                blockId = "b-1",
                profileName = "coder",
                updatedAtEpochMs = System.currentTimeMillis(),
                kpis = listOf(LivingBriefKpiSnapshot(label = "Tasks", value = "4", change = "+1")),
                lines = listOf(
                    LivingBriefLineSnapshot(text = "Ship R4", checked = true),
                    LivingBriefLineSnapshot(text = "Ship R5", checked = false),
                ),
            ),
            isConnected = true,
        )

        val quickInflated = HyloWidgetUpdater.buildQuickLauncherViews(context, snapshot).apply(context, FrameLayout(context))
        assertTrue(quickInflated.findViewById<View>(R.id.widget_btn_new_chat).contentDescription.toString().contains("@coder"))
        assertEquals("Open Agents", quickInflated.findViewById<View>(R.id.widget_btn_agents).contentDescription.toString())

        val recentsInflated = HyloWidgetUpdater.buildRecentChatsViews(context, snapshot).apply(context, FrameLayout(context))
        val row1Desc = recentsInflated.findViewById<View>(R.id.widget_recents_row_1).contentDescription.toString()
        assertFalse(row1Desc.contains("●"))
        assertTrue(row1Desc.contains("running", ignoreCase = true))
        assertTrue(row1Desc.contains("Deploy Check"))

        val teammatesInflated = HyloWidgetUpdater.buildTeammatesWidgetViews(context, snapshot).apply(context, FrameLayout(context))
        val tile1Desc = teammatesInflated.findViewById<View>(R.id.widget_teammates_tile_1).contentDescription.toString()
        val tile2Desc = teammatesInflated.findViewById<View>(R.id.widget_teammates_tile_2).contentDescription.toString()
        assertTrue("Expected approval badge conveyed in text: $tile1Desc", tile1Desc.contains("pending approval"))
        assertTrue("Expected running dot conveyed in text: $tile1Desc", tile1Desc.contains("running"))
        assertEquals("Running", teammatesInflated.findViewById<View>(R.id.widget_teammates_dot_1).contentDescription.toString())
        assertTrue("Expected unread badge conveyed in text: $tile2Desc", tile2Desc.contains("3 unread"))

        val briefInflated = HyloWidgetUpdater.buildLivingBriefWidgetViews(context, snapshot).apply(context, FrameLayout(context))
        assertEquals("Tasks: 4, +1", briefInflated.findViewById<View>(R.id.widget_brief_kpi_1).contentDescription.toString())
        assertEquals("Completed: Ship R4", briefInflated.findViewById<View>(R.id.widget_brief_line_1).contentDescription.toString())
        assertEquals("Not completed: Ship R5", briefInflated.findViewById<View>(R.id.widget_brief_line_2).contentDescription.toString())
    }

    private fun readWidgetXmlAttrs(xmlResId: Int): Map<String, String> {
        val out = mutableMapOf<String, String>()
        context.resources.getXml(xmlResId).use { parser ->
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "appwidget-provider") {
                    for (i in 0 until parser.attributeCount) {
                        out[parser.getAttributeName(i)] = parser.getAttributeValue(i)
                    }
                }
                event = parser.next()
            }
        }
        return out
    }

    private fun parseDp(raw: String?): Int? = raw
        ?.trim()
        ?.removeSuffix("dip")
        ?.removeSuffix("dp")
        ?.toFloatOrNull()
        ?.toInt()

    private fun createPngBytes(): ByteArray {
        val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            bmp.recycle()
            out.toByteArray()
        }
    }
}
