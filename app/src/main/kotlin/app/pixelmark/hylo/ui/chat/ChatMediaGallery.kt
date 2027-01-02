package app.pixelmark.hylo.ui.chat

import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import java.util.Locale
import kotlin.math.abs

/**
 * Horizontal touch swipe gesture for inline & fullscreen image galleries that yields vertical
 * drags to the parent chat `LazyColumn` and yields multi-touch gestures to pinch/zoom viewers.
 */
@Composable
internal fun Modifier.galleryHorizontalSwipe(
    enabled: () -> Boolean,
    onStep: (Int) -> Unit,
): Modifier {
    val canSwipe by rememberUpdatedState(enabled)
    val latestOnStep by rememberUpdatedState(onStep)
    val leftSwipeStep = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    return pointerInput(leftSwipeStep) {
        val swipeDistance = 48.dp.toPx()
        val flickDistance = 24.dp.toPx()
        val flickSpeed = 800.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
            if (!canSwipe() || down.type != PointerType.Touch) return@awaitEachGesture
            val velocityTracker = VelocityTracker()
            velocityTracker.addPosition(down.uptimeMillis, down.position)
            var horizontal = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Main).changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed || !canSwipe()) break
                val distance = change.position - down.position
                velocityTracker.addPosition(change.uptimeMillis, change.position)
                if (!change.pressed) {
                    if (horizontal) {
                        change.consume()
                        val speed = velocityTracker.calculateVelocity()
                        val isFlick = abs(distance.x) >= flickDistance &&
                            abs(speed.x) >= flickSpeed &&
                            abs(speed.x) > abs(speed.y) &&
                            speed.x * distance.x > 0f
                        if (abs(distance.x) >= swipeDistance || isFlick) {
                            latestOnStep(if (distance.x < 0f) leftSwipeStep else -leftSwipeStep)
                        }
                    }
                    break
                }
                if (!horizontal && distance.getDistance() >= viewConfiguration.touchSlop) {
                    if (abs(distance.x) <= abs(distance.y)) break
                    horizontal = true
                }
                if (horizontal) change.consume()
            }
        }
    }
}

/**
 * Centered, conversation-fitted inline media preview card for one or more consecutive reply images:
 * - Supports horizontal touch swipe and a compact thumbnail strip when 2+ images are present.
 * - Keeps Save and Share actions in a clean hairline footer below the preview instead of overlaying
 *   controls on top of the image.
 */
