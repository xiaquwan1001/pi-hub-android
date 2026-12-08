package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 会话文件浏览器（mobile-r14 #6）：「上级」回不到根的根因在 `FileList.parent` 的口径 ——
 * 一级子目录的上一级是**根**，服务端给的是 `parent: ""`（空串），旧代码走 `optStringOrNull`
 * 把空串当成 null，「上级」按钮就永远是灰的。纯函数，不联网（URL 参数由 [fileListQuery] 单测）。
 */
class SessionFilesTest {

    private fun list(parent: String?, dir: String = "", root: String = "/w/proj") =
        FileList(root = root, dir = dir, parent = parent, entries = emptyList(), truncated = false)

    @Test
    fun `根目录没有上一级`() {
        assertNull(list(null).parent)
        assertFalse(list(null).canGoUp())
        assertNull(list(null).upDir())
    }

    @Test
    fun `一级子目录的上一级是根（空串不是 null）`() {
        val l = list("", dir = "src")
        assertEquals("", l.parent)
        assertTrue("parent=\"\" 必须能回根", l.canGoUp())
        assertEquals("", l.upDir())
    }

    @Test
    fun `多级子目录的上一级是中间层`() {
        val l = list("src/a", dir = "src/a/b")
        assertTrue(l.canGoUp())
        assertEquals("src/a", l.upDir())
    }

    @Test
    fun `回根时请求不带 dir 参数`() {
        // onUp 把 parent（空串）直接当 dir 传下去：dir 留空 = 根，这是「上级回根」的落地前提
        assertEquals("session=s-1", fileListQuery("s-1", null, ""))
        assertEquals("session=s-1", fileListQuery("s-1", null, null))
    }

    @Test
    fun `列举根优先上传目录，其次会话 cwd`() {
        assertEquals("root=uploads", fileListQuery("s-1", "uploads", ""))
        assertEquals("root=uploads", fileListQuery(null, "uploads", null))
        assertEquals("session=s-1", fileListQuery("s-1", null, null))
    }

    @Test
    fun `子目录与隐藏文件参数`() {
        assertEquals("session=s-1&dir=src%2Fa", fileListQuery("s-1", null, "src/a"))
        assertEquals("session=s-1&dir=src&includeHidden=1", fileListQuery("s-1", null, "src", includeHidden = true))
    }

    @Test
    fun `绝对路径按 root 与 rel 拼（下载打开都用绝对路径）`() {
        val l = list(null, dir = "", root = "/w/proj")
        val entry = FileEntry(name = "a.txt", rel = "a.txt", isDir = false, size = 3, mtime = null)
        assertEquals("/w/proj/a.txt", l.absolutePathOf(entry))
    }
}
