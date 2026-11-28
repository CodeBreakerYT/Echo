package com.example.echo.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Navy = Color(0xFF0A0A1F)
val Panel = Color(0xFF15153A)
val PanelHi = Color(0xFF1F1F52)
val Violet = Color(0xFFB388FF)
val Cyan = Color(0xFF4DE8FF)
val Rose = Color(0xFFFF6B9A)

private val Scheme = darkColorScheme(
    primary = Violet, onPrimary = Color(0xFF1A0B3D),
    secondary = Cyan, onSecondary = Color(0xFF002B33),
    tertiary = Rose,
    background = Navy, onBackground = Color(0xFFEDEBFF),
    surface = Panel, onSurface = Color(0xFFEDEBFF),
    surfaceVariant = PanelHi, onSurfaceVariant = Color(0xFFB9B6DD),
    error = Rose,
)

@Composable
fun EchoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Typography) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Scheme.onBackground, content = content)
    }
}
