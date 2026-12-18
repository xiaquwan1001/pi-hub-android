package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * client-intent-r1 I-5：`收起本轮` 的两条判据（`RunCollapse.kt` 纯函数）。
 * landing 只吃 index（reverseLayout：本轮底部/最新端 = 最小 index，顶部/最旧端 = 最大 index）。
 */
class RunCollapseTest {

    // ① 视口在本轮**底部**附近（离最新端近）⇒ 回底部端 = 最小 index。
    @Test
    fun `视口偏本轮底部时回到底部端`() {
        // 本轮 index [10..40]，视口 [12..16]：到底部端 2 条，到顶部端 24 条。
        assertEquals(10, collapseRunLanding(10, 40, 12, 5))
    }

    // ② 视口在本轮**顶部**附近（离最旧端近）⇒ 回顶部端 = 最大 index。
    @Test
    fun `视口偏本轮顶部时回到顶部端`() {
        // 视口 [35..39]：到底部端 25 条，到顶部端 1 条。
        assertEquals(40, collapseRunLanding(10, 40, 35, 5))
    }

    // ③ 两侧等距 ⇒ 取底部端（本轮最新内容更可能是用户要看的）。
    @Test
    fun `两侧等距时取底部端`() {
        // 视口 [13..17]：到底部端 3 条，到顶部端 3 条。
        assertEquals(10, collapseRunLanding(10, 20, 13, 5))
    }

    // ④ 整轮被视口包含 ⇒ 贴住本轮最后一条（底部端），不跳动。
    @Test
    fun `整轮可见时取底部端`() {
        // 本轮 [10..12] 只有 3 条，视口 [5..24] 全装着它。
        assertEquals(10, collapseRunLanding(10, 12, 5, 20))
    }

    // ⑤ 没有可回锚的轮（空/坏区间）⇒ null，调用方 no-op。
    @Test
    fun `没有可回锚的轮时返回 null`() {
        assertNull(collapseRunLanding(-1, 5, 0, 10))
        assertNull(collapseRunLanding(8, 3, 0, 10))
    }

    // ⑥ 本轮整个在视口**上方**（更旧的区域）：取本轮离视口最近的那一端 = 底部端。
    @Test
    fun `本轮整体在视口上方时取最近的一端`() {
        // 本轮 [10..13]，视口 [20..24]（更旧）：离视口最近的是本轮顶部端 13（7 条 vs 底部端 10 条）。
        assertEquals(13, collapseRunLanding(10, 13, 20, 5))
    }

    // ⑦ 可用性（用户 2026-12-18）：本轮有展开态过程组 **且** 视野在该展开过程中部才显示。
    @Test
    fun `本轮有展开态过程组且视野在过程中部时显示收起本轮`() {
        assertTrue(collapseRunVisibility(turnHasExpandedGroup = true, viewportInProcessMiddle = true))
    }

    @Test
    fun `本轮没有展开态过程组时隐藏收起本轮`() {
        assertFalse(collapseRunVisibility(turnHasExpandedGroup = false, viewportInProcessMiddle = true))
        assertFalse(collapseRunVisibility(turnHasExpandedGroup = false, viewportInProcessMiddle = false))
    }

    // ⑧ 阴性控制：组头/组尾可见（不在中部）⇒ pill 必须收起，否则又常驻占视野。
    @Test
    fun `阴性控制_视野不在过程中部时也弹必红`() {
        assertFalse("组头/组尾可见时不该弹 pill", collapseRunVisibility(turnHasExpandedGroup = true, viewportInProcessMiddle = false))
    }
}
