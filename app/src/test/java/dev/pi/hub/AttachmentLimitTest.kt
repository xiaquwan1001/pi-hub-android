package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * mobile-r13 lane A：附件多选后的配额判定（`Attachments.kt` 的 [attachmentReject] /
 * [planAttachmentAdds]）。纯决策函数，不碰 ContentResolver 也不碰 Uri。
 */
class AttachmentLimitTest {

    private fun image(name: String = "a.jpg", size: Long = 512 * 1024) =
        AttachmentCandidate(isImage = true, size = size, name = name)

    private fun file(name: String = "a.pdf", size: Long = 1024) =
        AttachmentCandidate(isImage = false, size = size, name = name)

    @Test
    fun `已收 4 张图片时第 5 张被拒`() {
        assertNull(attachmentReject(imageCount = 3, totalCount = 3, isImage = true, size = 1024, name = "d.jpg"))
        assertEquals(
            "最多一次发送 4 张图片",
            attachmentReject(imageCount = 4, totalCount = 4, isImage = true, size = 1024, name = "e.jpg"),
        )
    }

    @Test
    fun `已收 5 个附件时第 6 个被拒`() {
        assertEquals(
            "一次最多 5 个附件",
            attachmentReject(imageCount = 1, totalCount = 5, isImage = false, size = 1024, name = "f.pdf"),
        )
        assertEquals(
            "一次最多 5 个附件",
            attachmentReject(imageCount = 3, totalCount = 5, isImage = true, size = 1024, name = "f.jpg"),
        )
    }

    @Test
    fun `超过 32 MB 的文档被拒`() {
        assertNull(
            attachmentReject(imageCount = 0, totalCount = 0, isImage = false, size = MAX_ATTACHMENT_BYTES, name = "big.pdf"),
        )
        assertEquals(
            "文件超过 32 MB：big.pdf",
            attachmentReject(imageCount = 0, totalCount = 0, isImage = false, size = MAX_ATTACHMENT_BYTES + 1, name = "big.pdf"),
        )
    }

    @Test
    fun `全部合法时逐个收下并保持顺序`() {
        val plan = planAttachmentAdds(
            existingImageCount = 0,
            existingTotalCount = 0,
            candidates = listOf(image("1.jpg"), file("2.pdf"), image("3.jpg")),
        )
        assertEquals(listOf(0, 1, 2), plan.accepted)
        assertNull(plan.error)
    }

    @Test
    fun `超出剩余配额时收下能收的并给出首个拒绝原因`() {
        // 已有 3 张图 + 1 个文档，多选 3 张图：只收第 1 张（凑满 4 张），后两张被拒但不影响前者。
        val plan = planAttachmentAdds(
            existingImageCount = 3,
            existingTotalCount = 4,
            candidates = listOf(image("a.jpg"), image("b.jpg"), file("c.pdf")),
        )
        assertEquals(listOf(0), plan.accepted)
        assertEquals("最多一次发送 4 张图片", plan.error)
    }

    @Test
    fun `单个超限不连坐整批`() {
        // 第 2 个文档 40 MB 被拒，第 1、3 个照收（顺序不乱）。
        val plan = planAttachmentAdds(
            existingImageCount = 0,
            existingTotalCount = 0,
            candidates = listOf(file("ok1.pdf"), file("huge.pdf", 40L * 1024 * 1024), file("ok2.pdf")),
        )
        assertEquals(listOf(0, 2), plan.accepted)
        assertEquals("文件超过 32 MB：huge.pdf", plan.error)
    }

    @Test
    fun `图片与总附件同时超限时只报图片原因`() {
        val plan = planAttachmentAdds(
            existingImageCount = 4,
            existingTotalCount = 5,
            candidates = listOf(image("x.jpg")),
        )
        assertTrue(plan.accepted.isEmpty())
        assertEquals("最多一次发送 4 张图片", plan.error)
    }

    /* ---------- dual-client-align-r2 B-31：attachmentQuota（与 web 同名同参同键，夹具 attach-quota-*） ---------- */

    @Test
    fun `attach-quota-4-images：已收 4 张图再收图拒 imageLimit`() {
        assertEquals("attach.reject.imageLimit", attachmentQuota(imageCount = 4, totalCount = 4, isImage = true, size = 1000))
    }

    @Test
    fun `attach-quota-5-total：总件数达 5 拒 totalLimit`() {
        assertEquals("attach.reject.totalLimit", attachmentQuota(imageCount = 0, totalCount = 5, isImage = false, size = 1000))
    }

    @Test
    fun `attach-quota-32mb-boundary：恰好 32MB 放行（只拒大于）`() {
        assertNull(attachmentQuota(imageCount = 0, totalCount = 0, isImage = false, size = 32L * 1024 * 1024))
        assertEquals(
            "attach.reject.fileTooLarge",
            attachmentQuota(imageCount = 0, totalCount = 0, isImage = false, size = 32L * 1024 * 1024 + 1),
        )
    }

    @Test
    fun `attach-quota-ok-boundary：剩余配额内且未超大小放行`() {
        assertNull(attachmentQuota(imageCount = 3, totalCount = 4, isImage = true, size = 32L * 1024 * 1024))
    }

    @Test
    fun `坏样本 bad-attach-quota-5-total-allows：第 5 件不拒或 32MB 拒必须红`() {
        // 阴控：达上限必须返回键（不得 null）；32MB 边界必须放行
        assertTrue(attachmentQuota(0, 5, false, 1000) != null)
        assertNull(attachmentQuota(0, 0, false, 32L * 1024 * 1024))
    }

    @Test
    fun `attachmentReject 与 attachmentQuota 同判据（单一来源）`() {
        // 同一组输入：键非 null 时文案也非 null，键为 null 时文案也 null
        val cases = listOf(
            Triple(4, 4, true),
            Triple(0, 5, false),
            Triple(3, 4, true),
            Triple(0, 0, false),
        )
        cases.forEach { (images, total, isImage) ->
            val key = attachmentQuota(images, total, isImage, 1000)
            val text = attachmentReject(images, total, isImage, 1000, "a.pdf")
            assertEquals("images=$images total=$total isImage=$isImage", key == null, text == null)
        }
    }
}
