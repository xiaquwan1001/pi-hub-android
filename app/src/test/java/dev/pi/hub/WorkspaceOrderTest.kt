package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

/**
 * 工作区排序纯函数单测（PLAN ui-r10 F3）：按组内最新会话 `updatedMs` 全局降序，
 * 主机侧新出现的 cwd 必须在列表里并按新鲜度前移，用户显式 hidden 的不出现。
 */
class WorkspaceOrderTest {

    private fun session(cwd: String, updatedAt: String) = SessionItem(
        id = "s-$cwd-$updatedAt",
        name = null,
        preview = null,
        cwd = cwd,
        model = null,
        updatedAt = updatedAt,
        createdAt = updatedAt,
        live = false,
        status = null,
    )

    private fun paths(list: List<Workspace>) = list.map { it.path }

    @Test
    fun newHostCwdWithoutPrefsRecordComesFirst() {
        // 用户在主机上新建了 /work/new（手机端 prefs 里没有这条记录，knownCwds 也没见过）
        val order = orderWorkspaces(
            sessions = listOf(
                session("/work/old", "2026-12-05T10:00:00Z"),
                session("/work/new", "2026-12-06T09:00:00Z"),
            ),
            saved = listOf("/work/old"),
            knownCwds = listOf("/work/old"),
            active = "/work/old",
            hidden = emptySet(),
        )
        assertEquals(listOf("/work/new", "/work/old"), paths(order))
        // prefs 里没有的 cwd 是「派生」工作区（custom=false，可从侧边栏隐藏而不是删除）
        assertEquals(false, order.first { it.path == "/work/new" }.custom)
        assertEquals(true, order.first { it.path == "/work/old" }.custom)
    }

    @Test
    fun oldCwdWithFreshActivityFloatsUp() {
        val order = orderWorkspaces(
            sessions = listOf(
                session("/work/a", "2026-12-01T10:00:00Z"),
                session("/work/b", "2026-12-06T11:30:00Z"),
                session("/work/c", "2026-12-04T08:00:00Z"),
            ),
            saved = listOf("/work/a", "/work/b", "/work/c"),
            knownCwds = emptyList(),
            active = "/work/a",
            hidden = emptySet(),
        )
        assertEquals(listOf("/work/b", "/work/c", "/work/a"), paths(order))
    }

    @Test
    fun hiddenWorkspaceNeverAppears() {
        val order = orderWorkspaces(
            sessions = listOf(
                session("/work/keep", "2026-12-05T10:00:00Z"),
                session("/work/hidden", "2026-12-06T10:00:00Z"), // 最新，但被用户隐藏
            ),
            saved = listOf("/work/keep", "/work/hidden"),
            knownCwds = listOf("/work/hidden"),
            active = "/work/keep",
            hidden = setOf("/work/hidden"),
        )
        assertEquals(listOf("/work/keep"), paths(order))
    }

    @Test
    fun serverWorkspaceOnlyKnownToHostJoinsCandidates() {
        // 手机从没打开过 /work/remote，只有服务端汇总知道它（PLAN workspace-search-r1 §2.2）：
        // 它必须出现在抽屉里，并按服务端的 lastUsedAt 排到本地老会话之前。
        val serverUsed = Instant.parse("2026-12-06T10:00:00Z").toEpochMilli()
        val order = orderWorkspaces(
            sessions = listOf(session("/work/local", "2026-12-01T10:00:00Z")),
            saved = emptyList(),
            knownCwds = emptyList(),
            active = "",
            hidden = emptySet(),
            serverCwds = listOf("/work/remote/"),
            serverLastUsed = mapOf("/work/remote" to serverUsed),
        )
        assertEquals(listOf("/work/remote", "/work/local"), paths(order))
        assertEquals(false, order.first { it.path == "/work/remote" }.custom)
        assertEquals(serverUsed, order.first { it.path == "/work/remote" }.lastUsedMs)
    }

    @Test
    fun localSessionTimeWinsOverServerLastUsed() {
        // 同一工作区两边都有时间：本地会话更新，就按本地的（服务端时间只补「没有本地会话」的缺）
        val local = session("/work/a", "2026-12-06T10:00:00Z")
        val order = orderWorkspaces(
            sessions = listOf(local),
            saved = listOf("/work/a"),
            knownCwds = emptyList(),
            active = "/work/a",
            hidden = emptySet(),
            serverCwds = listOf("/work/a"),
            serverLastUsed = mapOf("/work/a" to Instant.parse("2026-12-01T10:00:00Z").toEpochMilli()),
        )
        assertEquals(local.updatedMs, order.single().lastUsedMs)
    }

    @Test
    fun hiddenServerWorkspaceNeverAppears() {
        val order = orderWorkspaces(
            sessions = emptyList(),
            saved = emptyList(),
            knownCwds = emptyList(),
            active = "",
            hidden = setOf("/work/hidden"),
            serverCwds = listOf("/work/hidden", "/work/keep"),
            serverLastUsed = mapOf(
                "/work/hidden" to Instant.parse("2026-12-06T10:00:00Z").toEpochMilli(),
                "/work/keep" to Instant.parse("2026-12-05T10:00:00Z").toEpochMilli(),
            ),
        )
        assertEquals(listOf("/work/keep"), paths(order))
    }

    @Test
    fun workspaceWithoutSessionsSortsAfterOnesWithActivity() {
        val order = orderWorkspaces(
            sessions = listOf(session("/work/used", "2026-12-06T10:00:00Z")),
            saved = listOf("/work/idle", "/work/used"),
            knownCwds = emptyList(),
            active = "/work/idle",
            hidden = emptySet(),
        )
        assertEquals(listOf("/work/used", "/work/idle"), paths(order))
    }

    @Test
    fun olderWorkspaceBannerUsesDormantTier() {
        val now = Instant.parse("2026-12-14T00:00:00Z").toEpochMilli()
        val day = 86_400_000L
        fun group(path: String, rankMs: Long, inactive: Boolean = false) = WorkspaceGroup(
            workspace = Workspace(path, path, inactive = inactive),
            sessions = emptyList(),
            rankMs = rankMs,
        )
        val groups = listOf(
            group("/w/recent", now - 2 * day),
            group("/w/old7", now - 10 * day),
            group("/w/old30", now - 45 * day),
            group("/w/pinned", now - 60 * day),
            group("/w/marked", now - 60 * day, inactive = true),
            group("/w/unknown", 0L),
        )
        assertEquals(
            2,
            dormantWorkspaceCount(groups, pinnedPaths = setOf("/w/pinned"), nowMs = now),
        )
        assertEquals("加载更早工作区（不活跃 2 个）", olderWorkspaceBannerLabel(2))
    }
}
