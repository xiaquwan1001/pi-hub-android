package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * mobile-ux-r1 契约 A + 契约 B（android lane L-A）：
 * - 工作区 inactive：抽屉折叠段「已标记不活跃（N）」默认收起 / 搜索展开 / 普通分组不重复出现；
 * - 打开 inactive 工作区会话前自动复活（[inactiveWorkspacePathOf]）；标记后 activeCwd 回落；
 * - 契约 B：I-5「收起本轮」pill 落点 left × center（源码断言，防槽位漂移）。
 */
class WorkspaceInactiveTest {

    private val home = "/home/me"

    private fun session(id: String, cwd: String = "/w/a") = SessionItem(
        id = id,
        name = id,
        preview = null,
        cwd = cwd,
        model = null,
        updatedAt = "2026-12-01T00:00:00Z",
        createdAt = "2026-12-01T00:00:00Z",
        live = false,
        status = null,
    )

    private fun ws(path: String, inactive: Boolean = false) =
        Workspace(path = path, name = path.substringAfterLast('/'), inactive = inactive)

    private fun group(path: String, count: Int = 1, inactive: Boolean = false) = WorkspaceGroup(
        workspace = ws(path, inactive),
        sessions = (1..count).map { session("$path-$it", path) },
        rankMs = 0L,
    )

    private fun rows(
        groups: List<WorkspaceGroup>,
        pinned: List<WorkspaceGroup> = emptyList(),
        recent: List<WorkspaceGroup> = emptyList(),
        dormant: List<Pair<WorkspaceTier, List<WorkspaceGroup>>> = emptyList(),
        expandedTiers: Collection<String> = emptyList(),
        searching: Boolean = false,
        workspaceMatches: List<Workspace> = emptyList(),
        inactiveExpanded: Boolean = false,
    ) = drawerRows(
        searching = searching,
        workspaceMatches = workspaceMatches,
        pinnedGroups = pinned,
        recentGroups = recent,
        dormantSections = dormant,
        orderedGroups = groups,
        expandedTiers = expandedTiers,
        collapsedPaths = emptySet(),
        pinnedSessionIds = emptyList(),
        pinnedWorkspacePaths = emptyList(),
        activeCwd = "",
        searchBlank = !searching,
        inactiveExpanded = inactiveExpanded,
    )

    // ---------- 数据源：只信服务端 inactive，旧服务端缺字段 = false ----------

    @Test
    fun `旧服务端缺 inactive 字段时为 false 且不隐藏任何工作区`() {
        val old = ServerWorkspace("/w/old", "old", sessions = 2, live = 0, lastUsedMs = 0L)
        assertFalse(old.inactive)
        assertTrue(inactiveWorkspacePaths(listOf(old), home).isEmpty())
    }

    @Test
    fun `服务端 inactive 路径按 canonical 归一（~ 与绝对路径同组）`() {
        val server = listOf(
            ServerWorkspace("~/work", "work", 1, 0, 0L, inactive = true),
            ServerWorkspace("/home/me/plain", "plain", 1, 0, 0L, inactive = false),
        )
        assertEquals(setOf("/home/me/work"), inactiveWorkspacePaths(server, home))
    }

    // ---------- 自动复活判定 / activeCwd 回落 ----------

    @Test
    fun `打开已标记工作区的会话前返回需要复活的路径`() {
        val workspaces = listOf(ws("/home/me/work", inactive = true), ws("/home/me/other"))
        assertEquals("/home/me/work", inactiveWorkspacePathOf(workspaces, emptyList(), "~/work", home))
        assertNull(inactiveWorkspacePathOf(workspaces, emptyList(), "/home/me/other", home))
        assertNull(inactiveWorkspacePathOf(workspaces, emptyList(), null, home))
        assertNull(inactiveWorkspacePathOf(workspaces, emptyList(), "  ", home))
    }

    @Test
    fun `服务端汇总只有 inactive 时也能识别（workspaces 列表尚未合并）`() {
        val server = listOf(ServerWorkspace("/home/me/work", "work", 1, 0, 0L, inactive = true))
        assertEquals("/home/me/work", inactiveWorkspacePathOf(emptyList(), server, "/home/me/work", home))
    }

    @Test
    fun `标记不活跃后 activeCwd 回落到别的目录`() {
        val workspaces = listOf(
            ws("/home/me/work", inactive = true),
            ws("/home/me/other"),
        )
        assertEquals("/home/me/other", inactiveCwdFallback("/home/me/work", workspaces, "/home/me/work", home))
        assertEquals("/home/me/default", inactiveCwdFallback("/home/me/default", workspaces, "/home/me/work", home))
        assertEquals("", inactiveCwdFallback("", listOf(ws("/home/me/work", inactive = true)), "/home/me/work", home))
    }

    // ---------- 抽屉折叠段：默认收起 / 展开 / 搜索展开 ----------

    @Test
    fun `inactive 工作区收进折叠段且普通分组里不再出现`() {
        val inactive = group("/w/zzz", count = 2, inactive = true)
        val active = group("/w/aaa", count = 1)
        val out = rows(
            groups = listOf(active, inactive),
            pinned = listOf(inactive),
            recent = listOf(active, inactive),
            dormant = listOf(WorkspaceTier.DORMANT_7D to listOf(inactive)),
        )
        // 默认收起：只看到折叠段头，普通段也没有它
        val head = out.filterIsInstance<DrawerRow.InactiveHead>().single()
        assertEquals(1, head.count)
        assertFalse(head.expanded)
        assertTrue(out.none { it is DrawerRow.WorkspaceHead && it.workspace.path == "/w/zzz" })
        assertTrue(out.any { it is DrawerRow.WorkspaceHead && it.workspace.path == "/w/aaa" })
        // 其余档位头里也不应再计入 inactive 组（dormant 只剩空 ⇒ 不出现档位头）
        assertTrue(out.none { it is DrawerRow.TierHead })
    }

