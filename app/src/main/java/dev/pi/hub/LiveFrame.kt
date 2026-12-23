package dev.pi.hub

/*
 * dispatch-r12 A2 / P3：`session_live` / `live_sessions` 全局帧的**纯函数**叶子（单测 `LiveFrameTest`）。
 *
 * 为什么不碰 org.json：JVM 单测里 android.jar 的 org.json 是桩，调方法即抛。这里用极小的手写
 * JSON 扫描器只认这两类帧的标量字段（session_live 顶层 + live_sessions.sessions[] 里的扁平对象），
 * 未知字段/嵌套对象一律跳过 —— 服务端只增字段不会打坏旧客户端。
 *
 * 口径（PLAN dispatch-r12 §1.2 / §1.2b）：
 * - `liveness` 三态 `active|parked|inactive`，但**运行时 active 优先**：isStreaming / isCompacting /
 *   status ∈ starting|running|thinking|compacting / liveness=="active" ⇒ 永不判 parked/可回收
 *   （修 U4「干活中被判待唤醒」）。
 * - `parked` 旧服务端兼容：旧服务端只有 `parked` 布尔（可能把干活中误标 true）而没有 `liveness`；
 *   无 active 证据时按 parked 布尔判「待唤醒」，有 active 证据时 active 覆盖。
 * - 抽屉 `sessions` 行：`session_live` 增量 patch 对应行（live:false **不删**抽屉行，只标非 live）；
 *   `live_sessions` 快照 patch 命中行，并把不在快照里的旧 live 行对账成非 live。
 * - 活跃清单（设置页「活跃会话」）：`reduceLiveRows` 里 `live:false` **删行**、快照**全量替换**
 *   （保留已载入的名称等展示字段）。
 */

internal const val LIVENESS_ACTIVE = "active"
internal const val LIVENESS_PARKED = "parked"
internal const val LIVENESS_INACTIVE = "inactive"

private val ACTIVE_STATUSES = setOf("starting", "running", "thinking", "compacting")

/** 只认契约三态（大小写/空白归一）；未知值/空串 ⇒ null（调用方按旧口径兜底，不编造状态）。 */
internal fun normalizeLiveness(raw: String?): String? {
    val v = raw?.trim()?.lowercase() ?: return null
    return if (v == LIVENESS_ACTIVE || v == LIVENESS_PARKED || v == LIVENESS_INACTIVE) v else null
}

internal fun isActiveStatus(status: String?): Boolean =
    status?.trim()?.lowercase()?.let { it in ACTIVE_STATUSES } == true

/**
 * 一帧 `session_live` / `live_sessions` 里的一行活跃状态补丁（解析结果，字段全为可空/缺省安全值）。
 *
 * [inactive] 可空：旧服务端这两类帧里不一定带 `inactive`（只有 `/v1/sessions` 行带），
 * null = 不改动既有行的会话级不活跃标记。
 */
internal data class LiveStatusPatch(
    val id: String,
    val live: Boolean = true,
    val parked: Boolean = false,
    val liveness: String? = null,
    val status: String? = null,
    val lastStatus: String? = null,
    val isStreaming: Boolean = false,
    val isCompacting: Boolean = false,
    val inactive: Boolean? = null,
    val cwd: String? = null,
    val updatedAt: String? = null,
    val reason: String? = null,
)

/** 一帧解析结果：单行增量（`session_live`）或全量快照（`live_sessions`）。 */
internal sealed interface LiveStatusFrame {
    data class Delta(val patch: LiveStatusPatch) : LiveStatusFrame
    data class Snapshot(val rows: List<LiveStatusPatch>) : LiveStatusFrame
}

/**
 * 全局事件流（`GET /v1/events`，契约 id `global-events`）只该消费的四类帧（dispatch-r13 A-LIVE）。
 * 其余帧（`text_delta` / `status` / `user_message` / `closed` / `heartbeat` …）全局流不投递，
 * 真收到也一律 [IGNORED]：全局流不带会话增量，绝不能串进当前会话的 messages/缓冲。
 */
internal enum class GlobalFrameKind { LIVE, SNAPSHOT, ADDED, DELETED, IGNORED }

