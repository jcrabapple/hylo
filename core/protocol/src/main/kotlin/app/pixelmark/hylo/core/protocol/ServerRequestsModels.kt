package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

object ServerRequestMethods {
    const val APPROVAL: String = "approval"
    const val CLARIFY: String = "clarify"
    const val SUDO: String = "sudo"
    const val SECRET: String = "secret"
    const val VAULT_CODE: String = "vault.code"
    const val VAULT_UNLOCK: String = "vault.unlock_prompt"
    const val VAULT_SAVE_LOGIN: String = "vault.save_login"
    const val BROWSER_HANDOFF: String = "browser.handoff"

    val SUPPORTED_WAVE2_METHODS: Set<String> = setOf(
        APPROVAL,
        CLARIFY,
        SUDO,
        SECRET,
        VAULT_CODE,
        VAULT_UNLOCK,
        VAULT_SAVE_LOGIN,
        BROWSER_HANDOFF,
    )

    val SUPPORTED_SERVER_REQUEST_METHODS: Set<String>
        get() = SUPPORTED_WAVE2_METHODS
}

@Serializable
enum class ApprovalChoice(val wireValue: String) {
    @SerialName("once")
    ONCE("once"),

    @SerialName("session")
    SESSION("session"),

    @SerialName("always")
    ALWAYS("always"),

    @SerialName("deny")
    DENY("deny");

    companion object {
        val DISPLAY_ORDER: List<ApprovalChoice> = listOf(ONCE, SESSION, ALWAYS, DENY)

        fun fromWireOrNull(raw: String): ApprovalChoice? = when (raw.trim().lowercase()) {
            "once" -> ONCE
            "session" -> SESSION
            "always" -> ALWAYS
            "deny" -> DENY
            else -> null
        }
    }
}

@Serializable
enum class ApprovalKind {
    @SerialName("command")
    COMMAND,

    @SerialName("access")
    ACCESS,

    @SerialName("network")
    NETWORK,

    @SerialName("schedule")
    SCHEDULE,

    @SerialName("schedule_edit")
    SCHEDULE_EDIT;

    companion object {
        fun fromWireOrNull(raw: String): ApprovalKind? = when (raw.trim().lowercase()) {
            "command" -> COMMAND
            "access" -> ACCESS
            "network" -> NETWORK
            "schedule" -> SCHEDULE
            "schedule_edit" -> SCHEDULE_EDIT
            else -> null
        }
    }
}

@Serializable
enum class ApprovalAccessLevel {
    @SerialName("read")
    READ,

    @SerialName("read_write")
    READ_WRITE,
}

/**
 * Tolerant serializer for `ApprovalRequestParams.choices` that preserves recognized choices and
 * drops unknown wire values instead of throwing `SerializationException` (which `HyloJson`
 * `coerceInputValues` does not catch inside `List<Enum>`).
 */
object TolerantApprovalChoiceListSerializer : KSerializer<List<ApprovalChoice>> {
    private val stringListSerializer = ListSerializer(String.serializer())
    override val descriptor: SerialDescriptor = stringListSerializer.descriptor

    override fun serialize(encoder: Encoder, value: List<ApprovalChoice>) {
        stringListSerializer.serialize(encoder, value.map { it.wireValue })
    }

