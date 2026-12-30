package dev.pi.hub

/**
 * 输入框草稿的键（r10 F7：草稿按会话隔离；user-todo-20261222 R6 D5/D6：再加主机维度）。
 *
 * - 已有会话（含「项目里的空会话」）→ 按会话 id：各自独立一份；
 * - 新会话窗口（`currentId == null`）→ 按工作区（cwd）：同一项目共用一个「新开窗口」草稿，
 *   切到别的项目再切回来，没发出去的草稿还在；
 * - **按主机作用域**（[draftKeyForHost]）：`s@<hostId>:<id>` / `n@<hostId>:<dir>`。两台主机同路径
 *   `/home/x/proj` 或同名会话 id 的新会话草稿/附件不再互串（旧的无主机前缀键由
 *   [migrateDraftKeysForHost] 一次性改写给首个主机）；没有主机（首次连接页）时退回旧形 `s:<id>`/`n:<dir>`。
 */
internal fun draftKeyOf(hostId: String?, sessionId: String?, activeCwd: String, cwd: String): String {
    val id = sessionId?.trim().orEmpty()
    val base = if (id.isNotEmpty()) {
        "s:$id"
    } else {
        val dir = activeCwd.trim().ifBlank { cwd.trim() }
        "n:${dir.ifBlank { "-" }}"
    }
    return draftKeyForHost(base, hostId)
}

/**
 * 给旧的草稿键（`s:<id>` / `n:<dir>`）套上主机作用域（`s@<hostId>:<id>` / `n@<hostId>:<dir>`）。
 * 幂等：已经带 `s@`/`n@` 前缀的键原样返回；没有 hostId 时原样返回（无主机 = legacy 形）。
 */
internal fun draftKeyForHost(key: String, hostId: String?): String {
    val h = hostId?.trim().orEmpty()
    if (h.isEmpty()) return key
    return when {
        key.startsWith("s:") -> "s@$h:${key.removePrefix("s:")}"
        key.startsWith("n:") -> "n@$h:${key.removePrefix("n:")}"
        else -> key
    }
}

/** 把 legacy 全局 `drafts` 表（键无主机维度）整体改写成首个主机的形态（幂等；判断在 `PrefsKeys` / `Prefs`）。 */
internal fun migrateDraftKeysForHost(map: Map<String, String>, hostId: String?): Map<String, String> {
    if (hostId.isNullOrBlank() || map.isEmpty()) return map
    val out = LinkedHashMap<String, String>(map.size)
    for ((k, v) in map) out[draftKeyForHost(k, hostId)] = v
    return out
}

/** 草稿表上限：超过就丢最早写入的（输入窗口是短期状态，不做无限历史）。 */
internal const val DRAFT_MAX_ENTRIES = 40

/**
 * 草稿落盘/还原：`key \t 正文` 每行一条，正文里的 `\` / `\n` / `\t` / `\r` 转义。
 * 手写编码而不是 JSON：`org.json` 在 JVM 单测里是空桩，用纯字符串才能离线测。
 */
internal fun encodeDrafts(map: Map<String, String>): String {
    if (map.isEmpty()) return ""
    val kept = map.entries.filter { it.value.isNotBlank() }.takeLast(DRAFT_MAX_ENTRIES)
    return kept.joinToString("\n") { (k, v) -> "${escapeLineField(k)}\t${escapeLineField(v)}" }
}

internal fun decodeDrafts(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    val out = LinkedHashMap<String, String>()
    for (line in raw.split("\n")) {
        val i = line.indexOf('\t')
        if (i <= 0) continue
        val key = unescapeLineField(line.substring(0, i))
        val text = unescapeLineField(line.substring(i + 1))
        if (key.isNotEmpty() && text.isNotBlank()) out[key] = text
    }
    return out
}

// 行式键值转义（原 escapeDraft/unescapeDraft）已收敛到 JsonText.kt：escapeLineField/unescapeLineField。

