package app.pixelmark.hylo.core.genui.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.genui.R
import app.pixelmark.hylo.core.genui.math.GenUiFormulaEvaluator
import app.pixelmark.hylo.core.genui.model.CalcChartSpec
import app.pixelmark.hylo.core.genui.model.CalcInputSpec
import app.pixelmark.hylo.core.genui.model.ChartKind
import app.pixelmark.hylo.core.genui.model.ChartSeriesSpec
import app.pixelmark.hylo.core.genui.model.ChecklistItemSpec
import app.pixelmark.hylo.core.genui.model.ChecklistItemState
import app.pixelmark.hylo.core.genui.model.FlowDirection
import app.pixelmark.hylo.core.genui.model.FormFieldKind
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.GenUiNumberFormatter
import app.pixelmark.hylo.core.genui.model.ImageSlideSpec
import app.pixelmark.hylo.core.genui.model.KpiFigure
import app.pixelmark.hylo.core.genui.model.SimPileSpec
import app.pixelmark.hylo.core.genui.model.SimViewKind
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.core.genui.state.GenUiBoardStateHolder
import app.pixelmark.hylo.core.genui.state.GenUiFormValue
import app.pixelmark.hylo.core.genui.theme.GenUiColorPalette
import app.pixelmark.hylo.core.genui.theme.rememberGenUiColorPalette
import kotlin.math.roundToInt

@Composable
internal fun GenUiChecklistBlockView(
    checklist: GenUiBlock.Checklist,
    stateHolder: GenUiBoardStateHolder,
    palette: GenUiColorPalette = rememberGenUiColorPalette(),
) {
    val ticks = stateHolder.currentChecklistTicks(checklist)
    val doneCount = ticks.size
    val totalCount = checklist.items.size
    val fraction = if (totalCount > 0) doneCount.toFloat() / totalCount.toFloat() else 0f
    val statusSummary = if (doneCount == totalCount && totalCount > 0) {
        "All done"
    } else {
        "$doneCount of $totalCount done"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!checklist.title.isNullOrBlank()) {
                    Text(
                        text = checklist.title,
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = statusSummary,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                    color = if (doneCount == totalCount) palette.good else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(HyloShapeTokens.ExtraSmall),
                color = if (doneCount == totalCount) palette.good else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )

            var currentGroup: String? = null
            checklist.items.forEachIndexed { index, item ->
                if (!item.group.isNullOrBlank() && item.group != currentGroup) {
                    currentGroup = item.group
                    Text(
                        text = item.group,
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                } else if (item.group.isNullOrBlank()) {
                    currentGroup = null
                }
                val isChecked = index in ticks
                GenUiChecklistRow(
                    item = item,
                    index = index,
                    numbered = checklist.numbered,
                    checked = isChecked,
                    testTag = "genui_checklist_item_${checklist.path}_$index",
                    onToggle = { stateHolder.toggleChecklistItem(checklist, index) },
                )
            }
        }
    }
}

