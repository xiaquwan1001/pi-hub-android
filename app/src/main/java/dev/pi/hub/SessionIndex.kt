package dev.pi.hub

/**
 * 会话索引信息（会话行 ⋮「复制会话索引信息」的输入）：只含恢复会话需要的 id / 标题 / 工作目录。
 * 空字段整行省略。
 */
data class SessionIndexInfo(
    val id: String? = null,
    val title: String? = null,
    val cwd: String? = null,
)

/**
 * JS `/\s+/` 的同一批空白字符（含 NBSP / 全角空格 / 行分隔符）：
 * 标题压平要与 web `sessionResumeInfoText` 逐字一致，默认 Kotlin `\s` 不含这批 Unicode 空白。
 */
private val INDEX_WHITESPACE = Regex("[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+")

/**
 * 会话索引信息正文（纯函数，JVM 单测可跑）：与 web `model-format.js#sessionResumeInfoText` 逐行同文。
 * 只保留 resume 命令（原版 pi TUI 退出提示同形）+ 标题 + 工作目录，空字段整行省略。
 */
internal fun sessionResumeInfoText(info: SessionIndexInfo = SessionIndexInfo()): String {
    val id = info.id.orEmpty().trim()
    val title = info.title.orEmpty().replace(INDEX_WHITESPACE, " ").trim()
    val cwd = info.cwd.orEmpty().trim()
    val lines = ArrayList<String>()
    lines += "To resume this session:"
    if (id.isNotEmpty()) lines += "pi --session $id"
    if (title.isNotEmpty()) lines += "title: $title"
    if (cwd.isNotEmpty()) lines += "cwd: $cwd"
    return lines.joinToString("\n")
}