/** 把一帧 `type` 映射成全局事件流的消费类别（纯函数，单测 `GlobalLiveSseTest`）。 */
internal fun globalFrameKind(type: String?): GlobalFrameKind = when (type?.trim()) {
    ProtocolConst.EVENT_SESSION_LIVE -> GlobalFrameKind.LIVE
    ProtocolConst.EVENT_LIVE_SESSIONS -> GlobalFrameKind.SNAPSHOT
    ProtocolConst.EVENT_SESSION_ADDED -> GlobalFrameKind.ADDED
    ProtocolConst.EVENT_SESSION_DELETED -> GlobalFrameKind.DELETED
    else -> GlobalFrameKind.IGNORED
}

/**
 * 有效判活状态（纯函数）：返回值恒为 [LIVENESS_ACTIVE] / [LIVENESS_PARKED] / [LIVENESS_INACTIVE] 之一。
 *
 * 优先级：非 live ⇒ inactive；active 证据（isStreaming / isCompacting / active status / lastStatus=running /
 * liveness=active）⇒ active（**覆盖 parked 与 liveness=parked/inactive**）；否则有 liveness 用 liveness；
 * 旧服务端只有 parked 布尔时（liveness=null）parked ⇒ parked；其余 ⇒ inactive。
 */
internal fun effectiveLiveness(
    live: Boolean,
    status: String?,
    isStreaming: Boolean,
    isCompacting: Boolean,
    liveness: String?,
    parked: Boolean,
    lastStatus: String? = null,
): String {
    if (!live) return LIVENESS_INACTIVE
    val lv = normalizeLiveness(liveness)
    val active = isStreaming || isCompacting || isActiveStatus(status) ||
        lastStatus?.trim()?.equals("running", ignoreCase = true) == true ||
        lv == LIVENESS_ACTIVE
    if (active) return LIVENESS_ACTIVE
    return when (lv) {
        LIVENESS_PARKED -> LIVENESS_PARKED
        LIVENESS_INACTIVE -> LIVENESS_INACTIVE
        // 旧服务端没有 liveness 字段：只有 parked 布尔可依（缺省 false ⇒ 按不活跃处理）
        else -> if (parked) LIVENESS_PARKED else LIVENESS_INACTIVE
    }
}

/** 会话行（[SessionItem]）的有效判活状态：抽屉徽标 / 活跃清单 / 状态文案共用这一把尺子。 */
internal fun effectiveLiveness(session: SessionItem): String =
    effectiveLiveness(
        live = session.live,
        status = session.status,
        isStreaming = session.isStreaming,
        isCompacting = session.isCompacting,
        liveness = session.liveness,
        parked = session.parked,
        lastStatus = session.lastStatus,
    )

/**
 * 抽屉会话行的判活徽标文案（dispatch-r12 A2 #4）：active/streaming 中恒 null（绝不显示「待唤醒」）；
 * 只有「live 且 idle+parked」才显示「待唤醒」；「非 live 且已标记 inactive」显示「不活跃」。
 */
internal fun sessionLivenessBadge(session: SessionItem): String? {
    val lv = effectiveLiveness(session)
    // 行内三态开关（statusBadge）把 lastStatus=running 也画成转圈（老服务端在跑证据）⇒
    // 那一行是 active，绝不叠加「待唤醒」或「不活跃」徽标（dispatch-r12 A3 语义统一）。
    val spinnerEvidence = session.lastStatus?.trim()?.equals("running", ignoreCase = true) == true
    return when {
        lv == LIVENESS_ACTIVE || spinnerEvidence -> null
        session.live && lv == LIVENESS_PARKED -> Strings.t("live.parked")
        !session.live && session.inactive -> Strings.t("live.inactive")
        else -> null
    }
}

/** 活跃清单每行的状态文案（`生成中 / 运行中 / 待唤醒 / 不活跃`，按 liveness+parked+streaming 判定）。 */
internal fun liveRowStatusLabel(session: SessionItem): String {
    val lv = effectiveLiveness(session)
    val status = session.status?.trim()?.lowercase()
    val streaming = session.isStreaming || session.isCompacting ||
        status == "thinking" || status == "compacting"
    return when {
        lv == LIVENESS_ACTIVE && streaming -> Strings.t("live.generating")
        lv == LIVENESS_ACTIVE -> Strings.t("subagent.state.running")
        lv == LIVENESS_PARKED -> Strings.t("live.parked")
        else -> Strings.t("live.inactive")
    }
}

