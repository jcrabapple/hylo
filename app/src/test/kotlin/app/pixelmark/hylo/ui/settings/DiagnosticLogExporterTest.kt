package app.pixelmark.hylo.ui.settings

import java.io.File
import java.io.FileInputStream
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticLogExporterTest {

    private val sampleMetadata = DiagnosticDeviceMetadata(
        appVersionName = "1.14.0",
        appVersionCode = 28,
        appFlavor = "foss",
        androidSdkInt = 35,
        androidRelease = "15",
        deviceManufacturer = "Google",
        deviceModel = "Pixel 9",
        timestampUtc = "2026-04-19T12:34:56Z",
        locale = "en-US",
        timeZoneId = "America/New_York",
        applicationId = "app.pixelmark.hylo",
        buildType = "debug",
    )

    @Test
    fun redactDiagnosticText_scrubsSecretsHeadersUrlsPemKeysAndQueryParams() {
        val samplePem = buildString {
            appendLine("-----BEGIN PRIVATE KEY-----")
            appendLine("MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQDummySecretKey")
            appendLine("SECONDLINEOFPRIVATEKEYMATERIAL1234567890")
            append("-----END PRIVATE KEY-----")
        }
        val raw = buildString {
            appendLine("04-19 12:00:01.001  1234  1234 I HyloNet: Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ1c2VyIn0.superSig999")
            appendLine("04-19 12:00:01.002  1234  1234 W HyloNet: Proxy-Authorization: Basic dXNlcjpwYXNzMTIz")
            appendLine("04-19 12:00:01.003  1234  1234 D HyloNet: Cookie: session=cookieSecretVal777; theme=dark")
            appendLine("04-19 12:00:01.004  1234  1234 D HyloNet: keys sk-proj-AbCdEfGhIjKlMnOpQrStUvWx ghp_1234567890abcdef1234567890abcdef AIzaSyDummyGoogleApiKey123456789012 tskey-auth-k1234567890abcdef")
            appendLine("04-19 12:00:01.005  1234  1234 E HyloNet: connect https://alice:hunter2pass@gateway.example.com/rpc")
            appendLine("04-19 12:00:01.006  1234  1234 E HyloNet: ws wss://admin:tailpass99@100.88.12.34:8642/ws?ticket=ws_ticket_9911&token=tok_abc_8822&password=pw_7733&secret=sec_6644&cookie=ck_5555")
            appendLine("04-19 12:00:01.007  1234  1234 E HyloNet: fallback devuser:lansecret@192.168.1.42 and root:boxpw@hermes.tail1234.ts.net")
            appendLine("04-19 12:00:01.008  1234  1234 I HyloEnv: HERMES_GATEWAY_TOKEN=hermes_tok_live_987654321 HERMES_API_SECRET=hermes_sec_112233")
            appendLine("""04-19 12:00:01.009  1234  1234 D HyloChat: {"prompt": "My private user prompt content"}""")
            appendLine(samplePem)
            appendLine("java.io.IOException: Gateway connection reset")
            appendLine("    at app.pixelmark.hylo.core.network.GatewaySessionEngine.connect(GatewaySessionEngine.kt:120)")
        }

        val redacted = redactDiagnosticText(raw)

        val forbiddenSecrets = listOf(
            "superSig999",
            "dXNlcjpwYXNzMTIz",
            "cookieSecretVal777",
            "sk-proj-AbCdEfGhIjKlMnOpQrStUvWx",
            "ghp_1234567890abcdef1234567890abcdef",
            "AIzaSyDummyGoogleApiKey123456789012",
            "tskey-auth-k1234567890abcdef",
            "alice:hunter2pass",
            "hunter2pass",
            "admin:tailpass99",
            "tailpass99",
            "ws_ticket_9911",
            "tok_abc_8822",
            "pw_7733",
            "sec_6644",
            "ck_5555",
            "devuser:lansecret",
            "lansecret",
            "root:boxpw",
            "boxpw",
            "hermes_tok_live_987654321",
            "hermes_sec_112233",
            "My private user prompt content",
            "MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQDummySecretKey",
            "SECONDLINEOFPRIVATEKEYMATERIAL1234567890",
        )
        forbiddenSecrets.forEach { secret ->
            assertFalse("Expected secret '$secret' to be redacted, got:\n$redacted", redacted.contains(secret))
        }

        assertTrue(redacted.contains("[redacted]"))
        assertTrue(redacted.contains("[redacted-private-key]"))
        assertTrue(redacted.contains("[redacted-secret]"))
        assertFalse("Should not produce double-bracketed redaction tokens", redacted.contains("[redacted]]"))
        // Safe diagnostic details and stack frames remain readable for troubleshooting.
        assertTrue(redacted.contains("java.io.IOException: Gateway connection reset"))
        assertTrue(redacted.contains("GatewaySessionEngine.connect(GatewaySessionEngine.kt:120)"))
    }

    @Test
    fun buildRedactedDiagnosticFiles_andWriteDiagnosticZip_produceValidRedactedArchive() {
        val rawLogcat = buildString {
            appendLine("04-19 12:34:55.100  5000  5000 I HyloApp: Started Hylo 1.14.0")
            appendLine("04-19 12:34:55.200  5000  5000 W HyloNet: Authorization: Bearer secret_bearer_token_4242")
            appendLine("04-19 12:34:55.300  5000  5000 E HyloNet: url https://bob:mySecretPw@100.64.2.5:8642/?ticket=secret_ticket_88")
            appendLine("04-19 12:34:55.400  5000  5000 W HyloEnv: HERMES_AUTH_TOKEN=super_secret_hermes_val key=sk-ant-api03-abcdef1234567890")
        }
        val extraNotes = "User note with leaked token Bearer note_secret_token_99 and ghp_abcdef1234567890abcdef1234567890"

        val entries = buildRedactedDiagnosticFiles(
            metadata = sampleMetadata,
            rawLogcat = rawLogcat,
            extraNotes = extraNotes,
        )

        assertEquals(listOf(DIAGNOSTIC_SUMMARY_ENTRY, DIAGNOSTIC_LOGCAT_ENTRY), entries.keys.toList())
        val summary = entries.getValue(DIAGNOSTIC_SUMMARY_ENTRY)
        assertTrue(summary.contains("1.14.0 (build 28)"))
        assertTrue(summary.contains("foss / debug"))
        assertTrue(summary.contains("Android: 15 (SDK 35)"))
        assertTrue(summary.contains("Google Pixel 9"))
        assertTrue(summary.contains("2026-04-19T12:34:56Z"))
        assertTrue(summary.contains("en-US"))
        assertTrue(summary.contains("America/New_York"))
        assertTrue(summary.contains("Redaction notice:"))
        assertFalse(summary.contains("note_secret_token_99"))
        assertFalse(summary.contains("ghp_abcdef1234567890abcdef1234567890"))

        val tempDir = Files.createTempDirectory("hylo_diag_zip_test").toFile()
        try {
            val zipFile = File(tempDir, "hylo-diagnostics-test.zip")
            writeDiagnosticZip(outputFile = zipFile, entries = entries)

            assertTrue(zipFile.isFile)
            assertTrue(zipFile.length() > 0L)

            val unzipped = LinkedHashMap<String, String>()
            ZipInputStream(FileInputStream(zipFile)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    unzipped[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                    zis.closeEntry()
                }
            }

            assertEquals(setOf(DIAGNOSTIC_SUMMARY_ENTRY, DIAGNOSTIC_LOGCAT_ENTRY), unzipped.keys)
            assertEquals(summary, unzipped[DIAGNOSTIC_SUMMARY_ENTRY])
            assertEquals(entries[DIAGNOSTIC_LOGCAT_ENTRY], unzipped[DIAGNOSTIC_LOGCAT_ENTRY])

            val rawZipLatin1 = zipFile.readBytes().toString(Charsets.ISO_8859_1)
            val allUnzippedText = unzipped.values.joinToString("\n")
            val secrets = listOf(
                "secret_bearer_token_4242",
                "mySecretPw",
                "secret_ticket_88",
                "super_secret_hermes_val",
                "sk-ant-api03-abcdef1234567890",
                "note_secret_token_99",
                "ghp_abcdef1234567890abcdef1234567890",
            )
            secrets.forEach { secret ->
                assertFalse("Unzipped entries must not contain $secret", allUnzippedText.contains(secret))
                assertFalse("Raw ZIP bytes must not contain $secret", rawZipLatin1.contains(secret))
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun clampUtf8Tail_respectsByteLimitWithoutBreakingMultiByteUtf8OrSurrogates() {
        // Mix of 4-byte emoji (🚀), 3-byte CJK (日), 2-byte accented (é), and ASCII lines.
        val multiByteLine = "04-19 12:00:00.000 I Hylo: 🚀 日本語 café status=ok\n"
        val hugeInput = buildString {
            repeat(6_000) { idx ->
                append("line=$idx ")
                append(multiByteLine)
            }
            append("FINAL_TAIL_MARKER_🚀_日本語_café\n")
        }
        assertTrue(hugeInput.toByteArray(Charsets.UTF_8).size > MAX_DIAGNOSTIC_LOGCAT_BYTES)

        val entries = buildRedactedDiagnosticFiles(
            metadata = sampleMetadata,
            rawLogcat = hugeInput,
        )
        val clamped = entries.getValue(DIAGNOSTIC_LOGCAT_ENTRY)
        val clampedBytes = clamped.toByteArray(Charsets.UTF_8)

        assertTrue(
            "Clamped logcat must fit within 256 KB, actual=${clampedBytes.size}",
            clampedBytes.size <= MAX_DIAGNOSTIC_LOGCAT_BYTES,
        )
        assertTrue(clamped.contains("FINAL_TAIL_MARKER_🚀_日本語_café"))
        assertTrue(clamped.startsWith("[truncated:"))
        assertFalse("Clamped text must not contain U+FFFD replacement chars", clamped.contains('\uFFFD'))

        // Strictly verify UTF-8 byte sequence validity with REPORT error actions.
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val decoded = decoder.decode(java.nio.ByteBuffer.wrap(clampedBytes)).toString()
        assertEquals(clamped, decoded)

        // Also test tight clamping on a single unbroken line of 4-byte surrogate-pair emojis.
        val emojiOnly = "🚀".repeat(500) // 2000 UTF-8 bytes
        val tightlyClamped = clampUtf8Tail(emojiOnly, maxBytes = 123)
        val tightBytes = tightlyClamped.toByteArray(Charsets.UTF_8)
        assertTrue(tightBytes.size <= 123)
        assertFalse(tightlyClamped.contains('\uFFFD'))
        val tightDecoded = decoder.reset().decode(java.nio.ByteBuffer.wrap(tightBytes)).toString()
        assertEquals(tightlyClamped, tightDecoded)
    }

    @Test
    fun pruneOldDiagnosticZips_keepsOnlyNewestThreeAndPreservesOtherFiles() {
        val tempDir = Files.createTempDirectory("hylo_diag_prune_test").toFile()
        try {
            val files = (1..5).map { idx ->
                File(tempDir, "hylo-diagnostics-20260419-00000$idx.zip").apply {
                    writeText("zip-$idx")
                    setLastModified(1_700_000_000_000L + idx * 1_000L)
                }
            }
            val unrelatedFile = File(tempDir, "shared_photo_1.jpg").apply {
                writeText("image-bytes")
            }

            pruneOldDiagnosticZips(tempDir, maxRetainedFiles = MAX_RETAINED_DIAGNOSTIC_ZIPS)

            assertFalse(files[0].exists())
            assertFalse(files[1].exists())
            assertTrue(files[2].exists())
            assertTrue(files[3].exists())
            assertTrue(files[4].exists())
            assertTrue(unrelatedFile.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun writeDiagnosticZip_sanitizesPathTraversalEntryNames() {
        val tempDir = Files.createTempDirectory("hylo_diag_zipslip_test").toFile()
        try {
            val zipFile = File(tempDir, "safe.zip")
            writeDiagnosticZip(
                outputFile = zipFile,
                entries = mapOf("../nested/../../summary.txt" to "safe-body"),
            )
            val entryNames = mutableListOf<String>()
            ZipInputStream(FileInputStream(zipFile)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryNames += entry.name
                    zis.closeEntry()
                }
            }
            assertEquals(listOf("nested/summary.txt"), entryNames)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
