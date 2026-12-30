package dev.pi.hub

/**
 * N4 分组工作区多选目录选择器（PLAN user-todo-20261220-r2 X49）：纯 Kotlin、无 Android/Compose 依赖，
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

/**
 * 上级目录（绝对路径）；根或单段返回空串。
 *
 * 与 [pickerJoinDir] 同住本文件（client-audit 20261224 R1/A2）：上溯与拼接是同一套路径语义的两向，
 * 全仓只此一份定义（Ui.kt 的目录浏览器经 `HostDirBrowser` 转调，不再另写一套）。
 */
internal fun pathParent(path: String): String {
    val p = path.trim().trimEnd('/')
    val i = p.lastIndexOf('/')
    return if (i <= 0) "" else p.substring(0, i)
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

/**
 * 单选文件夹选择器的起步目录（对齐 web cwd-picker#openCwdPicker）：
 * 输入框已有绝对路径就用它；`~/...` 按当前 home 展开；空/相对路径用当前主机 home；都没有退回 `/`。
 */
internal fun folderPickerStartPath(input: String?, home: String?): String {
    val h = home?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
    val raw = input?.trim().orEmpty()
    if (raw.isEmpty()) return h ?: "/"
    val expanded = resolveHomePath(raw, h)
    if (expanded.startsWith("/")) {
        // 输入可能是文件/子路径：先降到父目录，让列表能读取；根目录保持不变。
        val leafCandidate = expanded.trimEnd('/').ifEmpty { "/" }
        return if (leafCandidate == "/") "/" else leafCandidate
    }
    return h ?: "/"
}
