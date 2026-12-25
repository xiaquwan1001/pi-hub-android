package dev.pi.hub

/**
 * 工作区自定义分组（PLAN workspace-groups-r1，INTERACTION-SPEC X19）：纯 Kotlin、无 Android 依赖，
 * 与 web `pi-hub-web/workspace-groups.js` 逐条同口径（离线单测 `WorkspaceGroupsTest`）。
 *
 * 存储形状（本地 prefs `workspaceGroups`，JSON 串）：
 * `{"version":1,"groups":[{"id":"g1","name":"工作","paths":["/abs/a"]}]}`（有序）。
 * 不变量：id 唯一且非空；同一 canonical 工作区路径至多属于一个分组；坏值归一化不崩、不丢路径。
 */

const val ALL_GROUP_TAB = "__all__"
const val UNGROUPED_GROUP_TAB = "__ungrouped__"

data class WorkspaceGroupEntry(
    val id: String,
    val name: String,
    val paths: List<String>,
)

private fun cleanGroupName(raw: String?): String = raw?.trim().orEmpty()
private fun cleanGroupId(raw: String?): String = raw?.trim().orEmpty()

/**
 * 归一化分组表（幂等）：坏元素丢弃、重复 id 丢弃（保首次）、跨组重复路径保留首次出现的组、
 * 路径经 [normalizeCwd] 归一且组内去重。
 */
internal fun normalizeWorkspaceGroups(raw: List<WorkspaceGroupEntry>?): List<WorkspaceGroupEntry> {
    if (raw == null) return emptyList()
    val seenIds = HashSet<String>()
    val claimed = HashSet<String>()
    val out = ArrayList<WorkspaceGroupEntry>()
    for (item in raw) {
        val id = cleanGroupId(item.id)
        if (id.isEmpty() || !seenIds.add(id)) continue
        val name = cleanGroupName(item.name).ifEmpty { id }
        val paths = ArrayList<String>()
        for (p in item.paths) {
            val path = normalizeCwd(p)
            if (path.isEmpty() || claimed.contains(path) || paths.contains(path)) continue
            paths.add(path)
        }
        for (path in paths) claimed.add(path)
        out.add(WorkspaceGroupEntry(id, name, paths))
    }
    return out
}

/** 解析 prefs 里的 JSON 串：坏值/缺失 → 空表（不崩、不清别人的数据）。 */
internal fun parseWorkspaceGroups(raw: String?): List<WorkspaceGroupEntry> {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return emptyList()
    val parsed = runCatching { MiniJson(text).parseRootGroups() }.getOrNull() ?: return emptyList()
    return normalizeWorkspaceGroups(parsed)
}

/** [normalizeWorkspaceGroups] 的逆：写成 `{"version":1,"groups":[...]}`（与 web 同形状）。 */
internal fun serializeWorkspaceGroups(groups: List<WorkspaceGroupEntry>): String {
    val norm = normalizeWorkspaceGroups(groups)
    val sb = StringBuilder(64 + norm.size * 48)
    sb.append("{\"version\":1,\"groups\":[")
    norm.forEachIndexed { index, group ->
        if (index > 0) sb.append(',')
        sb.append("{\"id\":").append(jsonString(group.id))
            .append(",\"name\":").append(jsonString(group.name))
            .append(",\"paths\":[").append(group.paths.joinToString(",") { jsonString(it) }).append("]}")
    }
    sb.append("]}")
    return sb.toString()
}

// JSON 字符串字面量转义（原私有 jsonString）已收敛到 JsonText.kt：jsonString。

/** 该工作区路径所属分组 id；未归属 / 空路径 → `""`。 */
internal fun groupOfWorkspace(groups: List<WorkspaceGroupEntry>, rawPath: String?): String {
    val path = normalizeCwd(rawPath)
    if (path.isEmpty()) return ""
    for (group in normalizeWorkspaceGroups(groups)) {
        if (group.paths.contains(path)) return group.id
    }
    return ""
}

