package com.example

import com.example.automation.AccessibilityNodeHelper
import com.example.automation.NodeSnapshot
import com.example.automation.ScreenBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    private fun fakeNode(
        text: String = "",
        desc: String = "",
        viewId: String = "",
        className: String = "android.widget.TextView",
        pkg: String = "com.win379.app",
        bounds: ScreenBounds = ScreenBounds(100, 100, 300, 180),
        clickable: Boolean = true,
        editable: Boolean = false
    ) = NodeSnapshot(
        text = text,
        contentDescription = desc,
        viewId = viewId,
        className = className,
        packageName = pkg,
        bounds = bounds,
        isClickable = clickable,
        isEnabled = true,
        isEditable = editable,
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
                bounds = ScreenBounds(960, 240, 1030, 310)
            )
        )
        val matched = AccessibilityNodeHelper.findCloseIconNode(nodes, 1080, 2400)
        assertNotNull(matched)
    }

    @Test
    fun findCloseIconNode_ignoresFlyXAndTopBellHeader() {
        val nodes = listOf(
            fakeNode(text = "First Deposit", bounds = ScreenBounds(150, 300, 600, 380)),
            fakeNode(text = "FlyX", bounds = ScreenBounds(500, 1300, 700, 1380)),
            fakeNode(text = "1000x", bounds = ScreenBounds(780, 1500, 960, 1580)),
            fakeNode(
                text = "",
                className = "android.widget.ImageView",
                bounds = ScreenBounds(940, 80, 1020, 150) // top header bell inside y < 0.085*h
            )
        )
        val matched = AccessibilityNodeHelper.findCloseIconNode(nodes, 1080, 2400, isAdScreen = false)
        assertNull(matched)
    }

    @Test
    fun findCloneMasterPlusFab_findsBottomRightFab() {
        val nodes = listOf(
            fakeNode(text = "WIN379", bounds = ScreenBounds(150, 450, 500, 520), editable = true),
            fakeNode(
                text = "",
                className = "android.widget.ImageButton",
                bounds = ScreenBounds(820, 1980, 980, 2140),
                clickable = true
            )
        )
        val fab = AccessibilityNodeHelper.findCloneMasterPlusFab(nodes, 1080, 2400)
        assertNotNull(fab)
        assertEquals(900, fab?.bounds?.centerX())
    }

    @Test
    fun findAppPickerSearchIcon_findsTopRightMagnifier() {
        val nodes = listOf(
            fakeNode(text = "Clone Master", bounds = ScreenBounds(180, 140, 550, 220)),
            fakeNode(
                text = "",
                desc = "Search",
                className = "android.widget.ImageView",
                bounds = ScreenBounds(830, 140, 940, 240),
                clickable = true
            )
        )
        val search = AccessibilityNodeHelper.findAppPickerSearchIcon(nodes, 1080, 2400)
        assertNotNull(search)
    }
}
