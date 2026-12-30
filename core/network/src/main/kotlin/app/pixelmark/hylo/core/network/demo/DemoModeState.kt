package app.pixelmark.hylo.core.network.demo

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Synchronous + reactive Offline Demo Mode state holder.
 *
 * Hydrates from [SharedPreferences] synchronously on construction so fail-closed OkHttp/DNS
 * guards are active from the first instruction of cold process start before async DataStore
 * collection begins.
 */
@Singleton
class DemoModeState private constructor(
    private val prefs: SharedPreferences?,
    initialActive: Boolean,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        initialActive = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ACTIVE, false),
    )

    constructor(initialActive: Boolean = false) : this(
        prefs = null,
        initialActive = initialActive,
    )

    private val activeFlag = AtomicBoolean(initialActive)
    private val _isActiveFlow = MutableStateFlow(initialActive)
    val isActiveFlow: StateFlow<Boolean> = _isActiveFlow.asStateFlow()

    val isActive: Boolean
        get() = activeFlag.get()

    fun setActive(active: Boolean) {
        prefs?.edit()?.putBoolean(KEY_ACTIVE, active)?.commit()
        activeFlag.set(active)
        _isActiveFlow.value = active
    }

    companion object {
        private const val PREFS_NAME = "hylo_demo_mode"
        private const val KEY_ACTIVE = "active"
    }
}
