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

    private val countdownRegex = Regex("""(?:reward\s*in|close\s*in|skip\s*in|in)?\s*(\d{1,2})\s*(?:seconds?|secs?|s)\b""", RegexOption.IGNORE_CASE)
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
        clickablePreferred: Boolean = true
    ): NodeSnapshot? {
        val cleaned = keywords.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return null

        var bestNode: NodeSnapshot? = null
        var bestScore = Int.MIN_VALUE

        for (node in nodes) {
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

    fun findCloseIconNode(
        nodes: List<NodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int
    ): NodeSnapshot? {
        val explicitKeywords = listOf("close", "dismiss", "cancel", "skip", ">>", "×", "✕", "x", "no thanks")
        findBestMatchingNode(nodes, explicitKeywords, clickablePreferred = true)?.let { matched ->
            if (matched.bounds.width() < screenWidth * 0.45f) {
                return matched
            }
        }

        // Heuristic: small clickable button/image in top-right or top-left zone
        return nodes.firstOrNull { node ->
            val inTopBand = node.bounds.centerY() < screenHeight * 0.32f
            val inCorner = node.bounds.centerX() > screenWidth * 0.72f || node.bounds.centerX() < screenWidth * 0.25f
            val compactSize = node.bounds.width() in 20..200 && node.bounds.height() in 20..200
            val isActionClass = node.className.contains("Image", ignoreCase = true) ||
                node.className.contains("Button", ignoreCase = true) ||
                node.isClickable
            inTopBand && inCorner && compactSize && isActionClass && node.isEnabled
        }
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

        val adHints = listOf("Reward in", "Google Play", "Sponsored", "Skip video", "Install", "Close Ad")
        val hasGooglePlay = nodes.any { it.combinedLabel.contains("Google Play", ignoreCase = true) }
        val hasOpenOrInstall = nodes.any {
            it.combinedLabel.equals("Open", ignoreCase = true) ||
                it.combinedLabel.equals("Install", ignoreCase = true)
        }
        if (hasGooglePlay && hasOpenOrInstall) return true

        return screenContainsAnyKeyword(nodes, adHints.take(2)) != null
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
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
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
        durationMs: Long = 380L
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
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        return raw.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
}
