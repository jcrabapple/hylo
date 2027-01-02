@file:OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class,
)

package app.pixelmark.hylo.core.designsystem.component

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.launch
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import kotlin.math.roundToInt

/**
 * 12 curated Material 3 Expressive polygon identities for Hylo Agents (`D6`,
 * `docs/creative/DIRECTION-wave1-m3e.md`).
 *
 * This file (`ExpressivePrimitives.kt`) is the sole quarantine boundary opting into
 * [ExperimentalMaterial3ExpressiveApi].
 */
enum class AgentShapeId {
    COOKIE_9,
    SUNNY,
    SOFT_BURST,
    CLOVER_4,
    PILL,
    PENTAGON,
    GEM,
    ARCH,
    OVAL,
    SLANTED,
    FLOWER,
    HEART;

    internal fun basePolygon(): RoundedPolygon = when (this) {
        COOKIE_9 -> MaterialShapes.Cookie9Sided
        SUNNY -> MaterialShapes.Sunny
        SOFT_BURST -> MaterialShapes.SoftBurst
        CLOVER_4 -> MaterialShapes.Clover4Leaf
        PILL -> MaterialShapes.Pill
        PENTAGON -> MaterialShapes.Pentagon
        GEM -> MaterialShapes.Gem
        ARCH -> MaterialShapes.Arch
        OVAL -> MaterialShapes.Oval
        SLANTED -> MaterialShapes.Slanted
        FLOWER -> MaterialShapes.Flower
        HEART -> MaterialShapes.Heart
    }

    internal fun activeMorphPolygon(): RoundedPolygon = when (this) {
        COOKIE_9 -> MaterialShapes.Cookie12Sided
        SUNNY -> MaterialShapes.VerySunny
        SOFT_BURST -> MaterialShapes.Cookie12Sided
        CLOVER_4 -> MaterialShapes.Cookie4Sided
        PILL -> MaterialShapes.Oval
        PENTAGON -> MaterialShapes.Cookie6Sided
        GEM -> MaterialShapes.Diamond
        ARCH -> MaterialShapes.Bun
        OVAL -> MaterialShapes.Pill
        SLANTED -> MaterialShapes.Diamond
        FLOWER -> MaterialShapes.Clover8Leaf
        HEART -> MaterialShapes.Puffy
    }

    internal fun isCollapsedToCircleOrSquareOnActive(): Boolean {
        val active = activeMorphPolygon()
        return active === MaterialShapes.Circle || active === MaterialShapes.Square
    }

    internal fun createMorphShape(progress: Float): Shape = MorphPolygonShape(
        morph = Morph(start = basePolygon(), end = activeMorphPolygon()),
        progress = progress,
    )

    companion object {
        val DEFAULT: AgentShapeId = COOKIE_9

        fun fromIdOrDefault(rawId: String?): AgentShapeId {
            if (rawId.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull { it.name.equals(rawId, ignoreCase = true) } ?: DEFAULT
        }

        fun defaultForProfile(profileName: String): AgentShapeId {
            if (profileName == HyloColorTokens.DEFAULT_PROFILE_NAME) {
                return DEFAULT
            }
            val index = (profileName.hashCode() and Int.MAX_VALUE) % entries.size
            return entries[index]
        }
    }
}

/**
 * Decorative non-interactive polygon badge for assistant speaker headers (`D6`).
 *
 * Unlike [AgentPolygonAvatar], does not enforce a `48.dp` minimum touch target envelope because
 * it is non-clickable inline iconography.
 */
@Composable
fun AgentPolygonBadge(
    shapeId: AgentShapeId,
    modifier: Modifier = Modifier,
    monogram: String? = null,
    active: Boolean = false,
    morphOnActive: Boolean = true,
    visualSize: Dp = 22.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    val calmerMotion = LocalHyloCalmerMotion.current
    val targetProgress = if (active && morphOnActive && !calmerMotion) 1f else 0f
    val morphProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = if (calmerMotion) androidx.compose.animation.core.snap() else HyloMotion.spatialDefault(),
        label = "agent_polygon_badge_morph",
    )
    val morph = remember(shapeId) {
        Morph(start = shapeId.basePolygon(), end = shapeId.activeMorphPolygon())
    }
    val polygonShape = remember(morph, morphProgress) {
        MorphPolygonShape(morph = morph, progress = morphProgress)
    }

