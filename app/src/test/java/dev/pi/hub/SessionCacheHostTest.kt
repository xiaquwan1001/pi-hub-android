package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 会话缓存按主机（PLAN host-settings-r1 G8）的纯函数矩阵：[cacheHostDirName] 的目录名口径
 * 与 [planLegacyCacheMigration] 的搬迁决策。两者都不碰 Android（无 Context/File），JVM 直接跑。
 */
class SessionCacheHostTest {

    // ---------- cacheHostDirName：目录名唯一拼法 ----------

    @Test
    fun `cacheHostDirName 合法 id 原样保留`() {
        assertEquals("192.168.1.5-6768", cacheHostDirName("192.168.1.5-6768"))
        assertEquals(DEFAULT_HOST_ID, cacheHostDirName(DEFAULT_HOST_ID))
        // trim 掉首尾空白，别让 `a` 与 ` a ` 变成两个目录
        assertEquals("a", cacheHostDirName("  a  "))
    }

    @Test
    fun `cacheHostDirName 空与纯点回落统一目录`() {
        assertEquals(NO_HOST_CACHE_DIR, cacheHostDirName(""))
        assertEquals(NO_HOST_CACHE_DIR, cacheHostDirName("   "))
        assertEquals(NO_HOST_CACHE_DIR, cacheHostDirName("."))
        assertEquals(NO_HOST_CACHE_DIR, cacheHostDirName(".."))
        assertEquals(NO_HOST_CACHE_DIR, cacheHostDirName("..."))
    }

    @Test
    fun `cacheHostDirName 非法字符映射成下划线且永远是单层名字`() {
        assertEquals("a_b", cacheHostDirName("a/b"))
        assertEquals("a_b_c", cacheHostDirName("a b:c"))
        val name = cacheHostDirName("C:\\hosts\\pi")
        assertEquals("C__hosts_pi", name)
        assertFalse(name.contains('/'))
        assertFalse(name.contains('\\'))
    }

    @Test
    fun `cacheHostDirName 挡住目录穿越`() {
        for (raw in listOf("..", "../etc", "../../sdcard", "a/../../b", "..\\..\\x")) {
            val name = cacheHostDirName(raw)
            assertFalse("$raw → $name 不该含 /", name.contains('/'))
            assertFalse("$raw → $name 不该含 \\", name.contains('\\'))
            assertFalse("$raw 不该映射成 `.`/`..`", name == "." || name == "..")
            assertTrue("$raw 映射结果不该为空", name.isNotBlank())
        }
    }

    // ---------- planLegacyCacheMigration：哪些扁平旧文件该搬 ----------

    @Test
    fun `单主机时把全部旧 json 搬进激活主机目录`() {
        val legacy = listOf("s1.json", "s2.json")
        assertEquals(legacy, planLegacyCacheMigration(legacy, hostCount = 1, activeHostId = "h1"))
        // hostCount = 0（刚建档、activeHost 已指向唯一那台）同样是「归属无歧义」的一台
        assertEquals(listOf("s1.json"), planLegacyCacheMigration(listOf("s1.json"), hostCount = 0, activeHostId = "h1"))
    }

    @Test
    fun `多主机时一律不搬`() {
        val legacy = listOf("s1.json", "s2.json")
        assertEquals(emptyList<String>(), planLegacyCacheMigration(legacy, hostCount = 2, activeHostId = "h1"))
        assertEquals(emptyList<String>(), planLegacyCacheMigration(legacy, hostCount = 7, activeHostId = "h1"))
    }

    @Test
    fun `没有激活主机时不搬`() {
        val legacy = listOf("s1.json")
        assertEquals(emptyList<String>(), planLegacyCacheMigration(legacy, hostCount = 1, activeHostId = ""))
        assertEquals(emptyList<String>(), planLegacyCacheMigration(legacy, hostCount = 1, activeHostId = "   "))
    }

    @Test
    fun `搬完再算一次是空表且跳过非 json 与临时文件`() {
        // 搬完后扁平目录里没有这些文件了 ⇒ 调用方读到空表 ⇒ 幂等
        assertEquals(emptyList<String>(), planLegacyCacheMigration(emptyList(), hostCount = 1, activeHostId = "h1"))
        val dirty = listOf("s1.json", "s2.json.tmp", "notes.txt", "h1", "..")
        assertEquals(listOf("s1.json"), planLegacyCacheMigration(dirty, hostCount = 1, activeHostId = "h1"))
    }
}
