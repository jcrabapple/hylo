@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.settings

import androidx.activity.BackEventCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.prefs.AppLockTimeout
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.component.HyloCategoryIconBadge
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListGroup
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.security.AndroidBiometricAuthenticator
import app.pixelmark.hylo.security.BiometricAuthResult
import app.pixelmark.hylo.security.LocalAppLockAuthenticator
import app.pixelmark.hylo.ui.host.HostControlTestTags
import app.pixelmark.hylo.ui.host.SecurityPrivacySettingsAction
import kotlinx.coroutines.launch

@Composable
internal fun SecurityPrivacySubScreen(
    userPreferences: UserPreferences,
    onAction: (SecurityPrivacySettingsAction) -> Unit,
    onBack: () -> Unit,
    calmerMotion: Boolean,
    categoryBackEdge: Int,
    categoryBackProgress: Float,
    onAuthPromptActiveChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val authenticator = LocalAppLockAuthenticator.current
    val haptics = rememberHyloHaptics()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var isConfirmingAppLock by remember { mutableStateOf(false) }

    val showMessage: (String) -> Unit = { message ->
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    val requestAppLockToggle: (Boolean) -> Unit = { targetEnabled ->
        if (!isConfirmingAppLock) {
            if (!authenticator.canAuthenticate(context)) {
                showMessage(AndroidBiometricAuthenticator.NO_SCREEN_LOCK_MESSAGE)
            } else {
                isConfirmingAppLock = true
                onAuthPromptActiveChange(true)
                authenticator.authenticate(
                    context = context,
                    title = if (targetEnabled) "Enable App Lock" else "Disable App Lock",
                    subtitle = if (targetEnabled) {
                        "Confirm with biometrics or device PIN to lock Hylo"
                    } else {
                        "Confirm with biometrics or device PIN to turn off App Lock"
                    },
                ) { result ->
                    isConfirmingAppLock = false
                    onAuthPromptActiveChange(false)
                    when (result) {
                        BiometricAuthResult.Success -> {
                            onAction(SecurityPrivacySettingsAction.SetAppLockEnabled(targetEnabled))
                        }
                        BiometricAuthResult.Cancelled -> {
                            // Keep previous state unchanged when cancelled.
                        }
                        is BiometricAuthResult.Unavailable -> {
                            showMessage(result.message)
                        }
                        is BiometricAuthResult.Error -> {
                            showMessage(result.message)
                        }
                    }
                }
            }
        }
    }

    val detailScale = if (calmerMotion) 1f else 1f - 0.06f * categoryBackProgress
    val detailCornerDp = if (calmerMotion) 0.dp else (24f * categoryBackProgress).dp

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (!calmerMotion && categoryBackProgress > 0f) {
                        val direction = if (categoryBackEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                        translationX = direction * size.width * 0.08f * categoryBackProgress
                        scaleX = detailScale
                        scaleY = detailScale
                        shape = RoundedCornerShape(detailCornerDp)
                        clip = true
                    }
                },
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(HostControlTestTags.CONFIG_CATEGORY_BACK),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to settings",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    HyloCategoryIconBadge(
                        categoryKey = "security",
                        icon = Icons.Rounded.Security,
                        size = 34.dp,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = "Security & Privacy",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "App Lock, grace timeout & Recents screen privacy",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag(HostControlTestTags.SECURITY_PRIVACY_SCREEN),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = 16.dp + LocalHyloFloatingBarInset.current,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "app_lock_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "APP LOCK",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        HyloSegmentedListGroup {
                            AppSettingsSwitchRow(
                                index = 0,
                                count = 2,
                                categoryKey = "security",
                                icon = Icons.Rounded.Security,
                                title = "App Lock",
                                subtitle = "Require biometrics or device PIN to open Hylo",
                                checked = userPreferences.appLockEnabled,
                                onCheckedChange = requestAppLockToggle,
                                testTag = HostControlTestTags.SECURITY_APP_LOCK_SWITCH,
                            )
                            LockAfterTimeoutRow(
                                index = 1,
                                count = 2,
                                selectedTimeout = userPreferences.appLockTimeout,
                                onSelectTimeout = { timeout ->
                                    haptics(HyloHapticEvent.TICK)
                                    onAction(SecurityPrivacySettingsAction.SetAppLockTimeout(timeout))
                                },
                            )
                        }
                    }
                }

                item(key = "screen_privacy_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "SCREEN PRIVACY",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        HyloSegmentedListGroup {
                            AppSettingsSwitchRow(
                                index = 0,
                                count = 1,
                                categoryKey = "security",
                                icon = Icons.Rounded.VisibilityOff,
                                title = "Hide from Recents",
                                subtitle = "Mask chats, approvals, and host settings in Android Recents and screenshots",
                                checked = userPreferences.hideFromRecentsEnabled,
                                onCheckedChange = { enabled ->
                                    onAction(
                                        SecurityPrivacySettingsAction.SetHideFromRecentsEnabled(enabled),
                                    )
                                },
                                testTag = HostControlTestTags.SECURITY_HIDE_RECENTS_SWITCH,
                            )
                        }
                    }
                }

                item(key = "lock_screen_preview") {
                    LockScreenPreviewCard(
                        onTestUnlockClick = {
                            haptics(HyloHapticEvent.TICK)
                            if (!authenticator.canAuthenticate(context)) {
                                showMessage(AndroidBiometricAuthenticator.NO_SCREEN_LOCK_MESSAGE)
                            } else if (!isConfirmingAppLock) {
                                isConfirmingAppLock = true
                                onAuthPromptActiveChange(true)
                                authenticator.authenticate(
                                    context = context,
                                    title = "Unlock Hylo",
                                    subtitle = "Preview biometric or device PIN unlock",
                                ) { result ->
                                    isConfirmingAppLock = false
                                    onAuthPromptActiveChange(false)
                                    when (result) {
                                        BiometricAuthResult.Success -> {
                                            showMessage("Authentication verified.")
                                        }
                                        BiometricAuthResult.Cancelled -> Unit
                                        is BiometricAuthResult.Unavailable -> showMessage(result.message)
                                        is BiometricAuthResult.Error -> showMessage(result.message)
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
}

@Composable
private fun LockAfterTimeoutRow(
    index: Int,
    count: Int,
    selectedTimeout: AppLockTimeout,
    onSelectTimeout: (AppLockTimeout) -> Unit,
) {
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
        modifier = Modifier.hyloSegmentedListItem(index = index, count = count, minHeight = 60.dp),
        leadingContent = {
            HyloCategoryIconBadge(
                categoryKey = "sessions",
                icon = Icons.Rounded.Timer,
                size = 36.dp,
            )
        },
        supportingContent = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                Text(
                    text = "Re-lock when returning from background",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AppLockTimeout.entries.forEach { option ->
                        val selected = option == selectedTimeout
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectTimeout(option) },
                            label = {
                                Text(
                                    text = option.chipLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            shape = HyloShapeTokens.Full,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                            border = null,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .testTag("${HostControlTestTags.SECURITY_LOCK_TIMEOUT_PREFIX}${option.name}"),
                        )
                    }
                }
            }
        },
    ) {
        Text(
            text = "Lock after",
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun LockScreenPreviewCard(
    onTestUnlockClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(HostControlTestTags.SECURITY_LOCK_PREVIEW_CARD),
        shape = HyloShapeTokens.Large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Lock screen preview",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = HyloShapeTokens.Large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Text(
                        text = "Hylo is locked",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    FilledTonalButton(
                        onClick = onTestUnlockClick,
                        shape = HyloShapeTokens.Full,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(HostControlTestTags.SECURITY_LOCK_PREVIEW_UNLOCK_BUTTON),
                    ) {
                        Text(
                            text = "Unlock with biometrics",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

internal fun formatSecurityPrivacySummary(preferences: UserPreferences): String = when {
    preferences.appLockEnabled && preferences.hideFromRecentsEnabled ->
        "App Lock (${preferences.appLockTimeout.chipLabel}) · Hidden from Recents"
    preferences.appLockEnabled ->
        "App Lock · ${preferences.appLockTimeout.chipLabel}"
    preferences.hideFromRecentsEnabled ->
        "Hidden from Recents"
    else ->
        "App lock & Recents screen privacy"
}
