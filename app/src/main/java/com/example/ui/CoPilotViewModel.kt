package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CoPilotRepository
import com.example.data.RideLogEntity
import com.example.data.UserProfileState
import com.example.service.AppUpdateManager
import com.example.service.DiagnosticSnapshot
import com.example.service.DownloadUpdateResult
import com.example.service.EngineKeepAliveService
import com.example.service.InstallLaunchResult
import com.example.service.RideAccessibilityService
import com.example.service.SetupHelper
import com.example.service.UpdateNotificationPayload
import com.example.service.VoiceAnnouncer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import java.util.Locale

data class CoPilotUiState(
    val engineRunning: Boolean = false,
    val minPayoutRupees: Int = CoPilotRepository.DEFAULT_MIN_PAYOUT,
    val autoAcceptEnabled: Boolean = CoPilotRepository.DEFAULT_AUTO_ACCEPT_ENABLED,
    val accessibilityGranted: Boolean = false,
    val todayRideLogs: List<RideLogEntity> = emptyList(),
    val todayProfitRupees: Int = 0,
    val todayAcceptedCount: Int = 0,
    val userProfile: UserProfileState = UserProfileState(),
    val countdownText: String = "",
    val diagnostic: DiagnosticSnapshot = DiagnosticSnapshot()
)

class CoPilotViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {

    private val repository = CoPilotRepository(application)
    private val voiceAnnouncer = VoiceAnnouncer(application)

    private val _accessibilityGranted = MutableStateFlow(false)
    private val _countdownText = MutableStateFlow("")
    private val _updateState = MutableStateFlow(AppUpdateUiState())
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()

    private var downloadJob: Job? = null

