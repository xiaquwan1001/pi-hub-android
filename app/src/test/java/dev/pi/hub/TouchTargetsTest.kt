package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-34（U7=A）：触控下限常量（android ≥40dp，web ≥40px，同 40 常量口径）。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/touch-target.json`
 * （`touch-target-quickkey` / `touch-target-turn-actions`）；
 * 坏样本（接线侧，an2 的 `check-ui.sh`）：`pending/bad-samples.json#bad-touch-target-34dp-pass`。
 */
class TouchTargetsTest {

    @Test
    fun `touch-target-quickkey：QuickKey 下限 40`() {
        assertEquals(TouchTargetMin(minPx = 40, minDp = 40), touchTargetMin("quickkey"))
    }

    @Test
    fun `touch-target-turn-actions：每轮操作行下限同值 40`() {
        assertEquals(TouchTargetMin(minPx = 40, minDp = 40), touchTargetMin("turn-actions"))
    }

    @Test
    fun `双端同常量口径（40dp 与 40px）`() {
        assertEquals(40, TOUCH_TARGET_MIN_DP)
        assertEquals(40, TOUCH_TARGET_MIN_PX)
        assertEquals(TOUCH_TARGET_MIN_DP, TOUCH_TARGET_MIN_PX)
    }

    @Test
    fun `未知面也给同一对 40 常量（不开例外）`() {
        assertEquals(TouchTargetMin(40, 40), touchTargetMin("whatever"))
        assertEquals(TouchTargetMin(40, 40), touchTargetMin(null))
    }

    @Test
    fun `坏样本 bad-touch-target-34dp-pass：下限不得回到 34`() {
        assertTrue("下限必须 >= 40", TOUCH_TARGET_MIN_DP >= 40)
        assertTrue("下限必须 >= 40px", TOUCH_TARGET_MIN_PX >= 40)
        assertEquals(false, TOUCH_TARGET_MIN_DP == 34)
    }
}
