package dev.pi.hub

import android.os.Build

/**
 * 设备身份适配（client-audit 20261224 03-platform-adapt L-A3）：
 * 协议配对请求里的 `platform` 串只在 L3 拼装，状态层不再读 `Build.VERSION`。
 */

/** 配对请求的 `platform` 字段（如 `android 13`）。 */
internal fun devicePlatformTag(): String = platformTag(Build.VERSION.RELEASE)

/** 纯函数（JVM 单测 `PlatformAdaptPolicyTest`）：与旧写法 `"android ${Build.VERSION.RELEASE}"` 逐字同形。 */
internal fun platformTag(release: String): String = "android $release"
