package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dispatch-r14 A-PROCESS U1：历史 assistant 消息按服务端保序 `blocks` 展开 / 无 `blocks` 旧形状顺序对齐。
 *
 * 根因（`RESEARCH.md` §1）：旧 `parseHistoryMessages` 先把 `toolCalls` 输出成 tool 行、再输出 assistant，
 * 于是同一消息里的 `[thinking, text, toolCall]` 变成 `[tool, assistant]`，`buildDisplayItems` 把正文后的
 * tool 折进正文之前的旧过程组。纯函数 `historyAssistantRows` / `legacyHistoryBlocks` 承接顺序口径
 * （不依赖 org.json，JVM 可测）；`parseHistoryMessages` 的 JSON 接线用源码锚点 + 变异阴性控制覆盖。
 */
class HistoryBlocksTest {

    private fun assistant(text: String = "", reasoning: String = "") =
        ChatMessage(key = 0L, role = "assistant", text = text, reasoning = reasoning)

    private fun rows(
        blocks: List<HistoryBlock>,
        keyStart: Long = 1L,
        template: ChatMessage = assistant(),
    ) = historyAssistantRows(keyStart, blocks, template)

    @Test
    fun `blocks 保序：正文后的 toolCall 排在 assistant 之后（不折回旧过程组）`() {
        val template = ChatMessage(
            key = 0L, role = "assistant", entryId = "e1",
            turnIndex = 0, messageIndex = 1,
        )
        val (out, nextKey) = rows(
            listOf(
                HistoryBlock("thinking", text = "先想一下"),
                HistoryBlock("text", text = "正文汇报"),
                HistoryBlock("toolCall", toolId = "t1", toolName = "bash", toolArgs = "ls"),
            ),
            keyStart = 2L,
            template = template,
        )
        assertEquals(listOf("assistant", "tool"), out.map { it.role })
        assertEquals(2L, out[0].key)
        assertEquals("正文汇报", out[0].text)
        assertEquals("先想一下", out[0].reasoning)
        assertEquals("e1", out[0].entryId)
        assertEquals(0, out[0].turnIndex)
        assertEquals(1, out[0].messageIndex)
        assertEquals(3L, out[1].key)
        assertEquals("t1", out[1].toolId)
        assertEquals("bash", out[1].toolName)
        assertEquals("ls", out[1].toolArgs)
        assertTrue(out[1].toolDone)
        assertEquals(4L, nextKey)

        // 集成（展示层）：正文在两组之间，正文后的 tool 必须开新组而不是并回 grp0。
        val user = ChatMessage(key = 1L, role = "user", text = "查一下")
        val items = buildDisplayItems(listOf(user) + out, streaming = false)
        val groups = items.filterIsInstance<DisplayItem.Process>().map { it.group }
        assertEquals(2, groups.size)
        assertEquals(processGroupKey(user.key, 0), groups[0].key)
        assertEquals(processGroupKey(user.key, 1), groups[1].key)
        assertEquals(listOf(2L), groups[0].messages.map { it.key })
        assertEquals(0, groups[0].toolCount)
        assertEquals(1, groups[0].reasoningCount)
        assertEquals(listOf(3L), groups[1].messages.map { it.key })
        assertEquals(1, groups[1].toolCount)
        // 正文单条夹在两组之间：P(grp:0) | B(text) | P(grp:1)
        val singles = items.filterIsInstance<DisplayItem.Single>().map { it.msg.key }
        assertEquals(listOf(1L, 2L), singles)
    }

    @Test
    fun `blocks 多段：toolCall 切断 assistant，后段思考与正文独立成条`() {
        val (out, nextKey) = rows(
            listOf(
                HistoryBlock("thinking", text = "第一段想"),
                HistoryBlock("text", text = "中间汇报"),
                HistoryBlock("toolCall", toolId = "t1", toolName = "bash"),
                HistoryBlock("toolCall", toolId = "t2", toolName = "read"),
                HistoryBlock("thinking", text = "第二段想"),
                HistoryBlock("text", text = "最终回答"),
            ),
            keyStart = 10L,
        )
        assertEquals(listOf("assistant", "tool", "tool", "assistant"), out.map { it.role })
        assertEquals(listOf(10L, 11L, 12L, 13L), out.map { it.key })
        assertEquals("中间汇报", out[0].text)
        assertEquals("第一段想", out[0].reasoning)
        assertEquals("t1", out[1].toolId)
        assertEquals("t2", out[2].toolId)
        assertEquals("最终回答", out[3].text)
        assertEquals("第二段想", out[3].reasoning)
        assertEquals(14L, nextKey)
    }

    @Test
    fun `无 blocks 旧形状：先 assistant(text thinking) 再 toolCalls`() {
        val call = HistoryBlock("toolCall", toolId = "t1", toolName = "bash", toolArgs = "pwd")
        val blocks = legacyHistoryBlocks(text = "正文", thinking = "思考", toolCalls = listOf(call))
        assertEquals(listOf("thinking", "text", "toolCall"), blocks.map { it.type })

        val (out, nextKey) = rows(blocks, keyStart = 5L)
        assertEquals(listOf("assistant", "tool"), out.map { it.role })
        assertEquals(5L, out[0].key)
        assertEquals("正文", out[0].text)
        assertEquals("思考", out[0].reasoning)
        assertEquals(6L, out[1].key)
        assertEquals("t1", out[1].toolId)
        assertEquals(7L, nextKey)
    }

