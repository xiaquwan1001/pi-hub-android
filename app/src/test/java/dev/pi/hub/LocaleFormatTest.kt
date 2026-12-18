package dev.pi.hub

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import java.time.ZoneOffset

/**
 * locale 格式化纯函数单测（suite-decouple-ui-i18n-r1 G3 `I18NA2`）：数字 / 小数 / 百分比 / 金额 /
 * 文件大小 / 日期时刻拆件 / 相对时间分档，口径与网页 `pi-hub-web/locale-format.js` 一致。
 * 每个函数都带阴控（写死中文/忽略 locale 的假实现必红）。
 */
class LocaleFormatTest {

    @Before
    fun setUp() {
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        Strings.missing.clear()
    }

    @After
    fun tearDown() {
        Strings.setLocale(LOCALE_MODE_ZH_CN)
        Strings.missing.clear()
    }

    @Test
    fun `localeTagOf 归一 zh 与 en`() {
        assertEquals(LOCALE_MODE_ZH_CN, localeTagOf(null))
        assertEquals(LOCALE_MODE_ZH_CN, localeTagOf(""))
        assertEquals(LOCALE_MODE_ZH_CN, localeTagOf("zh"))
        assertEquals(LOCALE_MODE_ZH_CN, localeTagOf("zh-Hant-TW"))
        assertEquals(LOCALE_MODE_EN, localeTagOf("en"))
        assertEquals(LOCALE_MODE_EN, localeTagOf("en-US"))
        assertEquals(LOCALE_MODE_EN, localeTagOf("ja"))
        assertEquals(listOf("zh-CN", "en"), LOCALE_TAGS)
    }

    @Test
    fun `formatNumber 带千分位`() {
        assertEquals("1,234,567", formatNumber(1_234_567L, "zh-CN"))
        assertEquals("1,234,567", formatNumber(1_234_567L, "en"))
        assertEquals("0", formatNumber(0L))
        assertEquals("", formatNumber(null))
        // 阴控：忽略 locale/千分位的实现（直接 toString）必红
        assertNotEquals("1234567", formatNumber(1_234_567L, "en"))
    }

    @Test
    fun `formatDecimal 固定小数位`() {
        assertEquals("99.0", formatDecimal(98.98, 1, "zh-CN"))
        assertEquals("1,234.50", formatDecimal(1234.5, 2, "en"))
        assertEquals("2", formatDecimal(2.4, 0, "zh-CN"))
        assertEquals("", formatDecimal(null, 1))
        assertEquals("", formatDecimal(Double.NaN, 1))
        assertEquals("", formatDecimal(Double.POSITIVE_INFINITY, 1))
        // 阴控：小数位被忽略（无 digits 生效）时 "99.0" 会变成 "99"
        assertNotEquals("99", formatDecimal(98.98, 1, "en"))
    }

    @Test
    fun `formatPercent 与 formatCost`() {
        assertEquals("99.0%", formatPercent(0.99, 1, "zh-CN"))
        assertEquals("99.0%", formatPercent(0.99, 1, "en"))
        assertEquals("12.5%", formatPercent(0.125))
        assertEquals("", formatPercent(null))
        assertEquals("$1.235", formatCost(1.23456, 3, "en"))
        assertEquals("$2.50", formatCost(2.5, 2, "zh-CN"))
        assertEquals("", formatCost(null))
        // 阴控：百分比忘乘 100 的实现会得到 "1.0%"（不等于 99.0%）
        assertNotEquals("1.0%", formatPercent(0.99, 1, "zh-CN"))
    }

