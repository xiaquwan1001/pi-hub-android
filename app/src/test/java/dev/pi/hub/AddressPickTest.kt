package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 多地址选路/徽标文案的纯函数单测（PLAN ui-r10 F1）。
 * 不依赖 Android 运行时与 Compose，直接跑 `gradlew :app:testDebugUnitTest`。
 */
class AddressPickTest {

    private val a = "http://192.168.1.10:6768"
    private val b = "http://100.64.0.2:6768"
    private val c = "http://10.0.0.5:6768"

    private fun ok(url: String, ms: Long) = AddressProbe(url, ms, true)
    private fun down(url: String) = AddressProbe(url, null, false)

    // ---------- 自动选最快 ----------

    @Test
    fun autoPicksFastestWhenCurrentIsMuchSlower() {
        val probes = listOf(ok(a, 400), ok(b, 40))
        assertEquals(b, pickAddress(probes, a, auto = true))
    }

    @Test
    fun autoKeepsCurrentWhenWithinHysteresis() {
        // 当前 40ms，最快 30ms：40 <= 30*1.5，保留 current（不来回切）
        assertEquals(a, pickAddress(listOf(ok(a, 40), ok(b, 30)), a, auto = true))
        // 边界：正好 1.5 倍也保留
        assertEquals(a, pickAddress(listOf(ok(a, 45), ok(b, 30)), a, auto = true))
        // 超过 1.5 倍才切
        assertEquals(b, pickAddress(listOf(ok(a, 46), ok(b, 30)), a, auto = true))
    }

    @Test
    fun autoFallsBackToFastestWhenCurrentUnreachable() {
        val probes = listOf(down(a), ok(b, 90), ok(c, 60))
        assertEquals(c, pickAddress(probes, a, auto = true))
    }

    @Test
    fun autoKeepsCurrentWhenAllDown() {
        val probes = listOf(down(a), down(b))
        assertEquals(a, pickAddress(probes, a, auto = true))
        // 没有探测结果时也不乱动
        assertEquals(a, pickAddress(emptyList(), a, auto = true))
    }

    // ---------- 手动选用 ----------

    @Test
    fun manualKeepsReachableCurrentEvenIfSlower() {
        assertEquals(a, pickAddress(listOf(ok(a, 900), ok(b, 10)), a, auto = false))
    }

    @Test
    fun manualFallsBackWhenCurrentUnreachable() {
        assertEquals(b, pickAddress(listOf(down(a), ok(b, 120)), a, auto = false))
    }

    @Test
    fun manualKeepsCurrentWhenAllDown() {
        assertEquals(a, pickAddress(listOf(down(a), down(c)), a, auto = false))
    }

    @Test
    fun pickComparesUrlsAfterNormalize() {
        // baseUrl 存的是去掉尾斜杠的形状，探测结果也 normalize 过；两边写法不一致时仍要认成同一个地址
        assertEquals("http://192.168.1.10:6768", pickAddress(listOf(ok(a, 40)), "$a/", auto = false))
    }

    // ---------- 延迟徽标 ----------

    @Test
    fun formatLatencyShowsMsWhenReachable() {
        assertEquals("12 ms", formatLatency(ok(a, 12)))
        assertEquals("0 ms", formatLatency(ok(a, 0)))
    }

    @Test
    fun formatLatencyShowsTimeoutWhenUnreachableOrUnknown() {
        assertEquals("超时", formatLatency(down(a)))
        assertEquals("超时", formatLatency(AddressProbe(a, null, true)))
    }

    // ---------- 地址表 ----------

    @Test
    fun addHostAddressNormalizesAndDedupes() {
        assertEquals(listOf(a), addHostAddress(emptyList(), " 192.168.1.10:6768 "))
        assertEquals(listOf(a, b), addHostAddress(listOf(a), "$b/"))
        // 已有地址不重复加，顺序也不变
        assertEquals(listOf(a, b), addHostAddress(listOf(a, b), a))
    }

    @Test
    fun addHostAddressIgnoresBlank() {
        val base = listOf(a)
        assertEquals(base, addHostAddress(base, "   "))
        assertEquals(emptyList<String>(), addHostAddress(emptyList(), ""))
    }

    // ---------- /v1/reach 建议地址（onboarding-r13） ----------

    private fun cand(mode: String, url: String, usable: Boolean = true) =
        ReachCandidate(mode = mode, label = mode, url = url, usable = usable, hint = "hint-$mode")

    @Test
    fun suggestSkipsUnusableAndLoopback() {
        val got = suggestReachAddresses(
            existing = listOf(a),
            candidates = listOf(
                cand("loopback", "http://127.0.0.1:6768"),
                cand("usb", "http://127.0.0.1:6768", usable = false),
                cand("lan", b),
                cand("funnel", "https://x.ts.net", usable = false),
            ),
        )
        assertEquals(1, got.size)
        assertEquals(b, got[0].url)
    }

    @Test
    fun suggestDedupesAgainstExistingAddresses() {
        // b 已存在（尾部斜杠也算同一个）：不该再建议一次
        val got = suggestReachAddresses(listOf(a, "$b/"), listOf(cand("tailscale", b), cand("lan", c)))
        assertEquals(listOf(c), got.map { it.url })
    }

    @Test
    fun suggestKeepsServerOrderAndNormalizes() {
        val got = suggestReachAddresses(emptyList(), listOf(cand("lan", b + "/"), cand("tailscale", c)))
        assertEquals(listOf(b, c), got.map { it.url })
    }

