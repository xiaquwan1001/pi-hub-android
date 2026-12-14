package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * dispatch-r8 lane A2：消费 SSE `session_deleted`（PLAN dispatch-r7 §2.1 的冻结帧形状
 * `{"type":"session_deleted","id":"<会话 id>","reason":"delete"}`）。
 *
 * 接线在 `AppViewModel.onSessionDeleted`（命中本流 ⇒ 摘行 + 回空视图；否则只摘行），
 * 这里钉它依赖的纯函数：帧 id 必须非空才动手、摘行对不命中要返回**同一实例**、
 * 文案与 `closed`/`/state` 真删路径共用同一份常量。
 *
 * dispatch-r10 lane A1 补第 5–7 条：`dropDeletedSessionRow`（非当前会话被删）的「只摘行」那一半
 * 现在真能走到了（`applyEvent` 在 `currentId` 早退之前按 `isGlobalSessionFrame` 分流），
 * 这里把它的连带语义（顺序表同步 / 计数 -1 / 不命中不改状态）按体内逐字调用的纯函数钉住。
 */
class SessionDeletedTest {

    private fun row(id: String) = SessionItem(
        id = id,
        name = null,
        preview = null,
        cwd = "/w",
        model = null,
        updatedAt = null,
        createdAt = null,
        live = true,
        status = null,
    )

    /** 1. 帧 id 缺失/空白 ⇒ 不摘行（宁可少摘，也不能拿空 id 去摘掉别的行）。 */
    @Test
    fun `session_deleted 帧缺 id 不动手`() {
        assertNull(deletedFrameSessionId(null))
        assertNull(deletedFrameSessionId(""))
        assertNull(deletedFrameSessionId("   "))
        assertEquals("abc", deletedFrameSessionId(" abc "))
    }

    /** 2. 命中：那一行被摘掉，其它行顺序不变（抽屉读的就是这份列表）。 */
    @Test
    fun `session_deleted 命中摘行`() {
        val rows = listOf(row("a"), row("b"), row("c"))
        val after = removeSessionRow(rows, "b")
        assertEquals(listOf("a", "c"), after.map { it.id })
    }

    /** 3. 不命中（广播重放/本地已经删过/行不在列表）：逐字返回**同一实例**，别推多余重组、也别出无关提示。 */
    @Test
    fun `session_deleted 不命中返回同一实例`() {
        val rows = listOf(row("a"), row("b"))
        assertSame(rows, removeSessionRow(rows, "zzz"))
        assertSame(rows, removeSessionRow(rows, "gone"))
    }

    /** 4. 文案只有一份：`session_deleted` 与 `closed`/`/state` 真删路径用的都是它。 */
    @Test
    fun `已删除文案与流结束路径同一份`() {
        assertEquals("这个会话已被删除", STREAM_END_TEXT_DELETED)
    }

    /**
     * 5. `dropDeletedSessionRow` 的连带：摘行命中时**顺序表**必须跟着缩（不是只改 `sessions`）。
     *
     * 这里用的是 `dropDeletedSessionRow` 体内逐字调用的两个纯函数（`removeSessionRow` +
     * `insertNewSessions(state, orderEntries(next))`）；两者分开看都没错，错的是漏了任一步——
     * 只摘 `sessions` 不重算 `sessionOrder` ⇒ 消失的 id 留在顺序表里，抽屉分组会把它当「已知但不在列表」。
     */
    @Test
    fun `摘行命中连带顺序表同步`() {
        val rows = listOf(row("a"), row("b"), row("c"))
        val order = SessionOrderState(
            ids = listOf("a", "b", "c"),
            ranks = mapOf("a" to 1L, "b" to 2L, "c" to 3L),
            committedAt = 7L,
        )
        val next = removeSessionRow(rows, "b")
        val nextOrder = insertNewSessions(order, next.map { OrderSession(id = it.id, rankMs = 0L) })
        assertEquals(listOf("a", "c"), next.map { it.id })
        assertEquals(listOf("a", "c"), nextOrder.ids)
        assertEquals(setOf("a", "c"), nextOrder.ranks.keys)
        // committedAt 是「上一次提交时刻」的诊断值，摘行不该把它抹掉（否则下一次提交的迟滞基准会归零）。
        assertEquals(7L, nextOrder.committedAt)
    }

    /**
     * 6. 计数口径：摘掉一行 = `remainingSessionTotal(sessionsTotal)`，下限 0
     * （`dropDeletedSessionRow`/`dropDeletedSession` 现在都调这个纯函数）。
     *
     * 复核 P2-1：旧写法在测试里把 `(0 - 1).coerceAtLeast(0)` 再算一遍 = 恒真、零信号（永远不可能红）。
     * 现在断言的是产品代码真正调用的那个函数，把它的实现改坏（比如去掉 `coerceAtLeast`）必红。
     */
    @Test
    fun `摘行计数与列表同源且停在零`() {
        val rows = listOf(row("a"), row("b"), row("c"))
        // 摘一行 ⇒ 计数正好减一（不是 -N、也不是不动）。
        assertEquals(2, remainingSessionTotal(rows.size))
        assertEquals(1, rows.size - removeSessionRow(rows, "b").size)
        // 列表空了（广播重放/本地已删）⇒ 计数夹在 0，不出负数。
        assertEquals(0, remainingSessionTotal(0))
        assertEquals(0, remainingSessionTotal(1))
    }
}
