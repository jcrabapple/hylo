@file:OptIn(ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.routines

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import java.util.Locale

enum class CronVisualMode(val label: String) {
    INTERVAL("Interval"),
    DAILY("Daily"),
    WEEKLY("Weekly"),
}

enum class CronIntervalUnit(val suffix: String, val label: String) {
    MINUTES("m", "min"),
    HOURS("h", "hr"),
}

data class VisualCronDraft(
    val mode: CronVisualMode,
    val intervalAmount: Int = 30,
    val intervalUnit: CronIntervalUnit = CronIntervalUnit.MINUTES,
    val hour: Int = 9,
    val minute: Int = 0,
    val weekdays: Set<Int> = setOf(1, 2, 3, 4, 5),
)

private val WEEKDAY_LABELS: List<Pair<Int, String>> = listOf(
    0 to "Sun",
    1 to "Mon",
    2 to "Tue",
    3 to "Wed",
    4 to "Thu",
    5 to "Fri",
    6 to "Sat",
)

private val WEEKDAY_FULL: Map<Int, String> = WEEKDAY_LABELS.toMap()

private val INTERVAL_RE = Regex("""^every\s+(\d+)\s*([mh])$""", RegexOption.IGNORE_CASE)
private val CRON_FIVE_PART_RE = Regex("""^(\d{1,2})\s+(\d{1,2})\s+\*\s+\*\s+([0-7,\-]+|\*)$""")

internal fun buildVisualCronExpression(draft: VisualCronDraft): String = when (draft.mode) {
    CronVisualMode.INTERVAL -> {
        val safeAmount = draft.intervalAmount.coerceAtLeast(1)
        "every $safeAmount${draft.intervalUnit.suffix}"
    }
    CronVisualMode.DAILY -> {
        val m = draft.minute.coerceIn(0, 59)
        val h = draft.hour.coerceIn(0, 23)
        "$m $h * * *"
    }
    CronVisualMode.WEEKLY -> {
        val m = draft.minute.coerceIn(0, 59)
        val h = draft.hour.coerceIn(0, 23)
        val daysSpec = formatCronWeekdays(draft.weekdays)
        "$m $h * * $daysSpec"
    }
}

private fun formatCronWeekdays(days: Set<Int>): String {
    val clean = days.mapNotNull { d -> if (d == 7) 0 else d.takeIf { it in 0..6 } }.toSortedSet()
    if (clean.isEmpty()) return "1-5"
    if (clean == setOf(0, 1, 2, 3, 4, 5, 6)) return "*"
    if (clean == setOf(1, 2, 3, 4, 5)) return "1-5"
    if (clean == setOf(0, 6)) return "0,6"
    return clean.joinToString(",")
}

internal fun parseCronToVisual(expr: String): VisualCronDraft? {
    val trimmed = expr.trim()
    if (trimmed.isEmpty()) return null

    INTERVAL_RE.matchEntire(trimmed)?.let { match ->
        val amount = match.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val unit = if (match.groupValues[2].equals("h", ignoreCase = true)) {
            CronIntervalUnit.HOURS
        } else {
            CronIntervalUnit.MINUTES
        }
        return VisualCronDraft(
            mode = CronVisualMode.INTERVAL,
            intervalAmount = amount,
            intervalUnit = unit,
        )
    }

    CRON_FIVE_PART_RE.matchEntire(trimmed)?.let { match ->
        val minute = match.groupValues[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        val hour = match.groupValues[2].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val dowToken = match.groupValues[3]
        if (dowToken == "*") {
            return VisualCronDraft(
                mode = CronVisualMode.DAILY,
                hour = hour,
                minute = minute,
            )
        }
        val parsedDays = parseDowToken(dowToken) ?: return null
        if (parsedDays.isEmpty()) return null
        return if (parsedDays == setOf(0, 1, 2, 3, 4, 5, 6)) {
            VisualCronDraft(
                mode = CronVisualMode.DAILY,
                hour = hour,
                minute = minute,
            )
        } else {
            VisualCronDraft(
                mode = CronVisualMode.WEEKLY,
                hour = hour,
                minute = minute,
                weekdays = parsedDays,
            )
        }
    }
    return null
}

private fun parseDowToken(token: String): Set<Int>? {
    val result = linkedSetOf<Int>()
    for (part in token.split(',')) {
        val seg = part.trim()
        if (seg.isEmpty()) return null
        if ('-' in seg) {
            val bounds = seg.split('-')
            if (bounds.size != 2) return null
            val start = bounds[0].toIntOrNull()?.let { if (it == 7) 0 else it } ?: return null
            val end = bounds[1].toIntOrNull()?.let { if (it == 7) 0 else it } ?: return null
            if (start !in 0..6 || end !in 0..6 || start > end) return null
            for (d in start..end) result.add(d)
        } else {
            val day = seg.toIntOrNull()?.let { if (it == 7) 0 else it } ?: return null
            if (day !in 0..6) return null
            result.add(day)
        }
    }
    return result
}

internal fun describeScheduleHuman(expr: String): String {
    val trimmed = expr.trim()
    if (trimmed.isEmpty()) return "No schedule set"
    val parsed = parseCronToVisual(trimmed) ?: return "Custom cron: $trimmed"
    return when (parsed.mode) {
        CronVisualMode.INTERVAL -> {
            val unitLabel = when (parsed.intervalUnit) {
                CronIntervalUnit.MINUTES -> if (parsed.intervalAmount == 1) "minute" else "minutes"
                CronIntervalUnit.HOURS -> if (parsed.intervalAmount == 1) "hour" else "hours"
            }
            "Every ${parsed.intervalAmount} $unitLabel"
        }
        CronVisualMode.DAILY -> {
            "Daily at ${formatHourMinute(parsed.hour, parsed.minute)}"
        }
        CronVisualMode.WEEKLY -> {
            val timeStr = formatHourMinute(parsed.hour, parsed.minute)
            val days = parsed.weekdays.toSortedSet()
            val dayLabel = when {
                days == setOf(1, 2, 3, 4, 5) -> "Mon–Fri"
                days == setOf(0, 6) -> "Sat & Sun"
                else -> days.mapNotNull { WEEKDAY_FULL[it] }.joinToString(", ")
            }
            "$dayLabel at $timeStr"
        }
    }
}

private fun formatHourMinute(hour: Int, minute: Int): String =
    String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

@Composable
internal fun CronScheduleVisualBuilder(
    draft: VisualCronDraft,
    expression: String,
    onDraftChanged: (VisualCronDraft) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CronVisualMode.entries.forEach { mode ->
                FilterChip(
                    selected = draft.mode == mode,
                    onClick = { onDraftChanged(draft.copy(mode = mode)) },
                    label = { Text(mode.label, maxLines = 1, softWrap = false) },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                )
            }
        }

        when (draft.mode) {
            CronVisualMode.INTERVAL -> {
                val presets = listOf(
                    15 to CronIntervalUnit.MINUTES,
                    30 to CronIntervalUnit.MINUTES,
                    1 to CronIntervalUnit.HOURS,
                    2 to CronIntervalUnit.HOURS,
                    6 to CronIntervalUnit.HOURS,
                    12 to CronIntervalUnit.HOURS,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    presets.forEach { (amount, unit) ->
                        val selected = draft.intervalAmount == amount && draft.intervalUnit == unit
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onDraftChanged(
                                    draft.copy(intervalAmount = amount, intervalUnit = unit),
                                )
                            },
                            label = { Text("$amount${unit.suffix}", maxLines = 1, softWrap = false) },
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        )
                    }
                }
            }

            CronVisualMode.DAILY,
            CronVisualMode.WEEKLY,
            -> {
                if (draft.mode == CronVisualMode.WEEKLY) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        WEEKDAY_LABELS.forEach { (dayIdx, dayLabel) ->
                            val selected = dayIdx in draft.weekdays
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val next = if (selected) {
                                        (draft.weekdays - dayIdx).ifEmpty { setOf(dayIdx) }
                                    } else {
                                        draft.weekdays + dayIdx
                                    }
                                    onDraftChanged(draft.copy(weekdays = next))
                                },
                                label = { Text(dayLabel, maxLines = 1, softWrap = false) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag("cron_weekday_chip_$dayIdx"),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(8 to 0, 9 to 0, 12 to 0, 18 to 0, 21 to 0).forEach { (h, m) ->
                        FilterChip(
                            selected = draft.hour == h && draft.minute == m,
                            onClick = { onDraftChanged(draft.copy(hour = h, minute = m)) },
                            label = {
                                Text(
                                    text = formatHourMinute(h, m),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val timeAdjustments = listOf(
                        "-1h" to { d: VisualCronDraft -> d.copy(hour = (d.hour + 23) % 24) },
                        "+1h" to { d: VisualCronDraft -> d.copy(hour = (d.hour + 1) % 24) },
                        "-15m" to { d: VisualCronDraft ->
                            val total = ((d.hour * 60 + d.minute) - 15 + 1440) % 1440
                            d.copy(hour = total / 60, minute = total % 60)
                        },
                        "+15m" to { d: VisualCronDraft ->
                            val total = ((d.hour * 60 + d.minute) + 15) % 1440
                            d.copy(hour = total / 60, minute = total % 60)
                        },
                    )
                    timeAdjustments.forEach { (label, transform) ->
                        OutlinedButton(
                            onClick = { onDraftChanged(transform(draft)) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Text(label, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        Surface(
            shape = HyloShapeTokens.Medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("cron_schedule_human_preview"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = describeScheduleHuman(expression),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = expression.trim(),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
