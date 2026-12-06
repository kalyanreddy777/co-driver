package com.example.ui

import android.app.Application
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AntiBanShieldState
import com.example.data.AppLanguage
import com.example.data.CoPilotRepository
import com.example.data.EngineMode
import com.example.data.GigPlatform
import com.example.data.ProfitRulesConfig
import com.example.data.RideLogEntity
import com.example.data.UserProfileState
import com.example.data.VehiclePreset
import com.example.data.ZoneTagEntity
import com.example.data.ZoneType
import com.example.service.FloatingOverlayService
import com.example.service.RideAccessibilityService
import com.example.service.VoiceAnnouncer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class HisaabFilter {
    ALL,
    ACCEPTED,
    SKIPPED
}

data class LiveHudAlert(
    val title: String,
    val subtitle: String,
    val isPositive: Boolean,
    val rateText: String
)

data class CoPilotUiState(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val selectedPreset: VehiclePreset = VehiclePreset.AUTO_DRIVER,
    val engineRunning: Boolean = true,
    val engineMode: EngineMode = EngineMode.TURBO_AUTO_ACCEPT,
    val enabledPlatforms: Set<String> = emptySet(),
    val selectedPackageNames: Set<String> = emptySet(),
    val autoPauseOtherApps: Boolean = true,
    val antiBanState: AntiBanShieldState = AntiBanShieldState(),
    val profitRules: ProfitRulesConfig = ProfitRulesConfig(),
    val userProfile: UserProfileState = UserProfileState(),
    val zoneTags: List<ZoneTagEntity> = emptyList(),
    val rideLogs: List<RideLogEntity> = emptyList(),
    val hisaabFilter: HisaabFilter = HisaabFilter.ALL,
    val countdownText: String = "02d 23h 59m",
    val liveHudAlert: LiveHudAlert? = null,
    val accessibilityGranted: Boolean = false,
    val overlayGranted: Boolean = false,
    val batteryBypassGranted: Boolean = false
)

class CoPilotViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {

    private val repository = CoPilotRepository(application)
    private val voiceAnnouncer = VoiceAnnouncer(application)

    private val _hisaabFilter = MutableStateFlow(HisaabFilter.ALL)
    private val _countdownText = MutableStateFlow("02d 23h 58m")
    private val _liveHudAlert = MutableStateFlow<LiveHudAlert?>(null)

    private val _permissionState = MutableStateFlow(Triple(false, false, false))
    val permissionState = _permissionState.asStateFlow()

