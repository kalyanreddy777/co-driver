package com.example

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.service.BackgroundRunStatus
import com.example.service.SetupHelper
import com.example.service.SetupState
import com.example.service.UnusedAppStatus
import com.example.ui.CoPilotViewModel
import com.example.ui.SetupChecklist
import com.example.ui.UpdateAvailableDialog
import com.example.ui.screens.HisaabScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlanReferScreen
import com.example.ui.theme.CockpitCardElevated
import com.example.ui.theme.CockpitStroke
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateStopped
import com.example.ui.theme.SunlightTextMuted
import com.example.ui.theme.SunlightTextPrimary

enum class BottomNavTab(
    val routeId: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home_engine", "Home", Icons.Filled.PowerSettingsNew, Icons.Outlined.PowerSettingsNew),
    RIDES("rides_ledger", "Rides", Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong),
    PAYMENT("payment_pass", "Payment", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet)
}

class MainActivity : ComponentActivity() {
    private var setupState by mutableStateOf(SetupState())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setupState = SetupHelper.read(this)
        setContent {
            MyApplicationTheme {
                RideProfitCoPilotApp(
                    setupState = setupState,
                    onRefreshSetupState = { setupState = SetupHelper.read(this) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        setupState = SetupHelper.read(this)
    }
}

@Composable
fun RideProfitCoPilotApp(
    setupState: SetupState = SetupState(),
    onRefreshSetupState: () -> Unit = {},
    viewModel: CoPilotViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(BottomNavTab.HOME) }
    var showSetupDialog by rememberSaveable { mutableStateOf(false) }
    val activity = LocalContext.current as? Activity

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemPermissions()
                viewModel.resumePendingUpdateInstallIfPermitted()
                onRefreshSetupState()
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

    val setupPending = !setupState.accessibilityOn ||
        !setupState.batteryUnrestricted ||
        !setupState.notificationsOn ||
        setupState.backgroundRunStatus == BackgroundRunStatus.RESTRICTED ||
        setupState.unusedAppStatus == UnusedAppStatus.PAUSED_IF_UNUSED

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            MinimalTopBar(
                engineRunning = state.engineRunning,
                setupPending = setupPending,
                onOpenSetup = { showSetupDialog = true }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = CockpitSurface,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CockpitSurface)
                    .border(width = 1.dp, color = CockpitStroke)
                    .navigationBarsPadding()
                    .testTag("bottom_navigation_bar")
            ) {
                BottomNavTab.entries.forEach { tab ->
                    val isSelected = currentTab == tab
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { currentTab = tab },
                        modifier = Modifier.testTag("nav_tab_${tab.routeId}"),
                        icon = {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                modifier = Modifier.size(24.dp)
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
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
                        onToggleEngine = { viewModel.toggleEngineRunning() },
                        onMinPayoutChanged = { viewModel.updateMinPayout(it) },
                        onToggleAutoAccept = { viewModel.setAutoAcceptEnabled(it) },
                        onClearDiagnostics = { viewModel.clearDiagnosticLogs() }
                    )
                }

                BottomNavTab.RIDES -> {
                    HisaabScreen(state = state)
                }

                BottomNavTab.PAYMENT -> {
                    PlanReferScreen(
                        state = state,
                        onActivatePlan = { viewModel.activatePass(it) }
                    )
                }
            }
        }
    }

    if (showSetupDialog && activity != null) {
        Dialog(
            onDismissRequest = { showSetupDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                SetupChecklist(
                    state = setupState,
                    onAccessibility = { SetupHelper.openAccessibilitySettings(activity) },
                    onAppInfo = { SetupHelper.openAppInfo(activity) },
                    onBattery = { SetupHelper.requestBatteryUnrestricted(activity) },
                    onAutostart = { SetupHelper.openAutostart(activity) },
                    onUnusedApps = { SetupHelper.openUnusedAppSettings(activity) },
                    onNotifications = { SetupHelper.openNotificationSettings(activity) },
                    onClose = { showSetupDialog = false }
                )
            }
        }
    }

    UpdateAvailableDialog(
        updateState = updateState,
        onUpdateNow = { viewModel.startAppUpdateDownload() },
        onInstallReadyApk = { viewModel.installDownloadedApk() },
        onLater = { viewModel.dismissUpdatePopup() }
    )
}

@Composable
private fun MinimalTopBar(
    engineRunning: Boolean,
    setupPending: Boolean,
    onOpenSetup: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CockpitSurface)
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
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
                text = "Co-Pilot",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = SunlightTextPrimary
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (engineRunning) "ACTIVE" else "STANDBY",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = if (engineRunning) SunlightTextPrimary else SunlightTextMuted
            )

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(CockpitCardElevated)
                    .border(
                        width = 1.dp,
                        color = if (setupPending) SunlightTextPrimary else CockpitStroke,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable(onClick = onOpenSetup)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("setup_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Build,
                    contentDescription = "Setup",
                    tint = SunlightTextPrimary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Setup",
                    style = MaterialTheme.typography.labelLarge,
                    fontSize = 12.sp,
                    color = SunlightTextPrimary
                )
            }
        }
    }
}
