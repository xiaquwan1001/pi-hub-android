package dev.pi.hub

internal fun workspacePreviewLimit(total: Int, active: Boolean): Int {
    if (total <= 3) return total
    val base = when {
        total <= 5 -> 3
        total <= 10 -> 4
        total <= 20 -> 5
        total <= 35 -> 6
        else -> 7
    }
    val bumped = if (active) base + 1 else base
    return minOf(total, minOf(7, maxOf(3, bumped)))
}

/** 抽屉里的一个工作区分组：会话已按稳定顺序排好，[rankMs] 是冻结的组 rank（分档用，PLAN §1.6）。 */
internal data class WorkspaceGroup(
    val workspace: Workspace,
    val sessions: List<SessionItem>,
    val rankMs: Long,
)

internal enum class SessionBadge { SPINNER, ERROR, UNREAD, NONE }

internal fun statusBadge(
    live: Boolean,
    status: String?,
    lastStatus: String?,
    updatedMs: Long,
    readAtMs: Long,
    isNewestInWorkspace: Boolean,
): SessionBadge {
    val last = lastStatus?.trim()?.lowercase()
    val liveStatus = status?.trim()?.lowercase()
    // R1：服务端把「在跑」标在 lastStatus 上，优先于 live/status 与历史红点。
    if (last == "running") return SessionBadge.SPINNER
    if (live &&
        (liveStatus == "starting" || liveStatus == "running" ||
            liveStatus == "thinking" || liveStatus == "compacting")
    ) {
        return SessionBadge.SPINNER
    }
    if (last == "error" || last == "aborted") return SessionBadge.ERROR
    val completed = last == null || last == "done"
    if (isNewestInWorkspace && completed && updatedMs > readAtMs) return SessionBadge.UNREAD
    return SessionBadge.NONE
}

/**
 * 每个工作区只留一条「最新会话」的 id 集合（PLAN ui-r16 §0 R2：绿点不追溯）。
 *
 * 工作区口径 = [canonicalWorkspacePath]（与抽屉分组、[buildWorkspaceGroups] 同一把尺子，否则同名不同形的
 * 目录会各算一条）；同一工作区取 `updatedMs` 最大者，同值取 id 字典序最小 ⇒ 与输入顺序无关（稳定）。
 * 空 cwd 的会话归「未分类」组，同样只留一条。
 */
internal fun newestIdsByWorkspace(sessions: List<SessionItem>, home: String?): Set<String> {
    val newest = HashMap<String, SessionItem>()
    sessions.forEach { s ->
        // 局部变量别叫 key*：check-ui #6（ui-r2/check-lazy-keys.sh）按行抽「key 赋值」当 LazyList key 查前缀。
        val wsPath = canonicalWorkspacePath(s.cwd, home)
        val prev = newest[wsPath]
        val wins = prev == null || s.updatedMs > prev.updatedMs ||
            (s.updatedMs == prev.updatedMs && s.id < prev.id)
        if (wins) newest[wsPath] = s
    }
    return newest.values.mapTo(HashSet()) { it.id }
}

/**
 * `/home/x/a/b` → `~/a/b`（1a）。home 未知或不匹配时原样返回，绝不吞掉路径。
 */
internal fun shortenPath(path: String, home: String?): String {
    val p = path.trim()
    if (p.isEmpty()) return p
    val h = home?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return p
    if (p == h) return "~"
    if (p.startsWith("$h/")) return "~" + p.removePrefix(h)
    return p
}

/** 路径末段（候选主行 label）；根 `/` 返回 `/`。 */
internal fun pathLeaf(path: String): String {
    val p = path.trim().trimEnd('/')
    if (p.isEmpty()) return path.trim()
    val i = p.lastIndexOf('/')
    return if (i < 0) p else p.substring(i + 1)
}

/**
 * 窄屏路径标签（1b）：`~` 缩写后只保留末两段，中间用 `…` 省略（`~/…/foo/bar`）。
 * 末两段以内原样返回，保证「看得出是哪一层」；home 未知时按绝对路径同样缩到末两段。
 */
internal fun pathDisplayLabel(path: String, home: String?): String {
    val raw = path.trim()
    if (raw.isEmpty()) return raw
    val shortened = shortenPath(raw, home)
    if (shortened == "~" || shortened == "/") return shortened
    val homeBased = shortened.startsWith("~/")
    val body = shortened.removePrefix("~/").removePrefix("/")
    val segs = body.split('/').filter { it.isNotEmpty() }
    if (segs.size <= 2) return shortened
    val prefix = when {
        homeBased -> "~/"
        shortened.startsWith("/") -> "/"
        else -> ""
    }
    return prefix + "…/" + segs.takeLast(2).joinToString("/")
}

/**
 * 提交前把 `~` / `~/foo` 展开成 home（1d 定死：客户端展开，服务端不做 shell 展开）。
 * home 未知时原样返回，由服务端决定是否能解析。
 */
