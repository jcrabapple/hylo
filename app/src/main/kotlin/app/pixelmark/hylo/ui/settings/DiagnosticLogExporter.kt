package app.pixelmark.hylo.ui.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import androidx.core.content.FileProvider
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.ui.chat.CameraCaptureStorage
import app.pixelmark.hylo.ui.common.GatewayErrorMapper
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal const val DIAGNOSTIC_SUMMARY_ENTRY = "summary.txt"
internal const val DIAGNOSTIC_LOGCAT_ENTRY = "app-logcat.txt"
internal const val MAX_DIAGNOSTIC_LOGCAT_BYTES = 256 * 1024
internal const val MAX_RETAINED_DIAGNOSTIC_ZIPS = 3

private const val DIAGNOSTICS_SUBDIR = "diagnostics"
private const val DIAGNOSTIC_ZIP_PREFIX = "hylo-diagnostics-"
private const val DIAGNOSTIC_ZIP_SUFFIX = ".zip"
private const val MAX_LOGCAT_LINES = 500
private const val LOGCAT_TIMEOUT_MS = 3_000L
private const val MAX_RAW_LOGCAT_READ_BYTES = 1024 * 1024
private const val GATEWAY_SANITIZER_CHUNK_LIMIT = 180
private const val LOG_TRUNCATION_NOTICE =
    "[truncated: kept most recent redacted log entries within 256 KB limit]\n"

private val FILENAME_UTC_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US).withZone(ZoneOffset.UTC)

/**
 * Non-sensitive device and application metadata included in `summary.txt`.
 */
internal data class DiagnosticDeviceMetadata(
    val appVersionName: String,
    val appVersionCode: Int,
    val appFlavor: String,
    val androidSdkInt: Int,
    val androidRelease: String,
    val deviceManufacturer: String,
    val deviceModel: String,
    val timestampUtc: String,
    val locale: String,
    val timeZoneId: String,
    val applicationId: String = BuildConfig.APPLICATION_ID,
    val buildType: String = BuildConfig.BUILD_TYPE,
)

internal fun currentDiagnosticDeviceMetadata(
    now: Instant = Instant.now(),
): DiagnosticDeviceMetadata = DiagnosticDeviceMetadata(
    appVersionName = BuildConfig.VERSION_NAME,
    appVersionCode = BuildConfig.VERSION_CODE,
    appFlavor = BuildConfig.FLAVOR.ifBlank { "default" },
    androidSdkInt = Build.VERSION.SDK_INT,
    androidRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "unknown" },
    deviceManufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "unknown" },
    deviceModel = Build.MODEL.orEmpty().ifBlank { "unknown" },
    timestampUtc = now.toString(),
    locale = Locale.getDefault().toLanguageTag().ifBlank { "und" },
    timeZoneId = TimeZone.getDefault().id.ifBlank { "UTC" },
)

