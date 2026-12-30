package dev.pi.hub

/**
 * 抽屉里工作区的三段（PLAN workspace-search-r1 §2.2）：[RECENT] 常显，
 * [DORMANT_7D] / [DORMANT_30D] 各折成一行「N 个工作区 · 7 天未使用」，点开才展开。
 *
 * 为什么用「未使用天数」而不是「有没有会话」：主机上大量一次性目录（`/tmp/...`、
 * 试用完的项目）会一直堆在抽屉顶部；按最后使用时间折叠能保留入口又不挡路。
 */
internal enum class WorkspaceTier { RECENT, DORMANT_7D, DORMANT_30D }

// region protocol-verifier
/** 折叠分界线（天）：<7 天 = 最近；7–30 天 = `DORMANT_7D`；≥30 天 = `DORMANT_30D`。 */
internal const val TIER_WARM_DAYS = ProtocolGenerated.Shared.WORKSPACE_TIER_WARM_DAYS
internal const val TIER_COLD_DAYS = ProtocolGenerated.Shared.WORKSPACE_TIER_COLD_DAYS
// endregion protocol-verifier

private const val DAY_MS = 86_400_000L

/**
 * 工作区分段（纯函数，单测 `WorkspaceTierTest`）。
 *
 * [lastUsedMs] ≤ 0 = 时间未知 ⇒ [WorkspaceTier.RECENT]：用户刚建的空工作区、或只存在于
 * prefs 里的保存项都没有时间戳，按天折叠会把它们直接藏起来（PLAN §1.3 明令禁止）。
 * 将来时间戳（时钟回拨 / 服务端与本机不同步）同样按最近处理，不塞进折叠组。
 */
internal fun workspaceTier(
    lastUsedMs: Long,
    nowMs: Long,
    warmDays: Int = TIER_WARM_DAYS,
    coldDays: Int = TIER_COLD_DAYS,
): WorkspaceTier {
    if (lastUsedMs <= 0L) return WorkspaceTier.RECENT
    val idle = nowMs - lastUsedMs
    if (idle < 0L) return WorkspaceTier.RECENT
    return when {
        idle >= coldDays * DAY_MS -> WorkspaceTier.DORMANT_30D
        idle >= warmDays * DAY_MS -> WorkspaceTier.DORMANT_7D
        else -> WorkspaceTier.RECENT
    }
}

/**
 * 一级横幅的「不活跃 N 个」（dispatch-r11 A1 / D2）：**复用 [workspaceTier] 的 DORMANT 档**
 * （DORMANT_7D + DORMANT_30D），只数非固定、不可主动标记为 inactive 且路径非空的工作区组。
 * 空/时间未知的组按 RECENT 不算不活跃（[workspaceTier] 口径）。
 */
internal fun dormantWorkspaceCount(
    groups: List<WorkspaceGroup>,
    pinnedPaths: Set<String>,
    nowMs: Long,
): Int = groups.count { g ->
    val ws = g.workspace
    ws.path.isNotBlank() && !ws.inactive && ws.path !in pinnedPaths &&
        workspaceTier(g.rankMs, nowMs) != WorkspaceTier.RECENT
}

/** 一级横幅文案（dispatch-r11 A1）：不再是「加载全部会话」，而是「加载更早工作区（不活跃 N 个）」。 */
internal fun olderWorkspaceBannerLabel(count: Int): String = Strings.t("workspace.tier.olderBanner", "n" to count)

/**
 * 抽屉搜索里的「工作区」结果（纯函数）：匹配**名称或路径**，不区分大小写。
 * 空查询返回空表——搜索框没输入时不该多出一组「全部工作区」（那时列表本身就是全部）。
 *
 * mobile-r14 #9：先按 [canonicalWorkspacePath] 归并（`~/work` 与 `/home/me/work` 是同一行，取
 * `lastUsedMs` 最新的那条）再匹配，否则抽屉里会出现两行同名工作区。
 */
internal fun searchWorkspaceMatches(
    workspaces: List<Workspace>,
    query: String,
    home: String? = null,
): List<Workspace> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return emptyList()
    val byPath = LinkedHashMap<String, Workspace>()
    workspaces.forEach { ws ->
        val path = canonicalWorkspacePath(ws.path, home).ifBlank { ws.path }
        val row = ws.copy(path = path)
        val prev = byPath[path]
        byPath[path] = if (prev == null || row.lastUsedMs > prev.lastUsedMs) row else prev
    }
    // exists=false（已移动/已删除的旧工作区）不算搜索命中（旧服务端缺字段 = true，不滤旧行为）。
    return byPath.values.filter { it.exists && (it.name.lowercase().contains(q) || it.path.lowercase().contains(q)) }
}
