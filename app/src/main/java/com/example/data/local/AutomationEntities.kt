package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

object ManualStepType {
    const val TAP = "TAP"
    const val TAP_AND_TEXT = "TAP_AND_TEXT"
    const val OPEN_LAST_CLONE = "OPEN_LAST_CLONE"
    const val BACK = "BACK"
}

@Entity(tableName = "manual_workflow_steps")
data class ManualStepEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val stepOrder: Int,
    val title: String,
    val actionType: String = ManualStepType.TAP,
    val xNorm: Float = 0.50f,
    val yNorm: Float = 0.50f,
    val inputText: String = "",
    val delayBeforeMs: Long = 350L,
    val isEnabled: Boolean = true
)
