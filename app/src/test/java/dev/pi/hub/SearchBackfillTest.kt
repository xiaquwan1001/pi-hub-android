package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * android-search-backfill-r1：抽屉搜索三字段命中判据 + 有界补拉纯函数（对齐 web `drawer.js`）。
 */
class SearchBackfillTest {

    private fun row(
        id: String,
        updatedAt: String = "2026-12-13T00:00:00.000Z",
        name: String? = null,
        preview: String? = null,
        cwd: String? = null,
    ) = SessionItem(
        id = id,
        name = name,
        preview = preview,
        cwd = cwd,
        model = null,
        updatedAt = updatedAt,
        createdAt = null,
        live = false,
        status = null,
    )

    private fun isoAt(rank: Int): String = "2026-12-13T00:00:00.000Z".let { "2026-12-12T%02d:%02d:00.000Z".format(23 - rank / 60, 59 - rank % 60) }

    private fun page(fromRank: Int, count: Int, hitRank: Int? = null): List<SessionItem> =
        (0 until count).map { i ->
            val rank = fromRank + i
            row(
                id = "row-$rank",
                updatedAt = isoAt(rank),
                name = if (rank == hitRank) "netease 那一条" else "会话 $rank",
                preview = "",
                cwd = "/w/other",
            )
        }

    @Test
    fun `补拉常量对齐 web（250ms 去抖、100 条一页、5 页、400 行、连续 2 页零新增）`() {
        assertEquals(250L, SEARCH_BACKFILL_DEBOUNCE_MS)
        assertEquals(100, SEARCH_BACKFILL_PAGE_SIZE)
        assertEquals(5, SEARCH_BACKFILL_MAX_PAGES)
        assertEquals(400, SEARCH_BACKFILL_MAX_ROWS)
        assertEquals(2, SEARCH_BACKFILL_ZERO_STREAK_STOP)
    }

    @Test
    fun `searchRowMatches 三字段大小写不敏感子串（名称、首条用户消息摘要、工作区路径）`() {
        assertTrue(searchRowMatches("Netease 同步", "", "/w/a", "  nEtEaSe "))
        assertTrue(searchRowMatches("别的", "修 netease 的抽屉", "/w/a", "netease"))
        assertTrue(searchRowMatches("别的", "别的", "/home/u/work/netease-music", "netease"))
        assertFalse(searchRowMatches("别的会话", "别的预览", "/w/a", "netease"))
        assertFalse(searchRowMatches("netease", "", "/w/a", "   "))
        assertFalse(searchRowMatches(null, null, null, "x"))
    }

    @Test
    fun `searchRowMatches 剥掉摘要尾部附件尾注（hub 元数据路径不算命中）`() {
        // 2026-12-24 Bug 1：搜 pi-hub 不能命中只是带了 ~/.cache/pi-hub/uploads 附件的无关会话
        assertFalse(searchRowMatches(null, "这个按钮是什么\n\n[附件] /home/u/.cache/pi-hub/uploads/x.png", "/w/bettbox", "pi-hub"))
        assertTrue(searchRowMatches(null, "这个按钮是什么\n\n[附件] /home/u/.cache/pi-hub/uploads/x.png", "/w/bettbox", "按钮"))
        assertFalse(searchRowMatches(null, "看下这个\n📎 /home/u/.cache/pi-hub/uploads/y.png", "/w/a", "pi-hub"))
        // 正文中间的 [附件] 不被误剥（仍按原文匹配）
        assertTrue(searchRowMatches(null, "讨论 [附件] 这个标记的写法", "/w/a", "[附件]"))
        assertEquals("看下这个", searchablePreview("看下这个\n\n[附件] /x.png"))
        assertEquals("讨论 [附件] 的写法", searchablePreview("讨论 [附件] 的写法"))
    }

    @Test
    fun `searchRowMatches 排除已移动或已删除工作区的旧会话（cwdExists=false）`() {
        // 2026-12-24 Bug 1：旧工作区（目录已不存在）的会话不当作搜索命中；旧服务端缺字段 = 默认 true
        assertFalse(searchRowMatches("pi-hub", "pi-hub", "/old/pi-hub", "pi-hub", false))
        assertTrue(searchRowMatches("pi-hub", "pi-hub", "/old/pi-hub", "pi-hub", true))
        assertTrue(searchRowMatches("pi-hub", "pi-hub", "/old/pi-hub", "pi-hub"))
    }

    @Test
    fun `初始进度：页行命中零新增全 0、未停、可带起链游标`() {
        val fresh = initialSearchBackfill("netease")
        assertEquals(0, fresh.pages)
        assertEquals(0, fresh.rows)
        assertEquals(0, fresh.hits)
        assertEquals(0, fresh.zeroStreak)
        assertNull(fresh.cursor)
        assertFalse(fresh.stopped)
        assertEquals("", fresh.reason)
        assertEquals("2026-12-13T00:00:00.000Z", initialSearchBackfill("netease", "2026-12-13T00:00:00.000Z").cursor)
    }

