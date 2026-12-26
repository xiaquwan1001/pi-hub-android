package dev.pi.hub

import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** 重组计数（仅在 `setprop debug.pihub.recomp 1` 时打印，验证「delta 只重组当前气泡」）。 */
object Recomp {
    private val main = java.util.concurrent.atomic.AtomicInteger()
    private val list = java.util.concurrent.atomic.AtomicInteger()
    private val item = java.util.concurrent.atomic.AtomicInteger()
    private val enabled: Boolean by lazy {
        runCatching {
            val cls = Class.forName("android.os.SystemProperties")
            val get = cls.getMethod("getLong", String::class.java, java.lang.Long.TYPE)
            (get.invoke(null, "debug.pihub.recomp", 0L) as java.lang.Long).toLong() == 1L
        }.getOrDefault(false)
    }
    fun onMain() { if (enabled) main.incrementAndGet() }
    fun onList() { if (enabled) list.incrementAndGet() }
    fun onItem() { if (enabled) item.incrementAndGet() }
    /** 关闭时返回 null，调用方据此决定是否打日志。 */
    fun summary(): String? =
        if (enabled) "main=${main.get()} list=${list.get()} item=${item.get()}" else null
    fun reset() { main.set(0); list.set(0); item.set(0) }
}

/**
 * 主机 home（`~` 缩写用）；未知为 null —— 所有路径展示函数都要能接受 null 并原样返回。
 * `internal`：FileBrowser.kt 的面板也要显示缩短路径（同一个 home 来源，不许各拿一份）。
 */
internal val LocalPiHome = staticCompositionLocalOf<String?> { null }

/* ---------------------- UI 文案与占位符口径（成文见 docs/UI-CONVENTIONS.md） ---------------------- */

/** 占位符统一透明度；别处不许再写 `copy(alpha = 0.6f/0.7f)` 字面量（UI-CONVENTIONS §1）。 */
private const val PH_ALPHA = 0.6f

/** 占位符统一字号；主输入框的 overlay 用 16sp 保持既有视觉（UI-CONVENTIONS §1）。 */
private val PH_FONT_SIZE = 14.sp

/** 卡片/行底色的淡色叠层（非占位符）；原有 0.6f/0.7f 两个值合并到此常量。 */
private const val SURFACE_TINT_ALPHA = 0.6f

/** 过程组子行右侧的度量（思考字数 / 工具耗时）：同一次要色再淡一档，比左侧标签低一级视觉权重。 */
private const val CHILD_METRIC_ALPHA = 0.72f

/** 示例路径口径，与 Web `index.html` 的占位符一致（UI-CONVENTIONS §4）。 */
private const val EXAMPLE_PATH = "/home/me/project"

/** B-28（U4=A）：用户气泡超过这个字数才算「长文本」（可折叠；与 web message-bind.js 同值 120）。 */
private const val USER_BUBBLE_COLLAPSE_CHARS = 120

/**
 * 所有输入框占位符文案的唯一出处（UI-CONVENTIONS §1/§3）：placeholder lambda 只许引用这里的字符串，
 * 不许在 lambda 里直接写字面量文案。
 */
internal object UiCopy {
    const val serverUrl = "http://127.0.0.1:6768"
    const val token = "~/.config/pi-hub/token"
    const val cwd = EXAMPLE_PATH
    // i18n-r1：六个文案占位符已迁入 [Strings] 键表（zh-CN 与旧值逐字一致），旧常量名保留作别名。
    val pairCode: String get() = Strings.t("settings.pairCodePlaceholder")
    val searchSessions: String get() = Strings.t("composer.searchPlaceholder")
    // search-clear-r1（PLAN §1）：搜索框 trailing × 的无障碍/长按文案（与 web `aria-label`/`title` 逐字一致）。
    val clearSearch: String get() = Strings.t("composer.clearSearch")
    val composeMessage: String get() = Strings.t("composer.composePlaceholder")
    val uiInput: String get() = Strings.t("composer.uiInputPlaceholder")
    val uiEditor: String get() = Strings.t("composer.uiEditorPlaceholder")
}

/**
 * 组合期生效 locale（`zh-CN` | `en`）：[AppRoot] 按 `st.localeMode` + 系统语言 provides。
 * 读它的 [t] 会建立重组依赖 —— 切语言后组合期文案自动重绘（i18n-r1 §6.6）。
 */
internal val LocalStrings = compositionLocalOf { LOCALE_MODE_ZH_CN }

/** 组合期取文案的唯一入口：读 [LocalStrings] 保证语言切换后重组；缺键回退链见 [Strings.tAt]。 */
@Composable
internal fun t(key: String, vararg args: Pair<String, Any?>): String {
    val locale = LocalStrings.current
    return Strings.tAt(locale, key, *args)
}

/** 输入框占位符统一渲染：`secondary` × [PH_ALPHA]，字号默认 [PH_FONT_SIZE]。 */
@Composable
internal fun PiPlaceholder(text: String, fontSize: TextUnit = PH_FONT_SIZE) {
    Text(text, fontSize = fontSize, color = LocalPiColors.current.secondary.copy(alpha = PH_ALPHA))
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val st by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // 主题模式（§2.7 P0-2）：跟随系统 / 固定浅色 / 固定深色 —— 用户能在 App 里选，不再只能跟系统。
    // 地址测速的自动触发点已从「App 回前台」（原 P0-4 A6）挪到 `openSettings()`：回前台探活是
    // 「用户没点任何东西，地址却被换掉」的主因。
    val dark = when (st.themeMode) {
        THEME_MODE_LIGHT -> false
        THEME_MODE_DARK -> true
        else -> isSystemInDarkTheme()
    }
    // 语言（i18n-r1）：`st.localeMode` + 系统语言 → 生效 locale；provide 给组合期 `t()`，
    // 切档位（或 follow 下系统语言变）时读 LocalStrings 的 composable 全部重组。
    val systemLanguage = LocalConfiguration.current.locales[0]?.toLanguageTag().orEmpty()
    val locale = Strings.resolveLocale(st.localeMode, systemLanguage)
    // 同步更新全局 locale（幂等）：组合期直接读 Strings.locale 的旧文案（UiCopy/格式化/子代理常量）
    // 在同一次重组里就切到新语言，不等 post-composition 的 LaunchedEffect（复核 P2-1）。
    Strings.setLocale(locale)
    PiTheme(dark = dark) {
        // 字号四档：只缩放 sp 文字（fontScale），dp 布局不变
        PiFontScaleProvider(st.fontScale) {
        CompositionLocalProvider(LocalStrings provides locale) {
            when {
                // 「使用教程」二级屏：不含 token/地址，可不设 FLAG_SECURE（与「关于」同口径）
                st.showTutorial -> TutorialScreen(
                    serverAddress = st.baseUrl,
                    paired = st.pairingState is PairingState.Paired,
                    onBack = { vm.closeTutorial() },
                )
                // 「关于」是独立一级屏：不进设置页，所以没有 FLAG_SECURE（可真机截图）
                st.showAbout -> AboutScreen(
                    appInfo = st.appInfo,
                    serverOk = st.serverOk,
                    onBack = { vm.closeAbout() },
                    onCheckUpdate = { vm.checkUpdate() },
                    onSetAutoUpdate = { vm.setAutoUpdate(it) },
                    onSetUpdateInterval = { vm.setUpdateInterval(it) },
                    onOpenUrl = { openUrl(context, it) },
                )
                // 首连页只管第一次连（1 个地址 + 配对 + 令牌）；工作目录归每台主机（设置 → 连接与配对 → 主机详情）
                !st.configured -> ConnectScreen(
                    initialUrl = st.baseUrl,
                    initialToken = st.token,
                    checking = st.checking,
                    error = st.error,
                    fontScale = st.fontScale,
                    onSetFontScale = { vm.setFontScale(it) },
                    onSetFontScaleFollow = { vm.setFontScaleFollow(it) },
                    onConnect = { u, t -> vm.saveConfig(u, t) },
                    pairingState = st.pairingState,
                    deviceId = st.deviceId,
                    deviceName = st.deviceName,
                    pairedAt = st.pairedAt,
                    onClaimPairing = { url, code -> vm.claimPairing(url, code) },
                    onUnpair = { vm.unpairLocal() },
                    defaultPort = st.defaultPort,
                    versionName = st.appInfo.versionName,
                    onOpenAbout = { vm.openAbout() },
                    onOpenTutorial = { vm.openTutorial() },
                )
                // 设置：首页五类 + 五个二级页（Settings.kt，r13 把地址/配对并成「连接与配对」）；
                // 本屏含 token ⇒ SettingsScreen 自己设 FLAG_SECURE
                // 智能推荐的默认地址（UiState.addressPrefill）在这里显式交给设置页 → 填进「添加地址」输入框：
                // 只填输入框，不落盘、不切换（PLAN §1.5「从不静默切换」）。
                st.showSettings -> SettingsScreen(vm, st, addressPrefill = st.addressPrefill)
                else -> Box(Modifier.fillMaxSize()) {
                    MainScreen(vm, st)
                    // 扩展 UI 对话框：M3 AlertDialog，队列里一次只显示最上面一条 + 排队计数
                    st.uiRequests.firstOrNull()?.let { req -> UiRequestOverlay(req, vm, queued = st.uiRequests.size - 1) }
                    // sudo bridge 请求：独立状态（不复用 UiRequestOverlay），confirm + 掩码密码
                    st.bridgeRequests.firstOrNull()?.let { req -> BridgeRequestDialog(req, vm, queued = st.bridgeRequests.size - 1) }
                }
            }
            // 版本变化的一次性提示（§2.7 P1-6）：`lastSeenVersion` 已落盘 ⇒ 同版本只弹一次
            st.versionNotice?.let { notice -> VersionNoticeDialog(notice) { vm.dismissVersionNotice() } }
            // R2：远程更新服务端成功弹窗（版本 + 服务端 changelog；失败/超时不设本状态）
            st.serverUpdateNotice?.let { notice -> ServerUpdateNoticeDialog(notice) { vm.dismissServerUpdateNotice() } }
            // B-23（R-6）：首次运行引导（`reach.firstRun = true` 且未关闭才弹；关闭落 prefs 不再弹）
            val firstRun = firstRunGuide(st.firstRunReach, st.firstRunDismissed)
            if (firstRun.show) {
                FirstRunGuideDialog(
                    tutorial = firstRun.tutorial,
                    onDismiss = { vm.dismissFirstRunGuide() },
                    onOpenTutorial = {
                        vm.dismissFirstRunGuide()
                        vm.openTutorial()
                    },
                )
            }
        }
        }
    }
}

/** B-23 首运引导弹窗：文案由 FirstRun.kt#firstRunGuide 判定，这里只画三条步骤 + 教程/知道了。 */
@Composable
private fun FirstRunGuideDialog(tutorial: Boolean, onDismiss: () -> Unit, onOpenTutorial: () -> Unit) {
    val c = LocalPiColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("firstRun.title")) },
        text = {
            ScrollableDialogBody {
                Text(t("firstRun.line1"), fontSize = 13.sp, lineHeight = 19.sp, color = c.onBackground)
                Text(t("firstRun.line2"), fontSize = 13.sp, lineHeight = 19.sp, color = c.onBackground)
                Text(t("firstRun.line3"), fontSize = 13.sp, lineHeight = 19.sp, color = c.onBackground)
            }
        },
        confirmButton = {
            Text(
                t("firstRun.gotIt"),
                fontSize = 14.sp,
                color = c.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onDismiss() }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        },
        dismissButton = if (tutorial) {
            {
                Text(
                    t("firstRun.tutorial"),
                    fontSize = 14.sp,
                    color = c.secondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenTutorial() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        } else {
            null
        },
    )
}

/** 「已更新到 vX，改了什么」（§2.7 P1-6）：前几条来自本机 CHANGELOG，一行一条，不弹网页。 */
@Composable
private fun VersionNoticeDialog(notice: VersionNotice, onDismiss: () -> Unit) {
    val c = LocalPiColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("ui.updatedTo", "version" to notice.version), fontSize = 16.sp) },
        text = {
            // dispatch-r14 A-PROCESS C6：内容超出弹窗高度时可滚动翻阅（用户 2026-12-17 截图报截断不可滚）。
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (notice.items.isEmpty()) {
                    Text(t("ui.updateNoEntries"), fontSize = 13.sp)
                } else {
                    Text(t("ui.updateWhatChanged"), fontSize = 12.sp, color = c.secondary)
                    notice.items.forEach { item ->
                        Text("· $item", fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("settings.recommend.gotIt"), fontSize = 13.sp) } },
    )
}

/** R2：远程更新服务端成功弹窗（版本 + /v1/update 的服务端 changelog；正文限高可滚）。 */
@Composable
private fun ServerUpdateNoticeDialog(notice: ServerUpdateNotice, onDismiss: () -> Unit) {
    val c = LocalPiColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                notice.version?.takeIf { it.isNotBlank() }?.let { t("ui.serverUpdatedTo", "version" to it) }
                    ?: t("ui.serverUpdateDone"),
                fontSize = 16.sp,
            )
        },
        text = {
            ScrollableDialogBody(maxHeight = 420.dp, spacing = 4.dp) {
                if (notice.items.isEmpty()) {
                    Text(t("ui.serverChangelogEmpty"), fontSize = 13.sp)
                } else {
                    Text(t("ui.updateWhatChanged"), fontSize = 12.sp, color = c.secondary)
                    notice.items.forEach { item ->
                        Text("· $item", fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("settings.recommend.gotIt"), fontSize = 13.sp) } },
    )
}

/* ------------------------------- Connect ------------------------------- */

/** 当前 composition 所在 Activity（Compose 不直接给，得沿 ContextWrapper 往上找）。 */
internal fun android.content.Context.findActivity(): android.app.Activity? {
    var ctx: android.content.Context = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is android.app.Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
fun ConnectScreen(
    initialUrl: String,
    initialToken: String,
    checking: Boolean,
    error: String?,
    fontScale: String,
    onSetFontScale: (String) -> Unit,
    onSetFontScaleFollow: (Boolean) -> Unit,
    onConnect: (String, String) -> Unit,
    pairingState: PairingState,
    deviceId: String,
    deviceName: String,
    pairedAt: Long,
    onClaimPairing: (String, String) -> Unit,
    onUnpair: () -> Unit,
    defaultPort: String,
    versionName: String,
    onOpenAbout: () -> Unit,
    onOpenTutorial: () -> Unit,
) {
    val c = LocalPiColors.current
    // 这一屏含 token / 服务器地址：截图、录屏、最近任务缩略图都不该带出去（A2-P0-4）。
    // 只在这一屏加 FLAG_SECURE，退出时 remove：不能把整个会话页都变成安全窗口。
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
    }
    // 首连页是「App 的入口」：不拦返回键，保持系统默认（设置页那套在 SettingsScreen 里）。
    var url by rememberSaveable { mutableStateOf(initialUrl.ifBlank { "http://127.0.0.1:6768" }) }
    var token by rememberSaveable { mutableStateOf(initialToken) }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .systemBarInsets()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(80.dp))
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
        Text(t("ui.connectingAgent"), fontSize = 14.sp, color = c.secondary)
        Spacer(Modifier.height(32.dp))

        Field(t("ui.serverAddress"), url, { url = it }, placeholder = UiCopy.serverUrl)
        Spacer(Modifier.height(6.dp))
        // 端口不再单独占一个输入框（用户反馈：地址里写 `:端口` 就够了，单独一栏大半是空的），
        // 这里只说清「地址里不写端口时用哪个」。改端口 = 在地址里直接写 `:端口`。
        Text(
            t("ui.onboardingPortHint", "port" to defaultPort),
            fontSize = 12.sp,
            color = c.secondary,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(12.dp))
        // 首选路径：6 位码配对（PLAN auth-simple §1.5）；主令牌退到下面的「高级 / 回退」。
        DevicePairingCard(
            state = pairingState,
            deviceId = deviceId,
            deviceName = deviceName,
            pairedAt = pairedAt,
            onClaim = { code -> onClaimPairing(url, code) },
            onUnpair = onUnpair,
        )
        Spacer(Modifier.height(12.dp))
        Field(t("ui.onboardingTokenLabel"), token, { token = it }, placeholder = UiCopy.token, secret = true)
        Spacer(Modifier.height(6.dp))
        Text(
            t("ui.onboardingTokenHint"),
            fontSize = 12.sp,
            color = c.secondary,
            lineHeight = 17.sp,
            modifier = Modifier.padding(start = 2.dp),
        )
        Spacer(Modifier.height(12.dp))
        // 工作目录按主机配：首连页不再有全局目录输入框（PLAN decouple-r3 G9）。
        Text(
            t("ui.onboardingWorkdirHint"),
            fontSize = 12.sp,
            color = c.secondary,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(16.dp))
        FontScaleSection(
            fontScale = fontScale,
            onSetFontScale = onSetFontScale,
            onSetFontScaleFollow = onSetFontScaleFollow,
        )
        Spacer(Modifier.height(20.dp))

        Button(
            onClick = { onConnect(url, token) },
            // 已配对设备不靠主令牌也能连：token 空但设备令牌在就行（PLAN §4）。
            enabled = !checking && url.trim().isNotBlank() &&
                (token.trim().isNotBlank() || pairingState == PairingState.Paired),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.primary),
        ) {
            if (checking) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            } else {
                Text(t("ui.connect"), fontSize = 16.sp)
            }
        }
        // 去重：配对失败的文案已经显示在配对卡片里，这里不再重来一遍（同一条红字不能出现两次）
        val pairingErrorText = (pairingState as? PairingState.Error)?.message
        if (error != null && error != pairingErrorText) {
            Spacer(Modifier.height(12.dp))
            Text(error, color = c.danger, fontSize = 13.sp)
        }
        Spacer(Modifier.height(24.dp))
        // 首连专属的入门文案（P1-2）：设置页不再常年挂一段「怎么装服务端」。
        Text(
            t("ui.startHint"),
            fontSize = 12.sp,
            color = c.secondary,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = c.outline)
        Spacer(Modifier.height(8.dp))
        // 「关于」已经从本屏拆到独立二级页（本屏带 FLAG_SECURE，关于页要能截图）：只留一行入口。
        AboutEntryRow(versionName = versionName, onOpen = onOpenAbout)
        // 教程入口：「配对 / 换网络」是这一屏最需要的帮助，紧接在「关于」下面
        TutorialEntryRow(onOpen = onOpenTutorial)
        Spacer(Modifier.height(32.dp))
    }
}

/* -------------------------------- 关于 -------------------------------- */

private const val PI_HUB_URL = "https://github.com/xiaquwan1001/pi-hub"
private const val PI_HUB_ANDROID_URL = "https://github.com/xiaquwan1001/pi-hub-android"

/**
 * 「关于」独立二级页（PLAN mobile-r4 C6）：从设置页/首次连接页尾部的「关于 ›」进来。
 * 本页**不设** FLAG_SECURE：不含 token/服务器地址，真机截图与 README 样图都从这里取。
 * 内容：项目地址 / 双端版本 / 自动检查更新开关 / 频率 / 最近检查 / 立即检查 / 结果行。
 */
@Composable
fun AboutScreen(
    appInfo: AppInfo,
    serverOk: Boolean,
    onBack: () -> Unit,
    onCheckUpdate: () -> Unit,
    onSetAutoUpdate: (Boolean) -> Unit,
    onSetUpdateInterval: (UpdateInterval) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val c = LocalPiColors.current
    // 二级页：返回键回设置页（不是聊天页，也不把 App 退到后台）。
    BackHandler(enabled = true) { onBack() }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .systemBarInsets()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = t("common.back"), tint = c.onBackground)
            }
            Text(t("settings.about"), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = c.onBackground)
        }
        Spacer(Modifier.height(12.dp))
        AboutContent(
            appInfo = appInfo,
            serverOk = serverOk,
            onSetAutoUpdate = onSetAutoUpdate,
            onSetUpdateInterval = onSetUpdateInterval,
            onCheckUpdate = onCheckUpdate,
            onOpenUrl = onOpenUrl,
        )
        Spacer(Modifier.height(32.dp))
    }
}

/** 打开外部链接：没有浏览器/无 handler 时只 Toast，不崩（项目地址与下载链接共用）。 */
private fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
    }.onFailure {
        Toast.makeText(context, Strings.t("ui.noUrlHandler"), Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun AboutContent(
    appInfo: AppInfo,
    serverOk: Boolean,
    onSetAutoUpdate: (Boolean) -> Unit,
    onSetUpdateInterval: (UpdateInterval) -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val c = LocalPiColors.current

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 链接单独占行：窄屏/特大字号下也只会换行，不会被右侧值挤成省略号
        Text(t("ui.projectHome"), fontSize = 13.sp, color = c.secondary)
        listOf(t("ui.projectServer") to PI_HUB_URL, t("ui.projectAndroid") to PI_HUB_ANDROID_URL).forEach { (label, url) ->
            Column(Modifier.fillMaxWidth()) {
                Text(label, fontSize = 12.sp, color = c.secondary)
                Text(
                    url,
                    fontSize = 12.sp,
                    color = c.primary,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth().clickable { onOpenUrl(url) },
                )
            }
        }

        AboutRow(t("ui.clientVersion"), "v${appInfo.versionName} (code ${appInfo.versionCode})")
        AboutRow(
            t("ui.serverVersion"),
            when {
                !serverOk -> t("ui.notConnected")
                appInfo.serverVersion != null -> "v${appInfo.serverVersion}"
                else -> t("settings.plugins.unknownOldServer")
            },
        )

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(t("ui.autoCheckUpdate"), fontSize = 13.sp, color = c.onBackground, modifier = Modifier.weight(1f))
            Switch(
                checked = appInfo.autoCheck,
                onCheckedChange = onSetAutoUpdate,
                colors = SwitchDefaults.colors(checkedTrackColor = c.primary),
            )
        }

        Text(t("ui.checkInterval"), fontSize = 13.sp, color = c.secondary)
        // 四个 chip 单行横滑（与底栏 chip 一致）：窄屏/特大字号不换行也不被裁掉
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UpdateInterval.entries.forEach { option ->
                FilterChip(
                    selected = appInfo.interval == option,
                    onClick = { onSetUpdateInterval(option) },
                    enabled = appInfo.autoCheck,
                    label = { Text(option.label, fontSize = 13.sp) },
                )
            }
        }

        AboutRow(t("ui.lastCheck"), formatCheckTime(appInfo.lastCheckMs))

        Button(
            onClick = onCheckUpdate,
            enabled = !appInfo.checking,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.primary),
        ) {
            if (appInfo.checking) {
                CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(t("update.checking"), fontSize = 14.sp)
            } else {
                Text(t("ui.checkNow"), fontSize = 14.sp)
            }
        }

        UpdateResultLine(appInfo, onOpenUrl)
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    val c = LocalPiColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, fontSize = 13.sp, color = c.secondary, modifier = Modifier.width(84.dp))
        Text(value, fontSize = 13.sp, color = c.onBackground, modifier = Modifier.weight(1f))
    }
}

/** 结果行：有新版→可点开链接；已是最新→绿字；检查失败→红字写原因（不用弹窗）。 */
@Composable
private fun UpdateResultLine(appInfo: AppInfo, onOpenUrl: (String) -> Unit) {
    val c = LocalPiColors.current
    val info = appInfo.result
    val latest = info?.android?.latest
    val url = info?.android?.url ?: PI_HUB_ANDROID_URL
    when {
        appInfo.checking -> Text(t("ui.checkingNow"), fontSize = 12.sp, color = c.secondary)
        appInfo.error != null -> Text(t("ui.checkFailedDetail", "detail" to appInfo.error), fontSize = 12.sp, color = c.danger, lineHeight = 17.sp)
        info == null -> Text(t("ui.neverChecked"), fontSize = 12.sp, color = c.secondary)
        info.error != null -> Text(t("ui.unknownLatestDetail", "detail" to info.error), fontSize = 12.sp, color = c.warn, lineHeight = 17.sp)
        latest == null -> Text(t("ui.serverNoClientVersion"), fontSize = 12.sp, color = c.secondary)
        compareVersions(latest, appInfo.versionName) > 0 -> Text(
            t("update.newVersionDownload", "version" to latest),
            fontSize = 12.sp,
            color = c.primary,
            modifier = Modifier.clickable { onOpenUrl(url) },
        )
        else -> Text(t("update.latestWithVersion", "version" to appInfo.versionName), fontSize = 12.sp, color = c.success)
    }
}

/** 「最近检查」显示：从未检查 / MM-dd HH:mm（本地时区）。 */
private fun formatCheckTime(ms: Long): String =
    if (ms <= 0L) Strings.t("ui.neverCheckedShort")
    else Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"))

@Composable
internal fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    secret: Boolean = false,
) {
    val c = LocalPiColors.current
    // secret 字段默认密文显示，点眼睛临时看到明文（A2-P0-4：截图/肩萨带不走 token）
    var reveal by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Text(label, fontSize = 13.sp, color = c.secondary, modifier = Modifier.padding(bottom = 6.dp, start = 2.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { PiPlaceholder(placeholder) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            visualTransformation = if (secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = if (secret) {
                androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password)
            } else {
                androidx.compose.foundation.text.KeyboardOptions.Default
            },
            trailingIcon = if (secret) {
                {
                    IconButton(onClick = { reveal = !reveal }) {
                        Icon(
                            if (reveal) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (reveal) t("ui.hide") else t("ui.show"),
                            tint = c.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            } else null,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 14.sp),
        )
    }
}

/* --------------------------- 扩展 UI 对话框 --------------------------- */

private fun uiMethodLabel(method: String): String = when (method) {
    "confirm" -> Strings.t("ui.confirm")
    "select" -> Strings.t("ui.select")
    "input" -> Strings.t("ui.input")
    "editor" -> Strings.t("ui.editText")
    else -> method
}

/**
 * 扩展对话框（select/confirm/input/editor）：M3 AlertDialog 承载（系统返回键/焦点/IME 语义）；
 * 队列只显示队首 + 排队计数；有 timeout 时本地倒计时，到点只关卡片（不再发请求）。
 */
@Composable
private fun UiRequestOverlay(req: UiRequest, vm: AppViewModel, queued: Int = 0) {
    val c = LocalPiColors.current
    // editor 用服务端给的 prefill 起步（为空则空白）
    var text by remember(req.uiId) { mutableStateOf(req.prefill.orEmpty()) }
    var remainingMs by remember(req.uiId) { mutableStateOf(req.timeoutMs) }
    var chosen by remember(req.uiId) { mutableStateOf(-1) }

    LaunchedEffect(req.uiId, req.timeoutMs) {
        val total = req.timeoutMs ?: return@LaunchedEffect
        while (true) {
            val now = System.currentTimeMillis()
            val left = uiRequestRemainingMs(req.receivedAt, total, now) ?: return@LaunchedEffect
            remainingMs = left
            if (uiRequestExpired(req.receivedAt, total, now)) {
                vm.expireUiRequest(req.uiId)
                return@LaunchedEffect
            }
            delay(1000)
        }
    }

    AlertDialog(
        onDismissRequest = { vm.cancelUiRequest(req) },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Build,
                        contentDescription = null,
                        tint = c.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(t("ui.extensionRequestTitle", "method" to uiMethodLabel(req.method)), fontSize = 11.sp, color = c.secondary)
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
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (queued > 0) {
                    Text(t("uiRequest.queued", "count" to queued), fontSize = 11.sp, color = c.secondary)
                }
                req.message?.let {
                    Text(it, fontSize = 14.sp, lineHeight = 21.sp, color = c.onBackground)
                }

                when (req.method) {
                    "select" -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        req.options.forEachIndexed { index, option ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        chosen = index
                                        vm.submitUiValue(req, option)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = chosen == index, onClick = null)
                                Text(
                                    option,
                                    fontSize = 14.sp,
                                    color = c.onBackground,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }

                    "input" -> OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        placeholder = { PiPlaceholder(req.placeholder ?: UiCopy.uiInput) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 14.sp),
                    )

                    "editor" -> OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { PiPlaceholder(req.placeholder ?: UiCopy.uiEditor) },
                        shape = RoundedCornerShape(12.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 14.sp),
                    )
                }
            }
        },
        confirmButton = {
            when (req.method) {
                "confirm" -> Button(
                    onClick = { vm.confirmUiRequest(req, true) },
                    colors = ButtonDefaults.buttonColors(containerColor = c.primary),
                ) { Text(t("ui.allow")) }

                "input", "editor" -> Button(
                    onClick = { vm.submitUiValue(req, text) },
                    enabled = text.trim().isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = c.primary),
                ) { Text(t("ui.ok")) }

                else -> Unit
            }
        },
        dismissButton = {
            when (req.method) {
                "confirm" -> TextButton(onClick = { vm.confirmUiRequest(req, false) }) {
                    Text(t("ui.reject"), color = c.secondary)
                }

                else -> TextButton(onClick = { vm.cancelUiRequest(req) }) {
                    Text(t("common.cancel"), color = c.secondary)
                }
            }
        },
    )
}

/**
 * sudo bridge 请求（confirm / 掩码 password）：M3 AlertDialog；独立于 [UiRequestOverlay]。
 * - password 只用 `PasswordVisualTransformation()` + `KeyboardType.Password`（无明文切换/复制入口）；
 * - 密码文本只放 `remember {}`（不用 rememberSaveable），提交/取消/销毁都清空，不进 state/日志/剪贴板；
 * - 倒计时到点只本地移除并提示，不发送伪造答案（hub TTL 兜底）。
 */
@Composable
private fun BridgeRequestDialog(req: BridgeRequest, vm: AppViewModel, queued: Int = 0) {
    val c = LocalPiColors.current
    var password by remember(req.reqId) { mutableStateOf("") }
    var remainingMs by remember(req.reqId) { mutableStateOf<Long?>(req.timeoutMs) }
    DisposableEffect(req.reqId) {
        onDispose { password = "" }
    }

    LaunchedEffect(req.reqId, req.timeoutMs) {
        while (true) {
            val now = System.currentTimeMillis()
            val left = uiRequestRemainingMs(req.receivedAt, req.timeoutMs, now) ?: return@LaunchedEffect
            remainingMs = left
            if (uiRequestExpired(req.receivedAt, req.timeoutMs, now)) {
                vm.expireBridgeRequest(req.reqId)
                return@LaunchedEffect
            }
            delay(1000)
        }
    }

    AlertDialog(
        onDismissRequest = { vm.cancelBridgeRequest(req) },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Build,
                        contentDescription = null,
                        tint = c.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text("sudo", fontSize = 11.sp, color = c.secondary)
                    Spacer(Modifier.weight(1f))
                    remainingMs?.let { left ->
                        Text(
                            "${(left + 999) / 1000}s",
                            fontSize = 11.sp,
                            color = if (left <= 10_000) c.danger else c.secondary,
                        )
                    }
                }
                Text(
                    t(if (req.kind == "password") "bridge.passwordTitle" else "bridge.confirmTitle"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.onBackground,
                )
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (queued > 0) {
                    Text(t("bridge.queued", "count" to queued), fontSize = 11.sp, color = c.secondary)
                }
                Text(t("bridge.commandLabel"), fontSize = 11.sp, color = c.secondary)
                Surface(color = c.codeBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        req.command,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = c.onBackground,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                if (req.reason.isNotBlank()) {
                    Text(t("bridge.reasonLabel"), fontSize = 11.sp, color = c.secondary)
                    Text(req.reason, fontSize = 13.sp, lineHeight = 19.sp, color = c.onBackground)
                }
                if (req.kind == "password") {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
                        placeholder = { PiPlaceholder(t("bridge.passwordPlaceholder")) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 14.sp),
                    )
                }
            }
        },
        confirmButton = {
            if (req.kind == "password") {
                Button(
                    onClick = {
                        val value = password
                        password = ""
                        vm.submitBridgePassword(req, value)
                    },
                    enabled = password.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = c.primary),
                ) { Text(t("bridge.submit")) }
            } else {
                Button(
                    onClick = { vm.confirmBridgeRequest(req, true) },
                    colors = ButtonDefaults.buttonColors(containerColor = c.primary),
                ) { Text(t("bridge.allow")) }
            }
        },
        dismissButton = {
            if (req.kind == "password") {
                TextButton(onClick = { password = ""; vm.cancelBridgeRequest(req) }) {
                    Text(t("bridge.cancel"), color = c.secondary)
                }
            } else {
                TextButton(onClick = { vm.confirmBridgeRequest(req, false) }) {
                    Text(t("bridge.reject"), color = c.secondary)
                }
            }
        },
    )
}

/* -------------------------------- Main -------------------------------- */

@Composable
private fun MainScreen(vm: AppViewModel, st: UiState) {
    androidx.compose.runtime.SideEffect { Recomp.onMain() }
    val c = LocalPiColors.current
    val context = LocalContext.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    // ui-r17 T3：抽屉滚动锚点（关闭瞬间记首可见行的 key，打开后按 key 找回那一行）。
    // 放在 MainScreen 而不是 DrawerContent 里：抽屉内容组合是否销毁不影响这份记忆。
    var drawerAnchor by remember { mutableStateOf<DrawerAnchor?>(null) }
    val scope = rememberCoroutineScope()
    // 抽屉打开时按返回键 = 关抽屉（否则会直接退出 App，实测）
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    // F3 新鲜度：抽屉一打开就强制刷一次会话列表，不等 20 s 轮询 —— 主机侧新建的会话/新 cwd 立刻出现。
    // C1（PLAN session-order-r1 §1.2）：打开抽屉 = 用户接受新顺序 ⇒ 提交一次稳定排序；
    // 关闭只置位，不提交（打开期间攒的 pendingRank 等下一次打开/回前台才生效）。
    LaunchedEffect(drawerState.isOpen) {
        vm.setDrawerOpen(drawerState.isOpen)
        if (drawerState.isOpen) {
            vm.refreshSessions(force = true)
            vm.commitSessionOrder()
        }
    }
    // B-14（U8=A）：抽屉活跃计数 N/M 的数据源（`/v1/settings` 的 live.count / effective）；连上或切主机后拉一次。
    LaunchedEffect(st.configured, st.activeHostId) {
        if (st.configured && st.activeHostId.isNotBlank()) vm.loadActiveSettingsFor(st.activeHostId)
    }
    // r10 F7：输入草稿按会话隔离（会话 id / 新会话窗口按工作区）。内存权威在 ViewModel，
    // 这里只是当前键的编辑副本；rememberSaveable 让旋转/切后台不丢正在打的那段。
    val drafts by vm.drafts.collectAsStateWithLifecycle()
    // R6 D6：草稿键带激活主机维度（`s@<hostId>:<id>` / `n@<hostId>:<dir>`）—— 两台主机同路径/同名 id 不串。
    val draftKey = draftKeyOf(st.activeHostId, st.currentId, st.activeCwd, st.cwd)
    var input by rememberSaveable(draftKey) { mutableStateOf(drafts[draftKey].orEmpty()) }
    // 切会话：把该会话暂存的草稿读进来（没有就空）——这就是「各自独立的缓存副本」。
    LaunchedEffect(draftKey) { input = vm.draftOf(draftKey) }
    // 发送后焦点/光标回到输入框（终端式交互），并把列表拍回底部。
    val inputFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var snapToBottom by remember { mutableStateOf(0) }
    // 贴底闸门（mobile-r15 #2）：必须活在 `MessageList` **外面** —— messages 短暂为空/加载态切换会让
    // 列表卸载重挂，闸门摆在里面就会被重置成「跟随」（R2 的 K 条）。按会话重建，跨 Activity 重建由
    // rememberSaveable 兜住。
    val followGate = rememberSaveable(st.currentId, saver = FollowGateSaver) { FollowGate() }
    // 幂等：同一个会话重复进入不重置闸门状态（列表重挂不得把用户从历史里拽回底部）。
    followGate.onEnter(st.currentId)
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchVisible by remember { mutableStateOf(false) }
    var showAddWorkspace by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showPluginSheet by remember { mutableStateOf(false) }
    // #3：会话长按 / 工作区长按 / 工作区 ⋮ 共用一个动作浮层，目标只记在这里。
    var sheetTarget by remember { mutableStateOf<ActionSheetTarget?>(null) }
    // 会话长按菜单「重命名」需要一个文本输入框；记住目标，对话框与浮层分开渲染。
    var renameTarget by remember { mutableStateOf<SessionItem?>(null) }
    // 会话长按菜单「删除」的二次确认目标（F6）。
    var deleteTarget by remember { mutableStateOf<SessionItem?>(null) }
    // 工作区菜单「删除工作区」的二次确认目标（mobile-r14 #4）：删的是会话，不是磁盘目录。
    var workspaceDeleteTarget by remember { mutableStateOf<Workspace?>(null) }
    // workspace-groups-r1（X19）：分组切换 tab（内存态，不持久化）+ 「移动到分组」弹层目标 + 新建分组弹层开关。
    var activeGroupTab by rememberSaveable { mutableStateOf(ALL_GROUP_TAB) }
    var moveGroupTarget by remember { mutableStateOf<Workspace?>(null) }
    var showGroupCreate by remember { mutableStateOf(false) }
    // web-group-ux-r2：选中组「添加工作区…」多选弹层目标 + 「新建分组并移入」带入的已有工作区。
    var addWorkspacesGroupId by remember { mutableStateOf<String?>(null) }
    var groupCreatePresetPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    val turnKeys = remember(st.messages) { buildTurns(st.messages).map { it.first } }
    // 会话头部面包屑（PLAN r6-compat §3）：`祖先 › 父 › 当前`，最多 3 段，更早的祖先折叠成 `…`。
    // 当前会话行不在已载入列表里（刚建/刚 handoff 过来的那一瞬间）就不画。
    val breadcrumb: List<BreadcrumbSegment> = remember(st.currentId, st.currentTitle, st.sessions) {
        val id = st.currentId.orEmpty()
        val current = st.sessions.firstOrNull { it.id == id }
        if (id.isBlank() || current?.lineage == null) emptyList() else {
            val byId = st.sessions.associateBy { it.id }
            lineageChainOf(
                currentId = id,
                currentTitle = st.currentTitle.ifBlank { "Pi" },
                lineageOf = { key -> byId[key]?.lineage },
                titleOf = { key -> byId[key]?.title },
            )
        }
    }
    val localPathSources = remember(st.recentCwds, st.workspaces, st.serverWorkspaces, st.sessions, st.activeCwd, st.cwd) { pathSources(st) }
    // 附件多选：图片一次最多挑 4 张（必须与 Attachments.kt 的 MAX_IMAGE_ATTACHMENTS 一致，
    // ActivityResult 契约只收字面量上限），文档可一次挑多个；真正的配额判定在 VM 里
    // 逐条做（超出的跳过并给提示，不回退成单选）。
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)
    ) { uris -> vm.addAttachments(uris, true) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.addAttachments(uris, false)
    }
    // file-download-r1：API 26–28 的落盘出口（29+ 直存 MediaStore，不会走到这里）。
    // 用户在系统选择器里挑位置，Uri 回传给 VM 写入 cache 里的那份下载。
    val saveDownloadLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
            uri?.let { vm.writeDownloadedTo(it) }
        }

    // home 是路径 `~` 缩写的唯一来源：包住整个 MainScreen（含各 Dialog），否则弹窗里拿到 null
    CompositionLocalProvider(LocalPiHome provides st.home) {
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
                    open = drawerState.isOpen,
                    anchor = drawerAnchor,
                    onRecordAnchor = { drawerAnchor = it },
                    searchQuery = searchQuery,
                    searchVisible = searchVisible,
                    activeGroupTab = activeGroupTab,
                    onSelectGroupTab = { activeGroupTab = it },
                    onRenameGroup = { id, name -> vm.renameGroup(id, name) },
                    onReorderGroup = { id, delta -> vm.reorderGroup(id, delta) },
                    onDeleteGroup = { id -> vm.removeGroup(id) },
                    onCreateGroup = {
                        groupCreatePresetPaths = emptyList()
                        showGroupCreate = true
                    },
                    onAddWorkspaces = { groupId -> addWorkspacesGroupId = groupId },
                    onSearchChange = { searchQuery = it },
                    // B-18 / R-1：收起保词（不再清 searchQuery；清空只走清空键/输入置空）。
                    onToggleSearch = { searchVisible = !searchVisible },
                    onNewChat = { path ->
                        vm.newChat(path)
                        scope.launch { drawerState.close() }
                    },
                    onOpen = { s ->
                        vm.openSession(s)
                        scope.launch { drawerState.close() }
                    },
                    onOpenSessionById = { id ->
                        vm.openSessionById(id)
                        scope.launch { drawerState.close() }
                    },
                    onSessionMenu = { s, anchor -> sheetTarget = ActionSheetTarget.SessionTarget(s, anchor) },
                    onWorkspaceMenu = { ws, count, anchor ->
                        sheetTarget = ActionSheetTarget.WorkspaceTarget(ws, count, anchor)
                    },
                    onToggleSession = { s -> vm.toggleSessionSelection(s.id) },
                    onSelectAllSessions = { ids -> vm.selectAllSessions(ids) },
                    onCancelSelection = { vm.cancelSessionSelection() },
                    onShareSessions = { vm.shareSelectedSessions() },
                    onDeleteSessions = { vm.deleteSelectedSessions() },
                    onExpandWorkspace = { ws ->
                        vm.expandWorkspace(ws)
                        scope.launch { drawerState.close() }
                    },
                    onLoadOlderSessions = { path -> vm.loadOlderSessions(path) },
                    onToggleCollapsed = { path -> vm.toggleWorkspaceCollapsed(path) },
                    onTogglePinSession = { id -> vm.togglePinSession(id) },
                    onTogglePinWorkspace = { path -> vm.togglePinWorkspace(path) },
                    onAddWorkspace = { showAddWorkspace = true },
                    onSettings = {
                        vm.openSettings()
                        scope.launch { drawerState.close() }
                    },
                    onCycleWorkspaceSort = { vm.cycleWorkspaceSortMode() },
                    onRefreshDrawer = { vm.refreshDrawer() },
                    onMarkAllRead = { vm.markAllSessionsRead() },
                    // drawer-jank-r1 H4：已经为 null 时不再写父级 state（每次滚动起手避免整块 MainScreen 重组）。
                    onListScroll = { if (sheetTarget != null) sheetTarget = null },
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
                        // 父链面包屑（PLAN r6-compat §3）：`祖先 › 父 › 当前`，每段可点（切到那个会话）。
                        breadcrumb = breadcrumb,
                        onOpenSession = { id -> vm.openSessionById(id) },
                        // thinking-status-r1 T1：「思考中…/正在连接…」从底栏挪到标题下方（10sp，不新增栏高）。
                        // slow-upstream-r1：`streaming` 期间状态文字为空时兜底显示「思考中…」——
                        // 上游慢/事件还没到的那段不能再渲染成 idle（用户 2026-12-08 的第二个口径）。
                        statusText = topBarStatusText(st.statusText, st.streaming),
                        autoRead = st.autoRead,
                        onToggleAutoRead = { vm.toggleAutoRead() },
                        onSessionMenu = { anchor -> st.currentId?.takeIf { it.isNotBlank() }?.let { id -> sheetTarget = ActionSheetTarget.SessionContentTarget(id, anchor) } },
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
                    // 「ui_notify setStatus」的按键覆盖不再占一条常驻状态行（PLAN ui-r11 E3）：
                    // 空格子还给消息列表。错误/警告/通知横幅照旧保留。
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
                        focusRequester = inputFocus,
                        onValueChange = {
                            input = it
                            vm.setDraft(draftKey, it)
                        },
                        streaming = st.streaming,
                        sendMode = st.streamingSendMode,
                        onToggleSendMode = { vm.toggleStreamingSendMode() },
                        thinkingLevel = st.thinkingLevel,
                        thinkingLevels = st.thinkingLevels,
                        attachments = st.attachments,
                        commands = st.commands,
                        onSelectThinking = { vm.setThinkingLevel(it) },
                        currentModel = st.currentModel,
                        // r13 C3：无会话也要能选模型。打开弹层时补拉一次模型表（失败文案留在弹层里）。
                        onOpenModelSheet = {
                            vm.refreshExtensions()
                            showModelSheet = true
                        },
                        // dispatch-r5 A1：面板「插件」行只列本会话可做的事（插件注入的斜杠命令 + 指路），
                        // 全局三段在 设置 → 插件，所以这里不再拉 /v1/plugins。
                        onOpenPlugins = { showPluginSheet = true },
                        onOpenUsage = { vm.showUsage() },
                        subagentBadge = st.subagentBadge,
                        // dispatch-r5 A1：一步直达 —— 有子会话就直接进只读页，空/坏清单才开列表覆盖层。
                        onOpenSubagents = { vm.openSubagents() },
                        queueSteering = st.queueSteering,
                        queueFollowUp = st.queueFollowUp,
                        queueItems = st.queueItems,
                        queueMoveBusy = st.queueMoveBusy,
                        onQueueRemove = { kind, index -> vm.queueRemove(kind, index) },
                        onQueueEdit = { kind, index, text -> vm.queueEdit(kind, index, text) },
                        onQueueEditAll = { vm.queueEditAll() },
                        onQueueMove = { itemId, toKind, toIndex -> vm.queueMove(itemId, toKind, toIndex) },
                        onAddImage = {
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onAddFile = { filePicker.launch(arrayOf("*/*")) },
                        onRemoveAttachment = { vm.removeAttachment(it) },
                        onOpenFile = { vm.openFileSheet(it) },
                        peekNote = st.peekNote,
                        onSend = {
                            val text = input
                            input = ""
                            vm.clearDraft(draftKey)
                            vm.send(text)
                            // 发出后焦点回到底部输入框（键盘保持，接着打下一句）
                            runCatching { inputFocus.requestFocus() }
                            keyboard?.show()
                            // 用户自己发的那条一定在最新：把列表拍回底部，不等流式信号
                            snapToBottom++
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
                    st.messages.isEmpty() -> EmptyState(
                        st,
                        onSuggestion = {
                            input = it
                            vm.setDraft(draftKey, it)
                        },
                        onSelectCwd = { vm.selectWorkspace(it) },
                        onRequestListing = { vm.listPathDir(it) },
                    )
                    else -> MessageList(st, vm, snapToBottom, followGate)
                }
                if (st.loadingHistory && st.messages.isNotEmpty()) {
                    CircularProgressIndicator(
                        // 复核 P2-1：I-1 的「↑ 最早」整条是居中占位（且 `historyTruncated` 与 `loadingHistory`
                        // 可同时成立），这个 16dp 圈若仍 TopCenter 就会压在按钮文字同轴上 ⇒ 退到右端。
                        Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 12.dp).size(16.dp),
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
                onOpenSessionById = { id ->
                    vm.closeExpandedWorkspace()
                    vm.openSessionById(id)
                },
                onSessionMenu = { s, anchor -> sheetTarget = ActionSheetTarget.SessionTarget(s, anchor) },
                onToggleSession = { s -> vm.toggleSessionSelection(s.id) },
                onSelectAllSessions = { ids -> vm.selectAllSessions(ids) },
                onCancelSelection = { vm.cancelSessionSelection() },
                onShareSessions = { vm.shareSelectedSessions() },
                onDeleteSessions = { vm.deleteSelectedSessions() },
                onClose = { vm.closeExpandedWorkspace() },
            )
        }

        // 子代理列表面板（dispatch-r2 lane A1）：点徽标/会话行打开，点一行进只读会话页。
        if (st.subagentListOpen) {
            SubagentListOverlay(
                badge = st.subagentBadge,
                runs = st.subagentRuns,
                onOpenRun = { run -> vm.openSubagentSession(run) },
                onRefresh = { vm.refreshSubagentRuns() },
                onClose = { vm.closeSubagentList() },
            )
        }
        // 子代理只读会话页：全屏覆盖，与主聊天（`#messages` 等价物）/刻度完全隔离。
        // dispatch-r4 lane A3：页内列表点另一行 = 就地换正文（不关层、不回父会话）。
        st.subagentView?.let { view ->
            SubagentChildScreen(
                view = view,
                runs = st.subagentRuns,
                caps = st.subagentCaps,
                onSwitch = { run -> vm.switchSubagentSession(run) },
                onSteerDraft = { vm.setSubagentSteerDraft(it) },
                onSteerSend = { vm.sendSubagentSteer() },
                onOpenFile = { vm.openFileSheet(it) },
                onClose = { vm.closeSubagentSession() },
            )
        }
    }

    // 回填文本已是最终草稿（queue-parity-r1）：排队取回由 dequeuePlan 把队列放在当前草稿之前、`\n\n` 分隔；
    // 发送失败那条路径原本已清空输入框，直接替换即可。
    LaunchedEffect(st.draftRestore, draftKey) {
        val restored = st.draftRestore ?: return@LaunchedEffect
        input = restored
        vm.setDraft(draftKey, restored)
        vm.consumeDraftRestore()
    }
    // 搜索有界补拉（android-search-backfill-r1）：搜索词变化时起新链（退抖/排序/合并都在 VM）。
    LaunchedEffect(searchQuery) { vm.scheduleSearchBackfill(searchQuery) }

    // 导出完成 → 系统分享面板（FileProvider URI）
    LaunchedEffect(st.shareFile) {
        val path = st.shareFile ?: return@LaunchedEffect
        shareExportedHtml(context, java.io.File(path))
        vm.consumeShareFile()
    }

    // 下载好了但当前系统只能走 SAF（API 26–28）→ 拉起系统选择器存到用户选的位置
    LaunchedEffect(st.downloadJob?.needsSaf, st.downloadJob?.localPath) {
        val job = st.downloadJob ?: return@LaunchedEffect
        if (job.needsSaf && job.localPath != null) saveDownloadLauncher.launch(job.name)
    }

    // 面板「用其他应用打开」：cache 一就绪就起 ACTION_VIEW（FileProvider），然后清标记
    LaunchedEffect(st.downloadJob?.openWhenReady, st.downloadJob?.localPath) {
        val job = st.downloadJob ?: return@LaunchedEffect
        if (!job.openWhenReady) return@LaunchedEffect
        val local = job.localPath ?: return@LaunchedEffect
        vm.consumeDownloadOpen()
        openFileWithOtherApp(context, java.io.File(local))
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
    // dispatch-r8 A2：「压缩前历史」（原始条目 / 被放弃分支）只读视图 —— 只在打开时拉一次。
    st.sessionEntries?.let { entries ->
        SessionEntriesDialog(
            view = entries,
            onLoadMore = { vm.loadMoreSessionEntries() },
            onDismiss = { vm.closeSessionEntries() },
        )
    }
    // rewind-any-point-r1（N6）：「回退到任意点位」选择器（纯回退，不改会话/不自动发）。
    st.rewindPicker?.let { picker ->
        RewindPickerDialog(
            view = picker,
            onToggleIncludeBranches = { vm.toggleRewindIncludeBranches() },
            onToggleIncludeAll = { vm.toggleRewindIncludeAll() },
            onPick = { point -> vm.requestRewindConfirm(point.entryId, point.warning) },
            onDismiss = { vm.closeRewindPicker() },
        )
    }
    // 二次确认（长按「回退到此处」/ 选择器点选共用；warning 时拼 `confirmWarnBody`）。
    st.rewindConfirm?.let { confirm ->
        RewindConfirmDialog(
            warn = confirm.warn,
            onConfirm = { vm.confirmRewindEntry(confirm.entryId) },
            onDismiss = { vm.cancelRewindConfirm() },
        )
    }
    if (showAddWorkspace) {
        AddWorkspaceDialog(
            st = st,
            error = st.error,
            sources = localPathSources,
            onRequestListing = { vm.listPathDir(it) },
            onDismiss = { showAddWorkspace = false },
            onAdd = { path ->
                vm.addWorkspace(path)
                showAddWorkspace = false
            },
        )
    }
    // A1-a：唯一的上下文菜单。会话/工作区两组项顺序不变，位置来自各自的触点坐标（anchor）。
    when (val target = sheetTarget) {
        is ActionSheetTarget.SessionTarget -> ActionSheet(
            anchor = target.anchor,
            // F6：菜单不再重复标题/仓库地址（行本身已经写了），只留动作。
            title = null,
            subtitle = null,
            // 顺序（web-pin-menu-r1 U2，与 web #session-menu 对齐）：列表级操作只留
            // 重命名 / 删除 / 回收槽位（标记不活跃） / 多选（选择会话） / 固定会话。
            // 内容级操作（复制为新分支 / 导出分享 / 压缩上下文 / 压缩前历史）移到会话内菜单
            // （ActionSheetTarget.SessionContentTarget / ChatTopBar 的会话菜单键）。
            actions = listOf(
                SheetAction(t("ui.rename")) { renameTarget = target.item },
                SheetAction(t("common.delete")) { deleteTarget = target.item },
                // dispatch-r12 U1：会话级不活跃标记（回收槽位 = 停进程不删文件；取消标记 = 复活）。
                if (target.item.inactive) {
                    SheetAction(t("ui.unmarkInactive")) { vm.setSessionInactive(target.item.id, false) }
                } else {
                    SheetAction(t("ui.reclaimInactive")) { vm.setSessionInactive(target.item.id, true) }
                },
                SheetAction(t("ui.multiSelectSessions")) {
                    vm.startSessionSelection(target.item.id)
                },
                // pin-reorder-r1 P-1：固定项只在**所属工作区组内**置顶（不搬到别的工作区）。
                SheetAction(
                    if (target.item.id in st.pinnedSessions) t("ui.unpin") else t("ui.pinSession"),
                    leadingIcon = Icons.Outlined.PushPin,
                ) { vm.togglePinSession(target.item.id) },
                // 会话索引信息（对齐 web 会话行 ⋮「复制会话索引信息」）：该行会话的 resume 命令 + 文件/消息数/年龄。
                SheetAction(t("ui.copySessionInfo")) { vm.copySessionIndexInfo(target.item.id) },
            ),
            onDismiss = { sheetTarget = null },
        )
        is ActionSheetTarget.SessionContentTarget -> SessionContentSheet(vm, target.id, target.anchor) { sheetTarget = null }
        is ActionSheetTarget.WorkspaceTarget -> {
            val canonicalPath = canonicalWorkspacePath(target.item.path, st.home)
            val menuActions = buildList {
                // 既有导航项（不在 B-19 动作表内，保留防能力回归）：查看全部会话二级页。
                add(
                    SheetAction(t("ui.viewAllSessions", "n" to target.count), enabled = target.count > 0) {
                        vm.expandWorkspace(target.item)
                        scope.launch { drawerState.close() }
                    },
                )
                // B-19（U10=A）：动作项集/顺序只认 WorkspaceMenu.kt#workspaceMenuActions；
                // slot == "header" 的 fold 留在组头折叠箭头（不重复进菜单）。
                workspaceMenuActions(
                    path = target.item.path,
                    pinned = canonicalPath in st.pinnedWorkspaces,
                    inactive = target.item.inactive,
                    custom = target.item.custom,
                    grouped = groupOfWorkspace(st.workspaceGroups, canonicalPath).isNotBlank(),
                ).filter { it.slot == MENU_SLOT_MENU }.forEach { action ->
                    when (action.id) {
                        "export" -> add(SheetAction(t("ui.exportShareWorkspace"), enabled = target.count > 0) {
                            vm.startWorkspaceExport(target.item.path)
                        })
                        "share" -> add(SheetAction(t("ui.share"), enabled = target.count > 0) {
                            vm.shareWorkspace(target.item.path)
                        })
                        "copy-path" -> add(SheetAction(t("ui.copyWorkspacePath"), enabled = target.item.path.isNotBlank()) {
                            copyToClipboard(context, target.item.path, Strings.t("ui.pathCopied"))
                        })
                        // workspace-groups-r1 G5：把工作区移动到自定义分组（未分类空 path 不可用）。
                        "move" -> add(SheetAction(t("drawer.groupMoveTo"), enabled = target.item.path.isNotBlank()) {
                            moveGroupTarget = target.item
                        })
                        // web-group-ux-r2 D5：已分组时给「移出分组」直达项（等价移动到未分组）。
                        "ungroup" -> add(SheetAction(t("drawer.groupRemoveAction"), enabled = target.item.path.isNotBlank()) {
                            vm.assignWorkspaceToGroup(target.item.path, "")
                            Toast.makeText(context, Strings.t("drawer.groupRemoveDone"), Toast.LENGTH_SHORT).show()
                        })
                        // pin-reorder-r1 P-2：固定工作区排在「最近」档之前，置顶区内按 pins 顺序（可拖拽重排）。
                        "pin", "unpin" -> add(SheetAction(
                            if (action.id == "unpin") t("ui.unpin") else t("ui.pinWorkspace"),
                            enabled = target.item.path.isNotBlank(),
                            leadingIcon = Icons.Outlined.PushPin,
                        ) { vm.togglePinWorkspace(target.item.path) })
                        // mobile-ux-r1 契约 A：工作区不活跃标记（长按 / ⋮ 同一菜单）。
                        "mark-inactive", "unmark-inactive" -> add(SheetAction(
                            if (action.id == "unmark-inactive") t("ui.unmarkInactive") else t("ui.markInactive"),
                            enabled = target.item.path.isNotBlank(),
                        ) { vm.setWorkspaceInactive(target.item.path, action.id == "mark-inactive") })
                        "hide", "remove" -> add(SheetAction(
                            if (action.id == "remove") t("ui.removeFromSidebar") else t("ui.hideWorkspace"),
                            enabled = target.item.path.isNotBlank(),
                        ) {
                            if (action.id == "remove") vm.removeWorkspace(target.item.path) else vm.hideWorkspace(target.item.path)
                        })
                        // mobile-r14 #4：整个工作区一次删干净（会话归档 + 入口清除），磁盘目录不动。
                        "delete" -> add(SheetAction(t("ui.deleteWorkspace"), enabled = target.item.path.isNotBlank()) {
                            workspaceDeleteTarget = target.item
                        })
                    }
                }
            }
            ActionSheet(
                anchor = target.anchor,
                title = target.item.name,
                subtitle = target.item.path.takeIf { it.isNotBlank() }?.let { pathDisplayLabel(it, st.home) },
                actions = menuActions,
                onDismiss = { sheetTarget = null },
            )
        }
        null -> {}
    }

    // queue-reorder-r1：首次改序/切 kind 的丢失面确认（可勾「不再提示」；prefs 记住）。
    st.queueReorderConfirm?.let {
        QueueReorderWarnDialog(
            onConfirm = { dontAsk -> vm.confirmQueueReorder(dontAsk) },
            onDismiss = { vm.cancelQueueReorder() },
        )
    }

    renameTarget?.let { target ->
        RenameSessionDialog(
            initial = target.name?.takeIf { it.isNotBlank() } ?: target.title,
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                vm.renameSession(target.id, name)
                renameTarget = null
            },
        )
    }

    // 删除会话的二次确认（F6：菜单里的「删除」不直接删）
    deleteTarget?.let { target ->
        DeleteSessionDialog(
            title = target.title,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                vm.deleteSession(target.id)
                deleteTarget = null
            },
        )
    }

    // 删除工作区的二次确认（mobile-r14 #4）：先告诉用户到底会删掉多少个会话，并写明
    // 「不删磁盘目录/文件」——这是「隐藏/删除」二选一时最容易误解的一点。
    workspaceDeleteTarget?.let { ws ->
        val doomed = workspaceSessionIds(st.sessions, ws.path, st.home).size
        AlertDialog(
            onDismissRequest = { workspaceDeleteTarget = null },
            title = { Text(t("ui.deleteWorkspace")) },
            text = {
                Text(
                    t("ui.deleteWorkspaceNote", "n" to doomed),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteWorkspace(ws.path)
                    workspaceDeleteTarget = null
                }) { Text(t("common.delete"), color = c.danger) }
            },
            dismissButton = {
                TextButton(onClick = { workspaceDeleteTarget = null }) { Text(t("common.cancel")) }
            },
        )
    }

    // workspace-groups-r1：移动到分组弹层 + 分组管理弹层。
    moveGroupTarget?.let { ws ->
        MoveGroupDialog(
            st = st,
            targetPath = ws.path,
            onPick = { groupId ->
                vm.assignWorkspaceToGroup(ws.path, groupId)
                val label = if (groupId.isBlank()) Strings.t("drawer.groupUngrouped")
                else st.workspaceGroups.firstOrNull { it.id == groupId }?.name ?: groupId
                Toast.makeText(context, Strings.t("ui.groupMoved") + " · " + label, Toast.LENGTH_SHORT).show()
                moveGroupTarget = null
            },
            onCreateNew = {
                // web-group-ux-r2 J3：末项「新建分组并移入」= 把当前工作区带入新建分组弹层。
                moveGroupTarget = null
                groupCreatePresetPaths = listOf(canonicalWorkspacePath(ws.path, st.home).ifBlank { ws.path })
                showGroupCreate = true
            },
            onDismiss = { moveGroupTarget = null },
        )
    }
    if (showGroupCreate) {
        GroupManageDialog(
            st = st,
            vm = vm,
            initialPickedPaths = groupCreatePresetPaths,
            // N4（D-N4-1）：新建带目录后切到新组 tab，让用户立刻看到该组的工作区。
            onCreated = { activeGroupTab = it },
            onDismiss = {
                showGroupCreate = false
                groupCreatePresetPaths = emptyList()
            },
        )
    }
    // web-group-ux-r2 ①：选中组「添加工作区… / 空组引导 CTA」共用的已有工作区多选弹层。
    addWorkspacesGroupId?.let { groupId ->
        val targetGroup = st.workspaceGroups.firstOrNull { it.id == groupId }
        if (targetGroup != null) {
            AddWorkspacesDialog(
                st = st,
                group = targetGroup,
                onConfirm = { paths ->
                    vm.assignWorkspacesToGroup(paths, targetGroup.id)
                    Toast.makeText(
                        context,
                        Strings.t("drawer.groupAddedCount", "n" to paths.size),
                        Toast.LENGTH_SHORT,
                    ).show()
                    addWorkspacesGroupId = null
                },
                onDismiss = { addWorkspacesGroupId = null },
            )
        }
    }
    if (showModelSheet) {
        ModelSheet(
            models = st.models,
            currentModel = st.currentModel,
            onPick = { model ->
                vm.setModel(model.provider, model.id)
                showModelSheet = false
            },
            onDismiss = { showModelSheet = false },
        )
    }
    if (showPluginSheet) {
        ComposerPluginSheet(
            extensionCommands = st.commands.filter { it.source == "extension" },
            onDismiss = { showPluginSheet = false },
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
                copyToClipboard(context, preview, Strings.t("common.copied"))
                vm.clearSharePreview()
            },
            onDismiss = { vm.clearSharePreview() },
        )
    }

    // file-download-r1：下载面板（聊天 chip 或浏览列表点进来）+ 会话文件浏览面板。
    st.fileSheet?.let { target ->
        FileDownloadSheet(
            ref = target.ref,
            job = st.downloadJob,
            onSave = { vm.saveSheetFile() },
            onOpenWith = {
                val local = vm.openSheetFileWithOtherApp()
                if (local != null) openFileWithOtherApp(context, java.io.File(local))
            },
            onCopyPath = {
                copyToClipboard(context, target.ref.path, Strings.t("ui.pathCopied"))
            },
            onCancelDownload = { vm.cancelDownload() },
            onDismiss = { vm.closeFileSheet() },
        )
    }
    if (st.showFileBrowser) {
        FileBrowserSheet(
            st = st,
            onOpenDir = { rel -> vm.loadFiles(rel, st.fileBrowserRoot) },
            onUp = { vm.loadFiles(st.fileList?.upDir(), st.fileBrowserRoot) },
            onSwitchRoot = { root -> vm.loadFiles(null, root) },
            onOpenFile = { entry -> vm.openEntrySheet(entry) },
            onRetry = { vm.loadFiles(st.fileList?.dir, st.fileBrowserRoot) },
            onClose = { vm.closeFileBrowser() },
        )
    }
    }
}

@Composable
private fun ChatTopBar(
    title: String,
    /**
     * 父链面包屑（PLAN r6-compat §3）：`祖先 › 父 › 当前`，≤3 段（更早的祖先由
     * [breadcrumbSegments] 折叠成 `…`）。空 = 这会话没父（或当前行还没载入）。
     */
    breadcrumb: List<BreadcrumbSegment> = emptyList(),
    /** 点面包屑的祖先/父切到那个会话（接 [dev.pi.hub.ViewModel.openSessionById] 路径）。 */
    onOpenSession: ((String) -> Unit)? = null,
    /** 会话内状态（思考中… / 正在连接…）：标题下方 10sp 一行，只吃剩余竖向空间，不新增栏高。 */
    statusText: String? = null,
    autoRead: Boolean,
    onToggleAutoRead: () -> Unit,
    /** 会话内菜单（web-pin-menu-r1 U2）：内容级操作（分叉/导出分享/压缩/压缩前历史）锚在触点处弹出。 */
    onSessionMenu: (IntOffset) -> Unit,
    onMenu: () -> Unit,
    onNew: () -> Unit,
) {
    val c = LocalPiColors.current
    val sessionMenuPress = remember { PressPointTracker() }
    // PLAN ui-r11 E3：只留 菜单 / 标题 / 自动朗读 / 新对话一行。原来的副行（cwd · model · status + 连接状态点 +
    // 状态 spinner）整行删除：它是常驻固定栏，把首屏消息区挤掉一行多的高度；
    // mobile-r12 F2：全局自动朗读开关回到顶栏（新建对话左边），不再只能从抽屉 ⋯ 菜单进——
    // 它是「每次回答都念出来」的高频开关，藏在两层菜单后面等于不可用。
    Column(Modifier.fillMaxWidth().background(c.surface).statusBarInset()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onMenu) {
                Icon(Icons.Outlined.Menu, contentDescription = t("drawer.menu"), tint = c.onBackground)
            }
            // 标题 + 状态两行放在同一个 52dp 行内：两行合计约 34dp，栏高与图标按钮都不变。
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    title,
                    modifier = Modifier.fillMaxWidth(),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                if (breadcrumb.size > 1 || !statusText.isNullOrBlank()) {
                    // 副行：面包屑（每段可点）+ 状态串一行。面包屑没父链时就是原来的状态行，栏高不变。
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (breadcrumb.size > 1) {
                            // 同一批 fork/handoff 的标题前缀相同：交给 compactBreadcrumbLabels 留尾截头，
                            // 否则三段各分 1/3 宽度后全变成 `# M…`（vivo 真机 D2）。
                            val compact = remember(breadcrumb) {
                                compactBreadcrumbLabels(breadcrumb.map { it.label })
                            }
                            breadcrumb.forEachIndexed { index, segment ->
                                if (index > 0) {
                                    Text(" › ", fontSize = 10.sp, lineHeight = 12.sp, color = c.secondary, maxLines = 1)
                                }
                                val target = segment.id
                                val clickable = segment.clickable && target != null && onOpenSession != null
                                Text(
                                    compact.getOrElse(index) { segment.label },
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .then(
                                            if (clickable) {
                                                Modifier
                                                    .heightIn(min = TOUCH_TARGET_MIN_DP.dp)
                                                    .wrapContentHeight(Alignment.CenterVertically)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .clickable { onOpenSession?.invoke(target!!) }
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    color = if (clickable) c.primary else c.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                            if (!statusText.isNullOrBlank()) {
                                Text(" · ", fontSize = 10.sp, lineHeight = 12.sp, color = c.secondary, maxLines = 1)
                            }
                        }
                        if (!statusText.isNullOrBlank()) {
                            Text(
                                statusText,
                                modifier = Modifier.weight(1f, fill = false),
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                color = c.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
            }
            // 会话内菜单（web-pin-menu-r1 U2）：内容级操作入口（A1-a 锚定触点 ActionSheet；MoreHoriz，不沿用旧顶栏固定下拉入口）。
            // 用 Box + clickable{} 承载（A12 入口基线棘轮只减不增，不新增声明式事件入口锚点）。
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .trackPressPoint(sessionMenuPress)
                    .clickable(role = Role.Button) { onSessionMenu(sessionMenuPress.lastPress) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.MoreHoriz, contentDescription = t("ui.sessionMenu"), tint = c.onBackground) }
            // 这里**没有**子代理徽标：它是插件能力，入口在「＋」面板的「子代理」行
            // （subagent-panel-entry-r1：用户 2026-12-13 17:58 截图——顶栏徽标把标题和
            // 「思考中…」状态挤掉了；详情顶栏只留 菜单/标题/自动朗读/新对话）。
            IconButton(onClick = onToggleAutoRead) {
                Icon(
                    if (autoRead) Icons.Outlined.VolumeUp else Icons.Outlined.VolumeOff,
                    contentDescription = if (autoRead) t("ui.autoReadOn") else t("ui.autoReadOff"),
                    tint = if (autoRead) c.primary else c.secondary,
                )
            }
            IconButton(onClick = onNew) {
                Icon(Icons.Outlined.Add, contentDescription = t("ui.newChat"), tint = c.onBackground)
            }
            // dispatch-r14 A-FOLD：用户 2026-12-17 要求移除右上角 ⋯ 里的固定「收起/展开全部过程」入口
            // （与左侧浮动 pill「收起本轮」功能重合且干扰气泡模式）；本轮收起统一走 I-5 浮动 pill。
        }
    }
}

@Composable
private fun EmptyState(
    st: UiState,
    onSuggestion: (String) -> Unit,
    onSelectCwd: (String) -> Unit,
    onRequestListing: (String) -> Unit,
) {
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
        Text(t("ui.emptyGreeting"), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = c.onBackground)
        Spacer(Modifier.height(10.dp))
        // 连接状态已在抽屉状态点/错误横幅上；空态不再重复一遍「已连接 · 工作区 X」，只留 chip（§3.1#8）。
        if (!st.serverOk) {
            Text(t("ui.notConnectedServer"), fontSize = 13.sp, color = c.secondary)
            Spacer(Modifier.height(8.dp))
        }
        if (st.serverOk) {
            CwdChip(
                cwd = st.activeCwd.ifBlank { st.cwd },
                // 当前目录也在列表里（首次启动 recentCwds 是空的，只给「手动输入路径」会像 bug）
                recentCwds = (st.recentCwds + st.activeCwd.ifBlank { st.cwd })
                    .filter { it.isNotBlank() }
                    .distinct(),
                listing = st.pathListing,
                sources = pathSources(st),
                onRequestListing = onRequestListing,
                onSelectCwd = onSelectCwd,
            )
        }
        Spacer(Modifier.height(28.dp))
        Suggestion(t("ui.suggestProjects")) { onSuggestion(Strings.t("ui.suggestProjects")) }
        Spacer(Modifier.height(8.dp))
        Suggestion(t("ui.suggestSummarize")) { onSuggestion(Strings.t("ui.suggestSummarize")) }
    }
}

/**
 * 工作目录 chip：点开最近使用下拉（每条两行：末段 + 缩短后的父目录），底部「手动输入路径…」弹带联想的输入框。
 */
@Composable
private fun CwdChip(
    cwd: String,
    recentCwds: List<String>,
    listing: PathListing,
    sources: List<String>,
    onRequestListing: (String) -> Unit,
    onSelectCwd: (String) -> Unit,
) {
    val c = LocalPiColors.current
    val home = LocalPiHome.current
    var menu by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    var manualPath by remember { mutableStateOf("") }

    Box {
        Surface(
            onClick = { menu = true },
            shape = RoundedCornerShape(16.dp),
            color = c.surfaceVariant,
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    // `~` 缩写 + 末两段（1a/1b）：窄屏 chip 只看末段也有信息量
                    pathDisplayLabel(cwd, home),
                    fontSize = 11.sp,
                    color = c.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 220.dp),
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Outlined.ExpandMore,
                    contentDescription = t("ui.switchWorkdir"),
                    tint = c.secondary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            recentCwds.forEach { path ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                pathLeaf(path),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                pathDisplayLabel(pathParent(path).ifBlank { path }, home),
                                fontSize = 10.sp,
                                color = c.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    onClick = {
                        menu = false
                        onSelectCwd(path)
                    },
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 2.dp), color = c.outline)
            DropdownMenuItem(
                text = { Text(t("ui.manualPath"), fontSize = 13.sp, color = c.primary) },
                onClick = {
                    menu = false
                    manualPath = ""
                    manual = true
                    // 一打开就列当前目录，联想不用等用户敲第一字
                    onRequestListing("")
                },
            )
        }
    }
    if (manual) {
        AlertDialog(
            onDismissRequest = { manual = false },
            title = { Text(t("ui.switchWorkdir")) },
            text = {
                PathField(
                    value = manualPath,
                    onValueChange = { manualPath = it },
                    home = home,
                    listing = listing,
                    sources = sources,
                    onRequestListing = onRequestListing,
                )
            },
            confirmButton = {
                val resolved = resolveHomePath(manualPath, home).trim()
                TextButton(
                    enabled = resolved.isNotEmpty() && resolved.startsWith("/"),
                    onClick = {
                        manual = false
                        // 1d 定死：`~` 在客户端展开成绝对路径再提交（服务端不做 shell 展开）
                        onSelectCwd(resolved)
                    },
                ) { Text(t("ui.switch")) }
            },
            dismissButton = {
                TextButton(onClick = { manual = false }) { Text(t("common.cancel")) }
            },
        )
    }
}

/** 模型弹层：按 provider 分组列模型，当前项打勾，点选切换。 */
@Composable
private fun ModelSheet(
    models: List<ModelInfo>,
    currentModel: String?,
    onPick: (ModelInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    // 上下文窗口：全部相同→合并到标题一行（否则每行都重复同一个数字，零信息量，§3.1#5）。
    val uniformContext: Long? = models.mapNotNull { it.contextWindow }.distinct().singleOrNull()
        ?.takeIf { ctx -> models.all { it.contextWindow == ctx } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (uniformContext != null) t("ui.chooseModelCtx", "tokens" to formatTokens(uniformContext)) else t("ui.chooseModel"))
        },
        text = {
            if (models.isEmpty()) {
                Text(t("ui.modelListEmpty"), fontSize = 13.sp, color = c.secondary)
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    models.groupBy { it.provider }.forEach { (provider, list) ->
                        // 「推理」徽章只在同 provider 内非全部模型支持时才有信息量（§3.1#4）。
                        val showReasoningBadge = list.any { !it.reasoning }
                        item(key = "mdl-provider-$provider") {
                            Text(
                                provider,
                                fontSize = 11.sp,
                                color = c.secondary,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp, start = 4.dp),
                            )
                        }
                        items(list, key = { "mdl-${it.provider}/${it.id}" }) { model ->
                            val current = model.id == currentModel || currentModel?.endsWith("/" + model.id) == true
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPick(model) }
                                    .padding(horizontal = 8.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        model.name.ifBlank { model.id },
                                        fontSize = 14.sp,
                                        color = c.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (uniformContext == null) {
                                        model.contextWindow?.let {
                                            Text(
                                                formatTokens(it),
                                                fontSize = 11.sp,
                                                color = c.secondary,
                                            )
                                        }
                                    }
                                }
                                if (showReasoningBadge && model.reasoning) {
                                    Text(
                                        t("ui.reasoningLabel"),
                                        fontSize = 10.sp,
                                        color = c.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(c.primary.copy(alpha = 0.12f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                if (current) {
                                    Icon(
                                        Icons.Outlined.Check,
                                        contentDescription = t("ui.currentModel"),
                                        tint = c.primary,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(t("common.close"), color = c.primary) }
        },
    )
}

/**
 * 「＋」面板「插件」弹层（dispatch-r5 lane A1 / DUAL-CLIENT-ALIGN #A2）：**只**列本会话可做的事 ——
 * 插件注入的斜杠命令 + 一句指路（[COMPOSER_PLUGIN_HINT]）。
 *
 * 全局三段（主机已安装 / hub 已加载 / 客户端接入点）已搬去设置 → 插件（`PluginsSettingsPage`）：
 * 那是全局主机状态、不是本会话内容，从会话级「＋」入口看是错位（用户 2026-12-13 17:58 口径）。
 * 段序由纯函数 [composerPluginEntryItems] 决定（正负样本见 `ComposerPanelTest`）。
 */
@Composable
private fun ComposerPluginSheet(
    extensionCommands: List<SlashCommand>,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("composer.panel.plugins")) },
        text = {
            ScrollableDialogBody(spacing = 0.dp) {
                composerPluginEntryItems(extensionCommands.size).forEach { segment ->
                    when (segment) {
                        COMPOSER_PLUGIN_SEGMENT_COMMANDS -> {
                            Text(t("ui.pluginCommandsTitle"), fontSize = 11.sp, color = c.secondary)
                            extensionCommands.forEach { cmd ->
                                Text(
                                    "/" + cmd.name,
                                    fontSize = 13.sp,
                                    color = c.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(vertical = 3.dp),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(t("ui.pluginCommandsSource"), fontSize = 10.sp, color = c.secondary)
                        }
                        COMPOSER_PLUGIN_SEGMENT_EMPTY -> Text(
                            t("ui.pluginCommandsEmpty"),
                            fontSize = 12.sp,
                            color = c.secondary,
                        )
                        else -> Text(COMPOSER_PLUGIN_HINT, fontSize = 11.sp, color = c.secondary)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(t("common.close"), color = c.primary) }
        },
    )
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

/**
 * [FollowGate] 的 `rememberSaveable` 口径：`following` / 当前会话 / 是否已首次落位。
 * 字号、密度变更重建 Activity 时不得把用户从历史里拽回底部（mobile-r15 §1.2）。
 */
private val FollowGateSaver: Saver<FollowGate, Any> = listSaver(
    save = { listOf(it.following, it.enteredSessionId ?: "", it.placedForSession) },
    restore = { FollowGate(it[0] as Boolean, (it[1] as String).takeIf(String::isNotEmpty), it[2] as Boolean) },
)

@Composable
private fun MessageList(
    st: UiState,
    vm: AppViewModel,
    snapToBottom: Int = 0,
    /** 贴底闸门（mobile-r15 #2）：由 MainScreen 持有，列表卸载重挂不重置（见 `FollowGate`）。 */
    gate: FollowGate,
) {
    androidx.compose.runtime.SideEffect { Recomp.onList() }
    // LazyListState 本身就走 rememberSaveable（`LazyListState.Saver`）⇒ 字号/密度变更重建 Activity
    // 不会回到默认位置，这一条已由它兜住。
    val listState = rememberLazyListState()
    // 跳转双键显隐（android-jump-refresh-r1 F3）：`FollowGate.following` 不是 Compose state，
    // 这里镜像一份并在所有改闸点同步（滚动 collector / 手势 / onSeek / requestSnapBottom /
    // scrollToOldest / I-2 点击），驱动 `jumpControlsVisibility` 的 `following` 入参。
    var followingUi by remember(st.currentId) { mutableStateOf(gate.following) }
    // 最近一次真实滚动方向（用户 2026-12-18：跳转 pill 跟方向走，反向/未滚/贴底一律收起）。
    var jumpDirection by remember(st.currentId) { mutableStateOf(JumpDirection.None) }
    // 精确贴底（`ScrollPos.atBottom`）也镜像成可观察状态：`index == 0 && offset == 0`。
    val atBottom by remember(listState) {
        derivedStateOf {
            ScrollPos(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset).atBottom
        }
    }
    // 进度条手势/吸附进行中（S2/S4）：这段时间里的程序滚动不是「内容插入」，锚点循环必须重设而不是 Restore，
    // 否则 scrollToItem 刚跳到的位置会被非滚动帧的 Restore 拽回原处（真机 S4 实测 53px 回弹）。
    val barActive = remember { mutableStateOf(false) }
    // 「回到最早」那次程序滚动进行中（history-reach-r1 A1）：与 [barActive] 同口径 ——
    // 这段里的布局帧不得进阅读锚点 Restore（否则刚跳到最旧的落点会被拽回原处）。
    var jumping by remember { mutableStateOf(false) }
    // 展开补偿进行中（mobile-r15 #1）：这段时间里的滚动是程序自己发的，阅读锚点与自动贴底都要跳过
    // （与 `barActive` 同口径的先例）。
    val expanding = remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun currentPos() = ScrollPos(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    /**
     * **唯一**的贴底出口（mobile-r15 #2）：所有滚动到 `index 0` 都必须先过 [FollowGate.shouldSnap]。
     * 自动路径还要额外满足**精确贴底**（32px 容差只留给底部按钮/进度条展示）。
     */
    fun requestSnapBottom(reason: SnapReason) {
        ScrollTrace.log(
            "SNAP",
            "reason=$reason allowed=${gate.shouldSnap(reason)} pos=${currentPos().index}/${currentPos().offsetPx} " +
                "follow=${gate.following} exp=${expanding.value}",
        )
        if (!gate.shouldSnap(reason)) return
        if (reason == SnapReason.Follow && (!currentPos().atBottom || expanding.value)) return
        if (reason == SnapReason.ExplicitSend) gate.onExplicitSend()
        if (reason == SnapReason.FirstPlace) gate.onPlaced()
        followingUi = gate.following
        jumpDirection = JumpDirection.None
        scope.launch { runCatching { listState.scrollToItem(0) } }
    }
    // 跟随闸：只有**真实滚动帧**才改（R2 结论 2：非滚动帧开门是「被拽到底」的一半根因），
    // 而且只认精确贴底 + 真的动了（`FollowGate.onUserScroll` 内部判定）。
    LaunchedEffect(listState, st.currentId) {
        var prev = currentPos()
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress,
            )
        }.collect { (index, offset, scrolling) ->
            val next = ScrollPos(index, offset)
            if (scrolling && !expanding.value) {
                val towardsOlder = next.index > prev.index ||
                    (next.index == prev.index && next.offsetPx > prev.offsetPx)
                val wasFollowing = gate.following
                gate.onUserScroll(next, movedTowardsNew = !towardsOlder)
                followingUi = gate.following
                // 只在真的动了的时候改方向（isScrollInProgress 翻转的重复帧不算滚动）。
                if (next != prev) {
                    jumpDirection = if (towardsOlder) JumpDirection.TowardOlder else JumpDirection.TowardNewer
                }
                if (gate.following != wasFollowing) {
                    ScrollTrace.log(
                        "FOLLOW",
                        "->${gate.following} pos=${next.index}/${next.offsetPx} towardsOlder=$towardsOlder",
                    )
                }
            }
            prev = next
        }
    }
    // 展示层：同一轮的思考 + 工具调用合成一个可折叠的「过程」标签（buildDisplayItems 纯函数）。
    // st.messages 本身不变，分享/分叉/选择仍按原消息走。
    val display = remember(st.messages, st.streaming) {
        buildDisplayItems(st.messages, st.streaming).also { built ->
            ScrollTrace.log(
                "DISPLAY",
                "msgs=${st.messages.size} items=${built.size} groups=${built.count { it is DisplayItem.Process }} " +
                    "newestKey=${built.lastOrNull()?.key} oldestKey=${built.firstOrNull()?.key}",
            )
        }
    }
    val reversed = remember(display) { display.asReversed() }
    // 一键回到最早落地（history-reach-r1 A1）：ViewModel 递增 tick，这里做**一次性**滚到最旧一条。
    // reverseLayout 下「最旧」= 最后一个展示项；滚之前先按用户上翻的口径关跟随闸，
    // 否则下一条流式 delta 又把他拽回底部。jumping 期间锚点循环不 Restore（与进度条拖动同口径）。
    LaunchedEffect(st.scrollToOldestTick) {
        if (st.scrollToOldestTick <= 0) return@LaunchedEffect
        val target = reversed.lastIndex
        if (target < 0) return@LaunchedEffect
        gate.onUserScroll(ScrollPos(target, 0), movedTowardsNew = false)
        followingUi = gate.following
        jumpDirection = JumpDirection.None
        jumping = true
        try {
            runCatching { listState.scrollToItem(target) }
            // 真实布局帧随后才到（高度未测得时 LazyColumn 会二次校正）：这段继续不进 Restore。
            delay(SCROLL_BAR_ACTIVE_HOLD_MS)
        } finally {
            jumping = false
        }
    }
    // 消息 key → 所属轮 key（轮首条消息的 key）：点哪条都选中整轮
    val turnKeyByMsg = remember(st.messages) {
        val map = HashMap<Long, Long>()
        buildTurns(st.messages).forEach { (turnKey, msgs) -> msgs.forEach { map[it.key] = turnKey } }
        map
    }
    // 回答末尾快捷操作行的落点（mobile-r12 F1）：只有「轮内最后一条有正文、且已落定」的回答才挂。
    val tailsByMsg = remember(st.messages, st.streaming) { turnTails(st.messages, st.streaming) }
    val last = st.messages.lastOrNull()
    // 每轮用量行要写「本轮上下文 10.0k/200.0k」（#7）：窗口优先取服务端 stats（最准），
    // 老服务端/刚打开时退回会话 contextUsage；都没有就 0 ⇒ 只显示已用值。
    val contextWindow = st.serverStats?.contextUsage?.contextWindow
        ?: st.contextUsage?.contextWindow
        ?: 0L
    // reverseLayout：第 0 项就是最底部，长回答流式增长时仍贴着底边。
    //
    // 发热收敛（流式每 token 都改 text/reasoning 长度）：
    // ① 只用非动画 scrollToItem(0)，不再 animateScrollToItem——动画每帧插值都会触发滚动/布局。
    // ② 是否**允许**自动贴底只由 `FollowGate` 裁决（mobile-r15 #2）：自动路径（本信号 / 回前台）
    //    一律过 `requestSnapBottom(SnapReason.Follow)`，它要求 `following` **且精确贴底**（index 0 / offset 0）；
    //    32px 容差不再参与自动贴底（只留给底部按钮 / 进度条这类展示口径）。
    // ③ 用一条 MutableStateFlow 只传递「又长长了」的信号并叠加 80ms 节流：collector 在 delay 期间
    //    新来的信号被 StateFlow 合并（conflate）成一次，滚动频率上限约 12 次/秒，而不是每个 token
    //    一次；这里用 collect 而非 collectLatest，否则连续 token 会不断取消 delay、尾部永远等不到。
    val followSignal = remember { MutableStateFlow(0) }
    LaunchedEffect(st.messages.size, last?.text?.length, last?.reasoning?.length, st.streaming) {
        if (reversed.isNotEmpty()) followSignal.value++
    }
    // 流式草稿独立订阅：只在协程里看长度变化，不读进 composition，列表本身不因 delta 重组。
    LaunchedEffect(vm) {
        vm.draft
            .map { (it?.text?.length ?: 0) + (it?.reasoning?.length ?: 0) }
            .distinctUntilChanged()
            .collect { if (reversed.isNotEmpty()) followSignal.value++ }
    }
    // 用户刚发出自己那条（r10 F7）：无论之前滚到哪，都把列表拍回底部（终端式「焦点回到底部」）。
    // 显式意图是唯一无条件贴底的理由，同时把跟随闸重新打开（mobile-r15 §1.2）。
    LaunchedEffect(snapToBottom) {
        if (snapToBottom > 0 && reversed.isNotEmpty()) requestSnapBottom(SnapReason.ExplicitSend)
    }
    // 用户自己的消息由服务端回显回来（执行中插队 steer 没有乐观气泡）：同一条「显式意图」口径。
    // 不加这一段的话，回显追加进列表时 LazyColumn 会锚住原条目（reverseLayout 下新气泡落在视口外），
    // 用户只看到上一轮的「过程」卡片 —— 就是「我插的话怎么不见了」。
    LaunchedEffect(st.userEchoTick) {
        if (st.userEchoTick > 0 && reversed.isNotEmpty()) requestSnapBottom(SnapReason.ExplicitSend)
    }
    // 首次进会话内容落地：**一次性**放到底（mobile-r15 §1.2 的 firstPlace）。
    // 旧版那套「会话 id + 缓存/最新」的 token 去重已删（它不含内容、把 atBottom 硬编码成 true，
    // 只要条数变了就无条件拍一次）—— 那个「我认为该会话在底部」的启发式本身就是 R2 根因 D。
    LaunchedEffect(st.currentId, reversed.size) {
        if (st.currentId == null || reversed.isEmpty()) return@LaunchedEffect
        if (!gate.shouldSnap(SnapReason.FirstPlace)) return@LaunchedEffect
        // 内容刚变的那一帧布局还没跑完（空列表/旧列表上 scrollToItem 会被钳位成无效），
        // 等两帧再贴底，否则进会话仍停在上一个会话的 index（真机 #1）。
        withFrameNanos { }
        withFrameNanos { }
        requestSnapBottom(SnapReason.FirstPlace)
    }
    // 离开 App 去了别处、期间 AI 又写了一轮：回来拍回底部（停在「上次读到的位置」会让人以为没新东西）。
    val msgCountRef by rememberUpdatedState(st.messages.size)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var pausedCount by remember { mutableStateOf<Int?>(null) }
    var resumeSnap by remember { mutableStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> pausedCount = msgCountRef
                Lifecycle.Event.ON_RESUME -> {
                    if (shouldSnapOnResume(pausedCount, msgCountRef)) resumeSnap++
                    pausedCount = null
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(resumeSnap) {
        // ON_RESUME 只在「后台期间条数变了」（resumeSnap 自增）时尝试贴底；是否真的允许、
        // 以及必须精确贴底，都由 `requestSnapBottom(SnapReason.Follow)` 的闸门判定（PLAN §1.2）。
        if (resumeSnap > 0) requestSnapBottom(SnapReason.Follow)
    }
    // 阅读焦点锚定（mobile-r12 F3）：没贴底时，下方新插入的条目/长高的过程段**不得**把读着的
    // 那段顶走。LazyColumn 只记得「第几条可见 + 偏移」，不知道「哪条消息」；所以这里拿消息 key
    // 当锚：位置一变（且不是用户自己在滚）就把同一条放回原偏移。贴底时不锚，交给跟随逻辑。
    val reversedRef by rememberUpdatedState(reversed)
    val currentIdRef by rememberUpdatedState(st.currentId)
    LaunchedEffect(listState) {
        var held: ReadAnchor? = null
        var anchoredId = currentIdRef
        var misses = 0
        // 上一帧的展示条目数：用来区分「条目数变了（prepend / 新块）」与「条目数没变、只是某条变高」。
        var lastSize = -1
        snapshotFlow {
            val info = listState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()
            // LazyColumn 给的是**展示项 key**（过程组是负数）：锚点要的是消息 key，
            // 否则「尾部回答并入过程组」时组 key 变了就找不回原位置（#2 抱动）。
            val msgKey = first?.key?.let { k -> reversedRef.firstOrNull { it.key == k }?.let(::anchorKeyOf) }
            AnchorFrame(
                itemKey = msgKey,
                // 必须与 `scrollToItem(index, offset)` 同口径（chat-scroll-r2 B2 / H3）：
                // reverseLayout 下 `LazyListItemInfo.offset` 是**负数**（-firstVisibleItemScrollOffset），
                // 拿它去 Restore 会把那条消息朝「新」的方向推走一整个偏移量（真机 B3：off=6141 → 0）。
                offsetPx = listState.firstVisibleItemScrollOffset,
                // 阅读锚点的贴底判据也是**精确口径**（32px 容差不得穿进来，mobile-r15 §1.2）。
                atBottom = ScrollPos(
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset,
                ).atBottom,
                scrolling = listState.isScrollInProgress || barActive.value || expanding.value || jumping,
            )
        }.collect { frame ->
            // 会话刚切换：上一帧的锚点属于上一个会话，必须先丢弃（否则 Restore 把旧位置带回来，#1）。
            val sessionChanged = anchoredId != currentIdRef
            if (sessionChanged) anchoredId = currentIdRef
            // 这一帧布局变化的**已知成因**（PLAN §0.2 / AUDIT A4）：只有「条目数没变、没在展开、
            // 锚点那条不在流式」= 视口内原地变高（图片/缩略图解码完成）这一种允许 Restore；
            // prepend / 流式 / 展开 / 显式跳转各有自己的通道，这里一律只重设锚点。
            val sizeChanged = lastSize >= 0 && reversedRef.size != lastSize
            lastSize = reversedRef.size
            val anchored = held?.let { h ->
                reversedRef.firstOrNull { anchorKeyOf(it) == h.key || it.key == h.key }
            }
            val anchoredStreaming = when (anchored) {
                is DisplayItem.Single -> anchored.msg.streaming
                // 过程组还在长（流式工具/思考）：同轮追加一条就把组撑高，那不是原地变高（S4）。
                is DisplayItem.Process -> anchored.group.active
                null -> false
            }
            val cause = anchorCauseOf(
                expanding = expanding.value,
                sizeChanged = sizeChanged,
                anchoredStreaming = anchoredStreaming,
                anchorFound = anchored != null,
            )
            // 展开补偿期间**整段跳过**（不只 following）：这段位移是补偿自己发的，Restore 会把刚补好
            // 的位置又拽回去（真机样本 A/B 的 300~1400px 跳的另一半根因）。
            if (expanding.value) {
                held = frame.itemKey?.let { ReadAnchor(it, frame.offsetPx) }
                misses = 0
                return@collect
            }
            val act = anchorAction(held, frame.itemKey, frame.offsetPx, frame.atBottom, frame.scrolling,
                sessionChanged, following = gate.following, cause = cause)
            if (act is AnchorAction.Restore) {
                ScrollTrace.log(
                    "ANCHOR_RESTORE",
                    "key=${frame.itemKey} off=${frame.offsetPx} held=${held?.key}/${held?.offsetPx} " +
                        "cause=$cause follow=${gate.following} exp=${expanding.value}",
                )
            }
            when (val action = act) {
                is AnchorAction.Rebase -> {
                    held = action.anchor
                    misses = 0
                }
                is AnchorAction.Restore -> {
                    // 需不需要纠已经由纯函数判完：旧写法是就地 `if (!gate.following) { Restore }`，
                    // 现在改成「用户没在跟随」+「成因已知且没有专属补偿通道」（`AnchorCause.restorable`）
                    // 两条一起在 `anchorAction` 里裁决（纯函数 + 单测）；能走到这儿就是那一帧，
                    // 这里只管「找不到锚点 / 钳位两次」的兜底。
                    val idx = resolveAnchorIndex(reversedRef, action.anchor.key)
                    // 连试两次都放不回去（被钳位：目标偏移物理上达不到）就认当前落点，不无限重试。
                    if (idx < 0 || misses >= 2) {
                        held = frame.itemKey?.let { ReadAnchor(it, frame.offsetPx) }
                        misses = 0
                    } else {
                        misses++
                        // 偏移口径必须与 `firstVisibleItemScrollOffset` 一致（见上面的 AnchorFrame）：
                        // 负数在 reverseLayout 下等于「把它往新的方向推」，量级是整屏（真机 B3 实测 6141px）。
                        runCatching { listState.scrollToItem(idx, action.anchor.offsetPx) }
                    }
                }
            }
        }
    }
    LaunchedEffect(followSignal) {
        followSignal.collect {
            delay(80)
            requestSnapBottom(SnapReason.Follow)
        }
    }
    // B2 取证（chat-scroll-r2）：每帧可见位置 + 列表规模 + 分页计数 + 跟随闸读数（仅 debug 包）。
    if (BuildConfig.DEBUG) {
        LaunchedEffect(listState) {
            snapshotFlow {
                val info = listState.layoutInfo
                val i = listState.firstVisibleItemIndex
                val topKey = reversedRef.getOrNull(i)?.key
                val topAnchor = reversedRef.getOrNull(i)?.let(::anchorKeyOf)
                listOf(
                    i,
                    listState.firstVisibleItemScrollOffset,
                    topKey,
                    topAnchor,
                    reversedRef.size,
                    st.olderPagesLoaded,
                    listState.isScrollInProgress,
                    barActive.value,
                    expanding.value,
                    info.visibleItemsInfo.size,
                )
            }.collect { f ->
                ScrollTrace.log(
                    "FRAME",
                    "i=${f[0]} off=${f[1]} topKey=${f[2]} topMsg=${f[3]} size=${f[4]} pages=${f[5]} " +
                        "scroll=${f[6]} bar=${f[7]} exp=${f[8]} vis=${f[9]} follow=${gate.following}",
                )
            }
        }
    }
    var pagingAnchor by remember { mutableStateOf<PagingAnchor?>(null) }
    // 换会话必须丢掉分页焦点（#1）：旧会话的「第一条可见 key」在新会话里毫无意义。
    LaunchedEffect(st.currentId) { pagingAnchor = null }
    // 全量重拉（`loadEarlier` 的 reloadAllHistory 分支）/ 空页：`olderPagesLoaded` 不增，
    // 旧锚点必须显式丢掉（mobile-r15 §1.2 / A5）—— 否则它会滞留到下一次分页，把用户跳到别处。
    LaunchedEffect(st.currentId, st.loadingMoreHistory, st.olderPagesLoaded) {
        val anchor = pagingAnchor ?: return@LaunchedEffect
        if (st.loadingMoreHistory) return@LaunchedEffect
        if (!pagingAnchorAppliesTo(anchor, st.currentId, st.olderPagesLoaded)) pagingAnchor = null
    }
    // 锚点必须在**触发加载的那一帧**记录：本机/局域网响应很快时 loadingMoreHistory 的
    // true→false 可能落在同一帧，事后再读 firstVisibleItemIndex 就晚了（R2 F-06）。
    // 整屏只剩「加载更早」占位行时（小屏/超大字号）用 more-history 回落，别直接放弃。
    val recordPagingAnchor: () -> Unit = {
        if (pagingAnchor == null) {
            val index = listState.firstVisibleItemIndex
            val item = reversed.getOrNull(index)
            pagingAnchor = PagingAnchor(
                // 存**消息 key**（H1）：`DisplayItem.Process` 的展示 key 是组 key，
                // 新页尾部并进当前组时可能变，展示 key 不可靠 ⇒ 只能存消息 key。
                anchorKey = item?.let(::anchorKeyOf) ?: MORE_HISTORY_KEY,
                index = index,
                offsetPx = listState.firstVisibleItemScrollOffset,
                size = reversed.size,
                sessionId = st.currentId,
                pagesLoaded = st.olderPagesLoaded,
            )
            ScrollTrace.log(
                "PAGE_REQ",
                "key=${pagingAnchor?.anchorKey} idx=$index off=${listState.firstVisibleItemScrollOffset} " +
                    "size=${reversed.size} pages=${st.olderPagesLoaded} follow=${gate.following}",
            )
        }
    }
    // 往上翻到「加载更早」那一条可见时就自动拉一页（不用点按钮）：
    // 判据是 layoutInfo 里出现 index >= display.size 的条目（display 之后只有 more-history 一项）。
    // loadingMoreHistory 参与判断，避免一次滚动连发多页请求。
    val nearTop by remember(display.size) {
        derivedStateOf {
            val info = listState.layoutInfo
            info.visibleItemsInfo.any { it.index >= display.size } &&
                info.totalItemsCount > 0
        }
    }
    LaunchedEffect(nearTop, st.historyTruncated, st.loadingMoreHistory, st.currentId) {
        if (nearTop && st.historyTruncated && !st.loadingMoreHistory) {
            // 惯性滑动（fling）还没停时取样，锚点会在新页落地前继续飘走（V3 实测残留 93px）。
            // 等滚动稳定到一帧不动的状态再记录 + 加载，取样帧 == 用户看到的帧。
            if (listState.isScrollInProgress) {
                runCatching { snapshotFlow { listState.isScrollInProgress }.first { !it } }
            }
            recordPagingAnchor()
            vm.loadEarlier()
        }
    }
    // 分页焦点（r11 F2 / chat-scroll-r2 B2）：加载前把「第一条可见项的**消息 key** + 偏移」记下来；
    // 新页落地（olderPagesLoaded 只增）后按消息 key 回到同一条（`PagingPrepend.kt` 有纯判据与单测）。
    //
    // B2 修的是两处：① 锚点存的是**消息 key** 而不是展示项 key —— 过程组的 key 是 `-组内首条消息 key`，
    // 新页尾部并进当前组时组 key 就变了，展示 key 直接失效（H1）；② 纠偏**不再看 `following`** ——
    // 用户正在读历史时（`following == false`）恰恰最需要保持位置，旧代码在那里直接 return（H2）。
    // 「不拽回」的保护改由 `shouldRepositionAfterPrepend` 承担：只有当前落点还停在锚点附近才纠一次，
    // 用户已经自己滑走就认他的落点。
    LaunchedEffect(st.olderPagesLoaded) {
        val anchor = pagingAnchor ?: return@LaunchedEffect
        // 会话变了 / 全量重拉（计数没增）：旧锚点作废（mobile-r15 A5）。
        if (!pagingAnchorAppliesTo(anchor, st.currentId, st.olderPagesLoaded)) {
            pagingAnchor = null
            return@LaunchedEffect
        }
        if (reversed.size <= anchor.size) return@LaunchedEffect
        pagingAnchor = null
        // key 优先：display 分组可能把新页并进已有「过程」组，条数不等于新增消息数；
        // 按 key 找不到才按条数推（辅助行这类非数字锚点也走这条路）。判据链
        // `resolvePrependAnchorIndex` → `shouldRepositionAfterPrepend(...)` 与落点一起收在
        // `PagingPrepend.planPrependLanding`（纯函数，单测 `PagingPrependTest`）。
        val currentIndex = listState.firstVisibleItemIndex
        val currentOffset = listState.firstVisibleItemScrollOffset
        val landing = planPrependLanding(reversed, anchor, currentIndex, currentOffset)
        ScrollTrace.log(
            "PAGE_LAND",
            "key=${anchor.anchorKey} idx=${anchor.index} off=${anchor.offsetPx} oldSize=${anchor.size} " +
                "size=${reversed.size} pages=${st.olderPagesLoaded} follow=${gate.following} " +
                "first=$currentIndex/$currentOffset resolved=${landing.resolved} " +
                "target=${landing.target} reposition=${landing.reposition}",
        )
        if (landing.reposition) {
            ScrollTrace.log("PAGE_SEEK", "target=${landing.target} off=${landing.offsetPx}")
            runCatching { listState.scrollToItem(landing.target, landing.offsetPx) }
        }
    }
    // 展开态上提（mobile-r15 #1）：从 ProcessItem 的 `remember(group.key)` 提上来、按会话保存 ——
    // 滚出视口再回来不会重新折叠（那就是第二次高度跳变），且三处入口（组头 / 思考正文 /
    // 底部「收起过程」）只走同一个 [toggleGroup]。值 = 覆盖态：null（不在 map 里）= 跟默认
    // （运行中展开、结束后折叠）。
    val expandedGroups = remember(st.currentId) { mutableStateMapOf<Long, Boolean>() }
    // 折叠意图按**轮**记（chat-scroll-r2 B1）：用户手动折叠过某一轮 ⇒ 本轮后续新工具换出来的新组 key
    // 也继承折叠，不再被「运行中默认展开」重新拉开（抽搮根因）。跨轮天然重置（新轮 = 新 turnKey）。
    val collapsedTurns = remember(st.currentId) { mutableStateMapOf<Long, Boolean>() }
    // 自动展开按**组**闩锁（dispatch-r14 A-PROCESS U3）：每条过程段（group.key）各自最多自动展开一次，
    // 不再用轮级闩锁（U1 修好后同一轮可有多段，轮级闩锁会让第二段起吃不到自动展开）；
    // 用户手动覆盖（expandedGroups 已有该 key）优先，自动逻辑不抢。
    val autoShownGroups = remember(st.currentId) { mutableStateMapOf<Long, Boolean>() }
    // 会话级「收起全部过程」（意图 I-4，protocol-ui-unify-r1 C-U1）：按**会话 id** 读偏好（坏的 prefs
    // 值已由 parseProcessFolded 回落）。foldedAll 是最高优先级：压过 autoShownGroups 与单组
    // expandedGroups，流式新组也继承折叠（同 `ProcessExpand.resolveGroupExpanded` / shouldAutoExpand）。
    val processFolded = processFoldedFor(st.processFoldedSessions, st.currentId)
    // autoExpandedOnce 语义（r14 #2 + B1）：运行中自动展开过一次就不再自动折叠，免得写到一半整段收起
    // 把阅读位置顶飞；写入与否由 `planAutoExpand`（按 group.key 记一次，用户手动优先）裁决；
    // 收起全部过程时（foldedAll）一律不给。
    val autoExpandedOnce: (Long, Long) -> Unit = { turnKey, groupKey ->
        if (planAutoExpand(
                override = expandedGroups[groupKey],
                autoShown = autoShownGroups[groupKey] == true,
                turnCollapsed = collapsedTurns[turnKey] == true,
                active = true,
                foldedAll = processFolded,
            )
        ) {
            autoShownGroups[groupKey] = true
            expandedGroups[groupKey] = true
        }
    }
    // 组头上一次测到的窗口 y（按 ProcessGroup.key 索引）：展开补偿的 before 值。
    val headerTopY = remember(st.currentId) { mutableStateMapOf<Long, Float>() }
    // 过程组容器（组头 + 组体）上一次测到的高度：**期望补偿量的真源**（mobile-r15 AD3）。
    // 实测组头位移只用来判断这次测量可不可信，不再兼任期望值（大组的真实位移会被视口比例阈值误判成坏值）。
    val groupHeight = remember(st.currentId) { mutableStateMapOf<Long, Int>() }
    // 思考子行自身的位置/高度：点长思考折叠时只折这一段，并用纯函数补偿保持思考行头不动
    //（原来点正文收起整组会走组头锚点，长思考一缩就把可视区带到会话顶端）。
    val reasoningTopY = remember(st.currentId) { mutableStateMapOf<Long, Float>() }
    val reasoningHeight = remember(st.currentId) { mutableStateMapOf<Long, Int>() }
    // 上一次 toggle 的补偿协程（连点两下时让它作废：latest 生效，避免两笔补偿互相踩）。
    val expandJob = remember(st.currentId) { mutableStateOf<Job?>(null) }
    /**
     * 展开/折叠 + 组头锚点补偿（mobile-r15 §1.1；AD3 修订 = 「高度增长做期望值 + 最多两笔」）。
     *
     * 期望值不再取「组头实测位移」，而是取**组体自身的高度增长**：toggle 前记 `h0`、等组体高度真的
     * 变了读 `h1`，`growth = h1 - h0`（展开为正、折叠为负）。`reverseLayout` 下组头不动就是让条目
     * 底边下移 growth，所以该补多少有独立真源；组头实测位移 `before - after` 只用来判断这次测量
     * 可不可信（`|位移 - growth| ≤ max(4px, 2%×|growth|)`，见 `expandGrowthMatchesMeasured`）。
     * AD2 的「|Δ| > 0.6×视口 ⇒ 坏值」已删：大组真实位移 2898px（DEV2 读数）会被它误判成坏值 ⇒ 大组
     * 一律不补偿 = 整屏飞走。
     *
     * 时序（两条都是在途状态先落定再测）：
     * 1. `isScrollInProgress` 先等它 false（snapshotFlow + 超时）—— 刚滑完就点会把在途 fling 的位移
     *    混进「记 h0 → 读 h1」的窗口（DEV2 D-1：Δ=−367 漏补一次）；
     * 2. toggle 后等组体高度**真的变化**（snapshotFlow + 超时）：折叠走 `fadeOut`，高度要到退场动画
     *    结束那一帧才收起来，等两帧读到的是旧高度（growth=0 ⇒ 不补偿 ⇒ 动画结束那帧整块跳）。
     * 3. 1px 探针定方向（`reverseLayout` 下 `scrollBy` 与直觉相反，PLAN 要求实测不猜），扣掉探针那 1px
     *    发**主补偿**一笔；等一帧复测残差，仍同向且 >2px 就再发**第二笔**（量多少补多少，不乘增益）；
     * 4. 第二笔让误差变大或方向反 ⇒ 回滚到 toggle 前的 scrollPos。**总笔数上限 2，绝不循环**。
     *
     * 补偿期间 `expanding = true`：阅读锚点循环（含 Restore）与自动贴底都跳过（同 `barActive` 先例），
     * 进度条也跳过这段的可见高度采样。用户新触摸或再次点击组头 ⇒ `expandJob` 作废当前这一轮。
     *
     * **贴底不再 bail（PLAN §1.1 修订后的 (C)）**：`reverseLayout` 下可视底部是 `contentPadding.bottom`
     * （`LazyList.kt` 的 `beforeContentPadding = if (isVertical && reverseLayout) bottomPadding`），
     * 而 `LazyListMeasure.kt` 只钳 `firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset < 0` ——
     * 即只禁止「内容继续上移越过末端」；贴底展开需要的补偿方向是**内容整体下移**（index 0 / offset > 0），
     * 那是合法状态（`LazyListState.onScroll` 只在 `!canScrollForward` 时才吞掉这一笔）。所以贴底与
     * 普通位置走的是同一条补偿，不需要（也不该用）`contentPadding` 预留空间：预留只会把内容整体
     * 上移 R 并让任何后续 `scrollToItem(0)` 露出 R 的空白。唯一放弃场景是探针没推动（内容短于视口）。
     */
    fun toggleGroup(turnKey: Long, key: Long, expandedNow: Boolean) {
        // 手动折叠意图立刻记到**轮**上（不等补偿协程）：后续新组 key 继承折叠，B1 的自动展开也看它。
        if (!expandedNow) collapsedTurns[turnKey] = true
        expandJob.value?.cancel()
        var job: Job? = null
        job = scope.launch {
            expanding.value = true
            val restore = currentPos()
            suspend fun rollback() {
                runCatching { listState.scrollToItem(restore.index, restore.offsetPx) }
                withFrameNanos { }
            }
            var kExpanded = expandedNow
            try {
                // 1) 列表停稳再记基线（在途 fling 会把补偿量吃掉一次）。
                withTimeoutOrNull(EXPAND_ANCHOR_SETTLE_TIMEOUT_MS) {
                    snapshotFlow { listState.isScrollInProgress }.first { !it }
                }
                val h0 = groupHeight[key]
                val before = headerTopY[key]
                expandedGroups[key] = !expandedNow
                kExpanded = !expandedNow
                ScrollTrace.log(
                    "EXPAND_BEGIN",
                    "key=$key expand=$kExpanded h0=$h0 before=$before pos=${restore.index}/${restore.offsetPx}",
                )
                if (h0 == null || before == null) return@launch
                // 2) 等组体高度真的变化（折叠的 fadeOut 要 300ms 才收高度）。
                val h1 = withTimeoutOrNull(EXPAND_ANCHOR_MEASURE_TIMEOUT_MS) {
                    snapshotFlow { groupHeight[key] }.first { it != null && it != h0 }
                } ?: run {
                    ScrollTrace.log("EXPAND_TIMEOUT", "key=$key h0=$h0 now=${groupHeight[key]} header=${headerTopY[key]}")
                    return@launch
                }
                val after = headerTopY[key] ?: return@launch
                val growth = (h1 - h0).toFloat()
                ScrollTrace.log(
                    "EXPAND_MEASURE",
                    "key=$key expand=$kExpanded h0=$h0 h1=$h1 growth=$growth " +
                        "measured=${before - after} matches=${expandGrowthMatchesMeasured(growth, before - after)}",
                )
                val plan = when (val p = expandCompensation(growth, expandCompensationPx(before, after))) {
                    is ExpandCompensation.Scroll -> p.px
                    ExpandCompensation.None -> return@launch
                    ExpandCompensation.Rollback -> {
                        rollback()
                        return@launch
                    }
                }
                // 3) 方向不猜：先滚 1px 看组头往哪边走，再发主补偿（总量扣掉探针那 1px）。
                // A10 保留探针（client-audit 20261224）：Compose BOM 2024.10.01（Foundation 1.7.x）的
                // `LazyListState.requestScrollToItem(index, offset)` 只能按 item index 定位，拿不到
                // reverseLayout 下 `scrollBy` 的真实符号；方向由探针实测。
                // AD3 真机复验修复（DEVICE-VERIFY §AD3.3）：列表停在内容端（反向列表 index==0 且偏移很大）时，
                // 补偿方向被 `LazyListState.onScroll` 吞掉（canScrollForward==false）⇒ 旧代码只剩
                // 探针 Stuck→rollback 或两笔 scrollBy 无位移，组头原地跳走一整个组高。现在方向可滚仍走 scrollBy；
                // 方向被钳改走 scrollToItem 重定位（`CompensationMove` 纯函数，单测 ExpandAnchorTest）。
                val probeStep = probeStepPx(listState.canScrollForward, listState.canScrollBackward)
                if (probeStep == 0f) {
                    // 两个方向都不可滚（内容短于视口）：没有可补偿余量，保持旧口径回滚。
                    rollback()
                    return@launch
                }
                runCatching { listState.scrollBy(probeStep) }
                withFrameNanos { }
                val probed = headerTopY[key] ?: return@launch
                val mainMove = compensationMoveAfterProbe(
                    planPx = plan,
                    probePx = probeStep,
                    probedHeaderDeltaY = probed - after,
                    index = listState.firstVisibleItemIndex,
                    offsetPx = listState.firstVisibleItemScrollOffset,
                    canScrollForward = listState.canScrollForward,
                    canScrollBackward = listState.canScrollBackward,
                )
                ScrollTrace.log("EXPAND_MOVE", "key=$key probe=$probeStep probed=${probed - after} move=$mainMove")
                when (mainMove) {
                    is CompensationMove.ScrollBy -> runCatching { listState.scrollBy(mainMove.px) }
                    is CompensationMove.Reposition ->
                        runCatching { listState.scrollToItem(mainMove.index, mainMove.offsetPx) }
                    CompensationMove.Rollback -> {
                        rollback()
                        return@launch
                    }
                }
                withFrameNanos { }
                // 4) 第二笔（最后一笔）：残差直接当滚动量，量多少补多少；方向被钳同样改重定位。
                val remaining = expandCompensationPx(before, headerTopY[key] ?: return@launch)
                when (val c = convergeCompensation(remaining, growth)) {
                    ConvergeOutcome.Settled -> Unit
                    is ConvergeOutcome.Scroll -> {
                        val secondMove = compensationMoveForRemaining(
                            remainingPx = c.px,
                            index = listState.firstVisibleItemIndex,
                            offsetPx = listState.firstVisibleItemScrollOffset,
                            canScrollForward = listState.canScrollForward,
                            canScrollBackward = listState.canScrollBackward,
                        )
                        when (secondMove) {
                            is CompensationMove.ScrollBy -> runCatching { listState.scrollBy(secondMove.px) }
                            is CompensationMove.Reposition ->
                                runCatching { listState.scrollToItem(secondMove.index, secondMove.offsetPx) }
                            CompensationMove.Rollback -> {
                                rollback()
                                return@launch
                            }
                        }
                        withFrameNanos { }
                        val residual = expandCompensationPx(before, headerTopY[key] ?: return@launch)
                        if (secondCompensationOutcome(c.px, residual) == SecondOutcome.Rollback) rollback()
                    }
                }
                // 让这一帧在 expanding=true 下被锚点/闸门吞掉，再放开（finally 收尾）。
                withFrameNanos { }
                // AD3 真机复验口径：残留的组头位移（px），判据 ≤4px 且不该有「先飞再回来」。
                ScrollTrace.log(
                    "EXPAND_END",
                    "key=$key before=$before residual=${expandCompensationPx(before, headerTopY[key] ?: return@launch)}",
                )
            } finally {
                // 只有当前这一轮才有资格放开闸：连点时新 job 已经接管，旧 job 的收尾不许把标志提前落下。
                if (expandJob.value === job) expanding.value = false
            }
        }
        expandJob.value = job
    }
    /**
     * 只折叠/展开**一段思考**：不改整组展开态，锚点取思考行自身 top/height（不取可能早已滚出视口的组头）。
     * 复用 [expandCompensation] / 探针 / 最多两笔补偿；测量坏值回滚到点击前 scrollPos。
     */
    fun toggleReasoning(key: Long, apply: () -> Unit) {
        expandJob.value?.cancel()
        var job: Job? = null
        job = scope.launch {
            expanding.value = true
            val restore = currentPos()
            suspend fun rollback() {
                runCatching { listState.scrollToItem(restore.index, restore.offsetPx) }
                withFrameNanos { }
            }
            try {
                withTimeoutOrNull(EXPAND_ANCHOR_SETTLE_TIMEOUT_MS) {
                    snapshotFlow { listState.isScrollInProgress }.first { !it }
                }
                val h0 = reasoningHeight[key]
                val before = reasoningTopY[key]
                apply()
                if (h0 == null || before == null) return@launch
                val h1 = withTimeoutOrNull(EXPAND_ANCHOR_MEASURE_TIMEOUT_MS) {
                    snapshotFlow { reasoningHeight[key] }.first { it != null && it != h0 }
                } ?: return@launch
                val after = reasoningTopY[key] ?: return@launch
                val growth = (h1 - h0).toFloat()
                val plan = when (val p = expandCompensation(growth, expandCompensationPx(before, after))) {
                    is ExpandCompensation.Scroll -> p.px
                    ExpandCompensation.None -> return@launch
                    ExpandCompensation.Rollback -> {
                        rollback()
                        return@launch
                    }
                }
                // 同 toggleGroup：A10 保留 1px 方向探针（见上）；requestScrollToItem 不能替代方向判定。
                runCatching { listState.scrollBy(1f) }
                withFrameNanos { }
                val probed = reasoningTopY[key] ?: return@launch
                when (probeCompensation(probed - after)) {
                    ProbeOutcome.Stuck -> {
                        rollback()
                        return@launch
                    }
                    is ProbeOutcome.Usable -> Unit
                }
                runCatching { listState.scrollBy(compensationScrollPx(plan, probed - after)) }
                withFrameNanos { }
                val remaining = expandCompensationPx(before, reasoningTopY[key] ?: return@launch)
                when (val c = convergeCompensation(remaining, growth)) {
                    ConvergeOutcome.Settled -> Unit
                    is ConvergeOutcome.Scroll -> {
                        runCatching { listState.scrollBy(c.px) }
                        withFrameNanos { }
                        val residual = expandCompensationPx(before, reasoningTopY[key] ?: return@launch)
                        if (secondCompensationOutcome(c.px, residual) == SecondOutcome.Rollback) rollback()
                    }
                }
                withFrameNanos { }
            } finally {
                if (expandJob.value === job) expanding.value = false
            }
        }
        expandJob.value = job
    }
    /**
     * 「收起全部过程 / 展开全部过程」（意图 I-4）切换后的**一次性重算 + 回锚**（`INTENT.md` §2 R4）。
     *
     * 一次切换会让本会话**所有**过程组同时变高/变矮，逐组 `toggleGroup` 补偿会互相打架 ⇒ 再接一次
     * 既有的回锚通道：先取消在途的逐组补偿（`expandJob`），用纯函数 [processFoldOpenStates] 重算
     * 全部过程组展开态（`foldedAll` 最高优先级，流式新组继承折叠）；高度**真变了**才覆盖
     * `expanding=true` 并等组体高度落定后一次性 `scrollToItem(原 index, 原 offset)`（不 animate）。
     * 不让列表自己决定落点（R4）。
     */
    var appliedFoldTick by remember(st.currentId) { mutableStateOf(st.processFoldTick) }
    fun applyProcessFold(folded: Boolean) {
        expandJob.value?.cancel()
        val groups = display.filterIsInstance<DisplayItem.Process>().map { it.group }
        if (groups.isEmpty()) return
        val before = processFoldOpenStates(groups, expandedGroups, collapsedTurns, !folded)
        val after = processFoldOpenStates(groups, expandedGroups, collapsedTurns, folded)
        if (before == after) return
        val restore = currentPos()
        val heightBefore = groups.sumOf { groupHeight[it.key] ?: 0 }
        var job: Job? = null
        job = scope.launch {
            expanding.value = true
            try {
                // 折叠/展开走 fade 动画：等组体高度真的变化（同 toggleGroup 的 MEASURE 口径），
                // 否则回锚会落在动画收完之前那一帧的旧位置上。
                withTimeoutOrNull(EXPAND_ANCHOR_MEASURE_TIMEOUT_MS) {
                    snapshotFlow { groups.sumOf { groupHeight[it.key] ?: 0 } }.first { it != heightBefore }
                }
                withFrameNanos { }
                runCatching { listState.scrollToItem(restore.index, restore.offsetPx) }
                withFrameNanos { }
            } finally {
                if (expandJob.value === job) expanding.value = false
            }
        }
        expandJob.value = job
    }
    // 每次切换 I-4 偏好 tick +1 ⇒ 触发上面的重算 + 回锚（首次组合不触发：appliedFoldTick 初始化为当前值）。
    LaunchedEffect(st.processFoldTick) {
        if (st.processFoldTick == appliedFoldTick) return@LaunchedEffect
        appliedFoldTick = st.processFoldTick
        applyProcessFold(processFolded)
    }
    // 「收起本轮」（client-intent-r1 I-5）：本轮 = 最后一条 turn。可见性只看「本轮还有没有展开态的过程组」，
    // **不看** streaming —— 运行中也能收（收完后续新工具按 ProcessExpand 的「本轮已折叠」继承，不会自己弹开）。
    val currentTurnKey = remember(st.messages) { buildTurns(st.messages).lastOrNull()?.first }
    val runGroups = remember(display, currentTurnKey) {
        val turnKey = currentTurnKey
        if (turnKey == null) emptyList()
        else display.filterIsInstance<DisplayItem.Process>().map { it.group }.filter { it.turnKey == turnKey }
    }
    // 本轮在列表里的 index 区间（**只用 index 口径**，不估高度）：reverseLayout 下列表第 0 项是最新，
    // 所以本轮**底部/最新**端 = 该轮最小 index，**顶部/最旧**端 = 最大 index。
    val runRange = remember(reversed, currentTurnKey) {
        val turnKey = currentTurnKey
        fun turnKeyOf(item: DisplayItem): Long? = when (item) {
            is DisplayItem.Single -> turnKeyByMsg[item.msg.key]
            is DisplayItem.Process -> item.group.turnKey
        }
        val hits = if (turnKey == null) emptyList() else reversed.indices.filter { turnKeyOf(reversed[it]) == turnKey }
        if (hits.isEmpty()) null else hits.first() to hits.last()
    }
    // 本轮展开态过程组的 key 集合（用户 2026-12-18：pill 只在视野落在某个**展开组的中部**时出现）。
    val expandedRunGroupKeys: Set<Long> = if (currentTurnKey == null) emptySet() else runGroups
        .filter { runGroup ->
            resolveGroupExpanded(
                override = expandedGroups[runGroup.key],
                turnCollapsed = collapsedTurns[currentTurnKey] == true,
                active = runGroup.active,
                foldedAll = processFolded,
            )
        }
        .map { it.key }
        .toSet()
    val expandedRunGroupKeysState = rememberUpdatedState(expandedRunGroupKeys)
    val viewportInProcessMiddle by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            viewportInExpandedProcessMiddle(
                expandedKeys = expandedRunGroupKeysState.value,
                visible = info.visibleItemsInfo.mapNotNull { vi ->
                    val spanKey = vi.key as? Long ?: return@mapNotNull null
                    VisibleItemSpan(spanKey, vi.offset, vi.size)
                },
                viewportStartOffset = info.viewportStartOffset,
                viewportEndOffset = info.viewportEndOffset,
            )
        }
    }
    val showCollapseRun = collapseRunVisibility(
        turnHasExpandedGroup = expandedRunGroupKeys.isNotEmpty(),
        viewportInProcessMiddle = viewportInProcessMiddle,
    )
    // 跳转双键显隐（android-jump-refresh-r1 F3 + 2026-12-18 方向口径）：direction = 最近一次真实滚动方向。
    val jumpVisibility = jumpControlsVisibility(
        following = followingUi,
        atBottom = atBottom,
        direction = jumpDirection,
    )
    // 消息区 = 列表 + 右侧进度条 + 顶部/底部/左侧浮动 pill 叠层（chat-scroll-r1 S1 / jump-refresh-r1）：
    // 两个跳转 pill 都是 Box 叠层子项（行容器零高），列表不动，右侧 18dp 竖条接手势，正文不被挤占。
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // S5（chat-scroll-r1）用户滚动手势意图（client-audit 20261224 A2）：用 LazyListState 自带的
            // interactionSource 拖动态（框架手势语义），不再用原始 pointerInput 自己判 touchSlop。
            // 手势一开始（内容还没加载完/根本不可滚时位置快照看不出来）就先关闸；点击不是滚动意图。
            val listDragged by listState.interactionSource.collectIsDraggedAsState()
            LaunchedEffect(listDragged) {
                if (!listDragged) return@LaunchedEffect
                // 新触摸接管（mobile-r15 AD3）：正在跑的展开补偿必须立刻作废，
                // 不许补偿自己发的 `scrollBy` 与用户手势抢这个列表。
                expandJob.value?.cancel()
                gate.onUserScroll(currentPos(), movedTowardsNew = false)
                followingUi = gate.following
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize(),
                reverseLayout = true,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 56.dp, bottom = 56.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(reversed, key = { it.key }) { item ->
                    val turnKey = turnKeyByMsg[when (item) {
                        is DisplayItem.Single -> item.msg.key
                        // 组 key 是负数命名空间（见 ProcessGroup.key），轮 key 单独带在 group 上
                        is DisplayItem.Process -> item.group.turnKey
                    }]
                    val onSelectTurn: (() -> Unit)? = when {
                        turnKey == null -> null
                        st.turnSelection -> ({ vm.toggleTurnSelection(turnKey) })
                        else -> ({ vm.startTurnSelection(turnKey) })
                    }
                    when (item) {
                        is DisplayItem.Single -> {
                            val collapseKey = collapseKeyOf(item.msg)
                            val longUserText = item.msg.text.trim().length > USER_BUBBLE_COLLAPSE_CHARS
                            MessageItem(
                                item.msg,
                                draftFlow = vm.draft,
                                speaking = st.speakingKey == item.msg.key,
                                canFork = st.currentId != null && !st.streaming,
                                selected = turnKey != null && turnKey in st.selectedTurnKeys,
                                // B-28（U4=A）：折叠判据只认 pure MessageMenu.kt#userBubbleCollapsed
                                // （多选态禁用；短文本不折叠）。
                                collapsed = userBubbleCollapsed(
                                    collapseKey,
                                    st.collapsedUserKeys,
                                    st.turnSelection,
                                    longUserText,
                                ),
                                onToggleCollapse = if (st.turnSelection || !longUserText) null else ({
                                    vm.toggleUserCollapse(collapseKey)
                                }),
                                onSelectTurn = onSelectTurn,
                                onShareTurn = if (turnKey != null) ({ vm.shareTurn(turnKey) }) else null,
                                onSpeak = { vm.speakMessage(item.msg) },
                                onFork = { vm.forkFromMessage(item.msg) },
                                onUsage = { vm.showUsage() },
                                tail = tailsByMsg[item.msg.key],
                                contextWindow = contextWindow,
                                onEditTurnUser = { text, atts -> vm.editAndResend(tailsByMsg[item.msg.key]?.rollbackEntryId, text, atts) },
                                editing = st.editingMessageKey == item.msg.key,
                                onStartEdit = { vm.startEditMessage(item.msg) },
                                onRewindHere = { vm.startRewindHere(item.msg) },
                                onCancelEdit = { vm.cancelEditMessage() },
                                onSubmitEdit = { text, atts -> vm.editAndResend(item.msg.entryId, text, atts) },
                                editDraft = st.editDraft,
                                rewindEditDraft = st.rewindEditDraft,
                                onEditDraftChange = { text, atts -> vm.setEditDraftDraft("message-edit", text, atts) },
                                onStartRewindEdit = {
                                    val tail = tailsByMsg[item.msg.key]
                                    val target = tail?.rollbackEntryId
                                    val user = tail?.userMsg
                                    if (target != null && user != null) vm.openRewindEditDraft(target, user.text, user.attachments)
                                },
                                onRewindDraftChange = { text, atts -> vm.setEditDraftDraft("rewind-edit", text, atts) },
                                onCancelRewindEdit = { vm.cancelRewindEditDraft() },
                                onOpenFile = { vm.openFileSheet(it) },
                            )
                        }
                        is DisplayItem.Process -> {
                            val override = expandedGroups[item.group.key]
                            val turnCollapsed = collapsedTurns[item.group.turnKey] == true
                            val expandedNow = resolveGroupExpanded(override, turnCollapsed, item.group.active, processFolded)
                            ProcessItem(
                                group = item.group,
                                expandOverride = override,
                                turnCollapsed = turnCollapsed,
                                foldedAll = processFolded,
                                onToggleGroup = { key -> toggleGroup(item.group.turnKey, key, expandedNow) },
                                onAutoExpand = autoExpandedOnce,
                                onHeaderTop = { y -> headerTopY[item.group.key] = y },
                                onGroupHeight = { h -> groupHeight[item.group.key] = h },
                                onToggleReasoning = { msgKey, apply -> toggleReasoning(msgKey, apply) },
                                onReasoningGeometry = { msgKey, topY, height ->
                                    reasoningTopY[msgKey] = topY
                                    reasoningHeight[msgKey] = height
                                },
                                draftFlow = vm.draft,
                                onExpand = { vm.toggleExpand(it) },
                                onOpenFile = { vm.openFileSheet(it) },
                                // rewind-entry（N6 扩展）：过程块长按「回到此处」（msg 已带锚定 entryId；缺时诚实提示）。
                                onRewindHere = { msg -> vm.startRewindHere(msg) },
                            )
                        }
                    }
                }
                // 懒加载：首屏只拉最近 HISTORY_PAGE 条，尾部（视觉上在顶部，因为 reverseLayout）给「加载更早」。
                // key 用 more- 前缀（check-lazy-keys.sh 白名单）；全量替换后旧条目 key 不变，滚动位置不跳。
                // P1-4：这段历史来自本地缓存（网络还没回来）——必须让用户看见，否则分不清缓存还是最新。
                // key 带 more- 前缀（check-lazy-keys 白名单），和「加载更早」同属列表尾部的辅助行。
                if (st.historyFromCache) {
                    item(key = "more-cache-hint") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                            Text(t("ui.localCacheRefreshing"), fontSize = 11.sp, color = LocalPiColors.current.secondary)
                        }
                    }
                }
                if (st.historyTruncated) {
                    item(key = "more-history") {
                        // 高度**固定**：两种状态（按钮 / 转圈）换高会把可见内容挤一下（真机 B2 实测 106px），
                        // 那就是「往上翻不均匀」的一半。40dp ≈ 按钮原本占的高度。
                        Box(
                            Modifier.fillMaxWidth().height(40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (st.loadingMoreHistory) {
                                CircularProgressIndicator(Modifier.size(16.dp), color = LocalPiColors.current.primary, strokeWidth = 2.dp)
                            } else {
                                TextButton(onClick = {
                                    recordPagingAnchor()
                                    vm.loadEarlier()
                                }) {
                                    Text(t("ui.loadEarlierMessages"), fontSize = 13.sp, color = LocalPiColors.current.primary)
                                }
                            }
                        }
                    }
                }
            }
            ChatScrollBar(
                listState = listState,
                items = reversed,
                // 刻度 = 会话**全局**检查点（服务端 `/marks`，PLAN r5 §0.1）；空 = 降级到已加载区刻度。
                marks = st.marks,
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxSize(),
                activeState = barActive,
                // 展开补偿期间的高度是跳变中间帧：进度条采样等它结束那一帧再落账（mobile-r15 #1）。
                expandingState = expanding,
                // seek 是**用户主动**（手势拖到哪个刻度），必须当场关跟随闸：否则 `following` 仍是 true，
                // 下一条流式 delta 会把他从历史里拽回底部（AUDIT A8/S9）。seek 本身以及抬手后 300ms
                // （`SCROLL_BAR_ACTIVE_HOLD_MS`）都在 `barActive` 里，锚点循环不会拿 Restore 抢跑。
                onSeek = { idx ->
                    gate.onUserScroll(ScrollPos(idx, 0), movedTowardsNew = idx == 0)
                    followingUi = gate.following
                    jumpDirection = JumpDirection.None
                },
                // 拖到**还没加载**的刻度：按位置拉 `history?around=<entryId>`（PLAN §0.1 的「必须能触发懒加载」）。
                onLoadAround = { entryId -> vm.loadAround(entryId) },
            )
            // intent:I-1
            // 「↑ 最早」= 消息区顶部居中**浮动 pill**（client-intent-r1 I-1；真悬浮 R3′ 四条）：
            // 零高叠层（Box 子项，不再占列表上方空间）、外框不 fillMaxWidth（只有胶囊吃事件）、
            // 列表 contentPadding top/bottom ≥ 56dp 让正文滚出胶囊、显隐由 jumpControlsVisibility 裁决。
            if (jumpVisibility.showOldest) {
                val overGate = st.oldestOverGateNote
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = LocalPiColors.current.surfaceVariant,
                ) {
                    TextButton(
                        onClick = { vm.loadOldest() },
                        enabled = !st.loadingOldest && !st.loadingMoreHistory && overGate == null,
                        // web 的 `title` 在 Android 上落到无障碍描述：长按/读屏能读到为什么置灰。
                        modifier = Modifier.semantics {
                            contentDescription = overGate ?: Strings.t("ui.jumpOldest")
                        },
                    ) {
                        if (st.loadingOldest) {
                            CircularProgressIndicator(
                                Modifier.size(14.dp),
                                color = LocalPiColors.current.primary,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Text(
                                if (overGate != null) t("ui.jumpOldestTooLong") else t("ui.jumpOldestShort"),
                                fontSize = 12.sp,
                                color = if (overGate != null) LocalPiColors.current.outline else LocalPiColors.current.primary,
                            )
                        }
                    }
                }
            }
            // intent:I-2
            // 「↓ 最新」= 消息区底部居中**浮动 pill**（client-intent-r1 I-2；真悬浮 R3′ 四条同 I-1）：
            // 点击 = 重开跟随闸（贴底 + movedTowardsNew=true）并一次性 scrollToItem(0, 0)；
            // jumping 期间锚点循环不 Restore（与 scrollToOldest 同口径）。
            if (jumpVisibility.showLatest) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = LocalPiColors.current.surfaceVariant,
                ) {
                    TextButton(
                        onClick = {
                            gate.onUserScroll(ScrollPos(0, 0), movedTowardsNew = true)
                            followingUi = gate.following
                            jumpDirection = JumpDirection.None
                            jumping = true
                            scope.launch {
                                try {
                                    runCatching { listState.scrollToItem(0, 0) }
                                    delay(SCROLL_BAR_ACTIVE_HOLD_MS)
                                } finally {
                                    jumping = false
                                }
                            }
                        },
                        modifier = Modifier.semantics { contentDescription = Strings.t("subagent.jumpLatestAria") },
                    ) {
                        Text(t("subagent.jumpLatest"), fontSize = 12.sp, color = LocalPiColors.current.primary)
                    }
                }
            }
            // intent:I-5
            // 「收起本轮」= left × center 浮动 pill（mobile-ux-r1 契约 B / client-intent-r1 I-5；
            // 与 I-1 顶部 / I-2 底部浮动 pill、右侧进度条都不同槽 ⇒ R2 独占）：
            // 用户读到本轮**中间**时不必先翻到本轮两端。动作**原子三步**（INTENT.md §3.2）：
            //   ① 取消在途的逐组补偿（整轮重排下逐组补偿无意义）；② 本轮**所有**过程组写折叠（复用
            //   toggleGroup 的同一张表 expandedGroups + collapsedTurns ⇒ ProcessExpand 不会重开）；
            //   ③ 一次性回锚（collapseRunLanding 只吃 index → scrollToItem，不 animate）。
            if (showCollapseRun) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 12.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = LocalPiColors.current.surfaceVariant,
                ) {
                    TextButton(
                        onClick = {
                            expandJob.value?.cancel()
                            val turnKey = currentTurnKey ?: return@TextButton
                            collapsedTurns[turnKey] = true
                            runGroups.forEach { expandedGroups[it.key] = false }
                            val range = runRange ?: return@TextButton
                            val target = collapseRunLanding(
                                turnFirstIndex = range.first,
                                turnLastIndex = range.second,
                                firstVisibleIndex = listState.firstVisibleItemIndex,
                                visibleItemCount = listState.layoutInfo.visibleItemsInfo.size,
                            ) ?: return@TextButton
                            scope.launch { runCatching { listState.scrollToItem(target, 0) } }
                        },
                        modifier = Modifier.semantics { contentDescription = Strings.t("ui.collapseRunProcess") },
                    ) {
                        Text(t("ui.collapseRun"), fontSize = 12.sp, color = LocalPiColors.current.primary)
                    }
                }
            }
        }
    }
}

/**
 * user 气泡的折叠键（PLAN ui-r11 E1）：优先 `entryId`（重新拉历史/重连后消息 key 会变），
 * 老会话的 live 消息没有 entryId 时退回本会话内唯一的消息 key（字符串形式）。
 */
internal fun collapseKeyOf(msg: ChatMessage): String =
    msg.entryId?.trim()?.takeIf { it.isNotEmpty() } ?: msg.key.toString()

/**
 * 插件注入消息（`【pi:<source>[:<kind>]】`）的系统提示行（PLAN r6-compat §6 第 5 条）。
 * 一行灰底只露标签名，点一下展开正文（默认收起：交接 kickoff 的整段 brief 会像用户发言一样占屏）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NotifyTagRow(tag: NotifyTag, msgKey: Long, onRewindHere: (() -> Unit)? = null) {
    val c = LocalPiColors.current
    var expanded by remember(msgKey) { mutableStateOf(false) }
    // rewind-entry（N6 扩展）：已进入对话的系统通知（`【pi:…】` 注入 user 消息）也能长按「回到此处」——
    // landing=before（leaf 回 parentId）由 pi 原生 `resolveTreeNavigationTarget` 在服务端 `/tree` 决定；
    // 缺 entryId（旧会话 / 流式中尚未落盘的 live 行）点了走 `rewind.confirmNoEntry` 诚实提示。
    var menuOpen by remember(msgKey) { mutableStateOf(false) }
    val press = remember(msgKey) { PressPointTracker() }
    Box {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(c.surfaceVariant)
                // 长按触控面 ≥40dp（与 X1/X33 阈值 400ms 同一口径）；单击仍是开合正文。
                .heightIn(min = TOUCH_TARGET_MIN_DP.dp)
                .trackPressPoint(press)
                .combinedClickable(
                    onClick = { expanded = !expanded },
                    onLongClick = { if (onRewindHere != null) menuOpen = true },
                )
                .semantics { contentDescription = Strings.t("rewind.menuHereAria") }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("ui.systemPrompt"), fontSize = 11.sp, fontWeight = FontWeight.Medium, color = c.secondary)
                Spacer(Modifier.width(6.dp))
                Text(
                    tag.label,
                    fontSize = 10.sp,
                    color = c.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (tag.body.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(if (expanded) t("subagent.collapse") else t("subagent.expand"), fontSize = 10.sp, color = c.secondary, maxLines = 1)
                }
            }
            if (expanded && tag.body.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(tag.body, fontSize = 12.sp, lineHeight = 18.sp, color = c.onBackground)
            }
        }
        if (menuOpen) {
            RewindHereMenu(anchor = press.lastPress, onDismiss = { menuOpen = false }) {
                onRewindHere?.invoke()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageItem(
    msg: ChatMessage,
    draftFlow: StateFlow<StreamDraft?>,
    speaking: Boolean,
    canFork: Boolean,
    selected: Boolean = false,
    collapsed: Boolean = false,
    onToggleCollapse: (() -> Unit)? = null,
    onSelectTurn: (() -> Unit)? = null,
    onShareTurn: (() -> Unit)? = null,
    onSpeak: () -> Unit,
    onFork: () -> Unit,
    onUsage: () -> Unit,
    /** 本轮尾部信息（mobile-r12 F1）：非 null 且已落定时，正文下方自动挂一行快捷操作键。 */
    tail: TurnTail? = null,
    /** 本轮上下文窗口（mobile-r14 #7）：用量行 `本轮上下文 10.0k/200.0k` 的分母；0 = 未知。 */
    contextWindow: Long = 0L,
    /** 「回滚编辑」提交：按该轮 user 消息的 entryId 同会话回滚（`/tree`）并重发（文本 + 编辑器里保留的附件）。 */
    onEditTurnUser: (String, List<MessageAttachment>) -> Unit = { _, _ -> },
    editing: Boolean = false,
    onStartEdit: () -> Unit = {},
    /** rewind-any-point-r1（N6）：长按菜单「回退到此处」直达确认（assistant 行用；旧 `rewind` 语义不变）。 */
    onRewindHere: (() -> Unit)? = null,
    onCancelEdit: () -> Unit = {},
    onSubmitEdit: (String, List<MessageAttachment>) -> Unit = { _, _ -> },
    /** 行内编辑（message-edit）/ 回滚重编（rewind-edit）的草稿预填（来自 draftEdits）。 */
    editDraft: EditDraftUi? = null,
    rewindEditDraft: EditDraftUi? = null,
    onEditDraftChange: (String, List<MessageAttachment>) -> Unit = { _, _ -> },
    onStartRewindEdit: () -> Unit = {},
    onRewindDraftChange: (String, List<MessageAttachment>) -> Unit = { _, _ -> },
    onCancelRewindEdit: () -> Unit = {},
    /** 正文里认出的文件引用被点击（PLAN file-download-r1 §2.3）→ 打开下载面板。 */
    onOpenFile: (FileRef) -> Unit = {},
) {
    androidx.compose.runtime.SideEffect { if (msg.streaming) Recomp.onItem() }
    val c = LocalPiColors.current
    val context = LocalContext.current
    // 「回滚编辑」的编辑器开关（只对 answered 轮有意义，状态按消息 key 重建）。
    var rollbackOpen by remember(msg.key) { mutableStateOf(false) }
    // 只有正在流式的那条气泡订阅草稿 flow；其他气泡不读它，delta 不会触发它们重组。
    val streamDraft by if (msg.role == "assistant" && msg.streaming) {
        draftFlow.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf<StreamDraft?>(null) }
    }
    val view = if (streamDraft?.key == msg.key) {
        msg.copy(text = streamDraft!!.text, reasoning = streamDraft!!.reasoning)
    } else msg
    // 附件预览/打开的统一入口（dispatch-r13 A-ATT）：输入区、已发送气泡、回滚编辑框共用同一去向判据
    // [messageAttachmentTap]；页内能看的图片走全屏查看器，其余走下载/保存面板或本地打开，绝不点击无反应。
    var viewerTarget by remember(msg.key) { mutableStateOf<MessageAttachment?>(null) }
    fun openSentAttachment(att: MessageAttachment) {
        when (messageAttachmentTap(att)) {
            AttachmentTapAction.PREVIEW_IMAGE -> viewerTarget = att
            AttachmentTapAction.DOWNLOAD_SHEET -> att.hubPath?.takeIf { it.isNotBlank() }?.let { path ->
                onOpenFile(FileRef(raw = path, path = path, name = att.name))
            }
            AttachmentTapAction.OPEN_LOCAL -> {
                val uri = att.uri
                if (uri == null || !openLocalAttachment(context, uri)) {
                    Toast.makeText(context, Strings.t("ui.attachmentExpiredDetail", "name" to att.name), Toast.LENGTH_SHORT).show()
                }
            }
            AttachmentTapAction.EXPIRED ->
                Toast.makeText(context, Strings.t("ui.attachmentExpiredDetail", "name" to att.name), Toast.LENGTH_SHORT).show()
        }
    }
    when (msg.role) {
        "user" -> {
            // pi-plugins 注入的消息以 `【pi:<source>[:<kind>]】` 开头（语法冻结，PLAN r6-compat §6 第 5 条）：
            // 它不是用户手敲的发言：渲染成可折叠的系统提示行，不按普通 user 气泡排。
            val notifyTag = notifyTagOf(msg.text)
            if (notifyTag != null) {
                NotifyTagRow(tag = notifyTag, msgKey = msg.key, onRewindHere = onRewindHere)
                return
            }
            val maxWidth = (LocalConfiguration.current.screenWidthDp * 0.8f).dp
            var menuOpen by remember(msg.key) { mutableStateOf(false) }
            var selectOpen by remember(msg.key) { mutableStateOf(false) }
            var shareCardText by remember(msg.key) { mutableStateOf<String?>(null) }
            val press = remember(msg.key) { PressPointTracker() }
            val images = msg.attachments.filter { it.isImage }
            val docs = msg.attachments.filterNot { it.isImage }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box {
                    // 「编辑并发送」（r11 F1 / N5）：气泡原地换成多行编辑器，提交 = 在这条 entryId 上
                    // 同会话 `/tree <entryId>` 回滚换叶后重发（只对带 entryId 的 user 消息开放，不 fork）。
                    if (editing) {
                        val currentEdit = editDraft?.takeIf { it.kind == "message-edit" && it.targetId == msg.entryId }
                        // 回滚/行内编辑与正常输入区共用附件卡片口径（可点预览/下载、可移除）。
                        if (currentEdit != null) {
                            MessageEditBox(
                                text = currentEdit.text,
                                attachments = currentEdit.attachments,
                                notice = currentEdit.notice,
                                onOpenAttachment = { openSentAttachment(it) },
                                onChange = onEditDraftChange,
                                onSubmit = onSubmitEdit,
                                onCancel = onCancelEdit,
                            )
                        } else MessageEditBox(
                            text = msg.text,
                            attachments = msg.attachments,
                            onOpenAttachment = { openSentAttachment(it) },
                            onChange = onEditDraftChange,
                            onSubmit = onSubmitEdit,
                            onCancel = onCancelEdit,
                        )
                    } else Surface(
                        color = c.userBubble,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .widthIn(max = maxWidth)
                            .then(if (selected) Modifier.border(2.dp, c.primary, RoundedCornerShape(18.dp)) else Modifier)
                            // 长按 400ms（平台默认，与参考 App 一致）开锚定触点的上下文菜单（A1-a）；
                            // r11 E1：单击 = 折叠/展开这条自己发的内容（轮次多选时 onToggleCollapse 为 null，
                            // 单击回到「什么都不做」，不抢多选手势）。内联选择态（B-37）禁用长按菜单，
                            // 让 SelectionContainer 接管长按/拖动选区。
                            .then(
                                if (selectOpen) Modifier
                                else Modifier.trackPressPoint(press).combinedClickable(
                                    onClick = { onToggleCollapse?.invoke() },
                                    onLongClick = { menuOpen = true },
                                )
                            ),
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            // 已发图片：缩略图行（点了全屏可缩放查看）——发完不再只剩文字（r13 #3）
                            if (images.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    images.forEach { att ->
                                        UserAttachmentThumb(att, size = 72) { openSentAttachment(att) }
                                    }
                                }
                                if (msg.text.isNotBlank()) Spacer(Modifier.height(8.dp))
                            }
                            if (selectOpen) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        t("message.selectText.hint"),
                                        fontSize = 11.sp,
                                        color = c.secondary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = { selectOpen = false }) {
                                        Text(t("common.close"), fontSize = 12.sp)
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.Top) {
                                if (msg.text.isNotBlank()) {
                                    val userTextContent: @Composable () -> Unit = {
                                        Text(
                                            msg.text,
                                            fontSize = 16.sp,
                                            lineHeight = 25.sp,
                                            color = c.userText,
                                            maxLines = if (collapsed && !selectOpen) 1 else Int.MAX_VALUE,
                                            overflow = if (collapsed && !selectOpen) TextOverflow.Ellipsis else TextOverflow.Clip,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                    }
                                    if (selectOpen) {
                                        InlineSelectableText(onShare = { shareCardText = it }, content = userTextContent)
                                    } else {
                                        userTextContent()
                                    }
                                }
                                // 折叠态行尾的「…」标记：告诉你这气泡是被自己收起的，再点就展开。
                                if (collapsed) {
                                    Spacer(Modifier.width(2.dp))
                                    Text("…", fontSize = 13.sp, color = c.secondary)
                                }
                                if (selected) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = t("ui.selected"),
                                        tint = c.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            // 已发文档：文件名 chip（点了走 hub 下载/打开链路，没有路径就用本地 uri）
                            if (docs.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                val docRefs = docs.map { it.asFileRef() }
                                FileChipRow(docRefs, onOpen = { ref ->
                                    val doc = docs.firstOrNull { it.asFileRef() == ref }
                                    if (doc == null) onOpenFile(ref) else openSentAttachment(doc)
                                })
                            }
                        }
                    }
                    if (menuOpen) {
                        ActionSheet(
                            anchor = press.lastPress,
                            title = null,
                            subtitle = null,
                            actions = messageSheetActions(
                                ids = messageMenuActions(
                                    role = "user",
                                    hasText = msg.text.isNotBlank(),
                                    hasUsage = false,
                                    canFork = canFork,
                                    canShare = onShareTurn != null,
                                    // 只有 user 且有 entryId 才给「编辑并发送」（R9：entryId 一到就可编辑/回退）；
                                    // 流式中按 D1 不再死拒：startEditMessage 先 abort 等 settled 再开编辑器
                                    canEditResend = msg.entryId != null,
                                    canSelectTurn = onSelectTurn != null,
                                ),
                                text = msg.text,
                                speaking = speaking,
                                onSpeak = onSpeak,
                                onRewind = onStartEdit,
                                onFork = onFork,
                                onUsage = onUsage,
                                onShareTurn = onShareTurn,
                                onEditResend = if (msg.entryId != null) onStartEdit else null,
                                onSelectTurn = onSelectTurn,
                                onSelectText = { selectOpen = true },
                            ),
                            onDismiss = { menuOpen = false },
                        )
                    }
                    shareCardText?.let { text ->
                        ShareCardDialog(text = text, onDismiss = { shareCardText = null })
                    }
                }
            }
        }

        "assistant" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var menuOpen by remember(msg.key) { mutableStateOf(false) }
            var selectOpen by remember(msg.key) { mutableStateOf(false) }
            var shareCardText by remember(msg.key) { mutableStateOf<String?>(null) }
            val press = remember(msg.key) { PressPointTracker() }
            // mobile-r12 F5（主选）：思考画在「过程」组里（`buildDisplayItems` 把带思考的 assistant 折进组），
            // 组外不再出现第二个折叠头 —— 这里只渲染正文。
            if (view.text.isNotBlank() || view.streaming || selected) {
                Box {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .then(if (selected) Modifier.border(2.dp, c.primary, RoundedCornerShape(12.dp)) else Modifier)
                            // 同用户气泡：单击无动作，长按出锚定触点的上下文菜单（A1-a）；内联选择态禁用长按菜单。
                            .then(
                                if (selectOpen) Modifier
                                else Modifier.trackPressPoint(press).combinedClickable(onClick = {}, onLongClick = { menuOpen = true })
                            )
                            .padding(if (selected) 10.dp else 0.dp)
                    ) {
                        if (selected) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Icon(
                                    Icons.Outlined.CheckCircle,
                                    contentDescription = t("ui.selected"),
                                    tint = c.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        if (selectOpen) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    t("message.selectText.hint"),
                                    fontSize = 11.sp,
                                    color = c.secondary,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { selectOpen = false }) {
                                    Text(t("common.close"), fontSize = 12.sp)
                                }
                            }
                        }
                        if (view.text.isNotBlank()) {
                            val mdContent: @Composable () -> Unit = {
                                MarkdownText(
                                    text = view.text,
                                    linkColor = c.primary,
                                    codeBg = c.codeBg,
                                    color = c.onBackground,
                                    streaming = view.streaming,
                                )
                            }
                            if (selectOpen) {
                                InlineSelectableText(onShare = { shareCardText = it }, content = mdContent)
                            } else {
                                mdContent()
                            }
                        } else if (view.streaming) {
                            TypingDots()
                        }
                        // 文件 chip（file-download-r1）：正文里的绝对路径 → 可点的下载入口。
                        // 流式中不抽（半截的路径会让 chip 一跳一跳）；定稿后一次算出。
                        if (!view.streaming && view.text.isNotBlank()) {
                            val refs = remember(view.text) { findFileRefs(view.text, null) }
                            if (refs.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                FileChipRow(refs, onOpen = onOpenFile)
                            }
                        }
                    }
                    if (menuOpen) {
                        ActionSheet(
                            anchor = press.lastPress,
                            title = null,
                            subtitle = null,
                            actions = messageSheetActions(
                                ids = messageMenuActions(
                                    role = "assistant",
                                    hasText = msg.text.isNotBlank(),
                                    hasUsage = msg.usage != null,
                                    canFork = canFork,
                                    canShare = onShareTurn != null,
                                    canEditResend = false,
                                    canSelectTurn = onSelectTurn != null,
                                ),
                                text = msg.text,
                                speaking = speaking,
                                onSpeak = onSpeak,
                                onRewind = ({
                                    if (tail?.rollbackEntryId != null) {
                                        onStartRewindEdit()
                                        rollbackOpen = true
                                    } else onStartEdit()
                                }),
                                onRewindHere = onRewindHere,
                                onFork = onFork,
                                onUsage = onUsage,
                                onShareTurn = onShareTurn,
                                onEditResend = null,
                                onSelectTurn = onSelectTurn,
                                onSelectText = { selectOpen = true },
                            ),
                            onDismiss = { menuOpen = false },
                        )
                    }
                    shareCardText?.let { text ->
                        ShareCardDialog(text = text, onDismiss = { shareCardText = null })
                    }
                }
            }
            // R5：意外终止/错误收尾条（在正文条件外；空正文的 error/aborted 也显示；纯文本，不渲染 HTML）。
            val termNotice = terminationNoticeText(view)
            if (termNotice != null) {
                Text(
                    termNotice,
                    fontSize = 12.sp,
                    color = if (terminationNoticeIsError(view)) c.danger else c.secondary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            // B-25：生成中只显示一个统一状态（ui.generating），不再按是否收到首个输出 / token 数分支。
            if (view.streaming) {
                val generating = generatingLabel(GeneratingLabelInput())
                Text(
                    Strings.t(generating.key),
                    fontSize = 11.sp,
                    color = c.secondary,
                )
            }
            // 常驻工具行只出现在「本轮回答末尾」（mobile-r12 F1）：四个图标 × N 条 = 噪音的旧问题
            // 靠「只挂最后一轮」回避；历史轮次仍可长按菜单，能力集合不变。
            if (!view.streaming && tail != null) {
                ReplyQuickActions(
                    usage = view.usage,
                    durationMs = view.durationMs,
                    contextWindow = contextWindow,
                    model = view.model ?: view.provider,
                    speaking = speaking,
                    onCopy = { copyToClipboard(context, view.text, Strings.t("common.copied")) },
                    onForward = onShareTurn,
                    onSpeak = onSpeak,
                    onUsage = onUsage,
                    onFork = onFork.takeIf { canFork },
                    onRollback = {
                        // 没有 entryId（老会话/服务端没给）就不弹编辑器：走已有的提示通道（同 startEditMessage 口径）
                        if (tail.rollbackEntryId != null) {
                            onStartRewindEdit()
                            rollbackOpen = true
                        } else onStartEdit()
                    },
                )
            }
            // 只保留一个非可点的「朗读中」提示，否则全局朗读在单条上无法停止。
            if (!view.streaming && speaking) {
                Text(t("ui.readingTapToStop"), fontSize = 11.sp, color = c.primary)
            }
            // 回滚编辑（mobile-r12 F1）：弹出的编辑器预填该轮 user 原文，提交 = 从那条 entryId 分叉并重发。
            if (rollbackOpen && tail != null && tail.userMsg != null) {
                val rewindDraft = rewindEditDraft?.takeIf {
                    it.kind == "rewind-edit" && it.targetId == tail.rollbackEntryId
                }
                if (rewindDraft != null) {
                    RollbackEditDialog(
                        text = rewindDraft.text,
                        attachments = rewindDraft.attachments,
                        notice = rewindDraft.notice,
                        onOpenAttachment = { openSentAttachment(it) },
                        onChange = onRewindDraftChange,
                        onSubmit = { text, atts ->
                            rollbackOpen = false
                            onEditTurnUser(text, atts)
                        },
                        onDismiss = {
                            rollbackOpen = false
                            onCancelRewindEdit()
                        },
                    )
                } else RollbackEditDialog(
                    text = tail.userMsg.text,
                    attachments = tail.userMsg.attachments,
                    onOpenAttachment = { openSentAttachment(it) },
                    onChange = onRewindDraftChange,
                    onSubmit = { text, atts ->
                        rollbackOpen = false
                        onEditTurnUser(text, atts)
                    },
                    onDismiss = {
                        rollbackOpen = false
                        onCancelRewindEdit()
                    },
                )
            }
        }

        "tool", "toolResult" -> Unit // 工具与工具输出已由 ProcessItem 统一折叠，不再单独成框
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
    // 全屏查看（r13 #3 / A-ATT）：双指缩放 + 单指平移 + 点空白关闭；图已失效时给提示不崩。
    viewerTarget?.let { target ->
        FullScreenImage(
            context = context,
            uri = target.uri,
            title = target.name,
            onDismiss = { viewerTarget = null },
            hubPath = target.hubPath,
        )
    }
}

/**
 * 「过程」块（参考 paseo）：把一次折叠前的思考 + 中间工具调用/输出收进**一个**可折叠标签，
 * 正文汇报留在标签外面。默认折叠；运行中（active）默认展开，实时输出与旧体验一致；
 * 用户手动点过之后以手动为准。
 *
 * 展开态**不在本组件里**（mobile-r15 #1）：由 `MessageList` 按会话持有 —— 滚出视口再回来不再
 * 重新折叠，且组头 / 思考正文 / 底部「收起过程」三处入口统一走 [onToggleGroup]。
 */
@Composable
private fun ProcessItem(
    group: ProcessGroup,
    /** 展开覆盖态；`null` = 跟默认（运行中展开、结束后折叠）。autoExpandedOnce 已由调用方写入。 */
    expandOverride: Boolean?,
    /** 本轮是否被用户手动折叠过（chat-scroll-r2 B1：按轮记，同轮新组 key 继承折叠）。 */
    turnCollapsed: Boolean,
    /** 会话级「收起全部过程」（意图 I-4）：最高优先级，压过单组 override / 自动展开，流式新组也继承。 */
    foldedAll: Boolean,
    onToggleGroup: (Long) -> Unit,
    /** autoExpandedOnce 语义：运行中自动展开过一次就不再自动折叠（状态已上提；按 group.key 限一次，用户手动优先）。 */
    onAutoExpand: (Long, Long) -> Unit,
    /** 组头上边缘在窗口里的 y：展开补偿的合法性判据（mobile-r15 §1.1）。 */
    onHeaderTop: (Float) -> Unit,
    /** 整个过程组容器（组头 + 组体）的高度：展开补偿的**期望值**（mobile-r15 AD3）。 */
    onGroupHeight: (Int) -> Unit,
    /** 只折叠/展开某段思考：由 MessageList 做思考行级回锚，不收起整组。 */
    onToggleReasoning: (Long, () -> Unit) -> Unit = { _, apply -> apply() },
    /** 思考行的窗口 top 与高度（toggleReasoning 的锚点真源）。 */
    onReasoningGeometry: (Long, Float, Int) -> Unit = { _, _, _ -> },
    draftFlow: StateFlow<StreamDraft?>,
    onExpand: (Long) -> Unit,
    /** 工具输出里的文件路径被点击（PLAN §2.3：「toolResult 卡下方一行小 chip」）。 */
    onOpenFile: (FileRef) -> Unit = {},
    /** rewind-entry（N6 扩展）：过程块（思考 / 工具调用 / 工具输出）长按「回到此处」——msg 已带锚定 entryId。 */
    onRewindHere: (ChatMessage) -> Unit = {},
) {
    val c = LocalPiColors.current
    // 运行中自动展开过就**不再**在结束时自动折叠：正读着的过程（思考/工具输出）整段消失会让
    // 阅读位置突然跳到别处。之后折不折只由用户点（组头 / 底部「收起过程」收起整组；
    // 思考标签行或正文只折叠当前这段思考，不收起整组）。
    LaunchedEffect(group.key, group.active) { if (group.active) onAutoExpand(group.turnKey, group.key) }
    val expanded = resolveGroupExpanded(expandOverride, turnCollapsed, group.active, foldedAll)
    val collapse: () -> Unit = { onToggleGroup(group.key) }
    // 只有正在流式的那条 assistant 读草稿 flow：其余行不订阅，token 不会触发整组重组。
    // 组头计数也要跟流式思考实时走（见 `liveProcessGroup`）：不订阅的话思考块结束前会少 1 轮。
    val liveReasoningKey = group.messages.lastOrNull { it.role == "assistant" && it.streaming }?.key
    val liveDraft by if (liveReasoningKey != null) {
        draftFlow.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf<StreamDraft?>(null) }
    }
    // 组头永远是计数文案（跨端 X7）：折叠/展开、运行中/定稿同一口径，差异只在箭头/转圈/展开。
    val headerLabel = processHeaderLabel(
        liveProcessGroup(group, liveDraft),
        userCollapsed = foldedAll || turnCollapsed || expandOverride == false,
    )
    Column(
        Modifier
            .fillMaxWidth()
            // 组体自身的高度增长 = 展开补偿的期望值（mobile-r15 AD3）：`reverseLayout` 下组头不动
            // 就是让条目底边下移 growth，所以「该补多少」有独立真源，不靠被钳位污染的组头位移。
            .onGloballyPositioned { onGroupHeight(it.size.height) },
    ) {
        // intent:I-3（组内 content 级折叠：组头箭头 + 组尾「收起过程」，两处同一动作）
        Surface(
            color = c.surfaceVariant.copy(alpha = SURFACE_TINT_ALPHA),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                // 组头 y 是展开锚点的实测值（mobile-r15 #1）：不猜 scrollBy 的方向，读真实位置。
                .onGloballyPositioned { onHeaderTop(it.positionInWindow().y) }
                .clickable { onToggleGroup(group.key) },
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (group.active) {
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
                )
                // thinking-status-r1 T2：箭头紧跟标签（4dp），不再被 weight 推到行尾。
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) t("subagent.process.collapse") else t("subagent.process.expand"),
                    tint = c.secondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        // 高度动画 → fade（mobile-r15 §1.1）：高度瞬时变化 ⇒ 一次跳变、一次组头补偿；
        // 逐帧补偿与 reverseLayout 的钳位冲突太多，而用户要的是「不移动」而不是「有动画」。
        AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
            // 组体：**无底色 + 左侧 2dp 竖线 + 缩进**，与「有底色 + 圆角的组头」形成父子层差
            //（v0.11.1 之前组体只是 4dp 缩进的裸 Column，跟组头看不出层级）。
            val lineColor = c.outline
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, top = 6.dp)
                    .drawBehind {
                        val w = 2.dp.toPx()
                        drawRect(
                            color = lineColor,
                            topLeft = Offset(-3.dp.toPx(), 0f),
                            size = androidx.compose.ui.geometry.Size(w, size.height),
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                group.messages.forEach { msg ->
                    when (msg.role) {
                        // 思考行（组内子行）：标签行与正文点都只折叠/展开**这段**思考，不收起整组。
                        // 正文非空的 assistant 在这里只贡献思考，正文在组外。
                        "assistant" -> if (msg.reasoning.isNotBlank()) {
                            // 思考块：entryId 就是所属 assistant message（「回到此处」landing=at）。
                            ProcessReasoning(
                                msg,
                                draftFlow = draftFlow,
                                live = msg.key == liveReasoningKey,
                                onToggleReasoning = { apply -> onToggleReasoning(msg.key, apply) },
                                onReasoningGeometry = { topY, height -> onReasoningGeometry(msg.key, topY, height) },
                                onRewindHere = { onRewindHere(msg) },
                            )
                        }
                        // 工具调用块：tool 行已由 `historyAssistantRows` 承接所属 assistant message 的 entryId。
                        "tool" -> ToolRow(msg, onExpand = { onExpand(msg.key) }, onRewindHere = { onRewindHere(msg) })
                        "toolResult" -> {
                            ToolResultRow(msg, onExpand = { onExpand(msg.key) }, onRewindHere = { onRewindHere(msg) })
                            val refs = remember(msg.text) { findFileRefs(msg.text, null) }
                            if (refs.isNotEmpty()) {
                                FileChipRow(refs, onOpen = onOpenFile)
                            }
                        }
                    }
                }
                // 底部再给一个收起入口：读到底就不用往回翻（这就是「必须翻回顶部」的修复）
                // intent:I-3
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = collapse)
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(t("subagent.process.collapse"), fontSize = 12.sp, color = c.secondary)
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Outlined.ExpandLess,
                        contentDescription = t("subagent.process.collapse"),
                        tint = c.secondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

/**
 * 过程组里的「思考」子行（mobile-r12 F5 主选）：组内**不再**是第二张同款折叠卡，而是
 * 无底色无圆角的纯文本块，但与工具行保持**同一视觉规格**（r13 B）：13dp 专属图标 + 8dp 左缩进 +
 * 12sp Medium 标签 + 右侧 11sp 度量 + 14dp 折叠箭头；展开正文再缩进一层到 20dp。
 *
 * 手势唯一化：
 * - 点标签行 = 只折叠/展开**这段**思考（长思考默认折 3 行，先给工具卡让位）
 * - 点正文   = 同样只折叠/展开这段思考（不再收起整组；整组收起仍走组头/底部「收起过程」）
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProcessReasoning(
    msg: ChatMessage,
    draftFlow: StateFlow<StreamDraft?>,
    live: Boolean,
    /** 只折叠/展开当前思考；由 MessageList 做行级回锚，避免长文本收缩把列表跳到会话顶部。 */
    onToggleReasoning: ((() -> Unit) -> Unit)? = null,
    /** 思考行在窗口中的 top 与高度（回锚真源）。 */
    onReasoningGeometry: (Float, Int) -> Unit = { _, _ -> },
    /** rewind-entry（N6 扩展）：思考块长按「回到此处」（无 entryId 时点了走 confirmNoEntry 诚实提示）。 */
    onRewindHere: (() -> Unit)? = null,
) {
    val c = LocalPiColors.current
    val draft by if (live) draftFlow.collectAsStateWithLifecycle() else remember { mutableStateOf<StreamDraft?>(null) }
    val text = if (live && draft?.key == msg.key && draft!!.reasoning.isNotBlank()) draft!!.reasoning else msg.reasoning
    // 短思考直接铺开（不多一次点击）；长思考默认折 3 行。流式中自动展开过就保持，
    // 免得写到一半整段收起把阅读位置顶飞（与 autoExpandedOnce 同口径）。
    var override by remember(msg.key) { mutableStateOf<Boolean?>(null) }
    var autoShownOnce by remember(msg.key) { mutableStateOf(live || text.length <= REASONING_COLLAPSE_CHARS) }
    LaunchedEffect(live) { if (live) autoShownOnce = true }
    val expanded = override ?: autoShownOnce
    val long = text.length > REASONING_COLLAPSE_CHARS
    val toggle: () -> Unit = {
        val apply = { override = !(override ?: autoShownOnce) }
        if (onToggleReasoning != null) onToggleReasoning(apply) else apply()
    }
    val startedAtMs = remember(msg.key) { System.currentTimeMillis() }
    val liveElapsedMs = rememberLiveElapsedMs(
        active = live && msg.durationMs == null,
        startedAtMs = startedAtMs,
    )
    val took = thinkingDurationLabel(msg.durationMs, liveElapsedMs)
    // rewind-entry（N6 扩展）：短按行为不变（标签行/正文都折叠当前思考），长按（400ms）弹「回到此处」。
    var menuOpen by remember(msg.key) { mutableStateOf(false) }
    var menuAnchor by remember(msg.key) { mutableStateOf(IntOffset.Zero) }
    val headerPress = remember(msg.key) { PressPointTracker() }
    val bodyPress = remember(msg.key) { PressPointTracker() }
    Column(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onReasoningGeometry(it.positionInWindow().y, it.size.height) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                // 长按触控面 ≥40dp（与 X1/X33 阈值 400ms 同一口径）。
                .heightIn(min = TOUCH_TARGET_MIN_DP.dp)
                .trackPressPoint(headerPress)
                .combinedClickable(
                    onClick = toggle,
                    onLongClick = {
                        if (onRewindHere != null) {
                            menuAnchor = headerPress.lastPress
                            menuOpen = true
                        }
                    },
                )
                .semantics { contentDescription = Strings.t("rewind.menuHereAria") }
                // r13 B：与工具行**同一视觉规格** —— 同款顶端淡分隔线、4dp 左缩进、13dp 专属图标、
                // 12sp Medium 标签、右侧 11sp 度量、14dp 折叠箭头。缩进收紧后正文更宽。
                .drawBehind {
                    drawRect(
                        color = c.outline.copy(alpha = 0.5f),
                        size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()),
                    )
                }
                .padding(start = 4.dp, end = 0.dp, top = 7.dp, bottom = 5.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Psychology,
                    contentDescription = null,
                    tint = c.secondary,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(t("ui.thinkingLabel"), fontSize = 12.sp, color = c.secondary, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(6.dp))
                // 度量：比标签淡一档 —— 与工具行右侧「完成 · 850ms」同一档 11sp；每条思考都显示用时
                Text(t("ui.charCount", "n" to text.length), fontSize = 11.sp, color = c.secondary.copy(alpha = CHILD_METRIC_ALPHA))
                if (took.isNotBlank()) {
                    Spacer(Modifier.width(4.dp))
                    Text("· $took", fontSize = 11.sp, color = c.secondary.copy(alpha = CHILD_METRIC_ALPHA))
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) t("ui.collapseThought") else t("ui.expandThought"),
                    tint = c.secondary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        if (expanded) {
            Text(
                text,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = c.secondary,
                maxLines = if (long && override == null) REASONING_COLLAPSED_LINES else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .trackPressPoint(bodyPress)
                    .combinedClickable(
                        onClick = toggle,
                        onLongClick = {
                            if (onRewindHere != null) {
                                menuAnchor = bodyPress.lastPress
                                menuOpen = true
                            }
                        },
                    )
                    // 与工具行展开内容**同一个文字起点**：工具行是 4dp 行缩进 + 10dp 内容缩进 = 14dp，
                    // 思考行没有外层行缩进，这里也给 14dp；左右收窄让长思考正文更宽。
                    .padding(start = 14.dp, end = 0.dp, top = 2.dp),
            )
            if (long && override == null) {
                TextButton(
                    onClick = toggle,
                    contentPadding = PaddingValues(start = 14.dp, top = 0.dp, bottom = 0.dp),
                ) {
                    Text(t("ui.fullText"), fontSize = 11.sp, color = c.primary)
                }
            }
        }
        if (menuOpen) {
            RewindHereMenu(anchor = menuAnchor, onDismiss = { menuOpen = false }) {
                onRewindHere?.invoke()
            }
        }
    }
}

/**
 * 消息气泡长按菜单的 [SheetAction] 列表（B-27 / U13=A）：项集/顺序只认 L1 纯函数
 * `MessageMenu.kt#messageMenuActions`（copy → speak → rewind → fork → usage → share → editAndSend →
 * selectTurn）；这里只把 id 映射到文案与回调。「选择文本」是端适配项（不在 L1 项表内，故不参与跨端夹具）。
 */
@Composable
private fun messageSheetActions(
    ids: List<String>,
    text: String,
    speaking: Boolean,
    onSpeak: () -> Unit,
    onRewind: (() -> Unit)?,
    /** rewind-any-point-r1（N6）：紧随旧 `rewind` 之后的「回退到此处」（assistant/中断/工具行）。 */
    onRewindHere: (() -> Unit)? = null,
    onFork: () -> Unit,
    onUsage: () -> Unit,
    onShareTurn: (() -> Unit)?,
    onEditResend: (() -> Unit)?,
    onSelectTurn: (() -> Unit)?,
    onSelectText: (() -> Unit)?,
): List<SheetAction> {
    val context = LocalContext.current
    val out = ArrayList<SheetAction>(ids.size + 1)
    ids.forEach { id ->
        when (id) {
            "copy" -> {
                out += SheetAction(t("subagent.copyAll")) {
                    copyToClipboard(context, text, Strings.t("common.copied"))
                }
                if (onSelectText != null) out += SheetAction(t("message.selectText")) { onSelectText() }
            }
            "speak" -> out += SheetAction(if (speaking) t("ui.stopReading") else t("ui.readAloud")) { onSpeak() }
            "rewind" -> onRewind?.let { cb -> out += SheetAction(t("ui.rollbackEdit")) { cb() } }
            "fork" -> out += SheetAction(t("ui.forkSession")) { onFork() }
            "usage" -> out += SheetAction(t("usage.title")) { onUsage() }
            "share" -> onShareTurn?.let { cb -> out += SheetAction(t("ui.shareTurn")) { cb() } }
            "editAndSend" -> onEditResend?.let { cb -> out += SheetAction(t("ui.editAndSend")) { cb() } }
            "selectTurn" -> onSelectTurn?.let { cb -> out += SheetAction(t("ui.selectTurn")) { cb() } }
        }
    }
    // rewind-any-point-r1（N6）：「回退到此处」不进 B-27 项表（跨端夹具冻结、spec lane 改表才动），
    // 作为端内直达项挂在表尾；旧 `rewind`（落本轮 user）语义不变。
    onRewindHere?.let { cb -> out += SheetAction(t("rewind.menuHere")) { cb() } }
    return out
}

/** 整个回答末尾的快捷操作行（mobile-r12 F1 / N5）：图标键 + 一行「符号 + 数字」本轮用量。
 * 图标而不是文字：参考 App（DeepSeek）就是这个密度；文案走 contentDescription，无障碍/自动化都能读。
 * 共享 5 键顺序 = TurnActions.kt#turnActionIconKeys（copy → speak → usage → fork → rewind），
 * 与网页 message-icons.js#TURN_ACTION_ICONS 同序同值；android 额外「转发」(Share) 是端适配。 */
@Composable
private fun ReplyQuickActions(
    usage: UsageInfo?,
    durationMs: Long?,
    contextWindow: Long = 0L,
    model: String? = null,
    speaking: Boolean,
    onCopy: () -> Unit,
    onForward: (() -> Unit)?,
    onSpeak: () -> Unit,
    onUsage: () -> Unit,
    onFork: (() -> Unit)?,
    onRollback: () -> Unit,
) {
    val c = LocalPiColors.current
    // B-24（U11=A）：字段表/格式只认 TurnActions.kt#turnUsageLine（model/duration/cacheHit/context/speed/cost）。
    val rows = remember(model, usage, durationMs, contextWindow) {
        turnUsageLine(model = model, usage = usage, durationMs = durationMs, contextWindow = contextWindow)
    }
    val modelPrefix = t("turn.model")
    val durationPrefix = t("turn.duration")
    val cacheHitPrefix = t("turn.cacheHit")
    val contextPrefix = t("turn.context")
    val speedPrefix = t("turn.speed")
    val costPrefix = t("turn.cost")
    val usageLine = rows.joinToString(" · ") { row ->
        val prefix = when (row.field) {
            "model" -> modelPrefix
            "duration" -> durationPrefix
            "cacheHit" -> cacheHitPrefix
            "context" -> contextPrefix
            "speed" -> speedPrefix
            "cost" -> costPrefix
            else -> row.field + " "
        }
        prefix + row.value
    }
    Column(Modifier.fillMaxWidth()) {
        if (usageLine.isNotBlank()) {
            // 服务端没给就不显示这一行（老 hub / 历史会话），不要用 0 占位假装有数。
            Text(usageLine, fontSize = 11.sp, color = c.secondary)
            Spacer(Modifier.height(2.dp))
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // N5 / X50：共享 5 键同序（copy → speak → usage → fork → rewind），icon 语义见
            // TurnActions.kt#turnActionIconKeys；android 额外「转发」是端适配（D-N5-1），排在共享键之后。
            QuickKey(Icons.Outlined.ContentCopy, t("common.copy"), onCopy)
            QuickKey(
                if (speaking) Icons.Outlined.Stop else Icons.Outlined.VolumeUp,
                if (speaking) t("ui.stopReading") else t("ui.readAloud"),
                onSpeak,
                active = speaking,
            )
            QuickKey(Icons.Outlined.QueryStats, t("usage.title"), onUsage)
            if (onFork != null) QuickKey(Icons.Outlined.CallSplit, t("ui.forkSession"), onFork)
            QuickKey(Icons.Outlined.Edit, t("ui.rollbackEdit"), onRollback)
            if (onForward != null) QuickKey(Icons.Outlined.Share, t("ui.forward"), onForward)
        }
    }
}

/** 单个快捷键（图标 + contentDescription）；朗读中时染主题色，点了就是停止。 */
@Composable
private fun QuickKey(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    active: Boolean = false,
) {
    val c = LocalPiColors.current
    Box(
        Modifier
            // B-34（U7=A）：触控下限 40dp（纯常量 TouchTargets.kt#TOUCH_TARGET_MIN_DP=40）。
            .size(TOUCH_TARGET_MIN_DP.dp)
            .clip(RoundedCornerShape(10.dp))
            .semantics { contentDescription = label }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (active) c.primary else c.secondary, modifier = Modifier.size(17.dp))
    }
}

/**
 * 「回滚编辑」对话框（mobile-r12 F1 + dispatch-r13 A-ATT）：预填该轮 user 原文与附件卡片；
 * 附件卡片与输入区共用 [AttachmentCard]（可点预览/下载、可移除），提交 = 按那条 entryId 同会话回滚后重发。
 */
@Composable
private fun RollbackEditDialog(
    text: String,
    attachments: List<MessageAttachment> = emptyList(),
    notice: String? = null,
    onOpenAttachment: (MessageAttachment) -> Unit = {},
    onChange: (String, List<MessageAttachment>) -> Unit = { _, _ -> },
    onSubmit: (String, List<MessageAttachment>) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    var value by remember(text) { mutableStateOf(text) }
    var kept by remember(attachments) { mutableStateOf(attachments) }
    var lastNotified by remember(text) { mutableStateOf(attachments) }
    LaunchedEffect(kept) {
        if (kept != lastNotified) {
            lastNotified = kept
            onChange(value, kept)
        }
    }
    val canSend = value.trim().isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("ui.rollbackTitle")) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    t("ui.rollbackNote"),
                    fontSize = 12.sp,
                    color = c.secondary,
                )
                if (notice != null) {
                    Text(t(notice), fontSize = 11.sp, color = c.primary)
                }
                if (kept.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        kept.forEach { att ->
                            AttachmentCard(
                                name = att.name,
                                uri = att.uri,
                                isImage = att.isImage,
                                onClick = { onOpenAttachment(att) },
                                onRemove = { kept = kept - att },
                                thumbSize = 36,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        onChange(it, kept)
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    minLines = 3,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(value, kept) }, enabled = canSend) {
                Text(t("common.send"), color = if (canSend) c.primary else c.outline)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t("common.cancel"), color = c.secondary) }
        },
    )
}

/**
 * 「编辑并发送」的内联编辑器（r11 F1 / N5）：预填原文、多行，发送 = 在这条 entryId 上同会话回滚（`/tree`）后重发。
 * 同一时刻只允许一条消息处于编辑态（`UiState.editingMessageKey`）；修改只存本地，不上传到当前会话。
 */
@Composable
private fun MessageEditBox(
    text: String,
    attachments: List<MessageAttachment> = emptyList(),
    notice: String? = null,
    onOpenAttachment: (MessageAttachment) -> Unit = {},
    onChange: (String, List<MessageAttachment>) -> Unit = { _, _ -> },
    onSubmit: (String, List<MessageAttachment>) -> Unit,
    onCancel: () -> Unit,
) {
    val c = LocalPiColors.current
    // 预填：来自 draftEdits 恢复（fresh/stale-source）或源消息原文；输入回写 VM draftEdits。
    var value by remember(text) { mutableStateOf(text) }
    var kept by remember(attachments) { mutableStateOf(attachments) }
    var lastNotified by remember(text) { mutableStateOf(attachments) }
    LaunchedEffect(kept) {
        if (kept != lastNotified) {
            lastNotified = kept
            onChange(value, kept)
        }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val canSend = value.trim().isNotBlank()
    Surface(
        color = c.surfaceVariant,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(t("ui.editAndSendNewBranch"), fontSize = 11.sp, color = c.secondary)
            if (notice != null) {
                Text(t(notice), fontSize = 11.sp, color = c.primary)
            }
            if (kept.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    kept.forEach { att ->
                        AttachmentCard(
                            name = att.name,
                            uri = att.uri,
                            isImage = att.isImage,
                            onClick = { onOpenAttachment(att) },
                            onRemove = { kept = kept - att },
                            thumbSize = 36,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            BasicTextField(
                value = value,
                onValueChange = {
                    value = it
                    onChange(it, kept)
                },
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, color = c.onBackground),
                cursorBrush = SolidColor(c.primary),
                maxLines = 10,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onCancel) { Text(t("common.cancel"), fontSize = 13.sp, color = c.secondary) }
                TextButton(onClick = { onSubmit(value, kept) }, enabled = canSend) {
                    Text(t("common.send"), fontSize = 13.sp, color = if (canSend) c.primary else c.outline)
                }
            }
        }
    }
}


/**
 * 「生成中」指示：三颗依次呼吸的圆点（A13：原静态 `Text("•••")` 换成 Compose 无限动画，
 * 走平台 `rememberInfiniteTransition`/`animateFloat`，不再是一帧不动的占位字符）。
 */
@Composable
private fun TypingDots() {
    val c = LocalPiColors.current
    val transition = rememberInfiniteTransition(label = "typingDots")
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 420, delayMillis = index * 140),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "typingDot$index",
            )
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.secondary.copy(alpha = alpha)))
        }
    }
}

/**
 * rewind-entry（N6 扩展）：过程块（思考 / 工具调用 / 工具输出）与系统通知的长按菜单。
 * 只一项「回退到此处」（冻结键 `rewind.menuHere`），点点走 [onRewindHere]（内部仍过纯判据 +
 * 二次确认 + 同会话 `/tree <entryId>`；缺 entryId 给 `rewind.confirmNoEntry` 诚实提示）。
 */
@Composable
private fun RewindHereMenu(anchor: IntOffset, onDismiss: () -> Unit, onRewindHere: () -> Unit) {
    ActionSheet(
        anchor = anchor,
        title = null,
        subtitle = null,
        actions = listOf(SheetAction(t("rewind.menuHere")) { onRewindHere() }),
        onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ToolRow(msg: ChatMessage, onExpand: () -> Unit, onRewindHere: (() -> Unit)? = null) {
    val c = LocalPiColors.current
    // rewind-entry（N6 扩展）：工具调用卡长按「回到此处」；msg.entryId = 所属 assistant message（toolCall 无独立 entry）。
    var menuOpen by remember(msg.key) { mutableStateOf(false) }
    val press = remember(msg.key) { PressPointTracker() }
    // 不再用 Surface 包一个个框：它们现在是同一个「过程」标签里的行（参考 paseo），
    // 每个框单独一张卡就是用户说的「一个个独立、不能折叠的框」。
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            // 长按触控面 ≥40dp（与 X1/X33 阈值 400ms 同一口径）；短按仍是展开/折叠参数与输出。
            .heightIn(min = TOUCH_TARGET_MIN_DP.dp)
            .trackPressPoint(press)
            .combinedClickable(
                onClick = { onExpand() },
                onLongClick = { if (onRewindHere != null) menuOpen = true },
            )
            .semantics { contentDescription = Strings.t("rewind.menuHereAria") }
            // 缩进比思考行深一层（8dp vs 0）+ 一条极淡分隔线：工具行是思考扇出的「下一级」
            .drawBehind {
                drawRect(
                    color = c.outline.copy(alpha = 0.5f),
                    size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()),
                )
            }
            .padding(start = 4.dp, end = 0.dp, top = 7.dp, bottom = 5.dp),
    ) {
        val startedAtMs = remember(msg.key) { System.currentTimeMillis() }
        val liveElapsedMs = rememberLiveElapsedMs(
            active = !msg.toolDone && msg.elapsedMs == null,
            startedAtMs = startedAtMs,
        )
        val doneTook = toolDoneDurationLabel(msg.durationMs, msg.elapsedMs)
        val runningElapsed = toolRunningElapsedLabel(msg.elapsedMs, liveElapsedMs)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Build, contentDescription = null, tint = c.secondary, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(7.dp))
            Text(
                (msg.toolName ?: "tool") + if (msg.toolDone) "" else t("ui.runningSuffix"),
                fontSize = 12.sp,
                color = c.secondary,
                fontWeight = FontWeight.Medium,
            )
            if (!msg.toolDone && runningElapsed.isNotBlank()) {
                // 运行中显示已运行时长：重连补状态帧用 elapsedMs，实时执行用本地起点计时
                Spacer(Modifier.width(6.dp))
                Text(t("ui.ranFor", "elapsed" to runningElapsed), fontSize = 11.sp, color = c.secondary)
            }
            // r9 P1-2：完成/失败与耗时在折叠态就可见（不用展开才知道跑了多久、是不是失败）。
            // thinking-status-r1 T2：度量与箭头也紧跟标签，不再用 weight 推到行尾；每条工具调用都显示用时。
            if (msg.toolDone) {
                val state = (if (msg.isError) t("subagent.state.failed") else t("subagent.tool.done")) +
                    if (doneTook.isBlank()) "" else " · $doneTook"
                Spacer(Modifier.width(6.dp))
                Text(state, fontSize = 11.sp, color = if (msg.isError) c.danger else c.secondary)
                Spacer(Modifier.width(4.dp))
            }
            Icon(
                if (msg.expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null, tint = c.secondary, modifier = Modifier.size(14.dp),
            )
        }
        if (msg.expanded && (msg.text.isNotBlank() || !msg.toolArgs.isNullOrBlank())) {
            Spacer(Modifier.height(4.dp))
            Column(Modifier.padding(start = 10.dp)) {
                // 展开 = 「参数 / 输出」两段（与网页 `20-tool-card-expanded.png` 同构）
                if (!msg.toolArgs.isNullOrBlank()) {
                    Text(t("subagent.tool.args"), fontSize = 10.sp, color = c.secondary)
                    Text(
                        msg.toolArgs,
                        fontSize = 12.sp,
                        color = c.secondary,
                        lineHeight = 17.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                if (msg.text.isNotBlank()) {
                    if (!msg.toolArgs.isNullOrBlank()) Spacer(Modifier.height(4.dp))
                    Text(t("subagent.tool.output"), fontSize = 10.sp, color = c.secondary)
                    Text(
                        msg.text,
                        fontSize = 12.sp,
                        color = if (msg.isError) c.danger else c.secondary,
                        lineHeight = 17.sp,
                    )
                }
            }
        } else if (msg.text.isNotBlank()) {
            // 折叠时也给一行摘要，tool_progress 的实时输出才可见
            Spacer(Modifier.height(2.dp))
            Text(
                msg.text.lineSequence().first(),
                fontSize = 11.sp,
                color = c.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
    if (menuOpen) {
        RewindHereMenu(anchor = press.lastPress, onDismiss = { menuOpen = false }) {
            onRewindHere?.invoke()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ToolResultRow(msg: ChatMessage, onExpand: () -> Unit, onRewindHere: (() -> Unit)? = null) {
    val c = LocalPiColors.current
    // rewind-entry（N6 扩展）：独立工具输出行（没并回工具卡时）也支持长按「回到此处」；
    // 它的 entryId 是 toolResult 条目自身（landing=at）。
    var menuOpen by remember(msg.key) { mutableStateOf(false) }
    val press = remember(msg.key) { PressPointTracker() }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .heightIn(min = TOUCH_TARGET_MIN_DP.dp)
            .trackPressPoint(press)
            .combinedClickable(
                onClick = { onExpand() },
                onLongClick = { if (onRewindHere != null) menuOpen = true },
            )
            .semantics { contentDescription = Strings.t("rewind.menuHereAria") }
            .padding(horizontal = 2.dp, vertical = 2.dp)
    ) {
        Text(
            if (msg.expanded) t("ui.toolOutputExpand") else t("ui.toolOutputCollapse"),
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
    if (menuOpen) {
        RewindHereMenu(anchor = press.lastPress, onDismiss = { menuOpen = false }) {
            onRewindHere?.invoke()
        }
    }
}

/**
 * 顶部/底部沿用的状态横幅。多行消息（安卓 `/help` 会把整张内置命令表倒出来）曾把底栏撑到
 * 盖住顶栏：这里给上限（屏高 30%）+ 内部纵向滚动，单行短消息仍按内容高度（上限不生效）。
 */
@Composable
private fun NoticeBanner(message: String, level: BannerLevel, onDismiss: () -> Unit) {
    val c = LocalPiColors.current
    val tint = when (level) {
        BannerLevel.INFO -> c.primary
        BannerLevel.WARN -> c.warn
        BannerLevel.ERROR -> c.danger
    }
    val mark = if (level == BannerLevel.INFO) "ℹ" else "⚠"
    val maxHeight = bannerMaxHeightDp(LocalConfiguration.current.screenHeightDp).dp
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.35f))
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$mark $message",
            fontSize = 12.sp,
            color = tint,
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = t("common.close"), tint = tint, modifier = Modifier.size(15.dp))
        }
    }
}

/** 横幅最大高度（dp）= 屏高 30%，下限 72dp（小屏/分屏时仍能读两行）。单行消息不受影响。 */
internal fun bannerMaxHeightDp(screenHeightDp: Int): Int =
    (screenHeightDp * 30 / 100).coerceAtLeast(72)

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    val c = LocalPiColors.current
    // 8 s 后自动消失（§3.1#9）：只隐横幅，不清 st.error——抽屉状态点仍为红、状态弹窗里仍能回看
    // 最近错误。点 ✕ 才是用户主动清除（vm.clearError()）。
    var visible by remember(message) { mutableStateOf(true) }
    LaunchedEffect(message) {
        delay(8_000)
        visible = false
    }
    if (!visible) return
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.danger.copy(alpha = 0.12f))
            .border(1.dp, c.danger.copy(alpha = 0.4f))
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⚠ $message", fontSize = 12.sp, color = c.danger, modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss, modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = t("common.close"), tint = c.danger, modifier = Modifier.size(15.dp))
        }
    }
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

/**
 * 思考行用时：完成后用 assistant message 的 durationMs（历史/实时同字段）；
 * 还在流式且尚无 durationMs 时用本地起点计时。未知返回空串，不编造。
 */
internal fun thinkingDurationLabel(durationMs: Long?, liveElapsedMs: Long?): String =
    formatDurationLabel(durationMs).ifBlank { liveElapsedMs?.let(::elapsedLabel).orEmpty() }

/** 工具完成后用时：优先 toolResult/tool_end 的 durationMs，旧数据回退 elapsedMs。 */
internal fun toolDoneDurationLabel(durationMs: Long?, elapsedMs: Long?): String =
    formatDurationLabel(durationMs).ifBlank { formatDurationLabel(elapsedMs) }

/** 工具运行中已运行时长：服务端补状态 elapsedMs 优先，否则本地实时计时。 */
internal fun toolRunningElapsedLabel(elapsedMs: Long?, liveElapsedMs: Long?): String =
    (elapsedMs ?: liveElapsedMs)?.let(::elapsedLabel).orEmpty()

/** 实时行计时（1s 刷新）；仅 active 时运行，结束时返回 null。 */
@Composable
private fun rememberLiveElapsedMs(active: Boolean, startedAtMs: Long): Long? {
    var nowMs by remember(startedAtMs) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active, startedAtMs) {
        if (!active) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(500)
        }
    }
    return if (active) (nowMs - startedAtMs).coerceAtLeast(0L) else null
}

/**
 * r10 F8 跟随滚动：列表是 reverseLayout（第 0 项 = 最底部），只有「贴底」才允许新内容把视图拽下去。
 * 阈值 32px（旧版 64px 太宽：差半屏也会被当成贴底拽回去）。
 */
internal const val FOLLOW_BOTTOM_SLOP_PX = 32

/** 思考超过这么多字就默认折 3 行（先给工具卡让位）；短思考直接铺开，不多一次点击。 */
internal const val REASONING_COLLAPSE_CHARS = 600
internal const val REASONING_COLLAPSED_LINES = 3

/** [MessageList] 的锚定循环每帧要看的四个量（snapshotFlow 的取值快照）。 */
private data class AnchorFrame(
    /** 锚点消息 key（见 `anchorKeyOf`）；null = 列表里还没有可见项。 */
    val itemKey: Long?,
    val offsetPx: Int,
    val atBottom: Boolean,
    val scrolling: Boolean,
)

/**
 * 32px 容差的贴底判据：**只用于底部按钮 / 进度条这类展示口径**。自动贴底（mobile-r15 #2）不再用它，
 * 一律走 `ScrollPos.atBottom`（index 0 且 offset 0）。
 */
internal fun shouldFollowBottom(firstVisibleIndex: Int, offsetPx: Int): Boolean =  // 展示口径（bar/按钮）
    firstVisibleIndex == 0 && offsetPx < FOLLOW_BOTTOM_SLOP_PX

/**
 * 顶栏状态文字（slow-upstream-r1）：显式状态优先；`streaming == true` 但状态还没到（上游慢、
 * 事件尚未下发、attach 刚投递）时兜底「思考中…」 —— 这段等待**绝不能**渲染成空（= 看起来 idle/已停止）。
 * `streaming == false` 时才允许为空。
 */
internal fun topBarStatusText(statusText: String?, streaming: Boolean): String? =
    statusText?.takeIf { it.isNotBlank() } ?: if (streaming) Strings.t("vm.statusThinking") else null

/**
 * B2 取证日志（chat-scroll-r2）：滚动/分页/分组每帧读数，**只在 debug 包输出**（`logcat -s PiScrollR2`）；
 * release 包在编译期被 `BuildConfig.DEBUG` 摘掉，不留运行时开销。
 */
internal object ScrollTrace {
    const val TAG = "PiScrollR2"

    fun log(event: String, detail: String) {
        if (BuildConfig.DEBUG) Log.i(TAG, "$event $detail")
    }
}

/**
 * 「加载更早」前的可见锚点（r11 F2）：第 [index] 项的 key、它当时的滚动偏移，以及当时的条目数。
 * 新页落地后按 [key] 找回新 index，再用同一个 [offsetPx] 还原，屏幕第一行内容不变。
 *
 * mobile-r15 §1.2：锚点带 [sessionId]（换会话作废）与 [pagesLoaded]（当时的分页计数）——
 * `loadEarlier` 走 `reloadAllHistory` 分支时计数不增，旧锚点必须丢。
 */
internal data class PagingAnchor(
    val anchorKey: Any,
    val index: Int,
    val offsetPx: Int,
    val size: Int,
    val sessionId: String?,
    val pagesLoaded: Int,
)

/**
 * 旧分页焦点还能不能用（mobile-r15 A5）：会话没变**且**真的加了一页（`olderPagesLoaded` 只增）。
 * `reloadAllHistory` 全量重拉 / 空页时计数不变 ⇒ 旧锚点作废，否则它会在下一次分页把用户跳到别处。
 */
internal fun pagingAnchorAppliesTo(anchor: PagingAnchor?, sessionId: String?, olderPagesLoaded: Int): Boolean =
    anchor != null && anchor.sessionId != null && anchor.sessionId == sessionId &&
        olderPagesLoaded > anchor.pagesLoaded

/**
 * r11 F2 分页焦点：列表是 reverseLayout（第 0 项 = 最底部），更早的一页插在**索引更大**
 * 的一端，所以加载前可见的第 [oldIndex] 项合并后落到 `oldIndex + prependedCount`。
 * key 能找回时以 key 为准（display 分组会把新页并进已有条目）；这个公式是 key 失效的兜底。
 */
internal fun anchorAfterPrepend(oldIndex: Int, prependedCount: Int): Int =
    (oldIndex + prependedCount).coerceAtLeast(0)

/**
 * 毫秒 → 人读时长，与网页 `web/model.js` 的 `formatDuration` 逐字同口径：
 * `320ms` / `2.4s` / `1m05s`。null / 负数 ⇒ 空串（不编造耗时）。
 */
internal fun formatDurationLabel(ms: Long?): String {
    if (ms == null || ms < 0) return ""
    return when {
        ms < 1000 -> "${ms}ms"
        ms < 60_000 -> String.format("%.1fs", ms / 1000.0)
        else -> "${ms / 60_000}m${((ms % 60_000) / 1000).toString().padStart(2, '0')}s"
    }
}

/**
 * 会话相对时间，与网页 `web/app.js` 的 `formatTime` 同口径：
 * 刚刚 / N 分钟前 / N 小时前 / `M/D HH:mm`（旧会话给具体日期）。
 * [nowMs] 由调用方给，纯函数无时钟依赖（单测 `FormatTimeTest`）。
 */
internal fun formatTimeRel(iso: String?, nowMs: Long): String {
    if (iso.isNullOrBlank()) return ""
    val ts = runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull() ?: return ""
    return formatTimeRelMs(ts, nowMs)
}

/** [formatTimeRel] 的毫秒版（工作区「最后使用」只有 epoch ms，服务端汇总里没有 ISO 串）。 */
internal fun formatTimeRelMs(ts: Long, nowMs: Long): String {
    if (ts <= 0L) return ""
    val diff = nowMs - ts
    return when {
        diff < 60_000L -> Strings.t("time.justNow")
        diff < 3_600_000L -> Strings.t("time.minutesAgo", "n" to diff / 60_000L)
        diff < 86_400_000L -> Strings.t("time.hoursAgo", "n" to diff / 3_600_000L)
        else -> {
            // 日期时刻走 locale 模板（与 web `drawer.js#formatTime` → `time.dateFormat` 同口径）。
            val parts = formatDateParts(ts)
            Strings.t("time.dateFormat", "month" to parts.month, "day" to parts.day, "time" to parts.time)
        }
    }
}

/** 补全浮层的一行：命令名候选（`/auto`）或参数候选（`/auto on`），点击把 [insert] 替换 [from]..[to]。 */
private data class SlashSuggestion(
    val title: String,
    val source: String?,
    val description: String?,
    val from: Int,
    val to: Int,
    val insert: String,
)

@Composable
private fun CommandSuggestions(items: List<SlashSuggestion>, onPick: (SlashSuggestion) -> Unit) {
    val c = LocalPiColors.current
    Surface(
        color = c.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 4.dp)) {
            items.forEach { item ->
                val (label, tint) = when (item.source) {
                    "builtin" -> nativeSourceLabel(item.source) to c.primary
                    "skill" -> "skill" to c.primary
                    "prompt" -> "prompt" to c.success
                    else -> "ext" to c.warn
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = TOUCH_TARGET_MIN_DP.dp)
                        .clickable { onPick(item) }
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
                        item.title,
                        fontSize = 13.sp,
                        color = c.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val desc = item.description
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InputBar(
    value: String,
    focusRequester: FocusRequester,
    onValueChange: (String) -> Unit,
    streaming: Boolean,
    sendMode: String,
    onToggleSendMode: () -> Unit,
    thinkingLevel: String,
    thinkingLevels: List<String>,
    attachments: List<PendingAttachment>,
    commands: List<SlashCommand>,
    onSelectThinking: (String) -> Unit,
    currentModel: String?,
    onOpenModelSheet: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenUsage: () -> Unit,
    /**
     * 子代理徽标文案（dispatch-r2 lane A1，`子代理 N 个（在跑 k）`；空串 = 本会话没有子代理）。
     * subagent-panel-entry-r1：只做「＋」面板「子代理」行的尾注（详情顶栏不再画它）。
     */
    subagentBadge: String,
    /** 点「＋」面板的「子代理」行 = 打开既有子代理列表覆盖层。 */
    onOpenSubagents: () -> Unit,
    queueSteering: List<String>,
    queueFollowUp: List<String>,
    /** queue-reorder-r1：`queue` 帧的 `items`（null = 旧服务端无 items ⇒ 隐藏新控件走旧行为）。 */
    queueItems: List<QueueItem>?,
    /** 改序/切 kind 单飞在途（禁用按钮与撤回/编辑）。 */
    queueMoveBusy: Boolean,
    onQueueRemove: (String, Int) -> Unit,
    onQueueEdit: (String, Int, String) -> Unit,
    /** 「撤回并编辑（全部）」（queue-parity-r1）：一次取回队列全部文本并回填输入框。 */
    onQueueEditAll: () -> Unit,
    /** queue-reorder-r1：改序/切 kind（toIndex==null = 切 kind，请求省略 to.index）。 */
    onQueueMove: (String, String, Int?) -> Unit,
    onAddImage: () -> Unit,
    onAddFile: () -> Unit,
    onRemoveAttachment: (Long) -> Unit,
    /** 输入区附件（带 hub 路径的文档）点开下载/保存面板（与已发送附件同一链路，A-ATT）。 */
    onOpenFile: (FileRef) -> Unit,
    /** 输入区常驻只读提示（peek-mode-r1）：空串 = 不挂。文案由 [peekState] 给。 */
    peekNote: String,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val c = LocalPiColors.current
    val context = LocalContext.current
    // 输入区附件预览（dispatch-r13 A-ATT）：图片点开走既有全屏查看器；文档走 system 打开/下载面板。
    var pendingViewer by remember { mutableStateOf<PendingAttachment?>(null) }
    fun openPendingAttachment(att: PendingAttachment) {
        when (pendingAttachmentTap(att)) {
            AttachmentTapAction.PREVIEW_IMAGE -> pendingViewer = att
            AttachmentTapAction.DOWNLOAD_SHEET -> att.hubPath?.takeIf { it.isNotBlank() }?.let { path ->
                onOpenFile(FileRef(raw = path, path = path, name = att.name))
            }
            AttachmentTapAction.OPEN_LOCAL -> {
                if (!openLocalAttachment(context, att.uri.toString())) {
                    Toast.makeText(context, Strings.t("ui.attachmentExpiredDetail", "name" to att.name), Toast.LENGTH_SHORT).show()
                }
            }
            AttachmentTapAction.EXPIRED ->
                Toast.makeText(context, Strings.t("ui.attachmentExpiredDetail", "name" to att.name), Toast.LENGTH_SHORT).show()
        }
    }
    // 空态提交规则（UI-CONVENTIONS §2）：trim() 非空才可发送。
    val canSend = value.trim().isNotBlank()
    // 执行中发送方式（r11 契约 B）：默认「插队」= steer（本轮立即生效），点一下切「排队」= followUp。
    val steer = sendMode != STREAMING_SEND_FOLLOW_UP
    // 排队消息（T4）：面板「排队」项与输入栏徽标共用这一份（纯函数 queuedMessages，单测 QueueOpsTest）。
    val queued = remember(queueSteering, queueFollowUp) { queuedMessages(queueSteering, queueFollowUp) }
    // queue-reorder-r1：统一行（新帧 items 或旧帧合成）+ 是否支持新控件（旧服务端无 items ⇒ false）。
    val queueRows = remember(queueSteering, queueFollowUp, queueItems) {
        queueItemsOf(queueSteering, queueFollowUp, queueItems)
    }
    val queueCanReorder = remember(queueItems) { queueSupportsReorder(queueItems) }
    // ＋ 面板由 InputBar 本地管：开合入口（＋ 键）只开（enabled = !panelExpanded），
    // 收起只走 Popup outside-dismiss（点 ×、点面板外）与面板内 7 个回调（选中即收起；点输入框不自动收）。
    // 「点 × 收回后又弹开」根因（用户 2026-12-19 真机报告）：Popup(focusable=false) 带 FLAG_NOT_FOCUSABLE
    // ⇒ 隐含 FLAG_NOT_TOUCH_MODAL，同一次点击的 DOWN 给弹层 ACTION_OUTSIDE（onDismissRequest ⇒
    // panelExpanded = false）后，UP 又透传宿主窗口戳中新启用的 ＋ 键（panelExpanded = true）⇒ 又弹开。
    // 修复：PopupProperties(focusable = true) 让弹层独占外部触摸，同一次点击不再透传宿主；
    // 仍禁止 toggle 写回（取反赋值）。口径与回归单测见 ComposerPanel.kt
    //（ComposerPanelToggle）/ ComposerPanelTest；初始态取自状态机的 panelAfterDismiss()。
    var panelExpanded by remember { mutableStateOf(panelAfterDismiss()) }
    // android-queue-sheet-r1：排队独立底部弹出面板，与 ＋ 面板互斥（徽标开 sheet 先收 ＋；开 ＋ 收 sheet）。
    var queueSheetOpen by remember { mutableStateOf(false) }
    LaunchedEffect(panelExpanded) { if (panelExpanded) queueSheetOpen = false }
    // 模式键气泡：切换后 [MODE_HINT_MS] 自动消失；null = 不显示。不复用服务端提示横幅（语义不同）。
    var modeHintSteer by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(modeHintSteer) {
        val hint = modeHintSteer ?: return@LaunchedEffect
        delay(MODE_HINT_MS)
        if (modeHintSteer == hint) modeHintSteer = null
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(c.surface)
            .imePadding()
            .navigationBarInset()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        if (attachments.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 附件卡片（A-ATT）：整卡可点（图片全屏预览 / 文档打开或下载面板）+ 移除键（与编辑框共用
                // AttachmentCard 同一交互口径）。
                attachments.forEach { att ->
                    AttachmentCard(
                        name = att.name,
                        uri = att.uri.toString(),
                        isImage = att.isImage,
                        onClick = { openPendingAttachment(att) },
                        onRemove = { onRemoveAttachment(att.id) },
                        thumbSize = 40,
                    )
                }
            }
        }
        // r13 composer-panel C-3：输入框上方的常驻 chip 行整行删除（上下文 / 推理 / 模型 / 插件），低频功能进「＋」面板；
        // 上下文占用不迁移（用户口径：已由回合结束的统计代替），用量面板仍可从抽屉进。
        // peek-mode-r1：非 live 会话常驻一行「未运行 · 发送即启动」/「只读（另一处打开）· 发送即接管」。
        // 只有这一行（不是 banner、不是弹窗）：它解释的是「为什么没有实时」与「发送会怎样」。
        if (peekNote.isNotBlank()) {
            Text(
                peekNote,
                fontSize = 11.sp,
                color = c.secondary,
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
            )
        }
        // C-1：模式键切换后弹几秒气泡解释（时长 = MODE_HINT_MS，状态在 InputBar 顶上）。
        modeHintSteer?.let { hintSteer ->
            ModeHintBubble(sendModeHint(hintSteer))
            Spacer(Modifier.height(8.dp))
        }
        // 面板本体见输入行右侧 ＋ 键处的 Popup（ui-r18 T1）：不再占 Column 高度、不挤文字。
        // 顺序来自 composerPanelItems()（纯函数由 ComposerPanelTest 钉住）。
        val plusPanel: @Composable (Modifier) -> Unit = { panelModifier ->
            ComposerPanel(
                thinkingLevel = thinkingLevel,
                thinkingLevels = thinkingLevels,
                currentModel = currentModel,
                onAddImage = {
                    panelExpanded = false
                    onAddImage()
                },
                onAddFile = {
                    panelExpanded = false
                    onAddFile()
                },
                onSelectThinking = { level ->
                    panelExpanded = false
                    onSelectThinking(level)
                },
                onOpenModelSheet = {
                    panelExpanded = false
                    onOpenModelSheet()
                },
                onOpenPlugins = {
                    panelExpanded = false
                    onOpenPlugins()
                },
                onOpenUsage = {
                    panelExpanded = false
                    onOpenUsage()
                },
                subagentBadge = subagentBadge,
                onOpenSubagents = {
                    panelExpanded = false
                    onOpenSubagents()
                },
                modifier = panelModifier,
            )
        }
        // slash-subcommand-r1（client-audit P0-2）：补全上下文与网页 slashCompletionAt 同口径——
        // 命令名上下文走 slashCandidates（子串/supported 缺省可用），参数上下文消费 /v1/commands 的 subcommands。
        val completion = remember(value, commands) { slashCompletionAt(value, value.length, commands) }
        val slashSuggestions = remember(completion, commands) {
            when (completion) {
                is SlashCompletion.Command ->
                    slashCandidates(commands, completion.needle).map { cmd ->
                        SlashSuggestion(
                            title = "/" + cmd.name,
                            source = cmd.source,
                            description = cmd.description,
                            from = completion.from,
                            to = completion.to,
                            insert = "/" + cmd.name + " ",
                        )
                    }
                is SlashCompletion.Argument ->
                    slashArgumentCandidates(completion.cmd, completion.prefix).map { arg ->
                        SlashSuggestion(
                            title = "/${arg.command} ${arg.value}",
                            source = arg.source,
                            description = arg.description.ifEmpty { null },
                            from = completion.from,
                            to = completion.to,
                            insert = arg.value + " ",
                        )
                    }
                null -> emptyList()
            }
        }
        if (slashSuggestions.isNotEmpty()) {
            CommandSuggestions(slashSuggestions) { suggestion ->
                onValueChange(value.substring(0, suggestion.from) + suggestion.insert + value.substring(suggestion.to))
            }
            Spacer(Modifier.height(8.dp))
        }
        // ui-r18 T1：＋ 回到输入框行内右侧（文本域与发送列之间），面板走 Popup 悬浮层——展开不推高输入栏。
        // ui-r16 R5 的输入栏本体：默认只有一行——左=模式键、中=文本域、右=＋ / 停止（仅执行中）/发送。
        Box(Modifier.fillMaxWidth()) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = c.surfaceVariant,
                modifier = Modifier.fillMaxWidth().border(1.dp, c.outline, RoundedCornerShape(24.dp)),
            ) {
                // r12 U-1 + r13 C-2：右侧列只留高频两格（+ 发送，执行中其上加停止），
                // 输入框独占剩余横向空间；附件 / 推理 / 模型 / 插件都收进 ＋ 面板。
                // 行内上下留白 4dp：32dp 格的空闲态 1 格 = 32+8 = 40dp，执行中 2 格 = 66+8 = 74dp。
                // 左空隙收窄（start 8dp / 模式键 32dp，ui-r16 R5：原来 12dp + 40dp 白占了左侧）。
                Row(
                    Modifier.padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                        // C-1 模式键：icon-only 内嵌输入框左下，与文本同一行（不占额外行高）。
                        // 中文常驻小字已删；无障碍文案继续走 sendModeDesc()（真机 uiautomator 与 check-ui 都认这句）。
                        Box(
                            Modifier
                                .heightIn(min = 40.dp)
                                .width(32.dp)
                                .clip(CircleShape)
                                .clickable {
                                    val nextSteer = !steer
                                    onToggleSendMode()
                                    modeHintSteer = nextSteer
                                }
                                .semantics { contentDescription = sendModeDesc(steer) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (steer) Icons.Outlined.Bolt else Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = if (steer) c.secondary else c.warn,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Box(
                            Modifier.weight(1f).padding(start = 2.dp, top = 2.dp, bottom = 2.dp, end = 4.dp),
                            contentAlignment = Alignment.BottomStart,
                        ) {
                            // 手搓 overlay：与发送条件同口径用 isBlank()，只输空格时提示与按钮状态一致。
                            if (value.isBlank()) {
                                PiPlaceholder(UiCopy.composeMessage, fontSize = 16.sp)
                            }
                            BasicTextField(
                                value = value,
                                onValueChange = onValueChange,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, color = c.onBackground),
                                cursorBrush = SolidColor(c.primary),
                                maxLines = 6,
                                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                            )
                        }
                    }
                    // 排队徽标（android-queue-badge-r1）：行内占位小胶囊，夹在文本域与 ＋ 键之间。
                    // 旧形状叠在 32dp ＋ 键右上角（9sp「排队 N」宽过 32dp 会向右溢出），压住右侧动作列
                    // （执行中停止 / 发送）与展开中的关闭键 ⇒ 改成参与 Row 布局的独立 chip：
                    // 有排队才出现（无排队零占位）。android-queue-sheet-r1：点击打开独立的底部弹出面板
                    // （ModalBottomSheet 预览/编辑/撤回），不再等价于展开 ＋ 功能面板；与 panelExpanded 互斥。
                    queueBadgeText(queued.size)?.let { badge ->
                        // A-11：外层只放大点按热区到 40dp（与 40dp 模式键同高，不挤行），视觉胶囊仍是 24dp 小胶囊。
                        Box(
                            Modifier
                                .padding(end = 4.dp)
                                .heightIn(min = TOUCH_TARGET_MIN_DP.dp)
                                .clickable {
                                    panelExpanded = false
                                    queueSheetOpen = true
                                }
                                .semantics { contentDescription = Strings.t("ui.queueReminder") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .heightIn(min = 24.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(c.warn.copy(alpha = 0.14f))
                                    .border(1.dp, c.warn, RoundedCornerShape(50)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    badge,
                                    fontSize = 11.sp,
                                    color = c.warn,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                    // 「＋」入口（ui-r18 T1）：输入框行内右侧 32dp 圆键（不额外占行），面板 Popup 悬浮其上。
                    // 徽标不再叠在它上面（见前一个 chip：行内占位，不遮键）。
                    // 开合键只开（enabled = !panelExpanded）：展开态图标是 ×，点那一下由 Popup outside-dismiss 收起
                    //（弹层 focusable=true 独占外部触摸，同手势不再透传宿主）；禁止写回 toggle（composer-panel-toggle-r1）。
                    Box(Modifier.padding(end = 4.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(if (panelExpanded) c.primary.copy(alpha = 0.12f) else Color.Transparent)
                                .border(1.dp, if (panelExpanded) c.primary else c.outline, CircleShape)
                                .clickable(enabled = !panelExpanded) { panelExpanded = true }
                                .semantics { contentDescription = Strings.t("ui.extensionPanel") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (panelExpanded) Icons.Outlined.Close else Icons.Outlined.Add,
                                contentDescription = null,
                                tint = if (panelExpanded) c.primary else c.secondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        // 面板 = Popup 悬浮层：相对 ＋ 键向上浮起，不参与 Column 布局（展开不推高输入栏）。
                        if (panelExpanded) {
                            val density = LocalDensity.current
                            val abovePx = with(density) { (40.dp + 8.dp).roundToPx() }
                            Popup(
                                alignment = Alignment.BottomEnd,
                                offset = IntOffset(0, -abovePx),
                                onDismissRequest = { panelExpanded = false },
                                properties = PopupProperties(focusable = true),
                            ) {
                                Box(
                                    Modifier
                                        .widthIn(max = 340.dp)
                                        .heightIn(max = 380.dp)
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    plusPanel(Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                    InputActionColumn(
                        streaming = streaming,
                        canSend = canSend,
                        onSend = onSend,
                        onStop = onStop,
                    )
                }
            }
        }
        // android-queue-sheet-r1：排队独立底部弹出面板（从底部往上弹出）：标题 + 关闭 + 复用 ComposerPanelQueue
        //（分组/来源/↑↓/切 kind/编辑/撤回/全部编辑全接线；空队列 queueEmptyHint()；限高可滚动）。
        if (queueSheetOpen) {
            val sheetState = rememberModalBottomSheetState()
            ModalBottomSheet(
                onDismissRequest = { queueSheetOpen = false },
                sheetState = sheetState,
                containerColor = c.surface,
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(queueSheetTitle(queued.size), fontSize = 16.sp, color = c.onBackground, modifier = Modifier.weight(1f))
                        IconButton(onClick = { queueSheetOpen = false }) {
                            Icon(Icons.Outlined.Close, contentDescription = Strings.t("common.close"), tint = c.secondary)
                        }
                    }
                    HorizontalDivider(color = c.outline)
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp),
                    ) {
                        ComposerPanelQueue(
                            queued = queued,
                            rows = queueRows,
                            supportsReorder = queueCanReorder,
                            busy = queueMoveBusy,
                            onQueueRemove = onQueueRemove,
                            // REVIEW P1：编辑/全部编辑会把文本回填到输入框，ModalBottomSheet 从底部弹出带 scrim
                            // 正好盖住输入栏 ⇒ 先把 sheet 收起再回填（撤回/↑↓/切 kind 保持 sheet 开着）。
                            onQueueEdit = { kind, index, text -> queueSheetOpen = false; onQueueEdit(kind, index, text) },
                            onQueueEditAll = { queueSheetOpen = false; onQueueEditAll() },
                            onQueueMove = onQueueMove,
                        )
                    }
                }
            }
        }
    }
    pendingViewer?.let { att ->
        FullScreenImage(
            context = context,
            uri = att.uri.toString(),
            title = att.name,
            onDismiss = { pendingViewer = null },
            hubPath = att.hubPath,
        )
    }
}

/* ------------------------ 输入栏右侧动作列（r12 U-1 / r13 C-2） ------------------------ */

/** 动作列里的格子，顺序由 [inputActionOrder] 决定（单测 [InputActionOrderTest] 钉住）。
 *
 * ui-r16 R5 之后「＋」不再是动作列的一格（改成输入框上沿的浮标），这里只剩 
 * [INPUT_ACTION_STOP] / [INPUT_ACTION_SEND] 两种。
 */
internal const val INPUT_ACTION_STOP = "stop"
internal const val INPUT_ACTION_SEND = "send"

/** 一格边长：竖排两格（执行中）也不至于把输入区撑太高；「＋」浮标复用同一尺寸。 */
private val INPUT_ACTION_CELL = 32.dp
private val INPUT_ACTION_GAP = 2.dp

/**
 * 动作列自上而下的顺序（纯函数，便于离线单测）：停止（仅执行中）→ 发送。
 *
 * 用户 2026-12-11（仿 DeepSeek 手机端）：常驻只留高频格，附件 / 推理强度 / 模型 / 插件都进 ＋ 面板
 * （顺序见 `composerPanelItems()`）。发送永远在最下（拇指位）；停止只在执行中出现，且与发送各自独立
 * （r10 F9：执行中也能直接发送，不必先停）。
 *
 * 用户 2026-12-13（ui-r16 R5）：底部栏只留一行，左侧只有模式键、右侧只有发送（执行中加停止）；
 * 「＋」提到输入框上沿做浮标，因此**不在**本顺序里。
 */
internal fun inputActionOrder(streaming: Boolean): List<String> = buildList {
    if (streaming) add(INPUT_ACTION_STOP)
    add(INPUT_ACTION_SEND)
}

/**
 * 输入栏右侧竖排动作列：停止（仅执行中）/ 发送。
 *
 * 发送与停止的语义沿用改前口径（contentDescription 逐字沿用）；「＋」已提为输入框上沿的浮标
 * （见 InputBar 的 TopEnd 子项），不再占常驻列的位置。
 */
@Composable
private fun InputActionColumn(
    streaming: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val c = LocalPiColors.current
    Column(
        Modifier.semantics { contentDescription = Strings.t("ui.inputActions") },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(INPUT_ACTION_GAP),
    ) {
        inputActionOrder(streaming).forEach { action ->
            when (action) {
                INPUT_ACTION_STOP -> InputActionCell(
                    desc = t("ui.stop"),
                    onClick = onStop,
                    background = c.onBackground,
                ) {
                    Icon(
                        Icons.Outlined.Stop,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(17.dp),
                    )
                }
                INPUT_ACTION_SEND -> InputActionCell(
                    desc = t("common.send"),
                    onClick = if (canSend) onSend else null,
                    background = if (canSend) c.primary else c.outline,
                ) {
                    Icon(
                        Icons.Outlined.ArrowUpward,
                        contentDescription = null,
                        tint = if (canSend) Color.White else c.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** 动作列里的一格：圆形可点区域 + 无障碍文案；[onClick] 为 null 时是不可点的灰键（发送禁用态）。 */
@Composable
private fun InputActionCell(
    desc: String,
    onClick: (() -> Unit)?,
    background: Color = Color.Transparent,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .size(INPUT_ACTION_CELL)
            .clip(CircleShape)
            .background(background)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** 发送方式键的无障碍文案（真机 uiautomator 与 check-ui 静态断言都读这一句）。 */
internal fun sendModeDesc(steer: Boolean): String =
    Strings.t("ui.streamingSendMode") + if (steer) Strings.t("ui.steer") else Strings.t("composer.panel.queue")

/* --------------------- 输入栏「＋」扩展面板与模式键气泡（r13 C-1/C-2） --------------------- */

/** 面板一行的高度（C-2：每行 40dp，够一指点中）。 */
private val COMPOSER_PANEL_ROW = 40.dp

/**
 * 输入框上方展开的「＋」面板：顺序逐字来自 [composerPanelItems]（7 项），点一项执行原动作后收起（由调用方收）。
 *
 * 附件两项走系统选择器；推理强度是面板内单行 chips（[thinkingLevels] + [reasoningLabel]，与旧 chip 同表）；
 * 模型 / 子代理 / 插件沿用既有弹层入口（C-2：低频功能不再常驻）。
 * 排队列表不再内联在这里（android-queue-sheet-r1：独立底部弹出面板复用 [ComposerPanelQueue]）。
 */
@Composable
private fun ComposerPanel(
    thinkingLevel: String,
    thinkingLevels: List<String>,
    currentModel: String?,
    onAddImage: () -> Unit,
    onAddFile: () -> Unit,
    onSelectThinking: (String) -> Unit,
    onOpenModelSheet: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenUsage: () -> Unit,
    subagentBadge: String,
    onOpenSubagents: () -> Unit,
    /** 外层（ui-r18：Popup 悬浮层）给的限宽/滚动修饰符；面板不再自己撑满整屏宽。 */
    modifier: Modifier = Modifier,
) {
    val c = LocalPiColors.current
    // i18n-r1：面板文案随 locale 重组（读 LocalStrings 建立重组依赖）。
    val locale = LocalStrings.current
    fun panelLabel(id: String): String = Strings.tAt(locale, composerPanelLabelKey(id))
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(c.surfaceVariant)
            .border(1.dp, c.outline, RoundedCornerShape(18.dp))
            .padding(vertical = 4.dp)
            .semantics { contentDescription = Strings.t("ui.extensionPanel") },
    ) {
        composerPanelItems().forEach { item ->
            when (item) {
                "image" -> ComposerPanelRow(Icons.Outlined.Image, panelLabel(item), onClick = onAddImage)
                "file" -> ComposerPanelRow(Icons.Outlined.NoteAdd, panelLabel(item), onClick = onAddFile)
                "reasoning" -> ComposerPanelReasoningRow(thinkingLevel, thinkingLevels, onSelectThinking)
                // ui-r17 T2：复用回合末的用量弹窗（上下文占用 + 计费），只加入口。
                "usage" -> ComposerPanelRow(
                    icon = Icons.Outlined.Insights,
                    label = panelLabel(item),
                    onClick = onOpenUsage,
                )
                "model" -> ComposerPanelRow(
                    icon = Icons.Outlined.Memory,
                    label = panelLabel(item),
                    // 空态（新会话还没选/还没拿到模型）不画重复的「模型」：右侧只在真有名字时给尾部
                    trailing = currentModel?.takeIf { it.isNotBlank() }?.let { modelChipLabel(it) },
                    onClick = onOpenModelSheet,
                )
                // subagent-panel-entry-r1：子代理是插件能力，入口跟「插件」同区。
                // 尾巴 = 既有徽标文案去掉「子代理 」前缀（[composerSubagentTrailing]）；0 个 → null，行仍可点。
                "subagent" -> ComposerPanelRow(
                    icon = Icons.Outlined.AccountTree,
                    label = panelLabel(item),
                    trailing = composerSubagentTrailing(subagentBadge),
                    onClick = onOpenSubagents,
                )
                else -> ComposerPanelRow(Icons.Outlined.Build, panelLabel(item), onClick = onOpenPlugins)
            }
        }
    }
}

/**
 * 排队面板内容（ui-r17 T4 + queue-reorder-r1 Stage 3 + android-queue-sheet-r1 底部弹出面板复用）：
 * 每条排队文本 +「撤回」「编辑」两个动作；
 * 新服务端帧（带 `items`）额外给 分组头 / kind 切换 chip（保持原相对位置）/ 来源徽标 / ↑ / ↓：
 * 首项不可上移、末项不可下移、`locked` 扩展位与 in-flight 单飞禁用；旧服务端帧（无 items）不渲染新控件。
 *
 * 「编辑」= 从队列撤回 + 原文回填输入框（见 AppViewModel.queueEdit）——不直接改服务端那条，
 * 免得用户在没确认的情况下被改掉还没发出去的话。
 */
@Composable
private fun ComposerPanelQueue(
    queued: List<QueuedMessage>,
    rows: List<QueueItem>,
    supportsReorder: Boolean,
    busy: Boolean,
    onQueueRemove: (String, Int) -> Unit,
    onQueueEdit: (String, Int, String) -> Unit,
    onQueueEditAll: () -> Unit,
    onQueueMove: (String, String, Int?) -> Unit,
) {
    val c = LocalPiColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 8.dp, bottom = 6.dp)
            .semantics { contentDescription = Strings.t("ui.queuedMessages") },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (rows.isEmpty()) {
            Text(queueEmptyHint(), fontSize = 12.sp, color = c.secondary)
        }
        if (supportsReorder) {
            // 两段分组头只渲染非空组（插队/排队），组内每行按 §5.1 顺序排。
            for (kind in listOf(QUEUE_KIND_STEERING, QUEUE_KIND_FOLLOW_UP)) {
                val group = rows.filter { it.kind == kind }
                if (group.isEmpty()) continue
                Text(
                    t(if (kind == QUEUE_KIND_STEERING) "queue.groupSteering" else "queue.groupQueue", "n" to group.size),
                    fontSize = 11.sp,
                    color = c.secondary,
                )
                group.forEach { msg ->
                    ComposerQueueRow(
                        msg = msg,
                        kindCount = group.size,
                        supportsReorder = true,
                        busy = busy,
                        onQueueRemove = onQueueRemove,
                        onQueueEdit = onQueueEdit,
                        onQueueMove = onQueueMove,
                    )
                }
            }
        } else {
            rows.forEach { msg ->
                ComposerQueueRow(
                    msg = msg,
                    kindCount = 0,
                    supportsReorder = false,
                    busy = busy,
                    onQueueRemove = onQueueRemove,
                    onQueueEdit = onQueueEdit,
                    onQueueMove = onQueueMove,
                )
            }
        }
        if (queued.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onQueueEditAll, enabled = !busy) {
                    Text(t("ui.recallAllAndEdit"), fontSize = 12.sp, color = c.primary)
                }
            }
        }
    }
}

/**
 * 排队面板的一行（旧帧与新帧共用；新帧加 kind 切换 chip / 来源徽标 / ↑↓，触控 ≥40dp + contentDescription；↑↓ 长按 tooltip 走 moveUpTitle/moveDownTitle）。
 *
 * 2026-12-21 真机回归（正文空白 + 「撤回」出屏）：旧版把正文与 5 个固定宽控件（切 kind / ↑ / ↓ / 编辑 / 撤回）
 * 塞进同一个 Row，360dp 手机上按钮吃满行宽 ⇒ 正文 `weight(1f)` 被压成 0 宽画成空白，末位「撤回」溢出屏外。
 * 现在分两行：第 1 行正文（+ 来源徽标）独占全宽，第 2 行动作控件（右对齐）；文案/回调/无障碍语义不变。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComposerQueueRow(
    msg: QueueItem,
    kindCount: Int,
    supportsReorder: Boolean,
    busy: Boolean,
    onQueueRemove: (String, Int) -> Unit,
    onQueueEdit: (String, Int, String) -> Unit,
    onQueueMove: (String, String, Int?) -> Unit,
) {
    val c = LocalPiColors.current
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (supportsReorder) {
                sourceBadgeOf(msg)?.let { badge ->
                    Text(badge, fontSize = 10.sp, color = c.warn, maxLines = 1)
                    Spacer(Modifier.width(6.dp))
                }
            }
            Text(
                queueDisplayText(msg.text),
                fontSize = 13.sp,
                color = c.onBackground,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (supportsReorder) {
                val targetKind = if (msg.kind == QUEUE_KIND_STEERING) QUEUE_KIND_FOLLOW_UP else QUEUE_KIND_STEERING
                TextButton(
                    onClick = { msg.id?.let { onQueueMove(it, targetKind, null) } },
                    enabled = queueKindToggleEnabled(msg, busy),
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Text(
                        queueKindToggleLabel(msg),
                        fontSize = 11.sp,
                        color = if (queueKindToggleEnabled(msg, busy)) c.primary else c.secondary,
                        modifier = Modifier.semantics { contentDescription = queueKindToggleDescription(msg) },
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (supportsReorder) {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                    tooltip = { PlainTooltip { Text(t("queue.moveUpTitle"), fontSize = 12.sp) } },
                    state = rememberTooltipState(),
                ) {
                    IconButton(
                        onClick = { msg.id?.let { onQueueMove(it, msg.kind, msg.index - 1) } },
                        enabled = queueMoveEnabled(msg, -1, kindCount, busy),
                        modifier = Modifier.heightIn(min = 40.dp).widthIn(min = 40.dp),
                    ) {
                        Icon(
                            Icons.Outlined.KeyboardArrowUp,
                            contentDescription = t("queue.moveUpDesc", "text" to queueDisplayText(msg.text)),
                            tint = if (queueMoveEnabled(msg, -1, kindCount, busy)) c.primary else c.secondary,
                        )
                    }
                }
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                    tooltip = { PlainTooltip { Text(t("queue.moveDownTitle"), fontSize = 12.sp) } },
                    state = rememberTooltipState(),
                ) {
                    IconButton(
                        onClick = { msg.id?.let { onQueueMove(it, msg.kind, msg.index + 1) } },
                        enabled = queueMoveEnabled(msg, 1, kindCount, busy),
                        modifier = Modifier.heightIn(min = 40.dp).widthIn(min = 40.dp),
                    ) {
                        Icon(
                            Icons.Outlined.KeyboardArrowDown,
                            contentDescription = t("queue.moveDownDesc", "text" to queueDisplayText(msg.text)),
                            tint = if (queueMoveEnabled(msg, 1, kindCount, busy)) c.primary else c.secondary,
                        )
                    }
                }
            }
            TextButton(onClick = { onQueueEdit(msg.kind, msg.index, msg.text) }, enabled = !busy && !msg.locked) {
                Text(t("ui.edit"), fontSize = 12.sp, color = c.primary)
            }
            TextButton(onClick = { onQueueRemove(msg.kind, msg.index) }, enabled = !busy && !msg.locked) {
                Text(t("ui.recall"), fontSize = 12.sp, color = c.warn)
            }
        }
    }
}

/**
 * queue-reorder-r1：首次改序/切 kind 的丢失面确认对话框（同 web `#queue-warn` 文案）；
 * 「不再提示」勾选确认后由 ViewModel 落 prefs（`queueReorderWarned`）。
 */
@Composable
private fun QueueReorderWarnDialog(
    onConfirm: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var dontAsk by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("queue.reorderWarn"), fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = dontAsk, onCheckedChange = { dontAsk = it })
                    Text(
                        t("queue.reorderWarnDontAsk"),
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { dontAsk = !dontAsk },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(dontAsk) }) { Text(t("queue.reorderWarnOk")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t("common.cancel")) }
        },
    )
}

/** 面板里的一行：40dp 行高 + Icon + Text（[trailing] 是右侧次要信息，如当前模型）。 */
@Composable
private fun ComposerPanelRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    trailing: String? = null,
    onClick: () -> Unit,
) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = COMPOSER_PANEL_ROW)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = c.secondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 14.sp, color = c.onBackground)
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            Text(
                trailing,
                fontSize = 12.sp,
                color = c.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 「推理强度」行：同一行里放单行横滑 chips，点一个即选中该档（面板随后收起）。 */
@Composable
private fun ComposerPanelReasoningRow(
    thinkingLevel: String,
    thinkingLevels: List<String>,
    onSelectThinking: (String) -> Unit,
) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = COMPOSER_PANEL_ROW)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Psychology,
            contentDescription = null,
            tint = c.secondary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(t("composer.panel.reasoning"), fontSize = 14.sp, color = c.onBackground)
        Spacer(Modifier.width(10.dp))
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            thinkingLevels.forEach { level ->
                val active = level == thinkingLevel
                Surface(
                    onClick = { onSelectThinking(level) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (active) c.userBubble else c.surface,
                ) {
                    Text(
                        reasoningLabel(level),
                        fontSize = 12.sp,
                        color = if (active) c.primary else c.secondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

/**
 * 短暂悬浮气泡（本例从 C-1 模式键气泡抽成通用小件）：调用方只传文案，自动收起由调用方
 * 按 [MODE_HINT_MS] / [DRAWER_HINT_MS] 计时；不复用 [NoticeBanner]/uiNotice —— 那是服务端/错误
 * 常驻提示通道，语义不同（drawer-toolbar-parity-r1）。
 */
@Composable
private fun HintBubble(text: String, modifier: Modifier = Modifier) {
    val c = LocalPiColors.current
    Surface(modifier = modifier, shape = RoundedCornerShape(14.dp), color = c.onBackground) {
        Text(
            text,
            fontSize = 12.sp,
            color = c.surface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

/**
 * 模式键切换后的气泡（C-1）：文案来自 [sendModeHint]，停留 [MODE_HINT_MS] 后由 InputBar 的 LaunchedEffect 收起。
 * 不复用 uiNotice 横幅——那是服务端提示通道，语义不同。
 */
@Composable
private fun ModeHintBubble(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { HintBubble(text) }
}

/* ------------------------------- Drawer ------------------------------- */

/** 抽屉列表一帧的滚动/布局快照：滚动态 + 首可见位置 + 可达滚动余量（供纯状态机消费）。 */
private data class DrawerScrollTick(
    val scrolling: Boolean,
    val index: Int,
    val offset: Int,
    val room: Int,
)

@Composable
private fun DrawerContent(
    st: UiState,
    /** 抽屉开关态（modal 抽屉自身状态）：关闭瞬间记锚点、打开后按 key 恢复（ui-r17 T3）。 */
    open: Boolean,
    /** 上一次关闭时记下的滚动锚点（null = 还没开关过）。 */
    anchor: DrawerAnchor?,
    onRecordAnchor: (DrawerAnchor) -> Unit,
    searchQuery: String,
    searchVisible: Boolean,
    /** 工作区自定义分组当前 tab（workspace-groups-r1 X19，内存态）。 */
    activeGroupTab: String,
    onSelectGroupTab: (String) -> Unit,
    onRenameGroup: (String, String) -> Unit,
    onReorderGroup: (String, Int) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onCreateGroup: () -> Unit,
    /** 分组维护：打开「选择已有工作区」多选弹层（web-group-ux-r2 ①；空组引导卡与组菜单共用）。 */
    onAddWorkspaces: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onNewChat: (String?) -> Unit,
    onOpen: (SessionItem) -> Unit,
    /** 血缘徽标按 id 切会话（PLAN r6-compat §3）：父/子不在本组时也能跳。 */
    onOpenSessionById: (String) -> Unit,
    onSessionMenu: (SessionItem, IntOffset) -> Unit,
    onWorkspaceMenu: (Workspace, Int, IntOffset) -> Unit,
    onToggleSession: (SessionItem) -> Unit,
    onSelectAllSessions: (List<String>) -> Unit,
    onCancelSelection: () -> Unit,
    onShareSessions: () -> Unit,
    onDeleteSessions: () -> Unit,
    onExpandWorkspace: (Workspace) -> Unit,
    /** 组内「加载更早会话」（dispatch-r11 A1）：按工作区路径走服务端 cwd+before 分页。 */
    onLoadOlderSessions: (String) -> Unit,
    onToggleCollapsed: (String) -> Unit,
    /** 固定 / 取消固定会话（PLAN pin-reorder-r1 P-1；菜单在 MainScreen 的上下文菜单里）。 */
    onTogglePinSession: (String) -> Unit,
    /** 固定 / 取消固定工作区（传原始 path，VM 统一成 canonical）。 */
    onTogglePinWorkspace: (String) -> Unit,
    onAddWorkspace: () -> Unit,
    onSettings: () -> Unit,
    /** 排序三档循环（ui-r18 T3）：标题行图标键 → VM 写 prefs 后回流。 */
    onCycleWorkspaceSort: () -> Unit,
    /** 刷新会话列表（android-jump-refresh-r1 F4）：同时刷 sessions + serverWorkspaces，loading 时转圈并禁用。 */
    onRefreshDrawer: () -> Unit,
    /** 一键已读（顶部会话工作区管理按钮）：把所有会话的本地已读时间戳推到最新。 */
    onMarkAllRead: () -> Unit = {},
    onListScroll: () -> Unit,
) {
    val c = LocalPiColors.current
    val sortMode = st.workspaceSortMode
    // B-18（R-1）：搜索状态只认 DrawerSearch.kt#drawerSearchState（收起保词、清空键只看 query 非空）。
    val searchState = remember(searchVisible, searchQuery) { drawerSearchState(open = searchVisible, query = searchQuery) }
    // B-14（U8=A）：抽屉工具栏活跃计数 N/M（纯函数 LiveSlot.kt#liveSlotView；cap=0 不除零/不判满）。
    val liveSettings = st.activeSettings.takeIf { it.hostId == st.activeHostId }?.settings
    val liveCount = liveSettings?.liveCount ?: st.sessions.count { effectiveLiveness(it) == LIVENESS_ACTIVE }
    val liveCap = liveSettings?.effectiveValue ?: liveSettings?.liveCap ?: 0
    val liveSlot = remember(liveCount, liveCap) { liveSlotView(liveCount, liveCap) }
    // 抽屉工作区工具栏气泡（drawer-toolbar-parity-r1）：三个按钮均仅图标，点击/切档后短暂悬浮气泡
    // （1.5 s 对齐 web toast(workspaceSortLabel(next), 1500)；不复用 uiNotice 常驻横幅）。
    var drawerHint by remember { mutableStateOf<String?>(null) }
    var drawerHintSeq by remember { mutableStateOf(0) }
    val showDrawerHint: (String) -> Unit = { text ->
        drawerHint = text
        drawerHintSeq += 1
    }
    LaunchedEffect(drawerHintSeq) {
        if (drawerHintSeq == 0) return@LaunchedEffect
        delay(DRAWER_HINT_MS)
        drawerHint = null
    }
    // 排序键仍直连 onCycleWorkspaceSort：模式回流变化即弹当前档位文案（workspaceSortLabel）。
    var lastSortMode by remember { mutableStateOf(sortMode) }
    LaunchedEffect(sortMode) {
        if (sortMode != lastSortMode) {
            lastSortMode = sortMode
            showDrawerHint(workspaceSortLabel(sortMode))
        }
    }
    // 刷新键：点击立即「正在刷新…」，loading 起→落且成功时「已刷新」；失败留给既有错误横幅（不冒充成功）。
    var refreshHintArmed by remember { mutableStateOf(false) }
    var refreshSawLoading by remember { mutableStateOf(false) }
    LaunchedEffect(st.sessionsLoading) {
        if (!refreshHintArmed) return@LaunchedEffect
        if (st.sessionsLoading) {
            refreshSawLoading = true
        } else if (refreshSawLoading) {
            refreshHintArmed = false
            refreshSawLoading = false
            drawerRefreshDoneHint(st.serverOk)?.let(showDrawerHint)
        }
    }
    LaunchedEffect(refreshHintArmed) {
        if (!refreshHintArmed) return@LaunchedEffect
        delay(10_000L)
        if (refreshHintArmed && !refreshSawLoading) refreshHintArmed = false
    }
    val groups = remember(
        st.sessions, st.workspaces, st.serverWorkspaces, searchQuery, st.home, st.sessionOrder, st.recentReport,
        st.activeCwd, st.recentCwds, st.workspaceSortMode, st.workspaceGroups, activeGroupTab,
    ) {
        val all = buildWorkspaceGroups(
            st.sessions, st.workspaces, st.serverWorkspaces, searchQuery, st.home, st.sessionOrder,
            st.activeCwd, st.recentCwds, st.workspaceSortMode, st.recentReport,
        )
        // workspace-groups-r1 G2/G3/G4：非搜索态先按分组 tab 过滤，再排序/固定置顶；搜索态跨全部分组。
        if (searchQuery.isNotBlank()) all else {
            val tab = resolveGroupTab(st.workspaceGroups, activeGroupTab)
            all.filter { workspaceInGroupTab(st.workspaceGroups, tab, it.workspace.path) }
        }
    }
    val searching = searchQuery.isNotBlank()
    // web-group-ux-r2 ⑤：当前 tab 是自定义组（且非搜索态）时记住它，用于空组引导卡与空态判据。
    val selectedCustomGroup = if (searchQuery.isBlank()) {
        val tab = resolveGroupTab(st.workspaceGroups, activeGroupTab)
        st.workspaceGroups.firstOrNull { it.id == tab }
    } else null
    // ui-r16 R2：每个工作区只给**最新那一条**已完成会话绿点（不追溯）。整张列表算一次，按 id 交给行。
    val newestSessionIds = remember(st.sessions, st.home) {
        newestIdsByWorkspace(st.sessions, st.home)
    }
    // 固定工作区（PLAN pin-reorder-r1 P-2）：分档前先按 pins 顺序摘出来，置顶区不分档、排在「最近」之前。
    // 组内会话置顶在 workspaceGroup 里做（P-1：只在**所属组内**提，不跨组搬）。
    val orderedGroups = remember(groups, st.pinnedWorkspaces) {
        pinnedFirst(groups, st.pinnedWorkspaces) { it.workspace.path }
    }
    val pinnedGroups = remember(orderedGroups, st.pinnedWorkspaces) {
        val pinSet = st.pinnedWorkspaces.toSet()
        orderedGroups.filter { it.workspace.path.isNotBlank() && it.workspace.path in pinSet }
    }
    val unpinnedGroups = remember(groups, st.pinnedWorkspaces) {
        val pinSet = st.pinnedWorkspaces.toSet()
        groups.filterNot { it.workspace.path in pinSet }
    }
    // 搜索命中的工作区（名称/路径，PLAN workspace-search-r1 §2.2）：单独一组置顶，
    // 这样「只在工作区名里出现的词」也能搜到，不依赖它恰好有会话标题匹配。
    // mobile-r14 #9：按 canonical path 去重（`~/work` 与 `/home/me/work` 不能算两个）。
    val workspaceMatches = remember(st.workspaces, searchQuery, st.home) {
        searchWorkspaceMatches(st.workspaces, searchQuery, st.home)
    }
    // 服务端口径的会话数 / 最后使用（含本页没载入的老会话）。
    val serverByPath = remember(st.serverWorkspaces, st.home) {
        // mobile-r14 #9：服务端汇总也按 canonical path 去重（同 path 取 lastUsedAt 最新）
        val byPath = LinkedHashMap<String, ServerWorkspace>()
        st.serverWorkspaces.forEach { ws ->
            val canonical = canonicalWorkspacePath(ws.path, st.home).ifBlank { ws.path }
            val prev = byPath[canonical]
            if (prev == null || ws.lastUsedMs > prev.lastUsedMs) byPath[canonical] = ws
        }
        byPath
    }
    // drawer-jank-r1 H7：搜索态每个可见工作区行要显示「本地会话数」。分组阶段就一次算好，
    // 不在 item 组合体内对 st.sessions 再扫 O(可见行 × N) 遍 canonicalWorkspacePath。
    val sessionCountByCwd = remember(st.sessions, st.home) {
        val counts = HashMap<String, Int>()
        st.sessions.forEach { s ->
            val path = canonicalWorkspacePath(s.cwd, st.home)
            counts[path] = (counts[path] ?: 0) + 1
        }
        counts
    }
    // 组内「加载更早会话」：服务端每个 cwd 的会话数（/v1/workspaces，canonical path 口径）。
    val serverSessionCounts = remember(serverByPath) { serverByPath.mapValues { it.value.sessions } }
    // 折叠状态只活在会话里、不写 prefs（PLAN §1.4）：值 = 已展开的档位名。
    var expandedTiers by rememberSaveable { mutableStateOf(listOf<String>()) }
    // 契约 A：「已标记不活跃」折叠段默认收起（本屏态，不写 prefs）；搜索非空时强制展开。
    var inactiveExpanded by rememberSaveable { mutableStateOf(false) }
    // 分档基准时刻：列表/顺序变化时重取一次就够（PLAN §1.6：nowMs 现取，档位边界跨过才会移动）。
    val nowMs = remember(st.sessions, st.sessionOrder) { System.currentTimeMillis() }
    // 新会话 `new` 徐标 30 s 到期：没有时钟就不会重组，所以只要还有一个未过期的 id 就跑 1 s 节拍器。
    var badgeNowMs by remember { mutableLongStateOf(nowMs) }
    LaunchedEffect(st.recentlyAdded) {
        while (st.recentlyAdded.values.any { System.currentTimeMillis() - it < NEW_SESSION_BADGE_MS }) {
            badgeNowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    // id → 行：血缘徽标要把父/子 id 换成标题（不在已载入列表里就退化成短 id，见 lineageChips）。
    val sessionById = remember(st.sessions) { st.sessions.associateBy { it.id } }
    // 分档用**提交时冻结的 rank**（组内最新会话 rank 的最大值），不用实时 updatedAt：
    // 否则同一会话会在「最近 / 7 天」两档间来回跳（PLAN §1.6）。
    val tierSections = remember(unpinnedGroups, nowMs) {
        unpinnedGroups.groupBy { workspaceTier(it.rankMs, nowMs) }
    }
    // 一级横幅「加载更早工作区（不活跃 N 个）」：复用 workspaceTier 的 DORMANT 档（dispatch-r11 A1）。
    val dormantCount = remember(unpinnedGroups, st.pinnedWorkspaces, nowMs) {
        dormantWorkspaceCount(unpinnedGroups, st.pinnedWorkspaces.toSet(), nowMs)
    }
    val dormantTiers = remember(unpinnedGroups, nowMs) {
        unpinnedGroups.map { workspaceTier(it.rankMs, nowMs) }.filter { it != WorkspaceTier.RECENT }.toSet()
    }
    val allDormantExpanded = dormantTiers.isNotEmpty() && dormantTiers.all { it.name in expandedTiers }
    // ui-r17 T3：抽屉行序列的唯一真源（UI 照它渲染、锚点照它的 key 恢复 —— 同一份 key，不会漂）。
    val rows = remember(
        searching, workspaceMatches, pinnedGroups, tierSections, orderedGroups, expandedTiers,
        st.collapsedWorkspaces, st.pinnedSessions, st.pinnedWorkspaces, st.activeCwd, searchQuery,
        inactiveExpanded, st.groupPages, serverSessionCounts,
    ) {
        drawerRows(
            searching = searching,
            workspaceMatches = workspaceMatches,
            pinnedGroups = pinnedGroups,
            recentGroups = tierSections[WorkspaceTier.RECENT].orEmpty(),
            dormantSections = listOf(
                WorkspaceTier.DORMANT_7D to tierSections[WorkspaceTier.DORMANT_7D].orEmpty(),
                WorkspaceTier.DORMANT_30D to tierSections[WorkspaceTier.DORMANT_30D].orEmpty(),
            ),
            orderedGroups = orderedGroups,
            expandedTiers = expandedTiers,
            collapsedPaths = st.collapsedWorkspaces,
            pinnedSessionIds = st.pinnedSessions,
            pinnedWorkspacePaths = st.pinnedWorkspaces,
            activeCwd = st.activeCwd,
            searchBlank = searchQuery.isBlank(),
            inactiveExpanded = inactiveExpanded,
            serverSessionCounts = serverSessionCounts,
            groupPages = st.groupPages,
        )
    }
    // 会话列表滚动状态必须留在 DrawerContent，头部逐级收起只读它，避免整块重组丢掉滚动位置。
    val listState = rememberLazyListState()
    val locateScope = rememberCoroutineScope()
    // ui-r17 T3：位置按 **item key** 记，不按 index。
    // 关闭抽屉瞬间记首可见行 key（index/offset 只作回落）；打开后等刷新/重排落地，再按 key 找回那一行。
    // 保留 F3「一开就刷新」的新鲜度，去掉的是「刷新把用户位置冲掉」。
    val rowsNow = rememberUpdatedState(rows)
    val loadingNow = rememberUpdatedState(st.sessionsLoading)
    // R3（user-todo-20261222-r2）：顶栏（π 圆标 / Pi / 状态点 / ⋮ 设置）随滚动方向收起与唤回。
    // 判据是纯函数（DrawerTopBar.kt），这里只存折叠态；不在组合期读滚动元数据（同 H4' 口径）。
    var topBarScroll by remember { mutableStateOf(DrawerTopBarCollapse()) }
    // 0 = 顶部（三行全在）；1 = 已收起「新建工作区」；2 = 只剩常驻的搜索行。
    // 与顶栏共用同一套「可达滚动余量」门槛，避免分档收起自身撑大 viewport 后把位置 clamp 回去。
    var headerLevel by remember { mutableIntStateOf(0) }
    var drawerListHeightPx by remember { mutableIntStateOf(0) }
    val collapseRoomReservePx = with(LocalDensity.current) { DRAWER_COLLAPSE_ROOM_RESERVE_DP.dp.roundToPx() }
    LaunchedEffect(open) {
        if (!open) {
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull()
            val visibleKey = info?.key as? String
            if (visibleKey != null) {
                onRecordAnchor(
                    // 位置参数：key 本身已带命名空间前缀（s-/ws-/more-/ws-tier-/ws-hit-），见 DrawerRow。
                    DrawerAnchor(visibleKey, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                )
            }
            return@LaunchedEffect
        }
        // 每次打开抽屉先让顶栏展开（按锚点恢复是程序滚动，不是用户往下滚）。
        topBarScroll = DrawerTopBarCollapse()
        headerLevel = 0
        val saved = anchor ?: return@LaunchedEffect
        // 等本次打开的 force 刷新 + 顺序提交落地（行序列与已测量行数一致且不在加载），最多 ~1.5 s。
        var frames = 0
        while (frames < 90 && (loadingNow.value || listState.layoutInfo.totalItemsCount != rowsNow.value.size)) {
            withFrameNanos { }
            frames++
        }
        // 用户在这一秒里已经开始自己滚了 ⇒ 别把他拽回来（恢复只服务「打开时位置丢了」）。
        if (listState.isScrollInProgress) return@LaunchedEffect
        val target = planDrawerRestore(rowsNow.value.map { it.key }, saved.key, saved.index)
        runCatching { listState.scrollToItem(target, saved.offset) }
        // 恢复完按当前位置重新定锚：恢复到的位置不算「下滚」，顶栏仍展开；之后用户再下滚才收起。
        topBarScroll = DrawerTopBarCollapse(
            collapsed = false,
            anchorIndex = listState.firstVisibleItemIndex,
            anchorOffset = listState.firstVisibleItemScrollOffset,
        )
    }
    // r9 P2-12-2：上下文菜单挂在 Popup 上不感知滚动；列表一动就销毁，免得菜单漂在错位置
    // （网页在 pointerdown/blur/Escape/滚动/resize 五条件下都会关菜单）。
    // drawer-jank-r1 H4'：滚动状态只在协程里读（snapshotFlow）。旧写法把 `listState.isScrollInProgress`
    // 当 LaunchedEffect 的 key ⇒ 它在**组合期**被求值，每个 fling 起手/停止都重组整个 DrawerContent。
    LaunchedEffect(Unit) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { scrolling -> if (scrolling) onListScroll() }
    }
    // R3：只在用户真在滚动（isScrollInProgress）时按位移方向推进顶栏折叠态 —— 行重排/恢复/搜索回顶的
    // 程序滚动不误触顶栏；推进本身在协程里做（snapshotFlow），组合期不做滚动推理、不重组列表。
    // 同时每帧算「可达滚动余量」：折叠前要求余量够（避免收起自身把位置 clamp 到底 → 被当成上滑唤回），
    // 余量 0（已在底部）时的位置回跳只重新定锚、不改折叠态；手势结束（!scrolling）只 settle 定锚点。
    LaunchedEffect(collapseRoomReservePx) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            DrawerScrollTick(
                scrolling = listState.isScrollInProgress,
                index = listState.firstVisibleItemIndex,
                offset = listState.firstVisibleItemScrollOffset,
                room = drawerScrollRoomForwardPx(
                    lastVisibleIndex = last?.index ?: -1,
                    totalItemsCount = info.totalItemsCount,
                    lastVisibleItemOffset = last?.offset ?: 0,
                    lastVisibleItemSize = last?.size ?: 0,
                    viewportHeightPx = drawerListHeightPx,
                    afterContentPaddingPx = info.afterContentPadding,
                ),
            )
        }.collect { tick ->
            if (tick.scrolling) {
                topBarScroll = stepDrawerTopBarCollapse(topBarScroll, tick.index, tick.offset, tick.room, collapseRoomReservePx)
            } else {
                topBarScroll = settleDrawerTopBarCollapse(topBarScroll, tick.index, tick.offset)
            }
            headerLevel = stepDrawerHeaderLevel(headerLevel, tick.index, tick.offset, tick.room, collapseRoomReservePx)
        }
    }
    // 点状态点开详情弹窗（点整行仍进设置页）。
    var showServerStatus by remember { mutableStateOf(false) }
    LaunchedEffect(searchQuery) {
        if (searchQuery.isNotBlank()) {
            // 搜索结果换了一批：等这一帧新列表落地再回顶，否则滚的还是旧列表（等同没滚）
            withFrameNanos { }
            runCatching { listState.scrollToItem(0) }
        }
    }
    val statusColor = serverStatusColor(st, c)
    // R3：顶栏显示判据；搜索态（输入框展开或有检索词）与多选工具条期间强制显示（⋮ 设置/状态点仍可达）。
    val selectionBarVisible = selectionToolbarVisible(st.sessionSelection, st.selectedSessionIds.size)
    val topBarVisible = drawerTopBarVisible(
        topBarScroll,
        searchActive = searchState.open || searching,
        selecting = selectionBarVisible,
    )
    // 抽屉底部的「服务器设置」行必须贴住导航条上沿，不多留一条空带：
    // 旧版为了绕开这台机器（HUAWEI ELS-AN00）窗口/无障碍边界把最后一行「切掉」的现象，
    // 在这里硬加了 48dp 底边距 —— 真机上是「底栏悬空」，还白吃 48dp 列表高度（用户反馈）。
    // 正确的做法只有一条：`navigationBarsPadding()` 预留一次手势条高度（insets 由系统给），
    // 不再叠第二层固定 padding。会话列表仍是 weight(1f)，footer 高度就是行本身。
    // drawer-toolbar-parity-r1：外层 Box 只为给工具栏短暂气泡做底部居中悬浮叠层（不改变原有
    // Column 的 bottomNavInset/footer 贴底口径，也不占列表布局）。
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().bottomNavInset()) {
        // R3：往下滚时顶栏（π 圆标 / Pi / 状态点 / ⋮ 设置）随高度收拢隐藏；上滑或回顶则重新展开。
        AnimatedVisibility(visible = topBarVisible) {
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
                if (!selectionBarVisible) {
                    // settings-dot-r1（用户 2026-12-13 15:53）：连接状态点从 ⋮ 菜单里搬出来，常驻顶栏；
                    // 点它 = 看服务器状态详情（原菜单第二项的能力不丢）。
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { showServerStatus = true }
                            .semantics { contentDescription = Strings.t("ui.serverStatus") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    // settings-dot-r1：⋮ 直接进服务器设置，不再先展开两项菜单（省一次展开）。
                    DrawerOverflowMenu(onSettings = onSettings)
                }
            }
        }
        if (selectionBarVisible) {
            SelectionToolbar(
                countLabel = t("ui.selectedCount", "n" to st.selectedSessionIds.size),
                onSelectAll = { onSelectAllSessions(groups.flatMap { it.sessions }.map { s -> s.id }) },
                onCancel = onCancelSelection,
            )
        } else {
            // 从上到下：开启新对话 → 新建工作区 → 搜索历史对话；滚动时从下往上逐级收起，搜索行常驻。
            AnimatedVisibility(visible = headerLevel < 2) {
                // D1=A（与顶栏 ＋ 同语义）：在当前上下文直接新建（activeCwd → 上次 cwd）。
                DrawerAction(t("drawer.newChat"), Icons.Outlined.Add) { onNewChat(null) }
            }
            AnimatedVisibility(visible = headerLevel < 1) {
                DrawerAction(t("drawer.newWorkspace"), Icons.Outlined.CreateNewFolder) { onAddWorkspace() }
            }
            DrawerAction(t("drawer.search"), Icons.Outlined.Search) { onToggleSearch() }
            if (searchState.open) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    placeholder = { PiPlaceholder(UiCopy.searchSessions, fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 14.sp),
                    trailingIcon = {
                        if (searchState.clearVisible) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = UiCopy.clearSearch, tint = c.secondary)
                            }
                        }
                    },
                )
            }
            if (searchQuery.isBlank()) {
                WorkspaceGroupTabsRow(
                    st = st,
                    activeTab = activeGroupTab,
                    newestSessionIds = newestSessionIds,
                    onSelect = onSelectGroupTab,
                    onRenameGroup = onRenameGroup,
                    onReorderGroup = onReorderGroup,
                    onDeleteGroup = onDeleteGroup,
                    onCreate = onCreateGroup,
                    onAddWorkspaces = onAddWorkspaces,
                )
            }
        }
        HorizontalDivider(Modifier.padding(top = 4.dp), color = c.outline)
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (searchQuery.isBlank()) t("drawer.workspaces") else t("drawer.searchResults"),
                fontSize = 11.sp,
                color = c.secondary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                liveSlot.text,
                fontSize = 11.sp,
                color = if (liveSlot.full) c.warn else c.secondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { onSettings() }
                    .semantics { contentDescription = Strings.t("drawer.liveSlot", "slot" to liveSlot.text) }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            Spacer(Modifier.weight(1f))
            // 排序三档（ui-r18 T3）：只在非搜索态出现（搜索按相关度，不写回模式）。
            // drawer-toolbar-parity-r1：三个键统一仅图标（排序键不再常驻 sortMode.label），点击/切档
            // 以同款短暂悬浮气泡说明作用/当前档位；不可见文案仍走 contentDescription。
            if (searchQuery.isBlank()) {
                // 一键已读（顶部会话工作区管理）：把全部会话标为已读（只动本地 readAt）。
                IconButton(
                    onClick = {
                        onMarkAllRead()
                        showDrawerHint(Strings.t("drawer.markAllRead.done"))
                    },
                    modifier = Modifier.size(32.dp).semantics { contentDescription = Strings.t("drawer.markAllRead") },
                ) {
                    Icon(
                        Icons.Outlined.DoneAll,
                        contentDescription = null,
                        tint = c.secondary,
                        modifier = Modifier.size(17.dp),
                    )
                }
                IconButton(
                    onClick = onCycleWorkspaceSort,
                    modifier = Modifier.size(32.dp).semantics { contentDescription = workspaceSortLabel(sortMode) },
                ) {
                    Icon(
                        Icons.Outlined.SwapVert,
                        contentDescription = null,
                        tint = c.secondary,
                        modifier = Modifier.size(17.dp),
                    )
                }
                // 刷新会话列表（android-jump-refresh-r1 F4）：不改排序键语义，只触发一次抽屉刷新；
                // loading 时转圈并禁用，避免连点并发刷。
                IconButton(
                    onClick = {
                        showDrawerHint(drawerRefreshStartHint())
                        refreshHintArmed = true
                        refreshSawLoading = false
                        onRefreshDrawer()
                    },
                    enabled = !st.sessionsLoading,
                    modifier = Modifier.size(32.dp).semantics { contentDescription = Strings.t("drawer.refresh") },
                ) {
                    if (st.sessionsLoading) {
                        CircularProgressIndicator(
                            Modifier.size(17.dp),
                            color = c.primary,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = null,
                            tint = c.secondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }

        if (groups.isEmpty() && workspaceMatches.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (st.sessionsLoading) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = c.primary, strokeWidth = 2.dp)
                } else if (selectedCustomGroup != null) {
                    // web-group-ux-r2 ⑤：空态判据 = 当前 tab 过滤后的可见集合（不是全局会话数）。
                    GroupEmptyGuide(
                        title = t("drawer.groupEmptyTitle"),
                        hint = t("drawer.groupEmptyHint"),
                        action = t("drawer.groupEmptyAdd"),
                        onAdd = { onAddWorkspaces(selectedCustomGroup.id) },
                    )
                } else {
                    Text(
                        if (searchQuery.isBlank()) t("drawer.emptyNoSessions") else t("drawer.emptyNoMatch"),
                        fontSize = 13.sp,
                        color = c.secondary,
                    )
                }
            }
        } else {
            // 顶/底边缘渐隐：滚到一半的工作区头或会话行不再贴着「工作区」标签、底部分隔线硬切。
            val scrolledBack by remember {
                derivedStateOf {
                    listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
                }
            }
            val scrolledForward by remember { derivedStateOf { listState.canScrollForward } }
            Box(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize().onSizeChanged { drawerListHeightPx = it.height },
                state = listState,
                contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
            ) {
                // 一个工作区 = 头部一行 + 它的会话（折叠/预览条数与会话行本身的交互都不变）。
                // ui-r17 T3：行序列来自纯函数 drawerRows()（与锚点恢复同一份 key 真源）。
                rows.forEach { row ->
                    item(key = row.key) {
                        when (row) {
                            is DrawerRow.SearchHead -> DrawerGroupLabel(t("drawer.workspaces"))
                            is DrawerRow.WorkspaceHit -> WorkspaceSearchRow(
                                workspace = row.workspace,
                                server = serverByPath[row.workspace.path],
                                localSessions = sessionCountByCwd[row.workspace.path] ?: 0,
                                nowMs = nowMs,
                                onClick = { onExpandWorkspace(row.workspace) },
                            )
                            is DrawerRow.WorkspaceHead -> WorkspaceHeader(
                                workspace = row.workspace,
                                active = row.active,
                                sessions = row.sessions,
                                readAt = st.readAt,
                                newestSessionIds = newestSessionIds,
                                currentId = st.currentId,
                                pinned = row.pinned,
                                collapsed = row.collapsed,
                                onToggleCollapsed = { onToggleCollapsed(row.workspace.path) },
                                onNewChat = { onNewChat(row.workspace.path) },
                                onViewAll = { onExpandWorkspace(row.workspace) },
                                onOpenMenu = { anchor -> onWorkspaceMenu(row.workspace, row.sessions.size, anchor) },
                            )
                            is DrawerRow.SessionLine -> {
                                val s = row.session
                                SessionRow(
                                    session = s,
                                    active = s.id == st.currentId,
                                    pinned = s.id in st.pinnedSessions,
                                    readAtMs = st.readAt[s.id] ?: 0L,
                                    isNewestInWorkspace = s.id in newestSessionIds,
                                    selecting = st.sessionSelection,
                                    selected = s.id in st.selectedSessionIds,
                                    lineageChips = lineageChips(s) { pid -> sessionById[pid]?.title },
                                    onOpenLineage = onOpenSessionById,
                                    isNew = st.recentlyAdded[s.id]?.let { badgeNowMs - it < NEW_SESSION_BADGE_MS } == true,
                                    subagentBadge = if (s.id == st.currentId) st.subagentBadge else "",
                                    onClick = { if (sessionRowTap(st.sessionSelection) == SessionRowTap.TOGGLE) onToggleSession(s) else onOpen(s) },
                                    onLongClick = { anchor -> onSessionMenu(s, anchor) },
                                )
                            }
                            is DrawerRow.MoreSessions -> ShowAllSessionsRow(count = row.count) {
                                onExpandWorkspace(row.workspace)
                            }
                            is DrawerRow.MoreSessionsInGroup -> GroupOlderRow(row) {
                                onLoadOlderSessions(row.workspace.path)
                            }
                            is DrawerRow.TierHead -> DormantTierHeader(
                                label = t("ui.workspaceCountPrefix", "n" to row.count) + if (row.tier == WorkspaceTier.DORMANT_7D) {
                                    t("ui.tier7days")
                                } else {
                                    t("ui.tier30days")
                                },
                                expanded = row.expanded,
                                onToggle = {
                                    expandedTiers = if (row.expanded) expandedTiers - row.tier.name
                                    else expandedTiers + row.tier.name
                                },
                            )
                            is DrawerRow.InactiveHead -> DormantTierHeader(
                                label = t("ui.markedInactiveCount", "n" to row.count),
                                expanded = row.expanded,
                                onToggle = { if (!searching) inactiveExpanded = !inactiveExpanded },
                            )
                        }
                    }
                }
            }
            Box(
                Modifier.matchParentSize().drawWithContent {
                    drawContent()
                    val fade = 16.dp.toPx()
                    if (scrolledBack) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to c.surface, 1f to Color.Transparent,
                                startY = 0f, endY = fade,
                            ),
                            size = Size(size.width, fade),
                        )
                    }
                    if (scrolledForward) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent, 1f to c.surface,
                                startY = size.height - fade, endY = size.height,
                            ),
                            topLeft = Offset(0f, size.height - fade),
                            size = Size(size.width, fade),
                        )
                    }
                }
            )
            // 会话区悬浮按钮：立刻定位当前会话（重排/滚动后焦点丢了也能一步回到当前会话行；
            // 当前行被折叠/截断时退到所在工作区头行并展开）。
            val locateTarget = remember(rows, st.currentId) {
                val direct = locateSessionRowIndex(rows, st.currentId)
                if (direct >= 0) direct else locateWorkspaceHeadIndex(rows, st.currentId)
            }
            if (st.currentId != null && !selectionToolbarVisible(st.sessionSelection, st.selectedSessionIds.size) && locateTarget >= 0) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 14.dp)
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable {
                            val direct = locateSessionRowIndex(rows, st.currentId)
                            if (direct >= 0) {
                                locateScope.launch { runCatching { listState.scrollToItem(direct) } }
                            } else {
                                val headIdx = locateWorkspaceHeadIndex(rows, st.currentId)
                                val head = rows.getOrNull(headIdx) as? DrawerRow.WorkspaceHead
                                if (head != null && head.collapsed) onToggleCollapsed(head.workspace.path)
                                if (headIdx >= 0) {
                                    locateScope.launch {
                                        withFrameNanos { }
                                        runCatching { listState.scrollToItem(headIdx) }
                                    }
                                }
                            }
                        }
                        .semantics { contentDescription = Strings.t("drawer.locateCurrent") },
                    shape = CircleShape,
                    color = c.surfaceVariant,
                    shadowElevation = 4.dp,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.MyLocation,
                            contentDescription = null,
                            tint = c.primary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
            }
        }
        if (dormantCount > 0 && !allDormantExpanded) {
            // 一级横幅（dispatch-r11 A1 / D2）：不再是「加载全部会话」，而是「加载更早工作区
            // （不活跃 N 个）」——N 复用 workspaceTier 的 DORMANT 档；点击展开折叠的久未使用档。
            // 右侧 × 可以关掉这一行（用户不想每次开抽屉都被它顶住）；key 带 N ⇒ 工作区变了重新出现。
            var hintDismissed by rememberSaveable(dormantCount) {
                mutableStateOf(false)
            }
            if (!hintDismissed) {
                // intent:I-6（抽屉列表尾「加载更早工作区」，沿列表方向、非浮动）
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        olderWorkspaceBannerLabel(dormantCount),
                        fontSize = 11.sp,
                        color = c.secondary,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                expandedTiers = (expandedTiers + WorkspaceTier.DORMANT_7D.name + WorkspaceTier.DORMANT_30D.name).distinct()
                            }
                            .padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 8.dp),
                    )
                    IconButton(
                        onClick = { hintDismissed = true },
                        modifier = Modifier.padding(end = 8.dp).size(TOUCH_TARGET_MIN_DP.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = t("ui.dismissHint"),
                            tint = c.secondary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
        // ui-r18 T2：底部整行「服务器设置」删除（底部空间全给会话列表）；入口搬到标题行 ⋮。
        // 多选态的操作条不在此列（仍保留）。
        if (selectionToolbarVisible(st.sessionSelection, st.selectedSessionIds.size)) {
            HorizontalDivider(color = c.outline)
            SelectionActionBar(
                onShare = onShareSessions,
                onDelete = onDeleteSessions,
                onCancel = onCancelSelection,
            )
        }
    }
    drawerHint?.let { text ->
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp)) {
            HintBubble(text)
        }
    }
    }
    if (showServerStatus) {
        // B-22（R-6）：字段集合与掩码口径只认 ServerStatus.kt#serverStatusView（明文 token 不外泄）。
        val view = serverStatusView(
            serverOk = st.serverOk,
            checking = st.checking,
            error = st.error,
            token = st.token,
            baseUrl = st.baseUrl,
        )
        // 旧 4 态里的「未连上且无错」在纯函数并入 red；渲染层保留黄色（重连窗口）着色。
        val statusText = when (view.status) {
            SERVER_STATUS_GREEN -> t("ui.statusGreen")
            SERVER_STATUS_CHECKING -> t("ui.statusYellowChecking")
            else -> if (st.error == null) t("ui.statusYellowNoError") else t("ui.statusRed")
        }
        val statusDot = when {
            view.status == SERVER_STATUS_GREEN -> c.success
            view.status == SERVER_STATUS_CHECKING -> c.warn
            st.error == null -> c.warn
            else -> c.danger
        }
        AlertDialog(
            onDismissRequest = { showServerStatus = false },
            title = { Text(t("ui.serverStatus")) },
            text = {
                ScrollableDialogBody {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(statusDot))
                    StatRow(t("ui.address"), view.baseUrl.ifBlank { t("ui.unset") })
                    StatRow("Token", view.token.ifBlank { t("ui.none") })
                    StatRow(t("ui.lastError"), view.error.ifBlank { t("ui.none") })
                    StatRow(t("ui.currentColor"), statusText)
                }
            },
            confirmButton = {
                TextButton(onClick = { showServerStatus = false }) { Text(t("common.close"), color = c.primary) }
            },
        )
    }
}

/** 抽屉底部连接状态点：绿=已连接且未在检查；黄=检查中或未连上且无错（重连窗口）；红=未连上且有错。 */
private fun serverStatusColor(st: UiState, c: PiColors): Color = when {
    st.serverOk && !st.checking -> c.success
    st.checking || (!st.serverOk && st.error == null) -> c.warn
    else -> c.danger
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

/**
 * 抽屉标题行右侧的 ⋮（settings-dot-r1，用户 2026-12-13 15:53：「竖向的三个点直接进入服务器设置，
 * 省的一次展开」）：单动作按钮，点一下直接进设置页，不再弹「服务器设置 / 服务器状态」两项菜单。
 * 原来菜单里的两件东西都有新去处：
 *   1. 连接状态三色点（绿=已连接且不在检查 / 黄=检查中或未连上但无错 / 红=未连上且有错）
 *      ⇒ 常驻标题行「Pi」右侧，点它弹服务器状态详情；
 *   2. 主机地址 ⇒ 设置页里本来就有。
 *「文件」入口早已移除（文件浏览实现保留，但不再有抽屉入口）；附件 / 插件仍从输入栏 ＋ 面板进。
 */
@Composable
private fun DrawerOverflowMenu(onSettings: () -> Unit) {
    val c = LocalPiColors.current
    IconButton(onClick = onSettings, modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp)) {
        Icon(
            Icons.Outlined.MoreVert,
            contentDescription = t("ui.serverSettings"),
            tint = c.secondary,
            modifier = Modifier.size(18.dp),
        )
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
        TextButton(onClick = onSelectAll) { Text(t("common.selectAll"), fontSize = 13.sp) }
        TextButton(onClick = onCancel) { Text(t("common.cancel"), fontSize = 13.sp, color = c.secondary) }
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
        ) { Text(t("ui.generateShare"), fontSize = 14.sp) }
        TextButton(onClick = { confirmDelete = true }) {
            Text(t("ui.deleteSelected"), fontSize = 13.sp, color = c.danger)
        }
        TextButton(onClick = onCancel) { Text(t("common.cancel"), fontSize = 13.sp, color = c.secondary) }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(t("ui.deleteSelectedSessions")) },
            text = { Text(t("ui.deleteSelectedNote")) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(t("common.delete"), color = c.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(t("common.cancel")) }
            },
        )
    }
}

@Composable
private fun ShowAllSessionsRow(count: Int, onClick: () -> Unit) {
    val c = LocalPiColors.current
    Text(
        t("ui.viewAllCount", "n" to count),
        fontSize = 12.sp,
        color = c.secondary,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            // 缩进与同组会话行文字对齐（8+18 或 14+12 ≥ 24dp）
            .padding(start = 26.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
    )
}

/**
 * 工作区组内「加载更早会话」行（dispatch-r11 A1）：三态逐一分发（行内 loading / 可加载 / 已到底）。
 * 点击只走 [onLoadOlder]（`sessions(cwd=…, before=…)` 增量翻页，不再是一级全量拉取）。
 */
@Composable
private fun GroupOlderRow(row: DrawerRow.MoreSessionsInGroup, onLoadOlder: () -> Unit) {
    val c = LocalPiColors.current
    val label = when (row.phase) {
        GroupPagePhase.LOADING -> t("ui.loadingEllipsis")
        GroupPagePhase.MORE -> t("ui.loadOlderSessions", "loaded" to row.loaded, "total" to row.total)
        GroupPagePhase.DONE -> t("ui.allSessionsShown", "n" to row.total)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = row.phase == GroupPagePhase.MORE) { onLoadOlder() }
            .padding(start = 26.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.phase == GroupPagePhase.LOADING) {
            CircularProgressIndicator(
                Modifier.size(12.dp),
                color = c.primary,
                strokeWidth = 1.5.dp,
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(label, fontSize = 12.sp, color = c.secondary)
    }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WorkspaceHeader(
    workspace: Workspace,
    active: Boolean,
    sessions: List<SessionItem>,
    /** 会话已读时刻表（dispatch-r12 A3）：组头未读绿点与行内 UNREAD 同一口径（readAt + newest）。 */
    readAt: Map<String, Long>,
    /** 每个工作区最新会话 id（[newestIdsByWorkspace]）：组头绿点只看「最新那一条已完成未读」。 */
    newestSessionIds: Set<String>,
    /** 当前正在看的会话 id：与 web `newestUnreadIdsByWorkspace` 同口径，当前会话不挂组头绿点。 */
    currentId: String? = null,
    /** 固定工作区：行尾加 📌（PLAN pin-reorder-r1 P-2）。 */
    pinned: Boolean = false,
    collapsed: Boolean,
    onToggleCollapsed: () -> Unit,
    onNewChat: () -> Unit,
    onViewAll: () -> Unit,
    onOpenMenu: (IntOffset) -> Unit,
) {
    val c = LocalPiColors.current
    val count = sessions.size
    val press = remember { PressPointTracker() }
    // dispatch-r12 A3：组头状态指示器随 sessions/readAt/currentId/SSE patch 重算（纯函数 workspaceGroupIndicator）。
    val indicator = remember(sessions, readAt, newestSessionIds, currentId) {
        workspaceGroupIndicator(sessions, readAt, newestSessionIds, currentId)
    }
    // A1-a：长按用触点坐标，⋮ 用组件右下角，两者弹同一个上下文菜单。
    // B-20：长按阈值只认纯函数 WorkspaceMenu.kt#rowMenuTrigger（400ms）；与 ⋮ 同一目标。
    val onMenu: () -> Unit = {
        if (rowMenuTrigger(android.os.SystemClock.uptimeMillis() - press.downAt)) onOpenMenu(press.lastPress)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (active) c.surfaceVariant.copy(alpha = SURFACE_TINT_ALPHA) else Color.Transparent)
            // A1-a：长按工作区头 = 点右侧 ⋮，同一个锚定触点的上下文菜单（与会话长按同构）。
            .trackPressPoint(press)
            .combinedClickable(onClick = {}, onLongClick = onMenu)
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
                    // 1a：工作区副标题也走 `~` 缩写 + 末两段（窄屏不再只看到根前缀）
                    pathDisplayLabel(workspace.path, LocalPiHome.current),
                    fontSize = 10.sp,
                    color = c.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // dispatch-r12 A3：组头状态槽位（固定 16dp，不挤动标题与右侧控件）。
        // 有活跃（active/生成中）⇒ 蓝色转圈；否则有已完成未读 ⇒ 绿色圆点；否则空槽。
        Box(Modifier.size(SESSION_STATUS_SLOT_DP.dp), contentAlignment = Alignment.Center) {
            when (indicator) {
                WorkspaceHeaderIndicator.SPINNER -> CircularProgressIndicator(
                    Modifier.size(12.dp),
                    color = c.primary,
                    strokeWidth = 1.5.dp,
                )
                WorkspaceHeaderIndicator.UNREAD ->
                    Box(Modifier.size(6.dp).clip(CircleShape).background(c.success))
                WorkspaceHeaderIndicator.NONE -> Unit
            }
        }
        // 折叠箭头（从 ⋮ 菜单里挪出来的）,+ 的左边
        IconButton(onClick = onToggleCollapsed, modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp)) {
            Icon(
                if (collapsed) Icons.Outlined.ChevronRight else Icons.Outlined.ExpandMore,
                contentDescription = if (collapsed) t("ui.expandWorkspaceSessions") else t("ui.collapseWorkspaceSessions"),
                tint = c.secondary,
                modifier = Modifier.size(18.dp),
            )
        }
        if (workspace.path.isNotBlank()) {
            IconButton(onClick = onNewChat, modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp)) {
                Icon(Icons.Outlined.Add, contentDescription = t("ui.newChatInWorkspace"), tint = c.secondary, modifier = Modifier.size(17.dp))
            }
        }
        // 所有工作区都有 ⋮（含从 cwd 派生出来的、以及「未分类」）；菜单项落在同一个上下文菜单里，
        // 锚点用它自己的右下角（没有触点可锚）。
        IconButton(onClick = { onOpenMenu(press.tail()) }, modifier = Modifier.size(TOUCH_TARGET_MIN_DP.dp)) {
            Icon(Icons.Outlined.MoreVert, contentDescription = t("ui.workspaceOptions", "n" to count), tint = c.secondary, modifier = Modifier.size(17.dp))
        }
        if (pinned) {
            // 固定工作区的行尾徽标（与 ⋮ 同高的小片：13dp，c.primary）。
            Icon(
                Icons.Outlined.PushPin,
                contentDescription = t("ui.pinned"),
                tint = c.primary,
                modifier = Modifier.padding(start = 2.dp).size(13.dp),
            )
        }
    }
}

/**
 * 搜索结果顶部「工作区」组的一行（PLAN workspace-search-r1 §2.2）：点一下进该工作区的会话二级页。
 * 会话数优先用服务端汇总（含本页没载入的老会话），最后使用时间按相对时间给。
 */
@Composable
private fun WorkspaceSearchRow(
    workspace: Workspace,
    server: ServerWorkspace?,
    localSessions: Int,
    nowMs: Long,
    onClick: () -> Unit,
) {
    val c = LocalPiColors.current
    val count = server?.sessions?.takeIf { it > 0 } ?: localSessions
    val lastUsed = server?.lastUsedMs?.takeIf { it > 0L } ?: workspace.lastUsedMs
    val meta = buildString {
        append(t("ui.sessionCount", "n" to count))
        if (lastUsed > 0L) append(t("ui.lastUsedSuffix")).append(formatTimeRelMs(lastUsed, nowMs))
        if ((server?.live ?: 0) > 0) append(t("ui.runningSuffixShort"))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(workspaceColor(workspace.path)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                workspace.name.take(1).uppercase(),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                workspace.name,
                fontSize = 13.sp,
                color = c.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                pathDisplayLabel(workspace.path, LocalPiHome.current),
                fontSize = 10.sp,
                color = c.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(meta, fontSize = 10.sp, color = c.secondary, maxLines = 1)
    }
}

/** 抽屉列表内的小节标题（搜索时的「工作区」组）。 */
@Composable
private fun DrawerGroupLabel(text: String) {
    Text(
        text,
        fontSize = 11.sp,
        color = LocalPiColors.current.secondary,
        modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 2.dp),
    )
}

/** 折叠段头（「N 个工作区 · 7 天未使用」+ 箭头）：点整行展开/收起该档。 */
@Composable
private fun DormantTierHeader(label: String, expanded: Boolean, onToggle: () -> Unit) {
    val c = LocalPiColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
            contentDescription = if (expanded) t("ui.collapseLabel", "label" to label) else t("ui.expandLabel", "label" to label),
            tint = c.secondary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 11.sp, color = c.secondary)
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

/** 抽屉里的一个工作区分组：会话已按稳定顺序排好，[rankMs] 是冻结的组 rank（分档用，PLAN §1.6）。 */
internal data class WorkspaceGroup(
    val workspace: Workspace,
    val sessions: List<SessionItem>,
    val rankMs: Long,
)

/**
 * 抽屉分组 + 组内/组间排序（PLAN session-order-r1 §1.3–1.7，ui-r16 R4 改组间判据）。
 *
 * 组内顺序 = [SessionOrderState.ids] 的位置（提交式稳定顺序，只按活跃时间；打开会话不置顶）；
 * 组间顺序 = **用户交互顺序**（[workspaceInteractionOrder]：`activeCwd` → `recentCwds` → 其余按上一版
 * 相对顺序），固定工作区另由调用方 `pinnedFirst` 提前，未分类固定最后。搜索态例外：按相关度
 * （标题命中 > 正文命中 > 路径/名称）排，**不写回**稳定顺序（搜索退出即回到原顺序）。
 */
private fun buildWorkspaceGroups(
    sessions: List<SessionItem>,
    workspaces: List<Workspace>,
    serverWorkspaces: List<ServerWorkspace> = emptyList(),
    query: String,
    home: String?,
    sessionOrder: SessionOrderState,
    activeCwd: String,
    recentCwds: List<String>,
    sortMode: WorkspaceSortMode = WorkspaceSortMode.INTERACTION,
    recentReport: RecentReportState = RecentReportState(),
): List<WorkspaceGroup> {
    val q = query.trim().lowercase()
    val searching = q.isNotEmpty()
    // drawer-jank-r1 H3：canonical cwd 每会话只算一次（分组 + 「未分类」反查共用这张表）。
    // 旧实现每 ws 都扫一遍 filtered，n=1000/W=10 时 ≥2 万次字符串规范化，全在主线程。
    val cwdOf = HashMap<String, String>(sessions.size)
    sessions.forEach { s -> cwdOf[s.id] = canonicalWorkspacePath(s.cwd, home) }
    // 最近活跃档用提交式 recentReport（只在绿色正式汇报出现/更新时提升）；其余两档仍用 sessionOrder。
    val activeOrder = if (sortMode == WorkspaceSortMode.RECENT) recentReport.order else sessionOrder.ids
    val activeRanks = if (sortMode == WorkspaceSortMode.RECENT) recentReport.ranks else sessionOrder.ranks
    val orderIndex = HashMap<String, Int>(activeOrder.size)
    activeOrder.forEachIndexed { i, id -> orderIndex[id] = i }
    // 搜索判据唯一一份 = searchRowMatches（三字段，对齐 web）；相关度档位只排本次临时顺序，不改 ranks/ids（PLAN §1.7）。
    // 已移动/已删除工作区的旧会话（cwdExists=false）不参与列表与搜索命中（旧服务端缺字段 = true，不滤旧行为）。
    val relevance = HashMap<String, Int>()
    val filtered = if (!searching) sessions.filter { it.cwdExists } else sessions.filter { s ->
        val ok = s.cwdExists && searchRowMatches(s.name, s.preview, s.cwd, q)
        if (ok) relevance[s.id] = searchRelevance(s.title, s.preview, s.cwd, s.name, q) ?: 2
        ok
    }
    val comparator: Comparator<SessionItem> = if (searching) {
        compareBy<SessionItem> { relevance.getValue(it.id) }
            .thenByDescending { sessionOrder.ranks[it.id] ?: it.updatedMs }
            .thenBy { it.id }
    } else {
        // 稳定顺序是唯一真源；索引缺失（还没提交过的新会话）按冻结 rank、再按 id 兜底。
        compareBy<SessionItem> { orderIndex[it.id] ?: Int.MAX_VALUE }
            .thenByDescending { activeRanks[it.id] ?: if (sortMode == WorkspaceSortMode.RECENT) it.updatedMs else 0L }
            .thenBy { it.id }
    }
    val buckets = HashMap<String, MutableList<SessionItem>>()
    filtered.forEach { s -> buckets.getOrPut(cwdOf.getValue(s.id)) { ArrayList() } += s }
    buckets.values.forEach { it.sortWith(comparator) }
    // mobile-r14 #9：两侧都先 canonical（`~/x` 与 `/home/me/x` 同组），工作区本身再按 path 去重
    // —— 同一个目录在抽屉里只能出现一行。
    val byPath = LinkedHashMap<String, Workspace>()
    workspaces.forEach { ws ->
        if (!ws.exists) return@forEach // 已移动/已删除的旧工作区不列组（旧服务端缺字段 = true）
        val canonical = canonicalWorkspacePath(ws.path, home)
        val row = if (canonical.isBlank()) ws else ws.copy(path = canonical)
        val prev = byPath[row.path]
        if (prev == null || row.lastUsedMs > prev.lastUsedMs) byPath[row.path] = row
    }
    val rest = filtered.filter { cwdOf.getValue(it.id) !in byPath.keys }.sortedWith(comparator)
    // 组 rank = 组内会话冻结 rank 的最大值；没有会话时用 serverWorkspace.lastUsedMs 兜底（§1.5）。
    val groupRanks = LinkedHashMap<String, Long>()
    byPath.values.forEach { ws ->
        groupRanks[ws.path] = groupRank(sessionOrder.ranks, buckets[ws.path].orEmpty().map { it.id }, ws.lastUsedMs)
    }
    if (rest.isNotEmpty() && UNCLASSIFIED_WORKSPACE !in groupRanks) {
        groupRanks[UNCLASSIFIED_WORKSPACE] = groupRank(sessionOrder.ranks, rest.map { it.id }, 0L)
    }
    val prevGroupOrder = activeOrder.mapNotNull { cwdOf[it] }.distinct()
    // ui-r16 R4：组间顺序只看用户交互（activeCwd → recentCwds），rank/迟滞不再参与。
    // ui-r18 T3：三档由纯函数 orderWorkspacePaths 决定（PLAN §1；与网页 model.js 同口径）。
    val interactionOrder = workspaceInteractionOrder(activeCwd, recentCwds, home)
    val interactionIndex = HashMap<String, Int>(interactionOrder.size)
    interactionOrder.forEachIndexed { i, path -> if (path !in interactionIndex) interactionIndex[path] = i }
    // 会话数口径（SIZE 档）：服务端 `sessions` 优先，拿不到用本地行数；绝不 `sessions + live` 求和。
    val serverCount = HashMap<String, Int>()
    serverWorkspaces.forEach { ws ->
        val canonical = canonicalWorkspacePath(ws.path, home).ifBlank { ws.path }
        if (ws.sessions > (serverCount[canonical] ?: 0)) serverCount[canonical] = ws.sessions
    }
    val basePrevIndex = HashMap<String, Int>(prevGroupOrder.size)
    prevGroupOrder.forEachIndexed { i, path -> if (path !in basePrevIndex) basePrevIndex[path] = i }
    // 升级/首载缺历史时，INTERACTION 档用体积优先的初始序补全「上一版组序」缺项（对齐 web），
    // 不退化成 path 字典序把零星测试/低频工作区顶到高频真实工作区前。
    val baseSortInputs = groupRanks.keys.map { path ->
        val localCount = buckets[path].orEmpty().size
        WorkspaceSortInput(
            path = path,
            lastUsedMs = if (sortMode == WorkspaceSortMode.RECENT) (recentReport.workspaceRanks[path] ?: groupRanks.getValue(path)) else groupRanks.getValue(path),
            sessionCount = maxOf(serverCount[path] ?: 0, localCount),
            interactionIndex = interactionIndex[path],
            previousIndex = basePrevIndex[path] ?: Int.MAX_VALUE,
        )
    }
    val effectivePrevGroupOrder = if (sortMode == WorkspaceSortMode.INTERACTION) {
        seedInteractionPrevOrder(prevGroupOrder, initialWorkspaceOrder(baseSortInputs))
    } else {
        prevGroupOrder
    }
    val prevIndex = HashMap<String, Int>(effectivePrevGroupOrder.size)
    effectivePrevGroupOrder.forEachIndexed { i, path -> if (path !in prevIndex) prevIndex[path] = i }
    val sortInputs = baseSortInputs.map { item -> item.copy(previousIndex = prevIndex[item.path] ?: Int.MAX_VALUE) }
    val orderedPaths = orderWorkspacePaths(sortMode, sortInputs)
    val groups = ArrayList<WorkspaceGroup>(orderedPaths.size)
    orderedPaths.forEach { path ->
        if (path == UNCLASSIFIED_WORKSPACE) return@forEach
        val ws = byPath[path] ?: return@forEach
        val items = buckets[path].orEmpty()
        if (items.isNotEmpty() || !searching) {
            groups += WorkspaceGroup(ws, items, groupRanks.getValue(path))
        }
    }
    if (rest.isNotEmpty()) {
        groups += WorkspaceGroup(Workspace("", Strings.t("ui.uncategorized"), false), rest, groupRanks.getValue(UNCLASSIFIED_WORKSPACE))
    }
    return groups
}

/**
 * 工作区自定义分组切换条（workspace-groups-r1 / web-group-ux-r1 / android-group-menu R2 / web-group-ux-r2）：
 * 未分组 / 自定义组 + 「＋ 新建分组」；单击只选中，已有组气泡长按 ≥400ms 弹锚定菜单，
 * 选中态自定义组右侧显示小 ⋯（D3，可见管理入口，点击打开同一锚定菜单、不切换 tab），重命名走原地内联编辑。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WorkspaceGroupTabsRow(
    st: UiState,
    activeTab: String,
    newestSessionIds: Set<String>,
    onSelect: (String) -> Unit,
    onRenameGroup: (String, String) -> Unit,
    onReorderGroup: (String, Int) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onCreate: () -> Unit,
    onAddWorkspaces: (String) -> Unit,
) {
    val c = LocalPiColors.current
    val workspacePaths = remember(st.workspaces, st.serverWorkspaces, st.sessions, st.home) {
        (st.workspaces.map { it.path } + st.serverWorkspaces.map { it.path } + st.sessions.map { it.cwd })
            .map { canonicalWorkspacePath(it, st.home) }
            .filter { it.isNotBlank() }
            .distinct()
    }
    val tabs = remember(st.workspaceGroups, workspacePaths) { workspaceGroupTabs(st.workspaceGroups, workspacePaths) }
    val current = resolveGroupTab(st.workspaceGroups, activeTab)
    // 分组 chip 指示器（与组头同一把尺子）：活跃蓝点压过未读绿点；未分组 tab 只算未归属分组的工作区。
    val tabIndicators = remember(
        tabs, st.workspaceGroups, st.sessions, st.readAt, newestSessionIds, st.currentId, st.home,
    ) {
        tabs.associateWith { id ->
            workspaceGroupTabIndicator(
                st.workspaceGroups, id, st.sessions, st.readAt, newestSessionIds, st.currentId, st.home,
            )
        }
    }
    val pillShape = RoundedCornerShape(999.dp)
    var menuGroupId by remember { mutableStateOf<String?>(null) }
    var menuAnchor by remember { mutableStateOf(IntOffset.Zero) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { id ->
            val group = st.workspaceGroups.firstOrNull { it.id == id }
            val label = if (id == ALL_GROUP_TAB) t("drawer.groupAll") else group?.name ?: id
            val selected = id == current
            val ariaLabel = if (id == ALL_GROUP_TAB) label else t("drawer.groupLongPressMenu", "name" to label)
            val press = remember(id) { PressPointTracker() }
            if (id != ALL_GROUP_TAB && id == editingId && group != null) {
                Row(
                    Modifier
                        .heightIn(min = 40.dp)
                        .clip(pillShape)
                        .border(1.dp, c.primary, pillShape)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WorkspaceGroupInlineRenameField(
                        initial = group.name,
                        onSubmit = { name ->
                            val submitted = groupRenameSubmission(name)
                            if (submitted != null) onRenameGroup(id, submitted)
                            editingId = null
                        },
                        onCancel = { editingId = null },
                    )
                }
            } else if (id == ALL_GROUP_TAB) {
                Row(
                    Modifier
                        .heightIn(min = 40.dp)
                        .clip(pillShape)
                        .border(1.dp, if (selected) c.primary else c.outline, pillShape)
                        .clickable { onSelect(id) }
                        .semantics { contentDescription = ariaLabel }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GroupTabLabel(label, selected, tabIndicators[id], c)
                }
            } else {
                Row(
                    Modifier
                        .heightIn(min = 40.dp)
                        .clip(pillShape)
                        .border(1.dp, if (selected) c.primary else c.outline, pillShape),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier
                            .heightIn(min = 40.dp)
                            .trackPressPoint(press)
                            .combinedClickable(
                                onClick = { onSelect(id) },
                                onLongClick = {
                                    if (rowMenuTrigger(android.os.SystemClock.uptimeMillis() - press.downAt)) {
                                        menuGroupId = id
                                        menuAnchor = press.lastPress
                                    }
                                },
                            )
                            .semantics { contentDescription = ariaLabel }
                            .padding(start = 12.dp, end = if (selected) 2.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GroupTabLabel(label, selected, tabIndicators[id], c)
                    }
                    // D3：选中态自定义组右侧小 ⋯（≥40dp 点击区，点它只开管理菜单、不切换 tab；长按仍为加速器）。
                    if (selected) {
                        val managePress = remember(id) { PressPointTracker() }
                        val manageLabel = t("drawer.groupManageNamed", "name" to label)
                        Box(
                            Modifier
                                .size(TOUCH_TARGET_MIN_DP.dp)
                                .clip(CircleShape)
                                .trackPressPoint(managePress)
                                .clickable {
                                    menuGroupId = id
                                    menuAnchor = if (managePress.lastPress != IntOffset.Zero) {
                                        managePress.lastPress
                                    } else {
                                        managePress.tail()
                                    }
                                }
                                .semantics { contentDescription = manageLabel },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Outlined.MoreHoriz,
                                contentDescription = null,
                                tint = c.primary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
        val createChipLabel = t("drawer.groupCreate")
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .clip(pillShape)
                .clickable { onCreate() }
                .semantics { contentDescription = createChipLabel }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // D2：保留文字 chip「＋ 新建分组」；窄屏仍可只留 ＋，无障碍补全「新建分组」。
            Text(t("drawer.groupCreateChip"), fontSize = 12.sp, color = c.secondary)
        }
    }
    val menuGroup = menuGroupId?.let { id -> st.workspaceGroups.firstOrNull { it.id == id } }
    if (menuGroup != null) {
        val index = st.workspaceGroups.indexOf(menuGroup)
        ActionSheet(
            anchor = menuAnchor,
            title = menuGroup.name,
            subtitle = null,
            actions = workspaceGroupMenuActions(index, st.workspaceGroups.size).mapNotNull { action ->
                when (action.id) {
                    GROUP_MENU_RENAME -> SheetAction(t("drawer.groupRename")) { editingId = menuGroup.id }
                    GROUP_MENU_MOVE_UP -> SheetAction(t("drawer.groupMoveUp"), enabled = action.enabled) { onReorderGroup(menuGroup.id, -1) }
                    GROUP_MENU_MOVE_DOWN -> SheetAction(t("drawer.groupMoveDown"), enabled = action.enabled) { onReorderGroup(menuGroup.id, 1) }
                    GROUP_MENU_ADD_WORKSPACES -> SheetAction(t("drawer.groupAddWorkspacesMenu")) { onAddWorkspaces(menuGroup.id) }
                    GROUP_MENU_DELETE -> SheetAction(t("drawer.groupDelete")) { pendingDeleteId = menuGroup.id }
                    else -> null
                }
            },
            onDismiss = { menuGroupId = null },
        )
    }
    pendingDeleteId?.let { id ->
        val group = st.workspaceGroups.firstOrNull { it.id == id }
        if (group != null) {
            AlertDialog(
                onDismissRequest = { pendingDeleteId = null },
                title = { Text(t("drawer.groupDelete")) },
                text = { Text(t("ui.groupDeleteConfirm", "name" to group.name)) },
                confirmButton = {
                    TextButton(onClick = { onDeleteGroup(group.id); pendingDeleteId = null }) {
                        Text(t("common.delete"), color = c.danger)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDeleteId = null }) { Text(t("common.cancel")) }
                },
            )
        }
    }
}

/** 分组 chip 的文案 + 状态指示点（未选中/选中两态共用，避免未分组与自定义组重复一份）。 */
@Composable
private fun GroupTabLabel(
    label: String,
    selected: Boolean,
    indicator: WorkspaceHeaderIndicator?,
    c: PiColors,
) {
    Text(
        label,
        fontSize = 12.sp,
        color = if (selected) c.primary else c.secondary,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
    )
    val shown = indicator ?: WorkspaceHeaderIndicator.NONE
    if (shown != WorkspaceHeaderIndicator.NONE) {
        Spacer(Modifier.width(4.dp))
        val unread = shown == WorkspaceHeaderIndicator.UNREAD
        val indicatorLabel = t(if (unread) "liveStatus.groupUnread" else "liveStatus.groupActive")
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (unread) c.success else c.primary)
                .semantics { contentDescription = indicatorLabel },
        )
    }
}

/**
 * 空分组引导卡（web-group-ux-r2 ⑤）：当前 tab 是自定义组且按 tab 过滤后可见工作区为 0 时显示。
 * 主按钮「添加工作区」与选中组 ⋯「添加工作区…」走同一个多选弹层。
 */
@Composable
private fun GroupEmptyGuide(
    title: String,
    hint: String,
    action: String,
    onAdd: () -> Unit,
) {
    val c = LocalPiColors.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.onBackground)
        Text(hint, fontSize = 12.sp, color = c.secondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Button(
            onClick = onAdd,
            modifier = Modifier.heightIn(min = TOUCH_TARGET_MIN_DP.dp).semantics { contentDescription = action },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.primary),
        ) {
            Text(action, fontSize = 13.sp)
        }
    }
}

/**
 * 工作区「移动到分组」弹层（workspace-groups-r1 G5 / web-group-ux-r2 D6/J3）：
 * 首项「未分组」（与虚拟 tab 同名），各自定义分组，点选即移动；末项「＋ 新建分组并移入…」
 * 把当前工作区带入新建分组弹层（建组 + 归入 + 关闭 + 切新组 tab）。
 */
@Composable
private fun MoveGroupDialog(
    st: UiState,
    targetPath: String,
    onPick: (String) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    val canonical = canonicalWorkspacePath(targetPath, st.home)
    val current = groupOfWorkspace(st.workspaceGroups, canonical)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("drawer.groupMoveTo")) },
        text = {
            ScrollableDialogBody(maxHeight = 360.dp, spacing = 6.dp) {
                Text(t("drawer.groupMoveHint"), fontSize = 12.sp, color = c.secondary)
                val entries = listOf("" to t("drawer.groupUngrouped")) +
                    st.workspaceGroups.map { it.id to it.name }
                entries.forEach { (id, label) ->
                    val selected = id == current
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onPick(id) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label + if (selected) " · " + t("drawer.groupCurrent") else "",
                            fontSize = 13.sp,
                            color = if (selected) c.primary else c.onBackground,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider(color = c.outline)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onCreateNew() }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        t("drawer.groupCreateAndMove"),
                        fontSize = 13.sp,
                        color = c.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(t("common.cancel"), color = c.primary) }
        },
    )
}

/**
 * 已有工作区多选器（web-group-ux-r2 ① / ②）：选中组「添加工作区…」与「新建分组」弹层共用同一组件。
 * 列出当前可用工作区（名称 + 路径 + 现属分组）；[targetGroupId] 非空时，已在目标组的项置灰并标「已在「{name}」」。
 */
@Composable
private fun ExistingWorkspacesPickerSection(
    st: UiState,
    targetGroupId: String?,
    targetGroupName: String?,
    selected: List<String>,
    onSelectedChange: (List<String>) -> Unit,
) {
    val c = LocalPiColors.current
    val home = st.home
    val options = remember(st.workspaces, st.home) {
        val seen = HashSet<String>()
        val out = ArrayList<Pair<String, Workspace>>()
        for (ws in st.workspaces) {
            val path = canonicalWorkspacePath(ws.path, st.home).ifBlank { ws.path }
            if (path.isBlank() || !seen.add(path)) continue
            out.add(path to ws)
        }
        out
    }
    Text(t("drawer.groupPickExisting"), fontSize = 13.sp, color = c.onBackground, fontWeight = FontWeight.SemiBold)
    if (options.isEmpty()) {
        Text(t("drawer.groupPickExistingEmpty"), fontSize = 12.sp, color = c.secondary)
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEach { (path, ws) ->
                val currentGroupId = groupOfWorkspace(st.workspaceGroups, path)
                val inTarget = targetGroupId != null && currentGroupId == targetGroupId
                val checked = selected.any { normalizeCwd(it) == normalizeCwd(path) }
                val currentGroupName = if (currentGroupId.isBlank()) t("drawer.groupUngrouped")
                else st.workspaceGroups.firstOrNull { it.id == currentGroupId }?.name ?: currentGroupId
                val groupText = if (inTarget) {
                    t("drawer.groupInThisGroup", "name" to targetGroupName.orEmpty())
                } else if (currentGroupId.isBlank()) {
                    t("drawer.groupUngrouped")
                } else {
                    t("drawer.groupCurrentGroup", "name" to currentGroupName)
                }
                val rowLabel = ws.name + " · " + pathDisplayLabel(path, home) + " · " + groupText
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = TOUCH_TARGET_MIN_DP.dp)
                        .toggleable(
                            value = checked,
                            enabled = !inTarget,
                            role = Role.Checkbox,
                            onValueChange = { if (!inTarget) onSelectedChange(togglePickedDir(selected, path)) },
                        )
                        .semantics { contentDescription = rowLabel }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null, enabled = !inTarget)
                    Column(Modifier.weight(1f)) {
                        Text(
                            ws.name,
                            fontSize = 13.sp,
                            color = if (inTarget) c.secondary else c.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            shortenPath(path, home),
                            fontSize = 11.sp,
                            color = c.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            groupText,
                            fontSize = 11.sp,
                            color = if (inTarget) c.secondary else c.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 「添加工作区到已有分组」多选弹层（web-group-ux-r2 ①）：
 * 平台框架 AlertDialog + [ScrollableDialogBody]；确认批量 moveWorkspacesToGroup（VM 单入口保存 + toast 数量）。
 */
@Composable
private fun AddWorkspacesDialog(
    st: UiState,
    group: WorkspaceGroupEntry,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    var selected by remember(group.id) { mutableStateOf<List<String>>(emptyList()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("drawer.groupAddWorkspacesTitle", "name" to group.name)) },
        text = {
            ScrollableDialogBody(maxHeight = 420.dp, spacing = 6.dp) {
                Text(t("drawer.groupAddWorkspacesHint"), fontSize = 12.sp, color = c.secondary)
                ExistingWorkspacesPickerSection(
                    st = st,
                    targetGroupId = group.id,
                    targetGroupName = group.name,
                    selected = selected,
                    onSelectedChange = { selected = it },
                )
            }
        },
        confirmButton = {
            val picked = cleanGroupPaths(selected)
            TextButton(
                onClick = { onConfirm(picked) },
                enabled = picked.isNotEmpty(),
                modifier = Modifier.heightIn(min = TOUCH_TARGET_MIN_DP.dp),
            ) {
                Text(
                    t("drawer.groupAddConfirm", "n" to picked.size),
                    color = if (picked.isNotEmpty()) c.primary else c.secondary,
                    fontSize = 13.sp,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t("common.cancel"), color = c.primary) }
        },
    )
}

/**
 * 新建分组弹层（workspace-groups-r1 G6 / web-group-ux-r1 / android-group-menu R2 / web-group-ux-r2 ②）：
 * 两段：分组名称 +（已有工作区多选，默认展开）+ 现有目录浏览（保留 GroupDirPickerSection 与校验）；
 * 提交 paths = 已有勾选 ∪ 校验通过新目录（去重/剥旧组由 createWorkspaceGroupWithPaths 保证），建完切新组 tab。
 * 已有分组的重命名/上移/下移/添加工作区/删除在分组气泡 ⋯（或长按）锚定菜单里。
 */
@Composable
private fun GroupManageDialog(
    st: UiState,
    vm: AppViewModel,
    initialPickedPaths: List<String> = emptyList(),
    onCreated: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    var newName by remember { mutableStateOf("") }
    // N4（X49）：新建表单里多选目录的已选表（切换浏览目录不丢已选，保选择顺序）。
    var pickedDirs by remember { mutableStateOf<List<String>>(emptyList()) }
    // web-group-ux-r2 ②：从「移动到分组」带入的已有工作区 / 手动勾选的已有工作区。
    var pickedExisting by remember(initialPickedPaths) { mutableStateOf(initialPickedPaths) }
    val submitPaths = cleanGroupPaths(pickedExisting + pickedDirs)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("drawer.groupCreate")) },
        text = {
            ScrollableDialogBody(maxHeight = 460.dp, spacing = 6.dp) {
                // N4（user-todo-20261220-r2 X49）：新建分组 = 名称 + 工作区来源（已有工作区 + 目录浏览）。
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(t("drawer.groupNamePlaceholder"), fontSize = 12.sp, color = c.secondary) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 13.sp),
                )
                ExistingWorkspacesPickerSection(
                    st = st,
                    targetGroupId = null,
                    targetGroupName = null,
                    selected = pickedExisting,
                    onSelectedChange = { pickedExisting = it },
                )
                Text(t("drawer.groupPickFromDisk"), fontSize = 13.sp, color = c.onBackground, fontWeight = FontWeight.SemiBold)
                GroupDirPickerSection(
                    st = st,
                    vm = vm,
                    selected = pickedDirs,
                    onSelectedChange = { pickedDirs = it },
                    error = st.error,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = {
                            vm.newWorkspaceGroupWithPaths(newName, submitPaths) { id ->
                                newName = ""
                                pickedDirs = emptyList()
                                pickedExisting = emptyList()
                                onCreated(id)
                                onDismiss()
                            }
                        },
                        enabled = newName.isNotBlank(),
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) { Text(t("drawer.groupCreateConfirm", "n" to submitPaths.size), color = c.primary, fontSize = 13.sp) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(t("common.close"), color = c.primary) }
        },
    )
}

/**
 * N4（user-todo-20261220-r2 X49）：分组新建弹层里的多选目录浏览器。
 * 复用 `vm.listPathDir` / `st.pathListing`（`/v1/workspace?path=&list=1`）；只列目录、隐藏 `.` 开头、按名排序；
 * 「添加当前目录」把所在目录加入已选；切换目录不丢已选；提交时由 `vm.newWorkspaceGroupWithPaths` 逐条校验。
 */
@Composable
private fun GroupDirPickerSection(
    st: UiState,
    vm: AppViewModel,
    selected: List<String>,
    onSelectedChange: (List<String>) -> Unit,
    error: String?,
) {
    val c = LocalPiColors.current
    val home = st.home
    val listing = st.pathListing
    LaunchedEffect(Unit) { vm.listPathDir("") }
    val currentDir = listing.dir.ifBlank { home ?: "" }
    val subdirs = remember(listing.entries) {
        pickerSubdirs(listing.entries.map { PickerDirEntry(it.name, it.isDir) })
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(t("drawer.groupPickTitle"), fontSize = 13.sp, color = c.onBackground, fontWeight = FontWeight.SemiBold)
        Text(t("drawer.groupPickMultiHint"), fontSize = 11.sp, color = c.secondary)
        HostDirBrowser(
            currentDir = currentDir,
            home = home,
            subdirs = subdirs,
            loading = listing.loading,
            error = listing.error,
            unsupported = listing.unsupported,
            upLabel = t("cwdPicker.up"),
            homeLabel = t("cwdPicker.home"),
            emptyText = t("drawer.groupPickEmpty"),
            loadFailed = { t("drawer.groupPickLoadFailed", "message" to it) },
            onNavigate = { vm.listPathDir(it) },
            listMaxHeight = 180.dp,
            listSpacing = 2.dp,
            loadingText = t("ui.listingHostDir"),
            actions = {
                TextButton(
                    onClick = { onSelectedChange(addPickedDir(selected, currentDir)) },
                    enabled = currentDir.isNotBlank(),
                    modifier = Modifier.heightIn(min = 40.dp),
                ) { Text(t("drawer.groupAddCurrentDir"), fontSize = 12.sp, color = c.primary) }
            },
            listHeader = {
                Text(t("drawer.groupPickDirs"), fontSize = 11.sp, color = c.secondary)
            },
        ) { entry, childPath ->
            val checked = selected.any { normalizeCwd(it) == normalizeCwd(childPath) }
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .toggleable(
                        value = checked,
                        role = Role.Checkbox,
                        onValueChange = { onSelectedChange(togglePickedDir(selected, childPath)) },
                    )
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = checked, onCheckedChange = null)
                Text(
                    entry.name,
                    fontSize = 13.sp,
                    color = c.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { vm.listPathDir(childPath) },
                    modifier = Modifier
                        .size(40.dp)
                        .semantics { contentDescription = entry.name },
                ) {
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = c.secondary, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (selected.isNotEmpty()) {
            Text(t("drawer.groupPickPicked", "n" to selected.size), fontSize = 11.sp, color = c.secondary)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                selected.forEach { path ->
                    val removeLabel = t("drawer.groupPickRemove", "path" to path)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 40.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            shortenPath(path, home),
                            fontSize = 12.sp,
                            color = c.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onSelectedChange(removePickedDir(selected, path)) },
                            modifier = Modifier
                                .size(40.dp)
                                .semantics { contentDescription = removeLabel },
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = null, tint = c.secondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
        if (error != null) Text(error, fontSize = 12.sp, color = c.danger)
    }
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
        title = { Text(t("usage.title")) },
        text = {
            ScrollableDialogBody {
                if (ctx != null) {
                    StatRow(
                        t("usage.contextOccupancy"),
                        t(
                            "usage.contextOccupancyValue",
                            "percent" to ctxPercentLabel(ctx.percent),
                            "used" to formatTokens(ctx.tokens),
                            "total" to formatTokens(ctx.contextWindow),
                        ),
                    )
                    HorizontalDivider(Modifier.padding(vertical = 2.dp), color = c.outline)
                }
                if (modelName != null) StatRow(t("usage.model"), modelName)
                val pricing = stats.model?.cost
                if (pricing != null) {
                    StatRow(
                        t("usage.pricingPerM"),
                        t("usage.pricingLine", "input" to formatPrice(pricing.input), "output" to formatPrice(pricing.output), "cacheRead" to formatPrice(pricing.cacheRead)),
                    )
                }
                when {
                    server != null -> {
                        val t = server.tokens
                        HorizontalDivider(Modifier.padding(vertical = 2.dp), color = c.outline)
                        StatRow(t("usage.turnsCalls"), "${server.userMessages} / ${server.assistantMessages}")
                        if (t != null) {
                            StatRow(t("usage.inputTokens"), formatTokens(t.input))
                            StatRow(t("usage.cacheReadTokens"), formatTokens(t.cacheRead))
                            StatRow(t("usage.outputTokens"), formatTokens(t.output))
                        }
                        StatRow(t("usage.totalTokens"), formatTokens(t?.totalTokens ?: 0L))
                        StatRow(t("usage.cost"), formatUsd(server.costUsd))
                        // A1-c：服务端给了就显示（只增字段）；没给就不显示这行。
                        server.tokensPerSecond?.let { StatRow(t("usage.speed"), String.format("%.1f tok/s", it)) }
                        server.cacheHitRate?.let { StatRow(t("usage.cacheHit"), String.format("%.1f%%", it * 100)) }
                    }
                    stats.hasData -> {
                        HorizontalDivider(Modifier.padding(vertical = 2.dp), color = c.outline)
                        StatRow(t("usage.turnsCalls"), "${stats.turns} / ${stats.llmCalls}")
                        StatRow(t("usage.inputTokens"), formatTokens(stats.input))
                        StatRow(
                            t("usage.cacheHit"),
                            t(
                                "usage.cacheReadWithRate",
                                "tokens" to formatTokens(stats.cacheRead),
                                "rate" to String.format("%.1f%%", stats.cacheHitRate * 100),
                            ),
                        )
                        StatRow(t("usage.outputTokens"), formatTokens(stats.output))
                        StatRow(t("usage.totalTokens"), formatTokens(stats.totalTokens))
                        StatRow(t("usage.cost"), formatUsd(stats.costUsd))
                        HorizontalDivider(Modifier.padding(vertical = 2.dp), color = c.outline)
                        StatRow(t("usage.avgSpeed"), String.format("%.1f tok/s", stats.avgTokensPerSecond))
                        StatRow(t("usage.avgPerTurn"), String.format("%.0f tokens", stats.avgOutputPerTurn))
                        stats.model?.contextWindow?.let { StatRow(t("usage.contextWindow"), formatTokens(it)) }
                    }
                    else -> Text(t("usage.empty"), fontSize = 13.sp, color = c.secondary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(t("common.close"), color = c.primary) }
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

/**
 * 「压缩前历史」只读视图（dispatch-r8 A2）：`GET /v1/sessions/:id/entries` 的原始条目列表，
 * 含被压缩掉的与被放弃的分支（`/history` 看不到的那些）。
 *
 * **只读**：不发 prompt、不改会话、不写任何东西；也不碰主聊天窗口/刻度（那份状态在 `messages` 里）。
 * 只在打开时拉一次（`sessionEntries.loading`），后续靠用户点「加载后续条目」用 `nextSince` 续一页 ——
 * 这里没有任何定时器/轮询。
 */
@Composable
private fun SessionEntriesDialog(
    view: SessionEntriesView,
    onLoadMore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    PiDialog(
        onDismissRequest = onDismiss,
        title = t("ui.preCompactHistory"),
        subtitle = t("ui.entriesMeta", "n" to view.entries.size),
    ) {
        when {
            view.error != null -> Text(
                view.error,
                fontSize = 13.sp,
                color = c.danger,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            view.loading -> Box(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(Modifier.size(22.dp), color = c.primary, strokeWidth = 2.dp) }
            view.entries.isEmpty() -> Text(
                t("ui.entriesEmpty"),
                fontSize = 13.sp,
                color = c.secondary,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            // 不给 key：只读、append-only 的列表（不重排、不删项、无每项状态），
            // 而 entry id 不属于 archive/ui-r2/check-lazy-keys.sh 的命名空间白名单。
            else -> LazyColumn(Modifier.weight(1f, fill = false)) {
                items(view.entries) { entry ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(
                            entryTypeLabel(entry.type),
                            fontSize = 10.sp,
                            color = c.primary,
                        )
                        Text(
                            entry.preview.ifBlank { entry.id },
                            fontSize = 13.sp,
                            color = c.onBackground,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    HorizontalDivider(color = c.outline)
                }
            }
        }
        if (view.nextSince != null && !view.loading) {
            TextButton(onClick = onLoadMore, enabled = !view.loadingMore) {
                Text(if (view.loadingMore) t("ui.loadingEllipsis") else t("ui.loadMoreEntries"), color = c.primary)
            }
        }
    }
}

/**
 * rewind-any-point-r1（N6）：「回退到任意点位」选择器。
 *
 * 可回退点来自 `RewindPickerState.points`（纯函数 `rewindPointsFromEntries`）：默认只列活动路径，
 * 勾选「显示旧分支点位」追加其他分支（`onActivePath=false`）；当前 leaf 标「当前所在位置」，
 * dangling toolCall 标警示文案。点选只回调 `onPick(point)`（VM 走纯判据 + 二次确认），弹层本身不发请求。
 * 触控下限 40dp（`TOUCH_TARGET_MIN_DP`），无障碍文案走 `rewind.pickerAria`；只读不改会话/不发消息。
 */
@Composable
private fun RewindPickerDialog(
    view: RewindPickerState,
    onToggleIncludeBranches: () -> Unit,
    onToggleIncludeAll: () -> Unit,
    onPick: (RewindPoint) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    val aria = t("rewind.pickerAria")
    val points = remember(view.entries, view.leafId, view.includeOffPath, view.includeAll) {
        rewindPointsFromEntries(view.entries, view.leafId, view.includeOffPath, view.includeAll)
    }
    PiDialog(
        onDismissRequest = onDismiss,
        title = t("rewind.pickerTitle"),
        subtitle = t("rewind.pickerSubtitle"),
        contentDescription = aria,
    ) {
        val branchLabel = t("rewind.pickerIncludeBranches")
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = TOUCH_TARGET_MIN_DP.dp)
                .toggleable(
                    value = view.includeOffPath,
                    role = Role.Checkbox,
                    onValueChange = { onToggleIncludeBranches() },
                )
                .semantics { contentDescription = branchLabel },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = view.includeOffPath, onCheckedChange = null)
            Spacer(Modifier.width(8.dp))
            Text(branchLabel, fontSize = 13.sp, color = c.onBackground)
        }
        val allLabel = t("rewind.pickerIncludeAll")
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = TOUCH_TARGET_MIN_DP.dp)
                .toggleable(
                    value = view.includeAll,
                    role = Role.Checkbox,
                    onValueChange = { onToggleIncludeAll() },
                )
                .semantics { contentDescription = allLabel },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = view.includeAll, onCheckedChange = null)
            Spacer(Modifier.width(8.dp))
            Text(allLabel, fontSize = 13.sp, color = c.onBackground)
        }
        when {
            view.error != null -> Text(
                view.error,
                fontSize = 13.sp,
                color = c.danger,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            view.loading -> Box(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(Modifier.size(22.dp), color = c.primary, strokeWidth = 2.dp) }
            view.inactive -> Text(
                t("rewind.pickerInactive"),
                fontSize = 13.sp,
                color = c.secondary,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            points.isEmpty() -> Text(
                t("rewind.pickerEmpty"),
                fontSize = 13.sp,
                color = c.secondary,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            // 不给 key：会话内点位列表只读、不重排不删项（与 SessionEntriesDialog 同口径；
            // entryId 不属于 archive/ui-r2/check-lazy-keys.sh 的命名空间白名单）。
            else -> LazyColumn(Modifier.weight(1f, fill = false)) {
                items(points) { point ->
                    RewindPointRow(point = point, leafId = view.leafId, onClick = { onPick(point) })
                    HorizontalDivider(color = c.outline)
                }
            }
        }
    }
}

/** 选择器里的一行可回退点：kind 文案 + landing 动作 + 预览 + 当前 leaf 徽标 + warning。 */
@Composable
private fun RewindPointRow(point: RewindPoint, leafId: String?, onClick: () -> Unit) {
    val c = LocalPiColors.current
    val label = t(point.labelKey, "name" to (point.toolName ?: ""))
    val landing = if (point.landing == REWIND_LANDING_BEFORE) {
        t("rewind.pickerLandingBefore")
    } else {
        t("rewind.pickerLandingAt")
    }
    val current = point.entryId == leafId
    val currentLabel = t("rewind.pickerCurrentLeaf")
    val warnText = when (point.warning) {
        null -> null
        REWIND_WARN_DANGLING_TOOL_CALL -> t("rewind.pickerWarnDangling")
        else -> t("rewind.pickerWarnUnsafe")
    }
    val desc = buildString {
        append(label).append(" · ").append(landing)
        if (current) append(" · ").append(currentLabel)
        if (warnText != null) append(" · ").append(warnText)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = TOUCH_TARGET_MIN_DP.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = desc }
            .padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = c.onBackground,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (current) {
                Text(currentLabel, fontSize = 10.sp, color = c.primary)
            }
        }
        Text(landing, fontSize = 11.sp, color = c.primary)
        if (point.preview.isNotBlank()) {
            Text(
                point.preview,
                fontSize = 12.sp,
                color = c.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (warnText != null) {
            Text("⚠ " + warnText, fontSize = 11.sp, color = c.danger)
        }
    }
}

/**
 * 回退二次确认（D-N6-8）：标题 `rewind.confirmTitle`，正文 `confirmBody`（有 dangling toolCall
 * 警告时 `confirmWarnBody` 拼 `pickerWarnDangling`）；确认/取消只回调 VM，不在这里发请求。
 */
@Composable
private fun RewindConfirmDialog(warn: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalPiColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("rewind.confirmTitle")) },
        text = {
            Text(
                if (warn) t("rewind.confirmWarnBody", "warning" to t("rewind.pickerWarnDangling"))
                else t("rewind.confirmBody"),
                fontSize = 13.sp,
                color = c.secondary,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(t("rewind.confirmOk"), color = c.primary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t("rewind.confirmCancel"), color = c.secondary) }
        },
    )
}

/** 会话长按菜单「重命名」的输入框（r9 P0-1）：空白名不允许提交。 */
@Composable
private fun RenameSessionDialog(initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val c = LocalPiColors.current
    var name by rememberSaveable(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("ui.renameSessionTitle")) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(t("ui.sessionName")) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) {
                Text(t("common.save"), color = c.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("common.cancel"), color = c.secondary) } },
    )
}

/** 删除会话二次确认（F6）：菜单里的「删除」只打开它，点「删除」才真发 DELETE。 */
@Composable
private fun DeleteSessionDialog(title: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("ui.deleteSessionTitle")) },
        text = {
            Text(
                t("ui.deleteSessionNote", "title" to title),
                fontSize = 13.sp,
                color = LocalPiColors.current.onBackground,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(t("common.delete"), color = LocalPiColors.current.danger)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("common.cancel"), color = LocalPiColors.current.secondary) } },
    )
}

@Composable
private fun AddWorkspaceDialog(
    st: UiState,
    error: String?,
    sources: List<String>,
    onRequestListing: (String) -> Unit,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    val c = LocalPiColors.current
    var path by rememberSaveable { mutableStateOf("") }
    // 一打开就列 home：联想是主路径，不必先敲一个字符（1c）
    LaunchedEffect(Unit) { onRequestListing("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("ui.newWorkspace")) },
        text = {
            Column {
                Text(
                    t("ui.newWorkspaceNote"),
                    fontSize = 11.sp,
                    color = c.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                // 与主界面「手动输入路径」共用同一个带联想的输入框（1c）；限高 320dp 让候选一次可见 ≥5 项
                PathField(
                    value = path,
                    onValueChange = { path = it },
                    home = st.home,
                    listing = st.pathListing,
                    sources = sources,
                    onRequestListing = onRequestListing,
                    listMaxHeight = 320.dp,
                )
                if (error != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(error, fontSize = 12.sp, color = c.danger)
                }
            }
        },
        confirmButton = {
            val resolved = resolveHomePath(path, st.home).trim()
            TextButton(
                onClick = { onAdd(resolved) },
                enabled = resolved.isNotBlank() && resolved.startsWith("/"),
            ) { Text(t("ui.add")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t("common.cancel")) }
        },
    )
}

/**
 * 抽屉会话行尾的三态图标（PLAN ui-r11 E2，用户原话：进行中=转圈、完成未读=绿点、异常退出=红点）。
 * 枚举而不是 nullable 颜色：优先级用纯函数 [statusBadge] 定，单测不用起 Compose。
 */
internal enum class SessionBadge { SPINNER, ERROR, UNREAD, NONE }

/**
 * 会话行状态符号的固定槽位宽度（dispatch-r12 A3，与 web W2 同口径）：
 * 转圈/红点/绿点都画在这个 16dp 槽位内，无符号时也占位 ⇒ **会话标题起点恒定**。
 */
internal const val SESSION_STATUS_SLOT_DP = 16

/* dispatch-r12 A3：WorkspaceHeaderIndicator 枚举与优先级纯函数 workspaceHeaderIndicator 已抽到纯 Kotlin 文件
   WorkspaceHeader.kt（platform-intent-r1 B-3 / A14）；这里只调用。 */

/**
 * 从组内会话算组头指示器（复用行内同一把尺子 [statusBadge] + [effectiveLiveness]）：
 * `hasActive` = 任一行 `statusBadge == SPINNER` 或有效判活 == active；
 * `hasUnread` = 任一行 `statusBadge == UNREAD`（最新一条已完成未读，基于 readAt/newestIds 现有口径）。
 * `currentId`（与 web `newestUnreadIdsByWorkspace` 同口径）：当前正在看的会话不挂组头绿点 ——
 * 正在看的会话不可能是「完成未读」（否则 Android 停在当前会话上也一直亮，点掉不消失）。
 */
internal fun workspaceGroupIndicator(
    sessions: List<SessionItem>,
    readAt: Map<String, Long>,
    newestSessionIds: Set<String>,
    currentId: String? = null,
): WorkspaceHeaderIndicator {
    var hasActive = false
    var hasUnread = false
    sessions.forEach { s ->
        val badge = statusBadge(
            live = s.live,
            status = s.status,
            lastStatus = s.lastStatus,
            updatedMs = s.updatedMs,
            readAtMs = readAt[s.id] ?: 0L,
            isNewestInWorkspace = s.id in newestSessionIds && s.id != currentId,
        )
        if (badge == SessionBadge.SPINNER || effectiveLiveness(s) == LIVENESS_ACTIVE) hasActive = true
        if (badge == SessionBadge.UNREAD) hasUnread = true
    }
    return workspaceHeaderIndicator(hasActive, hasUnread)
}

/**
 * 分组切换条 chip 指示器（与组头同一把尺子，web `model-indicator.js#workspaceGroupTabIndicator` 同口径）：
 * 该 tab 所含工作区里活跃 → SPINNER（UI 画蓝点）/ 否则未读 → UNREAD（绿点）/ 否则 NONE。
 * 默认 tab 只算未归属任何自定义分组的工作区（与默认列表过滤同口径）。
 */
internal fun workspaceGroupTabIndicator(
    groups: List<WorkspaceGroupEntry>,
    tabId: String,
    sessions: List<SessionItem>,
    readAt: Map<String, Long>,
    newestSessionIds: Set<String>,
    currentId: String? = null,
    home: String? = null,
): WorkspaceHeaderIndicator {
    val tabSessions = sessions.filter {
        workspaceInGroupTab(groups, tabId, canonicalWorkspacePath(it.cwd, home))
    }
    return workspaceGroupIndicator(tabSessions, readAt, newestSessionIds, currentId)
}

/**
 * 三态优先级（高到低，PLAN ui-r16 §0 R1/R2）：
 * 1. `lastStatus == "running"` ⇒ 转圈。**这就是 R1 的主修**：服务端 `rowLastStatus()` 在 live 且
 *    streaming/compacting 时就把 `lastStatus` 写成 `running`，而同一行的 `status` 可能还是 `idle`（或反过来
 *    上一轮 `error` 的 `lastStatus` 盖住本轮）——只看 `session.status` 会让「agent 正在干活」先被画成红点。
 *    所以 running 判定必须**先于**红点、且不看 `live`。
 * 2. `live` 且 `status ∈ {starting,running,thinking,compacting}` ⇒ 转圈（老服务端没有 `lastStatus`，
 *    以及两轮之间的瞬态都靠这条兜底）。
 * 3. `lastStatus` 是 error/aborted ⇒ 红点（只留给「已结束且最后一轮异常」，running 已被上面截走）。
 * 4. 绿点 = 「本工作区**最新那一条**已完成会话待读」：`isNewestInWorkspace` 且 `lastStatus` 是 done/null
 *    （null = 老服务端缺字段，按 done 处理，不能因此全画红点）且 `updatedMs > readAtMs`。
 *    **更旧的会话即使未读也不给绿**（用户 R2：不追溯）。
 * 5. 否则不显示。
 *
 * 已读时间 [readAtMs] 来自客户端本地 `UiState.readAt`：**已读与否只在客户端判断，服务端不参与这个语义**
 * （服务端只提供 `updatedAt`/`lastStatus`）。
 */
internal fun statusBadge(
    live: Boolean,
    status: String?,
    lastStatus: String?,
    updatedMs: Long,
    readAtMs: Long,
    isNewestInWorkspace: Boolean,
): SessionBadge {
    val last = lastStatus?.trim()?.lowercase()
    val liveStatus = status?.trim()?.lowercase()
    // R1：服务端把「在跑」标在 lastStatus 上，优先于 live/status 与历史红点。
    if (last == "running") return SessionBadge.SPINNER
    if (live &&
        (liveStatus == "starting" || liveStatus == "running" ||
            liveStatus == "thinking" || liveStatus == "compacting")
    ) {
        return SessionBadge.SPINNER
    }
    if (last == "error" || last == "aborted") return SessionBadge.ERROR
    val completed = last == null || last == "done"
    if (isNewestInWorkspace && completed && updatedMs > readAtMs) return SessionBadge.UNREAD
    return SessionBadge.NONE
}

/**
 * 每个工作区只留一条「最新会话」的 id 集合（PLAN ui-r16 §0 R2：绿点不追溯）。
 *
 * 工作区口径 = [canonicalWorkspacePath]（与抽屉分组、[buildWorkspaceGroups] 同一把尺子，否则同名不同形的
 * 目录会各算一条）；同一工作区取 `updatedMs` 最大者，同值取 id 字典序最小 ⇒ 与输入顺序无关（稳定）。
 * 空 cwd 的会话归「未分类」组，同样只留一条。
 */
internal fun newestIdsByWorkspace(sessions: List<SessionItem>, home: String?): Set<String> {
    val newest = HashMap<String, SessionItem>()
    sessions.forEach { s ->
        // 局部变量别叫 key*：check-ui #6（ui-r2/check-lazy-keys.sh）按行抽「key 赋值」当 LazyList key 查前缀。
        val wsPath = canonicalWorkspacePath(s.cwd, home)
        val prev = newest[wsPath]
        val wins = prev == null || s.updatedMs > prev.updatedMs ||
            (s.updatedMs == prev.updatedMs && s.id < prev.id)
        if (wins) newest[wsPath] = s
    }
    return newest.values.mapTo(HashSet()) { it.id }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionRow(
    session: SessionItem,
    active: Boolean,
    /** 固定会话：行尾加 📌（PLAN pin-reorder-r1 P-1）。 */
    pinned: Boolean = false,
    // drawer-jank-r1 H6：每行只拿一个稳定 Long（而不是整张 readAt Map）⇒ 参数可跳过，父级重组时行不再真重建。
    readAtMs: Long,
    /** 这行是否它所在工作区的最新会话（ui-r16 R2：只有最新那条才可能绿点；由 [newestIdsByWorkspace] 一次算好）。 */
    isNewestInWorkspace: Boolean,
    selecting: Boolean = false,
    selected: Boolean = false,
    /** 血缘徽标（源侧在前、目标侧在后，PLAN r6-compat §3）；空 = 这行没父也没子。 */
    lineageChips: List<LineageChip> = emptyList(),
    /**
     * 子代理徽标（dispatch-r2 lane A1，`子代理 N 个（在跑 k）`）；空串 = 不挂。
     * 只对**当前会话**有值（清单是按会话拉的，不在抽屉里为每一行再打一次 `/v1/subagents`）。
     */
    subagentBadge: String = "",
    /** 点徽标跳到父/子会话（接现有 [dev.pi.hub.ViewModel.openSessionById] 路径）。 */
    onOpenLineage: ((String) -> Unit)? = null,
    /** `session_added` 刚插进来的行：30 s 内打 `new` 徐标。 */
    isNew: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (IntOffset) -> Unit,
) {
    val c = LocalPiColors.current
    val press = remember { PressPointTracker() }
    // 用户 2026-12-17 追加：会话行不再前置蓝转圈/状态槽位、标题不再缩进；仅工作区组头用蓝转圈。
    // 会话行状态只用副标签文字表达：active/生成中 → 绿色「生成中」；idle+parked → 「待唤醒」；live idle → 「空闲」；非 live+inactive → 「不活跃」。
    val livenessBadge = sessionLivenessBadge(session)
    val rowStatusTag = when {
        effectiveLiveness(session) == LIVENESS_ACTIVE ||
            session.lastStatus?.trim()?.equals("running", ignoreCase = true) == true -> t("live.generating")
        else -> livenessBadge
    }
    Row(
        Modifier
            .fillMaxWidth()
            // 与工作区头形成层级：外层 14dp + 内层 12dp = 26dp ≥ 24dp
            .padding(start = 14.dp, end = 8.dp, top = 1.dp, bottom = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    selected -> c.userBubble
                    active -> c.surfaceVariant
                    else -> Color.Transparent
                }
            )
            // A1-a：长按弹锚定触点的上下文菜单（同一行也走 trackPressPoint 记按下点）。
            // B-20：长按阈值只认纯函数 rowMenuTrigger（400ms，与点 ⋮ 同一目标）。
            .trackPressPoint(press)
            .combinedClickable(onClick = onClick, onLongClick = {
                if (rowMenuTrigger(android.os.SystemClock.uptimeMillis() - press.downAt)) onLongClick(press.lastPress)
            })
            // 密度：竖 padding 9→6dp，抽屉首屏可见会话数 ≥10（§3.1#2）。
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Icon(
                if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = if (selected) t("ui.selected") else t("ui.notSelected"),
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
                if (isNew) {
                    // `new` 徐标：远端（handoff/fork）刚派生出来的行，30 s 后自己消失（NEW_SESSION_BADGE_MS）。
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "new",
                        fontSize = 9.sp,
                        color = c.primary,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(c.userBubble)
                            .padding(horizontal = 4.dp),
                    )
                }
                // 行状态文字 tag（生成中/待唤醒/不活跃）：排在标题之后的 trailing 位置，不影响标题起点。
                if (rowStatusTag != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        rowStatusTag,
                        fontSize = 9.sp,
                        color = if (rowStatusTag == t("live.inactive")) c.secondary else c.success,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(c.surfaceVariant)
                            .padding(horizontal = 4.dp),
                    )
                }
            }
            // 血缘徽标（PLAN r6-compat §3）：`⇄ 交棒自 <父>` / `⑂ 派生自 <父>`（source:pi 加「（TUI）」），
            // 已有子会话则补 `⇄ 交棒给 N` / `⑂ 派生出 N`。整行可点 ⇒ 直接切到那个会话。
            if (lineageChips.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                // 一徽标一行：两个 chip 攼在一行时，第二个会被裁到屏外（vivo 真机 D1：
                // uiautomator 给的 bounds 是 `[1229,913][1440,1144]`，可见区里什么都看不到）。
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    lineageChips.forEach { chip ->
                        LineageChipView(chip = chip, onOpen = onOpenLineage)
                    }
                }
            }
            // 子代理徽标（dispatch-r2 lane A1）：与抽屉同密度的小 tag，不抢标题/时间的眼。
            if (subagentBadge.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subagentBadge,
                    fontSize = 10.sp,
                    color = c.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(c.userBubble)
                        .padding(horizontal = 4.dp)
                        .semantics { contentDescription = subagentBadge },
                )
            }
            // title 现在已经由 preview 派生（未命名会话显示首条发言）⇒ 没名字时不要再在副行重复一句；
            // 有名字时才用 preview 当副行（r10 R1：截断让旧守卫 it != title 恒真）。
            val sub = session.preview?.takeIf {
                it.isNotBlank() && !session.name.isNullOrBlank() && it != session.title
            }
            // r9 P1-8：相对时间与网页 `formatTime` 同口径（刚刚 / N 分钟前 / N 小时前 / M/D HH:mm）。
            val rel = remember(session.updatedAt) {
                formatTimeRel(session.updatedAt, System.currentTimeMillis())
            }
            if (sub != null || rel.isNotBlank()) {
                Spacer(Modifier.height(1.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        sub ?: "",
                        fontSize = 10.sp,
                        color = c.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (rel.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(rel, fontSize = 11.sp, color = c.secondary, maxLines = 1)
                    }
                }
            }
        }
        if (pinned) {
            // 固定会话的行尾徽标（小而轻：12dp，c.primary；不抢标题/时间的眼）。
            Icon(
                Icons.Outlined.PushPin,
                contentDescription = t("ui.pinned"),
                tint = c.primary,
                modifier = Modifier.padding(start = 6.dp).size(12.dp),
            )
        }
    }
}

/** 一个血缘徽标（抽屉行里的小 tag）：有目标 id 时点它切到那个会话。 */
@Composable
private fun LineageChipView(chip: LineageChip, onOpen: ((String) -> Unit)?) {
    val c = LocalPiColors.current
    val target = chip.targetId
    val clickable = target != null && onOpen != null
    Text(
        chip.text,
        fontSize = 10.sp,
        color = if (clickable) c.primary else c.secondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(c.surfaceVariant)
            .then(if (clickable) Modifier.clickable { onOpen?.invoke(target!!) } else Modifier)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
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
        Text(t("ui.selectedTurns", "n" to count), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.primary)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onSelectAll) { Text(t("common.selectAll"), fontSize = 13.sp) }
        TextButton(onClick = onCancel) { Text(t("common.cancel"), fontSize = 13.sp, color = c.secondary) }
        Button(
            onClick = onShare,
            enabled = count > 0,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = c.primary),
        ) { Text(t("ui.generateShare"), fontSize = 13.sp) }
    }
}

/** 工作区二级页：全屏覆盖层，工作区名 + 路径 + 关闭 + 该工作区全部会话。 */
@Composable
private fun WorkspaceSessionsOverlay(
    workspace: Workspace,
    st: UiState,
    onOpen: (SessionItem) -> Unit,
    /** 血缘徽标按 id 切会话（工作区二级页与抽屉同口径）。 */
    onOpenSessionById: (String) -> Unit,
    onSessionMenu: (SessionItem, IntOffset) -> Unit,
    onToggleSession: (SessionItem) -> Unit,
    onSelectAllSessions: (List<String>) -> Unit,
    onCancelSelection: () -> Unit,
    onShareSessions: () -> Unit,
    onDeleteSessions: () -> Unit,
    onClose: () -> Unit,
) {
    val c = LocalPiColors.current
    // 二级页与抽屉同口径：查提交式稳定顺序（PLAN session-order-r1 §1.1），不再按实时 updatedAt 排。
    val sessions = remember(st.sessions, st.sessionOrder, workspace.path, st.home) {
        val orderIndex = HashMap<String, Int>(st.sessionOrder.ids.size)
        st.sessionOrder.ids.forEachIndexed { i, id -> orderIndex[id] = i }
        st.sessions
            .filter { canonicalWorkspacePath(it.cwd, st.home) == workspace.path }
            .sortedWith(
                compareBy<SessionItem> { orderIndex[it.id] ?: Int.MAX_VALUE }
                    .thenByDescending { st.sessionOrder.ranks[it.id] ?: 0L }
                    .thenBy { it.id },
            )
    }
    // 二级页只有「关闭」一个控件，系统返回键也走关闭。
    BackHandler(enabled = true) { onClose() }
    // id → 行：血缘徽标把父/子 id 换成标题（跨工作区的父会话也可能用到，直接用全量列表）。
    val sessionById = remember(st.sessions) { st.sessions.associateBy { it.id } }
    // ui-r16 R2：二级页与抽屉同口径——绿点只给每个工作区最新那一条（不追溯）。
    val newestSessionIds = remember(st.sessions, st.home) {
        newestIdsByWorkspace(st.sessions, st.home)
    }
    Surface(color = c.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarInsets()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                            // `~` 缩写 + 末两段（1a）：二级页标题下不再从根目录开始截断
                            pathDisplayLabel(workspace.path, LocalPiHome.current),
                            fontSize = 11.sp,
                            color = c.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = t("common.close"), tint = c.secondary)
                }
            }
            HorizontalDivider(color = c.outline)
            if (selectionToolbarVisible(st.sessionSelection, st.selectedSessionIds.size)) {
                SelectionToolbar(
                    countLabel = t("ui.selectedCount", "n" to st.selectedSessionIds.size),
                    onSelectAll = { onSelectAllSessions(sessions.map { it.id }) },
                    onCancel = onCancelSelection,
                )
            }
            Text(
                t("ui.allSessions", "n" to sessions.size),
                fontSize = 11.sp,
                color = c.secondary,
                modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 4.dp),
            )
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                items(sessions, key = { "wsall-${it.id}" }) { s ->
                    SessionRow(
                        session = s,
                        active = s.id == st.currentId,
                        readAtMs = st.readAt[s.id] ?: 0L,
                        isNewestInWorkspace = s.id in newestSessionIds,
                        selecting = st.sessionSelection,
                        selected = s.id in st.selectedSessionIds,
                        lineageChips = lineageChips(s) { pid -> sessionById[pid]?.title },
                        onOpenLineage = onOpenSessionById,
                        subagentBadge = if (s.id == st.currentId) st.subagentBadge else "",
                        onClick = { if (sessionRowTap(st.sessionSelection) == SessionRowTap.TOGGLE) onToggleSession(s) else onOpen(s) },
                        onLongClick = { anchor -> onSessionMenu(s, anchor) },
                    )
                }
            }
            if (selectionToolbarVisible(st.sessionSelection, st.selectedSessionIds.size)) {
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
        title = { Text(t("ui.toShare")) },
        text = {
            ScrollableDialogBody(maxHeight = 420.dp, spacing = 0.dp) {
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
            TextButton(onClick = onShare) { Text(t("ui.share"), color = c.primary) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onCopy) { Text(t("common.copy"), color = c.secondary) }
                TextButton(onClick = onDismiss) { Text(t("common.cancel"), color = c.secondary) }
            }
        },
    )
}

/** 模型 chip 文本：当前模型尾部 ≤18 字符，空则「模型」。 */
private fun modelChipLabel(currentModel: String?): String {
    if (currentModel.isNullOrBlank()) return Strings.t("ui.modelChip")
    return if (currentModel.length <= 18) currentModel else "…" + currentModel.takeLast(17)
}

/** 推理强度本地化：与网页端同一张表（r9 P1-13：off→关 / minimal→极简 / low→低 / medium→中 / high→高 / xhigh→极高 / max→最大）。 */
fun reasoningLabel(level: String): String = when (level) {
    "off" -> Strings.t("ui.reasoningOff")
    "minimal" -> Strings.t("ui.reasoningMinimal")
    "low" -> Strings.t("ui.reasoningLow")
    "medium" -> Strings.t("ui.reasoningMedium")
    "high" -> Strings.t("ui.reasoningHigh")
    "xhigh" -> Strings.t("ui.reasoningXHigh")
    "max" -> Strings.t("ui.reasoningMax")
    else -> level
}

/* --------------------- 路径展示与联想（纯函数；单测 PathDisplayTest） --------------------- */

/**
 * `/home/x/a/b` → `~/a/b`（1a）。home 未知或不匹配时原样返回，绝不吞掉路径。
 */
internal fun shortenPath(path: String, home: String?): String {
    val p = path.trim()
    if (p.isEmpty()) return p
    val h = home?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return p
    if (p == h) return "~"
    if (p.startsWith("$h/")) return "~" + p.removePrefix(h)
    return p
}

/** 路径末段（候选主行 label）；根 `/` 返回 `/`。 */
internal fun pathLeaf(path: String): String {
    val p = path.trim().trimEnd('/')
    if (p.isEmpty()) return path.trim()
    val i = p.lastIndexOf('/')
    return if (i < 0) p else p.substring(i + 1)
}

/**
 * 窄屏路径标签（1b）：`~` 缩写后只保留末两段，中间用 `…` 省略（`~/…/foo/bar`）。
 * 末两段以内原样返回，保证「看得出是哪一层」；home 未知时按绝对路径同样缩到末两段。
 */
internal fun pathDisplayLabel(path: String, home: String?): String {
    val raw = path.trim()
    if (raw.isEmpty()) return raw
    val shortened = shortenPath(raw, home)
    if (shortened == "~" || shortened == "/") return shortened
    val homeBased = shortened.startsWith("~/")
    val body = shortened.removePrefix("~/").removePrefix("/")
    val segs = body.split('/').filter { it.isNotEmpty() }
    if (segs.size <= 2) return shortened
    val prefix = when {
        homeBased -> "~/"
        shortened.startsWith("/") -> "/"
        else -> ""
    }
    return prefix + "…/" + segs.takeLast(2).joinToString("/")
}

/**
 * 提交前把 `~` / `~/foo` 展开成 home（1d 定死：客户端展开，服务端不做 shell 展开）。
 * home 未知时原样返回，由服务端决定是否能解析。
 */
internal fun resolveHomePath(input: String, home: String?): String {
    val p = input.trim()
    val h = home?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
    return when {
        p == "~" -> h ?: p
        p.startsWith("~/") -> h?.let { it + p.removePrefix("~") } ?: p
        else -> p
    }
}

/**
 * 把输入框文本拆成「要列哪个目录」+「最后一段前缀」（1c 真联想：敲一半也能列）：
 * `~/pi-hu` → (`~`, `pi-hu`)；`/home/x/` → (`/home/x`, "")；`/home/x` → (`/home`, `x`)；
 * `remake` → (`<home>`, `remake`)；空串 → (`<home>`, "")。home 未知时目录为空串（无从列）。
 */
internal fun pathInputDir(input: String, home: String?): Pair<String, String> {
    val raw = input.trim()
    if (raw.isEmpty()) return (home ?: "") to ""
    if (raw == "~" || raw == "/") return raw to ""
    if (raw.endsWith("/")) {
        val dir = resolveHomePath(raw.trimEnd('/'), home).ifEmpty { "/" }
        return dir to ""
    }
    if (!raw.contains('/')) {
        // 只有一段：按 home 下的一级名理解（本地候选另有末段包含匹配）
        return (home ?: "") to raw
    }
    val resolved = resolveHomePath(raw, home)
    val dir = pathParent(resolved).ifEmpty { "/" }
    return dir to pathLeaf(resolved)
}

/**
 * 主机 home 的最佳猜测：服务端给的最优先，否则从已知绝对路径里认 `/home/<user>`、`/Users/<user>`、`/root`。
 * 猜不到返回 null（路径展示退化为原样）。
 */
internal fun guessHome(paths: List<String>, serverHome: String?): String? {
    serverHome?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }?.let { return it }
    val re = Regex("^(/home/[^/]+|/Users/[^/]+|/root)(/|$)")
    for (p in paths) {
        val hit = re.find(p.trim()) ?: continue
        return hit.groupValues[1]
    }
    return null
}

/**
 * 退化联想（1d）：主机目录列举不可用时，从「最近使用 + 会话 cwd + 工作区」（含其各级父目录）
 * 里按前缀过滤。查询是绝对路径（或 `~/…`）按路径前缀匹配；只输片段时按末段包含匹配。
 */
internal fun localPathSuggestions(
    query: String,
    sources: List<String>,
    home: String?,
    limit: Int = 8,
): List<String> {
    val candidates = LinkedHashSet<String>()
    for (s in sources) {
        var p = s.trim().trimEnd('/')
        if (p.isEmpty() || !p.startsWith("/")) continue
        candidates += p
        var parent = pathParent(p)
        while (parent.isNotEmpty()) {
            candidates += parent
            parent = pathParent(parent)
        }
    }
    val resolved = resolveHomePath(query, home).trim().trimEnd('/')
    val filtered = if (resolved.isEmpty()) {
        candidates.toList()
    } else if (resolved.startsWith("/")) {
        // 选中/输入完整目录后不再把同值自身当候选（web-group-ux-r1，与 web cwd-picker.js 同口径）。
        candidates.filter { it != resolved && it.startsWith(resolved) }
    } else {
        candidates.filter { it.substringAfterLast('/').contains(resolved, ignoreCase = true) }
    }
    return filtered.take(limit)
}

/** 点候选项后的补全值：目录统一补上尾 `/`，方便接着往里敲。 */
internal fun completeDirPath(path: String): String {
    val p = path.trim()
    if (p.isEmpty() || p == "/") return "/"
    return p.trimEnd('/') + "/"
}

/** 本地候选来源：最近使用 + 会话 cwd + 工作区（去重，保持优先级顺序）。 */
internal fun pathSources(st: UiState): List<String> =
    // 服务端活跃工作区排最前：手机从没打开过的主机工作区也要能直接选中（PLAN workspace-search-r1 §2.2）。
    (st.serverWorkspaces.map { it.path } + listOf(st.activeCwd, st.cwd) + st.recentCwds +
        st.workspaces.map { it.path } + st.sessions.mapNotNull { it.cwd })
        .map { it.trim() }
        .filter { it.isNotBlank() && !isForeignHomePath(it, st.home) }
        .distinct()

/**
 * 两行候选（1b）：主行末段加粗（+ 来源标签），次行 `~` 缩写的父目录。
 * 比单行截断重要：窄屏/特大字号下也能看清「是哪一层、从哪来」。
 */
@Composable
private fun PathCandidateRow(path: String, hint: String?, onClick: () -> Unit) {
    val c = LocalPiColors.current
    val home = LocalPiHome.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pathLeaf(path),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (hint != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        hint,
                        fontSize = 9.sp,
                        color = c.secondary,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(c.surfaceVariant)
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                pathDisplayLabel(pathParent(path).ifBlank { path }, home),
                fontSize = 10.sp,
                color = c.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(t("ui.complete"), fontSize = 10.sp, color = c.primary, maxLines = 1)
    }
}

/**
 * 联想候选列表（1c/1d）：本地来源始终给（不敲 `/`、`_`、`-` 也能选到），
 * 主机目录列举可用时再列该目录下的子目录；不可用就只给本地并注明「（未开启主机目录联想）」。
 */
@Composable
private fun PathSuggestionList(
    query: String,
    listing: PathListing,
    sources: List<String>,
    /** 候选列表高度上限：默认 212dp（主界面手动路径）；新建工作区弹窗传 320dp 多露几项。 */
    listMaxHeight: Dp = 212.dp,
    onPick: (String) -> Unit,
) {
    val c = LocalPiColors.current
    val home = LocalPiHome.current
    // 真联想：先把输入拆成「目录 + 段前缀」，主机的 entries 按段前缀过滤（敲一半就能选）
    val (typedDir, fragment) = pathInputDir(query, home)
    val resolvedDir = resolveHomePath(typedDir, home).trimEnd('/').ifEmpty { "/" }
    val hostDir = listing.dir.trimEnd('/').ifEmpty { "/" }
    val hostReady = !listing.unsupported && !listing.loading && listing.error == null && hostDir == resolvedDir
    val resolvedQuery = resolveHomePath(query, home).trim().trimEnd('/')
    val hostEntries = if (hostReady) {
        listing.entries
            .filter { it.isDir }
            // 点开头的目录只在明确输入 `.` 时才列，避免候选被 .cache/.git 淹没
            .filter { fragment.startsWith(".") || !it.name.startsWith(".") }
            .filter { fragment.isEmpty() || it.name.startsWith(fragment, ignoreCase = true) }
            // 当前输入本身（完整路径）不再作为候选 -- 选完目录后不弹同值气泡。
            .filter { e -> (resolvedDir.trimEnd('/') + "/" + e.name) != resolvedQuery }
            .take(60)
    } else {
        emptyList()
    }
    val locals = localPathSuggestions(query, sources, home)
    Column(Modifier.fillMaxWidth()) {
        Text(
            t("ui.candidatesHint"),
            fontSize = 10.sp,
            color = c.secondary,
            modifier = Modifier.padding(start = 2.dp, bottom = 1.dp),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = listMaxHeight)
                .verticalScroll(rememberScrollState()),
        ) {
            // 主机目录优先（真联想是主路径），已用路径排在后面兜底。
            // 补全值统一缩成 `~/…`：窄屏少敲十几个字符，输符号的成本也省了（1d）。
            hostEntries.forEach { e ->
                val full = resolvedDir.trimEnd('/') + "/" + e.name
                PathCandidateRow(path = full, hint = t("ui.dir")) {
                    onPick(completeDirPath(shortenPath(full, home)))
                }
            }
            locals.forEach { p ->
                PathCandidateRow(path = p, hint = t("ui.used")) {
                    onPick(completeDirPath(shortenPath(p, home)))
                }
            }
        }
        val note = when {
            listing.loading -> t("ui.listingHostDir")
            listing.unsupported -> t("ui.listingHostDisabled")
            listing.error != null -> t("ui.listingHostFallback", "detail" to listing.error)
            hostEntries.isEmpty() && locals.isEmpty() -> t("ui.listingNoMatch")
            else -> null
        }
        if (note != null) {
            Text(
                note,
                fontSize = 10.sp,
                color = c.secondary,
                modifier = Modifier.padding(start = 2.dp, top = 2.dp),
            )
        }
    }
}

/**
 * 远程浏览服务器主机目录（对齐 web `#cwd-picker-modal`）：一层只列子目录、隐藏 `.` 开头、按名排序。
 * 复用 `vm.listPathDir` / `st.pathListing`（`/v1/workspace?path=&list=1`）；返回按钮「选择此文件夹」
 * 把当前目录写回路径输入框，避免用户手敲 `/home/<user>/...` 出错。
 */
@Composable
private fun FolderPickerDialog(
    home: String?,
    listing: PathListing,
    onRequestListing: (String) -> Unit,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    val displayHome = home ?: LocalPiHome.current
    val currentDir = listing.dir.ifBlank { displayHome ?: "" }
    val subdirs = remember(listing.entries) {
        pickerSubdirs(listing.entries.map { PickerDirEntry(it.name, it.isDir) })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("cwdPicker.title"), fontSize = 16.sp) },
        text = {
            HostDirBrowser(
                currentDir = currentDir,
                home = displayHome,
                subdirs = subdirs,
                loading = listing.loading,
                error = listing.error,
                unsupported = listing.unsupported,
                upLabel = t("cwdPicker.up"),
                homeLabel = t("cwdPicker.home"),
                emptyText = t("cwdPicker.empty"),
                loadFailed = { t("cwdPicker.loadFailed", "message" to it) },
                onNavigate = onRequestListing,
                listMaxHeight = 280.dp,
                pathMaxLines = 2,
                pathFallback = t("cwdPicker.home"),
                header = {
                    if (displayHome != null) {
                        Text(t("cwdPicker.home") + " · " + displayHome, fontSize = 11.sp, color = c.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                listHeader = { HorizontalDivider(color = c.outline.copy(alpha = 0.5f)) },
            ) { entry, childPath ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onRequestListing(childPath) }
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        entry.name,
                        fontSize = 13.sp,
                        color = c.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = c.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onPick(currentDir) },
                enabled = currentDir.isNotBlank() && listing.error == null && !listing.loading,
                modifier = Modifier.heightIn(min = 40.dp),
            ) { Text(t("cwdPicker.select"), color = c.primary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 40.dp)) {
                Text(t("common.cancel"))
            }
        },
    )
}

/**
 * 路径输入框（1c/1d）：输入即联想、点候选补完到该目录、右侧「粘贴」省掉 `/ _ -` 的键盘输入，
 * 下方「选择文件夹」打开服务器目录浏览器（对齐 web cwd-picker）。
 * 主界面「手动输入路径」与「新建工作区」共用这一个实现。
 */
@Composable
private fun PathField(
    value: String,
    onValueChange: (String) -> Unit,
    home: String?,
    listing: PathListing,
    sources: List<String>,
    onRequestListing: (String) -> Unit,
    /** 候选列表高度上限；见 [PathSuggestionList]。 */
    listMaxHeight: Dp = 212.dp,
) {
    val c = LocalPiColors.current
    val context = LocalContext.current
    var pickerOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                onValueChange(it)
                onRequestListing(it)
            },
            singleLine = true,
            label = { Text(t("ui.pathPlaceholder"), maxLines = 1) },
            placeholder = { PiPlaceholder(UiCopy.cwd) },
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                IconButton(onClick = {
                    val pasted = readClipboardText(context).trim()
                    if (pasted.isNotEmpty()) {
                        onValueChange(pasted)
                        onRequestListing(pasted)
                    }
                }) {
                    Icon(Icons.Outlined.ContentPaste, contentDescription = t("ui.pastePath"), tint = c.secondary)
                }
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(
                onClick = {
                    pickerOpen = true
                    onRequestListing(folderPickerStartPath(value, home))
                },
                // 紧贴字段右下的紧凑动作：竖向 0 内边距 + ≥40dp 触控高度
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 40.dp),
            ) { Text(t("cwdPicker.browse"), fontSize = 12.sp, color = c.primary) }
        }
        PathSuggestionList(
            query = value,
            listing = listing,
            sources = sources,
            listMaxHeight = listMaxHeight,
            onPick = { completed ->
                onValueChange(completed)
                onRequestListing(completed)
            },
        )
    }
    if (pickerOpen) {
        FolderPickerDialog(
            home = home,
            listing = listing,
            onRequestListing = onRequestListing,
            onPick = { chosen ->
                onValueChange(chosen)
                onRequestListing(chosen)
                pickerOpen = false
            },
            onDismiss = {
                pickerOpen = false
                onRequestListing(value)
            },
        )
    }
}

/* ------------------------ 上下文菜单（B2 / A1-a，锚定触点） ------------------------ */

/** 上下文菜单的目标：会话或工作区；[anchor] 是触点（窗口坐标 px），菜单从这里长出来。 */
private sealed interface ActionSheetTarget {
    val anchor: IntOffset
    data class SessionTarget(val item: SessionItem, override val anchor: IntOffset) : ActionSheetTarget
    /** 会话内入口（web-pin-menu-r1 U2）：内容级操作只作用于当前会话 [id]。 */
    data class SessionContentTarget(val id: String, override val anchor: IntOffset) : ActionSheetTarget
    data class WorkspaceTarget(
        val item: Workspace,
        val count: Int,
        override val anchor: IntOffset,
    ) : ActionSheetTarget
}

/** 上下文菜单里的一项；[enabled] = false 时置灰且不响应。 */
private data class SheetAction(
    val label: String,
    val enabled: Boolean = true,
    /** 可选的行首图标（目前只有「固定/取消固定」用 📌）；null = 只有文案（旧项的排版一字不变）。 */
    val leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    val onClick: () -> Unit,
)

/**
 * 「按下点」记录器（窗口坐标 px）。`combinedClickable` 的 `onLongClick` 不带坐标，所以先用
 * [trackPressPoint] 在 Initial pass 记下 down 的位置：只观测、不消费事件，点击 / 涟漪 /
 * 长按判定仍归 `combinedClickable`。
 */
private class PressPointTracker {
    var origin: IntOffset = IntOffset.Zero
    var size: IntSize = IntSize.Zero
    /** 按下时刻（uptimeMillis）：B-20 长按阈值判据 rowMenuTrigger 的输入。 */
    var downAt: Long = 0L

    /** 最近一次按下的位置（窗口坐标）：长按菜单锚在它上面。 */
    var lastPress: IntOffset = IntOffset.Zero

    /** 没有触点的入口（⋮）用：从组件右下角朝外长。 */
    fun tail(): IntOffset = origin + IntOffset(size.width, size.height)
}

private fun Modifier.trackPressPoint(tracker: PressPointTracker): Modifier = this
    .onGloballyPositioned { coords ->
        val p = coords.positionInWindow()
        tracker.origin = IntOffset(p.x.roundToInt(), p.y.roundToInt())
        tracker.size = coords.size
    }
    .pointerInput(tracker) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                tracker.downAt = android.os.SystemClock.uptimeMillis()
                tracker.lastPress =
                    tracker.origin + IntOffset(down.position.x.roundToInt(), down.position.y.roundToInt())
            }
        }
    }

/**
 * 把菜单左上角钉在触点 [point] 上（坐标已是窗口绝对坐标，所以不看 anchorBounds）：
 * 几何判据在纯函数 `touchMenuPlacement`（`MenuPlacement.kt`，B-7）；这里只做 Compose 类型转换。
 */
internal class TouchMenuPositionProvider(private val point: IntOffset) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val placed = touchMenuPlacement(
            pointX = point.x,
            pointY = point.y,
            windowWidth = windowSize.width,
            windowHeight = windowSize.height,
            menuWidth = popupContentSize.width,
            menuHeight = popupContentSize.height,
        )
        return IntOffset(placed.x, placed.y)
    }
}

/**
 * 全应用唯一的上下文菜单（B2 / A1-a）：会话长按、工作区长按、工作区 ⋮、消息气泡长按四处都调它。
 * 实现是锚定触点的 [Popup]（不是 Dialog / 全屏 sheet / 新页面）：`focusable = true` ⇒
 * 点外部、返回键、失焦即销毁。函数名沿用 r6 的 `ActionSheet`（`check-ui.sh` 旧段 10 按名计数）。
 */
@Composable
private fun ActionSheet(
    anchor: IntOffset,
    title: String?,
    subtitle: String?,
    actions: List<SheetAction>,
    onDismiss: () -> Unit,
) {
    val c = LocalPiColors.current
    Popup(
        popupPositionProvider = remember(anchor) { TouchMenuPositionProvider(anchor) },
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            color = c.surface,
            shape = RoundedCornerShape(14.dp),
            shadowElevation = 10.dp,
            modifier = Modifier.widthIn(min = 168.dp, max = 300.dp),
        ) {
            Column(Modifier.padding(vertical = 4.dp)) {
                if (!title.isNullOrBlank()) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp)) {
                        Text(
                            title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                subtitle,
                                fontSize = 11.sp,
                                color = c.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    HorizontalDivider(color = c.outline)
                }
                actions.forEach { action ->
                    val rowModifier = Modifier
                        .fillMaxWidth()
                        .semantics { role = Role.Button }
                        .clickable(enabled = action.enabled) {
                            action.onClick()
                            onDismiss()
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                    val tint = if (action.enabled) c.onBackground else c.secondary
                    val icon = action.leadingIcon
                    if (icon == null) {
                        Text(
                            action.label,
                            fontSize = 14.sp,
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = rowModifier,
                        )
                    } else {
                        Row(rowModifier, verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                action.label,
                                fontSize = 14.sp,
                                color = tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * rewind-any-point-r1（N6）：会话内菜单末尾的「回退到任意点位…」项。
 * 定义放在 [SessionContentSheet] 之前：B-10 冻结项表（`sessionActionIds` 与既有 6 项顺序）不动，
 * 跨端夹具 `SessionMenuTest` 的会话内菜单源码切片也只认既有项。
 */
@Composable
private fun rewindPickerMenuAction(vm: AppViewModel, id: String): SheetAction =
    SheetAction(t("rewind.menuOpenPicker")) { vm.openRewindPicker(id) }

/**
 * 会话内内容级操作（web-pin-menu-r1 U2）：对齐 web 顶栏 ⋯（分叉/导出分享/压缩前历史）+ 会话条（压缩）。
 * 由 ChatTopBar 的会话菜单键打开（锚在触点）；只作用于当前会话 [id]，不再对非当前会话 spawn pi。
 */
@Composable
private fun SessionContentSheet(vm: AppViewModel, id: String, anchor: IntOffset, onDismiss: () -> Unit) {
    ActionSheet(
        anchor = anchor,
        title = null,
        subtitle = null,
        // B-10（U1=B）：项集/顺序只认 SessionActions.kt#sessionActionIds（有会话才给 6 项）；
        // rewind-any-point-r1（N6）在其后追加「回退到任意点位…」。
        actions = sessionContentActions(vm, id) + rewindPickerMenuAction(vm, id),
        onDismiss = onDismiss,
    )
}

/** B-10 会话动作 id → SheetAction（fork/export/share/compact/entries/usage；usage 复用既有用量弹窗）。 */
@Composable
private fun sessionContentActions(vm: AppViewModel, id: String): List<SheetAction> {
    val ids = sessionActionIds(id.isNotBlank())
    val all = listOf(
        "fork" to SheetAction(t("ui.forkAsBranch")) { vm.forkSession(id) },
        "export" to SheetAction(t("ui.exportHtml")) { vm.exportSession(id, share = false) },
        "share" to SheetAction(t("ui.share")) { vm.shareSession(id) },
        "compact" to SheetAction(t("ui.compactContext")) { vm.compactSession(id) },
        "entries" to SheetAction(t("ui.preCompactHistory")) { vm.openSessionEntries(id) },
        "usage" to SheetAction(label = t("usage.title")) { vm.showUsage() },
    )
    return ids.mapNotNull { actionId -> all.firstOrNull { it.first == actionId }?.second }
}

/**
 * android-group-menu R2：已有分组气泡的就地重命名输入框（紧贴气泡内，不弹中心对话帧）。
 * 进编辑态自动 focus 并全选；Enter/IME Done 提交（空名在调用方不提交）；Esc / 返回键取消还原。
 */
@Composable
private fun WorkspaceGroupInlineRenameField(
    initial: String,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val c = LocalPiColors.current
    val keyboard = LocalSoftwareKeyboardController.current
    val renameAria = t("drawer.groupRenameField", "name" to initial)
    var value by remember(initial) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BasicTextField(
        value = value,
        onValueChange = { value = it },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onBackground, fontSize = 12.sp),
        cursorBrush = SolidColor(c.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            keyboard?.hide()
            onSubmit(value.text)
        }),
        modifier = Modifier
            .widthIn(min = 72.dp, max = 150.dp)
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.Escape -> {
                            keyboard?.hide()
                            onCancel()
                            true
                        }
                        Key.Enter -> {
                            keyboard?.hide()
                            onSubmit(value.text)
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .semantics { contentDescription = renameAria },
    )
    BackHandler { keyboard?.hide(); onCancel() }
}
