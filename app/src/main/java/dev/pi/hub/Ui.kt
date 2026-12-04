package dev.pi.hub

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun AppRoot(vm: AppViewModel) {
    val st by vm.state.collectAsStateWithLifecycle()
    PiTheme {
        when {
            !st.configured || st.showSettings -> ConnectScreen(
                editing = st.configured,
                initialUrl = st.baseUrl,
                initialToken = st.token,
                initialCwd = st.cwd,
                checking = st.checking,
                serverOk = st.serverOk,
                error = st.error,
                onConnect = { u, t, c -> vm.saveConfig(u, t, c) },
                onBack = { vm.closeSettings() },
            )
            else -> Box(Modifier.fillMaxSize()) {
                MainScreen(vm, st)
                // 扩展 UI 对话框：浮层模态卡片，队列里一次只显示最上面一条
                st.uiRequests.firstOrNull()?.let { req -> UiRequestOverlay(req, vm) }
            }
        }
    }
}

/* ------------------------------- Connect ------------------------------- */

@Composable
fun ConnectScreen(
    editing: Boolean,
    initialUrl: String,
    initialToken: String,
    initialCwd: String,
    checking: Boolean,
    serverOk: Boolean,
    error: String?,
    onConnect: (String, String, String) -> Unit,
    onBack: () -> Unit,
) {
    val c = LocalPiColors.current
    var url by rememberSaveable { mutableStateOf(initialUrl.ifBlank { "http://192.168.42.97:6768" }) }
    var token by rememberSaveable { mutableStateOf(initialToken) }
    var cwd by rememberSaveable { mutableStateOf(initialCwd.ifBlank { "/home/xuqianhui" }) }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        if (editing) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = c.onBackground)
                }
                Text("服务器设置", fontSize = 17.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
            }
        }
        Spacer(Modifier.height(if (editing) 12.dp else 80.dp))
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(c.primary),
            contentAlignment = Alignment.Center,
        ) {
            Text("π", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(16.dp))
        Text("Pi", fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = c.onBackground)
        Spacer(Modifier.height(6.dp))
        Text("连接你电脑上的 Agent", fontSize = 14.sp, color = c.secondary)
        Spacer(Modifier.height(32.dp))

        Field("服务器地址", url, { url = it }, placeholder = "http://192.168.42.97:6768")
        Spacer(Modifier.height(12.dp))
        Field("访问令牌", token, { token = it }, placeholder = "~/.config/pi-hub/token", secret = true)
        Spacer(Modifier.height(12.dp))
        Field("默认工作目录", cwd, { cwd = it }, placeholder = "/home/xuqianhui")
        Spacer(Modifier.height(20.dp))

        Button(
            onClick = { onConnect(url, token, cwd) },
            enabled = !checking && token.isNotBlank() && url.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.primary),
        ) {
            if (checking) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            } else {
                Text(if (editing) "保存并连接" else "连接", fontSize = 16.sp)
            }
        }
        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(error, color = c.danger, fontSize = 13.sp)
        }
        if (serverOk && editing) {
            Spacer(Modifier.height(12.dp))
            Text("已连接", color = c.success, fontSize = 13.sp)
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "先在电脑上运行：node bin/pi-hub.mjs serve\n令牌在 ~/.config/pi-hub/token",
            fontSize = 12.sp,
            color = c.secondary,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    secret: Boolean = false,
) {
    val c = LocalPiColors.current
    Column(Modifier.fillMaxWidth()) {
        Text(label, fontSize = 13.sp, color = c.secondary, modifier = Modifier.padding(bottom = 6.dp, start = 2.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(placeholder, fontSize = 14.sp, color = c.secondary.copy(alpha = 0.6f)) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 14.sp),
        )
    }
}

/* --------------------------- 扩展 UI 对话框 --------------------------- */

private fun uiMethodLabel(method: String): String = when (method) {
    "confirm" -> "确认"
    "select" -> "选择"
    "input" -> "输入"
    "editor" -> "编辑文本"
    else -> method
}

/**
 * 扩展对话框（select/confirm/input/editor）。浮层模态卡片，遮住全部交互；
 * 有 timeout 时本地倒计时，到点只关卡片（不再发请求）。
 */
@Composable
private fun UiRequestOverlay(req: UiRequest, vm: AppViewModel) {
    val c = LocalPiColors.current
    // editor 用服务端给的 prefill 起步（为空则空白）
    var text by remember(req.uiId) { mutableStateOf(req.prefill.orEmpty()) }
    var remainingMs by remember(req.uiId) { mutableStateOf(req.timeoutMs) }

    LaunchedEffect(req.uiId, req.timeoutMs) {
        val total = req.timeoutMs ?: return@LaunchedEffect
        var left = total - (System.currentTimeMillis() - req.receivedAt)
        while (left > 0) {
            remainingMs = left
            delay(1000)
            left -= 1000
        }
        remainingMs = 0
        vm.expireUiRequest(req.uiId)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { /* 吃掉点击：模态期间不能穿透到下面 */ }
            .imePadding()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = c.surface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().border(1.dp, c.outline, RoundedCornerShape(18.dp)),
        ) {
            Column(
                Modifier.padding(18.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Build,
                        contentDescription = null,
                        tint = c.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text("扩展请求 · ${uiMethodLabel(req.method)}", fontSize = 11.sp, color = c.secondary)
                    Spacer(Modifier.weight(1f))
                    remainingMs?.let { left ->
                        Text(
                            "${(left + 999) / 1000}s",
                            fontSize = 11.sp,
                            color = if (left <= 10_000) c.danger else c.secondary,
                        )
                    }
                }
                Text(req.title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
                req.message?.let {
                    Text(it, fontSize = 14.sp, lineHeight = 21.sp, color = c.onBackground)
                }

                when (req.method) {
                    "select" -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        req.options.forEach { option ->
                            Surface(
                                onClick = { vm.submitUiValue(req, option) },
                                color = c.surfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    option,
                                    fontSize = 14.sp,
                                    color = c.onBackground,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }

                    "input" -> OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        placeholder = {
                            Text(
                                req.placeholder ?: "输入…",
                                fontSize = 14.sp,
                                color = c.secondary.copy(alpha = 0.7f),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 14.sp),
                    )

                    "editor" -> OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("输入文本…", fontSize = 14.sp, color = c.secondary.copy(alpha = 0.7f)) },
                        shape = RoundedCornerShape(12.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 14.sp),
                    )
                }

                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (req.method) {
                        "confirm" -> {
                            TextButton(onClick = { vm.confirmUiRequest(req, false) }) {
                                Text("拒绝", color = c.secondary)
                            }
                            Button(
                                onClick = { vm.confirmUiRequest(req, true) },
                                colors = ButtonDefaults.buttonColors(containerColor = c.primary),
                            ) { Text("允许") }
                        }

                        "input", "editor" -> {
                            TextButton(onClick = { vm.cancelUiRequest(req) }) {
                                Text("取消", color = c.secondary)
                            }
                            Button(
                                onClick = { vm.submitUiValue(req, text) },
                                colors = ButtonDefaults.buttonColors(containerColor = c.primary),
                            ) { Text("确定") }
                        }

                        else -> TextButton(onClick = { vm.cancelUiRequest(req) }) {
                            Text("取消", color = c.secondary)
                        }
                    }
                }
            }
        }
    }
}

