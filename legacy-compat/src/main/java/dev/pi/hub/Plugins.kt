package dev.pi.hub

/**
 * 插件总览视图（dual-client-align-r2 B-16 / R2-06；U3=A：web 补三段只读，android 抽同参纯函数）。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `PluginsTest`；数据源仍是 `PluginsInfo`
 * （`GET /v1/plugins` + `GET /v1/extensions`，无新协议字段）。渲染层（Settings.kt 插件页）只按
 * 返回的三段画，不自己判 legacy/空段；与网页 `pi-hub-web/model-plugins.js#pluginsView` 同值
 * （跨端夹具 `plugins-view-*`）。
 */

/** 三段之一：[empty] = 这一段真的没有内容；[oldServerUnknown] = 旧服务端没有该段数据（不能伪装成 empty）。 */
internal data class PluginsViewSection(
    val id: String,
    val titleKey: String,
    val empty: Boolean,
    val oldServerUnknown: Boolean,
)

/** 插件总览视图：[warningKey] 非空（旧服务端）时渲染层要显式标注降级。 */
internal data class PluginsView(
    val legacy: Boolean,
    val warningKey: String?,
    val sections: List<PluginsViewSection>,
)

/**
 * 主机已安装的 settings 包条目是否允许从客户端删除（服务端 `plugins-remove` 只认外部来源）。
 * 可删来源：`npm:` / `git:github.com/` / `https://github.com/` 开头（与服务端 normalizePluginSource 白名单同口径）；
 * 本地路径、其他 git 主机、空值等一律不可删。
 */
internal fun pluginRemovableSource(source: String?): Boolean {
    val s = source?.trim().orEmpty()
    if (s.isEmpty()) return false
    return s.startsWith("npm:", ignoreCase = true) ||
        s.startsWith("git:github.com/", ignoreCase = true) ||
        s.startsWith("https://github.com/", ignoreCase = true)
}

/** 插件搜索结果的来源分类（npm / GitHub）→ i18n 键；未知类型返回 null（调用方回退显示原值）。 */
internal fun pluginKindLabelKey(kind: String?): String? = when (kind?.trim()?.lowercase()) {
    "npm" -> "settings.plugins.kind.npm"
    "git", "github" -> "settings.plugins.kind.github"
    else -> null
}

/** 插件操作/搜索的 HTTP 错误码 → 文案键（null = 交给调用方用兜底键或服务端消息）。 */
internal fun pluginErrorKey(httpCode: Int?, errorCode: String?): String? = when {
    httpCode == 403 || errorCode == "operator_required" -> "settings.plugins.errOperator"
    httpCode == 409 || errorCode == "plugin_operation_busy" -> "settings.plugins.errBusy"
    errorCode == "no_route" -> "error.client.oldServer404"
    httpCode == 404 && errorCode != "plugin_not_installed" -> "error.client.oldServer404"
    httpCode == 404 || errorCode == "plugin_not_installed" -> "settings.plugins.errNotFound"
    httpCode == 400 || errorCode == "invalid_plugin_source" || errorCode == "invalid_plugin_query" -> "settings.plugins.errSource"
    errorCode == "plugin_search_failed" -> "settings.plugins.errSearch"
    errorCode == "plugin_install_failed" -> "settings.plugins.errInstall"
    errorCode == "plugin_remove_failed" -> "settings.plugins.errRemove"
    else -> null
}

/**
 * 单条插件搜索结果的纯归一（`GET /v1/plugins/search` 的 `results[]`）：空 source 丢弃（null），
 * name 空时退回 source，version/description 去空白后空串算 null。
 */
internal fun pluginSearchResultOf(
    source: String?,
    name: String?,
    kind: String?,
    version: String? = null,
    description: String? = null,
): PluginSearchResult? {
    val src = source?.trim().orEmpty()
    if (src.isEmpty()) return null
    return PluginSearchResult(
        source = src,
        name = name?.trim().orEmpty().ifEmpty { src },
        kind = kind?.trim().orEmpty(),
        version = version?.trim()?.takeIf { it.isNotEmpty() },
        description = description?.trim()?.takeIf { it.isNotEmpty() },
    )
}

/** 三段唯一顺序与标题键（主机已安装 → 本机 hub 已加载 → 客户端接入点）。 */
internal val PLUGINS_SECTION_TABLE: List<Pair<String, String>> = listOf(
    "host" to "settings.plugins.hostInstalled",
    "hub" to "settings.plugins.hubLoaded",
    "clients" to "settings.plugins.clientPoints",
)

/**
 * 插件总览三段视图。
 *
 * - `legacy = true`（旧服务端没有 `/v1/plugins`）：告警键 `settings.plugins.oldServer`；host / clients
 *   两段标 `oldServerUnknown` 且**不判空**（未知不能伪装成 empty），hub 段仍按 `extensions` 是否为空判空；
 * - `legacy = false`：三段按各自数据是否为空判空，空段由渲染层给空态文案（不占位、不伪装有内容）。
 */
internal fun pluginsView(info: PluginsInfo?): PluginsView {
    val legacy = info?.legacy == true
    val hostEmpty = if (legacy) false else (info?.host?.total ?: 0) <= 0
    val hubEmpty = (info?.hub?.extensions?.size ?: 0) == 0
    val clientsEmpty = if (legacy) false else (info?.clientIntegrationPoints?.size ?: 0) == 0
    val emptyOf = mapOf("host" to hostEmpty, "hub" to hubEmpty, "clients" to clientsEmpty)
    return PluginsView(
        legacy = legacy,
        warningKey = if (legacy) "settings.plugins.oldServer" else null,
        sections = PLUGINS_SECTION_TABLE.map { (id, titleKey) ->
            PluginsViewSection(
                id = id,
                titleKey = titleKey,
                empty = emptyOf.getValue(id),
                oldServerUnknown = legacy && id != "hub",
            )
        },
    )
}
