package dev.pi.hub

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
}
