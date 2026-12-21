package dev.pi.hub

/**
 * 会话动作入口清单（dual-client-align-r2 B-10；U1=B：双端保留现有顶栏直达 + 面板，**项表唯一**，
 * 入口位置端适配）。纯 Kotlin（无 Android / Compose 依赖），离线单测 `SessionActionsTest`；
 * 渲染层（Ui.kt）只按返回的 id 表挂入口，不得重复定义同名纯函数（A14）。
 */

/**
 * 唯一有序会话动作项表：fork / export / share / compact / entries / usage。
 * 与网页 `pi-hub-web/model-actions.js#SESSION_ACTION_IDS` 同序（跨端夹具 `session-actions-*`）。
 */
internal val SESSION_ACTION_IDS: List<String> =
    listOf("fork", "export", "share", "compact", "entries", "usage")

/** 会话动作入口清单：会话已打开才给入口；无会话返回空表（不画不可用的入口）。 */
internal fun sessionActionIds(hasSession: Boolean): List<String> =
    if (hasSession) SESSION_ACTION_IDS.toList() else emptyList()
