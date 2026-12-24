package app.pixelmark.hylo.ui.common

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily

/**
 * Shared Nous Portal device-code verification card used across onboarding and
 * model routing gateway authorization flows.
 */
@Composable
fun NousDeviceCodeCard(
    userCode: String,
    title: String,
    onOpenBrowser: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    showLoadingIndicator: Boolean = true,
    loadingContentDescription: String = "Waiting for approval in Nous Portal",
    openBrowserEnabled: Boolean = true,
    shape: Shape = MaterialTheme.shapes.large,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    titleStyle: TextStyle = MaterialTheme.typography.titleSmallEmphasized,
    buttonTextStyle: TextStyle? = null,
    onCodeCopied: ((String) -> Unit)? = null,
    userCodeTestTag: String? = null,
    cancelButtonTestTag: String? = null,
    openBrowserButtonTestTag: String? = null,
) {
    val context = LocalContext.current
    var copiedCode by rememberSaveable(userCode) { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = titleStyle,
            )

            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = userCode,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.optionalTestTag(userCodeTestTag),
                )
                IconButton(
                    onClick = {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText(
                                "Nous verification code",
                                userCode,
                            ),
                        )
                        onCodeCopied?.invoke(userCode)
                        copiedCode = true
                    },
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = if (copiedCode) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.ContentCopy
                        },
                        contentDescription = if (copiedCode) "Copied code" else "Copy verification code",
                    )
                }
            }

            if (showLoadingIndicator) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(16.dp),
                        contentDescription = loadingContentDescription,
                    )
                    Text(
                        text = "Waiting for approval in Nous Portal...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val resolvedButtonStyle = buttonTextStyle ?: LocalTextStyle.current

                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .optionalTestTag(cancelButtonTestTag),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Cancel",
                        style = resolvedButtonStyle,
                    )
                }

                Button(
                    onClick = onOpenBrowser,
                    enabled = openBrowserEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .optionalTestTag(openBrowserButtonTestTag),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Open browser",
                        style = resolvedButtonStyle,
                    )
                }
            }
        }
    }
}

private fun Modifier.optionalTestTag(tag: String?): Modifier =
    if (tag != null) testTag(tag) else this
