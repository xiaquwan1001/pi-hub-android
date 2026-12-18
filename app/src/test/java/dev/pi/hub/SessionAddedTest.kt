package dev.pi.hub

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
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

    @Before
    fun setUp() {
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        Strings.missing.clear()
    }

    @After
    fun tearDown() {
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        Strings.missing.clear()
    }

    private fun rowCwd(id: String, cwd: String) = SessionItem(
        id = id,
        name = null,
        preview = null,
        cwd = cwd,
        model = null,
        updatedAt = null,
        createdAt = null,
        live = true,
        status = null,
    )

    /** 5. dispatch-r17 B①：JSON null parentSessionId 不得变字面量 "null"，不建伪 lineage。 */
    @Test
    fun `null parentSessionId 不建血缘`() {
        assertNull(sessionAddedParentId(null))
        assertNull(sessionAddedParentId("null"))
        assertNull(sessionAddedParentId("  "))
        assertNull(addedSessionLineage(null, null))
        assertNull(addedSessionLineage(null, "null"))
        val positive = addedSessionLineage(null, " parent-1 ")
        assertEquals("parent-1", positive?.parentId)
        assertEquals("pi", positive?.source)
        // 行里已带聚合血缘时原样保留（不被平铺字段覆盖）
        val existing = SessionLineage(parentId = "hub-parent", relation = "handoff", source = "hub")
        assertEquals("hub-parent", addedSessionLineage(existing, null)?.parentId)
    }

    /** 6. dispatch-r17 B②：同工作区的 handoff 才写 uiNotice（文案走键表，父缺退「上一会话」）。 */
    @Test
    fun `同工作区 handoff 提示文案`() {
        val sessions = listOf(rowCwd("cur", "/w"), rowCwd("parent", "/w"))
        assertTrue(
            shouldNoticeHandoff(
                eventCwd = "/w/",
                currentId = "cur",
                sessions = sessions,
                activeCwd = "/w",
                hostCwd = "/w",
            ),
        )
        assertEquals(
            "交棒已建立：父会话 → 新会话",
            handoffNoticeText(parentTitle = "父会话", parentId = "parent", childTitle = "新会话"),
        )
        // 父 id 为 null（新建会话）不能把 "null" 写进提示
        assertEquals("交棒已建立：上一会话 → 新会话", handoffNoticeText(null, null, "新会话"))
    }

    /** 7. dispatch-r17 B②：异工作区的 handoff 只插行，不弹全局提示。 */
    @Test
    fun `异工作区 handoff 不写 uiNotice`() {
        assertFalse(
            shouldNoticeHandoff(
                eventCwd = "/other",
                currentId = "cur",
                sessions = listOf(rowCwd("cur", "/w")),
                activeCwd = "/w",
                hostCwd = "/w",
            ),
        )
        // 事件没带 cwd 也不猜、不弹
        assertFalse(shouldNoticeHandoff(null, "cur", listOf(rowCwd("cur", "/w")), "/w", "/w"))
    }

    /** 8. dispatch-r17 B②：无当前会话时按 activeCwd 判定，空则退主机默认目录 hostCwd。 */
    @Test
    fun `无当前会话时按 activeCwd 判定`() {
        val sessions = listOf(rowCwd("old", "/old"))
        assertEquals("/w", observedWorkspaceCwd(null, sessions, activeCwd = "/w", hostCwd = "/home"))
        assertEquals("/home", observedWorkspaceCwd(null, sessions, activeCwd = "", hostCwd = "/home"))
        assertTrue(shouldNoticeHandoff("/w", null, sessions, activeCwd = "/w", hostCwd = "/home"))
        assertFalse(shouldNoticeHandoff("/old", null, sessions, activeCwd = "/w", hostCwd = "/home"))
        // 当前会话存在时以会话 cwd 为准（即使 activeCwd 指向别处）
        assertTrue(shouldNoticeHandoff("/old", "old", sessions, activeCwd = "/w", hostCwd = "/home"))
    }
}
