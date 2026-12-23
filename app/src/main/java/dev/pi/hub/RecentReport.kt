package dev.pi.hub

/**
 * 「最近活跃」排序的提交式状态（纯 Kotlin，单测 `RecentReportTest`）。
 *
 * 用户口径（2026-12-23）：按最近活跃只在 agent 完成一轮并产生正式汇报（侧边栏出现绿色未读标记）
 * 时才刷新一次列表、把该会话/工作区提到前面；仍在工作、只有工具调用/流式中间进度时不得改变顺序；
 * 完成但没有正式汇报（无绿点）也不提升。其它两种排序（客户端交互/工作区体积）不读这份状态。
 */
data class RecentReportState(
    /** 会话 id 顺序（新 → 旧）：只有绿色正式汇报出现/更新时才把该 id 提到最前。 */
    val order: List<String> = emptyList(),
    /** 冻结的最近活跃时间（毫秒）：基线建好后不随工作会话实时 updatedAt 变化。 */
    val ranks: Map<String, Long> = emptyMap(),
    /** 工作区路径顺序（最近活跃在前）：同样只在绿色汇报提升时移动。 */
    val workspaceOrder: List<String> = emptyList(),
    /** 冻结的工作区最近活跃时间（毫秒），供 `WorkspaceSortInput.lastUsedMs` 使用。 */
    val workspaceRanks: Map<String, Long> = emptyMap(),
    /** 已提升过的绿色汇报：id → 当时的 updatedMs（同一条绿点重复扫描不重复提升）。 */
    val seenReports: Map<String, Long> = emptyMap(),
    val initialized: Boolean = false,
)

data class RecentReportCommit(
    val state: RecentReportState,
    val changed: Boolean,
    val promotedIds: List<String>,
    val promotedWorkspaces: List<String>,
)

/**
 * 正式汇报的绿色标记会话集合：与 `Ui.kt#statusBadge` + `newestIdsByWorkspace` 同一状态源
 * （每工作区最新一条、已完成、未读、非进行中；当前会话除非 readAt 未记录否则不绿）。
 */
internal fun greenReportIds(
    sessions: List<SessionItem>,
    readAt: Map<String, Long>,
    home: String?,
    currentId: String? = null,
): Set<String> {
    val newest = newestIdsByWorkspace(sessions, home)
    val out = HashSet<String>()
    for (s in sessions) {
        if (s.id.isBlank() || s.id == currentId) continue
        val badge = statusBadge(
            live = s.live,
            status = s.status,
            lastStatus = s.lastStatus,
            updatedMs = s.updatedMs,
            readAtMs = readAt[s.id] ?: 0L,
            isNewestInWorkspace = s.id in newest,
        )
        if (badge == SessionBadge.UNREAD) out += s.id
    }
    return out
}

private fun insertSessionByRank(order: MutableList<String>, ranks: Map<String, Long>, id: String, rankMs: Long) {
    var at = order.size
    for (i in order.indices) {
        val other = ranks[order[i]]
        if (other != null && other < rankMs) {
            at = i
            break
        }
    }
    order.add(at, id)
}

/**
 * 提交一次最近活跃状态（纯函数，不改入参；幂等）。
 * - 首次调用按当前 `updatedMs` 建基线；之后工作会话的 `updatedMs` 再变也不移动位置；
 * - 只有绿色正式汇报出现/更新（`greenReportIds` 命中且 `updatedMs` 变化）才把该会话/工作区提到最前；
 * - 工具调用/流式输出/中间进度/完成但无绿点都返回 `changed=false`、顺序不动。
 */
