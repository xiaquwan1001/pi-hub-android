package dev.pi.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用户 2026-12-18 口径：`收起本轮` pill 只在视野落在某个**展开态过程组的中部**时出现。
 *
 * 坐标口径 = `LazyListLayoutInfo`：条目 [offsetPx, offsetPx+sizePx)，视口
 * [viewportStartOffset, viewportEndOffset)。除正值样本外带阴性控制（组头/组尾可见、未展开、空集）。
 */
class ProcessViewportTest {

    @Test
    fun `展开过程组两端都越过视口时判为中部`() {
        // 视口 [0, 1000)，展开组 [-400, 1600) ⇒ 上下都越界，视野完全落在组内。
        val visible = listOf(VisibleItemSpan(key = -7L, offsetPx = -400, sizePx = 2000))
        assertTrue(
            viewportInExpandedProcessMiddle(
                expandedKeys = setOf(-7L),
                visible = visible,
                viewportStartOffset = 0,
                viewportEndOffset = 1000,
            ),
        )
    }

    @Test
    fun `组头还在视口内时不算中部`() {
        // 组 [-400, 900) 的顶部（大 index 端/组头）在视口内（900 < 1000）⇒ 不是中部。
        val visible = listOf(VisibleItemSpan(key = -7L, offsetPx = -400, sizePx = 1300))
        assertFalse(
            viewportInExpandedProcessMiddle(
                expandedKeys = setOf(-7L),
                visible = visible,
                viewportStartOffset = 0,
                viewportEndOffset = 1000,
            ),
        )
    }

    @Test
    fun `组尾收起过程还在视口内时不算中部`() {
        // 组 [100, 1600) 的底部（offset 100 >= 0）在视口内 ⇒ 不是中部。
        val visible = listOf(VisibleItemSpan(key = -7L, offsetPx = 100, sizePx = 1500))
        assertFalse(
            viewportInExpandedProcessMiddle(
                expandedKeys = setOf(-7L),
                visible = visible,
                viewportStartOffset = 0,
                viewportEndOffset = 1000,
            ),
        )
    }

    @Test
    fun `阴性控制_整组可见或未展开时不得判为中部`() {
        // 整组完整落在视口内（组头/组尾都能点到）
        val whole = listOf(VisibleItemSpan(key = -7L, offsetPx = 100, sizePx = 500))
        assertFalse(
            viewportInExpandedProcessMiddle(
                expandedKeys = setOf(-7L),
                visible = whole,
                viewportStartOffset = 0,
                viewportEndOffset = 1000,
            ),
        )
        // 覆盖整屏但不是展开态（折叠组 / 正文消息）
        val tall = listOf(VisibleItemSpan(key = -7L, offsetPx = -400, sizePx = 2000))
        assertFalse(
            "未展开的组不得触发 pill",
            viewportInExpandedProcessMiddle(
                expandedKeys = emptySet(),
                visible = tall,
                viewportStartOffset = 0,
                viewportEndOffset = 1000,
            ),
        )
        // 展开键集合非空，但可见的是另一条
        assertFalse(
            viewportInExpandedProcessMiddle(
                expandedKeys = setOf(-8L),
                visible = tall,
                viewportStartOffset = 0,
                viewportEndOffset = 1000,
            ),
        )
    }
}
