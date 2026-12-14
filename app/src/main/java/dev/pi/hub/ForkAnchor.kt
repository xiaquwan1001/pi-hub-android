package dev.pi.hub

/**
 * 分叉锚点的决策（纯函数，无 Android 依赖，单测 `ForkAnchorTest`；口径 = PLAN `fork-anchor-r1` §1）。
 *
 * 为什么需要它：`/v1/sessions/:id/fork` 认两种锚点（`pi-hub/docs/PROTOCOL.md` 的 fork 行）——
 * `entryId`（精确，树里的条目 id）和 `userIndex`（会话内**全局**的第几条 user 消息）。
 * 客户端手里只有**已载入窗口**的 `messages`：窗口是分页的尾部/中部切片，在窗口里数出来的
 * user 下标 ≠ 全局下标（窗口靠前的提问会被数成 0，服务端据此取到会话**第一条** user 消息，
 * 于是「从第一次对话开头直接分叉」）。所以：
 *
 *   1. `entryId` 优先——它就是那条消息自己的身份，与窗口起点无关；
 *   2. `userIndex` **只在历史完整加载时**可信（`historyTruncated == false`），否则不许发；
 *   3. 两者都没有 ⇒ 拒绝并让调用方说明原因，绝不发一个猜出来的下标；
 *   4. `clone:true` 不需要锚点（服务端复制当前分支），优先级最高。
 */

/** 一次 fork 请求该带什么锚点，或干脆拒绝（文案由调用方给）。 */
internal sealed interface ForkAnchor {
    /** 精确锚点：直接带这条 user 消息的 `entryId`。 */
    data class ByEntryId(val entryId: String) : ForkAnchor

    /** 近似锚点：历史完整时的全局第几条 user 消息（从 0 数）。 */
    data class ByUserIndex(val userIndex: Int) : ForkAnchor

    /** 复制当前分支（`clone:true`），不带锚点。 */
    data object Clone : ForkAnchor

    /** 历史被截断且拿不到 `entryId`：`userIndex` 不可信，**不发请求**。 */
    data object RefuseHistoryTruncated : ForkAnchor

    /** 既没有 `entryId` 也没有 `userIndex`：没有可用锚点，**不发请求**。 */
    data object RefuseNoAnchor : ForkAnchor
}

/**
 * 选锚点。[hasEntryId] = 调用方在目标位置**往后**找到了最近一条 user 消息，且它带非空 `entryId`
 * （[entryId] 是那个值；两者分开传是为了让「找到了但字段是空串」这种脏数据也落到下一档，
 * 而不是发一个空 `entryId` 出去）。[historyTruncated] = 当前窗口**不是**完整历史
 * （`UiState.historyTruncated`）。[clone] = 这就是「从这里继续」的复制分支。
 */
internal fun forkAnchorPlan(
    hasEntryId: Boolean,
    entryId: String?,
    historyTruncated: Boolean,
    userIndex: Int?,
    clone: Boolean,
): ForkAnchor {
    if (clone) return ForkAnchor.Clone
    val exact = entryId?.takeIf { hasEntryId && it.isNotBlank() }
    if (exact != null) return ForkAnchor.ByEntryId(exact)
    // 到这里的 userIndex（如果有）都是「在已载入窗口里数出来的」，只有完整历史才等于全局下标。
    if (historyTruncated) return ForkAnchor.RefuseHistoryTruncated
    if (userIndex != null) return ForkAnchor.ByUserIndex(userIndex)
    return ForkAnchor.RefuseNoAnchor
}
