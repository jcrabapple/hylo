package app.pixelmark.hylo.core.genui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser
import app.pixelmark.hylo.core.designsystem.component.ExtractedMarkdownMath
import app.pixelmark.hylo.core.designsystem.component.HyloLatexBlockMathView
import app.pixelmark.hylo.core.designsystem.component.appendLatexInlineMath
import app.pixelmark.hylo.core.designsystem.component.extractMarkdownMath
import app.pixelmark.hylo.core.designsystem.component.splitTextByMathSentinels
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.genui.model.GenUiAlign
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import org.commonmark.node.Text as CmText

private val SHARED_MARKDOWN_PARSER: Parser by lazy {
    Parser.builder()
        .extensions(
            listOf(
                TablesExtension.create(),
                StrikethroughExtension.create(),
            ),
        )
        .build()
}

internal fun GenUiAlign?.toComposeTextAlign(): TextAlign? = when (this) {
    GenUiAlign.LEFT -> TextAlign.Start
    GenUiAlign.CENTER -> TextAlign.Center
    GenUiAlign.RIGHT -> TextAlign.End
    null -> null
}

/**
 * Renders inline Markdown spans (bold, italic, strikethrough, `JetBrains Mono` code pills, and
 * safe `http://` / `https://` links) inside GenUI blocks (`W2-D7`).
 */
@Composable
fun GenUiInlineText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = MaterialTheme.colorScheme.onSurface,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    onOpenUrl: ((String) -> Unit)? = null,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBackground = MaterialTheme.colorScheme.surfaceContainerHigh
    val annotated = remember(text, linkColor, codeBackground, onOpenUrl) {
        buildGenUiInlineAnnotatedString(
            markdown = text,
            linkColor = linkColor,
            codeBackground = codeBackground,
            monoFontFamily = HyloMonoFontFamily,
            onOpenUrl = onOpenUrl,
        )
    }
    Text(
        text = annotated,
        modifier = modifier,
        style = style,
        color = color,
        textAlign = textAlign,
        maxLines = maxLines,
    )
}

fun buildGenUiInlineAnnotatedString(
    markdown: String,
    linkColor: Color,
    codeBackground: Color,
    monoFontFamily: FontFamily = HyloMonoFontFamily,
    onOpenUrl: ((String) -> Unit)? = null,
): AnnotatedString {
    if (markdown.isEmpty()) return AnnotatedString("")
    val extracted = extractMarkdownMath(markdown)
    val root = SHARED_MARKDOWN_PARSER.parse(extracted.processedMarkdown)
    return buildAnnotatedString {
        var child = root.firstChild
        var isFirstBlock = true
        while (child != null) {
            if (!isFirstBlock) {
                append('\n')
            }
            appendInlineChildren(
                parent = child,
                extracted = extracted,
                linkColor = linkColor,
                codeBackground = codeBackground,
                monoFontFamily = monoFontFamily,
                onOpenUrl = onOpenUrl,
            )
            isFirstBlock = false
            child = child.next
        }
    }
}

private val GENUI_BARE_URL_REGEX = Regex("""https?://[^\s<>\[\]"`]+""", RegexOption.IGNORE_CASE)
private val GENUI_TRAILING_URL_PUNCT = setOf('.', ',', ';', ':', '!', '?', '\'', '"', '*', '~')

private fun trimGenUiBareUrl(raw: String, leadingChar: Char? = null): String {
    var trimmed = raw.trim()
    while (trimmed.isNotEmpty()) {
        val last = trimmed.last()
        val drop = when {
            last in GENUI_TRAILING_URL_PUNCT -> true
            last == ')' -> trimmed.count { it == ')' } > trimmed.count { it == '(' }
            last == ']' -> trimmed.count { it == ']' } > trimmed.count { it == '[' }
            last == '}' -> trimmed.count { it == '}' } > trimmed.count { it == '{' }
            last == '_' -> trimmed.endsWith("__") || leadingChar == '_'
            else -> false
        }
        if (!drop) break
        trimmed = trimmed.dropLast(1)
    }
    return trimmed
}

