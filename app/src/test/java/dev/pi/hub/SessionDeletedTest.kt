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

    /** 3. 不命中（广播重放/本地已经删过）：逐字返回**同一实例**，别推多余重组、也别出无关提示。 */
    @Test
    fun `session_deleted 不命中返回同一实例`() {
        val rows = listOf(row("a"), row("b"))
        assertSame(rows, removeSessionRow(rows, "zzz"))
    }

    /** 4. 文案只有一份：`session_deleted` 与 `closed`/`/state` 真删路径用的都是它。 */
    @Test
    fun `已删除文案与流结束路径同一份`() {
        assertEquals("这个会话已被删除", STREAM_END_TEXT_DELETED)
    }
}
