package app.pixelmark.hylo.core.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class NousPortalProtocolTest {

    @Test
    fun `device code and oauth token responses decode cleanly and redact secrets in toString`() {
        val deviceJson = """
            {
              "device_code": "dev_secret_987654",
              "user_code": "ABCD-1234",
              "verification_uri": "https://portal.nousresearch.com/device",
              "verification_uri_complete": "https://portal.nousresearch.com/device?user_code=ABCD-1234",
              "expires_in": 600,
              "interval": 2
            }
        """.trimIndent()
        val device = HyloJson.decodeFromString(NousDeviceCodeResponse.serializer(), deviceJson)
        assertEquals("dev_secret_987654", device.deviceCode)
        assertEquals("ABCD-1234", device.userCode)
        assertEquals(600, device.expiresIn)
        assertEquals(2, device.interval)
        assertFalse(device.toString().contains("dev_secret_987654"))
        assertTrue(device.toString().contains("[REDACTED]"))

        val tokenJson = """
            {
              "access_token": "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ1c3JfMSJ9.sig",
              "refresh_token": "rt_secret_xyz",
              "token_type": "Bearer",
              "expires_in": 900,
              "refresh_token_expires_in": 2592000,
              "scope": "inference:invoke cloud_agents:manage",
              "inference_base_url": "https://inference-api.nousresearch.com/v1"
            }
        """.trimIndent()
        val token = HyloJson.decodeFromString(NousOAuthTokenResponse.serializer(), tokenJson)
        assertEquals(900L, token.expiresIn)
        assertEquals(2_592_000L, token.refreshTokenExpiresIn)
        assertEquals("https://inference-api.nousresearch.com/v1", token.inferenceBaseUrl)
        assertFalse(token.toString().contains("rt_secret_xyz"))
        assertFalse(token.toString().contains("eyJhbGciOiJSUzI1NiJ9"))
        assertTrue(token.toString().contains("[REDACTED]"))
    }

    @Test
    fun `decodeNousJwtClaims handles flat org_id, nested org object, string exp, and malformed inputs`() {
        val header = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray(Charsets.UTF_8))
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(
                """{"sub":"usr_42","email":"pilot@nousresearch.com","org":{"id":"org_99"},"scope":"inference:invoke cloud_agents:manage","exp":"1800001234","sid":"sid_1"}"""
                    .toByteArray(Charsets.UTF_8),
            )
        val jwt = "$header.$payload.signature"
        val claims = decodeNousJwtClaims(jwt)
        assertEquals("usr_42", claims.sub)
        assertEquals("pilot@nousresearch.com", claims.email)
        assertEquals("pilot@nousresearch.com", claims.displayLabel)
        assertEquals("org_99", claims.orgId)
        assertEquals(1_800_001_234L, claims.expEpochSeconds)
        assertEquals("inference:invoke cloud_agents:manage", claims.scope)
        assertEquals("sid_1", claims.sid)

        val emptyClaims = decodeNousJwtClaims("not-a-jwt")
        assertEquals("", emptyClaims.sub)
        assertNull(emptyClaims.expEpochSeconds)
    }

    @Test
    fun `cloud agent list, org selection 409, status helpers, and AuthKind enum work as specified`() {
        assertTrue(AuthKind.entries.contains(AuthKind.NOUS_CLOUD_PASS))

        val orgSelection409Json = """
            {
              "error": "org_selection_required",
              "message": "Multiple organizations belong to this user",
              "orgs": [
                {"id": "org_1", "slug": "personal", "name": "", "isPersonal": true, "role": "OWNER"},
                {"id": "org_2", "slug": "research", "name": "Research Lab", "isPersonal": false, "role": "MEMBER"}
              ]
            }
        """.trimIndent()
        val parsed409 = HyloJson.decodeFromString(NousPortalAgentsResponse.serializer(), orgSelection409Json)
        assertEquals("org_selection_required", parsed409.error)
        assertEquals(2, parsed409.orgs.size)
        assertEquals("personal", parsed409.orgs[0].displayTitle)
        assertEquals("Research Lab", parsed409.orgs[1].displayTitle)

        val running = NousCloudAgent(
            id = "ag_run",
            name = "Atlas",
            status = "RUNNING",
            isSleeping = false,
            dashboardUrl = "https://ag-run.cloud.nousresearch.com",
        )
        assertTrue(running.isRunning)
        assertFalse(running.isAsleep)
        assertEquals("Running", running.statusBadgeLabel())

        val sleeping = NousCloudAgent(
            id = "ag_sleep",
            name = "Hermes Zero",
            status = "RUNNING",
            isSleeping = true,
            dashboardUrl = null,
        )
        assertFalse(sleeping.isRunning)
        assertTrue(sleeping.isAsleep)
        assertFalse(sleeping.hasDashboardUrl)
        assertEquals("Asleep", sleeping.statusBadgeLabel())

        val provisioning = NousCloudAgent(id = "ag_prov", status = "PROVISIONING")
        assertEquals("Starting", provisioning.statusBadgeLabel())
        assertEquals("ag_prov", provisioning.displayName)
    }

    @Test
    fun `gateway oauth and cloud machine dtos deserialize canonical snake_case and camelCase payloads`() {
        val listJson = """
            {
              "providers": [
                {
                  "id": "nous",
                  "name": "Nous Portal",
                  "flow": "device_code",
                  "disconnectable": true,
                  "disconnect_hint": "Managed in dashboard",
                  "status": {
                    "logged_in": true,
                    "account_email": "alice@nousresearch.com",
                    "plan_name": "Hermes Max",
                    "grant_expires_at": "2027-02-01T00:00:00Z",
                    "grant_expiring": true,
                    "token_preview": "nous_...ab12",
                    "source": "portal"
                  }
                }
              ]
            }
        """.trimIndent()
        val listResp = HyloJson.decodeFromString(GatewayOAuthProvidersListResponse.serializer(), listJson)
        assertEquals(1, listResp.providers.size)
        val nous = listResp.providers.single()
        assertEquals("nous", nous.id)
        assertTrue(nous.disconnectable)
        assertTrue(nous.status.loggedIn)
        assertTrue(nous.status.grantExpiring)
        assertEquals("Hermes Max", nous.status.planName)

        val start = HyloJson.decodeFromString(
            GatewayOAuthStartResponse.serializer(),
            """{"session_id":"sess_1","flow":"device_code","user_code":"WXYZ-9999","auth_url":"https://portal.nousresearch.com/device","expires_in":300,"poll_interval":3}""",
        )
        assertEquals("https://portal.nousresearch.com/device", start.launchUrl)

        val poll = HyloJson.decodeFromString(
            GatewayOAuthPollResponse.serializer(),
            """{"session_id":"sess_1","status":"slow_down","retry_after":4,"account_email":"alice@nousresearch.com"}""",
        )
        assertEquals("slow_down", poll.status)
        assertEquals(4, poll.retryAfter)

        val machines = HyloJson.decodeFromString(
            GatewayCloudMachinesResponse.serializer(),
            """{"portalBaseUrl":"https://portal.nousresearch.com","accounts":[{"account":{"id":"acc_1","label":"Alice"},"machines":[{"id":"m1","name":"Box 1","status":"RUNNING","self":true}],"state":"ready"}]}""",
        )
        assertEquals("https://portal.nousresearch.com", machines.portalBaseUrl)
        assertTrue(machines.accounts.single().machines.single().self)

        val upstreamNousJson = """
            {
              "providers": [
                {
                  "id": "nous",
                  "name": "Nous Portal",
                  "flow": "device_code",
                  "disconnectable": true,
                  "status": {
                    "logged_in": true,
                    "source": "nous_portal",
                    "source_label": "Nous Portal",
                    "token_preview": "eyJ...z9",
                    "expires_at": "2027-03-01T00:00:00+00:00",
                    "has_refresh_token": true,
                    "free_tier": false,
                    "account_tier": "pro",
                    "inherited": true
                  }
                }
              ]
            }
        """.trimIndent()
        val upstreamNous = HyloJson.decodeFromString(GatewayOAuthProvidersListResponse.serializer(), upstreamNousJson)
            .providers.single().status
        assertTrue(upstreamNous.loggedIn)
        assertEquals("Nous Portal", upstreamNous.sourceLabel)
        assertTrue(upstreamNous.hasRefreshToken)
        assertTrue(upstreamNous.inherited)
        assertEquals("Pro", upstreamNous.resolvedPlanLabel)

        val freeTierStatus = GatewayOAuthProviderStatus(loggedIn = true, freeTier = true)
        assertEquals("Free Tier", freeTierStatus.resolvedPlanLabel)
    }
}
