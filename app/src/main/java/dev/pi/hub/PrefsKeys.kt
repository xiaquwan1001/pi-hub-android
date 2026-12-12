package dev.pi.hub

/**
 * prefs 键名生成（r13-fixups R13-1/R13-2）：身份三键（`deviceId`/`deviceName`/`pairedAt`）与主令牌
 * （`token`）都按主机分键，形与 r13 C4 已有的 `token.<hostId>`/`deviceToken.<hostId>` 一致。
 *
 * 纯函数（不碰 Context/SharedPreferences），单测见 `PrefsKeyTest`。
 *
 * - 有活动主机 ⇒ `<base>.<hostId>`；一台主机都没有 ⇒ legacy `<base>`；
 * - 只读回落：有主机但该主机的键还是空 ⇒ 允许读 legacy `<base>`（旧安装升上来配对卡不空）；
 *   **只在单主机时生效**（多主机时 legacy 值属于旧单主机时代那台，读它就是串台）；
 * - 写入只落 `<base>.<hostId>`，legacy 键**不删**（回退旧 APK 仍可用）。
 */
object PrefsKeys {
    /** 一台主机都还没有时用的 legacy 键名（= base 本身）。 */
    fun scoped(base: String, hostId: String?): String =
        if (hostId.isNullOrBlank()) base else "$base.$hostId"

    /**
     * 是否回落读 legacy `<base>`：只在「有主机」+「该主机的键为空」+「总共只有一台主机」时成立。
     * 无主机时 scoped 键本身就是 legacy 键 ⇒ 不需要也不允许回落（否则同一键读两遍）。
     * 多主机时 legacy 值属于旧单主机时代那一台（通常是 A）⇒ 读到 B 的卡片上就是串台（R13-1 复核 P1）。
     */
    fun shouldReadLegacy(hostId: String?, scopedValueIsEmpty: Boolean, hostCount: Int): Boolean =
        !hostId.isNullOrBlank() && scopedValueIsEmpty && hostCount <= 1
}
