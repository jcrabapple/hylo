package app.pixelmark.hylo.core.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3BBrowserRecordProtocolTest {

    @Test
    fun `wire dtos decode and redact secrets in toString`() {
        val metaJson = """
            {
              "type": "meta",
              "url": "https://billing.acme.com/invoices",
              "is_secure": true,
              "record_supported": true,
              "recording_id": "rec_99",
              "recording_active": true,
              "recording_paused": false,
              "recording_step_count": 3
            }
        """.trimIndent()
        val meta = HyloJson.decodeFromString(BrowserStreamMetaEvent.serializer(), metaJson)
        assertEquals(true, meta.recordSupported)
        assertEquals("rec_99", meta.recordingId)
        assertTrue(meta.recordingActive)
        assertEquals(3, meta.recordingStepCount)

        val step = BrowserRecordedStep(
            stepIndex = 2,
            action = "fill",
            urlPattern = "https://billing.acme.com/login",
            role = "textbox",
            accessibleName = "Password",
            valuePreview = "hunter2-ultra-secret",
            inputType = "password",
            autocomplete = "current-password",
        )
        assertFalse(step.toString().contains("hunter2-ultra-secret"))
        assertTrue(step.toString().contains("[REDACTED]"))

        val synthJson = """
            {
              "recording_id": "rec_99",
              "skill_name": "acme-billing-export",
              "skill_category": "browser",
              "skill_markdown": "---\nname: acme-billing-export\n---\nEnter {{vault:billing.acme.com}}",
              "suggested_routine_name": "Export Acme Invoices",
              "suggested_schedule": "0 9 * * 1",
              "suggested_prompt": "Run acme-billing-export",
              "placeholders": ["{{vault:billing.acme.com}}"],
              "warnings": []
            }
        """.trimIndent()
        val synth = HyloJson.decodeFromString(BrowserRecordingSynthesizeResponse.serializer(), synthJson)
        assertEquals("acme-billing-export", synth.skillName)
        assertEquals(listOf("{{vault:billing.acme.com}}"), synth.placeholders)
        assertFalse(synth.toString().contains("{{vault:billing.acme.com}}"))
        assertTrue(synth.toString().contains("[REDACTED]"))
    }

    @Test
    fun `scrubStep fails closed across password otp card high entropy tokens and keeps benign inputs`() {
        val pwd = BrowserRecordRedactor.scrubStep(
            BrowserRecordedStep(
                stepIndex = 1,
                action = "fill",
                urlPattern = "https://www.portal.acme.com/login",
                accessibleName = "Password",
                inputType = "password",
                autocomplete = "current-password",
                valuePreview = "my-secret-pass",
            ),
        )
        assertTrue(pwd.redacted)
        assertNull(pwd.valuePreview)
        assertEquals("{{vault:portal.acme.com}}", pwd.redactedPlaceholder)

        val otp = BrowserRecordRedactor.scrubStep(
            BrowserRecordedStep(
                stepIndex = 2,
                action = "fill",
                urlPattern = "https://portal.acme.com/2fa",
                accessibleName = "Authenticator Code",
                autocomplete = "one-time-code",
                valuePreview = "482910",
            ),
        )
        assertTrue(otp.redacted)
        assertNull(otp.valuePreview)
        assertEquals("{{ask_user:authenticator_code}}", otp.redactedPlaceholder)

        val tokenStep = BrowserRecordRedactor.scrubStep(
            BrowserRecordedStep(
                stepIndex = 3,
                action = "fill",
                urlPattern = "https://console.cloud.dev/settings",
                accessibleName = "Webhook Header",
                valuePreview = "Bearer sk-proj-supersecretkeyvalue1234",
            ),
        )
        assertTrue(tokenStep.redacted)
        assertNull(tokenStep.valuePreview)
        assertEquals("{{vault:console.cloud.dev}}", tokenStep.redactedPlaceholder)

        val benign = BrowserRecordRedactor.scrubStep(
            BrowserRecordedStep(
                stepIndex = 4,
                action = "fill",
                urlPattern = "https://portal.acme.com/reports",
                role = "searchbox",
                accessibleName = "Filter invoices",
                valuePreview = "Q4 unpaid",
            ),
        )
        assertFalse(benign.redacted)
        assertEquals("Q4 unpaid", benign.valuePreview)
        assertEquals("searchbox \"Filter invoices\"", benign.semanticTargetSummary())
    }

    @Test
    fun `sanitizeDraftMarkdown and local fallback draft never retain raw tokens or card numbers`() {
        val raw = """
            Use token ghp_SuperSecretGitHubToken123456 and card 4532 0151 1283 0366,
            then verify with {{ask_user:totp}}.
        """.trimIndent()
        val report = BrowserRecordRedactor.sanitizeDraftMarkdown(raw, "https://github.com/settings")
        assertFalse(report.sanitizedMarkdown.contains("ghp_SuperSecretGitHubToken123456"))
        assertFalse(report.sanitizedMarkdown.contains("4532 0151 1283 0366"))
        assertEquals(2, report.redactedRawSecretCount)
        assertEquals(listOf("{{vault:github.com}}", "{{ask_user:totp}}"), report.placeholders)

        val fallback = BrowserRecordRedactor.synthesizeLocalFallbackDraft(
            recordingId = "rec_1",
            origin = "https://billing.acme.com/login",
            steps = listOf(
                BrowserRecordedStep(
                    stepIndex = 1,
                    action = "fill",
                    urlPattern = "https://billing.acme.com/login",
                    role = "textbox",
                    accessibleName = "Password",
                    inputType = "password",
                    valuePreview = "do-not-leak-me",
                ),
                BrowserRecordedStep(
                    stepIndex = 2,
                    action = "click",
                    urlPattern = "https://billing.acme.com/reports",
                    role = "button",
                    accessibleName = "Download CSV",
                ),
            ),
            goalHint = "Export monthly billing CSV",
        )
        assertEquals("export-monthly-billing-csv", fallback.skillName)
        assertFalse(fallback.skillMarkdown.contains("do-not-leak-me"))
        assertTrue(fallback.skillMarkdown.contains("{{vault:billing.acme.com}}"))
        assertTrue(fallback.skillMarkdown.contains("Download CSV"))
        assertTrue(fallback.placeholders.contains("{{vault:billing.acme.com}}"))
        assertTrue(fallback.warnings.isNotEmpty())
    }

    @Test
    fun `scrubStep handles multi-token autocomplete, redacts url query text accessibleName, validates placeholder, and catches new secret formats`() {
        val multiTokenPwd = BrowserRecordRedactor.scrubStep(
            BrowserRecordedStep(
                stepIndex = 1,
                action = "fill",
                urlPattern = "https://portal.acme.com/login",
                accessibleName = "Account field",
                autocomplete = "section-login current-password",
                valuePreview = "plain-secret-pw",
            ),
        )
        assertTrue(multiTokenPwd.redacted)
        assertNull(multiTokenPwd.valuePreview)

        val multiTokenCc = BrowserRecordRedactor.scrubStep(
            BrowserRecordedStep(
                stepIndex = 2,
                action = "fill",
                urlPattern = "https://checkout.acme.com/pay",
                accessibleName = "Card",
                autocomplete = "billing cc-number",
                valuePreview = "not-a-luhn-value",
            ),
        )
        assertTrue(multiTokenCc.redacted)
        assertNull(multiTokenCc.valuePreview)

        val badPlaceholder = BrowserRecordRedactor.scrubStep(
            BrowserRecordedStep(
                stepIndex = 3,
                action = "fill",
                urlPattern = "https://portal.acme.com/login",
                inputType = "password",
                redacted = true,
                redactedPlaceholder = "sk_live_forgedPlaceholder1234",
                valuePreview = "secret",
            ),
        )
        assertEquals("{{vault:portal.acme.com}}", badPlaceholder.redactedPlaceholder)

        val urlAndLabelStep = BrowserRecordRedactor.scrubStep(
            BrowserRecordedStep(
                stepIndex = 4,
                action = "click",
                urlPattern = "https://portal.acme.com/oauth/callback?token=tok_secret&code=918273&tab=billing#access_token=eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.sig",
                accessibleName = "Copy sk_live_1234567890abcdef",
                visibleText = "Key AIzaSyDummyKey123456789012345 and SSN 123-45-6789",
            ),
        )
        assertTrue(urlAndLabelStep.redacted)
        assertFalse(urlAndLabelStep.urlPattern.contains("tok_secret"))
        assertFalse(urlAndLabelStep.urlPattern.contains("918273"))
        assertFalse(urlAndLabelStep.urlPattern.contains("eyJhbGciOi"))
        assertTrue(urlAndLabelStep.urlPattern.contains("tab=billing"))
        assertFalse(urlAndLabelStep.accessibleName.contains("sk_live_1234567890abcdef"))
        assertFalse(urlAndLabelStep.visibleText.contains("AIzaSyDummyKey123456789012345"))
        assertFalse(urlAndLabelStep.visibleText.contains("123-45-6789"))

        val pemAndPackageTokens = """
            slack=xoxb-1234567890-abcdef
            gitlab=glpat-abcdefghijklmnopqrst
            hf=hf_abcdefghijklmnopqrstuvwxyz
            npm=npm_abcdefghijklmnopqrstuvwxyz
            -----BEGIN RSA PRIVATE KEY-----
            MIIEowIBAAKCAQEAtestkeymaterial
            -----END RSA PRIVATE KEY-----
        """.trimIndent()
        val report = BrowserRecordRedactor.sanitizeDraftMarkdown(pemAndPackageTokens, "https://dev.acme.com")
        assertFalse(report.sanitizedMarkdown.contains("xoxb-1234567890-abcdef"))
        assertFalse(report.sanitizedMarkdown.contains("glpat-abcdefghijklmnopqrst"))
        assertFalse(report.sanitizedMarkdown.contains("hf_abcdefghijklmnopqrstuvwxyz"))
        assertFalse(report.sanitizedMarkdown.contains("npm_abcdefghijklmnopqrstuvwxyz"))
        assertFalse(report.sanitizedMarkdown.contains("BEGIN RSA PRIVATE KEY"))
        assertTrue(report.redactedRawSecretCount >= 5)
    }

    @Test
    fun `browser record redactor regexes use android icu safe braces`() {
        val patterns = mutableListOf<Pair<String, String>>()
        for (field in BrowserRecordRedactor::class.java.declaredFields) {
            field.isAccessible = true
            val value = field.get(BrowserRecordRedactor)
            when (value) {
                is Regex -> patterns += field.name to value.pattern
                is Collection<*> -> value.forEachIndexed { idx, item ->
                    if (item is Regex) {
                        patterns += "${field.name}[$idx]" to item.pattern
                    }
                }
            }
        }
        assertTrue("Expected Regex fields on BrowserRecordRedactor", patterns.isNotEmpty())
        val quantifierPrefix = Regex("""^\{\d+(?:,\d*)?\}""")
        for ((name, pattern) in patterns) {
            var i = 0
            var inCharClass = false
            while (i < pattern.length) {
                val c = pattern[i]
                if (c == '\\') {
                    i += 2
                    continue
                }
                if (inCharClass) {
                    if (c == ']') inCharClass = false
                    i++
                    continue
                }
                if (c == '[') {
                    inCharClass = true
                    i++
                    continue
                }
                if (c == '{') {
                    val match = quantifierPrefix.find(pattern.substring(i))
                    assertTrue(
                        "Unescaped '{' in BrowserRecordRedactor.$name at index $i: $pattern",
                        match != null,
                    )
                    i += match!!.value.length
                    continue
                }
                assertTrue(
                    "Unescaped '}' in BrowserRecordRedactor.$name at index $i: $pattern",
                    c != '}',
                )
                i++
            }
        }
    }
}