private fun AnnotatedString.Builder.appendAutolinkedText(
    text: String,
    linkColor: Color,
    onOpenUrl: ((String) -> Unit)?,
) {
    if (!text.contains("http://", ignoreCase = true) && !text.contains("https://", ignoreCase = true)) {
        append(text)
        return
    }
    var cursor = 0
    for (match in GENUI_BARE_URL_REGEX.findAll(text)) {
        val start = match.range.first
        if (start > cursor) {
            append(text.substring(cursor, start))
        }
        val raw = match.value
        val leadingChar = text.getOrNull(start - 1)
        val trimmed = trimGenUiBareUrl(raw, leadingChar = leadingChar)
        val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(trimmed)
        if (safeUrl != null && trimmed.isNotEmpty()) {
            val linkStyles = TextLinkStyles(
                style = SpanStyle(
                    color = linkColor,
                    textDecoration = TextDecoration.Underline,
                ),
            )
            val annotation = if (onOpenUrl != null) {
                LinkAnnotation.Url(
                    url = safeUrl,
                    styles = linkStyles,
                    linkInteractionListener = { onOpenUrl(safeUrl) },
                )
            } else {
                LinkAnnotation.Url(url = safeUrl, styles = linkStyles)
            }
            withLink(annotation) {
                append(trimmed)
            }
            if (trimmed.length < raw.length) {
                append(raw.substring(trimmed.length))
            }
        } else {
            append(raw)
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}

private fun AnnotatedString.Builder.appendInlineChildren(
    parent: Node,
    extracted: ExtractedMarkdownMath,
    linkColor: Color,
    codeBackground: Color,
    monoFontFamily: FontFamily,
    onOpenUrl: ((String) -> Unit)?,
    insideLink: Boolean = false,
) {
    var node = parent.firstChild
    while (node != null) {
        when (node) {
            is CmText -> {
                for (segment in splitTextByMathSentinels(node.literal.orEmpty(), extracted)) {
                    val mathFormula = segment.inlineFormula ?: segment.blockFormula
                    when {
                        mathFormula != null -> appendLatexInlineMath(
                            latex = mathFormula,
                            mathColor = Color.Unspecified,
                            accentColor = linkColor,
                            baseFontSize = 14.sp,
                        )
                        segment.text.isNotEmpty() -> {
                            if (insideLink) {
                                append(segment.text)
                            } else {
                                appendAutolinkedText(
                                    text = segment.text,
                                    linkColor = linkColor,
                                    onOpenUrl = onOpenUrl,
                                )
                            }
                        }
                    }
                }
            }
            is SoftLineBreak -> append('\n')
            is HardLineBreak -> append('\n')
            is Code -> {
                withStyle(
                    SpanStyle(
                        fontFamily = monoFontFamily,
                        fontSize = 13.sp,
                        background = codeBackground,
                    ),
                ) {
                    append("\u00A0${node.literal}\u00A0")
                }
            }
            is Emphasis -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendInlineChildren(node, extracted, linkColor, codeBackground, monoFontFamily, onOpenUrl, insideLink)
                }
            }
            is StrongEmphasis -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    appendInlineChildren(node, extracted, linkColor, codeBackground, monoFontFamily, onOpenUrl, insideLink)
                }
            }
            is Strikethrough -> {
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    appendInlineChildren(node, extracted, linkColor, codeBackground, monoFontFamily, onOpenUrl, insideLink)
                }
            }
            is Link -> {
                val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(node.destination)
                if (safeUrl != null) {
                    val linkStyles = TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline,
                        ),
                    )
                    val annotation = if (onOpenUrl != null) {
                        LinkAnnotation.Url(
                            url = safeUrl,
                            styles = linkStyles,
                            linkInteractionListener = { onOpenUrl(safeUrl) },
                        )
                    } else {
                        LinkAnnotation.Url(url = safeUrl, styles = linkStyles)
                    }
                    withLink(annotation) {
                        appendInlineChildren(
                            node,
                            extracted,
                            linkColor,
                            codeBackground,
                            monoFontFamily,
                            onOpenUrl,
                            insideLink = true,
                        )
                    }
                } else {
                    appendInlineChildren(node, extracted, linkColor, codeBackground, monoFontFamily, onOpenUrl, insideLink)
                }
            }
            else -> appendInlineChildren(node, extracted, linkColor, codeBackground, monoFontFamily, onOpenUrl, insideLink)
        }
        node = node.next
    }
}

/**
 * Clean native Compose M3E Markdown renderer used when a GenUI board falls back to `/markdown` (`W2-D7`).
 */
@Composable
fun GenUiMarkdownFallbackView(
    markdown: String,
    modifier: Modifier = Modifier,
    onOpenUrl: ((String) -> Unit)? = null,
) {
    val parsed = remember(markdown) {
        val extracted = extractMarkdownMath(markdown)
        extracted to SHARED_MARKDOWN_PARSER.parse(extracted.processedMarkdown)
    }
    val extracted = parsed.first
    val document = parsed.second
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        var block = document.firstChild
        while (block != null) {
            RenderMarkdownBlockNode(node = block, extracted = extracted, onOpenUrl = onOpenUrl)
            block = block.next
        }
    }
}