    @Test
    fun `该不该继续补拉：停止原因按优先级返回`() {
        val fresh = initialSearchBackfill("netease")
        assertEquals(SearchBackfillVerdict(true, "backfill"), nextSearchBackfill(fresh))
        assertEquals("empty-query", nextSearchBackfill(initialSearchBackfill("   ")).reason)
        val stopped = nextSearchBackfill(fresh.copy(stopped = true, reason = "row-cap"))
        assertFalse(stopped.proceed)
        assertEquals("row-cap", stopped.reason)
        assertEquals("no-new-hits", nextSearchBackfill(fresh.copy(zeroStreak = 2)).reason)
        assertEquals("page-cap", nextSearchBackfill(fresh.copy(pages = 5)).reason)
        assertEquals("row-cap", nextSearchBackfill(fresh.copy(rows = 400)).reason)
        assertEquals("no-new-hits", nextSearchBackfill(fresh.copy(zeroStreak = 2, pages = 5, rows = 400)).reason)
    }

    @Test
    fun `记录一页：累加页行命中、新增命中重置零新增、游标取本页最后一行`() {
        val fresh = initialSearchBackfill("netease")
        val p1 = page(41, 100, hitRank = 71)
        val r = recordSearchBackfillPage(fresh, p1, emptyList())
        assertEquals(1, r.progress.pages)
        assertEquals(100, r.progress.rows)
        assertEquals(1, r.hits)
        assertEquals(1, r.progress.hits)
        assertEquals(1, r.added)
        assertEquals(0, r.progress.zeroStreak)
        assertFalse(r.progress.stopped)
        assertEquals(isoAt(140), r.progress.cursor)

        val known = p1.map { it.id }
        val dup = recordSearchBackfillPage(fresh, p1, known)
        assertEquals(1, dup.hits)
        assertEquals(0, dup.added)
        assertEquals(1, dup.progress.zeroStreak)
    }

    @Test
    fun `空页 ⇒ exhausted；补拉有界（5 页、400 行、连续两页零新增）`() {
        val fresh = initialSearchBackfill("netease")
        val empty = recordSearchBackfillPage(fresh, emptyList(), emptyList())
        assertTrue(empty.progress.stopped)
        assertEquals("exhausted", empty.progress.reason)
        assertFalse(nextSearchBackfill(empty.progress).proceed)

        // 恒定有新增命中 + 整页 100 行 ⇒ 400 条上限先到（4 页停，reason=row-cap）
        var progress = fresh
        var requests = 0
        val loaded = ArrayList<String>()
        while (nextSearchBackfill(progress).proceed && requests < 50) {
            requests++
            val p = page(requests * 100, 100, hitRank = requests * 100)
            progress = recordSearchBackfillPage(progress, p, loaded).progress
            loaded += p.map { it.id }
        }
        assertEquals(4, requests)
        assertEquals(400, progress.rows)
        assertEquals("row-cap", progress.reason)

        // 短页（10 行）+ 每页都有新增命中 ⇒ 5 页上限先到（reason=page-cap）
        var short = fresh
        var shortRequests = 0
        val shortLoaded = ArrayList<String>()
        while (nextSearchBackfill(short).proceed && shortRequests < 50) {
            shortRequests++
            val p = page(shortRequests * 10, 10, hitRank = shortRequests * 10)
            short = recordSearchBackfillPage(short, p, shortLoaded).progress
            shortLoaded += p.map { it.id }
        }
        assertEquals(5, shortRequests)
        assertEquals("page-cap", short.reason)

        // 连续两页零新增即停（no-new-hits）
        var p2 = fresh
        for (i in 1..2) {
            p2 = recordSearchBackfillPage(p2, page(i * 100, 100), emptyList()).progress
        }
        assertTrue(p2.stopped)
        assertEquals("no-new-hits", p2.reason)
    }

    private fun repoFile(rel: String): java.io.File {
        var dir: java.io.File? = java.io.File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (candidate in listOf(rel, rel.removePrefix("app/"))) {
                val f = java.io.File(d, candidate)
                if (f.isFile) return f
            }
            dir = d.parentFile
        }
        error("找不到 $rel（工作目录=${java.io.File("").absolutePath}）")
    }

    @Test
    fun `源码锚点：ViewModel 补拉走 sessions(before=游标, hideEmpty) 且 Ui 过滤用 searchRowMatches`() {
        val vm = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()
        val run = vm.substringAfter("private suspend fun runSearchBackfill(").substringBefore("\n    /** 会话侧窗")
        assertTrue(run.contains("nextSearchBackfill(searchBackfillProgress)"))
        assertTrue(run.contains("ensureApi().sessions("))
        assertTrue(run.contains("limit = SEARCH_BACKFILL_PAGE_SIZE"))
        assertTrue(run.contains("before = searchBackfillProgress.cursor"))
        assertTrue(run.contains("hideEmpty = true"))
        assertTrue(run.contains("recordSearchBackfillPage(searchBackfillProgress, page.items, knownIds)"))
        assertTrue(run.contains("mergeSessionPage(page.items, st.sessions)"))
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        val filter = ui.substringAfter("private fun buildWorkspaceGroups(").substringBefore("private fun UsageDialog(")
        assertTrue(filter.contains("searchRowMatches(s.name, s.preview, s.cwd, q)"))
    }
}
