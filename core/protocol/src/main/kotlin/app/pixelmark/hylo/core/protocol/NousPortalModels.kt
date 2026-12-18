package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.util.Base64

object NousPortalDefaults {
    const val DEFAULT_PORTAL_URL: String = "https://portal.nousresearch.com"
    const val DEFAULT_INFERENCE_URL: String = "https://inference-api.nousresearch.com/v1"
    const val DEFAULT_CLIENT_ID: String = "hermes-cli"
    const val SCOPE_INFERENCE_INVOKE: String = "inference:invoke"
    const val SCOPE_CLOUD_AGENTS_MANAGE: String = "cloud_agents:manage"
    const val DEFAULT_LOGIN_SCOPE: String = "$SCOPE_INFERENCE_INVOKE $SCOPE_CLOUD_AGENTS_MANAGE"
    const val GRANT_TYPE_DEVICE_CODE: String = "urn:ietf:params:oauth:grant-type:device_code"
    const val GRANT_TYPE_TOKEN_EXCHANGE: String = "urn:ietf:params:oauth:grant-type:token-exchange"
    const val TOKEN_TYPE_ACCESS_TOKEN: String = "urn:ietf:params:oauth:token-type:access_token"
}

@Serializable
data class NousDeviceCodeResponse(
    @SerialName("device_code") val deviceCode: String = "",
    @SerialName("user_code") val userCode: String = "",
    @SerialName("verification_uri") val verificationUri: String = "",
    @SerialName("verification_uri_complete") val verificationUriComplete: String = "",
    @SerialName("expires_in") val expiresIn: Int = 600,
    val interval: Int = 2,
) {
    override fun toString(): String =
        "NousDeviceCodeResponse(deviceCode=[REDACTED], userCode=$userCode, verificationUri=$verificationUri, expiresIn=$expiresIn, interval=$interval)"
}

@Serializable
data class NousOAuthTokenResponse(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_in") val expiresIn: Long? = null,
    @SerialName("refresh_token_expires_in") val refreshTokenExpiresIn: Long? = null,
    val scope: String = "",
    @SerialName("inference_base_url") val inferenceBaseUrl: String? = null,
) {
    override fun toString(): String =
        "NousOAuthTokenResponse(accessToken=[REDACTED], refreshToken=[REDACTED], tokenType=$tokenType, expiresIn=$expiresIn, scope=$scope)"
}

@Serializable
data class NousOAuthErrorResponse(
    val error: String = "",
    @SerialName("error_description") val errorDescription: String = "",
    val message: String = "",
    @SerialName("minBalanceUsd") val minBalanceUsd: Double? = null,
    @SerialName("retryAfterSeconds") val retryAfterSeconds: Int? = null,
)

@Serializable
data class NousPortalOrg(
    val id: String = "",
    val slug: String? = null,
    val name: String = "",
    val isPersonal: Boolean = false,
    val role: String = "MEMBER",
) {
    val displayTitle: String
        get() = name.trim().ifBlank { slug?.trim()?.takeIf { it.isNotEmpty() } ?: id }
}

@Serializable
data class NousCloudAgent(
    val id: String = "",
    val name: String = "",
    val status: String = "unknown",
    val dashboardUrl: String? = null,
    val dashboardGatewayState: String = "unknown",
    val isSleeping: Boolean? = null,
    val health: String = "UNKNOWN",
    val lastError: String? = null,
    val statusChangedAt: String? = null,
) {
    val displayName: String
        get() = name.trim().ifBlank { id }

    val isRunning: Boolean
        get() = status.equals("RUNNING", ignoreCase = true) && isSleeping != true

    val isAsleep: Boolean
        get() = isSleeping == true || !status.equals("RUNNING", ignoreCase = true)

    val hasDashboardUrl: Boolean
        get() = !dashboardUrl.isNullOrBlank()

    fun statusBadgeLabel(): String = when {
        isSleeping == true -> "Asleep"
        status.equals("RUNNING", ignoreCase = true) -> "Running"
        status.equals("STARTING", ignoreCase = true) ||
            status.equals("PROVISIONING", ignoreCase = true) -> "Starting"
        status.equals("STOPPED", ignoreCase = true) -> "Stopped"
        status.isNotBlank() && !status.equals("unknown", ignoreCase = true) ->
            status.lowercase().replaceFirstChar { it.uppercase() }
        else -> "Unknown"
    }
}

@Serializable
data class NousPortalAgentsResponse(
    val agents: List<NousCloudAgent> = emptyList(),
    val org: NousPortalOrg? = null,
    val error: String? = null,
    val orgs: List<NousPortalOrg> = emptyList(),
    val message: String? = null,
)

@Serializable
data class NousPortalSingleAgentResponse(
    val agent: NousCloudAgent? = null,
)

data class NousPortalJwtClaims(
    val sub: String = "",
    val email: String = "",
    val name: String = "",
    val orgId: String = "",
    val scope: String = "",
    val expEpochSeconds: Long? = null,
    val sid: String = "",
) {
    val displayLabel: String
        get() = email.trim().ifBlank {
            name.trim().ifBlank { sub.trim() }
        }
}

