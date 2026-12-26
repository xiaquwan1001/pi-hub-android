package dev.pi.hub

/**
 * 输入栏「＋」扩展面板与模式键气泡的纯函数/常量（无 Android 依赖，离线单测 [ComposerPanelTest]）。
 *
 * 出处：用户 2026-12-11 17:25 真机反馈——竖排动作列里的「闪电 + 插队」小字挤不下，输入框还被撑高。
 * 口径：① 模式键只留 icon，单击后用几秒气泡解释；② 低频功能收进「＋」面板，常驻只留高频两格；
 * ③ 输入框上方的常驻 chip 行整体删除（上下文 chip 直接去掉，已由回合结束统计代替）。
 */

/** 模式键切换后气泡的停留时长（用户口径「几秒」；InputBar 用它定时收起气泡）。 */
const val MODE_HINT_MS = 3000L

// ---------- composer-panel-toggle-r1：「＋」面板「只开」开合语义（纯 Kotlin，离线单测 ComposerPanelTest） ----------

/**
 * 「＋」面板开合状态机。
 *
 * 口径（用户 2026-12-19 真机反馈「点 × 收回后又迅速展开」，根因见
 * `docs/archive/composer-panel-toggle-r1/DIAGNOSIS.md`）：
 *  - 开合入口（输入栏 ＋ 键）**只开**：Ui.kt 里 `enabled = !expanded`，仅收起态写 `expanded = true`；
 *    展开态（图标已是 ×）点击不会跑自己的 onClick，那一下由 Popup 的 outside-dismiss 收起。
 *    android-queue-sheet-r1：排队徽标已改开独立底部弹出面板（`queueSheetOpen`），不再走本状态机。
 *  - 收起只走 [onDismiss]（Popup `onDismissRequest = { panelExpanded = false }` 与面板内 7 个项回调）。
 *
 * 为什么不能是 toggle：`PopupProperties(focusable = false)` 的窗口带 `FLAG_NOT_FOCUSABLE` ⇒ 隐含
 * `FLAG_NOT_TOUCH_MODAL`，点 × 的同一手势同时送两个窗口：DOWN 先给弹层 `ACTION_OUTSIDE` → [onDismiss]
 * （false），UP 再给宿主窗口的 clickable；toggle 会把刚写下的 false 翻回 true ⇒「收回后迅速又展开」。
 * 修复（用户 2026-12-19 真机复报「点 × 收回后又弹开」）：Ui.kt 的 Popup 改用
 * `PopupProperties(focusable = true)` 让弹层独占外部触摸（同一次点击不再透传宿主），toggle 禁令不变。
 *
 * [onAnchorTap] 的 [anchorEnabledAtDown] 是按下瞬间键是否可用（= !expanded 的快照）：展开态按下时它是
 * false，所以即使 DOWN 期间 Popup 已 dismiss 回 false，这次手势也不会被当成一次「开」。
 */
internal class ComposerPanelToggle(expanded: Boolean = false) {
    var expanded: Boolean = expanded
        private set

    /** 收起（Popup outside-dismiss / 面板内 7 个项回调）：无条件、幂等。 */
    fun onDismiss(): ComposerPanelToggle = apply { expanded = false }

    /** 「＋」键的一次点击：只开（按下时键不可用 ⇒ 不开）。 */
    fun onAnchorTap(anchorEnabledAtDown: Boolean): ComposerPanelToggle = apply {
        if (anchorEnabledAtDown) expanded = true
    }
}

/** 面板初始 / 收起后的状态（收起）：Ui.kt 的 `remember { mutableStateOf(panelAfterDismiss()) }` 用它。 */
internal fun panelAfterDismiss(): Boolean = false

