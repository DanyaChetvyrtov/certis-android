package ru.digitalhustle.certis.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF006B4F),
    primaryContainer = Color(0xFFBAF2DD),
    onPrimaryContainer = Color(0xFF003829),
    background = Color(0xFFF7F4EE),
    onBackground = Color(0xFF081A31),
    surface = Color(0xFFFFFEFA),
    onSurface = Color(0xFF081A31),
    onSurfaceVariant = Color(0xFF48586B),
    surfaceContainer = Color(0xFFF0EDE7),
    surfaceContainerLow = Color(0xFFFCFAF5),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6FE3B6),
    onPrimary = Color(0xFF003829),
    primaryContainer = Color(0xFF174E3C),
    onPrimaryContainer = Color(0xFFBAF2DD),
    background = Color(0xFF0D1928),
    onBackground = Color(0xFFE7EEF8),
    surface = Color(0xFF131F30),
    onSurface = Color(0xFFE7EEF8),
    onSurfaceVariant = Color(0xFFBBC8D9),
    surfaceContainer = Color(0xFF182537),
    surfaceContainerLow = Color(0xFF131F30),
)

@Composable
fun CertisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