/**
 * 工作区是否属于某 tab 的可见集合（默认 / UNGROUPED / 自定义组 id）。
 * 默认 tab 只收未归属任何自定义分组的工作区：已归属分组的工作区从默认列表摘掉。
 */
internal fun workspaceInGroupTab(groups: List<WorkspaceGroupEntry>, tabId: String, rawPath: String?): Boolean {
    val id = groupOfWorkspace(groups, rawPath)
    if (tabId == ALL_GROUP_TAB || tabId == UNGROUPED_GROUP_TAB) return id.isEmpty()
    return id == tabId
}

/**
 * 把工作区移到指定分组（幂等；`targetGroupId == ""` = 移出到未分组）。
 * 先剥旧组再加新组；目标组不存在时等同移出；空路径不改表。
 */
internal fun moveWorkspaceToGroup(
    groups: List<WorkspaceGroupEntry>,
    rawPath: String?,
    targetGroupId: String?,
): List<WorkspaceGroupEntry> {
    val path = normalizeCwd(rawPath)
    val base = normalizeWorkspaceGroups(groups)
    if (path.isEmpty()) return base
    val target = cleanGroupId(targetGroupId)
    val exists = target.isNotEmpty() && base.any { it.id == target }
    val stripped = base.map { WorkspaceGroupEntry(it.id, it.name, it.paths.filter { p -> p != path }) }
    if (!exists) return stripped
    return stripped.map { group ->
        if (group.id == target) group.copy(paths = group.paths + path) else group
    }
}

/**
 * 批量把工作区移到指定分组（与 web `moveWorkspacesToGroup` 同名同义；D9 / web-group-ux-r2）：
 * 幂等、批量剥旧组、组内去重、`targetGroupId == ""` 或目标不存在 = 移出到未分组。
 * 空路径丢弃、不保留顺序以外的副作用。
 */
internal fun moveWorkspacesToGroup(
    groups: List<WorkspaceGroupEntry>,
    rawPaths: List<String?>?,
    targetGroupId: String?,
): List<WorkspaceGroupEntry> {
    val base = normalizeWorkspaceGroups(groups)
    val picked = cleanGroupPaths(rawPaths)
    if (picked.isEmpty()) return base
    val pickedSet = picked.toSet()
    val target = cleanGroupId(targetGroupId)
    val exists = target.isNotEmpty() && base.any { it.id == target }
    val stripped = base.map { group ->
        WorkspaceGroupEntry(group.id, group.name, group.paths.filterNot { it in pickedSet })
    }
    if (!exists) return stripped
    return stripped.map { group ->
        if (group.id == target) {
            group.copy(paths = group.paths + picked.filterNot { it in group.paths })
        } else {
            group
        }
    }
}

private fun nextGroupId(groups: List<WorkspaceGroupEntry>): String {
    val used = groups.map { it.id }.toSet()
    var max = 0
    for (g in groups) {
        val m = Regex("^g(\\d+)$").matchEntire(g.id)
        if (m != null) max = maxOf(max, m.groupValues[1].toInt())
    }
    var n = max + 1
    while (used.contains("g$n")) n += 1
    return "g$n"
}

/** 新建分组（空名忽略；追加到末尾）。无 paths 的旧签名保留，委托 [createWorkspaceGroupWithPaths]。 */
internal fun createWorkspaceGroup(groups: List<WorkspaceGroupEntry>, name: String?): List<WorkspaceGroupEntry> =
    createWorkspaceGroupWithPaths(groups, name, emptyList())

/** 所选目录归一化 + 去重（保选择顺序），空/坏值丢弃（web `normalizeWorkspacePath` 同口径）。 */
internal fun cleanGroupPaths(rawPaths: List<String?>?): List<String> {
    if (rawPaths == null) return emptyList()
    val out = ArrayList<String>()
    for (raw in rawPaths) {
        val path = normalizeCwd(raw)
        if (path.isEmpty() || out.contains(path)) continue
        out.add(path)
    }
    return out
}

