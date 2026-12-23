package dev.pi.hub

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 最近活跃（recent）提交式排序 + 刷新按钮目录索引对账（纯函数 `RecentReport.kt` / `WorkspaceRefresh.kt`）。
 *
 * 覆盖：a 工具调用/中间进度不重排；b 完成且出现绿色正式汇报才提升；c 完成无绿点不提升；
 * d 其余两档排序不受影响；e 刷新后失效/他主机目录消失且工作区按当前排序重算；f 主机隔离不串列表。
 */
class RecentReportTest {

    private fun iso(ms: Long): String = Instant.ofEpochMilli(ms).toString()

    private fun item(
        id: String,
        cwd: String,
        ms: Long,
        lastStatus: String? = "done",
        live: Boolean = false,
        status: String? = null,
        isStreaming: Boolean = false,
    ) = SessionItem(
        id = id,
        name = id,
        preview = "p",
        cwd = cwd,
        model = null,
        updatedAt = iso(ms),
        createdAt = iso(ms),
        live = live,
        status = status,
        lastStatus = lastStatus,
        isStreaming = isStreaming,
    )

    private fun reportOrder(state: RecentReportState): List<String> = state.order

    @Test
    fun `a 工具调用与流式中间进度不改变最近活跃顺序`() {
        val a = item("a", "/w/a", 1_000)
        val b = item("b", "/w/b", 2_000, lastStatus = "running", live = true, status = "running", isStreaming = true)
        val init = commitRecentReports(RecentReportState(), listOf(a, b), mapOf("a" to 9_999L, "b" to 1_000L), null)
        assertEquals(listOf("b", "a"), reportOrder(init.state))
        assertEquals(listOf("/w/b", "/w/a"), init.state.workspaceOrder)

        // 工具调用/中间进度：b 的 updatedAt 继续变新，但仍 running（无绿色汇报）
        val bTool = b.copy(updatedAt = iso(5_000))
        val toolCommit = commitRecentReports(init.state, listOf(a, bTool), mapOf("a" to 9_999L, "b" to 1_000L), null)
        assertFalse("工具调用/流式中间进度不得改 recentReport", toolCommit.changed)
        assertTrue(toolCommit.promotedIds.isEmpty())
        assertEquals(listOf("b", "a"), reportOrder(toolCommit.state))
        assertEquals(listOf("/w/b", "/w/a"), toolCommit.state.workspaceOrder)
        // 阴控：按任意 updatedAt 提升的坏实现会给出 promotedIds == [b]，与判据相反
        assertFalse(toolCommit.promotedIds.contains("b"))
    }

