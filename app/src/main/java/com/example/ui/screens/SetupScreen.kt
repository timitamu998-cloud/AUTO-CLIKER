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
    onTargetCloneAppNameChange: (String) -> Unit,
    onSelectTargetCloneApp: (AppLaunchCandidate) -> Unit,
    onRepeatCountChange: (Int) -> Unit,
    onToggleContinuousLoop: (Boolean) -> Unit,
    onToggleSmartAdSkip: (Boolean) -> Unit,
    onToggleFloatingController: (Boolean) -> Unit,
    onToggleTapIndicator: (Boolean) -> Unit,
    onAdWaitSecondsChange: (Int) -> Unit,
    onMaxAdSkipClicksChange: (Int) -> Unit,
    onStepDelayChange: (Long) -> Unit,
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
        // Card 1: App to Open First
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
                                text = "1. Open App Before Steps",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "When ON, opens this app first (e.g. Clone Master). Turn OFF to start directly on your current screen.",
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
                                .height(48.dp)
                                .testTag("pick_launch_app_button")
                        ) {
                            Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick App")
                        }
                        Button(
                            onClick = onTestLaunchApp,
                            enabled = isServiceConnected,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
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

        // Card 2: Last Clone Target & Repeat Loop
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
                        text = "2. Last Clone Target & Repeat",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Used by 'Open Last Clone' steps to detect and tap the newest/last created clone card.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = settings.targetCloneAppName,
                        onValueChange = onTargetCloneAppNameChange,
                        label = { Text("Cloned App Name") },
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("pick_clone_target_button")
                    ) {
                        Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Cloned App from Device")
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Repeat Workflow Count", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text("How many times to repeat all enabled steps", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalIconButton(
                                onClick = { onRepeatCountChange(settings.repeatCount - 1) },
                                enabled = settings.repeatCount > 1 && !settings.continuousLoop,
                                modifier = Modifier.testTag("decrease_repeat_count")
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease repeat count")
                            }
                            Text(
                                text = "${settings.repeatCount}×",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            )
                            FilledTonalIconButton(
                                onClick = { onRepeatCountChange(settings.repeatCount + 1) },
                                enabled = settings.repeatCount < 100 && !settings.continuousLoop,
                                modifier = Modifier.testTag("increase_repeat_count")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase repeat count")
                            }
                        }
                    }

                    SettingToggleRow(
                        title = "Continuous Infinite Loop",
                        subtitle = "Keeps repeating your manual steps until you press Stop",
                        checked = settings.continuousLoop,
                        onCheckedChange = onToggleContinuousLoop,
                        testTag = "toggle_continuous_clone_loop"
                    )
                }
            }
        }

        // Card 3: Ad Analyzing System & Visual Markers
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
                        text = "3. Ad Analyzer & Visual Controls",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    SettingToggleRow(
                        title = "Ad Analyzing System (Anytime Skip)",
                        subtitle = "Automatically detects ads between any steps, waits timer & skips up to ${settings.maxAdSkipClicks}×",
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
                        title = "Show Tap Location Marker",
                        subtitle = "Displays a glowing mark on screen wherever TapFlow clicks",
                        checked = settings.showTapIndicator,
                        onCheckedChange = onToggleTapIndicator,
                        testTag = "toggle_tap_indicator"
                    )

                    SettingToggleRow(
                        title = "Floating On-Screen Controller",
                        subtitle = "Draggable Play/Pause/Stop pill over other apps",
                        checked = settings.showFloatingController,
                        onCheckedChange = onToggleFloatingController,
                        testTag = "toggle_floating_controller"
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Minimum Pace Delay: ${settings.stepDelayMs}ms",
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
    }

    pickerMode?.let { mode ->
        ModalBottomSheet(onDismissRequest = { pickerMode = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (mode == AppPickerMode.LAUNCH_APP) "Select App to Open First" else "Select Cloned App Name",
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
