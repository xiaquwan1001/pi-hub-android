package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * dual-client-align-r2 B-26（U12=A）：单轮分享 markdown（与多选轮次分享逐字同格式）。
 *
 * 夹具真源：`.pi/plans/cross-platform/fixtures/intents/pending/share-turn.json`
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
}
