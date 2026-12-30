package dev.pi.hub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 本地会话缓存用量（设置页展示：「已缓存 3 个会话 · 1.2 MB · 最旧 5 天前」）。 */
data class CacheStats(
    val sessions: Int = 0,
    val bytes: Long = 0,
    val oldestAgeDays: Int = 0,
) {
    val isEmpty: Boolean get() = sessions <= 0
}

/** 一个会话的本地缓存：服务端原始消息 + 分页状态（`hasMore`/`total`）+ 附件索引。 */
internal data class CachedSession(
    val id: String,
    val raw: List<String>,
    val hasMore: Boolean,
    val total: Int,
    val savedAt: Long,
    /** 「用户正文键 → 该条消息的附件」（mobile-r13 #3）：重进会话/重开 App 后气泡里还能看见缩略图/chip。 */
    val attachments: Map<String, List<MessageAttachment>> = emptyMap(),
) {
    val oldestEntryId: String?
        get() = raw.firstOrNull()?.let { rawEntryId(it) }
}

/** 会话缓存根目录名（下面再按主机分一层，见 [cacheHostDirName]；删主机清目录也认这一个名字）。 */
internal const val HISTORY_CACHE_DIR_NAME = "history-cache"

/**
 * 会话历史的本地缓存（`filesDir/history-cache/<cacheHostDirName(hostId)>/<sessionId>.json`）。
 *
 * 目的：**打开用过的会话先出内容，不等网络**。缓存的是 `/history` 返回的原始消息数组 +
 * `hasMore`/`total`，与分页同一口径（见 [mergeNewestPage]）；打开时立刻上屏，再拉最新一页覆盖重叠段。
 *
 * **目录按主机分**（PLAN host-settings-r1 G8）：A 主机与 B 主机的同名会话是两个文件，
 * 切主机整体切换（实例随激活主机新建，见 AppViewModel.historyCache），用量/清理也只算这一台。
 *
 * 「最后使用时刻」= 文件 mtime（[load]/[save] 都会刷新），淘汰只按它算 ——
 * 用户在意的是「多久没在这台手机上打开过它」，不是会话自身何时被写过。
 *
 * 所有方法都是阻塞 IO，调用方必须在 `Dispatchers.IO` 上跑。
 */
internal class SessionCache(context: Context, hostId: String) {
    private val dir = File(File(context.filesDir, HISTORY_CACHE_DIR_NAME), cacheHostDirName(hostId))

    /** 单主机时代的扁平目录（`history-cache/<id>.json`）：只给 [migrateLegacyFlat] 读，读写一律走 [dir]。 */
    private val legacyDir = File(context.filesDir, HISTORY_CACHE_DIR_NAME)

    fun fileFor(id: String): File = File(dir, cacheFileName(id))

