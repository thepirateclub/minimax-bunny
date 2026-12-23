package ru.thepirate.bunny.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Светлая схема: белый фон, синий акцент, тёплый морковный третий цвет. */
private val LightColors = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8FF),
    onPrimaryContainer = Color(0xFF0B2559),
    secondaryContainer = Color(0xFFDCE8FF),
    onSecondaryContainer = Color(0xFF0B2559),
    tertiary = Color(0xFFD9681A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE3CC),
    onTertiaryContainer = Color(0xFF4A2100),
    error = Color(0xFFD64545),
    onError = Color.White,
    errorContainer = Color(0xFFFFE5E5),
    onErrorContainer = Color(0xFF6B1111),
    background = Color.White,
    onBackground = Color(0xFF101114),
    surface = Color.White,
    onSurface = Color(0xFF101114),
    surfaceVariant = Color(0xFFF4F5F7),
    onSurfaceVariant = Color(0xFF6B7280),
    outlineVariant = Color(0xFFE5E7EB),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFAFB),
    surfaceContainer = Color(0xFFF7F8FA),
    surfaceContainerHigh = Color(0xFFF1F3F6),
    surfaceContainerHighest = Color(0xFFECEEF2),
)

/** Тёмная схема: мягкий тёмный фон и тот же синий акцент. */
private val DarkColors = darkColorScheme(
    primary = Color(0xFF7AA9FF),
    onPrimary = Color(0xFF0A1B3D),
    primaryContainer = Color(0xFF1E3A6B),
    onPrimaryContainer = Color(0xFFD8E5FF),
    secondaryContainer = Color(0xFF1E3A6B),
    onSecondaryContainer = Color(0xFFD8E5FF),
    tertiary = Color(0xFFFFA45C),
    onTertiary = Color(0xFF3A1D00),
    tertiaryContainer = Color(0xFF5A3210),
    onTertiaryContainer = Color(0xFFFFDCC0),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF5C0F0F),
    errorContainer = Color(0xFF4A1A1A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF101216),
    onBackground = Color(0xFFF2F4F8),
    surface = Color(0xFF101216),
    onSurface = Color(0xFFF2F4F8),
    surfaceVariant = Color(0xFF1C2028),
    onSurfaceVariant = Color(0xFFA7AFBF),
    outlineVariant = Color(0xFF2C323D),
    surfaceContainerLowest = Color(0xFF0C0E12),
    surfaceContainerLow = Color(0xFF14171D),
    surfaceContainer = Color(0xFF181C23),
    surfaceContainerHigh = Color(0xFF1F242D),
    surfaceContainerHighest = Color(0xFF262C37),
)

/** Скругления для всех компонентов Material 3: единый мягкий стиль. */
private val BunnyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun BunnyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = BunnyShapes,
        content = content,
    )
}
