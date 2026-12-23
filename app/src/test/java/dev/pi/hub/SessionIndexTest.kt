package dev.pi.hub

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 会话索引信息纯函数单测（会话行 ⋮「复制会话索引信息」）。
 * 与 web `pi-hub-server/test/web-model.mjs` 的 `sessionAgeLabel` / `sessionResumeInfoText` 段吃同一组输入、
 * 钉同一份逐字输出（web `model-format.js` 是文本真源；这里照抄口径防两端漂移）。
 */
class SessionIndexTest {

    private val resumeNow = Instant.parse("2026-12-23T09:00:00.000Z").toEpochMilli()

    @Test
    fun `年龄档位与 web 及 pi TUI 同口径`() {
        val cases = listOf(
            "now" to 0L,
            "5m" to 5 * 60000L,
            "13h" to 13 * 3600000L,
            "3d" to 3 * 86400000L,
            "2w" to 14 * 86400000L,
            "2mo" to 60 * 86400000L,
            "1y" to 400 * 86400000L,
        )
        for ((want, ago) in cases) {
            val iso = Instant.ofEpochMilli(resumeNow - ago).toString()
            assertEquals("年龄档位 $want", want, sessionAgeLabel(iso, resumeNow))
        }
    }

    @Test
    fun `非法或空时间返回空年龄`() {
        assertEquals("", sessionAgeLabel("", resumeNow))
        assertEquals("", sessionAgeLabel(null, resumeNow))
        assertEquals("", sessionAgeLabel("not-a-date", resumeNow))
        assertEquals("", sessionAgeLabel("   ", resumeNow))
    }

    @Test
    fun `完整会话索引正文与 web 逐字同文`() {
        val text = sessionResumeInfoText(
            SessionIndexInfo(
                id = "3aa59bb2-f989-423d-9969-fd66996988ac",
                title = "有agent建议我们的工作进度、待办…\n补充",
                cwd = "/home/xuqianhui",
                file = "/home/xuqianhui/.pi/agent/sessions/--home-xuqianhui--/x_3aa59bb2-f989-423d-9969-fd66996988ac.jsonl",
                messages = 17,
                model = SessionIndexModel.Text("ustc-dsf"),
                updatedAt = "2026-12-22T20:00:00.000Z",
            ),
            resumeNow,
        )
        val expected = listOf(
            "To resume this session:",
            "pi --session 3aa59bb2-f989-423d-9969-fd66996988ac",
            "",
            "session: 3aa59bb2-f989-423d-9969-fd66996988ac",
            "title: 有agent建议我们的工作进度、待办… 补充",
            "cwd: /home/xuqianhui",
            "file: /home/xuqianhui/.pi/agent/sessions/--home-xuqianhui--/x_3aa59bb2-f989-423d-9969-fd66996988ac.jsonl",
            "messages: 17",
            "model: ustc-dsf",
            "updated: 2026-12-22T20:00:00.000Z (13h)",
        ).joinToString("\n")
        assertEquals(expected, text)
    }

    @Test
    fun `缺字段整行省略且无 id 不产 resume 命令`() {
        val minimal = sessionResumeInfoText(SessionIndexInfo(id = "s-1"), resumeNow)
        assertEquals("To resume this session:\npi --session s-1\n\nsession: s-1", minimal)
        assertEquals("To resume this session:", sessionResumeInfoText(SessionIndexInfo(), resumeNow))
        val omitted = sessionResumeInfoText(
            SessionIndexInfo(id = "s-1", title = "  ", cwd = " ", file = "", model = null, updatedAt = ""),
            resumeNow,
        )
        assertFalse(omitted.contains("title:"))
        assertFalse(omitted.contains("cwd:"))
        assertFalse(omitted.contains("file:"))
        assertFalse(omitted.contains("messages:"))
        assertFalse(omitted.contains("model:"))
        assertFalse(omitted.contains("updated:"))
    }

    @Test
    fun `messages 校验：null 省略、0 保留、负数归零`() {
        assertFalse(sessionResumeInfoText(SessionIndexInfo(id = "s-1", messages = null), resumeNow).contains("messages:"))
        assertTrue(sessionResumeInfoText(SessionIndexInfo(id = "s-1", messages = 0), resumeNow).contains("messages: 0"))
        assertTrue(sessionResumeInfoText(SessionIndexInfo(id = "s-1", messages = -3), resumeNow).contains("messages: 0"))
    }

    @Test
    fun `model 兼容字符串与对象（provider 加 id）`() {
        assertEquals("ustc-dsf", sessionModelLabel(SessionIndexModel.Text("  ustc-dsf  ")))
        assertEquals("anthropic/claude-x", sessionModelLabel(SessionIndexModel.ProviderId("anthropic", "claude-x")))
        assertEquals("claude-x", sessionModelLabel(SessionIndexModel.ProviderId("", "claude-x")))
        assertEquals("anthropic", sessionModelLabel(SessionIndexModel.ProviderId("anthropic", null)))
        assertEquals("", sessionModelLabel(SessionIndexModel.ProviderId(null, null)))
        assertEquals("", sessionModelLabel(null))
        val objectText = sessionResumeInfoText(
            SessionIndexInfo(id = "s-3", model = SessionIndexModel.ProviderId("anthropic", "claude-x")),
            resumeNow,
        )
        assertTrue(objectText.contains("model: anthropic/claude-x"))
    }

    @Test
    fun `标题空白压平成单行 + Windows 路径原样保留 + 非法 updated 只出时间`() {
        val windowsPath = "C:\\Users\\a b\\sessions\\x_3aa59bb2-f989-423d-9969-fd66996988ac.jsonl"
        val text = sessionResumeInfoText(
            SessionIndexInfo(
                id = "s-2",
                title = "  a\n\t b\u00A0c  ",
                cwd = "  /tmp/x  ",
                file = windowsPath,
                messages = 0,
                updatedAt = "bad-iso",
            ),
            resumeNow,
        )
        assertTrue(text, text.contains("title: a b c"))
        assertTrue(text, text.contains("cwd: /tmp/x"))
        assertTrue(text, text.contains("file: $windowsPath"))
        assertTrue(text, text.contains("messages: 0"))
        assertTrue(text, text.contains("updated: bad-iso"))
        assertFalse(text, text.contains("bad-iso ("))
    }
}
