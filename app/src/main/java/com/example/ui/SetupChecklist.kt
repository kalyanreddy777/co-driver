package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.service.BackgroundRunStatus
import com.example.service.SetupState
import com.example.service.UnusedAppStatus
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DarkCard
import com.example.ui.theme.LimePrimary
import com.example.ui.theme.MainBg
import com.example.ui.theme.SoftPillBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SetupChecklist(
    state: SetupState,
    onAccessibility: () -> Unit,
    onAppInfo: () -> Unit,
    onBattery: () -> Unit,
    onAutostart: () -> Unit,
    onManualAutostartConfirm: (Boolean) -> Unit = {},
    onUnusedApps: () -> Unit,
    onNotifications: () -> Unit,
    onClose: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("setup_checklist_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = CardWhite),
        border = BorderStroke(1.dp, SubtleBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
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
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "SIdeRIde Setup",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = "One-time device permissions",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }

                if (onClose != null) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(SoftPillBg)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close setup",
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = SubtleBorder)

            SetupStepRow(
                icon = Icons.Outlined.TouchApp,
                label = "1. Accessibility service",
                done = state.accessibilityOn,
                action = "Open",
                statusHint = if (!state.accessibilityOn) "Required — tap Open to enable" else null,
                onClick = onAccessibility
            )

            if (state.needsRestrictedSettingsHint && !state.accessibilityOn) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MainBg,
                    border = BorderStroke(1.dp, SubtleBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Toggle greyed out? Open App info → ⋮ menu → Allow restricted settings, then return here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        OutlinedButton(
                            onClick = onAppInfo,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                            shape = RoundedCornerShape(22.dp),
                            border = BorderStroke(1.dp, SubtleBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                        ) {
                            Text("Open App info", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            SetupStepRow(
                icon = Icons.Outlined.BatteryChargingFull,
                label = "2. Battery: No restrictions",
                done = state.batteryUnrestricted,
                action = "Allow",
                statusHint = if (!state.batteryUnrestricted) "Incomplete — battery optimization active" else null,
                onClick = onBattery
            )

            SetupStepRow(
                icon = Icons.Outlined.Notifications,
                label = "3. Notifications (engine status)",
                done = state.notificationsOn,
                action = "Allow",
                statusHint = if (!state.notificationsOn) "Incomplete — notifications disabled" else null,
                onClick = onNotifications
            )

            val bgDone = when (state.backgroundRunStatus) {
                BackgroundRunStatus.ENABLED -> true
                BackgroundRunStatus.RESTRICTED -> false
                BackgroundRunStatus.UNVERIFIABLE -> null
            }
            SetupStepRow(
                icon = Icons.Outlined.PlayCircle,
                label = "4. Autostart / background run",
                done = bgDone,
                verifiedBadgeText = "Enabled",
                action = "Open",
                statusHint = when (state.backgroundRunStatus) {
                    BackgroundRunStatus.ENABLED -> null
                    BackgroundRunStatus.RESTRICTED -> "Incomplete — background execution restricted by Android"
                    BackgroundRunStatus.UNVERIFIABLE -> if (state.autostartManuallyConfirmed) {
                        "Manually confirmed by you (OEM autostart cannot be read by Android)"
                    } else {
                        "Manual check required — open OEM Settings, enable Autostart, then confirm"
                    }
                },
                manualConfirmed = state.backgroundRunStatus == BackgroundRunStatus.UNVERIFIABLE &&
                    state.autostartManuallyConfirmed,
                showManualConfirmAction = state.backgroundRunStatus == BackgroundRunStatus.UNVERIFIABLE,
                onManualConfirm = onManualAutostartConfirm,
                onClick = onAutostart
            )

            val unusedDone = when (state.unusedAppStatus) {
                UnusedAppStatus.EXEMPTED -> true
                UnusedAppStatus.PAUSED_IF_UNUSED -> false
                UnusedAppStatus.UNVERIFIABLE -> null
            }
            SetupStepRow(
                icon = Icons.Outlined.PauseCircle,
                label = "5. Turn off \"Pause app activity if unused\"",
                done = unusedDone,
                verifiedBadgeText = "Exempted",
                action = "Open",
                statusHint = when (state.unusedAppStatus) {
                    UnusedAppStatus.EXEMPTED -> "Permission auto-revoke exemption active (unused-app pause off)"
                    UnusedAppStatus.PAUSED_IF_UNUSED -> "Incomplete — permission auto-revoke / pause-if-unused active"
                    UnusedAppStatus.UNVERIFIABLE -> "Check manually in App info (OS did not expose exemption state)"
                },
                onClick = onUnusedApps
            )

            if (onClose != null) {
                Button(
                    onClick = onClose,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .padding(top = 2.dp),
                    shape = RoundedCornerShape(25.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DarkCard,
                        contentColor = CardWhite
                    )
                ) {
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupStepRow(
    icon: ImageVector,
    label: String,
    done: Boolean?,
    action: String,
    verifiedBadgeText: String = "Enabled",
    statusHint: String? = null,
    manualConfirmed: Boolean = false,
    showManualConfirmAction: Boolean = false,
    onManualConfirm: (Boolean) -> Unit = {},
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MainBg,
        border = BorderStroke(1.dp, SubtleBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (done == true) LimePrimary else CardWhite),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (done == true) Icons.Filled.Check else icon,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    if (!statusHint.isNullOrBlank()) {
                        Text(
                            text = statusHint,
                            style = MaterialTheme.typography.labelMedium,
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }

                when {
                    done == true -> {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = LimePrimary
                        ) {
                            Text(
                                text = verifiedBadgeText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    manualConfirmed -> {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = SoftPillBg,
                            border = BorderStroke(1.dp, SubtleBorder)
                        ) {
                            Text(
                                text = "Manual check",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    else -> {
                        Button(
                            onClick = onClick,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 72.dp, minHeight = 36.dp)
                                .height(36.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DarkCard,
                                contentColor = CardWhite
                            )
                        ) {
                            Text(
                                text = action,
                                style = MaterialTheme.typography.labelLarge,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            if (showManualConfirmAction) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (manualConfirmed) {
                        OutlinedButton(
                            onClick = onClick,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp),
                            shape = RoundedCornerShape(17.dp),
                            border = BorderStroke(1.dp, SubtleBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                        ) {
                            Text("Open settings", fontSize = 11.sp, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { onManualConfirm(false) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp),
                            shape = RoundedCornerShape(17.dp),
                            border = BorderStroke(1.dp, SubtleBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary)
                        ) {
                            Text("Reset check", fontSize = 11.sp, maxLines = 1, softWrap = false)
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onManualConfirm(true) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp),
                            shape = RoundedCornerShape(17.dp),
                            border = BorderStroke(1.dp, SubtleBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                        ) {
                            Text("Mark checked", fontSize = 11.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}
