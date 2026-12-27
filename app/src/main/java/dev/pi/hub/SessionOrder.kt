package dev.pi.hub

/**
 * 会话列表的**提交式稳定排序**（PLAN session-order-r1 §1，纯 Kotlin：不引用 Android / Compose，
 * 离线单测 `SessionOrderTest`）。
 *
 * 为什么不是实时 `updatedAt` 排序：两个工作区交替活跃时（手机问 A、桌面在 B 干活），
 * 两边时间戳每 20 s 刷新一次就互相超过 ⇒ 组与组、组内会话每次刷新都换位，用户正在读的行会跳走。
 * 这里把「什么时候重排」收窄成一次**提交**（抽屉打开 / 回前台 / 自己发消息 / 本轮结束），
 * 两次提交之间展示顺序只查 [SessionOrderState.ids]，与时间戳无关。
 */

/** 迟滞阈值：后来者要比前一名新 90 s **以上**才允许换位（PLAN §1.4；一次正常问答通常 <90 s）。 */
const val ORDER_MOVE_UP_MS = 90_000L

/** 「未分类」组的 key（空 canonical cwd）：组顺序里固定最后（PLAN §1.5）。 */
const val UNCLASSIFIED_WORKSPACE = ""

/** 有界冒泡的轮数上限（PLAN §1.4：最多 2 轮，复杂度 O(k·n)）。 */
private const val ORDER_BUBBLE_PASSES = 2

/**
 * 一次「提交」后的稳定顺序 + 当时冻结的排序基准（PLAN §1.1）。
 *
 * [ids] 新 → 旧；[ranks] 只保存提交时刻的 rankMs（= 服务端 `updatedAt` 毫秒），两次提交之间不随
 * `updatedAt` 变；[committedAt] 是这次提交的墙钟时刻（诊断用，不参与排序）。
 */
data class SessionOrderState(
    val ids: List<String> = emptyList(),
    val ranks: Map<String, Long> = emptyMap(),
    val committedAt: Long = 0L,
)

/**
 * 排序所需的最小会话视图：只带 id / 提交时刻的 rankMs / 已归一化的工作区 key，
 * 不引用 `SessionItem`，单测因此不碰 Android 类型。
 */
data class OrderSession(
    val id: String,
    /** 提交时刻的 rankMs（服务端 `updatedAt` 毫秒；解析失败 0）。 */
    val rankMs: Long,
    /** `canonicalWorkspacePath` 的结果；空串 = 未分类。 */
    val group: String = "",
)

/**
 * 提交一次新顺序（PLAN §1.2 C1/C2/C3/C4，§1.3 排序键，§1.4 迟滞）。
 *
 * - 起点是 [prev].ids（已是稳定顺序），新会话按 rank 插入；消失的 id 直接移除。
 * - **组内只看活跃时间**（ui-r16 R4）：没有「当前会话置顶」——用户只是点开看了一眼不该把会话提到
 *   最前，更不该压过正在干活的会话。**streaming 会话**是唯一例外：豁免迟滞、上浮到本组最前。
 * - 其余会话按 [prev] 的相对顺序做**有界冒泡**（≤2 轮），仅当
 *   `rank[B] >= rank[A] + moveUpMs` 才交换 A/B —— 小幅领先不换位。
 * - 平手按 [prev] 的位置（冒泡不主动搬动同 rank 的相邻对），再按插入规则里的 id 字典序。
 *
 * [pendingRanks] 是抽屉打开期间攒下的活动时间（见 ViewModel）：与 `session.rankMs` 取大者，
 * 提交后由调用方清空。
 */
