package dev.pi.hub

/**
 * sudo bridge 请求（`bridge_request` / `bridge_resolved`）的作答载荷与错误映射纯函数
 * （sudo-bridge-r1 Lane3；与 web `bridge-request.js` 同一套契约语义）。
 *
 * 契约（`pi-hub-server/packages/protocol/endpoints.json#session-bridge-answer`）：
 * - confirm：`{confirmed:true}` 允许 / `{confirmed:false}` 拒绝；
 * - password：`{password:string}`（空串禁止提交）；
 * - 取消（按钮 / 系统返回 / Esc）：`{cancelled:true}`。
 * 密码只作为本次 payload 参数传递，不进入任何状态/日志/持久化。
 */

/** 服务端 `bridge_request.timeout` 缺省时的兜底 TTL（DESIGN §3.2.5：默认 120s）。 */
const val BRIDGE_DEFAULT_TIMEOUT_MS: Long = 120_000L

/** `bridge_request.timeout` 归一：有效正数原样用，缺省/坏值回落到默认 120s。 */
fun bridgeRequestTimeoutMs(raw: Long?): Long = if (raw != null && raw > 0L) raw else BRIDGE_DEFAULT_TIMEOUT_MS

/**
 * 统一作答载荷派发：
 * - action ∈ allow|reject 只对 confirm 有效；
 * - action=submit 只对 password 且非空有效（空串返回 null，UI 也不允许提交）；
 * - action=cancel 对确认与密码都返回 `{cancelled:true}`。
 */
fun bridgeRequestPayload(kind: String, action: String, value: String? = null): Map<String, Any?>? = when (action) {
    "cancel" -> mapOf("cancelled" to true)
    "allow" -> if (kind == "confirm") mapOf("confirmed" to true) else null
    "reject" -> if (kind == "confirm") mapOf("confirmed" to false) else null
    "submit" -> if (kind == "password" && !value.isNullOrEmpty()) mapOf("password" to value) else null
    else -> null
}

/**
 * 提交失败 → i18n 键：409/404（过期/已处理/会话已失效）与 400/403 用专用键；
 * 其他失败返回 null（调用方走 `bridge.answerFailed` 兜底）。绝不把提交内容拼进消息。
 */
fun bridgeRequestErrorKey(status: Int, errorCode: String?): String? = when {
    errorCode == "unknown_bridge_request" || status == 409 || status == 404 -> "error.unknown_bridge_request"
    errorCode == "invalid_bridge_answer" || status == 400 -> "error.invalid_bridge_answer"
    errorCode == "insecure_bridge_transport" || status == 403 -> "error.insecure_bridge_transport"
    else -> null
}
