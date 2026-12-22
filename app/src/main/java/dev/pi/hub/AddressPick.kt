package dev.pi.hub

/**
 * 一个服务器地址的测速结果（PLAN ui-r10 F1）：[latencyMs] 只在 [reachable] 时有意义。
 * 纯数据类：探测由 [probeAddresses] 产，选路由 [pickAddress] 算，两者都不碰 Compose/Android 运行时。
 */
data class AddressProbe(val url: String, val latencyMs: Long?, val reachable: Boolean)

/** R7：测速结果的缓存键 = 规范化地址（`http://x/` 与 `http://x` 必须算同一条，不能各存一份旧值）。 */
internal fun probeUrlKey(url: String): String = normalizeBaseUrl(url)

/**
 * R7：把一轮新测速结果按地址合并到已有结果上（不整体覆盖）。
 *
 * - `fresh` 里的地址**覆盖**同地址旧值（哪怕旧值更「快」或不同可达性，绝不留旧延迟）；
 * - 本轮没测到的地址（比如只测了部分/另一台主机）保留原值，不清别的地址；
 * - 两边都按 [probeUrlKey] 归一后去重，同一地址只留一条结果；空地址丢弃。
 * 返回 LinkedHashMap 的插入序：已有地址原位更新，新地址追加在末尾（UI 按地址查，不依赖顺序）。
 */
internal fun mergeAddressProbes(existing: List<AddressProbe>, fresh: List<AddressProbe>): List<AddressProbe> {
    val byKey = LinkedHashMap<String, AddressProbe>()
    for (p in existing) {
        val key = probeUrlKey(p.url)
        if (key.isNotBlank()) byKey[key] = p
    }
    for (p in fresh) {
        val key = probeUrlKey(p.url)
        if (key.isNotBlank()) byKey[key] = p
    }
    return byKey.values.toList()
}

/**
 * R7：按 `(hostId, address)` 更新测速结果表（`hostId → 该主机按地址合并后的结果`）。
 * hostId 空 = 还没有主机配置，不落任何键（不制造无主缓存）。
 */
internal fun mergeHostProbes(
    existing: Map<String, List<AddressProbe>>,
    hostId: String,
    fresh: List<AddressProbe>,
): Map<String, List<AddressProbe>> {
    if (hostId.isBlank()) return existing
    val merged = mergeAddressProbes(existing[hostId].orEmpty(), fresh)
    return existing + (hostId to merged)
}

/** 取某台主机的测速结果表（缺失 = 空表）；详情页/切地址/重进都走这一处。 */
internal fun hostProbes(existing: Map<String, List<AddressProbe>>, hostId: String): List<AddressProbe> =
    existing[hostId].orEmpty()

/** R7：地址被编辑/删除后，从该主机结果表里摘掉旧地址键（不碰其他地址与其他主机）。 */
internal fun removeHostAddressProbes(
    existing: Map<String, List<AddressProbe>>,
    hostId: String,
    urls: Collection<String>,
): Map<String, List<AddressProbe>> {
    if (hostId.isBlank() || urls.isEmpty()) return existing
    val current = existing[hostId] ?: return existing
    val drop = urls.map { probeUrlKey(it) }.toSet()
    val kept = current.filterNot { probeUrlKey(it.url) in drop }
    if (kept.size == current.size) return existing
    return if (kept.isEmpty()) existing - hostId else existing + (hostId to kept)
}

/**
 * 多地址选路（PLAN ui-r10 F1）：
 * - `auto=true`：可达集合里取最快；但 `current` 可达且不慢于最快地址的 1.5 倍时**保留 current**
 *   （防抖：两个地址延迟接近时不要来回切，每次切换都要重连）；
 * - `auto=false`：`current` 可达就用它，否则回退到最快的可达地址（手动选择也要能救活一个挂掉的地址）；
 * - 全不可达 / 没有探测结果：返回 `current`（normalize 后，不给用户一个没验证过的地址）。
 */
