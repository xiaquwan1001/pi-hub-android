package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * r14 H-4：legacy 全局地址表（`hostAddresses`）→ `addresses.<hostId>` 的**迁移决策矩阵**。
 *
 * 决策全在纯函数里（[decodeLegacyAddresses] + [planLegacyAddressMigrationFromRaw]），
 * 落盘只由 `Prefs.migrateLegacyHostAddressesIfNeeded` 做（成功才写、才删 legacy），所以这里不碰 Android。
 * 「迁移后再跑幂等」按 `Prefs` 的落盘结果模拟：写成功后 `addresses.<id>` 已存在、legacy 键已被删。
 */
class PrefsMigrationTest {

    /** 与 `Prefs.migrateLegacyHostAddressesIfNeeded` 同一入口，避免单测另写一套判定。 */
    private fun plan(hasPerHost: Boolean, activeHostId: String, legacyRaw: String?) =
        planLegacyAddressMigrationFromRaw(hasPerHost, activeHostId, legacyRaw)

    @Test
    fun `有 legacy 且无每主机表时规划出迁移项`() {
        assertEquals(
            "default" to listOf("http://192.168.1.5:6768", "https://pi.tail1234.ts.net"),
            plan(
                hasPerHost = false,
                activeHostId = "default",
                legacyRaw = "http://192.168.1.5:6768/\nhttps://pi.tail1234.ts.net",
            ),
        )
        // 首连页写的是 JSON 数组：同一份 legacy 键两种形状都要搬
        assertEquals(
            "default" to listOf("http://192.168.1.5:6768"),
            plan(false, "default", encodeAddresses(listOf("http://192.168.1.5:6768"))),
        )
    }

    @Test
    fun `没有 legacy 地址时没有动作`() {
        assertNull(plan(false, "default", null))
        assertNull(plan(false, "default", ""))
        assertNull(plan(false, "default", "   \n\n  "))
        assertNull(plan(false, "default", "[]"))
    }

    @Test
    fun `已有每主机地址表时不覆盖`() {
        assertNull(plan(true, "default", "http://192.168.1.5:6768"))
        assertNull(plan(true, "default", encodeAddresses(listOf("http://192.168.1.5:6768"))))
    }

    @Test
    fun `迁移落盘后再跑幂等`() {
        val legacyRaw = "http://192.168.1.5:6768"
        val first = plan(false, "default", legacyRaw)
        assertEquals("default" to listOf("http://192.168.1.5:6768"), first)
        // 落盘效果：addresses.default 已存在 + legacy 键已删 ⇒ 第二次必须什么都不做
        assertNull(plan(true, "default", null))
        assertNull(plan(true, "default", ""))
    }

    @Test
    fun `还没有主机时保留 legacy 等首连建出主机`() {
        // 启动时没有主机（init 那次）→ 不写不删，键还在
        assertNull(plan(false, "", "http://192.168.1.5:6768"))
        // 首连页/配对建出 default 主机后，同一份 legacy 才被搬走
        assertEquals(
            "default" to listOf("http://192.168.1.5:6768"),
            plan(false, "default", "http://192.168.1.5:6768"),
        )
    }

    @Test
    fun `legacy 解析失败时保留 legacy 键`() {
        // 是数组但一个地址也解不出来（元素不是字符串）⇒ 不动，legacy 键原样留着，别删成空
        assertNull(plan(false, "default", "[{\"host\":\"192.168.1.5\"}"))
        // 坏元素只丢自己，好元素仍然搬
        assertEquals(
            "default" to listOf("http://192.168.1.5:6768"),
            plan(false, "default", "[42, \"http://192.168.1.5:6768/\"]"),
        )
    }
}
