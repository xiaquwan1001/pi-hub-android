package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * mobile-r13 #4：带附件发送时同一条消息渲染两遍的回归护栏。
 *
 * 成因：乐观气泡文本 = `body + "\n\n📎 name"`，服务端 `user_message` 回显 = `body + "\n\n[附件] /path"`，
 * 去重按整串比永远不相等 ⇒ 两条都留下。修法：按 [attachmentBodyKey]（剥掉两种尾注的正文）比，
 * 相等就**升级**最后一条 user 气泡，不追加。
 */
class UserEchoMergeTest {

    // ------------------------- attachmentBodyKey -------------------------

    @Test
    fun `剥掉客户端乐观气泡的附件尾注`() {
        assertEquals("看这张图", attachmentBodyKey("看这张图\n\n📎 cat.jpg"))
        assertEquals(
            "看这张图",
            attachmentBodyKey("看这张图\n\n📎 cat.jpg\n📎 dog.png"),
        )
    }

    @Test
    fun `剥掉服务端回显的附件路径尾注`() {
        assertEquals("看这个文档", attachmentBodyKey("看这个文档\n\n[附件] /tmp/a/report.pdf"))
        assertEquals(
            "看这个文档",
            attachmentBodyKey("看这个文档\n\n[附件] /tmp/a/report.pdf\n[附件] /tmp/a/b.xlsx"),
        )
    }

    @Test
    fun `剥掉混合尾注（📎 与 附件 同时出现）`() {
        val text = "两张图一个文档\n\n📎 a.png\n📎 b.png\n\n[附件] /tmp/a/c.pdf"
        assertEquals("两张图一个文档", attachmentBodyKey(text))
    }

    @Test
    fun `正文一个字都不动`() {
        // 正文内部的空行、行着 📎/[附件] 的内容都不是尾注，原样保留
        val body = "第一段\n\n第二段\n📎 这行是正文里的表情\n[附件] 这行也不是尾注\n最后一行正文"
        assertEquals(body, attachmentBodyKey(body))
        // 没有尾注时完全恒等
        assertEquals("hello", attachmentBodyKey("hello"))
        assertEquals("", attachmentBodyKey(""))
    }

    @Test
    fun `正文键对同一句话的两种尾注相等`() {
        val body = "帮我看看"
        assertEquals(
            attachmentBodyKey("$body\n\n📎 截图.png"),
            attachmentBodyKey("$body\n\n[附件] /home/u/uploads/截图.png"),
        )
    }

    // ------------------------- user_message 回显合并 -------------------------

    @Test
    fun `乐观气泡加回显只留一条`() {
        val optimistic = ChatMessage(
            key = 1L,
            role = "user",
            text = "看这两个文档",
            attachments = listOf(
                MessageAttachment(name = "a.pdf", uri = "content://x/a", isImage = false, size = 10L),
            ),
        )
        val merged = mergeUserEcho(
            messages = listOf(optimistic),
            text = "看这两个文档\n\n[附件] /home/u/uploads/a.pdf",
            newKey = 2L,
            index = emptyMap(),
        )
        assertEquals(1, merged.size)
        assertEquals(1L, merged.single().key)
        // 展示文本换成正文（路径交给 chip，不再以文本链接出现在气泡里）
        assertEquals("看这两个文档", merged.single().text)
        // 本地附件元数据保留
        assertEquals("a.pdf", merged.single().attachments.single().name)
        assertEquals("content://x/a", merged.single().attachments.single().uri)
        // 合并后的正文键不再与回显文本相同（整串不相等，但键相等 ⇒ 不会再追加第二条）
        assertNotEquals(merged.single().text, "看这两个文档\n\n[附件] /home/u/uploads/a.pdf")
        assertEquals(
            attachmentBodyKey(merged.single().text),
            attachmentBodyKey("看这两个文档\n\n[附件] /home/u/uploads/a.pdf"),
        )
    }

    @Test
    fun `回显重复到达也不会追加第二条`() {
        val first = mergeUserEcho(
            messages = listOf(ChatMessage(key = 1L, role = "user", text = "看这个")),
            text = "看这个\n\n[附件] /tmp/a.pdf",
            newKey = 2L,
        )
        val second = mergeUserEcho(first, "看这个\n\n[附件] /tmp/a.pdf", newKey = 3L)
        assertEquals(1, second.size)
    }

    @Test
    fun `无附件普通消息回显仍按整串去重`() {
        val messages = listOf(ChatMessage(key = 1L, role = "user", text = "你好"))
        val sameList = mergeUserEcho(messages, "你好", newKey = 2L)
        // 一模一样 ⇒ 原样返回（调用方据此跳过状态更新）
        assertTrue(sameList === messages)
        // 两条不同的话不许被误合并
        val two = mergeUserEcho(messages, "再见", newKey = 3L)
        assertEquals(2, two.size)
        assertEquals("你好", two[0].text)
        assertEquals("再见", two[1].text)
    }

    @Test
    fun `两条不同内容的带附件消息不互相合并`() {
        val firstSend = ChatMessage(
            key = 1L,
            role = "user",
            text = "第一个文档",
            attachments = listOf(MessageAttachment(name = "a.pdf", uri = "content://x/a", isImage = false)),
        )
        val afterFirstEcho = mergeUserEcho(listOf(firstSend), "第一个文档\n\n[附件] /tmp/a.pdf", newKey = 2L)
        assertEquals(1, afterFirstEcho.size)

        // 第二条：还没有乐观气泡就直接来回显（排队发送走这条路）⇒ 追加，不动第一条
        val afterSecondEcho = mergeUserEcho(afterFirstEcho, "第二个文档\n\n[附件] /tmp/b.pdf", newKey = 3L)
        assertEquals(2, afterSecondEcho.size)
        assertEquals("第一个文档", afterSecondEcho[0].text)
        assertEquals("第二个文档", afterSecondEcho[1].text)
        assertEquals("/tmp/a.pdf", afterSecondEcho[0].attachments.single().hubPath)
        assertEquals("/tmp/b.pdf", afterSecondEcho[1].attachments.single().hubPath)
    }