/* -------------------------------- Main -------------------------------- */

@Composable
private fun MainScreen(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchVisible by remember { mutableStateOf(false) }
    var showAddWorkspace by remember { mutableStateOf(false) }
    val turnKeys = remember(st.messages) { buildTurns(st.messages).map { it.first } }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { vm.addAttachment(it, true) }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.addAttachment(it, false) }
    }

    Box(Modifier.fillMaxSize()) {
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = c.surface,
                modifier = Modifier.width(312.dp),
            ) {
                DrawerContent(
                    st = st,
                    searchQuery = searchQuery,
                    searchVisible = searchVisible,
                    onSearchChange = { searchQuery = it },
                    onToggleSearch = { searchVisible = !searchVisible; if (!searchVisible) searchQuery = "" },
                    onNewChat = { path ->
                        vm.newChat(path)
                        scope.launch { drawerState.close() }
                    },
                    onOpen = { s ->
                        vm.openSession(s)
                        scope.launch { drawerState.close() }
                    },
                    onLongPressSession = { s -> vm.startSessionSelection(s.id) },
                    onToggleSession = { s -> vm.toggleSessionSelection(s.id) },
                    onSelectAllSessions = { ids -> vm.selectAllSessions(ids) },
                    onCancelSelection = { vm.cancelSessionSelection() },
                    onShareSessions = { vm.shareSelectedSessions() },
                    onDeleteSessions = { vm.deleteSelectedSessions() },
                    onExpandWorkspace = { ws ->
                        vm.expandWorkspace(ws)
                        scope.launch { drawerState.close() }
                    },
                    onExportWorkspace = { ids -> vm.selectAllSessions(ids) },
                    onHideWorkspace = { path -> vm.hideWorkspace(path) },
                    autoRead = st.autoRead,
                    onToggleAutoRead = { vm.toggleAutoRead() },
                    onAddWorkspace = { showAddWorkspace = true },
                    onRemoveWorkspace = { vm.removeWorkspace(it) },
                    onSettings = {
                        vm.openSettings()
                        scope.launch { drawerState.close() }
                    },
                    onExport = { vm.exportCurrent() },
                )
            }
        },
    ) {
        Scaffold(
            containerColor = c.background,
            topBar = {
                Column {
                    ChatTopBar(
                        title = st.currentTitle.ifBlank { "Pi" },
                        status = st.statusText,
                        onMenu = { scope.launch { drawerState.open() } },
                        onNew = { vm.newChat(null) },
                    )
                    if (st.turnSelection) {
                        TurnSelectionToolbar(
                            count = st.selectedTurnKeys.size,
                            onSelectAll = { vm.selectAllTurns(turnKeys) },
                            onCancel = { vm.cancelTurnSelection() },
                            onShare = { vm.shareSelectedTurns() },
                        )
                    }
                }
            },
            bottomBar = {
                Column {
                    // ui_notify setStatus 的按键覆盖（底栏一行，按 statusKey 覆盖）
                    val statusLine = st.statusOverrides.values.filter { it.isNotBlank() }.joinToString(" · ")
                    if (statusLine.isNotEmpty()) StatusLine(statusLine)
                    st.warnBanner?.let { msg ->
                        NoticeBanner(msg, st.warnLevel) { vm.clearWarn() }
                    }
                    st.uiNotice?.let { msg ->
                        NoticeBanner(msg, BannerLevel.INFO) { vm.clearUiNotice() }
                    }
                    st.error?.let { msg ->
                        ErrorBanner(msg) { vm.clearError() }
                    }
                    InputBar(
                        value = input,
                        onValueChange = { input = it },
                        streaming = st.streaming,
                        thinkingLevel = st.thinkingLevel,
                        thinkingLevels = st.thinkingLevels,
                        attachments = st.attachments,
                        commands = st.commands,
                        contextUsage = st.contextUsage,
                        onOpenUsage = { vm.showUsage() },
                        onPickCommand = { name -> input = "/$name " },
                        onSelectThinking = { vm.setThinkingLevel(it) },
                        onAddImage = {
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onAddFile = { filePicker.launch(arrayOf("*/*")) },
                        onRemoveAttachment = { vm.removeAttachment(it) },
                        onSend = {
                            val text = input
                            input = ""
                            vm.send(text)
                        },
                        onStop = { vm.abort() },
                    )
                }
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                when {
                    st.messages.isEmpty() && st.loadingHistory -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = c.primary, strokeWidth = 2.dp)
                    }
                    st.messages.isEmpty() -> EmptyState(st, onSuggestion = { input = it })
                    else -> MessageList(st, vm)
                }
                if (st.loadingHistory && st.messages.isNotEmpty()) {
                    CircularProgressIndicator(
                        Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(16.dp),
                        color = c.primary, strokeWidth = 2.dp,
                    )
                }
            }
        }
    }

        // 工作区「查看全部会话」二级页：全屏覆盖层，点关闭/返回键都能回去
        st.expandedWorkspace?.let { ws ->
            WorkspaceSessionsOverlay(
                workspace = ws,
                st = st,
                onOpen = { s ->
                    vm.openSession(s)
                    vm.closeExpandedWorkspace()
                },
                onLongPressSession = { s -> vm.startSessionSelection(s.id) },
                onToggleSession = { s -> vm.toggleSessionSelection(s.id) },
                onSelectAllSessions = { ids -> vm.selectAllSessions(ids) },
                onCancelSelection = { vm.cancelSessionSelection() },
                onShareSessions = { vm.shareSelectedSessions() },
                onDeleteSessions = { vm.deleteSelectedSessions() },
                onClose = { vm.closeExpandedWorkspace() },
            )
        }
    }

    // 停止时从队列拿回的文本塞回输入框（换行分隔、保留用户已输入的内容）
    LaunchedEffect(st.draftRestore) {
        val restored = st.draftRestore ?: return@LaunchedEffect
        input = if (input.isBlank()) restored else input.trimEnd() + "\n" + restored
        vm.consumeDraftRestore()
    }

    // 导出完成 → 系统分享面板（FileProvider URI）
    LaunchedEffect(st.shareFile) {
        val path = st.shareFile ?: return@LaunchedEffect
        shareExportedHtml(context, java.io.File(path))
        vm.consumeShareFile()
    }

    // 一次性提示（如「该请求已过期」）几秒后自动消失
    LaunchedEffect(st.uiNotice) {
        if (st.uiNotice == null) return@LaunchedEffect
        delay(4000)
        vm.clearUiNotice()
    }

    if (st.showUsage) {
        UsageDialog(st) { vm.hideUsage() }
    }
    if (showAddWorkspace) {
        AddWorkspaceDialog(
            error = st.error,
            onDismiss = { showAddWorkspace = false },
            onAdd = { path ->
                vm.addWorkspace(path)
                showAddWorkspace = false
            },
        )
    }

    // 待分享内容预览：分享（ACTION_SEND markdown 文件）/ 复制 / 取消
    st.sharePreview?.let { preview ->
        SharePreviewDialog(
            preview = preview,
            onShare = {
                st.sharePreviewPath?.let { path -> shareMarkdown(context, java.io.File(path)) }
                vm.clearSharePreview()
            },
            onCopy = {
                clipboard.setText(AnnotatedString(preview))
                Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                vm.clearSharePreview()
            },
            onDismiss = { vm.clearSharePreview() },
        )
    }
}

