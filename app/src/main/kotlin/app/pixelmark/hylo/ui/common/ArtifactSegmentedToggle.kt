package app.pixelmark.hylo.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily

data class ArtifactToggleOption<T>(
    val value: T,
    val label: String,
    val testTag: String,
)

/**
 * Shared segmented mode toggle for artifact cards (e.g., Diagram/Code and Preview/Code) that
 * enforces [HyloMotion.MinimumTouchTarget] (48dp) on every tab.
 */
@Composable
fun <T> ArtifactSegmentedToggle(
    options: List<ArtifactToggleOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = HyloShapeTokens.Small,
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                ArtifactSegmentedTogglePill(
                    label = option.label,
                    selected = option.value == selectedValue,
                    onClick = { onSelect(option.value) },
                    modifier = Modifier.testTag(option.testTag),
                )
            }
        }
    }
}

@Composable
private fun ArtifactSegmentedTogglePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val bgColor = if (selected) colorScheme.secondaryContainer else Color.Transparent
    val textColor = if (selected) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = HyloMotion.MinimumTouchTarget,
                minHeight = HyloMotion.MinimumTouchTarget,
            )
            .clip(HyloShapeTokens.ExtraSmall)
            .background(bgColor)
            .semantics {
                this.role = Role.Tab
                this.selected = selected
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
            color = textColor,
            maxLines = 1,
        )
    }
}
