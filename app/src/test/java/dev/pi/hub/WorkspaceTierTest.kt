package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 工作区分档纯函数单测（PLAN workspace-search-r1 §2.2）：`<7 天` 常显、`7–30 天` 折一档、
 * `≥30 天` 折另一档；**时间未知（0/-1）一律最近**——否则用户刚建的空工作区会凭空消失。
 */
class WorkspaceTierTest {

    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    private fun tierAgo(ms: Long) = workspaceTier(now - ms, now)

    @Test
    fun recentJustUsed() {
        assertEquals(WorkspaceTier.RECENT, tierAgo(1_000L))
    }

    @Test
    fun sixDaysTwentyThreeHoursIsRecent() {
        // 6d23h 贴着 7 天的边，仍然是「最近」
        assertEquals(WorkspaceTier.RECENT, tierAgo(6 * day + 23 * 3_600_000L))
    }

    @Test
    fun exactlySevenDaysIsDormant7d() {
        assertEquals(WorkspaceTier.DORMANT_7D, tierAgo(7 * day))
    }

    @Test
    fun twentyNineDaysIsDormant7d() {
        assertEquals(WorkspaceTier.DORMANT_7D, tierAgo(29 * day))
    }

    @Test
    fun exactlyThirtyDaysIsDormant30d() {
        assertEquals(WorkspaceTier.DORMANT_30D, tierAgo(30 * day))
    }

    @Test
    fun farPastIsDormant30d() {
        assertEquals(WorkspaceTier.DORMANT_30D, tierAgo(400 * day))
    }

    @Test
    fun unknownTimestampIsRecent() {
        assertEquals(WorkspaceTier.RECENT, workspaceTier(0L, now))
        assertEquals(WorkspaceTier.RECENT, workspaceTier(-1L, now))
    }

    @Test
    fun futureTimestampIsRecent() {
        // 时钟回拨 / 服务端与本机不同步：不能因为「负数天未用」就把工作区塞进折叠组
        assertEquals(WorkspaceTier.RECENT, workspaceTier(now + day, now))
    }

    @Test
    fun warmAndColdDaysAreConfigurable() {
        assertEquals(WorkspaceTier.DORMANT_7D, workspaceTier(now - 3 * day, now, warmDays = 2, coldDays = 10))
        assertEquals(WorkspaceTier.DORMANT_30D, workspaceTier(now - 11 * day, now, warmDays = 2, coldDays = 10))
    }

    private fun ws(name: String, path: String = "/home/me/$name") = Workspace(path, name)

    @Test
    fun searchMatchesWorkspaceNameCaseInsensitively() {
        val list = listOf(ws("LobCorp"), ws("pi-hub"), ws("docs"))
        assertEquals(listOf("/home/me/LobCorp"), searchWorkspaceMatches(list, "lobcorp").map { it.path })
    }

    @Test
    fun searchMatchesWorkspacePath() {
        val list = listOf(ws("a", "/home/me/work/rust/tetris"), ws("b", "/home/me/go/x"))
        assertEquals(listOf("/home/me/work/rust/tetris"), searchWorkspaceMatches(list, "rust").map { it.path })
    }

    @Test
    fun searchTrimsQueryAndKeepsOrder() {
        val list = listOf(ws("alpha", "/srv/alpha"), ws("beta", "/srv/alpha-beta"))
        assertEquals(
            listOf("/srv/alpha", "/srv/alpha-beta"),
            searchWorkspaceMatches(list, "  ALPHA ").map { it.path },
        )
    }

    @Test
    fun emptyQueryReturnsNoRows() {
        val list = listOf(ws("alpha"))
        assertEquals(emptyList<Workspace>(), searchWorkspaceMatches(list, ""))
        assertEquals(emptyList<Workspace>(), searchWorkspaceMatches(list, "   "))
    }

    @Test
    fun noMatchReturnsEmpty() {
        assertEquals(emptyList<Workspace>(), searchWorkspaceMatches(listOf(ws("alpha")), "zzz"))
    }

    @Test
    fun searchDedupesHomeExpandedPaths() {
        // mobile-r14 #9：`~/work` 与 `/home/me/work` 是同一个工作区，搜索结果不能出现两行
        val list = listOf(
            Workspace("~/work", "work", custom = true, lastUsedMs = 0L),
            Workspace("/home/me/work", "work", custom = false, lastUsedMs = 1_700_000_000_000L),
            Workspace("/home/me/other", "other"),
        )
        val hits = searchWorkspaceMatches(list, "work", home = "/home/me")
        assertEquals(listOf("/home/me/work"), hits.map { it.path })
        // 取 lastUsedAt 最新的那条（列表里两行都匹配）
        assertEquals(1_700_000_000_000L, hits.single().lastUsedMs)
    }

    @Test
    fun searchKeepsDistinctPathsApart() {
        val list = listOf(Workspace("/home/me/work", "work"), Workspace("/srv/work", "work"))
        assertEquals(2, searchWorkspaceMatches(list, "work", home = "/home/me").size)
    }

    @Test
    fun searchWithoutHomeKeepsTildeForm() {
        val list = listOf(Workspace("~/work", "work"))
        assertEquals(listOf("~/work"), searchWorkspaceMatches(list, "work").map { it.path })
    }

    @Test
    fun chineseWorkspaceNameMatches() {
        val list = listOf(Workspace("/home/me/文档/编译原理", "编译原理"))
        assertEquals(listOf("编译原理"), searchWorkspaceMatches(list, "编译").map { it.name })
    }

    @Test
    fun searchSkipsMissingWorkspaces() {
        // 2026-12-24 Bug 1：已移动/已删除的工作区（exists=false）不当作搜索命中；旧服务端缺字段 = true
        val list = listOf(
            Workspace("/old/pi-hub-suite", "pi-hub-suite", exists = false),
            Workspace("/home/me/pi-hub", "pi-hub"),
        )
        assertEquals(listOf("/home/me/pi-hub"), searchWorkspaceMatches(list, "pi-hub").map { it.path })
    }
}