    override fun deserialize(decoder: Decoder): List<ApprovalChoice> {
        if (decoder is JsonDecoder) {
            val element = decoder.decodeJsonElement()
            if (element !is JsonArray) return emptyList()
            return element.mapNotNull { item ->
                val raw = (item as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
                ApprovalChoice.fromWireOrNull(raw)
            }
        }
        return stringListSerializer.deserialize(decoder).mapNotNull { ApprovalChoice.fromWireOrNull(it) }
    }
}

@Serializable
data class ApprovalRequestParams(
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("request_id") val requestId: String = "",
    val command: String = "",
    val description: String = "",
    @Serializable(with = TolerantApprovalChoiceListSerializer::class)
    val choices: List<ApprovalChoice> = emptyList(),
    @SerialName("allow_permanent") val allowPermanent: Boolean? = null,
    @SerialName("allow_session") val allowSession: Boolean? = null,
    @SerialName("smart_denied") val smartDenied: Boolean? = null,
    @SerialName("tool_name") val toolName: String? = null,
    @SerialName("gateway_session_id") val sessionIdHint: String? = null,
    val kind: ApprovalKind? = null,
    val path: String? = null,
    val access: ApprovalAccessLevel? = null,
    val host: String? = null,
    val label: String? = null,
    val risk: String? = null,
) {
    /**
     * Per `server_requests.py::ApprovalRequestParams._names_its_folder_or_site`, an `access`
     * request without a `path` or a `network` request without a `host` must be rejected by the
     * client with an error instead of showing an invalid card.
     */
    fun hasRequiredTarget(): Boolean = when (kind) {
        ApprovalKind.ACCESS -> !path.isNullOrBlank()
        ApprovalKind.NETWORK -> !host.isNullOrBlank()
        ApprovalKind.COMMAND, ApprovalKind.SCHEDULE, ApprovalKind.SCHEDULE_EDIT, null -> true
    }

    /**
     * Single source of truth for whether an approval request requires in-app review / arming
     * and must never expose one-tap notification actions (`W6`).
     */
    fun isHighRiskApproval(): Boolean =
        smartDenied == true || risk?.lowercase() in HIGH_RISK_LEVELS

    /**
     * Deterministic summary of the standing rule created when the user confirms `Always`.
     */
    fun standingRuleScopeSummary(profileName: String): String {
        val cleanProfile = profileName.trim().ifBlank { "default" }
        val target = when (kind) {
            ApprovalKind.NETWORK -> {
                val targetHost = host?.trim()?.takeIf { it.isNotEmpty() }
                    ?: command.trim().ifBlank { description.trim().ifBlank { "*" } }
                "NETWORK $targetHost"
            }
            ApprovalKind.ACCESS -> {
                val mode = if (access == ApprovalAccessLevel.READ_WRITE) "read & write" else "read"
                val targetPath = path?.trim()?.takeIf { it.isNotEmpty() }
                    ?: command.trim().ifBlank { description.trim().ifBlank { "*" } }
                "ACCESS $targetPath ($mode)"
            }
            ApprovalKind.SCHEDULE, ApprovalKind.SCHEDULE_EDIT -> {
                val targetSchedule = label?.trim()?.takeIf { it.isNotEmpty() }
                    ?: command.trim().ifBlank { description.trim().ifBlank { "schedule" } }
                "SCHEDULE $targetSchedule"
            }
            ApprovalKind.COMMAND, null -> {
                val targetCommand = command.trim().ifBlank {
                    description.trim().ifBlank { toolName?.trim().orEmpty().ifBlank { "*" } }
                }
                "COMMAND $targetCommand"
            }
        }
        return "$target for @$cleanProfile"
    }

    companion object {
        private val HIGH_RISK_LEVELS = setOf("high", "critical", "destructive", "danger")
    }
}

@Serializable
data class ApprovalResult(
    val choice: ApprovalChoice,
    val all: Boolean? = null,
    val reason: String? = null,
)

/**
 * Canonical gateway `approval.respond` RPC params (`gateway/session_controls.py::respond`).
 * Exact key set required by the server: `{session_id, execution_generation, prompt_id, choice}`
 * plus optional `profile` for sibling-profile routing (stripped server-side for `_PROFILE_IMPLICIT`).
 */
@Serializable
data class CanonicalApprovalRespondParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("execution_generation") val executionGeneration: Long,
    @SerialName("prompt_id") val promptId: String,
    val choice: String,
    val profile: String? = null,
)

/**
 * Canonical gateway `clarify.respond` RPC params (`gateway/session_controls.py::respond_clarify`).
 * Empty string `answer` is the documented skip.
 */
@Serializable
data class CanonicalClarifyRespondParams(
    @SerialName("session_id") val sessionId: String,
    @SerialName("execution_generation") val executionGeneration: Long,
    @SerialName("prompt_id") val promptId: String,
    val answer: String,
    val profile: String? = null,
)

