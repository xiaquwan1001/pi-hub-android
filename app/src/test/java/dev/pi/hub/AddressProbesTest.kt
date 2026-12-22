package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R7：测速结果按 `(hostId, address)` 合并缓存的纯函数单测。
 * 场景：同一主机多个地址逐次测速、重复测速覆盖旧延迟、切换/刷新读取该主机各自最新值、删地址不串别条。
 */
class AddressProbesTest {

    private val a = "http://192.168.1.10:6768"
    private val b = "http://100.64.0.2:6768"
    private val c = "http://10.0.0.5:6768"
    private val hostA = "host-a"
    private val hostB = "host-b"

    private fun ok(url: String, ms: Long) = AddressProbe(url, ms, true)
    private fun down(url: String) = AddressProbe(url, null, false)

    private fun probeOf(list: List<AddressProbe>, url: String): AddressProbe? =
        list.firstOrNull { probeUrlKey(it.url) == probeUrlKey(url) }

    @Test
    fun sameHostSequentialProbesKeepEachAddressLatest() {
        // 先测 A，再新增 B 后测一轮（只测到部分地址也有旧值保留），最后 A 重测变慢：A 必须更新，B 不变。
        var table = mergeHostProbes(emptyMap(), hostA, listOf(ok(a, 12)))
        table = mergeHostProbes(table, hostA, listOf(ok(b, 80)))
        table = mergeHostProbes(table, hostA, listOf(ok(a, 140)))

        val list = hostProbes(table, hostA)
        assertEquals(2, list.size)
        assertEquals(140L, probeOf(list, a)?.latencyMs)
        assertEquals(80L, probeOf(list, b)?.latencyMs)
        // 阴控：同一地址不能留下旧延迟（改回「只保留旧 Map / 只写 detail 不合并」必红）。
        assertNotEquals(12L, probeOf(list, a)?.latencyMs)
    }

    @Test
    fun negativeControl_reprobeDoesNotKeepStaleLatency() {
        val first = mergeAddressProbes(emptyList(), listOf(ok(a, 120), ok(b, 75)))
        val second = mergeAddressProbes(first, listOf(down(a)))
        val aNow = probeOf(second, a)
        val bNow = probeOf(second, b)
        assertNotNull(aNow)
        assertEquals(false, aNow!!.reachable)
        assertNull(aNow.latencyMs)
        // 旧值 120ms 绝不能被读出来；B 未在本轮测到，仍是 75ms。
        assertNotEquals(120L, aNow.latencyMs)
        assertEquals(75L, bNow?.latencyMs)
    }

    @Test
    fun normalizedAddressKeyReplacesInsteadOfDuplicating() {
        val merged = mergeAddressProbes(
            listOf(ok("$a/", 33)),
            listOf(ok(a, 9)),
        )
        assertEquals(1, merged.size)
        assertEquals(9L, merged[0].latencyMs)
    }

    @Test
    fun hostSwitchAndRefreshReadEachHostOwnLatestOnly() {
        var table = mergeHostProbes(emptyMap(), hostA, listOf(ok(a, 15), ok(b, 60)))
        table = mergeHostProbes(table, hostB, listOf(ok(c, 22)))

        // 切到 A / 从 A 刷新：只看到 A 自己的地址结果（按地址取最新），不串 B 的 c。
        val forA = hostProbes(table, hostA)
        assertEquals(15L, probeOf(forA, a)?.latencyMs)
        assertEquals(60L, probeOf(forA, b)?.latencyMs)
        assertNull(probeOf(forA, c))

        // 切到 B / 重进 B 详情：看到 B 自己的 c；A 的结果还在表里，切回 A 不丢。
        val forB = hostProbes(table, hostB)
        assertEquals(22L, probeOf(forB, c)?.latencyMs)
        assertNull(probeOf(forB, a))
        assertEquals(15L, probeOf(hostProbes(table, hostA), a)?.latencyMs)
    }

    @Test
    fun reProbeSameHostAfterSwitchUpdatesOnlyThatHostAddress() {
        var table = mergeHostProbes(emptyMap(), hostA, listOf(ok(a, 10)))
        table = mergeHostProbes(table, hostB, listOf(ok(b, 90)))
        // 回到 A 重测 a：A 变 200ms，B 的 b 保持 90ms 不被改写。
        table = mergeHostProbes(table, hostA, listOf(ok(a, 200)))
        assertEquals(200L, probeOf(hostProbes(table, hostA), a)?.latencyMs)
        assertEquals(90L, probeOf(hostProbes(table, hostB), b)?.latencyMs)
    }

    @Test
    fun blankHostIdDoesNotCreateOrphanProbeEntry() {
        val table = mergeHostProbes(emptyMap(), "", listOf(ok(a, 10)))
        assertTrue(table.isEmpty())
        assertTrue(hostProbes(table, "").isEmpty())
    }

    @Test
    fun removedAddressProbeDroppedWithoutTouchingOtherAddressOrHost() {
        var table = mergeHostProbes(emptyMap(), hostA, listOf(ok(a, 11), ok(b, 22)))
        table = mergeHostProbes(table, hostB, listOf(ok(c, 33)))

        val afterDrop = removeHostAddressProbes(table, hostA, listOf("$b/"))
        assertNull(probeOf(hostProbes(afterDrop, hostA), b))
        assertEquals(11L, probeOf(hostProbes(afterDrop, hostA), a)?.latencyMs)
        assertEquals(33L, probeOf(hostProbes(afterDrop, hostB), c)?.latencyMs)
        // 阴控：删 A 的地址不得动到 B 的同名/其他地址表。
        assertNull(probeOf(hostProbes(table, hostB), b))
    }
}
