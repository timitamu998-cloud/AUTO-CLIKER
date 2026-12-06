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

        serviceScope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                latestSettings = settings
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
        // Active automation polls fresh accessibility node trees directly for fast response.
    }

    override fun onInterrupt() {
        stopAutomation()
    }

    override fun onDestroy() {
        super.onDestroy()
        ServiceStateBridge.commandListener = null
        ServiceStateBridge.setServiceConnected(false)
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
            val totalClones = settings.cloneCount.coerceIn(1, 5)
            val paceMs = settings.stepDelayMs.coerceIn(250L, 4000L)

            ServiceStateBridge.updateState {
                it.copy(
                    isRunning = true,
                    isPaused = false,
                    currentCloneIndex = 1,
                    totalClones = totalClones,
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

                // Wait quickly until the launched app's window appears
                waitForScreenReady(maxWaitMs = 2500L, excludePackage = packageName)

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

                for (cloneIdx in 1..totalClones) {
                    ServiceStateBridge.updateState {
                        it.copy(
                            currentCloneIndex = cloneIdx,
                            phase = if (shouldCreateNewClones) EnginePhase.CLONING_SETUP else EnginePhase.OPENING_CLONE
                        )
                    }

                    if (isCloneMasterMode) {
                        if (shouldCreateNewClones) {
                            val createdAndOpened = createAndOpenCloneInCloneMaster(
                                targetAppName = targetAppName,
                                cloneIdx = cloneIdx,
                                paceMs = paceMs
                            )
                            if (!createdAndOpened) {
                                ServiceStateBridge.appendLog(
                                    EnginePhase.CLONING_SETUP,
                                    "Clone #$cloneIdx creation/open fallback active",
                                    isSuccess = false
                                )
                            }
                        } else {
                            val cloneOpened = openCloneCardInCloneMaster(
                                targetAppName = targetAppName,
                                cloneIndex = cloneIdx,
                                openNewest = false,
                                paceMs = paceMs
                            )
                            if (!cloneOpened) {
                                ServiceStateBridge.appendLog(
                                    EnginePhase.OPENING_CLONE,
                                    "Clone #$cloneIdx for '$targetAppName' not visible; checking active window",
                                    isSuccess = false
                                )
                            }
                        }
                        waitRespectingPause(paceMs + 450L)
                    }

                    runInAppWorkflowForClone(
                        cloneIndex = cloneIdx,
                        targetAppName = targetAppName,
                        settings = settings,
                        rules = rules
                    )

                    if (cloneIdx < totalClones && isCloneMasterMode) {
                        ServiceStateBridge.appendLog(
                            EnginePhase.LAUNCHING_APP,
                            "Returning to $launchLabel for Clone #${cloneIdx + 1}"
                        )
                        openAppByNameOrHomeLabel(launchLabel, settings.launchPackageHint)
                        waitForScreenReady(maxWaitMs = 2200L, excludePackage = packageName)
                    }
                }

                if (shouldCreateNewClones) {
                    settingsRepository.updateSettings { it.copy(clonesAlreadyCreated = true) }
                }

                ServiceStateBridge.appendLog(
                    EnginePhase.COMPLETED,
                    "Completed Day ${settings.activeDay} automation across $totalClones clones"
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
                statusDetail = if (isPausedFlag) "Automation paused" else "Resumed automation"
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
                ServiceStateBridge.appendLog(
                    EnginePhase.LAUNCHING_APP,
                    "Opened ${candidate.appName}"
                )
                return true
            }
        }

        performGlobalAction(GLOBAL_ACTION_HOME)
        waitRespectingPause(550L)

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
                if (tapped) {
                    ServiceStateBridge.appendLog(EnginePhase.LAUNCHING_APP, "Tapped icon '$appName'")
                    return true
                }
            }
            if (attempt < 2) {
                AccessibilityNodeHelper.performSwipe(this, w * 0.85f, h * 0.5f, w * 0.15f, h * 0.5f)
                waitRespectingPause(450L)
            }
        }
        return false
    }

    /**
     * Exact Clone Master workflow:
     * 1. On Clone Master Dashboard -> tap bottom-right green '+' FAB (never the top search bar!).
     * 2. Wait for App Picker list to load.
     * 3. Tap top-right magnifying glass Search icon.
     * 4. Type targetAppName into search field.
     * 5. Tap matching target app row below header.
     * 6. Wait for clone creation & open the newly created clone.
     */
    private suspend fun createAndOpenCloneInCloneMaster(
        targetAppName: String,
        cloneIdx: Int,
        paceMs: Long
    ): Boolean {
        val (w, h) = getScreenDimensions()
        ServiceStateBridge.appendLog(
            EnginePhase.CLONING_SETUP,
            "Creating Clone #$cloneIdx for '$targetAppName' via + button"
        )

        var nodes = AccessibilityNodeHelper.collectScreenNodes(this)

        // Step A: If on Clone Master Dashboard, tap bottom-right '+' circular FAB
        if (!AccessibilityNodeHelper.isOnCloneMasterAppPicker(nodes)) {
            val plusFab = AccessibilityNodeHelper.findCloneMasterPlusFab(nodes, w, h)
            AccessibilityNodeHelper.tapNodeOrPoint(
                service = this,
                node = plusFab,
                fallbackX = w * 0.833f,
                fallbackY = h * 0.870f
            )

            // Smart-poll until App Picker loads
            var loaded = false
            for (tick in 0..14) {
                waitRespectingPause(250L)
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
                if (AccessibilityNodeHelper.isOnCloneMasterAppPicker(nodes) ||
                    AccessibilityNodeHelper.findAppPickerSearchIcon(nodes, w, h) != null
                ) {
                    loaded = true
                    break
                }
            }
            if (!loaded) {
                // Retry tapping '+' FAB once if Clone Master was still animating
                AccessibilityNodeHelper.performTapAt(this, w * 0.833f, h * 0.870f)
                waitRespectingPause(750L)
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            }
        }

        // Step B: On App Picker screen, tap top-right Search icon
        val searchIcon = AccessibilityNodeHelper.findAppPickerSearchIcon(nodes, w, h)
        if (!nodes.any { it.isEditable && it.bounds.centerY() < h * 0.16f }) {
            AccessibilityNodeHelper.tapNodeOrPoint(
                service = this,
                node = searchIcon,
                fallbackX = w * 0.82f,
                fallbackY = h * 0.08f
            )
            waitRespectingPause(350L)
        }

        // Step C: Find editable search box and input targetAppName
        var searchBox: NodeSnapshot? = null
        for (tick in 0..8) {
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            searchBox = nodes.firstOrNull { it.isEditable && it.bounds.centerY() < h * 0.22f }
            if (searchBox != null) break
            waitRespectingPause(200L)
        }

        if (searchBox != null) {
            AccessibilityNodeHelper.setNodeText(searchBox, targetAppName)
            waitRespectingPause(450L)
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        } else {
            // If search input didn't open, scroll app list up to locate target app
            var swipes = 0
            while (swipes < 4) {
                val found = AccessibilityNodeHelper.findBestMatchingNode(
                    nodes = nodes,
                    keywords = listOf(targetAppName),
                    clickablePreferred = false,
                    minTopY = (h * 0.14f).toInt(),
                    excludeEditable = true
                )
                if (found != null) break
                AccessibilityNodeHelper.performSwipe(this, w * 0.5f, h * 0.78f, w * 0.5f, h * 0.25f)
                waitRespectingPause(350L)
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
                swipes++
            }
        }

        // Step D: Poll for filtered target row below header (exclude the search box!)
        var targetRow: NodeSnapshot? = null
        for (tick in 0..8) {
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            targetRow = AccessibilityNodeHelper.findBestMatchingNode(
                nodes = nodes,
                keywords = listOf(targetAppName),
                clickablePreferred = false,
                minTopY = (h * 0.14f).toInt(),
                excludeEditable = true
            )
            if (targetRow != null) break
            waitRespectingPause(220L)
        }

        if (targetRow == null) {
            ServiceStateBridge.appendLog(
                EnginePhase.CLONING_SETUP,
                "Could not find '$targetAppName' in Clone Master search",
                isSuccess = false
            )
            return false
        }

        // Tap the app row to clone it
        AccessibilityNodeHelper.tapNodeOrPoint(
            service = this,
            node = targetRow,
            fallbackX = targetRow.bounds.centerX().toFloat(),
            fallbackY = targetRow.bounds.centerY().toFloat()
        )
        ServiceStateBridge.appendLog(
            EnginePhase.CLONING_SETUP,
            "Selected '$targetAppName' for Clone #$cloneIdx"
        )

        // Step E: Handle any confirmation dialog ("Clone" / "Create" / "OK") or auto-return to dashboard
        for (tick in 0..10) {
            waitRespectingPause(300L)
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val confirmBtn = AccessibilityNodeHelper.findBestMatchingNode(
                nodes = nodes,
                keywords = listOf("Clone", "Create", "Install", "OK", "Confirm"),
                clickablePreferred = true,
                minTopY = (h * 0.20f).toInt()
            )
            if (confirmBtn != null && !confirmBtn.combinedLabel.contains("Clone Master", ignoreCase = true)) {
                AccessibilityNodeHelper.tapNodeOrPoint(
                    service = this,
                    node = confirmBtn,
                    fallbackX = confirmBtn.bounds.centerX().toFloat(),
                    fallbackY = confirmBtn.bounds.centerY().toFloat()
                )
                waitRespectingPause(500L)
                continue
            }

            // Check if Clone Master already returned to Dashboard or launched the clone directly
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()
            if (!AccessibilityNodeHelper.isOnCloneMasterAppPicker(nodes)) {
                if (activePkg.contains("win", ignoreCase = true) ||
                    AccessibilityNodeHelper.screenContainsAnyKeyword(
                        nodes,
                        listOf("First Deposit", "100% Cashback", "Sign In / Sign Up", "7 Day Gifts")
                    ) != null
                ) {
                    return true
                }
                if (AccessibilityNodeHelper.findCloneMasterPlusFab(nodes, w, h) != null) {
                    break
                }
            }
        }

        // Step F: Open the newly created clone card from Clone Master dashboard
        return openCloneCardInCloneMaster(
            targetAppName = targetAppName,
            cloneIndex = cloneIdx,
            openNewest = true,
            paceMs = paceMs
        )
    }

    private suspend fun openCloneCardInCloneMaster(
        targetAppName: String,
        cloneIndex: Int,
        openNewest: Boolean,
        paceMs: Long
    ): Boolean {
        val (w, h) = getScreenDimensions()
        val nodes = AccessibilityNodeHelper.collectScreenNodes(this)

        // Exclude top search bar (y <= 0.26 * h) and '...' menu (x >= 0.80 * w)
        val cloneCards = nodes.filter {
            it.combinedLabel.contains(targetAppName, ignoreCase = true) &&
                !it.isEditable &&
                it.bounds.centerY() > h * 0.26f &&
                it.bounds.centerX() < w * 0.80f
        }.sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))

        val picked = if (openNewest) {
            cloneCards.lastOrNull()
        } else {
            cloneCards.getOrNull(cloneIndex - 1) ?: cloneCards.firstOrNull()
        }

        if (picked != null) {
            val tapped = AccessibilityNodeHelper.tapNodeOrPoint(
                service = this,
                node = picked,
                fallbackX = picked.bounds.centerX().toFloat(),
                fallbackY = picked.bounds.centerY().toFloat()
            )
            if (tapped) {
                ServiceStateBridge.appendLog(
                    EnginePhase.OPENING_CLONE,
                    "Opening Clone #$cloneIndex of '$targetAppName'"
                )
                waitRespectingPause(paceMs)
                return true
            }
        }
        return false
    }

    private suspend fun runInAppWorkflowForClone(
        cloneIndex: Int,
        targetAppName: String,
        settings: AutomationSettings,
        rules: List<AutomationRuleEntity>
    ) {
        val (w, h) = getScreenDimensions()
        val paceMs = settings.stepDelayMs.coerceIn(250L, 4000L)
        val popupKeywords = settings.popupKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }

        var preClaimBalanceText = ""
        var preClaimBalanceNum: Double? = null
        var claimedAttempted = false
        var verifiedAdded = false
        var guestSignedUp = false
        var popupDismissRetries = 0
        var openedBonusTabOnce = false

        for (cycle in 1..14) {
            waitRespectingPause(if (cycle == 1) paceMs + 400L else paceMs)
            val nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()

            val (balText, balNum) = AccessibilityNodeHelper.extractPrimaryBalance(nodes)
            if (balText.isNotBlank() && preClaimBalanceText.isBlank()) {
                preClaimBalanceText = balText
                preClaimBalanceNum = balNum
            }

            // 1. Smart Ad Detection & Multi-Click Skipping
            if (settings.smartAdSkipEnabled && AccessibilityNodeHelper.detectAdScreen(nodes, activePkg)) {
                handleAdScreen(settings)
                continue
            }

            // 2. Dismiss Unwanted Popups FIRST if Cashback / First Deposit is blocking screen
            if (settings.dismissPopupsEnabled) {
                val popupMatch = AccessibilityNodeHelper.screenContainsAnyKeyword(nodes, popupKeywords)
                if (popupMatch != null) {
                    ServiceStateBridge.appendLog(
                        EnginePhase.DISMISSING_POPUP,
                        "Clone #$cloneIndex: Closing popup ($popupMatch) [try ${popupDismissRetries + 1}]"
                    )
                    val dismissed = dismissPopupWithRetry(nodes, w, h, settings, popupDismissRetries)
                    popupDismissRetries++
                    if (dismissed) {
                        popupDismissRetries = 0
                    }
                    continue
                } else {
                    popupDismissRetries = 0
                }
            }

            // 3. Guest Account Sign-Up (Sign In / Sign Up -> Guest)
            if (settings.guestSignUpEnabled && !guestSignedUp) {
                val signInNode = AccessibilityNodeHelper.findBestMatchingNode(
                    nodes = nodes,
                    keywords = listOf("Sign In / Sign Up", "Sign Up", "Register", "Sign In"),
                    clickablePreferred = true,
                    minTopY = (h * 0.12f).toInt()
                )
                if (signInNode != null) {
                    ServiceStateBridge.appendLog(
                        EnginePhase.GUEST_SIGNUP,
                        "Clone #$cloneIndex: Opening Sign In / Sign Up"
                    )
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        service = this,
                        node = signInNode,
                        fallbackX = w * settings.signInButtonX,
                        fallbackY = h * settings.signInButtonY
                    )

                    // Smart poll for Guest button instead of blind long wait
                    var guestNode: NodeSnapshot? = null
                    for (tick in 0..8) {
                        waitRespectingPause(280L)
                        val authNodes = AccessibilityNodeHelper.collectScreenNodes(this)
                        guestNode = AccessibilityNodeHelper.findBestMatchingNode(
                            nodes = authNodes,
                            keywords = listOf("Guest", "Guest Account", "Play as Guest", "Quick Login", "Visitor", "Try Now"),
                            clickablePreferred = true
                        )
                        if (guestNode != null) break
                    }

                    AccessibilityNodeHelper.tapNodeOrPoint(
                        service = this,
                        node = guestNode,
                        fallbackX = w * settings.guestOptionX,
                        fallbackY = h * settings.guestOptionY
                    )
                    guestSignedUp = true
                    ServiceStateBridge.appendLog(
                        EnginePhase.GUEST_SIGNUP,
                        "Clone #$cloneIndex: Selected Guest Sign-Up"
                    )
                    waitRespectingPause(paceMs + 350L)
                    continue
                }
            }

            // 4. 7-Day Gifts / Daily Bonus Claim & Verification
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
                        "Clone #$cloneIndex: Tapping Claim for Day ${settings.activeDay} bonus"
                    )
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        service = this,
                        node = claimNode,
                        fallbackX = w * settings.claimButtonX,
                        fallbackY = h * settings.claimButtonY
                    )
                    claimedAttempted = true
                    waitRespectingPause(1000L)

                    val postNodes = AccessibilityNodeHelper.collectScreenNodes(this)
                    val postPkg = postNodes.firstOrNull()?.packageName.orEmpty()
                    if (settings.smartAdSkipEnabled && AccessibilityNodeHelper.detectAdScreen(postNodes, postPkg)) {
                        handleAdScreen(settings)
                    }

                    verifiedAdded = verifyBonusAdded(
                        cloneIndex = cloneIndex,
                        targetAppName = targetAppName,
                        dayNumber = settings.activeDay,
                        preBalanceText = preClaimBalanceText,
                        preBalanceNum = preClaimBalanceNum
                    )
                    if (verifiedAdded) break
                    continue
                }
            }

            // 5. Try custom user-defined Smart Rules
            if (tryExecuteCustomRules(rules, nodes, w, h)) {
                continue
            }

            // 6. Open Promotion / Get ₹200 / Bonus tab once if 7-Day Gift modal didn't auto-appear
            if (settings.dailyBonusClaimEnabled && !claimedAttempted && !openedBonusTabOnce) {
                val bonusTab = AccessibilityNodeHelper.findBestMatchingNode(
                    nodes = nodes,
                    keywords = listOf("Get ₹200", "Promotion", "Bonus", "Gifts", "Activity"),
                    clickablePreferred = true
                )
                if (bonusTab != null) {
                    openedBonusTabOnce = true
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        service = this,
                        node = bonusTab,
                        fallbackX = bonusTab.bounds.centerX().toFloat(),
                        fallbackY = bonusTab.bounds.centerY().toFloat()
                    )
                    waitRespectingPause(paceMs + 300L)
                    continue
                }
            }

            if (claimedAttempted) break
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
        }
    }

    /**
     * Dismisses blocking popups like 'First Deposit 100% Cashback' reliably:
     * Attempt 0: exact close node (without false 'x' substring matches) or calibrated popupCloseX/Y.
     * Attempt 1: direct tap on calibrated popupCloseX/Y (0.933, 0.120).
     * Attempt 2: secondary top-right modal corner (0.910, 0.132) / gift close (0.89, 0.25) / Back.
     */
    private suspend fun dismissPopupWithRetry(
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
                waitRespectingPause(250L)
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

        waitRespectingPause(420L)
        val afterNodes = AccessibilityNodeHelper.collectScreenNodes(this)
        val stillVisible = AccessibilityNodeHelper.screenContainsAnyKeyword(afterNodes, popupKeywords) != null
        if (!stillVisible) {
            ServiceStateBridge.appendLog(EnginePhase.DISMISSING_POPUP, "Popup closed cleanly")
        }
        return !stillVisible
    }

    private suspend fun handleAdScreen(settings: AutomationSettings) {
        val (w, h) = getScreenDimensions()
        var nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        val detectedSeconds = AccessibilityNodeHelper.extractAdCountdownSeconds(nodes)
        val waitTotal = (detectedSeconds ?: settings.minAdWaitSeconds).coerceIn(3, 45) + 1

        ServiceStateBridge.appendLog(
            EnginePhase.WATCHING_AD,
            "Ad detected — waiting ${waitTotal}s compulsory timer"
        )

        for (remaining in waitTotal downTo 1) {
            ServiceStateBridge.updateState {
                it.copy(
                    phase = EnginePhase.WATCHING_AD,
                    adCountdownRemainingSec = remaining,
                    statusDetail = "Watching compulsory ad (${remaining}s)"
                )
            }
            waitRespectingPause(1000L)

            if (remaining <= 2) {
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
                val skipNow = AccessibilityNodeHelper.findBestMatchingNode(
                    nodes,
                    listOf("Skip", ">>", "Close Ad"),
                    clickablePreferred = true
                )
                if (skipNow != null) break
            }
        }

        ServiceStateBridge.updateState { it.copy(adCountdownRemainingSec = 0) }

        val maxAttempts = settings.maxAdSkipClicks.coerceIn(1, 5)
        for (attempt in 1..maxAttempts) {
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()
            if (!AccessibilityNodeHelper.detectAdScreen(nodes, activePkg) && attempt > 1) {
                ServiceStateBridge.appendLog(EnginePhase.SKIPPING_AD, "Ad skipped after ${attempt - 1} click(s)")
                return
            }

            ServiceStateBridge.appendLog(EnginePhase.SKIPPING_AD, "Ad skip attempt $attempt/$maxAttempts")
            val closeNode = AccessibilityNodeHelper.findCloseIconNode(nodes, w, h, isAdScreen = true)
            val useLeft = attempt == 2 && closeNode == null
            val fx = if (useLeft) w * settings.adSkipTopLeftX else w * settings.adSkipTopRightX
            val fy = if (useLeft) h * settings.adSkipTopLeftY else h * settings.adSkipTopRightY

            AccessibilityNodeHelper.tapNodeOrPoint(this, closeNode, fx, fy)
            waitRespectingPause(1100L)
        }
    }

    private suspend fun verifyBonusAdded(
        cloneIndex: Int,
        targetAppName: String,
        dayNumber: Int,
        preBalanceText: String,
        preBalanceNum: Double?
    ): Boolean {
        ServiceStateBridge.updateState { it.copy(phase = EnginePhase.VERIFYING_BONUS) }
        waitRespectingPause(850L)

        val nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        val (postBalanceText, postBalanceNum) = AccessibilityNodeHelper.extractPrimaryBalance(nodes)

        val confirmationKeyword = AccessibilityNodeHelper.screenContainsAnyKeyword(
            nodes,
            listOf("Claimed", "Success", "Congratulations", "Received", "Tomorrow", "Added")
        )
        val balanceIncreased = preBalanceNum != null && postBalanceNum != null && postBalanceNum > preBalanceNum
        val popupStillOpen = AccessibilityNodeHelper.screenContainsAnyKeyword(nodes, listOf("7 Day Gifts")) != null

        val verified = balanceIncreased || confirmationKeyword != null || !popupStillOpen
        val status = if (verified) BonusClaimStatus.CLAIMED_VERIFIED else BonusClaimStatus.CLAIMED_UNVERIFIED

        val verificationMsg = when {
            balanceIncreased -> "Bonus verified! Balance $preBalanceText → $postBalanceText"
            confirmationKeyword != null -> "Bonus verified ($confirmationKeyword)"
            !popupStillOpen -> "Claimed & gift popup completed"
            else -> "Claim tapped; check wallet balance"
        }

        ServiceStateBridge.updateState {
            it.copy(lastVerifiedBalance = postBalanceText.ifBlank { preBalanceText })
        }
        ServiceStateBridge.appendLog(EnginePhase.VERIFYING_BONUS, "Clone #$cloneIndex: $verificationMsg", verified)

        automationRepository.recordBonusResult(
            dayNumber = dayNumber,
            cloneIndex = cloneIndex,
            targetAppName = targetAppName,
            status = status,
            rewardText = AutomationRepository.expectedRewardHint(dayNumber),
            preBalance = preBalanceText,
            postBalance = postBalanceText,
            verifiedAdded = verified
        )
        return verified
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
                    waitRespectingPause(350L)
                }
                ServiceStateBridge.appendLog(EnginePhase.CLAIMING_BONUS, "Executed rule '${rule.name}'")
                return true
            }
        }
        return false
    }

    private suspend fun waitForScreenReady(maxWaitMs: Long, excludePackage: String) {
        var elapsed = 0L
        while (elapsed < maxWaitMs) {
            val nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()
            if (nodes.isNotEmpty() && activePkg.isNotBlank() && activePkg != excludePackage) {
                waitRespectingPause(350L)
                return
            }
            waitRespectingPause(220L)
            elapsed += 220L
        }
    }

    private suspend fun waitRespectingPause(durationMs: Long) {
        var remaining = durationMs
        while (remaining > 0) {
            while (isPausedFlag) {
                delay(200L)
            }
            val step = minOf(remaining, 200L)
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
