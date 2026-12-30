package dev.pi.hub

/**
 * 工作区「不活跃」标记（PLAN mobile-ux-r1 契约 A，纯函数，单测 `WorkspaceInactiveTest`）。
 *
 * 数据源只信服务端 `/v1/workspaces` 的 `inactive`；旧服务端缺字段 ⇒ 全按 false（不崩、不隐藏）。
 * 折叠段标题与菜单文案是双端固定文案，单点定义在这里供 UI 与 check-ui 共用。
 */

/** 服务端汇总里 `inactive == true` 的工作区（归一化 path）集合。 */
internal fun inactiveWorkspacePaths(server: List<ServerWorkspace>, home: String? = null): Set<String> =
    server.filter { it.inactive }
        .map { canonicalWorkspacePath(it.path, home).ifBlank { it.path } }
        .filter { it.isNotBlank() }
        .toSet()

/**
 * 打开会话前的自动复活判定（契约 A）：该会话 cwd 所属工作区被标记不活跃时返回归一化 path
 * （调用方先 `POST /v1/workspaces/inactive {inactive:false}` 再按原路径打开）；否则 null。
 */
internal fun inactiveWorkspacePathOf(
    workspaces: List<Workspace>,
    serverWorkspaces: List<ServerWorkspace>,
    rawCwd: String?,
    home: String? = null,
): String? {
    if (rawCwd.isNullOrBlank()) return null
    val target = canonicalWorkspacePath(rawCwd, home)
    if (target.isBlank()) return null
    val marked = inactiveWorkspacePaths(serverWorkspaces, home) + workspaces.filter { it.inactive }
        .map { canonicalWorkspacePath(it.path, home).ifBlank { it.path } }
        .filter { it.isNotBlank() }
        .toSet()
    return if (target in marked) target else null
}

/**
 * 标记不活跃后清 `activeCwd` 的回落：默认 cwd（若不属于该工作区）→ 第一个未标记的其它工作区 → ""。
 * 纯函数，避免把用户留在刚被标记不活跃的工作区里。
 */
internal fun inactiveCwdFallback(
    defaultCwd: String,
    workspaces: List<Workspace>,
    targetPath: String,
    home: String? = null,
): String {
    val target = canonicalWorkspacePath(targetPath, home)
    val def = defaultCwd.trim()
    if (def.isNotBlank() && canonicalWorkspacePath(def, home) != target) return def
    return workspaces.firstOrNull {
        !it.inactive && it.path.isNotBlank() && canonicalWorkspacePath(it.path, home) != target
    }?.path.orEmpty()
}
