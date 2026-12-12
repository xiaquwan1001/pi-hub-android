package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 工作区排序三档（PLAN ui-r18 §1，纯函数 `WorkspaceSort.kt`，无 Android 依赖）。
 *
 * 判据必须与网页 `web/model.js#sortWorkspaceGroups` 逐字同口径（跨端规范 X7）：
 * 最近活跃 / 客户端交互 / 工作区体积；未分类固定最后；坏值回落 interaction。
 */
class WorkspaceSortTest {

    private fun item(
        path: String,
        lastUsedMs: Long = 0L,
        sessionCount: Int = 0,
        interactionIndex: Int? = null,
        previousIndex: Int = Int.MAX_VALUE,
    ) = WorkspaceSortInput(path, lastUsedMs, sessionCount, interactionIndex, previousIndex)

    /** 1. 循环顺序固定：recent → interaction → size → recent。 */
    @Test
    fun cycleOrderIsFixed() {
        assertEquals(
            listOf(
                WorkspaceSortMode.RECENT,
                WorkspaceSortMode.INTERACTION,
                WorkspaceSortMode.SIZE,
            ),
            WORKSPACE_SORT_CYCLE,
        )
        assertEquals(WorkspaceSortMode.INTERACTION, nextWorkspaceSortMode(WorkspaceSortMode.RECENT))
        assertEquals(WorkspaceSortMode.SIZE, nextWorkspaceSortMode(WorkspaceSortMode.INTERACTION))
        assertEquals(WorkspaceSortMode.RECENT, nextWorkspaceSortMode(WorkspaceSortMode.SIZE))
    }

    /** 2. 坏值 / 空 / 大小写脏值都回落默认（interaction），不抛。 */
    @Test
    fun badPersistedValueFallsBackToInteraction() {
        assertEquals(WorkspaceSortMode.INTERACTION, workspaceSortModeOf(null))
        assertEquals(WorkspaceSortMode.INTERACTION, workspaceSortModeOf(""))
        assertEquals(WorkspaceSortMode.INTERACTION, workspaceSortModeOf("bogus"))
        assertEquals(WorkspaceSortMode.INTERACTION, workspaceSortModeOf("  "))
        assertEquals(WorkspaceSortMode.RECENT, workspaceSortModeOf("RECENT"))
        assertEquals(WorkspaceSortMode.SIZE, workspaceSortModeOf(" size "))
    }

    /** 3. RECENT：lastUsedMs 降序；同值按上一版相对位置。 */
    @Test
    fun recentSortsByLastUsedDescending() {
        val items = listOf(
            item("/a", lastUsedMs = 100L, previousIndex = 0),
            item("/b", lastUsedMs = 300L, previousIndex = 1),
            item("/c", lastUsedMs = 200L, previousIndex = 2),
        )
        assertEquals(listOf("/b", "/c", "/a"), orderWorkspacePaths(WorkspaceSortMode.RECENT, items))
    }

    /** 4. RECENT 同毫秒：上一版相对位置为准（新组不插队）。 */
    @Test
    fun recentTiesKeepPreviousOrder() {
        val items = listOf(
            item("/a", lastUsedMs = 100L, previousIndex = 2),
            item("/b", lastUsedMs = 100L, previousIndex = 0),
            item("/new", lastUsedMs = 100L),
        )
        assertEquals(
            listOf("/b", "/a", "/new"),
            orderWorkspacePaths(WorkspaceSortMode.RECENT, items),
        )
    }

    /** 5. INTERACTION：交互顺序（activeCwd 在最前由调用方算好）优先，没交互过的按上一版。 */
    @Test
    fun interactionFollowsInteractionOrderThenPrevious() {
        val items = listOf(
            item("/idle", previousIndex = 0),
            item("/active", interactionIndex = 0, previousIndex = 1),
            item("/second", interactionIndex = 1, previousIndex = 2),
        )
        assertEquals(
            listOf("/active", "/second", "/idle"),
            orderWorkspacePaths(WorkspaceSortMode.INTERACTION, items),
        )
    }

