package dev.pi.hub

// 由 pi-hub-protocol 生成器（protocol/bin/gen.mjs）生成，勿手改。
// 契约：protocol/endpoints.json（sha256 c13f30b0fdceeb6a9fe5e2f1a4182cf86494bf09f1a08279ea81caf7fd27bb2e）· protocolVersion 1
// 重新生成：node protocol/bin/gen.mjs --write

/**
 * 协议常量（全部由契约派生，别在这里手写值）。
 *
 * 连接常量是断网时的唯一依据：心跳间隔、静默判死窗口、环形缓冲窗口、指数退避基数/上限。
 * `BOUNDARY_FRAME`/`GAP_FRAME` 是无 `id:` 行的边界帧与缺口帧的 data `type`（帧类型判别用它们，不要写字面量）。
 */
object ProtocolGenerated {
    const val VERSION = 1

    /** data `live` = 权威边界帧（之前都是回放；`epoch` 变则游标归零）。 */
    const val BOUNDARY_FRAME = "live"

    /** 回放缺口帧（先 gap 再 live；客户端把游标置为 latestSeq 并全量重拉历史）。 */
    const val GAP_FRAME = "gap"

    const val HEARTBEAT_MS: Long = 15000L
    const val SILENCE_MS: Long = 75000L
    const val RING_MAX = 2000
    const val RECONNECT_BASE_MS: Long = 2000L
    const val RECONNECT_MAX_MS: Long = 10000L

    /** 契约 events[].type（38 条，含 clients 为空的内部事件）。 */
    val EVENT_TYPES: Set<String> = setOf(
        "agent_end",
        "assistant_message",
        "assistant_start",
        "closed",
        "compaction_end",
        "entry_appended",
        "error",
        "extension_error",
        "forked",
        "gap",
        "heartbeat",
        "live",
        "queue",
        "ready",
        "retry",
        "retry_end",
        "live_sessions",
        "session_live",
        "session_added",
        "session_renamed",
        "session_deleted",
        "settled",
        "status",
        "summarization_retry",
        "text_delta",
        "text_end",
        "thinking_delta",
        "thinking_end",
        "thinking_level",
        "tool_call",
        "tool_end",
        "tool_progress",
        "tool_start",
        "turn_end",
        "ui_notify",
        "ui_request",
        "usage",
        "user_message"
    )

    /** 契约 errors[].code（107 条）。 */
    val ERROR_CODES: Set<String> = setOf(
        "admin_requires_token",
        "already_approved",
        "already_denied",
        "ambiguous_device",
        "attached_read_only",
        "bad_signature",
        "bad_totp",
        "boot_config_invalid",
        "brief_too_large",
        "brief_too_short",
        "busy",
        "code_exhausted",
        "code_expired",
        "code_locked",
        "code_used",
        "compact_unavailable",
        "csrf",
        "cwd_missing",
        "device_revoked",
        "devices_file_corrupt",
        "empty_message",
        "file_not_found",
        "follow_up_rejected",
        "fork_anchor_unresolved",
        "from_not_found",
        "invalid_before",
        "invalid_code",
        "invalid_command_args",
        "invalid_command_text",
        "invalid_confirm",
        "invalid_device",
        "invalid_dir",
        "invalid_limit",
        "invalid_inactive",
        "invalid_path",
        "invalid_max_live",
        "invalid_mode",
        "invalid_name",
        "invalid_pair_id",
        "invalid_platform",
        "invalid_public_key",
        "invalid_queue_index",
        "invalid_queue_kind",
        "invalid_queue_text",
        "invalid_root",
        "invalid_session",
        "invalid_session_id",
        "invalid_session_ttl",
        "invalid_setting",
        "invalid_settings",
        "invalid_streaming_behavior",
        "invalid_text",
        "invalid_token",
        "ip_not_allowed",
        "local_only",
        "native_command_not_implemented",
        "no_route",
        "not_a_dir",
        "not_a_file",
        "not_alive",
        "not_live",
        "nothing_to_export",
        "old_busy",
        "pair_code_exhausted",
        "pair_expired",
        "pair_queue_full",
        "pair_token_expired",
        "path_not_allowed",
        "pi_stdin_closed",
        "primary_token_required",
        "prompt_rejected",
        "queue_rewrite_failed",
        "rate_limited",
        "read_only_session",
        "replay",
        "same_session",
        "self_update_disabled",
        "server_no_steer",
        "session_closed",
        "session_files_disabled",
        "session_files_require_token",
        "session_locked",
        "session_not_found",
        "session_required",
        "session_token_forbidden",
        "spawn_failed",
        "stale_cursor",
        "stale_history_cursor",
        "stale_timestamp",
        "steer_rejected",
        "too_many_attempts",
        "too_many_codes",
        "too_many_live",
        "unauthorized",
        "unknown_anchor",
        "unknown_device",
        "unknown_entry",
        "unknown_native_command",
        "unknown_pair",
        "unknown_pair_code",
        "unknown_restart_id",
        "unknown_run",
        "unknown_session",
        "unknown_ui_request",
        "unknown_update_id",
        "unsupported_native_command",
        "web_disabled"
    )
}
