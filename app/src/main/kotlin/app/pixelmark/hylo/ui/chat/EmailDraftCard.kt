package app.pixelmark.hylo.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

object EmailDraftTestTags {
    const val CARD_PREFIX = "email_draft_card_"
    const val OPEN_MAIL_PREFIX = "email_draft_open_mail_"
    const val COPY_DRAFT_PREFIX = "email_draft_copy_"
}

@Immutable
data class EmailDraftPayload(
    val to: List<String>,
    val cc: List<String> = emptyList(),
    val subject: String = "",
    val body: String = "",
)

private val EMAIL_DRAFT_FENCE_LANGUAGES = setOf("email", "email-draft", "mailto")

private const val MAX_RAW_MAILTO_LENGTH = 8_192
private const val MAX_EMAIL_ADDRESS_LENGTH = 254
private const val MAX_LOCAL_PART_LENGTH = 64
private const val MAX_RECIPIENTS_PER_FIELD = 20
private const val MAX_SUBJECT_LENGTH = 300
private const val MAX_BODY_LENGTH = 8_000

private val EMAIL_ADDRESS_REGEX = Regex(
    "^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+$",
)

private val HEADER_LINE_REGEX = Regex("^(To|Cc|Subject)\\s*:\\s*(.*)$", RegexOption.IGNORE_CASE)

private val EMAIL_DRAFT_JSON = Json {
    ignoreUnknownKeys = true
    isLenient = false
}

/**
 * Parses a fenced Markdown code block tagged `email`, `email-draft`, or `mailto` into a sanitized
 * [EmailDraftPayload]. Supports:
 * - RFC-style headers (`To:`, `Cc:`, `Subject:`) + blank line + body
 * - JSON objects (`{"to": ..., "cc": ..., "subject": ..., "body": ...}`)
 * - Single-line `mailto:` URIs
 *
 * Returns `null` for non-email languages, blank content, or malformed/empty drafts.
 */
fun parseEmailDraftBlock(
    language: String?,
    code: String,
): EmailDraftPayload? {
    val normalizedLang = language?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (normalizedLang !in EMAIL_DRAFT_FENCE_LANGUAGES) return null

    val trimmed = code.trim()
    if (trimmed.isEmpty()) return null

    if (!trimmed.contains('\n') && !trimmed.contains('\r') &&
        trimmed.startsWith("mailto:", ignoreCase = true)
    ) {
        return parseMailtoUri(trimmed)
    }

    if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
        return parseJsonEmailDraft(trimmed)
    }

    return parseHeaderBodyEmailDraft(code)
}

/**
 * Parses and validates a `mailto:` URI (e.g. `mailto:user@example.com?subject=Hi&body=Hello`)
 * into a sanitized [EmailDraftPayload]. Rejects all other schemes, invalid recipient addresses,
 * and excessive lengths, while stripping control and bidi formatting characters.
 */
