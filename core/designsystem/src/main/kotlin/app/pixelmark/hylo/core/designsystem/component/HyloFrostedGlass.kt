package app.pixelmark.hylo.core.designsystem.component

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import kotlin.math.ceil

/**
 * Bottom clearance inset reserved by scrollable hub content and FABs so lists glide cleanly behind
 * the floating capsule bottom navigation bar without trapping their final items underneath it.
 */
val LocalHyloFloatingBarInset: ProvidableCompositionLocal<Dp> = compositionLocalOf { 0.dp }

/**
 * Structured bottom-chrome clearance contract provided by shells that host floating navigation
 * chrome (such as [HyloFloatingBottomBar]).
 *
 * - [barHeight]: Measured height of the floating navigation bar excluding the top scrim fade.
 * - [scrimClearance]: Vertical feather height painted by [HyloFloatingChromeScrim] above the bar.
 * - [containerBottomPadding]: Total bottom clearance for bounded containers (such as bordered
 *   Kanban columns) so their borders terminate cleanly above the floating chrome.
 */
@Immutable
data class HyloFloatingChromeInsets(
    val barHeight: Dp = 0.dp,
    val scrimClearance: Dp = 0.dp,
    val containerBottomPadding: Dp = barHeight + scrimClearance,
) {
    companion object {
        val Zero = HyloFloatingChromeInsets(
            barHeight = 0.dp,
            scrimClearance = 0.dp,
            containerBottomPadding = 0.dp,
        )
    }
}

/**
 * CompositionLocal providing structured [HyloFloatingChromeInsets] alongside the legacy
 * [LocalHyloFloatingBarInset] for backwards compatibility.
 */
val LocalHyloFloatingChromeInsets: ProvidableCompositionLocal<HyloFloatingChromeInsets> =
    compositionLocalOf { HyloFloatingChromeInsets.Zero }

/**
 * Coordinates a backdrop [GraphicsLayer] recorded by [hyloBackdropSource] with one or more sibling
 * overlays decorated with [hyloFrostedGlass].
 */
@Stable
class HyloBackdropState internal constructor(
    internal val sourceLayer: GraphicsLayer,
) {
    internal var sourcePosition by mutableStateOf(Offset.Unspecified)
    internal var sourceSize by mutableStateOf(IntSize.Zero)
    internal var sourceDrawTick by mutableLongStateOf(0L)
        private set
    internal var overlayDrawTick by mutableLongStateOf(0L)
        private set
    internal val drawTick: Long
        get() = overlayDrawTick
    private var lastOverlayFlushNanos: Long = 0L
    private val flushSignals = Channel<Long>(Channel.CONFLATED)

    fun invalidate() {
        sourceDrawTick += 1L
        overlayDrawTick += 1L
    }

    internal fun notifySourceRecorded(nowNanos: Long = System.nanoTime()) {
        // Never mutate Compose Snapshot state during Draw; enqueue for the Composition-scoped loop.
        flushSignals.trySend(nowNanos)
    }

    internal suspend fun runFlushLoop() {
        for (recordedNanos in flushSignals) {
            var latestNanos = recordedNanos
            val elapsed = latestNanos - lastOverlayFlushNanos
            if (lastOverlayFlushNanos != 0L && elapsed in 0L until OVERLAY_THROTTLE_NANOS) {
                val remainingMs = ((OVERLAY_THROTTLE_NANOS - elapsed) / 1_000_000L).coerceIn(1L, 16L)
                delay(remainingMs)
                while (true) {
                    val newer = flushSignals.tryReceive().getOrNull() ?: break
                    latestNanos = newer
                }
            }
            lastOverlayFlushNanos = latestNanos
            overlayDrawTick += 1L
        }
    }
}

private const val OVERLAY_THROTTLE_NANOS: Long = 16_000_000L

@Composable
fun rememberHyloBackdropState(): HyloBackdropState {
    val sourceLayer = rememberGraphicsLayer()
    val state = remember(sourceLayer) { HyloBackdropState(sourceLayer) }
    LaunchedEffect(state) {
        state.runFlushLoop()
    }
    return state
}

/**
 * Marks a container (never an ancestor of its corresponding [hyloFrostedGlass] sibling) as the
 * recorded backdrop source for hardware-accelerated frosted blur on Android 12+ (`API 31+`).
 */
fun Modifier.hyloBackdropSource(
    state: HyloBackdropState,
    backgroundColor: Color? = null,
    contentKey: Any? = Unit,
): Modifier = composed {
    val baseSurface = MaterialTheme.colorScheme.surface
    val nestedScrollConnection = remember(state) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed != Offset.Zero) {
                    state.invalidate()
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                state.invalidate()
                return Velocity.Zero
            }
        }
    }

    LaunchedEffect(state, contentKey) {
        state.invalidate()
    }

    this
        .nestedScroll(nestedScrollConnection)
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                state.sourcePosition = coords.positionInRoot()
                state.sourceSize = coords.size
            }
        }
        .drawWithContent {
            val resolvedBg = backgroundColor ?: baseSurface
            @Suppress("UNUSED_VARIABLE")
            val tick = state.sourceDrawTick
            val w = size.width.toInt()
            val h = size.height.toInt()
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                drawContext.canvas.nativeCanvas.isHardwareAccelerated &&
                w > 0 &&
                h > 0
            ) {
                state.sourceLayer.record(size = IntSize(w, h)) {
                    drawRect(color = resolvedBg)
                    this@drawWithContent.drawContent()
                }
                drawLayer(state.sourceLayer)
                state.notifySourceRecorded()
            } else {
                drawContent()
            }
        }
}

