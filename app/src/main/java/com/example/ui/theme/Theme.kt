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

private val OrchardLightColors = lightColorScheme(
    primary = OrchardGreen,
    onPrimary = CrispIvory,
    primaryContainer = SageTint,
    onPrimaryContainer = OrchardGreenDark,
    secondary = TangerineAccent,
    onSecondary = CrispIvory,
    secondaryContainer = TangerineSoft,
    onSecondaryContainer = Color(0xFF7D2E1A),
    tertiary = HarvestAmber,
    onTertiary = CharcoalInk,
    tertiaryContainer = HarvestAmberSoft,
    onTertiaryContainer = Color(0xFF634405),
    error = BerryCrimson,
    onError = CrispIvory,
    errorContainer = BerryCrimsonSoft,
    onErrorContainer = Color(0xFF780B13),
    background = WarmAlabaster,
    onBackground = CharcoalInk,
    surface = CrispIvory,
    onSurface = CharcoalInk,
    surfaceVariant = SoftSageSurface,
    onSurfaceVariant = SlateMuted,
    outline = LinenBorder,
    outlineVariant = Color(0xFFECE8DF),
)

private val OrchardDarkColors = darkColorScheme(
    primary = MintHighlight,
    onPrimary = OrchardGreenDark,
    primaryContainer = Color(0xFF1F4735),
    onPrimaryContainer = Color(0xFFD8F3DC),
    secondary = WarmCoralDark,
    onSecondary = Color(0xFF421509),
    secondaryContainer = Color(0xFF5A2517),
    onSecondaryContainer = Color(0xFFFFDBD1),
    tertiary = Color(0xFFF3C669),
    onTertiary = Color(0xFF3A2800),
    tertiaryContainer = Color(0xFF4C370B),
    onTertiaryContainer = Color(0xFFFFE6B0),
    error = Color(0xFFFF8990),
    onError = Color(0xFF5C050C),
    errorContainer = Color(0xFF6B1018),
    onErrorContainer = Color(0xFFFFDADE),
    background = ForestObsidian,
    onBackground = MistText,
    surface = DeepMossSurface,
    onSurface = MistText,
    surfaceVariant = ElevatedMoss,
    onSurfaceVariant = SageMutedDark,
    outline = Color(0xFF334339),
    outlineVariant = Color(0xFF25322A),
)

val OrchardShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun OrchardFreshTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) OrchardDarkColors else OrchardLightColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = OrchardShapes,
        content = content,
    )
}
