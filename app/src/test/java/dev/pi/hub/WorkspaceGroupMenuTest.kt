package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * android-group-menu R2（user-todo-20261222-r2）：
 * ① `WorkspaceGroups.kt` 纯函数：长按菜单 4 项顺序 / 边界禁用 / 内联重命名空名不提交 + 长按 400ms 触发；
 * ② `Ui.kt` 源码锚点正控：分组气泡长按弹锚定菜单、单击只选中、重命名走气泡内联编辑、
 *    新建分组弹层只剩新建表单（无已有组管理列表）、删除二次确认仍在；
 * ③ 阴控：改回单击开管理弹层 / 重命名弹窗 / 新建弹层带已有组列表 / 菜单边界放宽 ⇒ 谓词必红。
 */
class WorkspaceGroupMenuTest {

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

    private fun mainSource(name: String): String =
        repoFile("app/src/main/java/dev/pi/hub/$name").readText()

    private fun blockOf(source: String, needle: String): String {
        val start = source.indexOf(needle)
        require(start >= 0) { "找不到 $needle" }
        var i = start
        while (i < source.length && source[i] != '(') i++
        var paren = 0
        while (i < source.length) {
            when (source[i]) {
                '(' -> paren++
                ')' -> paren--
                '{' -> if (paren == 0) break
            }
            i++
        }
        require(i < source.length) { "$needle 找不到函数体 `{`" }
        var depth = 0
        var j = i
        while (j < source.length) {
            when (source[j]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(start, j + 1)
                }
            }
            j++
        }
        error("$needle 的块没闭合")
    }

    // ---------- 纯函数：菜单项顺序 / 边界 ----------

    private fun menuShape(index: Int, total: Int): List<Pair<String, Boolean>> =
        workspaceGroupMenuActions(index, total).map { it.id to it.enabled }

    @Test
    fun `workspaceGroupMenuActions 顺序 重命名 上移 下移 添加工作区 删除`() {
        val items = workspaceGroupMenuActions(index = 1, total = 3)
        assertEquals(
            listOf(
                WorkspaceGroupMenuAction(GROUP_MENU_RENAME, true),
                WorkspaceGroupMenuAction(GROUP_MENU_MOVE_UP, true),
                WorkspaceGroupMenuAction(GROUP_MENU_MOVE_DOWN, true),
                WorkspaceGroupMenuAction(GROUP_MENU_ADD_WORKSPACES, true),
                WorkspaceGroupMenuAction(GROUP_MENU_DELETE, true),
            ),
            items,
        )
        assertEquals(listOf("rename", "move-up", "move-down", "add-workspaces", "delete"), items.map { it.id })
    }

    @Test
    fun `workspaceGroupMenuActions 边界 首项禁用上移 末项禁用下移 单组全禁用`() {
        assertEquals(
            listOf(
                GROUP_MENU_RENAME to true,
                GROUP_MENU_MOVE_UP to false,
                GROUP_MENU_MOVE_DOWN to true,
                GROUP_MENU_ADD_WORKSPACES to true,
                GROUP_MENU_DELETE to true,
            ),
            menuShape(0, 3),
        )
        assertEquals(
            listOf(
                GROUP_MENU_RENAME to true,
                GROUP_MENU_MOVE_UP to true,
                GROUP_MENU_MOVE_DOWN to false,
                GROUP_MENU_ADD_WORKSPACES to true,
                GROUP_MENU_DELETE to true,
            ),
            menuShape(2, 3),
        )
        assertEquals(
            listOf(
                GROUP_MENU_RENAME to true,
                GROUP_MENU_MOVE_UP to false,
                GROUP_MENU_MOVE_DOWN to false,
                GROUP_MENU_ADD_WORKSPACES to true,
                GROUP_MENU_DELETE to true,
            ),
            menuShape(0, 1),
        )
        // 越界索引也不放宽边界
        assertEquals(
            listOf(
                GROUP_MENU_RENAME to true,
                GROUP_MENU_MOVE_UP to false,
                GROUP_MENU_MOVE_DOWN to false,
                GROUP_MENU_ADD_WORKSPACES to true,
                GROUP_MENU_DELETE to true,
            ),
            menuShape(3, 3),
        )
    }

    @Test
    fun `阴性控制 菜单顺序颠倒或边界放宽必红`() {
        val good = menuShape(1, 3)
        val reordered = listOf(
            GROUP_MENU_RENAME to true,
            GROUP_MENU_MOVE_DOWN to true,
            GROUP_MENU_MOVE_UP to true,
            GROUP_MENU_ADD_WORKSPACES to true,
            GROUP_MENU_DELETE to true,
        )
        assertFalse("顺序颠倒的坏实现必须与判据不等", reordered == good)
        val badFirstUp = menuShape(0, 3).toMutableList().also { it[1] = GROUP_MENU_MOVE_UP to true }
        assertFalse("首项上移放宽必须被边界判据抓红", badFirstUp == menuShape(0, 3))
        val badLastDown = menuShape(2, 3).toMutableList().also { it[2] = GROUP_MENU_MOVE_DOWN to true }
        assertFalse("末项下移放宽必须被边界判据抓红", badLastDown == menuShape(2, 3))
        // 长按触发阈值：400ms 触发、399ms 不触发
        assertTrue(rowMenuTrigger(400, 400))
        assertFalse(rowMenuTrigger(399, 400))
        assertTrue(rowMenuTrigger(450))
        assertFalse(rowMenuTrigger(399))
    }

    // ---------- 纯函数：内联重命名提交 ----------

    @Test
    fun `groupRenameSubmission 空名不提交 去首尾空白`() {
        assertEquals("工作", groupRenameSubmission("  工作  "))
        assertEquals("New", groupRenameSubmission("New"))
        assertEquals(null, groupRenameSubmission(""))
        assertEquals(null, groupRenameSubmission("   "))
        assertEquals(null, groupRenameSubmission(null))
    }

    @Test
    fun `阴性控制 空名当有效提交必红`() {
        // 坏实现（trim 后原样返回 ""）会被判红；好实现返回 null
        assertFalse("空名不得当有效提交结果", groupRenameSubmission("   ") == "")
        assertFalse("空串不得当有效提交结果", groupRenameSubmission("") == "")
        assertTrue(groupRenameSubmission("   ") == null)
    }

    // ---------- Ui 源码锚点 + 阴控 ----------

    private fun uiWiresGroupMenu(row: String, field: String, dialog: String): Boolean =
        row.contains("combinedClickable(") &&
            row.contains("rowMenuTrigger(android.os.SystemClock.uptimeMillis() - press.downAt)") &&
            row.contains("ActionSheet(") &&
            row.contains("workspaceGroupMenuActions(") &&
            row.contains("GROUP_MENU_ADD_WORKSPACES -> SheetAction(t(\"drawer.groupAddWorkspacesMenu\"))") &&
            row.contains("onClick = { onSelect(id) }") &&
            row.contains("drawer.groupManageNamed") &&
            row.contains("drawer.groupCreateChip") &&
            row.contains("WorkspaceGroupInlineRenameField(") &&
            row.contains("groupRenameSubmission(name)") &&
            row.contains("onRenameGroup(") &&
            row.contains("onReorderGroup(") &&
            row.contains("onDeleteGroup(") &&
            row.contains("pendingDeleteId") &&
            row.contains("ui.groupDeleteConfirm") &&
            row.contains("AlertDialog(") &&
            !row.contains("onManage()") &&
            !row.contains("GroupManageDialog(") &&
            field.contains("BasicTextField(") &&
            field.contains("KeyboardOptions(imeAction = ImeAction.Done)") &&
            field.contains("Key.Escape") &&
            field.contains("Key.Enter") &&
            field.contains("onCancel()") &&
            field.contains("TextFieldValue(initial, TextRange(0, initial.length))") &&
            dialog.contains("GroupDirPickerSection(") &&
            dialog.contains("ExistingWorkspacesPickerSection(") &&
            dialog.contains("var pickedExisting by remember") &&
            dialog.contains("cleanGroupPaths(pickedExisting + pickedDirs)") &&
            dialog.contains("newWorkspaceGroupWithPaths(newName, submitPaths)") &&
            dialog.contains("onDismiss()") &&
            !dialog.contains("createOnly") &&
            !dialog.contains("renameGroup(") &&
            !dialog.contains("reorderGroup(") &&
            !dialog.contains("removeGroup(") &&
            !dialog.contains("st.workspaceGroups.forEach")

    @Test
    fun `Ui 源码锚点 分组气泡长按锚定菜单 单击只选中 内联重命名`() {
        val ui = mainSource("Ui.kt")
        val row = blockOf(ui, "private fun WorkspaceGroupTabsRow(")
        val field = blockOf(ui, "private fun WorkspaceGroupInlineRenameField(")
        val dialog = blockOf(ui, "private fun GroupManageDialog(")
        assertTrue(uiWiresGroupMenu(row, field, dialog))
    }

    @Test
    fun `Ui 源码锚点 新建分组弹层只剩新建表单且无已有组管理列表`() {
        val ui = mainSource("Ui.kt")
        val dialog = blockOf(ui, "private fun GroupManageDialog(")
        assertTrue(dialog.contains("t(\"drawer.groupCreate\")"))
        assertTrue(dialog.contains("GroupDirPickerSection("))
        assertTrue(dialog.contains("ExistingWorkspacesPickerSection("))
        assertTrue(dialog.contains("cleanGroupPaths(pickedExisting + pickedDirs)"))
        assertTrue(dialog.contains("newWorkspaceGroupWithPaths(newName, submitPaths)"))
        assertTrue(dialog.contains("onDismiss()"))
        assertFalse(dialog.contains("drawer.groupManage"))
        assertFalse("新建弹层不得再含已有组管理", dialog.contains("st.workspaceGroups"))
        assertFalse("新建弹层不得再含重命名", dialog.contains("renameGroup("))
        assertFalse("新建弹层不得再含上移下移", dialog.contains("reorderGroup("))
        assertFalse("新建弹层不得再含删除", dialog.contains("removeGroup("))
    }

    @Test
    fun `阴性控制 单击开管理弹层或重命名弹窗或新建弹层带管理列表必红`() {
        val ui = mainSource("Ui.kt")
        val row = blockOf(ui, "private fun WorkspaceGroupTabsRow(")
        val field = blockOf(ui, "private fun WorkspaceGroupInlineRenameField(")
        val dialog = blockOf(ui, "private fun GroupManageDialog(")
        assertTrue(uiWiresGroupMenu(row, field, dialog))
        // a) 单击当前组又开管理弹层
        val backToManage = row.replace(
            "onClick = { onSelect(id) }",
            "onClick = { if (id == current) onManage() else onSelect(id) }",
        )
        assertFalse(uiWiresGroupMenu(backToManage, field, dialog))
        // b) 长按入口退回普通 clickable
        assertFalse(uiWiresGroupMenu(row.replace("combinedClickable(", "clickable("), field, dialog))
        // c) 菜单不再是锚定 ActionSheet（改成中心 Dialog）
        assertFalse(uiWiresGroupMenu(row.replace("ActionSheet(", "Dialog("), field, dialog))
        // d) 重命名退回中心对话框 / 去掉 Esc 取消 / 取消掉内联输入
        assertFalse(uiWiresGroupMenu(row.replace("WorkspaceGroupInlineRenameField(", "GroupRenameDialog("), field, dialog))
        assertFalse(uiWiresGroupMenu(row, field.replace("Key.Escape", "Key.Enter"), dialog))
        assertFalse(uiWiresGroupMenu(row, field.replace("BasicTextField(", "Text("), dialog))
        // e) 新建弹层塞回已有组管理列表
        assertFalse("新建弹层塞回已有组管理列表必须红", uiWiresGroupMenu(row, field, dialog + "\nvm.renameGroup(group.id, group.name)"))
        // e2) 忽略已有工作区勾选（只交目录）⇒ 必红
        val ignoreExisting = dialog.replace("cleanGroupPaths(pickedExisting + pickedDirs)", "cleanGroupPaths(pickedDirs)")
        assertFalse("新建分组提交忽略已有勾选必须红", uiWiresGroupMenu(row, field, ignoreExisting))
        // e3) 去掉选中态 ⋯ 可见入口 ⇒ 必红
        assertFalse("去掉选中态管理入口必须红", uiWiresGroupMenu(row.replace("drawer.groupManageNamed", ""), field, dialog))
        // e4) 分组菜单漏「添加工作区…」映射 ⇒ 必红
        assertFalse(
            "分组菜单漏添加工作区项必须红",
            uiWiresGroupMenu(row.replace("GROUP_MENU_ADD_WORKSPACES -> SheetAction(t(\"drawer.groupAddWorkspacesMenu\"))", ""), field, dialog),
        )
        // f) 新建弹层用回 createOnly 分支 / 不关层
        assertFalse(uiWiresGroupMenu(row, field, dialog.replace("onDismiss()", "if (createOnly) onDismiss()")))
        // g) 新建弹层回到完整管理模式（遍历已有组删除）
        assertFalse(uiWiresGroupMenu(row, field, dialog + "\nst.workspaceGroups.forEach { group -> vm.removeGroup(group.id) }"))
    }

    // ---------- 接线 / 文案 ----------

    @Test
    fun `MainScreen 接线 重命名 上移下移 删除落到 ViewModel 且不再有旧管理弹层入口`() {
        val ui = mainSource("Ui.kt")
        assertTrue(ui.contains("onRenameGroup = { id, name -> vm.renameGroup(id, name) }"))
        assertTrue(ui.contains("onReorderGroup = { id, delta -> vm.reorderGroup(id, delta) }"))
        assertTrue(ui.contains("onDeleteGroup = { id -> vm.removeGroup(id) }"))
        assertTrue(ui.contains("onCreateGroup = {"))
        assertTrue(ui.contains("onAddWorkspaces = { groupId -> addWorkspacesGroupId = groupId }"))
        assertTrue(ui.contains("AddWorkspacesDialog("))
        assertTrue(ui.contains("vm.assignWorkspacesToGroup(paths, targetGroup.id)"))
        assertFalse(ui.contains("onOpenGroupManage"))
        assertFalse(ui.contains("groupManageCreateOnly"))
        assertFalse(ui.contains("createOnly = groupManageCreateOnly"))
    }

    @Test
    fun `Strings 双表补齐长按菜单与内联重命名文案且菜单四键齐备`() {
        val zh = ZH_CN
        val en = EN
        val keys = listOf(
            "drawer.groupLongPressMenu",
            "drawer.groupRenameField",
            "drawer.groupRename",
            "drawer.groupMoveUp",
            "drawer.groupMoveDown",
            "drawer.groupDelete",
            "ui.groupDeleteConfirm",
            "drawer.groupCreateChip",
            "drawer.groupManageNamed",
            "drawer.groupAddWorkspaces",
            "drawer.groupAddWorkspacesMenu",
            "drawer.groupAddWorkspacesTitle",
            "drawer.groupAddWorkspacesHint",
            "drawer.groupPickExisting",
            "drawer.groupPickFromDisk",
            "drawer.groupPickExistingEmpty",
            "drawer.groupInThisGroup",
            "drawer.groupCurrentGroup",
            "drawer.groupAddConfirm",
            "drawer.groupCreateConfirm",
            "drawer.groupAddedCount",
            "drawer.groupEmptyTitle",
            "drawer.groupEmptyHint",
            "drawer.groupEmptyAdd",
            "drawer.groupCreateAndMove",
            "drawer.groupRemoveAction",
            "drawer.groupRemoveDone",
        )
        for (k in keys) {
            assertTrue("ZH_CN 缺 $k", zh.containsKey(k))
            assertTrue("EN 缺 $k", en.containsKey(k))
        }
        assertEquals("分组「{name}」，长按可管理", zh["drawer.groupLongPressMenu"])
        assertEquals("Group \"{name}\"; long-press to manage", en["drawer.groupLongPressMenu"])
        assertEquals("编辑分组名称：{name}", zh["drawer.groupRenameField"])
        assertEquals("Edit group name: {name}", en["drawer.groupRenameField"])
        // D6：虚拟 tab 与移动弹层未归属目标统一「未分组」/Ungrouped
        assertEquals("未分组", zh["drawer.groupAll"])
        assertEquals("Ungrouped", en["drawer.groupAll"])
        assertEquals("未分组", zh["drawer.groupUngrouped"])
        assertEquals("Ungrouped", en["drawer.groupUngrouped"])
        assertEquals("＋ 新建分组", zh["drawer.groupCreateChip"])
        assertEquals("+ New group", en["drawer.groupCreateChip"])
    }
}