private fun normalizedPatchLiveness(patch: LiveStatusPatch): String =
    if (!patch.live) LIVENESS_INACTIVE
    else effectiveLiveness(
        live = true,
        status = patch.status,
        isStreaming = patch.isStreaming,
        isCompacting = patch.isCompacting,
        liveness = patch.liveness,
        parked = patch.parked,
        lastStatus = patch.lastStatus,
    )

/** 行是否在本轮工作中（与 web `patchRowLive` 的 wasBusy 同口径）：running / streaming / compacting / active status。 */
private fun rowBusyForContent(row: SessionItem): Boolean =
    row.isStreaming || row.isCompacting || isActiveStatus(row.status) ||
        row.lastStatus?.trim()?.equals("running", ignoreCase = true) == true

/** 补丁是否宣称本轮在工作（同口径的 nextBusy）。 */
private fun patchBusyForContent(patch: LiveStatusPatch): Boolean =
    patch.live && (patch.isStreaming || patch.isCompacting || isActiveStatus(patch.status) ||
        patch.lastStatus?.trim()?.equals("running", ignoreCase = true) == true)

private fun applyLivePatchToRow(row: SessionItem, patch: LiveStatusPatch): SessionItem {
    val lv = normalizedPatchLiveness(patch)
    // 行时间戳（updatedAt）只接受「真实轮次推进」的帧：本轮在跑（running / streaming / compacting）
    // 或 lastStatus 从非 done 收口到 done；同态 idle/done 帧（例如只读 RPC/lease 刷过 lastActivity 的
    // 对账帧）即使 updatedAt 更大也不写回 —— 否则刚读过（readAt 已追上）的会话会被重新推成未读绿点
    // （2026-12-23 回归，与 web `live-status.js#patchRowLive` 同口径）。
    val prevLastStatus = row.lastStatus?.trim()?.lowercase()
    val nextLastStatus = (patch.lastStatus ?: row.lastStatus)?.trim()?.lowercase()
    val acceptedContentTime = rowBusyForContent(row) || patchBusyForContent(patch) ||
        (nextLastStatus == "done" && prevLastStatus != "done")
    val candidateUpdatedAt = patch.updatedAt?.takeIf { it.isNotBlank() }
    val nextUpdatedAt = if (
        candidateUpdatedAt != null &&
        candidateUpdatedAt > (row.updatedAt ?: "") &&
        acceptedContentTime
    ) {
        candidateUpdatedAt
    } else {
        row.updatedAt
    }
    return row.copy(
        live = patch.live,
        status = patch.status,
        lastStatus = patch.lastStatus ?: row.lastStatus,
        isStreaming = patch.live && patch.isStreaming,
        isCompacting = patch.live && patch.isCompacting,
        liveness = lv,
        parked = patch.live && lv == LIVENESS_PARKED,
        inactive = patch.inactive ?: row.inactive,
        cwd = patch.cwd?.takeIf { it.isNotBlank() } ?: row.cwd,
        updatedAt = nextUpdatedAt,
    )
}

private fun LiveStatusPatch.toSessionItem(): SessionItem {
    val lv = normalizedPatchLiveness(this)
    return SessionItem(
        id = id,
        name = null,
        preview = null,
        cwd = cwd?.takeIf { it.isNotBlank() },
        model = null,
        updatedAt = updatedAt?.takeIf { it.isNotBlank() },
        createdAt = null,
        live = live,
        status = status,
        lastStatus = lastStatus,
        inactive = inactive ?: false,
        liveness = lv,
        parked = live && lv == LIVENESS_PARKED,
        isStreaming = live && isStreaming,
        isCompacting = live && isCompacting,
    )
}

/** 把一帧 `session_live` 增量 patch 到抽屉 `sessions` 的对应行（没有该行 ⇒ 原样返回同一实例）。 */
internal fun applyLivePatch(rows: List<SessionItem>, patch: LiveStatusPatch): List<SessionItem> {
    val idx = rows.indexOfFirst { it.id == patch.id }
    if (idx < 0) return rows
    val old = rows[idx]
    val updated = applyLivePatchToRow(old, patch)
    return if (updated == old) rows else rows.toMutableList().also { it[idx] = updated }
}

