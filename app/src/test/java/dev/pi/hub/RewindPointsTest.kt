package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rewind-any-point-r1（N6）+ rewind-fidelity-r1（A lane）：任意点位回退纯逻辑（`RewindPoints.kt`）
 * + 冻结 i18n 键表。
 *
 * 正控：混合树 `u1 → sys(u2 tag) → a2(aborted) → u3 → a3(toolCall) → tr1(toolResult) → a4`
 * ＋旧分支 `u9 → a9`；扩展树覆盖 bashExecution/compaction/branch_summary/systemEntry（默认列）与
 * label/model_change/thinking_level_change/context_edit/custom/session_info（仅 includeAll）及 usage
 * （永不列）；分类 / landing / expectedLeaf / 预览字段 / 当前 leaf / 旧支开关 / warning / 坏 JSON /
 * 环安全 / confirmPlan / rewindCommandText。
 * 阴控（坏样本断言必红）：user 落点用 entry.id、漏 toolResult/system/aborted、漏新类型、warning 恒无/恒有、
 * 旧支过滤失效、all 默认泄漏 settings、usage 泄漏、landing 写错。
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
        command: String? = null,
    ): String {
        val msg = ArrayList<String>()
        msg += "\"role\":" + q(role)
        if (blocks != null) msg += "\"content\":" + blocks
        else if (text != null) msg += "\"content\":" + q(text)
        if (stopReason != null) msg += "\"stopReason\":" + q(stopReason)
        if (toolCallId != null) msg += "\"toolCallId\":" + q(toolCallId)
        if (toolName != null) msg += "\"toolName\":" + q(toolName)
        if (command != null) msg += "\"command\":" + q(command)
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

    /**
     * 扩展树（rewind-fidelity-r1）：默认类型 + 仅 includeAll 的 settings 类型 + usage（永不列）。
     * 链路：u1 → sys1(systemEntry) → be1(bashExecution) → cp1(compaction) → bs1(branchSummary) →
     * l1(label) → m1(model_change) → t1(thinking_level_change) → ce1(context_edit) → cu1(custom) →
     * si1(session_info) → us1(usage) → cm1(custom_message) → a1(assistant)，leaf=a1。
     */
    private fun extendedRaw(): List<String> = listOf(
        msgEntry("u1", null, "user", text = "hello"),
        msgEntry("sys1", "u1", "system", text = "system prompt snapshot"),
        msgEntry("be1", "sys1", "bashExecution", command = "ls -la"),
        rawEntry("cp1", "compaction", "\"parentId\":\"be1\",\"summary\":\"summary of context\nsecond line\""),
        rawEntry("bs1", "branch_summary", "\"parentId\":\"cp1\",\"summary\":\"abandoned branch summary\""),
        rawEntry("l1", "label", "\"parentId\":\"bs1\",\"label\":\"checkpoint\",\"targetId\":\"cp1\""),
        rawEntry("m1", "model_change", "\"parentId\":\"l1\",\"modelId\":\"gpt-5\""),
        rawEntry("t1", "thinking_level_change", "\"parentId\":\"m1\",\"thinkingLevel\":\"high\""),
        rawEntry("ce1", "context_edit", "\"parentId\":\"t1\",\"targetId\":\"be1\""),
        rawEntry("cu1", "custom", "\"parentId\":\"ce1\",\"customType\":\"my-hook\""),
        rawEntry("si1", "session_info", "\"parentId\":\"cu1\",\"name\":\"Renamed session\""),
        rawEntry("us1", "usage", "\"parentId\":\"si1\""),
        "{\"id\":\"cm1\",\"parentId\":\"us1\",\"type\":\"custom_message\",\"content\":\"injected\"}",
        msgEntry("a1", "cm1", "assistant", text = "answer"),
    )

    private val defaultExtendedIds = listOf("u1", "sys1", "be1", "cp1", "bs1", "cm1", "a1")
    private val settingsExtendedIds = listOf("l1", "m1", "t1", "ce1", "cu1", "si1")

    private fun extendedPoints(includeAll: Boolean = false, includeOffPath: Boolean = false): List<RewindPoint> =
        rewindPointsFromEntries(
            parseRewindEntries(extendedRaw()),
            leafId = "a1",
            includeOffPath = includeOffPath,
            includeAll = includeAll,
        )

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
    fun `parseRewindEntry 解析 summary label modelId thinkingLevel customType targetId name command 预览字段`() {
        val parsed = parseRewindEntries(
            listOf(
                rawEntry("cp1", "compaction", "\"summary\":\"compacted summary\""),
                rawEntry("bs1", "branch_summary", "\"summary\":\"branch summary\""),
                rawEntry("l1", "label", "\"label\":\"checkpoint\",\"targetId\":\"cp1\""),
                rawEntry("m1", "model_change", "\"modelId\":\"gpt-5\""),
                rawEntry("t1", "thinking_level_change", "\"thinkingLevel\":\"high\""),
                rawEntry("ce1", "context_edit", "\"targetId\":\"be1\""),
                rawEntry("cu1", "custom", "\"customType\":\"my-hook\""),
                rawEntry("si1", "session_info", "\"name\":\"Renamed session\""),
                msgEntry("be1", null, "bashExecution", command = "ls -la"),
            )
        ).associateBy { it.id }
        assertEquals("compacted summary", parsed.getValue("cp1").summary)
        assertEquals("branch summary", parsed.getValue("bs1").summary)
        assertEquals("checkpoint", parsed.getValue("l1").label)
        assertEquals("cp1", parsed.getValue("l1").targetId)
        assertEquals("gpt-5", parsed.getValue("m1").modelId)
        assertEquals("high", parsed.getValue("t1").thinkingLevel)
        assertEquals("be1", parsed.getValue("ce1").targetId)
        assertEquals("my-hook", parsed.getValue("cu1").customType)
        assertEquals("Renamed session", parsed.getValue("si1").sessionName)
        assertEquals("ls -la", parsed.getValue("be1").command)
        assertEquals("bashExecution", parsed.getValue("be1").role)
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
    fun `记账条目默认不列且 settings 仅 includeAll 列 system 归 systemEntry custom_message 列为 customMessage`() {
        val defaultPts = extendedPoints(includeAll = false)
        assertEquals(defaultExtendedIds, defaultPts.map { it.entryId })
        for (bad in settingsExtendedIds + "us1") {
            assertFalse("默认不该列 $bad（settings 仅 includeAll 列 / usage 永不列）", bad in defaultPts.map { it.entryId })
        }
        val allPts = extendedPoints(includeAll = true)
        assertEquals(
            listOf("u1", "sys1", "be1", "cp1", "bs1", "l1", "m1", "t1", "ce1", "cu1", "si1", "cm1", "a1"),
            allPts.map { it.entryId },
        )
        // usage 永远不列；custom_message 仍 customMessage / before / 既有 labelKey
        assertFalse("usage 永不列", "us1" in allPts.map { it.entryId })
        val cm = byId(defaultPts).getValue("cm1")
        assertEquals(REWIND_KIND_CUSTOM, cm.kind)
        assertEquals(REWIND_LANDING_BEFORE, cm.landing)
        assertEquals("us1", cm.expectedLeaf)
        assertEquals("injected", cm.preview)
        assertEquals("rewind.pickerKindCustomMessage", cm.labelKey)
    }

    @Test
    fun `扩展类型默认出现且 preview landing expectedLeaf labelKey 正确（bashExecution compaction branchSummary systemEntry）`() {
        val m = byId(extendedPoints(includeAll = false))
        // systemEntry：role:system 不再丢弃，landing=at，preview=text
        val sys = m.getValue("sys1")
        assertEquals(REWIND_KIND_SYSTEM_ENTRY, sys.kind)
        assertEquals(REWIND_LANDING_AT, sys.landing)
        assertEquals("sys1", sys.expectedLeaf)
        assertEquals("system prompt snapshot", sys.preview)
        assertEquals("rewind.pickerKindSystemEntry", sys.labelKey)
        // bashExecution：preview=command
        val bash = m.getValue("be1")
        assertEquals(REWIND_KIND_BASH_EXECUTION, bash.kind)
        assertEquals(REWIND_LANDING_AT, bash.landing)
        assertEquals("be1", bash.expectedLeaf)
        assertEquals("ls -la", bash.preview)
        assertEquals("rewind.pickerKindBashExecution", bash.labelKey)
        // compaction：preview=summary 首行
        val compaction = m.getValue("cp1")
        assertEquals(REWIND_KIND_COMPACTION, compaction.kind)
        assertEquals(REWIND_LANDING_AT, compaction.landing)
        assertEquals("cp1", compaction.expectedLeaf)
        assertEquals("summary of context", compaction.preview)
        assertEquals("rewind.pickerKindCompaction", compaction.labelKey)
        // branchSummary：preview=summary
        val branch = m.getValue("bs1")
        assertEquals(REWIND_KIND_BRANCH_SUMMARY, branch.kind)
        assertEquals(REWIND_LANDING_AT, branch.landing)
        assertEquals("bs1", branch.expectedLeaf)
        assertEquals("abandoned branch summary", branch.preview)
        assertEquals("rewind.pickerKindBranchSummary", branch.labelKey)
        // 既有 user / assistant 不回归
        assertEquals(REWIND_LANDING_BEFORE, m.getValue("u1").landing)
        assertEquals(REWIND_KIND_ASSISTANT, m.getValue("a1").kind)
        assertEquals("answer", m.getValue("a1").preview)
    }

    @Test
    fun `settings 类型仅 includeAll 列出且 preview landing expectedLeaf labelKey 正确`() {
        val m = byId(extendedPoints(includeAll = true))
        val cases = listOf(
            Triple("l1", REWIND_KIND_LABEL, "rewind.pickerKindLabel") to "checkpoint",
            Triple("m1", REWIND_KIND_MODEL_CHANGE, "rewind.pickerKindModelChange") to "gpt-5",
            Triple("t1", REWIND_KIND_THINKING_LEVEL_CHANGE, "rewind.pickerKindThinkingLevelChange") to "high",
            Triple("ce1", REWIND_KIND_CONTEXT_EDIT, "rewind.pickerKindContextEdit") to "be1",
            Triple("cu1", REWIND_KIND_CUSTOM_ENTRY, "rewind.pickerKindCustom") to "my-hook",
            Triple("si1", REWIND_KIND_SESSION_INFO, "rewind.pickerKindSessionInfo") to "Renamed session",
        )
        for ((triple, preview) in cases) {
            val (id, kind, labelKey) = triple
            val p = m.getValue(id)
            assertEquals("$id kind", kind, p.kind)
            assertEquals("$id preview", preview, p.preview)
            assertEquals("$id labelKey", labelKey, p.labelKey)
            assertEquals("$id landing=at", REWIND_LANDING_AT, p.landing)
            assertEquals("$id expectedLeaf=entry.id", id, p.expectedLeaf)
        }
        // 默认不出现这些 settings 类型
        val defaultKinds = extendedPoints(includeAll = false).map { it.kind }.toSet()
        for (kind in listOf(
            REWIND_KIND_LABEL,
            REWIND_KIND_MODEL_CHANGE,
            REWIND_KIND_THINKING_LEVEL_CHANGE,
            REWIND_KIND_CONTEXT_EDIT,
            REWIND_KIND_CUSTOM_ENTRY,
            REWIND_KIND_SESSION_INFO,
        )) {
            assertFalse("默认不得出现 settings kind=$kind", kind in defaultKinds)
        }
    }

    @Test
    fun `阴控 漏新类型或 systemEntry 被丢弃都必红`() {
        val pts = extendedPoints(includeAll = false)
        val kinds = pts.map { it.kind }.toSet()
        for (k in listOf(
            REWIND_KIND_BASH_EXECUTION,
            REWIND_KIND_COMPACTION,
            REWIND_KIND_BRANCH_SUMMARY,
            REWIND_KIND_SYSTEM_ENTRY,
        )) {
            assertTrue("漏 kind=$k 必须红", k in kinds)
        }
        val ids = pts.map { it.entryId }
        for (id in listOf("sys1", "be1", "cp1", "bs1")) assertTrue("漏 $id 必须红", id in ids)
        assertEquals("漏任一默认新类型都会改大小/顺序（坏实现必红）", 7, pts.size)
        assertEquals(defaultExtendedIds, ids)
        assertNotEquals("role:system 不得归普通 user", REWIND_KIND_USER, byId(pts).getValue("sys1").kind)
    }

    @Test
    fun `阴控 all 默认泄漏 settings 或 usage 泄漏都必红`() {
        val defaultIds = extendedPoints(includeAll = false).map { it.entryId }
        for (bad in settingsExtendedIds) {
            assertFalse("all 默认泄漏：$bad 不该在默认列表", bad in defaultIds)
        }
        assertFalse("usage 默认泄漏", "us1" in defaultIds)
        val allIds = extendedPoints(includeAll = true).map { it.entryId }
        assertTrue("includeAll 后 settings 必须可见", allIds.containsAll(settingsExtendedIds))
        assertFalse("usage 即使 includeAll 也永不列", "us1" in allIds)
        // 未知 type 永不列（两种开关都一样）
        val unknownRaw = listOf(
            msgEntry("u1", null, "user", text = "hi"),
            rawEntry("x1", "mystery_entry", "\"parentId\":\"u1\""),
            msgEntry("a1", "x1", "assistant", text = "answer"),
        )
        for (all in listOf(false, true)) {
            val ids = rewindPointsFromEntries(parseRewindEntries(unknownRaw), leafId = "a1", includeAll = all)
                .map { it.entryId }
            assertFalse("未知 type 不该列（includeAll=$all）", "x1" in ids)
        }
    }

    @Test
    fun `阴控 新增类型 landing 写错成 before 或 expectedLeaf 用 parentId 必红`() {
        val m = byId(extendedPoints(includeAll = true))
        val entryParent = parseRewindEntries(extendedRaw()).associate { it.id to it.parentId }
        val newIds = listOf("sys1", "be1", "cp1", "bs1", "l1", "m1", "t1", "ce1", "cu1", "si1")
        for (id in newIds) {
            val p = m.getValue(id)
            assertEquals("$id 落点必须 at", REWIND_LANDING_AT, p.landing)
            assertEquals("$id expectedLeaf 必须 entry 自身", id, p.expectedLeaf)
            assertNotEquals("$id 坏实现：expectedLeaf 用了 parentId", entryParent.getValue(id), p.expectedLeaf)
        }
        // before 仍只 user / custom_message
        val beforeIds = m.values.filter { it.landing == REWIND_LANDING_BEFORE }.map { it.entryId }.sorted()
        assertEquals(listOf("cm1", "u1"), beforeIds)
    }

    @Test
    fun `warning 对新增 at 类型同样生效（compaction 链上悬空 toolCall 带 warning 补齐后消失）`() {
        val danglingRaw = listOf(
            msgEntry("u1", null, "user", text = "q"),
            msgEntry(
                "a1",
                "u1",
                "assistant",
                blocks = "[{\"type\":\"toolCall\",\"id\":\"tc1\",\"name\":\"bash\"}]",
            ),
            rawEntry("cp1", "compaction", "\"parentId\":\"a1\",\"summary\":\"compacted\""),
        )
        val dangling = byId(rewindPointsFromEntries(parseRewindEntries(danglingRaw), leafId = "cp1"))
        assertEquals(REWIND_WARN_DANGLING_TOOL_CALL, dangling.getValue("a1").warning)
        assertEquals(REWIND_WARN_DANGLING_TOOL_CALL, dangling.getValue("cp1").warning)

        val pairedRaw = listOf(
            msgEntry("u1", null, "user", text = "q"),
            msgEntry(
                "a1",
                "u1",
                "assistant",
                blocks = "[{\"type\":\"toolCall\",\"id\":\"tc1\",\"name\":\"bash\"}]",
            ),
            msgEntry("tr1", "a1", "toolResult", text = "ok", toolCallId = "tc1", toolName = "bash"),
            rawEntry("cp1", "compaction", "\"parentId\":\"tr1\",\"summary\":\"compacted\""),
        )
        val paired = byId(rewindPointsFromEntries(parseRewindEntries(pairedRaw), leafId = "cp1"))
        // a1 自身路径还没经过 tr1 ⇒ 停在 a1 仍悬空；补齐后的 cp1 落点路径含 tr1 ⇒ 无 warning
        assertEquals(REWIND_WARN_DANGLING_TOOL_CALL, paired.getValue("a1").warning)
        assertNull(paired.getValue("cp1").warning)
        assertNotEquals(
            "warning 恒有/恒无都必红",
            dangling.getValue("cp1").warning,
            paired.getValue("cp1").warning,
        )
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
    fun `rewindConfirmPlan attachRewind 流式不前置 abort（正控+阴控）`() {
        // 正控：attach relay rewind 可用 ⇒ 流式中仍 CONFIRM，但 abortFirst=false（owner handler 自己 abort+waitIdle）
        val attach = rewindConfirmPlan(streaming = true, readOnly = false, hasEntry = true, attachRewind = true)
        assertEquals(RewindConfirmAction.CONFIRM, attach.action)
        assertFalse("attachRewind 时客户端不先 abort", attach.abortFirst)
        assertNull(attach.messageKey)
        // 阴控：默认（旧服务端/无 relay/非 attach）流式仍 abortFirst=true，不能误跳过
        val normal = rewindConfirmPlan(streaming = true, readOnly = false, hasEntry = true)
        assertEquals(RewindConfirmAction.CONFIRM, normal.action)
        assertTrue("默认流式必须先 abort 等 settled", normal.abortFirst)
        assertFalse(rewindConfirmPlan(streaming = true, readOnly = false, hasEntry = true, attachRewind = false).abortFirst.not())
        // 只读/缺 entry 仍优先于 attachRewind
        val ro = rewindConfirmPlan(streaming = true, readOnly = true, hasEntry = true, attachRewind = true)
        assertEquals(RewindConfirmAction.DISABLED, ro.action)
        assertEquals("rewind.confirmReadOnly", ro.messageKey)
        assertEquals(
            RewindConfirmAction.DISABLED,
            rewindConfirmPlan(streaming = true, readOnly = false, hasEntry = false, attachRewind = true).action,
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
        // includeAll 开关只放开 settings 类型过滤（现算不缓存）
        val extDefault = RewindPickerState(sessionId = "s1", entries = parseRewindEntries(extendedRaw()), leafId = "a1")
        assertEquals(defaultExtendedIds, extDefault.points.map { it.entryId })
        val extAll = extDefault.copy(includeAll = true)
        assertEquals(13, extAll.points.size)
        assertTrue("includeAll 后 settings 类型可见", extAll.points.any { it.kind == REWIND_KIND_SESSION_INFO })
        assertFalse("usage 永不列", extAll.points.any { it.entryId == "us1" })
        assertFalse("toggle 回来恢复默认", extAll.copy(includeAll = false).points.any { it.kind == REWIND_KIND_LABEL })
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
            "rewind.pickerKindCustomMessage" to emptySet(),
            "rewind.pickerKindBashExecution" to emptySet(),
            "rewind.pickerKindCompaction" to emptySet(),
            "rewind.pickerKindBranchSummary" to emptySet(),
            "rewind.pickerKindSystemEntry" to emptySet(),
            "rewind.pickerKindLabel" to emptySet(),
            "rewind.pickerKindModelChange" to emptySet(),
            "rewind.pickerKindThinkingLevelChange" to emptySet(),
            "rewind.pickerKindContextEdit" to emptySet(),
            "rewind.pickerKindSessionInfo" to emptySet(),
            "rewind.pickerIncludeAll" to emptySet(),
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
        // rewind-fidelity-r1 新增 12 键冻结值（含拆分键 pickerKindCustomMessage；与 web 同值）
        val frozen = mapOf(
            "rewind.pickerKindCustomMessage" to ("注入消息" to "Injected message"),
            "rewind.pickerKindBashExecution" to ("Shell 执行" to "Shell execution"),
            "rewind.pickerKindCompaction" to ("上下文压缩" to "Context compaction"),
            "rewind.pickerKindBranchSummary" to ("分支摘要" to "Branch summary"),
            "rewind.pickerKindSystemEntry" to ("系统条目" to "System entry"),
            "rewind.pickerKindLabel" to ("标签" to "Label"),
            "rewind.pickerKindModelChange" to ("模型切换" to "Model change"),
            "rewind.pickerKindThinkingLevelChange" to ("思考档位切换" to "Thinking level change"),
            "rewind.pickerKindContextEdit" to ("上下文编辑" to "Context edit"),
            "rewind.pickerKindCustom" to ("自定义条目" to "Custom entry"),
            "rewind.pickerKindSessionInfo" to ("会话信息" to "Session info"),
            "rewind.pickerIncludeAll" to ("显示全部条目（含记账/设置条目）" to "Show all entries (including bookkeeping/settings)"),
        )
        for ((k, pair) in frozen) {
            assertEquals("$k zh 冻结值", pair.first, ZH_CN[k])
            assertEquals("$k en 冻结值", pair.second, EN[k])
        }
    }
}
