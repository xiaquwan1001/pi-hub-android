package dev.pi.hub

/**
 * N4 分组工作区多选目录选择器（PLAN user-todo-20261220-r2 X23）：纯 Kotlin、无 Android/Compose 依赖，
 * 与 web `pi-hub-web/group-dir-picker.js` 同口径（离线单测 `WorkspaceGroupPickerTest`）。
 *
 * 选择状态是「路径列表（保持选择顺序）」：切换浏览目录不丢已选（跨目录累积由调用方持有这张表）。
 */

data class PickerDirEntry(val name: String, val isDir: Boolean)

/** 可见子目录：仅目录、隐藏 `.` 开头、按目录名排序（与服务端 `list=1` 返回顺序无关）。 */
internal fun pickerSubdirs(entries: List<PickerDirEntry>): List<PickerDirEntry> =
    entries.filter { it.isDir && it.name.isNotBlank() && !it.name.startsWith(".") }
        .sortedBy { it.name }

/** 进入子目录后的绝对路径（根目录 `/` 不产生 `//`；空名原样返回当前目录）。 */
internal fun pickerJoinDir(dir: String, name: String): String {
    val base = dir.trim().trimEnd('/')
    val leaf = name.trim().trim('/')
    if (leaf.isEmpty()) return base.ifEmpty { "/" }
    return if (base.isEmpty()) "/$leaf" else "$base/$leaf"
}

/** 勾选/取消勾选一个目录（归一 + 去重，保持选择顺序；空路径不改表）。 */
internal fun togglePickedDir(selected: List<String>, rawPath: String): List<String> {
    val path = normalizeCwd(rawPath)
    val cur = normalizePickedDirs(selected)
    if (path.isEmpty()) return cur
    return if (cur.contains(path)) cur.filterNot { it == path } else cur + path
}

/** 把当前目录加入已选（已选过则幂等；空路径不改表）。 */
internal fun addPickedDir(selected: List<String>, rawPath: String): List<String> {
    val path = normalizeCwd(rawPath)
    val cur = normalizePickedDirs(selected)
    if (path.isEmpty() || cur.contains(path)) return cur
    return cur + path
}

/** 从已选移除一个目录（不在表内原样返回归一后的表）。 */
internal fun removePickedDir(selected: List<String>, rawPath: String): List<String> {
    val path = normalizeCwd(rawPath)
    return normalizePickedDirs(selected).filterNot { it == path }
}

private fun normalizePickedDirs(selected: List<String>): List<String> {
    val out = ArrayList<String>()
    for (raw in selected) {
        val path = normalizeCwd(raw)
        if (path.isEmpty() || out.contains(path)) continue
        out.add(path)
    }
    return out
}