    @Test
    fun `阴性控制_旧顺序 tool 在前时展示层判据必红`() {
        // 旧口径（先 tool 再 assistant）在展示层确实会把 tool 折进正文前的组；判据必须能区分。
        val user = ChatMessage(key = 1L, role = "user", text = "查一下")
        fun u1ShapeOk(messages: List<ChatMessage>): Boolean {
            val items = buildDisplayItems(messages, streaming = false)
            val groups = items.filterIsInstance<DisplayItem.Process>().map { it.group }
            return groups.size == 2 && groups[0].toolCount == 0 && groups[1].toolCount == 1
        }
        val oldShape = listOf(
            user,
            ChatMessage(key = 2L, role = "tool", toolId = "t1", toolName = "bash", toolDone = true),
            ChatMessage(key = 3L, role = "assistant", text = "正文汇报", reasoning = "先想一下"),
        )
        assertFalse("旧顺序（tool 在 assistant 前）必须被 U1 判据判红", u1ShapeOk(oldShape))
        // 对照：修好后的顺序（assistant 先、tool 后）同一判据为真。
        val newShape = listOf(
            user,
            ChatMessage(key = 2L, role = "assistant", text = "正文汇报", reasoning = "先想一下"),
            ChatMessage(key = 3L, role = "tool", toolId = "t1", toolName = "bash", toolDone = true),
        )
        assertTrue("修好后的顺序应过 U1 判据", u1ShapeOk(newShape))
    }

    @Test
    fun `空块与空白正文被忽略`() {
        val (out, nextKey) = rows(
            listOf(
                HistoryBlock("text", text = "   "),
                HistoryBlock("thinking", text = ""),
                HistoryBlock("toolCall", toolId = null, toolName = null, toolArgs = ""),
            ),
            keyStart = 1L,
        )
        assertEquals(listOf("tool"), out.map { it.role })
        assertEquals("tool", out[0].toolName)
        assertEquals(null, out[0].toolArgs)
        assertEquals(2L, nextKey)
    }

    // ---------- R5：消息意外终止/错误收尾（空正文 error/aborted 也产出终态行） ----------

    @Test
    fun `R5 空正文 error 也产出终态行（errorMessage 原文保留）`() {
        val template = ChatMessage(
            key = 0L, role = "assistant", entryId = "e-err",
            turnIndex = 1, messageIndex = 2,
            stopReason = "error", errorMessage = "401 Unauthorized: invalid api key",
        )
        val (out, nextKey) = rows(listOf<HistoryBlock>(), keyStart = 7L, template = template)
        assertEquals(listOf("assistant"), out.map { it.role })
        assertEquals(7L, out[0].key)
        assertEquals("", out[0].text)
        assertEquals("error", out[0].stopReason)
        assertEquals("401 Unauthorized: invalid api key", out[0].errorMessage)
        assertEquals("e-err", out[0].entryId)
        assertEquals(8L, nextKey)
    }

    @Test
    fun `R5 tool-only 末尾追加承接行（aborted 空正文）`() {
        val template = ChatMessage(
            key = 0L, role = "assistant", entryId = "e-ab",
            stopReason = "aborted", errorMessage = "Operation aborted",
        )
        val (out, nextKey) = rows(
            listOf(HistoryBlock("toolCall", toolId = "t1", toolName = "bash")),
            keyStart = 3L,
            template = template,
        )
        assertEquals(listOf("tool", "assistant"), out.map { it.role })
        assertEquals(3L, out[0].key)
        assertEquals(4L, out[1].key)
        assertEquals("", out[1].text)
        assertEquals("aborted", out[1].stopReason)
        assertEquals("Operation aborted", out[1].errorMessage)
        assertEquals("e-ab", out[1].entryId)
        assertEquals(5L, nextKey)
    }

    @Test
    fun `R5 正文已有 assistant 时不追加第二条`() {
        val template = ChatMessage(
            key = 0L, role = "assistant",
            stopReason = "error", errorMessage = "502 Bad Gateway",
        )
        val (out, nextKey) = rows(listOf(HistoryBlock("text", text = "半句正文")), keyStart = 2L, template = template)
        assertEquals(listOf("assistant"), out.map { it.role })
        assertEquals("半句正文", out[0].text)
        assertEquals("502 Bad Gateway", out[0].errorMessage)
        assertEquals(3L, nextKey)
    }

    @Test
    fun `R5 正常 stop 空块不造空行（旧数据兼容）`() {
        val normal = rows(listOf<HistoryBlock>(), template = assistant().copy(stopReason = "stop"))
        assertTrue("正常 stop 的空块不应被过滤成错误行", normal.first.isEmpty())
        val legacy = rows(listOf<HistoryBlock>(), template = assistant())
        assertTrue("缺 stopReason/errorMessage 的旧数据不应多造空行", legacy.first.isEmpty())
    }

