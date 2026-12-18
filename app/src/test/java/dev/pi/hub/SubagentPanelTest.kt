package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * android-subagent-panel-r1 P2 + android-subagent-ui-r1 P4：子代理只读页折叠判据（[SubagentPanel.kt] 纯函数）。
 *
 * 覆盖：首条 user（子代理任务派发）默认折叠 + 有界预览、用户展开/收起、非首条默认展开、
 * 长文本/带附件可手动折叠、附件紧凑 chip、steer 可用不挂只读横幅、工具/工具结果折进默认折叠过程组、
 * 工具摘要失败/耗时/兜底、空/越界入参不抛。
 * 四条阴性控制用例名即判据：`首条任务默认展开必红` / `没有收起入口必红` /
 * `若steer可用仍挂只读横幅必红` / `若工具输出平铺成顶层必红`。
 */
class SubagentPanelTest {

    private fun taskText(lines: Int = 12): String =
        (1..lines).joinToString("\n") { "第 $it 行：附加文档内容 @echo off" }

    @Test
    fun `首条任务默认折叠（有界预览≤2行）`() {
        val task = taskText(20)
        val fold = subagentUserFold(
            role = "user",
            text = task,
            hasAttachments = false,
            isFirstUser = true,
            userExpanded = null,
        )
        assertTrue(fold.collapsible)
        assertTrue(fold.collapsed)
        val lines = fold.preview.split("\n")
        assertTrue("预览不得超过 $SUBAGENT_PREVIEW_MAX_LINES 行，实测 ${lines.size}", lines.size <= SUBAGENT_PREVIEW_MAX_LINES)
        assertTrue("预览字符上界不超过 $SUBAGENT_PREVIEW_MAX_CHARS（视觉行有界）", fold.preview.length <= SUBAGENT_PREVIEW_MAX_CHARS + 1)
        assertTrue("预览必须短于全文", fold.preview.length < task.length)
        assertEquals(ZH_CN.getValue("subagent.expand"), fold.toggleLabel)
        assertEquals(ZH_CN.getValue("subagent.expandTask"), fold.toggleDescription)
    }

    @Test
    fun `展开后返回全文并给收起入口`() {
        val task = taskText(12)
        val fold = subagentUserFold("user", task, hasAttachments = false, isFirstUser = true, userExpanded = true)
        assertTrue(fold.collapsible)
        assertFalse(fold.collapsed)
        assertEquals(task, fold.preview)
        assertEquals(ZH_CN.getValue("subagent.collapse"), fold.toggleLabel)
        assertEquals(ZH_CN.getValue("subagent.collapseTask"), fold.toggleDescription)
    }

    @Test
    fun `点击收起后回到有界预览`() {
        val task = taskText(12)
        val fold = subagentUserFold("user", task, hasAttachments = false, isFirstUser = true, userExpanded = false)
        assertTrue(fold.collapsed)
        assertTrue(fold.preview.split("\n").size <= SUBAGENT_PREVIEW_MAX_LINES)
        assertEquals(ZH_CN.getValue("subagent.expand"), fold.toggleLabel)
        // 用户显式收起非首条消息同样生效；显式展开覆盖首条默认折叠。
        assertTrue(subagentUserCollapsed(isFirstUser = false, userExpanded = false))
        assertFalse(subagentUserCollapsed(isFirstUser = true, userExpanded = true))
        assertFalse(subagentUserCollapsed(isFirstUser = false, userExpanded = null))
    }

    @Test
    fun `非首条短user消息默认展开且无折叠控件`() {
        val messages = listOf(
            ChatMessage(key = 1L, role = "user", text = taskText(20)),
            ChatMessage(key = 2L, role = "assistant", text = "收到"),
            ChatMessage(key = 3L, role = "user", text = "继续"),
        )
        val fold = subagentMessageFold(messages, 2, userExpanded = null)
        assertFalse(fold.collapsible)
        assertFalse(fold.collapsed)
        assertEquals("", fold.toggleLabel)
        assertEquals("", fold.toggleDescription)
    }

