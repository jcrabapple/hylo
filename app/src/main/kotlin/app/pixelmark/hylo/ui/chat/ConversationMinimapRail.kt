package app.pixelmark.hylo.ui.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import kotlinx.coroutines.delay
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import kotlin.math.roundToInt

internal const val MINIMAP_MIN_TURNS: Int = 10
private const val MINIMAP_IDLE_FADE_MS: Long = 2_000L
private const val MINIMAP_PREVIEW_MAX_CHARS: Int = 28

@Immutable
internal data class MinimapMarker(
    val timelineIndex: Int,
    val listIndex: Int,
    val fraction: Float,
    val isUser: Boolean,
    val isStarred: Boolean,
    val turnNumber: Int,
    val previewLabel: String,
)

internal fun buildMinimapMarkers(
    timeline: List<TimelineItem>,
    headerOffset: Int = 0,
    starredMessageIds: Set<String> = emptySet(),
    messageIdsByItemKey: Map<String, String> = computeTimelineMessageIds(timeline),
): List<MinimapMarker> {
    val navigable = ArrayList<Pair<Int, TimelineItem>>()
    timeline.forEachIndexed { idx, item ->
        if (item is TimelineItem.UserMessage || item is TimelineItem.AssistantTurn) {
            navigable += idx to item
        }
    }
    if (navigable.size < MINIMAP_MIN_TURNS) return emptyList()
    val denom = (navigable.size - 1).coerceAtLeast(1).toFloat()
    return navigable.mapIndexed { navIdx, (timelineIndex, item) ->
        val isUser = item is TimelineItem.UserMessage
        val isStarred = messageIdsByItemKey[item.itemKey]?.let { it in starredMessageIds } ?: false
        MinimapMarker(
            timelineIndex = timelineIndex,
            listIndex = headerOffset + timelineIndex,
            fraction = (navIdx.toFloat() / denom).coerceIn(0f, 1f),
            isUser = isUser,
            isStarred = isStarred,
            turnNumber = navIdx + 1,
            previewLabel = buildMinimapPreviewLabel(item),
        )
    }
}

/**
 * Incrementally maintains [MinimapMarker] lists for a conversation timeline.
 *
 * Unchanged turns that keep the exact same immutable [TimelineItem] instance reference at a given
 * `itemKey` reuse their cached `previewLabel` without re-running [buildMinimapPreviewLabel] or
 * [MINIMAP_WHITESPACE_REGEX]. When `headerOffset`, effective star state, turn count, turn order,
 * and computed marker fields are unchanged, the previous `List<MinimapMarker>` reference is
 * returned directly, and keys no longer present in `timeline` are evicted immediately.
 */
