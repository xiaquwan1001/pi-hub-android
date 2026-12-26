package dev.pi.hub.shell

import java.util.Base64

/**
 * TLS 证书指纹 → pin 的纯函数（L3 保留，来源 pi-hub-android/TlsPin.kt，逻辑逐字同口径）。
 *
 * 口径与旧安卓端一致：接受 `AB:CD:…`（大小写/前后空格容忍）、纯 64 字符 hex、`sha256/<base64>`；
 * 任何对不上 32 字节的输入 ⇒ `null`；输出统一 `sha256/<标准 base64>`；`http://` 永不返回 pin。
 */
object TlsPin {
    private const val PIN_PREFIX = "sha256/"
    private const val SHA256_BYTES = 32

    /** 把任一合法指纹写法归一成 `sha256/<base64>`；非法输入返回 `null`。 */
    fun toPin(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null

        val bytes: ByteArray? = when {
            text.startsWith(PIN_PREFIX, ignoreCase = true) ->
                decodeBase64OrNull(text.substring(PIN_PREFIX.length).trim())
            text.contains(':') -> decodeColonHexOrNull(text)
            else -> decodePlainHexOrNull(text)
        }
        return PIN_PREFIX + Base64.getEncoder().encodeToString(bytes ?: return null)
    }

    /** 该 URL 该挂的 pin 列表：仅 `https://` 主机 + 能解析的指纹才返回非空；`http://` 永为空。 */
    fun pinsFor(url: String?, fingerprints: List<String>): List<String> {
        val target = url?.trim().orEmpty()
        if (!target.startsWith("https://", ignoreCase = true)) return emptyList()
        return fingerprints.mapNotNull { toPin(it) }.distinct()
    }

    private fun decodeColonHexOrNull(text: String): ByteArray? {
        val parts = text.split(':')
        if (parts.size != SHA256_BYTES) return null
        val out = ByteArray(SHA256_BYTES)
        for (i in parts.indices) {
            val b = hexByteOrNull(parts[i]) ?: return null
            out[i] = b
        }
        return out
    }

    private fun decodePlainHexOrNull(text: String): ByteArray? {
        if (text.length != SHA256_BYTES * 2 || text.any { !it.isHexDigit() }) return null
        val out = ByteArray(SHA256_BYTES)
        for (i in 0 until SHA256_BYTES) {
            out[i] = hexByteOrNull(text.substring(i * 2, i * 2 + 2)) ?: return null
        }
        return out
    }

    private fun decodeBase64OrNull(text: String): ByteArray? {
        if (text.isEmpty()) return null
        val bytes = runCatching { Base64.getDecoder().decode(text) }.getOrNull() ?: return null
        return if (bytes.size == SHA256_BYTES) bytes else null
    }

    private fun hexByteOrNull(pair: String): Byte? {
        if (pair.length != 2 || pair.any { !it.isHexDigit() }) return null
        return ((pair[0].hexValue() shl 4) or pair[1].hexValue()).toByte()
    }

    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private fun Char.hexValue(): Int = when (this) {
        in '0'..'9' -> this - '0'
        in 'a'..'f' -> this - 'a' + 10
        else -> this - 'A' + 10
    }
}
