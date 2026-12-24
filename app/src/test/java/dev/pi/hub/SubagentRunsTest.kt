package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        assertEquals(Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.badge", "total" to 3, "running" to 2), subagentBadgeText(runs))
    }

    @Test
    fun `空清单不画徽标`() {
        assertEquals("", subagentBadgeText(emptyList()))
    }

    @Test
    fun `stepCount 负值与缺失都降级成 0`() {
        assertEquals(0, run(stepCount = -3).stepCount)
        assertEquals(0, run(stepCount = null).stepCount)
        assertEquals(Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.steps", "n" to 0), subagentStepText(-3))
        assertEquals(Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.steps", "n" to 4), subagentStepText(4))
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
        assertEquals(ZH_CN.getValue("subagent.labelFallback"), bad.label)
        assertEquals(SUBAGENT_STATE_UNKNOWN, bad.state)
        assertEquals(ZH_CN.getValue("subagent.state.unknown"), subagentStateText(bad.state))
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
        assertEquals(ZH_CN.getValue("subagent.readOnlyNote"), SUBAGENT_READ_ONLY_NOTE)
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
        assertEquals(
            listOf(ZH_CN.getValue("subagent.state.running"), "worker", Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.steps", "n" to 2)).joinToString(" · "),
            subagentMetaText(run(state = "running", stepCount = 2)),
        )
        val noAgent = subagentRowOf("r", "执行体", null, "complete", 0, "c", false)
        assertEquals(
            listOf(ZH_CN.getValue("subagent.state.completed"), Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.steps", "n" to 0)).joinToString(" · "),
            subagentMetaText(noAgent),
        )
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
        assertEquals(ZH_CN.getValue("subagent.blocked.notSaved"), subagentRowBlockedReason(three[2]))
        // 选中态只在清单里还找得到那一行时成立（清单换了就谁也不高亮，不猜第 0 行）
        assertEquals("a", subagentSelectedRunId(three, "a"))
        assertNull(subagentSelectedRunId(three, "gone"))
        assertNull(subagentSelectedRunId(three, null))
    }

    @Test
    fun `切换计划：a→b 给新世代号并指明新子会话`() {
        val plan = subagentChildSwitchPlan(rows(), "b", "a", previousToken = 7L)
        assertTrue(plan.ok)
        assertEquals("", plan.reason)
        assertEquals("b", plan.childRunId)
        assertEquals("child-b", plan.childSessionId)
        assertEquals(8L, plan.token) // 旧 token 7 → 新 8，旧响应晚到会被世代号挡掉
        assertTrue(plan.cancelPoll)
        assertTrue(plan.bumpGeneration)
        assertEquals(0, plan.scrollTop)
        assertTrue(plan.keepParentSession)
    }

    @Test
    fun `切换计划：点当前行返回 null（不重启轮询）`() {
        val plan = subagentChildSwitchPlan(rows(), "a", "a", previousToken = 3L)
        assertFalse(plan.ok)
        assertEquals(SUBAGENT_ALREADY_OPEN_REASON, plan.reason)
        assertEquals("already_open", plan.reason)
        assertEquals(0L, plan.token)
    }

    @Test
    fun `切换计划：空清单（含旧服务端无 agents）返回 null`() {
        val noRows = subagentChildSwitchPlan(emptyList(), "b", "a", previousToken = 1L)
        assertFalse(noRows.ok)
        assertEquals(SUBAGENT_NO_SUBAGENTS_REASON, noRows.reason)
        assertEquals("no_subagents", noRows.reason)
        // 判定顺序与 web 一致：runId 空白先于空清单
        assertEquals("unknown_run", subagentChildSwitchPlan(emptyList(), null, null, previousToken = 0L).reason)
    }

    @Test
    fun `切换计划：childSessionId 缺失的行不可切`() {
        val blocked = subagentChildSwitchPlan(rows(), "c", "a", previousToken = 2L)
        assertFalse(blocked.ok)
        assertEquals(SUBAGENT_NO_CHILD_SESSION_REASON, blocked.reason)
        assertEquals("no_child_session", blocked.reason)
        val blank = listOf(run(runId = "d", childSessionId = "   "))
        assertEquals("no_child_session", subagentChildSwitchPlan(blank, "d", "a", previousToken = 2L).reason)
    }

    @Test
    fun `切换计划：坏入参不抛且一律不切`() {
        val three = rows()
        assertEquals("unknown_run", subagentChildSwitchPlan(three, null, "a", previousToken = 0L).reason)
        assertEquals("unknown_run", subagentChildSwitchPlan(three, "   ", "a", previousToken = 0L).reason)
        assertEquals("unknown_run", subagentChildSwitchPlan(three, "不存在的行", "a", previousToken = 0L).reason)
    }

    @Test
    fun `世代号只增：负数与溢出都回到 1`() {
        assertEquals(1L, nextSubagentToken(0L))
        assertEquals(2L, nextSubagentToken(1L))
        assertEquals(1L, nextSubagentToken(-5L))
        assertEquals(1L, nextSubagentToken(Long.MAX_VALUE))
        assertTrue(nextSubagentToken(42L) > 42L)
    }

    // ---------- dispatch-r6 lane A2：steer 启用（caps 三形状 × 五码文案 + 路径拼写 + 防连点） ----------

    @Test
    fun `steer：能力位缺失返回 server_no_steer`() {
        assertEquals("server_no_steer", SUBAGENT_NO_STEER_REASON)
        val plan = subagentSteerPlan(null, "run-1", "sess-1", "继续跑")
        assertFalse(plan.ok)
        assertEquals(SUBAGENT_NO_STEER_REASON, plan.reason)
        assertEquals("", plan.path)
    }

    @Test
    fun `steer：能力位为空或多余坏值仍返回 server_no_steer`() {
        assertFalse(subagentSteerPlan(emptyList(), "run-1", "sess-1", "继续跑").ok)
        val bad = listOf("", "  ", "subagent-steer-v2", "SUBAGENT_RESUME")
        assertEquals(SUBAGENT_NO_STEER_REASON, subagentSteerPlan(bad, "run-1", "sess-1", "继续跑").reason)
    }

    @Test
    fun `steer：能力位含位才给 POST 计划`() {
        val plan = subagentSteerPlan(listOf("subagent-resume", "subagent-steer"), "run-9", "sess-1", " 换个思路 ")
        assertTrue(plan.ok)
        assertEquals("POST", plan.method)
        assertEquals("/v1/subagents/run-9/steer", plan.path)
        assertEquals("", plan.reason)
        assertEquals(mapOf("session" to "sess-1", "text" to "换个思路"), plan.body)
        // 与 web hasSteerCapability 同口径：能力位精确匹配（大小写/空白不认）
        assertFalse(subagentSteerPlan(listOf(" Subagent-Steer "), "run-9", "sess-1", "x").ok)
        assertEquals(SUBAGENT_NO_STEER_REASON, subagentSteerPlan(listOf(" Subagent-Steer "), "run-9", "sess-1", "x").reason)
    }

    @Test
    fun `steer：判定顺序与 web 一致（能力位→steerable→runId→session→text）`() {
        val caps = listOf("subagent-steer")
        // 能力位先于坏入参：缺 caps + 全空 ⇒ server_no_steer（与 web 同结果）
        assertEquals(SUBAGENT_NO_STEER_REASON, subagentSteerPlan(null, null, null, null).reason)
        // steerable 先于 runId/session/text
        assertEquals(
            SUBAGENT_NOT_STEERABLE_REASON,
            subagentSteerPlan(caps, null, null, null, steerable = false).reason,
        )
        // runId 先于 session/text
        assertEquals("unknown_run", subagentSteerPlan(caps, null, "sess-1", "x").reason)
        assertEquals("unknown_run", subagentSteerPlan(caps, "  ", "sess-1", "x").reason)
        assertEquals("unknown_run", subagentSteerPlan(caps, "  ", null, null).reason)
        // session 先于 text
        assertEquals("invalid_session", subagentSteerPlan(caps, "run-1", "  ", "x").reason)
        assertEquals("invalid_session", subagentSteerPlan(caps, "run-1", "  ", "   ").reason)
        assertEquals("invalid_session", subagentSteerPlan(caps, "run-1", null, null).reason)
        assertEquals("empty_text", subagentSteerPlan(caps, "run-1", "sess-1", "   ").reason)
        assertEquals("empty_text", subagentSteerPlan(caps, "run-1", "sess-1", null).reason)
    }

    /** 路径只有一处拼写（`Api.kt#steerSubagent` 用的就是它）；旧的 `plan.body` 手拼 JSON 已删。 */
    @Test
    fun `steer 路径：唯一拼写 POST 斜杠 v1 斜杠 subagents 斜杠 runId 斜杠 steer`() {
        assertEquals("/v1/subagents", SUBAGENT_STEER_PATH_PREFIX)
        assertEquals("/v1/subagents/run-1/steer", subagentSteerPath("run-1"))
        assertEquals(subagentSteerPath("abc"), subagentSteerPlan(listOf("subagent-steer"), "abc", "s", "t").path)
    }

    // caps 三形状（缺字段 = null / 空数组 / 含位）⇒ 入口可用性
    @Test
    fun `steer UI：caps 缺字段保持 disabled 且文案是服务端未接线`() {
        assertFalse(subagentSteerAvailable(null))
        val ui = subagentSteerUi(null)
        assertFalse(ui.enabled)
        assertEquals(ZH_CN.getValue("error.server_no_steer"), ui.note)
        assertEquals("", ui.placeholder)
        assertEquals("", ui.sendLabel)
    }

    @Test
    fun `steer UI：caps 空数组同样保持 disabled`() {
        assertFalse(subagentSteerAvailable(emptyList()))
        val ui = subagentSteerUi(emptyList())
        assertFalse(ui.enabled)
        assertEquals(ZH_CN.getValue("error.server_no_steer"), ui.note)
        // 有别的能力位但没有 subagent-steer ⇒ 仍 disabled（不按「数组非空」放行）
        assertFalse(subagentSteerUi(listOf("subagent-resume", "subagent-list")).enabled)
    }

    @Test
    fun `steer UI：caps 含位才可用并给占位与发送键文案`() {
        val caps = listOf("subagent-resume", SUBAGENT_STEER_CAPABILITY)
        assertTrue(subagentSteerAvailable(caps))
        val ui = subagentSteerUi(caps)
        assertTrue(ui.enabled)
        assertEquals(ZH_CN.getValue("subagent.steer.placeholder"), ui.placeholder)
        assertEquals(ZH_CN.getValue("common.send"), ui.sendLabel)
        assertEquals("", ui.note)
    }

    // HTTP 状态（+ error.code）⇒ 行内文案（§2.3 五个码 + 兜底）
    @Test
    fun `steer 文案：202 已发送且清空输入`() {
        val reply = subagentSteerReply(202)
        assertTrue(reply.ok)
        assertEquals("subagent.steer.sent", reply.key)
        assertEquals(ZH_CN.getValue("subagent.steer.sent"), reply.text)
        assertTrue(reply.clearInput)
        assertFalse(reply.dropCapability)
        // 成功判据与 web 一致：只有 202 算成功；200/204 落表外通用失败
        for (status in listOf(200, 204)) {
            val other = subagentSteerReply(status)
            assertFalse(other.ok)
            assertFalse(other.clearInput)
            assertEquals("subagent.steer.httpError", other.key)
        }
    }

    @Test
    fun `steer 文案：409 not_alive 说这个子代理已经结束了`() {
        val reply = subagentSteerReply(409, "not_alive")
        assertFalse(reply.ok)
        assertEquals("subagent.steer.notAlive", reply.key)
        assertEquals(ZH_CN.getValue("error.not_alive"), ZH_CN.getValue("subagent.steer.notAlive"))
        assertEquals(ZH_CN.getValue("error.not_alive"), reply.text)
        assertFalse(reply.clearInput) // 草稿留着，用户可复制
        assertFalse(reply.dropCapability)
    }

    @Test
    fun `steer 文案：409 server_no_steer 退回 disabled`() {
        val reply = subagentSteerReply(409, SUBAGENT_NO_STEER_REASON)
        assertFalse(reply.ok)
        assertEquals("subagent.steer.disabled", reply.key)
        assertEquals(SUBAGENT_STEER_DISABLED_TEXT, reply.text)
        assertTrue(reply.dropCapability) // VM 拿到后清空 caps ⇒ 入口退回 disabled
        assertFalse(reply.clearInput)
    }

    @Test
    fun `steer 文案：400 invalid_text 内容不能为空`() {
        val reply = subagentSteerReply(400, "invalid_text")
        assertEquals("subagent.steer.invalidText", reply.key)
        assertEquals(ZH_CN.getValue("error.invalid_text"), ZH_CN.getValue("subagent.steer.invalidText"))
        assertEquals(ZH_CN.getValue("error.invalid_text"), reply.text)
        assertFalse(reply.ok)
    }

    @Test
    fun `steer 文案：404 unknown_run 找不到这个子代理 run`() {
        val reply = subagentSteerReply(404, "unknown_run")
        assertEquals("subagent.steer.unknownRun", reply.key)
        assertEquals(ZH_CN.getValue("error.unknown_run"), ZH_CN.getValue("subagent.steer.unknownRun"))
        assertEquals(ZH_CN.getValue("error.unknown_run"), reply.text)
        assertFalse(reply.ok)
    }

    @Test
    fun `steer 文案：其它码与断网兜底带状态码`() {
        val noCode = subagentSteerReply(500)
        assertEquals("subagent.steer.httpError", noCode.key)
        assertFalse(noCode.ok)
        assertEquals(Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.steer.httpError", "status" to 500), noCode.text)
        val withCode = subagentSteerReply(502, "upstream_error")
        assertEquals("subagent.steer.httpErrorCode", withCode.key)
        assertEquals("upstream_error", withCode.code)
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.steer.httpErrorCode", "status" to 502, "code" to "upstream_error"),
            withCode.text,
        )
        val net = subagentSteerReply(0)
        assertEquals("subagent.steer.network", net.key)
        assertEquals(ZH_CN.getValue("subagent.steer.network"), net.text)
        assertEquals("subagent.steer.network", subagentSteerReply(0, "boom").key)
        assertEquals("boom", subagentSteerReply(0, "boom").code)
        // 表内码的文案互不相同（表不许退化成一句通用话）
        val five = listOf(
            subagentSteerReply(202).text,
            subagentSteerReply(409, "not_alive").text,
            subagentSteerReply(409, SUBAGENT_NO_STEER_REASON).text,
            subagentSteerReply(400, "invalid_text").text,
            subagentSteerReply(404, "unknown_run").text,
        )
        assertEquals(five.size, five.toSet().size)
    }

    /**
     * 防连点仿真：照 `AppViewModel#sendSubagentSteer` 的**两道闸**顺序（`steerSending` 早退 →
     * [subagentSteerPlan] 闸门）搬成一个计数器，纯函数当唯一决策源。
     */
    @Test
    fun `steer 防连点：sending 期间连点只发一次 POST`() {
        class SteerSim(private val caps: List<String>?) {
            var sending = false
            val posts = mutableListOf<String>()

            fun tap(draft: String): Boolean {
                if (sending) return false
                val plan = subagentSteerPlan(caps, "run-1", "sess-1", draft)
                if (!plan.ok) return false
                sending = true
                posts += "${plan.method} ${plan.path}"
                return true
            }

            fun land() {
                sending = false
            }
        }

        val sim = SteerSim(listOf(SUBAGENT_STEER_CAPABILITY))
        assertTrue(sim.tap("再补一句"))
        assertFalse(sim.tap("再补一句")) // 连点第二下：在飞，丢掉
        assertFalse(sim.tap("第三下"))
        assertEquals(1, sim.posts.size)
        assertEquals("POST ${subagentSteerPath("run-1")}", sim.posts[0])
        sim.land()
        assertTrue(sim.tap("下一句")) // 回包之后才允许下一条
        assertEquals(2, sim.posts.size)

        val off = SteerSim(null) // 没能力位：点了也不发（不猜端点）
        assertFalse(off.tap("再补一句"))
        assertTrue(off.posts.isEmpty())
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

            fun switch(plan: SubagentChildSwitchPlan) {
                if (!plan.ok) return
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
        assertTrue(plan.ok)
        sim.switch(plan)

        assertEquals(1, sim.cancelCount) // 旧定时器被清（恰好一条）
        assertEquals(1, sim.live.size) // 仍然只有一条在跑（没有双轮询）
        assertEquals(2L, plan.token)
        assertEquals(1, sim.live[plan.token]) // child-b 的 history 只发了一次
        // a 的循环（token 1）晚到的回包不许画进 b 的正文
        assertFalse(sim.accepts(token = 1L, childId = "child-a", currentChildId = "child-b"))
        assertTrue(sim.accepts(token = 2L, childId = "child-b", currentChildId = "child-b"))
        // 再点一次当前行（b）⇒ 不重启轮询，也不多发请求
        val reopened = subagentChildSwitchPlan(rows(), "b", "b", previousToken = sim.generation)
        assertFalse(reopened.ok)
        assertEquals("already_open", reopened.reason)
        sim.switch(reopened)
        assertEquals(1, sim.cancelCount)
        assertEquals(1, sim.live[plan.token])
    }

    // ---------- dispatch-r15 A-SUB：404 友好化纯函数判据（审计 §4 T5） ----------

    @Test
    fun `404 未落盘子会话给友好文案 其它状态给带码通用文案`() {
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        assertEquals(ZH_CN.getValue("subagent.child.notPersisted"), subagentNotFoundText(404))
        val generic = subagentNotFoundText(500)
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.child.loadFailed", "message" to "HTTP 500"),
            generic,
        )
        assertTrue(generic.contains("500"))
        assertTrue(subagentNotFoundText(null).contains("0"))
    }

    @Test
    fun `错误文案辨认状态码 unknown session 按404`() {
        assertEquals(404, subagentErrorStatus("unknown session child-1"))
        assertEquals(404, subagentErrorStatus("HTTP 404"))
        assertEquals(500, subagentErrorStatus("HTTP 500"))
        assertNull(subagentErrorStatus("boom"))
        assertNull(subagentErrorStatus(""))
        assertNull(subagentErrorStatus(null))
    }

    @Test
    fun `阴性控制_404分支删掉必红`() {
        // 旧形状（直出 err.message，不把 404 当成未落盘）⇒ 404 与 500 文案同形 ⇒ 必红
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        assertNotEquals(subagentNotFoundText(404), subagentNotFoundText(500))
        assertEquals(ZH_CN.getValue("subagent.child.notPersisted"), subagentNotFoundText(404))
    }

    // ---------- 交接后旧会话的 run：可见但 steerable=false（当前会话不能继续指挥） ----------

    @Test
    fun `steer：run steerable=false 时计划拒绝 not_steerable，旧服务端缺字段保持可发`() {
        val caps = listOf(SUBAGENT_STEER_CAPABILITY)
        val blocked = subagentSteerPlan(caps, "run-1", "sess-B", "继续跑", steerable = false)
        assertFalse(blocked.ok)
        assertEquals(SUBAGENT_NOT_STEERABLE_REASON, blocked.reason)
        assertEquals("not_steerable", blocked.reason)
        // 直接拥有（true）与旧服务端（缺字段 = null）都保持原行为
        assertTrue(subagentSteerPlan(caps, "run-1", "sess-B", "继续跑", steerable = true).ok)
        assertTrue(subagentSteerPlan(caps, "run-1", "sess-B", "继续跑").ok)
        assertTrue(subagentSteerPlan(caps, "run-1", "sess-B", "继续跑", steerable = null).ok)
    }

    @Test
    fun `steer UI：run steerable=false 禁用并提示旧会话，旧服务端缺字段保持可用`() {
        val caps = listOf(SUBAGENT_STEER_CAPABILITY)
        val inherited = subagentSteerUi(caps, steerable = false)
        assertFalse(inherited.enabled)
        assertEquals(ZH_CN.getValue("subagent.steer.notSteerable"), inherited.note)
        assertNotEquals(ZH_CN.getValue("error.server_no_steer"), inherited.note)
        assertEquals("", inherited.placeholder)
        assertEquals("", inherited.sendLabel)
        // 直接拥有 / 旧服务端缺字段（null）仍按 caps 可用
        assertTrue(subagentSteerUi(caps, steerable = true).enabled)
        assertTrue(subagentSteerUi(caps, steerable = null).enabled)
        assertTrue(subagentSteerUi(caps).enabled)
    }

    @Test
    fun `steer 文案：409 not_steerable 提示旧会话不能指挥`() {
        val reply = subagentSteerReply(409, SUBAGENT_NOT_STEERABLE_REASON)
        assertFalse(reply.ok)
        assertEquals("subagent.steer.notSteerable", reply.key)
        assertEquals(ZH_CN.getValue("subagent.steer.notSteerable"), reply.text)
        assertEquals("该子代理属于已交接的旧会话，当前会话不能继续指挥", reply.text)
        assertFalse(reply.clearInput)
        assertFalse(reply.dropCapability)
        // 不与其它失败码文案退化成同一句
        assertNotEquals(subagentSteerReply(409, "not_alive").text, reply.text)
        assertNotEquals(subagentSteerReply(409, SUBAGENT_NO_STEER_REASON).text, reply.text)
    }

    @Test
    fun `steer：清单按 runId 取 steerable，缺行或缺字段给 null`() {
        val owned = subagentRowOf("run-owned", "自有", "worker", "running", 1, "child-1", true, steerable = true)
        val inherited = subagentRowOf("run-old", "旧会话", "worker", "running", 1, "child-2", true, steerable = false)
        val legacy = subagentRowOf("run-legacy", "旧服务端", "worker", "running", 1, "child-3", true)
        val runs = listOf(owned, inherited, legacy)
        assertEquals(true, subagentRunSteerable(runs, "run-owned"))
        assertEquals(false, subagentRunSteerable(runs, "run-old"))
        assertNull(subagentRunSteerable(runs, "run-legacy"))
        assertNull(subagentRunSteerable(runs, "run-missing"))
        assertNull(subagentRunSteerable(runs, null))
        assertEquals(false, inherited.steerable)
        assertNull(legacy.steerable)
    }
}
