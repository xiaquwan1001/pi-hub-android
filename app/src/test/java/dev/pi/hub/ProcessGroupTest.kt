package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「过程」折叠分组的纯函数单测（参考 paseo：思考 + 中间工具调用整段折叠成一个标签）。
 * 不依赖 Android 运行时/Compose，可直接跑 `gradlew :app:testDebugUnitTest`。
 */
class ProcessGroupTest {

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

    private fun process(list: List<DisplayItem>) = list.filterIsInstance<DisplayItem.Process>().map { it.group }
    private fun singles(list: List<DisplayItem>) = list.filterIsInstance<DisplayItem.Single>().map { it.msg }

    @Test
    fun emptyInputGivesNoItems() {
        assertTrue(buildDisplayItems(emptyList(), streaming = false).isEmpty())
    }

    @Test
    fun answerWithThinkingSplitsIntoGroupPlusText() {
        // mobile-r12 F5（主选）：思考进「过程」组，正文单独成条 —— 组外不再出现第二个折叠头。
        val u = msg("user", "你好")
        val a = msg("assistant", "答案", reasoning = "想了想")
        val items = buildDisplayItems(listOf(u, a), streaming = false)
        // 组 key 按轮稳定（r5 §0.2）：同一轮追加消息不再换 key。
        assertEquals(listOf(u.key, processGroupKey(u.key, 0), a.key), items.map { it.key })
        val group = process(items).single()
        assertEquals(listOf(a.key), group.messages.map { it.key })
        assertEquals(1, group.reasoningCount)
        assertEquals("过程 · 思考 1 轮、调用工具 0 次", processLabel(group))
        assertEquals(a.key, singles(items).last().key)
    }

    @Test
    fun thinkingPlusToolsCollapseIntoOneGroupThenAnswer() {
        val u = msg("user", "查一下")
        val think = msg("assistant", "", reasoning = "先看文件", streaming = false)
        val call = msg("tool", toolName = "bash", toolDone = true)
        val result = msg("toolResult", "输出")
        val answer = msg("assistant", "正文汇报")
        val items = buildDisplayItems(listOf(u, think, call, result, answer), streaming = false)

        assertEquals(3, items.size)
        assertEquals(2, singles(items).size)
        assertEquals(listOf(u.key, answer.key), singles(items).map { it.key })

        val group = process(items).single()
        // 组 key 按轮稳定（负数命名空间）：LazyColumn 位置稳定，且与正文消息 key 不撞车
        assertEquals(processGroupKey(u.key, 0), group.key)
        assertEquals(listOf(think.key, call.key, result.key), group.messages.map { it.key })
        assertEquals(1, group.toolCount)
        assertEquals(1, group.reasoningCount)
        assertEquals(false, group.active)
        // 正文绝不被折进组里
        assertTrue(group.messages.none { it.key == answer.key })
    }

    @Test
    fun toolResultAfterAssistantStillGroups() {
        // 历史回放形状：assistant(带 toolCalls → 已展开为 tool) + toolResult + 正文
        val call = msg("tool", toolName = "read")
        val result = msg("toolResult", "文件内容")
        val answer = msg("assistant", "读完")
        val items = buildDisplayItems(listOf(call, result, answer), streaming = false)
        val group = process(items).single()
        assertEquals(listOf(call.key, result.key), group.messages.map { it.key })
        assertEquals(processGroupKey(call.key, 0), group.key)
        assertEquals(1, group.toolCount)
        assertEquals(0, group.reasoningCount)
        assertEquals("过程 · 思考 0 轮、调用工具 1 次", processLabel(group))
    }

    @Test
    fun activeWhileStreamingAndGroupIsTail() {
        val call = msg("tool", toolName = "bash", toolDone = false)
        val items = buildDisplayItems(listOf(msg("user", "跑一下"), call), streaming = true)
        val group = process(items).single()
        assertTrue(group.active)
        // 运行中标题也计数（跨端 X7）：与定稿同一口径，不再有「运行 bash…」
        assertEquals("过程 · 思考 0 轮、调用工具 1 次", processRunningLabel(group))
        assertEquals("过程 · 思考 0 轮、调用工具 1 次", processHeaderLabel(group, userCollapsed = false))
        assertEquals("过程 · 思考 0 轮、调用工具 1 次", processHeaderLabel(group, userCollapsed = true))
    }

