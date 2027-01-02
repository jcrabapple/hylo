package app.pixelmark.hylo.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.core.net.toUri
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.TableRows
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.pixelmark.hylo.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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
import org.commonmark.node.Document
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image as CmImage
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
import app.pixelmark.hylo.core.database.prefs.ChatReadingTypography
import app.pixelmark.hylo.core.database.prefs.ReadingFontFamily
import app.pixelmark.hylo.core.designsystem.color.HyloSyntaxPalette
import app.pixelmark.hylo.core.designsystem.color.LocalHyloSemanticColors
import app.pixelmark.hylo.core.designsystem.color.LocalHyloSyntaxPalette
import app.pixelmark.hylo.core.designsystem.component.ExtractedMarkdownMath
import app.pixelmark.hylo.core.designsystem.component.HyloCenteredSegmentedMenu
import app.pixelmark.hylo.core.designsystem.component.HyloMathBlockCard
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.component.appendLatexInlineMath
import app.pixelmark.hylo.core.designsystem.component.extractMarkdownMath
import app.pixelmark.hylo.core.designsystem.component.splitTextByMathSentinels
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import org.commonmark.node.Text as CmText
import java.util.Locale

object MarkdownErgonomicsTestTags {
    const val TABLE_LAYOUT_TOGGLE_PREFIX = "md_table_layout_toggle_"
    const val TABLE_STACKED_CONTAINER_PREFIX = "md_table_stacked_"
    const val TABLE_GRID_CONTAINER_PREFIX = "md_table_grid_"
    const val LINK_OPTIONS_MENU = "md_link_options_menu"
    const val LINK_ACTION_OPEN = "md_link_action_open"
    const val LINK_ACTION_COPY_URL = "md_link_action_copy_url"
    const val LINK_ACTION_COPY_TEXT = "md_link_action_copy_text"
}

val LocalChatReadingTypography: ProvidableCompositionLocal<ChatReadingTypography> =
    compositionLocalOf { ChatReadingTypography.DEFAULT }

val LocalLinkPreviewsEnabled: ProvidableCompositionLocal<Boolean> =
    compositionLocalOf { true }

val LocalPairedGatewayOrigin: ProvidableCompositionLocal<String?> =
    compositionLocalOf { null }

@Immutable
internal data class ResolvedReadingMetrics(
    val bodySizeSp: Float,
    val bodyLineHeightSp: Float,
    val letterSpacingEm: Float,
    val paragraphGapDp: Float,
    val listItemGapDp: Float,
    val headingTopGapDp: Float,
    val headingBottomGapDp: Float,
    val codeBlockSizeSp: Float,
    val codeBlockLineHeightSp: Float,
    val inlineCodeSizeSp: Float,
) {
    fun headingSizeSp(level: Int): Float = bodySizeSp * when (level) {
        1 -> 1.50f
        2 -> 1.30f
        3 -> 1.15f
        else -> 1.00f
    }

    fun headingLineHeightSp(level: Int): Float = headingSizeSp(level) * 1.30f

    fun blockGapAfter(prev: MdBlockNode, next: MdBlockNode): Float = when {
        next is MdBlockNode.HeadingBlock && prev !is MdBlockNode.HeadingBlock -> headingTopGapDp
        prev is MdBlockNode.HeadingBlock -> headingBottomGapDp
        else -> paragraphGapDp
    }
}

internal fun resolveReadingMetrics(typography: ChatReadingTypography): ResolvedReadingMetrics {
    val scale = ChatReadingTypography.clampTextScale(typography.textScalePercent) / 100f
    val codeScale = ChatReadingTypography.clampCodeScale(typography.codeScalePercent) / 100f
    val bodySizeSp = (15.5f * scale).coerceIn(12.5f, 22f)
    val codeBlockSizeSp = (13.0f * scale * codeScale).coerceIn(10.5f, 20f)
    return ResolvedReadingMetrics(
        bodySizeSp = bodySizeSp,
        bodyLineHeightSp = bodySizeSp * typography.lineSpacing.multiplier,
        letterSpacingEm = if (typography.wideTextSpacing) 0.12f else 0f,
        paragraphGapDp = (bodySizeSp * typography.paragraphSpacing.em).coerceIn(6f, 28f),
        listItemGapDp = (bodySizeSp * 0.28f).coerceIn(3f, 8f),
        headingTopGapDp = (bodySizeSp * 1.35f).coerceIn(14f, 34f),
        headingBottomGapDp = (bodySizeSp * 0.35f).coerceIn(4f, 10f),
        codeBlockSizeSp = codeBlockSizeSp,
        codeBlockLineHeightSp = codeBlockSizeSp * 1.46f,
        inlineCodeSizeSp = (bodySizeSp * 0.88f).coerceIn(11.5f, 19f),
    )
}

@Composable
private fun resolveBodyFontFamily(family: ReadingFontFamily): FontFamily? = when (family) {
    ReadingFontFamily.SANS -> MaterialTheme.typography.bodyLarge.fontFamily
    ReadingFontFamily.SERIF -> FontFamily.Serif
    ReadingFontFamily.SYSTEM -> FontFamily.Default
}

/**
 * Pure-Compose CommonMark + GFM Tables + GFM Strikethrough renderer for borderless assistant
 * prose (`W2-D7`, `docs/creative/DIRECTION-wave2-chat.md` §2.B & §2.C).
 *
 * - Never mounts a WebView or executes scripts.
 * - Sanitizes inline Markdown links strictly to `http://` and `https://` (`GenUiSafetyFilter.sanitizeHttpUrl`).
 * - Renders `JetBrains Mono` fenced code blocks with syntax token tinting, per-block wrap toggle,
 *   and a `>= 48.dp` `"Copy"` -> `"Copied"` feedback control.
 * - Wraps GFM tables in a horizontal-scrolling `12.dp` `surfaceContainerLow` frame with subtle
 *   row striping, a scroll edge fade, and a `"Copy"` table button.
 */
@Composable
fun MarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier,
    keyPrefix: String = "md",
    readingTypography: ChatReadingTypography = LocalChatReadingTypography.current,
    linkPreviewsEnabled: Boolean = LocalLinkPreviewsEnabled.current,
    onOpenUrl: ((String) -> Unit)? = null,
) {
    if (markdown.isBlank()) return

    val context = LocalContext.current
    val localOpener = LocalHyloUrlOpener.current
    val latestOnOpenUrl by rememberUpdatedState(onOpenUrl)
    val latestLocalOpener by rememberUpdatedState(localOpener)
    val resolvedUrlOpener = remember(context) {
        { rawUrl: String ->
            val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(rawUrl)
            if (safeUrl != null) {
                val delegate = latestOnOpenUrl ?: latestLocalOpener
                if (delegate != null) {
                    delegate(safeUrl)
                } else {
                    openSafeHyloUrl(context = context, rawUrl = safeUrl, openInApp = true)
                }
            }
        }
    }
    val resolvedMailtoOpener = remember(context) {
        { draft: EmailDraftPayload ->
            openEmailDraftIntent(context = context, draft = draft)
            Unit
        }
    }
    var activeLinkTarget by remember { mutableStateOf<MarkdownLinkActionTarget?>(null) }

    val metrics = remember(readingTypography) { resolveReadingMetrics(readingTypography) }
    val bodyFontFamily = resolveBodyFontFamily(readingTypography.fontFamily)
    val syntaxPalette = LocalHyloSyntaxPalette.current

    val splitCursor = remember { IncrementalMarkdownSplitCursor() }
    val splitStep = remember(markdown) { splitCursor.advance(markdown) }
    val latestMarkdownState = rememberUpdatedState(markdown)

    var sealedState by remember { mutableStateOf(SealedMarkdownParseState()) }
    var tailState by remember { mutableStateOf(TailMarkdownParseState()) }

    val isSealedValid = !splitStep.hasReferenceLinkDef &&
        sealedState.generation == splitStep.generation &&
        sealedState.parsedLength > 0 &&
        sealedState.parsedLength <= markdown.length

    val effectiveSealedBlocks = if (isSealedValid) sealedState.blocks else emptyList()
    val effectiveParsedSealedLength = if (isSealedValid) sealedState.parsedLength else 0
    val targetSealedLength = if (splitStep.hasReferenceLinkDef) 0 else splitStep.safeSplit

    val activeTail = remember(markdown, effectiveParsedSealedLength) {
        if (effectiveParsedSealedLength == 0) markdown else markdown.substring(effectiveParsedSealedLength)
    }

    val shortTailBlocks = remember(activeTail) {
        when {
            activeTail.isBlank() -> emptyList()
            activeTail.length <= 256 -> parseMarkdownBlocks(activeTail)
            else -> null
        }
    }

    LaunchedEffect(splitStep.generation, targetSealedLength, splitStep.hasReferenceLinkDef) {
        if (splitStep.hasReferenceLinkDef) {
            if (sealedState.parsedLength != 0 || sealedState.blocks.isNotEmpty() || sealedState.generation != splitStep.generation) {
                sealedState = SealedMarkdownParseState(generation = splitStep.generation)
            }
            return@LaunchedEffect
        }

        val currentSealed = if (
            sealedState.generation == splitStep.generation &&
            sealedState.parsedLength <= targetSealedLength
        ) {
            sealedState
        } else {
            SealedMarkdownParseState(generation = splitStep.generation).also {
                sealedState = it
            }
        }

        if (targetSealedLength > currentSealed.parsedLength) {
            val snapshotMarkdown = latestMarkdownState.value
            if (targetSealedLength > snapshotMarkdown.length) return@LaunchedEffect
            val delta = snapshotMarkdown.substring(currentSealed.parsedLength, targetSealedLength)
            val deltaBlocks = withContext(Dispatchers.Default) {
                if (delta.isBlank()) emptyList() else parseMarkdownBlocks(delta)
            }

            val latestMarkdown = latestMarkdownState.value
            if (
                latestMarkdown.length < targetSealedLength ||
                (latestMarkdown !== snapshotMarkdown &&
                    !latestMarkdown.regionMatches(0, snapshotMarkdown, 0, targetSealedLength))
            ) {
                return@LaunchedEffect
            }

            val remainingTail = latestMarkdown.substring(targetSealedLength)
            val parsedRemainingTail = if (remainingTail.length > 256) {
                withContext(Dispatchers.Default) {
                    parseMarkdownBlocks(remainingTail)
                }
            } else {
                null
            }

            val combinedSealed = when {
                currentSealed.blocks.isEmpty() -> deltaBlocks
                deltaBlocks.isEmpty() -> currentSealed.blocks
                else -> currentSealed.blocks + deltaBlocks
            }
            sealedState = SealedMarkdownParseState(
                blocks = combinedSealed,
                parsedLength = targetSealedLength,
                generation = splitStep.generation,
            )
            if (parsedRemainingTail != null) {
                tailState = TailMarkdownParseState(
                    blocks = parsedRemainingTail,
                    tail = remainingTail,
                )
            }
        }
    }

    LaunchedEffect(effectiveParsedSealedLength, activeTail, targetSealedLength, splitStep.hasReferenceLinkDef) {
        if (!splitStep.hasReferenceLinkDef && targetSealedLength > effectiveParsedSealedLength) {
            return@LaunchedEffect
        }
        when {
            activeTail.isBlank() -> {
                if (tailState.tail.isNotEmpty() || tailState.blocks.isNotEmpty()) {
                    tailState = TailMarkdownParseState()
                }
            }
            activeTail.length > 256 -> {
                if (tailState.tail != activeTail) {
                    val parsed = withContext(Dispatchers.Default) {
                        parseMarkdownBlocks(activeTail)
                    }
                    tailState = TailMarkdownParseState(blocks = parsed, tail = activeTail)
                }
            }
            else -> {
                tailState = TailMarkdownParseState(
                    blocks = shortTailBlocks.orEmpty(),
                    tail = activeTail,
                )
            }
        }
    }

    val tailBlocks = when {
        activeTail.isBlank() -> emptyList()
        activeTail.length <= 256 -> shortTailBlocks.orEmpty()
        else -> tailState.blocks
    }
    val astBlocks = remember(effectiveSealedBlocks, tailBlocks) {
        val raw = when {
            effectiveSealedBlocks.isEmpty() -> tailBlocks
            tailBlocks.isEmpty() -> effectiveSealedBlocks
            else -> effectiveSealedBlocks + tailBlocks
        }
        groupConsecutiveImageBlocks(raw)
    }

    SelectionContainer(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            astBlocks.forEachIndexed { idx, block ->
                if (idx > 0) {
                    val gapDp = metrics.blockGapAfter(astBlocks[idx - 1], block)
                    Spacer(modifier = Modifier.height(gapDp.dp))
                }
                MarkdownBlockView(
                    block = block,
                    blockKey = "${keyPrefix}_$idx",
                    metrics = metrics,
                    bodyFontFamily = bodyFontFamily,
                    syntaxPalette = syntaxPalette,
                    wrapCodeByDefault = readingTypography.wrapCodeLines,
                    linkPreviewsEnabled = linkPreviewsEnabled,
                    onOpenUrl = resolvedUrlOpener,
                    onOpenMailto = resolvedMailtoOpener,
                    onLinkLongPress = { target -> activeLinkTarget = target },
                )
            }
        }
    }

    val linkTarget = activeLinkTarget
    if (linkTarget != null) {
        val (menuTitle, menuSubtitle) = remember(linkTarget) {
            formatMarkdownLinkMenuTitle(linkTarget)
        }
        HyloCenteredSegmentedMenu(
            expanded = true,
            onDismissRequest = { activeLinkTarget = null },
            title = menuTitle,
            subtitle = menuSubtitle,
            modifier = Modifier.testTag(MarkdownErgonomicsTestTags.LINK_OPTIONS_MENU),
        ) {
            HyloSegmentedMenuItem(
                text = if (linkTarget.mailtoDraft != null) "Open in Mail" else "Open link",
                icon = if (linkTarget.mailtoDraft != null) {
                    Icons.Rounded.Mail
                } else {
                    Icons.AutoMirrored.Rounded.OpenInNew
                },
                modifier = Modifier.testTag(MarkdownErgonomicsTestTags.LINK_ACTION_OPEN),
                onClick = {
                    val target = linkTarget
                    activeLinkTarget = null
                    if (target.mailtoDraft != null) {
                        resolvedMailtoOpener(target.mailtoDraft)
                    } else {
                        resolvedUrlOpener(target.url)
                    }
                },
            )
            HyloSegmentedMenuItem(
                text = "Copy URL",
                icon = Icons.Rounded.Link,
                modifier = Modifier.testTag(MarkdownErgonomicsTestTags.LINK_ACTION_COPY_URL),
                onClick = {
                    copyPlainTextToClipboard(
                        context = context,
                        label = "Link URL",
                        text = linkTarget.url,
                    )
                    activeLinkTarget = null
                },
            )
            HyloSegmentedMenuItem(
                text = "Copy link text",
                icon = Icons.AutoMirrored.Rounded.TextSnippet,
                modifier = Modifier.testTag(MarkdownErgonomicsTestTags.LINK_ACTION_COPY_TEXT),
                onClick = {
                    copyPlainTextToClipboard(
                        context = context,
                        label = "Link text",
                        text = linkTarget.label.ifBlank { linkTarget.url },
                    )
                    activeLinkTarget = null
                },
            )
        }
    }
}