    @Test
    fun `b 完成一轮且出现绿色正式汇报才提升会话与工作区到最前`() {
        val a = item("a", "/w/a", 1_000)
        val bWorking = item("b", "/w/b", 2_000, lastStatus = "running", live = true, status = "running", isStreaming = true)
        val readAt = mapOf("a" to 9_999L, "b" to 1_000L)
        val init = commitRecentReports(RecentReportState(), listOf(a, bWorking), readAt, null)
        // 绿点判据复用与 UI 同一状态源：只有完成未读的最新条 b 绿
        val greenBefore = greenReportIds(listOf(a, bWorking), readAt, null)
        assertFalse("running 会话不得是绿点", greenBefore.contains("b"))
        val bDone = item("b", "/w/b", 6_000, lastStatus = "done")
        val green = greenReportIds(listOf(a, bDone), readAt, null)
        assertTrue(green.contains("b"))
        assertFalse(green.contains("a"))

        // 先构造 a 在后、b 在前（b 之前已提升过），让 a 完成且出现绿点应把 a 提到最前
        val baseline2 = commitRecentReports(
            RecentReportState(),
            listOf(item("a", "/w/a", 1_000), item("b", "/w/b", 2_000, lastStatus = "running", live = true, status = "running")),
            readAt,
            null,
        )
        val aDone = item("a", "/w/a", 12_000, lastStatus = "done")
        val lifted = commitRecentReports(
            baseline2.state,
            listOf(aDone, item("b", "/w/b", 2_000, lastStatus = "running", live = true, status = "running")),
            readAt,
            null,
        )
        assertTrue(lifted.changed)
        assertEquals(listOf("a"), lifted.promotedIds)
        assertEquals(listOf("/w/a"), lifted.promotedWorkspaces)
        assertEquals(listOf("a", "b"), reportOrder(lifted.state))
        assertEquals(listOf("/w/a", "/w/b"), lifted.state.workspaceOrder)

        // 幂等：同一绿点重复扫描不重复提升、不抖
        val repeat = commitRecentReports(
            lifted.state,
            listOf(aDone, item("b", "/w/b", 2_000, lastStatus = "running", live = true, status = "running")),
            readAt,
            null,
        )
        assertFalse(repeat.changed)
        assertTrue(repeat.promotedIds.isEmpty())
        assertEquals(listOf("a", "b"), reportOrder(repeat.state))

        // 工作区排序输入取冻结 recentRanks：a 在 recent 档被排到前面，b 的实时时间戳不能抢走
        val inputs = listOf(
            WorkspaceSortInput(path = "/w/a", lastUsedMs = lifted.state.workspaceRanks.getValue("/w/a"), previousIndex = 0),
            WorkspaceSortInput(path = "/w/b", lastUsedMs = lifted.state.workspaceRanks.getValue("/w/b"), previousIndex = 1),
        )
        assertEquals(listOf("/w/a", "/w/b"), orderWorkspacePaths(WorkspaceSortMode.RECENT, inputs))
        // b 工作状态时间戳再变新，也不进入冻结 rank 输入
        val bWorkingLater = item("b", "/w/b", 99_000, lastStatus = "running", live = true, status = "running")
        val unchanged = commitRecentReports(lifted.state, listOf(aDone, bWorkingLater), readAt, null)
        assertEquals("/w/a", unchanged.state.workspaceOrder.first())
    }

    @Test
    fun `c 完成但无正式汇报不提升`() {
        val a = item("a", "/w/a", 1_000)
        val bWorking = item("b", "/w/b", 2_000, lastStatus = "running", live = true, status = "running")
        val readAt = mapOf("a" to 9_999L, "b" to 1_000L)
        val base = commitRecentReports(RecentReportState(), listOf(a, bWorking), readAt, null).state
        val cases = listOf(
            "已读" to item("a", "/w/a", 8_000, lastStatus = "done"),
            "error" to item("a", "/w/a", 8_000, lastStatus = "error"),
            "aborted" to item("a", "/w/a", 8_000, lastStatus = "aborted"),
        )
        for ((label, row) in cases) {
            val res = commitRecentReports(base, listOf(row, bWorking), mapOf("a" to 9_999L, "b" to 1_000L), null)
            assertFalse("完成但无绿点（$label）不得提升", res.changed)
            assertTrue(res.promotedIds.isEmpty())
            assertEquals(listOf("b", "a"), reportOrder(res.state))
        }
        // 同工作区非最新条（更旧未读）不提升
        val nonNewest = commitRecentReports(
            base,
            listOf(item("a", "/w/a", 8_000), item("b", "/w/a", 9_000)),
            mapOf("a" to 0L, "b" to 9_999L),
            null,
        )
        assertTrue(nonNewest.promotedIds.isEmpty())
        assertEquals(listOf("b", "a"), reportOrder(nonNewest.state))
        // 当前会话（currentId 抑制绿点）不提升
        val current = commitRecentReports(base, listOf(item("a", "/w/a", 8_000), bWorking), mapOf("a" to 0L, "b" to 1_000L), null, "a")
        assertTrue(current.promotedIds.isEmpty())
        assertEquals(listOf("b", "a"), reportOrder(current.state))
    }

    @Test
    fun `d 其余两种排序不受最近活跃状态影响`() {
        val recent = RecentReportState(order = listOf("b", "a"), ranks = mapOf("a" to 1L, "b" to 9_000L))
        val items = listOf(
            WorkspaceSortInput(path = "/w/a", lastUsedMs = 1_000L, sessionCount = 1, interactionIndex = 0, previousIndex = 0),
            WorkspaceSortInput(path = "/w/b", lastUsedMs = 9_000L, sessionCount = 3, interactionIndex = 1, previousIndex = 1),
        )
        // interaction / size 的排序只读自己的输入；recent 的 ranks/order 不参与
        assertEquals(
            listOf("/w/a", "/w/b"),
            orderWorkspacePaths(WorkspaceSortMode.INTERACTION, items),
        )
        assertEquals(
            listOf("/w/b", "/w/a"),
            orderWorkspacePaths(WorkspaceSortMode.SIZE, items),
        )
        assertEquals(listOf("b", "a"), recent.order)
    }

