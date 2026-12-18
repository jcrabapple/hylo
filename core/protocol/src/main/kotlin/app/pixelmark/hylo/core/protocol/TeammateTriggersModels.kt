package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * Structured event predicate for `event_triggers_v1` (Teammate Mode Phase 3A).
 */
@Serializable
data class EventTriggerFilter(
    @SerialName("sender_glob") val senderGlob: String? = null,
    @SerialName("subject_contains") val subjectContains: String? = null,
    @SerialName("event_type") val eventType: String? = null,
    val repo: String? = null,
    val branch: String? = null,
) {
    val isEmpty: Boolean
        get() = senderGlob.isNullOrBlank() &&
            subjectContains.isNullOrBlank() &&
            eventType.isNullOrBlank() &&
            repo.isNullOrBlank() &&
            branch.isNullOrBlank()

    fun summary(): String {
        val parts = buildList {
            if (!eventType.isNullOrBlank()) add("event=${eventType.trim()}")
            if (!senderGlob.isNullOrBlank()) add("sender=${senderGlob.trim()}")
            if (!subjectContains.isNullOrBlank()) add("subject~\"${subjectContains.trim()}\"")
            if (!repo.isNullOrBlank()) add("repo=${repo.trim()}")
            if (!branch.isNullOrBlank()) add("branch=${branch.trim()}")
        }
        return if (parts.isEmpty()) "Match all events" else parts.joinToString(" · ")
    }
}

@Serializable
data class EventTriggerItem(
    val id: String = "",
    val name: String = "",
    val source: String = SOURCE_WEBHOOK,
    val profile: String = "default",
    val enabled: Boolean = true,
    @SerialName("filter_expr") val filterExpr: EventTriggerFilter = EventTriggerFilter(),
    val prompt: String = "",
    val skills: List<String> = emptyList(),
    val deliver: String = "teammate",
    @SerialName("cooldown_s") val cooldownSeconds: Int = 60,
    @SerialName("max_runs_per_day") val maxRunsPerDay: Int = 25,
    @SerialName("runs_today") val runsToday: Int = 0,
    @SerialName("last_triggered_at") val lastTriggeredAt: String? = null,
    @SerialName("last_status") val lastStatus: String? = null,
    @SerialName("last_error") val lastError: String? = null,
    @SerialName("webhook_url") val webhookUrl: String? = null,
    @SerialName("has_signing_secret") val hasSigningSecret: Boolean = false,
    @SerialName("signing_secret") val signingSecret: String? = null,
) {
    val displayTitle: String
        get() = name.trim().ifBlank { id.ifBlank { "Untitled trigger" } }

    val sourceDisplayLabel: String
        get() = source.trim().uppercase().ifBlank { "WEBHOOK" }

    val effectiveProfile: String
        get() = profile.trim().ifBlank { "default" }

    override fun toString(): String = buildString {
        append("EventTriggerItem(id=").append(id)
        append(", name=").append(name)
        append(", source=").append(source)
        append(", profile=").append(profile)
        append(", enabled=").append(enabled)
        append(", deliver=").append(deliver)
        append(", runsToday=").append(runsToday).append('/').append(maxRunsPerDay)
        if (!signingSecret.isNullOrBlank()) {
            append(", signingSecret=[REDACTED]")
        }
        append(')')
    }

    companion object {
        const val SOURCE_WEBHOOK: String = "webhook"
        const val SOURCE_EMAIL: String = "email"
        const val SOURCE_GITHUB: String = "github"
        const val SOURCE_INBOX: String = "inbox"

        val SUPPORTED_SOURCES: List<String> = listOf(
            SOURCE_WEBHOOK,
            SOURCE_EMAIL,
            SOURCE_GITHUB,
            SOURCE_INBOX,
        )
    }
}

@Serializable
data class EventTriggersListResponse(
    val triggers: List<EventTriggerItem> = emptyList(),
)

@Serializable
data class EventTriggerUpsertRequest(
    val name: String,
    val source: String = EventTriggerItem.SOURCE_WEBHOOK,
    val profile: String = "default",
    val enabled: Boolean = true,
    @SerialName("filter_expr") val filterExpr: EventTriggerFilter = EventTriggerFilter(),
    val prompt: String = "",
    val skills: List<String> = emptyList(),
    val deliver: String = "teammate",
    @SerialName("cooldown_s") val cooldownSeconds: Int = 60,
    @SerialName("max_runs_per_day") val maxRunsPerDay: Int = 25,
)

@Serializable
data class EventTriggerTestRequest(
    @SerialName("sample_payload") val samplePayload: JsonObject,
)

@Serializable
data class EventTriggerTestResponse(
    val matched: Boolean = false,
    @SerialName("rendered_prompt") val renderedPrompt: String = "",
    val reason: String = "",
)

@Serializable
data class EventTriggerDeliveryItem(
    val id: String = "",
    val status: String = "",
    @SerialName("received_at") val receivedAt: String? = null,
    val summary: String = "",
    val reason: String = "",
    @SerialName("run_session_id") val runSessionId: String? = null,
)

@Serializable
data class EventTriggerDeliveriesResponse(
    val deliveries: List<EventTriggerDeliveryItem> = emptyList(),
)

@Serializable
data class EventTriggerRotateSecretResponse(
    @SerialName("signing_secret") val signingSecret: String = "",
    @SerialName("webhook_url") val webhookUrl: String? = null,
) {
    override fun toString(): String =
        "EventTriggerRotateSecretResponse(signingSecret=[REDACTED], webhookUrl=${webhookUrl ?: "<none>"})"
}
