package dev.pi.hub

import org.json.JSONArray
import org.json.JSONObject

/**
 * 子代理可见性（dispatch-r2 lane A1；与 hub v0.36.0 / web `model.js#subagentRow` + `web/subagent.js` 同口径）。
 *
 * 服务端契约（只增字段）：会话 detail / `GET /v1/subagents?session=<id>&agents=1` 的 `agents[]` 带
 * `childSessionId`（解析不到子会话文件时是 `null`）与 `stepCount`；子会话 detail 回 `readOnly:true`，
 * 子会话的写路径一律 409 `read_only_session`（客户端连试都不试）。
 *
 * 这里只放**纯函数**：解析/降级/徽标文案/轮询开关/只读提示。网络与 UI 副作用在
 * `Api.kt#subagents`、`ViewModel` 与 `SubagentUi.kt`。单测（[SubagentRunsTest]）不碰 `JSONObject`
 * ——本仓单测没开 `isReturnDefaultValues`，org.json 是抛异常的真桩，所以入参一律摊成 Kotlin 基础类型。
 */

/** 徽标/面板默认取多少行（服务端 `limit`）。 */
const val SUBAGENT_PANEL_LIMIT = 50

/** 子会话历史一次拉多少条（子代理一轮对话通常远小于这个数，与 web 的 `CHILD_HISTORY_LIMIT` 同值）。 */
const val SUBAGENT_HISTORY_LIMIT = 100

/** 子会话内容轮询间隔（PLAN dispatch-r2 §2 L1-A1 冻结值 2 s）；子会话**不开** SSE。 */
const val SUBAGENT_POLL_MS = 2000L

/** 只读页唯一提示（criterion ③）。 */
const val SUBAGENT_READ_ONLY_NOTE = "只读：子代理会话"

/** `state` 缺失/非字符串时的降级值（服务端 `runState()` 也把不认识的值降级成它）。 */
const val SUBAGENT_STATE_UNKNOWN = "unknown"

/** `agents[]` 的一项 = 面板一行 + 徽标计数的一票。 */
data class SubagentRun(
    val runId: String,
    /** label → agent → 短 runId 的兜底链（服务端 label 可能为空）。 */
    val label: String,
    val agent: String,
    /** 原始 `state`；坏值降级成 [SUBAGENT_STATE_UNKNOWN]（文案走 [subagentStateText]）。 */
    val state: String,
    /** `steps.length`；缺失/负数/坏值一律 0（不许拿负值减）。 */
    val stepCount: Int,
    /** 非空 = 这一行能点开只读会话页（服务端解析不到子会话文件时是 `null`，客户端不猜）。 */
    val childSessionId: String?,
    /** `.active-runs` 还挂着 marker 且没判死 = 「在跑」（与服务端 `active` 计数同一判据）。 */
    val alive: Boolean,
)

/**
 * 已打开的子代理只读会话页（criterion ②③）。
 *
 * 与主聊天完全隔离：自己的 [messages] / [loading] / [error]，**不**进 `UiState.messages`，
 * 也不碰 `UiState.marks`（刻度）与 `currentId`（`state.sessionId`）——切了会话不会打断父会话的流。
 */
data class SubagentChildView(
    val childSessionId: String,
    /** 归属父会话：父会话换了就收掉这一层（与 web `subagent.js#syncChildSession` 同口径）。 */
    val parentSessionId: String,
    val title: String,
    /** 页头 meta：`agent · 状态 · N 步`（空字段自动省略）。 */
    val meta: String,
    /** 还活着 ⇒ 每 2 s 拉一次 history；跑完了只拉第一屏，不再轮询。 */
    val alive: Boolean,
    /** 只读提示（[subagentReadOnlyNote]）；空串 = 不挂提示行。 */
    val note: String,
    val messages: List<ChatMessage> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    /** 正文画的是哪一行（视图内列表的选中态 = 这个 runId；dispatch-r4 lane A3）。 */
    val runId: String = "",
    /**
     * 这一层正文的世代号：打开/切换/关闭都 +1（见 [nextSubagentToken]）。
     * 旧世代晚到的 history 回包一律丢弃，不许画进新行；UI 也拿它当「滚回顶部」的触发键。
     */
    val token: Long = 0L,
)

