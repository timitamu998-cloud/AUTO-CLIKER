package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs

data class ScreenBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val isEmpty: Boolean get() = left >= right || top >= bottom
    fun width(): Int = right - left
    fun height(): Int = bottom - top
    fun centerX(): Int = (left + right) / 2
    fun centerY(): Int = (top + bottom) / 2
}

data class NodeSnapshot(
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val className: String,
    val packageName: String,
    val bounds: ScreenBounds,
    val isClickable: Boolean,
    val isEnabled: Boolean,
    val isEditable: Boolean,
    val rawNode: AccessibilityNodeInfo?
) {
    val combinedLabel: String
        get() = listOf(text, contentDescription).filter { it.isNotBlank() }.joinToString(" ").trim()
}

data class SmartStepResolution(
    val node: NodeSnapshot?,
    val reason: String,
    val shouldWaitMore: Boolean = false
)

object AccessibilityNodeHelper {

    @Volatile
    var tapVisualListener: ((Float, Float) -> Unit)? = null

    @Volatile
    var beforeTapGesture: ((Float, Float) -> Unit)? = null

    @Volatile
    var afterTapGesture: (() -> Unit)? = null

    private val countdownRegex = Regex(
        """(?:reward\s*in|close\s*in|skip\s*in|ad\s*ends\s*in|in)?\s*(\d{1,2})\s*(?:seconds?|secs?|s)\b""",
        RegexOption.IGNORE_CASE
    )
    private val pureNumberRegex = Regex("""^\d{1,2}$""")
    private val currencyRegex = Regex("""(?:₹|Rs\.?|INR)\s*([\d,]+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val plainDecimalBalanceRegex = Regex("""^\d{1,6}(?:\.\d{1,2})?$""")

    private const val CLONE_MASTER_BANNER_MIN_Y_RATIO = 0.105f
    private const val CLONE_MASTER_CONTENT_TOP_RATIO = 0.205f
    private val cloneMasterBannerAdKeywords = listOf(
        "CoinDCX",
        "Olymptrade",
        "Lucky Spin",
        "Trade Now",
        "PLAY NOW",
        "WELCOME BONUS",
        "MEGA WIN",
        "अभी खेलें",
        "INSTALL",
        "Instant Execution",
        "0% Slippage"
    )

    fun isCloneMasterBannerAdNode(node: NodeSnapshot, screenHeight: Int): Boolean {
        val cy = node.bounds.centerY().toFloat()
        val inBannerBand = cy >= screenHeight * CLONE_MASTER_BANNER_MIN_Y_RATIO &&
            cy < screenHeight * CLONE_MASTER_CONTENT_TOP_RATIO
        if (inBannerBand) return true
        val label = node.combinedLabel
        if (label.isBlank()) return false
        return cloneMasterBannerAdKeywords.any { label.contains(it, ignoreCase = true) }
    }

    fun collectScreenNodes(service: AccessibilityService): List<NodeSnapshot> {
        val result = mutableListOf<NodeSnapshot>()
        val seenRoots = mutableSetOf<AccessibilityNodeInfo>()
        val roots = mutableListOf<AccessibilityNodeInfo>()
        val ownPackage = service.packageName

        fun addRootIfAllowed(root: AccessibilityNodeInfo?) {
            if (root == null) return
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg == ownPackage || pkg == "com.android.systemui") return
            if (seenRoots.add(root)) {
                roots.add(root)
            }
        }

        // Put the active app window first so activePackage always reflects the foreground app
        addRootIfAllowed(service.rootInActiveWindow)

        try {
            service.windows?.forEach { window ->
                addRootIfAllowed(window.root)
            }
        } catch (_: Exception) {
        }

        roots.forEach { root ->
            traverseNode(root, result, depth = 0, ownPackage = ownPackage)
        }
        return result
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo?,
        output: MutableList<NodeSnapshot>,
        depth: Int,
        ownPackage: String
    ) {
        if (node == null || depth > 40) return
        val pkg = node.packageName?.toString().orEmpty()
        if (pkg == ownPackage || pkg == "com.android.systemui") return

        val rect = Rect()
        node.getBoundsInScreen(rect)
        val screenBounds = ScreenBounds(rect.left, rect.top, rect.right, rect.bottom)

        if (!screenBounds.isEmpty && screenBounds.width() > 0 && screenBounds.height() > 0) {
            output.add(
                NodeSnapshot(
                    text = node.text?.toString()?.trim().orEmpty(),
                    contentDescription = node.contentDescription?.toString()?.trim().orEmpty(),
                    viewId = node.viewIdResourceName.orEmpty(),
                    className = node.className?.toString().orEmpty(),
                    packageName = pkg,
                    bounds = screenBounds,
                    isClickable = node.isClickable,
                    isEnabled = node.isEnabled,
                    isEditable = node.isEditable,
                    rawNode = node
                )
            )
        }

        for (i in 0 until node.childCount) {
            traverseNode(node.getChild(i), output, depth + 1, ownPackage)
        }
    }

    fun hasExposedUiHierarchy(nodes: List<NodeSnapshot>): Boolean {
        return nodes.count {
            it.combinedLabel.isNotBlank() || it.isEditable || (it.isClickable && it.bounds.height() < 600)
        } >= 3
    }

    fun findBestMatchingNode(
        nodes: List<NodeSnapshot>,
        keywords: List<String>,
        clickablePreferred: Boolean = true,
        minTopY: Int = 0,
        excludeEditable: Boolean = false,
        maxBottomY: Int = Int.MAX_VALUE,
        nearX: Float? = null,
        nearY: Float? = null,
        screenWidth: Int = 1080,
        screenHeight: Int = 2400
    ): NodeSnapshot? {
        val cleaned = keywords.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return null

        var bestNode: NodeSnapshot? = null
        var bestScore = Int.MIN_VALUE

        for (node in nodes) {
            val cy = node.bounds.centerY()
            val cx = node.bounds.centerX()
            if (cy < minTopY || cy > maxBottomY) continue
            if (excludeEditable && node.isEditable) continue
            if (node.bounds.width() > screenWidth * 0.95f && node.bounds.height() > screenHeight * 0.65f) continue

            val label = node.combinedLabel
            val viewId = node.viewId
            if (label.isBlank() && viewId.isBlank()) continue

            for (kw in cleaned) {
                var score = 0
                when {
                    label.equals(kw, ignoreCase = true) -> score = 100
                    label.startsWith(kw, ignoreCase = true) -> score = 80
                    label.contains(kw, ignoreCase = true) -> score = 60
                    viewId.contains(kw, ignoreCase = true) -> score = 45
                }
                if (score > 0) {
                    if (clickablePreferred && node.isClickable) score += 20
                    if (node.isEnabled) score += 10
                    if (nearX != null && nearY != null) {
                        val dist = abs(cx - nearX) + abs(cy - nearY)
                        val proximityBonus = (20 - (dist / (screenHeight * 0.08f)).toInt()).coerceIn(0, 20)
                        score += proximityBonus
                    }
                    if (score > bestScore) {
                        bestScore = score
                        bestNode = node
                    }
                }
            }
        }
        return bestNode
    }

    fun findCloseIconNode(
        nodes: List<NodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int,
        isAdScreen: Boolean = false
    ): NodeSnapshot? {
        val multiCharKeywords = listOf("close", "dismiss", "cancel", "skip", ">>", "no thanks", "continue to app")
        val exactCloseGlyphs = setOf("x", "×", "✕", "✖", "╳")
        val hasPromoPopup = screenContainsAnyKeyword(
            nodes,
            listOf("First Deposit", "100% Cashback", "7 Day Gifts", "Deposit Amount")
        ) != null
        val minY = when {
            isAdScreen -> 0f
            hasPromoPopup -> screenHeight * 0.075f
            else -> screenHeight * 0.085f
        }

        var bestMatch: NodeSnapshot? = null
        var bestScore = Int.MIN_VALUE

        for (node in nodes) {
            val cy = node.bounds.centerY().toFloat()
            val cx = node.bounds.centerX().toFloat()
            if (cy < minY || cy > screenHeight * 0.45f) continue
            if (node.bounds.width() > screenWidth * 0.42f || node.bounds.height() > screenHeight * 0.16f) continue

            val label = node.combinedLabel
            val viewIdLower = node.viewId.lowercase()
            var score = 0

            if (exactCloseGlyphs.any { label.equals(it, ignoreCase = true) }) {
                score = 120
            } else if (multiCharKeywords.any { kw ->
                    label.equals(kw, ignoreCase = true) || label.contains(kw, ignoreCase = true)
                }
            ) {
                score = 100
            } else if (viewIdLower.contains("close") ||
                viewIdLower.contains("dismiss") ||
                viewIdLower.contains("skip") ||
                viewIdLower.contains("cancel")
            ) {
                score = 90
            }

            if (score > 0) {
                if (node.isClickable) score += 15
                if (cx > screenWidth * 0.72f) score += 10
                if (score > bestScore) {
                    bestScore = score
                    bestMatch = node
                }
            }
        }

        if (bestMatch != null) return bestMatch

        return nodes.firstOrNull { node ->
            val cy = node.bounds.centerY().toFloat()
            val cx = node.bounds.centerX().toFloat()
            val minCornerY = when {
                isAdScreen -> screenHeight * 0.02f
                hasPromoPopup -> screenHeight * 0.08f
                else -> screenHeight * 0.095f
            }
            val inBand = cy in minCornerY..(screenHeight * 0.30f)
            val inCorner = cx > screenWidth * 0.76f || (isAdScreen && cx < screenWidth * 0.22f)
            val compactSize = node.bounds.width() in 28..180 && node.bounds.height() in 28..180
            val isActionClass = node.className.contains("Image", ignoreCase = true) ||
                node.className.contains("Button", ignoreCase = true) ||
                node.isClickable
            inBand && inCorner && compactSize && isActionClass && node.isEnabled
        }
    }

    fun findCloneMasterPlusFab(
        nodes: List<NodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int
    ): NodeSnapshot? {
        val explicit = findBestMatchingNode(
            nodes = nodes,
            keywords = listOf("fab", "add_app", "btn_add", "Add App", "+"),
            clickablePreferred = true,
            minTopY = (screenHeight * 0.65f).toInt()
        )
        if (explicit != null) return explicit

        return nodes.filter { node ->
            val cx = node.bounds.centerX().toFloat()
            val cy = node.bounds.centerY().toFloat()
            val inBottomRight = cx > screenWidth * 0.70f && cy in (screenHeight * 0.72f)..(screenHeight * 0.94f)
            val isFabSize = node.bounds.width() in 70..260 && node.bounds.height() in 70..260
            inBottomRight && isFabSize && node.isClickable && node.isEnabled
        }.minByOrNull { it.bounds.width() }
    }

    fun findAppPickerSearchIcon(
        nodes: List<NodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int
    ): NodeSnapshot? {
        val maxHeaderY = screenHeight * 0.115f
        val explicit = findBestMatchingNode(
            nodes = nodes,
            keywords = listOf("search", "action_search", "menu_search"),
            clickablePreferred = true
        )
        if (explicit != null &&
            explicit.bounds.centerY().toFloat() in (screenHeight * 0.035f)..maxHeaderY &&
            explicit.bounds.centerX() > screenWidth * 0.65f &&
            !explicit.isEditable
        ) {
            return explicit
        }

        return nodes.filter { node ->
            val cx = node.bounds.centerX().toFloat()
            val cy = node.bounds.centerY().toFloat()
            val inHeader = cy in (screenHeight * 0.035f)..maxHeaderY
            val inRightZone = cx in (screenWidth * 0.72f)..(screenWidth * 0.90f)
            val compact = node.bounds.width() in 36..200 && node.bounds.height() in 36..200
            inHeader && inRightZone && compact && node.isClickable && node.isEnabled
        }.minByOrNull { it.bounds.left }
    }

    fun isOnCloneMasterDashboard(
        nodes: List<NodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean {
        val hasTitle = nodes.any {
            it.text.startsWith("Clone M", ignoreCase = true) && it.bounds.centerY() < screenHeight * 0.15f
        }
        val hasPlusFab = findCloneMasterPlusFab(nodes, screenWidth, screenHeight) != null
        return (hasTitle || hasPlusFab) && !isOnCloneMasterAppPicker(nodes, screenHeight)
    }

    fun isOnCloneMasterAppPicker(
        nodes: List<NodeSnapshot>,
        screenHeight: Int = 2400
    ): Boolean {
        val hasPackageRows = nodes.count {
            it.text.startsWith("com.", ignoreCase = true) ||
                it.text.startsWith("org.", ignoreCase = true)
        } >= 2
        val hasHotHeader = nodes.any { it.text.equals("HOT", ignoreCase = true) }
        val hasSearchField = nodes.any {
            it.isEditable && it.bounds.centerY() < screenHeight * 0.16f
        }
        return hasPackageRows || hasHotHeader || hasSearchField
    }

    /**
     * Finds the target app row inside Clone Master's App Picker strictly below the top banner ad
     * band (>= 20.5% of screen height) and never selects banner ad CTAs or the editable search box.
     */
    fun findTargetAppInPicker(
        nodes: List<NodeSnapshot>,
        targetAppName: String,
        packageHint: String,
        screenWidth: Int,
        screenHeight: Int
    ): NodeSnapshot? {
        val cleanName = targetAppName.trim()
        val cleanPkg = packageHint.trim()
        if (cleanName.isEmpty() && cleanPkg.isEmpty()) return null

        val minContentY = (screenHeight * CLONE_MASTER_CONTENT_TOP_RATIO).toInt()
        var bestNode: NodeSnapshot? = null
        var bestScore = Int.MIN_VALUE

        for (node in nodes) {
            if (node.isEditable) continue
            if (node.bounds.centerY() < minContentY) continue
            if (isCloneMasterBannerAdNode(node, screenHeight)) continue

            val label = node.combinedLabel
            if (label.isBlank()) continue
            if (label.contains("Clone Master", ignoreCase = true)) continue

            var score = 0
            if (cleanName.isNotEmpty()) {
                when {
                    label.equals(cleanName, ignoreCase = true) -> score = 120
                    label.startsWith(cleanName, ignoreCase = true) -> score = 95
                    label.contains(cleanName, ignoreCase = true) -> score = 75
                }
            }
            if (cleanPkg.isNotEmpty()) {
                when {
                    label.equals(cleanPkg, ignoreCase = true) -> score = maxOf(score, 110)
                    label.contains(cleanPkg, ignoreCase = true) -> score = maxOf(score, 85)
                }
            }

            if (score > 0) {
                if (node.bounds.centerX() < screenWidth * 0.78f) score += 10
                if (node.isClickable) score += 15
                if (node.isEnabled) score += 10
                if (node.bounds.height() < screenHeight * 0.16f) score += 10
                if (score > bestScore) {
                    bestScore = score
                    bestNode = node
                }
            }
        }
        return bestNode
    }

    /**
     * Reads Clone Master's green numbered badges (1, 2, ..., 10) and returns the highest visible clone number.
     * Excludes cards peeking under the top banner ad (< 20.5% Y) while keeping bottom cards like #10.
     */
    fun extractHighestCloneNumber(
        nodes: List<NodeSnapshot>,
        targetAppName: String,
        screenWidth: Int,
        screenHeight: Int
    ): Int {
        val minContentY = screenHeight * CLONE_MASTER_CONTENT_TOP_RATIO
        val maxContentY = screenHeight * 0.94f
        val badgeNumbers = nodes.mapNotNull { node ->
            val t = node.text.trim()
            val cy = node.bounds.centerY().toFloat()
            val inLeftBadgeCol = node.bounds.centerX() < screenWidth * 0.25f &&
                cy > minContentY &&
                cy < maxContentY
            if (inLeftBadgeCol && pureNumberRegex.matches(t)) t.toIntOrNull() else null
        }
        val maxBadge = badgeNumbers.maxOrNull() ?: 0
        val cardCount = nodes.count {
            it.combinedLabel.equals(targetAppName, ignoreCase = true) &&
                !it.isEditable &&
                !isCloneMasterBannerAdNode(it, screenHeight) &&
                it.bounds.centerY() > minContentY &&
                it.bounds.centerY() < maxContentY &&
                it.bounds.centerX() < screenWidth * 0.75f
        }
        return maxOf(maxBadge, cardCount)
    }

    /**
     * Finds the clone card matching the noted cloneNumber (e.g. #10), or falls back to the newest card.
     */
    fun findCloneCardByNumber(
        nodes: List<NodeSnapshot>,
        targetAppName: String,
        cloneNumber: Int,
        screenWidth: Int,
        screenHeight: Int
    ): NodeSnapshot? {
        val minContentY = screenHeight * CLONE_MASTER_CONTENT_TOP_RATIO
        val maxContentY = screenHeight * 0.94f

        val badgeNode = nodes.firstOrNull { node ->
            val cy = node.bounds.centerY().toFloat()
            node.text.trim() == cloneNumber.toString() &&
                node.bounds.centerX() < screenWidth * 0.25f &&
                cy > minContentY &&
                cy < maxContentY
        }

        val cloneCards = nodes.filter {
            it.combinedLabel.contains(targetAppName, ignoreCase = true) &&
                !it.isEditable &&
                !isCloneMasterBannerAdNode(it, screenHeight) &&
                it.bounds.centerY() > minContentY &&
                it.bounds.centerY() < maxContentY &&
                it.bounds.centerX() < screenWidth * 0.75f
        }.sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))

        if (badgeNode != null && cloneCards.isNotEmpty()) {
            val matchedByRow = cloneCards.minByOrNull { card ->
                abs(card.bounds.centerY() - badgeNode.bounds.centerY())
            }
            if (matchedByRow != null &&
                abs(matchedByRow.bounds.centerY() - badgeNode.bounds.centerY()) < screenHeight * 0.16f
            ) {
                return matchedByRow
            }
        }
        return cloneCards.lastOrNull() ?: badgeNode
    }

    /**
     * Finds the last (newest / highest-numbered) created clone card on Clone Master's dashboard,
     * ignoring the top banner ad band and falling back to left-column numbered badges if label varies.
     */
    fun findLastCreatedCloneCard(
        nodes: List<NodeSnapshot>,
        targetAppName: String,
        screenWidth: Int,
        screenHeight: Int
    ): Pair<Int, NodeSnapshot?> {
        val highest = extractHighestCloneNumber(nodes, targetAppName, screenWidth, screenHeight)
        if (highest > 0) {
            val matched = findCloneCardByNumber(nodes, targetAppName, highest, screenWidth, screenHeight)
            if (matched != null) return highest to matched
        }

        val minContentY = screenHeight * CLONE_MASTER_CONTENT_TOP_RATIO
        val maxContentY = screenHeight * 0.94f
        val cleanName = targetAppName.trim()

        val namedCards = if (cleanName.isNotEmpty()) {
            nodes.filter {
                it.combinedLabel.contains(cleanName, ignoreCase = true) &&
                    !it.isEditable &&
                    !isCloneMasterBannerAdNode(it, screenHeight) &&
                    it.bounds.centerY() > minContentY &&
                    it.bounds.centerY() < maxContentY &&
                    it.bounds.centerX() < screenWidth * 0.75f
            }.sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))
        } else emptyList()

        if (namedCards.isNotEmpty()) {
            return namedCards.size to namedCards.last()
        }

        // Generic fallback: highest numbered badge row in left column
        val badges = nodes.mapNotNull { node ->
            val t = node.text.trim()
            val cy = node.bounds.centerY().toFloat()
            val inLeftCol = node.bounds.centerX() < screenWidth * 0.25f &&
                cy > minContentY &&
                cy < maxContentY
            val num = if (inLeftCol && pureNumberRegex.matches(t)) t.toIntOrNull() else null
            if (num != null) num to node else null
        }
        val maxBadge = badges.maxByOrNull { it.first }
        return if (maxBadge != null) maxBadge.first to maxBadge.second else 0 to null
    }

    fun isOnTargetAppHomeScreen(nodes: List<NodeSnapshot>): Boolean {
        return screenContainsAnyKeyword(
            nodes,
            listOf(
                "Sign In / Sign Up",
                "First Deposit",
                "100% Cashback",
                "7 Day Gifts",
                "Deposit Amount",
                "All Game",
                "Get ₹200",
                "Earn Money",
                "WIN379.COM"
            )
        ) != null
    }

    fun findGuestButtonNode(
        nodes: List<NodeSnapshot>,
        screenWidth: Int = 1080,
        screenHeight: Int = 2400
    ): NodeSnapshot? {
        val minTopY = (screenHeight * 0.38f).toInt()
        val maxBottomY = (screenHeight * 0.88f).toInt()
        val exactKeywords = listOf(
            "Guest",
            "Guest Account",
            "Play as Guest",
            "Guest Login",
            "Quick Login",
            "Visitor",
            "Try Now"
        )
        val blockedWords = listOf(
            "Sign In / Sign Up",
            "WIN379",
            "Cashback",
            "Deposit",
            "Bonus",
            "Phone Number"
        )

        var bestNode: NodeSnapshot? = null
        var bestScore = Int.MIN_VALUE

        for (node in nodes) {
            if (node.isEditable) continue
            val cy = node.bounds.centerY()
            if (cy < minTopY || cy > maxBottomY) continue
            if (node.bounds.height() > screenHeight * 0.22f) continue

            val label = node.combinedLabel
            val viewId = node.viewId
            if (label.isBlank() && viewId.isBlank()) continue
            if (blockedWords.any { label.contains(it, ignoreCase = true) }) continue

            var score = 0
            when {
                exactKeywords.any { label.equals(it, ignoreCase = true) } -> score = 120
                label.startsWith("Guest", ignoreCase = true) -> score = 95
                label.contains("Guest", ignoreCase = true) -> score = 75
                viewId.contains("guest", ignoreCase = true) ||
                    viewId.contains("visitor", ignoreCase = true) -> score = 70
            }

            if (score > 0) {
                if (node.isClickable) score += 20
                if (node.isEnabled) score += 10
                if (node.className.contains("Button", ignoreCase = true) ||
                    node.className.contains("TextView", ignoreCase = true)
                ) {
                    score += 10
                }
                if (abs(node.bounds.centerX() - screenWidth / 2) < screenWidth * 0.35f) {
                    score += 10
                }
                if (score > bestScore) {
                    bestScore = score
                    bestNode = node
                }
            }
        }
        return bestNode
    }

    fun isOnGuestLoginScreen(
        nodes: List<NodeSnapshot>,
        screenWidth: Int = 1080,
        screenHeight: Int = 2400
    ): Boolean {
        val hasGuestBtn = findGuestButtonNode(nodes, screenWidth, screenHeight) != null
        val hasLoginPromptCues = screenContainsAnyKeyword(
            nodes,
            listOf("Phone Number", "+91", "—Or—", "Verification Code", "OTP")
        ) != null
        if (hasGuestBtn && hasLoginPromptCues) return true

        val hasNextButtonAndPhone = screenContainsAnyKeyword(nodes, listOf("Phone Number", "+91")) != null &&
            screenContainsAnyKeyword(nodes, listOf("Next", "Guest", "—Or—")) != null
        if (hasNextButtonAndPhone) return true

        return hasGuestBtn && screenContainsAnyKeyword(
            nodes,
            listOf("All Game", "Earn Money", "Get ₹200", "First Deposit", "100% Cashback")
        ) == null
    }

    fun screenContainsAnyKeyword(nodes: List<NodeSnapshot>, keywords: List<String>): String? {
        val cleaned = keywords.map { it.trim() }.filter { it.isNotEmpty() }
        for (node in nodes) {
            val label = node.combinedLabel
            if (label.isBlank()) continue
            for (kw in cleaned) {
                if (label.contains(kw, ignoreCase = true)) {
                    return kw
                }
            }
        }
        return null
    }

    fun extractAdCountdownSeconds(
        nodes: List<NodeSnapshot>,
        screenHeight: Int = 2400,
        screenWidth: Int = 1080
    ): Int? {
        for (node in nodes) {
            val label = node.combinedLabel
            if (label.isBlank()) continue
            val match = countdownRegex.find(label)
            if (match != null) {
                val secs = match.groupValues.getOrNull(1)?.toIntOrNull()
                if (secs != null && secs in 1..90) {
                    return secs
                }
            }
            // Also detect standalone top-corner countdown numbers like "7" or "5" during ads (below status bar)
            val cy = node.bounds.centerY().toFloat()
            val cx = node.bounds.centerX().toFloat()
            val inTopCorner = cy in (screenHeight * 0.038f)..(screenHeight * 0.145f) &&
                (cx < screenWidth * 0.24f || cx > screenWidth * 0.76f)
            if (inTopCorner && pureNumberRegex.matches(label)) {
                val secs = label.toIntOrNull()
                if (secs != null && secs in 1..45) {
                    return secs
                }
            }
        }
        return null
    }

    /**
     * Accurately distinguishes full-screen interstitial/video ads from Clone Master's small top banner
     * and from the target app's native UI.
     */
    fun detectAdScreen(
        nodes: List<NodeSnapshot>,
        activePackage: String,
        screenWidth: Int = 1080,
        screenHeight: Int = 2400
    ): Boolean {
        // Never mistake Clone Master dashboard/picker, target app, or guest login screens for an ad
        if (isOnCloneMasterDashboard(nodes, screenWidth, screenHeight)) return false
        if (isOnCloneMasterAppPicker(nodes, screenHeight)) return false
        if (isOnTargetAppHomeScreen(nodes)) return false
        if (isOnGuestLoginScreen(nodes, screenWidth, screenHeight)) return false

        val lowerPkg = activePackage.lowercase()
        if (lowerPkg.contains("ads") ||
            lowerPkg.contains("admob") ||
            lowerPkg.contains("applovin") ||
            lowerPkg.contains("unity3d") ||
            lowerPkg.contains("bytedance") ||
            lowerPkg.contains("pangle") ||
            lowerPkg.contains("vungle") ||
            lowerPkg.contains("mbridge") ||
            lowerPkg.contains("ironsource") ||
            lowerPkg.contains("adcolony") ||
            lowerPkg.contains("inmobi") ||
            lowerPkg.contains("startapp") ||
            lowerPkg.contains("fyber") ||
            lowerPkg.contains("chartboost") ||
            lowerPkg.contains("facebook.ads")
        ) {
            return true
        }

        if (extractAdCountdownSeconds(nodes, screenHeight, screenWidth) != null) return true

        val explicitAdSignals = listOf(
            "Reward in",
            "Reward granted",
            "Skip Ad",
            "Skip video",
            "Close Ad",
            "AdChoices",
            "Continue to app",
            "No thanks"
        )
        if (screenContainsAnyKeyword(nodes, explicitAdSignals) != null) return true

        val hasGooglePlayOrSponsored = nodes.any {
            it.combinedLabel.contains("Google Play", ignoreCase = true) ||
                it.combinedLabel.contains("Sponsored", ignoreCase = true)
        }
        val hasCta = nodes.any {
            val l = it.combinedLabel
            l.equals("Open", ignoreCase = true) ||
                l.equals("Install", ignoreCase = true) ||
                l.equals("Download", ignoreCase = true) ||
                l.equals("Learn More", ignoreCase = true)
        }
        if (hasGooglePlayOrSponsored && hasCta) return true

        // Top-right/top-left 'Skip' or '>>' button on an interstitial overlay
        return nodes.any { node ->
            val l = node.combinedLabel
            node.bounds.centerY() < screenHeight * 0.16f &&
                (l.equals("Skip", ignoreCase = true) || l.equals(">>", ignoreCase = true))
        }
    }

    fun extractPrimaryBalance(nodes: List<NodeSnapshot>): Pair<String, Double?> {
        for (node in nodes) {
            val label = node.combinedLabel
            if (label.isBlank()) continue
            val match = currencyRegex.find(label)
            if (match != null) {
                val rawNum = match.groupValues[1].replace(",", "")
                val parsed = rawNum.toDoubleOrNull()
                if (parsed != null) {
                    return match.value.trim() to parsed
                }
            }
        }
        return "" to null
    }

    /**
     * Finds the refresh icon right next to the wallet amount/balance in the top header.
     */
    fun findRefreshButtonNearBalance(
        nodes: List<NodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int
    ): NodeSnapshot? {
        val explicit = findBestMatchingNode(
            nodes = nodes,
            keywords = listOf("refresh", "reload", "sync", "btn_refresh", "iv_refresh"),
            clickablePreferred = true
        )
        if (explicit != null && explicit.bounds.centerY() < screenHeight * 0.45f) {
            return explicit
        }

        val balanceNode = nodes.firstOrNull { node ->
            val label = node.combinedLabel
            node.bounds.centerY() < screenHeight * 0.44f &&
                (currencyRegex.containsMatchIn(label) || plainDecimalBalanceRegex.matches(label))
        } ?: return null

        return nodes.filter { node ->
            node != balanceNode &&
                node.bounds.width() in 20..160 &&
                node.bounds.height() in 20..160 &&
                abs(node.bounds.centerY() - balanceNode.bounds.centerY()) <= screenHeight * 0.06f &&
                node.bounds.centerX() in (balanceNode.bounds.left - 60)..(balanceNode.bounds.right + (screenWidth * 0.20f).toInt()) &&
                (node.isClickable || node.className.contains("Image", ignoreCase = true))
        }.minByOrNull { abs(it.bounds.centerX() - balanceNode.bounds.right) }
    }

    fun findQuitConfirmButton(nodes: List<NodeSnapshot>): NodeSnapshot? {
        val hasQuitPrompt = screenContainsAnyKeyword(
            nodes,
            listOf(
                "Message Confirmation",
                "Exit APP",
                "Quit",
                "Exit",
                "Leave",
                "Sure",
                "Close app",
                "exit app",
                "want to exit"
            )
        ) != null
        if (!hasQuitPrompt) return null

        return findBestMatchingNode(
            nodes = nodes,
            keywords = listOf("OK", "Confirm", "Yes", "Exit", "Quit", "Sure"),
            clickablePreferred = true
        )
    }

    private val pageSuffixRegex = Regex("""\(page\s*\d+\)""", RegexOption.IGNORE_CASE)
    private val stepNoiseWords = setOf(
        "tap", "click", "press", "open", "close", "paste", "type", "enter", "select",
        "button", "btn", "icon", "row", "spot", "step", "popup", "dialog", "modal",
        "screen", "account", "to", "on", "in", "at", "for", "the", "a", "an", "and",
        "create", "last", "created", "clone", "app"
    )

    fun extractKeywordsFromStepTitle(stepTitle: String): List<String> {
        val withoutPage = stepTitle.replace(pageSuffixRegex, " ").trim()
        if (withoutPage.isEmpty()) return emptyList()

        val rawTokens = withoutPage
            .split(Regex("""[\s,;|]+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val meaningfulTokens = rawTokens.filter { token ->
            val lower = token.lowercase().trim('(', ')', '[', ']')
            lower.isNotEmpty() && lower !in stepNoiseWords && lower != "/" && lower != "-"
        }

        val result = linkedSetOf<String>()
        val joined = meaningfulTokens.joinToString(" ").trim()
        if (joined.length >= 2) {
            result.add(joined)
        }
        withoutPage.split("/", "|").forEach { part ->
            val cleanedPart = part
                .split(Regex("""\s+"""))
                .filter { it.lowercase() !in stepNoiseWords }
                .joinToString(" ")
                .trim()
            if (cleanedPart.length >= 2) result.add(cleanedPart)
        }
        meaningfulTokens.forEach { token ->
            if (token.length >= 2 || token == "+") {
                result.add(token)
            }
        }
        return result.toList()
    }