    @Test
    fun finishedGroupIsNotActive() {
        val call = msg("tool", toolName = "bash", toolDone = true)
        val answer = msg("assistant", "好了")
        val group = process(buildDisplayItems(listOf(call, answer), streaming = true)).single()
        assertEquals(false, group.active)
    }

    @Test
    fun freshStreamingAnswerIsSingleNotGroup() {
        // assistant_start 刚建出来（正文为空、无思考、是尾部）：应按「正在写的回答」单独渲染，
        // 否则会先闪一个空的「过程」标签。
        val fresh = msg("assistant", streaming = true)
        val items = buildDisplayItems(listOf(msg("user", "hi"), fresh), streaming = true)
        assertTrue(process(items).isEmpty())
        assertEquals(fresh.key, singles(items).last().key)
    }

    @Test
    fun blankAssistantWithReasoningAtTailIsActiveGroup() {
        // 只有思考、正文还没来：折进「过程」组（运行中默认展开，思考流照样可见）。
        val think = msg("assistant", reasoning = "推理中", streaming = true)
        val items = buildDisplayItems(listOf(msg("user", "hi"), think), streaming = true)
        val group = process(items).single()
        assertEquals(listOf(think.key), group.messages.map { it.key })
        assertTrue(group.active)
        assertEquals("过程 · 思考 1 轮、调用工具 0 次", processRunningLabel(group))
    }

    @Test
    fun multipleToolRoundsMergeIntoOneGroup() {
        val a1 = msg("assistant", "", reasoning = "第一轮")
        val t1 = msg("tool", toolName = "bash")
        val r1 = msg("toolResult", "1")
        val a2 = msg("assistant", "", reasoning = "第二轮")
        val t2 = msg("tool", toolName = "read")
        val r2 = msg("toolResult", "2")
        val answer = msg("assistant", "汇报")
        val group = process(buildDisplayItems(listOf(a1, t1, r1, a2, t2, r2, answer), streaming = false)).single()
        assertEquals(6, group.messages.size)
        assertEquals(2, group.toolCount)
        assertEquals(2, group.reasoningCount)
        assertEquals("过程 · 思考 2 轮、调用工具 2 次", processLabel(group))
    }

    @Test
    fun userAndErrorBreakGroups() {
        val t = msg("tool", toolName = "bash")
        val err = msg("error", "炸了")
        val t2 = msg("tool", toolName = "read")
        val items = buildDisplayItems(listOf(t, err, msg("user", "重来"), t2), streaming = false)
        assertEquals(2, process(items).size)
        assertTrue(singles(items).any { it.role == "error" })
    }

    @Test
    fun labelWithoutReasoningOrTools() {
        val onlyResult = msg("toolResult", "孤立输出")
        val group = process(buildDisplayItems(listOf(onlyResult), streaming = false)).single()
        // 缺省/0 也显式写 0（不再只显示「过程」或「思考中…」）
        assertEquals("过程 · 思考 0 轮、调用工具 0 次", processLabel(group))
        assertEquals("过程 · 思考 0 轮、调用工具 0 次", processRunningLabel(group))
    }

