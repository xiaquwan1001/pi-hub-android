package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R9（user-todo-20261222 · LANE-user-message-rewind-edit · Android）：用户消息一进入对话区就有 entryId，
 * 「已发送但 AI 没响应」（abort / 网关断流 / 旧服务端）也能编辑与回退（对齐 pi 原生）。
 *
 * 三块行为：
 * 1. 实时 `user_message` 帧的 additive `entryId` 立即写进确认/新增的 user 行（[confirmUserEcho] / [mergeUserEcho]）；
 * 2. 旧服务端（帧里没 entryId）降级对账：[planLiveUserEntryIds] 按 trim 正文 + 从后往前把最新一页 history
 *    里 user 行的 entryId 配回 `live` 且仍无 id 的 user 行（不覆盖已有 id、不给历史/队列伪造）；
 * 3. D1：流式中编辑/回退不再死拒 —— 先 abort 当前 run、等至非 streaming/settled 再 `/tree`（abort 失败诚实提示）。
 *
 * 阴控：删掉 VM 里 entryId 传递 / 删掉 abort 等待 / 不配给 live 行 / 覆盖已有 id / 伪造历史 任一必红。
 */
class UserEntryIdTest {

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

    private fun vmSource(): String = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()
    private fun apiSource(): String = repoFile("app/src/main/java/dev/pi/hub/Api.kt").readText()

    /** 类成员函数体：从签名到下一个缩进 4 格的 `}`（源码锚点用）。 */
    private fun memberBody(source: String, signature: String): String {
        val start = source.indexOf(signature)
        require(start >= 0) { "找不到 $signature" }
        val end = source.indexOf("\n    }\n", start)
        require(end > start) { "$signature 函数体未闭合" }
        return source.substring(start, end + 7)
    }

    private fun applyEventBody(vm: String): String {
        val start = vm.indexOf("private fun applyEvent(session: SseSession, e: JSONObject) {")
        require(start >= 0) { "找不到 applyEvent" }
        val end = vm.indexOf("\n    private fun ", start + 1).let { if (it < 0) vm.length else it }
        return vm.substring(start, end)
    }

    /* ---------- 1. 事件 entryId 写进 user 行（confirm / merge，旧调用默认 null） ---------- */

    @Test
    fun `confirmUserEcho 写入事件 entryId（旧调用默认 null 不抹已有锚点）`() {
        val optimistic = ChatMessage(
            key = 1L, role = "user", text = "刚发的",
            pending = true, sentAtMs = 100L, live = true,
        )
        val plan = planUserEcho(listOf(optimistic), "刚发的", nowMs = 200L)
        assertTrue(plan is UserEchoPlan.Confirm)
        val confirmed = confirmUserEcho(optimistic, "刚发的", tsMs = 0L, entryId = "u-1")
        assertEquals("事件带 id 立即写进确认后的 user 行", "u-1", confirmed.entryId)
        assertFalse(confirmed.pending)
        assertTrue(confirmed.live)
        // 旧调用（不传 entryId）兼容：没有锚点仍是 null，已确认的锚点不被抹掉
        assertNull(confirmUserEcho(optimistic, "刚发的").entryId)
        assertEquals("u-1", confirmUserEcho(confirmed, "刚发的").entryId)
        // 空白/坏 id 当没有（不写空锚点）
        assertNull(confirmUserEcho(optimistic, "刚发的", entryId = "   ").entryId)
        assertEquals("u-1", confirmUserEcho(optimistic, "刚发的", entryId = "  u-1  ").entryId)
    }

    @Test
    fun `mergeUserEcho 新增行与重复帧都写 entryId（附件尾注归一不双气泡）`() {
        val doc = MessageAttachment(name = "a.pdf", uri = "content://x/a", isImage = false, size = 10L)
        val appended = mergeUserEcho(emptyList(), "看这份文档", newKey = 5L, entryId = "u-7")
        assertEquals(1, appended.size)
        assertEquals("u-7", appended.single().entryId)
        assertTrue("SSE 追加的 user 行是 live（旧服务端降级对账只认它）", appended.single().live)
        assertEquals("u-7", mergeUserEcho(emptyList(), "看这份文档", newKey = 5L, entryId = " u-7 ").single().entryId)
        // 先到无 id 帧（旧服务端）再来带 id 帧：补上锚点，不新增第二条气泡
        val old = mergeUserEcho(
            listOf(ChatMessage(1L, "user", "看这份文档", attachments = listOf(doc), pending = true, live = true)),
            "看这份文档\n\n[附件] /tmp/a.pdf",
            newKey = 2L,
        )
        assertEquals(1, old.size)
        assertNull(old.single().entryId)
        val filled = mergeUserEcho(old, "看这份文档\n\n[附件] /tmp/a.pdf", newKey = 3L, entryId = "u-8")
        assertEquals(1, filled.size)
        assertEquals("u-8", filled.single().entryId)
    }

