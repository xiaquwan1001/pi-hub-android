package dev.pi.hub

/**
 * 工作区组头状态指示器（platform-intent-r1 B-3，纯函数）：从 Ui.kt（Compose 渲染层）抽到纯 Kotlin 文件
 * （无 android/androidx/okhttp 导入），与 web `model-indicator.js#groupIndicator` 同优先级。
 */

/**
 * 工作区组头状态三态（dispatch-r12 A3）：有活跃（active/生成中）会话 ⇒ 蓝色转圈；
 * 否则若已有完成未读 ⇒ 绿色圆点；否则不显示。**活跃绝不借用绿点**（绿点只表示「已完成且有未读」）。
 */
internal enum class WorkspaceHeaderIndicator { SPINNER, UNREAD, NONE }

/** 组头指示器优先级纯函数：active 压过 unread；两者皆无 ⇒ NONE。 */
internal fun workspaceHeaderIndicator(hasActive: Boolean, hasUnread: Boolean): WorkspaceHeaderIndicator = when {
    hasActive -> WorkspaceHeaderIndicator.SPINNER
    hasUnread -> WorkspaceHeaderIndicator.UNREAD
    else -> WorkspaceHeaderIndicator.NONE
}
