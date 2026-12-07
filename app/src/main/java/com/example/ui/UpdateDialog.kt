package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.service.AppUpdateInfo
import com.example.ui.theme.CockpitCardBg
import com.example.ui.theme.CockpitStroke
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SunlightTextMuted
import com.example.ui.theme.SunlightTextPrimary
import com.example.ui.theme.SunlightTextSecondary
import kotlin.math.roundToInt

data class AppUpdateUiState(
    val availableUpdate: AppUpdateInfo? = null,
    val dismissedForSession: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float? = null,
    val downloadedApkPath: String? = null,
    val needsUnknownAppsPermission: Boolean = false,
    val errorMessage: String? = null
)

@Composable
fun UpdateAvailableDialog(
    updateState: AppUpdateUiState,
    onUpdateNow: () -> Unit,
    onInstallReadyApk: () -> Unit,
    onLater: () -> Unit
) {
    val info = updateState.availableUpdate ?: return
    if (updateState.dismissedForSession) return

    Dialog(
        onDismissRequest = onLater,
        properties = DialogProperties(
            dismissOnBackPress = !updateState.isDownloading,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("app_update_dialog"),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
            border = BorderStroke(1.dp, CockpitStroke)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "New Update Available!",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = SunlightTextPrimary
                )

                Text(
                    text = "Latest version: ${info.displayVersion}",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = SunlightTextSecondary
                )

                Text(
                    text = info.releaseNotes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SunlightTextMuted
                )

                if (updateState.isDownloading) {
                    val progress = updateState.downloadProgress
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = SunlightTextPrimary,
                            trackColor = CockpitStroke
                        )
                        Text(
                            text = "Downloading update... ${(progress * 100f).roundToInt()}%",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = SunlightTextSecondary
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = SunlightTextPrimary,
                            trackColor = CockpitStroke
                        )
                        Text(
                            text = "Downloading update...",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = SunlightTextSecondary
                        )
                    }
                }

                if (updateState.needsUnknownAppsPermission) {
                    Text(
                        text = "Allow \"Install unknown apps\" for Co-Driver in Settings, then tap Install.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp,
                        color = SunlightTextSecondary
                    )
                }

                updateState.errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp,
                        color = SunlightTextPrimary
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onLater,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("update_later_button"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CockpitStroke),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = SunlightTextSecondary)
                    ) {
                        Text(
                            text = "Later",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val hasDownloadedApk = !updateState.downloadedApkPath.isNullOrBlank()
                    Button(
                        onClick = {
                            if (hasDownloadedApk) onInstallReadyApk() else onUpdateNow()
                        },
                        enabled = !updateState.isDownloading,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("update_now_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SunlightTextPrimary,
                            contentColor = ObsidianBg,
                            disabledContainerColor = CockpitStroke,
                            disabledContentColor = SunlightTextMuted
                        )
                    ) {
                        Text(
                            text = when {
                                updateState.isDownloading -> "Downloading..."
                                hasDownloadedApk -> "Install"
                                else -> "Update Now"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
