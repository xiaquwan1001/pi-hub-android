package dev.pi.hub.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TLS 指纹 → pin 的纯函数矩阵（来源 pi-hub-android/TlsPinTest.kt，样本与口径保持同源）。
 * 证明薄壳保留的 TLS pin 归一化与旧端逐值一致。
 */
class TlsPinTest {

    private val colon = "00:01:02:03:04:05:06:07:08:09:0A:0B:0C:0D:0E:0F:" +
        "10:11:12:13:14:15:16:17:18:19:1A:1B:1C:1D:1E:1F"
    private val plainHex = "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"
    private val base64 = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="
    private val pin = "sha256/AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="

    @Test
    fun `AB-CD 冒号大写归一成 sha256-base64`() {
        assertEquals(pin, TlsPin.toPin(colon))
    }

    @Test
    fun `纯 64 字符 hex 与冒号写法等价`() {
        assertEquals(TlsPin.toPin(colon), TlsPin.toPin(plainHex))
        assertEquals(pin, TlsPin.toPin(plainHex))
    }

    @Test
    fun `已带 sha256 前缀的 base64 幂等`() {
        assertEquals(pin, TlsPin.toPin(pin))
        assertEquals(pin, TlsPin.toPin("sha256/AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"))
        assertEquals(pin, TlsPin.toPin("sha256/$base64"))
    }

    @Test
    fun `小写 hex 与前后空格都容忍`() {
        assertEquals(pin, TlsPin.toPin(colon.lowercase()))
        assertEquals(pin, TlsPin.toPin("  $colon  "))
        assertEquals(pin, TlsPin.toPin("\t$plainHex\n"))
    }

    @Test
    fun `null 空串与纯空白都返回 null`() {
        assertNull("应判非法", TlsPin.toPin(null))
        assertNull("应判非法", TlsPin.toPin(""))
        assertNull("应判非法", TlsPin.toPin("   "))
    }

    @Test
    fun `字节数不对的十六进制返回 null`() {
        val short = colon.substringBeforeLast(':')
        assertNull("应判非法", TlsPin.toPin(short))
        assertNull("应判非法", TlsPin.toPin(plainHex.dropLast(1)))
        assertNull("应判非法", TlsPin.toPin("$colon:20"))
    }

    @Test
    fun `非 hex 字符与随机字符串返回 null`() {
        assertNull("应判非法", TlsPin.toPin("ZZ" + plainHex.drop(2)))
        assertNull("应判非法", TlsPin.toPin("hello"))
        assertNull("应判非法", TlsPin.toPin("sha256/not-base64!!!"))
        assertNull("应判非法", TlsPin.toPin("sha256/"))
        assertNull("应判非法", TlsPin.toPin("sha256/AAECAwQFBgcICQoLDA0ODw=="))
    }

    @Test
    fun `https 加合法指纹返回 pin`() {
        assertEquals(listOf(pin), TlsPin.pinsFor("https://192.168.1.5:6768", listOf(colon)))
        assertEquals(pin, TlsPin.pinsFor("https://hub.example.com", listOf(plainHex)).single())
    }

    @Test
    fun `http 一律返回空列表`() {
        assertTrue(TlsPin.pinsFor("http://192.168.1.5:6768", listOf(colon)).isEmpty())
        assertTrue(TlsPin.pinsFor("http://hub.example.com", listOf(pin)).isEmpty())
    }

    @Test
    fun `https 但指纹非法或为空返回空列表`() {
        assertTrue(TlsPin.pinsFor("https://hub.example.com", listOf("hello", "")).isEmpty())
        assertTrue(TlsPin.pinsFor("https://hub.example.com", emptyList()).isEmpty())
    }

    @Test
    fun `null 或空 url 返回空列表`() {
        assertTrue(TlsPin.pinsFor(null, listOf(colon)).isEmpty())
        assertTrue(TlsPin.pinsFor("", listOf(colon)).isEmpty())
    }

    @Test
    fun `一个字节不同的指纹产出不同 pin`() {
        val tweaked = colon.dropLast(2) + "20"
        val tweakedPin = TlsPin.toPin(tweaked)
        assertEquals(pin, TlsPin.toPin(colon))
        assertNotEquals(pin, tweakedPin)
        assertEquals("sha256/", tweakedPin!!.take(7))
    }
}
