package app.pixelmark.hylo.ui.routines

import app.pixelmark.hylo.core.database.prefs.SavedRoutineVariable
import app.pixelmark.hylo.core.protocol.BrowserRecordRedactor
import java.util.Locale

data class ScrubbedPromptResult(
    val scrubbedText: String,
    val redactionCount: Int,
    val reservedTokens: List<String>,
)

data class TemplateVariableSpec(
    val name: String,
    val label: String,
    val defaultValue: String = "",
    val required: Boolean = true,
) {
    fun toSavedVariable(): SavedRoutineVariable = SavedRoutineVariable(
        name = name,
        label = label,
        defaultValue = defaultValue,
        required = required,
    )
}

data class TemplateSubstitutionResult(
    val renderedText: String,
    val missingRequired: List<String>,
) {
    val isValid: Boolean
        get() = missingRequired.isEmpty()
}

data class SuggestedBlankCandidate(
    val kind: String,
    val literalValue: String,
    val suggestedVariableName: String,
    val range: IntRange,
)

/**
 * Pure-Kotlin scrubber, placeholder parser, validator, entity highlighter, and substitution
 * engine for turning chat tasks into reusable parameterized routine templates.
 *
 * Reserved gateway tokens (`{{vault:...}}` and `{{ask_user:...}}`) are strictly preserved
 * verbatim and never exposed as editable plain-text defaults.
 */
object RoutineTemplateEngine {

