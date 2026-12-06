package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TapFlowDao {
    @Query("SELECT * FROM manual_workflow_steps ORDER BY stepOrder ASC, id ASC")
    fun observeAllSteps(): Flow<List<ManualStepEntity>>

    @Query("SELECT * FROM manual_workflow_steps ORDER BY stepOrder ASC, id ASC")
    suspend fun getAllStepsOnce(): List<ManualStepEntity>

    @Query("SELECT * FROM manual_workflow_steps WHERE isEnabled = 1 ORDER BY stepOrder ASC, id ASC")
    suspend fun getEnabledStepsOnce(): List<ManualStepEntity>

    @Query("SELECT * FROM manual_workflow_steps WHERE id = :stepId LIMIT 1")
    suspend fun getStepById(stepId: Int): ManualStepEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStep(step: ManualStepEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSteps(steps: List<ManualStepEntity>)

    @Update
    suspend fun updateStep(step: ManualStepEntity)

    @Update
    suspend fun updateSteps(steps: List<ManualStepEntity>)

    @Query("DELETE FROM manual_workflow_steps WHERE id = :stepId")
    suspend fun deleteStepById(stepId: Int)

    @Query("DELETE FROM manual_workflow_steps")
    suspend fun clearAllSteps()
}
