package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ui-r16 R6：附件按草稿键隔离（`Attachments.kt` 的 [attachmentsFor] / [withAttachments] /
 * [dropAttachmentsKey]，键来自 `Drafts.kt` 的 [draftKeyOf]）。
 *
 * 表操作用 `List<String>` 而不是 `List<PendingAttachment>`：后者持有 Android `Uri`，JVM 单测造不出来。
 * 隔离/清理/配额语义与元素类型无关，所以这三条判据能在这里测到。
 */
class AttachmentsBySessionTest {

    private val keyA = draftKeyOf("host-a", "aaa", "/w/proj", "/w/proj")
    private val keyB = draftKeyOf("host-a", "bbb", "/w/proj", "/w/proj")

    private fun image(name: String = "a.jpg") = AttachmentCandidate(isImage = true, size = 1024, name = name)
    private fun file(name: String = "a.pdf") = AttachmentCandidate(isImage = false, size = 1024, name = name)

    @Test
    fun `A 的附件不出现在 B 的键上`() {
        val map = withAttachments(withAttachments(emptyMap(), keyA, listOf("a1", "a2")), keyB, listOf("b1"))
        assertEquals(listOf("a1", "a2"), attachmentsFor(map, keyA))
        assertEquals(listOf("b1"), attachmentsFor(map, keyB))
        assertEquals(emptyList<String>(), attachmentsFor(map, "s:没有这个会话"))
    }

    @Test
    fun `切走再切回同一个键，附件还在（互不覆盖）`() {
        var map = withAttachments(emptyMap(), keyA, listOf("a1"))
        // 切到 B 加一个、删掉 B 那个，再切回 A：A 那份必须原样
        map = withAttachments(map, keyB, listOf("b1"))
        map = withAttachments(map, keyB, attachmentsFor(map, keyB).filterNot { it == "b1" })
        assertEquals(listOf("a1"), attachmentsFor(map, keyA))
    }

    @Test
    fun `删会话只清该会话那一条，别人不受影响`() {
        val map = withAttachments(withAttachments(emptyMap(), keyA, listOf("a1")), keyB, listOf("b1"))
        val after = dropAttachmentsKey(map, keyA)
        assertEquals(emptyList<String>(), attachmentsFor(after, keyA))
        assertEquals(listOf("b1"), attachmentsFor(after, keyB))
        // 删会话用的键与写会话用的键同源（`s:<id>`）
        assertEquals(keyA, draftKeyOf("host-a", "aaa", "", ""))
    }

    @Test
    fun `写空列表等于删键，不留空条目`() {
        val filled = withAttachments(emptyMap(), keyA, listOf("a1"))
        val emptied = withAttachments(filled, keyA, emptyList())
        assertFalse(emptied.containsKey(keyA))
        assertTrue(emptied.isEmpty())
        // 入参不被改（`_state` 里的表按不可变处理）
        assertEquals(listOf("a1"), attachmentsFor(filled, keyA))
    }

    @Test
    fun `新会话窗口按工作区键共享附件，换工作区不串`() {
        // currentId == null：键跟着工作区走，与 activeCwd 是不是刚从 fallback 补上都无关
        val w1 = draftKeyOf("host-a", null, "/w/a", "/w/def")
        assertEquals(w1, draftKeyOf("host-a", null, "/w/a", "/w/other"))
        val w2 = draftKeyOf("host-a", null, "/w/b", "/w/def")
        val map = withAttachments(emptyMap(), w1, listOf("x"))
        assertEquals(listOf("x"), attachmentsFor(map, w1))
        assertEquals(emptyList<String>(), attachmentsFor(map, w2))
        // 有了会话 id 就不再共享：同一个项目的两个会话各存一份
        val s1 = draftKeyOf("host-a", "s1", "/w/a", "/w/def")
        val s2 = draftKeyOf("host-a", "s2", "/w/a", "/w/def")
        assertEquals(emptyList<String>(), attachmentsFor(map, s1))
        assertFalse(s1 == s2)
    }

    @Test
    fun `配额按各自会话算：A 满了不挤占 B`() {
        val map = withAttachments(emptyMap(), keyA, listOf("1", "2", "3", "4", "5"))
        val a = planAttachmentAdds(
            existingImageCount = attachmentsFor(map, keyA).count { it in listOf("1", "2") },
            existingTotalCount = attachmentsFor(map, keyA).size,
            candidates = listOf(file("x.pdf")),
        )
        assertTrue(a.accepted.isEmpty())
        assertEquals("attach.reject.totalLimit", a.error)

        val b = planAttachmentAdds(
            existingImageCount = attachmentsFor(map, keyB).size,
            existingTotalCount = attachmentsFor(map, keyB).size,
            candidates = listOf(file("y.pdf")),
        )
        assertEquals(listOf(0), b.accepted)
        assertNull(b.error)
    }

    @Test
    fun `图片上限也按会话算：A 有 4 张图时 B 还能加图`() {
        val map = withAttachments(emptyMap(), keyA, listOf("p1", "p2", "p3", "p4"))
        val a = planAttachmentAdds(
            existingImageCount = attachmentsFor(map, keyA).size,
            existingTotalCount = attachmentsFor(map, keyA).size,
            candidates = listOf(image("e.jpg")),
        )
        assertTrue(a.accepted.isEmpty())
        assertEquals("attach.reject.imageLimit", a.error)

        val b = planAttachmentAdds(
            existingImageCount = attachmentsFor(map, keyB).size,
            existingTotalCount = attachmentsFor(map, keyB).size,
            candidates = listOf(image("f.jpg")),
        )
        assertEquals(listOf(0), b.accepted)
        assertNull(b.error)
    }
}