    @Test
    fun suggestEmptyWhenNothingLeft() {
        assertEquals(emptyList<ReachCandidate>(), suggestReachAddresses(listOf(a, b), listOf(cand("lan", a), cand("lan", b))))
        assertEquals(emptyList<ReachCandidate>(), suggestReachAddresses(emptyList(), emptyList()))
    }

    @Test
    fun reachModeLabelsAreHumanReadable() {
        assertEquals("局域网", reachModeLabel("lan"))
        assertEquals("Tailscale", reachModeLabel("tailscale"))
        assertEquals("公网 HTTPS", reachModeLabel("funnel"))
        assertEquals("USB 转发", reachModeLabel("usb"))
        assertEquals("本机回环", reachModeLabel("loopback"))
        assertEquals("future-mode", reachModeLabel("future-mode"))
    }

    // ---------- 地址归一 / 前缀去重（V2454A 真机反馈：只输 IP 会被补 http://，重复前缀没去重） ----------

    @Test
    fun normalizeAddsHttpSchemeWhenMissing() {
        assertEquals("http://1.2.3.4:6768", normalizeBaseUrl("1.2.3.4:6768"))
        assertEquals("http://10.0.0.5", normalizeBaseUrl("  10.0.0.5  "))
    }

    @Test
    fun normalizeKeepsExplicitSchemeAndTrimsTrailingSlash() {
        assertEquals("https://x.tail7a2807.ts.net", normalizeBaseUrl("https://x.tail7a2807.ts.net/"))
        assertEquals("http://1.2.3.4:6768", normalizeBaseUrl(" http://1.2.3.4:6768/ "))
    }

    @Test
    fun normalizeCollapsesRepeatedSchemes() {
        assertEquals("http://1.2.3.4:6768", normalizeBaseUrl("http://http://1.2.3.4:6768"))
        assertEquals("https://x.ts.net", normalizeBaseUrl("http://https://x.ts.net"))
        assertEquals("https://x.ts.net", normalizeBaseUrl("https://https://x.ts.net/"))
    }

    @Test
    fun normalizeLowercasesSchemeAndFixesMissingSlashes() {
        assertEquals("https://x.ts.net", normalizeBaseUrl("HTTPS://x.ts.net"))
        assertEquals("http://1.2.3.4", normalizeBaseUrl("http:/1.2.3.4"))
    }

    @Test
    fun normalizeEmptyIsEmpty() {
        assertEquals("", normalizeBaseUrl(""))
        assertEquals("", normalizeBaseUrl("   "))
        // 只写了 scheme：当「没有地址」，不要存成 http://localhost 之类的怪东西
        assertEquals("", normalizeBaseUrl("http://"))
    }

    @Test
    fun addDedupesRepeatedSchemeInput() {
        // 已有 http://192.168.1.10:6768，再粘一条 http://http://192.168.1.10:6768：不再加新行
        assertEquals(listOf(a), addHostAddress(listOf(a), "http://http://192.168.1.10:6768"))
        assertEquals(listOf(a), addHostAddress(listOf(a), a + "/"))
    }

    // ---------- 端口（用户反馈：端口要能像 IP 一样单独配） ----------

    @Test
    fun portOfReadsExplicitPortOnly() {
        assertEquals("6768", portOf("http://1.2.3.4:6768"))
        assertEquals("8443", portOf("https://hub.example.com:8443/hub"))
        assertEquals(null, portOf("http://1.2.3.4"))
        assertEquals(null, portOf("https://xuqianhui.tail7a2807.ts.net"))
        assertEquals("6768", portOf("[::1]:6768"))
        assertEquals(null, portOf("[::1]"))
    }

    @Test
    fun normalizePortKeepsOnlyValidPorts() {
        assertEquals("6768", normalizePort(" 6768 "))
        assertEquals("80", normalizePort("80"))
        assertEquals(null, normalizePort(""))
        assertEquals(null, normalizePort("0"))
        assertEquals(null, normalizePort("65536"))
        assertEquals(null, normalizePort("abc"))
        assertEquals("65535", normalizePort("65535"))
        // 超界仍是非法（截断到 5 位也不该放过 99999）
        assertEquals(null, normalizePort("99999"))
        assertEquals(null, normalizePort("999999"))
    }

    @Test
    fun withDefaultPortOnlyFillsPlainHttp() {
        assertEquals("http://1.2.3.4:6768", withDefaultPort("1.2.3.4", "6768"))
        assertEquals("http://1.2.3.4:6768", withDefaultPort("http://1.2.3.4", "6768"))
        // 已写端口不动
        assertEquals("http://1.2.3.4:9000", withDefaultPort("http://1.2.3.4:9000", "6768"))
        // https 不补端口（Funnel/反代是 443，补了会打不开）
        assertEquals("https://x.ts.net", withDefaultPort("https://x.ts.net", "6768"))
        // 端口非法就当没配
        assertEquals("http://1.2.3.4", withDefaultPort("http://1.2.3.4", "abc"))
    }

    @Test
    fun withPortReplacesOrAddsPort() {
        assertEquals("http://1.2.3.4:9000", withPort("http://1.2.3.4:6768", "9000"))
        assertEquals("http://1.2.3.4:9000", withPort("http://1.2.3.4", "9000"))
        assertEquals("https://hub.example.com:9443/hub", withPort("https://hub.example.com:8443/hub", "9443"))
        assertEquals("[::1]:9000", withPort("[::1]:6768", "9000").removePrefix("http://"))
    }

    @Test
    fun addNormalizesBareAddress() {
        assertEquals(listOf(a, "http://10.0.0.5:6768"), addHostAddress(listOf(a), "10.0.0.5:6768"))
    }
}