/**
 * 把一帧 `session_live` / `live_sessions` 应用到抽屉 `sessions` 行：
 * - 增量：只 patch 对应 id 行（`live:false` 也只标非 live，**不删**历史会话行）；
 * - 快照：命中行 patch；不在快照里的旧 live 行对账成非 live/inactive（不删行，历史仍在磁盘）。
 */
internal fun applyLiveFrameToSessions(sessions: List<SessionItem>, frame: LiveStatusFrame): List<SessionItem> =
    when (frame) {
        is LiveStatusFrame.Delta -> applyLivePatch(sessions, frame.patch)
        is LiveStatusFrame.Snapshot -> {
            val byId = frame.rows.associateBy { it.id }
            var changed = false
            val out = sessions.map { row ->
                val next = when {
                    byId.containsKey(row.id) -> applyLivePatchToRow(row, byId.getValue(row.id))
                    row.live -> row.copy(
                        live = false,
                        status = null,
                        parked = false,
                        liveness = LIVENESS_INACTIVE,
                        isStreaming = false,
                        isCompacting = false,
                    )
                    else -> row
                }
                if (next != row) changed = true
                next
            }
            if (changed) out else sessions
        }
    }

/**
 * 活跃清单 reducer（设置页「活跃会话」的 live 行列表，`GET /v1/sessions?live=1` + SSE 对账）：
 * - `live_sessions` 快照 ⇒ **全量替换**（行的集合与顺序都跟快照；已载入行的 name/preview 等展示字段保留）；
 * - `session_live` 且 `live:false` ⇒ **删行**（会话已停/回收槽位）；
 * - `session_live` 且 `live:true` ⇒ 命中就地 patch，未命中追加。
 */
internal fun reduceLiveRows(current: List<SessionItem>, frame: LiveStatusFrame): List<SessionItem> =
    when (frame) {
        is LiveStatusFrame.Snapshot -> {
            val byId = current.associateBy { it.id }
            frame.rows.map { patch ->
                val old = byId[patch.id]
                if (old != null) applyLivePatchToRow(old, patch) else patch.toSessionItem()
            }
        }
        is LiveStatusFrame.Delta -> {
            val patch = frame.patch
            if (!patch.live) {
                if (current.none { it.id == patch.id }) current else current.filterNot { it.id == patch.id }
            } else {
                val idx = current.indexOfFirst { it.id == patch.id }
                if (idx < 0) current + patch.toSessionItem()
                else {
                    val old = current[idx]
                    val updated = applyLivePatchToRow(old, patch)
                    if (updated == old) current else current.toMutableList().also { it[idx] = updated }
                }
            }
        }
    }

/**
 * 活跃数量控制通道的错误文案（dispatch-r12 U2）：401 明确说未授权，旧服务端 404 说升级，
 * 400 错误码（[ProtocolConst.ERROR_INVALID_MAX_LIVE] / [ProtocolConst.ERROR_INVALID_SETTINGS] /
 * [ProtocolConst.ERROR_INVALID_INACTIVE] / [ProtocolConst.ERROR_SESSION_NOT_FOUND]）走具名常量。
 */
internal fun activeSettingsErrorText(err: Throwable): String = when {
    err is HubHttpException && err.code == 401 -> Strings.t("error.client.activeUnauthorized401")
    err is HubHttpException && err.code == 403 -> Strings.t("error.client.activeForbidden403")
    err is HubHttpException && err.errorCode == ProtocolConst.ERROR_INVALID_MAX_LIVE ->
        Strings.t("error.invalid_max_live", "message" to err.message)
    err is HubHttpException && err.errorCode == ProtocolConst.ERROR_INVALID_SETTINGS ->
        Strings.t("error.invalid_settings", "message" to err.message)
    err is HubHttpException && err.errorCode == ProtocolConst.ERROR_INVALID_INACTIVE ->
        Strings.t("error.invalid_inactive", "message" to err.message)
    err is HubHttpException && err.errorCode == ProtocolConst.ERROR_SESSION_NOT_FOUND ->
        Strings.t("error.session_not_found")
    err is HubHttpException && err.code == 404 -> Strings.t("error.client.oldServer404")
    err is java.net.SocketTimeoutException -> Strings.t("error.client.requestTimeout")
    err is java.io.IOException && err.message.isNullOrBlank() -> Strings.t("error.client.connectionInterrupted")
    else -> {
        val msg = err.message
        if (msg.isNullOrBlank()) Strings.t("error.client.requestFailed", "class" to err.javaClass.simpleName)
        else Strings.errorText((err as? HubHttpException)?.errorCode, msg)
    }
}

