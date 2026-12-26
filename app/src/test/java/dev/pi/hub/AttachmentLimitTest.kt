package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 附件多选入列计划（B-36 / 跨端夹具 `attach-plan-*`）+ 单条配额（B-31 / `attach-quota-*`）。
 *
 * 纯决策函数在 `AttachmentIntent.kt`（`planAttachmentAdds` / `attachmentQuota`，无 Compose/Android 依赖）；
 * `Attachments.kt#attachmentReject` 只负责把 i18n key 翻成本地化文案。这里只断言 key（不钉中文文案），
 * 与跨端共享夹具 `docs/archive/cross-platform/fixtures/intents/attach-plan.json` 的 7 条向量逐值一致。
 */
class AttachmentLimitTest {

    private fun image(name: String = "a.jpg", size: Long = 512 * 1024) =
        AttachmentCandidate(isImage = true, size = size, name = name)

    private fun file(name: String = "a.pdf", size: Long = 1024) =
        AttachmentCandidate(isImage = false, size = size, name = name)

    private fun plan(
        existingImageCount: Int,
        existingTotalCount: Int,
        candidates: List<AttachmentCandidate>,
    ) = planAttachmentAdds(
        existingImageCount = existingImageCount,
        existingTotalCount = existingTotalCount,
        candidates = candidates,
    )

    /* ---------- user-todo-20261221-r3 B-36：INTENT §6 的 7 条夹具向量 ---------- */

    @Test
    fun `attach-plan-order-mixed：混合分类按选择顺序全收`() {
        val p = plan(0, 0, listOf(image("1.jpg"), file("2.pdf"), image("3.jpg"), file("4.pdf")))
        assertEquals(listOf(0, 1, 2, 3), p.accepted)
        assertEquals(emptyList<AttachmentReject>(), p.rejected)
        assertNull(p.error)
    }

    @Test
    fun `attach-plan-partial-image-limit：跳过被拒图片继续收后续文档`() {
        // 已有 4 图 4 件，批次 [image, doc]：image 被拒、doc 仍可收（不连坐）。
        val p = plan(4, 4, listOf(image("x.jpg"), file("b.pdf")))
        assertEquals(listOf(1), p.accepted)
        assertEquals(listOf(AttachmentReject(0, "attach.reject.imageLimit")), p.rejected)
        assertEquals("attach.reject.imageLimit", p.error)
    }

    @Test
    fun `attach-plan-partial-doc-huge：单条超大文档被拒不影响前后合法文档`() {
        val p = plan(
            0,
            0,
            listOf(file("ok1.pdf"), file("huge.pdf", MAX_ATTACHMENT_BYTES + 1), file("ok2.pdf")),
        )
        assertEquals(listOf(0, 2), p.accepted)
        assertEquals(listOf(AttachmentReject(1, "attach.reject.fileTooLarge")), p.rejected)
        assertEquals("attach.reject.fileTooLarge", p.error)
    }

    @Test
    fun `attach-plan-all-rejected-first-error：判定优先级 image 先于 total，首错取第一项`() {
        val p = plan(4, 5, listOf(image("x.jpg"), file("b.pdf")))
        assertTrue(p.accepted.isEmpty())
        assertEquals(
            listOf(
                AttachmentReject(0, "attach.reject.imageLimit"),
                AttachmentReject(1, "attach.reject.totalLimit"),
            ),
            p.rejected,
        )
        assertEquals("attach.reject.imageLimit", p.error)
    }

    @Test
    fun `attach-plan-boundary-32mb：恰好 32MB 放行，多 1 字节拒 fileTooLarge`() {
        val p = plan(0, 0, listOf(file("exact.pdf", 33_554_432L), file("over.pdf", 33_554_433L)))
        assertEquals(listOf(0), p.accepted)
        assertEquals(listOf(AttachmentReject(1, "attach.reject.fileTooLarge")), p.rejected)
        assertEquals("attach.reject.fileTooLarge", p.error)
    }

    @Test
    fun `attach-plan-duplicates-kept：重复候选不自动去重不覆盖，各占配额`() {
        val p = plan(0, 0, listOf(file("same.pdf"), file("same.pdf")))
        assertEquals(listOf(0, 1), p.accepted)
        assertEquals(emptyList<AttachmentReject>(), p.rejected)
        assertNull(p.error)
    }

    @Test
    fun `attach-plan-empty：空批次安全，返回空计划`() {
        val p = plan(0, 0, emptyList())
        assertTrue(p.accepted.isEmpty())
        assertTrue(p.rejected.isEmpty())
        assertNull(p.error)
    }

    /* ---------- 分类由入口 isImage 决定（文档入口里选到 .jpg 仍按文档查 32MB） ---------- */

    @Test
    fun `分类看入口 isImage 不猜扩展名：文档入口的 jpg 按文档大小判据`() {
        val asDoc = plan(0, 0, listOf(AttachmentCandidate(isImage = false, size = MAX_ATTACHMENT_BYTES + 1, name = "photo.jpg")))
        assertEquals(listOf(AttachmentReject(0, "attach.reject.fileTooLarge")), asDoc.rejected)
        val asImage = plan(0, 0, listOf(AttachmentCandidate(isImage = true, size = MAX_ATTACHMENT_BYTES + 1, name = "photo.jpg")))
        assertEquals(listOf(0), asImage.accepted)
        assertNull(asImage.error)
    }

    @Test
    fun `被拒项不增加计数：连续被拒后仍按原计数判定后续`() {
        // 已有 3 件 3 图：[image(ok→4 图 4 件), image(拒 imageLimit), doc(ok→5 件)]
        // 若被拒项误加计数，doc 会因 totalCount=5 被误拒 totalLimit。
        val p = plan(3, 3, listOf(image("a.jpg"), image("b.jpg"), file("c.pdf")))
        assertEquals(listOf(0, 2), p.accepted)
        assertEquals(listOf(AttachmentReject(1, "attach.reject.imageLimit")), p.rejected)
        assertEquals("attach.reject.imageLimit", p.error)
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

    /* ---------- 渲染层本地化适配：attachmentReject(key, name) ---------- */

    @Test
    fun `attachmentReject 把 key 翻成本地表（fileTooLarge 带 name 占位符）`() {
        assertEquals(Strings.t("attach.reject.imageLimit"), attachmentReject("attach.reject.imageLimit"))
        assertEquals(Strings.t("attach.reject.totalLimit"), attachmentReject("attach.reject.totalLimit"))
        val tooLarge = attachmentReject("attach.reject.fileTooLarge", "big.pdf")
        assertEquals(Strings.t("attach.reject.fileTooLarge", "name" to "big.pdf"), tooLarge)
        assertTrue(tooLarge.contains("big.pdf"))
    }

    @Test
    fun `坏样本 bad-attach-plan-localized-error：计划 error 必须是 key 不是本地化文案`() {
        // 阴控：若 planAttachmentAdds 把文案塞回 error/键，则与冻结 key 不等必红
        val p = plan(4, 4, listOf(image("x.jpg")))
        assertEquals("attach.reject.imageLimit", p.error)
        assertEquals(listOf(AttachmentReject(0, "attach.reject.imageLimit")), p.rejected)
        assertTrue(p.error != Strings.t("attach.reject.imageLimit"))
    }
}
