package dev.pi.hub

/**
 * 抽屉列表的「行序列」与滚动锚点恢复（ui-r17 T3）。
 *
 * 出处：用户 2026-12-14 真机反馈——「工作区会话列表每次用户点开一个就刷新重排，会让用户第二次点开的时候
 * 直接丢失之前的会话选择状态的位置」。
 *
 * 根因不在「刷新」（F3 要求抽屉一开就要新鲜，这条保留），而在**位置按 index 记**：抽屉一开就走
 * `refreshSessions(force)` + `commitSessionOrder()`，分组/截断/置顶一变，同一个 index 指向的是另一行
 * （真机 dump：同一会话行的 key 没变，首可见 index 与屏幕位置都漂了）。
 *
 * 修法：把 LazyColumn 的行序列抽成纯数据 [DrawerRow]（UI 按它渲染、锚点按它恢复，**同一份 key 真源**），
 * 关闭抽屉时记首可见行的稳定 key，打开并等刷新落地后用 [planDrawerRestore] 找回那一行。
 * 纯函数由 [DrawerAnchorTest] 钉住。
 */

/** 抽屉里的一行（key 与 LazyColumn 的 `item(key =)` 逐字一致）。 */
internal sealed class DrawerRow {
    abstract val key: String

    /** 搜索态的「工作区」小标题。 */
    data object SearchHead : DrawerRow() {
        override val key: String = "ws-search-head"
    }

    /** 搜索命中的工作区行（点进去 = 该工作区的会话二级页）。 */
    data class WorkspaceHit(val workspace: Workspace) : DrawerRow() {
        override val key: String get() = "ws-hit-${workspace.path}"
    }

    /** 工作区分组头（[sessions] 是全量组内会话，[WorkspaceHeader] 用它算「N 个会话」）。 */
    data class WorkspaceHead(
        val workspace: Workspace,
        val sessions: List<SessionItem>,
        val active: Boolean,
        val pinned: Boolean,
        val collapsed: Boolean,
    ) : DrawerRow() {
        override val key: String get() = "ws-${workspace.path}"
    }

    /** 会话行。 */
    data class SessionLine(val session: SessionItem) : DrawerRow() {
        override val key: String get() = "s-${session.id}"
    }

    /** 组内截断后的「查看全部 N 个会话 ›」。 */
    data class MoreSessions(val workspace: Workspace, val count: Int) : DrawerRow() {
        override val key: String get() = "more-${workspace.path}"
    }

    /**
     * 工作区组内「加载更早会话」行（dispatch-r11 A1）：走服务端 `sessions(cwd=…, before=…)`
     * 增量合并，三态见 [GroupPagePhase]。key 与 [MoreSessions] 分开（`older-` vs `more-`）。
     */
    data class MoreSessionsInGroup(
        val workspace: Workspace,
        val loaded: Int,
        val total: Int,
        val phase: GroupPagePhase,
    ) : DrawerRow() {
        override val key: String get() = "older-sessions-${workspace.path}"
    }

    /** 久未使用档位头（只有展开时才有下面的组）。 */
    data class TierHead(val tier: WorkspaceTier, val count: Int, val expanded: Boolean) : DrawerRow() {
        override val key: String get() = "ws-tier-${tier.name}"
    }

    /** 「已标记不活跃（N）」折叠段头（PLAN mobile-ux-r1 契约 A）：默认收起，搜索非空时展开。 */
    data class InactiveHead(val count: Int, val expanded: Boolean) : DrawerRow() {
        override val key: String = "ws-inactive-head"
    }
}

/**
 * 抽屉行序列的唯一真源：UI 照它渲染、锚点照它的 key 恢复。
 *
 * 参数都是抽屉里已经算好的分组视图（[orderedGroups] 已按置顶/活跃序排好，[pinnedGroups] /
 * [recentGroups] / [dormantSections] 是它按固定态与档位切出来的子集）。
 */
