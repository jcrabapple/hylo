package app.pixelmark.hylo.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h700dp")
class HyloLatexMathTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun extractMarkdownMath_separatesInlineBlockAndFencedMathWhileProtectingCodeAndCurrency() {
        val raw = """
            Inline ${'$'}x_1 + x_2 = \alpha * \beta${'$'} and \(\frac{a}{b}\).
            Currency stays literal: $5 and $10, Costs $100 today, Save $5 and ${'$'}foo, plus escaped \${'$'}x\${'$'}.
            Inline code `${'$'}y_1 + y_2$` stays code.

            ```kotlin
            val price = "${'$'}1 + ${'$'}2"
            ```

            ```math
            \int_0^\infty e^{-x^2}\,dx = \frac{\sqrt{\pi}}{2}
            ```

            $$
            E = mc^2
            $$

            \[
            \begin{pmatrix} a & b \\ c & d \end{pmatrix}
            \]
        """.trimIndent()

        val extracted = extractMarkdownMath(raw)

        assertEquals(2, extracted.inlineFormulas.size)
        assertEquals("""x_1 + x_2 = \alpha * \beta""", extracted.inlineFormulas[0])
        assertEquals("""\frac{a}{b}""", extracted.inlineFormulas[1])

        assertEquals(3, extracted.blockFormulas.size)
        assertEquals("""\int_0^\infty e^{-x^2}\,dx = \frac{\sqrt{\pi}}{2}""", extracted.blockFormulas[0])
        assertEquals("""E = mc^2""", extracted.blockFormulas[1])
        assertEquals("""\begin{pmatrix} a & b \\ c & d \end{pmatrix}""", extracted.blockFormulas[2])

