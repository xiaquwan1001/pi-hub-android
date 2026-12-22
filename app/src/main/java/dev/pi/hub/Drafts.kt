package dev.pi.hub

/**
 * 输入框草稿的键（r10 F7：草稿按会话隔离；user-todo-20261222 R6 D5/D6：再加主机维度）。
 *
 * - 已有会话（含「项目里的空会话」）→ 按会话 id：各自独立一份；
 * - 新会话窗口（`currentId == null`）→ 按工作区（cwd）：同一项目共用一个「新开窗口」草稿，
 *   切到别的项目再切回来，没发出去的草稿还在；
 * - **按主机作用域**（[draftKeyForHost]）：`s@<hostId>:<id>` / `n@<hostId>:<dir>`。两台主机同路径
 *   `/home/x/proj` 或同名会话 id 的新会话草稿/附件不再互串（旧的无主机前缀键由
 *   [migrateDraftKeysForHost] 一次性改写给首个主机）；没有主机（首次连接页）时退回旧形 `s:<id>`/`n:<dir>`。
 */
internal fun draftKeyOf(hostId: String?, sessionId: String?, activeCwd: String, cwd: String): String {
    val id = sessionId?.trim().orEmpty()
    val base = if (id.isNotEmpty()) {
        "s:$id"
    } else {
        val dir = activeCwd.trim().ifBlank { cwd.trim() }
        "n:${dir.ifBlank { "-" }}"
    }
    return draftKeyForHost(base, hostId)
}

/**
 * 给旧的草稿键（`s:<id>` / `n:<dir>`）套上主机作用域（`s@<hostId>:<id>` / `n@<hostId>:<dir>`）。
 * 幂等：已经带 `s@`/`n@` 前缀的键原样返回；没有 hostId 时原样返回（无主机 = legacy 形）。
 */
internal fun draftKeyForHost(key: String, hostId: String?): String {
    val h = hostId?.trim().orEmpty()
    if (h.isEmpty()) return key
    return when {
        key.startsWith("s:") -> "s@$h:${key.removePrefix("s:")}"
        key.startsWith("n:") -> "n@$h:${key.removePrefix("n:")}"
        else -> key
    }
}

/** 把 legacy 全局 `drafts` 表（键无主机维度）整体改写成首个主机的形态（幂等；判断在 `PrefsKeys` / `Prefs`）。 */
internal fun migrateDraftKeysForHost(map: Map<String, String>, hostId: String?): Map<String, String> {
    if (hostId.isNullOrBlank() || map.isEmpty()) return map
    val out = LinkedHashMap<String, String>(map.size)
    for ((k, v) in map) out[draftKeyForHost(k, hostId)] = v
    return out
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

/**
 * 切主机（selectHost）前是否把内存 `_drafts` 落盘到旧主机的 scope。
 *
 * 只有旧激活主机**仍在名单里**才写（REVIEW-android-host-isolation P1）：`deleteHost` 删掉激活主机后
 * `prefs.hosts` 里已经没有它，而 `prefs.drafts` 的 setter 按 `activeHostProfile()`（激活 id 失效退第一台）
 * 解析出幸存主机 B 的 scope；此时无条件 flush 会把被删主机 A 的草稿表整份写进 `drafts.<B>`，覆盖 B 的草稿。
 */
internal fun shouldFlushDraftsOnHostSwitch(oldHostId: String, hosts: List<HostProfile>): Boolean =
    oldHostId.isNotBlank() && hosts.any { it.id == oldHostId }

/**
 * 删主机后从内存草稿/附件表里丢掉被删主机的键（`s@<hostId>:` / `n@<hostId>:`，REVIEW P2 内存残留）。
 * 带冒号的前缀精确匹配：`host-a` 不会误伤 `host-a2`；空 hostId 原样返回（无主机 = legacy 形）。
 */
internal fun <T> withoutHostDraftKeys(map: Map<String, T>, hostId: String): Map<String, T> {
    val h = hostId.trim()
    if (h.isEmpty()) return map
    val sPrefix = "s@$h:"
    val nPrefix = "n@$h:"
    return map.filterKeys { !it.startsWith(sPrefix) && !it.startsWith(nPrefix) }
}
