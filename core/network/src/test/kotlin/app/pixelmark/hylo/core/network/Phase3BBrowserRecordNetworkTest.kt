package app.pixelmark.hylo.core.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.BrowserRecordingSynthesizeRequest
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
class Phase3BBrowserRecordNetworkTest {

    private lateinit var server: MockWebServer
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient

    @Before
    fun setUp() {
        ApplicationProvider.getApplicationContext<Context>()
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        vault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator { host ->
            listOf(InetAddress.getByName(host))
        }
        okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
    }

    @After
    fun tearDown() {
        okHttpClient.connectionPool.evictAll()
        runCatching { server.shutdown() }
    }

    @Test
    fun browserStreamClient_recordsSemanticStepsScrubsSecretsAndWipesOnClose() = runBlocking {
        val receivedFrames = Channel<String>(capacity = Channel.UNLIMITED)
        val serverSocket = Channel<WebSocket>(capacity = 1)

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                serverSocket.trySend(webSocket)
                webSocket.send(
                    """{"type":"meta","url":"https://app.example.com/login","is_secure":true,"record_supported":true,"recording_id":"rec_live_1","recording_active":true}""",
                )
                webSocket.send(
                    """{"type":"record_state","recording_id":"rec_live_1","enabled":true,"paused":false,"step_count":0,"redacted_count":0,"supported":true}""",
                )
                webSocket.send(
                    """{"type":"record_step","recording_id":"rec_live_1","step":{"step_index":1,"action":"fill","url_pattern":"https://app.example.com/login","role":"textbox","accessible_name":"Password","input_type":"password","autocomplete":"current-password","value_preview":"raw-password-leak"}}""",
                )
                webSocket.send(
                    """{"type":"record_step","recording_id":"rec_live_1","step":{"step_index":2,"action":"click","url_pattern":"https://app.example.com/login","role":"button","accessible_name":"Sign in"}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                receivedFrames.trySend(text)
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
                    .setBody("""{"ticket":"wst_rec_1","ttl_seconds":30}""")
                request.path?.startsWith("/api/browser/stream/") == true -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(listener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val machine = MachineEntity(
            machineId = "machine-rec-1",
            displayName = "Teach Lab",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "token",
            allowPrivateCleartext = true,
            activeProfileName = "ops",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        vault.saveSessionToken(machine.machineId, "tok-rec-1")

        val client = BrowserStreamClient(
            okHttpClient = okHttpClient,
            restClient = restClient,
            endpointSecurityValidator = validator,
            credentialVault = vault,
        )
        client.connect(
            machine = machine,
            browserSessionId = "bs_teach_1",
            interactive = true,
            startRecording = true,
        )

        val stateWithSteps = withTimeout(5_000L) {
            client.state.first { it.recordedSteps.size == 2 && it.recordingId == "rec_live_1" }
        }
        assertTrue(stateWithSteps.isRecording)
        assertFalse(stateWithSteps.isRecordingPaused)
        assertEquals(2, stateWithSteps.recordingStepCount)
        assertEquals(1, stateWithSteps.recordingRedactedCount)

        val scrubbedStep = stateWithSteps.recordedSteps[0]
        assertTrue(scrubbedStep.redacted)
        assertNull(scrubbedStep.valuePreview)
        assertEquals("{{vault:app.example.com}}", scrubbedStep.redactedPlaceholder)

        val msg1 = withTimeout(5_000L) { receivedFrames.receive() }
        val msg2 = withTimeout(5_000L) { receivedFrames.receive() }
        assertTrue(listOf(msg1, msg2).any { it.contains("\"type\":\"mode\"") })
        assertTrue(listOf(msg1, msg2).any { it.contains("\"type\":\"record\"") && it.contains("\"enabled\":true") })

        assertTrue(client.setRecording(enabled = true, paused = true))
        val pauseFrame = withTimeout(5_000L) { receivedFrames.receive() }
        assertTrue(pauseFrame.contains("\"paused\":true"))
        assertTrue(client.state.value.isRecordingPaused)

        client.close()
        assertTrue(client.state.value.recordedSteps.isEmpty())
        assertNull(client.state.value.recordingId)
        assertFalse(client.state.value.isRecording)
    }

    @Test
    fun restExtensions_createBrowserSessionSynthesizeAndRejectPathTraversal() = runBlocking {
        val paths = mutableListOf<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val methodPath = "${request.method} ${request.path.orEmpty()}"
                paths += methodPath
                return when (methodPath) {
                    "POST /api/browser/sessions?profile=ops" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"session_id":"bs_new_7","profile":"ops","url":"https://app.example.com"}""")
                    "POST /api/browser/recordings/rec_77/synthesize?profile=ops" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(
                            """{"recording_id":"rec_77","skill_name":"ops-export","skill_category":"browser","skill_markdown":"---\nname: ops-export\n---\n{{vault:app.example.com}}","suggested_routine_name":"Ops Export","suggested_schedule":"every 1 day","suggested_prompt":"Run ops-export"}""",
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val machine = MachineEntity(
            machineId = "machine-rec-2",
            displayName = "Teach Lab",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "token",
            allowPrivateCleartext = true,
            activeProfileName = "ops",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        vault.saveSessionToken(machine.machineId, "tok-rec-2")

        val created = restClient.createBrowserSession(
            machine = machine,
            profile = "ops",
            url = "https://app.example.com",
            goal = "Download report",
        )
        assertEquals("bs_new_7", created.sessionId)

        val synthesized = restClient.synthesizeBrowserRecording(
            machine = machine,
            recordingId = "rec_77",
            request = BrowserRecordingSynthesizeRequest(profile = "ops", goalHint = "Download report"),
            profile = "ops",
        )
        assertEquals("ops-export", synthesized.skillName)
        assertTrue(paths.contains("POST /api/browser/sessions?profile=ops"))
        assertTrue(paths.contains("POST /api/browser/recordings/rec_77/synthesize?profile=ops"))

        for (badId in listOf("../secret", "..", ".")) {
            try {
                restClient.synthesizeBrowserRecording(
                    machine = machine,
                    recordingId = badId,
                    request = BrowserRecordingSynthesizeRequest(),
                    profile = "ops",
                )
                fail("Expected invalid recordingId '$badId' to throw")
            } catch (expected: GatewayNetworkException) {
                assertTrue(expected.error is GatewayNetworkError.HttpStatus)
            }
        }
    }

    @Test
    fun restExtensions_fallBackToHyloBrowserPluginOn404WithoutProfileQueryParam() = runBlocking {
        val observedRequests = mutableListOf<Pair<String, String>>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val methodPath = "${request.method} ${request.path.orEmpty()}"
                val body = request.body.readUtf8()
                observedRequests += methodPath to body
                return when (methodPath) {
                    "GET /api/plugins/hylo-browser/sessions?target_profile=all" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"sessions":[{"session_id":"bs_plug_1","profile":"ops","url":"https://app.example.com"}]}""")
                    "POST /api/plugins/hylo-browser/sessions" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"session_id":"bs_plug_new","profile":"ops","url":"https://app.example.com"}""")
                    "POST /api/plugins/hylo-browser/sessions/bs_plug_new/close?target_profile=ops" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ok":true}""")
                    "POST /api/plugins/hylo-browser/recordings/rec_plug_1/synthesize" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(
                            """{"recording_id":"rec_plug_1","skill_name":"plugin-export","skill_category":"browser","skill_markdown":"---\nname: plugin-export\n---\n{{vault:app.example.com}}","suggested_routine_name":"Plugin Export","suggested_schedule":"every 1 day","suggested_prompt":"Run plugin-export"}""",
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val machine = MachineEntity(
            machineId = "machine-rec-plugin",
            displayName = "Plugin Lab",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "token",
            allowPrivateCleartext = true,
            activeProfileName = "ops",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        vault.saveSessionToken(machine.machineId, "tok-rec-plugin")

        val listed = restClient.listBrowserSessions(machine = machine, profile = "all")
        assertEquals("bs_plug_1", listed.sessions.single().sessionId)

        val created = restClient.createBrowserSession(
            machine = machine,
            profile = "ops",
            url = "https://app.example.com",
            goal = "Export CSV",
        )
        assertEquals("bs_plug_new", created.sessionId)

        val closed = restClient.closeBrowserSession(machine = machine, sessionId = "bs_plug_new", profile = "ops")
        assertTrue(closed.ok)

        val synth = restClient.synthesizeBrowserRecording(
            machine = machine,
            recordingId = "rec_plug_1",
            request = BrowserRecordingSynthesizeRequest(goalHint = "Export CSV"),
            profile = "ops",
        )
        assertEquals("plugin-export", synth.skillName)

        val pluginCalls = observedRequests.filter { it.first.contains("/api/plugins/hylo-browser/") }
        assertEquals(4, pluginCalls.size)
        pluginCalls.forEach { (methodPath, _) ->
            val queryParams = methodPath.substringAfter('?', "").split('&').filter { it.isNotEmpty() }
            assertFalse(
                "Plugin route must never send ?profile= query param: $methodPath",
                queryParams.any { it.startsWith("profile=") },
            )
        }
        val createCall = pluginCalls.first { it.first.startsWith("POST /api/plugins/hylo-browser/sessions") }
        assertTrue(createCall.second.contains("\"profile\":\"ops\""))
        val synthCall = pluginCalls.first { it.first.contains("/synthesize") }
        assertTrue(synthCall.second.contains("\"profile\":\"ops\""))
    }

    @Test
    fun browserStreamClient_fallsBackToHyloBrowserPluginWebSocketOn404() = runBlocking {
        val ticketCalls = AtomicInteger(0)
        val observedPluginPath = AtomicReference<String?>(null)
        val observedProtocolHeader = AtomicReference<String?>(null)
        val receivedFrames = Channel<String>(capacity = Channel.UNLIMITED)

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(
                    """{"type":"meta","url":"https://app.example.com/reports","is_secure":true,"record_supported":true,"recording_id":"rec_plug_ws","recording_active":true}""",
                )
                webSocket.send(
                    """{"type":"record_step","recording_id":"rec_plug_ws","step":{"step_index":1,"action":"fill","url_pattern":"https://app.example.com/login","role":"textbox","accessible_name":"Password","input_type":"password","value_preview":"raw-secret"}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                receivedFrames.trySend(text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/ws-ticket" -> {
                        val n = ticketCalls.incrementAndGet()
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"ticket":"wst_plug_$n","ttl_seconds":30}""")
                    }
                    path.startsWith("/api/browser/stream/") -> MockResponse().setResponseCode(404)
                    path.startsWith("/api/plugins/hylo-browser/stream/") -> {
                        observedPluginPath.set(path)
                        observedProtocolHeader.set(request.getHeader("Sec-WebSocket-Protocol"))
                        MockResponse()
                            .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                            .withWebSocketUpgrade(listener)
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val machine = MachineEntity(
            machineId = "machine-ws-plugin",
            displayName = "Plugin Stream Box",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "token",
            allowPrivateCleartext = true,
            activeProfileName = "ops",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        vault.saveSessionToken(machine.machineId, "tok-ws-plugin")

        val client = BrowserStreamClient(
            okHttpClient = okHttpClient,
            restClient = restClient,
            endpointSecurityValidator = validator,
            credentialVault = vault,
        )
        client.connect(
            machine = machine,
            browserSessionId = "bs_p1",
            interactive = true,
            startRecording = true,
            profile = "ops",
        )

        val stateWithStep = withTimeout(5_000L) {
            client.state.first {
                it.connectionState is BrowserStreamConnectionState.Connected &&
                    it.recordedSteps.size == 1
            }
        }

        assertEquals(2, ticketCalls.get())
        assertEquals("/api/plugins/hylo-browser/stream/bs_p1?target_profile=ops", observedPluginPath.get())
        assertTrue(observedProtocolHeader.get().orEmpty().contains("hermes-gateway-ticket.wst_plug_2"))
        assertTrue(stateWithStep.isRecording)
        assertTrue(stateWithStep.recordedSteps.single().redacted)
        assertNull(stateWithStep.recordedSteps.single().valuePreview)
        assertEquals("{{vault:app.example.com}}", stateWithStep.recordedSteps.single().redactedPlaceholder)

        val msg1 = withTimeout(5_000L) { receivedFrames.receive() }
        val msg2 = withTimeout(5_000L) { receivedFrames.receive() }
        assertTrue(listOf(msg1, msg2).any { it.contains("\"type\":\"mode\"") })
        assertTrue(listOf(msg1, msg2).any { it.contains("\"type\":\"record\"") && it.contains("\"enabled\":true") })

        client.close()
    }
}
