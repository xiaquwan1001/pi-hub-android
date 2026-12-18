package dev.pi.hub

/**
 * 「收起全部过程 / 展开全部过程」（意图 `I-4`，client-intent-r1 / protocol-ui-unify-r1 C-U1）的纯函数。
 *
 * 语义镜像 web 真源：`web/state.js#processFolded`（按 sessionId 的会话级偏好）、
 * `web/model-view.js#foldOpenFor({foldedAll})`（`foldedAll` 最高优先级，连流式新块也不重开）、
 * `web/model-view.js#processFoldLabel`（文案）、`web/sessions.js#applyProcessFolded`（切换后重算）。
 *
 * 纯函数、无 Android 依赖（单测 `ProcessFoldTest`）；偏好键名见 [PROCESS_FOLDED_KEY]。
 */

/** prefs 键名（SharedPreferences 文件 "pi-hub"；值是 [encodeProcessFolded] 的一行一个会话 id）。 */
internal const val PROCESS_FOLDED_KEY = "processFolded"

/** 顶栏 `⋯` 那一条「收起/展开全部过程」的文案（按当前是否全折叠取反，与 web 逐字一致）。 */
internal fun processFoldLabel(folded: Boolean): String =
    if (folded) Strings.t("process.expandAll") else Strings.t("process.collapseAll")

/**
 * 解析 prefs 里的「已收起全部过程」会话集合：一行一个会话 id。
 * 坏值（null / 空串 / 空白行 / 含控制字符的脏行）一律丢弃，不抛不崩 —— 坏数据只能算「没收起过」。
 */
internal fun parseProcessFolded(raw: String?): Set<String> {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return emptySet()
    val out = LinkedHashSet<String>()
    for (line in text.split('\n')) {
        val id = line.trim()
        if (id.isEmpty() || id.any { it.isISOControl() }) continue
        out += id
    }
    return out
}

/** 编码成 prefs 字符串（一行一个 id；空集合 = 空串）。 */
internal fun encodeProcessFolded(sessions: Set<String>): String =
    sessions.mapNotNull { id ->
        val clean = id.trim()
        clean.takeIf { it.isNotEmpty() && it.none(Char::isISOControl) }
    }.distinct().joinToString("\n")

/** 写入/清除某个会话的「收起全部过程」，返回新集合（不改入参）；空 sessionId 原样返回。 */
internal fun withProcessFolded(sessions: Set<String>, sessionId: String?, folded: Boolean): Set<String> {
    val id = sessionId?.trim().orEmpty()
    if (id.isEmpty()) return sessions
    val next = LinkedHashSet(sessions)
    if (folded) next += id else next -= id
    return next
}

/** 当前会话是否处于「全部过程已收起」状态（空 sessionId ⇒ false）。 */
internal fun processFoldedFor(sessions: Set<String>, sessionId: String?): Boolean {
    val id = sessionId?.trim().orEmpty()
    return id.isNotEmpty() && id in sessions
}

/**
 * 切换后**全部过程组**的展开态（`foldedAll` 最高优先级，压过 `autoShownGroups` 与单组
 * `expandedGroups`；流式新组同样继承折叠）。返回 group.key → 是否展开；调用方据此判断这次切换
 * 是否真的改变了高度（没变就不启动回锚补偿）。
 */
internal fun processFoldOpenStates(
    groups: List<ProcessGroup>,
    expandedGroups: Map<Long, Boolean>,
    collapsedTurns: Map<Long, Boolean>,
    foldedAll: Boolean,
): Map<Long, Boolean> = groups.associate { group ->
    group.key to resolveGroupExpanded(
        override = expandedGroups[group.key],
        turnCollapsed = collapsedTurns[group.turnKey] == true,
        active = group.active,
        foldedAll = foldedAll,
    )
}
