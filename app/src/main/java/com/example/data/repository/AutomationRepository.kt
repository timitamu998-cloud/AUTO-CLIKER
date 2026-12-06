package com.example.data.repository

import android.content.Context
import android.content.Intent
import com.example.data.local.ManualStepEntity
import com.example.data.local.ManualStepType
import com.example.data.local.TapFlowDao
import com.example.data.model.AppLaunchCandidate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class AutomationRepository(
    private val context: Context,
    private val dao: TapFlowDao
) {
    val manualStepsFlow: Flow<List<ManualStepEntity>> = dao.observeAllSteps()

    suspend fun ensureDefaultsSeeded(targetAppName: String) {
        val existing = dao.observeAllSteps().first()
        if (existing.isEmpty()) {
            dao.insertSteps(defaultManualSteps(targetAppName.ifBlank { "WIN379" }))
        }
    }

    suspend fun getEnabledStepsOnce(): List<ManualStepEntity> = dao.getEnabledStepsOnce()

    suspend fun getAllStepsOnce(): List<ManualStepEntity> = dao.getAllStepsOnce()

    suspend fun addStep(
        title: String,
        actionType: String,
        xNorm: Float,
        yNorm: Float,
        inputText: String,
        delayBeforeMs: Long
    ): Int {
        val existing = dao.getAllStepsOnce()
        val nextOrder = (existing.maxOfOrNull { it.stepOrder } ?: 0) + 1
        val newId = dao.insertStep(
            ManualStepEntity(
                stepOrder = nextOrder,
                title = title.ifBlank { "Step $nextOrder" },
                actionType = actionType,
                xNorm = xNorm.coerceIn(0.02f, 0.98f),
                yNorm = yNorm.coerceIn(0.02f, 0.98f),
                inputText = inputText,
                delayBeforeMs = delayBeforeMs.coerceIn(50L, 15000L),
                isEnabled = true
            )
        )
        return newId.toInt()
    }

    suspend fun updateStep(step: ManualStepEntity) {
        dao.updateStep(
            step.copy(
                xNorm = step.xNorm.coerceIn(0.02f, 0.98f),
                yNorm = step.yNorm.coerceIn(0.02f, 0.98f),
                delayBeforeMs = step.delayBeforeMs.coerceIn(50L, 15000L)
            )
        )
    }

    suspend fun updateStepCoordinates(stepId: Int, xNorm: Float, yNorm: Float) {
        val existing = dao.getStepById(stepId) ?: return
        dao.updateStep(
            existing.copy(
                xNorm = xNorm.coerceIn(0.02f, 0.98f),
                yNorm = yNorm.coerceIn(0.02f, 0.98f)
            )
        )
    }

    suspend fun toggleStepEnabled(step: ManualStepEntity) {
        dao.updateStep(step.copy(isEnabled = !step.isEnabled))
    }

    suspend fun moveStep(stepId: Int, moveUp: Boolean) {
        val ordered = dao.getAllStepsOnce().toMutableList()
        val index = ordered.indexOfFirst { it.id == stepId }
        if (index == -1) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in ordered.indices) return

        val item = ordered.removeAt(index)
        ordered.add(targetIndex, item)
        val reindexed = ordered.mapIndexed { idx, step ->
            step.copy(stepOrder = idx + 1)
        }
        dao.updateSteps(reindexed)
    }

    suspend fun deleteStep(stepId: Int) {
        dao.deleteStepById(stepId)
        val remaining = dao.getAllStepsOnce().mapIndexed { idx, step ->
            step.copy(stepOrder = idx + 1)
        }
        if (remaining.isNotEmpty()) {
            dao.updateSteps(remaining)
        }
    }

    suspend fun resetToDefaultSteps(targetAppName: String) {
        dao.clearAllSteps()
        dao.insertSteps(defaultManualSteps(targetAppName.ifBlank { "WIN379" }))
    }

    fun getInstalledLaunchableApps(): List<AppLaunchCandidate> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(mainIntent, 0)
        return resolveInfos
            .mapNotNull { info ->
                val label = info.loadLabel(pm)?.toString()?.trim() ?: return@mapNotNull null
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                AppLaunchCandidate(appName = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.appName.lowercase() }
    }

    fun resolveAppPackageByName(queryName: String, packageHint: String): AppLaunchCandidate? {
        val apps = getInstalledLaunchableApps()
        if (packageHint.isNotBlank()) {
            apps.firstOrNull { it.packageName == packageHint }?.let { return it }
        }
        val normalized = queryName.trim().lowercase()
        if (normalized.isEmpty()) return null

        val synonyms = when (normalized) {
            "गैलरी", "gallery" -> listOf("gallery", "photos", "album", "media")
            "clone master", "क्लोन मास्टर" -> listOf("clone master", "clonemaster", "parallel")
            else -> listOf(normalized)
        }

        apps.firstOrNull { app ->
            synonyms.any { syn -> app.appName.equals(syn, ignoreCase = true) }
        }?.let { return it }

        apps.firstOrNull { app ->
            synonyms.any { syn ->
                app.appName.contains(syn, ignoreCase = true) ||
                    app.packageName.contains(syn.replace(" ", ""), ignoreCase = true)
            }
        }?.let { return it }

        return null
    }

    companion object {
        fun defaultManualSteps(targetAppName: String = "WIN379"): List<ManualStepEntity> = listOf(
            ManualStepEntity(
                stepOrder = 1,
                title = "Tap + Button (Create Clone)",
                actionType = ManualStepType.TAP,
                xNorm = 0.833f,
                yNorm = 0.870f,
                delayBeforeMs = 400L
            ),
            ManualStepEntity(
                stepOrder = 2,
                title = "Tap Search Icon",
                actionType = ManualStepType.TAP,
                xNorm = 0.820f,
                yNorm = 0.080f,
                delayBeforeMs = 450L
            ),
            ManualStepEntity(
                stepOrder = 3,
                title = "Paste App Name to Clone",
                actionType = ManualStepType.TAP_AND_TEXT,
                xNorm = 0.450f,
                yNorm = 0.080f,
                inputText = targetAppName,
                delayBeforeMs = 350L
            ),
            ManualStepEntity(
                stepOrder = 4,
                title = "Tap App Row to Clone",
                actionType = ManualStepType.TAP,
                xNorm = 0.350f,
                yNorm = 0.280f,
                delayBeforeMs = 900L
            ),
            ManualStepEntity(
                stepOrder = 5,
                title = "Open Last Created Clone",
                actionType = ManualStepType.OPEN_LAST_CLONE,
                xNorm = 0.320f,
                yNorm = 0.820f,
                delayBeforeMs = 900L
            )
        )
    }
}
