package dev.pi.hub

/**
 * 协议事件/错误码的具名常量（手写镜像，非生成物）。
 *
 * `ProtocolGenerated.EVENT_TYPES` / `ERROR_CODES` 是契约的取值域（生成器产物）；
 * 这里把同一批取值起名字，让 `when (type)` / `when (errorCode)` 分支不再散落裸字面量。
 * 值只许逐字等于生成集合里的那一项：`N4ProtocolLiteralTest` 逐条断言每个常量 ∈
 * EVENT_TYPES / ERROR_CODES（拼错或契约改名 ⇒ 红）；`check-ui.sh #100` 断言 ViewModel
 * 侧协议分支标签零裸字面量；`check-protocol.mjs` 从本文件解析常量→字面量映射来核对消费。
 */
object ProtocolConst {
    // ---------- 事件/错误码具名常量（backlog-p2-r1 lane A1 / N4） ----------
    // 与 `ProtocolGenerated.EVENT_TYPES` / `ERROR_CODES`（生成器产物）同一批取值的**具名常量镜像**，
    // 让 `when (type)` / `when (errorCode)` 的每个分支读得出名字，不再散落裸字面量。
    // 值只许逐字等于生成集合里的那一项：`N4ProtocolLiteralTest` 逐条断言每个常量 ∈
    // EVENT_TYPES / ERROR_CODES（拼错或契约改名 ⇒ 红），`check-ui.sh #100` 断言 ViewModel 侧
    // 的协议分支标签零裸字面量。

    const val EVENT_USER_MESSAGE = "user_message"
    const val EVENT_ASSISTANT_START = "assistant_start"
    const val EVENT_ASSISTANT_MESSAGE = "assistant_message"
    const val EVENT_TEXT_DELTA = "text_delta"
    const val EVENT_TEXT_END = "text_end"
    const val EVENT_THINKING_DELTA = "thinking_delta"
    const val EVENT_THINKING_END = "thinking_end"
    const val EVENT_THINKING_LEVEL = "thinking_level"
    const val EVENT_TOOL_CALL = "tool_call"
    const val EVENT_TOOL_START = "tool_start"
    const val EVENT_TOOL_PROGRESS = "tool_progress"
    const val EVENT_TOOL_END = "tool_end"
    const val EVENT_HEARTBEAT = "heartbeat"
    const val EVENT_CLOSED = "closed"
    const val EVENT_SESSION_ADDED = "session_added"
    const val EVENT_SESSION_DELETED = "session_deleted"
    const val EVENT_SESSION_RENAMED = "session_renamed"
    const val EVENT_UI_REQUEST = "ui_request"
    const val EVENT_BRIDGE_REQUEST = "bridge_request"
    const val EVENT_BRIDGE_RESOLVED = "bridge_resolved"
    const val EVENT_UI_NOTIFY = "ui_notify"
    const val EVENT_ERROR = "error"
    const val EVENT_SETTLED = "settled"
    const val EVENT_TURN_END = "turn_end"
    const val EVENT_QUEUE = "queue"
    const val EVENT_STATUS = "status"
    const val EVENT_RETRY = "retry"
    const val EVENT_RETRY_END = "retry_end"
    const val EVENT_COMPACTION_END = "compaction_end"
    const val EVENT_SUMMARIZATION_RETRY = "summarization_retry"
    const val EVENT_EXTENSION_ERROR = "extension_error"
    const val EVENT_USAGE = "usage"
    const val EVENT_ENTRY_APPENDED = "entry_appended"
    // dispatch-r12 §1.2b：全局 live 状态帧（session_live 增量 / live_sessions 快照）。
    const val EVENT_SESSION_LIVE = "session_live"
    const val EVENT_LIVE_SESSIONS = "live_sessions"

    const val ERROR_INVALID_CODE = "invalid_code"
    const val ERROR_CODE_USED = "code_used"
    const val ERROR_CODE_EXPIRED = "code_expired"
    const val ERROR_CODE_LOCKED = "code_locked"
    const val ERROR_RATE_LIMITED = "rate_limited"
    const val ERROR_INVALID_NAME = "invalid_name"
    const val ERROR_INVALID_PLATFORM = "invalid_platform"
    const val ERROR_DEVICE_REVOKED = "device_revoked"
    const val ERROR_BAD_SIGNATURE = "bad_signature"
    // dispatch-r12 U1/U2：活跃数量控制通道 / 会话不活跃标记的错误码（N4 同口径：值 ∈ 生成集合）。
    const val ERROR_INVALID_INACTIVE = "invalid_inactive"
    const val ERROR_INVALID_MAX_LIVE = "invalid_max_live"
    const val ERROR_INVALID_SETTINGS = "invalid_settings"
    const val ERROR_SESSION_NOT_FOUND = "session_not_found"
    // queue-reorder-r1 Stage 3：队列改序/切 kind 的错误码（值 ∈ 生成集合）。
    const val ERROR_INVALID_QUEUE_MOVE = "invalid_queue_move"
    const val ERROR_QUEUE_CONFLICT = "queue_conflict"
    const val ERROR_QUEUE_ENTRY_NOT_MOVABLE = "queue_entry_not_movable"
    // sudo-bridge-r1 Lane3：sudo bridge 回答端点错误码（值 ∈ 生成集合）。
    const val ERROR_UNKNOWN_BRIDGE_REQUEST = "unknown_bridge_request"
    const val ERROR_INVALID_BRIDGE_ANSWER = "invalid_bridge_answer"
    const val ERROR_INSECURE_BRIDGE_TRANSPORT = "insecure_bridge_transport"
}
