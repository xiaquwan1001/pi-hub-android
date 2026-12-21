package dev.pi.hub

/**
 * 触控下限常量（dual-client-align-r2 B-34 / R2-44；U7=A：web CSS ≥40px，android QuickKey ≥40dp，不登记指针豁免）。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `TouchTargetsTest`；与网页
 * `pi-hub-web/model-view.js#touchTargetMin` 同值（跨端夹具 `touch-target-*`）。
 * 渲染层的图标键 / 操作行（QuickKey、每轮操作行）用 `Modifier.size(TOUCH_TARGET_MIN_DP.dp)` 或更大。
 */

/** 触控目标最小边长（dp）：android 的下限；`check-ui.sh` 与真机 bounds 按它核。 */
internal const val TOUCH_TARGET_MIN_DP = 40

/** 同一口径的像素值（px）：双端同常量（夹具输出 `{minPx, minDp}`）。 */
internal const val TOUCH_TARGET_MIN_PX = 40

/** 触控下限（跨端夹具口径的返回形状）。 */
internal data class TouchTargetMin(val minPx: Int, val minDp: Int)

/**
 * 已知触控面的下限：`quickkey`（输入栏图标键）/ `turn-actions`（每轮操作行）与其它面一律给同一对 40 常量
 * （下限是全局口径，不按面开例外）。
 */
internal fun touchTargetMin(surface: String? = null): TouchTargetMin =
    TouchTargetMin(minPx = TOUCH_TARGET_MIN_PX, minDp = TOUCH_TARGET_MIN_DP)
