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
        // Event stream triggers system accessibility updates; active automation queries fresh trees on demand.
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

                // Step 1: Launch configured app (e.g. Clone Master or Gallery or custom app)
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
                waitRespectingPause(settings.stepDelayMs + 800L)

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

                // Step 2: One-time clone setup inside Clone Master (if enabled and not yet completed)
                if (isCloneMasterMode && settings.oneTimeCloneSetupEnabled && !settings.clonesAlreadyCreated) {
                    performOneTimeCloningInCloneMaster(targetAppName, totalClones, settings.stepDelayMs)
                    settingsRepository.updateSettings { it.copy(clonesAlreadyCreated = true) }
                }

                // Step 3: Process each parallel clone (default 2 clones)
                for (cloneIdx in 1..totalClones) {
                    ServiceStateBridge.updateState {
                        it.copy(
                            currentCloneIndex = cloneIdx,
                            phase = EnginePhase.OPENING_CLONE
                        )
                    }

                    if (isCloneMasterMode) {
                        val cloneOpened = openNthCloneInCloneMaster(targetAppName, cloneIdx, settings.stepDelayMs)
                        if (!cloneOpened) {
                            ServiceStateBridge.appendLog(
                                EnginePhase.OPENING_CLONE,
                                "Clone #$cloneIdx for '$targetAppName' not visible; running screen checks on active window",
                                isSuccess = false
                            )
                        }
                        waitRespectingPause(settings.stepDelayMs + 1200L)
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
                        waitRespectingPause(settings.stepDelayMs + 600L)
                    }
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
        ServiceStateBridge.appendLog(EnginePhase.LAUNCHING_APP, "Looking for app '$appName'...")

        // Strategy A: Resolve installed launcher package
        val candidate = automationRepository.resolveAppPackageByName(appName, packageHint)
        if (candidate != null) {
            val launchIntent = packageManager.getLaunchIntentForPackage(candidate.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            if (launchIntent != null) {
                startActivity(launchIntent)
                ServiceStateBridge.appendLog(
                    EnginePhase.LAUNCHING_APP,
                    "Opened ${candidate.appName} (${candidate.packageName})"
                )
                return true
            }
        }

        // Strategy B: Go to Home Screen and tap the icon matching the exact mobile screen label
        performGlobalAction(GLOBAL_ACTION_HOME)
        waitRespectingPause(1000L)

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
                    ServiceStateBridge.appendLog(
                        EnginePhase.LAUNCHING_APP,
                        "Tapped home icon '$appName'"
                    )
                    return true
                }
            }
            // Swipe left/right to check next home page if needed
            val (w, h) = getScreenDimensions()
            if (attempt < 2) {
                AccessibilityNodeHelper.performSwipe(this, w * 0.85f, h * 0.5f, w * 0.15f, h * 0.5f)
                waitRespectingPause(700L)
            }
        }
        return false
    }

    private suspend fun performOneTimeCloningInCloneMaster(
        targetAppName: String,
        cloneCount: Int,
        stepDelayMs: Long
    ) {
        ServiceStateBridge.appendLog(
            EnginePhase.CLONING_SETUP,
            "One-time setup: cloning '$targetAppName' x$cloneCount in Clone Master"
        )
        val (w, h) = getScreenDimensions()

        for (i in 1..cloneCount) {
            waitRespectingPause(stepDelayMs)
            var nodes = AccessibilityNodeHelper.collectScreenNodes(this)

            // If we are on Clone Master dashboard, tap Add / + button to reach app picker
            val addBtn = AccessibilityNodeHelper.findBestMatchingNode(
                nodes,
                listOf("Add App", "Clone", "Add", "+"),
                clickablePreferred = true
            )
            if (addBtn != null && !nodes.any { it.combinedLabel.contains(targetAppName, ignoreCase = true) }) {
                AccessibilityNodeHelper.tapNodeOrPoint(this, addBtn, w * 0.85f, h * 0.88f)
                waitRespectingPause(stepDelayMs)
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            }

            // Try Search icon or EditText in Clone Master app picker
            val searchBtn = AccessibilityNodeHelper.findBestMatchingNode(
                nodes,
                listOf("Search", "search_button", "action_search"),
                clickablePreferred = true
            )
            if (searchBtn != null) {
                AccessibilityNodeHelper.tapNodeOrPoint(this, searchBtn, w * 0.82f, h * 0.08f)
                waitRespectingPause(700L)
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
                val editable = nodes.firstOrNull { it.isEditable }
                if (editable != null) {
                    AccessibilityNodeHelper.setNodeText(editable, targetAppName)
                    waitRespectingPause(900L)
                    nodes = AccessibilityNodeHelper.collectScreenNodes(this)
                }
            }

            // Scroll up to 4 times if target app isn't yet visible
            var targetNode = AccessibilityNodeHelper.findBestMatchingNode(
                nodes,
                listOf(targetAppName),
                clickablePreferred = false
            )
            var swipes = 0
            while (targetNode == null && swipes < 4) {
                AccessibilityNodeHelper.performSwipe(this, w * 0.5f, h * 0.78f, w * 0.5f, h * 0.25f)
                waitRespectingPause(800L)
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
                targetNode = AccessibilityNodeHelper.findBestMatchingNode(nodes, listOf(targetAppName), false)
                swipes++
            }

            if (targetNode != null) {
                AccessibilityNodeHelper.tapNodeOrPoint(
                    this,
                    targetNode,
                    targetNode.bounds.centerX().toFloat(),
                    targetNode.bounds.centerY().toFloat()
                )
                waitRespectingPause(stepDelayMs)
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
                val confirmClone = AccessibilityNodeHelper.findBestMatchingNode(
                    nodes,
                    listOf("Clone", "Create", "Install", "Add", "OK", "Confirm"),
                    clickablePreferred = true
                )
                if (confirmClone != null) {
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        this,
                        confirmClone,
                        confirmClone.bounds.centerX().toFloat(),
                        confirmClone.bounds.centerY().toFloat()
                    )
                    waitRespectingPause(stepDelayMs + 1000L)
                }
                ServiceStateBridge.appendLog(
                    EnginePhase.CLONING_SETUP,
                    "Created Clone #$i of '$targetAppName'"
                )
            } else {
                ServiceStateBridge.appendLog(
                    EnginePhase.CLONING_SETUP,
                    "Could not find '$targetAppName' in Clone Master list for Clone #$i",
                    isSuccess = false
                )
            }
        }
    }

    private suspend fun openNthCloneInCloneMaster(
        targetAppName: String,
        cloneIndex: Int,
        stepDelayMs: Long
    ): Boolean {
        val nodes = AccessibilityNodeHelper.collectScreenNodes(this)
        val matches = nodes.filter {
            it.combinedLabel.contains(targetAppName, ignoreCase = true) &&
                it.bounds.centerY() > getScreenDimensions().second * 0.12f
        }.sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))

        val picked = matches.getOrNull(cloneIndex - 1) ?: matches.firstOrNull()
        if (picked != null) {
            val tapped = AccessibilityNodeHelper.tapNodeOrPoint(
                this,
                picked,
                picked.bounds.centerX().toFloat(),
                picked.bounds.centerY().toFloat()
            )
            if (tapped) {
                ServiceStateBridge.appendLog(
                    EnginePhase.OPENING_CLONE,
                    "Opening Clone #$cloneIndex of '$targetAppName'"
                )
                waitRespectingPause(stepDelayMs)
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
        val popupKeywords = settings.popupKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        var preClaimBalanceText = ""
        var preClaimBalanceNum: Double? = null
        var claimedAttempted = false
        var verifiedAdded = false
        var guestSignedUp = false

        // Up to 8 intelligent observation cycles per clone
        for (cycle in 1..8) {
            waitRespectingPause(settings.stepDelayMs)
            val nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()

            // Snapshot balance if visible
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

            // 2. 7-Day Gifts / Daily Bonus Claim & Verification
            if (settings.dailyBonusClaimEnabled && !claimedAttempted) {
                val hasSevenDayGift = AccessibilityNodeHelper.screenContainsAnyKeyword(
                    nodes,
                    listOf("7 Day Gifts", "Daily Bonus", "DAY 1", "DAY 7")
                ) != null
                val claimNode = AccessibilityNodeHelper.findBestMatchingNode(
                    nodes,
                    listOf("Claim", "Collect", "Receive"),
                    clickablePreferred = true
                )

                if (hasSevenDayGift || claimNode != null) {
                    ServiceStateBridge.appendLog(
                        EnginePhase.CLAIMING_BONUS,
                        "Clone #$cloneIndex: Tapping Claim for Day ${settings.activeDay} bonus"
                    )
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        this,
                        claimNode,
                        w * settings.claimButtonX,
                        h * settings.claimButtonY
                    )
                    claimedAttempted = true
                    waitRespectingPause(2200L)

                    // Handle ad if claiming triggered a rewarded video ad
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
                    continue
                }
            }

            // 3. Dismiss Unwanted Popups (e.g. First Deposit 100% Cashback)
            if (settings.dismissPopupsEnabled) {
                val popupMatch = AccessibilityNodeHelper.screenContainsAnyKeyword(nodes, popupKeywords)
                if (popupMatch != null) {
                    ServiceStateBridge.appendLog(
                        EnginePhase.DISMISSING_POPUP,
                        "Clone #$cloneIndex: Dismissing popup ($popupMatch)"
                    )
                    val closeNode = AccessibilityNodeHelper.findCloseIconNode(nodes, w, h)
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        this,
                        closeNode,
                        w * settings.popupCloseX,
                        h * settings.popupCloseY
                    )
                    waitRespectingPause(1200L)
                    continue
                }
            }

            // 4. Guest Account Sign-Up (Sign In / Sign Up -> Guest)
            if (settings.guestSignUpEnabled && !guestSignedUp) {
                val signInNode = AccessibilityNodeHelper.findBestMatchingNode(
                    nodes,
                    listOf("Sign In / Sign Up", "Sign Up", "Register", "Sign In"),
                    clickablePreferred = true
                )
                if (signInNode != null) {
                    ServiceStateBridge.appendLog(
                        EnginePhase.GUEST_SIGNUP,
                        "Clone #$cloneIndex: Opening Sign In / Sign Up"
                    )
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        this,
                        signInNode,
                        w * settings.signInButtonX,
                        h * settings.signInButtonY
                    )
                    waitRespectingPause(1800L)

                    val authNodes = AccessibilityNodeHelper.collectScreenNodes(this)
                    val guestNode = AccessibilityNodeHelper.findBestMatchingNode(
                        authNodes,
                        listOf("Guest", "Guest Account", "Play as Guest", "Quick Login", "Visitor", "Try Now"),
                        clickablePreferred = true
                    )
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        this,
                        guestNode,
                        w * settings.guestOptionX,
                        h * settings.guestOptionY
                    )
                    guestSignedUp = true
                    ServiceStateBridge.appendLog(
                        EnginePhase.GUEST_SIGNUP,
                        "Clone #$cloneIndex: Selected Guest Sign-Up"
                    )
                    waitRespectingPause(2000L)
                    continue
                }
            }

            // 5. Try custom user-defined Smart Rules
            val executedCustom = tryExecuteCustomRules(rules, nodes, w, h)
            if (executedCustom) {
                continue
            }

            // 6. If calibrated fallback enabled and nothing matched on cycle 4, try opening 7-Day Bonus tab (Get ₹200)
            if (!claimedAttempted && cycle == 4) {
                val bonusTab = AccessibilityNodeHelper.findBestMatchingNode(
                    nodes,
                    listOf("Get ₹200", "Promotion", "Bonus", "Gifts"),
                    clickablePreferred = true
                )
                if (bonusTab != null) {
                    AccessibilityNodeHelper.tapNodeOrPoint(
                        this,
                        bonusTab,
                        bonusTab.bounds.centerX().toFloat(),
                        bonusTab.bounds.centerY().toFloat()
                    )
                    waitRespectingPause(1500L)
                    continue
                }
            }

            if (claimedAttempted && verifiedAdded) {
                break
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
        }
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

            // Check dynamically if countdown changed or skip already appeared after min wait
            if (remaining % 3 == 0) {
                nodes = AccessibilityNodeHelper.collectScreenNodes(this)
                val skipNow = AccessibilityNodeHelper.findBestMatchingNode(
                    nodes,
                    listOf("Skip", ">>", "Close Ad"),
                    clickablePreferred = true
                )
                if (skipNow != null && remaining <= 2) break
            }
        }

        ServiceStateBridge.updateState { it.copy(adCountdownRemainingSec = 0) }

        // Multi-click skip / close for 2-3 stage ads
        val maxAttempts = settings.maxAdSkipClicks.coerceIn(1, 5)
        for (attempt in 1..maxAttempts) {
            nodes = AccessibilityNodeHelper.collectScreenNodes(this)
            val activePkg = nodes.firstOrNull()?.packageName.orEmpty()
            if (!AccessibilityNodeHelper.detectAdScreen(nodes, activePkg) && attempt > 1) {
                ServiceStateBridge.appendLog(EnginePhase.SKIPPING_AD, "Ad skipped cleanly after ${attempt - 1} click(s)")
                return
            }

            ServiceStateBridge.appendLog(
                EnginePhase.SKIPPING_AD,
                "Ad skip attempt $attempt/$maxAttempts"
            )
            val closeNode = AccessibilityNodeHelper.findCloseIconNode(nodes, w, h)
            val useLeft = attempt == 2 && closeNode == null
            val fx = if (useLeft) w * settings.adSkipTopLeftX else w * settings.adSkipTopRightX
            val fy = if (useLeft) h * settings.adSkipTopLeftY else h * settings.adSkipTopRightY

            AccessibilityNodeHelper.tapNodeOrPoint(this, closeNode, fx, fy)
            waitRespectingPause(1800L)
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
        waitRespectingPause(1600L)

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
            else -> "Claim tapped; check wallet balance manually"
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
                    waitRespectingPause(600L)
                }
                ServiceStateBridge.appendLog(EnginePhase.CLAIMING_BONUS, "Executed rule '${rule.name}'")
                return true
            }
        }
        return false
    }

    private suspend fun waitRespectingPause(durationMs: Long) {
        var remaining = durationMs
        while (remaining > 0) {
            while (isPausedFlag) {
                delay(250L)
            }
            val step = minOf(remaining, 250L)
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
