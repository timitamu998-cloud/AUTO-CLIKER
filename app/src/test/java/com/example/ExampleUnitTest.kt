package com.example

import com.example.automation.AccessibilityNodeHelper
import com.example.automation.NodeSnapshot
import com.example.automation.ScreenBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun detectAdScreen_identifiesTradingOctaAd_andIgnoresCloneMasterBanner() {
        val adNodes = listOf(
            fakeNode(text = "Reward in 7 seconds"),
            fakeNode(text = "Google Play"),
            fakeNode(text = "Open")
        )
        assertTrue(AccessibilityNodeHelper.detectAdScreen(adNodes, "com.google.android.gms.ads"))

        val cloneMasterNodes = listOf(
            fakeNode(text = "Clone Master", bounds = ScreenBounds(180, 120, 500, 190)),
            fakeNode(text = "CoinDCX", bounds = ScreenBounds(80, 260, 260, 320)),
            fakeNode(text = "1", bounds = ScreenBounds(60, 620, 120, 680)),
            fakeNode(text = "WIN379", bounds = ScreenBounds(160, 740, 340, 800)),
            fakeNode(
                text = "",
                className = "android.widget.ImageButton",
                bounds = ScreenBounds(820, 1980, 980, 2140),
                clickable = true
            )
        )
        assertFalse(AccessibilityNodeHelper.detectAdScreen(cloneMasterNodes, "com.clone.master", 1080, 2400))
    }

    @Test
    fun findCloseIconNode_findsTopRightDismissButton_andIgnoresFlyX() {
        val nodes = listOf(
            fakeNode(text = "First Deposit"),
            fakeNode(
                text = "",
                desc = "Close",
                className = "android.widget.ImageView",
                bounds = ScreenBounds(960, 240, 1030, 310)
            )
        )
        assertNotNull(AccessibilityNodeHelper.findCloseIconNode(nodes, 1080, 2400))

        val trapNodes = listOf(
            fakeNode(text = "First Deposit", bounds = ScreenBounds(150, 300, 600, 380)),
            fakeNode(text = "FlyX", bounds = ScreenBounds(500, 1300, 700, 1380)),
            fakeNode(text = "1000x", bounds = ScreenBounds(780, 1500, 960, 1580)),
            fakeNode(
                text = "",
                className = "android.widget.ImageView",
                bounds = ScreenBounds(940, 80, 1020, 150)
            )
        )
        assertNull(AccessibilityNodeHelper.findCloseIconNode(trapNodes, 1080, 2400, isAdScreen = false))
    }

    @Test
    fun extractHighestCloneNumber_andFindCloneCardByNumber() {
        val nodes = listOf(
            fakeNode(text = "7", bounds = ScreenBounds(60, 620, 120, 680)),
            fakeNode(text = "WIN379", bounds = ScreenBounds(140, 720, 340, 780)),
            fakeNode(text = "8", bounds = ScreenBounds(60, 1100, 120, 1160)),
            fakeNode(text = "WIN379", bounds = ScreenBounds(140, 1200, 340, 1260))
        )
        assertEquals(8, AccessibilityNodeHelper.extractHighestCloneNumber(nodes, "WIN379", 1080, 2400))
        val card8 = AccessibilityNodeHelper.findCloneCardByNumber(nodes, "WIN379", 8, 1080, 2400)
        assertNotNull(card8)
        assertEquals(1230, card8?.bounds?.centerY())
    }

    @Test
    fun findRefreshButtonNearBalance_findsAdjacentIcon() {
        val nodes = listOf(
            fakeNode(text = "₹3.00", bounds = ScreenBounds(200, 420, 340, 480)),
            fakeNode(
                text = "",
                className = "android.widget.ImageView",
                bounds = ScreenBounds(360, 420, 420, 480),
                clickable = true
            )
        )
        val refresh = AccessibilityNodeHelper.findRefreshButtonNearBalance(nodes, 1080, 2400)
        assertNotNull(refresh)
        assertEquals(390, refresh?.bounds?.centerX())
    }

    @Test
    fun findQuitConfirmButton_detectsExitPopupOk() {
        val nodes = listOf(
            fakeNode(text = "Are you sure you want to exit?"),
            fakeNode(text = "Cancel", bounds = ScreenBounds(200, 1300, 440, 1400)),
            fakeNode(text = "OK", bounds = ScreenBounds(620, 1300, 860, 1400))
        )
        val ok = AccessibilityNodeHelper.findQuitConfirmButton(nodes)
        assertNotNull(ok)
        assertEquals("OK", ok?.text)
    }
}
