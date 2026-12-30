package dev.pi.hub

/** 刻度种类：`USER` = 用户发言（该轮轮首），`AI` = 该轮正式回答（轮内最后一条定稿有正文的 assistant）。 */
enum class TickKind { USER, AI }

/**
 * 服务端全局刻度（PLAN r5 §0.1 / `GET /v1/sessions/:id/marks`）：`{entryId, kind, preview, turnIndex}`。
 * 这是进度条刻度的**唯一真源**；`k` 升序 = 从最旧到最新，`N` = 列表长度。
 */
data class ChatMark(
    val entryId: String,
    val kind: TickKind,
    val preview: String,
    /** 同轮 user/ai 共享的轮序号（从 0 起）；只用于预览/排查，不参与落点。 */
    val turnIndex: Int = 0,
)
