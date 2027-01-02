@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.pixelmark.hylo.ui.inbox

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.network.inbox.InboxPairUri
import app.pixelmark.hylo.core.network.inbox.InboxSecretRedactor
import app.pixelmark.hylo.core.network.inbox.InboxSecurityPolicyException
import app.pixelmark.hylo.core.network.inbox.InboxTailscaleSecurityPolicy
import app.pixelmark.hylo.core.network.inbox.parseHermesInboxPairUri

object InboxPairingTestTags {
    const val PAIRING_SHEET = "inbox_pairing_sheet"
    const val PAIRING_URI_OR_URL_INPUT = "inbox_pairing_uri_or_url_input"
    const val PAIRING_CODE_INPUT = "inbox_pairing_code_input"
    const val PAIRING_DEVICE_NAME_INPUT = "inbox_pairing_device_name_input"
    const val PAIRING_LAN_HTTP_SWITCH = "inbox_pairing_lan_http_switch"
    const val PAIRING_CF_TOGGLE = "inbox_pairing_cf_toggle"
    const val PAIRING_SUBMIT_BUTTON = "inbox_pairing_submit_button"
}

@Immutable
data class InboxPairingSubmission(
    val serverUrl: String,
    val pairCode: String,
    val deviceName: String,
    val allowInsecureLanHttp: Boolean,
    val cfAccessClientId: String?,
    val cfAccessClientSecret: String?,
)

fun defaultInboxDeviceName(): String =
    Build.MODEL?.trim()?.takeIf { it.isNotBlank() } ?: "Android"

/**
 * Material 3 Expressive bottom sheet for pairing Hylo with a Hermes Inbox server.
 *
 * Features smart `hermesinbox://pair?url=...&code=...` auto-parsing, opt-in Tailscale/LAN HTTP
 * disclosure, collapsible HTTPS-only Cloudflare Access service token headers, and state-based
 * [BasicTextField] inputs.
 */
@Composable
fun InboxPairingSheet(
    onDismiss: () -> Unit,
    onSubmit: (InboxPairingSubmission) -> Unit,
    modifier: Modifier = Modifier,
    initialPairUri: InboxPairUri? = null,
    initialServerUrl: String = "",
    initialPairCode: String = "",
    initialDeviceName: String = defaultInboxDeviceName(),
    initialAllowInsecureLanHttp: Boolean = false,
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        secure = true,
        modifier = modifier,
    ) {
        InboxPairingFormContent(
            onSubmit = onSubmit,
            initialPairUri = initialPairUri,
            initialServerUrl = initialServerUrl,
            initialPairCode = initialPairCode,
            initialDeviceName = initialDeviceName,
            initialAllowInsecureLanHttp = initialAllowInsecureLanHttp,
            isSubmitting = isSubmitting,
            errorMessage = errorMessage,
        )
    }
}