    Box(
        modifier = modifier
            .size(visualSize)
            .clip(polygonShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        if (!monogram.isNullOrBlank()) {
            Text(
                text = monogram.take(1).uppercase(),
                style = MaterialTheme.typography.labelSmallEmphasized,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

/**
 * Curated polygon stamp / interactive avatar for Hylo Agent profiles and empty-hub emblems (`D6`).
 *
 * Enforces a `>= 48.dp` accessible touch target floor around the rendered [visualSize] polygon and
 * animates a spatial [Morph] between [AgentShapeId.basePolygon] and [AgentShapeId.activeMorphPolygon]
 * when [active] and [morphOnActive] are enabled.
 */
@Composable
fun AgentPolygonAvatar(
    shapeId: AgentShapeId,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    monogram: String? = null,
    active: Boolean = false,
    morphOnActive: Boolean = true,
    visualSize: Dp = 40.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    onClick: (() -> Unit)? = null,
    content: (@Composable () -> Unit)? = null,
) {
    val targetProgress = if (active && morphOnActive) 1f else 0f
    val calmerMotion = LocalHyloCalmerMotion.current
    val morphProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = if (calmerMotion) androidx.compose.animation.core.snap() else HyloMotion.spatialDefault(),
        label = "agent_polygon_morph",
    )
    val morph = remember(shapeId) {
        Morph(start = shapeId.basePolygon(), end = shapeId.activeMorphPolygon())
    }
    val polygonShape = remember(morph, morphProgress) {
        MorphPolygonShape(morph = morph, progress = morphProgress)
    }

    val minTouchExtent = maxOf(HyloMotion.MinimumTouchTarget, visualSize)
    val interactiveModifier = if (onClick != null) {
        Modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = minTouchExtent, minHeight = minTouchExtent)
            .then(interactiveModifier)
            .semantics(mergeDescendants = true) {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .clip(polygonShape)
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            if (content != null) {
                content()
            } else if (!monogram.isNullOrBlank()) {
                Text(
                    text = monogram.take(2),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Stable Hylo wrapper around M3 Expressive [LoadingIndicator] (`D6`).
 */
@Composable
fun HyloLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    contentDescription: String? = "Loading",
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    LoadingIndicator(
        modifier = modifier.then(semanticsModifier),
        color = color,
    )
}

/**
 * Determinate progress overload of [HyloLoadingIndicator] (`D6`).
 */
@Composable
fun HyloLoadingIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    contentDescription: String? = "Loading",
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    LoadingIndicator(
        progress = progress,
        modifier = modifier.then(semanticsModifier),
        color = color,
    )
}

/**
 * Stable Hylo wrapper around M3 Expressive [ContainedLoadingIndicator] (`D6`).
 */
@Composable
fun HyloContainedLoadingIndicator(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    containerShape: Shape = LoadingIndicatorDefaults.containerShape,
    contentDescription: String? = "Loading",
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    ContainedLoadingIndicator(
        modifier = modifier.then(semanticsModifier),
        containerColor = containerColor,
        indicatorColor = indicatorColor,
        containerShape = containerShape,
    )
}

/**
 * Determinate progress overload of [HyloContainedLoadingIndicator] (`D6`).
 */
@Composable
fun HyloContainedLoadingIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    containerShape: Shape = LoadingIndicatorDefaults.containerShape,
    contentDescription: String? = "Loading",
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    ContainedLoadingIndicator(
        progress = progress,
        modifier = modifier.then(semanticsModifier),
        containerColor = containerColor,
        indicatorColor = indicatorColor,
        containerShape = containerShape,
    )
}

/**
 * Stable Hylo wrapper around Material 3 [PullToRefreshBox] that supplies the expressive morphing
 * [PullToRefreshDefaults.LoadingIndicator] by default (`D6`, `docs/creative/DIRECTION-wave1-m3e.md`).
 *
 * Uses [MaterialTheme.colorScheme.primaryContainer] for the pill container and
 * [MaterialTheme.colorScheme.onPrimaryContainer] for the morphing indicator shape, keeping WCAG AA+
 * contrast across Light, Standard Dark, and AMOLED Black themes while confining
 * [ExperimentalMaterial3ExpressiveApi] opt-ins to `ExpressivePrimitives.kt`.
 */
@Composable
fun HyloPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: PullToRefreshState = rememberPullToRefreshState(),
    contentAlignment: Alignment = Alignment.TopStart,
    enabled: Boolean = true,
    threshold: Dp = PullToRefreshDefaults.PositionalThreshold,
    refreshingContentDescription: String? = "Refreshing",
    indicator: @Composable BoxScope.() -> Unit = {
        val indicatorSemantics = when {
            isRefreshing -> Modifier.semantics(mergeDescendants = true) {
                if (refreshingContentDescription != null) {
                    this.contentDescription = refreshingContentDescription
                }
                this.liveRegion = LiveRegionMode.Polite
                this.progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            }
            state.distanceFraction > 0f -> Modifier.semantics(mergeDescendants = true) {
                if (refreshingContentDescription != null) {
                    this.contentDescription = refreshingContentDescription
                }
                this.progressBarRangeInfo = ProgressBarRangeInfo(
                    current = state.distanceFraction.coerceIn(0f, 1f),
                    range = 0f..1f,
                )
            }
            else -> Modifier.clearAndSetSemantics {}
        }
        PullToRefreshDefaults.LoadingIndicator(
            state = state,
            isRefreshing = isRefreshing,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .then(indicatorSemantics),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    },
    content: @Composable BoxScope.() -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
        state = state,
        contentAlignment = contentAlignment,
        indicator = indicator,
        enabled = enabled,
        threshold = threshold,
        content = content,
    )
}

/**
 * Semantics property exposing the resolved wave amplitude (`1f` expressive, `0f` calmer motion)
 * of [HyloWavyProgressBar] for TalkBack / accessibility verification (`W2-D10`).
 */
val HyloWavyAmplitudeKey: SemanticsPropertyKey<Float> =
    SemanticsPropertyKey("HyloWavyAmplitude")

var SemanticsPropertyReceiver.hyloWavyAmplitude: Float by HyloWavyAmplitudeKey

/**
 * Wave 2 M3E wavy linear progress bar for active tool-call telemetry (`W2-D10`,
 * `docs/creative/DIRECTION-wave2-chat.md` §0.1 & §2.E).
 *
 * Flattens wave amplitude to `0f` automatically when `Calmer Motion` is active.
 */
@Composable
fun HyloWavyProgressBar(
    modifier: Modifier = Modifier,
    calmerMotion: Boolean = LocalHyloCalmerMotion.current,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.primaryContainer,
    strokeWidth: Dp = 3.dp,
    wavelength: Dp = 24.dp,
    contentDescription: String? = "Tools running",
) {
    val density = LocalDensity.current
    val strokePx = with(density) { strokeWidth.toPx() }
    val stroke = remember(strokePx) {
        Stroke(width = strokePx, cap = StrokeCap.Round)
    }
    val resolvedAmplitude = if (calmerMotion) 0f else 1f

    LinearWavyProgressIndicator(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
                this.hyloWavyAmplitude = resolvedAmplitude
            },
        color = color,
        trackColor = trackColor,
        stroke = stroke,
        trackStroke = stroke,
        gapSize = WavyProgressIndicatorDefaults.LinearIndicatorTrackGapSize,
        amplitude = resolvedAmplitude,
        wavelength = wavelength,
    )
}

/**
 * Determinate overload of [HyloWavyProgressBar] (`W2-D10`).
 */
@Composable
fun HyloWavyProgressBar(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    calmerMotion: Boolean = LocalHyloCalmerMotion.current,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.primaryContainer,
    strokeWidth: Dp = 3.dp,
    wavelength: Dp = 24.dp,
    contentDescription: String? = "Tools running",
) {
    val density = LocalDensity.current
    val strokePx = with(density) { strokeWidth.toPx() }
    val stroke = remember(strokePx) {
        Stroke(width = strokePx, cap = StrokeCap.Round)
    }
    val resolvedAmplitude = if (calmerMotion) 0f else 1f

    LinearWavyProgressIndicator(
        progress = progress,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
                this.hyloWavyAmplitude = resolvedAmplitude
            },
        color = color,
        trackColor = trackColor,
        stroke = stroke,
        trackStroke = stroke,
        gapSize = WavyProgressIndicatorDefaults.LinearIndicatorTrackGapSize,
        amplitude = { resolvedAmplitude },
        wavelength = wavelength,
    )
}

/**
 * Menu item specification for [HyloFabMenu] (`W2-D9`, `docs/creative/DIRECTION-wave2-chat.md` §0.2 & §1.D).
 */
@Immutable
data class HyloFabMenuAction(
    val label: String,
    val icon: ImageVector,
    val isSecondary: Boolean = false,
    val testTag: String? = null,
    val onClick: () -> Unit,
)

/**
 * Wave 2 M3E expandable Floating Action Button menu (`FloatingActionButtonMenu` +
 * `ToggleFloatingActionButton` + `FloatingActionButtonMenuItem`, `W2-D9`, `W2-D10`).
 *
 * Enforces `56.dp` toggle bounds, spatial-fast icon crossfade (`AddComment` -> `Close`), and
 * `>= 48.dp` full-pill menu items.
 */
@Composable
fun HyloFabMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    items: List<HyloFabMenuAction>,
    modifier: Modifier = Modifier,
    collapsedIcon: ImageVector = Icons.Rounded.AddComment,
    expandedIcon: ImageVector = Icons.Rounded.Close,
    collapsedContentDescription: String = "New chat",
    expandedContentDescription: String = "Close new chat menu",
    toggleTestTag: String? = null,
) {
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val secondaryContainer = MaterialTheme.colorScheme.secondaryContainer
    val onSecondaryContainer = MaterialTheme.colorScheme.onSecondaryContainer

    FloatingActionButtonMenu(
        expanded = expanded,
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        button = {
            val tagModifier = if (toggleTestTag != null) Modifier.testTag(toggleTestTag) else Modifier
            ToggleFloatingActionButton(
                checked = expanded,
                onCheckedChange = onExpandedChange,
                modifier = tagModifier
                    .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
                    .semantics {
                        this.contentDescription =
                            if (expanded) expandedContentDescription else collapsedContentDescription
                    },
                containerColor = ToggleFloatingActionButtonDefaults.containerColor(
                    initialColor = primaryContainer,
                    finalColor = primaryContainer,
                ),
                containerSize = ToggleFloatingActionButtonDefaults.containerSize(
                    initialSize = 56.dp,
                    finalSize = 56.dp,
                ),
            ) {
                Crossfade(
                    targetState = expanded,
                    animationSpec = HyloMotion.effectsFast(),
                    label = "hylo_fab_menu_icon",
                ) { isOpen ->
                    Box(
                        modifier = Modifier.size(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isOpen) expandedIcon else collapsedIcon,
                            contentDescription = null,
                            tint = onPrimaryContainer,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
        },
    ) {
        for (item in items) {
            val itemContainer = if (item.isSecondary) secondaryContainer else primaryContainer
            val itemContent = if (item.isSecondary) onSecondaryContainer else onPrimaryContainer
            val itemTagModifier = if (item.testTag != null) Modifier.testTag(item.testTag) else Modifier
            FloatingActionButtonMenuItem(
                onClick = item.onClick,
                modifier = itemTagModifier
                    .heightIn(min = HyloMotion.MinimumTouchTarget)
                    .clip(HyloShapeTokens.Full),
                containerColor = itemContainer,
                contentColor = itemContent,
                icon = {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                    )
                },
                text = {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                },
            )
        }
    }
}

/**
 * Wave 2 M3E Floating Composer Dock capsule (`W2-D9`, `W2-D10`,
 * `docs/creative/DIRECTION-wave2-chat.md` §0.3 & §3.3).
 *
 * Uses `HyloShapeTokens.ExtraLarge` (`28.dp`), `surfaceContainerHigh`, subtle `1.dp` `outlineVariant`
 * border in dark / AMOLED mode, `tonalElevation = 3.dp`, and `shadowElevation = 6.dp`, while supporting
 * multiline (`maxLines = 5`) text expansion and an optional top attachment thumbnail strip without clipping.
 */
@Composable
fun HyloFloatingComposerBar(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shape: Shape = HyloShapeTokens.ExtraLarge,
    tonalElevation: Dp = 3.dp,
    shadowElevation: Dp = 6.dp,
    showBorder: Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
    contentPadding: PaddingValues = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
    backdropState: HyloBackdropState? = null,
    topContent: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val barContent: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (topContent != null) {
                topContent()
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .padding(contentPadding),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = content,
            )
        }
    }

    if (backdropState != null) {
        val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        Box(
            modifier = modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (isDarkSurface) 4.dp else 8.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.16f),
                    spotColor = Color.Black.copy(alpha = 0.18f),
                )
                .hyloFrostedGlass(
                    backdropState = backdropState,
                    shape = shape,
                    blurRadius = 22.dp,
                    fallbackColor = containerColor.copy(alpha = 0.94f),
                ),
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                barContent()
            }
        }
    } else {
        val border = if (showBorder) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        } else {
            null
        }
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            tonalElevation = tonalElevation,
            shadowElevation = shadowElevation,
            border = border,
            content = barContent,
        )
    }
}

