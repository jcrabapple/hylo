package app.pixelmark.hylo.core.genui.state

import kotlinx.serialization.Serializable
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.GenUiNumberFormatter
import app.pixelmark.hylo.core.genui.model.KpiFigure
import app.pixelmark.hylo.core.genui.model.ParsedGenUiBoard
import app.pixelmark.hylo.core.genui.parser.GenUiDirectiveParser
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter

@Serializable
data class LivingBriefKpiSnapshot(
    val label: String,
    val value: String,
    val unit: String? = null,
    val change: String? = null,
) {
    fun formattedValue(): String {
        val cleanUnit = unit?.trim()?.takeIf { it.isNotEmpty() } ?: return value
        return if (value.endsWith(cleanUnit, ignoreCase = true)) {
            value
        } else {
            GenUiNumberFormatter.formatWithUnit(value, cleanUnit)
        }
    }
}

@Serializable
data class LivingBriefLineSnapshot(
    val text: String,
    val checked: Boolean? = null,
)

@Serializable
data class LivingBriefWidgetSnapshot(
    val title: String,
    val blockId: String,
    val profileName: String,
    val updatedAtEpochMs: Long,
    val kpis: List<LivingBriefKpiSnapshot> = emptyList(),
    val lines: List<LivingBriefLineSnapshot> = emptyList(),
    val isTodayBoard: Boolean = true,
) {
    companion object {
        const val MAX_KPIS: Int = 3
        const val MAX_LINES: Int = 3
        const val MAX_TITLE_CHARS: Int = 80
        const val MAX_KPI_LABEL_CHARS: Int = 40
        const val MAX_KPI_VALUE_CHARS: Int = 32
        const val MAX_KPI_UNIT_CHARS: Int = 16
        const val MAX_KPI_CHANGE_CHARS: Int = 24
        const val MAX_LINE_CHARS: Int = 120
        const val DEFAULT_TITLE: String = "Living Brief"
    }
}

/**
 * Pure deterministic extractor that distills a parsed [ParsedGenUiBoard] into a bounded
 * [LivingBriefWidgetSnapshot] suitable for DataStore caching and XML `RemoteViews` Home Widgets.
 */
object LivingBriefSnapshotExtractor {