/**
 * 切主机（selectHost）前是否把内存 `_drafts` 落盘到旧主机的 scope。
 *
 * 只有旧激活主机**仍在名单里**才写（REVIEW-android-host-isolation P1）：`deleteHost` 删掉激活主机后
 * `prefs.hosts` 里已经没有它，而 `prefs.drafts` 的 setter 按 `activeHostProfile()`（激活 id 失效退第一台）
 * 解析出幸存主机 B 的 scope；此时无条件 flush 会把被删主机 A 的草稿表整份写进 `drafts.<B>`，覆盖 B 的草稿。
 */
internal fun shouldFlushDraftsOnHostSwitch(oldHostId: String, hosts: List<HostProfile>): Boolean =
    oldHostId.isNotBlank() && hosts.any { it.id == oldHostId }

/**
 * 删主机后从内存草稿/附件表里丢掉被删主机的键（`s@<hostId>:` / `n@<hostId>:`，REVIEW P2 内存残留）。
 * 带冒号的前缀精确匹配：`host-a` 不会误伤 `host-a2`；空 hostId 原样返回（无主机 = legacy 形）。
 */
internal fun <T> withoutHostDraftKeys(map: Map<String, T>, hostId: String): Map<String, T> {
    val h = hostId.trim()
    if (h.isEmpty()) return map
    val sPrefix = "s@$h:"
    val nPrefix = "n@$h:"
    return map.filterKeys { !it.startsWith(sPrefix) && !it.startsWith(nPrefix) }
}

// ---------------------------------------------------------------------------
// Content edit drafts (client-audit 20261224 / 05-draft-semantics P0), same rules as web
// `model-drafts.js`: separate `draftEdits` table (20 max, independent quota), JSON payload v1,
// pure functions consumed by ViewModel/Ui and cross-end fixtures `draft-records.json`.
// ---------------------------------------------------------------------------

/** Content edit draft table cap (independent of composer 40). */
internal const val DRAFT_EDIT_MAX_ENTRIES = 20

/** Max payload text length (chars); over this stays in memory only, never silently truncated. */
internal const val DRAFT_EDIT_MAX_TEXT = 8000

internal const val DRAFT_EDIT_TTL_MS = 7L * 24 * 60 * 60 * 1000
internal const val DRAFT_EDIT_ORPHAN_TTL_MS = 2L * 24 * 60 * 60 * 1000
internal const val DRAFT_STATUS_FRESH = "fresh"
internal const val DRAFT_STATUS_STALE_SOURCE = "stale-source"

internal val DRAFT_EDIT_KINDS: Set<String> = setOf("message-edit", "rewind-edit", "queue-edit")

private val DRAFT_EDIT_TARGET_RE = Regex("^[A-Za-z0-9_.:-]{1,64}$")

internal data class DraftRecordKey(val sessionKey: String, val kind: String, val targetRef: String)

internal data class DraftEditAttachment(val name: String, val path: String)

internal data class DraftEditRecord(
    val v: Int = 1,
    val kind: String,
    val sessionId: String,
    val targetId: String,
    val text: String,
    val attachments: List<DraftEditAttachment> = emptyList(),
    val sourceHash: String = "",
    val onPathAtSave: Boolean = true,
    val savedAt: Long = 0L,
    val seq: Long = 0L,
)

internal data class DraftEditSource(val exists: Boolean, val text: String = "", val onActivePath: Boolean = true)

internal data class DraftEditStatus(val status: String, val reopen: Boolean, val offer: String, val keepText: Boolean)

internal data class DraftEditKeyCap(val kept: List<String>, val dropped: List<String>)

internal data class DraftRetentionRow(
    val key: String,
    val sessionKey: String = "",
    val savedAt: Long = 0L,
    val state: String = "fresh",
)

internal data class DraftRetentionPlan(val kept: List<String>, val dropped: List<String>)

/** Physical key: `sessionKey|kind|targetRef`; bad dimension -> null (caller stores nothing). */
internal fun draftRecordKey(sessionKey: String?, kind: String?, targetRef: String?): String? {
    val session = sessionKey.orEmpty()
    val k = kind.orEmpty()
    val target = targetRef.orEmpty()
    if (session.isEmpty() || session.any { it == '\t' || it == '\n' || it == '\r' }) return null
    if (k !in DRAFT_EDIT_KINDS) return null
    if (!DRAFT_EDIT_TARGET_RE.matches(target)) return null
    return "$session|$k|$target"
}

