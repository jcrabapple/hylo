package app.pixelmark.hylo.core.genui.model

import androidx.compose.runtime.Immutable
import app.pixelmark.hylo.core.protocol.GenUiBoardLink
import app.pixelmark.hylo.core.protocol.GenUiFollowUp
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

enum class GenUiAlign {
    LEFT,
    CENTER,
    RIGHT;

    companion object {
        fun fromRaw(raw: String?): GenUiAlign? = when (raw?.trim()?.lowercase()) {
            "left" -> LEFT
            "center" -> CENTER
            "right" -> RIGHT
            else -> null
        }
    }
}

enum class GenUiTone {
    INFO,
    TIP,
    GOOD,
    WARN,
    BAD,
    ACCENT,
    NEUTRAL;

    companion object {
        fun fromRaw(raw: String?, defaultTone: GenUiTone = NEUTRAL): GenUiTone =
            when (raw?.trim()?.lowercase()) {
                "info", "note" -> INFO
                "tip", "hint" -> TIP
                "good", "success", "positive", "ok" -> GOOD
                "warn", "warning", "caution" -> WARN
                "bad", "danger", "negative", "error" -> BAD
                "accent", "primary" -> ACCENT
                "neutral", "muted" -> NEUTRAL
                else -> defaultTone
            }
    }
}

enum class ChartKind {
    LINE,
    BAR,
    HBAR,
    AREA,
    STACKED,
    COMBO,
    PIE,
    DONUT,
    SCATTER,
    WATERFALL,
    HISTOGRAM,
    RANGE;

    companion object {
        fun fromRaw(raw: String?): ChartKind {
            if (raw.isNullOrBlank()) return LINE
            val normalized = raw.lowercase().filterNot { it == ' ' || it == '_' || it == '-' }
            return when (normalized) {
                "line" -> LINE
                "bar" -> BAR
                "hbar", "horizontalbar", "barh" -> HBAR
                "area" -> AREA
                "stacked", "stackedbar" -> STACKED
                "combo" -> COMBO
                "pie" -> PIE
                "donut", "doughnut" -> DONUT
                "scatter" -> SCATTER
                "waterfall" -> WATERFALL
                "histogram", "hist" -> HISTOGRAM
                "range", "rangebar", "floatingbar" -> RANGE
                else -> LINE
            }
        }
    }
}

enum class ProgressShape {
    LINE,
    CIRCLE,
    DASHBOARD;

    companion object {
        fun fromRaw(raw: String?): ProgressShape = when (raw?.trim()?.lowercase()) {
            "circle", "ring" -> CIRCLE
            "dashboard", "gauge" -> DASHBOARD
            else -> LINE
        }
    }
}

enum class TableColumnKind {
    TEXT,
    NUMBER,
    CURRENCY,
    PERCENT,
    DATE,
    BADGE,
    LINK,
    BAR,
    SOURCES;

    companion object {
        fun fromRaw(raw: String?): TableColumnKind = when (raw?.trim()?.lowercase()) {
            "number" -> NUMBER
            "currency" -> CURRENCY
            "percent" -> PERCENT
            "date" -> DATE
            "badge" -> BADGE
            "link" -> LINK
            "bar" -> BAR
            "sources" -> SOURCES
            else -> TEXT
        }
    }
}

enum class TableAggregateOp {
    SUM,
    AVG,
    MIN,
    MAX,
    COUNT;

    companion object {
        fun fromRaw(raw: String?): TableAggregateOp = when (raw?.trim()?.lowercase()) {
            "avg", "average" -> AVG
            "min" -> MIN
            "max" -> MAX
            "count" -> COUNT
            else -> SUM
        }
    }
}

enum class ChecklistItemState {
    PENDING,
    ACTIVE,
    BLOCKED,
    SKIPPED,
}

enum class FormFieldKind {
    SELECT,
    RADIO,
    CHECKBOX,
    SLIDER,
    TEXT;

    companion object {
        fun fromRaw(raw: String?): FormFieldKind? = when (raw?.trim()?.lowercase()) {
            "select" -> SELECT
            "radio" -> RADIO
            "checkbox" -> CHECKBOX
            "slider" -> SLIDER
            "text" -> TEXT
            else -> null
        }
    }
}

