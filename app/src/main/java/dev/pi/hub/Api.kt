package dev.pi.hub

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Base64
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.math.max
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * [token] 是实际发出的 Bearer（设备令牌优先，见 [Prefs.config]）；
 * [deviceToken] 非空时 [HubApi] 的拦截器会额外附加 PLAN §2 的四个签名头。
 */
data class HubConfig(
    val baseUrl: String,
    val token: String,
    val cwd: String,
    val deviceId: String = "",
    val deviceToken: String = "",
)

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

data class UsageInfo(
    val input: Long = 0,
    val output: Long = 0,
    val cacheRead: Long = 0,
    val cacheWrite: Long = 0,
    val reasoning: Long = 0,
    val totalTokens: Long = 0,
    val costUsd: Double = 0.0,
) {
    val cacheHitRate: Double
        get() {
            val denom = input + cacheRead + cacheWrite
            return if (denom <= 0) 0.0 else cacheRead.toDouble() / denom
        }
}

data class ModelCost(
    val input: Double = 0.0,
    val output: Double = 0.0,
    val cacheRead: Double = 0.0,
    val cacheWrite: Double = 0.0,
)

data class ModelInfo(
    val provider: String,
    val id: String,
    val name: String,
    val contextWindow: Long?,
    val reasoning: Boolean,
    val input: List<String>,
    val cost: ModelCost?,
)

data class ThinkingInfo(val level: String, val levels: List<String>, val model: String?)

data class ChatMessage(
    val key: Long,
    val role: String, // user | assistant | tool | toolResult | error
    val text: String = "",
    val reasoning: String = "",
    val entryId: String? = null,
    val usage: UsageInfo? = null,
    val model: String? = null,
    val provider: String? = null,
    val durationMs: Long? = null,
    val toolId: String? = null,
    val toolName: String? = null,
    val toolDone: Boolean = false,
    val expanded: Boolean = false,
    val streaming: Boolean = false,
    /** 重连补状态帧里的 `elapsedMs`：工具已运行时长（前端只展示，不自己累加）。 */
    val elapsedMs: Long? = null,
)

data class Workspace(val path: String, val name: String, val custom: Boolean = false)

/** `GET /v1/sessions/:id/stats` 的 `contextUsage`：percent 是 0–100。 */
data class ContextUsage(val tokens: Long, val contextWindow: Long, val percent: Double)

data class RemoteStats(
    val userMessages: Int = 0,
    val assistantMessages: Int = 0,
    val toolCalls: Int = 0,
    val totalMessages: Int = 0,
    val tokens: UsageInfo? = null,
    val costUsd: Double = 0.0,
    val contextUsage: ContextUsage? = null,
)

/** `/v1/commands` 的候选命令；skill 的 name 自带 `skill:` 前缀。 */
data class SlashCommand(val name: String, val description: String?, val source: String)

data class QueueSnapshot(val steering: List<String>, val followUp: List<String>) {
    val texts: List<String> get() = (steering + followUp).filter { it.isNotBlank() }
}

data class ExportResult(val path: String, val size: Long)

data class LeaseState(val live: Boolean, val status: String?)

/** `GET /v1/extensions`：本实例真正加载的扩展。 */
data class HubExtension(val path: String, val ok: Boolean, val error: String?) {
    val name: String
        get() = path.substringAfterLast('/').ifBlank { path }
}

data class ExtensionsInfo(
    val extensions: List<HubExtension>,
    val extras: List<String>,
    val source: String,
)

data class ClientIntegrationPoint(val id: String, val name: String, val source: String)

/** `POST /v1/pair/request` 的返回（PLAN §3）：[expiresAt] 是 ISO 时间串，TTL 5 min。 */
data class PairRequestInfo(val pairId: String, val code: String, val expiresAt: String)

/** `GET /v1/pair/status`：status ∈ pending | approved | denied | expired；token 只交付一次。 */
data class PairStatus(
    val status: String,
    val deviceId: String? = null,
    val token: String? = null,
    val deviceName: String? = null,
)

/** `GET /v1/devices` 的一行（主令牌才能看； revoked 后签名一律 401）。 */
data class HubDevice(
    val id: String,
    val name: String,
    val platform: String?,
    val createdAt: String?,
    val lastSeenAt: String?,
    val revoked: Boolean,
    val fingerprintShort: String?,
)

/** `/v1/update` 的单端版本信息（PLAN mobile-r4 C4）：字段全可空，旧服务端可能给不全。 */
data class UpdateChannel(val current: String?, val latest: String?, val url: String?)

/**
 * `GET /v1/update`：hub 是客户端唯一的更新源（手机不直连 GitHub）。
 * 上游失败时服务端仍回 200 + [error]，所以 [error] 非空时要按「无法确认」展示，而不是当成最新版。
 */
