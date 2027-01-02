package app.pixelmark.hylo.core.genui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.genui.R
import androidx.compose.ui.unit.sp
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.GenUiNumberFormatter
import app.pixelmark.hylo.core.genui.model.GenUiTone
import app.pixelmark.hylo.core.genui.model.KpiFigure
import app.pixelmark.hylo.core.genui.model.ProgressShape
import app.pixelmark.hylo.core.genui.model.StructuredTableCell
import app.pixelmark.hylo.core.genui.model.StructuredTableRow
import app.pixelmark.hylo.core.genui.model.TableAggregateOp
import app.pixelmark.hylo.core.genui.model.TableAggregateSpec
import app.pixelmark.hylo.core.genui.model.TableColumnKind
import app.pixelmark.hylo.core.genui.model.TableColumnSpec
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.core.genui.state.GenUiBoardStateHolder
import app.pixelmark.hylo.core.genui.theme.GenUiColorPalette
import app.pixelmark.hylo.core.genui.theme.rememberGenUiColorPalette
import kotlin.math.ceil

private const val STRUCTURED_TABLE_PAGE_SIZE = 10

@Composable
internal fun GenUiTone.resolveContainerAndContent(
    palette: GenUiColorPalette,
): Pair<Color, Color> = when (this) {
    GenUiTone.GOOD -> palette.goodContainer to palette.onGoodContainer
    GenUiTone.WARN -> palette.warnContainer to palette.onWarnContainer
    GenUiTone.BAD -> palette.badContainer to palette.onBadContainer
    GenUiTone.INFO, GenUiTone.ACCENT -> palette.infoContainer to palette.onInfoContainer
    GenUiTone.TIP -> palette.tipContainer to palette.onTipContainer
    GenUiTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
internal fun GenUiTone.resolveInk(
    palette: GenUiColorPalette,
): Color = when (this) {
    GenUiTone.GOOD -> palette.good
    GenUiTone.WARN -> palette.warn
    GenUiTone.BAD -> palette.bad
    GenUiTone.INFO, GenUiTone.ACCENT -> MaterialTheme.colorScheme.primary
    GenUiTone.TIP -> MaterialTheme.colorScheme.secondary
    GenUiTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
internal fun GenUiKpisBlockView(
    kpis: GenUiBlock.Kpis,
    availableWidth: Dp,
    palette: GenUiColorPalette = rememberGenUiColorPalette(),
) {
    val columns = if (availableWidth < 460.dp) {
        minOf(2, kpis.items.size.coerceAtLeast(1))
    } else {
        minOf(4, kpis.items.size.coerceAtLeast(1))
    }
    val rows = kpis.items.chunked(columns)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (rowItems in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (figure in rowItems) {
                    GenUiKpiFigureCard(
                        figure = figure,
                        palette = palette,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowItems.size < columns) {
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun GenUiStatBlockView(
    stat: GenUiBlock.Stat,
    palette: GenUiColorPalette = rememberGenUiColorPalette(),
) {
    GenUiKpiFigureCard(
        figure = stat.figure,
        palette = palette,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun GenUiKpiFigureCard(
    figure: KpiFigure,
    palette: GenUiColorPalette,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.widthIn(min = 132.dp),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = figure.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = figure.displayValue,
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 22.sp),
            )
            if (!figure.deltaText.isNullOrBlank()) {
                val (chipBg, chipFg) = figure.deltaTone.resolveContainerAndContent(palette)
                Surface(
                    shape = HyloShapeTokens.ExtraSmall,
                    color = chipBg,
                    contentColor = chipFg,
                ) {
                    Text(
                        text = figure.deltaText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (figure.sparkline.size >= 2) {
                val sparkColor = when (figure.deltaTone) {
                    GenUiTone.GOOD -> palette.good
                    GenUiTone.BAD -> palette.bad
                    else -> MaterialTheme.colorScheme.primary
                }
                GenUiSparklineCanvas(
                    points = figure.sparkline,
                    color = sparkColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp),
                )
            }
        }
    }
}

@Composable
internal fun GenUiListBlockView(
    listBlock: GenUiBlock.ListBlock,
    onSendPrompt: (String) -> Unit,
    onOpenUrl: ((String) -> Unit)?,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
        ) {
            if (!listBlock.title.isNullOrBlank()) {
                Text(
                    text = listBlock.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            listBlock.items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                val isInteractive = item.run != null || item.url != null
                val clickModifier = if (isInteractive) {
                    Modifier.clickable(role = Role.Button) {
                        val safePrompt = GenUiSafetyFilter.sanitizePromptToRun(item.run)
                        if (safePrompt != null) {
                            onSendPrompt(safePrompt)
                        } else if (item.url != null) {
                            onOpenUrl?.invoke(item.url)
                        }
                    }
                } else {
                    Modifier
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = if (isInteractive) HyloMotion.MinimumTouchTarget else 40.dp)
                        .then(clickModifier)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (listBlock.ranked) {
                            Text(
                                text = "${index + 1}.",
                                style = MaterialTheme.typography.labelMediumEmphasized.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (!item.subtitle.isNullOrBlank()) {
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (!item.rightValue.isNullOrBlank()) {
                            Text(
                                text = item.rightValue,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (item.url != null) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    if (item.barValue != null && item.barMax > 0.0) {
                        LinearProgressIndicator(
                            progress = { (item.barValue / item.barMax).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(HyloShapeTokens.ExtraSmall),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GenUiLegacyTableView(
    table: GenUiBlock.LegacyTable,
    stateHolder: GenUiBoardStateHolder,
) {
    val uiState = stateHolder.currentTableState(table.stateKey)
    val sortedRows = remember(table.rows, uiState.sortColumnIndex, uiState.sortAscending) {
        val sortIdx = uiState.sortColumnIndex
        if (sortIdx == null || sortIdx !in table.columns.indices) {
            table.rows
        } else {
            table.rows.sortedWith { a, b ->
                val av = a.getOrNull(sortIdx).orEmpty()
                val bv = b.getOrNull(sortIdx).orEmpty()
                val an = av.replace(",", "").toDoubleOrNull()
                val bn = bv.replace(",", "").toDoubleOrNull()
                val cmp = if (an != null && bn != null) {
                    an.compareTo(bn)
                } else {
                    av.compareTo(bv, ignoreCase = true)
                }
                if (uiState.sortAscending) cmp else -cmp
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (!table.caption.isNullOrBlank()) {
                Text(
                    text = table.caption,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    table.columns.forEachIndexed { colIndex, colName ->
                        val isSorted = uiState.sortColumnIndex == colIndex
                        Row(
                            modifier = Modifier
                                .widthIn(
                                    min = if (colIndex == 0) 104.dp else 76.dp,
                                    max = if (colIndex == 0) 160.dp else 180.dp,
                                )
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .clickable(role = Role.Button) {
                                    stateHolder.updateTableState(table.stateKey) { prev ->
                                        if (prev.sortColumnIndex == colIndex) {
                                            prev.copy(sortAscending = !prev.sortAscending)
                                        } else {
                                            prev.copy(sortColumnIndex = colIndex, sortAscending = true)
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = colName,
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (isSorted) {
                                Icon(
                                    imageVector = if (uiState.sortAscending) {
                                        Icons.Rounded.ArrowUpward
                                    } else {
                                        Icons.Rounded.ArrowDownward
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                sortedRows.forEachIndexed { rowIndex, row ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    val rowHighlight = table.highlightRow == rowIndex
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .background(
                                if (rowHighlight) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                } else {
                                    Color.Transparent
                                },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        row.forEachIndexed { colIndex, cellText ->
                            val colHighlight = table.highlightColumn == colIndex
                            Text(
                                text = cellText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (rowHighlight || colHighlight) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier
                                    .widthIn(
                                        min = if (colIndex == 0) 104.dp else 76.dp,
                                        max = if (colIndex == 0) 160.dp else 180.dp,
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenUiStructuredTableView(
    table: GenUiBlock.StructuredTable,
    stateHolder: GenUiBoardStateHolder,
    onSendPrompt: (String) -> Unit,
    onOpenUrl: ((String) -> Unit)?,
    palette: GenUiColorPalette = rememberGenUiColorPalette(),
) {
    val uiState = stateHolder.currentTableState(table.stateKey, initialPage = table.initialPage)
    val presentRowKeys = remember(table.rows, table.columns) {
        table.rows.map { GenUiBoardStateHolder.computeStructuredRowKey(it, table.columns) }.toSet()
    }
    val liveSelectedKeys = remember(uiState.selectedRowKeys, presentRowKeys) {
        uiState.selectedRowKeys.intersect(presentRowKeys)
    }

    val filteredAndSortedRows = remember(
        table.rows,
        table.columns,
        uiState.searchQuery,
        uiState.sortColumnIndex,
        uiState.sortAscending,
    ) {
        val query = uiState.searchQuery.trim().lowercase()
        val matching = if (query.isEmpty() || (!table.filterable && !table.interactive)) {
            table.rows
        } else {
            table.rows.filter { row -> structuredRowMatches(row, table.columns, query) }
        }
        val sortIdx = uiState.sortColumnIndex
        val sortCol = sortIdx?.let { table.columns.getOrNull(it) }
        if (sortCol == null) {
            matching
        } else {
            matching.sortedWith { a, b ->
                compareStructuredCells(a.cells[sortCol.id], b.cells[sortCol.id], uiState.sortAscending)
            }
        }
    }

    val totalPages = maxOf(1, ceil(filteredAndSortedRows.size.toDouble() / STRUCTURED_TABLE_PAGE_SIZE).toInt())
    val safePage = uiState.currentPage.coerceIn(1, totalPages)
    val pageRows = remember(filteredAndSortedRows, safePage) {
        val start = (safePage - 1) * STRUCTURED_TABLE_PAGE_SIZE
        val end = minOf(filteredAndSortedRows.size, start + STRUCTURED_TABLE_PAGE_SIZE)
        if (start < end) filteredAndSortedRows.subList(start, end) else emptyList()
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!table.caption.isNullOrBlank()) {
                Text(
                    text = table.caption,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            if (table.filterable || table.interactive) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = { nextQuery ->
                        stateHolder.updateTableState(table.stateKey, table.initialPage) {
                            it.copy(searchQuery = nextQuery, currentPage = 1)
                        }
                    },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.genui_table_filter_placeholder)) },
                    leadingIcon = {
                        Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                    },
                    shape = HyloShapeTokens.Small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("genui_table_search_${table.path}"),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (table.interactive) {
                        Spacer(modifier = Modifier.width(48.dp))
                    }
                    table.columns.forEachIndexed { colIndex, column ->
                        val isSorted = uiState.sortColumnIndex == colIndex
                        Row(
                            modifier = Modifier
                                .widthIn(
                                    min = if (colIndex == 0) 104.dp else 76.dp,
                                    max = if (colIndex == 0) 160.dp else 180.dp,
                                )
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .clickable(role = Role.Button) {
                                    stateHolder.updateTableState(table.stateKey, table.initialPage) { prev ->
                                        if (prev.sortColumnIndex == colIndex) {
                                            prev.copy(sortAscending = !prev.sortAscending)
                                        } else {
                                            prev.copy(sortColumnIndex = colIndex, sortAscending = true)
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = column.label,
                                style = MaterialTheme.typography.labelMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (isSorted) {
                                Icon(
                                    imageVector = if (uiState.sortAscending) {
                                        Icons.Rounded.ArrowUpward
                                    } else {
                                        Icons.Rounded.ArrowDownward
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                pageRows.forEach { row ->
                    val rowKey = GenUiBoardStateHolder.computeStructuredRowKey(row, table.columns)
                    val isChecked = rowKey in liveSelectedKeys
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Row(
                        modifier = Modifier.defaultMinSize(
                            minHeight = if (table.interactive) HyloMotion.MinimumTouchTarget else 44.dp,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (table.interactive) {
                            Box(
                                modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
                                contentAlignment = Alignment.Center,
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = {
                                        stateHolder.updateTableState(table.stateKey, table.initialPage) { prev ->
                                            val updated = if (rowKey in prev.selectedRowKeys) {
                                                prev.selectedRowKeys - rowKey
                                            } else {
                                                prev.selectedRowKeys + rowKey
                                            }
                                            prev.copy(selectedRowKeys = updated)
                                        }
                                    },
                                )
                            }
                        }
                        table.columns.forEachIndexed { colIndex, column ->
                            Box(
                                modifier = Modifier
                                    .widthIn(
                                        min = if (colIndex == 0) 104.dp else 76.dp,
                                        max = if (colIndex == 0) 160.dp else 180.dp,
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                RenderStructuredTableCell(
                                    row = row,
                                    column = column,
                                    palette = palette,
                                    onOpenUrl = onOpenUrl,
                                )
                            }
                        }
                    }
                }
            }

            if (table.aggregates.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (agg in table.aggregates) {
                        val aggVal = computeTableAggregate(filteredAndSortedRows, agg)
                        if (aggVal != null) {
                            Text(
                                text = "${agg.label}: ${GenUiNumberFormatter.formatNumber(aggVal)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (totalPages > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            stateHolder.updateTableState(table.stateKey, table.initialPage) {
                                it.copy(currentPage = (safePage - 1).coerceAtLeast(1))
                            }
                        },
                        enabled = safePage > 1,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text(stringResource(R.string.genui_action_prev))
                    }
                    Text(
                        text = "$safePage / $totalPages",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = {
                            stateHolder.updateTableState(table.stateKey, table.initialPage) {
                                it.copy(currentPage = (safePage + 1).coerceAtMost(totalPages))
                            }
                        },
                        enabled = safePage < totalPages,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text(stringResource(R.string.genui_action_next))
                    }
                }
            }

            if (table.interactive && liveSelectedKeys.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    FilledTonalButton(
                        onClick = {
                            val rawMessage = GenUiBoardStateHolder.buildPickedTableMessage(
                                caption = table.caption,
                                columns = table.columns,
                                rows = table.rows,
                                selectedKeys = liveSelectedKeys,
                            )
                            val safeMessage = GenUiSafetyFilter.sanitizePromptToRun(rawMessage)
                            if (safeMessage != null) {
                                onSendPrompt(safeMessage)
                            }
                        },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag("genui_table_send_selected_${table.path}"),
                    ) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.genui_table_send_selected,
                                liveSelectedKeys.size,
                                liveSelectedKeys.size,
                            ),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RenderStructuredTableCell(
    row: StructuredTableRow,
    column: TableColumnSpec,
    palette: GenUiColorPalette,
    onOpenUrl: ((String) -> Unit)?,
) {
    if (column.kind == TableColumnKind.SOURCES) {
        if (row.sources.isEmpty()) {
            Text(text = "–", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (src in row.sources) {
                    val srcUrl = src.url
                    val clickable = srcUrl != null && onOpenUrl != null
                    Surface(
                        shape = HyloShapeTokens.ExtraSmall,
                        color = if (clickable) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        contentColor = if (clickable) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = if (clickable) {
                            Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .clip(HyloShapeTokens.ExtraSmall)
                                .clickable(role = Role.Button, onClickLabel = "Open source ${src.label}") {
                                    onOpenUrl(srcUrl)
                                }
                        } else {
                            Modifier
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = src.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    textDecoration = if (srcUrl != null) TextDecoration.Underline else TextDecoration.None,
                                ),
                            )
                            if (srcUrl != null) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }
    val cell = row.cells[column.id]
    if (cell == null) {
        Text(text = "–", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val effectiveTone = if (cell.tone != GenUiTone.NEUTRAL) cell.tone else column.tone
    when (column.kind) {
        TableColumnKind.BADGE -> {
            val (bg, fg) = effectiveTone.resolveContainerAndContent(palette)
            Surface(shape = HyloShapeTokens.ExtraSmall, color = bg, contentColor = fg) {
                Text(
                    text = cell.text,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        TableColumnKind.BAR -> {
            val max = column.max ?: 100.0
            val frac = ((cell.numericValue ?: 0.0) / max).toFloat().coerceIn(0f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = cell.text,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LinearProgressIndicator(
                    progress = { frac },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(HyloShapeTokens.ExtraSmall),
                    color = effectiveTone.resolveInk(palette),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
        }
        TableColumnKind.LINK -> {
            val url = cell.url
            Text(
                text = cell.text,
                style = MaterialTheme.typography.bodySmall.copy(
                    textDecoration = if (url != null) TextDecoration.Underline else TextDecoration.None,
                ),
                color = if (url != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = if (url != null && onOpenUrl != null) {
                    Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .clickable(role = Role.Button, onClickLabel = "Open link") { onOpenUrl(url) }
                        .padding(vertical = 12.dp)
                } else {
                    Modifier
                },
            )
        }
        TableColumnKind.NUMBER, TableColumnKind.CURRENCY, TableColumnKind.PERCENT -> {
            Text(
                text = cell.text,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = column.align.toComposeTextAlign() ?: TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        else -> {
            Text(
                text = cell.text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = column.align.toComposeTextAlign(),
            )
        }
    }
}

private fun structuredRowMatches(
    row: StructuredTableRow,
    columns: List<TableColumnSpec>,
    lowerQuery: String,
): Boolean {
    for (col in columns) {
        val cell = row.cells[col.id] ?: continue
        if (cell.text.lowercase().contains(lowerQuery)) return true
        if (cell.numericValue?.toString()?.contains(lowerQuery) == true) return true
    }
    return row.sources.any { it.label.lowercase().contains(lowerQuery) }
}

private fun compareStructuredCells(
    a: StructuredTableCell?,
    b: StructuredTableCell?,
    ascending: Boolean,
): Int {
    if (a == null && b == null) return 0
    if (a == null) return 1
    if (b == null) return -1
    val cmp = if (a.numericValue != null && b.numericValue != null) {
        a.numericValue.compareTo(b.numericValue)
    } else {
        a.text.compareTo(b.text, ignoreCase = true)
    }
    return if (ascending) cmp else -cmp
}

private fun computeTableAggregate(
    rows: List<StructuredTableRow>,
    agg: TableAggregateSpec,
): Double? {
    val nums = rows.mapNotNull { it.cells[agg.columnId]?.numericValue }
    if (agg.op == TableAggregateOp.COUNT) return nums.size.toDouble()
    if (nums.isEmpty()) return null
    return when (agg.op) {
        TableAggregateOp.SUM -> nums.sum()
        TableAggregateOp.AVG -> nums.average()
        TableAggregateOp.MIN -> nums.min()
        TableAggregateOp.MAX -> nums.max()
        TableAggregateOp.COUNT -> nums.size.toDouble()
    }
}

@Composable
internal fun GenUiHeatmapBlockView(
    heatmap: GenUiBlock.Heatmap,
    palette: GenUiColorPalette = rememberGenUiColorPalette(),
) {
    val allNums = remember(heatmap.values) { heatmap.values.flatten().filterNotNull() }
    val minV = remember(allNums) { allNums.minOrNull() ?: 0.0 }
    val maxV = remember(allNums) { allNums.maxOrNull() ?: 1.0 }
    val span = (maxV - minV).takeIf { it > 1e-9 } ?: 1.0

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!heatmap.title.isNullOrBlank()) {
                Text(
                    text = heatmap.title + (heatmap.unit?.let { " ($it)" }.orEmpty()),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Column(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Spacer(modifier = Modifier.width(72.dp))
                    for (colLabel in heatmap.colLabels) {
                        Text(
                            text = colLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(64.dp),
                        )
                    }
                }
                heatmap.rowLabels.forEachIndexed { rIdx, rowLabel ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = rowLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(72.dp),
                        )
                        val rowVals = heatmap.values.getOrNull(rIdx).orEmpty()
                        val heatmapSurfaceBase = MaterialTheme.colorScheme.surfaceContainerLow
                        val heatmapPrimaryFill = MaterialTheme.colorScheme.primary
                        val heatmapOnSurface = MaterialTheme.colorScheme.onSurface
                        val heatmapOnPrimary = MaterialTheme.colorScheme.onPrimary
                        heatmap.colLabels.indices.forEach { cIdx ->
                            val cellVal = rowVals.getOrNull(cIdx)
                            val intensity = cellVal?.let { ((it - minV) / span).toFloat().coerceIn(0.12f, 0.85f) } ?: 0f
                            val (bg, fg) = resolveHeatmapCellColors(
                                intensity = intensity,
                                isNegative = cellVal != null && cellVal < 0.0 && minV < 0.0,
                                isMissing = cellVal == null,
                                surfaceBase = heatmapSurfaceBase,
                                missingFill = MaterialTheme.colorScheme.surfaceContainerHighest,
                                primaryFill = heatmapPrimaryFill,
                                warnFill = palette.warn,
                                onSurface = heatmapOnSurface,
                                onPrimary = heatmapOnPrimary,
                            )
                            Box(
                                modifier = Modifier
                                    .size(width = 64.dp, height = 34.dp)
                                    .clip(HyloShapeTokens.ExtraSmall)
                                    .background(bg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = cellVal?.let(GenUiNumberFormatter::formatNumber) ?: "–",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                    color = fg,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenUiProgressBlockView(
    progress: GenUiBlock.Progress,
    palette: GenUiColorPalette = rememberGenUiColorPalette(),
) {
    val fraction = if (progress.value != null && progress.goal != null && progress.goal > 0.0) {
        (progress.value / progress.goal).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val activeColor = progress.tone.resolveInk(palette)
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val valueText = if (progress.value == null) {
        "no data"
    } else {
        GenUiNumberFormatter.formatWithUnit(GenUiNumberFormatter.formatNumber(progress.value), progress.unit)
    }
    val goalText = if (progress.goal == null) {
        "no data"
    } else {
        GenUiNumberFormatter.formatWithUnit(GenUiNumberFormatter.formatNumber(progress.goal), progress.unit)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = progress.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "$valueText / $goalText" +
                        if (progress.showPercent && progress.value != null && progress.goal != null) {
                            " (${(fraction * 100f).toInt()}%)"
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (progress.shape == ProgressShape.CIRCLE || progress.shape == ProgressShape.DASHBOARD) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.size(76.dp)) {
                        val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
                        val startAngle = if (progress.shape == ProgressShape.DASHBOARD) 135f else -90f
                        val fullSweep = if (progress.shape == ProgressShape.DASHBOARD) 270f else 360f
                        drawArc(
                            color = trackColor,
                            startAngle = startAngle,
                            sweepAngle = fullSweep,
                            useCenter = false,
                            topLeft = Offset(4.dp.toPx(), 4.dp.toPx()),
                            size = Size(size.width - 8.dp.toPx(), size.height - 8.dp.toPx()),
                            style = stroke,
                        )
                        drawArc(
                            color = activeColor,
                            startAngle = startAngle,
                            sweepAngle = fullSweep * fraction,
                            useCenter = false,
                            topLeft = Offset(4.dp.toPx(), 4.dp.toPx()),
                            size = Size(size.width - 8.dp.toPx(), size.height - 8.dp.toPx()),
                            style = stroke,
                        )
                    }
                    Text(
                        text = "${(fraction * 100f).toInt()}%",
                        style = MaterialTheme.typography.labelLargeEmphasized.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            } else {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(HyloShapeTokens.Small),
                    color = activeColor,
                    trackColor = trackColor,
                )
            }

            if (progress.thresholds.isNotEmpty() || progress.segments.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    progress.thresholds.forEach { mark ->
                        val lbl = mark.label ?: GenUiNumberFormatter.formatNumber(mark.at)
                        Text(
                            text = stringResource(R.string.genui_chart_mark_label, lbl),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    progress.segments.forEach { seg ->
                        val amt = GenUiNumberFormatter.formatWithUnit(
                            GenUiNumberFormatter.formatNumber(seg.value),
                            progress.unit,
                        )
                        Text(
                            text = "${seg.label ?: "Part"}: $amt",
                            style = MaterialTheme.typography.labelSmall,
                            color = seg.tone.resolveInk(palette),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GenUiStreakBlockView(
    streak: GenUiBlock.Streak,
    palette: GenUiColorPalette = rememberGenUiColorPalette(),
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocalFireDepartment,
                    contentDescription = null,
                    tint = palette.good,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = streak.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${GenUiNumberFormatter.formatNumber(streak.count.toDouble())} ${streak.unit}",
                    style = MaterialTheme.typography.titleMediumEmphasized.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (streak.week.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    for (day in streak.week) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (day.done) {
                                            palette.goodContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (day.done) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = palette.onGoodContainer,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                            Text(
                                text = day.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun resolveHeatmapCellColors(
    intensity: Float,
    isNegative: Boolean,
    isMissing: Boolean,
    surfaceBase: Color,
    missingFill: Color,
    primaryFill: Color,
    warnFill: Color,
    onSurface: Color,
    onPrimary: Color,
): Pair<Color, Color> {
    if (isMissing) {
        return missingFill to pickAccessibleForeground(missingFill, onSurface, onPrimary)
    }
    val rawFill = if (isNegative) warnFill.copy(alpha = intensity) else primaryFill.copy(alpha = intensity)
    val effectiveBg = rawFill.compositeOver(surfaceBase)
    val fg = pickAccessibleForeground(effectiveBg, onSurface, onPrimary)
    return effectiveBg to fg
}

private fun pickAccessibleForeground(
    background: Color,
    onSurface: Color,
    onPrimary: Color,
): Color {
    val onSurfaceRatio = wcagContrastRatio(background, onSurface)
    if (onSurfaceRatio >= 4.5f) return onSurface
    val onPrimaryRatio = wcagContrastRatio(background, onPrimary)
    if (onPrimaryRatio >= 4.5f) return onPrimary
    return listOf(onSurface, onPrimary, Color.White, Color.Black)
        .maxByOrNull { wcagContrastRatio(background, it) }
        ?: onSurface
}

internal fun wcagContrastRatio(a: Color, b: Color): Float {
    val l1 = a.luminance()
    val l2 = b.luminance()
    val lighter = maxOf(l1, l2)
    val darker = minOf(l1, l2)
    return (lighter + 0.05f) / (darker + 0.05f)
}
