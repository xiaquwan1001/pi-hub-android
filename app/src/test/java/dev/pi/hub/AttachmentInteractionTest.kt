package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dispatch-r13 lane A-ATT：附件输入区与已发送/撤回编辑附件点击交互统一（对齐 DeepSeek 网页版）。
 *
 * 钉住三组纯逻辑 + 源码锚点：
 * - 卡片点击去向真值表（[attachmentTapAction] / [messageAttachmentTap]）：预览 / 下载面板 / 本地打开 / 已失效；
 * - 排队附件登记（R12-1 补齐）：record / snapshot / FIFO drop / removedQueueTexts / dequeuePlan 带回 / 去重回填；
 * - ViewModel/Ui 接线：enqueuePrompt 登记、三条取回路径回填附件、输入区与已发送附件共用同一卡片口径。
 */
class AttachmentInteractionTest {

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

    private fun fnBody(source: String, name: String): String {
        val start = source.indexOf("fun $name(")
        require(start >= 0) { "找不到 fun $name(" }
        val end = source.indexOf("\n    fun ", start + 1).let { if (it < 0) source.length else it }
        return source.substring(start, end)
    }

    @Test
    fun `卡片点击去向真值表：图片预览、文档下载面板、本地打开、已失效`() {
        assertEquals(AttachmentTapAction.PREVIEW_IMAGE, attachmentTapAction(true, "content://x/1", null))
        assertEquals(AttachmentTapAction.PREVIEW_IMAGE, attachmentTapAction(true, "content://x/1", "/tmp/a.png"))
        // 只有 hub 路径的图片（历史/服务端 attachments[] 给的材料化图片）也能页内预览（与 web 真值表对齐，
        // attachment-cross-client-visibility-r1：hub-only 图片走缩略图 + 全屏查看器，不再落下载面板）
        assertEquals(AttachmentTapAction.PREVIEW_IMAGE, attachmentTapAction(true, null, "/tmp/a.png"))
        assertEquals(AttachmentTapAction.DOWNLOAD_SHEET, attachmentTapAction(false, null, "/tmp/a.txt"))
        assertEquals(AttachmentTapAction.DOWNLOAD_SHEET, attachmentTapAction(false, "content://x/2", "/tmp/a.txt"))
        assertEquals(AttachmentTapAction.OPEN_LOCAL, attachmentTapAction(false, "content://x/2", null))
        assertEquals(AttachmentTapAction.EXPIRED, attachmentTapAction(false, "", null))
        assertEquals(AttachmentTapAction.EXPIRED, attachmentTapAction(true, null, null))
    }

    @Test
    fun `已发送附件沿用同一去向判据`() {
        assertEquals(
            AttachmentTapAction.PREVIEW_IMAGE,
            messageAttachmentTap(MessageAttachment(name = "p.jpg", uri = "content://x/p", isImage = true)),
        )
        assertEquals(
            AttachmentTapAction.DOWNLOAD_SHEET,
            messageAttachmentTap(MessageAttachment(name = "r.md", hubPath = "/w/r.md")),
        )
        assertEquals(
            AttachmentTapAction.EXPIRED,
            messageAttachmentTap(MessageAttachment(name = "ghost.png")),
        )
    }

    @Test
    fun `排队附件登记：没有附件不占位，按会话隔离`() {
        val empty = recordQueuedAttachments(emptyMap(), "s1", "hi", emptyList())
        assertTrue(empty.isEmpty())
        val entry = QueuedAttachmentEntry(uri = "content://x/a", name = "a.txt", isImage = false)
        val map = recordQueuedAttachments(emptyMap(), "s1", "hi\n\n[附件] /p/a.txt", listOf(entry))
        assertEquals(1, map["s1"]?.size)
        assertNull("别的会话不串台", map["s2"])
        val again = recordQueuedAttachments(map, "s1", "yo", listOf(QueuedAttachmentEntry(name = "b.jpg", isImage = true)))
        assertEquals(listOf("hi\n\n[附件] /p/a.txt", "yo"), again["s1"]?.map { it.text })
    }

    @Test
    fun `排队附件登记按同文本 FIFO 消费，快照副本与源表隔离`() {
        val e1 = QueuedAttachmentEntry(name = "a.txt", hubPath = "/p/a.txt")
        val e2 = QueuedAttachmentEntry(name = "a.txt", hubPath = "/p/a.txt")
        val e3 = QueuedAttachmentEntry(name = "b.txt", hubPath = "/p/b.txt")
        var map = recordQueuedAttachments(emptyMap(), "s1", "same", listOf(e1))
        map = recordQueuedAttachments(map, "s1", "same", listOf(e2))
        map = recordQueuedAttachments(map, "s1", "other", listOf(e3))
        val snapshot = queuedAttachmentSnapshot(map, "s1")
        assertEquals(3, snapshot.size)
        // 消费一条同文本：FIFO 去掉第一条，第二条留在登记里
        val after = dropQueuedAttachments(map, "s1", listOf("same"))
        assertEquals(listOf("same", "other"), after["s1"]?.map { it.text })
        // 快照是副本：删源表不影响已拍的快照
        val cleared = dropQueuedAttachments(after, "s1", listOf("same", "other"))
        assertNull(cleared["s1"])
        assertEquals(3, snapshot.size)
    }

