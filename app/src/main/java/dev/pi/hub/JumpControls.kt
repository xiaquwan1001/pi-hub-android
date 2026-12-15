package dev.pi.hub

/**
 * 「↑ 最早 / ↓ 最新」跳转控件的显示判据（client-intent-r1 I-1 / I-2，android-jump-refresh-r1）。
 *
 * 为什么不是只看 `historyTruncated`：用户上翻历史后已经离开跟随闸（`following == false`）时，
 * 即使没有更早可加载，也要给「↓ 最新」把他送回底部；反过来，贴底且没有更早可加载时两键都该隐藏，
 * 不能长期盖在正文上（R3′ 非激活不可见）。判据收在纯函数里，`MessageList` 只接结果，
 * 单测 `JumpControlsTest` 逐行钉住真值表（含阴性控制）。
 */
internal data class JumpControlsVisibility(val showOldest: Boolean, val showLatest: Boolean)

/**
 * 冻结真值表（PLAN §2.1）：
 * - `showLatest = !following && !atBottom`（贴底时不弹「↓ 最新」，跟随时也不弹）；
 * - `showOldest = hasOlder || showLatest`（用户离开贴底就一定给一个回最新入口；还有更早时给「↑ 最早」）。
 */
internal fun jumpControlsVisibility(
    hasOlder: Boolean,
    following: Boolean,
    atBottom: Boolean,
): JumpControlsVisibility {
    val showLatest = !following && !atBottom
    val showOldest = hasOlder || showLatest
    return JumpControlsVisibility(showOldest = showOldest, showLatest = showLatest)
}
