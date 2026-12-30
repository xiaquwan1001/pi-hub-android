package dev.pi.hub

/**
 * 刷新列表按钮的工作区目录索引对账（纯函数，单测 `RecentReportTest`）。
 *
 * 刷新后立刻剔除「不存在的目录」和「属于其它主机/别台 home 的旧索引」：只保留当前激活主机的
 * `/v1/workspaces` 服务端工作区、当前会话 cwd 与当前 active cwd。持久化在 prefs 的 saved/
 * knownCwds/hidden/pinned/collapsed/groups/recent 与内存态同口径裁剪，防止刷新后旧目录再出现。
 *
 * `trusted`（服务端工作区表是否可信：`page != null && page.supported`）为 false 时跳过破坏性裁剪，
 * 原样保留全部索引（`removed` 为空）—— 断网/5xx/旧服务端 404 时一次刷新不得永久抹掉用户索引。
 */
data class WorkspaceRefreshIndex(
    val saved: List<String>,
    val knownCwds: List<String>,
    val hidden: Set<String>,
    val pinned: List<String>,
    val collapsed: Set<String>,
    val groups: List<WorkspaceGroupEntry>,
    val recent: List<String>,
    val activeCwd: String,
    val removed: List<String>,
)

private fun keepKnownPaths(raw: Iterable<String>?, known: Set<String>, home: String?): List<String> {
    val seen = HashSet<String>()
    val out = ArrayList<String>()
    (raw ?: emptyList()).forEach { item ->
        val p = canonicalWorkspacePath(item, home)
        if (p.isBlank() || p in seen || p !in known) return@forEach
        seen += p
        out += p
    }
    return out
}

internal fun reconcileWorkspaceIndexForRefresh(
    saved: List<String>,
    knownCwds: List<String>,
    hidden: Set<String>,
    pinned: List<String>,
    collapsed: Set<String>,
    groups: List<WorkspaceGroupEntry>,
    recent: List<String>,
    serverCwds: List<String>,
    sessionCwds: List<String>,
    activeCwd: String,
    home: String?,
    trusted: Boolean = true,
): WorkspaceRefreshIndex {
    if (!trusted) {
        return WorkspaceRefreshIndex(
            saved = saved,
            knownCwds = knownCwds,
            hidden = hidden,
            pinned = pinned,
            collapsed = collapsed,
            groups = groups,
            recent = recent,
            activeCwd = activeCwd,
            removed = emptyList(),
        )
    }
    fun canon(raw: String?): String {
        val p = canonicalWorkspacePath(raw, home)
        return if (isForeignHomePath(p, home)) "" else p
    }
    val known = HashSet<String>()
    serverCwds.forEach { p -> canon(p).takeIf { it.isNotBlank() }?.let { known += it } }
    sessionCwds.forEach { p -> canon(p).takeIf { it.isNotBlank() }?.let { known += it } }
    canon(activeCwd).takeIf { it.isNotBlank() }?.let { known += it }
    val allBefore = (saved + knownCwds + hidden + pinned + collapsed + groups.flatMap { it.paths } + recent)
    val removed = allBefore.map { canonicalWorkspacePath(it, home).ifBlank { normalizeCwd(it) } }
        .filter { it.isNotBlank() && it !in known }.distinct()
    val keptGroups = groups.mapNotNull { group ->
        val paths = keepKnownPaths(group.paths, known, home)
        if (paths.isEmpty()) null else group.copy(paths = paths)
    }
    val active = canon(activeCwd)
    return WorkspaceRefreshIndex(
        saved = keepKnownPaths(saved, known, home),
        knownCwds = keepKnownPaths(knownCwds, known, home),
        hidden = keepKnownPaths(hidden, known, home).toSet(),
        pinned = keepKnownPaths(pinned, known, home),
        collapsed = keepKnownPaths(collapsed, known, home).toSet(),
        groups = keptGroups,
        recent = keepKnownPaths(recent, known, home),
        activeCwd = if (active in known || known.isEmpty()) active else "",
        removed = removed,
    )
}
