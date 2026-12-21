package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-19 / B-20（U10=A / R-6）：工作区组头菜单项表 + 行长按 400ms 触发契约。
 *
 * 夹具真源：`.pi/plans/cross-platform/fixtures/intents/pending/workspace-menu.json`
 * （`workspace-menu-full` / `-pinned` / `-grouped` / `-order`）与 `pending/row-menu-trigger.json`
 * （`row-menu-trigger-399` / `-400` / `row-menu-same-target`）；
 * 坏样本：`pending/bad-samples.json#bad-workspace-menu-missing-copy-path`、`#bad-row-menu-trigger-uses-gt`。
 */
class WorkspaceMenuTest {

    private fun menu(vararg ids: Pair<String, String>): List<WorkspaceMenuAction> =
        ids.map { WorkspaceMenuAction(it.first, it.second) }

    private val fullMenu = menu(
        "export" to "menu",
        "share" to "menu",
        "copy-path" to "menu",
        "move" to "menu",
        "pin" to "menu",
        "mark-inactive" to "menu",
        "hide" to "menu",
        "delete" to "menu",
        "fold" to "header",
    )

    @Test
    fun `workspace-menu-full：未固定未不活跃未自定义的完整菜单`() {
        assertEquals(fullMenu, workspaceMenuActions(path = "/s"))
    }

    @Test
    fun `workspace-menu-order：顺序固定且 fold 标 slot=header`() {
        assertEquals(fullMenu, workspaceMenuActions(path = "/s", pinned = false, inactive = false, custom = false, grouped = false))
        assertEquals("header", fullMenu.last().slot)
        assertEquals("fold", fullMenu.last().id)
    }

    @Test
    fun `workspace-menu-pinned：固定与不活跃与自定义各自切到反向项与 remove`() {
        assertEquals(
            menu(
                "export" to "menu",
                "share" to "menu",
                "copy-path" to "menu",
                "move" to "menu",
                "unpin" to "menu",
                "unmark-inactive" to "menu",
                "remove" to "menu",
                "delete" to "menu",
                "fold" to "header",
            ),
            workspaceMenuActions(path = "/s", pinned = true, inactive = true, custom = true, grouped = true),
        )
    }

    @Test
    fun `workspace-menu-grouped：空 path（未分类）只留组头折叠项`() {
        assertEquals(menu("fold" to "header"), workspaceMenuActions(path = "", grouped = true))
    }

    @Test
    fun `坏样本 bad-workspace-menu-missing-copy-path：缺 copy-path 或 share 必须红`() {
        val actual = workspaceMenuActions("/s").map { it.id }
        assertTrue("copy-path 必须在", "copy-path" in actual)
        assertTrue("share 必须在", "share" in actual)
        assertFalse(actual == listOf("export", "share", "move", "pin", "mark-inactive", "hide", "delete", "fold"))
    }

    @Test
    fun `坏样本：fold 不带 slot=header 必须红`() {
        assertTrue(workspaceMenuActions("/s").filter { it.id == "fold" }.all { it.slot == "header" })
        assertTrue("空 path 的 fold 也带 header 槽位", workspaceMenuActions("") == menu("fold" to "header"))
    }

    /* ---------- B-20 行长按触发 ---------- */

    @Test
    fun `row-menu-trigger-399：399ms 不触发`() {
        assertFalse(rowMenuTrigger(399, 400))
    }

    @Test
    fun `row-menu-trigger-400：400ms 触发（边界相等算触发）`() {
        assertTrue(rowMenuTrigger(400, 400))
    }

    @Test
    fun `row-menu-same-target：阈值缺省即 400ms 常量（与 X1 同源）`() {
        assertEquals(400L, ROW_MENU_LONG_PRESS_MS)
        assertTrue(rowMenuTrigger(450))
        assertFalse(rowMenuTrigger(399))
    }

    @Test
    fun `坏样本 bad-row-menu-trigger-uses-gt：把大于等于写成大于必须红`() {
        // 阴控：恰好 400ms 必须触发；阈值写 300 也会让 399 误触发
        assertTrue(rowMenuTrigger(400, 400))
        assertFalse(rowMenuTrigger(399, 400))
    }

    @Test
    fun `坏值不误触（负数时长与非正阈值）`() {
        assertFalse(rowMenuTrigger(-1, 400))
        assertFalse(rowMenuTrigger(500, 0))
    }
}
