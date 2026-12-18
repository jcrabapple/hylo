package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class AuthKind {
    NATIVE_PKCE,
    SESSION_TOKEN,
    LOOPBACK_OPEN,
    NOUS_CLOUD_PASS,
}

@Serializable
data class GatewayStatusResponse(
    val version: String = "",
    @SerialName("release_date") val releaseDate: String = "",
    @SerialName("gateway_running") val gatewayRunning: Boolean = false,
    @SerialName("gateway_state") val gatewayState: String = "",
    val overall: String? = null,
    @SerialName("auth_required") val authRequired: Boolean = false,
    @SerialName("auth_providers") val authProviders: List<String> = emptyList(),
    @SerialName("auth_flows") val authFlows: List<String> = emptyList(),
    @SerialName("active_sessions") val activeSessions: Int? = null,
    @SerialName("active_agents") val activeAgents: Int? = null,
    @SerialName("gateway_busy") val gatewayBusy: Boolean? = null,
    @SerialName("install_id") val installId: String? = null,
)

@Serializable
data class AuthProviderDescriptor(
    val name: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("supports_password") val supportsPassword: Boolean = false,
)

@Serializable
data class AuthProvidersResponse(
    val providers: List<AuthProviderDescriptor> = emptyList(),
)

@Serializable
data class NativeTokenRequest(
    val code: String,
    @SerialName("code_verifier") val codeVerifier: String,
) {
    override fun toString(): String =
        "NativeTokenRequest(code=[REDACTED], codeVerifier=[REDACTED])"
}

@Serializable
data class NativeRefreshRequest(
    @SerialName("refresh_token") val refreshToken: String,
    val provider: String = "",
) {
    override fun toString(): String =
        "NativeRefreshRequest(refreshToken=[REDACTED], provider=$provider)"
}

@Serializable
data class NativeTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_at") val expiresAt: Double = 0.0,
    val provider: String = "",
    @SerialName("user_id") val userId: String = "",
) {
    val expiresAtEpochSeconds: Long
        get() = expiresAt.toLong()

    override fun toString(): String =
        "NativeTokenResponse(accessToken=[REDACTED], refreshToken=[REDACTED], tokenType=$tokenType, expiresAt=$expiresAt, provider=$provider, userId=$userId)"
}

@Serializable
data class AuthMeResponse(
    @SerialName("user_id") val userId: String,
    val email: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("org_id") val orgId: String = "",
    val provider: String = "",
    @SerialName("expires_at") val expiresAt: Double = 0.0,
) {
    val expiresAtEpochSeconds: Long
        get() = expiresAt.toLong()
}

@Serializable
data class WsTicketResponse(
    val ticket: String,
    @SerialName("ttl_seconds") val ttlSeconds: Int = 30,
) {
    override fun toString(): String =
        "WsTicketResponse(ticket=[REDACTED], ttlSeconds=$ttlSeconds)"
}

@Serializable
data class AuthErrorResponse(
    val error: String = "",
    val detail: String = "",
)