@Composable
private fun GenUiChecklistRow(
    item: ChecklistItemSpec,
    index: Int,
    numbered: Boolean,
    checked: Boolean,
    testTag: String,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .clip(HyloShapeTokens.Small)
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            )
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val prefix = if (numbered) "${index + 1}. " else ""
                Text(
                    text = prefix + item.text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    color = if (checked) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                if (!checked && item.state != null && item.state != ChecklistItemState.PENDING) {
                    val stateWord = when (item.state) {
                        ChecklistItemState.ACTIVE -> "In progress"
                        ChecklistItemState.BLOCKED -> "Blocked"
                        ChecklistItemState.SKIPPED -> "Skipped"
                        ChecklistItemState.PENDING -> ""
                    }
                    if (stateWord.isNotEmpty()) {
                        Surface(
                            shape = HyloShapeTokens.ExtraSmall,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = stateWord,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
            if (!item.note.isNullOrBlank()) {
                Text(
                    text = item.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!item.owner.isNullOrBlank()) {
            Text(
                text = item.owner,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenUiActionsBlockView(
    actions: GenUiBlock.Actions,
    onSendPrompt: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        actions.items.forEachIndexed { idx, action ->
            FilledTonalButton(
                onClick = {
                    GenUiSafetyFilter.sanitizePromptToRun(action.run)?.let(onSendPrompt)
                },
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag("genui_action_btn_${actions.path}_$idx"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = action.label,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    softWrap = true,
                )
            }
        }
    }
}

@Composable
internal fun GenUiTilesBlockView(
    tiles: GenUiBlock.Tiles,
    availableWidth: Dp,
    onSendPrompt: (String) -> Unit,
    onPrefillComposer: ((String) -> Unit)?,
    onOpenUrl: ((String) -> Unit)?,
) {
    val cols = when {
        availableWidth < 360.dp -> if (tiles.items.any { !it.subtitle.isNullOrBlank() }) 1 else 2
        availableWidth >= 600.dp -> minOf(3, tiles.items.size.coerceAtLeast(1))
        else -> minOf(2, tiles.items.size.coerceAtLeast(1))
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!tiles.title.isNullOrBlank()) {
            Text(
                text = tiles.title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        for (rowItems in tiles.items.chunked(cols)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (tile in rowItems) {
                    val actionable = tile.run != null || tile.ask != null || tile.url != null
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .then(
                                if (actionable) {
                                    Modifier.clickable(role = Role.Button) {
                                        val safeRun = GenUiSafetyFilter.sanitizePromptToRun(tile.run)
                                        val safeAsk = GenUiSafetyFilter.sanitizePromptToRun(tile.ask)
                                        when {
                                            safeRun != null -> onSendPrompt(safeRun)
                                            safeAsk != null -> (onPrefillComposer ?: onSendPrompt).invoke(safeAsk)
                                            tile.url != null -> onOpenUrl?.invoke(tile.url)
                                        }
                                    }
                                } else {
                                    Modifier
                                },
                            ),
                        shape = HyloShapeTokens.Medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (!tile.badge.isNullOrBlank()) {
                                Text(
                                    text = tile.badge,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = tile.title,
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (!tile.subtitle.isNullOrBlank()) {
                                Text(
                                    text = tile.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (rowItems.size < cols) {
                    repeat(cols - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenUiFormBlockView(
    form: GenUiBlock.Form,
    stateHolder: GenUiBoardStateHolder,
    onSendPrompt: (String) -> Unit,
) {
    val currentValues = stateHolder.currentFormValues(form)
    val isSent = stateHolder.formSubmitted[form.stateKey] == true
    val canSubmit = stateHolder.canSubmitForm(form)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!form.title.isNullOrBlank()) {
                Text(
                    text = form.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            var lastGroup: String? = null
            for (field in form.fields) {
                if (!field.group.isNullOrBlank() && field.group != lastGroup) {
                    lastGroup = field.group
                    Text(
                        text = field.group,
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = field.label + if (field.required) " *" else "",
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    when (field.kind) {
                        FormFieldKind.TEXT -> {
                            val txt = (currentValues[field.id] as? GenUiFormValue.TextValue)?.text.orEmpty()
                            OutlinedTextField(
                                value = txt,
                                onValueChange = { next ->
                                    stateHolder.updateFormField(form, field.id, GenUiFormValue.TextValue(next))
                                },
                                singleLine = !field.multiline,
                                maxLines = if (field.multiline) 4 else 1,
                                placeholder = field.placeholder?.let { ph -> { Text(ph) } },
                                shape = HyloShapeTokens.Small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = field.label }
                                    .testTag("genui_form_field_${form.id}_${field.id}"),
                            )
                        }

                        FormFieldKind.RADIO -> {
                            val selected = (currentValues[field.id] as? GenUiFormValue.SingleChoice)?.selected
                            Column {
                                for (opt in field.options) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .clickable(role = Role.RadioButton) {
                                                stateHolder.updateFormField(
                                                    form,
                                                    field.id,
                                                    GenUiFormValue.SingleChoice(opt.value),
                                                )
                                            },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        RadioButton(
                                            selected = selected == opt.value,
                                            onClick = null,
                                        )
                                        Column {
                                            Text(text = opt.label, style = MaterialTheme.typography.bodyMedium)
                                            if (!opt.note.isNullOrBlank()) {
                                                Text(
                                                    text = opt.note,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        FormFieldKind.SELECT -> {
                            val selected = (currentValues[field.id] as? GenUiFormValue.SingleChoice)?.selected
                            var menuOpen by remember { mutableStateOf(false) }
                            val selectedLabel = field.options.firstOrNull { it.value == selected }?.label
                                ?: "Select..."
                            Box {
                                OutlinedButton(
                                    onClick = { menuOpen = true },
                                    shape = HyloShapeTokens.Small,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag("genui_form_select_${form.id}_${field.id}"),
                                ) {
                                    Text(text = selectedLabel, modifier = Modifier.weight(1f))
                                }
                                HyloSegmentedDropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                ) {
                                    for (opt in field.options) {
                                        HyloSegmentedMenuItem(
                                            text = opt.label,
                                            onClick = {
                                                stateHolder.updateFormField(
                                                    form,
                                                    field.id,
                                                    GenUiFormValue.SingleChoice(opt.value),
                                                )
                                                menuOpen = false
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        FormFieldKind.CHECKBOX -> {
                            val selectedList = (currentValues[field.id] as? GenUiFormValue.MultiChoice)
                                ?.selected
                                .orEmpty()
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (opt in field.options) {
                                    val isOn = opt.value in selectedList
                                    FilterChip(
                                        selected = isOn,
                                        onClick = {
                                            val updated = if (isOn) {
                                                selectedList - opt.value
                                            } else {
                                                selectedList + opt.value
                                            }
                                            stateHolder.updateFormField(
                                                form,
                                                field.id,
                                                GenUiFormValue.MultiChoice(updated),
                                            )
                                        },
                                        label = { Text(opt.label) },
                                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                    )
                                }
                            }
                        }

                        FormFieldKind.SLIDER -> {
                            val safeMin = if (field.min.isFinite()) field.min.toFloat() else 0f
                            val safeMax = if (field.max.isFinite() && field.max > field.min) {
                                field.max.toFloat()
                            } else {
                                safeMin + 100f
                            }
                            val rawNum = (currentValues[field.id] as? GenUiFormValue.SliderNumber)?.number
                                ?: field.initialNumber
                            val safeVal = if (rawNum.isFinite()) {
                                rawNum.toFloat().coerceIn(safeMin, safeMax)
                            } else {
                                safeMin
                            }
                            val formattedSliderValue = GenUiNumberFormatter.formatWithUnit(
                                GenUiNumberFormatter.formatNumber(safeVal.toDouble()),
                                field.unit,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Slider(
                                    value = safeVal,
                                    onValueChange = { raw ->
                                        val snapped = snapSliderValue(raw.toDouble(), field.min, field.max, field.step)
                                        stateHolder.updateFormField(
                                            form,
                                            field.id,
                                            GenUiFormValue.SliderNumber(snapped),
                                        )
                                    },
                                    valueRange = safeMin..safeMax,
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .semantics {
                                            contentDescription = field.label
                                            stateDescription = formattedSliderValue
                                        },
                                )
                                Text(
                                    text = formattedSliderValue,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        val rawMessage = stateHolder.buildFormSubmissionMessage(form)
                        val safeMessage = GenUiSafetyFilter.sanitizePromptToRun(rawMessage)
                        if (safeMessage != null) {
                            stateHolder.markFormSubmitted(form)
                            onSendPrompt(safeMessage)
                        }
                    },
                    enabled = canSubmit,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("genui_form_submit_${form.id}"),
                ) {
                    Text(
                        text = if (isSent) stringResource(R.string.genui_form_sent) else form.submitLabel,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }
        }
    }
}

@Composable
internal fun GenUiCalculatorBlockView(
    calculator: GenUiBlock.Calculator,
    stateHolder: GenUiBoardStateHolder,
    isExpanded: Boolean,
    palette: GenUiColorPalette = rememberGenUiColorPalette(),
) {
    val inputMap = stateHolder.currentCalculatorInputs(calculator.stateKey, calculator.inputs)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!calculator.title.isNullOrBlank()) {
                Text(
                    text = calculator.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (calculator.outputs.isNotEmpty()) {
                val outputFigures = remember(calculator.outputs, inputMap) {
                    calculator.outputs.map { outSpec ->
                        val evaluated = GenUiFormulaEvaluator.evaluate(outSpec.formula, inputMap)
                        val display = evaluated?.let {
                            GenUiNumberFormatter.formatWithUnit(GenUiNumberFormatter.formatNumber(it), outSpec.unit)
                        } ?: "–"
                        KpiFigure(
                            label = outSpec.label,
                            displayValue = display,
                            numericValue = evaluated,
                            unit = outSpec.unit,
                        )
                    }
                }
                for (rowItems in outputFigures.chunked(2)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (fig in rowItems) {
                            GenUiKpiFigureCard(
                                figure = fig,
                                palette = palette,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            for (spec in calculator.inputs) {
                val currentVal = inputMap[spec.id] ?: spec.initialValue
                GenUiParameterSliderRow(
                    spec = spec,
                    currentValue = currentVal,
                    testTag = "genui_calc_slider_${calculator.path}_${spec.id}",
                    onValueChange = { next ->
                        stateHolder.updateCalculatorInput(
                            stateKey = calculator.stateKey,
                            specs = calculator.inputs,
                            inputId = spec.id,
                            newValue = next,
                        )
                    },
                )
            }

            val chartSpec = calculator.chart
            if (chartSpec != null) {
                val parsedChartFormulas = remember(chartSpec) {
                    preparseCalcChartFormulas(chartSpec)
                }
                val liveChart = remember(chartSpec, parsedChartFormulas, inputMap) {
                    evaluateLiveCalculatorChart(
                        spec = chartSpec,
                        inputs = inputMap,
                        parentPath = calculator.path,
                        parsedFormulas = parsedChartFormulas,
                    )
                }
                if (liveChart != null) {
                    GenUiChartBlockView(
                        chart = liveChart,
                        isExpanded = isExpanded,
                        palette = palette,
                    )
                }
            }
        }
    }
}

@Composable
private fun GenUiParameterSliderRow(
    spec: CalcInputSpec,
    currentValue: Double,
    testTag: String,
    onValueChange: (Double) -> Unit,
) {
    val formattedValue = GenUiNumberFormatter.formatWithUnit(
        GenUiNumberFormatter.formatNumber(currentValue),
        spec.unit,
    )
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = spec.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                shape = HyloShapeTokens.ExtraSmall,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = formattedValue,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        val safeMin = if (spec.min.isFinite()) spec.min.toFloat() else 0f
        val safeMax = if (spec.max.isFinite() && spec.max > spec.min) spec.max.toFloat() else safeMin + 100f
        val safeValue = if (currentValue.isFinite()) currentValue.toFloat().coerceIn(safeMin, safeMax) else safeMin
        Slider(
            value = safeValue,
            onValueChange = { raw ->
                onValueChange(snapSliderValue(raw.toDouble(), spec.min, spec.max, spec.step))
            },
            valueRange = safeMin..safeMax,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .semantics {
                    contentDescription = spec.label
                    stateDescription = formattedValue
                }
                .testTag(testTag),
        )
    }
}

internal fun snapSliderValue(
    raw: Double,
    min: Double,
    max: Double,
    step: Double,
): Double {
    if (!min.isFinite() || !max.isFinite() || max <= min) {
        return if (min.isFinite()) min else 0.0
    }
    if (raw == Double.POSITIVE_INFINITY) return max
    if (!raw.isFinite()) return min
    if (!step.isFinite() || step <= 0.0) return raw.coerceIn(min, max)
    val ratio = (raw - min) / step
    if (!ratio.isFinite()) return raw.coerceIn(min, max)
    val steps = kotlin.math.round(ratio)
    val snapped = min + steps * step
    return if (snapped.isFinite()) snapped.coerceIn(min, max) else raw.coerceIn(min, max)
}

internal data class ParsedCalcChartFormulas(
    val fromAst: GenUiFormulaEvaluator.FormulaAst?,
    val toAst: GenUiFormulaEvaluator.FormulaAst?,
    val stepAst: GenUiFormulaEvaluator.FormulaAst?,
    val seriesAsts: List<GenUiFormulaEvaluator.FormulaAst?>,
)

internal fun preparseCalcChartFormulas(spec: CalcChartSpec): ParsedCalcChartFormulas =
    ParsedCalcChartFormulas(
        fromAst = GenUiFormulaEvaluator.parseOrNull(spec.fromExpr),
        toAst = GenUiFormulaEvaluator.parseOrNull(spec.toExpr),
        stepAst = GenUiFormulaEvaluator.parseOrNull(spec.stepExpr),
        seriesAsts = spec.series.map { GenUiFormulaEvaluator.parseOrNull(it.formula) },
    )

internal fun evaluateLiveCalculatorChart(
    spec: CalcChartSpec,
    inputs: Map<String, Double>,
    parentPath: String,
    parsedFormulas: ParsedCalcChartFormulas = preparseCalcChartFormulas(spec),
): GenUiBlock.Chart? {
    val budget = GenUiFormulaEvaluator.OperationBudget(10_000)
    val fromAst = parsedFormulas.fromAst ?: return null
    val toAst = parsedFormulas.toAst ?: return null
    val stepAst = parsedFormulas.stepAst ?: return null
    val from = GenUiFormulaEvaluator.evaluate(fromAst, inputs, budget) ?: return null
    val to = GenUiFormulaEvaluator.evaluate(toAst, inputs, budget) ?: return null
    val step = GenUiFormulaEvaluator.evaluate(stepAst, inputs, budget)?.takeIf { it > 0.0 } ?: return null
    if (to < from) return null

    val xPoints = mutableListOf<Double>()
    var cursor = from
    while (cursor <= to + 1e-9 && xPoints.size < 120) {
        xPoints += cursor
        cursor += step
    }
    if (xPoints.isEmpty()) return null

    val xLabels = xPoints.map { xVal ->
        val formatted = GenUiNumberFormatter.formatNumber(xVal)
        spec.labelTemplate?.replace("{${spec.xVarName}}", formatted) ?: formatted
    }
    val varsWithX = HashMap<String, Double>(inputs.size + 1).apply { putAll(inputs) }
    val series = spec.series.mapIndexed { index, sFormula ->
        val seriesAst = parsedFormulas.seriesAsts.getOrNull(index)
        val data = if (seriesAst == null) {
            List<Double?>(xPoints.size) { null }
        } else {
            xPoints.map { xVal ->
                varsWithX[spec.xVarName] = xVal
                GenUiFormulaEvaluator.evaluate(seriesAst, varsWithX, budget)
            }
        }
        ChartSeriesSpec(name = sFormula.name, data = data)
    }
    if (series.all { s -> s.data.all { it == null } }) return null

    return GenUiBlock.Chart(
        title = null,
        kind = spec.kind,
        unit = spec.unit,
        xLabels = xLabels,
        series = series,
        path = "$parentPath.chart",
    )
}

@Composable
internal fun GenUiSimulateBlockView(
    simulate: GenUiBlock.Simulate,
    stateHolder: GenUiBoardStateHolder,
    isExpanded: Boolean,
    palette: GenUiColorPalette = rememberGenUiColorPalette(),
) {
    val sliderValues = stateHolder.currentCalculatorInputs(simulate.stateKey, simulate.inputs)
    val totalSteps = remember(simulate.timeAxis) {
        val count = (simulate.timeAxis.to / simulate.timeAxis.step).toInt().coerceIn(1, 200)
        count
    }
    val currentStep = (stateHolder.simulateStepIndices[simulate.stateKey] ?: totalSteps).coerceIn(0, totalSteps)
    val isPlaying = stateHolder.simulatePlaying[simulate.stateKey] == true

    LaunchedEffect(isPlaying, simulate.stateKey, totalSteps) {
        if (!isPlaying) return@LaunchedEffect
        val frameDelayMs = (120.0 / simulate.timeAxis.speed).toLong().coerceIn(40L, 400L)
        while (stateHolder.simulatePlaying[simulate.stateKey] == true) {
            delay(frameDelayMs)
            val idx = stateHolder.simulateStepIndices[simulate.stateKey] ?: 0
            if (idx >= totalSteps) {
                stateHolder.simulatePlaying[simulate.stateKey] = false
            } else {
                stateHolder.simulateStepIndices[simulate.stateKey] = idx + 1
            }
        }
    }

    val currentT = currentStep * simulate.timeAxis.step
    val baseVars = remember(simulate.fixedValues, sliderValues) {
        simulate.fixedValues + sliderValues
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
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = simulate.title ?: "Simulation",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        if (!isPlaying && currentStep >= totalSteps) {
                            stateHolder.simulateStepIndices[simulate.stateKey] = 0
                        }
                        stateHolder.simulatePlaying[simulate.stateKey] = !isPlaying
                    },
                    modifier = Modifier.size(HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(
                            if (isPlaying) R.string.genui_sim_pause_cd else R.string.genui_sim_play_cd,
                        ),
                    )
                }
            }

            val parsedPileAsts = remember(simulate.piles) {
                preparseSimulatePileFormulas(simulate.piles)
            }
            // Evaluated once per (sliders, step) change rather than on every recomposition, and laid
            // out two per row like the calculator so phones keep readable figures.
            val pileValues = remember(simulate, parsedPileAsts, baseVars, currentT) {
                evaluateSimulatePileValues(
                    piles = simulate.piles,
                    parsedPileAsts = parsedPileAsts,
                    baseVars = baseVars,
                    timeVarName = simulate.timeAxis.varName,
                    currentT = currentT,
                )
            }
            val pileFigures = remember(pileValues, simulate.unit) {
                pileValues.map { (pile, v) ->
                    KpiFigure(
                        label = pile.name,
                        displayValue = v?.let {
                            GenUiNumberFormatter.formatWithUnit(GenUiNumberFormatter.formatNumber(it), simulate.unit)
                        } ?: "–",
                        numericValue = v,
                        unit = simulate.unit,
                    )
                }
            }
            for (rowFigures in pileFigures.chunked(2)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (fig in rowFigures) {
                        GenUiKpiFigureCard(
                            figure = fig,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowFigures.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            for (spec in simulate.inputs) {
                GenUiParameterSliderRow(
                    spec = spec,
                    currentValue = sliderValues[spec.id] ?: spec.initialValue,
                    testTag = "genui_sim_slider_${simulate.path}_${spec.id}",
                    onValueChange = { next ->
                        stateHolder.updateCalculatorInput(simulate.stateKey, simulate.inputs, spec.id, next)
                    },
                )
            }

            if (simulate.viewKind == SimViewKind.DOTS) {
                GenUiSimulateDotsView(
                    simulate = simulate,
                    pileValues = pileValues,
                    currentT = currentT,
                    palette = palette,
                )
            } else {
                val simChart = remember(simulate, parsedPileAsts, baseVars, currentStep) {
                    evaluateSimulateChart(
                        simulate = simulate,
                        parsedPileAsts = parsedPileAsts,
                        baseVars = baseVars,
                        currentStep = currentStep,
                    )
                }
                GenUiChartBlockView(
                    chart = simChart,
                    isExpanded = isExpanded,
                    palette = palette,
                )
            }
        }
    }
}

internal fun preparseSimulatePileFormulas(
    piles: List<SimPileSpec>,
): List<GenUiFormulaEvaluator.FormulaAst?> =
    piles.map { GenUiFormulaEvaluator.parseOrNull(it.formula) }

internal fun evaluateSimulatePileValues(
    piles: List<SimPileSpec>,
    parsedPileAsts: List<GenUiFormulaEvaluator.FormulaAst?>,
    baseVars: Map<String, Double>,
    timeVarName: String,
    currentT: Double,
): List<Pair<SimPileSpec, Double?>> {
    val varsWithT = HashMap<String, Double>(baseVars.size + 1).apply {
        putAll(baseVars)
        put(timeVarName, currentT)
    }
    return piles.mapIndexed { index, pile ->
        val ast = parsedPileAsts.getOrNull(index)
        val value = if (ast == null) {
            null
        } else {
            GenUiFormulaEvaluator.evaluate(ast, varsWithT)
        }
        pile to value
    }
}

internal fun evaluateSimulateChart(
    simulate: GenUiBlock.Simulate,
    parsedPileAsts: List<GenUiFormulaEvaluator.FormulaAst?>,
    baseVars: Map<String, Double>,
    currentStep: Int,
): GenUiBlock.Chart {
    val maxStepShown = currentStep.coerceAtLeast(1)
    val sampleStride = (maxStepShown / 40).coerceAtLeast(1)
    val stepIndices = (0..maxStepShown step sampleStride).toList()
    val xLabels = stepIndices.map { idx ->
        GenUiNumberFormatter.formatWithUnit(
            GenUiNumberFormatter.formatNumber(idx * simulate.timeAxis.step),
            simulate.timeAxis.unit,
        )
    }
    val varsWithT = HashMap<String, Double>(baseVars.size + 1).apply { putAll(baseVars) }
    val series = simulate.piles.mapIndexed { index, pile ->
        val ast = parsedPileAsts.getOrNull(index)
        val data = if (ast == null) {
            List<Double?>(stepIndices.size) { null }
        } else {
            stepIndices.map { idx ->
                varsWithT[simulate.timeAxis.varName] = idx * simulate.timeAxis.step
                GenUiFormulaEvaluator.evaluate(ast, varsWithT)
            }
        }
        ChartSeriesSpec(name = pile.name, data = data)
    }
    return GenUiBlock.Chart(
        title = null,
        kind = ChartKind.LINE,
        unit = simulate.unit,
        xLabels = xLabels,
        series = series,
        path = "${simulate.path}.simchart",
    )
}

@Composable
private fun GenUiSimulateDotsView(
    simulate: GenUiBlock.Simulate,
    pileValues: List<Pair<SimPileSpec, Double?>>,
    currentT: Double,
    palette: GenUiColorPalette,
) {
    val maxVal = pileValues.mapNotNull { it.second?.takeIf { v -> v.isFinite() && v > 0.0 } }.maxOrNull() ?: 0.0
    val effectivePerDot = simulate.perDot?.takeIf { it > 0.0 }
        ?: if (maxVal > 60.0) kotlin.math.ceil(maxVal / 60.0) else 1.0
    val dotCounts = remember(pileValues, effectivePerDot) {
        pileValues.map { (_, v) ->
            if (v == null || !v.isFinite() || v <= 0.0) 0 else (v / effectivePerDot).roundToInt().coerceIn(0, 120)
        }
    }
    val timeText = GenUiNumberFormatter.formatWithUnit(
        GenUiNumberFormatter.formatNumber(currentT),
        simulate.timeAxis.unit,
    )

    Surface(
        shape = HyloShapeTokens.Small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("genui_sim_dots_${simulate.path}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = simulate.startLabel ?: "t = $timeText",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        R.string.genui_sim_dot_scale,
                        GenUiNumberFormatter.formatWithUnit(
                            GenUiNumberFormatter.formatNumber(effectivePerDot),
                            simulate.unit,
                        ),
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            pileValues.forEachIndexed { idx, (pile, _) ->
                val count = dotCounts.getOrNull(idx) ?: 0
                val dotColor = palette.seriesColor(idx)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = pile.name + (pile.adds?.let { " ($it)" }.orEmpty()),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = pluralStringResource(R.plurals.genui_sim_dots_count, count, count),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = dotColor,
                        )
                    }
                    val colsPerRow = 15
                    val rows = ((count + colsPerRow - 1) / colsPerRow).coerceAtLeast(1)
                    androidx.compose.foundation.Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((rows * 12).dp),
                    ) {
                        val r = 4.dp.toPx()
                        val pitch = 12.dp.toPx()
                        for (d in 0 until count) {
                            val row = d / colsPerRow
                            val col = d % colsPerRow
                            drawCircle(
                                color = dotColor,
                                radius = r,
                                center = Offset(col * pitch + r, row * pitch + r),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GenUiTimelineBlockView(timeline: GenUiBlock.Timeline) {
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!timeline.title.isNullOrBlank()) {
                Text(
                    text = timeline.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            for (group in timeline.groups) {
                if (!group.label.isNullOrBlank()) {
                    Text(
                        text = group.label,
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                for (stop in group.items) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        if (!stop.time.isNullOrBlank()) {
                            Text(
                                text = stop.time,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(52.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(top = 5.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stop.title + (stop.place?.let { " · $it" }.orEmpty()),
                                style = MaterialTheme.typography.bodyMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (!stop.note.isNullOrBlank()) {
                                Text(
                                    text = stop.note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GenUiCalendarBlockView(
    calendar: GenUiBlock.Calendar,
    onSendPrompt: (String) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = calendar.formattedDate,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (calendar.ask != null) {
                    FilledTonalButton(
                        onClick = { GenUiSafetyFilter.sanitizePromptToRun(calendar.ask)?.let(onSendPrompt) },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text(
                            text = stringResource(R.string.genui_ask_about_day),
                            style = MaterialTheme.typography.labelMediumEmphasized,
                        )
                    }
                }
            }
            if (calendar.week.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    for (day in calendar.week) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = day.dayShort,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Surface(
                                shape = CircleShape,
                                color = if (day.isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = day.dayNumber,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                        color = if (day.isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (calendar.events.isEmpty()) {
                Text(
                    text = stringResource(R.string.genui_nothing_planned),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                for (ev in calendar.events) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = ev.start + (ev.end?.let { "–$it" }.orEmpty()),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = ev.title + (ev.place?.let { " · $it" }.orEmpty()),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GenUiUpNextBlockView(
    upNext: GenUiBlock.UpNext,
    onSendPrompt: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = upNext.title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(upNext.items) { _, item ->
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .width(184.dp)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .then(
                            if (item.ask != null) {
                                Modifier.clickable(role = Role.Button) {
                                    GenUiSafetyFilter.sanitizePromptToRun(item.ask)?.let(onSendPrompt)
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = item.dateLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!item.timeOrAmount.isNullOrBlank()) {
                            Text(
                                text = item.timeOrAmount,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GenUiWeatherBlockView(weather: GenUiBlock.Weather) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WbSunny,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = "${weather.temp.roundToInt()}°${weather.unit.orEmpty()}",
                style = MaterialTheme.typography.headlineSmallEmphasized.copy(fontFamily = HyloMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (!weather.condition.isNullOrBlank()) {
                        stringResource(R.string.genui_weather_condition_in_place, weather.condition, weather.place)
                    } else {
                        weather.place
                    },
                    style = MaterialTheme.typography.bodyMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (weather.high != null || weather.low != null) {
                    val hiLo = when {
                        weather.high != null && weather.low != null -> stringResource(
                            R.string.genui_weather_high_low,
                            weather.high.roundToInt(),
                            weather.low.roundToInt(),
                        )
                        weather.high != null -> stringResource(R.string.genui_weather_high, weather.high.roundToInt())
                        else -> stringResource(R.string.genui_weather_low, weather.low!!.roundToInt())
                    }
                    Text(
                        text = hiLo,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenUiFlowBlockView(
    flow: GenUiBlock.Flow,
    allBlocksOnBoard: List<GenUiBlock>,
    stateHolder: GenUiBoardStateHolder,
) {
    val linkedSteps = remember(allBlocksOnBoard, flow.id) {
        flow.id?.let { findLinkedStepsBlock(allBlocksOnBoard, it) }
    }
    val activeStepIdx = linkedSteps?.let { stateHolder.activeStepIndices[it.stateKey] ?: 0 }
    val litNodeId = linkedSteps?.items?.getOrNull(activeStepIdx ?: 0)?.targetNodeId
        ?: stateHolder.selectedFlowNodeIds[flow.stateKey]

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
            if (!flow.title.isNullOrBlank()) {
                Text(
                    text = flow.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (flow.direction == FlowDirection.DOWN) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    flow.nodes.forEach { node ->
                        FlowNodeChipCard(
                            label = node.label,
                            holds = node.holds.map { it.text },
                            isHighlighted = node.id == litNodeId,
                            onClick = {
                                val current = stateHolder.selectedFlowNodeIds[flow.stateKey]
                                stateHolder.selectedFlowNodeIds[flow.stateKey] =
                                    if (current == node.id) null else node.id
                            },
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    flow.nodes.forEachIndexed { idx, node ->
                        if (idx > 0) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        FlowNodeChipCard(
                            label = node.label,
                            holds = node.holds.map { it.text },
                            isHighlighted = node.id == litNodeId,
                            onClick = {
                                val current = stateHolder.selectedFlowNodeIds[flow.stateKey]
                                stateHolder.selectedFlowNodeIds[flow.stateKey] =
                                    if (current == node.id) null else node.id
                            },
                        )
                    }
                }
            }

            val selectedNote = flow.nodes.firstOrNull { it.id == litNodeId }?.note
            if (!selectedNote.isNullOrBlank()) {
                Text(
                    text = selectedNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun findLinkedStepsBlock(
    blocks: List<GenUiBlock>,
    flowId: String,
): GenUiBlock.Steps? {
    for (block in blocks) {
        when (block) {
            is GenUiBlock.Steps -> if (block.targetFlowId == flowId) return block
            is GenUiBlock.Section -> findLinkedStepsBlock(block.children, flowId)?.let { return it }
            is GenUiBlock.Row -> findLinkedStepsBlock(block.children, flowId)?.let { return it }
            is GenUiBlock.Columns -> findLinkedStepsBlock(block.children, flowId)?.let { return it }
            is GenUiBlock.Grid -> findLinkedStepsBlock(block.children, flowId)?.let { return it }
            is GenUiBlock.Tabs -> {
                for (tab in block.tabs) {
                    findLinkedStepsBlock(tab.children, flowId)?.let { return it }
                }
            }
            else -> Unit
        }
    }
    return null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowNodeChipCard(
    label: String,
    holds: List<String>,
    isHighlighted: Boolean,
    onClick: () -> Unit,
) {
    // Colour changes ride the effects spring (no overshoot); the border width rides the spatial one.
    val containerColor by animateColorAsState(
        targetValue = if (isHighlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = HyloMotion.effectsFast(),
        label = "flowNodeContainer",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isHighlighted) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = HyloMotion.effectsFast(),
        label = "flowNodeBorder",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isHighlighted) 1.5.dp else 1.dp,
        animationSpec = HyloMotion.spatialDefault(),
        label = "flowNodeBorderWidth",
    )
    Surface(
        shape = HyloShapeTokens.Small,
        color = containerColor,
        border = BorderStroke(
            width = borderWidth,
            color = borderColor,
        ),
        modifier = Modifier
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMediumEmphasized,
                color = if (isHighlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            if (holds.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (chip in holds) {
                        Text(
                            text = chip,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GenUiStepsBlockView(
    steps: GenUiBlock.Steps,
    stateHolder: GenUiBoardStateHolder,
) {
    if (steps.items.isEmpty()) return
    val activeIdx = (stateHolder.activeStepIndices[steps.stateKey] ?: 0)
        .coerceIn(0, steps.items.lastIndex)
    val currentStep = steps.items[activeIdx]

    Surface(
        modifier = Modifier.fillMaxWidth(),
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = steps.title ?: stringResource(R.string.genui_walkthrough_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.genui_step_progress, activeIdx + 1, steps.items.size),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = currentStep.title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!currentStep.text.isNullOrBlank()) {
                GenUiInlineText(
                    text = currentStep.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                OutlinedButton(
                    onClick = {
                        stateHolder.activeStepIndices[steps.stateKey] = (activeIdx - 1).coerceAtLeast(0)
                    },
                    enabled = activeIdx > 0,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.genui_action_back))
                }
                FilledTonalButton(
                    onClick = {
                        stateHolder.activeStepIndices[steps.stateKey] =
                            (activeIdx + 1).coerceAtMost(steps.items.lastIndex)
                    },
                    enabled = activeIdx < steps.items.lastIndex,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.genui_action_next))
                }
            }
        }
    }
}

@Composable
internal fun GenUiLayersBlockView(
    layers: GenUiBlock.Layers,
    stateHolder: GenUiBoardStateHolder,
) {
    if (layers.layers.isEmpty()) return
    val activeIdx = (stateHolder.selectedLayerIndices[layers.stateKey] ?: 0)
        .coerceIn(0, layers.layers.lastIndex)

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
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!layers.title.isNullOrBlank()) {
                Text(
                    text = layers.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (!layers.caption.isNullOrBlank()) {
                Text(
                    text = layers.caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            layers.layers.forEachIndexed { idx, slab ->
                val isSelected = idx == activeIdx
                Surface(
                    shape = HyloShapeTokens.Small,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .clickable(role = Role.Button) {
                            stateHolder.selectedLayerIndices[layers.stateKey] = idx
                        },
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = "${idx + 1}. ${slab.label}",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                        if (isSelected && !slab.note.isNullOrBlank()) {
                            Text(
                                text = slab.note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GenUiFlipBlockView(
    flip: GenUiBlock.Flip,
    stateHolder: GenUiBoardStateHolder,
) {
    val flippedSet = stateHolder.flippedCards[flip.stateKey].orEmpty()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!flip.title.isNullOrBlank()) {
            Text(
                text = flip.title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        flip.cards.forEachIndexed { idx, card ->
            val isFlipped = idx in flippedSet
            Surface(
                shape = HyloShapeTokens.Medium,
                color = if (isFlipped) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 72.dp)
                    .clickable(role = Role.Button) {
                        val next = if (isFlipped) flippedSet - idx else flippedSet + idx
                        stateHolder.flippedCards[flip.stateKey] = next
                    },
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (isFlipped) R.string.genui_flip_answer else R.string.genui_flip_question,
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = if (isFlipped) card.back else card.front,
                        style = MaterialTheme.typography.bodyMediumEmphasized,
                        color = if (isFlipped) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun GenUiImagesBlockView(imagesBlock: GenUiBlock.Images) {
    var activeLightboxSlide by remember { mutableStateOf<ImageSlideSpec?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!imagesBlock.title.isNullOrBlank()) {
            Text(
                text = imagesBlock.title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(imagesBlock.images) { _, slide ->
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .width(196.dp)
                        .clickable(role = Role.Button) { activeLightboxSlide = slide },
                ) {
                    Column {
                        AsyncImage(
                            model = slide.url,
                            contentDescription = slide.alt ?: slide.caption ?: "Photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp),
                        )
                        if (!slide.caption.isNullOrBlank() || !slide.source.isNullOrBlank()) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                if (!slide.caption.isNullOrBlank()) {
                                    Text(
                                        text = slide.caption,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!slide.source.isNullOrBlank()) {
                                    Text(
                                        text = slide.source,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val openSlide = activeLightboxSlide
    if (openSlide != null) {
        GenUiImageLightboxDialog(
            slide = openSlide,
            onDismiss = { activeLightboxSlide = null },
        )
    }
}

@Composable
private fun GenUiImageLightboxDialog(
    slide: ImageSlideSpec,
    onDismiss: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = slide.url,
                    contentDescription = slide.alt ?: slide.caption ?: stringResource(R.string.genui_expanded_photo_cd),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 4f)
                                offset = if (scale > 1f) offset + pan else Offset.Zero
                            }
                        }
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y,
                        ),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .size(HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.genui_close_photo_cd),
                    )
                }
            }
        }
    }
}
