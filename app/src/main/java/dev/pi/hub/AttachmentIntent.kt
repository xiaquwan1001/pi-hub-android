package dev.pi.hub

/**
 * 附件卡片点击去向（platform-intent-r1 B-5，纯函数）：输入区 / 已发送 / 编辑框共用口径。
 * 从 Attachments.kt（Compose 渲染层）抽到纯 Kotlin 文件（无 android/androidx/okhttp 导入），
 * 渲染层只按返回值分派，不各写一份分支（A14）。
 */

/** 点一张附件卡片的去向：页内看图片 / 走文件下载面板 / 系统打开本地文件 / 已失效提示（绝不无反应）。 */
internal enum class AttachmentTapAction { PREVIEW_IMAGE, DOWNLOAD_SHEET, OPEN_LOCAL, EXPIRED }

/**
 * 卡片点击去向的唯一判据（纯函数，单测 [AttachmentInteractionTest] 钉住全部真值表）：
 * 图片有本地 uri 或仅 hub 路径（服务端 `attachments[]` 给的 `/v1/files` 图片）⇒ 全屏预览；
 * 非图且 hub 路径 ⇒ 下载/保存面板；仅本地 uri ⇒ 用其他应用打开/预览；都没有 ⇒ 明确提示已失效。
 *
 * `isImage && hubPath` 走 PREVIEW_IMAGE 与 web `model-attachments.js#attachmentTapAction` 对齐
 * （attachment-cross-client-visibility-r1：hub-only 图片真渲染缩略图 + 查看器，不再落下载面板）。
 */
internal fun attachmentTapAction(isImage: Boolean, uri: String?, hubPath: String?): AttachmentTapAction = when {
    isImage && !uri.isNullOrBlank() -> AttachmentTapAction.PREVIEW_IMAGE
    isImage && !hubPath.isNullOrBlank() -> AttachmentTapAction.PREVIEW_IMAGE
    !hubPath.isNullOrBlank() -> AttachmentTapAction.DOWNLOAD_SHEET
    !uri.isNullOrBlank() -> AttachmentTapAction.OPEN_LOCAL
    else -> AttachmentTapAction.EXPIRED
}

internal fun pendingAttachmentTap(att: PendingAttachment): AttachmentTapAction =
    attachmentTapAction(att.isImage, att.uri.toString(), att.hubPath)

internal fun messageAttachmentTap(att: MessageAttachment): AttachmentTapAction =
    attachmentTapAction(att.isImage, att.uri, att.hubPath)

/**
 * 单条附件配额判定（dual-client-align-r2 B-31 / R2-34）：返回**错误文案键**，null = 可以收。
 *
 * 与网页 `pi-hub-web/model-attachments.js#attachmentQuota` 同名同参同键（跨端夹具 `attach-quota-*`）：
 * 图片上限 4 张 → `attach.reject.imageLimit`；文档单件 > 32MB → `attach.reject.fileTooLarge`；
 * 总件数达 5 → `attach.reject.totalLimit`。边界：`size == 32*1024*1024` 放行（只拒 `>`）。
 *
 * 落在本纯文件而不是 `Attachments.kt`：后者含 `import androidx.compose` 属渲染层，A14 禁止在那里
 * 定义与意图表同名的纯函数（LANE-an1 边界例外，已由父会话裁定）。
 */
internal fun attachmentQuota(
    imageCount: Int,
    totalCount: Int,
    isImage: Boolean,
    size: Long,
): String? = when {
    isImage && imageCount >= MAX_IMAGE_ATTACHMENTS -> "attach.reject.imageLimit"
    !isImage && size > MAX_ATTACHMENT_BYTES -> "attach.reject.fileTooLarge"
    totalCount >= MAX_ATTACHMENTS -> "attach.reject.totalLimit"
    else -> null
}

/**
 * 附件配额：一次最多 5 个附件、其中图片最多 4 张、文档单文件 ≤32 MB。
 * 「一次」= 当前草稿键那一条列表（[planAttachmentAdds] 的既有计数按它算，各会话互不挤占）。
 */
// region protocol-verifier
internal const val MAX_ATTACHMENTS = ProtocolGenerated.Shared.ATTACHMENTS_MAX
internal const val MAX_IMAGE_ATTACHMENTS = ProtocolGenerated.Shared.ATTACHMENTS_MAX_IMAGES
internal const val MAX_ATTACHMENT_BYTES = ProtocolGenerated.Shared.ATTACHMENTS_MAX_BYTES
// endregion protocol-verifier

/**
 * 批量入列的单条候选：已经用 `queryFileMeta` 从 Uri 读出的元数据。
 * 单独成纯值是为了让配额判定能在 JVM 单测里跑（`PendingAttachment` 持有 Android `Uri`）。
 */
internal data class AttachmentCandidate(val isImage: Boolean, val size: Long, val name: String)

/** 被拒候选：`index` 是候选下标，`key` 是 `attach.reject.*` i18n key（不本地化）。 */
internal data class AttachmentReject(val index: Int, val key: String)

/**
 * [planAttachmentAdds] 的结果（跨端夹具 `attach-plan`）：[accepted] 保持选择顺序，
 * [rejected] 与被拒候选同序，[error] 为 `rejected[0].key`（全收时 null，恒为 i18n key）。
 */
internal data class AttachmentPlan(
    val accepted: List<Int>,
    val rejected: List<AttachmentReject>,
    val error: String?,
)

/**
 * 多选批量入列决策（user-todo-20261221-r3 / B-36）：按系统返回顺序逐条跑 [attachmentQuota]，
 * 超限的只跳过该条、不连坐整批已合格的；首个拒绝键作为提示返回（不本地化，调用方翻文案）。
 * 不自动去重、不覆盖已有附件；被拒项不增加计数；空批次返回空计划。
 */
internal fun planAttachmentAdds(
    existingImageCount: Int,
    existingTotalCount: Int,
    candidates: List<AttachmentCandidate>,
): AttachmentPlan {
    val accepted = ArrayList<Int>(candidates.size)
    val rejected = ArrayList<AttachmentReject>()
    var imageCount = existingImageCount
    var totalCount = existingTotalCount
    candidates.forEachIndexed { index, candidate ->
        val key = attachmentQuota(imageCount, totalCount, candidate.isImage, candidate.size)
        if (key != null) {
            rejected += AttachmentReject(index, key)
        } else {
            accepted += index
            totalCount++
            if (candidate.isImage) imageCount++
        }
    }
    return AttachmentPlan(accepted, rejected, rejected.firstOrNull()?.key)
}

