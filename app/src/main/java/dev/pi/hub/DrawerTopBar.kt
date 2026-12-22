package dev.pi.hub

/**
 * 抽屉顶栏（π 圆标 + "Pi" + 状态点 + ⋮ 设置）与分档顶栏（新建对话 / 新建工作区）随列表滚动收起/上滑唤回
 * （user-todo-20261222-r2 R3；2026-12-23 修「滚到底部时折叠自身把布局顶回、又被当成反向滚动」的自反馈抽搐）。
 *
 * 出处：所有者 2026-12-22 口述——「安卓侧边栏往下滚动时隐藏最顶栏，上滑时唤回」。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `DrawerTopBarCollapseTest` 钉住真值表与阴控。
 * 判据：
 * - 回到顶部（index 0 且 offset ≤ [DRAWER_TOP_BAR_TOP_OFFSET_PX]，与既有 `headerLevel` 的 `offset > 24` 同口径）
 *   ⇒ 顶栏显示，定锚点回零；
 * - 相对上次定锚点往下滚（首可见 index/offset 增大）≥ [DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX] ⇒ 收起，
 *   但**先看可达滚动余量**（[drawerScrollRoomForwardPx]）：余量不足 [DRAWER_COLLAPSE_ROOM_RESERVE_DP] 时
 *   不许收起——收起会减少 header 高度、在底部重新 clamp 滚动位置，反而被下一步当成「上滑」唤回；
 * - 相对上次定锚点往上滑（首可见 index/offset 减小）≥ [DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX] ⇒ 唤回；
 * - 已在底部（余量 0）时位置自己往回跳（viewport 被撑大后的 clamp）⇒ 只重新定锚、不改折叠态（排除布局反馈）；
 * - 位移不足阈值（手指小抖/回弹）⇒ 折叠态与定锚点都保持（不闪烁）；
 * - 搜索态（输入框展开或有检索词）与多选工具条期间强制显示（⋮ 设置与状态点仍可达）。
 *
 * 消费方：`Ui.kt#DrawerContent` —— 只在 `listState` 滚动/布局元数据变化时经 snapshotFlow 推进，
 * 不碰 `rows` key 真源、`DrawerAnchor`/`planDrawerRestore` 与既有 `headerLevel` 逐级收起。
 */

/** 位移阈值（px）：小于它的来回抖动不改变顶栏显隐。 */
internal const val DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX = 48

/** 回顶判据（与既有 `headerLevel` 的 `offset > 24` 同口径）：index 0 且 offset 不超过它也当「在顶部」。 */
internal const val DRAWER_TOP_BAR_TOP_OFFSET_PX = 24

/**
 * 折叠前要求的可达滚动余量（dp）：要盖住顶栏（~60dp）+ 两行动作栏（各 ~43dp）收起时减掉的总高度
 * （约 146dp，字体放大也留余量）。只是「近底部保护」，长列表滚到 48px 时余量远大于它，收起时机不变。
 */
internal const val DRAWER_COLLAPSE_ROOM_RESERVE_DP = 220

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

/**
 * 列表还能往下滚多少 px（可达滚动余量）。最后一条已在可见范围且是列表最后一条时，
 * 用「视口高度 - 底部 contentPadding - 最后一条底部」算；下面还有条目则视为余量无限。
 * 视口高度由 `LazyColumn` 的 onSizeChanged 实测（避免依赖 layoutInfo.viewportEndOffset 的 padding 口径）。
 */
internal fun drawerScrollRoomForwardPx(
    lastVisibleIndex: Int,
    totalItemsCount: Int,
    lastVisibleItemOffset: Int,
    lastVisibleItemSize: Int,
    viewportHeightPx: Int,
    afterContentPaddingPx: Int,
): Int {
    if (totalItemsCount <= 0 || lastVisibleIndex < 0) return 0
    if (lastVisibleIndex < totalItemsCount - 1) return Int.MAX_VALUE
    if (viewportHeightPx <= 0) return 0
    return (viewportHeightPx - afterContentPaddingPx - (lastVisibleItemOffset + lastVisibleItemSize))
        .coerceAtLeast(0)
}

