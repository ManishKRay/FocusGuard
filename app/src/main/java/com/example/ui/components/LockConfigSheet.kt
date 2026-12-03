package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ActiveAppLock
import com.example.data.InstalledAppInfo
import com.example.data.LockPhase
import com.example.export.ReportExportManager
import com.example.ui.theme.FocusGuardTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigureLockSheet(
    app: InstalledAppInfo,
    onDismiss: () -> Unit,
    onArmLock: (allowanceMinutes: Int, lockMinutes: Int, cooldownMinutes: Int, note: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tokens = FocusGuardTokens.colors

    var useAllowanceMode by remember(app.packageName) { mutableStateOf(false) }
    var allowanceMinutes by remember(app.packageName) { mutableIntStateOf(15) }
    var lockMinutes by remember(app.packageName) { mutableIntStateOf(120) }
    var cooldownMinutes by remember(app.packageName) { mutableIntStateOf(30) }
    var note by remember(app.packageName) { mutableStateOf("") }

    val effectiveAllowance = if (useAllowanceMode) allowanceMinutes else 0
    val now = System.currentTimeMillis()
    val allowEnd = now + effectiveAllowance * 60_000L
    val lockEnd = allowEnd + lockMinutes * 60_000L
    val cooldownEnd = lockEnd + cooldownMinutes * 60_000L
    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (useAllowanceMode) tokens.allowanceContainer else tokens.shieldActiveContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = if (useAllowanceMode) Icons.Filled.Timer else Icons.Filled.Lock,
                        contentDescription = null,
                        tint = if (useAllowanceMode) tokens.allowance else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Column {
                    Text(
                        text = if (useAllowanceMode) "Allow Timer → Lock ${app.appName}" else "Lock ${app.appName}",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${app.category.label} • Unbreakable Timer + Mandatory Cooldown",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Mode selector: Lock Now vs Allow Usage Timer -> Then Lock
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !useAllowanceMode,
                    onClick = { useAllowanceMode = false },
                    label = { Text("Lock Now") },
                    leadingIcon = {
                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.shieldActiveContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mode_lock_now_chip")
                )
                FilterChip(
                    selected = useAllowanceMode,
                    onClick = { useAllowanceMode = true },
                    label = { Text("Allow Timer → Lock") },
                    leadingIcon = {
                        Icon(Icons.Filled.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.allowanceContainer,
                        selectedLabelColor = tokens.allowance,
                        selectedLeadingIconColor = tokens.allowance
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mode_allow_timer_chip")
                )
            }

            // Allowed usage timer picker (shown in Allow Timer -> Then Lock mode)
            if (useAllowanceMode) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = tokens.allowanceContainer.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, tokens.allowance.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Allowed Usage Timer",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = ReportExportManager.formatHoursMinutes(allowanceMinutes),
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.allowance,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        val allowPresets = listOf(5, 10, 15, 20, 30, 45, 60)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            allowPresets.forEach { preset ->
                                FilterChip(
                                    selected = allowanceMinutes == preset,
                                    onClick = { allowanceMinutes = preset },
                                    label = { Text(ReportExportManager.formatHoursMinutes(preset)) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = tokens.allowanceContainer,
                                        selectedLabelColor = tokens.allowance
                                    )
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Auto-locks the exact second timer hits 00:00",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row {
                                IconButton(
                                    onClick = { allowanceMinutes = (allowanceMinutes - 5).coerceAtLeast(1) },
                                    modifier = Modifier.testTag("allowance_minus_button")
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Decrease allowed time")
                                }
                                IconButton(
                                    onClick = { allowanceMinutes = (allowanceMinutes + 5).coerceAtMost(240) },
                                    modifier = Modifier.testTag("allowance_plus_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Increase allowed time")
                                }
                            }
                        }
                    }
                }
            }

            // Lock duration picker
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (useAllowanceMode) "Auto-Lock Duration After Timer" else "Active Lock Duration",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = ReportExportManager.formatHoursMinutes(lockMinutes),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }

                val lockPresets = listOf(15, 30, 60, 120, 240, 480, 720, 1440)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    lockPresets.forEach { preset ->
                        FilterChip(
                            selected = lockMinutes == preset,
                            onClick = { lockMinutes = preset },
                            label = { Text(ReportExportManager.formatHoursMinutes(preset)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.shieldActiveContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Fine-tune (±15m)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(
                            onClick = { lockMinutes = (lockMinutes - 15).coerceAtLeast(15) },
                            modifier = Modifier.testTag("lock_minus_button")
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "Decrease lock time")
                        }
                        IconButton(
                            onClick = { lockMinutes = (lockMinutes + 15).coerceAtMost(72 * 60) },
                            modifier = Modifier.testTag("lock_plus_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Increase lock time")
                        }
                    }
                }
            }

            // Mandatory Cooldown picker
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.HourglassBottom,
                            contentDescription = null,
                            tint = tokens.cooldown,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Mandatory Cooldown",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = ReportExportManager.formatHoursMinutes(cooldownMinutes),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.cooldown,
                        fontWeight = FontWeight.Bold
                    )
                }

                val cooldownPresets = listOf(15, 30, 60, 120, 240)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    cooldownPresets.forEach { preset ->
                        FilterChip(
                            selected = cooldownMinutes == preset,
                            onClick = { cooldownMinutes = preset },
                            label = { Text(ReportExportManager.formatHoursMinutes(preset)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.cooldownContainer,
                                selectedLabelColor = tokens.cooldown
                            )
                        )
                    }
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= 60) note = it },
                label = { Text("Focus intention (optional, encrypted locally)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lock_note_input")
            )

            // Timeline & anti-tamper warning
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = tokens.hardLockContainer,
                border = BorderStroke(1.dp, tokens.hardLock.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = tokens.hardLock,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (useAllowanceMode) {
                                "Use until ${timeFormat.format(Date(allowEnd))} → Auto-Locks until ${timeFormat.format(Date(lockEnd))} → Cooldown until ${timeFormat.format(Date(cooldownEnd))}"
                            } else {
                                "Locked until ${timeFormat.format(Date(lockEnd))} → Cooldown until ${timeFormat.format(Date(cooldownEnd))}"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Anti-Tamper Mode: Once armed, this schedule cannot be shortened, cancelled, or uninstalled early.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Button(
                onClick = { onArmLock(effectiveAllowance, lockMinutes, cooldownMinutes, note) },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("arm_lock_button")
            ) {
                Icon(
                    imageVector = if (useAllowanceMode) Icons.Filled.Timer else Icons.Filled.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = if (useAllowanceMode) "Start Usage Timer → Auto-Lock" else "Arm Unbreakable Lock",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtendLockSheet(
    lock: ActiveAppLock,
    onDismiss: () -> Unit,
    onExtend: (extraLockMinutes: Int, extraCooldownMinutes: Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tokens = FocusGuardTokens.colors
    var extraLock by remember(lock.packageName) { mutableIntStateOf(30) }
    var extraCooldown by remember(lock.packageName) { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Extend ${lock.appName} Lock",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = tokens.hardLockContainer,
                border = BorderStroke(1.dp, tokens.hardLock.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (lock.phase == LockPhase.ALLOWANCE) {
                        "Anti-Tamper Active: Allowed usage time cannot be extended or cancelled. You may only extend the upcoming auto-lock duration."
                    } else {
                        "Anti-Tamper Active: Reducing duration or unlocking early is strictly disabled during an active restriction. You may only extend the timer."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(14.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (lock.phase == LockPhase.COOLDOWN) "Add Extra Cooldown" else "Add Extra Lock Time",
                    style = MaterialTheme.typography.titleSmall
                )
                val presets = listOf(15, 30, 60, 120, 240)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { mins ->
                        FilterChip(
                            selected = extraLock == mins,
                            onClick = { extraLock = mins },
                            label = { Text("+${ReportExportManager.formatHoursMinutes(mins)}") }
                        )
                    }
                }
            }

            if (lock.phase != LockPhase.COOLDOWN) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Add Extra Mandatory Cooldown",
                        style = MaterialTheme.typography.titleSmall
                    )
                    val coolPresets = listOf(0, 15, 30, 60)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        coolPresets.forEach { mins ->
                            FilterChip(
                                selected = extraCooldown == mins,
                                onClick = { extraCooldown = mins },
                                label = { Text(if (mins == 0) "No change" else "+${mins}m") }
                            )
                        }
                    }
                }
            }

            Button(
                onClick = { onExtend(extraLock, extraCooldown) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("confirm_extend_lock_button")
            ) {
                Text("Extend Lock Duration", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
