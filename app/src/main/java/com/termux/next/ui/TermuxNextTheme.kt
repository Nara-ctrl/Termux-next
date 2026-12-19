package com.termux.next.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

object NextColors {
    val Bg = Color(0xFF090A0D)
    val Surface = Color(0xFF111318)
    val SurfaceElevated = Color(0xFF171A21)
    val Border = Color(0xFF30343F)
    val BorderSoft = Color(0xFF232730)
    val TextPrimary = Color(0xFFF1F3F7)
    val TextOutput = Color(0xFFD2D7E0)
    val TextSecondary = Color(0xFFAAB1BD)
    val TextMuted = Color(0xFF8C95A5)
    val ActionWhite = Color(0xFFF5F7FA)
    val ActionOnWhite = Bg
    val Accent = Color(0xFF93BDF9)
    val AccentSoft = Color(0x1993BDF9)
    val ShizukuBlue = Color(0xFF57BEF5)
    val ShizukuBright = Color(0xFFE0F5FF)
    val RootRed = Color(0xFFE23D5B)
    val RootGlow = Color(0xFFFF778C)
    val Success = Color(0xFF62D2A3)
    val Error = Color(0xFFFF8189)
    val Warning = Color(0xFFEBC17A)
}

private val TermuxNextDarkScheme = darkColorScheme(
    primary = NextColors.ActionWhite,
    onPrimary = NextColors.ActionOnWhite,
    background = NextColors.Bg,
    onBackground = NextColors.TextPrimary,
    surface = NextColors.Surface,
    onSurface = NextColors.TextPrimary,
    surfaceVariant = NextColors.SurfaceElevated,
    onSurfaceVariant = NextColors.TextSecondary,
    surfaceTint = Color.Transparent,
    outline = NextColors.Border,
    error = NextColors.Error
)

internal val TerminalText = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    lineHeight = 19.sp,
    letterSpacing = 0.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false)
)

private val TermuxNextType = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        letterSpacing = 0.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    ),
    bodyMedium = TerminalText
)

@Composable
fun TermuxNextTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = TermuxNextDarkScheme, typography = TermuxNextType, content = content)
}
