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
