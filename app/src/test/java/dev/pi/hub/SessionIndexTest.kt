package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 会话索引信息纯函数单测（会话行 ⋮「复制会话索引信息」）。
 * 与 web `pi-hub-server/test/web-model.mjs` 的 `sessionResumeInfoText` 段吃同一组输入、
 * 钉同一份逐字输出（web `model-format.js` 是文本真源；这里照抄口径防两端漂移）。
 */
class SessionIndexTest {

    @Test
    fun `完整会话索引正文与 web 逐字同文`() {
        val text = sessionResumeInfoText(
            SessionIndexInfo(
                id = "3aa59bb2-f989-423d-9969-fd66996988ac",
                title = "有agent建议我们的工作进度、待办…\n补充",
                cwd = "/home/xuqianhui",
            ),
        )
        val expected = listOf(
            "To resume this session:",
            "pi --session 3aa59bb2-f989-423d-9969-fd66996988ac",
            "title: 有agent建议我们的工作进度、待办… 补充",
            "cwd: /home/xuqianhui",
        ).joinToString("\n")
        assertEquals(expected, text)
    }

    @Test
    fun `缺字段整行省略且无 id 不产 resume 命令`() {
        val minimal = sessionResumeInfoText(SessionIndexInfo(id = "s-1"))
        assertEquals("To resume this session:\npi --session s-1", minimal)
        assertEquals("To resume this session:", sessionResumeInfoText(SessionIndexInfo()))
        val omitted = sessionResumeInfoText(SessionIndexInfo(id = "s-1", title = "  ", cwd = " "))
        assertFalse(omitted.contains("title:"))
        assertFalse(omitted.contains("cwd:"))
    }

    @Test
    fun `标题空白压平成单行 + cwd 去首尾空白`() {
        val text = sessionResumeInfoText(
            SessionIndexInfo(id = "s-2", title = "  a\n\t b\u00A0c  ", cwd = "  /tmp/x  "),
        )
        assertTrue(text, text.contains("title: a b c"))
        assertTrue(text, text.contains("cwd: /tmp/x"))
    }
}
