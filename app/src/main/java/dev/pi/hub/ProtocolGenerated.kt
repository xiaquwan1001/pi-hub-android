package dev.pi.hub

// 由 pi-hub-protocol 生成器（protocol/bin/gen.mjs）生成，勿手改。
// 契约：protocol/endpoints.json（sha256 7ecce891ec9e982e1eb885648dff44aea0a8207890f97902533220eda3fe8ba5）· protocolVersion 1
// 重新生成：node protocol/bin/gen.mjs --write

/**
 * 协议常量（全部由契约派生，别在这里手写值）。
 *
 * 连接常量是断网时的唯一依据：心跳间隔、静默判死窗口、环形缓冲窗口、指数退避基数/上限。
 * `BOUNDARY_FRAME`/`GAP_FRAME` 是无 `id:` 行的边界帧与缺口帧的 data `type`（帧类型判别用它们，不要写字面量）。
 */
object ProtocolGenerated {
    const val VERSION = 1

    /** 字段 schema 节点（由契约 events[].fields / endpoints[].request|response.fields 派生）。 */
    data class ProtoField(
        val name: String,
        val type: String,
        val required: Boolean,
        val nullable: Boolean,
        val items: ProtoField? = null,
        val fields: List<ProtoField> = emptyList()
    )

    /** 端点请求/响应字段表（只含声明了字段面的端点；未声明侧是空表）。 */
    data class EndpointFields(
        val request: List<ProtoField>,
        val response: List<ProtoField>
    )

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

    /** 契约 endpoints[].id → path 模板（79 条，按契约顺序；`:name` 占位符）。 */
    val ENDPOINT_PATHS: Map<String, String> = mapOf(
        "health" to "/v1/health",
        "web-login" to "/v1/web/login",
        "web-session" to "/v1/web/session",
        "web-csrf" to "/v1/web/csrf",
        "web-logout" to "/v1/web/logout",
        "web-sessions-list" to "/v1/web/sessions",
        "web-sessions-revoke" to "/v1/web/sessions/:id",
        "web-otp-create" to "/v1/web/otp",
        "web-otp-redeem" to "/v1/web/otp/redeem",
        "pair-code" to "/v1/pair/code",
        "pair-claim" to "/v1/pair/claim",
        "pair-request" to "/v1/pair/request",
        "pair-status" to "/v1/pair/status",
        "pair-pending" to "/v1/pair/pending",
        "pair-approve" to "/v1/pair/approve",
        "pair-deny" to "/v1/pair/deny",
        "devices-list" to "/v1/devices",
        "devices-revoke" to "/v1/devices/:id",
        "settings-get" to "/v1/settings",
        "settings-set" to "/v1/settings",
        "reach" to "/v1/reach",
        "update-check" to "/v1/update",
        "models" to "/v1/models",
        "extensions" to "/v1/extensions",
        "plugins" to "/v1/plugins",
        "sessions-list" to "/v1/sessions",
        "sessions-create" to "/v1/sessions",
        "workspaces" to "/v1/workspaces",
        "workspaces-inactive" to "/v1/workspaces/inactive",
        "session-inactive" to "/v1/sessions/:id/inactive",
        "subagents" to "/v1/subagents",
        "subagent-steer" to "/v1/subagents/:runId/steer",
        "handoff-capability" to "/v1/handoff",
        "handoff" to "/v1/handoff",
        "commands" to "/v1/commands",
        "upload" to "/v1/upload",
        "thinking-defaults" to "/v1/thinking",
        "files" to "/v1/files",
        "files-head" to "/v1/files",
        "files-list" to "/v1/files/list",
        "workspace" to "/v1/workspace",
        "doctor" to "/v1/doctor",
        "session-detail" to "/v1/sessions/:id",
        "session-delete" to "/v1/sessions/:id",
        "session-history" to "/v1/sessions/:id/history",
        "session-marks" to "/v1/sessions/:id/marks",
        "session-stats" to "/v1/sessions/:id/stats",
        "session-entries" to "/v1/sessions/:id/entries",
        "session-state" to "/v1/sessions/:id/state",
        "session-thinking-get" to "/v1/sessions/:id/thinking",
        "session-events" to "/v1/sessions/:id/events",
        "global-events" to "/v1/events",
        "session-prompt" to "/v1/sessions/:id/prompt",
        "session-follow-up" to "/v1/sessions/:id/follow-up",
        "session-steer" to "/v1/sessions/:id/steer",
        "session-abort" to "/v1/sessions/:id/abort",
        "session-model" to "/v1/sessions/:id/model",
        "session-thinking-set" to "/v1/sessions/:id/thinking",
        "session-name" to "/v1/sessions/:id/name",
        "session-compact" to "/v1/sessions/:id/compact",
        "session-command" to "/v1/sessions/:id/command",
        "session-lease" to "/v1/sessions/:id/lease",
        "session-auto-compaction" to "/v1/sessions/:id/auto-compaction",
        "session-auto-retry" to "/v1/sessions/:id/auto-retry",
        "session-steering-mode" to "/v1/sessions/:id/steering-mode",
        "session-follow-up-mode" to "/v1/sessions/:id/follow-up-mode",
        "session-ui-answer" to "/v1/sessions/:id/ui/:uiId",
        "session-queue-clear" to "/v1/sessions/:id/queue/clear",
        "session-queue-remove" to "/v1/sessions/:id/queue/remove",
        "session-queue-update" to "/v1/sessions/:id/queue/update",
        "session-retry-abort" to "/v1/sessions/:id/retry/abort",
        "session-export" to "/v1/sessions/:id/export",
        "session-fork" to "/v1/sessions/:id/fork",
        "admin-status" to "/v1/admin/status",
        "admin-settings" to "/v1/admin/settings",
        "admin-restart" to "/v1/admin/restart",
        "admin-restart-state" to "/v1/admin/restart/:id",
        "admin-update" to "/v1/admin/update",
        "admin-update-state" to "/v1/admin/update/:id"
    )