    fun load(id: String): CachedSession? {
        val f = fileFor(id)
        if (!f.isFile) return null
        val text = runCatching { f.readText() }.getOrNull() ?: return null
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val attachments = decodeAttachmentIndex(obj.optJSONObject("attachments"))
        val arr = obj.optJSONArray("messages") ?: return null
        val raw = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            raw += m.toString()
        }
        // 只有附件索引、正文还没缓存（刚发完附件就去重开 App）也算一份可用缓存
        if (raw.isEmpty() && attachments.isEmpty()) return null
        val cached = CachedSession(
            id = obj.optString("id", id),
            raw = raw,
            hasMore = obj.optBoolean("hasMore", false),
            total = obj.optInt("total", raw.size),
            savedAt = obj.optLong("savedAt", f.lastModified()),
            attachments = attachments,
        )
        // 打开即「使用过」：刷新 mtime，别让它被当成长期未用淘汰掉。
        runCatching { f.setLastModified(System.currentTimeMillis()) }
        return cached
    }

    /** 写入（原子替换：先写 `.tmp` 再 rename，进程被杀不会留下半截 JSON）。 */
    fun save(
        id: String,
        raw: List<String>,
        hasMore: Boolean,
        total: Int,
        attachments: Map<String, List<MessageAttachment>> = emptyMap(),
    ) {
        // 正文与附件都没有 = 没什么可存（但只有附件时仍要写：见 [CachedSession.attachments]）
        if (raw.isEmpty() && attachments.isEmpty()) return
        val kept = if (raw.size > MAX_RAW_MESSAGES) raw.takeLast(MAX_RAW_MESSAGES) else raw
        val obj = JSONObject()
            .put("v", CACHE_VERSION)
            .put("id", id)
            .put("savedAt", System.currentTimeMillis())
            .put("hasMore", hasMore || kept.size < raw.size)
            .put("total", maxOf(total, kept.size))
            .put("attachments", encodeAttachmentIndex(attachments))
            // 必须逐条 parse 成 JSONObject 再放进数组：JSONArray(List<String>) 会把每条当成
            // **字符串值**（二次编码），读回时 optJSONObject 全是 null ⇒ 缓存等于没写（实测踩过）。
            .put("messages", JSONArray(kept.map { JSONObject(it) }))
        runCatching {
            dir.mkdirs()
            val target = fileFor(id)
            val tmp = File(dir, "${target.name}.tmp")
            tmp.writeText(obj.toString())
            if (!tmp.renameTo(target)) {
                target.delete()
                tmp.renameTo(target)
            }
        }
    }

    fun remove(id: String) {
        runCatching { fileFor(id).delete() }
    }

    /**
     * 只更新附件索引（发完附件时调）：正文缓存可能还没写入（新会话），不能因此丢掉附件元数据。
     * 已有缓存就带上原正文重写一遍（[load] 会刷新 mtime，不影响淘汰口径）。
     */
    fun patchAttachments(id: String, attachments: Map<String, List<MessageAttachment>>) {
        val cached = load(id)
        // N3：索引清空且没有正文缓存（只有附件索引的缓存文件）⇒ 删掉整份缓存，不能因 save 的
        // 「两者皆空不写」早退而把旧附件索引留在磁盘上（撤回后 reopen 又把旧图贴回）。
        if (cached == null && attachments.isEmpty()) return
        if (cached != null && cached.raw.isEmpty() && attachments.isEmpty()) {
            remove(id)
            return
        }
        save(
            id = id,
            raw = cached?.raw ?: emptyList(),
            hasMore = cached?.hasMore ?: false,
            total = cached?.total ?: 0,
            attachments = attachments,
        )
    }

    /**
     * 把单主机时代的**扁平**缓存搬进本主机目录（幂等：搬完 [legacyDir] 里就没这些文件了）。
     *
     * 调用方在**首次取用**缓存时调一次即可（见 AppViewModel.historyCache）；整体 `runCatching`，
     * 迁移失败不能让打开会话的读写跟着失败（最坏结果只是这一轮用不到旧缓存）。
     *
     * @param hostCount 当前主机台数（`prefs.hosts.size`）；口径见 [planLegacyCacheMigration]。
     * @return 实际搬走的文件数。
     */
    fun migrateLegacyFlat(hostCount: Int, activeHostId: String): Int {
        return runCatching {
            val names = legacyDir.listFiles()
                ?.filter { it.isFile }
                ?.map { it.name }
                .orEmpty()
            val plan = planLegacyCacheMigration(names, hostCount, activeHostId)
            if (plan.isEmpty()) return@runCatching 0
            dir.mkdirs()
            var moved = 0
            for (name in plan) {
                val src = File(legacyDir, name)
                val dst = File(dir, name)
                // dst 已存在 ⇒ 本主机这份更新，别用旧文件盖掉；也算「不再需要搬」。
                if (!src.isFile || dst.exists()) continue
                if (runCatching { src.renameTo(dst) }.getOrDefault(false)) moved++
            }
            if (moved > 0) runCatching { legacyDir.delete() } // 只在空目录时成功
            moved
        }.getOrDefault(0)
    }

    fun stats(nowMs: Long = System.currentTimeMillis()): CacheStats {
        val files = listFiles()
        if (files.isEmpty()) return CacheStats()
        var bytes = 0L
        var oldest = Long.MAX_VALUE
        for (f in files) {
            bytes += f.length()
            oldest = minOf(oldest, f.lastModified())
        }
        val ageDays = if (oldest == Long.MAX_VALUE) 0
        else ((nowMs - oldest).coerceAtLeast(0L) / CACHE_DAY_MS).toInt()
        return CacheStats(sessions = files.size, bytes = bytes, oldestAgeDays = ageDays)
    }

    /** 清理「最后使用超过 [retentionDays] 天」的缓存；`<= 0` = 清全部（手动「立即清理」）。返回删除个数。 */
    fun clear(retentionDays: Int, nowMs: Long = System.currentTimeMillis()): Int {
        var n = 0
        for (f in listFiles()) {
            val expired = retentionDays <= 0 || cacheExpired(f.lastModified(), nowMs, retentionDays)
            if (expired && runCatching { f.delete() }.getOrDefault(false)) n++
        }
        if (retentionDays <= 0) runCatching { dir.delete() }
        return n
    }

    /**
     * 写完一份缓存后按 LRU 把当前主机压回 [maxBytes] 以内（history-reach-r1 A1；复核 P2b 后改为
     * **每次写都调**）：从「最久没打开」的文件开始删，刚写完的那份（[keepId]）永远不删。返回删除个数。
     * 缓存是可重建的派生数据（下次打开重新拉），所以超预算时删旧比留一堆大文件划算。
     */
    fun pruneLru(keepId: String, maxBytes: Long = CACHE_LRU_MAX_BYTES): Int {
        val files = listFiles()
        if (files.isEmpty()) return 0
        val stats = files.map { CacheFileStat(it.name, it.length(), it.lastModified()) }
        val evict = planLruEvictions(stats, maxBytes, keep = fileFor(keepId).name)
        var n = 0
        for (name in evict) {
            if (runCatching { File(dir, name).delete() }.getOrDefault(false)) n++
        }
        return n
    }

    private fun listFiles(): List<File> =
        runCatching { dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.toList() }.getOrNull()
            ?: emptyList()

    private companion object {
        const val CACHE_VERSION = 1

        /** 单会话缓存上限（原始消息条数）：再长就只留最近这些，并把 `hasMore` 置真。 */
        const val MAX_RAW_MESSAGES = 4000
    }
}

