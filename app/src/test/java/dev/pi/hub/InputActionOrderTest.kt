package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ui-r16 R5：底部输入栏只留一行——左=模式键，右=发送（执行中其上加停止）。
 * 「＋」（附件 / 推理强度 / 模型 / 插件，见 [composerPanelItems]）已从动作列提为输入框上沿的浮标。
 *
 * 顺序本身是设计契约，抽成纯函数 [inputActionOrder] 由本测试钉住：谁把「发送」挪到中间、
 * 谁把「停止」改成常驻、谁把「＋」塞回常驻列，都会在这里红。
 */
class InputActionOrderTest {

    @Test
    fun `空闲时只剩发送一格`() {
        assertEquals(
            listOf(INPUT_ACTION_SEND),
            inputActionOrder(streaming = false),
        )
    }

    @Test
    fun `执行中多一格停止，顺序是 停止 → 发送`() {
        val order = inputActionOrder(streaming = true)
        assertEquals(listOf(INPUT_ACTION_STOP, INPUT_ACTION_SEND), order)
        // r10 F9：停止不是发送的替代品——两格同时在场，执行中仍能直接发送。
        assertTrue(order.contains(INPUT_ACTION_STOP))
        assertTrue(order.contains(INPUT_ACTION_SEND))
    }

    @Test
    fun `发送永远最下、停止在它之上，且不重不漏`() {
        for (streaming in listOf(false, true)) {
            val order = inputActionOrder(streaming)
            assertEquals("流式=$streaming 时应无重复", order.size, order.toSet().size)
            assertEquals("流式=$streaming 时发送应在最下", INPUT_ACTION_SEND, order.last())
        }
        // 空闲态不该残留「停止」（否则会出现按了没反应的死键）。
        assertFalse(inputActionOrder(streaming = false).contains(INPUT_ACTION_STOP))
    }

    @Test
    fun `常驻列里没有 ＋（已提到输入框上沿做浮标）`() {
        assertEquals(setOf(INPUT_ACTION_STOP, INPUT_ACTION_SEND), inputActionOrder(streaming = true).toSet())
        // 反向：R5 之前的「＋ 在常驻列最上」必须消失，否则底部栏又多一格。
        assertFalse(inputActionOrder(streaming = false).contains("plus"))
        assertEquals("空闲时只有一格（发送）", 1, inputActionOrder(streaming = false).size)
    }

    @Test
    fun `发送方式文案两态可读`() {
        assertEquals("运行中发送方式：插队", sendModeDesc(steer = true))
        assertEquals("运行中发送方式：排队", sendModeDesc(steer = false))
    }
}
