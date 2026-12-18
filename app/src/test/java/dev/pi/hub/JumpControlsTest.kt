package dev.pi.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用户 2026-12-18 口径：跳转 pill 跟最近一次真实滚动方向走（修复「三颗悬浮按钮一直占视野」）。
 *
 * 真值表（following / atBottom / direction → showOldest / showLatest）逐行断言；
 * 末尾是**显式阴性控制**：把「不看方向，离开贴底就常显」写回判据时必红。
 */
class JumpControlsTest {

    @Test
    fun `贴底且跟随时两键都收起`() {
        for (d in JumpDirection.values()) {
            val v = jumpControlsVisibility(following = true, atBottom = true, direction = d)
            assertFalse(v.showOldest)
            assertFalse(v.showLatest)
        }
    }

    @Test
    fun `离开贴底但仍在跟随时两键都收起`() {
        for (d in JumpDirection.values()) {
            val v = jumpControlsVisibility(following = true, atBottom = false, direction = d)
            assertFalse(v.showOldest)
            assertFalse(v.showLatest)
        }
    }

    @Test
    fun `离开贴底且往上滚时只显示最早`() {
        val v = jumpControlsVisibility(following = false, atBottom = false, direction = JumpDirection.TowardOlder)
        assertTrue(v.showOldest)
        assertFalse(v.showLatest)
    }

    @Test
    fun `离开贴底且往下滚时只显示最新`() {
        val v = jumpControlsVisibility(following = false, atBottom = false, direction = JumpDirection.TowardNewer)
        assertFalse(v.showOldest)
        assertTrue(v.showLatest)
    }

    @Test
    fun `离开贴底但还没滚动过时两键都收起`() {
        val v = jumpControlsVisibility(following = false, atBottom = false, direction = JumpDirection.None)
        assertFalse(v.showOldest)
        assertFalse(v.showLatest)
    }

    @Test
    fun `阴性控制_不看方向离开贴底常住必红`() {
        // 旧判据（!following && !atBottom 就常显）在这里必红：方向为 None 时两键都必须收起。
        val none = jumpControlsVisibility(following = false, atBottom = false, direction = JumpDirection.None)
        assertFalse("未滚动过不得弹 ↑ 最早", none.showOldest)
        assertFalse("未滚动过不得弹 ↓ 最新", none.showLatest)
        // 反向也不可漏出：往上滚时不能同时弹 ↓ 最新，往下滚时不能弹 ↑ 最早。
        val up = jumpControlsVisibility(following = false, atBottom = false, direction = JumpDirection.TowardOlder)
        assertFalse("往上滚不得弹 ↓ 最新（否则同时占两处视野）", up.showLatest)
        val down = jumpControlsVisibility(following = false, atBottom = false, direction = JumpDirection.TowardNewer)
        assertFalse("往下滚不得弹 ↑ 最早", down.showOldest)
    }

    @Test
    fun `阴性控制_贴底时任何方向都不得弹任一键`() {
        for (d in JumpDirection.values()) {
            val v = jumpControlsVisibility(following = false, atBottom = true, direction = d)
            assertFalse(v.showOldest)
            assertFalse(v.showLatest)
        }
    }
}
