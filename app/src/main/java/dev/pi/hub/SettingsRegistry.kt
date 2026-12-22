package dev.pi.hub

/**
 * 设置项注册表（dual-client-align-r2 B-15 / R2-05 + R2-16；U9 逐项裁定见 `RULINGS.md` §2）。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `SettingsRegistryTest`；与网页
 * `pi-hub-web/model-settings.js#settingsSections` / `#settingsItemRegistry` 同序（跨端夹具 `settings-*`）。
 * 壳（弹层 / 多页）仍由各端自选，这里只冻结分类顺序与逐项白名单。
 */

/** 设置首页一个分类：[id] 是路由键，[titleKey] 是 i18n 键，[title] 是当前 locale 下的标题文本。 */
internal data class SettingsSection(val id: String, val titleKey: String, val title: String)

/**
 * 逐项注册表一行：这项设置在哪个端有入口。
 * `fontFollowSystem` 的 `web = false` 是 2026-12-20 冻结的**仅 android 反向门**（浏览器不暴露系统字号缩放 API）。
 */
internal data class SettingsItem(val id: String, val web: Boolean, val android: Boolean)

/** 唯一有序设置分类表（id → 标题键）：连接与配对 → 显示 → 数据与缓存 → 模型网关 → 关于与教程。 */
internal val SETTINGS_SECTION_TABLE: List<Pair<String, String>> = listOf(
    "connection" to "settings.category.connection",
    "display" to "settings.category.display",
    "data" to "settings.category.data",
    "gateway" to "settings.category.gateway",
    "about" to "settings.category.about",
)

/** 逐项白名单（U9 裁定落成字段表；与 web `SETTINGS_ITEM_TABLE` 逐项同值）。 */
internal val SETTINGS_ITEM_TABLE: List<SettingsItem> = listOf(
    SettingsItem("sendModeDefault", web = true, android = true),
    SettingsItem("cacheEnabled", web = true, android = true),
    SettingsItem("cacheRetentionDays", web = true, android = true),
    SettingsItem("unreadCleanupDays", web = true, android = true),
    SettingsItem("hiddenWorkspacesRestore", web = true, android = true),
    SettingsItem("fontFollowSystem", web = false, android = true),
)

/**
 * 设置分类表：按 [locale] 取标题（缺省当前生效 locale；未知 locale 与 [Strings.tAt] 同一回退口径）。
 * 每项都带 `titleKey`，所以渲染层不必自己拼键名。
 */
internal fun settingsSections(locale: String = Strings.locale): List<SettingsSection> =
    SETTINGS_SECTION_TABLE.map { (id, titleKey) ->
        SettingsSection(id = id, titleKey = titleKey, title = Strings.tAt(locale, titleKey))
    }

/** 逐项注册表（拷贝，防调用方改常量）。 */
internal fun settingsItemRegistry(): List<SettingsItem> = SETTINGS_ITEM_TABLE.toList()
