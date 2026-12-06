package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

object BonusClaimStatus {
    const val PENDING = "PENDING"
    const val CLAIMED_VERIFIED = "CLAIMED_VERIFIED"
    const val CLAIMED_UNVERIFIED = "CLAIMED_UNVERIFIED"
    const val FAILED = "FAILED"
}

@Entity(tableName = "clone_bonus_records")
data class CloneBonusRecord(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val dayNumber: Int,
    val cloneIndex: Int,
    val targetAppName: String,
    val status: String = BonusClaimStatus.PENDING,
    val rewardText: String = "",
    val preBalance: String = "",
    val postBalance: String = "",
    val verifiedAdded: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

object RuleActionType {
    const val DISMISS_POPUP = "DISMISS_POPUP"
    const val GUEST_SIGNUP = "GUEST_SIGNUP"
    const val SKIP_AD = "SKIP_AD"
    const val CLAIM_BONUS = "CLAIM_BONUS"
    const val CUSTOM_TAP = "CUSTOM_TAP"
}

@Entity(tableName = "automation_rules")
data class AutomationRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val triggerKeywords: String,
    val actionType: String,
    val targetNodeKeywords: String,
    val fallbackX: Float,
    val fallbackY: Float,
    val waitSeconds: Int = 0,
    val repeatClicks: Int = 1,
    val isEnabled: Boolean = true,
    val priority: Int = 10
)
