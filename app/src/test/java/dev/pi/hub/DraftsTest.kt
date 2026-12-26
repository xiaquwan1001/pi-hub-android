package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-32（R-5）：草稿条数上限 40 与转义编解码。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/drafts.json`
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

    /* ---------- client-audit 20261224 / 05-draft-semantics P0：内容编辑草稿纯函数 ---------- */

    @Test
    fun `draftRecordKey 合法与非法判定（含 kind 与 targetRef 限制）`() {
        assertEquals("s@h1:c0ffee|message-edit|e-9f2a", draftRecordKey("s@h1:c0ffee", "message-edit", "e-9f2a"))
        assertEquals("n@h1:/home/x/proj|rewind-edit|e-1", draftRecordKey("n@h1:/home/x/proj", "rewind-edit", "e-1"))
        assertEquals(
            DraftRecordKey("n@h1:/home/x/proj", "rewind-edit", "e-1"),
            parseDraftRecordKey("n@h1:/home/x/proj|rewind-edit|e-1"),
        )
        assertEquals(null, draftRecordKey("s@h1:c0ffee", "message-edit", "e|bad"))
        assertEquals(null, draftRecordKey("s@h1:c0ffee", "message-edit", ""))
        assertEquals(null, draftRecordKey("s@h1:c0ffee", "message-edit", "e\tbad"))
        assertEquals(null, draftRecordKey("s@h1:c0ffee", "bogus", "e1"))
        assertEquals(null, draftRecordKey("", "message-edit", "e1"))
        assertEquals(null, parseDraftRecordKey("no-pipes"))
    }

    @Test
    fun `draftSourceHash 与 web 同值（空串 换行 中文）`() {
        assertEquals("811c9dc5", draftSourceHash(""))
        assertEquals("28e4c710", draftSourceHash("a\nb"))
        assertEquals("c488f045", draftSourceHash("中文"))
        assertEquals("dfbd3098", draftSourceHash("第一问"))
    }

    @Test
    fun `payload 往返保留换行制表反斜杠中文与文档附件且空附件省略`() {
        val record = DraftEditRecord(
            kind = "message-edit",
            sessionId = "c0ffee",
            targetId = "e-9f2a",
            text = "改成这样…\n第二行\t带 \\ 反斜杠",
            attachments = listOf(DraftEditAttachment("a.md", "/v1/files/A.md")),
            sourceHash = "3f2a91c4",
            onPathAtSave = true,
            savedAt = 1766540000000L,
            seq = 7L,
        )
        val encoded = encodeDraftEditRecord(record)
        assertEquals(record, parseDraftEditRecord(encoded))
        // 复用 encodeDrafts/decodeDrafts 行式转义承载 JSON payload（B-32/X45 零改动）
        val table = encodeDraftEdits(mapOf("s@h1:c0ffee|message-edit|e-9f2a" to encoded))
        val back = decodeDraftEdits(table)["s@h1:c0ffee|message-edit|e-9f2a"]
        assertEquals(record, parseDraftEditRecord(back))
        // 空附件不写字段
        val noAtt = record.copy(attachments = emptyList())
        assertFalse(encodeDraftEditRecord(noAtt).contains("attachments"))
        assertEquals(noAtt, parseDraftEditRecord(encodeDraftEditRecord(noAtt)))
        // 坏文本 / 坏 JSON ⇒ null
        assertEquals(null, parseDraftEditRecord("not-json"))
        assertEquals(null, normalizeDraftEditRecord(record.copy(text = "   ")))
    }

    @Test
    fun `draftStatus 四态与 TTL expiry`() {
        val rec = DraftEditRecord(
            kind = "message-edit",
            sessionId = "s1",
            targetId = "e1",
            text = "draft",
            sourceHash = draftSourceHash("第一问"),
            savedAt = 1000L,
            seq = 1L,
        )
        assertEquals("fresh", draftStatus(rec, DraftEditSource(true, "第一问", true), 2000L).status)
        assertEquals("stale-source", draftStatus(rec, DraftEditSource(true, "改过", true), 2000L).status)
        val off = draftStatus(rec, DraftEditSource(true, "第一问", false), 2000L)
        assertEquals("off-path", off.status); assertFalse(off.reopen)
        val orphan = draftStatus(rec, null, 2000L)
        assertEquals("orphan", orphan.status); assertTrue(orphan.keepText)
        assertEquals(
            "expired",
            draftStatus(rec, null, 1000L + DRAFT_EDIT_ORPHAN_TTL_MS + 1).status,
        )
        assertEquals(
            "expired",
            draftStatus(rec, DraftEditSource(true, "第一问", true), 1000L + DRAFT_EDIT_TTL_MS + 1).status,
        )
        assertEquals("missing", draftStatus(null, null, 2000L).status)
    }

    @Test
    fun `draftEdits 独立 20 条配额与清理计划`() {
        val keys = (0..20).map { "k$it" }
        val cap = capDraftEditKeys(keys)
        assertEquals((1..20).map { "k$it" }, cap.kept)
        assertEquals(listOf("k0"), cap.dropped)
        val big = LinkedHashMap<String, String>()
        repeat(25) { i -> big["k$i"] = "payload $i" }
        val decoded = decodeDraftEdits(encodeDraftEdits(big))
        assertEquals(20, decoded.size)
        assertFalse(decoded.containsKey("k0"))
        assertTrue(decoded.containsKey("k24"))
        val plan = draftRetentionPlan(
            records = listOf(
                DraftRetentionRow("d", "s-del", 100L, "fresh"),
                DraftRetentionRow("o", "s1", 100L, "orphan"),
                DraftRetentionRow("a", "s1", 900L, "fresh"),
                DraftRetentionRow("b", "s1", 800L, "fresh"),
            ),
            now = 100L + DRAFT_EDIT_ORPHAN_TTL_MS + 1,
            max = 1,
            deletedSessions = listOf("s-del"),
        )
        assertEquals(listOf("a"), plan.kept)
        assertEquals(listOf("d", "o", "b"), plan.dropped)
    }
}
