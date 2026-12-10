package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.data.GigPlatform
import com.example.data.RideLogEntity
import com.example.ui.CoPilotUiState
import com.example.ui.theme.MyApplicationTheme

private fun previewUiState(engineRunning: Boolean = true): CoPilotUiState {
    val now = System.currentTimeMillis()
    return CoPilotUiState(
        engineRunning = engineRunning,
        minPayoutRupees = 120,
        accessibilityGranted = true,
        todayProfitRupees = 160,
        todayAcceptedCount = 1,
        todayRideLogs = listOf(
            RideLogEntity(
                id = 1,
                platformId = GigPlatform.RAPIDO.id,
                fareRupees = 160,
                pickupKm = 0.6f,
                dropKm = 7.4f,
                trueRatePerKm = 20.0f,
                dropZoneName = "Madhapur",
                accepted = true,
                statusCode = "AUTO_ACCEPTED",
                fuelSavedRupees = 0,
                timestampMillis = now - 14 * 60 * 1000L
            )
        )
    )
}

@Preview(name = "Home - Narrow 360dp", showBackground = true, backgroundColor = 0xFFF7F8F4, widthDp = 360, heightDp = 800)
@Composable
fun HomeScreenNarrowPreview() {
    MyApplicationTheme {
        HomeScreen(
            state = previewUiState(engineRunning = false),
            onToggleEngine = {},
            onMinPayoutChanged = {},
            setupPending = true
        )
    }
}

@Preview(name = "Home - 540dp Phone", showBackground = true, backgroundColor = 0xFFF7F8F4, widthDp = 540, heightDp = 960)
@Composable
fun HomeScreenPreview() {
    MyApplicationTheme {
        HomeScreen(
            state = previewUiState(engineRunning = true),
            onToggleEngine = {},
            onMinPayoutChanged = {}
        )
    }
}

@Preview(name = "Home - Large 840dp", showBackground = true, backgroundColor = 0xFFF7F8F4, widthDp = 840, heightDp = 1100)
@Composable
fun HomeScreenLargePreview() {
    MyApplicationTheme {
        HomeScreen(
            state = previewUiState(engineRunning = true),
            onToggleEngine = {},
            onMinPayoutChanged = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF7F8F4, widthDp = 412, heightDp = 915)
@Composable
fun RidesScreenPreview() {
    MyApplicationTheme {
        HisaabScreen(state = previewUiState())
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF7F8F4, widthDp = 412, heightDp = 915)
@Composable
fun PaymentScreenPreview() {
    MyApplicationTheme {
        PlanReferScreen(
            state = previewUiState(),
            onActivatePlan = {}
        )
    }
}
