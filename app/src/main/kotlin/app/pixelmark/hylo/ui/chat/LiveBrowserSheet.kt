@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.chat

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import app.pixelmark.hylo.R
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.ui.common.EnforceWindowFlagSecure
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.network.BrowserCoordinateMapper
import app.pixelmark.hylo.core.network.BrowserStreamClientFactory
import app.pixelmark.hylo.core.network.BrowserStreamConnectionState
import app.pixelmark.hylo.core.network.BrowserStreamState
import app.pixelmark.hylo.core.protocol.BrowserRecordedStep
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Screenshot-protected (`FLAG_SECURE`) fullscreen live remote browser sheet (`Teammate Mode Phase 2`).
 *
 * - Enforces `FLAG_SECURE` on both the hosting `Activity` window and the Dialog window on mount,
 *   restoring prior flag state cleanly in `onDispose`.
 * - Decodes incoming screencast frames strictly in memory on `Dispatchers.Default` (zero disk cache)
 *   and wipes frame state immediately on dismiss.
 * - Maps pinch-to-zoom/pan screen coordinates via [BrowserCoordinateMapper] into normalized
 *   `[0..1]` viewport taps and switches keyboard security automatically for `password` inputs.
 */
@Composable
fun LiveBrowserSheet(
    machine: MachineEntity,
    browserSessionId: String,
    initialOrigin: String,
    initialReason: String? = null,
    initialInteractive: Boolean = true,
    expiresAtEpochSeconds: Long? = null,
    streamClientFactory: BrowserStreamClientFactory? = null,
    profileName: String? = null,
    initialRecording: Boolean = false,
    onStopAndDraftSkill: ((recordingId: String, origin: String, steps: List<BrowserRecordedStep>) -> Unit)? = null,
    onHandBackToBot: (() -> Unit)? = null,
    onCancelHandoff: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberHyloHaptics()
    val coroutineScope = rememberCoroutineScope()

    val activityWindow = context.findLiveBrowserActivity()?.window
    EnforceWindowFlagSecure(activityWindow)

    val streamClient = remember(streamClientFactory, machine.machineId, browserSessionId) {
        streamClientFactory?.create()
    }
    val streamState by (
        streamClient?.state?.collectAsStateWithLifecycle()
            ?: remember { androidx.compose.runtime.mutableStateOf(BrowserStreamState(interactive = initialInteractive)) }
        )

    LaunchedEffect(streamClient, machine.machineId, browserSessionId, initialInteractive, initialRecording, profileName) {
        streamClient?.connect(
            machine = machine,
            browserSessionId = browserSessionId,
            interactive = initialInteractive,
            startRecording = initialRecording,
            profile = profileName,
        )
    }

    var currentBitmap by remember(browserSessionId) { mutableStateOf<ImageBitmap?>(null) }
    DisposableEffect(streamClient, browserSessionId) {
        onDispose {
            currentBitmap = null
            streamClient?.setRecording(enabled = false, paused = false)
            streamClient?.close()
        }
    }

    LaunchedEffect(streamState.latestFrame) {
        val frame = streamState.latestFrame ?: return@LaunchedEffect
        val maxFrameBytes = 8 * 1024 * 1024
        if (frame.imageBytes.isEmpty() || frame.imageBytes.size > maxFrameBytes) {
            return@LaunchedEffect
        }
        val decoded = try {
            withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(frame.imageBytes, 0, frame.imageBytes.size, bounds)
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                if (maxDim <= 0) return@withContext null
                var sampleSize = 1
                while ((maxDim / sampleSize) > 2048) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                }
                BitmapFactory.decodeByteArray(frame.imageBytes, 0, frame.imageBytes.size, decodeOpts)
                    ?.asImageBitmap()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        if (decoded != null) {
            currentBitmap = decoded
        }
    }

    var remainingSeconds by remember(browserSessionId, expiresAtEpochSeconds) {
        mutableLongStateOf(
            expiresAtEpochSeconds?.let { (it - (System.currentTimeMillis() / 1_000L)).coerceAtLeast(0L) } ?: -1L,
        )
    }
    LaunchedEffect(browserSessionId, expiresAtEpochSeconds) {
        val expiresAt = expiresAtEpochSeconds ?: return@LaunchedEffect
        while (true) {
            val left = (expiresAt - (System.currentTimeMillis() / 1_000L)).coerceAtLeast(0L)
            remainingSeconds = left
            if (left <= 0L) break
            delay(1_000L)
        }
    }

    var mobileViewport by rememberSaveable(browserSessionId) { mutableStateOf(false) }
    var keyboardVisible by rememberSaveable(browserSessionId) { mutableStateOf(false) }
    var showHandBackConfirm by rememberSaveable(browserSessionId) { mutableStateOf(false) }
    LaunchedEffect(streamState.connectionState, browserSessionId, mobileViewport) {
        if (streamState.connectionState is BrowserStreamConnectionState.Connected) {
            if (mobileViewport) {
                streamClient?.sendViewport(width = 412, height = 780, mobile = true)
            } else {
                streamClient?.sendViewport(width = 1280, height = 800, mobile = false)
            }
        }
    }
    var plainTextInput by remember(browserSessionId) { mutableStateOf("") }
    val passwordFieldState = remember(browserSessionId) { TextFieldState(initialText = "") }

    val focusedType = streamState.meta?.focusedInputType?.lowercase(Locale.ROOT) ?: "none"
    val isPasswordFocus = focusedType == "password"

    LaunchedEffect(focusedType) {
        if (focusedType in setOf("text", "password", "email", "number")) {
            keyboardVisible = true
        }
    }

    var zoom by remember(browserSessionId) { mutableFloatStateOf(1f) }
    var panOffset by remember(browserSessionId) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var tapRipple by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(tapRipple) {
        if (tapRipple != null) {
            delay(350L)
            tapRipple = null
        }
    }

    fun sendCurrentTextInput() {
        val value = if (isPasswordFocus) {
            passwordFieldState.text.toString()
        } else {
            plainTextInput
        }
        if (value.isNotEmpty()) {
            streamClient?.sendText(value)
            plainTextInput = ""
            passwordFieldState.clearText()
        }
    }

    Dialog(
        onDismissRequest = {
            if (onHandBackToBot != null) {
                showHandBackConfirm = true
            } else {
                streamClient?.setRecording(enabled = false, paused = false)
                onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        EnforceWindowFlagSecure(dialogWindow)

        val colorScheme = MaterialTheme.colorScheme
        val meta = streamState.meta
        val displayUrl = meta?.url?.takeIf { it.isNotBlank() } ?: initialOrigin
        val isTlsSecure = meta?.isSecure ?: !displayUrl.startsWith("http://", ignoreCase = true)

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .testTag(ChatTestTags.LIVE_BROWSER_SHEET),
            color = colorScheme.surface,
            contentColor = colorScheme.onSurface,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Security & Navigation Bar
                Surface(
                    color = colorScheme.surfaceContainerLow,
                    contentColor = colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    if (onHandBackToBot != null) {
                                        showHandBackConfirm = true
                                    } else {
                                        streamClient?.setRecording(enabled = false, paused = false)
                                        onDismiss()
                                    }
                                },
                                modifier = Modifier.defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.chat_browser_close_cd),
                                )
                            }

                            Surface(
                                shape = HyloShapeTokens.Full,
                                color = colorScheme.surfaceContainerHigh,
                                contentColor = colorScheme.onSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 40.dp)
                                    .testTag(ChatTestTags.LIVE_BROWSER_ORIGIN_BAR),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isTlsSecure) Icons.Rounded.Lock else Icons.Rounded.Warning,
                                        contentDescription = stringResource(
                                            if (isTlsSecure) {
                                                R.string.chat_browser_secure_https_cd
                                            } else {
                                                R.string.chat_browser_insecure_http_cd
                                            },
                                        ),
                                        tint = if (isTlsSecure) colorScheme.primary else colorScheme.error,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = displayUrl.ifBlank { browserSessionId },
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = HyloMonoFontFamily,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (remainingSeconds >= 0L) {
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "%d:%02d",
                                                remainingSeconds / 60L,
                                                remainingSeconds % 60L,
                                            ),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = HyloMonoFontFamily,
                                            ),
                                            color = colorScheme.primary,
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    keyboardVisible = !keyboardVisible
                                },
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag(ChatTestTags.LIVE_BROWSER_KEYBOARD_TOGGLE),
                            ) {
                                Icon(
                                    imageVector = if (keyboardVisible) {
                                        Icons.Rounded.KeyboardHide
                                    } else {
                                        Icons.Rounded.Keyboard
                                    },
                                    contentDescription = stringResource(
                                        if (keyboardVisible) {
                                            R.string.chat_browser_hide_input_bar_cd
                                        } else {
                                            R.string.chat_browser_show_input_bar_cd
                                        },
                                    ),
                                )
                            }
                        }

                        // Compact navigation & viewport toolbar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                IconButton(
                                    onClick = { streamClient?.sendNav("back") },
                                    enabled = streamState.interactive && (meta?.canGoBack ?: true),
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = stringResource(R.string.chat_browser_back_cd),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { streamClient?.sendNav("forward") },
                                    enabled = streamState.interactive && (meta?.canGoForward ?: true),
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = stringResource(R.string.chat_browser_forward_cd),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { streamClient?.sendNav("reload") },
                                    enabled = streamState.interactive,
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.chat_browser_reload_cd),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (zoom > 1.01f) {
                                    TextButton(
                                        onClick = {
                                            zoom = 1f
                                            panOffset = Offset.Zero
                                        },
                                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.chat_browser_reset_zoom,
                                                String.format(Locale.US, "%.1fx", zoom),
                                            ),
                                            style = MaterialTheme.typography.labelMediumEmphasized,
                                        )
                                    }
                                }
                                if (onStopAndDraftSkill != null && streamState.recordingSupported) {
                                    val isRec = streamState.isRecording
                                    val recStateDesc = stringResource(
                                        if (isRec) {
                                            R.string.chat_browser_recording_active
                                        } else {
                                            R.string.chat_browser_recording_off
                                        },
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            if (isRec) {
                                                val capturedId = streamState.recordingId?.takeIf { it.isNotBlank() }
                                                    ?: browserSessionId
                                                val capturedSteps = streamState.recordedSteps
                                                streamClient?.setRecording(enabled = false, paused = false)
                                                onStopAndDraftSkill(capturedId, displayUrl, capturedSteps)
                                            } else {
                                                streamClient?.setRecording(enabled = true, paused = false)
                                            }
                                        },
                                        colors = if (isRec) {
                                            ButtonDefaults.filledTonalButtonColors(
                                                containerColor = colorScheme.errorContainer,
                                                contentColor = colorScheme.onErrorContainer,
                                            )
                                        } else {
                                            ButtonDefaults.filledTonalButtonColors()
                                        },
                                        shape = HyloShapeTokens.Full,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .semantics {
                                                role = Role.Switch
                                                stateDescription = recStateDesc
                                            }
                                            .testTag(ChatTestTags.LIVE_BROWSER_RECORD_TOGGLE),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FiberManualRecord,
                                            contentDescription = null,
                                            tint = if (isRec) colorScheme.error else colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(
                                                if (isRec) R.string.chat_browser_recording else R.string.chat_browser_record,
                                            ),
                                            style = MaterialTheme.typography.labelMediumEmphasized,
                                        )
                                    }
                                }
                                FilledTonalButton(
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        mobileViewport = !mobileViewport
                                        if (mobileViewport) {
                                            streamClient?.sendViewport(width = 412, height = 780, mobile = true)
                                        } else {
                                            streamClient?.sendViewport(width = 1280, height = 800, mobile = false)
                                        }
                                    },
                                    enabled = streamState.interactive,
                                    shape = HyloShapeTokens.Full,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(ChatTestTags.LIVE_BROWSER_FIT_TOGGLE),
                                ) {
                                    Icon(
                                        imageVector = if (mobileViewport) {
                                            Icons.Rounded.Smartphone
                                        } else {
                                            Icons.Rounded.DesktopWindows
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(
                                            if (mobileViewport) {
                                                R.string.chat_browser_viewport_mobile
                                            } else {
                                                R.string.chat_browser_viewport_fit
                                            },
                                        ),
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colorScheme.outlineVariant.copy(alpha = 0.5f),
                )

                if (!initialReason.isNullOrBlank()) {
                    Surface(
                        color = colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        contentColor = colorScheme.onSecondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = initialReason,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }

                if (onStopAndDraftSkill != null && !streamState.recordingSupported) {
                    Surface(
                        color = colorScheme.secondaryContainer,
                        contentColor = colorScheme.onSecondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.chat_browser_recording_unsupported),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                } else if (streamState.isRecording) {
                    val capturedCount = maxOf(streamState.recordedSteps.size, streamState.recordingStepCount)
                    val redactedCount = maxOf(
                        streamState.recordingRedactedCount,
                        streamState.recordedSteps.count { it.redacted },
                    )
                    Surface(
                        color = colorScheme.errorContainer,
                        contentColor = colorScheme.onErrorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag(ChatTestTags.LIVE_BROWSER_RECORDING_BANNER),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = if (streamState.isRecordingPaused) {
                                        Icons.Rounded.Pause
                                    } else {
                                        Icons.Rounded.FiberManualRecord
                                    },
                                    contentDescription = null,
                                    tint = colorScheme.error,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = pluralStringResource(
                                        if (streamState.isRecordingPaused) {
                                            R.plurals.chat_browser_recording_paused_steps
                                        } else {
                                            R.plurals.chat_browser_recording_workflow_steps
                                        },
                                        capturedCount,
                                        capturedCount,
                                    ),
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (redactedCount > 0) {
                                    Surface(
                                        shape = HyloShapeTokens.ExtraSmall,
                                        color = colorScheme.surface.copy(alpha = 0.72f),
                                        contentColor = colorScheme.onSurface,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Shield,
                                                contentDescription = null,
                                                modifier = Modifier.size(13.dp),
                                                tint = colorScheme.primary,
                                            )
                                            Text(
                                                text = stringResource(R.string.chat_browser_scrubbed_count, redactedCount),
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        streamClient?.setRecording(
                                            enabled = true,
                                            paused = !streamState.isRecordingPaused,
                                        )
                                    },
                                    shape = HyloShapeTokens.Full,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(ChatTestTags.LIVE_BROWSER_RECORD_PAUSE_BUTTON),
                                ) {
                                    Icon(
                                        imageVector = if (streamState.isRecordingPaused) {
                                            Icons.Rounded.PlayArrow
                                        } else {
                                            Icons.Rounded.Pause
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(
                                            if (streamState.isRecordingPaused) {
                                                R.string.chat_browser_resume
                                            } else {
                                                R.string.chat_browser_pause
                                            },
                                        ),
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                    )
                                }
                                Button(
                                    onClick = {
                                        haptics(HyloHapticEvent.TAP)
                                        val capturedId = streamState.recordingId?.takeIf { it.isNotBlank() }
                                            ?: browserSessionId
                                        val capturedSteps = streamState.recordedSteps
                                        streamClient?.setRecording(enabled = false, paused = false)
                                        onStopAndDraftSkill?.invoke(capturedId, displayUrl, capturedSteps)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colorScheme.error,
                                        contentColor = colorScheme.onError,
                                    ),
                                    shape = HyloShapeTokens.Full,
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(ChatTestTags.LIVE_BROWSER_STOP_AND_DRAFT_BUTTON),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.chat_browser_stop_draft_skill),
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                    )
                                }
                            }
                        }
                    }
                }

                val recordingError = streamState.recordingError
                if (!recordingError.isNullOrBlank()) {
                    Surface(
                        color = colorScheme.errorContainer,
                        contentColor = colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = recordingError,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }

                if (meta?.controlledByOther == true) {
                    Surface(
                        color = colorScheme.errorContainer,
                        contentColor = colorScheme.onErrorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        Text(
                            text = stringResource(R.string.chat_browser_controlled_other_device),
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                } else if (!streamState.interactive) {
                    Surface(
                        color = colorScheme.secondaryContainer,
                        contentColor = colorScheme.onSecondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.chat_browser_watching_readonly),
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TAP)
                                    streamClient?.setInteractive(true)
                                },
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TouchApp,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.chat_browser_take_control), style = MaterialTheme.typography.labelMediumEmphasized)
                            }
                        }
                    }
                }

                val streamError = streamState.errorMessage
                if (!streamError.isNullOrBlank()) {
                    Surface(
                        color = colorScheme.errorContainer,
                        contentColor = colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = streamError,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    coroutineScope.launch {
                                        streamClient?.connect(
                                            machine = machine,
                                            browserSessionId = browserSessionId,
                                            interactive = streamState.interactive,
                                            startRecording = initialRecording || streamState.isRecording,
                                            profile = profileName,
                                        )
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            ) {
                                Text(stringResource(R.string.chat_browser_retry), style = MaterialTheme.typography.labelMediumEmphasized)
                            }
                        }
                    }
                }

                // Interactive Screencast Canvas
                val latestBitmap by rememberUpdatedState(currentBitmap)
                val latestContainerSize by rememberUpdatedState(containerSize)
                val latestMeta by rememberUpdatedState(meta)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.Black)
                        .onSizeChanged { containerSize = it }
                        .pointerInput(streamState.interactive) {
                            detectTransformGestures { centroid, pan, gestureZoom, _ ->
                                val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                                if (nextZoom <= 1.01f && gestureZoom == 1f && streamState.interactive) {
                                    // 1x drag relays page scroll to remote browser using the gesture centroid
                                    if (pan.x != 0f || pan.y != 0f) {
                                        val bmp = latestBitmap
                                        val activeContainer = latestContainerSize
                                        val activeMeta = latestMeta
                                        val imgW = bmp?.width ?: (activeMeta?.viewportWidth ?: 1280)
                                        val imgH = bmp?.height ?: (activeMeta?.viewportHeight ?: 800)
                                        val norm = BrowserCoordinateMapper.mapTouchToNormalized(
                                            tapX = centroid.x,
                                            tapY = centroid.y,
                                            containerWidth = activeContainer.width.toFloat(),
                                            containerHeight = activeContainer.height.toFloat(),
                                            imageWidth = imgW,
                                            imageHeight = imgH,
                                            zoom = zoom,
                                            panX = panOffset.x,
                                            panY = panOffset.y,
                                        )
                                        streamClient?.sendScroll(
                                            xNorm = norm?.x ?: 0.5,
                                            yNorm = norm?.y ?: 0.5,
                                            deltaX = (-pan.x).toDouble(),
                                            deltaY = (-pan.y).toDouble(),
                                        )
                                    }
                                    zoom = 1f
                                    panOffset = Offset.Zero
                                } else {
                                    zoom = nextZoom
                                    val maxPanX = ((containerSize.width * (nextZoom - 1f)) / 2f).coerceAtLeast(0f)
                                    val maxPanY = ((containerSize.height * (nextZoom - 1f)) / 2f).coerceAtLeast(0f)
                                    panOffset = Offset(
                                        x = (panOffset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                        y = (panOffset.y + pan.y).coerceIn(-maxPanY, maxPanY),
                                    )
                                }
                            }
                        }
                        .pointerInput(streamState.interactive) {
                            detectTapGestures { offset ->
                                if (!streamState.interactive) return@detectTapGestures
                                val bmp = latestBitmap
                                val activeContainer = latestContainerSize
                                val activeMeta = latestMeta
                                val imgW = bmp?.width ?: (activeMeta?.viewportWidth ?: 1280)
                                val imgH = bmp?.height ?: (activeMeta?.viewportHeight ?: 800)
                                val norm = BrowserCoordinateMapper.mapTouchToNormalized(
                                    tapX = offset.x,
                                    tapY = offset.y,
                                    containerWidth = activeContainer.width.toFloat(),
                                    containerHeight = activeContainer.height.toFloat(),
                                    imageWidth = imgW,
                                    imageHeight = imgH,
                                    zoom = zoom,
                                    panX = panOffset.x,
                                    panY = panOffset.y,
                                )
                                if (norm != null) {
                                    tapRipple = offset
                                    haptics(HyloHapticEvent.TICK)
                                    streamClient?.sendTap(norm.x, norm.y)
                                }
                            }
                        }
                        .testTag(ChatTestTags.LIVE_BROWSER_CANVAS),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = currentBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = stringResource(R.string.chat_browser_remote_screen_cd, displayUrl),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                },
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            if (streamState.connectionState is BrowserStreamConnectionState.Connecting ||
                                streamState.connectionState is BrowserStreamConnectionState.Idle
                            ) {
                                HyloLoadingIndicator(
                                    modifier = Modifier.size(36.dp),
                                    contentDescription = stringResource(R.string.chat_browser_connecting_cd),
                                )
                            }
                            Text(
                                text = stringResource(
                                    when (streamState.connectionState) {
                                        is BrowserStreamConnectionState.Connected -> R.string.chat_browser_waiting_frame
                                        is BrowserStreamConnectionState.Error -> R.string.chat_browser_stream_unavailable
                                        is BrowserStreamConnectionState.Closed -> R.string.chat_browser_stream_closed
                                        else -> R.string.chat_browser_connecting
                                    },
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.84f),
                            )
                        }
                    }

                    val ripple = tapRipple
                    if (ripple != null) {
                        val radiusPx = with(LocalDensity.current) { 12.dp.roundToPx() }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset {
                                    IntOffset(
                                        x = (ripple.x - radiusPx).roundToInt(),
                                        y = (ripple.y - radiusPx).roundToInt(),
                                    )
                                }
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(colorScheme.primary.copy(alpha = 0.45f)),
                        )
                    }
                }

                // Mobile Keyboard Accessory Bar
                AnimatedVisibility(
                    visible = keyboardVisible,
                    enter = HyloMotion.disclosureEnter(),
                    exit = HyloMotion.disclosureExit(),
                ) {
                    Surface(
                        color = colorScheme.surfaceContainerLow,
                        contentColor = colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf("Tab", "Enter", "Backspace", "Escape").forEach { keyName ->
                                    OutlinedButton(
                                        onClick = { streamClient?.sendKey(keyName) },
                                        enabled = streamState.interactive,
                                        shape = HyloShapeTokens.Full,
                                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                    ) {
                                        Text(
                                            text = if (keyName == "Escape") {
                                                stringResource(R.string.chat_browser_key_esc)
                                            } else {
                                                keyName
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                                        val clipText = clipboard?.primaryClip
                                            ?.takeIf { it.itemCount > 0 }
                                            ?.getItemAt(0)
                                            ?.coerceToText(context)
                                            ?.toString()
                                            .orEmpty()
                                        if (clipText.isNotEmpty()) {
                                            streamClient?.sendText(clipText)
                                        }
                                    },
                                    enabled = streamState.interactive,
                                    shape = HyloShapeTokens.Full,
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentPaste,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.chat_browser_paste), style = MaterialTheme.typography.labelMedium)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (isPasswordFocus) {
                                    OutlinedSecureTextField(
                                        state = passwordFieldState,
                                        label = { Text(stringResource(R.string.chat_browser_password_label)) },
                                        textObfuscationMode = TextObfuscationMode.Hidden,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.None,
                                            autoCorrectEnabled = false,
                                            keyboardType = KeyboardType.Password,
                                            imeAction = ImeAction.Send,
                                        ),
                                        onKeyboardAction = KeyboardActionHandler { sendCurrentTextInput() },
                                        shape = HyloShapeTokens.Small,
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag(ChatTestTags.LIVE_BROWSER_KEYBOARD_INPUT),
                                    )
                                } else {
                                    OutlinedTextField(
                                        value = plainTextInput,
                                        onValueChange = { plainTextInput = it },
                                        singleLine = true,
                                        label = { Text(stringResource(R.string.chat_browser_type_label)) },
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.None,
                                            autoCorrectEnabled = false,
                                            keyboardType = when (focusedType) {
                                                "email" -> KeyboardType.Email
                                                "number" -> KeyboardType.Number
                                                else -> KeyboardType.Text
                                            },
                                            imeAction = ImeAction.Send,
                                        ),
                                        keyboardActions = KeyboardActions(onSend = { sendCurrentTextInput() }),
                                        shape = HyloShapeTokens.Small,
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag(ChatTestTags.LIVE_BROWSER_KEYBOARD_INPUT),
                                    )
                                }
                                Button(
                                    onClick = { sendCurrentTextInput() },
                                    enabled = streamState.interactive && (
                                        (isPasswordFocus && passwordFieldState.text.isNotEmpty()) ||
                                            (!isPasswordFocus && plainTextInput.isNotEmpty())
                                        ),
                                    shape = HyloShapeTokens.Full,
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = stringResource(R.string.chat_browser_send_text_cd),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Handoff Action Bar (when resolving a browser.handoff request)
                if (onHandBackToBot != null || onCancelHandoff != null) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    Surface(
                        color = colorScheme.surfaceContainerLow,
                        contentColor = colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    onCancelHandoff?.invoke() ?: onDismiss()
                                },
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag(ChatTestTags.LIVE_BROWSER_CANCEL_BUTTON),
                            ) {
                                Text(stringResource(R.string.chat_browser_cancel), style = MaterialTheme.typography.labelLargeEmphasized)
                            }
                            if (onHandBackToBot != null) {
                                Button(
                                    onClick = {
                                        haptics(HyloHapticEvent.TAP)
                                        showHandBackConfirm = true
                                    },
                                    shape = HyloShapeTokens.Full,
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(ChatTestTags.LIVE_BROWSER_HAND_BACK_BUTTON),
                                ) {
                                    Text(stringResource(R.string.chat_browser_hand_back_to_bot), style = MaterialTheme.typography.labelLargeEmphasized)
                                }
                            }
                        }
                    }
                }
            }

            if (showHandBackConfirm && onHandBackToBot != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.56f))
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = { showHandBackConfirm = false },
                        )
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = HyloShapeTokens.ExtraLarge,
                        color = colorScheme.surfaceContainerHigh,
                        contentColor = colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.chat_browser_hand_back_title),
                                style = MaterialTheme.typography.headlineSmallEmphasized,
                            )
                            Text(
                                text = stringResource(R.string.chat_browser_hand_back_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            ) {
                                TextButton(
                                    onClick = { showHandBackConfirm = false },
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Text(stringResource(R.string.chat_browser_keep_control))
                                }
                                Button(
                                    onClick = {
                                        showHandBackConfirm = false
                                        haptics(HyloHapticEvent.TAP)
                                        onHandBackToBot()
                                    },
                                    shape = HyloShapeTokens.Full,
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(ChatTestTags.LIVE_BROWSER_HAND_BACK_CONFIRM_BUTTON),
                                ) {
                                    Text(stringResource(R.string.chat_browser_hand_back_confirm), style = MaterialTheme.typography.labelLargeEmphasized)
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

private tailrec fun Context.findLiveBrowserActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findLiveBrowserActivity()
    else -> null
}
