package dev.pi.hub

import java.io.File

/**
 * 按主机分域的 prefs **唯一落点**（user-todo-20261222 R6，设计见 ANDROID-HOST-ISOLATION-RESEARCH.md §3）。
 *
 * 为什么要有这个文件：`Prefs` 过去是「逐键 opt-in 按主机分域」—— `workspaces`/`knownCwds` 走
 * `scopedLines`，而 `recentCwds`/`drafts`/`pinnedSessions` 等仍是裸全局键，新增一个键忘了分域就静默
 * 跨主机串数据（dispatch-r11 H1 修了工作区、用户 2026-12-22 又报「快速开始工作路径联想串台」）。
 * 现在：
 *
 * 1. [PREF_SCOPE_TABLE] 是**所有** prefs 键的归属声明（HOST / GLOBAL / LEGACY_MIRROR）；`PrefScopeTableTest`
 *    扫 `Api.kt` 的裸 `p.getX()/putX()` 字面量逐个核对 —— 没登记的新键、以及 HOST 键被裸读裸写都判红。
 * 2. 属于主机的键只允许经 [HostScopedPrefs] 读写：键形 `<base>.<hostId>`（[PrefsKeys.scoped]），
 *    legacy 全局键只在「单主机 + 本机键缺失」时只读回落，首个主机一次性迁过来（legacy 保留不删）。
 * 3. [HostScopedPrefs] 不碰 Android（[ScopedKv] 是只有 7 个方法的小接口），JVM 单测可以拿一个
 *    内存假块直接跑「双主机 A/B 交替」「改地址保数据」「删主机清干净」「legacy 迁移首主机」。
 *
 * 范围口径（D1–D8，父会话 2026-12-22 裁定）：
 * - scope = `hostId`（改地址不换 scope，删主机清 scope；绝不拿 baseUrl 当键）；
 * - 纯客户端偏好（排序档 / 字号 / 主题 / 自动已读 / 发送方式 / 端口 / 自动选路 / 未读清理节奏 / 更新）
 *   保持 GLOBAL（D3），在下表里显式登记，**不是**遗漏；
 * - legacy 全局键只迁首主机 `hosts.firstOrNull()`，多主机不回落（D4）；
 * - 旧 `drafts` 键迁首主机后旧键保留只读不写（D5）。
 */

/** 一条 prefs 键的归属（见 [PREF_SCOPE_TABLE]）。 */
internal enum class PrefScope {
    /** 必须按主机分域：键形 `<base>.<hostId>`，只允许经 [HostScopedPrefs] 读写。 */
    HOST,

    /** 纯客户端偏好 / 主机注册表：全局一份，跨主机共享。 */
    GLOBAL,

    /** 单主机时代的 legacy 镜像键（无主机时它就是唯一真源；有主机时只作为回落/镜像）。 */
    LEGACY_MIRROR,
}

/**
 * prefs 键名 → 归属的**声明式清单**（唯一清单，新增键必须登记；`PrefScopeTableTest` 强制）。
 *
 * 键名是「base」：HOST 键实际落盘的键名是 `<base>.<hostId>`（[PrefsKeys.scoped]）。
 */
