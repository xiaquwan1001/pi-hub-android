package dev.pi.hub

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 设置（PLAN update-settings-r1 §2.7 P0-1）：**设置首页六类 + 六个二级页**。
 *
 * 为什么要拆：以前设置页是一条 430 行 `ConnectScreen` 的无限长滚动，连接/配对/显示/数据/入口
 * 五类混排，找「字号」要滑过整张地址表；而首连页（1 个地址输入）和设置页（地址表/测速/推荐）
 * 是两种完全不同的信息密度。现在 `ConnectScreen` 只管首连，本文件管设置。
 *
 * FLAG_SECURE 按子页收窄（与独立 `AboutScreen`/`TutorialScreen` 同口径：**不含凭据的页面不设**）：
 * 只有「连接与地址」（有服务器地址/IP）与「设备与配对」（有访问令牌、设备 id/name）进安全窗口；
 * 设置首页 / 显示 / 数据与缓存 / 服务器运维 / 关于与教程 不设 —— 所以这几页可以真机截图。
 */

/** 六类的路由 id（放 `UiState.settingsSection`，null = 设置首页）。 */
internal const val SETTINGS_SECTION_ADDRESS = "address"
internal const val SETTINGS_SECTION_PAIRING = "pairing"
internal const val SETTINGS_SECTION_DISPLAY = "display"
internal const val SETTINGS_SECTION_DATA = "data"
internal const val SETTINGS_SECTION_ADMIN = "admin"
internal const val SETTINGS_SECTION_ABOUT = "about"

/** 设置首页的一行：标题 + 一句「这里面有什么」+ 路由 id。 */
internal data class SettingsCategory(val id: String, val title: String, val subtitle: String)

/** 六类分组（顺序 = 用户从「要连上」到「看更新」的路径）。 */
internal val SETTINGS_CATEGORIES: List<SettingsCategory> = listOf(
    SettingsCategory(SETTINGS_SECTION_ADDRESS, "连接与地址", "地址表 / 端口 / 测速 / 智能推荐"),
    SettingsCategory(SETTINGS_SECTION_PAIRING, "设备与配对", "6 位码配对 / 访问令牌 / 默认工作目录"),
    SettingsCategory(SETTINGS_SECTION_DISPLAY, "显示", "深浅色主题 / 字号"),
    SettingsCategory(SETTINGS_SECTION_DATA, "数据与缓存", "本地缓存与清理 / 已隐藏的工作区"),
    SettingsCategory(SETTINGS_SECTION_ADMIN, "服务器运维", "重启 / 更新 / 重载后恢复中断会话"),
    SettingsCategory(SETTINGS_SECTION_ABOUT, "关于与教程", "本版更新内容 / 使用教程 / 项目地址"),
)

/** 主题三档的展示顺序（值与 `Prefs.themeMode` 一一对应）。 */
private val THEME_OPTIONS = listOf(
    THEME_MODE_SYSTEM to "跟随系统",
    THEME_MODE_LIGHT to "浅色",
    THEME_MODE_DARK to "深色",
)

/**
 * [addressPrefill] = 「智能推荐连接地址」的默认项（`UiState.addressPrefill`，由 AppRoot 显式传入）：
 * 只写进「添加地址」输入框的初始文本，用户可改；**不落盘、不切换生效地址**。
 */
@Composable
fun SettingsScreen(vm: AppViewModel, st: UiState, addressPrefill: String = st.addressPrefill) {
    val section = st.settingsSection
    // 只有含凭据的两页进安全窗口；离开时 clearFlags（DisposableEffect 的 key 变化即 remove）
    SecureWindow(enabled = section == SETTINGS_SECTION_ADDRESS || section == SETTINGS_SECTION_PAIRING)
    // 返回键两个作用域：首页 → 回聊天页；二级页 → 回设置首页（同一时刻只有一个 enabled，不双消费）。
    BackHandler(enabled = section == null) { vm.closeSettings() }
    BackHandler(enabled = section != null) { vm.closeSettingsSection() }
    when (section) {
        SETTINGS_SECTION_ADDRESS -> AddressSettingsPage(vm, st, addressPrefill)
        SETTINGS_SECTION_PAIRING -> PairingSettingsPage(vm, st)
        SETTINGS_SECTION_DISPLAY -> DisplaySettingsPage(vm, st)
        SETTINGS_SECTION_DATA -> DataSettingsPage(vm, st)
        SETTINGS_SECTION_ADMIN -> AdminSettingsPage(vm, st)
        SETTINGS_SECTION_ABOUT -> AboutSettingsPage(vm, st)
        else -> SettingsHomePage(vm, st)
    }
}

/**
 * 安全窗口开关（见文件头口径）：[enabled] 的页面不进截图、不进最近任务缩略图。
 * key 里带 [enabled]，所以「安全页 → 非安全页」会先 dispose（clearFlags）再加/不加，
 * 不会把 secure flag 残留到聊天页或后面的设置页。
 */
