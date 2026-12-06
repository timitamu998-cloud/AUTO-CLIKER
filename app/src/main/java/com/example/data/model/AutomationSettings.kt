package com.example.data.model

data class AutomationSettings(
    val customLaunchAppEnabled: Boolean = true,
    val launchAppName: String = "Clone Master",
    val launchPackageHint: String = "",
    val targetCloneAppName: String = "WIN379",
    val targetClonePackageHint: String = "com.win379.app",
    val repeatCount: Int = 1,
    val continuousLoop: Boolean = false,
    val smartAdSkipEnabled: Boolean = true,
    val minAdWaitSeconds: Int = 7,
    val maxAdSkipClicks: Int = 3,
    val stepDelayMs: Long = 200L,
    val adSkipTopRightX: Float = 0.91f,
    val adSkipTopRightY: Float = 0.065f,
    val adSkipTopLeftX: Float = 0.08f,
    val adSkipTopLeftY: Float = 0.065f,
    val showFloatingController: Boolean = true,
    val showTapIndicator: Boolean = true
)

data class AppLaunchCandidate(
    val appName: String,
    val packageName: String
)
