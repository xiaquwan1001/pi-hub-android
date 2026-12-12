package dev.pi.hub

import java.util.Base64

/**
 * TLS 证书指纹 → OkHttp `CertificatePinner` pin 的纯函数（PLAN tls-pinning-r1 §2，lane A）。
 *
 * 服务端（`tls.mjs` 的 `fingerprint256`）给的是 `AB:CD:…` 形态的 SPKI SHA-256（32 字节、冒号分隔、大写 hex），
 * OkHttp 只认 `sha256/<base64>`。转换只在这里做，不碰 Context/网络，单测见 `TlsPinTest`。
 *
 * 口径：
 * - 接受三种等价写法：`AB:CD:…`（大小写与前后空格容忍）、纯 64 字符 hex、已带 `sha256/` 前缀的 base64；
 * - 任何对不上 32 字节的输入（错长度、非 hex、空串、随机字符串）⇒ `null`；
 * - 输出统一 `sha256/<标准 base64>`（带 `=` padding，OkHttp 两种都能解，这里只保留一种拼写）。
 *
 * 自签主机靠 [TlsTrust] 的「指纹即信任」通过 TLS（`buildTrustManager` 比叶子 SPKI 指纹，命中就绕过系统
 * 信任链），`CertificatePinner` 只是链通过之后的第二道钉子 —— 自签证书在链校验阶段就被拒，光挂 pinner 连不上。
 */
object TlsPin {
    private const val PIN_PREFIX = "sha256/"
    private const val SHA256_BYTES = 32

    /** 把任一合法指纹写法归一成 `sha256/<base64>`；非法输入返回 `null`（调用方据此决定「不 pin」）。 */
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

    /**
     * 该 URL 该挂的 pin 列表：仅 `https://` 主机 + 能解析的指纹才返回非空；`http://` 永为空
     * （自签只在 TLS 下有意义，明文主机走系统行为，零回归）。空列表 = 调用方不装 `CertificatePinner`。
     */
    fun pinsFor(url: String?, fingerprints: List<String>): List<String> {
        val target = url?.trim().orEmpty()
        if (!target.startsWith("https://", ignoreCase = true)) return emptyList()
        return fingerprints.mapNotNull { toPin(it) }.distinct()
    }

    /** `AB:CD:…` → 32 字节；组数不是 32 或任一组不是两位 hex ⇒ `null`。 */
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

    /** 纯 hex：必须正好 64 字符（= 32 字节）。 */
    private fun decodePlainHexOrNull(text: String): ByteArray? {
        if (text.length != SHA256_BYTES * 2 || text.any { !it.isHexDigit() }) return null
        val out = ByteArray(SHA256_BYTES)
        for (i in 0 until SHA256_BYTES) {
            out[i] = hexByteOrNull(text.substring(i * 2, i * 2 + 2)) ?: return null
        }
        return out
    }

    /** 标准 base64（padding 可有可无）→ 字节；必须解码出 32 字节。 */
    private fun decodeBase64OrNull(text: String): ByteArray? {
        if (text.isEmpty()) return null
        val bytes = runCatching { Base64.getDecoder().decode(text) }.getOrNull() ?: return null
        return if (bytes.size == SHA256_BYTES) bytes else null
    }

    /** 两位 hex（大小写都收）→ 单字节。 */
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
