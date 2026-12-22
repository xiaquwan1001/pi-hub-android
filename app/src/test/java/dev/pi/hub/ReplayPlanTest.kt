package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首连 SSE 回放筛选（[planReplayFrames]）与解析器回放交付口的正控/阴控单测。
 *
 * 背景：`/history` 快照与 SSE 订阅之间存在时间差，正在流式那一轮的收尾正文/思考/工具只存在于
 * 首连回放帧里；旧实现整段丢弃 ⇒ 点进会话看不到新一轮内容，退出重进才出现。
 */
class ReplayPlanTest {

    private fun user(key: Long, text: String) = ChatMessage(key, "user", text)

    private fun assistant(
        key: Long,
        text: String = "",
        reasoning: String = "",
        turn: Int? = null,
        msg: Int? = null,
        entryId: String? = null,
        streaming: Boolean = false,
    ) = ChatMessage(
        key = key,
        role = "assistant",
        text = text,
        reasoning = reasoning,
        turnIndex = turn,
        messageIndex = msg,
        entryId = entryId,
        streaming = streaming,
    )

    private fun tool(key: Long, id: String, text: String = "", done: Boolean = false) =
        ChatMessage(key, "tool", text, toolId = id, toolName = "bash", toolDone = done)

    private fun event(
        type: String,
        text: String = "",
        delta: String = "",
        thinking: String = "",
        turn: Int? = null,
        msg: Int? = null,
        entryId: String? = null,
    ) = ReplayEvent(type, text, delta, thinking, turn, msg, entryId)

    /** 用 [planLiveFrame] 把筛选后的 assistant 帧按序落进 [messages]（模拟真实落地，验证不重复）。 */
    private fun applyAssistantFrames(messages: List<ChatMessage>, frames: List<ReplayEvent>): List<ChatMessage> {
        var next = 100L
        var out = messages
        for (f in frames) {
            val type = liveFrameTypeOf(f.type) ?: continue
            val frame = LiveFrame(
                type = type,
                turnIndex = f.turnIndex,
                messageIndex = f.messageIndex,
                entryId = f.entryId,
                text = f.text,
                delta = f.delta,
                thinking = f.thinking,
                streaming = type != LiveFrameType.AssistantMessage,
            )
            out = planLiveFrame(out, frame, nextKey = { next++ }).messages
        }
        return out
    }

    @Test
    fun `快照漏掉的收尾正文与工具由回放补上（正控）`() {
        val history = listOf(user(1, "问"), assistant(2, "旧答", turn = 0, msg = 1))
        val frames = listOf(
            event(ProtocolConst.EVENT_ASSISTANT_START, turn = 0, msg = 2),
            event(ProtocolConst.EVENT_TOOL_START, turn = 0, msg = 2),
            event(ProtocolConst.EVENT_TOOL_END, turn = 0, msg = 2),
            event(ProtocolConst.EVENT_ASSISTANT_START, turn = 0, msg = 3),
            event(ProtocolConst.EVENT_TEXT_DELTA, delta = "最终", turn = 0, msg = 3),
            event(ProtocolConst.EVENT_ASSISTANT_MESSAGE, text = "最终正文", turn = 0, msg = 3),
            event(ProtocolConst.EVENT_STATUS, text = "running"),
            event(ProtocolConst.EVENT_SETTLED),
        )
        val keep = planReplayFrames(history, frames)
        val keptTypes = keep.map { frames[it].type }
        assertTrue("收尾正文帧必须保留", ProtocolConst.EVENT_ASSISTANT_MESSAGE in keptTypes)
        assertTrue("工具帧必须保留", ProtocolConst.EVENT_TOOL_START in keptTypes && ProtocolConst.EVENT_TOOL_END in keptTypes)
        assertTrue("settled 要保留以收口 streaming", ProtocolConst.EVENT_SETTLED in keptTypes)
        assertFalse("status 由边界后权威快照接管", ProtocolConst.EVENT_STATUS in keptTypes)

        // 模拟落地：全新身份的消息被追加出来；坏实现（整段丢弃 ⇒ keep 为空）会缺这条收尾正文。
        val applied = applyAssistantFrames(history, keep.map { frames[it] })
        assertTrue("最终正文必须出现", applied.any { it.role == "assistant" && it.text == "最终正文" })
        val naiveDrop = applyAssistantFrames(history, emptyList())
        assertFalse("阴控：整段丢弃回放时收尾正文缺失（证明该用例能抓住旧实现）",
            naiveDrop.any { it.role == "assistant" && it.text == "最终正文" })
    }