/** `agents[]` 一项 → [SubagentRun]（纯函数：所有降级都在这里，调用方不做判空）。 */
fun subagentRowOf(
    runId: String?,
    label: String?,
    agent: String?,
    state: String?,
    stepCount: Int?,
    childSessionId: String?,
    alive: Boolean?,
): SubagentRun {
    val id = runId?.trim().orEmpty()
    val agentName = agent?.trim().orEmpty()
    val labelText = label?.trim()?.takeIf { it.isNotEmpty() }
        ?: agentName.ifEmpty { subagentShortId(id) }
    return SubagentRun(
        runId = id,
        label = labelText.ifEmpty { "子代理" },
        agent = agentName,
        state = state?.trim()?.takeIf { it.isNotEmpty() } ?: SUBAGENT_STATE_UNKNOWN,
        stepCount = (stepCount ?: 0).coerceAtLeast(0),
        childSessionId = childSessionId?.trim()?.takeIf { it.isNotEmpty() },
        alive = alive == true,
    )
}

/** `runId` 的前 8 位（没有 label/agent 时的行标题兜底）。 */
fun subagentShortId(runId: String): String =
    if (runId.isBlank()) "" else runId.take(8)

/** 状态 → 中文文案（面板行/页头共用；未知状态照样可读，不显示生英文）。 */
fun subagentStateText(state: String): String = when (state.trim().lowercase()) {
    "running", "active" -> "运行中"
    "complete", "completed", "done" -> "已完成"
    "partial" -> "部分完成"
    "failed", "error" -> "失败"
    "rejected" -> "已拒绝"
    "stopped", "cancelled", "canceled" -> "已停止"
    else -> "状态未知"
}

/** 步数文案（负值/缺失已由 [subagentRowOf] 降到 0）。 */
fun subagentStepText(stepCount: Int?): String = "${(stepCount ?: 0).coerceAtLeast(0)} 步"

/** 面板行副标题：`状态 · agent · N 步`，空字段自动省略。 */
fun subagentMetaText(run: SubagentRun): String = buildList {
    add(subagentStateText(run.state))
    if (run.agent.isNotBlank()) add(run.agent)
    add(subagentStepText(run.stepCount))
}.joinToString(" · ")

/** 这一行能不能点开只读会话页（服务端解析不到子会话文件 ⇒ 不能点，不是「点了再报错」）。 */
fun subagentRowOpenable(run: SubagentRun): Boolean = !run.childSessionId.isNullOrBlank()

/**
 * 徽标文案（criterion ①）：`子代理 N 个（在跑 k）`。
 *
 * `N` = 本会话子代理 run 数，`k` = 其中 [SubagentRun.alive] 的（= 服务端 `active`）。
 * 空清单 / 旧服务端没有 `agents[]` / 字段全缺 ⇒ 空串，调用方据此**隐藏**徽标（不画「0 个」）。
 */
fun subagentBadgeText(runs: List<SubagentRun>): String {
    if (runs.isEmpty()) return ""
    val running = runs.count { it.alive }
    return "子代理 ${runs.size} 个（在跑 $running）"
}

/**
 * 只读页提示（criterion ③）：子代理会话**一律**只读 —— `readOnly:true` 与旧 hub 缺这个字段（`null`）
 * 都给同一句；只有显式 `false`（不是子会话）才返回空串。写操作（发送/停止/排队）根本不在只读页里，
 * 这条只决定提示行（结构上少入口，比 disabled 更难破）。
 */
fun subagentReadOnlyNote(readOnly: Boolean? = null): String =
    if (readOnly == false) "" else SUBAGENT_READ_ONLY_NOTE

/** 只读页还该留着吗：层开着、父会话没换（用户在别处切了会话就收掉，与 web 同口径）。 */
fun subagentChildAttached(open: Boolean, parentSessionId: String?, currentSessionId: String?): Boolean =
    open && !parentSessionId.isNullOrBlank() && parentSessionId == currentSessionId

/**
 * 轮询开关判定（criterion ②）：只有「层还该留着 + run 还活着」才给 2 s；否则 `null` = 停。
 * 子会话**不开** SSE：内容推进只靠这条 history 轮询。
 */
fun subagentPollIntervalMs(attached: Boolean, alive: Boolean): Long? =
    if (attached && alive) SUBAGENT_POLL_MS else null

/**
 * 历史指纹（纯函数）：条数 + 最后一条原文。相同 ⇒ 不重建列表（每 2 s 整块重画会把用户正在读的
 * 正文掀掉），与 web `subagent.js#loadHistory` 的 signature 同口径。
 */
fun subagentHistorySignature(raw: List<String>): String =
    if (raw.isEmpty()) "0:" else "${raw.size}:${raw.last()}"

/** 「＋」面板「子代理」行的去向：直接看只读会话页（`view`）或先开列表覆盖层（`list`）。 */
const val SUBAGENT_ENTRY_VIEW = "view"
const val SUBAGENT_ENTRY_LIST = "list"

