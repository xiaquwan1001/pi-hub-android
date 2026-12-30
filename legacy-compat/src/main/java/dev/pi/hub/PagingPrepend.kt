package dev.pi.hub

import kotlin.math.abs

/*
 * 「更早一页」落地后的重新落位（chat-scroll-r2 B2，真机取证见
 * `docs/archive/chat-scroll-r2/DEVICE-VERIFY.md` 的 B2 小节）。
 *
 * 现象：长会话（大段工具输出）往上翻，隔一会儿内容突然「退一整轮」或「跳到很上方」。
 *
 * 真机 logcat（TAG `PiScrollR2`）坐实的是三件事，不是一个：
 * ① 分页落地时列表里其实**没有**下标位移（新页插在逆序列表尾部），真正会动的是
 *    `loadingMoreHistory` 切换那一帧尾部「加载更早」占位行换高，实测把可见内容挤 106px
 *    （有的会话里还会把顶部那一行挤到邻位）；`following == false` 时旧代码**直接放弃**纠偏，
 *    用户正在读的那段就带着这点位移留着 —— 这是 H2。
 * ② 纠偏本身认的是**展示项 key**：`DisplayItem.Process` 的 key 是 `-组内首条消息 key`，
 *    新页尾部并进当前组时组 key 就变了 ⇒ 查不到 ⇒ 退回纯下标推算，落点整轮漂 —— 这是 H1。
 * ③ 更大的那种「退一整轮」来自阅读锚点的 Restore：它把 `LazyListItemInfo.offset`（reverseLayout
 *    下是**负数**）当 `scrollToItem` 的偏移传回去，`scrollToItem(idx, -3038)` 会把那条消息
 *    往**新**的方向推 3038px（真机 B3 实测：i=0/off=6141 → 被拉回 i=0/off=0）。
 *
 * 本文件只放 ①② 的纯判据；③ 的修法在 `Ui.kt`（锚点偏移改成 `firstVisibleItemScrollOffset`
 * 同口径）与 `ChatScrollBar.kt`（手势开始那一帧同步置 `barActive`，不给 Restore 抢跑的机会）。
 */

/**
 * 分页落地后允许「纠一次」的最大偏移漂移（px）：行高变化挤一下的量级（真机实测 106px），
 * 留到 240px 仍不会把用户自己滑走的位置拽回。
 */
internal const val PREPEND_REANCHOR_MAX_DRIFT_PX = 240

/**
 * 更早一页落地后要不要按**请求帧**记下的锚点纠偏一次。
 *
 * 判据只看「当前落点是不是还停在锚点附近」，**不看 `following`**：用户正在读历史
 * （`following == false`）恰恰是最需要保持位置的时候，旧代码在那里直接 `return` 是本轮 H2 的根因。
 *
 * - 锚点在落地后的列表里找不到（[resolvedIndex] < 0）⇒ 不纠，认当前落点；
 * - 同下标且偏移差 ≤ [PREPEND_REANCHOR_MAX_DRIFT_PX] ⇒ 纠（就是那一帧的行高挤压）；
 * - 被挤到邻位（下标差 1）⇒ 纠（两行高度不同，偏移不可比，只认下标）；
 * - 用户已经自己滑走（下标差 > 1）⇒ 不拽回。
 */
internal fun shouldRepositionAfterPrepend(
    resolvedIndex: Int,
    currentIndex: Int,
    currentOffsetPx: Int,
    anchorOffsetPx: Int,
): Boolean {
    if (resolvedIndex < 0) return false
    val delta = currentIndex - resolvedIndex
    if (delta == 0) return abs(currentOffsetPx - anchorOffsetPx) <= PREPEND_REANCHOR_MAX_DRIFT_PX
    return abs(delta) == 1
}

/**
 * 分页锚点在落地后列表里的下标。
 *
 * 数字锚点是**消息 key**（`anchorKeyOf`）：走 [resolveAnchorIndex]，组成员命中即可 ——
 * 新页并进过程组、组 key 换了也照样找回同一条（H1）。
 * 非数字锚点是尾部辅助行（`"more-history"`），退回展示 key 匹配。找不到 -1（调用方退回下标推算）。
 */
internal fun resolvePrependAnchorIndex(items: List<DisplayItem>, anchorKey: Any?): Int =
    if (anchorKey is Long) {
        resolveAnchorIndex(items, anchorKey)
    } else {
        items.indexOfFirst { it.key == anchorKey }
    }