fun decodeNousJwtClaims(jwt: String): NousPortalJwtClaims {
    val parts = jwt.trim().split('.')
    if (parts.size < 2 || parts[1].isBlank()) return NousPortalJwtClaims()
    return runCatching {
        val decodedBytes = Base64.getUrlDecoder().decode(parts[1])
        val jsonObj = HyloJson.parseToJsonElement(decodedBytes.toString(Charsets.UTF_8)) as? JsonObject
            ?: return NousPortalJwtClaims()
        val orgElement: JsonElement? = jsonObj["org_id"] ?: jsonObj["org"]
        val resolvedOrgId = when (orgElement) {
            is JsonPrimitive -> orgElement.contentOrNull.orEmpty()
            is JsonObject -> (orgElement["id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            else -> ""
        }
        val expValue = (jsonObj["exp"] as? JsonPrimitive)?.longOrNull
            ?: (jsonObj["exp"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toLong()
        val scopeElement = jsonObj["scope"] ?: jsonObj["scp"]
        val resolvedScope = when (scopeElement) {
            is JsonPrimitive -> scopeElement.contentOrNull.orEmpty()
            else -> ""
        }
        NousPortalJwtClaims(
            sub = (jsonObj["sub"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            email = (jsonObj["email"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            name = (jsonObj["name"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            orgId = resolvedOrgId,
            scope = resolvedScope,
            expEpochSeconds = expValue,
            sid = (jsonObj["sid"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
        )
    }.getOrElse { NousPortalJwtClaims() }
}

// ── Gateway-hosted OAuth & Cloud Machines DTOs (`/api/providers/oauth/*`, `/api/cloud/machines`) ───

@Serializable
data class GatewayOAuthProviderStatus(
    @SerialName("logged_in") val loggedIn: Boolean = false,
    @SerialName("account_email") val accountEmail: String? = null,
    @SerialName("plan_name") val planName: String? = null,
    @SerialName("grant_expires_at") val grantExpiresAt: String? = null,
    @SerialName("grant_expiring") val grantExpiring: Boolean = false,
    @SerialName("token_preview") val tokenPreview: String? = null,
    val source: String? = null,
    @SerialName("source_label") val sourceLabel: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("has_refresh_token") val hasRefreshToken: Boolean = false,
    @SerialName("free_tier") val freeTier: Boolean = false,
    @SerialName("account_tier") val accountTier: String? = null,
    val inherited: Boolean = false,
    val error: String? = null,
) {
    val resolvedPlanLabel: String?
        get() = planName?.trim()?.takeIf { it.isNotEmpty() }
            ?: accountTier?.trim()?.takeIf { it.isNotEmpty() }?.let { tier ->
                tier.replaceFirstChar { ch -> ch.uppercase() }
            }
            ?: if (freeTier) "Free Tier" else null
}

@Serializable
data class GatewayOAuthProviderItem(
    val id: String = "",
    val name: String = "",
    val flow: String = "",
    val disconnectable: Boolean = false,
    @SerialName("disconnect_hint") val disconnectHint: String? = null,
    val status: GatewayOAuthProviderStatus = GatewayOAuthProviderStatus(),
)

@Serializable
data class GatewayOAuthProvidersListResponse(
    val providers: List<GatewayOAuthProviderItem> = emptyList(),
)

@Serializable
data class GatewayOAuthStartResponse(
    @SerialName("session_id") val sessionId: String = "",
    val flow: String = "",
    @SerialName("user_code") val userCode: String? = null,
    @SerialName("verification_url") val verificationUrl: String? = null,
    @SerialName("auth_url") val authUrl: String? = null,
    @SerialName("expires_in") val expiresIn: Int = 600,
    @SerialName("poll_interval") val pollInterval: Int = 2,
) {
    val launchUrl: String?
        get() = verificationUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: authUrl?.trim()?.takeIf { it.isNotEmpty() }
}

@Serializable
data class GatewayOAuthPollResponse(
    @SerialName("session_id") val sessionId: String = "",
    val status: String = "pending",
    @SerialName("error_message") val errorMessage: String? = null,
    @SerialName("expires_at") val expiresAt: Double? = null,
    val reason: String? = null,
    @SerialName("account_email") val accountEmail: String? = null,
    val model: String? = null,
    val retryable: Boolean? = null,
    @SerialName("retry_after") val retryAfter: Int? = null,
)

@Serializable
data class GatewayCloudMachineItem(
    val id: String = "",
    val name: String = "",
    val status: String = "unknown",
    val dashboardUrl: String? = null,
    val health: String = "UNKNOWN",
    val isSleeping: Boolean? = null,
    val accountId: String? = null,
    val connectionId: String? = null,
    val missing: Boolean = false,
    val self: Boolean = false,
    val asleep: Boolean = false,
)

@Serializable
data class GatewayCloudAccountInfo(
    val id: String = "",
    val userId: String? = null,
    val label: String? = null,
    val org: NousPortalOrg? = null,
    val canCreate: Boolean = false,
    val canConnect: Boolean = true,
)

@Serializable
data class GatewayCloudAccountGroup(
    val account: GatewayCloudAccountInfo? = null,
    val machines: List<GatewayCloudMachineItem> = emptyList(),
    val state: String = "idle",
    val error: String? = null,
    val errorCode: String? = null,
)

@Serializable
data class GatewayCloudMachinesResponse(
    val portalBaseUrl: String? = null,
    val accounts: List<GatewayCloudAccountGroup> = emptyList(),
)