    @Test
    fun `e 刷新后失效目录与他主机目录立刻剔除且工作区按当前排序状态重算`() {
        val rec = reconcileWorkspaceIndexForRefresh(
            saved = listOf("/w/a", "/w/b", "/stale/gone", "/host-b/old"),
            knownCwds = listOf("/stale/gone", "/w/a"),
            hidden = setOf("/stale/gone", "/host-b/old", "/w/a"),
            pinned = listOf("/stale/gone", "/w/b"),
            collapsed = setOf("/host-b/old", "/w/b"),
            groups = listOf(
                WorkspaceGroupEntry("g1", "工作", listOf("/w/a", "/stale/gone")),
                WorkspaceGroupEntry("g2", "别机", listOf("/host-b/old")),
            ),
            recent = listOf("/stale/gone", "/w/b", "/w/a"),
            serverCwds = listOf("/w/a", "/w/b"),
            sessionCwds = listOf("/w/a", "/w/b"),
            activeCwd = "/w/a",
            home = null,
        )
        assertEquals(listOf("/w/a", "/w/b"), rec.saved)
        assertEquals(listOf("/w/a"), rec.knownCwds)
        assertEquals(setOf("/w/a"), rec.hidden)
        assertEquals(listOf("/w/b"), rec.pinned)
        assertEquals(setOf("/w/b"), rec.collapsed)
        assertEquals(listOf("/w/a"), rec.groups.single().paths)
        assertEquals(listOf("/w/b", "/w/a"), rec.recent)
        assertEquals(listOf("g1"), rec.groups.map { it.id })
        assertTrue(rec.removed.contains("/stale/gone") && rec.removed.contains("/host-b/old"))
        // 阴控：不过滤的坏实现会保留 /stale/gone（与判据相反）
        assertFalse(rec.saved.contains("/stale/gone"))

        // 工作区按当前排序状态（recent 冻结 rank）重算：失效路径不再出现，/w/b 在前
        val ranks = mapOf("/w/a" to 1_000L, "/w/b" to 5_000L)
        val inputs = rec.saved.map { path ->
            WorkspaceSortInput(path = path, lastUsedMs = ranks.getValue(path), previousIndex = rec.saved.indexOf(path))
        }
        assertEquals(listOf("/w/b", "/w/a"), orderWorkspacePaths(WorkspaceSortMode.RECENT, inputs))
        // 失效会话/工作区从最近活跃状态剔除
        val pruned = commitRecentReports(
            RecentReportState(order = listOf("b", "a", "gone"), ranks = mapOf("a" to 1_000L, "b" to 5_000L, "gone" to 9L), workspaceOrder = listOf("/stale/gone", "/w/b", "/w/a"), workspaceRanks = mapOf("/stale/gone" to 9L, "/w/b" to 5_000L, "/w/a" to 1_000L), initialized = true),
            listOf(item("a", "/w/a", 1_000), item("b", "/w/b", 5_000)),
            mapOf("a" to 9_999L, "b" to 9_999L),
            null,
        )
        assertEquals(listOf("b", "a"), pruned.state.order)
        assertEquals(listOf("/w/b", "/w/a"), pruned.state.workspaceOrder)
        assertFalse(pruned.state.workspaceRanks.containsKey("/stale/gone"))
    }

