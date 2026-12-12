package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 抽屉会话行尾三态图标（`statusBadge` + `newestIdsByWorkspace`）的口径。
 * r11 E2 原口径：进行中=转圈、异常退出=红点、完成未读=绿点；
 * ui-r16 R1/R2 修正：`lastStatus == "running"` 优先转圈；绿点只给**每个工作区最新那一条**已完成会话。
 */
class SessionBadgeTest {

    @Test
    fun `live 且 running-思考-压缩 ⇒ 转圈`() {
        for (s in listOf("running", "thinking", "compacting")) {
            assertEquals(
                "status=$s",
                SessionBadge.SPINNER,
                statusBadge(
                    live = true, status = s, lastStatus = "error",
                    updatedMs = 10L, readAtMs = 0L, isNewestInWorkspace = true,
                ),
            )
        }
    }

    @Test
    fun `R1：live + status=running + 上一轮 lastStatus=error ⇒ 仍转圈（红点不得盖住本轮）`() {
        assertEquals(
            SessionBadge.SPINNER,
            statusBadge(
                live = true, status = "running", lastStatus = "error",
                updatedMs = 10L, readAtMs = 0L, isNewestInWorkspace = true,
            ),
        )
    }

    @Test
    fun `R1：live + status=idle + lastStatus=running ⇒ 转圈（服务端把在跑标在 lastStatus 上）`() {
        assertEquals(
            SessionBadge.SPINNER,
            statusBadge(
                live = true, status = "idle", lastStatus = "running",
                updatedMs = 10L, readAtMs = 0L, isNewestInWorkspace = false,
            ),
        )
        // 非 live 但 lastStatus=running（服务端只给 lastStatus 的老行）同样是「在跑」。
        assertEquals(
            SessionBadge.SPINNER,
            statusBadge(
                live = false, status = null, lastStatus = " Running ",
                updatedMs = 10L, readAtMs = 0L, isNewestInWorkspace = true,
            ),
        )
    }

    @Test
    fun `live 但已 idle（终态）⇒ 按 lastStatus 走红点`() {
        assertEquals(
            SessionBadge.ERROR,
            statusBadge(
                live = true, status = "idle", lastStatus = "error",
                updatedMs = 10L, readAtMs = 0L, isNewestInWorkspace = true,
            ),
        )
    }

    @Test
    fun `非 live 且 lastStatus 是 error-aborted ⇒ 红点（且压过未读）`() {
        for (s in listOf("error", "aborted", "ERROR", " Aborted ")) {
            assertEquals(
                "lastStatus=$s",
                SessionBadge.ERROR,
                statusBadge(
                    live = false, status = null, lastStatus = s,
                    updatedMs = 10L, readAtMs = 0L, isNewestInWorkspace = true,
                ),
            )
        }
    }

    @Test
    fun `R2：最新一条且已完成未读 ⇒ 绿点`() {
        assertEquals(
            SessionBadge.UNREAD,
            statusBadge(
                live = false, status = null, lastStatus = "done",
                updatedMs = 200L, readAtMs = 100L, isNewestInWorkspace = true,
            ),
        )
    }

    @Test
    fun `R2：同工作区的非最新会话即使未读 ⇒ 不标绿（不追溯）`() {
        assertEquals(
            SessionBadge.NONE,
            statusBadge(
                live = false, status = null, lastStatus = "done",
                updatedMs = 200L, readAtMs = 100L, isNewestInWorkspace = false,
            ),
        )
    }

    @Test
    fun `R2：最新但最后一轮 aborted ⇒ 红点（不是绿点）`() {
        assertEquals(
            SessionBadge.ERROR,
            statusBadge(
                live = false, status = null, lastStatus = "aborted",
                updatedMs = 200L, readAtMs = 100L, isNewestInWorkspace = true,
            ),
        )
    }

    @Test
    fun `updatedMs 等于或早于已读时间 ⇒ 不显示`() {
        assertEquals(
            SessionBadge.NONE,
            statusBadge(
                live = false, status = null, lastStatus = "done",
                updatedMs = 100L, readAtMs = 100L, isNewestInWorkspace = true,
            ),
        )
        assertEquals(
            SessionBadge.NONE,
            statusBadge(
                live = false, status = null, lastStatus = "done",
                updatedMs = 50L, readAtMs = 100L, isNewestInWorkspace = true,
            ),
        )
    }

    @Test
    fun `老服务端没有 lastStatus（null）按 done 处理，不画红点`() {
        assertEquals(
            SessionBadge.UNREAD,
            statusBadge(
                live = false, status = null, lastStatus = null,
                updatedMs = 200L, readAtMs = 100L, isNewestInWorkspace = true,
            ),
        )
        assertEquals(
            SessionBadge.NONE,
            statusBadge(
                live = false, status = null, lastStatus = null,
                updatedMs = 100L, readAtMs = 100L, isNewestInWorkspace = true,
            ),
        )
    }

    @Test
    fun `live 行的 status 大小写与空白不影响转圈判定`() {
        assertEquals(
            SessionBadge.SPINNER,
            statusBadge(
                live = true, status = " Running ", lastStatus = "done",
                updatedMs = 0L, readAtMs = 0L, isNewestInWorkspace = false,
            ),
        )
    }

    // ---- newestIdsByWorkspace（ui-r16 R2） ----

    private fun session(id: String, cwd: String?, updatedMs: Long): SessionItem =
        SessionItem(
            id = id,
            name = null,
            preview = null,
            cwd = cwd,
            model = null,
            updatedAt = java.time.Instant.ofEpochMilli(updatedMs).toString(),
            createdAt = null,
            live = false,
            status = null,
        )

    @Test
    fun `每个工作区只留 updatedMs 最大的那条`() {
        val ids = newestIdsByWorkspace(
            listOf(
                session("a-old", "/w/a", 1_000L),
                session("a-new", "/w/a", 3_000L),
                session("a-mid", "/w/a", 2_000L),
                session("b-only", "/w/b", 500L),
            ),
            home = "/home/me",
        )
        assertEquals(setOf("a-new", "b-only"), ids)
    }

    @Test
    fun `更新时间相同 ⇒ 取 id 字典序最小，且与输入顺序无关`() {
        val list = listOf(
            session("b", "/w/a", 2_000L),
            session("a", "/w/a", 2_000L),
            session("c", "/w/a", 2_000L),
        )
        assertEquals(setOf("a"), newestIdsByWorkspace(list, home = null))
        assertEquals(setOf("a"), newestIdsByWorkspace(list.reversed(), home = null))
    }

    @Test
    fun `工作区隔离：按 canonicalWorkspacePath 归一（~-尾斜杠-点斜杠算同一个）`() {
        val ids = newestIdsByWorkspace(
            listOf(
                session("tilde", "~/work", 1_000L),
                session("abs", "/home/me/work", 2_000L),
                session("slash", "/home/me/work/", 3_000L),
                session("dot", "/home/me/./work", 500L),
                session("other", "/home/me/other", 100L),
            ),
            home = "/home/me",
        )
        // 同一个归一工作区里只有 slash 最新；other 各自一条。
        assertEquals(setOf("slash", "other"), ids)
    }

    @Test
    fun `空 cwd 归未分类组，同样只留一条`() {
        val ids = newestIdsByWorkspace(
            listOf(
                session("n1", null, 1_000L),
                session("n2", "", 2_000L),
                session("w1", "/w", 10L),
            ),
            home = "/home/me",
        )
        assertTrue(ids.contains("n2"))
        assertTrue(ids.contains("w1"))
        assertFalse(ids.contains("n1"))
        assertEquals(2, ids.size)
    }
}