internal class MinimapMarkerCache(
    private val previewLabelComputer: ((TimelineItem) -> String)? = null,
) {
    private class CacheEntry(
        val item: TimelineItem,
        val previewLabel: String,
        var lastSeenGeneration: Long = 0L,
    )

    private val lock = Any()
    private val entries = HashMap<String, CacheEntry>()
    private var generation: Long = 0L
    private var lastTimeline: List<TimelineItem>? = null
    private var lastHeaderOffset: Int = 0
    private var lastStarredMessageIds: Set<String> = emptySet()
    private var lastMessageIdsByItemKey: Map<String, String> = emptyMap()
    private var lastMarkers: List<MinimapMarker> = emptyList()

    fun resolve(
        timeline: List<TimelineItem>,
        headerOffset: Int = 0,
        starredMessageIds: Set<String> = emptySet(),
        messageIdsByItemKey: Map<String, String> = computeTimelineMessageIds(timeline),
    ): List<MinimapMarker> = synchronized(lock) {
        if (
            timeline === lastTimeline &&
            headerOffset == lastHeaderOffset &&
            starredMessageIds === lastStarredMessageIds &&
            messageIdsByItemKey === lastMessageIdsByItemKey
        ) {
            return lastMarkers
        }

        var navigableCount = 0
        for (i in timeline.indices) {
            val item = timeline[i]
            if (item is TimelineItem.UserMessage || item is TimelineItem.AssistantTurn) {
                navigableCount++
            }
        }
        if (navigableCount < MINIMAP_MIN_TURNS) {
            entries.clear()
            lastTimeline = timeline
            lastHeaderOffset = headerOffset
            lastStarredMessageIds = starredMessageIds
            lastMessageIdsByItemKey = messageIdsByItemKey
            lastMarkers = emptyList()
            return emptyList()
        }

        val currentGen = ++generation
        val prevMarkers = lastMarkers
        val canComparePrev = prevMarkers.size == navigableCount
        var nextMarkers: ArrayList<MinimapMarker>? = if (canComparePrev) null else ArrayList(navigableCount)
        val denom = (navigableCount - 1).coerceAtLeast(1).toFloat()
        var navIdx = 0

        for (timelineIndex in timeline.indices) {
            val item = timeline[timelineIndex]
            if (item !is TimelineItem.UserMessage && item !is TimelineItem.AssistantTurn) continue

            val key = item.itemKey
            val cached = entries[key]
            val entry = if (cached != null && cached.item === item) {
                cached.lastSeenGeneration = currentGen
                cached
            } else {
                CacheEntry(
                    item = item,
                    previewLabel = computePreviewLabel(item),
                    lastSeenGeneration = currentGen,
                ).also { entries[key] = it }
            }

            val listIndex = headerOffset + timelineIndex
            val fraction = (navIdx.toFloat() / denom).coerceIn(0f, 1f)
            val isUser = item is TimelineItem.UserMessage
            val isStarred = messageIdsByItemKey[key]?.let { it in starredMessageIds } ?: false
            val turnNumber = navIdx + 1
            val previewLabel = entry.previewLabel

            if (canComparePrev) {
                val prev = prevMarkers[navIdx]
                val matchesPrev =
                    prev.timelineIndex == timelineIndex &&
                        prev.listIndex == listIndex &&
                        prev.fraction == fraction &&
                        prev.isUser == isUser &&
                        prev.isStarred == isStarred &&
                        prev.turnNumber == turnNumber &&
                        prev.previewLabel == previewLabel
                if (nextMarkers == null) {
                    if (!matchesPrev) {
                        val allocated = ArrayList<MinimapMarker>(navigableCount)
                        for (j in 0 until navIdx) {
                            allocated.add(prevMarkers[j])
                        }
                        allocated.add(
                            MinimapMarker(
                                timelineIndex = timelineIndex,
                                listIndex = listIndex,
                                fraction = fraction,
                                isUser = isUser,
                                isStarred = isStarred,
                                turnNumber = turnNumber,
                                previewLabel = previewLabel,
                            ),
                        )
                        nextMarkers = allocated
                    }
                } else {
                    nextMarkers.add(
                        if (matchesPrev) {
                            prev
                        } else {
                            MinimapMarker(
                                timelineIndex = timelineIndex,
                                listIndex = listIndex,
                                fraction = fraction,
                                isUser = isUser,
                                isStarred = isStarred,
                                turnNumber = turnNumber,
                                previewLabel = previewLabel,
                            )
                        },
                    )
                }
            } else {
                nextMarkers!!.add(
                    MinimapMarker(
                        timelineIndex = timelineIndex,
                        listIndex = listIndex,
                        fraction = fraction,
                        isUser = isUser,
                        isStarred = isStarred,
                        turnNumber = turnNumber,
                        previewLabel = previewLabel,
                    ),
                )
            }
            navIdx++
        }

        if (entries.size > navigableCount) {
            val iterator = entries.values.iterator()
            while (iterator.hasNext()) {
                if (iterator.next().lastSeenGeneration != currentGen) {
                    iterator.remove()
                }
            }
        }

        val result = nextMarkers ?: prevMarkers
        lastTimeline = timeline
        lastHeaderOffset = headerOffset
        lastStarredMessageIds = starredMessageIds
        lastMessageIdsByItemKey = messageIdsByItemKey
        lastMarkers = result
        return result
    }

    fun clear() = synchronized(lock) {
        entries.clear()
        lastTimeline = null
        lastHeaderOffset = 0
        lastStarredMessageIds = emptySet()
        lastMessageIdsByItemKey = emptyMap()
        lastMarkers = emptyList()
    }

    internal fun cachedEntryCountForTesting(): Int = synchronized(lock) { entries.size }

    private fun computePreviewLabel(item: TimelineItem): String {
        val custom = previewLabelComputer
        if (custom != null) return custom(item)
        return buildMinimapPreviewLabel(item)
    }
}

internal fun resolveMinimapMarkerForFraction(
    dragFraction: Float,
    markers: List<MinimapMarker>,
): MinimapMarker? {
    if (markers.isEmpty()) return null
    val clamped = dragFraction.coerceIn(0f, 1f)
    val idx = (clamped * markers.lastIndex).roundToInt().coerceIn(0, markers.lastIndex)
    return markers[idx]
}

