package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Typed wire contract for `manage_connections` approval cards (`tui_gateway/contracts/connectors_operation.py`
 * and `tui_gateway/methods_connectors.py`).
 *
 * The card is a pure projection of the server snapshot: every `connection.request` / `connection.update`
 * carries the full `targets[]` list and a monotonic `seq` counter. Frames whose `seq` is not higher
 * than the currently held `seq` must be ignored.
 */

object ConnectionTargetKinds {
    const val CONNECTOR: String = "connector"
    const val MCP: String = "mcp"
    const val PLUGIN: String = "plugin"
    const val SKILL: String = "skill"
}

object ConnectionTargetActions {
    const val AUTHORIZE: String = "authorize"
    const val CONNECT: String = "connect"
    const val ENABLE: String = "enable"
    const val INSTALL: String = "install"
    const val RECONNECT: String = "reconnect"
}

object ConnectionTargetStates {
    const val PENDING: String = "pending"
    const val INITIATED: String = "initiated"
    const val CONNECTED: String = "connected"
    const val SKIPPED: String = "skipped"
    const val FAILED: String = "failed"
    const val EXPIRED: String = "expired"
    const val NOT_CONNECTED: String = "not_connected"

    val TERMINAL_STATES: Set<String> = setOf(CONNECTED, SKIPPED)
}

object ConnectionTargetLaunchKinds {
    const val STDIO: String = "stdio"
    const val REMOTE: String = "remote"
}

object ConnectionSettleReasons {
    const val ALL_RESOLVED: String = "all_resolved"
    const val CONTINUE: String = "continue"
    const val DEADLINE: String = "deadline"
    const val INTERRUPT: String = "interrupt"
}

@Serializable
enum class ConnectionAnswerStatus(val wireValue: String) {
    @SerialName("approved")
    APPROVED("approved"),

    @SerialName("skipped")
    SKIPPED("skipped"),
}

@Serializable
data class ConnectionOwner(
    val type: String = TYPE_SESSION,
    @SerialName("session_id") val sessionId: String? = null,
) {
    val isSessionOwner: Boolean
        get() = type == TYPE_SESSION && !sessionId.isNullOrBlank()

    companion object {
        const val TYPE_SESSION: String = "session"
        const val TYPE_ACCOUNT: String = "account"

        fun session(sessionId: String): ConnectionOwner =
            ConnectionOwner(type = TYPE_SESSION, sessionId = sessionId)

        fun account(): ConnectionOwner =
            ConnectionOwner(type = TYPE_ACCOUNT, sessionId = null)
    }
}

@Serializable
data class ConnectionTargetEnvField(
    val name: String = "",
    val required: Boolean = true,
    val secret: Boolean = false,
    val default: String = "",
    val prompt: String? = null,
)

@Serializable
data class ConnectionTargetLaunch(
    val kind: String = ConnectionTargetLaunchKinds.STDIO,
    val target: String = "",
    val env: List<String>? = null,
    val cwd: String? = null,
)

@Serializable
data class CatalogScan(
    val status: String = "",
    val summary: String = "",
)

@Serializable
data class CatalogApproved(
    val force: Boolean = false,
    val enable: Boolean = true,
    val ref: String? = null,
)

@Serializable
data class CatalogServerError(
    val name: String = "",
    val error: String = "",
)

@Serializable
data class ConnectionOperationTarget(
    val name: String = "",
    val kind: String = ConnectionTargetKinds.MCP,
    val action: String = ConnectionTargetActions.CONNECT,
    val state: String = ConnectionTargetStates.PENDING,
    val resolved: Boolean? = null,
    val detail: String? = null,
    val instructions: String? = null,
    @SerialName("discovery_error") val discoveryError: String? = null,
    @SerialName("connect_url") val connectUrl: String? = null,
    @SerialName("connection_id") val connectionId: String? = null,
    val alias: String? = null,
    val attempt: String? = null,
    @SerialName("required_env") val requiredEnv: List<ConnectionTargetEnvField>? = null,
    val launch: ConnectionTargetLaunch? = null,
    val tools: List<String>? = null,
    val hint: String? = null,
    val display: String? = null,
    val description: String? = null,
    val tier: String? = null,
    val platforms: List<String>? = null,
    val repo: String? = null,
    val sha: String? = null,
    val subdir: String? = null,
    val scan: CatalogScan? = null,
    @SerialName("requires_hermes") val requiresHermes: String? = null,
    @SerialName("has_desktop_half") val hasDesktopHalf: Boolean? = null,
    @SerialName("target_profile") val targetProfile: String? = null,
    @SerialName("app_state") val appState: String? = null,
    val skill: String? = null,
    val phase: String? = null,
    val approved: CatalogApproved? = null,
    val enabled: Boolean? = null,
    @SerialName("missing_env") val missingEnv: List<String>? = null,
    @SerialName("server_errors") val serverErrors: List<CatalogServerError>? = null,
    @SerialName("already_installed") val alreadyInstalled: Boolean? = null,
    @SerialName("upstream_repo") val upstreamRepo: String? = null,
) {
    val displayName: String
        get() = display?.takeIf { it.isNotBlank() } ?: name

    val isResolvedState: Boolean
        get() = resolved == true || state in ConnectionTargetStates.TERMINAL_STATES

    val hasSecretEnvField: Boolean
        get() = requiredEnv.orEmpty().any { it.secret }

    val supportsDirectApprove: Boolean
        get() = kind != ConnectionTargetKinds.CONNECTOR &&
            (state == ConnectionTargetStates.PENDING ||
                state == ConnectionTargetStates.FAILED ||
                state == ConnectionTargetStates.EXPIRED)

    val canSkip: Boolean
        get() = !isResolvedState
}

