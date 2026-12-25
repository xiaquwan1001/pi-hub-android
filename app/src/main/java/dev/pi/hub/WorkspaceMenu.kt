package dev.pi.hub

/**
 * 工作区组头菜单项表 + 行长按触发契约（dual-client-align-r2 B-19 / B-20；U10=A / R-6）。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `WorkspaceMenuTest`；与网页
 * `pi-hub-web/model-menu.js#workspaceMenuActions` / `#rowMenuTrigger` 同值（跨端夹具
 * `workspace-menu-*`、`row-menu-trigger-*`）。渲染层只按返回的 id / slot 建菜单项。
 */

/** 行长按阈值（与交互规范 X1 / web `ROW_MENU_LONG_PRESS_MS` 同值 400ms）。 */
internal const val ROW_MENU_LONG_PRESS_MS = 400L

/** 菜单槽位：`menu` = 菜单内一项，`header` = 组头箭头（U10=A：android 保留箭头，不算漏项）。 */
internal const val MENU_SLOT_MENU = "menu"
internal const val MENU_SLOT_HEADER = "header"

/** 工作区组头菜单的一项：[id] 是唯一动作键，[slot] 是端槽位（`menu` / `header`）。 */
internal data class WorkspaceMenuAction(val id: String, val slot: String)

/**
 * 工作区组头菜单项表（唯一有序 action-id + 槽位）。
 *
 * - 空 `path`（未分类组）只留组头折叠项；
 * - 真实工作区：`export / share / copy-path / move /（已分组时 ungroup） / 固定(pin|unpin) /
 *   活跃标记(mark-inactive|unmark-inactive) / 隐藏或移出(hide|remove) / delete` + 末尾 `fold`（`slot = header`）；
 * - `grouped = true` ⇒ 在 `move` 之后加「移出分组」直达项 `ungroup`（web-group-ux-r2 D5；仅已分组时出现）；
 * - `custom = true` ⇒ 用 `remove`（从侧边栏移出自定义工作区）替代 `hide`。
 */
internal fun workspaceMenuActions(
    path: String,
    pinned: Boolean = false,
    inactive: Boolean = false,
    custom: Boolean = false,
    grouped: Boolean = false,
): List<WorkspaceMenuAction> {
    if (path.isEmpty()) return listOf(WorkspaceMenuAction("fold", MENU_SLOT_HEADER))
    return buildList {
        add(WorkspaceMenuAction("export", MENU_SLOT_MENU))
        add(WorkspaceMenuAction("share", MENU_SLOT_MENU))
        add(WorkspaceMenuAction("copy-path", MENU_SLOT_MENU))
        add(WorkspaceMenuAction("move", MENU_SLOT_MENU))
        if (grouped) add(WorkspaceMenuAction("ungroup", MENU_SLOT_MENU))
        add(WorkspaceMenuAction(if (pinned) "unpin" else "pin", MENU_SLOT_MENU))
        add(WorkspaceMenuAction(if (inactive) "unmark-inactive" else "mark-inactive", MENU_SLOT_MENU))
        add(WorkspaceMenuAction(if (custom) "remove" else "hide", MENU_SLOT_MENU))
        add(WorkspaceMenuAction("delete", MENU_SLOT_MENU))
        add(WorkspaceMenuAction("fold", MENU_SLOT_HEADER))
    }
}

/**
 * 行长按是否触发（B-20）：按住时长 `>=` 阈值即触发（399 不触发、400 触发）；非正值/坏阈值一律 false。
 * 触发后开的是与点 ⋮ 完全同一个菜单（目标一致，接线在渲染层）。
 */
internal fun rowMenuTrigger(pressedMs: Long, thresholdMs: Long = ROW_MENU_LONG_PRESS_MS): Boolean =
    pressedMs >= 0L && thresholdMs > 0L && pressedMs >= thresholdMs
