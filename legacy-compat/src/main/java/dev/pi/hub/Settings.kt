package dev.pi.hub


/** 五类的路由 id（放 `UiState.settingsSection`，null = 设置首页）。 */
internal const val SETTINGS_SECTION_CONNECTION = "connection"
internal const val SETTINGS_SECTION_DISPLAY = "display"
internal const val SETTINGS_SECTION_DATA = "data"
internal const val SETTINGS_SECTION_GATEWAY = "gateway"
internal const val SETTINGS_SECTION_ABOUT = "about"

/**
 * 设置首页的一行：路由 id + 标题键 + 「这里面有什么」键（i18n-r1：文案在 [Strings] 表，
 * 首页组合期 `t(key)` 取值，随 locale 切换；键而不是字面量 ⇒ 英文界面下也能按 key 查表）。
 */
internal data class SettingsCategory(val id: String, val titleKey: String, val subtitleKey: String)

/**
 * 五类分组（顺序 = 用户从「要连上」到「看更新」的路径）。
 *
 * 「连接与配对」的副标题别写成「… / 服务器运维」：gate B1 用这个子串判「独立运维分类还在不在」
 * （PLAN §4；运维已并入主机详情，见 [HostSettingsPage]）。
 */
internal val SETTINGS_CATEGORIES: List<SettingsCategory> = listOf(
    SettingsCategory(SETTINGS_SECTION_CONNECTION, "settings.category.connection", "settings.category.connection.subtitle"),
    SettingsCategory(SETTINGS_SECTION_DISPLAY, "settings.category.display", "settings.category.display.subtitle"),
    SettingsCategory(SETTINGS_SECTION_DATA, "settings.category.data", "settings.category.data.subtitle"),
    // 模型网关从主机详情独立成设置分类（只配置当前激活主机的模型与网关）。
    SettingsCategory(SETTINGS_SECTION_GATEWAY, "settings.category.gateway", "settings.category.gateway.subtitle"),
    SettingsCategory(SETTINGS_SECTION_ABOUT, "settings.category.about", "settings.category.about.subtitle"),
)