internal val PREF_SCOPE_TABLE: Map<String, PrefScope> = mapOf(
    // ---- HOST：路径 / 工作区（dispatch-r11 H1 已分域，R6 收口到统一层） ----
    "workspaces" to PrefScope.HOST,
    "hiddenWorkspaces" to PrefScope.HOST,
    "knownCwds" to PrefScope.HOST,
    // ---- HOST：R6 本次收口（原来都是裸全局键） ----
    "recentCwds" to PrefScope.HOST,
    "activeCwd" to PrefScope.HOST,
    "pinnedSessions" to PrefScope.HOST,
    "pinnedWorkspaces" to PrefScope.HOST,
    "workspaceGroups" to PrefScope.HOST,
    "collapsedWorkspaces" to PrefScope.HOST,
    "drafts" to PrefScope.HOST,
    "draftEdits" to PrefScope.HOST,
    "readAt" to PrefScope.HOST,
    "processFolded" to PrefScope.HOST,
    "pendingModel" to PrefScope.HOST,
    // ---- HOST：身份 / 凭据 / 地址表（r13 C4、tls-pinning-r1 已分域） ----
    "token" to PrefScope.HOST,
    "deviceToken" to PrefScope.HOST,
    "deviceId" to PrefScope.HOST,
    "deviceName" to PrefScope.HOST,
    "pairedAt" to PrefScope.HOST,
    "tlsFingerprint" to PrefScope.HOST,
    "addresses" to PrefScope.HOST,
    // ---- GLOBAL：纯客户端偏好（D3 裁定保持全局；跨端 web 也是全局默认） ----
    "drawerSortMode" to PrefScope.GLOBAL,
    "autoRead" to PrefScope.GLOBAL,
    "streamingSendMode" to PrefScope.GLOBAL,
    "defaultPort" to PrefScope.GLOBAL,
    "autoAddress" to PrefScope.GLOBAL,
    "unreadClearDays" to PrefScope.GLOBAL,
    "lastUnreadClearAt" to PrefScope.GLOBAL,
    "fontScale" to PrefScope.GLOBAL,
    "fontScaleManual" to PrefScope.GLOBAL,
    "themeMode" to PrefScope.GLOBAL,
    "localeMode" to PrefScope.GLOBAL,
    "queueReorderWarned" to PrefScope.GLOBAL,
    "lastSeenVersion" to PrefScope.GLOBAL,
    "firstRunDismissed" to PrefScope.GLOBAL,
    "pihub_auto_update" to PrefScope.GLOBAL,
    "pihub_update_interval" to PrefScope.GLOBAL,
    "pihub_last_update_check" to PrefScope.GLOBAL,
    "pihub_cache_sessions" to PrefScope.GLOBAL,
    "pihub_cache_retention_days" to PrefScope.GLOBAL,
    // ---- GLOBAL：主机注册表本身（多主机的唯一真源） ----
    "hosts" to PrefScope.GLOBAL,
    "activeHost" to PrefScope.GLOBAL,
    // ---- LEGACY_MIRROR：单主机时代的全局镜像（回退旧 APK / 首连页无主机时用） ----
    "baseUrl" to PrefScope.LEGACY_MIRROR,
    "cwd" to PrefScope.LEGACY_MIRROR,
    "hostAddresses" to PrefScope.LEGACY_MIRROR,
)

/** 查表：键名不在表里 ⇒ null（`PrefScopeTableTest` 会把它判红）。 */
internal fun prefScopeOf(base: String): PrefScope? = PREF_SCOPE_TABLE[base]

/**
 * 删一台主机时要移除的 prefs 键：键形 `<base>.<hostId>` 的那些（hostId 后缀精确匹配）。
 * legacy 全局键与别的台一律不动。
 */
internal fun hostScopedKeysOf(allKeys: Set<String>, hostId: String): List<String> {
    if (hostId.isBlank()) return emptyList()
    val suffix = ".$hostId"
    return allKeys.filter { it.endsWith(suffix) }.sorted()
}

/**
 * 删主机时要一并清掉的按主机分目录的本机缓存（R6 D7 / host-settings-r1 G8）：
 * `filesDir/history-cache/<cacheHostDirName(hostId)>` 与 `cacheDir/hub-images/<cacheHostDirName(hostId)>`。
 * 纯路径计算（[cacheHostDirName] 已保证单层名字），删目录由调用方在 IO 上做。
 */
internal fun hostCacheDirPaths(filesDir: File, cacheDir: File, hostId: String): List<File> {
    val dirName = cacheHostDirName(hostId)
    return listOf(
        File(File(filesDir, HISTORY_CACHE_DIR_NAME), dirName),
        File(File(cacheDir, "hub-images"), dirName),
    )
}

/**
 * prefs 的最小读写面（`SharedPreferences` 的 7 个方法子集）：让 [HostScopedPrefs] 在 JVM 单测里
 * 能用内存假块跑真行为（[Prefs] 里有一个 `p` 的适配器）。
 */
internal interface ScopedKv {
    fun contains(key: String): Boolean
    fun getString(key: String): String
    fun putString(key: String, value: String)
    fun getStringSet(key: String): Set<String>
    fun putStringSet(key: String, value: Set<String>)
    fun allKeys(): Set<String>
    fun remove(key: String)
}

