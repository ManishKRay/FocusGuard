package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveAppLock
import com.example.data.AppCategory
import com.example.data.DailyStatPoint
import com.example.data.FocusGuardDatabase
import com.example.data.FocusGuardRepository
import com.example.data.InstalledAppInfo
import com.example.data.InstalledAppsProvider
import com.example.data.LockEnforcementStore
import com.example.data.LockHistoryItem
import com.example.data.LockPhase
import com.example.data.StreakSummary
import com.example.data.UsageStatsHelper
import com.example.enforcement.FocusGuardMonitorService
import com.example.enforcement.LockOverlayActivity
import com.example.enforcement.ProtectionHealth
import com.example.enforcement.ProtectionStatusChecker
import com.example.export.ReportExportManager
import com.example.notifications.NotificationScheduler
import com.example.security.BiometricHelper
import com.example.security.CryptoManager
import com.example.security.SecurityPrefs
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class NavTab {
    GUARD,
    APPS,
    STATS,
    VAULT
}

enum class PinFlowMode {
    NONE,
    UNLOCK_APP,
    SETUP_NEW,
    CHANGE_VERIFY_OLD,
    CHANGE_SET_NEW,
    DISABLE_VERIFY,
    VERIFY_FOR_DEACTIVATE
}

enum class PermissionDeactivateAction {
    DEVICE_ADMIN,
    ACCESSIBILITY,
    USAGE_ACCESS,
    NOTIFICATIONS,
    DISABLE_ALWAYS_PROTECT_UNINSTALL,
    DISABLE_BLOCK_SYSTEM_SETTINGS
}

data class FocusGuardUiState(
    val selectedTab: NavTab = NavTab.GUARD,
    val isPinConfigured: Boolean = false,
    val isAppUnlocked: Boolean = true,
    val pinFlowMode: PinFlowMode = PinFlowMode.NONE,
    val pinError: String? = null,
    val biometricAvailable: Boolean = false,
    val biometricEnabled: Boolean = false,
    val antiTamperEnabled: Boolean = true,
    val alwaysProtectUninstall: Boolean = true,
    val blockSystemSettings: Boolean = false,
    val fallbackMonitorEnabled: Boolean = true,
    val maintenanceWindowSecondsRemaining: Int = 0,
    val showRestrictedSettingsGuide: Boolean = false,
    val hardwareKeystoreActive: Boolean = true,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val dailyReminderEnabled: Boolean = true,
    val lockAlertsEnabled: Boolean = true,
    val reminderHour: Int = 21,
    val reminderMinute: Int = 0,
    val lastBackupTimestamp: Long = 0L,
    val protectionHealth: ProtectionHealth = ProtectionHealth(
        accessibilityEnabled = false,
        deviceAdminActive = false,
        usageAccessGranted = false,
        notificationsGranted = false,
        pinConfigured = false
    ),
    val activeLocks: List<ActiveAppLock> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val appIcons: Map<String, android.graphics.Bitmap> = emptyMap(),
    val appsSearchQuery: String = "",
    val selectedCategory: AppCategory? = null,
    val weeklyStats: List<DailyStatPoint> = emptyList(),
    val streakSummary: StreakSummary = StreakSummary(0, 0, 0, 0, 0, "Ready to Start"),
    val lockHistory: List<LockHistoryItem> = emptyList(),
    val selectedAppToConfigure: InstalledAppInfo? = null,
    val selectedLockToExtend: ActiveAppLock? = null
) {
    val hasAnyActiveRestriction: Boolean
        get() = activeLocks.any { it.isUnbreakableActive }
}

sealed class UiEffect {
    data class ShowMessage(val message: String) : UiEffect()
    data class LaunchShareIntent(val intent: Intent, val chooserTitle: String) : UiEffect()
    data class OpenSettingsIntent(val intent: Intent) : UiEffect()
}

class FocusGuardViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val cryptoManager = CryptoManager()
    private val securityPrefs = SecurityPrefs(appContext, cryptoManager)
    private val database = FocusGuardDatabase.getInstance(appContext)
    private val usageStatsHelper = UsageStatsHelper(appContext)
    private val notificationScheduler = NotificationScheduler(appContext)
    private val installedAppsProvider = InstalledAppsProvider(appContext)

    private val repository = FocusGuardRepository(
        context = appContext,
        dao = database.dao(),
        cryptoManager = cryptoManager,
        securityPrefs = securityPrefs,
        usageStatsHelper = usageStatsHelper,
        notificationScheduler = notificationScheduler
    )

    private val initialPinConfigured = securityPrefs.isPinConfigured()

    private val _uiState = MutableStateFlow(
        FocusGuardUiState(
            isPinConfigured = initialPinConfigured,
            isAppUnlocked = !initialPinConfigured,
            pinFlowMode = if (initialPinConfigured) PinFlowMode.UNLOCK_APP else PinFlowMode.NONE,
            biometricAvailable = BiometricHelper.isBiometricAvailable(appContext),
            biometricEnabled = securityPrefs.isBiometricEnabled(),
            antiTamperEnabled = securityPrefs.isAntiTamperEnabled(),
            alwaysProtectUninstall = securityPrefs.isAlwaysProtectUninstallEnabled(),
            blockSystemSettings = securityPrefs.isBlockSystemSettingsEnabled(),
            fallbackMonitorEnabled = securityPrefs.isFallbackMonitorEnabled(),
            hardwareKeystoreActive = cryptoManager.isHardwareKeystoreAvailable(),
            themePreference = securityPrefs.getThemePreference(),
            dailyReminderEnabled = securityPrefs.isDailyReminderEnabled(),
            lockAlertsEnabled = securityPrefs.isLockAlertsEnabled(),
            reminderHour = securityPrefs.getReminderHour(),
            reminderMinute = securityPrefs.getReminderMinute(),
            lastBackupTimestamp = securityPrefs.getLastBackupTimestamp(),
            protectionHealth = ProtectionStatusChecker.checkHealth(appContext, initialPinConfigured)
        )
    )
    val uiState: StateFlow<FocusGuardUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<UiEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<UiEffect> = _effects.asSharedFlow()

    private var rawLockEntities: List<com.example.data.AppLockEntity> = emptyList()
    private var suppressNextRelock = false
    private var hasBeenBackgrounded = false
    private var pendingDeactivateAction: PermissionDeactivateAction? = null

    init {
        notificationScheduler.ensureChannelsCreated()
        if (securityPrefs.isDailyReminderEnabled()) {
            notificationScheduler.scheduleDailyReminder(
                securityPrefs.getReminderHour(),
                securityPrefs.getReminderMinute()
            )
        }

        viewModelScope.launch {
            repository.observeActiveLockEntities().collect { entities ->
                rawLockEntities = entities
                recomputeLiveLocks()
            }
        }

        viewModelScope.launch {
            repository.observeRecentDailyStats().collect { stats ->
                val (weekly, streak) = repository.buildWeeklyChartAndStreak(stats)
                _uiState.update {
                    it.copy(weeklyStats = weekly, streakSummary = streak)
                }
            }
        }

        viewModelScope.launch {
            repository.observeLockHistory().collect { history ->
                _uiState.update { it.copy(lockHistory = history) }
            }
        }

        // Live 1-second ticker for countdowns, phase transitions, and maintenance window timer
        viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val maintSec = (LockEnforcementStore.remainingMaintenanceWindowMillis() / 1000L).toInt()
                if (maintSec != _uiState.value.maintenanceWindowSecondsRemaining) {
                    _uiState.update { it.copy(maintenanceWindowSecondsRemaining = maintSec) }
                }
                if (rawLockEntities.isNotEmpty()) {
                    val hadExpired = recomputeLiveLocks()
                    if (hadExpired) {
                        repository.syncEnforcementAndStats()
                    }
                }
            }
        }

        viewModelScope.launch {
            repository.syncEnforcementAndStats()
            refreshInstalledApps()
        }
    }

    fun selectTab(tab: NavTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun updateAppsSearch(query: String) {
        _uiState.update { it.copy(appsSearchQuery = query) }
    }

    fun selectCategory(category: AppCategory?) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun openRestrictedSettingsGuide() {
        _uiState.update { it.copy(showRestrictedSettingsGuide = true) }
    }

    fun dismissRestrictedSettingsGuide() {
        _uiState.update { it.copy(showRestrictedSettingsGuide = false) }
    }

    fun markExternalFlowLaunching() {
        suppressNextRelock = true
    }

    /**
     * When the user is already unlocked inside FocusGuard and taps "Activate" for a missing
     * permission while zero locks are active, grant a brief 30s window so System Settings
     * blocking does not prevent granting that permission. Strictly refused if any lock is active.
     */
    fun preparePermissionActivationWindow() {
        if (!_uiState.value.hasAnyActiveRestriction && _uiState.value.blockSystemSettings) {
            if (LockEnforcementStore.openMaintenanceWindow(appContext, 30_000L)) {
                _uiState.update { it.copy(maintenanceWindowSecondsRemaining = 30) }
            }
        }
    }

    fun onAppBackgrounded() {
        hasBeenBackgrounded = true
    }

    fun onAppForegrounded() {
        val pinConfigured = securityPrefs.isPinConfigured()
        val health = ProtectionStatusChecker.checkHealth(appContext, pinConfigured)
        val maintSec = (LockEnforcementStore.remainingMaintenanceWindowMillis() / 1000L).toInt()
        _uiState.update { state ->
            val shouldLock = hasBeenBackgrounded && !suppressNextRelock && pinConfigured && state.pinFlowMode == PinFlowMode.NONE
            state.copy(
                protectionHealth = health,
                maintenanceWindowSecondsRemaining = maintSec,
                biometricAvailable = BiometricHelper.isBiometricAvailable(appContext),
                isAppUnlocked = if (shouldLock) false else state.isAppUnlocked,
                pinFlowMode = if (shouldLock) PinFlowMode.UNLOCK_APP else state.pinFlowMode,
                pinError = if (shouldLock) null else state.pinError
            )
        }
        suppressNextRelock = false
        hasBeenBackgrounded = false

        viewModelScope.launch {
            repository.syncEnforcementAndStats()
            refreshProtectionHealth()
        }
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            val apps = installedAppsProvider.loadLaunchableApps()
            val icons = HashMap<String, android.graphics.Bitmap>(apps.size)
            apps.forEach { app ->
                app.iconBitmap?.let { icons[app.packageName] = it }
            }
            _uiState.update { it.copy(installedApps = apps, appIcons = icons) }
        }
    }

    private fun refreshProtectionHealth() {
        val health = ProtectionStatusChecker.checkHealth(appContext, securityPrefs.isPinConfigured())
        _uiState.update { it.copy(protectionHealth = health) }
    }

    // --- PIN, Biometric & Gated Permission Deactivation ---

    fun startPinSetup() {
        _uiState.update { it.copy(pinFlowMode = PinFlowMode.SETUP_NEW, pinError = null) }
    }

    fun startChangePin() {
        if (!securityPrefs.isPinConfigured()) {
            startPinSetup()
        } else {
            _uiState.update { it.copy(pinFlowMode = PinFlowMode.CHANGE_VERIFY_OLD, pinError = null) }
        }
    }

    fun requestDisablePin() {
        if (_uiState.value.hasAnyActiveRestriction) {
            emitMessage("Anti-Tamper Active: PIN protection cannot be removed while a timer, lock, or cooldown is running.")
            return
        }
        _uiState.update { it.copy(pinFlowMode = PinFlowMode.DISABLE_VERIFY, pinError = null) }
    }

    /**
     * Strictly gates permission deactivation behind (1) zero active locks/timers AND (2) Guard PIN / Biometrics.
     */
    fun requestPermissionDeactivate(action: PermissionDeactivateAction) {
        if (_uiState.value.hasAnyActiveRestriction) {
            emitMessage("Anti-Tamper Active: Permissions cannot be deactivated while any timer, lock, or cooldown is running.")
            return
        }
        if (securityPrefs.isPinConfigured()) {
            pendingDeactivateAction = action
            _uiState.update { it.copy(pinFlowMode = PinFlowMode.VERIFY_FOR_DEACTIVATE, pinError = null) }
        } else {
            executeAuthorizedDeactivate(action)
        }
    }

    fun closeMaintenanceWindowNow() {
        LockEnforcementStore.closeMaintenanceWindow()
        _uiState.update { it.copy(maintenanceWindowSecondsRemaining = 0) }
        emitMessage("Anti-Uninstall Shield re-locked immediately.")
    }

    fun cancelPinFlow() {
        val mode = _uiState.value.pinFlowMode
        if (mode != PinFlowMode.UNLOCK_APP) {
            pendingDeactivateAction = null
            _uiState.update { it.copy(pinFlowMode = PinFlowMode.NONE, pinError = null) }
        }
    }

    fun submitPinForVerification(pin: String) {
        when (_uiState.value.pinFlowMode) {
            PinFlowMode.UNLOCK_APP -> {
                if (securityPrefs.verifyPin(pin)) {
                    _uiState.update {
                        it.copy(isAppUnlocked = true, pinFlowMode = PinFlowMode.NONE, pinError = null)
                    }
                } else {
                    _uiState.update { it.copy(pinError = "Incorrect PIN. Access denied.") }
                }
            }
            PinFlowMode.CHANGE_VERIFY_OLD -> {
                if (securityPrefs.verifyPin(pin)) {
                    _uiState.update { it.copy(pinFlowMode = PinFlowMode.CHANGE_SET_NEW, pinError = null) }
                } else {
                    _uiState.update { it.copy(pinError = "Current PIN is incorrect.") }
                }
            }
            PinFlowMode.DISABLE_VERIFY -> {
                if (_uiState.value.hasAnyActiveRestriction) {
                    _uiState.update { it.copy(pinFlowMode = PinFlowMode.NONE, pinError = null) }
                    emitMessage("Cannot remove PIN while a lock or timer is active.")
                    return
                }
                if (securityPrefs.verifyPin(pin)) {
                    securityPrefs.clearPin()
                    val health = ProtectionStatusChecker.checkHealth(appContext, false)
                    _uiState.update {
                        it.copy(
                            isPinConfigured = false,
                            biometricEnabled = false,
                            isAppUnlocked = true,
                            pinFlowMode = PinFlowMode.NONE,
                            pinError = null,
                            protectionHealth = health
                        )
                    }
                    emitMessage("Guard PIN removed.")
                } else {
                    _uiState.update { it.copy(pinError = "Incorrect PIN.") }
                }
            }
            PinFlowMode.VERIFY_FOR_DEACTIVATE -> {
                if (securityPrefs.verifyPin(pin)) {
                    val action = pendingDeactivateAction
                    pendingDeactivateAction = null
                    _uiState.update { it.copy(pinFlowMode = PinFlowMode.NONE, pinError = null) }
                    if (action != null) {
                        executeAuthorizedDeactivate(action)
                    }
                } else {
                    _uiState.update { it.copy(pinError = "Incorrect PIN. Deactivation denied.") }
                }
            }
            else -> Unit
        }
    }

    fun saveNewPin(newPin: String) {
        securityPrefs.savePin(newPin)
        val health = ProtectionStatusChecker.checkHealth(appContext, true)
        _uiState.update {
            it.copy(
                isPinConfigured = true,
                isAppUnlocked = true,
                pinFlowMode = PinFlowMode.NONE,
                pinError = null,
                protectionHealth = health
            )
        }
        emitMessage("Guard PIN encrypted and saved locally.")
    }

    fun onBiometricUnlockSucceeded() {
        when (_uiState.value.pinFlowMode) {
            PinFlowMode.UNLOCK_APP -> {
                _uiState.update {
                    it.copy(isAppUnlocked = true, pinFlowMode = PinFlowMode.NONE, pinError = null)
                }
            }
            PinFlowMode.CHANGE_VERIFY_OLD -> {
                _uiState.update { it.copy(pinFlowMode = PinFlowMode.CHANGE_SET_NEW, pinError = null) }
            }
            PinFlowMode.VERIFY_FOR_DEACTIVATE -> {
                val action = pendingDeactivateAction
                pendingDeactivateAction = null
                _uiState.update { it.copy(pinFlowMode = PinFlowMode.NONE, pinError = null) }
                if (action != null) {
                    executeAuthorizedDeactivate(action)
                }
            }
            else -> Unit
        }
    }

    private fun executeAuthorizedDeactivate(action: PermissionDeactivateAction) {
        if (_uiState.value.hasAnyActiveRestriction) {
            emitMessage("Cannot deactivate while a lock, usage timer, or cooldown is active.")
            return
        }
        when (action) {
            PermissionDeactivateAction.DEVICE_ADMIN -> {
                val removed = ProtectionStatusChecker.deactivateDeviceAdmin(appContext)
                refreshProtectionHealth()
                emitMessage(
                    if (removed) "Device Admin Uninstall Guard deactivated." else "Could not deactivate Device Admin."
                )
            }
            PermissionDeactivateAction.ACCESSIBILITY -> {
                LockEnforcementStore.openMaintenanceWindow(appContext, 60_000L)
                _uiState.update { it.copy(maintenanceWindowSecondsRemaining = 60) }
                markExternalFlowLaunching()
                _effects.tryEmit(
                    UiEffect.OpenSettingsIntent(ProtectionStatusChecker.createAccessibilitySettingsIntent())
                )
                emitMessage("60s authorized window opened — you may turn off Accessibility now.")
            }
            PermissionDeactivateAction.USAGE_ACCESS -> {
                LockEnforcementStore.openMaintenanceWindow(appContext, 60_000L)
                _uiState.update { it.copy(maintenanceWindowSecondsRemaining = 60) }
                markExternalFlowLaunching()
                _effects.tryEmit(
                    UiEffect.OpenSettingsIntent(ProtectionStatusChecker.createUsageAccessSettingsIntent())
                )
                emitMessage("60s authorized window opened for Usage Access settings.")
            }
            PermissionDeactivateAction.NOTIFICATIONS -> {
                markExternalFlowLaunching()
                _effects.tryEmit(
                    UiEffect.OpenSettingsIntent(ProtectionStatusChecker.createAppNotificationSettingsIntent(appContext))
                )
            }
            PermissionDeactivateAction.DISABLE_ALWAYS_PROTECT_UNINSTALL -> {
                securityPrefs.setAlwaysProtectUninstallEnabled(false)
                LockEnforcementStore.setAlwaysProtectUninstall(appContext, false)
                _uiState.update { it.copy(alwaysProtectUninstall = false) }
                emitMessage("Always-On Uninstall Guard paused (still enforces automatically during active locks).")
            }
            PermissionDeactivateAction.DISABLE_BLOCK_SYSTEM_SETTINGS -> {
                securityPrefs.setBlockSystemSettingsEnabled(false)
                LockEnforcementStore.setBlockSystemSettings(appContext, false)
                FocusGuardMonitorService.syncRunningState(appContext, securityPrefs.isFallbackMonitorEnabled())
                refreshProtectionHealth()
                _uiState.update { it.copy(blockSystemSettings = false) }
                emitMessage("System Settings access restored (FocusGuard uninstall protection remains active).")
            }
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        if (enabled && !securityPrefs.isPinConfigured()) {
            emitMessage("Set a Guard PIN first to enable Biometric Unlock.")
            startPinSetup()
            return
        }
        securityPrefs.setBiometricEnabled(enabled)
        _uiState.update { it.copy(biometricEnabled = enabled) }
    }

    fun setAntiTamperEnabled(enabled: Boolean) {
        if (!enabled && _uiState.value.hasAnyActiveRestriction) {
            emitMessage("Anti-Tamper Shield cannot be turned off while an active timer, lock, or cooldown is running.")
            return
        }
        securityPrefs.setAntiTamperEnabled(enabled)
        LockEnforcementStore.setAntiTamperEnabled(appContext, enabled)
        _uiState.update { it.copy(antiTamperEnabled = enabled) }
    }

    fun setAlwaysProtectUninstall(enabled: Boolean) {
        if (!enabled) {
            requestPermissionDeactivate(PermissionDeactivateAction.DISABLE_ALWAYS_PROTECT_UNINSTALL)
            return
        }
        securityPrefs.setAlwaysProtectUninstallEnabled(true)
        LockEnforcementStore.setAlwaysProtectUninstall(appContext, true)
        LockEnforcementStore.closeMaintenanceWindow()
        _uiState.update {
            it.copy(alwaysProtectUninstall = true, maintenanceWindowSecondsRemaining = 0)
        }
        emitMessage("Always-On Uninstall & Deactivate Shield enabled.")
    }

    fun setBlockSystemSettings(enabled: Boolean) {
        if (!enabled) {
            requestPermissionDeactivate(PermissionDeactivateAction.DISABLE_BLOCK_SYSTEM_SETTINGS)
            return
        }
        securityPrefs.setBlockSystemSettingsEnabled(true)
        LockEnforcementStore.setBlockSystemSettings(appContext, true)
        LockEnforcementStore.closeMaintenanceWindow()
        FocusGuardMonitorService.syncRunningState(appContext, securityPrefs.isFallbackMonitorEnabled())
        refreshProtectionHealth()
        _uiState.update {
            it.copy(blockSystemSettings = true, maintenanceWindowSecondsRemaining = 0)
        }
        emitMessage("System Settings is now blocked. Only Vault (with your PIN) can unlock it.")
    }

    fun setFallbackMonitorEnabled(enabled: Boolean) {
        if (!enabled && _uiState.value.hasAnyActiveRestriction) {
            emitMessage("Fallback Usage Monitor cannot be stopped while a timer or lock is active.")
            return
        }
        securityPrefs.setFallbackMonitorEnabled(enabled)
        FocusGuardMonitorService.syncRunningState(appContext, enabled)
        refreshProtectionHealth()
        _uiState.update { it.copy(fallbackMonitorEnabled = enabled) }
    }

    // --- Timed Allowance + Unbreakable Locks & Mandatory Cooldowns ---

    fun openConfigureLockSheet(app: InstalledAppInfo) {
        val active = _uiState.value.activeLocks.firstOrNull {
            it.packageName == app.packageName && it.isUnbreakableActive
        }
        if (active != null) {
            _uiState.update { it.copy(selectedLockToExtend = active) }
        } else {
            _uiState.update { it.copy(selectedAppToConfigure = app) }
        }
    }

    fun dismissConfigureLockSheet() {
        _uiState.update { it.copy(selectedAppToConfigure = null) }
    }

    fun openExtendLockSheet(lock: ActiveAppLock) {
        _uiState.update { it.copy(selectedLockToExtend = lock) }
    }

    fun dismissExtendLockSheet() {
        _uiState.update { it.copy(selectedLockToExtend = null) }
    }

    fun armTimedLock(
        app: InstalledAppInfo,
        allowanceDurationMinutes: Int,
        lockDurationMinutes: Int,
        cooldownDurationMinutes: Int,
        note: String
    ) {
        viewModelScope.launch {
            val result = repository.startAppLock(
                packageName = app.packageName,
                appName = app.appName,
                category = app.category,
                allowanceDurationMinutes = allowanceDurationMinutes,
                lockDurationMinutes = lockDurationMinutes,
                cooldownDurationMinutes = cooldownDurationMinutes,
                note = note
            )
            result.onSuccess {
                refreshProtectionHealth()
                _uiState.update {
                    it.copy(
                        selectedAppToConfigure = null,
                        selectedTab = NavTab.GUARD
                    )
                }
                val msg = if (allowanceDurationMinutes > 0) {
                    "${app.appName}: ${ReportExportManager.formatHoursMinutes(allowanceDurationMinutes)} allowed usage → auto-locks for ${ReportExportManager.formatHoursMinutes(lockDurationMinutes)} + ${ReportExportManager.formatHoursMinutes(cooldownDurationMinutes)} cooldown."
                } else {
                    "${app.appName} locked for ${ReportExportManager.formatHoursMinutes(lockDurationMinutes)} + ${ReportExportManager.formatHoursMinutes(cooldownDurationMinutes)} cooldown."
                }
                emitMessage(msg)
            }.onFailure { err ->
                emitMessage(err.message ?: "Unable to lock app.")
            }
        }
    }

    fun extendLock(lock: ActiveAppLock, extraLockMinutes: Int, extraCooldownMinutes: Int) {
        viewModelScope.launch {
            val result = repository.extendActiveLock(
                packageName = lock.packageName,
                extraLockMinutes = extraLockMinutes,
                extraCooldownMinutes = extraCooldownMinutes
            )
            result.onSuccess {
                _uiState.update { it.copy(selectedLockToExtend = null) }
                emitMessage("${lock.appName} lock extended. Early removal remains disabled.")
            }.onFailure { err ->
                emitMessage(err.message ?: "Unable to extend lock.")
            }
        }
    }

    fun archiveExpiredLock(lock: ActiveAppLock) {
        viewModelScope.launch {
            val result = repository.archiveExpiredLock(lock.packageName)
            result.onSuccess {
                refreshProtectionHealth()
                emitMessage("${lock.appName} completed and added to your focus streak.")
            }.onFailure { err ->
                emitMessage(err.message ?: "Lock is still active.")
            }
        }
    }

    fun buildShieldPreviewIntent(lock: ActiveAppLock): Intent {
        val previewPhase = if (lock.phase == LockPhase.ALLOWANCE) LockPhase.LOCKED else lock.phase
        val previewRem = if (lock.phase == LockPhase.ALLOWANCE) {
            lock.lockDurationMinutes * 60_000L
        } else {
            lock.remainingPhaseMillis
        }
        return Intent(appContext, LockOverlayActivity::class.java).apply {
            putExtra(LockOverlayActivity.EXTRA_MODE, LockOverlayActivity.MODE_APP_BLOCKED)
            putExtra(LockOverlayActivity.EXTRA_PACKAGE_NAME, lock.packageName)
            putExtra(LockOverlayActivity.EXTRA_APP_NAME, lock.appName)
            putExtra(LockOverlayActivity.EXTRA_PHASE, previewPhase.name)
            putExtra(LockOverlayActivity.EXTRA_REMAINING_MS, previewRem)
            putExtra(LockOverlayActivity.EXTRA_TOTAL_REMAINING_MS, lock.totalRemainingMillis)
            putExtra(LockOverlayActivity.EXTRA_BLOCKED_ATTEMPTS, lock.blockedAttempts)
            putExtra(LockOverlayActivity.EXTRA_IS_PREVIEW, true)
        }
    }

    // --- Appearance & Smart Notifications ---

    fun setThemePreference(preference: ThemePreference) {
        securityPrefs.setThemePreference(preference)
        _uiState.update { it.copy(themePreference = preference) }
    }

    fun setDailyReminderEnabled(enabled: Boolean) {
        securityPrefs.setDailyReminderEnabled(enabled)
        if (enabled) {
            notificationScheduler.scheduleDailyReminder(
                securityPrefs.getReminderHour(),
                securityPrefs.getReminderMinute()
            )
        } else {
            notificationScheduler.cancelDailyReminder()
        }
        _uiState.update { it.copy(dailyReminderEnabled = enabled) }
    }

    fun setLockAlertsEnabled(enabled: Boolean) {
        securityPrefs.setLockAlertsEnabled(enabled)
        _uiState.update { it.copy(lockAlertsEnabled = enabled) }
    }

    fun setReminderTime(hour: Int, minute: Int) {
        securityPrefs.setReminderTime(hour, minute)
        if (securityPrefs.isDailyReminderEnabled()) {
            notificationScheduler.scheduleDailyReminder(hour, minute)
        }
        _uiState.update { it.copy(reminderHour = hour, reminderMinute = minute) }
    }

    fun sendTestNudge() {
        if (!ProtectionStatusChecker.isNotificationPermissionGranted(appContext)) {
            emitMessage("Allow notification permission to receive daily focus nudges.")
            return
        }
        notificationScheduler.sendImmediateNudge(_uiState.value.streakSummary.currentStreakDays)
        emitMessage("Smart focus nudge sent.")
    }

    // --- Encrypted Google Drive Backup, PDF/CSV Exports & Social Share ---

    fun saveEncryptedBackupToUri(uri: Uri, passphrase: String) {
        if (passphrase.length < 4) {
            emitMessage("Use a passphrase of at least 4 characters to encrypt your backup.")
            return
        }
        viewModelScope.launch {
            try {
                val bytes = repository.createEncryptedBackupBlob(passphrase)
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                    } ?: throw IllegalStateException("Could not open backup destination.")
                }
                val ts = securityPrefs.getLastBackupTimestamp()
                _uiState.update { it.copy(lastBackupTimestamp = ts) }
                emitMessage("AES-256 encrypted backup saved successfully.")
            } catch (e: Exception) {
                emitMessage("Backup failed: ${e.message ?: "Unable to write file."}")
            }
        }
    }

    fun restoreEncryptedBackupFromUri(uri: Uri, passphrase: String) {
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } ?: throw IllegalStateException("Could not read selected backup file.")
                val result = repository.restoreEncryptedBackupBlob(bytes, passphrase)
                result.onSuccess { count ->
                    emitMessage("Restored $count encrypted record${if (count == 1) "" else "s"} from backup.")
                }.onFailure { err ->
                    emitMessage(err.message ?: "Restore failed.")
                }
            } catch (e: Exception) {
                emitMessage("Restore failed: ${e.message ?: "Invalid file."}")
            }
        }
    }

    fun exportPdfToUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val state = _uiState.value
                val history = repository.getAllHistoryForExport()
                val pdfBytes = withContext(Dispatchers.IO) {
                    ReportExportManager.generatePdfBytes(state.weeklyStats, history, state.streakSummary)
                }
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(uri)?.use { it.write(pdfBytes) }
                        ?: throw IllegalStateException("Unable to write PDF.")
                }
                emitMessage("PDF progress report saved.")
            } catch (e: Exception) {
                emitMessage("PDF export failed: ${e.message ?: "Unknown error"}")
            }
        }
    }

    fun sharePdfReport() {
        viewModelScope.launch {
            try {
                val state = _uiState.value
                val history = repository.getAllHistoryForExport()
                val pdfBytes = withContext(Dispatchers.IO) {
                    ReportExportManager.generatePdfBytes(state.weeklyStats, history, state.streakSummary)
                }
                val intent = ReportExportManager.createShareFileIntent(
                    context = appContext,
                    fileName = "FocusGuard_Report_${repository.todayDateKey()}.pdf",
                    mimeType = "application/pdf",
                    bytes = pdfBytes,
                    shareTitle = "FocusGuard Weekly PDF Report"
                )
                markExternalFlowLaunching()
                _effects.tryEmit(UiEffect.LaunchShareIntent(intent, "Share PDF Report"))
            } catch (e: Exception) {
                emitMessage("Could not share PDF: ${e.message ?: "Error"}")
            }
        }
    }

    fun exportCsvToUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val stats = repository.getAllDailyStatsForExport()
                val history = repository.getAllHistoryForExport()
                val csv = ReportExportManager.generateCsvContent(
                    dailyStats = stats,
                    history = history,
                    streak = _uiState.value.streakSummary
                )
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(uri)?.use {
                        it.write(csv.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("Unable to write CSV.")
                }
                emitMessage("CSV progress report saved.")
            } catch (e: Exception) {
                emitMessage("CSV export failed: ${e.message ?: "Unknown error"}")
            }
        }
    }

    fun shareCsvReport() {
        viewModelScope.launch {
            try {
                val stats = repository.getAllDailyStatsForExport()
                val history = repository.getAllHistoryForExport()
                val csv = ReportExportManager.generateCsvContent(
                    dailyStats = stats,
                    history = history,
                    streak = _uiState.value.streakSummary
                )
                val intent = ReportExportManager.createShareFileIntent(
                    context = appContext,
                    fileName = "FocusGuard_Data_${repository.todayDateKey()}.csv",
                    mimeType = "text/csv",
                    bytes = csv.toByteArray(Charsets.UTF_8),
                    shareTitle = "FocusGuard CSV Export"
                )
                markExternalFlowLaunching()
                _effects.tryEmit(UiEffect.LaunchShareIntent(intent, "Share CSV Data"))
            } catch (e: Exception) {
                emitMessage("Could not share CSV: ${e.message ?: "Error"}")
            }
        }
    }

    fun shareStreakCard() {
        viewModelScope.launch {
            try {
                val intent = ReportExportManager.createSocialStreakShareIntent(
                    context = appContext,
                    streak = _uiState.value.streakSummary
                )
                markExternalFlowLaunching()
                _effects.tryEmit(UiEffect.LaunchShareIntent(intent, "Share Focus Streak"))
            } catch (e: Exception) {
                emitMessage("Could not prepare streak card: ${e.message ?: "Error"}")
            }
        }
    }

    private fun recomputeLiveLocks(): Boolean {
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val boot = LockEnforcementStore.currentBootCount(appContext)
        val mapped = rawLockEntities.map { entity ->
            repository.toDomainLock(entity, nowWall, nowElapsed, boot)
        }
        _uiState.update { it.copy(activeLocks = mapped) }
        return mapped.any { it.phase == LockPhase.EXPIRED }
    }

    private fun emitMessage(message: String) {
        _effects.tryEmit(UiEffect.ShowMessage(message))
    }
}
