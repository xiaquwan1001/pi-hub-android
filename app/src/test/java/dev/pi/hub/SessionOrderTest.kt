package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 会话列表提交式稳定排序的矩阵（PLAN session-order-r1 §4 的 12 条）。
 *
 * 全部走纯函数（`SessionOrder.kt`，无 Android 依赖）：排序的唯一真源是提交时刻的 `ids`/`ranks`，
 * 迟滞阈值 90 s（[ORDER_MOVE_UP_MS]）。真机验收（V1）另测「两工作区交替活跃 3 分钟抽屉顺序不变」。
 */
class SessionOrderTest {

    private fun entry(id: String, rankMs: Long, group: String = "/w") = OrderSession(id, rankMs, group)

    private fun prev(ids: List<String>, ranks: Map<String, Long>) =
        SessionOrderState(ids = ids, ranks = ranks, committedAt = 0L)

    /** 1. 同工作区两会话，后来者只领先 30 s（< 90 s）⇒ 提交后顺序不变。 */
    @Test
    fun leadBelowThresholdKeepsOrder() {
        val state = prev(listOf("a", "b"), mapOf("a" to 1_000_000L, "b" to 1_030_000L))
        val next = commitSessionOrder(
            state,
            listOf(entry("a", 1_000_000L), entry("b", 1_030_000L)),
            nowMs = 9_000_000L,
        )
        assertEquals(listOf("a", "b"), next.ids)
    }

    /** 2. 后来者领先 120 s（≥ 90 s）⇒ 排到前面。 */
    @Test
    fun leadOverThresholdMovesUp() {
        val state = prev(listOf("a", "b"), mapOf("a" to 1_000_000L, "b" to 1_030_000L))
        val next = commitSessionOrder(
            state,
            listOf(entry("a", 1_000_000L), entry("b", 1_120_000L)),
            nowMs = 9_000_000L,
        )
        assertEquals(listOf("b", "a"), next.ids)
    }

    /**
     * 3. 交替活跃（A→B→A→B，每次领先 10 s）连续 5 次提交 ⇒ 顺序始终不变。
     * 这就是用户报的抖动场景：两个工作区/会话交替活跃时列表不该来回跳。
     */
    @Test
    fun alternatingActivityFiveCommitsKeepsOrder() {
        var a = 0L
        var b = 0L
        var state = prev(listOf("a", "b"), mapOf("a" to 0L, "b" to 0L))
        repeat(5) { i ->
            if (i % 2 == 0) a += 10_000L else b += 10_000L
            state = commitSessionOrder(state, listOf(entry("a", a), entry("b", b)), nowMs = i.toLong())
            assertEquals("第 ${i + 1} 次提交后顺序必须不变", listOf("a", "b"), state.ids)
        }
        assertEquals(mapOf("a" to 30_000L, "b" to 20_000L), state.ranks)
    }

    /** 4. 当前会话在其工作区内置顶（哪怕 rank 最低），跨组不置顶。 */
    @Test
    fun currentSessionPinnedInsideItsWorkspace() {
        val state = prev(listOf("a", "b", "c", "d"), mapOf("a" to 400L, "b" to 300L, "c" to 100L, "d" to 200L))
        val next = commitSessionOrder(
            state,
            listOf(entry("a", 400L, "/w"), entry("b", 300L, "/w"), entry("c", 100L, "/w"), entry("d", 200L, "/u")),
            currentId = "c",
            nowMs = 9_000L,
        )
        // /w: c 置顶；/u 不动（跨组不置顶，组顺序也不是这里决定的）
        assertEquals(listOf("c", "a", "b", "d"), next.ids)
    }

    /** 5. streaming 会话豁免迟滞，直接上浮到「当前会话之后」的首位。 */
    @Test
    fun streamingSessionFloatsWithoutHysteresis() {
        val sessions = listOf(entry("a", 300L), entry("b", 200L), entry("c", 100L))
        val state = prev(listOf("a", "b", "c"), mapOf("a" to 300L, "b" to 200L, "c" to 100L))
        // 没有 streaming：c 落后最多，顺序不动
        assertEquals(listOf("a", "b", "c"), commitSessionOrder(state, sessions, nowMs = 1L).ids)
        // c 正在跑 ⇒ 豁免迟滞
        val streamed = commitSessionOrder(state, sessions, streamingIds = setOf("c"), nowMs = 1L)
        assertEquals(listOf("c", "a", "b"), streamed.ids)
        // 当前会话 + streaming：当前会话在前，streaming 紧随
        val both = commitSessionOrder(state, sessions, currentId = "b", streamingIds = setOf("c"), nowMs = 1L)
        assertEquals(listOf("b", "c", "a"), both.ids)
    }

    /** 6. 抽屉打开期间（C2/C3 不提交）：rank 变化不改 `ids`；下一次提交才把 pendingRank 折进去。 */
    @Test
    fun openDrawerKeepsIdsAndAppliesPendingOnNextCommit() {
        val state = prev(listOf("a", "b"), mapOf("a" to 1_000_000L, "b" to 1_000_000L))
        // 打开期间轮询拿到的新 rank（C5 路径只插入/删除，不重排）
        val kept = insertNewSessions(state, listOf(entry("a", 1_000_000L), entry("b", 1_200_000L)))
        assertEquals(listOf("a", "b"), kept.ids)
        assertEquals(mapOf("a" to 1_000_000L, "b" to 1_000_000L), kept.ranks) // rank 仍冻结在提交时刻
        // 下一次 C1/C4 提交：pendingRank 生效（领先 200 s ≥ 90 s ⇒ 换位）
        val committed = commitSessionOrder(
            kept,
            listOf(entry("a", 1_000_000L), entry("b", 1_000_000L)),
            pendingRanks = mapOf("b" to 1_200_000L),
            nowMs = 9_000_000L,
        )
        assertEquals(listOf("b", "a"), committed.ids)
    }

