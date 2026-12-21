package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * user-todo-20261220-r2 N5（X24）android 侧规范锁：
 * ① 编辑/回滚文案不再出现「新分支 / new branch」（同会话 /tree 换叶，旧分支保留）；
 * ② ReplyQuickActions 共享 5 键同序同 icon（TurnActions.kt#turnActionIconKeys）且都有 contentDescription；
 * ③ 用户长按菜单 copy 有文本必出 + 编辑/回滚均接原地编辑（onStartEdit），不得接 fork。
 *
 * 每条判据都带正控 + 变异阴控（注入旧文案 / 坏序 / 改接 fork ⇒ 谓词必红）。
 */
class ReplyActionsSpecTest {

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

    private fun mainSource(name: String): String =
        repoFile("app/src/main/java/dev/pi/hub/$name").readText()

    /** 取函数体（跳过参数列表里的默认 lambda `{}`，从形参括号闭合后的函数体 `{` 起算）。 */
    private fun blockOf(source: String, needle: String): String {
        val start = source.indexOf(needle)
        require(start >= 0) { "找不到 $needle" }
        var i = start
        while (i < source.length && source[i] != '(') i++
        var paren = 0
        while (i < source.length) {
            when (source[i]) {
                '(' -> paren++
                ')' -> paren--
                '{' -> if (paren == 0) break
            }
            i++
        }
        require(i < source.length) { "$needle 找不到函数体 `{`" }
        var depth = 0
        var j = i
        while (j < source.length) {
            when (source[j]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(start, j + 1)
                }
            }
            j++
        }
        error("$needle 的块没闭合")
    }

    // ---------- ① 编辑/回滚文案：不得再出现「新分支 / new branch」 ----------

    private val editRollbackKeys = listOf("ui.rollbackNote", "ui.editAndSendNewBranch")
    private val forbiddenZh = listOf("新分支")
    private val forbiddenEn = listOf("new branch", "start a new branch", "starts a new branch")

    private fun textIsEditRollbackSafe(zh: Map<String, String>, en: Map<String, String>): Boolean {
        for (key in editRollbackKeys) {
            val z = zh[key] ?: return false
            val e = en[key] ?: return false
            if (forbiddenZh.any { it in z }) return false
            if (forbiddenEn.any { it in e.lowercase() }) return false
        }
        return true
    }

    /** 真实表检查（阴控里注入旧值必须红）。 */
    private fun realEditRollbackCopyOk(zh: Map<String, String> = ZH_CN, en: Map<String, String> = EN): Boolean =
        textIsEditRollbackSafe(zh, en) &&
            zh["ui.rollbackNote"]!!.contains("同一会话") &&
            zh["ui.rollbackNote"]!!.contains("旧分支保留") &&
            zh["ui.editAndSendNewBranch"]!!.contains("同会话回滚") &&
            zh["ui.editAndSendNewBranch"]!!.contains("旧分支保留") &&
            en["ui.rollbackNote"]!!.contains("same session") &&
            en["ui.rollbackNote"]!!.contains("old branch") &&
            en["ui.editAndSendNewBranch"]!!.contains("same session") &&
            en["ui.editAndSendNewBranch"]!!.contains("old branch")

    @Test
    fun `N5 编辑与回滚文案同会话保留旧分支且不含新分支`() {
        assertTrue(realEditRollbackCopyOk())
        assertEquals(
            "改成你编辑后的版本，在同一会话内回滚到这条消息之前重新回答（旧分支保留，不新建会话）。",
            ZH_CN.getValue("ui.rollbackNote"),
        )
        assertEquals("编辑并发送 · 同会话回滚（旧分支保留）", ZH_CN.getValue("ui.editAndSendNewBranch"))
        assertEquals(
            "Uses your edited version and rewinds to before this message in the same session to answer again (the old branch is kept; no new session).",
            EN.getValue("ui.rollbackNote"),
        )
        assertEquals("Edit and send · rewinds in the same session (old branch kept)", EN.getValue("ui.editAndSendNewBranch"))
    }

    @Test
    fun `N5 阴控 文案退回旧新分支措辞必红`() {
        // 坏样本 a) zh 退回旧「开一个新分支」
        val oldZh = ZH_CN + mapOf(
            "ui.rollbackNote" to "改成你编辑后的版本，从这条消息开一个新分支重新回答（原分支保留）。",
        )
        assertFalse(realEditRollbackCopyOk(zh = oldZh))
        // 坏样本 b) zh 编辑框退回旧「会从这条开一个新分支」
        val oldZhEdit = ZH_CN + mapOf("ui.editAndSendNewBranch" to "编辑并发送 · 会从这条开一个新分支")
        assertFalse(realEditRollbackCopyOk(zh = oldZhEdit))
        // 坏样本 c) en 退回旧 "starts a new branch from this message"
        val oldEn = EN + mapOf(
            "ui.rollbackNote" to "Uses your edited version and starts a new branch from this message to answer again (the original branch is kept).",
        )
        assertFalse(realEditRollbackCopyOk(en = oldEn))
        // 坏样本 d) en 编辑框退回旧 "starts a new branch from here"
        val oldEnEdit = EN + mapOf("ui.editAndSendNewBranch" to "Edit and send · starts a new branch from here")
        assertFalse(realEditRollbackCopyOk(en = oldEnEdit))
    }

    @Test
    fun `N5 显式分叉文案仍保留新分支（不误伤 fork 键）`() {
        // 显式分叉是另一件事（复制为新分支 / 分叉会话），本轮不得改动
        assertEquals("复制为新分支", ZH_CN.getValue("ui.forkAsBranch"))
        assertEquals("分叉会话", ZH_CN.getValue("ui.forkSession"))
        assertEquals("Copy as new branch", EN.getValue("ui.forkAsBranch"))
        assertTrue("ui.forkSession" in ZH_CN)
    }

    // ---------- ② ReplyQuickActions：共享 5 键同序同 icon + contentDescription ----------

    private val sharedQuickActs = listOf("copy", "speak", "usage", "fork", "rewind")
    private val sharedContentDescs = mapOf(
        "copy" to "common.copy",
        "speak" to "ui.readAloud",
        "usage" to "usage.title",
        "fork" to "ui.forkSession",
        "rewind" to "ui.rollbackEdit",
    )

    /** 从 ReplyQuickActions 函数体解析 `QuickKey(...)` 调用的顺序与参数（图标名 + contentDescription 键）。 */
    private fun quickKeyCalls(ui: String): List<Pair<String, List<String>>> {
        val body = blockOf(ui, "private fun ReplyQuickActions(")
        val rowStart = body.indexOf("QuickKey(Icons.Outlined.ContentCopy")
        require(rowStart >= 0) { "ReplyQuickActions 找不到 ContentCopy 键" }
        val calls = ArrayList<Pair<String, List<String>>>()
        var i = rowStart
        while (i < body.length) {
            val at = body.indexOf("QuickKey(", i)
            if (at < 0) break
            // 括号配平取完整调用（含 if/else 里的 Icons.Outlined.*）
            var j = at + "QuickKey(".length
            var paren = 1
            while (j < body.length && paren > 0) {
                when (body[j]) {
                    '(' -> paren++
                    ')' -> paren--
                }
                if (paren > 0) j++
            }
            val call = body.substring(at, minOf(j + 1, body.length))
            val icons = Regex("""Icons\.Outlined\.(\w+)""").findAll(call).map { it.groupValues[1] }.toList()
            // 共享键的 contentDescription 键（朗读态含 stopReading / readAloud 两键）
            val known = sharedContentDescs.values.toSet() + setOf("ui.stopReading")
            val keys = Regex("""t\("([^"]+)"\)""").findAll(call).map { it.groupValues[1] }.filter { it in known }.toList()
            if (icons.isNotEmpty()) {
                // 朗读键是 if (speaking) t("ui.stopReading") else t("ui.readAloud")：两键都挂同一 icon
                calls += icons.last() to keys
            }
            i = j + 1
        }
        return calls
    }

    private fun replyQuickActionsSpecOk(ui: String): Boolean {
        val body = blockOf(ui, "private fun ReplyQuickActions(")
        val calls = quickKeyCalls(ui)
        // 每个共享键的 icon 语义与 [turnActionIconKeys] 一致、contentDescription 键齐备、在行内按共享序出现
        val expectedIcons = mapOf(
            "copy" to "ContentCopy",
            "speak" to "VolumeUp",
            "usage" to "QueryStats",
            "fork" to "CallSplit",
            "rewind" to "Edit",
        )
        for (act in sharedQuickActs) {
            val desc = sharedContentDescs.getValue(act)
            if (!body.contains("\"$desc\"")) return false
            if (!calls.any { it.first == expectedIcons.getValue(act) && desc in it.second }) return false
        }
        // 共享 5 键的 icon 调用在函数体内同序（copy→speak→usage→fork→rewind）；forward(Share) 是端适配，排在其后
        val iconSeq = calls.map { it.first }
        val sharedSeq = iconSeq.filter { it in expectedIcons.values.toSet() }
        if (sharedSeq != sharedQuickActs.map { expectedIcons.getValue(it) }) return false
        // 朗读态切 Stop 且 active = speaking
        if (!body.contains("Icons.Outlined.Stop") || !body.contains("ui.stopReading")) return false
        if (!body.contains("active = speaking")) return false
        // 转发是端适配（D-N5-1）：仍在但排在共享 5 键之后（不再夹在 copy 与 speak 中间）
        val forwardIdx = iconSeq.indexOf("Share")
        val rewindIdx = iconSeq.indexOf("Edit")
        if (forwardIdx >= 0 && forwardIdx < rewindIdx) return false
        return true
    }

    @Test
    fun `N5 ReplyQuickActions 共享 5 键同序同 icon 且都有 contentDescription`() {
        val ui = mainSource("Ui.kt")
        assertTrue(replyQuickActionsSpecOk(ui))
        // 与纯函数 icon 表对齐：copy→content-copy, speak→volume-up, usage→query-stats, fork→call-split, rewind→edit
        assertEquals(
            listOf("copy", "speak", "usage", "fork", "rewind"),
            turnActionIconKeys().map { it.first },
        )
        val calls = quickKeyCalls(ui)
        assertEquals(
            listOf("ContentCopy", "VolumeUp", "QueryStats", "CallSplit", "Edit", "Share"),
            calls.map { it.first },
        )
    }

    @Test
    fun `N5 阴控 ReplyQuickActions 序错或删 contentDescription 必红`() {
        val ui = mainSource("Ui.kt")
        // 坏样本 a) 把转发挪回 copy 之后（共享 5 键不再同序）⇒ 必红
        val forwardLine = "            if (onForward != null) QuickKey(Icons.Outlined.Share, t(\"ui.forward\"), onForward)\n"
        val reordered = ui.replace(forwardLine, "")
            .replace(
                "            QuickKey(Icons.Outlined.ContentCopy, t(\"common.copy\"), onCopy)\n",
                "            QuickKey(Icons.Outlined.ContentCopy, t(\"common.copy\"), onCopy)\n$forwardLine",
            )
        assertFalse(replyQuickActionsSpecOk(reordered))
        // 坏样本 b) 删掉某键的 contentDescription 文案（copy）⇒ 必红
        val noCopyDesc = ui.replaceFirst("QuickKey(Icons.Outlined.ContentCopy, t(\"common.copy\"), onCopy)", "QuickKey(Icons.Outlined.ContentCopy, t(\"ui.copyNow\"), onCopy)")
        assertFalse(replyQuickActionsSpecOk(noCopyDesc))
        // 坏样本 c) 朗读键不切 Stop（只留 VolumeUp）⇒ 必红
        val noStop = ui.replace("if (speaking) Icons.Outlined.Stop else Icons.Outlined.VolumeUp", "Icons.Outlined.VolumeUp")
        assertFalse(replyQuickActionsSpecOk(noStop))
        // 坏样本 d) 交换 usage/fork 两个键 ⇒ 必红
        val swapped = ui.replace(
            "            QuickKey(Icons.Outlined.QueryStats, t(\"usage.title\"), onUsage)\n            if (onFork != null) QuickKey(Icons.Outlined.CallSplit, t(\"ui.forkSession\"), onFork)",
            "            if (onFork != null) QuickKey(Icons.Outlined.CallSplit, t(\"ui.forkSession\"), onFork)\n            QuickKey(Icons.Outlined.QueryStats, t(\"usage.title\"), onUsage)",
        )
        assertFalse(replyQuickActionsSpecOk(swapped))
    }

    // ---------- ③ 用户长按菜单：copy 有文本必出 + 编辑/回滚接原地编辑（非 fork） ----------

    /** 取 Ui.kt 中含 `role = "user"` 的 `messageSheetActions(...)` 调用块（用户长按菜单）。 */
    private fun userMenuBlock(ui: String): String {
        var at = ui.indexOf("messageSheetActions(")
        while (at >= 0) {
            var j = at + "messageSheetActions(".length
            var paren = 1
            while (j < ui.length && paren > 0) {
                when (ui[j]) {
                    '(' -> paren++
                    ')' -> paren--
                }
                if (paren > 0) j++
            }
            val call = ui.substring(at, minOf(j + 1, ui.length))
            if (call.contains("role = \"user\",")) return call
            at = ui.indexOf("messageSheetActions(", at + 1)
        }
        error("Ui.kt 找不到含 role = \"user\" 的 messageSheetActions 调用")
    }

    private fun userMenuEditWiringOk(ui: String): Boolean {
        val block = userMenuBlock(ui)
        return block.contains("role = \"user\",") &&
            block.contains("hasText = msg.text.isNotBlank()") &&
            block.contains("canEditResend = msg.entryId != null") &&
            // 长按 B-27 项表（L1 纯函数）驱动：copy / rewind / editAndSend 都在
            block.contains("messageMenuActions(") &&
            // rewind 与 editAndSend 都接原地编辑（onStartEdit），不得接 onFork
            block.contains("onRewind = onStartEdit,") &&
            block.contains("onEditResend = if (msg.entryId != null) onStartEdit else null,") &&
            !block.contains("onRewind = onFork") &&
            !block.contains("onEditResend = if (msg.entryId != null) onFork")
    }

    private fun userMenuForkStillExplicit(ui: String): Boolean {
        val block = userMenuBlock(ui)
        return block.contains("onFork = onFork,") &&
            ui.contains("onFork = { vm.forkFromMessage(item.msg) }") &&
            ui.contains("onStartEdit = { vm.startEditMessage(item.msg) }")
    }

    @Test
    fun `N5 用户长按菜单 copy 有文本必出 编辑与回滚均接原地编辑而非 fork`() {
        val ui = mainSource("Ui.kt")
        assertTrue(userMenuEditWiringOk(ui))
        assertTrue(userMenuForkStillExplicit(ui))
        // 纯表口径：user 有文本且可编辑 ⇒ copy, rewind, editAndSend
        assertEquals(
            listOf("copy", "rewind", "editAndSend"),
            messageMenuActions(
                role = "user",
                hasText = true,
                canFork = false,
                canShare = false,
                canEditResend = true,
                canSelectTurn = false,
            ),
        )
        // 无文本时 copy 不出（「有文本必出」的反面）
        assertFalse(
            "copy" in messageMenuActions(role = "user", hasText = false, canEditResend = true),
        )
        // 原地编辑落到 MessageEditBox（不是 fork）：onStartEdit → startEditMessage → MessageEditBox
        val vm = mainSource("ViewModel.kt")
        assertTrue(vm.contains("fun startEditMessage(msg: ChatMessage)"))
        assertEquals(
            true,
            blockOf(ui, "private fun MessageItem(").contains("MessageEditBox("),
        )
    }

    @Test
    fun `N5 阴控 用户菜单 rewind 或 editAndSend 改接 fork 必红`() {
        val ui = mainSource("Ui.kt")
        // 坏样本 a) rewind 改接 onFork ⇒ 必红
        val forkRewind = ui.replaceFirst("onRewind = onStartEdit,", "onRewind = onFork,")
        assertFalse(userMenuEditWiringOk(forkRewind))
        // 坏样本 b) editAndSend 改接 onFork ⇒ 必红
        val forkEdit = ui.replaceFirst(
            "onEditResend = if (msg.entryId != null) onStartEdit else null,",
            "onEditResend = if (msg.entryId != null) onFork else null,",
        )
        assertFalse(userMenuEditWiringOk(forkEdit))
        // 坏样本 c) 去掉 hasText 判据（无文本也恒定给 copy 菜单）⇒ 必红
        val noHasText = ui.replaceFirst("hasText = msg.text.isNotBlank(),", "hasText = true,")
        assertFalse(userMenuEditWiringOk(noHasText))
        // 坏样本 d) 显式分叉不走 forkFromMessage ⇒ 必红
        val noFork = ui.replace("onFork = { vm.forkFromMessage(item.msg) }", "onFork = {}")
        assertFalse(userMenuForkStillExplicit(noFork))
    }
}
