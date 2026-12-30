package dev.pi.hub

/**
 * 会话血缘的展示口径（PLAN r6-compat §3.1/§3.2）：服务端会话行带的嵌套 `lineage` 字段
 * （`parentId`/`childIds`/`relation`/`source`/`at`/`depth`/`goal`/`kind`）在客户端只有两种去处——
 * 抽屉行上的源/目标徽标、会话头部面包屑。判断文案与折叠规则都放在这里（纯 Kotlin，无 Android
 * 依赖 ⇒ 离线单测 `LineageTest`），Ui.kt 只负责画。
 *
 * pi 原生（TUI `/fork` `/clone`/`newSession({parentSession})`）与 hub 自己的 handoff/fork 是**两种边**
 * （§6 回执第 1 条：每条边先看 hub、缺了才看会话头），服务端已经逐边合并好并给出 `source`，
 * 客户端不再自己判来源，只按 `relation` + `source` 选文案。
 */
data class SessionLineage(
    val parentId: String? = null,
    val childIds: List<String> = emptyList(),
    /** `fork` | `handoff`；null = 老服务端/字段缺失。 */
    val relation: String? = null,
    /** `hub` | `pi`（`pi` = 来自会话头 `parentSession`，即 TUI/原生派生）。 */
    val source: String? = null,
    val at: String? = null,
    /** 往上数祖先层数（父=1）；0 = 没父。 */
    val depth: Int = 0,
    /** 交接目标的一行摘要（服务端截断 ≤200 字符）；没有就是 null。 */
    val goal: String? = null,
    /** 交接触发面 `auto` | `renew` | `tool`（§6 第 2 条：词表不许归并）。 */
    val kind: String? = null,
) {
    val hasParent: Boolean get() = !parentId.isNullOrBlank()
    val hasChildren: Boolean get() = childIds.isNotEmpty()

    /** 没有父也没有子 ⇒ 不占任何位置（`lineage` 对象本身可能是全 null 的空壳）。 */
    val isEmpty: Boolean get() = !hasParent && !hasChildren

    /**
     * 交接还是派生。**缺省按 handoff**：老服务端的平铺 `parentId` 只由 `handoffs.json` 写出来，
     * 那时候只有交接这一种关系（见 [parseLineage] 的兜底）。
     */
    val isHandoff: Boolean get() = relation != "fork"

    /** `source:"pi"` = TUI/原生派生（hub 不知道 relation，服务端记成 fork）。 */
    val fromPi: Boolean get() = source == "pi"
}

/** 拿不到标题时用的简短标识长度：pi 会话 id 是 uuid，前 8 位就够认出是哪一个。 */
private const val SHORT_ID_LEN = 8

/** 会话 id 的简短标识（`01a0e7c1`）；比 8 位短的原样返回。 */
internal fun shortSessionId(id: String): String = id.trim().take(SHORT_ID_LEN)

/** 源侧徽标前缀：`⇄ 交棒自` / `⑂ 派生自`；`source:"pi"` 补「（TUI）」后缀。 */
internal fun lineageParentLabel(l: SessionLineage): String? {
    if (!l.hasParent) return null
    val base = if (l.isHandoff) Strings.t("lineage.parent.handoff") else Strings.t("lineage.parent.fork")
    return if (l.fromPi) "$base（TUI）" else base
}

/** 目标侧徽标前缀：`⇄ 交棒给` / `⑂ 派生出`。 */
internal fun lineageChildLabel(l: SessionLineage): String? {
    if (!l.hasChildren) return null
    return if (l.isHandoff) Strings.t("lineage.child.handoff") else Strings.t("lineage.child.fork")
}

/** 源侧完整文案：`⇄ 交棒自 <父>`。 */
internal fun lineageParentText(l: SessionLineage, parentLabel: String): String? =
    lineageParentLabel(l)?.let { "$it $parentLabel" }

/**
 * 目标侧完整文案：一个子会话 → `⇄ 交棒给 <子>`；多个 → `⇄ 交棒给 3`（点它跳到第一个子会话）。
 */
internal fun lineageChildText(l: SessionLineage, childLabel: String?): String? {
    val base = lineageChildLabel(l) ?: return null
    if (l.childIds.size <= 1) return if (childLabel.isNullOrBlank()) "$base 1" else "$base $childLabel"
    return "$base ${l.childIds.size}"
}

/** 抽屉行上的一个血缘徽标：文案 + 点了跳去的会话 id（null = 不可点）。 */
internal data class LineageChip(val text: String, val targetId: String?)

/**
 * 这一行要画的徽标（源侧在前、目标侧在后，最多两个）。
 * [titleOf] 把会话 id 换成标题（父/子不在已载入列表里时返回 null ⇒ 退化成短 id）。
 */
