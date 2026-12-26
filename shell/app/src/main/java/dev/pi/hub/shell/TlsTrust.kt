package dev.pi.hub.shell

import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Base64

/**
 * 「指纹即信任」的证书指纹判定（L3 保留，来源 pi-hub-android/TlsTrust.kt 的纯逻辑部分）。
 *
 * 薄壳的 TLS 校验挂在 `WebViewClient.onReceivedSslError` 上：
 * - 证书叶子 SPKI SHA-256 落在已存 pin 列表里 ⇒ `proceed()`（自签主机）；
 * - 否则 `cancel()`（fail-closed；不因 SSL 错误弹「继续访问」）。
 * 与旧端 `spkiPin` / `matchesPin` 同公式、同归一化口径（题头大小写容忍，正文大小写敏感，空 pin 永不匹配）。
 */
private const val PIN_PREFIX = "sha256/"

/** SPKI DER 字节的 SHA-256 → `sha256/<base64>`（与旧端 `spkiPinOf` 同公式）。 */
internal fun spkiPinOf(encodedPublicKey: ByteArray): String =
    PIN_PREFIX + Base64.getEncoder().encodeToString(
        MessageDigest.getInstance("SHA-256").digest(encodedPublicKey),
    )

/** 证书的叶子公钥指纹（`certificate.publicKey.encoded` 即 SPKI DER）。 */
internal fun spkiPin(cert: X509Certificate): String = spkiPinOf(cert.publicKey.encoded)

/** 该指纹是否在已存 pin 列表里；空串永不匹配（避免空 pin 变万能钥匙）。 */
internal fun matchesPin(pins: List<String>, pin: String): Boolean {
    val target = normalizePin(pin) ?: return false
    return pins.any { normalizePin(it) == target }
}

/** 归一成 `sha256/<base64>`；空串 ⇒ `null`。 */
private fun normalizePin(raw: String): String? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    val body = if (text.startsWith(PIN_PREFIX, ignoreCase = true)) {
        text.substring(PIN_PREFIX.length).trim()
    } else {
        text
    }
    if (body.isEmpty()) return null
    return PIN_PREFIX + body
}