/**
 * Applies a hardware-accelerated frosted glass backdrop blur sampled from [backdropState] on
 * Android 12+ (`API 31+`) hardware canvases, with a translucent tinted glass fallback on older APIs
 * or software canvases (e.g. unit tests).
 */
fun Modifier.hyloFrostedGlass(
    backdropState: HyloBackdropState?,
    shape: Shape,
    blurRadius: Dp = 22.dp,
    tintColor: Color? = null,
    fallbackColor: Color? = null,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp,
    specularHighlight: Boolean = true,
    showBorder: Boolean = true,
): Modifier = composed {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val isAmoled = colorScheme.surface == HyloColorTokens.AmoledSurface
    val baseSurfaceColor = colorScheme.surface

    val resolvedTint = tintColor ?: if (isDark) {
        colorScheme.surfaceContainerHigh.copy(alpha = if (isAmoled) 0.56f else 0.62f)
    } else {
        colorScheme.surfaceContainerLowest.copy(alpha = 0.66f)
    }
    val resolvedFallback = fallbackColor ?: colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
    val resolvedBorderBrush: Brush = borderColor?.let { SolidColor(it) } ?: if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isAmoled) 0.22f else 0.16f),
                colorScheme.outlineVariant.copy(alpha = 0.45f),
            ),
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.72f),
                colorScheme.outlineVariant.copy(alpha = 0.35f),
            ),
        )
    }
    val sheenTopColor = Color.White.copy(alpha = if (isDark) 0.11f else 0.48f)

    val density = LocalDensity.current
    val blurPx = with(density) { blurRadius.toPx() }
    val borderWidthPx = with(density) { borderWidth.toPx() }
    val cachedBlurEffect = remember(blurPx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0f) {
            BlurEffect(blurPx, blurPx, TileMode.Clamp)
        } else {
            null
        }
    }
    val blurLayer = rememberGraphicsLayer()
    val outlinePath = remember { Path() }
    var overlayPosition by remember { mutableStateOf(Offset.Unspecified) }

    this
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                overlayPosition = coords.positionInRoot()
            }
        }
        .drawWithContent {
            @Suppress("UNUSED_VARIABLE")
            val tick = backdropState?.overlayDrawTick ?: 0L
            val sourcePos = backdropState?.sourcePosition ?: Offset.Unspecified
            val sourceSize = backdropState?.sourceSize ?: IntSize.Zero

            val outline = shape.createOutline(size, layoutDirection, this)
            outlinePath.reset()
            when (outline) {
                is Outline.Rectangle -> outlinePath.addRect(outline.rect)
                is Outline.Rounded -> outlinePath.addRoundRect(outline.roundRect)
                is Outline.Generic -> outlinePath.addPath(outline.path)
            }

            val canBlur = backdropState != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                drawContext.canvas.nativeCanvas.isHardwareAccelerated &&
                sourceSize.width > 0 &&
                sourceSize.height > 0 &&
                sourcePos.isSpecified &&
                overlayPosition.isSpecified &&
                size.width > 1f &&
                size.height > 1f &&
                cachedBlurEffect != null

            if (canBlur) {
                val pad = ceil(blurPx).toInt().coerceAtLeast(1)
                val w = ceil(size.width).toInt()
                val h = ceil(size.height).toInt()
                val dx = overlayPosition.x - sourcePos.x
                val dy = overlayPosition.y - sourcePos.y

                if (blurLayer.renderEffect != cachedBlurEffect) {
                    blurLayer.renderEffect = cachedBlurEffect
                }
                blurLayer.clip = true
                blurLayer.record(size = IntSize(w + pad * 2, h + pad * 2)) {
                    drawRect(color = baseSurfaceColor)
                    translate(left = pad - dx, top = pad - dy) {
                        drawLayer(backdropState.sourceLayer)
                    }
                }

                clipPath(outlinePath) {
                    translate(left = -pad.toFloat(), top = -pad.toFloat()) {
                        drawLayer(blurLayer)
                    }
                    drawRect(color = resolvedTint)
                    if (specularHighlight) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(sheenTopColor, Color.Transparent),
                                startY = 0f,
                                endY = size.height * 0.55f,
                            ),
                        )
                    }
                    if (showBorder) {
                        drawOutline(
                            outline = outline,
                            brush = resolvedBorderBrush,
                            style = Stroke(width = borderWidthPx * 2f),
                        )
                    }
                }
            } else {
                clipPath(outlinePath) {
                    drawRect(color = resolvedFallback)
                    if (specularHighlight) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    sheenTopColor.copy(alpha = sheenTopColor.alpha * 0.5f),
                                    Color.Transparent,
                                ),
                                startY = 0f,
                                endY = size.height * 0.55f,
                            ),
                        )
                    }
                    if (showBorder) {
                        drawOutline(
                            outline = outline,
                            brush = resolvedBorderBrush,
                            style = Stroke(width = borderWidthPx * 2f),
                        )
                    }
                }
            }

            drawContent()
        }
}