@Composable
internal fun InlineMediaGalleryCard(
    images: List<MdBlockNode.ImageBlock>,
    blockKey: String,
    linkPreviewsEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    if (images.isEmpty()) return
    val mediaLoader = LocalGatewayMediaLoader.current
    val mediaScope = LocalGatewayMediaScope.current
    val pairedOriginUrl = LocalPairedGatewayOrigin.current
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedIndex by remember(blockKey) { mutableIntStateOf(0) }
    val safeIndex = selectedIndex.coerceIn(0, images.lastIndex)
    val activeBlock = images[safeIndex]

    val loadedBySource = remember(mediaLoader, mediaScope) {
        mutableStateMapOf<String, DecodedGatewayMedia?>()
    }
    val loadingBySource = remember(mediaLoader, mediaScope) {
        mutableStateMapOf<String, Boolean>()
    }
    val allowedExternalSources = remember(blockKey) {
        mutableStateMapOf<String, Boolean>()
    }

    images.forEach { img ->
        key(img.source) {
            val isCrossOrigin = remember(img.source, pairedOriginUrl) {
                isCrossOriginMarkdownMediaSource(img.source, pairedOriginUrl)
            }
            val shouldLoad = !isCrossOrigin || linkPreviewsEnabled || (allowedExternalSources[img.source] == true)
            LaunchedEffect(img.source, mediaLoader, mediaScope, shouldLoad) {
                if (mediaLoader == null || !shouldLoad) {
                    loadingBySource[img.source] = false
                    return@LaunchedEffect
                }
                if (loadedBySource.containsKey(img.source) && loadedBySource[img.source] != null) {
                    loadingBySource[img.source] = false
                    return@LaunchedEffect
                }
                loadingBySource[img.source] = true
                loadedBySource[img.source] = try {
                    mediaLoader.loadMedia(img.source, mediaScope)
                } finally {
                    loadingBySource[img.source] = false
                }
            }
        }
    }

    val activeIsCrossOrigin = remember(activeBlock.source, pairedOriginUrl) {
        isCrossOriginMarkdownMediaSource(activeBlock.source, pairedOriginUrl)
    }
    val activeShouldLoad = !activeIsCrossOrigin ||
        linkPreviewsEnabled ||
        (allowedExternalSources[activeBlock.source] == true)
    val activeMedia = loadedBySource[activeBlock.source]
    val activeLoading = loadingBySource[activeBlock.source] == true
    val activeTitle = activeBlock.alt.ifBlank {
        activeBlock.source.substringAfterLast('/').substringBefore('?').ifBlank { "Image" }
    }

    // If a single gateway-local MEDIA: path has no raster image extension (e.g. an extensionless
    // file path) and failed bitmap decoding, offer a working file attachment card instead of a dead placeholder.
    val hasExplicitRasterExt = remember(activeBlock.source) {
        hasRasterImageExtension(activeBlock.source)
    }
    val fallbackAsFile = images.size == 1 &&
        !activeIsCrossOrigin &&
        !hasExplicitRasterExt &&
        mediaLoader != null &&
        activeMedia == null &&
        !activeLoading &&
        loadedBySource.containsKey(activeBlock.source)
    if (fallbackAsFile) {
        InlineFileAttachmentCard(
            block = MdBlockNode.FileAttachmentBlock(
                source = activeBlock.source,
                label = extractMediaDisplayName(activeBlock.source).ifBlank { activeTitle },
            ),
            blockKey = blockKey,
            modifier = modifier,
        )
        return
    }

    var showLightbox by remember(blockKey) { mutableStateOf(false) }
    var savedRecently by remember(activeBlock.source) { mutableStateOf(false) }
    LaunchedEffect(savedRecently) {
        if (savedRecently) {
            delay(1_500L)
            savedRecently = false
        }
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        if (!activeShouldLoad && mediaLoader != null && activeMedia == null) {
            val hostLabel = activeBlock.alt.ifBlank { externalImageSourceLabel(activeBlock.source) }
            Surface(
                shape = HyloShapeTokens.Medium,
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clip(HyloShapeTokens.Medium)
                    .clickable(role = Role.Button) { allowedExternalSources[activeBlock.source] = true }
                    .testTag("${ChatTestTags.CHAT_MEDIA_TAP_TO_LOAD_PREFIX}$blockKey"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = stringResource(R.string.chat_media_tap_to_load),
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = hostLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else if (activeMedia == null && !activeLoading && mediaLoader == null) {
            Surface(
                shape = HyloShapeTokens.Medium,
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier.widthIn(max = 420.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = activeTitle.take(40),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            Surface(
                shape = HyloShapeTokens.Large,
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = HyloMotion.effectsDefault())
                    .clip(HyloShapeTokens.Large)
                    .then(
                        if (images.size > 1) {
                            Modifier.testTag("${ChatTestTags.CHAT_MEDIA_GALLERY_PREFIX}$blockKey")
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Image frame: centered, bounded height, swipeable when gallery has 2+ images
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 340.dp)
                            .galleryHorizontalSwipe(
                                enabled = { images.size > 1 },
                                onStep = { step ->
                                    selectedIndex = (safeIndex + step).coerceIn(0, images.lastIndex)
                                },
                            )
                            .clickable(
                                enabled = activeMedia != null,
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.chat_media_open_viewer_action),
                            ) { showLightbox = true }
                            .testTag("${ChatTestTags.CHAT_MEDIA_IMAGE_PREFIX}$blockKey"),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            activeMedia != null -> {
                                Image(
                                    bitmap = activeMedia.bitmap,
                                    contentDescription = activeBlock.alt.ifBlank {
                                        stringResource(R.string.chat_media_image_attachment_cd)
                                    },
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 340.dp),
                                )
                            }
                            activeLoading -> {
                                Row(
                                    modifier = Modifier.padding(20.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    HyloLoadingIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = colorScheme.primary,
                                        contentDescription = stringResource(R.string.chat_media_loading_cd),
                                    )
                                    Text(
                                        text = stringResource(R.string.chat_media_loading),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            else -> {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Image,
                                        contentDescription = null,
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = activeTitle.take(40),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // Thumbnail strip for multi-image galleries
                    if (images.size > 1) {
                        val thumbListState = rememberLazyListState()
                        LaunchedEffect(safeIndex) {
                            thumbListState.animateScrollToItem(safeIndex)
                        }
                        LazyRow(
                            state = thumbListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemsIndexed(images, key = { idx, it -> "${idx}_${it.source}" }) { idx, img ->
                                val isSelected = idx == safeIndex
                                val thumbMedia = loadedBySource[img.source]
                                val thumbDescription = img.alt.ifBlank {
                                    stringResource(R.string.chat_media_image_index_cd, idx + 1)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(width = 60.dp, height = 48.dp)
                                        .clip(HyloShapeTokens.Small)
                                        .background(colorScheme.surfaceContainer)
                                        .border(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) colorScheme.primary else colorScheme.outlineVariant,
                                            shape = HyloShapeTokens.Small,
                                        )
                                        .selectable(
                                            selected = isSelected,
                                            role = Role.RadioButton,
                                            onClick = { selectedIndex = idx },
                                        )
                                        .semantics {
                                            contentDescription = thumbDescription
                                        }
                                        .padding(2.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (thumbMedia != null) {
                                        Image(
                                            bitmap = thumbMedia.bitmap,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(HyloShapeTokens.ExtraSmall),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Image,
                                            contentDescription = null,
                                            tint = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Clean hairline action bar below the image preview (Save + Share)
                    if (activeMedia != null) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = colorScheme.outlineVariant.copy(alpha = 0.55f),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = if (images.size > 1) {
                                    stringResource(
                                        R.string.chat_media_gallery_caption,
                                        safeIndex + 1,
                                        images.size,
                                        activeTitle,
                                    )
                                } else {
                                    activeTitle
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            saveImageToDeviceGallery(context, activeMedia, activeTitle)
                                        }
                                        if (ok) {
                                            savedRecently = true
                                            Toast.makeText(context, "Saved to Pictures/Hylo", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .size(HyloMotion.MinimumTouchTarget)
                                    .testTag("${ChatTestTags.CHAT_MEDIA_SAVE_PREFIX}$blockKey"),
                            ) {
                                Icon(
                                    imageVector = if (savedRecently) Icons.Rounded.Check else Icons.Rounded.Download,
                                    contentDescription = stringResource(R.string.chat_media_save_image_cd),
                                    tint = if (savedRecently) colorScheme.primary else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            shareDecodedGatewayMedia(context, activeMedia, activeTitle)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .size(HyloMotion.MinimumTouchTarget)
                                    .testTag("${ChatTestTags.CHAT_MEDIA_SHARE_PREFIX}$blockKey"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = stringResource(R.string.chat_media_share_image_cd),
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLightbox) {
        val loadedEntries = remember(images, loadedBySource.toMap()) {
            images.mapNotNull { img ->
                val decoded = loadedBySource[img.source] ?: return@mapNotNull null
                LightboxGalleryEntry(
                    media = decoded,
                    title = img.alt.ifBlank { img.source.substringAfterLast('/') },
                )
            }
        }
        if (loadedEntries.isNotEmpty()) {
            val activeEntryIdx = loadedEntries.indexOfFirst { it.media === activeMedia }.coerceAtLeast(0)
            ChatMediaGalleryLightboxDialog(
                entries = loadedEntries,
                initialIndex = activeEntryIdx,
                onDismiss = { showLightbox = false },
            )
        }
    }
}

private data class FileAttachmentVisualStyle(
    val icon: ImageVector,
    val badgeLabel: String,
    val containerColor: Color,
    val contentColor: Color,
)

@Composable
private fun rememberFileAttachmentVisualStyle(extension: String): FileAttachmentVisualStyle {
    val colorScheme = MaterialTheme.colorScheme
    val ext = extension.lowercase(Locale.ROOT)
    val badge = ext.uppercase(Locale.ROOT).take(6).ifBlank { "FILE" }
    return when (ext) {
        "xlsx", "xlsm", "xls", "ods", "csv", "tsv" -> FileAttachmentVisualStyle(
            icon = Icons.Rounded.TableChart,
            badgeLabel = badge,
            containerColor = colorScheme.secondaryContainer,
            contentColor = colorScheme.onSecondaryContainer,
        )
        "pdf" -> FileAttachmentVisualStyle(
            icon = Icons.Rounded.PictureAsPdf,
            badgeLabel = badge,
            containerColor = colorScheme.errorContainer,
            contentColor = colorScheme.onErrorContainer,
        )
        "ppt", "pptx", "odp" -> FileAttachmentVisualStyle(
            icon = Icons.Rounded.Slideshow,
            badgeLabel = badge,
            containerColor = colorScheme.tertiaryContainer,
            contentColor = colorScheme.onTertiaryContainer,
        )
        "mp3", "wav", "m4a", "ogg", "opus", "flac", "aac" -> FileAttachmentVisualStyle(
            icon = Icons.Rounded.AudioFile,
            badgeLabel = badge,
            containerColor = colorScheme.tertiaryContainer,
            contentColor = colorScheme.onTertiaryContainer,
        )
        "mp4", "mov", "webm", "mkv" -> FileAttachmentVisualStyle(
            icon = Icons.Rounded.VideoFile,
            badgeLabel = badge,
            containerColor = colorScheme.tertiaryContainer,
            contentColor = colorScheme.onTertiaryContainer,
        )
        "zip", "tar", "gz", "tgz", "7z", "rar" -> FileAttachmentVisualStyle(
            icon = Icons.Rounded.FolderZip,
            badgeLabel = badge,
            containerColor = colorScheme.surfaceContainerHigh,
            contentColor = colorScheme.onSurfaceVariant,
        )
        "json", "yaml", "yml", "xml", "html", "htm", "py", "js", "ts", "kt", "java", "sh", "sql", "svg" ->
            FileAttachmentVisualStyle(
                icon = Icons.Rounded.Code,
                badgeLabel = badge,
                containerColor = colorScheme.primaryContainer,
                contentColor = colorScheme.onPrimaryContainer,
            )
        else -> FileAttachmentVisualStyle(
            icon = Icons.Rounded.Description,
            badgeLabel = badge,
            containerColor = colorScheme.primaryContainer,
            contentColor = colorScheme.onPrimaryContainer,
        )
    }
}

/**
 * Downloadable, openable, and shareable inline card for non-image files attached by the agent
 * via `MEDIA:<path>` (spreadsheets like `.xlsx`, PDFs, documents, archives, audio/video, etc.).
 * Fetches bytes on demand through [LocalGatewayMediaLoader.loadFile] so large attachments do not
 * bloat memory while scrolling chat history.
 */
@Composable
internal fun InlineFileAttachmentCard(
    block: MdBlockNode.FileAttachmentBlock,
    blockKey: String,
    onOpenUrl: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val mediaLoader = LocalGatewayMediaLoader.current
    val mediaScope = LocalGatewayMediaScope.current
    val pairedOriginUrl = LocalPairedGatewayOrigin.current
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isExternalLink = remember(block.source, pairedOriginUrl) {
        isCrossOriginMarkdownMediaSource(block.source, pairedOriginUrl)
    }
    val displayName = remember(block.label, block.source) {
        block.label.trim().ifBlank { extractMediaDisplayName(block.source) }
    }
    val extension = remember(displayName, block.source) {
        val candidate = displayName.substringAfterLast('.', "").takeIf {
            displayName.contains('.') && it.length in 1..12 && it.all(Char::isLetterOrDigit)
        } ?: extractMediaEffectivePath(block.source)
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .let { name ->
                val dot = name.lastIndexOf('.')
                if (dot in 1 until name.lastIndex) name.substring(dot + 1) else ""
            }
        candidate.lowercase(Locale.ROOT)
    }
    val visual = rememberFileAttachmentVisualStyle(extension)

    var cachedFile by remember(block.source, mediaLoader, mediaScope) {
        mutableStateOf<DownloadedGatewayFile?>(null)
    }
    var busyAction by remember(block.source, mediaLoader, mediaScope) {
        mutableStateOf<String?>(null)
    }
    var errorMessage by remember(block.source, mediaLoader, mediaScope) {
        mutableStateOf<String?>(null)
    }
    var savedRecently by remember(block.source) { mutableStateOf(false) }

    LaunchedEffect(savedRecently) {
        if (savedRecently) {
            delay(1_800L)
            savedRecently = false
        }
    }

    suspend fun ensureDownloaded(): DownloadedGatewayFile? {
        cachedFile?.let { return it }
        val loader = mediaLoader ?: return null
        val loaded = loader.loadFile(block.source, mediaScope)
        if (loaded != null) {
            cachedFile = loaded
            errorMessage = null
        } else {
            errorMessage = "Couldn't download file"
        }
        return loaded
    }

    fun triggerOpen() {
        if (busyAction != null) return
        if (isExternalLink) {
            val safe = GenUiSafetyFilter.sanitizeHttpUrl(block.source)
            if (safe != null) {
                onOpenUrl?.invoke(safe)
            }
            return
        }
        scope.launch {
            busyAction = "open"
            errorMessage = null
            try {
                val file = ensureDownloaded() ?: return@launch
                val opened = openDownloadedGatewayFile(context, file)
                if (!opened) {
                    errorMessage = "No app available to open ${visual.badgeLabel}"
                }
            } finally {
                busyAction = null
            }
        }
    }

    fun triggerSave() {
        if (busyAction != null || isExternalLink) return
        scope.launch {
            busyAction = "save"
            errorMessage = null
            try {
                val file = ensureDownloaded() ?: return@launch
                val ok = withContext(Dispatchers.IO) {
                    saveFileToDeviceDownloads(context, file)
                }
                if (ok) {
                    savedRecently = true
                    Toast.makeText(context, "Saved to Downloads/Hylo", Toast.LENGTH_SHORT).show()
                } else {
                    errorMessage = "Couldn't save file to Downloads"
                }
            } finally {
                busyAction = null
            }
        }
    }

    fun triggerShare() {
        if (busyAction != null || isExternalLink) return
        scope.launch {
            busyAction = "share"
            errorMessage = null
            try {
                val file = ensureDownloaded() ?: return@launch
                val shared = shareDownloadedGatewayFile(context, file)
                if (!shared) {
                    errorMessage = "Couldn't open share sheet"
                }
            } finally {
                busyAction = null
            }
        }
    }

    val subtitleText = when {
        busyAction != null -> "Downloading…"
        errorMessage != null -> "$errorMessage · Tap to retry"
        savedRecently -> "Saved to Downloads/Hylo"
        isExternalLink -> "${visual.badgeLabel} · Tap to open link"
        cachedFile != null -> "${visual.badgeLabel} · ${formatAttachmentByteSize(cachedFile!!.rawBytes.size.toLong())} · Tap to open"
        else -> "${visual.badgeLabel} · Tap to open"
    }

    Surface(
        shape = HyloShapeTokens.Large,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clip(HyloShapeTokens.Large)
            .clickable(
                enabled = busyAction == null && (mediaLoader != null || isExternalLink),
                role = Role.Button,
                onClickLabel = "Open $displayName",
                onClick = ::triggerOpen,
            )
            .testTag("${ChatTestTags.CHAT_FILE_CARD_PREFIX}$blockKey"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = HyloShapeTokens.Medium,
                color = visual.containerColor,
                contentColor = visual.contentColor,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (busyAction != null) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(20.dp),
                            color = visual.contentColor,
                            contentDescription = stringResource(R.string.chat_media_downloading_file_cd),
                        )
                    } else {
                        Icon(
                            imageVector = visual.icon,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                    color = if (errorMessage != null) colorScheme.error else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!isExternalLink && mediaLoader != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = ::triggerSave,
                        enabled = busyAction == null,
                        modifier = Modifier
                            .size(HyloMotion.MinimumTouchTarget)
                            .testTag("${ChatTestTags.CHAT_FILE_SAVE_PREFIX}$blockKey"),
                    ) {
                        Icon(
                            imageVector = if (savedRecently) Icons.Rounded.Check else Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.chat_media_save_file_cd, displayName),
                            tint = if (savedRecently) colorScheme.primary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = ::triggerShare,
                        enabled = busyAction == null,
                        modifier = Modifier
                            .size(HyloMotion.MinimumTouchTarget)
                            .testTag("${ChatTestTags.CHAT_FILE_SHARE_PREFIX}$blockKey"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.chat_media_share_file_cd, displayName),
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
