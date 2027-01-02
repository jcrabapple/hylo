package app.pixelmark.hylo.core.genui.state

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import app.pixelmark.hylo.core.genui.model.CalcInputSpec
import app.pixelmark.hylo.core.genui.model.FormFieldKind
import app.pixelmark.hylo.core.genui.model.FormFieldSpec
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.GenUiNumberFormatter
import app.pixelmark.hylo.core.genui.model.ParsedGenUiBoard
import app.pixelmark.hylo.core.genui.model.StructuredTableRow
import app.pixelmark.hylo.core.genui.model.TableColumnKind
import app.pixelmark.hylo.core.genui.model.TableColumnSpec
import app.pixelmark.hylo.core.protocol.GenUiVersionEntry

@Immutable
sealed interface GenUiBoardLoadState {
    data object Loading : GenUiBoardLoadState

    @Immutable
    data class Ready(
        val board: ParsedGenUiBoard,
        val latestVersion: Int = board.version,
        val viewingVersion: Int? = null,
        val availableVersions: List<GenUiVersionEntry> = emptyList(),
        val isUpdatedInPlace: Boolean = board.version > 1,
        val isRefreshing: Boolean = false,
    ) : GenUiBoardLoadState {
        val displayedVersion: Int
            get() = viewingVersion ?: board.version
    }

    @Immutable
    data class MarkdownFallback(
        val markdown: String,
        val version: Int = 1,
        val viewingVersion: Int? = null,
        val availableVersions: List<GenUiVersionEntry> = emptyList(),
        val isRefreshing: Boolean = false,
    ) : GenUiBoardLoadState

    @Immutable
    data class Unavailable(
        val message: String = "Board unavailable",
        val isRetrying: Boolean = false,
    ) : GenUiBoardLoadState
}

@Immutable
sealed interface GenUiFormValue {
    @Immutable
    data class TextValue(val text: String) : GenUiFormValue

    @Immutable
    data class SingleChoice(val selected: String?) : GenUiFormValue

    @Immutable
    data class MultiChoice(val selected: List<String>) : GenUiFormValue

    @Immutable
    data class SliderNumber(val number: Double) : GenUiFormValue
}

@Immutable
data class GenUiTableUiState(
    val searchQuery: String = "",
    val sortColumnIndex: Int? = null,
    val sortAscending: Boolean = true,
    val currentPage: Int = 1,
    val selectedRowKeys: Set<String> = emptySet(),
)

/**
 * Shared live interactive state holder for a single GenUI board address (`W2-D7`).
 *
 * Mounted inline views and the Full-Screen Expand dialog read and mutate this exact instance so
 * checklist ticks, calculator slider positions, active tabs, expanded sections, form drafts,
 * table search/sort/page/picks, walkthrough steps, and flipped cards survive expand/collapse and
 * Living Board refreshes seamlessly.
 */
