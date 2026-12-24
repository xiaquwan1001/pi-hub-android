package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 平台策略挪出状态层（client-audit 20261224 03-platform-adapt L-A2/L-A3/L-A4）：
 * - [downloadDestination]/[destinationRequiresPicker]：API 28/29 临界（见 `FileDownloadTest`）；
 * - [platformTag]：设备平台串拼装纯函数；
 * - [resolveSystemLocale]：系统语言 → 生效 locale，与 web `platform-locale.js#resolveLocale` 同口径。
 */
class PlatformAdaptPolicyTest {

    @Test
    fun `设备平台串固定为 android 加系统版本`() {
        assertEquals("android 13", platformTag("13"))
        assertEquals("android 15", platformTag("15"))
    }

    @Test
    fun `阴性控制_平台串前缀写错必须与好样本分道`() {
        val good = platformTag("13")
        val bad = "Android ${"13"}" // 坏样本：大写前缀（旧状态层外的误抄会破坏服务端端别识别）
        assertNotEquals(good, bad)
    }

    @Test
    fun `follow 取系统语言列表首项 中文归 zh-CN 其余归 en`() {
        assertEquals("zh-CN", resolveSystemLocale("follow", listOf("zh-CN", "en-US")))
        assertEquals("zh-CN", resolveSystemLocale("follow", listOf("zh", "en-US")))
        assertEquals("en", resolveSystemLocale("follow", listOf("en-US", "zh-CN")))
        assertEquals("en", resolveSystemLocale("follow", listOf("ja-JP")))
        assertEquals("en", resolveSystemLocale("follow", emptyList()))
    }

    @Test
    fun `显式档位压过系统语言`() {
        assertEquals("en", resolveSystemLocale("en", listOf("zh-CN")))
        assertEquals("zh-CN", resolveSystemLocale("zh-CN", listOf("en-US")))
    }

    @Test
    fun `阴性控制_只按整个列表任意位置含 zh 判定的坏样本必须与好样本分道`() {
        val langs = listOf("en-US", "zh-CN")
        val good = resolveSystemLocale("follow", langs)
        val bad = if (langs.any { it.startsWith("zh") }) "zh-CN" else "en" // 坏样本：看整个列表而不是首项
        assertEquals("en", good)
        assertNotEquals("坏样本必须与好样本分道", good, bad)
    }
}
