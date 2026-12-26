package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-12 / B-13（R-2 canonical：以安卓 `Tts.kt#ttsPlainText` 为准；U2=A：双端补 autoRead）。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/tts-plain.json`
 * （`tts-plain-image-alt` / `-strikethrough` / `-ordered-list` / `-table` / `-blank-lines`）与
 * `pending/auto-read.json`（`auto-read-pref-on` / `-off` / `-persist`）；
 * 坏样本：`pending/bad-samples.json#bad-tts-keeps-image-alt`、`#bad-auto-read-off-still-on`。
 */
class TtsTest {

    /* ---------- B-12 朗读纯文本归一 ---------- */

    @Test
    fun `tts-plain-image-alt：图片整体删除（不保留 alt）`() {
        assertEquals("看这张  图", ttsPlainText("看这张 ![截图](/tmp/a.png) 图"))
    }

    @Test
    fun `tts-plain-strikethrough：删掉删除线标记`() {
        assertEquals("旧新", ttsPlainText("~~旧~~新"))
    }

    @Test
    fun `tts-plain-ordered-list：有序列表标记不进正文`() {
        assertEquals("第一\n第二", ttsPlainText("1. 第一\n2. 第二"))
    }

    @Test
    fun `tts-plain-table：表格竖线变逗号、分隔行整行去掉`() {
        assertEquals("， a ， b ，\n\n， 1 ， 2 ，", ttsPlainText("| a | b |\n|---|---|\n| 1 | 2 |"))
    }

    @Test
    fun `tts-plain-blank-lines：连续空行折成一行空行`() {
        assertEquals("甲\n\n乙", ttsPlainText("甲\n\n\n\n乙"))
    }

    @Test
    fun `坏样本 bad-tts-keeps-image-alt：保留 alt 或字面图片语法必须红`() {
        val out = ttsPlainText("看这张 ![截图](/tmp/a.png) 图")
        assertFalse("不得保留 alt 文本", out.contains("截图"))
        assertFalse("不得保留 markdown 图片语法", out.contains("!["))
        assertFalse(out == "看这张 截图 图")
    }

    @Test
    fun `坏样本：表格行保留竖线必须红`() {
        assertFalse(ttsPlainText("| a | b |").contains("|"))
    }

    /* ---------- B-13 自动朗读偏好 ---------- */

    @Test
    fun `auto-read-pref-on：开`() {
        assertTrue(shouldAutoRead(true))
    }

    @Test
    fun `auto-read-pref-off：关`() {
        assertFalse(shouldAutoRead(false))
    }

    @Test
    fun `auto-read-pref-persist：持久化形态 1 与 true 都解码成开`() {
        assertTrue(shouldAutoRead("1"))
        assertTrue(shouldAutoRead("true"))
        assertTrue(shouldAutoRead(1))
    }

    @Test
    fun `坏样本 bad-auto-read-off-still-on：off 仍自动朗读必须红`() {
        assertFalse(shouldAutoRead(false))
        assertFalse(shouldAutoRead("0"))
        assertFalse(shouldAutoRead(""))
        assertFalse(shouldAutoRead(null))
        assertFalse("未知值一律关（默认关）", shouldAutoRead("yes"))
    }
}