    @Test
    fun `非首条长文本或带附件可手动折叠`() {
        val long = "细节：" + "x".repeat(SUBAGENT_COLLAPSE_TEXT_THRESHOLD + 10)
        val defaultFold = subagentUserFold("user", long, hasAttachments = false, isFirstUser = false, userExpanded = null)
        assertTrue(defaultFold.collapsible)
        assertFalse(defaultFold.collapsed)
        assertEquals(ZH_CN.getValue("subagent.collapse"), defaultFold.toggleLabel)
        assertEquals(ZH_CN.getValue("subagent.collapseMessage"), defaultFold.toggleDescription)

        val collapsed = subagentUserFold("user", long, hasAttachments = false, isFirstUser = false, userExpanded = false)
        assertTrue(collapsed.collapsed)
        assertEquals(ZH_CN.getValue("subagent.expand"), collapsed.toggleLabel)
        assertEquals(ZH_CN.getValue("subagent.expandMessage"), collapsed.toggleDescription)

        val attachments = listOf(MessageAttachment(name = "spec.pdf"))
        val attFold = subagentUserFold(
            role = "user",
            text = "看看这个",
            hasAttachments = attachments.isNotEmpty(),
            isFirstUser = false,
            userExpanded = null,
        )
        assertTrue(attFold.collapsible)
        assertFalse(attFold.collapsed)
        assertEquals(ZH_CN.getValue("subagent.collapse"), attFold.toggleLabel)
    }

    @Test
    fun `首条任务默认展开必红`() {
        // 阴性控制：把 subagentUserCollapsed 的 null 分支改回恒 false（首条也默认展开）⇒ 下面两条断言必红。
        val fold = subagentUserFold(
            role = "user",
            text = taskText(12),
            hasAttachments = false,
            isFirstUser = true,
            userExpanded = null,
        )
        assertTrue("首条 user（子代理任务派发）默认必须是折叠态", fold.collapsed)
        assertTrue("未点击时默认态必须是折叠", subagentUserCollapsed(isFirstUser = true, userExpanded = null))
    }

    @Test
    fun `没有收起入口必红`() {
        // 阴性控制：把 toggleLabel/toggleDescription 删成空串，或把 collapsible 判成 false（UI 不挂控件）⇒ 必红。
        val expanded = subagentUserFold("user", taskText(12), hasAttachments = false, isFirstUser = true, userExpanded = true)
        assertTrue(expanded.collapsible)
        assertEquals(ZH_CN.getValue("subagent.collapse"), expanded.toggleLabel)
        assertEquals(ZH_CN.getValue("subagent.collapseTask"), expanded.toggleDescription)

        val collapsed = subagentUserFold("user", taskText(12), hasAttachments = false, isFirstUser = true, userExpanded = false)
        assertTrue(collapsed.collapsible)
        assertEquals(ZH_CN.getValue("subagent.expand"), collapsed.toggleLabel)
        assertEquals(ZH_CN.getValue("subagent.expandTask"), collapsed.toggleDescription)

        val longNonFirst = subagentUserFold(
            role = "user",
            text = "y".repeat(500),
            hasAttachments = false,
            isFirstUser = false,
            userExpanded = true,
        )
        assertTrue(longNonFirst.collapsible)
        assertEquals(ZH_CN.getValue("subagent.collapse"), longNonFirst.toggleLabel)
        assertEquals(ZH_CN.getValue("subagent.collapseMessage"), longNonFirst.toggleDescription)
    }

    @Test
    fun `首条短任务不画无效展开控件`() {
        val fold = subagentUserFold("user", "短任务", hasAttachments = false, isFirstUser = true, userExpanded = null)
        assertFalse("短首条任务预览等于全文，不该挂展开/收起控件", fold.collapsible)
        assertFalse(fold.collapsed)
        assertEquals("", fold.toggleLabel)
    }

    @Test
    fun `非user消息不参与折叠`() {
        val messages = listOf(
            ChatMessage(key = 1L, role = "user", text = "任务"),
            ChatMessage(key = 2L, role = "assistant", text = "**粗体**"),
            ChatMessage(key = 3L, role = "tool", text = "```\nls\n```"),
            ChatMessage(key = 4L, role = "toolResult", text = "- a\n- b"),
        )
        for (i in 1..3) {
            val fold = subagentMessageFold(messages, i, userExpanded = null)
            assertFalse("第 $i 条不是 user，不该折叠", fold.collapsible)
            assertEquals("", fold.preview)
            assertEquals("", fold.toggleLabel)
        }
    }