    /** 6. INTERACTION：新组（既无交互、也不在上一版）按字典序接在尾部。 */
    @Test
    fun interactionNewGroupsGoLastInLexicalOrder() {
        val items = listOf(
            item("/z-new"),
            item("/old", previousIndex = 0),
            item("/a-new"),
        )
        assertEquals(
            listOf("/old", "/a-new", "/z-new"),
            orderWorkspacePaths(WorkspaceSortMode.INTERACTION, items),
        )
    }

    /** 7. SIZE：会话数降序，不看时间。 */
    @Test
    fun sizeSortsBySessionCountDescending() {
        val items = listOf(
            item("/small", lastUsedMs = 900L, sessionCount = 2),
            item("/big", lastUsedMs = 100L, sessionCount = 40),
            item("/mid", lastUsedMs = 500L, sessionCount = 9),
        )
        assertEquals(listOf("/big", "/mid", "/small"), orderWorkspacePaths(WorkspaceSortMode.SIZE, items))
    }

    /** 8. SIZE 同数量：lastUsedMs 降序 → path 升序（确定性）。 */
    @Test
    fun sizeTiesUseLastUsedThenPath() {
        val items = listOf(
            item("/b", lastUsedMs = 100L, sessionCount = 5),
            item("/a", lastUsedMs = 100L, sessionCount = 5),
            item("/c", lastUsedMs = 900L, sessionCount = 5),
        )
        assertEquals(listOf("/c", "/a", "/b"), orderWorkspacePaths(WorkspaceSortMode.SIZE, items))
    }

    /** 9. 未分类（空 path）三档都固定最后。 */
    @Test
    fun unclassifiedIsAlwaysLast() {
        val items = listOf(
            item("", lastUsedMs = 9_999L, sessionCount = 99, previousIndex = 0),
            item("/a", lastUsedMs = 1L, sessionCount = 1, previousIndex = 1),
        )
        for (mode in WORKSPACE_SORT_CYCLE) {
            assertEquals("mode=$mode", listOf("/a", ""), orderWorkspacePaths(mode, items))
        }
    }

    /** 10. 同一输入两次调用顺序一致（确定性）；输入列表顺序不影响结果。 */
    @Test
    fun deterministicRegardlessOfInputOrder() {
        val items = listOf(
            item("/a", lastUsedMs = 200L, sessionCount = 3, interactionIndex = 2, previousIndex = 0),
            item("/b", lastUsedMs = 200L, sessionCount = 3, interactionIndex = 1, previousIndex = 1),
            item("/c", lastUsedMs = 200L, sessionCount = 3, interactionIndex = 0, previousIndex = 2),
        )
        for (mode in WORKSPACE_SORT_CYCLE) {
            val first = orderWorkspacePaths(mode, items)
            assertEquals(first, orderWorkspacePaths(mode, items))
            assertEquals(first, orderWorkspacePaths(mode, items.reversed()))
        }
    }

    /** 11. 空列表不炸。 */
    @Test
    fun emptyInputReturnsEmpty() {
        for (mode in WORKSPACE_SORT_CYCLE) {
            assertEquals(emptyList<String>(), orderWorkspacePaths(mode, emptyList()))
        }
    }

    /** 12. 按钮无障碍文案 = 「排序：<label>」，三档各不相同且含中文标签。 */
    @Test
    fun labelIsSingleSource() {
        assertEquals("排序：最近活跃", workspaceSortLabel(WorkspaceSortMode.RECENT))
        assertEquals("排序：客户端交互", workspaceSortLabel(WorkspaceSortMode.INTERACTION))
        assertEquals("排序：工作区体积", workspaceSortLabel(WorkspaceSortMode.SIZE))
        assertNotEquals(
            WorkspaceSortMode.RECENT.id,
            WorkspaceSortMode.INTERACTION.id,
        )
    }

    /** 13. 持久化 id 与枚举一一对应（prefs 存的是 id，不是 label）。 */
    @Test
    fun persistedIdsRoundTrip() {
        WORKSPACE_SORT_CYCLE.forEach { mode ->
            assertEquals(mode, workspaceSortModeOf(mode.id))
            assertEquals(DEFAULT_WORKSPACE_SORT, WorkspaceSortMode.INTERACTION.id)
        }
    }
}
