package dev.pi.hub.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * `DownloadListener` 下载策略纯函数判据：协议白名单 / Content-Disposition 解析 / 文件名消毒 / MIME 形状校验。
 * 安全口径：只放行 http/https；file/content/data/javascript/blob 一律 null（壳层随之拒绝并记日志）。
 */
class DownloadPolicyTest {

    @Test
    fun `只允许 http 与 https`() {
        assertEquals("http://127.0.0.1:6768/a.txt", normalizeDownloadUrl("http://127.0.0.1:6768/a.txt"))
        assertEquals("https://hub.example.com/x/y.bin", normalizeDownloadUrl("  https://hub.example.com/x/y.bin  "))
        assertNull(normalizeDownloadUrl("file:///sdcard/secret.txt"))
        assertNull(normalizeDownloadUrl("content://media/external/file/1"))
        assertNull(normalizeDownloadUrl("data:text/plain;base64,aGk="))
        assertNull(normalizeDownloadUrl("javascript:alert(1)"))
        assertNull(normalizeDownloadUrl("blob:https://hub.example.com/uuid"))
        assertNull(normalizeDownloadUrl("http:///no-host"))
        assertNull(normalizeDownloadUrl(""))
        assertNull(normalizeDownloadUrl(null))
    }

    @Test
    fun `协议名提取用于日志`() {
        assertEquals("file", schemeOfUrl("file:///sdcard/x"))
        assertEquals("https", schemeOfUrl("HTTPS://hub.example.com/x"))
        assertEquals("javascript", schemeOfUrl("javascript:alert(1)"))
        assertEquals("", schemeOfUrl(""))
        assertEquals("", schemeOfUrl(null))
    }

    @Test
    fun `Content-Disposition 文件名解析覆盖引号 裸值 与 RFC5987`() {
        assertEquals("report.pdf", filenameFromContentDisposition("attachment; filename=\"report.pdf\""))
        assertEquals("report.pdf", filenameFromContentDisposition("attachment; filename=report.pdf"))
        assertEquals("季度报告.md", filenameFromContentDisposition("attachment; filename*=UTF-8''%E5%AD%A3%E5%BA%A6%E6%8A%A5%E5%91%8A.md"))
        assertNull(filenameFromContentDisposition(null))
        assertNull(filenameFromContentDisposition("attachment"))
        assertNull(filenameFromContentDisposition(""))
    }

    @Test
    fun `下载文件名优先头部再 URL 末段并消毒防穿越`() {
        assertEquals("report.pdf", downloadFileName("https://hub.example.com/api/dl/1", "attachment; filename=\"report.pdf\"", "application/pdf"))
        assertEquals("photo.png", downloadFileName("https://hub.example.com/files/photo.png?token=abc", null, "image/png"))
        assertEquals("evil.txt", downloadFileName("https://hub.example.com/x", "attachment; filename=\"../../etc/evil.txt\"", "text/plain"))
        assertEquals("download.png", downloadFileName("https://hub.example.com/", null, "image/png"))
        assertEquals("download.md", downloadFileName("https://hub.example.com/", null, "text/markdown"))
        assertEquals("download.bin", downloadFileName("https://hub.example.com/", null, "application/octet-stream"))
        assertEquals("photo.png", downloadFileName("https://hub.example.com/a/b/photo.png/", null, "image/png"))
    }

    @Test
    fun `下载 MIME 只做形状校验拒绝注入`() {
        assertEquals("image/png", normalizeDownloadMime("image/png"))
        assertEquals("application/octet-stream", normalizeDownloadMime(" APPLICATION/OCTET-STREAM ; x=1"))
        assertNull(normalizeDownloadMime("text/plain\r\nX-Evil: 1"))
        assertNull(normalizeDownloadMime("not-a-mime"))
        assertNull(normalizeDownloadMime(""))
        assertNull(normalizeDownloadMime(null))
        assertNotNull(normalizeDownloadMime("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
    }
}
