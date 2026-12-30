package dev.pi.hub

import java.net.URI

/**
 * 原生 pi 模型/网关配置的纯函数模型（意图 B-PI-1；client-pi-config-r1）。
 *
 * 与网页 `pi-hub-web/model-pi-config.js#piConfigSummary` / `#buildGatewayRequest` 同名同参同键，
 * 供跨端夹具直接比对；本文件**不含** Compose/Android 依赖，JVM 单测见 `PiConfigTest`。
 *
 * 安全口径：摘要输入里即便混入 `key.key` / `apiKey` 等字段，输出也不得带任何 key 明文；
 * 校验错误统一返回 i18n 键（`piConfig.err*`），不在这里本地化。
 */

internal const val PI_CONFIG_UNAVAILABLE_KEY = "piConfig.unavailable"

internal const val PI_CONFIG_KIND_BUILTIN = "builtin"
internal const val PI_CONFIG_KIND_CUSTOM = "custom"

internal const val PI_CONFIG_KEY_CONFIGURED = "configured"
internal const val PI_CONFIG_KEY_MISSING = "missing"
internal const val PI_CONFIG_KEY_UNKNOWN = "unknown"

internal const val PI_CONFIG_KEY_LABEL_CONFIGURED = "piConfig.keyConfigured"
internal const val PI_CONFIG_KEY_LABEL_MISSING = "piConfig.keyMissing"
internal const val PI_CONFIG_KEY_LABEL_UNKNOWN = "piConfig.keyUnknown"

private val PI_PROVIDER_ID_RE = Regex("^[A-Za-z0-9._-]{1,64}$")
private val PI_KEY_SOURCES = setOf("auth", "models", "env", "none")
private val PI_AUTH_KINDS = setOf("api_key", "oauth", "none")
private const val PI_GATEWAY_URL_MAX_LEN = 2048
private const val PI_API_KEY_MAX_LEN = 8192

/** 脱敏摘要默认模型：缺失/非法一律归一为空串。 */
data class PiConfigDefaults(
    val provider: String = "",
    val model: String = "",
)

/** 摘要里的一行 provider（已脱敏：只有 key 状态/来源，绝无明文）。 */
data class PiConfigRow(
    val id: String,
    val name: String,
    val kind: String,
    val baseUrl: String,
    val api: String,
    val modelsCount: Int,
    val keyState: String,
    val keySource: String,
    val keyLabelKey: String,
    val authKind: String,
    val authReady: Boolean,
    val writable: Boolean,
)

/** `piConfigSummary` 的规范输出（字段名即跨端夹具字段名）。 */
data class PiConfigSummary(
    val available: Boolean,
    val errorKey: String?,
    val defaults: PiConfigDefaults,
    val rows: List<PiConfigRow>,
    val warnings: List<String>,
)

/** 一次 GET/PUT 响应解析出的摘要 + 乐观锁版本。 */
data class PiConfigView(
    val rev: String = "",
    val summary: PiConfigSummary = piConfigSummary(null),
)

/** `buildGatewayRequest` 的输出：`request` 仅在 `ok` 时非空（失败不发送半成品）。 */
internal data class PiGatewayRequestResult(
    val ok: Boolean,
    val request: Map<String, Any?>?,
    val errors: List<String>,
)

private fun unavailableSummary(): PiConfigSummary = PiConfigSummary(
    available = false,
    errorKey = PI_CONFIG_UNAVAILABLE_KEY,
    defaults = PiConfigDefaults(),
    rows = emptyList(),
    warnings = emptyList(),
)

private fun trimmedString(value: Any?): String = (value as? String)?.trim().orEmpty()

/**
 * 服务端脱敏摘要 → 展示模型。
 *
 * 口径：
 * - 输入 null / 非对象 / `ok !== true` / `providers` 非数组 ⇒ 统一不可用态（绝不把坏数据当已配置）；
 * - `providers` 按原顺序遍历，跳过非对象、缺 id 或不匹配 `[A-Za-z0-9._-]{1,64}` 的无效项；
 * - key 只输出状态/来源；即使输入夹带 `key.key` 也不读取、不输出；
 * - `defaults` 缺失或坏值归一为 `{provider:"", model:""}`；`warnings` 只保留非空字符串。
 */