fun parseMailtoUri(url: String?): EmailDraftPayload? {
    if (url.isNullOrBlank() || url.length > MAX_RAW_MAILTO_LENGTH) return null
    val trimmed = url.trim()
    if (!trimmed.startsWith("mailto:", ignoreCase = true)) return null

    val afterScheme = trimmed.substring("mailto:".length)
    val queryIndex = afterScheme.indexOf('?')
    val rawPath = if (queryIndex >= 0) afterScheme.substring(0, queryIndex) else afterScheme
    val rawQuery = if (queryIndex >= 0) afterScheme.substring(queryIndex + 1) else ""

    val decodedPath = percentDecodeUtf8(rawPath, plusAsSpace = false)
    val toList = mutableListOf<String>()
    if (decodedPath.isNotBlank()) {
        val parsedPathRecipients = parseRecipientListStrict(decodedPath) ?: return null
        toList += parsedPathRecipients
    }

    val ccList = mutableListOf<String>()
    var subject = ""
    var body = ""

    if (rawQuery.isNotEmpty()) {
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            val rawKey = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            val rawValue = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
            val key = sanitizeSingleLine(
                percentDecodeUtf8(rawKey, plusAsSpace = true),
                maxLength = 64,
            ).lowercase(Locale.ROOT)
            when (key) {
                "to" -> {
                    val decoded = percentDecodeUtf8(rawValue, plusAsSpace = false)
                    if (decoded.isNotBlank()) {
                        val parsed = parseRecipientListStrict(decoded) ?: return null
                        toList += parsed
                    }
                }

                "cc" -> {
                    val decoded = percentDecodeUtf8(rawValue, plusAsSpace = false)
                    if (decoded.isNotBlank()) {
                        val parsed = parseRecipientListStrict(decoded) ?: return null
                        ccList += parsed
                    }
                }

                "subject" -> {
                    val decoded = percentDecodeUtf8(rawValue, plusAsSpace = true)
                    subject = sanitizeSingleLine(decoded, maxLength = MAX_SUBJECT_LENGTH)
                }

                "body" -> {
                    val decoded = percentDecodeUtf8(rawValue, plusAsSpace = true)
                    body = sanitizeMultilineBody(decoded, maxLength = MAX_BODY_LENGTH)
                }
            }
        }
    }

    return finalizePayload(
        to = toList,
        cc = ccList,
        subject = subject,
        body = body,
    )
}

internal fun sanitizeEmailDraftPayload(draft: EmailDraftPayload): EmailDraftPayload? {
    val cleanTo = draft.to.mapNotNull(::sanitizeEmailAddress)
    val cleanCc = draft.cc.mapNotNull(::sanitizeEmailAddress)
    val cleanSubject = sanitizeSingleLine(draft.subject, maxLength = MAX_SUBJECT_LENGTH)
    val cleanBody = sanitizeMultilineBody(draft.body, maxLength = MAX_BODY_LENGTH)
    return finalizePayload(
        to = cleanTo,
        cc = cleanCc,
        subject = cleanSubject,
        body = cleanBody,
    )
}

fun buildCanonicalMailtoUri(draft: EmailDraftPayload): String {
    val safe = sanitizeEmailDraftPayload(draft) ?: return "mailto:"
    val base = buildString {
        append("mailto:")
        append(safe.to.joinToString(","))
    }
    val params = mutableListOf<String>()
    if (safe.cc.isNotEmpty()) {
        params += "cc=${percentEncodeUriComponent(safe.cc.joinToString(","))}"
    }
    if (safe.subject.isNotEmpty()) {
        params += "subject=${percentEncodeUriComponent(safe.subject)}"
    }
    if (safe.body.isNotEmpty()) {
        params += "body=${percentEncodeUriComponent(safe.body)}"
    }
    return if (params.isEmpty()) base else "$base?${params.joinToString("&")}"
}

fun formatEmailDraftForClipboard(draft: EmailDraftPayload): String {
    val safe = sanitizeEmailDraftPayload(draft) ?: return ""
    val headerLines = mutableListOf<String>()
    if (safe.to.isNotEmpty()) {
        headerLines += "To: ${safe.to.joinToString(", ")}"
    }
    if (safe.cc.isNotEmpty()) {
        headerLines += "Cc: ${safe.cc.joinToString(", ")}"
    }
    if (safe.subject.isNotEmpty()) {
        headerLines += "Subject: ${safe.subject}"
    }
    return buildString {
        append(headerLines.joinToString("\n"))
        if (safe.body.isNotEmpty()) {
            if (isNotEmpty()) append("\n\n")
            append(safe.body)
        }
    }
}

