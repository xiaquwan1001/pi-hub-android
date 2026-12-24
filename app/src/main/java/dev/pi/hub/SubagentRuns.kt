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

/** 只读页唯一提示（criterion ③）；文案进 [Strings] 键表（`subagent.readOnlyNote`，旧常量名保留作别名）。 */
val SUBAGENT_READ_ONLY_NOTE: String get() = Strings.t("subagent.readOnlyNote")

/** `state` 缺失/非字符串时的降级值（服务端 `runState()` 也把不认识的值降级成它）。 */
const val SUBAGENT_STATE_UNKNOWN = "unknown"

/**
 * `GET /v1/subagents?...&agents=1` 的一份快照：`agents[]` 的行清单 + `caps[]` 能力位（dispatch-r6 §2.2）。
 * 两者必须同源一次读出 —— steer 入口的可用性只由这份 `caps` 决定。
 */
data class SubagentListing(
    val runs: List<SubagentRun> = emptyList(),
    /** 旧服务端缺 `caps` 字段 ⇒ 空表（⇒ steer 入口 disabled）。 */
    val caps: List<String> = emptyList(),
)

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
    /**
     * 服务端 `agents[].steerable`（additive）：当前会话能否向这条 run 插话；
     * `false` = 祖先/交接前旧会话的 run（血缘可见但不可操作）；旧服务端缺字段 ⇒ `null`（保持旧行为）。
     */
    val steerable: Boolean? = null,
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
     * steer 输入框内容（dispatch-r6 A2）：**只属于这一层** —— 绝不写父会话草稿（`drafts`/`draftRestore`）。
     * 换行/关层就随这一层一起丢（新一行从空开始，不把上一行的插话带到这一行）。
     */
    val steerDraft: String = "",
    /** steer 行内提示（[subagentSteerReply] 的文案；空串 = 不挂）。 */
    val steerHint: String = "",
    /** 正在发（防连点重发）：真发期间禁用输入框与发送键，回包后一律回 false。 */
    val steerSending: Boolean = false,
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
    steerable: Boolean? = null,
): SubagentRun {
    val id = runId?.trim().orEmpty()
    val agentName = agent?.trim().orEmpty()
    val labelText = label?.trim()?.takeIf { it.isNotEmpty() }
        ?: agentName.ifEmpty { subagentShortId(id) }
    return SubagentRun(
        runId = id,
        label = labelText.ifEmpty { Strings.t("subagent.labelFallback") },
        agent = agentName,
        state = state?.trim()?.takeIf { it.isNotEmpty() } ?: SUBAGENT_STATE_UNKNOWN,
        stepCount = (stepCount ?: 0).coerceAtLeast(0),
        childSessionId = childSessionId?.trim()?.takeIf { it.isNotEmpty() },
        alive = alive == true,
        steerable = steerable,
    )
}

/** 清单里某条 run 的 `steerable`（找不到/旧服务端缺字段 ⇒ `null`，保持旧行为）。 */
fun subagentRunSteerable(runs: List<SubagentRun>, runId: String?): Boolean? {
    val id = runId?.trim().orEmpty()
    if (id.isEmpty()) return null
    return runs.firstOrNull { it.runId == id }?.steerable
}

/** `runId` 的前 8 位（没有 label/agent 时的行标题兜底）。 */
fun subagentShortId(runId: String): String =
    if (runId.isBlank()) "" else runId.take(8)

/** 状态 → 文案（面板行/页头共用；未知状态照样可读，不显示生英文）。i18n：`subagent.state.*`。 */
fun subagentStateText(state: String): String = when (state.trim().lowercase()) {
    "running", "active" -> Strings.t("subagent.state.running")
    "complete", "completed", "done" -> Strings.t("subagent.state.completed")
    "partial" -> Strings.t("subagent.state.partial")
    "failed", "error" -> Strings.t("subagent.state.failed")
    "rejected" -> Strings.t("subagent.state.rejected")
    "stopped", "cancelled", "canceled" -> Strings.t("subagent.state.stopped")
    else -> Strings.t("subagent.state.unknown")
}

