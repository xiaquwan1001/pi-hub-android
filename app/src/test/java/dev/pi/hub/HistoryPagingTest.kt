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

    // ---------- history-reach-r1 A1 复核 P1：全量页落地后的 sessionRaw ----------

    /** 400 条升序历史（e0..e399）与「已载入尾部 76 条」的夹具（复核实测的断点）。 */
    private fun fullHistory(n: Int = 400) = List(n) { raw("e$it") }

    @Test
    fun sessionRawAfterAroundFullLoadKeepsPageOrder() {
        // 重现复核现场：先逐页翻到尾部 76 条（e324..e399），再点「↑ 最早」拉全量（e0..e399）。
        val full = fullHistory()
        val existing = full.takeLast(76)
        val after = sessionRawAfterAround(existing, full, fullLoad = true, placeOlder = false)
        // 全量页直接取页面本身：400 条都在、首条是 e0（顺序 = 时间升序）。
        assertEquals(full, after)
        assertEquals(400, after.size)
        assertEquals(idOf(raw("e0")), idOf(after.first()))
        assertEquals(idOf(raw("e399")), idOf(after.last()))
        // 旧口径（mergeRawAround 走 placeOlder=false）= `existing + fresh` ⇒ 顺序变成
        // [e324..e399, e0..e323]（断点在 index 76）。这一行就是本测试守的回归。
        val buggy = mergeRawAround(existing, full, placeOlder = false, idOf = ::idOf)
        assertEquals(400, buggy.size)
        assertEquals(idOf(raw("e324")), idOf(buggy.first()))
        assertNotEquals(after, buggy)
    }

    @Test
    fun sessionRawAfterAroundFullLoadWinsOverPlaceOlder() {
        // 全量页与 placeOlder 无关：即使调用方按「(空已载入区) 整段前置」传 true，也必须是 page 本身。
        val full = fullHistory(10)
        assertEquals(full, sessionRawAfterAround(emptyList(), full, fullLoad = true, placeOlder = true))
        assertEquals(full, sessionRawAfterAround(emptyList(), full, fullLoad = true, placeOlder = false))
    }

    @Test
    fun sessionRawAfterAroundPagedKeepsMergeSemantics() {
        // 分页一页（fullLoad=false）：仍是 mergeRawAround 的去重 + 前置/后置语义，不是整段替换。
        val existing = listOf(raw("e8"), raw("e9"))
        val page = listOf(raw("e8"), raw("e9"), raw("e10"))
        // 跳到比已载入区新的位置 ⇒ 后置：existing + 新条目
        assertEquals(
            listOf(raw("e8"), raw("e9"), raw("e10")),
            sessionRawAfterAround(existing, page, fullLoad = false, placeOlder = false, idOf = ::idOf),
        )
        // 整段更旧 ⇒ 前置：新条目 + existing，已有顺序不动
        val older = listOf(raw("e6"), raw("e7"))
        assertEquals(
            listOf(raw("e6"), raw("e7"), raw("e8"), raw("e9")),
            sessionRawAfterAround(existing, older, fullLoad = false, placeOlder = true, idOf = ::idOf),
        )
        // 整页重复 ⇒ 保持原样（不重复插入）
        assertEquals(existing, sessionRawAfterAround(existing, existing, fullLoad = false, placeOlder = false, idOf = ::idOf))
    }

    // ---------- history-reach-r1 A1 复核 P2c：超门负缓存 ----------

    @Test
    fun oldestRequestIsSkippedWhenNegativeCached() {
        // 没有记录：真要拉（load=true，不出说明条）
        assertEquals(OldestRequest(load = true, note = null), planOldestRequest(null))
        // 命中负缓存：不发请求，说明条与第一次一字不差
        val note = oldestGateNote(total = FULL_MAX_ENTRIES + 1, bytes = 5L * 1024 * 1024)
        val decision = planOldestRequest(note)
        assertFalse(decision.load)
        assertEquals(note, decision.note)
        assertEquals(note, planOldestRequest(note).note)
        // 文案带条数与字节数（用户能看出是哪个门）：1201 条 / 5.0 MB
        assertTrue(note.contains("1201"))
        assertTrue(note.contains("5.0 MB"))
    }

    // ---------- history-reach-r1 A1：全量缓存的字节/条数门与 LRU ----------

    @Test
    fun cacheWritableAcceptsInsideBothCaps() {
        assertTrue(cacheWritable(bytes = 0L, entries = 0))
        assertTrue(cacheWritable(bytes = FULL_CACHE_MAX_BYTES, entries = FULL_MAX_ENTRIES))
        assertTrue(cacheWritable(bytes = 1L * 1024 * 1024, entries = 400))
    }

    @Test
    fun cacheWritableRejectsOverByteOrEntryCap() {
        // 边界：±1 就要拒（门是「<=」）
        assertTrue(cacheWritable(bytes = FULL_CACHE_MAX_BYTES, entries = 1))
        assertFalse(cacheWritable(bytes = FULL_CACHE_MAX_BYTES + 1, entries = 1))
        assertTrue(cacheWritable(bytes = 1L, entries = FULL_MAX_ENTRIES))
        assertFalse(cacheWritable(bytes = 1L, entries = FULL_MAX_ENTRIES + 1))
        // 调用方算错（负数）宁可不可写
        assertFalse(cacheWritable(bytes = -1L, entries = 10))
        assertFalse(cacheWritable(bytes = 10L, entries = -1))
    }

    @Test
    fun fullHistoryGateMatchesTheDocumentedCaps() {
        // 4 MiB / 1200 条（DRAFT §3.3 的读数口径）——两个常量就是门的唯一真源
        assertEquals(4L * 1024 * 1024, FULL_CACHE_MAX_BYTES)
        assertEquals(1200, FULL_MAX_ENTRIES)
    }

    @Test
    fun rawPayloadBytesCountsUtf8PlusSeparators() {
        assertEquals(0L, rawPayloadBytes(emptyList()))
        // 空数组只有方括号：n 条元素 + (n-1) 逗号 + 2 括号
        val two = listOf("{\"a\":1}", "{\"b\":2}")
        val expected = two.sumOf { it.toByteArray(Charsets.UTF_8).size.toLong() } + two.size + 1
        assertEquals(expected, rawPayloadBytes(two))
        // 中文按 UTF-8 字节（而不是字符数）算
        assertTrue(rawPayloadBytes(listOf("早")) > rawPayloadBytes(listOf("a")))
    }

    @Test
    fun lruEvictsOldestFirstAndKeepsTheFreshOne() {
        val mib = 1024L * 1024
        val files = listOf(
            CacheFileStat("oldest.json", 2 * mib, lastUsedMs = 1L),
            CacheFileStat("middle.json", 2 * mib, lastUsedMs = 2L),
            CacheFileStat("fresh.json", 2 * mib, lastUsedMs = 3L),
        )
        // 预算 5 MiB：总量 6 MiB ⇒ 删最久的那份就回到 4 MiB
        assertEquals(listOf("oldest.json"), planLruEvictions(files, maxBytes = 5 * mib))
        // 刚好等于预算：不删
        assertEquals(emptyList<String>(), planLruEvictions(files, maxBytes = 6 * mib))
        // 刚写完的那份永远不删（即使它最旧）：宁先删其他份也要保住 keep
        assertEquals(
            listOf("middle.json"),
            planLruEvictions(files, maxBytes = 4 * mib, keep = "oldest.json"),
        )
    }

    @Test
    fun lruEmptyWhenUnderBudget() {
        val files = listOf(CacheFileStat("a.json", 100L, 1L))
        assertEquals(emptyList<String>(), planLruEvictions(files, maxBytes = CACHE_LRU_MAX_BYTES))
        assertEquals(emptyList<String>(), planLruEvictions(emptyList(), maxBytes = 0L))
    }

    @Test
    fun lruReclaimsPagedWritesToo() {
        // P2b：逐页写单份只有几百 KB（远不到 4 MiB 的全量门），但一份份累起来照样能把 32 MiB
        // 预算超出去 —— 所以 saveCache 每次写完都 prune，这个断言钉住「分页写也能被收回」。
        val pagedBytes = 400L * 1024 // 一份分页缓存（≈ 首屏 + 几次「加载更早」）
        val files = List(90) { i -> CacheFileStat("s$i.json", pagedBytes, lastUsedMs = i.toLong()) }
        val total = 90L * pagedBytes
        assertTrue("夹具必须超预算：$total", total > CACHE_LRU_MAX_BYTES)
        val evict = planLruEvictions(files, keep = "s89.json")
        // 从最久没打开的删起，删到回预算内即停（不删 keep）
        assertTrue(evict.isNotEmpty())
        assertTrue(evict.none { it == "s89.json" })
        val left = total - evict.size * pagedBytes
        assertTrue("删完必须回到预算内：$left", left <= CACHE_LRU_MAX_BYTES)
        // 不过删：再多留一份就又会超（minimal eviction）
        assertTrue(
            "只删到刚好入预算：$left + $pagedBytes",
            left + pagedBytes > CACHE_LRU_MAX_BYTES,
        )
        // 按 lastUsedMs 升序删：evict 是 s0、s1… 这样的前缀
        assertEquals(List(evict.size) { "s$it.json" }, evict)
    }
}