/**
 * 按主机分域读写（唯一落点）：所有 [PrefScope.HOST] 键都必须经这里。
 *
 * 读：`<base>.<hostId>` 优先；只在「本机键不存在 + 总共只有一台主机」时只读回落 legacy `<base>`
 *     （[PrefsKeys.shouldReadLegacy]；多主机不回落，否则新加的 B 会读到旧单主机时代 A 的值）。
 * 迁：首个主机在首次读取时把 legacy 全局键搬一份到 `<base>.<hostId>`（[PrefsKeys.shouldMigrateLegacy]，
 *     幂等、legacy 保留不删）；[raw] 的 `legacyTransform` 允许像 `drafts` 那样顺手把值里的键也改写。
 * 写：只落 `<base>.<hostId>`（无主机时 `<base>` 本身就是 legacy 键，与 [PrefsKeys.scoped] 同口径）。
 * 删：[clearHost] 清掉该 hostId 的**全部** scoped 键，不碰 legacy / 全局 / 别的台。
 */
internal class HostScopedPrefs(
    private val kv: ScopedKv,
    private val hostId: () -> String?,
    private val hostCount: () -> Int,
    private val firstHostId: () -> String?,
) {
    private fun isFirstHost(id: String?): Boolean = !id.isNullOrBlank() && id == firstHostId()

    /** 首个主机的一次性 legacy 迁移（字符串值）；返回是否搬了。 */
    private fun migrateLegacyString(base: String, id: String?, transform: (String) -> String) {
        val scopedKey = PrefsKeys.scoped(base, id)
        if (kv.contains(scopedKey) || !kv.contains(base)) return
        if (!PrefsKeys.shouldMigrateLegacy(id, isFirstHost(id), scopedKeyExists = false, legacyKeyExists = true)) return
        kv.putString(scopedKey, transform(kv.getString(base)))
    }

    /**
     * 读原始字符串：本机键存在就返回它；否则单主机时回落 legacy；都没有 ⇒ null。
     * [legacyTransform] 只在把 legacy 值**搬进**本机键时作用一次（`drafts` 用它改写草稿键）。
     */
    fun raw(base: String, legacyTransform: (String) -> String = { it }): String? {
        val id = hostId()
        migrateLegacyString(base, id, legacyTransform)
        val scopedKey = PrefsKeys.scoped(base, id)
        val legacy = PrefsKeys.shouldReadLegacy(id, !kv.contains(scopedKey), hostCount())
        val key = if (legacy) base else scopedKey
        return if (kv.contains(key)) kv.getString(key) else null
    }

    fun string(base: String, default: String = ""): String = raw(base) ?: default

    fun putString(base: String, value: String) {
        kv.putString(PrefsKeys.scoped(base, hostId()), value)
    }

    /** 多行列表（`\n` 分隔，空行丢弃）：`recentCwds`/`workspaces`/`knownCwds` 同一口径。 */
    fun lines(base: String): List<String> = (raw(base) ?: "").split("\n").filter { it.isNotBlank() }

    fun putLines(base: String, value: List<String>) = putString(base, value.joinToString("\n"))

    /** `StringSet` 形态（`hiddenWorkspaces`/`collapsedWorkspaces`）：迁移与回落口径同 [raw]。 */
    fun pathSet(base: String): Set<String> {
        val id = hostId()
        val scopedKey = PrefsKeys.scoped(base, id)
        if (!kv.contains(scopedKey) && kv.contains(base) &&
            PrefsKeys.shouldMigrateLegacy(id, isFirstHost(id), scopedKeyExists = false, legacyKeyExists = true)
        ) {
            kv.putStringSet(scopedKey, kv.getStringSet(base))
        }
        val legacy = PrefsKeys.shouldReadLegacy(id, !kv.contains(scopedKey), hostCount())
        val key = if (legacy) base else scopedKey
        return if (kv.contains(key)) kv.getStringSet(key) else emptySet()
    }

    fun putPathSet(base: String, value: Set<String>) {
        kv.putStringSet(PrefsKeys.scoped(base, hostId()), value)
    }

    /** 删一台主机的全部 scoped 键（`<base>.<hostId>`）；返回被删的键（调用方/单测可核对）。 */
    fun clearHost(id: String): List<String> {
        val doomed = hostScopedKeysOf(kv.allKeys(), id)
        doomed.forEach { kv.remove(it) }
        return doomed
    }
}
