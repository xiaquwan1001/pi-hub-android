package dev.pi.hub.shell

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「指纹即信任」判定矩阵（来源 pi-hub-android/TlsTrustTest.kt 的纯逻辑部分）：
 * `spkiPin/spkiPinOf/matchesPin` 与旧端同公式；薄壳用它在 WebViewClient.onReceivedSslError 里放行/拒绝。
 */
class TlsTrustTest {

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

    private fun expectedPin(spki: ByteArray): String =
        "sha256/" + Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(spki))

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
        assertEquals(32, Base64.getDecoder().decode(pin.removePrefix("sha256/")).size)
    }

    @Test
    fun `不同密钥的证书 pin 不同`() {
        val rsaA = spkiPin(selfSigned(rsaPair()))
        val rsaB = spkiPin(selfSigned(rsaPair()))
        val ecA = spkiPin(selfSigned(ecPair()))
        assertNotEquals(rsaA, rsaB)
        assertNotEquals(rsaA, ecA)
        assertNotEquals(rsaB, ecA)
    }

    @Test
    fun `同一棵树改名不改 pin（只看 SPKI）`() {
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
    fun `列表里只有别的指纹不命中`() {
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
        val letterAt = body.indexOfFirst { it.isLetter() }
        assertTrue("base64 正文里应当有字母", letterAt >= 0)
        val swapped = body.substring(0, letterAt) +
            (if (body[letterAt].isUpperCase()) body[letterAt].lowercaseChar() else body[letterAt].uppercaseChar()) +
            body.substring(letterAt + 1)
        assertFalse(matchesPin(listOf("sha256/$swapped"), pin))
    }

    @Test
    fun `空串 pin 不匹配任何列表`() {
        val pin = spkiPin(selfSigned(rsaPair()))
        assertFalse(matchesPin(listOf(pin), ""))
        assertFalse(matchesPin(listOf(pin), "sha256/"))
        assertFalse(matchesPin(listOf(""), pin))
    }
}