@Composable
private fun ChatTopBar(title: String, status: String?, onMenu: () -> Unit, onNew: () -> Unit) {
    val c = LocalPiColors.current
    Column(Modifier.fillMaxWidth().background(c.surface).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onMenu) {
                Icon(Icons.Outlined.Menu, contentDescription = "会话列表", tint = c.onBackground)
            }
            Text(
                title,
                modifier = Modifier.weight(1f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = c.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            IconButton(onClick = onNew) {
                Icon(Icons.Outlined.Add, contentDescription = "新对话", tint = c.onBackground)
            }
        }
        AnimatedVisibility(visible = status != null) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(11.dp), color = c.primary, strokeWidth = 1.5.dp)
                Spacer(Modifier.width(6.dp))
                Text(status ?: "", fontSize = 12.sp, color = c.secondary)
            }
        }
    }
}

@Composable
private fun EmptyState(st: UiState, onSuggestion: (String) -> Unit) {
    val c = LocalPiColors.current
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(c.primary),
            contentAlignment = Alignment.Center,
        ) {
            Text("π", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(20.dp))
        Text("有什么可以帮您的？", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = c.onBackground)
        Spacer(Modifier.height(10.dp))
        Text(
            if (st.serverOk) {
                val ws = workspaceName(st.activeCwd.ifBlank { st.cwd })
                "已连接 · 工作区 $ws"
            } else "未连接服务器",
            fontSize = 13.sp,
            color = c.secondary,
        )
        if (st.serverOk) {
            Spacer(Modifier.height(4.dp))
            Text(
                st.activeCwd.ifBlank { st.cwd },
                fontSize = 11.sp,
                color = c.secondary.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(28.dp))
        Suggestion("看看我电脑上正在进行的项目") { onSuggestion("看看我电脑上正在进行的项目") }
        Spacer(Modifier.height(8.dp))
        Suggestion("总结一下今天的会话") { onSuggestion("总结一下今天的会话") }
    }
}

