package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r10 F3：全量档下的轻量刷新（只拉首页 50 行）与本地全量列表的合并语义。 */
class SessionPageMergeTest {

    private fun item(id: String, ts: String, preview: String? = null) = SessionItem(
        id = id,
        name = null,
        preview = preview,
        cwd = "/w",
        model = null,
        updatedAt = ts,
        createdAt = null,
        live = false,
        status = null,
    )

    private fun merge(fresh: List<SessionItem>, old: List<SessionItem>): List<SessionItem> =
        mergeSessionPage(fresh, old)

    @Test
    fun `首页同 id 的行用新值覆盖（标题与时间跟着新鲜）`() {
        val old = listOf(item("a", "2026-12-06T10:00:00Z", "旧标题"), item("b", "2026-12-06T09:00:00Z"))
        val fresh = listOf(item("a", "2026-12-06T11:00:00Z", "新标题"))
        val out = merge(fresh, old)
        assertEquals(2, out.size)
        assertEquals("新标题", out[0].preview)
        assertEquals("a", out[0].id)
        assertEquals("b", out[1].id)
    }

    @Test
    fun `首页没覆盖到的老行保留，不因一次轻量刷新丢掉「查看全部」里的会话`() {
        val old = listOf(item("a", "2026-12-06T10:00:00Z"), item("z", "2026-12-05T10:00:00Z"))
        val fresh = listOf(item("a", "2026-12-06T10:00:00Z"))
        val out = merge(fresh, old)
        assertEquals(listOf("a", "z"), out.map { it.id })
    }

    @Test
    fun `结果按 updatedAt 降序，同时间用 id 兜底（与服务端排序同口径）`() {
        val ts = "2026-12-06T10:00:00Z"
        val out = merge(
            listOf(item("b", ts), item("c", "2026-12-06T09:00:00Z")),
            listOf(item("a", ts), item("d", "2026-12-01T00:00:00Z")),
        )
        assertEquals(listOf("a", "b", "c", "d"), out.map { it.id })
    }

    @Test
    fun `新会话（只出现在首页）排到最前`() {
        val out = merge(
            listOf(item("new", "2026-12-06T12:00:00Z")),
            listOf(item("old", "2026-12-06T08:00:00Z")),
        )
        assertEquals("new", out.first().id)
        assertTrue(out.size == 2)
    }
}