/**
 * N4（user-todo-20261220-r2 X49）：新建分组并直接带所选目录作为分组工作区。
 * 空名忽略（返回归一的原表）；路径归一 + 去重保选择顺序 + 从旧组剥除（「一个工作区至多属一组」不变量）。
 */
internal fun createWorkspaceGroupWithPaths(
    groups: List<WorkspaceGroupEntry>,
    name: String?,
    rawPaths: List<String?>?,
): List<WorkspaceGroupEntry> {
    val base = normalizeWorkspaceGroups(groups)
    val clean = cleanGroupName(name)
    if (clean.isEmpty()) return base
    val picked = cleanGroupPaths(rawPaths)
    val pickedSet = picked.toSet()
    val stripped = base.map { group ->
        WorkspaceGroupEntry(group.id, group.name, group.paths.filterNot { it in pickedSet })
    }
    return stripped + WorkspaceGroupEntry(nextGroupId(stripped), clean, picked)
}

/** 新建后新增的那一个分组 id（`before` → `after`）；没有新增 → `""`（供 UI 切到新组 tab，D-N4-1）。 */
internal fun newGroupIdSince(
    before: List<WorkspaceGroupEntry>,
    after: List<WorkspaceGroupEntry>,
): String {
    val old = normalizeWorkspaceGroups(before).map { it.id }.toSet()
    return normalizeWorkspaceGroups(after).firstOrNull { it.id !in old }?.id.orEmpty()
}

/** 登记本地工作区：原列表（归一去重）保序 + 追加 [rawPaths]（归一去重），坏值丢弃。 */
internal fun localWorkspacesWithAdded(local: List<String?>?, rawPaths: List<String?>?): List<String> {
    val out = ArrayList<String>()
    for (list in listOf(local, rawPaths)) {
        if (list == null) continue
        for (raw in list) {
            val path = normalizeCwd(raw)
            if (path.isEmpty() || out.contains(path)) continue
            out.add(path)
        }
    }
    return out
}

/** 重命名分组（空名 / 不存在不改表）。 */
internal fun renameWorkspaceGroup(groups: List<WorkspaceGroupEntry>, id: String?, name: String?): List<WorkspaceGroupEntry> {
    val base = normalizeWorkspaceGroups(groups)
    val clean = cleanGroupName(name)
    val target = cleanGroupId(id)
    if (clean.isEmpty() || target.isEmpty()) return base
    return base.map { if (it.id == target) it.copy(name = clean) else it }
}

/** 删除分组（其路径回到未分组；不存在的 id 不改表）。 */
internal fun deleteWorkspaceGroup(groups: List<WorkspaceGroupEntry>, id: String?): List<WorkspaceGroupEntry> {
    val base = normalizeWorkspaceGroups(groups)
    val target = cleanGroupId(id)
    if (target.isEmpty()) return base
    return base.filter { it.id != target }
}

/** 调整分组顺序（`delta` = -1 上移 / +1 下移；越界 / 不存在原样返回）。 */
internal fun moveWorkspaceGroup(groups: List<WorkspaceGroupEntry>, id: String?, delta: Int): List<WorkspaceGroupEntry> {
    val base = normalizeWorkspaceGroups(groups)
    val target = cleanGroupId(id)
    val step = when {
        delta < 0 -> -1
        delta > 0 -> 1
        else -> 0
    }
    val from = base.indexOfFirst { it.id == target }
    if (from < 0 || step == 0) return base
    val to = from + step
    if (to !in base.indices) return base
    val out = base.toMutableList()
    val item = out.removeAt(from)
    out.add(to, item)
    return out
}

/**
 * 分组切换条的 tab id 列表（有序）：未分组（虚拟 tab，内部值 ALL_GROUP_TAB）→ 自定义组（按序）。
 * 不显示单独的「未分组」chip：未归属工作区只在虚拟 tab 里（web-group-ux-r1；D6 统一文案「未分组」）。
 * `workspacePaths` 参数保留兼容（不再参与 tab 生成）。
 */
