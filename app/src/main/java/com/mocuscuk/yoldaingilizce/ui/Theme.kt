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
    val streak = Color(0xFFFF8A3D)
    val xp = Color(0xFFFFC83D)
    val known = Color(0xFF2BD99A)
    val unknown = Color(0xFFFF5C7A)
}

private val Colors = darkColorScheme(
    primary = Color(0xFFB69CFF),
    onPrimary = Color(0xFF22005D),
    primaryContainer = Color(0xFF4A2FA8),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFFFC83D),
    onSecondary = Color(0xFF3A2400),
    secondaryContainer = Color(0xFF5A4310),
    onSecondaryContainer = Color(0xFFFFE6A8),
    background = Color(0xFF140D26),
    onBackground = Color(0xFFF1ECFF),
    surface = Color(0xFF140D26),
    onSurface = Color(0xFFF1ECFF),
    surfaceVariant = Color(0xFF2C2257),
    onSurfaceVariant = Color(0xFFB9AEDB),
    surfaceContainerLowest = Color(0xFF0E0A1A),
    surfaceContainerLow = Color(0xFF1B1336),
    surfaceContainer = Color(0xFF221944),
    surfaceContainerHigh = Color(0xFF2C2257),
    surfaceContainerHighest = Color(0xFF382B6B),
    outline = Color(0xFF5A4C8F),
    outlineVariant = Color(0xFF34295C),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
)

@Composable
fun YoldaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, shapes = AppShapes, content = content)
}
