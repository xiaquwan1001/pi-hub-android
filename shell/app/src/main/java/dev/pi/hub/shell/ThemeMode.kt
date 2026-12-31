package dev.pi.hub.shell

/**
 * Web 主题模式 → 壳侧系统栏/窗口底色解析（纯函数，JVM 单测覆盖）：
 * - Web 显式 light/dark 覆盖系统 uiMode；
 * - auto/空/未知值回退系统 uiMode（冷启尚未收到 Web 主题时 webTheme=null，同样跟随系统）。
 */
internal fun normalizeWebTheme(mode: String?): String? = when (mode) {
    "light" -> "light"
    "dark" -> "dark"
    else -> null
}

/** 实际生效夜间态：显式 Web 主题优先，其余跟随系统 uiMode。 */
internal fun resolveNightMode(webTheme: String?, systemNight: Boolean): Boolean = when (webTheme) {
    "dark" -> true
    "light" -> false
    else -> systemNight
}
