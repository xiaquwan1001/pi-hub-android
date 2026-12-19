package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r13 C-1/C-2：＋ 面板八项顺序（含 subagent-panel-entry-r1 新增的「子代理」）+ 模式键气泡文案 + 气泡时长。
 *
 * 口径来自用户 2026-12-11 17:25 真机反馈：低频功能（附件图片/文件、推理强度、模型、插件）收进「＋」面板，
 * 模式键只留 icon、单击后用几秒气泡解释；上下文 chip 不迁移（已由回合结束统计代替）。
 */
class ComposerPanelTest {

    @Test
    fun `面板八项且顺序固定`() {
        // ui-r17 T2：用户要求「功能按钮里面添加一个查看计费和上下文的」⇒ 面板多一项「用量」，
        // 复用回合末的 UsageDialog，只加入口；偏高频排在附件之后。
        // ui-r17 T4：再添「排队」（查看/撤回/编辑排队中消息），与「用量」同批入表。
        // subagent-panel-entry-r1：子代理是插件能力 ⇒ 紧挨「插件」排在末尾两项（用户 2026-12-13 17:58
        // 截图：详情顶栏的徽标把标题/AI 工作状态挤掉了，入口搬进这里）。
        // i18n-r1：面板项是稳定 id（when 分支/顺序用），显示文案在 Strings 表（zh-CN 逐字见下断言）。
        assertEquals(
            listOf("image", "file", "usage", "queue", "reasoning", "model", "subagent", "plugins"),
            composerPanelItems(),
        )
        assertEquals(8, composerPanelItems().size)
        assertEquals(
            listOf("图片", "文件", "用量", "排队", "推理强度", "模型", "子代理", "插件"),
            composerPanelItems().map { ZH_CN.getValue(composerPanelLabelKey(it)) },
        )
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
    fun `开 → 收起 → 再开：收起后点 ＋ 与徽标能重新展开`() {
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
    fun `两入口（＋ 键与排队徽标）同结果：同一状态机、同一只开语义`() {
        // UI 侧两处入口都接 clickable(enabled = !panelExpanded) { panelExpanded = true }，
        // 这里把「入口」当作同一个 onAnchorTap 的两个调用点跑同一张表。
        for (entry in listOf("＋ 键", "排队徽标")) {
            val t = ComposerPanelToggle()
            t.onAnchorTap(anchorEnabledAtDown = true)
            assertTrue("$entry 在收起态应能展开", t.expanded)
            t.onDismiss()
            t.onAnchorTap(anchorEnabledAtDown = false)
            assertFalse("$entry 展开态点那一下（×/chip）只能是收起", t.expanded)
        }
    }

    @Test
    fun `源码锚点：InputBar 两处入口都是只开语义，无 toggle、Popup 仍 focusable=false`() {
        val ui = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
        val inputBar = ui.substring(ui.indexOf("private fun InputBar("), ui.indexOf("internal fun generatingLabel("))
        assertFalse(
            "InputBar 不得再出现 panelExpanded = !panelExpanded（toggle 会导致点 × 收回后又被翻回展开）",
            inputBar.contains("panelExpanded = !panelExpanded"),
        )
        val openOnly = "clickable(enabled = !panelExpanded) { panelExpanded = true }"
        assertEquals(
            "＋ 键与排队徽标两处入口都要走只开语义",
            2,
            Regex(Regex.escape(openOnly)).findAll(inputBar).count(),
        )
        assertTrue("Popup outside-dismiss 仍要收起", inputBar.contains("onDismissRequest = { panelExpanded = false }"))
        assertTrue("PopupProperties(focusable = false) 不改（键盘焦点口径）", inputBar.contains("PopupProperties(focusable = false)"))
        assertTrue("初始态取自状态机 panelAfterDismiss()", inputBar.contains("mutableStateOf(panelAfterDismiss())"))
    }
}
