package io.github.nikonytal.chegoume.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Paleta VigoBus: azul marino de la barra, azul de las líneas, verde "lo más rápido" y ámbar de espera.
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

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    // Sin colores del fondo de pantalla (Android 12+): la app usa siempre su propia paleta.
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Typography,
        content = content
    )
}
