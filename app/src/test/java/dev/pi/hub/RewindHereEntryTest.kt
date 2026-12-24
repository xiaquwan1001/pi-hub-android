package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rewind-entry（user-todo-20261221-r3 需求 6 + 系统通知追加）：安卓端长按「回到此处」入口覆盖。
 *
 * - 过程块（思考 / 工具调用 / 工具输出）：`ChatMessage.entryId` 映射（toolCall 无独立 entry，锚定所属
 *   assistant message；`historyAssistantRows` / `parseHistoryMessages` 负责承接）；
 * - 已进入对话的系统通知（`【pi:…】` 注入 user 行）与 `custom_message`：landing 对照 pi 原生
 *   `resolveTreeNavigationTarget`（user / 系统通知 / custom_message ⇒ before，leaf=parentId；
 *   assistant / 中断 / toolResult ⇒ at，leaf=entry.id）；
 * - 缺 entryId（旧会话 / 流式中未落盘）走 `rewind.confirmNoEntry` 诚实提示，不假入口、不伪造锚点；
 * - UI 静态锚点：combinedClickable 长按 + 触控 ≥40dp + contentDescription + 复用冻结键 `rewind.menuHere`。
 *
 * 阴控（破坏任一条必红）：tool 行丢 entryId、独立 toolResult 行漏 entryId、系统通知/custom_message
 * 落点用 entry 自身、缺 entryId 静默或假锚点、UI 缺长按/触控/无障碍/菜单锚点、VM 不走纯判据。
 */
class RewindHereEntryTest {

    /* ---------- 夹具 ---------- */

