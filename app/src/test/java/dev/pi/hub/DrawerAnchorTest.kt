package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ui-r17 T3：抽屉滚动锚点（按 item key 恢复，不按 index）。
 *
 * 出处：用户 2026-12-14 真机反馈——「工作区会话列表每次用户点开一个就刷新重排，会让用户第二次点开的时候
 * 直接丢失之前的会话选择状态的位置」。抽屉一开就 force 刷新 + 提交稳定顺序（F3 新鲜度保留），
 * 旧实现在 LazyColumn 里只按 index 记位置 ⇒ 重排后同一个 index 指向另一行。
 */
class DrawerAnchorTest {

    private fun session(id: String, cwd: String = "/w/a") = SessionItem(
        id = id,
        name = id,
        preview = null,
        cwd = cwd,
        model = null,
        updatedAt = "2026-12-01T00:00:00Z",
        createdAt = "2026-12-01T00:00:00Z",
        live = false,
        status = null,
    )

    private fun group(path: String, count: Int) = WorkspaceGroup(
        workspace = Workspace(path = path, name = path),
        sessions = (1..count).map { session("$path-$it", path) },
        rankMs = 0L,
    )

    private fun rows(
        groups: List<WorkspaceGroup>,
        pinned: List<WorkspaceGroup> = emptyList(),
        recent: List<WorkspaceGroup> = emptyList(),
        dormant: List<Pair<WorkspaceTier, List<WorkspaceGroup>>> = emptyList(),
        expandedTiers: Collection<String> = emptyList(),
        collapsedPaths: Set<String> = emptySet(),
        pinnedSessions: Collection<String> = emptyList(),
        searching: Boolean = false,
        workspaceMatches: List<Workspace> = emptyList(),
        searchBlank: Boolean = true,
    ) = drawerRows(
        searching = searching,
        workspaceMatches = workspaceMatches,
        pinnedGroups = pinned,
        recentGroups = recent,
        dormantSections = dormant,
        orderedGroups = groups,
        expandedTiers = expandedTiers,
        collapsedPaths = collapsedPaths,
        pinnedSessionIds = pinnedSessions,
        pinnedWorkspacePaths = emptySet(),
        activeCwd = "",
        searchBlank = searchBlank,
    )

    // ---------- planDrawerRestore：纯函数本体 ----------

    @Test
    fun `顺序变了仍跟住那一行`() {
        val before = listOf("ws-a", "s-1", "s-2", "ws-b", "s-3")
        val after = listOf("ws-b", "s-3", "ws-a", "s-2", "s-1")
        // 用户停在 s-2：重排后 s-2 从 index 2 挪到 index 3，锚点必须跟过去
        assertEquals(3, planDrawerRestore(after, anchorKey = "s-2", fallbackIndex = 2))
    }

    @Test
    fun `行没了回落原位置且不越界`() {
        val after = listOf("ws-a", "s-1", "s-2")
        // 锚点行被折叠/搜索/分页截断吃掉 ⇒ 回落原 index
        assertEquals(2, planDrawerRestore(after, anchorKey = "s-9", fallbackIndex = 2))
        // 新列表变短：回落必须钳进范围（旧实现直接 scrollToItem(40) 会崩）
        assertEquals(2, planDrawerRestore(after, anchorKey = "s-9", fallbackIndex = 40))
        // 新列表变长：原 index 本身合法
        assertEquals(1, planDrawerRestore(after, anchorKey = null, fallbackIndex = 1))
    }

    @Test
    fun `空列表或没有锚点时不崩`() {
        assertEquals(0, planDrawerRestore(emptyList(), anchorKey = "s-1", fallbackIndex = 5))
        assertEquals(0, planDrawerRestore(listOf("ws-a"), anchorKey = "s-1", fallbackIndex = 0))
        assertEquals(0, planDrawerRestore(listOf("ws-a", "s-1"), anchorKey = "  ", fallbackIndex = 0))
    }

    // ---------- drawerRows：行序列是 UI 与锚点的同一份 key 真源 ----------

    @Test
    fun `行序列与旧 LazyColumn 的 key 形状一致`() {
        val a = group("/w/a", 2)
        val b = group("/w/b", 3)
        val keys = rows(listOf(a, b), recent = listOf(a, b)).map { it.key }
        assertEquals(
            listOf("ws-/w/a", "s-/w/a-1", "s-/w/a-2", "ws-/w/b", "s-/w/b-1", "s-/w/b-2", "s-/w/b-3"),
            keys,
        )
    }

