package app.pixelmark.hylo.security

import android.os.SystemClock
import app.pixelmark.hylo.core.database.prefs.AppLockTimeout
import app.pixelmark.hylo.system.intent.HyloSystemAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class AppLockUiState(
    val isInitialized: Boolean = false,
    val isLocked: Boolean = false,
    val isAuthPromptInProgress: Boolean = false,
)

/**
 * Process-scoped coordinator for biometric App Lock state, background grace timeout tracking,
 * and deferral of incoming deep links / system actions while Hylo is locked.
 */
@Singleton
class AppLockController internal constructor(
    private val clockElapsedMs: () -> Long,
) {

    @Inject
    constructor() : this(clockElapsedMs = SystemClock::elapsedRealtime)

    private val _state = MutableStateFlow(AppLockUiState())
    val state: StateFlow<AppLockUiState> = _state.asStateFlow()

    private var appLockEnabled: Boolean = false
    private var appLockTimeout: AppLockTimeout = AppLockTimeout.ONE_MINUTE
    private var hasUnlockedSinceColdStart: Boolean = false
    private var backgroundedAtElapsedMs: Long? = null
    private val deferredSystemActions = ArrayDeque<HyloSystemAction>()
    private var hasDeferredAuthBounce: Boolean = false

    @Synchronized
    fun syncPreferences(
        appLockEnabled: Boolean,
        appLockTimeout: AppLockTimeout,
    ) {
        this.appLockEnabled = appLockEnabled
        this.appLockTimeout = appLockTimeout

        val current = _state.value
        if (!current.isInitialized) {
            val shouldLockOnColdStart = appLockEnabled && !hasUnlockedSinceColdStart
            _state.value = current.copy(
                isInitialized = true,
                isLocked = shouldLockOnColdStart,
            )
            return
        }

        if (!appLockEnabled && current.isLocked) {
            backgroundedAtElapsedMs = null
            _state.value = current.copy(isLocked = false)
        }
    }

    @Synchronized
    fun onAppBackgrounded() {
        val current = _state.value
        if (current.isAuthPromptInProgress) return
        if (!appLockEnabled) return
        if (!current.isLocked && backgroundedAtElapsedMs == null) {
            backgroundedAtElapsedMs = clockElapsedMs()
        }
    }

    @Synchronized
    fun onAppForegrounded() {
        evaluateBackgroundTimeoutLocked()
    }

    @Synchronized
    fun beginAuthenticationPrompt() {
        _state.value = _state.value.copy(isAuthPromptInProgress = true)
    }

    @Synchronized
    fun endAuthenticationPrompt() {
        _state.value = _state.value.copy(isAuthPromptInProgress = false)
    }

    @Synchronized
    fun onUnlockSucceeded() {
        hasUnlockedSinceColdStart = true
        backgroundedAtElapsedMs = null
        _state.value = _state.value.copy(
            isInitialized = true,
            isLocked = false,
            isAuthPromptInProgress = false,
        )
    }

    @Synchronized
    fun onAppLockSettingConfirmed(enabled: Boolean) {
        appLockEnabled = enabled
        backgroundedAtElapsedMs = null
        if (enabled) {
            hasUnlockedSinceColdStart = true
        }
        _state.value = _state.value.copy(
            isInitialized = true,
            isLocked = false,
            isAuthPromptInProgress = false,
        )
    }

    @Synchronized
    fun enqueueOrReturnImmediate(action: HyloSystemAction): HyloSystemAction? {
        if (shouldDeferLocked()) {
            deferredSystemActions.addLast(action)
            return null
        }
        return action
    }

    @Synchronized
    fun enqueueOrReturnImmediateAuthBounce(): Boolean {
        if (shouldDeferLocked()) {
            hasDeferredAuthBounce = true
            return false
        }
        return true
    }

    @Synchronized
    fun drainDeferredSystemActions(): List<HyloSystemAction> {
        if (shouldDeferLocked() || deferredSystemActions.isEmpty()) {
            return emptyList()
        }
        val drained = deferredSystemActions.toList()
        deferredSystemActions.clear()
        return drained
    }

    @Synchronized
    fun consumeDeferredAuthBounce(): Boolean {
        if (shouldDeferLocked() || !hasDeferredAuthBounce) {
            return false
        }
        hasDeferredAuthBounce = false
        return true
    }

    @Synchronized
    internal fun pendingDeferredActionCountForTest(): Int = deferredSystemActions.size

    private fun shouldDeferLocked(): Boolean {
        evaluateBackgroundTimeoutLocked()
        val current = _state.value
        return !current.isInitialized || current.isLocked
    }

    private fun evaluateBackgroundTimeoutLocked() {
        val bgAt = backgroundedAtElapsedMs ?: return
        backgroundedAtElapsedMs = null
        if (!appLockEnabled) return
        val current = _state.value
        if (current.isLocked) return

        val elapsedMs = (clockElapsedMs() - bgAt).coerceAtLeast(0L)
        if (shouldLockAfterBackground(elapsedMs, appLockTimeout)) {
            _state.value = current.copy(isLocked = true)
        }
    }

    companion object {
        internal fun shouldLockAfterBackground(
            elapsedMs: Long,
            timeout: AppLockTimeout,
        ): Boolean = when (timeout) {
            AppLockTimeout.IMMEDIATELY -> true
            else -> elapsedMs >= timeout.durationMs
        }
    }
}