    @Test
    fun `formatFileSize 与 web 口径逐档一致`() {
        assertEquals("0 B", formatFileSizeLocale(0L, "zh-CN"))
        assertEquals("512 B", formatFileSizeLocale(512L, "en"))
        assertEquals("1,023 B", formatFileSizeLocale(1023L, "zh-CN"))
        assertEquals("1.0 KB", formatFileSizeLocale(1024L, "zh-CN"))
        assertEquals("1.5 KB", formatFileSizeLocale(1536L, "en"))
        assertEquals("2.0 MB", formatFileSizeLocale(2L * 1024 * 1024, "zh-CN"))
        // 10 及以上取整（与 web `value < 10 ? toFixed(1) : round` 一致）
        assertEquals("10 KB", formatFileSizeLocale(10L * 1024, "zh-CN"))
        assertEquals("1.0 GB", formatFileSizeLocale(1024L * 1024 * 1024, "en"))
        assertEquals("", formatFileSizeLocale(null))
        assertEquals("", formatFileSizeLocale(-1L))
        // 阴控：旧口径「永远 %.1f」会把 10 KB 写成 "10.0 KB"
        assertNotEquals("10.0 KB", formatFileSizeLocale(10L * 1024, "zh-CN"))
    }

    @Test
    fun `formatFileSize 委托 locale 格式化`() {
        assertEquals("1.5 KB", formatFileSize(1536L))
        assertEquals("2.0 MB", formatFileSize(2L * 1024 * 1024))
        assertEquals("0 B", formatFileSize(0L))
    }

    @Test
    fun `formatDateParts 双 locale 拆件`() {
        // 固定 UTC 时区，不依赖设备时区：2026-12-06T12:05:00Z
        val ts = java.time.Instant.parse("2026-12-06T12:05:00Z").toEpochMilli()
        val zh = formatDateParts(ts, "zh-CN", ZoneOffset.UTC)
        assertEquals("12", zh.month)
        assertEquals("6", zh.day)
        assertEquals("12:05", zh.time)
        val en = formatDateParts(ts, "en", ZoneOffset.UTC)
        assertEquals("12", en.month)
        assertEquals("6", en.day)
        assertEquals("12:05 PM", en.time)
        // 阴控：忽略 locale（两档都返回 24 小时制）时 en 不会带 PM
        assertNotEquals(zh.time, en.time)
    }

    @Test
    fun `relativeTimeSlot 阈值与 web RELATIVE_SLOTS 逐档一致`() {
        assertEquals("justNow", relativeTimeSlot(0).slot)
        assertEquals("justNow", relativeTimeSlot(59_999).slot)
        assertEquals("justNow", relativeTimeSlot(-5_000).slot)
        val m1 = relativeTimeSlot(60_000)
        assertEquals("minutes", m1.slot)
        assertEquals(1, m1.n)
        val m59 = relativeTimeSlot(59 * 60_000L + 59_000)
        assertEquals("minutes", m59.slot)
        assertEquals(59, m59.n)
        val h1 = relativeTimeSlot(3_600_000)
        assertEquals("hours", h1.slot)
        assertEquals(1, h1.n)
        val h23 = relativeTimeSlot(23 * 3_600_000L + 59 * 60_000L)
        assertEquals("hours", h23.slot)
        assertEquals(23, h23.n)
        assertEquals("date", relativeTimeSlot(86_400_000).slot)
        // 阴控：把 24h 当 hours 的实现会把 86_400_000 判成 hours
        assertNotEquals("hours", relativeTimeSlot(86_400_000).slot)
    }

    @Test
    fun `formatTimeRelMs 日期档走 time_dateFormat 模板（zh-CN）`() {
        // 24h 前 + 1ms ⇒ 日期档；时区相关，只断言形状 `M/D HH:mm`
        val now = 1_796_558_400_000L
        val out = formatTimeRelMs(now - 3 * 86_400_000L, now)
        assertEquals(Regex("""\d{1,2}/\d{1,2} \d{2}:\d{2}""").matches(out), true)
        // zh-CN 24 小时制（不会有 AM/PM），en 12 小时制带 AM/PM（阴控：写死 24h 时 en 不会带 AM/PM）
        Strings.setLocale(LOCALE_MODE_EN)
        val en = formatTimeRelMs(now - 3 * 86_400_000L, now)
        assertNotEquals(Regex("""\d{1,2}/\d{1,2} \d{2}:\d{2}""").matches(en), true)
    }
}