@Composable
private fun SecureWindow(enabled: Boolean) {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity, enabled) {
        val window = activity?.window
        if (enabled && window != null) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose { window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/* ----------------------------- 首页 ----------------------------- */

@Composable
private fun SettingsHomePage(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    val updateHint = updateHomeHint(st.appInfo.result, st.appInfo.versionName, st.appInfo.error, st.appInfo.checking)
    SettingsPage(title = "设置", onBack = { vm.closeSettings() }) {
        SETTINGS_CATEGORIES.forEach { cat ->
            SettingsCategoryRow(
                category = cat,
                trailing = if (cat.id == SETTINGS_SECTION_ABOUT) updateHint else null,
                onClick = { vm.openSettingsSection(cat.id) },
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Pi Hub v${st.appInfo.versionName} (code ${st.appInfo.versionCode})",
            fontSize = 12.sp,
            color = c.secondary,
        )
    }
}

/** 分类行：标题 + 副标题 + 可选右侧提示（关于那行显示「发现新版本 vX」，§2.7 P1-6）。 */
@Composable
private fun SettingsCategoryRow(category: SettingsCategory, trailing: String?, onClick: () -> Unit) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(category.title, fontSize = 15.sp, color = c.onBackground)
            Text(category.subtitle, fontSize = 12.sp, color = c.secondary, lineHeight = 16.sp)
        }
        if (!trailing.isNullOrBlank()) {
            Text(
                trailing,
                fontSize = 12.sp,
                color = if (trailing.startsWith("发现新版本")) c.primary else c.secondary,
            )
            Spacer(Modifier.width(4.dp))
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = c.secondary)
    }
    HorizontalDivider(color = c.outline.copy(alpha = 0.6f))
}

/* -------------------------- 二级页骨架 -------------------------- */

/** 二级页统一骨架：返回键 + 标题 + 一个滚动容器（每页自己决定内容密度）。 */
@Composable
private fun SettingsPage(title: String, onBack: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val c = LocalPiColors.current
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = c.onBackground)
            }
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
        }
        Spacer(Modifier.height(8.dp))
        content()
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        color = LocalPiColors.current.secondary,
        modifier = Modifier.padding(bottom = 6.dp, start = 2.dp),
    )
}

/* ------------------------ 1 连接与地址 ------------------------ */

