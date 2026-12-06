package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AppLaunchCandidate
import com.example.data.model.AutomationSettings
import com.example.data.model.CalibrationTarget
import kotlin.math.roundToInt

private enum class AppPickerMode {
    LAUNCH_APP,
    CLONE_TARGET
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(
    settings: AutomationSettings,
    installedApps: List<AppLaunchCandidate>,
    isServiceConnected: Boolean,
    onRefreshInstalledApps: () -> Unit,
    onToggleCustomLaunchApp: (Boolean) -> Unit,
    onLaunchAppNameChange: (String) -> Unit,
    onSelectLaunchApp: (AppLaunchCandidate) -> Unit,
    onTestLaunchApp: () -> Unit,
    onToggleCustomCloneTarget: (Boolean) -> Unit,
    onTargetCloneAppNameChange: (String) -> Unit,
    onSelectTargetCloneApp: (AppLaunchCandidate) -> Unit,
    onCloneCountChange: (Int) -> Unit,
    onRepeatCountChange: (Int) -> Unit,
    onToggleContinuousCloneLoop: (Boolean) -> Unit,
    onToggleOneTimeCloneSetup: (Boolean) -> Unit,
    onSetClonesAlreadyCreated: (Boolean) -> Unit,
    onToggleDismissPopups: (Boolean) -> Unit,
    onToggleGuestSignUp: (Boolean) -> Unit,
    onToggleSmartAdSkip: (Boolean) -> Unit,
    onToggleDailyBonusClaim: (Boolean) -> Unit,
    onToggleAutoRefreshBalance: (Boolean) -> Unit,
    onToggleAutoExitAfterClaim: (Boolean) -> Unit,
    onToggleFloatingController: (Boolean) -> Unit,
    onToggleTapIndicator: (Boolean) -> Unit,
    onAdWaitSecondsChange: (Int) -> Unit,
    onMaxAdSkipClicksChange: (Int) -> Unit,
    onStepDelayChange: (Long) -> Unit,
    onPopupKeywordsChange: (String) -> Unit,
    onCalibrateTarget: (CalibrationTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    var pickerMode by remember { mutableStateOf<AppPickerMode?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Card 1: Which App to Open First (Editable Label + Toggle)
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "1. App to Open First",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Type the exact app name shown on your phone screen (e.g. Gallery or Clone Master)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.customLaunchAppEnabled,
                            onCheckedChange = onToggleCustomLaunchApp,
                            modifier = Modifier.testTag("toggle_custom_launch_app")
                        )
                    }

                    OutlinedTextField(
                        value = settings.launchAppName,
                        onValueChange = onLaunchAppNameChange,
                        enabled = settings.customLaunchAppEnabled,
                        label = { Text("App Name on Screen") },
                        placeholder = { Text("Clone Master or Gallery") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_launch_app_name")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Clone Master", "Gallery", "WIN379").forEach { preset ->
                            AssistChip(
                                onClick = { onLaunchAppNameChange(preset) },
                                label = { Text(preset) },
                                leadingIcon = if (settings.launchAppName.equals(preset, ignoreCase = true)) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onRefreshInstalledApps()
                                searchQuery = ""
                                pickerMode = AppPickerMode.LAUNCH_APP
                            },
                            enabled = settings.customLaunchAppEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_launch_app_button")
                        ) {
                            Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick Installed App")
                        }
                        Button(
                            onClick = onTestLaunchApp,
                            enabled = isServiceConnected,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("test_launch_setup_button")
                        ) {
                            Icon(Icons.Rounded.Launch, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Open")
                        }
                    }
                }
            }
        }

        // Card 2: Which App to Clone Inside Clone Master (Editable + Toggle + One-Time Clone)
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "2. App to Clone & Automate",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Customize which app Clone Master should clone & run daily bonus checks on",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.customCloneTargetEnabled,
                            onCheckedChange = onToggleCustomCloneTarget,
                            modifier = Modifier.testTag("toggle_custom_clone_target")
                        )
                    }

                    OutlinedTextField(
                        value = settings.targetCloneAppName,
                        onValueChange = onTargetCloneAppNameChange,
                        enabled = settings.customCloneTargetEnabled,
                        label = { Text("Target App to Clone") },
                        placeholder = { Text("WIN379") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_target_clone_name")
                    )

                    OutlinedButton(
                        onClick = {
                            onRefreshInstalledApps()
                            searchQuery = ""
                            pickerMode = AppPickerMode.CLONE_TARGET
                        },
                        enabled = settings.customCloneTargetEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pick_clone_target_button")
                    ) {
                        Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Select Target App from Device")
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                    // Number of Clones to Create (editable + stepper + quick chips)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("How Many Clones to Create", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text("Creates this many clones per cycle (1–100)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilledTonalIconButton(
                                    onClick = { onCloneCountChange(settings.cloneCount - 1) },
                                    enabled = settings.cloneCount > 1,
                                    modifier = Modifier.testTag("decrease_clone_count")
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease clones")
                                }
                                OutlinedTextField(
                                    value = settings.cloneCount.toString(),
                                    onValueChange = { raw ->
                                        raw.filter { it.isDigit() }.toIntOrNull()?.let { onCloneCountChange(it) }
                                    },
                                    singleLine = true,
                                    modifier = Modifier
                                        .width(68.dp)
                                        .testTag("input_clone_count")
                                )
                                FilledTonalIconButton(
                                    onClick = { onCloneCountChange(settings.cloneCount + 1) },
                                    enabled = settings.cloneCount < 100,
                                    modifier = Modifier.testTag("increase_clone_count")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase clones")
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(1, 2, 5, 10, 20).forEach { preset ->
                                AssistChip(
                                    onClick = { onCloneCountChange(preset) },
                                    label = { Text("$preset Clones") },
                                    leadingIcon = if (settings.cloneCount == preset) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                    } else null
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))

                    // Number of Times to Repeat the Clone Process
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Repeat Process Count", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Total runs: ${settings.cloneCount} × ${settings.repeatCount} = ${settings.cloneCount * settings.repeatCount} clones",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilledTonalIconButton(
                                    onClick = { onRepeatCountChange(settings.repeatCount - 1) },
                                    enabled = settings.repeatCount > 1,
                                    modifier = Modifier.testTag("decrease_repeat_count")
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease repeat count")
                                }
                                OutlinedTextField(
                                    value = settings.repeatCount.toString(),
                                    onValueChange = { raw ->
                                        raw.filter { it.isDigit() }.toIntOrNull()?.let { onRepeatCountChange(it) }
                                    },
                                    singleLine = true,
                                    modifier = Modifier
                                        .width(68.dp)
                                        .testTag("input_repeat_count")
                                )
                                FilledTonalIconButton(
                                    onClick = { onRepeatCountChange(settings.repeatCount + 1) },
                                    enabled = settings.repeatCount < 100,
                                    modifier = Modifier.testTag("increase_repeat_count")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase repeat count")
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(1, 2, 3, 5, 10).forEach { preset ->
                                AssistChip(
                                    onClick = { onRepeatCountChange(preset) },
                                    label = { Text("${preset}× Repeat") },
                                    leadingIcon = if (settings.repeatCount == preset) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                    } else null
                                )
                            }
                        }
                    }

                    SettingToggleRow(
                        title = "Continuous New Clone Loop",
                        subtitle = "Keeps creating next clone (#7 → #8 → #9...) until Stop",
                        checked = settings.continuousCloneLoop,
                        onCheckedChange = onToggleContinuousCloneLoop,
                        testTag = "toggle_continuous_clone_loop"
                    )

                    SettingToggleRow(
                        title = "Auto-Create New Clones (+ Button)",
                        subtitle = "Taps + → searches app → notes clone # → opens immediately",
                        checked = settings.oneTimeCloneSetupEnabled,
                        onCheckedChange = onToggleOneTimeCloneSetup,
                        testTag = "toggle_one_time_clone"
                    )

                    SettingToggleRow(
                        title = "Use Existing Clones Only",
                        subtitle = if (settings.clonesAlreadyCreated) "ON: Opens existing clones without pressing +" else "OFF: Creates fresh clone each cycle",
                        checked = settings.clonesAlreadyCreated,
                        onCheckedChange = onSetClonesAlreadyCreated,
                        testTag = "toggle_clones_already_created"
                    )
                }
            }
        }

        // Card 3: Smart Popups, Guest Sign-Up, Ads & Bonus Toggles
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "3. Intelligent Automation Toggles",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    SettingToggleRow(
                        title = "Dismiss Unwanted Popups (X)",
                        subtitle = "Auto-closes First Deposit, Cashback & promo modals",
                        checked = settings.dismissPopupsEnabled,
                        onCheckedChange = onToggleDismissPopups,
                        testTag = "toggle_dismiss_popups"
                    )

                    if (settings.dismissPopupsEnabled) {
                        OutlinedTextField(
                            value = settings.popupKeywords,
                            onValueChange = onPopupKeywordsChange,
                            label = { Text("Popup Trigger Keywords (comma separated)") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_popup_keywords")
                        )
                    }

                    SettingToggleRow(
                        title = "Guest Account Sign-Up",
                        subtitle = "Clicks Sign In / Sign Up and selects Guest login",
                        checked = settings.guestSignUpEnabled,
                        onCheckedChange = onToggleGuestSignUp,
                        testTag = "toggle_guest_signup"
                    )

                    SettingToggleRow(
                        title = "Smart Ad Timer & Multi-Skip",
                        subtitle = "Waits compulsory ad countdown, then skips up to ${settings.maxAdSkipClicks}×",
                        checked = settings.smartAdSkipEnabled,
                        onCheckedChange = onToggleSmartAdSkip,
                        testTag = "toggle_smart_ad_skip"
                    )

                    if (settings.smartAdSkipEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Minimum Fallback Ad Wait: ${settings.minAdWaitSeconds}s",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Slider(
                                value = settings.minAdWaitSeconds.toFloat(),
                                onValueChange = { onAdWaitSecondsChange(it.roundToInt()) },
                                valueRange = 3f..30f
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Max Skip / Close Clicks", style = MaterialTheme.typography.bodyMedium)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    FilledTonalIconButton(
                                        onClick = { onMaxAdSkipClicksChange(settings.maxAdSkipClicks - 1) },
                                        enabled = settings.maxAdSkipClicks > 1
                                    ) {
                                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease skip clicks")
                                    }
                                    Text(
                                        text = "${settings.maxAdSkipClicks}×",
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp)
                                    )
                                    FilledTonalIconButton(
                                        onClick = { onMaxAdSkipClicksChange(settings.maxAdSkipClicks + 1) },
                                        enabled = settings.maxAdSkipClicks < 5
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Increase skip clicks")
                                    }
                                }
                            }
                        }
                    }

                    SettingToggleRow(
                        title = "7-Day Gift Claim & OK",
                        subtitle = "Clicks Claim and taps OK on reward dialog",
                        checked = settings.dailyBonusClaimEnabled,
                        onCheckedChange = onToggleDailyBonusClaim,
                        testTag = "toggle_daily_bonus_claim"
                    )

                    SettingToggleRow(
                        title = "Refresh Amount After Claim",
                        subtitle = "Taps refresh icon next to ₹ balance to verify credit",
                        checked = settings.autoRefreshBalanceEnabled,
                        onCheckedChange = onToggleAutoRefreshBalance,
                        testTag = "toggle_auto_refresh_balance"
                    )

                    SettingToggleRow(
                        title = "Auto Exit App (Back → Quit OK)",
                        subtitle = "Exits cloned app via Back + Quit OK before next clone",
                        checked = settings.autoExitAppAfterClaim,
                        onCheckedChange = onToggleAutoExitAfterClaim,
                        testTag = "toggle_auto_exit_after_claim"
                    )

                    SettingToggleRow(
                        title = "Floating On-Screen Controller",
                        subtitle = "Draggable Play/Pause/Stop pill over other apps",
                        checked = settings.showFloatingController,
                        onCheckedChange = onToggleFloatingController,
                        testTag = "toggle_floating_controller"
                    )

                    SettingToggleRow(
                        title = "Show Tap Location Marker",
                        subtitle = "Displays a glowing mark on screen wherever TapFlow clicks",
                        checked = settings.showTapIndicator,
                        onCheckedChange = onToggleTapIndicator,
                        testTag = "toggle_tap_indicator"
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Turbo Speed (Step Delay): ${settings.stepDelayMs}ms",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Slider(
                            value = settings.stepDelayMs.toFloat(),
                            onValueChange = { onStepDelayChange(it.roundToInt().toLong()) },
                            valueRange = 80f..2000f
                        )
                    }
                }
            }
        }

        // Card 4: Fallback Tap Calibration
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "4. Screen Coordinate Calibration",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Pre-calibrated from your screenshots. Tap Calibrate if a game renders custom canvas buttons without text nodes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    CalibrationRow(
                        label = "Popup Close (X)",
                        x = settings.popupCloseX,
                        y = settings.popupCloseY,
                        enabled = isServiceConnected,
                        onCalibrate = { onCalibrateTarget(CalibrationTarget.POPUP_CLOSE) }
                    )
                    CalibrationRow(
                        label = "Sign In / Sign Up",
                        x = settings.signInButtonX,
                        y = settings.signInButtonY,
                        enabled = isServiceConnected,
                        onCalibrate = { onCalibrateTarget(CalibrationTarget.SIGN_IN_BUTTON) }
                    )
                    CalibrationRow(
                        label = "Guest Sign-Up Button",
                        x = settings.guestOptionX,
                        y = settings.guestOptionY,
                        enabled = isServiceConnected,
                        onCalibrate = { onCalibrateTarget(CalibrationTarget.GUEST_OPTION) }
                    )
                    CalibrationRow(
                        label = "7-Day Gift Claim Button",
                        x = settings.claimButtonX,
                        y = settings.claimButtonY,
                        enabled = isServiceConnected,
                        onCalibrate = { onCalibrateTarget(CalibrationTarget.CLAIM_BUTTON) }
                    )
                    CalibrationRow(
                        label = "Claim OK Dialog",
                        x = settings.claimOkX,
                        y = settings.claimOkY,
                        enabled = isServiceConnected,
                        onCalibrate = { onCalibrateTarget(CalibrationTarget.CLAIM_OK) }
                    )
                    CalibrationRow(
                        label = "Amount Refresh Icon",
                        x = settings.refreshBalanceX,
                        y = settings.refreshBalanceY,
                        enabled = isServiceConnected,
                        onCalibrate = { onCalibrateTarget(CalibrationTarget.REFRESH_BALANCE) }
                    )
                    CalibrationRow(
                        label = "Quit App OK Button",
                        x = settings.quitOkX,
                        y = settings.quitOkY,
                        enabled = isServiceConnected,
                        onCalibrate = { onCalibrateTarget(CalibrationTarget.QUIT_OK) }
                    )
                    CalibrationRow(
                        label = "Ad Skip / Close (Top Right)",
                        x = settings.adSkipTopRightX,
                        y = settings.adSkipTopRightY,
                        enabled = isServiceConnected,
                        onCalibrate = { onCalibrateTarget(CalibrationTarget.AD_SKIP_TOP_RIGHT) }
                    )
                }
            }
        }
    }

    // Installed Apps Picker Bottom Sheet
    pickerMode?.let { mode ->
        ModalBottomSheet(onDismissRequest = { pickerMode = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (mode == AppPickerMode.LAUNCH_APP) "Select App to Open First" else "Select App to Clone",
                    style = MaterialTheme.typography.titleLarge
                )
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    label = { Text("Search installed apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val filtered = installedApps.filter {
                    searchQuery.isBlank() ||
                        it.appName.contains(searchQuery, ignoreCase = true) ||
                        it.packageName.contains(searchQuery, ignoreCase = true)
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (mode == AppPickerMode.LAUNCH_APP) {
                                        onSelectLaunchApp(app)
                                    } else {
                                        onSelectTargetCloneApp(app)
                                    }
                                    pickerMode = null
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(app.appName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun CalibrationRow(
    label: String,
    x: Float,
    y: Float,
    enabled: Boolean,
    onCalibrate: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = "Position: ${(x * 100).roundToInt()}%, ${(y * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        OutlinedButton(
            onClick = onCalibrate,
            enabled = enabled
        ) {
            Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Calibrate")
        }
    }
}
