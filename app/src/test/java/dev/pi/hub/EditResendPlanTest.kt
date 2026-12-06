package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r11 F1：长按「编辑并发送」的决策（fork / 只能提示 / 生成中禁用）—— 纯函数，不碰网络与 UI。 */
class EditResendPlanTest {

    @Test
    fun `user 且带 entryId 要 fork`() {
        val plan = editResendPlan("user", "e-1", streaming = false, forked = false)
        assertEquals(EditResendMode.FORK, plan.mode)
        assertTrue(plan.needFork)
        assertNull(plan.hint)
    }

    @Test
    fun `已经 fork 过就不再 fork（直接发送）`() {
        val plan = editResendPlan("user", "e-1", streaming = false, forked = true)
        assertEquals(EditResendMode.FORK, plan.mode)
        assertFalse(plan.needFork)
    }

    @Test
    fun `老会话没有 entryId 只能给提示`() {
        val plan = editResendPlan("user", null, streaming = false, forked = false)
        assertEquals(EditResendMode.NOT_SUPPORTED, plan.mode)
        assertEquals(EDIT_RESEND_NO_ENTRY_HINT, plan.hint)
        assertTrue(plan.hint!!.contains("老会话没有 entryId"))
    }

    @Test
    fun `空串 entryId 按没有处理`() {
        assertEquals(EditResendMode.NOT_SUPPORTED, editResendPlan("user", "  ", streaming = false, forked = false).mode)
    }

    @Test
    fun `assistant 消息不能原地编辑`() {
        val plan = editResendPlan("assistant", "e-2", streaming = false, forked = false)
        assertEquals(EditResendMode.NOT_SUPPORTED, plan.mode)
        assertEquals(EDIT_RESEND_NO_ENTRY_HINT, plan.hint)
    }

    @Test
    fun `生成中一律禁用（即使有 entryId）`() {
        val plan = editResendPlan("user", "e-1", streaming = true, forked = false)
        assertEquals(EditResendMode.DISABLED, plan.mode)
        assertFalse(plan.needFork)
        assertEquals(EDIT_RESEND_STREAMING_HINT, plan.hint)
    }

    @Test
    fun `生成中优先于无 entryId 判定（先提示「生成中」）`() {
        assertEquals(
            EditResendMode.DISABLED,
            editResendPlan("user", null, streaming = true, forked = false).mode,
        )
    }
}
