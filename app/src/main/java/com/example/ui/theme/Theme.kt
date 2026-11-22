package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val FosteraLightColorScheme = lightColorScheme(
    primary = FosteraEmerald,
    onPrimary = Color.White,
    primaryContainer = FosteraEmeraldContainer,
    onPrimaryContainer = MidnightNavy,
    secondary = FosteraIndigo,
    onSecondary = Color.White,
    secondaryContainer = FosteraIndigoContainer,
    onSecondaryContainer = MidnightNavy,
    tertiary = MidnightNavy,
    onTertiary = Color.White,
    background = IvoryBackground,
    onBackground = InkPrimary,
    surface = CrispWhite,
    onSurface = InkPrimary,
    surfaceVariant = SoftSlateSurface,
    onSurfaceVariant = InkSecondary,
    outline = SlateBorder,
    error = ZoneRedColor,
    onError = Color.White
)

private val FosteraDarkColorScheme = darkColorScheme(
    primary = FosteraEmeraldBright,
    onPrimary = MidnightNavy,
    primaryContainer = MidnightElevated,
    onPrimaryContainer = FosteraEmeraldBright,
    secondary = FosteraIndigoBright,
    onSecondary = MidnightNavy,
    secondaryContainer = MidnightElevated,
    onSecondaryContainer = FosteraIndigoBright,
    tertiary = FosteraEmeraldBright,
    onTertiary = MidnightNavy,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceMuted,
    outline = Color(0xFF2D385E),
    error = ZoneRedColor,
    onError = Color.White
)

val FosteraShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun FosteraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) FosteraDarkColorScheme else FosteraLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = FosteraTypography,
        shapes = FosteraShapes,
        content = content
    )
}