private fun parseJsonEmailDraft(trimmedJson: String): EmailDraftPayload? {
    val root = runCatching { EMAIL_DRAFT_JSON.parseToJsonElement(trimmedJson) }.getOrNull()
        as? JsonObject ?: return null

    val hasRecognizedKey = listOf("to", "cc", "subject", "body", "text").any { it in root }
    if (!hasRecognizedKey) return null

    val toElement = root["to"]
    val parsedTo = if (toElement != null) {
        parseJsonRecipientsStrict(toElement) ?: return null
    } else {
        emptyList()
    }

    val ccElement = root["cc"]
    val parsedCc = if (ccElement != null) {
        parseJsonRecipientsStrict(ccElement) ?: return null
    } else {
        emptyList()
    }

    val subject = (root["subject"] as? JsonPrimitive)?.contentOrNull
        ?.let { sanitizeSingleLine(it, maxLength = MAX_SUBJECT_LENGTH) }
        .orEmpty()
    val rawBody = (root["body"] as? JsonPrimitive)?.contentOrNull
        ?: (root["text"] as? JsonPrimitive)?.contentOrNull
    val body = rawBody
        ?.let { sanitizeMultilineBody(it, maxLength = MAX_BODY_LENGTH) }
        .orEmpty()

    return finalizePayload(
        to = parsedTo,
        cc = parsedCc,
        subject = subject,
        body = body,
    )
}

private fun parseJsonRecipientsStrict(element: JsonElement): List<String>? = when (element) {
    is JsonPrimitive -> {
        val raw = element.contentOrNull.orEmpty()
        if (raw.isBlank()) emptyList() else parseRecipientListStrict(raw)
    }

    is JsonArray -> {
        val out = mutableListOf<String>()
        for (item in element) {
            val raw = (item as? JsonPrimitive)?.contentOrNull ?: return null
            if (raw.isBlank()) continue
            val parsed = parseRecipientListStrict(raw) ?: return null
            out += parsed
        }
        out
    }

    else -> null
}

private fun parseHeaderBodyEmailDraft(rawCode: String): EmailDraftPayload? {
    val normalized = rawCode.replace("\r\n", "\n").replace('\r', '\n')
    val lines = normalized.split('\n')

    val toList = mutableListOf<String>()
    val ccList = mutableListOf<String>()
    var subject = ""
    var seenAnyHeader = false
    var bodyStartIndex = lines.size

    var idx = 0
    while (idx < lines.size && lines[idx].isBlank()) {
        idx++
    }

    while (idx < lines.size) {
        val line = lines[idx]
        if (line.isBlank()) {
            bodyStartIndex = idx + 1
            break
        }
        val match = HEADER_LINE_REGEX.matchEntire(line.trimStart())
        if (match == null) {
            if (!seenAnyHeader) return null
            bodyStartIndex = idx
            break
        }
        seenAnyHeader = true
        val fieldName = match.groupValues[1].lowercase(Locale.ROOT)
        val fieldValue = match.groupValues[2]
        when (fieldName) {
            "to" -> {
                if (fieldValue.isNotBlank()) {
                    val parsed = parseRecipientListStrict(fieldValue) ?: return null
                    toList += parsed
                }
            }

            "cc" -> {
                if (fieldValue.isNotBlank()) {
                    val parsed = parseRecipientListStrict(fieldValue) ?: return null
                    ccList += parsed
                }
            }

            "subject" -> {
                subject = sanitizeSingleLine(fieldValue, maxLength = MAX_SUBJECT_LENGTH)
            }
        }
        idx++
    }

    if (!seenAnyHeader) return null

    val rawBody = if (bodyStartIndex < lines.size) {
        lines.subList(bodyStartIndex, lines.size).joinToString("\n")
    } else {
        ""
    }
    val body = sanitizeMultilineBody(rawBody, maxLength = MAX_BODY_LENGTH)

    return finalizePayload(
        to = toList,
        cc = ccList,
        subject = subject,
        body = body,
    )
}

