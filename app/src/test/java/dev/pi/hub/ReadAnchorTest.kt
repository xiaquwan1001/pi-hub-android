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
        // r5 起 Restore 只在「成因已知」帧发（A4）：视口内原地变高 = InlineHeight，且用户没在跟随。
        val action = anchorAction(
            held, firstKey = 41L, firstOffsetPx = 120, atBottom = false, scrolling = false,
            following = false, cause = AnchorCause.InlineHeight,
        )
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
        val action = anchorAction(
            held, 40L, 480, atBottom = false, scrolling = false,
            following = false, cause = AnchorCause.InlineHeight,
        )
        assertEquals(AnchorAction.Restore(held), action)
    }

    // ---------- r5 焦点守恒：Restore 只许在「已知成因 + 没在跟随」的帧发（PLAN §0.2 / AUDIT A4） ----------

    @Test
    fun `still following 时内容变高不是 Restore 的理由（贴底 !== 禁止长高）`() {
        // 用户垂直位置没动、只是流式正文/图片把某条撑高了：`following == true` 一律只重设锚点，
        // 不许自动改滚动（旧代码在这里 scrollToItem 把整屏挪一段，A4 违规）。
        val held = ReadAnchor(40L, 120)
        val action = anchorAction(
            held, 40L, 480, atBottom = false, scrolling = false,
            following = true, cause = AnchorCause.InlineHeight,
        )
        assertEquals(AnchorAction.Rebase(ReadAnchor(40L, 480)), action)
    }

    @Test
    fun `成因不明（Unknown）或有专属通道的帧都不许自动纠偏`() {
        val held = ReadAnchor(40L, 120)
        listOf(AnchorCause.Unknown, AnchorCause.Streaming, AnchorCause.Expand, AnchorCause.Prepend, AnchorCause.Jump)
            .forEach { cause ->
                assertEquals(
                    "cause=$cause 不该 Restore",
                    AnchorAction.Rebase(ReadAnchor(41L, 0)),
                    anchorAction(held, 41L, 0, atBottom = false, scrolling = false, following = false, cause = cause),
                )
            }
    }

    @Test
    fun `只有 InlineHeight 是可纠成因（受力表）`() {
        assertEquals(true, AnchorCause.InlineHeight.restorable)
        listOf(AnchorCause.Streaming, AnchorCause.Expand, AnchorCause.Prepend, AnchorCause.Jump, AnchorCause.Unknown)
            .forEach { assertEquals(false, it.restorable) }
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

    @Test
    fun `成因归类：专属通道优先于原地高度变化`() {
        // 展开补偿 > 条目数变化 > 流式中 > 锚点还在（原地变高）> 认不出来
        assertEquals(AnchorCause.Expand, anchorCauseOf(true, true, true, true))
        assertEquals(AnchorCause.Prepend, anchorCauseOf(false, true, true, true))
        assertEquals(AnchorCause.Streaming, anchorCauseOf(false, false, true, true))
        assertEquals(AnchorCause.InlineHeight, anchorCauseOf(false, false, false, true))
        assertEquals(AnchorCause.Unknown, anchorCauseOf(false, false, false, false))
    }
}