    @Test
    fun `g 服务端工作区表不可信（断网或旧服务端）时刷新一条索引都不删`() {
        val saved = listOf("/w/a", "/stale/gone", "/host-b/old")
        val knownCwds = listOf("/stale/gone", "/w/a")
        val hidden = setOf("/stale/gone", "/host-b/old", "/w/a")
        val pinned = listOf("/stale/gone", "/w/b")
        val collapsed = setOf("/host-b/old", "/w/b")
        val groups = listOf(
            WorkspaceGroupEntry("g1", "工作", listOf("/w/a", "/stale/gone")),
            WorkspaceGroupEntry("g2", "别机", listOf("/host-b/old")),
        )
        val recent = listOf("/stale/gone", "/w/b", "/w/a")
        val untrusted = reconcileWorkspaceIndexForRefresh(
            saved = saved,
            knownCwds = knownCwds,
            hidden = hidden,
            pinned = pinned,
            collapsed = collapsed,
            groups = groups,
            recent = recent,
            serverCwds = emptyList(),
            sessionCwds = listOf("/w/a"),
            activeCwd = "/w/a",
            home = null,
            trusted = false,
        )
        assertEquals(saved, untrusted.saved)
        assertEquals(knownCwds, untrusted.knownCwds)
        assertEquals(hidden, untrusted.hidden)
        assertEquals(pinned, untrusted.pinned)
        assertEquals(collapsed, untrusted.collapsed)
        assertEquals(groups, untrusted.groups)
        assertEquals(recent, untrusted.recent)
        assertEquals("/w/a", untrusted.activeCwd)
        assertTrue("不可信时不得报告任何 removed", untrusted.removed.isEmpty())
        // 阴控：同一夹具 trusted=true 会裁掉 /stale/gone（判据有判别力）
        val trusted = reconcileWorkspaceIndexForRefresh(
            saved = saved,
            knownCwds = knownCwds,
            hidden = hidden,
            pinned = pinned,
            collapsed = collapsed,
            groups = groups,
            recent = recent,
            serverCwds = emptyList(),
            sessionCwds = listOf("/w/a"),
            activeCwd = "/w/a",
            home = null,
            trusted = true,
        )
        assertFalse(trusted.saved.contains("/stale/gone"))
    }

    @Test
    fun `h 删除会话后 recentReport 清理该 id 与所属工作区残留`() {
        val before = RecentReportState(
            order = listOf("a", "b"),
            ranks = mapOf("a" to 1_000L, "b" to 2_000L),
            workspaceOrder = listOf("/w/a", "/w/b"),
            workspaceRanks = mapOf("/w/a" to 1_000L, "/w/b" to 2_000L),
            seenReports = mapOf("b" to 2_000L),
            initialized = true,
        )
        val after = commitRecentReports(
            before,
            listOf(item("a", "/w/a", 1_000)),
            mapOf("a" to 9_999L),
            null,
        ).state
        assertEquals(listOf("a"), after.order)
        assertFalse(after.ranks.containsKey("b"))
        assertFalse(after.seenReports.containsKey("b"))
        assertFalse(after.workspaceOrder.contains("/w/b"))
        assertFalse(after.workspaceRanks.containsKey("/w/b"))
    }

    @Test
    fun `f 主机隔离：他主机目录与别台 home 路径不进入当前主机列表`() {
        val rec = reconcileWorkspaceIndexForRefresh(
            saved = listOf("/home/host-a/proj", "/home/host-b/other", "/stale/gone"),
            knownCwds = listOf("/home/host-b/other"),
            hidden = setOf("/home/host-b/other"),
            pinned = listOf("/home/host-b/other"),
            collapsed = setOf("/home/host-b/other"),
            groups = listOf(WorkspaceGroupEntry("g", "B", listOf("/home/host-b/other"))),
            recent = listOf("/home/host-b/other", "/home/host-a/proj"),
            serverCwds = listOf("/home/host-a/proj"),
            sessionCwds = emptyList(),
            activeCwd = "/home/host-a/proj",
            home = "/home/host-a",
        )
        assertEquals(listOf("/home/host-a/proj"), rec.saved)
        assertTrue(rec.knownCwds.isEmpty())
        assertTrue(rec.hidden.isEmpty())
        assertTrue(rec.pinned.isEmpty())
        assertTrue(rec.collapsed.isEmpty())
        assertTrue("空分组（只剩他主机路径）不再保留", rec.groups.isEmpty())
        assertEquals(listOf("/home/host-a/proj"), rec.recent)
        assertTrue(rec.removed.any { it.contains("host-b") || it == "/home/host-b/other" })
    }
}
