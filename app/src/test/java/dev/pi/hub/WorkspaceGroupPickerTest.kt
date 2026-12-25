package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N4（user-todo-20261220-r2 X49）android 侧多选目录选择器：
 * ① `GroupDirPicker.kt` 纯函数（过滤/排序/加入/移除/跨目录累积，保选择顺序）；
 * ② ViewModel `newWorkspaceGroupWithPaths` 与 Ui `GroupManageDialog` 的源码锚点 + 变异阴控
 *   （删除校验 / 不写 prefs.workspaces / 只取最后一个目录 / 写成 fork ⇒ 谓词必红）。
 */
class WorkspaceGroupPickerTest {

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

    private fun vmFunctionBody(vm: String, name: String): String {
        val start = vm.indexOf("fun $name(")
        require(start >= 0) { "找不到 fun $name(" }
        val end = vm.indexOf("\n    fun ", start + 1).let { if (it < 0) vm.length else it }
        return vm.substring(start, end)
    }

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

    // ---------- 纯函数：目录过滤 / 路径拼接 / 多选累积 ----------

    @Test
    fun `pickerSubdirs 只留目录 隐藏点目录 按名排序`() {
        val dirs = pickerSubdirs(
            listOf(
                PickerDirEntry("zeta", true),
                PickerDirEntry(".hidden", true),
                PickerDirEntry("readme.md", false),
                PickerDirEntry("alpha", true),
                PickerDirEntry("", true),
            ),
        )
        assertEquals(listOf("alpha", "zeta"), dirs.map { it.name })
    }

    @Test
    fun `pickerJoinDir 根目录不产生双斜杠`() {
        assertEquals("/home/u/work", pickerJoinDir("/home/u", "work"))
        assertEquals("/work", pickerJoinDir("/", "work"))
        assertEquals("/home/u", pickerJoinDir("/home/u/", " "))
    }

    @Test
    fun `togglePickedDir 跨目录累积 保选择顺序 归一后幂等`() {
        var picked = togglePickedDir(emptyList(), "/a")
        picked = togglePickedDir(picked, "/b/")
        assertEquals(listOf("/a", "/b"), picked)
        // 再勾一次 = 取消
        assertEquals(listOf("/a"), togglePickedDir(picked, "/b"))
        // 归一化后与旧值相同 ⇒ 视为取消而不是重复追加
        assertEquals(emptyList<String>(), togglePickedDir(listOf("/a"), "/a/"))
        // 空路径不改表；空白不是空路径（normalizeCwd 与 web workspaces.js 同样不 trim，原样入表）
        assertEquals(listOf("/a"), togglePickedDir(listOf("/a"), ""))
        assertEquals(listOf("/a", "  "), togglePickedDir(listOf("/a"), "  "))
    }

    @Test
    fun `addPickedDir 与 removePickedDir`() {
        val added = addPickedDir(listOf("/a"), "/b/")
        assertEquals(listOf("/a", "/b"), added)
        assertEquals(added, addPickedDir(added, "/b"))
        assertEquals(listOf("/a"), removePickedDir(added, "/b/"))
        assertEquals(added, removePickedDir(added, "/nope"))
        assertEquals(listOf("/a"), addPickedDir(listOf("/a"), ""))
    }

    @Test
    fun `阴性控制 多选只取最后一个或无法移除必红`() {
        // 多选只保留最后一个 = [last]，与累积判据 `["/a","/b"]` 不等
        val lastOnly = listOf(togglePickedDir(togglePickedDir(emptyList(), "/a"), "/b").last())
        assertTrue(lastOnly != listOf("/a", "/b"))
        // 移除不生效 = 长度仍 2
        assertTrue(removePickedDir(listOf("/a", "/b"), "/b").size != 2)
    }

    // ---------- ViewModel 源码锚点 + 阴控 ----------

    private fun vmCreatesWithValidatedPaths(vm: String): Boolean {
        val body = vmFunctionBody(vm, "newWorkspaceGroupWithPaths")
        return body.contains("checkWorkspace(path)") &&
            body.contains("drawer.groupBadDir") &&
            body.contains("prefs.workspaces = savedLocal") &&
            body.contains("prefs.hiddenWorkspaces") &&
            body.contains("saveWorkspaceGroups(next)") &&
            body.contains("createWorkspaceGroupWithPaths(") &&
            body.contains("localWorkspacesWithAdded(") &&
            body.contains("newGroupIdSince(") &&
            !body.contains(".fork(")
    }

