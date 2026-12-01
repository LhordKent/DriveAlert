package com.lhordkent.drivealert.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

private fun DriveAlertPalette.colorScheme(base: ColorScheme) = base.copy(
    primary = action,
    onPrimary = OnDriveRed,
    primaryContainer = signalSoft,
    onPrimaryContainer = textPrimary,
    inversePrimary = signal,
    secondary = info,
    onSecondary = ink,
    secondaryContainer = infoSoft,
    onSecondaryContainer = textPrimary,
    tertiary = warning,
    onTertiary = ink,
    tertiaryContainer = warningSoft,
    onTertiaryContainer = warning,
    background = ink,
    onBackground = textPrimary,
    surface = surface,
    onSurface = textPrimary,
    surfaceVariant = surfaceStrong,
    onSurfaceVariant = textSecondary,
    surfaceTint = action,
    surfaceBright = surface,
    surfaceDim = ink,
    surfaceContainerLowest = ink,
    surfaceContainerLow = inkRaised,
    surfaceContainer = surface,
    surfaceContainerHigh = surfaceStrong,
    surfaceContainerHighest = surfaceStrong,
    inverseSurface = textPrimary,
    inverseOnSurface = ink,
    outline = border,
    outlineVariant = borderSoft,
    error = signal,
    onError = if (this == DarkPalette) ink else OnDriveRed,
    errorContainer = signalSoft,
    onErrorContainer = signal,
)

private val DarkColorScheme = DarkPalette.colorScheme(darkColorScheme())
private val LightColorScheme = LightPalette.colorScheme(lightColorScheme())

internal data class Appearance(val darkTheme: Boolean, val onChange: ((Boolean) -> Unit)?)

internal val LocalAppearance = staticCompositionLocalOf { Appearance(darkTheme = true, onChange = null) }

@Composable
fun DriveAlertTheme(
    darkTheme: Boolean = true,
    onDarkThemeChange: ((Boolean) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalAppearance provides Appearance(darkTheme, onDarkThemeChange),
        LocalPalette provides if (darkTheme) DarkPalette else LightPalette,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            typography = Typography,
            content = content,
        )
    }
}