@Immutable
internal sealed interface MdBlockNode {
    @Immutable
    data class HeadingBlock(
        val level: Int,
        val inlines: List<MdInlineNode>,
    ) : MdBlockNode

    @Immutable
    data class ParagraphBlock(
        val inlines: List<MdInlineNode>,
    ) : MdBlockNode

    @Immutable
    data class CodeBlock(
        val language: String,
        val code: String,
    ) : MdBlockNode

    @Immutable
    data class MathBlock(
        val latex: String,
    ) : MdBlockNode

    @Immutable
    data class DiagramBlock(
        val language: DiagramLanguage,
        val code: String,
    ) : MdBlockNode

    @Immutable
    data class HtmlPreviewBlock(
        val language: String,
        val html: String,
    ) : MdBlockNode

    @Immutable
    data class QuoteBlock(
        val children: List<MdBlockNode>,
    ) : MdBlockNode

    @Immutable
    data class ListBlock(
        val ordered: Boolean,
        val startNumber: Int,
        val items: List<List<MdBlockNode>>,
    ) : MdBlockNode

    @Immutable
    data class GfmTableBlock(
        val headers: List<List<MdInlineNode>>,
        val rows: List<List<List<MdInlineNode>>>,
    ) : MdBlockNode

    @Immutable
    data class ImageBlock(
        val source: String,
        val alt: String = "",
    ) : MdBlockNode

    @Immutable
    data class ImageGalleryBlock(
        val images: List<ImageBlock>,
    ) : MdBlockNode

    @Immutable
    data class FileAttachmentBlock(
        val source: String,
        val label: String = "",
    ) : MdBlockNode

    data object DividerBlock : MdBlockNode
}

internal fun groupConsecutiveImageBlocks(blocks: List<MdBlockNode>): List<MdBlockNode> {
    if (blocks.size < 2) return blocks
    val out = ArrayList<MdBlockNode>(blocks.size)
    var idx = 0
    while (idx < blocks.size) {
        val current = blocks[idx]
        if (current is MdBlockNode.ImageBlock) {
            val run = mutableListOf(current)
            var nextIdx = idx + 1
            while (nextIdx < blocks.size && blocks[nextIdx] is MdBlockNode.ImageBlock) {
                run += blocks[nextIdx] as MdBlockNode.ImageBlock
                nextIdx++
            }
            if (run.size >= 2) {
                out += MdBlockNode.ImageGalleryBlock(images = run.distinctBy { it.source })
            } else {
                out += current
            }
            idx = nextIdx
        } else {
            out += current
            idx++
        }
    }
    return out
}

@Immutable
internal sealed interface MdInlineNode {
    @Immutable
    data class Plain(val text: String) : MdInlineNode

    @Immutable
    data class CodeSpan(val code: String) : MdInlineNode

    @Immutable
    data class InlineMath(val latex: String) : MdInlineNode

    @Immutable
    data class BlockMathSentinel(val latex: String) : MdInlineNode

    @Immutable
    data class ImageRef(
        val source: String,
        val alt: String = "",
    ) : MdInlineNode

    @Immutable
    data class FileAttachmentRef(
        val source: String,
        val label: String = "",
    ) : MdInlineNode

    @Immutable
    data class Bold(val children: List<MdInlineNode>) : MdInlineNode

    @Immutable
    data class Italic(val children: List<MdInlineNode>) : MdInlineNode

    @Immutable
    data class Strike(val children: List<MdInlineNode>) : MdInlineNode

    @Immutable
    data class SafeLink(
        val url: String?,
        val children: List<MdInlineNode>,
    ) : MdInlineNode

    @Immutable
    data class MailtoLink(
        val mailtoUri: String,
        val draft: EmailDraftPayload,
        val children: List<MdInlineNode>,
    ) : MdInlineNode
}

private val sharedMarkdownParser: Parser by lazy {
    Parser.builder()
        .extensions(
            listOf(
                TablesExtension.create(),
                StrikethroughExtension.create(),
            ),
        )
        .build()
}

private val MATH_FENCE_LANGUAGES = setOf("math", "latex", "tex")
private val DIAGRAM_FENCE_LANGUAGES = setOf("mermaid", "svg")
private val HTML_FENCE_LANGUAGES = setOf("html", "htm")
private val HTML_COMMENT_ONLY_REGEX = Regex("""(?is)^\s*(?:<!--[\s\S]*?-->\s*)+$""")
private val HTML_HR_ONLY_REGEX = Regex("""(?is)^\s*<hr\b[^>]*/?>\s*$""")
private val HTML_CLOSING_TAG_ONLY_REGEX = Regex("""(?is)^\s*</[a-z][a-z0-9:-]*\s*>\s*$""")
private val HTML_OPEN_TAG_REGEX = Regex("""(?is)<(?:!doctype\s+html|[a-z][a-z0-9:-]*)(?:\s[^>]*)?>""")
private val HTML_INLINE_BR_REGEX = Regex("""(?is)^<br\s*/?>$""")
private val HTML_INLINE_A_OPEN_REGEX = Regex(
    """(?is)^<a\b[^>]*\bhref\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))[^>]*>$""",
)
private val HTML_INLINE_A_CLOSE_REGEX = Regex("""(?is)^</a\s*>$""")

private const val INCREMENTAL_SPLIT_MIN_LENGTH = 400

private data class SealedMarkdownParseState(
    val blocks: List<MdBlockNode> = emptyList(),
    val parsedLength: Int = 0,
    val generation: Int = 0,
)

private data class TailMarkdownParseState(
    val blocks: List<MdBlockNode> = emptyList(),
    val tail: String = "",
)

internal data class IncrementalSplitStep(
    val safeSplit: Int,
    val hasReferenceLinkDef: Boolean,
    val wasReset: Boolean,
    val generation: Int,
)

/**
 * Stateful line-oriented cursor that incrementally tracks top-level safe split boundaries across
 * streaming Markdown appends in O(1) amortized work per token.
 *
 * Only complete `\n`-terminated lines advance [committedOffset] and mutable fence/math/blank state
 * so an incomplete trailing line can never prematurely commit before its next token arrives.
 */
internal class IncrementalMarkdownSplitCursor {
    var committedOffset: Int = 0
        private set
    var inCodeFenceChar: Char? = null
        private set
    var codeFenceLen: Int = 0
        private set
    var inMathBlock: Boolean = false
        private set
    var prevWasBlank: Boolean = false
        private set
    var candidateBlankEnd: Int = -1
        private set
    var lastSafeSplit: Int = -1
        private set
    var hasReferenceLinkDef: Boolean = false
        private set
    var generation: Int = 0
        private set

    private var lastCommittedSource: String = ""

    fun reset() {
        committedOffset = 0
        inCodeFenceChar = null
        codeFenceLen = 0
        inMathBlock = false
        prevWasBlank = false
        candidateBlankEnd = -1
        lastSafeSplit = -1
        hasReferenceLinkDef = false
        lastCommittedSource = ""
        generation++
    }

    fun advance(
        markdown: String,
        finalizeTrailingLine: Boolean = false,
    ): IncrementalSplitStep {
        var wasReset = false
        if (committedOffset > 0) {
            val isMonotonicPrefix = markdown === lastCommittedSource ||
                (markdown.length >= committedOffset &&
                    markdown.regionMatches(0, lastCommittedSource, 0, committedOffset))
            if (!isMonotonicPrefix) {
                reset()
                wasReset = true
            }
        }

        val len = markdown.length
        var idx = committedOffset
        var advancedCommitted = false
        while (idx < len) {
            val nlIdx = markdown.indexOf('\n', idx)
            if (nlIdx == -1) break
            val lineEnd = nlIdx + 1
            processLine(markdown, idx, lineEnd)
            idx = lineEnd
            advancedCommitted = true
        }
        if (advancedCommitted) {
            committedOffset = idx
            lastCommittedSource = markdown
        }

        val effectiveHasRef: Boolean
        val effectiveLastSafeSplit: Int
        if (idx < len) {
            if (finalizeTrailingLine) {
                processLine(markdown, idx, len)
                effectiveHasRef = hasReferenceLinkDef
                effectiveLastSafeSplit = lastSafeSplit
            } else {
                var rawEnd = len
                while (rawEnd > idx && (markdown[rawEnd - 1] == '\n' || markdown[rawEnd - 1] == '\r')) {
                    rawEnd--
                }
                val trailingRef = !hasReferenceLinkDef && isReferenceLinkDefLine(markdown, idx, rawEnd)
                effectiveHasRef = hasReferenceLinkDef || trailingRef
                effectiveLastSafeSplit = lastSafeSplit
            }
        } else {
            effectiveHasRef = hasReferenceLinkDef
            effectiveLastSafeSplit = lastSafeSplit
        }

        val safeSplit = if (
            len < INCREMENTAL_SPLIT_MIN_LENGTH ||
            effectiveHasRef ||
            effectiveLastSafeSplit !in 1 until len
        ) {
            0
        } else {
            effectiveLastSafeSplit
        }

        return IncrementalSplitStep(
            safeSplit = safeSplit,
            hasReferenceLinkDef = effectiveHasRef,
            wasReset = wasReset,
            generation = generation,
        )
    }

    private fun processLine(markdown: String, lineStart: Int, lineEnd: Int) {
        var rawEnd = lineEnd
        while (rawEnd > lineStart && (markdown[rawEnd - 1] == '\n' || markdown[rawEnd - 1] == '\r')) {
            rawEnd--
        }

        if (hasReferenceLinkDef || isReferenceLinkDefLine(markdown, lineStart, rawEnd)) {
            hasReferenceLinkDef = true
            return
        }

        var contentStart = lineStart
        while (contentStart < rawEnd && markdown[contentStart].isWhitespace()) {
            contentStart++
        }
        val leadingSpaces = contentStart - lineStart

        var contentEnd = rawEnd
        while (contentEnd > contentStart && markdown[contentEnd - 1].isWhitespace()) {
            contentEnd--
        }

        val activeFence = inCodeFenceChar
        if (activeFence != null) {
            var p = contentStart
            while (p < contentEnd && markdown[p] == activeFence) {
                p++
            }
            val count = p - contentStart
            if (count >= codeFenceLen && p == contentEnd) {
                inCodeFenceChar = null
                codeFenceLen = 0
            }
            prevWasBlank = false
            return
        }

        val firstChar = if (contentStart < contentEnd) markdown[contentStart] else null
        val fenceChar = if (firstChar == '`' || firstChar == '~') firstChar else null
        val fenceRun = if (fenceChar != null && leadingSpaces <= 3) {
            var p = contentStart
            while (p < contentEnd && markdown[p] == fenceChar) {
                p++
            }
            val c = p - contentStart
            if (c >= 3) {
                if (fenceChar == '~') {
                    c
                } else {
                    var hasBacktick = false
                    var q = p
                    while (q < contentEnd) {
                        if (markdown[q] == '`') {
                            hasBacktick = true
                            break
                        }
                        q++
                    }
                    if (!hasBacktick) c else 0
                }
            } else {
                0
            }
        } else {
            0
        }

        if (fenceRun >= 3) {
            inCodeFenceChar = fenceChar
            codeFenceLen = fenceRun
            prevWasBlank = false
        } else if (!inMathBlock && isDoubleDollarExact(markdown, contentStart, contentEnd)) {
            inMathBlock = true
            prevWasBlank = false
        } else if (inMathBlock) {
            if (endsWithDoubleDollar(markdown, contentStart, contentEnd)) {
                inMathBlock = false
            }
            prevWasBlank = false
        } else if (contentStart == contentEnd) {
            if (!prevWasBlank) {
                candidateBlankEnd = lineEnd
            }
            prevWasBlank = true
        } else {
            if (prevWasBlank && candidateBlankEnd > 0) {
                val isIndented = markdown[lineStart] == '\t' || leadingSpaces >= 2
                val isContinuation = isIndented ||
                    firstChar == '>' ||
                    firstChar == '|' ||
                    matchesContinuationMarker(markdown, contentStart, contentEnd)
                if (!isContinuation) {
                    lastSafeSplit = candidateBlankEnd
                }
            }
            prevWasBlank = false
            candidateBlankEnd = -1
        }
    }
}

private fun isReferenceLinkDefLine(markdown: String, lineStart: Int, rawEnd: Int): Boolean {
    var p = lineStart
    var spaces = 0
    while (p < rawEnd && markdown[p] == ' ' && spaces < 3) {
        p++
        spaces++
    }
    if (p >= rawEnd || markdown[p] != '[') return false
    p++
    val labelStart = p
    while (p < rawEnd && markdown[p] != ']') {
        p++
    }
    return p > labelStart && p + 1 < rawEnd && markdown[p] == ']' && markdown[p + 1] == ':'
}

private fun isDoubleDollarExact(markdown: String, start: Int, end: Int): Boolean =
    end - start == 2 && markdown[start] == '$' && markdown[start + 1] == '$'

private fun endsWithDoubleDollar(markdown: String, start: Int, end: Int): Boolean =
    end - start >= 2 && markdown[end - 2] == '$' && markdown[end - 1] == '$'

private fun matchesContinuationMarker(markdown: String, start: Int, end: Int): Boolean {
    if (start >= end) return false
    val first = markdown[start]
    if (first == '-' || first == '*' || first == '+') {
        return start + 1 == end || markdown[start + 1].isWhitespace()
    }
    if (first in '0'..'9') {
        var p = start + 1
        while (p < end && markdown[p] in '0'..'9') {
            p++
        }
        if (p < end && (markdown[p] == '.' || markdown[p] == ')')) {
            return p + 1 == end || markdown[p + 1].isWhitespace()
        }
    }
    return false
}

/**
 * Synchronous incremental delta-parsing driver over [IncrementalMarkdownSplitCursor] that mirrors
 * the sealed-delta + active-tail lifecycle used by [MarkdownContent], enabling deterministic
 * token-by-token equivalence and linear-scaling tests.
 */
