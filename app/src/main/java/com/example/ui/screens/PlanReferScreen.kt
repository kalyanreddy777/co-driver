package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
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
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DarkBorder
import com.example.ui.theme.DarkCard
import com.example.ui.theme.InterFamily
import com.example.ui.theme.LimePrimary
import com.example.ui.theme.MainBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextOnDarkMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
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
            .background(MainBg)
            .testTag("payment_screen_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Pass & UPI",
                    style = MaterialTheme.typography.headlineLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Simple passes with direct UPI activation",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        // 1. Dark Active Plan Hero Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("subscription_status_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = DarkCard),
                border = BorderStroke(1.dp, DarkBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Active subscription",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextOnDarkMuted
                    )
                    Text(
                        text = if (hasActivePlan) state.userProfile.activePlanName else "No active pass",
                        style = MaterialTheme.typography.headlineMedium,
                        color = if (hasActivePlan) LimePrimary else CardWhite
                    )
                    Text(
                        text = if (hasActivePlan) {
                            "Expires $expiryDateStr (${state.countdownText})"
                        } else {
                            "Choose a pass below to activate via UPI"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextOnDarkMuted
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
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isPrimary) LimePrimary else CardWhite
        ),
        border = BorderStroke(1.dp, if (isPrimary) LimePrimary else SubtleBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isPrimary) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = DarkCard
                        ) {
                            Text(
                                text = "Best value",
                                style = MaterialTheme.typography.labelMedium,
                                fontSize = 11.sp,
                                color = LimePrimary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                }
                Text(
                    text = price,
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isPrimary) TextPrimary.copy(alpha = 0.8f) else TextSecondary
            )

            Button(
                onClick = onPayClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag(testTag),
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = DarkCard,
                    contentColor = if (isPrimary) LimePrimary else CardWhite
                )
            ) {
                Text(
                    text = buttonText,
                    style = MaterialTheme.typography.labelLarge,
                    fontSize = 15.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

private fun launchUpiPayment(context: Context, amountRupees: Int, planType: String) {
    try {
        val uri = Uri.parse(
            "upi://pay?pa=ridecopilot@upi&pn=SIdeRIde&tn=$planType&am=$amountRupees.00&cu=INR"
        )
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "No UPI app found on device", Toast.LENGTH_SHORT).show()
    }
}
