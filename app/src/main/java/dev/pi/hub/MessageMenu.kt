package dev.pi.hub

/**
 * 消息长按菜单项表 + 用户气泡折叠判据（dual-client-align-r2 B-27 / B-28；U13=A / U4=A）。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `MessageMenuTest`；与网页
 * `pi-hub-web/model-view.js#messageMenuActions` / `#userBubbleCollapsed` 同序同值
 * （跨端夹具 `message-menu-*`、`user-bubble-*`）。渲染层（Ui.kt）只按返回的 id 建菜单项。
 */

/**
 * 消息菜单的唯一有序动作表：`copy → speak → rewind → fork → usage → share → editAndSend → selectTurn`，
 * 按 role / 能力裁剪：
 * - `copy` 需 `hasText`；`speak` 仅 assistant 且有正文；`rewind`（回滚编辑）对 assistant / user 都出（U13=A）；
 * - `fork` / `usage` / `share` / `selectTurn` 各按 `canFork` / `hasUsage` / `canShare` / `canSelectTurn`；
 * - `editAndSend` 仅 user 且有 `canEditResend`。
 */
internal fun messageMenuActions(
    role: String,
    hasText: Boolean,
    hasUsage: Boolean = false,
    canFork: Boolean = false,
    canShare: Boolean = false,
    canEditResend: Boolean = false,
    canSelectTurn: Boolean = false,
): List<String> {
    val out = ArrayList<String>(8)
    if (hasText) out += "copy"
    if (hasText && role == "assistant") out += "speak"
    if (role == "assistant" || role == "user") out += "rewind"
    if (canFork) out += "fork"
    if (hasUsage) out += "usage"
    if (canShare) out += "share"
    if (role == "user" && canEditResend) out += "editAndSend"
    if (canSelectTurn) out += "selectTurn"
    return out
}

/**
 * 用户气泡该不该以折叠态渲染（1 行 + `…`）：**长文本 且 非多选态 且 该 key 在折叠表里**。
 *
 * 多选态一律不折叠（单击留给选中语义）；短文本折叠没有意义 ⇒ 恒不折。
 * [key] 是 `entryId ?: 消息 key`（见 `collapseKeyOf`），与 ViewModel 的 `collapsedUserKeys` 同键。
 */
internal fun userBubbleCollapsed(
    key: String,
    collapsed: Set<String>,
    multiselect: Boolean = false,
    longText: Boolean = true,
): Boolean {
    if (multiselect || !longText) return false
    if (key.isEmpty()) return false
    return key in collapsed
}
