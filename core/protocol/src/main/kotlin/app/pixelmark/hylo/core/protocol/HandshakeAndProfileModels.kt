package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class CanonicalClientIdentity(
    val name: String = DEFAULT_NAME,
    val version: String? = null,
    val kind: String? = null,
) {
    /**
     * Normalizes this identity to satisfy `gateway/session_client.py`'s strict wire regex
     * (`name` matches `[a-z0-9][a-z0-9._-]{0,63}`, `version` is 1-64 printable non-whitespace ASCII).
     */
    fun normalizedForGateway(): CanonicalClientIdentity {
        val cleanedName = name.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9._-]"), "-")
            .trimStart('.', '_', '-')
            .take(64)
            .ifBlank { DEFAULT_NAME }
        val cleanedVersion = version?.trim()
            ?.takeIf { candidate ->
                candidate.length in 1..64 && candidate.all { ch -> ch.code in 0x21..0x7E }
            }
        val cleanedKind = kind?.trim()?.take(32)?.takeIf { it.isNotEmpty() }
        return CanonicalClientIdentity(
            name = cleanedName,
            version = cleanedVersion,
            kind = cleanedKind,
        )
    }

    companion object {
        const val DEFAULT_NAME: String = "hylo"
        const val DEFAULT_KIND: String = "webapp"

        fun hylo(
            version: String? = null,
            kind: String = DEFAULT_KIND,
        ): CanonicalClientIdentity = CanonicalClientIdentity(
            name = DEFAULT_NAME,
            version = version,
            kind = kind,
        ).normalizedForGateway()
    }
}

@Serializable
data class ClientCapabilitiesParams(
    @SerialName("server_requests") val serverRequests: Boolean = false,
    @SerialName("desktop_local") val desktopLocal: Boolean = false,
    val client: CanonicalClientIdentity? = null,
)

@Serializable
data class ClientCapabilitiesResult(
    @SerialName("server_requests") val serverRequests: List<String> = emptyList(),
    @SerialName("declines_not_shown") val declinesNotShown: Boolean = false,
    @SerialName("canonical_clarify_batch") val canonicalClarifyBatch: Boolean = false,
    @SerialName("client_activity") val clientActivity: Boolean = false,
    @SerialName("client_activity_connection") val clientActivityConnection: Boolean = false,
    @SerialName("project_sessions_paging") val projectSessionsPaging: Boolean = false,
    @SerialName("device_bridge") val deviceBridge: Boolean = false,
    @SerialName("device_bridge_profiles") val deviceBridgeProfiles: Boolean = false,
    @SerialName("device_bridge_connections") val deviceBridgeConnections: Boolean = false,
)

@Serializable
data class ClientHelloParams(
    val capabilities: ClientCapabilitiesParams? = null,
    @SerialName("replay_epoch") val replayEpoch: String? = null,
    val watermarks: Map<String, Long>? = null,
    @SerialName("session_epochs") val sessionEpochs: Map<String, String>? = null,
    @SerialName("session_profiles") val sessionProfiles: Map<String, String>? = null,
)

@Serializable
data class OpenRequestEntry(
    val id: String,
    val method: String,
    val params: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class CanonicalReplayEvent(
    val type: String,
    @SerialName("session_id") val sessionId: String = "",
    val payload: JsonObject = JsonObject(emptyMap()),
    @SerialName("replay_epoch") val replayEpoch: String = "",
    val seq: Long = 0L,
    @SerialName("authority_epoch") val authorityEpoch: Long? = null,
    @SerialName("execution_generation") val executionGeneration: Long? = null,
    @SerialName("admission_id") val admissionId: String? = null,
)

@Serializable
data class SessionReplaySnapshot(
    @SerialName("session_id") val sessionId: String,
    val events: List<CanonicalReplayEvent> = emptyList(),
    @SerialName("latest_seq") val latestSeq: Long = 0L,
    @SerialName("last_sequence") val lastSequence: Long = 0L,
    val epoch: String = "",
    @SerialName("replay_epoch") val replayEpoch: String = "",
    val truncated: Boolean = false,
    @SerialName("snapshot_required") val snapshotRequired: Boolean = false,
    val count: Int = 0,
    val error: String? = null,
)

@Serializable
data class SessionResumedResult(
    @SerialName("capabilities_result") val capabilitiesResult: ClientCapabilitiesResult = ClientCapabilitiesResult(),
    @SerialName("skin_etag") val skinEtag: String = "",
    @SerialName("per_session_replay") val perSessionReplay: List<SessionReplaySnapshot> = emptyList(),
    @SerialName("open_requests") val openRequests: List<OpenRequestEntry> = emptyList(),
)

@Serializable
class EmptyRpcParams

@Serializable
data class PingResult(
    val pong: Boolean = true,
    val ok: Boolean? = null,
)

@Serializable
data class GatewayCapabilitiesResult(
    @SerialName("per_session_exclusive_submit") val perSessionExclusiveSubmit: Boolean = false,
    @SerialName("resumed_handshake") val resumedHandshake: Boolean = false,
)

@Serializable
data class SessionCreateDescriptor(
    val sources: List<String> = emptyList(),
    val parameters: List<String> = emptyList(),
)

@Serializable
data class RuntimeDescribeResult(
    @SerialName("instance_id") val instanceId: String = "",
    @SerialName("profile_id") val profileId: String = "default",
    @SerialName("authority_epoch") val authorityEpoch: Long = 0L,
    val capabilities: List<String> = emptyList(),
    @SerialName("session_create") val sessionCreate: SessionCreateDescriptor = SessionCreateDescriptor(),
    val skin: SkinPayload? = null,
)

@Serializable
data class ProfilesListParams(
    val profile: String? = null,
    @SerialName("include_sessions") val includeSessions: Boolean? = null,
)

@Serializable
data class ProfileCanonicalSession(
    val id: String = "",
    @SerialName("resolved_id") val resolvedId: String? = null,
    @SerialName("root_title") val rootTitle: String? = null,
    val title: String = "",
    val preview: String = "",
    @SerialName("started_at") val startedAt: Double? = null,
    @SerialName("last_active") val lastActive: Double? = null,
    @SerialName("message_count") val messageCount: Int = 0,
    @SerialName("live_message_count") val liveMessageCount: Int? = null,
)

@Serializable
data class ProfileDescriptor(
    val name: String,
    val path: String = "",
    @SerialName("is_default") val isDefault: Boolean = false,
    val model: String? = null,
    val provider: String? = null,
    val description: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("bot_title") val botTitle: String = "",
    @SerialName("skill_count") val skillCount: Int = 0,
    @SerialName("has_env") val hasEnv: Boolean = false,
    @SerialName("has_avatar") val hasAvatar: Boolean = false,
    @SerialName("gateway_running") val gatewayRunning: Boolean = false,
    @SerialName("canonical_session") val canonicalSession: ProfileCanonicalSession? = null,
    @SerialName("last_session") val lastSession: ProfileCanonicalSession? = null,
)

@Serializable
data class ProfilesListResult(
    val profiles: List<ProfileDescriptor> = emptyList(),
    @SerialName("bot_mode_protocol") val botModeProtocol: Boolean = true,
    @SerialName("install_id") val installId: String = "",
)