enum class FlowDirection {
    RIGHT,
    DOWN,
}

enum class SimViewKind {
    DOTS,
    CHART,
}

/**
 * Shared human-readable number formatting matching `hermes-genui` (`blocks/common.py` `fmt_num` / `with_unit`).
 */
object GenUiNumberFormatter {
    fun formatNumber(value: Double): String {
        if (!value.isFinite()) return "–"
        val normalized = if (value == 0.0) 0.0 else value
        val asLong = normalized.roundToLong()
        if (abs(normalized - asLong.toDouble()) < 1e-9 && abs(normalized) < 1e15) {
            return NumberFormat.getIntegerInstance(Locale.US).format(asLong)
        }
        if (abs(normalized) >= 1.0 && abs(normalized) < 1e15) {
            val nf = NumberFormat.getNumberInstance(Locale.US).apply {
                minimumFractionDigits = 0
                maximumFractionDigits = 2
            }
            return nf.format(normalized)
        }
        return String.format(Locale.US, "%.3g", normalized)
    }

    fun formatWithUnit(valueText: String, unit: String?): String {
        if (unit.isNullOrBlank()) return valueText
        val trimmedUnit = unit.trim()
        return if (trimmedUnit == "%") {
            "$valueText%"
        } else {
            "$valueText $trimmedUnit"
        }
    }

    fun formatCurrency(value: Double, unit: String?): String {
        val formatted = formatNumber(value)
        if (unit.isNullOrBlank()) return formatted
        val u = unit.trim()
        return if (u.length == 1 && !u[0].isLetterOrDigit()) {
            "$u$formatted"
        } else {
            "$formatted $u"
        }
    }
}

@Immutable
data class KpiFigure(
    val label: String,
    val displayValue: String,
    val numericValue: Double? = null,
    val unit: String? = null,
    val deltaText: String? = null,
    val deltaTone: GenUiTone = GenUiTone.NEUTRAL,
    val sparkline: List<Double?> = emptyList(),
)

@Immutable
data class SourceItemSpec(
    val label: String,
    val url: String? = null,
    val kind: String? = null,
    val accessedDate: String? = null,
    val note: String? = null,
)

@Immutable
data class ListRowSpec(
    val title: String,
    val subtitle: String? = null,
    val rightValue: String? = null,
    val barValue: Double? = null,
    val barMax: Double = 100.0,
    val run: String? = null,
    val url: String? = null,
)

@Immutable
data class TableColumnSpec(
    val id: String,
    val label: String,
    val kind: TableColumnKind = TableColumnKind.TEXT,
    val align: GenUiAlign? = null,
    val tone: GenUiTone = GenUiTone.NEUTRAL,
    val max: Double? = null,
    val unit: String? = null,
)

@Immutable
data class StructuredTableCell(
    val text: String,
    val numericValue: Double? = null,
    val url: String? = null,
    val tone: GenUiTone = GenUiTone.NEUTRAL,
)

@Immutable
data class TableSourceChip(
    val label: String,
    val url: String? = null,
)

@Immutable
data class StructuredTableRow(
    val cells: Map<String, StructuredTableCell>,
    val sources: List<TableSourceChip> = emptyList(),
)

@Immutable
data class TableAggregateSpec(
    val columnId: String,
    val op: TableAggregateOp,
    val label: String,
)

@Immutable
data class ScatterPointSpec(
    val x: Double,
    val y: Double?,
    val label: String? = null,
)

@Immutable
data class WaterfallPointSpec(
    val label: String,
    val value: Double?,
    val isTotal: Boolean = false,
)

@Immutable
data class ChartSeriesSpec(
    val name: String,
    val data: List<Double?> = emptyList(),
    val low: List<Double?> = emptyList(),
    val high: List<Double?> = emptyList(),
    val now: List<Double?> = emptyList(),
    val scatterPoints: List<ScatterPointSpec> = emptyList(),
    val waterfallPoints: List<WaterfallPointSpec> = emptyList(),
    val asLineInCombo: Boolean = false,
)

@Immutable
data class ProgressThresholdSpec(
    val at: Double,
    val label: String? = null,
    val tone: GenUiTone? = null,
)

