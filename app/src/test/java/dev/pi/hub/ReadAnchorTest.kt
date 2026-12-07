package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * mobile-r12 F3/F4：阅读焦点锚定（没贴底时新内容不许拉动阅读位置）+ 回会话时的拍底判据。
 * 纯函数，真机取证见 `.pi/plans/mobile-r3/DEVICE-VERIFY.md` §8。
 */
class ReadAnchorTest {

    @Test
    fun `没贴底且下方插入新条目（key 变了）⇒ 把原来那条放回去`() {
        val held = ReadAnchor("msg-40", 120)
        val action = anchorAction(held, firstKey = "msg-41", firstOffsetPx = 120, atBottom = false, scrolling = false)
        assertEquals(AnchorAction.Restore(held), action)
    }

    @Test
    fun `同一条消息位置没变⇒什么都不用做`() {
        val held = ReadAnchor("msg-40", 120)
        val action = anchorAction(held, "msg-40", 120, atBottom = false, scrolling = false)
        assertEquals(AnchorAction.Rebase(held), action)
    }

    @Test
    fun `同一条消息偏移漂了（下方过程段长高）⇒ 也要纠回原偏移`() {
        val held = ReadAnchor("msg-40", 120)
        val action = anchorAction(held, "msg-40", 480, atBottom = false, scrolling = false)
        assertEquals(AnchorAction.Restore(held), action)
    }

    @Test
    fun `用户自己在滚⇒跟随用户落点，不纠偏`() {
        val held = ReadAnchor("msg-40", 120)
        val action = anchorAction(held, "msg-30", 44, atBottom = false, scrolling = true)
        assertEquals(AnchorAction.Rebase(ReadAnchor("msg-30", 44)), action)
    }

    @Test
    fun `贴底⇒清锚点（新 token 由跟随逻辑拽到底，不冻结阅读位置）`() {
        val action = anchorAction(ReadAnchor("msg-40", 120), "msg-3", 0, atBottom = true, scrolling = false)
        assertEquals(AnchorAction.Rebase(null), action)
    }

    @Test
    fun `首次没有锚点⇒记住当前第一条（不凭空滚）`() {
        val action = anchorAction(null, "msg-40", 120, atBottom = false, scrolling = false)
        assertEquals(AnchorAction.Rebase(ReadAnchor("msg-40", 120)), action)
    }

    @Test
    fun `列表空（过程组还没落地）⇒清锚点`() {
        assertNull((anchorAction(ReadAnchor("msg-40", 120), null, 0, false, false) as AnchorAction.Rebase).anchor)
    }

    @Test
    fun `停在历史里被插入内容也不算『新内容』（Resume 判据只认条数变化）`() {
        assertFalse(shouldSnapOnResume(null, 12))
        assertFalse(shouldSnapOnResume(12, 12))
        assertTrue(shouldSnapOnResume(12, 14))
        assertTrue(shouldSnapOnResume(14, 12))
    }
}
