package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 工作区排序三档（PLAN ui-r18 §1，纯函数 `WorkspaceSort.kt`，无 Android 依赖）。
 *
 * 判据必须与网页 `web/model.js#sortWorkspaceGroups` 逐字同口径（跨端规范 X7）：
 * 最近活跃 / 客户端交互 / 工作区体积；未分类固定最后；坏值回落 interaction。
 */
class WorkspaceSortTest {

    private fun item(
        path: String,
        lastUsedMs: Long = 0L,
        sessionCount: Int = 0,
        interactionIndex: Int? = null,
        previousIndex: Int = Int.MAX_VALUE,
    ) = WorkspaceSortInput(path, lastUsedMs, sessionCount, interactionIndex, previousIndex)

    /** 1. 循环顺序固定：recent → interaction → size → recent。 */
    @Test
    fun cycleOrderIsFixed() {
        assertEquals(
            listOf(
                WorkspaceSortMode.RECENT,
                WorkspaceSortMode.INTERACTION,
                WorkspaceSortMode.SIZE,
            ),
            WORKSPACE_SORT_CYCLE,
        )
        assertEquals(WorkspaceSortMode.INTERACTION, nextWorkspaceSortMode(WorkspaceSortMode.RECENT))
        assertEquals(WorkspaceSortMode.SIZE, nextWorkspaceSortMode(WorkspaceSortMode.INTERACTION))
        assertEquals(WorkspaceSortMode.RECENT, nextWorkspaceSortMode(WorkspaceSortMode.SIZE))
    }

    /** 2. 坏值 / 空 / 大小写脏值都回落默认（interaction），不抛。 */
    @Test
    fun badPersistedValueFallsBackToInteraction() {
        assertEquals(WorkspaceSortMode.INTERACTION, workspaceSortModeOf(null))
        assertEquals(WorkspaceSortMode.INTERACTION, workspaceSortModeOf(""))
        assertEquals(WorkspaceSortMode.INTERACTION, workspaceSortModeOf("bogus"))
        assertEquals(WorkspaceSortMode.INTERACTION, workspaceSortModeOf("  "))
        assertEquals(WorkspaceSortMode.RECENT, workspaceSortModeOf("RECENT"))
        assertEquals(WorkspaceSortMode.SIZE, workspaceSortModeOf(" size "))
    }

    /** 3. RECENT：lastUsedMs 降序；同值按上一版相对位置。 */
    @Test
    fun recentSortsByLastUsedDescending() {
        val items = listOf(
            item("/a", lastUsedMs = 100L, previousIndex = 0),
            item("/b", lastUsedMs = 300L, previousIndex = 1),
            item("/c", lastUsedMs = 200L, previousIndex = 2),
        )
        assertEquals(listOf("/b", "/c", "/a"), orderWorkspacePaths(WorkspaceSortMode.RECENT, items))
    }

    /** 4. RECENT 同毫秒：上一版相对位置为准（新组不插队）。 */
    @Test
    fun recentTiesKeepPreviousOrder() {
        val items = listOf(
            item("/a", lastUsedMs = 100L, previousIndex = 2),
            item("/b", lastUsedMs = 100L, previousIndex = 0),
            item("/new", lastUsedMs = 100L),
        )
        assertEquals(
            listOf("/b", "/a", "/new"),
            orderWorkspacePaths(WorkspaceSortMode.RECENT, items),
        )
    }

    /** 5. INTERACTION：交互顺序（activeCwd 在最前由调用方算好）优先，没交互过的按上一版。 */
    @Test
    fun interactionFollowsInteractionOrderThenPrevious() {
        val items = listOf(
            item("/idle", previousIndex = 0),
            item("/active", interactionIndex = 0, previousIndex = 1),
            item("/second", interactionIndex = 1, previousIndex = 2),
        )
        assertEquals(
            listOf("/active", "/second", "/idle"),
            orderWorkspacePaths(WorkspaceSortMode.INTERACTION, items),
        )
    }

    /** 6. INTERACTION：新组（既无交互、也不在上一版）按字典序接在尾部。 */
    @Test
    fun interactionNewGroupsGoLastInLexicalOrder() {
        val items = listOf(
            item("/z-new"),
            item("/old", previousIndex = 0),
            item("/a-new"),
        )
        assertEquals(
            listOf("/old", "/a-new", "/z-new"),
            orderWorkspacePaths(WorkspaceSortMode.INTERACTION, items),
        )
    }

    /** 7. SIZE：会话数降序，不看时间。 */
    @Test
    fun sizeSortsBySessionCountDescending() {
        val items = listOf(
            item("/small", lastUsedMs = 900L, sessionCount = 2),
            item("/big", lastUsedMs = 100L, sessionCount = 40),
            item("/mid", lastUsedMs = 500L, sessionCount = 9),
        )
        assertEquals(listOf("/big", "/mid", "/small"), orderWorkspacePaths(WorkspaceSortMode.SIZE, items))
    }

