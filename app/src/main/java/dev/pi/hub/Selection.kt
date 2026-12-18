package dev.pi.hub

/**
 * 侧边栏会话多选（D11 / `B-6`）的判据纯函数，口径对齐 web `selection-model.js#sessionIdsInGroup` 与
 * `selection.js`：全选范围 = 当前组；无选中项时工具条隐藏（取消最后一项 ⇒ 自动退出多选态）；
 * 多选态下单击一行只做选中，不打开会话 / 不抢折叠。
 *
 * 纯函数、无 Android 依赖（单测 `SelectionTest`）；渲染层（`Ui.kt`）与状态机（`ViewModel.kt`）只调用。
 */

/** 工具条 / 批量操作条是否显示：在多选态**且**至少选中一项（取消最后一项后工具条随之隐藏）。 */
internal fun selectionToolbarVisible(sessionSelection: Boolean, selectedCount: Int): Boolean =
    sessionSelection && selectedCount > 0

/** 多选态下单击会话行的去向。 */
internal enum class SessionRowTap { OPEN, TOGGLE }

/** 单击一行的去向：多选态 ⇒ 切换选中（不打开会话、不抢折叠）；否则打开会话。 */
internal fun sessionRowTap(sessionSelection: Boolean): SessionRowTap =
    if (sessionSelection) SessionRowTap.TOGGLE else SessionRowTap.OPEN

/** 全选范围 = 当前组：把调用方给的组内会话 id 归成选中集合（去空白、按原序去重）。 */
internal fun selectAllTargets(groupSessionIds: List<String>): Set<String> =
    groupSessionIds.filter { it.isNotBlank() }.toCollection(LinkedHashSet())

/** 切换一项后的选中集合；取消最后一项 ⇒ 空集（调用方据此退出多选态，工具条随之隐藏）。 */
internal fun toggledSelection(id: String, selected: Set<String>): Set<String> =
    if (id in selected) selected - id else selected + id

/** 切换一项后的多选态：取消最后一项 ⇒ 自动退出多选态（不残留「flag=true 但选中为空」的不可见退出态）。 */
internal fun sessionSelectionAfterToggle(currentlySelecting: Boolean, remaining: Set<String>): Boolean =
    currentlySelecting && remaining.isNotEmpty()
