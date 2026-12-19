package app.pixelmark.hylo.core.network

import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.di.NetworkModule
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import app.pixelmark.hylo.core.security.EndpointSecurityException
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class HermesGatewayRestClientTest {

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

    @Test
    fun preAuthProbe_parsesStatusAndInteractiveOrSessionTokenProviders() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "version": "0.9.4",
                          "release_date": "2026-12-14",
                          "gateway_running": true,
                          "gateway_state": "ready",
                          "auth_required": true,
                          "auth_providers": ["nous", "basic"],
                          "install_id": "inst-aurora-01"
                        }
                        """.trimIndent(),
                    )
                "/api/auth/providers" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "providers": [
                            {"name": "nous", "display_name": "Nous Account", "supports_password": false},
                            {"name": "basic", "display_name": "Gateway Password", "supports_password": true}
                          ]
                        }
                        """.trimIndent(),
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val probe = restClient.probeHost(
            baseUrl = "${baseUrl()}///",
            allowPrivateCleartext = true,
        )

        assertEquals(baseUrl(), probe.normalizedBaseUrl)
        assertEquals("0.9.4", probe.status.version)
        assertTrue(probe.status.gatewayRunning)
        assertTrue(probe.status.authRequired)
        assertEquals(2, probe.providers.size)
        assertEquals("nous", probe.providers[0].name)
        assertEquals(false, probe.providers[0].supportsPassword)
        assertEquals("basic", probe.providers[1].name)
        assertEquals(true, probe.providers[1].supportsPassword)

        // Verify empty providers list for Deployment Session Token mode (D7 / D9)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/providers" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"providers": []}""")
                else -> MockResponse().setResponseCode(404)
            }
        }

        val tokenModeProviders = restClient.listAuthProviders(
            baseUrl = baseUrl(),
            allowPrivateCleartext = true,
        )
        assertTrue(tokenModeProviders.providers.isEmpty())
    }

    @Test
    fun preFlightValidator_rejectsCleartextWithoutOptInAndPublicCleartextBeforeOpeningSocket() = runTest {
        try {
            restClient.probeStatus(
                baseUrl = baseUrl(),
                allowPrivateCleartext = false,
            )
            fail("Expected cleartext rejection without opt-in")
        } catch (expected: GatewayNetworkException) {
            val err = expected.error
            assertTrue("Expected EndpointRejected, got $err", err is GatewayNetworkError.EndpointRejected)
            assertEquals(
                EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN,
                (err as GatewayNetworkError.EndpointRejected).reason,
            )
        }
        assertEquals("No HTTP socket may open on pre-flight rejection", 0, server.requestCount)

        val publicValidator = EndpointSecurityValidator {
            listOf(InetAddress.getByAddress(byteArrayOf(203.toByte(), 0, 113, 42)))
        }
        val publicClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = publicValidator,
            tokenRefreshCoordinator = refreshCoordinator,
        )

        try {
            publicClient.probeStatus(
                baseUrl = "http://public.example.com:9120",
                allowPrivateCleartext = true,
            )
            fail("Expected public IP cleartext rejection")
        } catch (expected: GatewayNetworkException) {
            val err = expected.error
            assertTrue("Expected EndpointRejected, got $err", err is GatewayNetworkError.EndpointRejected)
            assertEquals(
                EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN,
                (err as GatewayNetworkError.EndpointRejected).reason,
            )
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun authenticatedRedirect_isRefusedWithoutFollowingOrLeakingBearerHeader() = runTest {
        val machineId = "machine-redirect-guard"
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = "at_top_secret_bearer_token",
            refreshToken = "rt_top_secret",
            provider = "nous",
        )

        val observedRequests = CopyOnWriteArrayList<RecordedRequest>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                observedRequests.add(request)
                return when (request.path) {
                    "/api/profiles" -> MockResponse()
                        .setResponseCode(302)
                        .setHeader("Location", "${baseUrl()}/redirected-sink")
                    "/redirected-sink" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"profiles": []}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        try {
            restClient.listProfiles(
                machineId = machineId,
                baseUrl = baseUrl(),
                allowPrivateCleartext = true,
            )
            fail("Expected HTTP 302 redirect on authenticated endpoint to be refused")
        } catch (expected: GatewayNetworkException) {
            val err = expected.error
            assertTrue("Expected RedirectRefused, got $err", err is GatewayNetworkError.RedirectRefused)
            assertEquals(302, (err as GatewayNetworkError.RedirectRefused).statusCode)
        }

        assertEquals("OkHttp must never follow redirect on authenticated endpoint", 1, observedRequests.size)
        assertEquals("/api/profiles", observedRequests.single().path)
    }

    @Test
    fun concurrent401Calls_coalesceIntoSingleflightRefresh_rotateVaultAndReplayBothCallers() = runBlocking {
        val machineId = "machine-singleflight"
        credentialVault.saveCustomHeaders(
            machineId = machineId,
            customHeaders = mapOf("CF-Access-Client-Id" to "cf-client-123"),
        )
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = "at_expired_v1",
            refreshToken = "rt_valid_v1",
            expiresAtEpochSeconds = 1_700_000_000L,
            provider = "nous",
            userId = "user-1",
        )

        val simultaneous401Barrier = CountDownLatch(2)
        val refreshCalls = AtomicInteger(0)
        val refreshRequestBodies = CopyOnWriteArrayList<String>()
        val refreshCustomHeaderValues = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val authHeader = request.getHeader("Authorization")
                return when (request.path) {
                    "/api/profiles" -> {
                        if (authHeader == "Bearer at_expired_v1") {
                            simultaneous401Barrier.countDown()
                            simultaneous401Barrier.await(2, TimeUnit.SECONDS)
                            MockResponse()
                                .setResponseCode(401)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"detail":"Token expired"}""")
                        } else if (authHeader == "Bearer at_rotated_v2") {
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody(
                                    """
                                    {
                                      "profiles": [
                                        {"name": "default", "display_name": "Hermes", "is_default": true}
                                      ]
                                    }
                                    """.trimIndent(),
                                )
                        } else {
                            MockResponse().setResponseCode(401)
                        }
                    }
                    "/api/auth/ws-ticket" -> {
                        if (authHeader == "Bearer at_expired_v1") {
                            simultaneous401Barrier.countDown()
                            simultaneous401Barrier.await(2, TimeUnit.SECONDS)
                            MockResponse()
                                .setResponseCode(401)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"detail":"Token expired"}""")
                        } else if (authHeader == "Bearer at_rotated_v2") {
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"ticket": "wst_fresh_99", "ttl_seconds": 30}""")
                        } else {
                            MockResponse().setResponseCode(401)
                        }
                    }
                    "/auth/native/refresh" -> {
                        refreshCalls.incrementAndGet()
                        refreshRequestBodies.add(request.body.readUtf8())
                        refreshCustomHeaderValues.add(request.getHeader("CF-Access-Client-Id").orEmpty())
                        // Realistic network RTT window so concurrent callers overlap deterministically
                        Thread.sleep(75)
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """
                                {
                                  "access_token": "at_rotated_v2",
                                  "refresh_token": "rt_rotated_v2",
                                  "token_type": "Bearer",
                                  "expires_at": 1797300000.0,
                                  "provider": "nous",
                                  "user_id": "user-1"
                                }
                                """.trimIndent(),
                            )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val profilesDeferred = async(Dispatchers.IO) {
            restClient.listProfiles(
                machineId = machineId,
                baseUrl = baseUrl(),
                allowPrivateCleartext = true,
            )
        }
        val ticketDeferred = async(Dispatchers.IO) {
            restClient.mintWsTicket(
                machineId = machineId,
                baseUrl = baseUrl(),
                allowPrivateCleartext = true,
            )
        }

        val profilesResult = profilesDeferred.await()
        val ticketResult = ticketDeferred.await()

        assertEquals("Concurrent 401s must coalesce into exactly 1 refresh call", 1, refreshCalls.get())
        assertEquals(1, profilesResult.profiles.size)
        assertEquals("default", profilesResult.profiles.single().name)
        assertEquals("wst_fresh_99", ticketResult.ticket)
        assertEquals("cf-client-123", refreshCustomHeaderValues.single())
        assertTrue(refreshRequestBodies.single().contains("\"refresh_token\":\"rt_valid_v1\""))
        assertTrue(refreshRequestBodies.single().contains("\"provider\":\"nous\""))

        val rotatedVault = credentialVault.getCredentials(machineId)
        assertNotNull(rotatedVault)
        assertEquals("at_rotated_v2", rotatedVault?.accessToken)
        assertEquals("rt_rotated_v2", rotatedVault?.refreshToken)
        assertEquals(1_797_300_000L, rotatedVault?.expiresAtEpochSeconds)
        assertEquals("cf-client-123", rotatedVault?.customHeaders?.get("CF-Access-Client-Id"))
    }

    @Test
    fun refresh401SessionExpired_clearsAuthTokensPreservesCustomHeadersAndEmitsOutcome() = runTest {
        val machineId = "machine-expired"
        credentialVault.saveCustomHeaders(
            machineId = machineId,
            customHeaders = mapOf("CF-Access-Client-Id" to "cf-keep"),
        )
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = "at_stale",
            refreshToken = "rt_revoked",
            provider = "nous",
        )

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/me" -> MockResponse()
                    .setResponseCode(401)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"detail":"Unauthorized"}""")
                "/auth/native/refresh" -> MockResponse()
                    .setResponseCode(401)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "error": "session_expired",
                          "detail": "Refresh token expired or invalid; start a new sign-in."
                        }
                        """.trimIndent(),
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }

        refreshCoordinator.sessionExpiredEvents.test {
            try {
                restClient.fetchAuthMe(
                    machineId = machineId,
                    baseUrl = baseUrl(),
                    allowPrivateCleartext = true,
                )
                fail("Expected SessionExpired exception")
            } catch (expected: GatewayNetworkException) {
                assertTrue(
                    "Expected GatewayNetworkError.SessionExpired, got ${expected.error}",
                    expected.error is GatewayNetworkError.SessionExpired,
                )
            }

            val expiredEvent = awaitItem()
            assertEquals(machineId, expiredEvent.machineId)
            assertTrue(expiredEvent.detail.contains("Refresh token expired"))
            cancelAndIgnoreRemainingEvents()
        }

        val remainingCreds = credentialVault.getCredentials(machineId)
        assertNotNull("Custom proxy headers must survive auth token clear", remainingCreds)
        assertNull(remainingCreds?.accessToken)
        assertNull(remainingCreds?.refreshToken)
        assertNull(remainingCreds?.bearerToken)
        assertEquals("cf-keep", remainingCreds?.customHeaders?.get("CF-Access-Client-Id"))
    }

    @Test
    fun refresh503TransientOutage_preservesTokensInCredentialVault() = runTest {
        val machineId = "machine-idp-503"
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = "at_before_503",
            refreshToken = "rt_preserve_me",
            provider = "nous",
        )

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/auth/native/refresh" -> MockResponse()
                    .setResponseCode(503)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"detail":"Auth provider 'nous' unreachable"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }

        val outcome = refreshCoordinator.refresh(
            machineId = machineId,
            baseUrl = baseUrl(),
            allowPrivateCleartext = true,
            failedAccessToken = "at_before_503",
        )

        assertTrue("Expected TransientFailure on 503, got $outcome", outcome is AuthRefreshOutcome.TransientFailure)
        val transient = outcome as AuthRefreshOutcome.TransientFailure
        assertTrue(transient.error is GatewayNetworkError.HttpStatus)
        assertEquals(503, (transient.error as GatewayNetworkError.HttpStatus).statusCode)

        val preserved = credentialVault.getCredentials(machineId)
        assertEquals("at_before_503", preserved?.accessToken)
        assertEquals("rt_preserve_me", preserved?.refreshToken)
    }

    @Test
    fun redeemNativeCode_andVerifySessionTokenPurgesCandidateOnNon200() = runTest {
        val machineId = "machine-session-tok"
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/auth/native/token" -> {
                    val body = request.body.readUtf8()
                    if (body.contains("\"code\":\"gw_code_1\"") && body.contains("\"code_verifier\":\"ver_123\"")) {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """
                                {
                                  "access_token": "at_pkce_1",
                                  "refresh_token": "rt_pkce_1",
                                  "token_type": "Bearer",
                                  "expires_at": 1797299999.0,
                                  "provider": "self-hosted",
                                  "user_id": "u-oidc"
                                }
                                """.trimIndent(),
                            )
                    } else {
                        MockResponse().setResponseCode(400)
                    }
                }
                "/api/auth/me" -> {
                    if (request.getHeader("Authorization") == "Bearer valid_deploy_tok") {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """
                                {
                                  "user_id": "local",
                                  "display_name": "Local",
                                  "provider": "session-token",
                                  "expires_at": 0
                                }
                                """.trimIndent(),
                            )
                    } else {
                        MockResponse()
                            .setResponseCode(401)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"detail":"Unauthorized"}""")
                    }
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val redeemed = restClient.redeemNativeCode(
            baseUrl = baseUrl(),
            allowPrivateCleartext = true,
            code = "gw_code_1",
            codeVerifier = "ver_123",
        )
        assertEquals("at_pkce_1", redeemed.accessToken)
        assertEquals("rt_pkce_1", redeemed.refreshToken)
        assertEquals("self-hosted", redeemed.provider)

        // D9: Non-200 on candidate Deployment Session Token purges it immediately
        try {
            restClient.verifySessionToken(
                machineId = machineId,
                baseUrl = baseUrl(),
                allowPrivateCleartext = true,
                sessionToken = "bad_deploy_tok",
            )
            fail("Expected invalid session token to fail verification")
        } catch (_: GatewayNetworkException) {
            // expected
        }
        assertNull("Invalid candidate session token must be purged immediately", credentialVault.getCredentials(machineId))

        // Valid Deployment Session Token remains stored in vault
        val authMe = restClient.verifySessionToken(
            machineId = machineId,
            baseUrl = baseUrl(),
            allowPrivateCleartext = true,
            sessionToken = "valid_deploy_tok",
        )
        assertEquals("local", authMe.userId)
        assertEquals("valid_deploy_tok", credentialVault.getCredentials(machineId)?.sessionToken)

        // Failed re-auth attempt MUST NOT wipe pre-existing valid credentials in vault
        try {
            restClient.verifySessionToken(
                machineId = machineId,
                baseUrl = baseUrl(),
                allowPrivateCleartext = true,
                sessionToken = "bad_reauth_tok",
            )
            fail("Expected invalid re-auth session token to fail verification")
        } catch (_: GatewayNetworkException) {
            // expected
        }
        assertEquals(
            "Existing valid session token must be preserved on failed re-auth",
            "valid_deploy_tok",
            credentialVault.getCredentials(machineId)?.sessionToken,
        )
    }

    @Test
    fun sharedOkHttpAndCleartextDns_blocksDnsRebindingToPublicIpAndUnoptedCleartextAtConnectTime() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"version":"0.9.4","gateway_running":true,"gateway_state":"ready"}""")
        }

        // 1. Direct CleartextEnforcingDns lookup outside an interceptor chain fails closed
        //    even if hostname resolves to a private IP or public IP (CLEARTEXT_NOT_OPTED_IN)
        val uncontextualizedDns = CleartextEnforcingDns(
            EndpointSecurityValidator { host ->
                when (host) {
                    "private.example.test" -> listOf(
                        InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 10)),
                    )
                    else -> listOf(InetAddress.getByAddress(byteArrayOf(203.toByte(), 0, 113, 42)))
                }
            },
        )
        for (targetHost in listOf("rebind.example.test", "private.example.test")) {
            try {
                uncontextualizedDns.lookup(targetHost)
                fail("Expected CleartextEnforcingDns to fail closed for $targetHost without interceptor context")
            } catch (expected: UnknownHostException) {
                val cause = expected.cause as? EndpointSecurityException
                assertNotNull("Expected EndpointSecurityException cause for $targetHost", cause)
                assertEquals(EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN, cause?.reason)
            }
        }

        // 2. DNS-rebinding TOCTOU: lookup #1 (pre-flight) resolves private LAN IP 192.168.1.10,
        //    lookup #2 (OkHttp connect-time Dns) flips to public IP 203.0.113.42 -> MUST fail closed!
        val lookupCallCount = AtomicInteger(0)
        val rebindingValidator = EndpointSecurityValidator { host ->
            assertEquals("rebind.lan", host)
            val attempt = lookupCallCount.incrementAndGet()
            if (attempt == 1) {
                listOf(InetAddress.getByAddress("rebind.lan", byteArrayOf(192.toByte(), 168.toByte(), 1, 10)))
            } else {
                listOf(InetAddress.getByAddress("rebind.lan", byteArrayOf(203.toByte(), 0, 113, 42)))
            }
        }
        val sharedRebindOkHttp = NetworkModule.provideOkHttpClient(rebindingValidator)
        val rebindRefresh = TokenRefreshCoordinator(
            okHttpClient = sharedRebindOkHttp,
            credentialVault = credentialVault,
            endpointSecurityValidator = rebindingValidator,
        )
        val rebindRestClient = HermesGatewayRestClient(
            okHttpClient = sharedRebindOkHttp,
            credentialVault = credentialVault,
            endpointSecurityValidator = rebindingValidator,
            tokenRefreshCoordinator = rebindRefresh,
        )

        try {
            rebindRestClient.probeStatus(
                baseUrl = "http://rebind.lan:${server.port}",
                allowPrivateCleartext = true,
            )
            fail("Expected DNS-rebinding TOCTOU flip to public IP to fail closed at connect time")
        } catch (expected: GatewayNetworkException) {
            val err = expected.error
            assertTrue("Expected EndpointRejected on DNS rebinding, got $err", err is GatewayNetworkError.EndpointRejected)
            assertEquals(
                EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN,
                (err as GatewayNetworkError.EndpointRejected).reason,
            )
        }
        assertEquals("Pre-flight + connect-time DNS must both run", 2, lookupCallCount.get())
        assertEquals("Zero TCP/HTTP requests may reach server on DNS-rebinding block", 0, server.requestCount)

        // 3. Shared NetworkModule OkHttpClient fails closed on untagged cleartext even to 127.0.0.1,
        //    and succeeds when tagged with CleartextRequestPolicy(allowPrivateCleartext = true)
        val sharedLocalOkHttp = NetworkModule.provideOkHttpClient(validator)
        try {
            sharedLocalOkHttp.newCall(
                Request.Builder()
                    .url("${baseUrl()}/api/status")
                    .get()
                    .build(),
            ).execute().close()
            fail("Expected untagged cleartext request on shared OkHttpClient to fail closed")
        } catch (expected: IOException) {
            val cause = findEndpointSecurityCause(expected)
            assertNotNull("Expected EndpointSecurityException cause", cause)
            assertEquals(EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN, cause?.reason)
        }
        assertEquals(0, server.requestCount)

        sharedLocalOkHttp.newCall(
            Request.Builder()
                .url("${baseUrl()}/api/status")
                .withCleartextPolicy(allowPrivateCleartext = true)
                .get()
                .build(),
        ).execute().use { resp ->
            assertEquals(200, resp.code)
        }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun refresh400NarrowedClearing_preservesTokensOnMalformed400AndClearsOnlyOnInvalidGrantOrSessionExpired() = runTest {
        val machineId = "machine-narrow-400"
        credentialVault.saveCustomHeaders(
            machineId = machineId,
            customHeaders = mapOf("CF-Access-Client-Id" to "cf-survives"),
        )
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = "at_keep_on_malformed_400",
            refreshToken = "rt_keep_on_malformed_400",
            provider = "nous",
        )

        val refreshBodyRef = java.util.concurrent.atomic.AtomicReference(
            """{"detail":"Malformed JSON payload from proxy"}""",
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/auth/native/refresh" -> MockResponse()
                    .setResponseCode(400)
                    .setHeader("Content-Type", "application/json")
                    .setBody(refreshBodyRef.get())
                else -> MockResponse().setResponseCode(404)
            }
        }

        // 1. Plain / malformed 400 MUST preserve stored tokens
        val malformedOutcome = refreshCoordinator.refresh(
            machineId = machineId,
            baseUrl = baseUrl(),
            allowPrivateCleartext = true,
            failedAccessToken = "at_keep_on_malformed_400",
        )
        assertTrue(
            "Expected TransientFailure on plain 400, got $malformedOutcome",
            malformedOutcome is AuthRefreshOutcome.TransientFailure,
        )
        val preserved = credentialVault.getCredentials(machineId)
        assertEquals("at_keep_on_malformed_400", preserved?.accessToken)
        assertEquals("rt_keep_on_malformed_400", preserved?.refreshToken)

        // 2. Explicit 400 with error=invalid_grant MUST clear auth tokens and preserve custom headers
        refreshBodyRef.set("""{"error":"invalid_grant","detail":"Refresh grant expired"}""")
        val invalidGrantOutcome = refreshCoordinator.refresh(
            machineId = machineId,
            baseUrl = baseUrl(),
            allowPrivateCleartext = true,
            failedAccessToken = "at_keep_on_malformed_400",
        )
        assertTrue(
            "Expected SessionExpired on 400 invalid_grant, got $invalidGrantOutcome",
            invalidGrantOutcome is AuthRefreshOutcome.SessionExpired,
        )
        assertEquals("invalid_grant", (invalidGrantOutcome as AuthRefreshOutcome.SessionExpired).error)
        val afterGrantClear = credentialVault.getCredentials(machineId)
        assertNull(afterGrantClear?.accessToken)
        assertNull(afterGrantClear?.refreshToken)
        assertEquals("cf-survives", afterGrantClear?.customHeaders?.get("CF-Access-Client-Id"))
    }

    @Test
    fun genUiEndpoints_fetchBoardStateVersionsMarkdownWithQueryParamsAndEnforce20KbPutCapAndBlockIdValidation() = runTest {
        val machine = MachineEntity(
            machineId = "machine-genui",
            displayName = "Aurora Studio",
            baseUrl = baseUrl(),
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = "coder",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        credentialVault.saveNativeTokens(
            machineId = machine.machineId,
            accessToken = "at_genui_1",
            refreshToken = "rt_genui_1",
            provider = "nous",
        )

        val observedPaths = CopyOnWriteArrayList<String>()
        val observedPutBodies = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.getHeader("Authorization") != "Bearer at_genui_1") {
                    return MockResponse().setResponseCode(401)
                }
                val fullPath = request.path.orEmpty()
                observedPaths.add("${request.method} $fullPath")
                return when (fullPath.substringBefore('?')) {
                    "/api/plugins/hermes-genui/blocks/7f3a09bc" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(
                            """
                            {
                              "blocks": [{"type": "heading", "text": "Sprint Metrics"}],
                              "version": 2,
                              "updated_at": "2026-12-14T15:00:00+00:00",
                              "links": [{"id": "aabbccdd", "note": "Prior sprint"}],
                              "follow_ups": [{"label": "Refresh", "run": "Update sprint metrics"}]
                            }
                            """.trimIndent(),
                        )
                    "/api/plugins/hermes-genui/blocks/7f3a09bc/state" -> {
                        if (request.method == "PUT") {
                            observedPutBodies.add(request.body.readUtf8())
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"ok":true}""")
                        } else {
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"state":{"0":[0,2]}}""")
                        }
                    }
                    "/api/plugins/hermes-genui/blocks/7f3a09bc/versions" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"versions":[{"version":2,"updated_at":"2026-12-14T15:00:00+00:00","current":true},{"version":1,"saved_at":"2026-12-14T14:00:00+00:00","current":false}]}""")
                    "/api/plugins/hermes-genui/blocks/7f3a09bc/markdown" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"markdown":"# Sprint Metrics\n- [x] Done"}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val board = restClient.getGenUiBoard(
            machine = machine,
            blockId = "7f3a09bc",
            version = 2,
            profile = "coder",
        )
        assertEquals(1, board.blocks.size)
        assertEquals(2, board.version)
        assertEquals("aabbccdd", board.links?.single()?.id)
        assertEquals("Refresh", board.followUps?.single()?.label)

        val stateResp = restClient.getGenUiBoardState(
            machine = machine,
            blockId = "7f3a09bc",
        )
        assertEquals(listOf(0, 2), stateResp.state["0"]?.jsonArray?.map { it.jsonPrimitive.int })

        val putAck = restClient.putGenUiBoardState(
            machine = machine,
            blockId = "7f3a09bc",
            payload = GenUiBoardStatePayload(
                state = buildJsonObject {
                    put("0", buildJsonArray { add(JsonPrimitive(1)) })
                },
            ),
        )
        assertTrue(putAck.ok)
        assertEquals("""{"state":{"0":[1]}}""", observedPutBodies.single())

        val versions = restClient.getGenUiBoardVersions(
            machine = machine,
            blockId = "7f3a09bc",
        )
        assertEquals(2, versions.versions.size)
        assertTrue(versions.versions.first().current)

        val markdown = restClient.getGenUiBoardMarkdown(
            machine = machine,
            blockId = "7f3a09bc",
            version = 1,
        )
        assertTrue(markdown.markdown.contains("Sprint Metrics"))

        assertEquals(
            listOf(
                "GET /api/plugins/hermes-genui/blocks/7f3a09bc?version=2&profile=coder",
                "GET /api/plugins/hermes-genui/blocks/7f3a09bc/state?profile=coder",
                "PUT /api/plugins/hermes-genui/blocks/7f3a09bc/state?profile=coder",
                "GET /api/plugins/hermes-genui/blocks/7f3a09bc/versions?profile=coder",
                "GET /api/plugins/hermes-genui/blocks/7f3a09bc/markdown?version=1&profile=coder",
            ),
            observedPaths.toList(),
        )

        // Verify > 20 KB state guard fails fast client-side with 413 without sending network call
        val countBeforeOversized = observedPaths.size
        val hugeState = buildJsonObject {
            put("0", "x".repeat(21_000))
        }
        try {
            restClient.putGenUiBoardState(
                machine = machine,
                blockId = "7f3a09bc",
                state = hugeState,
            )
            fail("Expected > 20 KB GenUI state payload to be rejected")
        } catch (expected: GatewayNetworkException) {
            val err = expected.error as GatewayNetworkError.HttpStatus
            assertEquals(413, err.statusCode)
        }
        assertEquals(countBeforeOversized, observedPaths.size)

        // Verify path-traversal / malformed blockId fails closed before opening any socket
        for (badId in listOf("../auth/me", "7f3a09bc/../../status", "not8hex", "1234567z")) {
            try {
                restClient.getGenUiBoard(machine = machine, blockId = badId)
                fail("Expected invalid blockId '$badId' to be rejected")
            } catch (expected: GatewayNetworkException) {
                val err = expected.error as GatewayNetworkError.HttpStatus
                assertEquals(400, err.statusCode)
            }
        }
        assertEquals(countBeforeOversized, observedPaths.size)
    }

    @Test
    fun genUiEndpoints_participateInSingleflight401TokenRefreshAndRefuseRedirects() = runTest {
        val machine = MachineEntity(
            machineId = "machine-genui-auth",
            displayName = "Aurora Studio",
            baseUrl = baseUrl(),
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        credentialVault.saveNativeTokens(
            machineId = machine.machineId,
            accessToken = "at_expired_genui",
            refreshToken = "rt_valid_genui",
            provider = "nous",
        )

        val refreshCalls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val pathOnly = request.path?.substringBefore('?')
                return when (pathOnly) {
                    "/api/plugins/hermes-genui/blocks/deadbeef" -> {
                        when (request.getHeader("Authorization")) {
                            "Bearer at_expired_genui" -> MockResponse()
                                .setResponseCode(401)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"detail":"Expired"}""")
                            "Bearer at_fresh_genui" -> MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"blocks":[{"type":"divider"}],"version":1}""")
                            else -> MockResponse().setResponseCode(401)
                        }
                    }
                    "/api/plugins/hermes-genui/blocks/c0ffee00" -> MockResponse()
                        .setResponseCode(302)
                        .setHeader("Location", "https://evil.example.test/steal")
                    "/auth/native/refresh" -> {
                        refreshCalls.incrementAndGet()
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """
                                {
                                  "access_token": "at_fresh_genui",
                                  "refresh_token": "rt_fresh_genui",
                                  "token_type": "Bearer",
                                  "expires_at": 1797400000.0,
                                  "provider": "nous",
                                  "user_id": "jason"
                                }
                                """.trimIndent(),
                            )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val refreshedBoard = restClient.getGenUiBoard(machine = machine, blockId = "deadbeef")
        assertEquals(1, refreshCalls.get())
        assertEquals(1, refreshedBoard.blocks.size)
        assertEquals("at_fresh_genui", credentialVault.getCredentials(machine.machineId)?.accessToken)

        try {
            restClient.getGenUiBoard(machine = machine, blockId = "c0ffee00")
            fail("Expected 302 redirect on GenUI endpoint to be refused")
        } catch (expected: GatewayNetworkException) {
            assertTrue(expected.error is GatewayNetworkError.RedirectRefused)
        }
    }

    @Test
    fun malformedResponse_includesSafeStructuralPathWithoutLeakingPayloadSecrets() = runTest {
        val secretToken = "sk-secret-token-never-leak-98765"
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"gateway_running":true,"active_sessions":"$secretToken"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }

        try {
            restClient.probeStatus(
                baseUrl = baseUrl(),
                allowPrivateCleartext = true,
            )
            fail("Expected MalformedResponse for non-integer active_sessions")
        } catch (expected: GatewayNetworkException) {
            val err = expected.error as? GatewayNetworkError.MalformedResponse
            assertNotNull("Expected MalformedResponse, got ${expected.error}", err)
            val msg = err!!.message
            assertTrue("Expected safe field path in '$msg'", msg.contains("at $.active_sessions"))
            assertTrue("Expected structural message not to leak secret: '$msg'", !msg.contains(secretToken))
        }
    }

    @Test
    fun buildApiPath_rejectsTraversalSegmentsAndBlankRequiredParams_withHttp400_andBoundedBodyCapsSize() = runTest {
        for (bad in listOf("", " ", ".", "..", "a/b", "a\\b", "a\nb", "a\u0000b")) {
            try {
                restClient.buildApiPath(listOf("api", bad))
                fail("Expected GatewayNetworkException(400) for segment '$bad'")
            } catch (expected: GatewayNetworkException) {
                val httpErr = expected.error as? GatewayNetworkError.HttpStatus
                assertNotNull("Expected HttpStatus error, got ${expected.error}", httpErr)
                assertEquals(400, httpErr!!.statusCode)
            }
        }
        try {
            restClient.buildApiPath(
                pathSegments = listOf("api", "sessions", "search"),
                queryParams = listOf("q" to "   "),
                requiredQueryKeys = setOf("q"),
            )
            fail("Expected GatewayNetworkException(400) for blank required param 'q'")
        } catch (expected: GatewayNetworkException) {
            val httpErr = expected.error as? GatewayNetworkError.HttpStatus
            assertNotNull("Expected HttpStatus error, got ${expected.error}", httpErr)
            assertEquals(400, httpErr!!.statusCode)
        }

        val machine = MachineEntity(
            machineId = "machine-bad-seg",
            displayName = "Host",
            baseUrl = baseUrl(),
            authKind = AuthKind.SESSION_TOKEN,
            authProviderName = "token",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        credentialVault.saveSessionToken(machine.machineId, "tok-bad-seg")
        try {
            restClient.cancelGatewayOAuthSession(machine, "../etc")
            fail("Expected GatewayNetworkException(400) from extension method with bad path segment")
        } catch (expected: GatewayNetworkException) {
            val httpErr = expected.error as? GatewayNetworkError.HttpStatus
            assertNotNull(httpErr)
            assertEquals(400, httpErr!!.statusCode)
        }
        assertEquals(0, server.requestCount)

        val smallOk = "{}".toResponseBody("application/json".toMediaType())
        assertEquals("{}", HermesGatewayRestClient.readBoundedBodyString(smallOk, "127.0.0.1", "/ok", maxBytes = 64L))

        val hugeBody = "x".repeat(256).toResponseBody("application/json".toMediaType())
        try {
            HermesGatewayRestClient.readBoundedBodyString(hugeBody, "127.0.0.1", "/huge", maxBytes = 128L)
            fail("Expected GatewayNetworkException when response exceeds maxBytes")
        } catch (expected: GatewayNetworkException) {
            assertTrue(expected.error is GatewayNetworkError.MalformedResponse)
        }
    }

    @Test
    fun genUiMaxResponseBytesAndStreamingUpload_enforceCapsAndReplayOn401() = runTest {
        val machine = MachineEntity(
            machineId = "machine-plumbing",
            displayName = "Plumbing Host",
            baseUrl = baseUrl(),
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        credentialVault.saveNativeTokens(
            machineId = machine.machineId,
            accessToken = "at_expired_stream",
            refreshToken = "rt_stream",
            provider = "nous",
        )

        val oversizedPayload = """{"blocks":[{"type":"markdown","content":"${"a".repeat(1_100_000)}"}]}"""
        val mediaPayload = """{"data_url":"data:image/png;base64,${"A".repeat(4_500_000)}","mime_type":"image/png"}"""
        val uploadAttempts = AtomicInteger(0)
        val observedUploadBody = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val pathOnly = request.path?.substringBefore('?')
                return when (pathOnly) {
                    "/api/plugins/hermes-genui/blocks/deadbeef" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(oversizedPayload)
                    "/api/media" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(mediaPayload)
                    "/api/files/upload-stream" -> {
                        val attempt = uploadAttempts.incrementAndGet()
                        val body = request.body.readUtf8()
                        observedUploadBody.add(body)
                        if (attempt == 1) {
                            MockResponse().setResponseCode(401).setBody("""{"detail":"expired"}""")
                        } else {
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"ok":true,"path":"/tmp/big.bin","size":200000}""")
                        }
                    }
                    "/auth/native/refresh" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"access_token":"at_fresh_stream","refresh_token":"rt_fresh_stream","token_type":"Bearer","expires_at":1797500000.0}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // GenUI enforces 1 MiB response cap
        try {
            restClient.getGenUiBoard(machine = machine, blockId = "deadbeef")
            fail("Expected GenUI > 1 MiB response to be rejected")
        } catch (expected: GatewayNetworkException) {
            assertTrue(expected.error is GatewayNetworkError.MalformedResponse)
        }

        // Media data URL endpoint retains 40 MiB cap (> 4 MiB works)
        val mediaResp = restClient.getGatewayMediaDataUrl(machine = machine, remotePath = "/tmp/img.png")
        assertTrue(mediaResp.dataUrl.length > 4_500_000)

        // Streaming upload (200 KB across multiple 64 KB chunks) replays on 401
        val streamBytes = ByteArray(200_000) { ('A'.code + (it % 26)).toByte() }
        val streamOpenCount = AtomicInteger(0)
        val uploadResult = restClient.uploadManagedFileStream(
            machine = machine,
            remotePath = "/tmp/big.bin",
            fileName = "big.bin",
            contentLengthBytes = streamBytes.size.toLong(),
            mimeType = "application/octet-stream",
        ) {
            streamOpenCount.incrementAndGet()
            ByteArrayInputStream(streamBytes)
        }
        assertTrue(uploadResult.ok)
        assertEquals(2, streamOpenCount.get())
        assertEquals(2, uploadAttempts.get())
        assertTrue(observedUploadBody.last().contains("big.bin"))

        // Streaming upload fails fast with 413 when contentLengthBytes exceeds maxBytes
        try {
            restClient.uploadManagedFileStream(
                machine = machine,
                remotePath = "/tmp/too-big.bin",
                fileName = "too-big.bin",
                contentLengthBytes = 1024L,
                maxBytes = 512L,
            ) {
                ByteArrayInputStream(ByteArray(1024))
            }
            fail("Expected 413 for oversized contentLengthBytes")
        } catch (expected: GatewayNetworkException) {
            val err = expected.error as? GatewayNetworkError.HttpStatus
            assertEquals(413, err?.statusCode)
        }
    }
}
