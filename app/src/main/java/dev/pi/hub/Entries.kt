package dev.pi.hub

/**
 * dispatch-r8 lane A2：`GET /v1/sessions/:id/entries?since=&limit=` 的**纯逻辑**
 * （无 Android / 无 org.json，单测 `EntriesTest`）。
 *
 * 这条路由是「压缩前历史 + 被放弃分支」的唯一真源：`/history` 只给**当前分支**的可见消息，
 * 被压缩掉的、被 `merge`/放弃掉的条目只有 `get_entries` 看得到
 * （pi `docs/rpc-commands.md#get_entries`：append-only 树、entry id 是**跨重启持久**的游标）。
 *
 * 契约口径（`pi-hub/docs/PROTOCOL.md:164`）：
 *   - `since` 传上次的 `nextSince`；
 *   - 游标在会话里对不上 ⇒ `409 {code:"stale_cursor"}`，归零（`since=null`）**重拉一次**，
 *     再失效就放弃并提示（[staleCursorPlan]，不循环、不轮询）；
 *   - 非 live 会话诚实回空集 `{entries:[],leafId:null,nextSince:since}`（服务端**不 spawn**）。
 *
 * 这里不发起任何请求：网络在 `HubApi.entries`，状态在 `AppViewModel.openSessionEntries`。
 */

/** 一条原始条目。[raw] 是服务端 JSON 原文；[preview] 是只读列表显示的单行摘要（字段投影，不伪造内容）。 */
data class SessionEntry(
    val id: String,
    val type: String,
    val preview: String,
    val raw: String,
)

/** 一页 `entries` 响应（`{entries,leafId,nextSince}` 的解析结果）。 */
data class SessionEntriesPage(
    val entries: List<SessionEntry>,
    val leafId: String? = null,
    val nextSince: String? = null,
)

/**
 * 「压缩前历史」只读视图的状态（`UiState.sessionEntries`）：打开时拉一次，之后只在用户点
 * 「加载后续条目」时用 `nextSince` 续一页。**没有**轮询/定时器，也不碰主聊天窗口与刻度。
 */
data class SessionEntriesView(
    val sessionId: String,
    val entries: List<SessionEntry> = emptyList(),
    val leafId: String? = null,
    val nextSince: String? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    /** 失败文案（游标失效归零重拉一次仍失败 / 会话已不存在 / 网络错）；null = 正常。 */
    val error: String? = null,
)

/**
 * `limit` 缺省值 = **不传 limit**（服务端 `limit>0` 才取尾部 N 条，否则全量）。
 *
 * 首屏必须全量：压缩前历史在最前面，取尾部 N 条正好把它切掉 —— 那就失去这条路由的意义了。
 * 续页靠 `since`（entry id 游标）限定增量，本来就不会是全量。
 */
internal const val ENTRIES_LIMIT_NONE = 0

/** 归零重拉的次数上限：**一次**（再多就是循环重拉，PLAN dispatch-r8 §2 A2 明确禁止）。 */
internal const val STALE_CURSOR_MAX_RELOADS = 1

/** 游标失效（`409 stale_cursor`）时的两种决定。 */
internal enum class StaleCursorAction {
    /** 还没归零重拉过 ⇒ 用 `since=null` 重拉**一次**。 */
    ReloadFromScratch,

    /** 已经重拉过一次还失效（或者根本不是游标问题）⇒ 放弃，把错误交给调用方提示。 */
    GiveUp,
}

/**
 * 游标计划：`stale && attempts < ` [STALE_CURSOR_MAX_RELOADS] ⇒ 重拉一次；其余一律放弃。
 *
 * [attempts] = **已经**归零重拉的次数（0 = 还没重拉过）。
 */
internal fun staleCursorPlan(attempts: Int, stale: Boolean): StaleCursorAction =
    if (stale && attempts < STALE_CURSOR_MAX_RELOADS) StaleCursorAction.ReloadFromScratch
    else StaleCursorAction.GiveUp

