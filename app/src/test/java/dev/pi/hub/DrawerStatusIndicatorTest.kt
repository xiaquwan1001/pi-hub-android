package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dispatch-r12 lane A3：抽屉状态展示统一（与 web W2 同口径）。
 *
 * 口径（PLAN dispatch-r12 §1.2c #3）：
 * - 工作区组头：有活跃（active/生成中）⇒ 蓝色转圈；否则有已完成未读 ⇒ 绿色圆点；否则不显示；
 *   绿点绝不表示活跃（active 压过 unread）。
 * - 会话行：无前置状态槽位/蓝转圈、标题不缩进；行内状态只用文字徽标（生成中/待唤醒/不活跃）；
 * - 语义统一：active/生成中 绝不显示待唤醒；待唤醒 = idle+parked；不活跃 = 非 live+inactive；
 *   刷新/列表/SSE patch 后组头指示器随状态重算。
 */
class DrawerStatusIndicatorTest {

    private fun item(
        id: String,
        live: Boolean = false,
        status: String? = null,
        lastStatus: String? = null,
        liveness: String? = null,
        parked: Boolean = false,
        isStreaming: Boolean = false,
        isCompacting: Boolean = false,
        inactive: Boolean = false,
        updatedAt: String = "2026-12-16T10:00:00.000Z",
        cwd: String? = "/w",
    ) = SessionItem(
        id = id,
        name = null,
        preview = null,
        cwd = cwd,
        model = null,
        updatedAt = updatedAt,
        createdAt = null,
        live = live,
        status = status,
        lastStatus = lastStatus,
        inactive = inactive,
        liveness = liveness,
        parked = parked,
        isStreaming = isStreaming,
        isCompacting = isCompacting,
    )

    private fun repoFile(rel: String): java.io.File {
        var dir: java.io.File? = java.io.File("").absoluteFile
        repeat(6) {
            val f = java.io.File(dir, rel)
            if (f.exists()) return f
            dir = dir?.parentFile
        }
        error("找不到仓库文件 $rel")
    }

    @Test
    fun `组头指示器优先级：活跃 ⇒ 蓝转圈压过未读，绿点只给已完成未读`() {
        assertEquals(
            WorkspaceHeaderIndicator.SPINNER,
            workspaceHeaderIndicator(hasActive = true, hasUnread = true),
        )
        assertEquals(
            WorkspaceHeaderIndicator.SPINNER,
            workspaceHeaderIndicator(hasActive = true, hasUnread = false),
        )
        assertEquals(
            WorkspaceHeaderIndicator.UNREAD,
            workspaceHeaderIndicator(hasActive = false, hasUnread = true),
        )
        assertEquals(
            WorkspaceHeaderIndicator.NONE,
            workspaceHeaderIndicator(hasActive = false, hasUnread = false),
        )
        // 阴控：旧「用绿点表示活跃」形状（active 落进 UNREAD 分支）与枚举优先级不符，必红。
        assertFalse(workspaceHeaderIndicator(hasActive = true, hasUnread = false) == WorkspaceHeaderIndicator.UNREAD)
    }

    @Test
    fun `组头指示器：组内有活跃会话 ⇒ SPINNER（即使同时有未读绿点会话）`() {
        val busy = item("busy", live = true, status = "running", liveness = "active")
        val unread = item(
            "done",
            live = false,
            lastStatus = "done",
            updatedAt = "2026-12-16T11:00:00.000Z",
        )
        val readAt = mapOf("done" to 0L)
        val newest = setOf("done")
        assertEquals(
            WorkspaceHeaderIndicator.SPINNER,
            workspaceGroupIndicator(listOf(unread, busy), readAt, newest),
        )
        // streaming / compacting / 旧服务端 lastStatus=running 同样算活跃（转圈，不是绿点）。
        for (active in listOf(
            item("s", live = true, status = "thinking", isStreaming = true, liveness = "parked", parked = true),
            item("c", live = true, status = "compacting", isCompacting = true),
            item("legacy", live = false, lastStatus = "running", inactive = true),
        )) {
            assertEquals(
                "active=${active.id}",
                WorkspaceHeaderIndicator.SPINNER,
                workspaceGroupIndicator(listOf(unread, active), readAt, newest),
            )
        }
    }