    // ------------------------- 历史重载：附件贴回 / 展示文本剥离 -------------------------

    @Test
    fun `历史里的用户消息按正文键贴回附件并剥掉路径尾注`() {
        val messages = listOf(
            ChatMessage(key = 1L, role = "user", text = "看这个\n\n[附件] /tmp/a.pdf"),
            ChatMessage(key = 2L, role = "assistant", text = "好的"),
        )
        val index = mapOf(
            "看这个" to listOf(
                MessageAttachment(name = "a.pdf", uri = "content://x/a", isImage = false, hubPath = "/tmp/a.pdf"),
                MessageAttachment(name = "shot.png", uri = "content://x/png", isImage = true),
            ),
        )
        val attached = attachUserAttachments(messages, index)
        assertEquals("看这个", attached[0].text)
        assertEquals(2, attached[0].attachments.size)
        assertEquals("content://x/png", attached[0].attachments[1].uri)
        // 非 user 消息一个字都不动
        assertEquals(messages[1], attached[1])
    }

    @Test
    fun `没有索引时从回显路径推出文档 chip`() {
        val derived = attachmentsFromEchoTail("看这个\n\n[附件] /home/u/uploads/report.pdf")
        assertEquals(1, derived.size)
        assertEquals("report.pdf", derived.single().name)
        assertEquals("/home/u/uploads/report.pdf", derived.single().hubPath)
        assertTrue(derived.single().uri == null)
        assertTrue(!derived.single().isImage)
        // 没有尾注 ⇒ 没有附件
        assertTrue(attachmentsFromEchoTail("你好").isEmpty())
    }

    // ------------------------- N3（user-todo-20261220）：已发附件索引生命周期 -------------------------

    private fun shotImage(data: String = "IMG"): MessageAttachment =
        MessageAttachment(name = "shot.png", uri = "content://x/$data", isImage = true, size = 1L)

    @Test
    fun `N3 空附件也要删旧键（rememberSentAttachments 不再早退保留旧图）`() {
        val old = mapOf("看图" to listOf(shotImage()))
        val next = withSentAttachments(old, "看图", emptyList())
        assertTrue("空附件发送必须删掉同正文键的旧索引", next.isEmpty())
        val history = listOf(ChatMessage(key = 1L, role = "user", text = "看图"))
        // 阴性控制：旧形状（早退不改索引）会让同文本历史把旧图贴回来
        assertTrue("未清键时历史确实会贴回图片", attachUserAttachments(history, old)[0].attachments.any { it.isImage })
        assertTrue("正确实现后同文本历史不再贴回图片", attachUserAttachments(history, next)[0].attachments.isEmpty())
    }

    @Test
    fun `N3 撤回清键后同文本回显与历史不再贴回旧图`() {
        val body = "这张图"
        val index = withSentAttachments(emptyMap(), body, listOf(shotImage()))
        assertTrue(index.containsKey(attachmentBodyKey(body)))
        // 队列项文本带文档尾注：按正文键匹配同样删掉图片索引
        val after = forgetSentAttachmentsForTexts(index, listOf("$body\n\n[附件] /p/a.txt"))
        assertTrue("撤回/编辑后对应正文键索引必须清空", after.isEmpty())
        val history = listOf(ChatMessage(key = 1L, role = "user", text = "$body\n\n[附件] /p/a.txt"))
        val attached = attachUserAttachments(history, after)
        assertTrue("历史只剩文档尾注推出的文档，没有图片", attached[0].attachments.size == 1 && attached[0].attachments.none { it.isImage })
        val echoed = mergeUserEcho(emptyList(), "$body\n\n[附件] /p/a.txt", newKey = 2L, index = after)
        assertTrue("同文本回显不再贴回旧图", echoed.single().attachments.none { it.isImage })
        // 阴性控制：不清索引时同文本历史/回显会把旧图贴回（证明断言钉住的是清键行为）
        assertTrue("未清键时历史仍贴图", attachUserAttachments(history, index)[0].attachments.any { it.isImage })
        val badEcho = mergeUserEcho(emptyList(), "$body\n\n[附件] /p/a.txt", newKey = 2L, index = index)
        assertTrue("未清键时回显仍贴图", badEcho.single().attachments.any { it.isImage })
    }

    @Test
    fun `N3 清键只删对应正文键，别条消息索引不动`() {
        val keep = withSentAttachments(withSentAttachments(emptyMap(), "甲", listOf(shotImage("A"))), "乙", listOf(shotImage("B")))
        val after = forgetSentAttachmentsForTexts(keep, listOf("甲"))
        assertEquals(setOf(attachmentBodyKey("乙")), after.keys)
        assertEquals("content://x/B", after.getValue(attachmentBodyKey("乙")).single().uri)
        assertEquals("空 texts 不动索引", keep, forgetSentAttachmentsForTexts(keep, emptyList()))
        assertTrue(forgetSentAttachmentsForTexts(emptyMap(), listOf("甲")).isEmpty())
    }
}
