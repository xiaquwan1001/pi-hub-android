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

/** 一个会话的本地缓存：服务端原始消息 + 分页状态（`hasMore`/`total`）。 */
internal data class CachedSession(
    val id: String,
    val raw: List<String>,
    val hasMore: Boolean,
    val total: Int,
    val savedAt: Long,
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
        val arr = obj.optJSONArray("messages") ?: return null
        val raw = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            raw += m.toString()
        }
        if (raw.isEmpty()) return null
        val cached = CachedSession(
            id = obj.optString("id", id),
            raw = raw,
            hasMore = obj.optBoolean("hasMore", false),
            total = obj.optInt("total", raw.size),
            savedAt = obj.optLong("savedAt", f.lastModified()),
        )
        // 打开即「使用过」：刷新 mtime，别让它被当成长期未用淘汰掉。
        runCatching { f.setLastModified(System.currentTimeMillis()) }
        return cached
    }

    /** 写入（原子替换：先写 `.tmp` 再 rename，进程被杀不会留下半截 JSON）。 */
    fun save(id: String, raw: List<String>, hasMore: Boolean, total: Int) {
        if (raw.isEmpty()) return
        val kept = if (raw.size > MAX_RAW_MESSAGES) raw.takeLast(MAX_RAW_MESSAGES) else raw
        val obj = JSONObject()
            .put("v", CACHE_VERSION)
            .put("id", id)
            .put("savedAt", System.currentTimeMillis())
            .put("hasMore", hasMore || kept.size < raw.size)
            .put("total", maxOf(total, kept.size))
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
