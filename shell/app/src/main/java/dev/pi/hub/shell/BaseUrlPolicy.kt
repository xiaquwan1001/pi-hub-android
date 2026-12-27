package dev.pi.hub.shell

import java.net.URI
import java.util.Locale

/**
 * 薄壳启动基础地址策略（纯函数，JVM 单测覆盖）：
 * - 首次安装不再硬编码回环默认值，用户必须配置主机地址（或由 intent extra `shell.baseUrl` 注入）；
 * - 省略协议时按 http 补齐；只接受 http/https 且带 host 的地址；
 * - 拒绝畸形 URL / 凭据 userinfo，避免把非法串存进 prefs 后每次启动都白屏。
 */
internal fun normalizeBaseUrl(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val text = if (trimmed.contains("://")) trimmed else "http://$trimmed"
    val uri = runCatching { URI(text) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    if (scheme != "http" && scheme != "https") return null
    if (uri.host.isNullOrBlank()) return null
    if (uri.userInfo != null) return null
    if (uri.port > 65535) return null
    if (text.any { it.isWhitespace() }) return null
    return text
}
