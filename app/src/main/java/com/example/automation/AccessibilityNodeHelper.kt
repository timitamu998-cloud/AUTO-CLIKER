package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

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

object AccessibilityNodeHelper {

    private val countdownRegex = Regex(
        """(?:reward\s*in|close\s*in|skip\s*in|in)?\s*(\d{1,2})\s*(?:seconds?|secs?|s)\b""",
        RegexOption.IGNORE_CASE
    )
    private val currencyRegex = Regex("""(?:₹|Rs\.?|INR)\s*([\d,]+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)

    fun collectScreenNodes(service: AccessibilityService): List<NodeSnapshot> {
        val result = mutableListOf<NodeSnapshot>()
        val roots = mutableListOf<AccessibilityNodeInfo>()

        try {
            service.windows?.forEach { window ->
                window.root?.let { roots.add(it) }
            }
        } catch (_: Exception) {
        }

        if (roots.isEmpty()) {
            service.rootInActiveWindow?.let { roots.add(it) }
        }

        roots.forEach { root ->
            traverseNode(root, result, depth = 0)
        }
        return result
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo?,
        output: MutableList<NodeSnapshot>,
        depth: Int
    ) {
        if (node == null || depth > 40) return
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
                    packageName = node.packageName?.toString().orEmpty(),
                    bounds = screenBounds,
                    isClickable = node.isClickable,
                    isEnabled = node.isEnabled,
                    isEditable = node.isEditable,
                    rawNode = node
                )
            )
        }

        for (i in 0 until node.childCount) {
            traverseNode(node.getChild(i), output, depth + 1)
        }
    }

    fun findBestMatchingNode(
        nodes: List<NodeSnapshot>,
        keywords: List<String>,
        clickablePreferred: Boolean = true,
        minTopY: Int = 0,
        excludeEditable: Boolean = false
    ): NodeSnapshot? {
        val cleaned = keywords.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return null

        var bestNode: NodeSnapshot? = null
        var bestScore = Int.MIN_VALUE

        for (node in nodes) {
            if (node.bounds.centerY() < minTopY) continue
            if (excludeEditable && node.isEditable) continue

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
                    if (score > bestScore) {
                        bestScore = score
                        bestNode = node
                    }
                }
            }
        }
        return bestNode
    }

    /**
     * Finds genuine close/skip/dismiss icons without falsely matching words containing the letter "x"
     * (like "FlyX", "1000x", or "EXPANDED") or top-bar notification bells.
     */
    fun findCloseIconNode(
        nodes: List<NodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int,
        isAdScreen: Boolean = false
    ): NodeSnapshot? {
        val multiCharKeywords = listOf("close", "dismiss", "cancel", "skip", ">>", "no thanks")
        val exactCloseGlyphs = setOf("x", "×", "✕", "✖", "╳")
        val minY = if (isAdScreen) 0f else screenHeight * 0.085f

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

        // Heuristic fallback for unlabeled icon close buttons in the popup/ad top-right corner
        return nodes.firstOrNull { node ->
            val cy = node.bounds.centerY().toFloat()
            val cx = node.bounds.centerX().toFloat()
            val inBand = cy in (if (isAdScreen) screenHeight * 0.02f else screenHeight * 0.095f)..(screenHeight * 0.30f)
            val inCorner = cx > screenWidth * 0.78f || (isAdScreen && cx < screenWidth * 0.22f)
            val compactSize = node.bounds.width() in 28..180 && node.bounds.height() in 28..180
            val isActionClass = node.className.contains("Image", ignoreCase = true) ||
                node.className.contains("Button", ignoreCase = true) ||
                node.isClickable
            inBand && inCorner && compactSize && isActionClass && node.isEnabled
        }
    }

    /**
     * Locates the green circular '+' FAB in Clone Master's bottom-right corner.
     */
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

    /**
     * Locates the top-right magnifying glass Search icon on Clone Master's App Picker screen.
     */
    fun findAppPickerSearchIcon(
        nodes: List<NodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int
    ): NodeSnapshot? {
        val explicit = findBestMatchingNode(
            nodes = nodes,
            keywords = listOf("search", "action_search", "menu_search"),
            clickablePreferred = true
        )
        if (explicit != null && explicit.bounds.centerY() < screenHeight * 0.16f && !explicit.isEditable) {
            return explicit
        }

        return nodes.filter { node ->
            val cx = node.bounds.centerX().toFloat()
            val cy = node.bounds.centerY().toFloat()
            val inHeader = cy in (screenHeight * 0.03f)..(screenHeight * 0.14f)
            val inRightZone = cx in (screenWidth * 0.70f)..(screenWidth * 0.90f)
            val compact = node.bounds.width() in 40..200 && node.bounds.height() in 40..200
            inHeader && inRightZone && compact && node.isClickable && node.isEnabled
        }.minByOrNull { it.bounds.left }
    }

    fun isOnCloneMasterAppPicker(nodes: List<NodeSnapshot>): Boolean {
        val hasPackageRows = nodes.count {
            it.text.startsWith("com.", ignoreCase = true) ||
                it.text.startsWith("org.", ignoreCase = true)
        } >= 2
        val hasHotHeader = nodes.any { it.text.equals("HOT", ignoreCase = true) }
        val hasSearchField = nodes.any { it.isEditable && it.bounds.centerY() < 400 }
        return hasPackageRows || hasHotHeader || hasSearchField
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

    fun extractAdCountdownSeconds(nodes: List<NodeSnapshot>): Int? {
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
        }
        return null
    }

    fun detectAdScreen(nodes: List<NodeSnapshot>, activePackage: String): Boolean {
        val lowerPkg = activePackage.lowercase()
        if (lowerPkg.contains("ads") ||
            lowerPkg.contains("applovin") ||
            lowerPkg.contains("unity3d") ||
            lowerPkg.contains("bytedance") ||
            lowerPkg.contains("pangle") ||
            lowerPkg.contains("vungle") ||
            lowerPkg.contains("mbridge") ||
            lowerPkg.contains("ironsource")
        ) {
            return true
        }
        if (extractAdCountdownSeconds(nodes) != null) return true

        val hasGooglePlay = nodes.any { it.combinedLabel.contains("Google Play", ignoreCase = true) }
        val hasOpenOrInstall = nodes.any {
            it.combinedLabel.equals("Open", ignoreCase = true) ||
                it.combinedLabel.equals("Install", ignoreCase = true)
        }
        if (hasGooglePlay && hasOpenOrInstall) return true

        return screenContainsAnyKeyword(nodes, listOf("Reward in", "Skip video", "Close Ad")) != null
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
                return true
            }
        }
        return performTapAt(service, fallbackX, fallbackY)
    }

    suspend fun performTapAt(service: AccessibilityService, x: Float, y: Float): Boolean {
        val safeX = x.coerceAtLeast(1f)
        val safeY = y.coerceAtLeast(1f)
        val path = Path().apply { moveTo(safeX, safeY) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 40L)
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

    suspend fun performSwipe(
        service: AccessibilityService,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 240L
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

    fun setNodeText(node: NodeSnapshot, value: String): Boolean {
        val raw = node.rawNode ?: return false
        raw.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        return raw.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
}
