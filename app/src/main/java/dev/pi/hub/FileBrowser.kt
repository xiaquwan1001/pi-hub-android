package dev.pi.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * file-download-r1 的界面层（PLAN §2.3）：聊天里的文件 chip、下载面板、会话文件浏览面板。
 * 纯逻辑在 FileLinks.kt（识别）与 FileDownload.kt（落盘决策）；这里只放 Compose。
 */

/** 类型 → 图标（`fileKindOf` 的 UI 落点：图片/文本/压缩包/音视频/其它）。 */
private fun fileKindIcon(name: String): androidx.compose.ui.graphics.vector.ImageVector =
    when (fileKindOf(name)) {
        "image" -> Icons.Outlined.Image
        "text" -> Icons.Outlined.Description
        "archive" -> Icons.Outlined.Archive
        "media" -> Icons.Outlined.PlayCircleOutline
        else -> Icons.Outlined.InsertDriveFile
    }

/**
 * 聊天里的一行「文件」chip（PLAN file-download-r1 §2.3）：点一下 → 下载面板。
 * 不用 Surface（过程组内的层级断言要求组里只有一张折叠卡），也不换行（横向滑动，同底栏 chip 口径）。
 */
@Composable
internal fun FileChipRow(refs: List<FileRef>, onOpen: (FileRef) -> Unit) {
    if (refs.isEmpty()) return
    val c = LocalPiColors.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        refs.forEach { ref ->
            Row(
                Modifier
                    .clip(RoundedCornerShape(13.dp))
                    .background(c.primary.copy(alpha = 0.10f))
                    .clickable { onOpen(ref) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    fileKindIcon(ref.name),
                    contentDescription = null,
                    tint = c.primary,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(ref.name, fontSize = 12.sp, color = c.primary, maxLines = 1)
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Outlined.Download,
                    contentDescription = t("fileBrowser.downloadAria", "name" to ref.name),
                    tint = c.primary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

/**
 * 下载面板（PLAN file-download-r1 §2.3）：文件类型图标 / 文件名 / 大小或错误，
 * 三个动作 —— 保存到下载 / 用其他应用打开 / 复制路径；下载中显示进度且可取消。
 *
 * 用 [AlertDialog] 而不是底部弹层：长按菜单已统一到锚定触点的 Popup，`check-ui.sh` 第 15 条
 * 要求全仓不再出现模态底部弹层，这里沿用同一约束。
 */
@Composable
internal fun FileDownloadSheet(
    ref: FileRef,
    job: DownloadJob?,
    onSave: () -> Unit,
    onOpenWith: () -> Unit,
    onCopyPath: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    val home = LocalPiHome.current
    val running = job?.state == DownloadState.RUNNING
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    fileKindIcon(ref.name),
                    contentDescription = null,
                    tint = c.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(ref.name, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    pathDisplayLabel(ref.path, home),
                    fontSize = 11.sp,
                    color = c.secondary,
                )
                when {
                    running -> {
                        val total = job.total
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = { (job.bytes.toFloat() / total).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = c.primary,
                            )
                            Text(
                                t("fileBrowser.downloadingProgress", "done" to formatFileSize(job.bytes), "total" to formatFileSize(total)),
                                fontSize = 12.sp,
                                color = c.secondary,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = c.primary,
                            )
                            Text(t("fileBrowser.downloading", "done" to formatFileSize(job.bytes)), fontSize = 12.sp, color = c.secondary)
                        }
                    }
                    job?.state == DownloadState.FAILED ->
                        Text(job.error ?: t("fileBrowser.downloadFailed"), fontSize = 12.sp, color = c.danger)
                    job?.state == DownloadState.CANCELLED ->
                        Text(t("fileBrowser.downloadCancelled"), fontSize = 12.sp, color = c.secondary)
                    job?.state == DownloadState.SAVED && job.savedUri != null ->
                        Text(t("fileBrowser.savedToDownloads", "name" to job.name), fontSize = 12.sp, color = c.success)
                    job?.state == DownloadState.SAVED ->
                        Text(t("fileBrowser.downloaded", "size" to formatFileSize(job.bytes)), fontSize = 12.sp, color = c.secondary)
                    else ->
                        Text(t("fileBrowser.saveHint"), fontSize = 12.sp, color = c.secondary)
                }
                Column {
                    TextButton(
                        onClick = onSave,
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t("fileBrowser.saveToDownloads"), fontSize = 14.sp)
                    }
                    TextButton(onClick = onOpenWith, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t("fileBrowser.openWithOtherApp"), fontSize = 14.sp)
                    }
                    TextButton(onClick = onCopyPath, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t("fileBrowser.copyPath"), fontSize = 14.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (running) TextButton(onClick = onCancelDownload) { Text(t("fileBrowser.cancelDownload"), color = c.danger) }
            else TextButton(onClick = onDismiss) { Text(t("common.close")) }
        },
    )
}

/** 浏览列表的一行：目录给箭头，文件给大小（点文件 → 同一个下载面板）。 */
@Composable
private fun FileBrowserRow(entry: FileEntry, onOpen: () -> Unit) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onOpen() }
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (entry.isDir) Icons.Outlined.Folder else fileKindIcon(entry.name),
            contentDescription = null,
            tint = if (entry.isDir) c.secondary else c.primary,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            entry.name,
            fontSize = 13.sp,
            color = c.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (entry.isDir) {
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = c.secondary,
                modifier = Modifier.size(15.dp),
            )
        } else {
            Text(formatFileSize(entry.size), fontSize = 11.sp, color = c.secondary)
        }
    }
}

