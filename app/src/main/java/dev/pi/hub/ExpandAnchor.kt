package dev.pi.hub

import kotlin.math.abs
import kotlin.math.round

/** 补偿容差：组头 y 差在这个范围内就算「没动」（PLAN §1.1 的真机验收口径是 ≤2px）。 */
internal const val EXPAND_ANCHOR_TOLERANCE_PX = 1f

/**
 * 第二笔（也是最后一笔）定量补偿的收敛阈值：实测组头还差 2px 以上、且方向仍是「还没补到」
 * 才允许再补一笔；补到 2px 以内就收工（PLAN §1.1 的真机验收口径是 ≤2px）。
 */
internal const val EXPAND_ANCHOR_CONVERGE_PX = 2f

/** 等列表滚动停稳的上限（DEV2 D-1：刚滑完就点 ⇒ 在途 fling 把补偿量吃掉一次）。 */
internal const val EXPAND_ANCHOR_SETTLE_TIMEOUT_MS = 500L

/**
 * 等组体高度真的变化的上限：折叠走 `fadeOut`，高度要到退场动画结束那一帧才收起来（默认 300ms）。
 */
internal const val EXPAND_ANCHOR_MEASURE_TIMEOUT_MS = 700L

/**
 * 「测量可信」的容差（mobile-r15 AD3 口径）：组头实测位移与组体自身高度增长之差在这个范围内，
 * 才承认这是一次可信的展开/折叠测量。
 *
 * 为什么不再用「视口比例」当坏值阈值（AD2 的 `|Δ| > 0.6×视口 ⇒ Rollback`）：大组展开的真实位移
 * 可以到 2898px（DEV2 真机读数），超过 0.6×1900=1140px 就被判坏值 ⇒ 大组一律「不补偿」= 整屏飞走。
 * 组体高度增长本身就是**期望值**，两者对不对得上才是测量是否可信的判据。
 */
internal fun expandGrowthTolerancePx(growthPx: Float): Float = maxOf(4f, 0.02f * abs(growthPx))

/** 组头实测位移与组体高度增长是否对得上（对不上 = 混进了别的东西，测量不可信）。 */
internal fun expandGrowthMatchesMeasured(growthPx: Float, measuredDeltaPx: Float): Boolean =
    abs(measuredDeltaPx - growthPx) <= expandGrowthTolerancePx(growthPx)

/**
 * 展开/折叠前后组头在窗口里的 y 差（纯函数，单测 `ExpandAnchorTest`）：
 * 正数 = 组头被顶上去的距离 = 需要补回的像素。
 *
 * 为什么会被顶上去（R1-EXPAND.md）：`reverseLayout` 的吸附边在**列表末端**，组体又排在组头**下方**，
 * 所以条目长高 Δ 时它的底边被钉住、高度只能向上增长，组头 y 立刻减少 Δ。
 */
internal fun expandCompensationPx(before: Float, after: Float): Float = before - after

/**
 * 1px 探针的符号：朝 `scrollBy(+1f)` 滚一帧后组头 y 变大（下移）⇒ 正号让组头向下，补偿用正号；
 * 否则取反。`reverseLayout` 下 `scrollBy` 的正负与直觉相反，PLAN 要求实测不猜。
 *
 * A10 保留说明（client-audit 20261224）：当前 Compose BOM 2024.10.01（Foundation 1.7.x）虽有
 * `LazyListState.requestScrollToItem(index, offset)`，但它只能按 item 位置滚动，不能替代
 * 「reverseLayout 下 scrollBy 正向到底是往哪边」与「是否被钳死」的判定；check-ui #37 也冻结了
 * [probeCompensation]/[compensationScrollPx] 口径，故保留 1px 几何探针。
 */
internal fun compensationSign(probedHeaderDeltaY: Float): Float = if (probedHeaderDeltaY > 0f) 1f else -1f

