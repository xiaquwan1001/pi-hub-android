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

// 深色 token 以网页 `web/style.css` 的 `:root` 为基准（r9 §1 P1-3）：两端同一产品换端不应像两个 app。
// bg #0f1115 / bg-soft #151922 / bg-raise #1b2130 / line #262d3b / accent #5aa9ff / fg-dim #97a0b3。
private val Dark = PiColors(
    primary = Color(0xFF5AA9FF),
    background = Color(0xFF0F1115),
    surface = Color(0xFF151922),
    surfaceVariant = Color(0xFF1B2130),
    onBackground = Color(0xFFE6E9EF),
    secondary = Color(0xFF97A0B3),
    outline = Color(0xFF262D3B),
    userBubble = Color(0xFF1C2A44),
    userText = Color(0xFFE6E9EF),
    codeBg = Color(0xFF1B2130),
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
