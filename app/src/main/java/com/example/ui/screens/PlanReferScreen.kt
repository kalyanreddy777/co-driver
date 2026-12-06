package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.CoPilotUiState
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
    onActivatePlan: (String) -> Unit
) {
    val context = LocalContext.current
    val expiryFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val hasActivePlan = state.userProfile.subscriptionExpiryMillis > System.currentTimeMillis()
    val expiryDateStr = remember(state.userProfile.subscriptionExpiryMillis) {
        if (hasActivePlan) expiryFormatter.format(Date(state.userProfile.subscriptionExpiryMillis)) else ""
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("payment_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Active Plan Status Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("subscription_status_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
                border = BorderStroke(1.dp, CockpitStroke)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "ACTIVE SUBSCRIPTION",
                        style = MaterialTheme.typography.labelMedium,
                        color = SunlightTextMuted
                    )
                    Text(
                        text = if (hasActivePlan) state.userProfile.activePlanName else "No Active Pass",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = SunlightTextPrimary
                    )
                    Text(
                        text = if (hasActivePlan) {
                            "Expires $expiryDateStr (${state.countdownText})"
                        } else {
                            "Choose a pass below to activate via UPI"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = SunlightTextSecondary
                    )
                }
            }
        }

        // 2. ₹10 / 24-Hour Pass
        item {
            UpiPassCard(
                title = "24-Hour Pass",
                price = "₹10",
                description = "Full auto-accept access for 24 hours",
                buttonText = "Pay ₹10 via UPI",
                isPrimary = false,
                testTag = "pay_upi_daily_10_button",
                onPayClick = {
                    launchUpiPayment(context, 10, "DAILY_10")
                    onActivatePlan("DAILY_10")
                }
            )
        }

        // 3. ₹99 / 30-Day Pro Pass
        item {
            UpiPassCard(
                title = "30-Day Pro Pass",
                price = "₹99",
                description = "Unlimited auto-accept access for 30 days",
                buttonText = "Pay ₹99 via UPI",
                isPrimary = true,
                testTag = "pay_upi_pro_99_button",
                onPayClick = {
                    launchUpiPayment(context, 99, "PRO_99")
                    onActivatePlan("PRO_99")
                }
            )
        }
    }
}

@Composable
private fun UpiPassCard(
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
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitCardBg),
        border = BorderStroke(
            width = if (isPrimary) 1.5.dp else 1.dp,
            color = if (isPrimary) SunlightTextPrimary else CockpitStroke
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    .height(52.dp)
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

private fun launchUpiPayment(context: Context, amountRupees: Int, planType: String) {
    try {
        val uri = Uri.parse(
            "upi://pay?pa=ridecopilot@upi&pn=Ride%20Profit%20CoPilot&tn=$planType&am=$amountRupees.00&cu=INR"
        )
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "No UPI app found on device", Toast.LENGTH_SHORT).show()
    }
}
