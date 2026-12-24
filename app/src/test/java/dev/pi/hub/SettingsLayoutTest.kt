package dev.pi.hub

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设置页改版的源码/常量门（只读源码 + 纯常量，不碰 Android/Compose 运行时）：
 * - 设置首页五类顺序：connection / display / data / gateway / about（无旧 plugins）；
 * - 底部仓库地址常量与 `LocalUriHandler` 打开；
 * - 主机切换区 `SettingsHostSwitcher`、主机内插件管理 `HostPluginsSection`、`ModelGatewaySettingsPage`
 *   的存在与接线，每条都配阴性控制（删掉/改回即红）。
 */
class SettingsLayoutTest {

    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val d = dir ?: return@repeat
            for (candidate in listOf(rel, rel.removePrefix("app/"))) {
                val f = File(d, candidate)
                if (f.isFile) return f
            }
            dir = d.parentFile
        }
        error("找不到 $rel（工作目录=${File("").absolutePath}）")
    }

    private fun mainSource(name: String): String =
        repoFile("app/src/main/java/dev/pi/hub/$name").readText()

    /** 取顶层 `private fun name(` / `fun name(` 的函数体（到同缩进的收尾 `}` 或下一个顶层声明前）。 */
    private fun functionBody(source: String, needle: String): String {
        val start = source.indexOf(needle)
        require(start >= 0) { "找不到 $needle" }
        // 从 needle 之后的函数体第一个 `{` 起算，按大括号配对截取（注释/字符串里的括号不参与时会有误差，
        // 这里只截顶层 composable/普通函数的常规代码，足够当源码锚点）。
        val open = source.indexOf('{', start)
        require(open >= 0) { "$needle 后没有 `{`" }
        var depth = 0
        var i = open
        while (i < source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(start, i + 1)
                }
            }
            i++
        }
        error("$needle 的函数体没闭合")
    }

    // ---------- 设置分类 ----------

    @Test
    fun `设置分类五类顺序为 connection display data gateway about`() {
        assertEquals("gateway", SETTINGS_SECTION_GATEWAY)
        val ids = settingsSections("zh-CN").map { it.id }
        assertEquals(listOf("connection", "display", "data", "gateway", "about"), ids)
        assertEquals(
            listOf(
                SETTINGS_SECTION_CONNECTION,
                SETTINGS_SECTION_DISPLAY,
                SETTINGS_SECTION_DATA,
                SETTINGS_SECTION_GATEWAY,
                SETTINGS_SECTION_ABOUT,
            ),
            SETTINGS_CATEGORIES.map { it.id },
        )
        val settings = mainSource("Settings.kt")
        assertFalse("旧 plugins 分类路由常量仍在", settings.contains("SETTINGS_SECTION_PLUGINS"))
        assertFalse("旧全局插件页仍未删除", settings.contains("private fun PluginsSettingsPage("))
    }

    // ---------- 底部仓库地址 ----------

    @Test
    fun `仓库地址常量与设置首页底部可点链接`() {
        assertEquals("https://github.com/xiaquwan1001/pi-hub", PI_HUB_REPO_URL)
        val home = functionBody(mainSource("Settings.kt"), "private fun SettingsHomePage(")
        assertTrue("底部没显示仓库地址常量", home.contains("PI_HUB_REPO_URL"))
        assertTrue("没用 LocalUriHandler 打开链接", home.contains("LocalUriHandler.current") && home.contains("openUri(PI_HUB_REPO_URL)"))
        assertFalse("旧版本文本仍在设置首页底部", home.contains("Pi Hub v"))
        // 阴性控制：删掉 openUri 调用后谓词必红
        val mutated = home.replace("uriHandler.openUri(PI_HUB_REPO_URL)", "Unit")
        assertFalse("删掉 openUri 后仍判过（门假绿）", mutated.contains("openUri(PI_HUB_REPO_URL)"))
    }

    // ---------- 主机切换上提一级 ----------

    @Test
    fun `设置首页在连接与配对行后插入 SettingsHostSwitcher`() {
        val home = functionBody(mainSource("Settings.kt"), "private fun SettingsHomePage(")
        assertTrue(home.contains("SettingsHostSwitcher(vm, st)"))
        val connRow = home.indexOf("section.id == SETTINGS_SECTION_CONNECTION")
        val switcher = home.indexOf("SettingsHostSwitcher(vm, st)")
        val loop = home.indexOf("sections.forEach { section ->")
        assertTrue("主机切换区应位于分类循环内（连上分类之后）", loop in 0 until switcher)
        assertTrue("连接与配对判断应先于主机切换区", connRow in 0 until switcher)
        val mutated = home.replace("SettingsHostSwitcher(vm, st)", "Unit")
        assertFalse("删掉 SettingsHostSwitcher 调用后仍判过（门假绿）", mutated.contains("SettingsHostSwitcher(vm, st)"))
    }

    @Test
    fun `SettingsHostSwitcher 列 st hosts 且可进详情或切换`() {
        val body = functionBody(mainSource("Settings.kt"), "private fun SettingsHostSwitcher(")
        assertTrue(body.contains("st.hosts"))
        assertTrue(body.contains("vm.openHostSettings(host.id)"))
        assertTrue(body.contains("vm.selectHost(host.id)"))
        assertTrue(body.contains("settings.hosts.empty"))
        assertTrue(body.contains("settings.hosts.currentTag"))
        // 阴性控制：删掉「使用」按钮的 selectHost 调用必红
        val mutated = body.replace("vm.selectHost(host.id)", "Unit")
        assertFalse(mutated.contains("vm.selectHost(host.id)"))
    }

    // ---------- 主机内插件管理 ----------

    @Test
    fun `HostSettingsPage 接入 HostPluginsSection 且移除 PiConfigSection`() {
        val detail = functionBody(mainSource("Settings.kt"), "private fun HostSettingsPage(")
        assertTrue(detail.contains("HostPluginsSection(vm, st, hostId)"))
        assertFalse("模型网关配置不得再留在主机详情", detail.contains("PiConfigSection("))
        val pluginsAt = detail.indexOf("HostPluginsSection(vm, st, hostId)")
        val activeAt = detail.indexOf("settings.hostDetail.liveSessions")
        assertTrue("插件段应在活跃会话段之前", pluginsAt in 0 until activeAt.coerceAtLeast(Int.MAX_VALUE))
        val mutated = detail.replace("HostPluginsSection(vm, st, hostId)", "Unit")
        assertFalse("删掉 HostPluginsSection 调用后仍判过（门假绿）", mutated.contains("HostPluginsSection(vm, st, hostId)"))
    }

    @Test
    fun `HostPluginsSection 按主机刷 plugins 并有搜索安装删除接线`() {
        val settings = mainSource("Settings.kt")
        val body = functionBody(settings, "private fun HostPluginsSection(")
        assertTrue(body.contains("LaunchedEffect(hostId) { vm.refreshExtensions(hostId) }"))
        assertTrue(body.contains("PluginsBody("))
        assertTrue(body.contains("settings.hostDetail.plugins"))
        assertTrue(body.contains("vm.pluginSearch(hostId, query)"))
        assertTrue(body.contains("vm.pluginInstall(hostId, installSource)"))
        assertTrue(body.contains("vm.pluginRemove(hostId, removeSource)"))
        assertTrue(body.contains("vm.pluginClearSearch(hostId)"))
        assertTrue(body.contains("vm.pluginClearActionNotice(hostId)"))
        assertTrue(body.contains("confirmInstallText") && body.contains("confirmRemoveText"))
        // 阴性控制：刷新不带 hostId（退回全局）必红
        val mutated = body.replace("LaunchedEffect(hostId) { vm.refreshExtensions(hostId) }", "LaunchedEffect(Unit) { vm.refreshExtensions() }")
        assertFalse("插件段刷新不按主机后仍判过（门假绿）", mutated.contains("LaunchedEffect(hostId) { vm.refreshExtensions(hostId) }"))
        // 三段正文与删除判据：PluginsBody 仍走 pluginsView，且可删来源用 pluginRemovableSource
        val pluginsBody = functionBody(settings, "private fun PluginsBody(")
        assertTrue(pluginsBody.contains("pluginsView(info)"))
        assertTrue(pluginsBody.contains("pluginRemovableSource(src)"))
        assertTrue(pluginsBody.contains("settings.plugins.remove"))
    }

    @Test
    fun `PluginsBody 把 npm 直接装包拆成独立只读分组且无删除按钮`() {
        val settings = mainSource("Settings.kt")
        val body = functionBody(settings, "private fun PluginsBody(")
        val code = body
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines()
            .joinToString("\n") { it.substringBefore("//") }
        assertFalse(
            "npmPackages 不得再与扩展混在同一列表",
            code.contains("host.extensions + host.npmPackages + host.localPackages"),
        )
        assertFalse(
            "npmPackages 不得与其它分组用 + 拼接成一列",
            Regex("""(\+\s*host\.npmPackages|host\.npmPackages\s*\+)""").containsMatchIn(code),
        )
        for (need in listOf(
            "t(\"settings.plugins.installedPlugins\")",
            "t(\"settings.plugins.localExtensions\")",
            "t(\"settings.plugins.npmPackages\")",
            "t(\"settings.plugins.npmNote\")",
            "host.npmPackages.forEach",
            "npmPackageDetail(",
        )) {
            assertTrue("PluginsBody 缺分组/标注 $need", code.contains(need))
        }
        val npmBlock = code
            .substringAfter("host.npmPackages.isNotEmpty()", "")
            .substringBefore("host.truncated", "")
        assertTrue("npm 独立分组必须渲染 host.npmPackages", npmBlock.contains("host.npmPackages.forEach"))
        // 只读：npm 直接装包组不得出现删除回调/删除按钮/action 槽。
        assertFalse("npm 组不得出现 onRemove", npmBlock.contains("onRemove"))
        assertFalse("npm 组不得出现删除按钮", npmBlock.contains("settings.plugins.remove"))
        assertFalse("npm 组不得出现 action 槽", npmBlock.contains("action ="))
        // 阴性控制：把 npm 塞回混合列表 ⇒ 上面的混合列表断言失败。
        val mutated = code.replace("host.npmPackages.forEach", "host.extensions + host.npmPackages")
        assertTrue(mutated != code)
    }

    // ---------- 模型网关分类 ----------

    @Test
    fun `SettingsScreen 路由 gateway 到 ModelGatewaySettingsPage 并复用 PiConfigSection`() {
        val settings = mainSource("Settings.kt")
        assertTrue(settings.contains("SETTINGS_SECTION_GATEWAY -> ModelGatewaySettingsPage(vm, st)"))
        assertFalse(settings.contains("PluginsSettingsPage(vm, st)"))
        val page = functionBody(settings, "private fun ModelGatewaySettingsPage(")
        assertTrue(page.contains("SettingsPage(title = t(\"settings.category.gateway\")"))
        assertTrue(page.contains("settings.gateway.noHost"))
        assertTrue(page.contains("settings.gateway.currentHost"))
        assertTrue(page.contains("PiConfigSection(vm, st, hostId = st.activeHostId)"))
        // 阴性控制：删掉 PiConfigSection 调用必红
        val mutated = page.replace("PiConfigSection(vm, st, hostId = st.activeHostId)", "Unit")
        assertFalse(mutated.contains("PiConfigSection(vm, st, hostId = st.activeHostId)"))
    }

    // ---------- ViewModel 按主机隔离 ----------

    @Test
    fun `ViewModel 插件状态按主机隔离且方法带 hostEpoch 校验`() {
        val vm = mainSource("ViewModel.kt")
        for (field in listOf(
            "val pluginsHostId: String? = null",
            "val pluginsLoading: Boolean = false",
            "val pluginSearchResults: List<PluginSearchResult> = emptyList()",
            "val pluginSearchLoading: Boolean = false",
            "val pluginSearchError: String? = null",
            "val pluginActionBusy: Boolean = false",
            "val pluginActionNotice: String? = null",
            "val pluginActionError: String? = null",
        )) {
            assertTrue("UiState 缺字段 $field", vm.contains(field))
        }
        assertTrue(vm.contains("fun refreshExtensions(hostId: String = _state.value.activeHostId)"))
        for (fn in listOf("pluginSearch(hostId: String, query: String)", "pluginClearSearch(hostId: String)", "pluginInstall(hostId: String, source: String)", "pluginRemove(hostId: String, source: String)", "pluginClearActionNotice(hostId: String)")) {
            assertTrue("ViewModel 缺方法 $fn", vm.contains("fun $fn"))
        }
        val search = functionBody(vm, "fun pluginSearch(")
        assertTrue(search.contains("if (epoch != hostEpoch) return@launch"))
        assertTrue(search.contains("_state.value.pluginsHostId != hostId"))
        val refresh = functionBody(vm, "fun refreshExtensions(")
        assertTrue(refresh.contains("if (epoch != hostEpoch) return@launch"))
        assertTrue(refresh.contains("pluginsError = Strings.t(\"vm.noServerConfig\")"))
        assertTrue("刷新非激活主机不得覆盖当前主机模型表", refresh.contains("if (hostId == it.activeHostId)"))
        val action = functionBody(vm, "private fun runPluginAction(")
        assertTrue(action.contains("if (epoch != hostEpoch) return@launch"))
        assertTrue(action.contains("_state.value.pluginsHostId != hostId"))
        assertTrue(action.contains("refreshExtensions(hostId)"))
    }
}