private fun finalizePayload(
    to: List<String>,
    cc: List<String>,
    subject: String,
    body: String,
): EmailDraftPayload? {
    val dedupTo = deduplicateEmails(to)
    val dedupCc = deduplicateEmails(cc)
    if (dedupTo.isEmpty() && subject.isEmpty() && body.isEmpty()) return null
    return EmailDraftPayload(
        to = dedupTo,
        cc = dedupCc,
        subject = subject,
        body = body,
    )
}

private fun deduplicateEmails(addresses: List<String>): List<String> {
    val seen = HashSet<String>()
    val out = ArrayList<String>(addresses.size.coerceAtMost(MAX_RECIPIENTS_PER_FIELD))
    for (address in addresses) {
        val key = address.lowercase(Locale.ROOT)
        if (seen.add(key)) {
            out += address
            if (out.size >= MAX_RECIPIENTS_PER_FIELD) break
        }
    }
    return out
}

private fun parseRecipientListStrict(raw: String): List<String>? {
    val tokens = raw.split(',', ';')
    val out = mutableListOf<String>()
    for (token in tokens) {
        val candidate = token.trim()
        if (candidate.isEmpty()) continue
        val sanitized = sanitizeEmailAddress(candidate) ?: return null
        out += sanitized
    }
    return out
}

internal fun sanitizeEmailAddress(raw: String): String? {
    val stripped = stripControlAndFormatChars(raw, preserveNewlineAndTab = false).trim()
    if (stripped.isEmpty()) return null

    val extracted = if (stripped.contains('<') && stripped.endsWith('>')) {
        stripped.substringAfterLast('<').substringBefore('>').trim()
    } else {
        stripped
    }

    if (extracted.isEmpty() || extracted.length > MAX_EMAIL_ADDRESS_LENGTH) return null
    if (extracted.any { it.isWhitespace() }) return null
    if (extracted.contains("..")) return null
    val atIndex = extracted.indexOf('@')
    if (atIndex <= 0 || atIndex > MAX_LOCAL_PART_LENGTH) return null
    if (!EMAIL_ADDRESS_REGEX.matches(extracted)) return null

    return extracted
}

private fun sanitizeSingleLine(raw: String, maxLength: Int): String {
    val collapsed = raw
        .replace('\r', ' ')
        .replace('\n', ' ')
        .replace('\t', ' ')
    val stripped = stripControlAndFormatChars(collapsed, preserveNewlineAndTab = false)
        .replace(Regex(" {2,}"), " ")
        .trim()
    return if (stripped.length <= maxLength) stripped else stripped.take(maxLength).trimEnd()
}

private fun sanitizeMultilineBody(raw: String, maxLength: Int): String {
    val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
    val stripped = stripControlAndFormatChars(normalized, preserveNewlineAndTab = true).trim()
    return if (stripped.length <= maxLength) stripped else stripped.take(maxLength).trimEnd()
}

private fun stripControlAndFormatChars(
    input: String,
    preserveNewlineAndTab: Boolean,
): String {
    val sb = StringBuilder(input.length)
    var index = 0
    while (index < input.length) {
        val cp = input.codePointAt(index)
        val charCount = Character.charCount(cp)
        val keepNewlineOrTab = preserveNewlineAndTab && (cp == '\n'.code || cp == '\t'.code)
        if (keepNewlineOrTab) {
            sb.appendCodePoint(cp)
        } else {
            val category = Character.getType(cp)
            if (category != Character.FORMAT.toInt() && category != Character.CONTROL.toInt()) {
                sb.appendCodePoint(cp)
            }
        }
        index += charCount
    }
    return sb.toString()
}