fun commitSessionOrder(
    prev: SessionOrderState,
    sessions: List<OrderSession>,
    pendingRanks: Map<String, Long> = emptyMap(),
    streamingIds: Set<String> = emptySet(),
    nowMs: Long,
    moveUpMs: Long = ORDER_MOVE_UP_MS,
): SessionOrderState {
    if (sessions.isEmpty()) return SessionOrderState(emptyList(), emptyMap(), nowMs)
    val byId = LinkedHashMap<String, OrderSession>(sessions.size)
    sessions.forEach { byId[it.id] = it }
    val rankOf: (String) -> Long = { id ->
        val entry = byId[id]
        if (entry == null) 0L
        else maxOf(entry.rankMs, pendingRanks[id] ?: Long.MIN_VALUE)
    }

    // 起点 = 上一次顺序 + C5 式插入（只插不挪），组内只做 streaming 上浮 + 有界冒泡。
    val baseline = insertNewSessions(prev, sessions).ids
    val groups = LinkedHashMap<String, MutableList<String>>()
    baseline.forEach { id ->
        val entry = byId[id] ?: return@forEach
        groups.getOrPut(entry.group) { ArrayList() } += id
    }
    val result = ArrayList<String>(sessions.size)
    var unclassified: List<String> = emptyList()
    groups.forEach { (group, ids) ->
        val ordered = pinAndBubble(ids, rankOf, streamingIds, moveUpMs)
        if (group == UNCLASSIFIED_WORKSPACE) unclassified = ordered else result += ordered
    }
    result += unclassified

    val ranks = LinkedHashMap<String, Long>(sessions.size)
    sessions.forEach { ranks[it.id] = rankOf(it.id) }
    return SessionOrderState(ids = result, ranks = ranks, committedAt = nowMs)
}

/**
 * C5（会话集合变化）：只做插入/删除，其余会话的**相对顺序完全不变**（PLAN §1.2 C5 / §4.7）。
 *
 * - 消失的 id 移除（连带 ranks）；
 * - 已存在的会话保留旧顺序与旧冻结 rank（两次提交之间 rank 不随时间变）；
 * - 新会话按 rank 降序插到同组里「第一条 rank 比自己小」的条目之前（组内没有会话时接在组尾）。
 *
 * [ranksNew] 只给新会话用（缺省退回 `session.rankMs`）。
 */
fun insertNewSessions(
    state: SessionOrderState,
    sessions: List<OrderSession>,
    ranksNew: Map<String, Long> = emptyMap(),
): SessionOrderState {
    val byId = LinkedHashMap<String, OrderSession>(sessions.size)
    sessions.forEach { byId[it.id] = it }
    if (byId.isEmpty()) return SessionOrderState(emptyList(), emptyMap(), state.committedAt)

    val kept = state.ids.filter { byId.containsKey(it) }
    val keptSet = kept.toHashSet()
    val ranks = HashMap<String, Long>(byId.size)
    byId.forEach { (id, entry) ->
        ranks[id] = if (id in keptSet) (state.ranks[id] ?: entry.rankMs)
        else maxOf(entry.rankMs, ranksNew[id] ?: Long.MIN_VALUE)
    }

    val result = kept.toMutableList()
    sessions.filter { it.id !in keptSet }
        .sortedWith(compareByDescending<OrderSession> { ranks.getValue(it.id) }.thenBy { it.id })
        .forEach { entry ->
            val rank = ranks.getValue(entry.id)
            var insertAt = -1
            var lastSameGroup = -1
            for (i in result.indices) {
                val other = byId[result[i]] ?: continue
                if (other.group != entry.group) continue
                lastSameGroup = i
                if (ranks.getValue(other.id) < rank) {
                    insertAt = i
                    break
                }
            }
            if (insertAt < 0) insertAt = if (lastSameGroup >= 0) lastSameGroup + 1 else result.size
            result.add(insertAt, entry.id)
        }
    return SessionOrderState(ids = result, ranks = ranks, committedAt = state.committedAt)
}

/**
 * 用户交互顺序（ui-r16 R4，纯函数）：`activeCwd` 在最前，其后 `recentCwds` 依序。
 *
 * 三条归一规则与抽屉分组同一把尺子（[canonicalWorkspacePath]，`~/w` 与 `/home/me/w` 算一个组）：
 * 空/空白跳过、重复只留第一次出现的位置。真源是用户在客户端的手工点击（开关会话 / 切工作区时
 * ViewModel 写 `activeCwd` + `recentCwds`），**不是**服务端时间戳。
 */
