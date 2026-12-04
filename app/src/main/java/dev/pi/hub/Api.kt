package dev.pi.hub

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.math.max
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class HubConfig(val baseUrl: String, val token: String, val cwd: String)

data class SessionItem(
    val id: String,
    val name: String?,
    val preview: String?,
    val cwd: String?,
    val model: String?,
    val updatedAt: String?,
    val createdAt: String?,
    val live: Boolean,
    val status: String?,
) {
    val title: String
        get() = (name?.takeIf { it.isNotBlank() }
            ?: preview?.takeIf { it.isNotBlank() }
            ?: id).lineSequence().first().trim().let {
            if (it.length > 40) it.take(40) + "…" else it
        }

    val updatedMs: Long
        get() = runCatching { Instant.parse(updatedAt).toEpochMilli() }.getOrDefault(0L)
}

data class ChatMessage(
    val key: Long,
    val role: String, // user | assistant | tool | toolResult | error
    val text: String = "",
    val reasoning: String = "",
    val toolId: String? = null,
    val toolName: String? = null,
    val toolDone: Boolean = false,
    val expanded: Boolean = false,
    val streaming: Boolean = false,
)

fun normalizeBaseUrl(raw: String): String {
    var s = raw.trim()
    if (s.isEmpty()) return s
    if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://$s"
    return s.trimEnd('/')
}

class HubHttpException(val code: Int, message: String) : IOException(message)

