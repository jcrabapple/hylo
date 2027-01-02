package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Push registration request sent to the paired Hermes Gateway (`POST /api/push/register`)
 * carrying the UnifiedPush HTTPS endpoint and RFC 8291 P-256 E2EE key material.
 */
@Serializable
data class GatewayPushRegistrationRequest(
    val transport: String = TRANSPORT_UNIFIED_PUSH,
    val endpoint: String,
    val p256dh: String,
    val auth: String,
    @SerialName("device_id") val deviceId: String? = null,
    val platform: String = "android",
) {
    companion object {
        const val TRANSPORT_UNIFIED_PUSH: String = "unifiedpush"
    }
}

/**
 * Acknowledgement returned by Hermes Gateway for push registration / unregistration.
 */
@Serializable
data class GatewayPushRegistrationResponse(
    val ok: Boolean = true,
    @SerialName("device_id") val deviceId: String? = null,
    @SerialName("push_crypto") val pushCrypto: String = "aes128gcm",
)

/**
 * Decrypted RFC 8291 (`aes128gcm`) display payload pushed by Hermes Gateway over UnifiedPush / ntfy.
 *
 * Covers live chat replies, tool approvals, routine alerts, and routine approvals so Hylo can post
 * lockscreen-redacted (`VISIBILITY_PRIVATE`) notifications with inline shade actions while closed.
 */
@Serializable
data class GatewayPushPayloadDto(
    val v: Int = 1,
    val source: String = SOURCE_GATEWAY,
    @SerialName("event_id") val eventId: String = "",
    val kind: String,
    @SerialName("machine_id") val machineId: String? = null,
    @SerialName("profile") val profileName: String = "default",
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("request_id") val requestId: String? = null,
    val title: String = "",
    val text: String = "",
    val command: String? = null,
    val description: String? = null,
    val risk: String? = null,
    @SerialName("smart_denied") val smartDenied: Boolean? = null,
    @SerialName("tool_name") val toolName: String? = null,
    @SerialName("routine_key") val routineKey: String? = null,
    @SerialName("routine_name") val routineName: String? = null,
    @SerialName("is_failure") val isFailure: Boolean = false,
    val ts: Long = 0L,
) {
    companion object {
        const val SOURCE_GATEWAY: String = "gateway"

        const val KIND_APPROVAL: String = "approval"
        const val KIND_TOOL_APPROVAL: String = "tool_approval"
        const val KIND_ROUTINE_APPROVAL: String = "routine_approval"
        const val KIND_CHAT_REPLY: String = "chat_reply"
        const val KIND_MESSAGE_COMPLETE: String = "message.complete"
        const val KIND_ROUTINE: String = "routine"
        const val KIND_ROUTINE_ALERT: String = "routine_alert"

        val ALL_GATEWAY_KINDS: Set<String> = setOf(
            KIND_APPROVAL,
            KIND_TOOL_APPROVAL,
            KIND_ROUTINE_APPROVAL,
            KIND_CHAT_REPLY,
            KIND_MESSAGE_COMPLETE,
            KIND_ROUTINE,
            KIND_ROUTINE_ALERT,
        )
    }
}
