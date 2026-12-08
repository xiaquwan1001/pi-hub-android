package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 工作区删除（mobile-r14 #4）：删的是**该工作区的会话 + 入口**，磁盘目录/文件不动。
 * 纯函数口径见 `workspaceSessionIds` / `workspaceDeletePlan`（真机取证见 DEVICE-VERIFY §4）。
 */
class WorkspaceDeleteTest {

    private val home = "/home/me"

    private fun session(id: String, cwd: String?, updatedAt: String = "2026-12-07T10:00:00Z") = SessionItem(
        id = id,
        name = null,
        preview = null,
        cwd = cwd,
        model = null,
        updatedAt = updatedAt,
        createdAt = updatedAt,
        live = false,
        status = null,
    )

    @Test
    fun `工作区里的会话按 canonical path 归组`() {
        val sessions = listOf(
            session("a", "/home/me/work"),
            session("b", "~/work"),
            session("c", "/home/me/work/"),
            session("d", "/home/me/other"),
            session("e", null),
        )
        assertEquals(listOf("a", "b", "c"), workspaceSessionIds(sessions, "~/work", home))
        assertEquals(listOf("a", "b", "c"), workspaceSessionIds(sessions, "/home/me/work", home))
    }

    @Test
    fun `空 path 不命中任何会话（未分类不能被整个删掉）`() {
        val sessions = listOf(session("a", null), session("b", "  "))
        assertTrue(workspaceSessionIds(sessions, "", home).isEmpty())
    }

    @Test
    fun `home 未知时仍然按字面归一化匹配`() {
        val sessions = listOf(session("a", "/home/me/work/"), session("b", "~/work"))
        assertEquals(listOf("a"), workspaceSessionIds(sessions, "/home/me/work", home = null))
    }

    @Test
    fun `四个入口来源都清掉命中项，其它工作区原样保留`() {
        val plan = workspaceDeletePlan(
            path = "~/work",
            home = home,
            saved = listOf("/home/me/work", "/home/me/other"),
            knownCwds = listOf("/home/me/work/", "/home/me/other", "/tmp/x"),
            hidden = setOf("/home/me/work", "/tmp/x"),
            recent = listOf("~/work", "/home/me/other"),
        )
        assertEquals(listOf("/home/me/other"), plan.workspaces)
        assertEquals(listOf("/home/me/other", "/tmp/x"), plan.knownCwds)
        assertEquals(setOf("/tmp/x"), plan.hidden)
        assertEquals(listOf("/home/me/other"), plan.recent)
    }

    @Test
    fun `空 path 时什么都不清（防御：未分类不是工作区）`() {
        val plan = workspaceDeletePlan(
            path = " ",
            home = home,
            saved = listOf("/home/me/work"),
            knownCwds = listOf("/home/me/work"),
            hidden = setOf("/home/me/work"),
            recent = listOf("/home/me/work"),
        )
        assertEquals(listOf("/home/me/work"), plan.workspaces)
        assertEquals(listOf("/home/me/work"), plan.knownCwds)
        assertEquals(setOf("/home/me/work"), plan.hidden)
        assertEquals(listOf("/home/me/work"), plan.recent)
    }

    @Test
    fun `删掉的工作区不再出现在侧边栏（与 orderWorkspaces 对齐）`() {
        val sessions = listOf(session("a", "/home/me/work"), session("b", "/home/me/other"))
        val plan = workspaceDeletePlan(
            path = "/home/me/work",
            home = home,
            saved = listOf("/home/me/work"),
            knownCwds = listOf("/home/me/work"),
            hidden = emptySet(),
            recent = emptyList(),
        )
        val remaining = orderWorkspaces(
            sessions = sessions.filterNot { it.id in workspaceSessionIds(sessions, "/home/me/work", home) },
            saved = plan.workspaces,
            knownCwds = plan.knownCwds,
            active = "/home/me/other",
            hidden = plan.hidden,
            home = home,
        )
        assertEquals(listOf("/home/me/other"), remaining.map { it.path })
    }
}