    @Test
    fun `流式新增思考块与工具调用实时更新组头计数`() {
        val u = msg("user", "跑一下")
        val call1 = msg("tool", toolName = "bash", toolDone = true)

        // ① 首个工具已落 messages：思考 0 轮、工具 1 次
        var items = buildDisplayItems(listOf(u, call1), streaming = true)
        assertEquals("过程 · 思考 0 轮、调用工具 1 次", processHeaderLabel(process(items).single(), userCollapsed = false))

        // ② 第二个思考块开始流式：messages 只有空白占位（reasoning 未落），draft 已带增量
        val think = msg("assistant", streaming = true)
        items = buildDisplayItems(listOf(u, call1, think), streaming = true)
        val before = process(items).single()
        assertEquals(0, before.reasoningCount)
        assertTrue(before.active)
        // 草稿增量 / 别的 key / 空草稿都不该乱加轮次
        assertEquals(0, liveProcessGroup(before, StreamDraft(key = think.key, text = "", reasoning = "")).reasoningCount)
        assertEquals(0, liveProcessGroup(before, StreamDraft(key = 999_999L, text = "", reasoning = "别的")).reasoningCount)
        val live = liveProcessGroup(before, StreamDraft(key = think.key, text = "", reasoning = "先看目录"))
        assertEquals(1, live.reasoningCount)
        assertEquals("过程 · 思考 1 轮、调用工具 1 次", processHeaderLabel(live, userCollapsed = false))
        assertEquals("过程 · 思考 1 轮、调用工具 1 次", processHeaderLabel(live, userCollapsed = true))

        // ③ thinking_end 落进 messages 后同一数值口径（草稿还在也不重复计）
        val ended = think.copy(reasoning = "先看目录")
        val endedMessages = listOf(u, call1, ended)
        items = buildDisplayItems(endedMessages, streaming = true)
        val after = process(items).single()
        assertEquals(1, after.reasoningCount)
        val endedDraft = StreamDraft(key = think.key, text = "", reasoning = "先看目录")
        assertEquals(after.reasoningCount, liveProcessGroup(after, endedDraft).reasoningCount)
        assertEquals("过程 · 思考 1 轮、调用工具 1 次", processHeaderLabel(after, userCollapsed = false))

        // ④ 第二个工具调用到达：工具数实时 +1
        val call2 = msg("tool", toolName = "read", toolDone = false)
        items = buildDisplayItems(endedMessages + call2, streaming = true)
        val g2 = process(items).single()
        assertEquals(2, g2.toolCount)
        assertEquals("过程 · 思考 1 轮、调用工具 2 次", processRunningLabel(g2))

        // ⑤ 正文汇报到达（定稿）：数字保持不变
        val answer = msg("assistant", "汇报完毕")
        val final = process(buildDisplayItems(endedMessages + call2 + answer, streaming = false)).single()
        assertEquals("过程 · 思考 1 轮、调用工具 2 次", processHeaderLabel(final, userCollapsed = false))
    }

    @Test
    fun processNeverDropsMessages() {
        val msgs = listOf(
            msg("user", "q"),
            msg("assistant", "", reasoning = "r1"),
            msg("tool", toolName = "a"),
            msg("assistant", "回答"),
            msg("error", "小错"),
        )
        val shown = buildDisplayItems(msgs, streaming = false).flatMap {
            when (it) {
                is DisplayItem.Single -> listOf(it.msg)
                is DisplayItem.Process -> it.group.messages
            }
        }
        // 带思考的 assistant 会同时以「组内思考」和「组外正文」出现，故用「每条至少出现一次」判
        assertEquals(msgs.map { it.key }, shown.map { it.key }.distinct())
    }

    @Test
    fun itemKeysAreUnique() {
        // 组 key 是负数命名空间：正文非空的 assistant 同时在组里和组外，正负号保证 LazyColumn 不撞 key
        val u = msg("user", "q")
        val a = msg("assistant", "答案", reasoning = "想了很久")
        val b = msg("assistant", "追问后", reasoning = "再想")
        val items = buildDisplayItems(listOf(u, a, b), streaming = false)
        val keys = items.map { it.key }
        assertEquals(keys.size, keys.distinct().size)
    }

    @Test
    fun finalAnswerThinkingSitsInsideTheGroupBeforeTheText() {
        // 旧版是 `过程 · 思考 + 1 个工具` 之后紧跟 `思考过程 N 字` 两个折叠头。
        // 现在压成一个：思考在组里（末位），正文在组外。
        val u = msg("user", "q")
        val think = msg("assistant", "", reasoning = "先想")
        val call = msg("tool", toolName = "bash", toolDone = true)
        val answer = msg("assistant", "正文", reasoning = "写之前的最后思考")
        val items = buildDisplayItems(listOf(u, think, call, answer), streaming = false)
        assertEquals(1, process(items).size)
        val group = process(items).single()
        assertEquals(listOf(think.key, call.key, answer.key), group.messages.map { it.key })
        assertEquals(2, group.reasoningCount)
        assertEquals(listOf(u.key, answer.key), singles(items).map { it.key })
    }

