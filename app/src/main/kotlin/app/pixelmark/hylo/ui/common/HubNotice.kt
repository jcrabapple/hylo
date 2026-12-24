package app.pixelmark.hylo.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import app.pixelmark.hylo.core.designsystem.component.HyloStatusBanner
import app.pixelmark.hylo.core.designsystem.component.HyloStatusBannerTone

enum class HubNoticeSeverity {
    INFO,
    ERROR,
}

enum class HubRecoveryAction(val defaultLabel: String) {
    NONE(""),
    RETRY("Retry"),
    RECONNECT("Reconnect"),
    SIGN_IN_AGAIN("Sign in again"),
}

/**
 * Structured inline notice model shared across Hylo's five workspace hubs.
 */
@Immutable
data class HubNotice(
    val message: String,
    val severity: HubNoticeSeverity = HubNoticeSeverity.ERROR,
    val technicalDetails: String? = null,
    val recoveryAction: HubRecoveryAction = HubRecoveryAction.NONE,
    val actionLabel: String? = null,
    val retryAction: (() -> Unit)? = null,
) {
    val isError: Boolean
        get() = severity == HubNoticeSeverity.ERROR

    val resolvedActionLabel: String?
        get() = when (recoveryAction) {
            HubRecoveryAction.NONE -> null
            else -> actionLabel?.takeIf { it.isNotBlank() } ?: recoveryAction.defaultLabel
        }

    companion object {
        fun info(
            message: String,
            technicalDetails: String? = null,
        ): HubNotice = HubNotice(
            message = message,
            severity = HubNoticeSeverity.INFO,
            technicalDetails = technicalDetails,
            recoveryAction = HubRecoveryAction.NONE,
        )

        fun error(
            message: String,
            technicalDetails: String? = null,
            recoveryAction: HubRecoveryAction = HubRecoveryAction.NONE,
            actionLabel: String? = null,
            retryAction: (() -> Unit)? = null,
        ): HubNotice = HubNotice(
            message = message,
            severity = HubNoticeSeverity.ERROR,
            technicalDetails = technicalDetails,
            recoveryAction = recoveryAction,
            actionLabel = actionLabel,
            retryAction = retryAction,
        )
    }
}

/**
 * Bridges a [HubNotice] to the shared [HyloStatusBanner] composable, routing
 * [HubRecoveryAction.RETRY], [HubRecoveryAction.RECONNECT], and
 * [HubRecoveryAction.SIGN_IN_AGAIN] to their respective handlers.
 */
@Composable
fun HubNoticeBanner(
    notice: HubNotice,
    onDismiss: () -> Unit,
    onReconnect: () -> Unit,
    onSignInAgain: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryFallback: (() -> Unit)? = null,
    dismissContentDescription: String = "Dismiss notice",
) {
    if (notice.message.isBlank()) return
    val actionCallback: (() -> Unit)? = when (notice.recoveryAction) {
        HubRecoveryAction.NONE -> null
        HubRecoveryAction.RETRY -> notice.retryAction ?: onRetryFallback
        HubRecoveryAction.RECONNECT -> onReconnect
        HubRecoveryAction.SIGN_IN_AGAIN -> onSignInAgain
    }
    val actionLabel = if (actionCallback != null) notice.resolvedActionLabel else null

    HyloStatusBanner(
        message = notice.message,
        tone = if (notice.isError) HyloStatusBannerTone.ERROR else HyloStatusBannerTone.INFO,
        onDismiss = onDismiss,
        modifier = modifier,
        actionLabel = actionLabel,
        onAction = actionCallback,
        technicalDetails = notice.technicalDetails,
        dismissContentDescription = dismissContentDescription,
    )
}
