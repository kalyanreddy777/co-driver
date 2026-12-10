package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.CoPilotRepository
import com.example.service.DiagnosticSnapshot
import com.example.ui.CoPilotUiState
import com.example.ui.theme.CockpitCardBg
import com.example.ui.theme.CockpitCardElevated
import com.example.ui.theme.CockpitStroke
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateStopped
import com.example.ui.theme.SunlightTextMuted
import com.example.ui.theme.SunlightTextPrimary
import com.example.ui.theme.SunlightTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val MIN_FARE_PRESETS = listOf(80, 100, 120, 150, 200)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: CoPilotUiState,
    onToggleEngine: () -> Unit,
    onMinPayoutChanged: (Int) -> Unit,
    onToggleAutoAccept: (Boolean) -> Unit = {},
    onClearDiagnostics: () -> Unit = {}
) {
    val context = LocalContext.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_screen")
    ) {
        val horizontalPad = if (maxWidth > 480.dp) 40.dp else 20.dp
        val buttonSize = if (maxHeight < 640.dp) 160.dp else 184.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontalPad, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            // 1. Large START / STOP Engine Button
            EngineToggleControl(
                isRunning = state.engineRunning,
                accessibilityGranted = state.accessibilityGranted,
                buttonSize = buttonSize,
                onClick = {
                    if (!state.accessibilityGranted) {
                        openAccessibilitySettings(context)
                    } else {
                        onToggleEngine()
                    }
                }
            )

            // 2. Minimum Price Selector (Slider + Fine-Tune + Presets)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("min_fare_selector_card"),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
                border = BorderStroke(1.dp, CockpitStroke)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "AUTO-ACCEPT MIN FARE",
                        style = MaterialTheme.typography.labelMedium,
                        color = SunlightTextMuted
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Button(
                            onClick = {
                                onMinPayoutChanged(
                                    (state.minPayoutRupees - 5)
                                        .coerceAtLeast(CoPilotRepository.MIN_PAYOUT_FLOOR)
                                )
                            },
                            modifier = Modifier
                                .width(60.dp)
                                .height(52.dp)
                                .testTag("min_fare_minus"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CockpitCardElevated,
                                contentColor = SunlightTextPrimary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Remove,
                                contentDescription = "Decrease minimum fare"
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp)
                                .height(52.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CockpitCardElevated)
                                .border(1.dp, CockpitStroke, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "₹${state.minPayoutRupees}",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 26.sp,
                                color = SunlightTextPrimary,
                                modifier = Modifier.testTag("min_fare_value")
                            )
                        }

                        Button(
                            onClick = {
                                onMinPayoutChanged(
                                    (state.minPayoutRupees + 5)
                                        .coerceAtMost(CoPilotRepository.MAX_PAYOUT_CEIL)
                                )
                            },
                            modifier = Modifier
                                .width(60.dp)
                                .height(52.dp)
                                .testTag("min_fare_plus"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SunlightTextPrimary,
                                contentColor = ObsidianBg
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Increase minimum fare"
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Slider(
                            value = state.minPayoutRupees.toFloat(),
                            onValueChange = { rawValue ->
                                onMinPayoutChanged(rawValue.roundToInt())
                            },
                            valueRange = CoPilotRepository.MIN_PAYOUT_FLOOR.toFloat()..
                                CoPilotRepository.MAX_PAYOUT_CEIL.toFloat(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("min_fare_slider"),
                            colors = SliderDefaults.colors(
                                thumbColor = SunlightTextPrimary,
                                activeTrackColor = SunlightTextPrimary,
                                inactiveTrackColor = CockpitStroke
                            )
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "₹${CoPilotRepository.MIN_PAYOUT_FLOOR}",
                                style = MaterialTheme.typography.labelMedium,
                                color = SunlightTextMuted
                            )
                            Text(
                                text = "Auto-accept rides ≥ ₹${state.minPayoutRupees}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.sp,
                                color = SunlightTextSecondary
                            )
                            Text(
                                text = "₹${CoPilotRepository.MAX_PAYOUT_CEIL}",
                                style = MaterialTheme.typography.labelMedium,
                                color = SunlightTextMuted
                            )
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MIN_FARE_PRESETS.forEach { presetAmount ->
                            val isSelected = state.minPayoutRupees == presetAmount
                            Box(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) SunlightTextPrimary else CockpitCardElevated)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) SunlightTextPrimary else CockpitStroke,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onMinPayoutChanged(presetAmount) }
                                    .padding(horizontal = 14.dp)
                                    .testTag("min_fare_preset_$presetAmount"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "₹$presetAmount",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (isSelected) ObsidianBg else SunlightTextSecondary
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = CockpitStroke)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleAutoAccept(!state.autoAcceptEnabled) }
                            .padding(vertical = 2.dp)
                            .testTag("auto_accept_toggle_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Automatic Ride Acceptance",
                                style = MaterialTheme.typography.titleMedium,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SunlightTextPrimary
                            )
                            Text(
                                text = when {
                                    BuildConfig.DEBUG -> "DEBUG build: diagnostic preview only (never taps)"
                                    state.autoAcceptEnabled -> "Tap Accept when fare ≥ ₹${state.minPayoutRupees}"
                                    else -> "Off — alert & diagnostics only"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.sp,
                                color = SunlightTextMuted
                            )
                        }
                        Switch(
                            checked = state.autoAcceptEnabled,
                            onCheckedChange = onToggleAutoAccept,
                            modifier = Modifier.testTag("auto_accept_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianBg,
                                checkedTrackColor = SunlightTextPrimary,
                                uncheckedThumbColor = SunlightTextSecondary,
                                uncheckedTrackColor = CockpitCardElevated
                            )
                        )
                    }
                }
            }

            // 3. Real-Time Diagnostic Status Section
            DiagnosticStatusCard(
                diagnostic = state.diagnostic,
                configuredMinFare = state.minPayoutRupees,
                autoAcceptEnabled = state.autoAcceptEnabled,
                onClearLogs = onClearDiagnostics
            )
        }
    }
}

