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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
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
                            text = "Tap to load external image",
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
                                onClickLabel = "Open image viewer",
                            ) { showLightbox = true }
                            .testTag("${ChatTestTags.CHAT_MEDIA_IMAGE_PREFIX}$blockKey"),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            activeMedia != null -> {
                                Image(
                                    bitmap = activeMedia.bitmap,
                                    contentDescription = activeBlock.alt.ifBlank { "Image attachment" },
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
                                        contentDescription = "Loading image",
                                    )
                                    Text(
                                        text = "Loading image…",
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
                                            contentDescription = img.alt.ifBlank { "Image ${idx + 1}" }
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
                                    "${safeIndex + 1}/${images.size} · $activeTitle"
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
                                    contentDescription = "Save image",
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
                                    contentDescription = "Share image",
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