    @Test
    fun reasoningCollapseThresholdIsNamedConstant() {
        assertEquals(600, REASONING_COLLAPSE_CHARS)
        assertTrue(REASONING_COLLAPSED_LINES >= 2)
    }

    // ---------- r5 焦点守恒：过程组 key 按轮稳定（PLAN §0.2 / AUDIT S1'） ----------

    @Test
    fun `同轮追加消息 ⇒ 可见组 key 不变（prepend 或流式追加都不换行）`() {
        val u = msg("user", "跑一下")
        val call = msg("tool", toolName = "bash", toolDone = true)
        val before = process(buildDisplayItems(listOf(u, call), streaming = true)).single()

        // ① 流式追加：同一轮再接一条工具输出（组内尾部长高）
        val result = msg("toolResult", "输出")
        val appended = process(buildDisplayItems(listOf(u, call, result), streaming = true)).single()
        assertEquals("同轮追加消息不该换组 key", before.key, appended.key)

        // ② 更早一页并进组的前端（AUDIT S1'：旧口径 `-组内首条消息 key` 在这里换 key ⇒ 行重建+高度突变）
        val olderCall = msg("tool", toolName = "read", toolDone = true)
        val prepended = process(buildDisplayItems(listOf(u, olderCall, call, result), streaming = true)).single()
        assertEquals("prepend 进组头不该换组 key", before.key, prepended.key)
        assertEquals(processGroupKey(u.key, 0), prepended.key)
        // 锚点仍能按组内任意一条消息解析回同一行
        assertEquals(1, resolveAnchorIndex(buildDisplayItems(listOf(u, olderCall, call, result), false), call.key))
        assertEquals(listOf(olderCall.key, call.key, result.key), prepended.messages.map { it.key })
    }

    @Test
    fun `同一轮多个过程组 key 互不相撞（turnKey 之外还要轮内序号）`() {
        val u = msg("user", "干两段活")
        val think = msg("assistant", "", reasoning = "先想")
        val answer = msg("assistant", "中间汇报", reasoning = "边想边说")
        val call = msg("tool", toolName = "bash", toolDone = true)
        val items = buildDisplayItems(listOf(u, think, answer, call), streaming = false)
        val groups = process(items)
        assertEquals(2, groups.size)
        assertEquals(groups.size, groups.map { it.key }.distinct().size)
        assertEquals(listOf(processGroupKey(u.key, 0), processGroupKey(u.key, 1)), groups.map { it.key })
        // 所有展示项 key 也必须唯一（LazyColumn 的硬要求）
        assertEquals(items.size, items.map { it.key }.distinct().size)
    }

    @Test
    fun `组 key 编码：负数命名空间、轮与轮不相交、不撞消息 key`() {
        val a = processGroupKey(7L, 0)
        val b = processGroupKey(7L, 1)
        val nextTurn = processGroupKey(8L, 0)
        assertTrue(a < 0L && b < 0L && nextTurn < 0L)
        assertTrue(a != b && b != nextTurn)
        // 轮内序号不会溢出到下一轮（1024 = 低价 10 bit 的上界）
        assertTrue(processGroupKey(7L, 1023) != nextTurn)
        assertEquals(-((7L shl 10) + 1023), processGroupKey(7L, 1023))
    }

    // ---------- dispatch-r14 A-PROCESS U3：组级自动展开闩锁（按 group.key，每段一次） ----------

