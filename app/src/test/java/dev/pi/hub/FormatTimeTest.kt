package dev.pi.hub

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 会话相对时间与工具耗时的纯函数单测（r9 P1-8 / P1-2）。
 * 口径与网页端一致：`web/app.js` 的 `formatTime`、`web/model.js` 的 `formatDuration`。
 *
 * i18n-r1：时间文案进 [Strings] 表（`time.*`），断言改从表取值；zh-CN 分支与今天逐字一致
 * （字面量钉在 `StringsTest` 的基准回归里，这里同时钉 zh-CN 取值与英文档切换）。
 */
class FormatTimeTest {

    // 固定"现在"，不依赖真实时钟：2026-12-06T12:00:00Z
    private val now = 1_796_558_400_000L

    private fun iso(offsetMs: Long): String =
        java.time.Instant.ofEpochMilli(now - offsetMs).toString()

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
    fun underOneMinuteSaysJustNow() {
        assertEquals(ZH_CN.getValue("time.justNow"), formatTimeRel(iso(0), now))
        assertEquals(ZH_CN.getValue("time.justNow"), formatTimeRel(iso(59_999), now))
        // zh-CN 基准文案与今天逐字一致（表被误改时先红）
        assertEquals("刚刚", formatTimeRel(iso(0), now))
    }

    @Test
    fun minutesAndHoursUseFloor() {
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "time.minutesAgo", "n" to 1),
            formatTimeRel(iso(60_000), now),
        )
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "time.minutesAgo", "n" to 59),
            formatTimeRel(iso(59 * 60_000L + 59_000), now),
        )
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "time.hoursAgo", "n" to 1),
            formatTimeRel(iso(60 * 60_000L), now),
        )
        assertEquals(
            Strings.tAt(LOCALE_MODE_ZH_CN, "time.hoursAgo", "n" to 23),
            formatTimeRel(iso(23 * 3_600_000L + 59 * 60_000L), now),
        )
        assertEquals("1 分钟前", formatTimeRel(iso(60_000), now))
    }

    @Test
    fun englishLocaleProducesEnglishCopy() {
        Strings.setLocale(LOCALE_MODE_EN)
        assertEquals("Just now", formatTimeRel(iso(0), now))
        assertEquals("1 min ago", formatTimeRel(iso(60_000), now))
        assertEquals("59 min ago", formatTimeRel(iso(59 * 60_000L + 59_000), now))
        assertEquals("1 h ago", formatTimeRel(iso(60 * 60_000L), now))
        assertEquals("23 h ago", formatTimeRel(iso(23 * 3_600_000L), now))
        assertEquals(EN.getValue("time.justNow"), formatTimeRel(iso(0), now))
    }

    @Test
    fun olderThanADayFallsBackToDate() {
        val out = formatTimeRel(iso(3 * 86_400_000L), now)
        // 具体日期取决于设备时区，只断言形状 `M/D HH:mm`，不硬编码时区
        assertTrue("unexpected: $out", out.matches(Regex("""\d{1,2}/\d{1,2} \d{2}:\d{2}""")))
    }

    @Test
    fun badInputsAreEmptyNotFabricated() {
        assertEquals("", formatTimeRel(null, now))
        assertEquals("", formatTimeRel("", now))
        assertEquals("", formatTimeRel("not-a-timestamp", now))
    }

    @Test
    fun durationMatchesWebFormatDuration() {
        assertEquals("", formatDurationLabel(null))
        assertEquals("", formatDurationLabel(-1))
        assertEquals("10ms", formatDurationLabel(10))
        assertEquals("45ms", formatDurationLabel(45))
        assertEquals("2.4s", formatDurationLabel(2_400))
        assertEquals("12.3s", formatDurationLabel(12_300))
        assertEquals("1m05s", formatDurationLabel(65_000))
    }
}
