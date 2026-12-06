package com.example.data.model

enum class EnginePhase {
    IDLE,
    LAUNCHING_APP,
    CLONING_SETUP,
    OPENING_CLONE,
    EXECUTING_STEP,
    WATCHING_AD,
    SKIPPING_AD,
    EXITING_APP,
    PAUSED,
    COMPLETED,
    ERROR
}

data class AutomationLogEntry(
    val id: Long = System.nanoTime(),
    val timestampMs: Long = System.currentTimeMillis(),
    val phase: EnginePhase,
    val message: String,
    val isSuccess: Boolean = true
)

data class EngineRuntimeState(
    val isServiceConnected: Boolean = false,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val phase: EnginePhase = EnginePhase.IDLE,
    val currentStepIndex: Int = 0,
    val totalSteps: Int = 0,
    val currentStepTitle: String = "",
    val notedCloneNumber: Int = 0,
    val currentRepeatCycle: Int = 1,
    val totalRepeatCycles: Int = 1,
    val adCountdownRemainingSec: Int = 0,
    val statusDetail: String = "Ready to automate",
    val activePickStepId: Int? = null,
    val recentLogs: List<AutomationLogEntry> = emptyList()
)
