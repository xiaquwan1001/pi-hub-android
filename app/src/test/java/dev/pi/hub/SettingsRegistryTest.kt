package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-15（U9 逐项白名单）：设置分类表与设置项注册表。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/settings-sections.json`
 * （`settings-sections-order` / `settings-sections-zh` / `settings-sections-en` / `settings-item-registry`）；
 * 坏样本：`pending/bad-samples.json#bad-settings-sections-missing-language`。
 */
class SettingsRegistryTest {

    @Test
    fun `settings-sections-order：五段顺序固定`() {
        assertEquals(
            listOf("connection", "display", "data", "gateway", "about"),
            settingsSections("zh-CN").map { it.id },
        )
    }

    @Test
    fun `settings-sections-zh：中文标题逐字`() {
        assertEquals(
            listOf("连接与配对", "显示", "数据与缓存", "模型网关", "关于与教程"),
            settingsSections("zh-CN").map { it.title },
        )
    }

    @Test
    fun `settings-sections-en：英文标题逐字（随 locale 变）`() {
        assertEquals(
            listOf("Connection & pairing", "Display", "Data & cache", "Model gateway", "About & tutorial"),
            settingsSections("en").map { it.title },
        )
    }

    @Test
    fun `settings-item-registry：逐项白名单（仅 fontFollowSystem web=false）`() {
        val items = settingsItemRegistry()
        assertEquals(
            listOf("sendModeDefault", "cacheEnabled", "cacheRetentionDays", "unreadCleanupDays", "hiddenWorkspacesRestore", "fontFollowSystem"),
            items.map { it.id },
        )
        assertTrue(items.all { it.android })
        assertEquals(
            listOf("fontFollowSystem"),
            items.filter { !it.web }.map { it.id },
        )
    }

    @Test
    fun `坏样本 bad-settings-sections-missing-language：缺 gateway 段或少一段必须红`() {
        val bad = listOf("connection", "display", "data", "about")
        assertFalse(settingsSections("zh-CN").map { it.id } == bad)
        assertTrue(settingsSections("zh-CN").any { it.id == "gateway" })
        assertFalse("旧 plugins 分类不得再在设置首页", settingsSections("zh-CN").any { it.id == "plugins" })
    }

    @Test
    fun `坏样本：en 下返回中文标题必须红`() {
        assertFalse(settingsSections("en").map { it.title }.contains("连接与配对"))
        assertTrue(settingsSections("en").map { it.title }.contains("Connection & pairing"))
    }

    @Test
    fun `每段都带标题键（渲染层不必自己拼键名）`() {
        assertEquals(
            listOf(
                "settings.category.connection",
                "settings.category.display",
                "settings.category.data",
                "settings.category.gateway",
                "settings.category.about",
            ),
            settingsSections("zh-CN").map { it.titleKey },
        )
    }
}
