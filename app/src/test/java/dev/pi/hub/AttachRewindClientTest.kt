package dev.pi.hub

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * attach-relay-rewind 客户端门控（android lane）：
 *   - `GET /v1/sessions/:id` 的 `session.relay` 解析（`Peek.kt`，行为单测在 `PeekTest`）；
 *   - ViewModel 把当前会话 `attachRewindAvailable` 落进 UiState（切会话/新会话/切换主机/接管清零）；
 *   - 回退/编辑路径在 attach rewind 可用时跳过客户端前置 `/abort`（计划层纯函数分别由
 *     `RewindPointsTest` / `EditResendPlanTest` 正阴控），非 attach/live 仍走既有 abort→settled；
 *   - `/tree` 失败仍按既有映射（attached_read_only → rewind.confirmReadOnly；409 busy hint 展示不重试）。
 */
class AttachRewindClientTest {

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

    private fun source(rel: String): String = repoFile(rel).readText()

    private fun vm(): String = source("app/src/main/java/dev/pi/hub/ViewModel.kt")

    /** 类成员函数体：从签名到下一个缩进 4 格的 `}`（源码锚点用）。 */
    private fun memberBody(src: String, signature: String): String {
        val start = src.indexOf(signature)
        require(start >= 0) { "找不到 $signature" }
        val end = src.indexOf("\n    }\n", start)
        require(end > start) { "$signature 函数体未闭合" }
        return src.substring(start, end + 7)
    }

    private fun stripComments(text: String): String = text.lines().joinToString("\n") { line ->
        val idx = line.indexOf("//")
        if (idx >= 0) line.substring(0, idx) else line
    }

    private fun rewindToEntryWiresAttachRewind(src: String): Boolean {
        val body = memberBody(src, "fun rewindToEntry(entryId: String?) {")
        return body.contains("attachRewind = _state.value.attachRewindAvailable") &&
            body.contains("if (plan.abortFirst && !abortAndAwaitSettled(id)) {") &&
            body.contains("runNativeCommand(id, rewindCommandText(target))") &&
            body.contains("err.errorCode == \"attached_read_only\"") &&
            body.contains("Strings.t(\"rewind.confirmReadOnly\")")
    }

    private fun editAndResendWiresAttachRewind(src: String): Boolean {
        val body = memberBody(
            src,
            "fun editAndResend(entryId: String?, newText: String, attachments: List<MessageAttachment> = emptyList()) {",
        )
        return body.contains("attachRewind = _state.value.attachRewindAvailable") &&
            body.contains("if (plan.abortFirst && !abortAndAwaitSettled(id)) {") &&
            body.contains("runNativeCommand(id, editRewindCommand(targetEntryId))")
    }

    private fun startEditGuardsAbortByAttachRewind(src: String): Boolean {
        val body = memberBody(src, "fun startEditMessage(msg: ChatMessage) {")
        return body.contains("if (_state.value.streaming && !_state.value.attachRewindAvailable) {") &&
            body.contains("if (id == null || !abortAndAwaitSettled(id)) {") &&
            body.contains("attachRewind = _state.value.attachRewindAvailable")
    }

    private fun requestConfirmWiresAttachRewind(src: String): Boolean {
        val body = memberBody(src, "fun requestRewindConfirm(entryId: String?, warning: String? = null) {")
        return body.contains("attachRewind = _state.value.attachRewindAvailable")
    }

    private fun openSessionAppliesPeek(src: String): Boolean {
        val body = stripComments(memberBody(src, "private fun openSessionNow(session: SessionItem) {"))
        return body.contains("attachRelayConnected = false") &&
            body.contains("attachRelayOps = emptyList()") &&
            body.contains("attachRewindAvailable = false") &&
            body.contains("attachRelayConnected = peek.relayConnected") &&
            body.contains("attachRelayOps = peek.relayOps") &&
            body.contains("attachRewindAvailable = peek.rewindAvailable")
    }

    @Test
    fun `Peek_kt 解析 session_relay 判据锚点（正控）`() {
        val peek = stripComments(source("app/src/main/java/dev/pi/hub/Peek.kt"))
        for (needle in listOf(
            "val relayConnected: Boolean = false",
            "val relayOps: List<String> = emptyList()",
            "val rewindAvailable: Boolean = false",
            "fun peekStateFromPlain(detail: Any?): PeekState",
            "fun peekRelayOf(raw: Any?): PeekRelay",
            "map[\"connected\"] == true",
            "filterIsInstance<String>()",
            "val nestedRelay = session?.get(\"relay\") as? Map<*, *>",
            "val topRelay = map[\"relay\"] as? Map<*, *>",
            "val rewindAvailable = !live && desktopAttach && relayConnected && \"rewind\" in relayOps",
            "fun peekStateFrom(detail: JSONObject?): PeekState = peekStateFromPlain(jsonPlainOf(detail))",
        )) {
            assertTrue("Peek.kt 缺锚点：$needle", peek.contains(needle))
        }
        // 阴控：把 connected 严格判据放宽成恒真 / 去掉 !live 门控，字符串检查必须发现（坏值必红）
        val loose = peek.replace("map[\"connected\"] == true", "true")
        assertFalse("阴控：connected 恒真必须被锚点判红", loose.contains("map[\"connected\"] == true"))
        val liveLeak = peek.replace("!live && desktopAttach && relayConnected", "desktopAttach && relayConnected")
        assertFalse("阴控：rewindAvailable 去掉 !live 门控必须被发现", liveLeak.contains("val rewindAvailable = !live && desktopAttach && relayConnected"))
    }

