package com.example.data.model

enum class EnginePhase {
    IDLE,
    LAUNCHING_APP,
    CLONING_SETUP,
    OPENING_CLONE,
    DISMISSING_POPUP,
    GUEST_SIGNUP,
    WATCHING_AD,
    SKIPPING_AD,
    CLAIMING_BONUS,
    REFRESHING_BALANCE,
    VERIFYING_BONUS,
    EXITING_APP,
    PAUSED,
    COMPLETED,
    ERROR
}

enum class CalibrationTarget(val label: String) {
    POPUP_CLOSE("Popup Close (X)"),
    SIGN_IN_BUTTON("Sign In / Sign Up"),
    GUEST_OPTION("Guest Account Button"),
    CLAIM_BUTTON("7-Day Gift Claim"),
    CLAIM_OK("Claim OK Dialog"),
    REFRESH_BALANCE("Amount Refresh Icon"),
    QUIT_OK("Quit App OK Button"),
    AD_SKIP_TOP_RIGHT("Ad Skip (Top Right)"),
    AD_SKIP_TOP_LEFT("Ad Skip (Top Left)")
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
    val currentCloneIndex: Int = 1,
    val notedCloneNumber: Int = 0,
    val totalClones: Int = 2,
    val currentRepeatCycle: Int = 1,
    val totalRepeatCycles: Int = 1,
    val currentDay: Int = 1,
    val adCountdownRemainingSec: Int = 0,
    val statusDetail: String = "Ready to automate",
    val lastVerifiedBalance: String = "",
    val activeCalibrationTarget: CalibrationTarget? = null,
    val recentLogs: List<AutomationLogEntry> = emptyList()
)
