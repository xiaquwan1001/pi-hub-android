package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 宿主主机目录浏览器复用（client-audit 20261224 02-framework-reuse R1 / A1、A2）：
 * - `HostDirBrowser` 是单选（`FolderPickerDialog`）与多选（`GroupDirPickerSection`）共用的唯一 UI 骨架；
 * - `pathParent` 与 `pickerJoinDir` 全仓各只定义一次（`GroupDirPicker.kt`），Ui.kt 不再另写一套；
 * - 每条判据带阴性控制（删调用 / 注入重复定义必红）。
 */
class HostDirBrowserTest {

    @Test
    fun `HostDirBrowser 被单选与多选两处调用且定义唯一`() {
        val sources = mainSources()
        assertTrue("HostDirBrowser 装配未通过", hostDirBrowserWiring(sources))
        assertEquals(
            "HostDirBrowser 定义应只有 1 处",
            1,
            Regex(Regex.escape("fun HostDirBrowser(")).findAll(sources.values.joinToString("\n")).count(),
        )
        // 阴控 a) 删掉 FolderPickerDialog 的调用 ⇒ 红
        val ui = sources.getValue("Ui.kt")
        val noFolderCall = sources + (
            "Ui.kt" to ui.replace(
                bodyOf(ui, "private fun FolderPickerDialog("),
                // 只删第一处调用（FolderPickerDialog 体内），保留 GroupDirPickerSection 的
                bodyOf(ui, "private fun FolderPickerDialog(").replaceFirst("HostDirBrowser(", "Column("),
            )
            )
        assertFalse("阴控：删单选文件夹调用必须判红", hostDirBrowserWiring(noFolderCall))
        // 阴控 b) 删掉 GroupDirPickerSection 的调用 ⇒ 红
        val noGroupCall = sources + (
            "Ui.kt" to ui.replace(
                bodyOf(ui, "private fun GroupDirPickerSection("),
                bodyOf(ui, "private fun GroupDirPickerSection(").replaceFirst("HostDirBrowser(", "Column("),
            )
            )
        assertFalse("阴控：删多选分组目录调用必须判红", hostDirBrowserWiring(noGroupCall))
        // 阴控 c) 注入重复定义 ⇒ 红（定义唯一性判据）
        val dupDef = sources + ("Ui.kt" to (ui + "\n@Composable internal fun HostDirBrowser(x: Int) = Unit\n"))
        assertFalse("阴控：注入重复 HostDirBrowser 定义必须判红", hostDirBrowserWiring(dupDef))
    }

    @Test
    fun `pathParent 与 pickerJoinDir 全仓各只定义一次且在 GroupDirPicker`() {
        val sources = mainSources()
        assertTrue("路径函数唯一性未通过", uniquePathHelpers(sources))
        val gdp = sources.getValue("GroupDirPicker.kt")
        assertTrue("GroupDirPicker.kt 缺 pickerJoinDir", gdp.contains("internal fun pickerJoinDir("))
        assertTrue("GroupDirPicker.kt 缺 pathParent", gdp.contains("internal fun pathParent("))
        assertFalse("Ui.kt 不应再定义 pathParent", sources.getValue("Ui.kt").contains("fun pathParent("))
        // 阴控：把重复 pathParent 注入 Ui.kt ⇒ 红
        val dupParent = sources + (
            "Ui.kt" to (sources.getValue("Ui.kt") + "\ninternal fun pathParent(path: String): String = \"\"\n")
            )
        assertFalse("阴控：注入重复 pathParent 必须判红", uniquePathHelpers(dupParent))
        // 阴控：把重复 pickerJoinDir 注入另一文件 ⇒ 红
        val dupJoin = sources + ("HostDirBrowser.kt" to (sources.getValue("HostDirBrowser.kt") + "\ninternal fun pickerJoinDir(a: String, b: String): String = a\n"))
        assertFalse("阴控：注入重复 pickerJoinDir 必须判红", uniquePathHelpers(dupJoin))
    }

    @Test
    fun `路径上溯与拼接互为逆运算`() {
        assertEquals("/home/u", pathParent("/home/u/work"))
        assertEquals("/home/u/work", pickerJoinDir(pathParent("/home/u/work"), "work"))
        assertEquals("/home/u", pickerJoinDir(pathParent("/home/u/"), "u"))
        assertEquals("", pathParent("/"))
        assertEquals("", pathParent("/a"))
        assertEquals("/", pickerJoinDir("/", " "))
        assertEquals("/work", pickerJoinDir("/", "work"))
        assertEquals("/home/u", pickerJoinDir("/home/u/", " "))
    }

    // ---------- 判据（阴控复用同一批谓词） ----------

    private fun hostDirBrowserWiring(sources: Map<String, String>): Boolean {
        val ui = sources["Ui.kt"] ?: return false
        val all = sources.values.joinToString("\n")
        val defs = Regex(Regex.escape("fun HostDirBrowser(")).findAll(all).count()
        val folder = bodyOf(ui, "private fun FolderPickerDialog(")
        val group = bodyOf(ui, "private fun GroupDirPickerSection(")
        return defs == 1 && folder.contains("HostDirBrowser(") && group.contains("HostDirBrowser(")
    }

    private fun uniquePathHelpers(sources: Map<String, String>): Boolean {
        val all = sources.values.joinToString("\n")
        val parents = Regex(Regex.escape("fun pathParent(")).findAll(all).count()
        val joins = Regex(Regex.escape("fun pickerJoinDir(")).findAll(all).count()
        val gdp = sources["GroupDirPicker.kt"] ?: return false
        return parents == 1 && joins == 1 &&
            gdp.contains("internal fun pathParent(") && gdp.contains("internal fun pickerJoinDir(")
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

    /** 按花括号配对抽函数体（与 PlatformReuseBoundaryTest 同口径）。 */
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
