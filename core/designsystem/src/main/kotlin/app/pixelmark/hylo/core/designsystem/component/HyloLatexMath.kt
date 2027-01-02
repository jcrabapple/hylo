package app.pixelmark.hylo.core.designsystem.component

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import app.pixelmark.hylo.core.designsystem.R
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import kotlin.math.min

// ── 1. Code-Aware Markdown Math Pre-Extractor ────────────────────────────────────────────────────

const val MATH_BLOCK_SENTINEL_PREFIX: String = "\uE000MB"
const val MATH_INLINE_SENTINEL_PREFIX: String = "\uE000MI"
const val MATH_SENTINEL_SUFFIX: String = "\uE001"

private val BLOCK_MATH_FENCE_LANGUAGES = setOf("math", "latex", "tex")
private val STANDALONE_BLOCK_SENTINEL_REGEX =
    Regex("""^\uE000MB(\d+)\uE001$""")
private val ANY_MATH_SENTINEL_REGEX =
    Regex("""\uE000(MB|MI)(\d+)\uE001""")
private val CURRENCY_MATH_SYNTAX_CHARS =
    setOf('\\', '^', '_', '=', '+', '-', '*', '/', '<', '>', '(', ')', '{', '}', '[', ']', '~', '|')

@Immutable
data class ExtractedMarkdownMath(
    val processedMarkdown: String,
    val blockFormulas: List<String>,
    val inlineFormulas: List<String>,
)

@Immutable
data class MathSentinelSegment(
    val text: String = "",
    val inlineFormula: String? = null,
    val blockFormula: String? = null,
)

/**
 * Splits a Markdown text node around PUA math sentinels produced by [extractMarkdownMath].
 */
fun splitTextByMathSentinels(
    text: String,
    extracted: ExtractedMarkdownMath,
): List<MathSentinelSegment> {
    if (text.indexOf('\uE000') < 0) {
        return if (text.isEmpty()) emptyList() else listOf(MathSentinelSegment(text = text))
    }
    val out = mutableListOf<MathSentinelSegment>()
    var cursor = 0
    for (match in ANY_MATH_SENTINEL_REGEX.findAll(text)) {
        if (match.range.first > cursor) {
            out += MathSentinelSegment(text = text.substring(cursor, match.range.first))
        }
        val kind = match.groupValues[1]
        val index = match.groupValues[2].toIntOrNull()
        if (index != null) {
            if (kind == "MB") {
                val formula = extracted.blockFormulas.getOrNull(index)
                if (formula != null) {
                    out += MathSentinelSegment(blockFormula = formula)
                }
            } else {
                val formula = extracted.inlineFormulas.getOrNull(index)
                if (formula != null) {
                    out += MathSentinelSegment(inlineFormula = formula)
                }
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        out += MathSentinelSegment(text = text.substring(cursor))
    }
    return out
}

/**
 * Returns the extracted LaTeX formula if [text] (trimmed) is purely a single block-math sentinel.
 */
fun matchStandaloneBlockSentinel(
    text: String,
    extracted: ExtractedMarkdownMath,
): String? {
    val trimmed = text.trim()
    val match = STANDALONE_BLOCK_SENTINEL_REGEX.matchEntire(trimmed) ?: return null
    val index = match.groupValues[1].toIntOrNull() ?: return null
    return extracted.blockFormulas.getOrNull(index)
}

/**
 * Extracts inline (`$...$`, `\(...\)`) and block (`$$...$$`, `\[...\]`, fenced `math`/`latex`/`tex`)
 * LaTeX formulas BEFORE CommonMark parses Markdown so underscores, asterisks, and backslashes inside
 * math never get stripped or turned into `Emphasis`, while strictly ignoring fenced code blocks,
 * inline code spans, escaped `\$`, and currency expressions like `"$5 and $10"`.
 */
fun extractMarkdownMath(raw: String): ExtractedMarkdownMath {
    if (raw.isEmpty()) {
        return ExtractedMarkdownMath(
            processedMarkdown = "",
            blockFormulas = emptyList(),
            inlineFormulas = emptyList(),
        )
    }

    val normalized = if ('\r' in raw) raw.replace("\r\n", "\n").replace('\r', '\n') else raw
    val quickSkip = '$' !in normalized && "\\(" !in normalized && "\\[" !in normalized &&
        "```" !in normalized && "~~~" !in normalized
    if (quickSkip) {
        return ExtractedMarkdownMath(
            processedMarkdown = normalized,
            blockFormulas = emptyList(),
            inlineFormulas = emptyList(),
        )
    }

    val blocks = mutableListOf<String>()
    val inlines = mutableListOf<String>()
    val out = StringBuilder(normalized.length)
    val len = normalized.length
    var i = 0

    while (i < len) {
        // 1. Check for CommonMark fenced code block at line start (up to 3 spaces indentation).
        if (i == 0 || normalized[i - 1] == '\n') {
            val fence = tryParseFencedBlockHeader(normalized, i)
            if (fence != null) {
                val closeStart = findClosingFence(
                    text = normalized,
                    searchFrom = fence.bodyStart,
                    fenceChar = fence.fenceChar,
                    minFenceCount = fence.fenceCount,
                )
                val bodyEnd = closeStart?.bodyEnd ?: len
                val afterFence = closeStart?.nextIndex ?: len
                val language = fence.infoString.trim().substringBefore(' ').lowercase()
                if (language in BLOCK_MATH_FENCE_LANGUAGES) {
                    val body = normalized.substring(fence.bodyStart, bodyEnd).trim()
                    if (body.isNotEmpty()) {
                        val idx = blocks.size
                        blocks += body
                        appendStandaloneBlockSentinel(out, linePrefix = "", index = idx)
                    }
                } else {
                    out.append(normalized, i, afterFence)
                }
                i = afterFence
                continue
            }
        }

        val ch = normalized[i]

        // 2. Inline code span (`...`): copy verbatim without parsing math inside.
        if (ch == '`' && !isPrecededByOddBackslashes(normalized, i)) {
            var tickCount = 1
            while (i + tickCount < len && normalized[i + tickCount] == '`') {
                tickCount++
            }
            val closeIdx = findClosingBacktickRun(normalized, i + tickCount, tickCount)
            if (closeIdx >= 0) {
                val endIdx = closeIdx + tickCount
                out.append(normalized, i, endIdx)
                i = endIdx
                continue
            } else {
                out.append(normalized, i, i + tickCount)
                i += tickCount
                continue
            }
        }

        // 3. Block / inline delimiters starting with '\': \[...\], \(...\)
        if (ch == '\\' && i + 1 < len && !isPrecededByOddBackslashes(normalized, i)) {
            val next = normalized[i + 1]
            if (next == '[') {
                val closeIdx = findUnescapedTwoCharDelimiter(normalized, i + 2, '\\', ']')
                if (closeIdx >= 0) {
                    val prefix = extractBlockquoteLinePrefix(normalized, i)
                    val rawBody = normalized.substring(i + 2, closeIdx)
                    val cleanedBody = cleanBlockMathBody(rawBody, hasBlockquotePrefix = prefix.isNotEmpty())
                    if (cleanedBody.isNotEmpty()) {
                        val idx = blocks.size
                        blocks += cleanedBody
                        appendStandaloneBlockSentinel(out, linePrefix = prefix, index = idx)
                    }
                    i = closeIdx + 2
                    continue
                }
            } else if (next == '(') {
                val closeIdx = findUnescapedInlineParenClose(normalized, i + 2)
                if (closeIdx >= 0) {
                    val inner = normalized.substring(i + 2, closeIdx).trim()
                    if (inner.isNotEmpty()) {
                        val idx = inlines.size
                        inlines += inner
                        out.append(MATH_INLINE_SENTINEL_PREFIX).append(idx).append(MATH_SENTINEL_SUFFIX)
                        i = closeIdx + 2
                        continue
                    }
                }
            }
        }

        // 4. Dollar delimiters: $$...$$ (block) and $...$ (currency-safe inline).
        if (ch == '$' && !isPrecededByOddBackslashes(normalized, i)) {
            if (i + 1 < len && normalized[i + 1] == '$') {
                val closeIdx = findUnescapedTwoCharDelimiter(normalized, i + 2, '$', '$')
                if (closeIdx >= 0) {
                    val prefix = extractBlockquoteLinePrefix(normalized, i)
                    val rawBody = normalized.substring(i + 2, closeIdx)
                    val cleanedBody = cleanBlockMathBody(rawBody, hasBlockquotePrefix = prefix.isNotEmpty())
                    if (cleanedBody.isNotEmpty()) {
                        val idx = blocks.size
                        blocks += cleanedBody
                        appendStandaloneBlockSentinel(out, linePrefix = prefix, index = idx)
                    }
                    i = closeIdx + 2
                    continue
                }
            } else {
                val inlineEnd = findCurrencySafeInlineDollarClose(normalized, i)
                if (inlineEnd >= 0) {
                    val inner = normalized.substring(i + 1, inlineEnd).trim()
                    if (inner.isNotEmpty()) {
                        val idx = inlines.size
                        inlines += inner
                        out.append(MATH_INLINE_SENTINEL_PREFIX).append(idx).append(MATH_SENTINEL_SUFFIX)
                        i = inlineEnd + 1
                        continue
                    }
                }
            }
        }

        out.append(ch)
        i++
    }

    return ExtractedMarkdownMath(
        processedMarkdown = out.toString(),
        blockFormulas = blocks,
        inlineFormulas = inlines,
    )
}

private data class FencedBlockHeader(
    val fenceChar: Char,
    val fenceCount: Int,
    val infoString: String,
    val bodyStart: Int,
)

private data class ClosingFenceResult(
    val bodyEnd: Int,
    val nextIndex: Int,
)

private fun tryParseFencedBlockHeader(text: String, lineStart: Int): FencedBlockHeader? {
    val len = text.length
    var p = lineStart
    var spaces = 0
    while (p < len && text[p] == ' ' && spaces < 3) {
        p++
        spaces++
    }
    if (p >= len) return null
    val fenceChar = text[p]
    if (fenceChar != '`' && fenceChar != '~') return null
    var count = 0
    while (p < len && text[p] == fenceChar) {
        count++
        p++
    }
    if (count < 3) return null
    val lineEnd = text.indexOf('\n', p).let { if (it < 0) len else it }
    val info = text.substring(p, lineEnd)
    if (fenceChar == '`' && '`' in info) return null
    val bodyStart = if (lineEnd < len && text[lineEnd] == '\n') lineEnd + 1 else len
    return FencedBlockHeader(
        fenceChar = fenceChar,
        fenceCount = count,
        infoString = info,
        bodyStart = bodyStart,
    )
}

private fun findClosingFence(
    text: String,
    searchFrom: Int,
    fenceChar: Char,
    minFenceCount: Int,
): ClosingFenceResult? {
    val len = text.length
    var lineStart = searchFrom
    while (lineStart < len) {
        val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) len else it }
        var p = lineStart
        var spaces = 0
        while (p < lineEnd && text[p] == ' ' && spaces < 3) {
            p++
            spaces++
        }
        var count = 0
        while (p < lineEnd && text[p] == fenceChar) {
            count++
            p++
        }
        if (count >= minFenceCount) {
            var trailingValid = true
            while (p < lineEnd) {
                if (text[p] != ' ' && text[p] != '\t') {
                    trailingValid = false
                    break
                }
                p++
            }
            if (trailingValid) {
                val nextIndex = if (lineEnd < len && text[lineEnd] == '\n') lineEnd + 1 else len
                return ClosingFenceResult(bodyEnd = lineStart, nextIndex = nextIndex)
            }
        }
        lineStart = if (lineEnd < len && text[lineEnd] == '\n') lineEnd + 1 else len
    }
    return null
}

private fun findClosingBacktickRun(text: String, startFrom: Int, tickCount: Int): Int {
    val len = text.length
    var p = startFrom
    while (p < len) {
        // CommonMark inline code spans never span across blank lines.
        if (text[p] == '\n' && p + 1 < len && text[p + 1] == '\n') {
            return -1
        }
        if (text[p] == '`') {
            var run = 0
            while (p + run < len && text[p + run] == '`') {
                run++
            }
            if (run == tickCount) return p
            p += run
        } else {
            p++
        }
    }
    return -1
}

private fun isPrecededByOddBackslashes(text: String, index: Int): Boolean {
    var count = 0
    var p = index - 1
    while (p >= 0 && text[p] == '\\') {
        count++
        p--
    }
    return (count and 1) == 1
}

private fun findUnescapedTwoCharDelimiter(
    text: String,
    startFrom: Int,
    first: Char,
    second: Char,
): Int {
    val len = text.length
    var p = startFrom
    while (p + 1 < len) {
        if (text[p] == first && text[p + 1] == second && !isPrecededByOddBackslashes(text, p)) {
            return p
        }
        p++
    }
    return -1
}

