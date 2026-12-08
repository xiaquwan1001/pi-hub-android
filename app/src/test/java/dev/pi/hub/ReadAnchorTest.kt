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
        val held = ReadAnchor(40L, 120)
        val action = anchorAction(held, firstKey = 41L, firstOffsetPx = 120, atBottom = false, scrolling = false)
        assertEquals(AnchorAction.Restore(held), action)
    }

    @Test
    fun `同一条消息位置没变⇒什么都不用做`() {
        val held = ReadAnchor(40L, 120)
        val action = anchorAction(held, 40L, 120, atBottom = false, scrolling = false)
        assertEquals(AnchorAction.Rebase(held), action)
    }

    @Test
    fun `同一条消息偏移漂了（下方过程段长高）⇒ 也要纠回原偏移`() {
        val held = ReadAnchor(40L, 120)
        val action = anchorAction(held, 40L, 480, atBottom = false, scrolling = false)
        assertEquals(AnchorAction.Restore(held), action)
    }

    @Test
    fun `用户自己在滚⇒跟随用户落点，不纠偏`() {
        val held = ReadAnchor(40L, 120)
        val action = anchorAction(held, 30L, 44, atBottom = false, scrolling = true)
        assertEquals(AnchorAction.Rebase(ReadAnchor(30L, 44)), action)
    }

    @Test
    fun `贴底⇒清锚点（新 token 由跟随逻辑拽到底，不冻结阅读位置）`() {
        val action = anchorAction(ReadAnchor(40L, 120), 3L, 0, atBottom = true, scrolling = false)
        assertEquals(AnchorAction.Rebase(null), action)
    }

    @Test
    fun `首次没有锚点⇒记住当前第一条（不凭空滚）`() {
        val action = anchorAction(null, 40L, 120, atBottom = false, scrolling = false)
        assertEquals(AnchorAction.Rebase(ReadAnchor(40L, 120)), action)
    }

    @Test
    fun `列表空（过程组还没落地）⇒清锚点`() {
        assertNull((anchorAction(ReadAnchor(40L, 120), null, 0, false, false) as AnchorAction.Rebase).anchor)
    }

    @Test
    fun `切换会话必须丢弃旧锚点（mobile-r14 #1）`() {
        // 上一个会话停在 msg 40 的 120px 处，新会话第一条可见项是 3：不能把它当作「内容把焦点推走了」，
        // 否则进会话的第一帧就被 Restore 拉回旧会话的位置。
        val held = ReadAnchor(40L, 120)
        val action = anchorAction(
            held,
            firstKey = 3L,
            firstOffsetPx = 0,
            atBottom = false,
            scrolling = false,
            sessionChanged = true,
        )
        assertEquals(AnchorAction.Rebase(null), action)
    }

    @Test
    fun `会话切换的同一帧即使贴底也先清锚点`() {
        val action = anchorAction(
            ReadAnchor(40L, 120),
            firstKey = 3L,
            firstOffsetPx = 0,
            atBottom = true,
            scrolling = false,
            sessionChanged = true,
        )
        assertNull((action as AnchorAction.Rebase).anchor)
    }

    @Test
    fun `停在历史里被插入内容也不算『新内容』（Resume 判据只认条数变化）`() {
        assertFalse(shouldSnapOnResume(null, 12))
        assertFalse(shouldSnapOnResume(12, 12))
        assertTrue(shouldSnapOnResume(12, 14))
        assertTrue(shouldSnapOnResume(14, 12))
    }
}
