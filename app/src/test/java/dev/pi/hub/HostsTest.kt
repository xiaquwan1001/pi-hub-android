package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r13 C4 的主机档案纯函数矩阵（`Hosts.kt`）：显示名、JSON 数组往返、legacy 迁移幂等、
 * 删除后的激活回落、同名去重、id 生成。不碰 Android（本文件自带 Mini JSON 编解码）。
 */
class HostsTest {

    private fun host(id: String, label: String, url: String, cwd: String = "") =
        HostProfile(id, label, url, cwd)

    // ---------- labelFromUrl ----------

    @Test
    fun `labelFromUrl 去掉 scheme 与尾部斜杠保留 host-port`() {
        assertEquals("192.168.1.5:6768", labelFromUrl("http://192.168.1.5:6768/"))
        assertEquals("192.168.1.5:6768", labelFromUrl("192.168.1.5:6768"))
        assertEquals("pi.example.com", labelFromUrl("https://pi.example.com"))
    }

    @Test
    fun `labelFromUrl 保留 IPv6 方括号并丢掉路径`() {
        assertEquals("[::1]:6768", labelFromUrl("http://[::1]:6768/"))
        assertEquals("192.168.1.5:6768", labelFromUrl("http://192.168.1.5:6768/v1/health?x=1"))
    }

    @Test
    fun `labelFromUrl 空输入回空串`() {
        assertEquals("", labelFromUrl(""))
        assertEquals("", labelFromUrl("   "))
    }

    // ---------- 序列化往返 ----------

    @Test
    fun `encodeHosts 与 decodeHosts 往返一致`() {
        val hosts = listOf(
            host("default", "192.168.1.5:6768", "http://192.168.1.5:6768", "/home/me/work"),
            host("tailscale", "pi.tail1234.ts.net", "https://pi.tail1234.ts.net", ""),
        )
        assertEquals(hosts, decodeHosts(encodeHosts(hosts)))
    }

    @Test
    fun `序列化保留引号反斜杠与换行`() {
        val hosts = listOf(host("odd", "a\"b\\c", "http://x:1", "/w\n/2"))
        assertEquals(hosts, decodeHosts(encodeHosts(hosts)))
    }

    @Test
    fun `decodeHosts 非数组或无可用元素时回空表`() {
        // 只有「压根不是数组」或「数组里连一个可用元素都没有」才回空表；逐元素容忍后不再整表丢弃
        assertEquals(emptyList<HostProfile>(), decodeHosts(""))
        assertEquals(emptyList<HostProfile>(), decodeHosts(null))
        assertEquals(emptyList<HostProfile>(), decodeHosts("not json"))
        assertEquals(emptyList<HostProfile>(), decodeHosts("[{\"id\":\"a\",\"label\":\"x\"}"))
        assertEquals(emptyList<HostProfile>(), decodeHosts("[{\"id\":\"\",\"baseUrl\":\"http://x\"}]"))
    }

    @Test
    fun `decodeHosts 空数组是合法的首次连接态`() {
        assertEquals(emptyList<HostProfile>(), decodeHosts("[]"))
        assertEquals(emptyList<HostProfile>(), decodeHosts("[ ]"))
    }

    // ---------- legacy 迁移 ----------

    @Test
    fun `migrateHosts legacy 单主机迁成 default 主机`() {
        val list = migrateHosts(emptyList(), "192.168.1.5", "/w/./", "6768")
        assertEquals(1, list.size)
        assertEquals(DEFAULT_HOST_ID, list[0].id)
        assertEquals("192.168.1.5:6768", list[0].label)
        assertEquals("http://192.168.1.5:6768", list[0].baseUrl)
        assertEquals("/w", list[0].cwd)
    }

    @Test
    fun `migrateHosts 已经有主机时幂等原样返回`() {
        val existing = listOf(host("a", "a", "http://a:1"), host("b", "b", "http://b:1"))
        assertEquals(existing, migrateHosts(existing, "http://legacy:6768", "/w", "6768"))
        assertEquals(existing, migrateHosts(existing, "http://legacy:6768", "/w", "6768"))
    }

    @Test
    fun `migrateHosts legacy 地址为空回空列表`() {
        assertEquals(emptyList<HostProfile>(), migrateHosts(emptyList(), "", "/w", "6768"))
        assertEquals(emptyList<HostProfile>(), migrateHosts(emptyList(), "   ", "", "6768"))
    }

