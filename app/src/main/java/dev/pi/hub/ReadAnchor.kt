package dev.pi.hub

/**
 * 阅读焦点锚定（mobile-r12 F3，mobile-r14 #1/#2 把 key 改成**消息 key**）。
 *
 * 背景：列表是 `reverseLayout`（第 0 项 = 最底部），LazyColumn 记住的是「第一条可见项的 index + 偏移」，
 * 不是「哪条消息」。所以**在用户下方插入新条目**（AI 多出一个「过程」块、正文气泡换成过程组、
 * 工具卡新起一段）都会让 index 整体后移一格 ⇒ 屏幕内容**离散地跳一段**，正读着的段落被顶走。
 *
 * 口径（用户要求）：**没贴底时，阅读焦点不受新内容影响**；贴底时才跟随（那由 `shouldFollowBottom`
 * 的老逻辑负责）。做法是拿消息 key 当锚：内容一变就把同一条消息放回原来的偏移。
 *
 * 为什么不能拿展示项 key 当锚：过程组的 key 是负数命名空间 `-首条消息 key`，而「尾部回答并入过程组」
 * 时组 key 会从一个正数消息 key 变成另一个负数 key —— 锚点随之失效，列表就跳（用户 #2 的抖动）。
 * 消息 key 在一轮里是稳定的：组内含这条消息就能恢复。
 */
internal data class ReadAnchor(
    /** 锚定那条消息的 key（`ChatMessage.key`；过程组取组内第一条消息的 key）。 */
    val key: Long,
    /** 它在视口里的位置（与 `LazyListState.firstVisibleItemScrollOffset` 同口径）。 */
    val offsetPx: Int,
)

internal sealed interface AnchorAction {
    /** 用户自己在滚 / 已贴底 / 锚点已不可用：把锚点重设到当前位置（null = 不再锚定）。 */
    data class Rebase(val anchor: ReadAnchor?) : AnchorAction

    /** 内容变化把阅读焦点推走了：把 [anchor] 那条放回它原来的偏移。 */
    data class Restore(val anchor: ReadAnchor) : AnchorAction
}

/** 展示项对应的锚点消息 key：单条就是它自己，过程组是组内第一条消息（组 key 是负数，不能用）。 */
internal fun anchorKeyOf(item: DisplayItem): Long = when (item) {
    is DisplayItem.Single -> item.msg.key
    is DisplayItem.Process -> item.group.messages.first().key
}

/**
 * 锚点消息在展示项列表里的位置（纯函数，单测 `DisplayKeyTest`）：
 *
 * ① 组的**任意一条**成员消息命中即可（尾部回答并入过程组后，锚点仍能落到同一个组上）；
 * ② 找不到再退回旧口径的展示 key（历史锚点可能存的是组 key `-首条消息 key` 或正数消息 key）；
 * ③ 都没有返回 -1（调用方认当前落点，不无限重试）。
 */
internal fun resolveAnchorIndex(items: List<DisplayItem>, anchorKey: Long): Int {
    val byMessage = items.indexOfFirst { item ->
        when (item) {
            is DisplayItem.Single -> item.msg.key == anchorKey
            is DisplayItem.Process -> item.group.messages.any { it.key == anchorKey }
        }
    }
    if (byMessage >= 0) return byMessage
    return items.indexOfFirst { it.key == anchorKey || it.key == -anchorKey }
}

/**
 * 根据「上一帧的锚点」与「这一帧的第一条可见项」决定要不要纠偏（纯函数，单测在 `ReadAnchorTest`）。
 *
 * 优先级：空列表 > 会话刚切换（旧锚点属于上一个会话，必须丢弃）> 用户正在滚（跟随用户落点）>
 *        已贴底（交给跟随逻辑）> 首次记锚点 > 位置没变（什么都不做）> 位置变了（纠回去）。
 */
internal fun anchorAction(
    held: ReadAnchor?,
    firstKey: Long?,
    firstOffsetPx: Int,
    atBottom: Boolean,
    scrolling: Boolean,
    sessionChanged: Boolean = false,
): AnchorAction {
    if (firstKey == null) return AnchorAction.Rebase(null)
    if (sessionChanged) return AnchorAction.Rebase(null)
    val current = ReadAnchor(firstKey, firstOffsetPx)
    if (scrolling) return AnchorAction.Rebase(current)
    if (atBottom) return AnchorAction.Rebase(null)
    if (held == null) return AnchorAction.Rebase(current)
    if (held.key == firstKey && held.offsetPx == firstOffsetPx) return AnchorAction.Rebase(held)
    return AnchorAction.Restore(held)
}

/**
 * 「从别处回到这个会话，期间有新内容」是否需要拍回最底部（mobile-r12 F4）。
 * 判据只认「消息条数变了」：同一会话里用户在读历史不算新内容（那是 F3 的锚定语义）。
 */
internal fun shouldSnapOnResume(countAtPause: Int?, countNow: Int): Boolean =
    countAtPause != null && countNow != countAtPause

/**
 * 列表滚动位置的一帧快照（[MessageList] 的跟随闩锁只看这两个量）。
 * 列表是 `reverseLayout`（第 0 项 = 最底部），`index` 越大越旧。
 */
internal data class ScrollPos(val index: Int, val offsetPx: Int) {
    /** 精确贴底：第 0 项且偏移 0（跟随闩锁只认这个位置，不认 32px 容差）。 */
    val atBottom: Boolean get() = index == 0 && offsetPx == 0
}

/**
 * 跟随闩锁（chat-scroll-r1 S5）：用户在滚动中把视图翻向**更旧**的方向（index 变大，或同 index 偏移变大）
 * 就关掉自动贴底；回到最底才重新打开。非滚动帧（布局/内容变化触发的 index 漂移）**不改变**闩锁 ——
 * 否则流式落地把 index 顶一格也会被误判成「用户上翻」。
 *
 * 为什么不用 32px 容差（[shouldFollowBottom]）：刚起手上滑时 offset < 32px 仍被当成贴底，
 * 任何流式增量都会 `scrollToItem(0)`，这正是「进会话刚上翻就被拽回底部」的第三条根因。
 */
internal fun shouldKeepFollowing(
    prev: ScrollPos,
    next: ScrollPos,
    scrolling: Boolean,
    following: Boolean,
): Boolean {
    if (!scrolling) return following
    if (next.atBottom) return true
    val towardsOlder = next.index > prev.index ||
        (next.index == prev.index && next.offsetPx > prev.offsetPx)
    return if (towardsOlder) false else following
}

/**
 * 是否允许自动贴底：显式意图（用户自己发消息）无条件贴底；其余自动贴底必须
 * `following == true` **且** 当前仍在贴底。`following == false` 时即使 [atBottom] 为 true 也不许贴
 * （用户正在读历史，任何二次内容落地/流式增量都不能把他拽下去）。
 */
internal fun shouldAutoSnap(following: Boolean, atBottom: Boolean, explicit: Boolean): Boolean =
    explicit || (following && atBottom)
