package dev.pi.hub.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 薄壳基础地址归一/校验判据：无硬编码默认地址，允许省略协议，拒绝非 http(s)/畸形/带凭据。 */
class BaseUrlPolicyTest {

    @Test
    fun `合法地址原样或补全 http 协议`() {
        assertEquals("http://192.168.1.10:6768", normalizeBaseUrl("http://192.168.1.10:6768"))
        assertEquals("https://hub.example.com", normalizeBaseUrl("  https://hub.example.com  "))
        assertEquals("http://192.168.1.10:6768", normalizeBaseUrl("192.168.1.10:6768"))
        assertEquals("http://hub.example.com", normalizeBaseUrl("hub.example.com"))
        assertEquals("http://127.0.0.1:6768", normalizeBaseUrl("127.0.0.1:6768"))
    }

    @Test
    fun `非法地址返回 null`() {
        assertNull(normalizeBaseUrl(null))
        assertNull(normalizeBaseUrl(""))
        assertNull(normalizeBaseUrl("   "))
        assertNull(normalizeBaseUrl("ftp://hub.example.com"))
        assertNull(normalizeBaseUrl("file:///sdcard/x.html"))
        assertNull(normalizeBaseUrl("javascript:alert(1)"))
        assertNull(normalizeBaseUrl("http://"))
        assertNull(normalizeBaseUrl("http:///no-host"))
        assertNull(normalizeBaseUrl("http://user:pass@hub.example.com"))
        assertNull(normalizeBaseUrl("http://hub.example.com/a b"))
    }
}
