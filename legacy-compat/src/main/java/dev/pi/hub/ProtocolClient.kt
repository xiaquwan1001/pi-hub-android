package dev.pi.hub

/**
 * 协议客户端语义纯函数（client-audit 04 E4/E7/E8/E9；与 web `protocol-client.js` 同口径）：
 * 能力协商、错误重试、幂等键、全局流摘要对账。
 *
 * 纯 Kotlin / 不碰 org.json（JVM 单测里 android.jar 的 org.json 是桩）；JSON 解析留在
 * `Api.kt#sseStringArrayField` / `healthCapabilities`，本文件只收基本类型。
 */

/** 契约 errorEnvelope.retry.defaultRetryAfterMs。 */
internal const val DEFAULT_RETRY_AFTER_MS = 5_000L

/** 契约 connection.negotiation.field / capabilitiesField。 */
internal const val PROTOCOL_VERSION_FIELD = "protocolVersion"
internal const val PROTOCOL_CAPABILITIES_FIELD = "capabilities"
/** 契约 connection.negotiation.capabilities 里 prompt 幂等能力位（E9 clientMessageId 的能力门）。 */
internal const val PROTOCOL_CAP_PROMPT_IDEMPOTENCY = "prompt-idempotency"

/** 版本门结果状态（契约 connection.negotiation.compatible = [1]）。 */
internal enum class ProtocolNegotiationStatus { OK, SERVER_NEWER, SERVER_OLDER, UNKNOWN }

internal data class ProtocolNegotiation(
    val status: ProtocolNegotiationStatus,
    val compatible: Boolean,
    val serverVersion: Int?,
    val appVersion: Int,
)

/**
 * `health.protocolVersion` ↔ 本机 [appVersion] 的版本门：
 * - 缺字段/非法（旧服务端）⇒ UNKNOWN + compatible（不提示：只增字段不算破坏）；
 * - 相等 ⇒ OK；服务端更大 ⇒ SERVER_NEWER；服务端更小 ⇒ SERVER_OLDER。
 */
internal fun negotiateProtocol(serverVersion: Int?, appVersion: Int): ProtocolNegotiation = when {
    serverVersion == null -> ProtocolNegotiation(ProtocolNegotiationStatus.UNKNOWN, true, null, appVersion)
    serverVersion == appVersion -> ProtocolNegotiation(ProtocolNegotiationStatus.OK, true, serverVersion, appVersion)
    serverVersion > appVersion -> ProtocolNegotiation(ProtocolNegotiationStatus.SERVER_NEWER, false, serverVersion, appVersion)
    else -> ProtocolNegotiation(ProtocolNegotiationStatus.SERVER_OLDER, false, serverVersion, appVersion)
}

/** `health.capabilities` 归一：缺字段/坏值 ⇒ supported=false + 空集；只留非空字符串（去空白）。 */
internal data class HealthCapabilities(val supported: Boolean, val values: Set<String>) {
    fun has(name: String): Boolean = values.contains(name.trim())
}

internal fun capabilitiesOf(raw: List<String>?): HealthCapabilities {
    if (raw == null) return HealthCapabilities(supported = false, values = emptySet())
    val clean = raw.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    return HealthCapabilities(supported = true, values = clean)
}

/**
 * 能力门（E7 真消费 health.capabilities）：
 * - 服务端已声明 capabilities 且不含 [name] ⇒ false（不发依赖该能力的可选字段）；
 * - 含 [name] 或 capabilities 未知（旧服务端 / 首连尚未拿到 health）⇒ true（保持原行为，不破坏兼容）。
 */
internal fun capabilityGateAllows(known: Boolean, values: Set<String>, name: String): Boolean =
    !known || values.contains(name.trim())

internal data class RetryDecision(val retry: Boolean, val delayMs: Long = 0L)