/** 步数文案（负值/缺失已由 [subagentRowOf] 降到 0）。i18n：`subagent.steps`。 */
fun subagentStepText(stepCount: Int?): String =
    Strings.t("subagent.steps", "n" to (stepCount ?: 0).coerceAtLeast(0))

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
    return Strings.t("subagent.badge", "total" to runs.size, "running" to running)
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

/**
 * 从只读页错误文案里认失败状态码（dispatch-r15 A-SUB，E2 404 友好化）：
 *
 * 服务端 `GET /v1/sessions/<child>/history` 未知会话回 404 `unknown session <id>`（`error.code`
 * `unknown_session` / `session_not_found`），但 [SubagentChildView.error] 目前只透传 `err.message`
 * （状态码没进 state）。这里只做文本识别：`unknown session ...` / `session_not_found` ⇒ 404，
 * `HTTP 404` 这类带状态码的消息 ⇒ 取该码；认不出返回 `null`（不猜）。
 */
fun subagentErrorStatus(message: String?): Int? {
    val m = message?.trim().orEmpty()
    if (m.isEmpty()) return null
    if (m.startsWith("unknown session", ignoreCase = true) || m == "session_not_found") return 404
    val hit = Regex("""\b([45]\d{2})\b""").find(m) ?: return null
    return hit.groupValues[1].toIntOrNull()
}

/**
 * 只读页加载失败的 404 友好文案 / 其它状态码通用文案（dispatch-r15 A-SUB，E2）：
 * 404 = 子会话文件还没落盘（子代理刚启动）⇒ `subagent.child.notPersisted`；
 * 其它状态码给 `subagent.child.loadFailed`（带 `HTTP <status>`），空/未知状态按 0 不抛。
 */
fun subagentNotFoundText(status: Int?): String =
    if (status == 404) Strings.t("subagent.child.notPersisted")
    else Strings.t("subagent.child.loadFailed", "message" to "HTTP ${status ?: 0}")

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
    if (subagentRowOpenable(run)) "" else Strings.t("subagent.blocked.notSaved")

/** 一次「就地换正文」的结果（client-audit P1-3：与 web `subagentSwitchPlan` 同一 reason 枚举）。
 * `ok = true` 时 [childRunId]/[childSessionId]/[token] 与四个动作开关有效；否则只看 [reason]。 */
data class SubagentChildSwitchPlan(
    val ok: Boolean,
    val reason: String = "",
    val childRunId: String = "",
    val childSessionId: String = "",
    val token: Long = 0L,
    val cancelPoll: Boolean = false,
    val bumpGeneration: Boolean = false,
    val scrollTop: Int = 0,
    val keepParentSession: Boolean = false,
)

/**
 * 列表点一行 → 就地换正文的计划（dispatch-r4 §2.2；client-audit P1-3 起与 web `subagentSwitchPlan` 同序同词表）：
 *
 * 拒绝原因枚举（判定顺序与 web 一致）：`unknown_run`（runId 空白或不在清单里）
 * → `no_subagents`（清单为空，含旧服务端没有 `agents[]`）
 * → `already_open`（点的就是当前选中的那一行：不重启轮询）
 * → `no_child_session`（该行的 `childSessionId` 缺失/解析不到子会话文件）。
 *
 * `ok = true` 时调用方必须：`stopSubagentPoll()` → `subagentViewToken = plan.token` → 换正文。
 * 世代号只增（[nextSubagentToken]），旧回包的 `takeIf { token == subagentViewToken }` 就永远不过。
 */