fun pickAddress(probes: List<AddressProbe>, current: String, auto: Boolean): String {
    val cur = normalizeBaseUrl(current)
    val reachable = probes.filter { it.reachable && it.latencyMs != null }
    if (reachable.isEmpty()) return cur
    val best = reachable.minByOrNull { it.latencyMs ?: Long.MAX_VALUE } ?: return cur
    if (!auto) {
        val currentProbe = reachable.firstOrNull { normalizeBaseUrl(it.url) == cur }
        return if (currentProbe != null) cur else best.url
    }
    val currentProbe = reachable.firstOrNull { normalizeBaseUrl(it.url) == cur }
    if (currentProbe != null) {
        val curMs = currentProbe.latencyMs ?: Long.MAX_VALUE
        val bestMs = best.latencyMs ?: Long.MAX_VALUE
        if (curMs <= bestMs * 1.5) return cur
    }
    return best.url
}

/** 延迟徽标文案：`12 ms` / `超时`。 */
fun formatLatency(p: AddressProbe): String =
    if (!p.reachable || p.latencyMs == null) Strings.t("address.timeout") else "${p.latencyMs} ms"

/** 开头的 scheme 串（含连续重复/混排、大小写、`http:/x` 这种漏斜杠）。 */
private val LEADING_SCHEME = Regex("^(https?)\\s*:+/*+", RegexOption.IGNORE_CASE)

/**
 * 地址归一（纯函数，有单测）：
 * - 没写 scheme 就补 `http://`（用户在输入框里只输 `1.2.3.4:6768` 是常态）；
 * - **连续/混排的 scheme 只保留一个**：粘贴 `http://http://1.2.3.4` 不该变成一个打不开的地址；
 *   混排里出现过 `https` 就按 `https` 走（用户把 https 地址又套了一层 `http://` 的常见手势）；
 * - scheme 大小写归一（`HTTP://x` 以前会被当成「没写 scheme」再补一遍）；
 * - 去掉尾部 `/`。空输入返回空串，调用方按「没有地址」处理。
 */
fun normalizeBaseUrl(raw: String): String {
    var s = raw.trim()
    if (s.isEmpty()) return s
    var scheme: String? = null
    while (true) {
        val m = LEADING_SCHEME.find(s) ?: break
        if (scheme == null || m.groupValues[1].equals("https", ignoreCase = true)) {
            scheme = m.groupValues[1].lowercase() + "://"
        }
        s = s.substring(m.range.last + 1).trimStart()
        if (s.isEmpty()) return s
    }
    s = s.trimEnd('/')
    if (s.isEmpty()) return s
    return (scheme ?: "http://") + s
}

/**
 * 取地址里显式写的端口（`1.2.3.4:6768` → `6768`；IPv6 认 `[::1]:6768`）。
 * 没写端口 / 只写了 scheme → null（https 的 443 不当作"写了端口"）。
 */
fun portOf(url: String): String? {
    val rest = normalizeBaseUrl(url).substringAfter("://", "")
    if (rest.isEmpty()) return null
    val authority = rest.substringBefore('/').substringBefore('?')
    val tail = if (authority.contains(']')) authority.substringAfter("]:", "") else authority.substringAfter(':', "")
    return tail.takeIf { it.isNotEmpty() && it.all { ch -> ch.isDigit() } }
}

/** 端口合法化：1..65535，非法/空 → null（调用方按错输入处理，不落盘）。 */
fun normalizePort(raw: String): String? {
    val digits = raw.trim().filter { it.isDigit() }.take(5)
    val n = digits.toIntOrNull() ?: return null
    return if (n in 1..65535) n.toString() else null
}

/**
 * 把默认端口套到一个地址上：**只对没写端口的 http 地址**生效。
 * https 不带端口就是 443（Funnel/反代全是这种地址），硬塞 `:6768` 会直接打不开。
 */
