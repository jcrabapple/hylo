package app.pixelmark.hylo.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import app.pixelmark.hylo.core.database.prefs.ChatReadingTypography
import app.pixelmark.hylo.core.database.prefs.ReadingFontFamily
import app.pixelmark.hylo.core.database.prefs.ReadingLineSpacing
import app.pixelmark.hylo.core.database.prefs.ReadingParagraphSpacing

class EditorialConsoleHelpersTest {

    @Test
    fun contextUsageBadgeLabel_formatsUsedAndPercentConsistently() {
        assertEquals(
            "41k · 4%",
            ContextUsageSummary(contextUsedTokens = 41_000L, contextPercent = 4).badgeLabel,
        )
        assertEquals(
            "84k · 42%",
            ContextUsageSummary(
                contextMaxTokens = 200_000L,
                contextUsedTokens = 84_000L,
                promptTokens = 80_000L,
                completionTokens = 4_000L,
            ).badgeLabel,
        )
        assertEquals(
            "42%",
            ContextUsageSummary(contextPercent = 42).badgeLabel,
        )
        assertEquals(
            "2.1M tok",
            ContextUsageSummary(contextUsedTokens = 2_100_000L).badgeLabel,
        )
        assertNull(ContextUsageSummary().badgeLabel)
    }

    @Test
    fun insertSeparatorSoftBreaks_breaksSeparatorsWithoutBreakingSchemesOrShortCode() {
        assertEquals("short_id", insertSeparatorSoftBreaks("short_id"))

        val route = insertSeparatorSoftBreaks("/api/browser/recordings/{id}/synthesize")
        assertTrue(route.contains("/\u200B"))
        assertFalse(route.endsWith("\u200B"))

        val url = insertSeparatorSoftBreaks("https://example.com/a/b?x=1")
        assertFalse(url.contains(":\u200B//"))
        assertFalse(url.contains(":/\u200B/"))
        assertFalse(url.contains("://\u200B"))
        assertTrue(url.contains("example.\u200Bcom/\u200Ba/\u200Bb?\u200Bx=1"))

        val symbol = insertSeparatorSoftBreaks("Accessibility.getPartialAXTree")
        assertEquals("Accessibility.\u200BgetPartialAXTree", symbol)

        val capability = insertSeparatorSoftBreaks("browser_record_v1")
        assertEquals("browser_\u200Brecord_\u200Bv1", capability)
    }

    @Test
    fun structuredPromptParser_detectsSectionsKeyValuesAndRoutesWithoutFalsePositives() {
        assertNull(StructuredPromptParser.parse("Just a regular conversational sentence.\nNothing structured here."))
        assertNull(StructuredPromptParser.parse("https://example.com/path\nhttp://localhost:8080\nNotes only"))

        val mixedIntake = StructuredPromptParser.parse(
            """
            — Interests —
            Pace: Balanced
            Flights: Confirm seats
            IAD -> IAH  06:30-08:36
            """.trimIndent(),
        )
        assertNotNull(mixedIntake)
        assertEquals(
            listOf(
                StructuredPromptEntry.Section("Interests"),
                StructuredPromptEntry.KeyValue("Pace", "Balanced", isMonospace = false),
                StructuredPromptEntry.KeyValue("Flights", "Confirm seats", isMonospace = false),
                StructuredPromptEntry.RouteLine("IAD -> IAH  06:30-08:36"),
            ),
            mixedIntake!!.entries,
        )

        val pureKv = StructuredPromptParser.parse(
            """
            Destination: Costa Rica
            Dates: Dec 12-19
            Route: IAD -> SJO  07:00-11:30
            """.trimIndent(),
        )
        assertNotNull(pureKv)
        assertTrue((pureKv!!.entries[2] as StructuredPromptEntry.KeyValue).isMonospace)
    }