fun subagentChildSwitchPlan(
    runs: List<SubagentRun>,
    runId: String?,
    selectedRunId: String?,
    previousToken: Long,
): SubagentChildSwitchPlan {
    val id = runId.orEmpty()
    if (id.isEmpty()) return SubagentChildSwitchPlan(ok = false, reason = SUBAGENT_UNKNOWN_RUN_REASON)
    if (runs.isEmpty()) return SubagentChildSwitchPlan(ok = false, reason = SUBAGENT_NO_SUBAGENTS_REASON)
    val row = runs.firstOrNull { it.runId.isNotEmpty() && it.runId == id }
        ?: return SubagentChildSwitchPlan(ok = false, reason = SUBAGENT_UNKNOWN_RUN_REASON)
    if (row.runId == selectedRunId) {
        return SubagentChildSwitchPlan(ok = false, reason = SUBAGENT_ALREADY_OPEN_REASON)
    }
    val child = row.childSessionId?.trim()?.takeIf { it.isNotEmpty() }
        ?: return SubagentChildSwitchPlan(ok = false, reason = SUBAGENT_NO_CHILD_SESSION_REASON)
    return SubagentChildSwitchPlan(
        ok = true,
        childRunId = row.runId,
        childSessionId = child,
        token = nextSubagentToken(previousToken),
        cancelPoll = true,
        bumpGeneration = true,
        scrollTop = 0,
        keepParentSession = true,
    )
}

/** 世代号递增：负数/`Long.MAX_VALUE` 溢出都回到 1（绝不与旧世代相同，旧回包不会被认成新回包）。 */
fun nextSubagentToken(previousToken: Long): Long {
    val next = previousToken + 1L
    return if (next <= 0L) 1L else next
}

// ---------- dispatch-r4 lane A3 的缝 + dispatch-r6 lane A2 的启用：子代理 steer ----------

/** 服务端能力位（`GET /v1/subagents` 响应的 `caps[]`，dispatch-r6 §2.2）。 */
const val SUBAGENT_STEER_CAPABILITY = "subagent-steer"

/** 端点路径前缀（dispatch-r6 §2.1）：`POST /v1/subagents/:runId/steer {session, text}` → 202。 */
const val SUBAGENT_STEER_PATH_PREFIX = "/v1/subagents"

/** 能力位缺失时的拒绝理由（纯函数与 UI 文案共用同一拼写；= 服务端 409 `server_no_steer` 的 `error.code`）。 */
const val SUBAGENT_NO_STEER_REASON = "server_no_steer"

/** run 不属于当前会话直接拥有（祖先/交接前旧会话）时的拒绝理由（= 服务端 409 `not_steerable` 的 `error.code`）。 */
const val SUBAGENT_NOT_STEERABLE_REASON = "not_steerable"

/** steer 计划/切换计划共用的 reason 词表（client-audit P1-2/P1-3：与 web 同名同拼写）。 */
const val SUBAGENT_UNKNOWN_RUN_REASON = "unknown_run"
const val SUBAGENT_INVALID_SESSION_REASON = "invalid_session"
const val SUBAGENT_EMPTY_TEXT_REASON = "empty_text"
const val SUBAGENT_NO_SUBAGENTS_REASON = "no_subagents"
const val SUBAGENT_ALREADY_OPEN_REASON = "already_open"
const val SUBAGENT_NO_CHILD_SESSION_REASON = "no_child_session"

/**
 * 入口禁用时的说明文案（旧服务端 / attach 父会话 / 扩展关闭，dispatch-r6 §2.3）。
 * i18n：文案在 [Strings] 键表（`error.server_no_steer`），旧常量名保留作别名。
 */
val SUBAGENT_STEER_DISABLED_TEXT: String get() = Strings.t("error.server_no_steer")

/** run 属于已交接的旧会话/祖先时入口禁用与回执共用的提示文案（i18n：`subagent.steer.notSteerable`）。 */
val SUBAGENT_STEER_NOT_STEERABLE_TEXT: String get() = Strings.t("subagent.steer.notSteerable")

/** caps 含位时的输入框占位与发送键文案（dispatch-r6 §2.3，与 web `subagent.js` 同口径）。 */
val SUBAGENT_STEER_PLACEHOLDER: String get() = Strings.t("subagent.steer.placeholder")
val SUBAGENT_STEER_SEND_TEXT: String get() = Strings.t("common.send")

