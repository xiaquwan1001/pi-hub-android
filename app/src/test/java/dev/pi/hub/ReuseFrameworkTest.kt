package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 弹层壳 / inset 适配 / 滚动意图收尾的静态锚点（client-audit 20261224：
 * 02-framework-reuse R5 A3；03-platform-adapt L-A6/L-A7/A2/A11）：
 * - 同构列表弹层 `SessionEntriesDialog` / `RewindPickerDialog` 共用 `PiDialog`（全仓唯一手写壳）；
 * - 系统栏 inset 的平台读（`statusBarsPadding()/navigationBarsPadding()/WindowInsets.navigationBars`）
 *   只在 `Insets.kt`，`bottomNavInset` 也只在 Insets.kt 且保留零 inset 兜底；
 * - `MessageList` 用户滚动手势用 `LazyListState.interactionSource.collectIsDraggedAsState()`，
 *   不再用原始 `pointerInput + awaitEachGesture` 自己判 touchSlop。
 * 每条判据都带阴性控制（把旧形状塞回源码串必须判红）。
 */
class ReuseFrameworkTest {

    // ---------- 1. PiDialog 收单壳 ----------

    @Test
    fun `列表弹层共用 PiDialog 且手写 Dialog+Surface 壳收到唯一出口`() {
        val sources = mainSources()
        assertTrue("PiDialog 收口未通过", piDialogWiring(sources))
        val all = sources.values.joinToString("\n")
        assertEquals("PiDialog 定义应只有 1 处", 1, Regex(Regex.escape("fun PiDialog(")).findAll(all).count())
        val ui = sources.getValue("Ui.kt")
        // 阴控 a) 把 SessionEntriesDialog 改回手写 Dialog+Surface ⇒ 红
        val entriesBody = bodyOf(ui, "private fun SessionEntriesDialog(")
        val legacy = sources + (
            "Ui.kt" to ui.replace(
                entriesBody,
                entriesBody.replaceFirst(
                    "PiDialog(",
                    "Dialog(onDismissRequest = onDismiss) {\n        Surface(color = c.surface) {}\n    }\n    PiDialog(",
                ),
            )
            )
        assertFalse("阴控：手写 Dialog+Surface 回潮必须判红", piDialogWiring(legacy))
        // 阴控 b) 注入重复 PiDialog 定义 ⇒ 红
        val dup = sources + ("Ui.kt" to (ui + "\n@Composable internal fun PiDialog(x: Int) = Unit\n"))
        assertFalse("阴控：重复 PiDialog 定义必须判红", piDialogWiring(dup))
    }

    // ---------- 2. inset 单一适配文件 ----------

    @Test
    fun `系统栏 inset 只在 Insets_kt 且 bottomNavInset 保留零 inset 兜底`() {
        val sources = mainSources()
        assertTrue("inset 收口未通过", insetsPolicy(sources))
        val insets = sources.getValue("Insets.kt")
        assertTrue("Insets.kt 缺零 inset 兜底表达式", insets.contains("if (navPx > 0) 0.dp else fallback"))
        assertTrue("Insets.kt 缺 HUAWEI 设备 inset 全 0 说明", insets.contains("HUAWEI ELS-AN00"))
        val ui = sources.getValue("Ui.kt")
        assertTrue("抽屉仍必须走 bottomNavInset()", ui.contains("Column(Modifier.fillMaxSize().bottomNavInset()) {"))
        // 阴控 a) 往 Settings.kt 注入裸 statusBarsPadding() ⇒ 红
        val rawInSettings = sources + (
            "Settings.kt" to (sources.getValue("Settings.kt") + "\nval bad = Modifier.statusBarsPadding()\n")
            )
        assertFalse("阴控：裸 statusBarsPadding 散回页面必须判红", insetsPolicy(rawInSettings))
        // 阴控 b) 把写死 48dp 底边距塞回 Ui.kt ⇒ 红
        val hardBottom = sources + ("Ui.kt" to (ui + "\nval bad = Modifier.padding(bottom = 48.dp)\n"))
        assertFalse("阴控：写死 48dp 底边距必须判红", insetsPolicy(hardBottom))
    }

    // ---------- 3. A2 滚动意图改用框架状态 ----------