/**
 * 会话文件浏览（PLAN file-download-r1 §2.3）：面包屑 + 上级 + 目录/文件列表 +「会话目录 / 上传目录」切换。
 * 点文件走 [FileDownloadSheet]（下载面板），目录再列一层；`.git` 由服务端过滤。
 * 空目录与老服务端（没有 `/v1/files/list`）都有一句明确文案，不显示成空面板。
 */
@Composable
internal fun FileBrowserSheet(
    st: UiState,
    onOpenDir: (String) -> Unit,
    onUp: () -> Unit,
    onSwitchRoot: (String?) -> Unit,
    onOpenFile: (FileEntry) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val c = LocalPiColors.current
    val home = LocalPiHome.current
    val list = st.fileList
    val uploadsRoot = st.fileBrowserRoot == "uploads"
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (uploadsRoot) t("fileBrowser.uploadsRoot") else t("fileBrowser.sessionFiles"), fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !uploadsRoot,
                        onClick = { onSwitchRoot(null) },
                        enabled = st.currentId != null,
                        label = { Text(t("fileBrowser.sessionDir"), fontSize = 12.sp) },
                    )
                    FilterChip(
                        selected = uploadsRoot,
                        onClick = { onSwitchRoot("uploads") },
                        label = { Text(t("fileBrowser.uploadsRoot"), fontSize = 12.sp) },
                    )
                }
                Text(
                    if (list == null) t("fileBrowser.expanding") else buildString {
                        append(pathDisplayLabel(list.root, home))
                        if (list.dir.isNotBlank()) append("/").append(list.dir)
                    },
                    fontSize = 11.sp,
                    color = c.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onUp, enabled = list?.canGoUp() == true) {
                        Icon(Icons.Outlined.ArrowUpward, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(t("fileBrowser.parent"), fontSize = 13.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    if (list?.truncated == true) {
                        Text(t("fileBrowser.truncated", "n" to list.entries.size), fontSize = 11.sp, color = c.secondary)
                    }
                }
                HorizontalDivider(color = c.outline.copy(alpha = 0.5f))
                when {
                    st.fileListLoading -> Row(
                        Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) { CircularProgressIndicator(Modifier.size(18.dp), color = c.primary, strokeWidth = 2.dp) }

                    st.fileListError != null -> Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                        Text(st.fileListError, fontSize = 12.sp, color = c.danger)
                        TextButton(onClick = onRetry) { Text(t("common.retry"), fontSize = 13.sp) }
                    }

                    list == null || list.entries.isEmpty() -> Text(
                        if (uploadsRoot) t("fileBrowser.uploadsEmpty") else t("fileBrowser.dirEmpty"),
                        fontSize = 12.sp,
                        color = c.secondary,
                        modifier = Modifier.padding(vertical = 14.dp),
                    )

                    else -> Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        list.entries.forEach { entry ->
                            FileBrowserRow(entry) {
                                if (entry.isDir) onOpenDir(entry.rel) else onOpenFile(entry)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(t("common.close")) } },
    )
}
