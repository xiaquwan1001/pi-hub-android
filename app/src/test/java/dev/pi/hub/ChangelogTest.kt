package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 本机 `CHANGELOG.md` 解析（PLAN update-settings-r1 §2.7 / P1-6）。
 * 夹具按仓根 `CHANGELOG.md` 的真实形状写：`## vX — 日期（versionCode N）` + `**标题**` + `- bullet`。
 */
class ChangelogTest {

    private val sample = """
        # 变更记录（pi-hub-android）

        > 一个 tag = 一个可安装版本。

        ## v0.14.0 — 2026-12-07（versionCode 17）

        **更新内容可见 / 服务端运维 / 地址推荐**
        - 关于页显示「本版更新内容（v0.14.0）」，来源是本机 `CHANGELOG.md`
        - 服务器运维卡：`重启` 前列出 live 会话，二次确认
        - 智能推荐连接地址：显示服务端监听状态

        ## v0.13.0 — 2026-12-07（versionCode 16）

        **会话列表翻页**
        - `Api.sessions` 返回 [SessionPage](https://example.com/x) 形状
    """.trimIndent()

    @Test
    fun parsesEveryVersionSectionInFileOrder() {
        val entries = parseChangelog(sample)
        assertEquals(2, entries.size)
        assertEquals(listOf("0.14.0", "0.13.0"), entries.map { it.version })
    }

    @Test
    fun parsesDateAndTitle() {
        val entry = notesForVersion(parseChangelog(sample), "0.14.0")!!
        assertEquals("2026-12-07", entry.date)
        assertEquals("更新内容可见 / 服务端运维 / 地址推荐", entry.title)
    }

    @Test
    fun itemsArePlainTextWithoutMarkdown() {
        val entry = notesForVersion(parseChangelog(sample), "0.14.0")!!
        assertEquals(3, entry.items.size)
        assertTrue(entry.items.first().endsWith("来源是本机 CHANGELOG.md"))
        assertTrue(entry.items.none { it.contains('`') || it.contains('*') })
    }

    @Test
    fun markdownLinksKeepTheirText() {
        val entry = notesForVersion(parseChangelog(sample), "0.13.0")!!
        assertEquals(listOf("Api.sessions 返回 SessionPage 形状"), entry.items)
    }

    @Test
    fun notesForVersionToleratesVPrefixAndPadding() {
        val entries = parseChangelog(sample)
        assertEquals("0.14.0", notesForVersion(entries, "v0.14.0")?.version)
        assertEquals("0.14.0", notesForVersion(entries, " 0.14.0 ")?.version)
        assertNull(notesForVersion(entries, "9.9.9"))
        assertNull(notesForVersion(entries, ""))
    }

    @Test
    fun preambleAndPreambleQuoteAreNotAVersionSection() {
        val entries = parseChangelog(sample)
        assertTrue(entries.none { it.version.isEmpty() })
        assertTrue(entries.all { it.date != null })
    }

    @Test
    fun capsItemsAndItemLength() {
        val bullets = (1..20).joinToString("\n") { "- " + "x".repeat(400) + it }
        val entries = parseChangelog("## v1.0.0 — 2026-01-01\n\n" + bullets)
        val entry = entries.single()
        assertEquals(12, entry.items.size)
        assertEquals(300, entry.items.first().length)
    }

    @Test
    fun emptyTextParsesToEmptyList() {
        assertTrue(parseChangelog("").isEmpty())
        assertTrue(parseChangelog("# 只有一级标题\n没版本段").isEmpty())
    }

    @Test
    fun sectionWithoutTitleOrBulletsStillParses() {
        val entries = parseChangelog("## v0.9.0 — 2025-12-01\n")
        assertEquals("0.9.0", entries.single().version)
        assertNull(entries.single().title)
        assertTrue(entries.single().items.isEmpty())
    }

    @Test
    fun normalizeVersionStripsPrefixOnly() {
        assertEquals("0.14.0", normalizeVersion("v0.14.0"))
        assertEquals("0.14.0", normalizeVersion("0.14.0"))
        assertEquals("", normalizeVersion("v"))
    }

    @Test
    fun continuationLinesJoinThePreviousBullet() {
        // 仓根 CHANGELOG 的长条目会折两行（缩进续行）：不能变成「半句话 + 末尾逗号」
        val text = """
            ## v0.14.0 — 2026-12-07（versionCode 17）

            **标题**
            - 第一条前半句，
              后半句接着写完
            - 第二条
        """.trimIndent()
        val entry = parseChangelog(text).single()
        assertEquals(2, entry.items.size)
        assertEquals("第一条前半句， 后半句接着写完", entry.items.first())
    }

    @Test
    fun boldSubHeadingsAreNotGluedToThePreviousBullet() {
        // 段内 `**分组标题**` 顶格出现：不能拼进上一条 bullet（真机截图里就是被拼成了半句话）
        val text = """
            ## v0.14.0 — 2026-12-07（versionCode 17）

            **总标题**
            - 第一条
            **服务器运维**
            - 第二条
        """.trimIndent()
        val entry = parseChangelog(text).single()
        assertEquals("总标题", entry.title)
        assertEquals(listOf("第一条", "第二条"), entry.items)
    }
}
