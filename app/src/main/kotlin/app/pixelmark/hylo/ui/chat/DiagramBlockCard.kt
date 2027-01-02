package app.pixelmark.hylo.ui.chat

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.designsystem.color.HyloSyntaxPalette
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.ui.common.ArtifactSegmentedToggle
import app.pixelmark.hylo.ui.common.ArtifactToggleOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.math.roundToInt

object DiagramCardTestTags {
    const val CARD_PREFIX = "diagram_card_"
    const val TAB_DIAGRAM_PREFIX = "diagram_tab_diagram_"
    const val TAB_CODE_PREFIX = "diagram_tab_code_"
    const val COPY_PREFIX = "diagram_copy_"
    const val EXPAND_PREFIX = "diagram_expand_"
    const val SHARE_PREFIX = "diagram_share_"
    const val PREVIEW_IMAGE_PREFIX = "diagram_preview_"
    const val CODE_VIEW_PREFIX = "diagram_code_view_"
    const val LOADING_PREFIX = "diagram_loading_"
    const val ERROR_BANNER_PREFIX = "diagram_error_"
    const val RETRY_PREFIX = "diagram_retry_"
    const val LIGHTBOX = "diagram_lightbox"
    const val LIGHTBOX_CLOSE = "diagram_lightbox_close"
    const val LIGHTBOX_RESET = "diagram_lightbox_reset"
    const val LIGHTBOX_SAVE_PNG = "diagram_lightbox_save_png"
    const val LIGHTBOX_SHARE_PNG = "diagram_lightbox_share_png"
    const val LIGHTBOX_SHARE_SVG = "diagram_lightbox_share_svg"
}

private enum class DiagramCardMode {
    DIAGRAM,
    CODE,
}

private sealed interface DiagramUiState {
    data object Loading : DiagramUiState
    data class Ready(val rendered: RenderedDiagram) : DiagramUiState
    data class Failed(val message: String) : DiagramUiState
}

internal fun saveDiagramPngToShareCache(
    context: Context,
    pngBytes: ByteArray,
    suggestedName: String,
): Uri? = saveDiagramBytesToShareCache(
    context = context,
    bytes = pngBytes,
    ext = "png",
    suggestedName = suggestedName,
)

internal fun saveDiagramSvgToShareCache(
    context: Context,
    sanitizedSvg: String,
    suggestedName: String,
): Uri? = saveDiagramBytesToShareCache(
    context = context,
    bytes = sanitizedSvg.toByteArray(StandardCharsets.UTF_8),
    ext = "svg",
    suggestedName = suggestedName,
)

private fun saveDiagramBytesToShareCache(
    context: Context,
    bytes: ByteArray,
    ext: String,
    suggestedName: String,
): Uri? = runCatching {
    val dir = CameraCaptureStorage.sharedMediaDir(context)
    val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
    dir.listFiles()?.forEach { child ->
        if (child.isFile && child.lastModified() < cutoff) {
            runCatching { child.delete() }
        }
    }
    val safeStem = suggestedName
        .substringBeforeLast('.')
        .replace(Regex("[^A-Za-z0-9._-]"), "_")
        .trim('_', '.')
        .take(48)
        .ifBlank { "hylo_diagram" }
    val outFile = File(dir, "${safeStem}_${System.currentTimeMillis()}.$ext")
    outFile.writeBytes(bytes)
    FileProvider.getUriForFile(context, CameraCaptureStorage.fileProviderAuthority(context), outFile)
}.getOrNull()

internal fun saveDiagramPngToGallery(
    context: Context,
    pngBytes: ByteArray,
    suggestedName: String,
): Boolean = runCatching {
    val safeStem = suggestedName
        .substringBeforeLast('.')
        .replace(Regex("[^A-Za-z0-9._-]"), "_")
        .trim('_', '.')
        .take(48)
        .ifBlank { "hylo_diagram" }
    val displayName = "${safeStem}_${System.currentTimeMillis()}.png"
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Hylo")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
    try {
        resolver.openOutputStream(uri)?.use { stream ->
            stream.write(pngBytes)
        } ?: return@runCatching false
        val doneValues = ContentValues().apply {
            put(MediaStore.Images.Media.IS_PENDING, 0)
        }
        resolver.update(uri, doneValues, null, null)
        true
    } catch (err: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        throw err
    }
}.getOrDefault(false)