    /**
     * Analyzes the live screen hierarchy and matches the user-named step to the actual UI node
     * on screen (while respecting Clone Master banner-ad guards and transition waits).
     */
    fun resolveSmartStepTarget(
        stepTitle: String,
        actionType: String,
        inputText: String,
        targetAppName: String,
        packageHint: String,
        fallbackX: Float,
        fallbackY: Float,
        nodes: List<NodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int
    ): SmartStepResolution {
        val lower = stepTitle.lowercase()
        val hasUi = hasExposedUiHierarchy(nodes)
        val onDashboard = isOnCloneMasterDashboard(nodes, screenWidth, screenHeight)
        val onPicker = isOnCloneMasterAppPicker(nodes, screenHeight)

        // 1. Tap + Button (Clone Master Dashboard FAB)
        if (lower.contains("+") || lower.contains("plus") || lower.contains("create clone") || lower.contains("add app")) {
            val fab = findCloneMasterPlusFab(nodes, screenWidth, screenHeight)
            return if (fab != null) {
                SmartStepResolution(fab, "Matched '+' button")
            } else {
                SmartStepResolution(null, "Waiting for '+' button", shouldWaitMore = hasUi && !onPicker)
            }
        }

        // 2. Tap Search Icon in Clone Master App Picker
        if (actionType != "TAP_AND_TEXT" && (lower.contains("search icon") || lower.contains("magnifying") ||
                (lower.contains("search") && !lower.contains("paste")))
        ) {
            if (onDashboard) {
                return SmartStepResolution(null, "Waiting for App Picker screen", shouldWaitMore = true)
            }
            val alreadyOpenSearch = nodes.firstOrNull {
                it.isEditable && it.isEnabled && it.bounds.centerY() < screenHeight * 0.16f
            }
            if (alreadyOpenSearch != null) {
                return SmartStepResolution(alreadyOpenSearch, "Search box already open")
            }
            val searchIcon = findAppPickerSearchIcon(nodes, screenWidth, screenHeight)
            return if (searchIcon != null) {
                SmartStepResolution(searchIcon, "Matched toolbar Search icon")
            } else {
                SmartStepResolution(null, "Waiting for Search icon", shouldWaitMore = hasUi)
            }
        }

        // 3. Tap & Paste Text (Editable input field)
        if (actionType == "TAP_AND_TEXT") {
            val topSearchTarget = lower.contains("app name") || lower.contains("search")
            val keywords = extractKeywordsFromStepTitle(stepTitle)
            val editableNodes = nodes.filter { it.isEditable && it.isEnabled }
            val matchedEditable = if (topSearchTarget) {
                editableNodes.firstOrNull { it.bounds.centerY() < screenHeight * 0.18f }
            } else {
                editableNodes.firstOrNull { node ->
                    keywords.any { kw ->
                        node.combinedLabel.contains(kw, ignoreCase = true) ||
                            node.viewId.contains(kw, ignoreCase = true)
                    }
                } ?: findEditableNodeNearPoint(nodes, fallbackX, fallbackY)
            }

            if (matchedEditable != null) {
                return SmartStepResolution(matchedEditable, "Matched input box for text")
            }
            if (onPicker && topSearchTarget) {
                val searchIcon = findAppPickerSearchIcon(nodes, screenWidth, screenHeight)
                if (searchIcon != null) {
                    return SmartStepResolution(searchIcon, "Expand Search icon before paste", shouldWaitMore = false)
                }
            }
            return SmartStepResolution(null, "Waiting for input field", shouldWaitMore = hasUi && topSearchTarget)
        }

        // 4. Tap App Row to Clone in App Picker (e.g. WIN379)
        if (lower.contains("app row") || lower.contains("to clone") || lower.contains("select app") ||
            (targetAppName.isNotBlank() && lower.contains(targetAppName.lowercase()))
        ) {
            val rowName = inputText.ifBlank { targetAppName }
            val appRow = findTargetAppInPicker(nodes, rowName, packageHint, screenWidth, screenHeight)
            return if (appRow != null) {
                SmartStepResolution(appRow, "Matched app row '$rowName'")
            } else {
                SmartStepResolution(
                    node = null,
                    reason = "Waiting for '$rowName' in list",
                    shouldWaitMore = onPicker || hasUi
                )
            }
        }

        // 5. Sign In / Sign Up
        if (lower.contains("sign in") || lower.contains("sign up")) {
            val btn = findBestMatchingNode(
                nodes = nodes,
                keywords = listOf("Sign In / Sign Up", "Sign In", "Sign Up", "Login / Register", "Register", "Login"),
                clickablePreferred = true,
                minTopY = (screenHeight * 0.10f).toInt(),
                excludeEditable = true,
                maxBottomY = (screenHeight * 0.78f).toInt(),
                nearX = fallbackX,
                nearY = fallbackY,
                screenWidth = screenWidth,
                screenHeight = screenHeight
            )
            return if (btn != null) {
                SmartStepResolution(btn, "Matched 'Sign In / Sign Up'")
            } else {
                val wait = hasUi && !isOnGuestLoginScreen(nodes, screenWidth, screenHeight)
                SmartStepResolution(null, "Waiting for Sign In / Sign Up", shouldWaitMore = wait)
            }
        }

        // 6. Guest Account
        if (lower.contains("guest") || lower.contains("visitor")) {
            val guestBtn = findGuestButtonNode(nodes, screenWidth, screenHeight)
            return if (guestBtn != null) {
                SmartStepResolution(guestBtn, "Matched 'Guest' button")
            } else {
                SmartStepResolution(null, "Waiting for 'Guest' button", shouldWaitMore = hasUi)
            }
        }

        // 7. Close Popup / 100% Cashback X
        if (lower.contains("cashback") || lower.contains("first deposit") ||
            lower.contains("close") || lower.contains("dismiss") || lower.contains(" x ")
        ) {
            val closeBtn = findCloseIconNode(nodes, screenWidth, screenHeight, isAdScreen = false)
            return if (closeBtn != null) {
                SmartStepResolution(closeBtn, "Matched popup close 'X'")
            } else {
                SmartStepResolution(null, "Waiting for popup close 'X'", shouldWaitMore = hasUi)
            }
        }

        // 8. 7 Day Gifts Claim
        if (lower.contains("claim") || lower.contains("7 day") || lower.contains("gift")) {
            val claimBtn = findBestMatchingNode(
                nodes = nodes,
                keywords = listOf("Claim", "Claim Now", "Collect", "Receive", "Get"),
                clickablePreferred = true,
                minTopY = (screenHeight * 0.35f).toInt(),
                excludeEditable = true,
                maxBottomY = (screenHeight * 0.92f).toInt(),
                nearX = fallbackX,
                nearY = fallbackY,
                screenWidth = screenWidth,
                screenHeight = screenHeight
            )
            return if (claimBtn != null) {
                SmartStepResolution(claimBtn, "Matched 'Claim' button")
            } else {
                SmartStepResolution(null, "Waiting for 'Claim' button", shouldWaitMore = hasUi)
            }
        }

        // 9. Balance Refresh icon
        if (lower.contains("refresh") || lower.contains("reload")) {
            val refreshBtn = findRefreshButtonNearBalance(nodes, screenWidth, screenHeight)
            return if (refreshBtn != null) {
                SmartStepResolution(refreshBtn, "Matched balance refresh icon")
            } else {
                SmartStepResolution(null, "Waiting for refresh icon", shouldWaitMore = hasUi)
            }
        }

        // 10. Exit App OK confirmation
        if (lower.contains("exit") || lower.contains("quit")) {
            val quitOk = findQuitConfirmButton(nodes) ?: findBestMatchingNode(
                nodes = nodes,
                keywords = listOf("OK", "Confirm", "Yes", "Exit"),
                clickablePreferred = true,
                minTopY = (screenHeight * 0.40f).toInt(),
                excludeEditable = true,
                maxBottomY = (screenHeight * 0.78f).toInt(),
                nearX = fallbackX,
                nearY = fallbackY,
                screenWidth = screenWidth,
                screenHeight = screenHeight
            )
            return if (quitOk != null) {
                SmartStepResolution(quitOk, "Matched Exit 'OK' button")
            } else {
                SmartStepResolution(null, "Waiting for Exit 'OK'", shouldWaitMore = hasUi)
            }
        }

        // 11. Congratulations OK
        if (lower.contains("congratulations") || lower.contains("congrats") || Regex("""\bok\b""").containsMatchIn(lower)) {
            val okBtn = findBestMatchingNode(
                nodes = nodes,
                keywords = listOf("OK", "Confirm", "Got it", "Collect"),
                clickablePreferred = true,
                minTopY = (screenHeight * 0.42f).toInt(),
                excludeEditable = true,
                maxBottomY = (screenHeight * 0.88f).toInt(),
                nearX = fallbackX,
                nearY = fallbackY,
                screenWidth = screenWidth,
                screenHeight = screenHeight
            )
            return if (okBtn != null) {
                SmartStepResolution(okBtn, "Matched 'OK' button")
            } else {
                SmartStepResolution(null, "Waiting for 'OK' button", shouldWaitMore = hasUi)
            }
        }

        // 12. Generic custom step-name matcher
        val extracted = extractKeywordsFromStepTitle(stepTitle)
        if (extracted.isNotEmpty()) {
            val matched = findBestMatchingNode(
                nodes = nodes,
                keywords = extracted,
                clickablePreferred = true,
                excludeEditable = true,
                nearX = fallbackX,
                nearY = fallbackY,
                screenWidth = screenWidth,
                screenHeight = screenHeight
            )
            if (matched != null) {
                return SmartStepResolution(matched, "Matched '${matched.combinedLabel.ifBlank { extracted.first() }}'")
            }
        }

        return SmartStepResolution(null, "Using saved spot", shouldWaitMore = false)
    }

