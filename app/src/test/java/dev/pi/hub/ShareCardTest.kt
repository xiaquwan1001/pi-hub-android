package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B-37 摘录图片分享卡片：纯模型/统一排版规范 + 渲染/分享/保存源码锚点（与网页
 * `model-share-card.js` / `share-card.js` 同源；共享夹具 `share-card-*` 由 ParityFixtureTest 消费）。
 */
class ShareCardTest {

    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (candidate in listOf(rel, rel.removePrefix("app/"))) {
                val f = File(d, candidate)
                if (f.isFile) return f
            }
            dir = d.parentFile
        }
        error("找不到 $rel（工作目录=${File("").absolutePath}）")
    }

    @Test
    fun `摘录归一：换行统一、行尾空白与整体 trim、空返回 null`() {
        val m = shareCardModel("  第一行  \r\n第二行\t\r第三行\n\n", " 2026-12-22 ")
        assertNotNull(m)
        assertEquals("第一行\n第二行\n第三行", m!!.text)
        assertEquals("2026-12-22", m.date)
        assertFalse(m.truncated)
        assertNull(shareCardModel("  \n\t ", "2026-12-22"))
        assertEquals("a\nb", shareCardExcerpt("a\r\nb")?.first)
    }

    @Test
    fun `超长摘录按 maxChars 截断加省略号，边界不截`() {
        assertEquals("abcde", shareCardExcerpt("abcde", 5)?.first)
        assertEquals(false, shareCardExcerpt("abcde", 5)?.second)
        assertEquals("abcde…", shareCardExcerpt("abcdef", 5)?.first)
        assertEquals(true, shareCardExcerpt("abcdef", 5)?.second)
    }

    @Test
    fun `统一排版规范：与网页 model-share-card 常量逐项同值`() {
        val l = shareCardLayout()
        assertEquals(340, l.width)
        assertEquals(12, l.outerPadding)
        assertEquals(24, l.padding)
        assertEquals(18, l.radius)
        assertEquals(22, l.logoHeight)
        assertEquals(72, l.quoteSize)
        assertEquals(16, l.bodyFontSize)
        assertEquals(26, l.bodyLineHeight)
        assertEquals(13, l.dateFontSize)
        assertEquals(11, l.disclaimerFontSize)
        assertEquals(18, l.sectionGap)
        assertEquals(14, l.dividerGap)
        assertEquals(1200, l.maxTextChars)
        assertEquals(3, l.scale)
        assertEquals("#101116", l.background)
        assertEquals("#1c1d23", l.cardBackground)
        assertEquals("#f2f3f6", l.fg)
        assertEquals("#9a9ba3", l.fgDim)
        assertEquals("#4d6cff", l.accent)
        assertEquals("π pi-hub", l.brand)
    }

    @Test
    fun `渲染与分享保存接线：Canvas 统一排版模型 + PNG FileProvider 与 MediaStore + 卡片两个按钮`() {
        val render = repoFile("app/src/main/java/dev/pi/hub/ShareCardRender.kt").readText()
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        val anchors = listOf(
            "shareCardModel(",
            "shareCardLayout()",
            "renderShareCardBitmap(",
            "StaticLayout.Builder.obtain",
            "Intent.ACTION_SEND",
            "\"image/png\"",
            "MediaStore.Images.Media.EXTERNAL_CONTENT_URI",
            "shareCard.saveImage",
            "shareCard.share",
            "shareCard.excerptDate",
            "shareCard.disclaimer",
        )
        for (anchor in anchors) assertTrue("缺少 B-37 锚点：$anchor", render.contains(anchor))
        assertTrue("Ui 未接 ShareCardDialog", ui.contains("ShareCardDialog(text = text"))
        // 阴控：分享/渲染不调用独立排版常量（退回散装尺寸）必被同一组锚点抓红
        val bad = render.replace("shareCardLayout()", "ShareCardLayout(width = 360)")
        val missed = anchors.filterNot { bad.contains(it) }
        assertTrue("坏样本必须漏掉排版调用锚点，实际 missed=$missed", missed.contains("shareCardLayout()"))
    }

    @Test
    fun `摘录日期固定 yyyy-MM-dd 与网页 shareCardDate 同形`() {
        val date = shareCardDateText(0L)
        val m = Regex("^\\d{4}-\\d{2}-\\d{2}$")
        assertTrue("日期格式应为 yyyy-MM-dd，实际=$date", m.matches(date))
        assertTrue("UTC 1970-01-01 本地日期应为 1970-01-01 或 1969-12-31", date == "1970-01-01" || date == "1969-12-31")
    }
}
