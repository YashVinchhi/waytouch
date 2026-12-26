package com.yash.remotecontrol.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.yash.remotecontrol.domain.model.ThemeMode

@Immutable
data class WayTouchColors(
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val border: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val isDark: Boolean
)

val LocalWayTouchColors = staticCompositionLocalOf {
    WayTouchColors(
        bg = LightBg,
        surface = LightSurface,
        surfaceAlt = LightSurfaceAlt,
        border = LightBorder,
        ink = LightInk,
        inkSecondary = LightInkSecondary,
        inkMuted = LightInkMuted,
        isDark = false
    )
}

private val LightScheme = lightColorScheme(
    primary = FigmaBlue,
    onPrimary = Color.White,
    primaryContainer = FigmaBlueSoft,
    onPrimaryContainer = LightInk,
    secondary = FigmaPurple,
    onSecondary = Color.White,
    secondaryContainer = FigmaPurpleSoft,
    onSecondaryContainer = LightInk,
    tertiary = FigmaGreen,
    onTertiary = Color.White,
    background = LightBg,
    onBackground = LightInk,
    surface = LightSurface,
    onSurface = LightInk,
    surfaceVariant = LightSurfaceAlt,
    onSurfaceVariant = LightInkSecondary,
    outline = LightBorder,
    error = FigmaCoral,
    onError = Color.White
)

private val DarkScheme = darkColorScheme(
    primary = FigmaBlue,
    onPrimary = Color.White,
    primaryContainer = FigmaBlueSoft,
    onPrimaryContainer = DarkInk,
    secondary = FigmaPurple,
    onSecondary = Color.White,
    secondaryContainer = FigmaPurpleSoft,
    onSecondaryContainer = DarkInk,
    tertiary = FigmaGreen,
    onTertiary = Color.Black,
    background = DarkBg,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceAlt,
    onSurfaceVariant = DarkInkSecondary,
    outline = DarkBorder,
    error = FigmaCoral,
    onError = Color.White
)

private val WayTouchTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        letterSpacing = (-0.5).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        letterSpacing = (-0.2).sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        letterSpacing = 0.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.5.sp,
        letterSpacing = 0.1.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp
    )
)

@Composable
fun WayTouchTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val customColors = if (useDark) {
        WayTouchColors(
            bg = DarkBg,
            surface = DarkSurface,
            surfaceAlt = DarkSurfaceAlt,
            border = DarkBorder,
            ink = DarkInk,
            inkSecondary = DarkInkSecondary,
            inkMuted = DarkInkMuted,
            isDark = true
        )
    } else {
        WayTouchColors(
            bg = LightBg,
            surface = LightSurface,
            surfaceAlt = LightSurfaceAlt,
            border = LightBorder,
            ink = LightInk,
            inkSecondary = LightInkSecondary,
            inkMuted = LightInkMuted,
            isDark = false
        )
    }

    CompositionLocalProvider(LocalWayTouchColors provides customColors) {
        MaterialTheme(
            colorScheme = if (useDark) DarkScheme else LightScheme,
            typography = WayTouchTypography,
            content = content
        )
    }
}
