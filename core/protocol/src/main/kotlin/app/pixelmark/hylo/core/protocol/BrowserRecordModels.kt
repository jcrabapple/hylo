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
        Regex("\\bsk_live_[A-Za-z0-9_-]{12,}\\b"),
        Regex("\\bAIza[0-9A-Za-z_-]{20,}\\b"),
        Regex("\\bxox[baprs]-[A-Za-z0-9-]{10,}\\b"),
        Regex("\\bglpat-[A-Za-z0-9_-]{12,}\\b"),
        Regex("\\bhf_[A-Za-z0-9]{12,}\\b"),
        Regex("\\bnpm_[A-Za-z0-9]{12,}\\b"),
        Regex("-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY-----(?:[\\s\\S]*?-----END (?:[A-Z0-9 ]+ )?PRIVATE KEY-----)?"),
        Regex("\\b(?!000|666|9\\d{2})\\d{3}-(?!00)\\d{2}-(?!0000)\\d{4}\\b"),
        Regex("\\bgh[pousr]_[A-Za-z0-9_]{16,}\\b"),
        Regex("\\bgithub_pat_[A-Za-z0-9_]{16,}\\b"),
        Regex("\\b(?:AKIA|ASIA)[A-Z0-9]{16}\\b"),
        Regex("\\beyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}(?:\\.[A-Za-z0-9_-]+)?\\b"),
        Regex("(?i)\\bBearer\\s+[A-Za-z0-9._\\-+/=]{16,}"),
    )

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val SENSITIVE_QUERY_KEYS = setOf(
        "token",
        "access_token",
        "id_token",
        "refresh_token",
        "auth",
        "auth_token",
        "code",
        "secret",
        "client_secret",
        "password",
        "passwd",
        "pwd",
        "passcode",
        "pin",
        "api_key",
        "apikey",
        "key",
        "session",
        "session_id",
        "sid",
        "sig",
        "signature",
        "credential",
        "private_key",
        "ssn",
        "otp",
        "totp",
    )

    private val CARD_CANDIDATE_REGEX = Regex("(?<!\\d)(?:\\d[ -]?){13,19}(?!\\d)")
    private val PLACEHOLDER_REGEX = Regex("\\{\\{(?:vault|ask_user):[^}\\r\\n]+\\}\\}")
    private val EXACT_PLACEHOLDER_REGEX = Regex("^\\{\\{(?:vault|ask_user):[^}\\r\\n]+\\}\\}$")

    fun scrubStep(
        step: BrowserRecordedStep,
        fallbackOrigin: String = "",
    ): BrowserRecordedStep {
        val inputTypeNorm = step.inputType?.trim()?.lowercase(Locale.US).orEmpty()
        val autocompleteTokens = step.autocomplete
            ?.trim()
            ?.lowercase(Locale.US)
            ?.split(WHITESPACE_REGEX)
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val targetCorpus = buildString {
            append(step.accessibleName).append(' ')
            append(step.visibleText).append(' ')
            append(step.cssSelector).append(' ')
            append(step.testId)
        }.lowercase(Locale.US)
        val preview = step.valuePreview.orEmpty()
        val vaultToken = "{{vault:${extractOriginHost(step.urlPattern, fallbackOrigin)}}}"

        val scrubbedAccessibleName = redactInlineSecrets(step.accessibleName, vaultToken)
        val scrubbedVisibleText = redactInlineSecrets(step.visibleText, vaultToken)
        val scrubbedUrlPattern = scrubUrlPattern(step.urlPattern, vaultToken)
        val hadInlineRedaction = scrubbedAccessibleName != step.accessibleName ||
            scrubbedVisibleText != step.visibleText ||
            scrubbedUrlPattern != step.urlPattern

        val isOtp = "one-time-code" in autocompleteTokens ||
            OTP_KEYWORDS.any { targetCorpus.contains(it) }
        val isCredentialField = inputTypeNorm == "password" ||
            autocompleteTokens.any { it in SENSITIVE_AUTOCOMPLETE } ||
            SECRET_KEYWORDS.any { targetCorpus.contains(it) }
        val hasHighEntropyValue = containsSecretPattern(preview)

        if (!step.redacted && !isOtp && !isCredentialField && !hasHighEntropyValue && !hadInlineRedaction) {
            return step
        }

        val validatedRemotePlaceholder = step.redactedPlaceholder
            ?.trim()
            ?.takeIf { EXACT_PLACEHOLDER_REGEX.matches(it) }
        val needsValuePlaceholder = step.redacted || isOtp || isCredentialField || hasHighEntropyValue
        val placeholder = validatedRemotePlaceholder ?: if (needsValuePlaceholder) {
            if (isOtp) {
                val fieldLabel = sanitizeFieldToken(
                    scrubbedAccessibleName.ifBlank { scrubbedVisibleText.ifBlank { "verification_code" } },
                )
                "{{ask_user:$fieldLabel}}"
            } else {
                vaultToken
            }
        } else {
            null
        }

        return step.copy(
            urlPattern = scrubbedUrlPattern,
            accessibleName = scrubbedAccessibleName,
            visibleText = scrubbedVisibleText,
            valuePreview = if (needsValuePlaceholder) null else step.valuePreview,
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
        val cleanOrigin = scrubUrlPattern(origin.trim(), "{{vault:$host}}")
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
            appendLine("- Open `${cleanOrigin.ifBlank { "https://$host" }}` via `browser_exec`.")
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

    private fun redactInlineSecrets(text: String, replacement: String): String {
        if (text.isBlank()) return text
        var scrubbed = text
        for (regex in SECRET_TOKEN_REGEXES) {
            scrubbed = regex.replace(scrubbed) { replacement }
        }
        scrubbed = CARD_CANDIDATE_REGEX.replace(scrubbed) { match ->
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 13..19 && passesLuhnCheck(digits)) replacement else match.value
        }
        return scrubbed
    }

    private fun scrubUrlPattern(urlPattern: String, replacement: String): String {
        if (urlPattern.isBlank()) return urlPattern
        val hashIndex = urlPattern.indexOf('#')
        val withoutFragment = if (hashIndex >= 0) urlPattern.substring(0, hashIndex) else urlPattern
        val fragment = if (hashIndex >= 0) urlPattern.substring(hashIndex + 1) else null

        val queryIndex = withoutFragment.indexOf('?')
        val basePart = if (queryIndex >= 0) withoutFragment.substring(0, queryIndex) else withoutFragment
        val queryPart = if (queryIndex >= 0) withoutFragment.substring(queryIndex + 1) else null

        val scrubbedBase = redactInlineSecrets(basePart, "[REDACTED]")
        val scrubbedQuery = queryPart?.let { scrubKeyValueSegment(it, replacement) }
        val scrubbedFragment = fragment?.let { frag ->
            if ('=' in frag) {
                scrubKeyValueSegment(frag, replacement)
            } else {
                redactInlineSecrets(frag, "[REDACTED]")
            }
        }
        return buildString {
            append(scrubbedBase)
            if (scrubbedQuery != null) {
                append('?')
                append(scrubbedQuery)
            }
            if (scrubbedFragment != null) {
                append('#')
                append(scrubbedFragment)
            }
        }
    }

    private fun scrubKeyValueSegment(segment: String, replacement: String): String =
        segment.split('&').joinToString("&") { pair ->
            val eqIdx = pair.indexOf('=')
            if (eqIdx < 0) {
                redactInlineSecrets(pair, "[REDACTED]")
            } else {
                val rawKey = pair.substring(0, eqIdx)
                val rawValue = pair.substring(eqIdx + 1)
                val decodedKey = runCatching {
                    java.net.URLDecoder.decode(rawKey, Charsets.UTF_8.name())
                }.getOrDefault(rawKey).trim().lowercase(Locale.US)
                val decodedValue = runCatching {
                    java.net.URLDecoder.decode(rawValue, Charsets.UTF_8.name())
                }.getOrDefault(rawValue)
                if (decodedKey in SENSITIVE_QUERY_KEYS ||
                    containsSecretPattern(rawValue) ||
                    containsSecretPattern(decodedValue)
                ) {
                    "$rawKey=[REDACTED]"
                } else {
                    val scrubbedVal = redactInlineSecrets(rawValue, replacement)
                    "$rawKey=$scrubbedVal"
                }
            }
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