internal fun resolveHomePath(input: String, home: String?): String {
    val p = input.trim()
    val h = home?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
    return when {
        p == "~" -> h ?: p
        p.startsWith("~/") -> h?.let { it + p.removePrefix("~") } ?: p
        else -> p
    }
}

/**
 * 把输入框文本拆成「要列哪个目录」+「最后一段前缀」（1c 真联想：敲一半也能列）：
 * `~/pi-hu` → (`~`, `pi-hu`)；`/home/x/` → (`/home/x`, "")；`/home/x` → (`/home`, `x`)；
 * `remake` → (`<home>`, `remake`)；空串 → (`<home>`, "")。home 未知时目录为空串（无从列）。
 */
internal fun pathInputDir(input: String, home: String?): Pair<String, String> {
    val raw = input.trim()
    if (raw.isEmpty()) return (home ?: "") to ""
    if (raw == "~" || raw == "/") return raw to ""
    if (raw.endsWith("/")) {
        val dir = resolveHomePath(raw.trimEnd('/'), home).ifEmpty { "/" }
        return dir to ""
    }
    if (!raw.contains('/')) {
        // 只有一段：按 home 下的一级名理解（本地候选另有末段包含匹配）
        return (home ?: "") to raw
    }
    val resolved = resolveHomePath(raw, home)
    val dir = pathParent(resolved).ifEmpty { "/" }
    return dir to pathLeaf(resolved)
}

/**
 * 主机 home 的最佳猜测：服务端给的最优先，否则从已知绝对路径里认 `/home/<user>`、`/Users/<user>`、`/root`。
 * 猜不到返回 null（路径展示退化为原样）。
 */
internal fun guessHome(paths: List<String>, serverHome: String?): String? {
    serverHome?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }?.let { return it }
    val re = Regex("^(/home/[^/]+|/Users/[^/]+|/root)(/|$)")
    for (p in paths) {
        val hit = re.find(p.trim()) ?: continue
        return hit.groupValues[1]
    }
    return null
}

/** 重组计数（仅在 `setprop debug.pihub.recomp 1` 时打印，验证「delta 只重组当前气泡」）。 */
object Recomp {
    private val main = java.util.concurrent.atomic.AtomicInteger()
    private val list = java.util.concurrent.atomic.AtomicInteger()
    private val item = java.util.concurrent.atomic.AtomicInteger()
    private val enabled: Boolean by lazy {
        runCatching {
            val cls = Class.forName("android.os.SystemProperties")
            val get = cls.getMethod("getLong", String::class.java, java.lang.Long.TYPE)
            (get.invoke(null, "debug.pihub.recomp", 0L) as java.lang.Long).toLong() == 1L
        }.getOrDefault(false)
    }
    fun onMain() { if (enabled) main.incrementAndGet() }
    fun onList() { if (enabled) list.incrementAndGet() }
    fun onItem() { if (enabled) item.incrementAndGet() }
    /** 关闭时返回 null，调用方据此决定是否打日志。 */
    fun summary(): String? =
        if (enabled) "main=${main.get()} list=${list.get()} item=${item.get()}" else null
    fun reset() { main.set(0); list.set(0); item.set(0) }
}

/**
 * 「加载更早」前的可见锚点（r11 F2）：第 [index] 项的 key、它当时的滚动偏移，以及当时的条目数。
 * 新页落地后按 [key] 找回新 index，再用同一个 [offsetPx] 还原，屏幕第一行内容不变。
 *
 * mobile-r15 §1.2：锚点带 [sessionId]（换会话作废）与 [pagesLoaded]（当时的分页计数）——
 * `loadEarlier` 走 `reloadAllHistory` 分支时计数不增，旧锚点必须丢。
 */
internal data class PagingAnchor(
    val anchorKey: Any,
    val index: Int,
    val offsetPx: Int,
    val size: Int,
    val sessionId: String?,
    val pagesLoaded: Int,
)

/**
 * 旧分页焦点还能不能用（mobile-r15 A5）：会话没变**且**真的加了一页（`olderPagesLoaded` 只增）。
 * `reloadAllHistory` 全量重拉 / 空页时计数不变 ⇒ 旧锚点作废，否则它会在下一次分页把用户跳到别处。
 */
internal fun pagingAnchorAppliesTo(anchor: PagingAnchor?, sessionId: String?, olderPagesLoaded: Int): Boolean =
    anchor != null && anchor.sessionId != null && anchor.sessionId == sessionId &&
        olderPagesLoaded > anchor.pagesLoaded

/**
 * r11 F2 分页焦点：列表是 reverseLayout（第 0 项 = 最底部），更早的一页插在**索引更大**
 * 的一端，所以加载前可见的第 [oldIndex] 项合并后落到 `oldIndex + prependedCount`。
 * key 能找回时以 key 为准（display 分组会把新页并进已有条目）；这个公式是 key 失效的兜底。
 */
internal fun anchorAfterPrepend(oldIndex: Int, prependedCount: Int): Int =
    (oldIndex + prependedCount).coerceAtLeast(0)
