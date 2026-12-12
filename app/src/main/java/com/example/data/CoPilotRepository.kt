package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class CoPilotRepository(
    context: Context,
    private val dao: CoPilotDao = AppDatabase.getInstance(context).coPilotDao()
) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _engineRunning = MutableStateFlow(prefs.getBoolean(KEY_ENGINE_RUNNING, false))
    val engineRunning: StateFlow<Boolean> = _engineRunning.asStateFlow()

    private val _minPayoutRupees = MutableStateFlow(
        prefs.getInt(KEY_MIN_PAYOUT, DEFAULT_MIN_PAYOUT).coerceIn(MIN_PAYOUT_FLOOR, MAX_PAYOUT_CEIL)
    )
    val minPayoutRupees: StateFlow<Int> = _minPayoutRupees.asStateFlow()

    private val _autoAcceptEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_ACCEPT_ENABLED, DEFAULT_AUTO_ACCEPT_ENABLED)
    )
    val autoAcceptEnabled: StateFlow<Boolean> = _autoAcceptEnabled.asStateFlow()

    private val _userProfile = MutableStateFlow(loadUserProfile())
    val userProfile: StateFlow<UserProfileState> = _userProfile.asStateFlow()

    val rideLogs: Flow<List<RideLogEntity>> = dao.observeRideLogs()

    init {
        val packages = getSelectedPackageNames()
        prefs.edit()
            .putStringSet(KEY_SELECTED_PACKAGE_NAMES, packages)
            .putString(KEY_ENGINE_MODE, EngineMode.TURBO_AUTO_ACCEPT.name)
            .putBoolean(KEY_AUTO_PAUSE_OTHERS, false)
            .apply()
    }

    fun getSelectedPackageNames(): Set<String> {
        return com.example.service.RideOfferValidators.SUPPORTED_RIDE_PACKAGES
    }

    fun setEngineRunning(running: Boolean) {
        _engineRunning.value = running
        prefs.edit()
            .putBoolean(KEY_ENGINE_RUNNING, running)
            .putStringSet(KEY_SELECTED_PACKAGE_NAMES, getSelectedPackageNames())
            .apply()
    }

    fun setMinPayoutRupees(amount: Int): Int {
        val clamped = amount.coerceIn(MIN_PAYOUT_FLOOR, MAX_PAYOUT_CEIL)
        _minPayoutRupees.value = clamped
        prefs.edit().putInt(KEY_MIN_PAYOUT, clamped).apply()
        return clamped
    }

    fun setAutoAcceptEnabled(enabled: Boolean) {
        _autoAcceptEnabled.value = enabled
        prefs.edit().putBoolean(KEY_AUTO_ACCEPT_ENABLED, enabled).apply()
    }

    fun activateSubscriptionPlan(planType: String) {
        val now = System.currentTimeMillis()
        val baseTime = maxOf(now, _userProfile.value.subscriptionExpiryMillis)
        val (planName, addedMillis) = when (planType) {
            "DAILY_10" -> "24-Hour Pass (₹10)" to 24L * 60L * 60L * 1000L
            "PRO_99" -> "30-Day Pro Pass (₹99)" to 30L * 24L * 60L * 60L * 1000L
            else -> return
        }
        val updated = UserProfileState(
            activePlanName = planName,
            subscriptionExpiryMillis = baseTime + addedMillis
        )
        _userProfile.value = updated
        prefs.edit()
            .putString(KEY_PLAN_NAME, updated.activePlanName)
            .putLong(KEY_SUB_EXPIRY, updated.subscriptionExpiryMillis)
            .apply()
    }

    private fun loadUserProfile(): UserProfileState {
        val savedExpiry = prefs.getLong(KEY_SUB_EXPIRY, 0L)
        val savedPlan = prefs.getString(KEY_PLAN_NAME, null)
        return if (savedExpiry > System.currentTimeMillis() && !savedPlan.isNullOrBlank()) {
            UserProfileState(
                activePlanName = savedPlan,
                subscriptionExpiryMillis = savedExpiry
            )
        } else {
            UserProfileState()
        }
    }

    companion object {
        const val PREFS_NAME = "copilot_driver_prefs"
        const val KEY_ENGINE_RUNNING = "engine_running"
        const val KEY_ENGINE_MODE = "engine_mode"
        const val KEY_SELECTED_PACKAGE_NAMES = "selected_package_names"
        const val KEY_AUTO_PAUSE_OTHERS = "auto_pause_other_apps"
        const val KEY_MIN_PAYOUT = "min_payout_rupees"
        const val KEY_MIN_RATE_KM = "min_true_rate_per_km"
        const val KEY_MAX_PICKUP_KM = "max_pickup_distance_km"
        const val KEY_DAILY_AUTO_LIMIT = "daily_auto_accept_limit"
        const val KEY_TTS_ENABLED = "tts_voice_enabled"
        const val KEY_AUTO_ACCEPT_ENABLED = "user_auto_accept_enabled"
        const val KEY_TODAY_AUTO_ACCEPTS = "today_auto_accept_count"
        const val KEY_CONSECUTIVE_SKIPS = "consecutive_skips_count"
        const val KEY_COOLDOWN_PAUSED = "anti_ban_cooldown_paused"
        const val KEY_ACTIVE_TRIP_PLATFORM = "active_trip_platform_id"
        const val KEY_AUTOSTART_SCREEN_OPENED = "oem_autostart_screen_opened"
        const val KEY_AUTOSTART_MANUALLY_CONFIRMED = "oem_autostart_manually_confirmed"

        const val DEFAULT_MIN_PAYOUT = 100
        const val DEFAULT_AUTO_ACCEPT_ENABLED = true
        const val MIN_PAYOUT_FLOOR = 20
        const val MAX_PAYOUT_CEIL = 500

        private const val KEY_PLAN_NAME = "active_plan_name"
        private const val KEY_SUB_EXPIRY = "subscription_expiry_millis"
    }
}