/** 一步滚动推进：喂入首可见行位置与可达余量，得到新的折叠态（纯函数，可离线单测）。 */
internal fun stepDrawerTopBarCollapse(
    state: DrawerTopBarCollapse,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    scrollRoomPx: Int = Int.MAX_VALUE,
    collapseRoomReservePx: Int = 0,
): DrawerTopBarCollapse {
    val index = firstVisibleItemIndex.coerceAtLeast(0)
    val offset = firstVisibleItemScrollOffset.coerceAtLeast(0)
    if (index == 0 && offset <= DRAWER_TOP_BAR_TOP_OFFSET_PX) {
        return DrawerTopBarCollapse(collapsed = false, anchorIndex = 0, anchorOffset = 0)
    }
    val room = scrollRoomPx.coerceAtLeast(0)
    val reserve = collapseRoomReservePx.coerceAtLeast(0)
    val delta = drawerScrollDelta(state.anchorIndex, state.anchorOffset, index, offset)
    // 滚到底部（余量 0）时位置往回跳只可能是折叠自身把 viewport 撑大后的 clamp，不是用户上滑：
    // 只把定锚点挪到当前位置，折叠态保持，免得「收起→clamp→误判上滑→展开→又收起」抽搐。
    if (room == 0 && delta < 0) {
        return state.copy(anchorIndex = index, anchorOffset = offset)
    }
    return when {
        delta >= DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX ->
            if (room >= reserve) {
                state.copy(collapsed = true, anchorIndex = index, anchorOffset = offset)
            } else {
                // 余量不足时不许收起（否则收起本身会把滚动位置 clamp 回去触发反向判据）；只重新定锚。
                state.copy(anchorIndex = index, anchorOffset = offset)
            }
        delta <= -DRAWER_TOP_BAR_COLLAPSE_THRESHOLD_PX ->
            state.copy(collapsed = false, anchorIndex = index, anchorOffset = offset)
        else -> state
    }
}

/**
 * 不滚动（手势已结束 / 程序滚动落地）时只同步定锚点、不按位移方向改变折叠态：
 * 回顶则展开，否则保持折叠态并把锚点落到当前位置，避免陈旧锚点把后续真实滚动误算成超阈值。
 */
internal fun settleDrawerTopBarCollapse(
    state: DrawerTopBarCollapse,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
): DrawerTopBarCollapse {
    val index = firstVisibleItemIndex.coerceAtLeast(0)
    val offset = firstVisibleItemScrollOffset.coerceAtLeast(0)
    if (index == 0 && offset <= DRAWER_TOP_BAR_TOP_OFFSET_PX) {
        return DrawerTopBarCollapse(collapsed = false, anchorIndex = 0, anchorOffset = 0)
    }
    return state.copy(anchorIndex = index, anchorOffset = offset)
}

/**
 * 分档顶栏（0=三行全在，1=收起「新建工作区」，2=只剩常驻搜索行）的状态推进：
 * 目标档位仍按首可见位置（与旧 derivedStateOf 同口径），但升档（收起）同样要过可达余量门槛，
 * 否则近底部时会「收起→clamp→档位回落→展开→又收起」。
 */
internal fun stepDrawerHeaderLevel(
    level: Int,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    scrollRoomPx: Int = Int.MAX_VALUE,
    collapseRoomReservePx: Int = 0,
): Int {
    val index = firstVisibleItemIndex.coerceAtLeast(0)
    val offset = firstVisibleItemScrollOffset.coerceAtLeast(0)
    val target = when {
        index >= 3 -> 2
        index >= 1 || offset > 24 -> 1
        else -> 0
    }
    val current = level.coerceIn(0, 2)
    if (target > current && scrollRoomPx.coerceAtLeast(0) < collapseRoomReservePx.coerceAtLeast(0)) {
        return current
    }
    return target
}

/** 顶栏最终是否显示：折叠了也不许在搜索态/多选态消失（⋮ 设置、状态点仍要可达）。 */
internal fun drawerTopBarVisible(
    state: DrawerTopBarCollapse,
    searchActive: Boolean,
    selecting: Boolean,
): Boolean = !state.collapsed || searchActive || selecting