private fun findUnescapedInlineParenClose(text: String, startFrom: Int): Int {
    val len = text.length
    var p = startFrom
    while (p + 1 < len) {
        if (text[p] == '\n' && text[p + 1] == '\n') return -1
        if (text[p] == '`' && !isPrecededByOddBackslashes(text, p)) return -1
        if ((p == 0 || text[p - 1] == '\n') && tryParseFencedBlockHeader(text, p) != null) return -1
        if (text[p] == '\\' && text[p + 1] == ')' && !isPrecededByOddBackslashes(text, p)) {
            return p
        }
        p++
    }
    return -1
}

private fun findCurrencySafeInlineDollarClose(text: String, openDollarIdx: Int): Int {
    val len = text.length
    val afterOpen = openDollarIdx + 1
    if (afterOpen >= len) return -1
    val firstChar = text[afterOpen]
    // Opening `$` cannot be followed by whitespace, newline, or another `$`.
    if (firstChar == '$' || firstChar == ' ' || firstChar == '\t' || firstChar == '\n') return -1

    var p = afterOpen
    while (p < len) {
        val c = text[p]
        if (c == '\n' && p + 1 < len && text[p + 1] == '\n') {
            return -1
        }
        // Backtick code spans & fenced code blocks take precedence over `$...$` math spans so an
        // unclosed `$var` earlier in a paragraph can never match into a later `` `$code$` `` span.
        if (c == '`' && !isPrecededByOddBackslashes(text, p)) {
            return -1
        }
        if ((p == 0 || text[p - 1] == '\n') && tryParseFencedBlockHeader(text, p) != null) {
            return -1
        }
        if (c == '$' && !isPrecededByOddBackslashes(text, p)) {
            val prev = text[p - 1]
            val nextChar = if (p + 1 < len) text[p + 1] else '\u0000'
            val prevIsWs = prev == ' ' || prev == '\t' || prev == '\n'
            val nextIsDigit = nextChar in '0'..'9'
            val nextIsDollar = nextChar == '$'
            if (!prevIsWs && !nextIsDigit && !nextIsDollar) {
                val candidate = text.substring(afterOpen, p).trim()
                if (isCurrencyPhraseFalsePositive(candidate)) {
                    return -1
                }
                return p
            }
            // Encountering an unescaped non-closing `$` inside `$...$` indicates literal currency text
            // (e.g. "$5 and $10", "Save $5 and $foo", "Paid $5 for $x^2$"). Abort so the later `$`
            // gets its own fresh parse chance.
            return -1
        }
        p++
    }
    return -1
}

private fun isCurrencyPhraseFalsePositive(candidate: String): Boolean {
    if (candidate.isEmpty()) return true
    if (candidate.first() in '0'..'9' && candidate.any { it == ' ' || it == '\t' || it == '\n' }) {
        val hasMathSyntax = candidate.any { it in CURRENCY_MATH_SYNTAX_CHARS }
        if (!hasMathSyntax) return true
    }
    return false
}

private fun extractBlockquoteLinePrefix(text: String, delimStart: Int): String {
    val lineStart = text.lastIndexOf('\n', startIndex = (delimStart - 1).coerceAtLeast(0))
        .let { if (it < 0 || delimStart == 0) 0 else it + 1 }
    val segment = text.substring(lineStart, delimStart)
    if (segment.isEmpty()) return ""
    val hasQuote = '>' in segment
    if (!hasQuote) return ""
    if (segment.all { it == '>' || it == ' ' || it == '\t' }) {
        return segment
    }
    // Extract only the blockquote markers at start of the line.
    val quotePrefix = StringBuilder()
    var p = 0
    while (p < segment.length && (segment[p] == '>' || segment[p] == ' ')) {
        quotePrefix.append(segment[p])
        p++
    }
    return quotePrefix.toString()
}

private fun cleanBlockMathBody(rawBody: String, hasBlockquotePrefix: Boolean): String {
    if (!hasBlockquotePrefix) return rawBody.trim()
    return rawBody
        .lines()
        .joinToString("\n") { line ->
            val trimmedStart = line.trimStart()
            if (trimmedStart.startsWith(">")) {
                trimmedStart.removePrefix(">").removePrefix(" ")
            } else {
                line
            }
        }
        .trim()
}

private fun appendStandaloneBlockSentinel(
    out: StringBuilder,
    linePrefix: String,
    index: Int,
) {
    if (linePrefix.isEmpty()) {
        if (out.isNotEmpty() && !out.endsWith("\n\n")) {
            if (out.endsWith("\n")) out.append('\n') else out.append("\n\n")
        }
        out.append(MATH_BLOCK_SENTINEL_PREFIX).append(index).append(MATH_SENTINEL_SUFFIX).append("\n\n")
    } else {
        val blankQuoteLine = linePrefix.trimEnd()
        if (out.isNotEmpty() && out.last() != '\n') {
            out.append('\n')
        }
        out.append(blankQuoteLine).append('\n')
            .append(linePrefix).append(MATH_BLOCK_SENTINEL_PREFIX).append(index).append(MATH_SENTINEL_SUFFIX).append('\n')
            .append(blankQuoteLine).append('\n')
    }
}

// ── 2. Recursive-Descent LaTeX AST Parser ────────────────────────────────────────────────────────

enum class LatexFontStyle {
    ITALIC_VAR,
    UPRIGHT,
    BOLD,
    BLACKBOARD,
    CALLIGRAPHIC,
    MONOSPACE,
    OPERATOR_NAME,
}

enum class LatexAccentKind {
    HAT,
    BAR,
    OVERLINE,
    UNDERLINE,
    VEC,
    TILDE,
    DOT,
    DDOT,
}

enum class LatexMatrixAlign {
    CENTERED,
    ALIGNED,
    CASES,
}

@Immutable
sealed interface LatexNode {
    @Immutable
    data class TextRun(
        val text: String,
        val style: LatexFontStyle,
    ) : LatexNode

    @Immutable
    data class Operator(
        val symbol: String,
        val spaced: Boolean = true,
    ) : LatexNode

    @Immutable
    data class Group(
        val children: List<LatexNode>,
    ) : LatexNode

    @Immutable
    data class Script(
        val base: LatexNode,
        val sub: LatexNode? = null,
        val sup: LatexNode? = null,
    ) : LatexNode

    @Immutable
    data class Fraction(
        val numerator: LatexNode,
        val denominator: LatexNode,
        val displayStyle: Boolean = true,
        val hasBar: Boolean = true,
    ) : LatexNode

    @Immutable
    data class Radical(
        val index: LatexNode? = null,
        val radicand: LatexNode,
    ) : LatexNode

    @Immutable
    data class BigOp(
        val symbol: String,
        val sub: LatexNode? = null,
        val sup: LatexNode? = null,
        val limits: Boolean = true,
    ) : LatexNode

    @Immutable
    data class Delimited(
        val left: String,
        val right: String,
        val body: LatexNode,
    ) : LatexNode

    @Immutable
    data class Accent(
        val kind: LatexAccentKind,
        val body: LatexNode,
    ) : LatexNode

    @Immutable
    data class Matrix(
        val rows: List<List<LatexNode>>,
        val leftDelim: String,
        val rightDelim: String,
        val alignMode: LatexMatrixAlign = LatexMatrixAlign.CENTERED,
    ) : LatexNode

    @Immutable
    data class Space(
        val widthEm: Float,
    ) : LatexNode

    data object LineBreak : LatexNode
}

private const val MAX_LATEX_DEPTH: Int = 24
private const val MAX_LATEX_INPUT_CHARS: Int = 4_096
private const val MAX_LATEX_AST_NODES: Int = 512
private const val MAX_MATRIX_ROWS: Int = 32
private const val MAX_MATRIX_COLS: Int = 16

private class LatexNodeBudget(var remaining: Int = MAX_LATEX_AST_NODES)

fun parseLatexMath(latex: String): List<LatexNode> {
    if (latex.isBlank()) return emptyList()
    val bounded = if (latex.length > MAX_LATEX_INPUT_CHARS) latex.take(MAX_LATEX_INPUT_CHARS) else latex
    return runCatching {
        val parsed = LatexParser(bounded).parseTopLevel()
        capLatexAstNodes(parsed, MAX_LATEX_AST_NODES)
    }.getOrElse {
        listOf(LatexNode.TextRun(bounded.trim(), LatexFontStyle.UPRIGHT))
    }
}

private fun capLatexAstNodes(nodes: List<LatexNode>, maxNodes: Int): List<LatexNode> {
    val budget = intArrayOf(maxNodes)
    fun capNode(node: LatexNode): LatexNode? {
        if (budget[0] <= 0) return null
        budget[0]--
        return when (node) {
            is LatexNode.TextRun,
            is LatexNode.Operator,
            is LatexNode.Space,
            LatexNode.LineBreak,
            -> node
            is LatexNode.Group -> {
                val capped = node.children.mapNotNull(::capNode)
                if (capped.isEmpty()) LatexNode.TextRun("", LatexFontStyle.UPRIGHT) else node.copy(children = capped)
            }
            is LatexNode.Script -> {
                val base = capNode(node.base) ?: LatexNode.TextRun("", LatexFontStyle.UPRIGHT)
                val sub = node.sub?.let(::capNode)
                val sup = node.sup?.let(::capNode)
                node.copy(base = base, sub = sub, sup = sup)
            }
            is LatexNode.Fraction -> {
                val num = capNode(node.numerator) ?: LatexNode.TextRun("", LatexFontStyle.UPRIGHT)
                val den = capNode(node.denominator) ?: LatexNode.TextRun("", LatexFontStyle.UPRIGHT)
                node.copy(numerator = num, denominator = den)
            }
            is LatexNode.Radical -> {
                val idx = node.index?.let(::capNode)
                val rad = capNode(node.radicand) ?: LatexNode.TextRun("", LatexFontStyle.UPRIGHT)
                node.copy(index = idx, radicand = rad)
            }
            is LatexNode.BigOp -> node.copy(
                sub = node.sub?.let(::capNode),
                sup = node.sup?.let(::capNode),
            )
            is LatexNode.Delimited -> node.copy(
                body = capNode(node.body) ?: LatexNode.TextRun("", LatexFontStyle.UPRIGHT),
            )
            is LatexNode.Accent -> node.copy(
                body = capNode(node.body) ?: LatexNode.TextRun("", LatexFontStyle.UPRIGHT),
            )
            is LatexNode.Matrix -> {
                val cappedRows = mutableListOf<List<LatexNode>>()
                for (row in node.rows.take(MAX_MATRIX_ROWS)) {
                    if (budget[0] <= 0) break
                    val cappedRow = row.take(MAX_MATRIX_COLS).mapNotNull(::capNode)
                    if (cappedRow.isNotEmpty()) cappedRows += cappedRow
                }
                node.copy(rows = cappedRows)
            }
        }
    }
    // Single pass: only if total count exceeds maxNodes do we rebuild, keeping common path zero-alloc
    fun countNodes(node: LatexNode): Int = 1 + when (node) {
        is LatexNode.Group -> node.children.sumOf(::countNodes)
        is LatexNode.Script -> countNodes(node.base) + (node.sub?.let(::countNodes) ?: 0) + (node.sup?.let(::countNodes) ?: 0)
        is LatexNode.Fraction -> countNodes(node.numerator) + countNodes(node.denominator)
        is LatexNode.Radical -> (node.index?.let(::countNodes) ?: 0) + countNodes(node.radicand)
        is LatexNode.BigOp -> (node.sub?.let(::countNodes) ?: 0) + (node.sup?.let(::countNodes) ?: 0)
        is LatexNode.Delimited -> countNodes(node.body)
        is LatexNode.Accent -> countNodes(node.body)
        is LatexNode.Matrix -> node.rows.flatten().sumOf(::countNodes)
        is LatexNode.TextRun, is LatexNode.Operator, is LatexNode.Space, LatexNode.LineBreak -> 0
    }
    if (nodes.sumOf(::countNodes) <= maxNodes) return nodes
    return nodes.mapNotNull(::capNode)
}

