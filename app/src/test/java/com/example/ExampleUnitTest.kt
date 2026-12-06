package com.example

import com.example.automation.AccessibilityNodeHelper
import com.example.automation.NodeSnapshot
import com.example.automation.ScreenBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    private fun fakeNode(
        text: String = "",
        desc: String = "",
        className: String = "android.widget.TextView",
        pkg: String = "com.win379.app",
        bounds: ScreenBounds = ScreenBounds(100, 100, 300, 180),
        clickable: Boolean = true
    ) = NodeSnapshot(
        text = text,
        contentDescription = desc,
        viewId = "",
        className = className,
        packageName = pkg,
        bounds = bounds,
        isClickable = clickable,
        isEnabled = true,
        isEditable = false,
        rawNode = null
    )

    @Test
    fun extractAdCountdownSeconds_parsesRewardTimer() {
        val nodes = listOf(
            fakeNode(text = "TradingOcta"),
            fakeNode(text = "Reward in 7 seconds")
        )
        assertEquals(7, AccessibilityNodeHelper.extractAdCountdownSeconds(nodes))
    }

    @Test
    fun extractPrimaryBalance_parsesRupeeValue() {
        val nodes = listOf(
            fakeNode(text = "Wallet"),
            fakeNode(text = "₹1,245.50")
        )
        val (text, value) = AccessibilityNodeHelper.extractPrimaryBalance(nodes)
        assertEquals("₹1,245.50", text)
        assertEquals(1245.50, value ?: 0.0, 0.01)
    }

    @Test
    fun detectAdScreen_identifiesTradingOctaAd() {
        val nodes = listOf(
            fakeNode(text = "Reward in 7 seconds"),
            fakeNode(text = "Google Play"),
            fakeNode(text = "Open")
        )
        assertTrue(AccessibilityNodeHelper.detectAdScreen(nodes, "com.google.android.gms.ads"))
    }

    @Test
    fun findCloseIconNode_findsTopRightDismissButton() {
        val nodes = listOf(
            fakeNode(text = "First Deposit"),
            fakeNode(
                text = "",
                desc = "Close",
                className = "android.widget.ImageView",
                bounds = ScreenBounds(960, 180, 1030, 250)
            )
        )
        val matched = AccessibilityNodeHelper.findCloseIconNode(nodes, 1080, 2400)
        assertNotNull(matched)
    }
}
