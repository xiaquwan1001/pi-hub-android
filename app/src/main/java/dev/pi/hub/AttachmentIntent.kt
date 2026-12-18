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
 * 图片有本地 uri ⇒ 全屏预览；有 hub 路径 ⇒ 下载/保存面板；本地 uri ⇒ 用其他应用打开/预览；都没有 ⇒ 明确提示已失效。
 */
internal fun attachmentTapAction(isImage: Boolean, uri: String?, hubPath: String?): AttachmentTapAction = when {
    isImage && !uri.isNullOrBlank() -> AttachmentTapAction.PREVIEW_IMAGE
    !hubPath.isNullOrBlank() -> AttachmentTapAction.DOWNLOAD_SHEET
    !uri.isNullOrBlank() -> AttachmentTapAction.OPEN_LOCAL
    else -> AttachmentTapAction.EXPIRED
}

internal fun pendingAttachmentTap(att: PendingAttachment): AttachmentTapAction =
    attachmentTapAction(att.isImage, att.uri.toString(), att.hubPath)

internal fun messageAttachmentTap(att: MessageAttachment): AttachmentTapAction =
    attachmentTapAction(att.isImage, att.uri, att.hubPath)
