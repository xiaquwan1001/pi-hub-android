package dev.pi.hub

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A1-a：「从触点长出的悬浮菜单」的落位口径（`Ui.kt` 的 `TouchMenuPositionProvider`）。
 * 只测纯几何：右上/右下越界要 clamp 或上翻，正常位置就是触点本身。
 */
class ContextMenuPositionTest {

    private val window = IntSize(1080, 2340)
    private val menu = IntSize(600, 800)
    private val ignoreAnchor = IntRect(0, 0, 1, 1)

    private fun position(point: IntOffset, contentSize: IntSize = menu): IntOffset =
        TouchMenuPositionProvider(point).calculatePosition(
            anchorBounds = ignoreAnchor,
            windowSize = window,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = contentSize,
        )

    @Test
    fun `menus grows from the touch point when it fits`() {
        assertEquals(IntOffset(120, 500), position(IntOffset(120, 500)))
    }

    @Test
    fun `flips above the touch point when the bottom edge would be crossed`() {
        // y+height=2300+800>2340 ⇒ 上翻到 2300-800=1500
        assertEquals(IntOffset(120, 1500), position(IntOffset(120, 2300)))
    }

    @Test
    fun `clamps to the right and top edges`() {
        assertEquals(IntOffset(1080 - 600, 0), position(IntOffset(1000, -40)))
    }

    @Test
    fun `clamps when the menu is larger than the window`() {
        assertEquals(IntOffset(0, 0), position(IntOffset(500, 500), contentSize = IntSize(2000, 3000)))
    }
}