internal fun lineageChips(session: SessionItem, titleOf: (String) -> String?): List<LineageChip> {
    val l = session.lineage ?: return emptyList()
    val out = ArrayList<LineageChip>(2)
    l.parentId?.takeIf { it.isNotBlank() }?.let { parent ->
        lineageParentText(l, titleOf(parent) ?: shortSessionId(parent))?.let { out += LineageChip(it, parent) }
    }
    if (l.hasChildren) {
        val first = l.childIds.first()
        lineageChildText(l, titleOf(first) ?: shortSessionId(first))?.let { out += LineageChip(it, first) }
    }
    return out
}

/**
 * `session_added` 到达后的列表合并（纯函数，单测 `SessionAddedTest`）：新 id 插到最前（抽屉里就是
 * 「置顶」并打 `new` 徐标）；已有 id 就地更新那一行（幂等重放不会插出两条）。
 * [recent] 是有界表（只留最新的 [maxRecent] 条，展示用）。
 */
internal fun mergeAddedSession(
    sessions: List<SessionItem>,
    recent: Map<String, Long>,
    row: SessionItem,
    nowMs: Long,
    maxRecent: Int = 20,
): Pair<List<SessionItem>, Map<String, Long>> {
    val exists = sessions.any { it.id == row.id }
    val next = if (exists) sessions.map { if (it.id == row.id) row else it } else listOf(row) + sessions
    if (exists && row.id in recent) return next to recent
    val merged = recent + (row.id to nowMs)
    val bounded = if (merged.size <= maxRecent) merged else merged.entries
        .sortedByDescending { it.value }
        .take(maxRecent)
        .associate { it.key to it.value }
    return next to bounded
}

/** 面包屑一段；`clickable=false` 的段（当前会话、折叠省略号）点了不切会话。 */
internal data class BreadcrumbSegment(val id: String?, val label: String, val clickable: Boolean)

/**
 * 面包屑每条最多显示的字符数预算（三段 + 分隔符在 1440px / 10sp 下大约就这么多）。
 *
 * 为什么要预算：同一批 fork/handoff 的标题前缀一模一样（`# Median 浏览器 r6 收尾…`），
 * 三段各分到 1/3 宽度后被 Compose 从**头部**截断 ⇒ 三段全变成 `# M…`，祖先/父/当前
 * 完全无法区分（vivo 真机取证 `r6-compat/DEVICE-VERIFY-vivo.md` D2）。
 */
internal const val BREADCRUMB_CHAR_BUDGET = 30

/** 每段至少留几个字符，否则不如只画 `…`。 */
internal const val BREADCRUMB_MIN_CHARS = 4

/**
 * 面包屑标签的「保住尾巴」缩放（纯函数，单测 `LineageTest`）：总量超预算时，超长的段**留尾截头**
 * （前缀是共享的，尾巴才区分得出是哪一个会话），短段原样保留。
 *
 * 每条结果要么是原标签（放得下），要么以 `…` 开头（截了头），且长度 ≥ [BREADCRUMB_MIN_CHARS]。
 * 不试图做精确排版：只保证「不同标题不会退化成同一样的省略号」。
 */
internal fun compactBreadcrumbLabels(labels: List<String>, budget: Int = BREADCRUMB_CHAR_BUDGET): List<String> {
    val cleaned = labels.map { it.trim() }
    val total = cleaned.sumOf { it.length }
    if (total <= budget || cleaned.size <= 1) return cleaned
    // 先按长度比例分配，再把每段钳到 [MIN, len]；剩下的空间再给最长的那些段（简单两轮，不做最优化）。
    val quota = DoubleArray(cleaned.size)
    for (i in cleaned.indices) {
        quota[i] = (budget.toDouble() * cleaned[i].length / total).coerceIn(1.0, cleaned[i].length.toDouble())
    }
    return cleaned.mapIndexed { index, label ->
        val keep = quota[index].toInt().coerceAtLeast(1)
        if (keep >= label.length) label
        else {
            val tail = label.takeLast(maxOf(BREADCRUMB_MIN_CHARS - 1, keep - 1))
            "…$tail"
        }
    }
}

/** 面包屑最多几段：`祖先 › 父 › 当前`。 */
internal const val BREADCRUMB_MAX_SEGMENTS = 3

/** `session_added` 插进来的行在抽屉里打多久 `new` 徐标（PLAN r6-compat §3.2）。 */
internal const val NEW_SESSION_BADGE_MS = 30_000L

/** 上溯祖先的硬上限（防环，正常链条远小于它）。 */
internal const val BREADCRUMB_MAX_ANCESTORS = 8

/**
 * 父链折叠：段数超上限时把更早的祖先折叠成一个 `…`（保持总段数 ≤ [BREADCRUMB_MAX_SEGMENTS]）。
 * [chain] 从祖先到当前，**最后一段必须是当前会话**。
 */
