package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 分叉锚点的决策矩阵（PLAN `fork-anchor-r1` §2 F5）。
 *
 * 背景（用户 2026-12-14 15:52）：「编辑按钮不是原地调用 tree 到会话，而是从第一次对话开头直接分叉」——
 * 根因是客户端在**已载入窗口**里数 `userIndex`（分页截断后 ≠ 会话内全局下标），服务端据此取到第一条提问。
 * 这里钉住四件事：`entryId` 优先、截断历史一律拒绝、完整历史才允许 `userIndex`、`clone` 不需要锚点。
 */
class ForkAnchorTest {

    @Test
    fun `有 entryId 时优先用 entryId（与窗口起点无关）`() {
        // 即使历史被截断、即使窗口里还有个看起来可用的 userIndex，entryId 也是可信的那一个
        val plan = forkAnchorPlan(
            hasEntryId = true,
            entryId = "entry-42",
            historyTruncated = true,
            userIndex = 3,
            clone = false,
        )
        assertEquals(ForkAnchor.ByEntryId("entry-42"), plan)
    }

    @Test
    fun `historyTruncated 时仍返回 ByUserIndex 必须红（截断历史的下标不是全局下标）`() {
        val plan = forkAnchorPlan(
            hasEntryId = false,
            entryId = null,
            historyTruncated = true,
            userIndex = 0,
            clone = false,
        )
        assertEquals(ForkAnchor.RefuseHistoryTruncated, plan)
    }

    @Test
    fun `完整历史才允许 userIndex`() {
        val plan = forkAnchorPlan(
            hasEntryId = false,
            entryId = null,
            historyTruncated = false,
            userIndex = 2,
            clone = false,
        )
        assertEquals(ForkAnchor.ByUserIndex(2), plan)
    }

    @Test
    fun `没有任何锚点时拒绝（不发猜出来的下标）`() {
        val plan = forkAnchorPlan(
            hasEntryId = false,
            entryId = null,
            historyTruncated = false,
            userIndex = null,
            clone = false,
        )
        assertEquals(ForkAnchor.RefuseNoAnchor, plan)
    }

    @Test
    fun `空串 entryId 不算锚点，落到下一档`() {
        val plan = forkAnchorPlan(
            hasEntryId = true,
            entryId = "  ",
            historyTruncated = false,
            userIndex = 1,
            clone = false,
        )
        assertEquals(ForkAnchor.ByUserIndex(1), plan)
    }

    @Test
    fun `clone 不需要锚点`() {
        val plan = forkAnchorPlan(
            hasEntryId = false,
            entryId = null,
            historyTruncated = true,
            userIndex = null,
            clone = true,
        )
        assertEquals(ForkAnchor.Clone, plan)
    }
}