@Suppress("UNCHECKED_CAST")
internal fun piConfigSummary(input: Any?): PiConfigSummary {
    val obj = input as? Map<*, *> ?: return unavailableSummary()
    if (obj["ok"] != true) return unavailableSummary()
    val providers = obj["providers"] as? List<*> ?: return unavailableSummary()

    val defaultsObj = obj["defaults"] as? Map<*, *>
    val defaults = PiConfigDefaults(
        provider = trimmedString(defaultsObj?.get("provider")),
        model = trimmedString(defaultsObj?.get("model")),
    )

    val rows = ArrayList<PiConfigRow>(providers.size)
    for (raw in providers) {
        val p = raw as? Map<*, *> ?: continue
        val id = trimmedString(p["id"])
        if (!PI_PROVIDER_ID_RE.matches(id)) continue

        val kindRaw = trimmedString(p["kind"]).lowercase()
        val kind = when (kindRaw) {
            PI_CONFIG_KIND_CUSTOM -> PI_CONFIG_KIND_CUSTOM
            PI_CONFIG_KIND_BUILTIN -> PI_CONFIG_KIND_BUILTIN
            else -> if (id.startsWith("custom.")) PI_CONFIG_KIND_CUSTOM else PI_CONFIG_KIND_BUILTIN
        }
        val name = trimmedString(p["name"]).ifEmpty { id }
        val baseUrl = trimmedString(p["baseUrl"])
        val api = trimmedString(p["api"])
        val modelsCount = when (val rawCount = p["modelsCount"]) {
            is Number -> rawCount.toInt().coerceAtLeast(0)
            is String -> rawCount.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
            else -> 0
        }

        val keyObj = p["key"] as? Map<*, *>
        val configured = keyObj?.get("configured")
        val keyState = when (configured) {
            true -> PI_CONFIG_KEY_CONFIGURED
            false -> PI_CONFIG_KEY_MISSING
            else -> PI_CONFIG_KEY_UNKNOWN
        }
        val keySourceRaw = trimmedString(keyObj?.get("source")).lowercase()
        val keySource = if (keySourceRaw in PI_KEY_SOURCES) keySourceRaw else "none"
        val keyLabelKey = when (keyState) {
            PI_CONFIG_KEY_CONFIGURED -> PI_CONFIG_KEY_LABEL_CONFIGURED
            PI_CONFIG_KEY_MISSING -> PI_CONFIG_KEY_LABEL_MISSING
            else -> PI_CONFIG_KEY_LABEL_UNKNOWN
        }

        val authObj = p["auth"] as? Map<*, *>
        val authKindRaw = trimmedString(authObj?.get("kind")).lowercase()
        val authKind = if (authKindRaw in PI_AUTH_KINDS) authKindRaw else "none"
        val authReady = authObj?.get("ready") == true

        rows += PiConfigRow(
            id = id,
            name = name,
            kind = kind,
            baseUrl = baseUrl,
            api = api,
            modelsCount = modelsCount,
            keyState = keyState,
            keySource = keySource,
            keyLabelKey = keyLabelKey,
            authKind = authKind,
            authReady = authReady,
            writable = p["writable"] == true,
        )
    }

    val warnings = (obj["warnings"] as? List<*>)
        ?.mapNotNull { raw -> (raw as? String)?.trim()?.takeIf { it.isNotEmpty() } }
        ?: emptyList()

    return PiConfigSummary(
        available = true,
        errorKey = null,
        defaults = defaults,
        rows = rows,
        warnings = warnings,
    )
}

/** `piConfigSummary` 的规范字段 Map（跨端夹具比对用；键顺序与字段集固定）。 */
internal fun PiConfigSummary.toMap(): Map<String, Any?> = linkedMapOf(
    "available" to available,
    "errorKey" to errorKey,
    "defaults" to linkedMapOf(
        "provider" to defaults.provider,
        "model" to defaults.model,
    ),
    "rows" to rows.map { row ->
        linkedMapOf(
            "id" to row.id,
            "name" to row.name,
            "kind" to row.kind,
            "baseUrl" to row.baseUrl,
            "api" to row.api,
            "modelsCount" to row.modelsCount,
            "keyState" to row.keyState,
            "keySource" to row.keySource,
            "keyLabelKey" to row.keyLabelKey,
            "authKind" to row.authKind,
            "authReady" to row.authReady,
            "writable" to row.writable,
        )
    },
    "warnings" to warnings,
)

/** GET/PUT 响应（JSON 转成的普通 Map）→ 视图；`rev` 缺失归一为空串。 */
internal fun piConfigViewOf(input: Any?): PiConfigView {
    val rev = trimmedString((input as? Map<*, *>)?.get("rev"))
    return PiConfigView(rev = rev, summary = piConfigSummary(input))
}

/**
 * 网关 URL 校验：仅 `http`/`https`、必须有主机、禁 `user:pass@`（userinfo）、长度 ≤2048。
 * 输入已由调用方 trim；内嵌空白/控制字符一律拒绝。
 */