    @Test
    fun `队列帧前后差异按出现次数给出被撤文本`() {
        val removed = removedQueueTexts(
            prevSteering = listOf("A", "A", "B"),
            prevFollowUp = listOf("C"),
            nextSteering = listOf("A"),
            nextFollowUp = listOf("C"),
        )
        assertEquals(listOf("A", "B"), removed.sorted())
        assertTrue(removedQueueTexts(listOf("A"), emptyList(), listOf("A"), emptyList()).isEmpty())
    }

    @Test
    fun `dequeuePlan 带回登记附件与尾注路径，文本口径不变`() {
        val record = QueuedAttachmentRecord(
            text = "看图\n\n[附件] /p/a.txt",
            attachments = listOf(QueuedAttachmentEntry(uri = "content://x/img", name = "img.jpg", isImage = true)),
        )
        val plan = dequeuePlan(
            steering = listOf("看图\n\n[附件] /p/a.txt"),
            followUp = listOf("纯文本"),
            currentText = "草稿",
            records = listOf(record),
        )
        assertEquals("看图\n\n纯文本\n\n草稿", plan.text)
        assertEquals(2, plan.count)
        assertEquals(listOf("/p/a.txt"), plan.tailPaths)
        assertEquals(listOf("img.jpg"), plan.attachments.map { it.name })
        // 登记记录只按同文本匹配一次：不串到「纯文本」那条上
        assertEquals(listOf("看图", "纯文本"), plan.rows.map { it.text })
    }

    @Test
    fun `restoredQueuedAttachments 去重：登记文档与尾注同路径不堆两张，尾注补漏`() {
        val record = QueuedAttachmentRecord(
            text = "看这份\n\n[附件] /p/a.txt",
            attachments = listOf(
                QueuedAttachmentEntry(uri = "content://x/a", name = "a.txt", hubPath = "/p/a.txt"),
            ),
        )
        val plan = dequeuePlan(listOf("看这份\n\n[附件] /p/a.txt"), emptyList(), "", listOf(record))
        val restored = restoredQueuedAttachments(plan)
        assertEquals(1, restored.size)
        assertEquals("/p/a.txt", restored[0].hubPath)

        // 没有登记记录（他端排队/刷新后）：尾注路径仍能还原为可点文档
        val fallback = dequeuePlan(listOf("只有路径\n\n[附件] /p/b.pdf"), emptyList())
        val fallbackEntries = restoredQueuedAttachments(fallback)
        assertEquals(listOf("/p/b.pdf"), fallbackEntries.map { it.hubPath })
        assertEquals("b.pdf", fallbackEntries[0].name)
    }

    @Test
    fun `源码锚点：enqueuePrompt 登记、三条取回路径回填、queue 帧与撤回消费登记`() {
        val vm = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()
        val enqueue = fnBody(vm, "enqueuePrompt")
        assertTrue(enqueue.contains("recordQueuedAttachments(queuedAttachments, id, composed.text"))
        assertTrue(enqueue.contains("disposition\") == \"queued\""))
        assertTrue(enqueue.contains("restorePendingAttachments(atts)"))
        for (name in listOf("queueEdit", "queueEditAll", "abort")) {
            val body = fnBody(vm, name)
            assertTrue("$name 取回时要带回附件登记", body.contains("restoredPendingAttachments(plan)"))
            assertTrue("$name 要消费附件登记", body.contains("dropQueuedAttachments(queuedAttachments, id"))
        }
        val remove = fnBody(vm, "queueRemove")
        assertTrue(remove.contains("dropQueuedAttachments(queuedAttachments, id"))
        assertTrue(vm.contains("ProtocolConst.EVENT_QUEUE ->") && vm.contains("queuedAttachments = dropQueuedAttachments(queuedAttachments, id, removed)"))
    }

