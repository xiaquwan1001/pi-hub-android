package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r11 E2：本地已读时间戳表（`Prefs.readAt`）的手写编码 / 上限 / 记账纯函数。
 * 与 Drafts.kt 同一套口径：落盘格式是 `key \t 毫秒` 每行一条，能离线往返。
 */
class ReadAtTest {

    @Test
    fun `往返：两个会话的已读时间原样回来`() {
        val map = linkedMapOf("ses_1" to 1_700_000_000_000L, "ses_2" to 1_700_000_500_000L)
        assertEquals(map, decodeReadAt(encodeReadAt(map)))
    }

    @Test
    fun `空表编成空串，空串解成空表`() {
        assertEquals("", encodeReadAt(emptyMap()))
        assertEquals(emptyMap<String, Long>(), decodeReadAt(""))
        assertEquals(emptyMap<String, Long>(), decodeReadAt("   \n "))
    }

    @Test
    fun `键里的制表符与换行被转义，解回来不分行`() {
        val key = "a\tb\nc\\d"
        val raw = encodeReadAt(mapOf(key to 42L))
        assertEquals(1, raw.split("\n").size)
        assertEquals(mapOf(key to 42L), decodeReadAt(raw))
    }

    @Test
    fun `坏样本行（缺毫秒、非法毫秒、空键）被丢弃，不炸`() {
        val raw = "ses_1\t1700000000000\ngarbage-no-tab\nses_2\tnot-a-number\n\tabc\nses_3\t0"
        assertEquals(mapOf("ses_1" to 1_700_000_000_000L), decodeReadAt(raw))
    }

    @Test
    fun `编码超过 200 条时只留最近读的 200 条`() {
        val map = LinkedHashMap<String, Long>()
        for (i in 1..250) map["s$i"] = i.toLong()
        val decoded = decodeReadAt(encodeReadAt(map))
        assertEquals(READ_AT_MAX_ENTRIES, decoded.size)
        assertTrue(decoded.containsKey("s250"))
        assertFalse(decoded.containsKey("s1"))
        assertFalse(decoded.containsKey("s50"))
        assertTrue(decoded.containsKey("s51"))
    }

    @Test
    fun `withReadAt 覆盖同 id 的旧时间戳`() {
        val next = withReadAt(mapOf("a" to 1L, "b" to 2L), "a", 9L)
        assertEquals(mapOf("a" to 9L, "b" to 2L), next)
    }

    @Test
    fun `withReadAt 空 id 不改表`() {
        val cur = mapOf("a" to 1L)
        assertEquals(cur, withReadAt(cur, "  ", 9L))
    }

    @Test
    fun `withReadAt 超上限同样丢最早的`() {
        val cur = LinkedHashMap<String, Long>()
        for (i in 1..READ_AT_MAX_ENTRIES) cur["old$i"] = i.toLong()
        val next = withReadAt(cur, "fresh", 10_000L)
        assertEquals(READ_AT_MAX_ENTRIES, next.size)
        assertTrue(next.containsKey("fresh"))
        assertFalse(next.containsKey("old1"))
    }
}
