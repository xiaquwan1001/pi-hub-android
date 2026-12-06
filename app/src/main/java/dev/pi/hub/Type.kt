package dev.pi.hub

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * 字号缩放 Provider：只放大 fontScale（sp 文字），density 原样传 => dp 布局不变。
 * mode=follow（跟随系统）时 k=1，完全跟随系统字体缩放。
 */
@Composable
fun PiFontScaleProvider(mode: String, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    val k = when (mode) {
        "small" -> 0.88f
        "normal" -> 1f
        "large" -> 1.15f
        "xlarge" -> 1.3f
        "xxlarge" -> 1.45f
        else -> 1f
    }
    CompositionLocalProvider(
        LocalDensity provides Density(density = d.density, fontScale = d.fontScale * k)
    ) {
        content()
    }
}