internal class IncrementalMarkdownDeltaParser(
    private val blockParser: (String) -> List<MdBlockNode> = ::parseMarkdownBlocks,
) {
    val cursor = IncrementalMarkdownSplitCursor()
    var sealedBlocks: List<MdBlockNode> = emptyList()
        private set
    var parsedSealedLength: Int = 0
        private set
    var totalSealedCharsParsed: Long = 0L
        private set
    var totalTailCharsParsed: Long = 0L
        private set

    fun update(markdown: String): List<MdBlockNode> {
        val step = cursor.advance(markdown)
        if (step.wasReset || step.hasReferenceLinkDef) {
            sealedBlocks = emptyList()
            parsedSealedLength = 0
        }
        val targetSealedLength = if (step.hasReferenceLinkDef) 0 else step.safeSplit
        if (targetSealedLength > parsedSealedLength) {
            val delta = markdown.substring(parsedSealedLength, targetSealedLength)
            if (delta.isNotBlank()) {
                totalSealedCharsParsed += delta.length
                val deltaBlocks = blockParser(delta)
                sealedBlocks = if (sealedBlocks.isEmpty()) deltaBlocks else sealedBlocks + deltaBlocks
            }
            parsedSealedLength = targetSealedLength
        }
        val activeTail = if (parsedSealedLength == 0) markdown else markdown.substring(parsedSealedLength)
        val tailBlocks = if (activeTail.isBlank()) {
            emptyList()
        } else {
            totalTailCharsParsed += activeTail.length
            blockParser(activeTail)
        }
        val raw = when {
            sealedBlocks.isEmpty() -> tailBlocks
            tailBlocks.isEmpty() -> sealedBlocks
            else -> sealedBlocks + tailBlocks
        }
        return groupConsecutiveImageBlocks(raw)
    }
}

internal fun splitMarkdownForIncrementalParse(markdown: String): Pair<String, String> {
    if (markdown.length < INCREMENTAL_SPLIT_MIN_LENGTH) {
        return "" to markdown
    }
    val step = IncrementalMarkdownSplitCursor().advance(markdown, finalizeTrailingLine = true)
    return if (step.safeSplit in 1 until markdown.length) {
        markdown.substring(0, step.safeSplit) to markdown.substring(step.safeSplit)
    } else {
        "" to markdown
    }
}

internal fun parseMarkdownBlocks(raw: String): List<MdBlockNode> {
    val extracted = extractMarkdownMath(raw)
    val doc = sharedMarkdownParser.parse(extracted.processedMarkdown) as? Document ?: return emptyList()
    return collectChildBlocks(doc, extracted)
}

private fun collectChildBlocks(
    parent: Node,
    extracted: ExtractedMarkdownMath,
): List<MdBlockNode> {
    val out = mutableListOf<MdBlockNode>()
    var cursor: Node? = parent.firstChild
    while (cursor != null) {
        when (val node = cursor) {
            is Heading -> out += MdBlockNode.HeadingBlock(
                level = node.level.coerceIn(1, 6),
                inlines = autolinkPlainInlines(
                    collectInlines(node, extracted, allowBlockSentinelMarker = false),
                ),
            )
            is Paragraph -> {
                val rawInlines = autolinkPlainInlines(
                    expandStandaloneMediaInlines(
                        collectInlines(node, extracted, allowBlockSentinelMarker = true),
                    ),
                )
                var currentInline = mutableListOf<MdInlineNode>()
                for (inline in rawInlines) {
                    when (inline) {
                        is MdInlineNode.BlockMathSentinel -> {
                            val trimmedParagraph = trimEdgeWhitespaceInlines(currentInline)
                            if (trimmedParagraph.isNotEmpty()) {
                                out += MdBlockNode.ParagraphBlock(trimmedParagraph)
                            }
                            currentInline = mutableListOf()
                            out += MdBlockNode.MathBlock(inline.latex)
                        }

                        is MdInlineNode.ImageRef -> {
                            val trimmedParagraph = trimEdgeWhitespaceInlines(currentInline)
                            if (trimmedParagraph.isNotEmpty()) {
                                out += MdBlockNode.ParagraphBlock(trimmedParagraph)
                            }
                            currentInline = mutableListOf()
                            out += MdBlockNode.ImageBlock(
                                source = inline.source,
                                alt = inline.alt,
                            )
                        }

                        is MdInlineNode.FileAttachmentRef -> {
                            val trimmedParagraph = trimEdgeWhitespaceInlines(currentInline)
                            if (trimmedParagraph.isNotEmpty()) {
                                out += MdBlockNode.ParagraphBlock(trimmedParagraph)
                            }
                            currentInline = mutableListOf()
                            out += MdBlockNode.FileAttachmentBlock(
                                source = inline.source,
                                label = inline.label,
                            )
                        }

                        else -> currentInline += inline
                    }
                }
                val trailingParagraph = trimEdgeWhitespaceInlines(currentInline)
                if (trailingParagraph.isNotEmpty()) {
                    out += MdBlockNode.ParagraphBlock(trailingParagraph)
                }
            }
            is FencedCodeBlock -> {
                val language = node.info?.trim()?.substringBefore(' ').orEmpty()
                val normalizedLang = language.lowercase(Locale.ROOT)
                val code = node.literal?.trimEnd('\n', '\r').orEmpty()
                val isClosedFence = (node.closingFenceLength ?: 0) > 0
                val diagramLanguage = if (normalizedLang in DIAGRAM_FENCE_LANGUAGES && isClosedFence) {
                    DiagramLanguage.fromFenceLanguage(normalizedLang)
                } else {
                    null
                }
                when {
                    normalizedLang in MATH_FENCE_LANGUAGES && code.isNotBlank() -> {
                        out += MdBlockNode.MathBlock(code)
                    }
                    diagramLanguage != null && code.isNotBlank() -> {
                        out += MdBlockNode.DiagramBlock(
                            language = diagramLanguage,
                            code = code,
                        )
                    }
                    normalizedLang in HTML_FENCE_LANGUAGES && isClosedFence && code.isNotBlank() -> {
                        out += MdBlockNode.HtmlPreviewBlock(
                            language = normalizedLang,
                            html = code,
                        )
                    }
                    else -> {
                        out += MdBlockNode.CodeBlock(
                            language = language,
                            code = code,
                        )
                    }
                }
            }
            is HtmlBlock -> {
                val rawHtml = node.literal?.trim().orEmpty()
                when {
                    rawHtml.isEmpty() ||
                        HTML_COMMENT_ONLY_REGEX.matches(rawHtml) ||
                        HTML_CLOSING_TAG_ONLY_REGEX.matches(rawHtml) -> Unit
                    HTML_HR_ONLY_REGEX.matches(rawHtml) -> {
                        out += MdBlockNode.DividerBlock
                    }
                    rawHtml.startsWith("<svg", ignoreCase = true) &&
                        DiagramSvgSanitizer.extractValidSvgOrNull(rawHtml) != null -> {
                        out += MdBlockNode.DiagramBlock(
                            language = DiagramLanguage.SVG,
                            code = rawHtml,
                        )
                    }
                    HTML_OPEN_TAG_REGEX.containsMatchIn(rawHtml) -> {
                        out += MdBlockNode.HtmlPreviewBlock(
                            language = "html",
                            html = rawHtml,
                        )
                    }
                }
            }
            is IndentedCodeBlock -> out += MdBlockNode.CodeBlock(
                language = "",
                code = node.literal?.trimEnd('\n', '\r').orEmpty(),
            )
            is BlockQuote -> out += MdBlockNode.QuoteBlock(
                children = collectChildBlocks(node, extracted),
            )
            is BulletList -> out += MdBlockNode.ListBlock(
                ordered = false,
                startNumber = 1,
                items = collectListItems(node, extracted),
            )
            is OrderedList -> out += MdBlockNode.ListBlock(
                ordered = true,
                startNumber = node.markerStartNumber ?: 1,
                items = collectListItems(node, extracted),
            )
            is TableBlock -> out += extractTableBlock(node, extracted)
            is ThematicBreak -> out += MdBlockNode.DividerBlock
            else -> {
                val fallback = collectChildBlocks(node, extracted)
                if (fallback.isNotEmpty()) {
                    out += fallback
                } else {
                    val inlineFallback = collectInlines(node, extracted, allowBlockSentinelMarker = false)
                    if (inlineFallback.isNotEmpty()) {
                        out += MdBlockNode.ParagraphBlock(inlineFallback)
                    }
                }
            }
        }
        cursor = cursor.next
    }
    return out
}

private fun collectListItems(
    listParent: Node,
    extracted: ExtractedMarkdownMath,
): List<List<MdBlockNode>> {
    val items = mutableListOf<List<MdBlockNode>>()
    var child = listParent.firstChild
    while (child != null) {
        if (child is ListItem) {
            items += collectChildBlocks(child, extracted)
        }
        child = child.next
    }
    return items
}

private fun extractTableBlock(
    table: TableBlock,
    extracted: ExtractedMarkdownMath,
): MdBlockNode.GfmTableBlock {
    val headers = mutableListOf<List<MdInlineNode>>()
    val bodyRows = mutableListOf<List<List<MdInlineNode>>>()

    var section = table.firstChild
    while (section != null) {
        when (section) {
            is TableHead -> {
                val firstRow = section.firstChild as? TableRow
                var cell = firstRow?.firstChild
                while (cell != null) {
                    if (cell is TableCell) {
                        headers += autolinkPlainInlines(
                            collectInlines(cell, extracted, allowBlockSentinelMarker = false),
                        )
                    }
                    cell = cell.next
                }
            }
            is TableBody -> {
                var row = section.firstChild
                while (row != null) {
                    if (row is TableRow) {
                        val cells = mutableListOf<List<MdInlineNode>>()
                        var cell = row.firstChild
                        while (cell != null) {
                            if (cell is TableCell) {
                                cells += autolinkPlainInlines(
                                    collectInlines(cell, extracted, allowBlockSentinelMarker = false),
                                )
                            }
                            cell = cell.next
                        }
                        bodyRows += cells
                    }
                    row = row.next
                }
            }
        }
        section = section.next
    }
    return MdBlockNode.GfmTableBlock(headers = headers, rows = bodyRows)
}

private fun collectInlines(
    parent: Node,
    extracted: ExtractedMarkdownMath,
    allowBlockSentinelMarker: Boolean,
): List<MdInlineNode> {
    val out = mutableListOf<MdInlineNode>()
    var cursor = parent.firstChild
    while (cursor != null) {
        when (val node = cursor) {
            is CmText -> {
                for (segment in splitTextByMathSentinels(node.literal.orEmpty(), extracted)) {
                    when {
                        segment.inlineFormula != null -> out += MdInlineNode.InlineMath(segment.inlineFormula!!)
                        segment.blockFormula != null -> {
                            out += if (allowBlockSentinelMarker) {
                                MdInlineNode.BlockMathSentinel(segment.blockFormula!!)
                            } else {
                                MdInlineNode.InlineMath(segment.blockFormula!!)
                            }
                        }
                        segment.text.isNotEmpty() -> out += MdInlineNode.Plain(segment.text)
                    }
                }
            }
            is SoftLineBreak -> out += MdInlineNode.Plain("\n")
            is HardLineBreak -> out += MdInlineNode.Plain("\n")
            is Code -> out += MdInlineNode.CodeSpan(node.literal.orEmpty())
            is StrongEmphasis -> out += MdInlineNode.Bold(collectInlines(node, extracted, allowBlockSentinelMarker = false))
            is Emphasis -> out += MdInlineNode.Italic(collectInlines(node, extracted, allowBlockSentinelMarker = false))
            is Strikethrough -> out += MdInlineNode.Strike(collectInlines(node, extracted, allowBlockSentinelMarker = false))
            is Link -> {
                val safeHttpUrl = GenUiSafetyFilter.sanitizeHttpUrl(node.destination)
                val mailtoDraft = if (safeHttpUrl == null) parseMailtoUri(node.destination) else null
                if (mailtoDraft != null) {
                    out += MdInlineNode.MailtoLink(
                        mailtoUri = buildCanonicalMailtoUri(mailtoDraft),
                        draft = mailtoDraft,
                        children = collectInlines(node, extracted, allowBlockSentinelMarker = false),
                    )
                } else {
                    out += MdInlineNode.SafeLink(
                        url = safeHttpUrl,
                        children = collectInlines(node, extracted, allowBlockSentinelMarker = false),
                    )
                }
            }
            is CmImage -> {
                val destination = node.destination?.trim().orEmpty()
                if (destination.isNotEmpty()) {
                    val alt = collectPlainText(node).ifBlank { node.title.orEmpty().trim() }
                    if (isNonImageMediaFileSource(destination)) {
                        out += MdInlineNode.FileAttachmentRef(
                            source = destination,
                            label = alt.ifBlank { extractMediaDisplayName(destination) },
                        )
                    } else {
                        out += MdInlineNode.ImageRef(source = destination, alt = alt)
                    }
                }
            }
            is HtmlInline -> {
                val literal = node.literal?.trim().orEmpty()
                when {
                    HTML_INLINE_BR_REGEX.matches(literal) -> out += MdInlineNode.Plain("\n")
                    else -> {
                        val anchorMatch = HTML_INLINE_A_OPEN_REGEX.matchEntire(literal)
                        if (anchorMatch != null) {
                            val href = anchorMatch.groupValues[1].ifEmpty {
                                anchorMatch.groupValues[2].ifEmpty { anchorMatch.groupValues[3] }
                            }
                            val innerNodes = mutableListOf<MdInlineNode>()
                            var scan = node.next
                            var foundClose = false
                            while (scan != null) {
                                if (scan is HtmlInline &&
                                    HTML_INLINE_A_CLOSE_REGEX.matches(scan.literal?.trim().orEmpty())
                                ) {
                                    foundClose = true
                                    break
                                }
                                innerNodes += collectSingleInline(scan, extracted, allowBlockSentinelMarker = false)
                                scan = scan.next
                            }
                            if (foundClose) {
                                val safeHttpUrl = GenUiSafetyFilter.sanitizeHttpUrl(href)
                                val mailtoDraft = if (safeHttpUrl == null) parseMailtoUri(href) else null
                                val linkChildren = innerNodes.ifEmpty { listOf(MdInlineNode.Plain(href)) }
                                when {
                                    mailtoDraft != null -> out += MdInlineNode.MailtoLink(
                                        mailtoUri = buildCanonicalMailtoUri(mailtoDraft),
                                        draft = mailtoDraft,
                                        children = linkChildren,
                                    )
                                    safeHttpUrl != null -> out += MdInlineNode.SafeLink(
                                        url = safeHttpUrl,
                                        children = linkChildren,
                                    )
                                    else -> out += innerNodes
                                }
                                cursor = scan
                            }
                        }
                    }
                }
            }
            else -> out += collectInlines(node, extracted, allowBlockSentinelMarker = false)
        }
        cursor = cursor.next
    }
    return out
}