@Composable
private fun RenderMarkdownBlockNode(
    node: Node,
    extracted: ExtractedMarkdownMath,
    onOpenUrl: ((String) -> Unit)?,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBackground = MaterialTheme.colorScheme.surfaceContainerHigh
    when (node) {
        is Heading -> {
            val style = when (node.level) {
                1 -> MaterialTheme.typography.titleLargeEmphasized
                2 -> MaterialTheme.typography.titleMediumEmphasized
                else -> MaterialTheme.typography.titleSmallEmphasized
            }
            val text = remember(node, extracted, linkColor, codeBackground) {
                buildAnnotatedString {
                    appendInlineChildren(node, extracted, linkColor, codeBackground, HyloMonoFontFamily, onOpenUrl)
                }
            }
            Text(text = text, style = style, color = MaterialTheme.colorScheme.onSurface)
        }

        is Paragraph -> {
            val soleChild = node.firstChild
            if (soleChild is CmText && soleChild.next == null) {
                val segments = splitTextByMathSentinels(soleChild.literal.orEmpty(), extracted)
                val nonEmpty = segments.filter {
                    it.blockFormula != null || it.inlineFormula != null || it.text.isNotBlank()
                }
                if (nonEmpty.size == 1 && nonEmpty.first().blockFormula != null) {
                    RenderGenUiMathBlock(latex = nonEmpty.first().blockFormula!!)
                    return
                }
            }
            val text = remember(node, extracted, linkColor, codeBackground) {
                buildAnnotatedString {
                    appendInlineChildren(node, extracted, linkColor, codeBackground, HyloMonoFontFamily, onOpenUrl)
                }
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        is FencedCodeBlock -> {
            val language = node.info?.trim()?.substringBefore(' ')?.lowercase().orEmpty()
            val body = node.literal.trimEnd('\n')
            if (language in setOf("math", "latex", "tex") && body.isNotBlank()) {
                RenderGenUiMathBlock(latex = body)
            } else {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = HyloMonoFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp),
                    )
                }
            }
        }

        is IndentedCodeBlock -> {
            Surface(
                shape = HyloShapeTokens.Medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = node.literal.trimEnd('\n'),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                )
            }
        }

        is BlockQuote -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary, HyloShapeTokens.ExtraSmall),
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    var child = node.firstChild
                    while (child != null) {
                        RenderMarkdownBlockNode(child, extracted, onOpenUrl)
                        child = child.next
                    }
                }
            }
        }

        is BulletList -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                var item = node.firstChild
                while (item != null) {
                    if (item is ListItem) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                var sub = item.firstChild
                                while (sub != null) {
                                    RenderMarkdownBlockNode(sub, extracted, onOpenUrl)
                                    sub = sub.next
                                }
                            }
                        }
                    }
                    item = item.next
                }
            }
        }

        is OrderedList -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                var index = node.markerStartNumber
                var item = node.firstChild
                while (item != null) {
                    if (item is ListItem) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "$index.",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                var sub = item.firstChild
                                while (sub != null) {
                                    RenderMarkdownBlockNode(sub, extracted, onOpenUrl)
                                    sub = sub.next
                                }
                            }
                        }
                        index++
                    }
                    item = item.next
                }
            }
        }

        is ThematicBreak -> {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        is TableBlock -> {
            RenderGfmTable(table = node, extracted = extracted, onOpenUrl = onOpenUrl)
        }
    }
}

@Composable
private fun RenderGenUiMathBlock(latex: String) {
    Surface(
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "Math formula: ${latex.take(4_096)}"
            },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val minW = if (constraints.hasBoundedWidth) maxWidth else Dp.Unspecified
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
                        .widthIn(min = minW)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HyloLatexBlockMathView(
                        latex = latex,
                        textColor = MaterialTheme.colorScheme.onSurface,
                        accentColor = MaterialTheme.colorScheme.primary,
                        baseFontSize = 16.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun RenderGfmTable(
    table: TableBlock,
    extracted: ExtractedMarkdownMath,
    onOpenUrl: ((String) -> Unit)?,
) {
    val headers = mutableListOf<List<Node>>()
    val bodyRows = mutableListOf<List<Node>>()
    var section = table.firstChild
    while (section != null) {
        val target = when (section) {
            is TableHead -> headers
            is TableBody -> bodyRows
            else -> null
        }
        if (target != null) {
            var row = section.firstChild
            while (row != null) {
                if (row is TableRow) {
                    val cells = mutableListOf<Node>()
                    var cell = row.firstChild
                    while (cell != null) {
                        if (cell is TableCell) cells += cell
                        cell = cell.next
                    }
                    target += cells
                }
                row = row.next
            }
        }
        section = section.next
    }

    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh

    Surface(
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            for (headerRow in headers) {
                Row(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                ) {
                    for (cell in headerRow) {
                        val text = buildAnnotatedString {
                            appendInlineChildren(cell, extracted, linkColor, codeBg, HyloMonoFontFamily, onOpenUrl)
                        }
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .widthIn(min = 96.dp, max = 180.dp)
                                .padding(horizontal = 6.dp),
                        )
                    }
                }
            }
            for ((idx, row) in bodyRows.withIndex()) {
                if (idx > 0 || headers.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
                Row(modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)) {
                    for (cell in row) {
                        val text = buildAnnotatedString {
                            appendInlineChildren(cell, extracted, linkColor, codeBg, HyloMonoFontFamily, onOpenUrl)
                        }
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .widthIn(min = 96.dp, max = 180.dp)
                                .padding(horizontal = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
