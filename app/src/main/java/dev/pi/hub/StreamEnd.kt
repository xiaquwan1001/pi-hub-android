package dev.pi.hub

/**
 * 安卓「一条 SSE 流结束之后」的裁决（PLAN dispatch-r7 §2.2 + 父会话裁决 B）。
 *
 * 要解决的两件事：
 *   1. 服务端会 emit `{type:"closed",reason}`（`pi-session.mjs` / `attached-session.mjs`），
 *      但**收完不关流**（实测：临时 hub 上 closed 帧之后 `: ping` 照发，读数见
 *      `.pi/plans/dispatch-r7/A1.md`）⇒ 读循环不会自己结束，客户端必须主动 cancel，
 *      否则「会话被停/删」只能等下一次心跳判死，和「网络断」完全分不开。
 *   2. 读循环自己结束（EOF / IOException）时，光看异常分不清「服务端进程没了」与「网线断了」，
 *      补一发 `GET /v1/sessions/:id/state`（非 live 不 spawn）才能给出正确文案。
 *
 * 本文件是纯逻辑（无 Android / 不碰 org.json），单测 `StreamEndTest`；接线在 `AppViewModel.startSse`。
 */

/** `GET /v1/sessions/:id/state` 的读数（一次流结束**只打一次**，不轮询、不重试）。 */
internal sealed interface SessionStateProbe {
    /** `200 {live:true}`：hub registry 里还有这条会话，pi 在跑。 */
    data object Live : SessionStateProbe

    /** `200 {live:false}`：会话文件还在、进程没跑（`/state` 本身不 spawn）。 */
    data object Idle : SessionStateProbe

    /** `404 unknown_session`：磁盘上也没有了 = 真删。 */
    data object Missing : SessionStateProbe

    /** 网络断 / 超时 / 其它状态码：读数不可信。 */
    data object Failed : SessionStateProbe
}

/** 一次流结束的收尾动作（由 [closedFrameDecision] / [deletedProbeDecision] / [streamEndProbeDecision] 产出）。 */
internal enum class StreamEndAction {
    /** `closed` 且 `reason:"deleted"`：先用 `/state` 复核一次（服务端 stop 路径也发这个 reason）。 */
    VerifyDeleted,

    /** 真删：摘行 + [STREAM_END_TEXT_DELETED] + 回空视图，**不**重连。 */
    Deleted,

    /** 已结束：保留行、状态 [STREAM_END_TEXT_ENDED]、`streaming=false`、停重试，**不**重连。 */
    Ended,

    /** 会话没在跑：提示 [PEEK_NOTE_IDLE]（发送即启动），**不**重连。 */
    Idle,

    /** 允许一次重连（沿用现有退避上限）。 */
    Reconnect,

    /** 读数不可信：保留现状（现有退避重连）。 */
    Unknown,
}

/** 真删时的一次性提示：INFO 横幅，**不**弹重试/错误（PLAN §2.1）。 */
internal val STREAM_END_TEXT_DELETED: String get() = Strings.t("stream.deleted")

/** 会话被停 / 其它 reason 结束时的顶栏状态。 */
internal val STREAM_END_TEXT_ENDED: String get() = Strings.t("stream.ended")

/** `closed` 帧里表示「删掉了」的 reason 字面量（服务端 `live.stop("deleted")`）。 */
internal const val CLOSED_REASON_DELETED = "deleted"

/**
 * SSE 帧 `{type:"closed",reason}` → 动作。**任何 closed 都不重连**：服务端已经明确说这条会话结束了。
 *
 * `reason:"deleted"` 不等于「真删了」：服务端 `server.mjs` 的 `DELETE` 分支在判 `delete=1` **之前**就
 * `live.stop("deleted")` ⇒ 不带 `delete=1` 的普通 stop 也发这个 reason（S1 lane 的域，本批不修）。
 * 所以这里只给 [StreamEndAction.VerifyDeleted]「待复核」，由 [deletedProbeDecision] 拿 `/state` 定案。
 */
internal fun closedFrameDecision(reason: String): StreamEndAction =
    if (reason == CLOSED_REASON_DELETED) StreamEndAction.VerifyDeleted else StreamEndAction.Ended