    @Test
    fun `migrateHosts 第二次跑不再新增`() {
        val once = migrateHosts(emptyList(), "http://192.168.1.5:6768", "/w", "6768")
        val twice = migrateHosts(once, "http://192.168.1.5:6768", "/w", "6768")
        assertEquals(once, twice)
        assertEquals(1, twice.size)
    }

    // ---------- 删除后的激活回落 ----------

    @Test
    fun `pickActiveAfterDelete 删激活取后一个`() {
        val list = listOf(host("a", "a", "http://a"), host("b", "b", "http://b"), host("c", "c", "http://c"))
        assertEquals("b", pickActiveAfterDelete(list, "a", "a"))
        assertEquals("c", pickActiveAfterDelete(list, "b", "b"))
    }

    @Test
    fun `pickActiveAfterDelete 删末尾取前一个`() {
        val list = listOf(host("a", "a", "http://a"), host("b", "b", "http://b"))
        assertEquals("a", pickActiveAfterDelete(list, "b", "b"))
    }

    @Test
    fun `pickActiveAfterDelete 删非激活保持现激活`() {
        val list = listOf(host("a", "a", "http://a"), host("b", "b", "http://b"))
        assertEquals("a", pickActiveAfterDelete(list, "b", "a"))
        assertEquals("ghost", pickActiveAfterDelete(list, "zzz", "ghost"))
    }

    @Test
    fun `pickActiveAfterDelete 删到空回空串`() {
        val list = listOf(host("a", "a", "http://a"))
        assertEquals("", pickActiveAfterDelete(list, "a", "a"))
    }

    // ---------- label / id 去重 ----------

    @Test
    fun `uniqueLabel 同名加序号后缀`() {
        assertEquals("192.168.1.5:6768", uniqueLabel("192.168.1.5:6768", emptyList()))
        assertEquals("192.168.1.5:6768 (2)", uniqueLabel("192.168.1.5:6768", listOf("192.168.1.5:6768")))
        assertEquals(
            "192.168.1.5:6768 (3)",
            uniqueLabel("192.168.1.5:6768", listOf("192.168.1.5:6768", "192.168.1.5:6768 (2)")),
        )
    }

    @Test
    fun `uniqueLabel 空名称兜底为主机`() {
        assertEquals("主机", uniqueLabel("  ", emptyList()))
        assertEquals("主机 (2)", uniqueLabel("", listOf("主机")))
    }

    @Test
    fun `hostIdFor 用地址生成唯一 id`() {
        assertEquals("192.168.1.5-6768", hostIdFor(emptyList(), "http://192.168.1.5:6768"))
        val taken = listOf(host("192.168.1.5-6768", "a", "http://192.168.1.5:6768"))
        assertEquals("192.168.1.5-6768-2", hostIdFor(taken, "http://192.168.1.5:6768"))
        assertEquals("host", hostIdFor(emptyList(), ""))
    }

    // ---------- decode 的逐元素健壮性（r13 复核 P2-8） ----------

    @Test
    fun `decodeHosts 缺右括号时照收所有完整对象`() {
        val raw = "[{\"id\":\"a\",\"label\":\"A\",\"baseUrl\":\"http://a:1\",\"cwd\":\"/w\"}," +
            "{\"id\":\"b\",\"baseUrl\":\"http://b:1\"}"
        assertEquals(
            listOf(host("a", "A", "http://a:1", "/w"), host("b", "", "http://b:1")),
            decodeHosts(raw),
        )
    }

    @Test
    fun `decodeHosts 截断对象只丢自己`() {
        val raw = "[{\"id\":\"a\",\"baseUrl\":\"http://a:1\"},{\"id\":\"b\",\"label\":\"B\""
        assertEquals(listOf(host("a", "", "http://a:1")), decodeHosts(raw))
    }

    @Test
    fun `decodeHosts 非法条目混在好条目里只丢坏的那条`() {
        val raw = "[{\"id\":\"a\",\"baseUrl\":\"http://a:1\"}," +
            "{\"id\":\"\",\"baseUrl\":\"http://bad:1\"}," +
            "{\"label\":\"no-id\"}," +
            "{\"id\":\"c\",\"baseUrl\":\"http://c:1\"}]"
        assertEquals(listOf(host("a", "", "http://a:1"), host("c", "", "http://c:1")), decodeHosts(raw))
    }

    @Test
    fun `decodeHosts 缺左花括号的残片被跳过`() {
        assertEquals(
            listOf(host("a", "", "http://a:1")),
            decodeHosts("[{\"id\":\"a\",\"baseUrl\":\"http://a:1\"}, \"id\":\"b\"]"),
        )
    }

