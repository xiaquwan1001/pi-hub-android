package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PLAN file-download-r1 §1.1/§2.3：落盘目标分档 + 同名加 `(1)`。纯决策函数，不碰文件系统也不碰
 * MediaStore（真机落盘读数见 `.pi/plans/mobile-r3/DEVICE-VERIFY.md`）。
 */
class FileDownloadTest {

    @Test
    fun `API 29 起直存 MediaStore 下载目录`() {
        assertEquals(DownloadTarget.MEDIA_STORE, downloadDestination(29))
        assertEquals(DownloadTarget.MEDIA_STORE, downloadDestination(33))
        assertEquals(DownloadTarget.MEDIA_STORE, downloadDestination(35))
    }

    @Test
    fun `API 26 到 28 只能走 SAF 让用户选位置`() {
        assertEquals(DownloadTarget.SAF, downloadDestination(26))
        assertEquals(DownloadTarget.SAF, downloadDestination(28))
    }

    @Test
    fun `L-A2 语义问句 destinationRequiresPicker 在 28 与 29 之间分界`() {
        assertTrue(destinationRequiresPicker(26))
        assertTrue(destinationRequiresPicker(28))
        assertFalse(destinationRequiresPicker(29))
        assertFalse(destinationRequiresPicker(35))
        // 阴控：把分界写成 <= 29 的坏样本必须与好样本分道
        val bad = { sdkInt: Int -> sdkInt <= 29 }
        assertFalse("好样本 API 29 不需要选择器", destinationRequiresPicker(29))
        assertTrue("坏样本 API 29 误判需要选择器", bad(29))
        assertTrue("坏样本必须与好样本分道", bad(29) != destinationRequiresPicker(29))
    }

    @Test
    fun `没冲突时名字原样返回`() {
        assertEquals("report.md", uniqueName("report.md") { false })
    }

    @Test
    fun `冲突时在扩展名前加编号`() {
        val taken = setOf("report.md", "report(1).md")
        assertEquals("report(2).md", uniqueName("report.md") { it in taken })
    }

    @Test
    fun `没有扩展名的文件编号加在末尾`() {
        val taken = setOf("Makefile")
        assertEquals("Makefile(1)", uniqueName("Makefile") { it in taken })
    }

    @Test
    fun `多个点的文件名只按最后一个点拆`() {
        val taken = setOf("a.tar.gz")
        assertEquals("a.tar(1).gz", uniqueName("a.tar.gz") { it in taken })
    }

    @Test
    fun `空名字退化成 download`() {
        assertEquals("download", uniqueName("   ") { false })
        assertEquals("download(1)", uniqueName("") { it == "download" })
    }

    @Test
    fun `前面带点的隐藏文件名不当扩展名拆`() {
        val taken = setOf(".env")
        assertEquals(".env(1)", uniqueName(".env") { it in taken })
    }
}