fun withDefaultPort(url: String, port: String): String {
    val base = normalizeBaseUrl(url)
    if (base.isEmpty()) return base
    val p = normalizePort(port) ?: return base
    if (portOf(base) != null) return base
    if (base.startsWith("https://", ignoreCase = true)) return base
    return "$base:$p"
}

/** 显式换成某个端口（无端口也补上；IPv6 字面量保留方括号）。 */
fun withPort(url: String, port: String): String {
    val base = normalizeBaseUrl(url)
    val p = normalizePort(port) ?: return base
    val schemeEnd = base.indexOf("://")
    if (schemeEnd < 0) return base
    val scheme = base.substring(0, schemeEnd + 3)
    val rest = base.substring(schemeEnd + 3)
    if (rest.isEmpty()) return base
    val authority = rest.substringBefore('/')
    val tail = rest.substring(authority.length)
    val host = if (authority.startsWith("[")) {
        authority.substringBefore(']') + "]"
    } else {
        authority.substringBeforeLast(':', authority)
    }
    return scheme + host + ":" + p + tail
}

/**
 * 往地址表里加一个地址（F1）：`normalizeBaseUrl` 后去重，已有就返回原表（顺序不变，避免列表跳动）。
 * 返回新表，调用方负责落盘。
 */
fun addHostAddress(existing: List<String>, raw: String): List<String> {
    val url = normalizeBaseUrl(raw)
    if (url.isBlank()) return existing
    val norm = existing.map { normalizeBaseUrl(it) }.filter { it.isNotBlank() }
    if (url in norm) return norm
    return norm + url
}

/**
 * 服务端 `/v1/reach` 的候选 → 「值得加进地址表」的建议（PLAN onboarding-r13）。
 *
 * 规则（都只做纯计算，不碰网络/Compose，便于单测）：
 * - 只要 `usable=true` 的：`usable=false` 是「先做这一步」的路（USB 转发没建、Funnel 没开），
 *   加进地址表只会让自动选路多一个必然超时的候选；
 * - 跳过 `loopback`：手机上的 127.0.0.1 指手机自己（只有 USB 转发场景例外，但 App 的地址表
 *   里留一条 127.0.0.1 会在没插线时反复超时）；
 * - 按 `normalizeBaseUrl` 去重（含已存在的地址），保持服务端给的难度顺序。
 */
fun suggestReachAddresses(existing: List<String>, candidates: List<ReachCandidate>): List<ReachCandidate> {
    val seen = existing.map { normalizeBaseUrl(it) }.filter { it.isNotBlank() }.toMutableSet()
    val out = ArrayList<ReachCandidate>()
    for (c in candidates) {
        if (!c.usable || c.mode == "loopback") continue
        val url = normalizeBaseUrl(c.url)
        if (url.isBlank() || !seen.add(url)) continue
        out += c.copy(url = url)
    }
    return out
}

/** `/v1/reach` 的 mode → 设置页/对话框用的中文短标签（未知 mode 原样返回，不吞）。 */
fun reachModeLabel(mode: String): String = when (mode) {
    "loopback" -> Strings.t("address.mode.loopback")
    "lan" -> Strings.t("address.mode.lan")
    "v6" -> Strings.t("address.mode.v6")
    "v4public" -> Strings.t("address.mode.v4public")
    "tailscale" -> "Tailscale"
    "funnel" -> Strings.t("address.mode.funnel")
    "usb" -> Strings.t("address.mode.usb")
    else -> mode
}

/**
 * 「智能推荐连接地址」的一行（PLAN update-settings-r1 §2.7）：服务端候选 + 手机侧实测 + 地址表已知状态。
 * 纯数据：排序/推荐由 [recommendAddresses] 算，不碰网络，也不改生效地址（§1.5）。
 */
