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
