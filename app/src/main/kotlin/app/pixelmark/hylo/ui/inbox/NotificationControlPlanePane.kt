@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.inbox

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInbox
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.NotificationsPaused
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.InboxNotificationEventEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloCategoryIconBadge
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardGroup
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedCardItem
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.system.notifications.InboxNotificationChannels
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor

object NotificationControlPlaneTestTags {
    const val OS_BLOCKED_BANNER: String = "notif_cp_os_blocked_banner"
    const val QUICK_MUTE_1H: String = "notif_cp_quick_mute_1h"
    const val QUICK_MUTE_4H: String = "notif_cp_quick_mute_4h"
    const val QUICK_MUTE_8AM: String = "notif_cp_quick_mute_8am"
    const val QUICK_MUTE_RESUME: String = "notif_cp_quick_mute_resume"
    const val QUIET_HOURS_BAR: String = "notif_cp_quiet_hours_bar"
    const val BREAKTHROUGH_CHIP_PREFIX: String = "notif_cp_breakthrough_"
    const val HARD_DND_SWITCH: String = "notif_cp_hard_dnd_switch"
    const val DELIVER_DIGEST_NOW: String = "notif_cp_deliver_digest_now"
    const val AUDIT_LOG_SECTION: String = "notif_cp_audit_log_section"
    const val UNIFIED_PUSH_CARD: String = "notif_cp_unified_push_card"
    const val PAIR_INBOX_BUTTON: String = "notif_cp_pair_inbox_button"
    const val UNPAIR_INBOX_BUTTON: String = "notif_cp_unpair_inbox_button"
    const val UNPAIR_CONFIRM_DIALOG: String = "notif_cp_unpair_confirm_dialog"
    const val UNPAIR_CONFIRM_BUTTON: String = "notif_cp_unpair_confirm_button"
    const val UNPAIR_CANCEL_BUTTON: String = "notif_cp_unpair_cancel_button"
    const val ERROR_BANNER: String = "notif_cp_error_banner"
    const val ERROR_DISMISS_BUTTON: String = "notif_cp_error_dismiss_button"
    const val STATUS_BANNER: String = "notif_cp_status_banner"
    const val STATUS_DISMISS_BUTTON: String = "notif_cp_status_dismiss_button"
}

/**
 * Payload emitted when the user saves a quiet-hours schedule preset and weekday mask.
 */
data class QuietWindowEdit(
    val startMinute: Int,
    val endMinute: Int,
    val weekdayMask: Int,
    val enabled: Boolean = true,
)

private data class QuietPreset(
    val label: String,
    val startMinute: Int,
    val endMinute: Int,
)

private val QuietWindowPresets: List<QuietPreset> = listOf(
    QuietPreset(label = "22:00–07:00", startMinute = 22 * 60, endMinute = 7 * 60),
    QuietPreset(label = "23:00–08:00", startMinute = 23 * 60, endMinute = 8 * 60),
    QuietPreset(label = "21:00–06:00", startMinute = 21 * 60, endMinute = 6 * 60),
)

private val WeekdayLabels: List<Pair<String, String>> = listOf(
    "M" to "Monday",
    "T" to "Tuesday",
    "W" to "Wednesday",
    "T" to "Thursday",
    "F" to "Friday",
    "S" to "Saturday",
    "S" to "Sunday",
)

private val SameDayTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val DateTimeShortFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)

/**
 * Computes exact seconds from [nowEpochSec] until the next 08:00 local wall-clock time in [zoneId].
 * If [nowEpochSec] is already at or past 08:00 today, rolls forward to 08:00 tomorrow (handling
 * DST transitions accurately via `ZonedDateTime`).
 */
fun secondsUntilNext8Am(
    nowEpochSec: Double = System.currentTimeMillis() / 1000.0,
    zoneId: ZoneId = ZoneId.systemDefault(),
): Double {
    val wholeSec = floor(nowEpochSec).toLong()
    val nanos = ((nowEpochSec - wholeSec) * 1_000_000_000.0).toLong().coerceIn(0L, 999_999_999L)
    val now = Instant.ofEpochSecond(wholeSec, nanos).atZone(zoneId)
    val today8Am = now.toLocalDate().atTime(8, 0).atZone(zoneId)
    val target = if (today8Am.isAfter(now)) {
        today8Am
    } else {
        now.toLocalDate().plusDays(1).atTime(8, 0).atZone(zoneId)
    }
    val duration = Duration.between(now.toInstant(), target.toInstant())
    return duration.seconds + duration.nano / 1_000_000_000.0
}

/**
 * Modular, self-contained Notification Control Plane surface combining all switchboard cards so
 * it can be embedded inside a bottom sheet or scrollable settings pane without nested lazy lists.
 */
