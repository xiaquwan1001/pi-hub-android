package dev.pi.hub

/**
 * 活跃会话计数视图（dual-client-align-r2 B-14 / R2-04；U8=A：android 抽屉补 N/M 入口，web 保持 `#live-slot`）。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `LiveSlotTest`；渲染层（抽屉工具栏）只调用，
 * 与网页 `pi-hub-web/model-live.js#liveSlotView` 同值（跨端夹具 `live-slot-*`）。
 */

/**
 * 计数视图：[text] = `"<count>/<cap>"`，[full] = 已用满（`cap>0 && count>=cap`），
 * [over] = 超出（`cap>0 && count>cap`）。
 */
internal data class LiveSlotView(val text: String, val full: Boolean, val over: Boolean)

/**
 * 活跃会话计数判定。
 *
 * - `cap = 0`（不限）不除零、不产生 NaN，也不判满/超（软上限关闭时 N/M 只是展示）；
 * - 负值/坏值按 0（不编造负数计数）。
 */
internal fun liveSlotView(count: Int, cap: Int): LiveSlotView {
    val n = count.coerceAtLeast(0)
    val c = cap.coerceAtLeast(0)
    return LiveSlotView(
        text = "$n/$c",
        full = c > 0 && n >= c,
        over = c > 0 && n > c,
    )
}
