package app.pixelmark.hylo.core.network

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class Phase5PinnedBoardRestTest {

    private lateinit var server: MockWebServer
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var machine: MachineEntity

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        credentialVault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator()
        val okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
        )
        restClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = refreshCoordinator,
        )
        machine = MachineEntity(
            machineId = "machine-p5",
            displayName = "Hylo Lab",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = "coder",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        runBlocking {
            credentialVault.saveNativeTokens(
                machineId = machine.machineId,
                accessToken = "at_p5_1",
                refreshToken = "rt_p5_1",
                provider = "nous",
            )
        }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `putProfilePinnedBoard sends PUT payload and returns true on 200`() = runTest {
        val observed = CopyOnWriteArrayList<Triple<String, String?, String>>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                observed += Triple(
                    "${request.method} ${request.path.orEmpty()}",
                    request.getHeader("Authorization"),
                    request.body.readUtf8(),
                )
                return MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ok":true,"pinned_board_id":"7f3a09bc"}""")
            }
        }

        val pinResult = restClient.putProfilePinnedBoard(machine, "coder", "7f3a09bc")
        assertTrue(pinResult.isSuccess)
        assertEquals(true, pinResult.getOrNull())

        val unpinResult = restClient.putProfilePinnedBoard(machine, "coder", null)
        assertTrue(unpinResult.isSuccess)
        assertEquals(true, unpinResult.getOrNull())

        assertEquals(2, observed.size)
        assertEquals("PUT /api/profiles/coder/pinned-board", observed[0].first)
        assertEquals("Bearer at_p5_1", observed[0].second)
        assertEquals("""{"pinned_board_id":"7f3a09bc"}""", observed[0].third)
        assertEquals("""{"pinned_board_id":null}""", observed[1].third)
    }

    @Test
    fun `putProfilePinnedBoard degrades gracefully to Result success false on 404 405 501 and -32601`() = runTest {
        val responses = ArrayDeque(
            listOf(
                MockResponse().setResponseCode(404).setBody("""{"detail":"Not Found"}"""),
                MockResponse().setResponseCode(405).setBody("""{"detail":"Method Not Allowed"}"""),
                MockResponse().setResponseCode(501).setBody("""{"detail":"Not Implemented"}"""),
                MockResponse().setResponseCode(200).setBody(
                    """{"jsonrpc":"2.0","id":"1","error":{"code":-32601,"message":"Method not found"}}""",
                ),
            ),
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = responses.removeFirst()
        }

        repeat(4) {
            val result = restClient.putProfilePinnedBoard(machine, "coder", "7f3a09bc")
            assertTrue("Expected graceful Result.success(false) on unsupported gateway, got $result", result.isSuccess)
            assertEquals(false, result.getOrNull())
        }
    }

    @Test
    fun `putProfilePinnedBoard refreshes token on 401 and replays request`() = runTest {
        val refreshCount = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/profiles/coder/pinned-board" -> when (request.getHeader("Authorization")) {
                    "Bearer at_p5_1" -> MockResponse().setResponseCode(401).setBody("""{"detail":"Expired"}""")
                    "Bearer at_p5_2" -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                    else -> MockResponse().setResponseCode(401)
                }
                "/auth/native/refresh" -> {
                    refreshCount.incrementAndGet()
                    MockResponse().setResponseCode(200).setBody(
                        """{"access_token":"at_p5_2","refresh_token":"rt_p5_2","token_type":"Bearer","expires_at":1797500000.0,"provider":"nous","user_id":"jason"}""",
                    )
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val result = restClient.putProfilePinnedBoard(machine, "coder", "7f3a09bc")
        assertTrue(result.isSuccess)
        assertEquals(true, result.getOrNull())
        assertEquals(1, refreshCount.get())
        assertEquals("at_p5_2", credentialVault.getCredentials(machine.machineId)?.accessToken)
    }

    @Test
    fun `putProfilePinnedBoard refuses redirects and unopted cleartext`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(302).setHeader("Location", "https://evil.example/leak")
        }

        val redirectResult = restClient.putProfilePinnedBoard(machine, "coder", "7f3a09bc")
        assertTrue(redirectResult.isFailure)
        val redirectErr = (redirectResult.exceptionOrNull() as? GatewayNetworkException)?.error
        assertTrue("Expected RedirectRefused, got $redirectErr", redirectErr is GatewayNetworkError.RedirectRefused)

        val cleartextBlockedMachine = machine.copy(allowPrivateCleartext = false)
        val countBefore = server.requestCount
        val cleartextResult = restClient.putProfilePinnedBoard(cleartextBlockedMachine, "coder", "7f3a09bc")
        assertTrue(cleartextResult.isFailure)
        val cleartextErr = (cleartextResult.exceptionOrNull() as? GatewayNetworkException)?.error
        assertTrue(cleartextErr is GatewayNetworkError.EndpointRejected)
        assertEquals(
            EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN,
            (cleartextErr as GatewayNetworkError.EndpointRejected).reason,
        )
        assertEquals(countBefore, server.requestCount)
    }

    @Test
    fun `putProfilePinnedBoard fails on HTTP 200 ok false without -32601 and uses contentOrNull`() = runTest {
        val responses = ArrayDeque(
            listOf(
                MockResponse().setResponseCode(200).setBody("""{"ok":false,"detail":null}"""),
                MockResponse().setResponseCode(200).setBody("""{"ok":false,"detail":"invalid board id"}"""),
                MockResponse().setResponseCode(200).setBody("""{"ok":false,"detail":"unsupported"}"""),
            ),
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = responses.removeFirst()
        }

        val nullDetailResult = restClient.putProfilePinnedBoard(machine, "coder", "7f3a09bc")
        assertTrue("Expected Result.failure on HTTP 200 ok=false with null detail", nullDetailResult.isFailure)
        val nullDetailErr = (nullDetailResult.exceptionOrNull() as? GatewayNetworkException)?.error as? GatewayNetworkError.HttpStatus
        assertTrue(nullDetailErr != null && !nullDetailErr.detail.equals("null", ignoreCase = true))

        val errorDetailResult = restClient.putProfilePinnedBoard(machine, "coder", "7f3a09bc")
        assertTrue("Expected Result.failure on HTTP 200 ok=false with error detail", errorDetailResult.isFailure)
        val errorDetailErr = (errorDetailResult.exceptionOrNull() as? GatewayNetworkException)?.error as? GatewayNetworkError.HttpStatus
        assertTrue(errorDetailErr?.detail?.contains("invalid board id") == true)

        val unsupportedResult = restClient.putProfilePinnedBoard(machine, "coder", "7f3a09bc")
        assertTrue(unsupportedResult.isSuccess)
        assertEquals(false, unsupportedResult.getOrNull())
    }
}
