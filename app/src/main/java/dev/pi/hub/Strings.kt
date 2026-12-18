package dev.pi.hub

/**
 * 文案表运行时（i18n-r1 §6）：键表是两端手写的 [ZH_CN] / [EN]（同目录两个文件），这里只做
 * 档位归一 / locale 解析 / 查表回退 / `{name}` 占位符替换。
 *
 * - 档位 `follow` / `zh-CN` / `en`，默认 `follow`；`follow` 取系统语言首个 `zh*` → `zh-CN`，其余 → `en`。
 * - 缺键回退链：当前 locale 表 → [ZH_CN] 基准表 → 返回 key 本身并记入 [missing]。
 * - 占位符 `{name}`（两端同语法）：`Strings.t("time.minutesAgo", "n" to 3)`。
 * - `zh-CN` 基准表与今天的已验收中文逐字一致：切到 zh-CN 时画面零变化。
 */
object Strings {
    /** 当前生效 locale（`zh-CN` / `en`）；非组合期代码（ViewModel/纯函数）读它。 */
    @Volatile
    var locale: String = LOCALE_MODE_ZH_CN
        private set

    /** 查不到的键（诊断/单测用；`tOr` 走兜底不记账）。 */
    val missing: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet())

    /** 档位归一：只认 `follow` / `zh-CN` / `en`，坏值/缺省一律回落 `follow`（默认档）。 */
    fun normalizeLocaleMode(raw: String?): String {
        val v = raw?.trim()?.lowercase().orEmpty()
        return when (v) {
            "zh-cn", "zh_cn", "zh" -> LOCALE_MODE_ZH_CN
            "en" -> LOCALE_MODE_EN
            else -> LOCALE_MODE_FOLLOW
        }
    }

    /**
     * 档位 + 系统语言 → 生效 locale（`zh-CN` | `en`）。
     * `follow`：系统语言列表（首个标签，逗号/分号分隔）以 `zh` 开头 → `zh-CN`，其余 → `en`。
     */
    fun resolveLocale(mode: String, systemLanguage: String?): String =
        when (normalizeLocaleMode(mode)) {
            LOCALE_MODE_ZH_CN -> LOCALE_MODE_ZH_CN
            LOCALE_MODE_EN -> LOCALE_MODE_EN
            else -> {
                val first = systemLanguage.orEmpty().split(',', ';').firstOrNull()?.trim().orEmpty()
                if (first.startsWith("zh", ignoreCase = true)) LOCALE_MODE_ZH_CN else LOCALE_MODE_EN
            }
        }

    /** 设当前生效 locale（调用方传 [resolveLocale] 的结果；未知值回落基准 `zh-CN`）。 */
    fun setLocale(locale: String) {
        this.locale = if (normalizeLocaleMode(locale) == LOCALE_MODE_EN) LOCALE_MODE_EN else LOCALE_MODE_ZH_CN
    }

    private fun table(locale: String): Map<String, String> =
        if (normalizeLocaleMode(locale) == LOCALE_MODE_EN) EN else ZH_CN

    /** 在指定 locale 下取文案：组合期由 AppRoot 通过 `LocalStrings` 传当前 locale（不读全局）。 */
    fun tAt(locale: String, key: String, vararg args: Pair<String, Any?>): String {
        val raw = table(locale)[key] ?: ZH_CN[key]
        if (raw == null) {
            missing.add(key)
            return key
        }
        return format(raw, args)
    }

    /** 当前（全局）locale 下取文案；缺键 → `zh-CN` 基准 → key 本身 + [missing]。 */
    fun t(key: String, vararg args: Pair<String, Any?>): String = tAt(locale, key, *args)

    /** 缺键时用 [fallback]（服务端 `err.message` 直出兜底）；兜底分支不记入 [missing]。 */
    fun tOr(key: String, fallback: String, vararg args: Pair<String, Any?>): String {
        val raw = table(locale)[key] ?: ZH_CN[key] ?: return format(fallback, args)
        return format(raw, args)
    }

    /**
     * 错误码 → 文案：表里有 `error.<code>` 就本地化，否则退回服务端原串（[tOr] 语义）。
     * 服务端 `err.message` 仍保留（首期不改服务端 message），未知 code 至少外壳不丢信息。
     */
    fun errorText(code: String?, message: String?, vararg args: Pair<String, Any?>): String {
        val fallback = message?.takeIf { it.isNotBlank() } ?: t("error.client.unknown")
        val c = code?.trim().orEmpty()
        return if (c.isEmpty()) fallback else tOr("error.$c", fallback, *args)
    }

    /** `{name}` 占位符替换；没给对应参数的占位符原样留着（漏传一眼可见）。 */
    internal fun format(template: String, args: Array<out Pair<String, Any?>>): String {
        if (args.isEmpty() || '{' !in template) return template
        var out = template
        for ((name, value) in args) {
            out = out.replace("{$name}", value?.toString() ?: "")
        }
        return out
    }
}
