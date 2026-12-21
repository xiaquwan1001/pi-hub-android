package dev.pi.hub

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 an2：android Compose 接线与文案（A14 只调用 L1 纯函数，不在渲染层重定义）。
 *
 * 每条接线断言用源码锚点 + 变异阴控（删掉调用 / 改回旧形状 ⇒ 谓词必红）；纯函数值本身由 an1 的
 * 各 *Test 与 pending 夹具覆盖，这里只钉「渲染层真的接线了」与「无重复定义」。
 */
class DualClientAlignUiWiringTest {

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

    private fun blockFromBrace(source: String, needle: String, startAt: Int = source.indexOf(needle)): String {
        require(startAt >= 0) { "找不到 $needle" }
        val open = source.indexOf('{', startAt)
        require(open >= 0) { "$needle 后没有 `{`" }
        var depth = 0
        var i = open
        while (i < source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(startAt, i + 1)
                }
            }
            i++
        }
        error("$needle 的块没闭合")
    }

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
        return blockFromBrace(source, needle, i)
    }

    // ---------- B-10 会话动作清单 ----------
    private fun sessionContentUsesActionIds(ui: String): Boolean {
        val body = ui.substring(ui.indexOf("private fun sessionContentActions("))
        return body.contains("sessionActionIds(") &&
            body.contains("\"fork\" to SheetAction(t(\"ui.forkAsBranch\"))") &&
            body.contains("\"usage\" to SheetAction(label = t(\"usage.title\"))")
    }

    @Test
    fun `B-10 会话内菜单项由 sessionActionIds 驱动且含 usage`() {
        val ui = mainSource("Ui.kt")
        assertTrue(sessionContentUsesActionIds(ui))
        val mutated = ui.replace(
            "val ids = sessionActionIds(id.isNotBlank())",
            "val ids = listOf(\"fork\", \"export\", \"share\", \"compact\", \"entries\")",
        )
        assertFalse("删掉 sessionActionIds 调用后谓词应失败", sessionContentUsesActionIds(mutated))
    }

    // ---------- B-14 抽屉活跃计数 ----------
    private fun drawerShowsLiveSlot(ui: String): Boolean {
        val drawer = blockOf(ui, "private fun DrawerContent(")
        return drawer.contains("liveSlotView(liveCount, liveCap)") &&
            drawer.contains("liveSlot.text") &&
            drawer.contains("drawer.liveSlot") &&
            ui.contains("vm.loadActiveSettingsFor(st.activeHostId)")
    }

    @Test
    fun `B-14 抽屉工具栏显示 liveSlotView 的 N-M 入口`() {
        val ui = mainSource("Ui.kt")
        assertTrue(drawerShowsLiveSlot(ui))
        val mutated = ui.replace("liveSlotView(liveCount, liveCap)", "liveSlotView(0, 0)")
        assertFalse("N/M 不走纯函数 liveSlotView 后谓词应失败", drawerShowsLiveSlot(mutated))
    }

    // ---------- B-15 设置分类 ----------
    private fun settingsHomeUsesSections(settings: String): Boolean =
        blockOf(settings, "private fun SettingsHomePage(").contains("val sections = settingsSections(")

    @Test
    fun `B-15 设置首页分类走 settingsSections`() {
        val settings = mainSource("Settings.kt")
        assertTrue(settingsHomeUsesSections(settings))
        val mutated = settings.replace(Regex("val sections = settingsSections\\(LocalStrings.current\\)"), "val sections = emptyList<SettingsSection>()")
        assertFalse("去掉 settingsSections 调用后谓词应失败", settingsHomeUsesSections(mutated))
    }

    // ---------- B-16 插件总览 ----------
    private fun pluginsBodyUsesView(settings: String): Boolean {
        val body = blockOf(settings, "private fun PluginsBody(")
        return body.contains("pluginsView(info)") &&
            body.contains("view.sections.forEachIndexed") &&
            body.contains("section.empty") &&
            body.contains("section.oldServerUnknown")
    }

    @Test
    fun `B-16 插件页三段判据走 pluginsView`() {
        val settings = mainSource("Settings.kt")
        assertTrue(pluginsBodyUsesView(settings))
        val mutated = settings.replace("val view = pluginsView(info)", "val view = PluginsView(false, null, emptyList())")
        assertFalse("绕过 pluginsView 后谓词应失败", pluginsBodyUsesView(mutated))
    }

    // ---------- B-18 抽屉搜索（R-1 收起保词） ----------
    private fun drawerSearchKeepsQuery(ui: String): Boolean {
        val drawer = blockOf(ui, "private fun DrawerContent(")
        return drawer.contains("drawerSearchState(open = searchVisible, query = searchQuery)") &&
            drawer.contains("searchState.open") &&
            drawer.contains("searchState.clearVisible") &&
            !ui.contains("if (!searchVisible) searchQuery = \"\"")
    }

    @Test
    fun `B-18 抽屉搜索收起保词且清空键走 drawerSearchState`() {
        val ui = mainSource("Ui.kt")
        assertTrue(drawerSearchKeepsQuery(ui))
        val mutated = ui.replace("onToggleSearch = { searchVisible = !searchVisible }", "onToggleSearch = { searchVisible = !searchVisible; if (!searchVisible) searchQuery = \"\" }")
        assertFalse("回到收起清词后谓词应失败", drawerSearchKeepsQuery(mutated))
    }

    // ---------- B-19 工作区菜单项表 + B-20 长按触发 ----------
    private fun workspaceMenuWired(ui: String): Boolean {
        val target = blockOf(ui, "is ActionSheetTarget.WorkspaceTarget ->")
        return target.contains("workspaceMenuActions(") &&
            target.contains("filter { it.slot == MENU_SLOT_MENU }") &&
            target.contains("\"share\" -> add(SheetAction(t(\"ui.share\")") &&
            ui.contains("rowMenuTrigger(android.os.SystemClock.uptimeMillis() - press.downAt)")
    }

    @Test
    fun `B-19-B-20 工作区菜单按 workspaceMenuActions 建项且长按走 rowMenuTrigger`() {
        val ui = mainSource("Ui.kt")
        assertTrue(workspaceMenuWired(ui))
        val mutated = ui.replace("filter { it.slot == MENU_SLOT_MENU }", "filter { it.slot != MENU_SLOT_MENU }")
        assertFalse("菜单槽位过滤反了后谓词应失败", workspaceMenuWired(mutated))
        val noTrigger = ui.replace("rowMenuTrigger(android.os.SystemClock.uptimeMillis() - press.downAt)", "true")
        assertFalse("长按不走 rowMenuTrigger 后谓词应失败", workspaceMenuWired(noTrigger))
    }

    // ---------- B-22 连接状态详情 ----------
    private fun statusDialogUsesView(ui: String): Boolean {
        val body = blockFromBrace(ui, "if (showServerStatus) {")
        return body.contains("serverStatusView(") &&
            body.contains("st.serverOk") &&
            body.contains("st.checking") &&
            body.contains("view.token")
    }

    @Test
    fun `B-22 连接状态详情弹层走 serverStatusView`() {
        val ui = mainSource("Ui.kt")
        assertTrue(statusDialogUsesView(ui))
        val mutated = ui.replace("val view = serverStatusView(", "val view = ServerStatusView(\"\", \"\", \"\", \"\") // ")
        assertFalse("绕过 serverStatusView 后谓词应失败", statusDialogUsesView(mutated))
    }

    // ---------- B-23 首运引导 ----------
    private fun firstRunWired(ui: String, vm: String): Boolean =
        ui.contains("firstRunGuide(st.firstRunReach, st.firstRunDismissed)") &&
            ui.contains("FirstRunGuideDialog(") &&
            vm.contains("dismissFirstRunGuide()") &&
            vm.contains("firstRunReach = data.reach")

    @Test
    fun `B-23 首运引导消费 firstRunGuide 并以 prefs 关闭`() {
        val ui = mainSource("Ui.kt")
        val vm = mainSource("ViewModel.kt")
        assertTrue(firstRunWired(ui, vm))
        val mutated = ui.replace("firstRunGuide(st.firstRunReach, st.firstRunDismissed)", "FirstRunGuide(false, 0, false)")
        assertFalse("去掉 firstRunGuide 调用后谓词应失败", firstRunWired(mutated, vm))
    }

    // ---------- B-24 每轮用量行 ----------
    private fun replyUsesTurnUsageLine(ui: String): Boolean {
        val body = blockOf(ui, "private fun ReplyQuickActions(")
        val call = ui.substring(ui.indexOf("ReplyQuickActions(\n"), ui.indexOf("QuickKey(", ui.indexOf("ReplyQuickActions(\n")))
        return body.contains("turnUsageLine(model = model, usage = usage, durationMs = durationMs, contextWindow = contextWindow)") &&
            body.contains("t(\"turn.model\")") &&
            body.contains("t(\"turn.duration\")") &&
            body.contains("t(\"turn.cost\")") &&
            call.contains("model = view.model ?: view.provider")
    }

    @Test
    fun `B-24 每轮用量行走 turnUsageLine 且带 model 耗时 费用`() {
        val ui = mainSource("Ui.kt")
        assertTrue(replyUsesTurnUsageLine(ui))
        val mutated = ui.replace("model = view.model ?: view.provider,", "model = null,")
        assertFalse("删掉 model 传参后谓词应失败", replyUsesTurnUsageLine(mutated))
    }

    // ---------- B-25 生成中（单一文案键；A14 清零 + 新签名） ----------
    private fun generatingLabelWired(ui: String): Boolean =
        ui.contains("generatingLabel(GeneratingLabelInput())") &&
            ui.contains("Strings.t(generating.key)") &&
            !ui.contains("generating.tokens") &&
            !ui.contains("fun generatingLabel(")

    @Test
    fun `B-25 生成中走单一 generatingLabel 且 Ui 不分支 tokens 无重复定义`() {
        val ui = mainSource("Ui.kt")
        assertTrue(generatingLabelWired(ui))
        val mutated = ui + "\ninternal fun generatingLabel(usageTotal: Long?): String = \"\"\n"
        assertFalse("Ui 重新定义 generatingLabel 后谓词应失败", generatingLabelWired(mutated))
        val oldBranch = ui.replace("Strings.t(generating.key)", "if (generating.tokens != null) Strings.t(generating.key) else Strings.t(generating.key)")
        assertFalse("Ui 恢复按 tokens 分支后谓词应失败", generatingLabelWired(oldBranch))
    }

    // ---------- B-27 消息长按菜单（含回滚项 + A14） ----------
    private fun messageMenuWired(ui: String): Boolean {
        val helper = blockOf(ui, "private fun messageSheetActions(")
        return ui.contains("messageMenuActions(\n                                    role = \"user\"") &&
            ui.contains("messageMenuActions(\n                                    role = \"assistant\"") &&
            helper.contains("\"rewind\" -> onRewind?.let") &&
            !ui.contains("private fun messageMenuActions(")
    }

    @Test
    fun `B-27 消息菜单按 messageMenuActions 建项并含回滚项 且 Ui 无重复定义`() {
        val ui = mainSource("Ui.kt")
        assertTrue(messageMenuWired(ui))
        val mutated = ui.replace("\"rewind\" -> onRewind?.let", "\"rewind-disabled\" -> onRewind?.let")
        assertFalse("删掉回滚项映射后谓词应失败", messageMenuWired(mutated))
    }

    // ---------- B-28 用户气泡折叠 ----------
    private fun userBubbleUsesPureFn(ui: String): Boolean {
        val list = blockOf(ui, "private fun MessageList(")
        return list.contains("userBubbleCollapsed(") &&
            list.contains("USER_BUBBLE_COLLAPSE_CHARS") &&
            list.contains("st.collapsedUserKeys") &&
            list.contains("st.turnSelection") &&
            list.contains("longUserText") &&
            list.contains("if (st.turnSelection || !longUserText) null")
    }

    @Test
    fun `B-28 用户气泡折叠判据走 userBubbleCollapsed 且长文本-非多选门在`() {
        val ui = mainSource("Ui.kt")
        assertTrue(userBubbleUsesPureFn(ui))
        val mutated = ui.replace("if (st.turnSelection || !longUserText) null", "if (st.turnSelection) null")
        assertFalse("删掉长文本门后谓词应失败", userBubbleUsesPureFn(mutated))
    }
}