    @Test
    fun `置顶工作区在最前、档位头只在有组时出现且展开才带组`() {
        val a = group("/w/a", 1)
        val b = group("/w/b", 1)
        val keys = rows(
            groups = listOf(a, b),
            pinned = listOf(b),
            recent = listOf(a),
            dormant = listOf(WorkspaceTier.DORMANT_7D to emptyList(), WorkspaceTier.DORMANT_30D to listOf(a)),
            expandedTiers = emptyList(),
        ).map { it.key }
        // pinned(b) → recent(a) → 空档不画头 → 30 天档只有头（未展开，不带组）
        assertEquals(listOf("ws-/w/b", "s-/w/b-1", "ws-/w/a", "s-/w/a-1", "ws-tier-DORMANT_30D"), keys)
    }

    @Test
    fun `折叠工作区不画会话行、截断组带「查看全部」行`() {
        val a = group("/w/a", 6)
        val b = group("/w/b", 2)
        val keys = rows(
            groups = listOf(a, b),
            recent = listOf(a, b),
            collapsedPaths = setOf("/w/b"),
        ).map { it.key }
        // /w/a 6 条：未激活时 workspacePreviewLimit(6) = 4 ⇒ 4 行 + more；/w/b 折叠 ⇒ 只有头
        assertEquals(
            listOf(
                "ws-/w/a", "s-/w/a-1", "s-/w/a-2", "s-/w/a-3", "s-/w/a-4", "more-/w/a", "ws-/w/b",
            ),
            keys,
        )
    }

    @Test
    fun `搜索态先画命中工作区再画未命中的组、不截断`() {
        val a = group("/w/a", 6)
        val b = group("/w/b", 1)
        val keys = rows(
            groups = listOf(a, b),
            recent = listOf(a, b),
            searching = true,
            workspaceMatches = listOf(b.workspace),
            searchBlank = false,
        ).map { it.key }
        // 命中 /w/b 单独成行且组头不再重复；/w/a 搜索态不截断（6 条全给）
        assertEquals(
            listOf(
                "ws-search-head", "ws-hit-/w/b",
                "ws-/w/a", "s-/w/a-1", "s-/w/a-2", "s-/w/a-3", "s-/w/a-4", "s-/w/a-5", "s-/w/a-6",
            ),
            keys,
        )
    }

    @Test
    fun `固定会话在组内提前但不改 key 集合`() {
        val a = group("/w/a", 3)
        val keys = rows(
            groups = listOf(a),
            recent = listOf(a),
            pinnedSessions = listOf("/w/a-3"),
        ).map { it.key }
        assertEquals(listOf("ws-/w/a", "s-/w/a-3", "s-/w/a-1", "s-/w/a-2"), keys)
        assertTrue(keys.distinct().size == keys.size)
    }

    @Test
    fun `每个 key 都唯一（LazyColumn 的 key 契约）`() {
        val groups = listOf(group("/w/a", 2), group("/w/b", 2), group("/w/c", 2))
        val dormantGroup = group("/w/d", 2)
        val keys = rows(
            groups = groups,
            pinned = listOf(groups[2]),
            recent = listOf(groups[0], groups[1]),
            dormant = listOf(WorkspaceTier.DORMANT_7D to listOf(dormantGroup)),
            expandedTiers = listOf(WorkspaceTier.DORMANT_7D.name),
        ).map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    // ---------- locateSessionRowIndex：会话区悬浮定位按钮 ----------

    @Test
    fun `定位当前会话返回对应 SessionLine 的 index，重排后仍按 id 命中`() {
        val a = group("/w/a", 2)
        val b = group("/w/b", 2)
        val reordered = rows(listOf(b, a), recent = listOf(b, a))
        val idxA2 = locateSessionRowIndex(reordered, "/w/a-2")
        assertEquals("s-/w/a-2", reordered[idxA2].key)
        val idxB1 = locateSessionRowIndex(reordered, "/w/b-1")
        assertEquals("s-/w/b-1", reordered[idxB1].key)
    }

    @Test
    fun `定位当前会话：空 id、不存在或被折叠隐藏返回 -1`() {
        val a = group("/w/a", 2)
        val list = rows(listOf(a), recent = listOf(a), collapsedPaths = setOf("/w/a"))
        assertEquals(-1, locateSessionRowIndex(list, null))
        assertEquals(-1, locateSessionRowIndex(list, "  "))
        assertEquals(-1, locateSessionRowIndex(list, "missing"))
        assertEquals(-1, locateSessionRowIndex(list, "/w/a-1"))
    }


    @Test
    fun `定位当前会话：被折叠时退到所在工作区头行`() {
        val a = group("/w/a", 2)
        val b = group("/w/b", 1)
        val list = rows(listOf(a, b), recent = listOf(a, b), collapsedPaths = setOf("/w/a"))
        assertEquals(-1, locateSessionRowIndex(list, "/w/a-1"))
        val head = locateWorkspaceHeadIndex(list, "/w/a-1")
        assertTrue(head >= 0)
        assertEquals("ws-/w/a", list[head].key)
        assertEquals(-1, locateWorkspaceHeadIndex(list, "missing"))
    }

}