    @Test
    fun `历史已有的 assistant 增量不重复追加，只保留覆盖帧（阴控）`() {
        val history = listOf(user(1, "问"), assistant(2, "已完成", "已经想清楚", turn = 0, msg = 1))
        val frames = listOf(
            event(ProtocolConst.EVENT_ASSISTANT_START, turn = 0, msg = 1),
            event(ProtocolConst.EVENT_THINKING_DELTA, delta = "已经想清楚", turn = 0, msg = 1),
            event(ProtocolConst.EVENT_TEXT_DELTA, delta = "已完成", turn = 0, msg = 1),
            event(ProtocolConst.EVENT_THINKING_END, text = "已经想清楚", turn = 0, msg = 1),
            event(ProtocolConst.EVENT_TEXT_END, text = "已完成", turn = 0, msg = 1),
            event(ProtocolConst.EVENT_ASSISTANT_MESSAGE, text = "已完成", thinking = "已经想清楚", turn = 0, msg = 1),
        )
        val keep = planReplayFrames(history, frames)
        assertEquals("命中历史时只留最后一条覆盖帧", listOf(frames.lastIndex), keep)
        val applied = applyAssistantFrames(history, keep.map { frames[it] })
        assertEquals("消息条数不增（不重复建条）", history.size, applied.size)
        assertEquals("正文不被 delta 追加成两遍", "已完成", applied.last().text)
        assertEquals("思考不被 delta 追加成两遍", "已经想清楚", applied.last().reasoning)

        // 坏样本：不筛选（把 start/delta 照单落地）⇒ 增量追加把历史正文/思考拼成两遍（阴控必红）。
        val naive = applyAssistantFrames(history, frames.take(3))
        assertEquals("阴控：坏实现会把正文拼成两遍", "已完成已完成", naive.last().text)
        assertEquals("阴控：坏实现会把思考拼成两遍", "已经想清楚已经想清楚", naive.last().reasoning)
    }

    @Test
    fun `身份漂移但签名相同的已完成回放整组跳过（阴控）`() {
        val history = listOf(assistant(2, "同一段汇报", "同一段思考", turn = 2, msg = 1))
        val frames = listOf(
            event(ProtocolConst.EVENT_ASSISTANT_START, turn = 9, msg = 9),
            event(ProtocolConst.EVENT_TEXT_DELTA, delta = "同一段汇报", turn = 9, msg = 9),
            event(ProtocolConst.EVENT_ASSISTANT_MESSAGE, text = "同一段汇报", thinking = "同一段思考", turn = 9, msg = 9),
        )
        assertTrue("历史已有同签名已完成消息 ⇒ 整组丢弃", planReplayFrames(history, frames).isEmpty())
    }

    @Test
    fun `user_message 按正文出现次数去重，新消息保留`() {
        val history = listOf(user(1, "hi"), user(2, "hi"))
        val frames = listOf(
            event(ProtocolConst.EVENT_USER_MESSAGE, text = "hi"),
            event(ProtocolConst.EVENT_USER_MESSAGE, text = "hi"),
            event(ProtocolConst.EVENT_USER_MESSAGE, text = "新一句"),
        )
        val keep = planReplayFrames(history, frames)
        assertEquals("前两条与历史同文配对跳过，只留新一句", listOf(2), keep)
        assertTrue("历史只有一条 hi 时，第二条 hi 不该被吞", planReplayFrames(listOf(user(1, "hi")), frames).contains(0).not())
        assertEquals(listOf(1, 2), planReplayFrames(listOf(user(1, "hi")), frames))
    }

    @Test
    fun `在飞消息没有 assistant_message 时整组保留以续接流式气泡`() {
        val history = listOf(user(1, "问"), assistant(2, "上一轮", turn = 0, msg = 1))
        val frames = listOf(
            event(ProtocolConst.EVENT_ASSISTANT_START, turn = 0, msg = 2),
            event(ProtocolConst.EVENT_THINKING_DELTA, delta = "想", turn = 0, msg = 2),
            event(ProtocolConst.EVENT_TEXT_DELTA, delta = "你", turn = 0, msg = 2),
            event(ProtocolConst.EVENT_TOOL_START, turn = 0, msg = 2),
        )
        assertEquals(listOf(0, 1, 2, 3), planReplayFrames(history, frames))
        val applied = applyAssistantFrames(history, frames)
        val pending = applied.last()
        assertEquals("你", pending.text)
        assertEquals("想", pending.reasoning)
        assertTrue("在飞消息应为 streaming", pending.streaming)
    }

    @Test
    fun `工具帧保留由落地层按 toolId 去重（不重复建卡片）`() {
        val history = listOf(tool(1, "t1", "旧预览", done = true))
        val frames = listOf(
            event(ProtocolConst.EVENT_TOOL_CALL),
            event(ProtocolConst.EVENT_TOOL_PROGRESS),
            event(ProtocolConst.EVENT_TOOL_END),
        )
        assertEquals(listOf(0, 1, 2), planReplayFrames(history, frames))
    }

    @Test
    fun `解析器 replaySink 收边界前回放帧且不改变默认丢弃口径`() {
        val got = ArrayList<Pair<Long, String>>()
        val parser = SseStreamParser(firstConnect = true).also { p -> p.replaySink = { seq, raw -> got += seq to raw } }
        assertEquals(null, parser.line("id: 7"))
        assertEquals(null, parser.line("""data: {"type":"text_delta","delta":"回放"}"""))
        assertEquals(null, parser.line(""))
        val live = parser.line("""data: {"type":"live","since":0,"epoch":"e1"}""")
        assertEquals(null, live) // data 后还要空行结算
        assertTrue(parser.line("") is SseStreamFrame.Live)
        assertEquals(1, got.size)
        assertEquals(7L, got[0].first)
        assertTrue(got[0].second.contains("回放"))

        // 默认（无 replaySink）仍然丢弃边界前事件（既有 StreamProtocolTest 口径不变）
        val plain = SseStreamParser(firstConnect = true)
        plain.line("id: 1")
        plain.line("""data: {"type":"text_delta","delta":"x"}""")
        assertEquals(null, plain.line(""))
    }
}
