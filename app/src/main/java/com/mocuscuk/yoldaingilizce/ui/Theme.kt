package com.mocuscuk.yoldaingilizce.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Accent colours used outside the Material scheme. */
object Accent {
    val streak = Color(0xFFFFB454)
    val known = Color(0xFF5BD6A2)
    val unknown = Color(0xFFFF7A85)
}

private val Colors = darkColorScheme(
    primary = Color(0xFF8AA4FF),
    onPrimary = Color(0xFF0B1640),
    primaryContainer = Color(0xFF26346B),
    onPrimaryContainer = Color(0xFFDCE3FF),
    secondary = Color(0xFF6FD3C7),
    onSecondary = Color(0xFF00201C),
    secondaryContainer = Color(0xFF1C3A37),
    onSecondaryContainer = Color(0xFFBFF1EA),
    background = Color(0xFF0E1015),
    onBackground = Color(0xFFE6E8EF),
    surface = Color(0xFF0E1015),
    onSurface = Color(0xFFE6E8EF),
    surfaceVariant = Color(0xFF1E222C),
    onSurfaceVariant = Color(0xFFA3A9B8),
    surfaceContainerLowest = Color(0xFF0A0C10),
    surfaceContainerLow = Color(0xFF151820),
    surfaceContainer = Color(0xFF181C25),
    surfaceContainerHigh = Color(0xFF1F2430),
    surfaceContainerHighest = Color(0xFF272C39),
    outline = Color(0xFF3A4050),
    outlineVariant = Color(0xFF2A2F3B),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun YoldaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, shapes = AppShapes, content = content)
}
