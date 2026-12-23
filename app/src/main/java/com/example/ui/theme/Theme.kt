package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = ElectricCyan,
    secondary = NeonEmerald,
    onSecondary = ObsidianVoid,
    secondaryContainer = NeonEmeraldContainer,
    onSecondaryContainer = NeonEmerald,
    tertiary = CyberIndigo,
    onTertiary = ObsidianVoid,
    tertiaryContainer = CyberIndigoContainer,
    onTertiaryContainer = CyberIndigo,
    background = ObsidianVoid,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = Color(0xFF25344E),
    outline = ObsidianBorderStrong,
    outlineVariant = ObsidianBorder,
    error = SignalRose,
    onError = ObsidianVoid,
    errorContainer = SignalRoseContainer,
    onErrorContainer = SignalRose
)

private val LightColorScheme = lightColorScheme(
    primary = DaylightCyan,
    onPrimary = Color.White,
    primaryContainer = DaylightCyanContainer,
    onPrimaryContainer = DaylightCyan,
    secondary = DaylightEmerald,
    onSecondary = Color.White,
    secondaryContainer = DaylightEmeraldContainer,
    onSecondaryContainer = DaylightEmerald,
    tertiary = DaylightIndigo,
    onTertiary = Color.White,
    background = DaylightBg,
    onBackground = TextPrimaryLight,
    surface = DaylightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = DaylightSurfaceHigh,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = DaylightSurface,
    surfaceContainer = DaylightSurfaceHigh,
    surfaceContainerHigh = DaylightSurfaceHighest,
    surfaceContainerHighest = Color(0xFFD5DFEE),
    outline = Color(0xFF94A3B8),
    outlineVariant = DaylightBorder,
    error = DaylightRose,
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = DaylightRose
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Immutable
data class SignalColors(
    val good: Color,
    val goodContainer: Color,
    val medium: Color,
    val mediumContainer: Color,
    val bad: Color,
    val badContainer: Color,
    val vless: Color,
    val vlessContainer: Color,
    val vmess: Color,
    val vmessContainer: Color,
    val trojan: Color,
    val trojanContainer: Color,
    val ss: Color,
    val ssContainer: Color,
    val hy2: Color,
    val hy2Container: Color,
    val tuic: Color,
    val tuicContainer: Color,
    val borderSubtle: Color,
    val isDark: Boolean
)

private val DarkSignalColors = SignalColors(
    good = NeonEmerald,
    goodContainer = NeonEmeraldContainer,
    medium = SignalAmber,
    mediumContainer = SignalAmberContainer,
    bad = SignalRose,
    badContainer = SignalRoseContainer,
    vless = ElectricCyan,
    vlessContainer = ElectricCyanContainer,
    vmess = CyberIndigo,
    vmessContainer = CyberIndigoContainer,
    trojan = SignalRose,
    trojanContainer = SignalRoseContainer,
    ss = NeonEmerald,
    ssContainer = NeonEmeraldContainer,
    hy2 = SignalAmber,
    hy2Container = SignalAmberContainer,
    tuic = SignalSky,
    tuicContainer = SignalSkyContainer,
    borderSubtle = ObsidianBorder,
    isDark = true
)

private val LightSignalColors = SignalColors(
    good = DaylightEmerald,
    goodContainer = DaylightEmeraldContainer,
    medium = DaylightAmber,
    mediumContainer = Color(0xFFFEF3C7),
    bad = DaylightRose,
    badContainer = Color(0xFFFFE4E6),
    vless = DaylightCyan,
    vlessContainer = DaylightCyanContainer,
    vmess = DaylightIndigo,
    vmessContainer = Color(0xFFE0E7FF),
    trojan = DaylightRose,
    trojanContainer = Color(0xFFFFE4E6),
    ss = DaylightEmerald,
    ssContainer = DaylightEmeraldContainer,
    hy2 = DaylightAmber,
    hy2Container = Color(0xFFFEF3C7),
    tuic = Color(0xFF0284C7),
    tuicContainer = Color(0xFFE0F2FE),
    borderSubtle = DaylightBorder,
    isDark = false
)

val LocalSignalColors = staticCompositionLocalOf { DarkSignalColors }

enum class AppThemeMode {
    DARK, LIGHT, SYSTEM
}

@Composable
fun ConfigYabTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val signalColors = if (darkTheme) DarkSignalColors else LightSignalColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalSignalColors provides signalColors,
        LocalLayoutDirection provides LayoutDirection.Rtl
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
