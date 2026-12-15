package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 展示项 key / 过程组组头文案的稳定性（mobile-r14 #2）。
 *
 * 用户口径：折叠 AI 过程后，每来一次新工具调用列表就重排/抖动。两个根因各一条断言：
 * ① 阅读锚点曾拿**展示项 key**：尾部那条「正在想」的回答单独成条（正数消息 key），下一次工具调用
 *    把它并进过程组后展示项 key 变成 `-首条消息 key` ⇒ 锚点找不到，列表跳一格。`resolveAnchorIndex`
 *    必须按**消息 key** 找回同一个组。
 * ② 组头文案口径（process-stats-dividers-r1）：统一计数 `过程 · 思考 N 轮、调用工具 M 次`，
 *    折叠/展开、运行中/定稿同一文案（旧「过程 · 已折叠」「运行 bash…」「思考中…」已废）。
 */
class DisplayKeyTest {

    private var key = 0L

    private fun msg(
        role: String,
        text: String = "",
        reasoning: String = "",
        toolName: String? = null,
        toolDone: Boolean = false,
        streaming: Boolean = false,
    ) = ChatMessage(
        key = ++key,
        role = role,
        text = text,
        reasoning = reasoning,
        toolName = toolName,
        toolDone = toolDone,
        streaming = streaming,
    )

    private fun processes(list: List<DisplayItem>) = list.filterIsInstance<DisplayItem.Process>().map { it.group }

    @Test
    fun `尾部回答并入过程组后锚点仍命中同一个组`() {
        val u = msg("user", "查一下")
        val tail = msg("assistant", "") // 正在想的尾部回答：此刻单独成条
        val before = buildDisplayItems(listOf(u, tail), streaming = true)
        val anchorKey = anchorKeyOf(before.last())
        assertEquals(tail.key, anchorKey)

        // 新一次工具调用来了：同一条消息被并进过程组，展示项 key 从正数变成负数
        val call = msg("tool", toolName = "bash")
        val after = buildDisplayItems(listOf(u, tail, call), streaming = true)
        assertEquals(2, after.size)
        val group = processes(after).single()
        assertEquals(processGroupKey(u.key, 0), group.key)
        assertTrue("展示项 key 变了才是这个用例的前提", after.last().key != anchorKey)
        // 旧口径在这里丢锚（列表跳一格），新口径按消息 key 回到同一个组
        assertEquals(1, resolveAnchorIndex(after, anchorKey))
        assertEquals(anchorKey, anchorKeyOf(after.last()))
    }

    @Test
    fun `组内任意一条消息都能解析到该组`() {
        val u = msg("user", "跑测试")
        val think = msg("assistant", "", reasoning = "先看目录")
        val call = msg("tool", toolName = "bash", toolDone = true)
        val items = buildDisplayItems(listOf(u, think, call), streaming = false)
        assertEquals(1, resolveAnchorIndex(items, think.key))
        assertEquals(1, resolveAnchorIndex(items, call.key))
    }

    @Test
    fun `旧口径的展示 key 仍能兜底解析`() {
        val u = msg("user", "跑测试")
        val call = msg("tool", toolName = "bash", toolDone = true)
        val items = buildDisplayItems(listOf(u, call), streaming = false)
        val groupKey = items.last().key
        assertTrue(groupKey < 0L) // 过程组 key 是负数命名空间
        assertEquals(1, resolveAnchorIndex(items, groupKey))
        assertEquals(1, resolveAnchorIndex(items, -groupKey))
    }

    @Test
    fun `解析不到时返回 -1（调用方认当前落点，不无限重试）`() {
        val items = buildDisplayItems(listOf(msg("user", "你好")), streaming = false)
        assertEquals(-1, resolveAnchorIndex(items, 999_999L))
    }

    @Test
    fun `锚点 key 取消息 key 而不是组 key`() {
        val u = msg("user", "查")
        val think = msg("assistant", "", reasoning = "想")
        val items = buildDisplayItems(listOf(u, think), streaming = false)
        val item = items.last()
        assertTrue(item is DisplayItem.Process)
        assertEquals(think.key, anchorKeyOf(item))
        assertTrue(anchorKeyOf(item) != item.key)
    }

    @Test
    fun `折叠与展开、运行中与定稿同一计数文案`() {
        val one = ProcessGroup(key = -2, messages = listOf(msg("tool")), toolCount = 1, reasoningCount = 0, active = false)
        val five = ProcessGroup(
            key = -2,
            messages = listOf(msg("tool")),
            toolCount = 5,
            reasoningCount = 3,
            active = true,
        )
        // active / userCollapsed 都不改文案，只有数字按组内块数走
        assertEquals("过程 · 思考 0 轮、调用工具 1 次", processHeaderLabel(one, userCollapsed = false))
        assertEquals("过程 · 思考 0 轮、调用工具 1 次", processHeaderLabel(one, userCollapsed = true))
        assertEquals("过程 · 思考 3 轮、调用工具 5 次", processHeaderLabel(five, userCollapsed = false))
        assertEquals("过程 · 思考 3 轮、调用工具 5 次", processHeaderLabel(five, userCollapsed = true))
        assertFalse(processHeaderLabel(one, userCollapsed = true).contains("已折叠"))
    }

    @Test
    fun `运行中组头只显示计数而不是工具名或思考中`() {
        val call = msg("tool", toolName = "bash", toolDone = false)
        val running = ProcessGroup(
            key = -call.key,
            messages = listOf(call),
            toolCount = 1,
            reasoningCount = 0,
            active = true,
        )
        assertEquals("过程 · 思考 0 轮、调用工具 1 次", processHeaderLabel(running, userCollapsed = false))
        assertEquals("过程 · 思考 0 轮、调用工具 1 次", processHeaderLabel(running, userCollapsed = true))
        assertEquals("过程 · 思考 0 轮、调用工具 1 次", processRunningLabel(running))
        assertFalse(processHeaderLabel(running, userCollapsed = false).contains("bash"))
        assertFalse(processHeaderLabel(running, userCollapsed = false).contains("思考中"))
    }
}
