package app.pixelmark.hylo.system.tile

import android.annotation.SuppressLint
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.system.intent.HyloSystemIntents

/**
 * Android Quick Settings tile ("New Hylo Chat") that displays the active agent profile subtitle
 * and launches straight into a new Hylo chat session from anywhere on the device.
 */
class HyloQuickSettingsTileService : TileService() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface TileEntryPoint {
        fun machineDao(): MachineDao
    }

    private var tileScope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.state = Tile.STATE_ACTIVE
        tile.label = "Hylo Chat"
        tile.subtitle = "New chat"
        tile.updateTile()

        tileScope?.cancel()
        tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO).apply {
            launch {
                val primary = runCatching {
                    EntryPointAccessors.fromApplication(applicationContext, TileEntryPoint::class.java)
                        .machineDao()
                        .observePrimaryMachine()
                        .firstOrNull()
                }.getOrNull()

                val profile = primary?.activeProfileName?.takeIf { it.isNotBlank() }
                if (profile != null) {
                    withContext(Dispatchers.Main) {
                        qsTile?.let { activeTile ->
                            activeTile.subtitle = "@$profile"
                            activeTile.state = Tile.STATE_ACTIVE
                            activeTile.updateTile()
                        }
                    }
                }
            }
        }
    }

    override fun onStopListening() {
        tileScope?.cancel()
        tileScope = null
        super.onStopListening()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intent = HyloSystemIntents.newChatIntent(applicationContext)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = HyloSystemIntents.activityPendingIntent(
                context = applicationContext,
                requestCode = REQUEST_CODE_QS_TILE,
                intent = intent,
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        internal const val REQUEST_CODE_QS_TILE: Int = 5350
    }
}