data class UpdateInfo(
    val checkedAt: String? = null,
    val source: String? = null,
    val error: String? = null,
    val server: UpdateChannel = UpdateChannel(null, null, null),
    val android: UpdateChannel = UpdateChannel(null, null, null),
)

/** 主机侧插件条目（`/v1/plugins` 的 host 段）：只读展示 name + kind。 */
data class HostPluginEntry(
    val name: String,
    /** 来源分类文案：settings 包 / 扩展 / npm 包 / 本地包。 */
    val kind: String,
    /** 附加信息（版本、scope、路径），可空。 */
    val detail: String? = null,
    val exists: Boolean = true,
)

/** `GET /v1/plugins` 的 host 段：主机上「AI 装过」的插件（只读，绝不写入）。 */
data class HostPlugins(
    val agentDir: String? = null,
    val settingsPackages: List<HostPluginEntry> = emptyList(),
    val extensions: List<HostPluginEntry> = emptyList(),
    val npmPackages: List<HostPluginEntry> = emptyList(),
    val localPackages: List<HostPluginEntry> = emptyList(),
    val errors: List<String> = emptyList(),
    val truncated: Boolean = false,
) {
    val total: Int
        get() = settingsPackages.size + extensions.size + npmPackages.size + localPackages.size
}

/**
 * `/v1/plugins`（契约见 PLAN §3）：主机已安装 / 本机 hub 已加载 / 客户端接入点。
 * [legacy] = 服务端没有 `/v1/plugins`，退回 `/v1/extensions` 拼出来的一份（面板要标注「旧服务端」）。
 */
data class PluginsInfo(
    val host: HostPlugins,
    val hub: ExtensionsInfo,
    val clientIntegrationPoints: List<ClientIntegrationPoint>,
    val legacy: Boolean = false,
)

fun normalizeBaseUrl(raw: String): String {
    var s = raw.trim()
    if (s.isEmpty()) return s
    if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://$s"
    return s.trimEnd('/')
}

class HubHttpException(val code: Int, message: String, val errorCode: String? = null) : IOException(message)

/** PLAN §2：空 body 的 SHA256_HEX（GET 用）。 */
private const val EMPTY_BODY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

private val SIGNATURE_RANDOM = SecureRandom()

private fun sha256Hex(bytes: ByteArray): String {
    if (bytes.isEmpty()) return EMPTY_BODY_SHA256
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val hex = CharArray(digest.size * 2)
    for (i in digest.indices) {
        val v = digest[i].toInt() and 0xff
        hex[i * 2] = "0123456789abcdef"[v ushr 4]
        hex[i * 2 + 1] = "0123456789abcdef"[v and 0x0f]
    }
    return String(hex)
}

/** 16 B 随机数 → base64url（22 字符，匹配服务端 `[A-Za-z0-9_-]{16,64}`）。 */
private fun newNonce(): String {
    val bytes = ByteArray(16)
    SIGNATURE_RANDOM.nextBytes(bytes)
    return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

/**
 * 设备签名拦截器（PLAN §2）：JSON / 上传 / SSE 全都走这里。
 *
 * 签名原文（UTF-8，`\n` 分隔，末尾无换行）：
 * ```
 * PIHUB1
 * <METHOD>
 * <PATH_WITH_QUERY>
 * <TS>
 * <NONCE>
 * <SHA256_HEX(body)>
 * ```
 * body 只能读一次：先整块读进 Buffer 算哈希，再把副本包回 RequestBody（content-type 不变）。
 * 没有设备令牌就原样放行（主令牌、不签名）——配对坏掉时还能用长令牌，不会把用户锁在外面。
 */
private class DeviceSignatureInterceptor(private val config: () -> HubConfig) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val cfg = config()
        val deviceToken = cfg.deviceToken.trim()
        if (deviceToken.isEmpty()) return chain.proceed(request)

        val original = request.body
        val bodyBytes = if (original == null) {
            ByteArray(0)
        } else {
            val buffer = Buffer()
            original.writeTo(buffer)
            buffer.readByteArray()
        }
        val url = request.url
        val pathWithQuery = url.encodedPath + (url.encodedQuery?.let { "?$it" } ?: "")
        val ts = System.currentTimeMillis().toString()
        val nonce = newNonce()
        val payload = buildString {
            append("PIHUB1\n")
            append(request.method).append('\n')
            append(pathWithQuery).append('\n')
            append(ts).append('\n')
            append(nonce).append('\n')
            append(sha256Hex(bodyBytes))
        }
        val sig = Base64.encodeToString(DeviceKey.sign(payload), Base64.NO_WRAP)
        val builder = request.newBuilder()
            .header("authorization", "Bearer $deviceToken")
            .header("x-pi-device", cfg.deviceId)
            .header("x-pi-ts", ts)
            .header("x-pi-nonce", nonce)
            .header("x-pi-sig", sig)
        if (original != null) {
            builder.method(request.method, bodyBytes.toRequestBody(original.contentType()))
        }
        return chain.proceed(builder.build())
    }
}

