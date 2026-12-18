package dev.pi.hub

/**
 * 「收起本轮」（意图 `I-5`，client-intent-r1）的判据纯函数。
 *
 * 背景（用户 2026-12-14 13:5x）：AI 干活时过程组会自动展开，而收起入口只有组头（在本轮**顶部**）和
 * 组尾「收起过程」（在本轮**底部**）—— 用户读到本轮**中间**时必须先翻到一端才能收。本轮补一个
 * 视口级 pill：可见性看「本轮还有没有展开态的过程组」，收完之后把视口**钉在本轮的一端**（边界回锚，
 * `INTENT.md` §2 R4 / §3.3），不让列表自己决定落点（安卓上那是抽飞）。
 *
 * 纯函数、无 Android 依赖（单测 `RunCollapseTest`）。
 */

/**
 * pill 的可用性：本轮有**展开态**过程组**且**视野正落在该展开过程的中部才显示。
 *
 * 判据**不看流式状态**：运行中与已结束都能收（运行中收起后，后续新工具按 `ProcessExpand` 的
 * 「本轮已折叠」继承，不会自己再弹开）。`turnHasExpandedGroup` 由调用方逐组用
 * `resolveGroupExpanded` 算出；`viewportInProcessMiddle` 由 [viewportInExpandedProcessMiddle]
 * 按布局几何算出（用户 2026-12-18：组头/组尾可见时本就有就地入口，pill 不占视野）。
 */
internal fun collapseRunVisibility(
    turnHasExpandedGroup: Boolean,
    viewportInProcessMiddle: Boolean,
): Boolean = turnHasExpandedGroup && viewportInProcessMiddle

/**
 * 收完之后视口停在哪一条（边界回锚，`INTENT.md` §3.3 冻结）。
 *
 * 口径（**只用 index**，即列表条目数）：
 * - `reverseLayout` 列表里 index 0 = 最新，所以 `turnFirstIndex` = 该轮**最小** index = 本轮
 *   **底部/最新**端，`turnLastIndex` = 最大 index = 本轮**顶部/最旧**端；
 * - 视口 = `[firstVisibleIndex, firstVisibleIndex + visibleItemCount - 1]`；
 * - 整轮被视口包含 ⇒ 回**底部端**（贴住本轮最后一条：行为可预测、不跳动）；
 * - 否则取离视口更近的一侧，**等距取底部**；
 * - `turnLastIndex < turnFirstIndex`（没有可回锚的轮）⇒ `null`，调用方 no-op。
 *
 * 禁像素/高度估算：那是 `P2-3` 登记过的精度陷阱（同一条消息的高度随折叠/字号/换行变，估出来就是错的）。
 */
internal fun collapseRunLanding(
    turnFirstIndex: Int,
    turnLastIndex: Int,
    firstVisibleIndex: Int,
    visibleItemCount: Int,
): Int? {
    // 空列表/没有可回锚的轮：不猜，no-op。
    if (turnFirstIndex < 0 || turnLastIndex < turnFirstIndex) return null
    val viewFirst = firstVisibleIndex
    val viewLast = viewFirst + visibleItemCount.coerceAtLeast(1) - 1
    // 整轮都被视口装着（小轮）：贴住本轮底部端，位置可预测。
    if (viewFirst <= turnFirstIndex && viewLast >= turnLastIndex) return turnFirstIndex
    // 两端各自到视口边缘的距离（落在视口内的端距离为 0）。
    fun gapTo(index: Int): Int = when {
        index < viewFirst -> viewFirst - index
        index > viewLast -> index - viewLast
        else -> 0
    }
    val toBottom = gapTo(turnFirstIndex)
    val toTop = gapTo(turnLastIndex)
    // 等距取底部（本轮最新内容更可能是用户要看的）。
    return if (toTop < toBottom) turnLastIndex else turnFirstIndex
}
