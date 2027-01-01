package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

data class MarsedSemanticColors(
    val support: Color,
    val supportContainer: Color,
    val onSupportContainer: Color,
    val neutral: Color,
    val neutralContainer: Color,
    val dissent: Color,
    val dissentContainer: Color,
    val onDissentContainer: Color,
    val amber: Color,
    val amberContainer: Color,
    val onAmberContainer: Color,
    val heroBackdrop: Color,
    val heroOverlay: Color,
)

private val LightSemanticColors = MarsedSemanticColors(
    support = SupportEmerald,
    supportContainer = SupportEmeraldContainer,
    onSupportContainer = SupportEmeraldOnContainer,
    neutral = NeutralSlate,
    neutralContainer = NeutralSlateContainer,
    dissent = DissentCrimson,
    dissentContainer = DissentCrimsonContainer,
    onDissentContainer = DissentCrimsonOnContainer,
    amber = EvidenceAmber,
    amberContainer = EvidenceAmberContainer,
    onAmberContainer = EvidenceAmberOnContainer,
    heroBackdrop = HeroNavyDeep,
    heroOverlay = HeroNavyOverlay,
)

private val DarkSemanticColors = MarsedSemanticColors(
    support = MidnightEmerald,
    supportContainer = MidnightEmeraldContainer,
    onSupportContainer = Color(0xFFD1FAE5),
    neutral = MidnightInkSecondary,
    neutralContainer = MidnightSurfaceVariant,
    dissent = MidnightCrimson,
    dissentContainer = MidnightCrimsonContainer,
    onDissentContainer = MidnightCrimsonOnContainer,
    amber = MidnightAmber,
    amberContainer = MidnightAmberContainer,
    onAmberContainer = MidnightAmberOnContainer,
    heroBackdrop = HeroNavyDeep,
    heroOverlay = Color(0xD90A121C),
)

val LocalMarsedColors = staticCompositionLocalOf { LightSemanticColors }

private val MarsedLightColorScheme = lightColorScheme(
    primary = ObservatoryNavy,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E4F0),
    onPrimaryContainer = ObservatoryNavy,
    secondary = SignalTeal,
    onSecondary = Color.White,
    secondaryContainer = SignalTealLight,
    onSecondaryContainer = SignalTealDark,
    tertiary = EvidenceAmber,
    onTertiary = Color.White,
    tertiaryContainer = EvidenceAmberContainer,
    onTertiaryContainer = EvidenceAmberOnContainer,
    error = DissentCrimson,
    onError = Color.White,
    errorContainer = DissentCrimsonContainer,
    onErrorContainer = DissentCrimsonOnContainer,
    background = PaperBackground,
    onBackground = InkPrimary,
    surface = PaperSurface,
    onSurface = InkPrimary,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = PaperSurfaceSubtle,
    surfaceContainer = PaperSurfaceVariant,
    surfaceContainerHigh = Color(0xFFE0DDD1),
    surfaceContainerHighest = Color(0xFFD8D4C7),
    outline = PaperOutline,
    outlineVariant = PaperOutlineVariant,
)

private val MarsedDarkColorScheme = darkColorScheme(
    primary = LuminousTeal,
    onPrimary = Color(0xFF042622),
    primaryContainer = LuminousTealContainer,
    onPrimaryContainer = LuminousTealOnContainer,
    secondary = SkySignal,
    onSecondary = Color(0xFF05243A),
    secondaryContainer = SkySignalContainer,
    onSecondaryContainer = SkySignalOnContainer,
    tertiary = MidnightAmber,
    onTertiary = Color(0xFF2B1902),
    tertiaryContainer = MidnightAmberContainer,
    onTertiaryContainer = MidnightAmberOnContainer,
    error = MidnightCrimson,
    onError = Color(0xFF3A0A0A),
    errorContainer = MidnightCrimsonContainer,
    onErrorContainer = MidnightCrimsonOnContainer,
    background = MidnightBackground,
    onBackground = MidnightInkPrimary,
    surface = MidnightSurface,
    onSurface = MidnightInkPrimary,
    surfaceVariant = MidnightSurfaceVariant,
    onSurfaceVariant = MidnightInkSecondary,
    surfaceContainerLowest = Color(0xFF070D14),
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightSurfaceHigh,
    surfaceContainerHigh = MidnightSurfaceVariant,
    surfaceContainerHighest = Color(0xFF263B54),
    outline = MidnightOutline,
    outlineVariant = MidnightOutlineVariant,
)

val MarsedShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MarsedTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) MarsedDarkColorScheme else MarsedLightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalMarsedColors provides semanticColors,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MarsedTypography,
            shapes = MarsedShapes,
            content = content,
        )
    }
}
