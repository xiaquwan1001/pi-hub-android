package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 历史分页 / 本地缓存的纯逻辑单测（[HistoryPaging]）。
 *
 * 这里只碰纯函数：合并语义、更早一页的 key 区间、淘汰判据、缓存文件名。
 * 真机口径（滚动位置、缓存命中）在 `.pi/plans/mobile-r10/DEVICE-VERIFY.md` 里核。
 */
class HistoryPagingTest {

    private fun raw(id: String) = """{"entryId":"$id","role":"user","text":"$id"}"""

    /** 测试里用「entryId=xxx」这种字符串当 id 提取器，避免单元测试依赖 org.json。 */
    private fun idOf(s: String): String? =
        Regex("\"entryId\":\"([^\"]+)\"").find(s)?.groupValues?.get(1)

    // ---------- mergeNewestPage ----------

    @Test
    fun emptyCacheKeepsFreshPage() {
        val fresh = listOf(raw("m4"), raw("m5"))
        assertEquals(fresh, mergeNewestPage(emptyList(), fresh, ::idOf))
    }

    @Test
    fun emptyFreshPageKeepsCache() {
        val cached = listOf(raw("m1"), raw("m2"))
        assertEquals(cached, mergeNewestPage(cached, emptyList(), ::idOf))
    }

    @Test
    fun overlapKeepsOlderCachedPrefix() {
        // 缓存里有 m1..m6，最新一页是 m5,m6,m7 ⇒ 保留 m1..m4，再用服务端的新 m5..m7 覆盖重叠段
        val cached = listOf(raw("m1"), raw("m2"), raw("m3"), raw("m4"), raw("m5"), raw("m6"))
        val fresh = listOf(raw("m5"), raw("m6"), raw("m7"))
        val merged = mergeNewestPage(cached, fresh, ::idOf)
        assertEquals(listOf("m1", "m2", "m3", "m4", "m5", "m6", "m7"), merged.map(::idOf))
        assertEquals("重叠段用新页的内容（新消息可能带更新后的文本）", fresh[0], merged[4])
    }

    @Test
    fun noOverlapFallsBackToFreshPage() {
        // 会话被压缩/分叉后缓存里根本没有新页的第一条 ⇒ 诚实丢掉过期前缀
        val cached = listOf(raw("old1"), raw("old2"))
        val fresh = listOf(raw("new1"), raw("new2"))
        assertEquals(fresh, mergeNewestPage(cached, fresh, ::idOf))
    }

    @Test
    fun missingEntryIdFallsBackToFreshPage() {
        val cached = listOf("""{"role":"user","text":"无 id"}""")
        val fresh = listOf("""{"role":"user","text":"也没有 id"}""")
        assertEquals(fresh, mergeNewestPage(cached, fresh, ::idOf))
    }

    // ---------- planOlderKeys ----------

    @Test
    fun olderKeysStayBelowExistingKeys() {
        val plan = planOlderKeys(3, 0L)
        // 已有消息 key 从 1 开始 ⇒ 更早一页必须全在 0 以下，且保持顺序
        assertTrue(plan.keys.all { it < 1L })
        assertEquals(listOf(-3L, -2L, -1L), plan.keys)
        assertEquals(-3L, plan.floor)
    }

    @Test
    fun secondOlderPageGoesBelowFirstPage() {
        val first = planOlderKeys(3, 0L)
        val second = planOlderKeys(4, first.floor)
        assertTrue("第二页 key 必须全部小于第一页最小值", (second.keys.maxOrNull() ?: 0L) < (first.keys.minOrNull() ?: 0L))
        assertEquals(listOf(-7L, -6L, -5L, -4L), second.keys)
    }

    @Test
    fun olderKeysAreContiguousAndUnique() {
        val plan = planOlderKeys(5, 0L)
        assertEquals(plan.keys.size, plan.keys.distinct().size)
        assertEquals(plan.keys.sorted(), plan.keys)
    }

    // ---------- cacheExpired ----------

    @Test
    fun cacheNeverExpiresWhenRetentionZero() {
        assertFalse(cacheExpired(lastUsedMs = 1L, nowMs = Long.MAX_VALUE / 4, retentionDays = 0))
        assertFalse(cacheExpired(lastUsedMs = 1L, nowMs = Long.MAX_VALUE / 4, retentionDays = -1))
    }

    @Test
    fun cacheExpiresAfterRetentionDays() {
        val now = 1_000L * CACHE_DAY_MS
        assertTrue("7 天没打开就该清", cacheExpired(now - 8 * CACHE_DAY_MS, now, 7))
        assertFalse("6 天没打开不该清", cacheExpired(now - 6 * CACHE_DAY_MS, now, 7))
    }

    @Test
    fun cacheWithNoTimestampIsExpired() {
        assertTrue(cacheExpired(lastUsedMs = 0L, nowMs = 1_000L, retentionDays = 7))
    }

    // ---------- cacheFileName ----------

    @Test
    fun cacheFileNameIsSafeAndUnique() {
        val odd = cacheFileName("transcript")
        assertTrue("文件名只允许安全字符", odd.all { it.isLetterOrDigit() || it in "._-" })
        assertNotEquals("同名 id 必须落到同一文件（可命中）", odd, cacheFileName("other"))
        assertEquals("同一个 id 每次都要算出同一个名字", odd, cacheFileName("transcript"))
        // 路径分隔符/隐藏文件前缀都不能穿越缓存目录
        val evil = cacheFileName("../../etc/passwd")
        assertFalse("不能出现路径分隔符", evil.contains('/') || evil.contains('\\'))
        assertFalse("不能以 . 开头（隐藏文件/.. 前缀）", evil.startsWith("."))
        assertTrue("必须是 .json", evil.endsWith(".json"))
    }

    @Test
    fun formatBytesIsHumanReadable() {
        assertEquals("512 B", formatBytes(512))
        assertEquals("2 KB", formatBytes(2048))
        assertEquals("1.5 MB", formatBytes((1.5 * 1024 * 1024).toLong()))
    }
}
