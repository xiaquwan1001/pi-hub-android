package dev.pi.hub

/**
 * 历史分页 / 本地缓存的**纯逻辑**（不碰 Android、不碰网络，单测见 `HistoryPagingTest`）。
 *
 * 数据单位是「服务端原始消息 JSON 文本」的列表（按时间升序）：
 * 分页合并与缓存都以它为准，因为 ChatMessage 已经过展开（toolCalls → 多行）与并卡（toolResult → 卡片），
 * 还原不成一页的边界。
 */

/** 从一条原始消息取 `entryId`；缺失/空串算没有（老会话的 live 消息可能没有 id）。 */
internal fun rawEntryId(raw: String): String? =
    runCatching { org.json.JSONObject(raw).optString("entryId") }.getOrNull()?.takeIf { it.isNotBlank() }

/**
 * 打开会话时把「首屏最新一页」并到本地缓存上。
 *
 * 缓存通常比这一页更长（用户之前往上翻过几页）：
 * - 新页第一条能在缓存里找到（下标 k）⇒ `缓存[0,k) + 新页`：更早的部分保留，重叠段用服务端最新覆盖
 * - 找不到（会话被压缩/分叉，或缓存已经是另一段历史）⇒ 换成新页，诚实丢掉过期前缀
 *
 * 不带 id 的消息（老会话）一律保守处理：找不到就换成新页。
 */
internal fun mergeNewestPage(
    cached: List<String>,
    fresh: List<String>,
    idOf: (String) -> String? = ::rawEntryId,
): List<String> {
    if (cached.isEmpty()) return fresh
    if (fresh.isEmpty()) return cached
    val head = idOf(fresh.first()) ?: return fresh
    val k = cached.indexOfFirst { idOf(it) == head }
    if (k < 0) return fresh
    return cached.subList(0, k) + fresh
}

/**
 * 更早一页的 key 区间：已有消息的 key 是 `1..n`（或上一次更早页留下的更小值），
 * 新一页整体落在 `[floor-size, floor)` ⇒ 已有条目的 key 一个都不变，
 * LazyColumn 不会重建它们，展开状态与滚动位置都不跳。
 *
 * **命名空间硬约束**：消息 key 必须始终是正数（展示层的过程组 key 取 `-组内首条消息 key`，
 * 靠正负号跟消息 key 分开）。更早一页的起点因此不从 1 往 0 数，而是从 [OLDER_KEY_BASE] 往下：
 * 从 1 往 0 数的话，更早页的消息 key 会变成负数、过程组 key 跟着变成 `1..n` 的正数，
 * 直接撞上首屏消息的 key（mobile-r16：`Key "13" was already used` 闪退）。
 */
internal data class OlderKeyPlan(val keys: List<Long>, val floor: Long)

/** 更早一页 key 的起点：远大于首屏/直播的 `1..n` 与 `nextKey` 计数，且后续只减不增。 */
internal const val OLDER_KEY_BASE = 1L shl 52

internal fun planOlderKeys(size: Int, floor: Long = OLDER_KEY_BASE): OlderKeyPlan {
    val base = floor - size
    return OlderKeyPlan(List(size) { base + it }, base)
}

/**
 * 本地缓存的淘汰判据：`retentionDays <= 0` = 不自动清理。
 * 判据是「最后使用时刻」（打开/写入缓存时刷新文件 mtime），不是会话文件的 updatedAt：
 * 用户在意的是「我这台手机上多久没打开过它」。
 */
internal fun cacheExpired(lastUsedMs: Long, nowMs: Long, retentionDays: Int): Boolean {
    if (retentionDays <= 0) return false
    if (lastUsedMs <= 0L) return true
    val ageMs = nowMs - lastUsedMs
    return ageMs > retentionDays.toLong() * CACHE_DAY_MS
}

/** 一天的毫秒数（[cacheExpired] 与设置页文案共用）。 */
internal const val CACHE_DAY_MS = 24L * 60 * 60 * 1000

/** 缓存文件名的可预测形式：可见字符原样保留，其余折成 `_`，再拼 8 位 id 哈希防撞名。 */
internal fun cacheFileName(id: String): String {
    // 开头的 `.` 去掉（别生成隐藏文件/`..` 前缀），其余非法字符折成 `_`
    val safe = id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(48).trimStart('.').ifBlank { "_" }
    val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest(id.toByteArray(Charsets.UTF_8))
        .take(4)
        .joinToString("") { String.format("%02x", it) }
    return "$safe-$digest.json"
}

/** 人读的字节数（设置页「已缓存 12 MB」）。 */
internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
