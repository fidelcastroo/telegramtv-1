package com.telegramplus.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.telegramplus.data.local.AppThemeMode

private val AmoledColorScheme = darkColorScheme(
    primary = TvBlue,
    onPrimary = Color.White,
    primaryContainer = TvBlueContainerDark,
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = TurboEmerald,
    onSecondary = Color(0xFF002116),
    secondaryContainer = TurboEmeraldContainerDark,
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = DownloadViolet,
    onTertiary = Color.White,
    tertiaryContainer = DownloadVioletContainerDark,
    onTertiaryContainer = Color(0xFFE0E7FF),
    error = SignalCrimson,
    onError = Color.White,
    errorContainer = SignalCrimsonContainerDark,
    onErrorContainer = Color(0xFFFECACA),
    background = AmoledBackground,
    onBackground = InkPrimaryDark,
    surface = AmoledSurface,
    onSurface = InkPrimaryDark,
    surfaceVariant = AmoledSurfaceContainerHigh,
    onSurfaceVariant = InkSecondaryDark,
    surfaceContainerLowest = AmoledSurfaceContainerLowest,
    surfaceContainerLow = AmoledSurfaceContainerLow,
    surfaceContainer = AmoledSurfaceContainer,
    surfaceContainerHigh = AmoledSurfaceContainerHigh,
    surfaceContainerHighest = AmoledSurfaceContainerHighest,
    outline = AmoledOutline,
    outlineVariant = AmoledOutlineVariant
)

private val ClassicDarkColorScheme = darkColorScheme(
    primary = TvBlue,
    onPrimary = Color.White,
    primaryContainer = TvBlueContainerDark,
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = TurboEmerald,
    onSecondary = Color(0xFF002116),
    secondaryContainer = TurboEmeraldContainerDark,
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = DownloadViolet,
    onTertiary = Color.White,
    tertiaryContainer = DownloadVioletContainerDark,
    onTertiaryContainer = Color(0xFFE0E7FF),
    error = SignalCrimson,
    onError = Color.White,
    errorContainer = SignalCrimsonContainerDark,
    onErrorContainer = Color(0xFFFECACA),
    background = DarkBackground,
    onBackground = InkPrimaryDark,
    surface = DarkSurface,
    onSurface = InkPrimaryDark,
    surfaceVariant = DarkSurfaceContainerHigh,
    onSurfaceVariant = InkSecondaryDark,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    outline = Color(0xFF394254),
    outlineVariant = Color(0xFF28303F)
)

private val CrispLightColorScheme = lightColorScheme(
    primary = TvBlueDeep,
    onPrimary = Color.White,
    primaryContainer = TvBlueContainerLight,
    onPrimaryContainer = Color(0xFF0F2952),
    secondary = Color(0xFF059669),
    onSecondary = Color.White,
    secondaryContainer = TurboEmeraldContainerLight,
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = Color(0xFF4F46E5),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE0E7FF),
    onTertiaryContainer = Color(0xFF1E1B4B),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    background = LightBackground,
    onBackground = InkPrimaryLight,
    surface = LightSurface,
    onSurface = InkPrimaryLight,
    surfaceVariant = LightSurfaceContainerHigh,
    onSurfaceVariant = InkSecondaryLight,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0)
)

@Composable
fun TelegramTvTheme(
    themeMode: AppThemeMode = AppThemeMode.AMOLED,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()

    val isDarkAppearance = when (themeMode) {
        AppThemeMode.AMOLED, AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.DYNAMIC, AppThemeMode.SYSTEM -> systemDark
    }

    val colorScheme = when (themeMode) {
        AppThemeMode.AMOLED -> AmoledColorScheme
        AppThemeMode.DARK -> ClassicDarkColorScheme
        AppThemeMode.LIGHT -> CrispLightColorScheme
        AppThemeMode.SYSTEM -> if (systemDark) AmoledColorScheme else CrispLightColorScheme
        AppThemeMode.DYNAMIC -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDark) ClassicDarkColorScheme else CrispLightColorScheme
            }
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDarkAppearance
                    isAppearanceLightNavigationBars = !isDarkAppearance
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = TelegramTvTypography,
        content = content
    )
}
