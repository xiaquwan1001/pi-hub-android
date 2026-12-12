package dev.pi.hub

/**
 * 排队中消息的展示纯函数（ui-r17 T4）。
 *
 * 出处：用户 2026-12-14 真机反馈——「客户端的功能按钮还需要添加一个看排队中消息/撤回/编辑的功能」。
 * 服务端新增 `POST /v1/sessions/:id/queue/remove` / `/queue/update`（pi RPC 只有 overall `clear_queue`，
 * hub 侧用「clear → 改一项 → 按原顺序重投」实现，见 pi-hub/src/queue-ops.mjs），
 * `queue` 事件（`{steering:[], followUp:[]}`）本来就在 SSE 里，客户端这次开始消费。
 *
 * 「编辑」= 从队列移除 + 文本回填输入框（用户改完再自己发）——不直接改服务端那条，
 * 避免把还在排队的文本改成一份用户没确认过的内容。
 */

/** `queue` 事件里两种队列的 kind 字符串（与服务端/契约逐字一致）。 */
const val QUEUE_KIND_STEERING = "steering"
const val QUEUE_KIND_FOLLOW_UP = "followUp"

/** 排队面板里的一条：kind + 它在**该队列内**的下标（撤回/编辑按这个下标调服务端）。 */
data class QueuedMessage(val kind: String, val index: Int, val text: String) {
    /** 稳定 key（面板列表用）：同一 kind 内下标唯一。 */
    val key: String get() = "$kind:$index"
}

/** 把两个队列摊成面板顺序：插队（本轮马上生效）在前，排队（说完再发）在后。 */
fun queuedMessages(steering: List<String>, followUp: List<String>): List<QueuedMessage> =
    steering.mapIndexed { i, text -> QueuedMessage(QUEUE_KIND_STEERING, i, text) } +
        followUp.mapIndexed { i, text -> QueuedMessage(QUEUE_KIND_FOLLOW_UP, i, text) }

/** 面板项标题：无排队就是「排队」，有就带计数（用户一眼知道还有几条没发出去）。 */
fun queuePanelLabel(count: Int): String = if (count > 0) "排队 $count" else "排队"

/** 输入栏旁的小徽标文案；0 条返回 null（不占位置）。 */
fun queueBadgeText(count: Int): String? = if (count > 0) "排队 $count" else null

/** 一个队列项的双动作是否可用（空列表 ⇒ 不可点，灰掉）。 */
fun queueActionsEnabled(count: Int): Boolean = count > 0

/** 面板里的空态文案。 */
fun queueEmptyHint(): String = "排队中无消息"

/**
 * 本地撤回后的列表（服务端返回前先画）：下标越界时原样返回（不许崩）。
 * 服务端成功后会用返回的新队列覆盖，所以这里只是即时反馈。
 */
fun queueWithout(list: List<String>, index: Int): List<String> =
    if (index !in list.indices) list else list.toMutableList().also { it.removeAt(index) }
