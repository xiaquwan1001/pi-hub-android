package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-16（U3=A）：插件总览三段只读视图。
 *
 * 夹具真源：`.pi/plans/cross-platform/fixtures/intents/pending/plugins-view.json`
 * （`plugins-view-legacy-true` / `plugins-view-legacy-false` / `plugins-view-empty`）；
 * 坏样本：`pending/bad-samples.json#bad-plugins-legacy-renders-host`。
 */
class PluginsTest {

    private fun info(
        legacy: Boolean = false,
        hostEntries: Int = 0,
        hubExtensions: Int = 0,
        clients: Int = 0,
    ): PluginsInfo = PluginsInfo(
        host = HostPlugins(
            settingsPackages = List(hostEntries) { HostPluginEntry(name = "p$it", kind = "settings") },
        ),
        hub = ExtensionsInfo(
            extensions = List(hubExtensions) { HubExtension(path = "/ext/$it", ok = true, error = null) },
            extras = emptyList(),
            source = "builtin",
        ),
        clientIntegrationPoints = List(clients) { ClientIntegrationPoint("c$it", "client$it", "builtin") },
        legacy = legacy,
    )

    @Test
    fun `plugins-view-legacy-true：旧服务端标旧、host 与 clients 段未知且不判空`() {
        val view = pluginsView(info(legacy = true))
        assertEquals(true, view.legacy)
        assertEquals("settings.plugins.oldServer", view.warningKey)
        assertEquals(
            listOf(
                PluginsViewSection("host", "settings.plugins.hostInstalled", empty = false, oldServerUnknown = true),
                PluginsViewSection("hub", "settings.plugins.hubLoaded", empty = true, oldServerUnknown = false),
                PluginsViewSection("clients", "settings.plugins.clientPoints", empty = false, oldServerUnknown = true),
            ),
            view.sections,
        )
    }

    @Test
    fun `plugins-view-legacy-false：三段都有内容时都不空不标旧`() {
        val view = pluginsView(info(legacy = false, hostEntries = 2, hubExtensions = 1, clients = 1))
        assertEquals(false, view.legacy)
        assertNull(view.warningKey)
        assertEquals(
            listOf(
                PluginsViewSection("host", "settings.plugins.hostInstalled", empty = false, oldServerUnknown = false),
                PluginsViewSection("hub", "settings.plugins.hubLoaded", empty = false, oldServerUnknown = false),
                PluginsViewSection("clients", "settings.plugins.clientPoints", empty = false, oldServerUnknown = false),
            ),
            view.sections,
        )
    }

    @Test
    fun `plugins-view-empty：三段都空时三段都标 empty（不占位）`() {
        val view = pluginsView(info())
        assertEquals(
            listOf(
                PluginsViewSection("host", "settings.plugins.hostInstalled", empty = true, oldServerUnknown = false),
                PluginsViewSection("hub", "settings.plugins.hubLoaded", empty = true, oldServerUnknown = false),
                PluginsViewSection("clients", "settings.plugins.clientPoints", empty = true, oldServerUnknown = false),
            ),
            view.sections,
        )
    }

    @Test
    fun `坏样本 bad-plugins-legacy-renders-host：legacy=true 时 host 段不得标 empty 或 oldServerUnknown=false`() {
        val host = pluginsView(info(legacy = true)).sections.first { it.id == "host" }
        assertFalse("旧服务端下 host 段是「未知」不是「空」", host.empty)
        assertTrue("旧服务端必须标 oldServerUnknown", host.oldServerUnknown)
        assertFalse("hub 段仍按 extensions 判空", pluginsView(info(legacy = true)).sections[1].oldServerUnknown)
    }

    @Test
    fun `坏样本：legacy=true 无告警键必须红`() {
        assertEquals("settings.plugins.oldServer", pluginsView(info(legacy = true)).warningKey)
        assertNull(pluginsView(info(legacy = false)).warningKey)
    }

    @Test
    fun `info 为 null 时按空且非旧服务端降级（不崩）`() {
        val view = pluginsView(null)
        assertEquals(false, view.legacy)
        assertTrue(view.sections.all { it.empty })
    }

    // ---------- 插件管理：可删来源判据（pluginRemovableSource） ----------

