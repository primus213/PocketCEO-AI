package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

enum class ThemePreference {
    SYSTEM, LIGHT, DARK
}

private val LightColorScheme = lightColorScheme(
    primary = RoyalBluePrimary,
    onPrimary = LightSurface,
    primaryContainer = RoyalBlueSoftContainer,
    onPrimaryContainer = RoyalBluePrimary,
    secondary = EmeraldMuted,
    onSecondary = LightSurface,
    secondaryContainer = EmeraldSoftContainer,
    onSecondaryContainer = EmeraldMuted,
    tertiary = PurpleMuted,
    onTertiary = LightSurface,
    tertiaryContainer = PurpleSoftContainer,
    onTertiaryContainer = PurpleMuted,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightOutline,
    error = RoseMuted,
    onError = LightSurface,
    errorContainer = RoseSoftContainer,
    onErrorContainer = RoseMuted
)

private val ColorErrorDark = androidx.compose.ui.graphics.Color(0xFFE58A92)

private val DarkColorScheme = darkColorScheme(
    primary = RoyalBlueDarkPrimary,
    onPrimary = DarkBackground,
    primaryContainer = RoyalBlueDarkContainer,
    onPrimaryContainer = RoyalBlueDarkPrimary,
    secondary = EmeraldDark,
    onSecondary = DarkBackground,
    secondaryContainer = EmeraldDarkContainer,
    onSecondaryContainer = EmeraldDark,
    tertiary = PurpleDark,
    onTertiary = DarkBackground,
    tertiaryContainer = PurpleDarkContainer,
    onTertiaryContainer = PurpleDark,
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkOutline,
    error = ColorErrorDark,
    onError = DarkBackground
)

val PocketShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PocketCeoTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = PocketShapes,
        content = content
    )
}
