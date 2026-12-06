package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r10 F7：输入草稿按会话/工作区隔离 + 落盘编码（纯函数，无 Android 依赖）。 */
class DraftKeyTest {

    @Test
    fun `有会话 id 时按键 id 隔离，同一项目不同会话互不影响`() {
        val a = draftKeyOf("aaa", "/w/proj", "/w/proj")
        val b = draftKeyOf("bbb", "/w/proj", "/w/proj")
        assertEquals("s:aaa", a)
        assertEquals("s:bbb", b)
        assertFalse(a == b)
    }

    @Test
    fun `新会话窗口按工作区分，切项目再切回来草稿还在`() {
        assertEquals("n:/w/a", draftKeyOf(null, "/w/a", "/w/fallback"))
        assertEquals("n:/w/a", draftKeyOf("  ", "/w/a", "/w/fallback"))
        assertEquals("n:/w/b", draftKeyOf(null, "/w/b", "/w/fallback"))
    }

    @Test
    fun `没有 activeCwd 时回退到默认 cwd，都空则用占位键`() {
        assertEquals("n:/w/def", draftKeyOf(null, "", "/w/def"))
        assertEquals("n:-", draftKeyOf(null, " ", ""))
    }

    @Test
    fun `编码往返保留换行制表符与反斜杠`() {
        val map = mapOf(
            "s:1" to "第一行\n第二行\t带 tab\\反斜杠",
            "n:/w/a" to "草稿 2",
        )
        val back = decodeDrafts(encodeDrafts(map))
        assertEquals(map, back)
    }

    @Test
    fun `空白草稿不落盘，解码忽略坏行`() {
        val enc = encodeDrafts(mapOf("s:1" to "   ", "s:2" to ""))
        assertEquals("", enc)
        assertEquals(emptyMap<String, String>(), decodeDrafts(""))
        // 没有 \t 的行、key 为空的行都跳过；合法行照常
        val back = decodeDrafts("garbage\n\ts:9\t坏\ns:3\t真正的草稿")
        assertEquals(mapOf("s:3" to "真正的草稿"), back)
    }

    @Test
    fun `超过上限只保留最近写入的条目`() {
        val big = LinkedHashMap<String, String>()
        repeat(DRAFT_MAX_ENTRIES + 5) { i -> big["s:$i"] = "draft $i" }
        val back = decodeDrafts(encodeDrafts(big))
        assertEquals(DRAFT_MAX_ENTRIES, back.size)
        assertTrue(back.containsKey("s:${DRAFT_MAX_ENTRIES + 4}"))
        assertFalse(back.containsKey("s:0"))
    }
}
