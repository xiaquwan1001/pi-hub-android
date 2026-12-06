package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 会话标题回退链单测（PLAN ui-r10 F2）：`name → preview → "新会话"`。
 * 纯 Kotlin getter，不依赖 Android 运行时，直接跑 `gradlew :app:testDebugUnitTest`。
 */
class SessionTitleTest {

    private fun session(name: String? = null, preview: String? = null, id: String = "3f2a9c1e-7b4d-4a55-9c8e-1d2b3a4c5d6e") =
        SessionItem(
            id = id,
            name = name,
            preview = preview,
            cwd = "/tmp/demo",
            model = null,
            updatedAt = "2026-12-06T10:00:00Z",
            createdAt = "2026-12-06T09:00:00Z",
            live = false,
            status = null,
        )

    @Test
    fun nameWins() {
        assertEquals("发布计划", session(name = "发布计划", preview = "帮我看下发布计划").title)
    }

    @Test
    fun blankNameFallsBackToPreview() {
        assertEquals("帮我改一下排序", session(name = "   ", preview = "帮我改一下排序").title)
    }

    @Test
    fun previewFirstLineOnly() {
        assertEquals("第一行问题", session(preview = "第一行问题\n第二行补充\n第三行").title)
    }

    @Test
    fun emptyPreviewIsNewSessionNotRawId() {
        val title = session(preview = null).title
        assertEquals("新会话", title)
        assertFalse("标题里不能出现裸会话 id", title.contains("3f2a9c1e"))
    }

    @Test
    fun whitespacePreviewIsNewSession() {
        assertEquals("新会话", session(preview = "\n  \n").title)
    }

    @Test
    fun longPreviewIsTruncatedWithEllipsis() {
        val text = "0123456789".repeat(5) // 50 字符
        val title = session(preview = text).title
        assertEquals(41, title.length) // 40 字符 + "…"
        assertEquals(text.take(40) + "…", title)
        assertTrue(title.endsWith("…"))
    }

    @Test
    fun exactlyFortyCharsIsNotTruncated() {
        val text = "0123456789".repeat(4) // 40 字符
        assertEquals(text, session(preview = text).title)
    }

    @Test
    fun multilineNameUsesFirstTrimmedLine() {
        assertEquals("标题行", session(name = "  标题行  \n副标题").title)
    }

    @Test
    fun bothEmptyUsesNewSession() {
        assertEquals("新会话", session(name = "", preview = "").title)
    }
}
