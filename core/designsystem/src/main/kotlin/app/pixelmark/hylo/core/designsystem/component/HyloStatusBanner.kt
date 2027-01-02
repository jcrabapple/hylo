package app.pixelmark.hylo.core.designsystem.component

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.R
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens

enum class HyloStatusBannerTone {
    INFO,
    ERROR,
}

object HyloStatusBannerTestTags {
    const val ROOT = "hylo_status_banner"
    const val MESSAGE = "hylo_status_banner_message"
    const val ACTION_BUTTON = "hylo_status_banner_action"
    const val DISMISS_BUTTON = "hylo_status_banner_dismiss"
    const val DETAILS_TOGGLE = "hylo_status_banner_details_toggle"
    const val DETAILS_CONTENT = "hylo_status_banner_details_content"
    const val DETAILS_COPY_BUTTON = "hylo_status_banner_details_copy"
}

/**
 * Shared actionable status/error banner used across Hylo workspace hubs.
 *
 * - Uses [HyloShapeTokens.Medium] and semantic `errorContainer`/`onErrorContainer` colors for errors.
 * - Sets [LiveRegionMode.Assertive] for [HyloStatusBannerTone.ERROR] and [LiveRegionMode.Polite]
 *   for [HyloStatusBannerTone.INFO].
 * - Never clips primary copy at three lines; supports an optional primary recovery button,
 *   dismiss button, and expandable technical details with copy support.
 * - Enforces [HyloMotion.MinimumTouchTarget] on all interactive buttons.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HyloStatusBanner(
    message: String,
    tone: HyloStatusBannerTone,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    technicalDetails: String? = null,
    dismissContentDescription: String = stringResource(R.string.ds_status_banner_dismiss),
) {
    val isError = tone == HyloStatusBannerTone.ERROR
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    val cleanDetails = technicalDetails?.trim()?.takeIf { it.isNotEmpty() }
    val hasAction = !actionLabel.isNullOrBlank() && onAction != null
    var detailsExpanded by rememberSaveable(message, cleanDetails) { mutableStateOf(false) }
    var copiedDetails by rememberSaveable(message, cleanDetails) { mutableStateOf(false) }
    val context = LocalContext.current
    val calmerMotion = LocalHyloCalmerMotion.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
            },
        shape = HyloShapeTokens.Medium,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(HyloStatusBannerTestTags.MESSAGE),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(HyloStatusBannerTestTags.DISMISS_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = dismissContentDescription,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (hasAction || cleanDetails != null) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (hasAction) {
                        if (isError) {
                            Button(
                                onClick = onAction,
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag(HyloStatusBannerTestTags.ACTION_BUTTON),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                            ) {
                                Text(
                                    text = actionLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        } else {
                            FilledTonalButton(
                                onClick = onAction,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary,
                                ),
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag(HyloStatusBannerTestTags.ACTION_BUTTON),
                            ) {
                                Text(
                                    text = actionLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }

                    if (cleanDetails != null) {
                        TextButton(
                            onClick = { detailsExpanded = !detailsExpanded },
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(HyloStatusBannerTestTags.DETAILS_TOGGLE),
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = contentColor,
                            ),
                        ) {
                            Text(
                                text = stringResource(
                                    if (detailsExpanded) {
                                        R.string.ds_status_banner_hide_details
                                    } else {
                                        R.string.ds_status_banner_details
                                    },
                                ),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Icon(
                                imageVector = if (detailsExpanded) {
                                    Icons.Rounded.ExpandLess
                                } else {
                                    Icons.Rounded.ExpandMore
                                },
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .size(18.dp),
                            )
                        }
                    }
                }
            }

            if (cleanDetails != null) {
                AnimatedVisibility(
                    visible = detailsExpanded,
                    enter = if (calmerMotion) {
                        EnterTransition.None
                    } else {
                        expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                            fadeIn(animationSpec = HyloMotion.effectsFast())
                    },
                    exit = if (calmerMotion) {
                        ExitTransition.None
                    } else {
                        shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                            fadeOut(animationSpec = HyloMotion.effectsFast())
                    },
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 8.dp, bottom = 4.dp)
                            .testTag(HyloStatusBannerTestTags.DETAILS_CONTENT),
                        shape = HyloShapeTokens.Small,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SelectionContainer(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cleanDetails,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                )
                            }
                            val technicalDetailsClipLabel = stringResource(
                                R.string.ds_status_banner_technical_details_clip,
                            )
                            IconButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(
                                        ClipData.newPlainText(
                                            technicalDetailsClipLabel,
                                            cleanDetails,
                                        ),
                                    )
                                    copiedDetails = true
                                },
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag(HyloStatusBannerTestTags.DETAILS_COPY_BUTTON),
                            ) {
                                Icon(
                                    imageVector = if (copiedDetails) {
                                        Icons.Rounded.Check
                                    } else {
                                        Icons.Rounded.ContentCopy
                                    },
                                    contentDescription = stringResource(
                                        if (copiedDetails) {
                                            R.string.ds_status_banner_copied_details
                                        } else {
                                            R.string.ds_status_banner_copy_details
                                        },
                                    ),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
