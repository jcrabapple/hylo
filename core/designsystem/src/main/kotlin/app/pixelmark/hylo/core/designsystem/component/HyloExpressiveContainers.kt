@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.core.designsystem.component

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.SecureFlagPolicy
import com.materialkolor.ktx.toColor
import com.materialkolor.ktx.toHct
import app.pixelmark.hylo.core.designsystem.color.HyloColorTokens
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import kotlin.math.abs

private fun ColorScheme.isAmoledBlack(): Boolean = surface == HyloColorTokens.AmoledSurface

private fun ColorScheme.amoledHairline(): BorderStroke? =
    if (isAmoledBlack()) BorderStroke(1.dp, outlineVariant) else null

/**
 * Shared defaults for native Material 3 [androidx.compose.material3.SegmentedListItem] stacks
 * (`2.dp` vertical gaps, `16.dp` outer corners, `4.dp` inner seams, and `48.dp` min touch height).
 */
object HyloSegmentedListDefaults {
    val Spacing: Dp = 2.dp

    @Composable
    fun colors(
        containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor: Color = contentColorFor(containerColor).takeOrElse { MaterialTheme.colorScheme.onSurface },
        supportingContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
        leadingContentColor: Color = contentColor,
        trailingContentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
        selectedContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
        selectedContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedLeadingContentColor: Color = selectedContentColor,
        selectedTrailingContentColor: Color = selectedContentColor,
        selectedSupportingContentColor: Color = selectedContentColor,
    ): ListItemColors = ListItemDefaults.segmentedColors(
        containerColor = containerColor,
        contentColor = contentColor,
        supportingContentColor = supportingContentColor,
        leadingContentColor = leadingContentColor,
        trailingContentColor = trailingContentColor,
        selectedContainerColor = selectedContainerColor,
        selectedContentColor = selectedContentColor,
        selectedLeadingContentColor = selectedLeadingContentColor,
        selectedTrailingContentColor = selectedTrailingContentColor,
        selectedSupportingContentColor = selectedSupportingContentColor,
    )
}

/**
 * Vertical stack for native Material 3 [androidx.compose.material3.SegmentedListItem] rows
 * preserving Hylo's `2.dp` inter-item gap.
 */
