package app.pixelmark.hylo.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily

object ProxyAuthTestTags {
    const val SECTION_CARD = "proxy_auth_section_card"
    const val PRESET_PREFIX = "proxy_auth_preset_"
    const val HTTPS_ONLY_NOTICE = "proxy_auth_https_only_notice"
    const val GENERAL_ERROR = "proxy_auth_general_error"
    const val CF_CLIENT_ID_INPUT = "proxy_auth_cf_client_id"
    const val CF_CLIENT_SECRET_INPUT = "proxy_auth_cf_client_secret"
    const val CF_SECRET_TOGGLE = "proxy_auth_cf_secret_toggle"
    const val PANGOLIN_TOKEN_ID_INPUT = "proxy_auth_pangolin_token_id"
    const val PANGOLIN_TOKEN_INPUT = "proxy_auth_pangolin_token"
    const val PANGOLIN_TOKEN_TOGGLE = "proxy_auth_pangolin_token_toggle"
    const val CUSTOM_ADD_BUTTON = "proxy_auth_custom_add_button"
    const val CUSTOM_NAME_PREFIX = "proxy_auth_custom_name_"
    const val CUSTOM_VALUE_PREFIX = "proxy_auth_custom_value_"
    const val CUSTOM_TOGGLE_PREFIX = "proxy_auth_custom_toggle_"
    const val CUSTOM_REMOVE_PREFIX = "proxy_auth_custom_remove_"
}

