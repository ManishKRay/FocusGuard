package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.FocusGuardUiState
import com.example.ui.PermissionDeactivateAction
import com.example.ui.theme.FocusGuardTokens
import com.example.ui.theme.ThemePreference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VaultSettingsScreen(
    state: FocusGuardUiState,
    onSetupOrChangePin: () -> Unit,
    onDisablePin: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleAntiTamper: (Boolean) -> Unit,
    onToggleAlwaysProtectUninstall: (Boolean) -> Unit,
    onToggleBlockSystemSettings: (Boolean) -> Unit,
    onToggleFallbackMonitor: (Boolean) -> Unit,
    onCloseMaintenanceWindow: () -> Unit,
    onActivateAccessibility: () -> Unit,
    onDeactivatePermission: (PermissionDeactivateAction) -> Unit,
    onOpenRestrictedSettingsGuide: () -> Unit,
    onActivateDeviceAdmin: () -> Unit,
    onActivateUsageAccess: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onToggleDailyReminder: (Boolean) -> Unit,
    onToggleLockAlerts: (Boolean) -> Unit,
    onSelectReminderTime: (Int, Int) -> Unit,
    onSendTestNudge: () -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    onRequestDriveBackup: (passphrase: String) -> Unit,
    onRequestDriveRestore: (passphrase: String) -> Unit,
    onSavePdfExport: () -> Unit,
    onSharePdfExport: () -> Unit,
    onSaveCsvExport: () -> Unit,
    onShareCsvExport: () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    var passphraseDialogMode by remember { mutableStateOf<String?>(null) }
    var passphraseInput by remember { mutableStateOf("") }

    if (passphraseDialogMode != null) {
        val isBackup = passphraseDialogMode == "backup"
        AlertDialog(
            onDismissRequest = {
                passphraseDialogMode = null
                passphraseInput = ""
            },
            title = {
                Text(if (isBackup) "Encrypt Backup for Google Drive" else "Decrypt FocusGuard Backup")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isBackup) {
                            "Choose a passphrase to encrypt your .fgbackup file with AES-256-GCM before saving to Google Drive or local storage."
                        } else {
                            "Enter the passphrase used when creating this encrypted .fgbackup file."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = passphraseInput,
                        onValueChange = { passphraseInput = it },
                        label = { Text("Backup Passphrase (min 4 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_passphrase_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = passphraseInput.length >= 4,
                    onClick = {
                        val phrase = passphraseInput
                        val mode = passphraseDialogMode
                        passphraseDialogMode = null
                        passphraseInput = ""
                        if (mode == "backup") {
                            onRequestDriveBackup(phrase)
                        } else {
                            onRequestDriveRestore(phrase)
                        }
                    },
                    modifier = Modifier.testTag("backup_passphrase_confirm")
                ) {
                    Text(if (isBackup) "Select Drive Folder" else "Choose Backup File")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    passphraseDialogMode = null
                    passphraseInput = ""
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Vault & Permissions",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Activate & deactivate permissions, anti-uninstall shields & encrypted backups",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Authorized maintenance window banner (only shown during 60s PIN-verified window)
        if (state.maintenanceWindowSecondsRemaining > 0) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = tokens.cooldownContainer,
                    border = BorderStroke(1.dp, tokens.cooldown.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Maintenance Window Open (${state.maintenanceWindowSecondsRemaining}s)",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.cooldown
                            )
                            Text(
                                text = "Settings protection paused briefly so you can deactivate permissions.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = onCloseMaintenanceWindow,
                            modifier = Modifier.testTag("vault_relock_maintenance_button")
                        ) {
                            Text("Re-Lock Now")
                        }
                    }
                }
            }
        }

        // Section 1: Permissions — Activate & Deactivate Control Center
        item {
            VaultSectionCard(title = "Permissions (Activate & Deactivate)") {
                if (state.hasAnyActiveRestriction) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = tokens.hardLockContainer,
                        border = BorderStroke(1.dp, tokens.hardLock.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = tokens.hardLock,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Deactivation locked while an active app timer, lock, or cooldown is running.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                PermissionActivateDeactivateRow(
                    icon = Icons.Filled.LockClock,
                    title = "Real-Time App Blocker (Accessibility)",
                    subtitle = if (state.protectionHealth.accessibilityEnabled) {
                        "Active — blocking locked apps & System Settings uninstall/force-stop"
                    } else {
                        "Inactive — enable to block locked apps & Settings tampering"
                    },
                    isActive = state.protectionHealth.accessibilityEnabled,
                    deactivateLocked = state.hasAnyActiveRestriction,
                    activateTestTag = "perm_accessibility_activate",
                    deactivateTestTag = "perm_accessibility_deactivate",
                    onActivate = onActivateAccessibility,
                    onDeactivate = { onDeactivatePermission(PermissionDeactivateAction.ACCESSIBILITY) }
                )

                if (!state.protectionHealth.accessibilityEnabled) {
                    OutlinedButton(
                        onClick = onOpenRestrictedSettingsGuide,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_restricted_settings_guide_button")
                    ) {
                        Icon(Icons.Filled.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Fix \"App was denied access\" (Xiaomi / Android 13+)")
                    }
                }

                HorizontalDivider(color = tokens.hairlineBorder)

                PermissionActivateDeactivateRow(
                    icon = Icons.Filled.AdminPanelSettings,
                    title = "Uninstall Prevention (Device Admin)",
                    subtitle = if (state.protectionHealth.deviceAdminActive) {
                        "Active — Android OS prevents uninstalling FocusGuard"
                    } else {
                        "Inactive — activate to make FocusGuard impossible to uninstall"
                    },
                    isActive = state.protectionHealth.deviceAdminActive,
                    deactivateLocked = state.hasAnyActiveRestriction,
                    activateTestTag = "perm_admin_activate",
                    deactivateTestTag = "perm_admin_deactivate",
                    onActivate = onActivateDeviceAdmin,
                    onDeactivate = { onDeactivatePermission(PermissionDeactivateAction.DEVICE_ADMIN) }
                )

                HorizontalDivider(color = tokens.hairlineBorder)

                PermissionActivateDeactivateRow(
                    icon = Icons.Filled.QueryStats,
                    title = "Usage Access (Screen Time + Fallback)",
                    subtitle = if (state.protectionHealth.usageAccessGranted) {
                        "Active — powers weekly stats & fallback UsageStats app blocker"
                    } else {
                        "Inactive — grant for screen-time analytics & fallback blocking"
                    },
                    isActive = state.protectionHealth.usageAccessGranted,
                    deactivateLocked = state.hasAnyActiveRestriction,
                    activateTestTag = "perm_usage_activate",
                    deactivateTestTag = "perm_usage_deactivate",
                    onActivate = onActivateUsageAccess,
                    onDeactivate = { onDeactivatePermission(PermissionDeactivateAction.USAGE_ACCESS) }
                )

                HorizontalDivider(color = tokens.hairlineBorder)

                PermissionActivateDeactivateRow(
                    icon = Icons.Filled.Notifications,
                    title = "Notifications Permission",
                    subtitle = if (state.protectionHealth.notificationsGranted) {
                        "Active — delivers timer cutoffs, cooldown alerts & daily nudges"
                    } else {
                        "Inactive — allow notifications for focus alerts"
                    },
                    isActive = state.protectionHealth.notificationsGranted,
                    deactivateLocked = false,
                    activateTestTag = "perm_notif_activate",
                    deactivateTestTag = "perm_notif_deactivate",
                    onActivate = onRequestNotificationPermission,
                    onDeactivate = { onDeactivatePermission(PermissionDeactivateAction.NOTIFICATIONS) }
                )

                HorizontalDivider(color = tokens.hairlineBorder)

                SettingToggleRow(
                    icon = Icons.Filled.Shield,
                    title = "Fallback Usage-Access Blocker",
                    subtitle = "Runs lightweight background monitor while timers are active (helps on Restricted Settings devices)",
                    checked = state.fallbackMonitorEnabled,
                    enabled = !state.hasAnyActiveRestriction || !state.fallbackMonitorEnabled,
                    testTag = "vault_fallback_monitor_switch",
                    onCheckedChange = onToggleFallbackMonitor
                )
            }
        }

        // Section 2: PIN, Biometrics & Anti-Uninstall Shield
        item {
            VaultSectionCard(title = "Access & Anti-Uninstall Protection") {
                SettingActionRow(
                    icon = Icons.Filled.Pin,
                    title = if (state.isPinConfigured) "Guard PIN Active" else "Set Guard PIN",
                    subtitle = if (state.isPinConfigured) {
                        "Required to open FocusGuard, change settings, or deactivate permissions"
                    } else {
                        "Set a salted PBKDF2-SHA256 PIN to strictly protect FocusGuard"
                    },
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(
                                onClick = onSetupOrChangePin,
                                modifier = Modifier.testTag("vault_pin_action_button")
                            ) {
                                Text(if (state.isPinConfigured) "Change" else "Set PIN")
                            }
                            if (state.isPinConfigured) {
                                TextButton(
                                    onClick = onDisablePin,
                                    enabled = !state.hasAnyActiveRestriction,
                                    modifier = Modifier.testTag("vault_pin_disable_button")
                                ) {
                                    Text(
                                        text = if (state.hasAnyActiveRestriction) "Locked" else "Off",
                                        color = if (state.hasAnyActiveRestriction) tokens.hardLock else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                )

                HorizontalDivider(color = tokens.hairlineBorder)

                SettingToggleRow(
                    icon = Icons.Filled.Fingerprint,
                    title = "Biometric Unlock",
                    subtitle = if (state.biometricAvailable) {
                        "Unlock FocusGuard & authorize changes with fingerprint or face"
                    } else {
                        "No enrolled biometrics detected on this device"
                    },
                    checked = state.biometricEnabled,
                    enabled = state.biometricAvailable,
                    testTag = "vault_biometric_switch",
                    onCheckedChange = onToggleBiometric
                )

                HorizontalDivider(color = tokens.hairlineBorder)

                SettingToggleRow(
                    icon = Icons.Filled.Security,
                    title = "Anti-Tamper & Force-Stop Shield",
                    subtitle = if (state.hasAnyActiveRestriction) {
                        "Locked ON while an active timer, lock, or cooldown is running"
                    } else {
                        "Blocks Settings force-stop, clock tampering & early edits"
                    },
                    checked = state.antiTamperEnabled,
                    enabled = !state.hasAnyActiveRestriction,
                    testTag = "vault_antitamper_switch",
                    onCheckedChange = onToggleAntiTamper
                )

                HorizontalDivider(color = tokens.hairlineBorder)

                SettingToggleRow(
                    icon = Icons.Filled.AdminPanelSettings,
                    title = "Always-On Uninstall Protection",
                    subtitle = "Blocks uninstalling or deactivating FocusGuard from System Settings at all times unless unlocked with PIN here",
                    checked = state.alwaysProtectUninstall,
                    enabled = !state.hasAnyActiveRestriction || !state.alwaysProtectUninstall,
                    testTag = "vault_always_uninstall_switch",
                    onCheckedChange = onToggleAlwaysProtectUninstall
                )

                HorizontalDivider(color = tokens.hairlineBorder)

                SettingToggleRow(
                    icon = Icons.Filled.Lock,
                    title = "Block System Settings Access",
                    subtitle = "Makes Android System Settings completely unable to access until turned off with your PIN here (or lock Settings on a timer in Apps)",
                    checked = state.blockSystemSettings,
                    enabled = !state.hasAnyActiveRestriction || !state.blockSystemSettings,
                    testTag = "vault_block_system_settings_switch",
                    onCheckedChange = onToggleBlockSystemSettings
                )
            }
        }

        // Section 3: Smart Push Notifications
        item {
            VaultSectionCard(title = "Smart Push Notifications") {
                SettingToggleRow(
                    icon = Icons.Filled.Notifications,
                    title = "Daily Progress Reminder",
                    subtitle = "Encouraging check-in at ${formatTime12h(state.reminderHour, state.reminderMinute)}",
                    checked = state.dailyReminderEnabled,
                    enabled = true,
                    testTag = "vault_daily_reminder_switch",
                    onCheckedChange = onToggleDailyReminder
                )

                if (state.dailyReminderEnabled) {
                    val timePresets = listOf(8 to 0, 18 to 0, 20 to 0, 21 to 0, 22 to 0)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        timePresets.forEach { (h, m) ->
                            val selected = state.reminderHour == h && state.reminderMinute == m
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectReminderTime(h, m) },
                                label = { Text(formatShortHour(h)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tokens.shieldActiveContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }
                }

                HorizontalDivider(color = tokens.hairlineBorder)

                SettingToggleRow(
                    icon = Icons.Filled.Lock,
                    title = "Timer, Cooldown & Expiry Alerts",
                    subtitle = "Notify when allowed usage ends, cooldown starts, or lock finishes",
                    checked = state.lockAlertsEnabled,
                    enabled = true,
                    testTag = "vault_lock_alerts_switch",
                    onCheckedChange = onToggleLockAlerts
                )

                OutlinedButton(
                    onClick = onSendTestNudge,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_test_nudge_button")
                ) {
                    Text("Send Test Focus Nudge")
                }
            }
        }

        // Section 4: Offline Encryption, Google Drive Backup & File Exports
        item {
            VaultSectionCard(title = "Offline Encryption, Cloud Backup & Exports") {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = tokens.shieldActiveContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EnhancedEncryption,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "100% Offline-First • AES-256-GCM Encrypted",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (state.hardwareKeystoreActive) {
                                    "Backed by Android Keystore. All locks & stats work with zero internet."
                                } else {
                                    "Encrypted local vault active. All locks & stats work offline."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                val lastBackupText = if (state.lastBackupTimestamp > 0L) {
                    "Last encrypted backup: ${
                        SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
                            .format(Date(state.lastBackupTimestamp))
                    }"
                } else {
                    "Back up an encrypted .fgbackup snapshot to Google Drive or local storage"
                }

                Text(
                    text = lastBackupText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { passphraseDialogMode = "backup" },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("vault_drive_backup_button")
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Drive Backup")
                    }
                    OutlinedButton(
                        onClick = { passphraseDialogMode = "restore" },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("vault_drive_restore_button")
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restore")
                    }
                }

                HorizontalDivider(color = tokens.hairlineBorder)

                SettingActionRow(
                    icon = Icons.Filled.PictureAsPdf,
                    title = "PDF Progress Report",
                    subtitle = "Weekly screen-time, streaks & completed locks",
                    trailing = {
                        Row {
                            TextButton(
                                onClick = onSavePdfExport,
                                modifier = Modifier.testTag("vault_export_pdf_button")
                            ) {
                                Text("Save")
                            }
                            IconButton(
                                onClick = onSharePdfExport,
                                modifier = Modifier.testTag("vault_share_pdf_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = "Share PDF report")
                            }
                        }
                    }
                )

                HorizontalDivider(color = tokens.hairlineBorder)

                SettingActionRow(
                    icon = Icons.Filled.TableChart,
                    title = "CSV Data Export",
                    subtitle = "Spreadsheet-ready daily statistics & session log",
                    trailing = {
                        Row {
                            TextButton(
                                onClick = onSaveCsvExport,
                                modifier = Modifier.testTag("vault_export_csv_button")
                            ) {
                                Text("Save")
                            }
                            IconButton(
                                onClick = onShareCsvExport,
                                modifier = Modifier.testTag("vault_share_csv_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = "Share CSV data")
                            }
                        }
                    }
                )
            }
        }

        // Section 5: Appearance
        item {
            VaultSectionCard(title = "Appearance") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val options = listOf(
                        ThemePreference.DARK to "Obsidian Dark",
                        ThemePreference.SYSTEM to "System",
                        ThemePreference.LIGHT to "Crisp Light"
                    )
                    options.forEach { (pref, label) ->
                        FilterChip(
                            selected = state.themePreference == pref,
                            onClick = { onSelectTheme(pref) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.shieldActiveContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.testTag("theme_chip_${pref.name.lowercase()}")
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun PermissionActivateDeactivateRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isActive: Boolean,
    deactivateLocked: Boolean,
    activateTestTag: String,
    deactivateTestTag: String,
    onActivate: () -> Unit,
    onDeactivate: () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = if (isActive) tokens.shieldActiveContainer else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = if (isActive) "ACTIVE" else "OFF",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onActivate,
                enabled = !isActive,
                shape = MaterialTheme.shapes.small,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .testTag(activateTestTag)
            ) {
                Text(if (isActive) "Activated" else "Activate", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = onDeactivate,
                enabled = isActive && !deactivateLocked,
                shape = MaterialTheme.shapes.small,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .testTag(deactivateTestTag)
            ) {
                if (deactivateLocked && isActive) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = tokens.hardLock,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Locked", style = MaterialTheme.typography.labelLarge, color = tokens.hardLock)
                } else {
                    Text("Deactivate", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun VaultSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, tokens.hairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        trailing()
    }
}

private fun formatTime12h(hour24: Int, minute: Int): String {
    val suffix = if (hour24 >= 12) "PM" else "AM"
    val h12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    return String.format(Locale.US, "%d:%02d %s", h12, minute, suffix)
}

private fun formatShortHour(hour24: Int): String {
    val suffix = if (hour24 >= 12) "p" else "a"
    val h12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    return "${h12}${suffix}"
}
