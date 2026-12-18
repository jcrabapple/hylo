package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave3StudioProtocolTest {

    @Test
    fun decodeGroupsChangedEvent_parsesRoomIdsAndBroadcastId() {
        val rawPayload = HyloJson.parseToJsonElement(
            """{"room_ids":["room_alpha","room_beta"],"broadcast_id":"bc-42"}""",
        )
        val decoded = decodeGatewayEvent(GatewayEvent.EVENT_GROUPS_CHANGED, rawPayload)
        assertTrue(decoded is GatewayEvent.GroupsChanged)
        val evt = decoded as GatewayEvent.GroupsChanged
        assertEquals(listOf("room_alpha", "room_beta"), evt.payload.roomIds)
        assertEquals("bc-42", evt.payload.broadcastId)
    }

    @Test
    fun groupsSendParams_encodesExactCanonicalWireFields() {
        val params = GroupsSendParams(
            roomId = "room_1",
            eventId = "evt-123",
            payload = GroupsSendPayload(
                text = "@coder review this diff",
                threadId = "main",
            ),
            profile = "default",
        )
        val encoded = HyloJson.encodeToJsonElement(GroupsSendParams.serializer(), params).jsonObject
        assertEquals("room_1", encoded["room_id"]?.jsonPrimitive?.content)
        assertEquals("evt-123", encoded["event_id"]?.jsonPrimitive?.content)
        assertEquals("default", encoded["profile"]?.jsonPrimitive?.content)
        val payloadObj = encoded["payload"] as JsonObject
        assertEquals(setOf("text", "thread_id"), payloadObj.keys)
        assertEquals("@coder review this diff", payloadObj["text"]?.jsonPrimitive?.content)
        assertEquals("main", payloadObj["thread_id"]?.jsonPrimitive?.content)
    }

    @Test
    fun profileDescriptor_decodesCanonicalBotChatSession() {
        val raw = """
            {
              "name": "coder",
              "display_name": "Coder",
              "is_default": false,
              "model": "claude-opus-4-6",
              "provider": "anthropic",
              "canonical_session": {
                "id": "sess-bot-coder",
                "resolved_id": "sess-bot-coder",
                "title": "Bot Chat",
                "message_count": 7
              }
            }
        """.trimIndent()
        val parsed = HyloJson.decodeFromString(ProfileDescriptor.serializer(), raw)
        assertEquals("coder", parsed.name)
        assertEquals("sess-bot-coder", parsed.canonicalSession?.id)
        assertEquals("Bot Chat", parsed.canonicalSession?.title)
        assertEquals(7, parsed.canonicalSession?.messageCount)
    }

    @Test
    fun secretCarryingRequests_redactCredentialsInToString() {
        val credReq = CredentialPoolAddRequest(
            provider = "openrouter",
            apiKey = "sk-or-secret-99999",
            label = "backup",
        )
        assertFalse(credReq.toString().contains("sk-or-secret-99999"))

        val mcpReq = McpServerCreateRequest(
            name = "github",
            url = "https://mcp.example.com",
            auth = "header",
            bearerToken = "ghp_super_secret_token",
        )
        assertFalse(mcpReq.toString().contains("ghp_super_secret_token"))
    }
}
