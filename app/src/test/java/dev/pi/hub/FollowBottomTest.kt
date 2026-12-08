package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r10 F8：跟随滚动阈值 32px —— 只有贴底才允许新 token 把列表拽下去。 */
class FollowBottomTest {

    @Test
    fun `阈值是 32px`() {
        assertEquals(32, FOLLOW_BOTTOM_SLOP_PX)
    }

    @Test
    fun `第 0 项且偏移 0 是贴底`() {
        assertTrue(shouldFollowBottom(0, 0))
    }

    @Test
    fun `第 0 项偏移 31 仍在阈值内`() {
        assertTrue(shouldFollowBottom(0, 31))
    }

    @Test
    fun `第 0 项偏移 32 已不算贴底（旧 64px 阈值会误判）`() {
        assertFalse(shouldFollowBottom(0, 32))
    }

    @Test
    fun `第 0 项偏移 33 不跟随`() {
        assertFalse(shouldFollowBottom(0, 33))
    }

    @Test
    fun `不在第 0 项（用户上滑看历史时一律不跟随，偏移 0 也不算`() {
        assertFalse(shouldFollowBottom(1, 0))
        assertFalse(shouldFollowBottom(3, 12))
    }

    @Test
    fun `32px 容差内起手也不算跟随：闩锁否决（chat-scroll-r1 S5）`() {
        assertTrue(shouldFollowBottom(0, 16))
        assertFalse(shouldAutoSnap(following = false, atBottom = shouldFollowBottom(0, 16), explicit = false))
    }
}
