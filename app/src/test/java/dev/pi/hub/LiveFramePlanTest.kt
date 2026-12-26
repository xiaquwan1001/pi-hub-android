package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P1：文本类实时帧的**身份去重 reducer**（[planLiveFrame]，纯函数，不碰 Android / org.json）。
 *
 * 来源：`docs/archive/android-dup-report/RESEARCH.md` §1 面 1/3、§2 R1/R4/R5、§3 P1。
 * 以前 `applyEvent` 对 `text_delta`/`text_end`/`assistant_message` 一律 `indexOfLast { role==assistant }`，
 * 不看身份 ⇒ hub 重启后旧游标回放、attach 重发来的 `assistant_start` 会无条件新建一条 item，
 * 随后 `text_end` + `assistant_message` 把同一段正文再填一遍 ⇒ 界面上同一段正文两条。
 *
 * 这里钉死：
 * ① R1 最小复现（旧命名空间已有同正文 + `assistant_start` + `text_end` + `assistant_message`）⇒ 只有 1 条；
 * ② `text_end`/`thinking_end` 保持**覆盖**（多文本块不能拼成两遍）；
 * ③ 身份键优先 `(turnIndex, messageIndex)`；没有身份的帧才退「最后一条 assistant」；
 * ④ flush 交错（同一身份两次落状态）只建 1 条 streaming 占位；
 * ⑤ 真·重复回答（同正文、不同身份）不被吞。
 */
class LiveFramePlanTest {

    private var next = 100L
    private val key = { next++ }

    private fun user(k: Long, text: String = "问") = ChatMessage(key = k, role = "user", text = text)

    private fun assistant(
        k: Long,
        text: String = "",
        turnIndex: Int? = null,
        messageIndex: Int? = null,
        streaming: Boolean = false,
    ) = ChatMessage(
        key = k, role = "assistant", text = text,
        turnIndex = turnIndex, messageIndex = messageIndex, streaming = streaming,
    )

    private fun apply(messages: List<ChatMessage>, vararg frames: LiveFrame): List<ChatMessage> {
        var cur = messages
        frames.forEach { cur = planLiveFrame(cur, it, key).messages }
        return cur
    }

    private fun countBody(messages: List<ChatMessage>, body: String) =
        messages.count { it.role == "assistant" && it.text == body }

    // ---------- R1 最小复现 ----------

    @Test
    fun `R1 最小复现：旧命名空间已有同正文 + 回放三帧 ⇒ 同正文只有 1 条`() {
        // 已加载区里那条 "报告正文" 带着服务端身份 (turnIndex=3, messageIndex=7)
        // （历史解析或上一次 live 落下的，两条来源同一把 key）。它后面又接了一轮用户发言
        // —— 这正是旧代码的破口：`assistant_start` 只看「最后一条 message 是不是 streaming assistant」，
        // 末尾是 user 时就会无条件新建占位，随后两帧把同一段正文再填一遍。
        val existing = listOf(
            user(1),
            assistant(2, "报告正文", turnIndex = 3, messageIndex = 7),
            user(3, "继续"),
        )
        val after = apply(
            existing,
            LiveFrame(type = LiveFrameType.AssistantStart, turnIndex = 3, messageIndex = 7),
            LiveFrame(type = LiveFrameType.TextEnd, turnIndex = 3, messageIndex = 7, text = "报告正文"),
            LiveFrame(
                type = LiveFrameType.AssistantMessage,
                turnIndex = 3, messageIndex = 7, text = "报告正文", streaming = false,
            ),
        )
        assertEquals("同一身份的三帧必须落在同一条上（不许再建第二条）", 1, countBody(after, "报告正文"))
        assertEquals(3, after.size)
        // 已有条目的 key 原样保留（LazyColumn 不重建那一行）
        assertEquals(listOf(1L, 2L, 3L), after.map { it.key })
    }

    @Test
    fun `R1 变体：旧那条没有身份字段 ⇒ 同正文被认作同一条（空白占位被吸收）`() {
        // 老数据/旧版本留下的 assistant：没有 turnIndex/messageIndex
        val existing = listOf(user(1), assistant(2, "报告正文"), user(3, "继续"))
        val after = apply(
            existing,
            LiveFrame(type = LiveFrameType.AssistantStart, turnIndex = 3, messageIndex = 7),
            LiveFrame(type = LiveFrameType.TextEnd, turnIndex = 3, messageIndex = 7, text = "报告正文"),
            LiveFrame(
                type = LiveFrameType.AssistantMessage,
                turnIndex = 3, messageIndex = 7, text = "报告正文", streaming = false,
            ),
        )
        assertEquals("空白占位不能长成第二份同正文", 1, countBody(after, "报告正文"))
        // 空占位被丢掉（否则界面上多一个空气泡）：只剩 user / assistant / user
        assertEquals(listOf("user", "assistant", "user"), after.map { it.role })
        assertEquals(3, after[1].turnIndex)
        assertEquals(7, after[1].messageIndex)
    }

