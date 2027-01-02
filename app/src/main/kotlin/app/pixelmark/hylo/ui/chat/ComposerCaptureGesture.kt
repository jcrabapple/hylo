package app.pixelmark.hylo.ui.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import kotlin.math.abs

object ChatErgonomicsTestTags {
    const val CHAT_MENU_READING_MODE = "chat_menu_reading_mode"
    const val CHAT_READING_MODE_EXIT_PILL = "chat_reading_mode_exit_pill"
    const val CAPTURE_SLIDE_OVERLAY = "composer_capture_slide_overlay"
    const val CAPTURE_SLIDE_CAMERA = "composer_capture_slide_camera"
    const val CAPTURE_SLIDE_PHOTOS = "composer_capture_slide_photos"
    const val CAPTURE_SLIDE_FILES = "composer_capture_slide_files"
    const val ATTACHMENT_SEQUENCE_BADGE_PREFIX = "composer_attachment_seq_"
}

enum class CaptureShortcutAction {
    CAMERA,
    PHOTO_LIBRARY,
    FILES,
}

/**
 * Resolves the hovered slide-to-capture target when long-pressing the composer `+` button
 * and dragging upward.
 *
 * Negative [dragDeltaY] represents upward movement above the `+` button:
 * - Horizontal escape (`abs(dragDeltaX) >= cancelHorizontalPx`) cancels (`null`).
 * - Deadzone (`-dragDeltaY < stepPx * 0.5f`, including release at origin or downward drag) cancels (`null`).
 * - First vertical zone (`0.5 * stepPx ..< 1.5 * stepPx`) selects [CaptureShortcutAction.FILES].
 * - Second vertical zone (`1.5 * stepPx ..< 2.5 * stepPx`) selects [CaptureShortcutAction.PHOTO_LIBRARY].
 * - Third vertical zone (`>= 2.5 * stepPx`) selects [CaptureShortcutAction.CAMERA].
 */
fun resolveSlideCaptureTarget(
    dragDeltaY: Float,
    dragDeltaX: Float,
    stepPx: Float,
    cancelHorizontalPx: Float,
): CaptureShortcutAction? {
    if (stepPx <= 0f || cancelHorizontalPx <= 0f) return null
    if (abs(dragDeltaX) >= cancelHorizontalPx) return null
    val upwardPx = -dragDeltaY
    if (upwardPx < stepPx * 0.5f) return null
    return when {
        upwardPx < stepPx * 1.5f -> CaptureShortcutAction.FILES
        upwardPx < stepPx * 2.5f -> CaptureShortcutAction.PHOTO_LIBRARY
        else -> CaptureShortcutAction.CAMERA
    }
}

private data class CaptureShortcutOption(
    val action: CaptureShortcutAction,
    val label: String,
    val icon: ImageVector,
    val testTag: String,
)

private val CAPTURE_SHORTCUT_OPTIONS = listOf(
    CaptureShortcutOption(
        action = CaptureShortcutAction.CAMERA,
        label = "Camera",
        icon = Icons.Rounded.CameraAlt,
        testTag = ChatErgonomicsTestTags.CAPTURE_SLIDE_CAMERA,
    ),
    CaptureShortcutOption(
        action = CaptureShortcutAction.PHOTO_LIBRARY,
        label = "Photos",
        icon = Icons.Rounded.PhotoLibrary,
        testTag = ChatErgonomicsTestTags.CAPTURE_SLIDE_PHOTOS,
    ),
    CaptureShortcutOption(
        action = CaptureShortcutAction.FILES,
        label = "Files",
        icon = Icons.Rounded.AttachFile,
        testTag = ChatErgonomicsTestTags.CAPTURE_SLIDE_FILES,
    ),
)

/**
 * Floating M3E pill tray revealed directly above the composer `+` button while long-pressing
 * to slide-select Camera, Photos, or Files.
 */