/* ---------------------------- 极简 JSON 扫描（只读这两类帧） ---------------------------- */

/**
 * 解析一帧 `session_live` / `live_sessions` 的原始 data JSON 文本（[raw]）。
 *
 * 非对象/缺 `type`/未知 `type` ⇒ null（调用方按未知帧忽略）；`session_live` 缺 id ⇒ null。
 */
internal fun parseLiveStatusFrame(raw: String): LiveStatusFrame? {
    if (raw.isBlank()) return null
    val type = scanFlatFields(raw)["type"]?.trim() ?: return null
    return when (type) {
        ProtocolConst.EVENT_SESSION_LIVE ->
            parseLiveStatusPatch(raw)?.let { LiveStatusFrame.Delta(it) }
        ProtocolConst.EVENT_LIVE_SESSIONS ->
            LiveStatusFrame.Snapshot(topLevelArrayObjects(raw, "sessions").mapNotNull(::parseLiveStatusPatch))
        else -> null
    }
}

/** 解析一个扁平对象（`session_live` 顶层或 `live_sessions.sessions[]` 元素）成一个补丁；缺 id ⇒ null。 */
internal fun parseLiveStatusPatch(obj: String): LiveStatusPatch? {
    val f = scanFlatFields(obj)
    val id = f["id"]?.trim().orEmpty()
    if (id.isEmpty()) return null
    return LiveStatusPatch(
        id = id,
        live = f["live"]?.let(::parseJsonBool) ?: true,
        parked = f["parked"]?.let(::parseJsonBool) ?: false,
        liveness = normalizeLiveness(f["liveness"]),
        status = f["status"],
        lastStatus = f["lastStatus"],
        isStreaming = f["isStreaming"]?.let(::parseJsonBool) ?: false,
        isCompacting = f["isCompacting"]?.let(::parseJsonBool) ?: false,
        inactive = if (f.containsKey("inactive")) f["inactive"]?.let(::parseJsonBool) else null,
        cwd = f["cwd"],
        updatedAt = f["updatedAt"],
        reason = f["reason"],
    )
}

private fun parseJsonBool(raw: String): Boolean? = when (raw.trim().lowercase()) {
    "true" -> true
    "false" -> false
    else -> null
}

/** 顶层扁平对象的标量字段：字符串去引号并反转义，`null` 值记为 null，true/false/数字按原文。 */
private fun scanFlatFields(raw: String): Map<String, String?> {
    val out = HashMap<String, String?>()
    var i = raw.indexOf('{')
    if (i < 0) return out
    i++
    while (i < raw.length) {
        while (i < raw.length && (raw[i].isWhitespace() || raw[i] == ',')) i++
        if (i >= raw.length || raw[i] == '}') break
        if (raw[i] != '"') {
            i++
            continue
        }
        val keyEnd = jsonStringEnd(raw, i + 1)
        if (keyEnd < 0) break
        val key = unescapeJsonString(raw.substring(i + 1, keyEnd))
        i = keyEnd + 1
        while (i < raw.length && raw[i].isWhitespace()) i++
        if (i >= raw.length || raw[i] != ':') continue
        i++
        while (i < raw.length && raw[i].isWhitespace()) i++
        if (i >= raw.length) break
        when (raw[i]) {
            '"' -> {
                val end = jsonStringEnd(raw, i + 1)
                if (end < 0) break
                out[key] = unescapeJsonString(raw.substring(i + 1, end))
                i = end + 1
            }
            '{' -> i = skipNested(raw, i, '{', '}')
            '[' -> i = skipNested(raw, i, '[', ']')
            else -> {
                var k = i
                while (k < raw.length && raw[k] != ',' && raw[k] != '}' && !raw[k].isWhitespace()) k++
                val token = raw.substring(i, k)
                out[key] = if (token == "null") null else token
                i = k
            }
        }
    }
    return out
}

