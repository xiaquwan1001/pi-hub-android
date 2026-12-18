package dev.pi.hub

import org.json.JSONObject

/**
 * peek-mode-r1（与 hub v0.38.0 / web `model.js#peekState` 同口径）：
 *
 * `GET /v1/sessions/:id` 的只增字段 `viewer:{pid,alive,mode}` 说明「谁拿着这份 owner 指针」。
 * `/events` 在服务端是 **live-only** 路由（`requireLive`）：非 live 会话连上去会让 hub
 * `spawn` 一个 pi 并抢 owner —— 用户只想「看一眼」时不该付这个代价（手机端因此会被挤成
 * `409 attached_read_only`）。所以打开会话先拿这份结论：`live` 才连流，非 live 只走 `/history`。
 *
 * 老服务端没有 `viewer` ⇒ null，降级成「未运行」文案；`mode` 缺省按 `"owner"`（0.5.x 指针只有 pid），
 * 只有显式 `"viewer"` 才算「另一处打开」。坏入参一律稳定降级，不抛。
 */
val PEEK_NOTE_VIEWER: String get() = Strings.t("peek.viewer")

/**
 * 桌面正在写（活 `mode:"owner"` 指针、hub 还没 attach）时的提示：**能实时跟随**，但本端不是写者。
 * 区别于 viewer：这条路径 `/events` 走 attach 分支，零 spawn（既有行为），不能不发。
 */
val PEEK_NOTE_DESKTOP: String get() = Strings.t("peek.desktop")

/** 进程没运行时的提示：这条消息发出去会把 pi 拉起来（不是接管别人的）。 */
val PEEK_NOTE_IDLE: String get() = Strings.t("peek.idle")

/** owner 指针的持有者（`viewer` 字段解析结果）。 */
data class PeekViewer(
    val pid: Long?,
    val alive: Boolean,
    /** `"owner"`（真在写）或 `"viewer"`（只打开着，peek-mode-r1 新语义）。 */
    val mode: String,
)

/** 「能不能连 `/events`」的结论 + 输入区常驻提示。 */
data class PeekState(
    /** hub registry 里就有这份会话（`detail.live`）。 */
    val live: Boolean,
    /** 能不能连 `/events`（= `live` 或活 `mode:"owner"` 的 attach）：两者都不会 spawn。 */
    val follow: Boolean,
    val viewer: PeekViewer?,
    val readOnly: Boolean,
    val note: String,
)

/** `viewer` 的字段 → [PeekViewer]（纯函数）：`mode` 只认 `"viewer"` 字面量，其余一律按 `owner`。 */
fun peekViewerOf(pid: Long?, alive: Boolean, mode: String?): PeekViewer =
    PeekViewer(pid = pid, alive = alive, mode = if (mode == "viewer") "viewer" else "owner")

/**
 * 判定（纯函数，单测 `PeekTest`）。
 *
 * 「能不能连 /events」的充分条件只有两条，且都不会 spawn：
 *   - `live:true`：hub 自己就在跑；
 *   - `viewer{alive:true, mode:"owner"}`：桌面在写 ⇒ 服务端走 **attach**（只读跟随）。
 * 显式 `mode:"viewer"`（另一处只是打开着）不连：那条 `/events` 回 `404 not_live`。
 * 都没有 ⇒ 不连，发送才 spawn（文案「未运行 · 发送即启动」）。
 */
fun peekState(live: Boolean, viewer: PeekViewer?): PeekState {
    val desktopAttach = viewer?.alive == true && viewer.mode == "owner"
    val follow = live || desktopAttach
    val note = when {
        live -> ""
        desktopAttach -> PEEK_NOTE_DESKTOP
        viewer?.alive == true -> PEEK_NOTE_VIEWER
        else -> PEEK_NOTE_IDLE
    }
    return PeekState(live = live, follow = follow, viewer = viewer, readOnly = !live, note = note)
}

/** `GET /v1/sessions/:id` 的响应 → [PeekState]：只负责把 JSON 摊成基础类型（语义全在 [peekState]）。 */
fun peekStateFrom(detail: JSONObject?): PeekState {
    val raw = detail?.optJSONObject("viewer")
    val viewer = raw?.let {
        val pid = if (it.has("pid") && !it.isNull("pid")) it.optLong("pid") else null
        val mode = it.optString("mode").takeIf { m -> m.isNotBlank() }
        peekViewerOf(pid = pid, alive = it.optBoolean("alive", false), mode = mode)
    }
    return peekState(live = detail?.optBoolean("live", false) == true, viewer = viewer)
}