    @Test
    fun `decodeHosts 重复 id 保留先出现的`() {
        val raw = "[{\"id\":\"a\",\"label\":\"first\",\"baseUrl\":\"http://a1\"}," +
            "{\"id\":\"a\",\"label\":\"second\",\"baseUrl\":\"http://a2\"}]"
        assertEquals(listOf(host("a", "first", "http://a1")), decodeHosts(raw))
    }

    @Test
    fun `decodeHosts null 字段的条目按坏元素丢弃`() {
        val raw = "[{\"id\":\"a\",\"label\":null,\"baseUrl\":\"http://a\"}," +
            "{\"id\":\"b\",\"baseUrl\":\"http://b\"}]"
        assertEquals(listOf(host("b", "", "http://b")), decodeHosts(raw))
        assertEquals(emptyList<HostProfile>(), decodeHosts("[{}]"))
        assertEquals(emptyList<HostProfile>(), decodeHosts("[1,2,3]"))
    }

    @Test
    fun `序列化保留 unicode 名称`() {
        val hosts = listOf(host("u", "主机·東京 🚀", "http://u:1", "/home/用户/项目"))
        assertEquals(hosts, decodeHosts(encodeHosts(hosts)))
    }

    // ---------- H-5：坏数据逐元素容忍，不再整表丢弃（r14 lane B） ----------

    @Test
    fun `H5 缺右方括号时三台主机全部留下`() {
        val raw = "[{\"id\":\"a\",\"baseUrl\":\"http://a:1\"}," +
            "{\"id\":\"b\",\"baseUrl\":\"http://b:1\"}," +
            "{\"id\":\"c\",\"baseUrl\":\"http://c:1\"}"
        assertEquals(
            listOf(host("a", "", "http://a:1"), host("b", "", "http://b:1"), host("c", "", "http://c:1")),
            decodeHosts(raw),
        )
    }

    @Test
    fun `H5 中间元素缺左花括号只丢该元素`() {
        val raw = "[{\"id\":\"a\",\"baseUrl\":\"http://a:1\"}," +
            "\"id\":\"bad\",\"baseUrl\":\"http://bad:1\"}," +
            "{\"id\":\"c\",\"baseUrl\":\"http://c:1\"}]"
        assertEquals(listOf(host("a", "", "http://a:1"), host("c", "", "http://c:1")), decodeHosts(raw))
    }

    @Test
    fun `H5 中间元素缺右花括号只丢该元素`() {
        val raw = "[{\"id\":\"a\",\"baseUrl\":\"http://a:1\"}," +
            "{\"id\":\"b\",\"baseUrl\":\"http://b:1\"," +
            "{\"id\":\"c\",\"baseUrl\":\"http://c:1\"}]"
        // b 的 `}` 丢了：只丢 b，a 与 c 照收（c 的 `}`/`]` 都完好）
        assertEquals(listOf(host("a", "", "http://a:1"), host("c", "", "http://c:1")), decodeHosts(raw))
    }

    @Test
    fun `H5 重复 id 保留先出现的且不影响其他元素`() {
        val raw = "[{\"id\":\"a\",\"label\":\"first\",\"baseUrl\":\"http://a1\"}," +
            "{\"id\":\"b\",\"baseUrl\":\"http://b1\"}," +
            "{\"id\":\"a\",\"label\":\"second\",\"baseUrl\":\"http://a2\"}," +
            "{\"id\":\"c\",\"baseUrl\":\"http://c1\"}]"
        assertEquals(
            listOf(host("a", "first", "http://a1"), host("b", "", "http://b1"), host("c", "", "http://c1")),
            decodeHosts(raw),
        )
    }

    @Test
    fun `H5 非数组元素（数字-空对象）混在好元素中间不丢整表`() {
        val raw = "[1, {\"id\":\"a\",\"baseUrl\":\"http://a:1\"}, {}, {\"id\":\"c\",\"baseUrl\":\"http://c:1\"}]"
        assertEquals(listOf(host("a", "", "http://a:1"), host("c", "", "http://c:1")), decodeHosts(raw))
    }

    // ---------- 每主机的地址表（r13 复核 P1-1） ----------

    @Test
    fun `encodeAddresses 与 decodeAddresses 往返`() {
        val addresses = listOf("http://a:6768", "https://pi.tail1234.ts.net", "http://[::1]:6768")
        assertEquals(addresses, decodeAddresses(encodeAddresses(addresses)))
        assertEquals(emptyList<String>(), decodeAddresses(encodeAddresses(emptyList())))
    }