@Serializable
data class PromptResponseResult(
    val status: String = "resolved",
    @SerialName("prompt_id") val promptId: String = "",
)

@Serializable
data class ClarifyQuestion(
    val qid: String = "",
    val question: String = "",
    val choices: List<String>? = null,
    @SerialName("multi_select") val multiSelect: Boolean = false,
)

@Serializable
data class ClarifyRequestParams(
    @SerialName("session_id") val sessionId: String = "",
    val questions: List<ClarifyQuestion> = emptyList(),
    val answers: Map<String, String?>? = null,
    val owner: String? = null,
)

@Serializable
data class ClarifyResult(
    val answers: Map<String, String?>? = null,
    val outcome: String? = null,
)

@Serializable
data class SudoRequestParams(
    @SerialName("session_id") val sessionId: String = "",
    val command: String = "",
)

@Serializable
data class SecretRequestParams(
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("env_var") val envVar: String = "",
    val prompt: String = "",
    val metadata: JsonObject? = null,
)

@Serializable
data class VaultCodeRequestParams(
    @SerialName("session_id") val sessionId: String = "",
    val site: String? = null,
    val hint: String? = null,
)

@Serializable
data class VaultUnlockRequestParams(
    @SerialName("session_id") val sessionId: String = "",
    val backend: String = "",
    @SerialName("display_name") val displayName: String = "",
)

@Serializable
data class VaultSaveLoginRequestParams(
    @SerialName("session_id") val sessionId: String = "",
    val origin: String = "",
    val site: String = "",
)

@Serializable
data class BrowserHandoffRequestParams(
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("browser_session_id") val browserSessionId: String = "",
    val profile: String? = null,
    val reason: String = "",
    val category: String = "auth",
    val url: String = "",
    val origin: String = "",
    @SerialName("viewport_width") val viewportWidth: Int = 1280,
    @SerialName("viewport_height") val viewportHeight: Int = 800,
    @SerialName("expires_at_epoch_s") val expiresAtEpochSeconds: Long? = null,
) {
    val displayOrigin: String
        get() = origin.trim().ifBlank { url.trim().ifBlank { browserSessionId.trim() } }
}

@Serializable
data class BrowserHandoffResult(
    val outcome: String = OUTCOME_COMPLETED,
    val note: String? = null,
    @SerialName("save_to_vault") val saveToVault: Boolean = false,
) {
    companion object {
        const val OUTCOME_COMPLETED: String = "completed"
        const val OUTCOME_CANCELLED: String = "cancelled"
        const val OUTCOME_TIMED_OUT: String = "timed_out"
    }
}

/**
 * Answer payload for one-string `sudo`, `secret`, and `vault.*` prompts (`W2-D8`, `W2-D10`).
 * `toString()` always masks `value` to `[REDACTED]`.
 */
@Serializable
data class ValueResult(
    val value: String,
) {
    override fun toString(): String = "ValueResult(value=[REDACTED])"
}

/**
 * Structured `{identifier, password}` answer encoded inside [ValueResult] for `vault.save_login` (`W2-D8`, `W2-D10`).
 * Both credentials are masked to `[REDACTED]` in `toString()`.
 */
@Serializable
data class VaultSaveLoginAnswer(
    val identifier: String,
    val password: String,
) {
    fun toValueResult(json: Json = HyloJson): ValueResult =
        ValueResult(value = json.encodeToString(serializer(), this))

    override fun toString(): String =
        "VaultSaveLoginAnswer(identifier=[REDACTED], password=[REDACTED])"
}

@Serializable
data class RequestAnswerParams(
    val id: String,
    val result: JsonObject,
    val profile: String? = null,
)

@Serializable
data class RequestAnswerResult(
    val status: String = "ok",
)

sealed interface ServerRequestPayload {
    val method: String
    val sessionId: String

    data class Approval(
        val params: ApprovalRequestParams,
    ) : ServerRequestPayload {
        override val method: String = ServerRequestMethods.APPROVAL
        override val sessionId: String
            get() = params.sessionId
    }

