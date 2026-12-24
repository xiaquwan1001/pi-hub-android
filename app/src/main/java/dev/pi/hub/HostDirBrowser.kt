package dev.pi.hub

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 宿主主机目录浏览器的共享 UI 骨架（client-audit 20261224 02-framework-reuse R1 / A1）：
 * 路径行 + 上溯/主目录键 + 可选动作槽（分组「添加当前目录」）+ 列表头槽 + 子目录列表 +
 * 加载/错误/不支持/空态。单选（`FolderPickerDialog`）与多选（`GroupDirPickerSection`）只在
 * 子目录行 [row] 上不同。
 *
 * 为什么保留自绘目录列表（不换系统目录选择器）：这里列的是 **hub 主机**目录
 * （`GET /v1/workspace?path=&list=1`），要回传主机绝对路径；SAF 只能给手机本地路径（审计 02 §1.1）。
 */
@Composable
internal fun HostDirBrowser(
    currentDir: String,
    home: String?,
    subdirs: List<PickerDirEntry>,
    loading: Boolean,
    error: String?,
    unsupported: Boolean,
    upLabel: String,
    homeLabel: String,
    emptyText: String,
    loadFailed: @Composable (String) -> String,
    onNavigate: (String) -> Unit,
    listMaxHeight: Dp,
    listSpacing: Dp = 0.dp,
    pathMaxLines: Int = 1,
    pathFallback: String = "",
    /** 非空 = loading 时显示这行文案（多选分组）；null = 行内转圈（单选文件夹弹窗）。 */
    loadingText: String? = null,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    listHeader: (@Composable () -> Unit)? = null,
    row: @Composable (entry: PickerDirEntry, childPath: String) -> Unit,
) {
    val c = LocalPiColors.current
    val parent = pathParent(currentDir)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        header?.invoke(this)
        Text(
            shortenPath(currentDir, home).ifBlank { pathFallback },
            fontSize = 12.sp,
            color = c.onBackground,
            maxLines = pathMaxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = { onNavigate(parent) },
                enabled = parent.isNotEmpty(),
                modifier = Modifier.heightIn(min = 40.dp),
            ) { Text(upLabel, fontSize = 12.sp, color = c.primary) }
            TextButton(
                onClick = { onNavigate("~") },
                modifier = Modifier.heightIn(min = 40.dp),
            ) { Text(homeLabel, fontSize = 12.sp, color = c.primary) }
            actions?.invoke(this)
        }
        listHeader?.invoke()
        when {
            loading -> if (loadingText != null) {
                Text(loadingText, fontSize = 12.sp, color = c.secondary)
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.Center,
                ) { CircularProgressIndicator(Modifier.size(18.dp), color = c.primary, strokeWidth = 2.dp) }
            }
            error != null -> Text(loadFailed(error), fontSize = 12.sp, color = c.danger)
            unsupported -> Text(t("ui.listingHostDisabled"), fontSize = 12.sp, color = c.secondary)
            subdirs.isEmpty() -> Text(emptyText, fontSize = 12.sp, color = c.secondary)
            else -> Column(
                Modifier.fillMaxWidth().heightIn(max = listMaxHeight).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(listSpacing),
            ) {
                subdirs.forEach { entry ->
                    row(entry, pickerJoinDir(currentDir, entry.name))
                }
            }
        }
    }
}
