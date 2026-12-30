package dev.pi.hub

/**
 * 自动检查更新的纯逻辑（PLAN mobile-r4 C6）。
 *
 * 这里刻意只用 Kotlin 标准库：版本比较与「是否该查了」的判定要能在 JVM 单测里跑
 * （[dev.pi.hub.UpdateTest]），不依赖 Android API。
 */

/** 频率四选一；[id] 是 SharedPreferences 里存的值，改名等于让用户的选择失效。 */
enum class UpdateInterval(val id: String) {
    LAUNCH("launch"),
    DAILY("daily"),
    WEEKLY("weekly"),
    OFF("off"),
    ;

    /** 显示文案（i18n）：按 [id] 查 `update.interval.<id>` 键，切语言即变。 */
    val label: String get() = Strings.t("update.interval.$id")

    companion object {
        fun fromId(raw: String?): UpdateInterval =
            entries.firstOrNull { it.id == raw?.trim()?.lowercase() } ?: DEFAULT_UPDATE_INTERVAL
    }
}

/** 默认：开、每天（C6）。 */
const val DEFAULT_AUTO_UPDATE: Boolean = true
val DEFAULT_UPDATE_INTERVAL: UpdateInterval = UpdateInterval.DAILY

private const val DAY_MS = 24 * 60 * 60 * 1000L

/**
 * 版本比较（semver 简化：`x.y.z` + 可选 `-pre`），返回 -1 / 0 / 1。
 * - 逐段比数字，缺的段按 0 补（`0.2` == `0.2.0`）；
 * - 同 base 时预发布低于正式版（`0.3.0-rc1` < `0.3.0`）；
 * - 两边都是预发布就按字符串比（够用：只用来判断「有没有新版」）。
 */
fun compareVersions(a: String, b: String): Int {
    val (aNumbers, aPre) = splitVersion(a)
    val (bNumbers, bPre) = splitVersion(b)
    for (i in 0 until maxOf(aNumbers.size, bNumbers.size)) {
        val x = aNumbers.getOrElse(i) { 0 }
        val y = bNumbers.getOrElse(i) { 0 }
        if (x != y) return if (x < y) -1 else 1
    }
    if (aPre == null && bPre == null) return 0
    if (aPre == null) return 1
    if (bPre == null) return -1
    return aPre.compareTo(bPre).coerceIn(-1, 1)
}

/** 去掉可选的 `v` 前缀，按第一个 `-` 切成「数字段」和「预发布标记」。 */
private fun splitVersion(raw: String): Pair<List<Int>, String?> {
    val s = raw.trim().removePrefix("v").removePrefix("V")
    val dash = s.indexOf('-')
    val base = if (dash >= 0) s.substring(0, dash) else s
    val pre = if (dash >= 0) s.substring(dash + 1).trim().ifBlank { null } else null
    val numbers = base.split('.').map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    return numbers to pre
}

/**
 * 自动检查更新的决策结果（dual-client-align-r2 B-21 / R-3；跨端夹具 `update-decision-*` 的期望形状 `{due}`）。
 */
internal data class UpdateDecision(val due: Boolean)

/**
 * 现在该不该自动检查更新（与网页 `pi-hub-web/model-update.js#updateDecision` 同值）：
 *
 * - `off = true` ⇒ 永不到期（`{due:false}`）；
 * - 从没查过（`lastCheckedAt <= 0`）或时钟回拨（`now < lastCheckedAt`）⇒ 到期；
 * - 间隔 ≤ 0 / 非法 ⇒ 到期（不把用户锁在「永不检查」上）；
 * - 其余 = `now - lastCheckedAt >= intervalMs`（边界相等算到期）。
 */
internal fun updateDecision(
    now: Long,
    lastCheckedAt: Long,
    intervalMs: Long,
    off: Boolean = false,
): UpdateDecision {
    if (off) return UpdateDecision(false)
    if (lastCheckedAt <= 0L) return UpdateDecision(true)
    if (now < lastCheckedAt) return UpdateDecision(true)
    if (intervalMs <= 0L) return UpdateDecision(true)
    return UpdateDecision(now - lastCheckedAt >= intervalMs)
}

/**
 * 现在该不该自动检查更新。
 *
 * @param lastCheckedMs 上次成功检查的时刻（epoch millis；0 / 负数 = 从没查过）
 * @param interval 用户选的频率
 * @param nowMs 现在
 * @param launchAtMs 本次进程启动时刻；`启动时` 档据此判定「这次启动后还没查过」。
 *        传 null（无进程启动概念时）就当已到期。
 *
 * 时钟回拨（now < lastChecked）按「该查了」处理：否则把系统时间往回调一天就能让检查停摆一天。
 */
fun isUpdateDue(
    lastCheckedMs: Long,
    interval: UpdateInterval,
    nowMs: Long,
    launchAtMs: Long? = null,
): Boolean {
    if (interval == UpdateInterval.OFF) return false
    if (lastCheckedMs <= 0L) return true
    if (nowMs < lastCheckedMs) return true
    return when (interval) {
        UpdateInterval.LAUNCH -> launchAtMs == null || lastCheckedMs < launchAtMs
        UpdateInterval.DAILY -> updateDecision(nowMs, lastCheckedMs, DAY_MS).due
        UpdateInterval.WEEKLY -> updateDecision(nowMs, lastCheckedMs, 7 * DAY_MS).due
        // 不可达：函数开头 `if (interval == UpdateInterval.OFF) return false` 已经提前返回。
        // 保留这一支只是为了 `when` 穷尽（删掉编译不过），不是第二条「关闭」路径。
        UpdateInterval.OFF -> false
    }
}

/**
 * 设置首页「关于与教程」那一行右侧的提示（PLAN update-settings-r1 §2.7 P1-6）：
 * 用户不点进「关于」也要能看到检查结果。抽成纯函数，设置首页与关于页共用同一口径（有单测）。
 * 返回 null = 不显示（还没查过）。
 */
fun updateHomeHint(result: UpdateInfo?, versionName: String, error: String?, checking: Boolean): String? {
    if (checking) return Strings.t("update.checking")
    if (error != null) return Strings.t("update.checkFailed")
    val info = result ?: return null
    if (info.error != null) return Strings.t("update.unknownLatest")
    val latest = info.android.latest ?: return null
    return if (compareVersions(latest, versionName) > 0) {
        Strings.t("update.newVersion", "version" to latest)
    } else {
        Strings.t("update.latest")
    }
}