@Composable
fun NotificationControlPlanePane(
    blockedChannels: List<InboxNotificationChannels.Spec>,
    muteAllUntilEpochSec: Double?,
    schedules: List<InboxScheduleEntity>,
    quietBreakthrough: String,
    dndHard: Boolean,
    heldDigestCount: Int,
    nextDigestAtEpochSec: Double?,
    isDigestBusy: Boolean,
    auditEvents: List<InboxNotificationEventEntity>,
    server: InboxServerEntity?,
    isFossFlavor: Boolean,
    installedDistributors: List<String>,
    activeDistributor: String?,
    pushRegistered: Boolean,
    onOpenChannelSettings: (String) -> Unit,
    onMuteDurationSeconds: (Double) -> Unit,
    onMuteUntil8Am: (Double) -> Unit,
    onResumeAlerts: () -> Unit,
    onSelectBreakthrough: (String) -> Unit,
    onToggleHardDnd: (Boolean) -> Unit,
    onEditQuietWindow: ((QuietWindowEdit) -> Unit)?,
    onDeliverDigestNow: () -> Unit,
    onToggleSchedule: (scheduleId: Int, enabled: Boolean) -> Unit,
    onPairServer: () -> Unit,
    onUnpairServer: () -> Unit,
    onSelectDistributor: (String) -> Unit,
    onDisablePush: () -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    statusMessage: String? = null,
    onDismissError: () -> Unit = {},
    onDismissStatus: () -> Unit = {},
    nowEpochSec: Double = System.currentTimeMillis() / 1000.0,
    zoneId: ZoneId = ZoneId.systemDefault(),
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberHyloHaptics()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val visibleError = errorMessage?.takeIf { it.isNotBlank() }
        if (visibleError != null) {
            Surface(
                shape = HyloShapeTokens.Large,
                color = scheme.errorContainer,
                contentColor = scheme.onErrorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag(NotificationControlPlaneTestTags.ERROR_BANNER),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = visibleError,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onDismissError()
                        },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = scheme.onErrorContainer,
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(NotificationControlPlaneTestTags.ERROR_DISMISS_BUTTON),
                    ) {
                        Text("Dismiss", style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                }
            }
        }

        val visibleStatus = statusMessage?.takeIf { it.isNotBlank() }
        if (visibleStatus != null) {
            Surface(
                shape = HyloShapeTokens.Large,
                color = scheme.secondaryContainer,
                contentColor = scheme.onSecondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag(NotificationControlPlaneTestTags.STATUS_BANNER),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = visibleStatus,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onDismissStatus()
                        },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = scheme.onSecondaryContainer,
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(NotificationControlPlaneTestTags.STATUS_DISMISS_BUTTON),
                    ) {
                        Text("Dismiss", style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                }
            }
        }

        OsChannelBlockedBanner(
            blockedChannels = blockedChannels,
            onOpenChannelSettings = onOpenChannelSettings,
        )
        GlobalQuickMuteCard(
            muteAllUntilEpochSec = muteAllUntilEpochSec,
            onMuteDurationSeconds = onMuteDurationSeconds,
            onMuteUntil8Am = onMuteUntil8Am,
            onResumeAlerts = onResumeAlerts,
            nowEpochSec = nowEpochSec,
            zoneId = zoneId,
        )
        QuietHoursVisualCard(
            schedules = schedules,
            quietBreakthrough = quietBreakthrough,
            dndHard = dndHard,
            onSelectBreakthrough = onSelectBreakthrough,
            onToggleHardDnd = onToggleHardDnd,
            onEditQuietWindow = onEditQuietWindow,
        )
        DigestWindowsCard(
            schedules = schedules,
            heldDigestCount = heldDigestCount,
            nextDigestAtEpochSec = nextDigestAtEpochSec,
            isBusy = isDigestBusy,
            onDeliverNow = onDeliverDigestNow,
            onToggleSchedule = onToggleSchedule,
            zoneId = zoneId,
        )
        InboxConnectionAndPushCard(
            server = server,
            isFossFlavor = isFossFlavor,
            installedDistributors = installedDistributors,
            activeDistributor = activeDistributor,
            pushRegistered = pushRegistered,
            onPairServer = onPairServer,
            onUnpairServer = onUnpairServer,
            onSelectDistributor = onSelectDistributor,
            onDisablePush = onDisablePush,
        )
        DeliveryAuditLogCard(
            events = auditEvents,
            zoneId = zoneId,
        )
    }
}