/** `Retry-After` 响应头（秒，可带小数）→ 毫秒；缺失/非法/负数 ⇒ null（不编造等待）。 */
internal fun parseRetryAfterHeaderMs(value: String?): Long? {
    val raw = value?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val seconds = raw.toDoubleOrNull() ?: return null
    if (!seconds.isFinite() || seconds < 0) return null
    return kotlin.math.ceil(seconds * 1000.0).toLong()
}

/** 可重试的安全幂等方法：非幂等写（prompt / create 等）绝不因 retryable 重发。 */
internal fun isSafeRetryMethod(method: String?): Boolean {
    val verb = method?.trim()?.uppercase() ?: return false
    return verb == "GET" || verb == "HEAD"
}

/**
 * 是否重试本次 HTTP 请求（契约 errorEnvelope.retry）：
 * - 只在 GET/HEAD 上重试一次（attempt >= 1 一律不重试）；
 * - `retryable` 显式布尔优先；旧服务端缺字段按 retryableStatuses（429 / 5xx）兜底；
 * - 等待：body `retryAfterMs` → `Retry-After` 头 → 默认 5000ms。
 */
internal fun planHttpRetry(
    method: String?,
    status: Int,
    retryable: Boolean?,
    retryAfterMs: Long? = null,
    retryAfterHeader: String? = null,
    attempt: Int = 0,
): RetryDecision {
    if (attempt >= 1) return RetryDecision(false)
    if (!isSafeRetryMethod(method)) return RetryDecision(false)
    val canRetry = retryable ?: (status == 429 || status >= 500)
    if (!canRetry) return RetryDecision(false)
    val bodyMs = retryAfterMs?.takeIf { it >= 0L }
    val headerMs = parseRetryAfterHeaderMs(retryAfterHeader)
    return RetryDecision(true, bodyMs ?: headerMs ?: DEFAULT_RETRY_AFTER_MS)
}

/** 统一 429 提示里的等待秒数（向上取整，至少 1 秒）。 */
internal fun retryAfterSeconds(ms: Long?): Long {
    val value = ms?.takeIf { it >= 0L } ?: DEFAULT_RETRY_AFTER_MS
    return maxOf(1L, kotlin.math.ceil(value / 1000.0).toLong())
}

/** 一次建会话/prompt 尝试的幂等键（失败重试复用、成功后清除；signature 变了重新生成）。 */
internal data class IdempotencyAttempt(val signature: String, val key: String)

/** 新幂等键（UUID 后缀保证唯一；非空字符串）。 */
internal fun newClientId(prefix: String = "android"): String =
    "$prefix-${java.util.UUID.randomUUID()}"

internal fun resolveIdempotencyAttempt(
    previous: IdempotencyAttempt?,
    signature: String,
    generate: () -> String,
): IdempotencyAttempt {
    if (previous != null && previous.signature == signature && previous.key.isNotBlank()) return previous
    return IdempotencyAttempt(signature, generate())
}

/** 成功收尾：只清匹配 key 的 attempt（迟到/并发回包不清掉后一次尝试的键）。 */
internal fun clearIdempotencyAttempt(previous: IdempotencyAttempt?, key: String): IdempotencyAttempt? =
    if (previous != null && previous.key == key) null else previous

/** 全局流 `live` 边界帧的摘要对账结果（E4）。 */
internal data class GlobalLiveSync(val reload: Boolean, val nextDigest: String?)

/**
 * 全局流 `live.sessionsDigest` 对账（契约 connection.globalStream.cursorField）：
 * - 首次边界只记基线不重拉；摘要变化或重连后的边界 ⇒ 重拉会话列表；
 * - 旧服务端无摘要（nextDigest=null）保留上次基线，不因缺字段丢基线。
 */
internal fun planGlobalLiveSync(
    previousDigest: String?,
    nextDigest: String?,
    reconnect: Boolean = false,
): GlobalLiveSync {
    val prev = previousDigest?.takeIf { it.isNotBlank() }
    val next = nextDigest?.takeIf { it.isNotBlank() }
    val changed = prev != null && next != null && next != prev
    return GlobalLiveSync(reload = reconnect || changed, nextDigest = next ?: prev)
}