    suspend fun tapNodeOrPoint(
        service: AccessibilityService,
        node: NodeSnapshot?,
        fallbackX: Float,
        fallbackY: Float
    ): Boolean {
        if (node != null) {
            val cx = node.bounds.centerX().toFloat().coerceAtLeast(1f)
            val cy = node.bounds.centerY().toFloat().coerceAtLeast(1f)
            val gestureOk = performTapAt(service, cx, cy)
            if (gestureOk) return true
            if (node.rawNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
                tapVisualListener?.invoke(cx, cy)
                return true
            }
        }
        return performTapAt(service, fallbackX, fallbackY)
    }

    suspend fun performTapAt(service: AccessibilityService, x: Float, y: Float): Boolean {
        val safeX = x.coerceAtLeast(1f)
        val safeY = y.coerceAtLeast(1f)
        val path = Path().apply { moveTo(safeX, safeY) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        beforeTapGesture?.invoke(safeX, safeY)
        try {
            return suspendCancellableCoroutine { cont ->
                val dispatched = service.dispatchGesture(
                    gesture,
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                    null
                )
                if (dispatched) {
                    tapVisualListener?.invoke(safeX, safeY)
                } else if (cont.isActive) {
                    cont.resume(false)
                }
            }
        } finally {
            afterTapGesture?.invoke()
        }
    }

    suspend fun performSwipe(
        service: AccessibilityService,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 160L
    ): Boolean {
        val path = Path().apply {
            moveTo(startX.coerceAtLeast(1f), startY.coerceAtLeast(1f))
            lineTo(endX.coerceAtLeast(1f), endY.coerceAtLeast(1f))
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        return suspendCancellableCoroutine { cont ->
            val dispatched = service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!dispatched && cont.isActive) {
                cont.resume(false)
            }
        }
    }

    fun findEditableNodeNearPoint(
        nodes: List<NodeSnapshot>,
        targetX: Float,
        targetY: Float,
        maxDistancePx: Float = 520f
    ): NodeSnapshot? {
        val editables = nodes.filter { it.isEditable && it.isEnabled }
        if (editables.isEmpty()) return null

        val insideBounds = editables.firstOrNull {
            targetX >= it.bounds.left && targetX <= it.bounds.right &&
                targetY >= it.bounds.top && targetY <= it.bounds.bottom
        }
        if (insideBounds != null) return insideBounds

        val nearest = editables.minByOrNull {
            abs(it.bounds.centerX() - targetX) + abs(it.bounds.centerY() - targetY)
        } ?: return null

        val dist = abs(nearest.bounds.centerX() - targetX) + abs(nearest.bounds.centerY() - targetY)
        return if (dist <= maxDistancePx) nearest else editables.firstOrNull()
    }

    fun setNodeText(node: NodeSnapshot, value: String): Boolean {
        val raw = node.rawNode ?: return false
        raw.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        return raw.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun inputOrPasteText(
        service: AccessibilityService,
        nodes: List<NodeSnapshot>,
        targetX: Float,
        targetY: Float,
        value: String
    ): Boolean {
        if (value.isEmpty()) return true
        val targetNode = findEditableNodeNearPoint(nodes, targetX, targetY)
        if (targetNode != null && setNodeText(targetNode, value)) {
            return true
        }

        // Clipboard paste fallback (works in WebViews & custom EditTexts where ACTION_SET_TEXT is ignored)
        try {
            val clipboard = service.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("tapflow_text", value))
        } catch (_: Exception) {
        }

        val focusNode = targetNode?.rawNode ?: service.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focusNode != null) {
            focusNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            if (focusNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
                return true
            }
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
            }
            return focusNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
        return false
    }
}