internal fun drawerRows(
    searching: Boolean,
    workspaceMatches: List<Workspace>,
    pinnedGroups: List<WorkspaceGroup>,
    recentGroups: List<WorkspaceGroup>,
    dormantSections: List<Pair<WorkspaceTier, List<WorkspaceGroup>>>,
    orderedGroups: List<WorkspaceGroup>,
    expandedTiers: Collection<String>,
    collapsedPaths: Set<String>,
    pinnedSessionIds: Collection<String>,
    pinnedWorkspacePaths: Collection<String>,
    activeCwd: String,
    searchBlank: Boolean,
    /** 本屏态的「已标记不活跃」段是否展开（默认收起；不写 prefs）。 */
    inactiveExpanded: Boolean = false,
    /** 每组服务端会话数（canonical workspace path → `/v1/workspaces.sessions`；缺省 0 = 未知）。 */
    serverSessionCounts: Map<String, Int> = emptyMap(),
    /** 每组组内分页状态（canonical workspace path → [GroupPage]；缺省 = 还没翻过）。 */
    groupPages: Map<String, GroupPage> = emptyMap(),
): List<DrawerRow> = buildList {
    fun workspaceGroup(entry: WorkspaceGroup) {
        val ws = entry.workspace
        // P-1：固定会话按 pins 顺序在**本组内**提到前面（其余保持稳定顺序）。
        val sessions = pinnedFirst(entry.sessions, pinnedSessionIds.toList()) { it.id }
        val active = ws.path == activeCwd && ws.path.isNotBlank()
        val collapsed = ws.path in collapsedPaths
        val limit = workspacePreviewLimit(sessions.size, active)
        // 搜索时用户明确找过：不截断，直接给全
        val truncated = searchBlank && sessions.size > limit
        val shown = if (truncated) sessions.take(limit) else sessions
        add(
            DrawerRow.WorkspaceHead(
                workspace = ws,
                sessions = sessions,
                active = active,
                pinned = ws.path in pinnedWorkspacePaths,
                collapsed = collapsed,
            )
        )
        if (!collapsed) {
            shown.forEach { add(DrawerRow.SessionLine(it)) }
            if (truncated) add(DrawerRow.MoreSessions(ws, sessions.size))
            // 组内「加载更早会话」：服务端说该组还有未载入会话/正在翻页时给入口（三态由纯函数定）。
            val page = groupPages[ws.path]
            val phase = groupPagePhase(
                loaded = sessions.size,
                serverTotal = serverSessionCounts[ws.path] ?: 0,
                page = page,
            )
            if (searchBlank && phase != GroupPagePhase.DONE) {
                add(
                    DrawerRow.MoreSessionsInGroup(
                        workspace = ws,
                        loaded = sessions.size,
                        total = maxOf(serverSessionCounts[ws.path] ?: 0, page?.total ?: 0),
                        phase = phase,
                    )
                )
            }
        }
    }

    // 契约 A：所有 inactive==true 的工作区收进一个折叠段，普通分组里不再出现它们。
    val inactiveGroups = orderedGroups.filter { it.workspace.inactive && it.workspace.path.isNotBlank() }
    val inactivePaths = inactiveGroups.mapTo(HashSet()) { it.workspace.path }
    if (searching) {
        // 搜索时不分档（展开全部）：折起来会让搜到的会话看不见。
        if (workspaceMatches.isNotEmpty()) {
            add(DrawerRow.SearchHead)
            workspaceMatches.forEach { add(DrawerRow.WorkspaceHit(it)) }
        }
        // 命中工作区的会话组不再单独画（否则同一工作区会「顶部结果 + 组头」两遍）。
        val hitPaths = workspaceMatches.mapTo(HashSet()) { it.path }
        // 搜索非空时 inactive 段展开且可被搜到（与 dormant 段同口径）。
        val inactiveInGroups = inactiveGroups.filterNot { it.workspace.path in hitPaths }
        if (inactiveInGroups.isNotEmpty()) {
            add(DrawerRow.InactiveHead(inactiveInGroups.size, expanded = true))
            inactiveInGroups.forEach { workspaceGroup(it) }
        }
        orderedGroups.forEach {
            if (!it.workspace.inactive && it.workspace.path !in hitPaths) workspaceGroup(it)
        }
    } else {
        // 置顶工作区不分档：固定的老工作区也要排在「最近」之前（P-2）。
        pinnedGroups.filterNot { it.workspace.path in inactivePaths }.forEach { workspaceGroup(it) }
        recentGroups.filterNot { it.workspace.path in inactivePaths }.forEach { workspaceGroup(it) }
        dormantSections.forEach { (tier, entries) ->
            val shown = entries.filterNot { it.workspace.path in inactivePaths }
            if (shown.isEmpty()) return@forEach
            val open = tier.name in expandedTiers
            add(DrawerRow.TierHead(tier, shown.size, open))
            if (open) shown.forEach { workspaceGroup(it) }
        }
        if (inactiveGroups.isNotEmpty()) {
            add(DrawerRow.InactiveHead(inactiveGroups.size, expanded = inactiveExpanded))
            if (inactiveExpanded) inactiveGroups.forEach { workspaceGroup(it) }
        }
    }
}

