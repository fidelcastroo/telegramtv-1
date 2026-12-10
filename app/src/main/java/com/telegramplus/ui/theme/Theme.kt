package com.telegramplus.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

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

@Composable
fun TelegramTvTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = AmoledColorScheme,
        typography = TelegramTvTypography,
        content = content
    )
}
