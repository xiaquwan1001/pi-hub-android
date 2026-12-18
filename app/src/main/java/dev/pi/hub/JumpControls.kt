package dev.pi.hub

/**
 * 「↑ 最早 / ↓ 最新」跳转控件的显示判据（client-intent-r1 I-1 / I-2，android-jump-refresh-r1）。
 *
 * 判据收在纯函数里，`MessageList` 只接结果，单测 `JumpControlsTest` 逐行钉住真值表（含阴性控制）。
 *
 * 用户 2026-12-18 口径：三颗悬浮 pill 一直盖在正文上太占视野 ⇒ 跳转 pill 改成**跟滚动方向走**：
 * - 用户往上滚（看更早内容，[JumpDirection.TowardOlder]）⇒ 只弹「↑ 最早」；
 * - 用户往下滚（回更晚/更新内容，[JumpDirection.TowardNewer]）⇒ 只弹「↓ 最新」；
 * - 其余情况（没滚过 / 贴底 / 仍在跟随 / 点击跳转后重置）两键都收起。
 * 之所以不是「只在滚动进行中显示」：抬手停在历史里时用户还需要能点到胶囊（否则永远点不到）；
 * 方向态在抬手后保持，直到用户滚向另一方向 / 贴底 / 跳转。
 */
internal data class JumpControlsVisibility(val showOldest: Boolean, val showLatest: Boolean)

/** 最近一次**真实**滚动帧的方向（`None` = 还没滚过 / 已被重置）。 */
internal enum class JumpDirection { None, TowardOlder, TowardNewer }

/**
 * 冻结真值表：
 * - `showOldest = !following && !atBottom && direction == TowardOlder`；
 * - `showLatest = !following && !atBottom && direction == TowardNewer`；
 * 即：离开贴底后只显示**当前滚动方向**那一边的胶囊，方向不匹配/未滚动/贴底/跟随中一律收起。
 */
internal fun jumpControlsVisibility(
    following: Boolean,
    atBottom: Boolean,
    direction: JumpDirection,
): JumpControlsVisibility {
    val away = !following && !atBottom
    return JumpControlsVisibility(
        showOldest = away && direction == JumpDirection.TowardOlder,
        showLatest = away && direction == JumpDirection.TowardNewer,
    )
}