    /** 契约 events[].fields（38 条事件字段 schema；required/nullable 显式）。 */
    val EVENT_FIELDS: Map<String, List<ProtoField>> = mapOf(
        "agent_end" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "willRetry", type = "boolean", required = true, nullable = false)
        ),
        "assistant_message" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "text", type = "string", required = true, nullable = false),
            ProtoField(name = "thinking", type = "string", required = true, nullable = false),
            ProtoField(name = "ts", type = "string", required = true, nullable = false),
            ProtoField(name = "stopReason", type = "string", required = false, nullable = true),
            ProtoField(name = "usage", type = "object", required = true, nullable = true, fields = listOf(
                    ProtoField(name = "input", type = "integer", required = false, nullable = false),
                    ProtoField(name = "output", type = "integer", required = false, nullable = false),
                    ProtoField(name = "cacheRead", type = "integer", required = false, nullable = false),
                    ProtoField(name = "cacheWrite", type = "integer", required = false, nullable = false),
                    ProtoField(name = "reasoning", type = "integer", required = false, nullable = false),
                    ProtoField(name = "totalTokens", type = "integer", required = false, nullable = false),
                    ProtoField(name = "cost", type = "object", required = false, nullable = false, fields = listOf(
                            ProtoField(name = "total", type = "number", required = false, nullable = false)
                        ))
                )),
            ProtoField(name = "model", type = "string", required = true, nullable = true),
            ProtoField(name = "provider", type = "string", required = true, nullable = true),
            ProtoField(name = "durationMs", type = "integer", required = true, nullable = true),
            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "blockIndex", type = "integer", required = true, nullable = true)
        ),
        "assistant_start" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "ts", type = "string", required = true, nullable = false),
            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "blockIndex", type = "integer", required = true, nullable = true)
        ),
        "closed" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "reason", type = "string", required = true, nullable = false)
        ),
        "compaction_end" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "aborted", type = "boolean", required = true, nullable = false),
            ProtoField(name = "tokensBefore", type = "integer", required = true, nullable = true),
            ProtoField(name = "estimatedTokensAfter", type = "integer", required = true, nullable = true),
            ProtoField(name = "firstKeptEntryId", type = "string", required = true, nullable = true),
            ProtoField(name = "willRetry", type = "boolean", required = true, nullable = false),
            ProtoField(name = "errorMessage", type = "string", required = true, nullable = true)
        ),
        "entry_appended" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "entry", type = "object", required = true, nullable = false)
        ),
        "error" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "message", type = "string", required = true, nullable = false)
        ),
        "extension_error" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "extensionPath", type = "string", required = true, nullable = true),
            ProtoField(name = "event", type = "string", required = true, nullable = true),
            ProtoField(name = "error", type = "string", required = true, nullable = true)
        ),
        "forked" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "from", type = "string", required = true, nullable = false),
            ProtoField(name = "session", type = "object", required = true, nullable = false, fields = listOf(
                    ProtoField(name = "id", type = "string", required = true, nullable = false),
                    ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                    ProtoField(name = "name", type = "string", required = true, nullable = true),
                    ProtoField(name = "firstUserText", type = "string", required = true, nullable = true),
                    ProtoField(name = "model", type = "string", required = true, nullable = true),
                    ProtoField(name = "status", type = "string", required = true, nullable = false),
                    ProtoField(name = "ready", type = "boolean", required = true, nullable = false),
                    ProtoField(name = "isStreaming", type = "boolean", required = true, nullable = false),
                    ProtoField(name = "isCompacting", type = "boolean", required = true, nullable = false),
                    ProtoField(name = "sessionFile", type = "string", required = true, nullable = true),
                    ProtoField(name = "pid", type = "integer", required = true, nullable = true),
                    ProtoField(name = "startedAt", type = "string", required = true, nullable = false),
                    ProtoField(name = "lastActivity", type = "string", required = true, nullable = false),
                    ProtoField(name = "mode", type = "string", required = false, nullable = false),
                    ProtoField(name = "ownerPid", type = "integer", required = false, nullable = true)
                ))
        ),
        "gap" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "epoch", type = "string", required = true, nullable = false),
            ProtoField(name = "since", type = "integer", required = true, nullable = false),
            ProtoField(name = "oldestSeq", type = "integer", required = true, nullable = false),
            ProtoField(name = "latestSeq", type = "integer", required = true, nullable = false),
            ProtoField(name = "ts", type = "integer", required = true, nullable = false)
        ),
        "heartbeat" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "ts", type = "integer", required = true, nullable = false)
        ),
        "live" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "since", type = "integer", required = true, nullable = false),
            ProtoField(name = "ts", type = "integer", required = true, nullable = false),
            ProtoField(name = "epoch", type = "string", required = true, nullable = true)
        ),
        "queue" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "steering", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
            ProtoField(name = "followUp", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false))
        ),
        "ready" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "session", type = "object", required = true, nullable = false, fields = listOf(
                    ProtoField(name = "id", type = "string", required = true, nullable = false),
                    ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                    ProtoField(name = "name", type = "string", required = true, nullable = true),
                    ProtoField(name = "firstUserText", type = "string", required = true, nullable = true),
                    ProtoField(name = "model", type = "string", required = true, nullable = true),
                    ProtoField(name = "status", type = "string", required = true, nullable = false),
                    ProtoField(name = "ready", type = "boolean", required = true, nullable = false),
                    ProtoField(name = "isStreaming", type = "boolean", required = true, nullable = false),
                    ProtoField(name = "isCompacting", type = "boolean", required = true, nullable = false),
                    ProtoField(name = "sessionFile", type = "string", required = true, nullable = true),
                    ProtoField(name = "pid", type = "integer", required = true, nullable = true),
                    ProtoField(name = "startedAt", type = "string", required = true, nullable = false),
                    ProtoField(name = "lastActivity", type = "string", required = true, nullable = false),
                    ProtoField(name = "mode", type = "string", required = false, nullable = false),
                    ProtoField(name = "ownerPid", type = "integer", required = false, nullable = true)
                ))
        ),
        "retry" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "attempt", type = "integer", required = true, nullable = false),
            ProtoField(name = "maxAttempts", type = "integer", required = true, nullable = false),
            ProtoField(name = "delayMs", type = "integer", required = true, nullable = false),
            ProtoField(name = "error", type = "string", required = false, nullable = true)
        ),
        "retry_end" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "success", type = "boolean", required = true, nullable = false),
            ProtoField(name = "error", type = "string", required = true, nullable = true)
        ),
        "live_sessions" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "sessions", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "id", type = "string", required = true, nullable = false),
                        ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                        ProtoField(name = "live", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "status", type = "string", required = true, nullable = true),
                        ProtoField(name = "lastStatus", type = "string", required = true, nullable = false),
                        ProtoField(name = "isStreaming", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "isCompacting", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "updatedAt", type = "string", required = true, nullable = true),
                        ProtoField(name = "parked", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "liveness", type = "string", required = true, nullable = false),
                        ProtoField(name = "inactive", type = "boolean", required = true, nullable = false)
                    )))
        ),
        "session_live" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "id", type = "string", required = true, nullable = false),
            ProtoField(name = "cwd", type = "string", required = true, nullable = false),
            ProtoField(name = "live", type = "boolean", required = true, nullable = false),
            ProtoField(name = "status", type = "string", required = true, nullable = true),
            ProtoField(name = "lastStatus", type = "string", required = true, nullable = false),
            ProtoField(name = "isStreaming", type = "boolean", required = true, nullable = false),
            ProtoField(name = "isCompacting", type = "boolean", required = true, nullable = false),
            ProtoField(name = "updatedAt", type = "string", required = true, nullable = false),
            ProtoField(name = "ts", type = "integer", required = true, nullable = false),
            ProtoField(name = "parked", type = "boolean", required = true, nullable = false),
            ProtoField(name = "liveness", type = "string", required = true, nullable = false),
            ProtoField(name = "inactive", type = "boolean", required = true, nullable = false),
            ProtoField(name = "reason", type = "string", required = false, nullable = false)
        ),
        "session_added" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "session", type = "object", required = true, nullable = false, fields = listOf(
                    ProtoField(name = "id", type = "string", required = true, nullable = false),
                    ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                    ProtoField(name = "name", type = "string", required = true, nullable = true),
                    ProtoField(name = "firstUserText", type = "string", required = true, nullable = true),
                    ProtoField(name = "model", type = "string", required = true, nullable = true),
                    ProtoField(name = "status", type = "string", required = true, nullable = false),
                    ProtoField(name = "ready", type = "boolean", required = true, nullable = false),
                    ProtoField(name = "isStreaming", type = "boolean", required = true, nullable = false),
                    ProtoField(name = "isCompacting", type = "boolean", required = true, nullable = false),
                    ProtoField(name = "sessionFile", type = "string", required = true, nullable = true),
                    ProtoField(name = "pid", type = "integer", required = true, nullable = true),
                    ProtoField(name = "startedAt", type = "string", required = true, nullable = false),
                    ProtoField(name = "lastActivity", type = "string", required = true, nullable = false),
                    ProtoField(name = "mode", type = "string", required = false, nullable = false),
                    ProtoField(name = "ownerPid", type = "integer", required = false, nullable = true),
                    ProtoField(name = "lineage", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "parentId", type = "string", required = true, nullable = true),
                            ProtoField(name = "childIds", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                            ProtoField(name = "relation", type = "string", required = true, nullable = true),
                            ProtoField(name = "source", type = "string", required = true, nullable = true),
                            ProtoField(name = "at", type = "string", required = true, nullable = true),
                            ProtoField(name = "depth", type = "integer", required = true, nullable = false),
                            ProtoField(name = "kind", type = "string", required = true, nullable = true),
                            ProtoField(name = "goal", type = "string", required = false, nullable = true)
                        ))
                )),
            ProtoField(name = "lineage", type = "object", required = true, nullable = false, fields = listOf(
                    ProtoField(name = "parentId", type = "string", required = true, nullable = true),
                    ProtoField(name = "childIds", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                    ProtoField(name = "relation", type = "string", required = true, nullable = true),
                    ProtoField(name = "source", type = "string", required = true, nullable = true),
                    ProtoField(name = "at", type = "string", required = true, nullable = true),
                    ProtoField(name = "depth", type = "integer", required = true, nullable = false),
                    ProtoField(name = "kind", type = "string", required = true, nullable = true),
                    ProtoField(name = "goal", type = "string", required = false, nullable = true)
                )),
            ProtoField(name = "parentSessionId", type = "string", required = true, nullable = true),
            ProtoField(name = "reason", type = "string", required = true, nullable = false)
        ),
        "session_renamed" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "name", type = "string", required = true, nullable = true)
        ),
        "session_deleted" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "id", type = "string", required = true, nullable = false),
            ProtoField(name = "reason", type = "string", required = true, nullable = false)
        ),
        "settled" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "aborted", type = "boolean", required = true, nullable = false),
            ProtoField(name = "status", type = "string", required = true, nullable = false)
        ),
        "status" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "status", type = "string", required = true, nullable = true),
            ProtoField(name = "reason", type = "string", required = false, nullable = false),
            ProtoField(name = "isStreaming", type = "boolean", required = false, nullable = true),
            ProtoField(name = "isCompacting", type = "boolean", required = false, nullable = true),
            ProtoField(name = "replay", type = "boolean", required = false, nullable = false)
        ),
        "summarization_retry" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "phase", type = "string", required = true, nullable = false),
            ProtoField(name = "attempt", type = "integer", required = true, nullable = true),
            ProtoField(name = "maxAttempts", type = "integer", required = true, nullable = true),
            ProtoField(name = "delayMs", type = "integer", required = true, nullable = true),
            ProtoField(name = "error", type = "string", required = true, nullable = true),
            ProtoField(name = "source", type = "string", required = true, nullable = true),
            ProtoField(name = "reason", type = "string", required = true, nullable = true)
        ),
        "text_delta" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "index", type = "integer", required = true, nullable = true),
            ProtoField(name = "delta", type = "string", required = true, nullable = false),
            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "blockIndex", type = "integer", required = true, nullable = true)
        ),
        "text_end" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "index", type = "integer", required = true, nullable = true),
            ProtoField(name = "text", type = "string", required = true, nullable = false),
            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "blockIndex", type = "integer", required = true, nullable = true)
        ),
        "thinking_delta" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "index", type = "integer", required = true, nullable = true),
            ProtoField(name = "delta", type = "string", required = true, nullable = false),
            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "blockIndex", type = "integer", required = true, nullable = true)
        ),
        "thinking_end" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "index", type = "integer", required = true, nullable = true),
            ProtoField(name = "text", type = "string", required = true, nullable = false),
            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "blockIndex", type = "integer", required = true, nullable = true)
        ),
        "thinking_level" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "level", type = "string", required = true, nullable = false)
        ),
        "tool_call" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "id", type = "string", required = true, nullable = false),
            ProtoField(name = "name", type = "string", required = true, nullable = false),
            ProtoField(name = "args", type = "object", required = true, nullable = false),
            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "blockIndex", type = "integer", required = true, nullable = true)
        ),
        "tool_end" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "id", type = "string", required = true, nullable = false),
            ProtoField(name = "name", type = "string", required = true, nullable = false),
            ProtoField(name = "args", type = "object", required = true, nullable = false),
            ProtoField(name = "isError", type = "boolean", required = true, nullable = false),
            ProtoField(name = "durationMs", type = "integer", required = false, nullable = true),
            ProtoField(name = "preview", type = "string", required = true, nullable = false),
            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "blockIndex", type = "integer", required = true, nullable = true)
        ),
        "tool_progress" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "id", type = "string", required = true, nullable = false),
            ProtoField(name = "name", type = "string", required = true, nullable = false),
            ProtoField(name = "args", type = "object", required = true, nullable = false),
            ProtoField(name = "preview", type = "string", required = true, nullable = false),
            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "blockIndex", type = "integer", required = true, nullable = true)
        ),
        "tool_start" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "id", type = "string", required = true, nullable = false),
            ProtoField(name = "name", type = "string", required = true, nullable = false),
            ProtoField(name = "args", type = "object", required = true, nullable = false),
            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
            ProtoField(name = "blockIndex", type = "integer", required = true, nullable = true)
        ),
        "turn_end" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "usage", type = "object", required = true, nullable = true, fields = listOf(
                    ProtoField(name = "input", type = "integer", required = false, nullable = false),
                    ProtoField(name = "output", type = "integer", required = false, nullable = false),
                    ProtoField(name = "cacheRead", type = "integer", required = false, nullable = false),
                    ProtoField(name = "cacheWrite", type = "integer", required = false, nullable = false),
                    ProtoField(name = "reasoning", type = "integer", required = false, nullable = false),
                    ProtoField(name = "totalTokens", type = "integer", required = false, nullable = false),
                    ProtoField(name = "cost", type = "object", required = false, nullable = false, fields = listOf(
                            ProtoField(name = "total", type = "number", required = false, nullable = false)
                        ))
                )),
            ProtoField(name = "durationMs", type = "integer", required = true, nullable = true)
        ),
        "ui_notify" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "uiId", type = "string", required = true, nullable = false),
            ProtoField(name = "method", type = "string", required = true, nullable = true),
            ProtoField(name = "title", type = "string", required = true, nullable = true),
            ProtoField(name = "message", type = "string", required = true, nullable = true),
            ProtoField(name = "level", type = "string", required = true, nullable = true),
            ProtoField(name = "notifyType", type = "string", required = true, nullable = true),
            ProtoField(name = "statusKey", type = "string", required = true, nullable = true),
            ProtoField(name = "statusText", type = "string", required = true, nullable = true),
            ProtoField(name = "widgetKey", type = "string", required = true, nullable = true),
            ProtoField(name = "widgetLines", type = "array", required = true, nullable = true, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
            ProtoField(name = "widgetPlacement", type = "string", required = true, nullable = true),
            ProtoField(name = "text", type = "string", required = true, nullable = true)
        ),
        "ui_request" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "uiId", type = "string", required = true, nullable = false),
            ProtoField(name = "method", type = "string", required = true, nullable = false),
            ProtoField(name = "title", type = "string", required = true, nullable = true),
            ProtoField(name = "message", type = "string", required = true, nullable = true),
            ProtoField(name = "options", type = "array", required = true, nullable = true, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
            ProtoField(name = "placeholder", type = "string", required = true, nullable = true),
            ProtoField(name = "prefill", type = "string", required = true, nullable = true),
            ProtoField(name = "timeout", type = "integer", required = true, nullable = true)
        ),
        "usage" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "usage", type = "object", required = true, nullable = false, fields = listOf(
                    ProtoField(name = "input", type = "integer", required = false, nullable = false),
                    ProtoField(name = "output", type = "integer", required = false, nullable = false),
                    ProtoField(name = "cacheRead", type = "integer", required = false, nullable = false),
                    ProtoField(name = "cacheWrite", type = "integer", required = false, nullable = false),
                    ProtoField(name = "reasoning", type = "integer", required = false, nullable = false),
                    ProtoField(name = "totalTokens", type = "integer", required = false, nullable = false),
                    ProtoField(name = "cost", type = "object", required = false, nullable = false, fields = listOf(
                            ProtoField(name = "total", type = "number", required = false, nullable = false)
                        ))
                ))
        ),
        "user_message" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "text", type = "string", required = true, nullable = false),
            ProtoField(name = "ts", type = "string", required = true, nullable = false),
            ProtoField(name = "source", type = "string", required = false, nullable = false)
        )
    )

    /** 契约 endpoints[].request/response.fields（4 条端点字段 schema）。 */
    val ENDPOINT_FIELDS: Map<String, EndpointFields> = mapOf(
        "sessions-list" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "sessions", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "name", type = "string", required = true, nullable = true),
                            ProtoField(name = "preview", type = "string", required = true, nullable = true),
                            ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                            ProtoField(name = "model", type = "string", required = true, nullable = true),
                            ProtoField(name = "updatedAt", type = "string", required = true, nullable = false),
                            ProtoField(name = "createdAt", type = "string", required = true, nullable = false),
                            ProtoField(name = "live", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "status", type = "string", required = true, nullable = true),
                            ProtoField(name = "inactive", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "pid", type = "integer", required = false, nullable = true),
                            ProtoField(name = "parked", type = "boolean", required = false, nullable = false),
                            ProtoField(name = "liveness", type = "string", required = false, nullable = false),
                            ProtoField(name = "parentId", type = "string", required = false, nullable = false),
                            ProtoField(name = "handedOffTo", type = "string", required = false, nullable = false),
                            ProtoField(name = "lastStatus", type = "string", required = true, nullable = false),
                            ProtoField(name = "lineage", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "parentId", type = "string", required = true, nullable = true),
                                    ProtoField(name = "childIds", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                                    ProtoField(name = "relation", type = "string", required = true, nullable = true),
                                    ProtoField(name = "source", type = "string", required = true, nullable = true),
                                    ProtoField(name = "at", type = "string", required = true, nullable = true),
                                    ProtoField(name = "depth", type = "integer", required = true, nullable = false),
                                    ProtoField(name = "kind", type = "string", required = true, nullable = true),
                                    ProtoField(name = "goal", type = "string", required = false, nullable = true)
                                )),
                            ProtoField(name = "empty", type = "boolean", required = true, nullable = false)
                        ))),
                ProtoField(name = "total", type = "integer", required = true, nullable = false),
                ProtoField(name = "truncated", type = "boolean", required = true, nullable = false),
                ProtoField(name = "live", type = "boolean", required = false, nullable = false)
            )
        ),
        "workspaces" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "workspaces", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "path", type = "string", required = true, nullable = false),
                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                            ProtoField(name = "sessions", type = "integer", required = true, nullable = false),
                            ProtoField(name = "live", type = "integer", required = true, nullable = false),
                            ProtoField(name = "lastUsedAt", type = "string", required = true, nullable = true),
                            ProtoField(name = "inactive", type = "boolean", required = true, nullable = false)
                        ))),
                ProtoField(name = "total", type = "integer", required = true, nullable = false),
                ProtoField(name = "truncated", type = "boolean", required = true, nullable = false)
            )
        ),
        "workspaces-inactive" to EndpointFields(
            request = listOf(
                ProtoField(name = "path", type = "string", required = true, nullable = false),
                ProtoField(name = "inactive", type = "boolean", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "path", type = "string", required = true, nullable = false),
                ProtoField(name = "inactive", type = "boolean", required = true, nullable = false),
                ProtoField(name = "stopped", type = "integer", required = true, nullable = false),
                ProtoField(name = "failed", type = "integer", required = true, nullable = false)
            )
        ),
        "session-inactive" to EndpointFields(
            request = listOf(
                ProtoField(name = "inactive", type = "boolean", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "id", type = "string", required = true, nullable = false),
                ProtoField(name = "inactive", type = "boolean", required = true, nullable = false),
                ProtoField(name = "stopped", type = "integer", required = true, nullable = false)
            )
        )
    )
}