private val pemPrivateKeyBlockRegex = Regex(
    """-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY-----(?:[\s\S]*?-----END (?:[A-Z0-9 ]+ )?PRIVATE KEY-----|[\s\S]*)""",
)
private val urlUserinfoRegex = Regex(
    """(?i)\b([a-z][a-z0-9+.-]{1,15}://)([^/\s@]+)@""",
)
private val bareCredentialHostRegex = Regex(
    """(?i)(?<![A-Za-z0-9._%+-])([A-Za-z0-9._-]+:[^\s/@]+)@((?:\d{1,3}\.){3}\d{1,3}|[a-z0-9-]+(?:\.[a-z0-9-]+)*\.(?:ts\.net|local|lan|internal)\b|localhost\b)""",
)
private val authHeaderRegex = Regex(
    """(?i)\b(authorization|proxy-authorization|x-auth-token|x-api-key|x-hermes-token|x-access-token)\s*([:=])\s*(?:\[redacted\]|"[^"]*"|'[^']*'|[^\r\n;}\]]+)""",
)
private val cookieHeaderRegex = Regex(
    """(?i)\b(cookie|set-cookie)\s*([:=])\s*(?:\[redacted\]|"[^"]*"|'[^']*'|[^\r\n}\]]+)""",
)
private val authSchemeTokenRegex = Regex(
    """(?i)\b(bearer|basic|digest)\s+[A-Za-z0-9._~+/=-]+""",
)
private val tokenSchemeRegex = Regex(
    """(?i)\b(token)\s+(?!bearer\b|basic\b|digest\b|\[redacted\])[A-Za-z0-9._~+/=-]+""",
)
private val hermesSecretAssignmentRegex = Regex(
    """(?i)\b(HERMES_[A-Z0-9_]*(?:TOKEN|SECRET|KEY|PASSWORD|PASSWD|COOKIE|TICKET|AUTH|CREDENTIAL)[A-Z0-9_]*)\s*([:=])\s*(?:\[redacted\]|"[^"]*"|'[^']*'|[^\s,;'"}\]&]+)""",
)
private val sensitiveQueryParamRegex = Regex(
    """(?i)([?&;])((?:[a-z0-9_.-]*(?:token|secret|password|passwd|pwd|passcode|cookie|ticket|api[-_]?key|apikey|auth|session[-_]?id|sid|sig|signature|credential|jwt|bearer|private[-_]?key))[a-z0-9_.-]*)=(?:\[redacted\]|[^&\s#"'<>]+)""",
)
private val sensitiveKeyValueRegex = Regex(
    """(?i)(?<![A-Za-z0-9])("?(?:[a-z0-9]+[-_])*(?:x[-_]api[-_]key|api[-_]?key|apikey|access[-_]?token|id[-_]?token|auth[-_]?token|refresh[-_]?token|session[-_]?token|client[-_]?secret|signing[-_]?secret|webhook[-_]?secret|ws[-_]?ticket|ticket|cookie|token|secret|password|passwd|pwd|passcode|credential|private[-_]?key|session[-_]?id|sid|sig|signature)"?)\s*([:=])\s*(?:\[redacted\]|"(?:\\.|[^"\\])*"|'[^']*'|[^\s,;'"}\]&]+)""",
)
private val jsonPromptOrMessageRegex = Regex(
    """(?i)("(?:prompt|system_prompt|user_prompt|chat_message|user_message|assistant_message|message_content|message_body|raw_prompt)"\s*:\s*)"(?:\\.|[^"\\])*["]""",
)
private val kvPromptOrMessageRegex = Regex(
    """(?i)\b(prompt|system_prompt|user_prompt|chat_message|message_content)\s*([:=])\s*(?:\[redacted\]|"(?:\\.|[^"\\])*"|'[^']*'|[^\r\n;,}\]]+)""",
)
private val knownSecretTokenRegexes = listOf(
    Regex("""\bsk-[A-Za-z0-9_-]{12,}\b"""),
    Regex("""\bsk_(?:live|test)_[A-Za-z0-9_-]{12,}\b"""),
    Regex("""\bAIza[0-9A-Za-z_-]{20,}\b"""),
    Regex("""\bgh[pousr]_[A-Za-z0-9_]{16,}\b"""),
    Regex("""\bgithub_pat_[A-Za-z0-9_]{16,}\b"""),
    Regex("""\bxox[baprs]-[A-Za-z0-9-]{10,}\b"""),
    Regex("""\bglpat-[A-Za-z0-9_-]{12,}\b"""),
    Regex("""\bhf_[A-Za-z0-9]{12,}\b"""),
    Regex("""\bnpm_[A-Za-z0-9]{12,}\b"""),
    Regex("""\bwhsec_[A-Za-z0-9_-]{12,}\b"""),
    Regex("""\btskey-[A-Za-z0-9_-]{12,}\b"""),
    Regex("""\b(?:AKIA|ASIA)[A-Z0-9]{16}\b"""),
    Regex("""\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}(?:\.[A-Za-z0-9_-]+)?\b"""),
)
private val stackTraceIndicatorRegex = Regex(
    """(?i)(?:^\s*(?:at\s+[A-Za-z0-9_.$]+\(|Caused by:|Traceback \(most recent call last\):|\.\.\.\s+\d+\s+more)|File "[^"\r\n]+", line \d+|\bat\s+[A-Za-z0-9_.$]+\([^)\r\n]*\)|\bCaused by:)""",
)