    @Test
    fun `已有同身份项时 assistant_start 不再新建 item`() {
        val existing = listOf(user(1), assistant(2, "进行中", turnIndex = 5, messageIndex = 2))
        val plan = planLiveFrame(
            existing,
            LiveFrame(type = LiveFrameType.AssistantStart, turnIndex = 5, messageIndex = 2),
            key,
        )
        assertEquals(LiveOutcome.Unchanged, plan.outcome)
        assertEquals(2, plan.messages.size)
        assertEquals(2L, plan.targetKey)
    }

    // ---------- text_end 覆盖语义 ----------

    @Test
    fun `text_end 是覆盖不是 append（多文本块消息不能被拼成两遍）`() {
        val existing = listOf(user(1), assistant(2, "第一块", turnIndex = 3, messageIndex = 7))
        val plan = planLiveFrame(
            existing,
            LiveFrame(type = LiveFrameType.TextEnd, turnIndex = 3, messageIndex = 7, text = "第二块"),
            key,
        )
        assertEquals(LiveOutcome.Replaced, plan.outcome)
        assertEquals("覆盖语义：整块正文换掉旧值", "第二块", plan.messages[1].text)
        assertEquals(1, plan.messages.count { it.role == "assistant" })
    }

    @Test
    fun `thinking_end 覆盖思考正文且不动正文`() {
        val existing = listOf(user(1), assistant(2, text = "正文", turnIndex = 3, messageIndex = 7))
        val plan0 = planLiveFrame(
            existing,
            LiveFrame(type = LiveFrameType.ThinkingEnd, turnIndex = 3, messageIndex = 7, text = "第一段思考"),
            key,
        )
        val plan1 = planLiveFrame(
            plan0.messages,
            LiveFrame(type = LiveFrameType.ThinkingEnd, turnIndex = 3, messageIndex = 7, text = "第二段思考"),
            key,
        )
        assertEquals("第二段思考", plan1.messages[1].reasoning)
        assertEquals("正文", plan1.messages[1].text)
        assertEquals(2, plan1.messages.size)
    }

    // ---------- assistant_message 的身份去重 ----------

    @Test
    fun `assistant_message 刚才追加过同身份 ⇒ 第二次不再追加（append 分支也要查身份）`() {
        val first = planLiveFrame(
            listOf(user(1)),
            LiveFrame(type = LiveFrameType.AssistantMessage, turnIndex = 4, messageIndex = 2, text = "X", streaming = false),
            key,
        )
        assertEquals(LiveOutcome.Added, first.outcome)
        assertEquals(2, first.messages.size)
        // 重放同一帧（R2 attach 重读 / R4 重发）：必须命中同一条
        val second = planLiveFrame(
            first.messages,
            LiveFrame(type = LiveFrameType.AssistantMessage, turnIndex = 4, messageIndex = 2, text = "X", streaming = false),
            key,
        )
        assertEquals(LiveOutcome.Unchanged, second.outcome)
        assertEquals(2, second.messages.size)
        assertEquals(1, countBody(second.messages, "X"))
    }

    @Test
    fun `assistant_message 补正文与元信息落在同一条上`() {
        val placeholder = planLiveFrame(
            listOf(user(1)),
            LiveFrame(type = LiveFrameType.AssistantStart, turnIndex = 4, messageIndex = 2),
            key,
        )
        val done = planLiveFrame(
            placeholder.messages,
            LiveFrame(
                type = LiveFrameType.AssistantMessage,
                turnIndex = 4, messageIndex = 2, text = "完整正文", thinking = "想了", streaming = false,
                usage = UsageInfo(totalTokens = 12), model = "m1", provider = "p1", durationMs = 321L,
            ),
            key,
        )
        assertEquals(LiveOutcome.Updated, done.outcome)
        assertEquals(2, done.messages.size)
        val msg = done.messages[1]
        assertEquals("完整正文", msg.text)
        assertEquals("想了", msg.reasoning)
        assertEquals(false, msg.streaming)
        assertEquals(12L, msg.usage?.totalTokens)
        assertEquals("m1", msg.model)
        assertEquals("p1", msg.provider)
        assertEquals(321L, msg.durationMs)
        assertEquals(placeholder.messages[1].key, msg.key)
    }

    // ---------- flush 竞态（并发两次落状态） ----------

