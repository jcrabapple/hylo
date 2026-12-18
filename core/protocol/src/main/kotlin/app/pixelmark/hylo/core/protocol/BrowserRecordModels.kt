package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URI
import java.util.Locale

// ── Phase 3B: Show-Once Browser Workflow Capture ("Teach Routine", browser_record_v1) ───────────

@Serializable
data class BrowserStreamRecordCommand(
    val type: String = "record",
    val enabled: Boolean,
    val paused: Boolean = false,
    @SerialName("recording_id") val recordingId: String? = null,
)

@Serializable
data class BrowserStreamRecordStateEvent(
    val type: String = "record_state",
    @SerialName("recording_id") val recordingId: String = "",
    val enabled: Boolean = false,
    val paused: Boolean = false,
    @SerialName("step_count") val stepCount: Int = 0,
    @SerialName("redacted_count") val redactedCount: Int = 0,
    val supported: Boolean = true,
    val error: String? = null,
)

@Serializable
data class BrowserRecordedStep(
    @SerialName("step_index") val stepIndex: Int = 0,
    val action: String = "click",
    @SerialName("url_pattern") val urlPattern: String = "",
    val role: String = "",
    @SerialName("accessible_name") val accessibleName: String = "",
    @SerialName("visible_text") val visibleText: String = "",
    @SerialName("css_selector") val cssSelector: String = "",
    @SerialName("test_id") val testId: String = "",
    @SerialName("value_preview") val valuePreview: String? = null,
    @SerialName("redacted_placeholder") val redactedPlaceholder: String? = null,
    val redacted: Boolean = false,
    @SerialName("input_type") val inputType: String? = null,
    val autocomplete: String? = null,
    @SerialName("timestamp_ms") val timestampMs: Long = 0L,
) {
    override fun toString(): String =
        "BrowserRecordedStep(stepIndex=$stepIndex, action=$action, urlPattern=$urlPattern, " +
            "role=$role, accessibleName=$accessibleName, redacted=$redacted, " +
            "redactedPlaceholder=$redactedPlaceholder, valuePreview=[REDACTED])"

    fun semanticTargetSummary(): String {
        val targetLabel = accessibleName.trim().ifBlank {
            visibleText.trim().ifBlank {
                testId.trim().takeIf { it.isNotEmpty() }?.let { "test-id:$it" }
                    ?: cssSelector.trim().ifBlank { urlPattern.trim() }
            }
        }
        val rolePrefix = role.trim().takeIf { it.isNotEmpty() }
        return buildString {
            if (rolePrefix != null && targetLabel.isNotEmpty()) {
                append(rolePrefix)
                append(" \"")
                append(targetLabel)
                append('"')
            } else if (targetLabel.isNotEmpty()) {
                append(targetLabel)
            } else {
                append(action)
            }
        }
    }
}

@Serializable
data class BrowserStreamRecordStepEvent(
    val type: String = "record_step",
    @SerialName("recording_id") val recordingId: String = "",
    val step: BrowserRecordedStep = BrowserRecordedStep(),
)

@Serializable
data class BrowserSessionCreateRequest(
    val profile: String? = null,
    val url: String? = null,
    val goal: String? = null,
)

@Serializable
data class BrowserRecordingSynthesizeRequest(
    val profile: String? = null,
    @SerialName("title_hint") val titleHint: String? = null,
    @SerialName("goal_hint") val goalHint: String? = null,
    val steps: List<BrowserRecordedStep> = emptyList(),
)

@Serializable
data class BrowserRecordingSynthesizeResponse(
    @SerialName("recording_id") val recordingId: String = "",
    @SerialName("skill_name") val skillName: String = "",
    @SerialName("skill_category") val skillCategory: String = "browser",
    @SerialName("skill_markdown") val skillMarkdown: String = "",
    @SerialName("suggested_routine_name") val suggestedRoutineName: String = "",
    @SerialName("suggested_schedule") val suggestedSchedule: String = "every 1 day",
    @SerialName("suggested_prompt") val suggestedPrompt: String = "",
    val steps: List<BrowserRecordedStep> = emptyList(),
    val placeholders: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
) {
    override fun toString(): String =
        "BrowserRecordingSynthesizeResponse(recordingId=$recordingId, skillName=$skillName, " +
            "skillCategory=$skillCategory, steps=${steps.size}, placeholders=${placeholders.size}, " +
            "skillMarkdown=[REDACTED])"
}

data class DraftSanitizationReport(
    val sanitizedMarkdown: String,
    val placeholders: List<String>,
    val redactedRawSecretCount: Int,
)

/**
 * Defense-in-depth fail-closed scrubber for captured semantic browser actions and synthesized
 * draft skills (`browser_record_v1`). Ensures passwords, OTPs, payment fields, and high-entropy
 * secret tokens never leave client memory unredacted or enter logs/`SKILL.md`.
 */