internal fun commitRecentReports(
    prev: RecentReportState,
    sessions: List<SessionItem>,
    readAt: Map<String, Long>,
    home: String?,
    currentId: String? = null,
): RecentReportCommit {
    val rows = sessions.filter { it.id.isNotBlank() }
    val byId = rows.associateBy { it.id }
    val baseline = rows
        .map { Triple(it.id, it.updatedMs, canonicalWorkspacePath(it.cwd, home)) }
        .sortedWith(compareByDescending<Triple<String, Long, String>> { it.second }.thenBy { it.first })
    var next = prev.copy(
        order = prev.order.filter { it in byId },
        ranks = prev.ranks.filterKeys { it in byId },
        workspaceOrder = prev.workspaceOrder.toList(),
        workspaceRanks = prev.workspaceRanks.toMutableMap(),
        seenReports = prev.seenReports.filterKeys { it in byId },
    )
    var changed = false
    if (!next.initialized) {
        next = next.copy(
            initialized = true,
            order = baseline.map { it.first },
            ranks = baseline.associate { it.first to it.second },
        )
        val ws = LinkedHashMap<String, Long>()
        baseline.forEach { (_, ms, path) ->
            if (path.isNotBlank()) ws[path] = maxOf(ws[path] ?: Long.MIN_VALUE, ms)
        }
        val wsOrder = ws.entries.sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            .map { it.key }
        next = next.copy(workspaceOrder = wsOrder, workspaceRanks = wsOrder.associateWith { ws.getValue(it) })
        changed = rows.isNotEmpty()
    }
    val beforeOrder = next.order
    val order = next.order.toMutableList()
    val ranks = next.ranks.toMutableMap()
    val known = order.toHashSet()
    baseline.forEach { (id, ms, _) ->
        if (id !in known) {
            ranks[id] = ms
            insertSessionByRank(order, ranks, id, ms)
            known += id
            changed = true
        }
    }
    if (order != beforeOrder) changed = true
    val presentPaths = baseline.map { it.third }.filter { it.isNotBlank() }.toSet()
    val workspaceOrder = next.workspaceOrder.filter { it in presentPaths }.toMutableList()
    val workspaceRanks = next.workspaceRanks.filterKeys { it in presentPaths }.toMutableMap()
    workspaceRanks.keys.forEach { p -> if (p !in workspaceOrder) workspaceOrder += p }
    presentPaths.forEach { p ->
        if (p !in workspaceRanks) {
            workspaceRanks[p] = baseline.filter { it.third == p }.maxOfOrNull { it.second } ?: 0L
            if (p !in workspaceOrder) workspaceOrder += p
            changed = true
        }
    }
    val green = greenReportIds(rows, readAt, home, currentId)
    val promotions = green.mapNotNull { id ->
        val row = byId[id] ?: return@mapNotNull null
        if (next.seenReports[id] == row.updatedMs) null else id to row
    }.sortedWith(compareBy<Pair<String, SessionItem>> { it.second.updatedMs }.thenBy { it.first })
    val promotedIds = ArrayList<String>()
    val promotedWorkspaces = ArrayList<String>()
    val seenReports = next.seenReports.toMutableMap()
    promotions.forEach { (id, row) ->
        val rank = row.updatedMs
        order.remove(id)
        order.add(0, id)
        ranks[id] = maxOf(ranks[id] ?: Long.MIN_VALUE, rank)
        seenReports[id] = rank
        promotedIds += id
        val path = canonicalWorkspacePath(row.cwd, home)
        if (path.isNotBlank()) {
            workspaceOrder.remove(path)
            workspaceOrder.add(0, path)
            workspaceRanks[path] = maxOf(workspaceRanks[path] ?: Long.MIN_VALUE, rank)
            if (path !in promotedWorkspaces) promotedWorkspaces += path
        }
    }
    if (promotions.isNotEmpty()) changed = true
    val state = next.copy(
        order = order,
        ranks = ranks,
        workspaceOrder = workspaceOrder,
        workspaceRanks = workspaceRanks,
        seenReports = seenReports,
    )
    return RecentReportCommit(state = state, changed = changed, promotedIds = promotedIds, promotedWorkspaces = promotedWorkspaces)
}
