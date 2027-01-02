package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

const val JSON_RPC_VERSION: String = "2.0"
const val HERMES_GATEWAY_SUBPROTOCOL: String = "hermes-gateway-v1"
const val HERMES_GATEWAY_TICKET_SUBPROTOCOL_PREFIX: String = "hermes-gateway-ticket."

object JsonRpcErrorCodes {
    const val PARSE_ERROR: Int = -32700
    const val INVALID_REQUEST: Int = -32600
    const val METHOD_NOT_FOUND: Int = -32601
    const val INVALID_PARAMS: Int = -32602
    const val INTERNAL_ERROR: Int = -32603
    const val NOT_SHOWN: Int = 4404
}

object GatewayMethods {
    const val CLIENT_HELLO: String = "client.hello"
    const val CLIENT_CAPABILITIES: String = "client.capabilities"
    const val RUNTIME_DESCRIBE: String = "runtime.describe"
    const val PROFILES_LIST: String = "profiles.list"
    const val PING: String = "ping"
    const val GATEWAY_PING: String = "gateway.ping"
    const val GATEWAY_CAPABILITIES: String = "gateway.capabilities"

    // Wave 2 Canonical Session, Transcript, Turn Authority & Attachment Verbs
    const val SESSION_LIST: String = "session.list"
    const val SESSION_INFO: String = "session.info"
    const val SESSION_CREATE: String = "session.create"
    const val SESSION_RESUME: String = "session.resume"
    const val SESSION_TRANSCRIPT: String = "session.transcript"
    const val SESSION_TITLE: String = "session.title"
    const val SESSION_ARCHIVE: String = "session.archive"
    const val SESSION_DELETE: String = "session.delete"
    const val SESSION_CLOSE: String = "session.close"
    const val SESSION_UNDO: String = "session.undo"
    const val SESSION_DETACH: String = "session.detach"
    const val SESSION_MUTATE: String = "session.mutate"
    const val SESSION_EVENTS_SINCE: String = "session.events.since"

    const val PROMPT_SUBMIT: String = "prompt.submit"
    const val SESSION_STEER: String = "session.steer"
    const val SESSION_INTERRUPT: String = "session.interrupt"
    const val PROMPT_STEER_QUEUED: String = "prompt.steer_queued"
    const val PROMPT_REPLACE_QUEUED: String = "prompt.replace_queued"
    const val PROMPT_RESUME_QUEUE: String = "prompt.resume_queue"
    const val PROMPT_CANCEL: String = "prompt.cancel"

    const val IMAGE_ATTACH_BYTES: String = "image.attach_bytes"
    const val IMAGE_DETACH: String = "image.detach"
    const val FILE_ATTACH: String = "file.attach"

    const val APPROVAL_RESPOND: String = "approval.respond"
    const val CLARIFY_RESPOND: String = "clarify.respond"
    const val CLARIFY_LOCK: String = "clarify.lock"
    const val REQUEST_ANSWER: String = "request.answer"
    const val CONNECTION_RESPOND: String = "connection.respond"
    const val CONNECTORS_OPERATION_STATUS: String = "connectors.operation.status"
    const val CONNECTORS_OPERATION_WAKE: String = "connectors.operation.wake"

    const val MODEL_OPTIONS: String = "model.options"
    const val CONFIG_SET: String = "config.set"
    const val CONFIG_GET: String = "config.get"

    // Wave 3 Multi-Agent Studio, Group Rooms, Quotas & Capabilities Verbs
    const val PROFILES_CREATE: String = "profiles.create"
    const val PROFILES_DESCRIBE: String = "profiles.describe"
    const val PROFILES_CONFIGURE: String = "profiles.configure"

    const val GROUPS_CAPABILITIES: String = "groups.capabilities"
    const val GROUPS_LIST: String = "groups.list"
    const val GROUPS_CREATE: String = "groups.create"
    const val GROUPS_STATE: String = "groups.state"
    const val GROUPS_SEND: String = "groups.send"
    const val GROUPS_LOG: String = "groups.log"
    const val GROUPS_RENAME: String = "groups.rename"
    const val GROUPS_MEMBERS_UPDATE: String = "groups.members.update"
    const val GROUPS_CONTEXT: String = "groups.context"
    const val GROUPS_DISBAND: String = "groups.disband"
    const val GROUPS_STOP: String = "groups.stop"
    const val GROUPS_CONTINUE: String = "groups.continue"
    const val GROUPS_APPROVE: String = "groups.approve"
    const val GROUPS_RETRY: String = "groups.retry"
    const val GROUPS_DISCARD: String = "groups.discard"
    const val GROUPS_ATTACHMENT_UPLOAD: String = "groups.attachment.upload"
    const val GROUPS_ATTACHMENT_DOWNLOAD: String = "groups.attachment.download"