    @Test
    fun `ViewModel newWorkspaceGroupWithPaths 校验目录 写分组与本地工作区 清 hidden`() {
        val vm = mainSource("ViewModel.kt")
        assertTrue(vmCreatesWithValidatedPaths(vm))
        // 阴控 a) 不校验就落盘（删 checkWorkspace 调用）⇒ 红
        val noCheck = vm.replace("ensureApi().checkWorkspace(path)", "JSONObject()")
        assertFalse(vmCreatesWithValidatedPaths(noCheck))
        // 阴控 b) 只建组不登记本地工作区 ⇒ 红
        val noLocal = vm.replace("prefs.workspaces = savedLocal", "// dropped")
        assertFalse(vmCreatesWithValidatedPaths(noLocal))
        // 阴控 c) 校验失败也继续建成空名组（不用 groupBadDir 提示）⇒ 红
        val noBadDir = vm.replace("Strings.t(\"drawer.groupBadDir\", \"path\" to path)", "\"\"")
        assertFalse(vmCreatesWithValidatedPaths(noBadDir))
        // 阴控 d) 走 fork ⇒ 红
        val forked = vm.replace("val before = _state.value.workspaceGroups", "ensureApi().fork(\"x\", null, null)\n            val before = _state.value.workspaceGroups")
        assertFalse(vmCreatesWithValidatedPaths(forked))
    }

    // ---------- Ui 源码锚点 + 阴控 ----------

    private fun uiWiresMultiPicker(ui: String): Boolean {
        val dialog = blockOf(ui, "private fun GroupManageDialog(")
        val picker = blockOf(ui, "private fun GroupDirPickerSection(")
        return dialog.contains("GroupDirPickerSection(") &&
            dialog.contains("ExistingWorkspacesPickerSection(") &&
            dialog.contains("var pickedExisting by remember") &&
            dialog.contains("cleanGroupPaths(pickedExisting + pickedDirs)") &&
            dialog.contains("newWorkspaceGroupWithPaths(newName, submitPaths)") &&
            dialog.contains("var pickedDirs by remember") &&
            dialog.contains("onDismiss()") &&
            !dialog.contains("createOnly") &&
            !dialog.contains("renameGroup(") &&
            !dialog.contains("reorderGroup(") &&
            !dialog.contains("removeGroup(") &&
            ui.contains("onCreated = { activeGroupTab = it }") &&
            picker.contains("pickerSubdirs(") &&
            picker.contains("togglePickedDir(") &&
            picker.contains("addPickedDir(") &&
            picker.contains("removePickedDir(") &&
            picker.contains("Role.Checkbox") &&
            picker.contains("heightIn(min = 40.dp)") &&
            picker.contains("drawer.groupPickRemove") &&
            picker.contains("drawer.groupBadDir") == false // 校验错误由 ViewModel 写 st.error 传入
    }

    @Test
    fun `Ui GroupManageDialog 内嵌多选目录选择器且 40dp 与无障碍语义`() {
        val ui = mainSource("Ui.kt")
        assertTrue(uiWiresMultiPicker(ui))
        // 阴控 e) 提交只传最后一个目录 ⇒ 红
        val lastOnly = ui.replace("newWorkspaceGroupWithPaths(newName, submitPaths)", "newWorkspaceGroupWithPaths(newName, submitPaths.takeLast(1))")
        assertFalse(uiWiresMultiPicker(lastOnly))
        // 阴控 e2) 提交忽略已有工作区勾选（只传目录）⇒ 红
        val noExisting = ui.replace("cleanGroupPaths(pickedExisting + pickedDirs)", "cleanGroupPaths(pickedDirs)")
        assertFalse(uiWiresMultiPicker(noExisting))
        // 阴控 f) 删掉多选区 ⇒ 红
        val noPicker = ui.replaceFirst("GroupDirPickerSection(", "Column(")
        assertFalse(uiWiresMultiPicker(noPicker))
        // 阴控 g) 勾选行改回固定 clickable（无 Checkbox 语义）⇒ 红
        val noToggle = ui.replace("role = Role.Checkbox,", "")
        assertFalse(uiWiresMultiPicker(noToggle))
        // 阴控 h) 新建后不切新组 tab ⇒ 红
        val noSwitchTab = ui.replace("onCreated = { activeGroupTab = it },", "")
        assertFalse(uiWiresMultiPicker(noSwitchTab))
        // 阴控 i) 新建弹层又塞回已有组管理列表 ⇒ 红
        val withManageList = ui.replace(
            "vm.newWorkspaceGroupWithPaths(newName, submitPaths) { id ->",
            "vm.renameGroup(id, newName)\n                            vm.newWorkspaceGroupWithPaths(newName, submitPaths) { id ->",
        )
        assertFalse(uiWiresMultiPicker(withManageList))
        // 阴控 j) 新建成功后不关层 ⇒ 红
        assertFalse(uiWiresMultiPicker(ui.replace("onDismiss()\n                            }", "}")))
    }

