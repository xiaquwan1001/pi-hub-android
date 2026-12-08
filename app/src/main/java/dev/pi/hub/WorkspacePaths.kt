package dev.pi.hub

/**
 * cwd 归一化（F-1：分组按字符串全等，`/w` 与 `/w/`、`/w/./` 会变成两个工作区）。
 *
 * 纯字符串按 POSIX 规则折叠：去首尾空白、合并重复 `/`、消掉 `.` 与 `..`、去尾 `/`（根 `/` 除外）。
 * **不展开 `~`**（那是客户端提交前的 `resolveHomePath` 的事），也不访问文件系统（同一输入永远同一输出，
 * 离线单测见 `WorkspacePathsTest`）。空/空白返回空串；相对路径原样折叠（服务端会拒绝非绝对 cwd）。
 */
internal fun normalizeCwd(raw: String?): String {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return ""
    if (s == "/") return "/"
    val absolute = s.startsWith("/")
    val parts = ArrayList<String>()
    for (seg in s.split('/')) {
        when (seg) {
            "", "." -> Unit
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
            else -> parts.add(seg)
        }
    }
    val body = parts.joinToString("/")
    return if (absolute) "/$body" else body.ifEmpty { "." }
}

/**
 * 工作区分组/搜索的统一 key（mobile-r14 #9）：先 [normalizeCwd]，再把前导 `~/` 用 [home] 展开，
 * 最后再折一次 —— 这样同一目录的 `~/work` 与 `/home/me/work` 不会再在抽屉里出现两遍。
 *
 * [home] 为空（还没从服务端拿到 home）时保留 `~` 原样：宁可暂时不展开，也不编造绝对路径。
 */
internal fun canonicalWorkspacePath(raw: String?, home: String?): String {
    val norm = normalizeCwd(raw)
    if (norm.isEmpty()) return ""
    val h = normalizeCwd(home).trimEnd('/')
    val expanded = when {
        h.isEmpty() || !h.startsWith("/") -> norm
        norm == "~" -> h
        norm.startsWith("~/") -> h + norm.removePrefix("~")
        else -> norm
    }
    return normalizeCwd(expanded)
}