@Composable
private fun AddressSettingsPage(vm: AppViewModel, st: UiState, addressPrefill: String) {
    val c = LocalPiColors.current
    // 「添加地址」输入框：智能推荐的默认项会**自动填进来**（§2.7），只填不落盘，用户可改。
    var newAddress by rememberSaveable { mutableStateOf("") }
    // 「端口」输入框：本地留一份文本，合法值才往上落盘。
    var portText by rememberSaveable(st.defaultPort) { mutableStateOf(st.defaultPort) }
    // 行内编辑中的地址（null = 没在编辑）：手滑写错 IP 的常见场景，不能逼用户删了重加。
    var editingAddress by rememberSaveable { mutableStateOf<String?>(null) }
    var editingAddressText by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(addressPrefill) {
        if (addressPrefill.isNotBlank()) newAddress = addressPrefill
    }
    val effectiveUrl = st.baseUrl

    SettingsPage(title = "连接与地址", onBack = { vm.closeSettingsSection() }) {
        SectionLabel("服务器地址")
        st.hostAddresses.forEach { addr ->
            if (editingAddress != null && normalizeBaseUrl(editingAddress!!) == normalizeBaseUrl(addr)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = editingAddressText,
                        onValueChange = { editingAddressText = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = c.onBackground,
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        onClick = {
                            vm.updateHostAddress(addr, editingAddressText)
                            editingAddress = null
                        },
                        enabled = editingAddressText.trim().isNotBlank(),
                    ) { Text("保存", fontSize = 14.sp) }
                    TextButton(onClick = { editingAddress = null }) {
                        Text("取消", fontSize = 13.sp, color = c.secondary)
                    }
                }
            } else {
                HostAddressRow(
                    address = addr,
                    active = normalizeBaseUrl(addr) == normalizeBaseUrl(effectiveUrl),
                    latency = st.addressProbes
                        .firstOrNull { normalizeBaseUrl(it.url) == normalizeBaseUrl(addr) }
                        ?.let { formatLatency(it) },
                    canDelete = st.hostAddresses.size > 1,
                    onSelect = { vm.selectHostAddress(addr) },
                    onEdit = {
                        editingAddress = addr
                        editingAddressText = addr
                    },
                    onDelete = { vm.removeHostAddress(addr) },
                )
            }
            Spacer(Modifier.height(6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newAddress,
                onValueChange = { newAddress = it },
                modifier = Modifier.weight(1f),
                placeholder = { PiPlaceholder("添加地址（校园网 / Tailscale…）") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 14.sp),
            )
            Spacer(Modifier.width(8.dp))
            TextButton(
                onClick = {
                    vm.addHostAddressEntry(newAddress)
                    newAddress = ""
                },
                enabled = newAddress.trim().isNotBlank(),
            ) { Text("添加", fontSize = 14.sp) }
        }
        // 前缀/去重提示：预览要跟真落盘的值一致（没写端口的 http 地址会被套上「端口」框里那个）。
        val addPreview = withDefaultPort(newAddress, st.defaultPort)
        when {
            newAddress.isBlank() -> Unit
            st.hostAddresses.any { normalizeBaseUrl(it) == normalizeBaseUrl(addPreview) } -> Text(
                "这条已经在列表里，重复的不会再加一条",
                fontSize = 11.sp,
                color = c.secondary,
                modifier = Modifier.padding(start = 2.dp),
            )
            addPreview != newAddress.trim() -> Text(
                "将使用 $addPreview",
                fontSize = 11.sp,
                color = c.secondary,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        // 端口与地址分开配：只影响「没写端口的 http 地址 / 用着旧默认端口的地址」，https 不动。
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("端口", fontSize = 13.sp, color = c.secondary, modifier = Modifier.width(48.dp))
            PortField(portText = portText, onTextChange = { portText = it }) { input ->
                if (normalizePort(input) != null) vm.setDefaultPort(input)
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "http 地址没写端口就用它",
                fontSize = 11.sp,
                color = if (normalizePort(portText) == null) c.danger else c.secondary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { vm.probeAllAddresses() }, enabled = !st.probingAddresses) {
                Text(if (st.probingAddresses) "测速中…" else "全部测速", fontSize = 13.sp)
            }
            Spacer(Modifier.weight(1f))
            Text("自动选最快", fontSize = 13.sp, color = c.onBackground)
            Spacer(Modifier.width(6.dp))
            Switch(
                checked = st.autoAddress,
                onCheckedChange = { vm.setAutoAddress(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = c.primary),
            )
        }
        if (!st.autoAddress) {
            Text(
                "已关闭自动选最快：手动选的地址会被保留（想恢复就打开这个开关）。",
                fontSize = 11.sp,
                color = c.secondary,
                lineHeight = 15.sp,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
        // 「智能推荐连接地址」：地址来自服务端 /v1/reach + 手机侧实测，点名 + 推荐项自动填入上面的输入框。
        ReachSuggestionSection(
            suggestions = st.reachSuggestions,
            loading = st.reachLoading,
            error = st.reachError,
            nextStep = st.reachNextStep,
            listen = st.reachListen,
            prefilled = newAddress,
            onLoadReach = { vm.loadReachSuggestions() },
            onAdoptReach = { vm.adoptReachSuggestion(it) },
            onAdoptAndSwitch = { vm.addAndSwitchAddress(it) },
            onPrefill = { newAddress = it },
            onDismiss = { vm.dismissReachSuggestions() },
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { vm.saveConfig(st.baseUrl, st.token, st.cwd) },
            enabled = st.baseUrl.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.primary),
        ) { Text("保存并连接", fontSize = 16.sp) }
        if (st.serverOk) {
            Spacer(Modifier.height(8.dp))
            Text("已连接", color = c.success, fontSize = 13.sp)
        }
    }
}

/**
 * 端口输入框（P1-1）：设置页与首连页共用一份实现（以前两份逐字拷贝：校验、红字、110dp 宽度）。
 * 只有 [PortField] 调 [onTextChange]；合法值才由调用方落盘（非法输入红字提示、不落盘）。
 */
@Composable
internal fun PortField(
    portText: String,
    onTextChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = portText,
        onValueChange = { input ->
            val digits = input.filter { it.isDigit() }.take(5)
            onTextChange(digits)
            onValueChange(digits)
        },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            color = LocalPiColors.current.onBackground,
            fontSize = 14.sp,
            fontFamily = FontFamily.Monospace,
        ),
        modifier = Modifier.width(110.dp),
    )
}

/**
 * 「智能推荐连接地址」（§2.7）：服务端监听状态 + 每条候选的延迟/不可用原因/修复命令 + 两个显式动作。
 *
 * 排序在 [recommendAddresses]（纯函数，有单测）；这里只负责展示与「填入 / 加入并切换」。
 * 硬约束：**从不静默切换** —— 填入只改输入框，「加入并切换」才改生效地址。
 */
@Composable
private fun ReachSuggestionSection(
    suggestions: List<AddressSuggestion>?,
    loading: Boolean,
    error: String?,
    nextStep: String?,
    listen: ListenState?,
    prefilled: String,
    onLoadReach: () -> Unit,
    onAdoptReach: (String) -> Unit,
    onAdoptAndSwitch: (String) -> Unit,
    onPrefill: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    val clipboard = LocalClipboardManager.current
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onLoadReach, enabled = !loading) {
            Text(if (loading) "获取中…" else "智能推荐连接地址", fontSize = 13.sp)
        }
        Spacer(Modifier.weight(1f))
        if (suggestions != null || error != null) {
            TextButton(onClick = onDismiss) { Text("收起", fontSize = 12.sp, color = c.secondary) }
        }
    }
    if (listen != null) {
        Text(
            "服务端监听 " + listenLabel(listen),
            fontSize = 11.sp,
            color = if (listen.loopbackOnly) c.warn else c.secondary,
            lineHeight = 15.sp,
            modifier = Modifier.padding(start = 2.dp),
        )
    }
    if (error != null) {
        Text(error, fontSize = 12.sp, color = c.danger, lineHeight = 17.sp, modifier = Modifier.padding(start = 2.dp))
    }
    if (suggestions != null) {
        if (suggestions.isEmpty()) {
            // 服务端说「只监听回环」时，把它的建议（USB / Tailscale）抬到前面：用户要的是「那我该怎么办」。
            Text(
                nextStep?.takeIf { it.isNotBlank() } ?: "没有可用候选地址（服务端 /v1/reach 没给出来）",
                fontSize = 12.sp,
                color = c.onBackground,
                lineHeight = 17.sp,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
        suggestions.forEach { s ->
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        reachModeLabel(s.candidate.mode) + " · " + s.url,
                        fontSize = 13.sp,
                        color = c.onBackground,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (s.current) Badge("当前", c.primary)
                    else if (s.known) Badge("已在列表", c.secondary)
                    if (s.recommended) Badge("推荐", c.success)
                }
                Text(
                    suggestionStatusText(s),
                    fontSize = 11.sp,
                    color = when {
                        s.phoneReachable == true -> c.success
                        s.phoneReachable == false || !s.serverUsable -> c.warn
                        else -> c.secondary
                    },
                    lineHeight = 15.sp,
                )
                if (!s.action.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            s.action,
                            fontSize = 11.sp,
                            color = c.secondary,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { clipboard.setText(AnnotatedString(s.action)) }) {
                            Text("复制", fontSize = 12.sp)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { onPrefill(s.url) },
                        enabled = !s.current && prefilled != s.url,
                    ) { Text("填入", fontSize = 12.sp) }
                    TextButton(
                        onClick = { onAdoptReach(s.url) },
                        enabled = !s.known,
                    ) { Text("加入", fontSize = 12.sp) }
                    TextButton(
                        onClick = { onAdoptAndSwitch(s.url) },
                        enabled = !s.current,
                    ) { Text("加入并切换", fontSize = 12.sp) }
                }
            }
            HorizontalDivider(color = c.outline.copy(alpha = 0.5f))
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(
        text,
        fontSize = 10.sp,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
    Spacer(Modifier.width(4.dp))
}

/** 服务端监听态 → 一行中文（`127.0.0.1:6768（仅本机回环）`）。 */
internal fun listenLabel(listen: ListenState): String {
    val host = listen.host?.ifBlank { null } ?: "?"
    val port = listen.port?.toString() ?: "?"
    val where = when {
        listen.wildcard -> "（所有网卡）"
        listen.loopbackOnly -> "（仅本机回环：手机连不上，需要 USB 转发或 Tailscale）"
        else -> ""
    }
    return "$host:$port$where"
}

/** 一条候选的状态文案：手机实测延迟优先，其次服务端 usable/原因（旧服务端没有 reason 时也不空白）。 */
internal fun suggestionStatusText(s: AddressSuggestion): String = when {
    s.phoneReachable == true -> "手机实测可达" + (s.latencyMs?.let { " · $it ms" } ?: "")
    s.phoneReachable == false -> "手机实测不可达" + reasonSuffix(s.reason)
    s.serverUsable -> "服务端可用（还没测）"
    else -> "当前不可用" + reasonSuffix(s.reason)
}

private fun reasonSuffix(reason: String?): String = when (reason) {
    null, "" -> ""
    "loopback_only" -> "：服务端只监听了本机回环"
    "no_tailscale" -> "：没检测到 Tailscale"
    "no_public_entry" -> "：没有公网入口"
    "usb_adb_required" -> "：需要先建 USB 转发"
    else -> "：$reason"
}

/* ------------------------ 2 设备与配对 ------------------------ */

@Composable
private fun PairingSettingsPage(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    var token by rememberSaveable(st.token) { mutableStateOf(st.token) }
    var cwd by rememberSaveable(st.cwd) { mutableStateOf(st.cwd) }
    val home = st.home
    SettingsPage(title = "设备与配对", onBack = { vm.closeSettingsSection() }) {
        // 首选路径：6 位码配对（PLAN auth-simple §1.5）；主令牌退到下面的「高级 / 回退」。
        DevicePairingCard(
            state = st.pairingState,
            deviceId = st.deviceId,
            deviceName = st.deviceName,
            pairedAt = st.pairedAt,
            onClaim = { code -> vm.claimPairing(st.baseUrl, code) },
            onUnpair = { vm.unpairLocal() },
        )
        Spacer(Modifier.height(12.dp))
        Field("访问令牌（高级 / 回退）", token, { token = it }, placeholder = UiCopy.token, secret = true)
        Spacer(Modifier.height(6.dp))
        Text(
            "已配对时只带设备令牌（Bearer），不再签名；这里的长期令牌只在未配对/回退时用。",
            fontSize = 12.sp,
            color = c.secondary,
            lineHeight = 17.sp,
            modifier = Modifier.padding(start = 2.dp),
        )
        Spacer(Modifier.height(12.dp))
        Field("默认工作目录", cwd, { cwd = it }, placeholder = UiCopy.cwd)
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { vm.saveConfig(st.baseUrl, token, cwd) },
            enabled = st.baseUrl.trim().isNotBlank() &&
                (token.trim().isNotBlank() || st.pairingState == PairingState.Paired) &&
                // 默认 cwd 可留空；填了就必须是绝对路径（`~` 先展开，与手输对话框同口径）
                (cwd.isBlank() || resolveHomePath(cwd, home).trim().startsWith("/")),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.primary),
        ) { Text("保存令牌与目录", fontSize = 16.sp) }
    }
}