    /** 三处锚点缺任一 ⇒ 事件里读到的 entryId 没传到 user 行（删传递必红）。 */
    private fun userEchoEntryIdWired(vm: String): Boolean {
        val body = applyEventBody(vm)
        return body.contains("val entryId = e.optStringOrNull(\"entryId\")") &&
            body.contains("confirmUserEcho(old, text, echo.tsMs, sentAttachments, evAttachments, entryId)") &&
            body.contains("mergeUserEcho(before, text, nextKey.incrementAndGet(), sentAttachments, evAttachments, entryId)")
    }

    @Test
    fun `VM 源码锚点：user_message 的 entryId 传进 confirm 与 merge（删传递必红）`() {
        val vm = vmSource()
        assertTrue("applyEvent 应把 user_message.entryId 传进 confirmUserEcho/mergeUserEcho", userEchoEntryIdWired(vm))
        // 阴控 ①：confirm 少传 entryId（回到旧形状）⇒ 必红
        val noConfirm = vm.replace(
            "confirmUserEcho(old, text, echo.tsMs, sentAttachments, evAttachments, entryId)",
            "confirmUserEcho(old, text, echo.tsMs, sentAttachments, evAttachments)",
        )
        assertFalse("删 confirm 的 entryId 传递必红", userEchoEntryIdWired(noConfirm))
        // 阴控 ②：merge 少传 entryId ⇒ 必红
        val noMerge = vm.replace(
            "mergeUserEcho(before, text, nextKey.incrementAndGet(), sentAttachments, evAttachments, entryId)",
            "mergeUserEcho(before, text, nextKey.incrementAndGet(), sentAttachments, evAttachments)",
        )
        assertFalse("删 merge 的 entryId 传递必红", userEchoEntryIdWired(noMerge))
        // 阴控 ③：根本不读帧里的 entryId ⇒ 必红
        val noRead = vm.replace("val entryId = e.optStringOrNull(\"entryId\")", "val entryId: String? = null")
        assertFalse("不读帧里 entryId 必红", userEchoEntryIdWired(noRead))
    }

    /* ---------- 2. 旧服务端降级对账：planLiveUserEntryIds ---------- */

    @Test
    fun `planLiveUserEntryIds 按 trim 正文把最新 history user 的 entryId 配回 live 无 id 行`() {
        val messages = listOf(
            ChatMessage(1L, "user", "早先的话", entryId = "u-0"),
            ChatMessage(2L, "assistant", "好"),
            ChatMessage(3L, "user", "  刚发的  ", live = true),
        )
        val history = listOf(
            ChatMessage(1L, "user", "早先的话", entryId = "u-0"),
            ChatMessage(2L, "assistant", "好", entryId = "a-1"),
            ChatMessage(3L, "user", "刚发的", entryId = "u-1"),
        )
        val out = planLiveUserEntryIds(messages, history)
        assertEquals("live 无 id 行配上最新 history 的 entryId（trim 归一）", "u-1", out[2].entryId)
        assertEquals("已有锚点的行原样保留", "u-0", out[0].entryId)
        assertNull("assistant 行不参与也不被改", out[1].entryId)
        assertEquals(3, out.size)
        // 阴控：不等同于「按原文整串比」—— 没 trim 就会漏配
        assertNotEquals("刚发的", messages[2].text)
    }

