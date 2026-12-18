package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Default read-only Protected Floor (Tier 0) summary rendered when a gateway omits
 * `tier0_summary` or does not yet expose `approval_rules_v1`.
 */
val DEFAULT_TIER0_PROTECTED_FLOOR: List<String> = listOf(
    "Credential & secret files (.env, ~/.ssh, ~/.aws, private keys)",
    "Destructive system & shell operations (rm -rf /, disk formatting, privilege escalation)",
    "Secret exfiltration & credential harvesting commands",
    "Gateway authentication, approval policy, and host security reconfiguration",
)

@Serializable
data class ApprovalRuleItem(
    val id: String = "",
    val effect: String = EFFECT_ASK_FIRST,
    val kind: String = KIND_COMMAND,
    val access: String? = null,
    @SerialName("path_glob") val pathGlob: String? = null,
    val host: String? = null,
    @SerialName("command_pattern") val commandPattern: String? = null,
    @SerialName("tool_name") val toolName: String? = null,
    val context: String = CONTEXT_ANY,
    val label: String = "",
    val enabled: Boolean = true,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
) {
    val normalizedEffect: String
        get() = when (effect.trim().lowercase()) {
            EFFECT_DENY -> EFFECT_DENY
            EFFECT_ALWAYS_ALLOW, "always" -> EFFECT_ALWAYS_ALLOW
            else -> EFFECT_ASK_FIRST
        }

    val normalizedKind: String
        get() = when (kind.trim().lowercase()) {
            KIND_ACCESS -> KIND_ACCESS
            KIND_NETWORK -> KIND_NETWORK
            KIND_TOOL -> KIND_TOOL
            else -> KIND_COMMAND
        }

    val normalizedContext: String
        get() = when (context.trim().lowercase()) {
            CONTEXT_INTERACTIVE -> CONTEXT_INTERACTIVE
            CONTEXT_BACKGROUND_ROUTINE, "routine", "routines", "cron" -> CONTEXT_BACKGROUND_ROUTINE
            else -> CONTEXT_ANY
        }

    fun effectDisplayLabel(): String = when (normalizedEffect) {
        EFFECT_DENY -> "Deny"
        EFFECT_ALWAYS_ALLOW -> "Always Allow"
        else -> "Ask First"
    }

    fun contextDisplayLabel(): String = when (normalizedContext) {
        CONTEXT_INTERACTIVE -> "Interactive"
        CONTEXT_BACKGROUND_ROUTINE -> "Routines"
        else -> "Any context"
    }

    fun scopeSummary(): String = when (normalizedKind) {
        KIND_NETWORK -> "NETWORK ${host?.trim()?.takeIf { it.isNotEmpty() } ?: "*"}"
        KIND_ACCESS -> {
            val mode = if (access.equals("read_write", ignoreCase = true)) "read & write" else "read"
            "ACCESS ${pathGlob?.trim()?.takeIf { it.isNotEmpty() } ?: "*"} ($mode)"
        }
        KIND_TOOL -> "TOOL ${toolName?.trim()?.takeIf { it.isNotEmpty() } ?: "*"}"
        else -> "COMMAND ${commandPattern?.trim()?.takeIf { it.isNotEmpty() } ?: "*"}"
    }

    fun toUpsertRequest(enabledOverride: Boolean = enabled): ApprovalRuleUpsertRequest =
        ApprovalRuleUpsertRequest(
            effect = normalizedEffect,
            kind = normalizedKind,
            access = access,
            pathGlob = pathGlob,
            host = host,
            commandPattern = commandPattern,
            toolName = toolName,
            context = normalizedContext,
            label = label,
            enabled = enabledOverride,
            expiresAt = expiresAt,
        )

    companion object {
        const val EFFECT_DENY: String = "deny"
        const val EFFECT_ASK_FIRST: String = "ask_first"
        const val EFFECT_ALWAYS_ALLOW: String = "always_allow"

        const val KIND_COMMAND: String = "command"
        const val KIND_ACCESS: String = "access"
        const val KIND_NETWORK: String = "network"
        const val KIND_TOOL: String = "tool"

        const val CONTEXT_ANY: String = "any"
        const val CONTEXT_INTERACTIVE: String = "interactive"
        const val CONTEXT_BACKGROUND_ROUTINE: String = "background_routine"
    }
}

