package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.BonusClaimStatus
import com.example.data.local.CloneBonusRecord
import com.example.data.model.AutomationSettings
import com.example.data.repository.AutomationRepository

@Composable
fun SevenDayTrackerScreen(
    settings: AutomationSettings,
    bonusRecords: List<CloneBonusRecord>,
    onSelectActiveDay: (Int) -> Unit,
    onToggleManualVerification: (day: Int, cloneIndex: Int, verified: Boolean) -> Unit,
    onResetTracker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalVerified = bonusRecords.count { it.status == BonusClaimStatus.CLAIMED_VERIFIED }
    val totalSlots = 7 * settings.cloneCount

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CardGiftcard,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "7 Day Gifts & Verification",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = "$totalVerified / $totalSlots clone bonuses verified",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onResetTracker,
                            modifier = Modifier.testTag("reset_seven_day_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }

                    Text(
                        text = "Active Day for Next Run:",
                        style = MaterialTheme.typography.labelLarge
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items((1..7).toList()) { day ->
                            FilterChip(
                                selected = settings.activeDay == day,
                                onClick = { onSelectActiveDay(day) },
                                label = {
                                    Text("DAY $day (${AutomationRepository.expectedRewardHint(day)})")
                                },
                                modifier = Modifier.testTag("day_chip_$day")
                            )
                        }
                    }
                }
            }
        }

        items((1..7).toList()) { day ->
            val dayRecords = (1..settings.cloneCount).map { cloneIdx ->
                bonusRecords.firstOrNull { it.dayNumber == day && it.cloneIndex == cloneIdx }
                    ?: CloneBonusRecord(
                        dayNumber = day,
                        cloneIndex = cloneIdx,
                        targetAppName = settings.targetCloneAppName,
                        rewardText = AutomationRepository.expectedRewardHint(day)
                    )
            }
            val isActiveDay = settings.activeDay == day

            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = if (isActiveDay) {
                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary)
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "DAY $day • ${AutomationRepository.expectedRewardHint(day)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (day == 7 || isActiveDay) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        if (isActiveDay) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "ACTIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(dayRecords, key = { "${day}_${it.cloneIndex}" }) { record ->
                            val isVerified = record.status == BonusClaimStatus.CLAIMED_VERIFIED
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (isVerified) {
                                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                },
                                modifier = Modifier
                                    .width(128.dp)
                                    .clickable {
                                        onToggleManualVerification(day, record.cloneIndex, !isVerified)
                                    }
                                    .testTag("day_${day}_clone_${record.cloneIndex}")
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isVerified) Icons.Rounded.Verified else Icons.Rounded.HourglassTop,
                                            contentDescription = null,
                                            tint = if (isVerified) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Clone ${record.cloneIndex}",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = when (record.status) {
                                            BonusClaimStatus.CLAIMED_VERIFIED -> "Verified Added"
                                            BonusClaimStatus.CLAIMED_UNVERIFIED -> "Claimed (Check)"
                                            BonusClaimStatus.FAILED -> "Retry Needed"
                                            else -> "Pending"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isVerified) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (record.postBalance.isNotBlank()) {
                                        Text(
                                            text = if (record.preBalance.isNotBlank() && record.preBalance != record.postBalance) {
                                                "${record.preBalance} → ${record.postBalance}"
                                            } else {
                                                record.postBalance
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