@Composable
internal fun InboxPairingFormContent(
    onSubmit: (InboxPairingSubmission) -> Unit,
    modifier: Modifier = Modifier,
    initialPairUri: InboxPairUri? = null,
    initialServerUrl: String = "",
    initialPairCode: String = "",
    initialDeviceName: String = defaultInboxDeviceName(),
    initialAllowInsecureLanHttp: Boolean = false,
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
) {
    val context = LocalContext.current
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val calmerMotion = LocalHyloCalmerMotion.current

    val resolvedInitialUrl = initialPairUri?.baseUrl ?: initialServerUrl
    val resolvedInitialCode = initialPairUri?.pairCode ?: initialPairCode

    val urlFieldState = remember(resolvedInitialUrl) { TextFieldState(initialText = resolvedInitialUrl) }
    val codeFieldState = remember(resolvedInitialCode) { TextFieldState(initialText = resolvedInitialCode) }
    val deviceNameFieldState = remember(initialDeviceName) {
        TextFieldState(initialText = initialDeviceName.ifBlank { defaultInboxDeviceName() })
    }
    val cfClientIdState = remember { TextFieldState(initialText = "") }
    val cfClientSecretState = remember { TextFieldState(initialText = "") }

    var allowInsecureLanHttp by rememberSaveable(initialAllowInsecureLanHttp) {
        mutableStateOf(initialAllowInsecureLanHttp)
    }
    var cfExpanded by rememberSaveable { mutableStateOf(false) }
    var cfSecretVisible by rememberSaveable { mutableStateOf(false) }
    var parsedPairUriNotice by remember { mutableStateOf(initialPairUri != null) }
    var localValidationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(urlFieldState) {
        snapshotFlow { urlFieldState.text.toString() }.collect { raw ->
            val parsed = parseHermesInboxPairUri(raw)
            if (parsed != null) {
                urlFieldState.setTextAndPlaceCursorAtEnd(parsed.baseUrl)
                codeFieldState.setTextAndPlaceCursorAtEnd(parsed.pairCode)
                parsedPairUriNotice = true
                localValidationError = null
            }
        }
    }

    LaunchedEffect(codeFieldState) {
        snapshotFlow { codeFieldState.text.toString() }.collect { raw ->
            val parsed = parseHermesInboxPairUri(raw)
            if (parsed != null) {
                if (urlFieldState.text.toString().isBlank()) {
                    urlFieldState.setTextAndPlaceCursorAtEnd(parsed.baseUrl)
                }
                codeFieldState.setTextAndPlaceCursorAtEnd(parsed.pairCode)
                parsedPairUriNotice = true
                localValidationError = null
            }
        }
    }

    val currentUrl = urlFieldState.text.toString().trim()
    val currentCode = codeFieldState.text.toString().trim()
    val isCleartextUrl = currentUrl.startsWith("http://", ignoreCase = true)
    val effectiveError = remember(errorMessage, localValidationError) {
        (localValidationError ?: errorMessage)?.takeIf { it.isNotBlank() }?.let {
            InboxSecretRedactor.redact(it)
        }
    }

    val cfChevronRotation by animateFloatAsState(
        targetValue = if (cfExpanded) 180f else 0f,
        animationSpec = HyloMotion.spatialFast(),
        label = "pairing_cf_chevron",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag(InboxPairingTestTags.PAIRING_SHEET),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.inbox_pairing_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.inbox_pairing_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        }

        if (effectiveError != null) {
            Surface(
                shape = HyloShapeTokens.Large,
                color = colorScheme.errorContainer,
                contentColor = colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = effectiveError,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Smart URL / Pairing URI Input
        PairingTonalField(
            label = stringResource(R.string.inbox_pairing_url_label),
            placeholder = stringResource(R.string.inbox_pairing_url_placeholder),
            state = urlFieldState,
            enabled = !isSubmitting,
            monospace = true,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Next,
            fieldTestTag = InboxPairingTestTags.PAIRING_URI_OR_URL_INPUT,
            contentDescriptionText = stringResource(R.string.inbox_pairing_url_cd),
            supportingText = if (parsedPairUriNotice) stringResource(R.string.inbox_pairing_uri_parsed) else null,
            supportingIcon = if (parsedPairUriNotice) Icons.Rounded.CheckCircle else null,
            trailingAction = {
                IconButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        val clipText = readClipboardPlainText(context)
                        if (!clipText.isNullOrBlank()) {
                            urlFieldState.setTextAndPlaceCursorAtEnd(clipText.trim())
                            localValidationError = null
                        }
                    },
                    enabled = !isSubmitting,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = stringResource(R.string.inbox_cd_paste_pairing),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        )

        // Pairing Code or Web Login Token Input
        PairingTonalField(
            label = stringResource(R.string.inbox_pairing_code_label),
            placeholder = stringResource(R.string.inbox_pairing_code_placeholder),
            state = codeFieldState,
            enabled = !isSubmitting,
            monospace = true,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Next,
            fieldTestTag = InboxPairingTestTags.PAIRING_CODE_INPUT,
            contentDescriptionText = stringResource(R.string.inbox_pairing_code_label),
        )

        // Device Name Input
        PairingTonalField(
            label = stringResource(R.string.inbox_pairing_device_name_label),
            placeholder = defaultInboxDeviceName(),
            state = deviceNameFieldState,
            enabled = !isSubmitting,
            monospace = false,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Done,
            fieldTestTag = InboxPairingTestTags.PAIRING_DEVICE_NAME_INPUT,
            contentDescriptionText = stringResource(R.string.inbox_pairing_device_name_label),
        )

        // Opt-in Tailscale / LAN HTTP Switch
        SegmentedListItem(
            checked = allowInsecureLanHttp,
            onCheckedChange = { checked ->
                haptics(HyloHapticEvent.TICK)
                allowInsecureLanHttp = checked
                localValidationError = null
            },
            enabled = !isSubmitting,
            shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
            colors = HyloSegmentedListDefaults.colors(
                containerColor = colorScheme.surfaceContainer,
            ),
            leadingContent = {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = if (allowInsecureLanHttp) colorScheme.tertiary else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            },
            supportingContent = {
                Text(
                    text = stringResource(R.string.inbox_pairing_lan_http_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            },
            trailingContent = {
                Switch(
                    checked = allowInsecureLanHttp,
                    onCheckedChange = null,
                    enabled = !isSubmitting,
                )
            },
            modifier = Modifier
                .hyloSegmentedListItem(0, 1)
                .testTag(InboxPairingTestTags.PAIRING_LAN_HTTP_SWITCH),
        ) {
            Text(
                text = stringResource(R.string.inbox_pairing_lan_http_title),
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = colorScheme.onSurface,
            )
        }

        // Collapsible Cloudflare Access Headers (HTTPS only)
        val cfStateDesc = stringResource(
            if (cfExpanded) R.string.inbox_state_expanded else R.string.inbox_state_collapsed,
        )
        Surface(
            shape = HyloShapeTokens.LargeIncreased,
            color = colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(HyloShapeTokens.LargeIncreased)
                        .clickable(enabled = !isSubmitting, role = Role.Button) {
                            haptics(HyloHapticEvent.TICK)
                            cfExpanded = !cfExpanded
                        }
                        .semantics {
                            stateDescription = cfStateDesc
                        }
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag(InboxPairingTestTags.PAIRING_CF_TOGGLE),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.inbox_pairing_cf_title),
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.inbox_pairing_cf_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(if (calmerMotion) (if (cfExpanded) 180f else 0f) else cfChevronRotation),
                    )
                }

                AnimatedVisibility(
                    visible = cfExpanded,
                    enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                        fadeIn(animationSpec = HyloMotion.effectsFast()),
                    exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                        fadeOut(animationSpec = HyloMotion.effectsFast()),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (isCleartextUrl) {
                            Surface(
                                shape = HyloShapeTokens.Medium,
                                color = colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                                contentColor = colorScheme.onTertiaryContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(R.string.inbox_pairing_cf_https_warning),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }

                        PairingTonalField(
                            label = stringResource(R.string.inbox_pairing_cf_client_id_label),
                            placeholder = stringResource(R.string.inbox_pairing_cf_client_id_placeholder),
                            state = cfClientIdState,
                            enabled = !isSubmitting && !isCleartextUrl,
                            monospace = true,
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Next,
                            fieldTestTag = null,
                            contentDescriptionText = stringResource(R.string.inbox_pairing_cf_client_id_cd),
                        )

                        PairingSecureTonalField(
                            label = stringResource(R.string.inbox_pairing_cf_client_secret_label),
                            placeholder = stringResource(R.string.inbox_pairing_cf_client_secret_placeholder),
                            state = cfClientSecretState,
                            enabled = !isSubmitting && !isCleartextUrl,
                            visible = cfSecretVisible,
                            onToggleVisible = { cfSecretVisible = !cfSecretVisible },
                            contentDescriptionText = stringResource(R.string.inbox_pairing_cf_client_secret_cd),
                        )
                    }
                }
            }
        }

        // Submit Button (48.dp minimum height)
        val missingFieldsError = stringResource(R.string.inbox_pairing_error_missing_fields)
        val blockedPolicyError = stringResource(R.string.inbox_pairing_error_blocked_policy)
        Button(
            onClick = {
                val cleanUrl = urlFieldState.text.toString().trim().trimEnd('/')
                val cleanCode = codeFieldState.text.toString().trim()
                val cleanDevice = deviceNameFieldState.text.toString().trim().ifBlank {
                    defaultInboxDeviceName()
                }
                if (cleanUrl.isEmpty() || cleanCode.isEmpty()) {
                    localValidationError = missingFieldsError
                    haptics(HyloHapticEvent.REJECT)
                    return@Button
                }
                val policyError = try {
                    InboxTailscaleSecurityPolicy.validateUrl(
                        rawUrl = cleanUrl,
                        allowInsecureLanHttp = allowInsecureLanHttp,
                    )
                    null
                } catch (ex: InboxSecurityPolicyException) {
                    ex.message ?: blockedPolicyError
                }
                if (policyError != null) {
                    localValidationError = policyError
                    haptics(HyloHapticEvent.REJECT)
                    return@Button
                }

                localValidationError = null
                haptics(HyloHapticEvent.CONFIRM)
                val useHttpsHeaders = cleanUrl.startsWith("https://", ignoreCase = true)
                onSubmit(
                    InboxPairingSubmission(
                        serverUrl = cleanUrl,
                        pairCode = cleanCode,
                        deviceName = cleanDevice,
                        allowInsecureLanHttp = allowInsecureLanHttp,
                        cfAccessClientId = if (useHttpsHeaders) {
                            cfClientIdState.text.toString().trim().takeIf { it.isNotEmpty() }
                        } else {
                            null
                        },
                        cfAccessClientSecret = if (useHttpsHeaders) {
                            cfClientSecretState.text.toString().trim().takeIf { it.isNotEmpty() }
                        } else {
                            null
                        },
                    ),
                )
            },
            enabled = !isSubmitting && currentUrl.isNotBlank() && currentCode.isNotBlank(),
            shape = HyloShapeTokens.Full,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .testTag(InboxPairingTestTags.PAIRING_SUBMIT_BUTTON),
        ) {
            if (isSubmitting) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(20.dp),
                    color = colorScheme.onPrimary,
                    contentDescription = stringResource(R.string.inbox_cd_pairing_loading),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.inbox_pairing_progress),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.inbox_pairing_submit),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        }
    }
}