/**
 * 一次 toggle 的补偿计划。
 *
 * 期望值 = 组体自身的高度增长 `growth`（展开为正、折叠为负）：`reverseLayout` 下组头不动就是让条目
 * 底边下移 growth，所以「该补多少」有独立真源，不必依赖「组头位移」那一份可能被钳位污染的读数；
 * 组头位移只用来判断这次测量可不可信（见 [expandGrowthMatchesMeasured]）。
 */
internal sealed interface ExpandCompensation {
    /** 组体高度没变（或变在容差内）：不滚。 */
    data object None : ExpandCompensation

    /** 主补偿的像素量（符号 = 组头位移方向，正数范围由调用方按实测方向取号）。 */
    data class Scroll(val px: Float) : ExpandCompensation

    /** 测量坏值（实测位移与高度增长对不上）：回滚到 toggle 前的 scrollPos，放弃补偿。 */
    data object Rollback : ExpandCompensation
}

/**
 * 主补偿计划（纯函数，单测 `ExpandAnchorTest`）：
 * [growthPx] = 组体高度增长（展开为正、折叠为负，期望补偿量），
 * [measuredDeltaPx] = 组头实测位移 `before - after`（只用于合法性判定）。
 */
internal fun expandCompensation(growthPx: Float, measuredDeltaPx: Float): ExpandCompensation {
    if (!expandGrowthMatchesMeasured(growthPx, measuredDeltaPx)) return ExpandCompensation.Rollback
    if (abs(growthPx) <= EXPAND_ANCHOR_TOLERANCE_PX) return ExpandCompensation.None
    return ExpandCompensation.Scroll(growthPx)
}

/**
 * 主补偿之后的收敛结论（最多两笔总量，绝不循环）：
 * - 残差 ≤2px ⇒ [Settled]（收工）；
 * - 残差方向已经反了（补过头）⇒ [Settled]（不再往反方向追，越追越抖）；
 * - 残差仍同向且 >2px ⇒ [Scroll]，**量多少补多少**（第二笔不再乘增益）。
 */
internal sealed interface ConvergeOutcome {
    data object Settled : ConvergeOutcome
    data class Scroll(val px: Float) : ConvergeOutcome
}

/**
 * 第二笔的裁决（纯函数）：[remainingPx] = 主补偿后实测残差（`before - after`），
 * [growthPx] = 期望补偿方向（展开为正、折叠为负）。
 */
internal fun convergeCompensation(remainingPx: Float, growthPx: Float): ConvergeOutcome {
    if (abs(remainingPx) <= EXPAND_ANCHOR_CONVERGE_PX) return ConvergeOutcome.Settled
    if (remainingPx * growthPx <= 0f) return ConvergeOutcome.Settled
    return ConvergeOutcome.Scroll(remainingPx)
}

/**
 * 两笔都发完之后的收尾裁决：第二笔把误差**变大**（滚反了量级）或**方向反了**（补过头）⇒ 回滚到
 * toggle 前的 scrollPos（宁可回到「没补偿」的旧状态，也不留给用户一个错位更远的位置）。
 */
internal sealed interface SecondOutcome {
    data object Keep : SecondOutcome
    data object Rollback : SecondOutcome
}

internal fun secondCompensationOutcome(scrolledPx: Float, residualPx: Float): SecondOutcome = when {
    residualPx * scrolledPx < 0f -> SecondOutcome.Rollback
    abs(residualPx) > abs(scrolledPx) -> SecondOutcome.Rollback
    else -> SecondOutcome.Keep
}

/**
 * 1px 探针的结论：[Usable] = 推动了组头（给出方向）；[Stuck] = 一点没推动 —— 这个方向被钳死了
 * （内容短于视口 / `canScrollForward == false`）⇒ 放弃补偿并回滚。
 */
internal sealed interface ProbeOutcome {
    data class Usable(val sign: Float) : ProbeOutcome
    data object Stuck : ProbeOutcome
}

/**
 * 1px 探针的「推动了」阈值：`scrollBy(1f)` 真被消费时组头恰好动 1px，被钳掉时是 0px；
 * 只有亚像素舍入才会落在中间。所以小于半像素就当「没推动」（方向不可信）。
 */
