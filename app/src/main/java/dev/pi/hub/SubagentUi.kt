package dev.pi.hub

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.launch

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
                    Icon(Icons.Outlined.Close, contentDescription = t("subagent.list.close"), tint = c.onBackground)
                }
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        t("subagent.title"),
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
                    Icon(Icons.Outlined.Refresh, contentDescription = t("subagent.list.refresh"), tint = c.onBackground)
                }
            }
            if (runs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        t("subagent.panel.empty"),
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
    val rowAria = t("subagent.row.aria", "label" to run.label)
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
                    contentDescription = rowAria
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
 * 子代理**只读**会话页：页头（返回父会话 / 标题 / meta / steer 缝）+ 可切换列表 + 正文。
 *
 * dispatch-r4 lane A3：从 subagent a 换到 b **不再回父再进** —— 页头下面一行可横滑的列表（行形状照抽屉
 * 会话行：label + `状态 · agent · N 步`，当前行高亮、在跑的给转圈），点另一行只换正文。
 * 列表在**纵向流**里（不盖住页头），所以标题/AI 工作状态不会被遮（上一轮 A2 的教训）。
 *
 * 只读的三层保证（与 web `web/subagent.js` 一致）：① 结构上没有输入区/发送键/停止键/排队区（唯一例外是
 * 父会话级的 steer 插话行 [SubagentSteerBar]，但它打的是 `POST /v1/subagents/:runId/steer`，**不是**子会话的写路径）
 * ② VM 只对子会话发 `GET /history`（子会话写路径服务端 409，客户端连试都不试）
 * ③ 只读提示按 `caps` 决定：steer 可用时不挂「只读：子代理会话」横幅，caps 不含 `subagent-steer`
 *    （旧 hub / 409 后清位）仍保留原提示（纯函数 [subagentChildNote]）。
 *
 * android-subagent-ui-r1：正文走主展示层 [subagentDisplayItems]（委托 `buildDisplayItems`），
 * 工具/工具结果/仅思考 assistant 折进默认折叠的过程组 [SubagentProcessGroup]，不再平铺原始输出。
 */
@Composable
internal fun SubagentChildScreen(
    view: SubagentChildView,
    runs: List<SubagentRun>,
    caps: List<String>,
    onSwitch: (SubagentRun) -> Unit,
    onSteerDraft: (String) -> Unit,
    onSteerSend: () -> Unit,
    onClose: () -> Unit,
    onOpenFile: (FileRef) -> Unit = {},
) {
    val c = LocalPiColors.current
    val context = LocalContext.current
    BackHandler { onClose() }
    // 附件/图片查看器（dispatch-r15 A-SUB，O2）：与主会话同一去向判据 [subagentAttachmentTap]
    // （→ messageAttachmentTap）：图片全屏预览 / 文档走下载面板（onOpenFile）/ 本地打开 / 失效提示。
    var viewerTarget by remember(view.token) { mutableStateOf<MessageAttachment?>(null) }
    fun openAttachment(att: MessageAttachment) {
        when (subagentAttachmentTap(att)) {
            AttachmentTapAction.PREVIEW_IMAGE -> viewerTarget = att
            AttachmentTapAction.DOWNLOAD_SHEET -> att.hubPath?.takeIf { it.isNotBlank() }?.let { path ->
                onOpenFile(FileRef(raw = path, path = path, name = att.name))
            }
            AttachmentTapAction.OPEN_LOCAL -> {
                val uri = att.uri
                if (uri == null || !openLocalAttachment(context, uri)) {
                    Toast.makeText(
                        context,
                        Strings.t("error.client.attachmentExpired", "name" to att.name),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            AttachmentTapAction.EXPIRED ->
                Toast.makeText(
                    context,
                    Strings.t("error.client.attachmentExpired", "name" to att.name),
                    Toast.LENGTH_SHORT,
                ).show()
        }
    }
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
                    Icon(Icons.Outlined.ArrowBack, contentDescription = t("subagent.back"), tint = c.onBackground)
                }
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        t("subagent.header.title", "title" to view.title),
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
            }
            // steer 可用 ⇒ 不挂只读横幅（能否插话只看 caps 能力位，不看服务端恒 true 的 readOnly）
            val note = subagentChildNote(view.note, subagentSteerAvailable(caps))
            if (note.isNotBlank()) {
                Text(
                    note,
                    fontSize = 11.sp,
                    color = c.secondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.userBubble)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .semantics {
                            contentDescription = note
                            liveRegion = LiveRegionMode.Polite
                        },
                )
            }
            SubagentSwitchStrip(
                runs = runs,
                selectedRunId = subagentSelectedRunId(runs, view.runId),
                onSwitch = onSwitch,
            )
            // 归属可操作门：祖先/交接前旧会话的 run（steerable=false）禁用并提示；旧服务端缺字段 ⇒ null 保持旧行为。
            val steerable = subagentRunSteerable(runs, view.runId)
            SubagentSteerBar(
                ui = subagentSteerUi(caps, steerable),
                draft = view.steerDraft,
                hint = view.steerHint,
                sending = view.steerSending,
                onDraft = onSteerDraft,
                onSend = onSteerSend,
            )
            // E1/E2：错误横幅常驻顶部（不替换已有正文）；空正文 + 404 走 subagent.child.notPersisted
            val banner = subagentErrorBanner(view.messages.isNotEmpty(), view.error)
            if (banner.isNotBlank()) {
                Text(
                    banner,
                    fontSize = 12.sp,
                    color = c.danger,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.danger.copy(alpha = 0.08f))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .semantics {
                            contentDescription = banner
                            liveRegion = LiveRegionMode.Polite
                        },
                )
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    view.messages.isEmpty() && view.loading -> Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = c.primary, strokeWidth = 2.dp)
                        Text(t("subagent.child.loading"), fontSize = 12.sp, color = c.secondary)
                    }
                    view.messages.isEmpty() -> Text(
                        t("subagent.child.empty"),
                        fontSize = 13.sp,
                        color = c.secondary,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
                    )
                    else -> {
                        // 换到另一行 = 换世代号 ⇒ 正文滚回最新（滚动位置是**上一行**的，不能继承）
                        val scope = rememberCoroutineScope()
                        val listState = rememberLazyListState()
                        // 展开态只属于这一层：按世代号重置（切子代理不继承上一行的展开态；不写 prefs、不发请求）
                        val userExpanded = remember(view.token) { mutableStateMapOf<Long, Boolean>() }
                        val processExpanded = remember(view.token) { mutableStateMapOf<Long, Boolean>() }
                        val toolExpanded = remember(view.token) { mutableStateMapOf<Long, Boolean>() }
                        // 正文走主展示层分组：工具/工具结果/仅思考 assistant 折进过程组，不再平铺
                        val items = remember(view.token, view.messages) { subagentDisplayItems(view.messages) }
                        // 贴底跟随（S1，dispatch-r15 A-SUB）：复用 [FollowGate] + reverseLayout（第 0 项 = 最新）；
                        // 换行/换子代理（view.token）时重置为跟随并滚到最新。
                        val gate = remember(view.token) { FollowGate() }
                        var following by remember(view.token) { mutableStateOf(true) }
                        var jumpDirection by remember(view.token) { mutableStateOf(JumpDirection.None) }
                        val atBottom by remember(listState) {
                            derivedStateOf {
                                ScrollPos(
                                    listState.firstVisibleItemIndex,
                                    listState.firstVisibleItemScrollOffset,
                                ).atBottom
                            }
                        }
                        val jumpVisible = subagentFollowVisible(following, atBottom, jumpDirection)
                        val jumpAria = t("subagent.jumpLatestAria")
                        LaunchedEffect(view.token) { listState.scrollToItem(0) }
                        LaunchedEffect(listState, view.token) {
                            var prev = ScrollPos(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                            snapshotFlow {
                                Triple(
                                    listState.firstVisibleItemIndex,
                                    listState.firstVisibleItemScrollOffset,
                                    listState.isScrollInProgress,
                                )
                            }.collect { (index, offset, scrolling) ->
                                val next = ScrollPos(index, offset)
                                if (scrolling) {
                                    val towardsOlder = next.index > prev.index ||
                                        (next.index == prev.index && next.offsetPx > prev.offsetPx)
                                    gate.onUserScroll(next, movedTowardsNew = !towardsOlder)
                                    following = gate.following
                                    if (next != prev) {
                                        jumpDirection = if (towardsOlder) JumpDirection.TowardOlder else JumpDirection.TowardNewer
                                    }
                                }
                                prev = next
                            }
                        }
                        // 内容变更：只有仍开着跟随闸且贴底才自动贴底（用户上翻阅读时不拽回底部）
                        LaunchedEffect(view.token, items.size) {
                            if (gate.shouldSnap(SnapReason.Follow) && atBottom) {
                                listState.scrollToItem(0)
                            }
                        }
                        val reversed = remember(items) { items.asReversed() }
                        val lastMsgKey = view.messages.lastOrNull()?.key
                        Box(Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = listState,
                                reverseLayout = true,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(reversed, key = { item -> item.key }) { item ->
                                    when (item) {
                                        is DisplayItem.Single -> {
                                            val msg = item.msg
                                            val index = view.messages.indexOfFirst { it.key == msg.key }
                                            val fold = subagentMessageFold(view.messages, index, userExpanded[msg.key])
                                            SubagentChildMessage(
                                                msg = msg,
                                                fold = fold,
                                                onToggleFold = { userExpanded[msg.key] = fold.collapsed },
                                                onOpenAttachment = { openAttachment(it) },
                                                onOpenFile = onOpenFile,
                                            )
                                        }
                                        is DisplayItem.Process -> {
                                            // 在跑过程组（R5）：组内最后一条 == 最新消息且子代理还活着 ⇒ 自动展开（手动优先）
                                            val groupAlive = view.alive &&
                                                item.group.messages.lastOrNull()?.key == lastMsgKey
                                            val expanded = subagentProcessActive(
                                                userExpanded = processExpanded[item.group.key],
                                                alive = groupAlive,
                                            )
                                            SubagentProcessGroup(
                                                group = item.group,
                                                expanded = expanded,
                                                running = groupAlive,
                                                toolExpanded = toolExpanded,
                                                onToggle = { processExpanded[item.group.key] = !expanded },
                                                onToggleTool = { key -> toolExpanded[key] = !(toolExpanded[key] ?: false) },
                                            )
                                        }
                                    }
                                }
                            }
                            if (jumpVisible) {
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 12.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    color = c.surfaceVariant,
                                ) {
                                    TextButton(
                                        onClick = {
                                            gate.onUserScroll(ScrollPos(0, 0), movedTowardsNew = true)
                                            following = gate.following
                                            jumpDirection = JumpDirection.None
                                            scope.launch { listState.scrollToItem(0) }
                                        },
                                        modifier = Modifier.semantics { contentDescription = jumpAria },
                                    ) {
                                        Text(t("subagent.jumpLatest"), fontSize = 12.sp, color = c.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // 全屏查看（O2）：与主会话同一查看器（双指缩放 / 单指平移 / 点空白关闭）
    viewerTarget?.let { target ->
        FullScreenImage(
            context = context,
            uri = target.uri,
            title = target.name,
            onDismiss = { viewerTarget = null },
        )
    }
}

/**
 * 视图内的可切换列表（dispatch-r4 §2.1）：页头/只读提示下面**一行横滑**，行高 44dp（≥ 40dp 点击区）。
 *
 * 只有这三态：正文就是它（高亮）→ 点不动；能开子会话 → 点 = 就地换正文；`childSessionId` 缺失 ⇒ 置灰
 * 并在副标题后面写原因（[subagentRowBlockedReason]），不是「点了再报错」。
 */
@Composable
private fun SubagentSwitchStrip(
    runs: List<SubagentRun>,
    selectedRunId: String?,
    onSwitch: (SubagentRun) -> Unit,
) {
    val c = LocalPiColors.current
    val listAria = t("subagent.list.aria")
    if (runs.isEmpty()) {
        val emptyAria = t("subagent.list.emptyAria")
        Text(
            t("subagent.list.empty"),
            fontSize = 11.sp,
            color = c.secondary,
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surface)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .semantics { contentDescription = emptyAria },
        )
        return
    }
    LazyRow(
        Modifier
            .fillMaxWidth()
            .background(c.surface)
            .semantics { contentDescription = listAria },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // runId 可能为空（旧服务端缺字段）⇒ 用位置兜底，保证 key 唯一（LazyList 撞 key 会抛）
        items(count = runs.size, key = { "sub-run-" + runs[it].runId.ifBlank { "idx-$it" } }) { index ->
            val run = runs[index]
            SubagentSwitchRow(
                run = run,
                pick = subagentRowPick(run, selectedRunId),
                onClick = { onSwitch(run) },
            )
        }
    }
}

/** 列表一行：label + `状态 · agent · N 步`（选中态高亮 + 左侧竖条；在跑的给 12dp 转圈）。 */
@Composable
private fun SubagentSwitchRow(run: SubagentRun, pick: SubagentRowPick, onClick: () -> Unit) {
    val c = LocalPiColors.current
    val isSelected = pick == SubagentRowPick.SELECTED
    val blocked = pick == SubagentRowPick.BLOCKED
    val meta = buildString {
        append(subagentMetaText(run))
        val reason = subagentRowBlockedReason(run)
        if (reason.isNotEmpty()) append(" · ").append(reason)
    }
    val rowAria = t("subagent.row.ariaMeta", "label" to run.label, "meta" to meta)
    Row(
        Modifier
            .height(44.dp)
            .width(168.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) c.surfaceVariant else c.background)
            .then(if (blocked) Modifier else Modifier.clickable(onClick = onClick))
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .semantics {
                contentDescription = rowAria
                selected = isSelected
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 选中标记：3dp 竖条（不占文字宽度，也不依赖抽屉那套圆点语义）
        Box(
            Modifier
                .width(3.dp)
                .height(28.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (isSelected) c.primary else androidx.compose.ui.graphics.Color.Transparent),
        )
        Spacer(Modifier.width(7.dp))
        Column(Modifier.weight(1f)) {
            Text(
                run.label,
                fontSize = 13.sp,
                color = if (blocked) c.secondary else c.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                meta,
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
 * steer 行（dispatch-r6 lane A2，PLAN §2.3）：单行输入 +「发送」。
 *
 * `caps` 含 `subagent-steer` ⇒ 可用（单行、占位「给这个子代理补一句（本轮插话）」、按钮「发送」）；
 * 不含（旧服务端 / attach 父会话 / 扩展关闭）⇒ 保持 disabled 外观，占位就是「服务端未接线」。
 * 这里一个请求都不发：点发送只是把活交给 VM（`sendSubagentSteer`），状态码 → 文案在
 * 纯函数 [subagentSteerReply] 里。
 */
@Composable
private fun SubagentSteerBar(
    ui: SubagentSteerUiState,
    draft: String,
    hint: String,
    sending: Boolean,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
) {
    val c = LocalPiColors.current
    val canSend = ui.enabled && !sending && draft.isNotBlank()
    val inputAria = t("subagent.steer.inputAria")
    Column(
        Modifier
            .fillMaxWidth()
            .background(c.surface)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = onDraft,
                enabled = ui.enabled && !sending,
                singleLine = true,
                placeholder = {
                    Text(
                        ui.placeholder.ifEmpty { ui.note },
                        fontSize = 12.sp,
                        color = c.outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = inputAria },
            )
            Spacer(Modifier.width(8.dp))
            TextButton(
                onClick = onSend,
                enabled = canSend,
                modifier = Modifier.semantics {
                    contentDescription = "steer：" + (if (ui.enabled) ui.sendLabel else ui.note)
                },
            ) {
                Text(
                    ui.sendLabel.ifEmpty { SUBAGENT_STEER_SEND_TEXT },
                    fontSize = 13.sp,
                    color = if (canSend) c.primary else c.outline,
                    maxLines = 1,
                )
            }
        }
        if (hint.isNotBlank()) {
            Text(
                hint,
                fontSize = 11.sp,
                color = c.secondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
                    .semantics {
                        contentDescription = hint
                        liveRegion = LiveRegionMode.Polite
                    },
            )
        }
    }
}


/**
 * 只读正文的一行：角色标签 + 正文（user / assistant / tool / toolResult **一律**走 [MarkdownText]，
 * 与主会话同一渲染器，按角色给配色/字号；附件只画紧凑 chip 行，不铺开全文；不挂工具操作）。
 *
 * android-subagent-panel-r1：可折叠的 user 消息（首条任务默认折起）由 [fold] 决定显示有界预览还是全文；
 * `展开`/`收起` 只切换调用方的本地 remember 状态，这里不发请求、不碰任何写入动作。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SubagentChildMessage(
    msg: ChatMessage,
    fold: SubagentMessageFold,
    onToggleFold: () -> Unit,
    onOpenAttachment: (MessageAttachment) -> Unit,
    onOpenFile: (FileRef) -> Unit,
) {
    val c = LocalPiColors.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val (label, color) = when (msg.role) {
        "user" -> t("subagent.role.user") to c.primary
        "assistant" -> t("subagent.role.assistant") to c.onBackground
        "tool", "toolResult" -> t("subagent.role.tool") to c.secondary
        else -> msg.role to c.secondary
    }
    val textColor = when (msg.role) {
        "tool", "toolResult" -> c.secondary
        else -> c.onBackground
    }
    val folded = fold.collapsible && fold.collapsed
    val body = if (folded) fold.preview else msg.text
    // 只读长按菜单（R4）：只有「复制全文」；空文本不给菜单（纯函数 subagentCopyMenuActions）
    val copyActions = subagentCopyMenuActions(msg.text)
    var menuOpen by remember(msg.key) { mutableStateOf(false) }
    val copiedToast = t("common.copied")
    // 正文文件引用 chip（O3）：折叠预览不抽（半截路径会误判），展开后一次算出
    val refs = remember(body, folded, msg.role) {
        if (!folded && body.isNotBlank() && (msg.role == "user" || msg.role == "assistant")) {
            findFileRefs(body, null)
        } else emptyList()
    }
    Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = {},
                    onLongClick = { if (copyActions.isNotEmpty()) menuOpen = true },
                )
        ) {
            Text(label, fontSize = 10.sp, color = color, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            if (msg.attachments.isNotEmpty()) {
                SubagentAttachmentRows(
                    attachments = msg.attachments,
                    collapsed = folded,
                    onOpenAttachment = onOpenAttachment,
                )
                if (body.isNotBlank()) Spacer(Modifier.height(4.dp))
            }
            if (body.isNotBlank()) {
                MarkdownText(
                    text = body,
                    linkColor = c.primary,
                    codeBg = c.surfaceVariant,
                    color = textColor,
                    streaming = msg.streaming && !folded,
                )
            }
            if (refs.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                FileChipRow(refs, onOpen = onOpenFile)
            }
            if (fold.collapsible) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleFold)
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                        .semantics { contentDescription = fold.toggleDescription },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        fold.toggleLabel,
                        fontSize = 12.sp,
                        color = c.primary,
                        maxLines = 1,
                    )
                }
            }
        }
        if (copyActions.isNotEmpty()) {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                copyActions.forEach { action ->
                    DropdownMenuItem(
                        text = { Text(action, fontSize = 13.sp, color = c.onBackground) },
                        onClick = {
                            clipboard.setText(AnnotatedString(msg.text))
                            Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                            menuOpen = false
                        },
                    )
                }
            }
        }
    }
}

/**
 * 过程组（android-subagent-ui-r1）：组头 = 主聊天同款口径（[processHeaderLabel] / [processLabel]）
 * + 展开/收起，默认折叠（[subagentProcessCollapsed]）；组体缩进，工具行走 [SubagentToolRow]，
 * 仅思考的 assistant 走紧凑 [SubagentReasoningRow]（MarkdownText）。
 */
@Composable
private fun SubagentProcessGroup(
    group: ProcessGroup,
    expanded: Boolean,
    running: Boolean,
    toolExpanded: Map<Long, Boolean>,
    onToggle: () -> Unit,
    onToggleTool: (Long) -> Unit,
) {
    val c = LocalPiColors.current
    val headerLabel = processHeaderLabel(group, userCollapsed = !expanded)
    val toggleAria = if (expanded) t("subagent.process.collapse") else t("subagent.process.expand")
    Column(Modifier.fillMaxWidth()) {
        Surface(
            color = c.surfaceVariant.copy(alpha = 0.6f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .semantics { contentDescription = toggleAria },
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (running || group.active) {
                    CircularProgressIndicator(Modifier.size(13.dp), color = c.secondary, strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Outlined.Psychology,
                        contentDescription = null,
                        tint = c.secondary,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    headerLabel,
                    fontSize = 13.sp,
                    color = c.secondary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = c.secondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                group.messages.forEach { msg ->
                    when (msg.role) {
                        "assistant" -> if (msg.reasoning.isNotBlank()) {
                            SubagentReasoningRow(msg)
                        }
                        "tool", "toolResult" -> SubagentToolRow(
                            msg = msg,
                            expanded = toolExpanded[msg.key] == true,
                            onToggle = { onToggleTool(msg.key) },
                        )
                    }
                }
            }
        }
    }
}

/** 过程组内的思考行：紧凑字号 + 原有 MarkdownText（与主会话同一渲染器）。 */
@Composable
private fun SubagentReasoningRow(msg: ChatMessage) {
    val c = LocalPiColors.current
    val reasoningLabel = t("subagent.reasoning")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(c.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .semantics { contentDescription = reasoningLabel },
    ) {
        Text(reasoningLabel, fontSize = 10.sp, color = c.secondary, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        MarkdownText(
            text = msg.reasoning,
            linkColor = c.primary,
            codeBg = c.surfaceVariant,
            color = c.secondary,
            streaming = msg.streaming,
        )
    }
}

/**
 * 过程组内的工具行：折叠态只露 `工具名 · 完成/失败 · 耗时` + 首行摘要；点击展开才露
 * 参数（`toolArgs`）与输出（`msg.text`），失败输出染危险色；摘要数据来自纯函数 [subagentToolSummary]。
 */
@Composable
private fun SubagentToolRow(msg: ChatMessage, expanded: Boolean, onToggle: () -> Unit) {
    val c = LocalPiColors.current
    val summary = subagentToolSummary(msg)
    val argsText = msg.toolArgs.orEmpty()
    val outputText = msg.text
    val toolAria = t("subagent.tool.aria", "name" to summary.name, "state" to summary.state)
    val detailAria = if (expanded) t("subagent.tool.collapseDetail") else t("subagent.tool.expandDetail")
    val argsLabel = t("subagent.tool.args")
    val outputLabel = t("subagent.tool.output")
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onToggle)
            .padding(start = 6.dp, end = 4.dp, top = 5.dp, bottom = 4.dp)
            .semantics { contentDescription = toolAria },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.Build,
                contentDescription = null,
                tint = c.secondary,
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                buildString {
                    append(summary.name).append(" · ").append(summary.state)
                    if (summary.duration.isNotBlank()) append(" · ").append(summary.duration)
                },
                fontSize = 12.sp,
                color = if (summary.isError) c.danger else c.secondary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = detailAria,
                tint = c.secondary,
                modifier = Modifier.size(14.dp),
            )
        }
        if (expanded) {
            if (argsText.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(argsLabel, fontSize = 10.sp, color = c.secondary)
                Text(
                    argsText,
                    fontSize = 12.sp,
                    color = c.secondary,
                    lineHeight = 17.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            if (outputText.isNotBlank()) {
                if (argsText.isNotBlank()) Spacer(Modifier.height(4.dp))
                Text(outputLabel, fontSize = 10.sp, color = c.secondary)
                Text(
                    outputText,
                    fontSize = 12.sp,
                    color = if (summary.isError) c.danger else c.secondary,
                    lineHeight = 17.sp,
                )
            }
        } else if (summary.detail.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                summary.detail,
                fontSize = 11.sp,
                color = c.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 19.dp),
            )
        }
    }
}

/**
 * 附件紧凑行：每行 = 种类（图片/文档）+ 文件名（单行省略），折叠态最多露
 * [SUBAGENT_COLLAPSED_ATTACHMENT_ROWS] 行 + 「附件 N 个」摘要；**不**铺开文档正文。
 */
@Composable
private fun SubagentAttachmentRows(
    attachments: List<MessageAttachment>,
    collapsed: Boolean,
    onOpenAttachment: (MessageAttachment) -> Unit,
) {
    val c = LocalPiColors.current
    val visible = subagentVisibleAttachments(attachments, collapsed)
    val hidden = attachments.size - visible.size
    val summaryAria = subagentAttachmentSummary(attachments)
    val moreLabel = t("subagent.attachment.more", "n" to hidden)
    Column(
        Modifier
            .fillMaxWidth()
            .semantics { contentDescription = summaryAria },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        visible.forEachIndexed { index, chip ->
            // 可点击（O2）：点开与主会话同一去向（图片预览 / 文档下载面板 / 本地打开 / 失效提示）
            val target = attachments.getOrNull(index)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.surfaceVariant)
                    .clickable(enabled = target != null) { target?.let(onOpenAttachment) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(chip.kind, fontSize = 10.sp, color = c.secondary, maxLines = 1)
                Spacer(Modifier.width(6.dp))
                Text(
                    chip.label,
                    fontSize = 12.sp,
                    color = c.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (hidden > 0) {
            Text(
                moreLabel,
                fontSize = 11.sp,
                color = c.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