@Composable
fun OsChannelBlockedBanner(
    blockedChannels: List<InboxNotificationChannels.Spec>,
    onOpenChannelSettings: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (blockedChannels.isEmpty()) return
    val haptics = rememberHyloHaptics()
    val scheme = MaterialTheme.colorScheme
    val allBlocked = blockedChannels.size >= InboxNotificationChannels.ALL.size

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(NotificationControlPlaneTestTags.OS_BLOCKED_BANNER)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = HyloShapeTokens.LargeIncreased,
        color = scheme.errorContainer,
        contentColor = scheme.onErrorContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsOff,
                    contentDescription = null,
                    tint = scheme.error,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = if (allBlocked) {
                        "Android notifications are turned off"
                    } else {
                        "Notification channel muted in Android Settings"
                    },
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = scheme.onErrorContainer,
                )
            }
            Text(
                text = if (allBlocked) {
                    "Enable Hylo notifications in system settings so routine failures and inbox alerts can arrive."
                } else {
                    "Muted by OS: ${blockedChannels.joinToString(", ") { it.name }}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onErrorContainer,
            )
            Button(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onOpenChannelSettings(blockedChannels.first().id)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.error,
                    contentColor = scheme.onError,
                ),
                shape = HyloShapeTokens.Full,
                modifier = Modifier.defaultMinSize(
                    minWidth = HyloMotion.MinimumTouchTarget,
                    minHeight = HyloMotion.MinimumTouchTarget,
                ),
            ) {
                Text(
                    text = if (allBlocked) "Open Notification Settings" else "Open OS Channel Settings",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        }
    }
}