    @Test
    fun `首条user不在第0条时仍按首条判定`() {
        val messages = listOf(
            ChatMessage(key = 1L, role = "toolResult", text = "前置上下文"),
            ChatMessage(key = 2L, role = "user", text = taskText(6)),
            ChatMessage(key = 3L, role = "user", text = "第二条"),
        )
        assertEquals(1, subagentFirstUserIndex(messages))
        assertTrue(subagentMessageFold(messages, 1, userExpanded = null).collapsed)
        assertFalse(subagentMessageFold(messages, 2, userExpanded = null).collapsible)
        assertEquals(-1, subagentFirstUserIndex(listOf(ChatMessage(key = 1L, role = "assistant", text = "x"))))
    }

    @Test
    fun `折叠预览截断行数与字符并带省略号`() {
        val manyLines = (1..9).joinToString("\n") { "line $it" }
        val byLines = subagentFoldPreview(manyLines)
        assertEquals(SUBAGENT_PREVIEW_MAX_LINES, byLines.split("\n").size)
        assertTrue(byLines.endsWith("…"))

        val oneHugeLine = "z".repeat(SUBAGENT_PREVIEW_MAX_CHARS + 50)
        val byChars = subagentFoldPreview(oneHugeLine)
        assertEquals(1, byChars.split("\n").size)
        assertEquals(SUBAGENT_PREVIEW_MAX_CHARS + 1, byChars.length)
        assertTrue(byChars.endsWith("…"))

        val short = "短文本"
        assertEquals(short, subagentFoldPreview(short))
        assertEquals("", subagentFoldPreview("   \n  "))
    }

