package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 子代理可见性（dispatch-r2 lane A1）纯函数判据：徽标计数、行降级、只读页闸门、轮询开关。
 * 只吃 Kotlin 基础类型（本仓单测不碰 org.json 真桩，见 SubagentRuns.kt 头注释）。
 */
class SubagentRunsTest {

    private fun run(
        runId: String? = "run-1",
        label: String? = "执行体",
        agent: String? = "worker",
        state: String? = "running",
        stepCount: Int? = 1,
        childSessionId: String? = "child-1",
        alive: Boolean? = true,
    ) = subagentRowOf(runId, label, agent, state, stepCount, childSessionId, alive)

    @Test
    fun `徽标给出总数与在跑数`() {
        val runs = listOf(
            run(runId = "a", alive = true),
            run(runId = "b", alive = false),
            run(runId = "c", alive = true),
        )
        assertEquals("子代理 3 个（在跑 2）", subagentBadgeText(runs))
    }

    @Test
    fun `空清单不画徽标`() {
        assertEquals("", subagentBadgeText(emptyList()))
    }

    @Test
    fun `stepCount 负值与缺失都降级成 0`() {
        assertEquals(0, run(stepCount = -3).stepCount)
        assertEquals(0, run(stepCount = null).stepCount)
        assertEquals("0 步", subagentStepText(-3))
        assertEquals("4 步", subagentStepText(4))
    }

    @Test
    fun `childSessionId 缺失的行不可点开`() {
        val missing = run(childSessionId = null)
        assertNull(missing.childSessionId)
        assertFalse(subagentRowOpenable(missing))

        val blank = run(childSessionId = "   ")
        assertNull(blank.childSessionId)
        assertFalse(subagentRowOpenable(blank))

        assertTrue(subagentRowOpenable(run(childSessionId = "child-9")))
    }

    @Test
    fun `坏入参整体降级成可显示的占位行`() {
        val bad = subagentRowOf(null, null, null, null, null, null, null)
        assertEquals("", bad.runId)
        assertEquals("子代理", bad.label)
        assertEquals(SUBAGENT_STATE_UNKNOWN, bad.state)
        assertEquals("状态未知", subagentStateText(bad.state))
        assertEquals(0, bad.stepCount)
        assertNull(bad.childSessionId)
        assertFalse(bad.alive)
    }

    @Test
    fun `行标题按 label 到 agent 到短 runId 兜底`() {
        assertEquals("执行体", run(label = "执行体", agent = "worker", runId = "0123456789abcdef").label)
        assertEquals("worker", run(label = "  ", agent = "worker", runId = "0123456789abcdef").label)
        assertEquals(
            "01234567",
            subagentRowOf("0123456789abcdef", "", null, "running", 1, null, true).label,
        )
    }

    @Test
    fun `readOnly 缺省按只读处理 显式 false 才不提示`() {
        assertEquals(SUBAGENT_READ_ONLY_NOTE, subagentReadOnlyNote(null))
        assertEquals(SUBAGENT_READ_ONLY_NOTE, subagentReadOnlyNote(true))
        assertEquals("", subagentReadOnlyNote(false))
        assertEquals("只读：子代理会话", SUBAGENT_READ_ONLY_NOTE)
    }

    @Test
    fun `轮询只在层开着且子代理还活着时给 2 秒`() {
        assertEquals(2000L, subagentPollIntervalMs(attached = true, alive = true))
        assertNull(subagentPollIntervalMs(attached = true, alive = false))
        assertNull(subagentPollIntervalMs(attached = false, alive = true))
    }

    @Test
    fun `父会话换了就收掉只读层`() {
        assertTrue(subagentChildAttached(open = true, parentSessionId = "p1", currentSessionId = "p1"))
        assertFalse(subagentChildAttached(open = true, parentSessionId = "p1", currentSessionId = "p2"))
        assertFalse(subagentChildAttached(open = false, parentSessionId = "p1", currentSessionId = "p1"))
        assertFalse(subagentChildAttached(open = true, parentSessionId = null, currentSessionId = "p1"))
    }

    @Test
    fun `历史指纹相同表示不用重建列表`() {
        val page = listOf("{\"role\":\"user\"}", "{\"role\":\"assistant\"}")
        assertEquals(subagentHistorySignature(page), subagentHistorySignature(page.toList()))
        assertTrue(subagentHistorySignature(page) != subagentHistorySignature(page + "{\"role\":\"tool\"}"))
        assertEquals("0:", subagentHistorySignature(emptyList()))
    }

    @Test
    fun `页头 meta 省略空字段并带步数`() {
        assertEquals("运行中 · worker · 2 步", subagentMetaText(run(state = "running", stepCount = 2)))
        val noAgent = subagentRowOf("r", "执行体", null, "complete", 0, "c", false)
        assertEquals("已完成 · 0 步", subagentMetaText(noAgent))
    }
}
