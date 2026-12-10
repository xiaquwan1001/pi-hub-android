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
    fun olderKeysLiveAboveTheFirstPageRange() {
        // 首屏消息 key 是 1..n；更早一页必须另起一段正数区间（mobile-r16：
        // 从 1 往 0 数会让过程组 key = -消息key 撞上首屏的正数 key，LazyColumn 直接闪退）
        val plan = planOlderKeys(3, OLDER_KEY_BASE)
        assertTrue("更早一页的 key 必须是正数", plan.keys.all { it > 0L })
        assertTrue("更早一页的 key 必须远大于首屏 1..n", plan.keys.min() > 1_000_000L)
        assertTrue("更早一页的 key 必须小于起点（只降不升）", plan.keys.max() < OLDER_KEY_BASE)
        assertEquals(listOf(OLDER_KEY_BASE - 3, OLDER_KEY_BASE - 2, OLDER_KEY_BASE - 1), plan.keys)
        assertEquals(OLDER_KEY_BASE - 3, plan.floor)
    }

    @Test
    fun secondOlderPageGoesBelowFirstPage() {
        val first = planOlderKeys(3, OLDER_KEY_BASE)
        val second = planOlderKeys(4, first.floor)
        assertTrue("第二页 key 必须全部小于第一页最小值", (second.keys.maxOrNull() ?: 0L) < (first.keys.minOrNull() ?: 0L))
        assertEquals(
            listOf(OLDER_KEY_BASE - 7, OLDER_KEY_BASE - 6, OLDER_KEY_BASE - 5, OLDER_KEY_BASE - 4),
            second.keys,
        )
    }

    @Test
    fun olderKeysAreContiguousAndUnique() {
        val plan = planOlderKeys(5)
        assertEquals(plan.keys.size, plan.keys.distinct().size)
        assertEquals(plan.keys.sorted(), plan.keys)
    }

    /**
     * mobile-r16 闪退回归：首屏 13 条（末尾是正文非空的 assistant）+ 更早一页 13 条（首条是工具输出）。
     * 更早页按 `[floor-size, floor)` 重排 key 后，展示层的过程组 key（`-首条消息 key`）不许撞上
     * 首屏任何一条的正数消息 key。
     */
    @Test
    fun prependingOlderPageKeepsDisplayKeysUnique() {
        val first = (1..13).map { k ->
            ChatMessage(
                key = k.toLong(),
                role = if (k == 1) "user" else if (k == 13) "assistant" else if (k % 2 == 0) "tool" else "toolResult",
                text = "m$k",
            )
        }
        val olderRaw = (1..13).map { i -> ChatMessage(i.toLong(), if (i == 1) "tool" else "toolResult", "old$i") }
        val plan = planOlderKeys(olderRaw.size)
        val older = olderRaw.mapIndexed { i, m -> m.copy(key = plan.keys[i]) }
        val items = buildDisplayItems(older + first, streaming = false)
        val keys = items.map { it.key }
        assertEquals("展示项 key 必须两两不同（否则 LazyColumn 抛 Key was already used）", keys.size, keys.distinct().size)
        // 命名空间：单条 = 正数消息 key，过程组 = 负数（`-首条消息 key`），两个区间永远不交
        val singleKeys = items.filterIsInstance<DisplayItem.Single>().map { it.key }
        val groupKeys = items.filterIsInstance<DisplayItem.Process>().map { it.key }
        assertTrue("消息 key 必须是正数", singleKeys.all { it > 0L })
        assertTrue("过程组 key 必须是负数", groupKeys.all { it < 0L })
        assertTrue("过程组 key 不能落进消息 key 里", groupKeys.none { it in singleKeys })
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