    @Test
    fun `用户滚动手势走 interactionSource 不再用原始 pointerInput 判 slop`() {
        val sources = mainSources()
        assertTrue("滚动意图未改用框架状态", scrollIntentViaFramework(sources))
        val ui = sources.getValue("Ui.kt")
        assertTrue("Ui.kt 缺 listState.interactionSource", ui.contains("listState.interactionSource.collectIsDraggedAsState()"))
        assertFalse("Ui.kt 仍残留 awaitEachGesture", ui.contains("awaitEachGesture"))
        // 阴控：把原始手势判定塞回 Ui.kt ⇒ 红
        val legacy = sources + ("Ui.kt" to (ui + "\n.pointerInput(Unit) { awaitEachGesture { } }\n"))
        assertFalse("阴控：awaitEachGesture 回潮必须判红", scrollIntentViaFramework(legacy))
    }

    // ---------- 判据 ----------

    private fun piDialogWiring(sources: Map<String, String>): Boolean {
        val ui = sources["Ui.kt"] ?: return false
        val all = sources.values.joinToString("\n")
        val defs = Regex(Regex.escape("fun PiDialog(")).findAll(all).count()
        val entries = bodyOf(ui, "private fun SessionEntriesDialog(")
        val rewind = bodyOf(ui, "private fun RewindPickerDialog(")
        fun handWrittenShell(body: String): Boolean =
            body.contains("Dialog(onDismissRequest") || body.contains("Surface(")
        return defs == 1 &&
            entries.contains("PiDialog(") && !handWrittenShell(entries) &&
            rewind.contains("PiDialog(") && !handWrittenShell(rewind) &&
            rewind.contains("LazyColumn(") && entries.contains("LazyColumn(")
    }

    private fun insetsPolicy(sources: Map<String, String>): Boolean {
        val code = sources.mapValues { (_, v) -> codeOnly(v) }
        val hitFiles = code.filterValues { IN_INSET_PLATFORM.containsMatchIn(it) }.keys
        val all = code.values.joinToString("\n")
        val defs = Regex(Regex.escape("fun Modifier.bottomNavInset(")).findAll(all).count()
        val insets = code["Insets.kt"] ?: return false
        val ui = code["Ui.kt"] ?: return false
        return hitFiles == setOf("Insets.kt") &&
            defs == 1 &&
            insets.contains("WindowInsets.navigationBars.getBottom(LocalDensity.current)") &&
            insets.contains("if (navPx > 0) 0.dp else fallback") &&
            ui.contains("Column(Modifier.fillMaxSize().bottomNavInset()) {") &&
            !ui.contains("padding(bottom = 48.dp)")
    }

    private fun scrollIntentViaFramework(sources: Map<String, String>): Boolean {
        val ui = sources["Ui.kt"] ?: return false
        return ui.contains("listState.interactionSource.collectIsDraggedAsState()") &&
            !ui.contains("awaitEachGesture") &&
            !ui.contains("awaitFirstDown")
    }

    private val IN_INSET_PLATFORM = Regex("""statusBarsPadding\(\)|navigationBarsPadding\(\)|WindowInsets\.navigationBars""")

    /** 去掉行/块注释（只看代码；文档注释里的修饰符名不算命中）。 */
    private fun codeOnly(src: String): String = src.lines().joinToString("\n") { line ->
        val t = line.trimStart()
        if (t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) "" else {
            val idx = line.indexOf("//")
            if (idx >= 0) line.substring(0, idx) else line
        }
    }

    // ---------- 源码定位工具 ----------

    private fun mainSources(): Map<String, String> {
        val dir = mainSourceDir()
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".kt") }
            ?: error("读不到源码目录：${dir.absolutePath}")
        return files.associate { it.name to it.readText() }
    }

    private fun mainSourceDir(): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (rel in listOf("app/src/main/java/dev/pi/hub", "src/main/java/dev/pi/hub")) {
                val f = File(d, rel)
                if (f.isDirectory) return f
            }
            dir = d.parentFile
        }
        error("找不到 android 源码目录（工作目录=${File("").absolutePath}）")
    }

    private fun bodyOf(src: String, startMarker: String): String {
        val lines = src.lines()
        val start = lines.indexOfFirst { it.trimStart().startsWith(startMarker) }
        require(start >= 0) { "找不到函数起始：$startMarker" }
        var depth = 0
        var seenOpen = false
        val out = ArrayList<String>()
        for (i in start until lines.size) {
            val line = lines[i]
            out.add(line)
            for (ch in line) {
                if (ch == '{') {
                    depth++
                    seenOpen = true
                } else if (ch == '}') {
                    depth--
                }
            }
            if (seenOpen && depth <= 0) break
        }
        require(seenOpen && depth <= 0) { "找不到函数结尾：$startMarker" }
        return out.joinToString("\n")
    }
}
