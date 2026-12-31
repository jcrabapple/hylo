package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanonicalProtocolSerializationTest {

    @Test
    fun clientHelloRequest_omitsNullOptionalsAndEncodesDefaults() {
        val request = JsonRpcRequest(
            id = "req-1",
            method = GatewayMethods.CLIENT_HELLO,
            params = ClientHelloParams(
                capabilities = ClientCapabilitiesParams(
                    serverRequests = true,
                ),
            ),
        )

        val encoded = HyloJson.encodeToString(request)

        assertTrue("Expected jsonrpc 2.0 default in $encoded", encoded.contains("\"jsonrpc\":\"2.0\""))
        assertTrue("Expected client.hello method in $encoded", encoded.contains("\"method\":\"client.hello\""))
        assertTrue("Expected server_requests=true in $encoded", encoded.contains("\"server_requests\":true"))
        assertFalse("Must omit null replay_epoch: $encoded", encoded.contains("replay_epoch"))
        assertFalse("Must omit null client: $encoded", encoded.contains("\"client\""))
        assertFalse("Must omit null watermarks: $encoded", encoded.contains("watermarks"))
        assertFalse("Must omit null session_epochs: $encoded", encoded.contains("session_epochs"))
        assertFalse("Must omit null session_profiles: $encoded", encoded.contains("session_profiles"))
        assertFalse("Must never emit :null anywhere: $encoded", encoded.contains(":null"))
    }

    @Test
    fun clientHelloRequest_encodesNonNullWatermarksAndSessionEpochs() {
        val params = ClientHelloParams(
            capabilities = ClientCapabilitiesParams(
                serverRequests = true,
                client = CanonicalClientIdentity(name = "hylo", version = "0.1.0", kind = "mobile"),
            ),
            watermarks = mapOf("sess-alpha" to 42L),
            sessionEpochs = mapOf("sess-alpha" to "epoch-99"),
        )

        val encoded = HyloJson.encodeToString(params)

        assertTrue(encoded.contains("\"watermarks\":{\"sess-alpha\":42}"))
        assertTrue(encoded.contains("\"session_epochs\":{\"sess-alpha\":\"epoch-99\"}"))
        assertTrue(encoded.contains("\"kind\":\"mobile\""))
        assertFalse(encoded.contains("replay_epoch"))
        assertFalse(encoded.contains("session_profiles"))
    }

    @Test
    fun secretDtos_redactTokensAndTicketsInToString() {
        val rawAccess = "at_secret_live_value_998877"
        val rawRefresh = "rt_secret_live_value_112233"
        val rawTicket = "wst_single_use_secret_445566"
        val rawCode = "gw_code_secret_777"
        val rawVerifier = "pkce_verifier_secret_888"

        val tokenResponse = NativeTokenResponse(
            accessToken = rawAccess,
            refreshToken = rawRefresh,
            tokenType = "Bearer",
            expiresAt = 1797269542.5,
            provider = "nous",
            userId = "user-42",
        )
        val ticketResponse = WsTicketResponse(
            ticket = rawTicket,
            ttlSeconds = 30,
        )
        val tokenRequest = NativeTokenRequest(
            code = rawCode,
            codeVerifier = rawVerifier,
        )
        val refreshRequest = NativeRefreshRequest(
            refreshToken = rawRefresh,
            provider = "nous",
        )

        val tokenStr = tokenResponse.toString()
        assertTrue(tokenStr.contains("[REDACTED]"))
        assertFalse(tokenStr.contains(rawAccess))
        assertFalse(tokenStr.contains(rawRefresh))
        assertEquals(1797269542L, tokenResponse.expiresAtEpochSeconds)

        val ticketStr = ticketResponse.toString()
        assertTrue(ticketStr.contains("[REDACTED]"))
        assertFalse(ticketStr.contains(rawTicket))

        val reqStr = tokenRequest.toString()
        assertTrue(reqStr.contains("[REDACTED]"))
        assertFalse(reqStr.contains(rawCode))
        assertFalse(reqStr.contains(rawVerifier))

        val refreshStr = refreshRequest.toString()
        assertTrue(refreshStr.contains("[REDACTED]"))
        assertFalse(refreshStr.contains(rawRefresh))
    }

    @Test
    fun gatewayReadyNotification_decodesResumedHandshakeAndSkin() {
        val raw = """
            {
              "jsonrpc": "2.0",
              "method": "event",
              "params": {
                "type": "gateway.ready",
                "payload": {
                  "skin": {
                    "name": "atelier",
                    "colors": {"accent": "#6246EA"},
                    "future_skin_field": true
                  },
                  "change_events": true,
                  "replay_epoch": "proc-epoch-abc",
                  "heartbeat": true,
                  "session_authority": true,
                  "skin_etag": "etag-1",
                  "skin_profile": "default",
                  "resumed_handshake": true
                }
              }
            }
        """.trimIndent()

        val frame = parseIncomingRpcFrame(raw)
        assertTrue("Expected EventNotification but got $frame", frame is IncomingRpcFrame.EventNotification)
        val notification = frame as IncomingRpcFrame.EventNotification
        assertTrue(notification.event is GatewayEvent.GatewayReady)
        val ready = (notification.event as GatewayEvent.GatewayReady).payload
        assertEquals("proc-epoch-abc", ready.replayEpoch)
        assertEquals(true, ready.resumedHandshake)
        assertEquals(true, ready.sessionAuthority)
        assertEquals("atelier", ready.skin.name)
        assertEquals("#6246EA", ready.skin.colors["accent"])
    }

    @Test
    fun unknownFutureEvent_decodesSafelyWithoutCrashing() {
        val raw = """
            {
              "jsonrpc": "2.0",
              "method": "event",
              "params": {
                "type": "future.feature",
                "session_id": "sess-7",
                "seq": 19,
                "payload": {
                  "quantum_flux": 42
                }
              }
            }
        """.trimIndent()

        val frame = parseIncomingRpcFrame(raw) as IncomingRpcFrame.EventNotification
        assertEquals("sess-7", frame.sessionId)
        assertEquals(19L, frame.seq)
        assertTrue(frame.event is GatewayEvent.Unknown)
        val unknown = frame.event as GatewayEvent.Unknown
        assertEquals("future.feature", unknown.name)
        assertEquals(42, unknown.rawPayload.jsonObject["quantum_flux"]?.jsonPrimitive?.int)
    }

    @Test
    fun serverRequestFrame_distinguishedFromNotificationsAndResponses() {
        val rawRequest = """
            {
              "jsonrpc": "2.0",
              "id": "srq-1",
              "method": "approval",
              "params": {
                "session_id": "sess-1",
                "prompt_id": "p-9",
                "command": "git status"
              }
            }
        """.trimIndent()

        val frame = parseIncomingRpcFrame(rawRequest)
        assertTrue("Expected ServerRequestFrame, got $frame", frame is ServerRequestFrame)
        val serverReq = frame as ServerRequestFrame
        assertEquals("srq-1", serverReq.id)
        assertEquals("approval", serverReq.method)
        assertEquals("sess-1", serverReq.params["session_id"]?.jsonPrimitive?.content)

        val errorReplyJson = buildMethodNotFoundResponse(serverReq.rawId)
        val replyFrame = parseIncomingRpcFrame(errorReplyJson) as IncomingRpcFrame.Response
        assertEquals("srq-1", replyFrame.id?.content)
        assertNull(replyFrame.result)
        assertNotNull(replyFrame.error)
        assertEquals(JsonRpcErrorCodes.METHOD_NOT_FOUND, replyFrame.error?.code)
    }

    @Test
    fun rpcResponses_decodeSessionResumedRuntimeDescribeProfilesAndStatus() {
        val helloResponseRaw = """
            {
              "jsonrpc": "2.0",
              "id": "req-1",
              "result": {
                "capabilities_result": {
                  "server_requests": ["clarify", "approval"],
                  "client_activity": true
                },
                "skin_etag": "etag-77",
                "per_session_replay": [],
                "open_requests": [
                  {"id": "srq-2", "method": "clarify", "params": {"question": "Which branch?"}}
                ]
              }
            }
        """.trimIndent()

        val responseFrame = parseIncomingRpcFrame(helloResponseRaw) as IncomingRpcFrame.Response
        assertEquals("req-1", responseFrame.id?.content)
        val helloResult = HyloJson.decodeFromJsonElement<SessionResumedResult>(responseFrame.result!!)
        assertEquals(listOf("clarify", "approval"), helloResult.capabilitiesResult.serverRequests)
        assertTrue(helloResult.capabilitiesResult.clientActivity)
        assertEquals(1, helloResult.openRequests.size)
        assertEquals("srq-2", helloResult.openRequests.first().id)

        val runtimeRaw = """
            {
              "instance_id": "inst-1",
              "profile_id": "default",
              "authority_epoch": 3,
              "capabilities": ["plugin-rpc-v1"],
              "session_create": {"sources": ["gui"], "parameters": ["model"]}
            }
        """.trimIndent()
        val runtime = HyloJson.decodeFromString<RuntimeDescribeResult>(runtimeRaw)
        assertEquals("inst-1", runtime.instanceId)
        assertEquals(3L, runtime.authorityEpoch)

        val profilesRaw = """
            {
              "profiles": [
                {
                  "name": "default",
                  "path": "/home/jason/.hermes",
                  "is_default": true,
                  "model": "claude-opus-4-7",
                  "provider": "anthropic",
                  "display_name": "Hermes",
                  "description": "Primary assistant",
                  "gateway_running": true,
                  "unknown_future_col": "ignored"
                }
              ],
              "install_id": "machine-uuid-1"
            }
        """.trimIndent()
        val profiles = HyloJson.decodeFromString<ProfilesListResult>(profilesRaw)
        assertEquals(1, profiles.profiles.size)
        assertEquals("default", profiles.profiles.first().name)
        assertEquals("claude-opus-4-7", profiles.profiles.first().model)
        assertTrue(profiles.profiles.first().gatewayRunning)

        val pingEncoded = HyloJson.encodeToString(
            JsonRpcRequest(id = "ping-1", method = GatewayMethods.PING, params = EmptyRpcParams())
        )
        assertTrue("Expected empty params object in $pingEncoded", pingEncoded.contains("\"params\":{}"))

        val statusRaw = """
            {
              "version": "0.9.4",
              "release_date": "2026-12-14",
              "gateway_running": true,
              "gateway_state": "running",
              "auth_required": true,
              "auth_providers": ["nous"],
              "auth_flows": ["native_pkce"]
            }
        """.trimIndent()
        val status = HyloJson.decodeFromString<GatewayStatusResponse>(statusRaw)
        assertTrue(status.gatewayRunning)
        assertTrue(status.authRequired)
        assertEquals(listOf("nous"), status.authProviders)
    }

    @Test
    fun sessionInfo_omitsNullProfileAndDecodesCanonicalFieldsOnly() {
        val noProfile = HyloJson.encodeToString(
            JsonRpcRequest(
                id = "info-1",
                method = GatewayMethods.SESSION_INFO,
                params = SessionInfoParams(sessionId = "s1"),
            ),
        )
        assertTrue(noProfile.contains("\"method\":\"session.info\""))
        assertTrue(noProfile.contains("\"session_id\":\"s1\""))
        assertFalse("Must omit null profile: $noProfile", noProfile.contains("profile"))

        val withProfile = HyloJson.encodeToString(
            SessionInfoParams(sessionId = "s1", profile = "ops"),
        )
        assertTrue(withProfile.contains("\"profile\":\"ops\""))

        val decoded = HyloJson.decodeFromString<SessionInfoResult>(
            """{"session_id":"s1","archived":true,"title":"Nightly","started_at":100.5,"last_active_at":250.25,"unknown_future":42}""",
        )
        assertEquals("s1", decoded.sessionId)
        assertEquals(true, decoded.archived)
        assertEquals("Nightly", decoded.title)
        assertEquals(100.5, decoded.startedAt ?: 0.0, 0.001)
        assertEquals(250.25, decoded.lastActiveAt ?: 0.0, 0.001)
    }
}
