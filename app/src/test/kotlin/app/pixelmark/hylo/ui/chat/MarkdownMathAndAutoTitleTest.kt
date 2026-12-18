package app.pixelmark.hylo.ui.chat

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
        composeTestRule.onNodeWithText("∫", substring = true).assertIsDisplayed()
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
}