@Composable
fun HyloSegmentedListGroup(
    modifier: Modifier = Modifier,
    spacing: Dp = HyloSegmentedListDefaults.Spacing,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/**
 * Standard modifier for native Material 3 [androidx.compose.material3.SegmentedListItem] rows:
 * full width, `48.dp` minimum touch height ([HyloMotion.MinimumTouchTarget]), and a `1.dp`
 * `outlineVariant` hairline border on AMOLED Pure-Black surfaces.
 */
fun Modifier.hyloSegmentedListItem(
    index: Int,
    count: Int,
    minHeight: Dp = HyloMotion.MinimumTouchTarget,
): Modifier = composed {
    val scheme = MaterialTheme.colorScheme
    val hairlineModifier = if (scheme.isAmoledBlack()) {
        Modifier.border(
            width = 1.dp,
            color = scheme.outlineVariant,
            shape = HyloShapeTokens.segmentedItemShape(index = index, count = count),
        )
    } else {
        Modifier
    }
    this
        .fillMaxWidth()
        .defaultMinSize(minHeight = minHeight)
        .then(hairlineModifier)
}

/**
 * M3 Expressive grouped tonal container for rich multi-control cards that cannot fit native
 * `SegmentedListItem` slots (`16.dp` [HyloShapeTokens.LargeRadius] outer corners by default, or
 * `20.dp` [HyloShapeTokens.LargeIncreasedRadius] for standalone callout cards; `4.dp`
 * [HyloShapeTokens.ExtraSmall] inner seams; `2.dp` gaps; hairline borders on AMOLED Pure-Black).
 */
@Composable
fun HyloSegmentedCardGroup(
    modifier: Modifier = Modifier,
    outerRadius: Dp = HyloShapeTokens.LargeRadius,
    spacing: Dp = HyloSegmentedListDefaults.Spacing,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(outerRadius),
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = MaterialTheme.colorScheme.amoledHairline(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

/**
 * Rich multi-control card segment inside [HyloSegmentedCardGroup] with `4.dp`
 * ([HyloShapeTokens.ExtraSmall]) inner seams. Standard interactive list rows should use native
 * Material 3 `SegmentedListItem` instead.
 */
@Composable
fun HyloSegmentedCardItem(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor: Color = contentColorFor(containerColor).takeOrElse { MaterialTheme.colorScheme.onSurface },
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onClick != null) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = HyloShapeTokens.ExtraSmall,
            color = containerColor,
            contentColor = contentColor,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    } else {
        Surface(
            shape = HyloShapeTokens.ExtraSmall,
            color = containerColor,
            contentColor = contentColor,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

/**
 * Standalone M3E rich-card container for `LazyColumn` sequences of multi-control cards that cannot
 * fit native `SegmentedListItem` slots. Uses index-based outer/inner corner compression aligned to
 * [HyloShapeTokens] (`16.dp` outer corners, `4.dp` inner seams) and AMOLED hairlines.
 */
@Composable
fun HyloRichSegmentedCard(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    outerRadius: Dp = HyloShapeTokens.LargeRadius,
    innerRadius: Dp = HyloShapeTokens.ExtraSmallRadius,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor: Color = contentColorFor(containerColor).takeOrElse { MaterialTheme.colorScheme.onSurface },
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = HyloShapeTokens.segmentedItemShape(
        index = index,
        count = count,
        outerRadius = outerRadius,
        innerRadius = innerRadius,
    )
    val border = MaterialTheme.colorScheme.amoledHairline()
    if (onClick != null) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            border = border,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    } else {
        Surface(
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            border = border,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

/**
 * Deprecated wrapper superseded by native Material 3 `SegmentedListItem` (for standard interactive
 * rows) and [HyloRichSegmentedCard] (for rich multi-control `LazyColumn` cards).
 */
@Deprecated(
    message = "Use native Material 3 SegmentedListItem for standard interactive rows, or HyloRichSegmentedCard for rich multi-control LazyColumn cards.",
    replaceWith = ReplaceWith(
        "HyloRichSegmentedCard(index = index, count = count, modifier = modifier, outerRadius = outerRadius, innerRadius = innerRadius, containerColor = containerColor, contentColor = contentColor, onClick = onClick, enabled = enabled, content = content)",
    ),
)
@Composable
fun HyloGroupedRowContainer(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    outerRadius: Dp = HyloShapeTokens.LargeRadius,
    innerRadius: Dp = HyloShapeTokens.ExtraSmallRadius,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor: Color = contentColorFor(containerColor).takeOrElse { MaterialTheme.colorScheme.onSurface },
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    HyloRichSegmentedCard(
        index = index,
        count = count,
        modifier = modifier,
        outerRadius = outerRadius,
        innerRadius = innerRadius,
        containerColor = containerColor,
        contentColor = contentColor,
        onClick = onClick,
        enabled = enabled,
        content = content,
    )
}

@Composable
fun HyloExpandableSection(
    title: String,
    itemCount: Int,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.spatialFast(),
        label = "expand_chevron",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(HyloShapeTokens.Medium)
                .clickable(role = Role.Button) {
                    haptics(HyloHapticEvent.TICK)
                    onToggleExpand()
                }
                .semantics {
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f, fill = false),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ) {
                            Text(
                                text = itemCount.toString(),
                                style = MaterialTheme.typography.labelSmallEmphasized,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(22.dp)
                    .rotate(chevronRotation),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                fadeIn(animationSpec = HyloMotion.effectsFast()),
            exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                fadeOut(animationSpec = HyloMotion.effectsFast()),
        ) {
            HyloSegmentedCardGroup(content = content)
        }
    }
}

@Composable
fun <T> HyloConnectedButtonGroup(
    items: List<T>,
    selectedItem: T,
    onSelect: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    iconProvider: ((T) -> ImageVector)? = null,
    itemTestTag: ((T) -> String)? = null,
    accessibilityRole: Role = Role.RadioButton,
) {
    if (items.isEmpty()) return
    val haptics = rememberHyloHaptics()
    val scheme = MaterialTheme.colorScheme
    val buttonColors = ToggleButtonDefaults.colors(
        containerColor = scheme.surfaceContainer,
        contentColor = scheme.onSurface,
        disabledContainerColor = scheme.onSurface.copy(alpha = 0.1f),
        disabledContentColor = scheme.onSurfaceVariant.copy(alpha = 0.38f),
        checkedContainerColor = scheme.primary,
        checkedContentColor = scheme.onPrimary,
    )

    Surface(
        shape = HyloShapeTokens.LargeIncreased,
        color = scheme.surfaceContainerLow,
        contentColor = scheme.onSurface,
        border = scheme.amoledHairline(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = selectedItem == item
                val tagModifier = itemTestTag?.invoke(item)?.let { Modifier.testTag(it) } ?: Modifier
                val buttonContent: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val icon = iconProvider?.invoke(item)
                        if (icon != null) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = labelProvider(item),
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.hyloMarquee(),
                        )
                    }
                }
                val buttonModifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .semantics {
                        role = accessibilityRole
                        if (accessibilityRole == Role.Tab) {
                            selected = isSelected
                        }
                    }
                    .then(tagModifier)

                if (items.size == 1) {
                    ToggleButton(
                        checked = isSelected,
                        onCheckedChange = {
                            haptics(HyloHapticEvent.TICK)
                            onSelect(item)
                        },
                        colors = buttonColors,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = buttonModifier,
                        content = buttonContent,
                    )
                } else {
                    val shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        items.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    }
                    ToggleButton(
                        checked = isSelected,
                        onCheckedChange = {
                            haptics(HyloHapticEvent.TICK)
                            onSelect(item)
                        },
                        shapes = shapes,
                        colors = buttonColors,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = buttonModifier,
                        content = buttonContent,
                    )
                }
            }
        }
    }
}