/**
 * 「定位当前会话」悬浮按钮的落点：返回当前会话行在 [rows] 里的 index；没有当前会话/行不可见返回 -1。
 * 纯函数便于单测（[DrawerAnchorTest]）。
 */
internal fun locateSessionRowIndex(rows: List<DrawerRow>, sessionId: String?): Int {
    val id = sessionId?.trim().orEmpty()
    if (id.isEmpty()) return -1
    return rows.indexOfFirst { it is DrawerRow.SessionLine && it.session.id == id }
}

/** 当前会话被折叠/截断时退到它所在工作区的头行（点击定位按钮先跳到头行/展开该组）。 */
internal fun locateWorkspaceHeadIndex(rows: List<DrawerRow>, sessionId: String?): Int {
    val id = sessionId?.trim().orEmpty()
    if (id.isEmpty()) return -1
    return rows.indexOfFirst { it is DrawerRow.WorkspaceHead && it.sessions.any { s -> s.id == id } }
}

/**
 * 单个工作区组的组内会话分页状态（dispatch-r11 A1）：`cursor` = 下一次 `before` 游标，
 * `total` = 服务端该 cwd 的会话数（组内口径），`loading`/`exhausted` = 请求中/已翻到底。
 */
data class GroupPage(
    val cursor: String? = null,
    val total: Int = 0,
    val loading: Boolean = false,
    val exhausted: Boolean = false,
)

/** 组内「加载更早会话」的三态：请求中 / 还有更早 / 已到底。 */
internal enum class GroupPagePhase { LOADING, MORE, DONE }

/**
 * 组内分页三态（纯函数，单测 `SessionPageMergeTest`）：
 * - 请求中 ⇒ [GroupPagePhase.LOADING]（按钮转圈且禁用）；
 * - 服务端确认翻到底 ⇒ [GroupPagePhase.DONE]（不再画入口）；
 * - 服务端该组总数大于已载入 ⇒ [GroupPagePhase.MORE]（可点「加载更早会话」）；
 * - 否则 [GroupPagePhase.DONE]。
 */
internal fun groupPagePhase(loaded: Int, serverTotal: Int, page: GroupPage?): GroupPagePhase {
    if (page?.loading == true) return GroupPagePhase.LOADING
    if (page?.exhausted == true) return GroupPagePhase.DONE
    val total = maxOf(serverTotal, page?.total ?: 0)
    return if (total > loaded) GroupPagePhase.MORE else GroupPagePhase.DONE
}

/** 组内翻页的 `before` 游标 = 该组已载入会话里最旧一条的 `updatedAt`（服务端严格小于口径）。 */
internal fun groupOldestCursor(sessions: List<SessionItem>, cwd: String, home: String?): String? =
    sessions.filter { canonicalWorkspacePath(it.cwd, home) == cwd }
        .minByOrNull { it.updatedMs }
        ?.updatedAt?.takeIf { it.isNotBlank() }

/** 抽屉滚动锚点：关闭瞬间的首可见行 key + 当时的 index/偏移（index 只作回落）。 */
internal data class DrawerAnchor(val key: String, val index: Int, val offset: Int)

/**
 * 打开抽屉后按 key 找回滚动位置（纯函数，[DrawerAnchorTest]）。
 *
 * - 锚点行还在：跟住那一行 —— 顺序/截断/置顶把它挪到哪儿就跟到哪儿（index 漂移不丢位置）；
 * - 锚点行没了（折叠、搜索、分页换批）：回落原 index，并钳进新列表范围（不许越界崩溃）；
 * - 空列表：0。
 */
internal fun planDrawerRestore(afterKeys: List<String>, anchorKey: String?, fallbackIndex: Int): Int {
    if (afterKeys.isEmpty()) return 0
    val fallback = fallbackIndex.coerceIn(0, afterKeys.lastIndex)
    if (anchorKey.isNullOrBlank()) return fallback
    val hit = afterKeys.indexOf(anchorKey)
    return if (hit >= 0) hit else fallback
}

/* ---------- android-search-backfill-r1：搜索有界补拉（对齐 web drawer.js#SEARCH_BACKFILL_*） ---------- */

// region protocol-verifier
/** 输入停顿多久才开补拉（≥250 ms：连续敲键期间不起请求）。 */
const val SEARCH_BACKFILL_DEBOUNCE_MS = ProtocolGenerated.Shared.SEARCH_BACKFILL_DEBOUNCE_MS

/** 每页会话行数（100 条/页 ⇒ 页上限 5 比「400 条」晚到，两个上限各自可达）。 */
const val SEARCH_BACKFILL_PAGE_SIZE = ProtocolGenerated.Shared.SEARCH_BACKFILL_PAGE_SIZE

