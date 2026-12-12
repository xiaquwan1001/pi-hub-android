package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r13 C-1/C-2：＋ 面板五项顺序 + 模式键气泡文案 + 气泡时长。
 *
 * 口径来自用户 2026-12-11 17:25 真机反馈：低频功能（附件图片/文件、推理强度、模型、插件）收进「＋」面板，
 * 模式键只留 icon、单击后用几秒气泡解释；上下文 chip 不迁移（已由回合结束统计代替）。
 */
class ComposerPanelTest {

    @Test
    fun `面板七项且顺序固定`() {
        // ui-r17 T2：用户要求「功能按钮里面添加一个查看计费和上下文的」⇒ 面板多一项「用量」，
        // 复用回合末的 UsageDialog，只加入口；偏高频排在附件之后。
        // ui-r17 T4：再添「排队」（查看/撤回/编辑排队中消息），与「用量」同批入表。
        assertEquals(listOf("图片", "文件", "用量", "排队", "推理强度", "模型", "插件"), composerPanelItems())
        assertEquals(7, composerPanelItems().size)
    }

    @Test
    fun `面板不重复、不含已删掉的上下文 chip`() {
        val items = composerPanelItems()
        assertEquals(items.size, items.toSet().size)
        assertTrue("上下文占用不迁移（用户明确已由回合结束统计代替）", items.none { it.contains("上下文") })
    }

    @Test
    fun `气泡文案两态`() {
        assertEquals("已切到「插队」：这句话马上加进这一轮", sendModeHint(steer = true))
        assertEquals("已切到「排队」：等这一轮说完再发", sendModeHint(steer = false))
    }

    @Test
    fun `气泡停留时间是几秒量级`() {
        assertTrue("气泡太短看不清", MODE_HINT_MS >= 2000L)
        assertTrue("气泡太久挡输入", MODE_HINT_MS <= 5000L)
    }
}
