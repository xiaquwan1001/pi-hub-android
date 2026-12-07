package dev.pi.hub

import org.junit.Assert.assertEquals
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
        assertEquals(listOf(u.key, -a.key, a.key), items.map { it.key })
        val group = process(items).single()
        assertEquals(listOf(a.key), group.messages.map { it.key })
        assertEquals(1, group.reasoningCount)
        assertEquals("过程 · 思考", processLabel(group))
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
        // 组 key = -组内首条消息 key（负数命名空间）：LazyColumn 位置稳定，且与正文消息 key 不撞车
        assertEquals(-think.key, group.key)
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
        assertEquals(-call.key, group.key)
        assertEquals(1, group.toolCount)
        assertEquals(0, group.reasoningCount)
        assertEquals("过程 · 1 个工具", processLabel(group))
    }

    @Test
    fun activeWhileStreamingAndGroupIsTail() {
        val call = msg("tool", toolName = "bash", toolDone = false)
        val items = buildDisplayItems(listOf(msg("user", "跑一下"), call), streaming = true)
        val group = process(items).single()
        assertTrue(group.active)
        // 运行中标题也带固定前缀「过程 · 」，结束时不会因首字符变化而让行宽跳一下
        assertEquals("过程 · 运行 bash…", processRunningLabel(group))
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
        assertEquals("过程 · 思考中…", processRunningLabel(group))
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
        assertEquals("过程 · 思考 + 2 个工具", processLabel(group))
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
        assertEquals("过程", processLabel(group))
        assertEquals("过程 · 思考中…", processRunningLabel(group))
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
        // 用户看到的那一幕：`过程 · 思考 + 1 个工具` 之后紧跟 `思考过程 N 字` 两个折叠头。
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
}
