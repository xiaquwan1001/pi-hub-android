package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-26（U12=A）：单轮分享 markdown（与多选轮次分享逐字同格式）。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/share-turn.json`
 * （`share-turn-assistant` / `share-turn-user` / `share-turn-empty`）；
 * 坏样本：`pending/bad-samples.json#bad-share-turn-raw-prefix`。
 */
class ShareTurnTest {

    @Test
    fun `share-turn-assistant：助手轮带 **pi** 前缀`() {
        assertEquals("**pi**: 你好", shareTurnMarkdown(role = "assistant", text = "你好"))
    }

    @Test
    fun `share-turn-user：用户轮带 **你** 前缀（locale 文案）`() {
        assertEquals("**你**: 问题", shareTurnMarkdown(role = "user", text = "问题"))
    }

    @Test
    fun `share-turn-empty：空正文不导出`() {
        assertEquals("", shareTurnMarkdown(role = "assistant", text = "   "))
        assertEquals("", shareTurnMarkdown(role = "user", text = ""))
    }

    @Test
    fun `坏样本 bad-share-turn-raw-prefix：缺 **pi** 前缀（与多选分享不同格式）必须红`() {
        val out = shareTurnMarkdown(role = "assistant", text = "你好")
        assertFalse("裸正文缺前缀", out == "你好")
        assertEquals("**pi**: 你好", out)
    }

    @Test
    fun `工具轮折叠成一行，其它角色跳过`() {
        assertEquals("- 工具: bash", shareTurnMarkdown(role = "tool", text = "raw", toolName = "bash"))
        assertEquals("- 工具: tool", shareTurnMarkdown(role = "tool", text = "raw"))
        assertEquals("", shareTurnMarkdown(role = "system", text = "x"))
    }

    @Test
    fun `正文首尾空白剪掉（与多选分享同口径）`() {
        assertEquals("**pi**: 你好", shareTurnMarkdown(role = "assistant", text = "  你好\n"))
    }

    @Test
    fun `shareLineFor user 必须拼上正文（youPrefix + trimmedText）`() {
        assertEquals("**你**: 问题", shareLineFor(ChatMessage(1, "user", "  问题 \n")))
        assertNull("空白 user 跳过", shareLineFor(ChatMessage(2, "user", "   \n")))
    }

    @Test
    fun `shareLineFor assistant 保持 pi 前缀，未知角色跳过`() {
        assertEquals("**pi**: 好的", shareLineFor(ChatMessage(1, "assistant", " 好的\n")))
        assertNull(shareLineFor(ChatMessage(2, "assistant", "   ")))
        assertNull(shareLineFor(ChatMessage(3, "toolResult", "原始输出")))
        assertNull(shareLineFor(ChatMessage(4, "system", "sys")))
    }

    @Test
    fun `shareLineFor tool 有 toolArgs 出摘要，无 args 回落名字占位`() {
        assertEquals(
            "- 工具: bash — ls -la",
            shareLineFor(ChatMessage(1, "tool", toolName = "bash", toolArgs = "ls -la")),
        )
        assertEquals("- 工具: bash", shareLineFor(ChatMessage(2, "tool", toolName = "bash")))
        assertEquals("- 工具: bash", shareLineFor(ChatMessage(3, "tool", toolName = "bash", toolArgs = "  \n ")))
        assertEquals("- 工具: tool", shareLineFor(ChatMessage(4, "tool", toolName = "  ")))
        assertEquals("- 工具: tool — echo hi", shareLineFor(ChatMessage(5, "tool", toolArgs = "echo hi")))
    }

    @Test
    fun `shareToolSummary 取首个非空行、折叠空白、超长截断加省略号、空回 null`() {
        assertNull(shareToolSummary(null))
        assertNull(shareToolSummary("  \n\t "))
        assertEquals("ls -la", shareToolSummary("\n  ls   -la \nsecond line"))
        assertEquals("echo hi", shareToolSummary("\t echo\thi\t"))
        val long = "x".repeat(100)
        val cut = shareToolSummary(long)
        assertEquals(81, cut?.length)
        assertTrue(cut!!.endsWith("…"))
        assertTrue(cut.startsWith("x".repeat(80)))
        assertEquals("abcde…", shareToolSummary("abcdefgh", maxChars = 5))
        assertEquals("abcde", shareToolSummary("abcde", maxChars = 5))
    }

    @Test
    fun `shareHeadingTitle trim、取首行、去前导 # 及空白`() {
        assertEquals("检查我们下游改动", shareHeadingTitle("# 检查我们下游改动"))
        assertEquals("标题", shareHeadingTitle("  ##   标题 \n第二行"))
        assertEquals("第一行", shareHeadingTitle("第一行\n第二行"))
        assertEquals("", shareHeadingTitle("  \n "))
        assertEquals("", shareHeadingTitle("###"))
    }

    @Test
    fun `buildTurnShareMarkdown 用户正文出现、标题只出现一次且清前导 #、header 后有换行`() {
        val messages = listOf(
            ChatMessage(1, "user", "先看下游改动"),
            ChatMessage(2, "assistant", "好的"),
        )
        val out = buildTurnShareMarkdown("# 检查我们下游改动", messages, setOf(1L))
        assertEquals("# 检查我们下游改动 摘录\n\n**你**: 先看下游改动\n\n**pi**: 好的\n\n", out)
        assertEquals(1, Regex("检查我们下游改动").findAll(out).count())
        assertFalse("不再出现 # # 双标题", out.startsWith("# #"))
        assertFalse("标题后必须有换行", out.startsWith("# 检查我们下游改动 摘录**"))
    }

    @Test
    fun `buildTurnShareMarkdown 工具摘要、无 args 回落、多轮顺序与空文本跳过`() {
        val messages = listOf(
            ChatMessage(1, "user", "第一轮问题"),
            ChatMessage(2, "assistant", "第一轮回答"),
            ChatMessage(3, "tool", toolName = "bash", toolArgs = "git   status\nignored"),
            ChatMessage(4, "toolResult", "输出不入分享"),
            ChatMessage(5, "user", "   "),
            ChatMessage(6, "assistant", "空白轮助手"),
            ChatMessage(10, "user", "第二轮问题"),
            ChatMessage(11, "tool", toolName = "  "),
            ChatMessage(12, "system", "sys"),
        )
        val out = buildTurnShareMarkdown("会话标题", messages, setOf(1L, 10L))
        assertEquals(
            "# 会话标题 摘录\n\n" +
                "**你**: 第一轮问题\n\n" +
                "**pi**: 第一轮回答\n\n" +
                "- 工具: bash — git status\n\n" +
                "**你**: 第二轮问题\n\n" +
                "- 工具: tool\n\n",
            out,
        )
        // 未选中的轮（key=5）不出现
        val onlySecond = buildTurnShareMarkdown("会话标题", messages, setOf(10L))
        assertEquals(
            "# 会话标题 摘录\n\n**你**: 第二轮问题\n\n- 工具: tool\n\n",
            onlySecond,
        )
        // 空文本轮只留 header
        val emptyTurn = buildTurnShareMarkdown("会话标题", listOf(ChatMessage(9, "user", "  "), ChatMessage(10, "assistant", "  ")), setOf(9L))
        assertEquals("# 会话标题 摘录\n\n", emptyTurn)
    }
}
