package ru.digitalhustle.certis.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LightColors = lightColorScheme(
    primary = Color(0xFF006A55),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD4EBDD),
    onPrimaryContainer = Color(0xFF004D3C),
    secondaryContainer = Color(0xFFDCE8F1),
    onSecondaryContainer = Color(0xFF184D6B),
    tertiaryContainer = Color(0xFF122C40),
    onTertiaryContainer = Color(0xFFF9FBFC),
    error = Color(0xFFAC4933),
    errorContainer = Color(0xFFF6DDD3),
    onErrorContainer = Color(0xFF8F3828),
    background = Color(0xFFF7F5EF),
    onBackground = Color(0xFF10263A),
    surface = Color(0xFFFCFBF8),
    onSurface = Color(0xFF10263A),
    onSurfaceVariant = Color(0xFF4E5963),
    outline = Color(0xFF786F64),
    outlineVariant = Color(0xFFE0DBD1),
    surfaceContainer = Color(0xFFF1EEE7),
    surfaceContainerLow = Color(0xFFFCFBF8),
    surfaceContainerHigh = Color(0xFFEBE7DE),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF79D9B6),
    onPrimary = Color(0xFF00382B),
    primaryContainer = Color(0xFF214C42),
    onPrimaryContainer = Color(0xFFBCF3DC),
    secondaryContainer = Color(0xFF243E53),
    onSecondaryContainer = Color(0xFFB6DAF3),
    tertiaryContainer = Color(0xFF203B53),
    onTertiaryContainer = Color(0xFFF3F8FC),
    error = Color(0xFFFFAD96),
    errorContainer = Color(0xFF512E2A),
    onErrorContainer = Color(0xFFFFC2B0),
    background = Color(0xFF111C26),
    onBackground = Color(0xFFEAF1F5),
    surface = Color(0xFF182631),
    onSurface = Color(0xFFEAF1F5),
    onSurfaceVariant = Color(0xFFBDC9D1),
    outline = Color(0xFF8797A0),
    outlineVariant = Color(0xFF384A56),
    surfaceContainer = Color(0xFF202F3A),
    surfaceContainerLow = Color(0xFF182631),
    surfaceContainerHigh = Color(0xFF293C48),
)

private val DefaultTypography = Typography()

private val CertisTypography = Typography(
    displaySmall = DefaultTypography.displaySmall.copy(
        fontSize = 42.sp, lineHeight = 48.sp, letterSpacing = (-1.6).sp, fontWeight = FontWeight.Bold,
    ),
    headlineLarge = DefaultTypography.headlineLarge.copy(
        fontWeight = FontWeight.Bold, letterSpacing = (-0.9).sp,
    ),
    titleLarge = DefaultTypography.titleLarge.copy(
        fontWeight = FontWeight.Bold, letterSpacing = (-0.35).sp,
    ),
    titleMedium = DefaultTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = DefaultTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

private val CertisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun CertisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = CertisTypography,
        shapes = CertisShapes,
        content = content,
    )
}
