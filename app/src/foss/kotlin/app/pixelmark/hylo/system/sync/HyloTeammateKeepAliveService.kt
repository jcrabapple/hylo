package app.pixelmark.hylo.system.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.network.di.GatewayEngineScope
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

/**
 * Tier 5A opt-in `"Keep teammate alerts live"` foreground service (`foregroundServiceType="remoteMessaging"`).
 *
 * Runs a quiet, low-importance ongoing notification while ensuring [GatewaySessionEngine]
 * stays connected to the primary machine for instant approvals, browser handoffs, and routine alerts.
 */
@AndroidEntryPoint
class HyloTeammateKeepAliveService : Service() {

    @Inject
    lateinit var gatewaySessionEngine: GatewaySessionEngine

    @Inject
    lateinit var machineDao: MachineDao

    @Inject
    @GatewayEngineScope
    lateinit var engineScope: CoroutineScope

    private var connectionJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        if (!BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
            stopSelf()
            return
        }
        createKeepAliveChannel(this)
        startForegroundCompat()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        startForegroundCompat()
        ensureConnectionAndObserve()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat() {
        val notification = buildKeepAliveNotification(this)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: Throwable) {
            stopSelf()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        connectionJob?.cancel()
        connectionJob = null
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf(startId)
    }

    private fun ensureConnectionAndObserve() {
        if (connectionJob?.isActive == true) return
        connectionJob = engineScope.launch {
            runCatching {
                val primary = machineDao.getPrimaryMachine() ?: return@runCatching
                if (DemoModeConstants.isDemoMachineId(primary.machineId)) {
                    stopSelf()
                    return@launch
                }
                val state = gatewaySessionEngine.connectionState.value
                if (state is ConnectionStatus.Disconnected) {
                    gatewaySessionEngine.connect(primary.machineId, force = false)
                }
            }
            gatewaySessionEngine.connectionState.collect { state ->
                if (state is ConnectionStatus.Disconnected) {
                    val primary = runCatching { machineDao.getPrimaryMachine() }.getOrNull()
                        ?: return@collect
                    if (DemoModeConstants.isDemoMachineId(primary.machineId)) {
                        stopSelf()
                        return@collect
                    }
                    delay(RECONNECT_DELAY_MS)
                    runCatching { gatewaySessionEngine.connect(primary.machineId, force = false) }
                }
            }
        }
    }

    override fun onDestroy() {
        connectionJob?.cancel()
        connectionJob = null
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
            // Best-effort foreground teardown.
        }
        stopSelf()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_KEEP_ALIVE: String = "hylo_keep_alive"
        const val NOTIFICATION_ID: Int = 5290
        const val REQ_KEEP_ALIVE_CONTENT: Int = 5360
        const val REQ_KEEP_ALIVE_STOP: Int = 5361
        private const val RECONNECT_DELAY_MS: Long = 2_000L

        fun createKeepAliveChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_KEEP_ALIVE,
                "Teammate Alerts Keep-Alive",
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = "Quiet low-priority notification that keeps teammate alerts connected in the background."
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        fun buildKeepAliveNotification(context: Context): Notification {
            val contentIntent = HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_KEEP_ALIVE_CONTENT,
                intent = HyloSystemIntents.openAndroid16SystemIntent(context),
            )
            val stopIntent = HyloSystemIntents.broadcastPendingIntent(
                context = context,
                requestCode = REQ_KEEP_ALIVE_STOP,
                intent = HyloSystemIntents.notificationKeepAliveStopIntent(context),
                mutable = false,
            )
            return NotificationCompat.Builder(context, CHANNEL_KEEP_ALIVE)
                .setSmallIcon(R.drawable.ic_hylo_notification)
                .setContentTitle("Keeping teammate alerts connected")
                .setContentText("Low-priority notification keeps approvals, browser handoffs, and routine alerts instant.")
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText("Low-priority notification keeps approvals, browser handoffs, and routine alerts instant."),
                )
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(contentIntent)
                .addAction(0, "Turn off", stopIntent)
                .build()
        }

        /** Starts the foreground keep-alive service; never throws when background starts are blocked or flavor disables it. */
        fun start(context: Context): Boolean {
            if (!BuildConfig.ENABLE_KEEP_ALIVE_FGS) return false
            val appContext = context.applicationContext
            return try {
                ContextCompat.startForegroundService(
                    appContext,
                    Intent(appContext, HyloTeammateKeepAliveService::class.java),
                )
                true
            } catch (_: SecurityException) {
                false
            } catch (_: IllegalStateException) {
                // Covers ForegroundServiceStartNotAllowedException on Android 12+.
                false
            } catch (_: Throwable) {
                false
            }
        }

        fun stop(context: Context): Boolean {
            val appContext = context.applicationContext
            return try {
                appContext.stopService(Intent(appContext, HyloTeammateKeepAliveService::class.java))
                true
            } catch (_: Throwable) {
                false
            }
        }

        private val reconcileLock = Any()
        private val reconcileGen = AtomicLong(0L)

        internal fun reconcileGeneration(): Long = reconcileGen.get()

        internal fun markStopRequestedAndStop(context: Context): Boolean {
            synchronized(reconcileLock) {
                reconcileGen.incrementAndGet()
                return stop(context)
            }
        }

        internal fun reconcileIfUnchanged(
            context: Context,
            enabled: Boolean,
            expectedGeneration: Long,
        ): Boolean {
            if (!BuildConfig.ENABLE_KEEP_ALIVE_FGS) return false
            synchronized(reconcileLock) {
                if (reconcileGen.get() != expectedGeneration) return false
                reconcile(context, enabled)
                return true
            }
        }

        fun reconcile(context: Context, enabled: Boolean) {
            if (!BuildConfig.ENABLE_KEEP_ALIVE_FGS) return
            if (enabled) start(context) else stop(context)
        }
    }
}
