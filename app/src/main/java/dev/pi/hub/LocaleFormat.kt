package dev.pi.hub

import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 安卓侧 locale 格式化（纯函数，JVM 可单测）：数字 / 小数 / 百分比 / 金额 / 文件大小 / 日期时刻拆件 /
 * 相对时间分档。与网页 `pi-hub-web/locale-format.js` **同名同口径**（suite-decouple-ui-i18n-r1 G3）：
 * 排版按 locale 走（`zh-CN` / `en`），数值算式与旧实现一致（`99.0%`、`100.0`、`2.0 KB` 不漂）。
 *
 * 本文件只放纯函数：不读全局 locale 以外的东西；`locale` 参数缺省取 [Strings.locale]，
 * 显式传入时可按指定 locale 计算（单测/导出用）。
 */

/** 支持的 locale 标记（与 web `LOCALE_TAGS` 一致；未知/空值退回 `zh-CN` 基准）。 */
internal val LOCALE_TAGS = listOf(LOCALE_MODE_ZH_CN, LOCALE_MODE_EN)

/** 任意语言标记 → 本模块认识的 locale：`zh*` → `zh-CN`，其余 → `en`；空值 → `zh-CN`。 */
internal fun localeTagOf(locale: String?): String {
    val raw = locale?.trim()?.lowercase().orEmpty()
    if (raw.isEmpty()) return LOCALE_MODE_ZH_CN
    if (raw == "zh" || raw.startsWith("zh-") || raw.startsWith("zh_")) return LOCALE_MODE_ZH_CN
    return LOCALE_MODE_EN
}

private fun javaLocale(locale: String): Locale = Locale.forLanguageTag(localeTagOf(locale))

/**
 * 固定小数位的十进制数字（locale 决定小数点/千分位）。非法值（null/NaN/Infinity）返回 ""。
 * 与 web `formatDecimal(value, digits, locale)` 同口径。
 */
internal fun formatDecimal(value: Double?, digits: Int = 0, locale: String = Strings.locale): String {
    val n = value ?: return ""
    if (n.isNaN() || n.isInfinite()) return ""
    val min = digits.coerceAtLeast(0)
    val fmt = NumberFormat.getNumberInstance(javaLocale(locale))
    // JS `Intl.NumberFormat` 默认 roundingMode=halfExpand（正数等价 HALF_UP）：显式对齐，
    // 否则 Java 默认 HALF_EVEN 会在 1.25/2.5 这类边界上给出不同文本（跨端夹具 locale-format-* 钉住）。
    fmt.roundingMode = RoundingMode.HALF_UP
    fmt.minimumFractionDigits = min
    fmt.maximumFractionDigits = min
    return fmt.format(n)
}

/** 整数（带千分位）。非法值返回 ""。与 web `formatNumber(value, locale)` 同口径。 */
internal fun formatNumber(value: Long?, locale: String = Strings.locale): String {
    val n = value ?: return ""
    val fmt = NumberFormat.getIntegerInstance(javaLocale(locale))
    fmt.maximumFractionDigits = 0
    return fmt.format(n)
}

/** 比例（0.982）→ 百分比文本（`98.2%`）。非法值返回 ""。与 web `formatPercent` 同口径。 */
internal fun formatPercent(ratio: Double?, digits: Int = 1, locale: String = Strings.locale): String {
    val n = ratio ?: return ""
    if (n.isNaN() || n.isInfinite()) return ""
    return formatDecimal(n * 100, digits, locale) + "%"
}

/** 金额（`$1.235`）。非法值返回 ""。与 web `formatCost` 同口径。 */
internal fun formatCost(amount: Double?, digits: Int = 3, locale: String = Strings.locale): String {
    val n = amount ?: return ""
    if (n.isNaN() || n.isInfinite()) return ""
    return "$" + formatDecimal(n, digits, locale)
}

/**
 * 文件大小：B / KB / MB / GB / TB（1 KB 以下按整数 B；10 以下保留一位小数，其余取整）。
 * null / 负数返回 ""。与 web `formatFileSize(bytes, locale)` 同口径。
 */
internal fun formatFileSizeLocale(bytes: Long?, locale: String = Strings.locale): String {
    val n = bytes ?: return ""
    if (n < 0) return ""
    if (n < 1024) return formatDecimal(n.toDouble(), 0, locale) + " B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = n.toDouble() / 1024.0
    var i = 0
    while (value >= 1024.0 && i < units.size - 1) {
        value /= 1024.0
        i++
    }
    val text = if (value < 10.0) formatDecimal(value, 1, locale) else formatDecimal(Math.round(value).toDouble(), 0, locale)
    return "$text ${units[i]}"
}

/** 日期时刻拆件（喂 `time.dateFormat` 这类整句模板）：`{ month, day, time }`。 */
internal data class DateParts(val month: String, val day: String, val time: String)

/**
 * 日期时刻拆件（与 web `formatDateParts(input, locale)` 同口径）：
 * `zh-CN` 24 小时制 `HH:MM`；`en` 12 小时制（`2:05 PM`，`Locale.US` 的 AM/PM）。
 * [zone] 由调用方决定（缺省系统时区；单测传固定时区，不硬编码设备时区）。
 */
internal fun formatDateParts(
    epochMs: Long,
    locale: String = Strings.locale,
    zone: ZoneId = ZoneId.systemDefault(),
): DateParts {
    val tag = localeTagOf(locale)
    val zdt = Instant.ofEpochMilli(epochMs).atZone(zone)
    val month = formatNumber(zdt.monthValue.toLong(), tag)
    val day = formatNumber(zdt.dayOfMonth.toLong(), tag)
    val time = if (tag == LOCALE_MODE_ZH_CN) {
        String.format(Locale.US, "%02d:%02d", zdt.hour, zdt.minute)
    } else {
        zdt.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
    }
    return DateParts(month = month, day = day, time = time)
}

/** 相对时间分档阈值（ms）：与 web `RELATIVE_SLOTS` 逐值一致。 */
internal const val RELATIVE_JUST_NOW_MAX_MS = 60_000L
internal const val RELATIVE_MINUTES_MAX_MS = 3_600_000L
internal const val RELATIVE_HOURS_MAX_MS = 86_400_000L

/** 相对时间分档结果：[slot] ∈ `justNow` / `minutes` / `hours` / `date`；[n] 仅 minutes/hours 有意义。 */
internal data class RelativeSlot(val slot: String, val n: Int)

/**
 * 距今 [deltaMs]（= now - ts，正数 = 过去）落在哪一档；文案由调用方按 locale 查表。
 * 与 web `relativeTimeSlot(deltaMs)` 逐档一致（含非正数/非有限值 → `justNow`）。
 */
internal fun relativeTimeSlot(deltaMs: Long): RelativeSlot = when {
    deltaMs < RELATIVE_JUST_NOW_MAX_MS -> RelativeSlot("justNow", 0)
    deltaMs < RELATIVE_MINUTES_MAX_MS -> RelativeSlot("minutes", (deltaMs / 60_000L).toInt())
    deltaMs < RELATIVE_HOURS_MAX_MS -> RelativeSlot("hours", (deltaMs / 3_600_000L).toInt())
    else -> RelativeSlot("date", 0)
}