    val uiState: StateFlow<CoPilotUiState> = combine(
        repository.engineRunning,
        repository.minPayoutRupees,
        repository.autoAcceptEnabled,
        _accessibilityGranted,
        repository.rideLogs,
        repository.userProfile,
        _countdownText,
        RideAccessibilityService.diagnostics,
        RideAccessibilityService.serviceRunning,
        RideAccessibilityService.engineActive
    ) { args: Array<Any?> ->
        val prefRunning = args[0] as Boolean
        val minPayout = args[1] as Int
        val autoAccept = args[2] as Boolean
        val accGranted = args[3] as Boolean
        @Suppress("UNCHECKED_CAST")
        val allLogs = args[4] as List<RideLogEntity>
        val profile = args[5] as UserProfileState
        val countdown = args[6] as String
        val diagnostic = args[7] as DiagnosticSnapshot
        val serviceConnected = args[8] as Boolean
        val serviceEngineActive = args[9] as Boolean

        val actualEngineRunning = prefRunning && serviceEngineActive && serviceConnected && accGranted
        val todayStart = startOfTodayMillis()
        val todayLogs = allLogs.filter { it.timestampMillis >= todayStart }
        val acceptedToday = todayLogs.filter { it.accepted }

        CoPilotUiState(
            engineRunning = actualEngineRunning,
            minPayoutRupees = minPayout,
            autoAcceptEnabled = autoAccept,
            accessibilityGranted = accGranted && serviceConnected,
            todayRideLogs = todayLogs,
            todayProfitRupees = acceptedToday.sumOf { it.fareRupees },
            todayAcceptedCount = acceptedToday.size,
            userProfile = profile,
            countdownText = countdown,
            diagnostic = diagnostic
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CoPilotUiState()
    )

    init {
        refreshSystemPermissions()
        syncActiveEngineService(repository.engineRunning.value && _accessibilityGranted.value)
        RideAccessibilityService.updateMinFare(repository.minPayoutRupees.value)
        RideAccessibilityService.updateAutoAcceptEnabled(repository.autoAcceptEnabled.value)
        startSubscriptionCountdownTicker()
        checkForAppUpdate()
    }

    private fun checkForAppUpdate() {
        viewModelScope.launch {
            val info = AppUpdateManager.checkForUpdate(getApplication())
            if (info != null) {
                _updateState.update { current ->
                    if (current.dismissedForSession) current
                    else current.copy(availableUpdate = info)
                }
            }
        }
    }

    fun openUpdateFromNotification(payload: UpdateNotificationPayload) {
        _updateState.update { it.copy(dismissedForSession = false, errorMessage = null) }
        viewModelScope.launch {
            val info = AppUpdateManager.checkForUpdate(getApplication())
            if (info != null) {
                _updateState.update {
                    it.copy(
                        availableUpdate = info,
                        dismissedForSession = false
                    )
                }
            }
        }
    }

    fun startAppUpdateDownload() {
        val current = _updateState.value
        val info = current.availableUpdate ?: return
        if (current.isDownloading || AppUpdateManager.isDownloadActive()) return

        downloadJob = viewModelScope.launch {
            _updateState.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = null,
                    errorMessage = null,
                    needsUnknownAppsPermission = false
                )
            }

            when (
                val result = AppUpdateManager.downloadApk(
                    context = getApplication(),
                    info = info,
                    onProgress = { progress ->
                        _updateState.update { it.copy(downloadProgress = progress) }
                    }
                )
            ) {
                is DownloadUpdateResult.ReadyToInstall -> {
                    _updateState.update {
                        it.copy(
                            isDownloading = false,
                            downloadProgress = 1f,
                            downloadedApkPath = result.apkFile.absolutePath,
                            errorMessage = null
                        )
                    }
                    installDownloadedApk()
                }
                is DownloadUpdateResult.Failed -> {
                    _updateState.update {
                        it.copy(
                            isDownloading = false,
                            downloadProgress = null,
                            errorMessage = result.message
                        )
                    }
                }
                DownloadUpdateResult.Cancelled -> {
                    _updateState.update {
                        it.copy(
                            isDownloading = false,
                            downloadProgress = null
                        )
                    }
                }
            }
        }
    }

    fun installDownloadedApk() {
        val path = _updateState.value.downloadedApkPath ?: return
        val file = File(path)
        if (!file.exists()) {
            _updateState.update {
                it.copy(
                    downloadedApkPath = null,
                    errorMessage = "Update file missing. Please download again."
                )
            }
            return
        }

        when (AppUpdateManager.launchPackageInstaller(getApplication(), file)) {
            InstallLaunchResult.LAUNCHED -> {
                _updateState.update {
                    it.copy(
                        needsUnknownAppsPermission = false,
                        errorMessage = null
                    )
                }
            }
            InstallLaunchResult.NEEDS_UNKNOWN_APPS_PERMISSION -> {
                _updateState.update {
                    it.copy(
                        needsUnknownAppsPermission = true,
                        errorMessage = null
                    )
                }
            }
            InstallLaunchResult.FAILED -> {
                _updateState.update {
                    it.copy(
                        needsUnknownAppsPermission = false,
                        errorMessage = "Unable to open Android installer."
                    )
                }
            }
        }
    }

    fun resumePendingUpdateInstallIfPermitted() {
        val state = _updateState.value
        val path = state.downloadedApkPath ?: return
        if (!state.needsUnknownAppsPermission) return
        val ctx = getApplication<Application>()
        if (ctx.packageManager.canRequestPackageInstalls() && File(path).exists()) {
            installDownloadedApk()
        }
    }

    fun dismissUpdatePopup() {
        downloadJob?.cancel()
        downloadJob = null
        AppUpdateManager.cancelActiveDownload(getApplication())
        _updateState.update {
            it.copy(
                dismissedForSession = true,
                isDownloading = false,
                downloadProgress = null
            )
        }
    }

    private fun syncActiveEngineService(running: Boolean) {
        RideAccessibilityService.updateActiveBinding(
            engineRunning = running,
            selectedPackages = repository.getSelectedPackageNames(),
            autoPauseOthers = false,
            activeTripPackage = null
        )

        val ctx = getApplication<Application>()
        val keepAliveIntent = Intent(ctx, EngineKeepAliveService::class.java)
        try {
            if (running && !EngineKeepAliveService.isRunning) {
                ContextCompat.startForegroundService(ctx, keepAliveIntent)
            } else if (!running && EngineKeepAliveService.isRunning) {
                ctx.stopService(keepAliveIntent)
            }
        } catch (_: Exception) {
            // Accessibility service still runs even if foreground notification cannot start right now.
        }
    }

    fun refreshSystemPermissions() {
        val ctx = getApplication<Application>()
        val accSettingEnabled = SetupHelper.isAccessibilityEnabled(ctx)
        _accessibilityGranted.value = accSettingEnabled
        val serviceBound = RideAccessibilityService.isServiceActive
        if (!accSettingEnabled && repository.engineRunning.value) {
            repository.setEngineRunning(false)
            syncActiveEngineService(false)
        } else if (accSettingEnabled && serviceBound && repository.engineRunning.value && !RideAccessibilityService.isEngineRunning) {
            syncActiveEngineService(true)
        }
    }

    fun toggleEngineRunning() {
        val ctx = getApplication<Application>()
        val accSettingEnabled = SetupHelper.isAccessibilityEnabled(ctx)
        _accessibilityGranted.value = accSettingEnabled
        val serviceBound = RideAccessibilityService.isServiceActive && accSettingEnabled
        if (!serviceBound) {
            if (repository.engineRunning.value) {
                repository.setEngineRunning(false)
                syncActiveEngineService(false)
            }
            return
        }

        val currentActualRunning = repository.engineRunning.value && RideAccessibilityService.isEngineRunning
        val next = !currentActualRunning
        repository.setEngineRunning(next)
        syncActiveEngineService(next)
        voiceAnnouncer.announceEngineToggle(next)
    }

    fun updateMinPayout(amount: Int) {
        val clamped = repository.setMinPayoutRupees(amount)
        RideAccessibilityService.updateMinFare(clamped)
    }

    fun setAutoAcceptEnabled(enabled: Boolean) {
        repository.setAutoAcceptEnabled(enabled)
        RideAccessibilityService.updateAutoAcceptEnabled(enabled)
    }

    fun activatePass(planType: String) {
        repository.activateSubscriptionPlan(planType)
        voiceAnnouncer.announcePassActivated(isDaily10 = planType == "DAILY_10")
    }

    fun clearDiagnosticLogs() {
        RideAccessibilityService.clearDiagnostics()
    }

    private fun startOfTodayMillis(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun startSubscriptionCountdownTicker() {
        viewModelScope.launch {
            while (isActive) {
                val expiry = repository.userProfile.value.subscriptionExpiryMillis
                val diff = (expiry - System.currentTimeMillis()).coerceAtLeast(0L)
                _countdownText.value = if (diff > 0L) {
                    val totalSeconds = diff / 1000L
                    val days = totalSeconds / 86400L
                    val hours = (totalSeconds % 86400L) / 3600L
                    val minutes = (totalSeconds % 3600L) / 60L
                    String.format(Locale.US, "%02dd %02dh %02dm", days, hours, minutes)
                } else {
                    ""
                }
                delay(1000L)
            }
        }
    }

    override fun onCleared() {
        voiceAnnouncer.shutdown()
        super.onCleared()
    }
}