/**
 * Primary action mode of [HyloSplitSendButton] (`W2-D6`, `docs/creative/DIRECTION-wave2-chat.md` §0.4 & §3.3).
 */
enum class HyloSplitSendMode {
    SEND,
    STEER,
    STOP,
}

/**
 * Wave 2 M3E `SplitButtonLayout` send / steer / stop control (`W2-D9`, `W2-D10`,
 * `docs/creative/DIRECTION-wave2-chat.md` §0.4 & §3.3).
 *
 * Enforces a `48.dp` accessible touch envelope on both leading and trailing halves with `2.dp`
 * inner split spacing and an anchored dropdown menu slot for `Queue`, `Steer`, `Undo last turn`,
 * and `Stop turn`.
 */
@Composable
fun HyloSplitSendButton(
    mode: HyloSplitSendMode,
    enabled: Boolean,
    expanded: Boolean,
    onLeadClick: () -> Unit,
    onExpandToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    trailingEnabled: Boolean = true,
    leadContentDescription: String = when (mode) {
        HyloSplitSendMode.SEND -> "Send message"
        HyloSplitSendMode.STEER -> "Steer turn"
        HyloSplitSendMode.STOP -> "Stop turn"
    },
    trailContentDescription: String = "More send actions",
    dropdownContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val (targetContainer, targetContent) = when (mode) {
        HyloSplitSendMode.SEND -> colorScheme.primary to colorScheme.onPrimary
        HyloSplitSendMode.STEER -> colorScheme.primaryContainer to colorScheme.onPrimaryContainer
        HyloSplitSendMode.STOP -> colorScheme.errorContainer to colorScheme.onErrorContainer
    }
    val activeContainer by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = HyloMotion.effectsDefault(),
        label = "hylo_split_send_container",
    )
    val activeContent by animateColorAsState(
        targetValue = targetContent,
        animationSpec = HyloMotion.effectsDefault(),
        label = "hylo_split_send_content",
    )
    val buttonColors = ButtonDefaults.buttonColors(
        containerColor = activeContainer,
        contentColor = activeContent,
        disabledContainerColor = colorScheme.surfaceContainerHighest,
        disabledContentColor = colorScheme.onSurfaceVariant,
    )
    val isIdleSend = mode == HyloSplitSendMode.SEND && !enabled && !expanded
    val trailingContainer by animateColorAsState(
        targetValue = if (isIdleSend) colorScheme.surfaceContainerHighest else targetContainer,
        animationSpec = HyloMotion.effectsDefault(),
        label = "hylo_split_send_trail_container",
    )
    val trailingContent by animateColorAsState(
        targetValue = if (isIdleSend) colorScheme.onSurfaceVariant else targetContent,
        animationSpec = HyloMotion.effectsDefault(),
        label = "hylo_split_send_trail_content",
    )
    val trailingColors = ButtonDefaults.buttonColors(
        containerColor = trailingContainer,
        contentColor = trailingContent,
        disabledContainerColor = colorScheme.surfaceContainerHighest,
        disabledContentColor = colorScheme.onSurfaceVariant,
    )
    val leadIcon = when (mode) {
        HyloSplitSendMode.SEND -> Icons.AutoMirrored.Rounded.Send
        HyloSplitSendMode.STEER -> Icons.Rounded.Bolt
        HyloSplitSendMode.STOP -> Icons.Rounded.Stop
    }
    val haptics = rememberHyloHaptics()
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.spatialFast(),
        label = "hylo_split_send_arrow",
    )

    Box(modifier = modifier) {
        SplitButtonLayout(
            spacing = 2.dp,
            leadingButton = {
                SplitButtonDefaults.LeadingButton(
                    onClick = {
                        val event = when (mode) {
                            HyloSplitSendMode.SEND -> HyloHapticEvent.CONFIRM
                            HyloSplitSendMode.STEER -> HyloHapticEvent.TAP
                            HyloSplitSendMode.STOP -> HyloHapticEvent.REJECT
                        }
                        haptics(event)
                        onLeadClick()
                    },
                    enabled = enabled,
                    modifier = Modifier
                        .widthIn(min = HyloMotion.MinimumTouchTarget)
                        .heightIn(min = HyloMotion.MinimumTouchTarget)
                        .semantics { this.contentDescription = leadContentDescription },
                    shapes = SplitButtonDefaults.leadingButtonShapesFor(44.dp),
                    colors = buttonColors,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = leadIcon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
            trailingButton = {
                SplitButtonDefaults.TrailingButton(
                    checked = expanded,
                    onCheckedChange = { next ->
                        haptics(HyloHapticEvent.TICK)
                        onExpandToggle(next)
                    },
                    enabled = trailingEnabled,
                    modifier = Modifier
                        .widthIn(min = HyloMotion.MinimumTouchTarget)
                        .heightIn(min = HyloMotion.MinimumTouchTarget)
                        .semantics { this.contentDescription = trailContentDescription },
                    shapes = SplitButtonDefaults.trailingButtonShapesFor(44.dp),
                    colors = trailingColors,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(arrowRotation),
                    )
                }
            },
        )

        if (dropdownContent != null) {
            HyloSegmentedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { onExpandToggle(false) },
                content = dropdownContent,
            )
        }
    }
}