internal fun breadcrumbSegments(chain: List<BreadcrumbSegment>): List<BreadcrumbSegment> {
    if (chain.size <= BREADCRUMB_MAX_SEGMENTS) return chain
    return listOf(BreadcrumbSegment(null, "…", false)) +
        chain.takeLast(BREADCRUMB_MAX_SEGMENTS - 1)
}

/**
 * 当前会话的父链（祖先 → 当前）。父不在已载入的会话行里（翻页窗口外）就只标到短 id 为止，
 * 但 `depth` 说明上面还有祖先时补一个 `…`——宁少画一段，也不假装父链到顶。
 */
internal fun lineageChainOf(
    currentId: String,
    currentTitle: String,
    lineageOf: (String) -> SessionLineage?,
    titleOf: (String) -> String?,
): List<BreadcrumbSegment> {
    val segments = ArrayList<BreadcrumbSegment>()
    val seen = HashSet<String>()
    segments += BreadcrumbSegment(currentId, currentTitle, false)
    seen += currentId
    var walked = 0
    var parent = lineageOf(currentId)?.parentId?.takeIf { it.isNotBlank() }
    while (parent != null && walked < BREADCRUMB_MAX_ANCESTORS && seen.add(parent)) {
        segments.add(0, BreadcrumbSegment(parent, titleOf(parent) ?: shortSessionId(parent), true))
        walked += 1
        parent = lineageOf(parent)?.parentId?.takeIf { it.isNotBlank() }
    }
    val folded = breadcrumbSegments(segments)
    val deeper = (lineageOf(currentId)?.depth ?: 0) > walked
    if (!deeper || folded.first().label == "…") return folded
    return listOf(BreadcrumbSegment(null, "…", false)) + folded.take(BREADCRUMB_MAX_SEGMENTS - 1)
}

/**
 * `session_added` 帧里平铺的 `parentSessionId` 归一（dispatch-r17 B①）：JSON null / 缺省 / 空白 /
 * 字面量 `"null"`（旧 `optString` 会把 JSON null 变成它）都不算父 ⇒ 不造伪 lineage（否则点徽标会请求
 * `/v1/sessions/null/…` 得到 404 unknown session null）。
 */
internal fun sessionAddedParentId(raw: String?): String? =
    raw?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

/**
 * `session_added` 行的血缘：行里带聚合血缘就原样用；否则用平铺 `parentSessionId` 兜底成 pi 原生派生
 * （dispatch-r17 B①：null 父必须返回 null，不能造出 `parentId="null"` 的伪血缘）。
 */
internal fun addedSessionLineage(existing: SessionLineage?, rawParentId: String?): SessionLineage? =
    existing ?: sessionAddedParentId(rawParentId)?.let {
        SessionLineage(parentId = it, relation = "fork", source = "pi")
    }

/**
 * 当前观察的工作区（dispatch-r17 B②）：有当前会话 ⇒ 那条会话的 cwd；无当前会话（或行里没 cwd）
 * ⇒ `activeCwd`；再空 ⇒ 主机默认目录 `hostCwd`（`prefs.cwd`）。统一走 [canonicalWorkspacePath]
 * （`normalizeCwd` + `~` 展开），与抽屉分组同口径。
 */
internal fun observedWorkspaceCwd(
    currentId: String?,
    sessions: List<SessionItem>,
    activeCwd: String,
    hostCwd: String,
    home: String? = null,
): String {
    val currentSessionCwd = currentId?.let { id -> sessions.firstOrNull { it.id == id }?.cwd }
    val raw = currentSessionCwd?.takeIf { it.isNotBlank() }
        ?: activeCwd.takeIf { it.isNotBlank() }
        ?: hostCwd
    return canonicalWorkspacePath(raw, home)
}

/**
 * 「交棒已建立」提示的收口判据（dispatch-r17 B②）：只当事件会话的 cwd 与**当前观察工作区**一致时
 * 才弹全局横幅；别的工作区的交棒只插行/更新列表，不打断当前视图。事件没带 cwd 时不提示（不猜）。
 */
internal fun shouldNoticeHandoff(
    eventCwd: String?,
    currentId: String?,
    sessions: List<SessionItem>,
    activeCwd: String,
    hostCwd: String,
    home: String? = null,
): Boolean {
    val event = canonicalWorkspacePath(eventCwd, home)
    if (event.isEmpty()) return false
    return event == observedWorkspaceCwd(currentId, sessions, activeCwd, hostCwd, home)
}

/** 交棒提示文案（键表 `session.handoffNotice`）：父标题缺了退短 id、再缺退「上一会话」。 */
internal fun handoffNoticeText(parentTitle: String?, parentId: String?, childTitle: String): String {
    val parent = parentTitle?.takeIf { it.isNotBlank() }
        ?: parentId?.takeIf { it.isNotBlank() }?.let { shortSessionId(it) }
        ?: Strings.t("session.handoffParentFallback")
    return Strings.t("session.handoffNotice", "parent" to parent, "child" to childTitle)
}
