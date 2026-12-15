package dev.pi.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * android-jump-refresh-r1 F3：`JumpControls.kt` 的冻结真值表（PLAN §2.1）逐行断言。
 *
 * 8 行真值表（hasOlder / following / atBottom → showOldest / showLatest）全部覆盖；
 * 末尾两条是**显式阴性控制**用例：把「贴底也弹 ↓最新」或「无更早且贴底也弹 ↑最早」写进判据时必红。
 */
class JumpControlsTest {

    // 行 1：false / true / true → false / false
    @Test
    fun `无更早且跟随且贴底时两键都隐藏`() {
        val v = jumpControlsVisibility(hasOlder = false, following = true, atBottom = true)
        assertFalse(v.showOldest)
        assertFalse(v.showLatest)
    }

    // 行 2：false / false / true → false / false
    @Test
    fun `无更早且离开跟随但贴底时仍隐藏两键`() {
        val v = jumpControlsVisibility(hasOlder = false, following = false, atBottom = true)
        assertFalse(v.showOldest)
        assertFalse(v.showLatest)
    }

    // 行 3：false / false / false → true / true
    @Test
    fun `无更早且离开跟随且未贴底时两键都显示`() {
        val v = jumpControlsVisibility(hasOlder = false, following = false, atBottom = false)
        assertTrue(v.showOldest)
        assertTrue(v.showLatest)
    }

    // 行 4：false / true / false → false / false
    @Test
    fun `无更早且仍在跟随但未贴底时两键都隐藏`() {
        val v = jumpControlsVisibility(hasOlder = false, following = true, atBottom = false)
        assertFalse(v.showOldest)
        assertFalse(v.showLatest)
    }

    // 行 5：true / true / true → true / false
    @Test
    fun `有更早且跟随且贴底时只显示最早`() {
        val v = jumpControlsVisibility(hasOlder = true, following = true, atBottom = true)
        assertTrue(v.showOldest)
        assertFalse(v.showLatest)
    }

    // 行 6：true / false / false → true / true
    @Test
    fun `有更早且离开跟随且未贴底时两键都显示`() {
        val v = jumpControlsVisibility(hasOlder = true, following = false, atBottom = false)
        assertTrue(v.showOldest)
        assertTrue(v.showLatest)
    }

    // 行 7：true / true / false → true / false
    @Test
    fun `有更早且跟随但未贴底时只显示最早`() {
        val v = jumpControlsVisibility(hasOlder = true, following = true, atBottom = false)
        assertTrue(v.showOldest)
        assertFalse(v.showLatest)
    }

    // 行 8：true / false / true → true / false
    @Test
    fun `有更早且离开跟随但贴底时只显示最早`() {
        val v = jumpControlsVisibility(hasOlder = true, following = false, atBottom = true)
        assertTrue(v.showOldest)
        assertFalse(v.showLatest)
    }

    // 阴性控制 1：贴底时不论 following 都不得弹「↓ 最新」；把 showLatest 改成只看 !following 会必红。
    @Test
    fun `阴性控制_贴底时也弹↓最新必红`() {
        assertFalse(jumpControlsVisibility(hasOlder = true, following = false, atBottom = true).showLatest)
        assertFalse(jumpControlsVisibility(hasOlder = false, following = false, atBottom = true).showLatest)
    }

    // 阴性控制 2：无更早且贴底时不得弹「↑ 最早」；把 showOldest 改成恒 true 会必红。
    @Test
    fun `阴性控制_无更早且贴底时也弹↑最早必红`() {
        assertFalse(jumpControlsVisibility(hasOlder = false, following = true, atBottom = true).showOldest)
        assertFalse(jumpControlsVisibility(hasOlder = false, following = false, atBottom = true).showOldest)
    }
}