@Immutable
data class HyloNavBarItem(
    val key: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String? = null,
    val badgeCount: Int = 0,
    val hasAttention: Boolean = false,
)

/**
 * Floating M3 Expressive capsule navigation bar with asymmetric spring-sliding active pill
 * (`essentials`-inspired), tactile tick haptics, and `Calmer Motion` compliance.
 */
@Composable
fun HyloFloatingBottomBar(
    items: List<HyloNavBarItem>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdropState: HyloBackdropState? = null,
) {
    if (items.isEmpty()) return

    val haptics = rememberHyloHaptics()
    val calmerMotion = LocalHyloCalmerMotion.current
    val density = LocalDensity.current
    val colorScheme = MaterialTheme.colorScheme
    val isDarkSurface = colorScheme.surface.luminance() < 0.5f

    val itemBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val pillLeft = remember { Animatable(0f) }
    val pillRight = remember { Animatable(0f) }
    var pillPlaced by remember { mutableStateOf(false) }

    val selectedBounds = itemBounds[selectedIndex]
    val targetLeft = selectedBounds?.first
    val targetRight = selectedBounds?.second
    val pillSpecs = HyloMotion.spatialPillSpecs()

    LaunchedEffect(targetLeft, targetRight, calmerMotion) {
        if (targetLeft == null || targetRight == null) return@LaunchedEffect
        if (!pillPlaced || calmerMotion) {
            pillLeft.snapTo(targetLeft)
            pillRight.snapTo(targetRight)
            pillPlaced = true
            return@LaunchedEffect
        }
        val movingRight = targetLeft > pillLeft.value
        val lead = pillSpecs.lead
        val trail = pillSpecs.trail
        launch { pillLeft.animateTo(targetLeft, if (movingRight) trail else lead) }
        launch { pillRight.animateTo(targetRight, if (movingRight) lead else trail) }
    }

    val pillColor = colorScheme.secondaryContainer.copy(
        alpha = if (backdropState != null) 0.84f else 1f,
    )

    val isCompactFiveUp = items.size >= 5
    val itemHorizontalPadding = if (isCompactFiveUp) 2.dp else 4.dp
    val outerHorizontalPadding = if (isCompactFiveUp) 12.dp else 16.dp

    val barInnerContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (pillPlaced) {
                val pillWidthDp = with(density) { (pillRight.value - pillLeft.value).coerceAtLeast(0f).toDp() }
                Box(
                    modifier = Modifier
                        .offset { IntOffset(pillLeft.value.roundToInt(), 0) }
                        .width(pillWidthDp)
                        .height(52.dp)
                        .clip(CircleShape)
                        .background(pillColor),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, item ->
                    val isSelected = selectedIndex == index
                    val bounds = itemBounds[index]
                    val coverage = if (pillPlaced && bounds != null && (bounds.second - bounds.first) > 0f) {
                        val overlap = (minOf(bounds.second, pillRight.value) - maxOf(bounds.first, pillLeft.value))
                            .coerceAtLeast(0f)
                        (overlap / (bounds.second - bounds.first)).coerceIn(0f, 1f)
                    } else if (isSelected) {
                        1f
                    } else {
                        0f
                    }
                    val tint = lerp(
                        colorScheme.onSurfaceVariant,
                        colorScheme.onSecondaryContainer,
                        coverage,
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (isSelected && !calmerMotion) 1.08f else 1f,
                        animationSpec = HyloMotion.spatialFast(),
                        label = "nav_icon_pop_$index",
                    )
                    val tagModifier = if (item.testTag != null) Modifier.testTag(item.testTag) else Modifier
                    val initialFallbackBg = if (!pillPlaced && isSelected) {
                        pillColor
                    } else {
                        Color.Transparent
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .onPlaced { coords ->
                                val x = coords.positionInParent().x
                                itemBounds[index] = x to (x + coords.size.width)
                            }
                            .then(tagModifier)
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = 52.dp,
                            )
                            .clip(HyloShapeTokens.Full)
                            .background(initialFallbackBg)
                            .clickable(role = Role.Tab) {
                                haptics(HyloHapticEvent.TICK)
                                onSelectIndex(index)
                            }
                            .semantics { this.selected = isSelected }
                            .padding(horizontal = itemHorizontalPadding, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val iconContent: @Composable () -> Unit = {
                            Icon(
                                imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier
                                    .size(20.dp)
                                    .scale(iconScale),
                            )
                        }
                        if (item.badgeCount > 0 || item.hasAttention) {
                            val badgeContainerColor = if (item.hasAttention) {
                                colorScheme.error
                            } else {
                                colorScheme.primary
                            }
                            val badgeContentColor = if (item.hasAttention) {
                                colorScheme.onError
                            } else {
                                colorScheme.onPrimary
                            }
                            BadgedBox(
                                badge = {
                                    if (item.badgeCount > 0) {
                                        Badge(
                                            containerColor = badgeContainerColor,
                                            contentColor = badgeContentColor,
                                        ) {
                                            Text(
                                                text = if (item.badgeCount > 99) "99+" else item.badgeCount.toString(),
                                                maxLines = 1,
                                            )
                                        }
                                    } else {
                                        Badge(
                                            containerColor = badgeContainerColor,
                                        )
                                    }
                                },
                            ) {
                                iconContent()
                            }
                        } else {
                            iconContent()
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = item.label,
                            style = if (isSelected) {
                                MaterialTheme.typography.labelSmallEmphasized
                            } else {
                                MaterialTheme.typography.labelSmall
                            },
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    HyloFloatingChromeScrim(
        fadeHeight = 12.dp,
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = outerHorizontalPadding, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (backdropState != null) {
                Box(
                    modifier = modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .shadow(
                            elevation = if (isDarkSurface) 4.dp else 8.dp,
                            shape = HyloShapeTokens.Full,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = 0.16f),
                            spotColor = Color.Black.copy(alpha = 0.18f),
                        )
                        .hyloFrostedGlass(
                            backdropState = backdropState,
                            shape = HyloShapeTokens.Full,
                            blurRadius = 24.dp,
                            fallbackColor = colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                        ),
                ) {
                    barInnerContent()
                }
            } else {
                Surface(
                    modifier = modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth(),
                    shape = HyloShapeTokens.Full,
                    color = colorScheme.surfaceContainerHigh,
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    border = if (isDarkSurface) BorderStroke(1.dp, colorScheme.outlineVariant) else null,
                    content = barInnerContent,
                )
            }
        }
    }
}

/**
 * Paints a vertical surface-matched scrim behind floating bottom chrome (such as
 * [HyloFloatingBottomBar] or the chat composer dock) so scrolled content fades out cleanly above
 * the floating capsule and never bleeds into the gesture-bar area below it.
 */
@Composable
fun HyloFloatingChromeScrim(
    modifier: Modifier = Modifier,
    surfaceColor: Color = MaterialTheme.colorScheme.surface,
    fadeHeight: Dp = 16.dp,
    contentAlignment: Alignment = Alignment.BottomCenter,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.28f to surfaceColor.copy(alpha = 0.72f),
                        0.55f to surfaceColor,
                        1.0f to surfaceColor,
                    ),
                ),
            )
            .padding(top = fadeHeight),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/**
 * Responsive hero action bar that arranges one full-width primary action above a balanced 2-column
 * grid of secondary actions on compact phone widths (`< compactMaxWidth`), avoiding orphaned pills
 * on narrow viewports while flowing horizontally on wider screens.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HyloHeroActionBar(
    primaryAction: @Composable (Modifier) -> Unit,
    secondaryActions: List<@Composable (Modifier) -> Unit>,
    modifier: Modifier = Modifier,
    compactMaxWidth: Dp = 460.dp,
    spacing: Dp = 8.dp,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth < compactMaxWidth) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                primaryAction(Modifier.fillMaxWidth())
                for (rowActions in secondaryActions.chunked(2)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (action in rowActions) {
                            action(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                primaryAction(Modifier)
                for (action in secondaryActions) {
                    action(Modifier)
                }
            }
        }
    }
}

/**
 * Wave 3 M3E `HorizontalMultiBrowseCarousel` wrapper for Skills Hub featured cards (`ROADMAP` Wave 3).
 * Masks each item with M3E `largeIncreased` (`20.dp`) corners and enforces consistent spacing.
 */
