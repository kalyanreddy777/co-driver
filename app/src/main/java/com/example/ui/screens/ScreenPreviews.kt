package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.data.GigPlatform
import com.example.data.RideLogEntity
import com.example.ui.CoPilotUiState
import com.example.ui.theme.MyApplicationTheme

private fun previewUiState(): CoPilotUiState {
    val now = System.currentTimeMillis()
    return CoPilotUiState(
        engineRunning = true,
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
                dropZoneName = "Drop",
                accepted = true,
                statusCode = "AUTO_ACCEPTED",
                fuelSavedRupees = 0,
                timestampMillis = now - 14 * 60 * 1000L
            )
        )
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0C, widthDp = 412, heightDp = 915)
@Composable
fun HomeScreenPreview() {
    MyApplicationTheme {
        HomeScreen(
            state = previewUiState(),
            onToggleEngine = {},
            onMinPayoutChanged = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0C, widthDp = 412, heightDp = 915)
@Composable
fun RidesScreenPreview() {
    MyApplicationTheme {
        HisaabScreen(state = previewUiState())
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF090A0C, widthDp = 412, heightDp = 915)
@Composable
fun PaymentScreenPreview() {
    MyApplicationTheme {
        PlanReferScreen(
            state = previewUiState(),
            onActivatePlan = {}
        )
    }
}
