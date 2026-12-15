package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * android-subagent-panel-r1 P2：子代理只读页折叠判据（[SubagentPanel.kt] 纯函数）。
 *
 * 覆盖：首条 user（子代理任务派发）默认折叠 + 有界预览、用户展开/收起、非首条默认展开、
 * 长文本/带附件可手动折叠、附件紧凑 chip、空/越界入参不抛。
 * 两条阴性控制用例名即判据：`首条任务默认展开必红` / `没有收起入口必红`。
 */
class SubagentPanelTest {

    private fun taskText(lines: Int = 12): String =
        (1..lines).joinToString("\n") { "第 $it 行：附加文档内容 @echo off" }

    @Test
    fun `首条任务默认折叠（有界预览≤4行）`() {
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
        assertEquals("展开", fold.toggleLabel)
        assertEquals("展开子代理任务", fold.toggleDescription)
    }

    @Test
    fun `展开后返回全文并给收起入口`() {
        val task = taskText(12)
        val fold = subagentUserFold("user", task, hasAttachments = false, isFirstUser = true, userExpanded = true)
        assertTrue(fold.collapsible)
        assertFalse(fold.collapsed)
        assertEquals(task, fold.preview)
        assertEquals("收起", fold.toggleLabel)
        assertEquals("收起子代理任务", fold.toggleDescription)
    }

    @Test
    fun `点击收起后回到有界预览`() {
        val task = taskText(12)
        val fold = subagentUserFold("user", task, hasAttachments = false, isFirstUser = true, userExpanded = false)
        assertTrue(fold.collapsed)
        assertTrue(fold.preview.split("\n").size <= SUBAGENT_PREVIEW_MAX_LINES)
        assertEquals("展开", fold.toggleLabel)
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
        assertEquals("收起", defaultFold.toggleLabel)
        assertEquals("收起这条消息", defaultFold.toggleDescription)

        val collapsed = subagentUserFold("user", long, hasAttachments = false, isFirstUser = false, userExpanded = false)
        assertTrue(collapsed.collapsed)
        assertEquals("展开", collapsed.toggleLabel)
        assertEquals("展开这条消息", collapsed.toggleDescription)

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
        assertEquals("收起", attFold.toggleLabel)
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
        assertEquals("收起", expanded.toggleLabel)
        assertEquals("收起子代理任务", expanded.toggleDescription)

        val collapsed = subagentUserFold("user", taskText(12), hasAttachments = false, isFirstUser = true, userExpanded = false)
        assertTrue(collapsed.collapsible)
        assertEquals("展开", collapsed.toggleLabel)
        assertEquals("展开子代理任务", collapsed.toggleDescription)

        val longNonFirst = subagentUserFold(
            role = "user",
            text = "y".repeat(500),
            hasAttachments = false,
            isFirstUser = false,
            userExpanded = true,
        )
        assertTrue(longNonFirst.collapsible)
        assertEquals("收起", longNonFirst.toggleLabel)
        assertEquals("收起这条消息", longNonFirst.toggleDescription)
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
        assertEquals("文档", chips[0].kind)
        assertEquals("需求.md", chips[0].label)
        assertEquals("图片", chips[1].kind)
        assertEquals("附件", chips[1].label)
        assertEquals("图片", chips[2].kind)

        assertEquals(SUBAGENT_COLLAPSED_ATTACHMENT_ROWS, subagentVisibleAttachments(attachments, collapsed = true).size)
        assertEquals(4, subagentVisibleAttachments(attachments, collapsed = false).size)
        assertEquals("附件 4 个 · 图片 2 · 文档 2", subagentAttachmentSummary(attachments))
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
}
