package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppLanguage
import com.example.data.GigPlatform
import com.example.data.RideLogEntity
import com.example.ui.CoPilotUiState
import com.example.ui.HisaabFilter
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.CockpitCardBg
import com.example.ui.theme.CockpitCardElevated
import com.example.ui.theme.CockpitStroke
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SunlightTextMuted
import com.example.ui.theme.SunlightTextPrimary
import com.example.ui.theme.SunlightTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HisaabScreen(
    state: CoPilotUiState,
    strings: AppStrings,
    onFilterSelected: (HisaabFilter) -> Unit,
    onSimulateNewRide: () -> Unit,
    onClearHistory: () -> Unit
) {
    val acceptedLogs = remember(state.rideLogs) { state.rideLogs.filter { it.accepted } }
    val skippedLogs = remember(state.rideLogs) { state.rideLogs.filter { !it.accepted } }
    val totalEarnings = remember(acceptedLogs) { acceptedLogs.sumOf { it.fareRupees } }
    val totalFuelSaved = remember(skippedLogs) { skippedLogs.sumOf { it.fuelSavedRupees } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("hisaab_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Minimalist 3-Column Summary Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MinimalSummaryCard(
                    modifier = Modifier.weight(1f),
                    label = strings.acceptedRidesCard,
                    value = "${acceptedLogs.size}"
                )
                MinimalSummaryCard(
                    modifier = Modifier.weight(1f),
                    label = strings.estEarningsCard,
                    value = "₹$totalEarnings"
                )
                MinimalSummaryCard(
                    modifier = Modifier.weight(1f),
                    label = strings.fuelSavedSubtext,
                    value = "₹$totalFuelSaved"
                )
            }
        }

        // 2. Clean Scrollable List of Today's Activity
        if (state.rideLogs.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
                    border = BorderStroke(1.dp, CockpitStroke)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = strings.emptyLedgerTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = SunlightTextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = strings.emptyLedgerSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SunlightTextMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(state.rideLogs, key = { it.id }) { log ->
                MinimalRideLogCard(
                    log = log,
                    language = state.language,
                    strings = strings
                )
            }
        }
    }
}

@Composable
private fun MinimalSummaryCard(
    modifier: Modifier = Modifier,
    label: String,
    value: String
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
        border = BorderStroke(1.dp, CockpitStroke)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = SunlightTextMuted,
                maxLines = 1
            )
            Text(
                text = value,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 20.sp,
                color = SunlightTextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MinimalRideLogCard(
    log: RideLogEntity,
    language: AppLanguage,
    strings: AppStrings
) {
    val platform = GigPlatform.entries.firstOrNull { it.id == log.platformId } ?: GigPlatform.UBER
    val timeFormatter = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val timeString = remember(log.timestampMillis) {
        timeFormatter.format(Date(log.timestampMillis))
    }

    val statusText = when (log.statusCode) {
        "AUTO_ACCEPTED" -> strings.badgeAutoAccepted
        "SAFE_ALERT_MATCH" -> strings.badgeSafeAlertMatch
        "SKIPPED_LOW_RATE" -> strings.badgeSkippedLowRate
        "SKIPPED_LOW_PAYOUT" -> strings.badgeSkippedLowPayout
        "SKIPPED_FAR_PICKUP" -> strings.badgeSkippedFarPickup
        "SKIPPED_DEAD_ZONE" -> strings.badgeSkippedDeadZone
        else -> if (log.accepted) strings.badgeAutoAccepted else strings.badgeSkippedLowRate
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ride_log_card_${log.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
        border = BorderStroke(1.dp, CockpitStroke)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (language == AppLanguage.TELUGU) platform.teluguName else platform.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = SunlightTextPrimary
                    )
                    Text(
                        text = "• $timeString",
                        style = MaterialTheme.typography.labelMedium,
                        color = SunlightTextMuted
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (log.accepted) SunlightTextPrimary else CockpitCardElevated)
                        .border(
                            1.dp,
                            if (log.accepted) SunlightTextPrimary else CockpitStroke,
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (log.accepted) ObsidianBg else SunlightTextSecondary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "₹${log.fareRupees}",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        color = SunlightTextPrimary
                    )
                    Text(
                        text = String.format(strings.pickupDropFormat, log.pickupKm, log.dropKm),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SunlightTextMuted
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = String.format("₹%.1f/km", log.trueRatePerKm),
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = if (log.accepted) SunlightTextPrimary else SunlightTextSecondary
                    )
                    Text(
                        text = log.dropZoneName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SunlightTextMuted
                    )
                }
            }
        }
    }
}
