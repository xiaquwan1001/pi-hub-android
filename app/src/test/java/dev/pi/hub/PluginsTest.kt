package dev.pi.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * dual-client-align-r2 B-16（U3=A）：插件总览三段只读视图。
 *
 * 夹具真源：`docs/archive/cross-platform/fixtures/intents/pending/plugins-view.json`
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

    // ---------- 任务3（P1-2）：/v1/plugins host 段纯解析（npmPackages/version/hasPiManifest）+ pluginTotal 口径 ----------

    @Test
    fun `hostPluginsFromPlain 解析 npmPackages version 与 hasPiManifest 且 pluginTotal 不含 npm`() {
        val host = hostPluginsFromPlain(
            mapOf(
                "host" to mapOf(
                    "agentDir" to "/home/me/.pi/agent",
                    "settingsPackages" to listOf(
                        mapOf("source" to "npm:pi-demo", "scope" to "user", "exists" to true),
                    ),
                    "extensions" to listOf(
                        mapOf("path" to "/home/me/.pi/agent/extensions/ext.js", "name" to "ext", "kind" to "tool"),
                    ),
                    "npmPackages" to listOf(
                        mapOf("name" to "left-pad", "version" to "1.3.0", "hasPiManifest" to false),
                        mapOf("name" to "@pi/core", "version" to "0.2.0", "hasPiManifest" to true),
                    ),
                    "localPackages" to listOf(
                        mapOf("path" to "/home/me/pi-local", "name" to "local-pkg"),
                    ),
                    "truncated" to true,
                ),
                "errors" to listOf(mapOf("path" to "/home/me/.pi/agent/x", "error" to "boom")),
            ),
        )
        assertEquals("/home/me/.pi/agent", host.agentDir)
        assertEquals(1, host.settingsPackages.size)
        assertEquals("npm:pi-demo", host.settingsPackages[0].name)
        assertEquals(Strings.t("plugin.kind.settings"), host.settingsPackages[0].kind)
        assertEquals("user", host.settingsPackages[0].detail)
        assertEquals("npm:pi-demo", host.settingsPackages[0].source)
        assertEquals(1, host.extensions.size)
        assertEquals("ext", host.extensions[0].name)
        assertEquals("/home/me/.pi/agent/extensions/ext.js", host.extensions[0].detail)
        assertEquals(1, host.localPackages.size)
        assertEquals("local-pkg", host.localPackages[0].name)
        // npmPackages：name/version/hasPiManifest（严格布尔）解析；kind 为 npm 包、detail 保留 version。
        assertEquals(2, host.npmPackages.size)
        assertEquals("left-pad", host.npmPackages[0].name)
        assertEquals("1.3.0", host.npmPackages[0].version)
        assertEquals("1.3.0", host.npmPackages[0].detail)
        assertFalse(host.npmPackages[0].hasPiManifest)
        assertEquals(Strings.t("plugin.kind.npm"), host.npmPackages[0].kind)
        assertEquals("@pi/core", host.npmPackages[1].name)
        assertEquals("0.2.0", host.npmPackages[1].version)
        assertTrue(host.npmPackages[1].hasPiManifest)
        // 口径：total 含 npm（段非空判定）；pluginTotal（插件数）不含 npm 直接装包。
        assertEquals(5, host.total)
        assertEquals(3, host.pluginTotal)
        // 阴控：只有 npmPackages 时插件数为 0（不得把 npm 直接装包算成插件），但主机段仍有条目（total>0）。
        val npmOnly = HostPlugins(npmPackages = listOf(HostPluginEntry(name = "lib", kind = "npm")))
        assertEquals(0, npmOnly.pluginTotal)
        assertEquals(1, npmOnly.total)
        assertEquals(listOf("/home/me/.pi/agent/x: boom"), host.errors)
        assertTrue(host.truncated)
    }

    @Test
    fun `hostPluginsFromPlain 坏字段降级不抛`() {
        val empty = hostPluginsFromPlain(null)
        assertTrue(empty.settingsPackages.isEmpty() && empty.extensions.isEmpty() && empty.npmPackages.isEmpty())
        assertEquals(0, empty.total)
        assertEquals(0, empty.pluginTotal)
        assertTrue(hostPluginsFromPlain("not-a-map").npmPackages.isEmpty())

        val host = hostPluginsFromPlain(
            mapOf(
                "host" to mapOf(
                    "settingsPackages" to "oops",
                    "extensions" to listOf("bad", 7, mapOf("path" to 12)),
                    "npmPackages" to listOf(
                        null,
                        "bad",
                        mapOf("name" to "", "version" to 7, "hasPiManifest" to "yes"),
                        mapOf("name" to "ok", "version" to "", "hasPiManifest" to true),
                    ),
                    "localPackages" to mapOf("a" to 1),
                    "truncated" to "true",
                ),
                "errors" to listOf("bad", 1, mapOf("error" to "no-path")),
            ),
        )
        assertTrue("坏 settingsPackages 降级为空", host.settingsPackages.isEmpty())
        assertEquals("非对象扩展项跳过", 1, host.extensions.size)
        assertEquals("12", host.extensions[0].detail)
        assertEquals(2, host.npmPackages.size)
        assertEquals(Strings.t("common.untitled"), host.npmPackages[0].name)
        assertEquals("7", host.npmPackages[0].version)
        assertFalse("hasPiManifest 只认严格布尔 true", host.npmPackages[0].hasPiManifest)
        assertEquals("ok", host.npmPackages[1].name)
        assertNull("空 version 视作缺失", host.npmPackages[1].version)
        assertTrue(host.npmPackages[1].hasPiManifest)
        assertTrue(host.localPackages.isEmpty())
        assertEquals(listOf("no-path"), host.errors)
        assertTrue(host.truncated)
    }

    @Test
    fun `npmPackageDetail 拼接版本与含 pi 清单或普通 npm 库标注`() {
        val manifest = Strings.t("settings.plugins.hasPiManifest")
        val library = Strings.t("settings.plugins.npmLibrary")
        assertEquals("v1.2.3 · $manifest", npmPackageDetail("1.2.3", true))
        assertEquals("v1.2.3 · $library", npmPackageDetail("1.2.3", false))
        assertEquals("v0.2.0 · $manifest", npmPackageDetail(" 0.2.0 ", true))
        assertEquals(library, npmPackageDetail(null, false))
        assertEquals(manifest, npmPackageDetail("  ", true))
        // 阴控：普通库不得标成含 pi 清单（两种标注必须不同且各自命中）
        assertTrue(npmPackageDetail("1.0.0", true) != npmPackageDetail("1.0.0", false))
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
