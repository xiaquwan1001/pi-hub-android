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
    fun `withAllReadAt 把所有会话记成已读且取 max(now, updatedMs)`() {
        val cur = mapOf("a" to 10L)
        val next = withAllReadAt(cur, listOf("a" to 200L, "b" to 50L, " " to 1L), nowMs = 100L)
        assertEquals(200L, next.getValue("a"))
        assertEquals(100L, next.getValue("b"))
        assertEquals(2, next.size)
    }

    @Test
    fun `withAllReadAt 旧值不倒退且保留列表之外条目`() {
        val cur = mapOf("a" to 500L, "old" to 7L)
        val next = withAllReadAt(cur, listOf("a" to 200L, "b" to 50L), nowMs = 100L)
        assertEquals(500L, next.getValue("a"))
        assertEquals(100L, next.getValue("b"))
        assertEquals(7L, next.getValue("old"))
        assertEquals(3, next.size)
    }

    @Test
    fun `withAllReadAt 空列表不改表、非法 updatedMs 回落 now`() {
        val cur = mapOf("a" to 10L)
        assertEquals(cur, withAllReadAt(cur, emptyList(), nowMs = 100L))
        assertEquals(100L, withAllReadAt(emptyMap(), listOf("a" to 0L), nowMs = 100L).getValue("a"))
    }

    @Test
    fun `定期清理档位只认 0 1 7 30 坏值回落关闭`() {
        assertEquals(listOf(0, 1, 7, 30), UNREAD_CLEAR_DAY_OPTIONS)
        assertEquals(0, normalizeUnreadClearDays(0))
        assertEquals(1, normalizeUnreadClearDays(1))
        assertEquals(7, normalizeUnreadClearDays(7))
        assertEquals(30, normalizeUnreadClearDays(30))
        assertEquals(0, normalizeUnreadClearDays(-1))
        assertEquals(0, normalizeUnreadClearDays(3))
        assertEquals(0, normalizeUnreadClearDays(Int.MAX_VALUE))
    }

    @Test
    fun `未读定期清理到期判据：未启动或关闭不触发，跨天触发，时钟回拨不触发`() {
        val day = UNREAD_CLEAR_DAY_MS
        assertFalse(unreadClearDue(0L, 1, 100L * day))
        assertFalse(unreadClearDue(10L * day, 0, 100L * day))
        assertFalse(unreadClearDue(10L * day, 1, 10L * day + day - 1))
        assertTrue(unreadClearDue(10L * day, 1, 11L * day))
        assertTrue(unreadClearDue(10L * day, 7, 17L * day))
        assertFalse(unreadClearDue(10L * day, 7, 16L * day))
        assertFalse("时钟回拨不触发", unreadClearDue(10L * day, 1, 9L * day))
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