internal const val EXPAND_ANCHOR_PROBE_MIN_PX = 0.5f

internal fun probeCompensation(probedHeaderDeltaY: Float): ProbeOutcome =
    if (abs(probedHeaderDeltaY) < EXPAND_ANCHOR_PROBE_MIN_PX) ProbeOutcome.Stuck
    else ProbeOutcome.Usable(compensationSign(probedHeaderDeltaY))

/**
 * 探针已经替我们滚掉的 1px 要从总量里扣掉，剩下的就是**主补偿**那一笔：
 * 探针量到的增益 = [probedHeaderDeltaY] px/px，总量 [planPx] 对应的 `scrollBy` = `planPx / 增益`，
 * 已发出 1px ⇒ 剩余 = `planPx / 增益 - 1`。增益为 0（没推动）时返回 0，调用方必须先走 [ProbeOutcome.Stuck]。
 */
internal fun compensationScrollPx(planPx: Float, probedHeaderDeltaY: Float): Float {
    if (abs(probedHeaderDeltaY) < EXPAND_ANCHOR_PROBE_MIN_PX) return 0f
    return (planPx - probedHeaderDeltaY) / probedHeaderDeltaY
}

/**
 * `scrollBy(px)` 这个方向现在能不能真的滚（与 `LazyListState.onScroll` 的钳位口径一致）：
 * 正像素要求 `canScrollBackward`，负像素要求 `canScrollForward`（Foundation 1.7 `LazyListState.onScroll`：
 * `pixels < 0 && !canScrollForward => 0`、`pixels > 0 && !canScrollBackward => 0`）。
 *
 * AD3 真机复验（DEVICE-VERIFY §AD3.3）：列表停在内容端（反向列表 `firstVisibleItemIndex == 0` 且偏移很大）
 * 时补偿需要的方向 `canScrollForward == false`，旧代码的 `scrollBy` 被整笔吞掉 ⇒ 探针 `Stuck → rollback`
 * 或两笔补偿无位移，组头原地跳走一整个组高（874/1653px）。
 */
internal fun scrollByAvailable(px: Float, canScrollForward: Boolean, canScrollBackward: Boolean): Boolean = when {
    px > 0f -> canScrollBackward
    px < 0f -> canScrollForward
    else -> true
}

/**
 * 1px 方向探针该往哪边滚：正常（`canScrollBackward == true`）沿用旧口径 +1px；
 * 只有在精确贴底（index == 0 且 offset == 0，`canScrollBackward == false`）时退到唯一可滚的 -1px；
 * 两边都不可滚（内容短于视口）⇒ 0（调用方直接回滚，不硬补）。
 */
internal fun probeStepPx(canScrollForward: Boolean, canScrollBackward: Boolean): Float = when {
    canScrollBackward -> 1f
    canScrollForward -> -1f
    else -> 0f
}

/**
 * 探针方向为 ±1 时的「扣掉探针那 1px」公式：增益 = [probedHeaderDeltaY] / [probePx]（组头 px / 滚动 px），
 * 剩余量 = 计划总量 [planPx] 减去探针已经产生的组头位移，再按增益折算成剩下的 `scrollBy` 像素。
 * 旧 [compensationScrollPx] 是 `probePx = +1f` 的特例（保留旧签名给既有门/单测）。
 */
internal fun compensationScrollPxAfterProbe(planPx: Float, probePx: Float, probedHeaderDeltaY: Float): Float {
    if (abs(probePx) < EXPAND_ANCHOR_PROBE_MIN_PX) return 0f
    if (abs(probedHeaderDeltaY) < EXPAND_ANCHOR_PROBE_MIN_PX) return 0f
    val gain = probedHeaderDeltaY / probePx
    return (planPx - probedHeaderDeltaY) / gain
}

/** 补偿实际要发哪一笔：正常方向走 `scrollBy`；方向被钳死改重设 firstVisibleItem/offset；没余量就回滚。 */
internal sealed interface CompensationMove {
    data class ScrollBy(val px: Float) : CompensationMove

