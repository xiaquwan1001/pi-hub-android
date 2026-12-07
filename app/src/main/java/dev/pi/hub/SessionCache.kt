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

/**
 * 会话历史的本地缓存（`filesDir/history-cache/<id>.json`）。
 *
 * 目的：**打开用过的会话先出内容，不等网络**。缓存的是 `/history` 返回的原始消息数组 +
 * `hasMore`/`total`，与分页同一口径（见 [mergeNewestPage]）；打开时立刻上屏，再拉最新一页覆盖重叠段。
 *
 * 「最后使用时刻」= 文件 mtime（[load]/[save] 都会刷新），淘汰只按它算 ——
 * 用户在意的是「多久没在这台手机上打开过它」，不是会话自身何时被写过。
 *
 * 所有方法都是阻塞 IO，调用方必须在 `Dispatchers.IO` 上跑。
 */
internal class SessionCache(context: Context) {
    private val dir = File(context.filesDir, "history-cache")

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
        save(
            id = id,
            raw = cached?.raw ?: emptyList(),
            hasMore = cached?.hasMore ?: false,
            total = cached?.total ?: 0,
            attachments = attachments,
        )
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

    private fun listFiles(): List<File> =
        runCatching { dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.toList() }.getOrNull()
            ?: emptyList()

    private companion object {
        const val CACHE_VERSION = 1

        /** 单会话缓存上限（原始消息条数）：再长就只留最近这些，并把 `hasMore` 置真。 */
        const val MAX_RAW_MESSAGES = 4000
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
