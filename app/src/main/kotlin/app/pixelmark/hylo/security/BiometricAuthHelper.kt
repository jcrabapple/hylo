package app.pixelmark.hylo.security

import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.util.concurrent.atomic.AtomicBoolean

sealed interface BiometricAuthResult {
    data object Success : BiometricAuthResult
    data object Cancelled : BiometricAuthResult
    data class Unavailable(val message: String) : BiometricAuthResult
    data class Error(val message: String) : BiometricAuthResult
}

interface AppLockAuthenticator {
    fun canAuthenticate(context: Context): Boolean

    fun authenticate(
        context: Context,
        title: String,
        subtitle: String,
        onResult: (BiometricAuthResult) -> Unit,
    )
}

val LocalAppLockAuthenticator = staticCompositionLocalOf<AppLockAuthenticator> {
    AndroidBiometricAuthenticator
}

object AndroidBiometricAuthenticator : AppLockAuthenticator {

    const val NO_SCREEN_LOCK_MESSAGE: String =
        "Set up a screen lock (PIN, pattern, password, or biometrics) in Android Settings to use App Lock."

    internal fun allowedAuthenticatorsForSdk(sdkInt: Int = Build.VERSION.SDK_INT): Int =
        if (sdkInt >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            // API 29 does not support combining BIOMETRIC_STRONG alone with DEVICE_CREDENTIAL;
            // BIOMETRIC_WEAK | DEVICE_CREDENTIAL enables both biometrics and PIN/pattern/password.
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }

    internal fun buildPromptInfo(
        title: String,
        subtitle: String,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): BiometricPrompt.PromptInfo =
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(allowedAuthenticatorsForSdk(sdkInt))
            .build()

    override fun canAuthenticate(context: Context): Boolean {
        val authenticators = allowedAuthenticatorsForSdk(Build.VERSION.SDK_INT)
        val biometricStatus = runCatching {
            BiometricManager.from(context).canAuthenticate(authenticators)
        }.getOrDefault(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE)

        if (biometricStatus == BiometricManager.BIOMETRIC_SUCCESS) {
            return true
        }
        val keyguardManager = context.getSystemService(KeyguardManager::class.java)
        return keyguardManager?.isDeviceSecure == true
    }

    override fun authenticate(
        context: Context,
        title: String,
        subtitle: String,
        onResult: (BiometricAuthResult) -> Unit,
    ) {
        if (!canAuthenticate(context)) {
            onResult(BiometricAuthResult.Unavailable(NO_SCREEN_LOCK_MESSAGE))
            return
        }

        val activity = context.findFragmentActivity()
        if (activity == null) {
            onResult(BiometricAuthResult.Error("Unable to launch biometric prompt from this window."))
            return
        }

        val completed = AtomicBoolean(false)
        fun deliver(result: BiometricAuthResult) {
            if (completed.compareAndSet(false, true)) {
                onResult(result)
            }
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    deliver(BiometricAuthResult.Success)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val mapped = when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_CANCELED,
                        -> BiometricAuthResult.Cancelled

                        BiometricPrompt.ERROR_NO_BIOMETRICS,
                        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
                        BiometricPrompt.ERROR_HW_NOT_PRESENT,
                        BiometricPrompt.ERROR_HW_UNAVAILABLE,
                        -> BiometricAuthResult.Unavailable(NO_SCREEN_LOCK_MESSAGE)

                        else -> BiometricAuthResult.Error(
                            errString.toString().ifBlank { "Authentication failed. Please try again." },
                        )
                    }
                    deliver(mapped)
                }

                override fun onAuthenticationFailed() {
                    // System prompt stays open and allows retry; do not complete yet.
                }
            },
        )

        runCatching {
            prompt.authenticate(buildPromptInfo(title = title, subtitle = subtitle))
        }.onFailure { err ->
            deliver(
                BiometricAuthResult.Error(
                    err.message?.takeIf { it.isNotBlank() }
                        ?: "Could not start biometric authentication.",
                ),
            )
        }
    }
}

tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
