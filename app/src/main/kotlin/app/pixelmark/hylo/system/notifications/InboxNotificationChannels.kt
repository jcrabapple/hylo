package app.pixelmark.hylo.system.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.floor

/**
 * 5 canonical Hermes Inbox & Routine Android notification channels shared between server push
 * payloads (`ch`) and Android OS notification settings.
 */
object InboxNotificationChannels {
    const val ALERTS_FAILURES: String = "alerts_failures"
    const val CRON_RESULTS: String = "cron_results"
    const val DIGESTS: String = "digests"
    const val ARTIFACTS_FILES: String = "artifacts_files"
    const val SYNC_HEALTH: String = "sync_health"

    data class Spec(
        val id: String,
        val name: String,
        val description: String,
        val importance: Int,
    )

    val ALL: List<Spec> = listOf(
        Spec(
            id = ALERTS_FAILURES,
            name = "Alerts & Failures",
            description = "Failed routine runs, overdue jobs, delivery errors, and critical alerts",
            importance = NotificationManager.IMPORTANCE_HIGH,
        ),
        Spec(
            id = CRON_RESULTS,
            name = "Routine Results",
            description = "Scheduled routine outputs, snooze returns, and explicit inbox results",
            importance = NotificationManager.IMPORTANCE_DEFAULT,
        ),
        Spec(
            id = DIGESTS,
            name = "Scheduled Digests",
            description = "Scheduled digest bundles and quiet-hours wake-up summaries",
            importance = NotificationManager.IMPORTANCE_DEFAULT,
        ),
        Spec(
            id = ARTIFACTS_FILES,
            name = "Files & Artifacts",
            description = "Shared deliverables, generated files, and routine artifacts",
            importance = NotificationManager.IMPORTANCE_LOW,
        ),
        Spec(
            id = SYNC_HEALTH,
            name = "Inbox & Sync Health",
            description = "Inbox server reachability, push relay health, and background sync warnings",
            importance = NotificationManager.IMPORTANCE_MIN,
        ),
    )

    fun registerAll(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        for (spec in ALL) {
            val channel = NotificationChannel(spec.id, spec.name, spec.importance).apply {
                description = spec.description
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun normalizeChannelId(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return ALL.firstOrNull { it.id == trimmed }?.id ?: CRON_RESULTS
    }

    /**
     * Inspects Android OS notification settings to detect channels muted by the user
     * (`IMPORTANCE_NONE`) or app-wide notification blocking.
     */
    fun detectBlockedChannels(context: Context): List<Spec> {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return emptyList()
        if (!nm.areNotificationsEnabled()) return ALL
        return ALL.filter { spec ->
            val channel = nm.getNotificationChannel(spec.id)
            channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE
        }
    }

    fun channelSettingsIntent(context: Context, channelId: String): Intent =
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        }

    fun appNotificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
}

/**
 * Pure local quiet-hours and mute configuration for Gateway-only users (or offline gate preview).
 *
 * [weekdayMask] uses 7 bits where bit `0` (`1 shl 0`) is Monday through bit `6` (`1 shl 6`) Sunday.
 * [breakthrough] supports `"critical"`, `"failures"`, and `"none"`.
 */
data class LocalQuietHoursConfig(
    val enabled: Boolean = false,
    val startMinute: Int = 22 * 60,
    val endMinute: Int = 7 * 60,
    val weekdayMask: Int = 0b1111111,
    val breakthrough: String = "critical",
    val hardDnd: Boolean = false,
    val muteAllUntilEpochSec: Double? = null,
)

enum class LocalAlertSeverity {
    INFO,
    ATTENTION,
    FAILURE,
    CRITICAL,
}

data class LocalNotificationGateDecision(
    val allowNow: Boolean,
    val reason: String,
)

/**
 * Evaluates whether a local alert of [severity] should fire immediately at [nowEpochSec] in
 * [zoneId] under [config].
 *
 * Precedence:
 * 1. [LocalQuietHoursConfig.hardDnd] blocks all alerts including [LocalAlertSeverity.CRITICAL].
 * 2. Active [LocalQuietHoursConfig.muteAllUntilEpochSec] (`> nowEpochSec`) blocks all alerts.
 * 3. Active quiet-hours window `[startMinute, endMinute)` (correctly evaluating yesterday's
 *    weekday bit on the post-midnight half when `startMinute > endMinute`) applies the
 *    [LocalQuietHoursConfig.breakthrough] policy:
 *    - `"critical"`: allows [LocalAlertSeverity.CRITICAL]
 *    - `"failures"` (or `"failure"`): allows [LocalAlertSeverity.FAILURE] and [LocalAlertSeverity.CRITICAL]
 *    - `"none"`: blocks all severities
 */
fun evaluateLocalNotificationGate(
    config: LocalQuietHoursConfig,
    severity: LocalAlertSeverity,
    nowEpochSec: Double,
    zoneId: ZoneId = ZoneId.systemDefault(),
): LocalNotificationGateDecision {
    if (config.hardDnd) {
        return LocalNotificationGateDecision(allowNow = false, reason = "hard_dnd")
    }

    val muteUntil = config.muteAllUntilEpochSec
    if (muteUntil != null && muteUntil > nowEpochSec) {
        return LocalNotificationGateDecision(allowNow = false, reason = "muted_global")
    }

    if (!config.enabled || config.weekdayMask == 0) {
        return LocalNotificationGateDecision(allowNow = true, reason = "allowed")
    }

    val start = Math.floorMod(config.startMinute, 24 * 60)
    val end = Math.floorMod(config.endMinute, 24 * 60)
    if (start == end) {
        return LocalNotificationGateDecision(allowNow = true, reason = "allowed")
    }

    val wholeSec = floor(nowEpochSec).toLong()
    val nanos = ((nowEpochSec - wholeSec) * 1_000_000_000.0).toLong().coerceIn(0L, 999_999_999L)
    val now = Instant.ofEpochSecond(wholeSec, nanos).atZone(zoneId)
    val currentMinute = now.hour * 60 + now.minute
    val todayBit = 1 shl (now.dayOfWeek.value - 1)
    val yesterdayBit = 1 shl (now.minusDays(1).dayOfWeek.value - 1)

    val inQuietWindow = if (start < end) {
        (config.weekdayMask and todayBit) != 0 && currentMinute in start until end
    } else {
        val beforeMidnight = currentMinute >= start && (config.weekdayMask and todayBit) != 0
        val afterMidnight = currentMinute < end && (config.weekdayMask and yesterdayBit) != 0
        beforeMidnight || afterMidnight
    }

    if (!inQuietWindow) {
        return LocalNotificationGateDecision(allowNow = true, reason = "allowed")
    }

    return when (config.breakthrough.trim().lowercase(Locale.US)) {
        "critical" -> {
            if (severity == LocalAlertSeverity.CRITICAL) {
                LocalNotificationGateDecision(allowNow = true, reason = "quiet_breakthrough_critical")
            } else {
                LocalNotificationGateDecision(allowNow = false, reason = "held_quiet")
            }
        }
        "failures", "failure" -> {
            if (severity == LocalAlertSeverity.FAILURE || severity == LocalAlertSeverity.CRITICAL) {
                LocalNotificationGateDecision(allowNow = true, reason = "quiet_breakthrough_failures")
            } else {
                LocalNotificationGateDecision(allowNow = false, reason = "held_quiet")
            }
        }
        "none" -> LocalNotificationGateDecision(allowNow = false, reason = "held_quiet")
        else -> LocalNotificationGateDecision(allowNow = false, reason = "held_quiet")
    }
}
