package app.pixelmark.hylo.system.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import app.pixelmark.hylo.R
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import java.util.concurrent.atomic.AtomicLong

/**
 * Play flavor stub for the FOSS-only `"Keep teammate alerts live"` foreground service.
 *
 * The `play` distribution omits `FOREGROUND_SERVICE_REMOTE_MESSAGING` and the
 * `remoteMessaging` service declaration entirely (see `app/src/play/AndroidManifest.xml`),
 * so this stub never calls `startForeground()` and never starts a service. Shared callers
 * (`HyloApplication`, `HostControlViewModel`, `HyloKeepAliveActionReceiver`) compile against
 * the same API in both flavors while [BuildConfig.ENABLE_KEEP_ALIVE_FGS] remains `false` here.
 */
class HyloTeammateKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf(startId)
    }

    companion object {
        const val CHANNEL_KEEP_ALIVE: String = "hylo_keep_alive"
        const val NOTIFICATION_ID: Int = 5290
        const val REQ_KEEP_ALIVE_CONTENT: Int = 5360
        const val REQ_KEEP_ALIVE_STOP: Int = 5361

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

        /** Play builds never start the FOSS keep-alive foreground service. */
        fun start(context: Context): Boolean = false

        fun stop(context: Context): Boolean = false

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
        ): Boolean = false

        fun reconcile(context: Context, enabled: Boolean) {
            // No-op in the Play flavor: periodic WorkManager sync remains active instead.
        }
    }
}
