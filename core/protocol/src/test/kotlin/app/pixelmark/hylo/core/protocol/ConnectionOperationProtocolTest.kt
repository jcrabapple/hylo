package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionOperationProtocolTest {

    @Test
    fun decodeConnectionRequestEvent_parsesMcpLaunchRequiredEnvAndHostedConnector() {
        val raw = """
            {
              "jsonrpc": "2.0",
              "method": "event",
              "params": {
                "type": "connection.request",
                "session_id": "sess-conn-1",
                "seq": 14,
                "payload": {
                  "op_id": "op-abc-123",
                  "seq": 1,
                  "deadline_at": 1800000120.5,
                  "timeout_seconds": 120.0,
                  "tool_call_id": "call_conn_1",
                  "targets": [
                    {
                      "name": "sharp-search",
                      "kind": "mcp",
                      "action": "install",
                      "state": "pending",
                      "description": "Local search MCP container",
                      "launch": {
                        "kind": "stdio",
                        "target": "podman run -i --rm ghcr.io/example/sharp-search:latest",
                        "env": ["SHARP_API_KEY", "SHARP_MODE"],
                        "cwd": "/workspace"
                      },
                      "required_env": [
                        {
                          "name": "SHARP_API_KEY",
                          "required": true,
                          "secret": true,
                          "default": "",
                          "prompt": "Enter your Sharp Search API key"
                        },
                        {
                          "name": "SHARP_MODE",
                          "required": false,
                          "secret": false,
                          "default": "fast"
                        }
                      ]
                    },
                    {
                      "name": "github",
                      "kind": "connector",
                      "action": "connect",
                      "state": "pending",
                      "connect_url": "https://portal.nousresearch.com/oauth/github?state=xyz"
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val frame = parseIncomingRpcFrame(raw)
        assertTrue(frame is IncomingRpcFrame.EventNotification)
        val env = (frame as IncomingRpcFrame.EventNotification).toEnvelope()
        assertEquals("sess-conn-1", env.sessionId)
        assertTrue(env.event is GatewayEvent.ConnectionRequest)

        val payload = (env.event as GatewayEvent.ConnectionRequest).payload
        assertEquals("op-abc-123", payload.opId)
        assertEquals(1L, payload.seq)
        assertEquals(1800000120.5, payload.deadlineAt, 0.001)
        assertEquals(120.0, payload.timeoutSeconds, 0.001)
        assertEquals("call_conn_1", payload.toolCallId)
        assertEquals(2, payload.targets.size)

        val mcp = payload.targets[0]
        assertEquals("sharp-search", mcp.name)
        assertEquals(ConnectionTargetKinds.MCP, mcp.kind)
        assertEquals(ConnectionTargetActions.INSTALL, mcp.action)
        assertEquals(ConnectionTargetStates.PENDING, mcp.state)
        val launch = mcp.launch
        assertNotNull(launch)
        assertEquals(ConnectionTargetLaunchKinds.STDIO, launch!!.kind)
        assertEquals("podman run -i --rm ghcr.io/example/sharp-search:latest", launch.target)
        assertEquals(listOf("SHARP_API_KEY", "SHARP_MODE"), launch.env)
        assertEquals("/workspace", launch.cwd)
        assertTrue(mcp.hasSecretEnvField)
        val reqEnv = mcp.requiredEnv
        assertEquals(2, reqEnv?.size)
        assertTrue(reqEnv!![0].secret)
        assertFalse(reqEnv[1].secret)
        assertEquals("fast", reqEnv[1].default)

        val connector = payload.targets[1]
        assertEquals("github", connector.name)
        assertEquals(ConnectionTargetKinds.CONNECTOR, connector.kind)
        assertEquals("https://portal.nousresearch.com/oauth/github?state=xyz", connector.connectUrl)
        assertFalse(connector.supportsDirectApprove)
    }

    @Test
    fun decodeConnectionUpdateEvent_parsesTransitionAndSettlementFields() {
        val raw = """
            {
              "jsonrpc": "2.0",
              "method": "event",
              "params": {
                "type": "connection.update",
                "session_id": "sess-conn-1",
                "payload": {
                  "op_id": "op-abc-123",
                  "seq": 3,
                  "deadline_at": 1800000120.5,
                  "settled": true,
                  "settled_at": 1800000050.0,
                  "settled_by": "all_resolved",
                  "owner": { "type": "session", "session_id": "sess-conn-1" },
                  "target": "sharp-search",
                  "from": "initiated",
                  "to": "connected",
                  "actor": "backend_watcher",
                  "detail": "Connected 4 tools",
                  "targets": [
                    {
                      "name": "sharp-search",
                      "kind": "mcp",
                      "action": "install",
                      "state": "connected",
                      "resolved": true,
                      "tools": ["search_docs"]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val frame = parseIncomingRpcFrame(raw) as IncomingRpcFrame.EventNotification
        assertTrue(frame.event is GatewayEvent.ConnectionUpdate)
        val payload = (frame.event as GatewayEvent.ConnectionUpdate).payload
        assertEquals("op-abc-123", payload.opId)
        assertEquals(3L, payload.seq)
        assertTrue(payload.isSettled)
        assertEquals(ConnectionSettleReasons.ALL_RESOLVED, payload.settledBy)
        assertTrue(payload.owner.isSessionOwner)
        assertEquals("sess-conn-1", payload.owner.sessionId)
        assertEquals("sharp-search", payload.target)
        assertEquals(ConnectionTargetStates.INITIATED, payload.fromState)
        assertEquals(ConnectionTargetStates.CONNECTED, payload.toState)
        assertEquals("backend_watcher", payload.actor)
        assertEquals("Connected 4 tools", payload.detail)
        assertEquals(1, payload.targets.size)
        assertTrue(payload.targets[0].isResolvedState)
    }

    @Test
    fun decodeCanonicalSnapshot_hydratesPendingConnectionField() {
        val raw = """
            {
              "session_id": "sess-resume-conn",
              "stored_session_id": "sess-resume-conn",
              "running": true,
              "pending_connection": {
                "op_id": "op-resumed-1",
                "seq": 2,
                "deadline_at": 1800000200.0,
                "timeout_seconds": 120.0,
                "targets": [
                  {
                    "name": "sharp-search",
                    "kind": "mcp",
                    "action": "install",
                    "state": "pending",
                    "launch": {
                      "kind": "stdio",
                      "target": "podman run -i --rm sharp-search"
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val snapshot = HyloJson.decodeFromString(CanonicalSnapshot.serializer(), raw)
        val pending = snapshot.pendingConnection
        assertNotNull(pending)
        assertEquals("op-resumed-1", pending!!.opId)
        assertEquals(2L, pending.seq)
        assertEquals(1, pending.targets.size)
        assertEquals("podman run -i --rm sharp-search", pending.targets[0].launch?.target)
    }

    @Test
    fun encodeConnectionRespondParams_matchesExactWireContractAndRedactsSecretsInToString() {
        val secretValue = "sk_live_super_secret_token_999"
        val params = ConnectionRespondParams(
            owner = ConnectionOwner.session("sess-42"),
            opId = "op-99",
            profile = "coder",
            result = ConnectionAnswer(
                targets = listOf(
                    ConnectionAnswerTarget(
                        name = "sharp-search",
                        status = ConnectionAnswerStatus.APPROVED,
                        env = mapOf("SHARP_API_KEY" to secretValue),
                    ),
                ),
                settledBy = ConnectionSettleReasons.CONTINUE,
            ),
        )

        val encoded = HyloJson.encodeToString(ConnectionRespondParams.serializer(), params)
        val obj = HyloJson.parseToJsonElement(encoded).jsonObject
        val owner = obj["owner"]!!.jsonObject
        assertEquals("session", owner["type"]!!.jsonPrimitive.content)
        assertEquals("sess-42", owner["session_id"]!!.jsonPrimitive.content)
        assertEquals("op-99", obj["op_id"]!!.jsonPrimitive.content)
        assertEquals("coder", obj["profile"]!!.jsonPrimitive.content)

        val resultObj = obj["result"]!!.jsonObject
        assertEquals("continue", resultObj["settled_by"]!!.jsonPrimitive.content)
        val targetObj = resultObj["targets"]!!.jsonArray[0].jsonObject
        assertEquals("sharp-search", targetObj["name"]!!.jsonPrimitive.content)
        assertEquals("approved", targetObj["status"]!!.jsonPrimitive.content)
        assertEquals(secretValue, targetObj["env"]!!.jsonObject["SHARP_API_KEY"]!!.jsonPrimitive.content)
        assertNull(targetObj["detail"])

        // Secret env values must never appear in toString() output.
        assertFalse(params.toString().contains(secretValue))
        assertFalse(params.result.toString().contains(secretValue))
        assertFalse(params.result.targets[0].toString().contains(secretValue))
        assertTrue(params.result.targets[0].toString().contains("SHARP_API_KEY"))
    }
}
