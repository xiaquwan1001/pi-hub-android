package dev.pi.hub

/**
 * 扩展 UI 请求状态机与载荷语义（client-audit P1-1）：web `pi-hub-web/model-ui-request.js`
 * 镜像同一套纯规则（跨端夹具 `fixtures/intents/ui-request.json`）。
 *
 * 冻结语义（对齐 pi `answerUi`）：
 * - confirm 允许 `{confirmed:true}`、拒绝 `{confirmed:false}`；`{cancelled:true}` 只表示取消/关闭。
 * - select / input / editor 作答一律 `{value:string}`。
 * - 队列只呈现队首；已答/已过期 id 记入 answered 做幂等去重（since 回放/重连补发不重复弹）。
 */

/** 统一作答载荷派发：method ∈ confirm|select|input|editor，action ∈ allow|reject|submit|cancel。 */
fun uiRequestPayload(method: String, action: String, value: String? = null): Map<String, Any?>? = when (action) {
    "cancel" -> mapOf("cancelled" to true)
    "allow" -> if (method == "confirm") mapOf("confirmed" to true) else null
    "reject" -> if (method == "confirm") mapOf("confirmed" to false) else null
    "submit" ->
        if (method == "select" || method == "input" || method == "editor") {
            mapOf("value" to (value ?: ""))
        } else {
            null
        }
    else -> null
}

/** 入队 / 作答 / 取消 / 过期状态转移的结果（queue 保序，answered 记已处理 id）。 */
data class UiRequestQueueState(
    val queue: List<String>,
    val answered: List<String>,
)

/**
 * 入队 / 作答 / 取消 / 过期状态转移（返回新 state，不改入参）：
 * - enqueue：空白 uiId 或已出现于 answered/queue ⇒ 原样返回（去重）；
 * - answer/cancel：从 queue 移除并记入 answered（下一条自动顶到队首）；
 * - expire：只在 queue 中存在时移除并记入 answered，否则原样返回。
 */
fun uiRequestApply(queue: List<String>, answered: List<String>, op: String, uiId: String): UiRequestQueueState {
    val id = uiId
    if (id.isBlank()) return UiRequestQueueState(queue, answered)
    if (op == "enqueue") {
        if (answered.contains(id) || queue.contains(id)) return UiRequestQueueState(queue, answered)
        return UiRequestQueueState(queue + id, answered)
    }
    val inQueue = queue.contains(id)
    if (op == "expire" && !inQueue) return UiRequestQueueState(queue, answered)
    val nextQueue = queue.filterNot { it == id }
    val nextAnswered = if (answered.contains(id)) answered else answered + id
    return UiRequestQueueState(nextQueue, nextAnswered)
}

/** timeoutMs 倒计时剩余毫秒：无 timeout（null/<=0）返回 null，到点后钳到 0。 */
fun uiRequestRemainingMs(receivedAt: Long, timeoutMs: Long?, nowMs: Long): Long? {
    val total = timeoutMs ?: return null
    if (total <= 0L) return null
    val left = receivedAt + total - nowMs
    return if (left > 0L) left else 0L
}

/** timeout 是否已到期（无 timeout 永不到期）。 */
fun uiRequestExpired(receivedAt: Long, timeoutMs: Long?, nowMs: Long): Boolean {
    val left = uiRequestRemainingMs(receivedAt, timeoutMs, nowMs)
    return left != null && left <= 0L
}

/** 作答失败错误键：409 / unknown_ui_request 用专用键，其余返回 null（调用方走各自通用兜底）。 */
fun uiRequestErrorKey(status: Int, errorCode: String?): String? =
    if (errorCode == "unknown_ui_request" || status == 409) "error.unknown_ui_request" else null
