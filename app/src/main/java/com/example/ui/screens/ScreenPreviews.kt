package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.data.EngineMode
import com.example.data.GigPlatform
import com.example.data.ProfitRulesConfig
import com.example.data.RideLogEntity
import com.example.data.ZoneTagEntity
import com.example.data.ZoneType
import com.example.ui.CoPilotUiState
import com.example.ui.i18n.BilingualStrings
import com.example.ui.theme.MyApplicationTheme

private fun previewUiState(): CoPilotUiState {
    val now = 1_765_000_000_000L
    return CoPilotUiState(
        engineRunning = true,
        engineMode = EngineMode.TURBO_AUTO_ACCEPT,
        enabledPlatforms = setOf(
            GigPlatform.UBER.id,
            GigPlatform.OLA.id,
            GigPlatform.RAPIDO.id,
            GigPlatform.SWIGGY.id
        ),
        profitRules = ProfitRulesConfig(
            minPayoutRupees = 120,
            minTrueRatePerKm = 15,
            maxPickupDistanceKm = 1.5f,
            dailyAutoAcceptLimit = 25
        ),
        zoneTags = listOf(
            ZoneTagEntity(id = 1, name = "Benz Circle", zoneType = ZoneType.PREFERRED.name),
            ZoneTagEntity(id = 2, name = "Railway Station", zoneType = ZoneType.PREFERRED.name),
            ZoneTagEntity(id = 3, name = "Auto Nagar", zoneType = ZoneType.BLOCKED.name),
            ZoneTagEntity(id = 4, name = "Gollapudi Bypass", zoneType = ZoneType.BLOCKED.name)
        ),
        rideLogs = listOf(
            RideLogEntity(
                id = 1,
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
                id = 2,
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
            )
        ),
        accessibilityGranted = true,
        overlayGranted = true,
        batteryBypassGranted = true
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0C, widthDp = 412, heightDp = 915)
@Composable
fun HomeScreenPreview() {
    MyApplicationTheme {
        HomeScreen(
            state = previewUiState(),
            strings = BilingualStrings.english,
            onSelectPreset = {},
            onToggleEngine = {},
            onSelectMode = {},
            onTogglePlatform = {},
            onToggleAutoPause = {},
            onResumePausedApps = {},
            onResetAntiBanCooldown = {},
            onSimulateRide = {},
            onRefreshPermissions = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0C, widthDp = 412, heightDp = 915)
@Composable
fun ProfitRulesScreenPreview() {
    MyApplicationTheme {
        ProfitRulesScreen(
            state = previewUiState(),
            strings = BilingualStrings.english,
            onSelectPreset = {},
            onMinPayoutChanged = {},
            onMinTrueRateChanged = {},
            onMaxPickupKmChanged = {},
            onDailyAutoAcceptLimitChanged = {},
            onAddZoneTag = { _, _ -> },
            onRemoveZoneTag = {},
            onToggleTtsVoice = {},
            onToggleFakeUpiVerifier = {},
            onTestRideVoice = {},
            onTestUpiVoice = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0C, widthDp = 412, heightDp = 915)
@Composable
fun HisaabScreenPreview() {
    MyApplicationTheme {
        HisaabScreen(
            state = previewUiState(),
            strings = BilingualStrings.english,
            onFilterSelected = {},
            onSimulateNewRide = {},
            onClearHistory = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0C, widthDp = 412, heightDp = 915)
@Composable
fun PlanReferScreenPreview() {
    MyApplicationTheme {
        PlanReferScreen(
            state = previewUiState(),
            strings = BilingualStrings.english,
            onVerifyPhoneOtp = {},
            onActivatePlan = {},
            onSimulateReferralReward = {}
        )
    }
}
