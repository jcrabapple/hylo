package app.pixelmark.hylo.core.designsystem.motion

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Semantic tactile feedback events modeled after M3 Expressive micro-interactions (`essentials`-inspired),
 * honoring Hylo's [LocalHyloCalmerMotion] accessibility preference.
 */
enum class HyloHapticEvent {
    TAP,
    TICK,
    TOGGLE_ON,
    TOGGLE_OFF,
    CONFIRM,
    REJECT,
    LONG_PRESS,
    GESTURE_THRESHOLD,
}

object HyloHaptics {
    fun perform(
        view: View,
        event: HyloHapticEvent,
        calmerMotion: Boolean = false,
    ) {
        if (calmerMotion && (event == HyloHapticEvent.TAP ||
                event == HyloHapticEvent.TICK ||
                event == HyloHapticEvent.TOGGLE_ON ||
                event == HyloHapticEvent.TOGGLE_OFF)
        ) {
            return
        }

        val constant = when (event) {
            HyloHapticEvent.TAP -> HapticFeedbackConstants.KEYBOARD_TAP
            HyloHapticEvent.TICK -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.SEGMENT_TICK
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
            HyloHapticEvent.TOGGLE_ON -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.TOGGLE_ON
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
            HyloHapticEvent.TOGGLE_OFF -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.TOGGLE_OFF
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
            HyloHapticEvent.CONFIRM -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.CONTEXT_CLICK
            }
            HyloHapticEvent.REJECT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
            HyloHapticEvent.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
            HyloHapticEvent.GESTURE_THRESHOLD -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.GESTURE_START
            } else {
                HapticFeedbackConstants.CONTEXT_CLICK
            }
        }
        view.performHapticFeedback(constant)
    }
}

@Composable
fun rememberHyloHaptics(): (HyloHapticEvent) -> Unit {
    val view = LocalView.current
    val calmerMotion = LocalHyloCalmerMotion.current
    return remember(view, calmerMotion) {
        { event ->
            HyloHaptics.perform(view = view, event = event, calmerMotion = calmerMotion)
        }
    }
}