/* ---------------------------- 3 显示 ---------------------------- */

@Composable
private fun DisplaySettingsPage(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    SettingsPage(title = "显示", onBack = { vm.closeSettingsSection() }) {
        SectionLabel("主题")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            THEME_OPTIONS.forEach { (mode, label) ->
                FilterChip(
                    selected = st.themeMode == mode,
                    onClick = { vm.setThemeMode(mode) },
                    label = { Text(label, fontSize = 13.sp) },
                )
            }
        }
        Text(
            if (st.themeMode == THEME_MODE_SYSTEM) "跟随手机系统的深色/浅色设置" else "固定为${if (st.themeMode == THEME_MODE_DARK) "深色" else "浅色"}，不随系统变化",
            fontSize = 11.sp,
            color = c.secondary,
        )
        Spacer(Modifier.height(16.dp))
        SectionLabel("字号")
        FontScaleSection(
            fontScale = st.fontScale,
            onSetFontScale = { vm.setFontScale(it) },
            onSetFontScaleFollow = { vm.setFontScaleFollow(it) },
        )
    }
}

/** 字号（F5）：跟随系统开关 + 关掉时一排横滑档位 chips（只缩放 sp，dp 布局不变）。首连页与「显示」页共用。 */
@Composable
internal fun FontScaleSection(
    fontScale: String,
    onSetFontScale: (String) -> Unit,
    onSetFontScaleFollow: (Boolean) -> Unit,
) {
    val c = LocalPiColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("跟随系统", fontSize = 13.sp, color = c.onBackground)
        Spacer(Modifier.weight(1f))
        Switch(
            checked = fontScale == "follow",
            onCheckedChange = onSetFontScaleFollow,
            colors = SwitchDefaults.colors(checkedTrackColor = c.primary),
        )
    }
    if (fontScale != "follow") {
        // 单行横滑：窄屏/特大字号下 5 个 chip 不换行也不被裁（与底栏 chip 同口径）
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                "small" to "小",
                "normal" to "标准",
                "large" to "大",
                "xlarge" to "特大",
                "xxlarge" to "特大+",
            ).forEach { (mode, label) ->
                FilterChip(
                    selected = fontScale == mode,
                    onClick = { onSetFontScale(mode) },
                    label = { Text(label, fontSize = 13.sp) },
                )
            }
        }
    }
}