@Serializable
data class ConnectionDisplay(
    val suggested: List<String> = emptyList(),
)

/**
 * Payload for `connection.request` events and `CanonicalSnapshot.pending_connection`.
 */
@Serializable
data class ConnectionRequestPayload(
    @SerialName("op_id") val opId: String = "",
    val seq: Long = 0L,
    @SerialName("deadline_at") val deadlineAt: Double = 0.0,
    @SerialName("timeout_seconds") val timeoutSeconds: Double = 0.0,
    val targets: List<ConnectionOperationTarget> = emptyList(),
    @SerialName("tool_call_id") val toolCallId: String? = null,
    val display: ConnectionDisplay? = null,
)

/**
 * Result of `connectors.operation.status`.
 */
@Serializable
data class ConnectionOperationStatus(
    @SerialName("op_id") val opId: String = "",
    val seq: Long = 0L,
    @SerialName("deadline_at") val deadlineAt: Double = 0.0,
    val settled: Boolean = false,
    @SerialName("settled_at") val settledAt: Double? = null,
    @SerialName("settled_by") val settledBy: String? = null,
    val targets: List<ConnectionOperationTarget> = emptyList(),
)

/**
 * Payload for `connection.update` events (carries full snapshot + optional transition metadata).
 */
@Serializable
data class ConnectionUpdatePayload(
    @SerialName("op_id") val opId: String = "",
    val seq: Long = 0L,
    @SerialName("deadline_at") val deadlineAt: Double = 0.0,
    val settled: Boolean = false,
    @SerialName("settled_at") val settledAt: Double? = null,
    @SerialName("settled_by") val settledBy: String? = null,
    val targets: List<ConnectionOperationTarget> = emptyList(),
    val owner: ConnectionOwner = ConnectionOwner(),
    val target: String? = null,
    @SerialName("from") val fromState: String? = null,
    @SerialName("to") val toState: String? = null,
    val actor: String? = null,
    val detail: String? = null,
) {
    val isSettled: Boolean
        get() = settled || settledAt != null
}

/**
 * Params for `connectors.operation.status` and `connectors.operation.wake`.
 */
@Serializable
data class ConnectionOperationParams(
    val owner: ConnectionOwner,
    @SerialName("op_id") val opId: String,
    val profile: String? = null,
)

@Serializable
data class ConnectionWakeResult(
    val status: String = "ok",
)

/**
 * One target's answer sent in `connection.respond`.
 * `toString()` always redacts `env` values so secret credentials are never logged.
 */
@Serializable
data class ConnectionAnswerTarget(
    val name: String,
    val status: ConnectionAnswerStatus,
    val detail: String? = null,
    val env: Map<String, String>? = null,
) {
    override fun toString(): String {
        val redactedEnvKeys = env?.keys?.joinToString(prefix = "[", postfix = "]") ?: "null"
        return "ConnectionAnswerTarget(name=$name, status=$status, detail=$detail, envKeys=$redactedEnvKeys)"
    }
}

/**
 * Card answer sent inside `ConnectionRespondParams.result`.
 * `toString()` masks env values through [ConnectionAnswerTarget.toString].
 */
@Serializable
data class ConnectionAnswer(
    val targets: List<ConnectionAnswerTarget> = emptyList(),
    @SerialName("settled_by") val settledBy: String? = null,
    val said: String? = null,
) {
    override fun toString(): String =
        "ConnectionAnswer(targets=$targets, settledBy=$settledBy, said=${if (said != null) "<present>" else "null"})"
}

@Serializable
data class ConnectionRespondParams(
    val owner: ConnectionOwner,
    @SerialName("op_id") val opId: String,
    val result: ConnectionAnswer,
    val profile: String? = null,
) {
    override fun toString(): String =
        "ConnectionRespondParams(owner=$owner, opId=$opId, result=$result, profile=$profile)"
}

@Serializable
data class ConnectionRespondResult(
    val status: String = "ok",
    val settled: Boolean = false,
)