internal fun workspaceGroupTabs(groups: List<WorkspaceGroupEntry>, workspacePaths: List<String>): List<String> {
    val base = normalizeWorkspaceGroups(groups)
    val tabs = ArrayList<String>()
    tabs.add(ALL_GROUP_TAB)
    base.forEach { tabs.add(it.id) }
    return tabs
}

/** 当前活跃工作区所在 tab id（用于对应 chip 指示点）；未归属/空路径 → `""`。 */
internal fun activeWorkspaceGroupTab(groups: List<WorkspaceGroupEntry>, rawPath: String?): String {
    val path = normalizeCwd(rawPath)
    if (path.isEmpty()) return ""
    return groupOfWorkspace(groups, path)
}

/** 选中 tab 是否仍有效（组被删 / 旧「未分组」值 / 坏值 ⇒ 回落 ALL）。 */
internal fun resolveGroupTab(groups: List<WorkspaceGroupEntry>, tabId: String?): String {
    if (tabId == ALL_GROUP_TAB) return ALL_GROUP_TAB
    if (tabId == UNGROUPED_GROUP_TAB) return ALL_GROUP_TAB
    val base = normalizeWorkspaceGroups(groups)
    return if (base.any { it.id == tabId }) tabId!! else ALL_GROUP_TAB
}

/** 已有自定义组气泡菜单动作 id（android-group-menu R2；web-group-ux-r2 D3 统一顺序）。 */
const val GROUP_MENU_RENAME = "rename"
const val GROUP_MENU_MOVE_UP = "move-up"
const val GROUP_MENU_MOVE_DOWN = "move-down"
const val GROUP_MENU_ADD_WORKSPACES = "add-workspaces"
const val GROUP_MENU_DELETE = "delete"

/** 菜单项：[enabled] = false 时置灰且不响应（边界：首项禁用上移、末项禁用下移）。 */
data class WorkspaceGroupMenuAction(val id: String, val enabled: Boolean)

/**
 * 已有分组气泡菜单项表（唯一有序动作表）：重命名 → 上移 → 下移 → 添加工作区… → 删除。
 * 首项禁用上移、末项禁用下移；单组全禁用；越界索引也不放宽边界。删除仍二次确认（UI 层）。
 */
internal fun workspaceGroupMenuActions(index: Int, total: Int): List<WorkspaceGroupMenuAction> {
    val inRange = index >= 0 && index < total
    return listOf(
        WorkspaceGroupMenuAction(GROUP_MENU_RENAME, true),
        WorkspaceGroupMenuAction(GROUP_MENU_MOVE_UP, inRange && index > 0),
        WorkspaceGroupMenuAction(GROUP_MENU_MOVE_DOWN, inRange && index < total - 1),
        WorkspaceGroupMenuAction(GROUP_MENU_ADD_WORKSPACES, true),
        WorkspaceGroupMenuAction(GROUP_MENU_DELETE, true),
    )
}

/** 气泡内联重命名提交判据：trim 后空名 ⇒ null（不提交）；否则返回去空白后的新名。 */
internal fun groupRenameSubmission(raw: String?): String? {
    val clean = raw?.trim().orEmpty()
    return clean.ifEmpty { null }
}

// ---------- 最小 JSON 扫描器（不引 Android JSON 桩：JVM 单测里其是桩） ----------

private class MiniJson(private val s: String) {
    private var i = 0

    private fun ws() {
        while (i < s.length && s[i].isWhitespace()) i++
    }

    private fun fail(): Nothing = throw IllegalArgumentException("bad workspaceGroups json at $i")

    private fun expect(ch: Char) {
        ws()
        if (i >= s.length || s[i] != ch) fail()
        i++
    }

