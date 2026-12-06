package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppLanguage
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PlanReferScreen(
    state: CoPilotUiState,
    strings: AppStrings,
    onVerifyPhoneOtp: (String) -> Unit,
    onActivatePlan: (String) -> Unit,
    onSimulateReferralReward: () -> Unit
) {
    val context = LocalContext.current
    val expiryFormatter = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val expiryDateStr = remember(state.userProfile.subscriptionExpiryMillis) {
        expiryFormatter.format(Date(state.userProfile.subscriptionExpiryMillis))
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("plan_refer_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Minimal Active Plan Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("subscription_status_card"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
                border = BorderStroke(1.dp, CockpitStroke)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = strings.activeSubscriptionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = SunlightTextMuted
                    )
                    Text(
                        text = if (state.language == AppLanguage.TELUGU) {
                            state.userProfile.activePlanNameTelugu
                        } else {
                            state.userProfile.activePlanName
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = SunlightTextPrimary
                    )
                    Text(
                        text = "${strings.expiresOnLabel}: $expiryDateStr (${state.countdownText})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SunlightTextSecondary
                    )
                }
            }
        }

        // 2. 24-Hour Daily Pass — ₹10
        item {
            MinimalPassCard(
                title = strings.dailyPassTitle,
                price = strings.dailyPassPrice,
                description = strings.dailyPassDesc,
                buttonText = "${strings.payViaUpiBtn} • ${strings.dailyPassPrice}",
                isPrimary = false,
                testTag = "pay_upi_daily_10_button",
                onPayClick = {
                    launchUpiPayment(context, 10, "DAILY_10")
                    onActivatePlan("DAILY_10")
                }
            )
        }

        // 3. 30-Day Pro Pass — ₹99
        item {
            MinimalPassCard(
                title = strings.proPassTitle,
                price = strings.proPassPrice,
                description = strings.proPassDesc,
                buttonText = "${strings.payViaUpiBtn} • ${strings.proPassPrice}",
                isPrimary = true,
                testTag = "pay_upi_pro_99_button",
                onPayClick = {
                    launchUpiPayment(context, 99, "PRO_99")
                    onActivatePlan("PRO_99")
                }
            )
        }

        // 4. Minimal Referral Reward Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("referral_reward_card"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
                border = BorderStroke(1.dp, CockpitStroke)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = strings.referralCardTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = SunlightTextPrimary
                    )
                    Text(
                        text = strings.referralCardSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SunlightTextMuted
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CockpitCardElevated)
                            .border(1.dp, CockpitStroke, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = strings.yourReferralCodeLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = SunlightTextMuted
                            )
                            Text(
                                text = state.userProfile.referralCode,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 20.sp,
                                color = SunlightTextPrimary
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                copyReferralCode(
                                    context = context,
                                    code = state.userProfile.referralCode,
                                    toastMsg = strings.codeCopiedToast
                                )
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("copy_referral_code_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CockpitStroke),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = SunlightTextPrimary)
                        ) {
                            Text(
                                text = strings.copyCodeBtn,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    Button(
                        onClick = {
                            shareReferralOnWhatsApp(
                                context = context,
                                code = state.userProfile.referralCode,
                                language = state.language
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("share_whatsapp_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SunlightTextPrimary,
                            contentColor = ObsidianBg
                        )
                    ) {
                        Text(
                            text = strings.shareWhatsAppBtn,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalPassCard(
    title: String,
    price: String,
    description: String,
    buttonText: String,
    isPrimary: Boolean,
    testTag: String,
    onPayClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
        border = BorderStroke(
            width = if (isPrimary) 1.5.dp else 1.dp,
            color = if (isPrimary) SunlightTextPrimary else CockpitStroke
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = SunlightTextPrimary
                )
                Text(
                    text = price,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp,
                    color = SunlightTextPrimary
                )
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = SunlightTextMuted
            )

            Button(
                onClick = onPayClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag(testTag),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isPrimary) SunlightTextPrimary else CockpitCardElevated,
                    contentColor = if (isPrimary) ObsidianBg else SunlightTextPrimary
                )
            ) {
                Text(
                    text = buttonText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun copyReferralCode(context: Context, code: String, toastMsg: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("Referral Code", code))
    Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
}

private fun shareReferralOnWhatsApp(context: Context, code: String, language: AppLanguage) {
    val shareMessage = if (language == AppLanguage.TELUGU) {
        "అన్నా, నేను ఆటో మరియు డెలివరీ బాడుగ లెక్క కోసం కో-పైలట్ యాప్ వాడుతున్నాను. నా కోడ్ $code వాడితే మన ఇద్దరికీ 3 రోజులు ఫ్రీ పాస్ వస్తుంది!"
    } else {
        "Join me on Ride Profit Co-Pilot. Use my referral code $code to get 3 Days Free Pass!"
    }

    val whatsappIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        setPackage("com.whatsapp")
        putExtra(Intent.EXTRA_TEXT, shareMessage)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    try {
        context.startActivity(whatsappIntent)
    } catch (_: Exception) {
        val chooser = Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareMessage)
            },
            "Share Referral Code"
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}

private fun launchUpiPayment(context: Context, amountRupees: Int, planType: String) {
    try {
        val uri = Uri.parse(
            "upi://pay?pa=ridecopilot@upi&pn=Ride%20Profit%20CoPilot&tn=$planType&am=$amountRupees.00&cu=INR"
        )
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
        }
    } catch (_: Exception) {
        // Fallback handled by state update
    }
}
