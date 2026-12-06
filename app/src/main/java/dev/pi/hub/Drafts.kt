package dev.pi.hub

/**
 * 输入框草稿的键（r10 F7：草稿按会话隔离）。
 *
 * - 已有会话（含「项目里的空会话」）→ 按会话 id：各自独立一份；
 * - 新会话窗口（`currentId == null`）→ 按工作区（cwd）：同一项目共用一个「新开窗口」草稿，
 *   切到别的项目再切回来，没发出去的草稿还在。
 */
internal fun draftKeyOf(sessionId: String?, activeCwd: String, cwd: String): String {
    val id = sessionId?.trim().orEmpty()
    if (id.isNotEmpty()) return "s:$id"
    val dir = activeCwd.trim().ifBlank { cwd.trim() }
    return "n:${dir.ifBlank { "-" }}"
}

/** 草稿表上限：超过就丢最早写入的（输入窗口是短期状态，不做无限历史）。 */
internal const val DRAFT_MAX_ENTRIES = 40

/**
 * 草稿落盘/还原：`key \t 正文` 每行一条，正文里的 `\` / `\n` / `\t` / `\r` 转义。
 * 手写编码而不是 JSON：`org.json` 在 JVM 单测里是空桩，用纯字符串才能离线测。
 */
internal fun encodeDrafts(map: Map<String, String>): String {
    if (map.isEmpty()) return ""
    val kept = map.entries.filter { it.value.isNotBlank() }.takeLast(DRAFT_MAX_ENTRIES)
    return kept.joinToString("\n") { (k, v) -> "${escapeDraft(k)}\t${escapeDraft(v)}" }
}

internal fun decodeDrafts(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    val out = LinkedHashMap<String, String>()
    for (line in raw.split("\n")) {
        val i = line.indexOf('\t')
        if (i <= 0) continue
        val key = unescapeDraft(line.substring(0, i))
        val text = unescapeDraft(line.substring(i + 1))
        if (key.isNotEmpty() && text.isNotBlank()) out[key] = text
    }
    return out
}

private fun escapeDraft(s: String): String {
    val sb = StringBuilder(s.length + 8)
    for (ch in s) {
        when (ch) {
            '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n")
            '\t' -> sb.append("\\t")
            '\r' -> sb.append("\\r")
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

private fun unescapeDraft(s: String): String {
    val sb = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
        val ch = s[i]
        if (ch != '\\' || i + 1 >= s.length) {
            sb.append(ch); i++; continue
        }
        when (val n = s[i + 1]) {
            'n' -> sb.append('\n')
            't' -> sb.append('\t')
            'r' -> sb.append('\r')
            '\\' -> sb.append('\\')
            else -> sb.append(n)
        }
        i += 2
    }
    return sb.toString()
}
