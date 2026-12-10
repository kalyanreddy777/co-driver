package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.CoPilotRepository
import com.example.service.DiagnosticSnapshot
import com.example.ui.CoPilotUiState
import com.example.ui.components.AnimatedCounterText
import com.example.ui.components.DarkRouteHeroCard
import com.example.ui.components.LivePulseDot
import com.example.ui.components.MetricPillCard
import com.example.ui.components.pressScaleModifier
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DarkBorder
import com.example.ui.theme.DarkCard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LimePressed
import com.example.ui.theme.LimePrimary
import com.example.ui.theme.MainBg
import com.example.ui.theme.SoftPillBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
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
    onClearDiagnostics: () -> Unit = {},
    setupPending: Boolean = false,
    onOpenSetup: () -> Unit = {}
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    var showMinFareEditDialog by rememberSaveable { mutableStateOf(false) }
    var diagnosticsExpanded by rememberSaveable { mutableStateOf(true) }

    val greetingPrefix = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 4..11 -> "Good\nmorning,"
            in 12..16 -> "Good\nafternoon,"
            else -> "Good\nevening,"
        }
    }

    val activePlatformText = state.diagnostic.recognizedPlatform
        .takeIf { it.isNotBlank() && it != "None" }
        ?: "Rapido • Uber • Ola"

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MainBg)
            .testTag("home_screen")
    ) {
        val horizontalPad = if (maxWidth > 480.dp) 32.dp else 20.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .statusBarsPadding()
                .padding(horizontal = horizontalPad, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Minimal Personalized Greeting Header + Lime Avatar / Setup trigger
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = CardWhite,
                        border = BorderStroke(1.dp, SubtleBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LivePulseDot(active = state.engineRunning)
                            Text(
                                text = "SIdeRIde",
                                style = MaterialTheme.typography.labelLarge,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                        }
                    }

                    Text(
                        text = "$greetingPrefix\nDriver",
                        fontSize = 34.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    Text(
                        text = "Today's auto-pilot",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(LimePrimary)
                            .border(1.5.dp, DarkCard.copy(alpha = 0.14f), CircleShape)
                            .clickable(onClick = onOpenSetup)
                            .testTag("setup_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = "SIdeRIde Setup",
                            tint = TextPrimary,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    if (setupPending) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onOpenSetup),
                            shape = RoundedCornerShape(50),
                            color = DarkCard
                        ) {
                            Text(
                                text = "Setup",
                                style = MaterialTheme.typography.labelMedium,
                                fontSize = 11.sp,
                                color = LimePrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // 2. Large Dark Rounded Map Card (Visual Vector Route + Live Status + Floating Dark Cards)
            DarkRouteHeroCard(
                engineRunning = state.engineRunning,
                accessibilityGranted = state.accessibilityGranted,
                activePlatformLabel = activePlatformText,
                todayAcceptedCount = state.todayAcceptedCount,
                todayProfitRupees = state.todayProfitRupees,
                minFareRupees = state.minPayoutRupees,
                actionButtonText = if (setupPending) "Setup" else "Live Log",
                onActionClick = {
                    if (setupPending) {
                        onOpenSetup()
                    } else {
                        diagnosticsExpanded = true
                        coroutineScope.launch {
                            scrollState.animateScrollTo(scrollState.maxValue)
                        }
                    }
                }
            )

            // 3. Main Electric-Lime Action Card (RUNNING / STOPPED + Circular Arrow Button)
            EngineActionPillCard(
                isRunning = state.engineRunning,
                accessibilityGranted = state.accessibilityGranted,
                minFareRupees = state.minPayoutRupees,
                onClick = {
                    if (!state.accessibilityGranted) {
                        openAccessibilitySettings(context)
                    } else {
                        onToggleEngine()
                    }
                }
            )

            // 4. Two-Column Stat Pills matching the reference ("Accepted rides" + "Today's earnings")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricPillCard(
                    valueText = "${state.todayAcceptedCount}",
                    label = "Accepted rides",
                    subtitle = if (state.engineRunning) "Engine RUNNING" else "Engine STOPPED",
                    isDark = false,
                    modifier = Modifier.weight(1f)
                )
                MetricPillCard(
                    valueText = "₹${state.todayProfitRupees}",
                    label = "Today's earnings",
                    subtitle = "Min fare ₹${state.minPayoutRupees}",
                    isDark = true,
                    modifier = Modifier.weight(1f)
                )
            }

            // 5. Minimum Fare Card (MINIMUM FARE ₹100 + Edit + Slider + Presets + Auto-Accept Switch)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("min_fare_selector_card"),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = CardWhite),
                border = BorderStroke(1.dp, SubtleBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "MINIMUM FARE",
                                style = MaterialTheme.typography.labelMedium,
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                            AnimatedCounterText(
                                valueText = "₹${state.minPayoutRupees}",
                                color = TextPrimary,
                                fontSize = 32.sp,
                                modifier = Modifier.testTag("min_fare_value")
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(SoftPillBg)
                                    .border(1.dp, SubtleBorder, CircleShape)
                                    .clickable {
                                        onMinPayoutChanged(
                                            (state.minPayoutRupees - 5)
                                                .coerceAtLeast(CoPilotRepository.MIN_PAYOUT_FLOOR)
                                        )
                                    }
                                    .testTag("min_fare_minus"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Remove,
                                    contentDescription = "Decrease minimum fare",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(DarkCard)
                                    .clickable {
                                        onMinPayoutChanged(
                                            (state.minPayoutRupees + 5)
                                                .coerceAtMost(CoPilotRepository.MAX_PAYOUT_CEIL)
                                        )
                                    }
                                    .testTag("min_fare_plus"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "Increase minimum fare",
                                    tint = LimePrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { showMinFareEditDialog = true }
                                    .testTag("min_fare_edit_button"),
                                shape = RoundedCornerShape(50),
                                color = SoftPillBg,
                                border = BorderStroke(1.dp, SubtleBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = "Edit minimum fare",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Edit",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontSize = 12.sp,
                                        color = TextPrimary
                                    )
                                }
                            }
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
                                thumbColor = DarkCard,
                                activeTrackColor = LimePrimary,
                                inactiveTrackColor = SoftPillBg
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
                                color = TextSecondary
                            )
                            Text(
                                text = "Accept offers ≥ ₹${state.minPayoutRupees}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                text = "₹${CoPilotRepository.MAX_PAYOUT_CEIL}",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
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
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(if (isSelected) DarkCard else SoftPillBg)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) DarkCard else SubtleBorder,
                                        shape = RoundedCornerShape(50)
                                    )
                                    .clickable { onMinPayoutChanged(presetAmount) }
                                    .padding(horizontal = 15.dp)
                                    .testTag("min_fare_preset_$presetAmount"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "₹$presetAmount",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (isSelected) LimePrimary else TextPrimary
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = SubtleBorder)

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
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = when {
                                    BuildConfig.DEBUG -> "DEBUG build: diagnostic preview only (never taps)"
                                    state.autoAcceptEnabled -> "Tap Accept when fare ≥ ₹${state.minPayoutRupees}"
                                    else -> "Off — alert & diagnostics only"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                        Switch(
                            checked = state.autoAcceptEnabled,
                            onCheckedChange = onToggleAutoAccept,
                            modifier = Modifier.testTag("auto_accept_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = DarkCard,
                                checkedTrackColor = LimePrimary,
                                uncheckedThumbColor = CardWhite,
                                uncheckedTrackColor = SubtleBorder
                            )
                        )
                    }
                }
            }

            // 6. Live Diagnostics Section (all diagnostic metrics preserved cleanly)
            DiagnosticStatusCard(
                diagnostic = state.diagnostic,
                configuredMinFare = state.minPayoutRupees,
                autoAcceptEnabled = state.autoAcceptEnabled,
                expanded = diagnosticsExpanded,
                onToggleExpanded = { diagnosticsExpanded = !diagnosticsExpanded },
                onClearLogs = onClearDiagnostics
            )

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    if (showMinFareEditDialog) {
        MinFareEditDialog(
            currentFare = state.minPayoutRupees,
            onDismiss = { showMinFareEditDialog = false },
            onSave = { updatedFare ->
                onMinPayoutChanged(
                    updatedFare.coerceIn(
                        CoPilotRepository.MIN_PAYOUT_FLOOR,
                        CoPilotRepository.MAX_PAYOUT_CEIL
                    )
                )
                showMinFareEditDialog = false
            }
        )
    }
}

