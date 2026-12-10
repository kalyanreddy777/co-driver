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
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DarkCard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LimePrimary
import com.example.ui.theme.SoftPillBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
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
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = CardWhite),
            border = BorderStroke(1.dp, SubtleBorder),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "New Update Available!",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )

                Text(
                    text = "Latest version: ${info.displayVersion}",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = TextPrimary
                )

                Text(
                    text = info.releaseNotes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )

                if (updateState.isDownloading) {
                    val progress = updateState.downloadProgress
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = LimePrimary,
                            trackColor = SoftPillBg
                        )
                        Text(
                            text = "Downloading update... ${(progress * 100f).roundToInt()}%",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = LimePrimary,
                            trackColor = SoftPillBg
                        )
                        Text(
                            text = "Downloading update...",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }

                if (updateState.needsUnknownAppsPermission) {
                    Text(
                        text = "Allow \"Install unknown apps\" for SIdeRIde in Settings, then tap Install.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp,
                        color = TextPrimary
                    )
                }

                updateState.errorMessage?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error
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
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, SubtleBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary)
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
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DarkCard,
                            contentColor = LimePrimary,
                            disabledContainerColor = SoftPillBg,
                            disabledContentColor = TextSecondary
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