/**
 * `closed`+`deleted` 的 `/state` 复核结果 → 最终动作。
 *
 * 只认 `404 unknown_session` 才是真删；`200 {live:false}` = 只是被 stop（会话文件还在，能续）⇒ [StreamEndAction.Ended]；
 * 读数失败也按 [StreamEndAction.Ended]：**宁可少摘行，不许误摘**。
 * `live:true`（另一端的客户端刚把会话重新拉起）与读循环 EOF 的同一格同口径：允许一次重连。
 */
internal fun deletedProbeDecision(probe: SessionStateProbe): StreamEndAction = when (probe) {
    SessionStateProbe.Missing -> StreamEndAction.Deleted
    SessionStateProbe.Live -> StreamEndAction.Reconnect
    SessionStateProbe.Idle, SessionStateProbe.Failed -> StreamEndAction.Ended
}

/**
 * 读循环自己结束（EOF / IOException）后 `/state` 的裁决（PLAN §2.2 第三、四行）。
 *
 * `live:true` ⇒ 允许一次重连（退避上限照旧）；`live:false` ⇒ 会话没在跑，提示后**不**重连；
 * `404` ⇒ 会话已被删掉（与 closed 路径同一结论）；读数失败 ⇒ 保留现状（现有退避重连）。
 */
internal fun streamEndProbeDecision(probe: SessionStateProbe): StreamEndAction = when (probe) {
    SessionStateProbe.Live -> StreamEndAction.Reconnect
    SessionStateProbe.Idle -> StreamEndAction.Idle
    SessionStateProbe.Missing -> StreamEndAction.Deleted
    SessionStateProbe.Failed -> StreamEndAction.Unknown
}

/**
 * 摘行（PLAN §2.2「摘行」）：命中 ⇒ 去掉这一条；不命中 ⇒ 逐字返回**同一实例**。
 *
 * 返回同一实例是有用的信号：调用方（`AppViewModel.dropDeletedSession`）据此跳过状态更新，
 * 别把没变的列表也推给 Compose 重组。
 */
internal fun removeSessionRow(sessions: List<SessionItem>, id: String): List<SessionItem> =
    if (id.isEmpty() || sessions.none { it.id == id }) sessions else sessions.filterNot { it.id == id }

/**
 * 帧类型是否是**全局**会话事件（PLAN dispatch-r10 §2 A1）：`session_added`（别的会话刚派生）/ `session_deleted`
 * （别的客户端删了一条）说的都是「抽屉集合变了」，与本流所在的会话无关。
 *
 * 存在的理由是一个**顺序**约束：`applyEvent` 里除流式增量以外的事件之后紧接着「不是当前会话就早退」，
 * 所以全局帧必须判在那个早退**之前**。旧形状只特判了 `session_added`，`session_deleted` 留在 `when(type)` 里 ⇒
 * 「别的客户端删了我没打开的那条」整帧被吞，抽屉行只能等 20 s 列表刷新。
 */
internal fun isGlobalSessionFrame(type: String): Boolean =
    type == "session_added" || type == "session_deleted"

/**
 * 摘掉一行后的会话总数口径（`dropDeletedSession` / `dropDeletedSessionRow` 共用）：下限 0。
 *
 * 两处都用过 `(st.sessionsTotal - 1).coerceAtLeast(0)` 的内联写法（dispatch-r10 A1）：内联写法在单测里
 * 只能写成「同一条表达式再算一遍」= 恒真、零信号（复核 P2-1）⇒ 抽成纯函数，测试才真的能红。
 */
internal fun remainingSessionTotal(current: Int): Int = (current - 1).coerceAtLeast(0)

/**
 * SSE `session_deleted` 帧要摘的会话 id（`{"type":"session_deleted","id":"…"}`，PLAN dispatch-r7 §2.1）。
 *
 * 缺字段/空串 ⇒ null（调用方直接返回）：宁可少摘一行，也不能拿空 id 去摘。
 */
internal fun deletedFrameSessionId(id: String?): String? = id?.trim()?.takeIf { it.isNotEmpty() }
