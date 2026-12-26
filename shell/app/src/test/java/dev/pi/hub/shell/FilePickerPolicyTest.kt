package dev.pi.hub.shell

import org.junit.Assert.assertEquals
import org.junit.Test

/** WebView `onShowFileChooser` 的 accept 归一纯函数判据（只决定系统文档选择器的 MIME 过滤）。 */
class FilePickerPolicyTest {

    @Test
    fun `空与全非法回落任意类型`() {
        assertEquals(listOf("*/*"), normalizeChooserAcceptTypes(null))
        assertEquals(listOf("*/*"), normalizeChooserAcceptTypes(emptyList()))
        assertEquals(listOf("*/*"), normalizeChooserAcceptTypes(listOf("", "  ", "not a mime")))
    }

    @Test
    fun `通配任意类型收敛为单条`() {
        assertEquals(listOf("*/*"), normalizeChooserAcceptTypes(listOf("image/png", "*/*")))
        assertEquals(listOf("*/*"), normalizeChooserAcceptTypes(listOf("*")))
    }

    @Test
    fun `MIME 与图片通配保序去重`() {
        assertEquals(
            listOf("image/*", "text/plain", "application/pdf"),
            normalizeChooserAcceptTypes(listOf("image/*", " TEXT/PLAIN ", "image/*", "application/pdf")),
        )
    }

    @Test
    fun `扩展名映射成 MIME 且未知扩展名被忽略`() {
        assertEquals(listOf("image/png", "text/markdown"), normalizeChooserAcceptTypes(listOf(".png", ".md")))
        assertEquals(listOf("image/jpeg", "image/gif"), normalizeChooserAcceptTypes(listOf(".JPG", ".gif", ".unknown")))
        assertEquals(listOf("*/*"), normalizeChooserAcceptTypes(listOf(".unknown")))
    }
}
