package dev.pi.hub.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** 分享文件名消毒（防目录穿越/非法字符）的纯函数判据。 */
class ShareOutTest {

    @Test
    fun `正常文件名保留`() {
        assertEquals("pi-hub-share.md", sanitizeShareFileName("pi-hub-share.md"))
        assertEquals("会话-2026.md", sanitizeShareFileName("会话-2026.md"))
    }

    @Test
    fun `路径分隔与穿越被压平到末段或回落默认名`() {
        assertEquals("evil.md", sanitizeShareFileName("../../etc/evil.md"))
        assertEquals("share.md", sanitizeShareFileName("../.."))
        assertEquals("share.md", sanitizeShareFileName("..."))
        assertEquals("share.md", sanitizeShareFileName("   "))
        assertEquals("share.md", sanitizeShareFileName(""))
    }

    @Test
    fun `反斜杠与非法字符被剥掉且长度受限`() {
        assertEquals("b.md", sanitizeShareFileName("a\\b.md"))
        assertEquals("abcd.md", sanitizeShareFileName("a<b>c|d?.md"))
        val long = "a".repeat(200) + ".md"
        val out = sanitizeShareFileName(long)
        assertEquals(80, out.length)
        assertFalse(out.contains("/"))
        assertFalse(out.contains("\\"))
    }

    @Test
    fun `结果不以点开头`() {
        assertEquals("hidden.md", sanitizeShareFileName(".hidden.md"))
    }
}
