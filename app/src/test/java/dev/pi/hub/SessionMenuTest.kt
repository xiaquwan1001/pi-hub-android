package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * web-pin-menu-r1 U2：会话列表菜单精简 + 会话内内容菜单（对齐 web `#session-menu` / `#menu`）。
 *
 * 列表长按（ActionSheetTarget.SessionTarget）= 列表级操作：重命名 / 删除 / 回收槽位（标记不活跃）/
 * 多选（选择会话）/ 固定会话；内容级操作（复制为新分支 / 导出 HTML / 分享 / 压缩上下文 / 压缩前历史）
 * 移到会话内入口（ActionSheetTarget.SessionContentTarget，ChatTopBar 的会话菜单键触发）。
 * 阴性控制用源码变异断言（把内容级操作塞回列表菜单 / 删掉 ChatTopBar 接线 ⇒ 谓词必红）。
 */
class SessionMenuTest {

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

    private fun sliceBetween(source: String, startMarker: String, endMarker: String): String {
        val start = source.indexOf(startMarker)
        require(start >= 0) { "找不到 $startMarker" }
        val end = source.indexOf(endMarker, start)
        require(end > start) { "找不到 $endMarker" }
        return source.substring(start, end)
    }

    private fun blockOf(source: String, needle: String): String {
        val start = source.indexOf(needle)
        require(start >= 0) { "找不到 $needle" }
        val open = source.indexOf('{', start)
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

    private fun listMenuBlock(source: String): String =
        sliceBetween(source, "is ActionSheetTarget.SessionTarget -> ActionSheet(", "is ActionSheetTarget.SessionContentTarget -> SessionContentSheet(")

    private fun contentMenuBlock(source: String): String =
        source.substring(source.indexOf("private fun SessionContentSheet("))

    private val contentKeys = listOf("ui.forkAsBranch", "ui.exportHtml", "ui.share", "ui.compactContext", "ui.preCompactHistory")

    private fun listMenuOnly(source: String): Boolean {
        val block = listMenuBlock(source)
        val required = listOf(
            "ui.rename", "common.delete", "ui.reclaimInactive", "ui.unmarkInactive",
            "ui.multiSelectSessions", "ui.pinSession", "ui.unpin", "ui.copySessionInfo",
        )
        return required.all { block.contains("t(\"$it\")") } &&
            block.contains("vm.copySessionIndexInfo(target.item.id)") &&
            contentKeys.none { block.contains("t(\"$it\")") }
    }

    private fun contentMenuOrdered(source: String): Boolean {
        val block = contentMenuBlock(source)
        val keys = Regex("""SheetAction\(t\("([a-zA-Z.]+)"\)""").findAll(block).map { it.groupValues[1] }.toList()
        return keys == contentKeys &&
            block.contains("vm.forkSession(id)") &&
            block.contains("vm.exportSession(id, share = false)") &&
            block.contains("vm.shareSession(id)") &&
            block.contains("vm.compactSession(id)") &&
            block.contains("vm.openSessionEntries(id)")
    }

    private fun topbarSessionMenuWired(source: String): Boolean {
        val topBar = blockOf(source, "private fun ChatTopBar(")
        return source.contains("data class SessionContentTarget(val id: String, override val anchor: IntOffset) : ActionSheetTarget") &&
            topBar.contains("onSessionMenu: (IntOffset) -> Unit,") &&
            topBar.contains("Icons.Outlined.MoreHoriz") &&
            topBar.contains("clickable(role = Role.Button) { onSessionMenu(sessionMenuPress.lastPress) }") &&
            topBar.contains("trackPressPoint(sessionMenuPress)") &&
            source.contains("ActionSheetTarget.SessionContentTarget(id, anchor)")
    }

    @Test
    fun `列表菜单只留列表级操作`() {
        val source = mainSource("Ui.kt")
        assertTrue("SessionTarget 应只含列表级操作、不含内容级操作", listMenuOnly(source))
    }

    @Test
    fun `会话内菜单承接内容级操作且按序`() {
        val source = mainSource("Ui.kt")
        assertTrue("SessionContentTarget 应按序含 fork/export/share/compact/entries 且作用于当前会话 id", contentMenuOrdered(source))
    }

    @Test
    fun `ChatTopBar 会话菜单键接到当前会话`() {
        val source = mainSource("Ui.kt")
        assertTrue("ChatTopBar 应有会话菜单键（MoreHoriz + 触点）接到 SessionContentTarget(id, anchor)", topbarSessionMenuWired(source))
        val zh = repoFile("app/src/main/java/dev/pi/hub/StringsZhCn.kt").readText()
        val en = repoFile("app/src/main/java/dev/pi/hub/StringsEn.kt").readText()
        assertTrue("zh-CN 缺 ui.sessionMenu 文案", zh.contains("\"ui.sessionMenu\" to \"会话操作\""))
        assertTrue("en 缺 ui.sessionMenu 文案", en.contains("\"ui.sessionMenu\" to \"Session actions\""))
    }

    @Test
    fun `阴性控制_删掉会话行复制会话索引信息项必红`() {
        val source = mainSource("Ui.kt")
        assertTrue("基线源码应含会话行复制会话索引信息项", listMenuOnly(source))
        val line = "                SheetAction(t(\"ui.copySessionInfo\")) { vm.copySessionIndexInfo(target.item.id) },\n"
        val mutated = source.replace(line, "")
        assertTrue("变异应命中源码", mutated != source)
        assertFalse("删掉复制会话索引信息项后谓词应失败", listMenuOnly(mutated))
    }

    @Test
    fun `阴性控制_把内容级操作塞回列表菜单必红`() {
        val source = mainSource("Ui.kt")
        assertTrue("基线源码应满足列表菜单只留列表级操作", listMenuOnly(source))
        val mutated = source.replace(
            "                SheetAction(t(\"ui.rename\")) { renameTarget = target.item },",
            "                SheetAction(t(\"ui.rename\")) { renameTarget = target.item },\n" +
                "                SheetAction(t(\"ui.forkAsBranch\")) { vm.forkSession(target.item.id) },",
        )
        assertTrue("变异应命中源码", mutated != source)
        assertFalse("把 fork 塞回列表菜单后谓词应失败", listMenuOnly(mutated))
    }

    @Test
    fun `阴性控制_删掉ChatTopBar会话菜单接线必红`() {
        val source = mainSource("Ui.kt")
        assertTrue("基线源码应接线 ChatTopBar 会话菜单键", topbarSessionMenuWired(source))
        val mutated = source.replace("Icons.Outlined.MoreHoriz", "Icons.Outlined.Add")
        assertTrue("变异应命中源码", mutated != source)
        assertFalse("换掉会话菜单键图标接线后谓词应失败", topbarSessionMenuWired(mutated))
    }

    @Test
    fun `阴性控制_内容菜单顺序或目标会话改错必红`() {
        val source = mainSource("Ui.kt")
        assertTrue("基线源码内容菜单应按序", contentMenuOrdered(source))
        val mutated = source.replace("SheetAction(t(\"ui.forkAsBranch\")) { vm.forkSession(id) },", "SheetAction(t(\"ui.forkAsBranch\")) { vm.forkSession(\"\") },")
        assertTrue("变异应命中源码", mutated != source)
        assertFalse("内容菜单不再作用于当前会话 id 时谓词应失败", contentMenuOrdered(mutated))
        assertEquals(
            "内容级键集合应与 web 会话内入口一致",
            contentKeys,
            listOf("ui.forkAsBranch", "ui.exportHtml", "ui.share", "ui.compactContext", "ui.preCompactHistory"),
        )
    }
}
