package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.service.SetupState
import com.example.ui.theme.CockpitCardBg
import com.example.ui.theme.CockpitCardElevated
import com.example.ui.theme.CockpitStroke
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SunlightTextMuted
import com.example.ui.theme.SunlightTextPrimary
import com.example.ui.theme.SunlightTextSecondary

@Composable
fun SetupChecklist(
    state: SetupState,
    onAccessibility: () -> Unit,
    onAppInfo: () -> Unit,
    onBattery: () -> Unit,
    onAutostart: () -> Unit,
    onUnusedApps: () -> Unit,
    onNotifications: () -> Unit,
    onClose: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("setup_checklist_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
        border = BorderStroke(1.dp, CockpitStroke)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Setup (one time)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = SunlightTextPrimary
            )

            SetupStepRow(
                label = "1. Accessibility service",
                done = state.accessibilityOn,
                action = "Open",
                onClick = onAccessibility
            )

            if (state.needsRestrictedSettingsHint && !state.accessibilityOn) {
                Text(
                    text = "Toggle greyed out? App info → ⋮ menu → Allow restricted settings, then try again.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SunlightTextMuted
                )
                OutlinedButton(
                    onClick = onAppInfo,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CockpitStroke),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SunlightTextPrimary)
                ) {
                    Text("Open App info")
                }
            }

            SetupStepRow(
                label = "2. Battery: No restrictions",
                done = state.batteryUnrestricted,
                action = "Allow",
                onClick = onBattery
            )

            SetupStepRow(
                label = "3. Notifications (engine status)",
                done = state.notificationsOn,
                action = "Allow",
                onClick = onNotifications
            )

            SetupStepRow(
                label = "4. Autostart / background run",
                done = null,
                action = "Open",
                onClick = onAutostart
            )

            SetupStepRow(
                label = "5. Turn off \"Pause app activity if unused\"",
                done = null,
                action = "Open",
                onClick = onUnusedApps
            )

            if (onClose != null) {
                Button(
                    onClick = onClose,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(top = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitCardElevated,
                        contentColor = SunlightTextPrimary
                    )
                ) {
                    Text(
                        text = "Close",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupStepRow(
    label: String,
    done: Boolean?,
    action: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        val mark = when (done) {
            true -> "✅ "
            false -> "⬜ "
            null -> "▫️ "
        }
        Text(
            text = mark + label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (done == true) SunlightTextSecondary else SunlightTextPrimary,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        )
        if (done != true) {
            Button(
                onClick = onClick,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SunlightTextPrimary,
                    contentColor = ObsidianBg
                )
            ) {
                Text(
                    text = action,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
