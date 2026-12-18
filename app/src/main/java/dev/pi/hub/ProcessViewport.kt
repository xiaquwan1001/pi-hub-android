package dev.pi.hub

/**
 * 「视野落在某个展开过程组的中部」判据（用户 2026-12-18 口径）。
 *
 * 背景（截图：`收起本轮` pill 一直盖在正文上）：原来只要本轮还有展开态过程组就弹 pill。
 * 新口径：pill 只在**用户展开的某个过程组占据整屏、视野落在其中部**时出现 —— 组头（可点收起）
 * 与组尾「收起过程」都在视口外，这时才需要侧边浮动入口；组头/组尾可见时本就有就地入口，pill 收起。
 *
 * 纯函数、无 Android 依赖（单测 `ProcessViewportTest`）；坐标与 `LazyListLayoutInfo` 同一空间：
 * 每个可见条目 `[offsetPx, offsetPx + sizePx)`，视口 `[viewportStartOffset, viewportEndOffset)`。
 * 浮点/px 只是布局几何读数，不做高度估算。
 */
internal data class VisibleItemSpan(
    val key: Long,
    val offsetPx: Int,
    val sizePx: Int,
)

/**
 * 是否存在某个**展开态**过程组（`expandedKeys`）同时满足：
 * 1. 它在可见条目里（`key` 命中）；
 * 2. 它的两端都越过视口：`offsetPx < viewportStartOffset` 且 `offsetPx + sizePx > viewportEndOffset`
 *    （组头/组尾都不在视口内 ⇒ 视野在组的中部）。
 *
 * reverseLayout 不影响该判定：两端都越界 = 条目覆盖整个视口，与方向无关。
 */
internal fun viewportInExpandedProcessMiddle(
    expandedKeys: Set<Long>,
    visible: List<VisibleItemSpan>,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
): Boolean = expandedKeys.isNotEmpty() && visible.any { span ->
    span.key in expandedKeys &&
        span.offsetPx < viewportStartOffset &&
        span.offsetPx + span.sizePx > viewportEndOffset
}
