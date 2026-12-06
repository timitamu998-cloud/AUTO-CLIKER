package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AutomationSettings
import com.example.data.model.CalibrationTarget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.tapFlowDataStore: DataStore<Preferences> by preferencesDataStore(name = "tapflow_prefs")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val CUSTOM_LAUNCH_ENABLED = booleanPreferencesKey("custom_launch_enabled")
        val LAUNCH_APP_NAME = stringPreferencesKey("launch_app_name")
        val LAUNCH_PACKAGE_HINT = stringPreferencesKey("launch_package_hint")
        val CUSTOM_CLONE_TARGET_ENABLED = booleanPreferencesKey("custom_clone_target_enabled")
        val TARGET_CLONE_APP_NAME = stringPreferencesKey("target_clone_app_name")
        val TARGET_CLONE_PACKAGE_HINT = stringPreferencesKey("target_clone_package_hint")
        val CLONE_COUNT = intPreferencesKey("clone_count")
        val REPEAT_COUNT = intPreferencesKey("repeat_count")
        val CONTINUOUS_CLONE_LOOP = booleanPreferencesKey("continuous_clone_loop")
        val ONE_TIME_CLONE_SETUP = booleanPreferencesKey("one_time_clone_setup")
        val CLONES_ALREADY_CREATED = booleanPreferencesKey("clones_already_created")
        val DISMISS_POPUPS = booleanPreferencesKey("dismiss_popups")
        val GUEST_SIGNUP = booleanPreferencesKey("guest_signup")
        val SMART_AD_SKIP = booleanPreferencesKey("smart_ad_skip")
        val DAILY_BONUS_CLAIM = booleanPreferencesKey("daily_bonus_claim")
        val AUTO_REFRESH_BALANCE = booleanPreferencesKey("auto_refresh_balance")
        val AUTO_EXIT_APP_AFTER_CLAIM = booleanPreferencesKey("auto_exit_app_after_claim")
        val ACTIVE_DAY = intPreferencesKey("active_day")
        val MIN_AD_WAIT_SECONDS = intPreferencesKey("min_ad_wait_seconds")
        val MAX_AD_SKIP_CLICKS = intPreferencesKey("max_ad_skip_clicks")
        val STEP_DELAY_MS = longPreferencesKey("step_delay_ms")
        val POPUP_KEYWORDS = stringPreferencesKey("popup_keywords")
        val USE_CALIBRATED_FALLBACK = booleanPreferencesKey("use_calibrated_fallback")
        val POPUP_CLOSE_X = floatPreferencesKey("popup_close_x")
        val POPUP_CLOSE_Y = floatPreferencesKey("popup_close_y")
        val GIFT_POPUP_CLOSE_X = floatPreferencesKey("gift_popup_close_x")
        val GIFT_POPUP_CLOSE_Y = floatPreferencesKey("gift_popup_close_y")
        val SIGNIN_X = floatPreferencesKey("signin_x")
        val SIGNIN_Y = floatPreferencesKey("signin_y")
        val GUEST_X = floatPreferencesKey("guest_x")
        val GUEST_Y = floatPreferencesKey("guest_y")
        val CLAIM_X = floatPreferencesKey("claim_x")
        val CLAIM_Y = floatPreferencesKey("claim_y")
        val CLAIM_OK_X = floatPreferencesKey("claim_ok_x")
        val CLAIM_OK_Y = floatPreferencesKey("claim_ok_y")
        val REFRESH_BALANCE_X = floatPreferencesKey("refresh_balance_x")
        val REFRESH_BALANCE_Y = floatPreferencesKey("refresh_balance_y")
        val QUIT_OK_X = floatPreferencesKey("quit_ok_x")
        val QUIT_OK_Y = floatPreferencesKey("quit_ok_y")
        val AD_SKIP_RIGHT_X = floatPreferencesKey("ad_skip_right_x")
        val AD_SKIP_RIGHT_Y = floatPreferencesKey("ad_skip_right_y")
        val AD_SKIP_LEFT_X = floatPreferencesKey("ad_skip_left_x")
        val AD_SKIP_LEFT_Y = floatPreferencesKey("ad_skip_left_y")
        val SHOW_FLOATING_CONTROLLER = booleanPreferencesKey("show_floating_controller")
        val SHOW_TAP_INDICATOR = booleanPreferencesKey("show_tap_indicator")
    }

    val settingsFlow: Flow<AutomationSettings> = context.tapFlowDataStore.data.map { prefs ->
        AutomationSettings(
            customLaunchAppEnabled = prefs[Keys.CUSTOM_LAUNCH_ENABLED] ?: true,
            launchAppName = prefs[Keys.LAUNCH_APP_NAME] ?: "Clone Master",
            launchPackageHint = prefs[Keys.LAUNCH_PACKAGE_HINT] ?: "",
            customCloneTargetEnabled = prefs[Keys.CUSTOM_CLONE_TARGET_ENABLED] ?: true,
            targetCloneAppName = prefs[Keys.TARGET_CLONE_APP_NAME] ?: "WIN379",
            targetClonePackageHint = prefs[Keys.TARGET_CLONE_PACKAGE_HINT] ?: "com.win379.app",
            cloneCount = (prefs[Keys.CLONE_COUNT] ?: 2).coerceIn(1, 100),
            repeatCount = (prefs[Keys.REPEAT_COUNT] ?: 1).coerceIn(1, 100),
            continuousCloneLoop = prefs[Keys.CONTINUOUS_CLONE_LOOP] ?: false,
            oneTimeCloneSetupEnabled = prefs[Keys.ONE_TIME_CLONE_SETUP] ?: true,
            clonesAlreadyCreated = prefs[Keys.CLONES_ALREADY_CREATED] ?: false,
            dismissPopupsEnabled = prefs[Keys.DISMISS_POPUPS] ?: true,
            guestSignUpEnabled = prefs[Keys.GUEST_SIGNUP] ?: true,
            smartAdSkipEnabled = prefs[Keys.SMART_AD_SKIP] ?: true,
            dailyBonusClaimEnabled = prefs[Keys.DAILY_BONUS_CLAIM] ?: true,
            autoRefreshBalanceEnabled = prefs[Keys.AUTO_REFRESH_BALANCE] ?: true,
            autoExitAppAfterClaim = prefs[Keys.AUTO_EXIT_APP_AFTER_CLAIM] ?: true,
            activeDay = (prefs[Keys.ACTIVE_DAY] ?: 1).coerceIn(1, 7),
            minAdWaitSeconds = (prefs[Keys.MIN_AD_WAIT_SECONDS] ?: 7).coerceIn(3, 45),
            maxAdSkipClicks = (prefs[Keys.MAX_AD_SKIP_CLICKS] ?: 3).coerceIn(1, 5),
            stepDelayMs = (prefs[Keys.STEP_DELAY_MS] ?: 150L).coerceIn(80L, 2500L),
            popupKeywords = prefs[Keys.POPUP_KEYWORDS]
                ?: "First Deposit,100% Cashback,Deposit Amount,Recharge,VIP,Notice,Update",
            useCalibratedFallback = prefs[Keys.USE_CALIBRATED_FALLBACK] ?: true,
            popupCloseX = prefs[Keys.POPUP_CLOSE_X] ?: 0.933f,
            popupCloseY = prefs[Keys.POPUP_CLOSE_Y] ?: 0.120f,
            giftPopupCloseX = prefs[Keys.GIFT_POPUP_CLOSE_X] ?: 0.89f,
            giftPopupCloseY = prefs[Keys.GIFT_POPUP_CLOSE_Y] ?: 0.25f,
            signInButtonX = prefs[Keys.SIGNIN_X] ?: 0.50f,
            signInButtonY = prefs[Keys.SIGNIN_Y] ?: 0.328f,
            guestOptionX = prefs[Keys.GUEST_X] ?: 0.50f,
            guestOptionY = prefs[Keys.GUEST_Y] ?: 0.645f,
            claimButtonX = prefs[Keys.CLAIM_X] ?: 0.50f,
            claimButtonY = prefs[Keys.CLAIM_Y] ?: 0.755f,
            claimOkX = prefs[Keys.CLAIM_OK_X] ?: 0.50f,
            claimOkY = prefs[Keys.CLAIM_OK_Y] ?: 0.680f,
            refreshBalanceX = prefs[Keys.REFRESH_BALANCE_X] ?: 0.395f,
            refreshBalanceY = prefs[Keys.REFRESH_BALANCE_Y] ?: 0.355f,
            quitOkX = prefs[Keys.QUIT_OK_X] ?: 0.625f,
            quitOkY = prefs[Keys.QUIT_OK_Y] ?: 0.565f,
            adSkipTopRightX = prefs[Keys.AD_SKIP_RIGHT_X] ?: 0.91f,
            adSkipTopRightY = prefs[Keys.AD_SKIP_RIGHT_Y] ?: 0.065f,
            adSkipTopLeftX = prefs[Keys.AD_SKIP_LEFT_X] ?: 0.08f,
            adSkipTopLeftY = prefs[Keys.AD_SKIP_LEFT_Y] ?: 0.065f,
            showFloatingController = prefs[Keys.SHOW_FLOATING_CONTROLLER] ?: true,
            showTapIndicator = prefs[Keys.SHOW_TAP_INDICATOR] ?: true
        )
    }

    suspend fun getSettingsOnce(): AutomationSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (AutomationSettings) -> AutomationSettings) {
        val current = getSettingsOnce()
        val updated = transform(current)
        context.tapFlowDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_LAUNCH_ENABLED] = updated.customLaunchAppEnabled
            prefs[Keys.LAUNCH_APP_NAME] = updated.launchAppName
            prefs[Keys.LAUNCH_PACKAGE_HINT] = updated.launchPackageHint
            prefs[Keys.CUSTOM_CLONE_TARGET_ENABLED] = updated.customCloneTargetEnabled
            prefs[Keys.TARGET_CLONE_APP_NAME] = updated.targetCloneAppName
            prefs[Keys.TARGET_CLONE_PACKAGE_HINT] = updated.targetClonePackageHint
            prefs[Keys.CLONE_COUNT] = updated.cloneCount.coerceIn(1, 100)
            prefs[Keys.REPEAT_COUNT] = updated.repeatCount.coerceIn(1, 100)
            prefs[Keys.CONTINUOUS_CLONE_LOOP] = updated.continuousCloneLoop
            prefs[Keys.ONE_TIME_CLONE_SETUP] = updated.oneTimeCloneSetupEnabled
            prefs[Keys.CLONES_ALREADY_CREATED] = updated.clonesAlreadyCreated
            prefs[Keys.DISMISS_POPUPS] = updated.dismissPopupsEnabled
            prefs[Keys.GUEST_SIGNUP] = updated.guestSignUpEnabled
            prefs[Keys.SMART_AD_SKIP] = updated.smartAdSkipEnabled
            prefs[Keys.DAILY_BONUS_CLAIM] = updated.dailyBonusClaimEnabled
            prefs[Keys.AUTO_REFRESH_BALANCE] = updated.autoRefreshBalanceEnabled
            prefs[Keys.AUTO_EXIT_APP_AFTER_CLAIM] = updated.autoExitAppAfterClaim
            prefs[Keys.ACTIVE_DAY] = updated.activeDay.coerceIn(1, 7)
            prefs[Keys.MIN_AD_WAIT_SECONDS] = updated.minAdWaitSeconds.coerceIn(3, 45)
            prefs[Keys.MAX_AD_SKIP_CLICKS] = updated.maxAdSkipClicks.coerceIn(1, 5)
            prefs[Keys.STEP_DELAY_MS] = updated.stepDelayMs.coerceIn(80L, 2500L)
            prefs[Keys.POPUP_KEYWORDS] = updated.popupKeywords
            prefs[Keys.USE_CALIBRATED_FALLBACK] = updated.useCalibratedFallback
            prefs[Keys.POPUP_CLOSE_X] = updated.popupCloseX
            prefs[Keys.POPUP_CLOSE_Y] = updated.popupCloseY
            prefs[Keys.GIFT_POPUP_CLOSE_X] = updated.giftPopupCloseX
            prefs[Keys.GIFT_POPUP_CLOSE_Y] = updated.giftPopupCloseY
            prefs[Keys.SIGNIN_X] = updated.signInButtonX
            prefs[Keys.SIGNIN_Y] = updated.signInButtonY
            prefs[Keys.GUEST_X] = updated.guestOptionX
            prefs[Keys.GUEST_Y] = updated.guestOptionY
            prefs[Keys.CLAIM_X] = updated.claimButtonX
            prefs[Keys.CLAIM_Y] = updated.claimButtonY
            prefs[Keys.CLAIM_OK_X] = updated.claimOkX
            prefs[Keys.CLAIM_OK_Y] = updated.claimOkY
            prefs[Keys.REFRESH_BALANCE_X] = updated.refreshBalanceX
            prefs[Keys.REFRESH_BALANCE_Y] = updated.refreshBalanceY
            prefs[Keys.QUIT_OK_X] = updated.quitOkX
            prefs[Keys.QUIT_OK_Y] = updated.quitOkY
            prefs[Keys.AD_SKIP_RIGHT_X] = updated.adSkipTopRightX
            prefs[Keys.AD_SKIP_RIGHT_Y] = updated.adSkipTopRightY
            prefs[Keys.AD_SKIP_LEFT_X] = updated.adSkipTopLeftX
            prefs[Keys.AD_SKIP_LEFT_Y] = updated.adSkipTopLeftY
            prefs[Keys.SHOW_FLOATING_CONTROLLER] = updated.showFloatingController
            prefs[Keys.SHOW_TAP_INDICATOR] = updated.showTapIndicator
        }
    }

    suspend fun saveCalibrationPoint(target: CalibrationTarget, xNorm: Float, yNorm: Float) {
        val x = xNorm.coerceIn(0.02f, 0.98f)
        val y = yNorm.coerceIn(0.02f, 0.98f)
        updateSettings { current ->
            when (target) {
                CalibrationTarget.POPUP_CLOSE -> current.copy(popupCloseX = x, popupCloseY = y)
                CalibrationTarget.SIGN_IN_BUTTON -> current.copy(signInButtonX = x, signInButtonY = y)
                CalibrationTarget.GUEST_OPTION -> current.copy(guestOptionX = x, guestOptionY = y)
                CalibrationTarget.CLAIM_BUTTON -> current.copy(claimButtonX = x, claimButtonY = y)
                CalibrationTarget.CLAIM_OK -> current.copy(claimOkX = x, claimOkY = y)
                CalibrationTarget.REFRESH_BALANCE -> current.copy(refreshBalanceX = x, refreshBalanceY = y)
                CalibrationTarget.QUIT_OK -> current.copy(quitOkX = x, quitOkY = y)
                CalibrationTarget.AD_SKIP_TOP_RIGHT -> current.copy(adSkipTopRightX = x, adSkipTopRightY = y)
                CalibrationTarget.AD_SKIP_TOP_LEFT -> current.copy(adSkipTopLeftX = x, adSkipTopLeftY = y)
            }
        }
    }
}
