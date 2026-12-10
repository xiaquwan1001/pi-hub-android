package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SSE `session_added` 到达后的列表合并（PLAN r6-compat §3.2）：新会话必须真的插进列表并被标 `new`，
 * 幂等重放不能插出两条。纯函数 `mergeAddedSession`，无 Android 依赖。
 */
class SessionAddedTest {

    private fun row(id: String, lineage: SessionLineage? = null) = SessionItem(
        id = id,
        name = null,
        preview = null,
        cwd = "/w",
        model = null,
        updatedAt = null,
        createdAt = null,
        live = true,
        status = null,
        lineage = lineage,
    )

    /** 1. 新 id 插到最前（抽屉置顶）+ 进 `recentlyAdded`（`new` 徐标）。 */
    @Test
    fun newSessionIsPrependedAndMarked() {
        val (sessions, recent) = mergeAddedSession(
            sessions = listOf(row("a"), row("b")),
            recent = emptyMap(),
            row = row("c"),
            nowMs = 1_000L,
        )
        assertEquals(listOf("c", "a", "b"), sessions.map { it.id })
        assertEquals(1_000L, recent["c"])
    }

    /** 2. 已有 id（广播重放/前台轮询先到）就地更新那一行，不重复插入、不重置徐标时间。 */
    @Test
    fun existingSessionReplacesInPlace() {
        val (sessions, recent) = mergeAddedSession(
            sessions = listOf(row("a"), row("b")),
            recent = mapOf("b" to 500L),
            row = row("b"),
            nowMs = 9_000L,
        )
        assertEquals(listOf("a", "b"), sessions.map { it.id })
        assertEquals(500L, recent["b"])
    }

    /** 3. `recentlyAdded` 是有界表：超出上限只留最新的 N 条（展示用，不许无限涨）。 */
    @Test
    fun recentIsBounded() {
        var recent: Map<String, Long> = emptyMap()
        var sessions: List<SessionItem> = emptyList()
        for (i in 0 until 5) {
            val (next, nextRecent) = mergeAddedSession(sessions, recent, row("s$i"), nowMs = i.toLong(), maxRecent = 3)
            sessions = next
            recent = nextRecent
        }
        assertEquals(3, recent.size)
        assertTrue(recent.keys.containsAll(listOf("s2", "s3", "s4")))
    }

    /** 4. handoff 派生出的行带血缘：插入后徽标能直接用（父 id 不丢）。 */
    @Test
    fun addedRowKeepsLineage() {
        val lineage = SessionLineage(parentId = "parent", relation = "handoff", source = "hub", depth = 1, goal = "收尾")
        val (sessions, _) = mergeAddedSession(emptyList(), emptyMap(), row("new", lineage), nowMs = 1L)
        assertEquals("parent", sessions.single().lineage?.parentId)
        assertEquals("交棒自", lineageParentLabel(sessions.single().lineage!!)?.removePrefix("⇄ "))
        assertEquals("收尾", sessions.single().lineage?.goal)
    }
}