/**
 * Applies thorough belt-and-suspenders redaction to diagnostic text while preserving
 * multiline structure and safe stack frames for troubleshooting.
 */
internal fun redactDiagnosticText(raw: String): String {
    if (raw.isEmpty()) return ""

    var text = raw.replace("\r\n", "\n").replace('\r', '\n')
    // Step 1: Scrub multiline PEM private key blocks before line-oriented passes.
    text = pemPrivateKeyBlockRegex.replace(text, "[redacted-private-key]")

    // Step 2: Belt-and-suspenders full-text redaction across headers, URL credentials,
    // Tailscale/private hosts, HERMES_* secrets, query params, prompts, and known token formats
    // (run before line-level GatewayErrorMapper so multi-token phrases like "token Bearer <secret>"
    // scrub the Bearer credential first).
    text = urlUserinfoRegex.replace(text, "$1[redacted]@")
    text = bareCredentialHostRegex.replace(text, "[redacted]@$2")
    text = authHeaderRegex.replace(text, "$1$2 [redacted]")
    text = cookieHeaderRegex.replace(text, "$1$2 [redacted]")
    text = hermesSecretAssignmentRegex.replace(text, "$1$2[redacted]")
    text = sensitiveQueryParamRegex.replace(text, "$1$2=[redacted]")
    text = authSchemeTokenRegex.replace(text, "$1 [redacted]")
    text = tokenSchemeRegex.replace(text, "$1 [redacted]")
    text = jsonPromptOrMessageRegex.replace(text, "$1\"[redacted]\"")
    text = kvPromptOrMessageRegex.replace(text, "$1$2[redacted]")
    text = sensitiveKeyValueRegex.replace(text, "$1$2[redacted]")
    for (tokenRegex in knownSecretTokenRegexes) {
        text = tokenRegex.replace(text, "[redacted-secret]")
    }

    // Step 3: Reuse GatewayErrorMapper's redactor as defense-in-depth on non-stack-frame lines
    // while preserving multiline structure and Java/Kotlin stack frames.
    text = text.split('\n').joinToString("\n") { line ->
        applyGatewayRedactorDefenseInDepth(line)
    }
    return text.replace(Regex("""\[redacted\]+"""), "[redacted]")
}

private fun applyGatewayRedactorDefenseInDepth(line: String): String {
    if (line.isBlank()) return ""
    if (stackTraceIndicatorRegex.containsMatchIn(line)) return line
    if (line.length <= GATEWAY_SANITIZER_CHUNK_LIMIT) {
        return GatewayErrorMapper.sanitizeTechnicalDetail(line) ?: ""
    }
    // For long non-stack-frame lines, only pass whitespace-bounded segments within
    // GatewayErrorMapper's length window so we never truncate legitimate log lines.
    val tokens = line.split(' ')
    if (tokens.size == 1) return line
    val rebuilt = StringBuilder(line.length)
    val chunk = StringBuilder()
    fun flushChunk() {
        if (chunk.isEmpty()) return
        val candidate = chunk.toString()
        chunk.setLength(0)
        val sanitized = if (candidate.length <= GATEWAY_SANITIZER_CHUNK_LIMIT) {
            GatewayErrorMapper.sanitizeTechnicalDetail(candidate).orEmpty()
        } else {
            candidate
        }
        if (sanitized.isNotEmpty()) {
            if (rebuilt.isNotEmpty()) rebuilt.append(' ')
            rebuilt.append(sanitized)
        }
    }
    for (token in tokens) {
        if (token.isEmpty()) continue
        if (token.length > GATEWAY_SANITIZER_CHUNK_LIMIT) {
            flushChunk()
            if (rebuilt.isNotEmpty()) rebuilt.append(' ')
            rebuilt.append(token)
        } else if (chunk.isNotEmpty() && chunk.length + 1 + token.length > GATEWAY_SANITIZER_CHUNK_LIMIT) {
            flushChunk()
            chunk.append(token)
        } else {
            if (chunk.isNotEmpty()) chunk.append(' ')
            chunk.append(token)
        }
    }
    flushChunk()
    return rebuilt.toString()
}

