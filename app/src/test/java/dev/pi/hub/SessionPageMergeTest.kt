package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r10 F3：全量档下的轻量刷新（只拉首页 50 行）与本地全量列表的合并语义。 */
class SessionPageMergeTest {

    private fun item(id: String, ts: String, preview: String? = null, cwd: String = "/w") = SessionItem(
        id = id,
        name = null,
        preview = preview,
        cwd = cwd,
        model = null,
        updatedAt = ts,
        createdAt = null,
        live = false,
        status = null,
    )

    private fun merge(fresh: List<SessionItem>, old: List<SessionItem>): List<SessionItem> =
        mergeSessionPage(fresh, old)

    @Test
    fun `首页同 id 的行用新值覆盖（标题与时间跟着新鲜）`() {
        val old = listOf(item("a", "2026-12-06T10:00:00Z", "旧标题"), item("b", "2026-12-06T09:00:00Z"))
        val fresh = listOf(item("a", "2026-12-06T11:00:00Z", "新标题"))
        val out = merge(fresh, old)
        assertEquals(2, out.size)
        assertEquals("新标题", out[0].preview)
        assertEquals("a", out[0].id)
        assertEquals("b", out[1].id)
    }

    @Test
    fun `首页没覆盖到的老行保留，不因一次轻量刷新丢掉「查看全部」里的会话`() {
        val old = listOf(item("a", "2026-12-06T10:00:00Z"), item("z", "2026-12-05T10:00:00Z"))
        val fresh = listOf(item("a", "2026-12-06T10:00:00Z"))
        val out = merge(fresh, old)
        assertEquals(listOf("a", "z"), out.map { it.id })
    }

    @Test
    fun `结果按 updatedAt 降序，同时间用 id 兜底（与服务端排序同口径）`() {
        val ts = "2026-12-06T10:00:00Z"
        val out = merge(
            listOf(item("b", ts), item("c", "2026-12-06T09:00:00Z")),
            listOf(item("a", ts), item("d", "2026-12-01T00:00:00Z")),
        )
        assertEquals(listOf("a", "b", "c", "d"), out.map { it.id })
    }

    @Test
    fun `新会话（只出现在首页）排到最前`() {
        val out = merge(
            listOf(item("new", "2026-12-06T12:00:00Z")),
            listOf(item("old", "2026-12-06T08:00:00Z")),
        )
        assertEquals("new", out.first().id)
        assertTrue(out.size == 2)
    }

    @Test
    fun `组内翻页增量合并幂等且不撞 LazyColumn key`() {
        val loaded = listOf(item("a", "2026-12-06T10:00:00Z"), item("b", "2026-12-06T09:00:00Z"))
        // 服务端翻页可能把边界行再吐一次（与已载入重叠）
        val older = listOf(item("c", "2026-12-06T08:00:00Z"), item("b", "2026-12-06T09:00:00Z"))
        val once = mergeSessionPage(older, loaded)
        val twice = mergeSessionPage(older, once)
        assertEquals(once, twice)
        assertEquals(listOf("a", "b", "c"), once.map { it.id })
        val keys = once.map { DrawerRow.SessionLine(it).key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `组内分页三态与游标取该组最旧一条`() {
        assertEquals(
            GroupPagePhase.LOADING,
            groupPagePhase(loaded = 5, serverTotal = 21, page = GroupPage(cursor = "x", total = 21, loading = true)),
        )
        assertEquals(GroupPagePhase.MORE, groupPagePhase(loaded = 5, serverTotal = 21, page = null))
        assertEquals(
            GroupPagePhase.MORE,
            groupPagePhase(loaded = 5, serverTotal = 0, page = GroupPage(cursor = "x", total = 21)),
        )
        assertEquals(
            GroupPagePhase.DONE,
            groupPagePhase(loaded = 21, serverTotal = 21, page = GroupPage(total = 21)),
        )
        assertEquals(
            GroupPagePhase.DONE,
            groupPagePhase(loaded = 5, serverTotal = 21, page = GroupPage(total = 21, exhausted = true)),
        )
        val list = listOf(
            item("a", "2026-12-06T10:00:00Z", cwd = "/w"),
            item("b", "2026-12-06T08:00:00Z", cwd = "/w"),
            item("other", "2026-12-01T00:00:00Z", cwd = "/other"),
        )
        assertEquals("2026-12-06T08:00:00Z", groupOldestCursor(list, "/w", home = null))
    }

    @Test
    fun `组内还有更早会话时 drawerRows 给出独立 key 的加载行`() {
        val ws = Workspace("/w", "w")
        val g = WorkspaceGroup(ws, listOf(item("a", "2026-12-06T10:00:00Z")), 0L)
        val rows = drawerRows(
            searching = false,
            workspaceMatches = emptyList(),
            pinnedGroups = emptyList(),
            recentGroups = listOf(g),
            dormantSections = emptyList(),
            orderedGroups = listOf(g),
            expandedTiers = emptyList(),
            collapsedPaths = emptySet(),
            pinnedSessionIds = emptyList(),
            pinnedWorkspacePaths = emptyList(),
            activeCwd = "",
            searchBlank = true,
            serverSessionCounts = mapOf("/w" to 21),
        )
        val older = rows.filterIsInstance<DrawerRow.MoreSessionsInGroup>().single()
        assertEquals(GroupPagePhase.MORE, older.phase)
        assertEquals(1, older.loaded)
        assertEquals(21, older.total)
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
    }
}
