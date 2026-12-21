package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r13 C-1/C-2：＋ 面板七项顺序（含 subagent-panel-entry-r1 新增的「子代理」；android-queue-sheet-r1
 * 把「排队」移出面板，改独立底部弹出面板）+ 模式键气泡文案 + 气泡时长。
 *
 * 口径来自用户 2026-12-11 17:25 真机反馈：低频功能（附件图片/文件、推理强度、模型、插件）收进「＋」面板，
 * 模式键只留 icon、单击后用几秒气泡解释；上下文 chip 不迁移（已由回合结束统计代替）。
 */
class ComposerPanelTest {

    @Test
    fun `面板七项且顺序固定`() {
        // ui-r17 T2：用户要求「功能按钮里面添加一个查看计费和上下文的」⇒ 面板多一项「用量」，
        // 复用回合末的 UsageDialog，只加入口；偏高频排在附件之后。
        // subagent-panel-entry-r1：子代理是插件能力 ⇒ 紧挨「插件」排在末尾两项（用户 2026-12-13 17:58
        // 截图：详情顶栏的徽标把标题/AI 工作状态挤掉了，入口搬进这里）。
        // android-queue-sheet-r1：用户 2026-12-19 真机反馈排队项夹在功能菜单里 ⇒ 「排队」移出面板（8→7），
        // 改由输入栏「排队 N」徽标打开独立底部弹出面板（ComposerPanelQueue 复用）。
        // i18n-r1：面板项是稳定 id（when 分支/顺序用），显示文案在 Strings 表（zh-CN 逐字见下断言）。
        assertEquals(
            listOf("image", "file", "usage", "reasoning", "model", "subagent", "plugins"),
            composerPanelItems(),
        )
        assertEquals(7, composerPanelItems().size)
        assertEquals(
            listOf("图片", "文件", "用量", "推理强度", "模型", "子代理", "插件"),
            composerPanelItems().map { ZH_CN.getValue(composerPanelLabelKey(it)) },
        )
    }

    @Test
    fun `排队不再夹在功能面板（android-queue-sheet-r1）`() {
        // 正控：七项里没有 queue、标签面也没有「排队」。
        val items = composerPanelItems()
        assertFalse("queue 不得回到 ＋ 功能面板", items.contains("queue"))
        assertTrue("面板标签不得再出现「排队」", items.none { ZH_CN.getValue(composerPanelLabelKey(it)).contains("排队") })
        // 阴控：把 queue 塞回列表必须被上面的判据抓到（坏实现形状对照）。
        val bad = listOf("image", "file", "usage", "queue", "reasoning", "model", "subagent", "plugins")
        assertTrue("坏实现（带 queue 的 8 项）必被正控判据抓红", bad.contains("queue") && bad != items)
    }

    @Test
    fun `子代理在插件区（紧邻插件、插件仍是最后一项）`() {
        val items = composerPanelItems()
        val subagent = items.indexOf("subagent")
        val plugin = items.indexOf("plugins")
        assertTrue("面板里没有「子代理」行", subagent >= 0)
        assertEquals("子代理 必须紧邻「插件」（插件区）", plugin - 1, subagent)
        assertEquals("「插件」仍是面板最后一项", items.lastIndex, plugin)
    }