    @Test
    fun `组头指示器：无活跃且最新已完成未读 ⇒ UNREAD；已读或非最新未读 ⇒ NONE`() {
        val newest = item("new", live = false, lastStatus = "done", updatedAt = "2026-12-16T11:00:00.000Z")
        val older = item("old", live = false, lastStatus = "done", updatedAt = "2026-12-16T10:00:00.000Z")
        assertEquals(
            WorkspaceHeaderIndicator.UNREAD,
            workspaceGroupIndicator(listOf(newest), mapOf("new" to 0L), setOf("new")),
        )
        // 已读（readAt >= updatedMs）⇒ 不显示绿点。
        val readMs = newest.updatedMs
        assertEquals(
            WorkspaceHeaderIndicator.NONE,
            workspaceGroupIndicator(listOf(newest), mapOf("new" to readMs), setOf("new")),
        )
        // 非最新那条未读 ⇒ 不追溯（NONE）。
        assertEquals(
            WorkspaceHeaderIndicator.NONE,
            workspaceGroupIndicator(listOf(older), mapOf("old" to 0L), setOf("new")),
        )
        // 异常收尾不算完成未读 ⇒ 不显示绿点。
        val errored = item("err", live = false, lastStatus = "error")
        assertEquals(
            WorkspaceHeaderIndicator.NONE,
            workspaceGroupIndicator(listOf(errored), mapOf("err" to 0L), setOf("err")),
        )
    }

    @Test
    fun `组头指示器：待唤醒（idle+parked）与不活跃不算活跃 ⇒ 不显示转圈`() {
        val parked = item("p", live = true, status = "idle", liveness = "parked", parked = true)
        val inactive = item("i", live = false, status = "idle", inactive = true)
        assertEquals(
            WorkspaceHeaderIndicator.NONE,
            workspaceGroupIndicator(listOf(parked), emptyMap(), emptySet()),
        )
        assertEquals(
            WorkspaceHeaderIndicator.NONE,
            workspaceGroupIndicator(listOf(inactive), emptyMap(), emptySet()),
        )
        assertEquals("待唤醒", sessionLivenessBadge(parked))
        assertEquals("不活跃", sessionLivenessBadge(inactive))
    }

    @Test
    fun `active 绝不显示待唤醒：转圈行压制判活徽标（lastStatus=running 也不显示不活跃）`() {
        val streaming = item("s", live = true, status = "thinking", liveness = "parked", parked = true)
        assertNull(sessionLivenessBadge(streaming))
        val legacyRunning = item("r", live = false, lastStatus = "running", inactive = true)
        // 老服务端的 lastStatus=running 在行内是转圈（active 证据）⇒ 不得叠「不活跃」/「待唤醒」。
        assertNull(sessionLivenessBadge(legacyRunning))
        // 三态文案与 web 同口径。
        val parked = item("p", live = true, status = "idle", liveness = "parked", parked = true)
        assertEquals("待唤醒", liveRowStatusLabel(parked))
        val busy = item("b", live = true, status = "running", isStreaming = true, liveness = "active")
        assertEquals("生成中", liveRowStatusLabel(busy))
        val gone = item("g", live = false, inactive = true)
        assertEquals("不活跃", liveRowStatusLabel(gone))
        val idle = item("i", live = true, status = "idle", liveness = "inactive")
        assertEquals("空闲", sessionLivenessBadge(idle))
        assertEquals("空闲", liveRowStatusLabel(idle))
    }

    @Test
    fun `当前会话不挂组头绿点（currentId 排除，与 web newestUnreadIdsByWorkspace 同口径）`() {
        val newest = item("cur", live = true, status = "idle", lastStatus = "done", updatedAt = "2026-12-16T11:00:00.000Z")
        val readAt = mapOf("cur" to 0L)
        val newestIds = setOf("cur")
        // 阴控：不传 currentId（旧实现）⇒ 最新已完成未读照旧亮绿点。
        assertEquals(WorkspaceHeaderIndicator.UNREAD, workspaceGroupIndicator(listOf(newest), readAt, newestIds))
        // 修复后：正在看这条会话 ⇒ 不挂绿点（停留在当前会话上也点得掉）。
        assertEquals(
            WorkspaceHeaderIndicator.NONE,
            workspaceGroupIndicator(listOf(newest), readAt, newestIds, currentId = "cur"),
        )
        // 当前看的是其它会话 ⇒ 该组最新未读照常亮绿点。
        assertEquals(
            WorkspaceHeaderIndicator.UNREAD,
            workspaceGroupIndicator(listOf(newest), readAt, newestIds, currentId = "other"),
        )
    }