/* -------------------------- 4 数据与缓存 -------------------------- */

@Composable
private fun DataSettingsPage(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    val onUnhideWorkspace: (String) -> Unit = remember(vm) { { path -> vm.unhideWorkspace(path) } }
    SettingsPage(title = "数据与缓存", onBack = { vm.closeSettingsSection() }) {
        SessionCacheSection(
            enabled = st.cacheEnabled,
            retentionDays = st.cacheRetentionDays,
            stats = st.cacheStats,
            onSetEnabled = { vm.setCacheEnabled(it) },
            onSetRetention = { vm.setCacheRetentionDays(it) },
            onClear = { vm.clearCacheNow() },
        )
        if (st.hiddenWorkspaces.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text("已隐藏的工作区", fontSize = 13.sp, color = c.secondary)
            Text(
                "侧边栏隐藏的工作区不会自动回来；要恢复就在这里逐条取消。",
                fontSize = 12.sp,
                color = c.secondary,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
            )
            st.hiddenWorkspaces.forEach { path ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        path,
                        fontSize = 12.sp,
                        color = c.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onUnhideWorkspace(path) }) { Text("取消隐藏", fontSize = 13.sp) }
                }
            }
        }
    }
}

/* -------------------------- 5 服务器运维 -------------------------- */

@Composable
private fun AdminSettingsPage(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    var confirmRestart by rememberSaveable { mutableStateOf(false) }
    // 进这一页才拉状态（旧服务端 404 → 卡片显示「升级 hub」）；监听态来自 /v1/reach.listen。
    LaunchedEffect(Unit) {
        vm.loadAdminStatus()
        vm.loadReachListen()
    }
    val status = st.adminStatus
    SettingsPage(title = "服务器运维", onBack = { vm.closeSettingsSection() }) {
        Text(
            "只重启/更新电脑上的 hub 进程，不改会话内容。默认不自动恢复中断的会话（保守）。",
            fontSize = 12.sp,
            color = c.secondary,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(12.dp))
        when {
            status == null && st.adminLoading -> Text("读取服务端状态…", fontSize = 13.sp, color = c.secondary)
            status == null -> {
                Text(
                    st.adminError ?: "还没读到服务端状态",
                    fontSize = 12.sp,
                    color = if (st.adminError != null) c.danger else c.secondary,
                    lineHeight = 17.sp,
                )
                TextButton(onClick = { vm.loadAdminStatus() }) { Text("重试", fontSize = 13.sp) }
            }
            else -> AdminStatusCard(status, st)
        }
        if (st.adminError != null && status != null) {
            Spacer(Modifier.height(8.dp))
            Text(st.adminError!!, fontSize = 12.sp, color = c.danger, lineHeight = 17.sp)
        }
        Spacer(Modifier.height(14.dp))
        // 「重载后恢复中断会话」：默认关（§2.4 保守语义：不自动 spawn、不重放任何消息）。
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("重载后恢复中断会话", fontSize = 14.sp, color = c.onBackground)
                Text(
                    "打开后重启会把中断的会话按 idle 重建（不重发消息、不跑工具）；关闭时只在上面提示。",
                    fontSize = 11.sp,
                    color = c.secondary,
                    lineHeight = 15.sp,
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = status?.resumeAfterRestart ?: false,
                onCheckedChange = { vm.setResumeAfterRestart(it) },
                enabled = status != null,
                colors = SwitchDefaults.colors(checkedTrackColor = c.primary),
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { confirmRestart = true },
                enabled = status != null && st.adminProgress == null,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.primary),
            ) { Text("重启服务端", fontSize = 14.sp) }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = { vm.updateHub() },
                enabled = status?.canUpdate == true && st.adminProgress == null,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.surfaceVariant),
            ) { Text("更新服务端", fontSize = 14.sp, color = c.onBackground) }
        }
        if (status != null && !status.canUpdate && !status.updateDisabledReason.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                "自更新未开启：" + status.updateDisabledReason + "（在电脑上执行 npm i -g pi-hub-server@latest 再重启）",
                fontSize = 11.sp,
                color = c.secondary,
                lineHeight = 15.sp,
            )
        }
        if (st.adminProgress != null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), color = c.primary, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(st.adminProgress!!, fontSize = 12.sp, color = c.onBackground)
            }
        }
    }
    if (confirmRestart && status != null) {
        RestartConfirmDialog(
            status = status,
            onDismiss = { confirmRestart = false },
            onConfirm = {
                confirmRestart = false
                vm.restartHub()
            },
        )
    }
}

