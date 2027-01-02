package app.pixelmark.hylo.ui.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.ConnectionDiagnosticsReport
import app.pixelmark.hylo.core.network.ConnectionDiagnosticsRunner
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ConnectionDiagnosticsUiState(
    val machines: List<MachineEntity> = emptyList(),
    val selectedMachineId: String? = null,
    val report: ConnectionDiagnosticsReport? = null,
) {
    val selectedMachine: MachineEntity?
        get() = machines.firstOrNull { it.machineId == selectedMachineId }
            ?: machines.firstOrNull { it.isPrimary }
            ?: machines.firstOrNull()
}

@HiltViewModel
class ConnectionDiagnosticsViewModel @Inject constructor(
    private val machineDao: MachineDao,
    private val diagnosticsRunner: ConnectionDiagnosticsRunner,
) : ViewModel() {

    private val _selectedMachineId = MutableStateFlow<String?>(null)
    private val _report = MutableStateFlow<ConnectionDiagnosticsReport?>(null)

    private var activeRunJob: Job? = null

    val uiState: StateFlow<ConnectionDiagnosticsUiState> = combine(
        machineDao.observeMachines(),
        _selectedMachineId,
        _report,
    ) { machines, selectedId, report ->
        val resolvedId = when {
            selectedId != null && machines.any { it.machineId == selectedId } -> selectedId
            else -> machines.firstOrNull { it.isPrimary }?.machineId ?: machines.firstOrNull()?.machineId
        }
        val matchingReport = report?.takeIf { it.machineId == resolvedId }
        ConnectionDiagnosticsUiState(
            machines = machines,
            selectedMachineId = resolvedId,
            report = matchingReport,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ConnectionDiagnosticsUiState(),
    )

    fun openForMachine(machineId: String?, autoRun: Boolean = true) {
        if (!machineId.isNullOrBlank()) {
            _selectedMachineId.value = machineId
        }
        val target = resolveMachine(machineId)
        if (autoRun && target != null) {
            val current = _report.value
            if (current == null || current.machineId != target.machineId) {
                runCheckForMachine(target)
            }
        }
    }

    fun selectMachine(machineId: String, autoRun: Boolean = true) {
        activeRunJob?.cancel()
        _selectedMachineId.value = machineId
        _report.value = null
        if (autoRun) {
            val target = resolveMachine(machineId)
            if (target != null) {
                runCheckForMachine(target)
            }
        }
    }

    fun runCheck() {
        val target = uiState.value.selectedMachine ?: return
        runCheckForMachine(target)
    }

    fun cancelActiveRun() {
        activeRunJob?.cancel()
        activeRunJob = null
    }

    private fun resolveMachine(preferredId: String?): MachineEntity? {
        val state = uiState.value
        if (!preferredId.isNullOrBlank()) {
            state.machines.firstOrNull { it.machineId == preferredId }?.let { return it }
        }
        return state.selectedMachine
    }

    private fun runCheckForMachine(machine: MachineEntity) {
        activeRunJob?.cancel()
        _selectedMachineId.value = machine.machineId
        activeRunJob = viewModelScope.launch {
            try {
                diagnosticsRunner.diagnose(machine).collect { update ->
                    _report.update { update }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        }
    }
}