fun workspaceInteractionOrder(
    activeCwd: String?,
    recentCwds: List<String>,
    home: String?,
): List<String> {
    val out = ArrayList<String>(recentCwds.size + 1)
    (listOfNotNull(activeCwd) + recentCwds).forEach { raw ->
        val key = canonicalWorkspacePath(raw, home)
        if (key.isNotEmpty() && key !in out) out += key
    }
    return out
}

/**
 * 工作区（组间）顺序 = **用户交互顺序**（ui-r16 R4，用户原话：「只有工作区的排列顺序是按照用户点击交互
 * 来决定」）。组与组之间不再看 rank / 迟滞 —— 两个工作区交替活跃时组序也不会自己换位。
 *
 * - ① [interactionOrder] 里出现、且此刻存在的组按该顺序排在最前（`activeCwd` 最前）——固定工作区由调用方
 *   （`pinnedFirst`）另按 pins 顺序提到最前，这里不重复处理；
 * - ② 交互顺序里没有的组按 [prevGroupOrder] 的相对顺序追加（服务端时间戳/新会话都不会让组跳到前面）；
 * - ③ 两边都没有的新组按 key 字典序接在尾部（确定性；新工作区绝不插队）；
 * - ④ 未分类组（[UNCLASSIFIED_WORKSPACE]）固定最后。
 *
 * [groups] 是此刻真实存在的组（`groupRanks.keys`）；返回的列表只含这些组。
 */
fun orderWorkspaceGroups(
    prevGroupOrder: List<String>,
    interactionOrder: List<String>,
    groups: Collection<String>,
): List<String> {
    val present = groups.toSet()
    val out = ArrayList<String>(present.size)
    (interactionOrder + prevGroupOrder).forEach { path ->
        if (path == UNCLASSIFIED_WORKSPACE || path !in present || path in out) return@forEach
        out += path
    }
    present.filter { it != UNCLASSIFIED_WORKSPACE && it !in out }.sorted().forEach { out += it }
    if (UNCLASSIFIED_WORKSPACE in present) out += UNCLASSIFIED_WORKSPACE
    return out
}

/**
 * 组 rank（PLAN §1.5）：组内会话冻结 rank 的最大值；组里没有会话时用 [fallbackMs]
 * （服务端 `serverWorkspace.lastUsedMs`），两者都没有记 0。
 */
fun groupRank(ranks: Map<String, Long>, members: Iterable<String>, fallbackMs: Long = 0L): Long {
    var best: Long? = null
    members.forEach { id ->
        val r = ranks[id] ?: return@forEach
        if (best == null || r > best!!) best = r
    }
    return best ?: fallbackMs
}

private val ATTACHMENT_PATH_PREFIX: String get() = Strings.t("protocol.attachmentPrefix")
private const val ATTACHMENT_THUMB_PREFIX = "📎"

/**
 * 搜索用的摘要文本：剥掉尾部 hub 附件尾注行（`[附件] <path>` / `📎 <name>` 及其前空行）。
 * 与三端同口径（web `drawer-search.js#searchablePreview` / server `attachments.mjs#stripAttachmentTail`）：
 * 尾注路径落在 `UPLOAD_DIR`（如 `~/.cache/pi-hub/uploads/...`），是 hub 元数据不是用户聊过的内容；
 * 不剥的话搜 `pi-hub` 会把毫不相干的会话（只是带了附件）全匹配出来。展示用 `preview` 不动。
 */
internal fun searchablePreview(preview: String?): String {
    if (preview.isNullOrEmpty()) return ""
    val lines = preview.split("\n")
    var end = lines.size
    var stripped = false
    while (end > 0) {
        val line = lines[end - 1].trim()
        val isAttachment = line == ATTACHMENT_PATH_PREFIX ||
            line.startsWith("$ATTACHMENT_PATH_PREFIX ") ||
            line == ATTACHMENT_THUMB_PREFIX ||
            line.startsWith("$ATTACHMENT_THUMB_PREFIX ")
        if (isAttachment) {
            end -= 1
            stripped = true
            continue
        }
        if (stripped && line.isEmpty()) {
            end -= 1
            continue
        }
        break
    }
    return lines.subList(0, end).joinToString("\n")
}

