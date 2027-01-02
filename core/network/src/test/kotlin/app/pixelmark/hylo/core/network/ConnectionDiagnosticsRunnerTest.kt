package app.pixelmark.hylo.core.network

import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import app.pixelmark.hylo.core.security.EndpointSecurityException
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.core.security.MachineCredentials
import java.net.ConnectException
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConnectionDiagnosticsRunnerTest {

    private lateinit var server: MockWebServer
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var refreshCoordinator: TokenRefreshCoordinator
    private lateinit var restClient: HermesGatewayRestClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        credentialVault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator()
        okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        refreshCoordinator = TokenRefreshCoordinator(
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
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun baseUrl(): String = "http://127.0.0.1:${server.port}"

    private fun sampleMachine(
        baseUrl: String = baseUrl(),
        allowPrivateCleartext: Boolean = true,
    ): MachineEntity = MachineEntity(
        machineId = "machine-diag-1",
        displayName = "prod-hermes.internal",
        baseUrl = baseUrl,
        authKind = AuthKind.SESSION_TOKEN,
        authProviderName = "session",
        allowPrivateCleartext = allowPrivateCleartext,
        createdAtEpochMs = 1_700_000_000_000L,
    )

    private suspend fun seedCredentials(
        machineId: String = "machine-diag-1",
        accessToken: String = "super-secret-bearer-token-999",
        refreshToken: String = "super-secret-refresh-token-888",
        customHeaders: Map<String, String> = mapOf("X-Proxy-Secret" to "top-secret-header-value-777"),
    ) {
        credentialVault.saveCredentials(
            machineId = machineId,
            credentials = MachineCredentials(
                accessToken = accessToken,
                refreshToken = refreshToken,
                customHeaders = customHeaders,
            ),
        )
    }

    private fun createRunner(
        stage3TimeoutMs: Long = ConnectionDiagnosticsRunner.DEFAULT_STAGE3_TIMEOUT_MS,
        customOkHttpClient: OkHttpClient = okHttpClient,
        customValidator: EndpointSecurityValidator = validator,
        customRestClient: HermesGatewayRestClient = restClient,
        webSocketFactory: WebSocket.Factory? = null,
    ): ConnectionDiagnosticsRunner {
        val fakeElapsed = AtomicLong(100L)
        return ConnectionDiagnosticsRunner(
            okHttpClient = customOkHttpClient,
            restClient = customRestClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = customValidator,
            webSocketFactory = webSocketFactory,
            stage3TimeoutMs = stage3TimeoutMs,
            clockEpochMs = { 1_735_689_600_000L },
            elapsedRealtimeMs = { fakeElapsed.addAndGet(25L) },
        )
    }

    private fun statusOkResponse(version: String = "0.9.4"): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(
            """
            {
              "version": "$version",
              "gateway_running": true,
              "gateway_state": "ready",
              "auth_required": true
            }
            """.trimIndent(),
        )

    private fun authMeOkResponse(): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(
            """
            {
              "user_id": "u-123",
              "email": "ops@example.com",
              "display_name": "Ops User",
              "provider": "nous"
            }
            """.trimIndent(),
        )

    private fun wsTicketOkResponse(ticket: String = "secret-ws-ticket-xyz-123"): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody("""{"ticket":"$ticket","ttl_seconds":30}""")

    @Test
    fun allThreeStagesPass_sendsCustomHeadersAndSubprotocol_closesCleanly_andRedactsSummary() = runTest {
        seedCredentials()
        val observedCustomHeaders = CopyOnWriteArrayList<String>()
        val observedWsSubprotocol = CopyOnWriteArrayList<String>()
        val serverCloseLatch = CountDownLatch(1)
        val serverCloseCode = AtomicInteger(-1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                request.getHeader("X-Proxy-Secret")?.let { observedCustomHeaders.add(it) }
                return when (request.path) {
                    "/api/status" -> statusOkResponse("0.9.4")
                    "/api/auth/me" -> authMeOkResponse()
                    "/api/auth/ws-ticket" -> wsTicketOkResponse("secret-ws-ticket-xyz-123")
                    "/api/ws" -> {
                        request.getHeader("Sec-WebSocket-Protocol")?.let { observedWsSubprotocol.add(it) }
                        MockResponse().withWebSocketUpgrade(
                            object : WebSocketListener() {
                                override fun onOpen(webSocket: WebSocket, response: Response) {
                                    webSocket.send(
                                        """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true,"session_authority":true}}}""",
                                    )
                                }

                                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                                    serverCloseCode.set(code)
                                    webSocket.close(code, reason)
                                    serverCloseLatch.countDown()
                                }
                            },
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val runner = createRunner()
        val emissions = runner.diagnose(sampleMachine()).toList()
        val finalReport = emissions.last()

        assertTrue("Expected intermediate emissions showing stage progression", emissions.size >= 4)
        assertFalse(finalReport.isRunning)
        assertTrue(finalReport.allPassed)
        assertFalse(finalReport.hasFailure)

        assertEquals(DiagnosticStageStatus.PASSED, finalReport.stages[0].status)
        assertEquals("Hermes v0.9.4", finalReport.stages[0].detail)
        assertNotNull(finalReport.stages[0].elapsedMs)

        assertEquals(DiagnosticStageStatus.PASSED, finalReport.stages[1].status)
        assertEquals("Authenticated (nous)", finalReport.stages[1].detail)
        assertNotNull(finalReport.stages[1].elapsedMs)

        assertEquals(DiagnosticStageStatus.PASSED, finalReport.stages[2].status)
        assertEquals("gateway.ready received", finalReport.stages[2].detail)
        assertNotNull(finalReport.stages[2].elapsedMs)

        // Verify saved custom headers were sent on all stages and Sec-WebSocket-Protocol carried ticket
        assertTrue(observedCustomHeaders.size >= 4)
        assertTrue(observedCustomHeaders.all { it == "top-secret-header-value-777" })
        assertEquals(1, observedWsSubprotocol.size)
        assertEquals(
            app.pixelmark.hylo.core.protocol.buildSubprotocolHeaderValue("secret-ws-ticket-xyz-123"),
            observedWsSubprotocol.first(),
        )

        // Verify isolated probe socket closed cleanly after gateway.ready
        assertTrue("Probe socket should close cleanly", serverCloseLatch.await(3, TimeUnit.SECONDS))
        assertEquals(1000, serverCloseCode.get())

        // Verify secret-redacted summary strips all credentials, tickets, and custom header values
        val summary = finalReport.toRedactedSummary()
        assertTrue(summary.contains("prod-hermes.internal"))
        assertTrue(summary.contains("1. Reachability & TLS: Passed"))
        assertTrue(summary.contains("2. Sign-in & Headers: Passed"))
        assertTrue(summary.contains("3. Live WebSocket Stream: Passed"))
        assertFalse(summary.contains("super-secret-bearer-token-999"))
        assertFalse(summary.contains("super-secret-refresh-token-888"))
        assertFalse(summary.contains("secret-ws-ticket-xyz-123"))
        assertFalse(summary.contains("top-secret-header-value-777"))
    }

    @Test
    fun stage1_endpointRejectedCleartext_skipsStage2AndStage3() = runTest {
        val runner = createRunner()
        val report = runner.run(sampleMachine(allowPrivateCleartext = false))

        assertEquals(DiagnosticStageStatus.FAILED, report.stages[0].status)
        assertEquals(DiagnosticFailureCategory.ENDPOINT_REJECTED, report.stages[0].failureCategory)
        assertNotNull(report.stages[0].remediation)
        assertEquals(DiagnosticStageStatus.SKIPPED, report.stages[1].status)
        assertEquals(DiagnosticStageStatus.SKIPPED, report.stages[2].status)
    }

    @Test
    fun stage1_redirectRefused_skipsSubsequentStages() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse()
                .setResponseCode(302)
                .setHeader("Location", "https://sso.example.com/login")
        }

        val report = createRunner().run(sampleMachine())

        assertEquals(DiagnosticStageStatus.FAILED, report.stages[0].status)
        assertEquals(DiagnosticFailureCategory.REDIRECT_REFUSED, report.stages[0].failureCategory)
        assertEquals(302, report.stages[0].httpStatusCode)
        assertEquals("HTTP 302", report.stages[0].statusBadge)
        assertEquals(DiagnosticStageStatus.SKIPPED, report.stages[1].status)
        assertEquals(DiagnosticStageStatus.SKIPPED, report.stages[2].status)
    }

    @Test
    fun stage1_proxy5xx_classifiesProxy5xxAndSkipsSubsequentStages() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(502).setBody("Bad Gateway")
        }

        val report = createRunner().run(sampleMachine())

        assertEquals(DiagnosticStageStatus.FAILED, report.stages[0].status)
        assertEquals(DiagnosticFailureCategory.PROXY_5XX, report.stages[0].failureCategory)
        assertEquals(502, report.stages[0].httpStatusCode)
        assertEquals("HTTP 502", report.stages[0].statusBadge)
        assertEquals(DiagnosticStageStatus.SKIPPED, report.stages[1].status)
        assertEquals(DiagnosticStageStatus.SKIPPED, report.stages[2].status)
    }

    @Test
    fun stage1_typedErrorMappings_coverDnsTlsTimeoutUnreachableAndEndpointRejected() {
        val dns = ConnectionDiagnosticsRunner.mapStage1Failure(
            UnknownHostException("missing.internal"),
            "https://missing.internal",
            15L,
        )
        assertEquals(DiagnosticFailureCategory.DNS_FAILURE, dns.failureCategory)

        val dnsFromValidator = ConnectionDiagnosticsRunner.mapStage1Failure(
            EndpointSecurityException(EndpointRejectionReason.DNS_RESOLUTION_FAILED, "DNS failed"),
            "https://missing.internal",
            15L,
        )
        assertEquals(DiagnosticFailureCategory.DNS_FAILURE, dnsFromValidator.failureCategory)

        val tls = ConnectionDiagnosticsRunner.mapStage1Failure(
            SSLHandshakeException("cert expired"),
            "https://hermes.example.com",
            22L,
        )
        assertEquals(DiagnosticFailureCategory.TLS_FAILURE, tls.failureCategory)

        val timeout = ConnectionDiagnosticsRunner.mapStage1Failure(
            SocketTimeoutException("read timed out"),
            "https://hermes.example.com",
            2000L,
        )
        assertEquals(DiagnosticFailureCategory.TIMEOUT, timeout.failureCategory)

        val unreachable = ConnectionDiagnosticsRunner.mapStage1Failure(
            ConnectException("Connection refused"),
            "https://hermes.example.com",
            12L,
        )
        assertEquals(DiagnosticFailureCategory.UNREACHABLE, unreachable.failureCategory)

        val rejected = ConnectionDiagnosticsRunner.mapStage1Failure(
            EndpointSecurityException(EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN, "blocked"),
            "http://public.example.com",
            1L,
        )
        assertEquals(DiagnosticFailureCategory.ENDPOINT_REJECTED, rejected.failureCategory)
    }

    @Test
    fun stage2_sessionExpiredOn401_suggestsReauthAndSkipsStage3() = runTest {
        seedCredentials(refreshToken = "")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> statusOkResponse()
                "/api/auth/me" -> MockResponse().setResponseCode(401).setBody("""{"detail":"expired"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }

        val report = createRunner().run(sampleMachine())

        assertEquals(DiagnosticStageStatus.PASSED, report.stages[0].status)
        assertEquals(DiagnosticStageStatus.FAILED, report.stages[1].status)
        assertEquals(DiagnosticFailureCategory.SESSION_EXPIRED, report.stages[1].failureCategory)
        assertEquals(401, report.stages[1].httpStatusCode)
        assertTrue(report.stages[1].suggestsReauth)
        assertEquals(DiagnosticStageStatus.SKIPPED, report.stages[2].status)
    }

    @Test
    fun stage2_http403_429_andLoginRedirect_classifyCorrectly() = runTest {
        seedCredentials()

        // HTTP 403
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> statusOkResponse()
                "/api/auth/me" -> MockResponse().setResponseCode(403).setBody("""{"detail":"forbidden"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val forbiddenReport = createRunner().run(sampleMachine())
        assertEquals(DiagnosticFailureCategory.AUTH_FORBIDDEN, forbiddenReport.stages[1].failureCategory)
        assertEquals("HTTP 403", forbiddenReport.stages[1].statusBadge)
        assertEquals(DiagnosticStageStatus.SKIPPED, forbiddenReport.stages[2].status)

        // HTTP 429
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> statusOkResponse()
                "/api/auth/me" -> MockResponse().setResponseCode(429).setBody("""{"detail":"rate limited"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val rateLimitedReport = createRunner().run(sampleMachine())
        assertEquals(DiagnosticFailureCategory.RATE_LIMITED, rateLimitedReport.stages[1].failureCategory)
        assertEquals("HTTP 429", rateLimitedReport.stages[1].statusBadge)
        assertEquals(DiagnosticStageStatus.SKIPPED, rateLimitedReport.stages[2].status)

        // Login redirect (302)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> statusOkResponse()
                "/api/auth/me" -> MockResponse().setResponseCode(302).setHeader("Location", "/login")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val redirectReport = createRunner().run(sampleMachine())
        assertEquals(DiagnosticFailureCategory.LOGIN_REDIRECT, redirectReport.stages[1].failureCategory)
        assertEquals("HTTP 302", redirectReport.stages[1].statusBadge)
        assertEquals(DiagnosticStageStatus.SKIPPED, redirectReport.stages[2].status)

        // Direct HTTP 401 mapping check
        val direct401 = ConnectionDiagnosticsRunner.mapStage2Failure(
            GatewayNetworkException(GatewayNetworkError.HttpStatus(401, "Unauthorized")),
            "hermes.example.com",
            30L,
        )
        assertEquals(DiagnosticFailureCategory.AUTH_UNAUTHORIZED, direct401.failureCategory)
        assertTrue(direct401.suggestsReauth)
    }

    @Test
    fun stage3_upgradeRejected404_426_502_classifiesWsUpgradeRejected() = runTest {
        seedCredentials()

        for (statusCode in listOf(404, 426, 502)) {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                    "/api/status" -> statusOkResponse()
                    "/api/auth/me" -> authMeOkResponse()
                    "/api/auth/ws-ticket" -> wsTicketOkResponse()
                    "/api/ws" -> MockResponse().setResponseCode(statusCode).setBody("upgrade rejected")
                    else -> MockResponse().setResponseCode(404)
                }
            }

            val report = createRunner().run(sampleMachine())
            assertEquals(DiagnosticStageStatus.PASSED, report.stages[0].status)
            assertEquals(DiagnosticStageStatus.PASSED, report.stages[1].status)
            assertEquals(DiagnosticStageStatus.FAILED, report.stages[2].status)
            assertEquals(
                "Expected WS_UPGRADE_REJECTED for HTTP $statusCode",
                DiagnosticFailureCategory.WS_UPGRADE_REJECTED,
                report.stages[2].failureCategory,
            )
            assertEquals(statusCode, report.stages[2].httpStatusCode)
            assertEquals("HTTP $statusCode", report.stages[2].statusBadge)
            assertTrue(report.stages[2].remediation!!.contains("/api/ws"))
        }
    }

    @Test
    fun stage3_closeCodes4401And4403_classifyAuthRejectedAndForbidden() = runTest {
        seedCredentials()

        // Close code 4401
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> statusOkResponse()
                "/api/auth/me" -> authMeOkResponse()
                "/api/auth/ws-ticket" -> wsTicketOkResponse()
                "/api/ws" -> MockResponse().withWebSocketUpgrade(
                    object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            webSocket.close(4401, "invalid ticket")
                        }
                    },
                )
                else -> MockResponse().setResponseCode(404)
            }
        }
        val report4401 = createRunner().run(sampleMachine())
        assertEquals(DiagnosticStageStatus.FAILED, report4401.stages[2].status)
        assertEquals(DiagnosticFailureCategory.WS_AUTH_REJECTED, report4401.stages[2].failureCategory)
        assertEquals(4401, report4401.stages[2].wsCloseCode)
        assertEquals("WS 4401", report4401.stages[2].statusBadge)
        assertTrue(report4401.stages[2].suggestsReauth)

        // Close code 4403
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> statusOkResponse()
                "/api/auth/me" -> authMeOkResponse()
                "/api/auth/ws-ticket" -> wsTicketOkResponse()
                "/api/ws" -> MockResponse().withWebSocketUpgrade(
                    object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            webSocket.close(4403, "origin rejected")
                        }
                    },
                )
                else -> MockResponse().setResponseCode(404)
            }
        }
        val report4403 = createRunner().run(sampleMachine())
        assertEquals(DiagnosticStageStatus.FAILED, report4403.stages[2].status)
        assertEquals(DiagnosticFailureCategory.WS_FORBIDDEN, report4403.stages[2].failureCategory)
        assertEquals(4403, report4403.stages[2].wsCloseCode)
        assertEquals("WS 4403", report4403.stages[2].statusBadge)
        assertFalse(report4403.stages[2].suggestsReauth)
    }

    @Test
    fun stage3_stalledSocketWithoutGatewayReady_timesOutAndClosesProbeSocket() = runTest {
        seedCredentials()
        val closeOrCancelLatch = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> statusOkResponse()
                "/api/auth/me" -> authMeOkResponse()
                "/api/auth/ws-ticket" -> wsTicketOkResponse()
                "/api/ws" -> MockResponse().withWebSocketUpgrade(
                    object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            // Intentionally never send gateway.ready
                        }

                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            webSocket.close(code, reason)
                            closeOrCancelLatch.countDown()
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            closeOrCancelLatch.countDown()
                        }
                    },
                )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val runner = createRunner(stage3TimeoutMs = 300L)
        val report = runner.run(sampleMachine())

        assertEquals(DiagnosticStageStatus.PASSED, report.stages[0].status)
        assertEquals(DiagnosticStageStatus.PASSED, report.stages[1].status)
        assertEquals(DiagnosticStageStatus.FAILED, report.stages[2].status)
        assertEquals(DiagnosticFailureCategory.TIMEOUT, report.stages[2].failureCategory)
        assertEquals("Timeout", report.stages[2].statusBadge)
        assertTrue("Stalled probe socket should be closed on timeout", closeOrCancelLatch.await(3, TimeUnit.SECONDS))
    }
}
