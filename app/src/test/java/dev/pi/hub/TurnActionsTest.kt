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
        val chips = turnUsageChips(usage, durationMs = 20_000)
        assertEquals("⚡99%", chips.cacheHit)
        assertEquals("◫10.0k", chips.context)
        assertEquals("⇢100 tok/s", chips.speed)
        assertEquals("⚡99% · ◫10.0k · ⇢100 tok/s", chips.label)
    }

    @Test
    fun `没有 usage 或没有耗时就不显示对应标识`() {
        assertTrue(turnUsageChips(null, 5_000).isEmpty)
        val noDuration = turnUsageChips(UsageInfo(input = 10, output = 20, cacheRead = 90), null)
        assertNull(noDuration.speed)
        assertEquals("⚡90%", noDuration.cacheHit)
        // 分母为 0（老服务器给的用量全 0）⇒ 缓存命中与上下文都不显示，避免 "⚡0%" 的假数字
        val empty = turnUsageChips(UsageInfo(), 1_000)
        assertNull(empty.cacheHit)
        assertNull(empty.context)
        assertNull(empty.speed)
    }
}