private fun collectSingleInline(
    node: Node,
    extracted: ExtractedMarkdownMath,
    allowBlockSentinelMarker: Boolean,
): List<MdInlineNode> = when (node) {
    is CmText -> buildList {
        for (segment in splitTextByMathSentinels(node.literal.orEmpty(), extracted)) {
            when {
                segment.inlineFormula != null -> add(MdInlineNode.InlineMath(segment.inlineFormula!!))
                segment.blockFormula != null -> add(
                    if (allowBlockSentinelMarker) {
                        MdInlineNode.BlockMathSentinel(segment.blockFormula!!)
                    } else {
                        MdInlineNode.InlineMath(segment.blockFormula!!)
                    },
                )
                segment.text.isNotEmpty() -> add(MdInlineNode.Plain(segment.text))
            }
        }
    }
    is SoftLineBreak, is HardLineBreak -> listOf(MdInlineNode.Plain("\n"))
    is Code -> listOf(MdInlineNode.CodeSpan(node.literal.orEmpty()))
    is StrongEmphasis -> listOf(MdInlineNode.Bold(collectInlines(node, extracted, allowBlockSentinelMarker = false)))
    is Emphasis -> listOf(MdInlineNode.Italic(collectInlines(node, extracted, allowBlockSentinelMarker = false)))
    is Strikethrough -> listOf(MdInlineNode.Strike(collectInlines(node, extracted, allowBlockSentinelMarker = false)))
    is HtmlInline -> if (HTML_INLINE_BR_REGEX.matches(node.literal?.trim().orEmpty())) {
        listOf(MdInlineNode.Plain("\n"))
    } else {
        emptyList()
    }
    else -> collectInlines(node, extracted, allowBlockSentinelMarker = false)
}

internal fun autolinkPlainInlines(
    nodes: List<MdInlineNode>,
    insideLink: Boolean = false,
): List<MdInlineNode> {
    if (insideLink || nodes.isEmpty()) return nodes
    val out = ArrayList<MdInlineNode>(nodes.size)
    for (node in nodes) {
        when (node) {
            is MdInlineNode.Plain -> appendAutolinkedPlainText(node.text, out)
            is MdInlineNode.Bold -> out += MdInlineNode.Bold(autolinkPlainInlines(node.children, insideLink = false))
            is MdInlineNode.Italic -> out += MdInlineNode.Italic(autolinkPlainInlines(node.children, insideLink = false))
            is MdInlineNode.Strike -> out += MdInlineNode.Strike(autolinkPlainInlines(node.children, insideLink = false))
            is MdInlineNode.SafeLink,
            is MdInlineNode.MailtoLink,
            is MdInlineNode.CodeSpan,
            is MdInlineNode.InlineMath,
            is MdInlineNode.BlockMathSentinel,
            is MdInlineNode.ImageRef,
            is MdInlineNode.FileAttachmentRef,
            -> out += node
        }
    }
    return out
}

private fun appendAutolinkedPlainText(
    text: String,
    out: MutableList<MdInlineNode>,
) {
    if (!text.contains("http://", ignoreCase = true) && !text.contains("https://", ignoreCase = true)) {
        out += MdInlineNode.Plain(text)
        return
    }
    var cursor = 0
    for (match in BARE_URL_REGEX.findAll(text)) {
        val start = match.range.first
        if (start > cursor) {
            out += MdInlineNode.Plain(text.substring(cursor, start))
        }
        val raw = match.value
        val leadingChar = text.getOrNull(start - 1)
        val trimmed = trimUrlTrailingPunctuation(raw, leadingChar = leadingChar)
        val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(trimmed)
        if (safeUrl != null && trimmed.isNotEmpty()) {
            out += MdInlineNode.SafeLink(
                url = safeUrl,
                children = listOf(MdInlineNode.Plain(trimmed)),
            )
            if (trimmed.length < raw.length) {
                out += MdInlineNode.Plain(raw.substring(trimmed.length))
            }
        } else {
            out += MdInlineNode.Plain(raw)
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        out += MdInlineNode.Plain(text.substring(cursor))
    }
}

private val STANDALONE_MEDIA_LINE_REGEX = Regex("^\\s*MEDIA:\\s*(\\S.*?)\\s*$")

private val RASTER_IMAGE_EXTENSIONS: Set<String> = setOf(
    "png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "avif", "ico",
)

private val KNOWN_EXTERNAL_NON_IMAGE_EXTENSIONS: Set<String> = setOf(
    "xlsx", "xlsm", "xls", "ods", "csv", "tsv",
    "pdf", "doc", "docx", "odt", "rtf",
    "ppt", "pptx", "odp",
    "txt", "md", "markdown", "json", "yaml", "yml", "xml", "log",
    "zip", "tar", "gz", "tgz", "7z", "rar",
    "mp3", "wav", "m4a", "ogg", "opus", "flac", "aac",
    "mp4", "mov", "webm", "mkv",
    "svg", "ics", "vcf", "epub",
)

internal fun extractMediaEffectivePath(source: String): String {
    val trimmed = source.trim()
    if (trimmed.isEmpty()) return ""
    if (trimmed.startsWith("data:", ignoreCase = true)) return ""
    if (trimmed.startsWith("file:", ignoreCase = true)) {
        return AuthenticatedGatewayMediaLoader.localPathFromFileUri(trimmed)
            ?: trimmed.substringBefore('?').substringBefore('#')
    }
    val parsed = runCatching { trimmed.toUri() }.getOrNull()
    val parsedPath = parsed?.path.orEmpty()
    if (parsedPath.equals("/api/fs/download", ignoreCase = true) ||
        parsedPath.equals("/api/fs/read-data-url", ignoreCase = true) ||
        parsedPath.equals("/api/files/download", ignoreCase = true) ||
        parsedPath.equals("/api/media", ignoreCase = true)
    ) {
        val queryPath = parsed?.getQueryParameter("path")?.trim().orEmpty()
        if (queryPath.isNotEmpty()) return queryPath
    }
    if (trimmed.startsWith("/api/media/proxy", ignoreCase = true) ||
        parsedPath.equals("/api/media/proxy", ignoreCase = true)
    ) {
        val targetUrl = parsed?.getQueryParameter("url")?.trim().orEmpty()
        if (targetUrl.isNotEmpty()) return targetUrl.substringBefore('?').substringBefore('#')
    }
    return trimmed.substringBefore('?').substringBefore('#')
}

internal fun extractMediaDisplayName(source: String): String {
    val trimmed = source.trim()
    if (trimmed.startsWith("data:", ignoreCase = true)) {
        val mime = AuthenticatedGatewayMediaLoader.parseAnyDataUrlHeader(trimmed)?.first
        return sanitizeDownloadFileName(null, mime ?: "application/octet-stream")
    }
    val effectivePath = extractMediaEffectivePath(trimmed)
    val basename = effectivePath
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .trim()
    return basename.ifBlank { "attachment" }
}

internal fun hasRasterImageExtension(source: String): Boolean {
    val trimmed = source.trim()
    if (trimmed.startsWith("data:image/", ignoreCase = true)) {
        return !trimmed.startsWith("data:image/svg+xml", ignoreCase = true)
    }
    val effectivePath = extractMediaEffectivePath(trimmed)
    val basename = effectivePath.substringAfterLast('/').substringAfterLast('\\').trim()
    val dotIdx = basename.lastIndexOf('.')
    val ext = if (dotIdx in 1 until basename.lastIndex) {
        basename.substring(dotIdx + 1).lowercase(Locale.ROOT)
    } else {
        ""
    }
    return ext in RASTER_IMAGE_EXTENSIONS
}

internal fun isNonImageMediaFileSource(source: String): Boolean {
    val trimmed = source.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.startsWith("data:", ignoreCase = true)) {
        val mime = AuthenticatedGatewayMediaLoader.parseAnyDataUrlHeader(trimmed)?.first ?: return false
        return !mime.startsWith("image/") || mime == "image/svg+xml"
    }
    val parsed = runCatching { trimmed.toUri() }.getOrNull()
    val parsedPath = parsed?.path.orEmpty()
    val isDownloadEndpoint = parsedPath.equals("/api/fs/download", ignoreCase = true) ||
        parsedPath.equals("/api/files/download", ignoreCase = true)
    val isGatewayRoute = isDownloadEndpoint ||
        parsedPath.equals("/api/fs/read-data-url", ignoreCase = true) ||
        parsedPath.equals("/api/media", ignoreCase = true)
    val isExternalHttp = (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)) && !isGatewayRoute

    val effectivePath = extractMediaEffectivePath(trimmed)
    val basename = effectivePath.substringAfterLast('/').substringAfterLast('\\').trim()
    val dotIdx = basename.lastIndexOf('.')
    val ext = if (dotIdx in 1 until basename.lastIndex) {
        basename.substring(dotIdx + 1).lowercase(Locale.ROOT)
    } else {
        ""
    }
    val validExt = ext.isNotEmpty() && ext.length <= 12 && ext.all { it.isLetterOrDigit() }
    if (!validExt) {
        return isDownloadEndpoint
    }
    if (ext in RASTER_IMAGE_EXTENSIONS) {
        return false
    }
    return if (isExternalHttp) {
        ext in KNOWN_EXTERNAL_NON_IMAGE_EXTENSIONS
    } else {
        true
    }
}

private fun containsMediaTag(nodes: List<MdInlineNode>): Boolean = nodes.any { node ->
    when (node) {
        is MdInlineNode.Plain -> node.text.contains("MEDIA:")
        is MdInlineNode.CodeSpan -> node.code.contains("MEDIA:")
        is MdInlineNode.Bold -> containsMediaTag(node.children)
        is MdInlineNode.Italic -> containsMediaTag(node.children)
        is MdInlineNode.Strike -> containsMediaTag(node.children)
        else -> false
    }
}

private fun reconstructMediaLineText(
    nodes: List<MdInlineNode>,
    unwrapOuterEmphasis: Boolean,
): String? {
    if (nodes.isEmpty()) return null
    if (nodes.size == 1) {
        return when (val single = nodes[0]) {
            is MdInlineNode.Plain -> single.text
            is MdInlineNode.CodeSpan -> single.code
            is MdInlineNode.Bold -> if (unwrapOuterEmphasis) {
                reconstructMediaLineText(single.children, unwrapOuterEmphasis = false)
            } else {
                null
            }
            is MdInlineNode.Italic -> if (unwrapOuterEmphasis) {
                reconstructMediaLineText(single.children, unwrapOuterEmphasis = false)
            } else {
                null
            }
            is MdInlineNode.Strike -> {
                val inner = reconstructMediaLineText(single.children, unwrapOuterEmphasis = false) ?: return null
                "~$inner~"
            }
            else -> null
        }
    }
    val sb = StringBuilder()
    for (node in nodes) {
        when (node) {
            is MdInlineNode.Plain -> sb.append(node.text)
            is MdInlineNode.CodeSpan -> sb.append(node.code)
            is MdInlineNode.Italic -> {
                val inner = reconstructMediaLineText(node.children, unwrapOuterEmphasis = false) ?: return null
                sb.append('_').append(inner).append('_')
            }
            is MdInlineNode.Bold -> {
                val inner = reconstructMediaLineText(node.children, unwrapOuterEmphasis = false) ?: return null
                sb.append("__").append(inner).append("__")
            }
            is MdInlineNode.Strike -> {
                val inner = reconstructMediaLineText(node.children, unwrapOuterEmphasis = false) ?: return null
                sb.append('~').append(inner).append('~')
            }
            else -> return null
        }
    }
    return sb.toString()
}

private fun stripMatchingMediaDelimiters(rawPath: String): String {
    var path = rawPath.trim()
    while (path.length >= 2) {
        val first = path.first()
        val last = path.last()
        val matchingQuotes = (first == '"' && last == '"') ||
            (first == '\'' && last == '\'') ||
            (first == '`' && last == '`')
        if (!matchingQuotes) break
        path = path.substring(1, path.length - 1).trim()
    }
    return path
}

private fun expandStandaloneMediaInlines(inlines: List<MdInlineNode>): List<MdInlineNode> {
    if (!containsMediaTag(inlines)) {
        return inlines
    }
    val splitLines = mutableListOf<MdInlineNode>()
    for (node in inlines) {
        if (node is MdInlineNode.Plain && node.text.contains('\n')) {
            val parts = node.text.split('\n')
            parts.forEachIndexed { idx, part ->
                if (part.isNotEmpty()) splitLines += MdInlineNode.Plain(part)
                if (idx < parts.lastIndex) splitLines += MdInlineNode.Plain("\n")
            }
        } else {
            splitLines += node
        }
    }
    val result = mutableListOf<MdInlineNode>()
    var lineStart = 0
    while (lineStart < splitLines.size) {
        if ((splitLines[lineStart] as? MdInlineNode.Plain)?.text == "\n") {
            result += splitLines[lineStart]
            lineStart++
            continue
        }
        var lineEnd = lineStart
        while (lineEnd < splitLines.size && (splitLines[lineEnd] as? MdInlineNode.Plain)?.text != "\n") {
            lineEnd++
        }
        val lineNodes = splitLines.subList(lineStart, lineEnd)
        val candidateLine = reconstructMediaLineText(lineNodes, unwrapOuterEmphasis = true)
        val mediaMatch = candidateLine?.let { STANDALONE_MEDIA_LINE_REGEX.matchEntire(it) }
        val mediaPath = mediaMatch?.groupValues?.get(1)?.let(::stripMatchingMediaDelimiters)
        if (!mediaPath.isNullOrEmpty() && !mediaPath.contains("MEDIA:")) {
            if (isNonImageMediaFileSource(mediaPath)) {
                result += MdInlineNode.FileAttachmentRef(
                    source = mediaPath,
                    label = extractMediaDisplayName(mediaPath),
                )
            } else {
                result += MdInlineNode.ImageRef(source = mediaPath, alt = "Generated media")
            }
        } else {
            result.addAll(lineNodes)
        }
        lineStart = lineEnd
    }
    return result
}

private fun collectPlainText(node: Node): String {
    val sb = StringBuilder()
    var cursor = node.firstChild
    while (cursor != null) {
        when (cursor) {
            is CmText -> sb.append(cursor.literal.orEmpty())
            is Code -> sb.append(cursor.literal.orEmpty())
            is SoftLineBreak, is HardLineBreak -> sb.append(' ')
            else -> sb.append(collectPlainText(cursor))
        }
        cursor = cursor.next
    }
    return sb.toString().trim()
}

