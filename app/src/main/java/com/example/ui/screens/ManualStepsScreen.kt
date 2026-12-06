package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ManualStepEntity
import com.example.data.local.ManualStepType
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ManualStepsScreen(
    steps: List<ManualStepEntity>,
    isServiceConnected: Boolean,
    onAddStep: (title: String, actionType: String, xNorm: Float, yNorm: Float, inputText: String, delayBeforeMs: Long) -> Unit,
    onUpdateStep: (ManualStepEntity) -> Unit,
    onToggleStep: (ManualStepEntity) -> Unit,
    onMoveStep: (stepId: Int, moveUp: Boolean) -> Unit,
    onDeleteStep: (stepId: Int) -> Unit,
    onPickLocationOnScreen: (ManualStepEntity) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSheet by remember { mutableStateOf(false) }
    var editingStep by remember { mutableStateOf<ManualStepEntity?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                        text = "Step-by-Step Manual Workflow",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Set your own click spots, text paste inputs, and Last Clone opener in exact order. Ads appearing between any steps are automatically analyzed & skipped.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                editingStep = null
                                showSheet = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("add_manual_step_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Step")
                        }
                        OutlinedButton(
                            onClick = onResetDefaults,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("reset_default_steps_button")
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("PDF Steps")
                        }
                    }
                }
            }
        }

        if (steps.isEmpty()) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TouchApp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                        Text("No steps added yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Tap Add Step to set a click spot, paste text, or open the last created clone.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            itemsIndexed(steps, key = { _, step -> step.id }) { index, step ->
                ManualStepCard(
                    stepNumber = index + 1,
                    step = step,
                    canMoveUp = index > 0,
                    canMoveDown = index < steps.lastIndex,
                    isServiceConnected = isServiceConnected,
                    onToggle = { onToggleStep(step) },
                    onPickLocation = { onPickLocationOnScreen(step) },
                    onEdit = {
                        editingStep = step
                        showSheet = true
                    },
                    onMoveUp = { onMoveStep(step.id, true) },
                    onMoveDown = { onMoveStep(step.id, false) },
                    onDelete = { onDeleteStep(step.id) }
                )
            }
        }
    }

    if (showSheet) {
        StepEditorSheet(
            initialStep = editingStep,
            onDismiss = { showSheet = false },
            onSave = { title, actionType, xNorm, yNorm, inputText, delayBeforeMs ->
                val existing = editingStep
                if (existing == null) {
                    onAddStep(title, actionType, xNorm, yNorm, inputText, delayBeforeMs)
                } else {
                    onUpdateStep(
                        existing.copy(
                            title = title,
                            actionType = actionType,
                            xNorm = xNorm,
                            yNorm = yNorm,
                            inputText = inputText,
                            delayBeforeMs = delayBeforeMs
                        )
                    )
                }
                showSheet = false
            }
        )
    }
}

