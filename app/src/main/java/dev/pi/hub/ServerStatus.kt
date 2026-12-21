package dev.pi.hub

/**
 * 连接状态详情视图（dual-client-align-r2 B-22 / R2-19；R-6）。
 *
 * 纯 Kotlin（无 Android / Compose 依赖），离线单测 `ServerStatusTest`；与网页
 * `pi-hub-web/model-status-view.js#serverStatusView` 同值（跨端夹具 `server-status-*`）。
 * **绝不返回明文 token**：token 一律经 [maskToken] 掩码后再交给渲染层。
 */

/**
 * 状态详情字段：`status` ∈ `green` / `yellow-checking` / `red`，[token] 是掩码后的 token，
 * [error] 为空串表示没有错误。
 */
internal data class ServerStatusView(
    val status: String,
    val token: String,
    val baseUrl: String,
    val error: String,
)

/** 状态三态（与 web `model-status-view.js` 同值；`checking` 压过 `serverOk`）。 */
internal const val SERVER_STATUS_GREEN = "green"
internal const val SERVER_STATUS_CHECKING = "yellow-checking"
internal const val SERVER_STATUS_RED = "red"

/** token 掩码：空串 → `""`；长度 ≤ 8 → `…`；否则前 4 + `…` + 后 4（短 token 不泄露任何字符）。 */
internal fun maskToken(token: String?): String {
    val text = token ?: ""
    if (text.isEmpty()) return ""
    return if (text.length <= 8) "…" else text.take(4) + "…" + text.takeLast(4)
}

/**
 * 连接状态详情：状态色 / 掩码 token / 地址 / 最后错误。
 *
 * 口径：`checking` ⇒ `yellow-checking`；否则 `serverOk` ⇒ `green`；其余 ⇒ `red`。
 * 与 web 同值（android 旧的第 4 态「未连上且无错」在纯函数里并入 `red`，渲染层若要单独着色需自己判断）。
 */
internal fun serverStatusView(
    serverOk: Boolean,
    checking: Boolean,
    error: String?,
    token: String?,
    baseUrl: String?,
): ServerStatusView = ServerStatusView(
    status = when {
        checking -> SERVER_STATUS_CHECKING
        serverOk -> SERVER_STATUS_GREEN
        else -> SERVER_STATUS_RED
    },
    token = maskToken(token),
    baseUrl = baseUrl ?: "",
    error = error ?: "",
)
