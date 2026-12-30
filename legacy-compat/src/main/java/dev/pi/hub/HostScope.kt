package dev.pi.hub

/**
 * 工作区的「本机归属确认」（dispatch-r11 H1，纯函数，单测 `WorkspaceHostScopeTest`）。
 *
 * 缺陷来源：`prefs.workspaces` / `prefs.knownCwds` / `prefs.hiddenWorkspaces` 历史上都是**全局键**，
 * 切主机后上一台的路径仍会灌进 `orderWorkspaces` 的候选集 ⇒ 抽屉里出现另一台主机的工作区。
 * 结构性修复是 prefs 按主机分域（`Api.kt`）；本函数是**兜底**：分域后仍可能有升级前写下的残留。
 *
 * 为什么必须先有「可信证据面」才裁：`HubApi.workspaces()` 把老服务端 404 退化成空表，
 * 于是「这台主机真没有工作区」与「没有这个接口 / 断网 / 刷新失败」长得一模一样 ——
 * 不设防直接按「不属于本机」裁剪，会把老服务端上的保存项整批删掉（用户侧表现为工作区全没了）。
 *
 * 规则（PLAN dispatch-r11 §2「反向校验守卫」，冻结）：
 * - 守卫：[serverWorkspacesSupported] 为 false（404 / 断网 / 刷新失败）⇒ **不裁**；
 * - 守卫：可信证据面为空（`sessionCwds` 与 `serverCwds` 都没东西）⇒ **不裁**（宁可多显示，不可误删）；
 * - 命中时只裁**弱证据**（`knownCwds` 等派生项）；[custom] 里的保存项一律保留
 *   （用户手建但还没聊过的工作区，会话列表与 `/v1/workspaces` 都不会列它）；
 * - [activeCwd] 不参与裁剪。
 *
 * 入参两侧都必须已经过 `canonicalWorkspacePath`（`~` 展开 + `normalizeCwd`），否则 `~/w` 与
 * `/home/u/w` 会被判成两个不同的路径，裁剪结果随机。
 */
internal fun reverseWorkspaceCheck(
    candidates: List<String>,
    custom: Set<String>,
    sessionCwds: Set<String>,
    serverCwds: Set<String>,
    activeCwd: String,
    serverWorkspacesSupported: Boolean,
): List<String> {
    if (!serverWorkspacesSupported) return candidates
    if (sessionCwds.isEmpty() && serverCwds.isEmpty()) return candidates
    val owned = sessionCwds + serverCwds + activeCwd
    return candidates.filter { it in custom || it in owned }
}
