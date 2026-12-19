package app.pixelmark.hylo.system.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.network.di.GatewayEngineScope
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import javax.inject.Inject

/**
 * Handles the signed `Turn off` action on the `"Keep teammate alerts live"` foreground
 * notification: revokes the persisted opt-in and stops the keep-alive service cleanly.
 */
@AndroidEntryPoint
class HyloKeepAliveActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var preferencesRepository: HyloPreferencesRepository

    @Inject
    @GatewayEngineScope
    lateinit var engineScope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (!HyloSystemIntents.hasValidInternalToken(context, intent)) return
        if (intent.action != HyloSystemIntents.ACTION_STOP_KEEP_ALIVE) return
        HyloTeammateKeepAliveService.markStopRequestedAndStop(context)
        val pendingResult = goAsync()
        engineScope.launch {
            try {
                runCatching { preferencesRepository.setKeepTeammateAlertsLiveEnabled(false) }
                HyloTeammateKeepAliveService.markStopRequestedAndStop(context)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