@Composable
fun GlobalQuickMuteCard(
    muteAllUntilEpochSec: Double?,
    onMuteDurationSeconds: (Double) -> Unit,
    onMuteUntil8Am: (Double) -> Unit,
    onResumeAlerts: () -> Unit,
    modifier: Modifier = Modifier,
    nowEpochSec: Double = System.currentTimeMillis() / 1000.0,
    zoneId: ZoneId = ZoneId.systemDefault(),
) {
    val haptics = rememberHyloHaptics()
    val calmerMotion = LocalHyloCalmerMotion.current
    val scheme = MaterialTheme.colorScheme
    val isMuted = muteAllUntilEpochSec != null && muteAllUntilEpochSec > nowEpochSec

    HyloSegmentedCardGroup(modifier = modifier) {
        HyloSegmentedCardItem {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HyloCategoryIconBadge(
                        categoryKey = if (isMuted) "security" else "updates",
                        icon = if (isMuted) Icons.Rounded.NotificationsPaused else Icons.Rounded.NotificationsActive,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Quick Mute",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = if (isMuted) {
                                "Muted until ${formatEpochShort(muteAllUntilEpochSec, nowEpochSec, zoneId)}"
                            } else {
                                "Pause all routine & inbox alerts temporarily"
                            },
                            style = if (isMuted) {
                                MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily)
                            } else {
                                MaterialTheme.typography.bodySmall
                            },
                            color = if (isMuted) scheme.primary else scheme.onSurfaceVariant,
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onMuteDurationSeconds(3600.0)
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(NotificationControlPlaneTestTags.QUICK_MUTE_1H),
                    ) {
                        Text("1h", style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                    OutlinedButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onMuteDurationSeconds(14400.0)
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(NotificationControlPlaneTestTags.QUICK_MUTE_4H),
                    ) {
                        Text("4h", style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                    OutlinedButton(
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            onMuteUntil8Am(secondsUntilNext8Am(nowEpochSec, zoneId))
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(NotificationControlPlaneTestTags.QUICK_MUTE_8AM),
                    ) {
                        Text("Until 8 AM", style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                }

                AnimatedVisibility(
                    visible = isMuted,
                    enter = if (calmerMotion) {
                        EnterTransition.None
                    } else {
                        expandVertically(animationSpec = HyloMotion.spatialFast()) +
                            fadeIn(animationSpec = HyloMotion.effectsFast())
                    },
                    exit = if (calmerMotion) {
                        ExitTransition.None
                    } else {
                        shrinkVertically(animationSpec = HyloMotion.spatialFast()) +
                            fadeOut(animationSpec = HyloMotion.effectsFast())
                    },
                ) {
                    Button(
                        onClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            onResumeAlerts()
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(NotificationControlPlaneTestTags.QUICK_MUTE_RESUME),
                    ) {
                        Text("Resume Alerts", style = MaterialTheme.typography.labelLargeEmphasized)
                    }
                }
            }
        }
    }
}

@Composable
fun QuietHoursVisualCard(
    schedules: List<InboxScheduleEntity>,
    quietBreakthrough: String,
    dndHard: Boolean,
    onSelectBreakthrough: (String) -> Unit,
    onToggleHardDnd: (Boolean) -> Unit,
    onEditQuietWindow: ((QuietWindowEdit) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val scheme = MaterialTheme.colorScheme
    val quietSchedules = remember(schedules) {
        schedules.filter {
            it.enabled && (it.kind == InboxScheduleEntity.KIND_QUIET_HOURS || it.kind == "quiet")
        }
    }
    val digestSchedules = remember(schedules) {
        schedules.filter { it.enabled && it.kind == InboxScheduleEntity.KIND_DIGEST }
    }
    val primaryQuiet = remember(schedules) {
        schedules.firstOrNull {
            it.kind == InboxScheduleEntity.KIND_QUIET_HOURS || it.kind == "quiet"
        }
    }
    var showEditorSheet by remember { mutableStateOf(false) }

    val timelineDescription = remember(quietSchedules, digestSchedules) {
        buildString {
            append("24-hour notification schedule. ")
            if (quietSchedules.isEmpty()) {
                append("No quiet hours active.")
            } else {
                append("Quiet hours: ")
                append(
                    quietSchedules.joinToString(", ") { q ->
                        "${formatMinutes24h(q.startMinute)} to ${formatMinutes24h(q.endMinute ?: 0)}"
                    },
                )
                append(".")
            }
            if (digestSchedules.isNotEmpty()) {
                append(" Digest deliveries at ")
                append(
                    digestSchedules.joinToString(", ") { d ->
                        formatMinutes24h(d.slotMinute ?: d.startMinute)
                    },
                )
                append(".")
            }
        }
    }

    val normalizedBreakthrough = when (quietBreakthrough.trim().lowercase(Locale.US)) {
        "failure", "failures" -> "failures"
        "none" -> "none"
        else -> "critical"
    }

    val trackColor = scheme.surfaceContainerHighest
    val tickColor = scheme.outlineVariant
    val quietSpanColor = scheme.primary
    val digestMarkerColor = scheme.tertiary

    HyloSegmentedCardGroup(modifier = modifier) {
        HyloSegmentedCardItem {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HyloCategoryIconBadge(
                        categoryKey = "agent",
                        icon = Icons.Rounded.Bedtime,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Quiet Hours & Schedule",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = if (quietSchedules.isEmpty()) {
                                "No quiet window enabled"
                            } else {
                                quietSchedules.joinToString(" · ") { q ->
                                    "${formatMinutes24h(q.startMinute)}–${formatMinutes24h(q.endMinute ?: 0)} ${formatWeekdayMask(q.weekdayMask)}"
                                }
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                            color = scheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (onEditQuietWindow != null) {
                        FilledTonalButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                showEditorSheet = true
                            },
                            shape = HyloShapeTokens.Full,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Edit", style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }
                }

                // 24-hour visual Canvas timeline bar
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .clip(HyloShapeTokens.Medium)
                            .testTag(NotificationControlPlaneTestTags.QUIET_HOURS_BAR)
                            .semantics { contentDescription = timelineDescription },
                    ) {
                        val corner = CornerRadius(size.height / 2f, size.height / 2f)
                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = corner,
                        )

                        // Subtle 06 / 12 / 18 hour guides
                        val tickWidth = 1.dp.toPx()
                        listOf(6f, 12f, 18f).forEach { hour ->
                            val x = (hour / 24f) * size.width
                            drawRect(
                                color = tickColor,
                                topLeft = Offset(x - tickWidth / 2f, 0f),
                                size = Size(tickWidth, size.height),
                            )
                        }

                        // Primary quiet spans (including midnight wrap)
                        for (q in quietSchedules) {
                            val endMin = q.endMinute ?: continue
                            val startPx = (q.startMinute.coerceIn(0, 1440) / 1440f) * size.width
                            val endPx = (endMin.coerceIn(0, 1440) / 1440f) * size.width
                            if (q.startMinute < endMin) {
                                drawRect(
                                    color = quietSpanColor,
                                    topLeft = Offset(startPx, 0f),
                                    size = Size((endPx - startPx).coerceAtLeast(2f), size.height),
                                )
                            } else if (q.startMinute > endMin) {
                                drawRect(
                                    color = quietSpanColor,
                                    topLeft = Offset(startPx, 0f),
                                    size = Size((size.width - startPx).coerceAtLeast(2f), size.height),
                                )
                                drawRect(
                                    color = quietSpanColor,
                                    topLeft = Offset(0f, 0f),
                                    size = Size(endPx.coerceAtLeast(2f), size.height),
                                )
                            }
                        }

                        // Tertiary digest slot markers
                        val markerWidth = 4.dp.toPx()
                        val markerRadius = CornerRadius(markerWidth / 2f, markerWidth / 2f)
                        for (d in digestSchedules) {
                            val minute = (d.slotMinute ?: d.startMinute).coerceIn(0, 1440)
                            val x = ((minute / 1440f) * size.width - markerWidth / 2f)
                                .coerceIn(0f, (size.width - markerWidth).coerceAtLeast(0f))
                            drawRoundRect(
                                color = digestMarkerColor,
                                topLeft = Offset(x, 2.dp.toPx()),
                                size = Size(markerWidth, (size.height - 4.dp.toPx()).coerceAtLeast(4f)),
                                cornerRadius = markerRadius,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        listOf("00", "06", "12", "18", "24").forEach { mark ->
                            Text(
                                text = mark,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Breakthrough policy selector chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Quiet Breakthrough",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = scheme.onSurface,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            "critical" to "Critical",
                            "failures" to "Failures",
                            "none" to "None",
                        ).forEach { (key, label) ->
                            val selected = normalizedBreakthrough == key
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    onSelectBreakthrough(key)
                                },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                    )
                                },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag("${NotificationControlPlaneTestTags.BREAKTHROUGH_CHIP_PREFIX}$key"),
                            )
                        }
                    }
                }
            }
        }

        // Hard DND switch item
        HyloSegmentedCardItem {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .toggleable(
                        value = dndHard,
                        role = Role.Switch,
                        onValueChange = { next ->
                            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                            onToggleHardDnd(next)
                        },
                    )
                    .testTag(NotificationControlPlaneTestTags.HARD_DND_SWITCH)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DoNotDisturbOn,
                    contentDescription = null,
                    tint = if (dndHard) scheme.error else scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Hard Do Not Disturb",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "Block every alert including critical breakthroughs",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = dndHard,
                    onCheckedChange = null,
                )
            }
        }
    }

    if (showEditorSheet && onEditQuietWindow != null) {
        QuietWindowEditorSheet(
            initialStartMinute = primaryQuiet?.startMinute ?: (22 * 60),
            initialEndMinute = primaryQuiet?.endMinute ?: (7 * 60),
            initialWeekdayMask = primaryQuiet?.weekdayMask ?: 0b1111111,
            initialEnabled = primaryQuiet?.enabled ?: true,
            onDismiss = { showEditorSheet = false },
            onSave = { edit ->
                showEditorSheet = false
                onEditQuietWindow(edit)
            },
        )
    }
}

