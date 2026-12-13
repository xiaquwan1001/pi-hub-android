package dev.pi.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler

/**
 * 子代理可见性的两块 UI（dispatch-r2 lane A1）：
 * ① [SubagentListOverlay] 列表面板（label/状态/步数，点一行进只读会话页）；
 * ② [SubagentChildScreen] **只读**会话页（页头 + 正文 + 2 s 轮询的产物）。
 *
 * 只读靠**结构**落地（与 web `subagent.js` 同口径）：[SubagentChildScreen] 体内没有 InputBar、
 * 没有发送/停止/排队按钮、也不接 VM 的任何写动作 —— 子会话在服务端同样是 409 `read_only_session`，
 * 客户端连试都不试。这里也不碰主聊天的 `MessageList` / `ChatScrollBar` / 刻度。
 */

/** 子代理列表面板：全屏覆盖层（抽屉之上），行 = 服务端 `agents[]` 的一项。 */
@Composable
internal fun SubagentListOverlay(
    badge: String,
    runs: List<SubagentRun>,
    onOpenRun: (SubagentRun) -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
) {
    val c = LocalPiColors.current
    BackHandler { onClose() }
    Surface(Modifier.fillMaxSize(), color = c.background) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(c.surface)
                    .statusBarsPadding()
                    .height(52.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭子代理列表", tint = c.onBackground)
                }
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "子代理",
                        fontSize = 16.sp,
                        color = c.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (badge.isNotBlank()) {
                        Text(
                            badge,
                            fontSize = 10.sp,
                            color = c.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新子代理", tint = c.onBackground)
                }
            }
            if (runs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "这个会话还没有子代理记录（子代理刚启动时会话文件可能还没落盘）。",
                        fontSize = 13.sp,
                        color = c.secondary,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                }
                return@Column
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                items(runs, key = { it.runId }) { run ->
                    SubagentRunRow(run = run, onOpen = { onOpenRun(run) })
                }
            }
        }
    }
}

/** 面板一行：label + `状态 · agent · N 步`；解析不到子会话文件（`childSessionId` 为空）的行不可点。 */
@Composable
private fun SubagentRunRow(run: SubagentRun, onOpen: () -> Unit) {
    val c = LocalPiColors.current
    val openable = subagentRowOpenable(run)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(if (openable) Modifier.clickable(onClick = onOpen) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                run.label,
                fontSize = 14.sp,
                color = if (openable) c.onBackground else c.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics {
                    contentDescription = "子代理 ${run.label}"
                },
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subagentMetaText(run),
                fontSize = 10.sp,
                color = c.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (run.alive) {
            Spacer(Modifier.width(6.dp))
            CircularProgressIndicator(Modifier.size(12.dp), color = c.primary, strokeWidth = 1.5.dp)
        }
    }
}

/**
 * 子代理**只读**会话页：页头（标题 / meta / [SUBAGENT_READ_ONLY_NOTE]）+ 正文。
 *
 * 只读的三层保证（与 web `web/subagent.js` 一致）：① 结构上没有输入区/发送键/停止键/排队区
 * ② VM 只发 `GET /history`（子会话写路径服务端 409，客户端连试都不试）
 * ③ 页头常驻「只读：子代理会话」，告诉用户续跑要走父会话的 `subagent_resume`。
 */
@Composable
internal fun SubagentChildScreen(view: SubagentChildView, onClose: () -> Unit) {
    val c = LocalPiColors.current
    BackHandler { onClose() }
    Surface(Modifier.fillMaxSize(), color = c.background) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(c.surface)
                    .statusBarsPadding()
                    .height(52.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭只读会话", tint = c.onBackground)
                }
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "子代理 · ${view.title}",
                        fontSize = 16.sp,
                        color = c.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (view.meta.isNotBlank()) {
                        Text(
                            view.meta,
                            fontSize = 10.sp,
                            color = c.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(48.dp))
            }
            if (view.note.isNotBlank()) {
                Text(
                    view.note,
                    fontSize = 11.sp,
                    color = c.secondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.userBubble)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .semantics { contentDescription = view.note },
                )
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    view.messages.isEmpty() && view.loading -> CircularProgressIndicator(
                        Modifier.align(Alignment.Center).size(22.dp),
                        color = c.primary,
                        strokeWidth = 2.dp,
                    )
                    view.messages.isEmpty() -> Text(
                        view.error?.let { "读取子会话失败：$it" }
                            ?: "子会话还没有落盘的对话（子代理刚启动时会话文件可能还是空的）。",
                        fontSize = 13.sp,
                        color = c.secondary,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
                    )
                    else -> LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(view.messages, key = { it.key }) { msg -> SubagentChildMessage(msg) }
                    }
                }
            }
        }
    }
}

/** 只读正文的一行：角色标签 + 文本（assistant 走 Markdown，与主聊天同一渲染器；不挂工具操作）。 */
@Composable
private fun SubagentChildMessage(msg: ChatMessage) {
    val c = LocalPiColors.current
    val (label, color) = when (msg.role) {
        "user" -> "用户" to c.primary
        "assistant" -> "助手" to c.onBackground
        "tool", "toolResult" -> "工具" to c.secondary
        else -> msg.role to c.secondary
    }
    Column(Modifier.fillMaxWidth()) {
        Text(label, fontSize = 10.sp, color = color, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        if (msg.role == "assistant") {
            MarkdownText(
                text = msg.text,
                linkColor = c.primary,
                codeBg = c.surfaceVariant,
                color = c.onBackground,
                streaming = msg.streaming,
            )
        } else {
            Text(msg.text, fontSize = 14.sp, lineHeight = 20.sp, color = c.onBackground)
        }
    }
}