/** 尾部「加载更早」占位行的展示 key（不在 `items` 里，所以分页锚点用它当非数字回落值）。 */
internal const val MORE_HISTORY_KEY = "more-history"

/**
 * 更早一页落地后的落点（PLAN §0.2 ⑤ 的**唯一**一次改滚动）与判据，纯函数（单测 `PagingPrependTest`）。
 *
 * 锚点记的是「触发加载那一帧的 `LazyListState.firstVisibleItemIndex` + `firstVisibleItemScrollOffset`」，
 * 落地后再拿当前这两个量跟它比：还在锚点附近才纠一次，用户已经自己滑走就认他的落点。
 * 结果里的四个数同时供 `PAGE_LAND` 审计日志用（真机取证要 resolved/target/reposition）。
 */
internal data class PrependLanding(
    /** 锚点消息 key 在落地后列表里的下标（-1 = 找不到，退回按条数推下标）。 */
    val resolved: Int,
    /** 目标行（按消息 key 找回，或按插入条数推算）。 */
    val target: Int,
    /** 是否纠一次。 */
    val reposition: Boolean,
    /** 纠偏用的 `scrollToItem` 偏移（与 `firstVisibleItemScrollOffset` 同口径，恒 ≥ 0）。 */
    val offsetPx: Int,
)

internal fun planPrependLanding(
    items: List<DisplayItem>,
    anchor: PagingAnchor,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
): PrependLanding {
    val resolved = resolvePrependAnchorIndex(items, anchor.anchorKey)
    val target = if (resolved >= 0) resolved else anchorAfterPrepend(anchor.index, items.size - anchor.size)
    val reposition = target in items.indices && shouldRepositionAfterPrepend(
        resolvedIndex = resolved,
        currentIndex = firstVisibleItemIndex,
        currentOffsetPx = firstVisibleItemScrollOffset,
        anchorOffsetPx = anchor.offsetPx,
    )
    return PrependLanding(resolved, target, reposition, anchor.offsetPx.coerceAtLeast(0))
}

/**
 * `history?around=<entryId>` 的一页并进已加载列表的**纯计划**（r5 §0.1 的「跳转必须能触发懒加载」，
 * 单测 `PagingPrependTest`）。
 *
 * 口径与 `AppViewModel.applyOlderPage` 一致：
 * - **已有条目的 key 一个不变**（LazyColumn 不重建它们，展开态/滚动位置都不跳）；
 * - 新条目按 `entryId` 去重、按**页内顺序**插到对应位置，key 由 [nextKey] 现场分配（保证唯一即可，
 *   列表顺序由返回的列表本身决定，不看 key 大小）；
 * - 页面与已加载区**没有交集**（`placeOlder = true`，跳到很久以前的刻度）：整段前置；
 *   `placeOlder = false`（跳到比已加载区更新的位置）则整段后置。
 *
 * [AroundPlan.added] = 0 表示整页都是重复内容（列表不用动）；[AroundPlan.gap] 表示这一页与已加载区
 * 中间还缺着没加载的消息（调用方应提示，别假装连续）。
 */
internal data class AroundPlan(
    val messages: List<ChatMessage>,
    val added: Int,
    /** 补上了比已加载区**更旧**的内容（调用方据此更新 `historyTruncated`）。 */
    val extendsOlder: Boolean,
    /** 与已加载区不相邻（中间缺着没加载的消息）。 */
    val gap: Boolean,
)