@Composable
fun ProxyAuthEditorSection(
    state: ProxyAuthFormState,
    isCleartextUrl: Boolean,
    enabled: Boolean,
    onSelectPreset: (ProxyAuthPreset) -> Unit,
    onCfClientIdChanged: (String) -> Unit,
    onCfClientSecretChanged: (String) -> Unit,
    onToggleCfSecretVisibility: () -> Unit,
    onPangolinTokenIdChanged: (String) -> Unit,
    onPangolinTokenChanged: (String) -> Unit,
    onTogglePangolinTokenVisibility: () -> Unit,
    onAddCustomHeader: () -> Unit,
    onCustomHeaderNameChanged: (Long, String) -> Unit,
    onCustomHeaderValueChanged: (Long, String) -> Unit,
    onToggleCustomHeaderVisibility: (Long) -> Unit,
    onRemoveCustomHeader: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val inputsEnabled = enabled && !isCleartextUrl

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ProxyAuthTestTags.SECTION_CARD),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Proxy authentication",
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )

            HyloConnectedButtonGroup(
                items = ProxyAuthPreset.entries,
                selectedItem = state.preset,
                onSelect = { preset ->
                    if (enabled) {
                        onSelectPreset(preset)
                    }
                },
                labelProvider = { it.label },
                itemTestTag = { "${ProxyAuthTestTags.PRESET_PREFIX}${it.name.lowercase()}" },
                accessibilityRole = Role.RadioButton,
            )

            if (isCleartextUrl) {
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(ProxyAuthTestTags.HTTPS_ONLY_NOTICE),
                ) {
                    Text(
                        text = "Proxy authentication headers require HTTPS and will not be transmitted over http://.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            when (state.preset) {
                ProxyAuthPreset.NONE -> Unit

                ProxyAuthPreset.CLOUDFLARE -> {
                    ProxyHeaderTextField(
                        label = ProxyAuthFormState.CF_CLIENT_ID_HEADER,
                        placeholder = "Service token client ID",
                        value = state.cfClientId,
                        onValueChange = onCfClientIdChanged,
                        enabled = inputsEnabled,
                        errorText = state.cfClientIdError,
                        testTag = ProxyAuthTestTags.CF_CLIENT_ID_INPUT,
                        imeAction = ImeAction.Next,
                    )

                    ProxyHeaderSecretField(
                        label = ProxyAuthFormState.CF_CLIENT_SECRET_HEADER,
                        placeholder = "Service token client secret",
                        value = state.cfClientSecret,
                        onValueChange = onCfClientSecretChanged,
                        visible = state.cfSecretVisible,
                        onToggleVisibility = onToggleCfSecretVisibility,
                        enabled = inputsEnabled,
                        errorText = state.cfClientSecretError,
                        testTag = ProxyAuthTestTags.CF_CLIENT_SECRET_INPUT,
                        toggleTestTag = ProxyAuthTestTags.CF_SECRET_TOGGLE,
                        toggleDescription = if (state.cfSecretVisible) {
                            "Hide Cloudflare Access client secret"
                        } else {
                            "Show Cloudflare Access client secret"
                        },
                    )
                }

                ProxyAuthPreset.PANGOLIN -> {
                    ProxyHeaderTextField(
                        label = ProxyAuthFormState.PANGOLIN_TOKEN_ID_HEADER,
                        placeholder = "ptok_9f3a8c21",
                        value = state.pangolinTokenId,
                        onValueChange = onPangolinTokenIdChanged,
                        enabled = inputsEnabled,
                        errorText = state.pangolinTokenIdError,
                        testTag = ProxyAuthTestTags.PANGOLIN_TOKEN_ID_INPUT,
                        imeAction = ImeAction.Next,
                    )

                    ProxyHeaderSecretField(
                        label = ProxyAuthFormState.PANGOLIN_TOKEN_HEADER,
                        placeholder = "Pangolin access token",
                        value = state.pangolinToken,
                        onValueChange = onPangolinTokenChanged,
                        visible = state.pangolinTokenVisible,
                        onToggleVisibility = onTogglePangolinTokenVisibility,
                        enabled = inputsEnabled,
                        errorText = state.pangolinTokenError,
                        testTag = ProxyAuthTestTags.PANGOLIN_TOKEN_INPUT,
                        toggleTestTag = ProxyAuthTestTags.PANGOLIN_TOKEN_TOGGLE,
                        toggleDescription = if (state.pangolinTokenVisible) {
                            "Hide Pangolin access token"
                        } else {
                            "Show Pangolin access token"
                        },
                    )
                }

                ProxyAuthPreset.CUSTOM -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        state.customRows.forEachIndexed { index, row ->
                            Surface(
                                shape = HyloShapeTokens.Small,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Header ${index + 1}",
                                            style = MaterialTheme.typography.labelMediumEmphasized,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        IconButton(
                                            onClick = { onRemoveCustomHeader(row.id) },
                                            enabled = inputsEnabled,
                                            modifier = Modifier
                                                .defaultMinSize(
                                                    minWidth = HyloMotion.MinimumTouchTarget,
                                                    minHeight = HyloMotion.MinimumTouchTarget,
                                                )
                                                .testTag("${ProxyAuthTestTags.CUSTOM_REMOVE_PREFIX}${row.id}"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Remove header ${index + 1}",
                                                tint = if (inputsEnabled) {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                                },
                                            )
                                        }
                                    }

                                    ProxyHeaderTextField(
                                        label = "Header name",
                                        placeholder = "X-Proxy-Token",
                                        value = row.name,
                                        onValueChange = { onCustomHeaderNameChanged(row.id, it) },
                                        enabled = inputsEnabled,
                                        errorText = row.nameError,
                                        testTag = "${ProxyAuthTestTags.CUSTOM_NAME_PREFIX}${row.id}",
                                        imeAction = ImeAction.Next,
                                    )

                                    ProxyHeaderSecretField(
                                        label = "Header value",
                                        placeholder = "Header secret value",
                                        value = row.value,
                                        onValueChange = { onCustomHeaderValueChanged(row.id, it) },
                                        visible = row.valueVisible,
                                        onToggleVisibility = { onToggleCustomHeaderVisibility(row.id) },
                                        enabled = inputsEnabled,
                                        errorText = row.valueError,
                                        testTag = "${ProxyAuthTestTags.CUSTOM_VALUE_PREFIX}${row.id}",
                                        toggleTestTag = "${ProxyAuthTestTags.CUSTOM_TOGGLE_PREFIX}${row.id}",
                                        toggleDescription = if (row.valueVisible) {
                                            "Hide header ${index + 1} value"
                                        } else {
                                            "Show header ${index + 1} value"
                                        },
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onAddCustomHeader,
                            enabled = inputsEnabled,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(ProxyAuthTestTags.CUSTOM_ADD_BUTTON),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Add header",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                            )
                        }
                    }
                }
            }

            if (state.generalError != null) {
                Text(
                    text = state.generalError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag(ProxyAuthTestTags.GENERAL_ERROR),
                )
            }

            if (state.preset != ProxyAuthPreset.NONE && !isCleartextUrl) {
                Text(
                    text = "Sent over HTTPS only and stored encrypted on device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ProxyHeaderTextField(
    label: String,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    errorText: String?,
    testTag: String,
    imeAction: ImeAction,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .semantics {
                if (errorText != null) {
                    error(errorText)
                }
            }
            .testTag(testTag),
        enabled = enabled,
        label = {
            Text(
                text = label,
                fontFamily = HyloMonoFontFamily,
            )
        },
        placeholder = {
            Text(
                text = placeholder,
                fontFamily = HyloMonoFontFamily,
            )
        },
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
        singleLine = true,
        isError = errorText != null,
        supportingText = errorText?.let { err -> { Text(text = err) } },
        shape = MaterialTheme.shapes.small,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = imeAction,
        ),
    )
}

@Composable
private fun ProxyHeaderSecretField(
    label: String,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    visible: Boolean,
    onToggleVisibility: () -> Unit,
    enabled: Boolean,
    errorText: String?,
    testTag: String,
    toggleTestTag: String,
    toggleDescription: String,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .semantics {
                if (errorText != null) {
                    error(errorText)
                }
            }
            .testTag(testTag),
        enabled = enabled,
        label = {
            Text(
                text = label,
                fontFamily = HyloMonoFontFamily,
            )
        },
        placeholder = {
            Text(
                text = placeholder,
                fontFamily = HyloMonoFontFamily,
            )
        },
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
        singleLine = true,
        isError = errorText != null,
        supportingText = errorText?.let { err -> { Text(text = err) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(
                onClick = onToggleVisibility,
                enabled = enabled,
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(toggleTestTag),
            ) {
                Icon(
                    imageVector = if (visible) {
                        Icons.Default.VisibilityOff
                    } else {
                        Icons.Default.Visibility
                    },
                    contentDescription = toggleDescription,
                )
            }
        },
        shape = MaterialTheme.shapes.small,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
    )
}
