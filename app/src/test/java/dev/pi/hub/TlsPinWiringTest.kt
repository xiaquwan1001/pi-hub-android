package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 「该不该给这台主机挂 CertificatePinner」的纯逻辑矩阵（PLAN tls-pinning-r1 §2，lane B）：
 * [tlsPinSpecFor] 是 [HubApi] 装配时的唯一判据，主机名与 pin 列表都在这里算出来。
 *
 * 不 mock OkHttp：只验算出来的 `主机名 to pin 列表` 对不对 —— 真握手由 lane D 在真机上做。
 */
class TlsPinWiringTest {

    private val colon = "00:01:02:03:04:05:06:07:08:09:0A:0B:0C:0D:0E:0F:" +
        "10:11:12:13:14:15:16:17:18:19:1A:1B:1C:1D:1E:1F"
    private val pin = "sha256/AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="

    private fun cfg(url: String, fingerprint: String) = HubConfig(
        baseUrl = url,
        token = "t",
        cwd = "",
        tlsFingerprint = fingerprint,
    )

    @Test
    fun `https 主机 + 冒号指纹 算出 主机名 to pin`() {
        assertEquals("100.64.0.7" to listOf(pin), tlsPinSpecFor(cfg("https://100.64.0.7:6768", colon)))
    }

    @Test
    fun `带默认端口的域名只取主机名`() {
        assertEquals("hub.example.com" to listOf(pin), tlsPinSpecFor(cfg("https://hub.example.com:443", colon)))
    }

    @Test
    fun `http 主机永不 pin（自签只在 TLS 下有意义）`() {
        assertNull(tlsPinSpecFor(cfg("http://127.0.0.1:6768", colon)))
    }

    @Test
    fun `https 但没存指纹 ⇒ 不 pin（公网反代走系统信任链，零回归）`() {
        assertNull(tlsPinSpecFor(cfg("https://hub.example.com", "")))
    }

    @Test
    fun `指纹解析不出来 ⇒ 不 pin`() {
        assertNull(tlsPinSpecFor(cfg("https://hub.example.com", "not-a-fingerprint")))
    }
}
