package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B-7（D10）：上下文菜单落点纯几何（[MenuPlacement.kt#touchMenuPlacement]）的真值表与接线锚点。
 *
 * 口径与 web `model-view.js#menuPlacement` 同源（正常就贴着触点/锚点，越界就上翻或夹边，绝不溢出），
 * 数值与 `ContextMenuPositionTest` 的既有断言逐值一致（纯重构：输出不变）。
 */
class MenuPlacementTest {

    private val windowWidth = 1080
    private val windowHeight = 2340
    private val menuWidth = 600
    private val menuHeight = 800

    private fun place(x: Int, y: Int, mw: Int = menuWidth, mh: Int = menuHeight): MenuPlacement =
        touchMenuPlacement(
            pointX = x,
            pointY = y,
            windowWidth = windowWidth,
            windowHeight = windowHeight,
            menuWidth = mw,
            menuHeight = mh,
        )

    @Test
    fun `放得下就贴着触点长出`() {
        assertEquals(MenuPlacement(120, 500), place(120, 500))
        assertEquals(MenuPlacement(0, 0), place(0, 0))
    }

    @Test
    fun `下方放不下就上翻到触点上方`() {
        // y+height=2300+800>2340 ⇒ 上翻到 2300-800=1500
        assertEquals(MenuPlacement(120, 1500), place(120, 2300))
    }

    @Test
    fun `左右与上下越界夹在窗口内`() {
        assertEquals(MenuPlacement(windowWidth - menuWidth, 0), place(1000, -40))
        assertEquals(MenuPlacement(0, 0), place(-50, -50))
        // 底边越界且上翻后仍越上边 ⇒ 夹到 0（不返回负坐标）
        assertEquals(MenuPlacement(0, 0), place(0, 1200, mh = 2000))
    }

    @Test
    fun `菜单比窗口还大时贴左上角（永不溢出）`() {
        assertEquals(MenuPlacement(0, 0), place(500, 500, mw = 2000, mh = 3000))
    }

    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (candidate in listOf(rel, rel.removePrefix("app/"))) {
                val f = File(d, candidate)
                if (f.isFile) return f
            }
            dir = d.parentFile
        }
        error("找不到 $rel（工作目录=${File("").absolutePath}）")
    }

    @Test
    fun `接线：Ui 的 TouchMenuPositionProvider 只做类型转换并调用纯函数`() {
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        assertTrue(ui.contains("class TouchMenuPositionProvider("))
        assertTrue(ui.contains("val placed = touchMenuPlacement("))
        assertTrue(ui.contains("return IntOffset(placed.x, placed.y)"))
    }
}
