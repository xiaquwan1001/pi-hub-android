package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-32（R-5）：草稿条数上限 40 与转义编解码。
 *
 * 夹具真源：`.pi/plans/cross-platform/fixtures/intents/pending/drafts.json`
 * （`drafts-cap-40` / `drafts-cap-order` / `drafts-encode-escape`）；
 * 坏样本：`pending/bad-samples.json#bad-drafts-cap-41-kept`。
 */
class DraftsTest {

    @Test
    fun `drafts-cap-40：41 条只保留末尾 40 条（丢最早）`() {
        val entries = (0..40).associate { "k$it" to "v$it" }
        val encoded = encodeDrafts(entries)
        val decoded = decodeDrafts(encoded)
        assertEquals(40, decoded.size)
        assertEquals((1..40).map { "k$it" }, decoded.keys.toList())
        assertFalse("最早的 k0 必须被裁掉", "k0" in decoded)
    }

    @Test
    fun `drafts-cap-order：空白值丢弃且保留原序`() {
        val encoded = encodeDrafts(linkedMapOf("a" to "1", "b" to "  ", "c" to "3", "d" to "4"))
        val decoded = decodeDrafts(encoded)
        assertEquals(listOf("a", "c", "d"), decoded.keys.toList())
        assertEquals("1", decoded["a"])
        assertEquals("3", decoded["c"])
        assertEquals("4", decoded["d"])
    }

    @Test
    fun `drafts-encode-escape：换行与制表与反斜杠转义且可逆`() {
        val text = "line1\nline2\t\\x"
        assertEquals("k\tline1\\nline2\\t\\\\x", encodeDrafts(mapOf("k" to text)))
        assertEquals(text, decodeDrafts(encodeDrafts(mapOf("k" to text)))["k"])
    }

    @Test
    fun `坏样本 bad-drafts-cap-41-kept：41 条不裁必须红`() {
        val entries = (0..40).associate { "k$it" to "v$it" }
        val encoded = encodeDrafts(entries)
        assertEquals("输出行数必须恰好 40", 40, encoded.split("\n").size)
        assertEquals(40, DRAFT_MAX_ENTRIES)
    }

    @Test
    fun `坏样本：转义丢内容必须红（含反斜杠的正文往返相等）`() {
        val text = "C:\\tmp\\a\\n.txt"
        assertEquals(text, decodeDrafts(encodeDrafts(mapOf("s" to text)))["s"])
        assertTrue(decodeDrafts(encodeDrafts(mapOf("s" to text))).isNotEmpty())
    }

    @Test
    fun `坏行跳过（没有 tab 或空键）`() {
        assertTrue(decodeDrafts("no-tab-line\n\tempty-key\nk\tok").let { it.keys == setOf("k") })
    }
}