/**
 * 抽屉搜索的命中判据（**唯一**一份，对齐 web `drawer-search.js#searchRowMatches`）：
 * 会话名（`name`）+ 工作区名称（`cwd` 末段）两个字段的大小写不敏感子串匹配；
 * **不搜正文/preview**（正文搜索走高级搜索面板），也不搜 cwd 全路径；
 * 搜索词首尾空白忽略，空搜索词不算命中；`cwdExists=false`（已移动/已删除的旧工作区会话）不算命中
 * （旧服务端缺字段 = true，不滤旧行为）。列表过滤与补拉页的「新增命中」计数都走它。
 */
fun searchRowMatches(name: String?, preview: String?, cwd: String?, query: String): Boolean {
    @Suppress("UNUSED_VARIABLE")
    val body = preview
    val needle = query.trim().lowercase()
    if (needle.isEmpty()) return false
    return listOfNotNull(name, workspaceNameOf(cwd)).any { it.lowercase().contains(needle) }
}

/** 工作区名称（cwd 末段，与 web `drawer-search.js#workspaceNameOf` 同口径；根目录返回 `/`）。 */
internal fun workspaceNameOf(cwd: String?): String {
    val raw = cwd.orEmpty().trim()
    if (raw.isEmpty()) return ""
    if (raw == "/") return "/"
    val trimmed = raw.trimEnd('/', '\\')
    if (trimmed.isEmpty()) return "/"
    return trimmed.split('/', '\\').lastOrNull().orEmpty()
}

/**
 * 同 [searchRowMatches] + 工作区存在性门：`cwdExists=false`（已移动/已删除的旧工作区会话）不算命中。
 * 旧服务端缺字段 ⇒ 调用方传默认 `true`，不滤旧行为。
 */
fun searchRowMatches(name: String?, preview: String?, cwd: String?, query: String, cwdExists: Boolean): Boolean =
    cwdExists && searchRowMatches(name, preview, cwd, query)

/**
 * 搜索相关度档位（纯函数，对齐 web 简单搜索口径）：0 = 标题命中（`title` 已含 name 回退链），
 * 2 = 工作区名称命中，null = 不匹配。命中闸门 = [searchRowMatches]（同一份 name+workspaceName 判据），
 * 搜索态只用它排一组临时顺序，**不写回** [SessionOrderState]。
 */
fun searchRelevance(
    title: String,
    preview: String?,
    cwd: String?,
    name: String?,
    query: String,
): Int? {
    if (!searchRowMatches(name, preview, cwd, query)) return null
    val q = query.trim().lowercase()
    if (title.lowercase().contains(q)) return 0
    return 2
}

/**
 * 组内：streaming 会话置顶（豁免迟滞），其余做有界冒泡。
 *
 * ui-r16 R4：**没有 currentId 分支** —— 打开会话只写 `activeCwd`（影响组间顺序），不影响组内顺序。
 * [ids] 必须已是本组的稳定顺序（`prev` 的过滤结果 + 新会话插入）。
 */
private fun pinAndBubble(
    ids: List<String>,
    rankOf: (String) -> Long,
    streamingIds: Set<String>,
    moveUpMs: Long,
): List<String> {
    val pinned = ArrayList<String>(ids.size)
    ids.filter { it in streamingIds }
        .sortedWith(compareByDescending<String> { rankOf(it) }.thenBy { it })
        .forEach { pinned += it }
    val rest = ids.filter { it !in pinned }.toMutableList()
    var pass = 0
    while (pass < ORDER_BUBBLE_PASSES) {
        var swapped = false
        for (i in 0 until rest.size - 1) {
            val a = rest[i]
            val b = rest[i + 1]
            if (rankOf(b) >= rankOf(a) + moveUpMs) {
                rest[i] = b
                rest[i + 1] = a
                swapped = true
            }
        }
        if (!swapped) break
        pass++
    }
    pinned += rest
    return pinned
}