@Composable
private fun EngineActionPillCard(
    isRunning: Boolean,
    accessibilityGranted: Boolean,
    minFareRupees: Int,
    onClick: () -> Unit
) {
    val cardBg by animateColorAsState(
        targetValue = if (isRunning) LimePrimary else LimePrimary.copy(alpha = 0.88f),
        animationSpec = tween(220),
        label = "lime_card_bg"
    )
    val (pressMod, _) = pressScaleModifier(onClick = onClick)

    Surface(
        modifier = pressMod
            .fillMaxWidth()
            .clip(RoundedCornerShape(34.dp))
            .testTag("engine_start_stop_button"),
        shape = RoundedCornerShape(34.dp),
        color = cardBg,
        border = BorderStroke(1.dp, LimePressed.copy(alpha = 0.35f)),
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 22.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isRunning) "SIdeRIde RUNNING" else "Start SIdeRIde",
                        style = MaterialTheme.typography.titleLarge,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    if (isRunning) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(DarkCard)
                        )
                    }
                }
                Text(
                    text = when {
                        !accessibilityGranted -> "Accessibility off • Tap to enable"
                        isRunning -> "Active • Auto-accept ≥ ₹$minFareRupees"
                        else -> "STOPPED • Tap arrow to start engine"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 13.sp,
                    color = TextPrimary.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(DarkCard),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isRunning) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = if (isRunning) "Stop SIdeRIde engine" else "Start SIdeRIde engine",
                    tint = LimePrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun MinFareEditDialog(
    currentFare: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    var inputText by remember(currentFare) { mutableStateOf(currentFare.toString()) }
    val parsed = inputText.trim().toIntOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Set Minimum Fare (₹)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Range: ₹${CoPilotRepository.MIN_PAYOUT_FLOOR} – ₹${CoPilotRepository.MAX_PAYOUT_CEIL}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { raw ->
                        if (raw.length <= 4 && raw.all { it.isDigit() }) {
                            inputText = raw
                        }
                    },
                    singleLine = true,
                    prefix = { Text("₹", fontWeight = FontWeight.Bold, color = TextPrimary) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (parsed != null) onSave(parsed) },
                enabled = parsed != null,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = DarkCard,
                    contentColor = LimePrimary
                )
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun DiagnosticStatusCard(
    diagnostic: DiagnosticSnapshot,
    configuredMinFare: Int,
    autoAcceptEnabled: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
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
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        border = BorderStroke(1.dp, SubtleBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "LIVE DIAGNOSTICS",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Text(
                        text = if (expanded) "Hide" else "Show",
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 11.sp,
                        color = TextPrimary
                    )
                }

                OutlinedButton(
                    onClick = onClearLogs,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(32.dp)
                        .testTag("clear_diagnostic_logs_button"),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, SubtleBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = SoftPillBg,
                        contentColor = TextPrimary
                    )
                ) {
                    Text(
                        text = "CLEAR LOGS",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(180))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    HorizontalDivider(color = SubtleBorder, modifier = Modifier.padding(bottom = 2.dp))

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

                    HorizontalDivider(color = SubtleBorder)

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

                    HorizontalDivider(color = SubtleBorder)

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
            color = TextSecondary,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = TextPrimary,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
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
