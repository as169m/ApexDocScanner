package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.apexscan.domain.model.ThemeMode

private val ApexDarkColorScheme = darkColorScheme(
    primary = ApexBlueLight,
    onPrimary = Color(0xFF071A40),
    primaryContainer = Color(0xFF17367A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = ApexVioletLight,
    onSecondary = Color(0xFF220952),
    secondaryContainer = Color(0xFF3E1E85),
    onSecondaryContainer = Color(0xFFEDE9FE),
    tertiary = ApexCyan,
    onTertiary = Color(0xFF002026),
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainer = Color(0xFF151F33),
    surfaceContainerHigh = Color(0xFF1C2942),
    surfaceContainerLow = Color(0xFF0E1525),
    outline = DarkOutline,
    outlineVariant = Color(0xFF1F2D45),
    error = ApexError,
    onError = Color.White
)

private val ApexLightColorScheme = lightColorScheme(
    primary = ApexBlue,
    onPrimary = Color.White,
    primaryContainer = ApexBlueContainer,
    onPrimaryContainer = ApexOnBlueContainer,
    secondary = ApexViolet,
    onSecondary = Color.White,
    secondaryContainer = ApexVioletContainer,
    onSecondaryContainer = ApexOnVioletContainer,
    tertiary = ApexCyan,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE7EEF7),
    surfaceContainerLow = Color(0xFFFAFBFD),
    outline = LightOutline,
    outlineVariant = Color(0xFFE2E8F0),
    error = ApexError,
    onError = Color.White
)

val ApexShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MyApplicationTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> ApexDarkColorScheme
        else -> ApexLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = ApexShapes,
        content = content
    )
}
