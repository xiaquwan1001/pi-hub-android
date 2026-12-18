package dev.pi.hub

/**
 * 服务端运维（`/v1/admin/…`）的轮询纯逻辑（PLAN update-settings-r1 §2.3 / P1-5 同类「纯函数 + 单测」口径）。
 *
 * 抽出来的理由：重启/更新都是「请求 → 等新进程」的两段式，判停条件（ready / failed / 超时）
 * 如果写在协程里就没法单测；真机上一次点错就会卡住按钮。这里只做判定，不碰网络/Android。
 */

/** 轮询间隔：服务端给 `etaMs≈1500`，再密就是打自己的 hub。 */
internal const val ADMIN_POLL_MS = 1_500L

/** 重启最多等 60 s（40 × 1.5 s）：正常 reexec 是 1–3 s，systemd 重启也很少超过 20 s。 */
internal const val ADMIN_RESTART_MAX_ATTEMPTS = 40

/** 更新要跑 `npm i -g`（服务端限 10 min）⇒ 最多等 ~10 min。 */
internal const val ADMIN_UPDATE_MAX_ATTEMPTS = 400

/**
 * 一次轮询判定：[keepPolling] = 还要再查一次；[message] 是直接给运维卡显示的一行；
 * [failed] = 终态且失败（`failed`/`error`/超时），UI 据此决定提示语气，且**必须**结束转圈。
 */
internal data class PollStep(val keepPolling: Boolean, val message: String, val failed: Boolean = false)

/**
 * 重启轮询的一步：
 * - `ready` → 停（新进程已监听，`startedAt` 变了）；
 * - `failed` / `error` → 停（把服务端给的 error 原样带出来）；
 * - [attempt] 超过 [maxAttempts] → 停（超时：说明没人把 `restart.json` 写成 ready）；
 * - 其它（null = 这一轮没读到 / `scheduled`）→ 继续。
 */
internal fun restartPollStep(
    attempt: Int,
    state: String?,
    error: String? = null,
    maxAttempts: Int = ADMIN_RESTART_MAX_ATTEMPTS,
): PollStep {
    val s = state?.trim()?.lowercase()
    return when {
        s == "ready" -> PollStep(false, Strings.t("admin.poll.restartReady"))
        s == "failed" || s == "error" -> PollStep(false, Strings.t("admin.poll.restartFailed") + (error?.takeIf { it.isNotBlank() } ?: s), failed = true)
        attempt >= maxAttempts -> PollStep(false, Strings.t("admin.poll.restartTimeout"), failed = true)
        else -> PollStep(true, Strings.t("admin.poll.restarting", "n" to attempt))
    }
}

/**
 * 更新轮询的一步（`npm i -g pi-hub-server@latest`）：
 * `ok` → 停；`failed` → 停并带 `exitCode`/服务端 error；超时 → 停。
 * `running` / null（刚提交还没写状态）→ 继续。
 */
internal fun updatePollStep(
    attempt: Int,
    state: String?,
    error: String? = null,
    maxAttempts: Int = ADMIN_UPDATE_MAX_ATTEMPTS,
): PollStep {
    val s = state?.trim()?.lowercase()
    return when {
        s == "ok" -> PollStep(false, Strings.t("admin.poll.updateDone") + if (error.isNullOrBlank()) "" else "：$error")
        s == "failed" || s == "error" -> PollStep(false, Strings.t("admin.poll.updateFailed") + (error?.takeIf { it.isNotBlank() } ?: s), failed = true)
        attempt >= maxAttempts -> PollStep(false, Strings.t("admin.poll.updateTimeout"), failed = true)
        else -> PollStep(true, Strings.t("admin.poll.updating", "n" to attempt))
    }
}

/**
 * `/v1/admin/…` 失败 → 运维卡上的一行中文：
 * - 404 = 旧服务端（这些路由是 0.13.0 才有的）；
 * - 403 `self_update_disabled` 等服务端错误：把服务端给的 `hint`（主机上要执行的命令）带出来；
 * - 409 = 已有一个 restart/update 在跑。
 */
internal fun adminErrorText(err: Throwable): String {
    if (err !is HubHttpException) return err.message ?: Strings.t("admin.error.requestFailed")
    return when {
        err.code == 404 -> Strings.t("admin.error.unsupported")
        err.code == 409 -> Strings.t("admin.error.busy")
        !err.hint.isNullOrBlank() -> "${err.message}（${err.hint}）"
        else -> err.message ?: "HTTP ${err.code}"
    }
}

/**
 * `startedAt`（ISO）→ 运维卡的「运行时长」一行（纯函数，便于单测）：
 * 秒 / 分钟 / 小时+分 / 天+小时四档；时间解析失败或时钟回拨返回 null（显示「未知」，不编造）。
 */
internal fun formatUptime(startedAt: String?, nowMs: Long): String? {
    val start = runCatching { java.time.Instant.parse(startedAt) }.getOrNull() ?: return null
    val sec = (nowMs - start.toEpochMilli()) / 1000
    if (sec < 0) return null
    return when {
        sec < 60 -> Strings.t("admin.uptime.seconds", "n" to sec)
        sec < 3600 -> Strings.t("admin.uptime.minutes", "n" to sec / 60)
        sec < 86_400 -> Strings.t("admin.uptime.hoursMinutes", "h" to sec / 3600, "m" to sec % 3600 / 60)
        else -> Strings.t("admin.uptime.daysHours", "d" to sec / 86_400, "h" to sec % 86_400 / 3600)
    }
}
