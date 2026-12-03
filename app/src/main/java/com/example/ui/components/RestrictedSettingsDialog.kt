package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.FocusGuardTokens

/**
 * Step-by-step fix guide for Android 13–15 / Xiaomi HyperOS / Samsung OneUI
 * "App was denied access — Restricted permission" dialog when enabling Accessibility Service.
 */
@Composable
fun RestrictedSettingsDialog(
    onOpenAppInfo: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = FocusGuardTokens.colors

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = tokens.cooldown,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "Fix \"App was denied access\"",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Android 13+ (including Xiaomi HyperOS, Samsung & Pixel) restricts Accessibility for apps installed outside Google Play until you unlock Restricted Settings once:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                GuideStepRow(
                    step = "1",
                    title = "Open FocusGuard App Info",
                    detail = "Tap \"Open App Info\" below to jump straight to FocusGuard's system page."
                )
                GuideStepRow(
                    step = "2",
                    title = "Allow Restricted Settings",
                    detail = "On Xiaomi / HyperOS: scroll down and turn ON \"Allow restricted settings\". On Pixel / Samsung / OnePlus: tap the ⋮ menu (top-right) → \"Allow restricted settings\", then confirm your screen lock."
                )
                GuideStepRow(
                    step = "3",
                    title = "Enable Accessibility Blocker",
                    detail = "Return here → tap \"Open Accessibility\" → Downloaded apps → FocusGuard Real-Time Blocker → ON."
                )

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = tokens.shieldActiveContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Fallback Protection: Even before Accessibility is enabled, granting Usage Access lets FocusGuard's Background Monitor enforce timed locks and allowance cutoffs!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Button(
                    onClick = onOpenAppInfo,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("restricted_guide_app_info_button")
                ) {
                    Text("1. Open FocusGuard App Info")
                }

                OutlinedButton(
                    onClick = onOpenAccessibilitySettings,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("restricted_guide_accessibility_button")
                ) {
                    Text("2. Open Accessibility Settings")
                }

                TextButton(
                    onClick = onOpenUsageAccess,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restricted_guide_usage_button")
                ) {
                    Text("Or Grant Usage Access (Fallback Blocker)")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun GuideStepRow(
    step: String,
    title: String,
    detail: String
) {
    val tokens = FocusGuardTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = CircleShape,
            color = tokens.shieldActiveContainer,
            modifier = Modifier.size(24.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = step,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
