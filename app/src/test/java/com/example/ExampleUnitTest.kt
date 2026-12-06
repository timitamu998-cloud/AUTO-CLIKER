package com.example

import com.example.automation.AccessibilityNodeHelper
import com.example.automation.NodeSnapshot
import com.example.automation.ScreenBounds
import com.example.data.local.ManualStepType
import com.example.data.repository.AutomationRepository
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

    @Test
    fun findAppPickerSearchIcon_targetsToolbarAndIgnoresBannerAd() {
        // Screen 1080x2400: green toolbar spans ~84..276px (3.5%..11.5%), ad banner spans ~280..440px (11.6%..18.3%)
        val nodes = listOf(
            fakeNode(text = "Clone Master", bounds = ScreenBounds(180, 140, 560, 220), clickable = false),
            fakeNode(
                text = "",
                desc = "Search",
                className = "android.widget.ImageView",
                bounds = ScreenBounds(840, 150, 920, 230),
                clickable = true
            ),
            // Banner ad CTA / icon immediately below toolbar (WELCOME BONUS / CoinDCX)
            fakeNode(
                text = "WELCOME BONUS",
                bounds = ScreenBounds(40, 300, 520, 380),
                clickable = true
            ),
            fakeNode(
                text = "अभी खेलें",
                desc = "search_ad_banner",
                bounds = ScreenBounds(700, 300, 1020, 410),
                clickable = true
            )
        )
        val searchIcon = AccessibilityNodeHelper.findAppPickerSearchIcon(nodes, 1080, 2400)
        assertNotNull(searchIcon)
        assertEquals(190, searchIcon?.bounds?.centerY())

        // Without explicit desc, still prefers unlabeled compact icon inside toolbar and ignores banner ad
        val unlabeledNodes = listOf(
            fakeNode(
                text = "",
                className = "android.widget.ImageView",
                bounds = ScreenBounds(840, 150, 920, 230),
                clickable = true
            ),
            fakeNode(
                text = "",
                className = "android.widget.ImageView",
                bounds = ScreenBounds(840, 310, 920, 390),
                clickable = true
            )
        )
        val fallbackSearchIcon = AccessibilityNodeHelper.findAppPickerSearchIcon(unlabeledNodes, 1080, 2400)
        assertNotNull(fallbackSearchIcon)
        assertEquals(190, fallbackSearchIcon?.bounds?.centerY())
    }

    @Test
    fun findTargetAppInPicker_ignoresBannerAdsAndSearchBox_selectsWin379Row() {
        val nodes = listOf(
            fakeNode(
                text = "WIN379",
                bounds = ScreenBounds(180, 140, 820, 230),
                editable = true
            ),
            fakeNode(
                text = "Lucky Spin Free ₹500 PLAY NOW WIN379",
                bounds = ScreenBounds(60, 290, 980, 440),
                clickable = true
            ),
            fakeNode(
                text = "Olymptrade INSTALL",
                bounds = ScreenBounds(60, 295, 980, 445),
                clickable = true
            ),
            fakeNode(
                text = "WIN379",
                bounds = ScreenBounds(180, 560, 460, 620),
                clickable = true
            ),
            fakeNode(
                text = "com.win379.app",
                bounds = ScreenBounds(180, 620, 540, 670),
                clickable = true
            )
        )
        val picked = AccessibilityNodeHelper.findTargetAppInPicker(
            nodes = nodes,
            targetAppName = "WIN379",
            packageHint = "com.win379.app",
            screenWidth = 1080,
            screenHeight = 2400
        )
        assertNotNull(picked)
        assertEquals("WIN379", picked?.text)
        assertTrue((picked?.bounds?.centerY() ?: 0) >= 492)
    }

    @Test
    fun extractHighestCloneNumber_andFindCloneCard10_ignoresPeekingTopEdge() {
        val nodes = listOf(
            // Peeking card edge under banner ad (< 20.5% of 2400 = 492px)
            fakeNode(text = "WIN379", bounds = ScreenBounds(160, 410, 340, 460)),
            // Card #8, #9, and bottom Card #10 alongside FAB
            fakeNode(text = "8", bounds = ScreenBounds(60, 600, 120, 660)),
            fakeNode(text = "WIN379", bounds = ScreenBounds(140, 720, 340, 780)),
            fakeNode(text = "9", bounds = ScreenBounds(60, 1180, 120, 1240)),
            fakeNode(text = "WIN379", bounds = ScreenBounds(140, 1300, 340, 1360)),
            fakeNode(text = "10", bounds = ScreenBounds(60, 1980, 125, 2040)),
            fakeNode(text = "WIN379", bounds = ScreenBounds(140, 2080, 360, 2140))
        )
        assertEquals(10, AccessibilityNodeHelper.extractHighestCloneNumber(nodes, "WIN379", 1080, 2400))
        val card10 = AccessibilityNodeHelper.findCloneCardByNumber(nodes, "WIN379", 10, 1080, 2400)
        assertNotNull(card10)
        assertEquals(2110, card10?.bounds?.centerY())
    }

    @Test
    fun findRefreshAndQuitConfirm_matchPage11AndPage13Layouts() {
        // Page 11 layout: wallet balance around 35.5% height (~852px on 2400)
        val balanceNodes = listOf(
            fakeNode(text = "₹3", bounds = ScreenBounds(280, 825, 360, 880)),
            fakeNode(
                text = "",
                className = "android.widget.ImageView",
                bounds = ScreenBounds(390, 822, 455, 885),
                clickable = true
            )
        )
        val refresh = AccessibilityNodeHelper.findRefreshButtonNearBalance(balanceNodes, 1080, 2400)
        assertNotNull(refresh)
        assertEquals(422, refresh?.bounds?.centerX())

        // Page 13 layout: Message Confirmation / Exit APP ?
        val quitNodes = listOf(
            fakeNode(text = "Message Confirmation"),
            fakeNode(text = "Exit APP ?"),
            fakeNode(text = "Cancel", bounds = ScreenBounds(200, 1310, 440, 1410)),
            fakeNode(text = "OK", bounds = ScreenBounds(560, 1310, 800, 1410))
        )
        val ok = AccessibilityNodeHelper.findQuitConfirmButton(quitNodes)
        assertNotNull(ok)
        assertEquals("OK", ok?.text)
    }

    @Test
    fun findGuestButtonNode_andIsOnGuestLoginScreen_handlePage7AndDoNotTriggerAdDetection() {
        val guestDialogNodes = listOf(
            fakeNode(text = "+91", bounds = ScreenBounds(120, 740, 220, 810), clickable = false),
            fakeNode(text = "Phone Number", bounds = ScreenBounds(240, 740, 780, 810), editable = true),
            fakeNode(text = "Next", bounds = ScreenBounds(120, 1020, 960, 1140), clickable = true),
            fakeNode(text = "—Or—", bounds = ScreenBounds(440, 1240, 640, 1300), clickable = false),
            fakeNode(text = "Guest", bounds = ScreenBounds(120, 1480, 960, 1610), clickable = false)
        )

        val guestBtn = AccessibilityNodeHelper.findGuestButtonNode(guestDialogNodes, 1080, 2400)
        assertNotNull(guestBtn)
        assertEquals("Guest", guestBtn?.text)
        assertEquals(1545, guestBtn?.bounds?.centerY())
        assertTrue(AccessibilityNodeHelper.isOnGuestLoginScreen(guestDialogNodes, 1080, 2400))
        assertFalse(AccessibilityNodeHelper.detectAdScreen(guestDialogNodes, "com.win379.app", 1080, 2400))

        // Home screen before Sign In / Sign Up must NOT be confused for Guest login screen
        val homeNodes = listOf(
            fakeNode(text = "WIN379.COM", bounds = ScreenBounds(40, 80, 320, 140)),
            fakeNode(text = "Sign In / Sign Up", bounds = ScreenBounds(120, 740, 960, 830)),
            fakeNode(text = "All Game", bounds = ScreenBounds(120, 1100, 320, 1160)),
            fakeNode(text = "Get ₹200", bounds = ScreenBounds(400, 2200, 650, 2300)),
            fakeNode(text = "Earn Money", bounds = ScreenBounds(680, 2200, 900, 2300))
        )
        assertFalse(AccessibilityNodeHelper.isOnGuestLoginScreen(homeNodes, 1080, 2400))
        assertNull(AccessibilityNodeHelper.findGuestButtonNode(homeNodes, 1080, 2400))
    }

    @Test
    fun findLastCreatedCloneCard_selectsHighestNewestClone_andIgnoresBannerAd() {
        val nodes = listOf(
            fakeNode(text = "WIN379", bounds = ScreenBounds(140, 320, 340, 380)), // inside banner band
            fakeNode(text = "6", bounds = ScreenBounds(60, 620, 120, 680)),
            fakeNode(text = "WIN379", bounds = ScreenBounds(140, 720, 340, 780)),
            fakeNode(text = "7", bounds = ScreenBounds(60, 1180, 120, 1240)),
            fakeNode(text = "WIN379", bounds = ScreenBounds(140, 1280, 340, 1340)),
            fakeNode(text = "8", bounds = ScreenBounds(60, 1820, 120, 1880)),
            fakeNode(text = "WIN379", bounds = ScreenBounds(140, 1920, 340, 1980))
        )
        val (lastNum, lastCard) = AccessibilityNodeHelper.findLastCreatedCloneCard(nodes, "WIN379", 1080, 2400)
        assertEquals(8, lastNum)
        assertNotNull(lastCard)
        assertEquals(1950, lastCard?.bounds?.centerY())
    }

    @Test
    fun findEditableNodeNearPoint_selectsClosestTextInputField() {
        val nodes = listOf(
            fakeNode(text = "Search", bounds = ScreenBounds(180, 140, 820, 230), editable = true),
            fakeNode(text = "Phone Number", bounds = ScreenBounds(240, 740, 780, 820), editable = true)
        )
        val searchBox = AccessibilityNodeHelper.findEditableNodeNearPoint(nodes, 480f, 190f)
        assertEquals("Search", searchBox?.text)

        val phoneBox = AccessibilityNodeHelper.findEditableNodeNearPoint(nodes, 500f, 780f)
        assertEquals("Phone Number", phoneBox?.text)
    }

    @Test
    fun defaultManualSteps_includesAllThirteenPdfWorkflowSteps() {
        val steps = AutomationRepository.defaultManualSteps("WIN379")
        assertEquals(13, steps.size)
        assertEquals((1..13).toList(), steps.map { it.stepOrder })

        // Verify key step types & text input from the 15-page PDF workflow
        assertEquals(ManualStepType.TAP, steps[0].actionType)
        assertEquals(ManualStepType.TAP, steps[1].actionType)
        assertEquals(ManualStepType.TAP_AND_TEXT, steps[2].actionType)
        assertEquals("WIN379", steps[2].inputText)
        assertEquals(ManualStepType.TAP, steps[3].actionType)
        assertEquals(ManualStepType.OPEN_LAST_CLONE, steps[4].actionType)
        assertEquals(ManualStepType.TAP, steps[5].actionType) // Sign In / Sign Up
        assertEquals(ManualStepType.TAP, steps[6].actionType) // Guest
        assertEquals(0.500f, steps[6].xNorm, 0.001f)
        assertEquals(0.645f, steps[6].yNorm, 0.001f)
        assertEquals(0.930f, steps[7].xNorm, 0.001f) // Cashback X
        assertEquals(0.120f, steps[7].yNorm, 0.001f)
        assertEquals(0.500f, steps[8].xNorm, 0.001f) // 7 Day Gifts Claim
        assertEquals(0.755f, steps[8].yNorm, 0.001f)
        assertEquals(0.500f, steps[9].xNorm, 0.001f) // Congratulations OK
        assertEquals(0.678f, steps[9].yNorm, 0.001f)
        assertEquals(0.395f, steps[10].xNorm, 0.001f) // Balance Refresh
        assertEquals(0.348f, steps[10].yNorm, 0.001f)
        assertEquals(ManualStepType.BACK, steps[11].actionType) // Press Back
        assertEquals(0.625f, steps[12].xNorm, 0.001f) // Exit App OK
        assertEquals(0.562f, steps[12].yNorm, 0.001f)
    }

    @Test
    fun resolveSmartStepTarget_findsExactNamedElements_andWaitsForDashboardTransition() {
        // 1. Search Icon step must WAIT while still on Clone Master Dashboard (never tap Dashboard QR icon)
        val dashboardNodes = listOf(
            fakeNode(text = "Clone Master", bounds = ScreenBounds(80, 120, 420, 200)),
            fakeNode(text = "1", bounds = ScreenBounds(60, 620, 120, 680)),
            fakeNode(text = "WIN379", bounds = ScreenBounds(150, 720, 340, 780)),
            fakeNode(text = "", desc = "Add", className = "android.widget.ImageButton", bounds = ScreenBounds(820, 1980, 980, 2140))
        )
        val waitResolution = AccessibilityNodeHelper.resolveSmartStepTarget(
            stepTitle = "Tap Search Icon (Page 3)",
            actionType = ManualStepType.TAP,
            inputText = "",
            targetAppName = "WIN379",
            packageHint = "com.win379.app",
            fallbackX = 885f,
            fallbackY = 187f,
            nodes = dashboardNodes,
            screenWidth = 1080,
            screenHeight = 2400
        )
        assertNull(waitResolution.node)
        assertTrue(waitResolution.shouldWaitMore)

        // 2. Once on App Picker, resolves Search icon cleanly even if shifted slightly
        val pickerNodes = listOf(
            fakeNode(text = "Clone Master", bounds = ScreenBounds(180, 140, 560, 220), clickable = false),
            fakeNode(text = "", desc = "Search", className = "android.widget.ImageView", bounds = ScreenBounds(850, 155, 930, 235)),
            fakeNode(text = "WhatsApp", bounds = ScreenBounds(180, 520, 420, 580)),
            fakeNode(text = "com.whatsapp", bounds = ScreenBounds(180, 580, 480, 630)),
            fakeNode(text = "org.telegram.messenger", bounds = ScreenBounds(180, 820, 560, 870))
        )
        val searchRes = AccessibilityNodeHelper.resolveSmartStepTarget(
            stepTitle = "Tap Search Icon (Page 3)",
            actionType = ManualStepType.TAP,
            inputText = "",
            targetAppName = "WIN379",
            packageHint = "com.win379.app",
            fallbackX = 885f,
            fallbackY = 187f,
            nodes = pickerNodes,
            screenWidth = 1080,
            screenHeight = 2400
        )
        assertNotNull(searchRes.node)
        assertEquals(890, searchRes.node?.bounds?.centerX())

        // 3. Resolves custom user-named step by label (e.g. "Click Verify Now")
        val customScreenNodes = listOf(
            fakeNode(text = "Welcome", bounds = ScreenBounds(100, 300, 500, 380)),
            fakeNode(text = "Verify Now", bounds = ScreenBounds(240, 1280, 840, 1400)),
            fakeNode(text = "Cancel", bounds = ScreenBounds(240, 1480, 840, 1580))
        )
        val customRes = AccessibilityNodeHelper.resolveSmartStepTarget(
            stepTitle = "Click Verify Now",
            actionType = ManualStepType.TAP,
            inputText = "",
            targetAppName = "WIN379",
            packageHint = "com.win379.app",
            fallbackX = 540f,
            fallbackY = 1200f,
            nodes = customScreenNodes,
            screenWidth = 1080,
            screenHeight = 2400
        )
        assertNotNull(customRes.node)
        assertEquals("Verify Now", customRes.node?.text)
        assertEquals(1340, customRes.node?.bounds?.centerY())

        // 4. Resolves Cashback X even when popup X is near right edge (x = 93%, y = 12%)
        val cashbackNodes = listOf(
            fakeNode(text = "First Deposit", bounds = ScreenBounds(180, 260, 520, 340)),
            fakeNode(text = "100% Cashback", bounds = ScreenBounds(180, 420, 820, 560)),
            fakeNode(text = "", className = "android.widget.ImageView", bounds = ScreenBounds(970, 260, 1040, 330)),
            fakeNode(text = "Deposit", bounds = ScreenBounds(260, 1800, 820, 1920))
        )
        val cashbackCloseRes = AccessibilityNodeHelper.resolveSmartStepTarget(
            stepTitle = "Close 100% Cashback X (Page 8)",
            actionType = ManualStepType.TAP,
            inputText = "",
            targetAppName = "WIN379",
            packageHint = "com.win379.app",
            fallbackX = 1004f,
            fallbackY = 288f,
            nodes = cashbackNodes,
            screenWidth = 1080,
            screenHeight = 2400
        )
        assertNotNull(cashbackCloseRes.node)
        assertEquals(1005, cashbackCloseRes.node?.bounds?.centerX())
        assertEquals(295, cashbackCloseRes.node?.bounds?.centerY())
    }
}
