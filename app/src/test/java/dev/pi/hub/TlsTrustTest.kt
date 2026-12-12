package dev.pi.hub

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.X509TrustManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 「指纹即信任」的纯 JVM 矩阵（PLAN tls-pinning-r3 §1）：[spkiPin] / [spkiPinOf] / [matchesPin] /
 * [buildTrustManager] / [socketFactoryFor]，不碰 OkHttp、不碰 Android。
 *
 * 证书现场造：`KeyPairGenerator` 出真密钥，证书结构用最小 DER 手拼（`CertificateFactory` 只解析结构、
 * 不验签，所以签名段可以留空壳）。`sun.security.x509` 在 JDK 21 不导出、本仓也没有 BouncyCastle，
 * 所以走「手拼 DER + 公开 API 解析」这条路，仍然拿到**真的** X509Certificate 来验 [spkiPin]。
 */
class TlsTrustTest {

    // ---------- 自查工具：最小 DER + 自签证书 ----------

    private fun tlv(tag: Int, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        when {
            body.size < 0x80 -> out.write(body.size)
            body.size < 0x100 -> {
                out.write(0x81)
                out.write(body.size)
            }
            else -> {
                out.write(0x82)
                out.write(body.size shr 8)
                out.write(body.size and 0xFF)
            }
        }
        out.write(body)
        return out.toByteArray()
    }

    private fun cat(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        parts.forEach { out.write(it) }
        return out.toByteArray()
    }

    private fun seq(vararg parts: ByteArray): ByteArray = tlv(0x30, cat(*parts))

    private fun algSha256Rsa(): ByteArray = tlv(
        0x30,
        cat(
            byteArrayOf(0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B),
            byteArrayOf(0x05, 0x00),
        ),
    )