/** 运维状态卡：版本 / 运行时长 / 监听 / 模式 / 能力 + live 会话 + 中断会话提示。 */
@Composable
private fun AdminStatusCard(status: AdminStatus, st: UiState) {
    val c = LocalPiColors.current
    Surface(
        color = c.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, c.outline, RoundedCornerShape(14.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AdminRow("版本", status.version?.let { "v$it" } ?: "未知")
            AdminRow("运行时长", formatUptime(status.startedAt, System.currentTimeMillis()) ?: "未知")
            AdminRow(
                "监听",
                st.reachListen?.let { listenLabel(it) }
                    ?: "在「连接与地址 → 智能推荐」里查看",
            )
            AdminRow(
                "重启方式",
                if (status.mode == "systemd") "systemd（systemctl --user restart）" else "reexec（自己再起一份）",
            )
            AdminRow("live 会话", "${status.liveSessions.size} 个")
            status.lastRestart?.let { last ->
                AdminRow(
                    "上次重启",
                    last.state + (last.startedAt?.let { " · $it" } ?: "") +
                        if (last.resume) "（恢复 ${last.resumed} / 跳过 ${last.skipped}）" else "（未恢复会话）",
                )
            }
            if (status.interrupted.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "上次重启中断了 ${status.interrupted.size} 个会话" +
                        if (status.resumeAfterRestart) "（已按开关尝试恢复）" else "（未自动恢复，内容还在磁盘上）",
                    fontSize = 12.sp,
                    color = c.warn,
                    lineHeight = 17.sp,
                )
                status.interrupted.take(5).forEach { s ->
                    Text(
                        "· " + (s.title ?: s.sessionId.take(8)) + if (s.wasStreaming) "（当时正在生成）" else "",
                        fontSize = 11.sp,
                        color = c.secondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminRow(label: String, value: String) {
    val c = LocalPiColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, fontSize = 12.sp, color = c.secondary, modifier = Modifier.width(72.dp))
        Text(value, fontSize = 12.sp, color = c.onBackground, modifier = Modifier.weight(1f))
    }
}

/** 重启二次确认：列出 live 会话（§2.3 要求用户看见会被打断的是什么）+ 当前 resume 开关状态。 */
@Composable
private fun RestartConfirmDialog(status: AdminStatus, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val c = LocalPiColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重启服务端？", fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "手机连接会断 1–3 秒，重启后自动重连。当前方式：" +
                        if (status.mode == "systemd") "systemd" else "reexec",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                if (status.liveSessions.isEmpty()) {
                    Text("当前没有正在运行的会话。", fontSize = 12.sp, color = c.secondary)
                } else {
                    Text("会打断这些会话：", fontSize = 12.sp, color = c.warn)
                    status.liveSessions.take(6).forEach { s ->
                        Text(
                            "· " + (s.title ?: s.id.take(8)) + if (s.streaming) "（正在生成）" else "",
                            fontSize = 12.sp,
                        )
                    }
                    if (status.liveSessions.size > 6) {
                        Text("… 还有 ${status.liveSessions.size - 6} 个", fontSize = 12.sp, color = c.secondary)
                    }
                }
                Text(
                    if (status.resumeAfterRestart) "重载后会按开关尝试恢复（idle 重建，不重发消息）。"
                    else "当前不恢复中断会话（只在运维页提示）。",
                    fontSize = 11.sp,
                    color = c.secondary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("确认重启", color = c.danger, fontSize = 13.sp) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", fontSize = 13.sp) } },
    )
}

/* ------------------------- 6 关于与教程 ------------------------- */

@Composable
private fun AboutSettingsPage(vm: AppViewModel, st: UiState) {
    val c = LocalPiColors.current
    var notesOpen by rememberSaveable { mutableStateOf(false) }
    val hint = updateHomeHint(st.appInfo.result, st.appInfo.versionName, st.appInfo.error, st.appInfo.checking)
    SettingsPage(title = "关于与教程", onBack = { vm.closeSettingsSection() }) {
        // 本版更新内容（vX）：离线来自 assets/CHANGELOG.md（gradle copyChangelog 生成）。
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { notesOpen = !notesOpen }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("本版更新内容（v${st.appInfo.versionName}）", fontSize = 14.sp, color = c.onBackground, modifier = Modifier.weight(1f))
            Icon(
                if (notesOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (notesOpen) "收起" else "展开",
                tint = c.secondary,
            )
        }
        if (notesOpen) {
            val notes = st.versionNotes
            if (notes == null) {
                Text("没找到本版更新内容（assets/CHANGELOG.md 未生成）", fontSize = 12.sp, color = c.secondary)
            } else {
                notes.title?.let { Text(it, fontSize = 12.sp, color = c.onBackground, lineHeight = 17.sp) }
                notes.items.forEach { item ->
                    Text("· $item", fontSize = 12.sp, color = c.secondary, lineHeight = 17.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (!hint.isNullOrBlank()) {
            Text(
                hint,
                fontSize = 12.sp,
                color = when {
                    hint.startsWith("发现新版本") -> c.primary
                    hint == "检查失败" || hint == "无法确认最新版本" -> c.warn
                    else -> c.secondary
                },
            )
            Spacer(Modifier.height(6.dp))
        }
        // 服务端对客户端版本的 release notes（`android.notes`，§2.1）：**只有真的比本机新**才显示
        // （服务端给的是 GitHub latest 的 body，本机已装更新版时会比本机旧 —— 那种不能叫「新版本」）。
        st.appInfo.result?.android?.notes
            ?.takeIf { compareVersions(it.version, st.appInfo.versionName) > 0 }
            ?.let { notes ->
            Text("新版本 v${notes.version} 的更新内容", fontSize = 12.sp, color = c.onBackground)
            notes.items.take(6).forEach { item ->
                Text("· $item", fontSize = 12.sp, color = c.secondary, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(8.dp))
        }
        HorizontalDivider(color = c.outline)
        Spacer(Modifier.height(8.dp))
        AboutEntryRow(versionName = st.appInfo.versionName, onOpen = { vm.openAbout() })
        TutorialEntryRow(onOpen = { vm.openTutorial() })
    }
}

/** 设置/首连页尾部的「关于 ›」入口：一行可点，右侧带当前客户端版本。 */
@Composable
internal fun AboutEntryRow(versionName: String, onOpen: () -> Unit) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("关于", fontSize = 14.sp, color = c.onBackground, modifier = Modifier.weight(1f))
        Text("v$versionName", fontSize = 13.sp, color = c.secondary)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = c.secondary)
    }
}

/** 「使用教程 ›」入口：复用关于行的一行样式，不新造控件。 */
@Composable
internal fun TutorialEntryRow(onOpen: () -> Unit) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("使用教程", fontSize = 14.sp, color = c.onBackground, modifier = Modifier.weight(1f))
        Text("配对 / 换网络", fontSize = 12.sp, color = c.secondary)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = c.secondary)
    }
}

/* --------------------------- 地址表的一行 --------------------------- */

/**
 * 多地址列表的一行（F1）：完整 URL + 延迟徽标 + 选中点 + 删除。
 * 点整行 = 手动选用（写 baseUrl 并重建连接；同时关掉「自动选最快」= 用户接管）；只剩一个地址时删除禁用。
 */
@Composable
private fun HostAddressRow(
    address: String,
    active: Boolean,
    latency: String?,
    canDelete: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) c.surfaceVariant else Color.Transparent)
            .clickable(onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (active) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = if (active) "当前生效地址" else "未选中",
            tint = if (active) c.primary else c.secondary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            address,
            fontSize = 13.sp,
            color = c.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (latency != null) {
            Spacer(Modifier.width(6.dp))
            Text(latency, fontSize = 11.sp, color = if (latency == "超时") c.danger else c.success)
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Outlined.Edit, contentDescription = "编辑地址", tint = c.secondary, modifier = Modifier.size(16.dp))
        }
        IconButton(onClick = onDelete, enabled = canDelete, modifier = Modifier.size(30.dp)) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = "删除地址",
                tint = if (canDelete) c.secondary else c.outline,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/* ------------------------------ 设备配对 ------------------------------ */

/**
 * 「设备与配对」卡片（PLAN auth-simple §1.5）：输入电脑上显示的 6 位码 → 一次 claim → 已配对。
 * 首连页与设置页共用（首连页也必须能配对）。
 */
@Composable
internal fun DevicePairingCard(
    state: PairingState,
    deviceId: String,
    deviceName: String,
    pairedAt: Long,
    onClaim: (String) -> Unit,
    onUnpair: () -> Unit,
) {
    val c = LocalPiColors.current
    var code by rememberSaveable { mutableStateOf("") }
    // 已配对时输入框默认不出现（F4）：必须先点「重新配对」才展开。
    var repair by rememberSaveable { mutableStateOf(false) }
    var confirmUnpair by rememberSaveable { mutableStateOf(false) }
    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            title = { Text("解除本机配对？", fontSize = 16.sp) },
            text = {
                Text(
                    "本机会忘掉设备令牌，下次要重新输 6 位码。电脑端的设备记录仍在（彻底作废用 pi-hub devices --revoke）。",
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnpair = false
                    repair = false
                    onUnpair()
                }) { Text("解除配对", color = c.danger, fontSize = 13.sp) }
            },
            dismissButton = { TextButton(onClick = { confirmUnpair = false }) { Text("取消", fontSize = 13.sp) } },
        )
    }
    Surface(
        color = c.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, c.outline, RoundedCornerShape(14.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Memory, contentDescription = null, tint = c.primary, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(7.dp))
                Text("设备配对", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
                Spacer(Modifier.weight(1f))
                Text(
                    when (state) {
                        is PairingState.Paired -> "已配对"
                        is PairingState.Pairing -> "配对中…"
                        is PairingState.Error -> "配对失败"
                        PairingState.Idle -> "未配对"
                    },
                    fontSize = 11.sp,
                    color = if (state is PairingState.Paired) c.success else c.secondary,
                )
            }

            when (state) {
                is PairingState.Paired -> {
                    // F4：已配对时只留一行摘要 + 两个链接，不摆输入框/配对按钮。
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "已配对 · ${deviceName.ifBlank { "本机" }} · ${deviceId.take(8)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (pairedAt > 0) {
                            val whenText = java.time.Instant.ofEpochMilli(pairedAt)
                                .atZone(java.time.ZoneId.systemDefault())
                                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                            Text(whenText, fontSize = 11.sp, color = c.secondary)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { repair = !repair }) {
                            Text(if (repair) "取消重新配对" else "重新配对", fontSize = 13.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { confirmUnpair = true }) {
                            Text("解除本机配对", color = c.danger, fontSize = 13.sp)
                        }
                    }
                }

                else -> PairCodeForm(state = state, code = code, onCode = { code = it }, onClaim = onClaim)
            }

            // 展开后的重新配对（F4）：输入框/按钮只在这里出现，已配对摘要区永远没有。
            if (state is PairingState.Paired && repair) {
                PairCodeForm(
                    state = state,
                    code = code,
                    onCode = { code = it },
                    onClaim = { c2 ->
                        repair = false
                        onClaim(c2)
                    },
                )
            }
        }
    }
}

