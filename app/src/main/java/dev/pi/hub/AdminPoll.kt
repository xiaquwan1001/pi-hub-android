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
 * 轮询已等待秒数（R3）：用户 2026-12-21 反馈「第 n 次检查」像在报错，实际只是还在等。
 * 用 [ADMIN_POLL_MS] 把次数换算成秒（向下取整），负数/0 一律 0（不显示负秒）。
 */
internal fun adminPollElapsedSeconds(attempt: Int): Int {
    val n = attempt.coerceAtLeast(0)
    return ((n.toLong() * ADMIN_POLL_MS) / 1000L).toInt().coerceAtLeast(0)
}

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
        else -> PollStep(true, Strings.t("admin.poll.restarting", "sec" to adminPollElapsedSeconds(attempt)))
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
        else -> PollStep(true, Strings.t("admin.poll.updating", "sec" to adminPollElapsedSeconds(attempt)))
    }
}

/**
 * R8：远程更新服务端前的版本闸门结果：
 * - [Update]：目标版本确实更高（或无法确认）⇒ 正常 POST `/v1/admin/update`；
 * - [AlreadyCurrent]：目标版本 == 当前版本 ⇒ 不调用安装/重启，直接返回并提示「已是当前版本/无需更新」；
 * - [Downgrade]：目标版本低于当前版本 ⇒ 不降级，给出与同版本不同的提示；
 * - [Unknown]：缺 current/latest（旧服务端或上游失败）⇒ 不阻断，照旧流程尝试（失败由服务端/轮询报）。
 */
internal enum class ServerUpdateAction { Update, AlreadyCurrent, Downgrade, Unknown }

/**
 * R8：版本比较闸门（纯函数，便于单测）。`compareVersions` 忽略 `v` 前缀并识别预发布。
 * 同版本必须走 [ServerUpdateAction.AlreadyCurrent]，不得当成普通更新去重装。
 */
internal fun serverUpdateDecision(current: String?, latest: String?): ServerUpdateAction {
    val cur = current?.trim()?.takeIf { it.isNotEmpty() } ?: return ServerUpdateAction.Unknown
    val lat = latest?.trim()?.takeIf { it.isNotEmpty() } ?: return ServerUpdateAction.Unknown
    val cmp = compareVersions(lat, cur)
    return when {
        cmp == 0 -> ServerUpdateAction.AlreadyCurrent
        cmp < 0 -> ServerUpdateAction.Downgrade
        else -> ServerUpdateAction.Update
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
 * 重启控制台的勾选 → 请求里的 `resumeSessions`：
 * - 恢复开关关着 ⇒ null（选择不生效）；
 * - 全部可重建会话都勾了 ⇒ null（沿用服务端「全部」语义，含重启前新出现的会话）；
 * - 否则只发勾选的 id（不勾 = 不重建）；空选也发空列表。
 */
internal fun adminResumeSelection(
    liveSessions: List<LiveSessionInfo>,
    selectedIds: Set<String>,
    resumeEnabled: Boolean,
): List<String>? {
    if (!resumeEnabled) return null
    val eligible = liveSessions.filter { it.resumeEligible }.map { it.id }
    val picked = eligible.filter { it in selectedIds }
    return if (picked.size == eligible.size) null else picked
}

/** 自定义继续提示→ `resumePrompts`（留空 null；只给选中的重建会话）。 */
internal fun adminResumePrompts(selectedIds: List<String>, promptText: String): Map<String, String>? {
    val text = promptText.trim()
    if (text.isEmpty() || selectedIds.isEmpty()) return null
    return selectedIds.associateWith { text }
}

/** 跳过原因（no_session_file / lock_conflict / …）→ 本地化短标签；未知原因原样回退。 */
internal fun adminSkipReasonLabel(reason: String?): String {
    val key = reason?.trim().orEmpty()
    if (key.isEmpty()) return ""
    val label = Strings.tOr("admin.skip.$key", key)
    return label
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


/* ---------- R2：更新成功后的服务端 changelog 提示（纯数据 + 解析，UI 只管画） ---------- */

/**
 * 更新成功弹窗的数据：[version] = 新服务端版本（拿不到不编造），[items] = /v1/update 的
 * `server.currentNotes`（或 `server.newer` 首段）更新条目（空 = 更新说明暂不可用）。
 */
data class ServerUpdateNotice(
    val version: String? = null,
    val items: List<String> = emptyList(),
)

/**
 * `/v1/update` 回包 → 成功弹窗数据（纯函数，便于单测）：
 * - notes = `server.currentNotes`，没有就回落 `server.newer` 第一段（更新刚完成时 current 可能还慢一拍）；
 * - version = `server.current` → notes.version → 调用方兜底（都没有则为 null，不编造）；
 * - items = notes.items（无 notes 一律空表）。
 */
internal fun serverUpdateNoticeFrom(info: UpdateInfo?, fallbackVersion: String? = null): ServerUpdateNotice {
    val notes = info?.server?.currentNotes ?: info?.server?.newer?.firstOrNull()
    val version = info?.server?.current ?: notes?.version ?: fallbackVersion
    return ServerUpdateNotice(version = version, items = notes?.items.orEmpty())
}