    private val CREDENTIALED_URL_REGEX = Regex(
        """(https?://)([^/\s:@?#]+):([^/\s@?#]+)@([^\s"'`<>)]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val ASSIGNMENT_SECRET_REGEX = Regex(
        """(?i)\b(password|passwd|pwd|token|access_token|refresh_token|id_token|client_secret|api[_-]?key|secret)\s*([=:])\s*(?:"([^"]*)"|'([^']*)'|([^\s,;]+))""",
    )

    private const val ESCAPED_OPEN_SENTINEL = "\uE000"
    private const val ESCAPED_CLOSE_SENTINEL = "\uE001"
    private val TOKEN_REGEX = Regex("""\{\{([^}\r\n]+)\}\}""")
    private val VARIABLE_NAME_REGEX = Regex("""^[A-Za-z][A-Za-z0-9_]*$""")

    private val URL_CANDIDATE_REGEX = Regex("""https?://[^\s"'`<>)]+""")
    private val PATH_CANDIDATE_REGEX = Regex("""(?<![A-Za-z0-9:/_.-])(?:~/|/|[A-Za-z0-9_.-]+/)[A-Za-z0-9_./-]*\.[A-Za-z0-9]{1,10}|(?<![A-Za-z0-9:/_.-])(?:/[A-Za-z0-9_.-]+){2,}""")
    private val DATE_CANDIDATE_REGEX = Regex("""\b\d{4}-\d{2}-\d{2}(?:[T ]\d{2}:\d{2}(?::\d{2})?)?\b""")

    fun isReservedTokenBody(body: String): Boolean {
        val trimmed = body.trim().lowercase(Locale.US)
        return trimmed.startsWith("vault:") || trimmed.startsWith("ask_user:")
    }

    fun scrubPromptForRoutine(
        raw: String,
        fallbackOrigin: String = "",
    ): ScrubbedPromptResult {
        if (raw.isBlank()) {
            return ScrubbedPromptResult(scrubbedText = "", redactionCount = 0, reservedTokens = emptyList())
        }
        val baseReport = BrowserRecordRedactor.sanitizeDraftMarkdown(raw, fallbackOrigin)
        var text = baseReport.sanitizedMarkdown
        var count = baseReport.redactedRawSecretCount

        text = CREDENTIALED_URL_REGEX.replace(text) { match ->
            val scheme = match.groupValues[1]
            val rest = match.groupValues[4]
            val host = rest.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
                .lowercase(Locale.US)
                .replace(Regex("[^a-z0-9.-]"), "")
                .ifBlank { "host" }
            count++
            "$scheme{{vault:$host}}@$rest"
        }

        text = ASSIGNMENT_SECRET_REGEX.replace(text) { match ->
            val key = match.groupValues[1]
            val sep = match.groupValues[2]
            val value = match.groupValues[3].ifEmpty {
                match.groupValues[4].ifEmpty { match.groupValues[5] }
            }
            val alreadyVaultToken = value.trim().startsWith("{{vault:") && value.trim().endsWith("}}")
            val alreadyAskToken = value.trim().startsWith("{{ask_user:") && value.trim().endsWith("}}")
            if (value.isBlank() || alreadyVaultToken || alreadyAskToken) {
                match.value
            } else {
                count++
                "$key$sep{{vault:${key.lowercase(Locale.US)}}}"
            }
        }

        val reserved = TOKEN_REGEX.findAll(protectEscapedBraces(text))
            .mapNotNull { m ->
                val body = m.groupValues[1]
                if (isReservedTokenBody(body)) "{{$body}}" else null
            }
            .distinct()
            .toList()

        return ScrubbedPromptResult(
            scrubbedText = text,
            redactionCount = count,
            reservedTokens = reserved,
        )
    }

    fun extractVariables(template: String): List<TemplateVariableSpec> {
        if (template.isEmpty()) return emptyList()
        val protected = protectEscapedBraces(template)
        val specs = LinkedHashMap<String, TemplateVariableSpec>()
        for (match in TOKEN_REGEX.findAll(protected)) {
            val rawBody = match.groupValues[1].trim()
            if (rawBody.isEmpty() || isReservedTokenBody(rawBody)) continue
            val colonIdx = rawBody.indexOf(':')
            val varName = (if (colonIdx >= 0) rawBody.substring(0, colonIdx) else rawBody).trim()
            if (!VARIABLE_NAME_REGEX.matches(varName)) continue
            val inlineDefault = if (colonIdx >= 0) rawBody.substring(colonIdx + 1).trim() else ""
            val existing = specs[varName]
            if (existing == null) {
                specs[varName] = TemplateVariableSpec(
                    name = varName,
                    label = humanizeVariableName(varName),
                    defaultValue = inlineDefault,
                    required = inlineDefault.isEmpty(),
                )
            } else if (existing.defaultValue.isEmpty() && inlineDefault.isNotEmpty()) {
                specs[varName] = existing.copy(defaultValue = inlineDefault, required = false)
            }
        }
        return specs.values.toList()
    }

    fun substitute(
        template: String,
        specs: List<TemplateVariableSpec>,
        values: Map<String, String>,
    ): TemplateSubstitutionResult {
        val specByName = specs.associateBy { it.name }
        val missing = LinkedHashSet<String>()
        val protected = protectEscapedBraces(template)
        val replaced = TOKEN_REGEX.replace(protected) { match ->
            val rawBody = match.groupValues[1].trim()
            if (isReservedTokenBody(rawBody)) {
                return@replace match.value
            }
            val colonIdx = rawBody.indexOf(':')
            val varName = (if (colonIdx >= 0) rawBody.substring(0, colonIdx) else rawBody).trim()
            if (!VARIABLE_NAME_REGEX.matches(varName)) {
                return@replace match.value
            }
            val inlineDefault = if (colonIdx >= 0) rawBody.substring(colonIdx + 1).trim() else ""
            val spec = specByName[varName]
            val userValue = values[varName]?.trim().orEmpty()
            val resolved = when {
                userValue.isNotEmpty() -> userValue
                spec != null && spec.defaultValue.isNotBlank() -> spec.defaultValue.trim()
                inlineDefault.isNotEmpty() -> inlineDefault
                else -> ""
            }
            if (resolved.isEmpty() && (spec?.required != false)) {
                missing += varName
                match.value
            } else {
                resolved
            }
        }
        return TemplateSubstitutionResult(
            renderedText = restoreEscapedBraces(replaced),
            missingRequired = missing.toList(),
        )
    }

    fun detectSuggestedBlanks(scrubbedPrompt: String): List<SuggestedBlankCandidate> {
        if (scrubbedPrompt.isBlank()) return emptyList()
        val protected = protectEscapedBraces(scrubbedPrompt)
        val excludedRanges = TOKEN_REGEX.findAll(protected).map { it.range }.toList()
        val candidates = mutableListOf<SuggestedBlankCandidate>()
        val takenValues = mutableSetOf<String>()
        val counters = mutableMapOf<String, Int>()

        fun overlaps(range: IntRange): Boolean =
            excludedRanges.any { range.first <= it.last && range.last >= it.first } ||
                candidates.any { range.first <= it.range.last && range.last >= it.range.first }

        fun addFrom(regex: Regex, kind: String, baseName: String) {
            for (match in regex.findAll(scrubbedPrompt)) {
                val range = match.range
                if (overlaps(range)) continue
                val value = match.value
                if (value.contains("{{vault:") || value.contains("{{ask_user:")) continue
                if (!takenValues.add(value)) continue
                val nextIndex = (counters[baseName] ?: 0) + 1
                counters[baseName] = nextIndex
                val suggestedName = if (nextIndex == 1) baseName else "${baseName}_$nextIndex"
                candidates += SuggestedBlankCandidate(
                    kind = kind,
                    literalValue = value,
                    suggestedVariableName = suggestedName,
                    range = range,
                )
            }
        }

        addFrom(URL_CANDIDATE_REGEX, "URL", "target_url")
        addFrom(DATE_CANDIDATE_REGEX, "Date", "target_date")
        addFrom(PATH_CANDIDATE_REGEX, "Path", "target_path")
        return candidates.sortedBy { it.range.first }
    }

    fun replaceCandidateWithPlaceholder(
        template: String,
        candidate: SuggestedBlankCandidate,
    ): String {
        val placeholder = "{{${candidate.suggestedVariableName}:${candidate.literalValue}}}"
        return if (candidate.literalValue in template) {
            template.replace(candidate.literalValue, placeholder)
        } else {
            template
        }
    }

    fun humanizeVariableName(name: String): String = name
        .replace('_', ' ')
        .trim()
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }

    private fun protectEscapedBraces(input: String): String = input
        .replace("""\{\{""", ESCAPED_OPEN_SENTINEL)
        .replace("""\}\}""", ESCAPED_CLOSE_SENTINEL)

    private fun restoreEscapedBraces(input: String): String = input
        .replace(ESCAPED_OPEN_SENTINEL, "{{")
        .replace(ESCAPED_CLOSE_SENTINEL, "}}")
}