    @Test
    fun `decodeAddresses 坏元素只丢自己，空表与非数组回空`() {
        assertEquals(emptyList<String>(), decodeAddresses(""))
        assertEquals(emptyList<String>(), decodeAddresses(null))
        assertEquals(emptyList<String>(), decodeAddresses("[]"))
        assertEquals(listOf("http://a:1"), decodeAddresses("[1, \"http://a:1\", ]"))
        assertEquals(listOf("http://a:1"), decodeAddresses("[\"http://a:1\""))
    }

    @Test
    fun `planLegacyAddressMigration 只在没有每主机表且有主机时搬`() {
        assertEquals(
            "default" to listOf("http://a:6768"),
            planLegacyAddressMigration(false, "default", listOf("http://a:6768/", "http://a:6768")),
        )
        assertNull(planLegacyAddressMigration(true, "default", listOf("http://a:6768")))
        assertNull(planLegacyAddressMigration(false, "", listOf("http://a:6768")))
        assertNull(planLegacyAddressMigration(false, "default", emptyList()))
        assertNull(planLegacyAddressMigration(false, "default", listOf("  ")))
    }

    // ---------- legacy 主机迁移决策（r13 复核 P2-9） ----------

    @Test
    fun `planLegacyHostMigration 无 legacy 或已有主机时为 null`() {
        assertNull(planLegacyHostMigration(emptyList(), "http://a:6768", "", "", "", "6768"))
        val existing = listOf(host("a", "a", "http://a:1"))
        assertNull(planLegacyHostMigration(existing, "http://legacy:6768", "/w", "tok", "dev", "6768"))
        assertNull(planLegacyHostMigration(emptyList(), "", "/w", "tok", "dev", "6768"))
    }

    @Test
    fun `planLegacyHostMigration 建 default 主机并带上两把凭据`() {
        val plan = planLegacyHostMigration(emptyList(), "192.168.1.5", "/w/./", "tok", "dev", "6768")
        assertNotNull(plan)
        val host = plan!!.host
        assertEquals(DEFAULT_HOST_ID, host.id)
        assertEquals("192.168.1.5:6768", host.label)
        assertEquals("http://192.168.1.5:6768", host.baseUrl)
        assertEquals("/w", host.cwd)
        assertEquals("tok", plan.token)
        assertEquals("dev", plan.deviceToken)
    }

    @Test
    fun `planLegacyHostMigration 迁移落盘后重跑幂等`() {
        val plan = planLegacyHostMigration(emptyList(), "192.168.1.5", "/w", "tok", "", "6768")
        assertNotNull(plan)
        assertNull(planLegacyHostMigration(listOf(plan!!.host), "192.168.1.5", "/w", "tok", "", "6768"))
    }

    @Test
    fun `唯一性：迁移结果与序列化结果都不产生空 id`() {
        val list = migrateHosts(emptyList(), "https://pi.example.com", "", "6768")
        assertTrue(list.all { it.id.isNotBlank() && it.baseUrl.isNotBlank() })
        assertNull(list.firstOrNull { it.label.isBlank() })
    }

    // ---------- 配对目标判定（r13 终验 P2：首连页 claim 在途 + 保存连接） ----------

    @Test
    fun `pairingTargetStillCurrent 有目标主机时只认 id`() {
        assertTrue(pairingTargetStillCurrent("a", "a", "http://a:6768", "http://other:6768"))
        assertFalse(pairingTargetStillCurrent("a", "b", "http://a:6768", "http://a:6768"))
        assertFalse(pairingTargetStillCurrent("a", "", "", "http://a:6768"))
    }

    @Test
    fun `pairingTargetStillCurrent 首连页空白目标只认同地址`() {
        // claim 起手还没有主机（target=""），用户在途点「保存连接」建出同地址 default 主机 → 接受
        assertTrue(pairingTargetStillCurrent("", "default", "http://192.168.1.5:6768", "192.168.1.5:6768"))
        // 建出/切到的是别的地址 → 丢弃（A 的令牌不能写进 B）
        assertFalse(pairingTargetStillCurrent("", "default", "http://192.168.1.9:6768", "192.168.1.5:6768"))
        // 仍然一台主机都没有：交由调用方走建档分支
        assertFalse(pairingTargetStillCurrent("", "", "", "192.168.1.5:6768"))
    }

    @Test
    fun `pairingTargetStillCurrent 忽略末尾斜杠与默认端口口径`() {
        assertTrue(pairingTargetStillCurrent("", "default", "http://192.168.1.5:6768/", "http://192.168.1.5:6768"))
        assertTrue(pairingTargetStillCurrent("", "default", "192.168.1.5:6768", "http://192.168.1.5:6768/"))
    }
}
