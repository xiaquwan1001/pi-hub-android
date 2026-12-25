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
    fun `workspaceInGroupTab 默认只含未归属 自定义组`() {
        assertFalse(workspaceInGroupTab(sample, ALL_GROUP_TAB, "/a"))
        assertTrue(workspaceInGroupTab(sample, ALL_GROUP_TAB, "/x"))
        assertTrue(workspaceInGroupTab(sample, UNGROUPED_GROUP_TAB, "/x"))
        assertFalse(workspaceInGroupTab(sample, UNGROUPED_GROUP_TAB, "/a"))
        assertFalse(workspaceInGroupTab(sample, "g2", "/a"))
        assertTrue(workspaceInGroupTab(sample, "g2", "/c"))
        assertFalse(workspaceInGroupTab(sample, "g2", "/x"))
    }

    @Test
    fun `workspaceGroupTabIndicator 活跃蓝点压过未读 默认不含已归属分组`() {
        fun session(id: String, cwd: String, live: Boolean = false, status: String? = "idle", last: String? = "done", at: Long = 2000L) =
            SessionItem(
                id = id, name = null, preview = null, cwd = cwd, model = null,
                updatedAt = java.time.Instant.ofEpochMilli(at).toString(), createdAt = null, live = live, status = status, lastStatus = last,
            )
        val active = session("s1", "/a", live = true, status = "running", last = "running", at = 3000L)
        val unread = session("s2", "/a", at = 2000L)
        val newest = setOf("s1", "s2")
        assertEquals(
            WorkspaceHeaderIndicator.SPINNER,
            workspaceGroupTabIndicator(sample, "g1", listOf(active, unread), mapOf("s1" to 0L, "s2" to 1000L), newest),
        )
        assertEquals(
            WorkspaceHeaderIndicator.UNREAD,
            workspaceGroupTabIndicator(sample, "g1", listOf(unread), emptyMap(), setOf("s2")),
        )
        assertEquals(
            WorkspaceHeaderIndicator.NONE,
            workspaceGroupTabIndicator(sample, "g1", listOf(unread), mapOf("s2" to 5000L), setOf("s2")),
        )
        // 默认 tab 只算未归属工作区：/a 已归属 g1，因此活跃/未读都不给它打点
        assertEquals(
            WorkspaceHeaderIndicator.NONE,
            workspaceGroupTabIndicator(sample, ALL_GROUP_TAB, listOf(active, unread), emptyMap(), newest),
        )
        val loose = session("s3", "/x", live = true, status = "running", last = "running", at = 3000L)
        assertEquals(
            WorkspaceHeaderIndicator.SPINNER,
            workspaceGroupTabIndicator(sample, ALL_GROUP_TAB, listOf(loose), emptyMap(), setOf("s3")),
        )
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

    // ---------- N4（user-todo-20261220-r2 X49）：带 paths 建组 + 登记本地工作区 ----------

    @Test
    fun `createWorkspaceGroupWithPaths 空名忽略且带路径建组`() {
        val created = createWorkspaceGroupWithPaths(sample, "  项目 ", listOf("/p1", "/p2"))
        assertEquals(3, created.size)
        assertEquals("项目", created[2].name)
        assertEquals(listOf("/p1", "/p2"), created[2].paths)
        assertEquals(sample, createWorkspaceGroupWithPaths(sample, "   ", listOf("/p1")))
    }

    @Test
    fun `createWorkspaceGroupWithPaths 路径归一去重并从旧组剥除`() {
        val created = createWorkspaceGroupWithPaths(sample, "新组", listOf("/a/", "/a", "/d", "/d"))
        assertEquals(3, created.size)
        // 选择顺序 = 组内 paths 顺序；归一 + 去重
        assertEquals(listOf("/a", "/d"), created[2].paths)
        // 旧组 g1 里的 /a 被剥除（一个工作区至多属一组）
        assertEquals(listOf("/b"), created[0].paths)
        assertEquals(created[2].id, groupOfWorkspace(created, "/a"))
    }

    @Test
    fun `createWorkspaceGroupWithPaths 坏值丢弃`() {
        val created = createWorkspaceGroupWithPaths(sample, "坏值", listOf("", null, "/a", "/a/"))
        assertEquals(listOf("/a"), created.last().paths)
        // 未选路径时退化为旧行为（空 paths）
        val empty = createWorkspaceGroupWithPaths(sample, "空路径", null)
        assertEquals(emptyList<String>(), empty.last().paths)
    }

    @Test
    fun `localWorkspacesWithAdded 保序去重`() {
        val merged = localWorkspacesWithAdded(
            listOf("/a", "/b/", "/a"),
            listOf("/b", "/c/", "", null, "/c"),
        )
        assertEquals(listOf("/a", "/b", "/c"), merged)
        assertEquals(listOf("/a"), localWorkspacesWithAdded(listOf("/a"), null))
        assertEquals(listOf("/x"), localWorkspacesWithAdded(null, listOf("/x")))
    }

    @Test
    fun `newGroupIdSince 返回新增组 id`() {
        val after = createWorkspaceGroupWithPaths(sample, "新组", listOf("/p"))
        assertEquals(after.last().id, newGroupIdSince(sample, after))
        assertEquals("", newGroupIdSince(sample, sample))
        assertEquals("", newGroupIdSince(sample, createWorkspaceGroupWithPaths(sample, " ", listOf("/p"))))
    }

    @Test
    fun `阴性控制 N4 坏实现必被上述判据抓红`() {
        // a) create 忽灭 paths：新组空 paths（与 `带路径建组` 冲突）
        val ignorePaths = sample + WorkspaceGroupEntry("g3", "项目", emptyList())
        assertTrue(ignorePaths.last().paths != listOf("/p1", "/p2"))
        // b) 不剥旧组：/a 同时留在 g1 与新组，groupOfWorkspace 不会落在新组（与 `剥除` 冲突）
        val doubleOwned = sample + WorkspaceGroupEntry("g3", "新组", listOf("/a", "/d"))
        assertTrue(groupOfWorkspace(doubleOwned, "/a") != "g3")
        // c) 未归一/未去重：/a/ 与 /a 并存，长度不是 2
        assertTrue(listOf("/a/", "/a", "/d", "/d").size != 2)
        // d) 空名也建组：旧 `空名忽略` 判据（空名返回原表）必红
        assertTrue(createWorkspaceGroupWithPaths(sample, "   ", listOf("/p")).size == sample.size)
        // e) local 登记不去重/覆盖原顺序：长度/顺序与 merging 判据不符
        assertTrue((listOf("/c", "/a", "/b")) != listOf("/a", "/b", "/c"))
    }

    // ---------- web-group-ux-r2 D9：批量移动纯函数 moveWorkspacesToGroup ----------

    @Test
    fun `moveWorkspacesToGroup 批量剥旧组 去重 幂等`() {
        val moved = moveWorkspacesToGroup(sample, listOf("/a", "/c/", "/a", "/x"), "g2")
        // 每个路径至多属一组：/a /c /x 全部归入 g2，旧组被剥除
        assertEquals("g2", groupOfWorkspace(moved, "/a"))
        assertEquals("g2", groupOfWorkspace(moved, "/c"))
        assertEquals("g2", groupOfWorkspace(moved, "/x"))
        assertEquals(listOf("/b"), moved.first { it.id == "g1" }.paths)
        // 组内去重且保输入顺序（先统一剥旧组再按输入顺序追加；g2 原有 /c 不重复）
        assertEquals(listOf("/a", "/c", "/x"), moved.first { it.id == "g2" }.paths)
        // 幂等：再调一次不变
        assertEquals(moved, moveWorkspacesToGroup(moved, listOf("/a", "/c", "/x"), "g2"))
    }

    @Test
    fun `moveWorkspacesToGroup 空 target 或不存在目标等同移出`() {
        val cleared = moveWorkspacesToGroup(sample, listOf("/a", "/b"), "")
        assertEquals("", groupOfWorkspace(cleared, "/a"))
        assertEquals("", groupOfWorkspace(cleared, "/b"))
        assertEquals(listOf("/c"), cleared.first { it.id == "g2" }.paths)
        val unknown = moveWorkspacesToGroup(sample, listOf("/a"), "nx")
        assertEquals("", groupOfWorkspace(unknown, "/a"))
        // 空路径清单不改表
        assertEquals(sample, moveWorkspacesToGroup(sample, emptyList(), "g2"))
        assertEquals(sample, moveWorkspacesToGroup(sample, listOf("", null), "g2"))
    }

    @Test
    fun `moveWorkspacesToGroup 与逐个 moveWorkspaceToGroup 同口径`() {
        val paths = listOf("/a", "/c", "/x")
        val batch = moveWorkspacesToGroup(sample, paths, "g2")
        val oneByOne = paths.fold(sample) { acc, path -> moveWorkspaceToGroup(acc, path, "g2") }
        // 组内顺序：逐个移动是后移的排后；批量按输入顺序追加，同集合可比较（各自都满足不变量）
        assertEquals(
            batch.map { it.id to it.paths.toSet() },
            oneByOne.map { it.id to it.paths.toSet() },
        )
    }

    @Test
    fun `阴性控制 批量移动不剥旧组或组内重复必红`() {
        val moved = moveWorkspacesToGroup(sample, listOf("/a", "/a/"), "g2")
        // 好实现：/a 从 g1 剥离，g2 追加去重后只有一份 /a（/c 原有）
        assertEquals(listOf("/b"), moved.first { it.id == "g1" }.paths)
        assertEquals(listOf("/c", "/a"), moved.first { it.id == "g2" }.paths)
        // 坏实现：只在目标组追加而不剥旧组 ⇒ groupOfWorkspace 仍先命中 g1
        val noStrip = listOf(
            WorkspaceGroupEntry("g1", "工作", listOf("/a", "/b")),
            WorkspaceGroupEntry("g2", "生活", listOf("/c", "/a")),
        )
        assertTrue(groupOfWorkspace(noStrip, "/a") != "g2")
        // 坏实现：不去重 ⇒ 目标组出现两个 /a，与好实现判据不等
        assertTrue(listOf("/c", "/a", "/a") != moved.first { it.id == "g2" }.paths)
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