    @Test
    fun `SSE patch 后组头指示器随状态重算（未读绿点 ⇒ 活跃转圈）`() {
        val done = item("x", live = false, lastStatus = "done", updatedAt = "2026-12-16T11:00:00.000Z")
        val readAt = mapOf("x" to 0L)
        val newest = setOf("x")
        assertEquals(
            WorkspaceHeaderIndicator.UNREAD,
            workspaceGroupIndicator(listOf(done), readAt, newest),
        )
        // session_live 帧把同一行切成生成中 ⇒ 组头立即变蓝转圈（不再用绿点表示活跃）。
        val frame = parseLiveStatusFrame(
            """{"type":"session_live","id":"x","live":true,"status":"running","isStreaming":true,"liveness":"active","parked":false}""",
        )
        assertNotNull(frame)
        val patched = applyLiveFrameToSessions(listOf(done), frame!!)
        assertEquals(
            WorkspaceHeaderIndicator.SPINNER,
            workspaceGroupIndicator(patched, readAt, newest),
        )
    }

    @Test
    fun `会话行无前置状态槽位锚点：仅组头用蓝转圈、会话行只用文字状态徽标`() {
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        assertEquals(16, SESSION_STATUS_SLOT_DP)
        assertTrue(ui.contains("internal const val SESSION_STATUS_SLOT_DP = 16"))

        val row = ui.substringAfter("private fun SessionRow(").substringBefore("/** 一个血缘徽标")
        assertFalse("SessionRow 不得再有前置状态槽位（会话不再缩进）", row.contains("Modifier.size(SESSION_STATUS_SLOT_DP.dp)"))
        assertFalse("SessionRow 不得再画前置 when(badge) 转圈/圆点块", row.contains("when (badge) {"))
        assertFalse("SessionRow 不得再画蓝色转圈（仅工作区组头使用蓝转圈）", row.contains("CircularProgressIndicator"))
        assertTrue("会话行状态用文字徽标（生成中/待唤醒/不活跃）", row.contains("val rowStatusTag = when"))
        assertTrue("active/生成中 映射为「生成中」文字标签", row.contains("-> t(\"live.generating\")"))
        assertTrue("行内状态徽标保留 trailing 渲染", row.contains("if (rowStatusTag != null)"))
        assertTrue("生成中/待唤醒用绿色，不活跃用次级色", row.contains("color = if (rowStatusTag == t(\"live.inactive\")) c.secondary else c.success"))

        val header = ui.substringAfter("private fun WorkspaceHeader(").substringBefore("private fun WorkspaceSearchRow(")
        assertTrue(
            "组头指示器必须走纯函数 workspaceGroupIndicator 且 key 含 sessions/readAt/newest/currentId",
            header.contains("remember(sessions, readAt, newestSessionIds, currentId)") &&
                header.contains("workspaceGroupIndicator(sessions, readAt, newestSessionIds, currentId)"),
        )
        assertTrue("组头活跃用蓝色转圈（c.primary）", header.contains("WorkspaceHeaderIndicator.SPINNER") && header.contains("color = c.primary"))
        assertTrue("组头未读用绿色圆点（c.success）", header.contains("WorkspaceHeaderIndicator.UNREAD") && header.contains("background(c.success)"))

        val drawer = ui.substringAfter("private fun DrawerContent(").substringBefore("private fun buildWorkspaceGroups(")
        assertTrue("DrawerContent 必须把 readAt / newestSessionIds / currentId 传给组头", drawer.contains("readAt = st.readAt"))
        assertTrue(drawer.contains("newestSessionIds = newestSessionIds"))
        assertTrue(drawer.contains("currentId = st.currentId"))
    }
}