/** Physical key -> {sessionKey, kind, targetRef}; split right-to-left so sessionKey may contain `|`. */
internal fun parseDraftRecordKey(recordKey: String?): DraftRecordKey? {
    val raw = recordKey.orEmpty()
    val last = raw.lastIndexOf('|')
    if (last <= 0) return null
    val prev = raw.lastIndexOf('|', last - 1)
    if (prev <= 0) return null
    val sessionKey = raw.substring(0, prev)
    val kind = raw.substring(prev + 1, last)
    val targetRef = raw.substring(last + 1)
    if (draftRecordKey(sessionKey, kind, targetRef) == null) return null
    return DraftRecordKey(sessionKey, kind, targetRef)
}

/** FNV-1a 32-bit over UTF-8 -> 8 lowercase hex chars (same value as web draftSourceHash). */
internal fun draftSourceHash(text: String?): String {
    val bytes = (text ?: "").toByteArray(Charsets.UTF_8)
    var hash = 0x811c9dc5L
    for (b in bytes) {
        hash = hash xor (b.toLong() and 0xFFL)
        hash = (hash * 0x01000193L) and 0xFFFFFFFFL
    }
    return hash.toString(16).padStart(8, '0')
}

internal fun normalizeDraftEditRecord(record: DraftEditRecord?): DraftEditRecord? {
    if (record == null) return null
    if (record.kind !in DRAFT_EDIT_KINDS) return null
    val sessionId = record.sessionId.trim()
    val targetId = record.targetId.trim()
    if (sessionId.isEmpty() || targetId.isEmpty()) return null
    // 空正文不落盘（与 web normalizeDraftEditRecord 同口径：附录制附件-only 编辑态也不存，只留原文）
    if (record.text.isBlank()) return null
    val attachments = ArrayList<DraftEditAttachment>()
    for (att in record.attachments) {
        val name = att.name.trim()
        val path = att.path.trim()
        if (name.isEmpty() && path.isEmpty()) continue
        attachments.add(DraftEditAttachment(name, path))
    }
    return DraftEditRecord(
        v = 1,
        kind = record.kind,
        sessionId = sessionId,
        targetId = targetId,
        text = record.text,
        attachments = attachments,
        sourceHash = record.sourceHash,
        onPathAtSave = record.onPathAtSave,
        savedAt = maxOf(0L, record.savedAt),
        seq = maxOf(0L, record.seq),
    )
}

/** Payload record -> JSON string (empty string for invalid record). */
internal fun encodeDraftEditRecord(record: DraftEditRecord?): String {
    val r = normalizeDraftEditRecord(record) ?: return ""
    val sb = StringBuilder(96)
    sb.append("{\"v\":1")
    sb.append(",\"kind\":").append(jsonString(r.kind))
    sb.append(",\"sessionId\":").append(jsonString(r.sessionId))
    sb.append(",\"targetId\":").append(jsonString(r.targetId))
    sb.append(",\"text\":").append(jsonString(r.text))
    if (r.attachments.isNotEmpty()) {
        sb.append(",\"attachments\":[")
        r.attachments.forEachIndexed { index, att ->
            if (index > 0) sb.append(',')
            sb.append("{\"name\":").append(jsonString(att.name))
                .append(",\"path\":").append(jsonString(att.path)).append('}')
        }
        sb.append(']')
    }
    sb.append(",\"sourceHash\":").append(jsonString(r.sourceHash))
    sb.append(",\"onPathAtSave\":").append(r.onPathAtSave)
    sb.append(",\"savedAt\":").append(r.savedAt)
    sb.append(",\"seq\":").append(r.seq)
    sb.append('}')
    return sb.toString()
}