@Stable
class HyloSpotlightMenuState {
    var activeKey by mutableStateOf<Any?>(null)
}

val LocalHyloSpotlightMenuState = compositionLocalOf { HyloSpotlightMenuState() }

fun Modifier.hyloSpotlightDim(itemKey: Any): Modifier = composed {
    val state = LocalHyloSpotlightMenuState.current
    val calmerMotion = LocalHyloCalmerMotion.current
    val shouldDim = state.activeKey != null && state.activeKey != itemKey
    val alpha by animateFloatAsState(
        targetValue = if (shouldDim) 0.42f else 1f,
        animationSpec = HyloMotion.effectsDefault(),
        label = "spotlight_alpha",
    )
    val blurDp by animateDpAsState(
        targetValue = if (shouldDim && !calmerMotion) 6.dp else 0.dp,
        animationSpec = HyloMotion.effectsDefault(),
        label = "spotlight_blur",
    )

    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.dp) {
        Modifier.blur(blurDp)
    } else {
        Modifier
    }

    this
        .graphicsLayer { this.alpha = alpha }
        .then(blurModifier)
}

@Composable
fun HyloSegmentedDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    spotlightKey: Any? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (spotlightKey != null) {
        val spotlightState = LocalHyloSpotlightMenuState.current
        DisposableEffect(expanded, spotlightKey) {
            if (expanded) {
                spotlightState.activeKey = spotlightKey
            } else if (spotlightState.activeKey == spotlightKey) {
                spotlightState.activeKey = null
            }
            onDispose {
                if (spotlightState.activeKey == spotlightKey) {
                    spotlightState.activeKey = null
                }
            }
        }
    }

    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = if (isDarkSurface) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            shadowElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .padding(4.dp)
                    .clip(RoundedCornerShape(16.dp)),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                content = content,
            )
        }
    }
}

/**
 * Centered Material 3 Expressive segmented action menu displayed inside a [Dialog] for comfortable
 * one-handed reach (used for long-press session menus and similar list item context actions).
 */
@Composable
fun HyloCenteredSegmentedMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    spotlightKey: Any? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (spotlightKey != null) {
        val spotlightState = LocalHyloSpotlightMenuState.current
        DisposableEffect(expanded, spotlightKey) {
            if (expanded) {
                spotlightState.activeKey = spotlightKey
            } else if (spotlightState.activeKey == spotlightKey) {
                spotlightState.activeKey = null
            }
            onDispose {
                if (spotlightState.activeKey == spotlightKey) {
                    spotlightState.activeKey = null
                }
            }
        }
    }

    if (!expanded) return

    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Dialog(onDismissRequest = onDismissRequest) {
        Surface(
            shape = HyloShapeTokens.ExtraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = if (isDarkSurface) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            shadowElevation = 6.dp,
            modifier = modifier
                .fillMaxWidth()
                .widthIn(min = 240.dp, max = 320.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!title.isNullOrBlank() || !subtitle.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (!title.isNullOrBlank()) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp)),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
fun HyloSegmentedMenuSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .semantics { heading() },
    )
}