/** 顶层字段 [key] 若为数组，返回数组里的每个顶层对象原文（嵌套/字符串内的括号不误切）。 */
private fun topLevelArrayObjects(raw: String, key: String): List<String> {
    var i = raw.indexOf('{')
    if (i < 0) return emptyList()
    i++
    while (i < raw.length) {
        while (i < raw.length && (raw[i].isWhitespace() || raw[i] == ',')) i++
        if (i >= raw.length || raw[i] == '}') break
        if (raw[i] != '"') {
            i++
            continue
        }
        val keyEnd = jsonStringEnd(raw, i + 1)
        if (keyEnd < 0) break
        val name = unescapeJsonString(raw.substring(i + 1, keyEnd))
        i = keyEnd + 1
        while (i < raw.length && raw[i].isWhitespace()) i++
        if (i >= raw.length || raw[i] != ':') continue
        i++
        while (i < raw.length && raw[i].isWhitespace()) i++
        if (i >= raw.length) break
        when (raw[i]) {
            '"' -> {
                val end = jsonStringEnd(raw, i + 1)
                if (end < 0) break
                i = end + 1
            }
            '{' -> i = skipNested(raw, i, '{', '}')
            '[' -> {
                if (name == key) {
                    val close = matchingEnd(raw, i, '[', ']')
                    if (close < 0) return emptyList()
                    return objectsInArray(raw.substring(i + 1, close))
                }
                i = skipNested(raw, i, '[', ']')
            }
            else -> {
                while (i < raw.length && raw[i] != ',' && raw[i] != '}' && !raw[i].isWhitespace()) i++
            }
        }
    }
    return emptyList()
}

private fun objectsInArray(body: String): List<String> {
    val out = ArrayList<String>()
    var i = 0
    while (i < body.length) {
        val ch = body[i]
        if (ch == '"') {
            val end = jsonStringEnd(body, i + 1)
            i = if (end < 0) body.length else end + 1
            continue
        }
        if (ch == '{') {
            val close = matchingEnd(body, i, '{', '}')
            if (close < 0) break
            out += body.substring(i, close + 1)
            i = close + 1
            continue
        }
        i++
    }
    return out
}

/** [start] 处是开括号（open）；返回匹配闭括号的下标（找不到 ⇒ -1）。字符串里的括号跳过。 */
private fun matchingEnd(raw: String, start: Int, open: Char, close: Char): Int {
    var depth = 0
    var k = start
    while (k < raw.length) {
        val c = raw[k]
        when {
            c == '"' -> {
                val end = jsonStringEnd(raw, k + 1)
                if (end < 0) return -1
                k = end + 1
                continue
            }
            c == open -> depth++
            c == close -> {
                depth--
                if (depth == 0) return k
            }
        }
        k++
    }
    return -1
}

private fun skipNested(raw: String, start: Int, open: Char, close: Char): Int {
    val end = matchingEnd(raw, start, open, close)
    return if (end < 0) raw.length else end + 1
}

private fun jsonStringEnd(raw: String, start: Int): Int {
    var k = start
    while (k < raw.length) {
        when (raw[k]) {
            '\\' -> k += 2
            '"' -> return k
            else -> k++
        }
    }
    return -1
}

private fun unescapeJsonString(s: String): String {
    if ('\\' !in s) return s
    val sb = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
        val ch = s[i]
        if (ch != '\\' || i + 1 >= s.length) {
            sb.append(ch)
            i++
            continue
        }
        when (val n = s[i + 1]) {
            'n' -> sb.append('\n')
            't' -> sb.append('\t')
            'r' -> sb.append('\r')
            'b' -> sb.append('\b')
            'f' -> sb.append('\u000C')
            '"' -> sb.append('"')
            '\\' -> sb.append('\\')
            '/' -> sb.append('/')
            'u' -> {
                if (i + 5 < s.length) {
                    val code = s.substring(i + 2, i + 6).toIntOrNull(16)
                    if (code != null) {
                        sb.append(code.toChar())
                        i += 4
                    } else sb.append(n)
                } else sb.append(n)
            }
            else -> sb.append(n)
        }
        i += 2
    }
    return sb.toString()
}
