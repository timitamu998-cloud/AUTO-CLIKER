package com.example.automation

import com.example.data.model.AutomationLogEntry
import com.example.data.model.EnginePhase
import com.example.data.model.EngineRuntimeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object ServiceStateBridge {
    private val _runtimeState = MutableStateFlow(EngineRuntimeState())
    val runtimeState: StateFlow<EngineRuntimeState> = _runtimeState.asStateFlow()

    @Volatile
    var commandListener: ServiceCommandListener? = null

    interface ServiceCommandListener {
        fun startAutomation(singleStepOnly: Boolean = false)
        fun pauseOrResumeAutomation()
        fun stopAutomation()
        fun testOpenConfiguredApp()
        fun startManualStepPicker(
            stepId: Int,
            stepTitle: String,
            initialXNorm: Float,
            initialYNorm: Float
        )
        fun cancelManualStepPicker()
    }

    fun setServiceConnected(connected: Boolean) {
        _runtimeState.update {
            it.copy(
                isServiceConnected = connected,
                statusDetail = if (connected) "Accessibility Engine connected" else "Enable Accessibility Service to run"
            )
        }
    }

    fun updateState(transform: (EngineRuntimeState) -> EngineRuntimeState) {
        _runtimeState.update(transform)
    }

    fun appendLog(phase: EnginePhase, message: String, isSuccess: Boolean = true) {
        _runtimeState.update { current ->
            val entry = AutomationLogEntry(
                phase = phase,
                message = message,
                isSuccess = isSuccess
            )
            val updatedLogs = (listOf(entry) + current.recentLogs).take(50)
            current.copy(
                phase = phase,
                statusDetail = message,
                recentLogs = updatedLogs
            )
        }
    }

    fun clearLogs() {
        _runtimeState.update { it.copy(recentLogs = emptyList()) }
    }
}
