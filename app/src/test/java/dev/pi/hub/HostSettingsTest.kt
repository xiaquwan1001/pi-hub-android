package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * host-settings-r1 的设置页纯函数矩阵：配对时刻文案（`pairedAtLabel`）与设置首页分类表
 * （`SETTINGS_CATEGORIES`）。两者都是 `Settings.kt` 的顶层声明，不碰 Android / Compose 上下文，
 * 所以能直接在 JVM 单测里锁形状 —— 与 `check-ui.sh` #59 的静态判据互补（那边判「谁调谁」，
 * 这边判「值本身对不对」，例如时区、零填充、分类条数与顺序）。
 */
class HostSettingsTest {

    private val fmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val zone: ZoneId = ZoneId.systemDefault()

    private fun msOf(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun parseBack(label: String): Long =
        LocalDateTime.parse(label, fmt).atZone(zone).toInstant().toEpochMilli()

    // ---------- pairedAtLabel：主机详情页「已配对 <时间>」的后半截 ----------

    @Test
    fun `pairedAtLabel 按本机时区格式化为 yyyy-MM-dd HH-mm`() {
        val label = pairedAtLabel(msOf(2026, 12, 12, 10, 4))
        assertEquals("2026-12-12 10:04", label)
        assertEquals(16, label.length)
    }

    @Test
    fun `pairedAtLabel 月日时分都零填充`() {
        assertEquals("2026-01-02 03:04", pairedAtLabel(msOf(2026, 1, 2, 3, 4)))
        assertEquals("2026-11-30 23:59", pairedAtLabel(msOf(2026, 11, 30, 23, 59)))
    }

    @Test
    fun `pairedAtLabel 能反解回同一分钟 不猜服务端时区`() {
        val onTheMinute = msOf(2026, 12, 12, 10, 4)
        assertEquals(onTheMinute, parseBack(pairedAtLabel(onTheMinute)))
        // 秒与毫秒在展示上被截掉，但不能把分钟带偏（+42s+987ms 仍落在 07:09）
        val withSeconds = msOf(2026, 3, 5, 7, 9) + 42_000L + 987L
        assertEquals("2026-03-05 07:09", pairedAtLabel(withSeconds))
    }

    @Test
    fun `pairedAtLabel 的 0 不产出未配对文案 未配对的判定由调用点的 pairedAt 大于 0 分流`() {
        // 展示规则在 HostSettingsPage：`if (detail.pairedAt > 0) "已配对 …" else "未配对"`。
        // 这里钉住另一半：本函数从不返回「未配对」，也不是空串，0 只是 epoch 的正常格式化。
        assertEquals(0L, parseBack(pairedAtLabel(0L)))
        assertNotEquals("未配对", pairedAtLabel(0L))
        assertTrue(pairedAtLabel(0L).isNotEmpty())
    }

    // ---------- SETTINGS_CATEGORIES：设置首页五分类 ----------

    @Test
    fun `SETTINGS_CATEGORIES 恰五项且顺序是从连上到看更新`() {
        // 设置页改版：旧全局「插件」分类并入主机详情的插件管理；模型网关从主机详情独立成「模型网关」分类。
        // 五类顺序固定：connection → display → data → gateway → about。
        assertEquals(5, SETTINGS_CATEGORIES.size)
        assertEquals(
            listOf(
                SETTINGS_SECTION_CONNECTION,
                SETTINGS_SECTION_DISPLAY,
                SETTINGS_SECTION_DATA,
                SETTINGS_SECTION_GATEWAY,
                SETTINGS_SECTION_ABOUT,
            ),
            SETTINGS_CATEGORIES.map { it.id },
        )
        // i18n-r1：分类标题/副标题是 Strings 键，zh-CN 取值与今天逐字一致。
        assertEquals("连接与配对", ZH_CN.getValue(SETTINGS_CATEGORIES.first().titleKey))
        assertEquals("模型网关", ZH_CN.getValue("settings.category.gateway"))
        assertEquals("当前主机的模型与网关配置", ZH_CN.getValue("settings.category.gateway.subtitle"))
        assertEquals("关于与教程", ZH_CN.getValue(SETTINGS_CATEGORIES.last().titleKey))
    }

    @Test
    fun `SETTINGS_CATEGORIES 的 id 与标题都唯一`() {
        val ids = SETTINGS_CATEGORIES.map { it.id }
        val titles = SETTINGS_CATEGORIES.map { ZH_CN.getValue(it.titleKey) }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(titles.size, titles.toSet().size)
    }

    @Test
    fun `SETTINGS_CATEGORIES 没有独立服务器运维分类 运维并入主机详情`() {
        val banned = "服务器运维"
        assertTrue(SETTINGS_CATEGORIES.none { ZH_CN.getValue(it.titleKey).contains(banned) })
        assertTrue(SETTINGS_CATEGORIES.none { ZH_CN.getValue(it.subtitleKey).contains(banned) })
        // 反锚义：gate B1 / check-ui #59 用的是这个子串，副标题里也不能再出现它。
        assertEquals(
            "主机 / 地址 / 配对 / 令牌 / 重启与更新",
            ZH_CN.getValue(SETTINGS_CATEGORIES.first().subtitleKey),
        )
        assertTrue(SETTINGS_CATEGORIES.all { it.id.isNotBlank() })
        assertTrue(SETTINGS_CATEGORIES.all { ZH_CN.getValue(it.titleKey).isNotBlank() })
        assertTrue(SETTINGS_CATEGORIES.all { ZH_CN.getValue(it.subtitleKey).isNotBlank() })
    }

    // ---------- tlsFingerprintLabel：主机详情「证书指纹」那一行（tls-pinning-r2 #68） ----------

    @Test
    fun `没存指纹时提示自签主机必填`() {
        assertEquals("未设置（https 自签主机必须填）", tlsFingerprintLabel(""))
        assertEquals("未设置（https 自签主机必须填）", tlsFingerprintLabel("   "))
    }

    @Test
    fun `存了指纹时显示原值并注明已生效`() {
        val saved = "00:01:02:03:04:05:06:07:08:09:0A:0B:0C:0D:0E:0F:" +
            "10:11:12:13:14:15:16:17:18:19:1A:1B:1C:1D:1E:1F"
        assertEquals("已保存：$saved（已生效）", tlsFingerprintLabel(saved))
        // 前后空格不影响原值展示（写盘口也会 trim）。
        assertEquals("已保存：$saved（已生效）", tlsFingerprintLabel(" $saved "))
    }
}
