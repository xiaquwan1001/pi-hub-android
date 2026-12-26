package dev.pi.hub.shell

import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Keystore 密文落盘格式（`enc:v1:<base64(iv||ciphertext)>`）的纯 JVM 判据。 */
class SecretCodecTest {

    private val iv = ByteArray(SecretCodec.IV_BYTES) { (it + 1).toByte() }
    private val body = "ciphertext-body".toByteArray()

    @Test
    fun `pack 产出 enc-v1 前缀且 unpack 逐字节还原`() {
        val stored = SecretCodec.pack(iv, body)
        assertTrue(stored.startsWith("enc:v1:"))
        val (gotIv, gotBody) = SecretCodec.unpack(stored)!!
        assertArrayEquals(iv, gotIv)
        assertArrayEquals(body, gotBody)
    }

    @Test
    fun `blob 布局是 iv 在前密文在后（12 字节 IV）`() {
        val raw = Base64.getDecoder().decode(SecretCodec.pack(iv, body).removePrefix("enc:v1:"))
        assertEquals(SecretCodec.IV_BYTES + body.size, raw.size)
        assertArrayEquals(iv, raw.copyOfRange(0, SecretCodec.IV_BYTES))
        assertArrayEquals(body, raw.copyOfRange(SecretCodec.IV_BYTES, raw.size))
    }

    @Test
    fun `前缀不对 坏 base64 或长度不足都返回 null`() {
        assertNull(SecretCodec.unpack("plain-text"))
        assertNull(SecretCodec.unpack("enc:v1:!!!not-base64!!!"))
        assertNull(SecretCodec.unpack("enc:v1:" + Base64.getEncoder().encodeToString(iv)))
        assertNull(SecretCodec.unpack("enc:v1:" + Base64.getEncoder().encodeToString(ByteArray(SecretCodec.IV_BYTES - 1))))
    }

    @Test
    fun `密文正文改一字节不可被 unpack 还原成功（长度仍够则交 GCM 校验）`() {
        val stored = SecretCodec.pack(iv, body)
        val raw = Base64.getDecoder().decode(stored.removePrefix("enc:v1:"))
        raw[raw.lastIndex] = (raw[raw.lastIndex].toInt() xor 0xFF).toByte()
        val tampered = "enc:v1:" + Base64.getEncoder().encodeToString(raw)
        val unpacked = SecretCodec.unpack(tampered)
        assertTrue(unpacked != null)
        assertTrue(!unpacked!!.second.contentEquals(body))
    }
}