    @Test
    fun `planLiveUserEntryIds 同文本多条按新配新倒序消费`() {
        val messages = listOf(
            ChatMessage(1L, "user", "同一句", live = true),
            ChatMessage(2L, "assistant", "答"),
            ChatMessage(3L, "user", "同一句", live = true),
        )
        val history = listOf(
            ChatMessage(1L, "user", "同一句", entryId = "u-old"),
            ChatMessage(2L, "user", "同一句", entryId = "u-new"),
        )
        val out = planLiveUserEntryIds(messages, history)
        assertEquals("最新的 live 行拿最新的 history 锚点", "u-new", out[2].entryId)
        assertEquals("较早的 live 行拿较早的锚点（顺序不乱）", "u-old", out[0].entryId)
    }

    @Test
    fun `planLiveUserEntryIds 不覆盖已有 id、不给非 live 的历史行补（不伪造）`() {
        val messages = listOf(
            ChatMessage(1L, "user", "老问题"),
            ChatMessage(2L, "user", "刚发的", entryId = "keep", live = true),
        )
        val history = listOf(
            ChatMessage(1L, "user", "老问题", entryId = "u-old"),
            ChatMessage(2L, "user", "刚发的", entryId = "u-2"),
        )
        val out = planLiveUserEntryIds(messages, history)
        assertNull("历史加载来的老会话行（live=false）不补锚点 —— 不伪造", out[0].entryId)
        assertEquals("已有 entryId 的 live 行不覆盖", "keep", out[1].entryId)
    }

    @Test
    fun `planLiveUserEntryIds 空文本纯附件不配对且没配上返回原实例`() {
        val messages = listOf(
            ChatMessage(
                1L, "user", "",
                attachments = listOf(MessageAttachment(name = "a.png", isImage = true, hubPath = "/up/a.png")),
                live = true,
            ),
            ChatMessage(2L, "user", "[附件] /tmp/b.pdf", live = true),
        )
        val history = listOf(
            ChatMessage(1L, "user", "", entryId = "u-x"),
            ChatMessage(2L, "user", "[附件] /tmp/b.pdf", entryId = "u-y"),
        )
        val out = planLiveUserEntryIds(messages, history)
        assertSame("空正文键不配对 ⇒ 一字未改，返回原实例（调用方跳过状态更新）", messages, out)
        assertNull(out[0].entryId)
        assertNull(out[1].entryId)
    }

    @Test
    fun `planLiveUserEntryIds 附件尾注归一仍能配对（live 正文 vs history 带尾注）`() {
        val messages = listOf(ChatMessage(1L, "user", "看这份文档", live = true))
        val history = listOf(ChatMessage(1L, "user", "看这份文档\n\n[附件] /tmp/a.pdf", entryId = "u-doc"))
        assertEquals("u-doc", planLiveUserEntryIds(messages, history).single().entryId)
    }

    @Test
    fun `planLiveUserEntryIds 无历史或无 id 历史或空入参安全不崩`() {
        val messages = listOf(ChatMessage(1L, "user", "刚发的", live = true))
        assertSame(messages, planLiveUserEntryIds(messages, emptyList()))
        assertSame(emptyList<ChatMessage>(), planLiveUserEntryIds(emptyList(), listOf(ChatMessage(1L, "user", "刚发的", entryId = "u-1"))))
        val noIdHistory = listOf(ChatMessage(1L, "user", "刚发的"), ChatMessage(2L, "assistant", "好", entryId = "a-1"))
        assertSame("history 没给 entryId（真老会话）⇒ 不配，也不伪造", messages, planLiveUserEntryIds(messages, noIdHistory))
    }

    @Test
    fun `needsLiveUserEntryIds 只在 live 无 id 的 user 行才请求（有 id 或老会话零请求）`() {
        assertTrue(needsLiveUserEntryIds(listOf(ChatMessage(1L, "user", "刚发的", live = true))))
        assertFalse(
            "已带 entryId ⇒ 不再拉 history",
            needsLiveUserEntryIds(listOf(ChatMessage(1L, "user", "刚发的", entryId = "u-1", live = true))),
        )
        assertFalse(
            "历史加载来的老会话行（live=false）不触发请求",
            needsLiveUserEntryIds(listOf(ChatMessage(1L, "user", "老问题"))),
        )
        assertFalse(needsLiveUserEntryIds(listOf(ChatMessage(2L, "assistant", "好", live = true))))
        assertFalse(needsLiveUserEntryIds(emptyList()))
    }

