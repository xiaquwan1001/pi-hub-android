package dev.pi.hub.shell

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `shareFile` 分享桥纯逻辑判据：MIME 白名单 / base64 解码与大小上限 / 文件名消毒与兜底。
 * 安全口径：非法 MIME、空/非法/超限 base64 必须返回 null（桥层随之返回 false，不弹面板）。
 */
class ShareFileTest {

    private val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val pngBase64 = Base64.getEncoder().encodeToString(pngBytes)

    @Test
    fun `白名单 MIME 归一化通过且去参数转小写`() {
        assertEquals("image/png", normalizeShareMime("image/png"))
        assertEquals("text/markdown", normalizeShareMime(" TEXT/Markdown ; charset=utf-8"))
        assertEquals("application/pdf", normalizeShareMime("application/pdf"))
        assertTrue(normalizeShareMime("text/html") in ALLOWED_SHARE_MIMES)
        assertTrue(normalizeShareMime("text/plain") in ALLOWED_SHARE_MIMES)
    }

    @Test
    fun `任意或危险 MIME 一律拒绝`() {
        assertNull(normalizeShareMime("text/javascript"))
        assertNull(normalizeShareMime("application/x-evil"))
        assertNull(normalizeShareMime("image/png\r\nX-Evil: 1"))
        assertNull(normalizeShareMime("*/*"))
        assertNull(normalizeShareMime(""))
        assertNull(normalizeShareMime(null))
        assertEquals("image/png", normalizeShareMime("image/png; x=1; y=2"))
    }

    @Test
    fun `合法 base64 解码逐字节一致（容忍换行与首尾空白）`() {
        val wrapped = "  $pngBase64\r\n"
        val decoded = decodeShareFileBase64(wrapped)
        assertNotNull(decoded)
        assertTrue(pngBytes.contentEquals(decoded!!))
    }

    @Test
    fun `空串 非法字符 dataURI 前缀 均返回 null`() {
        assertNull(decodeShareFileBase64(""))
        assertNull(decodeShareFileBase64("   \n\t"))
        assertNull(decodeShareFileBase64(null))
        assertNull(decodeShareFileBase64("!!!not-base64!!!"))
        assertNull(decodeShareFileBase64("data:image/png;base64,$pngBase64"))
    }

    @Test
    fun `解码后为空字节返回 null`() {
        assertNull(decodeShareFileBase64("===="))
    }

    @Test
    fun `超限输入在解码前被拒且边界值可通过`() {
        val max = 8
        val exact = ByteArray(max) { 1 }
        val exactB64 = Base64.getEncoder().encodeToString(exact)
        assertTrue(decodeShareFileBase64(exactB64, maxBytes = max)!!.size == max)
        val over = Base64.getEncoder().encodeToString(ByteArray(max + 1) { 1 })
        assertNull(decodeShareFileBase64(over, maxBytes = max))
        assertNull(decodeShareFileBase64("A".repeat(10_000_000), maxBytes = max))
        assertNull(decodeShareFileBase64(exactB64, maxBytes = 0))
        assertEquals(MAX_SHARE_FILE_BYTES, decodeShareFileBase64(Base64.getEncoder().encodeToString(ByteArray(MAX_SHARE_FILE_BYTES)))!!.size)
    }

    @Test
    fun `文件名消毒复用防穿越并按 MIME 兜底`() {
        assertEquals("evil.txt", sanitizeShareFileName("../../etc/evil.txt", fallbackShareFileName("text/plain")))
        assertEquals("share.txt", sanitizeShareFileName("../../..", fallbackShareFileName("text/plain")))
        assertEquals("share.png", fallbackShareFileName("image/png"))
        assertEquals("share.html", fallbackShareFileName("text/html"))
        assertEquals("share.md", fallbackShareFileName("text/markdown"))
        assertFalse(fallbackShareFileName("image/png").contains(".."))
    }
}