/**
 * Clamps [text] to at most [maxBytes] UTF-8 bytes by keeping the most recent (tail)
 * complete Unicode code points, never splitting multi-byte UTF-8 sequences or UTF-16 surrogates.
 */
internal fun clampUtf8Tail(
    text: String,
    maxBytes: Int = MAX_DIAGNOSTIC_LOGCAT_BYTES,
    truncationNotice: String = LOG_TRUNCATION_NOTICE,
): String {
    if (maxBytes <= 0) return ""
    val fullBytes = text.toByteArray(Charsets.UTF_8)
    if (fullBytes.size <= maxBytes) return text

    val noticeBytes = truncationNotice.toByteArray(Charsets.UTF_8)
    val useNotice = noticeBytes.size < maxBytes
    val prefix = if (useNotice) truncationNotice else ""
    val budget = if (useNotice) maxBytes - noticeBytes.size else maxBytes

    var startIndex = text.length
    var usedBytes = 0
    while (startIndex > 0) {
        val cp = Character.codePointBefore(text, startIndex)
        val charCount = Character.charCount(cp)
        val cpBytes = utf8ByteLength(cp)
        if (usedBytes + cpBytes > budget) break
        usedBytes += cpBytes
        startIndex -= charCount
    }

    // Align to the next full line when trimming mid-line so log entries remain readable.
    var alignedStart = startIndex
    if (alignedStart > 0 && text[alignedStart - 1] != '\n') {
        val nextNewline = text.indexOf('\n', alignedStart)
        if (nextNewline != -1 && nextNewline + 1 < text.length) {
            alignedStart = nextNewline + 1
        }
    }

    var candidate = prefix + text.substring(alignedStart)
    // Defensive guard if unpaired surrogates caused encoding expansion.
    while (candidate.toByteArray(Charsets.UTF_8).size > maxBytes && candidate.isNotEmpty()) {
        val firstCharCount = Character.charCount(Character.codePointAt(candidate, 0))
        candidate = candidate.substring(firstCharCount)
    }
    return candidate
}

private fun utf8ByteLength(codePoint: Int): Int = when {
    codePoint <= 0x7F -> 1
    codePoint <= 0x7FF -> 2
    codePoint <= 0xFFFF -> 3
    else -> 4
}

/**
 * Pure Kotlin diagnostic bundle builder producing the redacted files written to the ZIP archive.
 */