/** 6 位配对码表单（未配对卡片与「重新配对」共用）：输入框 + 配对按钮 + 错误文言。 */
@Composable
private fun PairCodeForm(state: PairingState, code: String, onCode: (String) -> Unit, onClaim: (String) -> Unit) {
    val c = LocalPiColors.current
    val busy = state is PairingState.Pairing
    Text(
        "在电脑上打开 pi-hub，屏幕/终端会显示一个 6 位配对码（5 分钟内有效、只能用一次），输在下面。",
        fontSize = 12.sp,
        color = c.onBackground,
        lineHeight = 17.sp,
    )
    OutlinedTextField(
        value = code,
        onValueChange = { input -> onCode(input.filter { it.isDigit() }.take(6)) },
        singleLine = true,
        enabled = !busy,
        placeholder = { PiPlaceholder(UiCopy.pairCode, fontSize = 15.sp) },
        textStyle = androidx.compose.ui.text.TextStyle(
            color = c.onBackground,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 6.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        ),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = { onClaim(code) },
        enabled = !busy && code.length == 6,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = c.primary),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
        } else {
            Text("配对", fontSize = 14.sp)
        }
    }
    if (state is PairingState.Error) {
        Text(state.message, fontSize = 12.sp, color = c.danger, lineHeight = 17.sp)
    }
}

