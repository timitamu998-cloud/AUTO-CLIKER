package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.example.data.local.AutomationRuleEntity
import com.example.data.local.BonusClaimStatus
import com.example.data.local.RuleActionType
import com.example.data.local.TapFlowDatabase
import com.example.data.model.AutomationSettings
import com.example.data.model.CalibrationTarget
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
            onCalibrationPointPicked = { target, xNorm, yNorm ->
                serviceScope.launch {
                    settingsRepository.saveCalibrationPoint(target, xNorm, yNorm)
                    ServiceStateBridge.updateState { it.copy(activeCalibrationTarget = null) }
                    ServiceStateBridge.appendLog(
                        EnginePhase.IDLE,
                        "Saved ${target.label} at (${(xNorm * 100).toInt()}%, ${(yNorm * 100).toInt()}%)"
                    )
                }
            },
            onCalibrationCancelled = {
                ServiceStateBridge.updateState { it.copy(activeCalibrationTarget = null) }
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
        // Active automation polls fresh accessibility node trees directly for maximum speed.
    }

    override fun onInterrupt() {
        stopAutomation()
    }

    override fun onDestroy() {
        super.onDestroy()
        AccessibilityNodeHelper.tapVisualListener = null
        ServiceStateBridge.commandListener = null
        ServiceStateBridge.setServiceConnected(false)
        overlayManager.clearTapMarkers()
        overlayManager.hideController()
        overlayManager.hideCalibrationOverlay()
        serviceScope.cancel()
    }

    override fun startAutomation(singleStepOnly: Boolean) {
        if (automationJob?.isActive == true) return
        isPausedFlag = false

        automationJob = serviceScope.launch {
            val settings = settingsRepository.getSettingsOnce()
            val rules = automationRepository.getEnabledRulesOnce()
            val clonesPerRepeat = settings.cloneCount.coerceIn(1, 100)
            val repeatCycles = settings.repeatCount.coerceIn(1, 100)
            val totalPlannedRuns = clonesPerRepeat * repeatCycles
            val paceMs = settings.stepDelayMs.coerceIn(80L, 2500L)

            ServiceStateBridge.updateState {
                it.copy(
                    isRunning = true,
                    isPaused = false,
                    currentCloneIndex = 1,
                    notedCloneNumber = 0,
                    totalClones = totalPlannedRuns,
                    currentRepeatCycle = 1,
                    totalRepeatCycles = repeatCycles,
                    currentDay = settings.activeDay,
                    phase = EnginePhase.LAUNCHING_APP
                )
            }

            try {
                val launchLabel = if (settings.customLaunchAppEnabled) {
                    settings.launchAppName.ifBlank { "Clone Master" }
                } else {
                    "Clone Master"
                }

                // If user started TapFlow while already inside Clone Master (e.g. App Picker), keep current screen
                val initialNodes = AccessibilityNodeHelper.collectScreenNodes(this@TapFlowAccessibilityService)
                val (sw, sh) = getScreenDimensions()
                val alreadyInCloneMaster = launchLabel.contains("clone", ignoreCase = true) &&
                    (AccessibilityNodeHelper.isOnCloneMasterAppPicker(initialNodes, sh) ||
                        AccessibilityNodeHelper.isOnCloneMasterDashboard(initialNodes, sw, sh))

                if (!alreadyInCloneMaster) {
                    val opened = openAppByNameOrHomeLabel(
                        appName = launchLabel,
                        packageHint = if (settings.customLaunchAppEnabled) settings.launchPackageHint else ""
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

                val isCloneMasterMode = launchLabel.contains("clone", ignoreCase = true) ||
                    launchLabel.contains("parallel", ignoreCase = true)

                val targetAppName = if (settings.customCloneTargetEnabled) {
                    settings.targetCloneAppName.ifBlank { "WIN379" }
                } else {
                    "WIN379"
                }

                val shouldCreateNewClones = isCloneMasterMode &&
                    settings.oneTimeCloneSetupEnabled &&
                    !settings.clonesAlreadyCreated

                var lastNotedCloneNumber = 0
                var repeatIdx = 1
                var globalIteration = 1

                while (settings.continuousCloneLoop || repeatIdx <= repeatCycles) {
                    for (cloneInCycle in 1..clonesPerRepeat) {
                        val currentSettings = settingsRepository.getSettingsOnce()
                        val stepPace = currentSettings.stepDelayMs.coerceIn(80L, 2500L)

                        ServiceStateBridge.updateState {
                            it.copy(
                                currentCloneIndex = globalIteration,
                                totalClones = if (currentSettings.continuousCloneLoop) globalIteration else totalPlannedRuns,
                                currentRepeatCycle = repeatIdx,
                                totalRepeatCycles = repeatCycles,
                                phase = if (shouldCreateNewClones) EnginePhase.CLONING_SETUP else EnginePhase.OPENING_CLONE
                            )
                        }

                        var activeCloneNumber = globalIteration
                        if (isCloneMasterMode) {
                            if (shouldCreateNewClones) {
                                activeCloneNumber = createNoteAndOpenClone(
                                    targetAppName = targetAppName,
                                    previousNotedNumber = lastNotedCloneNumber,
                                    paceMs = stepPace,
                                    settings = currentSettings
                                )
                                lastNotedCloneNumber = activeCloneNumber
                            } else {
                                openCloneCardByNumberOrIndex(
                                    targetAppName = targetAppName,
                                    targetNumber = cloneInCycle,
                                    openNewest = false,
                                    paceMs = stepPace,
                                    settings = currentSettings
                                )
                            }
                        }

                        runInAppTurboWorkflow(
                            cloneIndex = activeCloneNumber,
                            targetAppName = targetAppName,
                            settings = currentSettings,
                            rules = rules
                        )

                        val hasMoreInCycle = cloneInCycle < clonesPerRepeat
                        val hasMoreCycles = currentSettings.continuousCloneLoop || repeatIdx < repeatCycles
                        if ((hasMoreInCycle || hasMoreCycles) && isCloneMasterMode) {
                            ensureBackInCloneMaster(
                                launchAppName = launchLabel,
                                packageHint = currentSettings.launchPackageHint,
                                paceMs = stepPace,
                                settings = currentSettings
                            )
                        }
                        globalIteration++
                    }
                    repeatIdx++
                }

                ServiceStateBridge.appendLog(
                    EnginePhase.COMPLETED,
                    "Completed $repeatCycles cycle(s) × $clonesPerRepeat clone(s) = $totalPlannedRuns total"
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
                phase = if (isPausedFlag) EnginePhase.PAUSED else it.phase,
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

    override fun startCalibration(target: CalibrationTarget) {
        ServiceStateBridge.updateState { it.copy(activeCalibrationTarget = target) }
        overlayManager.showCalibrationOverlay(target)
    }

    override fun cancelCalibration() {
        overlayManager.hideCalibrationOverlay()
        ServiceStateBridge.updateState { it.copy(activeCalibrationTarget = null) }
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

    /**
     * Steps 2-6 at max speed:
     * - Notes highest existing clone # on Clone Master dashboard (e.g. 7)
     * - Immediately taps '+' FAB
     * - Immediately taps Search icon & inputs targetAppName
     * - Immediately taps target app row to create clone
     * - Notes new clone # (e.g. 8) and opens it right away
     */
    private suspend fun createNoteAndOpenClone(
        targetAppName: String,
        previousNotedNumber: Int,
        paceMs: Long,
        settings: AutomationSettings
    ): Int {
        val (w, h) = getScreenDimensions()
        var nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        if (skipInterstitialAdIfPresent(settings, nodes)) {
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        }

        // Note existing highest clone number before creating a new one
        val existingHighest = AccessibilityNodeHelper.extractHighestCloneNumber(nodes, targetAppName, w, h)
        val expectedNewNumber = maxOf(existingHighest, previousNotedNumber) + 1

        // Step 2: Immediately tap '+' FAB on Clone Master Dashboard (ignoring top banner ad)
        if (!AccessibilityNodeHelper.isOnCloneMasterAppPicker(nodes, h)) {
            val plusFab = AccessibilityNodeHelper.findCloneMasterPlusFab(nodes, w, h)
            AccessibilityNodeHelper.tapNodeOrPoint(
                service = this,
                node = plusFab,
                fallbackX = w * 0.833f,
                fallbackY = h * 0.870f
            )

            // Fast poll (100ms) until App Picker appears; handle any interstitial ad triggered by '+'
            for (tick in 0..22) {
                waitRespectingPause(100L)
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
                if (skipInterstitialAdIfPresent(settings, nodes)) {
                    nodes = AccessibilityNodeHelper.collectScreenNodes(this)
                }
                if (AccessibilityNodeHelper.isOnCloneMasterAppPicker(nodes, h) ||
                    AccessibilityNodeHelper.findAppPickerSearchIcon(nodes, w, h) != null
                ) {
                    break
                }
            }
        }

        // Step 3: Skip any ad, then immediately tap top-right Search icon & search targetAppName
        if (skipInterstitialAdIfPresent(settings, nodes)) {
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        }
        if (!nodes.any { it.isEditable && it.bounds.centerY() < h * 0.16f }) {
            val searchIcon = AccessibilityNodeHelper.findAppPickerSearchIcon(nodes, w, h)
            AccessibilityNodeHelper.tapNodeOrPoint(
                service = this,
                node = searchIcon,
                fallbackX = w * 0.82f,
                fallbackY = h * 0.08f
            )
            waitRespectingPause(140L)
        }

        // Tap searchBox & input targetAppName (skip re-typing if already filled)
        var searchBox: NodeSnapshot? = null
        for (tick in 0..10) {
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            searchBox = nodes.firstOrNull { it.isEditable && it.bounds.centerY() < h * 0.20f }
            if (searchBox != null) break
            waitRespectingPause(90L)
        }

        if (searchBox != null) {
            if (!searchBox.text.equals(targetAppName, ignoreCase = true)) {
                AccessibilityNodeHelper.performTapAt(
                    this,
                    searchBox.bounds.centerX().toFloat(),
                    searchBox.bounds.centerY().toFloat()
                )
                waitRespectingPause(80L)
                AccessibilityNodeHelper.setNodeText(searchBox, targetAppName)
            }
        } else {
            for (swipe in 0..3) {
                val found = AccessibilityNodeHelper.findTargetAppInPicker(
                    nodes = nodes,
                    targetAppName = targetAppName,
                    packageHint = settings.targetClonePackageHint,
                    screenWidth = w,
                    screenHeight = h
                )
                if (found != null) break
                AccessibilityNodeHelper.performSwipe(this, w * 0.5f, h * 0.78f, w * 0.5f, h * 0.25f)
                waitRespectingPause(180L)
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            }
        }

        // Step 4: Poll up to ~3.5s at 100ms for green spinner filtering, strictly below top banner ad
        var targetRow: NodeSnapshot? = null
        for (tick in 0..34) {
            waitRespectingPause(100L)
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            if (skipInterstitialAdIfPresent(settings, nodes)) {
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            }
            targetRow = AccessibilityNodeHelper.findTargetAppInPicker(
                nodes = nodes,
                targetAppName = targetAppName,
                packageHint = settings.targetClonePackageHint,
                screenWidth = w,
                screenHeight = h
            )
            if (targetRow != null) break
        }

        if (targetRow == null) {
            ServiceStateBridge.appendLog(
                EnginePhase.CLONING_SETUP,
                "Could not find '$targetAppName' after search",
                isSuccess = false
            )
            return expectedNewNumber
        }

        val safeRowTapX = minOf(targetRow.bounds.centerX().toFloat(), w * 0.50f)
        AccessibilityNodeHelper.tapNodeOrPoint(
            service = this,
            node = targetRow,
            fallbackX = safeRowTapX,
            fallbackY = targetRow.bounds.centerY().toFloat()
        )

        // Step 5: Handle optional confirmation dialog & wait for Clone Master Dashboard (or direct launch)
        for (tick in 0..20) {
            waitRespectingPause(120L)
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()

            if (AccessibilityNodeHelper.isOnTargetAppHomeScreen(nodes) ||
                AccessibilityNodeHelper.detectAdScreen(nodes, activePkg, w, h)
            ) {
                ServiceStateBridge.updateState { it.copy(notedCloneNumber = expectedNewNumber) }
                ServiceStateBridge.appendLog(
                    EnginePhase.OPENING_CLONE,
                    "Noted Clone #$expectedNewNumber — already launching"
                )
                return expectedNewNumber
            }

            if (!AccessibilityNodeHelper.isOnCloneMasterAppPicker(nodes, h) &&
                AccessibilityNodeHelper.isOnCloneMasterDashboard(nodes, w, h)
            ) {
                break
            }

            val confirmBtn = AccessibilityNodeHelper.findBestMatchingNode(
                nodes = nodes,
                keywords = listOf("Clone", "Create", "Install", "OK", "Confirm"),
                clickablePreferred = true,
                minTopY = (h * 0.205f).toInt()
            )
            if (confirmBtn != null && !confirmBtn.combinedLabel.contains("Clone Master", ignoreCase = true)) {
                AccessibilityNodeHelper.tapNodeOrPoint(
                    service = this,
                    node = confirmBtn,
                    fallbackX = confirmBtn.bounds.centerX().toFloat(),
                    fallbackY = confirmBtn.bounds.centerY().toFloat()
                )
            }
        }

        // Read actual highest clone number now visible on Clone Master Dashboard
        nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        val actualHighest = AccessibilityNodeHelper.extractHighestCloneNumber(nodes, targetAppName, w, h)
        val notedNumber = maxOf(expectedNewNumber, actualHighest)
        ServiceStateBridge.updateState { it.copy(notedCloneNumber = notedNumber) }
        ServiceStateBridge.appendLog(
            EnginePhase.OPENING_CLONE,
            "Noted Clone #$notedNumber — opening immediately"
        )

        // Step 6: Immediately tap Clone #notedNumber card (safely away from '+' FAB and banner ad)
        openCloneCardByNumberOrIndex(
            targetAppName = targetAppName,
            targetNumber = notedNumber,
            openNewest = true,
            paceMs = paceMs,
            settings = settings
        )
        return notedNumber
    }

    private suspend fun openCloneCardByNumberOrIndex(
        targetAppName: String,
        targetNumber: Int,
        openNewest: Boolean,
        paceMs: Long,
        settings: AutomationSettings
    ): Boolean {
        val (w, h) = getScreenDimensions()

        for (scrollTry in 0..3) {
            var nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            if (skipInterstitialAdIfPresent(settings, nodes)) {
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            }
            val picked = if (openNewest) {
                AccessibilityNodeHelper.findCloneCardByNumber(nodes, targetAppName, targetNumber, w, h)
            } else {
                val cards = nodes.filter {
                    it.combinedLabel.contains(targetAppName, ignoreCase = true) &&
                        !it.isEditable &&
                        !AccessibilityNodeHelper.isCloneMasterBannerAdNode(it, h) &&
                        it.bounds.centerY() > h * 0.205f &&
                        it.bounds.centerY() < h * 0.94f &&
                        it.bounds.centerX() < w * 0.75f
                }.sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))
                cards.getOrNull(targetNumber - 1) ?: cards.firstOrNull()
            }

            if (picked != null) {
                // Keep tap on card's left icon/label region so bottom-row cards (e.g. #10) never hit '+' FAB
                val safeTapX = minOf(picked.bounds.centerX().toFloat(), w * 0.38f).coerceAtLeast(w * 0.14f)
                val safeTapY = picked.bounds.centerY().toFloat()
                val tapped = AccessibilityNodeHelper.performTapAt(this, safeTapX, safeTapY) ||
                    AccessibilityNodeHelper.tapNodeOrPoint(this, picked, safeTapX, safeTapY)
                if (tapped) {
                    waitRespectingPause(minOf(paceMs, 180L))
                    skipInterstitialAdIfPresent(settings)
                    return true
                }
            }

            if (scrollTry < 3) {
                AccessibilityNodeHelper.performSwipe(this, w * 0.5f, h * 0.78f, w * 0.5f, h * 0.30f)
                waitRespectingPause(160L)
            }
        }
        return false
    }

    /**
     * Steps 6-13 inside the opened clone at maximum speed with anytime ad skipping:
     * 6. Analyze & skip launch ad immediately if present
     * 7-8. Guest Sign-Up (Sign In / Sign Up -> Guest)
     * 9. Close First Deposit / 100% Cashback popup with X
     * 10. Claim 7 Day Gifts popup
     * 11. Tap OK on Congratulations! dialog & tap Refresh icon next to ₹ balance + verify updated amount
     * 12-13. Press Back -> Message Confirmation / Exit APP ? OK -> return cleanly
     */
    private suspend fun runInAppTurboWorkflow(
        cloneIndex: Int,
        targetAppName: String,
        settings: AutomationSettings,
        rules: List<AutomationRuleEntity>
    ) {
        val (w, h) = getScreenDimensions()
        val paceMs = settings.stepDelayMs.coerceIn(80L, 2500L)
        val popupKeywords = settings.popupKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }

        var preClaimBalanceText = ""
        var preClaimBalanceNum: Double? = null
        var guestSignedUp = false
        var guestTapAttempts = 0
        var claimedAttempted = false
        var popupDismissRetries = 0
        var emptyCycles = 0

        // Up to 28 fast polling cycles
        for (cycle in 1..28) {
            waitRespectingPause(if (cycle == 1) 240L else paceMs)
            val nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()

            val (balText, balNum) = AccessibilityNodeHelper.extractPrimaryBalance(nodes)
            if (balText.isNotBlank() && preClaimBalanceText.isBlank()) {
                preClaimBalanceText = balText
                preClaimBalanceNum = balNum
            }

            // Step 6: Proper Ad Analyzing & Skipping at any point
            if (settings.smartAdSkipEnabled) {
                val isAd = AccessibilityNodeHelper.detectAdScreen(nodes, activePkg, w, h)
                // Also detect silent/loading interstitial right after opening clone (no WIN379 or Clone Master UI yet)
                val isUnknownFullScreenAfterLaunch = cycle <= 5 &&
                    nodes.isNotEmpty() &&
                    !AccessibilityNodeHelper.isOnCloneMasterDashboard(nodes, w, h) &&
                    !AccessibilityNodeHelper.isOnTargetAppHomeScreen(nodes) &&
                    !AccessibilityNodeHelper.isOnGuestLoginScreen(nodes, w, h) &&
                    nodes.size <= 8

                if (isAd || isUnknownFullScreenAfterLaunch) {
                    if (isAd) {
                        handleAdScreenTurbo(settings)
                        emptyCycles = 0
                        continue
                    } else {
                        waitRespectingPause(220L)
                        emptyCycles++
                        if (emptyCycles >= 4) {
                            AccessibilityNodeHelper.performTapAt(this, w * settings.adSkipTopRightX, h * settings.adSkipTopRightY)
                            emptyCycles = 0
                        }
                        continue
                    }
                }
            }
            emptyCycles = 0

            // Step 9: Close 100% Cashback / First Deposit popup via Cross (X)
            if (settings.dismissPopupsEnabled) {
                val popupMatch = AccessibilityNodeHelper.screenContainsAnyKeyword(nodes, popupKeywords)
                if (popupMatch != null) {
                    ServiceStateBridge.appendLog(
                        EnginePhase.DISMISSING_POPUP,
                        "Clone #$cloneIndex: Closing $popupMatch popup"
                    )
                    val closed = dismissPopupTurbo(nodes, w, h, settings, popupDismissRetries)
                    popupDismissRetries = if (closed) 0 else popupDismissRetries + 1
                    continue
                } else {
                    popupDismissRetries = 0
                }
            }

            // Step 7-8: Guest Sign-Up (either already on Guest login dialog, or tap Sign In / Sign Up -> Guest)
            if (settings.guestSignUpEnabled && !guestSignedUp) {
                val directGuestNode = AccessibilityNodeHelper.findGuestButtonNode(nodes, w, h)
                if (directGuestNode != null || AccessibilityNodeHelper.isOnGuestLoginScreen(nodes, w, h)) {
                    val confirmed = attemptGuestLoginTap(
                        cloneIndex = cloneIndex,
                        guestNode = directGuestNode,
                        screenW = w,
                        screenH = h,
                        settings = settings,
                        attemptIndex = guestTapAttempts,
                        paceMs = paceMs
                    )
                    guestTapAttempts++
                    if (confirmed || guestTapAttempts >= 3) {
                        guestSignedUp = true
                    }
                    continue
                }

                val signInNode = AccessibilityNodeHelper.findBestMatchingNode(
                    nodes = nodes,
                    keywords = listOf("Sign In / Sign Up", "Sign Up", "Register", "Sign In"),
                    clickablePreferred = true,
                    minTopY = (h * 0.12f).toInt()
                )
                if (signInNode != null) {
                    ServiceStateBridge.appendLog(
                        EnginePhase.GUEST_SIGNUP,
                        "Clone #$cloneIndex: Tapping Sign In / Sign Up"
                    )
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        service = this,
                        node = signInNode,
                        fallbackX = w * settings.signInButtonX,
                        fallbackY = h * settings.signInButtonY
                    )

                    var guestNode: NodeSnapshot? = null
                    var sawGuestScreen = false
                    for (tick in 0..23) {
                        waitRespectingPause(100L)
                        var authNodes = AccessibilityNodeHelper.collectScreenNodes(this)
                        if (skipInterstitialAdIfPresent(settings, authNodes)) {
                            authNodes = AccessibilityNodeHelper.collectScreenNodes(this)
                        }
                        guestNode = AccessibilityNodeHelper.findGuestButtonNode(authNodes, w, h)
                        sawGuestScreen = AccessibilityNodeHelper.isOnGuestLoginScreen(authNodes, w, h)
                        if (guestNode != null || (sawGuestScreen && tick >= 4)) break
                    }

                    val confirmed = attemptGuestLoginTap(
                        cloneIndex = cloneIndex,
                        guestNode = guestNode,
                        screenW = w,
                        screenH = h,
                        settings = settings,
                        attemptIndex = guestTapAttempts,
                        paceMs = paceMs
                    )
                    guestTapAttempts++
                    if (confirmed || guestTapAttempts >= 3) {
                        guestSignedUp = true
                    }
                    continue
                }
            }

            // Step 10: 7 Day Gifts popup -> Claim!
            if (settings.dailyBonusClaimEnabled && !claimedAttempted) {
                val hasSevenDayGift = AccessibilityNodeHelper.screenContainsAnyKeyword(
                    nodes,
                    listOf("7 Day Gifts", "Daily Bonus", "DAY 1", "DAY 7")
                ) != null
                val claimNode = AccessibilityNodeHelper.findBestMatchingNode(
                    nodes = nodes,
                    keywords = listOf("Claim", "Collect", "Receive"),
                    clickablePreferred = true,
                    minTopY = (h * 0.35f).toInt()
                )

                if (hasSevenDayGift || claimNode != null) {
                    ServiceStateBridge.appendLog(
                        EnginePhase.CLAIMING_BONUS,
                        "Clone #$cloneIndex: Claiming Day ${settings.activeDay} gift"
                    )
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        service = this,
                        node = claimNode,
                        fallbackX = w * settings.claimButtonX,
                        fallbackY = h * settings.claimButtonY
                    )
                    claimedAttempted = true

                    // Step 11: Tap OK on confirmation + Refresh amount + Verify!
                    handlePostClaimOkAndRefresh(
                        cloneIndex = cloneIndex,
                        targetAppName = targetAppName,
                        settings = settings,
                        preBalanceText = preClaimBalanceText,
                        preBalanceNum = preClaimBalanceNum
                    )

                    // Step 12: Immediately exit cloned app via Back + Quit OK
                    if (settings.autoExitAppAfterClaim) {
                        exitClonedAppCleanly(settings, w, h)
                    }
                    return
                }
            }

            if (tryExecuteCustomRules(rules, nodes, w, h)) {
                continue
            }
        }

        if (!claimedAttempted) {
            automationRepository.recordBonusResult(
                dayNumber = settings.activeDay,
                cloneIndex = cloneIndex,
                targetAppName = targetAppName,
                status = BonusClaimStatus.PENDING,
                rewardText = AutomationRepository.expectedRewardHint(settings.activeDay),
                preBalance = preClaimBalanceText,
                postBalance = preClaimBalanceText,
                verifiedAdded = false
            )
            if (settings.autoExitAppAfterClaim) {
                exitClonedAppCleanly(settings, w, h)
            }
        }
    }

    private suspend fun attemptGuestLoginTap(
        cloneIndex: Int,
        guestNode: NodeSnapshot?,
        screenW: Int,
        screenH: Int,
        settings: AutomationSettings,
        attemptIndex: Int,
        paceMs: Long
    ): Boolean {
        val fallbackX = when (attemptIndex) {
            0 -> screenW * settings.guestOptionX
            else -> screenW * 0.50f
        }
        val fallbackY = when (attemptIndex) {
            0 -> screenH * settings.guestOptionY
            1 -> screenH * 0.645f
            else -> screenH * 0.665f
        }

        ServiceStateBridge.appendLog(
            EnginePhase.GUEST_SIGNUP,
            "Clone #$cloneIndex: Tapping Guest button (attempt ${attemptIndex + 1})"
        )

        if (guestNode != null) {
            AccessibilityNodeHelper.tapNodeOrPoint(
                service = this,
                node = guestNode,
                fallbackX = fallbackX,
                fallbackY = fallbackY
            )
        } else {
            AccessibilityNodeHelper.performTapAt(this, fallbackX, fallbackY)
        }

        waitRespectingPause(maxOf(paceMs, 380L))
        var afterNodes = AccessibilityNodeHelper.collectScreenNodes(this)
        if (skipInterstitialAdIfPresent(settings, afterNodes)) {
            afterNodes = AccessibilityNodeHelper.collectScreenNodes(this)
        }

        val stillOnGuestDialog = AccessibilityNodeHelper.isOnGuestLoginScreen(afterNodes, screenW, screenH) ||
            AccessibilityNodeHelper.findGuestButtonNode(afterNodes, screenW, screenH) != null
        val signInBannerStillPresent = guestNode == null && AccessibilityNodeHelper.findBestMatchingNode(
            nodes = afterNodes,
            keywords = listOf("Sign In / Sign Up"),
            clickablePreferred = true,
            minTopY = (screenH * 0.12f).toInt()
        ) != null

        if (!stillOnGuestDialog && !signInBannerStillPresent) {
            ServiceStateBridge.appendLog(
                EnginePhase.GUEST_SIGNUP,
                "Clone #$cloneIndex: Guest Sign-Up confirmed"
            )
            return true
        }

        ServiceStateBridge.appendLog(
            EnginePhase.GUEST_SIGNUP,
            "Clone #$cloneIndex: Guest login still pending, retrying..."
        )
        return false
    }

    /**
     * Step 11: After clicking Claim:
     * 1. Handles any rewarded ad if triggered.
     * 2. Taps OK on reward confirmation popup.
     * 3. Taps Refresh button right next to amount balance.
     * 4. Verifies updated amount in Room DB.
     */
    private suspend fun handlePostClaimOkAndRefresh(
        cloneIndex: Int,
        targetAppName: String,
        settings: AutomationSettings,
        preBalanceText: String,
        preBalanceNum: Double?
    ) {
        val (w, h) = getScreenDimensions()

        // Quick poll for Congratulations! / OK dialog or Ad screen
        for (tick in 0..12) {
            waitRespectingPause(120L)
            var nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            if (skipInterstitialAdIfPresent(settings, nodes)) {
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            }

            val okNode = AccessibilityNodeHelper.findBestMatchingNode(
                nodes = nodes,
                keywords = listOf("OK", "Confirm", "Got it", "Collect", "Sure"),
                clickablePreferred = true,
                minTopY = (h * 0.35f).toInt()
            )
            val hasCongratsDialog = AccessibilityNodeHelper.screenContainsAnyKeyword(
                nodes,
                listOf("Congratulations", "Reward", "Success", "Claimed")
            ) != null
            if (okNode != null || (hasCongratsDialog && tick >= 1)) {
                ServiceStateBridge.appendLog(EnginePhase.CLAIMING_BONUS, "Clone #$cloneIndex: Tapping OK after claim")
                AccessibilityNodeHelper.tapNodeOrPoint(
                    service = this,
                    node = okNode,
                    fallbackX = w * settings.claimOkX,
                    fallbackY = h * settings.claimOkY
                )
                waitRespectingPause(180L)
                break
            }

            // If 7 Day Gifts popup already closed without needing OK, proceed to Refresh
            val giftStillOpen = AccessibilityNodeHelper.screenContainsAnyKeyword(nodes, listOf("7 Day Gifts")) != null
            if (!giftStillOpen && tick >= 3) {
                break
            }
        }

        // Tap Refresh icon right next to the ₹ balance
        if (settings.autoRefreshBalanceEnabled) {
            ServiceStateBridge.updateState { it.copy(phase = EnginePhase.REFRESHING_BALANCE) }
            var nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            if (skipInterstitialAdIfPresent(settings, nodes)) {
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            }
            val refreshNode = AccessibilityNodeHelper.findRefreshButtonNearBalance(nodes, w, h)
            ServiceStateBridge.appendLog(EnginePhase.REFRESHING_BALANCE, "Clone #$cloneIndex: Refreshing amount")
            AccessibilityNodeHelper.tapNodeOrPoint(
                service = this,
                node = refreshNode,
                fallbackX = w * settings.refreshBalanceX,
                fallbackY = h * settings.refreshBalanceY
            )
            waitRespectingPause(280L)
        }

        // Verify updated balance
        ServiceStateBridge.updateState { it.copy(phase = EnginePhase.VERIFYING_BONUS) }
        var postNodes = AccessibilityNodeHelper.collectScreenNodes(this)
        if (skipInterstitialAdIfPresent(settings, postNodes)) {
            postNodes = AccessibilityNodeHelper.collectScreenNodes(this)
        }
        val (postBalanceText, postBalanceNum) = AccessibilityNodeHelper.extractPrimaryBalance(postNodes)
        val confirmationKeyword = AccessibilityNodeHelper.screenContainsAnyKeyword(
            postNodes,
            listOf("Claimed", "Success", "Congratulations", "Received", "Tomorrow", "Added")
        )
        val balanceIncreased = preBalanceNum != null && postBalanceNum != null && postBalanceNum > preBalanceNum
        val giftClosed = AccessibilityNodeHelper.screenContainsAnyKeyword(postNodes, listOf("7 Day Gifts")) == null
        val verified = balanceIncreased || confirmationKeyword != null || giftClosed

        val msg = when {
            balanceIncreased -> "Verified! $preBalanceText → $postBalanceText"
            postBalanceText.isNotBlank() -> "Refreshed balance: $postBalanceText"
            else -> "Gift claimed & refreshed"
        }

        ServiceStateBridge.updateState {
            it.copy(lastVerifiedBalance = postBalanceText.ifBlank { preBalanceText })
        }
        ServiceStateBridge.appendLog(EnginePhase.VERIFYING_BONUS, "Clone #$cloneIndex: $msg", verified)

        automationRepository.recordBonusResult(
            dayNumber = settings.activeDay,
            cloneIndex = cloneIndex,
            targetAppName = targetAppName,
            status = if (verified) BonusClaimStatus.CLAIMED_VERIFIED else BonusClaimStatus.CLAIMED_UNVERIFIED,
            rewardText = AutomationRepository.expectedRewardHint(settings.activeDay),
            preBalance = preBalanceText,
            postBalance = postBalanceText,
            verifiedAdded = verified
        )
    }

    /**
     * Steps 12-13: Immediately exit cloned app via Back arrow and confirm Message Confirmation / Exit APP ? with OK.
     */
    private suspend fun exitClonedAppCleanly(
        settings: AutomationSettings,
        screenW: Int,
        screenH: Int
    ) {
        ServiceStateBridge.appendLog(EnginePhase.EXITING_APP, "Exiting cloned app via Back + Quit OK")
        for (attempt in 1..3) {
            skipInterstitialAdIfPresent(settings)
            performGlobalAction(GLOBAL_ACTION_BACK)
            waitRespectingPause(180L)

            var nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            if (skipInterstitialAdIfPresent(settings, nodes)) {
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            }
            val quitOk = AccessibilityNodeHelper.findQuitConfirmButton(nodes)
            if (quitOk != null) {
                AccessibilityNodeHelper.tapNodeOrPoint(
                    service = this,
                    node = quitOk,
                    fallbackX = screenW * settings.quitOkX,
                    fallbackY = screenH * settings.quitOkY
                )
                waitRespectingPause(180L)
                return
            }

            if (AccessibilityNodeHelper.isOnCloneMasterDashboard(nodes, screenW, screenH)) {
                return
            }
        }
    }

    private suspend fun ensureBackInCloneMaster(
        launchAppName: String,
        packageHint: String,
        paceMs: Long,
        settings: AutomationSettings
    ) {
        val (w, h) = getScreenDimensions()
        var nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        if (skipInterstitialAdIfPresent(settings, nodes)) {
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        }
        if (AccessibilityNodeHelper.isOnCloneMasterDashboard(nodes, w, h)) return

        openAppByNameOrHomeLabel(launchAppName, packageHint)
        for (tick in 0..12) {
            waitRespectingPause(110L)
            var check = AccessibilityNodeHelper.collectScreenNodes(this)
            if (skipInterstitialAdIfPresent(settings, check)) {
                check = AccessibilityNodeHelper.collectScreenNodes(this)
            }
            if (AccessibilityNodeHelper.isOnCloneMasterDashboard(check, w, h)) return
        }
        waitRespectingPause(minOf(paceMs, 180L))
    }

    private suspend fun skipInterstitialAdIfPresent(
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

    private suspend fun dismissPopupTurbo(
        nodes: List<NodeSnapshot>,
        screenW: Int,
        screenH: Int,
        settings: AutomationSettings,
        retryIndex: Int
    ): Boolean {
        val popupKeywords = settings.popupKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }

        when (retryIndex % 3) {
            0 -> {
                val closeNode = AccessibilityNodeHelper.findCloseIconNode(nodes, screenW, screenH, isAdScreen = false)
                AccessibilityNodeHelper.tapNodeOrPoint(
                    service = this,
                    node = closeNode,
                    fallbackX = screenW * settings.popupCloseX,
                    fallbackY = screenH * settings.popupCloseY
                )
            }
            1 -> {
                AccessibilityNodeHelper.performTapAt(
                    this,
                    screenW * settings.popupCloseX,
                    screenH * settings.popupCloseY
                )
            }
            else -> {
                AccessibilityNodeHelper.performTapAt(this, screenW * 0.910f, screenH * 0.132f)
                waitRespectingPause(150L)
                val checkNodes = AccessibilityNodeHelper.collectScreenNodes(this)
                if (AccessibilityNodeHelper.screenContainsAnyKeyword(checkNodes, popupKeywords) != null) {
                    AccessibilityNodeHelper.performTapAt(
                        this,
                        screenW * settings.giftPopupCloseX,
                        screenH * settings.giftPopupCloseY
                    )
                }
            }
        }

        waitRespectingPause(220L)
        val afterNodes = AccessibilityNodeHelper.collectScreenNodes(this)
        return AccessibilityNodeHelper.screenContainsAnyKeyword(afterNodes, popupKeywords) == null
    }

    private suspend fun handleAdScreenTurbo(settings: AutomationSettings) {
        val (w, h) = getScreenDimensions()
        var nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        val detectedSeconds = AccessibilityNodeHelper.extractAdCountdownSeconds(nodes, h)
        val maxWaitSec = (detectedSeconds ?: settings.minAdWaitSeconds).coerceIn(2, 45)

        ServiceStateBridge.appendLog(
            EnginePhase.WATCHING_AD,
            "Ad detected — watching (${maxWaitSec}s timer)"
        )

        var elapsedMs = 0L
        val maxWaitMs = (maxWaitSec + 1) * 1000L
        while (elapsedMs < maxWaitMs) {
            val remainingSec = ((maxWaitMs - elapsedMs) / 1000L).toInt().coerceAtLeast(1)
            ServiceStateBridge.updateState {
                it.copy(
                    phase = EnginePhase.WATCHING_AD,
                    adCountdownRemainingSec = remainingSec,
                    statusDetail = "Ad timer (${remainingSec}s)"
                )
            }

            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()
            // Exit ad wait immediately if ad closed itself or target app already appeared
            if (AccessibilityNodeHelper.isOnTargetAppHomeScreen(nodes) ||
                (!AccessibilityNodeHelper.detectAdScreen(nodes, activePkg, w, h) && elapsedMs >= 1000L)
            ) {
                ServiceStateBridge.updateState { it.copy(adCountdownRemainingSec = 0) }
                return
            }

            // If Skip / >> / Close Ad button is already clickable before timer ends, tap it immediately!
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
            if (AccessibilityNodeHelper.isOnTargetAppHomeScreen(nodes) ||
                (!AccessibilityNodeHelper.detectAdScreen(nodes, activePkg, w, h) && attempt > 1)
            ) {
                ServiceStateBridge.appendLog(EnginePhase.SKIPPING_AD, "Ad skipped in ${attempt - 1} click(s)")
                return
            }

            ServiceStateBridge.appendLog(EnginePhase.SKIPPING_AD, "Ad skip click $attempt/$maxAttempts")
            val closeNode = AccessibilityNodeHelper.findCloseIconNode(nodes, w, h, isAdScreen = true)
            val useLeft = attempt == 2 && closeNode == null
            val fx = if (useLeft) w * settings.adSkipTopLeftX else w * settings.adSkipTopRightX
            val fy = if (useLeft) h * settings.adSkipTopLeftY else h * settings.adSkipTopRightY

            AccessibilityNodeHelper.tapNodeOrPoint(this, closeNode, fx, fy)
            waitRespectingPause(450L)
        }
    }

    private suspend fun tryExecuteCustomRules(
        rules: List<AutomationRuleEntity>,
        nodes: List<NodeSnapshot>,
        screenW: Int,
        screenH: Int
    ): Boolean {
        for (rule in rules) {
            if (!rule.isEnabled || rule.actionType != RuleActionType.CUSTOM_TAP) continue
            val triggers = rule.triggerKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            if (triggers.isNotEmpty() && AccessibilityNodeHelper.screenContainsAnyKeyword(nodes, triggers) == null) {
                continue
            }
            val targets = rule.targetNodeKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val matched = AccessibilityNodeHelper.findBestMatchingNode(nodes, targets, clickablePreferred = true)
            if (matched != null || targets.isEmpty()) {
                if (rule.waitSeconds > 0) {
                    waitRespectingPause(rule.waitSeconds * 1000L)
                }
                repeat(rule.repeatClicks.coerceIn(1, 5)) {
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        this,
                        matched,
                        screenW * rule.fallbackX,
                        screenH * rule.fallbackY
                    )
                    waitRespectingPause(220L)
                }
                ServiceStateBridge.appendLog(EnginePhase.CLAIMING_BONUS, "Executed rule '${rule.name}'")
                return true
            }
        }
        return false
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