internal fun buildRedactedDiagnosticFiles(
    metadata: DiagnosticDeviceMetadata,
    rawLogcat: String,
    extraNotes: String = "",
): Map<String, String> {
    val safeVersionName = redactDiagnosticText(metadata.appVersionName)
    val safeFlavor = redactDiagnosticText(metadata.appFlavor)
    val safeBuildType = redactDiagnosticText(metadata.buildType)
    val safeAppId = redactDiagnosticText(metadata.applicationId)
    val safeRelease = redactDiagnosticText(metadata.androidRelease)
    val safeManufacturer = redactDiagnosticText(metadata.deviceManufacturer)
    val safeModel = redactDiagnosticText(metadata.deviceModel)
    val safeTimestamp = redactDiagnosticText(metadata.timestampUtc)
    val safeLocale = redactDiagnosticText(metadata.locale)
    val safeTimeZone = redactDiagnosticText(metadata.timeZoneId)
    val safeNotes = redactDiagnosticText(extraNotes).trim()

    val summary = buildString {
        appendLine("Hylo Diagnostic Summary")
        appendLine("=======================")
        appendLine()
        appendLine("Redaction notice:")
        appendLine("- This bundle contains app/device metadata and recent app-scoped logs only.")
        appendLine("- Chat messages, prompts, gateway tokens, API keys, cookies, credentials,")
        appendLine("  and private keys are excluded and scrubbed by automated redaction.")
        appendLine("- Please review the contents before sharing in public issue trackers.")
        appendLine()
        appendLine("Application")
        appendLine("-----------")
        appendLine("App version: $safeVersionName (build ${metadata.appVersionCode})")
        appendLine("Application ID: $safeAppId")
        appendLine("Flavor / build type: $safeFlavor / $safeBuildType")
        appendLine()
        appendLine("Device & Environment")
        appendLine("--------------------")
        appendLine("Android: $safeRelease (SDK ${metadata.androidSdkInt})")
        appendLine("Device: $safeManufacturer $safeModel")
        appendLine("Timestamp (UTC): $safeTimestamp")
        appendLine("Locale: $safeLocale")
        appendLine("Time zone: $safeTimeZone")
        if (safeNotes.isNotEmpty()) {
            appendLine()
            appendLine("Notes")
            appendLine("-----")
            appendLine(safeNotes)
        }
    }

    val redactedLogcat = if (rawLogcat.isBlank()) {
        "No recent app-scoped logcat entries were available on this device.\n"
    } else {
        val scrubbed = redactDiagnosticText(rawLogcat)
        val normalized = if (scrubbed.endsWith('\n')) scrubbed else "$scrubbed\n"
        clampUtf8Tail(normalized, MAX_DIAGNOSTIC_LOGCAT_BYTES)
    }

    val files = LinkedHashMap<String, String>(2)
    files[DIAGNOSTIC_SUMMARY_ENTRY] = summary
    files[DIAGNOSTIC_LOGCAT_ENTRY] = redactedLogcat
    return files
}

/**
 * Writes [entries] as UTF-8 files inside a ZIP archive at [outputFile].
 */
internal fun writeDiagnosticZip(
    outputFile: File,
    entries: Map<String, String>,
) {
    val parent = outputFile.parentFile
    if (parent != null && !parent.exists()) {
        parent.mkdirs()
    }
    val tempFile = File(
        parent ?: File("."),
        "${outputFile.name}.${UUID.randomUUID().toString().take(8)}.tmp",
    )
    try {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(tempFile))).use { zos ->
            for ((rawName, content) in entries) {
                val safeEntryName = sanitizeZipEntryName(rawName)
                zos.putNextEntry(ZipEntry(safeEntryName))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        if (outputFile.exists()) {
            outputFile.delete()
        }
        if (!tempFile.renameTo(outputFile)) {
            tempFile.copyTo(outputFile, overwrite = true)
            tempFile.delete()
        }
    } catch (err: Throwable) {
        runCatching { tempFile.delete() }
        throw err
    }
}

private fun sanitizeZipEntryName(rawName: String): String {
    val cleaned = rawName
        .replace('\\', '/')
        .split('/')
        .filter { it.isNotBlank() && it != "." && it != ".." }
        .joinToString("/")
    require(cleaned.isNotEmpty()) { "Diagnostic ZIP entry name must not be blank" }
    return cleaned
}

internal fun diagnosticCacheDir(context: Context): File =
    File(CameraCaptureStorage.sharedMediaDir(context), DIAGNOSTICS_SUBDIR).apply { mkdirs() }