@Composable
private fun PairingTonalField(
    label: String,
    placeholder: String,
    state: TextFieldState,
    enabled: Boolean,
    monospace: Boolean,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    fieldTestTag: String?,
    contentDescriptionText: String,
    supportingText: String? = null,
    supportingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val fontFamily: FontFamily? = if (monospace) HyloMonoFontFamily else null

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
        Surface(
            shape = HyloShapeTokens.Large,
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .padding(start = 14.dp, end = if (trailingAction != null) 4.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (state.text.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = fontFamily ?: MaterialTheme.typography.bodyMedium.fontFamily,
                            ),
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        state = state,
                        enabled = enabled,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = if (enabled) colorScheme.onSurface else colorScheme.onSurface.copy(alpha = 0.5f),
                            fontFamily = fontFamily ?: MaterialTheme.typography.bodyMedium.fontFamily,
                        ),
                        cursorBrush = SolidColor(colorScheme.primary),
                        keyboardOptions = KeyboardOptions(
                            capitalization = if (monospace) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
                            autoCorrectEnabled = !monospace,
                            keyboardType = keyboardType,
                            imeAction = imeAction,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = contentDescriptionText }
                            .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier),
                    )
                }
                if (trailingAction != null) {
                    trailingAction()
                }
            }
        }
        if (!supportingText.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = 4.dp),
            ) {
                if (supportingIcon != null) {
                    Icon(
                        imageVector = supportingIcon,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun PairingSecureTonalField(
    label: String,
    placeholder: String,
    state: TextFieldState,
    enabled: Boolean,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    contentDescriptionText: String,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
        Surface(
            shape = HyloShapeTokens.Large,
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (state.text.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicSecureTextField(
                        state = state,
                        enabled = enabled,
                        textObfuscationMode = if (visible) {
                            TextObfuscationMode.Visible
                        } else {
                            TextObfuscationMode.RevealLastTyped
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = if (enabled) colorScheme.onSurface else colorScheme.onSurface.copy(alpha = 0.5f),
                            fontFamily = HyloMonoFontFamily,
                        ),
                        cursorBrush = SolidColor(colorScheme.primary),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = contentDescriptionText },
                    )
                }
                IconButton(
                    onClick = onToggleVisible,
                    enabled = enabled,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(
                            if (visible) R.string.inbox_cd_hide_secret else R.string.inbox_cd_show_secret,
                        ),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

private fun readClipboardPlainText(context: Context): String? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = manager.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}
