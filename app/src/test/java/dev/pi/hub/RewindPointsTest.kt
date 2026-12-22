package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rewind-any-point-r1（N6）：任意点位回退纯逻辑（`RewindPoints.kt`）+ 冻结 i18n 键表（PLAN §3）。
 *
 * 正控：混合树 `u1 → sys(u2 tag) → a2(aborted) → u3 → a3(toolCall) → tr1(toolResult) → a4`
 * ＋旧分支 `u9 → a9`，leaf=a4；分类 / landing / expectedLeaf / 当前 leaf / 旧支开关 / warning /
 * 过滤 / 坏 JSON / 环安全 / confirmPlan / rewindCommandText。
 * 阴控（坏样本断言必红）：user 落点用 entry.id、漏 toolResult/system/aborted、warning 恒无/恒有、
 * 旧支过滤失效、记账条目混入。
 */
class RewindPointsTest {

    /* ---------- 夹具构造 ---------- */

    private fun q(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun msgEntry(
        id: String,
        parentId: String?,
        role: String,
        text: String? = null,
        blocks: String? = null,
        stopReason: String? = null,
        toolCallId: String? = null,
        toolName: String? = null,
        isError: Boolean = false,
    ): String {
        val msg = ArrayList<String>()
        msg += "\"role\":" + q(role)
        if (blocks != null) msg += "\"content\":" + blocks
        else if (text != null) msg += "\"content\":" + q(text)
        if (stopReason != null) msg += "\"stopReason\":" + q(stopReason)
        if (toolCallId != null) msg += "\"toolCallId\":" + q(toolCallId)
        if (toolName != null) msg += "\"toolName\":" + q(toolName)
        if (isError) msg += "\"isError\":true"
        val out = ArrayList<String>()
        out += "\"id\":" + q(id)
        if (parentId != null) out += "\"parentId\":" + q(parentId)
        out += "\"type\":\"message\""
        out += "\"message\":{" + msg.joinToString(",") + "}"
        return "{" + out.joinToString(",") + "}"
    }

    private fun rawEntry(id: String, type: String, extra: String = ""): String =
        "{\"id\":" + q(id) + ",\"type\":" + q(type) + (if (extra.isBlank()) "" else "," + extra) + "}"

    /** 混合树原始条目（entries 原序 = append 序）。 */
    private fun mixedRaw(): List<String> = listOf(
        msgEntry("u1", null, "user", text = "hello"),
        msgEntry("u2", "u1", "user", text = "【pi:handoff:kickoff】brief body"),
        msgEntry("a2", "u2", "assistant", text = "partial answer", stopReason = "aborted"),
        msgEntry("u3", "a2", "user", text = "next question"),
        msgEntry(
            "a3",
            "u3",
            "assistant",
            blocks = "[{\"type\":\"toolCall\",\"id\":\"tc1\",\"name\":\"bash\"}]",
        ),
        msgEntry("tr1", "a3", "toolResult", text = "ok", toolCallId = "tc1", toolName = "bash"),
        msgEntry("a4", "tr1", "assistant", text = "final answer", stopReason = "stop"),
        msgEntry("u9", "u2", "user", text = "old question"),
        msgEntry("a9", "u9", "assistant", text = "old answer"),
    )

    private fun mixedPoints(includeOffPath: Boolean = false): List<RewindPoint> =
        rewindPointsFromEntries(parseRewindEntries(mixedRaw()), leafId = "a4", includeOffPath = includeOffPath)

    private fun byId(points: List<RewindPoint>): Map<String, RewindPoint> = points.associateBy { it.entryId }

    /* ---------- 解析 ---------- */

    @Test
    fun `parseRewindEntries 解析角色文本 stopReason toolCall 块与 custom_message`() {
        val raw = listOf(
            msgEntry("u1", null, "user", text = "hi"),
            msgEntry(
                "a1",
                "u1",
                "assistant",
                blocks = "[{\"type\":\"text\",\"text\":\"let me check\"}," +
                    "{\"type\":\"toolCall\",\"id\":\"tc1\",\"name\":\"read\"}," +
                    "{\"type\":\"toolCall\",\"id\":\"tc2\",\"name\":\"bash\"}]",
                stopReason = "toolUse",
            ),
            msgEntry("tr1", "a1", "toolResult", text = "done", toolCallId = "tc1", toolName = "read", isError = true),
            "{\"id\":\"cm1\",\"parentId\":\"tr1\",\"type\":\"custom_message\",\"customType\":\"x\",\"content\":\"injected\"}",
        )
        val parsed = parseRewindEntries(raw)
        assertEquals(4, parsed.size)
        val a1 = parsed.first { it.id == "a1" }
        assertEquals("let me check", a1.text)
        assertEquals(listOf("tc1", "tc2"), a1.toolCallIds)
        assertEquals(listOf("read", "bash"), a1.toolCallNames)
        assertEquals("toolUse", a1.stopReason)
        val tr1 = parsed.first { it.id == "tr1" }
        assertTrue(tr1.isError)
        assertEquals("tc1", tr1.toolCallId)
        assertEquals("read", tr1.toolName)
        val cm1 = parsed.first { it.id == "cm1" }
        assertEquals("custom_message", cm1.type)
        assertEquals("injected", cm1.text)
    }

    @Test
    fun `坏 JSON 行跳过不崩（缺 id 空串截断非对象）`() {
        val good = msgEntry("u1", null, "user", text = "ok")
        val bad = listOf(
            "",
            "   ",
            "{not json",
            "{\"id\":\"x1\",\"type\":\"message\",", // 截断
            "[]",
            "\"string\"",
            "\"null\"",
            "{\"type\":\"message\"}", // 缺 id
            "null",
            good,
        )
        val parsed = parseRewindEntries(bad)
        assertEquals(1, parsed.size)
        assertEquals("u1", parsed[0].id)
        assertNull(parseRewindEntry("{oops"))
        assertNull(parseRewindEntry("{\"id\":\"  \",\"type\":\"message\"}"))
    }

    /* ---------- 分类 / landing / expectedLeaf ---------- */

    @Test
    fun `活动路径顺序 root 到 leaf 且分类正确（user system interrupted assistant toolResult）`() {
        val pts = mixedPoints()
        assertEquals(listOf("u1", "u2", "a2", "u3", "a3", "tr1", "a4"), pts.map { it.entryId })
        assertTrue("活动路径点全部 onActivePath=true", pts.all { it.onActivePath })
        val m = byId(pts)
        // 分类
        assertEquals(REWIND_KIND_USER, m.getValue("u1").kind)
        assertEquals(REWIND_KIND_SYSTEM, m.getValue("u2").kind)
        assertEquals(REWIND_KIND_INTERRUPTED, m.getValue("a2").kind)
        assertEquals(REWIND_KIND_USER, m.getValue("u3").kind)
        assertEquals(REWIND_KIND_ASSISTANT, m.getValue("a3").kind)
        assertEquals(REWIND_KIND_TOOL_RESULT, m.getValue("tr1").kind)
        assertEquals(REWIND_KIND_ASSISTANT, m.getValue("a4").kind)
        // landing：user/system（含注入）⇒ before；assistant/中断/toolResult ⇒ at
        assertEquals(REWIND_LANDING_BEFORE, m.getValue("u1").landing)
        assertEquals(REWIND_LANDING_BEFORE, m.getValue("u2").landing)
        assertEquals(REWIND_LANDING_AT, m.getValue("a2").landing)
        assertEquals(REWIND_LANDING_BEFORE, m.getValue("u3").landing)
        assertEquals(REWIND_LANDING_AT, m.getValue("a3").landing)
        assertEquals(REWIND_LANDING_AT, m.getValue("tr1").landing)
        assertEquals(REWIND_LANDING_AT, m.getValue("a4").landing)
        // expectedLeaf：before ⇒ parentId（根为 null）；at ⇒ entryId
        assertNull(m.getValue("u1").expectedLeaf)
        assertEquals("u1", m.getValue("u2").expectedLeaf)
        assertEquals("a2", m.getValue("a2").expectedLeaf)
        assertEquals("a2", m.getValue("u3").expectedLeaf)
        assertEquals("a3", m.getValue("a3").expectedLeaf)
        assertEquals("tr1", m.getValue("tr1").expectedLeaf)
        assertEquals("a4", m.getValue("a4").expectedLeaf)
        // preview / labelKey / toolName
        assertEquals("hello", m.getValue("u1").preview)
        assertEquals("rewind.pickerKindUser", m.getValue("u1").labelKey)
        assertEquals("rewind.pickerKindSystem", m.getValue("u2").labelKey)
        assertEquals("rewind.pickerKindInterrupted", m.getValue("a2").labelKey)
        assertEquals("rewind.pickerKindToolCall", m.getValue("a3").labelKey)
        assertEquals("bash", m.getValue("a3").toolName)
        assertEquals("", m.getValue("a3").preview)
        assertEquals("rewind.pickerKindToolResult", m.getValue("tr1").labelKey)
        assertEquals("bash", m.getValue("tr1").toolName)
        assertEquals("rewind.pickerKindAssistant", m.getValue("a4").labelKey)
        assertEquals("final answer", m.getValue("a4").preview)
    }

    @Test
    fun `阴控 user 和 system 的落点用 entry id 是坏的（必须用 parentId）`() {
        val m = byId(mixedPoints())
        for (id in listOf("u1", "u2", "u3")) {
            val p = m.getValue(id)
            assertEquals(REWIND_LANDING_BEFORE, p.landing)
            assertNotEquals("before 落点不得是 entry 自身（会用 entry.id 即坏）", id, p.expectedLeaf)
        }
        assertEquals("u1", m.getValue("u2").expectedLeaf)
        assertEquals("a2", m.getValue("u3").expectedLeaf)
    }

    @Test
    fun `阴控 漏 toolResult system 或 aborted 任何一种都必红`() {
        val pts = mixedPoints()
        val kinds = pts.map { it.kind }.toSet()
        for (k in listOf(
            REWIND_KIND_USER,
            REWIND_KIND_SYSTEM,
            REWIND_KIND_ASSISTANT,
            REWIND_KIND_INTERRUPTED,
            REWIND_KIND_TOOL_RESULT,
        )) {
            assertTrue("缺 kind=$k 必须红", k in kinds)
        }
        val ids = pts.map { it.entryId }
        for (id in listOf("u2", "a2", "tr1")) assertTrue("漏 $id 必须红", id in ids)
        assertEquals("坏样本（漏 system/toolResult/interrupted）大小不符", 7, pts.size)
        // 坏样本：把 system 当普通 user（kind 不对）
        assertNotEquals(REWIND_KIND_USER, byId(pts).getValue("u2").kind)
    }

    /* ---------- 过滤 ---------- */

    @Test
    fun `记账条目与 role system 不列 custom_message 列为 customMessage`() {
        val raw = listOf(
            msgEntry("u1", null, "user", text = "hi"),
            msgEntry("s1", "u1", "system", text = ""),
            rawEntry("l1", "label", "\"parentId\":\"u1\""),
            rawEntry("m1", "model_change", "\"parentId\":\"u1\""),
            rawEntry("t1", "thinking_level_change", "\"parentId\":\"u1\""),
            rawEntry("c1", "context_edit", "\"parentId\":\"u1\""),
            rawEntry("us1", "usage", "\"parentId\":\"u1\""),
            rawEntry("cp1", "compaction", "\"parentId\":\"u1\""),
            rawEntry("bs1", "branch_summary", "\"parentId\":\"u1\""),
            rawEntry("cu1", "custom", "\"parentId\":\"u1\""),
            rawEntry("si1", "session_info", "\"parentId\":\"u1\""),
            "{\"id\":\"cm1\",\"parentId\":\"u1\",\"type\":\"custom_message\",\"content\":\"injected\"}",
            msgEntry("a1", "cm1", "assistant", text = "answer"),
        )
        val pts = rewindPointsFromEntries(parseRewindEntries(raw), leafId = "a1")
        assertEquals(listOf("u1", "cm1", "a1"), pts.map { it.entryId })
        val cm = pts.first { it.entryId == "cm1" }
        assertEquals(REWIND_KIND_CUSTOM, cm.kind)
        assertEquals(REWIND_LANDING_BEFORE, cm.landing)
        assertEquals("u1", cm.expectedLeaf)
        assertEquals("rewind.pickerKindCustom", cm.labelKey)
    }

    @Test
    fun `阴控 过滤失效（记账条目或 role system 混进列表）必红`() {
        val raw = listOf(
            msgEntry("u1", null, "user", text = "hi"),
            msgEntry("s1", "u1", "system", text = ""),
            rawEntry("l1", "label", "\"parentId\":\"u1\""),
            rawEntry("cp1", "compaction", "\"parentId\":\"u1\""),
            rawEntry("us1", "usage", "\"parentId\":\"u1\""),
            msgEntry("a1", "u1", "assistant", text = "answer"),
        )
        val ids = rewindPointsFromEntries(parseRewindEntries(raw), leafId = "a1").map { it.entryId }
        for (bad in listOf("s1", "l1", "cp1", "us1")) {
            assertFalse("过滤失效：$bad 不该被列为可回退点", bad in ids)
        }
        assertEquals(listOf("u1", "a1"), ids)
    }

    /* ---------- 旧分支开关 ---------- */

    @Test
    fun `默认只列活动路径 includeOffPath 打开后旧分支按 append 序追加且 onActivePath=false`() {
        val active = mixedPoints(includeOffPath = false)
        assertEquals(listOf("u1", "u2", "a2", "u3", "a3", "tr1", "a4"), active.map { it.entryId })
        val all = mixedPoints(includeOffPath = true)
        assertEquals(listOf("u1", "u2", "a2", "u3", "a3", "tr1", "a4", "u9", "a9"), all.map { it.entryId })
        val off = all.filter { !it.onActivePath }
        assertEquals(listOf("u9", "a9"), off.map { it.entryId })
        assertEquals(REWIND_KIND_USER, off[0].kind)
        assertEquals(REWIND_LANDING_BEFORE, off[0].landing)
        assertEquals("u2", off[0].expectedLeaf)
        assertEquals(REWIND_KIND_ASSISTANT, off[1].kind)
        assertEquals(REWIND_LANDING_AT, off[1].landing)
        assertEquals("a9", off[1].expectedLeaf)
    }

    @Test
    fun `阴控 旧支过滤失效（默认把旧分支列出来）必红`() {
        val ids = mixedPoints(includeOffPath = false).map { it.entryId }
        assertFalse("默认不得列旧分支 u9", "u9" in ids)
        assertFalse("默认不得列旧分支 a9", "a9" in ids)
        val withBranches = mixedPoints(includeOffPath = true).map { it.entryId }
        assertTrue("开关打开后旧分支必须可见", "u9" in withBranches && "a9" in withBranches)
    }

    /* ---------- warning ---------- */

    @Test
    fun `warning：悬空 toolCall 的 assistant 点带 dangling 补齐结果后消失`() {
        val m = byId(mixedPoints())
        // a3 只有 toolCall、路径到 a3 时还没有 tr1 ⇒ dangling
        assertEquals(REWIND_WARN_DANGLING_TOOL_CALL, m.getValue("a3").warning)
        // a4 的路径包含 a3(tc1) + tr1(tc1) ⇒ 已配对、无 warning
        assertNull(m.getValue("a4").warning)
        // tr1 自身路径也含 tc1 + tr1(tc1) ⇒ 无 warning
        assertNull(m.getValue("tr1").warning)
        // before 落点不评 warning（落点是 parentId，不走「停在悬空 toolCall 后」）
        assertNull(m.getValue("u3").warning)
        assertNull(m.getValue("a2").warning)
    }

    @Test
    fun `warning：多个 toolCall 只配一个结果时后续 toolResult 点仍 dangling`() {
        val raw = listOf(
            msgEntry("u1", null, "user", text = "q"),
            msgEntry(
                "a1",
                "u1",
                "assistant",
                blocks = "[{\"type\":\"toolCall\",\"id\":\"tc1\",\"name\":\"read\"}," +
                    "{\"type\":\"toolCall\",\"id\":\"tc2\",\"name\":\"bash\"}]",
            ),
            msgEntry("tr1", "a1", "toolResult", text = "r1", toolCallId = "tc1", toolName = "read"),
        )
        val m = byId(rewindPointsFromEntries(parseRewindEntries(raw), leafId = "tr1"))
        assertEquals(REWIND_WARN_DANGLING_TOOL_CALL, m.getValue("a1").warning)
        assertEquals("tr1 路径上 tc2 仍未配对 ⇒ 仍 dangling", REWIND_WARN_DANGLING_TOOL_CALL, m.getValue("tr1").warning)
    }

    @Test
    fun `阴控 warning 恒无或恒有都必红（dangling 与已配对必须可区分）`() {
        val m = byId(mixedPoints())
        assertTrue("悬空点必须带 warning", m.getValue("a3").warning != null)
        assertTrue("已配对点必须无 warning", m.getValue("a4").warning == null)
        assertNotEquals("warning 不得恒同一值", m.getValue("a3").warning, m.getValue("a4").warning)
        // 把 warning 改成恒无/恒有都与这条断言矛盾
        val allWarn = mixedPoints().all { it.warning == REWIND_WARN_DANGLING_TOOL_CALL }
        val noWarn = mixedPoints().all { it.warning == null }
        assertFalse("warning 恒有是坏实现", allWarn)
        assertFalse("warning 恒无是坏实现", noWarn)
    }

    /* ---------- 坏形状 / 环 / 缺父 ---------- */

    @Test
    fun `缺 parentId 或 parent 不存在仍安全降级`() {
        val raw = listOf(
            msgEntry("orphan", "missing-parent", "user", text = "hi"),
            msgEntry("a1", "orphan", "assistant", text = "ans"),
        )
        val pts = rewindPointsFromEntries(parseRewindEntries(raw), leafId = "a1")
        assertEquals(listOf("orphan", "a1"), pts.map { it.entryId })
        val m = byId(pts)
        assertEquals(REWIND_LANDING_BEFORE, m.getValue("orphan").landing)
        assertEquals("missing-parent", m.getValue("orphan").expectedLeaf)
        // 根 entry（parentId=null）也安全
        val root = rewindPointsFromEntries(parseRewindEntries(listOf(msgEntry("u0", null, "user", text = "hi"))), leafId = "u0")
        assertEquals(1, root.size)
        assertNull(root[0].expectedLeaf)
    }

    @Test
    fun `环与未知 leaf 不无限循环不崩`() {
        val cyclic = listOf(
            msgEntry("a", "b", "user", text = "a"),
            msgEntry("b", "a", "assistant", text = "b"),
        )
        val pts = rewindPointsFromEntries(parseRewindEntries(cyclic), leafId = "a")
        assertEquals(2, pts.size) // a→b→a 被 seen 截断
        // 未知 leaf ⇒ 活动路径空；默认空集，includeOffPath 时全部为旧分支
        val entries = parseRewindEntries(listOf(msgEntry("u1", null, "user", text = "hi")))
        assertTrue(rewindPointsFromEntries(entries, leafId = "nope").isEmpty())
        val off = rewindPointsFromEntries(entries, leafId = "nope", includeOffPath = true)
        assertEquals(1, off.size)
        assertFalse(off[0].onActivePath)
        // 空 entries
        assertTrue(rewindPointsFromEntries(emptyList(), leafId = "x").isEmpty())
        assertTrue(rewindPointsFromEntries(entries, leafId = null, includeOffPath = false).isEmpty())
    }

    /* ---------- confirmPlan / command / preview ---------- */

    @Test
    fun `rewindConfirmPlan 全部状态与文案键同 web（D1：流式走 abortFirst，不再 blocked）`() {
        // D1（R9）：流式中不再死拒 —— 给 CONFIRM + abortFirst，由 VM 先 abort 等 settled 再 /tree
        val busy = rewindConfirmPlan(streaming = true, readOnly = false, hasEntry = true)
        assertEquals(RewindConfirmAction.CONFIRM, busy.action)
        assertTrue("流式中应标 abortFirst（先 abort 再 /tree）", busy.abortFirst)
        assertFalse(busy.warn)
        assertNull(busy.messageKey)

        val ro = rewindConfirmPlan(streaming = false, readOnly = true, hasEntry = true)
        assertEquals(RewindConfirmAction.DISABLED, ro.action)
        assertEquals("rewind.confirmReadOnly", ro.messageKey)
        assertFalse(ro.abortFirst)

        val noEntry = rewindConfirmPlan(streaming = false, readOnly = false, hasEntry = false)
        assertEquals(RewindConfirmAction.DISABLED, noEntry.action)
        assertEquals("rewind.confirmNoEntry", noEntry.messageKey)

        val plain = rewindConfirmPlan(streaming = false, readOnly = false, hasEntry = true)
        assertEquals(RewindConfirmAction.CONFIRM, plain.action)
        assertFalse(plain.warn)
        assertFalse("非流式不需 abort", plain.abortFirst)
        assertNull(plain.messageKey)

        val warn = rewindConfirmPlan(
            streaming = false,
            readOnly = false,
            hasEntry = true,
            warning = REWIND_WARN_DANGLING_TOOL_CALL,
        )
        assertEquals(RewindConfirmAction.CONFIRM, warn.action)
        assertTrue("有 dangling warning ⇒ 确认文案拼 confirmWarnBody", warn.warn)
        assertFalse(
            "空串 warning 不算警告",
            rewindConfirmPlan(streaming = false, readOnly = false, hasEntry = true, warning = " ").warn,
        )
        // 只读 / 缺 entry 仍优先于流式（只读会话不该先去 abort）
        assertEquals(
            RewindConfirmAction.DISABLED,
            rewindConfirmPlan(streaming = true, readOnly = true, hasEntry = false).action,
        )
        assertEquals(
            RewindConfirmAction.DISABLED,
            rewindConfirmPlan(streaming = true, readOnly = false, hasEntry = false).action,
        )
    }

    @Test
    fun `rewindCommandText 与 editRewindCommand 同口径（trim 后 slash tree）`() {
        assertEquals("/tree a2", rewindCommandText("a2"))
        assertEquals("/tree a2", rewindCommandText("  a2  "))
        assertEquals("/tree 用户:e1", rewindCommandText("用户:e1"))
        assertEquals(editRewindCommand("a2"), rewindCommandText("a2"))
    }

    @Test
    fun `rewindPreview 取首个非空行并截断到 60 字`() {
        assertEquals("", rewindPreview(""))
        assertEquals("", rewindPreview("\n   \n"))
        assertEquals("second line", rewindPreview("\n   \nsecond line\nthird"))
        val long = "x".repeat(100)
        val p = rewindPreview(long)
        assertEquals(REWIND_PREVIEW_MAX + 1, p.length)
        assertTrue(p.endsWith("…"))
    }

    /* ---------- 冻结 i18n 键表（PLAN §3）与 PickerState ---------- */

    @Test
    fun `RewindPickerState 现算 points 且空 entries 视为 inactive`() {
        val entries = parseRewindEntries(mixedRaw())
        val closed = RewindPickerState(sessionId = "s1", entries = entries, leafId = "a4")
        assertFalse(closed.inactive)
        assertEquals(7, closed.points.size)
        assertFalse("默认不列旧分支", closed.points.any { !it.onActivePath })
        val withBranches = closed.copy(includeOffPath = true)
        assertEquals(9, withBranches.points.size)
        val empty = RewindPickerState(sessionId = "s1")
        assertTrue("空 entries 显示未激活，不假装有点位", empty.inactive)
        assertTrue(empty.points.isEmpty())
        assertFalse(RewindPickerState(sessionId = "s1", loading = true).inactive)
        assertFalse(RewindPickerState(sessionId = "s1", error = "boom").inactive)
    }

    @Test
    fun `PLAN §3 冻结 rewind 键 zh-CN 与 en 双表齐全且占位符一致`() {
        val keys = mapOf(
            "rewind.pickerTitle" to setOf<String>(),
            "rewind.pickerOpen" to emptySet(),
            "rewind.pickerAria" to emptySet(),
            "rewind.pickerSubtitle" to emptySet(),
            "rewind.pickerLoading" to emptySet(),
            "rewind.pickerEmpty" to emptySet(),
            "rewind.pickerInactive" to emptySet(),
            "rewind.pickerError" to setOf("message"),
            "rewind.pickerIncludeBranches" to emptySet(),
            "rewind.pickerCurrentLeaf" to emptySet(),
            "rewind.pickerGroupTurn" to setOf("n"),
            "rewind.pickerKindUser" to emptySet(),
            "rewind.pickerKindSystem" to emptySet(),
            "rewind.pickerKindAssistant" to emptySet(),
            "rewind.pickerKindInterrupted" to emptySet(),
            "rewind.pickerKindToolResult" to setOf("name"),
            "rewind.pickerKindToolCall" to setOf("name"),
            "rewind.pickerKindCustom" to emptySet(),
            "rewind.pickerLandingBefore" to emptySet(),
            "rewind.pickerLandingAt" to emptySet(),
            "rewind.pickerWarnDangling" to emptySet(),
            "rewind.pickerWarnUnsafe" to emptySet(),
            "rewind.confirmTitle" to emptySet(),
            "rewind.confirmBody" to emptySet(),
            "rewind.confirmWarnBody" to setOf("warning"),
            "rewind.confirmOk" to emptySet(),
            "rewind.confirmCancel" to emptySet(),
            "rewind.confirmBusy" to emptySet(),
            "rewind.confirmReadOnly" to emptySet(),
            "rewind.confirmNoEntry" to emptySet(),
            "rewind.done" to emptySet(),
            "rewind.failed" to setOf("message"),
            "rewind.menuHere" to emptySet(),
            "rewind.menuOpenPicker" to emptySet(),
            "rewind.menuEditBefore" to emptySet(),
        )
        val placeholderRe = Regex("""\{([A-Za-z0-9_]+)\}""")
        for ((k, expected) in keys) {
            val zh = ZH_CN[k] ?: throw AssertionError("zh-CN 缺键 $k")
            val en = EN[k] ?: throw AssertionError("en 缺键 $k")
            assertTrue("$k 空值", zh.isNotBlank() && en.isNotBlank())
            assertEquals(
                "$k 占位符集合不符",
                placeholderRe.findAll(zh).map { it.groupValues[1] }.toSet(),
                placeholderRe.findAll(en).map { it.groupValues[1] }.toSet(),
            )
            assertEquals("$k 占位符与冻结键表不符", expected, placeholderRe.findAll(zh).map { it.groupValues[1] }.toSet())
            // 冻结值抽检（改文案必红）
            assertNotEquals("$k zh 与 en 不该相同", zh, en)
        }
        assertEquals("回退到任意点位", ZH_CN["rewind.pickerTitle"])
        assertEquals("Rewind to any point", EN["rewind.pickerTitle"])
        assertEquals("{warning}\n\n仍要回退到此处吗？", ZH_CN["rewind.confirmWarnBody"])
        assertEquals("{warning}\n\nRewind here anyway?", EN["rewind.confirmWarnBody"])
        assertEquals("工具结果：{name}", ZH_CN["rewind.pickerKindToolResult"])
        assertEquals("Tool result: {name}", EN["rewind.pickerKindToolResult"])
    }
}