    @Test
    fun `inactive 段展开后出现工作区头与会话行`() {
        val inactive = group("/w/zzz", count = 2, inactive = true)
        val out = rows(groups = listOf(inactive), recent = listOf(inactive), inactiveExpanded = true)
        val head = out.filterIsInstance<DrawerRow.InactiveHead>().single()
        assertTrue(head.expanded)
        assertTrue(out.any { it is DrawerRow.WorkspaceHead && it.workspace.path == "/w/zzz" })
        assertEquals(2, out.count { it is DrawerRow.SessionLine })
    }

    @Test
    fun `搜索非空时 inactive 段自动展开且可搜到`() {
        val inactive = group("/w/zzz", count = 1, inactive = true)
        val active = group("/w/aaa", count = 1)
        val out = rows(
            groups = listOf(active, inactive),
            recent = listOf(active, inactive),
            searching = true,
            workspaceMatches = listOf(active.workspace),
            inactiveExpanded = false,
        )
        val head = out.filterIsInstance<DrawerRow.InactiveHead>().single()
        assertTrue("搜索非空时 inactive 段必须展开", head.expanded)
        assertTrue(out.any { it is DrawerRow.WorkspaceHead && it.workspace.path == "/w/zzz" })
        // 搜索命中的 inactive 工作区也出现在「工作区」结果里（可被搜到）
        val hitOut = rows(
            groups = listOf(inactive),
            recent = listOf(inactive),
            searching = true,
            workspaceMatches = listOf(inactive.workspace),
        )
        assertTrue(hitOut.any { it is DrawerRow.WorkspaceHit && it.workspace.path == "/w/zzz" })
    }

    @Test
    fun `搜索命中的 inactive 工作区不重复画（结果行 + 组头只留一个）`() {
        val inactive = group("/w/zzz", count = 1, inactive = true)
        val out = rows(
            groups = listOf(inactive),
            recent = listOf(inactive),
            searching = true,
            workspaceMatches = listOf(inactive.workspace),
        )
        assertTrue(out.any { it is DrawerRow.WorkspaceHit && it.workspace.path == "/w/zzz" })
        assertTrue(out.none { it is DrawerRow.WorkspaceHead && it.workspace.path == "/w/zzz" })
        assertTrue(out.none { it is DrawerRow.InactiveHead })
    }

    // ---------- 源码断言（与 check-ui #91/#92 同锚点） ----------

    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (candidate in listOf(rel, rel.removePrefix("app/"))) {
                val f = File(d, candidate)
                if (f.isFile) return f
            }
            dir = d.parentFile
        }
        error("找不到 $rel（工作目录=${File("").absolutePath}）")
    }

    private fun uiSource(): String = repoFile("app/src/main/java/dev/pi/hub/Ui.kt").readText()
    private fun vmSource(): String = repoFile("app/src/main/java/dev/pi/hub/ViewModel.kt").readText()
    private fun apiSource(): String = repoFile("app/src/main/java/dev/pi/hub/Api.kt").readText()

    @Test
    fun `契约 A 源码锚点：Api 读 inactive 且有 POST 路由，VM 有标记动作`() {
        val api = apiSource()
        assertTrue(api.contains("w.optBoolean(\"inactive\", false)"))
        assertTrue(api.contains("req(ProtocolPaths.path(\"workspaces-inactive\"), \"POST\""))
        assertTrue(api.contains("fun setWorkspaceInactive("))
        val vm = vmSource()
        assertTrue(vm.contains("fun setWorkspaceInactive("))
        assertTrue(vm.contains("ensureApi().setWorkspaceInactive("))
        assertNotNull(Regex("""refreshServerWorkspaces\(force = true\)""").find(vm))
    }

    @Test
    fun `契约 A 源码锚点：Ui 有折叠段标题与菜单两项文案`() {
        val ui = uiSource()
        // i18n：文案走键表（`ui.markedInactiveCount` / `ui.markInactive` / `ui.unmarkInactive`），
        // 中文基准在 ZH_CN 表里逐字仍在。
        assertTrue(ui.contains("ui.markedInactiveCount"))
        assertTrue(ui.contains("ui.markInactive"))
        assertTrue(ui.contains("ui.unmarkInactive"))
        assertTrue(ZH_CN.getValue("ui.markedInactiveCount").contains("已标记不活跃"))
        assertTrue(ZH_CN.getValue("ui.markInactive") == "标记为不活跃")
        assertTrue(ZH_CN.getValue("ui.unmarkInactive") == "取消不活跃标记")
        assertTrue(ui.contains("DrawerRow.InactiveHead"))
    }

    @Test
    fun `契约 B 源码锚点：I-5 pill 在 CenterStart 且不在 BottomStart，标记仍在`() {
        val ui = uiSource()
        val marker = ui.indexOf("// intent:I-5")
        assertTrue("intent:I-5 标记仍在", marker >= 0)
        val tail = ui.substring(marker)
        val end = tail.indexOf("Text(t(\"ui.collapseRun\")")
        assertTrue(end > 0)
        val pill = tail.substring(0, end)
        assertTrue("I-5 pill 应在 CenterStart", pill.contains(".align(Alignment.CenterStart)"))
        assertFalse("I-5 pill 不应还在 BottomStart", pill.contains("Alignment.BottomStart"))
        assertTrue(pill.contains("contentDescription = Strings.t(\"ui.collapseRunProcess\")"))
    }
}
