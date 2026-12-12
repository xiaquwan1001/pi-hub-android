package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TLS 指纹 → OkHttp pin 的纯函数矩阵（PLAN tls-pinning-r1 §2，lane A）：三种等价写法归一、
 * 非法输入拒收、`http://` 永不 pin。样本取 `00 01 … 1F` 这 32 字节的 SHA-256 占位值。
 */
class TlsPinTest {

    private val colon = "00:01:02:03:04:05:06:07:08:09:0A:0B:0C:0D:0E:0F:" +
        "10:11:12:13:14:15:16:17:18:19:1A:1B:1C:1D:1E:1F"
    private val plainHex = "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f"
    private val base64 = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="
    private val pin = "sha256/AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="

    // ---------- 三种写法等价 ----------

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
        // 无 padding 与带 padding 是同一字节串，输出统一带 padding。
        assertEquals(pin, TlsPin.toPin("sha256/AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"))
        assertEquals(pin, TlsPin.toPin("sha256/$base64"))
    }

    @Test
    fun `小写 hex 与前后空格都容忍`() {
        assertEquals(pin, TlsPin.toPin(colon.lowercase()))
        assertEquals(pin, TlsPin.toPin("  $colon  "))
        assertEquals(pin, TlsPin.toPin("\t$plainHex\n"))
    }

    // ---------- 非法输入 ⇒ null ----------

    @Test
    fun `null 空串与纯空白都返回 null`() {
        assertNull("应判非法", TlsPin.toPin(null))
        assertNull("应判非法", TlsPin.toPin(""))
        assertNull("应判非法", TlsPin.toPin("   "))
    }

    @Test
    fun `字节数不对的十六进制返回 null`() {
        // 只有 31 组：少了最后一段，不能悄悄当 32 字节用。
        val short = colon.substringBeforeLast(':')
        assertNull("应判非法", TlsPin.toPin(short))
        // 纯 hex 少一个字符 = 奇数长度。
        assertNull("应判非法", TlsPin.toPin(plainHex.dropLast(1)))
        // 多一组。
        assertNull("应判非法", TlsPin.toPin("$colon:20"))
    }

    @Test
    fun `非 hex 字符与随机字符串返回 null`() {
        assertNull("应判非法", TlsPin.toPin("ZZ" + plainHex.drop(2)))
        assertNull("应判非法", TlsPin.toPin("hello"))
        assertNull("应判非法", TlsPin.toPin("sha256/not-base64!!!"))
        assertNull("应判非法", TlsPin.toPin("sha256/"))
        // base64 合法但只解出 16 字节。
        assertNull("应判非法", TlsPin.toPin("sha256/AAECAwQFBgcICQoLDA0ODw=="))
    }

    // ---------- pinsFor：只 pin https ----------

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

    // ---------- 阴性控制 ----------

    @Test
    fun `一个字节不同的指纹产出不同 pin`() {
        // 规则 30 阴性控制：把末字节 1F 改成 20，pin 必须随之变化（否则测试对转换错误不敏感）。
        val tweaked = colon.dropLast(2) + "20"
        val tweakedPin = TlsPin.toPin(tweaked)
        assertEquals(pin, TlsPin.toPin(colon))
        assertNotEquals(pin, tweakedPin)
        assertEquals("sha256/", tweakedPin!!.take(7))
    }
}
