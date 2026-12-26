package dev.pi.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * chat-scroll-r1 S5：显式跟随闩锁 —— 用户上翻即关闭自动贴底，回到底部才重开；非滚动帧不改闩锁。
 * 纯函数，真机取证见 `docs/archive/chat-scroll-r1/DEVICE-VERIFY.md` S5。
 */
class FollowLatchTest {

    private fun pos(index: Int, offsetPx: Int = 0) = ScrollPos(index, offsetPx)

    @Test
    fun `上翻（index 0→1）关闭跟随闩锁`() {
        assertFalse(shouldKeepFollowing(pos(0), pos(1), scrolling = true, following = true))
    }

    @Test
    fun `同 index 偏移变大也算上翻（旧 32px 容差会漏判）`() {
        assertFalse(shouldKeepFollowing(pos(0, 0), pos(0, 20), scrolling = true, following = true))
        assertFalse(shouldKeepFollowing(pos(0, 31), pos(0, 64), scrolling = true, following = true))
    }

    @Test
    fun `回到底部（index 0 且 offset 0）重新打开闩锁`() {
        assertTrue(shouldKeepFollowing(pos(3, 120), pos(0), scrolling = true, following = false))
    }

    @Test
    fun `非滚动帧（布局漂移）不改变闩锁`() {
        assertTrue(shouldKeepFollowing(pos(0), pos(2, 40), scrolling = false, following = true))
        assertFalse(shouldKeepFollowing(pos(2, 40), pos(0), scrolling = false, following = false))
    }

    @Test
    fun `往新方向滚但没到底不重开闩锁（必须真回到底部）`() {
        assertFalse(shouldKeepFollowing(pos(3, 120), pos(1, 60), scrolling = true, following = false))
        // 还在底部容差内往新方向滚：闩锁保持原值，不会被误开/误关。
        assertTrue(shouldKeepFollowing(pos(0, 20), pos(0, 5), scrolling = true, following = true))
    }

    @Test
    fun `following=false 时 shouldAutoSnap 恒 false（哪怕 atBottom=true）`() {
        assertFalse(shouldAutoSnap(following = false, atBottom = true, explicit = false))
        assertFalse(shouldAutoSnap(following = false, atBottom = false, explicit = false))
    }

    @Test
    fun `following=true 且贴底才允许自动贴底`() {
        assertTrue(shouldAutoSnap(following = true, atBottom = true, explicit = false))
        assertFalse(shouldAutoSnap(following = true, atBottom = false, explicit = false))
    }

    @Test
    fun `显式发送覆盖为 true`() {
        assertTrue(shouldAutoSnap(following = false, atBottom = false, explicit = true))
    }
}
