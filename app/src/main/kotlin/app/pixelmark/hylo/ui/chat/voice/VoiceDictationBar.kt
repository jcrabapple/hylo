package app.pixelmark.hylo.ui.chat.voice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.ui.chat.ChatTestTags
import kotlin.math.abs

/**
 * Compact 48dp microphone trigger placed inside the composer's trailing slot when idle.
 * Supports tap-to-dictate plus press-and-hold with slide-up to lock and slide-left to cancel.
 */
@Composable
fun VoiceMicTriggerButton(
    onTapStart: () -> Unit,
    onHoldStart: () -> Unit,
    onSlideLock: () -> Unit,
    onSlideCancel: () -> Unit,
    onHoldRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val lockThresholdPx = with(density) { 56.dp.toPx() }
    val cancelThresholdPx = with(density) { 56.dp.toPx() }
    var isHolding by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = HyloMotion.MinimumTouchTarget,
                minHeight = HyloMotion.MinimumTouchTarget,
            )
            .clip(CircleShape)
            .semantics {
                role = Role.Button
                contentDescription = "Voice dictation"
                onClick(label = "Start voice dictation") {
                    onTapStart()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTapStart() },
                    onLongPress = {
                        isHolding = true
                        onHoldStart()
                    },
                )
            }
            .pointerInput(lockThresholdPx, cancelThresholdPx) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitPointerEvent()
                        val firstChange = down.changes.firstOrNull { it.pressed } ?: continue
                        val startPos = firstChange.position
                        var locked = false
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == firstChange.id } ?: break
                            if (!change.pressed) {
                                if (isHolding && !locked && !cancelled) {
                                    onHoldRelease()
                                }
                                isHolding = false
                                break
                            }
                            if (isHolding && !locked && !cancelled) {
                                val dy = startPos.y - change.position.y
                                val dx = startPos.x - change.position.x
                                if (dy >= lockThresholdPx && dy > abs(dx)) {
                                    locked = true
                                    isHolding = false
                                    onSlideLock()
                                } else if (dx >= cancelThresholdPx && dx > abs(dy)) {
                                    cancelled = true
                                    isHolding = false
                                    onSlideCancel()
                                }
                            }
                        }
                    }
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = "Dictate voice message"
            }
            .testTag(ChatTestTags.CHAT_VOICE_MIC_BUTTON),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = if (isHolding) colorScheme.primary else colorScheme.surfaceContainerHighest.copy(alpha = 0.9f),
            contentColor = if (isHolding) colorScheme.onPrimary else colorScheme.onSurfaceVariant,
            border = if (isHolding) null else BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * Inline segmented dictation control bar shown above/inside the composer dock while voice input
 * is active (`LISTENING`, `LOCKED_LISTENING`, or `PAUSED`).
 */
@Composable
fun VoiceDictationBar(
    state: DictationUiState,
    onTogglePauseResume: () -> Unit,
    onUndo: () -> Unit,
    onCancel: () -> Unit,
    onInsert: () -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val statusLabel = when (state.mode) {
        DictationMode.LOCKED_LISTENING -> "Listening (locked)"
        DictationMode.LISTENING -> "Listening…"
        DictationMode.PAUSED -> "Paused"
        DictationMode.IDLE -> ""
    }
    val hasText = state.combinedText.isNotBlank()

    Surface(
        shape = HyloShapeTokens.Large,
        color = colorScheme.surfaceContainerHigh,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.CHAT_VOICE_DICTATION_BAR),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.isListening) colorScheme.primary else colorScheme.outline,
                        ),
                )
                if (state.mode == DictationMode.LOCKED_LISTENING) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = if (state.isListening) colorScheme.primary else colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (state.committedSegments.isNotEmpty()) {
                    Text(
                        text = "${state.committedSegments.size} seg",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = when {
                    hasText -> state.combinedText
                    !state.errorMessage.isNullOrBlank() -> state.errorMessage
                    state.isListening -> "Speak now… tap Pause to review or Undo last phrase."
                    else -> "Tap Resume to add another segment."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (hasText) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CHAT_VOICE_CANCEL_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cancel dictation",
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onUndo,
                    enabled = state.canUndo,
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CHAT_VOICE_UNDO_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "Undo last dictated segment",
                    )
                }
                FilledTonalIconButton(
                    onClick = onTogglePauseResume,
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CHAT_VOICE_PAUSE_RESUME_BUTTON),
                ) {
                    Icon(
                        imageVector = if (state.isListening) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isListening) "Pause dictation" else "Resume dictation",
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = onInsert,
                    enabled = hasText,
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CHAT_VOICE_INSERT_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Insert dictated text into composer",
                        tint = if (hasText) colorScheme.primary else colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = if (hasText) colorScheme.primary else colorScheme.surfaceContainerHighest,
                    contentColor = if (hasText) colorScheme.onPrimary else colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                    onClick = onSend,
                    enabled = hasText,
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CHAT_VOICE_SEND_BUTTON),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = "Send dictated message",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}
