package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-14（U8=A）：活跃会话计数视图（android 抽屉 N/M 入口的纯函数）。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/live-slot.json`
 * （`live-slot-empty` / `live-slot-half` / `live-slot-full` / `live-slot-over`）；
 * 坏样本：`pending/bad-samples.json#bad-live-slot-full-false`。
 */
class LiveSlotTest {

    @Test
    fun `live-slot-empty：0-3 不满不超`() {
        assertEquals(LiveSlotView("0/3", full = false, over = false), liveSlotView(0, 3))
    }

    @Test
    fun `live-slot-half：1-3 不满不超`() {
        assertEquals(LiveSlotView("1/3", full = false, over = false), liveSlotView(1, 3))
    }

    @Test
    fun `live-slot-full：3-3 已满未超`() {
        assertEquals(LiveSlotView("3/3", full = true, over = false), liveSlotView(3, 3))
    }

    @Test
    fun `live-slot-over：4-3 已满且超出`() {
        assertEquals(LiveSlotView("4/3", full = true, over = true), liveSlotView(4, 3))
    }

    @Test
    fun `坏样本 bad-live-slot-full-false：满员必须 full，未满必须不 full`() {
        assertTrue("3/3 必须 full", liveSlotView(3, 3).full)
        assertFalse("2/3 不得 full", liveSlotView(2, 3).full)
    }

    @Test
    fun `坏样本：cap=0 不除零也不判满（无 NaN）`() {
        val view = liveSlotView(2, 0)
        assertEquals("2/0", view.text)
        assertFalse("cap=0 是「不限」，不判满", view.full)
        assertFalse("cap=0 是「不限」，不判超", view.over)
        assertFalse(view.text.contains("NaN"))
        assertTrue(liveSlotView(0, 0).text == "0/0")
    }

    @Test
    fun `负值不编造负数计数`() {
        assertEquals("0/0", liveSlotView(-1, -3).text)
    }
}