private fun trimEdgeWhitespaceInlines(inlines: List<MdInlineNode>): List<MdInlineNode> {
    val mutable = inlines.toMutableList()
    while (mutable.isNotEmpty()) {
        val first = mutable.first() as? MdInlineNode.Plain ?: break
        val trimmed = first.text.trimStart()
        if (trimmed.isEmpty()) {
            mutable.removeAt(0)
        } else {
            if (trimmed != first.text) mutable[0] = MdInlineNode.Plain(trimmed)
            break
        }
    }
    while (mutable.isNotEmpty()) {
        val last = mutable.last() as? MdInlineNode.Plain ?: break
        val trimmed = last.text.trimEnd()
        if (trimmed.isEmpty()) {
            mutable.removeAt(mutable.lastIndex)
        } else {
            if (trimmed != last.text) mutable[mutable.lastIndex] = MdInlineNode.Plain(trimmed)
            break
        }
    }
    return mutable
}

@Composable
private fun MarkdownBlockView(
    block: MdBlockNode,
    blockKey: String,
    metrics: ResolvedReadingMetrics,
    bodyFontFamily: FontFamily?,
    syntaxPalette: HyloSyntaxPalette,
    wrapCodeByDefault: Boolean,
    linkPreviewsEnabled: Boolean,
    onOpenUrl: (String) -> Unit,
    onOpenMailto: (EmailDraftPayload) -> Unit,
    onLinkLongPress: (MarkdownLinkActionTarget) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val linkColor = LocalHyloSemanticColors.current.link
    val proseLetterSpacing = if (metrics.letterSpacingEm > 0f) metrics.letterSpacingEm.em else 0.sp
    when (block) {
        is MdBlockNode.HeadingBlock -> {
            val annotated = remember(block.inlines, colorScheme, syntaxPalette, linkColor, metrics, onOpenUrl, onOpenMailto) {
                buildInlineAnnotatedString(
                    nodes = block.inlines,
                    colorScheme = colorScheme,
                    syntaxPalette = syntaxPalette,
                    linkColor = linkColor,
                    metrics = metrics,
                    onOpenUrl = onOpenUrl,
                    onOpenMailto = onOpenMailto,
                )
            }
            MarkdownInlineText(
                annotated = annotated,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = bodyFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = metrics.headingSizeSp(block.level).sp,
                    lineHeight = metrics.headingLineHeightSp(block.level).sp,
                    letterSpacing = proseLetterSpacing,
                ),
                color = colorScheme.onSurface,
                onLinkLongPress = onLinkLongPress,
                modifier = Modifier.semantics { heading() },
            )
        }

        is MdBlockNode.ParagraphBlock -> {
            val standaloneLongCode = block.inlines.singleOrNull() as? MdInlineNode.CodeSpan
            if (standaloneLongCode != null && standaloneLongCode.code.length > 28) {
                val isDark = colorScheme.surface.luminance() < 0.5f
                val chipBorder = if (isDark) {
                    Color.White.copy(alpha = 0.08f)
                } else {
                    colorScheme.outlineVariant.copy(alpha = 0.65f)
                }
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, chipBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val findHighlight = LocalChatFindHighlight.current
                    val highlightStyle = rememberChatFindHighlightSpanStyle(
                        isActiveMatchItem = findHighlight.isActiveMatchItem,
                    )
                    val codeText = remember(standaloneLongCode.code, findHighlight, highlightStyle) {
                        if (findHighlight.isActive) {
                            applyFindHighlights(standaloneLongCode.code, findHighlight.query, highlightStyle)
                        } else {
                            AnnotatedString(standaloneLongCode.code)
                        }
                    }
                    Text(
                        text = codeText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = HyloMonoFontFamily,
                            fontSize = metrics.inlineCodeSizeSp.sp,
                            lineHeight = metrics.codeBlockLineHeightSp.sp,
                        ),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            } else {
                val annotated = remember(block.inlines, colorScheme, syntaxPalette, linkColor, metrics, onOpenUrl, onOpenMailto) {
                    buildInlineAnnotatedString(
                        nodes = block.inlines,
                        colorScheme = colorScheme,
                        syntaxPalette = syntaxPalette,
                        linkColor = linkColor,
                        metrics = metrics,
                        onOpenUrl = onOpenUrl,
                        onOpenMailto = onOpenMailto,
                    )
                }
                MarkdownInlineText(
                    annotated = annotated,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = bodyFontFamily,
                        fontSize = metrics.bodySizeSp.sp,
                        lineHeight = metrics.bodyLineHeightSp.sp,
                        letterSpacing = proseLetterSpacing,
                    ),
                    color = colorScheme.onSurface,
                    onLinkLongPress = onLinkLongPress,
                )
            }
        }

        is MdBlockNode.CodeBlock -> {
            val emailDraft = remember(block.language, block.code) {
                parseEmailDraftBlock(block.language, block.code)
            }
            if (emailDraft != null) {
                EmailDraftCard(
                    draft = emailDraft,
                    cardKey = blockKey,
                )
            } else {
                MarkdownFencedCodeCard(
                    language = block.language,
                    code = block.code,
                    metrics = metrics,
                    syntaxPalette = syntaxPalette,
                    defaultWrapLines = wrapCodeByDefault,
                    copyTestTag = "${ChatTestTags.CHAT_CODE_COPY_PREFIX}$blockKey",
                    wrapTestTag = "${ChatTestTags.CHAT_CODE_WRAP_PREFIX}$blockKey",
                )
            }
        }

        is MdBlockNode.MathBlock -> {
            HyloMathBlockCard(
                latex = block.latex,
                copyTestTag = "${ChatTestTags.CHAT_MATH_COPY_PREFIX}$blockKey",
            )
        }

        is MdBlockNode.DiagramBlock -> {
            DiagramBlockCard(
                language = block.language,
                code = block.code,
                blockKey = blockKey,
                metrics = metrics,
                syntaxPalette = syntaxPalette,
            )
        }

        is MdBlockNode.HtmlPreviewBlock -> {
            HtmlPreviewCard(
                language = block.language,
                html = block.html,
                blockKey = blockKey,
                metrics = metrics,
                syntaxPalette = syntaxPalette,
                onOpenUrl = onOpenUrl,
            )
        }

        is MdBlockNode.QuoteBlock -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .clip(HyloShapeTokens.ExtraSmall)
                        .background(colorScheme.primary.copy(alpha = 0.6f)),
                )
                Column(modifier = Modifier.weight(1f)) {
                    block.children.forEachIndexed { idx, child ->
                        if (idx > 0) {
                            Spacer(modifier = Modifier.height(metrics.blockGapAfter(block.children[idx - 1], child).dp))
                        }
                        MarkdownBlockView(
                            block = child,
                            blockKey = "${blockKey}_q$idx",
                            metrics = metrics,
                            bodyFontFamily = bodyFontFamily,
                            syntaxPalette = syntaxPalette,
                            wrapCodeByDefault = wrapCodeByDefault,
                            linkPreviewsEnabled = linkPreviewsEnabled,
                            onOpenUrl = onOpenUrl,
                            onOpenMailto = onOpenMailto,
                            onLinkLongPress = onLinkLongPress,
                        )
                    }
                }
            }
        }

        is MdBlockNode.ListBlock -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(metrics.listItemGapDp.dp),
            ) {
                block.items.forEachIndexed { idx, itemBlocks ->
                    val marker = if (block.ordered) "${block.startNumber + idx}." else "•"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = marker,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = if (block.ordered) HyloMonoFontFamily else bodyFontFamily,
                                fontSize = metrics.bodySizeSp.sp,
                                lineHeight = metrics.bodyLineHeightSp.sp,
                                letterSpacing = if (block.ordered) 0.sp else proseLetterSpacing,
                            ),
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(min = 18.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(metrics.listItemGapDp.dp),
                        ) {
                            itemBlocks.forEachIndexed { childIdx, child ->
                                MarkdownBlockView(
                                    block = child,
                                    blockKey = "${blockKey}_li${idx}_$childIdx",
                                    metrics = metrics,
                                    bodyFontFamily = bodyFontFamily,
                                    syntaxPalette = syntaxPalette,
                                    wrapCodeByDefault = wrapCodeByDefault,
                                    linkPreviewsEnabled = linkPreviewsEnabled,
                                    onOpenUrl = onOpenUrl,
                                    onOpenMailto = onOpenMailto,
                                    onLinkLongPress = onLinkLongPress,
                                )
                            }
                        }
                    }
                }
            }
        }

        is MdBlockNode.GfmTableBlock -> {
            MarkdownGfmTableCard(
                table = block,
                blockKey = blockKey,
                metrics = metrics,
                bodyFontFamily = bodyFontFamily,
                syntaxPalette = syntaxPalette,
                copyTestTag = "${ChatTestTags.CHAT_TABLE_COPY_PREFIX}$blockKey",
                onOpenUrl = onOpenUrl,
                onOpenMailto = onOpenMailto,
                onLinkLongPress = onLinkLongPress,
            )
        }

        is MdBlockNode.ImageBlock -> {
            InlineMediaGalleryCard(
                images = remember(block) { listOf(block) },
                blockKey = blockKey,
                linkPreviewsEnabled = linkPreviewsEnabled,
            )
        }

        is MdBlockNode.ImageGalleryBlock -> {
            InlineMediaGalleryCard(
                images = block.images,
                blockKey = blockKey,
                linkPreviewsEnabled = linkPreviewsEnabled,
            )
        }

        is MdBlockNode.FileAttachmentBlock -> {
            InlineFileAttachmentCard(
                block = block,
                blockKey = blockKey,
                onOpenUrl = onOpenUrl,
            )
        }

        MdBlockNode.DividerBlock -> {
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
    }
}

private fun HttpUrl.matchesOrigin(other: HttpUrl?): Boolean =
    other != null &&
        scheme.equals(other.scheme, ignoreCase = true) &&
        host.equals(other.host, ignoreCase = true) &&
        port == other.port

internal fun isCrossOriginMarkdownMediaSource(
    source: String,
    pairedOriginUrl: String? = null,
): Boolean {
    val trimmed = source.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("data:", ignoreCase = true)) return false
    val pairedHttpUrl = pairedOriginUrl?.trim()?.toHttpUrlOrNull()
    if (trimmed.startsWith("/api/media/proxy", ignoreCase = true)) {
        val targetUrl = runCatching { trimmed.toUri().getQueryParameter("url")?.trim() }.getOrNull()
        val targetHttpUrl = targetUrl?.toHttpUrlOrNull() ?: return true
        return !targetHttpUrl.matchesOrigin(pairedHttpUrl)
    }
    if (trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("http://", ignoreCase = true)
    ) {
        val sourceHttpUrl = trimmed.toHttpUrlOrNull() ?: return true
        return !sourceHttpUrl.matchesOrigin(pairedHttpUrl)
    }
    return false
}

internal fun externalImageSourceLabel(source: String): String {
    val trimmed = source.trim()
    val candidate = if (trimmed.startsWith("/api/media/proxy", ignoreCase = true)) {
        runCatching { trimmed.toUri().getQueryParameter("url")?.trim() }.getOrNull().orEmpty()
    } else {
        trimmed
    }
    return candidate.toHttpUrlOrNull()?.host
        ?: trimmed.substringAfterLast('/').take(40).ifBlank { "External image" }
}

