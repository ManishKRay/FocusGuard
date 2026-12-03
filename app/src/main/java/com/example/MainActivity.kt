package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.enforcement.ProtectionStatusChecker
import com.example.ui.FocusGuardViewModel
import com.example.ui.NavTab
import com.example.ui.PinFlowMode
import com.example.ui.UiEffect
import com.example.ui.components.ConfigureLockSheet
import com.example.ui.components.ExtendLockSheet
import com.example.ui.components.PinGateScreen
import com.example.ui.components.RestrictedSettingsDialog
import com.example.ui.screens.AppPickerScreen
import com.example.ui.screens.GuardDashboardScreen
import com.example.ui.screens.StatsScreen
import com.example.ui.screens.VaultSettingsScreen
import com.example.ui.theme.FocusGuardTheme
import com.example.ui.theme.FocusGuardTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FocusGuardApp()
        }
    }
}

private data class NavDestination(
    val tab: NavTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun FocusGuardApp(
    viewModel: FocusGuardViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingBackupPassphrase by remember { mutableStateOf("") }
    var pendingRestorePassphrase by remember { mutableStateOf("") }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                Lifecycle.Event.ON_START -> viewModel.onAppForegrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is UiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
                is UiEffect.LaunchShareIntent -> {
                    runCatching {
                        context.startActivity(Intent.createChooser(effect.intent, effect.chooserTitle))
                    }
                }
                is UiEffect.OpenSettingsIntent -> {
                    runCatching { context.startActivity(effect.intent) }
                }
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setDailyReminderEnabled(true)
        }
        viewModel.onAppForegrounded()
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null && pendingBackupPassphrase.isNotEmpty()) {
            viewModel.saveEncryptedBackupToUri(uri, pendingBackupPassphrase)
        }
        pendingBackupPassphrase = ""
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && pendingRestorePassphrase.isNotEmpty()) {
            viewModel.restoreEncryptedBackupFromUri(uri, pendingRestorePassphrase)
        }
        pendingRestorePassphrase = ""
    }

    val createPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) viewModel.exportPdfToUri(uri)
    }

    val createCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) viewModel.exportCsvToUri(uri)
    }

    val requestNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            viewModel.markExternalFlowLaunching()
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.markExternalFlowLaunching()
            runCatching { context.startActivity(ProtectionStatusChecker.createAppNotificationSettingsIntent(context)) }
        }
    }

    val openAccessibilitySettings: () -> Unit = {
        viewModel.preparePermissionActivationWindow()
        viewModel.markExternalFlowLaunching()
        runCatching { context.startActivity(ProtectionStatusChecker.createAccessibilitySettingsIntent()) }
    }

    val openAppInfoSettings: () -> Unit = {
        viewModel.preparePermissionActivationWindow()
        viewModel.markExternalFlowLaunching()
        runCatching { context.startActivity(ProtectionStatusChecker.createAppDetailsSettingsIntent(context)) }
    }

    val activateDeviceAdmin: () -> Unit = {
        viewModel.preparePermissionActivationWindow()
        viewModel.markExternalFlowLaunching()
        runCatching { context.startActivity(ProtectionStatusChecker.createDeviceAdminActivationIntent(context)) }
    }

    val openUsageAccessSettings: () -> Unit = {
        viewModel.preparePermissionActivationWindow()
        viewModel.markExternalFlowLaunching()
        runCatching { context.startActivity(ProtectionStatusChecker.createUsageAccessSettingsIntent()) }
    }

    val destinations = remember {
        listOf(
            NavDestination(NavTab.GUARD, R.string.nav_guard, Icons.Filled.Shield, Icons.Outlined.Shield, "nav_guard"),
            NavDestination(NavTab.APPS, R.string.nav_apps, Icons.Filled.Apps, Icons.Outlined.Apps, "nav_apps"),
            NavDestination(NavTab.STATS, R.string.nav_stats, Icons.Filled.BarChart, Icons.Outlined.BarChart, "nav_stats"),
            NavDestination(NavTab.VAULT, R.string.nav_vault, Icons.Filled.Tune, Icons.Outlined.Tune, "nav_vault")
        )
    }

    FocusGuardTheme(themePreference = state.themePreference) {
        val tokens = FocusGuardTokens.colors

        if (!state.isAppUnlocked || state.pinFlowMode != PinFlowMode.NONE) {
            PinGateScreen(
                mode = if (!state.isAppUnlocked) PinFlowMode.UNLOCK_APP else state.pinFlowMode,
                errorMessage = state.pinError,
                biometricAvailable = state.biometricAvailable,
                biometricEnabled = state.biometricEnabled,
                onVerifyPin = viewModel::submitPinForVerification,
                onNewPinConfirmed = viewModel::saveNewPin,
                onBiometricSuccess = viewModel::onBiometricUnlockSucceeded,
                onCancel = viewModel::cancelPinFlow
            )
            return@FocusGuardTheme
        }

        BackHandler(enabled = state.selectedTab != NavTab.GUARD) {
            viewModel.selectTab(NavTab.GUARD)
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp
                        ) {
                            destinations.forEach { dest ->
                                val selected = state.selectedTab == dest.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(dest.labelRes),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = tokens.shieldActiveContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            destinations.forEach { dest ->
                                val selected = state.selectedTab == dest.tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = tokens.shieldActiveContainer
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(max = 700.dp)
                        ) {
                            when (state.selectedTab) {
                                NavTab.GUARD -> GuardDashboardScreen(
                                    state = state,
                                    onOpenAppsPicker = { viewModel.selectTab(NavTab.APPS) },
                                    onExtendLock = viewModel::openExtendLockSheet,
                                    onPreviewShield = { lock ->
                                        viewModel.markExternalFlowLaunching()
                                        context.startActivity(viewModel.buildShieldPreviewIntent(lock))
                                    },
                                    onArchiveExpiredLock = viewModel::archiveExpiredLock,
                                    onSetupPin = viewModel::startPinSetup,
                                    onEnableAccessibility = openAccessibilitySettings,
                                    onOpenRestrictedSettingsGuide = viewModel::openRestrictedSettingsGuide,
                                    onEnableDeviceAdmin = activateDeviceAdmin,
                                    onEnableUsageAccess = openUsageAccessSettings,
                                    onRequestNotifications = requestNotifications
                                )

                                NavTab.APPS -> AppPickerScreen(
                                    state = state,
                                    onSearchChange = viewModel::updateAppsSearch,
                                    onSelectCategory = viewModel::selectCategory,
                                    onRefreshApps = viewModel::refreshInstalledApps,
                                    onAppSelected = viewModel::openConfigureLockSheet
                                )

                                NavTab.STATS -> StatsScreen(
                                    state = state,
                                    onShareStreak = viewModel::shareStreakCard,
                                    onGrantUsageAccess = openUsageAccessSettings
                                )

                                NavTab.VAULT -> VaultSettingsScreen(
                                    state = state,
                                    onSetupOrChangePin = viewModel::startChangePin,
                                    onDisablePin = viewModel::requestDisablePin,
                                    onToggleBiometric = viewModel::setBiometricEnabled,
                                    onToggleAntiTamper = viewModel::setAntiTamperEnabled,
                                    onToggleAlwaysProtectUninstall = viewModel::setAlwaysProtectUninstall,
                                    onToggleBlockSystemSettings = viewModel::setBlockSystemSettings,
                                    onToggleFallbackMonitor = viewModel::setFallbackMonitorEnabled,
                                    onCloseMaintenanceWindow = viewModel::closeMaintenanceWindowNow,
                                    onActivateAccessibility = openAccessibilitySettings,
                                    onDeactivatePermission = viewModel::requestPermissionDeactivate,
                                    onOpenRestrictedSettingsGuide = viewModel::openRestrictedSettingsGuide,
                                    onActivateDeviceAdmin = activateDeviceAdmin,
                                    onActivateUsageAccess = openUsageAccessSettings,
                                    onRequestNotificationPermission = requestNotifications,
                                    onToggleDailyReminder = viewModel::setDailyReminderEnabled,
                                    onToggleLockAlerts = viewModel::setLockAlertsEnabled,
                                    onSelectReminderTime = viewModel::setReminderTime,
                                    onSendTestNudge = viewModel::sendTestNudge,
                                    onSelectTheme = viewModel::setThemePreference,
                                    onRequestDriveBackup = { passphrase ->
                                        pendingBackupPassphrase = passphrase
                                        viewModel.markExternalFlowLaunching()
                                        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                                        createBackupLauncher.launch("FocusGuard_Vault_$stamp.fgbackup")
                                    },
                                    onRequestDriveRestore = { passphrase ->
                                        pendingRestorePassphrase = passphrase
                                        viewModel.markExternalFlowLaunching()
                                        openBackupLauncher.launch(arrayOf("*/*"))
                                    },
                                    onSavePdfExport = {
                                        viewModel.markExternalFlowLaunching()
                                        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                                        createPdfLauncher.launch("FocusGuard_Report_$stamp.pdf")
                                    },
                                    onSharePdfExport = viewModel::sharePdfReport,
                                    onSaveCsvExport = {
                                        viewModel.markExternalFlowLaunching()
                                        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                                        createCsvLauncher.launch("FocusGuard_Data_$stamp.csv")
                                    },
                                    onShareCsvExport = viewModel::shareCsvReport
                                )
                            }
                        }
                    }
                }
            }
        }

        state.selectedAppToConfigure?.let { app ->
            ConfigureLockSheet(
                app = app,
                onDismiss = viewModel::dismissConfigureLockSheet,
                onArmLock = { allowMins, lockMins, coolMins, note ->
                    viewModel.armTimedLock(app, allowMins, lockMins, coolMins, note)
                }
            )
        }

        state.selectedLockToExtend?.let { activeLock ->
            ExtendLockSheet(
                lock = activeLock,
                onDismiss = viewModel::dismissExtendLockSheet,
                onExtend = { extraLock, extraCool ->
                    viewModel.extendLock(activeLock, extraLock, extraCool)
                }
            )
        }

        if (state.showRestrictedSettingsGuide) {
            RestrictedSettingsDialog(
                onOpenAppInfo = openAppInfoSettings,
                onOpenAccessibilitySettings = openAccessibilitySettings,
                onOpenUsageAccess = openUsageAccessSettings,
                onDismiss = viewModel::dismissRestrictedSettingsGuide
            )
        }
    }
}
