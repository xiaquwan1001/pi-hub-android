package dev.pi.hub

/**
 * 抽屉顶栏（π 圆标 + "Pi" + 状态点 + ⋮ 设置）随列表滚动收起/上滑唤回（user-todo-20261222-r2 R3）。
 *
 * 出处：所有者 2026-12-22 口述——「安卓侧边栏往下滚动时隐藏最顶栏，上滑时唤回」。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `DrawerTopBarCollapseTest` 钉住真值表与阴控。
 * 判据：
 * - 回到顶部（index 0 且 offset ≤ [DRAWER_TOP_BAR_TOP_OFFSET_PX]，与既有 `headerLevel` 的 `offset > 24` 同口径）
 *   ⇒ 顶栏显示，定锚点回零；
 * - 相对上次定锚点往下滚（首可见 index/offset 增大）≥ [DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX] ⇒ 收起；
 * - 相对上次定锚点往上滑（首可见 index/offset 减小）≥ [DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX] ⇒ 唤回；
 * - 位移不足阈值（手指小抖/回弹）⇒ 折叠态与定锚点都保持（不闪烁）；
 * - 搜索态（输入框展开或有检索词）与多选工具条期间强制显示（⋮ 设置与状态点仍可达）。
 *
 * 消费方：`Ui.kt#DrawerContent` —— 只在 `listState` 滚动元数据变化时经 snapshotFlow 推进，
 * 不碰 `rows` key 真源、`DrawerAnchor`/`planDrawerRestore` 与既有 `headerLevel` 逐级收起。
 */

/** 位移阈值（px）：小于它的来回抖动不改变顶栏显隐。 */
internal const val DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX = 48

/** 回顶判据（与既有 `headerLevel` 的 `offset > 24` 同口径）：index 0 且 offset 不超过它也当「在顶部」。 */
internal const val DRAWER_TOP_BAR_TOP_OFFSET_PX = 24

/**
 * index 差 1 折算的位移（px）：一行条目高度远大于阈值，保证跨一行必过阈值，
 * 不会被同一次位移里的 offset 变化抵消。
 */
private const val DRAWER_TOP_BAR_ROW_UNIT_PX = 100_000

/** 顶栏滚动状态：折叠标记 + 上次改变折叠态时的滚动位置（定锚点）。 */
internal data class DrawerTopBarCollapse(
    val collapsed: Boolean = false,
    val anchorIndex: Int = 0,
    val anchorOffset: Int = 0,
)

/** 从定锚点到当前首可见行位置的带符号位移（正 = 往下滚/内容上移，负 = 往上滑/内容下移）。 */
private fun drawerScrollDelta(anchorIndex: Int, anchorOffset: Int, index: Int, offset: Int): Int =
    (index - anchorIndex) * DRAWER_TOP_BAR_ROW_UNIT_PX + (offset - anchorOffset)

/** 一步滚动推进：喂入首可见行位置，得到新的折叠态（纯函数，可离线单测）。 */
internal fun stepDrawerTopBarCollapse(
    state: DrawerTopBarCollapse,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
): DrawerTopBarCollapse {
    val index = firstVisibleItemIndex.coerceAtLeast(0)
    val offset = firstVisibleItemScrollOffset.coerceAtLeast(0)
    if (index == 0 && offset <= DRAWER_TOP_BAR_TOP_OFFSET_PX) {
        return DrawerTopBarCollapse(collapsed = false, anchorIndex = 0, anchorOffset = 0)
    }
    val delta = drawerScrollDelta(state.anchorIndex, state.anchorOffset, index, offset)
    return when {
        delta >= DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX ->
            state.copy(collapsed = true, anchorIndex = index, anchorOffset = offset)
        delta <= -DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX ->
            state.copy(collapsed = false, anchorIndex = index, anchorOffset = offset)
        else -> state
    }
}

/** 顶栏最终是否显示：折叠了也不许在搜索态/多选态消失（⋮ 设置、状态点仍要可达）。 */
internal fun drawerTopBarVisible(
    state: DrawerTopBarCollapse,
    searchActive: Boolean,
    selecting: Boolean,
): Boolean = !state.collapsed || searchActive || selecting
