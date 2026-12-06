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
import com.example.data.local.ManualStepEntity
import com.example.data.local.TapFlowDatabase
import com.example.data.model.AppLaunchCandidate
import com.example.data.model.AutomationSettings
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

    val manualSteps: StateFlow<List<ManualStepEntity>> = automationRepo.manualStepsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _installedApps = MutableStateFlow<List<AppLaunchCandidate>>(emptyList())
    val installedApps: StateFlow<List<AppLaunchCandidate>> = _installedApps.asStateFlow()

    private val _isAccessibilityEnabledInSettings = MutableStateFlow(false)
    val isAccessibilityEnabledInSettings: StateFlow<Boolean> = _isAccessibilityEnabledInSettings.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val current = settingsRepo.getSettingsOnce()
            automationRepo.ensureDefaultsSeeded(current.targetCloneAppName)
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

    fun startPickLocationForStep(step: ManualStepEntity) {
        ServiceStateBridge.commandListener?.startManualStepPicker(
            stepId = step.id,
            stepTitle = step.title,
            initialXNorm = step.xNorm,
            initialYNorm = step.yNorm
        )
    }

    fun clearLogs() {
        ServiceStateBridge.clearLogs()
    }

    fun addManualStep(
        title: String,
        actionType: String,
        xNorm: Float,
        yNorm: Float,
        inputText: String,
        delayBeforeMs: Long
    ) {
        viewModelScope.launch {
            automationRepo.addStep(
                title = title,
                actionType = actionType,
                xNorm = xNorm,
                yNorm = yNorm,
                inputText = inputText,
                delayBeforeMs = delayBeforeMs
            )
        }
    }

    fun updateManualStep(step: ManualStepEntity) {
        viewModelScope.launch {
            automationRepo.updateStep(step)
        }
    }

    fun toggleManualStep(step: ManualStepEntity) {
        viewModelScope.launch {
            automationRepo.toggleStepEnabled(step)
        }
    }

    fun moveManualStep(stepId: Int, moveUp: Boolean) {
        viewModelScope.launch {
            automationRepo.moveStep(stepId, moveUp)
        }
    }

    fun deleteManualStep(stepId: Int) {
        viewModelScope.launch {
            automationRepo.deleteStep(stepId)
        }
    }

    fun resetDefaultManualSteps() {
        viewModelScope.launch {
            automationRepo.resetToDefaultSteps(settings.value.targetCloneAppName)
        }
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

    fun updateTargetCloneAppName(name: String) {
        viewModelScope.launch {
            settingsRepo.updateSettings {
                it.copy(
                    targetCloneAppName = name,
                    targetClonePackageHint = ""
                )
            }
        }
    }

    fun selectTargetCloneApp(candidate: AppLaunchCandidate) {
        viewModelScope.launch {
            settingsRepo.updateSettings {
                it.copy(
                    targetCloneAppName = candidate.appName,
                    targetClonePackageHint = candidate.packageName
                )
            }
        }
    }

    fun setRepeatCount(count: Int) {
        val clamped = count.coerceIn(1, 100)
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(repeatCount = clamped) }
        }
    }

    fun toggleContinuousLoop(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(continuousLoop = enabled) }
        }
    }

    fun toggleSmartAdSkip(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateSettings { it.copy(smartAdSkipEnabled = enabled) }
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

    private fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, TapFlowAccessibilityService::class.java).flattenToString()
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}