/** [subagentEntryPlan] 的返回：`mode` = [SUBAGENT_ENTRY_VIEW] 时 [runId] 非空。 */
data class SubagentEntryPlan(val mode: String, val runId: String = "")

/**
 * 「＋」面板「子代理」点下去往哪里走（dispatch-r5 lane A1，`TODO-2026-12-13 §0t`）：
 * 有能打开的 run ⇒ 直接进只读会话页（[SUBAGENT_ENTRY_VIEW]），一个都没有 ⇒ 列表覆盖层（[SUBAGENT_ENTRY_LIST]，
 * 空态/旧服务端仍看得见）。省掉「先开列表再多点一次」那一跳。
 *
 * 「最新」= **清单顺序**：服务端按 `compareAgents` 排（`alive` 优先 + 最近活动降序 + runId 定序），
 * 所以「第一条 childSessionId 非空的 alive」就是最新在跑的；没有 alive 时取「第一条 childSessionId 非空的」。
 * `childSessionId` 为空的 run（服务端解析不到子会话文件）不可点，直接跳过。
 * 入参 `null` / 空清单 / 字段坏 ⇒ 一律 [SUBAGENT_ENTRY_LIST]，不抛。
 */
fun subagentEntryPlan(runs: List<SubagentRun>?): SubagentEntryPlan {
    val openable = runs.orEmpty().filter { run ->
        run.runId.isNotBlank() && !run.childSessionId.isNullOrBlank()
    }
    val target = openable.firstOrNull { it.alive } ?: openable.firstOrNull()
    return if (target == null) {
        SubagentEntryPlan(SUBAGENT_ENTRY_LIST)
    } else {
        SubagentEntryPlan(SUBAGENT_ENTRY_VIEW, target.runId)
    }
}

// ---------- dispatch-r4 lane A3：子代理视图内 a→b 就地切换 ----------

/**
 * 视图内一行能不能点（PLAN dispatch-r4 §2.1 的列表三态）：
 * 正文就是这一行 ⇒ [SELECTED]（点它不动、也不重启轮询）；能开子会话 ⇒ [SWITCHABLE]；其余 [BLOCKED]。
 */
enum class SubagentRowPick { SELECTED, SWITCHABLE, BLOCKED }

fun subagentRowPick(run: SubagentRun, selectedRunId: String?): SubagentRowPick {
    val selected = selectedRunId?.trim().orEmpty()
    if (selected.isNotEmpty() && run.runId == selected) return SubagentRowPick.SELECTED
    return if (subagentRowOpenable(run)) SubagentRowPick.SWITCHABLE else SubagentRowPick.BLOCKED
}

/** 列表里哪一行是选中态：显式选中的**还在清单里**才算（清单换了就谁也不高亮，不猜第 0 行）。 */
fun subagentSelectedRunId(runs: List<SubagentRun>, selectedRunId: String?): String? {
    val id = selectedRunId?.trim().orEmpty()
    if (id.isEmpty()) return null
    return id.takeIf { runs.any { run -> run.runId == id } }
}

/** 置灰行的原因（可点的行返回空串，UI 据此不挂尾巴）。 */
fun subagentRowBlockedReason(run: SubagentRun): String =
    if (subagentRowOpenable(run)) "" else "子会话未落盘"

/** 一次「就地换正文」的执行单：换到哪一行 + 新世代号（取消旧轮询是调用方的固定动作）。 */
data class SubagentChildSwitchPlan(
    val runId: String,
    val childSessionId: String,
    val token: Long,
)

/**
 * 列表点一行 → 就地换正文的计划（dispatch-r4 §2.2）。`null` = **什么都不做**（不重进视图、不重启轮询）：
 *
 * - 清单为空（含旧服务端没有 `agents[]`）：没有可切换的行；
 * - `runId` 空白 / 不在清单里 / 这一行的 `childSessionId` 缺失（解析不到子会话文件）：不可切；
 * - 点的就是当前选中的那一行：不重启轮询（否则每点一下都多发一次 history）。
 *
 * 给非 `null` 时调用方必须：`stopSubagentPoll()` → `subagentViewToken = plan.token` → 换正文。
 * 世代号只增（[nextSubagentToken]），旧回包的 `takeIf { token == subagentViewToken }` 就永远不过。
 */
fun subagentChildSwitchPlan(
    runs: List<SubagentRun>,
    runId: String?,
    selectedRunId: String?,
    previousToken: Long,
): SubagentChildSwitchPlan? {
    if (runs.isEmpty()) return null
    val id = runId?.trim().orEmpty()
    if (id.isEmpty()) return null
    if (id == selectedRunId?.trim()) return null
    val row = runs.firstOrNull { it.runId == id } ?: return null
    val child = row.childSessionId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return SubagentChildSwitchPlan(runId = id, childSessionId = child, token = nextSubagentToken(previousToken))
}

