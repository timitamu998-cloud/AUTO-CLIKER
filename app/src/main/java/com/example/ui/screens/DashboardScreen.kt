package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdsClick
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BonusClaimStatus
import com.example.data.local.CloneBonusRecord
import com.example.data.model.AutomationSettings
import com.example.data.model.EnginePhase
import com.example.data.model.EngineRuntimeState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    settings: AutomationSettings,
    runtimeState: EngineRuntimeState,
    isAccessibilityEnabledInSystem: Boolean,
    bonusRecords: List<CloneBonusRecord>,
    onEnableAccessibility: () -> Unit,
    onStartAutomation: () -> Unit,
    onPauseOrResume: () -> Unit,
    onStopAutomation: () -> Unit,
    onTestLaunchApp: () -> Unit,
    onClearLogs: () -> Unit,
    onNavigateToSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val engineReady = runtimeState.isServiceConnected || isAccessibilityEnabledInSystem
    val verifiedTodayCount = bonusRecords.count {
        it.dayNumber == settings.activeDay && it.status == BonusClaimStatus.CLAIMED_VERIFIED
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Automation Status Card
        item {
            HeroControlCard(
                settings = settings,
                runtimeState = runtimeState,
                engineReady = engineReady,
                verifiedTodayCount = verifiedTodayCount,
                onEnableAccessibility = onEnableAccessibility,
                onStartAutomation = onStartAutomation,
                onPauseOrResume = onPauseOrResume,
                onStopAutomation = onStopAutomation,
                onTestLaunchApp = onTestLaunchApp
            )
        }

        // Quick Active Targets Summary
        item {
            ActiveTargetSummaryRow(
                settings = settings,
                onNavigateToSetup = onNavigateToSetup
            )
        }

        // Intelligent Pipeline Steps
        item {
            WorkflowPipelineCard(
                settings = settings,
                runtimeState = runtimeState
            )
        }

        // Live Diagnostic Logs
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Execution Log",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (runtimeState.recentLogs.isNotEmpty()) {
                    IconButton(
                        onClick = onClearLogs,
                        modifier = Modifier.testTag("clear_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear logs",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (runtimeState.recentLogs.isEmpty()) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No activity recorded yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Enable Accessibility Service and tap Start Automation or use the floating pill over any app.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(runtimeState.recentLogs, key = { it.id }) { log ->
                val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                val timeStr = formatter.format(Date(log.timestampMs))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (log.isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = if (log.isSuccess) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = log.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$timeStr • ${log.phase.name}",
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

@Composable
private fun HeroControlCard(
    settings: AutomationSettings,
    runtimeState: EngineRuntimeState,
    engineReady: Boolean,
    verifiedTodayCount: Int,
    onEnableAccessibility: () -> Unit,
    onStartAutomation: () -> Unit,
    onPauseOrResume: () -> Unit,
    onStopAutomation: () -> Unit,
    onTestLaunchApp: () -> Unit
) {
    val pulseTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_automation_hero_1796548334343),
                    contentDescription = "TapFlow Automation Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.2f),
                                    MaterialTheme.colorScheme.surface
                                )
                            )
                        )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (engineReady) {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f)
                        } else {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f)
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .alpha(if (runtimeState.isRunning) pulseAlpha else 1f)
                                    .background(
                                        if (engineReady) MaterialTheme.colorScheme.tertiary
                                        else MaterialTheme.colorScheme.error
                                    )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    runtimeState.isRunning -> "Running • Clone ${runtimeState.currentCloneIndex}/${runtimeState.totalClones}"
                                    engineReady -> "Accessibility Active"
                                    else -> "Permission Needed"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (engineReady) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                }
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
                    ) {
                        Text(
                            text = "Day ${settings.activeDay}/7 • $verifiedTodayCount/${settings.cloneCount} Verified",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "Intelligent Auto Clicker",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = runtimeState.statusDetail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedVisibility(visible = runtimeState.adCountdownRemainingSec > 0) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Compulsory Ad Timer: waiting ${runtimeState.adCountdownRemainingSec}s before auto-skip",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (!engineReady) {
                    Button(
                        onClick = onEnableAccessibility,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("enable_accessibility_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Enable Accessibility Service", style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!runtimeState.isRunning) {
                            Button(
                                onClick = onStartAutomation,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("start_automation_button")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Start Auto Run")
                            }
                            FilledTonalButton(
                                onClick = onTestLaunchApp,
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("test_open_app_button")
                            ) {
                                Icon(Icons.Rounded.Launch, contentDescription = "Test open app")
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Test Open")
                            }
                        } else {
                            FilledTonalButton(
                                onClick = onPauseOrResume,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("pause_resume_button")
                            ) {
                                Icon(
                                    imageVector = if (runtimeState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (runtimeState.isPaused) "Resume" else "Pause")
                            }
                            OutlinedButton(
                                onClick = onStopAutomation,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("stop_automation_button"),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                )
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Stop")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveTargetSummaryRow(
    settings: AutomationSettings,
    onNavigateToSetup: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            onClick = onNavigateToSetup,
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier
                .weight(1f)
                .testTag("summary_launch_app_card")
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "OPEN APP",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (settings.customLaunchAppEnabled) settings.launchAppName else "Clone Master",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (settings.customLaunchAppEnabled) "Custom toggle ON" else "Default",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Surface(
            onClick = onNavigateToSetup,
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier
                .weight(1f)
                .testTag("summary_clone_target_card")
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "CLONE TARGET",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${settings.targetCloneAppName} ×${settings.cloneCount}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (settings.clonesAlreadyCreated) "Clones Ready (Daily Mode)" else "1-Time Clone Pending",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WorkflowPipelineCard(
    settings: AutomationSettings,
    runtimeState: EngineRuntimeState
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Intelligent Flow Sequence",
                style = MaterialTheme.typography.titleMedium
            )

            PipelineStepRow(
                icon = Icons.Rounded.Launch,
                title = "1. Open '${settings.launchAppName}'",
                subtitle = "Matches installed label or home screen icon",
                enabled = true,
                active = runtimeState.phase == EnginePhase.LAUNCHING_APP
            )
            PipelineStepRow(
                icon = Icons.Rounded.ContentCopy,
                title = "2. One-Time Clone '${settings.targetCloneAppName}' (×${settings.cloneCount})",
                subtitle = if (settings.clonesAlreadyCreated) "Already cloned — opening clones directly" else "Runs once inside Clone Master",
                enabled = settings.oneTimeCloneSetupEnabled,
                active = runtimeState.phase == EnginePhase.CLONING_SETUP || runtimeState.phase == EnginePhase.OPENING_CLONE
            )
            PipelineStepRow(
                icon = Icons.Rounded.Close,
                title = "3. Auto-Dismiss Unwanted Popups",
                subtitle = "Closes First Deposit / Cashback banners via X",
                enabled = settings.dismissPopupsEnabled,
                active = runtimeState.phase == EnginePhase.DISMISSING_POPUP
            )
            PipelineStepRow(
                icon = Icons.Rounded.PersonAdd,
                title = "4. Guest Account Sign-Up",
                subtitle = "Clicks Sign In / Sign Up → Guest",
                enabled = settings.guestSignUpEnabled,
                active = runtimeState.phase == EnginePhase.GUEST_SIGNUP
            )
            PipelineStepRow(
                icon = Icons.Rounded.AdsClick,
                title = "5. Compulsory Ad Wait & Multi-Skip",
                subtitle = "Waits timer (${settings.minAdWaitSeconds}s min) & clicks up to ${settings.maxAdSkipClicks}×",
                enabled = settings.smartAdSkipEnabled,
                active = runtimeState.phase == EnginePhase.WATCHING_AD || runtimeState.phase == EnginePhase.SKIPPING_AD
            )
            PipelineStepRow(
                icon = Icons.Rounded.CardGiftcard,
                title = "6. Claim 7-Day Gift & Verify Balance",
                subtitle = "Claims Day ${settings.activeDay} reward & logs ₹ verification",
                enabled = settings.dailyBonusClaimEnabled,
                active = runtimeState.phase == EnginePhase.CLAIMING_BONUS || runtimeState.phase == EnginePhase.VERIFYING_BONUS
            )
        }
    }
}

@Composable
private fun PipelineStepRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    active: Boolean
) {
    val bgColor = if (active) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    }
    val borderColor = if (active) MaterialTheme.colorScheme.primary else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(bgColor)
            .border(1.dp, borderColor, MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                active -> MaterialTheme.colorScheme.primary
                enabled -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            },
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = if (enabled) "ON" else "OFF",
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
