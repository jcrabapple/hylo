package app.pixelmark.hylo.core.genui.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.LinkAnnotation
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
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class GenUiMathTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun genUiInlineAndMarkdownFallback_renderInlineAndBlockMathWhilePreservingCurrency() {
        val inlineAnnotated = buildGenUiInlineAnnotatedString(
            markdown = """Energy $\alpha^2 + \beta_1^2$ costs $5 and $10.""",
            linkColor = Color.Blue,
            codeBackground = Color.LightGray,
        )
        assertTrue(inlineAnnotated.text.contains("α"))
        assertTrue(inlineAnnotated.text.contains("β"))
        assertTrue(inlineAnnotated.text.contains("$5 and $10"))

        val formula = """\int_0^1 \frac{x^2}{2}\,dx = \frac{1}{6}"""
        val fallbackMarkdown = """
            ### Theorem

            Area is $\pi r_0^2$ and total is $12 and $15.

            $$
            $formula
            $$
        """.trimIndent()

        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column(modifier = Modifier.padding(12.dp)) {
                    GenUiInlineText(text = """Ratio $\lambda_1 / \lambda_2$ equals 2""")
                    GenUiMarkdownFallbackView(markdown = fallbackMarkdown)
                }
            }
        }

        composeTestRule.onNodeWithText("Ratio λ", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Area is π", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("$12 and $15", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Math formula: $formula").assertIsDisplayed()
        composeTestRule.onNodeWithText("∫", substring = true).assertIsDisplayed()
    }

    @Test
    fun genUiInlineText_autolinksBareAndBoldUrlsWithoutTrailingFormatting() {
        val annotated = buildGenUiInlineAnnotatedString(
            markdown = "Check **https://example.com/guide** and https://example.org/docs.",
            linkColor = Color.Blue,
            codeBackground = Color.LightGray,
        )
        val links = annotated.getLinkAnnotations(0, annotated.length)
            .mapNotNull { (it.item as? LinkAnnotation.Url)?.url }
        assertEquals(
            listOf("https://example.com/guide", "https://example.org/docs"),
            links,
        )
    }
}
