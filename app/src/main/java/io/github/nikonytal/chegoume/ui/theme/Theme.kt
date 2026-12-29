package io.github.nikonytal.chegoume.ui.theme

import io.github.nikonytal.chegoume.lettering
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import io.github.nikonytal.chegoume.Design
import io.github.nikonytal.chegoume.LocalNight
import io.github.nikonytal.chegoume.STAMP
import io.github.nikonytal.chegoume.TEAL
import io.github.nikonytal.chegoume.TEAL_DEEP
import io.github.nikonytal.chegoume.TEAL_NIGHT
import io.github.nikonytal.chegoume.design

private val Navy = Color(0xFF0F1830)
private val NavyDeep = Color(0xFF0A1122)
private val NavyCard = Color(0xFF1B2644)
private val NavyCardHigh = Color(0xFF223052)
private val Blue = Color(0xFF2F6FE0)
private val BlueLight = Color(0xFF7FA8FF)
private val Green = Color(0xFF3FB273)
private val Amber = Color(0xFFE0A33A)
private val Muted = Color(0xFF9AA6C4)

private val DarkColorScheme = darkColorScheme(
    primary = BlueLight,
    onPrimary = NavyDeep,
    primaryContainer = Blue,
    onPrimaryContainer = Color.White,
    secondary = Green,
    onSecondary = NavyDeep,
    secondaryContainer = Color(0xFF1F6F43),
    onSecondaryContainer = Color(0xFFD7F5E3),
    tertiary = Amber,
    onTertiary = NavyDeep,
    background = NavyDeep,
    onBackground = Color(0xFFF2F5FB),
    surface = NavyDeep,
    onSurface = Color(0xFFF2F5FB),
    surfaceVariant = NavyCard,
    onSurfaceVariant = Muted,
    surfaceContainerLowest = NavyDeep,
    surfaceContainerLow = Navy,
    surfaceContainer = Navy,
    surfaceContainerHigh = NavyCard,
    surfaceContainerHighest = NavyCard,
    surfaceBright = NavyCardHigh,
    surfaceDim = NavyDeep,
    outline = Color(0xFF3A4766),
    outlineVariant = Color(0xFF26324F),
    inverseSurface = Color(0xFFE6EBF5),
    inverseOnSurface = Navy,
    error = Color(0xFFFF8A80),
)

private val LightColorScheme = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7FC),
    onPrimaryContainer = Color(0xFF0C2E6E),
    secondary = Color(0xFF1F8A50),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD7F5E3),
    onSecondaryContainer = Color(0xFF0E4A2A),
    tertiary = Color(0xFFB7791F),
    onTertiary = Color.White,
    background = Color(0xFFF5F7FB),
    onBackground = Color(0xFF111A2E),
    surface = Color(0xFFF5F7FB),
    onSurface = Color(0xFF111A2E),
    surfaceVariant = Color(0xFFE8EDF6),
    onSurfaceVariant = Color(0xFF55617D),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF0F3F9),
    surfaceContainerHigh = Color(0xFFE9EEF7),
    surfaceContainerHighest = Color(0xFFE6EBF5),
    outline = Color(0xFFB5BFD3),
    outlineVariant = Color(0xFFD9DFEB),
)

private fun billeteColors(night: Boolean) = DarkColorScheme.copy(
    primary = Color(0xFF8FD3F5), onPrimary = TEAL_DEEP, primaryContainer = Color(0xFF12707D),
    background = if (night) TEAL_NIGHT else TEAL, surface = if (night) TEAL_NIGHT else TEAL,
    onBackground = Color.White, onSurface = Color.White, onSurfaceVariant = Color(0xFFCFE5E6),
    surfaceVariant = if (night) Color(0xFF0D3F47) else TEAL_DEEP, surfaceContainer = TEAL_DEEP, surfaceContainerHigh = TEAL_DEEP, surfaceContainerHighest = TEAL_DEEP, surfaceContainerLow = TEAL_DEEP,
    tertiary = STAMP, error = Color(0xFFFFC2B8), outline = Color(0xFF6FA3AB), outlineVariant = Color(0xFF3C7C86),
)

private fun riaColors(night: Boolean) = if (night) DarkColorScheme.copy(
    primary = Color(0xFF7CC7E0), background = Color(0xFF0F2736), surface = Color(0xFF0F2736),
    surfaceVariant = Color(0xFF1F4350), onSurfaceVariant = Color(0xFFB9CFD3), surfaceContainerHighest = Color(0xFF17353F), surfaceContainerHigh = Color(0xFF17353F), surfaceContainer = Color(0xFF17353F),
) else LightColorScheme.copy(
    primary = Color(0xFF186E8D), background = Color(0xFFCBE6EF), surface = Color(0xFFCBE6EF), onBackground = Color(0xFF16323B), onSurface = Color(0xFF16323B),
    surfaceVariant = Color(0xFFE6EFEA), onSurfaceVariant = Color(0xFF45616A), surfaceContainerHighest = Color(0xFFE6EFEA), tertiary = Color(0xFF7A5200),
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = when (design) {
            Design.Classic -> if (darkTheme) DarkColorScheme else LightColorScheme
            Design.Billete -> remember(darkTheme) { billeteColors(darkTheme) }
            Design.Ria -> remember(darkTheme) { riaColors(darkTheme) }
        },
        typography = remember(lettering) { appTypography() },
    ) { CompositionLocalProvider(LocalNight provides darkTheme, content = content) }
}