internal fun clampMinimapTargetListIndex(
    targetListIndex: Int,
    totalItemsCount: Int,
): Int {
    if (totalItemsCount <= 0) return 0
    return targetListIndex.coerceIn(0, totalItemsCount - 1)
}

private val MINIMAP_WHITESPACE_REGEX = Regex("\\s+")

internal fun buildMinimapPreviewLabel(item: TimelineItem): String {
    val raw = when (item) {
        is TimelineItem.UserMessage -> item.text.ifBlank {
            if (item.attachments.isNotEmpty()) "Attachment" else "Message"
        }
        is TimelineItem.AssistantTurn -> {
            val prose = item.parts
                .filterIsInstance<AssistantTurnPart.ProseSegment>()
                .firstOrNull { it.rawText.isNotBlank() }
                ?.rawText
            when {
                !prose.isNullOrBlank() -> prose
                item.parts.any { it is AssistantTurnPart.ToolGroup } -> "Tool activity"
                item.reasoning.isNotBlank() -> item.reasoning
                else -> "Reply"
            }
        }
        is TimelineItem.CompactionDivider -> "Compacted"
    }
    val singleLine = raw
        .lineSequence()
        .firstOrNull { it.isNotBlank() }
        .orEmpty()
        .replace(MINIMAP_WHITESPACE_REGEX, " ")
        .trim()
        .ifBlank { "Turn" }
    return if (singleLine.length <= MINIMAP_PREVIEW_MAX_CHARS) {
        singleLine
    } else {
        val cut = (MINIMAP_PREVIEW_MAX_CHARS - 1).coerceAtLeast(1)
        val safeEnd = if (Character.isHighSurrogate(singleLine[cut - 1])) cut - 1 else cut
        singleLine.substring(0, safeEnd).trimEnd() + "…"
    }
}

/**
 * Right-edge non-blocking jump rail for long conversations (`>= 10` turns).
 * Routes scrubs exclusively through [onScrubToListIndex] so it shares the chat thread's
 * serialized scroll coordinator without competing with bottom-pinning or `MutatorMutex`.
 */
