package dev.pi.hub

import java.time.Instant
import java.time.OffsetDateTime

/**
 * `/v1/sessions/:id/state` 的 `state.model` 两种形状：字符串（如 `"ustc-dsf"`）或 `{provider,id}` 对象。
 * 与 web `model-format.js#sessionResumeInfoText` 的 model 兼容口径一致（纯类型，不含 Android import）。
 */
sealed interface SessionIndexModel {
    data class Text(val value: String) : SessionIndexModel
    data class ProviderId(val provider: String? = null, val id: String? = null) : SessionIndexModel
}

/**
 * 会话索引信息（会话行 ⋮「复制会话索引信息」的输入）。
 * `messages` 为 null 表示未知（整行省略，绝不写 0 冒充）；`file` 为空同理省略。
 */
data class SessionIndexInfo(
    val id: String? = null,
    val title: String? = null,
    val cwd: String? = null,
    val file: String? = null,
    val messages: Int? = null,
    val model: SessionIndexModel? = null,
    val updatedAt: String? = null,
)

/**
 * JS `/\s+/` 的同一批空白字符（含 NBSP / 全角空格 / 行分隔符）：
 * 标题压平要与 web `sessionResumeInfoText` 逐字一致，默认 Kotlin `\s` 不含这批 Unicode 空白。
 */
private val INDEX_WHITESPACE = Regex("[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+")

private fun parseIsoMillis(iso: String?): Long? {
    val text = iso?.trim().orEmpty()
    if (text.isEmpty()) return null
    return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
}

/**
 * 会话年龄（与 web `sessionAgeLabel` / pi TUI resume 面板 `formatSessionDate` 同档位）：
 * now / 5m / 13h / 3d / 2w / 2mo / 1y；非法或空时间返回空串。
 */
internal fun sessionAgeLabel(iso: String?, nowMs: Long): String {
    val ms = parseIsoMillis(iso) ?: return ""
    val diff = maxOf(0L, nowMs - ms)
    val mins = diff / 60000L
    if (mins < 1) return "now"
    if (mins < 60) return "${mins}m"
    val hours = diff / 3600000L
    if (hours < 24) return "${hours}h"
    val days = diff / 86400000L
    if (days < 7) return "${days}d"
    if (days < 30) return "${days / 7}w"
    if (days < 365) return "${days / 30}mo"
    return "${days / 365}y"
}

/** model 展示串：字符串去首尾空白；对象拼 `provider/id`（空段忽略）后再去首尾空白（同 web）。 */
internal fun sessionModelLabel(model: SessionIndexModel?): String = when (model) {
    null -> ""
    is SessionIndexModel.Text -> model.value.trim()
    is SessionIndexModel.ProviderId ->
        listOfNotNull(model.provider, model.id).filter { it.isNotEmpty() }.joinToString("/").trim()
}

/**
 * 会话索引信息正文（纯函数，JVM 单测可跑）：与 web `model-format.js#sessionResumeInfoText` 逐行同文。
 * 先给原版 pi TUI 退出提示同形的 resume 命令，其后是 session/标题/路径/消息数/模型/更新时间（带年龄）；
 * 空字段整行省略，不编造假路径/0 消息。
 */
internal fun sessionResumeInfoText(
    info: SessionIndexInfo = SessionIndexInfo(),
    nowMs: Long = System.currentTimeMillis(),
): String {
    val id = info.id.orEmpty().trim()
    val title = info.title.orEmpty().replace(INDEX_WHITESPACE, " ").trim()
    val cwd = info.cwd.orEmpty().trim()
    val file = info.file.orEmpty().trim()
    val model = sessionModelLabel(info.model)
    val messages = info.messages?.let { maxOf(0, it).toString() }.orEmpty()
    val updatedAt = info.updatedAt.orEmpty().trim()
    val age = if (updatedAt.isNotEmpty()) sessionAgeLabel(updatedAt, nowMs) else ""
    val lines = ArrayList<String>()
    lines += "To resume this session:"
    if (id.isNotEmpty()) lines += "pi --session $id"
    lines += ""
    if (id.isNotEmpty()) lines += "session: $id"
    if (title.isNotEmpty()) lines += "title: $title"
    if (cwd.isNotEmpty()) lines += "cwd: $cwd"
    if (file.isNotEmpty()) lines += "file: $file"
    if (messages.isNotEmpty()) lines += "messages: $messages"
    if (model.isNotEmpty()) lines += "model: $model"
    if (updatedAt.isNotEmpty()) lines += "updated: $updatedAt" + if (age.isNotEmpty()) " ($age)" else ""
    return lines.joinToString("\n").trimEnd('\n')
}
