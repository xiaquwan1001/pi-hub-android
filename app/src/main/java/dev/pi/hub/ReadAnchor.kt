package dev.pi.hub

/**
 * 阅读焦点锚定（mobile-r12 F3）。
 *
 * 背景：列表是 `reverseLayout`（第 0 项 = 最底部），LazyColumn 记住的是「第一条可见项的 index + 偏移」，
 * 不是「哪条消息」。所以**在用户下方插入新条目**（AI 多出一个「过程」块、正文气泡换成过程组、
 * 工具卡新起一段）都会让 index 整体后移一格 ⇒ 屏幕内容**离散地跳一段**，正读着的段落被顶走。
 *
 * 口径（用户要求）：**没贴底时，阅读焦点不受新内容影响**；贴底时才跟随（那由 `shouldFollowBottom`
 * 的老逻辑负责）。做法是拿消息 key 当锚：内容一变就把同一条消息放回原来的偏移。
 */
internal data class ReadAnchor(
    /** 消息/过程组的稳定 key（`ChatMessage.key` / `ProcessGroup.key`）。 */
    val key: Any,
    /** 它在视口里的位置（与 `LazyListState.firstVisibleItemScrollOffset` 同口径）。 */
    val offsetPx: Int,
)

internal sealed interface AnchorAction {
    /** 用户自己在滚 / 已贴底 / 锚点已不可用：把锚点重设到当前位置（null = 不再锚定）。 */
    data class Rebase(val anchor: ReadAnchor?) : AnchorAction

    /** 内容变化把阅读焦点推走了：把 [anchor] 那条放回它原来的偏移。 */
    data class Restore(val anchor: ReadAnchor) : AnchorAction
}

/**
 * 根据「上一帧的锚点」与「这一帧的第一条可见项」决定要不要纠偏（纯函数，单测在 `ReadAnchorTest`）。
 *
 * 优先级：空列表 > 用户正在滚（跟随用户落点）> 已贴底（交给跟随逻辑）> 首次记锚点 >
 *        位置没变（什么都不做）> 位置变了（纠回去）。
 */
internal fun anchorAction(
    held: ReadAnchor?,
    firstKey: Any?,
    firstOffsetPx: Int,
    atBottom: Boolean,
    scrolling: Boolean,
): AnchorAction {
    if (firstKey == null) return AnchorAction.Rebase(null)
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
