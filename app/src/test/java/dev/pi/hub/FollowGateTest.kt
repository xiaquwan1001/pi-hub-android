package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * mobile-r15 §1.2 贴底所有权（R2-SCROLL.md 的 A1–A5 口径）：
 * 跟随闸门是唯一裁决者 —— `following == false` 时除了「用户自己发送」与「本会话首次落位」
 * 一次都不许贴底；32px 容差不得穿进贴底判据；列表卸载重挂、分页焦点残留都不得把用户拽走。
 */
class FollowGateTest {

    private fun pos(index: Int, offsetPx: Int = 0) = ScrollPos(index, offsetPx)
    private fun gateIn(id: String = "s1"): FollowGate = FollowGate().apply { onEnter(id) }

    @Test
    fun `A1 following=false 时所有自动信号一次都不许贴底`() {
        val gate = gateIn()
        // 用户进会话后立刻上翻到历史里
        gate.onUserScroll(pos(3, 120), movedTowardsNew = false)
        assertFalse(gate.following)
        var snaps = 0
        // 旧实现会重开闸/硬编码 atBottom 的四类信号（条数、streaming 收尾、草稿变长、更早一页）
        listOf("size+1", "size+1", "streaming→false", "draft 变长", "olderPagesLoaded+1").forEach { _ ->
            if (gate.shouldSnap(SnapReason.Follow)) snaps++
        }
        assertEquals(0, snaps)
    }

    @Test
    fun `A2 following=false 时只有显式发送能贴底`() {
        val gate = gateIn()
        gate.onUserScroll(pos(5, 60), movedTowardsNew = false)
        assertTrue(gate.shouldSnap(SnapReason.ExplicitSend))
        assertFalse(gate.shouldSnap(SnapReason.Follow))
        // FirstPlace 与 following 无关，但用户已经动过手 ⇒ 首次落位作废
        assertFalse(gate.shouldSnap(SnapReason.FirstPlace))
        assertEquals(1, listOf(SnapReason.ExplicitSend, SnapReason.Follow, SnapReason.FirstPlace)
            .count { gate.shouldSnap(it) })
    }

    @Test
    fun `A3 32px 内不算贴底（容差只留给底部按钮-进度条展示）`() {
        val gate = gateIn()
        gate.onUserScroll(pos(0, 20), movedTowardsNew = false)
        assertFalse(gate.atBottom)
        assertFalse(gate.following)
        // 真的精确贴底才算
        gate.onUserScroll(pos(0, 0), movedTowardsNew = true)
        assertTrue(gate.atBottom)
        assertTrue(gate.following)
    }

    @Test
    fun `A3b 只点一下（没真的滚动）不开闸`() {
        val gate = gateIn()
        gate.onUserScroll(pos(2, 40), movedTowardsNew = false)
        assertFalse(gate.following)
        gate.onUserScroll(pos(0, 0), movedTowardsNew = false)
        assertFalse(gate.following)
    }

    @Test
    fun `A4 MessageList 卸载重挂（同会话重入）不把 following 重置为 true`() {
        val gate = gateIn()
        gate.onUserScroll(pos(4, 80), movedTowardsNew = false)
        assertFalse(gate.following)
        // messages 短暂为空 → 列表卸载 → 内容回来 → 重挂（同一个 gate 实例、同一个会话）
        gate.onEnter("s1")
        gate.onEnter("s1")
        assertFalse(gate.following)
        assertFalse(gate.shouldSnap(SnapReason.Follow))
        // 换会话才重置（新会话默认跟随）
        gate.onEnter("s2")
        assertTrue(gate.following)
    }

    @Test
    fun `A5 分页焦点按会话 + 按「真的加了一页」判定，全量重拉后作废`() {
        val anchor = PagingAnchor(anchorKey = "k", index = 3, offsetPx = 40, size = 60, sessionId = "s1", pagesLoaded = 0)
        // 正常加了一页：可用
        assertTrue(pagingAnchorAppliesTo(anchor, "s1", olderPagesLoaded = 1))
        // reloadAllHistory 分支：olderPagesLoaded 不增 ⇒ 旧锚点必须丢（否则下一次分页跳位置）
        assertFalse(pagingAnchorAppliesTo(anchor, "s1", olderPagesLoaded = 0))
        // 换会话
        assertFalse(pagingAnchorAppliesTo(anchor, "s2", olderPagesLoaded = 1))
        assertFalse(pagingAnchorAppliesTo(null, "s1", olderPagesLoaded = 1))
    }

    @Test
    fun `FirstPlace 一次性：落位后不再重复`() {
        val gate = gateIn()
        assertTrue(gate.shouldSnap(SnapReason.FirstPlace))
        gate.onPlaced()
        assertFalse(gate.shouldSnap(SnapReason.FirstPlace))
        // 显式发送顺手重开闸
        gate.onUserScroll(pos(6, 300), movedTowardsNew = false)
        gate.onExplicitSend()
        assertTrue(gate.following)
        assertTrue(gate.shouldSnap(SnapReason.ExplicitSend))
        assertTrue(gate.shouldSnap(SnapReason.Follow))
    }

    @Test
    fun `换会话前没有任何会话时 onEnter(null) 不动状态`() {
        val gate = FollowGate()
        gate.onEnter(null)
        assertEquals(null, gate.enteredSessionId)
        assertTrue(gate.following)
    }
}
