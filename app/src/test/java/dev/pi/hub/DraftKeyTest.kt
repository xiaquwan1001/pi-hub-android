package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r10 F7：输入草稿按会话/工作区隔离 + 落盘编码（纯函数，无 Android 依赖）。
 * user-todo-20261222 R6 D5/D6：草稿键再加**主机维度**（`s@<hostId>:<id>` / `n@<hostId>:<dir>`）——
 * 两台主机同路径 / 同名会话 id 不串；旧的无主机键在首个主机首次读取时改写过来（幂等）。
 */
class DraftKeyTest {

    @Test
    fun `有会话 id 时按键 id 隔离，同一项目不同会话互不影响`() {
        val a = draftKeyOf(null, "aaa", "/w/proj", "/w/proj")
        val b = draftKeyOf(null, "bbb", "/w/proj", "/w/proj")
        assertEquals("s:aaa", a)
        assertEquals("s:bbb", b)
        assertFalse(a == b)
    }

    @Test
    fun `新会话窗口按工作区分，切项目再切回来草稿还在`() {
        assertEquals("n:/w/a", draftKeyOf(null, null, "/w/a", "/w/fallback"))
        assertEquals("n:/w/a", draftKeyOf(null, "  ", "/w/a", "/w/fallback"))
        assertEquals("n:/w/b", draftKeyOf(null, null, "/w/b", "/w/fallback"))
    }

    @Test
    fun `没有 activeCwd 时回退到默认 cwd，都空则用占位键`() {
        assertEquals("n:/w/def", draftKeyOf(null, null, "", "/w/def"))
        assertEquals("n:-", draftKeyOf(null, null, " ", ""))
    }

    @Test
    fun `R6 草稿键带主机维度：两台主机同路径同会话 id 都不串`() {
        // 负控：去掉 hostId 前缀（改回旧口径）这两条必红。
        assertEquals("s@host-a:aaa", draftKeyOf("host-a", "aaa", "/w/proj", "/w/proj"))
        assertEquals("s@host-b:aaa", draftKeyOf("host-b", "aaa", "/w/proj", "/w/proj"))
        assertFalse(
            "两台主机同名会话 id 的草稿键必须不同",
            draftKeyOf("host-a", "aaa", "/w/proj", "/w/proj") == draftKeyOf("host-b", "aaa", "/w/proj", "/w/proj"),
        )
        // 新会话窗口：同一个路径在两台主机上是两个键（n: 前缀同样带 hostId）
        assertEquals("n@host-a:/home/x/proj", draftKeyOf("host-a", null, "/home/x/proj", ""))
        assertEquals("n@host-b:/home/x/proj", draftKeyOf("host-b", null, "/home/x/proj", ""))
        assertFalse(
            "同路径 `n:` 草稿在两台主机上必须分开",
            draftKeyOf("host-a", null, "/home/x/proj", "") == draftKeyOf("host-b", null, "/home/x/proj", ""),
        )
        // 空 hostId / null = legacy 形（无主机，首次连接页与旧键兼容）
        assertEquals("s:aaa", draftKeyOf(null, "aaa", "/w/proj", "/w/proj"))
        assertEquals("n:/home/x/proj", draftKeyOf("  ", null, "/home/x/proj", ""))
    }

    @Test
    fun `R6 旧草稿键迁移到首主机且幂等`() {
        val legacy = mapOf(
            "s:aaa" to "会话草稿",
            "n:/home/x/proj" to "新会话草稿",
        )
        val migrated = migrateDraftKeysForHost(legacy, "host-a")
        assertEquals(
            mapOf("s@host-a:aaa" to "会话草稿", "n@host-a:/home/x/proj" to "新会话草稿"),
            migrated,
        )
        // 幂等：再跑一遍不变（已经带 hostId 的键不再套前缀）
        assertEquals(migrated, migrateDraftKeysForHost(migrated, "host-a"))
        // 新键必须含 hostId：拿新键去另一台主机查不到同一份
        assertFalse(migrated.containsKey(draftKeyOf("host-b", "aaa", "/home/x/proj", "")))
        assertFalse(migrated.containsKey(draftKeyOf("host-b", null, "/home/x/proj", "")))
        // 没有 hostId 时不改写（无主机 = legacy 形）
        assertEquals(legacy, migrateDraftKeysForHost(legacy, null))
        assertEquals(legacy, migrateDraftKeysForHost(legacy, ""))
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

    @Test
    fun `R6 删激活主机后切主机不 flush 旧草稿，旧主机仍在名单时才 flush（REVIEW P1）`() {
        val a = HostProfile("host-a", "A", "http://a:6768", "/w/a")
        val b = HostProfile("host-b", "B", "http://b:6768", "/w/b")
        // 正常切 A→B：旧主机还在名单里 ⇒ 允许落盘回它自己的 scope
        assertTrue(shouldFlushDraftsOnHostSwitch("host-a", listOf(a, b)))
        // deleteHost 删掉激活主机 A 之后：名单里只有 B，旧激活 id 不在 ⇒ 不许写（否则覆盖 B）
        assertFalse(shouldFlushDraftsOnHostSwitch("host-a", listOf(b)))
        // 无主机（首次连接页）/空 id 也不写
        assertFalse(shouldFlushDraftsOnHostSwitch("", listOf(a, b)))
        assertFalse(shouldFlushDraftsOnHostSwitch("host-a", emptyList()))
    }

    @Test
    fun `R6 删主机过滤内存草稿与附件键：只丢 s@ 与 n@ 前缀，不误伤 host-a2（REVIEW P2）`() {
        val drafts = mapOf(
            "s@host-a:ses-1" to "A 的草稿",
            "n@host-a:/w/a" to "A 的新会话",
            "s@host-a2:ses-1" to "A2 的草稿",
            "s@host-b:ses-1" to "B 的草稿",
            "s:legacy" to "旧无主机键",
        )
        val kept = withoutHostDraftKeys(drafts, "host-a")
        assertEquals(
            mapOf(
                "s@host-a2:ses-1" to "A2 的草稿",
                "s@host-b:ses-1" to "B 的草稿",
                "s:legacy" to "旧无主机键",
            ),
            kept,
        )
        // 附件表（同键形，值类型任意）走同一个过滤
        val atts = mapOf(
            "s@host-a:ses-1" to listOf("img-a"),
            "n@host-a:/w/a" to listOf("doc-a"),
            "s@host-a2:ses-1" to listOf("img-a2"),
            "s@host-b:ses-1" to listOf("img-b"),
        )
        assertEquals(
            mapOf("s@host-a2:ses-1" to listOf("img-a2"), "s@host-b:ses-1" to listOf("img-b")),
            withoutHostDraftKeys(atts, "host-a"),
        )
        // 非法/空 hostId 不误删
        assertEquals(drafts, withoutHostDraftKeys(drafts, ""))
        assertEquals(drafts, withoutHostDraftKeys(drafts, "  "))
    }
}
