package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardMembership
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.CardMembership
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.CoPilotViewModel
import com.example.ui.LiveHudAlert
import com.example.ui.i18n.BilingualStrings
import com.example.ui.screens.HisaabScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlanReferScreen
import com.example.ui.screens.ProfitRulesScreen
import com.example.ui.theme.CockpitCardElevated
import com.example.ui.theme.CockpitStroke
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateStopped
import com.example.ui.theme.SunlightTextMuted
import com.example.ui.theme.SunlightTextPrimary
import com.example.ui.theme.SunlightTextSecondary

enum class BottomNavTab(
    val routeId: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home_engine", Icons.Filled.PowerSettingsNew, Icons.Outlined.PowerSettingsNew),
    PROFIT_RULES("profit_rules", Icons.Filled.Tune, Icons.Outlined.Tune),
    HISAAB("hisaab_ledger", Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong),
    PLAN_REFER("plan_refer", Icons.Filled.CardMembership, Icons.Outlined.CardMembership)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                RideProfitCoPilotApp()
            }
        }
    }
}

@Composable
fun RideProfitCoPilotApp(
    viewModel: CoPilotViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = BilingualStrings.english
    var currentTab by rememberSaveable { mutableStateOf(BottomNavTab.HOME) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    if (currentTab != BottomNavTab.HOME) {
        BackHandler {
            currentTab = BottomNavTab.HOME
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            MinimalTopBar(
                title = strings.appTitle,
                engineRunning = state.engineRunning,
                onSpeakScreenHelp = {
                    viewModel.speakScreenHelp(currentTab.ordinal)
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = CockpitSurface,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .border(
                        width = 1.dp,
                        color = CockpitStroke
                    )
                    .testTag("bottom_navigation_bar")
            ) {
                BottomNavTab.entries.forEach { tab ->
                    val isSelected = currentTab == tab
                    val label = when (tab) {
                        BottomNavTab.HOME -> strings.navHome
                        BottomNavTab.PROFIT_RULES -> strings.navRules
                        BottomNavTab.HISAAB -> strings.navHisaab
                        BottomNavTab.PLAN_REFER -> strings.navPlan
                    }
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { currentTab = tab },
                        modifier = Modifier.testTag("nav_tab_${tab.routeId}"),
                        icon = {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = label,
                                modifier = Modifier.size(24.dp)
                            )
                        },
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = ObsidianBg,
                            selectedTextColor = SunlightTextPrimary,
                            indicatorColor = SunlightTextPrimary,
                            unselectedIconColor = SunlightTextMuted,
                            unselectedTextColor = SunlightTextMuted
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                BottomNavTab.HOME -> {
                    HomeScreen(
                        state = state,
                        strings = strings,
                        onSelectPreset = { viewModel.selectVehiclePreset(it) },
                        onToggleEngine = { viewModel.toggleEngineRunning() },
                        onSelectMode = { viewModel.setEngineMode(it) },
                        onTogglePlatform = { viewModel.togglePlatform(it) },
                        onToggleAutoPause = { viewModel.setAutoPauseOtherApps(it) },
                        onResumePausedApps = { viewModel.resumeAllPlatformsAfterTrip() },
                        onResetAntiBanCooldown = { viewModel.resetAntiBanCooldown() },
                        onSimulateRide = { profitable ->
                            viewModel.simulateRideAndAnnounce(forceProfitable = profitable)
                        },
                        onRefreshPermissions = { viewModel.refreshSystemPermissions() }
                    )
                }

                BottomNavTab.PROFIT_RULES -> {
                    ProfitRulesScreen(
                        state = state,
                        strings = strings,
                        onSelectPreset = { viewModel.selectVehiclePreset(it) },
                        onMinPayoutChanged = { viewModel.updateMinPayout(it) },
                        onMinTrueRateChanged = { viewModel.updateMinTrueRate(it) },
                        onMaxPickupKmChanged = { viewModel.updateMaxPickupKm(it) },
                        onDailyAutoAcceptLimitChanged = { viewModel.updateDailyAutoAcceptLimit(it) },
                        onAddZoneTag = { name, type -> viewModel.addZoneTag(name, type) },
                        onRemoveZoneTag = { viewModel.removeZoneTag(it) },
                        onToggleTtsVoice = { viewModel.setTtsVoiceEnabled(it) },
                        onToggleFakeUpiVerifier = { viewModel.setFakeUpiVerifierEnabled(it) },
                        onTestRideVoice = { viewModel.simulateRideAndAnnounce(forceProfitable = true) },
                        onTestUpiVoice = { viewModel.triggerUpiVoiceVerificationTest() }
                    )
                }

                BottomNavTab.HISAAB -> {
                    HisaabScreen(
                        state = state,
                        strings = strings,
                        onFilterSelected = { viewModel.setHisaabFilter(it) },
                        onSimulateNewRide = { viewModel.simulateRideAndAnnounce(forceProfitable = null) },
                        onClearHistory = { viewModel.clearRideHistory() }
                    )
                }

                BottomNavTab.PLAN_REFER -> {
                    PlanReferScreen(
                        state = state,
                        strings = strings,
                        onVerifyPhoneOtp = { viewModel.verifyPhoneOtp(it) },
                        onActivatePlan = { viewModel.activatePass(it) },
                        onSimulateReferralReward = { viewModel.simulateReferralReward() }
                    )
                }
            }

            AnimatedVisibility(
                visible = state.liveHudAlert != null,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                state.liveHudAlert?.let { alert ->
                    MinimalHudAlertBanner(
                        alert = alert,
                        onDismiss = { viewModel.dismissLiveHudAlert() }
                    )
                }
            }
        }
    }
}

@Composable
private fun MinimalTopBar(
    title: String,
    engineRunning: Boolean,
    onSpeakScreenHelp: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitSurface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (engineRunning) SunlightTextPrimary else SlateStopped)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = SunlightTextPrimary
            )
        }

        // Single Telugu Voice Guide Button (UI stays English, Voice speaks native Telugu)
        Row(
            modifier = Modifier
                .height(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SunlightTextPrimary)
                .clickable(onClick = onSpeakScreenHelp)
                .padding(horizontal = 14.dp)
                .testTag("voice_help_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.VolumeUp,
                contentDescription = "Telugu Voice Guide",
                tint = ObsidianBg,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Voice (తెలుగు)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = ObsidianBg
            )
        }
    }
}

@Composable
private fun MinimalHudAlertBanner(
    alert: LiveHudAlert,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("floating_hud_alert_banner"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitCardElevated),
        border = BorderStroke(1.dp, SunlightTextPrimary)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = alert.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = SunlightTextPrimary
                )
                Text(
                    text = alert.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SunlightTextSecondary
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("dismiss_hud_alert_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss",
                    tint = SunlightTextPrimary
                )
            }
        }
    }
}
