package dev.pi.hub

/**
 * 固定会话 / 固定工作区 + 拖拽排序前置（PLAN pin-reorder-r1 §1.2，纯 Kotlin：不引用 Android / Compose，
 * 离线单测 `PinsTest`）。
 *
 * 固定项存成**有序列表**（不是集合）：列表顺序就是抽屉里的展示顺序。本轮只落前置，手势下一轮接。
 */

/**
 * P-3③：本轮**不出**拖拽手势（没有 pointerInput / drag 检测），只把「拖拽落定」之后的唯一写入口
 * [movePinned] 与展示排序 [pinnedFirst] 落地并单测。
 *
 * 下一轮怎么接：给抽屉里的固定行加拖拽手势 → 落定时拿到 `from`/`to` 两个下标 →
 * `movePinned(pins, from, to)` → 把结果写回 Prefs（`pinnedSessions` / `pinnedWorkspaces`）并
 * `_state.update`；展示侧本来就走 [pinnedFirst]，顺序变化立刻生效，不需要额外刷新。
 */
const val REORDER_GESTURE_ENABLED = false

/**
 * 固定项按 [pinnedIds] 的顺序排在前面，其余保持输入顺序（稳定）。
 *
 * [idOf] 把条目映射成 id；在 [pinnedIds] 里找不到的条目（已删除的会话 / 重命名过的工作区）
 * 就当普通条目处理，不报错。空 pins / 空列表原样返回。
 */
fun <T> pinnedFirst(items: List<T>, pinnedIds: List<String>, idOf: (T) -> String): List<T> {
    if (items.isEmpty() || pinnedIds.isEmpty()) return items
    val rank = HashMap<String, Int>(pinnedIds.size)
    pinnedIds.forEachIndexed { i, id -> rank.putIfAbsent(id, i) }
    val pinned = items.filter { rank.containsKey(idOf(it)) }.sortedBy { rank.getValue(idOf(it)) }
    if (pinned.isEmpty()) return items
    val rest = items.filterNot { rank.containsKey(idOf(it)) }
    return pinned + rest
}

/**
 * 有序列表移动（拖拽落地时唯一的写入口）：把 [from] 处的元素挪到 [to]。
 *
 * 越界（含 `from`/`to` 不在 `list.indices` 里，例如 id 已不存在算出的 -1）或同位置 → 原样返回。
 */
fun movePinned(list: List<String>, from: Int, to: Int): List<String> {
    if (from !in list.indices || to !in list.indices || from == to) return list
    val out = list.toMutableList()
    out.add(to, out.removeAt(from))
    return out
}

/**
 * 固定 / 取消固定（幂等）：已在表里再点一次 = 取消；新固定项**追加到末尾**
 * （置顶区内的最终顺序由用户后续拖拽决定，见 [REORDER_GESTURE_ENABLED]）。空 id 不改表。
 */
fun togglePinned(list: List<String>, id: String): List<String> {
    if (id.isBlank()) return list
    return if (id in list) list.filterNot { it == id } else list.distinct() + id
}

/**
 * 解析 Prefs 里的 JSON 字符串数组：坏值 / 缺失 / 非数组 → 空表（不崩、不清别人的数据），
 * 重复项按首次出现去重保序。
 *
 * 手写最小 JSON 扫描器（不引 `org.json`）：本地单测跑在 JVM 上，Android 的 `org.json` 只是桩，
 * 用它会触发 "not mocked"。写入侧是 [serializePinned]，格式由本文件独占。
 */
fun parsePinned(raw: String?): List<String> {
    val text = raw?.trim().orEmpty()
    if (text.length < 2 || text.first() != '[' || text.last() != ']') return emptyList()
    val end = text.length - 1
    val out = ArrayList<String>()
    var i = 1
    // true = 期待下一个元素（数组开头 / 逗号之后）
    var expectValue = true
    while (i < end) {
        when (val ch = text[i]) {
            ' ', '\n', '\r', '\t' -> i++
            ',' -> {
                if (expectValue) return emptyList() // 连续逗号 / 前导逗号
                expectValue = true
                i++
            }
            '"' -> {
                if (!expectValue) return emptyList() // 元素之间缺逗号
                i++
                val sb = StringBuilder()
                var closed = false
                while (i < end) {
                    val c = text[i]
                    if (c == '"') {
                        closed = true
                        i++
                        break
                    }
                    if (c != '\\') {
                        sb.append(c)
                        i++
                        continue
                    }
                    i++
                    if (i >= end) return emptyList()
                    when (val esc = text[i]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            if (i + 4 >= end) return emptyList()
                            val code = text.substring(i + 1, i + 5).toIntOrNull(16) ?: return emptyList()
                            sb.append(code.toChar())
                            i += 4
                        }
                        else -> return emptyList()
                    }
                    i++
                }
                if (!closed) return emptyList()
                out += sb.toString()
                expectValue = false
            }
            else -> return emptyList() // 非字符串元素 / 非法字符
        }
    }
    if (expectValue && out.isNotEmpty()) return emptyList() // 尾随逗号
    return out.distinct()
}

/** [parsePinned] 的逆：写成 JSON 字符串数组（去重保序，与写入侧同一口径）。 */
fun serializePinned(list: List<String>): String =
    list.distinct().joinToString(separator = ",", prefix = "[", postfix = "]") { escapeJsonString(it) }

private fun escapeJsonString(value: String): String {
    val sb = StringBuilder(value.length + 2)
    sb.append('"')
    value.forEach { c ->
        when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c < ' ' -> sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> sb.append(c)
        }
    }
    sb.append('"')
    return sb.toString()
}