    fun extract(
        board: ParsedGenUiBoard,
        blockId: String,
        profileName: String,
        updatedAtEpochMs: Long = System.currentTimeMillis(),
        checkedTicksByKey: Map<String, Set<Int>> = emptyMap(),
        isTodayBoard: Boolean = true,
    ): LivingBriefWidgetSnapshot {
        val normalizedBlockId = GenUiDirectiveParser.normalizeBlockId(blockId) ?: blockId.trim().lowercase()
        val cleanProfile = profileName.trim().ifBlank { "default" }

        var headingTitle: String? = null
        var fallbackTitle: String? = null
        val kpis = mutableListOf<LivingBriefKpiSnapshot>()
        val checklistLines = mutableListOf<LivingBriefLineSnapshot>()
        val listLines = mutableListOf<LivingBriefLineSnapshot>()
        val calloutLines = mutableListOf<LivingBriefLineSnapshot>()
        val textLines = mutableListOf<LivingBriefLineSnapshot>()

        fun recordFallbackTitle(candidate: String?) {
            if (fallbackTitle == null) {
                val cleaned = GenUiSafetyFilter.cleanDisplayText(
                    candidate,
                    maxLength = LivingBriefWidgetSnapshot.MAX_TITLE_CHARS,
                )
                if (cleaned.isNotEmpty()) {
                    fallbackTitle = cleaned
                }
            }
        }

        fun addKpi(figure: KpiFigure) {
            if (kpis.size >= LivingBriefWidgetSnapshot.MAX_KPIS) return
            val label = GenUiSafetyFilter.cleanDisplayText(
                figure.label,
                maxLength = LivingBriefWidgetSnapshot.MAX_KPI_LABEL_CHARS,
            )
            val value = GenUiSafetyFilter.cleanDisplayText(
                figure.displayValue,
                maxLength = LivingBriefWidgetSnapshot.MAX_KPI_VALUE_CHARS,
            )
            if (label.isEmpty() || value.isEmpty()) return
            val unit = figure.unit?.let {
                GenUiSafetyFilter.cleanDisplayText(it, maxLength = LivingBriefWidgetSnapshot.MAX_KPI_UNIT_CHARS)
            }?.takeIf { it.isNotEmpty() }
            val change = figure.deltaText?.let {
                GenUiSafetyFilter.cleanDisplayText(it, maxLength = LivingBriefWidgetSnapshot.MAX_KPI_CHANGE_CHARS)
            }?.takeIf { it.isNotEmpty() }
            kpis += LivingBriefKpiSnapshot(
                label = label,
                value = value,
                unit = unit,
                change = change,
            )
        }

        fun walk(blocks: List<GenUiBlock>) {
            for (block in blocks) {
                when (block) {
                    is GenUiBlock.Heading -> {
                        if (headingTitle == null) {
                            val cleaned = GenUiSafetyFilter.cleanDisplayText(
                                block.text,
                                maxLength = LivingBriefWidgetSnapshot.MAX_TITLE_CHARS,
                            )
                            if (cleaned.isNotEmpty()) {
                                headingTitle = cleaned
                            }
                        }
                    }

                    is GenUiBlock.Kpis -> {
                        for (item in block.items) {
                            addKpi(item)
                        }
                    }

                    is GenUiBlock.Stat -> addKpi(block.figure)

                    is GenUiBlock.Checklist -> {
                        recordFallbackTitle(block.title)
                        val activeTicks = checkedTicksByKey[block.identityStateKey]
                            ?: checkedTicksByKey[block.stateKey]
                            ?: block.initialTicks
                        block.items.forEachIndexed { index, item ->
                            val text = GenUiSafetyFilter.cleanDisplayText(
                                item.text,
                                maxLength = LivingBriefWidgetSnapshot.MAX_LINE_CHARS,
                            )
                            if (text.isNotEmpty()) {
                                checklistLines += LivingBriefLineSnapshot(
                                    text = text,
                                    checked = index in activeTicks,
                                )
                            }
                        }
                    }

                    is GenUiBlock.ListBlock -> {
                        recordFallbackTitle(block.title)
                        for (item in block.items) {
                            val combined = if (!item.rightValue.isNullOrBlank()) {
                                "${item.title} · ${item.rightValue}"
                            } else {
                                item.title
                            }
                            val text = GenUiSafetyFilter.cleanDisplayText(
                                combined,
                                maxLength = LivingBriefWidgetSnapshot.MAX_LINE_CHARS,
                            )
                            if (text.isNotEmpty()) {
                                listLines += LivingBriefLineSnapshot(text = text, checked = null)
                            }
                        }
                    }

                    is GenUiBlock.Callout -> {
                        recordFallbackTitle(block.title)
                        val combined = if (!block.title.isNullOrBlank()) {
                            "${block.title}: ${block.text}"
                        } else {
                            block.text
                        }
                        val text = GenUiSafetyFilter.cleanDisplayText(
                            combined,
                            maxLength = LivingBriefWidgetSnapshot.MAX_LINE_CHARS,
                        )
                        if (text.isNotEmpty()) {
                            calloutLines += LivingBriefLineSnapshot(text = text, checked = null)
                        }
                    }

                    is GenUiBlock.Text -> {
                        val text = GenUiSafetyFilter.cleanDisplayText(
                            block.text,
                            maxLength = LivingBriefWidgetSnapshot.MAX_LINE_CHARS,
                        )
                        if (text.isNotEmpty()) {
                            textLines += LivingBriefLineSnapshot(text = text, checked = null)
                        }
                    }

                    is GenUiBlock.Section -> {
                        recordFallbackTitle(block.title)
                        walk(block.children)
                    }

                    is GenUiBlock.Row -> walk(block.children)
                    is GenUiBlock.Columns -> walk(block.children)
                    is GenUiBlock.Grid -> walk(block.children)
                    is GenUiBlock.Tabs -> block.tabs.firstOrNull()?.let { walk(it.children) }
                    else -> Unit
                }
            }
        }

        walk(board.blocks)

        val resolvedTitle = headingTitle ?: fallbackTitle ?: LivingBriefWidgetSnapshot.DEFAULT_TITLE
        val combinedLines = (checklistLines + listLines + calloutLines + textLines)
            .take(LivingBriefWidgetSnapshot.MAX_LINES)

        return LivingBriefWidgetSnapshot(
            title = resolvedTitle,
            blockId = normalizedBlockId,
            profileName = cleanProfile,
            updatedAtEpochMs = updatedAtEpochMs,
            kpis = kpis.take(LivingBriefWidgetSnapshot.MAX_KPIS),
            lines = combinedLines,
            isTodayBoard = isTodayBoard,
        )
    }
}
