package app.pixelmark.hylo.core.network

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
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
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger

class NousPortalClientTest {

    private lateinit var server: MockWebServer
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private val delays = mutableListOf<Long>()
    private var nowEpochSeconds = 1_750_000_000L

    @Before
    fun setUp() {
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
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun buildClient(): NousPortalClient = NousPortalClient(
        okHttpClient = okHttpClient,
        credentialVault = vault,
        endpointSecurityValidator = validator,
        defaultPortalBaseUrl = "http://127.0.0.1:${server.port}",
        allowPrivateCleartextPortal = true,
        clockEpochSeconds = { nowEpochSeconds },
        delayFn = { ms -> delays += ms },
    )

    private fun fakeJwt(sub: String, email: String, orgId: String, exp: Long): String {
        val header = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray(Charsets.UTF_8))
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(
                """{"sub":"$sub","email":"$email","org_id":"$orgId","scope":"inference:invoke cloud_agents:manage","exp":$exp}"""
                    .toByteArray(Charsets.UTF_8),
            )
        return "$header.$payload.sig"
    }

    @Test
    fun `device code flow handles pending slow_down vercel mitigation 429 and persists credentials`() = runTest {
        val pollCount = AtomicInteger(0)
        val deviceJwt = fakeJwt("usr_pilot", "pilot@nousresearch.com", "org_main", nowEpochSeconds + 900)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                return when (request.path) {
                    "/api/oauth/device/code" -> {
                        assertTrue(body.contains("client_id=hermes-cli"))
                        assertTrue(body.contains("inference%3Ainvoke+cloud_agents%3Amanage") || body.contains("cloud_agents"))
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "device_code": "dc_abc",
                              "user_code": "HYL0-2026",
                              "verification_uri": "https://portal.nousresearch.com/device",
                              "verification_uri_complete": "https://portal.nousresearch.com/device?user_code=HYL0-2026",
                              "expires_in": 300,
                              "interval": 2
                            }
                            """.trimIndent(),
                        )
                    }
                    "/api/oauth/token" -> {
                        assertTrue(body.contains("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Adevice_code"))
                        assertTrue(body.contains("device_code=dc_abc"))
                        when (pollCount.incrementAndGet()) {
                            1 -> MockResponse().setResponseCode(400)
                                .setBody("""{"error":"authorization_pending"}""")
                            2 -> MockResponse().setResponseCode(400)
                                .setBody("""{"error":"slow_down"}""")
                            3 -> MockResponse().setResponseCode(403)
                                .addHeader("x-vercel-mitigated", "challenge")
                                .setBody("""{"error":"edge_challenge","message":"Edge check"}""")
                            4 -> MockResponse().setResponseCode(429)
                                .addHeader("Retry-After", "4")
                                .setBody("""{"error":"rate_limit_exceeded"}""")
                            else -> MockResponse().setResponseCode(200).setBody(
                                """{"access_token":"$deviceJwt","refresh_token":"rt_initial","expires_in":900,"scope":"inference:invoke cloud_agents:manage"}""",
                            )
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = buildClient()
        val device = client.requestDeviceCode()
        assertEquals("HYL0-2026", device.userCode)

        val session = client.pollDeviceToken(device)
        assertEquals("usr_pilot", session.userId)
        assertEquals("pilot@nousresearch.com", session.accountLabel)
        assertEquals("org_main", session.orgId)
        assertEquals(listOf(2_000L, 3_000L, 6_000L, 4_000L), delays)

        val stored = vault.getNousPortalCredentials()
        assertNotNull(stored)
        assertEquals(deviceJwt, stored?.accessToken)
        assertEquals("rt_initial", stored?.refreshToken)
    }

    @Test
    fun `singleflight refresh sends x-nous-refresh-token header and form field and preserves tokens on edge transient`() = runTest {
        val oldJwt = fakeJwt("usr_1", "u1@nousresearch.com", "org_1", nowEpochSeconds - 10)
        val newJwt = fakeJwt("usr_1", "u1@nousresearch.com", "org_1", nowEpochSeconds + 1800)
        val portalUrl = "http://127.0.0.1:${server.port}"

        vault.saveNousPortalCredentials(
            accessToken = oldJwt,
            refreshToken = "rt_1",
            expiresAtEpochSeconds = nowEpochSeconds - 10,
            portalBaseUrl = portalUrl,
            userId = "usr_1",
            accountLabel = "u1@nousresearch.com",
            orgId = "org_1",
            orgName = null,
            scope = "inference:invoke cloud_agents:manage",
        )

        val refreshHits = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path == "/api/oauth/token") {
                    val body = request.body.readUtf8()
                    assertEquals("rt_1", request.getHeader("x-nous-refresh-token"))
                    assertTrue(body.contains("grant_type=refresh_token"))
                    assertTrue(body.contains("refresh_token=rt_1"))
                    refreshHits.incrementAndGet()
                    return MockResponse().setResponseCode(200).setBody(
                        """{"access_token":"$newJwt","refresh_token":"rt_2","expires_in":1800,"scope":"inference:invoke cloud_agents:manage"}""",
                    )
                }
                return MockResponse().setResponseCode(404)
            }
        }

        val client = buildClient()
        val outcomes = listOf(
            async { client.refreshPortalToken(oldJwt) },
            async { client.refreshPortalToken(oldJwt) },
            async { client.refreshPortalToken(oldJwt) },
        ).awaitAll()

        assertEquals(1, refreshHits.get())
        assertTrue(outcomes.all { it is AuthRefreshOutcome.Refreshed && it.accessToken == newJwt })
        assertEquals("rt_2", vault.getNousPortalCredentials()?.refreshToken)

        // Vercel mitigation 403 preserves rotated tokens as transient failure
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(403)
                    .addHeader("x-vercel-mitigated", "1")
                    .setBody("""{"message":"WAF temporary block"}""")
        }
        val wafOutcome = client.refreshPortalToken(newJwt)
        assertTrue(wafOutcome is AuthRefreshOutcome.TransientFailure)
        assertEquals("rt_2", vault.getNousPortalCredentials()?.refreshToken)

        // Terminal refresh_token_reused clears credentials
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(400)
                    .setBody("""{"error":"refresh_token_reused","error_description":"Reuse detected"}""")
        }
        val reusedOutcome = client.refreshPortalToken(newJwt)
        assertTrue(reusedOutcome is AuthRefreshOutcome.SessionExpired)
        assertNull(vault.getNousPortalCredentials())
    }

    @Test
    fun `agent discovery handles 409 org selection, wakes agent, mints pass, and renews via TokenRefreshCoordinator`() = runTest {
        val accessJwt = fakeJwt("usr_1", "u1@nousresearch.com", "org_a", nowEpochSeconds + 1800)
        val pass1 = fakeJwt("usr_1", "u1@nousresearch.com", "org_a", nowEpochSeconds + 600)
        val pass2 = fakeJwt("usr_1", "u1@nousresearch.com", "org_a", nowEpochSeconds + 1200)
        val baseUrl = "http://127.0.0.1:${server.port}"

        vault.saveNousPortalCredentials(
            accessToken = accessJwt,
            refreshToken = "rt_keep",
            expiresAtEpochSeconds = nowEpochSeconds + 1800,
            portalBaseUrl = baseUrl,
            userId = "usr_1",
            accountLabel = "u1@nousresearch.com",
            orgId = null,
            orgName = null,
            scope = "inference:invoke cloud_agents:manage",
        )

        val gatewayAttempt = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                return when {
                    path == "/api/agents" -> MockResponse().setResponseCode(409).setBody(
                        """
                        {
                          "error": "org_selection_required",
                          "orgs": [
                            {"id": "org_a", "slug": "acme-team", "name": "Acme Team", "isPersonal": false, "role": "ADMIN"},
                            {"id": "org_p", "slug": "personal", "name": "Personal", "isPersonal": true, "role": "OWNER"}
                          ]
                        }
                        """.trimIndent(),
                    )
                    path == "/api/agents?org=acme-team" -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "org": {"id": "org_a", "slug": "acme-team", "name": "Acme Team"},
                          "agents": [
                            {"id": "ag_1", "name": "Cloud Hermes", "status": "RUNNING", "isSleeping": true, "health": "HEALTHY", "dashboardUrl": "$baseUrl"}
                          ]
                        }
                        """.trimIndent(),
                    )
                    path == "/api/agents/ag_1/start" -> MockResponse().setResponseCode(200).setBody(
                        """{"agent":{"id":"ag_1","name":"Cloud Hermes","status":"RUNNING","isSleeping":false,"health":"HEALTHY","dashboardUrl":"$baseUrl"}}""",
                    )
                    path == "/api/oauth/token" && body.contains("token-exchange") -> {
                        assertTrue(body.contains("audience=agent%3Aag_1"))
                        assertEquals("Bearer $accessJwt", request.getHeader("Authorization"))
                        val minted = if (body.contains("pass1_used")) pass2 else pass2
                        MockResponse().setResponseCode(200).setBody(
                            """{"access_token":"$minted","token_type":"Bearer","expires_in":600,"scope":"inference:invoke"}""",
                        )
                    }
                    path.startsWith("/api/providers/oauth") -> when {
                        request.method == "GET" && path == "/api/providers/oauth?profile=default" -> {
                            if (gatewayAttempt.incrementAndGet() == 1) {
                                assertEquals("Bearer $pass1", request.getHeader("Authorization"))
                                MockResponse().setResponseCode(401).setBody("""{"error":"expired"}""")
                            } else {
                                assertEquals("Bearer $pass2", request.getHeader("Authorization"))
                                MockResponse().setResponseCode(200).setBody(
                                    """{"providers":[{"id":"nous","name":"Nous Portal","flow":"device_code","disconnectable":true,"status":{"logged_in":true,"account_email":"u1@nousresearch.com","plan_name":"Pro"}}]}""",
                                )
                            }
                        }
                        request.method == "POST" && path == "/api/providers/oauth/nous/start?profile=default" ->
                            MockResponse().setResponseCode(200).setBody(
                                """{"session_id":"gw_sess_1","flow":"device_code","user_code":"GW-1234","verification_url":"https://portal.nousresearch.com/device","poll_interval":2}""",
                            )
                        request.method == "GET" && path == "/api/providers/oauth/nous/poll/gw_sess_1?profile=default&wait=5" ->
                            MockResponse().setResponseCode(200).setBody(
                                """{"session_id":"gw_sess_1","status":"completed","account_email":"u1@nousresearch.com"}""",
                            )
                        request.method == "DELETE" && path == "/api/providers/oauth/nous?profile=default" ->
                            MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val portalClient = buildClient()
        val first = portalClient.discoverCloudAgents()
        assertTrue(first is NousCloudDiscoveryResult.NeedsOrgSelection)
        assertEquals(2, (first as NousCloudDiscoveryResult.NeedsOrgSelection).orgs.size)

        val second = portalClient.discoverCloudAgents("acme-team")
        assertTrue(second is NousCloudDiscoveryResult.Ready)
        val agent = (second as NousCloudDiscoveryResult.Ready).agents.single()
        assertTrue(agent.isAsleep)

        val woken = portalClient.startCloudAgent(agent.id)
        assertTrue(woken.isRunning)

        // Store initial cloud agent pass1 and verify TokenRefreshCoordinator transparently mints pass2 on gateway 401
        val coordinator = TokenRefreshCoordinator(
            okHttpClient = okHttpClient,
            credentialVault = vault,
            endpointSecurityValidator = validator,
            cloudPassMinter = { id -> portalClient.mintCloudAgentPassForRefresh(id) },
        )
        val restClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = vault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = coordinator,
        )
        val machineId = "cloud_ag_1"
        vault.saveCloudAgentPass(
            machineId = machineId,
            accessToken = pass1,
            expiresAtEpochSeconds = nowEpochSeconds + 600,
            cloudAgentId = "ag_1",
            portalBaseUrl = baseUrl,
            userId = "usr_1",
        )
        val machine = MachineEntity(
            machineId = machineId,
            displayName = "Cloud Hermes",
            baseUrl = baseUrl,
            authKind = AuthKind.NOUS_CLOUD_PASS,
            authProviderName = CredentialVault.NOUS_CLOUD_PASS_PROVIDER,
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )

        val providers = restClient.listGatewayOAuthProviders(machine, "default")
        assertEquals("Pro", providers.providers.single().status.planName)
        assertEquals(pass2, vault.getCredentials(machineId)?.accessToken)

        val startedGwOAuth = restClient.startGatewayOAuthLogin(machine, "nous", "default")
        assertEquals("GW-1234", startedGwOAuth.userCode)
        val polledGw = restClient.pollGatewayOAuthSession(machine, "nous", "gw_sess_1", "default")
        assertEquals("completed", polledGw.status)
        val disconnected = restClient.disconnectGatewayOAuthProvider(machine, "nous", "default")
        assertTrue(disconnected.ok)
    }

    @Test
    fun `token exchange unauthorized_client maps cleanly to ExchangeUnsupported`() = runTest {
        val accessJwt = fakeJwt("usr_1", "u1@nousresearch.com", "org_a", nowEpochSeconds + 1800)
        val baseUrl = "http://127.0.0.1:${server.port}"
        vault.saveNousPortalCredentials(
            accessToken = accessJwt,
            refreshToken = "rt_1",
            expiresAtEpochSeconds = nowEpochSeconds + 1800,
            portalBaseUrl = baseUrl,
            userId = "usr_1",
            accountLabel = "u1@nousresearch.com",
            orgId = "org_a",
            orgName = "Acme Team",
            scope = "inference:invoke cloud_agents:manage",
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (request.path == "/api/oauth/token") {
                    MockResponse().setResponseCode(400).setBody(
                        """{"error":"unauthorized_client","error_description":"Token exchange disabled"}""",
                    )
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }
        val result = buildClient().mintCloudAgentPass("ag_1")
        assertTrue(result is NousCloudPassResult.ExchangeUnsupported)
        assertTrue((result as NousCloudPassResult.ExchangeUnsupported).message.contains("Token exchange disabled"))
    }
}
