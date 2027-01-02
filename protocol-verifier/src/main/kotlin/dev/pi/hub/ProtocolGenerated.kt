package dev.pi.hub

// 由协议生成器（packages/protocol/bin/gen.mjs）生成，勿手改。
// 契约：protocol/endpoints.json（sha256 95c19cb1d90e5625dca6361365565352b9fad29360d99373653288a42a5529b1）· protocolVersion 1
// 重新生成：node protocol/bin/gen.mjs --write

/**
 * 协议常量（全部由契约派生，别在这里手写值）。
 *
 * 连接常量是断网时的唯一依据：心跳间隔、静默判死窗口、环形缓冲窗口、指数退避基数/上限。
 * `BOUNDARY_FRAME`/`GAP_FRAME` 是无 `id:` 行的边界帧与缺口帧的 data `type`（帧类型判别用它们，不要写字面量）。
 */
object ProtocolGenerated {
    const val VERSION = 1

    /** 跨端共享业务常量（图片压缩 / 附件配额 / 搜索补拉 / 工作区档位；别在别处手写这些数字）。 */
    object Shared {
        const val IMAGE_MAX_EDGE: Int = 1568
        const val IMAGE_QUALITY: Int = 82
        const val ATTACHMENTS_MAX: Int = 5
        const val ATTACHMENTS_MAX_IMAGES: Int = 4
        const val ATTACHMENTS_MAX_BYTES: Long = 33554432L
        const val SEARCH_BACKFILL_MAX_PAGES: Int = 5
        const val SEARCH_BACKFILL_MAX_ROWS: Int = 400
        const val SEARCH_BACKFILL_ZERO_STREAK: Int = 2
        const val SEARCH_BACKFILL_PAGE_SIZE: Int = 100
        const val SEARCH_BACKFILL_DEBOUNCE_MS: Long = 250L
        val WORKSPACE_TIER_DAYS: List<Int> = listOf(7, 30)
        const val WORKSPACE_TIER_WARM_DAYS: Int = 7
        const val WORKSPACE_TIER_COLD_DAYS: Int = 30
        val SESSION_SEARCH_SCOPES: List<String> = listOf("title", "text", "id", "thinking", "tool")
        const val SESSION_SEARCH_MIN_QUERY: Int = 2
        const val SESSION_SEARCH_MAX_QUERY: Int = 200
        const val SESSION_SEARCH_LIMIT: Int = 20
        const val SESSION_SEARCH_LIMIT_MAX: Int = 50
        const val SESSION_SEARCH_SNIPPET_RADIUS: Int = 40
        const val SESSION_SEARCH_SNIPPET_MAX: Int = 140
        const val SESSION_SEARCH_MAX_SNIPPETS: Int = 3
        const val SESSION_SEARCH_MAX_FILES_PER_REQUEST: Int = 200
        const val SESSION_SEARCH_MAX_BYTES_PER_REQUEST: Long = 33554432L
        const val SESSION_SEARCH_MAX_FILE_BYTES: Long = 67108864L
        const val SESSION_SEARCH_RATE_PER_MINUTE: Int = 30
        const val SESSION_SEARCH_SCHEMA_VERSION: Int = 1
    }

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

