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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.tapFlowDataStore: DataStore<Preferences> by preferencesDataStore(name = "tapflow_prefs")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val CUSTOM_LAUNCH_ENABLED = booleanPreferencesKey("custom_launch_enabled")
        val LAUNCH_APP_NAME = stringPreferencesKey("launch_app_name")
        val LAUNCH_PACKAGE_HINT = stringPreferencesKey("launch_package_hint")
        val TARGET_CLONE_APP_NAME = stringPreferencesKey("target_clone_app_name")
        val TARGET_CLONE_PACKAGE_HINT = stringPreferencesKey("target_clone_package_hint")
        val REPEAT_COUNT = intPreferencesKey("repeat_count")
        val CONTINUOUS_LOOP = booleanPreferencesKey("continuous_clone_loop")
        val SMART_AD_SKIP = booleanPreferencesKey("smart_ad_skip")
        val MIN_AD_WAIT_SECONDS = intPreferencesKey("min_ad_wait_seconds")
        val MAX_AD_SKIP_CLICKS = intPreferencesKey("max_ad_skip_clicks")
        val STEP_DELAY_MS = longPreferencesKey("step_delay_ms")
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
            targetCloneAppName = prefs[Keys.TARGET_CLONE_APP_NAME] ?: "WIN379",
            targetClonePackageHint = prefs[Keys.TARGET_CLONE_PACKAGE_HINT] ?: "com.win379.app",
            repeatCount = (prefs[Keys.REPEAT_COUNT] ?: 1).coerceIn(1, 100),
            continuousLoop = prefs[Keys.CONTINUOUS_LOOP] ?: false,
            smartAdSkipEnabled = prefs[Keys.SMART_AD_SKIP] ?: true,
            minAdWaitSeconds = (prefs[Keys.MIN_AD_WAIT_SECONDS] ?: 7).coerceIn(3, 45),
            maxAdSkipClicks = (prefs[Keys.MAX_AD_SKIP_CLICKS] ?: 3).coerceIn(1, 5),
            stepDelayMs = (prefs[Keys.STEP_DELAY_MS] ?: 200L).coerceIn(80L, 2500L),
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
            prefs[Keys.TARGET_CLONE_APP_NAME] = updated.targetCloneAppName
            prefs[Keys.TARGET_CLONE_PACKAGE_HINT] = updated.targetClonePackageHint
            prefs[Keys.REPEAT_COUNT] = updated.repeatCount.coerceIn(1, 100)
            prefs[Keys.CONTINUOUS_LOOP] = updated.continuousLoop
            prefs[Keys.SMART_AD_SKIP] = updated.smartAdSkipEnabled
            prefs[Keys.MIN_AD_WAIT_SECONDS] = updated.minAdWaitSeconds.coerceIn(3, 45)
            prefs[Keys.MAX_AD_SKIP_CLICKS] = updated.maxAdSkipClicks.coerceIn(1, 5)
            prefs[Keys.STEP_DELAY_MS] = updated.stepDelayMs.coerceIn(80L, 2500L)
            prefs[Keys.AD_SKIP_RIGHT_X] = updated.adSkipTopRightX
            prefs[Keys.AD_SKIP_RIGHT_Y] = updated.adSkipTopRightY
            prefs[Keys.AD_SKIP_LEFT_X] = updated.adSkipTopLeftX
            prefs[Keys.AD_SKIP_LEFT_Y] = updated.adSkipTopLeftY
            prefs[Keys.SHOW_FLOATING_CONTROLLER] = updated.showFloatingController
            prefs[Keys.SHOW_TAP_INDICATOR] = updated.showTapIndicator
        }
    }
}
