package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TapFlowDao {
    @Query("SELECT * FROM clone_bonus_records ORDER BY dayNumber ASC, cloneIndex ASC")
    fun observeAllBonusRecords(): Flow<List<CloneBonusRecord>>

    @Query("SELECT * FROM clone_bonus_records WHERE dayNumber = :day AND cloneIndex = :cloneIndex LIMIT 1")
    suspend fun getBonusRecord(day: Int, cloneIndex: Int): CloneBonusRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBonusRecord(record: CloneBonusRecord)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBonusRecords(records: List<CloneBonusRecord>)

    @Query("DELETE FROM clone_bonus_records")
    suspend fun clearAllBonusRecords()

    @Query("SELECT * FROM automation_rules ORDER BY priority ASC, id ASC")
    fun observeAllRules(): Flow<List<AutomationRuleEntity>>

    @Query("SELECT * FROM automation_rules WHERE isEnabled = 1 ORDER BY priority ASC, id ASC")
    suspend fun getEnabledRulesOnce(): List<AutomationRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRule(rule: AutomationRuleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRules(rules: List<AutomationRuleEntity>)

    @Update
    suspend fun updateRule(rule: AutomationRuleEntity)

    @Query("DELETE FROM automation_rules WHERE id = :ruleId")
    suspend fun deleteRuleById(ruleId: Int)
}