        assertTrue(extracted.processedMarkdown.contains("$5 and $10"))
        assertTrue(extracted.processedMarkdown.contains("Costs $100 today"))
        assertTrue(extracted.processedMarkdown.contains("Save $5 and ${'$'}foo"))
        assertTrue(extracted.processedMarkdown.contains("""\${'$'}x\${'$'}"""))
        assertTrue(extracted.processedMarkdown.contains("`${'$'}y_1 + y_2$`"))
        assertTrue(extracted.processedMarkdown.contains("```kotlin"))
    }

    @Test
    fun parseLatexMath_andInlineFormatterHandleRichStructuresAndMalformedInputSafely() {
        val inline = buildAnnotatedString {
            appendLatexInlineMath(
                latex = """\alpha_1 + \mathbb{R} \setminus \{0\} + \frac{1}{2} - \sqrt[3]{x + 1} + \binom{n}{k}""",
                mathColor = Color.Black,
            )
        }.text

        assertTrue(inline.contains("α"))
        assertTrue(inline.contains("ℝ"))
        assertTrue(inline.contains("1/2"))
        assertTrue(inline.contains("√(x"))
        assertTrue(inline.contains("−"))

        // Partial/incomplete streaming LaTeX must never throw
        val partialNodes = parseLatexMath("""\frac{1 + \sqrt{x""")
        assertTrue(partialNodes.isNotEmpty())
        val leftOnlyNodes = parseLatexMath("""\left(\begin{pmatrix} 1 & 2""")
        assertTrue(leftOnlyNodes.isNotEmpty())
    }

    @Test
    fun blockMathCard_rendersComplexNestedFormulasInsideSelectionContainerAt320dp() {
        val quadratic = """x = \frac{-b \pm \sqrt{b^2 - 4ac}}{2a}"""
        val matrix = """A = \begin{pmatrix} \alpha & \beta \\ \gamma & \delta \end{pmatrix} + \sum_{i=1}^{n} x_i^2"""
        val piecewise = """f(x) = \begin{cases} x^2 & x \ge 0 \\ -x & x < 0 \end{cases}"""

        composeTestRule.setContent {
            HyloExpressiveTheme {
                SelectionContainer {
                    Column(modifier = Modifier.padding(12.dp)) {
                        HyloMathBlockCard(
                            latex = quadratic,
                            copyTestTag = "math_copy_quad",
                        )
                        HyloMathBlockCard(
                            latex = matrix,
                            copyTestTag = "math_copy_matrix",
                        )
                        HyloLatexBlockMathView(latex = piecewise)
                        Text(
                            text = buildAnnotatedString {
                                append("Inline: ")
                                appendLatexInlineMath("""\Omega \approx \pi r^2""", Color.Unspecified)
                            },
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("math_copy_quad").assertIsDisplayed()
        composeTestRule.onNodeWithTag("math_copy_matrix").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Math formula: $quadratic").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Math formula: $matrix").assertIsDisplayed()
        // HyloMathBlockCard clears fragmented descendant glyph semantics so TalkBack reads only the formula description.
        composeTestRule.onNodeWithText("∑", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("α", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("Inline: Ω", substring = true).assertIsDisplayed()
    }

    @Test
    fun deeplyNestedLatex_capsRecursionDuringParsingAndComposeRendering() {
        val deepFracs = """\frac{""".repeat(80) + "x" + """}{y}""".repeat(80)
        val deepRoots = """\sqrt[""".repeat(60) + "2" + """]{x}""".repeat(60)
        val deepBraces = "{".repeat(100) + "z" + "}".repeat(100)

        fun maxAstDepth(node: LatexNode): Int = when (node) {
            is LatexNode.Group -> 1 + (node.children.maxOfOrNull(::maxAstDepth) ?: 0)
            is LatexNode.Script -> 1 + maxOf(maxAstDepth(node.base), node.sub?.let(::maxAstDepth) ?: 0, node.sup?.let(::maxAstDepth) ?: 0)
            is LatexNode.Fraction -> 1 + maxOf(maxAstDepth(node.numerator), maxAstDepth(node.denominator))
            is LatexNode.Radical -> 1 + maxOf(node.index?.let(::maxAstDepth) ?: 0, maxAstDepth(node.radicand))
            is LatexNode.BigOp -> 1 + maxOf(node.sub?.let(::maxAstDepth) ?: 0, node.sup?.let(::maxAstDepth) ?: 0)
            is LatexNode.Delimited -> 1 + maxAstDepth(node.body)
            is LatexNode.Accent -> 1 + maxAstDepth(node.body)
            is LatexNode.Matrix -> 1 + (node.rows.flatten().maxOfOrNull(::maxAstDepth) ?: 0)
            else -> 1
        }

        val parsedFracs = parseLatexMath(deepFracs)
        val parsedRoots = parseLatexMath(deepRoots)
        val parsedBraces = parseLatexMath(deepBraces)
        assertTrue(parsedFracs.isNotEmpty())
        assertTrue(parsedRoots.isNotEmpty())
        assertTrue(parsedBraces.isNotEmpty())
        assertTrue(parsedFracs.maxOf(::maxAstDepth) <= 26)
        assertTrue(parsedRoots.maxOf(::maxAstDepth) <= 26)
        assertTrue(parsedBraces.maxOf(::maxAstDepth) <= 26)

        val inlineText = buildAnnotatedString {
            appendLatexInlineMath(deepFracs, Color.Black)
        }.text
        assertTrue(inlineText.contains("x"))

        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column {
                    HyloLatexBlockMathView(latex = deepFracs)
                    HyloLatexBlockMathView(latex = deepRoots)
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun latexParser_capsInputCharsAstNodesAndMatrixGridDimensions() {
        fun countAstNodes(node: LatexNode): Int = 1 + when (node) {
            is LatexNode.Group -> node.children.sumOf(::countAstNodes)
            is LatexNode.Script -> countAstNodes(node.base) +
                (node.sub?.let(::countAstNodes) ?: 0) +
                (node.sup?.let(::countAstNodes) ?: 0)
            is LatexNode.Fraction -> countAstNodes(node.numerator) + countAstNodes(node.denominator)
            is LatexNode.Radical -> (node.index?.let(::countAstNodes) ?: 0) + countAstNodes(node.radicand)
            is LatexNode.BigOp -> (node.sub?.let(::countAstNodes) ?: 0) + (node.sup?.let(::countAstNodes) ?: 0)
            is LatexNode.Delimited -> countAstNodes(node.body)
            is LatexNode.Accent -> countAstNodes(node.body)
            is LatexNode.Matrix -> node.rows.flatten().sumOf(::countAstNodes)
            is LatexNode.TextRun, is LatexNode.Operator, is LatexNode.Space, LatexNode.LineBreak -> 0
        }

        // 1. > 4,096 chars + > 512 AST nodes
        val hugeInput = "x + ".repeat(1_500) + "y"
        assertTrue(hugeInput.length > 4_096)
        val parsedHuge = parseLatexMath(hugeInput)
        val totalNodes = parsedHuge.sumOf(::countAstNodes)
        assertTrue("Expected AST nodes <= 512 but was $totalNodes", totalNodes in 1..512)

        // 2. Matrix grid > 32 x 16: verify both row cap (<= 32) and column cap (<= 16)
        val tallMatrixLatex = "\\begin{pmatrix}\n" +
            List(40) { "a & b" }.joinToString(" \\\\\n") +
            "\n\\end{pmatrix}"
        val tallMatrix = parseLatexMath(tallMatrixLatex).filterIsInstance<LatexNode.Matrix>().single()
        assertEquals(32, tallMatrix.rows.size)

        val wideRow = (1..25).joinToString(" & ") { "a" }
        val wideMatrixLatex = "\\begin{pmatrix}\n" +
            List(4) { wideRow }.joinToString(" \\\\\n") +
            "\n\\end{pmatrix}"
        val wideMatrix = parseLatexMath(wideMatrixLatex).filterIsInstance<LatexNode.Matrix>().single()
        assertEquals(4, wideMatrix.rows.size)
        assertTrue("Expected <= 16 cols per row", wideMatrix.rows.all { it.size == 16 })
    }

    @Test
    fun blockMathCard_unboundedHorizontalConstraints_doesNotThrow() {
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Box(
                    modifier = Modifier.wrapContentWidth(unbounded = true),
                ) {
                    HyloMathBlockCard(
                        latex = """\frac{a + b}{c + d}""",
                        copyTestTag = "unbounded_math_copy",
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("unbounded_math_copy").assertIsDisplayed()
    }

    @Test
    fun deeplyNestedStructuralLatex_rendersAllSinglePassLayoutsCleanly() {
        // Depth-16 nested Fraction/Radical/Delimited/Accent/Matrix: would trigger O(2^16) intrinsic queries with IntrinsicSize
        val nested = (1..8).fold("""\hat{x} + \begin{pmatrix} 1 & 2 \\ 3 & 4 \end{pmatrix}""") { acc, _ ->
            """\frac{\sqrt{$acc}}{\left(y\right)}"""
        }
        composeTestRule.setContent {
            HyloExpressiveTheme {
                HyloLatexBlockMathView(latex = nested)
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("1", substring = true).assertExists()
    }
}