    private fun parseString(): String {
        ws()
        if (i >= s.length || s[i] != '"') fail()
        i++
        val sb = StringBuilder()
        while (i < s.length) {
            val c = s[i]
            if (c == '"') {
                i++
                return sb.toString()
            }
            if (c != '\\') {
                sb.append(c)
                i++
                continue
            }
            i++
            if (i >= s.length) fail()
            when (val esc = s[i]) {
                '"', '\\', '/' -> sb.append(esc)
                'n' -> sb.append('\n')
                'r' -> sb.append('\r')
                't' -> sb.append('\t')
                'b' -> sb.append('\b')
                'f' -> sb.append('\u000C')
                'u' -> {
                    if (i + 4 >= s.length) fail()
                    val code = s.substring(i + 1, i + 5).toIntOrNull(16) ?: fail()
                    sb.append(code.toChar())
                    i += 4
                }
                else -> fail()
            }
            i++
        }
        fail()
    }

    private fun skipValue() {
        ws()
        if (i >= s.length) fail()
        when (val c = s[i]) {
            '"' -> { parseString(); return }
            '{' -> {
                i++
                ws()
                if (i < s.length && s[i] == '}') { i++; return }
                while (true) {
                    parseString()
                    expect(':')
                    skipValue()
                    ws()
                    if (i < s.length && s[i] == ',') { i++; continue }
                    expect('}')
                    return
                }
            }
            '[' -> {
                i++
                ws()
                if (i < s.length && s[i] == ']') { i++; return }
                while (true) {
                    skipValue()
                    ws()
                    if (i < s.length && s[i] == ',') { i++; continue }
                    expect(']')
                    return
                }
            }
            else -> {
                // 数字 / true / false / null：吃到分隔符
                if (c == '-' || c.isDigit() || c.isLetter()) {
                    while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '.' || s[i] == '-' || s[i] == '+')) i++
                    return
                }
                fail()
            }
        }
    }

    private fun parsePaths(): List<String> {
        expect('[')
        val out = ArrayList<String>()
        ws()
        if (i < s.length && s[i] == ']') { i++; return out }
        while (true) {
            out.add(parseString())
            ws()
            if (i < s.length && s[i] == ',') { i++; continue }
            expect(']')
            return out
        }
    }

    private fun parseGroup(): WorkspaceGroupEntry? {
        expect('{')
        var id = ""
        var name = ""
        var paths: List<String> = emptyList()
        ws()
        if (i < s.length && s[i] == '}') { i++; return null }
        while (true) {
            val key = parseString()
            expect(':')
            when (key) {
                "id" -> id = parseString()
                "name" -> name = parseString()
                "paths" -> paths = parsePaths()
                else -> skipValue()
            }
            ws()
            if (i < s.length && s[i] == ',') { i++; continue }
            expect('}')
            return WorkspaceGroupEntry(id, name, paths)
        }
    }

    private fun parseGroupsArray(): List<WorkspaceGroupEntry> {
        expect('[')
        val out = ArrayList<WorkspaceGroupEntry>()
        ws()
        if (i < s.length && s[i] == ']') { i++; return out }
        while (true) {
            ws()
            if (i < s.length && s[i] == 'n') { skipValue() } else parseGroup()?.let { out.add(it) }
            ws()
            if (i < s.length && s[i] == ',') { i++; continue }
            expect(']')
            return out
        }
    }

    fun parseRootGroups(): List<WorkspaceGroupEntry> {
        ws()
        if (i < s.length && s[i] == '[') return parseGroupsArray()
        expect('{')
        var groups: List<WorkspaceGroupEntry> = emptyList()
        ws()
        if (i < s.length && s[i] == '}') { i++; return groups }
        while (true) {
            val key = parseString()
            expect(':')
            if (key == "groups") groups = parseGroupsArray() else skipValue()
            ws()
            if (i < s.length && s[i] == ',') { i++; continue }
            expect('}')
            ws()
            if (i < s.length) fail() // 尾随垃圾
            return groups
        }
    }
}