@Composable
private fun QuietWindowEditorSheet(
    initialStartMinute: Int,
    initialEndMinute: Int,
    initialWeekdayMask: Int,
    initialEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (QuietWindowEdit) -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val scheme = MaterialTheme.colorScheme
    var startMinute by remember(initialStartMinute) { mutableIntStateOf(initialStartMinute) }
    var endMinute by remember(initialEndMinute) { mutableIntStateOf(initialEndMinute) }
    var weekdayMask by remember(initialWeekdayMask) { mutableIntStateOf(initialWeekdayMask) }
    var enabled by remember(initialEnabled) { mutableStateOf(initialEnabled) }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Quiet Hours Window",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = scheme.onSurface,
                )
                Text(
                    text = "${formatMinutes24h(startMinute)}–${formatMinutes24h(endMinute)} · ${formatWeekdayMask(weekdayMask)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                    color = scheme.onSurfaceVariant,
                )
            }

            HyloSegmentedCardGroup {
                HyloSegmentedCardItem {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .toggleable(
                                value = enabled,
                                role = Role.Switch,
                                onValueChange = { next ->
                                    haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                    enabled = next
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Enable quiet hours",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = scheme.onSurface,
                        )
                        Switch(checked = enabled, onCheckedChange = null)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Schedule Presets",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = scheme.onSurface,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuietWindowPresets.forEach { preset ->
                        val selected = startMinute == preset.startMinute && endMinute == preset.endMinute
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                startMinute = preset.startMinute
                                endMinute = preset.endMinute
                            },
                            label = {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = HyloMonoFontFamily),
                                )
                            },
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Active Days",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = scheme.onSurface,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WeekdayLabels.forEachIndexed { bitIndex, (shortLabel, fullDayName) ->
                        val bit = 1 shl bitIndex
                        val selected = (weekdayMask and bit) != 0
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                weekdayMask = weekdayMask xor bit
                            },
                            label = {
                                Text(
                                    text = shortLabel,
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                )
                            },
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .semantics { contentDescription = fullDayName },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel", style = MaterialTheme.typography.labelLargeEmphasized)
                }
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onSave(
                            QuietWindowEdit(
                                startMinute = startMinute,
                                endMinute = endMinute,
                                weekdayMask = weekdayMask,
                                enabled = enabled,
                            ),
                        )
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Save Window", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
fun DigestWindowsCard(
    schedules: List<InboxScheduleEntity>,
    heldDigestCount: Int,
    nextDigestAtEpochSec: Double?,
    isBusy: Boolean,
    onDeliverNow: () -> Unit,
    onToggleSchedule: (scheduleId: Int, enabled: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    zoneId: ZoneId = ZoneId.systemDefault(),
) {
    val haptics = rememberHyloHaptics()
    val scheme = MaterialTheme.colorScheme
    val digestSchedules = remember(schedules) {
        schedules.filter { it.kind == InboxScheduleEntity.KIND_DIGEST }
    }
    val nowEpochSec = System.currentTimeMillis() / 1000.0

    HyloSegmentedCardGroup(modifier = modifier) {
        HyloSegmentedCardItem {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HyloCategoryIconBadge(
                        categoryKey = "digest",
                        icon = Icons.Rounded.Schedule,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Digest Windows",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = scheme.onSurface,
                        )
                        val queueText = buildString {
                            append(
                                if (heldDigestCount == 1) {
                                    "1 item held"
                                } else {
                                    "$heldDigestCount items held"
                                },
                            )
                            if (nextDigestAtEpochSec != null && nextDigestAtEpochSec > 0.0) {
                                append(" · Next ")
                                append(formatEpochShort(nextDigestAtEpochSec, nowEpochSec, zoneId))
                            }
                        }
                        Text(
                            text = queueText,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }

                if (digestSchedules.isEmpty()) {
                    Text(
                        text = "No scheduled digest windows configured yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }

                FilledTonalButton(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onDeliverNow()
                    },
                    enabled = !isBusy,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(NotificationControlPlaneTestTags.DELIVER_DIGEST_NOW),
                ) {
                    Text(
                        text = if (isBusy) "Delivering Digest…" else "Deliver Digest Now",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }
        }

        digestSchedules.forEach { schedule ->
            HyloSegmentedCardItem {
                val slotMin = schedule.slotMinute ?: schedule.startMinute
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .toggleable(
                            value = schedule.enabled,
                            role = Role.Switch,
                            onValueChange = { next ->
                                haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                                onToggleSchedule(schedule.scheduleId, next)
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = schedule.label.ifBlank { "Digest ${formatMinutes24h(slotMin)}" },
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${formatMinutes24h(slotMin)} · ${formatWeekdayMask(schedule.weekdayMask)} · ${schedule.timezone}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Switch(
                        checked = schedule.enabled,
                        onCheckedChange = null,
                    )
                }
            }
        }
    }
}

@Composable
fun DeliveryAuditLogCard(
    events: List<InboxNotificationEventEntity>,
    modifier: Modifier = Modifier,
    maxVisibleEvents: Int = 25,
    zoneId: ZoneId = ZoneId.systemDefault(),
) {
    val scheme = MaterialTheme.colorScheme
    val visibleEvents = remember(events, maxVisibleEvents) {
        events.take(maxVisibleEvents.coerceAtLeast(1))
    }
    val nowEpochSec = System.currentTimeMillis() / 1000.0

    HyloSegmentedCardGroup(
        modifier = modifier.testTag(NotificationControlPlaneTestTags.AUDIT_LOG_SECTION),
    ) {
        HyloSegmentedCardItem {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HyloCategoryIconBadge(
                    categoryKey = "history",
                    icon = Icons.Rounded.History,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Delivery Audit Log",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "Why recent routine and inbox alerts fired or were held",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (visibleEvents.isEmpty()) {
            HyloSegmentedCardItem {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No notification decisions recorded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            visibleEvents.forEach { event ->
                HyloSegmentedCardItem {
                    val badge = decisionBadgeSpec(event.decision)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = HyloShapeTokens.Full,
                                color = badge.containerColor,
                                contentColor = badge.contentColor,
                            ) {
                                Text(
                                    text = badge.label,
                                    style = MaterialTheme.typography.labelSmallEmphasized,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                            Text(
                                text = event.title.ifBlank { event.jobLabel.ifBlank { "Notification event" } },
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (event.reason.isNotBlank()) {
                            Text(
                                text = event.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        val metaLine = buildString {
                            if (event.channel.isNotBlank()) {
                                append(event.channel)
                            }
                            if (event.createdAtEpochSec > 0.0) {
                                if (isNotEmpty()) append(" · ")
                                append(formatEpochShort(event.createdAtEpochSec, nowEpochSec, zoneId))
                            }
                        }
                        if (metaLine.isNotEmpty()) {
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InboxConnectionAndPushCard(
    server: InboxServerEntity?,
    isFossFlavor: Boolean,
    installedDistributors: List<String>,
    activeDistributor: String?,
    pushRegistered: Boolean,
    onPairServer: () -> Unit,
    onUnpairServer: () -> Unit,
    onSelectDistributor: (String) -> Unit,
    onDisablePush: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHyloHaptics()
    val scheme = MaterialTheme.colorScheme

    HyloSegmentedCardGroup(
        modifier = modifier.testTag(NotificationControlPlaneTestTags.UNIFIED_PUSH_CARD),
    ) {
        HyloSegmentedCardItem {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HyloCategoryIconBadge(
                        categoryKey = if (server != null) "general" else "updates",
                        icon = if (server != null) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = if (server != null) "Hermes Inbox Connected" else "Hermes Inbox",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = if (server != null) {
                                server.serverUrl
                            } else {
                                "Using built-in Hermes Agent inbox. Optionally pair a self-hosted Hermes Inbox server for cross-device digests, quiet hours & encrypted push."
                            },
                            style = if (server != null) {
                                MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily)
                            } else {
                                MaterialTheme.typography.bodySmall
                            },
                            color = scheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (server == null) {
                    Button(
                        onClick = {
                            haptics(HyloHapticEvent.CONFIRM)
                            onPairServer()
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(NotificationControlPlaneTestTags.PAIR_INBOX_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AllInbox,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Pair Hermes Inbox", style = MaterialTheme.typography.labelLargeEmphasized)
                    }

                    if (isFossFlavor) {
                        HorizontalDivider(color = scheme.outlineVariant)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "UnifiedPush Distributor",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = scheme.onSurface,
                            )
                            if (installedDistributors.isEmpty()) {
                                Text(
                                    text = "No UnifiedPush distributor installed. Install ntfy for Doze-safe encrypted push (background sync stays active).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            } else {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    installedDistributors.forEach { pkg ->
                                        val isSelected = pkg == activeDistributor
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = {
                                                haptics(HyloHapticEvent.TICK)
                                                onSelectDistributor(pkg)
                                            },
                                            label = {
                                                Text(
                                                    text = pkg,
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontFamily = HyloMonoFontFamily,
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            },
                                            leadingIcon = if (isSelected) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            } else {
                                                null
                                            },
                                            shape = HyloShapeTokens.Full,
                                            modifier = Modifier.defaultMinSize(
                                                minWidth = HyloMotion.MinimumTouchTarget,
                                                minHeight = HyloMotion.MinimumTouchTarget,
                                            ),
                                        )
                                    }
                                }
                            }
                            if (pushRegistered) {
                                OutlinedButton(
                                    onClick = {
                                        haptics(HyloHapticEvent.TICK)
                                        onDisablePush()
                                    },
                                    shape = HyloShapeTokens.Full,
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                    Text("Disable Push", style = MaterialTheme.typography.labelLargeEmphasized)
                                }
                            }
                        }
                    }
                } else {
                    val statusMeta = buildString {
                        if (server.deviceName.isNotBlank()) {
                            append(server.deviceName)
                            append(" · ")
                        }
                        append("crypto: ${server.pushCryptoMode}")
                        if (isFossFlavor) {
                            append(" · push: ${if (pushRegistered) "registered" else "standby"}")
                        }
                    }
                    Text(
                        text = statusMeta,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = scheme.onSurfaceVariant,
                    )

                    if (!server.lastSyncError.isNullOrBlank()) {
                        Text(
                            text = "Last sync warning: ${server.lastSyncError}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.error,
                        )
                    }

                    if (isFossFlavor) {
                        HorizontalDivider(color = scheme.outlineVariant)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "UnifiedPush Distributor",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = scheme.onSurface,
                            )
                            if (installedDistributors.isEmpty()) {
                                Text(
                                    text = "No UnifiedPush distributor installed. Install ntfy for Doze-safe encrypted push (background sync stays active).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            } else {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    installedDistributors.forEach { pkg ->
                                        val isSelected = pkg == activeDistributor
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = {
                                                haptics(HyloHapticEvent.TICK)
                                                onSelectDistributor(pkg)
                                            },
                                            label = {
                                                Text(
                                                    text = pkg,
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontFamily = HyloMonoFontFamily,
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            },
                                            leadingIcon = if (isSelected) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            } else {
                                                null
                                            },
                                            shape = HyloShapeTokens.Full,
                                            modifier = Modifier.defaultMinSize(
                                                minWidth = HyloMotion.MinimumTouchTarget,
                                                minHeight = HyloMotion.MinimumTouchTarget,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    var showUnpairConfirmDialog by rememberSaveable { mutableStateOf(false) }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (isFossFlavor && pushRegistered) {
                            OutlinedButton(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    onDisablePush()
                                },
                                shape = HyloShapeTokens.Full,
                                modifier = Modifier.defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                ),
                            ) {
                                Text("Disable Push", style = MaterialTheme.typography.labelLargeEmphasized)
                            }
                        }
                        TextButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                showUnpairConfirmDialog = true
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = scheme.error),
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(NotificationControlPlaneTestTags.UNPAIR_INBOX_BUTTON),
                        ) {
                            Text("Unpair Inbox", style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }

                    if (showUnpairConfirmDialog) {
                        AlertDialog(
                            onDismissRequest = { showUnpairConfirmDialog = false },
                            modifier = Modifier.testTag(NotificationControlPlaneTestTags.UNPAIR_CONFIRM_DIALOG),
                            title = {
                                Text(
                                    text = "Unpair Hermes Inbox?",
                                    style = MaterialTheme.typography.titleLargeEmphasized,
                                )
                            },
                            text = {
                                Text(
                                    text = "Unpairing removes the server link to ${server.serverUrl} and unregisters push delivery on this device. You can pair again at any time.",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        haptics(HyloHapticEvent.REJECT)
                                        showUnpairConfirmDialog = false
                                        onUnpairServer()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = scheme.error,
                                        contentColor = scheme.onError,
                                    ),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(NotificationControlPlaneTestTags.UNPAIR_CONFIRM_BUTTON),
                                ) {
                                    Text("Unpair", style = MaterialTheme.typography.labelLargeEmphasized)
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { showUnpairConfirmDialog = false },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag(NotificationControlPlaneTestTags.UNPAIR_CANCEL_BUTTON),
                                ) {
                                    Text("Cancel", style = MaterialTheme.typography.labelLargeEmphasized)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private data class DecisionBadgeSpec(
    val label: String,
    val containerColor: Color,
    val contentColor: Color,
)

@Composable
private fun decisionBadgeSpec(decision: String): DecisionBadgeSpec {
    val scheme = MaterialTheme.colorScheme
    return when (decision.trim().lowercase(Locale.US)) {
        InboxNotificationEventEntity.DECISION_PUSHED -> DecisionBadgeSpec(
            label = "Pushed",
            containerColor = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
        )
        InboxNotificationEventEntity.DECISION_HELD_DIGEST -> DecisionBadgeSpec(
            label = "Digest",
            containerColor = scheme.tertiaryContainer,
            contentColor = scheme.onTertiaryContainer,
        )
        InboxNotificationEventEntity.DECISION_HELD_QUIET -> DecisionBadgeSpec(
            label = "Quiet",
            containerColor = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer,
        )
        InboxNotificationEventEntity.DECISION_MUTED_JOB,
        InboxNotificationEventEntity.DECISION_MUTED_GLOBAL,
        -> DecisionBadgeSpec(
            label = "Muted",
            containerColor = scheme.surfaceContainerHighest,
            contentColor = scheme.onSurfaceVariant,
        )
        InboxNotificationEventEntity.DECISION_DEDUP_STREAK,
        InboxNotificationEventEntity.DECISION_RATE_LIMITED,
        -> DecisionBadgeSpec(
            label = "Dedup",
            containerColor = scheme.errorContainer,
            contentColor = scheme.onErrorContainer,
        )
        InboxNotificationEventEntity.DECISION_SUPPRESSED_NOISE -> DecisionBadgeSpec(
            label = "Noise",
            containerColor = scheme.surfaceContainerHighest,
            contentColor = scheme.onSurfaceVariant,
        )
        else -> DecisionBadgeSpec(
            label = decision.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.US) }.ifBlank { "Event" },
            containerColor = scheme.surfaceContainerHighest,
            contentColor = scheme.onSurfaceVariant,
        )
    }
}

internal fun formatMinutes24h(minuteOfDay: Int): String {
    val safe = Math.floorMod(minuteOfDay, 24 * 60)
    val hour = safe / 60
    val minute = safe % 60
    return String.format(Locale.US, "%02d:%02d", hour, minute)
}

internal fun formatWeekdayMask(mask: Int): String {
    val normalized = mask and 0b1111111
    return when (normalized) {
        0 -> "No days"
        0b1111111 -> "Daily"
        0b0011111 -> "Weekdays"
        0b1100000 -> "Weekends"
        else -> {
            val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
            names.filterIndexed { index, _ -> (normalized and (1 shl index)) != 0 }
                .joinToString(" ")
        }
    }
}

internal fun formatEpochShort(
    epochSec: Double,
    nowEpochSec: Double,
    zoneId: ZoneId,
): String {
    if (epochSec <= 0.0) return ""
    val target = Instant.ofEpochMilli((epochSec * 1000.0).toLong()).atZone(zoneId)
    val today: LocalDate = Instant.ofEpochMilli((nowEpochSec * 1000.0).toLong()).atZone(zoneId).toLocalDate()
    return if (target.toLocalDate() == today) {
        SameDayTimeFormatter.format(target)
    } else {
        DateTimeShortFormatter.format(target)
    }
}
