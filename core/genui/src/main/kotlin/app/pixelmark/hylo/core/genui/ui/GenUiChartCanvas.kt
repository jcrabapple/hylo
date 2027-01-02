package app.pixelmark.hylo.core.genui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.getValue
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.genui.model.ChartKind
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.GenUiNumberFormatter
import app.pixelmark.hylo.core.genui.theme.GenUiColorPalette
import app.pixelmark.hylo.core.genui.theme.rememberGenUiColorPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Native Compose `Canvas` renderer for all 12 `hermes-genui` chart kinds (`line`, `bar`, `hbar`,
 * `area`, `stacked`, `combo`, `pie`, `donut`, `scatter`, `waterfall`, `histogram`, `range`) with
 * Agent-derived HCT colors, `JetBrains Mono` `10.sp` axis scale labels, `FlowRow` legend, and
 * interactive tap readout tooltip (`W2-D7`, `docs/creative/DIRECTION-wave2-chat.md` §4.B & §4.C).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenUiChartBlockView(
    chart: GenUiBlock.Chart,
    isExpanded: Boolean,
    modifier: Modifier = Modifier,
    palette: GenUiColorPalette = rememberGenUiColorPalette(),
) {
    var selectedIndex by remember(chart.path, chart.kind, chart.xLabels.size) { mutableIntStateOf(-1) }
    val chartHeight = if (isExpanded) 260.dp else 180.dp
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)

    val readoutSummary = remember(chart, selectedIndex) {
        buildChartReadoutText(chart, selectedIndex)
    }
    val yExtent = remember(chart) { computeChartNumericExtent(chart) }
    val chartProjection = remember(chart) { buildChartDrawProjection(chart) }
    val strokePath = remember { Path() }
    val fillPath = remember { Path() }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!chart.title.isNullOrBlank() || !chart.unit.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = chart.title ?: "Chart",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (!chart.unit.isNullOrBlank()) {
                        Text(
                            text = chart.unit,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (readoutSummary != null) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag("genui_chart_tooltip_${chart.path}"),
                ) {
                    Text(
                        text = readoutSummary,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (chart.kind != ChartKind.PIE && chart.kind != ChartKind.DONUT && yExtent != null) {
                    Column(
                        modifier = Modifier
                            .height(chartHeight)
                            .widthIn(max = 84.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End,
                    ) {
                        val axisLabelStyle = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = HyloMonoFontFamily,
                            fontFeatureSettings = "tnum",
                        )
                        Text(
                            text = GenUiNumberFormatter.formatNumber(yExtent.second),
                            style = axisLabelStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = GenUiNumberFormatter.formatNumber((yExtent.first * 0.5) + (yExtent.second * 0.5)),
                            style = axisLabelStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = GenUiNumberFormatter.formatNumber(yExtent.first),
                            style = axisLabelStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(chartHeight)
                        .pointerInput(chart, yExtent) {
                            detectTapGestures { tapOffset ->
                                val hit = resolveTappedBucket(
                                    chart = chart,
                                    tapOffset = tapOffset,
                                    canvasSize = size,
                                    extent = yExtent ?: (0.0 to 1.0),
                                    horizontalPadPx = 6.dp.toPx(),
                                    verticalPadPx = 4.dp.toPx(),
                                )
                                selectedIndex = if (hit == selectedIndex) -1 else hit
                            }
                        }
                        .testTag("genui_chart_canvas_${chart.path}")
                        .semantics {
                            val seriesNames = chart.series.joinToString(", ") { it.name }
                            val rangeText = yExtent?.let {
                                "range ${GenUiNumberFormatter.formatNumber(it.first)} to ${GenUiNumberFormatter.formatNumber(it.second)}"
                            }
                            val latestVal = chart.series.firstOrNull()?.data?.lastOrNull()?.let {
                                val label = chart.xLabels.lastOrNull()
                                if (label != null) "latest $label ${GenUiNumberFormatter.formatNumber(it)}"
                                else "latest ${GenUiNumberFormatter.formatNumber(it)}"
                            }
                            val unitSuffix = chart.unit?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                            this.contentDescription = listOfNotNull(
                                "${chart.title ?: "Chart"}$unitSuffix, ${chart.kind.name.lowercase()} chart",
                                seriesNames.takeIf { it.isNotBlank() }?.let { "series: $it" },
                                rangeText,
                                latestVal,
                            ).joinToString(". ")

                            val maxBucketCount = maxOf(
                                chart.xLabels.size,
                                chart.series.maxOfOrNull { it.data.size } ?: 0,
                            )
                            if (selectedIndex in 0 until maxBucketCount && !readoutSummary.isNullOrBlank()) {
                                this.stateDescription = readoutSummary
                            }
                            if (maxBucketCount > 0) {
                                this.customActions = buildList {
                                    add(
                                        CustomAccessibilityAction(label = "Next data point") {
                                            if (selectedIndex < maxBucketCount - 1) {
                                                selectedIndex = if (selectedIndex < 0) 0 else selectedIndex + 1
                                                true
                                            } else {
                                                false
                                            }
                                        },
                                    )
                                    add(
                                        CustomAccessibilityAction(label = "Previous data point") {
                                            if (selectedIndex > 0) {
                                                selectedIndex -= 1
                                                true
                                            } else if (selectedIndex < 0) {
                                                selectedIndex = maxBucketCount - 1
                                                true
                                            } else {
                                                false
                                            }
                                        },
                                    )
                                    if (selectedIndex >= 0) {
                                        add(
                                            CustomAccessibilityAction(label = "Clear selection") {
                                                selectedIndex = -1
                                                true
                                            },
                                        )
                                    }
                                }
                            }
                        },
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawChartByKind(
                            chart = chart,
                            palette = palette,
                            gridColor = gridColor,
                            extent = yExtent ?: (0.0 to 1.0),
                            selectedIndex = selectedIndex,
                            projection = chartProjection,
                            strokePath = strokePath,
                            fillPath = fillPath,
                        )
                    }
                }
            }

            if (chart.xLabels.isNotEmpty() && chart.kind != ChartKind.PIE && chart.kind != ChartKind.DONUT) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val firstLabel = chart.xLabels.first()
                    val midLabel = chart.xLabels[chart.xLabels.size / 2]
                    val lastLabel = chart.xLabels.last()
                    val xAxisLabelStyle = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                        fontFeatureSettings = "tnum",
                    )
                    Text(
                        text = firstLabel,
                        style = xAxisLabelStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (chart.xLabels.size > 2) {
                        Text(
                            text = midLabel,
                            style = xAxisLabelStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (chart.xLabels.size > 1) {
                        Text(
                            text = lastLabel,
                            style = xAxisLabelStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            val legendItems = remember(chart, palette) {
                buildLegendItems(chart, palette)
            }
            if (legendItems.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val isPieOrDonut = chart.kind == ChartKind.PIE || chart.kind == ChartKind.DONUT
                    legendItems.forEach { entry ->
                        val itemModifier = if (isPieOrDonut) {
                            Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .clip(HyloShapeTokens.ExtraSmall)
                                .clickable(role = Role.Button) {
                                    selectedIndex = if (selectedIndex == entry.dataIndex) -1 else entry.dataIndex
                                }
                                .semantics { selected = selectedIndex == entry.dataIndex }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        } else {
                            Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = itemModifier,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(entry.color),
                            )
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (!chart.caveat.isNullOrBlank()) {
                Text(
                    text = chart.caveat,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val GRID_LINE_FRACTIONS = floatArrayOf(0f, 0.5f, 1f)

internal data class ChartDrawProjection(
    val waterfallBars: List<WaterfallBarSpec> = emptyList(),
    val scatterMinX: Double = 0.0,
    val scatterMaxX: Double = 1.0,
    val pieMaxVal: Double = 0.0,
    val pieScaledTotal: Double = 0.0,
)

internal fun safeAddFinite(a: Double, b: Double): Double {
    if (!a.isFinite() || !b.isFinite()) return 0.0
    if (a > 0.0 && b > Double.MAX_VALUE - a) return Double.MAX_VALUE
    if (a < 0.0 && b < -Double.MAX_VALUE - a) return -Double.MAX_VALUE
    return a + b
}

internal fun safeNormalize(value: Double, minV: Double, maxV: Double): Double {
    if (!value.isFinite() || !minV.isFinite() || !maxV.isFinite()) return 0.5
    val halfMin = minV * 0.5
    val halfMax = maxV * 0.5
    val halfSpan = halfMax - halfMin
    if (!halfSpan.isFinite() || abs(halfSpan) <= 1e-12) return 0.5
    val clamped = value.coerceIn(minV, maxV)
    val norm = ((clamped * 0.5) - halfMin) / halfSpan
    return if (norm.isFinite()) norm.coerceIn(0.0, 1.0) else 0.5
}

internal fun buildChartDrawProjection(chart: GenUiBlock.Chart): ChartDrawProjection {
    return when (chart.kind) {
        ChartKind.WATERFALL -> ChartDrawProjection(
            waterfallBars = computeWaterfallBars(chart.series.firstOrNull()?.waterfallPoints.orEmpty()),
        )
        ChartKind.SCATTER -> {
            var minX = Double.POSITIVE_INFINITY
            var maxX = Double.NEGATIVE_INFINITY
            for (s in chart.series) {
                for (pt in s.scatterPoints) {
                    if (pt.x.isFinite()) {
                        if (pt.x < minX) minX = pt.x
                        if (pt.x > maxX) maxX = pt.x
                    }
                }
            }
            if (!minX.isFinite() || !maxX.isFinite()) {
                ChartDrawProjection(scatterMinX = 0.0, scatterMaxX = 1.0)
            } else {
                val halfSpan = (maxX * 0.5) - (minX * 0.5)
                if (abs(halfSpan) < 0.5e-9) {
                    if (minX > -Double.MAX_VALUE + 1.0) minX -= 1.0
                    if (maxX < Double.MAX_VALUE - 1.0) maxX += 1.0
                }
                ChartDrawProjection(scatterMinX = minX, scatterMaxX = maxX)
            }
        }
        ChartKind.PIE, ChartKind.DONUT -> {
            val values = chart.series.firstOrNull()?.data.orEmpty()
            var maxVal = 0.0
            for (v in values) {
                if (v != null && v.isFinite() && v > maxVal) maxVal = v
            }
            if (maxVal <= 0.0) {
                ChartDrawProjection()
            } else {
                var scaledTotal = 0.0
                for (v in values) {
                    if (v != null && v.isFinite() && v > 0.0) {
                        scaledTotal += v / maxVal
                    }
                }
                ChartDrawProjection(pieMaxVal = maxVal, pieScaledTotal = scaledTotal)
            }
        }
        else -> ChartDrawProjection()
    }
}

internal data class ChartLegendEntry(
    val label: String,
    val color: Color,
    val dataIndex: Int,
)

internal data class WaterfallBarSpec(
    val start: Double,
    val end: Double,
    val displayValue: Double?,
    val isPositive: Boolean,
    val isTotal: Boolean,
)

internal fun computeWaterfallBars(
    pts: List<app.pixelmark.hylo.core.genui.model.WaterfallPointSpec>,
): List<WaterfallBarSpec> {
    var running = 0.0
    var moved = false
    return pts.map { pt ->
        if (pt.isTotal) {
            if (!moved && pt.value != null) {
                running = pt.value
            }
            val totalVal = running
            WaterfallBarSpec(
                start = 0.0,
                end = totalVal,
                displayValue = totalVal,
                isPositive = totalVal >= 0.0,
                isTotal = true,
            )
        } else if (pt.value != null) {
            val before = running
            running = safeAddFinite(running, pt.value)
            moved = true
            WaterfallBarSpec(
                start = before,
                end = running,
                displayValue = pt.value,
                isPositive = pt.value >= 0.0,
                isTotal = false,
            )
        } else {
            WaterfallBarSpec(
                start = running,
                end = running,
                displayValue = null,
                isPositive = true,
                isTotal = false,
            )
        }
    }
}

internal fun buildLegendItems(
    chart: GenUiBlock.Chart,
    palette: GenUiColorPalette,
): List<ChartLegendEntry> {
    if (chart.kind == ChartKind.PIE || chart.kind == ChartKind.DONUT) {
        val values = chart.series.firstOrNull()?.data.orEmpty()
        val maxVal = values.filterNotNull().filter { it.isFinite() && it > 0.0 }.maxOrNull() ?: return emptyList()
        val scaledTotal = values.filterNotNull().filter { it.isFinite() && it > 0.0 }.sumOf { it / maxVal }.takeIf { it > 0.0 }
            ?: return emptyList()
        return chart.xLabels.mapIndexedNotNull { i, label ->
            val v = values.getOrNull(i)?.takeIf { it.isFinite() && it > 0.0 } ?: return@mapIndexedNotNull null
            val pct = (((v / maxVal) / scaledTotal) * 100.0).toInt()
            ChartLegendEntry(
                label = "$label ($pct%)",
                color = palette.seriesColor(i),
                dataIndex = i,
            )
        }
    }
    if (chart.kind == ChartKind.WATERFALL) {
        return listOf(
            ChartLegendEntry("Increase", palette.good, 0),
            ChartLegendEntry("Decrease", palette.bad, 1),
            ChartLegendEntry("Total", palette.seriesColor(0), 2),
        )
    }
    return chart.series.mapIndexed { idx, s ->
        ChartLegendEntry(
            label = s.name,
            color = palette.seriesColor(idx),
            dataIndex = idx,
        )
    }
}

internal fun computeChartNumericExtent(chart: GenUiBlock.Chart): Pair<Double, Double>? {
    val values = mutableListOf<Double>()
    when (chart.kind) {
        ChartKind.PIE, ChartKind.DONUT -> return null
        ChartKind.STACKED -> {
            for (xIdx in chart.xLabels.indices) {
                var posSum = 0.0
                var negSum = 0.0
                for (s in chart.series) {
                    val v = s.data.getOrNull(xIdx)?.takeIf { it.isFinite() } ?: continue
                    if (v >= 0.0) posSum = safeAddFinite(posSum, v) else negSum = safeAddFinite(negSum, v)
                }
                values += posSum
                values += negSum
            }
            values += 0.0
        }
        ChartKind.SCATTER -> {
            chart.series.forEach { s ->
                s.scatterPoints.mapNotNull { it.y }.forEach(values::add)
            }
        }
        ChartKind.WATERFALL -> {
            values += 0.0
            val pts = chart.series.firstOrNull()?.waterfallPoints.orEmpty()
            computeWaterfallBars(pts).forEach { bar ->
                values += bar.start
                values += bar.end
            }
        }
        ChartKind.RANGE -> {
            val s = chart.series.firstOrNull()
            if (s != null) {
                s.low.filterNotNull().forEach(values::add)
                s.high.filterNotNull().forEach(values::add)
                s.now.filterNotNull().forEach(values::add)
            }
        }
        ChartKind.BAR, ChartKind.HBAR, ChartKind.HISTOGRAM, ChartKind.AREA, ChartKind.COMBO -> {
            values += 0.0
            chart.series.forEach { s -> s.data.filterNotNull().forEach(values::add) }
        }
        ChartKind.LINE -> {
            chart.series.forEach { s -> s.data.filterNotNull().forEach(values::add) }
        }
    }
    val finiteValues = values.filter { it.isFinite() }
    if (finiteValues.isEmpty()) return 0.0 to 1.0
    var minV = finiteValues.min()
    var maxV = finiteValues.max()
    val halfSpan = (maxV * 0.5) - (minV * 0.5)
    if (!halfSpan.isFinite() || abs(halfSpan) < 0.5e-9) {
        if (minV > -Double.MAX_VALUE + 1.0) minV -= 1.0
        if (maxV < Double.MAX_VALUE - 1.0) maxV += 1.0
    }
    return minV to maxV
}

internal fun resolveTappedBucket(
    chart: GenUiBlock.Chart,
    tapOffset: Offset,
    canvasSize: IntSize,
    extent: Pair<Double, Double> = computeChartNumericExtent(chart) ?: (0.0 to 1.0),
    horizontalPadPx: Float = 0f,
    verticalPadPx: Float = 0f,
): Int {
    if (canvasSize.width <= 0 || canvasSize.height <= 0) return -1
    val w = canvasSize.width.toFloat()
    val h = canvasSize.height.toFloat()
    when (chart.kind) {
        ChartKind.PIE, ChartKind.DONUT -> {
            val values = chart.series.firstOrNull()?.data.orEmpty()
            val maxVal = values.filterNotNull().filter { it.isFinite() && it > 0.0 }.maxOrNull() ?: return -1
            val scaledTotal = values.filterNotNull().filter { it.isFinite() && it > 0.0 }.sumOf { it / maxVal }
            if (scaledTotal <= 0.0) return -1
            val cx = w / 2f
            val cy = h / 2f
            val dx = tapOffset.x - cx
            val dy = tapOffset.y - cy
            val angleDeg = ((atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI) + 90.0 + 360.0) % 360.0
            var acc = 0.0
            for (i in chart.xLabels.indices) {
                val v = values.getOrNull(i)?.takeIf { it.isFinite() && it > 0.0 } ?: continue
                val sweep = ((v / maxVal) / scaledTotal) * 360.0
                if (angleDeg in acc..(acc + sweep)) return i
                acc += sweep
            }
            return -1
        }
        ChartKind.HBAR -> {
            val count = chart.xLabels.size
            if (count <= 0) return -1
            val bucket = ((tapOffset.y / h) * count).toInt()
            return bucket.coerceIn(0, count - 1)
        }
        ChartKind.WATERFALL -> {
            val count = chart.series.firstOrNull()?.waterfallPoints?.size ?: 0
            if (count <= 0) return -1
            val bucket = ((tapOffset.x / w) * count).toInt()
            return bucket.coerceIn(0, count - 1)
        }
        ChartKind.SCATTER -> {
            val pts = chart.series.flatMap { it.scatterPoints }
            if (pts.isEmpty()) return -1
            val projection = buildChartDrawProjection(chart)
            val minX = projection.scatterMinX
            val maxX = projection.scatterMaxX
            val (minV, maxV) = extent
            val usableW = (w - 2f * horizontalPadPx).coerceAtLeast(1f)
            val usableH = (h - 2f * verticalPadPx).coerceAtLeast(1f)
            var bestIdx = -1
            var bestDist = Double.POSITIVE_INFINITY
            pts.forEachIndexed { idx, pt ->
                val pyVal = pt.y ?: return@forEachIndexed
                val px = (safeNormalize(pt.x, minX, maxX) * usableW + horizontalPadPx).toFloat()
                val py = (h - (safeNormalize(pyVal, minV, maxV) * usableH) - verticalPadPx).toFloat()
                val dist = hypot((tapOffset.x - px).toDouble(), (tapOffset.y - py).toDouble())
                if (dist < bestDist) {
                    bestDist = dist
                    bestIdx = idx
                }
            }
            return bestIdx
        }
        else -> {
            val count = chart.xLabels.size
            if (count <= 0) return -1
            val bucket = ((tapOffset.x / w) * count).toInt()
            return bucket.coerceIn(0, count - 1)
        }
    }
}

private fun buildChartReadoutText(
    chart: GenUiBlock.Chart,
    selectedIndex: Int,
): String? {
    if (selectedIndex < 0) return null
    val unit = chart.unit
    return when (chart.kind) {
        ChartKind.SCATTER -> {
            val allPts = chart.series.flatMap { s ->
                s.scatterPoints.map { pt -> s.name to pt }
            }
            val (sName, pt) = allPts.getOrNull(selectedIndex) ?: return null
            val lbl = pt.label ?: sName
            val yStr = pt.y?.let { GenUiNumberFormatter.formatWithUnit(GenUiNumberFormatter.formatNumber(it), unit) } ?: "–"
            "$lbl: x=${GenUiNumberFormatter.formatNumber(pt.x)}, y=$yStr"
        }
        ChartKind.WATERFALL -> {
            val pts = chart.series.firstOrNull()?.waterfallPoints ?: return null
            val pt = pts.getOrNull(selectedIndex) ?: return null
            val bar = computeWaterfallBars(pts).getOrNull(selectedIndex)
            val displayVal = if (pt.isTotal) bar?.end ?: pt.value else pt.value
            val valStr = displayVal?.let { GenUiNumberFormatter.formatWithUnit(GenUiNumberFormatter.formatNumber(it), unit) }
                ?: if (pt.isTotal) "Total" else "–"
            "${pt.label}: $valStr"
        }
        ChartKind.RANGE -> {
            val s = chart.series.firstOrNull() ?: return null
            val xLabel = chart.xLabels.getOrNull(selectedIndex) ?: return null
            val lo = s.low.getOrNull(selectedIndex)
            val hi = s.high.getOrNull(selectedIndex)
            val now = s.now.getOrNull(selectedIndex)
            if (lo == null || hi == null) return "$xLabel: no window"
            val rangeStr = "${GenUiNumberFormatter.formatNumber(lo)}–${GenUiNumberFormatter.formatWithUnit(GenUiNumberFormatter.formatNumber(hi), unit)}"
            val nowSuffix = now?.let { ", now ${GenUiNumberFormatter.formatNumber(it)}" }.orEmpty()
            "$xLabel: $rangeStr$nowSuffix"
        }
        else -> {
            val xLabel = chart.xLabels.getOrNull(selectedIndex) ?: return null
            val values = chart.series.map { s ->
                val v = s.data.getOrNull(selectedIndex)
                val formatted = v?.let {
                    GenUiNumberFormatter.formatWithUnit(GenUiNumberFormatter.formatNumber(it), unit)
                } ?: "–"
                "${s.name} $formatted"
            }
            "$xLabel · ${values.joinToString(" | ")}"
        }
    }
}

private fun DrawScope.drawChartByKind(
    chart: GenUiBlock.Chart,
    palette: GenUiColorPalette,
    gridColor: Color,
    extent: Pair<Double, Double>,
    selectedIndex: Int,
    projection: ChartDrawProjection,
    strokePath: Path,
    fillPath: Path,
) {
    val w = size.width
    val h = size.height
    if (w <= 4f || h <= 4f) return

    if (chart.kind != ChartKind.PIE && chart.kind != ChartKind.DONUT) {
        // 3 quiet horizontal reference hairlines
        for (frac in GRID_LINE_FRACTIONS) {
            val y = h * frac
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx(),
            )
        }
    }

    val (minV, maxV) = extent
    fun yFor(value: Double): Float {
        val norm = safeNormalize(value, minV, maxV)
        return (h - (norm * (h - 8.dp.toPx())) - 4.dp.toPx()).toFloat()
    }

    when (chart.kind) {
        ChartKind.PIE, ChartKind.DONUT -> {
            val values = chart.series.firstOrNull()?.data.orEmpty()
            val maxVal = projection.pieMaxVal
            val scaledTotal = projection.pieScaledTotal
            if (maxVal <= 0.0 || scaledTotal <= 0.0) return
            val diameter = min(w, h) * 0.86f
            val topLeft = Offset((w - diameter) / 2f, (h - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            var startAngle = -90f
            for (i in chart.xLabels.indices) {
                val v = values.getOrNull(i)?.takeIf { it.isFinite() && it > 0.0 } ?: continue
                val sweep = (((v / maxVal) / scaledTotal) * 360.0).toFloat()
                val color = palette.seriesColor(i)
                if (chart.kind == ChartKind.DONUT) {
                    val strokeW = if (i == selectedIndex) 26.dp.toPx() else 20.dp.toPx()
                    drawArc(
                        color = color,
                        startAngle = startAngle,
                        sweepAngle = max(1f, sweep - 1.5f),
                        useCenter = false,
                        topLeft = Offset(topLeft.x + strokeW / 2f, topLeft.y + strokeW / 2f),
                        size = Size(diameter - strokeW, diameter - strokeW),
                        style = Stroke(width = strokeW, cap = StrokeCap.Butt),
                    )
                } else {
                    drawArc(
                        color = color,
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = true,
                        topLeft = topLeft,
                        size = arcSize,
                    )
                }
                startAngle += sweep
            }
        }

        ChartKind.HBAR -> {
            val count = chart.xLabels.size.coerceAtLeast(1)
            val rowH = h / count
            val zeroX = (safeNormalize(0.0, minV, maxV) * w).toFloat()
            chart.series.forEachIndexed { sIdx, s ->
                val seriesH = (rowH * 0.72f) / chart.series.size.coerceAtLeast(1)
                for (i in 0 until count) {
                    val v = s.data.getOrNull(i)?.takeIf { it.isFinite() } ?: continue
                    val targetX = (safeNormalize(v, minV, maxV) * w).toFloat()
                    val left = min(zeroX, targetX)
                    val barW = max(2.dp.toPx(), abs(targetX - zeroX))
                    val top = i * rowH + (rowH * 0.14f) + sIdx * seriesH
                    drawRoundRect(
                        color = palette.seriesColor(sIdx).copy(alpha = if (selectedIndex == i) 1f else 0.86f),
                        topLeft = Offset(left, top),
                        size = Size(barW, max(3.dp.toPx(), seriesH - 2.dp.toPx())),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    )
                }
            }
        }

        ChartKind.BAR, ChartKind.HISTOGRAM -> {
            val count = chart.xLabels.size.coerceAtLeast(1)
            val slotW = w / count
            val zeroY = yFor(0.0)
            val gapFactor = if (chart.kind == ChartKind.HISTOGRAM) 0.94f else 0.74f
            chart.series.forEachIndexed { sIdx, s ->
                val barW = (slotW * gapFactor) / chart.series.size.coerceAtLeast(1)
                val startOffset = (slotW * (1f - gapFactor)) / 2f
                for (i in 0 until count) {
                    val v = s.data.getOrNull(i) ?: continue
                    val valY = yFor(v)
                    val top = min(zeroY, valY)
                    val barH = max(2.dp.toPx(), abs(zeroY - valY))
                    val x = i * slotW + startOffset + sIdx * barW
                    drawRoundRect(
                        color = palette.seriesColor(sIdx).copy(alpha = if (selectedIndex == i) 1f else 0.88f),
                        topLeft = Offset(x, top),
                        size = Size(max(2.dp.toPx(), barW - 1.dp.toPx()), barH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    )
                }
            }
        }

        ChartKind.STACKED -> {
            val count = chart.xLabels.size.coerceAtLeast(1)
            val slotW = w / count
            val barW = slotW * 0.68f
            for (i in 0 until count) {
                var posAcc = 0.0
                var negAcc = 0.0
                val x = i * slotW + (slotW - barW) / 2f
                chart.series.forEachIndexed { sIdx, s ->
                    val v = s.data.getOrNull(i)?.takeIf { it.isFinite() } ?: return@forEachIndexed
                    val fromVal: Double
                    val toVal: Double
                    if (v >= 0.0) {
                        fromVal = posAcc
                        posAcc = safeAddFinite(posAcc, v)
                        toVal = posAcc
                    } else {
                        fromVal = negAcc
                        negAcc = safeAddFinite(negAcc, v)
                        toVal = negAcc
                    }
                    val y1 = yFor(fromVal)
                    val y2 = yFor(toVal)
                    drawRect(
                        color = palette.seriesColor(sIdx),
                        topLeft = Offset(x, min(y1, y2)),
                        size = Size(barW, max(1.dp.toPx(), abs(y2 - y1))),
                    )
                }
            }
        }

        ChartKind.WATERFALL -> {
            val bars = projection.waterfallBars
            val count = bars.size.coerceAtLeast(1)
            val slotW = w / count
            val barW = slotW * 0.66f
            bars.forEachIndexed { i, bar ->
                val x = i * slotW + (slotW - barW) / 2f
                if (bar.isTotal) {
                    val y0 = yFor(0.0)
                    val y1 = yFor(bar.end)
                    drawRoundRect(
                        color = palette.seriesColor(0),
                        topLeft = Offset(x, min(y0, y1)),
                        size = Size(barW, max(2.dp.toPx(), abs(y1 - y0))),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    )
                } else if (bar.displayValue != null) {
                    val y0 = yFor(bar.start)
                    val y1 = yFor(bar.end)
                    val toneColor = if (bar.isPositive) palette.good else palette.bad
                    drawRoundRect(
                        color = toneColor,
                        topLeft = Offset(x, min(y0, y1)),
                        size = Size(barW, max(2.dp.toPx(), abs(y1 - y0))),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    )
                }
            }
        }

        ChartKind.RANGE -> {
            val s = chart.series.firstOrNull() ?: return
            val count = chart.xLabels.size.coerceAtLeast(1)
            val slotW = w / count
            val bandW = min(18.dp.toPx(), slotW * 0.45f)
            val bandColor = palette.seriesColor(0).copy(alpha = 0.35f)
            val dotColor = palette.seriesColor(0)
            for (i in 0 until count) {
                val lo = s.low.getOrNull(i) ?: continue
                val hi = s.high.getOrNull(i) ?: continue
                val yLo = yFor(lo)
                val yHi = yFor(hi)
                val cx = i * slotW + slotW / 2f
                drawRoundRect(
                    color = bandColor,
                    topLeft = Offset(cx - bandW / 2f, min(yLo, yHi)),
                    size = Size(bandW, max(3.dp.toPx(), abs(yLo - yHi))),
                    cornerRadius = CornerRadius(bandW / 2f, bandW / 2f),
                )
                val now = s.now.getOrNull(i)
                if (now != null) {
                    val markerColor = when {
                        now > hi -> palette.bad
                        now < lo -> palette.warn
                        else -> dotColor
                    }
                    drawCircle(
                        color = markerColor,
                        radius = 4.dp.toPx(),
                        center = Offset(cx, yFor(now)),
                    )
                }
            }
        }

        ChartKind.SCATTER -> {
            val minX = projection.scatterMinX
            val maxX = projection.scatterMaxX
            chart.series.forEachIndexed { sIdx, s ->
                val c = palette.seriesColor(sIdx)
                s.scatterPoints.forEach { pt ->
                    val py = pt.y ?: return@forEach
                    val px = (safeNormalize(pt.x, minX, maxX) * (w - 12.dp.toPx()) + 6.dp.toPx()).toFloat()
                    drawCircle(
                        color = c,
                        radius = 4.5.dp.toPx(),
                        center = Offset(px, yFor(py)),
                    )
                }
            }
        }

        ChartKind.LINE, ChartKind.AREA, ChartKind.COMBO -> {
            val count = chart.xLabels.size.coerceAtLeast(1)
            val slotW = w / count
            fun xAt(i: Int): Float =
                if (count == 1) w / 2f else (i.toFloat() / (count - 1).toFloat()) * (w - 12.dp.toPx()) + 6.dp.toPx()

            if (chart.kind == ChartKind.COMBO) {
                // Draw first non-line series as bars
                val barSeries = chart.series.firstOrNull { !it.asLineInCombo }
                if (barSeries != null) {
                    val zeroY = yFor(0.0)
                    val barW = slotW * 0.56f
                    for (i in 0 until count) {
                        val v = barSeries.data.getOrNull(i) ?: continue
                        val vy = yFor(v)
                        drawRoundRect(
                            color = palette.seriesColor(0).copy(alpha = 0.55f),
                            topLeft = Offset(i * slotW + (slotW - barW) / 2f, min(zeroY, vy)),
                            size = Size(barW, max(2.dp.toPx(), abs(zeroY - vy))),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                        )
                    }
                }
            }

            chart.series.forEachIndexed { sIdx, s ->
                if (chart.kind == ChartKind.COMBO && !s.asLineInCombo) return@forEachIndexed
                val baselineFirst = s.data.firstOrNull { it != null } ?: 0.0
                val lineColor = if (chart.toneChange && chart.series.size == 1) {
                    val lastVal = s.data.lastOrNull { it != null } ?: baselineFirst
                    if (lastVal >= baselineFirst) palette.good else palette.warn
                } else {
                    palette.seriesColor(sIdx)
                }
                strokePath.reset()
                fillPath.reset()
                var segmentOpen = false
                var segmentStartX = 0f
                var lastX = 0f

                for (i in 0 until count) {
                    val v = s.data.getOrNull(i)
                    val px = if (chart.kind == ChartKind.COMBO) i * slotW + slotW / 2f else xAt(i)
                    if (v == null) {
                        if (segmentOpen && chart.kind == ChartKind.AREA) {
                            val baseY = yFor(min(0.0, maxV).coerceAtLeast(minV))
                            fillPath.lineTo(lastX, baseY)
                            fillPath.lineTo(segmentStartX, baseY)
                            fillPath.close()
                        }
                        segmentOpen = false
                        continue
                    }
                    val py = yFor(v)
                    if (!segmentOpen) {
                        strokePath.moveTo(px, py)
                        if (chart.kind == ChartKind.AREA) {
                            fillPath.moveTo(px, py)
                            segmentStartX = px
                        }
                        segmentOpen = true
                    } else {
                        if (chart.stepped) {
                            strokePath.lineTo(px, yFor(s.data.getOrNull(i - 1) ?: v))
                        }
                        strokePath.lineTo(px, py)
                        if (chart.kind == ChartKind.AREA) {
                            fillPath.lineTo(px, py)
                        }
                    }
                    lastX = px
                    drawCircle(
                        color = lineColor,
                        radius = if (selectedIndex == i) 5.dp.toPx() else 3.dp.toPx(),
                        center = Offset(px, py),
                    )
                }

                if (segmentOpen && chart.kind == ChartKind.AREA) {
                    val baseY = yFor(min(0.0, maxV).coerceAtLeast(minV))
                    fillPath.lineTo(lastX, baseY)
                    fillPath.lineTo(segmentStartX, baseY)
                    fillPath.close()
                }
                if (chart.kind == ChartKind.AREA && !fillPath.isEmpty) {
                    drawPath(path = fillPath, color = lineColor.copy(alpha = 0.22f))
                }
                if (!strokePath.isEmpty) {
                    drawPath(
                        path = strokePath,
                        color = lineColor,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * Compact mini sparkline Canvas for `kpis` and `stat` blocks (`W2-D7`).
 */
@Composable
internal fun GenUiSparklineCanvas(
    points: List<Double?>,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val nonNull = remember(points) { points.filterNotNull().filter { it.isFinite() } }
    if (nonNull.size < 2) return
    val minV = remember(nonNull) { nonNull.min() }
    val maxV = remember(nonNull) { nonNull.max() }
    val path = remember { Path() }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas
        path.reset()
        var open = false
        for (i in points.indices) {
            val v = points[i]?.takeIf { it.isFinite() }
            if (v == null) {
                open = false
                continue
            }
            val x = (i.toFloat() / (points.size - 1).coerceAtLeast(1).toFloat()) * w
            val norm = safeNormalize(v, minV, maxV)
            val y = (h - (norm * (h - 4.dp.toPx())) - 2.dp.toPx()).toFloat()
            if (!open) {
                path.moveTo(x, y)
                open = true
            } else {
                path.lineTo(x, y)
            }
        }
        if (!path.isEmpty) {
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}