internal fun isValidGatewayUrl(raw: String): Boolean {
    if (raw.isEmpty() || raw.length > PI_GATEWAY_URL_MAX_LEN) return false
    if (raw.any { it.isWhitespace() || it.isISOControl() }) return false
    val uri = runCatching { URI(raw) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    if (scheme != "http" && scheme != "https") return false
    val authority = uri.rawAuthority ?: return false
    if (authority.contains('@') || uri.rawUserInfo != null) return false
    if (uri.host.isNullOrBlank()) return false
    if (uri.port > 65535) return false
    return true
}

/**
 * 表单 → `PUT /v1/pi/model-config/gateway` 请求体（纯校验，不发网）。
 *
 * 输入字段：`{rev, provider, baseUrl, apiKey, clearKey, api, models}`。
 * 错误键按以下顺序追加：`piConfig.errRev` → `errProvider` → `errUrl` → `errKey` →
 * `errKeyClearConflict` → `errApi` → `errModels`；任一错误 ⇒ `ok=false` 且 `request=null`。
 *
 * 语义：`apiKey` 省略/`null`/`""` = 保持原 key；空白串/非字符串/超长/含 NUL = errKey；
 * `clearKey:true` 与「给了 key」互斥；`api` 空白省略、否则 trim；`models` 为 null 省略，
 * 否则必须是非空对象数组（每项非空字符串 id），输出归一为只含 `{id}` 的数组。
 */
internal fun buildGatewayRequest(input: Any?): PiGatewayRequestResult {
    val form = input as? Map<*, *> ?: emptyMap<String, Any?>()
    val errors = ArrayList<String>()

    val revRaw = form["rev"]
    val rev = trimmedString(revRaw)
    if (revRaw !is String || rev.isEmpty()) errors += "piConfig.errRev"

    val provider = trimmedString(form["provider"])
    if (!PI_PROVIDER_ID_RE.matches(provider)) errors += "piConfig.errProvider"

    val baseUrl = trimmedString(form["baseUrl"])
    if (!isValidGatewayUrl(baseUrl)) errors += "piConfig.errUrl"

    val keyRaw = form["apiKey"]
    val keyPresent = keyRaw != null && !(keyRaw is String && keyRaw.isEmpty())
    var apiKey: String? = null
    when {
        keyRaw == null -> Unit
        keyRaw !is String -> errors += "piConfig.errKey"
        keyRaw.isEmpty() -> Unit
        keyRaw.isBlank() -> errors += "piConfig.errKey"
        keyRaw.length > PI_API_KEY_MAX_LEN -> errors += "piConfig.errKey"
        keyRaw.contains('\u0000') -> errors += "piConfig.errKey"
        else -> apiKey = keyRaw
    }

    val clearKey = form["clearKey"] == true
    if (clearKey && keyPresent) errors += "piConfig.errKeyClearConflict"

    val apiRaw = form["api"]
    var api: String? = null
    when (apiRaw) {
        null -> Unit
        !is String -> errors += "piConfig.errApi"
        else -> {
            if (apiRaw.isNotEmpty()) {
                val trimmed = apiRaw.trim()
                if (trimmed.isEmpty()) errors += "piConfig.errApi" else api = trimmed
            }
        }
    }

    val modelsRaw = form["models"]
    var models: List<Map<String, String>>? = null
    if (modelsRaw != null) {
        val arr = modelsRaw as? List<*>
        if (arr == null || arr.isEmpty()) {
            errors += "piConfig.errModels"
        } else {
            val normalized = ArrayList<Map<String, String>>(arr.size)
            var valid = true
            for (raw in arr) {
                val item = raw as? Map<*, *>
                val id = trimmedString(item?.get("id"))
                if (item == null || id.isEmpty()) {
                    valid = false
                    break
                }
                normalized += linkedMapOf("id" to id)
            }
            if (valid) models = normalized else errors += "piConfig.errModels"
        }
    }

    if (errors.isNotEmpty()) {
        return PiGatewayRequestResult(ok = false, request = null, errors = errors)
    }

    val request = LinkedHashMap<String, Any?>()
    request["rev"] = rev
    request["provider"] = provider
    request["baseUrl"] = baseUrl
    if (apiKey != null) request["apiKey"] = apiKey
    if (clearKey) request["clearKey"] = true
    if (api != null) request["api"] = api
    if (models != null) request["models"] = models
    return PiGatewayRequestResult(ok = true, request = request, errors = emptyList())
}

/** `buildGatewayRequest` 结果的规范字段 Map（跨端夹具比对用）。 */
internal fun PiGatewayRequestResult.toMap(): Map<String, Any?> = linkedMapOf(
    "ok" to ok,
    "request" to request,
    "errors" to errors,
)

/**
 * pi-model-config 端点失败 → 可读文案（403 给授权引导；409 冲突/坏文件；404 旧服务端）。
 * 不把 key/响应体拼进错误文案。
 */
internal fun piConfigErrorText(err: Throwable): String {
    if (err !is HubHttpException) {
        val message = err.message?.trim().orEmpty()
        return if (message.isNotEmpty()) message else Strings.t("piConfig.error.requestFailed")
    }
    return when {
        err.code == 403 -> Strings.t("piConfig.error.forbidden")
        err.errorCode == "pi_config_conflict" -> Strings.t("piConfig.error.conflict")
        err.errorCode == "pi_config_corrupt" -> Strings.t("piConfig.error.corrupt")
        err.errorCode == "pi_provider_not_found" -> Strings.t("piConfig.error.providerNotFound")
        err.errorCode == "pi_config_invalid" -> Strings.t("piConfig.error.invalid", "message" to (err.message ?: ""))
        err.errorCode == "pi_config_read_failed" ->
            Strings.t("piConfig.error.readFailed", "message" to (err.message ?: ""))
        err.errorCode == "pi_config_write_failed" ->
            Strings.t("piConfig.error.writeFailed", "message" to (err.message ?: ""))
        err.code == 404 -> Strings.t("piConfig.error.unsupported")
        err.code == 409 -> Strings.t("piConfig.error.conflict")
        else -> Strings.errorText(err.errorCode, err.message)
    }
}
