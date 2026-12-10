package dev.pi.hub

/**
 * 允许贴底的理由（mobile-r15 §1.2，R2-SCROLL.md）。
 *
 * - [ExplicitSend]：用户自己发出消息 —— 唯一无条件放行的理由（并顺手重开跟随闸）。
 * - [FirstPlace]：本会话**首次**内容落地，一次性放到底（与 `following` 无关，用户已动过手就作废）。
 * - [Follow]：自动跟随（流式增量 / 回前台）；必须 `following == true`，且调用方还要求**精确贴底**。
 */
internal enum class SnapReason {
    ExplicitSend,
    FirstPlace,
    Follow,
}

/**
 * 贴底所有权（mobile-r15 #2）：跟随闸门是**唯一**裁决者。纯类、无 Android 依赖（单测 `FollowGateTest`）。
 *
 * 背景（R2-SCROLL.md）：旧实现把「内容一变就 scrollToItem(0)」的闭环全放在 `MessageList` 本地，
 * `atBottom` 甚至硬编码成 true，`following` 又在 4 处被重开 —— 用户上翻历史后，任何一次
 * 条数 / 草稿 / streaming 变化都会把他拽回底部，与 AI 是否在工作无关。
 *
 * 现在的口径：
 * - **唯一开闸点**是 [onUserScroll]：精确 `index == 0 && offset == 0`（[ScrollPos.atBottom]）**且**真的动了；
 *   32px 容差只留给底部按钮 / 进度条展示，不得穿进这里。
 * - 所有贴底都要问 [shouldSnap]；[SnapReason.ExplicitSend] 之外一律看 `following`。
 * - 状态按会话保存：[onEnter] 对同一 id 幂等，所以 `MessageList` 卸载重挂、`messages` 短暂为空、
 *   `currentId` 落地都**不会**把它重置为「跟随」。
 */
internal class FollowGate(
    following: Boolean = true,
    enteredSessionId: String? = null,
    placedForSession: Boolean = false,
) {
    /** 自动贴底是否开着（由 [onUserScroll] 关、[onUserScroll] / [onExplicitSend] 开）。 */
    var following: Boolean = following
        private set

    /** 这道闸属于哪个会话（`null` = 还没进过会话）。 */
    var enteredSessionId: String? = enteredSessionId
        private set

    /** 本会话是否已经做过一次「首次落到底」（[SnapReason.FirstPlace] 用一次就作废）。 */
    var placedForSession: Boolean = placedForSession
        private set

    /** 最近一次观测到的滚动位置（[onUserScroll] 的入参）。 */
    var lastPos: ScrollPos? = null
        private set

    /** 最近一次位置是否**精确**贴底：32px 容差不算贴底（A3）。 */
    val atBottom: Boolean get() = lastPos?.atBottom == true

    /**
     * 进入会话：同一 id 重入是幂等的（列表卸载重挂 / `currentId` 落地都不得重置为 true），
     * 只有真的换了会话才回到「跟随」并允许重新做一次首次落位。
     */
    fun onEnter(sessionId: String?) {
        if (sessionId == null || sessionId == enteredSessionId) return
        enteredSessionId = sessionId
        following = true
        placedForSession = false
        lastPos = null
    }

    /**
     * 用户滚动（唯一开闸点）：精确贴底且**确实动了**才重开跟随闸；其余位置一律关闸。
     * 只要用户动过手，本会话就不再需要「首次落位」（否则两帧后的 FirstPlace 会把他拽回底部）。
     */
    fun onUserScroll(pos: ScrollPos, movedTowardsNew: Boolean) {
        lastPos = pos
        placedForSession = true
        if (pos.atBottom) {
            if (movedTowardsNew) following = true
            return
        }
        following = false
    }

    /** 用户自己发出消息：无条件重开跟随闸（显式意图，PLAN §1.2）。 */
    fun onExplicitSend() {
        following = true
    }

    /** 首次落位已经执行过（由调用方在真的滚到 `index 0` 之后调用）。 */
    fun onPlaced() {
        placedForSession = true
    }

    /**
     * 这次贴底允不允许：只看 `following` 与 [reason]。
     * [SnapReason.Follow] 的「精确贴底」前置条件由调用方（`requestSnapBottom`）再判一次。
     */
    fun shouldSnap(reason: SnapReason): Boolean = when (reason) {
        SnapReason.ExplicitSend -> true
        SnapReason.FirstPlace -> !placedForSession
        SnapReason.Follow -> following
    }
}