    const val SESSION_ACCOUNT_USAGE: String = "session.account_usage"
    const val USAGE_BARS: String = "usage.bars"

    const val TOOLS_LIST: String = "tools.list"
    const val TOOLSETS_LIST: String = "toolsets.list"
    const val TOOLS_CONFIGURE: String = "tools.configure"
    const val SKILLS_MANAGE: String = "skills.manage"
    const val SKILLS_RELOAD: String = "skills.reload"
    const val PLUGINS_LIST: String = "plugins.list"
    const val PLUGINS_MANAGE: String = "plugins.manage"

    const val MCP_SERVERS_LIST: String = "mcp.servers.list"
    const val MCP_SERVERS_STATUS: String = "mcp.servers.status"
    const val MCP_SERVERS_ADD: String = "mcp.servers.add"
    const val MCP_SERVERS_TEST: String = "mcp.servers.test"
    const val MCP_SERVERS_REMOVE: String = "mcp.servers.remove"
    const val MCP_SERVERS_OAUTH_START: String = "mcp.servers.oauth.start"
    const val MCP_SERVERS_OAUTH_POLL: String = "mcp.servers.oauth.poll"
    const val MCP_SERVERS_OAUTH_CANCEL: String = "mcp.servers.oauth.cancel"
    const val RELOAD_MCP: String = "reload.mcp"

    // Wave 4 Routines Inbox, Cron, Subagent & Background Process Verbs
    const val INBOX_LIST: String = "inbox.list"
    const val INBOX_READ: String = "inbox.read"
    const val CRON_MANAGE: String = "cron.manage"

    const val SUBAGENT_LIST: String = "subagent.list"
    const val SUBAGENT_ROSTER: String = "subagent.roster"
    const val SUBAGENT_TAIL: String = "subagent.tail"
    const val SUBAGENT_STEER: String = "subagent.steer"
    const val SUBAGENT_INTERRUPT: String = "subagent.interrupt"
    const val DELEGATION_STATUS: String = "delegation.status"
    const val DELEGATION_PAUSE: String = "delegation.pause"

    const val PROCESS_LIST: String = "process.list"
    const val PROCESS_KILL: String = "process.kill"
    const val PROCESS_STOP: String = "process.stop"
    const val AGENTS_LIST: String = "agents.list"

    // Reasoning & Chat Power Features
    const val SESSION_CONTEXT_BREAKDOWN: String = "session.context_breakdown"
    const val COMPLETE_SLASH: String = "complete.slash"
    const val COMMANDS_CATALOG: String = "commands.catalog"
    const val SLASH_EXEC: String = "slash.exec"
    const val PROMPT_BTW: String = "prompt.btw"
    const val PROMPT_BACKGROUND: String = "prompt.background"
    const val SESSION_EXPORT: String = "session.export"
    const val ROLLBACK_LIST: String = "rollback.list"
    const val ROLLBACK_DIFF: String = "rollback.diff"
    const val ROLLBACK_RESTORE: String = "rollback.restore"
}

@Serializable
data class JsonRpcRequest<T>(
    val jsonrpc: String = JSON_RPC_VERSION,
    val id: String,
    val method: String,
    val params: T? = null,
)

@Serializable
data class JsonRpcError(
    val code: Int,
    val message: String,
    val data: JsonElement? = null,
)

@Serializable
data class JsonRpcErrorResponse(
    val jsonrpc: String = JSON_RPC_VERSION,
    val id: JsonPrimitive? = null,
    val error: JsonRpcError,
)

@Serializable
data class JsonRpcSuccessResponse<T>(
    val jsonrpc: String = JSON_RPC_VERSION,
    val id: JsonPrimitive,
    val result: T,
)

sealed interface IncomingRpcFrame {
    data class Response(
        val id: JsonPrimitive?,
        val result: JsonElement? = null,
        val error: JsonRpcError? = null,
    ) : IncomingRpcFrame

    data class EventNotification(
        val event: GatewayEvent,
        val sessionId: String? = null,
        val seq: Long? = null,
        val replayEpoch: String? = null,
        val authorityEpoch: Long? = null,
        val executionGeneration: Long? = null,
        val admissionId: String? = null,
    ) : IncomingRpcFrame {
        fun toEnvelope(isReplay: Boolean = false): GatewayEventEnvelope = GatewayEventEnvelope(
            event = event,
            sessionId = sessionId,
            seq = seq,
            replayEpoch = replayEpoch,
            authorityEpoch = authorityEpoch,
            executionGeneration = executionGeneration,
            admissionId = admissionId,
            isReplay = isReplay,
        )
    }
}