@Composable
private fun MarkdownFencedCodeCard(
    language: String,
    code: String,
    metrics: ResolvedReadingMetrics,
    syntaxPalette: HyloSyntaxPalette,
    defaultWrapLines: Boolean,
    copyTestTag: String,
    wrapTestTag: String,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    var copied by remember { mutableStateOf(false) }
    var wrapLines by remember(defaultWrapLines) { mutableStateOf(defaultWrapLines) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    val highlightedState = remember(code, language, syntaxPalette) {
        mutableStateOf(
            if (code.length <= 512) {
                syntaxHighlightCode(code = code, language = language, palette = syntaxPalette)
            } else {
                AnnotatedString(code)
            },
        )
    }
    LaunchedEffect(code, language, syntaxPalette) {
        if (code.length > 512) {
            highlightedState.value = withContext(Dispatchers.Default) {
                syntaxHighlightCode(code = code, language = language, palette = syntaxPalette)
            }
        }
    }
    val findHighlight = LocalChatFindHighlight.current
    val findHighlightStyle = rememberChatFindHighlightSpanStyle(
        isActiveMatchItem = findHighlight.isActiveMatchItem,
    )
    val highlighted = remember(highlightedState.value, findHighlight, findHighlightStyle) {
        if (findHighlight.isActive) {
            applyFindHighlights(highlightedState.value, findHighlight.query, findHighlightStyle)
        } else {
            highlightedState.value
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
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
                    text = language.ifBlank { stringResource(R.string.chat_markdown_code_fallback) },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { wrapLines = !wrapLines },
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(wrapTestTag),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.WrapText,
                            contentDescription = stringResource(
                                if (wrapLines) {
                                    R.string.chat_markdown_disable_wrap_cd
                                } else {
                                    R.string.chat_markdown_enable_wrap_cd
                                },
                            ),
                            tint = if (wrapLines) colorScheme.primary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    TextButton(
                        onClick = {
                            val clipboard =
                                context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Code block", code.replace("\u200B", "")))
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
                            text = stringResource(
                                if (copied) R.string.chat_markdown_copied else R.string.chat_markdown_copy,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            if (wrapLines) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                ) {
                    Text(
                        text = highlighted,
                        style = TextStyle(
                            fontFamily = HyloMonoFontFamily,
                            fontSize = metrics.codeBlockSizeSp.sp,
                            lineHeight = metrics.codeBlockLineHeightSp.sp,
                            color = colorScheme.onSurface,
                        ),
                        softWrap = true,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp),
                ) {
                    Text(
                        text = highlighted,
                        style = TextStyle(
                            fontFamily = HyloMonoFontFamily,
                            fontSize = metrics.codeBlockSizeSp.sp,
                            lineHeight = metrics.codeBlockLineHeightSp.sp,
                            color = colorScheme.onSurface,
                        ),
                        softWrap = false,
                    )
                }
            }
        }
    }
}

internal fun flattenMarkdownInlines(nodes: List<MdInlineNode>): String = buildString {
    for (node in nodes) {
        when (node) {
            is MdInlineNode.Plain -> append(node.text)
            is MdInlineNode.CodeSpan -> append(node.code)
            is MdInlineNode.InlineMath -> append(node.latex)
            is MdInlineNode.BlockMathSentinel -> append(node.latex)
            is MdInlineNode.ImageRef -> append(node.alt.ifBlank { node.source })
            is MdInlineNode.FileAttachmentRef -> append(node.label.ifBlank { extractMediaDisplayName(node.source) })
            is MdInlineNode.Bold -> append(flattenMarkdownInlines(node.children))
            is MdInlineNode.Italic -> append(flattenMarkdownInlines(node.children))
            is MdInlineNode.Strike -> append(flattenMarkdownInlines(node.children))
            is MdInlineNode.SafeLink -> append(flattenMarkdownInlines(node.children))
            is MdInlineNode.MailtoLink -> append(flattenMarkdownInlines(node.children))
        }
    }
}.replace('\n', ' ').trim()

internal fun shouldDefaultTableToStacked(
    columnCount: Int,
    maxWidthDp: Float,
): Boolean {
    if (columnCount < 3 || maxWidthDp <= 0f) return false
    val estimatedTableWidthDp = columnCount * 132f + (columnCount - 1) * 12f + 20f
    return estimatedTableWidthDp > maxWidthDp
}

internal fun formatGfmTableForClipboard(table: MdBlockNode.GfmTableBlock): String {
    val lines = ArrayList<String>(1 + table.rows.size)
    if (table.headers.isNotEmpty()) {
        lines += table.headers.joinToString("\t") { flattenMarkdownInlines(it) }
    }
    for (row in table.rows) {
        lines += row.joinToString("\t") { flattenMarkdownInlines(it) }
    }
    return lines.joinToString("\n")
}

@Composable
private fun MarkdownGfmTableCard(
    table: MdBlockNode.GfmTableBlock,
    blockKey: String,
    metrics: ResolvedReadingMetrics,
    bodyFontFamily: FontFamily?,
    syntaxPalette: HyloSyntaxPalette,
    copyTestTag: String,
    onOpenUrl: (String) -> Unit,
    onOpenMailto: (EmailDraftPayload) -> Unit,
    onLinkLongPress: (MarkdownLinkActionTarget) -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val calmerMotion = LocalHyloCalmerMotion.current
    val haptics = rememberHyloHaptics()
    var copied by remember { mutableStateOf(false) }
    var stackedView by rememberSaveable(blockKey) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }
    val colCount = maxOf(
        table.headers.size,
        table.rows.maxOfOrNull { it.size } ?: 0,
    ).coerceAtLeast(1)
    val scrollState = rememberScrollState()
    val stripeColor = colorScheme.onSurface.copy(alpha = 0.045f)
    val toggleTestTag = "${MarkdownErgonomicsTestTags.TABLE_LAYOUT_TOGGLE_PREFIX}$blockKey"
    val stackedContainerTag = "${MarkdownErgonomicsTestTags.TABLE_STACKED_CONTAINER_PREFIX}$blockKey"
    val gridContainerTag = "${MarkdownErgonomicsTestTags.TABLE_GRID_CONTAINER_PREFIX}$blockKey"

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = if (calmerMotion) snap() else HyloMotion.spatialFast(),
                ),
        ) {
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
                    text = if (table.rows.isNotEmpty()) {
                        pluralStringResource(
                            R.plurals.chat_markdown_table_rows,
                            table.rows.size,
                            table.rows.size,
                        )
                    } else {
                        stringResource(R.string.chat_markdown_table_label)
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (table.rows.isNotEmpty()) {
                        val tableLayoutToggleLabel = stringResource(
                            if (stackedView) {
                                R.string.chat_markdown_switch_table_view
                            } else {
                                R.string.chat_markdown_switch_stacked_view
                            },
                        )
                        Box(
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .clip(HyloShapeTokens.Full)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = tableLayoutToggleLabel,
                                ) {
                                    val next = !stackedView
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    stackedView = next
                                }
                                .testTag(toggleTestTag),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = HyloShapeTokens.Full,
                                color = if (stackedView) {
                                    colorScheme.secondaryContainer
                                } else {
                                    colorScheme.surfaceContainerHigh
                                },
                                contentColor = if (stackedView) {
                                    colorScheme.onSecondaryContainer
                                } else {
                                    colorScheme.onSurfaceVariant
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = if (stackedView) {
                                            Icons.Rounded.TableRows
                                        } else {
                                            Icons.Rounded.ViewAgenda
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = stringResource(
                                            if (stackedView) {
                                                R.string.chat_markdown_table_label
                                            } else {
                                                R.string.chat_markdown_table_stacked
                                            },
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                    }

                    TextButton(
                        onClick = {
                            copyPlainTextToClipboard(
                                context = context,
                                label = "Markdown table",
                                text = formatGfmTableForClipboard(table),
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
                            text = stringResource(
                                if (copied) R.string.chat_markdown_copied else R.string.chat_markdown_copy,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
            HorizontalDivider(color = colorScheme.outlineVariant)

            if (stackedView && table.rows.isNotEmpty()) {
                val headerLabels = remember(table.headers, colCount) {
                    List(colCount) { col ->
                        val raw = table.headers.getOrNull(col)?.let(::flattenMarkdownInlines).orEmpty()
                        raw.ifBlank { "Column ${col + 1}" }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp)
                        .testTag(stackedContainerTag),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    table.rows.forEachIndexed { rowIdx, rowCells ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("${stackedContainerTag}_row_$rowIdx"),
                            shape = HyloShapeTokens.Medium,
                            color = colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (col in 0 until colCount) {
                                    val cellNodes = rowCells.getOrNull(col).orEmpty()
                                    val linkColor = LocalHyloSemanticColors.current.link
                                    val annotatedValue = remember(
                                        cellNodes,
                                        colorScheme,
                                        syntaxPalette,
                                        linkColor,
                                        metrics,
                                        onOpenUrl,
                                        onOpenMailto,
                                    ) {
                                        if (cellNodes.isEmpty()) {
                                            AnnotatedString("—")
                                        } else {
                                            buildInlineAnnotatedString(
                                                nodes = cellNodes,
                                                colorScheme = colorScheme,
                                                syntaxPalette = syntaxPalette,
                                                linkColor = linkColor,
                                                metrics = metrics,
                                                onOpenUrl = onOpenUrl,
                                                onOpenMailto = onOpenMailto,
                                            )
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = headerLabels[col],
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.onSurfaceVariant,
                                        )
                                        MarkdownInlineText(
                                            annotated = annotatedValue,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontFamily = bodyFontFamily,
                                            ),
                                            color = colorScheme.onSurface,
                                            onLinkLongPress = onLinkLongPress,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .testTag(gridContainerTag),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(scrollState),
                    ) {
                        if (table.headers.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .background(colorScheme.surfaceContainer.copy(alpha = 0.65f))
                                    .padding(vertical = 8.dp, horizontal = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                for (col in 0 until colCount) {
                                    val cellNodes = table.headers.getOrNull(col).orEmpty()
                                    val linkColor = LocalHyloSemanticColors.current.link
                                    val annotatedCell = remember(
                                        cellNodes,
                                        colorScheme,
                                        syntaxPalette,
                                        linkColor,
                                        metrics,
                                        onOpenUrl,
                                        onOpenMailto,
                                    ) {
                                        buildInlineAnnotatedString(
                                            nodes = cellNodes,
                                            colorScheme = colorScheme,
                                            syntaxPalette = syntaxPalette,
                                            linkColor = linkColor,
                                            metrics = metrics,
                                            onOpenUrl = onOpenUrl,
                                            onOpenMailto = onOpenMailto,
                                        )
                                    }
                                    MarkdownInlineText(
                                        annotated = annotatedCell,
                                        style = MaterialTheme.typography.labelLargeEmphasized.copy(
                                            fontFamily = bodyFontFamily,
                                        ),
                                        color = colorScheme.onSurface,
                                        onLinkLongPress = onLinkLongPress,
                                        modifier = Modifier.width(132.dp),
                                    )
                                }
                            }
                            HorizontalDivider(color = colorScheme.outlineVariant)
                        }

                        table.rows.forEachIndexed { rowIdx, rowCells ->
                            if (rowIdx > 0) {
                                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))
                            }
                            Row(
                                modifier = Modifier
                                    .background(if (rowIdx % 2 == 1) stripeColor else Color.Transparent)
                                    .padding(vertical = 8.dp, horizontal = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                for (col in 0 until colCount) {
                                    val cellNodes = rowCells.getOrNull(col).orEmpty()
                                    val linkColor = LocalHyloSemanticColors.current.link
                                    val annotatedCell = remember(
                                        cellNodes,
                                        colorScheme,
                                        syntaxPalette,
                                        linkColor,
                                        metrics,
                                        onOpenUrl,
                                        onOpenMailto,
                                    ) {
                                        buildInlineAnnotatedString(
                                            nodes = cellNodes,
                                            colorScheme = colorScheme,
                                            syntaxPalette = syntaxPalette,
                                            linkColor = linkColor,
                                            metrics = metrics,
                                            onOpenUrl = onOpenUrl,
                                            onOpenMailto = onOpenMailto,
                                        )
                                    }
                                    MarkdownInlineText(
                                        annotated = annotatedCell,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = bodyFontFamily,
                                        ),
                                        color = colorScheme.onSurface,
                                        onLinkLongPress = onLinkLongPress,
                                        modifier = Modifier.width(132.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (scrollState.canScrollForward) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(20.dp)
                                .fillMaxHeight()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(Color.Transparent, colorScheme.surfaceContainerLow),
                                    ),
                                ),
                        )
                    }
                }
            }
        }
    }
}

private const val MARKDOWN_LINK_URL_TAG = "hylo_markdown_link_url"

@Immutable
internal data class MarkdownLinkActionTarget(
    val url: String,
    val label: String,
    val mailtoDraft: EmailDraftPayload? = null,
)

internal fun formatMarkdownLinkMenuTitle(target: MarkdownLinkActionTarget): Pair<String, String> {
    val host = target.url.toHttpUrlOrNull()?.host
        ?: target.mailtoDraft?.to?.firstOrNull()
        ?: target.url
    val title = target.label.trim().ifBlank { host }
    val subtitle = if (title.equals(host, ignoreCase = true)) target.url else host
    return title to subtitle
}

internal fun findMarkdownLinkTargets(annotated: AnnotatedString): List<MarkdownLinkActionTarget> {
    val ranges = annotated.getStringAnnotations(MARKDOWN_LINK_URL_TAG, 0, annotated.length)
    if (ranges.isEmpty()) return emptyList()
    val out = ArrayList<MarkdownLinkActionTarget>(ranges.size)
    val seen = HashSet<Pair<String, String>>()
    for (range in ranges) {
        val url = range.item
        val label = annotated.text.substring(range.start, range.end).trim()
        if (seen.add(url to label)) {
            val mailto = if (url.startsWith("mailto:", ignoreCase = true)) parseMailtoUri(url) else null
            out += MarkdownLinkActionTarget(
                url = url,
                label = label.ifBlank { url },
                mailtoDraft = mailto,
            )
        }
    }
    return out
}

internal fun findLinkTargetAtOffset(
    annotated: AnnotatedString,
    charOffset: Int,
): MarkdownLinkActionTarget? {
    if (annotated.isEmpty()) return null
    val clamped = charOffset.coerceIn(0, annotated.length)
    val matches = annotated.getStringAnnotations(MARKDOWN_LINK_URL_TAG, clamped, clamped)
    val range = matches.firstOrNull { clamped in it.start until it.end }
        ?: if (clamped > 0) {
            annotated.getStringAnnotations(MARKDOWN_LINK_URL_TAG, clamped - 1, clamped - 1)
                .firstOrNull { (clamped - 1) in it.start until it.end }
        } else {
            null
        }
        ?: return null

    val url = range.item
    val label = annotated.text.substring(range.start, range.end).trim()
    val mailto = if (url.startsWith("mailto:", ignoreCase = true)) parseMailtoUri(url) else null
    return MarkdownLinkActionTarget(
        url = url,
        label = label.ifBlank { url },
        mailtoDraft = mailto,
    )
}

private fun findLinkTargetAtPosition(
    layout: TextLayoutResult,
    annotated: AnnotatedString,
    position: Offset,
    slopPx: Float,
): MarkdownLinkActionTarget? {
    if (annotated.isEmpty() || layout.lineCount == 0) return null
    if (position.y < -slopPx || position.y > layout.size.height + slopPx) return null
    val line = layout.getLineForVerticalPosition(position.y.coerceIn(0f, layout.size.height.toFloat()))
    if (position.x < layout.getLineLeft(line) - slopPx || position.x > layout.getLineRight(line) + slopPx) {
        return null
    }
    val offset = layout.getOffsetForPosition(position)
    val candidateIndex = when {
        offset in 0 until annotated.length &&
            findLinkTargetAtOffset(annotated, offset) != null -> offset
        offset > 0 && findLinkTargetAtOffset(annotated, offset - 1) != null -> offset - 1
        else -> return null
    }
    val charBox = layout.getBoundingBox(candidateIndex)
    val withinBox = position.x in (charBox.left - slopPx)..(charBox.right + slopPx) &&
        position.y in (charBox.top - slopPx)..(charBox.bottom + slopPx)
    if (!withinBox) return null
    return findLinkTargetAtOffset(annotated, candidateIndex)
}

private fun copyPlainTextToClipboard(
    context: Context,
    label: String,
    text: String,
) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
        ?: (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text.replace("\u200B", "")))
}

@Composable
internal fun rememberChatFindHighlightSpanStyle(
    isActiveMatchItem: Boolean,
    onPrimaryContainerSurface: Boolean = false,
): SpanStyle {
    val colorScheme = MaterialTheme.colorScheme
    return remember(colorScheme, isActiveMatchItem, onPrimaryContainerSurface) {
        if (onPrimaryContainerSurface) {
            if (isActiveMatchItem) {
                SpanStyle(
                    background = colorScheme.primary,
                    color = colorScheme.onPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                SpanStyle(
                    background = colorScheme.primary.copy(alpha = 0.28f),
                    color = colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Medium,
                )
            }
        } else {
            if (isActiveMatchItem) {
                SpanStyle(
                    background = colorScheme.primaryContainer,
                    color = colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                SpanStyle(
                    background = colorScheme.primary.copy(alpha = 0.24f),
                    color = colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun MarkdownInlineText(
    annotated: AnnotatedString,
    style: TextStyle,
    color: Color,
    onLinkLongPress: (MarkdownLinkActionTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val findHighlight = LocalChatFindHighlight.current
    val findHighlightStyle = rememberChatFindHighlightSpanStyle(
        isActiveMatchItem = findHighlight.isActiveMatchItem,
    )
    val displayAnnotated = remember(annotated, findHighlight, findHighlightStyle) {
        if (findHighlight.isActive) {
            applyFindHighlights(annotated, findHighlight.query, findHighlightStyle)
        } else {
            annotated
        }
    }
    val links = remember(displayAnnotated) { findMarkdownLinkTargets(displayAnnotated) }
    if (links.isEmpty()) {
        Text(
            text = displayAnnotated,
            style = style,
            color = color,
            modifier = modifier,
        )
        return
    }

    val haptics = rememberHyloHaptics()
    val latestOnLinkLongPress by rememberUpdatedState(onLinkLongPress)
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    Text(
        text = displayAnnotated,
        style = style,
        color = color,
        onTextLayout = { textLayoutResult = it },
        modifier = modifier
            .semantics {
                customActions = links.map { link ->
                    CustomAccessibilityAction(label = "Link options: ${link.label}") {
                        latestOnLinkLongPress(link)
                        true
                    }
                }
            }
            .pointerInput(displayAnnotated) {
                awaitEachGesture {
                    val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                    val down = downEvent.changes.firstOrNull { it.changedToDownIgnoreConsumed() }
                        ?: return@awaitEachGesture
                    val layout = textLayoutResult ?: return@awaitEachGesture
                    val target = findLinkTargetAtPosition(
                        layout = layout,
                        annotated = displayAnnotated,
                        position = down.position,
                        slopPx = viewConfiguration.touchSlop,
                    ) ?: return@awaitEachGesture

                    if (downEvent.buttons.isSecondaryPressed) {
                        down.consume()
                        haptics(HyloHapticEvent.LONG_PRESS)
                        latestOnLinkLongPress(target)
                        return@awaitEachGesture
                    }

                    val downId = down.id
                    val downPosition = down.position
                    val touchSlop = viewConfiguration.touchSlop
                    val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis

                    var completedBeforeTimeout = false
                    withTimeoutOrNull(longPressTimeoutMs) {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == downId }
                            if (change == null || !change.pressed) {
                                completedBeforeTimeout = true
                                break
                            }
                            if ((change.position - downPosition).getDistance() > touchSlop) {
                                completedBeforeTimeout = true
                                break
                            }
                        }
                    }

                    if (!completedBeforeTimeout) {
                        haptics(HyloHapticEvent.LONG_PRESS)
                        latestOnLinkLongPress(target)
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                            if (event.changes.none { it.pressed }) break
                        }
                    }
                }
            },
    )
}

internal fun insertSeparatorSoftBreaks(code: String): String {
    if (code.length < 12) return code
    val out = StringBuilder(code.length + 8)
    for (i in code.indices) {
        val ch = code[i]
        out.append(ch)
        if (i + 1 >= code.length) continue
        val next = code[i + 1]
        if (next.isWhitespace()) continue
        val isSchemeColon = ch == ':' && code.startsWith("://", startIndex = i)
        val isSchemeSlash = ch == '/' && (
            (i >= 1 && code[i - 1] == ':') ||
                (i >= 2 && code[i - 2] == ':' && code[i - 1] == '/')
            )
        if (isSchemeColon || isSchemeSlash) continue
        if (ch == '/' || ch == '.' || ch == '_' || ch == '?' || ch == '&' || ch == ':') {
            out.append('\u200B')
        }
    }
    return out.toString()
}

private fun buildInlineAnnotatedString(
    nodes: List<MdInlineNode>,
    colorScheme: ColorScheme,
    syntaxPalette: HyloSyntaxPalette,
    linkColor: Color,
    metrics: ResolvedReadingMetrics,
    onOpenUrl: (String) -> Unit,
    onOpenMailto: (EmailDraftPayload) -> Unit = {},
): AnnotatedString = buildAnnotatedString {
    val inlineCodeInk = syntaxPalette.inlineCodeInk
    val linkInk = linkColor
    fun appendNodes(list: List<MdInlineNode>) {
        for (node in list) {
            when (node) {
                is MdInlineNode.Plain -> append(node.text)
                is MdInlineNode.CodeSpan -> {
                    val softBroken = insertSeparatorSoftBreaks(node.code)
                    if (node.code.length > 28) {
                        withStyle(
                            SpanStyle(
                                fontFamily = HyloMonoFontFamily,
                                fontSize = metrics.inlineCodeSizeSp.sp,
                                letterSpacing = 0.sp,
                                color = inlineCodeInk,
                            ),
                        ) {
                            append(softBroken)
                        }
                    } else {
                        withStyle(
                            SpanStyle(
                                fontFamily = HyloMonoFontFamily,
                                fontSize = metrics.inlineCodeSizeSp.sp,
                                letterSpacing = 0.sp,
                                background = syntaxPalette.inlineCodeBackground,
                                color = inlineCodeInk,
                            ),
                        ) {
                            append("\u2009$softBroken\u2009")
                        }
                    }
                }
                is MdInlineNode.InlineMath -> {
                    appendLatexInlineMath(
                        latex = node.latex,
                        mathColor = colorScheme.onSurface,
                        accentColor = colorScheme.primary,
                        baseFontSize = metrics.bodySizeSp.sp,
                    )
                }
                is MdInlineNode.ImageRef -> {
                    append(node.alt.ifBlank { node.source.substringAfterLast('/') })
                }
                is MdInlineNode.FileAttachmentRef -> {
                    append(node.label.ifBlank { extractMediaDisplayName(node.source) })
                }
                is MdInlineNode.BlockMathSentinel -> {
                    appendLatexInlineMath(
                        latex = node.latex,
                        mathColor = colorScheme.onSurface,
                        accentColor = colorScheme.primary,
                        baseFontSize = metrics.bodySizeSp.sp,
                    )
                }
                is MdInlineNode.Bold -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        appendNodes(node.children)
                    }
                }
                is MdInlineNode.Italic -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        appendNodes(node.children)
                    }
                }
                is MdInlineNode.Strike -> {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        appendNodes(node.children)
                    }
                }
                is MdInlineNode.SafeLink -> {
                    val safeUrl = node.url
                    if (safeUrl != null) {
                        val linkStart = length
                        val linkAnnotation = LinkAnnotation.Clickable(
                            tag = safeUrl,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkInk,
                                    textDecoration = TextDecoration.Underline,
                                    fontWeight = FontWeight.Medium,
                                ),
                            ),
                            linkInteractionListener = {
                                onOpenUrl(safeUrl)
                            },
                        )
                        withLink(linkAnnotation) {
                            appendNodes(node.children)
                        }
                        if (length > linkStart) {
                            addStringAnnotation(
                                tag = MARKDOWN_LINK_URL_TAG,
                                annotation = safeUrl,
                                start = linkStart,
                                end = length,
                            )
                        }
                    } else {
                        appendNodes(node.children)
                    }
                }
                is MdInlineNode.MailtoLink -> {
                    val linkStart = length
                    val linkAnnotation = LinkAnnotation.Clickable(
                        tag = node.mailtoUri,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkInk,
                                textDecoration = TextDecoration.Underline,
                                fontWeight = FontWeight.Medium,
                            ),
                        ),
                        linkInteractionListener = {
                            onOpenMailto(node.draft)
                        },
                    )
                    withLink(linkAnnotation) {
                        appendNodes(node.children)
                    }
                    if (length > linkStart) {
                        addStringAnnotation(
                            tag = MARKDOWN_LINK_URL_TAG,
                            annotation = node.mailtoUri,
                            start = linkStart,
                            end = length,
                        )
                    }
                }
            }
        }
    }
    appendNodes(nodes)
}

private enum class SyntaxLanguageFamily {
    DIFF,
    MARKUP,
    JSON,
    SQL,
    HASH_COMMENT,
    C_STYLE,
    GENERIC,
}

private fun classifySyntaxLanguage(language: String): SyntaxLanguageFamily =
    when (language.trim().lowercase(Locale.ROOT)) {
        "diff", "patch" -> SyntaxLanguageFamily.DIFF
        "html", "htm", "xml", "svg", "xhtml" -> SyntaxLanguageFamily.MARKUP
        "json", "jsonc", "json5" -> SyntaxLanguageFamily.JSON
        "sql", "sqlite", "postgres", "postgresql", "mysql", "psql" -> SyntaxLanguageFamily.SQL
        "py", "python", "sh", "bash", "zsh", "shell", "fish", "yaml", "yml", "toml",
        "rb", "ruby", "nix", "dockerfile", "makefile", "ini", "conf", "env", "properties",
        -> SyntaxLanguageFamily.HASH_COMMENT
        "kt", "kotlin", "java", "js", "javascript", "ts", "typescript", "jsx", "tsx",
        "c", "cpp", "cc", "cxx", "h", "hpp", "cs", "csharp", "go", "golang", "rs", "rust",
        "swift", "dart", "scala", "css", "scss", "php",
        -> SyntaxLanguageFamily.C_STYLE
        else -> SyntaxLanguageFamily.GENERIC
    }

private val SHELL_LANGUAGES = setOf("sh", "bash", "zsh", "shell", "fish")
private val YAML_LANGUAGES = setOf("yaml", "yml")
private val TOML_LANGUAGES = setOf("toml")
private val CSS_LANGUAGES = setOf("css", "scss")
private val C_PREPROCESSOR_DIRECTIVES = setOf(
    "include", "define", "ifdef", "ifndef", "endif", "else", "elif", "undef", "pragma", "error", "warning",
)

private val CODE_KEYWORDS = setOf(
    // Kotlin / Java / Scala / Swift / Dart
    "fun", "val", "var", "class", "object", "interface", "sealed", "data", "enum", "struct",
    "record", "typealias", "extends", "implements", "with", "mixin", "extension", "protocol",
    "package", "import", "export", "module", "namespace", "using", "public", "private",
    "protected", "internal", "open", "abstract", "final", "static", "override", "companion",
    "inline", "reified", "crossinline", "noinline", "suspend", "operator", "infix", "tailrec",
    "lateinit", "by", "get", "set", "init", "constructor", "super", "this", "self", "it",
    // Control flow
    "return", "if", "else", "when", "match", "switch", "case", "default", "for", "in", "is",
    "as", "while", "do", "break", "continue", "try", "catch", "finally", "throw", "throws",
    "defer", "guard", "yield", "where", "out",
    // JS / TS / Python / Rust / Go / Nix / Shell / Ruby
    "async", "await", "const", "let", "function", "typeof", "instanceof", "new", "delete",
    "void", "declare", "type", "def", "from", "lambda", "pass", "elif", "except", "raise",
    "and", "or", "not", "global", "nonlocal", "assert", "fn", "pub", "mut", "ref", "impl",
    "trait", "use", "mod", "crate", "unsafe", "move", "loop", "func", "go", "chan", "select",
    "range", "map", "make", "then", "fi", "done", "esac", "local", "readonly", "unset",
    "echo", "rec", "inherit", "end", "require", "begin", "rescue", "ensure", "elsif", "unless",
)

private val SQL_KEYWORDS = setOf(
    "select", "from", "where", "join", "inner", "left", "right", "full", "outer", "cross",
    "on", "as", "and", "or", "not", "in", "is", "like", "ilike", "between", "exists",
    "group", "by", "having", "order", "asc", "desc", "limit", "offset", "distinct", "union",
    "all", "insert", "into", "values", "update", "set", "delete", "create", "alter", "drop",
    "table", "index", "view", "trigger", "primary", "key", "foreign", "references", "unique",
    "default", "check", "constraint", "case", "when", "then", "else", "end", "begin",
    "commit", "rollback", "transaction", "with", "returning", "coalesce", "count", "sum",
    "avg", "min", "max", "cast",
)

private val CODE_CONSTANTS = setOf(
    "true", "false", "null", "nil", "None", "True", "False", "undefined", "NaN", "Infinity",
    "Unit", "Nothing",
)

private val CODE_PRIMITIVE_TYPES = setOf(
    "int", "long", "short", "byte", "float", "double", "boolean", "bool", "char", "string",
    "str", "bytes", "usize", "isize", "u8", "u16", "u32", "u64", "u128", "i8", "i16", "i32",
    "i64", "i128", "f32", "f64", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16",
    "uint32", "uint64", "rune", "any", "unknown", "never", "number", "bigint", "symbol",
    "dict", "list", "tuple", "set", "varchar", "text", "integer", "bigint", "real", "blob",
)

private fun isIdentStart(ch: Char): Boolean = ch.isLetter() || ch == '_'
private fun isIdentPart(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '_'
private fun isHexDigit(ch: Char): Boolean = ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'
private fun isPunctuationChar(ch: Char): Boolean =
    ch in "{}[]().,;:=>+-*/!?&|^~%<>"

private fun AnnotatedString.Builder.styleRange(
    start: Int,
    end: Int,
    color: Color,
    fontWeight: FontWeight = FontWeight.Normal,
    fontStyle: FontStyle = FontStyle.Normal,
) {
    if (end <= start) return
    addStyle(
        style = SpanStyle(
            color = color,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
        ),
        start = start,
        end = end,
    )
}

private fun scanLineEnd(code: String, start: Int): Int {
    val nl = code.indexOf('\n', startIndex = start)
    return if (nl == -1) code.length else nl
}

private fun scanQuotedString(
    code: String,
    start: Int,
    quote: Char,
    allowDoubleQuoteEscape: Boolean = false,
): Int {
    val n = code.length
    var i = start + 1
    while (i < n) {
        val c = code[i]
        if (c == '\\' && i + 1 < n) {
            i += 2
            continue
        }
        if (c == quote) {
            if (allowDoubleQuoteEscape && i + 1 < n && code[i + 1] == quote) {
                i += 2
                continue
            }
            return i + 1
        }
        if (quote != '`' && c == '\n') {
            return i
        }
        i++
    }
    return n
}

private fun scanTripleQuotedString(code: String, start: Int, quote: Char): Int {
    val n = code.length
    var i = start + 3
    while (i < n) {
        val c = code[i]
        if (c == '\\' && i + 1 < n) {
            i += 2
            continue
        }
        if (c == quote && i + 2 < n && code[i + 1] == quote && code[i + 2] == quote) {
            return i + 3
        }
        i++
    }
    return n
}

private fun scanBlockComment(code: String, start: Int): Int {
    val closeIdx = code.indexOf("*/", startIndex = start + 2)
    return if (closeIdx == -1) code.length else closeIdx + 2
}

private fun scanNumber(code: String, start: Int): Int {
    val n = code.length
    var i = start
    if (code[i] == '0' && i + 1 < n && (code[i + 1] == 'x' || code[i + 1] == 'X')) {
        i += 2
        while (i < n && (isHexDigit(code[i]) || code[i] == '_')) i++
        while (i < n && code[i] in "uUlL") i++
        return i
    }
    if (code[i] == '0' && i + 1 < n && (code[i + 1] == 'b' || code[i + 1] == 'B')) {
        i += 2
        while (i < n && (code[i] == '0' || code[i] == '1' || code[i] == '_')) i++
        while (i < n && code[i] in "uUlL") i++
        return i
    }
    while (i < n && (code[i].isDigit() || code[i] == '_')) i++
    if (i + 1 < n && code[i] == '.' && code[i + 1].isDigit()) {
        i++
        while (i < n && (code[i].isDigit() || code[i] == '_')) i++
    }
    if (i < n && (code[i] == 'e' || code[i] == 'E')) {
        var j = i + 1
        if (j < n && (code[j] == '+' || code[j] == '-')) j++
        if (j < n && code[j].isDigit()) {
            i = j
            while (i < n && (code[i].isDigit() || code[i] == '_')) i++
        }
    }
    while (i < n && code[i] in "fFdDlLuU") i++
    return i
}

private fun isHashHexColor(code: String, hashIndex: Int): Boolean {
    var i = hashIndex + 1
    var hexLen = 0
    while (i < code.length && isHexDigit(code[i])) {
        hexLen++
        i++
    }
    val endsCleanly = i >= code.length || !isIdentPart(code[i])
    return endsCleanly && (hexLen == 3 || hexLen == 4 || hexLen == 6 || hexLen == 8)
}

private fun isAtLineStartOrListPrefix(code: String, start: Int, allowYamlList: Boolean): Boolean {
    var j = start - 1
    while (j >= 0 && (code[j] == ' ' || code[j] == '\t')) j--
    if (j < 0 || code[j] == '\n') return true
    if (allowYamlList && code[j] == '-' && start - j >= 2) {
        var k = j - 1
        while (k >= 0 && (code[k] == ' ' || code[k] == '\t')) k--
        return k < 0 || code[k] == '\n'
    }
    return false
}

private fun nextHorizontalNonSpace(code: String, start: Int): Char? {
    var j = start
    while (j < code.length && (code[j] == ' ' || code[j] == '\t')) j++
    return if (j < code.length) code[j] else null
}

private fun AnnotatedString.Builder.highlightDiff(code: String, palette: HyloSyntaxPalette) {
    val n = code.length
    var lineStart = 0
    while (lineStart < n) {
        val lineEnd = scanLineEnd(code, lineStart)
        val first = code[lineStart]
        when {
            code.startsWith("@@", lineStart) -> {
                styleRange(lineStart, lineEnd, palette.annotation, fontWeight = FontWeight.SemiBold)
            }
            code.startsWith("+++", lineStart) ||
                code.startsWith("---", lineStart) ||
                code.startsWith("diff ", lineStart) ||
                code.startsWith("index ", lineStart) -> {
                styleRange(lineStart, lineEnd, palette.comment)
            }
            first == '+' -> {
                styleRange(lineStart, lineEnd, palette.diffAdded)
            }
            first == '-' -> {
                styleRange(lineStart, lineEnd, palette.diffRemoved)
            }
        }
        lineStart = if (lineEnd < n) lineEnd + 1 else n
    }
}

private fun AnnotatedString.Builder.highlightMarkup(code: String, palette: HyloSyntaxPalette) {
    val n = code.length
    var i = 0
    while (i < n) {
        if (code.startsWith("<!--", i)) {
            val closeIdx = code.indexOf("-->", startIndex = i + 4)
            val end = if (closeIdx == -1) n else closeIdx + 3
            styleRange(i, end, palette.comment, fontStyle = FontStyle.Italic)
            i = end
            continue
        }
        if (code[i] != '<') {
            i++
            continue
        }
        val bracketEnd = if (i + 1 < n && (code[i + 1] == '/' || code[i + 1] == '!' || code[i + 1] == '?')) {
            i + 2
        } else {
            i + 1
        }
        if (bracketEnd < n && (code[bracketEnd].isLetter() || code[bracketEnd] == '_')) {
            styleRange(i, bracketEnd, palette.punctuation)
            i = bracketEnd
            val nameStart = i
            while (i < n && (isIdentPart(code[i]) || code[i] == '-' || code[i] == ':')) i++
            styleRange(nameStart, i, palette.keyword, fontWeight = FontWeight.SemiBold)
            while (i < n) {
                val c = code[i]
                when {
                    c == '>' -> {
                        styleRange(i, i + 1, palette.punctuation)
                        i++
                        break
                    }
                    c == '/' && i + 1 < n && code[i + 1] == '>' -> {
                        styleRange(i, i + 2, palette.punctuation)
                        i += 2
                        break
                    }
                    c == '"' || c == '\'' -> {
                        val end = scanQuotedString(code, i, c)
                        styleRange(i, end, palette.string)
                        i = end
                    }
                    c == '=' -> {
                        styleRange(i, i + 1, palette.punctuation)
                        i++
                    }
                    isIdentStart(c) -> {
                        val attrStart = i
                        while (i < n && (isIdentPart(code[i]) || code[i] == '-' || code[i] == ':')) i++
                        val afterAttr = nextHorizontalNonSpace(code, i)
                        if (afterAttr == '=') {
                            styleRange(attrStart, i, palette.annotation)
                        }
                    }
                    else -> i++
                }
            }
        } else {
            i++
        }
    }
}

private fun AnnotatedString.Builder.highlightJson(code: String, palette: HyloSyntaxPalette) {
    val n = code.length
    var i = 0
    while (i < n) {
        val c = code[i]
        when {
            c == '/' && i + 1 < n && code[i + 1] == '/' -> {
                val end = scanLineEnd(code, i)
                styleRange(i, end, palette.comment, fontStyle = FontStyle.Italic)
                i = end
            }
            c == '/' && i + 1 < n && code[i + 1] == '*' -> {
                val end = scanBlockComment(code, i)
                styleRange(i, end, palette.comment, fontStyle = FontStyle.Italic)
                i = end
            }
            c == '"' || c == '\'' -> {
                val end = scanQuotedString(code, i, c)
                val isKey = c == '"' && nextHorizontalNonSpace(code, end) == ':'
                styleRange(i, end, if (isKey) palette.annotation else palette.string)
                i = end
            }
            c == '-' && i + 1 < n && code[i + 1].isDigit() -> {
                val end = scanNumber(code, i + 1)
                styleRange(i, end, palette.number)
                i = end
            }
            c.isDigit() -> {
                val end = scanNumber(code, i)
                styleRange(i, end, palette.number)
                i = end
            }
            isIdentStart(c) -> {
                val start = i
                while (i < n && isIdentPart(code[i])) i++
                val word = code.substring(start, i)
                if (word == "true" || word == "false" || word == "null") {
                    styleRange(start, i, palette.number)
                }
            }
            c in "{}[],:" -> {
                styleRange(i, i + 1, palette.punctuation)
                i++
            }
            else -> i++
        }
    }
}

internal fun syntaxHighlightCode(
    code: String,
    language: String = "",
    palette: HyloSyntaxPalette,
): AnnotatedString = buildAnnotatedString {
    append(code)
    if (code.isEmpty()) return@buildAnnotatedString

    val lang = language.trim().lowercase(Locale.ROOT)
    val family = classifySyntaxLanguage(lang)
    when (family) {
        SyntaxLanguageFamily.DIFF -> {
            highlightDiff(code, palette)
            return@buildAnnotatedString
        }
        SyntaxLanguageFamily.MARKUP -> {
            highlightMarkup(code, palette)
            return@buildAnnotatedString
        }
        SyntaxLanguageFamily.JSON -> {
            highlightJson(code, palette)
            return@buildAnnotatedString
        }
        else -> Unit
    }

    val isShell = lang in SHELL_LANGUAGES
    val isYaml = lang in YAML_LANGUAGES
    val isToml = lang in TOML_LANGUAGES
    val isCss = lang in CSS_LANGUAGES
    val allowSlashComments = family == SyntaxLanguageFamily.C_STYLE || family == SyntaxLanguageFamily.GENERIC
    val allowBlockComments = family == SyntaxLanguageFamily.C_STYLE ||
        family == SyntaxLanguageFamily.SQL ||
        family == SyntaxLanguageFamily.GENERIC
    val allowSqlLineComment = family == SyntaxLanguageFamily.SQL
    val allowHashComment = family == SyntaxLanguageFamily.HASH_COMMENT || family == SyntaxLanguageFamily.GENERIC
    val allowBacktickString = family != SyntaxLanguageFamily.SQL
    val allowCPreprocessor = family == SyntaxLanguageFamily.C_STYLE && !isCss

    val n = code.length
    var i = 0
    while (i < n) {
        val c = code[i]
        val prev = if (i > 0) code[i - 1] else '\n'

        // Line & block comments
        if (allowSlashComments && c == '/' && i + 1 < n && code[i + 1] == '/') {
            val end = scanLineEnd(code, i)
            styleRange(i, end, palette.comment, fontStyle = FontStyle.Italic)
            i = end
            continue
        }
        if (allowBlockComments && c == '/' && i + 1 < n && code[i + 1] == '*') {
            val end = scanBlockComment(code, i)
            styleRange(i, end, palette.comment, fontStyle = FontStyle.Italic)
            i = end
            continue
        }
        if (allowSqlLineComment && c == '-' && i + 1 < n && code[i + 1] == '-') {
            val end = scanLineEnd(code, i)
            styleRange(i, end, palette.comment, fontStyle = FontStyle.Italic)
            i = end
            continue
        }
        if (c == '#') {
            if (allowCPreprocessor && isAtLineStartOrListPrefix(code, i, allowYamlList = false)) {
                var j = i + 1
                while (j < n && isIdentPart(code[j])) j++
                val directive = code.substring(i + 1, j).lowercase(Locale.ROOT)
                if (directive in C_PREPROCESSOR_DIRECTIVES) {
                    styleRange(i, j, palette.annotation)
                    i = j
                    continue
                }
            }
            val startsHashComment = when {
                family == SyntaxLanguageFamily.HASH_COMMENT -> true
                allowHashComment && (prev == '\n' || prev == ' ' || prev == '\t') && !isHashHexColor(code, i) -> true
                else -> false
            }
            if (startsHashComment) {
                val end = scanLineEnd(code, i)
                styleRange(i, end, palette.comment, fontStyle = FontStyle.Italic)
                i = end
                continue
            }
        }

        // Triple & single/double/backtick strings
        if ((c == '"' || c == '\'') && i + 2 < n && code[i + 1] == c && code[i + 2] == c) {
            val end = scanTripleQuotedString(code, i, c)
            styleRange(i, end, palette.string)
            i = end
            continue
        }
        if (c == '"' || c == '\'' || (allowBacktickString && c == '`')) {
            val end = scanQuotedString(
                code = code,
                start = i,
                quote = c,
                allowDoubleQuoteEscape = family == SyntaxLanguageFamily.SQL && c == '\'',
            )
            styleRange(i, end, palette.string)
            i = end
            continue
        }

        // Annotations / decorators
        if (c == '@' && i + 1 < n && isIdentStart(code[i + 1])) {
            var j = i + 2
            while (j < n && isIdentPart(code[j])) j++
            styleRange(i, j, palette.annotation)
            i = j
            continue
        }

        // Shell variables and CLI flags
        if (isShell && c == '$' && i + 1 < n) {
            if (code[i + 1] == '{') {
                val close = code.indexOf('}', startIndex = i + 2)
                val end = if (close == -1) i + 2 else close + 1
                styleRange(i, end, palette.annotation)
                i = end
                continue
            } else if (isIdentStart(code[i + 1]) || code[i + 1].isDigit()) {
                var j = i + 2
                while (j < n && isIdentPart(code[j])) j++
                styleRange(i, j, palette.annotation)
                i = j
                continue
            }
        }
        if (isShell && c == '-' && (prev == '\n' || prev == ' ' || prev == '\t') && i + 1 < n) {
            if (code[i + 1] == '-' && i + 2 < n && isIdentStart(code[i + 2])) {
                var j = i + 3
                while (j < n && (isIdentPart(code[j]) || code[j] == '-')) j++
                styleRange(i, j, palette.annotation)
                i = j
                continue
            } else if (code[i + 1].isLetter()) {
                var j = i + 2
                while (j < n && (code[j].isLetterOrDigit())) j++
                if (j >= n || code[j].isWhitespace() || code[j] == '=' || code[j] == ')') {
                    styleRange(i, j, palette.annotation)
                    i = j
                    continue
                }
            }
        }

        // Numbers
        if (c.isDigit()) {
            val end = scanNumber(code, i)
            styleRange(i, end, palette.number)
            i = end
            continue
        }

        // Identifiers (keys, keywords, constants, types, functions)
        if (isIdentStart(c)) {
            val start = i
            val allowHyphenKey = (isYaml || isToml) && isAtLineStartOrListPrefix(code, start, allowYamlList = isYaml)
            i++
            while (i < n && (isIdentPart(code[i]) || (allowHyphenKey && code[i] == '-'))) i++
            if (allowHyphenKey) {
                val nextCh = nextHorizontalNonSpace(code, i)
                val isKey = (isYaml && nextCh == ':') || (isToml && (nextCh == '=' || nextCh == ':'))
                if (isKey) {
                    styleRange(start, i, palette.annotation)
                    continue
                }
            }
            val ident = code.substring(start, i)
            val isConstant = ident in CODE_CONSTANTS ||
                (family == SyntaxLanguageFamily.SQL && ident.lowercase(Locale.ROOT) in setOf("null", "true", "false"))
            val isKeyword = if (family == SyntaxLanguageFamily.SQL) {
                ident.lowercase(Locale.ROOT) in SQL_KEYWORDS
            } else {
                ident in CODE_KEYWORDS
            }
            when {
                isConstant -> {
                    styleRange(start, i, palette.number)
                }
                isKeyword -> {
                    styleRange(start, i, palette.keyword, fontWeight = FontWeight.SemiBold)
                }
                ident in CODE_PRIMITIVE_TYPES || (ident.first().isUpperCase() && ident.any { it.isLowerCase() }) -> {
                    styleRange(start, i, palette.type, fontWeight = FontWeight.Medium)
                }
                nextHorizontalNonSpace(code, i) == '(' -> {
                    styleRange(start, i, palette.function)
                }
            }
            continue
        }

        // Structural punctuation
        if (isPunctuationChar(c)) {
            styleRange(i, i + 1, palette.punctuation)
        }
        i++
    }
}