@Stable
class GenUiBoardStateHolder(
    val blockId: String,
    private val onScheduleStatePut: (JsonObject) -> Unit,
) {
    private val _loadState = MutableStateFlow<GenUiBoardLoadState>(GenUiBoardLoadState.Loading)
    val loadState: StateFlow<GenUiBoardLoadState> = _loadState.asStateFlow()

    private val _isExpandedFullScreen = MutableStateFlow(false)
    val isExpandedFullScreen: StateFlow<Boolean> = _isExpandedFullScreen.asStateFlow()

    val checklistTicks: SnapshotStateMap<String, Set<Int>> = mutableStateMapOf()
    val activeTabs: SnapshotStateMap<String, Int> = mutableStateMapOf()
    val expandedSections: SnapshotStateMap<String, Boolean> = mutableStateMapOf()
    val calculatorValues: SnapshotStateMap<String, Map<String, Double>> = mutableStateMapOf()
    val simulateStepIndices: SnapshotStateMap<String, Int> = mutableStateMapOf()
    val simulatePlaying: SnapshotStateMap<String, Boolean> = mutableStateMapOf()
    val formDrafts: SnapshotStateMap<String, Map<String, GenUiFormValue>> = mutableStateMapOf()
    val formSubmitted: SnapshotStateMap<String, Boolean> = mutableStateMapOf()
    val tableStates: SnapshotStateMap<String, GenUiTableUiState> = mutableStateMapOf()
    val activeStepIndices: SnapshotStateMap<String, Int> = mutableStateMapOf()
    val selectedFlowNodeIds: SnapshotStateMap<String, String?> = mutableStateMapOf()
    val selectedLayerIndices: SnapshotStateMap<String, Int> = mutableStateMapOf()
    val flippedCards: SnapshotStateMap<String, Set<Int>> = mutableStateMapOf()

    private val userTouchedChecklists = LinkedHashSet<String>()
    private val touchedRemoteKeys = LinkedHashSet<String>()
    private val remoteStateMirror = LinkedHashMap<String, JsonElement>()
    private val stateLock = Any()
    private val snapshotWriteLock = Any()

    private inline fun withSnapshotWrite(crossinline block: () -> Unit) {
        synchronized(snapshotWriteLock) {
            Snapshot.withMutableSnapshot {
                block()
            }
        }
    }

    fun setExpandedFullScreen(expanded: Boolean) {
        _isExpandedFullScreen.value = expanded
    }

    internal fun updateLoadState(next: GenUiBoardLoadState) {
        _loadState.value = next
    }

    /**
     * Hydrates persisted `/blocks/{id}/state` entries without clobbering checklists the user has
     * already tapped locally while the request was in flight (`savedState.ts` `ticksAfterLoad`),
     * while refreshing untouched checklists in [remoteStateMirror] so subsequent saves preserve
     * remote updates.
     */
    internal fun applyRemoteBoardState(
        remoteState: JsonObject,
        board: ParsedGenUiBoard,
    ) {
        val checklists = collectChecklists(board.blocks)
        val localTicksToApply = LinkedHashMap<String, Set<Int>>()
        synchronized(stateLock) {
            val currentTouchedKeys = LinkedHashSet<String>(touchedRemoteKeys)
            for (checklist in checklists) {
                if (checklist.identityStateKey in userTouchedChecklists) {
                    currentTouchedKeys += checklist.identityStateKey
                    currentTouchedKeys += checklist.stateKey
                }
            }
            for ((k, v) in remoteState) {
                if (k !in currentTouchedKeys) {
                    remoteStateMirror[k] = v
                }
            }
            for (checklist in checklists) {
                val localKey = checklist.identityStateKey
                if (localKey in userTouchedChecklists) continue

                val savedElement = remoteState[checklist.identityStateKey]
                    ?: remoteState[checklist.stateKey]
                val parsedTicks = parseSavedTickIndices(savedElement, checklist.items.size)
                if (parsedTicks != null) {
                    localTicksToApply[localKey] = parsedTicks
                } else if (!checklistTicks.containsKey(localKey)) {
                    localTicksToApply[localKey] = checklist.initialTicks
                }
            }
        }
        if (localTicksToApply.isNotEmpty()) {
            withSnapshotWrite {
                for ((k, v) in localTicksToApply) {
                    checklistTicks[k] = v
                }
            }
        }
    }

    fun currentChecklistTicks(checklist: GenUiBlock.Checklist): Set<Int> =
        checklistTicks[checklist.identityStateKey] ?: checklist.initialTicks

    fun toggleChecklistItem(
        checklist: GenUiBlock.Checklist,
        itemIndex: Int,
    ) {
        if (itemIndex !in checklist.items.indices) return
        val localKey = checklist.identityStateKey
        val current = currentChecklistTicks(checklist)
        val updated = if (itemIndex in current) {
            current - itemIndex
        } else {
            current + itemIndex
        }
        withSnapshotWrite {
            checklistTicks[localKey] = updated
        }

        val currentReady = _loadState.value as? GenUiBoardLoadState.Ready
        val isLiving = (currentReady?.latestVersion ?: 1) >= 2 || currentReady?.isUpdatedInPlace == true

        val snapshotToSave: JsonObject = synchronized(stateLock) {
            userTouchedChecklists += localKey
            touchedRemoteKeys += checklist.identityStateKey
            touchedRemoteKeys += checklist.stateKey
            val hasExistingIdentityKeys = remoteStateMirror.keys.any { it.startsWith("k:") }
            val doorKey = if (isLiving || hasExistingIdentityKeys) {
                checklist.identityStateKey
            } else {
                checklist.stateKey
            }
            remoteStateMirror[doorKey] = JsonArray(updated.sorted().map { JsonPrimitive(it) })
            JsonObject(LinkedHashMap(remoteStateMirror))
        }

        onScheduleStatePut(snapshotToSave)
    }

    fun activeTabIndex(tabsBlock: GenUiBlock.Tabs): Int =
        (activeTabs[tabsBlock.stateKey] ?: 0).coerceIn(0, (tabsBlock.tabs.size - 1).coerceAtLeast(0))

    fun selectTab(tabsBlock: GenUiBlock.Tabs, index: Int) {
        if (index in tabsBlock.tabs.indices) {
            withSnapshotWrite {
                activeTabs[tabsBlock.stateKey] = index
            }
        }
    }

    fun isSectionExpanded(section: GenUiBlock.Section): Boolean =
        expandedSections[section.stateKey] ?: section.openByDefault

    fun toggleSection(section: GenUiBlock.Section) {
        val next = !isSectionExpanded(section)
        withSnapshotWrite {
            expandedSections[section.stateKey] = next
        }
    }

    fun currentCalculatorInputs(
        stateKey: String,
        specs: List<CalcInputSpec>,
    ): Map<String, Double> {
        val existing = calculatorValues[stateKey]
        val merged = LinkedHashMap<String, Double>(specs.size)
        for (spec in specs) {
            val saved = existing?.get(spec.id)
            merged[spec.id] = (saved ?: spec.initialValue).coerceIn(spec.min, spec.max)
        }
        return merged
    }

    fun updateCalculatorInput(
        stateKey: String,
        specs: List<CalcInputSpec>,
        inputId: String,
        newValue: Double,
    ) {
        val current = currentCalculatorInputs(stateKey, specs).toMutableMap()
        val spec = specs.firstOrNull { it.id == inputId } ?: return
        current[inputId] = newValue.coerceIn(spec.min, spec.max)
        withSnapshotWrite {
            calculatorValues[stateKey] = current
        }
    }

    fun currentFormValues(form: GenUiBlock.Form): Map<String, GenUiFormValue> {
        val existing = formDrafts[form.stateKey]
        if (existing != null) return existing
        return form.fields.associate { field ->
            field.id to when (field.kind) {
                FormFieldKind.TEXT -> GenUiFormValue.TextValue(field.initialText)
                FormFieldKind.SELECT, FormFieldKind.RADIO ->
                    GenUiFormValue.SingleChoice(field.initialSelected.firstOrNull())
                FormFieldKind.CHECKBOX ->
                    GenUiFormValue.MultiChoice(field.initialSelected)
                FormFieldKind.SLIDER ->
                    GenUiFormValue.SliderNumber(field.initialNumber)
            }
        }
    }

    fun updateFormField(
        form: GenUiBlock.Form,
        fieldId: String,
        value: GenUiFormValue,
    ) {
        val updated = currentFormValues(form).toMutableMap()
        updated[fieldId] = value
        withSnapshotWrite {
            formDrafts[form.stateKey] = updated
            // Editing after a prior send re-arms the form if user modifies fields.
            if (formSubmitted[form.stateKey] == true) {
                formSubmitted[form.stateKey] = false
            }
        }
    }

    fun canSubmitForm(form: GenUiBlock.Form): Boolean {
        if (formSubmitted[form.stateKey] == true) return false
        val values = currentFormValues(form)
        return form.fields.all { field ->
            !field.required || hasFormAnswer(values[field.id])
        }
    }

    fun buildFormSubmissionMessage(form: GenUiBlock.Form): String {
        val values = currentFormValues(form)
        val lines = mutableListOf<String>()
        lines += if (!form.title.isNullOrBlank()) {
            "Form: ${form.title} (${form.id})"
        } else {
            "Form: ${form.id}"
        }
        var previousGroup: String? = null
        for (field in form.fields) {
            if (!field.group.isNullOrBlank() && field.group != previousGroup) {
                lines += "— ${field.group} —"
            }
            previousGroup = field.group
            val answer = formatFormFieldAnswer(field, values[field.id])
            lines += "${field.label}: ${answer.ifBlank { "(none)" }}"
        }
        return lines.joinToString("\n")
    }

    fun markFormSubmitted(form: GenUiBlock.Form) {
        withSnapshotWrite {
            formSubmitted[form.stateKey] = true
        }
    }

    fun currentTableState(
        stateKey: String,
        initialPage: Int = 1,
    ): GenUiTableUiState =
        tableStates[stateKey] ?: GenUiTableUiState(currentPage = initialPage)

    fun updateTableState(
        stateKey: String,
        initialPage: Int = 1,
        transform: (GenUiTableUiState) -> GenUiTableUiState,
    ) {
        val next = transform(currentTableState(stateKey, initialPage))
        withSnapshotWrite {
            tableStates[stateKey] = next
        }
    }

    private fun hasFormAnswer(value: GenUiFormValue?): Boolean = when (value) {
        null -> false
        is GenUiFormValue.TextValue -> value.text.isNotBlank()
        is GenUiFormValue.SingleChoice -> !value.selected.isNullOrBlank()
        is GenUiFormValue.MultiChoice -> value.selected.isNotEmpty()
        is GenUiFormValue.SliderNumber -> value.number.isFinite()
    }

    private fun formatFormFieldAnswer(
        field: FormFieldSpec,
        value: GenUiFormValue?,
    ): String {
        if (!hasFormAnswer(value)) return ""
        fun labelForOption(optValue: String): String =
            field.options.firstOrNull { it.value == optValue }?.label ?: optValue

        return when (value) {
            is GenUiFormValue.SliderNumber -> GenUiNumberFormatter.formatWithUnit(
                GenUiNumberFormatter.formatNumber(value.number),
                field.unit,
            )
            is GenUiFormValue.TextValue -> value.text.trim()
                .split(Regex("\\s*\\n\\s*"))
                .joinToString(" / ")
            is GenUiFormValue.SingleChoice -> value.selected?.let(::labelForOption).orEmpty()
            is GenUiFormValue.MultiChoice -> value.selected.joinToString(", ") { labelForOption(it) }
            null -> ""
        }
    }

    private fun parseSavedTickIndices(
        element: JsonElement?,
        itemCount: Int,
    ): Set<Int>? {
        val arr = element as? JsonArray ?: return null
        val result = LinkedHashSet<Int>()
        for (entry in arr) {
            val idx = (entry as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
            if (idx != null && idx in 0 until itemCount) {
                result += idx
            }
        }
        return result
    }

    private fun collectChecklists(blocks: List<GenUiBlock>): List<GenUiBlock.Checklist> {
        val out = mutableListOf<GenUiBlock.Checklist>()
        fun walk(list: List<GenUiBlock>) {
            for (b in list) {
                when (b) {
                    is GenUiBlock.Checklist -> out += b
                    is GenUiBlock.Section -> walk(b.children)
                    is GenUiBlock.Row -> walk(b.children)
                    is GenUiBlock.Columns -> walk(b.children)
                    is GenUiBlock.Grid -> walk(b.children)
                    is GenUiBlock.Tabs -> b.tabs.forEach { walk(it.children) }
                    else -> Unit
                }
            }
        }
        walk(blocks)
        return out
    }

    companion object {
        fun computeStructuredRowKey(
            row: StructuredTableRow,
            columns: List<TableColumnSpec>,
        ): String = buildString {
            for (col in columns) {
                val cell = row.cells[col.id]
                append(col.id).append('=')
                if (cell != null) {
                    append(cell.text).append('|')
                        .append(cell.numericValue ?: "").append('|')
                        .append(cell.url.orEmpty())
                }
                append(';')
            }
            for (src in row.sources) {
                append("src:").append(src.label).append('|').append(src.url.orEmpty()).append(';')
            }
        }

        fun buildPickedTableMessage(
            caption: String?,
            columns: List<TableColumnSpec>,
            rows: List<StructuredTableRow>,
            selectedKeys: Set<String>,
        ): String {
            val chosen = rows.filter { computeStructuredRowKey(it, columns) in selectedKeys }
            val hasSourcesColumn = columns.any { it.kind == TableColumnKind.SOURCES }
            val lines = mutableListOf<String>()
            lines += if (!caption.isNullOrBlank()) "$caption:" else "Table:"
            lines += columns.joinToString(" | ") { it.label }
            for (row in chosen) {
                val sourceLabels = row.sources.joinToString(", ") { it.label }
                val cellTexts = columns.map { col ->
                    if (col.kind == TableColumnKind.SOURCES) {
                        sourceLabels.ifEmpty { "–" }
                    } else {
                        row.cells[col.id]?.text?.ifEmpty { "–" } ?: "–"
                    }
                }.toMutableList()
                if (!hasSourcesColumn && sourceLabels.isNotEmpty()) {
                    cellTexts += "[$sourceLabels]"
                }
                lines += cellTexts.joinToString(" | ")
            }
            return lines.joinToString("\n")
        }
    }
}
