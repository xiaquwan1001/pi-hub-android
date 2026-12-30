package dev.pi.hub

/**
 * 文本转义公共 helper（client-audit 20261224 02-framework-reuse §4.2 A4 去重）。
 * 纯 Kotlin，不触平台白名单；JVM 单测 `JsonTextTest`。
 */

/**
 * 行式键值编码（`key \t 正文` 每行一条）的字段转义：`\` / `\n` / `\t` / `\r` 转义。
 * `Api.kt` 的已读表（[encodeReadAt]/[decodeReadAt]）与 `Drafts.kt` 的草稿表
 * （[encodeDrafts]/[decodeDrafts]）共用这一份（原先逐字复制了两遍）。
 */
internal fun escapeLineField(s: String): String {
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

/** [escapeLineField] 的逆：未知转义 `\x` 退化成 `x`（与两份旧实现同形）。 */
internal fun unescapeLineField(s: String): String {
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

/**
 * JSON 字符串字面量转义（含两侧双引号；`"` / `\` / `\n` / `\r` / `\t` / `\b` / `\f` 与其余 < 0x20 控制字符写 `\uXXXX`）。
 * 输出与 JVM/JS `JSON.stringify` 逐字同形（跨端夹具 `pins-*` / `workspace-groups-*` 钉住）。
 * `Pins.kt#serializePinned` 与 `WorkspaceGroups.kt#serializeWorkspaceGroups` 共用（原先逐字复制了两遍）。
 */
internal fun jsonString(value: String): String {
    val sb = StringBuilder(value.length + 2)
    sb.append('"')
    value.forEach { c ->
        when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c == '\b' -> sb.append("\\b")
            c == '\u000C' -> sb.append("\\f")
            c < ' ' -> sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> sb.append(c)
        }
    }
    sb.append('"')
    return sb.toString()
}
