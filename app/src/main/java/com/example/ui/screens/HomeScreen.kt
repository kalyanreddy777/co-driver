package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppLanguage
import com.example.data.EngineMode
import com.example.data.GigPlatform
import com.example.data.VehiclePreset
import com.example.ui.CoPilotUiState
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.CockpitCardBg
import com.example.ui.theme.CockpitCardElevated
import com.example.ui.theme.CockpitStroke
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateStopped
import com.example.ui.theme.SunlightTextMuted
import com.example.ui.theme.SunlightTextPrimary
import com.example.ui.theme.SunlightTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: CoPilotUiState,
    strings: AppStrings,
    onSelectPreset: (VehiclePreset) -> Unit,
    onToggleEngine: () -> Unit,
    onSelectMode: (EngineMode) -> Unit,
    onTogglePlatform: (String) -> Unit,
    onToggleAutoPause: (Boolean) -> Unit,
    onResumePausedApps: () -> Unit,
    onResetAntiBanCooldown: () -> Unit,
    onSimulateRide: (Boolean) -> Unit,
    onRefreshPermissions: () -> Unit
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Minimal Subscription Status Bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CockpitCardBg)
                    .border(1.dp, CockpitStroke, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("subscription_countdown_banner"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (state.language == AppLanguage.TELUGU) {
                        state.userProfile.activePlanNameTelugu
                    } else {
                        state.userProfile.activePlanName
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = SunlightTextPrimary
                )
                Text(
                    text = state.countdownText,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = SunlightTextSecondary
                )
            }
        }

        // 2. Multi-Platform Selector Grid Prominently Placed RIGHT ABOVE the START/STOP Engine Button
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("multi_platform_selector_card"),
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = strings.platformsSectionTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = SunlightTextMuted
                            )
                            Text(
                                text = strings.platformsSectionSubtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.sp,
                                color = SunlightTextSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CockpitCardElevated)
                                .border(1.dp, CockpitStroke, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${state.selectedPackageNames.size} APPS",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = SunlightTextPrimary
                            )
                        }
                    }

                    val ridePlatforms = GigPlatform.entries.filter { it.category == "Ride" }
                    val deliveryPlatforms = GigPlatform.entries.filter { it.category == "Delivery" }

                    Text(
                        text = "RIDE APPS",
                        style = MaterialTheme.typography.labelSmall,
                        color = SunlightTextMuted
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ridePlatforms.forEach { platform ->
                            val isSelected = state.enabledPlatforms.contains(platform.id)
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelected) SunlightTextPrimary else CockpitCardElevated
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) SunlightTextPrimary else CockpitStroke,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onTogglePlatform(platform.id) }
                                    .padding(horizontal = 16.dp)
                                    .testTag("platform_chip_${platform.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (state.language == AppLanguage.TELUGU) {
                                        platform.teluguName
                                    } else {
                                        platform.displayName
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) ObsidianBg else SunlightTextSecondary
                                )
                            }
                        }
                    }

                    Text(
                        text = "DELIVERY APPS",
                        style = MaterialTheme.typography.labelSmall,
                        color = SunlightTextMuted
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        deliveryPlatforms.forEach { platform ->
                            val isSelected = state.enabledPlatforms.contains(platform.id)
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelected) SunlightTextPrimary else CockpitCardElevated
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) SunlightTextPrimary else CockpitStroke,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onTogglePlatform(platform.id) }
                                    .padding(horizontal = 16.dp)
                                    .testTag("platform_chip_${platform.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (state.language == AppLanguage.TELUGU) {
                                        platform.teluguName
                                    } else {
                                        platform.displayName
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) ObsidianBg else SunlightTextSecondary
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = CockpitStroke)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleAutoPause(!state.autoPauseOtherApps) }
                            .padding(vertical = 4.dp)
                            .testTag("auto_pause_switch_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Text(
                                text = strings.autoPauseOtherAppsTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = SunlightTextPrimary
                            )
                            Text(
                                text = strings.autoPauseOtherAppsDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = SunlightTextMuted
                            )
                        }
                        Switch(
                            checked = state.autoPauseOtherApps,
                            onCheckedChange = onToggleAutoPause,
                            modifier = Modifier.testTag("auto_pause_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianBg,
                                checkedTrackColor = SunlightTextPrimary,
                                uncheckedThumbColor = SunlightTextSecondary,
                                uncheckedTrackColor = CockpitCardElevated
                            )
                        )
                    }

                    val activeTripPlatformId = state.antiBanState.activeTripPlatformId
                    if (state.autoPauseOtherApps && activeTripPlatformId != null) {
                        val activePlatformName = GigPlatform.entries
                            .firstOrNull { it.id == activeTripPlatformId }
                            ?.displayName ?: activeTripPlatformId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(CockpitCardElevated)
                                .border(1.dp, SunlightTextPrimary, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("auto_paused_trip_banner"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Text(
                                    text = "$activePlatformName Trip Active",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = SunlightTextPrimary
                                )
                                Text(
                                    text = "Other selected apps are auto-paused",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 12.sp,
                                    color = SunlightTextMuted
                                )
                            }
                            Button(
                                onClick = onResumePausedApps,
                                modifier = Modifier
                                    .height(42.dp)
                                    .testTag("resume_all_apps_button"),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SunlightTextPrimary,
                                    contentColor = ObsidianBg
                                )
                            ) {
                                Text(
                                    text = "Resume Apps",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Minimalist Monotone Circular START / STOP Engine Button
        item {
            MinimalEngineCenterpiece(
                isRunning = state.engineRunning,
                activeAppCount = state.selectedPackageNames.size,
                strings = strings,
                onToggleEngine = onToggleEngine
            )
        }

        // 4. Anti-Ban Shield & 2-Mode Selector (Safe Co-Pilot Mode Default vs Smart Turbo Mode)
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.modeSectionTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = SunlightTextMuted
                        )
                        Text(
                            text = if (state.engineMode == EngineMode.TURBO_AUTO_ACCEPT) {
                                val delayDisplay = if (state.antiBanState.lastHumanizedDelayMs > 0L) {
                                    "${state.antiBanState.lastHumanizedDelayMs}ms"
                                } else {
                                    "180-240ms"
                                }
                                "$delayDisplay • ±16px JITTER"
                            } else {
                                "ALERT-ONLY PILL"
                            },
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = SunlightTextSecondary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MinimalSegmentButton(
                            modifier = Modifier.weight(1f),
                            title = strings.turboModeTitle,
                            subtitle = strings.turboModeDesc,
                            selected = state.engineMode == EngineMode.TURBO_AUTO_ACCEPT,
                            testTag = "mode_turbo_auto_accept",
                            onClick = { onSelectMode(EngineMode.TURBO_AUTO_ACCEPT) }
                        )
                        MinimalSegmentButton(
                            modifier = Modifier.weight(1f),
                            title = strings.safeModeTitle,
                            subtitle = strings.safeModeDesc,
                            selected = state.engineMode == EngineMode.SAFE_COPILOT,
                            testTag = "mode_safe_copilot",
                            onClick = { onSelectMode(EngineMode.SAFE_COPILOT) }
                        )
                    }

                    HorizontalDivider(color = CockpitStroke)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Daily Auto-Accept Shield",
                                style = MaterialTheme.typography.labelLarge,
                                color = SunlightTextPrimary
                            )
                            Text(
                                text = "4-9px thumb micro-slide • 45-95ms press • 3-skip cooldown",
                                style = MaterialTheme.typography.bodyMedium,
                                fontSize = 12.sp,
                                color = SunlightTextMuted
                            )
                        }
                        Text(
                            text = "${state.antiBanState.todayAutoAcceptCount} / ${state.profitRules.dailyAutoAcceptLimit}",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            color = SunlightTextPrimary
                        )
                    }

                    if (state.antiBanState.isCooldownPaused) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(CockpitCardElevated)
                                .border(1.dp, SunlightTextPrimary, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("anti_ban_cooldown_banner"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Text(
                                    text = "Anti-Ban Cooldown Active",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = SunlightTextPrimary
                                )
                                Text(
                                    text = "Paused after 3 consecutive skips to protect ID",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 12.sp,
                                    color = SunlightTextMuted
                                )
                            }
                            Button(
                                onClick = onResetAntiBanCooldown,
                                modifier = Modifier
                                    .height(42.dp)
                                    .testTag("reset_cooldown_button"),
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SunlightTextPrimary,
                                    contentColor = ObsidianBg
                                )
                            ) {
                                Text(
                                    text = "Resume",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSimulateRide(true) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("simulate_good_ride_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CockpitStroke),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = SunlightTextPrimary)
                        ) {
                            Text(
                                text = strings.simulateGoodRideBtn,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        OutlinedButton(
                            onClick = { onSimulateRide(false) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("simulate_bad_ride_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CockpitStroke),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = SunlightTextSecondary)
                        ) {
                            Text(
                                text = strings.simulateBadRideBtn,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }

        // 5. Minimalist Permission Checklist Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("permission_setup_card"),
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
                    Text(
                        text = strings.permissionCardTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = SunlightTextMuted
                    )

                    MinimalPermissionRow(
                        title = strings.permAccessibilityTitle,
                        isGranted = state.accessibilityGranted,
                        strings = strings,
                        testTag = "perm_accessibility_button",
                        onClick = {
                            openSystemSetting(context, Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            onRefreshPermissions()
                        }
                    )

                    MinimalPermissionRow(
                        title = strings.permOverlayTitle,
                        isGranted = state.overlayGranted,
                        strings = strings,
                        testTag = "perm_overlay_button",
                        onClick = {
                            openOverlaySetting(context)
                            onRefreshPermissions()
                        }
                    )

                    MinimalPermissionRow(
                        title = strings.permBatteryTitle,
                        isGranted = state.batteryBypassGranted,
                        strings = strings,
                        testTag = "perm_battery_button",
                        onClick = {
                            openBatteryOptimizationSetting(context)
                            onRefreshPermissions()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MinimalEngineCenterpiece(
    isRunning: Boolean,
    activeAppCount: Int,
    strings: AppStrings,
    onToggleEngine: () -> Unit
) {
    val ringColor by animateColorAsState(
        targetValue = if (isRunning) SunlightTextPrimary else SlateStopped,
        animationSpec = tween(250),
        label = "ring_color"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(180.dp)
                .clip(CircleShape)
                .background(if (isRunning) SunlightTextPrimary else CockpitCardBg)
                .border(3.dp, ringColor, CircleShape)
                .clickable(onClick = onToggleEngine)
                .testTag("engine_start_stop_button"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PowerSettingsNew,
                    contentDescription = if (isRunning) strings.engineRunning else strings.engineStopped,
                    tint = if (isRunning) ObsidianBg else SunlightTextSecondary,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isRunning) "STOP" else "START",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    color = if (isRunning) ObsidianBg else SunlightTextPrimary
                )
            }
        }

        Text(
            text = if (isRunning) strings.engineRunning else strings.engineStopped,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = if (isRunning) SunlightTextPrimary else SunlightTextMuted
        )

        Text(
            text = if (isRunning) {
                "Scanning $activeAppCount selected apps • ${strings.tapToStopEngine}"
            } else {
                strings.tapToStartEngine
            },
            style = MaterialTheme.typography.bodyMedium,
            color = SunlightTextMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun MinimalSegmentButton(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) SunlightTextPrimary else CockpitCardElevated)
            .border(
                width = 1.dp,
                color = if (selected) SunlightTextPrimary else CockpitStroke,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (selected) ObsidianBg else SunlightTextPrimary
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            fontSize = 12.sp,
            color = if (selected) ObsidianBg.copy(alpha = 0.75f) else SunlightTextMuted
        )
    }
}

@Composable
private fun MinimalPermissionRow(
    title: String,
    isGranted: Boolean,
    strings: AppStrings,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CockpitCardElevated)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = SunlightTextPrimary,
            modifier = Modifier.weight(1f)
        )
        Button(
            onClick = onClick,
            modifier = Modifier
                .height(48.dp)
                .testTag(testTag),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isGranted) CockpitCardBg else SunlightTextPrimary,
                contentColor = if (isGranted) SunlightTextSecondary else ObsidianBg
            )
        ) {
            Text(
                text = if (isGranted) strings.statusEnabled else strings.openSettingsBtn,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun openSystemSetting(context: Context, action: String) {
    try {
        val intent = Intent(action).apply {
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

private fun openOverlaySetting(context: Context) {
    try {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        openSystemSetting(context, Settings.ACTION_SETTINGS)
    }
}

private fun openBatteryOptimizationSetting(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        openSystemSetting(context, Settings.ACTION_SETTINGS)
    }
}