/** JSON string -> payload record (bad JSON / bad fields -> null). Hand-written parser (org.json is a JVM stub). */
@Suppress("UNCHECKED_CAST")
internal fun parseDraftEditRecord(raw: String?): DraftEditRecord? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val parsed = runCatching { DraftEditJsonParser(text).parseRoot() }.getOrNull() ?: return null
    val obj = parsed as? Map<String, Any?> ?: return null
    val kind = obj["kind"] as? String ?: return null
    val sessionId = obj["sessionId"] as? String ?: return null
    val targetId = obj["targetId"] as? String ?: return null
    val bodyText = obj["text"] as? String ?: return null
    val attachments = ArrayList<DraftEditAttachment>()
    (obj["attachments"] as? List<*>)?.forEach { rawAtt ->
        val m = rawAtt as? Map<String, Any?> ?: return@forEach
        attachments.add(
            DraftEditAttachment(
                name = (m["name"] as? String).orEmpty(),
                path = (m["path"] as? String).orEmpty(),
            ),
        )
    }
    return normalizeDraftEditRecord(
        DraftEditRecord(
            kind = kind,
            sessionId = sessionId,
            targetId = targetId,
            text = bodyText,
            attachments = attachments,
            sourceHash = (obj["sourceHash"] as? String).orEmpty(),
            onPathAtSave = (obj["onPathAtSave"] as? Boolean) ?: true,
            savedAt = (obj["savedAt"] as? Number)?.toLong() ?: 0L,
            seq = (obj["seq"] as? Number)?.toLong() ?: 0L,
        ),
    )
}

internal fun draftStatus(record: DraftEditRecord?, source: DraftEditSource?, now: Long): DraftEditStatus {
    val rec = normalizeDraftEditRecord(record)
        ?: return DraftEditStatus(status = "missing", reopen = false, offer = "none", keepText = false)
    val base = when {
        source == null || !source.exists -> "orphan"
        !source.onActivePath -> "off-path"
        draftSourceHash(source.text) == rec.sourceHash -> "fresh"
        else -> "stale-source"
    }
    val ttl = if (base == "orphan" || base == "off-path") DRAFT_EDIT_ORPHAN_TTL_MS else DRAFT_EDIT_TTL_MS
    if (now - rec.savedAt > ttl) {
        return DraftEditStatus(status = "expired", reopen = false, offer = "none", keepText = false)
    }
    if (base == "fresh") return DraftEditStatus(status = "fresh", reopen = true, offer = "auto", keepText = true)
    if (base == "stale-source") {
        return DraftEditStatus(status = "stale-source", reopen = true, offer = "choose", keepText = true)
    }
    return DraftEditStatus(status = base, reopen = false, offer = "recover", keepText = true)
}

internal fun capDraftEditKeys(keys: List<String>): DraftEditKeyCap {
    val seen = HashSet<String>()
    val unique = ArrayList<String>()
    for (raw in keys) {
        val key = raw
        if (key.isEmpty() || !seen.add(key)) continue
        unique.add(key)
    }
    if (unique.size <= DRAFT_EDIT_MAX_ENTRIES) return DraftEditKeyCap(kept = unique, dropped = emptyList())
    val cut = unique.size - DRAFT_EDIT_MAX_ENTRIES
    return DraftEditKeyCap(kept = unique.subList(cut, unique.size), dropped = unique.subList(0, cut))
}

internal fun draftRetentionPlan(
    records: List<DraftRetentionRow>,
    now: Long,
    max: Int = DRAFT_EDIT_MAX_ENTRIES,
    ttlMs: Long = DRAFT_EDIT_TTL_MS,
    orphanTtlMs: Long = DRAFT_EDIT_ORPHAN_TTL_MS,
    deletedSessions: List<String> = emptyList(),
): DraftRetentionPlan {
    val deleted = deletedSessions.toSet()
    val keptRows = ArrayList<DraftRetentionRow>()
    val dropped = ArrayList<String>()
    for (row in records) {
        if (row.key.isEmpty()) continue
        val ttl = if (row.state == "orphan" || row.state == "off-path") orphanTtlMs else ttlMs
        if (row.sessionKey in deleted) {
            dropped.add(row.key)
            continue
        }
        if (now - row.savedAt > ttl) {
            dropped.add(row.key)
            continue
        }
        keptRows.add(row)
    }
    var kept: List<DraftRetentionRow> = keptRows
    if (keptRows.size > max) {
        val doomed = keptRows.withIndex()
            .sortedWith(compareBy({ it.value.savedAt }, { it.index }))
            .take(keptRows.size - max)
            .map { it.value.key }
            .toSet()
        for (row in keptRows) if (row.key in doomed) dropped.add(row.key)
        kept = keptRows.filter { it.key !in doomed }
    }
    return DraftRetentionPlan(kept = kept.map { it.key }, dropped = dropped)
}