data class AddressSuggestion(
    val candidate: ReachCandidate,
    val url: String,
    /** 手机侧实测：true 可达 / false 不可达 / null 没测到（比如服务端没给候选的工整数）。 */
    val phoneReachable: Boolean?,
    val latencyMs: Long?,
    /** 服务端 `usable`：网络层（监听 + 网卡 + 隧道）现在就通。 */
    val serverUsable: Boolean,
    /** 已在地址表里（不会重复加入）。 */
    val known: Boolean,
    /** 就是当前生效地址。 */
    val current: Boolean,
    /** 默认推荐项：全表只给一个（[recommendAddresses] 保证）。 */
    val recommended: Boolean,
    /** 难度序（loopback < usb < lan < tailscale < funnel）：不可用项按它排，越靠前越容易修。 */
    val difficulty: Int,
    /** 不可用原因码（旧服务端 = null）。 */
    val reason: String?,
    /** 可复制的修复命令（旧服务端 = null）。 */
    val action: String?,
)

/** mode → 难度序（越小越容易连上）；未知 mode 排最后。 */
internal fun reachDifficulty(mode: String): Int = when (mode) {
    "loopback" -> 0
    "usb" -> 1
    "lan" -> 2
    "v6" -> 3
    "v4public" -> 3
    "tailscale" -> 4
    "funnel" -> 5
    else -> 6
}

/** 一个候选的排序级别：手机实测可达 > 服务端 usable > 不可用。 */
private fun suggestionRank(s: AddressSuggestion): Int = when {
    s.phoneReachable == true -> 0
    s.serverUsable -> 1
    else -> 2
}

private fun suggestionLatency(s: AddressSuggestion): Long = s.latencyMs ?: Long.MAX_VALUE

/**
 * `/v1/reach` 候选 + 手机侧探测 → 排序后的建议列表（§2.7，纯函数，有单测）。
 *
 * 排序：手机实测可达（延迟升序） → 服务端 usable（难度序） → 不可用（难度序）。
 * - `recommended=true` 只给一个：取排第一的**非当前、且真能用**的地址（手机测到不可达的不推荐，
 *   否则会把用户推到一条必然超时的行上）；一条能用的都没有时，把当前生效地址标成推荐
 *   （=「你已经在用最合适的那个」，UI 据此不填输入框）。
 * - `known` / `current` 只打标记，**不吐掉**（用户要能看到“它已经在表里了/就是它”）。
 * - 不静默切换：本函数不拿任何写入入口，也不返回“要切到哪”；切换只能由用户点按钮。
 * - 旧服务端没有 `reason/requires/action/source` 字段时照常排序（全为 null）。
 */
fun recommendAddresses(
    candidates: List<ReachCandidate>,
    probes: List<AddressProbe>,
    current: String,
    existing: List<String>,
): List<AddressSuggestion> {
    val cur = normalizeBaseUrl(current)
    val known = existing.map { normalizeBaseUrl(it) }.filter { it.isNotBlank() }.toSet()
    val probeByUrl = probes.associateBy { normalizeBaseUrl(it.url) }
    val rows = LinkedHashMap<String, AddressSuggestion>()
    for (cand in candidates) {
        val url = normalizeBaseUrl(cand.url)
        if (url.isBlank()) continue
        val probe = probeByUrl[url]
        rows[url] = AddressSuggestion(
            candidate = cand,
            url = url,
            phoneReachable = probe?.reachable,
            latencyMs = probe?.takeIf { it.reachable }?.latencyMs,
            serverUsable = cand.usable,
            known = url in known,
            current = url == cur,
            recommended = false,
            difficulty = reachDifficulty(cand.mode),
            reason = cand.reason,
            action = cand.action,
        )
    }
    val sorted = rows.values.sortedWith(
        compareBy<AddressSuggestion> { suggestionRank(it) }
            .thenBy { suggestionLatency(it) }
            .thenBy { it.difficulty },
    )
    if (sorted.isEmpty()) return emptyList()
    val usable = sorted.firstOrNull { !it.current && it.phoneReachable != false && (it.phoneReachable == true || it.serverUsable) }
    val pick = usable ?: sorted.firstOrNull { it.current } ?: sorted.first()
    return sorted.map { if (it.url == pick.url) it.copy(recommended = true) else it }
}