    /** 契约 events[].type（40 条，含 clients 为空的内部事件）。 */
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
        "bridge_request",
        "bridge_resolved",
        "ui_request",
        "usage",
        "user_message"
    )

    /** 契约 errors[].code（150 条）。 */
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
        "invalid_q",
        "invalid_queue_index",
        "invalid_queue_kind",
        "invalid_queue_move",
        "invalid_queue_text",
        "invalid_root",
        "invalid_session",
        "invalid_session_id",
        "invalid_session_ttl",
        "invalid_setting",
        "invalid_settings",
        "invalid_since",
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
        "not_steerable",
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
        "queue_conflict",
        "queue_entry_not_movable",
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
        "web_disabled",
        "body_too_large",
        "commands_unavailable",
        "empty_body",
        "entries_failed",
        "export_path_invalid",
        "fork_failed",
        "invalid_enabled",
        "invalid_json",
        "invalid_level",
        "invalid_model",
        "invalid_session_name",
        "invalid_ui_answer",
        "models_unavailable",
        "invalid_resume_selection",
        "operator_required",
        "unknown_bridge_request",
        "invalid_bridge_answer",
        "insecure_bridge_transport",
        "invalid_boot_content",
        "workspace_not_found",
        "boot_read_failed",
        "boot_write_failed",
        "boot_validator_unavailable",
        "pi_config_invalid",
        "pi_provider_not_found",
        "pi_config_conflict",
        "pi_config_corrupt",
        "pi_config_read_failed",
        "pi_config_write_failed",
        "invalid_plugin_query",
        "invalid_plugin_source",
        "plugin_not_installed",
        "plugin_operation_busy",
        "plugin_search_failed",
        "plugin_install_failed",
        "plugin_remove_failed",
        "plugins_unavailable"
    )

    /** 契约 endpoints[].id → path 模板（95 条，按契约顺序；`:name` 占位符）。 */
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
        "plugins-search" to "/v1/plugins/search",
        "plugins-install" to "/v1/plugins/install",
        "plugins-remove" to "/v1/plugins/remove",
        "sessions-list" to "/v1/sessions",
        "sessions-search" to "/v1/sessions/search",
        "sessions-create" to "/v1/sessions",
        "workspaces" to "/v1/workspaces",
        "workspaces-inactive" to "/v1/workspaces/inactive",
        "ops-boot-list-get" to "/v1/ops/boot-list",
        "ops-boot-list-put" to "/v1/ops/boot-list",
        "workspaces-boot-inbox-get" to "/v1/workspaces/boot-inbox",
        "workspaces-boot-inbox-put" to "/v1/workspaces/boot-inbox",
        "pi-model-config-get" to "/v1/pi/model-config",
        "pi-model-config-gateway-put" to "/v1/pi/model-config/gateway",
        "usage" to "/v1/usage",
        "session-inactive" to "/v1/sessions/:id/inactive",
        "subagents" to "/v1/subagents",
        "subagent-steer" to "/v1/subagents/:runId/steer",
        "handoff-capability" to "/v1/handoff",
        "handoff" to "/v1/handoff",
        "commands" to "/v1/commands",
        "upload" to "/v1/upload",
        "thinking-defaults" to "/v1/thinking",
        "thinking-defaults-set" to "/v1/settings/session-defaults",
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
        "session-bridge-answer" to "/v1/sessions/:id/bridge/:reqId",
        "session-queue-clear" to "/v1/sessions/:id/queue/clear",
        "session-queue-get" to "/v1/sessions/:id/queue",
        "session-queue-move" to "/v1/sessions/:id/queue/move",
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
        "admin-update-state" to "/v1/admin/update/:id",
        "admin-diagnostics" to "/v1/admin/diagnostics"
    )

    /** 契约 events[].fields（40 条事件字段 schema；required/nullable 显式）。 */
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
            ProtoField(name = "errorMessage", type = "string", required = false, nullable = true),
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
            ProtoField(name = "epoch", type = "string", required = true, nullable = true),
            ProtoField(name = "sessionsDigest", type = "string", required = false, nullable = false)
        ),
        "queue" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "steering", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
            ProtoField(name = "followUp", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
            ProtoField(name = "items", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "id", type = "string", required = true, nullable = false),
                        ProtoField(name = "kind", type = "string", required = true, nullable = false),
                        ProtoField(name = "index", type = "integer", required = true, nullable = false),
                        ProtoField(name = "text", type = "string", required = true, nullable = false),
                        ProtoField(name = "source", type = "string", required = true, nullable = false),
                        ProtoField(name = "sourceTag", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "source", type = "string", required = true, nullable = false),
                                ProtoField(name = "kind", type = "string", required = true, nullable = true)
                            )),
                        ProtoField(name = "locked", type = "boolean", required = true, nullable = false)
                    ))),
            ProtoField(name = "version", type = "integer", required = false, nullable = false)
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
                        ProtoField(name = "inactive", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "waiting", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "expectWakeCount", type = "number", required = true, nullable = false)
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
            ProtoField(name = "waiting", type = "boolean", required = true, nullable = false),
            ProtoField(name = "expectWakeCount", type = "number", required = true, nullable = false),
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
        "bridge_request" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "reqId", type = "string", required = true, nullable = false),
            ProtoField(name = "kind", type = "string", required = true, nullable = false),
            ProtoField(name = "command", type = "string", required = true, nullable = false),
            ProtoField(name = "reason", type = "string", required = true, nullable = false),
            ProtoField(name = "timeout", type = "integer", required = true, nullable = true),
            ProtoField(name = "toolCallId", type = "string", required = true, nullable = true)
        ),
        "bridge_resolved" to listOf(
            ProtoField(name = "type", type = "string", required = true, nullable = false),
            ProtoField(name = "reqId", type = "string", required = true, nullable = false),
            ProtoField(name = "outcome", type = "string", required = true, nullable = false)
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
            ProtoField(name = "timeout", type = "integer", required = true, nullable = true),
            ProtoField(name = "masked", type = "boolean", required = false, nullable = false),
            ProtoField(name = "sensitive", type = "boolean", required = false, nullable = false)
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
            ProtoField(name = "source", type = "string", required = false, nullable = false),
            ProtoField(name = "attachments", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "type", type = "string", required = true, nullable = false),
                        ProtoField(name = "name", type = "string", required = true, nullable = false),
                        ProtoField(name = "path", type = "string", required = true, nullable = false),
                        ProtoField(name = "mimeType", type = "string", required = false, nullable = false)
                    ))),
            ProtoField(name = "entryId", type = "string", required = false, nullable = true)
        )
    )

    /** 契约 endpoints[].request/response.fields（59 条端点字段 schema）。 */
    val ENDPOINT_FIELDS: Map<String, EndpointFields> = mapOf(
        "health" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "protocolVersion", type = "integer", required = true, nullable = false),
                ProtoField(name = "capabilities", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "version", type = "string", required = true, nullable = false),
                ProtoField(name = "installedVersion", type = "string", required = true, nullable = true),
                ProtoField(name = "versionSkew", type = "boolean", required = true, nullable = false),
                ProtoField(name = "webAssetsVersion", type = "string", required = true, nullable = true),
                ProtoField(name = "webAssetsSkew", type = "boolean", required = true, nullable = false),
                ProtoField(name = "liveSessions", type = "integer", required = true, nullable = false),
                ProtoField(name = "parkedLive", type = "integer", required = true, nullable = false),
                ProtoField(name = "waitingLive", type = "number", required = false, nullable = false),
                ProtoField(name = "liveByLiveness", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "active", type = "integer", required = true, nullable = false),
                        ProtoField(name = "parked", type = "integer", required = true, nullable = false),
                        ProtoField(name = "inactive", type = "integer", required = true, nullable = false)
                    )),
                ProtoField(name = "autoStatus", type = "string", required = true, nullable = false),
                ProtoField(name = "liveLimit", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "value", type = "integer", required = true, nullable = false),
                        ProtoField(name = "source", type = "string", required = true, nullable = false),
                        ProtoField(name = "file", type = "string", required = true, nullable = false),
                        ProtoField(name = "error", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "idleMs", type = "number", required = true, nullable = false),
                ProtoField(name = "unknownEvents", type = "integer", required = true, nullable = false),
                ProtoField(name = "sessionLock", type = "string", required = true, nullable = false),
                ProtoField(name = "piVersion", type = "string", required = true, nullable = true),
                ProtoField(name = "piVersionCheckedAt", type = "string", required = true, nullable = true),
                ProtoField(name = "startedAt", type = "string", required = true, nullable = false),
                ProtoField(name = "restartId", type = "string", required = true, nullable = true),
                ProtoField(name = "interrupted", type = "integer", required = true, nullable = false),
                ProtoField(name = "listen", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "host", type = "string", required = true, nullable = false),
                        ProtoField(name = "port", type = "integer", required = true, nullable = false)
                    )),
                ProtoField(name = "tls", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "enabled", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "fingerprint256", type = "string", required = false, nullable = false),
                        ProtoField(name = "subject", type = "string", required = false, nullable = false),
                        ProtoField(name = "validTo", type = "string", required = false, nullable = false),
                        ProtoField(name = "selfSigned", type = "boolean", required = false, nullable = false)
                    ))
            )
        ),
        "devices-list" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "devices", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                            ProtoField(name = "platform", type = "string", required = false, nullable = true),
                            ProtoField(name = "createdAt", type = "string", required = false, nullable = true),
                            ProtoField(name = "lastSeenAt", type = "string", required = true, nullable = true),
                            ProtoField(name = "revoked", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "fingerprintShort", type = "string", required = true, nullable = false)
                        )))
            )
        ),
        "devices-revoke" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "device", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "id", type = "string", required = true, nullable = false),
                        ProtoField(name = "name", type = "string", required = true, nullable = false),
                        ProtoField(name = "platform", type = "string", required = false, nullable = true),
                        ProtoField(name = "createdAt", type = "string", required = false, nullable = true),
                        ProtoField(name = "lastSeenAt", type = "string", required = true, nullable = true),
                        ProtoField(name = "revoked", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "fingerprintShort", type = "string", required = true, nullable = false)
                    ))
            )
        ),
        "settings-get" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "settings", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "maxLive", type = "integer", required = true, nullable = true)
                    )),
                ProtoField(name = "effective", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "value", type = "integer", required = true, nullable = false),
                        ProtoField(name = "source", type = "string", required = true, nullable = false),
                        ProtoField(name = "file", type = "string", required = true, nullable = false),
                        ProtoField(name = "error", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "limits", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "min", type = "integer", required = true, nullable = false),
                        ProtoField(name = "max", type = "integer", required = true, nullable = false)
                    )),
                ProtoField(name = "live", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "count", type = "integer", required = true, nullable = false),
                        ProtoField(name = "cap", type = "integer", required = true, nullable = false)
                    )),
                ProtoField(name = "file", type = "string", required = true, nullable = false),
                ProtoField(name = "error", type = "string", required = true, nullable = true)
            )
        ),
        "settings-set" to EndpointFields(
            request = listOf(
                ProtoField(name = "maxLive", type = "integer", required = true, nullable = true)
            ),
            response = listOf(
                ProtoField(name = "settings", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "maxLive", type = "integer", required = true, nullable = true)
                    )),
                ProtoField(name = "effective", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "value", type = "integer", required = true, nullable = false),
                        ProtoField(name = "source", type = "string", required = true, nullable = false),
                        ProtoField(name = "file", type = "string", required = true, nullable = false),
                        ProtoField(name = "error", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "limits", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "min", type = "integer", required = true, nullable = false),
                        ProtoField(name = "max", type = "integer", required = true, nullable = false)
                    )),
                ProtoField(name = "live", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "count", type = "integer", required = true, nullable = false),
                        ProtoField(name = "cap", type = "integer", required = true, nullable = false)
                    )),
                ProtoField(name = "file", type = "string", required = true, nullable = false),
                ProtoField(name = "error", type = "string", required = true, nullable = true)
            )
        ),
        "reach" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "listeningAll", type = "boolean", required = true, nullable = false),
                ProtoField(name = "listeningLoopbackOnly", type = "boolean", required = true, nullable = false),
                ProtoField(name = "listen", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "host", type = "string", required = true, nullable = false),
                        ProtoField(name = "port", type = "integer", required = true, nullable = false),
                        ProtoField(name = "loopbackOnly", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "wildcard", type = "boolean", required = true, nullable = false)
                    )),
                ProtoField(name = "candidates", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "mode", type = "string", required = true, nullable = false),
                            ProtoField(name = "label", type = "string", required = true, nullable = false),
                            ProtoField(name = "url", type = "string", required = true, nullable = false),
                            ProtoField(name = "usable", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "hint", type = "string", required = true, nullable = false),
                            ProtoField(name = "reason", type = "string", required = true, nullable = true),
                            ProtoField(name = "requires", type = "string", required = true, nullable = true),
                            ProtoField(name = "action", type = "string", required = true, nullable = true),
                            ProtoField(name = "source", type = "string", required = true, nullable = false),
                            ProtoField(name = "publicEntry", type = "boolean", required = false, nullable = false)
                        ))),
                ProtoField(name = "interfaces", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "lan", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                        ProtoField(name = "tailscale", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                        ProtoField(name = "v6", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                        ProtoField(name = "v4public", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                        ProtoField(name = "all", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "name", type = "string", required = true, nullable = false),
                                    ProtoField(name = "address", type = "string", required = true, nullable = false),
                                    ProtoField(name = "kind", type = "string", required = true, nullable = false)
                                )))
                    )),
                ProtoField(name = "publicEntry", type = "object", required = true, nullable = true, fields = listOf(
                        ProtoField(name = "url", type = "string", required = true, nullable = false),
                        ProtoField(name = "mode", type = "string", required = true, nullable = false),
                        ProtoField(name = "source", type = "string", required = true, nullable = false),
                        ProtoField(name = "funnelOn", type = "boolean", required = true, nullable = false)
                    )),
                ProtoField(name = "port", type = "integer", required = true, nullable = false),
                ProtoField(name = "host", type = "string", required = true, nullable = false),
                ProtoField(name = "firstRun", type = "boolean", required = true, nullable = false),
                ProtoField(name = "nextStep", type = "string", required = true, nullable = false)
            )
        ),
        "update-check" to EndpointFields(
            request = listOf(
                ProtoField(name = "android", type = "string", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "checkedAt", type = "string", required = true, nullable = false),
                ProtoField(name = "source", type = "string", required = true, nullable = false),
                ProtoField(name = "error", type = "string", required = true, nullable = true),
                ProtoField(name = "server", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "current", type = "string", required = true, nullable = false),
                        ProtoField(name = "latest", type = "string", required = true, nullable = true),
                        ProtoField(name = "installable", type = "object", required = false, nullable = false, fields = listOf(
                                ProtoField(name = "version", type = "string", required = true, nullable = true),
                                ProtoField(name = "source", type = "string", required = true, nullable = false),
                                ProtoField(name = "checkedAt", type = "string", required = true, nullable = true),
                                ProtoField(name = "errorCode", type = "string", required = true, nullable = true)
                            )),
                        ProtoField(name = "url", type = "string", required = true, nullable = false),
                        ProtoField(name = "currentNotes", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "version", type = "string", required = true, nullable = true),
                                ProtoField(name = "date", type = "string", required = true, nullable = true),
                                ProtoField(name = "title", type = "string", required = true, nullable = true),
                                ProtoField(name = "items", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false))
                            )),
                        ProtoField(name = "newer", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "version", type = "string", required = true, nullable = true),
                                    ProtoField(name = "date", type = "string", required = true, nullable = true),
                                    ProtoField(name = "title", type = "string", required = true, nullable = true),
                                    ProtoField(name = "items", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false))
                                )))
                    )),
                ProtoField(name = "android", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "current", type = "string", required = true, nullable = true),
                        ProtoField(name = "latest", type = "string", required = true, nullable = true),
                        ProtoField(name = "url", type = "string", required = true, nullable = false),
                        ProtoField(name = "notes", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "version", type = "string", required = true, nullable = true),
                                ProtoField(name = "date", type = "string", required = true, nullable = true),
                                ProtoField(name = "title", type = "string", required = true, nullable = true),
                                ProtoField(name = "items", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false))
                            ))
                    ))
            )
        ),
        "models" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "models", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "provider", type = "string", required = true, nullable = false),
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                            ProtoField(name = "contextWindow", type = "integer", required = true, nullable = true),
                            ProtoField(name = "reasoning", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "input", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                            ProtoField(name = "cost", type = "object", required = true, nullable = true),
                            ProtoField(name = "maxTokens", type = "integer", required = true, nullable = true)
                        )))
            )
        ),
        "extensions" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "extensions", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "path", type = "string", required = true, nullable = false),
                            ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "error", type = "string", required = false, nullable = true)
                        ))),
                ProtoField(name = "extras", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "source", type = "string", required = true, nullable = false),
                ProtoField(name = "mode", type = "string", required = true, nullable = false)
            )
        ),
        "plugins" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "host", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "agentDir", type = "string", required = true, nullable = false),
                        ProtoField(name = "settingsPackages", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "source", type = "string", required = true, nullable = false),
                                    ProtoField(name = "scope", type = "string", required = true, nullable = false),
                                    ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                    ProtoField(name = "path", type = "string", required = false, nullable = false),
                                    ProtoField(name = "realPath", type = "string", required = false, nullable = false),
                                    ProtoField(name = "outsideAgentDir", type = "boolean", required = false, nullable = false)
                                ))),
                        ProtoField(name = "extensions", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "path", type = "string", required = true, nullable = false),
                                    ProtoField(name = "name", type = "string", required = true, nullable = false),
                                    ProtoField(name = "kind", type = "string", required = true, nullable = false),
                                    ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                    ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                                    ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                                    ProtoField(name = "realPath", type = "string", required = true, nullable = true),
                                    ProtoField(name = "outsideAgentDir", type = "boolean", required = true, nullable = false)
                                ))),
                        ProtoField(name = "npmPackages", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "name", type = "string", required = true, nullable = false),
                                    ProtoField(name = "version", type = "string", required = true, nullable = true),
                                    ProtoField(name = "hasPiManifest", type = "boolean", required = true, nullable = false)
                                ))),
                        ProtoField(name = "localPackages", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "path", type = "string", required = true, nullable = false),
                                    ProtoField(name = "name", type = "string", required = true, nullable = false)
                                ))),
                        ProtoField(name = "counts", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "skills", type = "integer", required = true, nullable = false),
                                ProtoField(name = "prompts", type = "integer", required = true, nullable = false),
                                ProtoField(name = "themes", type = "integer", required = true, nullable = false),
                                ProtoField(name = "mcpServers", type = "integer", required = true, nullable = false)
                            )),
                        ProtoField(name = "errors", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "path", type = "string", required = true, nullable = false),
                                    ProtoField(name = "error", type = "string", required = true, nullable = false)
                                ))),
                        ProtoField(name = "truncated", type = "object", required = false, nullable = false, fields = listOf(
                                ProtoField(name = "settingsPackages", type = "boolean", required = false, nullable = false),
                                ProtoField(name = "extensions", type = "boolean", required = false, nullable = false),
                                ProtoField(name = "npmPackages", type = "boolean", required = false, nullable = false),
                                ProtoField(name = "localPackages", type = "boolean", required = false, nullable = false)
                            ))
                    )),
                ProtoField(name = "hub", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "loaded", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "path", type = "string", required = true, nullable = false),
                                    ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                                    ProtoField(name = "error", type = "string", required = false, nullable = true)
                                ))),
                        ProtoField(name = "extras", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                        ProtoField(name = "source", type = "string", required = true, nullable = false)
                    )),
                ProtoField(name = "clientIntegrationPoints", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                            ProtoField(name = "source", type = "string", required = true, nullable = false),
                            ProtoField(name = "writable", type = "boolean", required = true, nullable = false)
                        )))
            )
        ),
        "plugins-search" to EndpointFields(
            request = listOf(
                ProtoField(name = "q", type = "string", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "query", type = "string", required = true, nullable = false),
                ProtoField(name = "results", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "source", type = "string", required = true, nullable = false),
                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                            ProtoField(name = "kind", type = "string", required = true, nullable = false),
                            ProtoField(name = "version", type = "string", required = true, nullable = true),
                            ProtoField(name = "description", type = "string", required = true, nullable = false)
                        )))
            )
        ),
        "plugins-install" to EndpointFields(
            request = listOf(
                ProtoField(name = "source", type = "string", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "source", type = "string", required = true, nullable = false),
                ProtoField(name = "action", type = "string", required = true, nullable = false),
                ProtoField(name = "outputTail", type = "string", required = true, nullable = false),
                ProtoField(name = "plugins", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "host", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "agentDir", type = "string", required = true, nullable = false),
                                ProtoField(name = "settingsPackages", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "source", type = "string", required = true, nullable = false),
                                            ProtoField(name = "scope", type = "string", required = true, nullable = false),
                                            ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                            ProtoField(name = "path", type = "string", required = false, nullable = false),
                                            ProtoField(name = "realPath", type = "string", required = false, nullable = false),
                                            ProtoField(name = "outsideAgentDir", type = "boolean", required = false, nullable = false)
                                        ))),
                                ProtoField(name = "extensions", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "path", type = "string", required = true, nullable = false),
                                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                                            ProtoField(name = "kind", type = "string", required = true, nullable = false),
                                            ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                            ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                                            ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                                            ProtoField(name = "realPath", type = "string", required = true, nullable = true),
                                            ProtoField(name = "outsideAgentDir", type = "boolean", required = true, nullable = false)
                                        ))),
                                ProtoField(name = "npmPackages", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                                            ProtoField(name = "version", type = "string", required = true, nullable = true),
                                            ProtoField(name = "hasPiManifest", type = "boolean", required = true, nullable = false)
                                        ))),
                                ProtoField(name = "localPackages", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "path", type = "string", required = true, nullable = false),
                                            ProtoField(name = "name", type = "string", required = true, nullable = false)
                                        ))),
                                ProtoField(name = "counts", type = "object", required = true, nullable = false, fields = listOf(
                                        ProtoField(name = "skills", type = "integer", required = true, nullable = false),
                                        ProtoField(name = "prompts", type = "integer", required = true, nullable = false),
                                        ProtoField(name = "themes", type = "integer", required = true, nullable = false),
                                        ProtoField(name = "mcpServers", type = "integer", required = true, nullable = false)
                                    )),
                                ProtoField(name = "errors", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "path", type = "string", required = true, nullable = false),
                                            ProtoField(name = "error", type = "string", required = true, nullable = false)
                                        ))),
                                ProtoField(name = "truncated", type = "object", required = false, nullable = false, fields = listOf(
                                        ProtoField(name = "settingsPackages", type = "boolean", required = false, nullable = false),
                                        ProtoField(name = "extensions", type = "boolean", required = false, nullable = false),
                                        ProtoField(name = "npmPackages", type = "boolean", required = false, nullable = false),
                                        ProtoField(name = "localPackages", type = "boolean", required = false, nullable = false)
                                    ))
                            )),
                        ProtoField(name = "hub", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "loaded", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "path", type = "string", required = true, nullable = false),
                                            ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                                            ProtoField(name = "error", type = "string", required = false, nullable = true)
                                        ))),
                                ProtoField(name = "extras", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                                ProtoField(name = "source", type = "string", required = true, nullable = false)
                            )),
                        ProtoField(name = "clientIntegrationPoints", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "id", type = "string", required = true, nullable = false),
                                    ProtoField(name = "name", type = "string", required = true, nullable = false),
                                    ProtoField(name = "source", type = "string", required = true, nullable = false),
                                    ProtoField(name = "writable", type = "boolean", required = true, nullable = false)
                                )))
                    ))
            )
        ),
        "plugins-remove" to EndpointFields(
            request = listOf(
                ProtoField(name = "source", type = "string", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "source", type = "string", required = true, nullable = false),
                ProtoField(name = "action", type = "string", required = true, nullable = false),
                ProtoField(name = "outputTail", type = "string", required = true, nullable = false),
                ProtoField(name = "plugins", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "host", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "agentDir", type = "string", required = true, nullable = false),
                                ProtoField(name = "settingsPackages", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "source", type = "string", required = true, nullable = false),
                                            ProtoField(name = "scope", type = "string", required = true, nullable = false),
                                            ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                            ProtoField(name = "path", type = "string", required = false, nullable = false),
                                            ProtoField(name = "realPath", type = "string", required = false, nullable = false),
                                            ProtoField(name = "outsideAgentDir", type = "boolean", required = false, nullable = false)
                                        ))),
                                ProtoField(name = "extensions", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "path", type = "string", required = true, nullable = false),
                                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                                            ProtoField(name = "kind", type = "string", required = true, nullable = false),
                                            ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                            ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                                            ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                                            ProtoField(name = "realPath", type = "string", required = true, nullable = true),
                                            ProtoField(name = "outsideAgentDir", type = "boolean", required = true, nullable = false)
                                        ))),
                                ProtoField(name = "npmPackages", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                                            ProtoField(name = "version", type = "string", required = true, nullable = true),
                                            ProtoField(name = "hasPiManifest", type = "boolean", required = true, nullable = false)
                                        ))),
                                ProtoField(name = "localPackages", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "path", type = "string", required = true, nullable = false),
                                            ProtoField(name = "name", type = "string", required = true, nullable = false)
                                        ))),
                                ProtoField(name = "counts", type = "object", required = true, nullable = false, fields = listOf(
                                        ProtoField(name = "skills", type = "integer", required = true, nullable = false),
                                        ProtoField(name = "prompts", type = "integer", required = true, nullable = false),
                                        ProtoField(name = "themes", type = "integer", required = true, nullable = false),
                                        ProtoField(name = "mcpServers", type = "integer", required = true, nullable = false)
                                    )),
                                ProtoField(name = "errors", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "path", type = "string", required = true, nullable = false),
                                            ProtoField(name = "error", type = "string", required = true, nullable = false)
                                        ))),
                                ProtoField(name = "truncated", type = "object", required = false, nullable = false, fields = listOf(
                                        ProtoField(name = "settingsPackages", type = "boolean", required = false, nullable = false),
                                        ProtoField(name = "extensions", type = "boolean", required = false, nullable = false),
                                        ProtoField(name = "npmPackages", type = "boolean", required = false, nullable = false),
                                        ProtoField(name = "localPackages", type = "boolean", required = false, nullable = false)
                                    ))
                            )),
                        ProtoField(name = "hub", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "loaded", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                            ProtoField(name = "path", type = "string", required = true, nullable = false),
                                            ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                                            ProtoField(name = "error", type = "string", required = false, nullable = true)
                                        ))),
                                ProtoField(name = "extras", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                                ProtoField(name = "source", type = "string", required = true, nullable = false)
                            )),
                        ProtoField(name = "clientIntegrationPoints", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "id", type = "string", required = true, nullable = false),
                                    ProtoField(name = "name", type = "string", required = true, nullable = false),
                                    ProtoField(name = "source", type = "string", required = true, nullable = false),
                                    ProtoField(name = "writable", type = "boolean", required = true, nullable = false)
                                )))
                    ))
            )
        ),
        "sessions-list" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "sessions", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "name", type = "string", required = true, nullable = true),
                            ProtoField(name = "preview", type = "string", required = true, nullable = true),
                            ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                            ProtoField(name = "cwdExists", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "model", type = "string", required = true, nullable = true),
                            ProtoField(name = "updatedAt", type = "string", required = true, nullable = false),
                            ProtoField(name = "createdAt", type = "string", required = true, nullable = false),
                            ProtoField(name = "live", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "status", type = "string", required = true, nullable = true),
                            ProtoField(name = "inactive", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "pid", type = "integer", required = false, nullable = true),
                            ProtoField(name = "parked", type = "boolean", required = false, nullable = false),
                            ProtoField(name = "liveness", type = "string", required = false, nullable = false),
                            ProtoField(name = "waiting", type = "boolean", required = false, nullable = false),
                            ProtoField(name = "expectWakeCount", type = "number", required = false, nullable = false),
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
        "sessions-search" to EndpointFields(
            request = listOf(
                ProtoField(name = "q", type = "string", required = true, nullable = false),
                ProtoField(name = "limit", type = "string", required = false, nullable = false),
                ProtoField(name = "cursor", type = "string", required = false, nullable = false),
                ProtoField(name = "scope", type = "string", required = false, nullable = false),
                ProtoField(name = "cwd", type = "string", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "hits", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "sessionId", type = "string", required = true, nullable = false),
                            ProtoField(name = "name", type = "string", required = true, nullable = true),
                            ProtoField(name = "cwd", type = "string", required = true, nullable = true),
                            ProtoField(name = "cwdExists", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "updatedAt", type = "string", required = true, nullable = true),
                            ProtoField(name = "live", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "lastStatus", type = "string", required = true, nullable = false),
                            ProtoField(name = "hitCount", type = "integer", required = true, nullable = false),
                            ProtoField(name = "bestRole", type = "string", required = true, nullable = false),
                            ProtoField(name = "matches", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                        ProtoField(name = "entryId", type = "string", required = true, nullable = true),
                                        ProtoField(name = "role", type = "string", required = true, nullable = true),
                                        ProtoField(name = "blockType", type = "string", required = true, nullable = false),
                                        ProtoField(name = "turnIndex", type = "integer", required = true, nullable = true),
                                        ProtoField(name = "messageIndex", type = "integer", required = true, nullable = true),
                                        ProtoField(name = "snippet", type = "string", required = true, nullable = false),
                                        ProtoField(name = "matchStart", type = "integer", required = true, nullable = false),
                                        ProtoField(name = "matchLen", type = "integer", required = true, nullable = false)
                                    )))
                        ))),
                ProtoField(name = "total", type = "integer", required = true, nullable = false),
                ProtoField(name = "truncated", type = "boolean", required = true, nullable = false),
                ProtoField(name = "nextCursor", type = "string", required = true, nullable = true),
                ProtoField(name = "budget", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "filesScanned", type = "integer", required = true, nullable = false),
                        ProtoField(name = "bytesRead", type = "integer", required = true, nullable = false),
                        ProtoField(name = "skippedLarge", type = "integer", required = true, nullable = false)
                    ))
            )
        ),
        "sessions-create" to EndpointFields(
            request = listOf(
                ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                ProtoField(name = "id", type = "string", required = false, nullable = false),
                ProtoField(name = "name", type = "string", required = false, nullable = false),
                ProtoField(name = "model", type = "string", required = false, nullable = false),
                ProtoField(name = "thinkingLevel", type = "string", required = false, nullable = false),
                ProtoField(name = "boot", type = "boolean", required = false, nullable = false),
                ProtoField(name = "clientRequestId", type = "string", required = false, nullable = false),
                ProtoField(name = "extensions", type = "string", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "session", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "id", type = "string", required = true, nullable = false),
                        ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                        ProtoField(name = "name", type = "string", required = true, nullable = true),
                        ProtoField(name = "firstUserText", type = "string", required = true, nullable = true),
                        ProtoField(name = "model", type = "any", required = true, nullable = true),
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
                        ProtoField(name = "extensions", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "requested", type = "string", required = true, nullable = true),
                                ProtoField(name = "mode", type = "string", required = true, nullable = true),
                                ProtoField(name = "hubExtensions", type = "boolean", required = true, nullable = true),
                                ProtoField(name = "controllable", type = "boolean", required = true, nullable = false)
                            ))
                    )),
                ProtoField(name = "boot", type = "boolean", required = true, nullable = false),
                ProtoField(name = "extensions", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "requested", type = "string", required = true, nullable = true),
                        ProtoField(name = "mode", type = "string", required = true, nullable = true),
                        ProtoField(name = "hubExtensions", type = "boolean", required = true, nullable = true),
                        ProtoField(name = "controllable", type = "boolean", required = true, nullable = false)
                    )),
                ProtoField(name = "dedupe", type = "boolean", required = false, nullable = false)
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
                            ProtoField(name = "inactive", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "exists", type = "boolean", required = true, nullable = false)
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
        "ops-boot-list-get" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "dir", type = "string", required = true, nullable = false),
                ProtoField(name = "files", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "list", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "path", type = "string", required = true, nullable = false),
                                ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "content", type = "string", required = true, nullable = true),
                                ProtoField(name = "bytes", type = "number", required = true, nullable = true),
                                ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                                ProtoField(name = "tooLarge", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "readError", type = "string", required = true, nullable = true)
                            )),
                        ProtoField(name = "aliases", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "path", type = "string", required = true, nullable = false),
                                ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "content", type = "string", required = true, nullable = true),
                                ProtoField(name = "bytes", type = "number", required = true, nullable = true),
                                ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                                ProtoField(name = "tooLarge", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "readError", type = "string", required = true, nullable = true)
                            )),
                        ProtoField(name = "sessions", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "path", type = "string", required = true, nullable = false),
                                ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "content", type = "string", required = true, nullable = true),
                                ProtoField(name = "bytes", type = "number", required = true, nullable = true),
                                ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                                ProtoField(name = "tooLarge", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "readError", type = "string", required = true, nullable = true),
                                ProtoField(name = "readOnly", type = "boolean", required = true, nullable = false)
                            ))
                    )),
                ProtoField(name = "validation", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "available", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "ok", type = "boolean", required = true, nullable = true),
                        ProtoField(name = "errors", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "file", type = "string", required = true, nullable = true),
                                    ProtoField(name = "line", type = "integer", required = true, nullable = true),
                                    ProtoField(name = "message", type = "string", required = true, nullable = false),
                                    ProtoField(name = "alias", type = "string", required = false, nullable = false)
                                ))),
                        ProtoField(name = "warnings", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "file", type = "string", required = true, nullable = true),
                                    ProtoField(name = "line", type = "integer", required = true, nullable = true),
                                    ProtoField(name = "message", type = "string", required = true, nullable = false),
                                    ProtoField(name = "alias", type = "string", required = false, nullable = false)
                                ))),
                        ProtoField(name = "sessions", type = "array", required = true, nullable = false),
                        ProtoField(name = "exitCode", type = "integer", required = true, nullable = true),
                        ProtoField(name = "validator", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "command", type = "string", required = true, nullable = false),
                                ProtoField(name = "argv", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                                ProtoField(name = "timedOut", type = "boolean", required = true, nullable = false)
                            )),
                        ProtoField(name = "error", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "code", type = "string", required = true, nullable = false),
                                ProtoField(name = "message", type = "string", required = true, nullable = false)
                            ))
                    ))
            )
        ),
        "ops-boot-list-put" to EndpointFields(
            request = listOf(
                ProtoField(name = "listContent", type = "string", required = false, nullable = false),
                ProtoField(name = "aliasesContent", type = "string", required = false, nullable = false),
                ProtoField(name = "validateOnly", type = "boolean", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "saved", type = "boolean", required = true, nullable = false),
                ProtoField(name = "changed", type = "boolean", required = true, nullable = false),
                ProtoField(name = "files", type = "object", required = false, nullable = false, fields = listOf(
                        ProtoField(name = "list", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "path", type = "string", required = true, nullable = false),
                                ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "content", type = "string", required = true, nullable = true),
                                ProtoField(name = "bytes", type = "number", required = true, nullable = true),
                                ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                                ProtoField(name = "tooLarge", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "readError", type = "string", required = true, nullable = true)
                            )),
                        ProtoField(name = "aliases", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "path", type = "string", required = true, nullable = false),
                                ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "content", type = "string", required = true, nullable = true),
                                ProtoField(name = "bytes", type = "number", required = true, nullable = true),
                                ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                                ProtoField(name = "tooLarge", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "readError", type = "string", required = true, nullable = true)
                            )),
                        ProtoField(name = "sessions", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "path", type = "string", required = true, nullable = false),
                                ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "content", type = "string", required = true, nullable = true),
                                ProtoField(name = "bytes", type = "number", required = true, nullable = true),
                                ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                                ProtoField(name = "tooLarge", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "readError", type = "string", required = true, nullable = true),
                                ProtoField(name = "readOnly", type = "boolean", required = true, nullable = false)
                            ))
                    )),
                ProtoField(name = "validation", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "available", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "ok", type = "boolean", required = true, nullable = true),
                        ProtoField(name = "errors", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "file", type = "string", required = true, nullable = true),
                                    ProtoField(name = "line", type = "integer", required = true, nullable = true),
                                    ProtoField(name = "message", type = "string", required = true, nullable = false),
                                    ProtoField(name = "alias", type = "string", required = false, nullable = false)
                                ))),
                        ProtoField(name = "warnings", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "file", type = "string", required = true, nullable = true),
                                    ProtoField(name = "line", type = "integer", required = true, nullable = true),
                                    ProtoField(name = "message", type = "string", required = true, nullable = false),
                                    ProtoField(name = "alias", type = "string", required = false, nullable = false)
                                ))),
                        ProtoField(name = "sessions", type = "array", required = true, nullable = false),
                        ProtoField(name = "exitCode", type = "integer", required = true, nullable = true),
                        ProtoField(name = "validator", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "command", type = "string", required = true, nullable = false),
                                ProtoField(name = "argv", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                                ProtoField(name = "timedOut", type = "boolean", required = true, nullable = false)
                            )),
                        ProtoField(name = "error", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "code", type = "string", required = true, nullable = false),
                                ProtoField(name = "message", type = "string", required = true, nullable = false)
                            ))
                    )),
                ProtoField(name = "backups", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false))
            )
        ),
        "workspaces-boot-inbox-get" to EndpointFields(
            request = listOf(
                ProtoField(name = "cwd", type = "string", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                ProtoField(name = "bootDir", type = "string", required = true, nullable = false),
                ProtoField(name = "inbox", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "path", type = "string", required = true, nullable = false),
                        ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "content", type = "string", required = true, nullable = true),
                        ProtoField(name = "bytes", type = "number", required = true, nullable = true),
                        ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                        ProtoField(name = "mtimeMs", type = "number", required = true, nullable = true),
                        ProtoField(name = "state", type = "string", required = true, nullable = false),
                        ProtoField(name = "stale", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "ageMs", type = "number", required = true, nullable = true),
                        ProtoField(name = "willInject", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "reason", type = "string", required = true, nullable = true),
                        ProtoField(name = "tooLarge", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "readError", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "pointers", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "path", type = "string", required = true, nullable = false),
                        ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "content", type = "string", required = true, nullable = true),
                        ProtoField(name = "bytes", type = "number", required = true, nullable = true),
                        ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                        ProtoField(name = "readOnly", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "tooLarge", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "readError", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "consumption", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "mapped", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "dir", type = "string", required = true, nullable = true),
                        ProtoField(name = "archiveCount", type = "integer", required = true, nullable = true),
                        ProtoField(name = "latestArchive", type = "string", required = true, nullable = true),
                        ProtoField(name = "latestConsumedAt", type = "string", required = true, nullable = true),
                        ProtoField(name = "reason", type = "string", required = true, nullable = true)
                    ))
            )
        ),
        "workspaces-boot-inbox-put" to EndpointFields(
            request = listOf(
                ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                ProtoField(name = "content", type = "string", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                ProtoField(name = "bootDir", type = "string", required = true, nullable = false),
                ProtoField(name = "inbox", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "path", type = "string", required = true, nullable = false),
                        ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "content", type = "string", required = true, nullable = true),
                        ProtoField(name = "bytes", type = "number", required = true, nullable = true),
                        ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                        ProtoField(name = "mtimeMs", type = "number", required = true, nullable = true),
                        ProtoField(name = "state", type = "string", required = true, nullable = false),
                        ProtoField(name = "stale", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "ageMs", type = "number", required = true, nullable = true),
                        ProtoField(name = "willInject", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "reason", type = "string", required = true, nullable = true),
                        ProtoField(name = "tooLarge", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "readError", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "pointers", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "path", type = "string", required = true, nullable = false),
                        ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "content", type = "string", required = true, nullable = true),
                        ProtoField(name = "bytes", type = "number", required = true, nullable = true),
                        ProtoField(name = "mtime", type = "string", required = true, nullable = true),
                        ProtoField(name = "readOnly", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "tooLarge", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "readError", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "consumption", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "mapped", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "dir", type = "string", required = true, nullable = true),
                        ProtoField(name = "archiveCount", type = "integer", required = true, nullable = true),
                        ProtoField(name = "latestArchive", type = "string", required = true, nullable = true),
                        ProtoField(name = "latestConsumedAt", type = "string", required = true, nullable = true),
                        ProtoField(name = "reason", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "saved", type = "boolean", required = true, nullable = false),
                ProtoField(name = "changed", type = "boolean", required = true, nullable = false),
                ProtoField(name = "backup", type = "string", required = true, nullable = true)
            )
        ),
        "pi-model-config-get" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "rev", type = "string", required = true, nullable = false),
                ProtoField(name = "defaults", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "provider", type = "string", required = true, nullable = true),
                        ProtoField(name = "model", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "providers", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                            ProtoField(name = "kind", type = "string", required = true, nullable = false),
                            ProtoField(name = "baseUrl", type = "string", required = true, nullable = true),
                            ProtoField(name = "api", type = "string", required = true, nullable = true),
                            ProtoField(name = "modelsCount", type = "integer", required = true, nullable = false),
                            ProtoField(name = "key", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "configured", type = "boolean", required = true, nullable = false),
                                    ProtoField(name = "source", type = "string", required = true, nullable = false)
                                )),
                            ProtoField(name = "auth", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "kind", type = "string", required = true, nullable = false),
                                    ProtoField(name = "ready", type = "boolean", required = true, nullable = false)
                                )),
                            ProtoField(name = "writable", type = "boolean", required = true, nullable = false)
                        ))),
                ProtoField(name = "warnings", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false))
            )
        ),
        "pi-model-config-gateway-put" to EndpointFields(
            request = listOf(
                ProtoField(name = "rev", type = "string", required = true, nullable = false),
                ProtoField(name = "provider", type = "string", required = true, nullable = false),
                ProtoField(name = "baseUrl", type = "string", required = true, nullable = false),
                ProtoField(name = "apiKey", type = "string", required = false, nullable = false),
                ProtoField(name = "clearKey", type = "boolean", required = false, nullable = false),
                ProtoField(name = "api", type = "string", required = false, nullable = false),
                ProtoField(name = "models", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false)
                        )))
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "rev", type = "string", required = true, nullable = false),
                ProtoField(name = "defaults", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "provider", type = "string", required = true, nullable = true),
                        ProtoField(name = "model", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "providers", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                            ProtoField(name = "kind", type = "string", required = true, nullable = false),
                            ProtoField(name = "baseUrl", type = "string", required = true, nullable = true),
                            ProtoField(name = "api", type = "string", required = true, nullable = true),
                            ProtoField(name = "modelsCount", type = "integer", required = true, nullable = false),
                            ProtoField(name = "key", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "configured", type = "boolean", required = true, nullable = false),
                                    ProtoField(name = "source", type = "string", required = true, nullable = false)
                                )),
                            ProtoField(name = "auth", type = "object", required = true, nullable = false, fields = listOf(
                                    ProtoField(name = "kind", type = "string", required = true, nullable = false),
                                    ProtoField(name = "ready", type = "boolean", required = true, nullable = false)
                                )),
                            ProtoField(name = "writable", type = "boolean", required = true, nullable = false)
                        ))),
                ProtoField(name = "warnings", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "changed", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "provider", type = "string", required = true, nullable = false),
                        ProtoField(name = "baseUrl", type = "string", required = true, nullable = false),
                        ProtoField(name = "keyAction", type = "string", required = true, nullable = false)
                    ))
            )
        ),
        "usage" to EndpointFields(
            request = listOf(
                ProtoField(name = "since", type = "string", required = false, nullable = false),
                ProtoField(name = "cwd", type = "string", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "since", type = "string", required = true, nullable = false),
                ProtoField(name = "date", type = "string", required = true, nullable = false),
                ProtoField(name = "costUsd", type = "number", required = true, nullable = false),
                ProtoField(name = "sessions", type = "integer", required = true, nullable = false),
                ProtoField(name = "unreadable", type = "integer", required = true, nullable = false),
                ProtoField(name = "byCwd", type = "object", required = true, nullable = false)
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
        ),
        "subagents" to EndpointFields(
            request = listOf(
                ProtoField(name = "session", type = "string", required = true, nullable = false),
                ProtoField(name = "agents", type = "string", required = false, nullable = false),
                ProtoField(name = "limit", type = "string", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "session", type = "string", required = true, nullable = true),
                ProtoField(name = "total", type = "integer", required = true, nullable = false),
                ProtoField(name = "active", type = "integer", required = true, nullable = false),
                ProtoField(name = "states", type = "object", required = true, nullable = false),
                ProtoField(name = "degraded", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "unversioned", type = "integer", required = true, nullable = false)
                    )),
                ProtoField(name = "caps", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "agents", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "runId", type = "string", required = true, nullable = false),
                            ProtoField(name = "stepCount", type = "integer", required = true, nullable = false),
                            ProtoField(name = "label", type = "string", required = true, nullable = true),
                            ProtoField(name = "agent", type = "string", required = true, nullable = true),
                            ProtoField(name = "state", type = "string", required = true, nullable = false),
                            ProtoField(name = "toolCount", type = "integer", required = true, nullable = true),
                            ProtoField(name = "turnCount", type = "integer", required = true, nullable = true),
                            ProtoField(name = "durationMs", type = "integer", required = true, nullable = true),
                            ProtoField(name = "startedAt", type = "string", required = true, nullable = true),
                            ProtoField(name = "lastActivityAt", type = "string", required = true, nullable = true),
                            ProtoField(name = "failureReason", type = "string", required = true, nullable = true),
                            ProtoField(name = "alive", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "steerable", type = "boolean", required = false, nullable = false),
                            ProtoField(name = "actions", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                            ProtoField(name = "actionsReason", type = "string", required = false, nullable = true),
                            ProtoField(name = "ownerSessionId", type = "string", required = false, nullable = true),
                            ProtoField(name = "childSessionId", type = "string", required = true, nullable = true)
                        ))),
                ProtoField(name = "truncated", type = "boolean", required = false, nullable = false),
                ProtoField(name = "source", type = "string", required = false, nullable = false),
                ProtoField(name = "scannedAt", type = "string", required = false, nullable = false)
            )
        ),
        "subagent-steer" to EndpointFields(
            request = listOf(
                ProtoField(name = "session", type = "string", required = true, nullable = false),
                ProtoField(name = "text", type = "string", required = true, nullable = false),
                ProtoField(name = "childId", type = "string", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "accepted", type = "boolean", required = true, nullable = false),
                ProtoField(name = "runId", type = "string", required = true, nullable = false),
                ProtoField(name = "channel", type = "string", required = true, nullable = false)
            )
        ),
        "commands" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "commands", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                            ProtoField(name = "aliases", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                            ProtoField(name = "usage", type = "string", required = false, nullable = false),
                            ProtoField(name = "description", type = "string", required = false, nullable = true),
                            ProtoField(name = "source", type = "string", required = false, nullable = true),
                            ProtoField(name = "supported", type = "boolean", required = false, nullable = false),
                            ProtoField(name = "hint", type = "string", required = false, nullable = true),
                            ProtoField(name = "sourceInfo", type = "any", required = false, nullable = true),
                            ProtoField(name = "subcommands", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                        ProtoField(name = "value", type = "string", required = true, nullable = false),
                                        ProtoField(name = "description", type = "string", required = false, nullable = false)
                                    )))
                        )))
            )
        ),
        "thinking-defaults" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "level", type = "string", required = true, nullable = false),
                ProtoField(name = "levels", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "model", type = "string", required = true, nullable = true),
                ProtoField(name = "defaultModel", type = "string", required = false, nullable = true),
                ProtoField(name = "defaultThinkingLevel", type = "string", required = false, nullable = true)
            )
        ),
        "thinking-defaults-set" to EndpointFields(
            request = listOf(
                ProtoField(name = "defaultModel", type = "string", required = false, nullable = true),
                ProtoField(name = "defaultThinkingLevel", type = "string", required = false, nullable = true)
            ),
            response = listOf(
                ProtoField(name = "level", type = "string", required = true, nullable = false),
                ProtoField(name = "levels", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "model", type = "string", required = true, nullable = true),
                ProtoField(name = "defaultModel", type = "string", required = true, nullable = true),
                ProtoField(name = "defaultThinkingLevel", type = "string", required = true, nullable = true)
            )
        ),
        "files" to EndpointFields(
            request = listOf(
                ProtoField(name = "path", type = "string", required = true, nullable = false),
                ProtoField(name = "session", type = "string", required = false, nullable = false),
                ProtoField(name = "download", type = "string", required = false, nullable = false)
            ),
            response = emptyList()
        ),
        "files-list" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "root", type = "string", required = true, nullable = false),
                ProtoField(name = "dir", type = "string", required = true, nullable = false),
                ProtoField(name = "parent", type = "string", required = true, nullable = true),
                ProtoField(name = "entries", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                            ProtoField(name = "rel", type = "string", required = true, nullable = false),
                            ProtoField(name = "isDir", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "size", type = "integer", required = true, nullable = false),
                            ProtoField(name = "mtime", type = "string", required = true, nullable = false)
                        ))),
                ProtoField(name = "truncated", type = "boolean", required = true, nullable = false)
            )
        ),
        "workspace" to EndpointFields(
            request = listOf(
                ProtoField(name = "path", type = "string", required = true, nullable = false),
                ProtoField(name = "list", type = "string", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "path", type = "string", required = true, nullable = false),
                ProtoField(name = "exists", type = "boolean", required = true, nullable = false),
                ProtoField(name = "isDir", type = "boolean", required = true, nullable = false),
                ProtoField(name = "home", type = "string", required = false, nullable = false),
                ProtoField(name = "entries", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "name", type = "string", required = true, nullable = false),
                            ProtoField(name = "isDir", type = "boolean", required = true, nullable = false)
                        )))
            )
        ),
        "session-detail" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "session", type = "object", required = true, nullable = true, fields = listOf(
                        ProtoField(name = "id", type = "string", required = true, nullable = false),
                        ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                        ProtoField(name = "name", type = "string", required = true, nullable = true),
                        ProtoField(name = "firstUserText", type = "string", required = true, nullable = true),
                        ProtoField(name = "model", type = "string", required = true, nullable = true),
                        ProtoField(name = "thinkingLevel", type = "string", required = false, nullable = true),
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
                        ProtoField(name = "extensions", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "requested", type = "string", required = true, nullable = true),
                                ProtoField(name = "mode", type = "string", required = true, nullable = true),
                                ProtoField(name = "hubExtensions", type = "boolean", required = true, nullable = true),
                                ProtoField(name = "controllable", type = "boolean", required = true, nullable = false)
                            )),
                        ProtoField(name = "relay", type = "object", required = false, nullable = false, fields = listOf(
                                ProtoField(name = "connected", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "ops", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false))
                            ))
                    )),
                ProtoField(name = "index", type = "object", required = true, nullable = true, fields = listOf(
                        ProtoField(name = "id", type = "string", required = true, nullable = false),
                        ProtoField(name = "cwd", type = "string", required = true, nullable = true),
                        ProtoField(name = "name", type = "string", required = true, nullable = true),
                        ProtoField(name = "preview", type = "string", required = false, nullable = true),
                        ProtoField(name = "model", type = "string", required = false, nullable = true),
                        ProtoField(name = "createdAt", type = "string", required = false, nullable = true),
                        ProtoField(name = "empty", type = "boolean", required = false, nullable = false),
                        ProtoField(name = "lastStatus", type = "string", required = false, nullable = false),
                        ProtoField(name = "parentSessionId", type = "string", required = false, nullable = true),
                        ProtoField(name = "updatedAt", type = "string", required = false, nullable = false),
                        ProtoField(name = "updatedAtMs", type = "number", required = false, nullable = false),
                        ProtoField(name = "size", type = "integer", required = false, nullable = false),
                        ProtoField(name = "projectDir", type = "string", required = false, nullable = false),
                        ProtoField(name = "cwdExists", type = "boolean", required = false, nullable = false)
                    )),
                ProtoField(name = "live", type = "boolean", required = true, nullable = false),
                ProtoField(name = "ownerUnavailable", type = "boolean", required = false, nullable = false),
                ProtoField(name = "readOnly", type = "boolean", required = false, nullable = false),
                ProtoField(name = "viewer", type = "object", required = false, nullable = false, fields = listOf(
                        ProtoField(name = "pid", type = "integer", required = true, nullable = true),
                        ProtoField(name = "alive", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "mode", type = "string", required = true, nullable = false)
                    )),
                ProtoField(name = "parentId", type = "string", required = false, nullable = false),
                ProtoField(name = "handedOffTo", type = "string", required = false, nullable = false),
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
                ProtoField(name = "relay", type = "object", required = false, nullable = false, fields = listOf(
                        ProtoField(name = "connected", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "ops", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false))
                    ))
            )
        ),
        "session-history" to EndpointFields(
            request = listOf(
                ProtoField(name = "limit", type = "string", required = false, nullable = false),
                ProtoField(name = "before", type = "string", required = false, nullable = false),
                ProtoField(name = "around", type = "string", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "source", type = "string", required = true, nullable = false),
                ProtoField(name = "fromFile", type = "boolean", required = false, nullable = false),
                ProtoField(name = "messages", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "entryId", type = "string", required = false, nullable = true),
                            ProtoField(name = "role", type = "string", required = true, nullable = false),
                            ProtoField(name = "text", type = "string", required = true, nullable = false),
                            ProtoField(name = "thinking", type = "string", required = true, nullable = false),
                            ProtoField(name = "toolCallId", type = "string", required = true, nullable = true),
                            ProtoField(name = "toolName", type = "string", required = true, nullable = true),
                            ProtoField(name = "isError", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "toolCalls", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                        ProtoField(name = "id", type = "string", required = false, nullable = true),
                                        ProtoField(name = "name", type = "string", required = false, nullable = true),
                                        ProtoField(name = "args", type = "any", required = true, nullable = true)
                                    ))),
                            ProtoField(name = "blocks", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                        ProtoField(name = "type", type = "string", required = true, nullable = false),
                                        ProtoField(name = "index", type = "integer", required = true, nullable = false),
                                        ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
                                        ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
                                        ProtoField(name = "text", type = "string", required = false, nullable = false),
                                        ProtoField(name = "id", type = "string", required = false, nullable = true),
                                        ProtoField(name = "name", type = "string", required = false, nullable = true),
                                        ProtoField(name = "args", type = "any", required = false, nullable = true)
                                    ))),
                            ProtoField(name = "attachments", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                                        ProtoField(name = "type", type = "string", required = true, nullable = false),
                                        ProtoField(name = "name", type = "string", required = true, nullable = false),
                                        ProtoField(name = "path", type = "string", required = true, nullable = false),
                                        ProtoField(name = "mimeType", type = "string", required = false, nullable = false)
                                    ))),
                            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false),
                            ProtoField(name = "messageIndex", type = "integer", required = true, nullable = false),
                            ProtoField(name = "ts", type = "string", required = true, nullable = true),
                            ProtoField(name = "usage", type = "object", required = true, nullable = true),
                            ProtoField(name = "model", type = "string", required = true, nullable = true),
                            ProtoField(name = "provider", type = "string", required = true, nullable = true),
                            ProtoField(name = "durationMs", type = "number", required = true, nullable = true),
                            ProtoField(name = "stopReason", type = "string", required = true, nullable = true),
                            ProtoField(name = "errorMessage", type = "string", required = false, nullable = true)
                        ))),
                ProtoField(name = "hasMore", type = "boolean", required = true, nullable = false),
                ProtoField(name = "total", type = "integer", required = true, nullable = false),
                ProtoField(name = "nextBefore", type = "string", required = true, nullable = true),
                ProtoField(name = "anchorIndex", type = "integer", required = false, nullable = false),
                ProtoField(name = "hasOlder", type = "boolean", required = false, nullable = false),
                ProtoField(name = "hasNewer", type = "boolean", required = false, nullable = false)
            )
        ),
        "session-marks" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "sessionId", type = "string", required = true, nullable = false),
                ProtoField(name = "total", type = "integer", required = true, nullable = false),
                ProtoField(name = "truncated", type = "boolean", required = true, nullable = false),
                ProtoField(name = "marks", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "entryId", type = "string", required = true, nullable = false),
                            ProtoField(name = "kind", type = "string", required = true, nullable = false),
                            ProtoField(name = "preview", type = "string", required = true, nullable = false),
                            ProtoField(name = "turnIndex", type = "integer", required = true, nullable = false)
                        )))
            )
        ),
        "session-stats" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "stats", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "userMessages", type = "integer", required = true, nullable = false),
                        ProtoField(name = "assistantMessages", type = "integer", required = true, nullable = false),
                        ProtoField(name = "toolCalls", type = "integer", required = true, nullable = false),
                        ProtoField(name = "toolResults", type = "integer", required = true, nullable = false),
                        ProtoField(name = "thinkingBlocks", type = "integer", required = false, nullable = false),
                        ProtoField(name = "totalMessages", type = "integer", required = true, nullable = false),
                        ProtoField(name = "tokens", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "input", type = "integer", required = true, nullable = false),
                                ProtoField(name = "output", type = "integer", required = true, nullable = false),
                                ProtoField(name = "cacheRead", type = "integer", required = true, nullable = false),
                                ProtoField(name = "cacheWrite", type = "integer", required = true, nullable = false),
                                ProtoField(name = "total", type = "integer", required = true, nullable = false)
                            )),
                        ProtoField(name = "cost", type = "number", required = true, nullable = false),
                        ProtoField(name = "contextUsage", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "tokens", type = "integer", required = true, nullable = false),
                                ProtoField(name = "contextWindow", type = "integer", required = true, nullable = false),
                                ProtoField(name = "percent", type = "number", required = true, nullable = false)
                            )),
                        ProtoField(name = "tokensPerSecond", type = "number", required = true, nullable = true),
                        ProtoField(name = "cacheHitRate", type = "number", required = true, nullable = true)
                    ))
            )
        ),
        "session-entries" to EndpointFields(
            request = listOf(
                ProtoField(name = "since", type = "string", required = false, nullable = false),
                ProtoField(name = "limit", type = "string", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "entries", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false)),
                ProtoField(name = "leafId", type = "string", required = true, nullable = true),
                ProtoField(name = "nextSince", type = "string", required = true, nullable = true)
            )
        ),
        "session-state" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "state", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "id", type = "string", required = true, nullable = false),
                        ProtoField(name = "cwd", type = "string", required = true, nullable = true),
                        ProtoField(name = "name", type = "string", required = true, nullable = true),
                        ProtoField(name = "firstUserText", type = "string", required = false, nullable = true),
                        ProtoField(name = "model", type = "any", required = true, nullable = true),
                        ProtoField(name = "thinkingLevel", type = "string", required = false, nullable = true),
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
                        ProtoField(name = "extensions", type = "object", required = false, nullable = false, fields = listOf(
                                ProtoField(name = "requested", type = "string", required = true, nullable = true),
                                ProtoField(name = "mode", type = "string", required = true, nullable = true),
                                ProtoField(name = "hubExtensions", type = "boolean", required = true, nullable = true),
                                ProtoField(name = "controllable", type = "boolean", required = true, nullable = false)
                            ))
                    )),
                ProtoField(name = "live", type = "boolean", required = true, nullable = false)
            )
        ),
        "session-thinking-get" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "level", type = "string", required = true, nullable = false),
                ProtoField(name = "levels", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "model", type = "string", required = true, nullable = true)
            )
        ),
        "session-prompt" to EndpointFields(
            request = listOf(
                ProtoField(name = "text", type = "string", required = false, nullable = false),
                ProtoField(name = "images", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "type", type = "string", required = false, nullable = false),
                            ProtoField(name = "data", type = "string", required = true, nullable = false),
                            ProtoField(name = "mimeType", type = "string", required = true, nullable = false)
                        ))),
                ProtoField(name = "streamingBehavior", type = "string", required = false, nullable = false),
                ProtoField(name = "clientMessageId", type = "string", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "disposition", type = "string", required = true, nullable = true),
                ProtoField(name = "claimed", type = "boolean", required = true, nullable = false),
                ProtoField(name = "mode", type = "string", required = false, nullable = false),
                ProtoField(name = "owner", type = "integer", required = false, nullable = true),
                ProtoField(name = "forwarded", type = "boolean", required = false, nullable = false),
                ProtoField(name = "dedupe", type = "boolean", required = false, nullable = false)
            )
        ),
        "session-abort" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false)
            )
        ),
        "session-model" to EndpointFields(
            request = listOf(
                ProtoField(name = "provider", type = "string", required = true, nullable = false),
                ProtoField(name = "modelId", type = "string", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "model", type = "string", required = true, nullable = false)
            )
        ),
        "session-thinking-set" to EndpointFields(
            request = listOf(
                ProtoField(name = "level", type = "string", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false)
            )
        ),
        "session-name" to EndpointFields(
            request = listOf(
                ProtoField(name = "name", type = "string", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "name", type = "string", required = true, nullable = false)
            )
        ),
        "session-compact" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false)
            )
        ),
        "session-command" to EndpointFields(
            request = listOf(
                ProtoField(name = "text", type = "string", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "command", type = "string", required = true, nullable = false),
                ProtoField(name = "message", type = "string", required = false, nullable = true),
                ProtoField(name = "text", type = "string", required = false, nullable = true),
                ProtoField(name = "stats", type = "object", required = false, nullable = false, fields = listOf(
                        ProtoField(name = "userMessages", type = "integer", required = true, nullable = false),
                        ProtoField(name = "assistantMessages", type = "integer", required = true, nullable = false),
                        ProtoField(name = "toolCalls", type = "integer", required = true, nullable = false),
                        ProtoField(name = "toolResults", type = "integer", required = true, nullable = false),
                        ProtoField(name = "thinkingBlocks", type = "integer", required = false, nullable = false),
                        ProtoField(name = "totalMessages", type = "integer", required = true, nullable = false),
                        ProtoField(name = "tokens", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "input", type = "integer", required = true, nullable = false),
                                ProtoField(name = "output", type = "integer", required = true, nullable = false),
                                ProtoField(name = "cacheRead", type = "integer", required = true, nullable = false),
                                ProtoField(name = "cacheWrite", type = "integer", required = true, nullable = false),
                                ProtoField(name = "total", type = "integer", required = true, nullable = false)
                            )),
                        ProtoField(name = "cost", type = "number", required = true, nullable = false),
                        ProtoField(name = "contextUsage", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "tokens", type = "integer", required = true, nullable = false),
                                ProtoField(name = "contextWindow", type = "integer", required = true, nullable = false),
                                ProtoField(name = "percent", type = "number", required = true, nullable = false)
                            )),
                        ProtoField(name = "tokensPerSecond", type = "number", required = true, nullable = true),
                        ProtoField(name = "cacheHitRate", type = "number", required = true, nullable = true)
                    )),
                ProtoField(name = "session", type = "object", required = false, nullable = true, fields = listOf(
                        ProtoField(name = "id", type = "string", required = true, nullable = false),
                        ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                        ProtoField(name = "name", type = "string", required = true, nullable = true),
                        ProtoField(name = "firstUserText", type = "string", required = true, nullable = true),
                        ProtoField(name = "model", type = "any", required = true, nullable = true),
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
                        ProtoField(name = "extensions", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "requested", type = "string", required = true, nullable = true),
                                ProtoField(name = "mode", type = "string", required = true, nullable = true),
                                ProtoField(name = "hubExtensions", type = "boolean", required = true, nullable = true),
                                ProtoField(name = "controllable", type = "boolean", required = true, nullable = false)
                            ))
                    )),
                ProtoField(name = "path", type = "string", required = false, nullable = true),
                ProtoField(name = "size", type = "integer", required = false, nullable = false),
                ProtoField(name = "model", type = "string", required = false, nullable = false),
                ProtoField(name = "current", type = "string", required = false, nullable = true),
                ProtoField(name = "list", type = "array", required = false, nullable = false),
                ProtoField(name = "name", type = "string", required = false, nullable = true),
                ProtoField(name = "level", type = "string", required = false, nullable = true),
                ProtoField(name = "levels", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "entryId", type = "string", required = false, nullable = false),
                ProtoField(name = "leafId", type = "string", required = false, nullable = true),
                ProtoField(name = "landing", type = "string", required = false, nullable = false),
                ProtoField(name = "unchanged", type = "boolean", required = false, nullable = false),
                ProtoField(name = "warnings", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "steering", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "followUp", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "removed", type = "integer", required = false, nullable = false),
                ProtoField(name = "source", type = "string", required = false, nullable = false),
                ProtoField(name = "disposition", type = "string", required = false, nullable = true)
            )
        ),
        "session-lease" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "live", type = "boolean", required = true, nullable = false),
                ProtoField(name = "status", type = "string", required = true, nullable = true)
            )
        ),
        "session-bridge-answer" to EndpointFields(
            request = listOf(
                ProtoField(name = "confirmed", type = "boolean", required = false, nullable = false),
                ProtoField(name = "password", type = "string", required = false, nullable = false),
                ProtoField(name = "cancelled", type = "boolean", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false)
            )
        ),
        "session-queue-get" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "steering", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "followUp", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "items", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "kind", type = "string", required = true, nullable = false),
                            ProtoField(name = "index", type = "integer", required = true, nullable = false),
                            ProtoField(name = "text", type = "string", required = true, nullable = false),
                            ProtoField(name = "source", type = "string", required = true, nullable = false),
                            ProtoField(name = "sourceTag", type = "object", required = true, nullable = true, fields = listOf(
                                    ProtoField(name = "source", type = "string", required = true, nullable = false),
                                    ProtoField(name = "kind", type = "string", required = true, nullable = true)
                                )),
                            ProtoField(name = "locked", type = "boolean", required = true, nullable = false)
                        ))),
                ProtoField(name = "version", type = "integer", required = true, nullable = false),
                ProtoField(name = "known", type = "boolean", required = true, nullable = false)
            )
        ),
        "session-queue-move" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "steering", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "followUp", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "items", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "kind", type = "string", required = true, nullable = false),
                            ProtoField(name = "index", type = "integer", required = true, nullable = false),
                            ProtoField(name = "text", type = "string", required = true, nullable = false),
                            ProtoField(name = "source", type = "string", required = true, nullable = false),
                            ProtoField(name = "sourceTag", type = "object", required = true, nullable = true, fields = listOf(
                                    ProtoField(name = "source", type = "string", required = true, nullable = false),
                                    ProtoField(name = "kind", type = "string", required = true, nullable = true)
                                )),
                            ProtoField(name = "locked", type = "boolean", required = true, nullable = false)
                        ))),
                ProtoField(name = "version", type = "integer", required = true, nullable = false)
            )
        ),
        "session-queue-remove" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "steering", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "followUp", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "items", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "kind", type = "string", required = true, nullable = false),
                            ProtoField(name = "index", type = "integer", required = true, nullable = false),
                            ProtoField(name = "text", type = "string", required = true, nullable = false),
                            ProtoField(name = "source", type = "string", required = true, nullable = false),
                            ProtoField(name = "sourceTag", type = "object", required = true, nullable = true, fields = listOf(
                                    ProtoField(name = "source", type = "string", required = true, nullable = false),
                                    ProtoField(name = "kind", type = "string", required = true, nullable = true)
                                )),
                            ProtoField(name = "locked", type = "boolean", required = true, nullable = false)
                        ))),
                ProtoField(name = "version", type = "integer", required = true, nullable = false)
            )
        ),
        "session-queue-update" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "steering", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "followUp", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "items", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "kind", type = "string", required = true, nullable = false),
                            ProtoField(name = "index", type = "integer", required = true, nullable = false),
                            ProtoField(name = "text", type = "string", required = true, nullable = false),
                            ProtoField(name = "source", type = "string", required = true, nullable = false),
                            ProtoField(name = "sourceTag", type = "object", required = true, nullable = true, fields = listOf(
                                    ProtoField(name = "source", type = "string", required = true, nullable = false),
                                    ProtoField(name = "kind", type = "string", required = true, nullable = true)
                                )),
                            ProtoField(name = "locked", type = "boolean", required = true, nullable = false)
                        ))),
                ProtoField(name = "version", type = "integer", required = true, nullable = false)
            )
        ),
        "session-export" to EndpointFields(
            request = listOf(
                ProtoField(name = "format", type = "string", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "path", type = "string", required = true, nullable = false),
                ProtoField(name = "size", type = "integer", required = true, nullable = false)
            )
        ),
        "session-fork" to EndpointFields(
            request = listOf(
                ProtoField(name = "entryId", type = "string", required = false, nullable = false),
                ProtoField(name = "userIndex", type = "integer", required = false, nullable = false),
                ProtoField(name = "clone", type = "boolean", required = false, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "cancelled", type = "boolean", required = true, nullable = false),
                ProtoField(name = "anchor", type = "string", required = false, nullable = false),
                ProtoField(name = "text", type = "string", required = false, nullable = true),
                ProtoField(name = "session", type = "object", required = false, nullable = false, fields = listOf(
                        ProtoField(name = "id", type = "string", required = true, nullable = false),
                        ProtoField(name = "cwd", type = "string", required = true, nullable = false),
                        ProtoField(name = "name", type = "string", required = true, nullable = true),
                        ProtoField(name = "firstUserText", type = "string", required = true, nullable = true),
                        ProtoField(name = "model", type = "any", required = true, nullable = true),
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
                        ProtoField(name = "extensions", type = "object", required = true, nullable = false, fields = listOf(
                                ProtoField(name = "requested", type = "string", required = true, nullable = true),
                                ProtoField(name = "mode", type = "string", required = true, nullable = true),
                                ProtoField(name = "hubExtensions", type = "boolean", required = true, nullable = true),
                                ProtoField(name = "controllable", type = "boolean", required = true, nullable = false)
                            ))
                    ))
            )
        ),
        "admin-status" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "version", type = "string", required = true, nullable = false),
                ProtoField(name = "startedAt", type = "string", required = true, nullable = false),
                ProtoField(name = "pid", type = "integer", required = true, nullable = false),
                ProtoField(name = "mode", type = "string", required = true, nullable = false),
                ProtoField(name = "modeReason", type = "string", required = true, nullable = true),
                ProtoField(name = "canRestart", type = "boolean", required = true, nullable = false),
                ProtoField(name = "canUpdate", type = "boolean", required = true, nullable = false),
                ProtoField(name = "updateDisabledReason", type = "string", required = true, nullable = true),
                ProtoField(name = "updateMethod", type = "string", required = true, nullable = false),
                ProtoField(name = "updateMethodSource", type = "string", required = true, nullable = false),
                ProtoField(name = "updateHint", type = "string", required = true, nullable = true),
                ProtoField(name = "resumeAfterRestart", type = "boolean", required = true, nullable = false),
                ProtoField(name = "restart", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "inProgress", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "last", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "id", type = "string", required = true, nullable = true),
                                ProtoField(name = "state", type = "string", required = true, nullable = true),
                                ProtoField(name = "at", type = "string", required = true, nullable = true)
                            ))
                    )),
                ProtoField(name = "update", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "inProgress", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "last", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "id", type = "string", required = true, nullable = true),
                                ProtoField(name = "state", type = "string", required = true, nullable = true),
                                ProtoField(name = "at", type = "string", required = true, nullable = true),
                                ProtoField(name = "clientRequestId", type = "string", required = false, nullable = true),
                                ProtoField(name = "phase", type = "string", required = false, nullable = true),
                                ProtoField(name = "terminal", type = "boolean", required = false, nullable = false),
                                ProtoField(name = "errorCode", type = "string", required = false, nullable = true)
                            ))
                    )),
                ProtoField(name = "interrupted", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "sessionId", type = "string", required = true, nullable = true),
                            ProtoField(name = "title", type = "string", required = true, nullable = true),
                            ProtoField(name = "cwd", type = "string", required = true, nullable = true),
                            ProtoField(name = "wasStreaming", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "at", type = "string", required = true, nullable = true),
                            ProtoField(name = "resumed", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "continueNotified", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "resumeSelected", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "prompt", type = "string", required = true, nullable = true),
                            ProtoField(name = "reason", type = "string", required = true, nullable = true),
                            ProtoField(name = "interruptedSubagents", type = "array", required = true, nullable = false),
                            ProtoField(name = "interruptedSubagentsTotal", type = "integer", required = true, nullable = false),
                            ProtoField(name = "interruptedSubagentsTruncated", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "interruptedSubagentsCapHit", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "subagentHandoff", type = "object", required = true, nullable = true)
                        ))),
                ProtoField(name = "liveSessions", type = "array", required = true, nullable = false, items = ProtoField(name = "", type = "object", required = true, nullable = false, fields = listOf(
                            ProtoField(name = "id", type = "string", required = true, nullable = false),
                            ProtoField(name = "title", type = "string", required = true, nullable = true),
                            ProtoField(name = "preview", type = "string", required = true, nullable = true),
                            ProtoField(name = "cwd", type = "string", required = true, nullable = true),
                            ProtoField(name = "pid", type = "integer", required = true, nullable = true),
                            ProtoField(name = "streaming", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "liveness", type = "string", required = true, nullable = false),
                            ProtoField(name = "inactive", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "meaningful", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "resumeEligible", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "resumeSkipReason", type = "string", required = true, nullable = true),
                            ProtoField(name = "presence", type = "string", required = true, nullable = false),
                            ProtoField(name = "work", type = "string", required = true, nullable = false),
                            ProtoField(name = "owner", type = "string", required = true, nullable = false),
                            ProtoField(name = "externalOwnerAlive", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "handedOffTo", type = "string", required = true, nullable = true),
                            ProtoField(name = "parked", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "revivable", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "revivableReason", type = "string", required = true, nullable = true),
                            ProtoField(name = "waiting", type = "boolean", required = true, nullable = false),
                            ProtoField(name = "expectWakeCount", type = "number", required = true, nullable = false)
                        ))),
                ProtoField(name = "service", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "running", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "pid", type = "integer", required = true, nullable = false),
                        ProtoField(name = "startedAt", type = "string", required = true, nullable = false),
                        ProtoField(name = "version", type = "string", required = true, nullable = false),
                        ProtoField(name = "installedVersion", type = "string", required = true, nullable = true),
                        ProtoField(name = "versionSkew", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "webAssetsVersion", type = "string", required = true, nullable = true),
                        ProtoField(name = "webAssetsSkew", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "listen", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "host", type = "string", required = true, nullable = false),
                                ProtoField(name = "port", type = "integer", required = true, nullable = false)
                            )),
                        ProtoField(name = "mode", type = "string", required = true, nullable = false),
                        ProtoField(name = "restartable", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "modeReason", type = "string", required = true, nullable = true),
                        ProtoField(name = "systemd", type = "object", required = true, nullable = true, fields = listOf(
                                ProtoField(name = "active", type = "boolean", required = true, nullable = false),
                                ProtoField(name = "sub", type = "string", required = true, nullable = true),
                                ProtoField(name = "mainPid", type = "integer", required = true, nullable = true),
                                ProtoField(name = "since", type = "string", required = true, nullable = true),
                                ProtoField(name = "nRestarts", type = "integer", required = true, nullable = true)
                            )),
                        ProtoField(name = "systemdAt", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "counts", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "live", type = "integer", required = true, nullable = false),
                        ProtoField(name = "working", type = "integer", required = true, nullable = false),
                        ProtoField(name = "parked", type = "integer", required = true, nullable = false),
                        ProtoField(name = "inactive", type = "integer", required = true, nullable = false),
                        ProtoField(name = "revivable", type = "integer", required = true, nullable = false)
                    )),
                ProtoField(name = "canOperate", type = "boolean", required = true, nullable = false)
            )
        ),
        "admin-update" to EndpointFields(
            request = listOf(
                ProtoField(name = "confirm", type = "string", required = true, nullable = false),
                ProtoField(name = "restart", type = "boolean", required = true, nullable = false),
                ProtoField(name = "resume", type = "boolean", required = false, nullable = false),
                ProtoField(name = "resumeSessions", type = "array", required = false, nullable = false, items = ProtoField(name = "", type = "string", required = true, nullable = false)),
                ProtoField(name = "resumePrompts", type = "object", required = false, nullable = false),
                ProtoField(name = "targetVersion", type = "string", required = true, nullable = false),
                ProtoField(name = "clientRequestId", type = "string", required = true, nullable = false)
            ),
            response = listOf(
                ProtoField(name = "ok", type = "boolean", required = true, nullable = false),
                ProtoField(name = "updateId", type = "string", required = true, nullable = false),
                ProtoField(name = "etaMs", type = "integer", required = true, nullable = false),
                ProtoField(name = "restart", type = "boolean", required = true, nullable = false),
                ProtoField(name = "deduped", type = "boolean", required = true, nullable = false),
                ProtoField(name = "phase", type = "string", required = false, nullable = true),
                ProtoField(name = "terminal", type = "boolean", required = false, nullable = false)
            )
        ),
        "admin-update-state" to EndpointFields(
            request = emptyList(),
            response = listOf(
                ProtoField(name = "id", type = "string", required = true, nullable = false),
                ProtoField(name = "state", type = "string", required = true, nullable = false),
                ProtoField(name = "at", type = "string", required = true, nullable = true),
                ProtoField(name = "phase", type = "string", required = true, nullable = false),
                ProtoField(name = "terminal", type = "boolean", required = true, nullable = false),
                ProtoField(name = "errorCode", type = "string", required = true, nullable = true),
                ProtoField(name = "versions", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "target", type = "string", required = true, nullable = true),
                        ProtoField(name = "installed", type = "string", required = true, nullable = true),
                        ProtoField(name = "running", type = "string", required = true, nullable = true),
                        ProtoField(name = "webAssetsVersion", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "restartId", type = "string", required = true, nullable = true),
                ProtoField(name = "rollback", type = "object", required = true, nullable = false, fields = listOf(
                        ProtoField(name = "attempted", type = "boolean", required = true, nullable = false),
                        ProtoField(name = "restoredVersion", type = "string", required = true, nullable = true),
                        ProtoField(name = "reasonCode", type = "string", required = true, nullable = true)
                    )),
                ProtoField(name = "clientRequestId", type = "string", required = false, nullable = true)
            )
        )
    )
}
