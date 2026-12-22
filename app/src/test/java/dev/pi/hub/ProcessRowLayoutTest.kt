package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-23 过程行改版：
 * - 思考/工具调用正文左右更宽（收紧组体/行头/正文缩进）；
 * - 每条思考与工具调用都显示用时（完成用 durationMs，运行中用 elapsedMs 或本地计时）；
 * - 点击长思考标签或正文只折叠当前思考，走行级回锚，不再收起整组或跳到会话顶部。
 */
class ProcessRowLayoutTest {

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

    private fun source(name: String): String = repoFile("app/src/main/java/dev/pi/hub/$name").readText()

    private fun functionBody(src: String, needle: String): String {
        val start = src.indexOf(needle)
        require(start >= 0) { "找不到 $needle" }
        // 函数签名里有默认 lambda `= { ... }`：从参数列表收尾的 `) {` 找函数体，不能取第一个 `{`。
        val openMatch = Regex("""\)\s*\{""").find(src, start)
        require(openMatch != null) { "$needle 后没有函数体 `) {`" }
        val open = openMatch.range.last
        var depth = 0
        var i = open
        while (i < src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return src.substring(start, i + 1)
                }
            }
            i++
        }
        error("$needle 的函数体没闭合")
    }

    private fun widerLayout(src: String): Boolean {
        val pr = functionBody(src, "private fun ProcessReasoning(")
        val tool = functionBody(src, "private fun ToolRow(")
        return pr.contains(".padding(start = 16.dp, end = 0.dp, top = 2.dp)") &&
            !pr.contains("start = 28.dp") &&
            tool.contains(".padding(start = 4.dp, end = 0.dp, top = 7.dp, bottom = 5.dp)") &&
            tool.contains("Column(Modifier.padding(start = 10.dp))") &&
            tool.contains("modifier = Modifier.padding(start = 10.dp)") &&
            !tool.contains("start = 20.dp")
    }

    @Test
    fun `思考与工具调用正文左右更宽`() {
        val ui = source("Ui.kt")
        assertTrue("过程行缩进应收紧", widerLayout(ui))
        // 阴性控制：把正文缩进改回旧宽距必红
        assertFalse(
            "旧缩进仍判过（门假绿）",
            widerLayout(ui.replace(".padding(start = 16.dp, end = 0.dp, top = 2.dp)", ".padding(start = 28.dp, end = 4.dp, top = 2.dp)")),
        )
    }

    @Test
    fun `每条思考和工具调用都有用时标签`() {
        assertEquals("2.4s", thinkingDurationLabel(2_400, null))
        assertEquals("12s", thinkingDurationLabel(null, 12_000))
        assertEquals("", thinkingDurationLabel(null, null))
        assertEquals("45ms", toolDoneDurationLabel(45, null))
        assertEquals("2.4s", toolDoneDurationLabel(null, 2_400))
        assertEquals("", toolDoneDurationLabel(null, null))
        assertEquals("5s", toolRunningElapsedLabel(null, 5_000))
        assertEquals("12s", toolRunningElapsedLabel(12_000, 1_000))
        assertEquals("", toolRunningElapsedLabel(null, null))

        val ui = source("Ui.kt")
        val pr = functionBody(ui, "private fun ProcessReasoning(")
        val tool = functionBody(ui, "private fun ToolRow(")
        assertTrue(pr.contains("val took = thinkingDurationLabel(msg.durationMs, liveElapsedMs)"))
        assertTrue(pr.contains("Text(\"· \$took\""))
        assertTrue(tool.contains("toolDoneDurationLabel(msg.durationMs, msg.elapsedMs)"))
        assertTrue(tool.contains("toolRunningElapsedLabel(msg.elapsedMs, liveElapsedMs)"))
        assertTrue(tool.contains("t(\"ui.ranFor\""))
        // 工具卡不再因 tool_call/tool_start 各插一张而留下无耗时旧卡
        val vm = source("ViewModel.kt")
        assertTrue(vm.contains("val idx = s.messages.indexOfLast { it.role == \"tool\" && it.toolId == tid }"))
        assertFalse(vm.contains("toolDone = e.optString(\"type\") == ProtocolConst.EVENT_TOOL_CALL"))
    }

    private fun reasoningCollapseWiring(src: String): Boolean {
        val pr = functionBody(src, "private fun ProcessReasoning(")
        val proc = functionBody(src, "private fun ProcessItem(")
        val toggle = functionBody(src, "fun toggleReasoning(")
        return !pr.contains("onCollapse") &&
            Regex("onClick = toggle,").findAll(pr).count() >= 2 &&
            proc.contains("onToggleReasoning = { apply -> onToggleReasoning(msg.key, apply) }") &&
            !proc.contains("onCollapse = collapse") &&
            toggle.contains("reasoningHeight") &&
            toggle.contains("reasoningTopY") &&
            toggle.contains("listState.scrollBy(compensationScrollPx(") &&
            src.contains("val reasoningTopY = remember(st.currentId) { mutableStateMapOf<Long, Float>() }") &&
            src.contains("val reasoningHeight = remember(st.currentId) { mutableStateMapOf<Long, Int>() }")
    }

    @Test
    fun `点击长思考只折叠当前思考并做行级回锚`() {
        val ui = source("Ui.kt")
        assertTrue("思考折叠应独立且带行级回锚", reasoningCollapseWiring(ui))
        // 阴性控制：正文改回收起整组必红
        val bad = ui.replaceFirst("onClick = toggle,", "onClick = onCollapse,")
        assertFalse("正文仍收起整组却判过（门假绿）", reasoningCollapseWiring(bad))
        // 阴性控制：去掉行级回锚必红
        val noAnchor = ui.replaceFirst(
            "val reasoningTopY = remember(st.currentId) { mutableStateMapOf<Long, Float>() }",
            "val reasoningTopY = emptyMap<Long, Float>()",
        )
        assertFalse("没有思考行锚点却判过（门假绿）", reasoningCollapseWiring(noAnchor))
    }
}
