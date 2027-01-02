package app.pixelmark.hylo.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class MarkdownMathAndAutoTitleTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun parseMarkdownBlocks_extractsBlockMathAndInlineMathWithoutManglingUnderscoresOrCurrency() {
        val md = """
            ### Quadratic Formula

            Given ${'$'}x_1 * x_2 = c/a${'$'} and \(\alpha + \beta = -b/a\). Costs $5 and $10 or `${'$'}z_1$` stay literal.

            $$
            x = \frac{-b \pm \sqrt{b^2 - 4ac}}{2a}
            $$

            ```math
            \sum_{k=1}^{n} k = \frac{n(n+1)}{2}
            ```
        """.trimIndent()

        val blocks = parseMarkdownBlocks(md)
        assertEquals(4, blocks.size)
        assertTrue(blocks[0] is MdBlockNode.HeadingBlock)
        val para = blocks[1] as MdBlockNode.ParagraphBlock
        assertTrue(para.inlines.any { it is MdInlineNode.InlineMath && it.latex == """x_1 * x_2 = c/a""" })
        assertTrue(para.inlines.any { it is MdInlineNode.InlineMath && it.latex == """\alpha + \beta = -b/a""" })
        assertTrue(para.inlines.any { it is MdInlineNode.CodeSpan && it.code == """${'$'}z_1$""" })
        assertTrue(para.inlines.any { it is MdInlineNode.Plain && it.text.contains("$5 and $10") })

        val block1 = blocks[2] as MdBlockNode.MathBlock
        assertEquals("""x = \frac{-b \pm \sqrt{b^2 - 4ac}}{2a}""", block1.latex)
        val block2 = blocks[3] as MdBlockNode.MathBlock
        assertEquals("""\sum_{k=1}^{n} k = \frac{n(n+1)}{2}""", block2.latex)
    }

    @Test
    fun markdownContent_rendersInlineAndBlockMathWithCopyTagAndUntouchedCurrency() {
        val md = """
            Let \(\alpha_0 + \beta_0 = \gamma\) and price is $5 and $10.

            $$
            \int_0^\infty e^{-x^2}\,dx = \frac{\sqrt{\pi}}{2}
            $$

            \[
            \begin{pmatrix} 1 & 2 \\ 3 & 4 \end{pmatrix}
            \]
        """.trimIndent()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                MarkdownContent(
                    markdown = md,
                    keyPrefix = "tmath",
                )
            }
        }

        composeTestRule.onNodeWithText("Let α", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("$5 and $10", substring = true).assertIsDisplayed()
        // HyloMathBlockCard clears fragmented descendant glyph semantics so TalkBack reads only the formula description.
        composeTestRule.onNodeWithContentDescription(
            """Math formula: \int_0^\infty e^{-x^2}\,dx = \frac{\sqrt{\pi}}{2}""",
        ).assertIsDisplayed()
        composeTestRule.onNodeWithText("∫", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MATH_COPY_PREFIX}tmath_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_MATH_COPY_PREFIX}tmath_2").assertIsDisplayed()
    }

    @Test
    fun sessionTitleGenerator_handlesUntitledChecksSanitizationAndFallbacks() {
        assertTrue(SessionTitleGenerator.isUntitledSessionTitle(""))
        assertTrue(SessionTitleGenerator.isUntitledSessionTitle("New chat"))
        assertTrue(SessionTitleGenerator.isUntitledSessionTitle("  untitled "))
        assertTrue(SessionTitleGenerator.isUntitledSessionTitle("sess-abc-123", sessionId = "sess-abc-123"))
        assertFalse(SessionTitleGenerator.isUntitledSessionTitle("Quantum Fourier Transform"))

        assertEquals(
            "Explain quantum Fourier transform",
            SessionTitleGenerator.generateFallbackTitle(
                "Hey, can you please explain quantum Fourier transform? Here is extra detail for later.",
            ),
        )
        assertEquals(
            "Refactor Room DAO queries carefully",
            SessionTitleGenerator.generateFallbackTitle(
                "### Please refactor [Room DAO queries](https://example.com/docs) carefully",
            ),
        )
        assertEquals(
            "Fun helloWorld()",
            SessionTitleGenerator.generateFallbackTitle("```kotlin\n// comment\nfun helloWorld() {\n```"),
        )
        assertEquals(
            "Image chat",
            SessionTitleGenerator.generateFallbackTitle("", hasAttachments = true),
        )
        assertEquals(
            "",
            SessionTitleGenerator.generateFallbackTitle("/compact", hasAttachments = false),
        )
        assertEquals(
            "Quoted Title",
            SessionTitleGenerator.sanitizeTitle("  \"Quoted\n   Title\"  "),
        )
    }

    @Test
    fun incrementalDeltaParser_tokenByTokenStreamingMatchesFullParseAcrossBlockTypes() {
        val richDoc = buildString {
            append("# Streaming Architecture\n\n")
            append("First introductory paragraph with **bold**, *italic*, ~~strike~~, and `inlineCode()` spanning enough characters to surpass the incremental split threshold cleanly.\n\n")
            append("- First list item with explanation\n\n  Indented continuation paragraph belonging to the first list item.\n- Second list item\n\n")
            append("1. Ordered item one\n\n2. Ordered item two\n\n")
            append("```kotlin\nfun streamDemo() {\n\n    println(\"inside backtick fence\")\n}\n```\n\n")
            append("~~~python\ndef tilde_demo():\n\n    return 42\n~~~\n\n")
            append("$$\nx = \\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}\n\n+ c\n$$\n\n")
            append("| Feature | Complexity |\n| --- | --- |\n| Cursor | O(1) |\n| Delta | O(1) |\n\n")
            append("> First blockquote line\n> Second blockquote line\n\n")
            append("Final trailing paragraph verifying that streaming equivalence holds through the very last token.\n")
        }
        assertTrue(richDoc.length >= 400)

        val deltaParser = IncrementalMarkdownDeltaParser()
        var pos = 0
        val tokenSize = 7
        while (pos < richDoc.length) {
            pos = (pos + tokenSize).coerceAtMost(richDoc.length)
            val prefix = richDoc.substring(0, pos)
            val incremental = deltaParser.update(prefix)
            val full = groupConsecutiveImageBlocks(parseMarkdownBlocks(prefix))
            assertEquals("Mismatch at streaming offset $pos", full, incremental)
        }
        assertTrue(
            "Expected incremental sealing to engage during streaming",
            deltaParser.parsedSealedLength > 0,
        )
        assertTrue(
            "Expected sealed characters parsed (${deltaParser.totalSealedCharsParsed}) <= document length (${richDoc.length})",
            deltaParser.totalSealedCharsParsed <= richDoc.length.toLong(),
        )
    }

    @Test
    fun incrementalDeltaParser_lateReferenceLinkDefClearsSealedBlocksAndResolvesEarlierLinks() {
        val bodyBeforeDef = buildString {
            append("See the [architecture spec][spec] for full details on streaming rendering.\n\n")
            repeat(5) { idx ->
                append("Paragraph $idx provides enough prose content to push the document well past the incremental split threshold so earlier paragraphs are sealed.\n\n")
            }
            append("Trailing summary paragraph before the reference link definition arrives.\n\n")
        }
        assertTrue(bodyBeforeDef.length >= 400)

        val deltaParser = IncrementalMarkdownDeltaParser()
        val beforeBlocks = deltaParser.update(bodyBeforeDef)
        assertTrue("Expected sealed prefix before late reference definition", deltaParser.parsedSealedLength > 0)
        assertEquals(groupConsecutiveImageBlocks(parseMarkdownBlocks(bodyBeforeDef)), beforeBlocks)

        // Incomplete trailing reference-link definition (no trailing newline yet)
        val withIncompleteRef = bodyBeforeDef + "[spec]: https://example.com/spec"
        val resolvedBeforeNewline = deltaParser.update(withIncompleteRef)
        assertEquals(0, deltaParser.parsedSealedLength)
        assertTrue(deltaParser.sealedBlocks.isEmpty())
        assertEquals(groupConsecutiveImageBlocks(parseMarkdownBlocks(withIncompleteRef)), resolvedBeforeNewline)

        val firstParagraph = resolvedBeforeNewline.first() as MdBlockNode.ParagraphBlock
        assertTrue(
            "Expected earlier reference link to resolve once late definition arrived",
            firstParagraph.inlines.any { it is MdInlineNode.SafeLink && it.url == "https://example.com/spec" },
        )

        // Complete trailing newline commits hasReferenceLinkDef
        val withCompleteRef = "$withIncompleteRef\n"
        val resolvedAfterNewline = deltaParser.update(withCompleteRef)
        assertTrue(deltaParser.cursor.hasReferenceLinkDef)
        assertEquals(0, deltaParser.parsedSealedLength)
        assertEquals(groupConsecutiveImageBlocks(parseMarkdownBlocks(withCompleteRef)), resolvedAfterNewline)
    }

    @Test
    fun incrementalCursor_incompleteTrailingLineNeverCommitsPrematurely() {
        val baseList = buildString {
            append("Introductory paragraph that is long enough to exceed the four-hundred-character split threshold so any committed top-level split would immediately activate when a non-continuation line completes.\n\n")
            append("Second introductory paragraph with additional filler text to ensure we are comfortably past the four-hundred-character incremental split threshold before starting the ordered list section in this test.\n\n")
            append("1. First ordered item\n\n")
        }
        assertTrue(baseList.length >= 400)

        val cursor = IncrementalMarkdownSplitCursor()
        val stepBase = cursor.advance(baseList)
        val committedBeforeIncomplete = cursor.committedOffset
        val splitBeforeIncomplete = stepBase.safeSplit
        assertEquals(baseList.length, committedBeforeIncomplete)

        // Incomplete line "2" could become "2. Second ordered item" on the next token
        val stepIncomplete = cursor.advance(baseList + "2")
        assertEquals(committedBeforeIncomplete, cursor.committedOffset)
        assertEquals(splitBeforeIncomplete, stepIncomplete.safeSplit)

        // Completing it as "2. Second ordered item\n" must recognize it as a list continuation and NOT split the list
        val withSecondItem = baseList + "2. Second ordered item\n"
        val stepComplete = cursor.advance(withSecondItem)
        assertEquals(withSecondItem.length, cursor.committedOffset)
        assertEquals(splitBeforeIncomplete, stepComplete.safeSplit)

        // Incomplete fence "``" must not commit before becoming "```kotlin\n"
        val beforeFence = withSecondItem + "\n"
        cursor.advance(beforeFence)
        val committedBeforeFence = cursor.committedOffset
        cursor.advance(beforeFence + "``")
        assertEquals(committedBeforeFence, cursor.committedOffset)
        assertEquals(null, cursor.inCodeFenceChar)
        cursor.advance(beforeFence + "```kotlin\n")
        assertEquals('`', cursor.inCodeFenceChar)
        assertEquals(3, cursor.codeFenceLen)
    }

    @Test
    fun incrementalDeltaParser_nonMonotonicEditsAndShrinkResetAndMatchFullParse() {
        val initialDoc = buildString {
            repeat(6) { idx ->
                append("Paragraph $idx with sufficient prose to exceed the incremental split threshold and seal multiple top-level blocks.\n\n")
            }
            append("Active tail paragraph.\n")
        }
        val deltaParser = IncrementalMarkdownDeltaParser()
        assertEquals(
            groupConsecutiveImageBlocks(parseMarkdownBlocks(initialDoc)),
            deltaParser.update(initialDoc),
        )
        assertTrue(deltaParser.parsedSealedLength > 0)
        val genBeforeEdit = deltaParser.cursor.generation

        // In-place edit before committedOffset (same length)
        val editedSameLen = initialDoc.replaceFirst("Paragraph 0", "Edited___ 0")
        assertEquals(initialDoc.length, editedSameLen.length)
        val editedBlocks = deltaParser.update(editedSameLen)
        assertTrue("Expected cursor generation to increment on prefix mutation", deltaParser.cursor.generation > genBeforeEdit)
        assertEquals(groupConsecutiveImageBlocks(parseMarkdownBlocks(editedSameLen)), editedBlocks)

        // Shrink document
        val genBeforeShrink = deltaParser.cursor.generation
        val shrunk = "Short replacement paragraph."
        val shrunkBlocks = deltaParser.update(shrunk)
        assertTrue("Expected cursor generation to increment on shrink", deltaParser.cursor.generation > genBeforeShrink)
        assertEquals(0, deltaParser.parsedSealedLength)
        assertEquals(groupConsecutiveImageBlocks(parseMarkdownBlocks(shrunk)), shrunkBlocks)
    }

    @Test
    fun incrementalDeltaParser_benchmarkParsedCharactersGrowLinearlyWithMessageLength() {
        fun buildMultiParagraphDoc(paragraphCount: Int): String = buildString {
            repeat(paragraphCount) { idx ->
                append("Paragraph $idx discusses streaming incremental Markdown parsing with **formatting**, `code($idx)`, and steady prose length.\n\n")
            }
            append("Final streaming tail paragraph.")
        }

        fun streamAndMeasure(doc: String): Pair<Long, List<MdBlockNode>> {
            val parser = IncrementalMarkdownDeltaParser()
            var lastBlocks: List<MdBlockNode> = emptyList()
            var pos = 0
            val chunkSize = 24
            while (pos < doc.length) {
                pos = (pos + chunkSize).coerceAtMost(doc.length)
                lastBlocks = parser.update(doc.substring(0, pos))
            }
            return parser.totalSealedCharsParsed to lastBlocks
        }

        val doc20 = buildMultiParagraphDoc(20)
        val doc40 = buildMultiParagraphDoc(40)

        val (sealedChars20, blocks20) = streamAndMeasure(doc20)
        val (sealedChars40, blocks40) = streamAndMeasure(doc40)

        assertEquals(groupConsecutiveImageBlocks(parseMarkdownBlocks(doc20)), blocks20)
        assertEquals(groupConsecutiveImageBlocks(parseMarkdownBlocks(doc40)), blocks40)

        // Each sealed character must be parsed at most once (linear O(N), never quadratic O(N^2))
        assertTrue("Expected positive sealed chars for 20 paragraphs", sealedChars20 > 0)
        assertTrue("Expected sealedChars20 ($sealedChars20) <= doc20.length (${doc20.length})", sealedChars20 <= doc20.length)
        assertTrue("Expected sealedChars40 ($sealedChars40) <= doc40.length (${doc40.length})", sealedChars40 <= doc40.length)

        val growthRatio = sealedChars40.toDouble() / sealedChars20.toDouble()
        assertTrue(
            "Expected linear sealed-char growth (~2.0x for 2x paragraphs), got $growthRatio (20p=$sealedChars20, 40p=$sealedChars40)",
            growthRatio in 1.7..2.4,
        )
    }

    @Test
    fun markdownContent_streamsGrowingMarkdownAndResolvesLateReferenceLink() {
        val part1 = buildString {
            append("Read the [streaming guide][guide] for incremental rendering details.\n\n")
            repeat(4) { idx ->
                append("Streamed paragraph $idx contains enough prose characters to cross the incremental sealing threshold during live updates.\n\n")
            }
            append("Current streaming tail.")
        }
        val part2 = "$part1\n\n[guide]: https://example.com/streaming-guide\n"

        var currentMarkdown by mutableStateOf(part1)
        composeTestRule.setContent {
            HyloExpressiveTheme {
                MarkdownContent(
                    markdown = currentMarkdown,
                    keyPrefix = "inc_stream",
                )
            }
        }

        composeTestRule.waitUntil(5_000L) {
            runCatching {
                composeTestRule.onNodeWithText("Streamed paragraph 0", substring = true).assertIsDisplayed()
                composeTestRule.onNodeWithText("Current streaming tail.", substring = true).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        currentMarkdown = part2
        composeTestRule.waitUntil(5_000L) {
            runCatching {
                composeTestRule.onNodeWithText("streaming guide", substring = true).assertIsDisplayed()
                composeTestRule.onNodeWithText("Streamed paragraph 3", substring = true).assertIsDisplayed()
                composeTestRule.onNodeWithText("Current streaming tail.", substring = true).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
    }
}
