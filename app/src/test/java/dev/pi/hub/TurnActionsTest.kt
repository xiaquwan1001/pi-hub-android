package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** mobile-r12 F1：回答末尾快捷操作行的落点与「符号 + 数字」用量标识（纯函数，不碰 UI）。 */
class TurnActionsTest {

    private fun user(key: Long, text: String = "问", entryId: String? = "e-$key") =
        ChatMessage(key = key, role = "user", text = text, entryId = entryId)

    private fun reply(key: Long, text: String = "答", usage: UsageInfo? = null, ms: Long? = null) =
        ChatMessage(key = key, role = "assistant", text = text, usage = usage, durationMs = ms)

    @Test
    fun `每轮只有最后一条有正文的回答挂操作行`() {
        val msgs = listOf(
            user(1), reply(2, "第一段"), reply(3, ""), reply(4, "第二段"),
            user(5), reply(6, "回答二"),
        )
        val tails = turnTails(msgs, streaming = false)
        assertEquals(setOf(4L, 6L), tails.keys)
        assertEquals(1L, tails.getValue(4L).userMsg?.key)
        assertEquals(5L, tails.getValue(6L).userMsg?.key)
    }

    @Test
    fun `操作行带回滚编辑的目标 user 消息`() {
        val msgs = listOf(user(1, "改我", "e-1"), reply(2))
        val tail = turnTails(msgs, streaming = false).getValue(2L)
        assertEquals(1L, tail.userMsg?.key)
        assertEquals("e-1", tail.rollbackEntryId)
    }

    @Test
    fun `user 消息没有 entryId 时回滚编辑没有落点`() {
        val msgs = listOf(user(1, "老会话", null), reply(2))
        assertNull(turnTails(msgs, streaming = false).getValue(2L).rollbackEntryId)
    }

    @Test
    fun `正在流式的尾部回答不挂操作行`() {
        val live = listOf(user(1), reply(2, "写一半"), reply(3, "已落定"), reply(4, "正在写", ms = 10))
        // 流式中：整轮宿主就是尾部那条（同一轮只有一条挂点），它还没落定 ⇒ 这一轮不挂。
        assertTrue(turnTails(live, streaming = true).isEmpty())
        // 落定后：尾部那条成为宿主（每轮只有最后一个回答挂点，中间分段不重复挂）。
        assertEquals(setOf(4L), turnTails(live, streaming = false).keys)
    }

    @Test
    fun `没有正文的回答不当宿主（纯思考块）`() {
        val msgs = listOf(user(1), reply(2, "  "))
        assertTrue(turnTails(msgs, streaming = false).isEmpty())
    }

    @Test
    fun `用量标识取本轮缓存命中、上下文长度与平均速度`() {
        val usage = UsageInfo(input = 100, output = 2000, cacheRead = 9900, cacheWrite = 0, totalTokens = 12000)
        val chips = turnUsageChips(usage, durationMs = 20_000, contextWindow = 200_000)
        // mobile-r14 #7：与网页同口径 —— 1 位小数、无图标、窗口已知给 prompt/window
        assertEquals("缓存命中 99.0%", chips.cacheHit)
        assertEquals("本轮上下文 10.0k/200.0k", chips.context)
        assertEquals("速率 100.0 tok/s", chips.speed)
        assertEquals("缓存命中 99.0% · 本轮上下文 10.0k/200.0k · 速率 100.0 tok/s", chips.label)
    }

    @Test
    fun `缓存命中不再取整到 100%（坏样本：9900 读 + 100 输入）`() {
        // 旧口径 `%.0f%%` 会把 99.0% 显示成 99%，把 99.6% 显示成 100% —— 用户口径要求 1 位小数
        val chips = turnUsageChips(
            UsageInfo(input = 100, output = 50, cacheRead = 9900),
            durationMs = 1_000,
            contextWindow = 0,
        )
        assertEquals("缓存命中 99.0%", chips.cacheHit)
        val near = turnUsageChips(UsageInfo(input = 4, output = 50, cacheRead = 996), durationMs = 1_000)
        assertEquals("缓存命中 99.6%", near.cacheHit)
    }

    @Test
    fun `窗口未知时本轮上下文只给已用值`() {
        val chips = turnUsageChips(UsageInfo(input = 100, output = 10, cacheRead = 900), 2_000, 0)
        assertEquals("本轮上下文 1000", chips.context)
    }

    @Test
    fun `没有 usage 或没有耗时就不显示对应标识`() {
        assertTrue(turnUsageChips(null, 5_000).isEmpty)
        val noDuration = turnUsageChips(UsageInfo(input = 10, output = 20, cacheRead = 90), null)
        assertNull(noDuration.speed)
        assertEquals("缓存命中 90.0%", noDuration.cacheHit)
        assertEquals("本轮上下文 100", noDuration.context)
        // 分母为 0（老服务器给的用量全 0）⇒ 缓存命中与上下文都不显示，避免 "缓存命中 0.0%" 的假数字
        val empty = turnUsageChips(UsageInfo(), 1_000, 200_000)
        assertNull(empty.cacheHit)
        assertNull(empty.context)
        assertNull(empty.speed)
        assertTrue(empty.isEmpty)
    }

    @Test
    fun `输出为 0 时不给速率（避免 0 tok 每秒的假数字）`() {
        val chips = turnUsageChips(UsageInfo(input = 100, cacheRead = 900, output = 0), 5_000, 8_000)
        assertNull(chips.speed)
        assertEquals("缓存命中 90.0% · 本轮上下文 1000/8000", chips.label)
    }
}
