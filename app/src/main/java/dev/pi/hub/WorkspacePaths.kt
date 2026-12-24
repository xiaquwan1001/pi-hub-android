package dev.pi.hub

/**
 * cwd 归一化（F-1：分组按字符串全等，`/w` 与 `/w/`、`/w/./` 会变成两个工作区）。
 *
 * 纯字符串按 POSIX 规则折叠：合并重复 `/`、消掉 `.` 与 `..`、去尾 `/`（根 `/` 除外）。
 * 与 web `normalizeWorkspacePath` / 服务端 `src/workspaces.mjs` 逐值同口径（跨端夹具 `search-path-*`）：
 * 无条件字符串原样折叠（不 trim 空白，空串 → 空串），绝对路径的 `..` 越过根停在 `/`，
 * 相对路径的前导 `..` 保留（不猜基准目录），`./` 折叠成空串。
 * **不展开 `~`**（那是客户端提交前的 `resolveHomePath` 的事），也不访问文件系统（同一输入永远同一输出，
 * 离线单测见 `WorkspacePathsTest`）。
 */
internal fun normalizeCwd(raw: String?): String {
    val s = raw.orEmpty()
    if (s.isEmpty()) return ""
    if (s == "/") return "/"
    val absolute = s.startsWith("/")
    val parts = ArrayList<String>()
    for (seg in s.split('/')) {
        when (seg) {
            "", "." -> Unit
            ".." -> {
                if (parts.isNotEmpty() && parts.last() != "..") parts.removeAt(parts.size - 1)
                else if (!absolute) parts.add("..")
            }
            else -> parts.add(seg)
        }
    }
    val body = parts.joinToString("/")
    return if (absolute) "/$body" else body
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

/**
 * 路径所属的「用户 home 根」：`/home/<u>`、`/Users/<u>`、`/root` 三种形态；其余（`/srv`、`/tmp`）
 * 返回 null。用于识别跨机器/改名后留下的**别台 home 路径**（例如 `/home/xuqianhui/Median`
 * 出现在当前主机 home `/home/xuqianhui1001` 上）。
 */
internal fun homeRootOf(path: String?): String? {
    val p = normalizeCwd(path)
    if (p.isEmpty() || !p.startsWith("/")) return null
    val re = Regex("^(/home/[^/]+|/Users/[^/]+|/root)(/|$)")
    val hit = re.find(p) ?: return null
    return hit.groupValues[1]
}

/**
 * 是否属于「另一台机器的 home」：当前主机 home 已知，且路径本身落在某个 home 根下、但根不同。
 * 未知 home/非 home 路径/`~/...`（由当前 home 展开）一律不算，避免误删 `/srv`、`/tmp` 等工作区。
 */
internal fun isForeignHomePath(path: String?, home: String?): Boolean {
    val p = normalizeCwd(path)
    if (p.isEmpty() || !p.startsWith("/") || p.startsWith("~")) return false
    val homeRoot = homeRootOf(home) ?: return false
    val pathRoot = homeRootOf(p) ?: return false
    return pathRoot != homeRoot
}

/** 去掉属于别台 home 的缓存路径（保序；空串丢弃）。 */
internal fun pruneForeignHomePaths(paths: List<String>?, home: String?): List<String> =
    paths.orEmpty().map { it.trim() }.filter { it.isNotEmpty() && !isForeignHomePath(it, home) }

/** Set 形态（hidden/collapsed）同口径。 */
internal fun pruneForeignHomeSet(paths: Set<String>?, home: String?): Set<String> =
    paths.orEmpty().map { it.trim() }.filter { it.isNotEmpty() && !isForeignHomePath(it, home) }.toSet()

/** 分组里的路径同样按当前 home 裁剪；空组保留（用户自己决定是否删组），只是不再带失效路径。 */
internal fun pruneForeignHomeGroups(
    groups: List<WorkspaceGroupEntry>?,
    home: String?,
): List<WorkspaceGroupEntry> =
    groups.orEmpty().map { group ->
        val kept = group.paths.filterNot { isForeignHomePath(it, home) }
        if (kept.size == group.paths.size) group else group.copy(paths = kept)
    }
