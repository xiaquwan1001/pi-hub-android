package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r12 U-1：输入栏动作键改「右侧竖排一列」（附件 / 发送方式 / 停止 / 发送）。
 *
 * 用户 2026-12-11 截图：四个动作键横着排，把打字区压成一条瘦长竖缝。修法是把它们竖排到右缘，
 * 输入框拿回整条横向空间。顺序本身是设计契约，抽成纯函数 [inputActionOrder] 由本测试钉住：
 * 谁把「发送」挪到中间、谁把「停止」改成常驻，都会在这里红。
 */
class InputActionOrderTest {

    @Test
    fun `空闲时竖排三格：附件在最上，发送在最下`() {
        assertEquals(
            listOf(INPUT_ACTION_ATTACH, INPUT_ACTION_SEND_MODE, INPUT_ACTION_SEND),
            inputActionOrder(streaming = false),
        )
    }

    @Test
    fun `执行中多一格停止，发送仍然最下`() {
        val order = inputActionOrder(streaming = true)
        assertEquals(
            listOf(INPUT_ACTION_ATTACH, INPUT_ACTION_SEND_MODE, INPUT_ACTION_STOP, INPUT_ACTION_SEND),
            order,
        )
        // r10 F9：停止不是发送的替代品——两格同时在场，执行中仍能直接发送。
        assertTrue(order.contains(INPUT_ACTION_STOP))
        assertTrue(order.contains(INPUT_ACTION_SEND))
        assertEquals(INPUT_ACTION_SEND, order.last())
    }

    @Test
    fun `四格不重不漏，附件永远第一`() {
        val order = inputActionOrder(streaming = true)
        assertEquals(order.size, order.toSet().size)
        assertEquals(setOf(INPUT_ACTION_ATTACH, INPUT_ACTION_SEND_MODE, INPUT_ACTION_STOP, INPUT_ACTION_SEND), order.toSet())
        assertEquals(INPUT_ACTION_ATTACH, order.first())
        // 空闲态不该残留「停止」（否则会出现按了没反应的死键）。
        assertFalse(inputActionOrder(streaming = false).contains(INPUT_ACTION_STOP))
    }

    @Test
    fun `发送方式文案两态可读`() {
        assertEquals("运行中发送方式：插队", sendModeDesc(steer = true))
        assertEquals("运行中发送方式：排队", sendModeDesc(steer = false))
    }
}