/**
 * 「＋」面板的七项，顺序即展示顺序：图片 / 文件 / 用量 / 推理强度 / 模型 / 子代理 / 插件。
 *
 * 附件两项走系统选择器，后几项沿用既有弹层入口（推理强度是面板内单行 chips）。
 * ui-r17 T2（用户口径：「功能按钮里面添加一个查看计费和上下文的」）：复用回合末的用量弹窗，
 * 只加一个入口；「用量」偏高频，排在附件之后。
 * android-queue-sheet-r1（用户 2026-12-19 真机反馈：点排队徽标等价展开功能面板、排队项夹在功能菜单里）：
 * 「排队」移出本面板（原来 ui-r17 T4 的 queue 内联项已删），改由输入栏「排队 N」徽标打开
 * 独立底部弹出面板（Ui.kt InputBar 的 ModalBottomSheet 复用 ComposerPanelQueue）。
 * subagent-panel-entry-r1（用户 2026-12-13 17:58 截图：详情顶栏的子代理徽标把标题和 AI 工作状态挤掉了）：
 * 子代理是插件能力，入口搬进「＋」面板，紧挨「插件」排在末尾两项（面板里点它开既有列表覆盖层）。
 */
fun composerPanelItems(): List<String> =
    listOf("image", "file", "usage", "reasoning", "model", "subagent", "plugins")

/**
 * 面板一行的**显示文案**（i18n-r1）：[composerPanelItems] 给稳定 id（when 分支/顺序判据用），
 * 文案键 = `composer.panel.<id>`（zh-CN/en 表），随 locale 切换。
 */
fun composerPanelLabelKey(id: String): String = "composer.panel.$id"

/**
 * 「＋」面板「子代理」行的尾注：把徽标文案（[subagentBadgeText]）里的前缀（[Strings] 键
 * `subagent.badgePrefix`）去掉 —— 行标签已经是「子代理」，右侧只留计数。
 * 空串 / 空清单 ⇒ `null`（不画尾巴，行仍可点开列表）。
 */
fun composerSubagentTrailing(badge: String): String? {
    val prefix = Strings.t("subagent.badgePrefix")
    val tail = badge.removePrefix(prefix).trim()
    return tail.takeIf { it.isNotEmpty() && it != prefix.trim() }
}

// ---------- dispatch-r5 lane A1 / DUAL-CLIENT-ALIGN #A2：「＋」面板「插件」行只留本会话可做的事 ----------

/** 面板「插件」弹层的指路句：全局插件信息（主机已安装 / hub 已加载 / 客户端接入点）在设置页。 */
val COMPOSER_PLUGIN_HINT: String get() = Strings.t("composer.pluginHint")

/** 弹层正文段：插件注入的斜杠命令。 */
const val COMPOSER_PLUGIN_SEGMENT_COMMANDS = "commands"

/** 弹层正文段：本会话没有插件注入命令时的空态。 */
const val COMPOSER_PLUGIN_SEGMENT_EMPTY = "empty"

/** 弹层正文段：指路句（[COMPOSER_PLUGIN_HINT]）。 */
const val COMPOSER_PLUGIN_SEGMENT_HINT = "hint"

/**
 * 「＋」面板「插件」弹层的正文段（顺序即展示顺序）：**只**有本会话/本客户端可做的事 ——
 * 插件注入的斜杠命令（`/v1/commands` 里 `source == "extension"` 的那些）+ 一句指路。
 *
 * 主机已安装 / hub 已加载 / 客户端接入点是**全局**信息，已搬去 设置 → 插件（用户 2026-12-13 17:58
 * 口径：会话级入口不该列出全局主机安装/生效的插件）⇒ 返回值里永远不出现 `host`/`hub`/`clients`。
 */
fun composerPluginEntryItems(extensionCommandCount: Int): List<String> =
    if (extensionCommandCount > 0) {
        listOf(COMPOSER_PLUGIN_SEGMENT_COMMANDS, COMPOSER_PLUGIN_SEGMENT_HINT)
    } else {
        listOf(COMPOSER_PLUGIN_SEGMENT_EMPTY, COMPOSER_PLUGIN_SEGMENT_HINT)
    }

/** 模式键切换后的气泡文案（两态）：[steer] = true 表示本轮插队（steer），false 表示排队（followUp）。 */
fun sendModeHint(steer: Boolean): String =
    if (steer) Strings.t("composer.sendMode.steer") else Strings.t("composer.sendMode.followUp")