/** 世代号递增：负数/`Long.MAX_VALUE` 溢出都回到 1（绝不与旧世代相同，旧回包不会被认成新回包）。 */
fun nextSubagentToken(previousToken: Long): Long {
    val next = previousToken + 1L
    return if (next <= 0L) 1L else next
}

// ---------- dispatch-r4 lane A3：steer 接线的预留缝（服务端未接线） ----------

/** 服务端能力位（后续 lane 在 `/v1/health` 或 `/v1/subagents` 的 `caps` 里声明它）。 */
const val SUBAGENT_STEER_CAPABILITY = "subagent-steer"

/** 建议契约的路径前缀（PLAN dispatch-r4 §3.3）：`POST /v1/subagents/:runId/steer {text}` → 202。 */
const val SUBAGENT_STEER_PATH_PREFIX = "/v1/subagents"

/** 能力位缺失时的拒绝理由（纯函数与 UI 文案共用同一拼写）。 */
const val SUBAGENT_NO_STEER_REASON = "server_no_steer"

/** UI 上那个可见但禁用的 steer 入口的说明文案。 */
const val SUBAGENT_STEER_DISABLED_TEXT = "服务端未接线"

/** steer 请求计划：`ok = true` 才有 [method]/[path]/[body]，否则只看 [reason]。 */
data class SubagentSteerPlan(
    val ok: Boolean,
    val method: String = "",
    val path: String = "",
    val body: String = "",
    val reason: String = "",
)

/**
 * `{capabilities, runId, text}` → steer 请求计划（dispatch-r4 §3.1）。**本轮不发任何请求**：
 * 这是将来接线的唯一出口，只有服务端在能力位里声明了 [SUBAGENT_STEER_CAPABILITY] 才会给出带 path 的 plan，
 * 否则一律 `ok = false, reason = "server_no_steer"`（客户端不猜端点、不伪造语义）。
 */
fun subagentSteerPlan(capabilities: List<String>?, runId: String?, text: String?): SubagentSteerPlan {
    val id = runId?.trim().orEmpty()
    val body = text?.trim().orEmpty()
    if (id.isEmpty()) return SubagentSteerPlan(ok = false, reason = "bad_run_id")
    if (body.isEmpty()) return SubagentSteerPlan(ok = false, reason = "empty_text")
    val caps = capabilities.orEmpty().map { it.trim().lowercase() }
    if (SUBAGENT_STEER_CAPABILITY !in caps) {
        return SubagentSteerPlan(ok = false, reason = SUBAGENT_NO_STEER_REASON)
    }
    return SubagentSteerPlan(
        ok = true,
        method = "POST",
        path = "$SUBAGENT_STEER_PATH_PREFIX/$id/steer",
        body = "{\"text\":${subagentJsonString(body)}}",
    )
}

/** 最小 JSON 字符串转义（纯函数：单测不碰 org.json 的真桩，见文件头注释）。 */
private fun subagentJsonString(text: String): String = buildString(text.length + 8) {
    append('"')
    for (ch in text) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch < ' ') append("\\u" + ch.code.toString(16).padStart(4, '0')) else append(ch)
        }
    }
    append('"')
}

/** `GET /v1/subagents?...&agents=1` 的 `agents[]` → 行清单（坏元素跳过，不抛）。 */
fun subagentRuns(agents: JSONArray?): List<SubagentRun> {
    if (agents == null) return emptyList()
    val out = ArrayList<SubagentRun>(agents.length())
    for (i in 0 until agents.length()) {
        val o = agents.optJSONObject(i) ?: continue
        out += subagentRowOf(
            runId = o.textOrNull("runId"),
            label = o.textOrNull("label"),
            agent = o.textOrNull("agent"),
            state = o.textOrNull("state"),
            stepCount = o.intOrNull("stepCount"),
            childSessionId = o.textOrNull("childSessionId"),
            alive = if (o.has("alive") && !o.isNull("alive")) o.optBoolean("alive", false) else null,
        )
    }
    return out
}

/** 只取非空字符串字段；缺失 / `null` / 非字符串一律 `null`（不把 `"null"` 当标题）。 */
private fun JSONObject.textOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val raw = optString(key, "")
    return raw.takeIf { it.isNotBlank() }
}

/** 只取真数字字段；缺失 / `null` / 非数字一律 `null`（交给 [subagentRowOf] 降级成 0）。 */
private fun JSONObject.intOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    val any = opt(key)
    if (any !is Number) return null
    return any.toInt()
}