/** 一次搜索最多补几页。 */
const val SEARCH_BACKFILL_MAX_PAGES = ProtocolGenerated.Shared.SEARCH_BACKFILL_MAX_PAGES

/** 一次搜索最多补拉多少会话行（含未命中的，它们也要并进列表才能保住 `before` 游标的连续性）。 */
const val SEARCH_BACKFILL_MAX_ROWS = ProtocolGenerated.Shared.SEARCH_BACKFILL_MAX_ROWS

/** 连续几页零新增命中就停（2 = 只容忍一页「擦肩而过」）。 */
const val SEARCH_BACKFILL_ZERO_STREAK_STOP = ProtocolGenerated.Shared.SEARCH_BACKFILL_ZERO_STREAK
// endregion protocol-verifier

/** 一次搜索的补拉进度（不可变；每一步都返回新对象）。 */
data class SearchBackfillProgress(
    val query: String = "",
    val pages: Int = 0,
    val rows: Int = 0,
    val hits: Int = 0,
    val zeroStreak: Int = 0,
    val cursor: String? = null,
    val stopped: Boolean = false,
    val reason: String = "",
)

/** [nextSearchBackfill] 的裁决：要不要再补一页 + 停止原因（便于读数对齐 web）。 */
data class SearchBackfillVerdict(val proceed: Boolean, val reason: String)

/** [recordSearchBackfillPage] 的结果：新进度 + 本页命中数 + 本页对本次 query 的新增命中数。 */
data class SearchBackfillRecord(val progress: SearchBackfillProgress, val hits: Int, val added: Int)

/** 初始进度；[cursor] 是起链游标（`null` = 从最新一页开始）。 */
fun initialSearchBackfill(query: String, cursor: String? = null): SearchBackfillProgress =
    SearchBackfillProgress(query = query, cursor = cursor)

/**
 * 该不该再补一页（纯函数）。停止原因按优先级返回：
 * 空搜索词 → 已停（原样保留 reason）→ 连续零新增 → 页上限 → 条数上限 → 继续。
 */
fun nextSearchBackfill(progress: SearchBackfillProgress): SearchBackfillVerdict {
    if (progress.query.trim().isEmpty()) return SearchBackfillVerdict(false, "empty-query")
    if (progress.stopped) return SearchBackfillVerdict(false, progress.reason.ifEmpty { "no-new-hits" })
    if (progress.zeroStreak >= SEARCH_BACKFILL_ZERO_STREAK_STOP) return SearchBackfillVerdict(false, "no-new-hits")
    if (progress.pages >= SEARCH_BACKFILL_MAX_PAGES) return SearchBackfillVerdict(false, "page-cap")
    if (progress.rows >= SEARCH_BACKFILL_MAX_ROWS) return SearchBackfillVerdict(false, "row-cap")
    return SearchBackfillVerdict(true, "backfill")
}

/** 一页行尾的 `updatedAt` 游标（与 web `lastSessionCursor` 同口径；空页/坏值返回 null）。 */
fun lastSearchCursor(sessions: List<SessionItem>): String? =
    sessions.lastOrNull()?.updatedAt?.takeIf { it.isNotBlank() }

/**
 * 记录一页结果（纯函数）：`added` 只数**尚未载入**（[knownIds] 里没有）的命中行；
 * 空页 ⇒ [SearchBackfillProgress.stopped] + `exhausted`；游标 = 本页最后一行的 `updatedAt`。
 */
fun recordSearchBackfillPage(
    progress: SearchBackfillProgress,
    pageRows: List<SessionItem>,
    knownIds: Collection<String>,
): SearchBackfillRecord {
    val known = knownIds.toSet()
    var hits = 0
    var added = 0
    pageRows.forEach { row ->
        if (!row.cwdExists || !searchRowMatches(row.name, row.preview, row.cwd, progress.query)) return@forEach
        hits++
        if (row.id.isNotEmpty() && row.id !in known) added++
    }
    val next = progress.copy(
        pages = progress.pages + 1,
        rows = progress.rows + pageRows.size,
        hits = progress.hits + hits,
        zeroStreak = if (added > 0) 0 else progress.zeroStreak + 1,
        cursor = lastSearchCursor(pageRows) ?: progress.cursor,
    )
    if (pageRows.isEmpty()) {
        return SearchBackfillRecord(next.copy(stopped = true, reason = "exhausted"), hits, added)
    }
    val verdict = nextSearchBackfill(next)
    val out = if (verdict.proceed) next else next.copy(stopped = true, reason = verdict.reason)
    return SearchBackfillRecord(out, hits, added)
}
