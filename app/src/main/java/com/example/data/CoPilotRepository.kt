package com.example.data

import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt
import kotlin.random.Random

class CoPilotRepository(
    context: Context,
    private val dao: CoPilotDao = AppDatabase.getInstance(context).coPilotDao()
) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val hardwareDeviceId: String = try {
        val rawId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        if (!rawId.isNullOrBlank()) {
            "AND-${rawId.take(4).uppercase()}-${rawId.takeLast(4).uppercase()}"
        } else {
            "AND-VJA-8821"
        }
    } catch (_: Exception) {
        "AND-VJA-8821"
    }

    private val _language = MutableStateFlow(loadLanguage())
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _selectedPreset = MutableStateFlow(loadVehiclePreset())
    val selectedPreset: StateFlow<VehiclePreset> = _selectedPreset.asStateFlow()

    private val _engineRunning = MutableStateFlow(prefs.getBoolean(KEY_ENGINE_RUNNING, false))
    val engineRunning: StateFlow<Boolean> = _engineRunning.asStateFlow()

    private val _engineMode = MutableStateFlow(loadEngineMode())
    val engineMode: StateFlow<EngineMode> = _engineMode.asStateFlow()

    private val _enabledPlatforms = MutableStateFlow(loadEnabledPlatforms())
    val enabledPlatforms: StateFlow<Set<String>> = _enabledPlatforms.asStateFlow()

    private val _autoPauseOtherApps = MutableStateFlow(prefs.getBoolean(KEY_AUTO_PAUSE_OTHERS, true))
    val autoPauseOtherApps: StateFlow<Boolean> = _autoPauseOtherApps.asStateFlow()

    private val _profitRules = MutableStateFlow(loadProfitRules())
    val profitRules: StateFlow<ProfitRulesConfig> = _profitRules.asStateFlow()

    private val _antiBanState = MutableStateFlow(loadAntiBanState())
    val antiBanState: StateFlow<AntiBanShieldState> = _antiBanState.asStateFlow()

    private val _userProfile = MutableStateFlow(loadUserProfile())
    val userProfile: StateFlow<UserProfileState> = _userProfile.asStateFlow()

    val zoneTags: Flow<List<ZoneTagEntity>> = dao.observeZoneTags()
    val rideLogs: Flow<List<RideLogEntity>> = dao.observeRideLogs()

    init {
        // Ensure package names in SharedPreferences are always synced with enabled platform IDs
        persistSelectedPackageNames(_enabledPlatforms.value)
    }

    suspend fun seedInitialDataIfNeeded() {
        if (dao.getZoneTagsCount() == 0) {
            val defaultPreferred = listOf("Benz Circle", "Railway Station", "PNBS Bus Stand", "Gannavaram")
            val defaultBlocked = listOf("Auto Nagar", "Gollapudi Bypass")
            defaultPreferred.forEach {
                dao.insertZoneTag(ZoneTagEntity(name = it, zoneType = ZoneType.PREFERRED.name))
            }
            defaultBlocked.forEach {
                dao.insertZoneTag(ZoneTagEntity(name = it, zoneType = ZoneType.BLOCKED.name))
            }
        }

        if (dao.getRideLogsCount() == 0) {
            val now = System.currentTimeMillis()
            val sampleLogs = listOf(
                RideLogEntity(
                    platformId = GigPlatform.RAPIDO.id,
                    fareRupees = 160,
                    pickupKm = 0.6f,
                    dropKm = 7.4f,
                    trueRatePerKm = 20.0f,
                    dropZoneName = "PNBS Bus Stand",
                    accepted = true,
                    statusCode = "AUTO_ACCEPTED",
                    fuelSavedRupees = 0,
                    timestampMillis = now - 14 * 60 * 1000L
                ),
                RideLogEntity(
                    platformId = GigPlatform.UBER.id,
                    fareRupees = 68,
                    pickupKm = 2.9f,
                    dropKm = 5.4f,
                    trueRatePerKm = 8.2f,
                    dropZoneName = "Auto Nagar",
                    accepted = false,
                    statusCode = "SKIPPED_LOW_RATE",
                    fuelSavedRupees = 34,
                    timestampMillis = now - 32 * 60 * 1000L
                ),
                RideLogEntity(
                    platformId = GigPlatform.OLA.id,
                    fareRupees = 185,
                    pickupKm = 1.1f,
                    dropKm = 8.4f,
                    trueRatePerKm = 19.5f,
                    dropZoneName = "Railway Station",
                    accepted = true,
                    statusCode = "AUTO_ACCEPTED",
                    fuelSavedRupees = 0,
                    timestampMillis = now - 58 * 60 * 1000L
                ),
                RideLogEntity(
                    platformId = GigPlatform.SWIGGY.id,
                    fareRupees = 52,
                    pickupKm = 2.4f,
                    dropKm = 3.8f,
                    trueRatePerKm = 8.4f,
                    dropZoneName = "Gollapudi Bypass",
                    accepted = false,
                    statusCode = "SKIPPED_DEAD_ZONE",
                    fuelSavedRupees = 28,
                    timestampMillis = now - 85 * 60 * 1000L
                )
            )
            sampleLogs.reversed().forEach { dao.insertRideLog(it) }
        }
    }

    fun getSelectedPackageNames(): Set<String> {
        val activeTripId = _antiBanState.value.activeTripPlatformId
        if (_autoPauseOtherApps.value && activeTripId != null) {
            val activePkg = GigPlatform.fromId(activeTripId)?.packageName
            if (activePkg != null) return setOf(activePkg)
        }
        return _enabledPlatforms.value.mapNotNull { id ->
            GigPlatform.fromId(id)?.packageName
        }.toSet()
    }

    fun applyVehiclePreset(preset: VehiclePreset) {
        _selectedPreset.value = preset
        _enabledPlatforms.value = preset.defaultPlatforms
        prefs.edit()
            .putString(KEY_VEHICLE_PRESET, preset.id)
            .putStringSet(KEY_ENABLED_PLATFORMS, preset.defaultPlatforms)
            .apply()
        persistSelectedPackageNames(preset.defaultPlatforms)
        updateProfitRules(
            minPayout = preset.minPayout,
            minTrueRate = preset.minRatePerKm,
            maxPickupKm = preset.maxPickupKm
        )
    }

    fun setEngineRunning(running: Boolean) {
        _engineRunning.value = running
        if (!running) {
            // Reset active trip lock when engine is stopped
            clearActiveTripPause()
        }
        prefs.edit().putBoolean(KEY_ENGINE_RUNNING, running).apply()
        persistSelectedPackageNames(_enabledPlatforms.value)
    }

    fun setEngineMode(mode: EngineMode) {
        _engineMode.value = mode
        prefs.edit().putString(KEY_ENGINE_MODE, mode.name).apply()
    }

    fun togglePlatform(platformId: String) {
        val current = _enabledPlatforms.value.toMutableSet()
        if (current.contains(platformId)) {
            if (current.size > 1) current.remove(platformId)
        } else {
            current.add(platformId)
        }
        _enabledPlatforms.value = current
        prefs.edit().putStringSet(KEY_ENABLED_PLATFORMS, current).apply()
        persistSelectedPackageNames(current)
    }

    private fun persistSelectedPackageNames(platformIds: Set<String>) {
        val packages = platformIds.mapNotNull { id ->
            GigPlatform.fromId(id)?.packageName
        }.toSet()
        prefs.edit().putStringSet(KEY_SELECTED_PACKAGE_NAMES, packages).apply()
    }

    fun setAutoPauseOtherApps(enabled: Boolean) {
        _autoPauseOtherApps.value = enabled
        if (!enabled) {
            clearActiveTripPause()
        }
        prefs.edit().putBoolean(KEY_AUTO_PAUSE_OTHERS, enabled).apply()
    }

    fun clearActiveTripPause() {
        val updated = _antiBanState.value.copy(activeTripPlatformId = null)
        _antiBanState.value = updated
        prefs.edit().remove(KEY_ACTIVE_TRIP_PLATFORM).apply()
        persistSelectedPackageNames(_enabledPlatforms.value)
    }

    fun resetAntiBanCooldown() {
        val updated = _antiBanState.value.copy(
            consecutiveSkipsCount = 0,
            isCooldownPaused = false,
            cooldownReason = null
        )
        _antiBanState.value = updated
        prefs.edit()
            .putInt(KEY_CONSECUTIVE_SKIPS, 0)
            .putBoolean(KEY_COOLDOWN_PAUSED, false)
            .remove(KEY_COOLDOWN_REASON)
            .apply()
    }

    fun updateProfitRules(
        minPayout: Int = _profitRules.value.minPayoutRupees,
        minTrueRate: Int = _profitRules.value.minTrueRatePerKm,
        maxPickupKm: Float = _profitRules.value.maxPickupDistanceKm,
        dailyLimit: Int = _profitRules.value.dailyAutoAcceptLimit,
        ttsEnabled: Boolean = _profitRules.value.ttsVoiceEnabled,
        fakeUpiEnabled: Boolean = _profitRules.value.fakeUpiVerifierEnabled
    ) {
        val roundedPickup = (maxPickupKm * 10f).roundToInt() / 10f
        val updated = ProfitRulesConfig(
            minPayoutRupees = minPayout.coerceIn(20, 500),
            minTrueRatePerKm = minTrueRate.coerceIn(5, 30),
            maxPickupDistanceKm = roundedPickup.coerceIn(0.5f, 5.0f),
            dailyAutoAcceptLimit = dailyLimit.coerceIn(5, 100),
            ttsVoiceEnabled = ttsEnabled,
            fakeUpiVerifierEnabled = fakeUpiEnabled
        )
        _profitRules.value = updated
        prefs.edit()
            .putInt(KEY_MIN_PAYOUT, updated.minPayoutRupees)
            .putInt(KEY_MIN_RATE_KM, updated.minTrueRatePerKm)
            .putFloat(KEY_MAX_PICKUP_KM, updated.maxPickupDistanceKm)
            .putInt(KEY_DAILY_AUTO_LIMIT, updated.dailyAutoAcceptLimit)
            .putBoolean(KEY_TTS_ENABLED, updated.ttsVoiceEnabled)
            .putBoolean(KEY_FAKE_UPI_ENABLED, updated.fakeUpiVerifierEnabled)
            .apply()
    }

    suspend fun addZoneTag(name: String, type: ZoneType) {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty()) {
            dao.insertZoneTag(ZoneTagEntity(name = trimmed, zoneType = type.name))
        }
    }

    suspend fun removeZoneTag(id: Long) {
        dao.deleteZoneTagById(id)
    }

    suspend fun recordEvaluatedRide(
        platformId: String,
        fareRupees: Int,
        pickupKm: Float,
        dropKm: Float,
        dropZoneName: String,
        blockedZones: List<String>
    ): RideLogEntity {
        val rules = _profitRules.value
        val totalDistance = (pickupKm + dropKm).coerceAtLeast(0.5f)
        val trueRate = ((fareRupees / totalDistance) * 10f).roundToInt() / 10f
        val isBlockedZone = blockedZones.any { dropZoneName.contains(it, ignoreCase = true) }

        val accepted: Boolean
        val statusCode: String
        when {
            isBlockedZone -> {
                accepted = false
                statusCode = "SKIPPED_DEAD_ZONE"
            }
            pickupKm > rules.maxPickupDistanceKm -> {
                accepted = false
                statusCode = "SKIPPED_FAR_PICKUP"
            }
            trueRate < rules.minTrueRatePerKm -> {
                accepted = false
                statusCode = "SKIPPED_LOW_RATE"
            }
            fareRupees < rules.minPayoutRupees -> {
                accepted = false
                statusCode = "SKIPPED_LOW_PAYOUT"
            }
            else -> {
                accepted = true
                statusCode = if (_engineMode.value == EngineMode.TURBO_AUTO_ACCEPT && !_antiBanState.value.isCooldownPaused) {
                    "AUTO_ACCEPTED"
                } else {
                    "SAFE_ALERT_MATCH"
                }
            }
        }

        // Update Anti-Ban Shield counters & Auto-Pause Other Apps on Accept
        val currentShield = _antiBanState.value
        if (accepted) {
            val newAcceptCount = currentShield.todayAutoAcceptCount + 1
            val limitReached = _engineMode.value == EngineMode.TURBO_AUTO_ACCEPT &&
                newAcceptCount >= rules.dailyAutoAcceptLimit
            val humanDelay = if (_engineMode.value == EngineMode.TURBO_AUTO_ACCEPT) {
                Random.nextLong(180L, 241L)
            } else 0L
            val strokeDuration = if (_engineMode.value == EngineMode.TURBO_AUTO_ACCEPT) {
                Random.nextLong(45L, 96L)
            } else 0L
            val pausedPlatformId = if (_autoPauseOtherApps.value && _enabledPlatforms.value.size > 1) {
                platformId
            } else currentShield.activeTripPlatformId

            val nextShield = currentShield.copy(
                todayAutoAcceptCount = newAcceptCount,
                consecutiveSkipsCount = 0,
                isCooldownPaused = limitReached,
                cooldownReason = if (limitReached) "Daily Auto-Accept Limit (${rules.dailyAutoAcceptLimit}) reached — switched to Safe Voice Mode" else null,
                activeTripPlatformId = pausedPlatformId,
                lastHumanizedDelayMs = humanDelay,
                lastStrokeDurationMs = strokeDuration
            )
            _antiBanState.value = nextShield
            saveAntiBanState(nextShield)
        } else {
            val newSkips = currentShield.consecutiveSkipsCount + 1
            val triggerCooldown = newSkips >= 3
            val nextShield = currentShield.copy(
                consecutiveSkipsCount = newSkips,
                isCooldownPaused = triggerCooldown || currentShield.isCooldownPaused,
                cooldownReason = if (triggerCooldown) {
                    "Anti-Ban Shield: 3 consecutive rides skipped — auto-tap paused for ID safety"
                } else currentShield.cooldownReason
            )
            _antiBanState.value = nextShield
            saveAntiBanState(nextShield)
        }

        val fuelSaved = if (!accepted) {
            ((pickupKm + dropKm * 0.45f) * 6.5f).roundToInt().coerceIn(20, 65)
        } else 0

        val entity = RideLogEntity(
            platformId = platformId,
            fareRupees = fareRupees,
            pickupKm = pickupKm,
            dropKm = dropKm,
            trueRatePerKm = trueRate,
            dropZoneName = dropZoneName,
            accepted = accepted,
            statusCode = statusCode,
            fuelSavedRupees = fuelSaved,
            timestampMillis = System.currentTimeMillis()
        )
        dao.insertRideLog(entity)
        return entity
    }

    suspend fun simulateIncomingRideEvaluation(
        currentZones: List<ZoneTagEntity>,
        forceProfitable: Boolean? = null
    ): RideLogEntity {
        val rules = _profitRules.value
        val activeTripId = _antiBanState.value.activeTripPlatformId
        val activePlatforms = if (_autoPauseOtherApps.value && activeTripId != null) {
            listOfNotNull(GigPlatform.fromId(activeTripId))
        } else {
            GigPlatform.entries.filter { _enabledPlatforms.value.contains(it.id) }
        }.ifEmpty { listOf(GigPlatform.RAPIDO, GigPlatform.UBER, GigPlatform.SWIGGY) }

        val platform = activePlatforms.random()
        val preferredZones = currentZones.filter { it.zoneType == ZoneType.PREFERRED.name }.map { it.name }
            .ifEmpty { listOf("Benz Circle", "Railway Station", "PNBS Bus Stand", "Gannavaram") }
        val blockedZones = currentZones.filter { it.zoneType == ZoneType.BLOCKED.name }.map { it.name }
            .ifEmpty { listOf("Auto Nagar", "Gollapudi Bypass") }

        val shouldBeGood = forceProfitable ?: Random.nextBoolean()

        val pickupKm: Float
        val dropKm: Float
        val fareRupees: Int
        val dropZone: String

        if (shouldBeGood) {
            pickupKm = ((Random.nextInt(4, (rules.maxPickupDistanceKm * 10).toInt().coerceAtLeast(6))) / 10f)
            dropKm = ((Random.nextInt(45, 115)) / 10f)
            val totalKm = pickupKm + dropKm
            val targetRate = rules.minTrueRatePerKm + Random.nextInt(3, 8)
            fareRupees = (totalKm * targetRate).roundToInt().coerceAtLeast(rules.minPayoutRupees + 20)
            dropZone = preferredZones.random()
        } else {
            val failureCase = Random.nextInt(3)
            when (failureCase) {
                0 -> {
                    // Long pickup distance
                    pickupKm = ((rules.maxPickupDistanceKm * 10).toInt() + Random.nextInt(12, 25)) / 10f
                    dropKm = 4.5f
                    fareRupees = 110
                    dropZone = preferredZones.random()
                }
                1 -> {
                    // Dead zone
                    pickupKm = 1.0f
                    dropKm = 6.2f
                    fareRupees = 125
                    dropZone = blockedZones.random()
                }
                else -> {
                    // Low ₹/km rate
                    pickupKm = 1.4f
                    dropKm = 7.6f
                    val lowRate = (rules.minTrueRatePerKm - Random.nextInt(4, 7)).coerceAtLeast(6)
                    fareRupees = (9.0f * lowRate).roundToInt().coerceAtLeast(55)
                    dropZone = preferredZones.random()
                }
            }
        }

        return recordEvaluatedRide(
            platformId = platform.id,
            fareRupees = fareRupees,
            pickupKm = pickupKm,
            dropKm = dropKm,
            dropZoneName = dropZone,
            blockedZones = blockedZones
        )
    }

    suspend fun clearRideHistory() {
        dao.clearAllRideLogs()
    }

    fun verifyPhoneOtp(phoneNumber: String) {
        val formatted = if (phoneNumber.startsWith("+91")) phoneNumber else "+91 ${phoneNumber.trim()}"
        val suffix = formatted.filter { it.isDigit() }.takeLast(4).ifEmpty { "3291" }
        val newCode = "AUTO-$suffix"
        val current = _userProfile.value.copy(
            phoneNumber = formatted,
            isPhoneVerified = true,
            referralCode = newCode
        )
        _userProfile.value = current
        prefs.edit()
            .putString(KEY_PHONE_NUMBER, current.phoneNumber)
            .putBoolean(KEY_PHONE_VERIFIED, true)
            .putString(KEY_REFERRAL_CODE, current.referralCode)
            .apply()
    }

    fun activateSubscriptionPlan(planType: String) {
        val now = System.currentTimeMillis()
        val baseTime = maxOf(now, _userProfile.value.subscriptionExpiryMillis)
        val (planEn, planTe, addedMillis) = when (planType) {
            "DAILY_10" -> Triple(
                "24-Hour Daily Pass (₹10)",
                "1 రోజు పాస్ (₹10)",
                24L * 60L * 60L * 1000L
            )
            "PRO_99" -> Triple(
                "30-Day Pro Pass (₹99)",
                "30 రోజుల ఫుల్ పాస్ (₹99)",
                30L * 24L * 60L * 60L * 1000L
            )
            else -> Triple(
                "3-Day Free Trial",
                "3 రోజులు ఫ్రీ పాస్",
                3L * 24L * 60L * 60L * 1000L
            )
        }
        val updated = _userProfile.value.copy(
            activePlanName = planEn,
            activePlanNameTelugu = planTe,
            subscriptionExpiryMillis = baseTime + addedMillis
        )
        _userProfile.value = updated
        prefs.edit()
            .putString(KEY_PLAN_NAME_EN, updated.activePlanName)
            .putString(KEY_PLAN_NAME_TE, updated.activePlanNameTelugu)
            .putLong(KEY_SUB_EXPIRY, updated.subscriptionExpiryMillis)
            .apply()
    }

    fun applyReferralReward(): Boolean {
        val now = System.currentTimeMillis()
        val baseTime = maxOf(now, _userProfile.value.subscriptionExpiryMillis)
        val threeDaysMillis = 3L * 24L * 60L * 60L * 1000L
        val updated = _userProfile.value.copy(
            subscriptionExpiryMillis = baseTime + threeDaysMillis,
            referralsCount = _userProfile.value.referralsCount + 1,
            bonusDaysEarned = _userProfile.value.bonusDaysEarned + 3
        )
        _userProfile.value = updated
        prefs.edit()
            .putLong(KEY_SUB_EXPIRY, updated.subscriptionExpiryMillis)
            .putInt(KEY_REFERRALS_COUNT, updated.referralsCount)
            .putInt(KEY_BONUS_DAYS, updated.bonusDaysEarned)
            .apply()
        return true
    }

    private fun loadLanguage(): AppLanguage = AppLanguage.ENGLISH

    private fun loadVehiclePreset(): VehiclePreset {
        val saved = prefs.getString(KEY_VEHICLE_PRESET, VehiclePreset.AUTO_DRIVER.id)
        return VehiclePreset.entries.firstOrNull { it.id == saved } ?: VehiclePreset.AUTO_DRIVER
    }

    private fun loadEngineMode(): EngineMode {
        // Default to Smart Auto-Accept (TURBO_AUTO_ACCEPT: 180ms–240ms humanized tap)
        val saved = prefs.getString(KEY_ENGINE_MODE, EngineMode.TURBO_AUTO_ACCEPT.name)
        return EngineMode.entries.firstOrNull { it.name == saved } ?: EngineMode.TURBO_AUTO_ACCEPT
    }

    private fun loadEnabledPlatforms(): Set<String> {
        val defaultSet = setOf(
            GigPlatform.UBER.id,
            GigPlatform.OLA.id,
            GigPlatform.RAPIDO.id,
            GigPlatform.SWIGGY.id
        )
        return prefs.getStringSet(KEY_ENABLED_PLATFORMS, defaultSet) ?: defaultSet
    }

    private fun loadProfitRules(): ProfitRulesConfig {
        return ProfitRulesConfig(
            minPayoutRupees = prefs.getInt(KEY_MIN_PAYOUT, 100),
            minTrueRatePerKm = prefs.getInt(KEY_MIN_RATE_KM, 15),
            maxPickupDistanceKm = prefs.getFloat(KEY_MAX_PICKUP_KM, 1.5f),
            dailyAutoAcceptLimit = prefs.getInt(KEY_DAILY_AUTO_LIMIT, 25),
            ttsVoiceEnabled = prefs.getBoolean(KEY_TTS_ENABLED, true),
            fakeUpiVerifierEnabled = prefs.getBoolean(KEY_FAKE_UPI_ENABLED, true)
        )
    }

    private fun loadAntiBanState(): AntiBanShieldState {
        return AntiBanShieldState(
            todayAutoAcceptCount = prefs.getInt(KEY_TODAY_AUTO_ACCEPTS, 0),
            consecutiveSkipsCount = prefs.getInt(KEY_CONSECUTIVE_SKIPS, 0),
            isCooldownPaused = prefs.getBoolean(KEY_COOLDOWN_PAUSED, false),
            cooldownReason = prefs.getString(KEY_COOLDOWN_REASON, null),
            activeTripPlatformId = prefs.getString(KEY_ACTIVE_TRIP_PLATFORM, null)
        )
    }

    private fun saveAntiBanState(state: AntiBanShieldState) {
        prefs.edit()
            .putInt(KEY_TODAY_AUTO_ACCEPTS, state.todayAutoAcceptCount)
            .putInt(KEY_CONSECUTIVE_SKIPS, state.consecutiveSkipsCount)
            .putBoolean(KEY_COOLDOWN_PAUSED, state.isCooldownPaused)
            .putString(KEY_COOLDOWN_REASON, state.cooldownReason)
            .putString(KEY_ACTIVE_TRIP_PLATFORM, state.activeTripPlatformId)
            .apply()
    }

    private fun loadUserProfile(): UserProfileState {
        val defaultExpiry = System.currentTimeMillis() + 3L * 24L * 60L * 60L * 1000L
        val savedExpiry = prefs.getLong(KEY_SUB_EXPIRY, -1L).let {
            if (it <= 0L) {
                prefs.edit().putLong(KEY_SUB_EXPIRY, defaultExpiry).apply()
                defaultExpiry
            } else it
        }
        return UserProfileState(
            phoneNumber = prefs.getString(KEY_PHONE_NUMBER, "+91 98480 32910") ?: "+91 98480 32910",
            isPhoneVerified = prefs.getBoolean(KEY_PHONE_VERIFIED, true),
            deviceId = hardwareDeviceId,
            activePlanName = prefs.getString(KEY_PLAN_NAME_EN, "3-Day Free Trial") ?: "3-Day Free Trial",
            activePlanNameTelugu = prefs.getString(KEY_PLAN_NAME_TE, "3 రోజులు ఫ్రీ పాస్") ?: "3 రోజులు ఫ్రీ పాస్",
            subscriptionExpiryMillis = savedExpiry,
            referralCode = prefs.getString(KEY_REFERRAL_CODE, "AUTO-3291") ?: "AUTO-3291",
            referralsCount = prefs.getInt(KEY_REFERRALS_COUNT, 2),
            bonusDaysEarned = prefs.getInt(KEY_BONUS_DAYS, 6)
        )
    }

    companion object {
        const val PREFS_NAME = "copilot_driver_prefs"
        const val KEY_VEHICLE_PRESET = "vehicle_preset"
        const val KEY_ENGINE_RUNNING = "engine_running"
        const val KEY_ENGINE_MODE = "engine_mode"
        const val KEY_ENABLED_PLATFORMS = "enabled_platforms"
        const val KEY_SELECTED_PACKAGE_NAMES = "selected_package_names"
        const val KEY_AUTO_PAUSE_OTHERS = "auto_pause_other_apps"
        const val KEY_MIN_PAYOUT = "min_payout_rupees"
        const val KEY_MIN_RATE_KM = "min_true_rate_per_km"
        const val KEY_MAX_PICKUP_KM = "max_pickup_distance_km"
        const val KEY_DAILY_AUTO_LIMIT = "daily_auto_accept_limit"
        const val KEY_TTS_ENABLED = "tts_voice_enabled"
        const val KEY_FAKE_UPI_ENABLED = "fake_upi_verifier_enabled"
        const val KEY_TODAY_AUTO_ACCEPTS = "today_auto_accept_count"
        const val KEY_CONSECUTIVE_SKIPS = "consecutive_skips_count"
        const val KEY_COOLDOWN_PAUSED = "anti_ban_cooldown_paused"
        const val KEY_COOLDOWN_REASON = "anti_ban_cooldown_reason"
        const val KEY_ACTIVE_TRIP_PLATFORM = "active_trip_platform_id"
        private const val KEY_PHONE_NUMBER = "driver_phone_number"
        private const val KEY_PHONE_VERIFIED = "driver_phone_verified"
        private const val KEY_PLAN_NAME_EN = "active_plan_name_en"
        private const val KEY_PLAN_NAME_TE = "active_plan_name_te"
        private const val KEY_SUB_EXPIRY = "subscription_expiry_millis"
        private const val KEY_REFERRAL_CODE = "driver_referral_code"
        private const val KEY_REFERRALS_COUNT = "driver_referrals_count"
        private const val KEY_BONUS_DAYS = "driver_bonus_days"
    }
}
