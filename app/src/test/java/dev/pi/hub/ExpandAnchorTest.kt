package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * mobile-r15 §1.1 展开锚定（R1-EXPAND.md；AD3 修订「组体高度增长做期望值 + 最多两笔」）的纯函数断言：
 * 期望补偿量取组体自身高度增长、实测组头位移只做合法性判据、最多两笔定量补偿、坏值整笔回滚。
 */
class ExpandAnchorTest {

    @Test
    fun `组头被顶上去 Δ 就补 Δ`() {
        assertEquals(120f, expandCompensationPx(before = 300f, after = 180f), 0.001f)
        assertEquals(0f, expandCompensationPx(before = 300f, after = 300f), 0.001f)
        // 组体长高 120px、组头实测也被顶上去 120px ⇒ 补 120px
        assertEquals(
            ExpandCompensation.Scroll(120f),
            expandCompensation(growthPx = 120f, measuredDeltaPx = 120f),
        )
    }

    @Test
    fun `展开与折叠对称（折叠是反号）`() {
        assertEquals(
            ExpandCompensation.Scroll(120f),
            expandCompensation(growthPx = 120f, measuredDeltaPx = 120f),
        )
        // 折叠：组体矮了 120px、组头下移 120px ⇒ 反号补
        assertEquals(
            ExpandCompensation.Scroll(-120f),
            expandCompensation(growthPx = -120f, measuredDeltaPx = -120f),
        )
    }

    @Test
    fun `容差内不动就不滚`() {
        assertEquals(ExpandCompensation.None, expandCompensation(growthPx = 0f, measuredDeltaPx = 0.6f))
        assertEquals(ExpandCompensation.None, expandCompensation(growthPx = 0.8f, measuredDeltaPx = -0.2f))
    }

    @Test
    fun `growth=2898 且实测组头位移 2898 ⇒ Scroll(2898)（大组不再被视口比例误判成坏值）`() {
        // DEV2 真机读数：大组「2 工具 + 2 段长思考」展开，组头被顶上去 ≈2898px（视口 1900px）。
        // AD2 的 |Δ| > 0.6×1900=1140 会把它判成坏值 ⇒ 大组一律不补偿 = 整屏飞走；现在照补。
        assertEquals(
            ExpandCompensation.Scroll(2898f),
            expandCompensation(growthPx = 2898f, measuredDeltaPx = 2898f),
        )
        // 合法性容差是 max(4px, 2%×|growth|)：2898px 的组容 57.96px
        assertEquals(57.96f, expandGrowthTolerancePx(2898f), 0.01f)
        assertTrue(expandGrowthMatchesMeasured(growthPx = 2898f, measuredDeltaPx = 2898f - 57f))
    }

    @Test
    fun `growth 与实测差 200 ⇒ Rollback（对不上就是测量不可信）`() {
        assertEquals(
            ExpandCompensation.Rollback,
            expandCompensation(growthPx = 2898f, measuredDeltaPx = 2698f),
        )
        // 小组的容差是 4px 地板：差 5px 就已经对不上
        assertFalse(expandGrowthMatchesMeasured(growthPx = 100f, measuredDeltaPx = 105f))
        assertEquals(
            ExpandCompensation.Rollback,
            expandCompensation(growthPx = 100f, measuredDeltaPx = 105f),
        )
        // 差在容差内照补（小组 ±4px）
        assertEquals(
            ExpandCompensation.Scroll(100f),
            expandCompensation(growthPx = 100f, measuredDeltaPx = 103f),
        )
    }

    @Test
    fun `贴底实测样本 growth=797 仍走补偿（贴底不再 bail）`() {
        // DEV #1b 真机读数：末端钳位展开，组头 965 → ≈168（Δ≈797），组体增长同为 ≈797。
        // 旧实现 shouldClampCompensation 在贴底直接放弃补偿；现在与普通位置同一条路。
        assertEquals(
            ExpandCompensation.Scroll(797f),
            expandCompensation(growthPx = 797f, measuredDeltaPx = 797f),
        )
    }

    @Test
    fun `converge(remaining=50) ⇒ 第二笔补 50（不再乘增益）`() {
        // 主补偿后还差 50px 才回到原组头位置、方向仍与展开一致 ⇒ 第二笔就是 50px。
        assertEquals(ConvergeOutcome.Scroll(50f), convergeCompensation(remainingPx = 50f, growthPx = 2898f))
        // 折叠方向对称
        assertEquals(ConvergeOutcome.Scroll(-50f), convergeCompensation(remainingPx = -50f, growthPx = -2898f))
    }

    @Test
    fun `remaining=-3 ⇒ 不再补（方向已反）`() {
        // 展开补过头 3px：不再往反方向追（越追越抖），也不回滚（3px 在验收口径内）。
        assertEquals(ConvergeOutcome.Settled, convergeCompensation(remainingPx = -3f, growthPx = 2898f))
        // 残差在 2px 收敛阈值内也一样收工
        assertEquals(ConvergeOutcome.Settled, convergeCompensation(remainingPx = 1.5f, growthPx = 120f))
    }

    @Test
    fun `第二笔让 residual 增大 ⇒ Rollback`() {
        // 第二笔发了 50px，复测残差变成 80px（更大）⇒ 回滚到 toggle 前 scrollPos
        assertEquals(SecondOutcome.Rollback, secondCompensationOutcome(scrolledPx = 50f, residualPx = 80f))
        // 第二笔方向反了（残差反号）也算坏值
        assertEquals(SecondOutcome.Rollback, secondCompensationOutcome(scrolledPx = 50f, residualPx = -60f))
        // 残差确实收小了 ⇒ 认账（不rollback）
        assertEquals(SecondOutcome.Keep, secondCompensationOutcome(scrolledPx = 50f, residualPx = 3f))
        assertEquals(SecondOutcome.Keep, secondCompensationOutcome(scrolledPx = -50f, residualPx = -3f))
    }

    @Test
    fun `1px 探针的符号只由实测方向决定，不猜 reverseLayout`() {
        assertEquals(1f, compensationSign(probedHeaderDeltaY = 1f), 0.001f)
        assertEquals(-1f, compensationSign(probedHeaderDeltaY = -1f), 0.001f)
        assertEquals(ProbeOutcome.Usable(1f), probeCompensation(1f))
        assertEquals(ProbeOutcome.Usable(-1f), probeCompensation(-1f))
    }

    @Test
    fun `探针一点没推动组头 ⇒ Stuck（回滚放弃，不硬补）`() {
        // 内容短于视口 / canScrollForward=false：scrollBy 被 LazyListState.onScroll 吞掉，组头不动。
        assertEquals(ProbeOutcome.Stuck, probeCompensation(0f))
        // 亚像素（<0.5px）也算没推动：方向不可信。
        assertEquals(ProbeOutcome.Stuck, probeCompensation(0.2f))
        assertEquals(0f, compensationScrollPx(planPx = 797f, probedHeaderDeltaY = 0f), 0.001f)
    }

    @Test
    fun `探针那 1px 从主补偿总量里扣掉`() {
        // 探针朝正方向推动了 1px：还剩 119px
        assertEquals(119f, compensationScrollPx(planPx = 120f, probedHeaderDeltaY = 1f), 0.001f)
        // 探针朝反方向推动了 1px：要往回补 121px
        assertEquals(-121f, compensationScrollPx(planPx = 120f, probedHeaderDeltaY = -1f), 0.001f)
        // 探针一像素换来两像素（增益 2px/px）：剩下的按增益折算
        assertEquals(59f, compensationScrollPx(planPx = 120f, probedHeaderDeltaY = 2f), 0.001f)
    }
}