internal fun pruneOldDiagnosticZips(
    directory: File,
    maxRetainedFiles: Int = MAX_RETAINED_DIAGNOSTIC_ZIPS,
) {
    if (!directory.isDirectory) return
    val retainedLimit = maxRetainedFiles.coerceAtLeast(0)
    val diagnosticZips = directory.listFiles { file ->
        file.isFile &&
            file.name.startsWith(DIAGNOSTIC_ZIP_PREFIX) &&
            file.name.endsWith(DIAGNOSTIC_ZIP_SUFFIX)
    }?.sortedWith(
        compareByDescending<File> { it.lastModified() }.thenByDescending { it.name },
    ) ?: return

    diagnosticZips.drop(retainedLimit).forEach { staleFile ->
        runCatching { staleFile.delete() }
    }
}

internal fun collectAppLogcat(
    pid: Int = Process.myPid(),
    maxLines: Int = MAX_LOGCAT_LINES,
    timeoutMs: Long = LOGCAT_TIMEOUT_MS,
): String = runCatching {
    val process = ProcessBuilder(
        "logcat",
        "-d",
        "-t",
        maxLines.toString(),
        "--pid",
        pid.toString(),
    ).redirectErrorStream(true).start()

    val outputBytes = ByteArrayOutputStream()
    val readerThread = Thread {
        runCatching {
            process.inputStream.use { input ->
                val buffer = ByteArray(8192)
                var totalRead = 0
                while (totalRead < MAX_RAW_LOGCAT_READ_BYTES) {
                    val toRead = minOf(buffer.size, MAX_RAW_LOGCAT_READ_BYTES - totalRead)
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) break
                    outputBytes.write(buffer, 0, read)
                    totalRead += read
                }
            }
        }
    }.apply {
        name = "hylo-diagnostic-logcat"
        isDaemon = true
        start()
    }

    readerThread.join(timeoutMs)
    if (readerThread.isAlive) {
        process.destroyForcibly()
        readerThread.join(250L)
    } else if (!process.waitFor(500L, TimeUnit.MILLISECONDS)) {
        process.destroyForcibly()
    }

    outputBytes.toByteArray().toString(Charsets.UTF_8)
}.getOrElse { err ->
    "App logcat capture unavailable (${err::class.simpleName ?: "error"}).\n"
}

/**
 * Generates a redacted diagnostic ZIP under Hylo's FileProvider-accessible cache directory
 * (`cacheDir/shared_media/diagnostics/`) and automatically prunes older bundles.
 */
internal fun exportRedactedDiagnosticsZip(context: Context): Result<File> = runCatching {
    val now = Instant.now()
    val metadata = currentDiagnosticDeviceMetadata(now = now)
    val rawLogcat = collectAppLogcat()
    val entries = buildRedactedDiagnosticFiles(
        metadata = metadata,
        rawLogcat = rawLogcat,
    )
    val dir = diagnosticCacheDir(context)
    val stamp = FILENAME_UTC_FORMATTER.format(now)
    val suffix = UUID.randomUUID().toString().replace("-", "").take(6)
    val outputFile = File(dir, "$DIAGNOSTIC_ZIP_PREFIX${stamp}_$suffix$DIAGNOSTIC_ZIP_SUFFIX")
    writeDiagnosticZip(outputFile = outputFile, entries = entries)
    pruneOldDiagnosticZips(directory = dir, maxRetainedFiles = MAX_RETAINED_DIAGNOSTIC_ZIPS)
    outputFile
}

/**
 * Shares a diagnostic ZIP file via Android's share sheet using Hylo's configured [FileProvider].
 * Returns `true` if a chooser activity was launched, or `false` if sharing was unavailable.
 */
internal fun shareDiagnosticZip(
    context: Context,
    zipFile: File,
): Boolean {
    if (!zipFile.isFile) return false
    return try {
        val uri = FileProvider.getUriForFile(
            context,
            CameraCaptureStorage.fileProviderAuthority(context),
            zipFile,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Hylo diagnostic logs (${BuildConfig.VERSION_NAME})")
            clipData = ClipData.newRawUri("Hylo diagnostic logs", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Share diagnostic logs").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