@Composable
fun <T> HyloMultiBrowseCarousel(
    items: List<T>,
    preferredItemWidth: Dp,
    modifier: Modifier = Modifier,
    itemSpacing: Dp = 10.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    itemContent: @Composable (item: T, maskShape: Shape) -> Unit,
) {
    if (items.isEmpty()) return
    val carouselState = rememberCarouselState { items.size }
    HorizontalMultiBrowseCarousel(
        state = carouselState,
        preferredItemWidth = preferredItemWidth,
        modifier = modifier.fillMaxWidth(),
        itemSpacing = itemSpacing,
        contentPadding = contentPadding,
    ) { index ->
        val item = items[index]
        Box(
            modifier = Modifier.maskClip(HyloShapeTokens.LargeIncreased),
        ) {
            itemContent(item, HyloShapeTokens.LargeIncreased)
        }
    }
}

/**
 * Wave 3 Fitbit-inspired animated quota ring (`ROADMAP` Wave 3 & `DIRECTION-wave1-m3e.md`).
 *
 * Uses [HyloMotion.spatialDefault] for sweep geometry and zero-overshoot [HyloMotion.effectsDefault]
 * for stroke color transitions; honors [LocalHyloCalmerMotion].
 */
@Composable
fun HyloQuotaRing(
    progress: Float,
    valueLabel: String,
    caption: String,
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    strokeWidth: Dp = 8.dp,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentDescription: String = "$caption: $valueLabel",
) {
    val clamped = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = HyloMotion.spatialDefault(),
        label = "hylo_quota_ring_sweep",
    )
    val animatedActiveColor by animateColorAsState(
        targetValue = activeColor,
        animationSpec = HyloMotion.effectsDefault(),
        label = "hylo_quota_ring_color",
    )

    Column(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                this.contentDescription = contentDescription
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier.size(size),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(size)) {
                val strokePx = strokeWidth.toPx()
                val arcSize = Size(
                    width = this.size.width - strokePx,
                    height = this.size.height - strokePx,
                )
                val topLeft = Offset(strokePx / 2f, strokePx / 2f)
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                if (animatedProgress > 0.005f) {
                    drawArc(
                        color = animatedActiveColor,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
            }
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
        Text(
            text = caption,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

private class MorphPolygonShape(
    private val morph: Morph,
    private val progress: Float,
) : Shape {
    private val workPath = Path()

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        workPath.rewind()
        morph.toPath(progress = progress.coerceIn(0f, 1f), path = workPath)
        val scaleMatrix = Matrix().apply {
            scale(x = size.width, y = size.height)
        }
        workPath.transform(scaleMatrix)
        val boundsCenter = workPath.getBounds().center
        workPath.translate(size.center - boundsCenter)
        return Outline.Generic(workPath)
    }
}
