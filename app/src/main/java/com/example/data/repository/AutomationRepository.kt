package com.example.data.repository

import android.content.Context
import android.content.Intent
import com.example.data.local.AutomationRuleEntity
import com.example.data.local.BonusClaimStatus
import com.example.data.local.CloneBonusRecord
import com.example.data.local.RuleActionType
import com.example.data.local.TapFlowDao
import com.example.data.model.AppLaunchCandidate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class AutomationRepository(
    private val context: Context,
    private val dao: TapFlowDao
) {
    val bonusRecordsFlow: Flow<List<CloneBonusRecord>> = dao.observeAllBonusRecords()
    val rulesFlow: Flow<List<AutomationRuleEntity>> = dao.observeAllRules()

    suspend fun ensureDefaultsSeeded(targetAppName: String, cloneCount: Int) {
        val existingRules = dao.observeAllRules().first()
        if (existingRules.isEmpty()) {
            dao.insertRules(defaultRules())
        }
        syncSevenDayGrid(targetAppName, cloneCount)
    }

    suspend fun syncSevenDayGrid(targetAppName: String, cloneCount: Int) {
        val existing = dao.observeAllBonusRecords().first()
        val toInsert = mutableListOf<CloneBonusRecord>()
        for (day in 1..7) {
            for (cloneIdx in 1..cloneCount.coerceIn(1, 5)) {
                val exists = existing.any { it.dayNumber == day && it.cloneIndex == cloneIdx }
                if (!exists) {
                    toInsert.add(
                        CloneBonusRecord(
                            dayNumber = day,
                            cloneIndex = cloneIdx,
                            targetAppName = targetAppName,
                            status = BonusClaimStatus.PENDING,
                            rewardText = expectedRewardHint(day)
                        )
                    )
                }
            }
        }
        if (toInsert.isNotEmpty()) {
            dao.insertBonusRecords(toInsert)
        }
    }

    suspend fun recordBonusResult(
        dayNumber: Int,
        cloneIndex: Int,
        targetAppName: String,
        status: String,
        rewardText: String,
        preBalance: String,
        postBalance: String,
        verifiedAdded: Boolean
    ) {
        val existing = dao.getBonusRecord(dayNumber, cloneIndex)
        dao.upsertBonusRecord(
            CloneBonusRecord(
                id = existing?.id ?: 0,
                dayNumber = dayNumber,
                cloneIndex = cloneIndex,
                targetAppName = targetAppName,
                status = status,
                rewardText = rewardText.ifBlank { expectedRewardHint(dayNumber) },
                preBalance = preBalance,
                postBalance = postBalance,
                verifiedAdded = verifiedAdded,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun resetSevenDayLog(targetAppName: String, cloneCount: Int) {
        dao.clearAllBonusRecords()
        syncSevenDayGrid(targetAppName, cloneCount)
    }

    suspend fun getEnabledRulesOnce(): List<AutomationRuleEntity> = dao.getEnabledRulesOnce()

    suspend fun toggleRule(rule: AutomationRuleEntity) {
        dao.updateRule(rule.copy(isEnabled = !rule.isEnabled))
    }

    suspend fun saveRule(rule: AutomationRuleEntity) {
        dao.insertRule(rule)
    }

    suspend fun deleteRule(ruleId: Int) {
        dao.deleteRuleById(ruleId)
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

        // Common Hindi/English synonyms for Gallery & Clone Master
        val synonyms = when (normalized) {
            "गैलरी", "gallery" -> listOf("gallery", "photos", "album", "media")
            "clone master", "क्लोन मास्टर" -> listOf("clone master", "clonemaster", "parallel")
            else -> listOf(normalized)
        }

        // 1. Exact label match
        apps.firstOrNull { app ->
            synonyms.any { syn -> app.appName.equals(syn, ignoreCase = true) }
        }?.let { return it }

        // 2. Partial contains match
        apps.firstOrNull { app ->
            synonyms.any { syn ->
                app.appName.contains(syn, ignoreCase = true) ||
                    app.packageName.contains(syn.replace(" ", ""), ignoreCase = true)
            }
        }?.let { return it }

        return null
    }

    companion object {
        fun expectedRewardHint(day: Int): String = when (day) {
            1 -> "₹3"
            2 -> "₹3 - ₹7"
            3 -> "₹3 - ₹10"
            4 -> "₹7"
            5 -> "₹7 - ₹15"
            6 -> "₹7 - ₹25"
            7 -> "₹115"
            else -> "Daily Bonus"
        }

        fun defaultRules(): List<AutomationRuleEntity> = listOf(
            AutomationRuleEntity(
                name = "Dismiss First Deposit / Cashback Popup",
                triggerKeywords = "First Deposit,100% Cashback,Deposit Amount,Reward Amount",
                actionType = RuleActionType.DISMISS_POPUP,
                targetNodeKeywords = "close,dismiss,×,✕,X",
                fallbackX = 0.93f,
                fallbackY = 0.12f,
                waitSeconds = 0,
                repeatClicks = 1,
                isEnabled = true,
                priority = 1
            ),
            AutomationRuleEntity(
                name = "Smart Ad Countdown & Multi-Skip",
                triggerKeywords = "Reward in,seconds,TradingOcta,Google Play,Skip,Close Ad",
                actionType = RuleActionType.SKIP_AD,
                targetNodeKeywords = "Skip,>>,Close,×,✕,X,No thanks",
                fallbackX = 0.91f,
                fallbackY = 0.065f,
                waitSeconds = 8,
                repeatClicks = 3,
                isEnabled = true,
                priority = 2
            ),
            AutomationRuleEntity(
                name = "Guest Sign In / Sign Up Flow",
                triggerKeywords = "Sign In / Sign Up,Sign Up,Guest,Play as Guest,Quick Login",
                actionType = RuleActionType.GUEST_SIGNUP,
                targetNodeKeywords = "Sign In / Sign Up,Guest,Quick Login,Visitor",
                fallbackX = 0.50f,
                fallbackY = 0.328f,
                waitSeconds = 1,
                repeatClicks = 2,
                isEnabled = true,
                priority = 3
            ),
            AutomationRuleEntity(
                name = "Claim 7 Day Gifts & Verify Balance",
                triggerKeywords = "7 Day Gifts,DAY 1,DAY 7,Claim,Daily Bonus",
                actionType = RuleActionType.CLAIM_BONUS,
                targetNodeKeywords = "Claim,Collect,Receive",
                fallbackX = 0.50f,
                fallbackY = 0.755f,
                waitSeconds = 2,
                repeatClicks = 1,
                isEnabled = true,
                priority = 4
            )
        )
    }
}