object BrowserRecordRedactor {

    private val SENSITIVE_AUTOCOMPLETE = setOf(
        "current-password",
        "new-password",
        "one-time-code",
        "cc-number",
        "cc-csc",
        "cc-exp",
        "cc-exp-month",
        "cc-exp-year",
    )

    private val OTP_KEYWORDS = listOf(
        "otp",
        "2fa",
        "totp",
        "one-time",
        "one time",
        "verification code",
        "security code",
        "authenticator",
        "mfa",
    )

    private val SECRET_KEYWORDS = listOf(
        "password",
        "passcode",
        "pin",
        "secret",
        "token",
        "api_key",
        "api-key",
        "apikey",
        "api key",
        "private key",
        "cvv",
        "cvc",
        "csc",
        "card number",
        "credit card",
        "ssn",
        "social security",
        "credential",
    )

    private val SECRET_TOKEN_REGEXES = listOf(
        Regex("\\bsk-[A-Za-z0-9_-]{12,}\\b"),
        Regex("\\bgh[pousr]_[A-Za-z0-9_]{16,}\\b"),
        Regex("\\bgithub_pat_[A-Za-z0-9_]{16,}\\b"),
        Regex("\\b(?:AKIA|ASIA)[A-Z0-9]{16}\\b"),
        Regex("\\beyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}(?:\\.[A-Za-z0-9_-]+)?\\b"),
        Regex("(?i)\\bBearer\\s+[A-Za-z0-9._\\-+/=]{16,}"),
    )

    private val CARD_CANDIDATE_REGEX = Regex("(?<!\\d)(?:\\d[ -]?){13,19}(?!\\d)")
    private val PLACEHOLDER_REGEX = Regex("\\{\\{(?:vault|ask_user):[^}\\r\\n]+}}")

    fun scrubStep(
        step: BrowserRecordedStep,
        fallbackOrigin: String = "",
    ): BrowserRecordedStep {
        val inputTypeNorm = step.inputType?.trim()?.lowercase(Locale.US).orEmpty()
        val autocompleteNorm = step.autocomplete?.trim()?.lowercase(Locale.US).orEmpty()
        val targetCorpus = buildString {
            append(step.accessibleName).append(' ')
            append(step.visibleText).append(' ')
            append(step.cssSelector).append(' ')
            append(step.testId)
        }.lowercase(Locale.US)
        val preview = step.valuePreview.orEmpty()

        val isOtp = autocompleteNorm == "one-time-code" ||
            OTP_KEYWORDS.any { targetCorpus.contains(it) }
        val isCredentialField = inputTypeNorm == "password" ||
            autocompleteNorm in SENSITIVE_AUTOCOMPLETE ||
            SECRET_KEYWORDS.any { targetCorpus.contains(it) }
        val hasHighEntropyValue = containsSecretPattern(preview)

        if (!step.redacted && !isOtp && !isCredentialField && !hasHighEntropyValue) {
            return step
        }

        val placeholder = step.redactedPlaceholder?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (isOtp) {
                val fieldLabel = sanitizeFieldToken(
                    step.accessibleName.ifBlank { step.visibleText.ifBlank { "verification_code" } },
                )
                "{{ask_user:$fieldLabel}}"
            } else {
                "{{vault:${extractOriginHost(step.urlPattern, fallbackOrigin)}}}"
            }

        return step.copy(
            valuePreview = null,
            redacted = true,
            redactedPlaceholder = placeholder,
        )
    }

    fun extractPlaceholders(markdown: String): List<String> =
        PLACEHOLDER_REGEX.findAll(markdown).map { it.value }.distinct().toList()

    fun sanitizeDraftMarkdown(
        markdown: String,
        fallbackOrigin: String = "",
    ): DraftSanitizationReport {
        val vaultToken = "{{vault:${extractOriginHost(fallbackOrigin, fallbackOrigin)}}}"
        var replacements = 0
        var scrubbed = markdown

        for (regex in SECRET_TOKEN_REGEXES) {
            scrubbed = regex.replace(scrubbed) {
                replacements++
                vaultToken
            }
        }
        scrubbed = CARD_CANDIDATE_REGEX.replace(scrubbed) { match ->
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 13..19 && passesLuhnCheck(digits)) {
                replacements++
                vaultToken
            } else {
                match.value
            }
        }