    private fun q(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun msgEntry(
        id: String,
        parentId: String?,
        role: String,
        text: String,
        stopReason: String? = null,
    ): String = buildString {
        append("{\"id\":").append(q(id))
        if (parentId != null) append(",\"parentId\":").append(q(parentId))
        append(",\"type\":\"message\",\"message\":{\"role\":").append(q(role))
        append(",\"content\":").append(q(text))
        if (stopReason != null) append(",\"stopReason\":").append(q(stopReason))
        append("}}")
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

    /** 取 `private fun <name>(` 到下一个列 0 的 `}`（源码锚点用）。 */
    private fun funBody(source: String, signaturePrefix: String): String {
        val start = source.indexOf(signaturePrefix)
        require(start >= 0) { "找不到 $signaturePrefix" }
        val end = source.indexOf("\n}\n", start)
        require(end > start) { "$signaturePrefix 函数体未闭合" }
        return source.substring(start, end + 3)
    }

    /** 取 `    fun <name>(` 到下一个缩进 4 格的 `}`（类成员函数体，源码锚点用）。 */
    private fun memberFunBody(source: String, signaturePrefix: String): String {
        val start = source.indexOf(signaturePrefix)
        require(start >= 0) { "找不到 $signaturePrefix" }
        val end = source.indexOf("\n    }\n", start)
        require(end > start) { "$signaturePrefix 函数体未闭合" }
        return source.substring(start, end + 7)
    }

    /** 取两段标记之间的源码（parseHistoryMessages 的 toolResult 分支用）。 */
    private fun between(source: String, from: String, to: String): String {
        val start = source.indexOf(from)
        require(start >= 0) { "找不到起点 $from" }
        val end = source.indexOf(to, start + from.length)
        require(end > start) { "找不到终点 $to" }
        return source.substring(start, end)
    }

    /* ---------- 纯函数：锚点判据 ---------- */

    @Test
    fun `rewindHereEntryId 非空 trim 保留，空白或 null 返回 null（缺 entryId 不假锚点）`() {
        assertEquals("a3", rewindHereEntryId("a3"))
        assertEquals("a3", rewindHereEntryId("  a3  "))
        assertNull(rewindHereEntryId(null))
        assertNull(rewindHereEntryId(""))
        assertNull(rewindHereEntryId("   "))
        // 阴控：空白串当 entry 是坏实现（会发出 `/tree ` 空命令）
        assertNotEquals("", rewindHereEntryId("   "))
    }

    @Test
    fun `缺 entryId 走 rewindConfirmPlan 的 confirmNoEntry，不静默不假入口`() {
        val missing = rewindConfirmPlan(streaming = false, readOnly = false, hasEntry = rewindHereEntryId(null) != null)
        assertEquals(RewindConfirmAction.DISABLED, missing.action)
        assertEquals("rewind.confirmNoEntry", missing.messageKey)
        val blank = rewindConfirmPlan(streaming = false, readOnly = false, hasEntry = rewindHereEntryId(" ") != null)
        assertEquals("rewind.confirmNoEntry", blank.messageKey)
        // 有锚点 ⇒ 二次确认（D1：流式中也给确认，只是 abortFirst=true；只读仍 priority 拦住）
        val ok = rewindConfirmPlan(streaming = false, readOnly = false, hasEntry = rewindHereEntryId("a3") != null)
        assertEquals(RewindConfirmAction.CONFIRM, ok.action)
        assertFalse(ok.abortFirst)
        val busy = rewindConfirmPlan(streaming = true, readOnly = false, hasEntry = true)
        assertEquals(RewindConfirmAction.CONFIRM, busy.action)
        assertTrue("D1：流式中不复拒，改标 abortFirst", busy.abortFirst)
        assertEquals(
            RewindConfirmAction.DISABLED,
            rewindConfirmPlan(streaming = false, readOnly = true, hasEntry = true).action,
        )
        // 阴控：缺 entryId 若给出 CONFIRM（假入口）必红
        assertNotEquals(RewindConfirmAction.CONFIRM, missing.action)
    }

    /* ---------- 映射：thinking / toolCall 块 → 所属 assistant message entryId ---------- */

    @Test
    fun `historyAssistantRows 把所属 assistant entryId 映射到 thinking 行与 tool 行`() {
        val template = ChatMessage(key = 0L, role = "assistant", entryId = "a3")
        val (rows, _) = historyAssistantRows(
            keyStart = 10L,
            blocks = listOf(
                HistoryBlock("thinking", text = "先想一下"),
                HistoryBlock("toolCall", toolId = "tc1", toolName = "bash", toolArgs = "ls"),
                HistoryBlock("toolCall", toolId = "tc2", toolName = "read"),
                HistoryBlock("text", text = "汇报"),
            ),
            assistant = template,
        )
        assertEquals(listOf("assistant", "tool", "tool", "assistant"), rows.map { it.role })
        val reasoningRow = rows[0]
        assertTrue(reasoningRow.reasoning.isNotBlank())
        assertEquals("思考块锚定所属 assistant entryId", "a3", reasoningRow.entryId)
        for (tool in rows.filter { it.role == "tool" }) {
            assertEquals("toolCall 块锚定所属 assistant entryId（无独立 entry）", "a3", tool.entryId)
        }
        assertEquals("最后一段正文仍带 assistant entryId", "a3", rows[3].entryId)
        // 过程组（展示层）里的所有过程行都带锚点 ⇒ 长按入口都能定位
        val user = ChatMessage(key = 1L, role = "user", text = "q")
        val items = buildDisplayItems(listOf(user) + rows, streaming = false)
        val processMsgs = items.filterIsInstance<DisplayItem.Process>().flatMap { it.group.messages }
        assertTrue("过程组里应有思考行与工具行", processMsgs.any { it.reasoning.isNotBlank() } && processMsgs.any { it.role == "tool" })
        assertTrue("过程组每行都必须带 entryId", processMsgs.isNotEmpty() && processMsgs.all { it.entryId == "a3" })

        // 阴控：旧实现（tool 行不承接 entryId）⇒ 谓词/断言必红
        val badRows = rows.map { if (it.role == "tool") it.copy(entryId = null) else it }
        assertEquals(
            "旧实现 tool 行丢 entryId",
            listOf("a3", null, null, "a3"),
            badRows.map { it.entryId },
        )
        assertFalse("过程组全锚定判据必须能识别坏样本", badRows.all { it.entryId != null })
    }

    @Test
    fun `无 entryId 的模板（旧会话）映射出 null 而不是编造`() {
        val template = ChatMessage(key = 0L, role = "assistant", entryId = null)
        val (rows, _) = historyAssistantRows(
            keyStart = 1L,
            blocks = listOf(
                HistoryBlock("thinking", text = "想"),
                HistoryBlock("toolCall", toolId = "tc1", toolName = "bash"),
            ),
            assistant = template,
        )
        assertTrue("旧会话无锚点时所有行都保持 null", rows.all { it.entryId == null })
        assertNull("不编造锚点（点了会走 confirmNoEntry）", rewindHereEntryId(rows.first().entryId))
    }

    /* ---------- 源码锚点：parseHistoryMessages 的 entryId 接线（org.json 在 JVM 是桩） ---------- */

    private fun historyEntryWiring(body: String): Boolean {
        // ① historyAssistantRows：tool 行承接 assistant.entryId
        val assistantFn = body.indexOf("internal fun historyAssistantRows(")
        val assistantEnd = body.indexOf("internal fun legacyHistoryBlocks(", assistantFn)
        val assistantSlice = if (assistantFn >= 0 && assistantEnd > assistantFn) body.substring(assistantFn, assistantEnd) else ""
        if (!assistantSlice.contains("entryId = assistant.entryId,")) return false
        // ② toolResult 分支：独立行带自身 entryId；并回工具卡的 copy 不覆盖 entryId
        val toolResult = between(body, "\"toolResult\" -> if (text.isNotBlank()) {", "\n        }\n    }\n    return out")
        val mergeCopy = between(toolResult, "out[idx] = done.copy(", "toolDone = true,\n                    )")
        if (mergeCopy.contains("entryId =")) return false
        val standalone = between(toolResult, "out += ChatMessage(", "toolDone = true,")
        return standalone.contains("entryId = entryId,")
    }

    @Test
    fun `源码锚点：parseHistoryMessages 承接 toolCall 与独立 toolResult 的 entryId（含变异阴控）`() {
        val body = repoFile("app/src/main/java/dev/pi/hub/Api.kt").readText()
        assertTrue("Api.kt 应把 assistant entryId 映射进 tool 行并给独立 toolResult 行自身 entryId", historyEntryWiring(body))
        // 变异 a：tool 行不承接 entryId（旧实现）⇒ 必红
        assertFalse(
            "tool 行丢 entryId 必须判红",
            historyEntryWiring(body.replace("entryId = assistant.entryId,", "// removed")),
        )
        // 变异 b：独立 toolResult 行漏自身 entryId ⇒ 必红
        assertFalse(
            "独立 toolResult 行漏 entryId 必须判红",
            historyEntryWiring(body.replace("entryId = entryId,\n                        toolName = toolName,", "toolName = toolName,")),
        )
        // 变异 c：并回工具卡时覆盖 entryId（把 assistant 锚点换成 toolResult 自己的 id）⇒ 必红
        assertFalse(
            "并回工具卡覆盖 entryId 必须判红",
            historyEntryWiring(body.replace("out[idx] = done.copy(\n                        text = text,", "out[idx] = done.copy(\n                        entryId = entryId,\n                        text = text,")),
        )
    }

    /* ---------- 系统通知 / custom_message：landing 对照 pi 原生 ---------- */

    @Test
    fun `系统通知（【pi 注入 user）与 custom_message 的 landing 为 before（leaf=parentId）`() {
        val raw = listOf(
            msgEntry("u1", null, "user", "第一问"),
            msgEntry("sys1", "u1", "user", "【pi:handoff:kickoff】brief body"),
            "{\"id\":\"cm1\",\"parentId\":\"sys1\",\"type\":\"custom_message\",\"content\":[{\"type\":\"text\",\"text\":\"注入说明\"}]}",
            msgEntry("a1", "cm1", "assistant", "答一"),
            msgEntry("u2", "a1", "user", "第二问"),
            msgEntry("a2", "u2", "assistant", "答二（中断）", stopReason = "aborted"),
        )
        val pts = rewindPointsFromEntries(parseRewindEntries(raw), leafId = "a2").associateBy { it.entryId }
        assertEquals(listOf("u1", "sys1", "cm1", "a1", "u2", "a2"), pts.keys.toList())

        val sys = pts.getValue("sys1")
        assertEquals(REWIND_KIND_SYSTEM, sys.kind)
        assertEquals(REWIND_LANDING_BEFORE, sys.landing)
        assertEquals("系统通知 before ⇒ leaf 回 parentId", "u1", sys.expectedLeaf)
        assertEquals("rewind.pickerKindSystem", sys.labelKey)

        val custom = pts.getValue("cm1")
        assertEquals(REWIND_KIND_CUSTOM, custom.kind)
        assertEquals(REWIND_LANDING_BEFORE, custom.landing)
        assertEquals("custom_message before ⇒ leaf 回 parentId", "sys1", custom.expectedLeaf)
        assertEquals("rewind.pickerKindCustomMessage", custom.labelKey)

        // 对照：assistant / 中断 ⇒ at（leaf=entry 自身）
        assertEquals(REWIND_LANDING_AT, pts.getValue("a1").landing)
        assertEquals("a1", pts.getValue("a1").expectedLeaf)
        assertEquals(REWIND_KIND_INTERRUPTED, pts.getValue("a2").kind)
        assertEquals(REWIND_LANDING_AT, pts.getValue("a2").landing)
        assertEquals("a2", pts.getValue("a2").expectedLeaf)

        // UI 直达入口复用同一条 /tree 命令（系统通知用自身 entryId；不猜 landing）
        assertEquals("/tree sys1", rewindCommandText(rewindHereEntryId("sys1")!!))
        assertEquals("/tree cm1", rewindCommandText("cm1"))

        // 阴控：系统通知/custom_message 落点用 entry 自身（at 口径）是坏实现，必红
        assertNotEquals(sys.entryId, sys.expectedLeaf)
        assertNotEquals(custom.entryId, custom.expectedLeaf)
        assertNotEquals(REWIND_LANDING_AT, sys.landing)
        assertNotEquals(REWIND_LANDING_AT, custom.landing)
    }

    /* ---------- UI 静态锚点 ---------- */

    private fun rewindEntryUiWiring(source: String): Boolean {
        val notify = funBody(source, "private fun NotifyTagRow(")
        if (!notify.contains("combinedClickable(")) return false
        if (!notify.contains(".heightIn(min = TOUCH_TARGET_MIN_DP.dp)")) return false
        if (!notify.contains("semantics { contentDescription = Strings.t(\"rewind.menuHereAria\") }")) return false
        if (!notify.contains("RewindHereMenu(")) return false
        if (!source.contains("NotifyTagRow(tag = notifyTag, msgKey = msg.key, onRewindHere = onRewindHere)")) return false
        for (fn in listOf("private fun ProcessReasoning(", "private fun ToolRow(", "private fun ToolResultRow(")) {
            val slice = funBody(source, fn)
            if (!slice.contains("combinedClickable(")) return false
            if (!slice.contains(".heightIn(min = TOUCH_TARGET_MIN_DP.dp)")) return false
            if (!slice.contains("onRewindHere: (() -> Unit)? = null")) return false
            if (!slice.contains("RewindHereMenu(")) return false
        }
        val processItem = funBody(source, "private fun ProcessItem(")
        if (!processItem.contains("onRewindHere: (ChatMessage) -> Unit = {}")) return false
        if (Regex("onRewindHere\\(msg\\)").findAll(processItem).count() < 3) return false
        if (!source.contains("onRewindHere = { msg -> vm.startRewindHere(msg) }")) return false
        return true
    }

    @Test
    fun `UI 静态锚点：过程块与系统通知长按入口（combinedClickable+40dp+无障碍+RewindHereMenu）`() {
        val source = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        assertTrue("Ui.kt 长按入口锚点应齐全", rewindEntryUiWiring(source))
        // 阴控：任一坏样本（去长按 / 去触控下限 / 去无障碍 / 去菜单 / 忘传给 ProcessItem）必红
        assertFalse("NotifyTagRow 去 combinedClickable 必红", rewindEntryUiWiring(source.replaceFirst("combinedClickable(\n                    onClick = { expanded = !expanded },", "clickable {")))
        assertFalse(
            "去触控下限必红",
            // 只拆 NotifyTagRow 体内的那一处（Ui.kt 前面还有其它 40dp 热区，全文 replaceFirst 会拆错函数）
            rewindEntryUiWiring(
                source.replaceFirst(
                    funBody(source, "private fun NotifyTagRow("),
                    funBody(source, "private fun NotifyTagRow(").replaceFirst(".heightIn(min = TOUCH_TARGET_MIN_DP.dp)", "// no min height"),
                ),
            ),
        )
        assertFalse(
            "去无障碍 contentDescription 必红",
            rewindEntryUiWiring(source.replaceFirst("semantics { contentDescription = Strings.t(\"rewind.menuHereAria\") }", "")),
        )
        assertFalse(
            "去 RewindHereMenu 必红",
            rewindEntryUiWiring(source.replaceFirst("RewindHereMenu(", "RemovedMenu(")),
        )
        assertFalse(
            "过程块没接 vm.startRewindHere 必红",
            rewindEntryUiWiring(source.replace("onRewindHere = { msg -> vm.startRewindHere(msg) }", "// removed")),
        )
    }

    @Test
    fun `VM 源码锚点：startRewindHere 过 rewindHereEntryId 与 requestRewindConfirm（确认执行复用）`() {
        val vm = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()
        val slice = memberFunBody(vm, "fun startRewindHere(")
        assertTrue("startRewindHere 应过 rewindHereEntryId", slice.contains("rewindHereEntryId(msg.entryId)"))
        assertTrue("startRewindHere 应走 requestRewindConfirm（统一判据+二次确认）", slice.contains("requestRewindConfirm("))
        // 阴控：跳过纯判据直接 requestRewindConfirm(msg.entryId)（旧实现）⇒ 必红
        val mutated = vm.replace(
            "rewindHereEntryId(msg.entryId)",
            "msg.entryId",
        )
        val mutatedSlice = memberFunBody(mutated, "fun startRewindHere(")
        assertFalse("不过 rewindHereEntryId 必红", mutatedSlice.contains("rewindHereEntryId(msg.entryId)"))
        assertFalse("坏样本必须有 requestRewindConfirm 作对照", !mutatedSlice.contains("requestRewindConfirm("))
    }

    /* ---------- i18n ---------- */

    @Test
    fun `i18n 新增 rewind_menuHereAria 与冻结键 rewind_menuHere zh-CN 与 en 齐全且对称`() {
        val zh = ZH_CN["rewind.menuHereAria"]
        val en = EN["rewind.menuHereAria"]
        assertTrue("zh-CN 缺 rewind.menuHereAria", !zh.isNullOrBlank())
        assertTrue("en 缺 rewind.menuHereAria", !en.isNullOrBlank())
        assertNotEquals("zh/en 不得同值", zh, en)
        // 菜单项复用冻结键（不得新造文案键替代）
        assertEquals("回退到此处", ZH_CN["rewind.menuHere"])
        assertEquals("Rewind to here", EN["rewind.menuHere"])
    }
}