    @Test
    fun `pluginRemovableSource 正控：npm git 与 GitHub https 开头可删`() {
        assertTrue(pluginRemovableSource("npm:pi-xxx"))
        assertTrue(pluginRemovableSource("npm:@scope/pkg"))
        assertTrue(pluginRemovableSource("git:github.com/owner/repo"))
        assertTrue(pluginRemovableSource("https://github.com/xiaquwan1001/pi-hub"))
        assertTrue(pluginRemovableSource("  NPM:pi-upper  "))
        assertFalse("git 主机不在服务端白名单内不可删", pluginRemovableSource("git:https://example.com/x.git"))
        assertFalse("gitlab 不在服务端白名单内不可删", pluginRemovableSource("git:gitlab.com/owner/repo"))
    }

    @Test
    fun `pluginRemovableSource 阴控：空值 本地路径 http 与别的前缀都不可删`() {
        assertFalse(pluginRemovableSource(null))
        assertFalse(pluginRemovableSource(""))
        assertFalse(pluginRemovableSource("   "))
        assertFalse(pluginRemovableSource("file:/tmp/local-plugin"))
        assertFalse(pluginRemovableSource("/home/me/.pi/agent/settings/foo.json"))
        assertFalse(pluginRemovableSource("http://github.com/x/y"))
        assertFalse(pluginRemovableSource("https://gitlab.com/x/y"))
        assertFalse(pluginRemovableSource("settings"))
    }

    // ---------- 插件管理：错误码 → i18n 键 / 来源分类 / 搜索结果归一 ----------

    @Test
    fun `pluginErrorKey 覆盖 operator busy notFound 400 与三个 5xx 失败码`() {
        assertEquals("settings.plugins.errOperator", pluginErrorKey(403, "operator_required"))
        assertEquals("settings.plugins.errOperator", pluginErrorKey(null, "operator_required"))
        assertEquals("settings.plugins.errBusy", pluginErrorKey(409, "plugin_operation_busy"))
        assertEquals("settings.plugins.errNotFound", pluginErrorKey(404, "plugin_not_installed"))
        assertEquals("error.client.oldServer404", pluginErrorKey(404, "no_route"))
        assertEquals("error.client.oldServer404", pluginErrorKey(404, null))
        assertEquals("settings.plugins.errSource", pluginErrorKey(400, "invalid_plugin_source"))
        assertEquals("settings.plugins.errSource", pluginErrorKey(400, "invalid_plugin_query"))
        assertEquals("settings.plugins.errSearch", pluginErrorKey(502, "plugin_search_failed"))
        assertEquals("settings.plugins.errInstall", pluginErrorKey(500, "plugin_install_failed"))
        assertEquals("settings.plugins.errRemove", pluginErrorKey(500, "plugin_remove_failed"))
        assertNull(pluginErrorKey(418, "teapot"))
    }

    @Test
    fun `pluginKindLabelKey 把 npm 与 git github 映到两表文案键`() {
        assertEquals("settings.plugins.kind.npm", pluginKindLabelKey("npm"))
        assertEquals("settings.plugins.kind.github", pluginKindLabelKey("git"))
        assertEquals("settings.plugins.kind.github", pluginKindLabelKey(" GitHub "))
        assertNull(pluginKindLabelKey("local"))
        assertNull(pluginKindLabelKey(null))
        assertTrue(ZH_CN.getValue("settings.plugins.kind.npm").isNotBlank())
        assertTrue(EN.getValue("settings.plugins.kind.github").isNotBlank())
    }

    @Test
    fun `pluginSearchResultOf 丢弃空 source 并归一 name version description`() {
        assertNull(pluginSearchResultOf(source = null, name = "x", kind = "npm"))
        assertNull(pluginSearchResultOf(source = "   ", name = "x", kind = "npm"))
        val full = pluginSearchResultOf(
            source = "  npm:pi-demo  ",
            name = "  Demo  ",
            kind = "  npm ",
            version = " 1.2.3 ",
            description = "  hello  ",
        )
        assertEquals(
            PluginSearchResult("npm:pi-demo", "Demo", "npm", "1.2.3", "hello"),
            full,
        )
        val sparse = pluginSearchResultOf(
            source = "git:https://example.com/x.git",
            name = "  ",
            kind = "git",
            version = "  ",
            description = "",
        )
        assertEquals(
            PluginSearchResult("git:https://example.com/x.git", "git:https://example.com/x.git", "git", null, null),
            sparse,
        )
    }
}