/** steer 五种结局的行内文案（dispatch-r6 §2.3 逐条对齐，web 端同一句话）；键名见 [Strings] 表。 */
val SUBAGENT_STEER_SENT_TEXT: String get() = Strings.t("subagent.steer.sent")
val SUBAGENT_STEER_NOT_ALIVE_TEXT: String get() = Strings.t("error.not_alive")
val SUBAGENT_STEER_INVALID_TEXT_TEXT: String get() = Strings.t("error.invalid_text")
val SUBAGENT_STEER_UNKNOWN_RUN_TEXT: String get() = Strings.t("error.unknown_run")
val SUBAGENT_STEER_NETWORK_TEXT: String get() = Strings.t("subagent.steer.network")

/** steer 端点路径（**唯一拼写**：计划与 `Api.kt#steerSubagent` 都用它，不许各写一份）。 */
fun subagentSteerPath(runId: String): String = "$SUBAGENT_STEER_PATH_PREFIX/$runId/steer"

/** `caps[]` 里是否声明了 [SUBAGENT_STEER_CAPABILITY]（缺字段 / 空数组 / 坏值 ⇒ false；精确匹配，与 web `hasSteerCapability` 同口径）。 */
fun subagentSteerAvailable(caps: List<String>?): Boolean =
    caps.orEmpty().any { it == SUBAGENT_STEER_CAPABILITY }

/** steer 请求计划：`ok = true` 才有 [method]/[path]/[body]，否则只看 [reason]。 */
data class SubagentSteerPlan(
    val ok: Boolean,
    val method: String = "",
    val path: String = "",
    val body: Map<String, String> = emptyMap(),
    val reason: String = "",
)

/**
 * `{capabilities, runId, session, text, steerable}` → steer 请求计划（dispatch-r6 §2.1/§2.2 的唯一闸门；
 * client-audit P1-2 起与 web `steerPlan` 同顺序同 reason 词表）：
 * 能力位 → `steerable == false` → runId → session → text。
 *
 * 只有服务端在 `caps` 里声明了 [SUBAGENT_STEER_CAPABILITY] 才给带 path 的 plan，否则一律
 * `ok = false, reason = "server_no_steer"`（客户端不猜端点）。body 的序列化仍归 `Api.kt#steerSubagent`
 * （org.json 负责转义，纯函数里不再手拼 JSON）。
 */
fun subagentSteerPlan(
    capabilities: List<String>?,
    runId: String?,
    sessionId: String?,
    text: String?,
    steerable: Boolean? = null,
): SubagentSteerPlan {
    if (!subagentSteerAvailable(capabilities)) {
        return SubagentSteerPlan(ok = false, reason = SUBAGENT_NO_STEER_REASON)
    }
    // 服务端显式标 steerable=false（祖先/交接前旧会话的 run）⇒ 客户端门直接拒发；缺字段（旧服务端）保持旧行为。
    if (steerable == false) {
        return SubagentSteerPlan(ok = false, reason = SUBAGENT_NOT_STEERABLE_REASON)
    }
    val id = runId?.trim().orEmpty()
    if (id.isEmpty()) return SubagentSteerPlan(ok = false, reason = SUBAGENT_UNKNOWN_RUN_REASON)
    val parent = sessionId?.trim().orEmpty()
    if (parent.isEmpty()) return SubagentSteerPlan(ok = false, reason = SUBAGENT_INVALID_SESSION_REASON)
    val bodyText = text?.trim().orEmpty()
    if (bodyText.isEmpty()) return SubagentSteerPlan(ok = false, reason = SUBAGENT_EMPTY_TEXT_REASON)
    return SubagentSteerPlan(
        ok = true,
        method = "POST",
        path = subagentSteerPath(id),
        body = mapOf("session" to parent, "text" to bodyText),
    )
}

/**
 * steer 入口的可用性与文案（dispatch-r6 §2.3）：`caps` 含位 ⇒ 可用（单行输入 +「发送」）；
 * 不含 / 旧服务端缺字段 ⇒ 保持 disabled 外观，占位与发送键都不给，说明文案仍是 [SUBAGENT_STEER_DISABLED_TEXT]。
 */
data class SubagentSteerUiState(
    val enabled: Boolean,
    val placeholder: String = "",
    val sendLabel: String = "",
    val note: String = "",
)

