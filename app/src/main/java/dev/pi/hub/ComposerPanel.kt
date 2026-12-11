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

/**
 * 「＋」面板的五项，顺序即展示顺序：图片 / 文件 / 推理强度 / 模型 / 插件。
 *
 * 附件两项走系统选择器，后三项沿用既有弹层入口（推理强度是面板内单行 chips）。
 */
fun composerPanelItems(): List<String> = listOf("图片", "文件", "推理强度", "模型", "插件")

/** 模式键切换后的气泡文案（两态）：[steer] = true 表示本轮插队（steer），false 表示排队（followUp）。 */
fun sendModeHint(steer: Boolean): String =
    if (steer) "已切到「插队」：这句话马上加进这一轮" else "已切到「排队」：等这一轮说完再发"
