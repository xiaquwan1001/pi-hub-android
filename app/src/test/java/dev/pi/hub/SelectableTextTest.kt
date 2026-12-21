package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「选择文本」纯函数 + 弹窗布局回归：
 * - [selectionSlice]：选区归一（选中段优先，空选区/倒序选区正确回落）。
 * - [selectableBodyMaxHeightPx]：正文区高度上限（≤360dp 且 ≤ 窗口高度一半）。
 * - 源码锚点：弹窗必须是原生 Dialog + 纵向 LinearLayout 分段布局、正文 ScrollView 高度封顶；
 *   2026-12-21 真机截图的旧坏形状（Compose Dialog 嵌 AndroidView）必被判据抓红（阴控）。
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
    fun `正文区高度封顶在偏好值与窗口一半内`() {
        // 高屏：窗口一半 1200 > 偏好 1080 ⇒ 取偏好值 1080
        assertEquals(1080, selectableBodyMaxHeightPx(windowHeightPx = 2400, preferredHeightPx = 1080))
        // 矮屏：窗口一半更小 ⇒ 取一半，保证标题/提示/按钮行不被挤出
        assertEquals(700, selectableBodyMaxHeightPx(windowHeightPx = 1400, preferredHeightPx = 1080))
        // 极小窗口也不返回 0/负数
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

    /** 旧坏形状：Compose Dialog 里把原生 ScrollView/TextView 塞进 AndroidView（不裁剪、越界绘制盖住兄弟节点）。 */
    private fun hasAndroidViewOverlapShape(src: String): Boolean =
        src.contains("androidx.compose.ui.viewinterop.AndroidView") &&
            src.contains("androidx.compose.ui.window.Dialog") &&
            !src.contains("android.app.Dialog(")

    /** 新形状：原生 Dialog + 纵向 LinearLayout，按 标题→正文→提示→操作行→关闭行 顺序 addSection。 */
    private fun hasSegmentedNativeDialog(src: String): Boolean {
        val anchors = listOf(
            "addSection(root, titleView)",
            "addSection(root, bodyView)",
            "addSection(root, hintView)",
            "addSection(root, actionRowView)",
            "addSection(root, closeRowView)",
        )
        val positions = anchors.map { src.indexOf(it) }
        return positions.all { it >= 0 } &&
            positions == positions.sorted() &&
            src.contains("orientation = LinearLayout.VERTICAL") &&
            src.contains("override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int)") &&
            src.contains("View.MeasureSpec.AT_MOST") &&
            !src.contains("heightIn(max")
    }

    @Test
    fun `弹窗为原生纵向分段布局且正文高度封顶（正控）`() {
        val src = repoFile("app/src/main/java/dev/pi/hub/SelectableText.kt").readText()
        assertFalse("不得再引入 Compose AndroidView 嵌原生可选 TextView", src.contains("androidx.compose.ui.viewinterop.AndroidView"))
        assertFalse("不得再用 Compose Dialog 承载 AndroidView", src.contains("androidx.compose.ui.window.Dialog"))
        assertFalse("正控源码不应命中旧坏形状", hasAndroidViewOverlapShape(src))
        assertTrue("标题/正文/提示/两行按钮必须分段纵向占位且正文 ScrollView 高度封顶", hasSegmentedNativeDialog(src))
        // 行为与文案锚点保持：系统可选/系统 ActionMode/分享/系统处理/全部文案键
        val behaviorAnchors = listOf(
            "setTextIsSelectable(true)",
            "setCustomSelectionActionModeCallback",
            "ACTION_PROCESS_TEXT",
            "Intent.ACTION_SEND",
            "Selection.setSelection",
            "selectableBodyMaxHeightPx(",
            "message.selectText",
            "message.selectText.hint",
            "common.selectAll",
            "message.copySelection",
            "message.shareSelection",
            "message.processSelection",
            "common.close",
        )
        for (anchor in behaviorAnchors) {
            assertTrue("缺少行为/文案锚点：$anchor", src.contains(anchor))
        }
    }

    @Test
    fun `旧坏形状必被回归判据抓红（阴控）`() {
        val oldBadShape = """
            Dialog(onDismissRequest = onDismiss) {
                Surface {
                    Column(Modifier.fillMaxWidth()) {
                        Text(Strings.t("message.selectText"))
                        AndroidView(
                            factory = { ctx -> createSelectableScrollView(ctx, text, textColor).first },
                            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                        )
                        Text(Strings.t("message.selectText.hint"))
                    }
                }
            }
            // androidx.compose.ui.viewinterop.AndroidView + androidx.compose.ui.window.Dialog
        """.trimIndent()
        assertTrue("旧坏形状应命中 AndroidView 重叠判据", hasAndroidViewOverlapShape(oldBadShape))
        assertFalse("旧坏形状不得通过分段原生布局判据", hasSegmentedNativeDialog(oldBadShape))
    }
}