internal fun planAroundMerge(
    existing: List<ChatMessage>,
    page: List<ChatMessage>,
    placeOlder: Boolean,
    nextKey: () -> Long,
): AroundPlan {
    if (page.isEmpty()) return AroundPlan(existing, 0, false, false)
    if (existing.isEmpty()) {
        val fresh = page.map { it.copy(key = nextKey()) }
        return AroundPlan(fresh, fresh.size, extendsOlder = placeOlder, gap = false)
    }
    val existingIndexByEntry = HashMap<String, Int>()
    existing.forEachIndexed { index, msg -> msg.entryId?.let { existingIndexByEntry[it] = index } }
    val anchorCount = page.count { it.entryId?.let { id -> id in existingIndexByEntry } == true }
    if (anchorCount == 0) {
        // 完全不相交：按 placeOlder 整段放前面 / 后面，并如实标出「与已加载区中间缺着」。
        val fresh = page.map { it.copy(key = nextKey()) }
        val merged = if (placeOlder) fresh + existing else existing + fresh
        return AroundPlan(merged, fresh.size, extendsOlder = placeOlder, gap = true)
    }
    val out = ArrayList<ChatMessage>(existing.size + page.size)
    var cursor = 0
    var added = 0
    var buffered = ArrayList<ChatMessage>()
    page.forEach { msg ->
        val target = msg.entryId?.let { existingIndexByEntry[it] }
        if (target != null && target >= cursor) {
            // 锚点之前的条目（已加载区里没被页覆盖的那几条）先原样抄过来
            for (j in cursor until target) out += existing[j]
            buffered.forEach { out += it }
            buffered = ArrayList()
            out += existing[target]
            cursor = target + 1
        } else if (target == null) {
            // 页里的新条目：按页内顺序缓冲，等下一个锚点到达时插到它**前面**
            buffered += msg.copy(key = nextKey())
            added++
        }
        // target != null 且已抄过（页序回退）：跳过，绝不重复插入
    }
    for (j in cursor until existing.size) out += existing[j]
    buffered.forEach { out += it }
    // 合并后最旧的那条换成了页里的新条目 ⇒ 这次补上了「更旧」的内容。
    val extendsOlder = out.isNotEmpty() && existing.isNotEmpty() && out.first() !== existing.first()
    return AroundPlan(out, added, extendsOlder, gap = false)
}

/**
 * [AppViewModel.sessionRaw] 对应的原始历史合并：只保证**不重复 + 大方向顺序**
 * （精确相对位置由 [planAroundMerge] 在 `messages` 那一侧决定）。[placeOlder] = 整段比已加载区更旧。
 */
internal fun mergeRawAround(
    existing: List<String>,
    page: List<String>,
    placeOlder: Boolean,
    idOf: (String) -> String? = ::rawEntryId,
): List<String> {
    if (page.isEmpty()) return existing
    val known = existing.mapNotNull(idOf).toHashSet()
    val fresh = page.filter { raw -> idOf(raw)?.let { it !in known } ?: true }
    if (fresh.isEmpty()) return existing
    return if (placeOlder) fresh + existing else existing + fresh
}

/**
 * 「加载更早一页」并进已加载列表的**纯计划**（P3；单测 `PagingPrependTest`）。
 *
 * 以前 `applyOlderPage` 是 `older + messages` 直接拼，**一个 entryId 都不比对** —— 服务端 `before`
 * 游标虽然是排他的，但「两条 history 请求同时在飞」（点「↑ 最早」的全量先落地、在飞的更早一页
 * 随后落地）时，同一段旧历史会被再插一遍。这里与 [planAroundMerge] 同一口径：
 * - 已在已加载区出现过的 entryId 一条都不插（包括页内自己重复的），只插没见过的；
 * - 新条目按**页内顺序**插到最前面，key 由 [planOlderKeys] 接着 [floor] 往下发（仍在正数命名空间）；
 * - **已有条目的 key 一个不变**（LazyColumn 不重建它们，展开态/滚动位置都不跳）；
 * - 没有 entryId 的老会话条目无法判身份 ⇒ 当新条目保留（宁多一条也不丢历史）。
 *
 * [OlderPagePlan.floor] = 下次再加载更早一页的起点；[OlderPagePlan.added] = 0 表示整页都是重复内容。
 */
internal data class OlderPagePlan(
    val messages: List<ChatMessage>,
    val added: Int,
    val floor: Long,
)

internal fun planOlderPage(
    existing: List<ChatMessage>,
    page: List<ChatMessage>,
    floor: Long = OLDER_KEY_BASE,
): OlderPagePlan {
    if (page.isEmpty()) return OlderPagePlan(existing, 0, floor)
    val seen = existing.mapNotNull { it.entryId }.toHashSet()
    val fresh = page.filter { msg -> msg.entryId?.let { seen.add(it) } ?: true }
    if (fresh.isEmpty()) return OlderPagePlan(existing, 0, floor)
    val keys = planOlderKeys(fresh.size, floor)
    val older = fresh.mapIndexed { i, msg -> msg.copy(key = keys.keys[i]) }
    return OlderPagePlan(older + existing, fresh.size, keys.floor)
}
