package com.example.enforcement

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.LockEnforcementStore
import com.example.data.LockPhase
import com.example.ui.theme.FocusGuardTheme
import com.example.ui.theme.FocusGuardTokens
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.delay

/**
 * Full-screen distraction-free blocking shield launched immediately when a locked app
 * or tamper-protected Settings screen is opened. Contains ZERO bypass controls.
 */
class LockOverlayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        renderOverlay(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderOverlay(intent)
    }

    private fun renderOverlay(intent: Intent) {
        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_APP_BLOCKED
        val targetPackage = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
        val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "Protected App"
        val initialPhaseName = intent.getStringExtra(EXTRA_PHASE) ?: LockPhase.LOCKED.name
        val initialRemainingMs = intent.getLongExtra(EXTRA_REMAINING_MS, 0L)
        val initialTotalMs = intent.getLongExtra(EXTRA_TOTAL_REMAINING_MS, initialRemainingMs)
        val blockedAttempts = intent.getIntExtra(EXTRA_BLOCKED_ATTEMPTS, 1)
        val isPreview = intent.getBooleanExtra(EXTRA_IS_PREVIEW, false)

        setContent {
            FocusGuardTheme(themePreference = ThemePreference.DARK) {
                LockOverlayScreen(
                    mode = mode,
                    targetPackage = targetPackage,
                    appName = appName,
                    initialPhase = LockPhase.entries.firstOrNull { it.name == initialPhaseName }
                        ?: LockPhase.LOCKED,
                    initialRemainingMs = initialRemainingMs,
                    initialTotalMs = initialTotalMs,
                    blockedAttempts = blockedAttempts,
                    isPreview = isPreview,
                    onReturnHome = {
                        if (isPreview) {
                            finish()
                        } else {
                            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                                addCategory(Intent.CATEGORY_HOME)
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            startActivity(homeIntent)
                            finish()
                        }
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_APP_NAME = "extra_app_name"
        const val EXTRA_PHASE = "extra_phase"
        const val EXTRA_REMAINING_MS = "extra_remaining_ms"
        const val EXTRA_TOTAL_REMAINING_MS = "extra_total_remaining_ms"
        const val EXTRA_BLOCKED_ATTEMPTS = "extra_blocked_attempts"
        const val EXTRA_IS_PREVIEW = "extra_is_preview"

        const val MODE_APP_BLOCKED = "app_blocked"
        const val MODE_ANTI_TAMPER = "anti_tamper"
    }
}

@Composable
private fun LockOverlayScreen(
    mode: String,
    targetPackage: String,
    appName: String,
    initialPhase: LockPhase,
    initialRemainingMs: Long,
    initialTotalMs: Long,
    blockedAttempts: Int,
    isPreview: Boolean,
    onReturnHome: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val tokens = FocusGuardTokens.colors
    var phase by remember(targetPackage, initialPhase) { mutableStateOf(initialPhase) }
    var remainingMs by remember(targetPackage, initialRemainingMs) { mutableLongStateOf(initialRemainingMs) }
    var totalRemainingMs by remember(targetPackage, initialTotalMs) { mutableLongStateOf(initialTotalMs) }

    // Block back navigation from ever returning to the blocked app
    BackHandler(enabled = true) {
        onReturnHome()
    }

    LaunchedEffect(targetPackage, mode) {
        while (true) {
            delay(1000L)
            val live = if (targetPackage.isNotBlank() && mode != LockOverlayActivity.MODE_ANTI_TAMPER) {
                LockEnforcementStore.getBlockingRestriction(context, targetPackage)
            } else {
                LockEnforcementStore.getPrimaryActiveRestriction(context)
            }
            if (live != null) {
                phase = live.phase
                remainingMs = live.remainingPhaseMillis
                totalRemainingMs = live.totalRemainingMillis
            } else {
                remainingMs = (remainingMs - 1000L).coerceAtLeast(0L)
                totalRemainingMs = (totalRemainingMs - 1000L).coerceAtLeast(0L)
                if (totalRemainingMs == 0L && !isPreview && mode != LockOverlayActivity.MODE_ANTI_TAMPER) {
                    onReturnHome()
                    break
                }
            }
        }
    }

    val isTamper = mode == LockOverlayActivity.MODE_ANTI_TAMPER
    val accentColor = when {
        isTamper -> tokens.hardLock
        phase == LockPhase.COOLDOWN -> tokens.cooldown
        else -> MaterialTheme.colorScheme.primary
    }
    val badgeBg = when {
        isTamper -> tokens.hardLockContainer
        phase == LockPhase.COOLDOWN -> tokens.cooldownContainer
        else -> tokens.shieldActiveContainer
    }
    val badgeLabel = when {
        isTamper -> stringResource(R.string.overlay_phase_tamper)
        phase == LockPhase.COOLDOWN -> stringResource(R.string.overlay_phase_cooldown)
        else -> stringResource(R.string.overlay_phase_locked)
    }
    val bodyCopy = when {
        isTamper -> stringResource(R.string.overlay_tamper_message)
        phase == LockPhase.COOLDOWN -> stringResource(R.string.overlay_cooldown_message)
        else -> stringResource(R.string.overlay_locked_message)
    }
    val shieldIcon = when {
        isTamper -> Icons.Filled.Security
        phase == LockPhase.COOLDOWN -> Icons.Filled.HourglassBottom
        else -> Icons.Filled.Lock
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_shield_aura),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.32f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 32.dp)
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = stringResource(R.string.cd_focus_shield),
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "FOCUSGUARD SHIELD",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = badgeBg,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                    modifier = Modifier.size(84.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = shieldIcon,
                            contentDescription = badgeLabel,
                            tint = accentColor,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeBg,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                Text(
                    text = if (isTamper) "Tampering Blocked" else appName,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )

                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, tokens.hairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 24.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (phase == LockPhase.COOLDOWN) "COOLDOWN REMAINING" else "LOCK REMAINING",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatDurationHms(remainingMs),
                            style = MaterialTheme.typography.displayLarge,
                            color = accentColor,
                            fontWeight = FontWeight.Bold
                        )
                        if (totalRemainingMs > remainingMs + 1000L && !isTamper) {
                            Text(
                                text = "Total incl. mandatory cooldown: ${formatDurationHms(totalRemainingMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = bodyCopy,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                if (blockedAttempts > 0 && !isTamper) {
                    Text(
                        text = "$blockedAttempts distraction attempt${if (blockedAttempts == 1) "" else "s"} blocked in this session",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onReturnHome,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = Color(0xFF07130E)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("overlay_return_home_button")
                ) {
                    Text(
                        text = if (isPreview) "Close Shield Preview" else stringResource(R.string.overlay_return_home),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Unbreakable Mode • Early unlock is disabled",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }
    }
}

fun formatDurationHms(millis: Long): String {
    val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format("%02d:%02d:%02d", hours, minutes, seconds)
}