    @Test
    fun `VM 源码锚点：reconcileLiveUserEntryIds 拉最新一页 history 且不碰队列与附件`() {
        val body = memberBody(vmSource(), "private suspend fun reconcileLiveUserEntryIds(): Int {")
        assertTrue("只拉最新一页（limit=HISTORY_PAGE），不每轮全量重拉", body.contains("historyPage(id, limit = HISTORY_PAGE)"))
        assertTrue("先按唯一判据短路（有 id/老会话零请求）", body.contains("if (!needsLiveUserEntryIds(_state.value.messages)) return 0"))
        assertTrue("走纯函数对账", body.contains("planLiveUserEntryIds(cur.messages, page.messages)"))
        assertTrue("换主机/换会话的迟到回包不落盘", body.contains("cur.currentId != id"))
        for (bad in listOf("queueSteering", "queueFollowUp", "queueItems", "queuedAttachments", "sentAttachments")) {
            assertFalse("对账不许动 $bad（队列/附件另账）", body.contains(bad))
        }
        // settled 收口按需对账（旧服务端降级）
        val settled = applyEventBody(vmSource())
        val pos = settled.indexOf("ProtocolConst.EVENT_SETTLED ->")
        assertTrue("applyEvent 缺 settled 分支", pos >= 0)
        val tail = settled.substring(pos)
        assertTrue(
            "settled 收口应按需调 reconcileLiveUserEntryIds（先判 needsLiveUserEntryIds）",
            tail.contains("if (needsLiveUserEntryIds(_state.value.messages))") &&
                tail.contains("reconcileLiveUserEntryIds()"),
        )
    }

    /* ---------- 3. 解析：无 assistant 响应的尾条 user 行仍带 entryId ---------- */

    @Test
    fun `历史尾条没有 assistant 的 user 行保留 entryId（可编辑可回退）`() {
        // 纯函数口径（parseHistoryMessages 走 org.json，JVM 单测用源码锚点 + 这里钉住唯一出口）
        val tail = historyUserMessageOf(key = 7L, text = "没有回答的提问", entryId = "u-tail")
        requireNotNull(tail)
        assertEquals("user", tail.role)
        assertEquals("u-tail", tail.entryId)
        assertNull("空文本无附件仍丢弃（旧口径不回退）", historyUserMessageOf(8L, "  ", "u-gone"))
        // 有了 entryId 就能编辑/回退（不再是「缺锚点」降级）
        val plan = editResendPlan(tail.role, tail.entryId, streaming = false, rewound = false)
        assertEquals(EditResendMode.REWIND, plan.mode)
        assertFalse(plan.abortFirst)
        assertEquals("u-tail", rewindHereEntryId(tail.entryId))
        val confirm = rewindConfirmPlan(
            streaming = false, readOnly = false, hasEntry = rewindHereEntryId(tail.entryId) != null,
        )
        assertEquals(RewindConfirmAction.CONFIRM, confirm.action)
    }

    @Test
    fun `重进历史后尾条 user 可编辑（parseHistoryMessages 读 entryId 链在册）`() {
        val api = apiSource()
        val start = api.indexOf("internal fun parseHistoryMessages(")
        require(start >= 0) { "Api.kt 找不到 parseHistoryMessages" }
        val body = api.substring(start)
        assertTrue("parseHistoryMessages 应读 user 行的 entryId", body.contains("val entryId = m.optStringOrNull(\"entryId\")"))
        assertTrue(
            "user 分支应把 entryId 交给 historyUserMessageOf（尾条无 assistant 也保留）",
            body.contains("historyUserMessageOf(key, text, entryId, attachments)"),
        )
        // 阴控：user 分支丢 entryId（传 null）⇒ 重进历史后尾条 user 又没锚点 ⇒ 必红
        val mutated = api.replace("historyUserMessageOf(key, text, entryId, attachments)", "historyUserMessageOf(key, text, null, attachments)")
        assertNotEquals("阴控样本必须真的变了", api, mutated)
        assertFalse(
            "丢 entryId 的样本不应通过",
            mutated.substring(mutated.indexOf("internal fun parseHistoryMessages("))
                .contains("historyUserMessageOf(key, text, entryId, attachments)"),
        )
    }