@Immutable
data class ProgressSegmentSpec(
    val value: Double,
    val label: String? = null,
    val tone: GenUiTone = GenUiTone.GOOD,
)

@Immutable
data class StreakDaySpec(
    val label: String,
    val done: Boolean,
)

@Immutable
data class TimelineStopSpec(
    val title: String,
    val time: String? = null,
    val place: String? = null,
    val note: String? = null,
)

@Immutable
data class TimelineGroupSpec(
    val label: String? = null,
    val items: List<TimelineStopSpec>,
)

@Immutable
data class CalendarEventSpec(
    val title: String,
    val start: String,
    val end: String? = null,
    val place: String? = null,
)

@Immutable
data class CalendarWeekDaySpec(
    val dateIso: String,
    val dayShort: String,
    val dayNumber: String,
    val hasEvents: Boolean,
    val isSelected: Boolean,
)

@Immutable
data class UpNextItemSpec(
    val dateIso: String,
    val dateLabel: String,
    val title: String,
    val kind: String? = null,
    val timeOrAmount: String? = null,
    val state: String? = null,
    val stateText: String? = null,
    val ask: String? = null,
)

@Immutable
data class FlowChipSpec(
    val text: String,
    val isAccent: Boolean = false,
)

@Immutable
data class FlowNodeSpec(
    val id: String,
    val label: String,
    val note: String? = null,
    val icon: String? = null,
    val holds: List<FlowChipSpec> = emptyList(),
)

@Immutable
data class FlowGroupSpec(
    val label: String,
    val nodeIds: List<String>,
    val repeatCount: Int? = null,
)

@Immutable
data class StepWalkthroughItemSpec(
    val title: String,
    val text: String? = null,
    val targetNodeId: String? = null,
    val imageUrl: String? = null,
    val holdsOverrides: Map<String, List<FlowChipSpec>> = emptyMap(),
    val sendPacket: Boolean = false,
    val tickCount: Int? = null,
)

@Immutable
data class LayerSlabSpec(
    val id: String,
    val label: String,
    val tone: String = "accent",
    val note: String? = null,
)

@Immutable
data class FlipCardSpec(
    val front: String,
    val back: String,
)

@Immutable
data class ImageSlideSpec(
    val url: String,
    val caption: String? = null,
    val alt: String? = null,
    val source: String? = null,
)

@Immutable
data class ChecklistItemSpec(
    val text: String,
    val group: String? = null,
    val id: String? = null,
    val state: ChecklistItemState? = null,
    val owner: String? = null,
    val note: String? = null,
    val sourceIds: List<String> = emptyList(),
)

@Immutable
data class ActionButtonSpec(
    val label: String,
    val run: String,
)

@Immutable
data class TileCardSpec(
    val title: String,
    val subtitle: String? = null,
    val badge: String? = null,
    val imageUrl: String? = null,
    val run: String? = null,
    val ask: String? = null,
    val url: String? = null,
)

@Immutable
data class FormOptionSpec(
    val value: String,
    val label: String,
    val note: String? = null,
)

@Immutable
data class FormFieldSpec(
    val id: String,
    val label: String,
    val kind: FormFieldKind,
    val group: String? = null,
    val required: Boolean = false,
    val placeholder: String? = null,
    val multiline: Boolean = false,
    val unit: String? = null,
    val options: List<FormOptionSpec> = emptyList(),
    val min: Double = 0.0,
    val max: Double = 100.0,
    val step: Double = 1.0,
    val ends: Pair<String, String>? = null,
    val initialText: String = "",
    val initialSelected: List<String> = emptyList(),
    val initialNumber: Double = 0.0,
)

@Immutable
data class CalcInputSpec(
    val id: String,
    val label: String,
    val min: Double,
    val max: Double,
    val step: Double,
    val initialValue: Double,
    val unit: String? = null,
)

@Immutable
data class CalcOutputSpec(
    val label: String,
    val formula: String,
    val unit: String? = null,
)

@Immutable
data class CalcChartSeriesFormulaSpec(
    val name: String,
    val formula: String,
)