    @Test
    fun `附件渲染为紧凑chip且折叠态有界`() {
        val attachments = listOf(
            MessageAttachment(name = "需求.md", isImage = false),
            MessageAttachment(name = "", isImage = true),
            MessageAttachment(name = "设计稿.png", isImage = true),
            MessageAttachment(name = "契约.pdf", hubPath = "/tmp/契约.pdf"),
        )
        val chips = subagentAttachmentChips(attachments)
        assertEquals(4, chips.size)
        assertEquals(ZH_CN.getValue("subagent.attachmentDoc"), chips[0].kind)
        assertEquals("需求.md", chips[0].label)
        assertEquals(ZH_CN.getValue("subagent.attachmentImage"), chips[1].kind)
        assertEquals(ZH_CN.getValue("subagent.attachmentFallback"), chips[1].label)
        assertEquals(ZH_CN.getValue("subagent.attachmentImage"), chips[2].kind)

        assertEquals(SUBAGENT_COLLAPSED_ATTACHMENT_ROWS, subagentVisibleAttachments(attachments, collapsed = true).size)
        assertEquals(4, subagentVisibleAttachments(attachments, collapsed = false).size)
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.attachments", "n" to 4) +
                Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.attachmentsImages", "n" to 2) +
                Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.attachmentsDocs", "n" to 2),
            subagentAttachmentSummary(attachments),
        )
        assertEquals("", subagentAttachmentSummary(emptyList()))
    }

    @Test
    fun `空或越界入参不抛`() {
        val empty = subagentMessageFold(emptyList(), 0, userExpanded = null)
        assertFalse(empty.collapsible)
        assertEquals("", empty.toggleLabel)
        assertEquals(-1, subagentFirstUserIndex(emptyList()))

        val out = subagentMessageFold(listOf(ChatMessage(key = 1L, role = "user", text = "a")), 5, userExpanded = null)
        assertFalse(out.collapsible)
        assertFalse(subagentUserLongText(""))
    }

    @Test
    fun `首条任务折叠预览收紧到两行`() {
        assertEquals(2, SUBAGENT_PREVIEW_MAX_LINES)
        assertTrue(SUBAGENT_PREVIEW_MAX_CHARS <= 120)
        val preview = subagentFoldPreview(taskText(10))
        assertEquals(2, preview.split("\n").size)
        assertTrue(preview.endsWith("…"))
    }

    @Test
    fun `若steer可用仍挂只读横幅必红`() {
        // 阴性控制：把 subagentChildNote 改回无条件返回 note（或 UI 改回直接画 view.note）⇒ 第一条断言必红。
        assertEquals("", subagentChildNote(SUBAGENT_READ_ONLY_NOTE, steerAvailable = true))
        assertEquals(SUBAGENT_READ_ONLY_NOTE, subagentChildNote(SUBAGENT_READ_ONLY_NOTE, steerAvailable = false))
        assertEquals("", subagentChildNote("", steerAvailable = false))
        // 旧判据与常量保留（check-ui #73 锚点不删）：readOnly 缺省/true 仍给原提示，false 空串。
        assertEquals(ZH_CN.getValue("subagent.readOnlyNote"), SUBAGENT_READ_ONLY_NOTE)
        assertEquals(SUBAGENT_READ_ONLY_NOTE, subagentReadOnlyNote(readOnly = null))
        assertEquals("", subagentReadOnlyNote(readOnly = false))
    }

    @Test
    fun `若工具输出平铺成顶层必红`() {
        // 阴性控制：把 subagentDisplayItems 改回直返原消息平铺（或让 buildDisplayItems 不再分组）⇒ 必红。
        val messages = listOf(
            ChatMessage(key = 1L, role = "user", text = "任务"),
            ChatMessage(key = 2L, role = "tool", text = "ls 输出\n第二行", toolName = "bash", toolDone = true, durationMs = 2400L),
            ChatMessage(key = 3L, role = "toolResult", text = "失败输出", toolName = "bash", isError = true, toolDone = true),
            ChatMessage(key = 4L, role = "assistant", text = "PLAN 正文"),
        )
        val items = subagentDisplayItems(messages)
        val singles = items.filterIsInstance<DisplayItem.Single>().map { it.msg }
        val groups = items.filterIsInstance<DisplayItem.Process>().map { it.group }
        assertEquals(listOf("user", "assistant"), singles.map { it.role })
        assertTrue("工具/工具结果不得平铺成顶层 Single", singles.none { it.role == "tool" || it.role == "toolResult" })
        assertEquals(1, groups.size)
        assertEquals(1, groups[0].toolCount)
        assertEquals(listOf("tool", "toolResult"), groups[0].messages.map { it.role })
        assertEquals(listOf(2L, 3L), groups[0].messages.map { it.key })
        // 过程组默认折叠，用户显式点开才展开（UI 消费同一纯函数）。
        assertTrue(subagentProcessCollapsed(null))
        assertFalse(subagentProcessCollapsed(true))
        assertTrue(subagentProcessCollapsed(false))
    }

    @Test
    fun `仅思考assistant进过程组不丢`() {
        val messages = listOf(
            ChatMessage(key = 1L, role = "user", text = "任务"),
            ChatMessage(key = 2L, role = "assistant", reasoning = "先看目录"),
            ChatMessage(key = 3L, role = "assistant", text = "结论"),
            ChatMessage(key = 4L, role = "assistant", text = "带思考的正文", reasoning = "再核对"),
        )
        val items = subagentDisplayItems(messages)
        val singles = items.filterIsInstance<DisplayItem.Single>().map { it.msg }
        val groups = items.filterIsInstance<DisplayItem.Process>().map { it.group }
        assertEquals(listOf(1L, 3L, 4L), singles.map { it.key })
        assertEquals(2, groups.size)
        assertEquals("先看目录", groups[0].messages.single().reasoning)
        assertEquals(1, groups[0].reasoningCount)
        assertEquals("再核对", groups[1].messages.single().reasoning)
        assertEquals(1, groups[1].reasoningCount)
    }

    @Test
    fun `空或纯user不出空过程组`() {
        assertTrue(subagentDisplayItems(emptyList()).isEmpty())
        val onlyUser = subagentDisplayItems(listOf(ChatMessage(key = 1L, role = "user", text = "任务")))
        assertEquals(listOf(1L), onlyUser.filterIsInstance<DisplayItem.Single>().map { it.msg.key })
        assertTrue(onlyUser.none { it is DisplayItem.Process })
    }

    @Test
    fun `工具摘要失败耗时与兜底`() {
        val failed = subagentToolSummary(
            ChatMessage(
                key = 1L,
                role = "tool",
                text = "\n  ls: cannot access\n更多输出",
                toolDone = true,
                isError = true,
                durationMs = 2400L,
            )
        )
        assertEquals("tool", failed.name)
        assertEquals(ZH_CN.getValue("subagent.tool.failed"), failed.state)
        assertEquals("2.4s", failed.duration)
        assertEquals("ls: cannot access", failed.detail)
        assertTrue(failed.isError)

        val ok = subagentToolSummary(
            ChatMessage(
                key = 2L,
                role = "tool",
                text = "done\nline2",
                toolName = " bash ",
                toolDone = true,
                durationMs = 45L,
            )
        )
        assertEquals("bash", ok.name)
        assertEquals(ZH_CN.getValue("subagent.tool.done"), ok.state)
        assertEquals("45ms", ok.duration)
        assertEquals("done", ok.detail)
        assertFalse(ok.isError)

        val running = subagentToolSummary(ChatMessage(key = 3L, role = "tool", toolName = null, toolDone = false))
        assertEquals("tool", running.name)
        assertEquals(ZH_CN.getValue("subagent.tool.running"), running.state)
        assertEquals("", running.duration)
        assertEquals("", running.detail)
    }

    // ---------- dispatch-r15 A-SUB：只读交互对齐的纯函数判据（审计 §4 T4） ----------

    @Test
    fun `复制菜单：非空文本只给复制全文 空文本不给菜单`() {
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        val actions = subagentCopyMenuActions("正文内容")
        assertEquals(listOf(ZH_CN.getValue("subagent.copyAll")), actions)
        assertEquals("只读菜单只准有「复制全文」一项", 1, actions.size)
        assertTrue("空文本必须不给菜单", subagentCopyMenuActions("").isEmpty())
        assertTrue("空白文本同样不给菜单", subagentCopyMenuActions("  \n  ").isEmpty())
    }

    @Test
    fun `阴性控制_复制菜单空文本也给项必红`() {
        // 旧形状/坏样本：空文本也返回菜单项（或混入编辑/分叉）⇒ 必红
        assertTrue(subagentCopyMenuActions("").isEmpty())
        assertEquals(listOf(ZH_CN.getValue("subagent.copyAll")), subagentCopyMenuActions("要有正文"))
    }

    @Test
    fun `附件点击去向：与主会话 messageAttachmentTap 逐条一致`() {
        val image = MessageAttachment(name = "a.png", uri = "content://img", isImage = true)
        assertEquals(AttachmentTapAction.PREVIEW_IMAGE, subagentAttachmentTap(image))
        val docWithHub = MessageAttachment(name = "契约.pdf", hubPath = "/tmp/契约.pdf")
        assertEquals(AttachmentTapAction.DOWNLOAD_SHEET, subagentAttachmentTap(docWithHub))
        val localDoc = MessageAttachment(name = "notes.md", uri = "content://doc")
        assertEquals(AttachmentTapAction.OPEN_LOCAL, subagentAttachmentTap(localDoc))
        val expired = MessageAttachment(name = "old.pdf")
        assertEquals(AttachmentTapAction.EXPIRED, subagentAttachmentTap(expired))
        for (att in listOf(image, docWithHub, localDoc, expired)) {
            assertEquals(messageAttachmentTap(att), subagentAttachmentTap(att))
        }
    }

    @Test
    fun `阴性控制_附件点击另算一套必红`() {
        // 旧形状：子代理 chip 不可点 / 图片被当成下载 / 失效附件无提示 ⇒ 必红
        val image = MessageAttachment(name = "a.png", uri = "content://img", isImage = true)
        assertEquals(AttachmentTapAction.PREVIEW_IMAGE, subagentAttachmentTap(image))
        assertNotEquals(AttachmentTapAction.DOWNLOAD_SHEET, subagentAttachmentTap(image))
        assertEquals(AttachmentTapAction.EXPIRED, subagentAttachmentTap(MessageAttachment(name = "old.pdf")))
    }

    @Test
    fun `错误横幅：保留正文 空正文404友好 其它带原因`() {
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.child.loadFailed", "message" to "boom"),
            subagentErrorBanner(messagesNonEmpty = true, error = "boom"),
        )
        assertEquals(
            ZH_CN.getValue("subagent.child.notPersisted"),
            subagentErrorBanner(messagesNonEmpty = false, error = "unknown session child-1"),
        )
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.child.loadFailed", "message" to "boom"),
            subagentErrorBanner(messagesNonEmpty = false, error = "boom"),
        )
        assertEquals("", subagentErrorBanner(messagesNonEmpty = true, error = null))
        assertEquals("", subagentErrorBanner(messagesNonEmpty = false, error = "   "))
    }

    @Test
    fun `阴性控制_错误横幅恒返回空串必红`() {
        // 旧形状（E1：error 只在空消息分支显示，已有正文时无提示）⇒ 有正文时横幅为空 ⇒ 必红
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        assertTrue(subagentErrorBanner(messagesNonEmpty = true, error = "中途失败").isNotBlank())
        assertTrue(subagentErrorBanner(messagesNonEmpty = false, error = "unknown session child-1").isNotBlank())
        assertNotEquals(
            subagentErrorBanner(messagesNonEmpty = false, error = "unknown session child-1"),
            subagentErrorBanner(messagesNonEmpty = false, error = "boom"),
        )
    }

    @Test
    fun `过程组在跑自动展开 手动优先 结束后折叠`() {
        assertTrue(subagentProcessActive(userExpanded = null, alive = true))
        assertFalse(subagentProcessActive(userExpanded = null, alive = false))
        assertFalse(subagentProcessActive(userExpanded = false, alive = true))
        assertTrue(subagentProcessActive(userExpanded = true, alive = false))
        // 旧判据保留（alive 缺省 false）：没在跑时仍是默认折叠
        assertTrue(subagentProcessCollapsed(null))
        assertFalse(subagentProcessCollapsed(null, alive = true))
    }

    @Test
    fun `阴性控制_过程组忽略alive必红`() {
        // 旧形状：subagentProcessCollapsed(userExpanded) = userExpanded != true（永远不自动展开）⇒ 必红
        assertTrue("未手动选择且在跑必须自动展开", subagentProcessActive(null, alive = true))
        assertFalse("未手动选择且在跑不得判成折叠", subagentProcessCollapsed(null, alive = true))
    }

    @Test
    fun `贴底跟随可见性：离开贴底且往下滚给最新 其余不给`() {
        val down = JumpDirection.TowardNewer
        assertTrue(subagentFollowVisible(following = false, atBottom = false, direction = down))
        assertFalse(subagentFollowVisible(following = true, atBottom = false, direction = down))
        assertFalse(subagentFollowVisible(following = false, atBottom = true, direction = down))
        assertFalse(subagentFollowVisible(following = true, atBottom = true, direction = down))
        // 往上滚 / 没滚过 ⇒ 不给「↓ 最新」（方向口径）
        assertFalse(subagentFollowVisible(following = false, atBottom = false, direction = JumpDirection.TowardOlder))
        assertFalse(subagentFollowVisible(following = false, atBottom = false, direction = JumpDirection.None))
    }

    @Test
    fun `阴性控制_贴底跟随恒false必红`() {
        assertTrue(
            "离开贴底且往下滚必须给「↓ 最新」入口",
            subagentFollowVisible(following = false, atBottom = false, direction = JumpDirection.TowardNewer),
        )
        // 委托主会话判据：与 jumpControlsVisibility 的 showLatest 逐条一致
        for (f in listOf(true, false)) {
            for (b in listOf(true, false)) {
                for (d in JumpDirection.values()) {
                    assertEquals(
                        jumpControlsVisibility(following = f, atBottom = b, direction = d).showLatest,
                        subagentFollowVisible(f, b, d),
                    )
                }
            }
        }
    }
}
