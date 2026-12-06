package com.example.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.automation.ServiceStateBridge
import com.example.automation.TapFlowAccessibilityService
import com.example.data.local.AutomationRuleEntity
import com.example.data.local.BonusClaimStatus
import com.example.data.local.CloneBonusRecord
import com.example.data.local.RuleActionType
import com.example.data.local.TapFlowDatabase
import com.example.data.model.AppLaunchCandidate
import com.example.data.model.AutomationSettings
import com.example.data.model.CalibrationTarget
import com.example.data.model.EngineRuntimeState
import com.example.data.repository.AutomationRepository
import com.example.data.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepo = SettingsRepository(application)
    private val dao = TapFlowDatabase.getInstance(application).tapFlowDao()
    private val automationRepo = AutomationRepository(application, dao)

    val settings: StateFlow<AutomationSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AutomationSettings())

    val runtimeState: StateFlow<EngineRuntimeState> = ServiceStateBridge.runtimeState

    val bonusRecords: StateFlow<List<CloneBonusRecord>> = automationRepo.bonusRecordsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rules: StateFlow<List<AutomationRuleEntity>> = automationRepo.rulesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _installedApps = MutableStateFlow<List<AppLaunchCandidate>>(emptyList())
    val installedApps: StateFlow<List<AppLaunchCandidate>> = _installedApps.asStateFlow()

    private val _isAccessibilityEnabledInSettings = MutableStateFlow(false)
    val isAccessibilityEnabledInSettings: StateFlow<Boolean> = _isAccessibilityEnabledInSettings.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val current = settingsRepo.getSettingsOnce()
            automationRepo.ensureDefaultsSeeded(current.targetCloneAppName, current.cloneCount)
            _installedApps.value = automationRepo.getInstalledLaunchableApps()
        }
        refreshServiceStatus()
    }

    fun refreshServiceStatus() {
        val ctx = getApplication<Application>()
        val enabledInSystem = isAccessibilityServiceEnabled(ctx)
        _isAccessibilityEnabledInSettings.value = enabledInSystem
        if (ServiceStateBridge.commandListener != null) {
            ServiceStateBridge.setServiceConnected(true)
        }
    }

    fun refreshInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            _installedApps.value = automationRepo.getInstalledLaunchableApps()
        }
    }

    fun openAccessibilitySettings() {
        val ctx = getApplication<Application>()
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
    }

    fun startAutomation() {
        ServiceStateBridge.commandListener?.startAutomation(singleStepOnly = false)
    }

    fun pauseOrResumeAutomation() {
        ServiceStateBridge.commandListener?.pauseOrResumeAutomation()
    }

    fun stopAutomation() {
        ServiceStateBridge.commandListener?.stopAutomation()
    }

    fun testOpenLaunchApp() {
        ServiceStateBridge.commandListener?.testOpenConfiguredApp()
    }

    fun startCalibration(target: CalibrationTarget) {
        ServiceStateBridge.commandListener?.startCalibration(target)
    }

    fun clearLogs() {
        ServiceStateBridge.clearLogs()
    }

    fun toggleCustomLaunchApp(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(customLaunchAppEnabled = enabled) }
        }
    }

    fun updateLaunchAppName(name: String) {
        viewModelScope.launch {
            settingsRepo.updateSettings {
                it.copy(
                    launchAppName = name,
                    launchPackageHint = ""
                )
            }
        }
    }

    fun selectLaunchApp(candidate: AppLaunchCandidate) {
        viewModelScope.launch {
            settingsRepo.updateSettings {
                it.copy(
                    customLaunchAppEnabled = true,
                    launchAppName = candidate.appName,
                    launchPackageHint = candidate.packageName
                )
            }
        }
    }

    fun toggleCustomCloneTarget(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(customCloneTargetEnabled = enabled) }
        }
    }

    fun updateTargetCloneAppName(name: String) {
        viewModelScope.launch {
            settingsRepo.updateSettings {
                it.copy(
                    targetCloneAppName = name,
                    targetClonePackageHint = ""
                )
            }
            automationRepo.syncSevenDayGrid(name.ifBlank { "WIN379" }, settings.value.cloneCount)
        }
    }

    fun selectTargetCloneApp(candidate: AppLaunchCandidate) {
        viewModelScope.launch {
            settingsRepo.updateSettings {
                it.copy(
                    customCloneTargetEnabled = true,
                    targetCloneAppName = candidate.appName,
                    targetClonePackageHint = candidate.packageName
                )
            }
            automationRepo.syncSevenDayGrid(candidate.appName, settings.value.cloneCount)
        }
    }

    fun setCloneCount(count: Int) {
        val clamped = count.coerceIn(1, 100)
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(cloneCount = clamped) }
            automationRepo.syncSevenDayGrid(settings.value.targetCloneAppName, clamped.coerceAtMost(5))
        }
    }

    fun setRepeatCount(count: Int) {
        val clamped = count.coerceIn(1, 100)
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(repeatCount = clamped) }
        }
    }

    fun toggleContinuousCloneLoop(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(continuousCloneLoop = enabled) }
        }
    }

    fun setActiveDay(day: Int) {
        val clamped = day.coerceIn(1, 7)
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(activeDay = clamped) }
        }
    }

    fun toggleOneTimeCloneSetup(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(oneTimeCloneSetupEnabled = enabled) }
        }
    }

    fun setClonesAlreadyCreated(created: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(clonesAlreadyCreated = created) }
        }
    }

    fun toggleDismissPopups(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(dismissPopupsEnabled = enabled) }
        }
    }

    fun toggleGuestSignUp(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(guestSignUpEnabled = enabled) }
        }
    }

    fun toggleSmartAdSkip(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(smartAdSkipEnabled = enabled) }
        }
    }

    fun toggleDailyBonusClaim(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(dailyBonusClaimEnabled = enabled) }
        }
    }

    fun toggleAutoRefreshBalance(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(autoRefreshBalanceEnabled = enabled) }
        }
    }

    fun toggleAutoExitAfterClaim(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(autoExitAppAfterClaim = enabled) }
        }
    }

    fun toggleFloatingController(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(showFloatingController = enabled) }
        }
    }

    fun toggleTapIndicator(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(showTapIndicator = enabled) }
        }
    }

    fun updateAdWaitSeconds(seconds: Int) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(minAdWaitSeconds = seconds.coerceIn(3, 45)) }
        }
    }

    fun updateStepDelayMs(delayMs: Long) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(stepDelayMs = delayMs.coerceIn(80L, 2500L)) }
        }
    }

    fun updateMaxAdSkipClicks(clicks: Int) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(maxAdSkipClicks = clicks.coerceIn(1, 5)) }
        }
    }

    fun updatePopupKeywords(keywords: String) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(popupKeywords = keywords) }
        }
    }

    fun markBonusStatus(day: Int, cloneIndex: Int, verified: Boolean) {
        viewModelScope.launch {
            automationRepo.recordBonusResult(
                dayNumber = day,
                cloneIndex = cloneIndex,
                targetAppName = settings.value.targetCloneAppName,
                status = if (verified) BonusClaimStatus.CLAIMED_VERIFIED else BonusClaimStatus.PENDING,
                rewardText = AutomationRepository.expectedRewardHint(day),
                preBalance = "",
                postBalance = if (verified) "Verified" else "",
                verifiedAdded = verified
            )
        }
    }

    fun resetSevenDayLog() {
        viewModelScope.launch {
            automationRepo.resetSevenDayLog(
                settings.value.targetCloneAppName,
                settings.value.cloneCount
            )
        }
    }

    fun toggleRule(rule: AutomationRuleEntity) {
        viewModelScope.launch {
            automationRepo.toggleRule(rule)
        }
    }

    fun addCustomRule(
        name: String,
        triggerKeywords: String,
        targetNodeKeywords: String,
        repeatClicks: Int,
        waitSeconds: Int
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            automationRepo.saveRule(
                AutomationRuleEntity(
                    name = name.trim(),
                    triggerKeywords = triggerKeywords.trim(),
                    actionType = RuleActionType.CUSTOM_TAP,
                    targetNodeKeywords = targetNodeKeywords.trim(),
                    fallbackX = 0.5f,
                    fallbackY = 0.5f,
                    waitSeconds = waitSeconds.coerceIn(0, 30),
                    repeatClicks = repeatClicks.coerceIn(1, 5),
                    isEnabled = true,
                    priority = 20
                )
            )
        }
    }

    fun deleteRule(ruleId: Int) {
        viewModelScope.launch {
            automationRepo.deleteRule(ruleId)
        }
    }

    private fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, TapFlowAccessibilityService::class.java).flattenToString()
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}
