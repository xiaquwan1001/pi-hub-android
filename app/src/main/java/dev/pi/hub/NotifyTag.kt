package dev.pi.hub

/**
 * pi-plugins 注入消息的标签（`【pi:<source>[:<kind>]】`，语法**冻结**，见 PLAN r6-compat §6 第 5 条）：
 * 插件投递的 kickoff/通知一律带这个前缀，用户手敲的消息没有。客户端据此把它们渲染成系统提示行，
 * 不按普通 user 气泡排（否则一次 handoff kickoff 的整段 brief 会像用户发言一样占屏）。
 *
 * 纯 Kotlin（离线单测 `NotifyTagTest`）：Ui.kt 只拿 [notifyTagOf] 的结果去画。
 */
internal data class NotifyTag(
    /** 投递方（`handoff`、`notify`、`subagent`…）。 */
    val source: String,
    /** 可选细分（`kickoff`、`result`…）；没有就是 null。 */
    val kind: String?,
    /** 标签之后的正文（已去掉首尾空白，可能为空串）。 */
    val body: String,
) {
    /** 标签本体的显示名：`pi:handoff:kickoff` / `pi:handoff`。 */
    val label: String get() = if (kind.isNullOrBlank()) "pi:$source" else "pi:$source:$kind"
}

/**
 * 合法标签：行首（允许前导空白）+ `【pi:` + 小写源名 + 可选 `:` + 小写 kind + `】` + 允许尾随空白。
 * 大小写、缺 `pi:` 前缀、缺右括号、标签出现在正文中间都**不**算标签——放宽会让普通用户消息
 * （例如复制粘贴的示例文本）也被当成系统提示。
 */
private val NOTIFY_TAG_RE = Regex("""^\s*【pi:([a-z0-9][a-z0-9_.-]*)(?::([a-z0-9][a-z0-9_.-]*))?】\s*""")

/** 认出注入标签并拆出正文；没有标签（或标签不合法）返回 null。 */
internal fun notifyTagOf(text: String): NotifyTag? {
    val m = NOTIFY_TAG_RE.find(text) ?: return null
    val kind = m.groupValues[2].takeIf { it.isNotEmpty() }
    return NotifyTag(
        source = m.groupValues[1],
        kind = kind,
        body = text.substring(m.range.last + 1).trim(),
    )
}