private class LatexParser(
    private val src: String,
    initialDepth: Int = 0,
    private val nodeBudget: LatexNodeBudget = LatexNodeBudget(),
) {
    private val len = src.length
    private var pos = 0
    private var currentDepth = initialDepth

    private fun consumeNodeBudget(count: Int = 1): Boolean {
        if (nodeBudget.remaining < count) return false
        nodeBudget.remaining -= count
        return true
    }

    private inline fun <T> enterNested(fallback: () -> T, block: () -> T): T {
        if (currentDepth >= MAX_LATEX_DEPTH) return fallback()
        currentDepth++
        return try {
            block()
        } finally {
            currentDepth--
        }
    }

    fun parseTopLevel(): List<LatexNode> = parseSequence(
        stopAtCloseBrace = false,
        stopAtRightDelim = false,
        stopAtEndEnv = null,
        stopAtAmp = false,
        stopAtLineBreak = false,
    )

    private fun parseSequence(
        stopAtCloseBrace: Boolean = false,
        stopAtRightDelim: Boolean = false,
        stopAtEndEnv: String? = null,
        stopAtAmp: Boolean = false,
        stopAtLineBreak: Boolean = false,
        defaultFontStyle: LatexFontStyle? = null,
    ): List<LatexNode> {
        val nodes = mutableListOf<LatexNode>()
        var infixOp: String? = null
        var infixSplitIndex = -1

        while (pos < len) {
            if (nodeBudget.remaining <= 0) {
                pos = len
                break
            }
            skipWhitespace()
            if (pos >= len) break

            val c = src[pos]
            if (stopAtCloseBrace && c == '}') {
                pos++
                break
            }
            if (stopAtAmp && c == '&') {
                break
            }
            if (c == '\\') {
                if (stopAtRightDelim && startsWithCommand("right")) {
                    // Caller consumes \right and delimiter
                    break
                }
                if (stopAtEndEnv != null && peekCommandName() == "end") {
                    break
                }
                if (peekTwoCharNewline()) {
                    if (stopAtLineBreak) break
                    pos += 2
                    consumeOptionalBracketArg()
                    if (consumeNodeBudget()) {
                        nodes += LatexNode.LineBreak
                    }
                    continue
                }
                val cmd = peekCommandName()
                if ((cmd == "over" || cmd == "choose" || cmd == "atop") && infixOp == null) {
                    pos += 1 + cmd.length
                    infixOp = cmd
                    infixSplitIndex = nodes.size
                    continue
                }
            }

            if (!consumeNodeBudget()) {
                pos = len
                break
            }
            val nextNode = parseScriptedItem(defaultFontStyle = defaultFontStyle)
            if (nextNode != null) {
                nodes += nextNode
            } else {
                nodeBudget.remaining++
            }
        }

        if (infixOp != null && infixSplitIndex >= 0) {
            val num = wrapNodes(nodes.subList(0, infixSplitIndex).toList())
            val den = wrapNodes(nodes.subList(infixSplitIndex, nodes.size).toList())
            val hasBar = infixOp == "over"
            val frac = LatexNode.Fraction(numerator = num, denominator = den, displayStyle = true, hasBar = hasBar)
            return if (infixOp == "choose") {
                listOf(LatexNode.Delimited(left = "(", right = ")", body = frac))
            } else {
                listOf(frac)
            }
        }

        return nodes
    }

    private fun parseScriptedItem(defaultFontStyle: LatexFontStyle? = null): LatexNode? {
        val base = parseAtom(defaultFontStyle = defaultFontStyle) ?: return null
        if (base is LatexNode.BigOp) {
            var limits = base.limits
            skipWhitespace()
            if (startsWithCommand("limits")) {
                pos += 7
                limits = true
            } else if (startsWithCommand("nolimits")) {
                pos += 9
                limits = false
            }
            val (sub, sup) = parseOptionalSubAndSup(defaultFontStyle)
            return if (sub != null || sup != null || limits != base.limits) {
                base.copy(sub = sub, sup = sup, limits = limits)
            } else {
                base
            }
        }

        var primes = countAndConsumePrimes()
        val (sub, supFirst) = parseOptionalSubAndSup(defaultFontStyle)
        if (primes == 0 && sub == null && supFirst == null) {
            return base
        }
        val primeSup = if (primes > 0) {
            LatexNode.TextRun(
                text = when (primes) {
                    1 -> "′"
                    2 -> "″"
                    3 -> "‴"
                    else -> "′".repeat(primes)
                },
                style = LatexFontStyle.UPRIGHT,
            )
        } else {
            null
        }
        val combinedSup = when {
            primeSup != null && supFirst != null -> LatexNode.Group(listOf(primeSup, supFirst))
            primeSup != null -> primeSup
            else -> supFirst
        }
        return LatexNode.Script(base = base, sub = sub, sup = combinedSup)
    }

    private fun countAndConsumePrimes(): Int {
        var count = 0
        while (true) {
            skipWhitespace()
            if (pos < len && src[pos] == '\'') {
                count++
                pos++
            } else {
                break
            }
        }
        return count
    }

    private fun parseOptionalSubAndSup(defaultFontStyle: LatexFontStyle?): Pair<LatexNode?, LatexNode?> {
        var sub: LatexNode? = null
        var sup: LatexNode? = null
        repeat(2) {
            skipWhitespace()
            if (pos >= len) return@repeat
            when (src[pos]) {
                '_' -> if (sub == null) {
                    pos++
                    sub = parseRequiredArg(defaultFontStyle = defaultFontStyle)
                }
                '^' -> if (sup == null) {
                    pos++
                    sup = parseRequiredArg(defaultFontStyle = defaultFontStyle)
                }
            }
        }
        return sub to sup
    }

    private fun parseAtom(defaultFontStyle: LatexFontStyle? = null): LatexNode? {
        skipWhitespace()
        if (pos >= len) return null
        val c = src[pos]

        if (c == '{') {
            return enterNested(
                fallback = {
                    val raw = parseRawBraceGroup()
                    LatexNode.TextRun("{$raw}", defaultFontStyle ?: LatexFontStyle.UPRIGHT)
                },
                block = {
                    pos++
                    val inner = parseSequence(stopAtCloseBrace = true, defaultFontStyle = defaultFontStyle)
                    wrapNodes(inner)
                },
            )
        }

        if (c == '\\') {
            return parseCommand()
        }

        if (c == '}') {
            pos++
            return null
        }

        if (c == '-' || c == '+' || c == '=' || c == '<' || c == '>' || c == '|') {
            pos++
            val sym = if (c == '-') "−" else c.toString()
            return LatexNode.Operator(symbol = sym, spaced = true)
        }

        if (c == ',' || c == ';' || c == ':' || c == '(' || c == ')' || c == '[' || c == ']' || c == '/' || c == '.' || c == '!') {
            pos++
            return LatexNode.TextRun(c.toString(), defaultFontStyle ?: LatexFontStyle.UPRIGHT)
        }

        if (c in '0'..'9') {
            val start = pos
            while (pos < len && (src[pos] in '0'..'9' || (src[pos] == '.' && pos + 1 < len && src[pos + 1] in '0'..'9'))) {
                pos++
            }
            return LatexNode.TextRun(src.substring(start, pos), defaultFontStyle ?: LatexFontStyle.UPRIGHT)
        }

        if (c in 'a'..'z' || c in 'A'..'Z') {
            pos++
            val resolvedStyle = defaultFontStyle ?: LatexFontStyle.ITALIC_VAR
            val rendered = when (resolvedStyle) {
                LatexFontStyle.BLACKBOARD -> toBlackboardBold(c)
                LatexFontStyle.CALLIGRAPHIC -> toCalligraphic(c)
                else -> c.toString()
            }
            return LatexNode.TextRun(rendered, resolvedStyle)
        }

        // Single non-ASCII or punctuation character
        pos++
        return LatexNode.TextRun(c.toString(), defaultFontStyle ?: LatexFontStyle.UPRIGHT)
    }

    private fun parseRequiredArg(defaultFontStyle: LatexFontStyle? = null): LatexNode {
        skipWhitespace()
        if (pos >= len) return LatexNode.TextRun("", LatexFontStyle.UPRIGHT)
        return enterNested(
            fallback = {
                if (src[pos] == '{') {
                    LatexNode.TextRun(parseRawBraceGroup(), defaultFontStyle ?: LatexFontStyle.UPRIGHT)
                } else {
                    val ch = src[pos]
                    pos++
                    LatexNode.TextRun(ch.toString(), defaultFontStyle ?: LatexFontStyle.UPRIGHT)
                }
            },
            block = {
                if (src[pos] == '{') {
                    pos++
                    wrapNodes(parseSequence(stopAtCloseBrace = true, defaultFontStyle = defaultFontStyle))
                } else {
                    parseAtom(defaultFontStyle = defaultFontStyle) ?: LatexNode.TextRun("", LatexFontStyle.UPRIGHT)
                }
            },
        )
    }

    private fun parseOptionalBracketArgAsNodes(): LatexNode? {
        skipWhitespace()
        if (pos >= len || src[pos] != '[') return null
        pos++
        val start = pos
        var depth = 0
        while (pos < len) {
            when (src[pos]) {
                '[' -> depth++
                ']' -> {
                    if (depth == 0) {
                        val content = src.substring(start, pos)
                        pos++
                        if (currentDepth >= MAX_LATEX_DEPTH) {
                            return LatexNode.TextRun("[$content]", LatexFontStyle.UPRIGHT)
                        }
                        val inner = LatexParser(
                            src = content,
                            initialDepth = currentDepth + 1,
                            nodeBudget = nodeBudget,
                        ).parseTopLevel()
                        return wrapNodes(inner)
                    }
                    depth--
                }
            }
            pos++
        }
        return null
    }

    private fun consumeOptionalBracketArg() {
        skipWhitespace()
        if (pos >= len || src[pos] != '[') return
        pos++
        while (pos < len && src[pos] != ']') {
            pos++
        }
        if (pos < len && src[pos] == ']') pos++
    }

    private fun parseRawBraceGroup(): String {
        skipWhitespace()
        if (pos >= len) return ""
        if (src[pos] != '{') {
            val ch = src[pos]
            pos++
            return ch.toString()
        }
        pos++
        val sb = StringBuilder()
        var depth = 1
        while (pos < len && depth > 0) {
            val ch = src[pos]
            pos++
            when (ch) {
                '{' -> {
                    depth++
                    sb.append(ch)
                }
                '}' -> {
                    depth--
                    if (depth > 0) sb.append(ch)
                }
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun parseCommand(): LatexNode? {
        pos++ // skip '\'
        if (pos >= len) return null
        val first = src[pos]

        // Non-letter single-character commands
        if (!first.isLetter()) {
            pos++
            return when (first) {
                '\\' -> {
                    consumeOptionalBracketArg()
                    LatexNode.LineBreak
                }
                ',' -> LatexNode.Space(0.17f)
                ':' -> LatexNode.Space(0.22f)
                ';' -> LatexNode.Space(0.28f)
                '!' -> LatexNode.Space(-0.1f)
                ' ' -> LatexNode.Space(0.25f)
                '{' -> LatexNode.TextRun("{", LatexFontStyle.UPRIGHT)
                '}' -> LatexNode.TextRun("}", LatexFontStyle.UPRIGHT)
                '|' -> LatexNode.Operator("‖", spaced = false)
                '%', '$', '&', '#', '_' -> LatexNode.TextRun(first.toString(), LatexFontStyle.UPRIGHT)
                else -> LatexNode.TextRun(first.toString(), LatexFontStyle.UPRIGHT)
            }
        }

        val start = pos
        while (pos < len && src[pos].isLetter()) {
            pos++
        }
        // Handle starred commands like \operatorname*, \begin{align*} handled inside brace arg
        if (pos < len && src[pos] == '*' && src.substring(start, pos) in STARRED_COMMANDS) {
            pos++
        }
        val cmd = src.substring(start, pos)

        return when (cmd) {
            // Layout no-ops
            "displaystyle", "textstyle", "scriptstyle", "scriptscriptstyle",
            "nonumber", "notag", "limits", "nolimits", "relax" -> null

            "label", "tag" -> {
                val raw = parseRawBraceGroup()
                if (cmd == "tag" && raw.isNotBlank()) {
                    LatexNode.TextRun(" ($raw)", LatexFontStyle.UPRIGHT)
                } else {
                    null
                }
            }
            "color", "textcolor" -> {
                parseRawBraceGroup()
                if (cmd == "textcolor") parseRequiredArg() else null
            }

            // Spacing commands
            "quad" -> LatexNode.Space(0.8f)
            "qquad" -> LatexNode.Space(1.5f)
            "enskip", "enspace" -> LatexNode.Space(0.5f)
            "thinspace" -> LatexNode.Space(0.17f)
            "medspace" -> LatexNode.Space(0.22f)
            "thickspace" -> LatexNode.Space(0.28f)
            "hspace" -> {
                parseRawBraceGroup()
                LatexNode.Space(0.5f)
            }
            "newline" -> LatexNode.LineBreak

            // Fractions & Binomials
            "frac", "dfrac", "tfrac", "cfrac" -> {
                val num = parseRequiredArg()
                val den = parseRequiredArg()
                LatexNode.Fraction(
                    numerator = num,
                    denominator = den,
                    displayStyle = cmd != "tfrac",
                    hasBar = true,
                )
            }
            "binom", "dbinom", "tbinom" -> {
                val num = parseRequiredArg()
                val den = parseRequiredArg()
                LatexNode.Delimited(
                    left = "(",
                    right = ")",
                    body = LatexNode.Fraction(
                        numerator = num,
                        denominator = den,
                        displayStyle = cmd != "tbinom",
                        hasBar = false,
                    ),
                )
            }

            // Radicals
            "sqrt" -> {
                val idx = parseOptionalBracketArgAsNodes()
                val rad = parseRequiredArg()
                LatexNode.Radical(index = idx, radicand = rad)
            }

            // Sized Delimiters
            "left" -> {
                val leftSym = parseDelimiterToken()
                enterNested(
                    fallback = {
                        val start = pos
                        while (pos < len && !startsWithCommand("right")) pos++
                        val rawBody = src.substring(start, pos)
                        val rightSym = if (startsWithCommand("right")) {
                            pos += 6 // skip \right
                            parseDelimiterToken()
                        } else {
                            ""
                        }
                        LatexNode.Delimited(
                            left = leftSym,
                            right = rightSym,
                            body = LatexNode.TextRun(rawBody, LatexFontStyle.UPRIGHT),
                        )
                    },
                    block = {
                        val bodyNodes = parseSequence(stopAtRightDelim = true)
                        val rightSym = if (startsWithCommand("right")) {
                            pos += 6 // skip \right
                            parseDelimiterToken()
                        } else {
                            ""
                        }
                        LatexNode.Delimited(
                            left = leftSym,
                            right = rightSym,
                            body = wrapNodes(bodyNodes),
                        )
                    },
                )
            }
            "right" -> {
                // Stray \right without matching \left
                val sym = parseDelimiterToken()
                if (sym.isEmpty()) null else LatexNode.TextRun(sym, LatexFontStyle.UPRIGHT)
            }
            "big", "Big", "bigg", "Bigg",
            "bigl", "Bigl", "biggl", "Biggl",
            "bigr", "Bigr", "biggr", "Biggr",
            "bigm", "Bigm", "biggm", "Biggm" -> {
                val sym = parseDelimiterToken()
                if (sym.isEmpty()) null else LatexNode.TextRun(sym, LatexFontStyle.UPRIGHT)
            }

            // Accents
            "hat", "widehat" -> LatexNode.Accent(LatexAccentKind.HAT, parseRequiredArg())
            "bar" -> LatexNode.Accent(LatexAccentKind.BAR, parseRequiredArg())
            "overline", "overbrace" -> LatexNode.Accent(LatexAccentKind.OVERLINE, parseRequiredArg())
            "underline", "underbrace" -> LatexNode.Accent(LatexAccentKind.UNDERLINE, parseRequiredArg())
            "vec", "overrightarrow" -> LatexNode.Accent(LatexAccentKind.VEC, parseRequiredArg())
            "tilde", "widetilde" -> LatexNode.Accent(LatexAccentKind.TILDE, parseRequiredArg())
            "dot" -> LatexNode.Accent(LatexAccentKind.DOT, parseRequiredArg())
            "ddot" -> LatexNode.Accent(LatexAccentKind.DDOT, parseRequiredArg())

            // Font & Text commands
            "text", "textrm", "mbox", "hbox" -> {
                val raw = parseRawBraceGroup()
                LatexNode.TextRun(raw, LatexFontStyle.UPRIGHT)
            }
            "mathrm", "rm" -> parseFontScoped(LatexFontStyle.UPRIGHT)
            "mathbf", "textbf", "boldsymbol", "bm", "bf" -> parseFontScoped(LatexFontStyle.BOLD)
            "mathit", "textit" -> parseFontScoped(LatexFontStyle.ITALIC_VAR)
            "mathtt", "texttt", "tt" -> {
                val raw = parseRawBraceGroup()
                LatexNode.TextRun(raw, LatexFontStyle.MONOSPACE)
            }
            "mathsf", "sf" -> parseFontScoped(LatexFontStyle.UPRIGHT)
            "mathbb" -> parseFontScoped(LatexFontStyle.BLACKBOARD)
            "mathcal", "mathscr" -> parseFontScoped(LatexFontStyle.CALLIGRAPHIC)
            "operatorname", "operatorname*" -> {
                val raw = parseRawBraceGroup()
                LatexNode.TextRun(raw, LatexFontStyle.OPERATOR_NAME)
            }

            // Big operators
            "sum" -> LatexNode.BigOp("∑", limits = true)
            "prod" -> LatexNode.BigOp("∏", limits = true)
            "coprod" -> LatexNode.BigOp("∐", limits = true)
            "bigcup" -> LatexNode.BigOp("⋃", limits = true)
            "bigcap" -> LatexNode.BigOp("⋂", limits = true)
            "bigoplus" -> LatexNode.BigOp("⨁", limits = true)
            "bigotimes" -> LatexNode.BigOp("⨂", limits = true)
            "bigvee" -> LatexNode.BigOp("⋁", limits = true)
            "bigwedge" -> LatexNode.BigOp("⋀", limits = true)
            "int" -> LatexNode.BigOp("∫", limits = false)
            "iint" -> LatexNode.BigOp("∬", limits = false)
            "iiint" -> LatexNode.BigOp("∭", limits = false)
            "oint" -> LatexNode.BigOp("∮", limits = false)
            "lim", "limsup", "liminf", "sup", "inf", "max", "min", "argmax", "argmin" ->
                LatexNode.BigOp(
                    symbol = when (cmd) {
                        "limsup" -> "lim sup"
                        "liminf" -> "lim inf"
                        "argmax" -> "arg max"
                        "argmin" -> "arg min"
                        else -> cmd
                    },
                    limits = true,
                )

            // Environments
            "begin" -> parseEnvironment()
            "end" -> {
                parseRawBraceGroup()
                null
            }

            // Operators / Function Names / Symbol Lookup
            else -> {
                LATEX_SYMBOLS[cmd]
                    ?: LATEX_SPACED_OPERATORS[cmd]?.let { LatexNode.Operator(it, spaced = true) }
                    ?: LATEX_FUNCTION_NAMES[cmd]?.let { LatexNode.TextRun(it, LatexFontStyle.OPERATOR_NAME) }
                    ?: LatexNode.TextRun(cmd, LatexFontStyle.UPRIGHT)
            }
        }
    }

    private fun parseFontScoped(style: LatexFontStyle): LatexNode {
        skipWhitespace()
        return enterNested(
            fallback = {
                val raw = parseRawBraceGroup()
                LatexNode.TextRun(raw, style)
            },
            block = {
                if (pos < len && src[pos] == '{') {
                    pos++
                    wrapNodes(parseSequence(stopAtCloseBrace = true, defaultFontStyle = style))
                } else {
                    parseAtom(defaultFontStyle = style) ?: LatexNode.TextRun("", style)
                }
            },
        )
    }

    private fun parseEnvironment(): LatexNode {
        val envName = parseRawBraceGroup().trim()
        if (envName == "array") {
            // Optional alignment string like {|c|c|}
            parseRawBraceGroup()
        }
        if (currentDepth >= MAX_LATEX_DEPTH) {
            val sb = StringBuilder()
            while (pos < len) {
                if (peekCommandName() == "end") {
                    pos += 4
                    parseRawBraceGroup()
                    break
                }
                sb.append(src[pos])
                pos++
            }
            return LatexNode.TextRun(sb.toString().trim(), LatexFontStyle.UPRIGHT)
        }

        val rows = mutableListOf<List<LatexNode>>()
        enterNested(fallback = { Unit }) {
            while (pos < len) {
                skipWhitespace()
                if (peekCommandName() == "end") {
                    pos += 4 // skip \end
                    parseRawBraceGroup()
                    break
                }
                if (rows.size >= MAX_MATRIX_ROWS || nodeBudget.remaining <= 0) {
                    skipRemainingEnvironmentBody()
                    break
                }
                val currentRow = mutableListOf<LatexNode>()
                while (pos < len) {
                    skipWhitespace()
                    if (peekCommandName() == "end") break
                    if (peekTwoCharNewline()) {
                        pos += 2
                        consumeOptionalBracketArg()
                        break
                    }
                    if (currentRow.size >= MAX_MATRIX_COLS || nodeBudget.remaining <= 0) {
                        skipToEndOfMatrixRow()
                        continue
                    }
                    val cellNodes = parseSequence(
                        stopAtEndEnv = envName,
                        stopAtAmp = true,
                        stopAtLineBreak = true,
                    )
                    currentRow += wrapNodes(cellNodes)
                    skipWhitespace()
                    if (pos < len && src[pos] == '&') {
                        pos++
                        // Continue parsing next column in the same row; if trailing `&`, add empty column or stop at newline
                        continue
                    } else {
                        break
                    }
                }
                if (currentRow.isNotEmpty()) {
                    rows += currentRow
                }
            }
        }

        val (leftDelim, rightDelim, alignMode) = when (envName) {
            "pmatrix" -> Triple("(", ")", LatexMatrixAlign.CENTERED)
            "bmatrix" -> Triple("[", "]", LatexMatrixAlign.CENTERED)
            "Bmatrix" -> Triple("{", "}", LatexMatrixAlign.CENTERED)
            "vmatrix" -> Triple("|", "|", LatexMatrixAlign.CENTERED)
            "Vmatrix" -> Triple("‖", "‖", LatexMatrixAlign.CENTERED)
            "cases", "dcases" -> Triple("{", "", LatexMatrixAlign.CASES)
            "aligned", "align", "align*", "split", "eqnarray", "eqnarray*" ->
                Triple("", "", LatexMatrixAlign.ALIGNED)
            "gathered", "gather", "gather*" ->
                Triple("", "", LatexMatrixAlign.CENTERED)
            else -> Triple("", "", LatexMatrixAlign.CENTERED)
        }
        return LatexNode.Matrix(
            rows = rows,
            leftDelim = leftDelim,
            rightDelim = rightDelim,
            alignMode = alignMode,
        )
    }

    private fun skipToEndOfMatrixRow() {
        while (pos < len) {
            if (peekCommandName() == "end") return
            if (peekTwoCharNewline()) return
            pos++
        }
    }

    private fun skipRemainingEnvironmentBody() {
        var nested = 0
        while (pos < len) {
            val cmd = peekCommandName()
            if (cmd == "begin") {
                nested++
                pos += 6
                parseRawBraceGroup()
            } else if (cmd == "end") {
                pos += 4
                parseRawBraceGroup()
                if (nested == 0) return
                nested--
            } else {
                pos++
            }
        }
    }

    private fun parseDelimiterToken(): String {
        skipWhitespace()
        if (pos >= len) return ""
        val c = src[pos]
        if (c == '.') {
            pos++
            return ""
        }
        if (c == '\\') {
            pos++
            if (pos >= len) return ""
            val next = src[pos]
            if (!next.isLetter()) {
                pos++
                return when (next) {
                    '{' -> "{"
                    '}' -> "}"
                    '|' -> "‖"
                    else -> next.toString()
                }
            }
            val start = pos
            while (pos < len && src[pos].isLetter()) pos++
            return when (val cmd = src.substring(start, pos)) {
                "lbrace" -> "{"
                "rbrace" -> "}"
                "lbrack" -> "["
                "rbrack" -> "]"
                "lparen" -> "("
                "rparen" -> ")"
                "vert" -> "|"
                "Vert" -> "‖"
                "langle" -> "⟨"
                "rangle" -> "⟩"
                "lfloor" -> "⌊"
                "rfloor" -> "⌋"
                "lceil" -> "⌈"
                "rceil" -> "⌉"
                else -> cmd
            }
        }
        pos++
        return c.toString()
    }

    private fun wrapNodes(nodes: List<LatexNode>): LatexNode = when (nodes.size) {
        0 -> LatexNode.TextRun("", LatexFontStyle.UPRIGHT)
        1 -> nodes.first()
        else -> LatexNode.Group(nodes)
    }

    private fun skipWhitespace() {
        while (pos < len && src[pos].isWhitespace()) {
            pos++
        }
    }

    private fun startsWithCommand(name: String): Boolean {
        if (pos >= len || src[pos] != '\\') return false
        val end = pos + 1 + name.length
        if (end > len) return false
        if (!src.regionMatches(pos + 1, name, 0, name.length)) return false
        return end == len || !src[end].isLetter()
    }

    private fun peekCommandName(): String? {
        if (pos + 1 >= len || src[pos] != '\\') return null
        if (!src[pos + 1].isLetter()) return null
        var p = pos + 1
        while (p < len && src[p].isLetter()) p++
        return src.substring(pos + 1, p)
    }

    private fun peekTwoCharNewline(): Boolean =
        pos + 1 < len && src[pos] == '\\' && src[pos + 1] == '\\'

    companion object {
        private val STARRED_COMMANDS = setOf("operatorname", "lim")
    }
}

private fun toBlackboardBold(ch: Char): String = when (ch) {
    'A' -> "𝔸"
    'B' -> "𝔹"
    'C' -> "ℂ"
    'D' -> "𝔻"
    'E' -> "𝔼"
    'F' -> "𝔽"
    'G' -> "𝔾"
    'H' -> "ℍ"
    'I' -> "𝕀"
    'J' -> "𝕁"
    'K' -> "𝕂"
    'L' -> "𝕃"
    'M' -> "𝕄"
    'N' -> "ℕ"
    'O' -> "𝕆"
    'P' -> "ℙ"
    'Q' -> "ℚ"
    'R' -> "ℝ"
    'S' -> "𝕊"
    'T' -> "𝕋"
    'U' -> "𝕌"
    'V' -> "𝕍"
    'W' -> "𝕎"
    'X' -> "𝕏"
    'Y' -> "𝕐"
    'Z' -> "ℤ"
    'k' -> "𝕜"
    '0' -> "𝟘"
    '1' -> "𝟙"
    '2' -> "𝟚"
    else -> ch.toString()
}

private fun toCalligraphic(ch: Char): String = when (ch) {
    'A' -> "𝒜"
    'B' -> "ℬ"
    'C' -> "𝒞"
    'D' -> "𝒟"
    'E' -> "ℰ"
    'F' -> "ℱ"
    'G' -> "𝒢"
    'H' -> "ℋ"
    'I' -> "ℐ"
    'J' -> "𝒥"
    'K' -> "𝒦"
    'L' -> "ℒ"
    'M' -> "ℳ"
    'N' -> "𝒩"
    'O' -> "𝒪"
    'P' -> "𝒫"
    'Q' -> "𝒬"
    'R' -> "ℛ"
    'S' -> "𝒮"
    'T' -> "𝒯"
    'U' -> "𝒰"
    'V' -> "𝒱"
    'W' -> "𝒲"
    'X' -> "𝒳"
    'Y' -> "𝒴"
    'Z' -> "𝒵"
    else -> ch.toString()
}

private val LATEX_FUNCTION_NAMES = mapOf(
    "sin" to "sin", "cos" to "cos", "tan" to "tan", "csc" to "csc", "sec" to "sec", "cot" to "cot",
    "sinh" to "sinh", "cosh" to "cosh", "tanh" to "tanh", "coth" to "coth",
    "arcsin" to "arcsin", "arccos" to "arccos", "arctan" to "arctan",
    "log" to "log", "ln" to "ln", "lg" to "lg", "exp" to "exp",
    "det" to "det", "dim" to "dim", "ker" to "ker", "hom" to "Hom",
    "deg" to "deg", "gcd" to "gcd", "lcm" to "lcm",
    "Pr" to "Pr", "Tr" to "Tr", "tr" to "tr", "rank" to "rank", "span" to "span",
    "bmod" to " mod ", "pmod" to " mod ", "mod" to " mod ",
    "Re" to "Re", "Im" to "Im",
)

private val LATEX_SPACED_OPERATORS = mapOf(
    // Relations
    "eq" to "=", "neq" to "≠", "ne" to "≠", "approx" to "≈", "simeq" to "≃", "sim" to "∼",
    "cong" to "≅", "equiv" to "≡", "propto" to "∝",
    "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥",
    "ll" to "≪", "gg" to "≫", "prec" to "≺", "succ" to "≻", "preceq" to "⪯", "succeq" to "⪰",
    "in" to "∈", "notin" to "∉", "ni" to "∋", "owns" to "∋",
    "subset" to "⊂", "supset" to "⊃", "subseteq" to "⊆", "supseteq" to "⊇",
    "nsubseteq" to "⊈", "subsetneq" to "⊊",
    "vdash" to "⊢", "vDash" to "⊨", "models" to "⊨", "perp" to "⊥", "parallel" to "∥", "mid" to "∣",
    // Binary Arithmetic & Set Ops
    "pm" to "±", "mp" to "∓", "times" to "×", "div" to "÷", "cdot" to "⋅", "ast" to "∗",
    "star" to "⋆", "circ" to "∘", "bullet" to "•",
    "oplus" to "⊕", "ominus" to "⊖", "otimes" to "⊗", "oslash" to "⊘", "odot" to "⊙",
    "cup" to "∪", "cap" to "∩", "setminus" to "∖", "uplus" to "⊎", "sqcap" to "⊓", "sqcup" to "⊔",
    "land" to "∧", "wedge" to "∧", "lor" to "∨", "vee" to "∨",
    // Arrows
    "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "gets" to "←", "leftrightarrow" to "↔",
    "Rightarrow" to "⇒", "Leftarrow" to "⇐", "Leftrightarrow" to "⇔", "iff" to "⟺", "implies" to "⟹",
    "longrightarrow" to "⟶", "longleftarrow" to "⟵", "longleftrightarrow" to "⟷",
    "mapsto" to "↦", "hookrightarrow" to "↪", "hookleftarrow" to "↩",
    "uparrow" to "↑", "downarrow" to "↓", "updownarrow" to "↕",
    "Uparrow" to "⇑", "Downarrow" to "⇓", "nearrow" to "↗", "searrow" to "↘",
)

private val LATEX_SYMBOLS: Map<String, LatexNode> = buildMap {
    fun sym(name: String, text: String, style: LatexFontStyle = LatexFontStyle.ITALIC_VAR) {
        put(name, LatexNode.TextRun(text, style))
    }
    fun up(name: String, text: String) = sym(name, text, LatexFontStyle.UPRIGHT)

    // Greek lowercase
    sym("alpha", "α"); sym("beta", "β"); sym("gamma", "γ"); sym("delta", "δ")
    sym("epsilon", "ϵ"); sym("varepsilon", "ε"); sym("zeta", "ζ"); sym("eta", "η")
    sym("theta", "θ"); sym("vartheta", "ϑ"); sym("iota", "ι"); sym("kappa", "κ")
    sym("lambda", "λ"); sym("mu", "μ"); sym("nu", "ν"); sym("xi", "ξ")
    sym("pi", "π"); sym("varpi", "ϖ"); sym("rho", "ρ"); sym("varrho", "ϱ")
    sym("sigma", "σ"); sym("varsigma", "ς"); sym("tau", "τ"); sym("upsilon", "υ")
    sym("phi", "ϕ"); sym("varphi", "φ"); sym("chi", "χ"); sym("psi", "ψ"); sym("omega", "ω")

    // Greek uppercase
    up("Gamma", "Γ"); up("Delta", "Δ"); up("Theta", "Θ"); up("Lambda", "Λ")
    up("Xi", "Ξ"); up("Pi", "Π"); up("Sigma", "Σ"); up("Upsilon", "Υ")
    up("Phi", "Φ"); up("Psi", "Ψ"); up("Omega", "Ω")

    // Calculus, Logic & Sets
    up("infty", "∞"); up("partial", "∂"); up("nabla", "∇"); up("hbar", "ℏ"); up("ell", "ℓ")
    up("aleph", "ℵ"); up("wp", "℘"); up("imath", "ı"); up("jmath", "ȷ")
    up("forall", "∀"); up("exists", "∃"); up("nexists", "∄"); up("neg", "¬"); up("lnot", "¬")
    up("emptyset", "∅"); up("varnothing", "∅"); up("top", "⊤"); up("bot", "⊥")
    up("therefore", "∴"); up("because", "∵"); up("qed", "∎"); up("square", "□")

    // Dots & Misc
    up("dots", "…"); up("ldots", "…"); up("cdots", "⋯"); up("vdots", "⋮"); up("ddots", "⋱")
    up("prime", "′"); up("angle", "∠"); up("measuredangle", "∡"); up("triangle", "△")
    up("degree", "°"); up("dag", "†"); up("ddag", "‡"); up("checkmark", "✓")
    up("colon", ":")
}

// ── 3. Inline LaTeX Renderer (AnnotatedString) ──────────────────────────────────────────────────

/**
 * Formats an inline LaTeX formula as styled Unicode [AnnotatedString] spans (`FontFamily.Serif`,
 * italic variables, baseline-shifted sub/superscripts, Greek/math symbols, and inline fractions/roots).
 */
fun AnnotatedString.Builder.appendLatexInlineMath(
    latex: String,
    mathColor: Color,
    accentColor: Color = mathColor,
    baseFontSize: TextUnit = 16.sp,
) {
    val nodes = parseLatexMath(latex)
    if (nodes.isEmpty()) {
        append(latex)
        return
    }
    val scriptSize = (baseFontSize.value * 0.72f).coerceAtLeast(9.5f).sp
    appendInlineLatexList(
        nodes = nodes,
        mathColor = mathColor,
        accentColor = accentColor,
        baseFontSize = baseFontSize,
        scriptSize = scriptSize,
        inScript = false,
        precededByOperand = false,
    )
}

private sealed interface FlattenItem {
    data class Node(val node: LatexNode) : FlattenItem
    data class Literal(val text: String) : FlattenItem
}

private fun flattenLatexNodeToText(root: LatexNode): String {
    val sb = StringBuilder()
    val stack = ArrayDeque<FlattenItem>()
    stack.addLast(FlattenItem.Node(root))
    while (stack.isNotEmpty() && sb.length < 4_096) {
        when (val item = stack.removeLast()) {
            is FlattenItem.Literal -> sb.append(item.text)
            is FlattenItem.Node -> when (val n = item.node) {
                is LatexNode.TextRun -> sb.append(n.text)
                is LatexNode.Operator -> sb.append(n.symbol)
                is LatexNode.Space -> sb.append(' ')
                LatexNode.LineBreak -> sb.append("; ")
                is LatexNode.Group -> {
                    for (i in n.children.lastIndex downTo 0) {
                        stack.addLast(FlattenItem.Node(n.children[i]))
                    }
                }
                is LatexNode.Script -> {
                    if (n.sup != null) {
                        stack.addLast(FlattenItem.Literal(")"))
                        stack.addLast(FlattenItem.Node(n.sup))
                        stack.addLast(FlattenItem.Literal("^("))
                    }
                    if (n.sub != null) {
                        stack.addLast(FlattenItem.Literal(")"))
                        stack.addLast(FlattenItem.Node(n.sub))
                        stack.addLast(FlattenItem.Literal("_("))
                    }
                    stack.addLast(FlattenItem.Node(n.base))
                }
                is LatexNode.Fraction -> {
                    stack.addLast(FlattenItem.Literal(")"))
                    stack.addLast(FlattenItem.Node(n.denominator))
                    stack.addLast(FlattenItem.Literal(if (n.hasBar) ")/(" else "; "))
                    stack.addLast(FlattenItem.Node(n.numerator))
                    stack.addLast(FlattenItem.Literal("("))
                }
                is LatexNode.Radical -> {
                    stack.addLast(FlattenItem.Literal(")"))
                    stack.addLast(FlattenItem.Node(n.radicand))
                    stack.addLast(FlattenItem.Literal("√("))
                    if (n.index != null) {
                        stack.addLast(FlattenItem.Node(n.index))
                    }
                }
                is LatexNode.BigOp -> {
                    if (n.sup != null) {
                        stack.addLast(FlattenItem.Literal(")"))
                        stack.addLast(FlattenItem.Node(n.sup))
                        stack.addLast(FlattenItem.Literal("^("))
                    }
                    if (n.sub != null) {
                        stack.addLast(FlattenItem.Literal(")"))
                        stack.addLast(FlattenItem.Node(n.sub))
                        stack.addLast(FlattenItem.Literal("_("))
                    }
                    sb.append(n.symbol)
                }
                is LatexNode.Delimited -> {
                    stack.addLast(FlattenItem.Literal(n.right))
                    stack.addLast(FlattenItem.Node(n.body))
                    stack.addLast(FlattenItem.Literal(n.left))
                }
                is LatexNode.Accent -> {
                    stack.addLast(FlattenItem.Node(n.body))
                }
                is LatexNode.Matrix -> {
                    stack.addLast(FlattenItem.Literal(n.rightDelim.ifEmpty { "]" }))
                    for (r in n.rows.lastIndex downTo 0) {
                        if (r < n.rows.lastIndex) stack.addLast(FlattenItem.Literal("; "))
                        val row = n.rows[r]
                        for (c in row.lastIndex downTo 0) {
                            if (c < row.lastIndex) stack.addLast(FlattenItem.Literal(", "))
                            stack.addLast(FlattenItem.Node(row[c]))
                        }
                    }
                    stack.addLast(FlattenItem.Literal(n.leftDelim.ifEmpty { "[" }))
                }
            }
        }
    }
    return sb.toString()
}

private fun AnnotatedString.Builder.appendInlineLatexList(
    nodes: List<LatexNode>,
    mathColor: Color,
    accentColor: Color,
    baseFontSize: TextUnit,
    scriptSize: TextUnit,
    inScript: Boolean,
    precededByOperand: Boolean,
    depth: Int = 0,
): Boolean {
    var hasOperand = precededByOperand
    for (node in nodes) {
        hasOperand = appendInlineLatexNode(
            node = node,
            mathColor = mathColor,
            accentColor = accentColor,
            baseFontSize = baseFontSize,
            scriptSize = scriptSize,
            inScript = inScript,
            precededByOperand = hasOperand,
            depth = depth,
        )
    }
    return hasOperand
}

private fun AnnotatedString.Builder.appendInlineLatexNode(
    node: LatexNode,
    mathColor: Color,
    accentColor: Color,
    baseFontSize: TextUnit,
    scriptSize: TextUnit,
    inScript: Boolean,
    precededByOperand: Boolean,
    depth: Int = 0,
): Boolean {
    val effectiveColor = if (inScript && accentColor != Color.Unspecified) {
        accentColor
    } else {
        mathColor
    }
    val activeFontSize = if (inScript) scriptSize else TextUnit.Unspecified
    if (depth >= MAX_LATEX_DEPTH) {
        withStyle(
            SpanStyle(
                fontFamily = FontFamily.Serif,
                color = effectiveColor,
                fontSize = activeFontSize,
            ),
        ) {
            append(flattenLatexNodeToText(node))
        }
        return true
    }

    return when (node) {
        is LatexNode.TextRun -> {
            val fontFamily = if (node.style == LatexFontStyle.MONOSPACE) HyloMonoFontFamily else FontFamily.Serif
            val fontStyle = if (node.style == LatexFontStyle.ITALIC_VAR) FontStyle.Italic else FontStyle.Normal
            val fontWeight = if (node.style == LatexFontStyle.BOLD) FontWeight.Bold else FontWeight.Normal
            withStyle(
                SpanStyle(
                    fontFamily = fontFamily,
                    fontStyle = fontStyle,
                    fontWeight = fontWeight,
                    color = effectiveColor,
                    fontSize = activeFontSize,
                ),
            ) {
                append(node.text)
            }
            node.text.isNotEmpty() && node.text.last() !in setOf('(', '[', '{', ',')
        }

        is LatexNode.Operator -> {
            val formatted = when {
                !node.spaced || inScript -> node.symbol
                (node.symbol == "−" || node.symbol == "+") && !precededByOperand -> node.symbol
                else -> " ${node.symbol} "
            }
            withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Normal,
                    color = effectiveColor,
                    fontSize = activeFontSize,
                ),
            ) {
                append(formatted)
            }
            false
        }

        is LatexNode.Space -> {
            if (node.widthEm > 0.1f) {
                append(if (node.widthEm >= 0.6f) "\u00A0\u00A0" else "\u2009")
            }
            precededByOperand
        }

        LatexNode.LineBreak -> {
            append(", ")
            false
        }

        is LatexNode.Group -> {
            appendInlineLatexList(
                nodes = node.children,
                mathColor = mathColor,
                accentColor = accentColor,
                baseFontSize = baseFontSize,
                scriptSize = scriptSize,
                inScript = inScript,
                precededByOperand = precededByOperand,
                depth = depth + 1,
            )
        }

        is LatexNode.Script -> {
            val afterBase = appendInlineLatexNode(
                node = node.base,
                mathColor = mathColor,
                accentColor = accentColor,
                baseFontSize = baseFontSize,
                scriptSize = scriptSize,
                inScript = inScript,
                precededByOperand = precededByOperand,
                depth = depth + 1,
            )
            if (node.sub != null) {
                withStyle(
                    SpanStyle(
                        baselineShift = BaselineShift.Subscript,
                        fontSize = scriptSize,
                        fontFamily = FontFamily.Serif,
                    ),
                ) {
                    appendInlineLatexNode(
                        node = node.sub,
                        mathColor = mathColor,
                        accentColor = accentColor,
                        baseFontSize = baseFontSize,
                        scriptSize = scriptSize,
                        inScript = true,
                        precededByOperand = false,
                        depth = depth + 1,
                    )
                }
            }
            if (node.sup != null) {
                withStyle(
                    SpanStyle(
                        baselineShift = BaselineShift.Superscript,
                        fontSize = scriptSize,
                        fontFamily = FontFamily.Serif,
                    ),
                ) {
                    appendInlineLatexNode(
                        node = node.sup,
                        mathColor = mathColor,
                        accentColor = accentColor,
                        baseFontSize = baseFontSize,
                        scriptSize = scriptSize,
                        inScript = true,
                        precededByOperand = false,
                        depth = depth + 1,
                    )
                }
            }
            afterBase || true
        }

        is LatexNode.Fraction -> {
            if (!node.hasBar) {
                // Binomial coefficient without wrapping delimiter
                appendInlineLatexNode(
                    node = node.numerator,
                    mathColor = mathColor,
                    accentColor = accentColor,
                    baseFontSize = baseFontSize,
                    scriptSize = scriptSize,
                    inScript = inScript,
                    precededByOperand = false,
                    depth = depth + 1,
                )
                withStyle(SpanStyle(fontFamily = FontFamily.Serif, color = effectiveColor)) {
                    append(" ; ")
                }
                appendInlineLatexNode(
                    node = node.denominator,
                    mathColor = mathColor,
                    accentColor = accentColor,
                    baseFontSize = baseFontSize,
                    scriptSize = scriptSize,
                    inScript = inScript,
                    precededByOperand = false,
                    depth = depth + 1,
                )
                return true
            }

            val wrapNum = isCompoundLatexExpr(node.numerator)
            val wrapDen = isCompoundLatexExpr(node.denominator)
            if (wrapNum) append("(")
            appendInlineLatexNode(
                node = node.numerator,
                mathColor = mathColor,
                accentColor = accentColor,
                baseFontSize = baseFontSize,
                scriptSize = scriptSize,
                inScript = inScript,
                precededByOperand = false,
                depth = depth + 1,
            )
            if (wrapNum) append(")")
            withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Serif,
                    color = effectiveColor,
                    fontSize = activeFontSize,
                ),
            ) {
                append("/")
            }
            if (wrapDen) append("(")
            appendInlineLatexNode(
                node = node.denominator,
                mathColor = mathColor,
                accentColor = accentColor,
                baseFontSize = baseFontSize,
                scriptSize = scriptSize,
                inScript = inScript,
                precededByOperand = false,
                depth = depth + 1,
            )
            if (wrapDen) append(")")
            true
        }

        is LatexNode.Radical -> {
            if (node.index != null) {
                withStyle(
                    SpanStyle(
                        baselineShift = BaselineShift.Superscript,
                        fontSize = scriptSize,
                        fontFamily = FontFamily.Serif,
                    ),
                ) {
                    appendInlineLatexNode(
                        node = node.index,
                        mathColor = mathColor,
                        accentColor = accentColor,
                        baseFontSize = baseFontSize,
                        scriptSize = scriptSize,
                        inScript = true,
                        precededByOperand = false,
                        depth = depth + 1,
                    )
                }
            }
            withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Serif,
                    color = effectiveColor,
                    fontSize = activeFontSize,
                ),
            ) {
                append("√")
            }
            val wrapRad = isCompoundLatexExpr(node.radicand)
            if (wrapRad) append("(")
            appendInlineLatexNode(
                node = node.radicand,
                mathColor = mathColor,
                accentColor = accentColor,
                baseFontSize = baseFontSize,
                scriptSize = scriptSize,
                inScript = inScript,
                precededByOperand = false,
                depth = depth + 1,
            )
            if (wrapRad) append(")")
            true
        }

        is LatexNode.BigOp -> {
            withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Normal,
                    color = effectiveColor,
                    fontSize = activeFontSize,
                ),
            ) {
                append(node.symbol)
            }
            if (node.sub != null) {
                withStyle(
                    SpanStyle(
                        baselineShift = BaselineShift.Subscript,
                        fontSize = scriptSize,
                        fontFamily = FontFamily.Serif,
                    ),
                ) {
                    appendInlineLatexNode(
                        node = node.sub,
                        mathColor = mathColor,
                        accentColor = accentColor,
                        baseFontSize = baseFontSize,
                        scriptSize = scriptSize,
                        inScript = true,
                        precededByOperand = false,
                        depth = depth + 1,
                    )
                }
            }
            if (node.sup != null) {
                withStyle(
                    SpanStyle(
                        baselineShift = BaselineShift.Superscript,
                        fontSize = scriptSize,
                        fontFamily = FontFamily.Serif,
                    ),
                ) {
                    appendInlineLatexNode(
                        node = node.sup,
                        mathColor = mathColor,
                        accentColor = accentColor,
                        baseFontSize = baseFontSize,
                        scriptSize = scriptSize,
                        inScript = true,
                        precededByOperand = false,
                        depth = depth + 1,
                    )
                }
            }
            append("\u2009")
            false
        }

        is LatexNode.Delimited -> {
            withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Serif,
                    color = effectiveColor,
                    fontSize = activeFontSize,
                ),
            ) {
                append(node.left)
            }
            appendInlineLatexNode(
                node = node.body,
                mathColor = mathColor,
                accentColor = accentColor,
                baseFontSize = baseFontSize,
                scriptSize = scriptSize,
                inScript = inScript,
                precededByOperand = false,
                depth = depth + 1,
            )
            withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Serif,
                    color = effectiveColor,
                    fontSize = activeFontSize,
                ),
            ) {
                append(node.right)
            }
            true
        }

        is LatexNode.Accent -> {
            if (node.kind == LatexAccentKind.UNDERLINE) {
                withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) {
                    appendInlineLatexNode(
                        node = node.body,
                        mathColor = mathColor,
                        accentColor = accentColor,
                        baseFontSize = baseFontSize,
                        scriptSize = scriptSize,
                        inScript = inScript,
                        precededByOperand = precededByOperand,
                        depth = depth + 1,
                    )
                }
            } else {
                val combiningMark = when (node.kind) {
                    LatexAccentKind.HAT -> "\u0302"
                    LatexAccentKind.BAR, LatexAccentKind.OVERLINE -> "\u0304"
                    LatexAccentKind.VEC -> "\u20D7"
                    LatexAccentKind.TILDE -> "\u0303"
                    LatexAccentKind.DOT -> "\u0307"
                    LatexAccentKind.DDOT -> "\u0308"
                    LatexAccentKind.UNDERLINE -> ""
                }
                val startLen = length
                appendInlineLatexNode(
                    node = node.body,
                    mathColor = mathColor,
                    accentColor = accentColor,
                    baseFontSize = baseFontSize,
                    scriptSize = scriptSize,
                    inScript = inScript,
                    precededByOperand = precededByOperand,
                    depth = depth + 1,
                )
                if (length - startLen == 1) {
                    append(combiningMark)
                } else if (node.kind == LatexAccentKind.VEC) {
                    append(combiningMark)
                }
            }
            true
        }

        is LatexNode.Matrix -> {
            val l = node.leftDelim.ifEmpty { "[" }
            val r = node.rightDelim.ifEmpty { "]" }
            withStyle(SpanStyle(fontFamily = FontFamily.Serif, color = effectiveColor)) {
                append(l)
            }
            node.rows.forEachIndexed { rowIdx, cols ->
                if (rowIdx > 0) append("; ")
                cols.forEachIndexed { colIdx, cell ->
                    if (colIdx > 0) append(if (node.alignMode == LatexMatrixAlign.ALIGNED) " " else ", ")
                    appendInlineLatexNode(
                        node = cell,
                        mathColor = mathColor,
                        accentColor = accentColor,
                        baseFontSize = baseFontSize,
                        scriptSize = scriptSize,
                        inScript = inScript,
                        precededByOperand = false,
                        depth = depth + 1,
                    )
                }
            }
            withStyle(SpanStyle(fontFamily = FontFamily.Serif, color = effectiveColor)) {
                append(r)
            }
            true
        }
    }
}