/** 解析 `{"error":{"message","code"}}`，拿不到就退回状态码。 */
private fun httpError(code: Int, raw: String): HubHttpException {
    val err = runCatching { JSONObject(raw).optJSONObject("error") }.getOrNull()
    val msg = err?.optString("message")?.takeIf { it.isNotBlank() } ?: "HTTP $code"
    val name = err?.optString("code")?.takeIf { it.isNotBlank() }
    return HubHttpException(code, msg, name)
}

class HubApi(@Volatile var cfg: HubConfig) {
    // readTimeout 不能是 0（无限）：服务端挂住/链路半开时 execute() 会永久阻塞（A2-P0-3）。
    private val http = OkHttpClient.Builder()
        // 设备令牌 + Keystore 签名（PLAN §2）；httpPrompt / SSE 都是它的 newBuilder()，同样生效。
        .addInterceptor(DeviceSignatureInterceptor { cfg })
        .connectTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** `prompt` 专用：服务端会一直等到这轮跑完（最长 5 min），主客户端的 60 s 不够。 */
    private val httpPrompt = http.newBuilder()
        .readTimeout(6, TimeUnit.MINUTES)
        .callTimeout(7, TimeUnit.MINUTES)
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

    private fun execute(request: Request, client: OkHttpClient = http): JSONObject {
        client.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val obj = runCatching { JSONObject(text) }.getOrNull()
            if (!resp.isSuccessful) throw httpError(resp.code, text)
            return obj ?: JSONObject()
        }
    }

    fun health(): JSONObject = execute(req("/v1/health"))

    /**
     * `GET /v1/update`（见 [UpdateInfo]）。非 2xx / 断网一律抛 IOException（[HubHttpException] 也是
     * IOException 子类），由调用方降级成「无法检查」，绝不 crash。
     */
    fun update(androidVersion: String? = null): UpdateInfo {
        // 把本机版本报给 hub，服务端才知道 android.current（PLAN mobile-r4 C4）；缺省时服务端回 null。
        val v = androidVersion?.trim()?.takeIf { it.isNotEmpty() }
        val path = if (v == null) "/v1/update" else "/v1/update?android=" + URLEncoder.encode(v, "UTF-8")
        val obj = execute(req(path))
        fun channel(o: JSONObject?): UpdateChannel = UpdateChannel(
            current = o?.optStringOrNull("current"),
            latest = o?.optStringOrNull("latest"),
            url = o?.optStringOrNull("url"),
        )
        return UpdateInfo(
            checkedAt = obj.optStringOrNull("checkedAt"),
            source = obj.optStringOrNull("source"),
            error = obj.optStringOrNull("error"),
            server = channel(obj.optJSONObject("server")),
            android = channel(obj.optJSONObject("android")),
        )
    }

    /** 发起配对（无鉴权）：公钥交给服务端，换回 6 位码让用户在主机上批准。 */
    fun pairRequest(name: String, platform: String, publicKeyBase64: String): PairRequestInfo {
        val body = JSONObject()
            .put("name", name)
            .put("platform", platform)
            .put("publicKey", publicKeyBase64)
        val obj = execute(req("/v1/pair/request", "POST", body))
        val pairId = obj.optString("pairId")
        val code = obj.optString("code")
        if (pairId.isBlank() || code.isBlank()) throw IOException("配对失败：服务端未返回配对码")
        return PairRequestInfo(pairId = pairId, code = code, expiresAt = obj.optString("expiresAt"))
    }

    /** 手机端轮询配对结果；approved 时带 deviceId + 一次性 deviceToken（过期再取是 410）。 */
    fun pairStatus(pairId: String): PairStatus {
        val obj = execute(req("/v1/pair/status?pairId=${URLEncoder.encode(pairId, "UTF-8")}"))
        return PairStatus(
            status = obj.optString("status"),
            deviceId = obj.optStringOrNull("deviceId"),
            token = obj.optStringOrNull("token"),
            deviceName = obj.optStringOrNull("deviceName"),
        )
    }

    /** `GET /v1/devices`（要主令牌）：已配对设备列表， revoked=true 表示已吐。 */
    fun devices(): List<HubDevice> {
        val arr = execute(req("/v1/devices")).optJSONArray("devices") ?: return emptyList()
        val out = ArrayList<HubDevice>(arr.length())
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            out += HubDevice(
                id = d.optString("id"),
                name = d.optString("name"),
                platform = d.optStringOrNull("platform"),
                createdAt = d.optStringOrNull("createdAt"),
                lastSeenAt = d.optStringOrNull("lastSeenAt"),
                revoked = d.optBoolean("revoked"),
                fingerprintShort = d.optStringOrNull("fingerprintShort"),
            )
        }
        return out
    }

    /** `DELETE /v1/devices/:id`（要主令牌）：吊销一台设备，之后它的签名一律 401 device_revoked。 */
    fun revokeDevice(id: String) {
        execute(req("/v1/devices/${URLEncoder.encode(id, "UTF-8")}", "DELETE"))
    }

    fun models(): List<ModelInfo> {
        val obj = execute(req("/v1/models"))
        val arr = obj.optJSONArray("models") ?: return emptyList()
        val out = ArrayList<ModelInfo>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val cost = m.optJSONObject("cost")?.let {
                ModelCost(
                    input = it.optDouble("input", 0.0),
                    output = it.optDouble("output", 0.0),
                    cacheRead = it.optDouble("cacheRead", 0.0),
                    cacheWrite = it.optDouble("cacheWrite", 0.0),
                )
            }
            val inputs = ArrayList<String>()
            m.optJSONArray("input")?.let { a -> for (k in 0 until a.length()) inputs += a.optString(k) }
            out += ModelInfo(
                provider = m.optString("provider"),
                id = m.optString("id"),
                name = m.optString("name"),
                contextWindow = if (m.isNull("contextWindow")) null else m.optLong("contextWindow"),
                reasoning = m.optBoolean("reasoning"),
                input = inputs,
                cost = cost,
            )
        }
        return out
    }

    fun thinking(sessionId: String?): ThinkingInfo {
        val path = if (sessionId == null) "/v1/thinking" else "/v1/sessions/$sessionId/thinking"
        val obj = execute(req(path))
        val levels = ArrayList<String>()
        obj.optJSONArray("levels")?.let { a -> for (i in 0 until a.length()) levels += a.optString(i) }
        return ThinkingInfo(
            level = obj.optString("level").ifBlank { "medium" },
            levels = levels.ifEmpty { listOf("off", "low", "medium", "high") },
            model = obj.optStringOrNull("model"),
        )
    }

    fun fork(id: String, entryId: String?, userIndex: Int? = null, clone: Boolean = false): SessionItem? {
        val body = JSONObject()
        if (clone) body.put("clone", true)
        else if (!entryId.isNullOrBlank()) body.put("entryId", entryId)
        else if (userIndex != null) body.put("userIndex", userIndex)
        val obj = execute(req("/v1/sessions/$id/fork", "POST", body))
        if (obj.optBoolean("cancelled")) return null
        val s = obj.optJSONObject("session") ?: return null
        return SessionItem(
            id = s.optString("id"),
            name = s.optStringOrNull("name"),
            preview = null,
            cwd = s.optStringOrNull("cwd"),
            model = s.optJSONObject("model")?.optString("id") ?: s.optStringOrNull("model"),
            updatedAt = null,
            createdAt = null,
            live = true,
            status = s.optStringOrNull("status"),
        )
    }

    fun checkWorkspace(path: String): JSONObject {
        val encoded = URLEncoder.encode(path, "UTF-8")
        return execute(req("/v1/workspace?path=$encoded"))
    }

    fun sessions(limit: Int? = null, before: String? = null): List<SessionItem> {
        val q = buildList {
            if (limit != null) add("limit=$limit")
            if (!before.isNullOrBlank()) add("before=${URLEncoder.encode(before, "UTF-8")}")
        }
        val path = if (q.isEmpty()) "/v1/sessions" else "/v1/sessions?" + q.joinToString("&")
        val obj = execute(req(path))
        val arr = obj.optJSONArray("sessions") ?: JSONArray()
        val out = ArrayList<SessionItem>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            out += SessionItem(
                id = s.optString("id"),
                name = s.optStringOrNull("name"),
                preview = s.optStringOrNull("preview"),
                cwd = s.optStringOrNull("cwd"),
                // 旧服务端会把整份 model 对象塞进这里（客户端 optString 会拿到 JSON 文本），兜底成 provider/id
                model = s.optJSONObject("model")?.let { m ->
                    listOf(m.optString("provider"), m.optString("id")).filter { it.isNotBlank() }.joinToString("/")
                        .ifBlank { null }
                } ?: s.optStringOrNull("model"),
                updatedAt = s.optStringOrNull("updatedAt"),
                createdAt = s.optStringOrNull("createdAt"),
                live = s.optBoolean("live"),
                status = s.optStringOrNull("status"),
            )
        }
        // 服务端旧版本会把同一 id 吐多次（不同项目目录下同名会话文件、
        // 子代理 artifact 被当会话：id 全变成 "transcript"）——
        // 重复 id 在 LazyColumn 里就是「Key was already used」硬崩，客户端必须自己兜底去重。
        return out.distinctBy { it.id }
    }

    /**
     * 服务端返回的**原始消息条数**（不是展开成 ChatMessage 的行数）。
     * 助手消息带 toolCalls 时会被展开成多行，工具结果又会并回卡片，所以两者数量不同；
     * 判定「是否还有更早的」必须用 serverCount，否则 60 条里 25 条助手 + 34 条工具结果
     * 展开后只有 33 行，会被误判成「没截断」（真机实测：LAZYTEST-61）。
     */
    data class HistoryPage(val messages: List<ChatMessage>, val serverCount: Int)

    fun historyPage(id: String, limit: Int = 0): HistoryPage = parseHistory(id, limit)

    fun history(id: String, limit: Int = 0): List<ChatMessage> = parseHistory(id, limit).messages

    private fun parseHistory(id: String, limit: Int): HistoryPage {
        val obj = execute(req("/v1/sessions/$id/history?limit=$limit"))
        val arr = obj.optJSONArray("messages") ?: return HistoryPage(emptyList(), 0)
        val out = ArrayList<ChatMessage>()
        var key = 1L
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val role = m.optString("role")
            val entryId = m.optStringOrNull("entryId")
            val usage = parseUsage(m.optJSONObject("usage"))
            val model = m.optStringOrNull("model")
            val provider = m.optStringOrNull("provider")
            val durationMs = if (m.isNull("durationMs")) null else m.optLong("durationMs")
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
                "user" -> if (text.isNotBlank()) out += ChatMessage(key++, "user", text, entryId = entryId)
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
                    if (text.isNotBlank()) out += ChatMessage(
                        key++, "assistant", text,
                        entryId = entryId, usage = usage, model = model,
                        provider = provider, durationMs = durationMs,
                    )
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
        return HistoryPage(out, arr.length())
    }

    fun createSession(cwd: String): SessionItem {
        val obj = execute(req("/v1/sessions", "POST", JSONObject().put("cwd", cwd)))
        val s = obj.getJSONObject("session")
        return SessionItem(
            id = s.getString("id"),
            name = s.optStringOrNull("name"),
            preview = null,
            cwd = s.optStringOrNull("cwd"),
            model = s.optJSONObject("model")?.optString("id") ?: s.optStringOrNull("model"),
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
        return execute(req("/v1/sessions/$id/prompt", "POST", body), httpPrompt)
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

    /** 停止前先把这轮排队中的 steer/followUp 拿回来，塞回输入框。 */
    fun clearQueue(id: String): QueueSnapshot {
        val obj = execute(req("/v1/sessions/$id/queue/clear", "POST", JSONObject()))
        fun strings(key: String): List<String> {
            val arr = obj.optJSONArray(key) ?: return emptyList()
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { out += it }
            return out
        }
        return QueueSnapshot(steering = strings("steering"), followUp = strings("followUp"))
    }

    /** `POST /v1/sessions/:id/lease`：只续服务端活动时间，绝不 spawn；live=false 表示已被回收。 */
    fun lease(id: String): LeaseState {
        val obj = execute(req("/v1/sessions/$id/lease", "POST", JSONObject()))
        return LeaseState(
            live = obj.optBoolean("live", false),
            status = obj.optStringOrNull("status"),
        )
    }

    /**
     * 回答扩展 UI 对话框。body 三选一：`{value}` / `{confirmed}` / `{cancelled:true}`。
     * 未知或过期的 uiId 回 409 `unknown_ui_request`（HubHttpException.errorCode）。
     */
    fun answerUi(id: String, uiId: String, payload: JSONObject) {
        execute(req("/v1/sessions/$id/ui/$uiId", "POST", payload))
    }

    fun stats(id: String): RemoteStats {
        val s = execute(req("/v1/sessions/$id/stats")).optJSONObject("stats") ?: JSONObject()
        val tokens = s.optJSONObject("tokens")
        val usage = if (tokens == null) null else UsageInfo(
            input = tokens.optLong("input", 0),
            output = tokens.optLong("output", 0),
            cacheRead = tokens.optLong("cacheRead", 0),
            cacheWrite = tokens.optLong("cacheWrite", 0),
            totalTokens = tokens.optLong("total", 0),
        )
        val ctx = s.optJSONObject("contextUsage")?.let { c ->
            if (c.isNull("tokens") || c.isNull("percent")) null
            else ContextUsage(
                tokens = c.optLong("tokens", 0),
                contextWindow = c.optLong("contextWindow", 0),
                percent = c.optDouble("percent", 0.0),
            )
        }
        return RemoteStats(
            userMessages = s.optInt("userMessages", 0),
            assistantMessages = s.optInt("assistantMessages", 0),
            toolCalls = s.optInt("toolCalls", 0),
            totalMessages = s.optInt("totalMessages", 0),
            tokens = usage,
            costUsd = s.optDouble("cost", 0.0),
            contextUsage = ctx,
        )
    }

    fun commands(): List<SlashCommand> {
        val arr = execute(req("/v1/commands")).optJSONArray("commands") ?: return emptyList()
        val out = ArrayList<SlashCommand>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val name = c.optString("name")
            if (name.isBlank()) continue
            out += SlashCommand(
                name = name.removePrefix("/"),
                description = c.optStringOrNull("description"),
                source = c.optStringOrNull("source") ?: "extension",
            )
        }
        return out
    }

    /** 服务端生成 HTML 快照；空会话回 409 `nothing_to_export`。 */
    fun exportSession(id: String): ExportResult {
        val obj = execute(req("/v1/sessions/$id/export", "POST", JSONObject()))
        val path = obj.optString("path")
        if (path.isBlank()) throw IOException("导出失败：服务端未返回路径")
        return ExportResult(path = path, size = obj.optLong("size", 0))
    }

    /** `GET /v1/files?path=`：下载服务端 UPLOAD_DIR 子树内的文件（导出分享用）。 */
    fun download(path: String): ByteArray {
        val encoded = URLEncoder.encode(path, "UTF-8")
        val request = Request.Builder()
            .url("${cfg.baseUrl}/v1/files?path=$encoded")
            .header("authorization", "Bearer ${cfg.token}")
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                val raw = runCatching { resp.body?.string() }.getOrNull().orEmpty()
                throw httpError(resp.code, raw)
            }
            return resp.body?.bytes() ?: throw IOException("空文件")
        }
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

    /** 切换会话模型；返回服务端回显的模型 id。 */
    fun setModel(id: String, provider: String, modelId: String): String {
        val obj = execute(
            req("/v1/sessions/$id/model", "POST", JSONObject().put("provider", provider).put("modelId", modelId))
        )
        return obj.optStringOrNull("model") ?: "$provider/$modelId"
    }

    fun extensions(): ExtensionsInfo {
        val obj = execute(req("/v1/extensions"))
        return extensionsFrom(obj)
    }

    private fun extensionsFrom(obj: JSONObject): ExtensionsInfo {
        // `/v1/extensions` 用 `extensions`，`/v1/plugins` 的 hub 段用 `loaded`（同一形状）
        val arr = obj.optJSONArray("extensions") ?: obj.optJSONArray("loaded") ?: JSONArray()
        val list = ArrayList<HubExtension>(arr.length())
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            list += HubExtension(
                path = e.optString("path"),
                ok = e.optBoolean("ok"),
                error = e.optStringOrNull("error"),
            )
        }
        val extras = ArrayList<String>()
        obj.optJSONArray("extras")?.let { a -> for (i in 0 until a.length()) extras += a.optString(i) }
        return ExtensionsInfo(list, extras, obj.optString("source"))
    }

    /**
     * `GET /v1/plugins`（PLAN §3）。服务端没有这个路由（旧服务端回 4xx）时回退：
     * 用 `/v1/extensions` 填 hub 段，host 段为空，并标 `legacy=true`——面板据此显式标注「旧服务端」。
     */
    fun plugins(): PluginsInfo {
        val obj = runCatching { execute(req("/v1/plugins")) }.getOrElse { err ->
            if (err is HubHttpException && err.code in 400..499) {
                return PluginsInfo(
                    host = HostPlugins(),
                    hub = extensions(),
                    clientIntegrationPoints = emptyList(),
                    legacy = true,
                )
            }
            throw err
        }
        val hostObj = obj.optJSONObject("host") ?: JSONObject()
        val errors = ArrayList<String>()
        obj.optJSONArray("errors")?.let { a ->
            for (i in 0 until a.length()) {
                val e = a.optJSONObject(i) ?: continue
                val path = e.optString("path")
                val msg = e.optString("error")
                errors += if (path.isBlank()) msg else "$path: $msg"
            }
        }
        val settings = ArrayList<HostPluginEntry>()
        hostObj.optJSONArray("settingsPackages")?.let { a ->
            for (i in 0 until a.length()) {
                val e = a.optJSONObject(i) ?: continue
                val source = e.optString("source").ifBlank { e.optString("name") }
                settings += HostPluginEntry(
                    name = source.ifBlank { "(未命名)" },
                    kind = "settings 包",
                    detail = e.optStringOrNull("scope"),
                    exists = e.optBoolean("exists", true),
                )
            }
        }
        val ext = ArrayList<HostPluginEntry>()
        hostObj.optJSONArray("extensions")?.let { a ->
            for (i in 0 until a.length()) {
                val e = a.optJSONObject(i) ?: continue
                val path = e.optString("path")
                ext += HostPluginEntry(
                    name = e.optStringOrNull("name") ?: path.substringAfterLast('/').ifBlank { path },
                    kind = "扩展·" + (e.optStringOrNull("kind") ?: "unknown"),
                    detail = path,
                    exists = e.optBoolean("exists", true),
                )
            }
        }
        val npm = ArrayList<HostPluginEntry>()
        hostObj.optJSONArray("npmPackages")?.let { a ->
            for (i in 0 until a.length()) {
                val e = a.optJSONObject(i) ?: continue
                npm += HostPluginEntry(
                    name = e.optString("name").ifBlank { "(未命名)" },
                    kind = "npm 包",
                    detail = e.optStringOrNull("version"),
                )
            }
        }
        val local = ArrayList<HostPluginEntry>()
        hostObj.optJSONArray("localPackages")?.let { a ->
            for (i in 0 until a.length()) {
                val e = a.optJSONObject(i) ?: continue
                val path = e.optString("path")
                local += HostPluginEntry(
                    name = e.optStringOrNull("name") ?: path.substringAfterLast('/').ifBlank { path },
                    kind = "本地包",
                    detail = path,
                )
            }
        }
        val points = ArrayList<ClientIntegrationPoint>()
        obj.optJSONArray("clientIntegrationPoints")?.let { a ->
            for (i in 0 until a.length()) {
                val p = a.optJSONObject(i) ?: continue
                points += ClientIntegrationPoint(
                    id = p.optString("id"),
                    name = p.optString("name").ifBlank { p.optString("id") },
                    source = p.optString("source"),
                )
            }
        }
        return PluginsInfo(
            host = HostPlugins(
                agentDir = hostObj.optStringOrNull("agentDir"),
                settingsPackages = settings,
                extensions = ext,
                npmPackages = npm,
                localPackages = local,
                errors = errors,
                truncated = hostObj.optBoolean("truncated"),
            ),
            hub = obj.optJSONObject("hub")?.let { extensionsFrom(it) } ?: extensionsFrom(JSONObject()),
            clientIntegrationPoints = points,
        )
    }

    /**
     * 阻塞读取 SSE。服务端在回放完缓冲后写 `: live` 注释行；
     * firstConnect=true 时该行之前的事件全部忽略（那些是历史回放，已由 /history 渲染）。
     *
     * `onFrame` 每读到一帧（含 `: ping` 注释帧与无 `id:` 行的 data 帧）回调一次，
     * 调用方据此做静默判死；`onCallStarted` 交出 okhttp Call，判死后主动 cancel 断链。
     */
    suspend fun events(
        id: String,
        since: Long,
        firstConnect: Boolean,
        onLive: () -> Unit,
        onEvent: (Long, JSONObject) -> Unit,
        onFrame: () -> Unit = {},
        onCallStarted: (Call) -> Unit = {},
    ) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val selfJob = coroutineContext[kotlinx.coroutines.Job]
        fun cancelled() = selfJob?.isActive == false
        val request = Request.Builder()
            .url("${cfg.baseUrl}/v1/sessions/$id/events?since=$since")
            .header("authorization", "Bearer ${cfg.token}")
            .header("accept", "text/event-stream")
            .build()
        // 服务端每 15 s 会发 `: ping` + `data:{"type":"heartbeat"}`。读超时只当兜底上界
        // （真正的 75 s 判死在调用方按帧时间戳做，那里能主动 cancel 并带 since 重连）。
        val sseClient = http.newBuilder().readTimeout(90, TimeUnit.SECONDS).build()
        val call = sseClient.newCall(request)
        onCallStarted(call)
        try {
            call.execute().use { resp ->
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
                    // 协程被取消（切会话/新建对话）时阻塞读不会自己返回：这里主动退出（A2-P0-1）
                    if (cancelled()) break
                    val line = source.readUtf8Line() ?: break
                    onFrame()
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
        } finally {
            // 正常断开也要走：把阻塞中的 Call 一并 cancel，socket/IO 线程不会留在后台（A2-P0-1）。
            call.cancel()
        }
    }
}

