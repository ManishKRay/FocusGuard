package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class FocusGuardSemanticColors(
    val allowance: Color,
    val allowanceContainer: Color,
    val cooldown: Color,
    val cooldownContainer: Color,
    val hardLock: Color,
    val hardLockContainer: Color,
    val shieldActive: Color,
    val shieldActiveContainer: Color,
    val hairlineBorder: Color,
    val subtleText: Color
)

private val DarkSemanticColors = FocusGuardSemanticColors(
    allowance = AllowanceCyan,
    allowanceContainer = AllowanceCyanContainer,
    cooldown = WarmAmber,
    cooldownContainer = WarmAmberContainer,
    hardLock = LockCrimson,
    hardLockContainer = LockCrimsonContainer,
    shieldActive = ElectricSage,
    shieldActiveContainer = ElectricSageMuted,
    hairlineBorder = HairlineDark,
    subtleText = MistSecondary
)

private val LightSemanticColors = FocusGuardSemanticColors(
    allowance = DeepCyan,
    allowanceContainer = LightCyanContainer,
    cooldown = DeepAmber,
    cooldownContainer = LightAmberContainer,
    hardLock = DeepCrimson,
    hardLockContainer = LightCrimsonContainer,
    shieldActive = DeepSage,
    shieldActiveContainer = DeepSageContainer,
    hairlineBorder = HairlineLight,
    subtleText = InkSecondary
)

val LocalFocusGuardColors = staticCompositionLocalOf { DarkSemanticColors }

private val FocusGuardDarkColorScheme = darkColorScheme(
    primary = ElectricSage,
    onPrimary = ElectricSageDark,
    primaryContainer = ElectricSageMuted,
    onPrimaryContainer = ElectricSage,
    secondary = WarmAmber,
    onSecondary = Color(0xFF281A00),
    secondaryContainer = WarmAmberContainer,
    onSecondaryContainer = WarmAmber,
    tertiary = MistSecondary,
    onTertiary = ObsidianCanvas,
    background = ObsidianCanvas,
    onBackground = MistPrimary,
    surface = GraphiteSurface,
    onSurface = MistPrimary,
    surfaceVariant = SlateCard,
    onSurfaceVariant = MistSecondary,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = GraphiteSurface,
    surfaceContainer = SlateCard,
    surfaceContainerHigh = SlateElevated,
    outline = HairlineDark,
    outlineVariant = HairlineDark,
    error = LockCrimson,
    onError = Color(0xFF2C0607),
    errorContainer = LockCrimsonContainer,
    onErrorContainer = LockCrimson
)

private val FocusGuardLightColorScheme = lightColorScheme(
    primary = DeepSage,
    onPrimary = Color.White,
    primaryContainer = DeepSageContainer,
    onPrimaryContainer = Color(0xFF053D29),
    secondary = DeepAmber,
    onSecondary = Color.White,
    secondaryContainer = LightAmberContainer,
    onSecondaryContainer = Color(0xFF422700),
    tertiary = InkSecondary,
    onTertiary = Color.White,
    background = AlabasterCanvas,
    onBackground = InkPrimary,
    surface = CloudSurface,
    onSurface = InkPrimary,
    surfaceVariant = SoftStoneCard,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = CloudSurface,
    surfaceContainerLow = AlabasterCanvas,
    surfaceContainer = SoftStoneCard,
    surfaceContainerHigh = Color(0xFFE2E8F0),
    outline = HairlineLight,
    outlineVariant = HairlineLight,
    error = DeepCrimson,
    onError = Color.White,
    errorContainer = LightCrimsonContainer,
    onErrorContainer = DeepCrimson
)

val FocusGuardShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

enum class ThemePreference {
    DARK,
    LIGHT,
    SYSTEM
}

@Composable
fun FocusGuardTheme(
    themePreference: ThemePreference = ThemePreference.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themePreference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDark) FocusGuardDarkColorScheme else FocusGuardLightColorScheme
    val semanticColors = if (useDark) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalFocusGuardColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FocusGuardTypography,
            shapes = FocusGuardShapes,
            content = content
        )
    }
}

object FocusGuardTokens {
    val colors: FocusGuardSemanticColors
        @Composable get() = LocalFocusGuardColors.current
}