    /** 8. SIZE 同数量：lastUsedMs 降序 → path 升序（确定性）。 */
    @Test
    fun sizeTiesUseLastUsedThenPath() {
        val items = listOf(
            item("/b", lastUsedMs = 100L, sessionCount = 5),
            item("/a", lastUsedMs = 100L, sessionCount = 5),
            item("/c", lastUsedMs = 900L, sessionCount = 5),
        )
        assertEquals(listOf("/c", "/a", "/b"), orderWorkspacePaths(WorkspaceSortMode.SIZE, items))
    }

    /** 9. 未分类（空 path）三档都固定最后。 */
    @Test
    fun unclassifiedIsAlwaysLast() {
        val items = listOf(
            item("", lastUsedMs = 9_999L, sessionCount = 99, previousIndex = 0),
            item("/a", lastUsedMs = 1L, sessionCount = 1, previousIndex = 1),
        )
        for (mode in WORKSPACE_SORT_CYCLE) {
            assertEquals("mode=$mode", listOf("/a", ""), orderWorkspacePaths(mode, items))
        }
    }

    /** 10. 同一输入两次调用顺序一致（确定性）；输入列表顺序不影响结果。 */
    @Test
    fun deterministicRegardlessOfInputOrder() {
        val items = listOf(
            item("/a", lastUsedMs = 200L, sessionCount = 3, interactionIndex = 2, previousIndex = 0),
            item("/b", lastUsedMs = 200L, sessionCount = 3, interactionIndex = 1, previousIndex = 1),
            item("/c", lastUsedMs = 200L, sessionCount = 3, interactionIndex = 0, previousIndex = 2),
        )
        for (mode in WORKSPACE_SORT_CYCLE) {
            val first = orderWorkspacePaths(mode, items)
            assertEquals(first, orderWorkspacePaths(mode, items))
            assertEquals(first, orderWorkspacePaths(mode, items.reversed()))
        }
    }

    /** 11. 空列表不炸。 */
    @Test
    fun emptyInputReturnsEmpty() {
        for (mode in WORKSPACE_SORT_CYCLE) {
            assertEquals(emptyList<String>(), orderWorkspacePaths(mode, emptyList()))
        }
    }

    /** 12. 按钮无障碍文案 = 「排序：<label>」，三档各不相同且含中文标签。 */
    @Test
    fun labelIsSingleSource() {
        assertEquals("排序：最近活跃", workspaceSortLabel(WorkspaceSortMode.RECENT))
        assertEquals("排序：客户端交互", workspaceSortLabel(WorkspaceSortMode.INTERACTION))
        assertEquals("排序：工作区体积", workspaceSortLabel(WorkspaceSortMode.SIZE))
        assertNotEquals(
            WorkspaceSortMode.RECENT.id,
            WorkspaceSortMode.INTERACTION.id,
        )
    }

    /** 13. 持久化 id 与枚举一一对应（prefs 存的是 id，不是 label）。 */
    @Test
    fun persistedIdsRoundTrip() {
        WORKSPACE_SORT_CYCLE.forEach { mode ->
            assertEquals(mode, workspaceSortModeOf(mode.id))
            assertEquals(DEFAULT_WORKSPACE_SORT, WorkspaceSortMode.INTERACTION.id)
        }
    }

    /**
     * 14. B-2 补充（SIZE 档平手）：会话数与 lastUsed 同时平手时补 `previousIndex` 兑底
     *（与 web `compareWorkspaceGroupsBy` 的 `size` 支同口径：平手一律上一版相对位置 → path）。
     * 夹具代号：`workspace-sort-size-tie-previous-order`（阶段 2 晋升进真源）。
     */
    @Test
    fun sizeTieBreaksByPreviousIndexBeforePath() {
        // previousOrder = /c → /a → /b，与字典序（/a,/b,/c）相反 ⇒ 旧实现（只比 path）会反过来
        val items = listOf(
            item("/a", lastUsedMs = 1000L, sessionCount = 2, previousIndex = 1),
            item("/b", lastUsedMs = 1000L, sessionCount = 2, previousIndex = 2),
            item("/c", lastUsedMs = 1000L, sessionCount = 2, previousIndex = 0),
        )
        assertEquals(listOf("/c", "/a", "/b"), orderWorkspacePaths(WorkspaceSortMode.SIZE, items))
        // 阴控：上一版没有的新组（previousIndex = MAX_VALUE）排在最后，不插队
        val withNew = items + item("/0new", lastUsedMs = 1000L, sessionCount = 2)
        assertEquals(listOf("/c", "/a", "/b", "/0new"), orderWorkspacePaths(WorkspaceSortMode.SIZE, withNew))
    }