fun parseUsage(obj: JSONObject?): UsageInfo? {
    if (obj == null) return null
    // pi 的 usage.cost 是对象；契约里的 SSE usage 写的是数字，两种都吃。
    val cost = obj.optJSONObject("cost")?.optDouble("total", 0.0) ?: obj.optDouble("cost", 0.0)
    return UsageInfo(
        input = obj.optLong("input", 0),
        output = obj.optLong("output", 0),
        cacheRead = obj.optLong("cacheRead", 0),
        cacheWrite = obj.optLong("cacheWrite", 0),
        reasoning = obj.optLong("reasoning", 0),
        totalTokens = obj.optLong("totalTokens", 0),
        costUsd = cost,
    )
}

private fun JSONObject.optStringOrNull(name: String): String? =
    if (isNull(name)) null else optString(name).takeIf { it.isNotEmpty() }

class Prefs(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("pi-hub", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = p.getString("baseUrl", "http://127.0.0.1:6768") ?: ""
        set(v) = p.edit().putString("baseUrl", v).apply()
    var token: String
        get() = p.getString("token", "") ?: ""
        set(v) = p.edit().putString("token", v).apply()

    /** 服务端配对时分配的设备 id（签名头 `x-pi-device`）。 */
    var deviceId: String
        get() = p.getString("deviceId", "") ?: ""
        set(v) = p.edit().putString("deviceId", v).apply()

    /** 设备令牌：配对批准后一次性下发；有它才签名，没有就退回主令牌不签名。 */
    var deviceToken: String
        get() = p.getString("deviceToken", "") ?: ""
        set(v) = p.edit().putString("deviceToken", v).apply()

    /** 配对时上报给服务端的设备名（展示用；默认机型）。 */
    var deviceName: String
        get() = p.getString("deviceName", "")?.ifBlank { Build.MODEL ?: "Android" }
            ?: (Build.MODEL ?: "Android")
        set(v) = p.edit().putString("deviceName", v).apply()

    /** 配对完成时刻（epoch millis；0 = 未配对）。 */
    var pairedAt: Long
        get() = p.getLong("pairedAt", 0L)
        set(v) = p.edit().putLong("pairedAt", v).apply()

    /** 默认工作目录：不再预设个人路径（出厂值是空，由用户/工作区选择决定）。 */
    var cwd: String
        get() = p.getString("cwd", "") ?: ""
        set(v) = p.edit().putString("cwd", v).apply()
    var autoRead: Boolean
        get() = p.getBoolean("autoRead", false)
        set(v) = p.edit().putBoolean("autoRead", v).apply()
    var activeCwd: String
        get() = p.getString("activeCwd", cwd) ?: cwd
        set(v) = p.edit().putString("activeCwd", v).apply()
    var workspaces: List<String>
        get() = p.getString("workspaces", "")?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
        set(v) = p.edit().putString("workspaces", v.joinToString("\n")).apply()

    /** 从侧边栏「隐藏」的工作区路径（含从 cwd 派生出来的非自定义工作区）。 */
    var hiddenWorkspaces: Set<String>
        get() = p.getStringSet("hiddenWorkspaces", emptySet())?.toSet() ?: emptySet()
        set(v) = p.edit().putStringSet("hiddenWorkspaces", v.toSet()).apply()

    /**
     * 见过的会话 cwd（最近使用倒序，上限 24）。抽屉改成分页后首页只有 50 条会话，
     * 靠这份缓存保证「只有老会话的工作区」不会从侧边栏消失。
     */
    var knownCwds: List<String>
        get() = p.getString("knownCwds", "")?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
        set(v) = p.edit().putString("knownCwds", v.distinct().take(24).joinToString("\n")).apply()

    /** 最近使用过的工作目录（主界面「工作目录」下拉，最近使用倒序，上限 8）。 */
    var recentCwds: List<String>
        get() = p.getString("recentCwds", "")?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
        set(v) = p.edit().putString("recentCwds", v.distinct().take(8).joinToString("\n")).apply()

    /** 侧边栏折叠的工作区路径。 */
    var collapsedWorkspaces: Set<String>
        get() = p.getStringSet("collapsedWorkspaces", emptySet())?.toSet() ?: emptySet()
        set(v) = p.edit().putStringSet("collapsedWorkspaces", v.toSet()).apply()

    /** 字号档位：follow / small / normal / large / xlarge。 */
    var fontScale: String
        get() = p.getString("fontScale", "follow") ?: "follow"
        set(v) = p.edit().putString("fontScale", v).apply()

    /** 设备令牌优先（PLAN §4）；没有设备令牌时退回主令牌且不签名。 */
    fun config(): HubConfig = HubConfig(
        baseUrl = normalizeBaseUrl(baseUrl),
        token = deviceToken.trim().ifBlank { token.trim() },
        cwd = cwd.trim(),
        deviceId = deviceId.trim(),
        deviceToken = deviceToken.trim(),
    )

    /** 自动检查更新开关（PLAN mobile-r4 C6）：默认开。 */
    var autoUpdate: Boolean
        get() = p.getBoolean("pihub_auto_update", DEFAULT_AUTO_UPDATE)
        set(v) = p.edit().putBoolean("pihub_auto_update", v).apply()

    /** 检查频率的 id（见 [UpdateInterval]）；存字符串是为了以后加档位不丢用户选择。 */
    var updateInterval: String
        get() = p.getString("pihub_update_interval", DEFAULT_UPDATE_INTERVAL.id) ?: DEFAULT_UPDATE_INTERVAL.id
        set(v) = p.edit().putString("pihub_update_interval", v).apply()

    /** 上次成功检查更新的时刻（epoch millis；0 = 从没查过）。 */
    var lastUpdateCheck: Long
        get() = p.getLong("pihub_last_update_check", 0L)
        set(v) = p.edit().putLong("pihub_last_update_check", v).apply()

    /** 有服务器地址 + 任一令牌（设备令牌或主令牌）就能连。 */
    fun hasConfig(): Boolean = baseUrl.isNotBlank() && (token.isNotBlank() || deviceToken.isNotBlank())
}