    /** 7. 新增会话按 rank 插到正确位置，其余会话逐位相对顺序完全不变。 */
    @Test
    fun newSessionInsertedWithoutMovingOthers() {
        val state = prev(listOf("a", "c"), mapOf("a" to 500L, "c" to 100L))
        val next = insertNewSessions(state, listOf(entry("a", 500L), entry("b", 300L), entry("c", 100L)))
        assertEquals(listOf("a", "b", "c"), next.ids)
        // 逐位断言老会话的相对顺序：a 仍在 c 前
        val oldOnly = next.ids.filter { it != "b" }
        assertEquals(listOf("a", "c"), oldOnly)
    }

    /** 8. 删除会话：仅移除该 id，其余相对顺序不变。 */
    @Test
    fun deletedSessionOnlyRemoved() {
        val state = prev(listOf("a", "b", "c"), mapOf("a" to 300L, "b" to 200L, "c" to 100L))
        val next = insertNewSessions(state, listOf(entry("a", 300L), entry("c", 100L)))
        assertEquals(listOf("a", "c"), next.ids)
        assertEquals(mapOf("a" to 300L, "c" to 100L), next.ranks)
    }

    /** 9. 工作区组顺序：交替活跃领先 < 90 s 不换位；≥ 90 s 换位；未分类固定最后。 */
    @Test
    fun workspaceGroupsHysteresis() {
        val prevGroups = listOf("/w1", "/w2")
        val small = orderWorkspaceGroups(
            prevGroups,
            mapOf("/w1" to 1_000_000L, "/w2" to 1_030_000L),
            nowMs = 1L,
        )
        assertEquals(listOf("/w1", "/w2"), small)
        val big = orderWorkspaceGroups(
            prevGroups,
            mapOf("/w1" to 1_000_000L, "/w2" to 1_120_000L),
            nowMs = 1L,
        )
        assertEquals(listOf("/w2", "/w1"), big)
        val withRest = orderWorkspaceGroups(
            listOf("/w1", UNCLASSIFIED_WORKSPACE, "/w2"),
            mapOf("/w1" to 1_000_000L, "/w2" to 1_120_000L, UNCLASSIFIED_WORKSPACE to 9_999_999L),
            nowMs = 1L,
        )
        assertEquals(listOf("/w2", "/w1", UNCLASSIFIED_WORKSPACE), withRest)
    }

    /** 10. 时间分档用冻结 ranks：会话自己再更新也不改档；只有 nowMs 跨过边界才换档。 */
    @Test
    fun frozenRanksDriveTierNotLiveUpdatedAt() {
        val committed = commitSessionOrder(SessionOrderState(), listOf(entry("a", 1_000L)), nowMs = 1_000L)
        assertEquals(mapOf("a" to 1_000L), committed.ranks)
        // 会话后来被大量更新：非提交路径（C5）不冻结新 rank
        val later = insertNewSessions(committed, listOf(entry("a", 5_000_000L)))
        assertEquals(mapOf("a" to 1_000L), later.ranks)
        val day = 86_400_000L
        // 档位只看冻结 rank 与当前时刻（nowMs 现取）：空闲时间到了单向移动
        assertEquals(WorkspaceTier.RECENT, workspaceTier(later.ranks.getValue("a"), 1_000L + 3_600_000L))
        assertEquals(WorkspaceTier.DORMANT_7D, workspaceTier(later.ranks.getValue("a"), 1_000L + 8 * day))
    }

    /** 11. 搜索按相关度（标题命中优先）排，且不写回稳定顺序（搜索前后 ids 相同）。 */
    @Test
    fun searchRelevanceOrderDoesNotWriteBack() {
        val state = prev(listOf("a", "b"), mapOf("a" to 900L, "b" to 1_000L))
        val before = state.ids
        assertEquals(0, searchRelevance("rust 入门", "……", "/w", "rust 入门", "rust"))
        assertEquals(1, searchRelevance("标题", "讲 rust 的正文", "/w", null, "rust"))
        assertEquals(2, searchRelevance("标题", "正文", "/work/rust", null, "rust"))
        assertNull(searchRelevance("标题", "正文", "/work", null, "rust"))
        val ranked = listOf(
            "body" to searchRelevance("标题", "rust 正文", "/w", null, "rust"),
            "title" to searchRelevance("rust 标题", "正文", "/w", null, "rust"),
        ).sortedBy { it.second }
        assertEquals(listOf("title", "body"), ranked.map { it.first })
        assertEquals(before, state.ids)
    }

    /** 12. 确定性：同毫秒平手按 id 字典序，连排两次结果一致。 */
    @Test
    fun sameMillisecondTiesAreDeterministic() {
        val sessions = listOf(entry("c", 1_000L), entry("a", 1_000L), entry("b", 1_000L))
        val first = insertNewSessions(SessionOrderState(), sessions)
        val second = insertNewSessions(SessionOrderState(), sessions.reversed())
        assertEquals(listOf("a", "b", "c"), first.ids)
        assertEquals(first.ids, second.ids)
    }
}