private fun isCompoundLatexExpr(node: LatexNode): Boolean = when (node) {
    is LatexNode.Group -> node.children.size > 1
    is LatexNode.Fraction -> true
    is LatexNode.BigOp -> true
    is LatexNode.Matrix -> true
    else -> false
}

// ── 4. Pure-Compose 2D Structural Block Math View & Card ─────────────────────────────────────────

/**
 * Pure-Compose M3E block formula container matching [MarkdownContent] code cards:
 * centered formula stage inside a horizontally scrollable `12.dp` surface with a `Copy` LaTeX action.
 */
@Composable
fun HyloMathBlockCard(
    latex: String,
    copyTestTag: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 36.dp)
                    .background(colorScheme.surfaceContainer)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.ds_math_block_label),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = colorScheme.onSurfaceVariant,
                )
                val mathFormulaClipLabel = stringResource(R.string.ds_math_formula_clip)
                TextButton(
                    onClick = {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText(
                                mathFormulaClipLabel,
                                latex,
                            ),
                        )
                        copied = true
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (copied) colorScheme.tertiary else colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(copyTestTag),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(if (copied) R.string.ds_action_copied else R.string.ds_action_copy),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            val mathFormulaContentDescription = stringResource(
                R.string.ds_math_formula_cd,
                latex.take(MAX_LATEX_INPUT_CHARS),
            )
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {
                        contentDescription = mathFormulaContentDescription
                    },
            ) {
                val stageMinWidth = if (constraints.hasBoundedWidth) maxWidth else Dp.Unspecified
                val scrollWrapper = if (constraints.hasBoundedWidth) {
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                } else {
                    Modifier
                }
                Box(modifier = scrollWrapper) {
                    Box(
                        modifier = Modifier
                            .widthIn(min = stageMinWidth)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        HyloLatexBlockMathView(
                            latex = latex,
                            textColor = colorScheme.onSurface,
                            accentColor = colorScheme.primary,
                            baseFontSize = 18.sp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Pure-Compose structural 2D LaTeX block math renderer (stacked fractions, Canvas radicals with
 * vinculum overbar, big-operator limits, matrices/cases/aligned blocks with stretched delimiters,
 * scripts, and accents). Never uses a WebView.
 */
@Composable
fun HyloLatexBlockMathView(
    latex: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    baseFontSize: TextUnit = 18.sp,
) {
    val ast = remember(latex) { parseLatexMath(latex) }
    val lines = remember(ast) { splitLatexLines(ast) }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        lines.forEach { lineNodes ->
            LatexRowFlow(
                nodes = lineNodes,
                textColor = textColor,
                accentColor = accentColor,
                fontSize = baseFontSize,
            )
        }
    }
}

private fun splitLatexLines(nodes: List<LatexNode>): List<List<LatexNode>> {
    val lines = mutableListOf<List<LatexNode>>()
    var current = mutableListOf<LatexNode>()
    for (node in nodes) {
        if (node is LatexNode.LineBreak) {
            lines += current
            current = mutableListOf()
        } else {
            current += node
        }
    }
    if (current.isNotEmpty() || lines.isEmpty()) {
        lines += current
    }
    return lines
}

private sealed interface LatexRenderChunk {
    data class InlineText(val nodes: List<LatexNode>, val precededByOperand: Boolean) : LatexRenderChunk
    data class Structural(val node: LatexNode) : LatexRenderChunk
}

private fun LatexNode.isSimpleInlineLeaf(depth: Int = 0): Boolean {
    if (depth >= MAX_LATEX_DEPTH) return true
    return when (this) {
        is LatexNode.TextRun,
        is LatexNode.Operator,
        is LatexNode.Space,
        -> true
        is LatexNode.Group -> children.all { it.isSimpleInlineLeaf(depth + 1) }
        is LatexNode.Script -> base.isSimpleInlineLeaf(depth + 1) &&
            (sub == null || sub.isSimpleInlineLeaf(depth + 1)) &&
            (sup == null || sup.isSimpleInlineLeaf(depth + 1))
        else -> false
    }
}

private fun LatexNode.endsWithOperand(depth: Int = 0): Boolean {
    if (depth >= MAX_LATEX_DEPTH) return true
    return when (this) {
        is LatexNode.TextRun -> text.isNotEmpty() && text.last() !in setOf('(', '[', '{', ',')
        is LatexNode.Operator, is LatexNode.Space, LatexNode.LineBreak -> false
        is LatexNode.Group -> children.lastOrNull()?.endsWithOperand(depth + 1) == true
        else -> true
    }
}

private fun chunkNodesForRow(nodes: List<LatexNode>): List<LatexRenderChunk> {
    val flat = mutableListOf<LatexNode>()
    fun flattenGroups(list: List<LatexNode>, depth: Int = 0) {
        for (n in list) {
            if (n is LatexNode.Group && depth < MAX_LATEX_DEPTH) {
                flattenGroups(n.children, depth + 1)
            } else {
                flat += n
            }
        }
    }
    flattenGroups(nodes)

    val chunks = mutableListOf<LatexRenderChunk>()
    var run = mutableListOf<LatexNode>()
    var runPrecededByOperand = false
    var prevWasOperand = false

    fun flushRun() {
        if (run.isNotEmpty()) {
            chunks += LatexRenderChunk.InlineText(run, runPrecededByOperand)
            run = mutableListOf()
        }
    }

    for (node in flat) {
        if (node.isSimpleInlineLeaf()) {
            if (run.isEmpty()) {
                runPrecededByOperand = prevWasOperand
            }
            run += node
            prevWasOperand = node.endsWithOperand()
        } else {
            flushRun()
            chunks += LatexRenderChunk.Structural(node)
            prevWasOperand = node.endsWithOperand()
        }
    }
    flushRun()
    return chunks
}

@Composable
private fun LatexRowFlow(
    nodes: List<LatexNode>,
    textColor: Color,
    accentColor: Color,
    fontSize: TextUnit,
    depth: Int = 0,
) {
    if (depth >= MAX_LATEX_DEPTH) {
        val fallback = remember(nodes) {
            nodes.joinToString(separator = "") { flattenLatexNodeToText(it) }
        }
        Text(
            text = fallback,
            style = TextStyle(
                fontFamily = FontFamily.Serif,
                fontSize = fontSize,
                color = textColor,
            ),
            softWrap = false,
        )
        return
    }
    val chunks = remember(nodes) { chunkNodesForRow(nodes) }
    val scriptSize = (fontSize.value * 0.72f).coerceAtLeast(10f).sp

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        for (chunk in chunks) {
            when (chunk) {
                is LatexRenderChunk.InlineText -> {
                    val annotated = remember(chunk, textColor, accentColor, fontSize, depth) {
                        buildAnnotatedString {
                            appendInlineLatexList(
                                nodes = chunk.nodes,
                                mathColor = textColor,
                                accentColor = accentColor,
                                baseFontSize = fontSize,
                                scriptSize = scriptSize,
                                inScript = false,
                                precededByOperand = chunk.precededByOperand,
                                depth = depth,
                            )
                        }
                    }
                    Text(
                        text = annotated,
                        style = TextStyle(
                            fontFamily = FontFamily.Serif,
                            fontSize = fontSize,
                            color = textColor,
                        ),
                        softWrap = false,
                    )
                }

                is LatexRenderChunk.Structural -> {
                    RenderBlockLatexNode(
                        node = chunk.node,
                        textColor = textColor,
                        accentColor = accentColor,
                        fontSize = fontSize,
                        depth = depth + 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun RenderBlockLatexNode(
    node: LatexNode,
    textColor: Color,
    accentColor: Color,
    fontSize: TextUnit,
    depth: Int = 0,
) {
    if (depth >= MAX_LATEX_DEPTH) {
        val fallback = remember(node) { flattenLatexNodeToText(node) }
        Text(
            text = fallback,
            style = TextStyle(
                fontFamily = FontFamily.Serif,
                fontSize = fontSize,
                color = textColor,
            ),
            softWrap = false,
        )
        return
    }
    val scriptFontSize = (fontSize.value * 0.72f).coerceAtLeast(10f).sp
    val smallFontSize = (fontSize.value * 0.85f).coerceAtLeast(12f).sp
    val limitFontSize = (fontSize.value * 0.68f).coerceAtLeast(9.5f).sp

    when (node) {
        is LatexNode.Group -> {
            LatexRowFlow(
                nodes = node.children,
                textColor = textColor,
                accentColor = accentColor,
                fontSize = fontSize,
                depth = depth + 1,
            )
        }

        is LatexNode.LineBreak -> {
            // LineBreaks are already split at the enclosing row/matrix boundary.
        }

        is LatexNode.TextRun,
        is LatexNode.Operator,
        is LatexNode.Space,
        -> {
            LatexRowFlow(
                nodes = listOf(node),
                textColor = textColor,
                accentColor = accentColor,
                fontSize = fontSize,
                depth = depth + 1,
            )
        }

        is LatexNode.Fraction -> {
            val childSize = if (node.displayStyle) smallFontSize else scriptFontSize
            Layout(
                modifier = Modifier.padding(horizontal = 3.dp),
                content = {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    ) {
                        RenderBlockLatexNode(
                            node = node.numerator,
                            textColor = textColor,
                            accentColor = accentColor,
                            fontSize = childSize,
                            depth = depth + 1,
                        )
                    }
                    if (node.hasBar) {
                        Box(
                            modifier = Modifier
                                .padding(vertical = 2.dp)
                                .height(1.25.dp)
                                .background(textColor.copy(alpha = 0.88f)),
                        )
                    } else {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    ) {
                        RenderBlockLatexNode(
                            node = node.denominator,
                            textColor = textColor,
                            accentColor = accentColor,
                            fontSize = childSize,
                            depth = depth + 1,
                        )
                    }
                },
            ) { measurables, constraints ->
                val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                val numP = measurables[0].measure(childConstraints)
                val denP = measurables[2].measure(childConstraints)
                val contentW = maxOf(numP.width, denP.width)
                val barP = measurables[1].measure(
                    Constraints(
                        minWidth = contentW,
                        maxWidth = contentW,
                        minHeight = 0,
                        maxHeight = childConstraints.maxHeight,
                    ),
                )
                val totalH = numP.height + barP.height + denP.height
                val layoutW = contentW.coerceIn(constraints.minWidth, constraints.maxWidth)
                val layoutH = totalH.coerceIn(constraints.minHeight, constraints.maxHeight)
                layout(layoutW, layoutH) {
                    numP.placeRelative((layoutW - numP.width) / 2, 0)
                    barP.placeRelative((layoutW - barP.width) / 2, numP.height)
                    denP.placeRelative((layoutW - denP.width) / 2, numP.height + barP.height)
                }
            }
        }

        is LatexNode.Radical -> {
            val hasIndex = node.index != null
            Layout(
                modifier = Modifier.padding(horizontal = 2.dp),
                content = {
                    if (node.index != null) {
                        Box(
                            modifier = Modifier.padding(top = 1.dp, end = 1.dp),
                        ) {
                            RenderBlockLatexNode(
                                node = node.index,
                                textColor = textColor,
                                accentColor = accentColor,
                                fontSize = limitFontSize,
                                depth = depth + 1,
                            )
                        }
                    }
                    Canvas(modifier = Modifier.width(12.dp)) {
                        val w = size.width
                        val h = size.height
                        val strokePx = 1.35.dp.toPx()
                        val path = Path().apply {
                            moveTo(0.5f, h * 0.62f)
                            lineTo(w * 0.25f, h * 0.54f)
                            lineTo(w * 0.56f, h - strokePx)
                            lineTo(w, strokePx)
                        }
                        drawPath(
                            path = path,
                            color = textColor,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .height(1.25.dp)
                            .background(textColor.copy(alpha = 0.9f)),
                    )
                    Box(
                        modifier = Modifier.padding(start = 3.dp, end = 4.dp, top = 2.dp),
                    ) {
                        RenderBlockLatexNode(
                            node = node.radicand,
                            textColor = textColor,
                            accentColor = accentColor,
                            fontSize = fontSize,
                            depth = depth + 1,
                        )
                    }
                },
            ) { measurables, constraints ->
                val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                val offset = if (hasIndex) 1 else 0
                val radicandP = measurables[offset + 2].measure(childConstraints)
                val overbarP = measurables[offset + 1].measure(
                    Constraints(
                        minWidth = radicandP.width,
                        maxWidth = radicandP.width,
                        minHeight = 0,
                        maxHeight = childConstraints.maxHeight,
                    ),
                )
                val rightH = overbarP.height + radicandP.height
                val indexP = if (hasIndex) measurables[0].measure(childConstraints) else null
                val radicalP = measurables[offset].measure(
                    Constraints(
                        minWidth = 0,
                        maxWidth = childConstraints.maxWidth,
                        minHeight = rightH,
                        maxHeight = rightH,
                    ),
                )
                val totalW = (indexP?.width ?: 0) + radicalP.width + radicandP.width
                val totalH = maxOf(rightH, indexP?.height ?: 0)
                val layoutW = totalW.coerceIn(constraints.minWidth, constraints.maxWidth)
                val layoutH = totalH.coerceIn(constraints.minHeight, constraints.maxHeight)
                val rightTopY = (layoutH - rightH) / 2
                val xStart = indexP?.width ?: 0
                layout(layoutW, layoutH) {
                    indexP?.placeRelative(0, 0)
                    radicalP.placeRelative(xStart, rightTopY)
                    overbarP.placeRelative(xStart + radicalP.width, rightTopY)
                    radicandP.placeRelative(xStart + radicalP.width, rightTopY + overbarP.height)
                }
            }
        }

        is LatexNode.BigOp -> {
            val isWordOp = node.symbol.firstOrNull()?.isLetter() == true
            val symbolFontSize = if (isWordOp) fontSize else (fontSize.value * 1.48f).sp
            if (node.limits) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    if (node.sup != null) {
                        RenderBlockLatexNode(
                            node = node.sup,
                            textColor = textColor,
                            accentColor = accentColor,
                            fontSize = limitFontSize,
                            depth = depth + 1,
                        )
                    }
                    Text(
                        text = node.symbol,
                        style = TextStyle(
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Normal,
                            fontSize = symbolFontSize,
                            color = textColor,
                        ),
                        softWrap = false,
                    )
                    if (node.sub != null) {
                        RenderBlockLatexNode(
                            node = node.sub,
                            textColor = textColor,
                            accentColor = accentColor,
                            fontSize = limitFontSize,
                            depth = depth + 1,
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 3.dp),
                ) {
                    Text(
                        text = node.symbol,
                        style = TextStyle(
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Normal,
                            fontSize = symbolFontSize,
                            color = textColor,
                        ),
                        softWrap = false,
                    )
                    if (node.sup != null || node.sub != null) {
                        Column(
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(start = 1.dp),
                        ) {
                            if (node.sup != null) {
                                RenderBlockLatexNode(
                                    node = node.sup,
                                    textColor = textColor,
                                    accentColor = accentColor,
                                    fontSize = limitFontSize,
                                    depth = depth + 1,
                                )
                            }
                            if (node.sub != null) {
                                RenderBlockLatexNode(
                                    node = node.sub,
                                    textColor = textColor,
                                    accentColor = accentColor,
                                    fontSize = limitFontSize,
                                    depth = depth + 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        is LatexNode.Script -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RenderBlockLatexNode(
                    node = node.base,
                    textColor = textColor,
                    accentColor = accentColor,
                    fontSize = fontSize,
                    depth = depth + 1,
                )
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.padding(start = 1.dp),
                ) {
                    if (node.sup != null) {
                        Box(modifier = Modifier.padding(bottom = if (node.sub != null) 4.dp else 8.dp)) {
                            RenderBlockLatexNode(
                                node = node.sup,
                                textColor = textColor,
                                accentColor = accentColor,
                                fontSize = scriptFontSize,
                                depth = depth + 1,
                            )
                        }
                    }
                    if (node.sub != null) {
                        Box(modifier = Modifier.padding(top = if (node.sup != null) 4.dp else 8.dp)) {
                            RenderBlockLatexNode(
                                node = node.sub,
                                textColor = textColor,
                                accentColor = accentColor,
                                fontSize = scriptFontSize,
                                depth = depth + 1,
                            )
                        }
                    }
                }
            }
        }

        is LatexNode.Delimited -> {
            LatexDelimitedRowLayout(
                leftDelim = node.left,
                rightDelim = node.right,
                delimColor = textColor,
                delimGap = 2.dp,
            ) {
                Box(modifier = Modifier.padding(vertical = 2.dp)) {
                    RenderBlockLatexNode(
                        node = node.body,
                        textColor = textColor,
                        accentColor = accentColor,
                        fontSize = fontSize,
                        depth = depth + 1,
                    )
                }
            }
        }

        is LatexNode.Matrix -> {
            val boundedRows = node.rows.take(MAX_MATRIX_ROWS)
            val colCount = (boundedRows.maxOfOrNull { it.size } ?: 0).coerceAtMost(MAX_MATRIX_COLS)
            LatexDelimitedRowLayout(
                leftDelim = node.leftDelim,
                rightDelim = node.rightDelim,
                delimColor = textColor,
                delimGap = 4.dp,
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = when (node.alignMode) {
                        LatexMatrixAlign.CASES -> Alignment.Start
                        else -> Alignment.CenterHorizontally
                    },
                    modifier = Modifier.padding(vertical = 2.dp),
                ) {
                    boundedRows.forEach { rowCells ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(
                                if (node.alignMode == LatexMatrixAlign.ALIGNED) 6.dp else 14.dp,
                            ),
                        ) {
                            for (colIdx in 0 until colCount) {
                                val cell = rowCells.getOrNull(colIdx)
                                if (cell != null) {
                                    Box(
                                        contentAlignment = when (node.alignMode) {
                                            LatexMatrixAlign.CASES -> Alignment.CenterStart
                                            LatexMatrixAlign.ALIGNED ->
                                                if (colIdx % 2 == 0) Alignment.CenterEnd else Alignment.CenterStart
                                            LatexMatrixAlign.CENTERED -> Alignment.Center
                                        },
                                    ) {
                                        RenderBlockLatexNode(
                                            node = cell,
                                            textColor = textColor,
                                            accentColor = accentColor,
                                            fontSize = fontSize,
                                            depth = depth + 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        is LatexNode.Accent -> {
            val isUnderline = node.kind == LatexAccentKind.UNDERLINE
            Layout(
                content = {
                    RenderBlockLatexNode(
                        node = node.body,
                        textColor = textColor,
                        accentColor = accentColor,
                        fontSize = fontSize,
                        depth = depth + 1,
                    )
                    if (isUnderline) {
                        Box(
                            modifier = Modifier
                                .padding(top = 1.5.dp)
                                .height(1.2.dp)
                                .background(textColor),
                        )
                    } else {
                        Canvas(
                            modifier = Modifier.height(
                                when (node.kind) {
                                    LatexAccentKind.BAR, LatexAccentKind.OVERLINE -> 3.dp
                                    else -> 6.dp
                                },
                            ),
                        ) {
                            val w = size.width
                            val h = size.height
                            val strokePx = 1.2.dp.toPx()
                            when (node.kind) {
                                LatexAccentKind.BAR, LatexAccentKind.OVERLINE -> {
                                    drawLine(
                                        color = textColor,
                                        start = Offset(0f, h * 0.5f),
                                        end = Offset(w, h * 0.5f),
                                        strokeWidth = strokePx,
                                        cap = StrokeCap.Round,
                                    )
                                }
                                LatexAccentKind.HAT -> {
                                    val p = Path().apply {
                                        moveTo(w * 0.1f, h * 0.85f)
                                        lineTo(w * 0.5f, h * 0.2f)
                                        lineTo(w * 0.9f, h * 0.85f)
                                    }
                                    drawPath(p, color = textColor, style = Stroke(strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                                LatexAccentKind.VEC -> {
                                    val y = h * 0.55f
                                    drawLine(textColor, Offset(0f, y), Offset(w - 1f, y), strokePx, StrokeCap.Round)
                                    val head = Path().apply {
                                        moveTo(w - min(w * 0.35f, 4.dp.toPx()), y - 2.2.dp.toPx())
                                        lineTo(w - 0.5f, y)
                                        lineTo(w - min(w * 0.35f, 4.dp.toPx()), y + 2.2.dp.toPx())
                                    }
                                    drawPath(head, color = textColor, style = Stroke(strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                                LatexAccentKind.TILDE -> {
                                    val p = Path().apply {
                                        moveTo(0f, h * 0.7f)
                                        cubicTo(w * 0.33f, h * 0.1f, w * 0.66f, h * 1.1f, w, h * 0.35f)
                                    }
                                    drawPath(p, color = textColor, style = Stroke(strokePx, cap = StrokeCap.Round))
                                }
                                LatexAccentKind.DOT -> {
                                    drawCircle(color = textColor, radius = 1.25.dp.toPx(), center = Offset(w * 0.5f, h * 0.55f))
                                }
                                LatexAccentKind.DDOT -> {
                                    drawCircle(color = textColor, radius = 1.1.dp.toPx(), center = Offset(w * 0.33f, h * 0.55f))
                                    drawCircle(color = textColor, radius = 1.1.dp.toPx(), center = Offset(w * 0.67f, h * 0.55f))
                                }
                                LatexAccentKind.UNDERLINE -> Unit
                            }
                        }
                    }
                },
            ) { measurables, constraints ->
                val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                val bodyP = measurables[0].measure(childConstraints)
                val accentW = bodyP.width.coerceAtLeast(1)
                val accentP = measurables[1].measure(
                    Constraints(
                        minWidth = accentW,
                        maxWidth = accentW,
                        minHeight = 0,
                        maxHeight = childConstraints.maxHeight,
                    ),
                )
                val layoutW = maxOf(bodyP.width, accentP.width).coerceIn(constraints.minWidth, constraints.maxWidth)
                val layoutH = (bodyP.height + accentP.height).coerceIn(constraints.minHeight, constraints.maxHeight)
                layout(layoutW, layoutH) {
                    if (isUnderline) {
                        bodyP.placeRelative((layoutW - bodyP.width) / 2, 0)
                        accentP.placeRelative((layoutW - accentP.width) / 2, bodyP.height)
                    } else {
                        accentP.placeRelative((layoutW - accentP.width) / 2, 0)
                        bodyP.placeRelative((layoutW - bodyP.width) / 2, accentP.height)
                    }
                }
            }
        }
    }
}

@Composable
private fun LatexDelimitedRowLayout(
    leftDelim: String,
    rightDelim: String,
    delimColor: Color,
    delimGap: Dp,
    bodyContent: @Composable () -> Unit,
) {
    val hasLeft = leftDelim.isNotEmpty()
    val hasRight = rightDelim.isNotEmpty()
    Layout(
        content = {
            if (hasLeft) {
                LatexStretchedDelimiter(
                    symbol = leftDelim,
                    color = delimColor,
                    modifier = Modifier.padding(end = delimGap),
                )
            }
            bodyContent()
            if (hasRight) {
                LatexStretchedDelimiter(
                    symbol = rightDelim,
                    color = delimColor,
                    modifier = Modifier.padding(start = delimGap),
                )
            }
        },
    ) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val bodyIdx = if (hasLeft) 1 else 0
        val bodyP = measurables[bodyIdx].measure(childConstraints)
        val h = bodyP.height
        val delimConstraints = Constraints(
            minWidth = 0,
            maxWidth = childConstraints.maxWidth,
            minHeight = h,
            maxHeight = h,
        )
        val leftP = if (hasLeft) measurables[0].measure(delimConstraints) else null
        val rightP = if (hasRight) measurables[bodyIdx + 1].measure(delimConstraints) else null
        val totalW = (leftP?.width ?: 0) + bodyP.width + (rightP?.width ?: 0)
        val layoutW = totalW.coerceIn(constraints.minWidth, constraints.maxWidth)
        val layoutH = h.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(layoutW, layoutH) {
            var x = 0
            if (leftP != null) {
                leftP.placeRelative(x, 0)
                x += leftP.width
            }
            bodyP.placeRelative(x, 0)
            x += bodyP.width
            rightP?.placeRelative(x, 0)
        }
    }
}

@Composable
private fun LatexStretchedDelimiter(
    symbol: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val widthDp = when (symbol) {
        "|", "‖" -> 6.dp
        "⟨", "⟩" -> 10.dp
        else -> 9.dp
    }
    Canvas(modifier = modifier.width(widthDp)) {
        val w = size.width
        val h = size.height
        val pad = 2.dp.toPx()
        val top = pad
        val bottom = (h - pad).coerceAtLeast(top + 4f)
        val mid = (top + bottom) * 0.5f
        val strokePx = 1.35.dp.toPx()
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (symbol) {
            "(" -> {
                val p = Path().apply {
                    moveTo(w * 0.85f, top)
                    quadraticTo(w * 0.05f, mid, w * 0.85f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            ")" -> {
                val p = Path().apply {
                    moveTo(w * 0.15f, top)
                    quadraticTo(w * 0.95f, mid, w * 0.15f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            "[" -> {
                val p = Path().apply {
                    moveTo(w * 0.85f, top)
                    lineTo(w * 0.3f, top)
                    lineTo(w * 0.3f, bottom)
                    lineTo(w * 0.85f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            "]" -> {
                val p = Path().apply {
                    moveTo(w * 0.15f, top)
                    lineTo(w * 0.7f, top)
                    lineTo(w * 0.7f, bottom)
                    lineTo(w * 0.15f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            "{" -> {
                val p = Path().apply {
                    moveTo(w * 0.85f, top)
                    cubicTo(w * 0.4f, top, w * 0.6f, mid - 2f, w * 0.15f, mid)
                    cubicTo(w * 0.6f, mid + 2f, w * 0.4f, bottom, w * 0.85f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            "}" -> {
                val p = Path().apply {
                    moveTo(w * 0.15f, top)
                    cubicTo(w * 0.6f, top, w * 0.4f, mid - 2f, w * 0.85f, mid)
                    cubicTo(w * 0.4f, mid + 2f, w * 0.6f, bottom, w * 0.15f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            "|" -> {
                drawLine(color = color, start = Offset(w * 0.5f, top), end = Offset(w * 0.5f, bottom), strokeWidth = strokePx, cap = StrokeCap.Round)
            }
            "‖" -> {
                drawLine(color = color, start = Offset(w * 0.3f, top), end = Offset(w * 0.3f, bottom), strokeWidth = strokePx, cap = StrokeCap.Round)
                drawLine(color = color, start = Offset(w * 0.7f, top), end = Offset(w * 0.7f, bottom), strokeWidth = strokePx, cap = StrokeCap.Round)
            }
            "⟨" -> {
                val p = Path().apply {
                    moveTo(w * 0.85f, top)
                    lineTo(w * 0.2f, mid)
                    lineTo(w * 0.85f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            "⟩" -> {
                val p = Path().apply {
                    moveTo(w * 0.15f, top)
                    lineTo(w * 0.8f, mid)
                    lineTo(w * 0.15f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            "⌊" -> {
                val p = Path().apply {
                    moveTo(w * 0.35f, top)
                    lineTo(w * 0.35f, bottom)
                    lineTo(w * 0.85f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            "⌋" -> {
                val p = Path().apply {
                    moveTo(w * 0.65f, top)
                    lineTo(w * 0.65f, bottom)
                    lineTo(w * 0.15f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            "⌈" -> {
                val p = Path().apply {
                    moveTo(w * 0.85f, top)
                    lineTo(w * 0.35f, top)
                    lineTo(w * 0.35f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            "⌉" -> {
                val p = Path().apply {
                    moveTo(w * 0.15f, top)
                    lineTo(w * 0.65f, top)
                    lineTo(w * 0.65f, bottom)
                }
                drawPath(p, color = color, style = stroke)
            }
            else -> {
                drawLine(color = color, start = Offset(w * 0.5f, top), end = Offset(w * 0.5f, bottom), strokeWidth = strokePx)
            }
        }
    }
}