class HubApi(@Volatile var cfg: HubConfig) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private fun req(path: String, method: String = "GET", body: JSONObject? = null): Request {
        val b = Request.Builder()
            .url(cfg.baseUrl + path)
            .header("authorization", "Bearer ${cfg.token}")
            .header("accept", "application/json")
        if (body != null) {
            b.method(method, body.toString().toRequestBody("application/json".toMediaType()))
        } else {
            b.method(method, if (method == "GET") null else "".toRequestBody(null))
        }
        return b.build()
    }

    private fun execute(request: Request): JSONObject {
        http.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val obj = runCatching { JSONObject(text) }.getOrNull()
            if (!resp.isSuccessful) {
                val msg = obj?.optJSONObject("error")?.optString("message")
                    ?.takeIf { it.isNotBlank() }
                    ?: "HTTP ${resp.code}"
                throw IOException(msg)
            }
            return obj ?: JSONObject()
        }
    }

    fun health(): JSONObject = execute(req("/v1/health"))

    fun sessions(): List<SessionItem> {
        val obj = execute(req("/v1/sessions"))
        val arr = obj.optJSONArray("sessions") ?: JSONArray()
        val out = ArrayList<SessionItem>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            out += SessionItem(
                id = s.optString("id"),
                name = s.optStringOrNull("name"),
                preview = s.optStringOrNull("preview"),
                cwd = s.optStringOrNull("cwd"),
                model = s.optStringOrNull("model"),
                updatedAt = s.optStringOrNull("updatedAt"),
                createdAt = s.optStringOrNull("createdAt"),
                live = s.optBoolean("live"),
                status = s.optStringOrNull("status"),
            )
        }
        return out
    }

    fun history(id: String, limit: Int = 0): List<ChatMessage> {
        val obj = execute(req("/v1/sessions/$id/history?limit=$limit"))
        val arr = obj.optJSONArray("messages") ?: return emptyList()
        val out = ArrayList<ChatMessage>()
        var key = 1L
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val role = m.optString("role")
            var text = m.optString("text")
            var calls = m.optJSONArray("toolCalls")
            if (text.isBlank() && calls == null) {
                // 兼容 pi RPC get_messages 的原始 content 数组形状
                val content = m.optJSONArray("content")
                if (content != null) {
                    val parts = ArrayList<String>()
                    val tc = ArrayList<JSONObject>()
                    for (k in 0 until content.length()) {
                        val b = content.optJSONObject(k) ?: continue
                        when (b.optString("type")) {
                            "text" -> b.optString("text").takeIf { it.isNotBlank() }?.let { parts += it }
                            "toolCall" -> tc += b
                        }
                    }
                    text = parts.joinToString("\n")
                    if (tc.isNotEmpty()) calls = JSONArray(tc)
                }
            }
            when (role) {
                "user" -> if (text.isNotBlank()) out += ChatMessage(key++, "user", text)
                "assistant" -> {
                    if (calls != null) {
                        for (j in 0 until calls.length()) {
                            val c = calls.optJSONObject(j) ?: continue
                            out += ChatMessage(
                                key++, "tool",
                                toolId = c.optStringOrNull("id"),
                                toolName = c.optStringOrNull("name") ?: "tool",
                                toolDone = true,
                            )
                        }
                    }
                    if (text.isNotBlank()) out += ChatMessage(key++, "assistant", text)
                }
                "toolResult" -> if (text.isNotBlank()) {
                    // 合并进上一条工具卡片，避免历史里出现成对的工具噪音
                    val prev = out.lastOrNull()
                    if (prev != null && prev.role == "tool") {
                        out[out.lastIndex] = prev.copy(text = text, toolDone = true)
                    } else {
                        out += ChatMessage(key++, "toolResult", text, toolDone = true)
                    }
                }
            }
        }
        return out
    }

    fun createSession(cwd: String): SessionItem {
        val obj = execute(req("/v1/sessions", "POST", JSONObject().put("cwd", cwd)))
        val s = obj.getJSONObject("session")
        return SessionItem(
            id = s.getString("id"),
            name = s.optStringOrNull("name"),
            preview = null,
            cwd = s.optStringOrNull("cwd"),
            model = s.optStringOrNull("model"),
            updatedAt = null,
            createdAt = null,
            live = true,
            status = s.optStringOrNull("status"),
        )
    }

    fun prompt(id: String, text: String, images: List<ImagePayload> = emptyList()): JSONObject {
        val body = JSONObject().put("text", text)
        if (images.isNotEmpty()) {
            val arr = JSONArray()
            images.forEach { img ->
                arr.put(
                    JSONObject()
                        .put("type", "image")
                        .put("data", img.base64)
                        .put("mimeType", img.mimeType)
                )
            }
            body.put("images", arr)
        }
        return execute(req("/v1/sessions/$id/prompt", "POST", body))
    }

    /** 文档附件：原始二进制上传到 hub，返回电脑上的绝对路径。 */
    fun upload(name: String, bytes: ByteArray): String {
        val encoded = URLEncoder.encode(name, "UTF-8")
        val request = Request.Builder()
            .url("${cfg.baseUrl}/v1/upload?name=$encoded")
            .header("authorization", "Bearer ${cfg.token}")
            .method("POST", bytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        val obj = execute(request)
        val path = obj.optString("path")
        if (path.isBlank()) throw IOException("上传失败：服务端未返回路径")
        return path
    }

    fun abort(id: String) {
        execute(req("/v1/sessions/$id/abort", "POST", JSONObject()))
    }

    fun rename(id: String, name: String) {
        execute(req("/v1/sessions/$id/name", "POST", JSONObject().put("name", name)))
    }

    fun delete(id: String) {
        execute(req("/v1/sessions/$id?delete=1", "DELETE"))
    }

    fun setThinking(id: String, level: String) {
        execute(req("/v1/sessions/$id/thinking", "POST", JSONObject().put("level", level)))
    }

    /**
     * 阻塞读取 SSE。服务端在回放完缓冲后写 `: live` 注释行；
     * firstConnect=true 时该行之前的事件全部忽略（那些是历史回放，已由 /history 渲染）。
     */
    suspend fun events(
        id: String,
        since: Long,
        firstConnect: Boolean,
        onLive: () -> Unit,
        onEvent: (Long, JSONObject) -> Unit,
    ) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val request = Request.Builder()
            .url("${cfg.baseUrl}/v1/sessions/$id/events?since=$since")
            .header("authorization", "Bearer ${cfg.token}")
            .header("accept", "text/event-stream")
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                val raw = runCatching { resp.body?.string() }.getOrNull().orEmpty()
                val msg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message")
                }.getOrNull()?.takeIf { it.isNotBlank() }
                throw HubHttpException(resp.code, msg ?: "events HTTP ${resp.code}")
            }
            val source = resp.body?.source() ?: throw IOException("empty body")
            var boundarySeen = !firstConnect
            var data = StringBuilder()
            var eventId = -1L
            while (true) {
                val line = source.readUtf8Line() ?: break
                when {
                    line.isEmpty() -> {
                        if (data.isNotEmpty()) {
                            val raw = data.toString()
                            data = StringBuilder()
                            val obj = runCatching { JSONObject(raw) }.getOrNull()
                            if (obj != null && boundarySeen) onEvent(eventId, obj)
                        }
                        eventId = -1L
                    }
                    line.startsWith(":") -> {
                        if (!boundarySeen && line.contains("live")) {
                            boundarySeen = true
                            onLive()
                        }
                    }
                    line.startsWith("id:") -> eventId = line.substring(3).trim().toLongOrNull() ?: -1L
                    line.startsWith("data:") -> data.append(line.substring(5).trim())
                }
            }
        }
    }
}

private fun JSONObject.optStringOrNull(name: String): String? =
    if (isNull(name)) null else optString(name).takeIf { it.isNotEmpty() }

class Prefs(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("pi-hub", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = p.getString("baseUrl", "http://192.168.42.97:6768") ?: ""
        set(v) = p.edit().putString("baseUrl", v).apply()
    var token: String
        get() = p.getString("token", "") ?: ""
        set(v) = p.edit().putString("token", v).apply()
    var cwd: String
        get() = p.getString("cwd", "/home/xuqianhui") ?: "/home/xuqianhui"
        set(v) = p.edit().putString("cwd", v).apply()
    var autoRead: Boolean
        get() = p.getBoolean("autoRead", false)
        set(v) = p.edit().putBoolean("autoRead", v).apply()

    fun config(): HubConfig = HubConfig(normalizeBaseUrl(baseUrl), token.trim(), cwd.trim())
    fun hasConfig(): Boolean = token.isNotBlank() && baseUrl.isNotBlank()
}
