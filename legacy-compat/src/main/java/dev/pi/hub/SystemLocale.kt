package dev.pi.hub

import android.content.Context

/**
 * 系统语言适配（client-audit 20261224 03-platform-adapt L-A4）：
 * 「跟随系统」时的语言读取只在这里；口径对齐 web `platform-locale.js#systemLanguages/resolveLocale`
 * （取系统语言列表首项，`zh*` → zh-CN，其余 → en）。
 */

/** 系统语言列表（BCP-47 标签，首项为主；空/缺省 → 空列表）。 */
internal fun systemLanguageTags(context: Context): List<String> =
    context.resources.configuration.locales.toLanguageTags()
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

/** 档位 + 系统语言列表 → 生效 locale（纯函数，JVM 单测 `PlatformAdaptPolicyTest`；与 web 同口径）。 */
internal fun resolveSystemLocale(mode: String, systemLanguages: List<String>): String =
    Strings.resolveLocale(mode, systemLanguages.firstOrNull().orEmpty())
