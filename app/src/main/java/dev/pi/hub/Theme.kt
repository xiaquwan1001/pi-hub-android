package dev.pi.hub

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class PiColors(
    val primary: Color,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onBackground: Color,
    val secondary: Color,
    val outline: Color,
    val userBubble: Color,
    val userText: Color,
    val codeBg: Color,
    val danger: Color,
    val warn: Color,
    val success: Color,
)

private val Light = PiColors(
    primary = Color(0xFF4D6BFE),
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF4F5F7),
    onBackground = Color(0xFF141414),
    secondary = Color(0xFF6B7280),
    outline = Color(0xFFE4E6EB),
    userBubble = Color(0xFFEAF0FF),
    userText = Color(0xFF141414),
    codeBg = Color(0xFFF6F7F9),
    danger = Color(0xFFD93025),
    warn = Color(0xFFB45309),
    success = Color(0xFF16A34A),
)

private val Dark = PiColors(
    primary = Color(0xFF7C93FF),
    background = Color(0xFF191919),
    surface = Color(0xFF1F1F1F),
    surfaceVariant = Color(0xFF2A2A2A),
    onBackground = Color(0xFFEDEDED),
    secondary = Color(0xFF9CA3AF),
    outline = Color(0xFF333333),
    userBubble = Color(0xFF2B3555),
    userText = Color(0xFFEDEDED),
    codeBg = Color(0xFF242424),
    danger = Color(0xFFFF6B6B),
    warn = Color(0xFFFBBF24),
    success = Color(0xFF4ADE80),
)

val LocalPiColors = staticCompositionLocalOf { Light }

@Composable
fun PiTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (dark) Dark else Light
    CompositionLocalProvider(LocalPiColors provides c) {
        MaterialTheme(
            colorScheme = if (dark) darkColorScheme(
                primary = c.primary,
                background = c.background,
                surface = c.surface,
                onBackground = c.onBackground,
                onSurface = c.onBackground,
            ) else lightColorScheme(
                primary = c.primary,
                background = c.background,
                surface = c.surface,
                onBackground = c.onBackground,
                onSurface = c.onBackground,
            ),
            typography = Typography(),
            content = content,
        )
    }
}
