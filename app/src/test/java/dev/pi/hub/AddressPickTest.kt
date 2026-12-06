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
}