@Composable
private fun DiagnosticStatusCard(
    diagnostic: DiagnosticSnapshot,
    configuredMinFare: Int,
    autoAcceptEnabled: Boolean,
    onClearLogs: () -> Unit
) {
    val timeFormatter = remember { SimpleDateFormat("hh:mm:ss a", Locale.getDefault()) }
    val eventTimeText = remember(diagnostic.lastEventTimeMillis) {
        if (diagnostic.lastEventTimeMillis > 0L) {
            timeFormatter.format(Date(diagnostic.lastEventTimeMillis))
        } else {
            "—"
        }
    }

    val detectedFareText = if (diagnostic.parsedFareRupees != null) {
        "₹${diagnostic.parsedFareRupees}"
    } else {
        "None"
    }
    val acceptResultText = when (diagnostic.acceptButtonFound) {
        true -> if (diagnostic.acceptButtonLabel.isNotBlank()) {
            "Found: \"${diagnostic.acceptButtonLabel}\""
        } else {
            "Accept button found"
        }
        false -> "Not found"
        null -> "Not scanned"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("diagnostic_status_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
        border = BorderStroke(1.dp, CockpitStroke)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LIVE DIAGNOSTICS",
                    style = MaterialTheme.typography.labelMedium,
                    color = SunlightTextMuted
                )

                OutlinedButton(
                    onClick = onClearLogs,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .testTag("clear_diagnostic_logs_button"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CockpitStroke),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SunlightTextPrimary)
                ) {
                    Text(
                        text = "CLEAR LOGS",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }

            HorizontalDivider(color = CockpitStroke)

            DiagnosticRow(
                label = "Accessibility Service",
                value = if (diagnostic.serviceConnected) "Connected" else "Disconnected"
            )
            DiagnosticRow(
                label = "Engine Status",
                value = if (diagnostic.engineRunning) "Running" else "Stopped"
            )
            DiagnosticRow(
                label = "Foreground Package",
                value = diagnostic.detectedPackage.ifBlank { "None" }
            )
            DiagnosticRow(
                label = "Platform",
                value = diagnostic.recognizedPlatform.ifBlank { "None" }
            )

            HorizontalDivider(color = CockpitStroke)

            DiagnosticRow(
                label = "Latest Event",
                value = if (diagnostic.lastEventReceived) "Event received" else "No event yet"
            )
            DiagnosticRow(
                label = "Event Type",
                value = diagnostic.lastEventType.ifBlank { "—" }
            )
            DiagnosticRow(
                label = "Event Time",
                value = eventTimeText
            )

            HorizontalDivider(color = CockpitStroke)

            DiagnosticRow(
                label = "Latest Scan",
                value = if (diagnostic.scanStarted) "Scan started" else "Not started"
            )
            DiagnosticRow(
                label = "Detected Fare",
                value = detectedFareText
            )
            DiagnosticRow(
                label = "Configured Min Fare",
                value = "₹$configuredMinFare"
            )
            DiagnosticRow(
                label = "Fare Eligibility",
                value = diagnostic.fareEligibility
            )
            DiagnosticRow(
                label = "Accept Button",
                value = acceptResultText
            )
            if (diagnostic.acceptButtonDetails.isNotBlank()) {
                DiagnosticRow(
                    label = "Button Info",
                    value = diagnostic.acceptButtonDetails
                )
            }
            DiagnosticRow(
                label = "Auto-Accept",
                value = if (autoAcceptEnabled) "ON" else "OFF"
            )
            DiagnosticRow(
                label = "Action Result",
                value = diagnostic.actionResult
            )
            DiagnosticRow(
                label = "Total Latency",
                value = diagnostic.totalLatencyMs?.let { "${it} ms" } ?: "—"
            )
            DiagnosticRow(
                label = "Stage Latencies",
                value = diagnostic.stageLatencySummary
            )
            DiagnosticRow(
                label = "Reason",
                value = diagnostic.lastReason.ifBlank { "None" }
            )
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontSize = 12.sp,
            color = SunlightTextMuted,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = SunlightTextPrimary,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

@Composable
private fun EngineToggleControl(
    isRunning: Boolean,
    accessibilityGranted: Boolean,
    buttonSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val ringColor by animateColorAsState(
        targetValue = if (isRunning) SunlightTextPrimary else SlateStopped,
        animationSpec = tween(250),
        label = "engine_ring_color"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(buttonSize)
                .clip(CircleShape)
                .background(if (isRunning) SunlightTextPrimary else CockpitCardBg)
                .border(3.dp, ringColor, CircleShape)
                .clickable(onClick = onClick)
                .testTag("engine_start_stop_button"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PowerSettingsNew,
                    contentDescription = if (isRunning) "Engine running, tap to stop" else "Start engine",
                    tint = if (isRunning) ObsidianBg else SunlightTextPrimary,
                    modifier = Modifier.size(52.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isRunning) "RUNNING" else "START",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp,
                    color = if (isRunning) ObsidianBg else SunlightTextPrimary
                )
            }
        }

        Text(
            text = when {
                !accessibilityGranted -> "Accessibility Off • Tap START to Enable"
                isRunning -> "CO-DRIVER ENGINE ACTIVE • TAP TO STOP"
                else -> "ENGINE STOPPED"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (isRunning) SunlightTextPrimary else SunlightTextMuted,
            textAlign = TextAlign.Center
        )
    }
}

private fun openAccessibilitySettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        val fallback = Intent(Settings.ACTION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(fallback)
    }
}
