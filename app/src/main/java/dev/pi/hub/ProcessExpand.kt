package dev.pi.hub

/**
 * 过程组展开判据（chat-scroll-r2 B1）。
 *
 * 背景（用户 2026-12-10 报）：AI 持续干活期间用户手动折叠了「过程」组，后续新工具调用会不断把它
 * 重新展开 —— 组高变化把页面/进度条抽飞。根因是折叠意图按**组 key** 记（`-组内首条消息 key`），
 * 流式过程中新工具会让 pending 组换 key，新 key 不在覆盖表里 ⇒ 又按默认 `active = true` 自动展开。
 *
 * 现在的口径：折叠意图按**轮（[ProcessGroup.turnKey]）**记，同一轮内后续出现的新组 key 继承折叠；
 * 跨轮天然重置（新轮 = 新 turnKey）。自动展开按**组（group.key）**每段最多一次（dispatch-r14
 * A-PROCESS U3：U1 修好后同一轮可以有多个过程段，轮级闩锁会让第二段起不再自动展开），
 * 且用户已表过态时一次都不给（手动优先）。
 *
 * 纯函数、无 Android 依赖（单测 `ProcessExpandTest`）。
 */

/**
 * 该组这一帧显示成展开还是折叠。
 *
 * 优先级：`foldedAll`（会话级「收起全部过程」I-4，最高优先级）> 显式覆盖（用户点过 / 已经
 * 自动展开过一次）> 本轮已折叠 > 运行中默认展开。
 * 显式覆盖放在折叠意图之前，所以「用户手动展开」不会被单轮折叠覆盖（自动展开逻辑也不会改它）；
 * 而 `foldedAll` 压过显式覆盖，连流式新组也不重开（镜像 web `model-view.js#foldOpenFor`）。
 */
internal fun resolveGroupExpanded(
    override: Boolean?,
    turnCollapsed: Boolean,
    active: Boolean,
    foldedAll: Boolean = false,
): Boolean = if (foldedAll) false else (override ?: (!turnCollapsed && active))

/**
 * 这次 `active` 帧要不要自动展开（写入覆盖态 true）。
 *
 * 只有「用户对这一轮还没表过态」且「这一组还没自动展开过」且「没有点收起全部过程」才允许 ——
 * 调用方按 group.key 记 `autoShown`，这里不持有状态。
 */
internal fun shouldAutoExpand(
    turnCollapsed: Boolean,
    alreadyAutoExpanded: Boolean,
    active: Boolean,
    foldedAll: Boolean = false,
): Boolean = !foldedAll && active && !turnCollapsed && !alreadyAutoExpanded

/**
 * 这次 active 帧要不要把**当前组**写入自动展开覆盖态（dispatch-r14 A-PROCESS U3）。
 *
 * 组级闩锁：`autoShown` 按 group.key 记（每段自动展开一次）；用户手动覆盖优先 ——
 * `override != null`（用户点过开/合）时自动逻辑一律不写，收起本轮/收起全部过程仍压住自动展开。
 */
internal fun planAutoExpand(
    override: Boolean?,
    autoShown: Boolean,
    turnCollapsed: Boolean,
    active: Boolean,
    foldedAll: Boolean = false,
): Boolean = override == null && shouldAutoExpand(
    turnCollapsed = turnCollapsed,
    alreadyAutoExpanded = autoShown,
    active = active,
    foldedAll = foldedAll,
)
