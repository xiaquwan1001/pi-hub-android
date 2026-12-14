package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dispatch-r8 lane A2：`GET /v1/sessions/:id/entries?since=&limit=` 的纯逻辑（`Entries.kt`）。
 *
 * 契约（`pi-hub/docs/PROTOCOL.md:164` + pi `docs/rpc-commands.md#get_entries`）：
 *   - `since` = 上次的 `nextSince`（entry id 是持久游标），页面按 append 顺序追加；
 *   - 游标对不上 ⇒ `409 stale_cursor` ⇒ 归零重拉**一次**，再失效就放弃；
 *   - 非 live 诚实回空集（不 spawn）⇒ 一条都不许丢、游标不许乱推。
 *
 * 纯函数、无 org.json（本仓单测没开 `isReturnDefaultValues`，真 org.json 桩会抛）。
 */
class EntriesTest {

    private fun entry(id: String, type: String = "message", preview: String = "p-$id") =
        SessionEntry(id = id, type = type, preview = preview, raw = """{"id":"$id","type":"$type"}""")

    private fun page(
        vararg ids: String,
        leafId: String? = null,
        nextSince: String? = null,
    ) = SessionEntriesPage(entries = ids.map { entry(it) }, leafId = leafId, nextSince = nextSince)

    /** 1. 续页按 append 顺序追加到尾部，`nextSince`/`leafId` 跟着推进。 */
    @Test
    fun `merge 追加新条目并推进 nextSince`() {
        val prev = page("a", "b", leafId = "b", nextSince = "b")
        val merged = mergeEntries(prev, page("c", "d", leafId = "d", nextSince = "d"))
        assertEquals(listOf("a", "b", "c", "d"), merged.entries.map { it.id })
        assertEquals("d", merged.nextSince)
        assertEquals("d", merged.leafId)
    }

    /**
     * 2. 同一 entryId **就地覆盖**（游标失效归零重拉会把整段重发一遍）：不许追加第二条，
     *    否则 LazyColumn 的 key 撞车直接硬崩。
     */
    @Test
    fun `同 entryId 就地覆盖不重复追加`() {
        val prev = page("a", "b", nextSince = "b")
        val merged = mergeEntries(
            prev,
            SessionEntriesPage(
                entries = listOf(entry("b", preview = "新内容"), entry("c")),
                leafId = "c",
                nextSince = "c",
            ),
        )
        assertEquals(listOf("a", "b", "c"), merged.entries.map { it.id })
        // 覆盖到的是原位置的那条，内容换成新页的
        assertEquals("新内容", merged.entries[1].preview)
        assertEquals("c", merged.nextSince)
    }

    /** 3. 同一页合并两次结果不变（幂等）：重连/重开视图重复拉同一段不会翻倍。 */
    @Test
    fun `同一页合并两次结果不变`() {
        val prev = page("a", nextSince = "a")
        val once = mergeEntries(prev, page("b", leafId = "b", nextSince = "b"))
        val twice = mergeEntries(once, page("b", leafId = "b", nextSince = "b"))
        assertEquals(once, twice)
    }

    /**
     * 4. 非 live 会话诚实回空集（`{entries:[],leafId:null,nextSince:since}`）：已有条目一条都不丢，
     *    游标不因为「服务端把传入的 since 原样回了」而乱推。
     */
    @Test
    fun `非 live 空集不丢条目也不推进游标`() {
        val prev = page("a", "b", leafId = "b", nextSince = "b")
        val merged = mergeEntries(prev, SessionEntriesPage(entries = emptyList(), leafId = null, nextSince = "b"))
        assertEquals(listOf("a", "b"), merged.entries.map { it.id })
        assertEquals("b", merged.nextSince)
        assertEquals("b", merged.leafId)
        // 首屏就是非 live（prev 也空）：还是空集，没有游标可推
        val cold = mergeEntries(SessionEntriesPage(emptyList()), SessionEntriesPage(emptyList(), null, null))
        assertTrue(cold.entries.isEmpty())
        assertNull(cold.nextSince)
    }

    /** 5. 游标失效**只归零重拉一次**：第 1 次失效 ⇒ ReloadFromScratch，第 2 次 ⇒ GiveUp。 */
    @Test
    fun `stale_cursor 只归零重拉一次`() {
        assertEquals(1, STALE_CURSOR_MAX_RELOADS)
        assertEquals(StaleCursorAction.ReloadFromScratch, staleCursorPlan(attempts = 0, stale = true))
        assertEquals(StaleCursorAction.GiveUp, staleCursorPlan(attempts = 1, stale = true))
        assertEquals(StaleCursorAction.GiveUp, staleCursorPlan(attempts = 2, stale = true))
        // 不是游标问题：一次都不重拉
        assertEquals(StaleCursorAction.GiveUp, staleCursorPlan(attempts = 0, stale = false))
    }

    /**
     * 6. 真的只发两次请求：第一次带 since、游标失效后归零（since=null）重拉一次，仍失效就抛出。
     *    （阴性控制：把 [STALE_CURSOR_MAX_RELOADS] 改成 2 或让 [withStaleCursorRetry] 循环重拉 ⇒ 本用例红。）
     */
    @Test
    fun `withStaleCursorRetry 只发两次就放弃`() {
        val cursors = ArrayList<String?>()
        val stale = { HubHttpException(409, "stale cursor", "stale_cursor") }
        val err = runCatching {
            withStaleCursorRetry(since = "b") { cursor ->
                cursors += cursor
                throw stale()
            }
        }.exceptionOrNull()
        assertEquals(listOf<String?>("b", null), cursors)
        assertTrue(err is HubHttpException && isStaleCursor(err))
    }

    /** 7. 非游标错误（例如 `409 session_locked`）立刻抛出：不许因为它是 409 就重拉。 */
    @Test
    fun `非游标错误一次都不重拉`() {
        var calls = 0
        val locked = HubHttpException(409, "session locked", "session_locked")
        val err = runCatching {
            withStaleCursorRetry(since = "b") { _ ->
                calls++
                throw locked
            }
        }.exceptionOrNull()
        assertEquals(1, calls)
        assertSame(locked, err)
    }

    /** 8. 正常路径不重拉：一次命中就把结果原样交出去。 */
    @Test
    fun `正常路径只发一次`() {
        var calls = 0
        val result = withStaleCursorRetry(since = "b") { cursor ->
            calls++
            page("c", nextSince = cursor)
        }
        assertEquals(1, calls)
        assertEquals("b", result.nextSince)
    }

    /** 9. 类型标签：认识的中文化、不认识的照原样（不猜、不伪造内容）。 */
    @Test
    fun `条目类型标签口径固定`() {
        assertEquals("消息", entryTypeLabel("message"))
        assertEquals("压缩摘要", entryTypeLabel("compaction"))
        assertEquals("被放弃分支摘要", entryTypeLabel("branch_summary"))
        assertEquals("some_new_type", entryTypeLabel("some_new_type"))
    }
}