fun subagentSteerUi(caps: List<String>?, steerable: Boolean? = null): SubagentSteerUiState =
    if (subagentSteerAvailable(caps) && steerable != false) {
        SubagentSteerUiState(
            enabled = true,
            placeholder = SUBAGENT_STEER_PLACEHOLDER,
            sendLabel = SUBAGENT_STEER_SEND_TEXT,
        )
    } else if (subagentSteerAvailable(caps) && steerable == false) {
        // caps 含位但 run 不属于当前会话直接拥有（祖先/交接前旧会话）⇒ 禁用并说明原因（不是服务端未接线）
        SubagentSteerUiState(enabled = false, note = SUBAGENT_STEER_NOT_STEERABLE_TEXT)
    } else {
        SubagentSteerUiState(enabled = false, note = SUBAGENT_STEER_DISABLED_TEXT)
    }

/**
 * 一次 steer 回执的处置（client-audit P1-2 起与 web `steerResultText` 同模型同键表）：
 * 行内文案 + 文案键 [key] + 是否清空输入 + 是否把能力位丢掉（409 `server_no_steer` ⇒ 入口退回 disabled）。
 */
data class SubagentSteerReply(
    val text: String,
    val clearInput: Boolean = false,
    val dropCapability: Boolean = false,
    val ok: Boolean = false,
    val key: String = "",
    val code: String = "",
)

/**
 * HTTP 状态码（+ `error.code`）→ 行内文案（与 web `steerResultText` 同一张键表；**只有 202 算 ok**）：
 * `202` 已发送并清空输入 / `409 not_alive` / `409 not_steerable` / `409 server_no_steer`（退回 disabled）/
 * `400 invalid_text` / `404 unknown_run` / 表外带码走 `subagent.steer.httpErrorCode`，无码走 `subagent.steer.httpError`，
 * 网络失败（`status <= 0`）走 `subagent.steer.network`。[HubHttpException] 的 `code` 是 HTTP 状态、
 * `errorCode` 是 `error.code`；非 HTTP 失败（断网）传 `status = 0`。
 */
fun subagentSteerReply(status: Int, errorCode: String? = null): SubagentSteerReply {
    val code = errorCode?.trim().orEmpty()
    val key = if (code.isNotEmpty()) "$status $code" else status.toString()
    val hitKey = when (key) {
        "202" -> "subagent.steer.sent"
        "409 not_alive" -> "subagent.steer.notAlive"
        "409 not_steerable" -> "subagent.steer.notSteerable"
        "409 server_no_steer" -> "subagent.steer.disabled"
        "400 invalid_text" -> "subagent.steer.invalidText"
        "404 unknown_run" -> "subagent.steer.unknownRun"
        else -> null
    }
    if (hitKey == null) {
        if (status <= 0) {
            return SubagentSteerReply(
                text = SUBAGENT_STEER_NETWORK_TEXT,
                ok = false,
                key = "subagent.steer.network",
                code = code,
            )
        }
        val fallbackKey = if (code.isEmpty()) "subagent.steer.httpError" else "subagent.steer.httpErrorCode"
        val text = if (code.isEmpty()) {
            Strings.t(fallbackKey, "status" to status)
        } else {
            Strings.t(fallbackKey, "status" to status, "code" to code)
        }
        return SubagentSteerReply(text = text, ok = false, key = fallbackKey, code = code)
    }
    val ok = key == "202"
    return SubagentSteerReply(
        text = Strings.t(hitKey),
        clearInput = ok,
        dropCapability = key == "409 server_no_steer",
        ok = ok,
        key = hitKey,
        code = code,
    )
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
            steerable = if (o.has("steerable") && !o.isNull("steerable")) o.optBoolean("steerable", false) else null,
        )
    }
    return out
}

/** `GET /v1/subagents` 响应的 `caps[]`（dispatch-r6 §2.2）：缺字段 / 非字符串 / 空白元素一律跳过。 */
fun subagentCaps(caps: JSONArray?): List<String> {
    if (caps == null) return emptyList()
    val out = ArrayList<String>(caps.length())
    for (i in 0 until caps.length()) {
        caps.optString(i).trim().takeIf { it.isNotEmpty() }?.let { out += it }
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
