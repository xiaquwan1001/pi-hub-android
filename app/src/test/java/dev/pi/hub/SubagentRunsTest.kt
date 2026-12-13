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

    // ---------- dispatch-r4 lane A3：视图内 a→b 就地切换 ----------

    private fun rows() = listOf(
        run(runId = "a", label = "甲", childSessionId = "child-a"),
        run(runId = "b", label = "乙", childSessionId = "child-b", alive = false),
        run(runId = "c", label = "丙", childSessionId = null),
    )

    @Test
    fun `列表三态：当前行选中 可开子会话行可切 子会话缺失行置灰并给原因`() {
        val three = rows()
        assertEquals(SubagentRowPick.SELECTED, subagentRowPick(three[0], "a"))
        assertEquals(SubagentRowPick.SWITCHABLE, subagentRowPick(three[1], "a"))
        assertEquals(SubagentRowPick.BLOCKED, subagentRowPick(three[2], "a"))
        assertEquals("", subagentRowBlockedReason(three[1]))
        assertEquals("子会话未落盘", subagentRowBlockedReason(three[2]))
        // 选中态只在清单里还找得到那一行时成立（清单换了就谁也不高亮，不猜第 0 行）
        assertEquals("a", subagentSelectedRunId(three, "a"))
        assertNull(subagentSelectedRunId(three, "gone"))
        assertNull(subagentSelectedRunId(three, null))
    }

    @Test
    fun `切换计划：a→b 给新世代号并指明新子会话`() {
        val plan = subagentChildSwitchPlan(rows(), "b", "a", previousToken = 7L)
        assertTrue(plan != null)
        assertEquals("b", plan!!.runId)
        assertEquals("child-b", plan.childSessionId)
        assertEquals(8L, plan.token) // 旧 token 7 → 新 8，旧响应晚到会被世代号挡掉
    }

    @Test
    fun `切换计划：点当前行返回 null（不重启轮询）`() {
        assertNull(subagentChildSwitchPlan(rows(), "a", "a", previousToken = 3L))
    }

    @Test
    fun `切换计划：空清单（含旧服务端无 agents）返回 null`() {
        assertNull(subagentChildSwitchPlan(emptyList(), "b", "a", previousToken = 1L))
        assertNull(subagentChildSwitchPlan(emptyList(), null, null, previousToken = 0L))
    }

    @Test
    fun `切换计划：childSessionId 缺失的行不可切`() {
        assertNull(subagentChildSwitchPlan(rows(), "c", "a", previousToken = 2L))
        val blank = listOf(run(runId = "d", childSessionId = "   "))
        assertNull(subagentChildSwitchPlan(blank, "d", "a", previousToken = 2L))
    }

    @Test
    fun `切换计划：坏入参不抛且一律不切`() {
        val three = rows()
        assertNull(subagentChildSwitchPlan(three, null, "a", previousToken = 0L))
        assertNull(subagentChildSwitchPlan(three, "   ", "a", previousToken = 0L))
        assertNull(subagentChildSwitchPlan(three, "不存在的行", "a", previousToken = 0L))
    }

    @Test
    fun `世代号只增：负数与溢出都回到 1`() {
        assertEquals(1L, nextSubagentToken(0L))
        assertEquals(2L, nextSubagentToken(1L))
        assertEquals(1L, nextSubagentToken(-5L))
        assertEquals(1L, nextSubagentToken(Long.MAX_VALUE))
        assertTrue(nextSubagentToken(42L) > 42L)
    }

    // ---------- dispatch-r4 lane A3：steer 接线的预留缝 ----------

    @Test
    fun `steer：能力位缺失返回 server_no_steer`() {
        assertEquals("server_no_steer", SUBAGENT_NO_STEER_REASON)
        val plan = subagentSteerPlan(null, "run-1", "继续跑")
        assertFalse(plan.ok)
        assertEquals(SUBAGENT_NO_STEER_REASON, plan.reason)
        assertEquals("", plan.path)
        assertEquals("", plan.body)
    }

    @Test
    fun `steer：能力位为空或多余坏值仍返回 server_no_steer`() {
        assertFalse(subagentSteerPlan(emptyList(), "run-1", "继续跑").ok)
        val bad = listOf("", "  ", "subagent-steer-v2", "SUBAGENT_RESUME")
        assertEquals(SUBAGENT_NO_STEER_REASON, subagentSteerPlan(bad, "run-1", "继续跑").reason)
    }

    @Test
    fun `steer：能力位含位才给 POST 计划`() {
        val plan = subagentSteerPlan(listOf("subagent-resume", "subagent-steer"), "run-9", " 换个思路 ")
        assertTrue(plan.ok)
        assertEquals("POST", plan.method)
        assertEquals("/v1/subagents/run-9/steer", plan.path)
        assertEquals("{\"text\":\"换个思路\"}", plan.body)
        assertEquals("", plan.reason)
        // 能力位大小写/空白不影响判定
        assertTrue(subagentSteerPlan(listOf(" Subagent-Steer "), "run-9", "x").ok)
    }

    @Test
    fun `steer：坏入参先于能力位拦（空 runId 或空正文）`() {
        assertEquals("bad_run_id", subagentSteerPlan(listOf("subagent-steer"), null, "x").reason)
        assertEquals("bad_run_id", subagentSteerPlan(listOf("subagent-steer"), "  ", "x").reason)
        assertEquals("empty_text", subagentSteerPlan(listOf("subagent-steer"), "run-1", "   ").reason)
        assertEquals("empty_text", subagentSteerPlan(listOf("subagent-steer"), "run-1", null).reason)
    }

    @Test
    fun `steer：正文里的引号换行被转义（不拼坏 JSON）`() {
        val plan = subagentSteerPlan(listOf("subagent-steer"), "r", "a\"b\nc\\d")
        assertTrue(plan.ok)
        assertEquals("{\"text\":\"a\\\"b\\nc\\\\d\"}", plan.body)
    }


    // ---------- dispatch-r5 lane A1：「＋」面板「子代理」一步直达（TODO-2026-12-13 §0t） ----------

    @Test
    fun `一步直达：有 alive 行就去最新那条（清单顺序 = 服务端 alive 优先 + 最近活动降序）`() {
        // 服务端 compareAgents：alive 在前、组内最近活动降序 ⇒ 第一条 alive = 最新在跑的。
        val plan = subagentEntryPlan(
            listOf(
                run(runId = "a", childSessionId = "child-a", alive = true),
                run(runId = "b", childSessionId = "child-b", alive = true),
                run(runId = "c", childSessionId = "child-c", alive = false),
            )
        )
        assertEquals(SUBAGENT_ENTRY_VIEW, plan.mode)
        assertEquals("a", plan.runId)
    }

    @Test
    fun `一步直达：没有 alive 就取最新一条已完成`() {
        val plan = subagentEntryPlan(
            listOf(
                run(runId = "a", childSessionId = "child-a", alive = false),
                run(runId = "b", childSessionId = "child-b", alive = false),
            )
        )
        assertEquals(SUBAGENT_ENTRY_VIEW, plan.mode)
        assertEquals("a", plan.runId)
    }

    @Test
    fun `一步直达：childSessionId 为空的行跳过（不可点的不许当入口）`() {
        val plan = subagentEntryPlan(
            listOf(
                run(runId = "nochild", childSessionId = null, alive = true),
                run(runId = "b", childSessionId = "child-b", alive = false),
            )
        )
        assertEquals(SUBAGENT_ENTRY_VIEW, plan.mode)
        // 第 0 行虽然 alive，但子会话没落盘 ⇒ 不可点；退到第一条可打开的。
        assertEquals("b", plan.runId)
        // alive 但子会话缺失、且没有别的可开行 ⇒ 只能看列表空态。
        assertEquals(SUBAGENT_ENTRY_LIST, subagentEntryPlan(listOf(run(runId = "x", childSessionId = null))).mode)
    }

    @Test
    fun `一步直达：全空与旧服务端无 agents 都给列表`() {
        assertEquals(SUBAGENT_ENTRY_LIST, subagentEntryPlan(emptyList()).mode)
        assertEquals("", subagentEntryPlan(emptyList()).runId)
        // 旧服务端没有 agents[] ⇒ 调用方拿到的是空表（null 也当空表）。
        assertEquals(SUBAGENT_ENTRY_LIST, subagentEntryPlan(null).mode)
    }

    @Test
    fun `一步直达：runId 空白的行不算可打开`() {
        val plan = subagentEntryPlan(
            listOf(
                run(runId = "", childSessionId = "child-orphan", alive = true),
                run(runId = "  ", childSessionId = "child-orphan2", alive = true),
            )
        )
        assertEquals(SUBAGENT_ENTRY_LIST, plan.mode)
    }

    @Test
    fun `一步直达：坏入参不抛`() {
        val bad = subagentRowOf(null, null, null, null, null, null, null)
        val plan = subagentEntryPlan(listOf(bad))
        assertEquals(SUBAGENT_ENTRY_LIST, plan.mode)
        assertEquals("", plan.runId)
    }

    @Test
    fun `一步直达：单条可打开的行直接进视图`() {
        val plan = subagentEntryPlan(listOf(run(runId = "only", childSessionId = "child-only")))
        assertEquals(SUBAGENT_ENTRY_VIEW, plan.mode)
        assertEquals("only", plan.runId)
    }

    /**
     * 切换仿真（dispatch-r4 §4 机检口径的 JVM 版）：把 VM `showSubagentChild` 里那三件可观测的事
     * （`stopSubagentPoll()` / `subagentViewToken = token` / 起**一条**新循环）搬成一个计数器，
     * 真实的 `subagentChildSwitchPlan` / `nextSubagentToken` 当唯一决策源。
     */
    @Test
    fun `切换仿真：旧定时器被清 新请求只发 1 次 旧回包被世代号挡掉`() {
        class PollSim {
            /** 活着（没被 cancel）的轮询循环：token → 它已经发过的请求数。 */
            val live = mutableMapOf<Long, Int>()
            var generation = 0L
            var cancelCount = 0

            fun open(token: Long) {
                generation = token
                live[token] = 1 // 新循环的第一发 = 一次 GET /history
            }

            fun switch(plan: SubagentChildSwitchPlan?) {
                if (plan == null) return
                cancelCount += live.size // stopSubagentPoll()：旧循环全部 cancel
                live.clear()
                open(plan.token)
            }

            /** 回包落地前的闸门：VM 里的 `token != subagentViewToken` + `childSessionId` 比对。 */
            fun accepts(token: Long, childId: String, currentChildId: String): Boolean =
                token == generation && childId == currentChildId
        }

        val sim = PollSim()
        sim.open(nextSubagentToken(0L))
        assertEquals(1, sim.live.size) // 打开 a：一条轮询

        val plan = subagentChildSwitchPlan(rows(), "b", "a", previousToken = sim.generation)
        sim.switch(plan)

        assertEquals(1, sim.cancelCount) // 旧定时器被清（恰好一条）
        assertEquals(1, sim.live.size) // 仍然只有一条在跑（没有双轮询）
        assertEquals(2L, plan!!.token)
        assertEquals(1, sim.live[plan.token]) // child-b 的 history 只发了一次
        // a 的循环（token 1）晚到的回包不许画进 b 的正文
        assertFalse(sim.accepts(token = 1L, childId = "child-a", currentChildId = "child-b"))
        assertTrue(sim.accepts(token = 2L, childId = "child-b", currentChildId = "child-b"))
        // 再点一次当前行（b）⇒ 不重启轮询，也不多发请求
        assertNull(subagentChildSwitchPlan(rows(), "b", "b", previousToken = sim.generation))
        sim.switch(subagentChildSwitchPlan(rows(), "b", "b", previousToken = sim.generation))
        assertEquals(1, sim.cancelCount)
        assertEquals(1, sim.live[plan.token])
    }
}