/**
 * Incoming server->client JSON-RPC 2.0 request frame (carries both `id` and `method`, e.g. `srq-*`).
 * Unsupported desktop-only server requests MUST be answered immediately with `-32601` (`buildMethodNotFoundResponse`).
 */
data class ServerRequestFrame(
    val id: String,
    val rawId: JsonPrimitive,
    val method: String,
    val params: JsonObject = JsonObject(emptyMap()),
) : IncomingRpcFrame

fun buildJsonRpcSuccessResponse(
    id: JsonPrimitive,
    result: JsonElement,
    json: Json = HyloJson,
): String = json.encodeToString(
    JsonRpcSuccessResponse(
        id = id,
        result = result,
    ),
)

fun buildJsonRpcErrorResponse(
    id: JsonPrimitive,
    code: Int,
    message: String,
    data: JsonElement? = null,
    json: Json = HyloJson,
): String = json.encodeToString(
    JsonRpcErrorResponse(
        id = id,
        error = JsonRpcError(
            code = code,
            message = message,
            data = data,
        ),
    ),
)

fun buildMethodNotFoundResponse(
    id: JsonPrimitive,
    message: String = "not implemented yet",
    json: Json = HyloJson,
): String = buildJsonRpcErrorResponse(
    id = id,
    code = JsonRpcErrorCodes.METHOD_NOT_FOUND,
    message = message,
    json = json,
)

fun buildSubprotocolHeaderValue(ticket: String): String {
    require(ticket.isNotBlank()) { "WebSocket ticket must not be blank" }
    return "$HERMES_GATEWAY_SUBPROTOCOL, $HERMES_GATEWAY_TICKET_SUBPROTOCOL_PREFIX$ticket"
}

fun parseIncomingRpcFrame(
    rawJson: String,
    json: Json = HyloJson,
): IncomingRpcFrame {
    val root = json.parseToJsonElement(rawJson).jsonObject
    val idElement = root["id"]
    val rawId: JsonPrimitive? = when (idElement) {
        null, is JsonNull -> null
        is JsonPrimitive -> idElement
        else -> null
    }
    val method = (root["method"] as? JsonPrimitive)?.contentOrNull

    if (method != null && rawId != null) {
        val paramsObj = (root["params"] as? JsonObject) ?: JsonObject(emptyMap())
        return ServerRequestFrame(
            id = rawId.content,
            rawId = rawId,
            method = method,
            params = paramsObj,
        )
    }

    if (method != null) {
        val paramsObj = (root["params"] as? JsonObject) ?: JsonObject(emptyMap())
        val sessionId = (paramsObj["session_id"] as? JsonPrimitive)?.contentOrNull
        val seq = (paramsObj["seq"] as? JsonPrimitive)?.longOrNull
        val replayEpoch = (paramsObj["replay_epoch"] as? JsonPrimitive)?.contentOrNull
        val authorityEpoch = (paramsObj["authority_epoch"] as? JsonPrimitive)?.longOrNull
        val executionGeneration = (paramsObj["execution_generation"] as? JsonPrimitive)?.longOrNull
        val admissionId = (paramsObj["admission_id"] as? JsonPrimitive)?.contentOrNull

        return if (method == "event") {
            val eventType = (paramsObj["type"] as? JsonPrimitive)?.contentOrNull
                ?: (paramsObj["name"] as? JsonPrimitive)?.contentOrNull
                ?: "unknown"
            val payloadElement = paramsObj["payload"]?.takeUnless { it is JsonNull } ?: JsonObject(emptyMap())
            IncomingRpcFrame.EventNotification(
                event = decodeGatewayEvent(eventType, payloadElement, json),
                sessionId = sessionId,
                seq = seq,
                replayEpoch = replayEpoch,
                authorityEpoch = authorityEpoch,
                executionGeneration = executionGeneration,
                admissionId = admissionId,
            )
        } else {
            IncomingRpcFrame.EventNotification(
                event = decodeGatewayEvent(method, paramsObj, json),
                sessionId = sessionId,
                seq = seq,
                replayEpoch = replayEpoch,
                authorityEpoch = authorityEpoch,
                executionGeneration = executionGeneration,
                admissionId = admissionId,
            )
        }
    }

    val resultElement = root["result"]
    val errorElement = root["error"]
    val decodedError = if (errorElement != null && errorElement !is JsonNull) {
        json.decodeFromJsonElement(JsonRpcError.serializer(), errorElement)
    } else {
        null
    }
    return IncomingRpcFrame.Response(
        id = rawId,
        result = if (resultElement is JsonNull) null else resultElement,
        error = decodedError,
    )
}