    @Test
    fun `flush 交错注入：同一身份两次补占位只建 1 条 streaming item`() {
        // flushPendingDeltas 的占位收敛 = 用 assistant_start 同一判据（VM 里放进同一次 `_state.update`）。
        // 注入「两批增量各触发一次 flush」：第一次 Added，第二次必须命中同一条（key 相同、不新增）。
        val base = listOf(user(1))
        val flushFrame = LiveFrame(type = LiveFrameType.AssistantStart, turnIndex = 6, messageIndex = 3)
        val first = planLiveFrame(base, flushFrame, key)
        val second = planLiveFrame(first.messages, flushFrame, key)
        assertEquals(LiveOutcome.Added, first.outcome)
        assertEquals(LiveOutcome.Unchanged, second.outcome)
        assertEquals("两批增量必须落在同一条 streaming item 上", 1, second.messages.count { it.role == "assistant" })
        assertEquals("两次 flush 拿到的是同一个 key", first.targetKey, second.targetKey)
        assertTrue(second.messages[1].streaming)
    }

    @Test
    fun `flush 交错：没有身份键的老帧仍沿用 last streaming 判据`() {
        val base = listOf(user(1))
        val legacyFrame = LiveFrame(type = LiveFrameType.AssistantStart)
        val first = planLiveFrame(base, legacyFrame, key)
        val second = planLiveFrame(first.messages, legacyFrame, key)
        assertEquals(LiveOutcome.Added, first.outcome)
        assertEquals("最后一条已经在流式 ⇒ 不再补占位", LiveOutcome.Unchanged, second.outcome)
        assertEquals(1, second.messages.count { it.role == "assistant" && it.streaming })
        assertNull("老帧没有身份键可回填", second.messages[1].turnIndex)
    }

    @Test
    fun `没有身份的帧：最后一条 assistant 已定稿就补新占位（老行为不回归）`() {
        val existing = listOf(user(1), assistant(2, "上一轮回答"))
        val plan = planLiveFrame(existing, LiveFrame(type = LiveFrameType.AssistantStart), key)
        assertEquals(LiveOutcome.Added, plan.outcome)
        assertEquals(3, plan.messages.size)
        assertTrue(plan.messages.last().streaming)
    }

    // ---------- 身份键优先，不吞真·重复回答 ----------

    @Test
    fun `同正文但身份不同 ⇒ 两条都要在（真·重复回答不被吞）`() {
        val after = apply(
            listOf(user(1)),
            LiveFrame(type = LiveFrameType.AssistantMessage, turnIndex = 5, messageIndex = 1, text = "好的", streaming = false),
            LiveFrame(type = LiveFrameType.AssistantMessage, turnIndex = 5, messageIndex = 2, text = "好的", streaming = false),
        )
        assertEquals(2, countBody(after, "好的"))
    }

    @Test
    fun `有身份的新帧不按最后一条 assistant 兜底（不把上一轮回答改掉）`() {
        val existing = listOf(user(1), assistant(2, "上一轮回答"))
        val plan = planLiveFrame(
            existing,
            LiveFrame(type = LiveFrameType.AssistantMessage, turnIndex = 9, messageIndex = 1, text = "这一轮回答", streaming = false),
            key,
        )
        assertEquals(LiveOutcome.Added, plan.outcome)
        assertEquals("上一轮回答", plan.messages[1].text)
        assertEquals("这一轮回答", plan.messages[2].text)
    }

    @Test
    fun `text_delta 按身份追加并自成一条`() {
        val after = apply(
            listOf(user(1)),
            LiveFrame(type = LiveFrameType.TextDelta, turnIndex = 7, messageIndex = 1, delta = "你"),
            LiveFrame(type = LiveFrameType.TextDelta, turnIndex = 7, messageIndex = 1, delta = "好"),
            LiveFrame(type = LiveFrameType.ThinkingDelta, turnIndex = 7, messageIndex = 1, delta = "想"),
        )
        assertEquals(1, after.count { it.role == "assistant" })
        assertEquals("你好", after[1].text)
        assertEquals("想", after[1].reasoning)
        assertTrue(after[1].streaming)
    }

    @Test
    fun `text_end 命中不到任何 assistant ⇒ 不动列表（不凭空造行）`() {
        val existing = listOf(user(1))
        val plan = planLiveFrame(
            existing,
            LiveFrame(type = LiveFrameType.TextEnd, turnIndex = 3, messageIndex = 7, text = "孤立块"),
            key,
        )
        assertEquals(LiveOutcome.Unchanged, plan.outcome)
        assertEquals(existing, plan.messages)
        assertNull(plan.targetKey)
    }