@Immutable
data class CalcChartSpec(
    val kind: ChartKind,
    val xVarName: String,
    val fromExpr: String,
    val toExpr: String,
    val stepExpr: String,
    val labelTemplate: String?,
    val unit: String?,
    val series: List<CalcChartSeriesFormulaSpec>,
)

@Immutable
data class SimTimeSpec(
    val varName: String,
    val to: Double,
    val step: Double,
    val unit: String? = null,
    val speed: Double = 1.0,
)

@Immutable
data class SimPileSpec(
    val name: String,
    val formula: String,
    val adds: String? = null,
)

@Immutable
data class GenUiTabSpec(
    val label: String,
    val badge: Int? = null,
    val children: List<GenUiBlock>,
)

/**
 * Typed AST covering all 39 `hermes-genui` visual block types plus [Unsupported] (`W2-D7`).
 */
@Immutable
sealed interface GenUiBlock {
    val path: String
    val align: GenUiAlign?
    val textAlign: GenUiAlign?

    @Immutable
    data class Heading(
        val text: String,
        val level: Int = 2,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Text(
        val text: String,
        val muted: Boolean = false,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Callout(
        val text: String,
        val title: String? = null,
        val tone: GenUiTone = GenUiTone.INFO,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Divider(
        val label: String? = null,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Badge(
        val text: String,
        val tone: GenUiTone = GenUiTone.ACCENT,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Stat(
        val figure: KpiFigure,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Bar(
        val label: String,
        val value: Double?,
        val max: Double = 100.0,
        val unit: String? = null,
        val tone: GenUiTone = GenUiTone.ACCENT,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Link(
        val label: String,
        val url: String,
        val note: String? = null,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Button(
        val label: String,
        val run: String? = null,
        val url: String? = null,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Image(
        val url: String?,
        val caption: String? = null,
        val alt: String? = null,
        val source: String? = null,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Section(
        val title: String,
        val subtitle: String? = null,
        val openByDefault: Boolean = false,
        val children: List<GenUiBlock>,
        val stateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Tabs(
        val tabs: List<GenUiTabSpec>,
        val stateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Row(
        val children: List<GenUiBlock>,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Columns(
        val children: List<GenUiBlock>,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Grid(
        val children: List<GenUiBlock>,
        val requestedColumns: Int? = null,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Include(
        val targetBoardId: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Source(
        val title: String? = null,
        val text: String? = null,
        val url: String? = null,
        val items: List<SourceItemSpec> = emptyList(),
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Kpis(
        val items: List<KpiFigure>,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class ListBlock(
        val title: String? = null,
        val ranked: Boolean = false,
        val items: List<ListRowSpec>,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class LegacyTable(
        val caption: String? = null,
        val columns: List<String>,
        val rows: List<List<String>>,
        val highlightRow: Int? = null,
        val highlightColumn: Int? = null,
        val stateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class StructuredTable(
        val caption: String? = null,
        val columns: List<TableColumnSpec>,
        val rows: List<StructuredTableRow>,
        val filterable: Boolean = false,
        val interactive: Boolean = false,
        val initialPage: Int = 1,
        val aggregates: List<TableAggregateSpec> = emptyList(),
        val stateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Chart(
        val title: String? = null,
        val kind: ChartKind = ChartKind.LINE,
        val unit: String? = null,
        val xLabels: List<String> = emptyList(),
        val series: List<ChartSeriesSpec>,
        val stepped: Boolean = false,
        val sortDesc: Boolean = false,
        val toneChange: Boolean = false,
        val caveat: String? = null,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Heatmap(
        val title: String? = null,
        val unit: String? = null,
        val rowLabels: List<String>,
        val colLabels: List<String>,
        val values: List<List<Double?>>,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Progress(
        val title: String,
        val value: Double?,
        val goal: Double?,
        val unit: String? = null,
        val shape: ProgressShape = ProgressShape.LINE,
        val tone: GenUiTone = GenUiTone.GOOD,
        val showPercent: Boolean = false,
        val thresholds: List<ProgressThresholdSpec> = emptyList(),
        val segments: List<ProgressSegmentSpec> = emptyList(),
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Streak(
        val label: String,
        val count: Int,
        val unit: String = "days",
        val week: List<StreakDaySpec> = emptyList(),
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Timeline(
        val title: String? = null,
        val groups: List<TimelineGroupSpec>,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Calendar(
        val dateIso: String,
        val formattedDate: String,
        val events: List<CalendarEventSpec>,
        val week: List<CalendarWeekDaySpec>,
        val ask: String? = null,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class UpNext(
        val title: String,
        val items: List<UpNextItemSpec>,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Weather(
        val place: String,
        val temp: Double,
        val condition: String? = null,
        val high: Double? = null,
        val low: Double? = null,
        val unit: String? = null,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Flow(
        val id: String? = null,
        val title: String? = null,
        val direction: FlowDirection = FlowDirection.RIGHT,
        val nodes: List<FlowNodeSpec>,
        val groups: List<FlowGroupSpec> = emptyList(),
        val stateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Steps(
        val title: String? = null,
        val targetFlowId: String? = null,
        val items: List<StepWalkthroughItemSpec>,
        val stateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Layers(
        val id: String? = null,
        val title: String? = null,
        val caption: String? = null,
        val layers: List<LayerSlabSpec>,
        val stateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Flip(
        val title: String? = null,
        val cards: List<FlipCardSpec>,
        val stateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Images(
        val title: String? = null,
        val images: List<ImageSlideSpec>,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Checklist(
        val title: String? = null,
        val numbered: Boolean = false,
        val compact: Boolean = false,
        val items: List<ChecklistItemSpec>,
        val initialTicks: Set<Int>,
        val stateKey: String,
        val identityStateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Actions(
        val items: List<ActionButtonSpec>,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Tiles(
        val title: String? = null,
        val items: List<TileCardSpec>,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Form(
        val id: String,
        val title: String? = null,
        val submitLabel: String = "Send",
        val fields: List<FormFieldSpec>,
        val stateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Calculator(
        val title: String? = null,
        val inputs: List<CalcInputSpec>,
        val outputs: List<CalcOutputSpec>,
        val chart: CalcChartSpec? = null,
        val stateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Simulate(
        val title: String? = null,
        val unit: String? = null,
        val source: String? = null,
        val timeAxis: SimTimeSpec,
        val fixedValues: Map<String, Double> = emptyMap(),
        val inputs: List<CalcInputSpec> = emptyList(),
        val viewKind: SimViewKind = SimViewKind.CHART,
        val perDot: Double? = null,
        val startLabel: String? = null,
        val piles: List<SimPileSpec>,
        val stateKey: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock

    @Immutable
    data class Unsupported(
        val rawType: String,
        override val path: String,
        override val align: GenUiAlign? = null,
        override val textAlign: GenUiAlign? = null,
    ) : GenUiBlock
}

/**
 * Decoded, validated board ready for native Compose M3E rendering (`W2-D7`).
 */
@Immutable
data class ParsedGenUiBoard(
    val blocks: List<GenUiBlock>,
    val version: Int = 1,
    val updatedAt: String? = null,
    val links: List<GenUiBoardLink> = emptyList(),
    val followUps: List<GenUiFollowUp> = emptyList(),
    val align: GenUiAlign? = null,
    val textAlign: GenUiAlign? = null,
    val diagnostics: List<String> = emptyList(),
) {
    val hasUnsupportedBlocks: Boolean
        get() = blocks.anyBlock { it is GenUiBlock.Unsupported }

    val supportedBlocks: List<GenUiBlock>
        get() = blocks.filterNot { it is GenUiBlock.Unsupported }
}

private fun List<GenUiBlock>.anyBlock(predicate: (GenUiBlock) -> Boolean): Boolean {
    for (block in this) {
        if (predicate(block)) return true
        val childMatch = when (block) {
            is GenUiBlock.Section -> block.children.anyBlock(predicate)
            is GenUiBlock.Row -> block.children.anyBlock(predicate)
            is GenUiBlock.Columns -> block.children.anyBlock(predicate)
            is GenUiBlock.Grid -> block.children.anyBlock(predicate)
            is GenUiBlock.Tabs -> block.tabs.any { it.children.anyBlock(predicate) }
            else -> false
        }
        if (childMatch) return true
    }
    return false
}