/** draftEdits table -> persisted text: JSON payload values, cap 20 independent of composer 40. */
internal fun encodeDraftEdits(map: Map<String, String>): String {
    if (map.isEmpty()) return ""
    val kept = LinkedHashMap<String, String>()
    for ((k, v) in map) if (v.isNotBlank()) kept[k] = v
    val capped = LinkedHashMap<String, String>()
    val values = kept.entries.toList()
    val from = maxOf(0, values.size - DRAFT_EDIT_MAX_ENTRIES)
    for (i in from until values.size) capped[values[i].key] = values[i].value
    return encodeDrafts(capped)
}

internal fun decodeDraftEdits(raw: String): Map<String, String> = decodeDrafts(raw)

/** Minimal JSON parser for the payload above (no org.json; JVM tests run without Android runtime). */
private class DraftEditJsonParser(private val s: String) {
    private var i = 0

    private fun ws() {
        while (i < s.length && s[i].isWhitespace()) i++
    }

    private fun fail(): Nothing = throw IllegalArgumentException("bad draft edit json at $i")

    fun parseRoot(): Any? = value().also { ws(); if (i != s.length) fail() }

    private fun value(): Any? {
        ws()
        if (i >= s.length) fail()
        return when (val c = s[i]) {
            '{' -> obj()
            '[' -> arr()
            '"' -> str()
            't' -> lit("true", true)
            'f' -> lit("false", false)
            'n' -> lit("null", null)
            else -> {
                if (c != '-' && !c.isDigit()) fail()
                num()
            }
        }
    }

    private fun lit(word: String, v: Any?): Any? {
        if (!s.startsWith(word, i)) fail()
        i += word.length
        return v
    }

    private fun obj(): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        i++
        ws()
        if (i < s.length && s[i] == '}') { i++; return out }
        while (true) {
            ws()
            val key = str()
            ws()
            if (i >= s.length || s[i] != ':') fail()
            i++
            out[key] = value()
            ws()
            if (i >= s.length) fail()
            when (s[i]) {
                ',' -> i++
                '}' -> { i++; return out }
                else -> fail()
            }
        }
    }

    private fun arr(): List<Any?> {
        val out = ArrayList<Any?>()
        i++
        ws()
        if (i < s.length && s[i] == ']') { i++; return out }
        while (true) {
            out.add(value())
            ws()
            if (i >= s.length) fail()
            when (s[i]) {
                ',' -> i++
                ']' -> { i++; return out }
                else -> fail()
            }
        }
    }

    private fun str(): String {
        if (i >= s.length || s[i] != '"') fail()
        i++
        val sb = StringBuilder()
        while (i < s.length) {
            val c = s[i++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (i >= s.length) fail()
                    when (val e = s[i++]) {
                        '"', '\\', '/' -> sb.append(e)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (i + 4 > s.length) fail()
                            val code = s.substring(i, i + 4).toIntOrNull(16) ?: fail()
                            sb.append(code.toChar())
                            i += 4
                        }
                        else -> fail()
                    }
                }
                else -> sb.append(c)
            }
        }
        fail()
    }

    private fun num(): Number {
        val start = i
        if (s[i] == '-') i++
        var fractional = false
        while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) {
            if (s[i] == '.' || s[i] == 'e' || s[i] == 'E') fractional = true
            i++
        }
        val raw = s.substring(start, i)
        if (fractional) return raw.toDoubleOrNull() ?: fail()
        return raw.toLongOrNull() ?: fail()
    }
}
