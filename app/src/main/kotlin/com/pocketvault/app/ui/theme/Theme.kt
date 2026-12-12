package com.pocketvault.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val EmeraldPrimary = Color(0xFF0E6B5C)
val EmeraldLight = Color(0xFF34A08C)
val EmeraldContainer = Color(0xFFD6F3EC)
val SlateSecondary = Color(0xFF354F52)
val AmberWarning = Color(0xFFD97706)
val CoralAlert = Color(0xFFC81E1E)
val PositiveGreen = Color(0xFF15803D)

private val LightColors = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = Color(0xFF06362E),
    secondary = SlateSecondary,
    onSecondary = Color.White,
    background = Color(0xFFF6F8F7),
    onBackground = Color(0xFF121C1A),
    surface = Color.White,
    onSurface = Color(0xFF121C1A),
    surfaceVariant = Color(0xFFEAF0EE),
    onSurfaceVariant = Color(0xFF475754),
    error = CoralAlert,
)

private val DarkColors = darkColorScheme(
    primary = EmeraldLight,
    onPrimary = Color(0xFF042620),
    primaryContainer = Color(0xFF0D473D),
    onPrimaryContainer = Color(0xFFD6F3EC),
    secondary = Color(0xFF84A98C),
    onSecondary = Color(0xFF0D1F1A),
    background = Color(0xFF0E1413),
    onBackground = Color(0xFFE7EFECE),
    surface = Color(0xFF161F1E),
    onSurface = Color(0xFFE7EFEC),
    surfaceVariant = Color(0xFF222E2C),
    onSurfaceVariant = Color(0xFFA6B8B4),
    error = Color(0xFFFF6B6B),
)

@Composable
fun PocketVaultTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
