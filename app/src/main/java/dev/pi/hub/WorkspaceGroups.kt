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

private fun jsonString(value: String): String {
    val sb = StringBuilder(value.length + 2)
    sb.append('"')
    value.forEach { c ->
        when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c < ' ' -> sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> sb.append(c)
        }
    }
    sb.append('"')
    return sb.toString()
}

/** 该工作区路径所属分组 id；未归属 / 空路径 → `""`。 */
internal fun groupOfWorkspace(groups: List<WorkspaceGroupEntry>, rawPath: String?): String {
    val path = normalizeCwd(rawPath)
    if (path.isEmpty()) return ""
    for (group in normalizeWorkspaceGroups(groups)) {
        if (group.paths.contains(path)) return group.id
    }
    return ""
}

/** 工作区是否属于某 tab 的可见集合（ALL / UNGROUPED / 自定义组 id）。 */
internal fun workspaceInGroupTab(groups: List<WorkspaceGroupEntry>, tabId: String, rawPath: String?): Boolean {
    if (tabId == ALL_GROUP_TAB) return true
    val id = groupOfWorkspace(groups, rawPath)
    if (tabId == UNGROUPED_GROUP_TAB) return id.isEmpty()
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

/** 新建分组（空名忽略；追加到末尾）。 */
internal fun createWorkspaceGroup(groups: List<WorkspaceGroupEntry>, name: String?): List<WorkspaceGroupEntry> {
    val base = normalizeWorkspaceGroups(groups)
    val clean = cleanGroupName(name)
    if (clean.isEmpty()) return base
    return base + WorkspaceGroupEntry(nextGroupId(base), clean, emptyList())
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

/** 分组切换条的 tab id 列表（有序）：全部 → 自定义组（按序）→ 未分组（仅当存在未归属工作区时）。 */
internal fun workspaceGroupTabs(groups: List<WorkspaceGroupEntry>, workspacePaths: List<String>): List<String> {
    val base = normalizeWorkspaceGroups(groups)
    val tabs = ArrayList<String>()
    tabs.add(ALL_GROUP_TAB)
    base.forEach { tabs.add(it.id) }
    val grouped = base.flatMap { it.paths }.toSet()
    if (workspacePaths.map { normalizeCwd(it) }.any { it.isNotEmpty() && !grouped.contains(it) }) {
        tabs.add(UNGROUPED_GROUP_TAB)
    }
    return tabs
}

/** 当前活跃工作区所在 tab id（用于对应 chip 指示点）；空路径 → `""`。 */
internal fun activeWorkspaceGroupTab(groups: List<WorkspaceGroupEntry>, rawPath: String?): String {
    val path = normalizeCwd(rawPath)
    if (path.isEmpty()) return ""
    return groupOfWorkspace(groups, path).ifEmpty { UNGROUPED_GROUP_TAB }
}

/** 选中 tab 是否仍有效（组被删 / 坏值 ⇒ 回落 ALL）。 */
internal fun resolveGroupTab(groups: List<WorkspaceGroupEntry>, tabId: String?): String {
    if (tabId == ALL_GROUP_TAB || tabId == UNGROUPED_GROUP_TAB) return tabId
    val base = normalizeWorkspaceGroups(groups)
    return if (base.any { it.id == tabId }) tabId!! else ALL_GROUP_TAB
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