        return DraftSanitizationReport(
            sanitizedMarkdown = scrubbed,
            placeholders = extractPlaceholders(scrubbed),
            redactedRawSecretCount = replacements,
        )
    }

    fun synthesizeLocalFallbackDraft(
        recordingId: String,
        origin: String,
        steps: List<BrowserRecordedStep>,
        goalHint: String?,
    ): BrowserRecordingSynthesizeResponse {
        val host = extractOriginHost(origin, origin)
        val cleanGoal = goalHint?.trim()?.takeIf { it.isNotEmpty() }
        val scrubbedSteps = steps.map { scrubStep(it, origin) }
        val skillSlug = buildSkillSlug(cleanGoal, host)
        val title = cleanGoal ?: "Browser workflow on $host"

        val rawMd = buildString {
            appendLine("---")
            appendLine("name: $skillSlug")
            appendLine("description: \"$title (captured via Teach Routine)\"")
            appendLine("tags: [browser, workflow, teach-routine]")
            appendLine("---")
            appendLine()
            appendLine("# $title")
            appendLine()
            appendLine("## Starting Point")
            appendLine("- Open `${origin.trim().ifBlank { "https://$host" }}` via `browser_exec`.")
            appendLine()
            appendLine("## Captured Steps")
            if (scrubbedSteps.isEmpty()) {
                appendLine("1. Complete the demonstrated workflow on `$host` and verify the final page state.")
            } else {
                scrubbedSteps.forEachIndexed { idx, step ->
                    val num = step.stepIndex.takeIf { it > 0 } ?: (idx + 1)
                    val detail = when {
                        step.redacted && !step.redactedPlaceholder.isNullOrBlank() ->
                            "using placeholder `${step.redactedPlaceholder}` (never log secrets)"
                        !step.valuePreview.isNullOrBlank() ->
                            "with value `${step.valuePreview.replace('`', '\'')}`"
                        else -> ""
                    }
                    val urlSuffix = step.urlPattern.trim().takeIf { it.isNotEmpty() }
                        ?.let { " on `$it`" }.orEmpty()
                    val stepLine = buildString {
                        append("$num. `${step.action}` ${step.semanticTargetSummary()}")
                        if (detail.isNotEmpty()) {
                            append(' ')
                            append(detail)
                        }
                        append(urlSuffix)
                    }
                    appendLine(stepLine)
                }
            }
            appendLine()
            appendLine("## Verification")
            appendLine("- Confirm the expected page state before reporting completion.")
        }

        val sanitization = sanitizeDraftMarkdown(rawMd, origin)
        val routineName = cleanGoal?.take(48) ?: "Browser routine · $host"
        val prompt = buildString {
            append("Run the saved `$skillSlug` skill")
            if (cleanGoal != null) {
                append(" to complete: $cleanGoal.")
            } else {
                append(" on $host.")
            }
            append(" Report concise findings or any blockers.")
        }

        return BrowserRecordingSynthesizeResponse(
            recordingId = recordingId,
            skillName = skillSlug,
            skillCategory = "browser",
            skillMarkdown = sanitization.sanitizedMarkdown,
            suggestedRoutineName = routineName,
            suggestedSchedule = "every 1 day",
            suggestedPrompt = prompt,
            steps = scrubbedSteps,
            placeholders = sanitization.placeholders,
            warnings = listOf(
                "Gateway synthesis endpoint was unavailable; generated a local scrubbed draft SKILL.md for your review.",
            ),
        )
    }

    internal fun extractOriginHost(
        urlOrPattern: String,
        fallbackOrigin: String = "",
    ): String {
        val candidates = listOf(urlOrPattern, fallbackOrigin)
        for (raw in candidates) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            val normalizedUrl = if ("://" in trimmed) trimmed else "https://$trimmed"
            val host = runCatching { URI(normalizedUrl).host }.getOrNull()
                ?.lowercase(Locale.US)
                ?.removePrefix("www.")
                ?.replace(Regex("[^a-z0-9.-]"), "")
                ?.trim('.')
            if (!host.isNullOrBlank()) return host
        }
        return "site"
    }

    private fun sanitizeFieldToken(raw: String): String =
        raw.trim()
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "verification_code" }
            .take(40)

    private fun buildSkillSlug(goalHint: String?, host: String): String {
        val base = goalHint?.trim()?.takeIf { it.isNotEmpty() } ?: "browser-$host"
        return base.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "browser-routine" }
            .take(48)
    }

    private fun containsSecretPattern(value: String): Boolean {
        if (value.isBlank()) return false
        if (SECRET_TOKEN_REGEXES.any { it.containsMatchIn(value) }) return true
        return CARD_CANDIDATE_REGEX.findAll(value).any { match ->
            val digits = match.value.filter { it.isDigit() }
            digits.length in 13..19 && passesLuhnCheck(digits)
        }
    }

    private fun passesLuhnCheck(digits: String): Boolean {
        var sum = 0
        var doubleDigit = false
        for (i in digits.length - 1 downTo 0) {
            var n = digits[i] - '0'
            if (doubleDigit) {
                n *= 2
                if (n > 9) n -= 9
            }
            sum += n
            doubleDigit = !doubleDigit
        }
        return sum % 10 == 0
    }
}
