package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 提交路径的整段行为（PLAN session-order-r1 §1.2 的触发表）：把 ViewModel 的
 * 「轮询只插入/删除，提交才重排」两段动作拼起来跑，覆盖 `SessionOrderTest` 单点矩阵之外的时序。
 */
class SessionOrderCommitTest {

    private fun entry(id: String, rankMs: Long, group: String = "/w") = OrderSession(id, rankMs, group)

    /** C1 后连续 5 次 20 s 轮询（C2/C3 交替活跃）+ 1 次再提交：抽屉打开期间 ids 一动不动。 */
    @Test
    fun openDrawerFivePollsThenReopenKeepsOrder() {
        var state = commitSessionOrder(
            SessionOrderState(),
            listOf(entry("a", 1_000_000L), entry("b", 1_010_000L)),
            nowMs = 1_000_000L,
        )
        assertEquals(listOf("b", "a"), state.ids) // 首次提交按 rank 落位（领先 10 s 也是新人排序，不是抖动）
        repeat(5) { i ->
            val bump = 1_000_000L + (i + 1) * 20_000L
            // 轮询（C5）：只插入/删除，新 rank 不落进 ranks
            state = insertNewSessions(
                state,
                listOf(entry("a", 1_000_000L), entry("b", bump)),
            )
            assertEquals("第 ${i + 1} 次轮询后顺序必须不变", listOf("b", "a"), state.ids)
        }
        // 再打开一次抽屉（C1）：交替活跃只领先 ≤ 40 s（< 90 s）⇒ 顺序仍不变
        val reopened = commitSessionOrder(
            state,
            listOf(entry("a", 1_000_000L), entry("b", 1_100_000L)),
            nowMs = 1_200_000L,
        )
        assertEquals(listOf("b", "a"), reopened.ids)
    }

    /** 内容没变时提交是幂等的（等价于一次 `_state.update` 都不发）。 */
    @Test
    fun repeatedCommitIsIdempotent() {
        val sessions = listOf(entry("a", 1_000_000L), entry("b", 1_050_000L), entry("c", 900_000L, "/u"))
        val first = commitSessionOrder(SessionOrderState(), sessions, nowMs = 1L)
        val second = commitSessionOrder(first, sessions, nowMs = 2L)
        assertEquals(first.ids, second.ids)
        assertEquals(first.ranks, second.ranks)
    }

    /** 空列表（未配置/断网）提交不炸，也不残留旧 id。 */
    @Test
    fun emptySessionListClearsOrder() {
        val state = commitSessionOrder(SessionOrderState(), listOf(entry("a", 1L)), nowMs = 1L)
        val cleared = commitSessionOrder(state, emptyList(), nowMs = 2L)
        assertTrue(cleared.ids.isEmpty())
        assertTrue(cleared.ranks.isEmpty())
        assertEquals(2L, cleared.committedAt)
    }

    /**
     * 新工作区（新组）**不因时间戳插队**（ui-r16 R4）：组序只认用户交互顺序，
     * 交互里没有的组接在上一版之后，未分类固定最后。
     */
    @Test
    fun newGroupQueuesAfterKnownGroups() {
        val present = listOf("/old", "/new", UNCLASSIFIED_WORKSPACE)
        assertEquals(
            listOf("/old", "/new", UNCLASSIFIED_WORKSPACE),
            orderWorkspaceGroups(listOf("/old"), emptyList(), present),
        )
        // 用户点开过 /new（activeCwd）⇒ 才轮到它排到前面
        assertEquals(
            listOf("/new", "/old", UNCLASSIFIED_WORKSPACE),
            orderWorkspaceGroups(listOf("/old"), workspaceInteractionOrder("/new", emptyList(), null), present),
        )
    }
}
