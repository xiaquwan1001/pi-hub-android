package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B-6（D11）：侧边栏会话多选纯函数（[Selection.kt]）的真值表与接线锚点。
 *
 * 钉住：全选范围 = 当前组（[selectAllTargets]）、无选中项时工具条隐藏（[selectionToolbarVisible]）、
 * 单击一行在多选态只做选中不打开（[sessionRowTap]）、取消最后一项回到空集并退出多选态
 * （[toggledSelection] + [sessionSelectionAfterToggle]）；以及 `Ui.kt` / `ViewModel.kt` 真的调用这些纯函数
 * （不在渲染层/状态机里再写一份条件）。
 */
class SelectionTest {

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
    fun `无选中项时工具条隐藏（取消最后一项 = 自动退出多选态）`() {
        assertFalse(selectionToolbarVisible(sessionSelection = true, selectedCount = 0))
        assertTrue(selectionToolbarVisible(sessionSelection = true, selectedCount = 1))
        assertTrue(selectionToolbarVisible(sessionSelection = true, selectedCount = 3))
        // 不在多选态：选中集合残留也不显示工具条
        assertFalse(selectionToolbarVisible(sessionSelection = false, selectedCount = 3))
        assertFalse(selectionToolbarVisible(sessionSelection = false, selectedCount = 0))
    }

    @Test
    fun `多选态单击一行只做选中（不打开会话、不抢折叠）`() {
        assertEquals(SessionRowTap.OPEN, sessionRowTap(sessionSelection = false))
        assertEquals(SessionRowTap.TOGGLE, sessionRowTap(sessionSelection = true))
    }

    @Test
    fun `全选范围 = 当前组（空白 id 丢掉、原序去重）`() {
        val targets = selectAllTargets(listOf("s-1", "s-2", "", "s-1", "  ", "s-3"))
        assertEquals(listOf("s-1", "s-2", "s-3"), targets.toList())
        assertEquals(emptySet<String>(), selectAllTargets(emptyList()))
        assertEquals(emptySet<String>(), selectAllTargets(listOf("", "   ")))
    }

    @Test
    fun `切换一项：选中 → 取消；取消最后一项回到空集并退出多选态`() {
        val one = toggledSelection("s-1", emptySet())
        assertEquals(setOf("s-1"), one)
        val two = toggledSelection("s-2", one)
        assertEquals(setOf("s-1", "s-2"), two)
        val back = toggledSelection("s-2", two)
        assertEquals(setOf("s-1"), back)
        val last = toggledSelection("s-1", back)
        assertEquals(emptySet<String>(), last)
        // 入参不被改动（纯函数）
        assertEquals(setOf("s-1"), one)

        // 取消最后一项 ⇒ 多选态随之退出（不残留 sessionSelection=true 且选中为空）
        assertTrue(sessionSelectionAfterToggle(currentlySelecting = true, remaining = one))
        assertTrue(sessionSelectionAfterToggle(currentlySelecting = true, remaining = back))
        assertFalse(sessionSelectionAfterToggle(currentlySelecting = true, remaining = last))
        // 未处于多选态时切换不会意外进入多选态
        assertFalse(sessionSelectionAfterToggle(currentlySelecting = false, remaining = one))
    }

    @Test
    fun `接线：Ui 工具条条件与 ViewModel 全选真的调用纯函数`() {
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        val vm = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()
        assertTrue(ui.contains("selectionToolbarVisible(st.sessionSelection, st.selectedSessionIds.size)"))
        assertTrue(ui.contains("sessionRowTap(st.sessionSelection) == SessionRowTap.TOGGLE"))
        assertTrue(vm.contains("val next = selectAllTargets(ids)"))
        assertTrue(vm.contains("sessionSelection = next.isNotEmpty(), selectedSessionIds = next"))
        assertTrue(vm.contains("val next = toggledSelection(id, s.selectedSessionIds)"))
        assertTrue(vm.contains("sessionSelection = sessionSelectionAfterToggle(s.sessionSelection, next)"))
    }
}