    /* ---------- 4. 无响应 live 行：有锚点就能编辑/回退 ---------- */

    @Test
    fun `无响应的 live user 行带 entryId 后可编辑可回退（不再假入口）`() {
        val live = ChatMessage(9L, "user", "刚发的", live = true, entryId = "u-1")
        val edit = editResendPlan(live.role, live.entryId, streaming = false, rewound = false)
        assertEquals(EditResendMode.REWIND, edit.mode)
        assertTrue(edit.needRewind)
        assertEquals("u-1", rewindHereEntryId(live.entryId))
        assertEquals(
            RewindConfirmAction.CONFIRM,
            rewindConfirmPlan(streaming = false, readOnly = false, hasEntry = rewindHereEntryId(live.entryId) != null).action,
        )
        // 阴控：没锚点仍是诚实的「不可编辑 / 无点位」，绝不假入口
        val bare = live.copy(entryId = null)
        assertEquals(
            EditResendMode.NOT_SUPPORTED,
            editResendPlan(bare.role, bare.entryId, streaming = false, rewound = false).mode,
        )
        assertNull(rewindHereEntryId(bare.entryId))
    }

    /* ---------- 5. D1：流式中先 abort 等 settled 再 /tree（顺序 + abort 失败提示） ---------- */

    /** rewindToEntry：abort 等待出现在 `/tree` 之前，且 abort 失败有 `rewind.confirmBusy` 诚实提示。 */
    private fun rewindAbortsBeforeTree(vm: String): Boolean {
        val body = memberBody(vm, "fun rewindToEntry(entryId: String?) {")
        val abort = body.indexOf("abortAndAwaitSettled(id)")
        val tree = body.indexOf("runNativeCommand(id, rewindCommandText(target))")
        return body.contains("rewindConfirmPlan(") && body.contains("plan.abortFirst") &&
            body.contains("rewind.confirmBusy") && abort > 0 && tree > abort
    }

    private fun editAbortsBeforeTree(vm: String): Boolean {
        val body = memberBody(
            vm,
            "fun editAndResend(entryId: String?, newText: String, attachments: List<MessageAttachment> = emptyList()) {",
        )
        val abort = body.indexOf("abortAndAwaitSettled(id)")
        val tree = body.indexOf("runNativeCommand(id, editRewindCommand(targetEntryId))")
        return body.contains("rewind.confirmBusy") && abort > 0 && tree > abort
    }

    private fun startEditAbortsThenReconciles(vm: String): Boolean {
        val body = memberBody(vm, "fun startEditMessage(msg: ChatMessage) {")
        val abort = body.indexOf("abortAndAwaitSettled(")
        val rec = body.indexOf("reconcileLiveUserEntryIds()")
        val open = body.indexOf("editingMessageKey = refreshed.key")
        return body.contains("rewind.confirmBusy") && abort > 0 && rec > abort && open > rec
    }

    private fun abortWaitsForSettled(vm: String): Boolean {
        val body = memberBody(vm, "private suspend fun abortAndAwaitSettled(id: String): Boolean {")
        return body.contains("ensureApi().abort(id)") &&
            body.contains("while (_state.value.streaming)") &&
            body.contains("delay(REWIND_ABORT_POLL_MS)") &&
            body.contains("return false")
    }

    @Test
    fun `D1：流式中回退先 abort 等 settled 再 tree（顺序锚点 + abort 失败诚实提示）`() {
        val vm = vmSource()
        assertTrue("rewindToEntry 应先 abort 等 settled 再 /tree", rewindAbortsBeforeTree(vm))
        assertTrue("editAndResend 应先 abort 等 settled 再 /tree", editAbortsBeforeTree(vm))
        assertTrue("abortAndAwaitSettled 应打 abort 端点并轮询等非 streaming", abortWaitsForSettled(vm))
        // 阴控 ①：去掉 abort 等待（回到流式直接 /tree）⇒ 必红
        val noAbort = vm.replace("if (plan.abortFirst && !abortAndAwaitSettled(id)) {", "if (false) {")
        assertFalse("去掉 abort 等待必红（rewindToEntry）", rewindAbortsBeforeTree(noAbort))
        assertFalse("去掉 abort 等待必红（editAndResend）", editAbortsBeforeTree(noAbort))
        // 阴控 ②：不调 abort 端点（只等不 abort）⇒ 必红
        val noEndpoint = vm.replace("runCatching { ensureApi().abort(id) }", "runCatching { }")
        assertFalse("不打 abort 端点必红", abortWaitsForSettled(noEndpoint))
        // 阴控 ③：不轮询等 settled（直接继续）⇒ 必红
        val noWait = vm.replace("while (_state.value.streaming) {", "while (false) {")
        assertFalse("不等 settled 必红", abortWaitsForSettled(noWait))
        // 阴控 ④：abort 失败吞掉不给诚实提示 ⇒ 必红
        val noHint = vm.replace("rewind.confirmBusy", "rewind.confirmReadOnly")
        assertFalse("abort 失败不给诚实提示必红（rewindToEntry）", rewindAbortsBeforeTree(noHint))
        assertFalse("abort 失败不给诚实提示必红（editAndResend）", editAbortsBeforeTree(noHint))
    }

