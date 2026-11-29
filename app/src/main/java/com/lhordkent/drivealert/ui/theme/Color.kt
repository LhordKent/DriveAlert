package com.lhordkent.drivealert.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
internal data class DriveAlertPalette(
    val ink: Color,
    val inkRaised: Color,
    val surface: Color,
    val surfaceStrong: Color,
    val border: Color,
    val borderSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val signal: Color,
    val action: Color,
    val signalSoft: Color,
    val success: Color,
    val successSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val info: Color,
    val infoSoft: Color,
)

internal val DarkPalette = DriveAlertPalette(
    ink = Color(0xFF121011),
    inkRaised = Color(0xFF1B1819),
    surface = Color(0xFF242021),
    surfaceStrong = Color(0xFF2D2729),
    border = Color(0xFF4B4144),
    borderSoft = Color(0xFF352F31),
    textPrimary = Color(0xFFF5EFF0),
    textSecondary = Color(0xFFC9BFC1),
    textMuted = Color(0xFF9E9295),
    signal = Color(0xFFFF6069),
    action = Color(0xFFBF2634),
    signalSoft = Color(0xFF4B2025),
    success = Color(0xFF55D68B),
    successSoft = Color(0xFF163C2A),
    warning = Color(0xFFF2BE4D),
    warningSoft = Color(0xFF443719),
    info = Color(0xFF74B7FF),
    infoSoft = Color(0xFF183650),
)

internal val LightPalette = DriveAlertPalette(
    ink = Color(0xFFF8F5F4),
    inkRaised = Color(0xFFF1EBEB),
    surface = Color(0xFFFFFFFF),
    surfaceStrong = Color(0xFFF0E8E9),
    border = Color(0xFF8E7E82),
    borderSoft = Color(0xFFDED3D4),
    textPrimary = Color(0xFF281F22),
    textSecondary = Color(0xFF514247),
    textMuted = Color(0xFF64565B),
    signal = Color(0xFFA82235),
    action = Color(0xFFAE2435),
    signalSoft = Color(0xFFF9E2E7),
    success = Color(0xFF17623A),
    successSoft = Color(0xFFE2F4E7),
    warning = Color(0xFF775000),
    warningSoft = Color(0xFFF8ECCC),
    info = Color(0xFF205988),
    infoSoft = Color(0xFFE2EFFB),
)

internal val LocalPalette = staticCompositionLocalOf { DarkPalette }

val OnDriveRed = Color(0xFFFFFFFF)

val Ink: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.ink

val InkRaised: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.inkRaised

val Surface: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.surface

val SurfaceStrong: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.surfaceStrong

val Border: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.border

val BorderSoft: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.borderSoft

val TextPrimary: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.textPrimary

val TextSecondary: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.textSecondary

val TextMuted: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.textMuted

val DriveRed: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.signal

val DriveRedPressed: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.action

val DriveRedSoft: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.signalSoft

val Success: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.success

val SuccessSoft: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.successSoft

val Warning: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.warning

val WarningSoft: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.warningSoft

val Info: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.info

val InfoSoft: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.infoSoft
