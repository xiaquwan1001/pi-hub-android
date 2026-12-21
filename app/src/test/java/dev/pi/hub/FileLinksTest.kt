package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PLAN file-download-r1 §2.3：聊天里的文件引用识别（纯函数）+ 图标档位。
 * 真机取证见 `.pi/plans/mobile-r3/DEVICE-VERIFY.md` 的 `file-download-r1 真机复验` 节。
 */
class FileLinksTest {

    @Test
    fun `绝对路径被识别（path 与 name 都对）`() {
        val refs = findFileRefs("报告在 /home/x/project/docs/report.md 里", null)
        assertEquals(1, refs.size)
        assertEquals("/home/x/project/docs/report.md", refs[0].path)
        assertEquals("report.md", refs[0].name)
        assertEquals("/home/x/project/docs/report.md", refs[0].raw)
    }

    @Test
    fun `file 协议的路径去掉前缀后原样保留绝对路径`() {
        val refs = findFileRefs("见 file:///home/x/a/b.png 这张图", null)
        assertEquals(1, refs.size)
        assertEquals("/home/x/a/b.png", refs[0].path)
        assertEquals("file:///home/x/a/b.png", refs[0].raw)
        assertEquals("b.png", refs[0].name)
    }

    @Test
    fun `波浪号路径不识别（服务端不展开 ~，认出来必失败）`() {
        assertTrue(findFileRefs("~/project/notes.md 是相对 home 的写法", null).isEmpty())
    }

    @Test
    fun `http 与 https 链接不算文件引用`() {
        assertTrue(findFileRefs("https://example.com/docs/report.md 和 http://x/a.png", null).isEmpty())
    }

    @Test
    fun `纯域名与无扩展名路径不识别`() {
        assertTrue(findFileRefs("example.com/docs/report.md", null).isEmpty())
        assertTrue(findFileRefs("仓库在 /home/x/project 下", null).isEmpty())
    }

    @Test
    fun `正则片段不识别`() {
        assertTrue(findFileRefs("""匹配 /^\d+\.md$/ 这种""", null).isEmpty())
        assertTrue(findFileRefs("/home/x/(a|b).png", null).isEmpty())
    }

    @Test
    fun `去掉尾部中英文标点与括号`() {
        val refs = findFileRefs("输出：/tmp/pi-hub-ui-r14/notes.md，还有(/tmp/a.json)。", null)
        assertEquals(listOf("/tmp/pi-hub-ui-r14/notes.md", "/tmp/a.json"), refs.map { it.path })
    }

    @Test
    fun `不在扩展名白名单里的后缀不识别`() {
        assertTrue(findFileRefs("/home/x/model.onnx 与 /home/x/run.exe", null).isEmpty())
    }

    @Test
    fun `白名单里的扩展名都能识别（含大小写）`() {
        val refs = findFileRefs("/x/a.PNG /x/b.tar /x/c.gz /x/d.pptx /x/e.kts", null)
        assertEquals(listOf("a.PNG", "b.tar", "c.gz", "d.pptx", "e.kts"), refs.map { it.name })
    }

    @Test
    fun `去重保序（同一路径只出一个 chip）`() {
        val refs = findFileRefs("/a/one.md /b/two.md /a/one.md", null)
        assertEquals(listOf("/a/one.md", "/b/two.md"), refs.map { it.path })
    }

    @Test
    fun `多行文本里每行都能认出来`() {
        val text = "- /p/one.json\n- /p/two.json\n"
        assertEquals(listOf("/p/one.json", "/p/two.json"), findFileRefs(text, null).map { it.path })
    }

    @Test
    fun `相对路径与点开头的路径不算（客户端只发绝对路径）`() {
        assertTrue(findFileRefs("./docs/a.md 与 ../docs/b.md 以及 docs/c.md", null).isEmpty())
    }

    @Test
    fun `文件类型档位`() {
        assertEquals("image", fileKindOf("a.png"))
        assertEquals("image", fileKindOf("a.JPEG"))
        assertEquals("text", fileKindOf("a.md"))
        assertEquals("text", fileKindOf("a.kt"))
        assertEquals("archive", fileKindOf("a.zip"))
        assertEquals("archive", fileKindOf("a.tar"))
        assertEquals("media", fileKindOf("a.mp4"))
        assertEquals("other", fileKindOf("a.pdf"))
        assertEquals("other", fileKindOf("a.apk"))
        assertEquals("other", fileKindOf("noext"))
    }

    @Test
    fun `空文本与纯空白返回空表`() {
        assertTrue(findFileRefs("", null).isEmpty())
        assertTrue(findFileRefs("   \n ", null).isEmpty())
    }

    /* ---------- dual-client-align-r2 B-29：跨端夹具 file-refs-* 逐条对齐（android 侧口径已存，仅钉住） ---------- */

    private fun refsOf(text: String) = findFileRefs(text, null).map { Triple(it.raw, it.path, it.name) }

    @Test
    fun `file-refs-abs-path：绝对路径与中文句子里的多个引用`() {
        assertEquals(
            listOf(
                Triple("/tmp/dir/a.png", "/tmp/dir/a.png", "a.png"),
                Triple("/tmp/x/b.md", "/tmp/x/b.md", "b.md"),
            ),
            refsOf("见 /tmp/dir/a.png 和 /tmp/x/b.md。"),
        )
    }

    @Test
    fun `file-refs-tilde-not：~ 开头不识别`() {
        assertTrue(refsOf("~/a.png").isEmpty())
    }

    @Test
    fun `file-refs-url-not：URL 不识别（坏样本 bad-file-refs-accepts-http）`() {
        assertTrue(refsOf("http://host/a.png").isEmpty())
        assertTrue(refsOf("https://host/a.png").isEmpty())
    }

    @Test
    fun `file-refs-strip-trailing-punct：去尾标点（半角逗号与句号）`() {
        assertEquals(
            listOf(
                Triple("/tmp/a.png", "/tmp/a.png", "a.png"),
                Triple("/tmp/b.md", "/tmp/b.md", "b.md"),
            ),
            refsOf("看 /tmp/a.png, 然后 /tmp/b.md."),
        )
    }

    @Test
    fun `file-refs-dedupe-order：去重且保持出现顺序`() {
        assertEquals(
            listOf(
                Triple("/b/a.png", "/b/a.png", "a.png"),
                Triple("/a/c.png", "/a/c.png", "c.png"),
            ),
            refsOf("/b/a.png /a/c.png /b/a.png"),
        )
    }

    @Test
    fun `file-refs-ext-whitelist：扩展名白名单（exe 不认、json 认）`() {
        assertEquals(
            listOf(Triple("/tmp/ok.json", "/tmp/ok.json", "ok.json")),
            refsOf("/tmp/run.exe /tmp/ok.json"),
        )
    }
}
