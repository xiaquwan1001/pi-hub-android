package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r13-fixups R13-1/R13-2 的键名生成矩阵（`PrefsKeys`）：身份三键与主令牌按主机分键、
 * 无主机时退回 legacy 键、以及「本主机的键为空**且只有一台主机**才回落 legacy」这条只读回落的判定。
 * 不碰 Android / SharedPreferences（纯函数）。
 */
class PrefsKeyTest {

    // ---------- scoped：有主机 ----------

    @Test
    fun `有主机时身份三键与主令牌都带主机后缀`() {
        for (base in listOf("deviceId", "deviceName", "pairedAt", "token")) {
            assertEquals("$base.host-1", PrefsKeys.scoped(base, "host-1"))
        }
    }

    @Test
    fun `scoped 键形与 r13 已有的 token-id deviceToken-id 同形`() {
        // 同一台主机的四把键只是前缀不同：切主机 = 换整套凭据与身份，不会串台。
        assertEquals("token.default", PrefsKeys.scoped("token", "default"))
        assertEquals("deviceId.default", PrefsKeys.scoped("deviceId", "default"))
        assertEquals("deviceName.default", PrefsKeys.scoped("deviceName", "default"))
        assertEquals("pairedAt.default", PrefsKeys.scoped("pairedAt", "default"))
    }

    @Test
    fun `四个身份键与 token deviceToken 同形`() {
        // saveHostPairing / clearHostPairing 也走 PrefsKeys.scoped：五把键只差前缀，切主机 = 换整套凭据。
        val keys = listOf("deviceId", "deviceName", "pairedAt", "deviceToken", "token")
            .associateWith { PrefsKeys.scoped(it, "host-1") }
        for ((base, key) in keys) assertEquals("$base.host-1", key)
        assertEquals(
            keys.getValue("token").removePrefix("token."),
            keys.getValue("deviceToken").removePrefix("deviceToken."),
        )
    }

    // ---------- scoped：无主机 ----------

    @Test
    fun `没有主机时 scoped 就是 legacy 键本身`() {
        assertEquals("deviceId", PrefsKeys.scoped("deviceId", null))
        assertEquals("deviceName", PrefsKeys.scoped("deviceName", null))
        assertEquals("pairedAt", PrefsKeys.scoped("pairedAt", null))
        assertEquals("token", PrefsKeys.scoped("token", null))
    }

    @Test
    fun `空 hostId 与 null 等价（退到 legacy 键，不产生点号结尾的怪键）`() {
        assertEquals("deviceId", PrefsKeys.scoped("deviceId", ""))
        assertEquals("deviceId", PrefsKeys.scoped("deviceId", "   "))
        assertEquals(PrefsKeys.scoped("pairedAt", null), PrefsKeys.scoped("pairedAt", ""))
        assertFalse(PrefsKeys.scoped("deviceId", "").endsWith("."))
    }

    @Test
    fun `scoped 键与 legacy 键永远不同名（否则 legacy 回落读的就是刚写的那个键）`() {
        for (base in listOf("deviceId", "deviceName", "pairedAt", "token")) {
            assertNotEquals(base, PrefsKeys.scoped(base, "default"))
        }
    }

    // ---------- shouldReadLegacy：只读回落判定 ----------

    @Test
    fun `单主机且本主机的键为空时回落读 legacy`() {
        assertTrue(PrefsKeys.shouldReadLegacy("host-1", scopedValueIsEmpty = true, hostCount = 1))
        assertTrue(PrefsKeys.shouldReadLegacy("default", scopedValueIsEmpty = true, hostCount = 1))
    }

    @Test
    fun `有主机且本主机的键有值时不回落（新值优先于旧安装的全局值）`() {
        assertFalse(PrefsKeys.shouldReadLegacy("host-1", scopedValueIsEmpty = false, hostCount = 1))
        assertFalse(PrefsKeys.shouldReadLegacy("host-1", scopedValueIsEmpty = false, hostCount = 2))
    }

    @Test
    fun `多主机时本机键为空也不回落（否则新加的 B 会显示 A 的 legacy 配对时间）`() {
        // R13-1 复核 P1：旧安装的 legacy 值属于单主机时代那台，hosts.size>1 时读它就是串台。
        assertFalse(PrefsKeys.shouldReadLegacy("host-b", scopedValueIsEmpty = true, hostCount = 2))
        assertFalse(PrefsKeys.shouldReadLegacy("host-b", scopedValueIsEmpty = true, hostCount = 3))
        assertFalse(PrefsKeys.shouldReadLegacy("host-b", scopedValueIsEmpty = false, hostCount = 2))
    }

    @Test
    fun `没有主机时永不回落（那时 scoped 键就是 legacy 键，再回落等于读两遍）`() {
        assertFalse(PrefsKeys.shouldReadLegacy(null, scopedValueIsEmpty = true, hostCount = 0))
        assertFalse(PrefsKeys.shouldReadLegacy("", scopedValueIsEmpty = true, hostCount = 0))
        assertFalse(PrefsKeys.shouldReadLegacy(null, scopedValueIsEmpty = false, hostCount = 0))
    }

    // ---------- shouldMigrateLegacy：legacy → 首个主机的一次性迁移（dispatch-r11 H1 复核 P1） ----------

    @Test
    fun `首个主机、本机键缺失、legacy 有值时才迁移`() {
        assertTrue(
            PrefsKeys.shouldMigrateLegacy("host-a", isFirstHost = true, scopedKeyExists = false, legacyKeyExists = true),
        )
    }

    @Test
    fun `非首个主机不迁移（legacy 属于最早那台，别给后加的主机一份旧数据）`() {
        assertFalse(
            PrefsKeys.shouldMigrateLegacy("host-b", isFirstHost = false, scopedKeyExists = false, legacyKeyExists = true),
        )
    }

    @Test
    fun `本机键已存在就不迁移（哪怕值是空串或空集——用户删光后不许让 legacy 复活）`() {
        assertFalse(
            PrefsKeys.shouldMigrateLegacy("host-a", isFirstHost = true, scopedKeyExists = true, legacyKeyExists = true),
        )
    }

    @Test
    fun `legacy 不存在或没有主机时不迁移（迁移是幂等拷贝，不是凭空造键）`() {
        assertFalse(
            PrefsKeys.shouldMigrateLegacy("host-a", isFirstHost = true, scopedKeyExists = false, legacyKeyExists = false),
        )
        assertFalse(
            PrefsKeys.shouldMigrateLegacy(null, isFirstHost = false, scopedKeyExists = false, legacyKeyExists = true),
        )
    }
}
