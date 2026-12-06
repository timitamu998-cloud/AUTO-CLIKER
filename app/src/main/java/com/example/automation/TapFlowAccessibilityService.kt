package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.example.data.local.ManualStepEntity
import com.example.data.local.ManualStepType
import com.example.data.local.TapFlowDatabase
import com.example.data.model.AutomationSettings
import com.example.data.model.EnginePhase
import com.example.data.repository.AutomationRepository
import com.example.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class TapFlowAccessibilityService : AccessibilityService(), ServiceStateBridge.ServiceCommandListener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var automationRepository: AutomationRepository
    private lateinit var overlayManager: FloatingOverlayManager

    private var automationJob: Job? = null
    private var isPausedFlag = false
    private var latestSettings = AutomationSettings()

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(applicationContext)
        val dao = TapFlowDatabase.getInstance(applicationContext).tapFlowDao()
        automationRepository = AutomationRepository(applicationContext, dao)

        overlayManager = FloatingOverlayManager(
            context = this,
            onPlayPauseClicked = {
                if (automationJob?.isActive == true) {
                    pauseOrResumeAutomation()
                } else {
                    startAutomation(singleStepOnly = false)
                }
            },
            onStopClicked = { stopAutomation() },
            onStepPointPicked = { stepId, xNorm, yNorm ->
                serviceScope.launch {
                    automationRepository.updateStepCoordinates(stepId, xNorm, yNorm)
                    ServiceStateBridge.updateState { it.copy(activePickStepId = null) }
                    ServiceStateBridge.appendLog(
                        EnginePhase.IDLE,
                        "Saved spot (${(xNorm * 100).toInt()}%, ${(yNorm * 100).toInt()}%) for step"
                    )
                }
            },
            onStepPickCancelled = {
                ServiceStateBridge.updateState { it.copy(activePickStepId = null) }
            }
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        ServiceStateBridge.commandListener = this
        ServiceStateBridge.setServiceConnected(true)

        AccessibilityNodeHelper.tapVisualListener = { x, y ->
            if (latestSettings.showTapIndicator) {
                overlayManager.showTapMarker(x, y)
            }
        }
        AccessibilityNodeHelper.beforeTapGesture = { x, y ->
            if (overlayManager.isPointOverController(x, y)) {
                overlayManager.setControllerTouchable(false)
            }
        }
        AccessibilityNodeHelper.afterTapGesture = {
            overlayManager.setControllerTouchable(true)
        }

        serviceScope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                latestSettings = settings
                if (!settings.showTapIndicator) {
                    overlayManager.clearTapMarkers()
                }
                if (settings.showFloatingController) {
                    overlayManager.showController(ServiceStateBridge.runtimeState.value)
                } else {
                    overlayManager.hideController()
                }
            }
        }

        serviceScope.launch {
            ServiceStateBridge.runtimeState.collectLatest { state ->
                if (latestSettings.showFloatingController && state.isServiceConnected) {
                    overlayManager.updateController(state)
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Active automation polls fresh accessibility node trees directly for speed and accuracy.
    }

    override fun onInterrupt() {
        stopAutomation()
    }

    override fun onDestroy() {
        super.onDestroy()
        AccessibilityNodeHelper.tapVisualListener = null
        AccessibilityNodeHelper.beforeTapGesture = null
        AccessibilityNodeHelper.afterTapGesture = null
        ServiceStateBridge.commandListener = null
        ServiceStateBridge.setServiceConnected(false)
        overlayManager.clearTapMarkers()
        overlayManager.hideController()
        overlayManager.hideStepTargetPickerOverlay()
        serviceScope.cancel()
    }

    override fun startAutomation(singleStepOnly: Boolean) {
        if (automationJob?.isActive == true) return
        isPausedFlag = false

        automationJob = serviceScope.launch {
            val settings = settingsRepository.getSettingsOnce()
            val initialSteps = automationRepository.getEnabledStepsOnce()
            if (initialSteps.isEmpty() && !singleStepOnly) {
                ServiceStateBridge.appendLog(
                    EnginePhase.ERROR,
                    "No enabled steps. Add or enable steps in the Steps tab.",
                    isSuccess = false
                )
                finishRun(EnginePhase.ERROR)
                return@launch
            }

            val repeatCycles = settings.repeatCount.coerceIn(1, 100)
            ServiceStateBridge.updateState {
                it.copy(
                    isRunning = true,
                    isPaused = false,
                    currentStepIndex = 0,
                    totalSteps = initialSteps.size,
                    currentStepTitle = "",
                    notedCloneNumber = 0,
                    currentRepeatCycle = 1,
                    totalRepeatCycles = repeatCycles,
                    phase = EnginePhase.LAUNCHING_APP
                )
            }

            try {
                val launchLabel = settings.launchAppName.ifBlank { "Clone Master" }

                if (settings.customLaunchAppEnabled) {
                    val opened = openTargetAppIfNeeded(
                        appName = launchLabel,
                        packageHint = settings.launchPackageHint
                    )
                    if (!opened) {
                        ServiceStateBridge.appendLog(
                            EnginePhase.ERROR,
                            "Could not find '$launchLabel' on device or home screen",
                            isSuccess = false
                        )
                        finishRun(EnginePhase.ERROR)
                        return@launch
                    }
                    waitForAppWindow(maxWaitMs = 1800L, excludePackage = packageName)
                }

                if (singleStepOnly) {
                    finishRun(EnginePhase.COMPLETED)
                    return@launch
                }

                var repeatIdx = 1
                while (settingsRepository.getSettingsOnce().let { it.continuousLoop || repeatIdx <= it.repeatCount.coerceIn(1, 100) }) {
                    val currentSettings = settingsRepository.getSettingsOnce()
                    val activeSteps = automationRepository.getEnabledStepsOnce()
                    if (activeSteps.isEmpty()) break

                    if (repeatIdx > 1 && currentSettings.customLaunchAppEnabled) {
                        openTargetAppIfNeeded(
                            appName = currentSettings.launchAppName.ifBlank { "Clone Master" },
                            packageHint = currentSettings.launchPackageHint
                        )
                        waitRespectingPause(400L)
                    }

                    for ((idx, step) in activeSteps.withIndex()) {
                        val liveSettings = settingsRepository.getSettingsOnce()
                        val stepPhase = when (step.actionType) {
                            ManualStepType.OPEN_LAST_CLONE -> EnginePhase.OPENING_CLONE
                            ManualStepType.BACK -> EnginePhase.EXITING_APP
                            else -> EnginePhase.EXECUTING_STEP
                        }

                        ServiceStateBridge.updateState {
                            it.copy(
                                currentStepIndex = idx + 1,
                                totalSteps = activeSteps.size,
                                currentStepTitle = step.title,
                                currentRepeatCycle = repeatIdx,
                                totalRepeatCycles = liveSettings.repeatCount.coerceIn(1, 100),
                                phase = stepPhase
                            )
                        }

                        // Wait step delay while monitoring continuously for interstitial ads
                        val totalWaitMs = maxOf(step.delayBeforeMs, liveSettings.stepDelayMs)
                        waitWithAdAnalyzer(totalWaitMs, liveSettings)

                        // Analyze & skip any ad before performing this step
                        analyzeAndSkipAdIfPresent(liveSettings)

                        executeManualStep(
                            step = step,
                            stepNumber = idx + 1,
                            totalSteps = activeSteps.size,
                            settings = liveSettings
                        )

                        // Post-step settle & anytime ad check
                        waitWithAdAnalyzer(220L, liveSettings)
                    }

                    repeatIdx++
                }

                ServiceStateBridge.appendLog(
                    EnginePhase.COMPLETED,
                    "Completed manual workflow (${repeatIdx - 1} cycle${if (repeatIdx - 1 == 1) "" else "s"})"
                )
                finishRun(EnginePhase.COMPLETED)
            } catch (_: kotlinx.coroutines.CancellationException) {
                ServiceStateBridge.appendLog(EnginePhase.IDLE, "Automation stopped by user")
                finishRun(EnginePhase.IDLE)
            } catch (e: Exception) {
                ServiceStateBridge.appendLog(
                    EnginePhase.ERROR,
                    "Engine error: ${e.message ?: "unknown"}",
                    isSuccess = false
                )
                finishRun(EnginePhase.ERROR)
            }
        }
    }

    override fun pauseOrResumeAutomation() {
        if (automationJob?.isActive != true) {
            startAutomation(singleStepOnly = false)
            return
        }
        isPausedFlag = !isPausedFlag
        ServiceStateBridge.updateState {
            it.copy(
                isPaused = isPausedFlag,
                phase = if (isPausedFlag) EnginePhase.PAUSED else EnginePhase.EXECUTING_STEP,
                statusDetail = if (isPausedFlag) "Paused" else "Resumed"
            )
        }
    }

    override fun stopAutomation() {
        automationJob?.cancel()
        automationJob = null
        isPausedFlag = false
        finishRun(EnginePhase.IDLE)
    }

    override fun testOpenConfiguredApp() {
        serviceScope.launch {
            val settings = settingsRepository.getSettingsOnce()
            val label = settings.launchAppName.ifBlank { "Clone Master" }
            val opened = openAppByNameOrHomeLabel(label, settings.launchPackageHint)
            ServiceStateBridge.appendLog(
                if (opened) EnginePhase.COMPLETED else EnginePhase.ERROR,
                if (opened) "Test launch succeeded for '$label'" else "Could not locate '$label'",
                isSuccess = opened
            )
        }
    }

    override fun startManualStepPicker(
        stepId: Int,
        stepTitle: String,
        initialXNorm: Float,
        initialYNorm: Float
    ) {
        ServiceStateBridge.updateState { it.copy(activePickStepId = stepId) }
        overlayManager.showStepTargetPickerOverlay(stepId, stepTitle, initialXNorm, initialYNorm)
    }

    override fun cancelManualStepPicker() {
        overlayManager.hideStepTargetPickerOverlay()
        ServiceStateBridge.updateState { it.copy(activePickStepId = null) }
    }

    private fun finishRun(finalPhase: EnginePhase) {
        ServiceStateBridge.updateState {
            it.copy(
                isRunning = false,
                isPaused = false,
                adCountdownRemainingSec = 0,
                phase = finalPhase
            )
        }
    }

    private suspend fun executeManualStep(
        step: ManualStepEntity,
        stepNumber: Int,
        totalSteps: Int,
        settings: AutomationSettings
    ) {
        val (w, h) = getScreenDimensions()
        val tapX = (w * step.xNorm.coerceIn(0.02f, 0.98f))
        val tapY = (h * step.yNorm.coerceIn(0.02f, 0.98f))

        when (step.actionType) {
            ManualStepType.TAP -> {
                val resolved = waitAndResolveSmartTarget(step, settings, tapX, tapY, w, h)
                val targetNode = resolved.node
                val actualX = targetNode?.bounds?.centerX()?.toFloat() ?: tapX
                val actualY = targetNode?.bounds?.centerY()?.toFloat() ?: tapY
                val pctX = ((actualX / w) * 100f).toInt().coerceIn(0, 100)
                val pctY = ((actualY / h) * 100f).toInt().coerceIn(0, 100)

                val modeTag = if (targetNode != null) resolved.reason else "Saved spot"
                ServiceStateBridge.appendLog(
                    EnginePhase.EXECUTING_STEP,
                    "Step $stepNumber/$totalSteps: $modeTag -> tap ($pctX%, $pctY%)"
                )
                AccessibilityNodeHelper.tapNodeOrPoint(this, targetNode, tapX, tapY)
            }

            ManualStepType.TAP_AND_TEXT -> {
                val textToPaste = step.inputText.ifBlank {
                    if (step.title.contains("app name", ignoreCase = true)) settings.targetCloneAppName else ""
                }
                var resolved = waitAndResolveSmartTarget(step, settings, tapX, tapY, w, h)

                if (resolved.reason == "Expand Search icon before paste" && resolved.node != null) {
                    AccessibilityNodeHelper.tapNodeOrPoint(this, resolved.node, tapX, tapY)
                    waitRespectingPause(320L)
                    resolved = waitAndResolveSmartTarget(step, settings, tapX, tapY, w, h)
                }

                val targetNode = resolved.node
                val actualX = targetNode?.bounds?.centerX()?.toFloat() ?: tapX
                val actualY = targetNode?.bounds?.centerY()?.toFloat() ?: tapY

                ServiceStateBridge.appendLog(
                    EnginePhase.EXECUTING_STEP,
                    "Step $stepNumber/$totalSteps: ${if (targetNode != null) resolved.reason else "Saved field"} -> paste '$textToPaste'"
                )
                AccessibilityNodeHelper.tapNodeOrPoint(this, targetNode, actualX, actualY)
                waitRespectingPause(220L)

                if (analyzeAndSkipAdIfPresent(settings)) {
                    AccessibilityNodeHelper.tapNodeOrPoint(this, targetNode, actualX, actualY)
                    waitRespectingPause(220L)
                }

                val nodes = AccessibilityNodeHelper.collectScreenNodes(this)
                val pasted = AccessibilityNodeHelper.inputOrPasteText(
                    service = this,
                    nodes = nodes,
                    targetX = actualX,
                    targetY = actualY,
                    value = textToPaste
                )
                if (!pasted && textToPaste.isNotBlank()) {
                    ServiceStateBridge.appendLog(
                        EnginePhase.EXECUTING_STEP,
                        "Step $stepNumber/$totalSteps: Tapped field (manual paste fallback if canvas)",
                        isSuccess = true
                    )
                }
            }

            ManualStepType.OPEN_LAST_CLONE -> {
                openLastCreatedClone(
                    stepNumber = stepNumber,
                    totalSteps = totalSteps,
                    targetAppName = settings.targetCloneAppName,
                    fallbackX = tapX,
                    fallbackY = tapY,
                    settings = settings
                )
            }

            ManualStepType.BACK -> {
                ServiceStateBridge.appendLog(
                    EnginePhase.EXITING_APP,
                    "Step $stepNumber/$totalSteps: Press Back (${step.title})"
                )
                performGlobalAction(GLOBAL_ACTION_BACK)
            }

            else -> {
                AccessibilityNodeHelper.performTapAt(this, tapX, tapY)
            }
        }
    }

    private suspend fun waitAndResolveSmartTarget(
        step: ManualStepEntity,
        settings: AutomationSettings,
        fallbackX: Float,
        fallbackY: Float,
        screenWidth: Int,
        screenHeight: Int
    ): SmartStepResolution {
        val maxPollMs = 3400L
        var elapsed = 0L
        var lastResolution = SmartStepResolution(null, "Using saved spot", shouldWaitMore = false)

        while (elapsed <= maxPollMs) {
            analyzeAndSkipAdIfPresent(settings)
            val nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            lastResolution = AccessibilityNodeHelper.resolveSmartStepTarget(
                stepTitle = step.title,
                actionType = step.actionType,
                inputText = step.inputText,
                targetAppName = settings.targetCloneAppName,
                packageHint = settings.targetClonePackageHint,
                fallbackX = fallbackX,
                fallbackY = fallbackY,
                nodes = nodes,
                screenWidth = screenWidth,
                screenHeight = screenHeight
            )

            if (lastResolution.node != null || !lastResolution.shouldWaitMore) {
                return lastResolution
            }

            waitRespectingPause(180L)
            elapsed += 180L
        }

        return lastResolution
    }

    /**
     * Scrolls/scans Clone Master to locate the LAST created clone (highest clone # / bottom-most card)
     * and taps safely on its left icon/title area so the '+' FAB is never triggered.
     */
    private suspend fun openLastCreatedClone(
        stepNumber: Int,
        totalSteps: Int,
        targetAppName: String,
        fallbackX: Float,
        fallbackY: Float,
        settings: AutomationSettings
    ) {
        val (w, h) = getScreenDimensions()

        // Wait up to ~4.5s for Clone Master Dashboard to reappear after cloning finishes
        var nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        var waitElapsed = 0L
        while (waitElapsed < 4500L) {
            if (analyzeAndSkipAdIfPresent(settings, nodes)) {
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            }
            if (AccessibilityNodeHelper.isOnCloneMasterDashboard(nodes, w, h) &&
                !AccessibilityNodeHelper.isOnCloneMasterAppPicker(nodes, h)
            ) {
                break
            }
            if (!AccessibilityNodeHelper.hasExposedUiHierarchy(nodes) && waitElapsed >= 600L) {
                break
            }
            waitRespectingPause(200L)
            waitElapsed += 200L
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        }

        // Scroll toward bottom until newest/last clone card stabilizes (up to 6 swipes)
        var (bestNum, bestCard) = AccessibilityNodeHelper.findLastCreatedCloneCard(nodes, targetAppName, w, h)
        for (scrollTry in 0..5) {
            AccessibilityNodeHelper.performSwipe(this, w * 0.5f, h * 0.76f, w * 0.5f, h * 0.28f)
            waitRespectingPause(210L)
            val afterScroll = AccessibilityNodeHelper.collectScreenNodes(this)
            val (nextNum, nextCard) = AccessibilityNodeHelper.findLastCreatedCloneCard(afterScroll, targetAppName, w, h)
            if (nextNum > bestNum || (nextCard != null && nextCard.bounds.centerY() > (bestCard?.bounds?.centerY() ?: 0) + 12)) {
                bestNum = maxOf(bestNum, nextNum)
                bestCard = nextCard
                nodes = afterScroll
            } else {
                break
            }
        }

        if (bestNum > 0) {
            ServiceStateBridge.updateState { it.copy(notedCloneNumber = bestNum) }
        }

        if (bestCard != null) {
            val safeTapX = minOf(bestCard.bounds.centerX().toFloat(), w * 0.34f).coerceAtLeast(w * 0.14f)
            val safeTapY = bestCard.bounds.centerY().toFloat()
            ServiceStateBridge.appendLog(
                EnginePhase.OPENING_CLONE,
                "Step $stepNumber/$totalSteps: Opening last clone ${if (bestNum > 0) "#$bestNum" else "(bottom card)"}"
            )
            AccessibilityNodeHelper.performTapAt(this, safeTapX, safeTapY)
        } else {
            ServiceStateBridge.appendLog(
                EnginePhase.OPENING_CLONE,
                "Step $stepNumber/$totalSteps: Opening last clone at saved spot"
            )
            AccessibilityNodeHelper.performTapAt(this, fallbackX, fallbackY)
        }

        waitRespectingPause(240L)
        analyzeAndSkipAdIfPresent(settings)
    }

    private suspend fun openTargetAppIfNeeded(appName: String, packageHint: String): Boolean {
        val (sw, sh) = getScreenDimensions()
        val initialNodes = AccessibilityNodeHelper.collectScreenNodes(this)
        val alreadyInCloneMaster = appName.contains("clone", ignoreCase = true) &&
            (AccessibilityNodeHelper.isOnCloneMasterAppPicker(initialNodes, sh) ||
                AccessibilityNodeHelper.isOnCloneMasterDashboard(initialNodes, sw, sh))
        if (alreadyInCloneMaster) return true

        val activePkg = initialNodes.firstOrNull()?.packageName.orEmpty()
        if (packageHint.isNotBlank() && activePkg == packageHint) return true

        return openAppByNameOrHomeLabel(appName, packageHint)
    }

    private suspend fun openAppByNameOrHomeLabel(appName: String, packageHint: String): Boolean {
        ServiceStateBridge.appendLog(EnginePhase.LAUNCHING_APP, "Opening '$appName'...")

        val candidate = automationRepository.resolveAppPackageByName(appName, packageHint)
        if (candidate != null) {
            val launchIntent = packageManager.getLaunchIntentForPackage(candidate.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            if (launchIntent != null) {
                startActivity(launchIntent)
                return true
            }
        }

        performGlobalAction(GLOBAL_ACTION_HOME)
        waitRespectingPause(350L)

        val (w, h) = getScreenDimensions()
        for (attempt in 0..2) {
            val nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val matchedIcon = AccessibilityNodeHelper.findBestMatchingNode(
                nodes = nodes,
                keywords = listOf(appName),
                clickablePreferred = true
            )
            if (matchedIcon != null) {
                val tapped = AccessibilityNodeHelper.tapNodeOrPoint(
                    service = this,
                    node = matchedIcon,
                    fallbackX = matchedIcon.bounds.centerX().toFloat(),
                    fallbackY = matchedIcon.bounds.centerY().toFloat()
                )
                if (tapped) return true
            }
            if (attempt < 2) {
                AccessibilityNodeHelper.performSwipe(this, w * 0.85f, h * 0.5f, w * 0.15f, h * 0.5f)
                waitRespectingPause(300L)
            }
        }
        return false
    }

    private suspend fun waitWithAdAnalyzer(durationMs: Long, settings: AutomationSettings) {
        var remaining = durationMs
        while (remaining > 0) {
            while (isPausedFlag) {
                delay(120L)
            }
            val chunk = minOf(remaining, 250L)
            delay(chunk)
            remaining -= chunk
            if (settings.smartAdSkipEnabled && remaining > 0) {
                analyzeAndSkipAdIfPresent(settings)
            }
        }
    }

    private suspend fun analyzeAndSkipAdIfPresent(
        settings: AutomationSettings,
        existingNodes: List<NodeSnapshot>? = null
    ): Boolean {
        if (!settings.smartAdSkipEnabled) return false
        val (w, h) = getScreenDimensions()
        val nodes = existingNodes ?: AccessibilityNodeHelper.collectScreenNodes(this)
        val activePkg = nodes.firstOrNull()?.packageName.orEmpty()
        if (AccessibilityNodeHelper.detectAdScreen(nodes, activePkg, w, h)) {
            handleAdScreenTurbo(settings)
            return true
        }
        return false
    }

    private suspend fun handleAdScreenTurbo(settings: AutomationSettings) {
        val (w, h) = getScreenDimensions()
        var nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        val detectedSeconds = AccessibilityNodeHelper.extractAdCountdownSeconds(nodes, h, w)
        val maxWaitSec = (detectedSeconds ?: settings.minAdWaitSeconds).coerceIn(2, 45)

        ServiceStateBridge.appendLog(
            EnginePhase.WATCHING_AD,
            "Ad Analyzer: Ad detected (${maxWaitSec}s timer)"
        )

        var elapsedMs = 0L
        val maxWaitMs = (maxWaitSec + 1) * 1000L
        while (elapsedMs < maxWaitMs) {
            val remainingSec = ((maxWaitMs - elapsedMs) / 1000L).toInt().coerceAtLeast(1)
            ServiceStateBridge.updateState {
                it.copy(
                    phase = EnginePhase.WATCHING_AD,
                    adCountdownRemainingSec = remainingSec,
                    statusDetail = "Ad Analyzer (${remainingSec}s)"
                )
            }

            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()
            if (!AccessibilityNodeHelper.detectAdScreen(nodes, activePkg, w, h) && elapsedMs >= 900L) {
                ServiceStateBridge.updateState { it.copy(adCountdownRemainingSec = 0) }
                return
            }

            val earlySkip = AccessibilityNodeHelper.findBestMatchingNode(
                nodes = nodes,
                keywords = listOf("Skip Ad", "Skip video", "Skip", ">>", "Close Ad", "Continue to app"),
                clickablePreferred = true
            )
            if (earlySkip != null && elapsedMs >= 1500L) {
                break
            }

            waitRespectingPause(300L)
            elapsedMs += 300L
        }

        ServiceStateBridge.updateState { it.copy(adCountdownRemainingSec = 0) }

        val maxAttempts = settings.maxAdSkipClicks.coerceIn(1, 5)
        for (attempt in 1..maxAttempts) {
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()
            if (!AccessibilityNodeHelper.detectAdScreen(nodes, activePkg, w, h) && attempt > 1) {
                ServiceStateBridge.appendLog(EnginePhase.SKIPPING_AD, "Ad skipped — resuming workflow")
                return
            }

            ServiceStateBridge.appendLog(EnginePhase.SKIPPING_AD, "Ad Analyzer: Skip click $attempt/$maxAttempts")
            val closeNode = AccessibilityNodeHelper.findCloseIconNode(nodes, w, h, isAdScreen = true)
            val useLeft = attempt == 2 && closeNode == null
            val fx = if (useLeft) w * settings.adSkipTopLeftX else w * settings.adSkipTopRightX
            val fy = if (useLeft) h * settings.adSkipTopLeftY else h * settings.adSkipTopRightY

            AccessibilityNodeHelper.tapNodeOrPoint(this, closeNode, fx, fy)
            waitRespectingPause(450L)
        }
    }

    private suspend fun waitForAppWindow(maxWaitMs: Long, excludePackage: String) {
        var elapsed = 0L
        while (elapsed < maxWaitMs) {
            val nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()
            if (nodes.isNotEmpty() && activePkg.isNotBlank() && activePkg != excludePackage) {
                waitRespectingPause(160L)
                return
            }
            waitRespectingPause(120L)
            elapsed += 120L
        }
    }

    private suspend fun waitRespectingPause(durationMs: Long) {
        var remaining = durationMs
        while (remaining > 0) {
            while (isPausedFlag) {
                delay(120L)
            }
            val step = minOf(remaining, 120L)
            delay(step)
            remaining -= step
        }
    }

    private fun getScreenDimensions(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        return metrics.widthPixels.coerceAtLeast(720) to metrics.heightPixels.coerceAtLeast(1280)
    }
}
