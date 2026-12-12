package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
import com.example.service.AppUpdateNotificationManager
import com.example.service.BackgroundRunStatus
import com.example.service.SetupHelper
import com.example.service.SetupState
import com.example.service.UnusedAppStatus
import com.example.service.UpdateNotificationPayload
import com.example.ui.CoPilotViewModel
import com.example.ui.SetupChecklist
import com.example.ui.UpdateAvailableDialog
import com.example.ui.components.LivePulseDot
import com.example.ui.screens.HisaabScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlanReferScreen
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DarkCard
import com.example.ui.theme.LimePressed
import com.example.ui.theme.LimePrimary
import com.example.ui.theme.MainBg
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.SoftPillBg
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

enum class BottomNavTab(
    val routeId: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home_engine", "Home", Icons.Filled.Home, Icons.Outlined.Home),
    RIDES("rides_ledger", "Rides", Icons.Filled.DirectionsCar, Icons.Outlined.DirectionsCar),
    PAYMENT("payment_pass", "Payment", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet)
}

class MainActivity : ComponentActivity() {
    private var setupState by mutableStateOf(SetupState())
    private var pendingUpdatePayload by mutableStateOf<UpdateNotificationPayload?>(null)

    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        setupState = SetupHelper.read(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        AppUpdateNotificationManager.ensureNotificationChannel(this)
        AppUpdateNotificationManager.syncTopicSubscription(this)
        if (AppUpdateNotificationManager.shouldRequestNotificationPermission(this)) {
            AppUpdateNotificationManager.markNotificationPermissionPrompted(this)
            requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        handleIncomingUpdateIntent(intent)
        setupState = SetupHelper.read(this)
        setContent {
            MyApplicationTheme {
                RideProfitCoPilotApp(
                    setupState = setupState,
                    pendingUpdateNotification = pendingUpdatePayload,
                    onConsumeUpdateNotification = { pendingUpdatePayload = null },
                    onRefreshSetupState = { setupState = SetupHelper.read(this) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingUpdateIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        setupState = SetupHelper.read(this)
    }

    private fun handleIncomingUpdateIntent(incomingIntent: Intent?) {
        val parsed = AppUpdateNotificationManager.parseUpdateIntent(incomingIntent)
        if (parsed != null) {
            pendingUpdatePayload = parsed
            AppUpdateNotificationManager.consumeUpdateExtras(incomingIntent)
        }
    }
}

@Composable
fun RideProfitCoPilotApp(
    setupState: SetupState = SetupState(),
    pendingUpdateNotification: UpdateNotificationPayload? = null,
    onConsumeUpdateNotification: () -> Unit = {},
    onRefreshSetupState: () -> Unit = {},
    viewModel: CoPilotViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    var currentTab by rememberSaveable { mutableStateOf(BottomNavTab.HOME) }
    var showSetupDialog by rememberSaveable { mutableStateOf(false) }
    val activity = LocalContext.current as? Activity

    LaunchedEffect(pendingUpdateNotification) {
        val payload = pendingUpdateNotification ?: return@LaunchedEffect
        viewModel.openUpdateFromNotification(payload)
        onConsumeUpdateNotification()
    }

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
        (setupState.backgroundRunStatus == BackgroundRunStatus.UNVERIFIABLE && !setupState.autostartManuallyConfirmed) ||
        setupState.unusedAppStatus == UnusedAppStatus.PAUSED_IF_UNUSED

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MainBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (currentTab != BottomNavTab.HOME) {
                MinimalTopBar(
                    engineRunning = state.engineRunning,
                    setupPending = setupPending,
                    onOpenSetup = { showSetupDialog = true }
                )
            }
        },
        bottomBar = {
            CircularBottomNavBar(
                currentTab = currentTab,
                onSelectTab = { currentTab = it }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                },
                label = "tab_transition"
            ) { tab ->
                when (tab) {
                    BottomNavTab.HOME -> {
                        HomeScreen(
                            state = state,
                            onToggleEngine = { viewModel.toggleEngineRunning() },
                            onMinPayoutChanged = { viewModel.updateMinPayout(it) },
                            onToggleAutoAccept = { viewModel.setAutoAcceptEnabled(it) },
                            onClearDiagnostics = { viewModel.clearDiagnosticLogs() },
                            setupPending = setupPending,
                            onOpenSetup = { showSetupDialog = true }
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
    }

    if (showSetupDialog && activity != null) {
        Dialog(
            onDismissRequest = { showSetupDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                SetupChecklist(
                    state = setupState,
                    onAccessibility = { SetupHelper.openAccessibilitySettings(activity) },
                    onAppInfo = { SetupHelper.openAppInfo(activity) },
                    onBattery = { SetupHelper.requestBatteryUnrestricted(activity) },
                    onAutostart = { SetupHelper.openAutostart(activity) },
                    onManualAutostartConfirm = { confirmed ->
                        SetupHelper.setAutostartManualConfirmation(activity, confirmed)
                        onRefreshSetupState()
                    },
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
private fun CircularBottomNavBar(
    currentTab: BottomNavTab,
    onSelectTab: (BottomNavTab) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bottom_navigation_bar"),
        color = MainBg
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = SubtleBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavTab.entries.forEach { tab ->
                    val isSelected = currentTab == tab
                    val circleColor by animateColorAsState(
                        targetValue = if (isSelected) LimePrimary else SoftPillBg,
                        animationSpec = tween(200),
                        label = "nav_circle_color"
                    )
                    val interactionSource = remember { MutableInteractionSource() }

                    Column(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 64.dp)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onSelectTab(tab) }
                            )
                            .testTag("nav_tab_${tab.routeId}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(circleColor)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) LimePressed.copy(alpha = 0.45f) else SubtleBorder,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = if (isSelected) TextPrimary else TextPrimary.copy(alpha = 0.72f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) TextPrimary else TextSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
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
            .background(MainBg)
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_sideride_logo),
                contentDescription = "SIdeRIde",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(30.dp)
                    .aspectRatio(832f / 504f, matchHeightConstraintsFirst = true)
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = if (engineRunning) LimePrimary else CardWhite,
                border = BorderStroke(1.dp, if (engineRunning) LimePressed.copy(alpha = 0.4f) else SubtleBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LivePulseDot(
                        active = engineRunning,
                        activeColor = TextPrimary,
                        inactiveColor = TextSecondary
                    )
                    Text(
                        text = if (engineRunning) "Running" else "Stopped",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (engineRunning) TextPrimary else TextSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .defaultMinSize(minWidth = 76.dp, minHeight = 40.dp)
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onOpenSetup)
                .testTag("setup_button"),
            shape = RoundedCornerShape(50),
            color = if (setupPending) DarkCard else CardWhite,
            border = BorderStroke(1.dp, if (setupPending) DarkCard else SubtleBorder)
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Setup",
                    style = MaterialTheme.typography.labelLarge,
                    fontSize = 13.sp,
                    color = if (setupPending) LimePrimary else TextPrimary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
