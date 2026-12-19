package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 工作区自定义分组（PLAN workspace-groups-r1，INTERACTION-SPEC X19）纯函数矩阵：
 * 归一化/坏值容错、移动（旧组剥离 + 幂等）、分组 CRUD/顺序、tab 过滤与持久化往返。
 */
class WorkspaceGroupsTest {

    private val sample = listOf(
        WorkspaceGroupEntry("g1", "工作", listOf("/a", "/b")),
        WorkspaceGroupEntry("g2", "生活", listOf("/c")),
    )

    @Test
    fun `parseWorkspaceGroups 坏值回空表`() {
        assertEquals(emptyList<WorkspaceGroupEntry>(), parseWorkspaceGroups(null))
        assertEquals(emptyList<WorkspaceGroupEntry>(), parseWorkspaceGroups("not json"))
        assertEquals(emptyList<WorkspaceGroupEntry>(), parseWorkspaceGroups(""))
        assertEquals(emptyList<WorkspaceGroupEntry>(), parseWorkspaceGroups("{\"version\":1}"))
    }

    @Test
    fun `normalizeWorkspaceGroups 坏元素丢弃且跨组路径保首次`() {
        val norm = normalizeWorkspaceGroups(
            listOf(
                WorkspaceGroupEntry("", "无名", listOf("/a")),
                WorkspaceGroupEntry("g1", " 工作 ", listOf("/a/", "/a", "/b")),
                WorkspaceGroupEntry("g1", "重复 id", listOf("/c")),
                WorkspaceGroupEntry("g2", "", listOf("/b", "/d")),
            ),
        )
        assertEquals(2, norm.size)
        assertEquals("工作", norm[0].name)
        assertEquals(listOf("/a", "/b"), norm[0].paths)
        assertEquals(listOf("/d"), norm[1].paths)
        assertEquals("g2", norm[1].name)
    }

    @Test
    fun `serialize 与 parse 往返一致`() {
        val text = serializeWorkspaceGroups(sample)
        assertEquals(sample, parseWorkspaceGroups(text))
        assertTrue(text.startsWith("{\"version\":1,\"groups\":["))
    }

    @Test
    fun `serialize 转义字符串且解析回来一致`() {
        val odd = listOf(WorkspaceGroupEntry("g1", "a\"b\\c\nd", listOf("/x y/z")))
        assertEquals(odd, parseWorkspaceGroups(serializeWorkspaceGroups(odd)))
    }

    @Test
    fun `groupOfWorkspace 命中与未归属`() {
        assertEquals("g1", groupOfWorkspace(sample, "/a"))
        assertEquals("g2", groupOfWorkspace(sample, "/c/"))
        assertEquals("", groupOfWorkspace(sample, "/x"))
        assertEquals("", groupOfWorkspace(sample, ""))
    }

    @Test
    fun `moveWorkspaceToGroup 剥离旧组且幂等`() {
        val moved = moveWorkspaceToGroup(sample, "/a", "g2")
        assertEquals("g2", groupOfWorkspace(moved, "/a"))
        assertFalse(moved[0].paths.contains("/a"))
        assertEquals(moved, moveWorkspaceToGroup(moved, "/a", "g2"))
    }

    @Test
    fun `moveWorkspaceToGroup 目标不存在等同移出`() {
        val moved = moveWorkspaceToGroup(sample, "/a", "nx")
        assertEquals("", groupOfWorkspace(moved, "/a"))
        assertEquals(sample, moveWorkspaceToGroup(sample, "", "g1"))
    }

    @Test
    fun `createWorkspaceGroup 追加且空名忽略`() {
        val created = createWorkspaceGroup(sample, "  生活2 ")
        assertEquals(3, created.size)
        assertEquals("生活2", created[2].name)
        assertFalse(created[2].id == "g1" || created[2].id == "g2")
        assertEquals(sample, createWorkspaceGroup(sample, "   "))
    }

    @Test
    fun `renameWorkspaceGroup 与 deleteWorkspaceGroup`() {
        assertEquals("新名", renameWorkspaceGroup(sample, "g1", "新名")[0].name)
        assertEquals(sample, renameWorkspaceGroup(sample, "g1", " "))
        val deleted = deleteWorkspaceGroup(sample, "g1")
        assertEquals("", groupOfWorkspace(deleted, "/a"))
        assertEquals(sample, deleteWorkspaceGroup(sample, "nx"))
    }

    @Test
    fun `moveWorkspaceGroup 上下移与边界`() {
        assertEquals("g1", moveWorkspaceGroup(sample, "g1", 1)[1].id)
        assertEquals("g2", moveWorkspaceGroup(sample, "g2", -1)[0].id)
        assertEquals(sample, moveWorkspaceGroup(sample, "g1", -1))
        assertEquals(sample, moveWorkspaceGroup(sample, "g2", 1))
    }

    @Test
    fun `workspaceInGroupTab 全部 自定义组 未归属只在全部`() {
        assertTrue(workspaceInGroupTab(sample, ALL_GROUP_TAB, "/a"))
        assertTrue(workspaceInGroupTab(sample, ALL_GROUP_TAB, "/x"))
        assertFalse(workspaceInGroupTab(sample, "g2", "/a"))
        assertTrue(workspaceInGroupTab(sample, "g2", "/c"))
        assertFalse(workspaceInGroupTab(sample, "g2", "/x"))
    }

    @Test
    fun `workspaceGroupTabs 只有全部与自定义组 无未分组`() {
        assertEquals(
            listOf(ALL_GROUP_TAB, "g1", "g2"),
            workspaceGroupTabs(sample, listOf("/a", "/c", "/x")),
        )
        assertEquals(
            listOf(ALL_GROUP_TAB),
            workspaceGroupTabs(emptyList(), listOf("/x")),
        )
        assertFalse(UNGROUPED_GROUP_TAB in workspaceGroupTabs(sample, listOf("/a", "/c", "/x")))
    }

    @Test
    fun `activeWorkspaceGroupTab 与 resolveGroupTab`() {
        assertEquals("g2", activeWorkspaceGroupTab(sample, "/c"))
        assertEquals("", activeWorkspaceGroupTab(sample, "/x"))
        assertEquals("", activeWorkspaceGroupTab(sample, ""))
        assertEquals("g1", resolveGroupTab(sample, "g1"))
        assertEquals(ALL_GROUP_TAB, resolveGroupTab(sample, "gone"))
        assertEquals(ALL_GROUP_TAB, resolveGroupTab(sample, UNGROUPED_GROUP_TAB))
    }

    @Test
    fun `阴性控制 坏实现必被上述判据抓红`() {
        // 对照：若移动只追加不剥旧组，groupOfWorkspace 会先命中 g1 而非 g2（与 `moveWorkspaceToGroup 剥离旧组` 冲突）。
        val bad = listOf(
            WorkspaceGroupEntry("g1", "工作", listOf("/a")),
            WorkspaceGroupEntry("g2", "生活", listOf("/a", "/c")),
        )
        assertTrue(groupOfWorkspace(bad, "/a") != "g2")
    }
}