    @Test
    fun `N3 restoredQueuedAttachments 过滤已发图片（图片不回填输入区，文档仍回填）`() {
        val imgEntry = QueuedAttachmentEntry(id = 1, uri = "content://x/img", name = "img.jpg", isImage = true)
        val docEntry = QueuedAttachmentEntry(id = 2, uri = "content://x/a", name = "a.txt", hubPath = "/p/a.txt")
        val record = QueuedAttachmentRecord("看图\n\n[附件] /p/a.txt", listOf(imgEntry, docEntry))
        val plan = dequeuePlan(listOf("看图\n\n[附件] /p/a.txt"), emptyList(), "草稿", listOf(record))
        val restored = restoredQueuedAttachments(plan)
        assertEquals("看图\n\n草稿", plan.text)
        assertEquals(listOf("/p/a.txt"), plan.tailPaths)
        assertTrue("原计划仍带登记原件（含图片）", plan.attachments.any { it.isImage })
        assertTrue("回填清单不得含图片", restored.none { it.isImage })
        assertEquals(listOf("/p/a.txt"), restored.map { it.hubPath })
        // 阴性控制：不过滤时图片会混进回填清单（证明断言钉住的是过滤行为）
        val unfiltered = plan.attachments.filterNot { it.isImage } + plan.attachments.filter { it.isImage }
        assertTrue(unfiltered.any { it.isImage })
        assertEquals(1, restored.size)
    }

    @Test
    fun `N3 源码锚点：sentAttachments 生命周期收口 + 取回不回填图片`() {
        val vm = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()
        val api = repoFile("app/src/main/java/dev/pi/hub/Api.kt").readText()
        val qo = repoFile("app/src/main/java/dev/pi/hub/QueueOps.kt").readText()
        val cache = repoFile("app/src/main/java/dev/pi/hub/SessionCache.kt").readText()
        val remember = fnBody(vm, "rememberSentAttachments")
        assertTrue("空附件也要删旧键", remember.contains("withSentAttachments(sentAttachments, body, emptyList())"))
        assertTrue(remember.contains("withSentAttachments(sentAttachments, body, meta)"))
        assertFalse("不得保留旧早退", remember.contains("if (atts.isEmpty()) return emptyList()"))
        assertTrue(api.contains("internal fun withSentAttachments("))
        assertTrue(api.contains("internal fun forgetSentAttachmentsForTexts("))
        for (name in listOf("queueRemove", "queueEdit", "queueEditAll", "abort", "editAndResend")) {
            val body = fnBody(vm, name)
            assertTrue("$name 没清已发附件索引", body.contains("forgetSentAttachments(id"))
        }
        assertTrue("enqueuePrompt 失败/超时要回滚索引", fnBody(vm, "enqueuePrompt").contains("forgetSentAttachments(id"))
        assertFalse("persistSentAttachments 空表也要落盘清缓存", fnBody(vm, "persistSentAttachments").contains("sentAttachments.isEmpty()"))
        val restored = qo.substring(qo.indexOf("fun restoredQueuedAttachments("), qo.indexOf("/* ---------- queue-reorder-r1 Stage 3"))
        assertTrue("取回过滤图片", restored.contains("if (att.isImage) continue"))
        assertTrue("缓存补丁清理空的仅附件缓存", cache.contains("if (cached != null && cached.raw.isEmpty() && attachments.isEmpty())"))
    }

    @Test
    fun `源码锚点：输入区卡片可点可移除，已发送与编辑框共用同一去向判据`() {
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        val inputBar = ui.substring(ui.indexOf("private fun InputBar("), ui.indexOf("internal const val INPUT_ACTION_STOP"))
        assertTrue(inputBar.contains("AttachmentCard("))
        assertTrue(inputBar.contains("onClick = { openPendingAttachment(att) }"))
        assertTrue(inputBar.contains("onRemove = { onRemoveAttachment(att.id) }"))
        assertTrue(inputBar.contains("pendingAttachmentTap(att)"))
        assertTrue(inputBar.contains("FullScreenImage("))
        assertTrue(ui.contains("messageAttachmentTap(att)"))
        assertTrue(ui.contains("onOpenFile(FileRef(raw = path, path = path, name = att.name))"))
        val editBox = ui.substring(ui.indexOf("private fun MessageEditBox("), ui.indexOf("private fun TypingDots("))
        assertTrue(editBox.contains("AttachmentCard("))
        assertTrue(editBox.contains("kept = kept - att"))
        assertTrue(editBox.contains("onSubmit(value, kept)"))
        val rollback = ui.substring(ui.indexOf("private fun RollbackEditDialog("), ui.indexOf("private fun MessageEditBox("))
        assertTrue(rollback.contains("AttachmentCard("))
        assertTrue(rollback.contains("onSubmit(value, kept)"))
        val attachments = repoFile("app/src/main/java/dev/pi/hub/Attachments.kt").readText()
        assertTrue(attachments.contains("val hubPath: String? = null"))
    }
}
