package dev.pi.hub.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 薄壳系统栏/窗口底色按 Web 生效主题解析：跟随系统、显式浅/深覆盖、主题切换与冷启默认。 */
class ThemeModeTest {

    @Test
    fun `跟随系统随 uiMode`() {
        assertFalse(resolveNightMode(null, systemNight = false))
        assertTrue(resolveNightMode(null, systemNight = true))
        assertNull(normalizeWebTheme("auto"))
    }

    @Test
    fun `显式浅色深色覆盖系统 uiMode`() {
        assertFalse(resolveNightMode("light", systemNight = true))
        assertTrue(resolveNightMode("dark", systemNight = false))
        assertFalse(resolveNightMode("light", systemNight = false))
        assertTrue(resolveNightMode("dark", systemNight = true))
    }

    @Test
    fun `主题切换实时生效`() {
        var webTheme: String? = null
        assertTrue(resolveNightMode(webTheme, systemNight = true))
        webTheme = normalizeWebTheme("light")
        assertEquals("light", webTheme)
        assertFalse(resolveNightMode(webTheme, systemNight = true))
        webTheme = normalizeWebTheme("dark")
        assertEquals("dark", webTheme)
        assertTrue(resolveNightMode(webTheme, systemNight = false))
        webTheme = normalizeWebTheme("auto")
        assertNull(webTheme)
        assertTrue(resolveNightMode(webTheme, systemNight = true))
        assertFalse(resolveNightMode(webTheme, systemNight = false))
    }

    @Test
    fun `冷启尚未收到 Web 主题时跟随系统`() {
        val coldStartWebTheme: String? = null
        assertTrue(resolveNightMode(coldStartWebTheme, systemNight = true))
        assertFalse(resolveNightMode(coldStartWebTheme, systemNight = false))
        // Web boot 后显式主题立即覆盖（系统深色 + 显式浅色 / 系统浅色 + 显式深色）。
        assertFalse(resolveNightMode(normalizeWebTheme("light"), systemNight = true))
        assertTrue(resolveNightMode(normalizeWebTheme("dark"), systemNight = false))
    }

    @Test
    fun `未知主题模式回退跟随系统`() {
        assertNull(normalizeWebTheme("sepia"))
        assertNull(normalizeWebTheme(""))
        assertNull(normalizeWebTheme(null))
        assertTrue(resolveNightMode("unknown", systemNight = true))
    }
}
