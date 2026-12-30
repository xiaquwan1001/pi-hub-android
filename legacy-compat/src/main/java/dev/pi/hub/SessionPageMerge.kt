package dev.pi.hub

/**
 * 轻量刷新（只拉首页 50 行）与本地全量列表的合并（r10 F3）。
 *
 * 全量档（用户按过「查看全部」）下每 20s 的轮询只拉首页：同 id 用新值覆盖，
 * 首页没覆盖到的老行按原样保留，最后按 `updatedAt` 降序（与服务端排序同口径）。
 * 纯函数，离线单测见 `SessionPageMergeTest`。
 */
internal fun mergeSessionPage(fresh: List<SessionItem>, old: List<SessionItem>): List<SessionItem> {
    val byId = LinkedHashMap<String, SessionItem>(fresh.size + old.size)
    fresh.forEach { byId[it.id] = it }
    old.forEach { if (!byId.containsKey(it.id)) byId[it.id] = it }
    return byId.values
        .map { s -> s to s.updatedMs }
        .sortedWith(compareByDescending<Pair<SessionItem, Long>> { it.second }.thenBy { it.first.id })
        .map { it.first }
}
