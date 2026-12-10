package dev.pi.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * chat-scroll-r2 B1：过程组展开/自动展开判据（折叠意图按轮记，同轮新组继承）。
 * 纯函数见 `ProcessExpand.kt`。
 */
class ProcessExpandTest {

    // ① 用户手动折叠后，active=true 也不展开（默认路径被折叠意图压住）。
    @Test
    fun `用户折叠后即使运行中（active=true）也保持折叠`() {
        assertFalse(resolveGroupExpanded(override = null, turnCollapsed = true, active = true))
        assertFalse(shouldAutoExpand(turnCollapsed = true, alreadyAutoExpanded = false, active = true))
        // 用户点出来的折叠覆盖态（override=false）同样压住 active。
        assertFalse(resolveGroupExpanded(override = false, turnCollapsed = false, active = true))
    }

    // ② 同一轮换了新组 key：折叠意图按轮走，所以新组仍然折叠、也不再自动展开。
    @Test
    fun `同轮新组 key 仍继承折叠、不自动展开`() {
        // 旧组（用户点过折叠）与新组（组 key 变了）读的是同一个 turnCollapsed。
        val oldGroup = resolveGroupExpanded(override = false, turnCollapsed = true, active = true)
        val newGroupKey = resolveGroupExpanded(override = null, turnCollapsed = true, active = true)
        assertFalse(oldGroup)
        assertFalse(newGroupKey)
        assertFalse(shouldAutoExpand(turnCollapsed = true, alreadyAutoExpanded = false, active = true))
    }

    // ③ 用户从没表态：运行中自动展开，且每轮只给一次。
    @Test
    fun `用户未表态时运行中自动展开，每轮仅一次`() {
        assertTrue(shouldAutoExpand(turnCollapsed = false, alreadyAutoExpanded = false, active = true))
        // 第二次（新组 key 但同轮已自动展开过一次）不再给。
        assertFalse(shouldAutoExpand(turnCollapsed = false, alreadyAutoExpanded = true, active = true))
        // 不在运行中就不自动展开。
        assertFalse(shouldAutoExpand(turnCollapsed = false, alreadyAutoExpanded = false, active = false))
    }

    // ④ 用户手动展开（override=true）不被折叠意图/自动逻辑覆盖成折叠。
    @Test
    fun `手动展开 override=true 压过折叠意图`() {
        assertTrue(resolveGroupExpanded(override = true, turnCollapsed = true, active = false))
        assertTrue(resolveGroupExpanded(override = true, turnCollapsed = false, active = false))
    }

    // ⑤ 流式结束后默认折叠；有覆盖态（用户点过 / 已自动展开过一次）则保持展开。
    @Test
    fun `流式结束后默认折叠、有覆盖态则保持展开`() {
        assertFalse(resolveGroupExpanded(override = null, turnCollapsed = false, active = false))
        assertTrue(resolveGroupExpanded(override = true, turnCollapsed = false, active = false))
        // 同一轮换了新组 key 且用户折叠过：结束后仍是折叠。
        assertFalse(resolveGroupExpanded(override = null, turnCollapsed = true, active = false))
    }
}
