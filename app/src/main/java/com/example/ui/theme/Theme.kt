package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val RadarDarkColorScheme = darkColorScheme(
    primary = RadarGreen,
    onPrimary = RadarOnGreen,
    primaryContainer = RadarGreenContainer,
    onPrimaryContainer = RadarGreen,
    secondary = RadarWifiYellow,
    onSecondary = RadarOnGreen,
    secondaryContainer = RadarWifiYellowContainer,
    onSecondaryContainer = RadarWifiYellowGlow,
    tertiary = RadarBleRed,
    onTertiary = RadarOnRed,
    tertiaryContainer = RadarBleRedContainer,
    onTertiaryContainer = RadarBleRedGlow,
    background = RadarBgDeep,
    onBackground = RadarTextPrimary,
    surface = RadarSurfacePanel,
    onSurface = RadarTextPrimary,
    surfaceVariant = RadarSurfaceElevated,
    onSurfaceVariant = RadarTextSecondary,
    outline = RadarOutline,
    outlineVariant = RadarGreenSubtle,
    error = RadarError,
    onError = RadarOnRed,
    errorContainer = RadarBleRedContainer,
    onErrorContainer = RadarBleRedGlow
)

private val RadarShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp)
)

@Composable
fun NearbyRadarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RadarDarkColorScheme,
        typography = Typography,
        shapes = RadarShapes,
        content = content
    )
}
