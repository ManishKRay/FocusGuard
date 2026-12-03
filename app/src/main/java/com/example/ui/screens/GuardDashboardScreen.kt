package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ActiveAppLock
import com.example.data.LockPhase
import com.example.enforcement.ProtectionHealth
import com.example.enforcement.formatDurationHms
import com.example.export.ReportExportManager
import com.example.ui.FocusGuardUiState
import com.example.ui.theme.FocusGuardTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GuardDashboardScreen(
    state: FocusGuardUiState,
    onOpenAppsPicker: () -> Unit,
    onExtendLock: (ActiveAppLock) -> Unit,
    onPreviewShield: (ActiveAppLock) -> Unit,
    onArchiveExpiredLock: (ActiveAppLock) -> Unit,
    onSetupPin: () -> Unit,
    onEnableAccessibility: () -> Unit,
    onOpenRestrictedSettingsGuide: () -> Unit,
    onEnableDeviceAdmin: () -> Unit,
    onEnableUsageAccess: () -> Unit,
    onRequestNotifications: () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    var showProtectionDetails by remember { mutableStateOf(!state.protectionHealth.isFullyArmed) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Minimalist Top Brand Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = tokens.shieldActiveContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = stringResource(R.string.cd_focus_shield),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "FocusGuard",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = if (state.hasAnyActiveRestriction) {
                                "Anti-Tamper Mode Armed"
                            } else if (state.alwaysProtectUninstall && state.protectionHealth.deviceAdminActive) {
                                "Uninstall Guard Active"
                            } else {
                                "Offline Encrypted Vault"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Lightweight streak pill
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, tokens.hairlineBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocalFireDepartment,
                            contentDescription = null,
                            tint = if (state.streakSummary.currentStreakDays > 0) tokens.cooldown else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${state.streakSummary.currentStreakDays}d",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Hero Shield Card
        item {
            HeroShieldCard(
                activeCount = state.activeLocks.count { it.isUnbreakableActive },
                weeklyFocusMinutes = state.streakSummary.weeklyFocusMinutes,
                weeklyBlockedAttempts = state.streakSummary.weeklyBlockedAttempts,
                onLockAppClick = onOpenAppsPicker
            )
        }

        // Protection Health Card
        item {
            ProtectionChecklistCard(
                health = state.protectionHealth,
                expanded = showProtectionDetails,
                onToggleExpanded = { showProtectionDetails = !showProtectionDetails },
                onSetupPin = onSetupPin,
                onEnableAccessibility = onEnableAccessibility,
                onOpenRestrictedSettingsGuide = onOpenRestrictedSettingsGuide,
                onEnableDeviceAdmin = onEnableDeviceAdmin,
                onEnableUsageAccess = onEnableUsageAccess,
                onRequestNotifications = onRequestNotifications
            )
        }

        // Section Header: Active Timers, Locks & Mandatory Cooldowns
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Active Timers & Locks",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (state.activeLocks.isNotEmpty()) {
                    Text(
                        text = "${state.activeLocks.size} active",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (state.activeLocks.isEmpty()) {
            item {
                EmptyLocksCard(onPickApps = onOpenAppsPicker)
            }
        } else {
            items(state.activeLocks, key = { it.packageName }) { lock ->
                ActiveLockCard(
                    lock = lock,
                    iconBitmap = state.appIcons[lock.packageName],
                    onExtend = { onExtendLock(lock) },
                    onPreviewShield = { onPreviewShield(lock) },
                    onArchive = { onArchiveExpiredLock(lock) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun HeroShieldCard(
    activeCount: Int,
    weeklyFocusMinutes: Int,
    weeklyBlockedAttempts: Int,
    onLockAppClick: () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    val isArmed = activeCount > 0

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isArmed) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else tokens.hairlineBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_shield_aura),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .alpha(0.32f)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isArmed) tokens.shieldActiveContainer else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = if (isArmed) "SHIELD ARMED" else "SHIELD STANDBY",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isArmed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = if (isArmed) {
                            "$activeCount App${if (activeCount == 1) "" else "s"} Guarded"
                        } else {
                            "Stay Distraction-Free"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isArmed) {
                            "Timers, auto-locks & cooldowns are tamper-locked until expiry."
                        } else {
                            "Lock apps now or set an allowed usage timer that auto-locks when time is up."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MiniMetricPill(
                        label = "Focus Saved (7d)",
                        value = ReportExportManager.formatHoursMinutes(weeklyFocusMinutes),
                        modifier = Modifier.weight(1f)
                    )
                    MiniMetricPill(
                        label = "Blocked Opens",
                        value = "$weeklyBlockedAttempts",
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = onLockAppClick,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("hero_lock_app_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.cd_add_lock),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Lock or Set App Timer",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniMetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val tokens = FocusGuardTokens.colors
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, tokens.hairlineBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ProtectionChecklistCard(
    health: ProtectionHealth,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSetupPin: () -> Unit,
    onEnableAccessibility: () -> Unit,
    onOpenRestrictedSettingsGuide: () -> Unit,
    onEnableDeviceAdmin: () -> Unit,
    onEnableUsageAccess: () -> Unit,
    onRequestNotifications: () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    val allGood = health.readyCount == health.totalCount

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, tokens.hairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("protection_checklist_header"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (allGood) Icons.Filled.CheckCircle else Icons.Filled.Security,
                        contentDescription = null,
                        tint = if (allGood) MaterialTheme.colorScheme.primary else tokens.cooldown,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = if (allGood) "All Protection Shields Active" else "Enforcement Shields (${health.readyCount}/${health.totalCount})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (allGood) "Real-time blocking, uninstall guard & PIN ready" else "Tap to activate real-time blocking & uninstall guard",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = if (expanded) "Hide" else "Setup",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ShieldCheckRow(
                        icon = Icons.Filled.Pin,
                        title = "Guard PIN & Biometrics",
                        subtitle = "Require PIN/biometrics to open FocusGuard & deactivate shields",
                        isActive = health.pinConfigured,
                        actionLabel = "Set PIN",
                        testTag = "shield_setup_pin",
                        onAction = onSetupPin
                    )
                    ShieldCheckRow(
                        icon = Icons.Filled.LockClock,
                        title = "Real-Time App Blocker",
                        subtitle = "Accessibility engine blocks locked apps & Settings uninstall",
                        isActive = health.accessibilityEnabled,
                        actionLabel = "Enable",
                        testTag = "shield_setup_accessibility",
                        onAction = onEnableAccessibility
                    )

                    if (!health.accessibilityEnabled && health.isAndroid13Plus) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = tokens.cooldownContainer,
                            border = BorderStroke(1.dp, tokens.cooldown.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenRestrictedSettingsGuide)
                                .testTag("shield_restricted_settings_help")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.HelpOutline,
                                    contentDescription = null,
                                    tint = tokens.cooldown,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Seeing \"App was denied access\" on Xiaomi / Android 13+? Tap for 3-step fix.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = tokens.cooldown,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    ShieldCheckRow(
                        icon = Icons.Filled.AdminPanelSettings,
                        title = "Uninstall Prevention",
                        subtitle = "Device Admin blocks uninstall from System Settings & Launcher",
                        isActive = health.deviceAdminActive,
                        actionLabel = "Activate",
                        testTag = "shield_setup_admin",
                        onAction = onEnableDeviceAdmin
                    )
                    ShieldCheckRow(
                        icon = Icons.Filled.QueryStats,
                        title = "Usage Access (Stats + Fallback Blocker)",
                        subtitle = "Tracks screen time & backs up real-time app locking",
                        isActive = health.usageAccessGranted,
                        actionLabel = "Grant",
                        testTag = "shield_setup_usage",
                        onAction = onEnableUsageAccess
                    )
                    ShieldCheckRow(
                        icon = Icons.Filled.NotificationsActive,
                        title = "Smart Focus Nudges",
                        subtitle = "Daily reminders, timer-ended & cooldown alerts",
                        isActive = health.notificationsGranted,
                        actionLabel = "Allow",
                        testTag = "shield_setup_notifications",
                        onAction = onRequestNotifications
                    )
                }
            }
        }
    }
}

@Composable
private fun ShieldCheckRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isActive: Boolean,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isActive, onClick = onAction)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isActive) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = tokens.shieldActiveContainer
                ) {
                    Text(
                        text = "Active",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.cooldown
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = tokens.cooldown,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveLockCard(
    lock: ActiveAppLock,
    iconBitmap: Bitmap?,
    onExtend: () -> Unit,
    onPreviewShield: () -> Unit,
    onArchive: () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    val phaseAccent = when (lock.phase) {
        LockPhase.ALLOWANCE -> tokens.allowance
        LockPhase.LOCKED -> MaterialTheme.colorScheme.primary
        LockPhase.COOLDOWN -> tokens.cooldown
        LockPhase.EXPIRED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val phaseContainer = when (lock.phase) {
        LockPhase.ALLOWANCE -> tokens.allowanceContainer
        LockPhase.LOCKED -> tokens.shieldActiveContainer
        LockPhase.COOLDOWN -> tokens.cooldownContainer
        LockPhase.EXPIRED -> MaterialTheme.colorScheme.surfaceVariant
    }
    val phaseLabel = when (lock.phase) {
        LockPhase.ALLOWANCE -> "ALLOWANCE TIMER"
        LockPhase.LOCKED -> "LOCKED"
        LockPhase.COOLDOWN -> "MANDATORY COOLDOWN"
        LockPhase.EXPIRED -> "COMPLETED"
    }
    val phaseIcon = when (lock.phase) {
        LockPhase.ALLOWANCE -> Icons.Filled.Timer
        LockPhase.COOLDOWN -> Icons.Filled.HourglassBottom
        else -> Icons.Filled.Lock
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, phaseAccent.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_lock_card_${lock.packageName}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    AppIconBadge(bitmap = iconBitmap, fallbackLetter = lock.appName.take(1))
                    Column {
                        Text(
                            text = lock.appName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (lock.phase == LockPhase.ALLOWANCE) {
                                "Auto-locks at ${timeFormat.format(Date(lock.allowanceEndTimeMillis))}"
                            } else {
                                "${lock.category.label} • Ends ${timeFormat.format(Date(lock.cooldownEndTimeMillis))}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = phaseContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = phaseIcon,
                            contentDescription = stringResource(R.string.cd_lock_status),
                            tint = phaseAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = phaseLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = phaseAccent
                        )
                    }
                }
            }

            // Live ticking countdown
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = when (lock.phase) {
                            LockPhase.ALLOWANCE -> "Allowed Usage Remaining"
                            LockPhase.COOLDOWN -> "Cooldown Remaining"
                            else -> "Lock Timer Remaining"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatDurationHms(lock.remainingPhaseMillis),
                        style = MaterialTheme.typography.displayMedium,
                        color = phaseAccent,
                        fontWeight = FontWeight.Bold
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    if (lock.phase == LockPhase.ALLOWANCE) {
                        Text(
                            text = "Then ${ReportExportManager.formatHoursMinutes(lock.lockDurationMinutes)} lock",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Text(
                            text = "${lock.blockedAttempts} blocked",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "+${ReportExportManager.formatHoursMinutes(lock.cooldownDurationMinutes)} cooldown",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cooldown
                    )
                }
            }

            // 2- or 3-segment progress bar (Allowance + Lock + Mandatory Cooldown)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (lock.allowanceDurationMinutes > 0) {
                    Box(
                        modifier = Modifier
                            .weight(0.24f)
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(lock.allowanceProgress.coerceIn(0f, 1f))
                                .height(7.dp)
                                .clip(RoundedCornerShape(50))
                                .background(tokens.allowance)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(if (lock.allowanceDurationMinutes > 0) 0.52f else 0.72f)
                        .height(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(lock.lockProgress.coerceIn(0f, 1f))
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(0.24f)
                        .height(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(lock.cooldownProgress.coerceIn(0f, 1f))
                            .height(7.dp)
                            .clip(RoundedCornerShape(50))
                            .background(tokens.cooldown)
                    )
                }
            }

            if (lock.note.isNotBlank()) {
                Text(
                    text = "“${lock.note}”",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Anti-Tamper footer + actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (lock.isUnbreakableActive) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = tokens.hardLock,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Edit & cancel locked",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.hardLock
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = onPreviewShield,
                            modifier = Modifier.testTag("preview_shield_${lock.packageName}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Test Shield")
                        }
                        OutlinedButton(
                            onClick = onExtend,
                            shape = MaterialTheme.shapes.small,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("extend_lock_${lock.packageName}")
                        ) {
                            Text("+ Extend")
                        }
                    }
                } else {
                    Text(
                        text = "Timer & cooldown expired",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Button(
                        onClick = onArchive,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.testTag("archive_lock_${lock.packageName}")
                    ) {
                        Text("Complete & Credit")
                    }
                }
            }
        }
    }
}

@Composable
fun AppIconBadge(
    bitmap: Bitmap?,
    fallbackLetter: String,
    modifier: Modifier = Modifier
) {
    val tokens = FocusGuardTokens.colors
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.cd_app_icon),
            modifier = modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
        )
    } else {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, tokens.hairlineBorder),
            modifier = modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = fallbackLetter.uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun EmptyLocksCard(onPickApps: () -> Unit) {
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
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = tokens.shieldActiveContainer,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Text(
                text = "No Active Timers or Locks",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Lock games or social apps immediately, or give yourself a timed usage allowance that auto-locks the instant time runs out.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            OutlinedButton(
                onClick = onPickApps,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .height(48.dp)
                    .testTag("empty_pick_apps_button")
            ) {
                Text("Browse Installed Apps")
            }
        }
    }
}
