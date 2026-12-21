package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * attachment-cross-client-visibility-r1（方案 A 安卓侧）：服务端 `attachments[]` 解析 /
 * 纯图历史行保留 / hub-only 图片点击去向 / 回显附件合并去重。
 *
 * `parseHistoryMessages` 依赖 org.json（JVM 单测里是桩会抛），所以 JSON 接线用源码锚点 + 变异阴控，
 * 语义由可执行的纯函数 [serverAttachmentOf] / [historyUserMessageOf] / [shouldKeepHistoryUserMessage] 钉住；
 * 其余纯函数（[attachmentsFromEchoTail] / [mergeUserAttachments] / [mergeUserEcho] / [confirmUserEcho] /
 * [attachUserAttachments] / [attachmentTapAction]）直接跑真值表与阴控。
 */
class HistoryAttachmentsTest {

    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (candidate in listOf(rel, rel.removePrefix("app/"))) {
                val f = File(d, candidate)
                if (f.isFile) return f
            }
            dir = d.parentFile
        }
        error("找不到 $rel（工作目录=${File("").absolutePath}）")
    }

    private fun parseBody(): String {
        val source = repoFile("app/src/main/java/dev/pi/hub/Api.kt").readText()
        val start = source.indexOf("internal fun parseHistoryMessages(")
        require(start >= 0) { "Api.kt 找不到 parseHistoryMessages" }
        return source.substring(start)
    }

    // ------------------------- 服务端 attachments 条目解析（纯函数） -------------------------

    @Test
    fun `服务端 attachments 条目：type image 或图片扩展名或 mime 判图并带 hubPath`() {
        val image = serverAttachmentOf(
            type = "image",
            name = "att-0123456789abcdef.png",
            path = "/home/u/.cache/pi-hub/uploads/att-0123456789abcdef.png",
            mimeType = "image/png",
        )!!
        assertTrue(image.isImage)
        assertEquals("/home/u/.cache/pi-hub/uploads/att-0123456789abcdef.png", image.hubPath)
        assertNull("服务端路径附件没有本地 uri", image.uri)

        // 阴控：type=doc + 图片扩展名仍判图；type=doc + .md 判文档
        assertTrue(serverAttachmentOf("doc", "a.png", "/up/a.png")!!.isImage)
        assertFalse(serverAttachmentOf("doc", "a.md", "/up/a.md")!!.isImage)
        // mime 兜底（协议里 mimeType 可选）
        assertTrue(serverAttachmentOf("doc", "blob", "/up/blob", "image/webp")!!.isImage)
        // name 缺省取路径末段
        assertEquals("a.jpg", serverAttachmentOf("image", null, "/up/a.jpg")!!.name)
        // 阴控：name/path 都空 = 坏条目丢弃
        assertNull(serverAttachmentOf("image", "", ""))
        assertNull(serverAttachmentOf(null, null, null))
        // 扩展名判定本身（大小写/无扩展名/隐藏文件）
        assertTrue(isImageAttachmentPath("/up/A.JPG"))
        assertFalse(isImageAttachmentPath("/up/README"))
        assertFalse(isImageAttachmentPath("/up/.png"))
        assertFalse(isImageAttachmentPath(null))
    }

    // ------------------------- 历史 user 行保留判据（纯函数） -------------------------

    @Test
    fun `历史 user 行保留：空文本带图保留，空文本无附件仍丢弃（阴控）`() {
        val image = MessageAttachment(name = "att-x.png", isImage = true, hubPath = "/up/att-x.png")
        val kept = historyUserMessageOf(key = 7L, text = "", entryId = "e1", attachments = listOf(image))
        requireNotNull(kept)
        assertEquals(7L, kept.key)
        assertEquals("user", kept.role)
        assertEquals("", kept.text)
        assertEquals(1, kept.attachments.size)
        assertEquals("/up/att-x.png", kept.attachments.single().hubPath)
        assertTrue(kept.attachments.single().isImage)

        // 阴控：空文本且无附件仍丢弃；普通纯文本保留
        assertNull(historyUserMessageOf(key = 8L, text = "", entryId = "e2", attachments = emptyList()))
        assertNull(historyUserMessageOf(key = 8L, text = "   ", entryId = "e2"))
        assertTrue(shouldKeepHistoryUserMessage("看图", emptyList()))
        assertTrue(shouldKeepHistoryUserMessage("", listOf(image)))
        assertFalse(shouldKeepHistoryUserMessage("", emptyList()))
        // 同 path 重复条目合并去重后再挂上
        val dup = historyUserMessageOf(9L, "", null, listOf(image, image.copy(name = "alias.png")))!!
        assertEquals(1, dup.attachments.size)
    }

    @Test
    fun `源码锚点：parseHistoryMessages 读 attachments 并接保留判据（含变异阴控）`() {
        val source = repoFile("app/src/main/java/dev/pi/hub/Api.kt").readText()
        val body = parseBody()
        fun wired(src: String): Boolean =
            src.contains("optJSONArray(\"attachments\")") &&
                src.contains("attachmentsFromJsonArray(") &&
                src.contains("historyUserMessageOf(")

        assertTrue("parseHistoryMessages 应读写 attachments 并走 historyUserMessageOf", wired(body))
        assertTrue("historyUserMessageOf 应接保留判据 shouldKeepHistoryUserMessage", source.contains("shouldKeepHistoryUserMessage(text, attachments)"))
        // 阴控 a：退化为不读 attachments 数组 ⇒ 谓词必红
        assertFalse(wired(body.replace("optJSONArray(\"attachments\")", "optJSONArray(\"legacyAttachments\")")))
        // 阴控 b：user 行改回仅 text.isNotBlank() 保留（纯图消息被丢）⇒ 谓词必红
        val oldShape = body.replace(
            "val attachments = attachmentsFromJsonArray(m.optJSONArray(\"attachments\"))",
            "val attachments = emptyList<MessageAttachment>()",
        ).replace(
            "historyUserMessageOf(key, text, entryId, attachments)",
            "if (text.isNotBlank()) ChatMessage(key++, \"user\", text, entryId = entryId) else null",
        )
        assertFalse("旧口径必须判红", wired(oldShape))
    }

    // ------------------------- 尾注推断 isImage -------------------------

    @Test
    fun `attachmentsFromEchoTail 按扩展名判图：png jpg 为图，pdf md 为文档`() {
        val png = attachmentsFromEchoTail("看图\n\n[附件] /home/u/uploads/a.png").single()
        assertTrue("attach 模式图片尾注必须判成图片（不再恒 false）", png.isImage)
        assertEquals("/home/u/uploads/a.png", png.hubPath)
        assertEquals("a.png", png.name)
        assertNull(png.uri)
        assertTrue(attachmentsFromEchoTail("[附件] /up/b.JPG").single().isImage)
        // 阴控：文档尾注不是图片
        assertFalse(attachmentsFromEchoTail("[附件] /up/report.pdf").single().isImage)
        assertFalse(attachmentsFromEchoTail("[附件] /up/notes.md").single().isImage)
        assertTrue(attachmentsFromEchoTail("没有尾注").isEmpty())
    }

    // ------------------------- 点击去向真值表 -------------------------

    @Test
    fun `attachmentTapAction：hub-only 图片走 PREVIEW_IMAGE，双空仍 EXPIRED（阴控）`() {
        // 正控：只有 hub 路径的图片（服务端材料化/跨端历史）⇒ 页内查看器
        assertEquals(AttachmentTapAction.PREVIEW_IMAGE, attachmentTapAction(true, null, "/up/a.png"))
        assertEquals(AttachmentTapAction.PREVIEW_IMAGE, attachmentTapAction(true, "", "/up/a.png"))
        assertEquals(
            AttachmentTapAction.PREVIEW_IMAGE,
            messageAttachmentTap(MessageAttachment(name = "a.png", isImage = true, hubPath = "/up/a.png")),
        )
        // 阴控：无本地 uri 也无 hub 路径的图片仍 EXPIRED（不得误判可预览）
        assertEquals(AttachmentTapAction.EXPIRED, attachmentTapAction(true, null, null))
        assertEquals(AttachmentTapAction.EXPIRED, attachmentTapAction(true, "  ", "  "))
        assertEquals(
            AttachmentTapAction.EXPIRED,
            messageAttachmentTap(MessageAttachment(name = "ghost.png", isImage = true)),
        )
        // 文档照旧：hub-only ⇒ 下载面板；本地 uri-only ⇒ 其他应用打开
        assertEquals(AttachmentTapAction.DOWNLOAD_SHEET, attachmentTapAction(false, null, "/up/a.md"))
        assertEquals(AttachmentTapAction.OPEN_LOCAL, attachmentTapAction(false, "content://x/2", null))
    }

    // ------------------------- 合并去重：本地 uri 优先 -------------------------

    @Test
    fun `mergeUserAttachments：本地 uri 图片与服务端材料化图片配对，不堆两张`() {
        val local = MessageAttachment(name = "截图.jpg", uri = "content://x/1", isImage = true)
        val remote = MessageAttachment(
            name = "att-0123456789abcdef.jpg",
            isImage = true,
            hubPath = "/uploads/att-0123456789abcdef.jpg",
        )
        val merged = mergeUserAttachments(listOf(local), listOf(remote))
        assertEquals("同一张图不能变成两张卡片", 1, merged.size)
        assertEquals("content://x/1", merged.single().uri)
        assertEquals("本地名保留", "截图.jpg", merged.single().name)
        assertEquals("服务端 hub 路径补回", "/uploads/att-0123456789abcdef.jpg", merged.single().hubPath)

        // 阴控：只认文档按 name 补路径的旧 withEchoPaths（图片不补）会留下 hubPath=null
        assertTrue("图片也不能漏补 hub 路径", merged.single().hubPath != null)
    }

    @Test
    fun `mergeUserAttachments：同 hubPath 去重本地优先，远端独有追加`() {
        val localDoc = MessageAttachment(
            name = "a.pdf",
            uri = "content://x/a",
            isImage = false,
            hubPath = "/up/a.pdf",
        )
        val remoteDocSame = MessageAttachment(name = "a.pdf", isImage = false, hubPath = "/up/a.pdf")
        val remoteOther = MessageAttachment(name = "b.pdf", isImage = false, hubPath = "/up/b.pdf")
        val merged = mergeUserAttachments(listOf(localDoc), listOf(remoteDocSame, remoteOther))
        assertEquals(2, merged.size)
        assertEquals("content://x/a", merged[0].uri)
        assertEquals("/up/a.pdf", merged[0].hubPath)
        assertEquals("/up/b.pdf", merged[1].hubPath)
        assertNull(merged[1].uri)

        // 本地无 hubPath 的文档按 name 配对并补回路径
        val doc = MessageAttachment(name = "a.pdf", uri = "content://x/a", isImage = false)
        val paired = mergeUserAttachments(listOf(doc), listOf(remoteDocSame))
        assertEquals(1, paired.size)
        assertEquals("/up/a.pdf", paired.single().hubPath)
        assertEquals("content://x/a", paired.single().uri)

        // 本地空 ⇒ 远端清单原样（重复 path 去重）
        val onlyRemote = mergeUserAttachments(emptyList(), listOf(remoteDocSame, remoteDocSame, remoteOther))
        assertEquals(2, onlyRemote.size)
    }

    // ------------------------- 回显合并 / 历史贴回 -------------------------

    @Test
    fun `mergeUserEcho 带远程 attachments：无本地索引也挂上，重复帧不双气泡`() {
        val remote = MessageAttachment(name = "att-x.png", isImage = true, hubPath = "/up/att-x.png")
        val first = mergeUserEcho(
            messages = emptyList(),
            text = "看图",
            newKey = 2L,
            attachments = listOf(remote),
        )
        assertEquals(1, first.size)
        assertEquals("看图", first.single().text)
        assertEquals(1, first.single().attachments.size)
        assertEquals("/up/att-x.png", first.single().attachments.single().hubPath)
        assertTrue(first.single().attachments.single().isImage)

        val second = mergeUserEcho(first, "看图", newKey = 3L, attachments = listOf(remote))
        assertEquals("同文本回显不追加第二条", 1, second.size)
        assertEquals("/up/att-x.png", second.single().attachments.single().hubPath)

        // 纯图消息：text="" + attachments 也能建出一条（不被空文本丢）
        val pure = mergeUserEcho(emptyList(), "", newKey = 4L, attachments = listOf(remote))
        assertEquals(1, pure.size)
        assertEquals("", pure.single().text)
        assertEquals(1, pure.single().attachments.size)
    }

    @Test
    fun `confirmUserEcho 带远程 attachments：保留乐观气泡本地 uri，只补 hubPath`() {
        val optimistic = ChatMessage(
            key = 5L,
            role = "user",
            text = "看图",
            attachments = listOf(MessageAttachment(name = "截图.jpg", uri = "content://x/1", isImage = true)),
            pending = true,
            sentAtMs = 1000L,
        )
        val remote = MessageAttachment(
            name = "att-0123456789abcdef.jpg",
            isImage = true,
            hubPath = "/uploads/att-0123456789abcdef.jpg",
        )
        val confirmed = confirmUserEcho(
            optimistic,
            text = "看图",
            tsMs = 2000L,
            attachments = listOf(remote),
        )
        assertEquals("看图", confirmed.text)
        assertEquals(1, confirmed.attachments.size)
        assertEquals("content://x/1", confirmed.attachments.single().uri)
        assertEquals("/uploads/att-0123456789abcdef.jpg", confirmed.attachments.single().hubPath)
        assertFalse(confirmed.pending)
        assertEquals(2000L, confirmed.sentAtMs)

        // 旧签名（不传 attachments）仍从尾注推断，保持旧单测兼容
        val legacy = confirmUserEcho(
            optimistic.copy(text = "看这个", attachments = emptyList()),
            text = "看这个\n\n[附件] /up/a.png",
        )
        assertEquals("看这个", legacy.text)
        assertEquals("/up/a.png", legacy.attachments.single().hubPath)
        assertTrue(legacy.attachments.single().isImage)
    }

    @Test
    fun `attachUserAttachments 合并本地索引与服务端 attachments，本地 uri 优先`() {
        val local = MessageAttachment(name = "截图.jpg", uri = "content://x/1", isImage = true)
        val remote = MessageAttachment(
            name = "att-x.jpg",
            isImage = true,
            hubPath = "/up/att-x.jpg",
        )
        val messages = listOf(
            ChatMessage(key = 1L, role = "user", text = "看图\n\n[附件] /up/doc.pdf", attachments = listOf(remote)),
            ChatMessage(key = 2L, role = "user", text = "", attachments = listOf(remote)),
            ChatMessage(key = 3L, role = "assistant", text = "好的", attachments = listOf(remote)),
        )
        val attached = attachUserAttachments(messages, mapOf("看图" to listOf(local)))
        assertEquals("看图", attached[0].text)
        assertEquals("/up/att-x.jpg", attached[0].attachments.single().hubPath)
        assertEquals("content://x/1", attached[0].attachments.single().uri)
        // 纯图消息保留附件（text=""）
        assertEquals("", attached[1].text)
        assertEquals(1, attached[1].attachments.size)
        // 非 user 消息原样不动
        assertEquals(messages[2], attached[2])

        // 阴控：没有本地索引也有服务端附件；都没有时纯文本消息原样返回
        val noIndex = attachUserAttachments(listOf(messages[1]), emptyMap())
        assertEquals(1, noIndex.single().attachments.size)
        val plain = listOf(ChatMessage(key = 9L, role = "user", text = "你好"))
        assertEquals(plain, attachUserAttachments(plain, emptyMap()))
    }

    @Test
    fun `planUserEcho 接受可选 attachments 参数且仍按正文键命中`() {
        val now = 1_000_000L
        val optimistic = ChatMessage(
            key = 1L,
            role = "user",
            text = "看图",
            attachments = listOf(MessageAttachment(name = "截图.jpg", uri = "content://x/1", isImage = true)),
            pending = true,
            sentAtMs = now - 100,
        )
        val plan = planUserEcho(
            messages = listOf(optimistic),
            text = "看图",
            tsIso = null,
            nowMs = now,
            source = "attach",
            attachments = listOf(MessageAttachment(name = "att-x.jpg", isImage = true, hubPath = "/up/att-x.jpg")),
        )
        assertEquals(UserEchoPlan.Confirm(0, 0L), plan)
        // 旧签名不传 attachments 行为不变
        assertEquals(UserEchoPlan.Confirm(0, 0L), planUserEcho(listOf(optimistic), "看图", nowMs = now))
    }
}