internal sealed interface DiagramExportResult {
    data object Success : DiagramExportResult
    data class Failure(val message: String) : DiagramExportResult
}

internal fun shareDiagramFile(
    context: Context,
    uri: Uri,
    mimeType: String,
    chooserTitle: String,
): Boolean {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try {
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

internal suspend fun exportDiagramPngToGallery(
    context: Context,
    pngBytes: ByteArray,
    suggestedName: String,
    saveToGallery: (Context, ByteArray, String) -> Boolean = ::saveDiagramPngToGallery,
    showToast: (Context, String) -> Unit = { ctx, msg ->
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
    },
): DiagramExportResult {
    val ok = withContext(Dispatchers.IO) {
        saveToGallery(context, pngBytes, suggestedName)
    }
    return if (ok) {
        showToast(context, "Saved to Pictures/Hylo")
        DiagramExportResult.Success
    } else {
        val message = "Couldn't save PNG to Photos"
        showToast(context, message)
        DiagramExportResult.Failure(message)
    }
}

internal suspend fun exportAndShareDiagramPng(
    context: Context,
    pngBytes: ByteArray,
    suggestedName: String,
    writeShareCache: (Context, ByteArray, String) -> Uri? = ::saveDiagramPngToShareCache,
    launchShare: (Context, Uri, String, String) -> Boolean = ::shareDiagramFile,
    showToast: (Context, String) -> Unit = { ctx, msg ->
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
    },
): DiagramExportResult {
    val uri = withContext(Dispatchers.IO) {
        writeShareCache(context, pngBytes, suggestedName)
    }
    if (uri == null) {
        val message = "Couldn't prepare PNG for sharing"
        showToast(context, message)
        return DiagramExportResult.Failure(message)
    }
    val launched = launchShare(context, uri, "image/png", "Share diagram PNG")
    return if (launched) {
        DiagramExportResult.Success
    } else {
        val message = "No app available to share diagram"
        showToast(context, message)
        DiagramExportResult.Failure(message)
    }
}

internal suspend fun exportAndShareDiagramSvg(
    context: Context,
    sanitizedSvg: String,
    suggestedName: String,
    writeShareCache: (Context, String, String) -> Uri? = ::saveDiagramSvgToShareCache,
    launchShare: (Context, Uri, String, String) -> Boolean = ::shareDiagramFile,
    showToast: (Context, String) -> Unit = { ctx, msg ->
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
    },
): DiagramExportResult {
    val uri = withContext(Dispatchers.IO) {
        writeShareCache(context, sanitizedSvg, suggestedName)
    }
    if (uri == null) {
        val message = "Couldn't prepare SVG for sharing"
        showToast(context, message)
        return DiagramExportResult.Failure(message)
    }
    val launched = launchShare(context, uri, "image/svg+xml", "Share diagram SVG")
    return if (launched) {
        DiagramExportResult.Success
    } else {
        val message = "No app available to share diagram"
        showToast(context, message)
        DiagramExportResult.Failure(message)
    }
}

/**
 * Pure-Compose inline diagram card for closed `mermaid` and `svg` fenced blocks.
 *
 * Mounts zero [android.webkit.WebView] instances inside the chat `LazyColumn`; rendering runs
 * offscreen through [LocalDiagramRenderer] (defaulting to [HeadlessWebViewDiagramRenderer]) and
 * displays cached theme-matched preview bitmaps.
 */
@Composable
internal fun DiagramBlockCard(
    language: DiagramLanguage,
    code: String,
    blockKey: String,
    metrics: ResolvedReadingMetrics,
    syntaxPalette: HyloSyntaxPalette,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val colorScheme = MaterialTheme.colorScheme
    val isDarkTheme = colorScheme.background.luminance() < 0.5f
    val scope = rememberCoroutineScope()
    val renderer = LocalDiagramRenderer.current ?: remember(context.applicationContext) {
        HeadlessWebViewDiagramRenderer.getInstance(context.applicationContext)
    }

    var mode by rememberSaveable(blockKey) { mutableStateOf(DiagramCardMode.DIAGRAM) }
    var copied by remember { mutableStateOf(false) }
    var retryNonce by remember { mutableIntStateOf(0) }
    var showLightbox by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    val highlightedState = remember(code, language, syntaxPalette) {
        mutableStateOf(
            if (code.length <= 512) {
                syntaxHighlightCode(code = code, language = language.fenceTag, palette = syntaxPalette)
            } else {
                AnnotatedString(code)
            },
        )
    }
    LaunchedEffect(code, language, syntaxPalette) {
        if (code.length > 512) {
            highlightedState.value = withContext(Dispatchers.Default) {
                syntaxHighlightCode(code = code, language = language.fenceTag, palette = syntaxPalette)
            }
        }
    }
    val highlighted = highlightedState.value

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val viewportWidthPx = remember(maxWidth, density) {
            with(density) { maxWidth.toPx().roundToInt() }.coerceIn(240, 2048)
        }
        val cacheKey = remember(language, code, viewportWidthPx, isDarkTheme) {
            DiagramCacheKey.create(
                language = language,
                source = code,
                viewportWidthPx = viewportWidthPx,
                isDarkTheme = isDarkTheme,
            )
        }

        val initialCached = remember(renderer, cacheKey) { renderer.getCached(cacheKey) }
        var uiState by remember(renderer, cacheKey) {
            mutableStateOf<DiagramUiState>(
                if (initialCached != null) {
                    DiagramUiState.Ready(initialCached)
                } else {
                    DiagramUiState.Loading
                },
            )
        }

        LaunchedEffect(renderer, cacheKey, retryNonce) {
            val forceRefresh = retryNonce > 0
            if (!forceRefresh) {
                val cached = renderer.getCached(cacheKey)
                if (cached != null) {
                    uiState = DiagramUiState.Ready(cached)
                    return@LaunchedEffect
                }
            }
            uiState = DiagramUiState.Loading
            uiState = when (
                val result = renderer.render(
                    language = language,
                    source = code,
                    viewportWidthPx = viewportWidthPx,
                    isDarkTheme = isDarkTheme,
                    forceRefresh = forceRefresh,
                )
            ) {
                is DiagramRenderResult.Success -> DiagramUiState.Ready(result.diagram)
                is DiagramRenderResult.Error -> DiagramUiState.Failed(result.message)
            }
        }

        val readyDiagram = (uiState as? DiagramUiState.Ready)?.rendered

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${DiagramCardTestTags.CARD_PREFIX}$blockKey"),
            shape = HyloShapeTokens.Medium,
            color = colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header bar: language label, Diagram | Code segmented toggle, Copy icon button.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorScheme.surfaceContainerLow)
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = language.fenceTag,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ArtifactSegmentedToggle(
                            options = listOf(
                                ArtifactToggleOption(
                                    value = DiagramCardMode.DIAGRAM,
                                    label = "Diagram",
                                    testTag = "${DiagramCardTestTags.TAB_DIAGRAM_PREFIX}$blockKey",
                                ),
                                ArtifactToggleOption(
                                    value = DiagramCardMode.CODE,
                                    label = "Code",
                                    testTag = "${DiagramCardTestTags.TAB_CODE_PREFIX}$blockKey",
                                ),
                            ),
                            selectedValue = mode,
                            onSelect = { mode = it },
                        )
                        IconButton(
                            onClick = {
                                val clipboard =
                                    context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText("${language.fenceTag} diagram", code),
                                )
                                copied = true
                            },
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag("${DiagramCardTestTags.COPY_PREFIX}$blockKey"),
                        ) {
                            Icon(
                                imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(
                                    if (copied) {
                                        R.string.chat_diagram_copied_source_cd
                                    } else {
                                        R.string.chat_diagram_copy_source_cd
                                    },
                                ),
                                tint = if (copied) colorScheme.tertiary else colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = colorScheme.outlineVariant)

                // Body: Diagram preview (with loading/error fallback) or Code view.
                when (mode) {
                    DiagramCardMode.CODE -> {
                        DiagramSourceCodeBody(
                            highlighted = highlighted,
                            metrics = metrics,
                            blockKey = blockKey,
                        )
                    }

                    DiagramCardMode.DIAGRAM -> {
                        when (val state = uiState) {
                            DiagramUiState.Loading -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 132.dp)
                                        .background(colorScheme.surfaceContainerHigh.copy(alpha = 0.5f))
                                        .padding(16.dp)
                                        .testTag("${DiagramCardTestTags.LOADING_PREFIX}$blockKey"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        HyloLoadingIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = colorScheme.primary,
                                            contentDescription = stringResource(
                                                R.string.chat_diagram_rendering_cd,
                                                language.fenceTag,
                                            ),
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.chat_diagram_rendering,
                                                language.fenceTag,
                                            ),
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = HyloMonoFontFamily,
                                            ),
                                            color = colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            is DiagramUiState.Ready -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(colorScheme.surfaceContainerHigh.copy(alpha = 0.5f))
                                        .clickable(
                                            onClickLabel = stringResource(R.string.chat_diagram_expand_cd),
                                            onClick = { showLightbox = true },
                                        )
                                        .padding(horizontal = 16.dp, vertical = 20.dp)
                                        .testTag("${DiagramCardTestTags.PREVIEW_IMAGE_PREFIX}$blockKey"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        bitmap = state.rendered.bitmap,
                                        contentDescription = stringResource(
                                            R.string.chat_diagram_rendered_cd,
                                            language.fenceTag,
                                        ),
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 80.dp, max = 360.dp),
                                    )
                                }
                            }

                            is DiagramUiState.Failed -> {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(colorScheme.errorContainer)
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("${DiagramCardTestTags.ERROR_BANNER_PREFIX}$blockKey"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = colorScheme.onErrorContainer,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = state.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onErrorContainer,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            onClick = { retryNonce++ },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            colors = ButtonDefaults.textButtonColors(
                                                contentColor = colorScheme.onErrorContainer,
                                            ),
                                            modifier = Modifier.testTag("${DiagramCardTestTags.RETRY_PREFIX}$blockKey"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = stringResource(R.string.chat_diagram_retry),
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        }
                                    }
                                    DiagramSourceCodeBody(
                                        highlighted = highlighted,
                                        metrics = metrics,
                                        blockKey = blockKey,
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = colorScheme.outlineVariant)

                // Compact footer row: "Tap to zoom" + Expand + Share/Export menu.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorScheme.surfaceContainerLow)
                        .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val footerHint = when {
                        mode == DiagramCardMode.CODE -> stringResource(R.string.chat_diagram_footer_source)
                        readyDiagram != null -> stringResource(R.string.chat_diagram_footer_zoom)
                        uiState is DiagramUiState.Failed -> stringResource(R.string.chat_diagram_footer_failed)
                        else -> stringResource(R.string.chat_diagram_footer_preparing)
                    }
                    Text(
                        text = footerHint,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconButton(
                            onClick = { if (readyDiagram != null) showLightbox = true },
                            enabled = readyDiagram != null,
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag("${DiagramCardTestTags.EXPAND_PREFIX}$blockKey"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInFull,
                                contentDescription = stringResource(R.string.chat_diagram_expand_cd),
                                tint = if (readyDiagram != null) {
                                    colorScheme.onSurfaceVariant
                                } else {
                                    colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { if (readyDiagram != null) showExportMenu = true },
                                enabled = readyDiagram != null,
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag("${DiagramCardTestTags.SHARE_PREFIX}$blockKey"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = stringResource(R.string.chat_diagram_share_cd),
                                    tint = if (readyDiagram != null) {
                                        colorScheme.onSurfaceVariant
                                    } else {
                                        colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            HyloSegmentedDropdownMenu(
                                expanded = showExportMenu && readyDiagram != null,
                                onDismissRequest = { showExportMenu = false },
                            ) {
                                HyloSegmentedMenuItem(
                                    text = stringResource(R.string.chat_diagram_share_png),
                                    icon = Icons.Rounded.Image,
                                    onClick = {
                                        showExportMenu = false
                                        val diagram = readyDiagram ?: return@HyloSegmentedMenuItem
                                        scope.launch {
                                            exportAndShareDiagramPng(
                                                context = context,
                                                pngBytes = diagram.pngBytes,
                                                suggestedName = "hylo_${language.fenceTag}",
                                            )
                                        }
                                    },
                                )
                                HyloSegmentedMenuItem(
                                    text = stringResource(R.string.chat_diagram_share_svg),
                                    icon = Icons.Rounded.Code,
                                    onClick = {
                                        showExportMenu = false
                                        val diagram = readyDiagram ?: return@HyloSegmentedMenuItem
                                        scope.launch {
                                            exportAndShareDiagramSvg(
                                                context = context,
                                                sanitizedSvg = diagram.sanitizedSvg,
                                                suggestedName = "hylo_${language.fenceTag}",
                                            )
                                        }
                                    },
                                )
                                HyloSegmentedMenuItem(
                                    text = stringResource(R.string.chat_diagram_save_png_photos),
                                    icon = Icons.Rounded.Download,
                                    onClick = {
                                        showExportMenu = false
                                        val diagram = readyDiagram ?: return@HyloSegmentedMenuItem
                                        scope.launch {
                                            exportDiagramPngToGallery(
                                                context = context,
                                                pngBytes = diagram.pngBytes,
                                                suggestedName = "hylo_${language.fenceTag}",
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showLightbox && readyDiagram != null) {
            DiagramLightboxDialog(
                diagram = readyDiagram,
                title = language.fenceTag,
                onDismiss = { showLightbox = false },
            )
        }
    }
}

@Composable
private fun DiagramSourceCodeBody(
    highlighted: AnnotatedString,
    metrics: ResolvedReadingMetrics,
    blockKey: String,
) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(colorScheme.surfaceContainerLowest)
            .horizontalScroll(rememberScrollState())
            .padding(14.dp)
            .testTag("${DiagramCardTestTags.CODE_VIEW_PREFIX}$blockKey"),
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

/**
 * Fullscreen interactive diagram viewer modeled on [ChatMediaGalleryLightboxDialog]
 * with pinch-to-zoom, drag-to-pan, Reset view, and SVG/PNG export via [FileProvider].
 */
@Composable
internal fun DiagramLightboxDialog(
    diagram: RenderedDiagram,
    title: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var savedRecently by remember { mutableStateOf(false) }

    LaunchedEffect(savedRecently) {
        if (savedRecently) {
            delay(1_500L)
            savedRecently = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.surface)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag(DiagramCardTestTags.LIGHTBOX),
        ) {
            // Top bar: title, zoom percentage, reset view, and close button.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title.ifBlank { stringResource(R.string.chat_diagram_fallback_title) },
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.chat_diagram_zoom_percent, (scale * 100f).roundToInt()),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                    color = colorScheme.onSurfaceVariant,
                )
                IconButton(
                    onClick = {
                        scale = 1f
                        offset = Offset.Zero
                    },
                    colors = IconButtonDefaults.iconButtonColors(contentColor = colorScheme.onSurface),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(DiagramCardTestTags.LIGHTBOX_RESET),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = stringResource(R.string.chat_diagram_reset_view_cd),
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    colors = IconButtonDefaults.iconButtonColors(contentColor = colorScheme.onSurface),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(DiagramCardTestTags.LIGHTBOX_CLOSE),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.chat_diagram_close_viewer_cd),
                    )
                }
            }

            // Interactive zoom/pan canvas.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.2f
                                }
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(0.5f, 5f)
                            scale = nextScale
                            offset = if (nextScale <= 1.01f && zoom < 1f) {
                                Offset.Zero
                            } else {
                                offset + pan
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = diagram.bitmap,
                    contentDescription = stringResource(R.string.chat_diagram_fullscreen_cd, title),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            }

            HorizontalDivider(thickness = 1.dp, color = colorScheme.outlineVariant)

            // Bottom export controls: Save PNG, Share PNG, Share SVG.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = {
                        scope.launch {
                            val result = exportDiagramPngToGallery(
                                context = context,
                                pngBytes = diagram.pngBytes,
                                suggestedName = "hylo_$title",
                            )
                            if (result is DiagramExportResult.Success) {
                                savedRecently = true
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurface),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(DiagramCardTestTags.LIGHTBOX_SAVE_PNG),
                ) {
                    Icon(
                        imageVector = if (savedRecently) Icons.Rounded.Check else Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (savedRecently) R.string.chat_diagram_saved else R.string.chat_diagram_save_png,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                TextButton(
                    onClick = {
                        scope.launch {
                            exportAndShareDiagramPng(
                                context = context,
                                pngBytes = diagram.pngBytes,
                                suggestedName = "hylo_$title",
                            )
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurface),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(DiagramCardTestTags.LIGHTBOX_SHARE_PNG),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.chat_diagram_png_label),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                TextButton(
                    onClick = {
                        scope.launch {
                            exportAndShareDiagramSvg(
                                context = context,
                                sanitizedSvg = diagram.sanitizedSvg,
                                suggestedName = "hylo_$title",
                            )
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurface),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(DiagramCardTestTags.LIGHTBOX_SHARE_SVG),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.chat_diagram_svg_label),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}
