package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 文本选择（B-37）：
 * - [selectionSlice]：选区归一（选中段优先，空选区/倒序选区正确回落）。
 * - [selectableBodyMaxHeightPx]：旧弹窗高度上限纯函数保留。
 * - 正/阴控源码锚点：会话内 SelectionContainer + 自定义 TextToolbar（复制/全选/分享），
 *   不再弹独立「选择文本」模态对话框；分享选中交给 ShareCardDialog 生成图片卡片。
 */
class SelectableTextTest {

    @Test
    fun `选中段原样返回且支持反向拖动选区`() {
        val text = "hello world"
        assertEquals("world", selectionSlice(text, 6, 11))
        assertEquals("world", selectionSlice(text, 11, 6))
        assertEquals(" ", selectionSlice(text, 5, 6))
    }

    @Test
    fun `空选区或负值选区返回全文`() {
        val text = "abc"
        assertEquals(text, selectionSlice(text, -1, -1))
        assertEquals(text, selectionSlice(text, 2, 2))
        assertEquals(text, selectionSlice(text, 0, 0))
        assertEquals("", selectionSlice("", -1, -1))
    }

    @Test
    fun `越界选区被钳到文本范围内`() {
        val text = "abcdef"
        assertEquals("ef", selectionSlice(text, 4, 99))
        assertEquals("abc", selectionSlice(text, -99, 3))
        assertEquals(text, selectionSlice(text, -99, 99))
    }

    @Test
    fun `正文区高度上限封顶在偏好值与窗口一半内`() {
        assertEquals(1080, selectableBodyMaxHeightPx(windowHeightPx = 2400, preferredHeightPx = 1080))
        assertEquals(700, selectableBodyMaxHeightPx(windowHeightPx = 1400, preferredHeightPx = 1080))
        assertEquals(1, selectableBodyMaxHeightPx(windowHeightPx = 0, preferredHeightPx = 1080))
    }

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

    /** 旧坏形状：独立「选择文本」模态弹窗（不在会话内选择）。 */
    private fun usesModalSelectableDialog(src: String): Boolean =
        src.contains("SelectableTextDialog") || src.contains("buildSelectableDialog") || src.contains("android.app.Dialog(")

    @Test
    fun `内联选择正控：SelectionContainer + 自定义 TextToolbar 复制-全选-分享（无独立弹窗）`() {
        val src = repoFile("app/src/main/java/dev/pi/hub/SelectableText.kt").readText()
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        assertFalse("不得再弹旧的独立选择文本弹窗", usesModalSelectableDialog(src))
        val anchors = listOf(
            "SelectionContainer",
            "LocalTextToolbar",
            "TextToolbar",
            "InlineSelectableText(",
            "shareCard.copy",
            "shareCard.selectAll",
            "shareCard.share",
            "message.selectText.copyEmpty",
        )
        for (anchor in anchors) assertTrue("缺少行为锚点：$anchor", src.contains(anchor))
        assertTrue("Ui 未用 InlineSelectableText 接线", ui.contains("InlineSelectableText("))
        assertTrue("Ui 分享选中未接 ShareCardDialog", ui.contains("ShareCardDialog(text = text"))
        assertFalse("Ui 不得再挂旧 SelectableTextDialog", ui.contains("SelectableTextDialog("))
        assertTrue("用户/助手消息菜单仍有「选择文本」入口", ui.contains("onSelectText = { selectOpen = true }"))
    }

    @Test
    fun `旧模态弹窗形状必被回归判据抓红（阴控）`() {
        val oldModal = listOf(
            "@Composable",
            "internal fun SelectableTextDialog(text: String, onDismiss: () -> Unit) {",
            "    val dialog = buildSelectableDialog(context, text, c) { onDismiss() }",
            "    dialog.show()",
            "}",
        ).joinToString("\n")
        assertTrue("旧模态形状应命中判据", usesModalSelectableDialog(oldModal))
        assertFalse(
            "内联实现不应命中旧模态判据",
            usesModalSelectableDialog(repoFile("app/src/main/java/dev/pi/hub/SelectableText.kt").readText()),
        )
    }
}
