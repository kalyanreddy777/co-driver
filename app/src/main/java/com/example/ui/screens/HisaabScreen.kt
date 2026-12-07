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
import com.example.data.GigPlatform
import com.example.data.RideLogEntity
import com.example.ui.CoPilotUiState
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
    state: CoPilotUiState
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("rides_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Top Summary Card: Today's Real Profit (₹) & Accepted Rides Count
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("today_profit_summary_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
                border = BorderStroke(1.dp, CockpitStroke)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "TODAY'S REAL PROFIT",
                            style = MaterialTheme.typography.labelMedium,
                            color = SunlightTextMuted
                        )
                        Text(
                            text = "₹${state.todayProfitRupees}",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 30.sp,
                            color = SunlightTextPrimary,
                            modifier = Modifier.testTag("today_profit_amount")
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "ACCEPTED RIDES",
                            style = MaterialTheme.typography.labelMedium,
                            color = SunlightTextMuted
                        )
                        Text(
                            text = "${state.todayAcceptedCount}",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 30.sp,
                            color = SunlightTextPrimary,
                            modifier = Modifier.testTag("today_accepted_count")
                        )
                    }
                }
            }
        }

        // 2. Today's Real Ride List or Clean Empty State
        if (state.todayRideLogs.isEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("empty_rides_state"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
                    border = BorderStroke(1.dp, CockpitStroke)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "No rides recorded today",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = SunlightTextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Accepted and skipped rides will appear here",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SunlightTextMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(state.todayRideLogs, key = { it.id }) { log ->
                RideLogRowCard(log = log)
            }
        }
    }
}

@Composable
private fun RideLogRowCard(log: RideLogEntity) {
    val platformName = GigPlatform.fromId(log.platformId)?.displayName ?: log.platformId
    val timeFormatter = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val timeString = remember(log.timestampMillis) {
        timeFormatter.format(Date(log.timestampMillis))
    }
    val totalDistanceKm = (log.pickupKm + log.dropKm).coerceAtLeast(0f)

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
                        text = platformName,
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
                            width = 1.dp,
                            color = if (log.accepted) SunlightTextPrimary else CockpitStroke,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (log.accepted) "ACCEPTED" else "SKIPPED",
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
                Text(
                    text = "₹${log.fareRupees}",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    color = SunlightTextPrimary
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (totalDistanceKm > 0f) {
                        Text(
                            text = String.format(Locale.US, "%.1f km", totalDistanceKm),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SunlightTextSecondary
                        )
                    }
                    if (log.trueRatePerKm > 0f) {
                        Text(
                            text = String.format(Locale.US, "₹%.1f/km", log.trueRatePerKm),
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = if (log.accepted) SunlightTextPrimary else SunlightTextSecondary
                        )
                    }
                }
            }
        }
    }
}
