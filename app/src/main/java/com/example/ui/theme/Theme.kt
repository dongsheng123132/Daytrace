package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DaytraceDarkColorScheme = darkColorScheme(
    primary = AiIndigo,
    onPrimary = Color(0xFF0F1230),
    primaryContainer = AiIndigoContainer,
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = VadEmerald,
    onSecondary = Color(0xFF00201E),
    secondaryContainer = VadEmeraldContainer,
    onSecondaryContainer = Color(0xFF99F6E4),
    tertiary = VaultGold,
    onTertiary = Color(0xFF231600),
    tertiaryContainer = VaultGoldContainer,
    onTertiaryContainer = VaultGoldBright,
    error = GapRose,
    onError = Color.White,
    errorContainer = GapRoseContainer,
    onErrorContainer = Color(0xFFFECDD3),
    background = ObsidianBg,
    onBackground = InkPrimary,
    surface = CarbonSurface,
    onSurface = InkPrimary,
    surfaceVariant = InstrumentSurface,
    onSurfaceVariant = InkSecondary,
    surfaceContainerHigh = ElevatedPanel,
    outline = SubtleOutline,
    outlineVariant = Color(0xFF232D3F)
)

private val DaytraceLightColorScheme = lightColorScheme(
    primary = AiIndigoLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = VadEmeraldLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF134E4A),
    tertiary = VaultGoldLight,
    onTertiary = Color.White,
    tertiaryContainer = VaultGoldLightContainer,
    onTertiaryContainer = Color(0xFF78350F),
    error = RecordCrimsonLight,
    onError = Color.White,
    errorContainer = Color(0xFFFFEDD5),
    onErrorContainer = Color(0xFF9A3412),
    background = StudioPaperBg,
    onBackground = StudioInk,
    surface = StudioCard,
    onSurface = StudioInk,
    surfaceVariant = StudioPanel,
    onSurfaceVariant = StudioInkSecondary,
    outline = StudioOutline,
    outlineVariant = Color(0xFFE2E8F0)
)

@Composable
fun ShengXiaTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DaytraceDarkColorScheme else DaytraceLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        content = content
    )
}
