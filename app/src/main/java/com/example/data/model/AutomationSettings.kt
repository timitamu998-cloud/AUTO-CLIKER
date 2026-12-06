package com.example.data.model

data class AutomationSettings(
    val customLaunchAppEnabled: Boolean = true,
    val launchAppName: String = "Clone Master",
    val launchPackageHint: String = "",
    val customCloneTargetEnabled: Boolean = true,
    val targetCloneAppName: String = "WIN379",
    val targetClonePackageHint: String = "com.win379.app",
    val cloneCount: Int = 2,
    val oneTimeCloneSetupEnabled: Boolean = true,
    val clonesAlreadyCreated: Boolean = false,
    val dismissPopupsEnabled: Boolean = true,
    val guestSignUpEnabled: Boolean = true,
    val smartAdSkipEnabled: Boolean = true,
    val dailyBonusClaimEnabled: Boolean = true,
    val activeDay: Int = 1,
    val minAdWaitSeconds: Int = 8,
    val maxAdSkipClicks: Int = 3,
    val stepDelayMs: Long = 650L,
    val popupKeywords: String = "First Deposit,100% Cashback,Deposit Amount,Recharge,VIP,Notice,Update",
    val useCalibratedFallback: Boolean = true,
    val popupCloseX: Float = 0.933f,
    val popupCloseY: Float = 0.120f,
    val giftPopupCloseX: Float = 0.89f,
    val giftPopupCloseY: Float = 0.25f,
    val signInButtonX: Float = 0.50f,
    val signInButtonY: Float = 0.328f,
    val guestOptionX: Float = 0.50f,
    val guestOptionY: Float = 0.72f,
    val claimButtonX: Float = 0.50f,
    val claimButtonY: Float = 0.755f,
    val adSkipTopRightX: Float = 0.91f,
    val adSkipTopRightY: Float = 0.065f,
    val adSkipTopLeftX: Float = 0.08f,
    val adSkipTopLeftY: Float = 0.065f,
    val showFloatingController: Boolean = true
)

data class AppLaunchCandidate(
    val appName: String,
    val packageName: String
)