    /** 补偿方向被 LazyList 吞掉：直接 `scrollToItem(index, offsetPx)` 重定位到目标偏移（AD3 修复）。 */
    data class Reposition(val index: Int, val offsetPx: Int) : CompensationMove

    data object Rollback : CompensationMove
}

/** 重定位目标偏移：不能落到负数（反向列表 `index == 0 && offset < 0` 会被 `LazyListMeasure` 钳死）。 */
internal fun repositionOffset(offsetPx: Int, deltaPx: Float): Int? {
    val target = offsetPx + round(deltaPx).toInt()
    return if (target >= 0) target else null
}

/**
 * 主补偿（探针之后）该发什么：
 * - 探针推动了组头（Usable）⇒ 旧公式扣掉探针那 1px 得到主补偿量；方向可滚走 [CompensationMove.ScrollBy]，
 *   方向被钳死（`canScrollForward`/`canScrollBackward` 判死）改走 [CompensationMove.Reposition]；
 * - 探针 Stuck ⇒ 旧行为是直接回滚放弃；现在只要还有可滚余量（任一方向可滚）、补偿方向确实被钳、
 *   且目标 offset 合法，就改走 [CompensationMove.Reposition] 补上；否则（内容短于视口 / 探测方向本来
 *   可滚却没推动 / 目标越界）仍回滚，保持「探针没推动就不硬补」的既有口径。
 */
internal fun compensationMoveAfterProbe(
    planPx: Float,
    probePx: Float,
    probedHeaderDeltaY: Float,
    index: Int,
    offsetPx: Int,
    canScrollForward: Boolean,
    canScrollBackward: Boolean,
): CompensationMove {
    val probeUsable = abs(probePx) >= EXPAND_ANCHOR_PROBE_MIN_PX &&
        abs(probedHeaderDeltaY) >= EXPAND_ANCHOR_PROBE_MIN_PX
    if (!probeUsable) {
        if (!canScrollForward && !canScrollBackward) return CompensationMove.Rollback
        if (abs(planPx) <= EXPAND_ANCHOR_TOLERANCE_PX) return CompensationMove.ScrollBy(0f)
        // 探针 Stuck 时拿不到增益符号；沿用既有第二笔的 1:1 口径（reverseLayout 下 scrollBy(px) 让组头 y
        // 同向移动 px，Ui 旧代码 `scrollBy(c.px)` 就是这么发的）算重定位目标偏移。
        if (scrollByAvailable(planPx, canScrollForward, canScrollBackward)) return CompensationMove.Rollback
        val target = repositionOffset(offsetPx, planPx) ?: return CompensationMove.Rollback
        return CompensationMove.Reposition(index, target)
    }
    val scrollPx = compensationScrollPxAfterProbe(planPx, probePx, probedHeaderDeltaY)
    if (abs(scrollPx) <= 0f) return CompensationMove.ScrollBy(0f)
    if (scrollByAvailable(scrollPx, canScrollForward, canScrollBackward)) {
        return CompensationMove.ScrollBy(scrollPx)
    }
    val target = repositionOffset(offsetPx, scrollPx) ?: return CompensationMove.Rollback
    return CompensationMove.Reposition(index, target)
}

/**
 * 第二笔（残差）该发什么：方向可滚仍走 `ScrollBy`（旧口径 `scrollBy(c.px)`），方向被钳走 `Reposition`，
 * 目标 offset 越界（内容端之外没有可滚余量）则回滚。
 */
internal fun compensationMoveForRemaining(
    remainingPx: Float,
    index: Int,
    offsetPx: Int,
    canScrollForward: Boolean,
    canScrollBackward: Boolean,
): CompensationMove {
    if (abs(remainingPx) <= 0f) return CompensationMove.ScrollBy(0f)
    if (scrollByAvailable(remainingPx, canScrollForward, canScrollBackward)) {
        return CompensationMove.ScrollBy(remainingPx)
    }
    val target = repositionOffset(offsetPx, remainingPx) ?: return CompensationMove.Rollback
    return CompensationMove.Reposition(index, target)
}