    @Test
    fun `U3：同轮两段过程组 key 独立，组级自动展开每段一次（不共用轮级闩锁）`() {
        val u = msg("user", "干两段活")
        val a = msg("assistant", "中间汇报", reasoning = "第一段想")
        val call = msg("tool", toolName = "bash", toolDone = true)

        // 第一帧：首段是尾部组（active=true）
        val first = process(buildDisplayItems(listOf(u, a), streaming = true))
        assertEquals(1, first.size)
        assertTrue(first[0].active)
        // 第二帧：正文之后追加工具（同轮第二段），两段各有独立组 key、互不相撞
        val second = process(buildDisplayItems(listOf(u, a, call), streaming = true))
        assertEquals(listOf(processGroupKey(u.key, 0), processGroupKey(u.key, 1)), second.map { it.key })
        assertFalse(second[0].active)
        assertTrue(second[1].active)

        // 组级闩锁：每段自动展开一次（旧轮级闩锁会在首段记过之后拒绝第二段）
        val shown = mutableSetOf<Long>()
        val overrides = mutableMapOf<Long, Boolean>()
        fun autoExpand(group: ProcessGroup): Boolean {
            val ok = planAutoExpand(
                override = overrides[group.key],
                autoShown = group.key in shown,
                turnCollapsed = false,
                active = group.active,
            )
            if (ok) {
                shown += group.key
                overrides[group.key] = true
            }
            return ok
        }
        assertTrue("首段应自动展开", autoExpand(first[0]))
        assertFalse("首段已展开过不重复", autoExpand(second[0]))
        assertTrue("第二段应各自获得一次自动展开（组级闩锁）", autoExpand(second[1]))
        assertEquals(setOf(processGroupKey(u.key, 0), processGroupKey(u.key, 1)), shown)
    }

    // ---------- R5：终态问题空正文 assistant 独立成条（不折进 Process） ----------

    @Test
    fun `R5 空正文 error assistant 保持 Single 不折进 Process`() {
        val u = msg("user", "问一句")
        val err = ChatMessage(
            key = ++key, role = "assistant", text = "",
            stopReason = "error", errorMessage = "401 Unauthorized: invalid api key",
        )
        val items = buildDisplayItems(listOf(u, err), streaming = false)
        assertTrue("终态空正文不得被折进过程组", process(items).isEmpty())
        assertEquals(listOf(u.key, err.key), singles(items).map { it.key })
        assertEquals("401 Unauthorized: invalid api key", singles(items).last().errorMessage)
    }

    @Test
    fun `R5 tool-only 轮次 + 终态承接行：tool 进组、承接行独立成条`() {
        val u = msg("user", "跑个命令")
        val call = msg("tool", toolName = "bash", toolDone = true)
        val terminal = ChatMessage(
            key = ++key, role = "assistant", text = "",
            stopReason = "aborted", errorMessage = "Operation aborted",
        )
        val items = buildDisplayItems(listOf(u, call, terminal), streaming = false)
        val groups = process(items)
        assertEquals(1, groups.size)
        assertEquals(listOf(call.key), groups[0].messages.map { it.key })
        assertTrue("承接行不得进过程组", groups[0].messages.none { it.key == terminal.key })
        assertEquals(listOf(u.key, terminal.key), singles(items).map { it.key })
    }

    @Test
    fun `R5 阴性控制_旧实现把终态空正文折进过程组会被判据判红`() {
        fun terminalIsSingle(messages: List<ChatMessage>): Boolean {
            val terminal = messages.last()
            val items = buildDisplayItems(messages, streaming = false)
            return singles(items).any { it.key == terminal.key } && process(items).none { g -> g.messages.any { it.key == terminal.key } }
        }
        val u = ChatMessage(key = 1L, role = "user", text = "q")
        val call = ChatMessage(key = 2L, role = "tool", toolName = "bash", toolDone = true)
        val err = ChatMessage(key = 3L, role = "assistant", text = "", stopReason = "error", errorMessage = "502")
        assertTrue("新实现：tool-only 轮次里的终态空正文应独立成条", terminalIsSingle(listOf(u, call, err)))
        // 坏样本 = 旧实现（无终态特判）：tool 后的空正文 assistant 折进 Process，同一判据必红。
        assertFalse("坏样本：旧实现折进组时判据必红", terminalIsSingle(listOf(u, call, err.copy(stopReason = null, errorMessage = null))))
    }
}
