package dev.pi.hub.shell

import java.net.URI
import java.util.Locale

/**
 * 薄壳启动基础地址策略（纯函数，JVM 单测覆盖）：
 * - 首次安装不再硬编码回环默认值，用户必须配置主机地址（或由 intent extra `shell.baseUrl` 注入）；
 * - 省略协议时按 http 补齐；只接受 http/https 且带 host 的地址；
 * - 无端口的 http 地址补默认端口 6768（与旧端 withDefaultPort 同口径，服务端默认端口）；
 *   https 不带端口就是 443（Funnel/反代），不得强行补 6768；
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
    if (scheme == "http" && uri.port == -1) {
        val authority = uri.rawAuthority ?: return null
        val path = uri.rawPath.orEmpty()
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        val fragment = uri.rawFragment?.let { "#$it" }.orEmpty()
        return "http://$authority:$DEFAULT_HUB_PORT$path$query$fragment"
    }
    return text
}

internal const val DEFAULT_HUB_PORT = 6768
