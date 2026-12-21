package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * user-todo-20261221-r3 需求 5：长内容弹层正文可滚动。
 *
 * - 纯函数 [dialogBodyMaxHeightDp] 屏高百分比 + 上下限；
 * - 源码锚点：统一容器 [ScrollableDialogBody] 必须「限高 + 纵向滚动 + 不用 fillMaxHeight」；
 * - 源码锚点：UsageDialog 等长内容弹层真的走统一容器；
 * - 阴控：去掉 verticalScroll 或改用 fillMaxHeight 的坏样本必红。
 */
class DialogScrollTest {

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

    private fun mainSource(name: String): String = repoFile("app/src/main/java/dev/pi/hub/$name").readText()

    private fun blockOf(source: String, needle: String): String {
        val start = source.indexOf(needle)
        require(start >= 0) { "找不到 $needle" }
        val open = source.indexOf("{\n", start)
        require(open >= 0) { "$needle 后没有 `{`" }
        var depth = 0
        var i = open
        while (i < source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(start, i + 1)
                }
            }
            i++
        }
        error("$needle 的块没闭合")
    }

    private fun codeOnly(src: String): String = src.lineSequence()
        .filterNot {
            val t = it.trimStart()
            t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")
        }
        .joinToString("\n")

    private fun isScrollableDialogBody(src: String): Boolean {
        val code = codeOnly(src)
        return code.contains(".heightIn(max = cap)") &&
            code.contains(".verticalScroll(rememberScrollState())") &&
            !code.contains("fillMaxHeight(")
    }

    private fun usesScrollableBody(src: String): Boolean =
        src.contains("ScrollableDialogBody {") || src.contains("ScrollableDialogBody(")

    @Test
    fun `dialogBodyMaxHeightDp 屏高百分比并夹在上下限`() {
        // 常见中屏：800 * 60% = 480 ⇒ 上限 460
        assertEquals(460, dialogBodyMaxHeightDp(800))
        // 小屏：640 * 60% = 384，不套上限（给标题/按钮留出空间）
        assertEquals(384, dialogBodyMaxHeightDp(640))
        // 大屏也封顶 460，不无限拉长
        assertEquals(DIALOG_BODY_MAX_HEIGHT_DP, dialogBodyMaxHeightDp(1400))
    }

    @Test
    fun `dialogBodyMaxHeightDp 极小或坏输入回落下限`() {
        assertEquals(DIALOG_BODY_MIN_HEIGHT_DP, dialogBodyMaxHeightDp(200))
        assertEquals(DIALOG_BODY_MIN_HEIGHT_DP, dialogBodyMaxHeightDp(0))
        assertEquals(DIALOG_BODY_MIN_HEIGHT_DP, dialogBodyMaxHeightDp(-100))
        assertTrue(DIALOG_BODY_MIN_HEIGHT_DP <= DIALOG_BODY_MAX_HEIGHT_DP)
        assertTrue(DIALOG_BODY_HEIGHT_PERCENT in 1..99)
    }

    @Test
    fun `源码锚点：ScrollableDialogBody 限高 + 纵向滚动 + 不用 fillMaxHeight`() {
        val src = mainSource("DialogScroll.kt")
        assertTrue("必须限高", src.contains(".heightIn(max = cap)"))
        assertTrue("必须纵向滚动", src.contains(".verticalScroll(rememberScrollState())"))
        assertTrue("正文必须填满宽", src.contains(".fillMaxWidth()"))
        assertFalse("禁止 fillMaxHeight（会把按钮区顶出）", codeOnly(src).contains("fillMaxHeight("))
        assertTrue("统一容器判定通过", isScrollableDialogBody(src))
    }

    @Test
    fun `阴控 去掉 verticalScroll 或加 fillMaxHeight 必红`() {
        val good = mainSource("DialogScroll.kt")
        assertTrue(isScrollableDialogBody(good))
        // 坏样本 1：旧形状 —— 只有 Column + fillMaxWidth，无滚动无限高（用量统计截断根因）
        val plainColumn = "Column(Modifier.fillMaxWidth()) { Text(\"x\") }"
        assertFalse(isScrollableDialogBody(plainColumn))
        // 坏样本 2：去掉 verticalScroll
        assertFalse(isScrollableDialogBody(good.replace(".verticalScroll(rememberScrollState())", "")))
        // 坏样本 3：改用 fillMaxHeight 顶按钮
        assertFalse(isScrollableDialogBody(good.replace(".fillMaxWidth()", ".fillMaxHeight()")))
    }

    @Test
    fun `源码锚点：UsageDialog 与长内容弹层统一走 ScrollableDialogBody`() {
        val ui = mainSource("Ui.kt")
        val usage = blockOf(ui, "private fun UsageDialog(")
        assertTrue("UsageDialog 正文必须走统一可滚动容器", usesScrollableBody(usage))
        assertFalse(
            "UsageDialog 不得回到无滚动 Column 正文",
            usage.contains("Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp))"),
        )
        for (fn in listOf("FirstRunGuideDialog", "SharePreviewDialog", "ComposerPluginSheet", "MoveGroupDialog", "GroupManageDialog")) {
            val body = blockOf(ui, "private fun $fn(")
            assertTrue("$fn 必须可滚动", usesScrollableBody(body) || body.contains("verticalScroll(rememberScrollState())"))
        }
        // 更新日志弹层：既有显式等价（dispatch-r14 C6）保持可滚动 + 限高
        val notice = blockOf(ui, "private fun VersionNoticeDialog(")
        assertTrue(notice.contains("verticalScroll(rememberScrollState())"))
        assertTrue(notice.contains("heightIn(max = 420.dp)"))
        // 服务器状态内联弹层
        val status = blockOf(ui, "if (showServerStatus) {")
        assertTrue(usesScrollableBody(status))
    }

    @Test
    fun `源码锚点：设置与下载面板长内容弹层统一走 ScrollableDialogBody`() {
        val settings = mainSource("Settings.kt")
        assertTrue(usesScrollableBody(blockOf(settings, "private fun RestartConsoleDialog(")))
        assertTrue(usesScrollableBody(blockOf(settings, "if (showWhy) {")))
        val files = mainSource("FileBrowser.kt")
        assertTrue(usesScrollableBody(blockOf(files, "internal fun FileDownloadSheet(")))
    }

    @Test
    fun `规范文档 §6 钉住可滚动弹层条款`() {
        val doc = repoFile("docs/UI-CONVENTIONS.md").readText()
        assertTrue(doc.contains("## 6."))
        for (kw in listOf("ScrollableDialogBody", "verticalScroll", "weight(1f, fill = false)", "标题固定")) {
            assertTrue("UI-CONVENTIONS §6 缺关键词 $kw", doc.contains(kw))
        }
    }
}
