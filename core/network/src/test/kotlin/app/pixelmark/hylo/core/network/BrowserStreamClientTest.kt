package app.pixelmark.hylo.core.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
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
import okio.ByteString.Companion.toByteString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.BrowserHandoffResult
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
class BrowserStreamClientTest {

    private lateinit var server: MockWebServer
    private lateinit var db: HyloDatabase
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        val context = ApplicationProvider.getApplicationContext<Context>()
        db = HyloDatabase.buildInMemory(context)
        vault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator()
        okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.cancel()
        okHttpClient.connectionPool.evictAll()
        db.close()
        runCatching { server.shutdown() }
    }

    @Test
    fun coordinateMapper_handlesLetterboxZoomPanAndOutOfBounds() {
        // 1000x1000 container with 1280x640 (2:1) image -> Fit renders 1000x500 centered vertically (top=250..750)
        val center = BrowserCoordinateMapper.mapTouchToNormalized(
            tapX = 500f,
            tapY = 500f,
            containerWidth = 1000f,
            containerHeight = 1000f,
            imageWidth = 1280,
            imageHeight = 640,
        )
        assertNotNull(center)
        assertEquals(0.5, center!!.x, 0.001)
        assertEquals(0.5, center.y, 0.001)

        // Tap inside top letterbox bar (y=100 < 250) -> null
        val letterboxTap = BrowserCoordinateMapper.mapTouchToNormalized(
            tapX = 500f,
            tapY = 100f,
            containerWidth = 1000f,
            containerHeight = 1000f,
            imageWidth = 1280,
            imageHeight = 640,
        )
        assertNull(letterboxTap)

        // With 2x zoom centered at (500, 500) and zero pan:
        // screen x=750 -> untransformed 500 + (250 / 2) = 625 -> normX = 0.625
        val zoomedTap = BrowserCoordinateMapper.mapTouchToNormalized(
            tapX = 750f,
            tapY = 500f,
            containerWidth = 1000f,
            containerHeight = 1000f,
            imageWidth = 1280,
            imageHeight = 640,
            zoom = 2f,
            panX = 0f,
            panY = 0f,
        )
        assertNotNull(zoomedTap)
        assertEquals(0.625, zoomedTap!!.x, 0.001)
        assertEquals(0.5, zoomedTap.y, 0.001)

        // With panX = +250 at 2x zoom, tapping screen x=750 hits untransformed center (500) -> normX = 0.5
        val pannedTap = BrowserCoordinateMapper.mapTouchToNormalized(
            tapX = 750f,
            tapY = 500f,
            containerWidth = 1000f,
            containerHeight = 1000f,
            imageWidth = 1280,
            imageHeight = 640,
            zoom = 2f,
            panX = 250f,
            panY = 0f,
        )
        assertNotNull(pannedTap)
        assertEquals(0.5, pannedTap!!.x, 0.001)
    }

    @Test
    fun browserStreamClient_authenticatesWithTicketSubprotocolAcksFramesAndZeroesOnClose() = runBlocking {
        val observedProtocolHeader = AtomicReference<String?>(null)
        val observedStreamPath = AtomicReference<String?>(null)
        val receivedTextFrames = Channel<String>(Channel.UNLIMITED)
        val fakePayload = byteArrayOf(0x48, 0x45, 0x4C, 0x4C, 0x4F)
        val binaryFrame = byteArrayOf(0x01, 0x00, 0x00, 0x00, 0x2A) + fakePayload

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(
                    """{"type":"meta","url":"https://portal.example.com/login","title":"SSO Login","is_secure":true,"viewport_w":1280,"viewport_h":800,"can_go_back":true,"can_go_forward":false,"focused_input_type":"password"}""",
                )
                webSocket.send(binaryFrame.toByteString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                receivedTextFrames.trySend(text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_browser_42","ttl_seconds":30}""")
                request.path?.startsWith("/api/browser/stream/") == true -> {
                    observedStreamPath.set(request.path)
                    observedProtocolHeader.set(request.getHeader("Sec-WebSocket-Protocol"))
                    MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(listener)
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val machineId = "machine-browser-1"
        vault.saveSessionToken(machineId, "tok-1")
        val machine = MachineEntity(
            machineId = machineId,
            displayName = "Browser Host",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "token",
            allowPrivateCleartext = true,
            activeProfileName = "research",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )

        val factory = BrowserStreamClientFactory(
            okHttpClient = okHttpClient,
            restClient = restClient,
            endpointSecurityValidator = validator,
            credentialVault = vault,
        )
        val client = factory.create()

        client.connect(machine = machine, browserSessionId = "profile-research", interactive = true)

        val readyState = withTimeout(5_000L) {
            client.state.first { it.latestFrame != null && it.meta != null }
        }

        assertEquals("/api/browser/stream/profile-research", observedStreamPath.get())
        assertTrue(observedProtocolHeader.get().orEmpty().contains("hermes-gateway-ticket.wst_browser_42"))
        assertFalse(observedStreamPath.get().orEmpty().contains("wst_browser_42"))
        assertEquals(42, readyState.latestFrame?.frameId)
        assertEquals("password", readyState.meta?.focusedInputType)
        assertEquals("https://portal.example.com/login", readyState.meta?.url)

        val firstMsg = withTimeout(5_000L) { receivedTextFrames.receive() }
        val secondMsg = withTimeout(5_000L) { receivedTextFrames.receive() }
        val sentMessages = listOf(firstMsg, secondMsg)
        assertTrue(sentMessages.any { it.contains("\"type\":\"mode\"") && it.contains("\"interactive\":true") })
        assertTrue(sentMessages.any { it.contains("\"type\":\"ack\"") && it.contains("\"frame_id\":42") })

        assertTrue(client.sendTap(0.5, 0.25))
        val tapMsg = withTimeout(5_000L) { receivedTextFrames.receive() }
        assertTrue(tapMsg.contains("\"type\":\"tap\""))

        val frameBytesRef = readyState.latestFrame!!.imageBytes
        client.close()
        assertEquals(
            "Published frame bytes must not be mutated in-place on close (BitmapFactory safety)",
            fakePayload.toList(),
            frameBytesRef.toList(),
        )
        assertNull(client.state.value.latestFrame)
    }

    @Test
    fun browserStreamClient_fencesStaleSocketCallbacksAcrossReconnect_andRejectsOversizedFrames() = runBlocking {
        val sockets = CopyOnWriteArrayList<WebSocket>()
        val receivedAcks = Channel<String>(Channel.UNLIMITED)

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                sockets.add(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                receivedAcks.trySend(text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path == "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_epoch","ttl_seconds":30}""")
                request.path?.startsWith("/api/browser/stream/") == true -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(listener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val machine = MachineEntity(
            machineId = "machine-epoch-fence",
            displayName = "Browser Host",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "token",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        vault.saveSessionToken(machine.machineId, "tok-epoch")

        val client = BrowserStreamClient(
            okHttpClient = okHttpClient,
            restClient = restClient,
            endpointSecurityValidator = validator,
            credentialVault = vault,
        )

        client.connect(machine = machine, browserSessionId = "s-epoch", interactive = false)
        withTimeout(5_000L) {
            client.state.first { it.connectionState == BrowserStreamConnectionState.Connected }
        }
        val socketA = sockets[0]

        // Reconnect before socketA closes on server side
        client.connect(machine = machine, browserSessionId = "s-epoch", interactive = false)
        withTimeout(5_000L) {
            while (sockets.size < 2) kotlinx.coroutines.delay(10L)
            client.state.first { it.connectionState == BrowserStreamConnectionState.Connected }
        }
        val socketB = sockets[1]

        // Closing stale socketA must NOT clobber socketB's Connected state
        socketA.close(1000, "stale A closed")
        kotlinx.coroutines.delay(100L)
        assertEquals(BrowserStreamConnectionState.Connected, client.state.value.connectionState)

        // Oversized binary frame (> 8 MiB) on socketB must be rejected before allocation/ack
        val oversized = ByteArray(BrowserStreamClient.MAX_FRAME_BYTES + 1)
        oversized[0] = 0x01
        oversized[4] = 99
        socketB.send(oversized.toByteString())
        kotlinx.coroutines.delay(100L)
        assertNull(client.state.value.latestFrame)

        // Normal-sized frame on socketB still succeeds right after
        val normalFrame = byteArrayOf(0x01, 0x00, 0x00, 0x00, 0x07, 1, 2, 3)
        socketB.send(normalFrame.toByteString())
        val updated = withTimeout(5_000L) {
            client.state.first { it.latestFrame?.frameId == 7 }
        }
        assertEquals(7, updated.latestFrame?.frameId)
        client.close()
    }

    @Test
    fun browserStreamClient_rejectsCleartextWhenOptInDisabled() = runBlocking {
        val machine = MachineEntity(
            machineId = "machine-cleartext-blocked",
            displayName = "Unsafe Host",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "token",
            allowPrivateCleartext = false,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        val client = BrowserStreamClient(
            okHttpClient = okHttpClient,
            restClient = restClient,
            endpointSecurityValidator = validator,
        )
        client.connect(machine = machine, browserSessionId = "profile-default", interactive = true)
        assertTrue(client.state.value.connectionState is BrowserStreamConnectionState.Error)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun gatewaySessionEngine_enqueuesBrowserHandoffAndRespondsWithOutcome() = runBlocking {
        val receivedFrames = Channel<JsonObject>(Channel.UNLIMITED)
        val trackedSockets = CopyOnWriteArrayList<WebSocket>()
        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trackedSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                receivedFrames.trySend(frame)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["browser.handoff"]},"per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-1","profile_id":"research","authority_epoch":1,"capabilities":["browser_handoff_v1","browser_stream_v1"]}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"research","display_name":"Research","is_default":true}]}}""",
                    )
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_handoff_1","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val machineId = "machine-handoff"
        vault.saveSessionToken(machineId, "tok-handoff")
        db.machineDao().upsert(
            MachineEntity(
                machineId = machineId,
                displayName = "Handoff Host",
                baseUrl = "http://127.0.0.1:${server.port}",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "token",
                allowPrivateCleartext = true,
                activeProfileName = "research",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
        )

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator),
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = db.machineDao(),
            agentProfileDao = db.agentProfileDao(),
            scope = scope,
        )

        try {
            engine.connect(machineId)
            withTimeout(5_000L) {
                engine.connectionState.first { it is ConnectionStatus.Connected }
            }
            assertTrue(engine.hasServerCapability("browser_handoff_v1"))

            val serverSocket = trackedSockets.single()
            serverSocket.send(
                """{"jsonrpc":"2.0","id":"srq-browser-1","method":"browser.handoff","params":{"session_id":"sess-9","browser_session_id":"profile-research","profile":"research","reason":"SSO sign-in","origin":"https://sso.example.com"}}""",
            )

            val pending = withTimeout(5_000L) {
                engine.pendingServerRequests.first { list -> list.any { it.id == "srq-browser-1" } }
            }.first { it.id == "srq-browser-1" }
            assertTrue(pending.payload is ServerRequestPayload.BrowserHandoff)

            assertTrue(
                engine.respondServerRequest(
                    id = "srq-browser-1",
                    result = BrowserHandoffResult(outcome = BrowserHandoffResult.OUTCOME_COMPLETED),
                    serializer = BrowserHandoffResult.serializer(),
                ),
            )
            assertTrue(engine.pendingServerRequests.value.none { it.id == "srq-browser-1" })

            val responseFrame = withTimeout(5_000L) {
                while (true) {
                    val frame = receivedFrames.receive()
                    if (frame["id"]?.jsonPrimitive?.content == "srq-browser-1") {
                        return@withTimeout frame
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }
            assertEquals("completed", responseFrame["result"]?.jsonObject?.get("outcome")?.jsonPrimitive?.content)
        } finally {
            engine.disconnect()
        }
    }

    @Test
    fun browserStreamClient_rejectsTraversalOrMalformedSessionIds() = runBlocking {
        val machine = MachineEntity(
            machineId = "machine-bad-sid",
            displayName = "Browser Host",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "token",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        val factory = BrowserStreamClientFactory(
            okHttpClient = okHttpClient,
            restClient = restClient,
            endpointSecurityValidator = validator,
            credentialVault = vault,
        )

        for (badId in listOf(".", "..", "../etc", "foo/bar", "a?b=1", "a#frag")) {
            val client = factory.create()
            client.connect(machine = machine, browserSessionId = badId, interactive = false)
            assertTrue(
                "Expected error state for '$badId'",
                client.state.value.connectionState is BrowserStreamConnectionState.Error,
            )
            assertEquals(0, server.requestCount)
        }
    }
}
