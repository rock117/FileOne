package com.example.fileone.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.fileone.data.settings.AccentColor
import com.example.fileone.data.settings.AppSettings
import com.example.fileone.data.settings.ThemeMode

private val VioletLight = lightColorScheme(
    primary = Color(0xFF6750A4),
    secondary = Color(0xFF625B71),
)
private val VioletDark = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    secondary = Color(0xFFCCC2DC),
)

private val BlueLight = lightColorScheme(
    primary = Color(0xFF1B6EF3),
    secondary = Color(0xFF4A6280),
)
private val BlueDark = darkColorScheme(
    primary = Color(0xFFA8C8FF),
    secondary = Color(0xFFB9C7DA),
)

private val GreenLight = lightColorScheme(
    primary = Color(0xFF2E7D4F),
    secondary = Color(0xFF4F6353),
)
private val GreenDark = darkColorScheme(
    primary = Color(0xFF8FD9AB),
    secondary = Color(0xFFB6CCBC),
)

private val OrangeLight = lightColorScheme(
    primary = Color(0xFFB4530A),
    secondary = Color(0xFF75584A),
)
private val OrangeDark = darkColorScheme(
    primary = Color(0xFFFFB785),
    secondary = Color(0xFFE3BFAC),
)

private val PinkLight = lightColorScheme(
    primary = Color(0xFFB0306B),
    secondary = Color(0xFF75546A),
)
private val PinkDark = darkColorScheme(
    primary = Color(0xFFFFB0D0),
    secondary = Color(0xFFE2BDD4),
)

private fun staticScheme(accent: AccentColor, dark: Boolean) = when (accent) {
    AccentColor.VIOLET -> if (dark) VioletDark else VioletLight
    AccentColor.BLUE -> if (dark) BlueDark else BlueLight
    AccentColor.GREEN -> if (dark) GreenDark else GreenLight
    AccentColor.ORANGE -> if (dark) OrangeDark else OrangeLight
    AccentColor.PINK -> if (dark) PinkDark else PinkLight
}

/**
 * 主题入口：四种模式（跟随系统/浅色/深色/纯黑）× 动态取色或内置强调色。
 * 纯黑模式在深色方案上把背景压到 #000，并保留前景对比度。
 */
@Composable
fun FileOneTheme(
    settings: AppSettings = AppSettings(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.BLACK -> true
    }

    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val base = when {
        settings.dynamicColor && dynamicSupported ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        else -> staticScheme(settings.accent, dark)
    }

    val scheme = if (settings.themeMode == ThemeMode.BLACK) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
        )
    } else {
        base
    }

    MaterialTheme(colorScheme = scheme, content = content)
}