@Composable
internal fun ConversationMinimapRail(
    markers: List<MinimapMarker>,
    listState: LazyListState,
    isScrolledAwayFromBottom: Boolean,
    onScrubToListIndex: (listIndex: Int, animated: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (markers.size < MINIMAP_MIN_TURNS) return

    val colorScheme = MaterialTheme.colorScheme
    val calmerMotion = LocalHyloCalmerMotion.current
    val density = LocalDensity.current
    val latestMarkers by rememberUpdatedState(markers)
    val latestOnScrub by rememberUpdatedState(onScrubToListIndex)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var activeScrubMarker by remember { mutableStateOf<MinimapMarker?>(null) }
    var recentlyActive by remember { mutableStateOf(false) }

    LaunchedEffect(listState.isScrollInProgress, isDragging) {
        if (listState.isScrollInProgress || isDragging) {
            recentlyActive = true
        } else {
            delay(MINIMAP_IDLE_FADE_MS)
            recentlyActive = false
        }
    }

    val targetAlpha = if (isDragging || listState.isScrollInProgress || recentlyActive) 1f else 0f
    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = if (calmerMotion) {
            androidx.compose.animation.core.snap()
        } else {
            HyloMotion.effectsFast()
        },
        label = "minimap_rail_alpha",
    )
    val interactiveWideZone = isDragging || isScrolledAwayFromBottom || targetAlpha > 0.05f
    val hitWidth = if (interactiveWideZone) 44.dp else 18.dp

    val visibleInfo = listState.layoutInfo.visibleItemsInfo
    val totalItems = listState.layoutInfo.totalItemsCount.coerceAtLeast(1)
    val firstVisibleIdx = visibleInfo.firstOrNull()?.index ?: 0
    val lastVisibleIdx = visibleInfo.lastOrNull()?.index ?: firstVisibleIdx
    val thumbTopFraction = (firstVisibleIdx.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
    val thumbEndFraction = ((lastVisibleIdx + 1).toFloat() / totalItems.toFloat()).coerceIn(thumbTopFraction, 1f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .heightIn(min = 120.dp)
            .width(hitWidth + 240.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        val railHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(hitWidth)
                .graphicsLayer { alpha = animatedAlpha.coerceAtLeast(if (isScrolledAwayFromBottom) 0.18f else 0f) }
                .pointerInput(markers.size) {
                    detectTapGestures { offset ->
                        val frac = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val marker = resolveMinimapMarkerForFraction(frac, latestMarkers) ?: return@detectTapGestures
                        recentlyActive = true
                        latestOnScrub(
                            clampMinimapTargetListIndex(marker.listIndex, listState.layoutInfo.totalItemsCount),
                            !calmerMotion,
                        )
                    }
                }
                .pointerInput(markers.size) {
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            recentlyActive = true
                            val frac = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            dragFraction = frac
                            val marker = resolveMinimapMarkerForFraction(frac, latestMarkers)
                            activeScrubMarker = marker
                            if (marker != null) {
                                latestOnScrub(
                                    clampMinimapTargetListIndex(marker.listIndex, listState.layoutInfo.totalItemsCount),
                                    false,
                                )
                            }
                        },
                        onDragEnd = {
                            isDragging = false
                            activeScrubMarker = null
                        },
                        onDragCancel = {
                            isDragging = false
                            activeScrubMarker = null
                        },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val frac = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            dragFraction = frac
                            val marker = resolveMinimapMarkerForFraction(frac, latestMarkers)
                            if (marker != null && marker.listIndex != activeScrubMarker?.listIndex) {
                                activeScrubMarker = marker
                                latestOnScrub(
                                    clampMinimapTargetListIndex(marker.listIndex, listState.layoutInfo.totalItemsCount),
                                    false,
                                )
                            }
                        },
                    )
                }
                .testTag(ChatTestTags.CHAT_MINIMAP_RAIL),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(18.dp)
                    .padding(end = 4.dp, top = 6.dp, bottom = 6.dp),
            ) {
                val trackW = size.width
                val trackH = size.height
                drawRoundRect(
                    color = colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
                    size = size,
                )

                val thumbTop = thumbTopFraction * trackH
                val thumbH = ((thumbEndFraction - thumbTopFraction) * trackH)
                    .coerceAtLeast(18.dp.toPx().coerceAtMost(trackH))
                drawRoundRect(
                    color = colorScheme.primary.copy(alpha = 0.24f),
                    topLeft = Offset(0f, thumbTop.coerceAtMost(trackH - thumbH)),
                    size = Size(trackW, thumbH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
                )

                val padY = 4.dp.toPx().coerceAtMost(trackH * 0.1f)
                val usableH = (trackH - padY * 2f).coerceAtLeast(1f)
                val tickH = 2.dp.toPx()
                for (marker in markers) {
                    val y = padY + marker.fraction * usableH
                    val tickW = if (marker.isUser) trackW * 0.68f else trackW * 0.42f
                    val startX = (trackW - tickW) / 2f
                    drawRoundRect(
                        color = if (marker.isUser) {
                            colorScheme.primary.copy(alpha = 0.85f)
                        } else {
                            colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        },
                        topLeft = Offset(startX, y - tickH / 2f),
                        size = Size(tickW, tickH),
                        cornerRadius = CornerRadius(tickH / 2f, tickH / 2f),
                    )
                    if (marker.isStarred) {
                        drawCircle(
                            color = colorScheme.tertiary,
                            radius = 2.6.dp.toPx(),
                            center = Offset(trackW * 0.18f, y),
                        )
                    }
                }
            }
        }

        val scrubMarker = activeScrubMarker
        if (isDragging && scrubMarker != null) {
            val pillHeightPx = with(density) { 40.dp.toPx() }
            val desiredY = (dragFraction * railHeightPx - railHeightPx / 2f)
                .coerceIn(
                    -(railHeightPx / 2f) + pillHeightPx / 2f,
                    (railHeightPx / 2f) - pillHeightPx / 2f,
                )
            Surface(
                shape = HyloShapeTokens.Full,
                color = colorScheme.surfaceContainerHighest,
                contentColor = colorScheme.onSurface,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = hitWidth + 8.dp)
                    .offset { IntOffset(x = 0, y = desiredY.roundToInt()) }
                    .testTag(ChatTestTags.CHAT_MINIMAP_SCRUB_PILL),
            ) {
                Text(
                    text = stringResource(
                        R.string.chat_minimap_turn_preview,
                        scrubMarker.turnNumber,
                        markers.size,
                        scrubMarker.previewLabel,
                    ),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}