    @Test
    fun `ViewModel openSessionNow 复位并消费 peek 的 relay 状态`() {
        val src = vm()
        assertTrue("openSessionNow 应复位并在 peek 到达后写入 attach relay 状态", openSessionAppliesPeek(src))
        val broken = src.replace("attachRewindAvailable = peek.rewindAvailable", "attachRewindAvailable = false")
        assertFalse("阴控：不消费 peek.rewindAvailable 必红", openSessionAppliesPeek(broken))
        val brokenReset = src.replace("attachRewindAvailable = false,\n                // 子代理清单", "// reset removed\n                // 子代理清单")
        assertFalse("阴控：切会话不复位 attachRewindAvailable 必红", openSessionAppliesPeek(brokenReset))
    }

    @Test
    fun `ViewModel 回退与编辑链路把 attachRewindAvailable 传进计划（正控+阴控）`() {
        val src = vm()
        assertTrue("rewindToEntry 应把 attachRewindAvailable 传进 rewindConfirmPlan", rewindToEntryWiresAttachRewind(src))
        assertTrue("editAndResend 应把 attachRewindAvailable 传进 editResendPlan", editAndResendWiresAttachRewind(src))
        assertTrue("startEditMessage 流式 abort 块应受 !attachRewindAvailable 守卫", startEditGuardsAbortByAttachRewind(src))
        assertTrue("requestRewindConfirm 应把 attachRewindAvailable 传进 rewindConfirmPlan", requestConfirmWiresAttachRewind(src))
        // 阴控：参数写死 false（attach 上仍先 abort/仍流式 blocked）⇒ 必红
        val offRewind = src.replace(
            "attachRewind = _state.value.attachRewindAvailable,",
            "attachRewind = false,",
        )
        assertFalse("阴控：rewindToEntry 不传 attachRewindAvailable 必红", rewindToEntryWiresAttachRewind(offRewind))
        val offEdit = src.replaceFirst(
            "attachRewind = _state.value.attachRewindAvailable)",
            "attachRewind = false)",
        )
        assertFalse("阴控：editAndResend 不传 attachRewindAvailable 必红", editAndResendWiresAttachRewind(offEdit))
        val noGuard = src.replace("if (_state.value.streaming && !_state.value.attachRewindAvailable) {", "if (_state.value.streaming) {")
        assertFalse("阴控：startEditMessage 去掉 attachRewind 守卫必红", startEditGuardsAbortByAttachRewind(noGuard))
    }

    @Test
    fun `RewindPoints 与 EditResendPlan 的 attachRewind 纯判据锚点（去注释后）`() {
        val rp = stripComments(source("app/src/main/java/dev/pi/hub/RewindPoints.kt"))
        assertTrue(rp.contains("attachRewind: Boolean = false,"))
        assertTrue(rp.contains("abortFirst = streaming && !attachRewind,"))
        val edit = stripComments(vm())
        assertTrue(edit.contains("attachRewind: Boolean = false,"))
        assertTrue(edit.contains("abortFirst = streaming && !rewound && !attachRewind,"))
        // 阴控：把 !attachRewind 去掉 ⇒ 锚点判红
        val badRp = rp.replace("abortFirst = streaming && !attachRewind,", "abortFirst = streaming,")
        assertFalse(badRp.contains("abortFirst = streaming && !attachRewind,"))
        val badEdit = edit.replace("abortFirst = streaming && !rewound && !attachRewind,", "abortFirst = streaming && !rewound,")
        assertFalse(badEdit.contains("abortFirst = streaming && !rewound && !attachRewind,"))
    }

    @Test
    fun `切主机归零清单包含 attach relay 三个字段（HostSwitch 锚点）`() {
        val hs = stripComments(source("app/src/main/java/dev/pi/hub/HostSwitch.kt"))
        assertTrue(hs.contains("\"attachRelayConnected = false\""))
        assertTrue(hs.contains("\"attachRelayOps = emptyList()\""))
        assertTrue(hs.contains("\"attachRewindAvailable = false\""))
        val missing = missingHostScopedResets(vm())
        assertTrue("selectHost 漏了归零：$missing", missing.isEmpty())
        // 阴控：删掉 selectHost 里的 attachRewindAvailable 复位 ⇒ missingHostScopedResets 必报
        val broken = vm().replace("\n                attachRewindAvailable = false,\n                // 快速开始的最近工作目录", "\n                // 快速开始的最近工作目录")
        assertTrue(
            "阴控：删掉 selectHost 复位后必须报缺",
            missingHostScopedResets(broken).contains("attachRewindAvailable = false"),
        )
    }
}