@Composable
private fun Suggestion(text: String, onClick: () -> Unit) {
    val c = LocalPiColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = c.surfaceVariant,
    ) {
        Text(
            text,
            fontSize = 13.sp,
            color = c.onBackground,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun MessageList(st: UiState, vm: AppViewModel) {
    val listState = rememberLazyListState()
    val reversed = remember(st.messages) { st.messages.asReversed() }
    // 消息 key → 所属轮 key（轮首条消息的 key）：点哪条都选中整轮
    val turnKeyByMsg = remember(st.messages) {
        val map = HashMap<Long, Long>()
        buildTurns(st.messages).forEach { (turnKey, msgs) -> msgs.forEach { map[it.key] = turnKey } }
        map
    }
    val last = st.messages.lastOrNull()
    // reverseLayout：第 0 项就是最底部，长回答流式增长时仍贴着底边。
    LaunchedEffect(st.messages.size, last?.text?.length, last?.reasoning?.length, st.streaming) {
        if (reversed.isNotEmpty() && listState.firstVisibleItemIndex <= 1) {
            runCatching { listState.animateScrollToItem(0) }
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        reverseLayout = true,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(reversed, key = { it.key }) { msg ->
            val turnKey = turnKeyByMsg[msg.key]
            val onTurnClick: (() -> Unit)? = when {
                turnKey == null -> null
                st.turnSelection -> ({ vm.toggleTurnSelection(turnKey) })
                else -> ({ vm.startTurnSelection(turnKey) })
            }
            MessageItem(
                msg,
                speaking = st.speakingKey == msg.key,
                canFork = st.currentId != null && !st.streaming,
                selected = turnKey != null && turnKey in st.selectedTurnKeys,
                onTurnClick = onTurnClick,
                onExpand = { vm.toggleExpand(msg.key) },
                onSpeak = { vm.speakMessage(msg) },
                onFork = { vm.forkFromMessage(msg) },
                onUsage = { vm.showUsage() },
            )
        }
    }
}

@Composable
private fun MessageItem(
    msg: ChatMessage,
    speaking: Boolean,
    canFork: Boolean,
    selected: Boolean = false,
    onTurnClick: (() -> Unit)? = null,
    onExpand: () -> Unit,
    onSpeak: () -> Unit,
    onFork: () -> Unit,
    onUsage: () -> Unit,
) {
    val c = LocalPiColors.current
    when (msg.role) {
        "user" -> {
            val maxWidth = (LocalConfiguration.current.screenWidthDp * 0.8f).dp
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Surface(
                    color = c.userBubble,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .widthIn(max = maxWidth)
                        .then(if (selected) Modifier.border(2.dp, c.primary, RoundedCornerShape(18.dp)) else Modifier)
                        .then(if (onTurnClick != null) Modifier.clickable { onTurnClick() } else Modifier),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            msg.text,
                            fontSize = 16.sp,
                            lineHeight = 25.sp,
                            color = c.userText,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (selected) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = "已选中",
                                tint = c.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        "assistant" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (msg.reasoning.isNotBlank()) {
                ReasoningBlock(msg)
            }
            if (msg.text.isNotBlank() || msg.streaming || selected) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .then(if (selected) Modifier.border(2.dp, c.primary, RoundedCornerShape(12.dp)) else Modifier)
                        .then(if (onTurnClick != null) Modifier.clickable { onTurnClick() } else Modifier)
                        .padding(if (selected) 10.dp else 0.dp)
                ) {
                    if (selected) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = "已选中",
                                tint = c.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    if (msg.text.isNotBlank()) {
                        MarkdownText(
                            text = msg.text,
                            linkColor = c.primary,
                            codeBg = c.codeBg,
                            color = c.onBackground,
                            streaming = msg.streaming,
                        )
                    } else if (msg.streaming) {
                        TypingDots()
                    }
                }
            }
            if (msg.streaming && msg.usage != null) {
                Text(
                    "生成中 · ${formatTokens(msg.usage.totalTokens)} tokens",
                    fontSize = 11.sp,
                    color = c.secondary,
                )
            }
            if (!msg.streaming && (msg.text.isNotBlank() || msg.usage != null)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (msg.text.isNotBlank()) {
                        IconButton(onClick = onSpeak, modifier = Modifier.size(30.dp)) {
                            Icon(
                                if (speaking) Icons.Outlined.Stop else Icons.Outlined.VolumeUp,
                                contentDescription = if (speaking) "停止朗读" else "朗读",
                                tint = if (speaking) c.primary else c.secondary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        CopyButton(msg.text)
                    }
                    if (canFork) {
                        IconButton(onClick = onFork, modifier = Modifier.size(30.dp)) {
                            Icon(
                                Icons.Outlined.CallSplit,
                                contentDescription = "分叉会话",
                                tint = c.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    if (msg.usage != null) {
                        IconButton(onClick = onUsage, modifier = Modifier.size(30.dp)) {
                            Icon(
                                Icons.Outlined.QueryStats,
                                contentDescription = "用量统计",
                                tint = c.secondary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }
        }

        "tool" -> ToolRow(msg, onExpand)
        "toolResult" -> ToolResultRow(msg, onExpand)
        "error" -> Surface(
            color = c.danger.copy(alpha = 0.08f),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(
                "⚠ ${msg.text}",
                fontSize = 13.sp,
                color = c.danger,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

@Composable
private fun CopyButton(text: String) {
    val c = LocalPiColors.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    IconButton(onClick = {
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
    }, modifier = Modifier.size(30.dp)) {
        Icon(Icons.Outlined.ContentCopy, contentDescription = "复制", tint = c.secondary, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun ReasoningBlock(msg: ChatMessage) {
    val c = LocalPiColors.current
    var expanded by remember(msg.key) { mutableStateOf(false) }
    val showContent = expanded || (msg.streaming && msg.text.isBlank())
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Psychology, contentDescription = null, tint = c.secondary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (msg.streaming && msg.text.isBlank()) "思考中…" else "已深度思考",
                fontSize = 13.sp,
                color = c.secondary,
            )
            Icon(
                if (showContent) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = c.secondary,
                modifier = Modifier.size(15.dp),
            )
        }
        AnimatedVisibility(visible = showContent) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .border(0.dp, Color.Transparent, RoundedCornerShape(10.dp))
            ) {
                Text(
                    msg.reasoning,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = c.secondary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun TypingDots() {
    val c = LocalPiColors.current
    Text("•••", fontSize = 18.sp, color = c.secondary, letterSpacing = 2.sp)
}

@Composable
private fun ToolRow(msg: ChatMessage, onExpand: () -> Unit) {
    val c = LocalPiColors.current
    Surface(
        color = c.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().clickable { onExpand() },
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Build, contentDescription = null, tint = c.secondary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    (msg.toolName ?: "tool") + if (msg.toolDone) "" else " · 执行中…",
                    fontSize = 13.sp,
                    color = c.secondary,
                    fontWeight = FontWeight.Medium,
                )
                if (!msg.toolDone && msg.elapsedMs != null) {
                    // 重连补状态帧给的 elapsedMs：直接显示，不自己累加时钟
                    Spacer(Modifier.width(6.dp))
                    Text("已运行 ${elapsedLabel(msg.elapsedMs)}", fontSize = 11.sp, color = c.secondary)
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    if (msg.expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null, tint = c.secondary, modifier = Modifier.size(14.dp),
                )
            }
            if (msg.expanded && msg.text.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    msg.text,
                    fontSize = 12.sp,
                    color = c.secondary,
                    lineHeight = 17.sp,
                )
            } else if (msg.text.isNotBlank()) {
                // 折叠时也给一行摘要，tool_progress 的实时输出才可见
                Spacer(Modifier.height(4.dp))
                Text(
                    msg.text.lineSequence().first(),
                    fontSize = 11.sp,
                    color = c.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ToolResultRow(msg: ChatMessage, onExpand: () -> Unit) {
    val c = LocalPiColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onExpand() }
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Text(
            if (msg.expanded) "工具输出 ▾" else "工具输出 ▸",
            fontSize = 12.sp,
            color = c.secondary,
        )
        if (msg.expanded) {
            Spacer(Modifier.height(4.dp))
            Text(
                msg.text.take(4000),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = c.secondary,
                maxLines = 60,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun NoticeBanner(message: String, level: BannerLevel, onDismiss: () -> Unit) {
    val c = LocalPiColors.current
    val tint = when (level) {
        BannerLevel.INFO -> c.primary
        BannerLevel.WARN -> c.warn
        BannerLevel.ERROR -> c.danger
    }
    val mark = if (level == BannerLevel.INFO) "ℹ" else "⚠"
    Row(
        Modifier
            .fillMaxWidth()
            .background(tint.copy(alpha = 0.12f))
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$mark $message", fontSize = 12.sp, color = tint, modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = tint, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun StatusLine(text: String) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(c.success))
        Spacer(Modifier.width(7.dp))
        Text(text, fontSize = 11.sp, color = c.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.danger.copy(alpha = 0.08f))
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⚠ $message", fontSize = 12.sp, color = c.danger, modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = c.danger, modifier = Modifier.size(15.dp))
        }
    }
}

/**
 * 输入框以 `/` 开头且还没进入参数阶段（没有空白）时返回待匹配前缀；否则 null（不弹候选）。
 * `skill:` 这种前缀参不参与匹配由 name 自身决定（服务端返回的名字就带前缀）。
 */
private fun slashQueryOf(value: String): String? {
    if (!value.startsWith("/")) return null
    if (value.any { it.isWhitespace() }) return null
    return value.removePrefix("/")
}

private fun ctxPercentLabel(percent: Double): String =
    if (percent >= 10.0) String.format("%.0f%%", percent) else String.format("%.1f%%", percent)

/** 工具已运行时长（重连补状态帧的 elapsedMs）：`45s` / `2m30s` / `1h04m`。 */
private fun elapsedLabel(ms: Long): String {
    val s = ms / 1000
    return when {
        s < 60 -> "${s}s"
        s < 3600 -> "${s / 60}m${(s % 60).toString().padStart(2, '0')}s"
        else -> "${s / 3600}h${((s % 3600) / 60).toString().padStart(2, '0')}m"
    }
}

@Composable
private fun CommandSuggestions(commands: List<SlashCommand>, onPick: (String) -> Unit) {
    val c = LocalPiColors.current
    Surface(
        color = c.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 4.dp)) {
            commands.forEach { cmd ->
                val (label, tint) = when (cmd.source) {
                    "skill" -> "skill" to c.primary
                    "prompt" -> "prompt" to c.success
                    else -> "ext" to c.warn
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(cmd.name) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(tint.copy(alpha = 0.15f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(label, fontSize = 9.sp, color = tint, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "/" + cmd.name,
                        fontSize = 13.sp,
                        color = c.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val desc = cmd.description
                    if (desc != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (desc.length > 40) desc.take(40) + "…" else desc,
                            fontSize = 11.sp,
                            color = c.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 168.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    streaming: Boolean,
    thinkingLevel: String,
    thinkingLevels: List<String>,
    attachments: List<PendingAttachment>,
    commands: List<SlashCommand>,
    contextUsage: ContextUsage?,
    onOpenUsage: () -> Unit,
    onPickCommand: (String) -> Unit,
    onSelectThinking: (String) -> Unit,
    onAddImage: () -> Unit,
    onAddFile: () -> Unit,
    onRemoveAttachment: (Long) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val c = LocalPiColors.current
    val context = LocalContext.current
    var attachMenu by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .background(c.surface)
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        if (attachments.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                attachments.forEach { att ->
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.surfaceVariant)
                            .padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AttachmentThumb(context, att, size = 40)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            att.name,
                            fontSize = 11.sp,
                            color = c.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 96.dp),
                        )
                        IconButton(onClick = { onRemoveAttachment(att.id) }, modifier = Modifier.size(22.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "移除", tint = c.secondary, modifier = Modifier.size(13.dp))
                        }
                    }
                }
            }
        }
        var reasoningMenu by remember { mutableStateOf(false) }
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 上下文占用 chip：>70% 橙、>85% 红；点开复用用量弹窗（含 tokens/窗口/费用/轮数）
            if (contextUsage != null) {
                val pct = contextUsage.percent
                val tint = when {
                    pct > 85.0 -> c.danger
                    pct > 70.0 -> c.warn
                    else -> c.secondary
                }
                Surface(
                    onClick = onOpenUsage,
                    shape = RoundedCornerShape(18.dp),
                    color = if (pct > 70.0) tint.copy(alpha = 0.12f) else c.surfaceVariant,
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.QueryStats,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("ctx ${ctxPercentLabel(pct)}", fontSize = 12.sp, color = tint)
                    }
                }
            }
            Box {
                val active = thinkingLevel != "off"
                Surface(
                    onClick = { reasoningMenu = true },
                    shape = RoundedCornerShape(18.dp),
                    color = if (active) c.userBubble else c.surfaceVariant,
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Psychology,
                            contentDescription = null,
                            tint = if (active) c.primary else c.secondary,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "推理 ${reasoningLabel(thinkingLevel)}",
                            fontSize = 12.sp,
                            color = if (active) c.primary else c.secondary,
                        )
                        Icon(
                            Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = if (active) c.primary else c.secondary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                DropdownMenu(expanded = reasoningMenu, onDismissRequest = { reasoningMenu = false }) {
                    thinkingLevels.forEach { level ->
                        DropdownMenuItem(
                            text = { Text(reasoningLabel(level)) },
                            trailingIcon = {
                                if (level == thinkingLevel) {
                                    Icon(Icons.Outlined.Check, contentDescription = null, tint = c.primary)
                                }
                            },
                            onClick = {
                                reasoningMenu = false
                                onSelectThinking(level)
                            },
                        )
                    }
                }
            }
        }
        val slashQuery = slashQueryOf(value)
        val candidates = remember(slashQuery, commands) {
            if (slashQuery == null) emptyList()
            else commands.filter { it.name.startsWith(slashQuery, ignoreCase = true) }.take(8)
        }
        if (candidates.isNotEmpty()) {
            CommandSuggestions(candidates, onPick = onPickCommand)
            Spacer(Modifier.height(8.dp))
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = c.surfaceVariant,
            modifier = Modifier.fillMaxWidth().border(1.dp, c.outline, RoundedCornerShape(24.dp)),
        ) {
            Row(
                Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box {
                    IconButton(onClick = { attachMenu = true }, modifier = Modifier.size(38.dp)) {
                        Icon(
                            Icons.Outlined.AttachFile,
                            contentDescription = "添加附件",
                            tint = c.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(expanded = attachMenu, onDismissRequest = { attachMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("图片") },
                            leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                            onClick = { attachMenu = false; onAddImage() },
                        )
                        DropdownMenuItem(
                            text = { Text("文件") },
                            leadingIcon = { Icon(Icons.Outlined.NoteAdd, contentDescription = null) },
                            onClick = { attachMenu = false; onAddFile() },
                        )
                    }
                }
                Box(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    if (value.isEmpty()) {
                        Text("给 Pi 发送消息", fontSize = 16.sp, color = c.secondary)
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, color = c.onBackground),
                        cursorBrush = SolidColor(c.primary),
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                streaming -> c.onBackground
                                value.isNotBlank() -> c.primary
                                else -> c.outline
                            }
                        )
                        .clickable(enabled = streaming || value.isNotBlank()) {
                            if (streaming) onStop() else onSend()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (streaming) Icons.Outlined.Stop else Icons.Outlined.ArrowUpward,
                        contentDescription = if (streaming) "停止" else "发送",
                        tint = if (streaming || value.isNotBlank()) Color.White else c.secondary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

/* ------------------------------- Drawer ------------------------------- */

@Composable
private fun DrawerContent(
    st: UiState,
    searchQuery: String,
    searchVisible: Boolean,
    onSearchChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onNewChat: (String?) -> Unit,
    onOpen: (SessionItem) -> Unit,
    onLongPressSession: (SessionItem) -> Unit,
    onToggleSession: (SessionItem) -> Unit,
    onSelectAllSessions: (List<String>) -> Unit,
    onCancelSelection: () -> Unit,
    onShareSessions: () -> Unit,
    onDeleteSessions: () -> Unit,
    onExpandWorkspace: (Workspace) -> Unit,
    onExportWorkspace: (List<String>) -> Unit,
    onHideWorkspace: (String) -> Unit,
    autoRead: Boolean,
    onToggleAutoRead: () -> Unit,
    onAddWorkspace: () -> Unit,
    onRemoveWorkspace: (String) -> Unit,
    onSettings: () -> Unit,
    onExport: () -> Unit,
) {
    val c = LocalPiColors.current
    val groups = remember(st.sessions, st.workspaces, searchQuery) {
        buildWorkspaceGroups(st.sessions, st.workspaces, searchQuery)
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(c.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text("π", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.width(9.dp))
            Text("Pi", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.onBackground)
            Spacer(Modifier.weight(1f))
            Text(
                if (st.serverOk) "已连接" else "离线",
                fontSize = 11.sp,
                color = if (st.serverOk) c.success else c.danger,
            )
        }
        if (st.sessionSelection) {
            SelectionToolbar(
                countLabel = "已选 ${st.selectedSessionIds.size}",
                onSelectAll = { onSelectAllSessions(groups.flatMap { it.second }.map { s -> s.id }) },
                onCancel = onCancelSelection,
            )
        } else {
            DrawerAction("开启新对话", Icons.Outlined.Add) { onNewChat(st.activeCwd) }
            DrawerAction("搜索", Icons.Outlined.Search) { onToggleSearch() }
            DrawerAction("新建工作区", Icons.Outlined.CreateNewFolder) { onAddWorkspace() }
            if (searchVisible) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    placeholder = { Text("搜索会话…", fontSize = 13.sp, color = c.secondary) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 14.sp),
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = "清空", tint = c.secondary)
                            }
                        }
                    },
                )
            }
        }
        HorizontalDivider(Modifier.padding(top = 4.dp), color = c.outline)
        Text(
            "工作区",
            fontSize = 11.sp,
            color = c.secondary,
            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
        )

        if (groups.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (st.sessionsLoading) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = c.primary, strokeWidth = 2.dp)
                } else {
                    Text(
                        if (searchQuery.isBlank()) "还没有会话" else "没有匹配的会话",
                        fontSize = 13.sp,
                        color = c.secondary,
                    )
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                groups.forEach { (ws, sessions) ->
                    val active = ws.path == st.activeCwd && ws.path.isNotBlank()
                    val limit = workspacePreviewLimit(sessions.size, active)
                    // 搜索时用户明确找过：不截断，直接给全
                    val truncated = searchQuery.isBlank() && sessions.size > limit
                    val shown = if (truncated) sessions.take(limit) else sessions
                    item(key = "ws-${ws.path}") {
                        WorkspaceHeader(
                            workspace = ws,
                            active = active,
                            sessions = sessions,
                            onNewChat = { onNewChat(ws.path) },
                            onViewAll = { onExpandWorkspace(ws) },
                            onExport = { ids -> onExportWorkspace(ids) },
                            onRemove = { onRemoveWorkspace(ws.path) },
                            onHide = { onHideWorkspace(ws.path) },
                        )
                    }
                    items(shown, key = { it.id }) { s ->
                        SessionRow(
                            session = s,
                            active = s.id == st.currentId,
                            selecting = st.sessionSelection,
                            selected = s.id in st.selectedSessionIds,
                            onClick = { if (st.sessionSelection) onToggleSession(s) else onOpen(s) },
                            onLongClick = { onLongPressSession(s) },
                        )
                    }
                    if (truncated) {
                        item(key = "more-${ws.path}") {
                            ShowAllSessionsRow(count = sessions.size) { onExpandWorkspace(ws) }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = c.outline)
        if (st.sessionSelection) {
            SelectionActionBar(
                onShare = onShareSessions,
                onDelete = onDeleteSessions,
                onCancel = onCancelSelection,
            )
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.VolumeUp, contentDescription = null, tint = c.secondary, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(10.dp))
                Text("自动朗读回答", fontSize = 13.sp, color = c.onBackground, modifier = Modifier.weight(1f))
                Switch(checked = autoRead, onCheckedChange = { onToggleAutoRead() })
            }
            HorizontalDivider(color = c.outline)
            DrawerAction("导出并分享当前会话", Icons.Outlined.Share) { onExport() }
            HorizontalDivider(color = c.outline)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onSettings() }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Settings, contentDescription = null, tint = c.secondary, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(10.dp))
                Text("服务器设置", fontSize = 13.sp, color = c.secondary)
                Spacer(Modifier.weight(1f))
                Text(
                    st.baseUrl.removePrefix("http://").removePrefix("https://"),
                    fontSize = 11.sp,
                    color = c.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 140.dp),
                )
            }
        }
    }
}

@Composable
private fun DrawerAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = c.secondary, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 15.sp, color = c.onBackground)
    }
}

@Composable
private fun SelectionToolbar(countLabel: String, onSelectAll: () -> Unit, onCancel: () -> Unit) {
    val c = LocalPiColors.current
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(countLabel, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.primary)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onSelectAll) { Text("全选", fontSize = 13.sp) }
        TextButton(onClick = onCancel) { Text("取消", fontSize = 13.sp, color = c.secondary) }
    }
}

/** 多选模式的底部操作条：生成分享内容 / 删除选中（弹确认）/ 取消。 */
@Composable
private fun SelectionActionBar(onShare: () -> Unit, onDelete: () -> Unit, onCancel: () -> Unit) {
    val c = LocalPiColors.current
    var confirmDelete by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Button(
            onClick = onShare,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.primary),
        ) { Text("生成分享内容", fontSize = 14.sp) }
        TextButton(onClick = { confirmDelete = true }) {
            Text("删除选中", fontSize = 13.sp, color = c.danger)
        }
        TextButton(onClick = onCancel) { Text("取消", fontSize = 13.sp, color = c.secondary) }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除选中会话") },
            text = { Text("选中的会话文件会从电脑上永久删除。") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("删除", color = c.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun ShowAllSessionsRow(count: Int, onClick: () -> Unit) {
    val c = LocalPiColors.current
    Text(
        "查看全部 $count 个会话 ›",
        fontSize = 12.sp,
        color = c.secondary,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
    )
}

/**
 * 侧边栏每个工作区默认展示的会话条数：按总量分档 3–7，当前工作区 +1，
 * 结果夹在 [3,7] 内且不超过 total（total≤3 时全显）。
 */
internal fun workspacePreviewLimit(total: Int, active: Boolean): Int {
    if (total <= 3) return total
    val base = when {
        total <= 5 -> 3
        total <= 10 -> 4
        total <= 20 -> 5
        total <= 35 -> 6
        else -> 7
    }
    val bumped = if (active) base + 1 else base
    return minOf(total, minOf(7, maxOf(3, bumped)))
}

@Composable
private fun WorkspaceHeader(
    workspace: Workspace,
    active: Boolean,
    sessions: List<SessionItem>,
    onNewChat: () -> Unit,
    onViewAll: () -> Unit,
    onExport: (List<String>) -> Unit,
    onRemove: () -> Unit,
    onHide: () -> Unit,
) {
    val c = LocalPiColors.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val count = sessions.size
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (active) c.surfaceVariant.copy(alpha = 0.6f) else Color.Transparent)
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(workspaceColor(workspace.path)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                workspace.name.take(1).uppercase(),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                workspace.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = c.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (workspace.path.isNotBlank()) {
                Text(
                    workspace.path,
                    fontSize = 10.sp,
                    color = c.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (workspace.path.isNotBlank()) {
            IconButton(onClick = onNewChat, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Outlined.Add, contentDescription = "在此工作区新对话", tint = c.secondary, modifier = Modifier.size(17.dp))
            }
        }
        // 所有工作区都有 ⋮（含从 cwd 派生出来的、以及「未分类」）
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "工作区选项", tint = c.secondary, modifier = Modifier.size(17.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("在此工作区新对话") },
                    enabled = workspace.path.isNotBlank(),
                    onClick = {
                        menu = false
                        onNewChat()
                    },
                )
                DropdownMenuItem(
                    text = { Text("查看全部会话（$count）") },
                    enabled = count > 0,
                    onClick = {
                        menu = false
                        onViewAll()
                    },
                )
                DropdownMenuItem(
                    text = { Text("导出并分享此工作区") },
                    enabled = count > 0,
                    onClick = {
                        menu = false
                        onExport(sessions.map { it.id })
                    },
                )
                DropdownMenuItem(
                    text = { Text("复制工作区路径") },
                    enabled = workspace.path.isNotBlank(),
                    onClick = {
                        menu = false
                        clipboard.setText(AnnotatedString(workspace.path))
                        Toast.makeText(context, "已复制路径", Toast.LENGTH_SHORT).show()
                    },
                )
                DropdownMenuItem(
                    text = { Text(if (workspace.custom) "从侧边栏移除" else "隐藏此工作区") },
                    enabled = workspace.path.isNotBlank(),
                    onClick = {
                        menu = false
                        if (workspace.custom) onRemove() else onHide()
                    },
                )
            }
        }
    }
}

private fun workspaceColor(path: String): Color {
    val palette = listOf(
        Color(0xFFB0567A), Color(0xFF4D6BFE), Color(0xFF2F9E75),
        Color(0xFFB0782F), Color(0xFF7A5AF8), Color(0xFF3A8FB7),
    )
    if (path.isBlank()) return Color(0xFF9CA3AF)
    return palette[(path.hashCode() and Int.MAX_VALUE) % palette.size]
}

private fun buildWorkspaceGroups(
    sessions: List<SessionItem>,
    workspaces: List<Workspace>,
    query: String,
): List<Pair<Workspace, List<SessionItem>>> {
    val q = query.trim().lowercase()
    val filtered = if (q.isEmpty()) sessions else sessions.filter { s ->
        s.title.lowercase().contains(q) ||
            (s.preview ?: "").lowercase().contains(q) ||
            (s.cwd ?: "").lowercase().contains(q) ||
            (s.name ?: "").lowercase().contains(q)
    }
    val groups = ArrayList<Pair<Workspace, List<SessionItem>>>()
    workspaces.forEach { ws ->
        val items = filtered.filter { (it.cwd ?: "") == ws.path }.sortedByDescending { it.updatedMs }
        if (items.isNotEmpty() || q.isEmpty()) groups += ws to items
    }
    val rest = filtered.filter { s -> workspaces.none { it.path == (s.cwd ?: "") } }
        .sortedByDescending { it.updatedMs }
    if (rest.isNotEmpty()) groups += Workspace("", "未分类", false) to rest
    return groups
}

@Composable
private fun UsageDialog(st: UiState, onDismiss: () -> Unit) {
    val c = LocalPiColors.current
    val stats = remember(st.messages, st.models) { computeStats(st.messages, st.models) }
    // 服务端 /stats 优先（轮数/费用/上下文占用）；拿不到就退回本地按消息计算的统计。
    val server = st.serverStats
    val ctx = server?.contextUsage ?: st.contextUsage
    val modelName = stats.model?.name ?: stats.model?.id
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("用量统计") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                if (ctx != null) {
                    StatRow(
                        "上下文占用",
                        ctxPercentLabel(ctx.percent) +
                            "（" + formatTokens(ctx.tokens) + " / " + formatTokens(ctx.contextWindow) + "）",
                    )
                    HorizontalDivider(Modifier.padding(vertical = 2.dp), color = c.outline)
                }
                if (modelName != null) StatRow("模型", modelName)
                val pricing = stats.model?.cost
                if (pricing != null) {
                    StatRow(
                        "计费 / 1M",
                        "输入 ${formatPrice(pricing.input)} · 输出 ${formatPrice(pricing.output)} · 缓存读 ${formatPrice(pricing.cacheRead)}",
                    )
                }
                when {
                    server != null -> {
                        val t = server.tokens
                        HorizontalDivider(Modifier.padding(vertical = 2.dp), color = c.outline)
                        StatRow("轮数 / LLM 调用", "${server.userMessages} / ${server.assistantMessages}")
                        if (t != null) {
                            StatRow("输入 tokens", formatTokens(t.input))
                            StatRow("缓存读 tokens", formatTokens(t.cacheRead))
                            StatRow("输出 tokens", formatTokens(t.output))
                        }
                        StatRow("总 tokens", formatTokens(t?.totalTokens ?: 0L))
                        StatRow("费用", formatUsd(server.costUsd))
                    }
                    stats.hasData -> {
                        HorizontalDivider(Modifier.padding(vertical = 2.dp), color = c.outline)
                        StatRow("轮数 / LLM 调用", "${stats.turns} / ${stats.llmCalls}")
                        StatRow("输入 tokens", formatTokens(stats.input))
                        StatRow(
                            "缓存命中",
                            "${formatTokens(stats.cacheRead)}（${String.format("%.1f%%", stats.cacheHitRate * 100)}）",
                        )
                        StatRow("输出 tokens", formatTokens(stats.output))
                        StatRow("总 tokens", formatTokens(stats.totalTokens))
                        StatRow("费用", formatUsd(stats.costUsd))
                        HorizontalDivider(Modifier.padding(vertical = 2.dp), color = c.outline)
                        StatRow("平均生成速率", String.format("%.1f tok/s", stats.avgTokensPerSecond))
                        StatRow("平均每轮输出", String.format("%.0f tokens", stats.avgOutputPerTurn))
                        stats.model?.contextWindow?.let { StatRow("上下文窗口", formatTokens(it)) }
                    }
                    else -> Text("本次会话还没有可统计的 token 用量。", fontSize = 13.sp, color = c.secondary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭", color = c.primary) }
        },
    )
}

@Composable
private fun StatRow(label: String, value: String) {
    val c = LocalPiColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = c.secondary, modifier = Modifier.widthIn(min = 96.dp))
        Text(
            value,
            fontSize = 13.sp,
            color = c.onBackground,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

@Composable
private fun AddWorkspaceDialog(error: String?, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    val c = LocalPiColors.current
    var path by rememberSaveable { mutableStateOf("/home/xuqianhui/") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建工作区") },
        text = {
            Column {
                Text(
                    "填电脑上的绝对路径（目录必须存在）。工作区就是会话的 cwd。",
                    fontSize = 12.sp,
                    color = c.secondary,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    singleLine = true,
                    label = { Text("路径") },
                    shape = RoundedCornerShape(12.dp),
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, fontSize = 12.sp, color = c.danger)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(path) }, enabled = path.isNotBlank()) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionRow(
    session: SessionItem,
    active: Boolean,
    selecting: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    selected -> c.userBubble
                    active -> c.surfaceVariant
                    else -> Color.Transparent
                }
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Icon(
                if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = if (selected) "已选中" else "未选中",
                tint = if (selected) c.primary else c.secondary,
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    session.title,
                    fontSize = 14.sp,
                    color = c.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (session.live) {
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(6.dp).clip(CircleShape).background(c.success))
                }
            }
            val sub = session.preview?.takeIf { it.isNotBlank() && it != session.title }
            if (sub != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    sub,
                    fontSize = 11.sp,
                    color = c.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 会话内轮次多选的顶部工具条：已选 N 轮 / 全选 / 取消 / 生成分享内容。 */
@Composable
private fun TurnSelectionToolbar(count: Int, onSelectAll: () -> Unit, onCancel: () -> Unit, onShare: () -> Unit) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("已选 $count 轮", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.primary)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onSelectAll) { Text("全选", fontSize = 13.sp) }
        TextButton(onClick = onCancel) { Text("取消", fontSize = 13.sp, color = c.secondary) }
        Button(
            onClick = onShare,
            enabled = count > 0,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.primary),
        ) { Text("生成分享内容", fontSize = 13.sp) }
    }
}

/** 工作区二级页：全屏覆盖层，工作区名 + 路径 + 关闭 + 该工作区全部会话。 */
@Composable
private fun WorkspaceSessionsOverlay(
    workspace: Workspace,
    st: UiState,
    onOpen: (SessionItem) -> Unit,
    onLongPressSession: (SessionItem) -> Unit,
    onToggleSession: (SessionItem) -> Unit,
    onSelectAllSessions: (List<String>) -> Unit,
    onCancelSelection: () -> Unit,
    onShareSessions: () -> Unit,
    onDeleteSessions: () -> Unit,
    onClose: () -> Unit,
) {
    val c = LocalPiColors.current
    val sessions = remember(st.sessions, workspace.path) {
        st.sessions.filter { (it.cwd ?: "") == workspace.path }.sortedByDescending { it.updatedMs }
    }
    Surface(color = c.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = c.onBackground)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        workspace.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (workspace.path.isNotBlank()) {
                        Text(
                            workspace.path,
                            fontSize = 11.sp,
                            color = c.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = c.secondary)
                }
            }
            HorizontalDivider(color = c.outline)
            if (st.sessionSelection) {
                SelectionToolbar(
                    countLabel = "已选 ${st.selectedSessionIds.size}",
                    onSelectAll = { onSelectAllSessions(sessions.map { it.id }) },
                    onCancel = onCancelSelection,
                )
            }
            Text(
                "全部会话（${sessions.size}）",
                fontSize = 11.sp,
                color = c.secondary,
                modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 4.dp),
            )
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                items(sessions, key = { it.id }) { s ->
                    SessionRow(
                        session = s,
                        active = s.id == st.currentId,
                        selecting = st.sessionSelection,
                        selected = s.id in st.selectedSessionIds,
                        onClick = { if (st.sessionSelection) onToggleSession(s) else onOpen(s) },
                        onLongClick = { onLongPressSession(s) },
                    )
                }
            }
            if (st.sessionSelection) {
                HorizontalDivider(color = c.outline)
                SelectionActionBar(
                    onShare = onShareSessions,
                    onDelete = onDeleteSessions,
                    onCancel = onCancelSelection,
                )
            }
        }
    }
}

/** 待分享内容预览：分享（ACTION_SEND markdown 文件）/ 复制 / 取消。 */
@Composable
private fun SharePreviewDialog(preview: String, onShare: () -> Unit, onCopy: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalPiColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("待分享内容") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(
                    preview,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    fontFamily = FontFamily.Monospace,
                    color = c.onBackground,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onShare) { Text("分享", color = c.primary) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onCopy) { Text("复制", color = c.secondary) }
                TextButton(onClick = onDismiss) { Text("取消", color = c.secondary) }
            }
        },
    )
}

fun reasoningLabel(level: String): String = when (level) {
    "off" -> "关闭"
    "minimal" -> "最低"
    "low" -> "低"
    "medium" -> "中"
    "high" -> "高"
    "xhigh" -> "极高"
    "max" -> "最大"
    else -> level
}
