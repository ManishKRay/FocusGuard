package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ActiveAppLock
import com.example.data.AppCategory
import com.example.data.InstalledAppInfo
import com.example.data.LockPhase
import com.example.enforcement.formatDurationHms
import com.example.ui.FocusGuardUiState
import com.example.ui.theme.FocusGuardTokens

@Composable
fun AppPickerScreen(
    state: FocusGuardUiState,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (AppCategory?) -> Unit,
    onRefreshApps: () -> Unit,
    onAppSelected: (InstalledAppInfo) -> Unit
) {
    val tokens = FocusGuardTokens.colors
    val activeByPackage = remember(state.activeLocks) {
        state.activeLocks.associateBy { it.packageName }
    }

    val filteredApps = remember(state.installedApps, state.appsSearchQuery, state.selectedCategory) {
        val q = state.appsSearchQuery.trim().lowercase()
        state.installedApps.filter { app ->
            val catOk = when (state.selectedCategory) {
                null -> true
                AppCategory.SYSTEM -> app.isSystemApp || app.category == AppCategory.SYSTEM
                else -> app.category == state.selectedCategory
            }
            val queryOk = q.isEmpty() ||
                app.appName.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            catOk && queryOk
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
            .padding(top = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Apps to Guard",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Tap any user or system app (including Settings) to lock or set a usage timer",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onRefreshApps,
                modifier = Modifier.testTag("refresh_apps_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Refresh installed apps",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedTextField(
            value = state.appsSearchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search apps, games, or system apps (Settings…)") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (state.appsSearchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("apps_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = state.selectedCategory == null,
                onClick = { onSelectCategory(null) },
                label = { Text("All (${state.installedApps.size})") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = tokens.shieldActiveContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.primary
                )
            )
            AppCategory.entries.forEach { category ->
                val count = if (category == AppCategory.SYSTEM) {
                    state.installedApps.count { it.isSystemApp || it.category == AppCategory.SYSTEM }
                } else {
                    state.installedApps.count { it.category == category }
                }
                FilterChip(
                    selected = state.selectedCategory == category,
                    onClick = { onSelectCategory(category) },
                    label = { Text("${category.label} ($count)") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tokens.shieldActiveContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filteredApps.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, tokens.hairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No installed apps matched your filter.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(filteredApps, key = { it.packageName }) { app ->
                    val activeLock = activeByPackage[app.packageName]?.takeIf { it.isUnbreakableActive }
                    InstalledAppRow(
                        app = app,
                        activeLock = activeLock,
                        onClick = { onAppSelected(app) }
                    )
                }
            }
        }
    }
}

@Composable
private fun InstalledAppRow(
    app: InstalledAppInfo,
    activeLock: ActiveAppLock?,
    onClick: () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    val isLocked = activeLock != null

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isLocked) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else tokens.hairlineBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("installed_app_row_${app.packageName}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppIconBadge(bitmap = app.iconBitmap, fallbackLetter = app.appName.take(1))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (app.isSystemApp && app.category != AppCategory.SYSTEM) {
                        "${app.category.label} • System App"
                    } else if (app.isSystemApp) {
                        "System App"
                    } else {
                        app.category.label
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (activeLock != null) {
                val accent = when (activeLock.phase) {
                    LockPhase.ALLOWANCE -> tokens.allowance
                    LockPhase.COOLDOWN -> tokens.cooldown
                    else -> MaterialTheme.colorScheme.primary
                }
                val bg = when (activeLock.phase) {
                    LockPhase.ALLOWANCE -> tokens.allowanceContainer
                    LockPhase.COOLDOWN -> tokens.cooldownContainer
                    else -> tokens.shieldActiveContainer
                }
                val icon = when (activeLock.phase) {
                    LockPhase.ALLOWANCE -> Icons.Filled.HourglassBottom
                    LockPhase.COOLDOWN -> Icons.Filled.HourglassBottom
                    else -> Icons.Filled.Lock
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = bg
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (activeLock.phase == LockPhase.ALLOWANCE) {
                                "USE ${formatDurationHms(activeLock.remainingPhaseMillis)}"
                            } else {
                                formatDurationHms(activeLock.remainingPhaseMillis)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, tokens.hairlineBorder)
                ) {
                    Text(
                        text = "Lock",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}