@Serializable
data class ApprovalRulesListResponse(
    val rules: List<ApprovalRuleItem> = emptyList(),
    @SerialName("tier0_summary") val tier0Summary: List<JsonElement> = emptyList(),
    val profile: String? = null,
) {
    fun resolvedTier0Summary(): List<String> {
        val decoded = tier0Summary.mapNotNull(::extractGuardrailSummaryLine)
        return if (decoded.isEmpty()) DEFAULT_TIER0_PROTECTED_FLOOR else decoded
    }
}

@Serializable
data class ApprovalRuleUpsertRequest(
    val effect: String,
    val kind: String,
    val access: String? = null,
    @SerialName("path_glob") val pathGlob: String? = null,
    val host: String? = null,
    @SerialName("command_pattern") val commandPattern: String? = null,
    @SerialName("tool_name") val toolName: String? = null,
    val context: String = ApprovalRuleItem.CONTEXT_ANY,
    val label: String = "",
    val enabled: Boolean = true,
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
data class ApprovalRuleMutationResponse(
    val ok: Boolean = true,
    val rule: ApprovalRuleItem? = null,
    val rules: List<ApprovalRuleItem>? = null,
    val deleted: Boolean? = null,
    val id: String? = null,
)

@Serializable
data class ApprovalRuleCompileRequest(
    @SerialName("plain_english") val plainEnglish: String,
)

@Serializable
data class ApprovalRuleCompileResponse(
    @SerialName("proposed_rules") val proposedRules: List<ApprovalRuleItem> = emptyList(),
    val warnings: List<String> = emptyList(),
    @SerialName("rejected_tier0") val rejectedTier0: List<JsonElement> = emptyList(),
) {
    fun resolvedRejectedTier0(): List<String> =
        rejectedTier0.mapNotNull(::extractGuardrailSummaryLine)
}

@Serializable
data class ApprovalRuleSimulateRequest(
    val kind: String,
    val command: String? = null,
    val path: String? = null,
    val access: String? = null,
    val host: String? = null,
    @SerialName("tool_name") val toolName: String? = null,
    val context: String = ApprovalRuleItem.CONTEXT_INTERACTIVE,
)

@Serializable
data class ApprovalRuleSimulateResponse(
    @Serializable(with = FlexibleStringSerializer::class) val tier: String = "",
    val effect: String = "",
    @SerialName("matched_rule_id") val matchedRuleId: String? = null,
    @SerialName("matched_rule_label") val matchedRuleLabel: String? = null,
    val reason: String = "",
    @SerialName("tier0_blocked") val tier0Blocked: Boolean = false,
) {
    fun resolvedDecisionLabel(): String {
        val normTier = tier.trim().lowercase()
        if (tier0Blocked || normTier == "0" || normTier == "tier0" || normTier == "tier_0") {
            return "Blocked (Tier 0)"
        }
        return when (effect.trim().lowercase()) {
            ApprovalRuleItem.EFFECT_DENY -> "Deny"
            ApprovalRuleItem.EFFECT_ALWAYS_ALLOW, "always" -> "Always Allow"
            ApprovalRuleItem.EFFECT_ASK_FIRST, "" -> "Ask First"
            else -> effect.trim().replaceFirstChar { it.uppercase() }
        }
    }
}

private fun extractGuardrailSummaryLine(element: JsonElement): String? = when (element) {
    is JsonPrimitive -> element.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    is JsonObject -> {
        val primary = listOf("label", "summary", "title", "reason", "message", "rule", "description", "pattern")
            .firstNotNullOfOrNull { key ->
                (element[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            }
        val secondary = (element["description"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { desc ->
            desc.isNotEmpty() && desc != primary
        }
        when {
            primary != null && secondary != null -> "$primary — $secondary"
            primary != null -> primary
            else -> element.toString().takeIf { it.isNotBlank() }
        }
    }
    else -> element.toString().trim().takeIf { it.isNotEmpty() }
}