    @Test
    fun `liveFrameTypeOf 只认文本类实时帧`() {
        assertEquals(LiveFrameType.AssistantStart, liveFrameTypeOf("assistant_start"))
        assertEquals(LiveFrameType.TextDelta, liveFrameTypeOf("text_delta"))
        assertEquals(LiveFrameType.ThinkingDelta, liveFrameTypeOf("thinking_delta"))
        assertEquals(LiveFrameType.TextEnd, liveFrameTypeOf("text_end"))
        assertEquals(LiveFrameType.ThinkingEnd, liveFrameTypeOf("thinking_end"))
        assertEquals(LiveFrameType.AssistantMessage, liveFrameTypeOf("assistant_message"))
        assertNull(liveFrameTypeOf("tool_start"))
        assertNull(liveFrameTypeOf("heartbeat"))
        assertNull(liveFrameTypeOf(""))
    }

    // ---------- R5：意外终止/错误收尾（空正文终态也新建行 + 字段透传） ----------

    @Test
    fun `R5 空正文 error 的 assistant_message 也新建行并带 errorMessage`() {
        val plan = planLiveFrame(
            listOf(user(1)),
            LiveFrame(
                type = LiveFrameType.AssistantMessage,
                turnIndex = 3, messageIndex = 1,
                text = "", thinking = "",
                stopReason = "error", errorMessage = "502 Bad Gateway",
                streaming = false,
            ),
            key,
        )
        assertEquals(LiveOutcome.Added, plan.outcome)
        assertEquals(2, plan.messages.size)
        val created = plan.messages.last()
        assertEquals("assistant", created.role)
        assertEquals("", created.text)
        assertEquals("error", created.stopReason)
        assertEquals("502 Bad Gateway", created.errorMessage)
    }

    @Test
    fun `R5 空正文 aborted 也新建；正常 stop 空正文不新建（阴性对照）`() {
        val aborted = planLiveFrame(
            listOf(user(1)),
            LiveFrame(
                type = LiveFrameType.AssistantMessage,
                turnIndex = 3, messageIndex = 1,
                stopReason = "aborted", errorMessage = "Operation aborted",
                streaming = false,
            ),
            key,
        )
        assertEquals(LiveOutcome.Added, aborted.outcome)
        assertEquals("aborted", aborted.messages.last().stopReason)
        assertEquals("Operation aborted", aborted.messages.last().errorMessage)
        val normalEmpty = planLiveFrame(
            listOf(user(1)),
            LiveFrame(type = LiveFrameType.AssistantMessage, turnIndex = 3, messageIndex = 2, stopReason = "stop", streaming = false),
            key,
        )
        assertEquals("正常 stop 空正文不能凭空造行", LiveOutcome.Unchanged, normalEmpty.outcome)
    }

    @Test
    fun `R5 同身份条目被补上 stopReason 与 errorMessage`() {
        val existing = listOf(user(1), assistant(2, "", turnIndex = 3, messageIndex = 1, streaming = true))
        val plan = planLiveFrame(
            existing,
            LiveFrame(
                type = LiveFrameType.AssistantMessage,
                turnIndex = 3, messageIndex = 1,
                stopReason = "error", errorMessage = "401 Unauthorized",
                streaming = false,
            ),
            key,
        )
        assertEquals(LiveOutcome.Updated, plan.outcome)
        assertEquals(2, plan.messages.size)
        assertEquals("error", plan.messages[1].stopReason)
        assertEquals("401 Unauthorized", plan.messages[1].errorMessage)
        assertEquals(false, plan.messages[1].streaming)
    }

    @Test
    fun `R5 阴性控制_删掉空正文终态特判必红`() {
        fun keepsEmptyTerminal(frame: LiveFrame, messages: List<ChatMessage>): Boolean =
            planLiveFrame(messages, frame, key).messages.any { it.role == "assistant" && it.errorMessage == frame.errorMessage }
        val frame = LiveFrame(
            type = LiveFrameType.AssistantMessage,
            turnIndex = 4, messageIndex = 1,
            stopReason = "error", errorMessage = "429 Too Many Requests",
            streaming = false,
        )
        assertTrue("新实现：空正文终态必须新建行", keepsEmptyTerminal(frame, listOf(user(1))))
        // 坏样本 = 旧实现的空正文早退判据（无终态特判）：同一判据必为假。
        fun oldKeeps(frame: LiveFrame, messages: List<ChatMessage>): Boolean =
            (frame.text.isNotBlank() || frame.thinking.isNotBlank()) && keepsEmptyTerminal(frame, messages)
        assertTrue("坏样本：旧判据对空正文终态不产出", !oldKeeps(frame, listOf(user(1))))
    }
}
