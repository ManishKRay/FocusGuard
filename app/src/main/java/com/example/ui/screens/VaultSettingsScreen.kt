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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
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
    onOpenAccessibilitySettings: () -> Unit,
    onActivateDeviceAdmin: () -> Unit,
    onToggleDailyReminder: (Boolean) -> Unit,
    onToggleLockAlerts: (Boolean) -> Unit,
    onSelectReminderTime: (Int, Int) -> Unit,
    onSendTestNudge: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    onRequestDriveBackup: (passphrase: String) -> Unit,
    onRequestDriveRestore: (passphrase: String) -> Unit,
    onSavePdfExport: () -> Unit,
    onSharePdfExport: () -> Unit,
    onSaveCsvExport: () -> Unit,
    onShareCsvExport: () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    var passphraseDialogMode by remember { mutableStateOf<String?>(null) } // "backup" or "restore"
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
                    text = "Vault & Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Security, anti-tamper shields, reminders & encrypted exports",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Section 1: Security & Anti-Tamper
        item {
            VaultSectionCard(title = "Access & Anti-Tamper Protection") {
                SettingActionRow(
                    icon = Icons.Filled.Pin,
                    title = if (state.isPinConfigured) "Guard PIN Active" else "Set Guard PIN",
                    subtitle = if (state.isPinConfigured) {
                        "Strictly required when opening FocusGuard & changing settings"
                    } else {
                        "Protect FocusGuard with a salted PBKDF2-SHA256 PIN"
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
                        "Unlock FocusGuard with fingerprint or face recognition"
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
                        "Locked ON while an active timer or cooldown is running"
                    } else {
                        "Blocks Settings force-stop, clock tampering & early edits"
                    },
                    checked = state.antiTamperEnabled,
                    enabled = !state.hasAnyActiveRestriction,
                    testTag = "vault_antitamper_switch",
                    onCheckedChange = onToggleAntiTamper
                )

                HorizontalDivider(color = tokens.hairlineBorder)

                SettingActionRow(
                    icon = Icons.Filled.LockClock,
                    title = "Real-Time Blocker Service",
                    subtitle = if (state.protectionHealth.accessibilityEnabled) {
                        "Accessibility engine active — blocking locked apps in real time"
                    } else {
                        "Required to intercept locked apps immediately"
                    },
                    trailing = {
                        TextButton(
                            onClick = onOpenAccessibilitySettings,
                            modifier = Modifier.testTag("vault_accessibility_button")
                        ) {
                            Text(if (state.protectionHealth.accessibilityEnabled) "Active" else "Enable")
                        }
                    }
                )

                HorizontalDivider(color = tokens.hairlineBorder)

                SettingActionRow(
                    icon = Icons.Filled.AdminPanelSettings,
                    title = "Uninstall Prevention",
                    subtitle = if (state.protectionHealth.deviceAdminActive) {
                        "Device Admin active — prevents uninstalling while locked"
                    } else {
                        "Activate Device Admin to stop impulsive uninstalls"
                    },
                    trailing = {
                        TextButton(
                            onClick = onActivateDeviceAdmin,
                            modifier = Modifier.testTag("vault_device_admin_button")
                        ) {
                            Text(if (state.protectionHealth.deviceAdminActive) "Active" else "Activate")
                        }
                    }
                )
            }
        }

        // Section 2: Smart Push Notifications
        item {
            VaultSectionCard(title = "Smart Push Notifications") {
                if (!state.protectionHealth.notificationsGranted) {
                    OutlinedButton(
                        onClick = onRequestNotificationPermission,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_grant_notif_button")
                    ) {
                        Text("Allow FocusGuard Notifications")
                    }
                }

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
                    title = "Cooldown & Expiry Alerts",
                    subtitle = "Notify when a lock transitions to cooldown or unlocks",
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

        // Section 3: Privacy, Offline Encryption, Google Drive Backup & File Exports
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

        // Section 4: Appearance (Dark Mode First)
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
