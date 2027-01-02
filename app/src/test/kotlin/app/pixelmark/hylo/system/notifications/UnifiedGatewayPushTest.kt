package app.pixelmark.hylo.system.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiClient
import app.pixelmark.hylo.core.network.inbox.WebPushCrypto
import app.pixelmark.hylo.core.protocol.ApprovalRequestParams
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GatewayEvent
import app.pixelmark.hylo.core.protocol.GatewayPushPayloadDto
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.core.protocol.MessageCompletePayload
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.core.security.InboxPushKeyMaterial
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList

/**
 * End-to-end verification of Unified E2EE ntfy & UnifiedPush gateway push across both
 * `play` and `foss` flavors.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UnifiedGatewayPushTest {

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var liveUpdateManager: HyloLiveUpdateManager
    private lateinit var gatewayServer: MockWebServer
    private lateinit var inboxServer: MockWebServer
    private lateinit var receiver: HyloUnifiedPushReceiver

    private val gatewayWakeSyncMachines = mutableListOf<String>()
    private val inboxDeltaSyncMachines = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        HyloUnifiedPushTransport.clearAuthState(context)

        database = HyloDatabase.buildInMemory(context)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        credentialVault = InMemoryCredentialVault()
        okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val validator = EndpointSecurityValidator()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, credentialVault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, credentialVault, validator, refreshCoordinator)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = scope,
        )
        liveUpdateManager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = scope,
        )

        gatewayServer = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }
        inboxServer = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }

        gatewayWakeSyncMachines.clear()
        inboxDeltaSyncMachines.clear()
        InboxSyncTrigger.onEnqueueGatewayWakeSync = { _, machineId ->
            gatewayWakeSyncMachines += machineId
        }
        InboxSyncTrigger.onEnqueueDeltaSync = { _, machineId ->
            inboxDeltaSyncMachines += machineId
        }

        receiver = HyloUnifiedPushReceiver().apply {
            machineDao = database.machineDao()
            hermesInboxDao = database.hermesInboxDao()
            credentialVault = this@UnifiedGatewayPushTest.credentialVault
            gatewayRestClient = restClient
            liveUpdateManager = this@UnifiedGatewayPushTest.liveUpdateManager
            engineScope = scope
            apiClient = HermesInboxApiClient()
        }

        runBlocking {
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = MACHINE_ID,
                    displayName = "Hylo Lab",
                    baseUrl = "http://127.0.0.1:${gatewayServer.port}",
                    authKind = AuthKind.NATIVE_PKCE,
                    authProviderName = "nous",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_700_000_000_000L,
                ),
            )
            credentialVault.saveNativeTokens(
                machineId = MACHINE_ID,
                accessToken = "gw_access_token",
                refreshToken = "gw_refresh_token",
                provider = "nous",
            )
        }
    }

    @After
    fun tearDown() {
        InboxSyncTrigger.onEnqueueGatewayWakeSync = null
        InboxSyncTrigger.onEnqueueDeltaSync = null
        HyloUnifiedPushTransport.clearAuthState(context)
        sessionEngine.disconnect()
        gatewayServer.shutdown()
        inboxServer.shutdown()
        scope.cancel()
        database.close()
    }

    @Test
    fun newEndpoint_registersWithBothGatewayAndInboxAndPersistsKeys() = runBlocking {
        database.hermesInboxDao().upsertServer(
            InboxServerEntity(
                machineId = MACHINE_ID,
                serverUrl = "http://127.0.0.1:${inboxServer.port}",
                deviceId = "inbox-device-1",
                allowInsecureLanHttp = true,
            ),
        )
        credentialVault.saveInboxDeviceToken(
            machineId = MACHINE_ID,
            deviceToken = "inbox_bearer_token",
        )

        val gatewayRequests = CopyOnWriteArrayList<Pair<String, String>>()
        gatewayServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                gatewayRequests += "${request.method} ${request.path}" to request.body.readUtf8()
                return MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ok":true,"push_crypto":"aes128gcm"}""")
            }
        }
        val inboxRequests = CopyOnWriteArrayList<Pair<String, String>>()
        inboxServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                inboxRequests += "${request.method} ${request.path}" to request.body.readUtf8()
                return MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ok":true,"device_id":"inbox-device-1","push_crypto":"aes128gcm"}""")
            }
        }

        val endpoint = "https://ntfy.example.com/up_unified_e2ee_topic"
        val intent = Intent(HyloUnifiedPushTransport.ACTION_NEW_ENDPOINT).apply {
            putExtra(HyloUnifiedPushTransport.EXTRA_ENDPOINT, endpoint)
        }
        val ok = receiver.handleAuthorizedIntent(context, intent)
        assertTrue("Expected dual registration to succeed", ok)
        assertTrue(HyloUnifiedPushTransport.isPushRegistered(context))
        assertEquals(endpoint, HyloUnifiedPushTransport.readRegisteredEndpoint(context))

        val storedKeys = credentialVault.getInboxCredentials(MACHINE_ID)?.pushKeys
        assertNotNull("Expected P-256 push keys stored in CredentialVault", storedKeys)

        assertEquals(1, gatewayRequests.size)
        assertEquals("POST /api/push/register", gatewayRequests[0].first)
        assertTrue(gatewayRequests[0].second.contains(endpoint))
        assertTrue(gatewayRequests[0].second.contains(storedKeys!!.publicKeyRawBase64))
        assertTrue(gatewayRequests[0].second.contains(storedKeys.authSecretBase64))

        assertEquals(1, inboxRequests.size)
        assertEquals("POST /api/devices/inbox-device-1", inboxRequests[0].first)
        assertTrue(inboxRequests[0].second.contains(endpoint))
        assertTrue(inboxRequests[0].second.contains(storedKeys.publicKeyRawBase64))
        assertTrue(inboxRequests[0].second.contains(storedKeys.authSecretBase64))
    }

    @Test
    fun newEndpoint_rejectsNonHttpsEndpoint() = runBlocking {
        val intent = Intent(HyloUnifiedPushTransport.ACTION_NEW_ENDPOINT).apply {
            putExtra(HyloUnifiedPushTransport.EXTRA_ENDPOINT, "http://ntfy.example.com/insecure")
        }
        val ok = receiver.handleAuthorizedIntent(context, intent)
        assertFalse(ok)
        assertFalse(HyloUnifiedPushTransport.isPushRegistered(context))
        assertEquals(0, gatewayServer.requestCount)
    }

    @Test
    fun encryptedGatewayToolApproval_postsPrivateNotificationWithInlineShadeActions() = runBlocking {
        val keys = seedPushKeys()
        val payloadJson = Json.encodeToString(
            GatewayPushPayloadDto.serializer(),
            GatewayPushPayloadDto(
                eventId = "evt-101",
                kind = GatewayPushPayloadDto.KIND_TOOL_APPROVAL,
                machineId = MACHINE_ID,
                requestId = "req-push-42",
                sessionId = "sess-1",
                profileName = "coder",
                toolName = "terminal",
                command = "pytest -q",
                risk = "medium",
            ),
        )
        val ciphertext = WebPushCrypto.encryptAes128Gcm(
            plaintext = payloadJson.toByteArray(Charsets.UTF_8),
            subscriberP256dhBase64Url = keys.publicKeyRawBase64,
            authSecretBase64Url = keys.authSecretBase64,
        )

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()

        val handled = receiver.handleAuthorizedIntent(
            context,
            Intent(HyloUnifiedPushTransport.ACTION_MESSAGE).apply {
                putExtra(HyloUnifiedPushTransport.EXTRA_BYTES_MESSAGE, ciphertext)
            },
        )
        assertTrue("Expected encrypted Gateway approval to be handled", handled)

        val active = Shadows.shadowOf(nm).allNotifications
        assertEquals(1, active.size)
        val notification = active.single()
        assertEquals(HyloLiveUpdateManager.CHANNEL_APPROVALS, notification.channelId)
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertNotNull("Lockscreen publicVersion must stay redacted", notification.publicVersion)

        val actionTitles = notification.actions?.map { it.title.toString() }.orEmpty()
        assertTrue("Expected Approve once shade action, got $actionTitles", "Approve once" in actionTitles)
        assertTrue("Expected Deny shade action, got $actionTitles", "Deny" in actionTitles)
        notification.actions.forEach { action ->
            val pendingShadow = Shadows.shadowOf(action.actionIntent)
            assertEquals(
                HyloNotificationActionReceiver::class.java.name,
                pendingShadow.savedIntent.component?.className,
            )
        }
    }

    @Test
    fun encryptedGatewayHighRiskApproval_omitsInlineApproveAction() = runBlocking {
        val keys = seedPushKeys()
        val payloadJson = Json.encodeToString(
            GatewayPushPayloadDto.serializer(),
            GatewayPushPayloadDto(
                eventId = "evt-102",
                kind = GatewayPushPayloadDto.KIND_TOOL_APPROVAL,
                machineId = MACHINE_ID,
                requestId = "req-high-risk-1",
                sessionId = "sess-1",
                toolName = "terminal",
                command = "rm -rf /tmp/demo",
                risk = "high",
            ),
        )
        val ciphertext = WebPushCrypto.encryptAes128Gcm(
            plaintext = payloadJson.toByteArray(Charsets.UTF_8),
            subscriberP256dhBase64Url = keys.publicKeyRawBase64,
            authSecretBase64Url = keys.authSecretBase64,
        )

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()

        assertTrue(
            receiver.handleAuthorizedIntent(
                context,
                Intent(HyloUnifiedPushTransport.ACTION_MESSAGE).apply {
                    putExtra(HyloUnifiedPushTransport.EXTRA_BYTES_MESSAGE, ciphertext)
                },
            ),
        )
        val notification = Shadows.shadowOf(nm).allNotifications.single()
        val actionTitles = notification.actions?.map { it.title.toString() }.orEmpty()
        assertFalse("High-risk approval must not expose inline Approve once", "Approve once" in actionTitles)
        assertFalse("High-risk approval must not expose inline Deny", "Deny" in actionTitles)
    }

    @Test
    fun encryptedGatewayChatReply_postsPrivateNotificationWithQuickReplyAction() = runBlocking {
        val keys = seedPushKeys()
        val payloadJson = Json.encodeToString(
            GatewayPushPayloadDto.serializer(),
            GatewayPushPayloadDto(
                eventId = "evt-201",
                kind = GatewayPushPayloadDto.KIND_CHAT_REPLY,
                machineId = MACHINE_ID,
                sessionId = "sess-chat-9",
                profileName = "coder",
                title = "Coder",
                text = "All unit tests are green.",
            ),
        )
        val ciphertext = WebPushCrypto.encryptAes128Gcm(
            plaintext = payloadJson.toByteArray(Charsets.UTF_8),
            subscriberP256dhBase64Url = keys.publicKeyRawBase64,
            authSecretBase64Url = keys.authSecretBase64,
        )

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()

        assertTrue(
            receiver.handleAuthorizedIntent(
                context,
                Intent(HyloUnifiedPushTransport.ACTION_MESSAGE).apply {
                    putExtra(HyloUnifiedPushTransport.EXTRA_BYTES_MESSAGE, ciphertext)
                },
            ),
        )
        val notification = Shadows.shadowOf(nm).allNotifications.single()
        assertEquals(HyloLiveUpdateManager.CHANNEL_CHAT_REPLIES, notification.channelId)
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertNotNull(notification.publicVersion)

        val replyAction = notification.actions?.firstOrNull { it.remoteInputs?.isNotEmpty() == true }
        assertNotNull("Expected quick reply RemoteInput action", replyAction)
        val replyIntent = Shadows.shadowOf(replyAction!!.actionIntent).savedIntent
        assertEquals(HyloNotificationActionReceiver::class.java.name, replyIntent.component?.className)
    }

    @Test
    fun encryptedGatewayRoutineAlert_postsOnCronBackgroundChannel() = runBlocking {
        liveUpdateManager.setPreferencesForTest(
            UserPreferences(routineNotificationMode = RoutineNotificationMode.FAILURES_ONLY),
        )
        val keys = seedPushKeys()
        val payloadJson = Json.encodeToString(
            GatewayPushPayloadDto.serializer(),
            GatewayPushPayloadDto(
                eventId = "evt-301",
                kind = GatewayPushPayloadDto.KIND_ROUTINE_ALERT,
                machineId = MACHINE_ID,
                routineKey = "cron:default:job-nightly",
                routineName = "Nightly Backup",
                title = "Nightly Backup",
                text = "Snapshot failed with exit code 2.",
                isFailure = true,
            ),
        )
        val ciphertext = WebPushCrypto.encryptAes128Gcm(
            plaintext = payloadJson.toByteArray(Charsets.UTF_8),
            subscriberP256dhBase64Url = keys.publicKeyRawBase64,
            authSecretBase64Url = keys.authSecretBase64,
        )

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()

        assertTrue(
            receiver.handleAuthorizedIntent(
                context,
                Intent(HyloUnifiedPushTransport.ACTION_MESSAGE).apply {
                    putExtra(HyloUnifiedPushTransport.EXTRA_BYTES_MESSAGE, ciphertext)
                },
            ),
        )
        val notification = Shadows.shadowOf(nm).allNotifications.single()
        assertEquals(HyloLiveUpdateManager.CHANNEL_CRON_BACKGROUND, notification.channelId)
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
    }

    @Test
    fun encryptedHermesInboxPayload_stillRoutesToInboxNotificationPoster() = runBlocking {
        val keys = seedPushKeys()
        val inboxPayload = """
            {
              "v": 1,
              "id": 401,
              "kind": "alert",
              "ch": "${InboxNotificationPoster.CHANNEL_ALERTS_FAILURES}",
              "title": "Server disk 95%",
              "text": "Root volume nearly full",
              "item": 4010,
              "job": {"p": "default", "id": "disk-check", "n": "Disk Check"}
            }
        """.trimIndent()
        val ciphertext = WebPushCrypto.encryptAes128Gcm(
            plaintext = inboxPayload.toByteArray(Charsets.UTF_8),
            subscriberP256dhBase64Url = keys.publicKeyRawBase64,
            authSecretBase64Url = keys.authSecretBase64,
        )

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()

        assertTrue(
            receiver.handleAuthorizedIntent(
                context,
                Intent(HyloUnifiedPushTransport.ACTION_MESSAGE).apply {
                    putExtra(HyloUnifiedPushTransport.EXTRA_BYTES_MESSAGE, ciphertext)
                },
            ),
        )
        val notification = Shadows.shadowOf(nm).allNotifications.single()
        assertEquals(InboxNotificationPoster.CHANNEL_ALERTS_FAILURES, notification.channelId)
        assertEquals(listOf(MACHINE_ID), inboxDeltaSyncMachines)
        assertTrue(gatewayWakeSyncMachines.isEmpty())
    }

    @Test
    fun gatewayWakeTickleFrame_enqueuesExpeditedGatewayWakeSyncOnly() = runBlocking {
        val keys = seedPushKeys()
        val frame = WebPushCrypto.buildGatewayTickleHmac(
            deliveryId = 501L,
            authSecret = WebPushCrypto.decodeBase64Url(keys.authSecretBase64),
        )

        val handled = receiver.handleAuthorizedIntent(
            context,
            Intent(HyloUnifiedPushTransport.ACTION_MESSAGE).apply {
                putExtra(HyloUnifiedPushTransport.EXTRA_BYTES_MESSAGE, frame)
            },
        )
        assertTrue("Expected Gateway wake tickle to be accepted", handled)
        assertEquals(listOf(MACHINE_ID), gatewayWakeSyncMachines)
        assertTrue(inboxDeltaSyncMachines.isEmpty())

        // Duplicate delivery ID must be dropped.
        val duplicateHandled = receiver.handleAuthorizedIntent(
            context,
            Intent(HyloUnifiedPushTransport.ACTION_MESSAGE).apply {
                putExtra(HyloUnifiedPushTransport.EXTRA_BYTES_MESSAGE, frame)
            },
        )
        assertFalse("Duplicate Gateway wake tickle must be deduplicated", duplicateHandled)
        assertEquals(1, gatewayWakeSyncMachines.size)
    }

    @Test
    fun deduplicatesGatewayPushAgainstLiveWebSocketForApprovalsAndReplies() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()

        // 1. Approval: WebSocket first, then Push -> only 1 notification.
        val wsRequest = PendingServerRequest(
            id = "req-dedup-ws-first",
            rawId = JsonPrimitive("req-dedup-ws-first"),
            machineId = MACHINE_ID,
            sessionId = "sess-1",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(
                    sessionId = "sess-1",
                    requestId = "req-dedup-ws-first",
                    command = "git status",
                    risk = "low",
                ),
            ),
            receivedAtEpochMs = 1_700_000_001_000L,
        )
        liveUpdateManager.syncApprovalAlerts(listOf(wsRequest))
        assertEquals(1, Shadows.shadowOf(nm).allNotifications.size)

        val pushDuplicate = liveUpdateManager.handleGatewayPushPayload(
            machineId = MACHINE_ID,
            payload = GatewayPushPayloadDto(
                kind = GatewayPushPayloadDto.KIND_TOOL_APPROVAL,
                requestId = "req-dedup-ws-first",
                sessionId = "sess-1",
                command = "git status",
                risk = "low",
            ),
        )
        assertFalse("Push duplicate of live WS approval must be suppressed", pushDuplicate)
        assertEquals(1, Shadows.shadowOf(nm).allNotifications.size)

        // 2. Approval: Push first, then WebSocket -> still only 1 additional notification.
        val pushFirst = liveUpdateManager.handleGatewayPushPayload(
            machineId = MACHINE_ID,
            payload = GatewayPushPayloadDto(
                kind = GatewayPushPayloadDto.KIND_TOOL_APPROVAL,
                requestId = "req-dedup-push-first",
                sessionId = "sess-1",
                command = "ls -la",
                risk = "low",
            ),
        )
        assertTrue(pushFirst)
        assertEquals(2, Shadows.shadowOf(nm).allNotifications.size)

        val wsDuplicate = PendingServerRequest(
            id = "req-dedup-push-first",
            rawId = JsonPrimitive("req-dedup-push-first"),
            machineId = MACHINE_ID,
            sessionId = "sess-1",
            method = "approval",
            payload = ServerRequestPayload.Approval(
                ApprovalRequestParams(
                    sessionId = "sess-1",
                    requestId = "req-dedup-push-first",
                    command = "ls -la",
                    risk = "low",
                ),
            ),
            receivedAtEpochMs = 1_700_000_002_000L,
        )
        liveUpdateManager.syncApprovalAlerts(listOf(wsRequest, wsDuplicate))
        assertEquals(2, Shadows.shadowOf(nm).allNotifications.size)

        // 3. Chat reply: Push first, then live WebSocket MessageComplete -> only 1 reply notification.
        val pushReply = liveUpdateManager.handleGatewayPushPayload(
            machineId = MACHINE_ID,
            payload = GatewayPushPayloadDto(
                kind = GatewayPushPayloadDto.KIND_CHAT_REPLY,
                sessionId = "sess-reply-1",
                profileName = "default",
                text = "Build succeeded.",
            ),
        )
        assertTrue(pushReply)
        assertEquals(3, Shadows.shadowOf(nm).allNotifications.size)

        liveUpdateManager.publishLiveUpdate(
            LiveTurnSnapshot(
                machineId = MACHINE_ID,
                profileName = "default",
                sessionId = "sess-reply-1",
                title = "Build",
                stage = LiveTurnStage.STREAMING,
            ),
        )
        liveUpdateManager.handleGatewayEvent(
            sessionId = "sess-reply-1",
            event = GatewayEvent.MessageComplete(MessageCompletePayload(text = "Build succeeded.")),
        )
        // Live turn cleared and duplicate WS reply suppressed -> still 3 notifications!
        assertEquals(3, Shadows.shadowOf(nm).allNotifications.size)

        // 4. Wake-sync unread replies also deduplicate against already-notified replies.
        val postedWake = liveUpdateManager.postGatewayWakeUnreadReplies(
            machineId = MACHINE_ID,
            profileName = "default",
            items = listOf(
                InboxItem(
                    sessionId = "sess-reply-1",
                    jobName = "Agent",
                    preview = "Build succeeded.",
                    unread = true,
                ),
                InboxItem(
                    sessionId = "sess-reply-2",
                    jobName = "Agent 2",
                    preview = "Deployment ready.",
                    unread = true,
                ),
            ),
        )
        assertEquals(1, postedWake)
        assertEquals(4, Shadows.shadowOf(nm).allNotifications.size)
    }

    private suspend fun seedPushKeys(): InboxPushKeyMaterial {
        val generated = WebPushCrypto.generateKeyMaterial()
        val material = InboxPushKeyMaterial(
            privateKeyPkcs8Base64 = WebPushCrypto.encodeBase64Url(generated.privateKeyPkcs8),
            publicKeyRawBase64 = generated.p256dhBase64Url,
            authSecretBase64 = generated.authBase64Url,
        )
        credentialVault.saveInboxPushKeys(MACHINE_ID, material)
        return material
    }

    companion object {
        private const val MACHINE_ID = "machine-unified-push-1"
    }
}