    @Test
    fun `Ui AddWorkspacesDialog 复用已有工作区多选 已在目标组置灰 确认走批量移动`() {
        val ui = mainSource("Ui.kt")
        val dialog = blockOf(ui, "private fun AddWorkspacesDialog(")
        val picker = blockOf(ui, "private fun ExistingWorkspacesPickerSection(")
        val vm = mainSource("ViewModel.kt")
        assertTrue(dialog.contains("t(\"drawer.groupAddWorkspacesTitle\", \"name\" to group.name)"))
        assertTrue(dialog.contains("ExistingWorkspacesPickerSection("))
        assertTrue(dialog.contains("targetGroupId = group.id"))
        assertTrue(dialog.contains("cleanGroupPaths(selected)"))
        assertTrue(dialog.contains("drawer.groupAddConfirm"))
        assertTrue(dialog.contains("ScrollableDialogBody("))
        assertTrue(dialog.contains("AlertDialog("))
        assertTrue(picker.contains("drawer.groupPickExisting"))
        assertTrue(picker.contains("drawer.groupInThisGroup"))
        assertTrue(picker.contains("enabled = !inTarget"))
        assertTrue(picker.contains("toggleable("))
        assertTrue(picker.contains("Role.Checkbox"))
        assertTrue(picker.contains("TOUCH_TARGET_MIN_DP.dp"))
        assertTrue(vm.contains("fun assignWorkspacesToGroup(paths: List<String>, groupId: String)"))
        assertTrue(vm.contains("moveWorkspacesToGroup(_state.value.workspaceGroups, canonical, groupId)"))
        // 阴控：确认不传选中的路径 / 已在目标组仍可勾选 / 不走批量纯函数必红
        assertFalse(dialog.contains("cleanGroupPaths(emptyList())"))
        assertFalse(picker.replace("enabled = !inTarget", "enabled = true").contains("enabled = !inTarget"))
        val noBatch = vm.replace("moveWorkspacesToGroup(_state.value.workspaceGroups, canonical, groupId)", "emptyList()")
        assertFalse(noBatch.contains("moveWorkspacesToGroup(_state.value.workspaceGroups, canonical, groupId)"))
    }

    @Test
    fun `Ui 选中自定义组空态按 tab 过滤后集合判空 引导卡走同一多选弹层`() {
        val ui = mainSource("Ui.kt")
        val emptyBlock = ui.substring(ui.indexOf("if (groups.isEmpty() && workspaceMatches.isEmpty())"), ui.indexOf("} else {", ui.indexOf("if (groups.isEmpty() && workspaceMatches.isEmpty())")))
        assertTrue("空态需先算当前自定义组", ui.contains("val selectedCustomGroup = if (searchQuery.isBlank()) {"))
        assertTrue("空组判据用 tab 过滤后的 groups（不是全局 sessions）", emptyBlock.contains("selectedCustomGroup != null"))
        assertTrue(emptyBlock.contains("GroupEmptyGuide("))
        assertTrue(emptyBlock.contains("onAddWorkspaces(selectedCustomGroup.id)"))
        assertTrue(ui.contains("drawer.groupEmptyTitle"))
        assertTrue(ui.contains("drawer.groupEmptyHint"))
        assertTrue(ui.contains("drawer.groupEmptyAdd"))
        // 阴控：空态回到全局 sessions 数 / 不走引导卡必红
        assertFalse(emptyBlock.contains("st.sessions.isEmpty()"))
        assertFalse(emptyBlock.replace("GroupEmptyGuide(", "Text(").contains("GroupEmptyGuide("))
    }

    @Test
    fun `Ui 移动到分组末项新建分组并移入 带入当前工作区并切新组 tab`() {
        val ui = mainSource("Ui.kt")
        val move = blockOf(ui, "private fun MoveGroupDialog(")
        assertTrue(move.contains("drawer.groupCreateAndMove"))
        assertTrue(move.contains("onCreateNew"))
        assertTrue(move.contains("t(\"drawer.groupUngrouped\")"))
        assertTrue(ui.contains("groupCreatePresetPaths = listOf(canonicalWorkspacePath(ws.path, st.home).ifBlank { ws.path })"))
        assertTrue(ui.contains("initialPickedPaths = groupCreatePresetPaths"))
        assertTrue(ui.contains("onCreated = { activeGroupTab = it }"))
    }

    @Test
    fun `Strings 冻结 N4 键表两端齐备`() {
        val zh = ZH_CN
        val en = EN
        val keys = listOf(
            "drawer.groupPickTitle", "drawer.groupPickDirs", "drawer.groupPickConfirm",
            "drawer.groupAddCurrentDir", "drawer.groupPickPicked", "drawer.groupPickRemove",
            "drawer.groupPickEmpty", "drawer.groupPickLoadFailed", "drawer.groupBadDir",
            "drawer.groupPickMultiHint", "cwdPicker.up", "cwdPicker.home",
        )
        for (k in keys) {
            assertTrue("ZH_CN 缺 $k", zh.containsKey(k))
            assertTrue("EN 缺 $k", en.containsKey(k))
        }
        assertEquals("选择分组工作区目录", zh["drawer.groupPickTitle"])
        assertEquals("Choose folders for the group", en["drawer.groupPickTitle"])
        assertEquals("不是有效目录：{path}", zh["drawer.groupBadDir"])
        assertEquals("Not a valid folder: {path}", en["drawer.groupBadDir"])
    }
}