    @Test
    fun `子代理行尾注去掉重复标签、0 个时不给尾巴`() {
        // 行标签已经是「子代理」，尾巴只留「N 个（在跑 k）」（文案源头仍是 subagentBadgeText）。
        val tail = composerSubagentTrailing(subagentBadgeText(
            listOf(
                SubagentRun("r1", "a", "agent", "running", 1, "child-1", alive = true),
                SubagentRun("r2", "b", "agent", "done", 2, "child-2", alive = true),
                SubagentRun("r3", "c", "agent", "done", 3, "child-3", alive = false),
            )
        ))
        assertEquals("3 个（在跑 2）", tail)
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "subagent.badge", "total" to 3, "running" to 2)
                .removePrefix(ZH_CN.getValue("subagent.badgePrefix")).trim(),
            tail,
        )
        // 旧服务端没有 agents[] / 空清单 ⇒ 空串 ⇒ null（不画「子代理 0 个」）。
        assertEquals("", subagentBadgeText(emptyList()))
        assertNull(composerSubagentTrailing(subagentBadgeText(emptyList())))
        assertNull(composerSubagentTrailing(""))
        assertNull(composerSubagentTrailing(ZH_CN.getValue("subagent.badgePrefix")))
    }

    @Test
    fun `面板不重复、不含已删掉的上下文 chip`() {
        val items = composerPanelItems()
        assertEquals(items.size, items.toSet().size)
        assertTrue("上下文占用不迁移（用户明确已由回合结束统计代替）", items.none { it.contains("context") })
        assertTrue(
            "上下文占用不迁移（标签面）",
            items.none { ZH_CN.getValue(composerPanelLabelKey(it)).contains("上下文") },
        )
    }

    @Test
    fun `气泡文案两态`() {
        assertEquals(ZH_CN.getValue("composer.sendMode.steer"), sendModeHint(steer = true))
        assertEquals(ZH_CN.getValue("composer.sendMode.followUp"), sendModeHint(steer = false))
    }

    // ---------- dispatch-r5 lane A1 / DUAL-CLIENT-ALIGN #A2：面板「插件」行只留本会话可做的事 ----------

    /** 全局三段（主机已安装 / hub 已加载 / 客户端接入点）的段 id —— 会话级入口一个都不许有。 */
    private val globalPluginSegments = listOf("host", "hub", "clients")

    @Test
    fun `正样本：有插件注入命令时只显示命令段 + 指路句`() {
        assertEquals(
            listOf(COMPOSER_PLUGIN_SEGMENT_COMMANDS, COMPOSER_PLUGIN_SEGMENT_HINT),
            composerPluginEntryItems(extensionCommandCount = 3),
        )
        // 只有本会话可做的事：命令段永远第一个，指路句永远最后一句。
        assertEquals(COMPOSER_PLUGIN_SEGMENT_HINT, composerPluginEntryItems(1).last())
    }

    @Test
    fun `正样本：没有插件命令时是空态 + 指路句（不画空列表）`() {
        assertEquals(
            listOf(COMPOSER_PLUGIN_SEGMENT_EMPTY, COMPOSER_PLUGIN_SEGMENT_HINT),
            composerPluginEntryItems(extensionCommandCount = 0),
        )
    }

    @Test
    fun `负样本：面板插件弹层永远不含全局三段（主机安装、hub 已加载、接入点）`() {
        for (count in listOf(-1, 0, 1, 99)) {
            val items = composerPluginEntryItems(count)
            globalPluginSegments.forEach { seg ->
                assertFalse("面板弹层不许出现全局段「$seg」（count=$count）", items.contains(seg))
            }
            // 也不许出现别的第三种段（段 id 只有这三种，UI 的 when 才不会落空）。
            val allowed = setOf(
                COMPOSER_PLUGIN_SEGMENT_COMMANDS,
                COMPOSER_PLUGIN_SEGMENT_EMPTY,
                COMPOSER_PLUGIN_SEGMENT_HINT,
            )
            assertTrue("段 id 越界（count=$count）：$items", allowed.containsAll(items))
        }
    }

    @Test
    fun `指路句指向全局设置页的插件页`() {
        assertEquals(ZH_CN.getValue("composer.pluginHint"), COMPOSER_PLUGIN_HINT)
        assertTrue("指路句没说去设置", COMPOSER_PLUGIN_HINT.contains("设置"))
        assertTrue("指路句没说插件页", COMPOSER_PLUGIN_HINT.contains("插件"))
    }

    @Test
    fun `气泡停留时间是几秒量级`() {
        assertTrue("气泡太短看不清", MODE_HINT_MS >= 2000L)
        assertTrue("气泡太久挡输入", MODE_HINT_MS <= 5000L)
    }

    // ---------- composer-panel-toggle-r1：「＋」面板「只开」开合语义（点 × 收回后不再被同一手势翻回展开） ----------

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

    @Test
    fun `点 × 收回后同一手势的 ＋ 点击仍是收起（dismiss 后 anchorTap 不翻回展开）`() {
        // 根因（DIAGNOSIS.md §1）：Popup(focusable=false) 下点 × 的手势 DOWN 先 outside-dismiss
        // （expanded=false），UP 再轮到宿主窗口的 clickable。旧 toggle（!expanded）在这里会翻回 true。
        val t = ComposerPanelToggle().onAnchorTap(anchorEnabledAtDown = true) // 点 ＋：展开
        assertTrue("收起态点 ＋ 应展开", t.expanded)
        // 展开态按下 × 的那一刻键已 disabled（enabled = !expanded ⇒ false）
        t.onDismiss() // DOWN：Popup ACTION_OUTSIDE ⇒ onDismissRequest
        t.onAnchorTap(anchorEnabledAtDown = false) // UP：同一个手势，click 不构成「开」
        assertFalse("dismiss 后同一手势的 anchorTap 不得重新展开（用户反馈的收回后迅速展开）", t.expanded)
    }

    @Test
    fun `开 → 收起 → 再开：收起后点 ＋ 仍能重新展开（徽标已改开独立底部面板）`() {
        // android-queue-sheet-r1（REVIEW P2-2）：排队徽标不再走 panelExpanded 状态机（改开独立
        // ModalBottomSheet，见 Ui.kt 徽标 clickable 与本类「源码锚点」用例）；这里只验 ＋ 键。
        val t = ComposerPanelToggle()
        assertFalse("初始应是收起态", t.expanded)
        t.onAnchorTap(anchorEnabledAtDown = true)
        assertTrue(t.expanded)
        t.onDismiss() // 点面板内任一项 / 点面板外 / 点 ×
        assertFalse(t.expanded)
        t.onAnchorTap(anchorEnabledAtDown = true) // 收起态键恢复 enabled，点它只开
        assertTrue("收起态点 ＋ 应能再展开", t.expanded)
    }

    @Test
    fun `dismiss 幂等：连续与重复收起都保持收起`() {
        val t = ComposerPanelToggle(expanded = true)
        repeat(3) { t.onDismiss() }
        assertFalse(t.expanded)
        t.onAnchorTap(anchorEnabledAtDown = false)
        assertFalse("收起幂等后仍不得被无效点击（键 disable）重新打开", t.expanded)
        assertFalse("UI 初始态取 panelAfterDismiss() = 收起", panelAfterDismiss())
    }

    @Test
    fun `＋ 键入口：收起态开、展开态那一下只收起（徽标已改开独立底部面板）`() {
        // UI 侧 ＋ 键接 clickable(enabled = !panelExpanded) { panelExpanded = true }；
        // 排队徽标点击打开独立底部面板（queueSheetOpen = true），不再走本状态机。
        for (entry in listOf("＋ 键")) {
            val t = ComposerPanelToggle()
            t.onAnchorTap(anchorEnabledAtDown = true)
            assertTrue("$entry 在收起态应能展开", t.expanded)
            t.onDismiss()
            t.onAnchorTap(anchorEnabledAtDown = false)
            assertFalse("$entry 展开态点那一下（×/chip）只能是收起", t.expanded)
        }
    }

    @Test
    fun `源码锚点：＋ 键只开语义仍在，排队徽标改开独立底部面板`() {
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        val inputBar = ui.substring(ui.indexOf("private fun InputBar("), ui.indexOf("internal const val INPUT_ACTION_STOP"))
        assertFalse(
            "InputBar 不得再出现 panelExpanded = !panelExpanded（toggle 会导致点 × 收回后又被翻回展开）",
            inputBar.contains("panelExpanded = !panelExpanded"),
        )
        val openOnly = "clickable(enabled = !panelExpanded) { panelExpanded = true }"
        assertEquals(
            "＋ 键仍走只开语义（排队徽标已改开独立底部面板，不再复用 panelExpanded）",
            1,
            Regex(Regex.escape(openOnly)).findAll(inputBar).count(),
        )
        val badgeStart = inputBar.indexOf("排队徽标（android-queue-badge-r1）")
        val plusStart = inputBar.indexOf("「＋」入口（ui-r18 T1）")
        assertTrue("找得到排队徽标块与 ＋ 入口块", badgeStart >= 0 && plusStart > badgeStart)
        val badge = inputBar.substring(badgeStart, plusStart)
        assertTrue("排队徽标点击打开独立底部面板（queueSheetOpen = true）", badge.contains("queueSheetOpen = true"))
        assertFalse("排队徽标点击不得再写 panelExpanded = true", badge.contains("panelExpanded = true"))
        assertTrue("底部面板用 ModalBottomSheet 从底部弹出", inputBar.contains("ModalBottomSheet("))
        assertTrue("底部面板复用 ComposerPanelQueue", inputBar.contains("ComposerPanelQueue("))
        assertTrue("底部面板可收起（onDismissRequest）", inputBar.contains("onDismissRequest = { queueSheetOpen = false }"))
        assertTrue("Popup outside-dismiss 仍要收起", inputBar.contains("onDismissRequest = { panelExpanded = false }"))
        assertTrue("弹层 focusable=true 独占外部触摸（点 × 收回不再透传宿主重开）", inputBar.contains("PopupProperties(focusable = true)"))
        assertFalse("不得回退 focusable=false（同手势 DOWN dismiss / UP 戳中宿主又弹开）", inputBar.contains("PopupProperties(focusable = false)"))
        assertTrue("初始态取自状态机 panelAfterDismiss()", inputBar.contains("mutableStateOf(panelAfterDismiss())"))
    }

    @Test
    fun `回归：点 × 收回后不弹开（focusable=true 独占外部触摸 + 只开语义不变）`() {
        // 用户 2026-12-19 真机复报：按住 × 时 Popup outside-dismiss 收起，松手 UP 又命中宿主把
        // panelExpanded 置回 true ⇒ 面板又弹开。修复 = 弹层 focusable=true 独占外部触摸（不再把同一
        // 次点击透传宿主）；同时 ＋ 键仍只开、无 toggle。
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        val inputBar = ui.substring(ui.indexOf("private fun InputBar("), ui.indexOf("internal const val INPUT_ACTION_STOP"))
        assertTrue("主修复在源码里：PopupProperties(focusable = true)", inputBar.contains("PopupProperties(focusable = true)"))
        assertFalse("反向断言：不得残留 focusable = false", inputBar.contains("PopupProperties(focusable = false)"))
        assertFalse("反向断言：不得写回 panelExpanded = !panelExpanded", inputBar.contains("panelExpanded = !panelExpanded"))
        // 状态机正控：点 ＋ 展开 → 点 ×（DOWN outside-dismiss，UP 按下瞬间键已 disabled）不重开。
        val t = ComposerPanelToggle()
        t.onAnchorTap(anchorEnabledAtDown = true)
        assertTrue("收起态点 ＋ 展开", t.expanded)
        t.onDismiss()
        t.onAnchorTap(anchorEnabledAtDown = false)
        assertFalse("同一次手势的 UP 不得把面板重新弹开", t.expanded)
        // 状态机阴控：坏实现（展开态按下仍当 enabled）会重开 ⇒ 本阴性对照抓红。
        val bad = ComposerPanelToggle(expanded = true)
        bad.onDismiss()
        bad.onAnchorTap(anchorEnabledAtDown = true)
        assertTrue("坏实现（没有按下瞬间快照）确实会重开 ⇒ 判据能抓红", bad.expanded)
    }

    @Test
    fun `dual-client-align-r2 B-11 夹具：composer-panel-items-7 与 label-keys`() {
        // 夹具真源：pending/composer-panel.json（与 web 项表同序）
        assertEquals(
            listOf("image", "file", "usage", "reasoning", "model", "subagent", "plugins"),
            composerPanelItems(),
        )
        assertEquals(
            listOf(
                "composer.panel.image",
                "composer.panel.file",
                "composer.panel.usage",
                "composer.panel.reasoning",
                "composer.panel.model",
                "composer.panel.subagent",
                "composer.panel.plugins",
            ),
            composerPanelItems().map { composerPanelLabelKey(it) },
        )
    }

    @Test
    fun `dual-client-align-r2 B-11 夹具：send-mode-hint-3000（R-4 仅验纯函数 + 常量）`() {
        // 夹具真源：pending/send-mode-hint.json（sides:[android]，不强制 web 气泡 UI）
        assertEquals("已切到「插队」：这句话马上加进这一轮", sendModeHint(steer = true))
        assertEquals("已切到「排队」：等这一轮说完再发", sendModeHint(steer = false))
        assertEquals(3000L, MODE_HINT_MS)
    }

    @Test
    fun `坏样本 bad-composer-panel-missing-subagent：少一项或缺 id 用文案当 id 必须红`() {
        val items = composerPanelItems()
        assertTrue("subagent 必须在项表里", "subagent" in items)
        assertFalse("不得用文案当 id", items.any { it.contains("子代理") })
        assertFalse(items == listOf("image", "file", "usage", "reasoning", "model", "plugins"))
    }

    @Test
    fun `回归：底部面板编辑与全部编辑先收起 sheet 再回填（REVIEW P1）`() {
        // 用户交互缺口（REVIEW-impl P1）：ModalBottomSheet 底部弹出带 scrim 盖住输入栏，
        // 点「编辑」/「撤回并编辑（全部）」后文本回填到输入框却看不见 ⇒ 两个把文本搬去输入框的
        // 回调必须先 queueSheetOpen = false 再调原回调；「撤回」/↑↓/切 kind 保持 sheet 开着。
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        val sheet = ui.substring(ui.indexOf("if (queueSheetOpen) {"), ui.indexOf("pendingViewer?.let"))
        // 正控：闭包先收起 sheet，再回填。
        assertTrue(
            "「编辑」须先收起 sheet 再调 onQueueEdit（否则回填文本被 sheet+scrim 挡住）",
            sheet.contains("onQueueEdit = { kind, index, text -> queueSheetOpen = false; onQueueEdit(kind, index, text) }"),
        )
        assertTrue(
            "「撤回并编辑（全部）」须先收起 sheet 再调 onQueueEditAll",
            sheet.contains("onQueueEditAll = { queueSheetOpen = false; onQueueEditAll() }"),
        )
        // 反控：不得回退成直接透传（旧坏形状）。
        assertFalse("不得回退成直接透传 onQueueEdit", sheet.contains("onQueueEdit = onQueueEdit,"))
        assertFalse("不得回退成直接透传 onQueueEditAll", sheet.contains("onQueueEditAll = onQueueEditAll,"))
        // 「撤回」保持 sheet 开着（不包收起）。
        assertTrue("「撤回」保持 sheet 开着（直接透传 onQueueRemove）", sheet.contains("onQueueRemove = onQueueRemove,"))
    }

    @Test
    fun `回归：排队行正文独占一行不与动作按钮挤同一 Row（2026-12-21 真机空白）`() {
        // 根因（Ui.kt#ComposerQueueRow 旧版）：正文与 5 个固定宽控件（切 kind / ↑ / ↓ / 编辑 / 撤回）
        // 塞进同一个 Row；360dp 手机上按钮吃满行宽 ⇒ 正文 weight(1f) 被压成 0 宽画成空白，
        // 末位「撤回」溢出屏外。判据：函数体外层是 Column；正文在第一个 Row 且其之前不得出现
        // TextButton/IconButton；动作（切 kind/编辑/撤回）在其后的 Row。
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        val start = ui.indexOf("private fun ComposerQueueRow(")
        assertTrue("找得到 ComposerQueueRow 函数", start >= 0)
        val end = ui.indexOf("/**\n * queue-reorder-r1：首次改序/切 kind 的丢失面确认对话框", start)
        assertTrue("找得到 ComposerQueueRow 结尾", end > start)
        val body = ui.substring(start, end)
        assertTrue("外层改为 Column（正文行 + 动作行）", body.contains("Column(Modifier.fillMaxWidth())"))
        val textAt = body.indexOf("queueDisplayText(msg.text)")
        assertTrue("正文仍由 queueDisplayText(msg.text) 渲染", textAt >= 0)
        val beforeText = body.substring(0, textAt)
        assertFalse("正文之前不得出现 TextButton（动作按钮不得与正文同一 Row）", beforeText.contains("TextButton("))
        assertFalse("正文之前不得出现 IconButton（↑↓ 不得与正文同一 Row）", beforeText.contains("IconButton("))
        val afterText = body.substring(textAt)
        assertTrue("动作行仍保留切 kind chip", afterText.contains("queueKindToggleLabel(msg)"))
        assertTrue("动作行仍保留编辑", afterText.contains("t(\"ui.edit\")"))
        assertTrue("动作行仍保留撤回", afterText.contains("t(\"ui.recall\")"))
        assertTrue("动作行有 Spacer(Modifier.weight(1f)) 推到右侧", afterText.contains("Spacer(Modifier.weight(1f))"))
        assertTrue("正文仍占满行剩余宽度（weight(1f)）", body.contains("modifier = Modifier.weight(1f),"))
        assertTrue("正文仍最多 3 行省略", body.contains("maxLines = 3,"))
        // 阴控：旧坏形状（同一个 Row 里先 TextButton 再正文）必被上面的判据抓红。
        val badShape = "Row(Modifier.fillMaxWidth()) { TextButton(...) { }; Text(queueDisplayText(msg.text), modifier = Modifier.weight(1f)) }"
        val badBefore = badShape.substring(0, badShape.indexOf("queueDisplayText(msg.text)"))
        assertTrue("坏实现（旧单行形状）确实被正控抓到", badBefore.contains("TextButton("))
    }
}