    private fun subjectName(cn: String): ByteArray = seq(
        tlv(0x31, seq(byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03), tlv(0x0C, cn.toByteArray()))),
    )

    /** 造一张 `CN=<cn>` 的自签证书（公钥取 [pair]，签名段是空壳 —— 解析不验签）。 */
    private fun selfSigned(pair: KeyPair, cn: String = "localhost"): X509Certificate {
        val spki = pair.public.encoded
        val tbs = seq(
            tlv(0xA0, tlv(0x02, byteArrayOf(0x02))),
            tlv(0x02, byteArrayOf(0x01)),
            algSha256Rsa(),
            subjectName(cn),
            seq(tlv(0x17, "240101000000Z".toByteArray()), tlv(0x17, "340101000000Z".toByteArray())),
            subjectName(cn),
            spki,
        )
        val der = seq(tbs, algSha256Rsa(), tlv(0x03, ByteArray(257)))
        return CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(der)) as X509Certificate
    }

    private fun rsaPair(): KeyPair =
        KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    private fun ecPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()

    /** 独立算一遍 SPKI 指纹（不复用被测实现的分支）。 */
    private fun expectedPin(spki: ByteArray): String =
        "sha256/" + Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(spki))

    /** delegate 桩：记录调用次数，服务端校验一律拒（模拟「系统信任链里没有这张自签证书」）。 */
    private class StubDelegate(
        private val issuers: Array<X509Certificate> = emptyArray(),
    ) : X509TrustManager {
        var serverCalls = 0
        var clientCalls = 0

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            clientCalls++
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            serverCalls++
            throw CertificateException("delegate 拒了：系统信任链里没有这张自签证书")
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = issuers
    }

    // ---------- spkiPin / spkiPinOf：同字节同 pin、改一字节就不同 ----------

    @Test
    fun `自签证书的 SPKI 指纹等于公钥 DER 的 sha256`() {
        val cert = selfSigned(rsaPair())
        assertEquals(expectedPin(cert.publicKey.encoded), spkiPin(cert))
    }

    @Test
    fun `同一张证书重复算出的 pin 稳定且带 sha256 题头`() {
        val cert = selfSigned(ecPair())
        val pin = spkiPin(cert)
        assertEquals(pin, spkiPin(cert))
        assertTrue(pin, pin.startsWith("sha256/"))
        // 题头之后是 32 字节的标准 base64（44 字符带 padding）
        assertEquals(32, Base64.getDecoder().decode(pin.removePrefix("sha256/")).size)
    }

    @Test
    fun `不同密钥的证书 pin 不同（RSA 与 EC 都算得出）`() {
        val rsaA = spkiPin(selfSigned(rsaPair()))
        val rsaB = spkiPin(selfSigned(rsaPair()))
        val ecA = spkiPin(selfSigned(ecPair()))
        assertNotEquals(rsaA, rsaB)
        assertNotEquals(rsaA, ecA)
        assertNotEquals(rsaB, ecA)
    }

    @Test
    fun `同一棵树的证书主体改名不改 pin（只看 SPKI）`() {
        val pair = rsaPair()
        assertEquals(spkiPin(selfSigned(pair, "localhost")), spkiPin(selfSigned(pair, "hub.internal")))
    }

    @Test
    fun `SPKI 字节改一位就得到不同 pin`() {
        val spki = rsaPair().public.encoded
        val pin = spkiPinOf(spki)
        val flipped = spki.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0x01).toByte() }
        assertEquals(expectedPin(spki), pin)
        assertNotEquals(pin, spkiPinOf(flipped))
    }

    @Test
    fun `spkiPinOf 与 spkiPin 对同一份 DER 给出同一 pin`() {
        val cert = selfSigned(rsaPair())
        assertEquals(spkiPinOf(cert.publicKey.encoded), spkiPin(cert))
    }

    // ---------- matchesPin：命中矩阵 ----------

    @Test
    fun `列表里有同一 pin 即命中`() {
        val pin = spkiPin(selfSigned(rsaPair()))
        assertTrue(matchesPin(listOf("sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", pin), pin))
    }

    @Test
    fun `列表为空永不命中`() {
        val pin = spkiPin(selfSigned(rsaPair()))
        assertFalse(matchesPin(emptyList(), pin))
    }

    @Test
    fun `列表里只有别的指纹 ⇒ 不命中（换证书即失效）`() {
        val a = spkiPin(selfSigned(rsaPair()))
        val b = spkiPin(selfSigned(rsaPair()))
        assertFalse(matchesPin(listOf(a), b))
    }

    @Test
    fun `题头大小写与缺题头都容忍，正文大小写敏感`() {
        val pin = spkiPin(selfSigned(rsaPair()))
        val body = pin.removePrefix("sha256/")
        assertTrue(matchesPin(listOf("SHA256/$body"), pin))
        assertTrue(matchesPin(listOf(body), pin))
        assertTrue(matchesPin(listOf(" sha256/$body "), pin))
        // base64 正文区分大小写：翻一个字母就不是同一张证书
        // 不能拿「首字符」当反例：sha256 摘要的 base64 首字符可能是数字（约 16% 概率），
        // 大小写翻转对数字是空操作 ⇒ 随机密钥会让这条断言偶发假红（CI 2026-12-12 实测：
        // 662 tests / 1 failed，正是这一行）。取第一个字母位做反例，结果确定。
        val letterAt = body.indexOfFirst { it.isLetter() }
        assertTrue("base64 正文里应当有字母（否则构造不出大小写反例）", letterAt >= 0)
        val swapped = body.substring(0, letterAt) +
            (if (body[letterAt].isUpperCase()) body[letterAt].lowercaseChar() else body[letterAt].uppercaseChar()) +
            body.substring(letterAt + 1)
        assertFalse("翻大小写后的正文必须与原文不同", swapped == body)
        assertFalse(matchesPin(listOf("sha256/$swapped"), pin))
    }

    @Test
    fun `空串 pin 不匹配任何列表（不当万能钥匙）`() {
        val pin = spkiPin(selfSigned(rsaPair()))
        assertFalse(matchesPin(listOf(pin), ""))
        assertFalse(matchesPin(listOf(pin), "sha256/"))
        assertFalse(matchesPin(listOf(""), pin))
    }

    // ---------- buildTrustManager：指纹即信任 / 否则回落系统 ----------

    @Test
    fun `指纹命中时直接通过，不劳烦系统信任链`() {
        val cert = selfSigned(rsaPair())
        val delegate = StubDelegate()
        buildTrustManager(listOf(spkiPin(cert)), delegate).checkServerTrusted(arrayOf(cert), "RSA")
        assertEquals(0, delegate.serverCalls)
    }

    @Test
    fun `指纹不命中时交回系统默认校验（自签必被拒）`() {
        val cert = selfSigned(rsaPair())
        val delegate = StubDelegate()
        try {
            buildTrustManager(listOf(spkiPin(selfSigned(rsaPair()))), delegate)
                .checkServerTrusted(arrayOf(cert), "RSA")
            fail("delegate 拒了却没抛出：指纹没命中时必须交回系统校验")
        } catch (expected: CertificateException) {
            assertEquals(1, delegate.serverCalls)
        }
    }

    @Test
    fun `证书链为空抛 IllegalArgumentException`() {
        val pins = listOf(spkiPin(selfSigned(rsaPair())))
        for (chain in listOf<Array<X509Certificate>?>(null, emptyArray())) {
            try {
                buildTrustManager(pins, StubDelegate()).checkServerTrusted(chain, "RSA")
                fail("空证书链没抛 IllegalArgumentException（chain=$chain）")
            } catch (expected: IllegalArgumentException) {
                // 期望
            }
        }
    }

    @Test
    fun `客户端校验与可接受签发者一律委托系统`() {
        val issuers = arrayOf(selfSigned(rsaPair()))
        val delegate = StubDelegate(issuers)
        val tm = buildTrustManager(listOf(spkiPin(selfSigned(rsaPair()))), delegate)
        tm.checkClientTrusted(arrayOf(issuers[0]), "RSA")
        assertEquals(1, delegate.clientCalls)
        assertEquals(issuers.toList(), tm.acceptedIssuers.toList())
    }

    @Test
    fun `socketFactoryFor 给出可用的 TLS socket 工厂`() {
        val pins = listOf(spkiPin(selfSigned(rsaPair())))
        val factory = socketFactoryFor(pins)
        assertTrue(factory.defaultCipherSuites.isNotEmpty())
        assertTrue(factory.supportedCipherSuites.isNotEmpty())
    }
}