/** `409 {error:{code:"stale_cursor"}}` 的判据（其它 409，例如 `session_locked`，不是游标问题）。 */
internal fun isStaleCursor(err: Throwable): Boolean =
    (err as? HubHttpException)?.let { it.code == 409 && it.errorCode == "stale_cursor" } == true

/**
 * 带着「游标失效归零重拉一次」的口径取一页：`fetch(since)` 抛 [isStaleCursor] 的错误就改传
 * `since=null` 再取一次；再失败（或本来就不是游标问题）原样抛出。
 *
 * 循环体最多跑两轮（[staleCursorPlan] 第二次必给 [StaleCursorAction.GiveUp]）：不会无限重拉。
 */
internal fun <T> withStaleCursorRetry(since: String?, fetch: (String?) -> T): T {
    var attempts = 0
    var cursor = since
    while (true) {
        try {
            return fetch(cursor)
        } catch (err: Throwable) {
            if (staleCursorPlan(attempts, isStaleCursor(err)) == StaleCursorAction.GiveUp) throw err
            attempts++
            cursor = null
        }
    }
}

/**
 * 按 `since` 追加一页，**同 entryId 覆盖**（幂等：同一页合并两次结果不变），`nextSince` 跟着推进。
 *
 * 三条口径：
 *   - 已在列表里的 entry id 就地覆盖（不重复追加、不改变它原来的位置）——游标失效归零重拉会
 *     把整段重发一遍，重复 id 在 LazyColumn 里就是「Key was already used」硬崩；
 *   - 空页（非 live 会话的诚实空集 / 续页没增量）一条都不丢，游标只在前一页给了非空
 *     `nextSince` 时推进（服务端非 live 时原样回传入的 `since`，不该被当成新游标）；
 *   - `leafId` 同理：新页没给（老服务端/空集）就留上一次的。
 */
internal fun mergeEntries(prev: SessionEntriesPage, page: SessionEntriesPage): SessionEntriesPage {
    if (page.entries.isEmpty()) {
        return prev.copy(
            leafId = page.leafId ?: prev.leafId,
            nextSince = page.nextSince ?: prev.nextSince,
        )
    }
    val out = ArrayList<SessionEntry>(prev.entries.size + page.entries.size)
    val at = HashMap<String, Int>(out.size)
    fun add(entry: SessionEntry) {
        val i = at[entry.id]
        if (i == null) {
            at[entry.id] = out.size
            out += entry
        } else {
            out[i] = entry
        }
    }
    prev.entries.forEach(::add)
    page.entries.forEach(::add)
    return SessionEntriesPage(
        entries = out,
        leafId = page.leafId ?: prev.leafId,
        nextSince = page.nextSince ?: prev.nextSince,
    )
}

/**
 * 只读列表的类型标签（服务端条目的 `type`，取值见 pi `docs/rpc-commands.md#get_entries` 与
 * `compaction.md`）：认识的就给中文，不认识的原样显示（不猜）。
 *
 * 用表不用 `when (…type)`：`scripts/check-protocol.mjs` 的「安卓消费事件」提取器把任何
 * `when (<x>.type)` 的一层分支当作 **SSE 事件** 词表（`extractAndroidEvents`），而这些是 pi 的
 * **条目类型**（不是 hub 事件）——写 `when` 会被误计成 7 个未声明事件。
 */
private val ENTRY_TYPE_LABEL_KEYS = mapOf(
    "message" to "entry.kind.message",
    "compaction" to "entry.kind.compaction",
    "branch_summary" to "entry.kind.branch_summary",
    "model_change" to "entry.kind.model_change",
    "thinking_level_change" to "entry.kind.thinking_level_change",
    "session_info" to "entry.kind.session_info",
    "label" to "entry.kind.label",
    "entry" to "entry.kind.entry",
    "" to "entry.kind.entry",
)

internal fun entryTypeLabel(type: String): String =
    ENTRY_TYPE_LABEL_KEYS[type]?.let { Strings.t(it) } ?: type
