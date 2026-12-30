package dev.pi.hub

import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * 「指纹即信任」的 TLS 信任链（PLAN tls-pinning-r3 §1）。
 *
 * 为什么 `CertificatePinner` 不够（真机实测 v0.25.2 自签 hub `https://127.0.0.1:6794`）：
 * OkHttp 的 pinner 只在**系统信任链已经通过之后**做第二道钉子，自签证书在链校验阶段就被
 * `CertPathValidatorException: Trust anchor …` 拒掉，pin 根本走不到。自签主机要的是：
 * 叶子证书 SPKI SHA-256 落在已存 pin 里 ⇒ 自己认它（绕过系统信任链）；不匹配 ⇒ 交回系统默认校验。
 *
 * 三步装配（与 [HubApi] 里的顺序一致，见 check-ui #68）：
 * 1. `buildTrustManager(pins)` 决定「这张证书能不能信」（指纹命中即通过）；
 * 2. `socketFactoryFor(pins)` 用该 trust manager 起 TLS socket；
 * 3. `HostnameVerifier` 在指纹已验过时放行主机名不匹配（自签常配 IP/内网名，pin 强于 hostname）。
 *
 * 纯逻辑（`spkiPin` / `matchesPin`）不碰网络，单测见 `TlsTrustTest`。
 */

/** pin 的题头：与 [TlsPin.toPin] 的输出拼写保持一致（小写 `sha256/` + 标准 base64）。 */
private const val PIN_PREFIX = "sha256/"

/** SPKI DER 字节的 SHA-256 → `sha256/<base64>`（= OkHttp pin 拼写）。 */
internal fun spkiPinOf(encodedPublicKey: ByteArray): String =
    PIN_PREFIX + Base64.getEncoder().encodeToString(
        MessageDigest.getInstance("SHA-256").digest(encodedPublicKey),
    )

/** 证书的叶子公钥指纹：`certificate.publicKey.encoded` 就是 SPKI DER（服务端 `fingerprint256` 同源）。 */
internal fun spkiPin(cert: X509Certificate): String = spkiPinOf(cert.publicKey.encoded)

/**
 * 该指纹是否在已存 pin 列表里。
 *
 * 口径：两侧都先归一（去空白、缺失/大小写不一的 `sha256/` 题头补齐）再**逐字符**比较 ——
 * base64 体区分大小写，所以只有题头大小写容忍，正文不做大小写折叠（折叠会让不同指纹误命中）。
 */
internal fun matchesPin(pins: List<String>, pin: String): Boolean {
    val target = normalizePin(pin) ?: return false
    return pins.any { normalizePin(it) == target }
}

/** 归一成 `sha256/<base64>`；空串 ⇒ `null`（永不匹配，避免空 pin 变成万能钥匙）。 */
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

/**
 * 带「指纹即信任」的 X509 trust manager：指纹命中 ⇒ 直接通过；否则一律交回 [delegate]（系统默认）。
 * 明文主机 / 没存指纹的主机不会走到这里（[HubApi] 只在 pins 非空时装配）。
 */
internal fun buildTrustManager(
    pins: List<String>,
    delegate: X509TrustManager = systemTrustManager(),
): X509TrustManager = object : X509TrustManager {
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        delegate.checkClientTrusted(chain, authType)
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        if (chain.isNullOrEmpty()) throw IllegalArgumentException(Strings.t("tls.emptyChain"))
        if (matchesPin(pins, spkiPin(chain[0]))) return
        delegate.checkServerTrusted(chain, authType)
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = delegate.getAcceptedIssuers()
}

/** 用 [buildTrustManager] 初始化 TLS 上下文，给 OkHttp 的 `sslSocketFactory(...)` 用。 */
internal fun socketFactoryFor(pins: List<String>): SSLSocketFactory {
    val context = SSLContext.getInstance("TLS")
    context.init(null, arrayOf<TrustManager>(buildTrustManager(pins)), null)
    return context.socketFactory
}

/** 系统默认 trust manager（`init(null)` = 平台信任根，Android 上即系统 CA 库）。 */
private fun systemTrustManager(): X509TrustManager {
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(null as KeyStore?)
    return factory.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
        ?: error(Strings.t("tls.noTrustManager"))
}