/* ------------------------------ 本地缓存 ------------------------------ */

/**
 * 会话本地缓存（「数据与缓存」页）：开关 + 自动清理档位 + 立即清理 + 用量。
 *
 * 缓存让「打开用过的会话」先出内容再联网；正文属于隐私面，所以关掉时**同时清空**已缓存内容
 * （见 AppViewModel.setCacheEnabled），清理档位按「最后使用时刻」判（`cacheExpired`）。
 */
@Composable
private fun SessionCacheSection(
    enabled: Boolean,
    retentionDays: Int,
    stats: CacheStats,
    onSetEnabled: (Boolean) -> Unit,
    onSetRetention: (Int) -> Unit,
    onClear: () -> Unit,
) {
    val c = LocalPiColors.current
    HorizontalDivider(color = c.outline)
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("本地缓存会话", fontSize = 14.sp, color = c.onBackground)
            Text(
                "打开用过的会话先显示缓存内容，再后台拉最新；关掉会清空已缓存内容",
                fontSize = 12.sp,
                color = c.secondary,
                lineHeight = 17.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = enabled,
            onCheckedChange = onSetEnabled,
            colors = SwitchDefaults.colors(checkedTrackColor = c.primary),
        )
    }
    Spacer(Modifier.height(10.dp))
    Text("自动清理", fontSize = 12.sp, color = c.secondary)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 0 = 不自动清理；其余是「超过 N 天没打开就清」
        listOf(0 to "不自动清理", 7 to "7 天未用", 30 to "30 天未用").forEach { (days, label) ->
            FilterChip(
                selected = retentionDays == days,
                onClick = { onSetRetention(days) },
                enabled = enabled,
                label = { Text(label, fontSize = 13.sp) },
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                !enabled -> "缓存已关闭"
                stats.isEmpty -> "还没有缓存"
                stats.oldestAgeDays > 0 -> "已缓存 ${stats.sessions} 个会话 · ${formatBytes(stats.bytes)} · 最旧 ${stats.oldestAgeDays} 天"
                else -> "已缓存 ${stats.sessions} 个会话 · ${formatBytes(stats.bytes)}"
            },
            fontSize = 12.sp,
            color = c.secondary,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { onClear() }, enabled = !stats.isEmpty) {
            Text("立即清理", fontSize = 13.sp, color = if (stats.isEmpty) c.secondary else c.primary)
        }
    }
}
