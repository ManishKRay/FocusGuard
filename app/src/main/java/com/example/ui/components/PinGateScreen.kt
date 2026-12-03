package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.security.BiometricHelper
import com.example.ui.PinFlowMode
import com.example.ui.theme.FocusGuardTokens

@Composable
fun PinGateScreen(
    mode: PinFlowMode,
    errorMessage: String?,
    biometricAvailable: Boolean,
    biometricEnabled: Boolean,
    onVerifyPin: (String) -> Unit,
    onNewPinConfirmed: (String) -> Unit,
    onBiometricSuccess: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val tokens = FocusGuardTokens.colors
    val isSetup = mode == PinFlowMode.SETUP_NEW || mode == PinFlowMode.CHANGE_SET_NEW
    val canDismiss = mode != PinFlowMode.UNLOCK_APP
    val showBiometric = biometricAvailable && biometricEnabled &&
        (mode == PinFlowMode.UNLOCK_APP ||
            mode == PinFlowMode.CHANGE_VERIFY_OLD ||
            mode == PinFlowMode.VERIFY_FOR_DEACTIVATE)

    var enteredPin by remember(mode) { mutableStateOf("") }
    var firstEntryForConfirm by remember(mode) { mutableStateOf<String?>(null) }
    var localError by remember(mode, errorMessage) { mutableStateOf(errorMessage) }

    BackHandler(enabled = canDismiss) {
        onCancel()
    }

    LaunchedEffect(mode, showBiometric) {
        if (showBiometric && (mode == PinFlowMode.UNLOCK_APP || mode == PinFlowMode.VERIFY_FOR_DEACTIVATE)) {
            BiometricHelper.authenticate(
                context = context,
                onSuccess = onBiometricSuccess,
                onError = { msg -> localError = msg }
            )
        }
    }

    val title = when {
        isSetup && firstEntryForConfirm != null -> stringResource(R.string.pin_confirm_title)
        mode == PinFlowMode.SETUP_NEW -> stringResource(R.string.pin_setup_title)
        mode == PinFlowMode.CHANGE_SET_NEW -> "Enter New Guard PIN"
        mode == PinFlowMode.CHANGE_VERIFY_OLD -> "Verify Current PIN"
        mode == PinFlowMode.DISABLE_VERIFY -> "Confirm PIN to Remove"
        mode == PinFlowMode.VERIFY_FOR_DEACTIVATE -> "Authorize Deactivation"
        else -> stringResource(R.string.pin_gate_title)
    }

    val subtitle = when {
        isSetup && firstEntryForConfirm != null -> stringResource(R.string.pin_confirm_subtitle)
        isSetup -> stringResource(R.string.pin_setup_subtitle)
        mode == PinFlowMode.CHANGE_VERIFY_OLD -> "Enter your current PIN or use biometrics before changing it."
        mode == PinFlowMode.DISABLE_VERIFY -> "Verify your PIN to disable FocusGuard lock screen protection."
        mode == PinFlowMode.VERIFY_FOR_DEACTIVATE -> "Verify your PIN or biometrics to authorize deactivating this protection."
        else -> stringResource(R.string.pin_gate_subtitle)
    }

    fun handleSubmit() {
        if (enteredPin.length < 4) {
            localError = "Enter at least 4 digits."
            return
        }
        if (isSetup) {
            val first = firstEntryForConfirm
            if (first == null) {
                firstEntryForConfirm = enteredPin
                enteredPin = ""
                localError = null
            } else if (first == enteredPin) {
                onNewPinConfirmed(enteredPin)
            } else {
                firstEntryForConfirm = null
                enteredPin = ""
                localError = "PINs did not match. Start again."
            }
        } else {
            val attempt = enteredPin
            enteredPin = ""
            onVerifyPin(attempt)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        if (canDismiss) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .testTag("pin_cancel_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 420.dp)
                .align(Alignment.Center)
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = tokens.shieldActiveContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = stringResource(R.string.cd_focus_shield),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                // 6-slot PIN indicator dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(6) { index ->
                        val filled = index < enteredPin.length
                        val dotColor by animateColorAsState(
                            targetValue = when {
                                filled -> MaterialTheme.colorScheme.primary
                                index < 4 -> tokens.hairlineBorder
                                else -> tokens.hairlineBorder.copy(alpha = 0.4f)
                            },
                            label = "pin_dot"
                        )
                        Box(
                            modifier = Modifier
                                .size(if (filled) 15.dp else 13.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                }

                Text(
                    text = localError ?: if (enteredPin.length >= 4) "Tap ✓ to confirm (${enteredPin.length} digits)" else "4–6 digits",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (localError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.height(20.dp)
                )
            }

            // Minimalist numeric keypad
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9")
                )
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        row.forEach { digit ->
                            PinDigitKey(
                                label = digit,
                                onClick = {
                                    if (enteredPin.length < 6) {
                                        localError = null
                                        enteredPin += digit
                                    }
                                }
                            )
                        }
                    }
                }

                // Bottom row: Backspace, 0, Confirm
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    PinActionKey(
                        testTag = "pin_backspace_button",
                        contentDescription = stringResource(R.string.cd_delete_digit),
                        enabled = enteredPin.isNotEmpty(),
                        onClick = {
                            if (enteredPin.isNotEmpty()) {
                                enteredPin = enteredPin.dropLast(1)
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Backspace,
                            contentDescription = stringResource(R.string.cd_delete_digit),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    PinDigitKey(
                        label = "0",
                        onClick = {
                            if (enteredPin.length < 6) {
                                localError = null
                                enteredPin += "0"
                            }
                        }
                    )

                    PinActionKey(
                        testTag = "pin_confirm_button",
                        contentDescription = "Confirm PIN",
                        enabled = enteredPin.length >= 4,
                        highlighted = enteredPin.length >= 4,
                        onClick = { handleSubmit() }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Confirm PIN",
                            tint = if (enteredPin.length >= 4) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            }
                        )
                    }
                }
            }

            if (showBiometric) {
                TextButton(
                    onClick = {
                        BiometricHelper.authenticate(
                            context = context,
                            onSuccess = onBiometricSuccess,
                            onError = { msg -> localError = msg }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("pin_biometric_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Fingerprint,
                        contentDescription = stringResource(R.string.cd_biometric_unlock),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.pin_biometric_button),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun PinDigitKey(
    label: String,
    onClick: () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, tokens.hairlineBorder),
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("pin_key_$label")
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun PinActionKey(
    testTag: String,
    contentDescription: String,
    enabled: Boolean,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val tokens = FocusGuardTokens.colors
    Surface(
        shape = CircleShape,
        color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (highlighted) MaterialTheme.colorScheme.primary else tokens.hairlineBorder
        ),
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = contentDescription, onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}
