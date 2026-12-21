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
}
