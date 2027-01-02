package app.pixelmark.hylo.ui.security

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.security.BiometricAuthResult
import app.pixelmark.hylo.security.LocalAppLockAuthenticator
import app.pixelmark.hylo.security.findFragmentActivity
import app.pixelmark.hylo.ui.host.HostControlTestTags

/**
 * Full-screen lock shield rendered over [app.pixelmark.hylo.HyloAppRoot] whenever biometric
 * App Lock is engaged. Triggers the Android biometric / device-credential prompt automatically
 * on first display and lets the user retry with a single tap.
 */
@Composable
fun AppLockShieldScreen(
    onUnlocked: () -> Unit,
    onAuthPromptActiveChange: (Boolean) -> Unit = {},
    autoTriggerPrompt: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val authenticator = LocalAppLockAuthenticator.current
    val haptics = rememberHyloHaptics()
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var promptInFlight by remember { mutableStateOf(false) }

    val launchPrompt: () -> Unit = {
        if (!promptInFlight) {
            promptInFlight = true
            statusMessage = null
            onAuthPromptActiveChange(true)
            authenticator.authenticate(
                context = context,
                title = "Unlock Hylo",
                subtitle = "Authenticate with biometrics or device screen lock",
            ) { result ->
                promptInFlight = false
                onAuthPromptActiveChange(false)
                when (result) {
                    BiometricAuthResult.Success -> {
                        haptics(HyloHapticEvent.TOGGLE_ON)
                        onUnlocked()
                    }
                    BiometricAuthResult.Cancelled -> {
                        statusMessage = null
                    }
                    is BiometricAuthResult.Unavailable -> {
                        statusMessage = result.message
                    }
                    is BiometricAuthResult.Error -> {
                        statusMessage = result.message
                    }
                }
            }
        }
    }

    // Prevent back button from dismissing the lock screen; move task to background instead.
    BackHandler(enabled = true) {
        context.findFragmentActivity()?.moveTaskToBack(true)
    }

    LaunchedEffect(autoTriggerPrompt) {
        if (autoTriggerPrompt) {
            launchPrompt()
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(HostControlTestTags.APP_LOCK_SHIELD_SCREEN),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp),
                    )
                }

                Text(
                    text = "Hylo is locked",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = "Verify your identity to access chats, approvals, and host settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                FilledTonalButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        launchPrompt()
                    },
                    enabled = !promptInFlight,
                    shape = HyloShapeTokens.Full,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(HostControlTestTags.APP_LOCK_UNLOCK_BUTTON),
                ) {
                    Text(
                        text = "Unlock with biometrics",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}
