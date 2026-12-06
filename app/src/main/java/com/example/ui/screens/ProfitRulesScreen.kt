package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.VehiclePreset
import com.example.data.ZoneTagEntity
import com.example.data.ZoneType
import com.example.ui.CoPilotUiState
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.CockpitCardBg
import com.example.ui.theme.CockpitCardElevated
import com.example.ui.theme.CockpitStroke
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SunlightTextMuted
import com.example.ui.theme.SunlightTextPrimary
import com.example.ui.theme.SunlightTextSecondary
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfitRulesScreen(
    state: CoPilotUiState,
    strings: AppStrings,
    onSelectPreset: (VehiclePreset) -> Unit,
    onMinPayoutChanged: (Int) -> Unit,
    onMinTrueRateChanged: (Int) -> Unit,
    onMaxPickupKmChanged: (Float) -> Unit,
    onDailyAutoAcceptLimitChanged: (Int) -> Unit,
    onAddZoneTag: (String, ZoneType) -> Unit,
    onRemoveZoneTag: (Long) -> Unit,
    onToggleTtsVoice: (Boolean) -> Unit,
    onToggleFakeUpiVerifier: (Boolean) -> Unit,
    onTestRideVoice: () -> Unit,
    onTestUpiVoice: () -> Unit
) {
    var zoneInputText by remember { mutableStateOf("") }
    val preferredZones = state.zoneTags.filter { it.zoneType == ZoneType.PREFERRED.name }
    val blockedZones = state.zoneTags.filter { it.zoneType == ZoneType.BLOCKED.name }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("profit_rules_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Minimum Payout (₹20 to ₹500)
        item {
            MinimalRuleStepperCard(
                title = strings.minPayoutTitle,
                subtitle = strings.minPayoutHint,
                readoutText = "₹${state.profitRules.minPayoutRupees}",
                sliderValue = state.profitRules.minPayoutRupees.toFloat(),
                valueRange = 20f..500f,
                steps = 47,
                testTag = "slider_min_payout",
                onDecrement = {
                    onMinPayoutChanged((state.profitRules.minPayoutRupees - 10).coerceAtLeast(20))
                },
                onIncrement = {
                    onMinPayoutChanged((state.profitRules.minPayoutRupees + 10).coerceAtMost(500))
                },
                onValueChange = { onMinPayoutChanged((it / 10f).roundToInt() * 10) }
            )
        }

        // 2. Minimum Rate per Km (₹5/km to ₹30/km)
        item {
            MinimalRuleStepperCard(
                title = strings.minTrueRateTitle,
                subtitle = strings.minTrueRateFormula,
                readoutText = "₹${state.profitRules.minTrueRatePerKm}/km",
                sliderValue = state.profitRules.minTrueRatePerKm.toFloat(),
                valueRange = 5f..30f,
                steps = 24,
                testTag = "slider_min_true_rate",
                onDecrement = {
                    onMinTrueRateChanged((state.profitRules.minTrueRatePerKm - 1).coerceAtLeast(5))
                },
                onIncrement = {
                    onMinTrueRateChanged((state.profitRules.minTrueRatePerKm + 1).coerceAtMost(30))
                },
                onValueChange = { onMinTrueRateChanged(it.roundToInt()) }
            )
        }

        // 3. Max Pickup Distance (0.5 km to 5.0 km)
        item {
            MinimalRuleStepperCard(
                title = strings.maxPickupTitle,
                subtitle = strings.maxPickupHint,
                readoutText = String.format("%.1f km", state.profitRules.maxPickupDistanceKm),
                sliderValue = state.profitRules.maxPickupDistanceKm,
                valueRange = 0.5f..5.0f,
                steps = 44,
                testTag = "slider_max_pickup_km",
                onDecrement = {
                    onMaxPickupKmChanged((state.profitRules.maxPickupDistanceKm - 0.5f).coerceAtLeast(0.5f))
                },
                onIncrement = {
                    onMaxPickupKmChanged((state.profitRules.maxPickupDistanceKm + 0.5f).coerceAtMost(5.0f))
                },
                onValueChange = { onMaxPickupKmChanged(it) }
            )
        }

        // 4. Configurable Daily Auto-Accept Limit (Anti-Ban Shield: 5 to 100 rides/day)
        item {
            MinimalRuleStepperCard(
                title = "Daily Auto-Accept Limit",
                subtitle = "Anti-Ban Shield cap for Smart Turbo Mode (5 to 100/day)",
                readoutText = "${state.profitRules.dailyAutoAcceptLimit} rides",
                sliderValue = state.profitRules.dailyAutoAcceptLimit.toFloat(),
                valueRange = 5f..100f,
                steps = 18,
                testTag = "slider_daily_auto_accept_limit",
                onDecrement = {
                    onDailyAutoAcceptLimitChanged((state.profitRules.dailyAutoAcceptLimit - 5).coerceAtLeast(5))
                },
                onIncrement = {
                    onDailyAutoAcceptLimitChanged((state.profitRules.dailyAutoAcceptLimit + 5).coerceAtMost(100))
                },
                onValueChange = { onDailyAutoAcceptLimitChanged((it / 5f).roundToInt() * 5) }
            )
        }

        // 5. Minimal Preferred & Blocked Areas Card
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
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = strings.zonesSectionTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = SunlightTextMuted
                    )

                    OutlinedTextField(
                        value = zoneInputText,
                        onValueChange = { zoneInputText = it },
                        placeholder = {
                            Text(
                                text = strings.addZonePlaceholder,
                                color = SunlightTextMuted
                            )
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("zone_input_field"),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SunlightTextPrimary,
                            unfocusedBorderColor = CockpitStroke,
                            focusedContainerColor = CockpitCardElevated,
                            unfocusedContainerColor = CockpitCardElevated,
                            focusedTextColor = SunlightTextPrimary,
                            unfocusedTextColor = SunlightTextPrimary
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                if (zoneInputText.isNotBlank()) {
                                    onAddZoneTag(zoneInputText, ZoneType.PREFERRED)
                                    zoneInputText = ""
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("add_preferred_zone_button"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SunlightTextPrimary,
                                contentColor = ObsidianBg
                            )
                        ) {
                            Text(
                                text = strings.addPreferredBtn,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                if (zoneInputText.isNotBlank()) {
                                    onAddZoneTag(zoneInputText, ZoneType.BLOCKED)
                                    zoneInputText = ""
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("add_blocked_zone_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CockpitStroke),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = SunlightTextSecondary)
                        ) {
                            Text(
                                text = strings.addBlockedBtn,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    if (preferredZones.isNotEmpty()) {
                        Text(
                            text = strings.preferredZonesLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = SunlightTextSecondary
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            preferredZones.forEach { zone ->
                                MinimalZoneChip(
                                    zone = zone,
                                    isPreferred = true,
                                    onRemove = { onRemoveZoneTag(zone.id) }
                                )
                            }
                        }
                    }

                    if (blockedZones.isNotEmpty()) {
                        Text(
                            text = strings.blockedZonesLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = SunlightTextMuted
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            blockedZones.forEach { zone ->
                                MinimalZoneChip(
                                    zone = zone,
                                    isPreferred = false,
                                    onRemove = { onRemoveZoneTag(zone.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Minimal Voice Alerts Card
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
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = strings.voiceAlertsTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = SunlightTextMuted
                    )

                    MinimalSwitchRow(
                        title = strings.ttsToggleTitle,
                        subtitle = strings.ttsToggleDesc,
                        checked = state.profitRules.ttsVoiceEnabled,
                        testTag = "tts_voice_switch",
                        onCheckedChange = onToggleTtsVoice
                    )

                    HorizontalDivider(color = CockpitStroke)

                    MinimalSwitchRow(
                        title = strings.fakeUpiTitle,
                        subtitle = strings.fakeUpiDesc,
                        checked = state.profitRules.fakeUpiVerifierEnabled,
                        testTag = "fake_upi_verifier_switch",
                        onCheckedChange = onToggleFakeUpiVerifier
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onTestRideVoice,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_ride_voice_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CockpitStroke),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = SunlightTextPrimary)
                        ) {
                            Text(
                                text = strings.testRideVoiceBtn,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        OutlinedButton(
                            onClick = onTestUpiVoice,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_upi_voice_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CockpitStroke),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = SunlightTextPrimary)
                        ) {
                            Text(
                                text = strings.testUpiVoiceBtn,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalRuleStepperCard(
    title: String,
    subtitle: String,
    readoutText: String,
    sliderValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    testTag: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onValueChange: (Float) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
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
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = SunlightTextPrimary
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp,
                        color = SunlightTextMuted
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Button(
                    onClick = onDecrement,
                    modifier = Modifier
                        .width(64.dp)
                        .height(52.dp)
                        .testTag("${testTag}_minus"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitCardElevated,
                        contentColor = SunlightTextPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Remove,
                        contentDescription = "Decrease"
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .height(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CockpitCardElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = readoutText,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        color = SunlightTextPrimary
                    )
                }

                Button(
                    onClick = onIncrement,
                    modifier = Modifier
                        .width(64.dp)
                        .height(52.dp)
                        .testTag("${testTag}_plus"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SunlightTextPrimary,
                        contentColor = ObsidianBg
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Increase"
                    )
                }
            }

            Slider(
                value = sliderValue,
                onValueChange = onValueChange,
                valueRange = valueRange,
                steps = steps,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag),
                colors = SliderDefaults.colors(
                    thumbColor = SunlightTextPrimary,
                    activeTrackColor = SunlightTextPrimary,
                    inactiveTrackColor = CockpitStroke
                )
            )
        }
    }
}

@Composable
private fun MinimalZoneChip(
    zone: ZoneTagEntity,
    isPreferred: Boolean,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isPreferred) SunlightTextPrimary else CockpitCardElevated)
            .border(
                1.dp,
                if (isPreferred) SunlightTextPrimary else CockpitStroke,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onRemove)
            .padding(horizontal = 12.dp)
            .testTag("zone_chip_${zone.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = zone.name,
            style = MaterialTheme.typography.labelLarge,
            color = if (isPreferred) ObsidianBg else SunlightTextSecondary
        )
        Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = "Remove ${zone.name}",
            tint = if (isPreferred) ObsidianBg else SunlightTextMuted,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun MinimalSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = SunlightTextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = SunlightTextMuted
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBg,
                checkedTrackColor = SunlightTextPrimary,
                uncheckedThumbColor = SunlightTextSecondary,
                uncheckedTrackColor = CockpitCardElevated
            )
        )
    }
}