@Composable
fun HyloSegmentedMenuDivider(
    modifier: Modifier = Modifier,
) {
    HorizontalDivider(
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        modifier = modifier.padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
fun HyloSegmentedMenuSection(
    title: String,
    modifier: Modifier = Modifier,
    showTopDivider: Boolean = false,
    headerTestTag: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (showTopDivider) {
            HyloSegmentedMenuDivider()
        }
        HyloSegmentedMenuSectionHeader(
            title = title,
            modifier = if (headerTestTag != null) Modifier.testTag(headerTestTag) else Modifier,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp)),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

@Composable
fun HyloSegmentedMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailingBadge: String? = null,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
) {
    val haptics = rememberHyloHaptics()
    val scheme = MaterialTheme.colorScheme
    val fgColor = if (isDestructive) scheme.error else scheme.onSurface

    Surface(
        shape = HyloShapeTokens.ExtraSmall,
        color = scheme.surfaceContainerHigh,
        contentColor = fgColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        DropdownMenuItem(
            text = { Text(text = text) },
            leadingIcon = icon?.let { vector ->
                { Icon(imageVector = vector, contentDescription = null) }
            },
            trailingIcon = trailingBadge?.let { badge ->
                {
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHighest,
                        contentColor = scheme.onSurfaceVariant,
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            },
            enabled = enabled,
            colors = MenuDefaults.itemColors(
                textColor = fgColor,
                leadingIconColor = fgColor,
                trailingIconColor = fgColor,
                disabledTextColor = scheme.onSurface.copy(alpha = 0.38f),
                disabledLeadingIconColor = scheme.onSurface.copy(alpha = 0.38f),
                disabledTrailingIconColor = scheme.onSurface.copy(alpha = 0.38f),
            ),
            onClick = {
                haptics(if (isDestructive) HyloHapticEvent.REJECT else HyloHapticEvent.TAP)
                onClick()
            },
            modifier = modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
        )
    }
}

@Composable
fun HyloBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    ),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    secure: Boolean = false,
    showDragHandle: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val properties = remember(secure) {
        ModalBottomSheetProperties(
            securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier.statusBarsPadding(),
        sheetState = sheetState,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = containerColor,
        contentColor = contentColorFor(containerColor).takeOrElse { MaterialTheme.colorScheme.onSurface },
        dragHandle = null,
        properties = properties,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding(),
        ) {
            if (showDragHandle) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    BottomSheetDefaults.DragHandle()
                }
            }
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    content = content,
                )
                if (showDragHandle) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                brush = Brush.verticalGradient(
                                    colors = listOf(containerColor, Color.Transparent),
                                ),
                            ),
                    )
                }
            }
        }
    }
}

internal fun resolveCategoryBadgeColors(
    categoryKey: String,
    isLight: Boolean,
): Pair<Color, Color> {
    val seeds = HyloColorTokens.CuratedAgentSeeds
    val baseSeed = seeds[abs(categoryKey.hashCode()) % seeds.size]
    val hct = baseSeed.toHct()
    return if (isLight) {
        val bg = hct.withTone(90.0).withChroma(minOf(hct.chroma, 28.0)).toColor()
        val fg = hct.withTone(30.0).withChroma(maxOf(hct.chroma, 42.0)).toColor()
        bg to fg
    } else {
        val bg = hct.withTone(22.0).withChroma(minOf(hct.chroma, 30.0)).toColor()
        val fg = hct.withTone(86.0).withChroma(minOf(hct.chroma, 48.0)).toColor()
        bg to fg
    }
}

@Composable
fun HyloCategoryIconBadge(
    categoryKey: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
) {
    val isLight = MaterialTheme.colorScheme.surface.luminance() >= 0.5f
    val (containerColor, tintColor) = remember(categoryKey, isLight) {
        resolveCategoryBadgeColors(categoryKey = categoryKey, isLight = isLight)
    }

    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = tintColor,
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
fun HyloSplitSwitchDivider(modifier: Modifier = Modifier) {
    VerticalDivider(
        modifier = modifier
            .height(28.dp)
            .width(1.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

fun Modifier.hyloMarquee(): Modifier = composed {
    if (LocalHyloCalmerMotion.current) {
        Modifier
    } else {
        Modifier.basicMarquee(
            iterations = Int.MAX_VALUE,
            initialDelayMillis = 1500,
        )
    }
}