@Composable
fun HoldSlideCaptureOverlay(
    hoveredAction: CaptureShortcutAction?,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val calmerMotion = LocalHyloCalmerMotion.current

    Column(
        modifier = modifier
            .testTag(ChatErgonomicsTestTags.CAPTURE_SLIDE_OVERLAY),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        CAPTURE_SHORTCUT_OPTIONS.forEach { option ->
            val isHovered = hoveredAction == option.action
            val containerColor by animateColorAsState(
                targetValue = if (isHovered) {
                    colorScheme.primaryContainer
                } else {
                    colorScheme.surfaceContainerHigh
                },
                animationSpec = HyloMotion.effectsFast(),
                label = "capture_pill_bg_${option.action.name}",
            )
            val contentColor by animateColorAsState(
                targetValue = if (isHovered) {
                    colorScheme.onPrimaryContainer
                } else {
                    colorScheme.onSurface
                },
                animationSpec = HyloMotion.effectsFast(),
                label = "capture_pill_fg_${option.action.name}",
            )
            val scale by animateFloatAsState(
                targetValue = if (isHovered && !calmerMotion) 1.04f else 1f,
                animationSpec = HyloMotion.spatialFast(),
                label = "capture_pill_scale_${option.action.name}",
            )

            Surface(
                shape = HyloShapeTokens.Full,
                color = containerColor,
                contentColor = contentColor,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isHovered) {
                        colorScheme.primary.copy(alpha = 0.55f)
                    } else {
                        colorScheme.outlineVariant.copy(alpha = 0.65f)
                    },
                ),
                shadowElevation = if (isHovered) 6.dp else 3.dp,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .testTag(option.testTag),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isHovered) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Composer `+` attach button supporting normal tap (existing attach options sheet) plus
 * long-press + slide-up to launch Camera, Photos, or Files directly on release.
 */
@Composable
fun HoldSlideCaptureAnchor(
    onTap: () -> Unit,
    onSelectShortcut: (CaptureShortcutAction) -> Unit,
    controlInk: Color,
    borderColor: Color,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptics = rememberHyloHaptics()
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnSelectShortcut by rememberUpdatedState(onSelectShortcut)

    val stepPx = with(density) { 54.dp.toPx() }
    val cancelHorizontalPx = with(density) { 88.dp.toPx() }
    val popupOffsetY = with(density) { 56.dp.roundToPx() }

    var isHolding by remember { mutableStateOf(false) }
    var hoveredAction by remember { mutableStateOf<CaptureShortcutAction?>(null) }

    val buttonContainerColor by animateColorAsState(
        targetValue = if (isHolding) {
            colorScheme.primaryContainer
        } else {
            colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
        },
        animationSpec = HyloMotion.effectsFast(),
        label = "attach_button_bg",
    )
    val buttonContentColor by animateColorAsState(
        targetValue = if (isHolding) {
            colorScheme.onPrimaryContainer
        } else {
            controlInk
        },
        animationSpec = HyloMotion.effectsFast(),
        label = "attach_button_fg",
    )

    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = HyloMotion.MinimumTouchTarget,
                minHeight = HyloMotion.MinimumTouchTarget,
            )
            .clip(CircleShape)
            .pointerInput(stepPx, cancelHorizontalPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                    val touchSlop = viewConfiguration.touchSlop
                    var currentPosition = down.position
                    var isUpBeforeLongPress = false
                    var movedBeyondSlop = false

                    val finishedBeforeLongPress = withTimeoutOrNull(longPressTimeout) {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null) {
                                movedBeyondSlop = true
                                break
                            }
                            currentPosition = change.position
                            if (!change.pressed) {
                                change.consume()
                                isUpBeforeLongPress = true
                                break
                            }
                            val delta = change.position - down.position
                            if (delta.getDistanceSquared() > touchSlop * touchSlop) {
                                movedBeyondSlop = true
                                break
                            }
                        }
                        true
                    }

                    if (finishedBeforeLongPress != null) {
                        if (isUpBeforeLongPress && !movedBeyondSlop) {
                            latestOnTap()
                        }
                        return@awaitEachGesture
                    }

                    isHolding = true
                    hoveredAction = null
                    haptics(HyloHapticEvent.LONG_PRESS)
                    val dragOrigin = currentPosition
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                val selected = hoveredAction
                                isHolding = false
                                hoveredAction = null
                                if (selected != null) {
                                    haptics(HyloHapticEvent.CONFIRM)
                                    latestOnSelectShortcut(selected)
                                }
                                break
                            }
                            change.consume()
                            val dx = change.position.x - dragOrigin.x
                            val dy = change.position.y - dragOrigin.y
                            val nextTarget = resolveSlideCaptureTarget(
                                dragDeltaY = dy,
                                dragDeltaX = dx,
                                stepPx = stepPx,
                                cancelHorizontalPx = cancelHorizontalPx,
                            )
                            if (nextTarget != hoveredAction) {
                                val previousTarget = hoveredAction
                                hoveredAction = nextTarget
                                if (nextTarget != null) {
                                    haptics(HyloHapticEvent.TICK)
                                } else if (previousTarget != null && abs(dx) >= cancelHorizontalPx) {
                                    haptics(HyloHapticEvent.REJECT)
                                }
                            }
                        }
                    } finally {
                        isHolding = false
                        hoveredAction = null
                    }
                }
            }
            .let { baseModifier ->
                val attachMediaDescription = stringResource(R.string.chat_attach_media_cd)
                baseModifier.semantics {
                    role = Role.Button
                    contentDescription = attachMediaDescription
                    onClick(label = attachMediaDescription) {
                        latestOnTap()
                        true
                    }
                }
            }
            .testTag(ChatTestTags.CHAT_ATTACH_PHOTO_BUTTON),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = buttonContainerColor,
            contentColor = buttonContentColor,
            border = BorderStroke(
                width = 1.dp,
                color = if (isHolding) colorScheme.primary.copy(alpha = 0.55f) else borderColor,
            ),
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (isHolding) {
            Popup(
                alignment = Alignment.BottomStart,
                offset = IntOffset(x = 0, y = -popupOffsetY),
                properties = PopupProperties(
                    focusable = false,
                    clippingEnabled = false,
                ),
            ) {
                HoldSlideCaptureOverlay(hoveredAction = hoveredAction)
            }
        }
    }
}

/**
 * Translucent tonal pill anchored at bottom-end while Full-Screen Reading Mode is active.
 */
@Composable
fun ReadingModeExitPill(
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val exitReadingModeDescription = stringResource(R.string.chat_exit_reading_mode_cd)
    Surface(
        onClick = onExit,
        shape = HyloShapeTokens.Full,
        color = colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
        shadowElevation = 4.dp,
        modifier = modifier
            .defaultMinSize(
                minWidth = HyloMotion.MinimumTouchTarget,
                minHeight = HyloMotion.MinimumTouchTarget,
            )
            .semantics {
                contentDescription = exitReadingModeDescription
            }
            .testTag(ChatErgonomicsTestTags.CHAT_READING_MODE_EXIT_PILL),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.FullscreenExit,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.chat_exit_reading),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}