private fun percentDecodeUtf8(input: String, plusAsSpace: Boolean): String {
    val out = ByteArrayOutputStream(input.length)
    var i = 0
    while (i < input.length) {
        val ch = input[i]
        when {
            ch == '%' && i + 2 < input.length -> {
                val hi = Character.digit(input[i + 1], 16)
                val lo = Character.digit(input[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                } else {
                    out.write(ch.code)
                    i++
                }
            }

            plusAsSpace && ch == '+' -> {
                out.write(' '.code)
                i++
            }

            else -> {
                val bytes = ch.toString().toByteArray(StandardCharsets.UTF_8)
                out.write(bytes)
                i++
            }
        }
    }
    return out.toString(StandardCharsets.UTF_8.name())
}

private fun percentEncodeUriComponent(input: String): String {
    val bytes = input.toByteArray(StandardCharsets.UTF_8)
    val sb = StringBuilder(bytes.size * 2)
    for (b in bytes) {
        val unsigned = b.toInt() and 0xFF
        val ch = unsigned.toChar()
        val isUnreserved = (ch in 'A'..'Z') ||
            (ch in 'a'..'z') ||
            (ch in '0'..'9') ||
            ch == '-' || ch == '_' || ch == '.' || ch == '~'
        if (isUnreserved) {
            sb.append(ch)
        } else {
            sb.append('%')
            sb.append("0123456789ABCDEF"[unsigned ushr 4])
            sb.append("0123456789ABCDEF"[unsigned and 0x0F])
        }
    }
    return sb.toString()
}

/**
 * Material 3 Expressive handoff card for structured email drafts parsed from Markdown fenced
 * blocks (`email`, `email-draft`, `mailto`), offering one-tap handoff to the user's Mail app via
 * [openEmailDraftIntent] and clean clipboard copy.
 */
@Composable
fun EmailDraftCard(
    draft: EmailDraftPayload,
    modifier: Modifier = Modifier,
    cardKey: String = "email",
    onOpenInMail: ((EmailDraftPayload) -> Unit)? = null,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberHyloHaptics()
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("${EmailDraftTestTags.CARD_PREFIX}$cardKey"),
        shape = HyloShapeTokens.LargeIncreased,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mail,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.chat_email_draft_title),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = colorScheme.onSurface,
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (draft.to.isNotEmpty()) {
                    EmailDraftMetadataRow(
                        label = stringResource(R.string.chat_email_draft_to),
                        value = draft.to.joinToString(", "),
                    )
                }
                if (draft.cc.isNotEmpty()) {
                    EmailDraftMetadataRow(
                        label = stringResource(R.string.chat_email_draft_cc),
                        value = draft.cc.joinToString(", "),
                    )
                }
                if (draft.subject.isNotBlank()) {
                    EmailDraftMetadataRow(
                        label = stringResource(R.string.chat_email_draft_subject),
                        value = draft.subject,
                        emphasized = true,
                    )
                }
            }

            if (draft.body.isNotBlank()) {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))
                Text(
                    text = draft.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface,
                    maxLines = 16,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        if (onOpenInMail != null) {
                            onOpenInMail(draft)
                        } else {
                            openEmailDraftIntent(context = context, draft = draft)
                        }
                    },
                    shape = HyloShapeTokens.Full,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag("${EmailDraftTestTags.OPEN_MAIL_PREFIX}$cardKey"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.chat_email_draft_open_in_mail),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                FilledTonalButton(
                    onClick = {
                        haptics(HyloHapticEvent.TAP)
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText(
                                "Email draft",
                                formatEmailDraftForClipboard(draft),
                            ),
                        )
                        copied = true
                    },
                    shape = HyloShapeTokens.Full,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colorScheme.surfaceContainerHigh,
                        contentColor = if (copied) colorScheme.tertiary else colorScheme.onSurfaceVariant,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag("${EmailDraftTestTags.COPY_DRAFT_PREFIX}$cardKey"),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (copied) R.string.chat_email_draft_copied else R.string.chat_email_draft_copy,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmailDraftMetadataRow(
    label: String,
    value: String,
    emphasized: Boolean = false,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (emphasized) {
                MaterialTheme.typography.titleSmallEmphasized
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = colorScheme.onSurface,
        )
    }
}