    data class Clarify(
        val params: ClarifyRequestParams,
    ) : ServerRequestPayload {
        override val method: String = ServerRequestMethods.CLARIFY
        override val sessionId: String
            get() = params.sessionId
    }

    data class Sudo(
        val params: SudoRequestParams,
    ) : ServerRequestPayload {
        override val method: String = ServerRequestMethods.SUDO
        override val sessionId: String
            get() = params.sessionId
    }

    data class Secret(
        val params: SecretRequestParams,
    ) : ServerRequestPayload {
        override val method: String = ServerRequestMethods.SECRET
        override val sessionId: String
            get() = params.sessionId
    }

    data class VaultCode(
        val params: VaultCodeRequestParams,
    ) : ServerRequestPayload {
        override val method: String = ServerRequestMethods.VAULT_CODE
        override val sessionId: String
            get() = params.sessionId
    }

    data class VaultUnlock(
        val params: VaultUnlockRequestParams,
    ) : ServerRequestPayload {
        override val method: String = ServerRequestMethods.VAULT_UNLOCK
        override val sessionId: String
            get() = params.sessionId
    }

    data class VaultSaveLogin(
        val params: VaultSaveLoginRequestParams,
    ) : ServerRequestPayload {
        override val method: String = ServerRequestMethods.VAULT_SAVE_LOGIN
        override val sessionId: String
            get() = params.sessionId
    }

    data class BrowserHandoff(
        val params: BrowserHandoffRequestParams,
    ) : ServerRequestPayload {
        override val method: String = ServerRequestMethods.BROWSER_HANDOFF
        override val sessionId: String
            get() = params.sessionId
    }

    data class Unsupported(
        override val method: String,
        override val sessionId: String = "",
        val rawParams: JsonObject = JsonObject(emptyMap()),
    ) : ServerRequestPayload
}

fun decodeServerRequestPayload(
    method: String,
    params: JsonObject,
    json: Json = HyloJson,
): ServerRequestPayload {
    val fallbackSessionId = (params["session_id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    return runCatching {
        when (method) {
            ServerRequestMethods.APPROVAL -> ServerRequestPayload.Approval(
                params = json.decodeFromJsonElement(ApprovalRequestParams.serializer(), params),
            )
            ServerRequestMethods.CLARIFY -> ServerRequestPayload.Clarify(
                params = json.decodeFromJsonElement(ClarifyRequestParams.serializer(), params),
            )
            ServerRequestMethods.SUDO -> ServerRequestPayload.Sudo(
                params = json.decodeFromJsonElement(SudoRequestParams.serializer(), params),
            )
            ServerRequestMethods.SECRET -> ServerRequestPayload.Secret(
                params = json.decodeFromJsonElement(SecretRequestParams.serializer(), params),
            )
            ServerRequestMethods.VAULT_CODE -> ServerRequestPayload.VaultCode(
                params = json.decodeFromJsonElement(VaultCodeRequestParams.serializer(), params),
            )
            ServerRequestMethods.VAULT_UNLOCK -> ServerRequestPayload.VaultUnlock(
                params = json.decodeFromJsonElement(VaultUnlockRequestParams.serializer(), params),
            )
            ServerRequestMethods.VAULT_SAVE_LOGIN -> ServerRequestPayload.VaultSaveLogin(
                params = json.decodeFromJsonElement(VaultSaveLoginRequestParams.serializer(), params),
            )
            ServerRequestMethods.BROWSER_HANDOFF -> ServerRequestPayload.BrowserHandoff(
                params = json.decodeFromJsonElement(BrowserHandoffRequestParams.serializer(), params),
            )
            else -> ServerRequestPayload.Unsupported(
                method = method,
                sessionId = fallbackSessionId,
                rawParams = params,
            )
        }
    }.getOrElse {
        ServerRequestPayload.Unsupported(
            method = method,
            sessionId = fallbackSessionId,
            rawParams = params,
        )
    }
}