    @Test
    fun `R5 阴性控制_删掉空正文终态特判必红`() {
        fun hasTerminalRow(rows: List<ChatMessage>): Boolean =
            rows.any { it.role == "assistant" && it.errorMessage == "502" }
        val template = ChatMessage(key = 0L, role = "assistant", stopReason = "error", errorMessage = "502")
        val good = historyAssistantRows(5L, listOf<HistoryBlock>(), template).first
        assertTrue("新实现：空正文 error 必须产出终态行", hasTerminalRow(good))
        // 坏样本 = 删掉空正文终态特判的旧实现（不追加承接行）：同一判据必为假。
        val bad = historyAssistantRows(5L, listOf<HistoryBlock>(), ChatMessage(key = 0L, role = "assistant")).first
        assertFalse("坏样本：旧实现不产出终态行时判据必为假", hasTerminalRow(bad))
    }

    // ---------- 源码接线 + 阴性控制（parseHistoryMessages 依赖 org.json，JVM 侧走变异断言） ----------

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

    private fun parseBody(): String {
        val source = repoFile("app/src/main/java/dev/pi/hub/Api.kt").readText()
        val start = source.indexOf("internal fun parseHistoryMessages(")
        require(start >= 0) { "Api.kt 找不到 parseHistoryMessages" }
        // 取到下一个顶层声明（`internal data class`/`internal fun`）之前，足够覆盖函数体。
        val next = source.indexOf("\nfun ", start + 1).let { if (it < 0) source.length else it }
        return source.substring(start, next)
    }

    private fun parseWiringPresent(body: String): Boolean =
        body.contains("optJSONArray(\"blocks\")") &&
            body.contains("historyAssistantRows(") &&
            body.contains("legacyHistoryBlocks(") &&
            body.indexOf("optJSONArray(\"blocks\")") < body.indexOf("legacyHistoryBlocks(") &&
            body.indexOf("legacyHistoryBlocks(") < body.indexOf("historyAssistantRows(")

    @Test
    fun `源码锚点：parseHistoryMessages 读 blocks 保序并在缺省时走 legacy 顺序`() {
        val body = parseBody()
        assertTrue("parseHistoryMessages 应读 blocks 并接 historyAssistantRows/legacyHistoryBlocks", parseWiringPresent(body))

        // 变异 a：不读 `blocks`（退回旧字段）⇒ 谓词必红。
        val mutatedBlocks = body.replace("optJSONArray(\"blocks\")", "optJSONArray(\"legacyBlocks\")")
        assertFalse("不读 blocks 时应判红", parseWiringPresent(mutatedBlocks))
        // 变异 b：不走保序展开（仍自己直接按旧顺序吐行）⇒ 谓词必红。
        val mutatedRows = body.replace("historyAssistantRows(", "directRows(")
        assertFalse("不走 historyAssistantRows 时应判红", parseWiringPresent(mutatedRows))
        // 变异 c：旧形状不走 legacyHistoryBlocks（顺序口径没有可测出口）⇒ 谓词必红。
        val mutatedLegacy = body.replace("legacyHistoryBlocks(", "rawLegacy(")
        assertFalse("不走 legacyHistoryBlocks 时应判红", parseWiringPresent(mutatedLegacy))
    }

    @Test
    fun `源码锚点：parseHistoryMessages 读取 stopReason 与 errorMessage（含变异阴控）`() {
        val body = parseBody()
        fun readsTermFields(text: String): Boolean =
            text.contains("stopReason = m.optStringOrNull(\"stopReason\")") &&
                text.contains("errorMessage = m.optStringOrNull(\"errorMessage\")")
        assertTrue("parseHistoryMessages 应把 stopReason/errorMessage 读进 assistant template", readsTermFields(body))
        val dropped = body.replace("errorMessage = m.optStringOrNull(\"errorMessage\")", "errorMessage = null")
        assertFalse("不读 errorMessage 的坏样本必红", readsTermFields(dropped))
    }

    @Test
    fun `源码锚点：Ui 在正文条件外渲染终止条（含变异阴控）`() {
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        val start = ui.indexOf("\"assistant\" -> Column(")
        require(start >= 0) { "Ui.kt 找不到 assistant 分支" }
        val end = ui.indexOf("\"tool\", \"toolResult\" ->", start)
        val body = ui.substring(start, if (end > start) end else ui.length)
        fun rendersTerm(text: String): Boolean {
            val at = text.indexOf("val termNotice = terminationNoticeText(view)")
            return at >= 0 && at > text.indexOf("if (view.text.isNotBlank() || view.streaming || selected)")
        }
        assertTrue("Ui assistant 分支应在正文条件外渲染 terminationNoticeText", rendersTerm(body))
        val mutated = body.replace("val termNotice = terminationNoticeText(view)", "val termNotice = null as String?")
        assertFalse("去掉终止条渲染的坏样本必红", rendersTerm(mutated))
    }
}