@Composable
private fun ManualStepCard(
    stepNumber: Int,
    step: ManualStepEntity,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isServiceConnected: Boolean,
    onToggle: () -> Unit,
    onPickLocation: () -> Unit,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    val typeLabel = when (step.actionType) {
        ManualStepType.TAP_AND_TEXT -> "Tap & Paste Text"
        ManualStepType.OPEN_LAST_CLONE -> "Open Last Clone"
        ManualStepType.BACK -> "Press Back"
        else -> "Tap Spot"
    }
    val typeIcon = when (step.actionType) {
        ManualStepType.TAP_AND_TEXT -> Icons.Rounded.TextFields
        ManualStepType.OPEN_LAST_CLONE -> Icons.Rounded.Widgets
        ManualStepType.BACK -> Icons.Rounded.ArrowBack
        else -> Icons.Rounded.TouchApp
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (step.isEnabled) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("manual_step_card_${step.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "#$stepNumber",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = step.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = typeIcon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "$typeLabel • Wait ${step.delayBeforeMs}ms",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Switch(
                    checked = step.isEnabled,
                    onCheckedChange = { onToggle() },
                    modifier = Modifier.testTag("toggle_step_${step.id}")
                )
            }

            if (step.actionType == ManualStepType.TAP || step.actionType == ManualStepType.TAP_AND_TEXT) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Click Location: X ${(step.xNorm * 100).roundToInt()}% , Y ${(step.yNorm * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (step.actionType == ManualStepType.TAP_AND_TEXT) {
                            Text(
                                text = "Paste Text: \"${step.inputText}\"",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            } else if (step.actionType == ManualStepType.OPEN_LAST_CLONE) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Auto-finds & opens the last created clone card (fallback ${(step.xNorm * 100).roundToInt()}%, ${(step.yNorm * 100).roundToInt()}%)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (step.actionType != ManualStepType.BACK) {
                        FilledTonalButton(
                            onClick = onPickLocation,
                            enabled = isServiceConnected,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("pick_location_step_${step.id}")
                        ) {
                            Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick Spot")
                        }
                    }
                    OutlinedButton(
                        onClick = onEdit,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("edit_step_${step.id}")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit")
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move step up")
                    }
                    IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move step down")
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_step_${step.id}")
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete step",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun StepEditorSheet(
    initialStep: ManualStepEntity?,
    onDismiss: () -> Unit,
    onSave: (title: String, actionType: String, xNorm: Float, yNorm: Float, inputText: String, delayBeforeMs: Long) -> Unit
) {
    var title by remember(initialStep) { mutableStateOf(initialStep?.title ?: "") }
    var actionType by remember(initialStep) { mutableStateOf(initialStep?.actionType ?: ManualStepType.TAP) }
    var xPercentText by remember(initialStep) {
        mutableStateOf(((initialStep?.xNorm ?: 0.50f) * 100f).roundToInt().toString())
    }
    var yPercentText by remember(initialStep) {
        mutableStateOf(((initialStep?.yNorm ?: 0.50f) * 100f).roundToInt().toString())
    }
    var inputText by remember(initialStep) { mutableStateOf(initialStep?.inputText ?: "") }
    var delayText by remember(initialStep) { mutableStateOf((initialStep?.delayBeforeMs ?: 350L).toString()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (initialStep == null) "Add Workflow Step" else "Edit Workflow Step",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Text("Step Action Type", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    ManualStepType.TAP to "Tap Spot",
                    ManualStepType.TAP_AND_TEXT to "Tap & Paste Text",
                    ManualStepType.OPEN_LAST_CLONE to "Open Last Clone",
                    ManualStepType.BACK to "Press Back"
                ).forEach { (type, label) ->
                    FilterChip(
                        selected = actionType == type,
                        onClick = { actionType = type },
                        label = { Text(label) }
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Step Name") },
                placeholder = {
                    Text(
                        when (actionType) {
                            ManualStepType.TAP_AND_TEXT -> "e.g. Paste Phone or App Name"
                            ManualStepType.OPEN_LAST_CLONE -> "e.g. Open Last Created Clone"
                            ManualStepType.BACK -> "e.g. Press Back to Exit"
                            else -> "e.g. Click Guest Button"
                        }
                    )
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_step_title")
            )

            if (actionType == ManualStepType.TAP_AND_TEXT) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("Text to Paste at This Step") },
                    placeholder = { Text("Type text or number to paste") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_step_input_text")
                )
            }

            if (actionType != ManualStepType.BACK) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = xPercentText,
                        onValueChange = { xPercentText = it.filter { ch -> ch.isDigit() }.take(3) },
                        label = { Text("X Position (%)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = yPercentText,
                        onValueChange = { yPercentText = it.filter { ch -> ch.isDigit() }.take(3) },
                        label = { Text("Y Position (%)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            OutlinedTextField(
                value = delayText,
                onValueChange = { delayText = it.filter { ch -> ch.isDigit() }.take(5) },
                label = { Text("Wait Before Step (ms)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(150L, 350L, 600L, 1000L, 1500L).forEach { presetMs ->
                    AssistChip(
                        onClick = { delayText = presetMs.toString() },
                        label = { Text("${presetMs}ms") }
                    )
                }
            }

            Button(
                onClick = {
                    val xVal = (xPercentText.toIntOrNull() ?: 50).coerceIn(2, 98) / 100f
                    val yVal = (yPercentText.toIntOrNull() ?: 50).coerceIn(2, 98) / 100f
                    val waitMs = (delayText.toLongOrNull() ?: 350L).coerceIn(50L, 15000L)
                    val resolvedTitle = title.ifBlank {
                        when (actionType) {
                            ManualStepType.TAP_AND_TEXT -> "Paste '${inputText.take(16)}'"
                            ManualStepType.OPEN_LAST_CLONE -> "Open Last Clone"
                            ManualStepType.BACK -> "Press Back"
                            else -> "Tap (${(xVal * 100).roundToInt()}%, ${(yVal * 100).roundToInt()}%)"
                        }
                    }
                    onSave(resolvedTitle, actionType, xVal, yVal, inputText, waitMs)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_step_button")
            ) {
                Text("Save Step")
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
