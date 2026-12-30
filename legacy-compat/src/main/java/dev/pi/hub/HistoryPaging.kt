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

/* --------------------------- `around` 一页落地后的 sessionRaw（A1 复核 P1） --------------------------- */

/**
 * `AppViewModel.applyAroundPage` 落地后 `sessionRaw` 该取什么（纯函数，单测 [HistoryPagingTest]）。
 *
 * - 分页一页（`fullLoad = false`）：走 [mergeRawAround] 的合并语义 —— 按 entryId 去重，整段前置/后置，
 *   已有条目的相对顺序一个字不动。
 * - **全量一页**（`fullLoad = true`，`loadOldest` 的 `?limit=0`）：直接取 `page` 本身。页面就是完整历史、
 *   已按时间升序；再走合并会出错：已加载那段是**尾部**（如 `[e324..e399]`，76 条），整页覆盖全段时
 *   没有「比已加载区更旧」的判定可言，`placeOlder` 落成 false ⇒ `现有 + 页里较新的那截`，顺序变成
 *   `[e324..e399, e0..e323]`。后果不只是渲染乱序：写盘后重开是乱序，且下次 `mergeNewestPage` 只认
 *   重叠段前缀 ⇒ 400 条进、76 条出（A1 复核实测）。与 `reloadAllHistory` 的整份替换同口径。
 *
 * `placeOlder` 只在分页分支有意义，由调用方按「整段比已加载区更旧」判出来（见 `applyAroundPage`）。
 */
internal fun sessionRawAfterAround(
    existing: List<String>,
    page: List<String>,
    fullLoad: Boolean,
    placeOlder: Boolean,
    idOf: (String) -> String? = ::rawEntryId,
): List<String> =
    if (fullLoad) ArrayList(page) else mergeRawAround(existing, page, placeOlder, idOf)

/* --------------------------- 全量历史的体积/条数门（history-reach-r1 A1） --------------------------- */

/**
 * 一次「回到最早」拉全量（`/history?limit=0`）的**条数**上限：超门不吃这份全量，退回逐页翻。
 * 1200 的依据见 `docs/archive/history-reach-r1/DRAFT.md` §3.3：本机 171 个抽样会话的全量条数
 * p99 = 886、max = 1249 ⇒ 1200 覆盖约 99%，再往上手机解析一份全量的代价就不划算了。
 */
internal const val FULL_MAX_ENTRIES = 1200

/** 全量历史写缓存的**字节**上限（4 MiB）：DRAFT §3.3 实测 `/history?limit=0` JSON ≤4MB 占 100%。 */
internal const val FULL_CACHE_MAX_BYTES = 4L * 1024 * 1024

/**
 * 这份内容能不能写进本地缓存（也用作「能不能一次全量放到手机上」的体积门）：
 * 条数与序列化字节都要在门内。负数按不可写处理（调用方算错时宁可不写）。
 */
internal fun cacheWritable(bytes: Long, entries: Int): Boolean =
    bytes >= 0L && entries >= 0 && bytes <= FULL_CACHE_MAX_BYTES && entries <= FULL_MAX_ENTRIES

/** 原始消息 JSON 文本按 UTF-8 序列化成数组后的字节数（体积门的输入；空数组算 0）。 */
internal fun rawPayloadBytes(raw: List<String>): Long {
    if (raw.isEmpty()) return 0L
    // n 条元素 + (n-1) 个逗号 + 2 个方括号；比实际响应还少算掉字段名，是**保守**的下界。
    return raw.sumOf { it.toByteArray(Charsets.UTF_8).size.toLong() } + raw.size + 1L
}

/**
 * 「回到最早」超门（[cacheWritable] 不通过）时给用户的那一句话（单测钉住拼法）。
 * 门内拒绝与内存负缓存回显共用这一处文案：命中负缓存时说明条与第一次**一字不差**。
 */
internal fun oldestGateNote(total: Int, bytes: Long): String =
    Strings.t("history.tooLong", "total" to total, "size" to formatBytes(bytes))

/**「回到最早」这一次的动作：发不发 `/history?limit=0`，以及要出的说明条（null = 不发也不说）。 */
internal data class OldestRequest(val load: Boolean, val note: String?)

/**
 * 「回到最早」的请求决策（纯函数，单测 [HistoryPagingTest]；history-reach-r1 A1 复核 P2c）。
 *
 * [knownNote] = 这个会话上次超门时记下的说明（内存负缓存）：**命中就不再发请求**，只把说明条再出一遍 ——
 * 否则每点一次「↑ 最早」都要重下一份超门全量（1200 条 / 4 MiB 以上），纯属白烧带宽与服务端 CPU。
 */
internal fun planOldestRequest(knownNote: String?): OldestRequest =
    if (knownNote == null) OldestRequest(load = true, note = null)
    else OldestRequest(load = false, note = knownNote)

/**
 * 缓存 LRU 的预算（**当前主机**全部会话缓存文件合计）：超过它就从最久未用的开始删。
 * 32 MiB ≈ 8 份满额全量缓存（[FULL_CACHE_MAX_BYTES] × 8）——DRAFT §3.3 的「10 个活跃会话
 * ≈ 10–20MB」留了一倍余量；缓存是可重建的派生数据，删掉只让下次打开慢一截。
 */
internal const val CACHE_LRU_MAX_BYTES = 32L * 1024 * 1024

/** 一份缓存文件的 LRU 账目（`name` = 缓存文件名，`lastUsedMs` = 文件 mtime = 最后使用时刻）。 */
internal data class CacheFileStat(val name: String, val bytes: Long, val lastUsedMs: Long)

/**
 * LRU 淘汰计划（纯函数，单测 `HistoryPagingTest`）：总量超过 [maxBytes] 就按 `lastUsedMs` 升序
 * 逐份删，直到回到预算内；[keep] 是刚写完的那份，永远不删（否则写完立刻被自己挤掉）。
 */
internal fun planLruEvictions(
    files: List<CacheFileStat>,
    maxBytes: Long = CACHE_LRU_MAX_BYTES,
    keep: String? = null,
): List<String> {
    var total = files.sumOf { it.bytes }
    if (total <= maxBytes) return emptyList()
    val out = ArrayList<String>()
    for (file in files.sortedBy { it.lastUsedMs }) {
        if (total <= maxBytes) break
        if (file.name == keep) continue
        out += file.name
        total -= file.bytes
    }
    return out
}
