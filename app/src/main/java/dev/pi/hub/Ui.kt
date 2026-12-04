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
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
            else -> MainScreen(vm, st)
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

/* -------------------------------- Main -------------------------------- */

@Composable
private fun MainScreen(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<SessionItem?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { vm.addAttachment(it, true) }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.addAttachment(it, false) }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = c.surface,
                modifier = Modifier.width(300.dp),
            ) {
                DrawerContent(
                    st = st,
                    onNewChat = {
                        vm.newChat()
                        scope.launch { drawerState.close() }
                    },
                    onOpen = { s ->
                        vm.openSession(s)
                        scope.launch { drawerState.close() }
                    },
                    onDelete = { pendingDelete = it },
                    autoRead = st.autoRead,
                    onToggleAutoRead = { vm.toggleAutoRead() },
                    onSettings = {
                        vm.openSettings()
                        scope.launch { drawerState.close() }
                    },
                    onRefresh = { vm.refreshSessions() },
                )
            }
        },
    ) {
        Scaffold(
            containerColor = c.background,
            topBar = {
                ChatTopBar(
                    title = st.currentTitle.ifBlank { "Pi" },
                    status = st.statusText,
                    onMenu = { scope.launch { drawerState.open() } },
                    onNew = { vm.newChat() },
                )
            },
            bottomBar = {
                Column {
                    st.error?.let { msg ->
                        ErrorBanner(msg) { vm.clearError() }
                    }
                    InputBar(
                    value = input,
                    onValueChange = { input = it },
                    streaming = st.streaming,
                    thinking = st.thinking,
                    attachments = st.attachments,
                    onToggleThinking = { vm.toggleThinking() },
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

    pendingDelete?.let { session ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除会话") },
            text = { Text("会话文件会从电脑上永久删除：\n${session.title}") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteSession(session)
                    pendingDelete = null
                }) { Text("删除", color = c.danger) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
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
            if (st.serverOk) "已连接 · ${st.cwd}" else "未连接服务器",
            fontSize = 13.sp,
            color = c.secondary,
        )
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
            MessageItem(
                msg,
                speaking = st.speakingKey == msg.key,
                onExpand = { vm.toggleExpand(msg.key) },
                onSpeak = { vm.speakMessage(msg) },
            )
        }
    }
}

@Composable
private fun MessageItem(
    msg: ChatMessage,
    speaking: Boolean,
    onExpand: () -> Unit,
    onSpeak: () -> Unit,
) {
    val c = LocalPiColors.current
    when (msg.role) {
        "user" -> {
            val maxWidth = (LocalConfiguration.current.screenWidthDp * 0.8f).dp
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Surface(
                    color = c.userBubble,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.widthIn(max = maxWidth),
                ) {
                    Text(
                        msg.text,
                        fontSize = 16.sp,
                        lineHeight = 25.sp,
                        color = c.userText,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }

        "assistant" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (msg.reasoning.isNotBlank()) {
                ReasoningBlock(msg)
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
            if (!msg.streaming && msg.text.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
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

@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    streaming: Boolean,
    thinking: Boolean,
    attachments: List<PendingAttachment>,
    onToggleThinking: () -> Unit,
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
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = thinking,
                onClick = onToggleThinking,
                label = { Text("深度思考", fontSize = 12.sp) },
                leadingIcon = {
                    Icon(Icons.Outlined.Psychology, contentDescription = null, modifier = Modifier.size(15.dp))
                },
                shape = RoundedCornerShape(18.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = c.userBubble,
                    selectedLabelColor = c.primary,
                    selectedLeadingIconColor = c.primary,
                    containerColor = c.surfaceVariant,
                    labelColor = c.secondary,
                    iconColor = c.secondary,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = thinking,
                    borderColor = Color.Transparent,
                    selectedBorderColor = Color.Transparent,
                ),
            )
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
    onNewChat: () -> Unit,
    onOpen: (SessionItem) -> Unit,
    onDelete: (SessionItem) -> Unit,
    autoRead: Boolean,
    onToggleAutoRead: () -> Unit,
    onSettings: () -> Unit,
    onRefresh: () -> Unit,
) {
    val c = LocalPiColors.current
    val grouped = remember(st.sessions) { groupSessions(st.sessions) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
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
        Surface(
            onClick = onNewChat,
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = c.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("开启新对话", fontSize = 14.sp, color = c.onBackground, fontWeight = FontWeight.Medium)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = c.outline)

        if (st.sessions.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (st.sessionsLoading) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = c.primary, strokeWidth = 2.dp)
                } else {
                    Text("还没有会话", fontSize = 13.sp, color = c.secondary)
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                grouped.forEach { (label, sessions) ->
                    item(key = "h-$label") {
                        Text(
                            label,
                            fontSize = 11.sp,
                            color = c.secondary,
                            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    items(sessions, key = { it.id }) { s ->
                        SessionRow(
                            session = s,
                            active = s.id == st.currentId,
                            onClick = { onOpen(s) },
                            onLongClick = { onDelete(s) },
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = c.outline)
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionRow(session: SessionItem, active: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val c = LocalPiColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) c.surfaceVariant else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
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

private fun groupSessions(sessions: List<SessionItem>): List<Pair<String, List<SessionItem>>> {
    val today = LocalDate.now()
    val yesterday = today.minusDays(1)
    val order = listOf("今天", "昨天", "更早")
    val buckets = LinkedHashMap<String, MutableList<SessionItem>>()
    order.forEach { buckets[it] = ArrayList() }
    for (s in sessions) {
        val date = runCatching {
            Instant.ofEpochMilli(s.updatedMs).atZone(ZoneId.systemDefault()).toLocalDate()
        }.getOrNull()
        val label = when {
            date == null -> "更早"
            date == today -> "今天"
            date == yesterday -> "昨天"
            else -> "更早"
        }
        buckets.getValue(label) += s
    }
    return order.mapNotNull { label ->
        val list = buckets.getValue(label)
        if (list.isEmpty()) null else label to list
    }
}
