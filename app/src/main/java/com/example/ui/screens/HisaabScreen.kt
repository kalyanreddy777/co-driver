package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.GigPlatform
import com.example.data.RideLogEntity
import com.example.ui.CoPilotUiState
import com.example.ui.components.AnimatedCounterText
import com.example.ui.components.RideStatusMapper
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DarkBorder
import com.example.ui.theme.DarkCard
import com.example.ui.theme.InterFamily
import com.example.ui.theme.LimePrimary
import com.example.ui.theme.MainBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextOnDarkMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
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
            .background(MainBg)
            .testTag("rides_screen_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Today's rides",
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Real logged offers and confirmed earnings",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        // 1. Dark Summary Hero Card: Today's Real Earnings (Lime) & Confirmed Accepted Count
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("today_profit_summary_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = DarkCard),
                border = BorderStroke(1.dp, DarkBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Today's earnings",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextOnDarkMuted,
                            maxLines = 1
                        )
                        AnimatedCounterText(
                            valueText = "₹${state.todayProfitRupees}",
                            color = LimePrimary,
                            fontSize = 30.sp,
                            modifier = Modifier.testTag("today_profit_amount")
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Accepted rides",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextOnDarkMuted,
                            maxLines = 1
                        )
                        AnimatedCounterText(
                            valueText = "${state.todayAcceptedCount}",
                            color = CardWhite,
                            fontSize = 30.sp,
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
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = CardWhite),
                    border = BorderStroke(1.dp, SubtleBorder)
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
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Detected offers from Rapido, Uber & Ola will appear here",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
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
    val statusStyle = remember(log.accepted, log.statusCode) {
        RideStatusMapper.resolve(log)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ride_log_card_${log.id}"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = DarkCard),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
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
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = CardWhite.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = platformName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = CardWhite,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = timeString,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextOnDarkMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(statusStyle.containerColor)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .testTag("ride_log_status_${log.id}")
                ) {
                    Text(
                        text = statusStyle.kind.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusStyle.textColor,
                        maxLines = 1,
                        softWrap = false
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
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    color = if (log.accepted) LimePrimary else CardWhite,
                    maxLines = 1,
                    softWrap = false
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (totalDistanceKm > 0f) {
                        Text(
                            text = String.format(Locale.US, "%.1f km", totalDistanceKm),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextOnDarkMuted,
                            maxLines = 1
                        )
                    }
                    if (log.trueRatePerKm > 0f) {
                        Text(
                            text = String.format(Locale.US, "₹%.1f/km", log.trueRatePerKm),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (log.accepted) LimePrimary else CardWhite,
                            maxLines = 1
                        )
                    }
                }
            }

            if (log.dropZoneName.isNotBlank() && log.dropZoneName != "—") {
                Text(
                    text = log.dropZoneName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextOnDarkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
