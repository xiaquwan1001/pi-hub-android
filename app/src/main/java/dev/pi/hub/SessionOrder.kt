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
 * - **当前会话**在其工作区内置顶；**streaming 会话**豁免迟滞，紧随其后上浮。
 *   两者都只影响本组的相对顺序（其它组的内部顺序不动）。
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
    currentId: String? = null,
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

    // 起点 = 上一次顺序 + C5 式插入（只插不挪），组内再置顶当前/streaming 并做有界冒泡。
    val baseline = insertNewSessions(prev, sessions).ids
    val groups = LinkedHashMap<String, MutableList<String>>()
    baseline.forEach { id ->
        val entry = byId[id] ?: return@forEach
        groups.getOrPut(entry.group) { ArrayList() } += id
    }
    val result = ArrayList<String>(sessions.size)
    var unclassified: List<String> = emptyList()
    groups.forEach { (group, ids) ->
        val ordered = pinAndBubble(ids, rankOf, currentId, streamingIds, moveUpMs)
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
 * 工作区组顺序（PLAN §1.5）：组 rank = 组内会话 rank 的最大值，所以**同一套提交状态与迟滞**即可
 * 让「两个工作区交替活跃」在领先不足 90 s 时不换位。
 *
 * 未分类组（[UNCLASSIFIED_WORKSPACE]）固定最后；[prevGroupOrder] 里已消失的组丢掉，
 * 新组按 rank 降序、同 rank 按 key 字典序追加。
 *
 * [nowMs] 是调用方同一渲染帧的时钟（PLAN §2 的契约签名；组顺序本身只看冻结 rank，不读墙钟）。
 */
@Suppress("UNUSED_PARAMETER")
fun orderWorkspaceGroups(
    prevGroupOrder: List<String>,
    groupRanks: Map<String, Long>,
    nowMs: Long,
    moveUpMs: Long = ORDER_MOVE_UP_MS,
): List<String> {
    val current = prevGroupOrder.filter { it in groupRanks }.distinct()
    val newcomers = groupRanks.keys.filter { it !in current }
        .sortedWith(compareByDescending<String> { groupRanks.getValue(it) }.thenBy { it })
    val rest = (current + newcomers)
        .filter { it != UNCLASSIFIED_WORKSPACE }
        .toMutableList()
    var pass = 0
    while (pass < ORDER_BUBBLE_PASSES) {
        var swapped = false
        for (i in 0 until rest.size - 1) {
            val a = rest[i]
            val b = rest[i + 1]
            if (groupRanks.getValue(b) >= groupRanks.getValue(a) + moveUpMs) {
                rest[i] = b
                rest[i + 1] = a
                swapped = true
            }
        }
        if (!swapped) break
        pass++
    }
    if (UNCLASSIFIED_WORKSPACE in groupRanks) rest += UNCLASSIFIED_WORKSPACE
    return rest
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

/**
 * 搜索相关度档位（PLAN §1.7，纯函数）：0 = 标题命中（`title` 已含 name 回退链），1 = 正文/preview 命中，
 * 2 = 路径或会话名命中，null = 不匹配。搜索态只用它排一组临时顺序，**不写回** [SessionOrderState]。
 */
fun searchRelevance(
    title: String,
    preview: String?,
    cwd: String?,
    name: String?,
    query: String,
): Int? {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return 0
    if (title.lowercase().contains(q)) return 0
    if ((preview ?: "").lowercase().contains(q)) return 1
    if ((cwd ?: "").lowercase().contains(q) || (name ?: "").lowercase().contains(q)) return 2
    return null
}

/**
 * 组内：当前会话置顶、streaming 会话紧随其后（豁免迟滞），其余做有界冒泡。
 * [ids] 必须已是本组的稳定顺序（`prev` 的过滤结果 + 新会话插入）。
 */
private fun pinAndBubble(
    ids: List<String>,
    rankOf: (String) -> Long,
    currentId: String?,
    streamingIds: Set<String>,
    moveUpMs: Long,
): List<String> {
    val pinned = ArrayList<String>(ids.size)
    if (currentId != null && currentId in ids) pinned += currentId
    ids.filter { it in streamingIds && it != currentId }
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