    val uiState: StateFlow<CoPilotUiState> = combine(
        repository.selectedPreset,
        repository.engineRunning,
        repository.engineMode,
        repository.enabledPlatforms,
        repository.autoPauseOtherApps,
        repository.antiBanState,
        repository.profitRules,
        repository.userProfile,
        repository.zoneTags,
        repository.rideLogs,
        _hisaabFilter,
        _countdownText,
        _liveHudAlert,
        _permissionState
    ) { args: Array<Any?> ->
        @Suppress("UNCHECKED_CAST")
        val enabledIds = args[3] as Set<String>
        @Suppress("UNCHECKED_CAST")
        val perms = args[13] as Triple<Boolean, Boolean, Boolean>
        val selectedPkgs = enabledIds.mapNotNull { id -> GigPlatform.fromId(id)?.packageName }.toSet()

        CoPilotUiState(
            language = AppLanguage.ENGLISH,
            selectedPreset = args[0] as VehiclePreset,
            engineRunning = args[1] as Boolean,
            engineMode = args[2] as EngineMode,
            enabledPlatforms = enabledIds,
            selectedPackageNames = selectedPkgs,
            autoPauseOtherApps = args[4] as Boolean,
            antiBanState = args[5] as AntiBanShieldState,
            profitRules = args[6] as ProfitRulesConfig,
            userProfile = args[7] as UserProfileState,
            zoneTags = args[8] as List<ZoneTagEntity>,
            rideLogs = args[9] as List<RideLogEntity>,
            hisaabFilter = args[10] as HisaabFilter,
            countdownText = args[11] as String,
            liveHudAlert = args[12] as LiveHudAlert?,
            accessibilityGranted = perms.first,
            overlayGranted = perms.second,
            batteryBypassGranted = perms.third
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CoPilotUiState()
    )

    init {
        viewModelScope.launch {
            repository.seedInitialDataIfNeeded()
        }
        syncActiveEngineServices(
            running = repository.engineRunning.value,
            packages = repository.getSelectedPackageNames(),
            autoPause = repository.autoPauseOtherApps.value
        )
        refreshSystemPermissions()
        startSubscriptionCountdownTicker()
    }

    private fun syncActiveEngineServices(
        running: Boolean,
        packages: Set<String>,
        autoPause: Boolean
    ) {
        val activeTripPlatformId = repository.antiBanState.value.activeTripPlatformId
        val activeTripPkg = GigPlatform.entries.firstOrNull { it.id == activeTripPlatformId }?.packageName

        RideAccessibilityService.updateActiveBinding(
            engineRunning = running,
            selectedPackages = packages,
            autoPauseOthers = autoPause,
            activeTripPackage = activeTripPkg
        )

        val ctx = getApplication<Application>()
        try {
            val serviceIntent = Intent(ctx, FloatingOverlayService::class.java).apply {
                putExtra(FloatingOverlayService.EXTRA_OVERLAY_ACTION, FloatingOverlayService.ACTION_START_HUD)
                putStringArrayListExtra(
                    FloatingOverlayService.EXTRA_ACTIVE_PACKAGES,
                    ArrayList(packages)
                )
            }
            if (running) {
                ctx.startService(serviceIntent)
            } else {
                ctx.stopService(serviceIntent)
            }
        } catch (_: Exception) {
            // Safe service sync
        }
    }

    fun refreshSystemPermissions() {
        val ctx = getApplication<Application>()
        val overlayOk = try { Settings.canDrawOverlays(ctx) } catch (_: Exception) { false }
        val batteryOk = try {
            ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        } catch (_: Exception) { false }
        val accOk = RideAccessibilityService.isServiceActive || try {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.contains(ctx.packageName, ignoreCase = true) == true
        } catch (_: Exception) { false }
        _permissionState.value = Triple(accOk, overlayOk, batteryOk)
    }

    fun selectVehiclePreset(preset: VehiclePreset) {
        repository.applyVehiclePreset(preset)
        val speech = voiceAnnouncer.announcePresetSelected(preset)
        _liveHudAlert.value = LiveHudAlert(
            title = "${preset.titleEn} Preset Applied",
            subtitle = speech,
            isPositive = true,
            rateText = "₹${preset.minRatePerKm}/km"
        )
    }

    fun speakScreenHelp(tabIndex: Int) {
        val speech = voiceAnnouncer.speakScreenGuide(tabIndex)
        _liveHudAlert.value = LiveHudAlert(
            title = "Telugu Voice Guide",
            subtitle = speech,
            isPositive = true,
            rateText = "TELUGU"
        )
    }

    fun toggleEngineRunning() {
        val next = !repository.engineRunning.value
        repository.setEngineRunning(next)
        voiceAnnouncer.announceEngineToggle(next)
        syncActiveEngineServices(
            running = next,
            packages = repository.getSelectedPackageNames(),
            autoPause = repository.autoPauseOtherApps.value
        )
    }

    fun setEngineMode(mode: EngineMode) {
        repository.setEngineMode(mode)
        voiceAnnouncer.announceModeChange(isAutoAccept = mode == EngineMode.TURBO_AUTO_ACCEPT)
    }

    fun togglePlatform(platformId: String) {
        repository.togglePlatform(platformId)
        syncActiveEngineServices(
            running = repository.engineRunning.value,
            packages = repository.getSelectedPackageNames(),
            autoPause = repository.autoPauseOtherApps.value
        )
    }

    fun setAutoPauseOtherApps(enabled: Boolean) {
        repository.setAutoPauseOtherApps(enabled)
        syncActiveEngineServices(
            running = repository.engineRunning.value,
            packages = repository.getSelectedPackageNames(),
            autoPause = enabled
        )
    }

    fun resumeAllPlatformsAfterTrip() {
        repository.clearActiveTripPause()
        RideAccessibilityService.clearAutoPausedTrip()
        syncActiveEngineServices(
            running = repository.engineRunning.value,
            packages = repository.getSelectedPackageNames(),
            autoPause = repository.autoPauseOtherApps.value
        )
    }

    fun resetAntiBanCooldown() {
        repository.resetAntiBanCooldown()
    }

    fun updateMinPayout(value: Int) {
        val clamped = value.coerceIn(20, 500)
        repository.updateProfitRules(minPayout = clamped)
    }

    fun updateMinTrueRate(value: Int) {
        val clamped = value.coerceIn(5, 30)
        repository.updateProfitRules(minTrueRate = clamped)
    }

    fun updateMaxPickupKm(value: Float) {
        val clamped = value.coerceIn(0.5f, 5.0f)
        repository.updateProfitRules(maxPickupKm = clamped)
    }

    fun updateDailyAutoAcceptLimit(value: Int) {
        val clamped = value.coerceIn(5, 100)
        repository.updateProfitRules(dailyLimit = clamped)
    }

    fun setTtsVoiceEnabled(enabled: Boolean) {
        repository.updateProfitRules(ttsEnabled = enabled)
    }

    fun setFakeUpiVerifierEnabled(enabled: Boolean) {
        repository.updateProfitRules(fakeUpiEnabled = enabled)
    }

    fun addZoneTag(name: String, type: ZoneType) {
        viewModelScope.launch {
            repository.addZoneTag(name, type)
        }
    }

    fun removeZoneTag(id: Long) {
        viewModelScope.launch {
            repository.removeZoneTag(id)
        }
    }

    fun setHisaabFilter(filter: HisaabFilter) {
        _hisaabFilter.value = filter
    }

    fun clearRideHistory() {
        viewModelScope.launch {
            repository.clearRideHistory()
        }
    }

    fun simulateRideAndAnnounce(forceProfitable: Boolean? = null) {
        viewModelScope.launch {
            val currentZones = uiState.value.zoneTags
            val currentMode = uiState.value.engineMode
            val log = repository.simulateIncomingRideEvaluation(currentZones, forceProfitable)
            val speech = voiceAnnouncer.announceRideDecision(
                log = log,
                mode = currentMode,
                enabled = uiState.value.profitRules.ttsVoiceEnabled
            )

            syncActiveEngineServices(
                running = repository.engineRunning.value,
                packages = repository.getSelectedPackageNames(),
                autoPause = repository.autoPauseOtherApps.value
            )

            val rateInt = log.trueRatePerKm.toInt()
            val pillLabel = if (log.accepted) {
                "ACCEPTED ₹${log.fareRupees} (₹$rateInt/km)"
            } else {
                "SKIPPED - LOW ₹/KM"
            }

            val ctx = getApplication<Application>()
            runCatching {
                val pillIntent = Intent(ctx, FloatingOverlayService::class.java).apply {
                    putExtra(FloatingOverlayService.EXTRA_OVERLAY_ACTION, FloatingOverlayService.ACTION_SHOW_PROFIT_BANNER)
                    putExtra(FloatingOverlayService.EXTRA_RATE_PER_KM, log.trueRatePerKm)
                    putExtra(FloatingOverlayService.EXTRA_FARE_RUPEES, log.fareRupees)
                    putExtra(FloatingOverlayService.EXTRA_IS_PROFITABLE, log.accepted)
                    putExtra(FloatingOverlayService.EXTRA_STATUS_LABEL, pillLabel)
                }
                ctx.startService(pillIntent)
            }

            _liveHudAlert.value = LiveHudAlert(
                title = pillLabel,
                subtitle = speech,
                isPositive = log.accepted,
                rateText = "₹$rateInt/km"
            )
        }
    }

    fun triggerUpiVoiceVerificationTest() {
        val speech = voiceAnnouncer.announceUpiVerification(
            amountRupees = 185,
            appName = "PhonePe"
        )
        _liveHudAlert.value = LiveHudAlert(
            title = "UPI VERIFIED: ₹185 (PhonePe)",
            subtitle = speech,
            isPositive = true,
            rateText = "₹185 UPI"
        )
    }

    fun dismissLiveHudAlert() {
        _liveHudAlert.value = null
    }

    fun verifyPhoneOtp(phone: String) {
        repository.verifyPhoneOtp(phone)
    }

    fun activatePass(planType: String) {
        repository.activateSubscriptionPlan(planType)
        val isDaily10 = planType == "DAILY_10"
        voiceAnnouncer.announcePassActivated(isDaily10 = isDaily10)
        _liveHudAlert.value = LiveHudAlert(
            title = "Pass Activated",
            subtitle = if (isDaily10) "24-Hour Daily Pass (₹10) is now active." else "30-Day Pro Pass (₹99) is now active.",
            isPositive = true,
            rateText = if (isDaily10) "₹10 PASS" else "₹99 PASS"
        )
    }

    fun simulateReferralReward() {
        repository.applyReferralReward()
    }

    private fun startSubscriptionCountdownTicker() {
        viewModelScope.launch {
            while (isActive) {
                val expiry = repository.userProfile.value.subscriptionExpiryMillis
                val diff = (expiry - System.currentTimeMillis()).coerceAtLeast(0L)
                val totalSeconds = diff / 1000L
                val days = totalSeconds / 86400L
                val hours = (totalSeconds % 86400L) / 3600L
                val minutes = (totalSeconds % 3600L) / 60L
                _countdownText.value = String.format("%02dd %02dh %02dm", days, hours, minutes)
                delay(1000L)
            }
        }
    }

    override fun onCleared() {
        voiceAnnouncer.shutdown()
        super.onCleared()
    }
}