    @Test
    fun resolveModelProviderBrand_prefersUnderlyingModelMakerOverAggregator() {
        assertEquals(
            ModelProviderBrand.ANTHROPIC,
            resolveModelProviderBrand("anthropic/claude-sonnet-4-5", "openrouter"),
        )
        assertEquals(
            ModelProviderBrand.GEMINI,
            resolveModelProviderBrand("google/gemini-3-pro", "openrouter"),
        )
        assertEquals(
            ModelProviderBrand.OPENAI,
            resolveModelProviderBrand("openai/gpt-5", "openrouter"),
        )
        assertEquals(
            ModelProviderBrand.XAI,
            resolveModelProviderBrand("x-ai/grok-4", "openrouter"),
        )
        assertEquals(
            ModelProviderBrand.NOUS,
            resolveModelProviderBrand("nousresearch/hermes-4", "openrouter"),
        )
        assertEquals(
            ModelProviderBrand.OPENROUTER,
            resolveModelProviderBrand("custom/unknown-model", "openrouter"),
        )
        assertEquals(
            ModelProviderBrand.GEMINI,
            resolveModelProviderBrand("gemini/gemini-4-hydrogen", ""),
        )
        assertEquals(
            ModelProviderBrand.OLLAMA,
            resolveModelProviderBrand("custom-local", "ollama"),
        )
        assertEquals(
            ModelProviderBrand.GENERIC,
            resolveModelProviderBrand("", ""),
        )
    }

    @Test
    fun resolveReadingMetrics_computesAsymmetricRhythmAndClampsScales() {
        val defaultMetrics = resolveReadingMetrics(ChatReadingTypography.DEFAULT)
        assertEquals(15.5f, defaultMetrics.bodySizeSp, 0.01f)
        assertEquals(0f, defaultMetrics.letterSpacingEm, 0.001f)
        assertTrue(defaultMetrics.headingSizeSp(1) > defaultMetrics.headingSizeSp(2))
        assertTrue(defaultMetrics.headingSizeSp(2) > defaultMetrics.headingSizeSp(3))
        assertEquals(defaultMetrics.bodySizeSp, defaultMetrics.headingSizeSp(4), 0.01f)

        val h1 = MdBlockNode.HeadingBlock(level = 1, inlines = emptyList())
        val h2 = MdBlockNode.HeadingBlock(level = 2, inlines = emptyList())
        val p = MdBlockNode.ParagraphBlock(inlines = emptyList())

        assertTrue(defaultMetrics.listItemGapDp < defaultMetrics.headingBottomGapDp)
        assertTrue(defaultMetrics.headingBottomGapDp < defaultMetrics.paragraphGapDp)
        assertTrue(defaultMetrics.paragraphGapDp < defaultMetrics.headingTopGapDp)
        assertEquals(defaultMetrics.headingTopGapDp, defaultMetrics.blockGapAfter(p, h2), 0.01f)
        assertEquals(defaultMetrics.headingBottomGapDp, defaultMetrics.blockGapAfter(h1, p), 0.01f)
        assertEquals(defaultMetrics.headingBottomGapDp, defaultMetrics.blockGapAfter(h1, h2), 0.01f)
        assertEquals(defaultMetrics.paragraphGapDp, defaultMetrics.blockGapAfter(p, p), 0.01f)

        val enlarged = resolveReadingMetrics(
            ChatReadingTypography(
                fontFamily = ReadingFontFamily.SERIF,
                textScalePercent = 200, // clamped to 135%
                lineSpacing = ReadingLineSpacing.AIRY,
                paragraphSpacing = ReadingParagraphSpacing.GENEROUS,
                codeScalePercent = 50, // clamped to 85%
                wrapCodeLines = true,
                wideTextSpacing = true,
            ),
        )
        assertEquals(15.5f * 1.35f, enlarged.bodySizeSp, 0.01f)
        assertEquals(enlarged.bodySizeSp * 1.80f, enlarged.bodyLineHeightSp, 0.02f)
        assertEquals(0.12f, enlarged.letterSpacingEm, 0.001f)
        assertEquals(13.0f * 1.35f * 0.85f, enlarged.codeBlockSizeSp, 0.02f)
    }

    @Test
    fun formatGfmTableForClipboard_stripsMarkdownToCleanTsv() {
        val table = MdBlockNode.GfmTableBlock(
            headers = listOf(
                listOf(MdInlineNode.Bold(listOf(MdInlineNode.Plain("Command")))),
                listOf(MdInlineNode.Plain("Purpose")),
            ),
            rows = listOf(
                listOf(
                    listOf(MdInlineNode.CodeSpan("hermes status")),
                    listOf(MdInlineNode.Plain("Show gateway health")),
                ),
                listOf(
                    listOf(
                        MdInlineNode.SafeLink(
                            url = "https://example.com",
                            children = listOf(MdInlineNode.Plain("Docs")),
                        ),
                    ),
                    listOf(MdInlineNode.Italic(listOf(MdInlineNode.Plain("Reference")))),
                ),
            ),
        )
        assertEquals(
            "Command\tPurpose\nhermes status\tShow gateway health\nDocs\tReference",
            formatGfmTableForClipboard(table),
        )
    }
}
