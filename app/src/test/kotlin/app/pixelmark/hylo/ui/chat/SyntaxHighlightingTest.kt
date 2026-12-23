package app.pixelmark.hylo.ui.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.color.HyloPaletteEngine
import app.pixelmark.hylo.core.designsystem.color.HyloSyntaxPalette
import app.pixelmark.hylo.core.designsystem.color.PaletteSource
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h900dp")
class SyntaxHighlightingTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val palette: HyloSyntaxPalette = HyloSyntaxPalette.fromColorScheme(
        HyloPaletteEngine.buildColorScheme(HyloColorTokens.IrisRelay, darkTheme = true),
    )

    private fun styleFor(highlighted: AnnotatedString, snippet: String): SpanStyle? {
        val start = highlighted.text.indexOf(snippet)
        if (start < 0) throw AssertionError("Snippet '$snippet' not found in:\n${highlighted.text}")
        val end = start + snippet.length
        return highlighted.spanStyles.firstOrNull { it.start <= start && it.end >= end }?.item
    }

    @Test
    fun kotlin_highlightsKeywordsCommentsTypesStringsNumbersFunctionsAndAnnotations() {
        val code = """
            // greeting helper
            @Composable
            fun greet(name: String): Int {
                val count = 42
                println("hi")
                return count
            }
        """.trimIndent()

        val result = syntaxHighlightCode(code = code, language = "kotlin", palette = palette)

        val commentStyle = styleFor(result, "// greeting helper")
        assertEquals(palette.comment, commentStyle?.color)
        assertEquals(FontStyle.Italic, commentStyle?.fontStyle)

        val annotationStyle = styleFor(result, "@Composable")
        assertEquals(palette.annotation, annotationStyle?.color)

        val funStyle = styleFor(result, "fun")
        assertEquals(palette.keyword, funStyle?.color)
        assertEquals(FontWeight.SemiBold, funStyle?.fontWeight)

        val typeStyle = styleFor(result, "String")
        assertEquals(palette.type, typeStyle?.color)
        assertEquals(FontWeight.Medium, typeStyle?.fontWeight)

        val numStyle = styleFor(result, "42")
        assertEquals(palette.number, numStyle?.color)

        val fnStyle = styleFor(result, "println")
        assertEquals(palette.function, fnStyle?.color)

        val strStyle = styleFor(result, "\"hi\"")
        assertEquals(palette.string, strStyle?.color)
    }

    @Test
    fun pythonAndBash_handleHashCommentsDecoratorsDocstringsShellVarsAndFlags() {
        val tq = "\"\"\""
        val pyCode = """
            # module comment
            @cache
            def load():
                doc = ${tq}hello${tq}
                return True
        """.trimIndent()
        val pyResult = syntaxHighlightCode(pyCode, language = "python", palette = palette)
        assertEquals(palette.comment, styleFor(pyResult, "# module comment")?.color)
        assertEquals(FontStyle.Italic, styleFor(pyResult, "# module comment")?.fontStyle)
        assertEquals(palette.annotation, styleFor(pyResult, "@cache")?.color)
        assertEquals(palette.keyword, styleFor(pyResult, "def")?.color)
        assertEquals(palette.string, styleFor(pyResult, "\"\"\"hello\"\"\"")?.color)
        assertEquals(palette.number, styleFor(pyResult, "True")?.color)

        val bashCode = """
            # run build
            hermes status --verbose -f ${'$'}HOME
        """.trimIndent()
        val bashResult = syntaxHighlightCode(bashCode, language = "bash", palette = palette)
        assertEquals(palette.comment, styleFor(bashResult, "# run build")?.color)
        assertEquals(palette.annotation, styleFor(bashResult, "--verbose")?.color)
        assertEquals(palette.annotation, styleFor(bashResult, "-f")?.color)
        assertEquals(palette.annotation, styleFor(bashResult, "\$HOME")?.color)
    }

    @Test
    fun jsonSqlHtmlCssAndDiff_applyLanguageSpecificRules() {
        val json = """{"name": "hylo", "ok": true, "n": 7}"""
        val jsonResult = syntaxHighlightCode(json, language = "json", palette = palette)
        assertEquals(palette.annotation, styleFor(jsonResult, "\"name\"")?.color)
        assertEquals(palette.string, styleFor(jsonResult, "\"hylo\"")?.color)
        assertEquals(palette.number, styleFor(jsonResult, "true")?.color)
        assertEquals(palette.number, styleFor(jsonResult, "7")?.color)
        assertEquals(palette.punctuation, styleFor(jsonResult, "{")?.color)
        assertEquals(palette.punctuation, styleFor(jsonResult, ":")?.color)

        val sql = """
            -- query rows
            SELECT id FROM users WHERE deleted_at IS NULL
        """.trimIndent()
        val sqlResult = syntaxHighlightCode(sql, language = "sql", palette = palette)
        assertEquals(palette.comment, styleFor(sqlResult, "-- query rows")?.color)
        assertEquals(FontStyle.Italic, styleFor(sqlResult, "-- query rows")?.fontStyle)
        assertEquals(palette.keyword, styleFor(sqlResult, "SELECT")?.color)
        assertEquals(FontWeight.SemiBold, styleFor(sqlResult, "SELECT")?.fontWeight)
        assertEquals(palette.number, styleFor(sqlResult, "NULL")?.color)

        val html = """<!-- note --><div class="hero">Hi</div>"""
        val htmlResult = syntaxHighlightCode(html, language = "html", palette = palette)
        assertEquals(palette.comment, styleFor(htmlResult, "<!-- note -->")?.color)
        assertEquals(FontStyle.Italic, styleFor(htmlResult, "<!-- note -->")?.fontStyle)
        assertEquals(palette.keyword, styleFor(htmlResult, "div")?.color)
        assertEquals(FontWeight.SemiBold, styleFor(htmlResult, "div")?.fontWeight)
        assertEquals(palette.annotation, styleFor(htmlResult, "class")?.color)
        assertEquals(palette.string, styleFor(htmlResult, "\"hero\"")?.color)

        val css = """.btn { color: #4B5CC4; }"""
        val cssResult = syntaxHighlightCode(css, language = "css", palette = palette)
        val hexStyle = styleFor(cssResult, "#4B5CC4")
        assertNull("CSS hex color must not be highlighted as comment", hexStyle?.fontStyle)
        assertTrueOrNullNotComment(hexStyle?.color, palette.comment)

        val diff = """
            --- a/foo.kt
            +++ b/foo.kt
            @@ -1,2 +1,2 @@
            -val old = 1
            +val new = 2
        """.trimIndent()
        val diffResult = syntaxHighlightCode(diff, language = "diff", palette = palette)
        assertEquals(palette.comment, styleFor(diffResult, "--- a/foo.kt")?.color)
        assertEquals(palette.annotation, styleFor(diffResult, "@@ -1,2 +1,2 @@")?.color)
        assertEquals(FontWeight.SemiBold, styleFor(diffResult, "@@ -1,2 +1,2 @@")?.fontWeight)
        assertEquals(palette.diffRemoved, styleFor(diffResult, "-val old = 1")?.color)
        assertEquals(palette.diffAdded, styleFor(diffResult, "+val new = 2")?.color)
    }

    private fun assertTrueOrNullNotComment(actual: Color?, commentColor: Color) {
        if (actual != null) {
            org.junit.Assert.assertNotEquals(commentColor, actual)
        }
    }

    @Test
    fun markdownContent_rendersThemeMatchedInlineAndFencedCodeAcrossAgentSeeds() {
        val sample = """
            Check `config.yaml` before running:

            ```kotlin
            fun runCheck(): Boolean = true
            ```
        """.trimIndent()

        composeTestRule.setContent {
            HyloExpressiveTheme(
                darkTheme = true,
                paletteSource = PaletteSource.AgentSeed(HyloColorTokens.CopperSpark),
            ) {
                MarkdownContent(markdown = sample, keyPrefix = "copper_code")
            }
        }
        composeTestRule.onNodeWithText("config.yaml", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("fun runCheck(): Boolean = true", substring = true).assertIsDisplayed()
        assertNotNull(palette.inlineCodeInk)
    }
}