    /**
     * 15. 初始兜底序（升级后首次加载/无持久交互历史）：体积高的真实工作区压过刚建/零星测试工作区，
     * 不退化成 path 字典序（Bug2 回归；与 web `workspaces.js#initialWorkspaceOrder` 同口径）。
     */
    @Test
    fun initialOrderPrefersHighFrequencyOverSparseTestWorkspaces() {
        val items = listOf(
            item("/home/x/.pi/agent/pi-2860-test", lastUsedMs = 9_000L, sessionCount = 1),
            item("/home/x/pi-hub", lastUsedMs = 1_000L, sessionCount = 65),
            item("/home/x/gopeed", lastUsedMs = 5_000L, sessionCount = 26),
            item("/home/x/home", lastUsedMs = 2_000L, sessionCount = 2),
        )
        assertEquals(
            listOf("/home/x/pi-hub", "/home/x/gopeed", "/home/x/home", "/home/x/.pi/agent/pi-2860-test"),
            initialWorkspaceOrder(items),
        )
        // 阴控：按 path 字典序的旧退化结果会把 `.pi/.../pi-2860-test` 顶到第一（与期望相反）
        assertEquals("/home/x/.pi/agent/pi-2860-test", items.map { it.path }.sorted().first())
        // 同会话数按 lastUsed 降序，再同按 path；未分类固定最后
        assertEquals(
            listOf("/b", "/a", "/c", ""),
            initialWorkspaceOrder(
                listOf(
                    item("", lastUsedMs = 9_999L, sessionCount = 99),
                    item("/a", lastUsedMs = 100L, sessionCount = 2),
                    item("/c", lastUsedMs = 100L, sessionCount = 2),
                    item("/b", lastUsedMs = 900L, sessionCount = 2),
                ),
            ),
        )
    }

    /** 16. 交互档缺「上一版」时按初始兜底序补全，已有上一版相对位置不变。 */
    @Test
    fun seededInteractionPreviousOrderKeepsExistingAndUsesInitialFallback() {
        assertEquals(
            listOf("/old", "/high", "/mid"),
            seedInteractionPrevOrder(listOf("/old"), listOf("/high", "/mid", "/old")),
        )
        val items = listOf(
            item("/home/x/.pi/agent/pi-2860-test", lastUsedMs = 9_000L, sessionCount = 1),
            item("/home/x/pi-hub", lastUsedMs = 1_000L, sessionCount = 65),
        )
        val initial = initialWorkspaceOrder(items)
        val seeded = seedInteractionPrevOrder(emptyList(), initial)
        val sortInputs = items.map { item ->
            item.copy(
                interactionIndex = null,
                previousIndex = seeded.indexOf(item.path).takeIf { it >= 0 } ?: Int.MAX_VALUE,
            )
        }
        assertEquals(
            listOf("/home/x/pi-hub", "/home/x/.pi/agent/pi-2860-test"),
            orderWorkspacePaths(WorkspaceSortMode.INTERACTION, sortInputs),
        )
    }

    /* ---------- dual-client-align-r2 B-17（U9=web 补；android 抽同参纯函数对照）：mergeWorkspaces ---------- */

    private fun merge(
        server: List<Pair<String, Int>>,
        local: List<String>,
        activeCwd: String,
    ) = mergeWorkspaces(server.map { WorkspaceMergeInput(it.first, it.second) }, local, activeCwd)

    /** 夹具 workspace-merge-server-only。 */
    @Test
    fun workspaceMergeServerOnly() {
        assertEquals(
            WorkspaceMerge(
                rows = listOf(MergedWorkspaceRow(path = "/s", name = "s", sessions = 2)),
                activeCwd = "/s",
            ),
            merge(listOf("/s" to 2), emptyList(), "/s"),
        )
    }

    /** 夹具 workspace-merge-local-added：本地新增排在服务端行之后，会话数 0。 */
    @Test
    fun workspaceMergeLocalAdded() {
        assertEquals(
            WorkspaceMerge(
                rows = listOf(
                    MergedWorkspaceRow(path = "/s", name = "s", sessions = 2),
                    MergedWorkspaceRow(path = "/l", name = "l", sessions = 0),
                ),
                activeCwd = "/l",
            ),
            merge(listOf("/s" to 2), listOf("/l"), "/l"),
        )
    }

    /** 夹具 workspace-merge-dedupe-path：同 path 只出一行，且 local 不覆盖服务端会话数。 */
    @Test
    fun workspaceMergeDedupesByPathAndKeepsServerCounts() {
        val out = merge(listOf("/s" to 2), listOf("/s"), "")
        assertEquals(listOf("/s"), out.rows.map { it.path })
        assertEquals(2, out.rows.single().sessions)
        assertEquals("/s", out.activeCwd)
    }

    /** 夹具 workspace-merge-active-cwd：activeCwd 空 ⇒ 落到首行 path。 */
    @Test
    fun workspaceMergeFallsBackToFirstRowAsActiveCwd() {
        assertEquals("/a", merge(listOf("/a" to 1), emptyList(), "").activeCwd)
    }

    /** 坏样本 bad-workspace-merge-duplicate-path：同 path 输出两行 / local 覆盖服务端 sessions 必红。 */
    @Test
    fun badWorkspaceMergeDuplicatePathMustFail() {
        val out = merge(listOf("/s" to 2), listOf("/s"), "")
        assertEquals("同 path 不得出行两次", 1, out.rows.size)
        assertNotEquals("local 不得覆盖服务端会话数", 0, out.rows.single().sessions)
    }
}
