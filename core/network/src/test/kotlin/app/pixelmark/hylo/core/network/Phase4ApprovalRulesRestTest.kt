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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.ApprovalRuleItem
import app.pixelmark.hylo.core.protocol.ApprovalRuleSimulateRequest
import app.pixelmark.hylo.core.protocol.ApprovalRuleUpsertRequest
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress

class Phase4ApprovalRulesRestTest {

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
            machineId = "machine-p4",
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
                accessToken = "at_p4_1",
                refreshToken = "rt_p4_1",
                provider = "nous",
            )
        }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `approval rules CRUD compile and simulate endpoints hit canonical paths with bearer auth`() = runTest {
        val capturedRequests = mutableListOf<Triple<String, String?, String>>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val methodPath = "${request.method} ${request.path.orEmpty()}"
                val auth = request.getHeader("Authorization")
                val body = request.body.readUtf8()
                capturedRequests += Triple(methodPath, auth, body)
                return when (methodPath) {
                    "GET /api/profiles/coder/approval-rules" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """{"tier0_summary":["Protect .env"],"rules":[{"id":"r-1","effect":"deny","kind":"command","command_pattern":"rm -rf *","label":"Block rm","enabled":true}]}""",
                        )

                    "POST /api/profiles/coder/approval-rules" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """{"ok":true,"rule":{"id":"r-2","effect":"always_allow","kind":"network","host":"api.github.com","label":"Allow GitHub","enabled":true}}""",
                        )

                    "PUT /api/profiles/coder/approval-rules/r-2" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """{"ok":true,"rule":{"id":"r-2","effect":"always_allow","kind":"network","host":"api.github.com","label":"Allow GitHub","enabled":false}}""",
                        )

                    "DELETE /api/profiles/coder/approval-rules/r-2" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"ok":true,"deleted":true,"id":"r-2"}""")

                    "POST /api/profiles/coder/approval-rules/compile" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """{"proposed_rules":[{"effect":"always_allow","kind":"network","host":"api.github.com","context":"interactive","label":"Allow GitHub API"}],"warnings":[],"rejected_tier0":[]}""",
                        )

                    "POST /api/profiles/coder/approval-rules/simulate" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """{"tier":1,"effect":"always_allow","matched_rule_id":"r-2","matched_rule_label":"Allow GitHub","reason":"Matched host rule"}""",
                        )

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val listed = restClient.listApprovalRules(machine, "coder")
        assertEquals(1, listed.rules.size)
        assertEquals(listOf("Protect .env"), listed.resolvedTier0Summary())

        val compiled = restClient.compileApprovalRules(machine, "coder", "Always allow api.github.com")
        assertEquals(1, compiled.proposedRules.size)
        assertEquals("api.github.com", compiled.proposedRules.first().host)

        val created = restClient.createApprovalRule(
            machine,
            "coder",
            ApprovalRuleUpsertRequest(
                effect = ApprovalRuleItem.EFFECT_ALWAYS_ALLOW,
                kind = ApprovalRuleItem.KIND_NETWORK,
                host = "api.github.com",
                label = "Allow GitHub",
            ),
        )
        assertEquals("r-2", created.rule?.id)

        val updated = restClient.updateApprovalRule(
            machine,
            "coder",
            "r-2",
            ApprovalRuleUpsertRequest(
                effect = ApprovalRuleItem.EFFECT_ALWAYS_ALLOW,
                kind = ApprovalRuleItem.KIND_NETWORK,
                host = "api.github.com",
                label = "Allow GitHub",
                enabled = false,
            ),
        )
        assertEquals(false, updated.rule?.enabled)

        val sim = restClient.simulateApprovalRule(
            machine,
            "coder",
            ApprovalRuleSimulateRequest(
                kind = ApprovalRuleItem.KIND_NETWORK,
                host = "api.github.com",
            ),
        )
        assertEquals("Always Allow", sim.resolvedDecisionLabel())

        val deleted = restClient.deleteApprovalRule(machine, "coder", "r-2")
        assertTrue(deleted.ok)

        assertTrue(capturedRequests.all { it.second == "Bearer at_p4_1" })
        assertTrue(capturedRequests.any { it.first == "POST /api/profiles/coder/approval-rules/compile" && it.third.contains("plain_english") })
    }

    @Test
    fun `listApprovalRules propagates 404 HttpStatus on stock gateway without approval_rules_v1`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(404).setBody("""{"detail":"Not Found"}""")
        }

        try {
            restClient.listApprovalRules(machine, "default")
            fail("Expected GatewayNetworkException on 404")
        } catch (err: GatewayNetworkException) {
            val statusErr = err.error as? GatewayNetworkError.HttpStatus
            assertEquals(404, statusErr?.statusCode)
        }
    }
}
