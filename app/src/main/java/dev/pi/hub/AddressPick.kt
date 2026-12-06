package dev.pi.hub

/**
 * 一个服务器地址的测速结果（PLAN ui-r10 F1）：[latencyMs] 只在 [reachable] 时有意义。
 * 纯数据类：探测由 [probeAddresses] 产，选路由 [pickAddress] 算，两者都不碰 Compose/Android 运行时。
 */
data class AddressProbe(val url: String, val latencyMs: Long?, val reachable: Boolean)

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
    if (!p.reachable || p.latencyMs == null) "超时" else "${p.latencyMs} ms"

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
    "loopback" -> "本机回环"
    "lan" -> "局域网"
    "tailscale" -> "Tailscale"
    "funnel" -> "公网 HTTPS"
    "usb" -> "USB 转发"
    else -> mode
}