/* ------------------------- 缓存目录按主机（G8） ------------------------- */

/** 没有主机（首次连接页）或 hostId 非法时的统一目录名：不与任何真实主机 id 共用拼写。 */
internal const val NO_HOST_CACHE_DIR = "_no-host"

/**
 * 缓存目录名：[hostId] 的**唯一**拼法（单测覆盖）。只保留 `[A-Za-z0-9._-]`，其余字符（含 `/`、`\\`）
 * 一律映射成 `_`，因此结果永远是一个**单层**名字，`../` 之类的目录穿越路径进不来；全是点的名字
 * （`.` / `..` / `...`）与空串一样落回 [NO_HOST_CACHE_DIR]。
 *
 * 纯函数（不碰 File/Context），JVM 单测直接钉住。真实主机 id 由 `hostIdFor` 生成（字母数字与 `.-_`），
 * 映射后不变 ⇒ 目录名可读。
 */
internal fun cacheHostDirName(hostId: String): String {
    val mapped = hostId.trim()
        .map { ch -> if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.') ch else '_' }
        .joinToString("")
    if (mapped.isBlank() || mapped.all { it == '.' }) return NO_HOST_CACHE_DIR
    return mapped
}

/**
 * legacy 扁平缓存（`history-cache/<sessionId>.json`）该搬哪些进激活主机目录 —— 纯决策，不落盘。
 *
 * **多主机时一律不搬**：那些文件名里只有 sessionId，没有主机信息；A 与 B 都可能有同名会话，
 * 猜一份归属就是往新主机里塞别家的消息（比丢掉缓存坏得多）。所以只有 `hostCount <= 1`
 * （单主机时代迁移过来的唯一一台，归属无歧义）才搬，多主机场景直接忽略遗留文件。
 *
 * @param legacyFiles 扁平目录里的直接子项名字（可以含子目录/临时文件，非 `.json` 一律跳过）
 * @return 要搬的文件名（按输入顺序）；搬完再算一次 = 空表（幂等）
 */
internal fun planLegacyCacheMigration(
    legacyFiles: List<String>,
    hostCount: Int,
    activeHostId: String,
): List<String> {
    if (hostCount > 1) return emptyList()
    // 一台主机都没有时旧缓存没有归属：等有了主机（并成为激活主机）再来取，读写此刻也命中不到。
    if (activeHostId.isBlank()) return emptyList()
    return legacyFiles.filter { name ->
        name.endsWith(".json") && name.isNotBlank() && '/' !in name && '\\' !in name &&
            cacheHostDirName(name.removeSuffix(".json")) != NO_HOST_CACHE_DIR
    }
}

/**
 * 附件索引 → JSON（`{"<正文键>":[{name,uri,isImage,size,hubPath}]}`）。
 * 与消息缓存同一份文件（`history-cache/<id>.json` 的 `attachments` 字段），服务端协议一个字不动。
 */
internal fun encodeAttachmentIndex(index: Map<String, List<MessageAttachment>>): JSONObject {
    val out = JSONObject()
    for ((key, list) in index) {
        if (list.isEmpty()) continue
        val arr = JSONArray()
        for (a in list) {
            val o = JSONObject().put("name", a.name).put("isImage", a.isImage).put("size", a.size)
            a.uri?.let { o.put("uri", it) }
            a.hubPath?.let { o.put("hubPath", it) }
            arr.put(o)
        }
        out.put(key, arr)
    }
    return out
}

/** 附件索引 ← JSON；字段缺/坏一律跳过（老缓存没有这个字段 ⇒ 空表，不当缓存损坏处理）。 */
internal fun decodeAttachmentIndex(obj: JSONObject?): Map<String, List<MessageAttachment>> {
    if (obj == null) return emptyMap()
    val out = LinkedHashMap<String, List<MessageAttachment>>()
    for (key in obj.keys()) {
        val arr = obj.optJSONArray(key) ?: continue
        val list = ArrayList<MessageAttachment>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name")
            if (name.isEmpty()) continue
            list += MessageAttachment(
                name = name,
                uri = if (o.isNull("uri")) null else o.optString("uri").takeIf { it.isNotEmpty() },
                isImage = o.optBoolean("isImage", false),
                size = o.optLong("size", 0L),
                hubPath = if (o.isNull("hubPath")) null else o.optString("hubPath").takeIf { it.isNotEmpty() },
            )
        }
        if (list.isNotEmpty()) out[key] = list
    }
    return out
}