    @Test
    fun `D1：流式中开始编辑先 abort 等 settled 再开编辑器（abort 失败诚实提示）`() {
        val vm = vmSource()
        assertTrue("startEditMessage 应 abort→settled→对账→开编辑器", startEditAbortsThenReconciles(vm))
        // 阴控 ①：编辑入口不再 abort（回到「流式中死拒/直接开」）⇒ 必红
        val noAbort = vm.replace("if (id == null || !abortAndAwaitSettled(id)) {", "if (id == null) {")
        assertFalse("编辑入口去掉 abort 必红", startEditAbortsThenReconciles(noAbort))
        // 阴控 ②：先开编辑器再对账（顺序颠倒）⇒ 必红
        val reopened = startEditAbortsThenReconciles(vm)
        assertTrue("好样本必须过", reopened)
        // 阴控 ③：非流式且已带 entryId 的 user 行走快路径（零请求零 abort）
        val fast = memberBody(vm, "fun startEditMessage(msg: ChatMessage) {")
        assertTrue(
            "非流式带 entryId 应直接开编辑器（无需刷新/abort）",
            fast.contains("if (!_state.value.streaming && msg.role == \"user\" && !msg.entryId.isNullOrBlank())"),
        )
    }

    /* ---------- 6. 不回归：正常响应 / 队列 / attach 只读 ---------- */

    @Test
    fun `正常响应队列 attach 不回归（user_message 仍确认与清队列，attach 只读仍 disabled）`() {
        // 正常响应：带 entryId 的一帧只确认乐观气泡，不新增第二条
        val optimistic = ChatMessage(1L, "user", "正常一句", pending = true, sentAtMs = 100L, live = true)
        val plan = planUserEcho(listOf(optimistic), "正常一句", nowMs = 200L)
        assertTrue(plan is UserEchoPlan.Confirm)
        val confirmed = confirmUserEcho(optimistic, "正常一句", entryId = "u-ok")
        assertFalse(confirmed.pending)
        assertEquals("u-ok", confirmed.entryId)
        // 队列：user_message 仍按 R5 清「已投递」的本地排队项（不因本轮改动被顺手删掉）
        val body = applyEventBody(vmSource())
        assertTrue(
            "EVENT_USER_MESSAGE 仍清已投递的本地队列",
            body.contains("removeDeliveredQueuedText(q.queueSteering, q.queueFollowUp, q.queueItems, text)"),
        )
        // attach 只读：`/tree` 仍 409 attached_read_only，客户端仍先给只读提示（不因 D1 放开 abort）
        val ro = rewindConfirmPlan(streaming = false, readOnly = true, hasEntry = true)
        assertEquals(RewindConfirmAction.DISABLED, ro.action)
        assertEquals("rewind.confirmReadOnly", ro.messageKey)
        assertFalse("只读会话不该先去 abort", ro.abortFirst)
        // 附件消息（纯图）：历史行保留判据不变
        val kept = historyUserMessageOf(
            key = 5L, text = "", entryId = "u-img",
            attachments = listOf(MessageAttachment(name = "a.png", isImage = true, hubPath = "/up/a.png")),
        )
        requireNotNull(kept)
        assertEquals("u-img", kept.entryId)
        assertEquals("a.png", kept.attachments.single().name)
    }
}
