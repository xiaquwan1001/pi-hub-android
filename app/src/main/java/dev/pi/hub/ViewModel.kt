package dev.pi.hub

import android.app.Application
import android.net.Uri
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import org.json.JSONObject
import java.io.File

/** 扩展 UI 对话框（`method ∈ select|confirm|input|editor`，阻塞 pi 直到回答）。timeout 为毫秒。 */
data class UiRequest(
    val uiId: String,
    val method: String,
    val title: String,
    val message: String?,
    val options: List<String>,
    val placeholder: String?,
    /** editor 的预填文本（服务端 `ui_request.prefill`）；空则空白起步。 */
    val prefill: String?,
    val timeoutMs: Long?,
    val receivedAt: Long,
)

/** 流式中的正文草稿：只在独立 flow 里更新，不进 UiState，避免每个 delta 触发整屏重组。 */
data class StreamDraft(val key: Long, val text: String, val reasoning: String)

/**
 * 一次 SSE 订阅的归属对象（A2-P0-1）：帧时间戳、增量缓冲、当前 Call 都挂在它上面。
 * 旧连接被 [AppViewModel.stopSse] 取消后，它的迟到帧既读不到新连接的缓冲，也刷新不了新连接的判死计时。
 */
private class SseSession(val id: String) {
    @Volatile
    var lastFrameAt: Long = 0L

    @Volatile
    var call: Call? = null

    val lock = Any()
    val pendingText = StringBuilder()
    val pendingThinking = StringBuilder()
}

/** 底栏横幅配色：notify 的 notifyType/level 与客户端本地提示共用。 */
enum class BannerLevel { INFO, WARN, ERROR }

/**
 * 设备配对状态（PLAN auth-simple §1.5）：配对 = 「输入 6 位码 → 一次 claim 请求」，没有轮询。
 * [Pairing] 只是 claim 在网络上的那一瞬（按钮置忙），结果要么 [Paired] 要么 [Error]。
 */
sealed interface PairingState {
    data object Idle : PairingState
    data object Pairing : PairingState
    data object Paired : PairingState
    data class Error(val message: String) : PairingState
}

/**
 * 「关于」段的状态（PLAN mobile-r4 C6）：客户端/服务端版本 + 自动检查更新的设置与最近一次结果。
 * [lastCheckMs] 只记录**成功**检查的时刻：失败也推进的话，断网一次就要等一整个周期才再查。
 */
data class AppInfo(
    val versionName: String = "",
    val versionCode: Long = 0L,
    val serverVersion: String? = null,
    val lastCheckMs: Long = 0L,
    val autoCheck: Boolean = DEFAULT_AUTO_UPDATE,
    val interval: UpdateInterval = DEFAULT_UPDATE_INTERVAL,
    val checking: Boolean = false,
    /** 最近一次成功检查的结果（null = 还没查过/没查到）。 */
    val result: UpdateInfo? = null,
    /** 最近一次检查失败的原因（静默检查也记，但不弹横幅）。 */
    val error: String? = null,
)

data class UiState(
    val configured: Boolean = false,
    val checking: Boolean = false,
    val serverOk: Boolean = false,
    val sessions: List<SessionItem> = emptyList(),
    val sessionsLoading: Boolean = false,
    /** 服务端给出的全局会话数（`/v1/sessions.total`）；旧服务端 = 当前已载入条数。 */
    val sessionsTotal: Int = 0,
    /** false = 抽屉只拉了首屏一页（50 条）；打开二级页/长按分享时补拉全量。 */
    val sessionsFull: Boolean = false,
    val currentId: String? = null,
    val currentTitle: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val streaming: Boolean = false,
    val statusText: String? = null,
    val error: String? = null,
    val loadingHistory: Boolean = false,
    /** 首屏只拉了最近 HISTORY_PAGE 条，还有更早的没载入（往上翻/点按钮再拉一页）。 */
    val historyTruncated: Boolean = false,
    val loadingMoreHistory: Boolean = false,
    /** 当前列表来自本地缓存（还没等网络回来）：界面上不转圈，只标一行「本地缓存」。 */
    val historyFromCache: Boolean = false,
    /** 会话历史本地缓存开关 + 保留天数（0 = 不自动清理）。 */
    val cacheEnabled: Boolean = true,
    val cacheRetentionDays: Int = 7,
    /** 缓存用量（设置页展示与「立即清理」后刷新）。 */
    val cacheStats: CacheStats = CacheStats(),
    val thinkingLevel: String = "medium",
    val thinkingLevels: List<String> = listOf("off", "low", "medium", "high"),
    val models: List<ModelInfo> = emptyList(),
    /** 当前会话的模型别名（`provider/id`），供底栏模型按钮展示。 */
    val currentModel: String? = null,
    val workspaces: List<Workspace> = emptyList(),
    /** 用户显式隐藏的工作区（归一化后的绝对路径）；设置页可逐条「取消隐藏」。 */
    val hiddenWorkspaces: List<String> = emptyList(),
    val activeCwd: String = "",
    val showUsage: Boolean = false,
    val autoRead: Boolean = false,
    /** 侧边栏里收起（只显示工作区头）的工作区路径。 */
    val collapsedWorkspaces: Set<String> = emptySet(),
    /** 字号档位：follow / small / normal / large / xlarge / xxlarge。 */
    val fontScale: String = "follow",
    /** 手动字号档位（F5）：「跟随系统」关掉时回到它。 */
    val fontScaleManual: String = "normal",
    /** 最近使用过的 cwd（主界面「工作目录」下拉，最近使用倒序）。 */
    val recentCwds: List<String> = emptyList(),
    /** 主机 home（服务端列举响应里的 `home`，或从已知绝对路径认出的 `/home/<user>`）；路径 `~` 缩写用。 */
    val home: String? = null,
    /** 路径输入框联想状态（`/v1/workspace?path=&list=1`）；不支持/失败 ⇒ unsupported。 */
    val pathListing: PathListing = PathListing(),
    /** `/v1/plugins` 的结果（null = 没拉/失败）；三段：主机已安装 / hub 已加载 / 客户端接入点。 */
    val plugins: PluginsInfo? = null,
    val pluginsError: String? = null,
    val attachments: List<PendingAttachment> = emptyList(),
    val speakingKey: Long? = null,
    val showSettings: Boolean = false,
    /** 「关于」是设置页的二级页：showAbout 压栈在 showSettings 之上，关掉要回设置页而不是聊天页。 */
    val showAbout: Boolean = false,
    /** 「使用教程」与「关于」同级：同样是设置页的二级页，关掉回设置页。 */
    val showTutorial: Boolean = false,
    val baseUrl: String = "",
    /** 多地址（F1）：已保存的地址（含生效地址，首个地址之外的都靠「添加」进来）。 */
    val hostAddresses: List<String> = emptyList(),
    /** 默认端口：像改 IP 一样能单独配（http 地址没写端口就用它；https 的 443 不动）。 */
    val defaultPort: String = "6768",
    /** 最近一次全部测速的结果（F1）：空 = 还没测过；设置页据此显示延迟徽标。 */
    val addressProbes: List<AddressProbe> = emptyList(),
    val probingAddresses: Boolean = false,
    /** 自动选最快地址（F1）；关掉后只在当前地址不可达时回退。 */
    val autoAddress: Boolean = true,
    /**
     * 服务端 `/v1/reach` 给出的「还能这样连」的地址（onboarding-r13）：
     * null = 还没请求过；空表 = 请求成功但没有新地址（都已存在/都不适用）。
     */
    val reachSuggestions: List<ReachCandidate>? = null,
    val reachLoading: Boolean = false,
    val reachError: String? = null,
    /** 服务端的一句话建议（只监听回环时告诉用户走 USB/Tailscale），与建议地址一起展示。 */
    val reachNextStep: String? = null,
    val token: String = "",
    val cwd: String = "",
    /** 服务端 /stats 的上下文占用；失败/未拉到时为 null（仅不显示，不报错）。 */
    val contextUsage: ContextUsage? = null,
    val serverStats: RemoteStats? = null,
    /** `/v1/commands` 的 slash 候选（客户端 5 min 缓存）。 */
    val commands: List<SlashCommand> = emptyList(),
    /** 橙色 warn banner：扩展错误 / 导出提示等非阻断文案。 */
    val warnBanner: String? = null,
    val warnLevel: BannerLevel = BannerLevel.WARN,
    /** 待回答的扩展 UI 对话框队列：first 是当前显示的那条，答完自动弹下一条。 */
    val uiRequests: List<UiRequest> = emptyList(),
    /** 一次性提示（如「该请求已过期」），几秒后自动消失。 */
    val uiNotice: String? = null,
    /** `ui_notify` setStatus 的按键覆盖（statusKey → statusText）。r11 E3 起不再渲染成常驻底栏行。 */
    val statusOverrides: Map<String, String> = emptyMap(),
    /** 点了折叠的 user 条目键（`entryId ?: 消息 key`，见 [collapseKeyOf]）；切会话/新建清空。 */
    val collapsedUserKeys: Set<String> = emptySet(),
    /** 本地已读时间戳（会话 id → epoch millis）：抽屉三态图标的「完成未读」绿点据此判定。 */
    val readAt: Map<String, Long> = emptyMap(),
    /** 停止时从队列拿回来、待塞回输入框的文本。 */
    val draftRestore: String? = null,
    /** 长按「编辑并发送」进入内联编辑态的那条消息 key（null = 没有在编辑；同一时刻只允许一条）。 */
    val editingMessageKey: Long? = null,
    /**
     * 「更早一页」成功插到列表前面的次数（只增不减）。MessageList 用它当触发点恢复滚动锚点：
     * 全量重拉（[reloadAllHistory]，key 会重排）不算一页，不参与锚点恢复。
     */
    val olderPagesLoaded: Int = 0,
    /** 导出完成、待分享的本地 HTML 路径。 */
    val shareFile: String? = null,
    val exporting: Boolean = false,
    /** 侧边栏会话多选（分享/删除）模式；selectedSessionIds 是命中的会话 id。 */
    val sessionSelection: Boolean = false,
    val selectedSessionIds: Set<String> = emptySet(),
    /** 会话内轮次多选（分享）模式；selectedTurnKeys 是 buildTurns 给出的轮 key。 */
    val turnSelection: Boolean = false,
    val selectedTurnKeys: Set<Long> = emptySet(),
    /** 侧边栏「查看全部会话」二级页当前展开的工作区（null = 不显示）。 */
    val expandedWorkspace: Workspace? = null,
    /** 生成的待分享 markdown 正文（null = 不显示预览对话框）。 */
    val sharePreview: String? = null,
    /** 待分享 markdown 的本地文件路径（cacheDir/share 下的 .md），点「分享」时走 ACTION_SEND。 */
    val sharePreviewPath: String? = null,
    /** 设备配对状态 + 设备身份（配对卡片用；deviceToken 持久化后才算 paired）。 */
    val pairingState: PairingState = PairingState.Idle,
    val deviceId: String = "",
    val deviceName: String = "",
    /** 配对完成时刻（epoch millis；0 = 未配对）。 */
    val pairedAt: Long = 0L,
    /** 「关于」段：版本号 + 自动检查更新（C6）。 */
    val appInfo: AppInfo = AppInfo(),
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val _state = MutableStateFlow(
        UiState(
            configured = prefs.hasConfig(),
            baseUrl = prefs.baseUrl,
            token = prefs.token,
            cwd = prefs.cwd,
            autoRead = prefs.autoRead,
            collapsedWorkspaces = prefs.collapsedWorkspaces,
            fontScale = prefs.fontScale,
            fontScaleManual = prefs.fontScaleManual,
            // 未配置（无令牌）时列表保持空：Prefs.baseUrl 的出厂默认 127.0.0.1 不该冒充一个地址。
            hostAddresses = if (prefs.hasConfig()) addHostAddress(prefs.hostAddresses, prefs.baseUrl) else prefs.hostAddresses,
            defaultPort = prefs.defaultPort,
            autoAddress = prefs.autoAddress,
            recentCwds = prefs.recentCwds,
            activeCwd = prefs.activeCwd,
            workspaces = prefs.workspaces.map { normalizeCwd(it) }
                .filterNot { it in prefs.hiddenWorkspaces.map(::normalizeCwd) }
                .map { Workspace(it, workspaceName(it), true) },
            hiddenWorkspaces = prefs.hiddenWorkspaces.map(::normalizeCwd).distinct().sorted(),
            pairingState = if (prefs.deviceToken.isNotBlank()) PairingState.Paired else PairingState.Idle,
            deviceId = prefs.deviceId,
            deviceName = prefs.deviceName,
            pairedAt = prefs.pairedAt,
            appInfo = initialAppInfo(),
            cacheEnabled = prefs.cacheSessions,
            cacheRetentionDays = prefs.cacheRetentionDays,
            readAt = prefs.readAt,
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        // 首次没有服务端 home 时，从缓存的最近路径猜一个，路径 `~` 缩写不用等联网。
        refreshHome()
    }

    /** 本次进程启动时刻：`启动时` 频率据此判定「这次启动后查过没」。 */
    private val launchAtMs = System.currentTimeMillis()

    private var ttsEngine: TtsEngine? = null
    private val tts: TtsEngine
        get() = ttsEngine ?: TtsEngine(getApplication()).also { engine ->
            engine.onError = { msg -> _state.update { it.copy(error = msg) } }
            ttsEngine = engine
        }

    private var api: HubApi? = null
    private var sseJob: Job? = null
    /** 联想请求代次（连打输入框时只应用最后一次的结果）。 */
    private var pathListingSeq = 0
    private var pathListingJob: Job? = null
    private var leaseJob: Job? = null
    /** claim 请求在途时保存的 Job（防连点）；`null` = 当前没有配对请求。 */
    private var pairingJob: Job? = null
    private var sseReady = CompletableDeferred<Unit>()
    /** 消息 key 的唯一来源：SSE 回调在 IO 线程、send() 在主线程，必须原子取号（A2-P0-2）。 */
    private val nextKey = java.util.concurrent.atomic.AtomicLong(1L)
    private var lastSeq = 0L
    private var flushJob: Job? = null
    /** 流式正文草稿：MessageList 里的流式气泡单独订阅，其余 UI 不跟着变。 */
    private val _draft = MutableStateFlow<StreamDraft?>(null)
    val draft: StateFlow<StreamDraft?> = _draft.asStateFlow()
    private var commandsAt = 0L
    /** 上次拉会话列表的时刻（5 s 节流，见 SESSIONS_THROTTLE_MS）。 */
    private var lastSessionsFetchAt = 0L
    /** 输入框草稿（按会话 / 工作区隔离）：内存是权威，落盘 300ms 去抖。 */
    private val _drafts = MutableStateFlow(prefs.drafts)
    val drafts: StateFlow<Map<String, String>> = _drafts.asStateFlow()
    private var draftsSaveJob: Job? = null
    /** 前台标记（见 setAppResumed）：后台收到 settled 不算已读。 */
    private var appResumed: Boolean = true
    /** 全量档（sessionsFull）下最后一次 quiet 轮询的时刻：降到 60 s 一次（R3）。 */
    private var lastQuietFullFetchAt = 0L
    /** 本地会话历史缓存（`filesDir/history-cache`，开关关掉后不再读写）。 */
    private val historyCache by lazy { SessionCache(getApplication()) }
    /**
     * 当前会话已知的服务端原始历史（按时间升序，服务端形状）。
     * 分页合并与写缓存都以它为准；[UiState.messages] 是它（+ 流式新增）展开后的展示行。
     */
    private var sessionRaw = ArrayList<String>()
    /** 更早一页的 key 上界：新一页的 key 落在 `[floor-size, floor)`，已有条目的 key 不变。 */
    private var olderKeyFloor = 0L

    /**
     * 当前生效的 SSE 订阅（每次 [startSse] 重建，[stopSse] 置 null）。
     * 帧时间戳/增量缓冲/正在读的 Call 都归属于它（A2-P0-1：旧连接不能串到新会话）。
     */
    @Volatile
    private var sseSession: SseSession? = null
    /** 已答/已过期的 uiId：同一请求回放重新到达时幂等丢弃（SSE 回调在 IO 线程，需同步）。 */
    private val answeredUi = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    init {
        if (prefs.hasConfig()) connect(silent = true)
    }

    private fun ensureApi(): HubApi {
        val cfg = prefs.config()
        val cur = api
        if (cur != null && cur.cfg == cfg) return cur
        return HubApi(cfg).also { api = it }
    }

    fun connect(silent: Boolean = false) {
        if (!prefs.hasConfig()) {
            _state.update { it.copy(configured = false) }
            return
        }
        _state.update { it.copy(configured = true, checking = true, error = null) }
        // 连上就按保留档位清一次「长期没打开」的本地缓存（开关关掉时什么都不做）
        maybePruneCache()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val a = HubApi(prefs.config()).also { api = it }
                    val health = a.health()
                    val page = a.sessions(limit = SESSIONS_PAGE)
                    ConnectData(
                        sessions = page.items,
                        sessionsTotal = page.total,
                        sessionsTruncated = page.truncated,
                        models = runCatching { a.models() }.getOrDefault(emptyList()),
                        thinking = runCatching { a.thinking(null) }.getOrNull(),
                        serverVersion = health.optString("version").takeIf { it.isNotBlank() },
                    )
                }
            }
            result.onSuccess { data ->
                _state.update {
                    it.copy(
                        checking = false, serverOk = true, sessions = data.sessions,
                        sessionsTotal = data.sessionsTotal,
                        sessionsFull = !data.sessionsTruncated,
                        models = data.models,
                        thinkingLevel = data.thinking?.level ?: it.thinkingLevel,
                        thinkingLevels = data.thinking?.levels ?: it.thinkingLevels,
                        workspaces = mergeWorkspaces(data.sessions, prefs.workspaces),
                        activeCwd = prefs.activeCwd,
                        baseUrl = prefs.baseUrl, token = prefs.token, cwd = prefs.cwd,
                        appInfo = it.appInfo.copy(serverVersion = data.serverVersion),
                    )
                }
                refreshCommands()
                rememberCwds(data.sessions)
                seedReadAtIfEmpty(data.sessions)
            }.onFailure { err ->
                // 设备令牌被吊销 / 密钥失配 / 时钟偏差：401 时给「重新配对」提示（PLAN §6 真机项）
                val authHint = deviceAuthHint(err)
                _state.update {
                    it.copy(
                        checking = false,
                        serverOk = false,
                        error = authHint ?: if (silent) null else (err.message ?: "连接失败"),
                        baseUrl = prefs.baseUrl, token = prefs.token, cwd = prefs.cwd,
                    )
                }
            }
        }
    }

    fun saveConfig(baseUrl: String, token: String, cwd: String) {
        // 端口与地址分开配（用户反馈）：地址里没写端口就套上用「端口」框里那个
        prefs.baseUrl = withDefaultPort(normalizeBaseUrl(baseUrl), prefs.defaultPort)
        prefs.token = token.trim()
        // 默认 cwd：`~` 先在客户端展开，再按「必须是绝对路径」校验（与手输对话框同口径）。
        // 非绝对路径不落盘（保留上一次有效值），免得客户端以为配好了、服务端建会话才报错。
        val resolvedCwd = resolveHomePath(cwd, _state.value.home).trim()
        prefs.cwd = when {
            resolvedCwd.isEmpty() -> ""
            resolvedCwd.startsWith("/") -> normalizeCwd(resolvedCwd)
            else -> prefs.cwd
        }
        // 保存即把该地址收进多地址列表（F1）：下次测速/切换就在这一行里选。
        prefs.hostAddresses = addHostAddress(prefs.hostAddresses, prefs.baseUrl)
        api = null
        _state.update {
            it.copy(
                baseUrl = prefs.baseUrl, token = prefs.token, cwd = prefs.cwd,
                hostAddresses = prefs.hostAddresses,
                showSettings = false, showAbout = false, showTutorial = false,
            )
        }
        connect()
        refreshSessions()
        probeAllAddresses()
    }

    /* ---------------------------- 多地址（F1） ---------------------------- */

    /**
     * 「添加地址」：normalize 后入列表并落盘，但**不**切换生效地址。
     * 生效地址只在 [selectHostAddress] / [probeAllAddresses] 判定后才动。
     */
    fun addHostAddressEntry(raw: String) {
        val list = addHostAddress(prefs.hostAddresses, withDefaultPort(raw, prefs.defaultPort))
        if (list == prefs.hostAddresses) return
        prefs.hostAddresses = list
        _state.update { it.copy(hostAddresses = list) }
    }

    /**
     * 手动选用地址（点列表行）：立即写 `prefs.baseUrl` 并重建 api（同地址不重连）；
     * `baseUrl` 仍是「当前生效地址」的唯一真源（PLAN F1）。
     */
    fun selectHostAddress(raw: String) {
        val url = normalizeBaseUrl(raw)
        if (url.isBlank()) return
        val list = addHostAddress(prefs.hostAddresses, url)
        val changed = normalizeBaseUrl(prefs.baseUrl) != url
        prefs.hostAddresses = list
        if (changed) prefs.baseUrl = url
        _state.update { it.copy(baseUrl = url, hostAddresses = list) }
        if (changed) {
            api = null
            connect(silent = true)
            // 切链路后旧 SSE 死在新地址上（典型：校园网 ↔ Tailscale 自动选路）：
            // 给当前会话按 since=lastSeq 重新订阅，不丢已经收到的行，也不要求用户重开会话。
            _state.value.currentId?.let { startSse(it) }
        }
    }

    /**
     * 就地改一条地址（手滑写错 IP 的常见场景）：原地替换，生效地址跟着改并重连；
     * 改成一个已在表里的地址就等价于合并（不留重复行）。
     */
    fun updateHostAddress(oldRaw: String, newRaw: String) {
        val old = normalizeBaseUrl(oldRaw)
        val new = normalizeBaseUrl(newRaw)
        if (new.isBlank() || old == new) return
        val wasActive = normalizeBaseUrl(prefs.baseUrl) == old
        // 先摘掉旧条目再加新条目：addHostAddress 负责去重与保序
        val list = addHostAddress(prefs.hostAddresses.filterNot { normalizeBaseUrl(it) == old }, new)
        if (list.isEmpty()) return
        prefs.hostAddresses = list
        if (wasActive) prefs.baseUrl = new
        _state.update {
            it.copy(
                hostAddresses = list,
                baseUrl = if (wasActive) new else it.baseUrl,
                addressProbes = it.addressProbes.filterNot { p -> normalizeBaseUrl(p.url) == old },
            )
        }
        if (wasActive) {
            api = null
            connect(silent = true)
            _state.value.currentId?.let { startSse(it) }
        }
    }

    /**
     * 「端口」输入框（用户反馈：端口要能像 IP 一样单独配）。
     * 只改**用着默认端口的那些地址**（含没写端口的 http 地址）；其它端口与 https（443）一律不动，
     * 免得把 Funnel/反代的 `https://host` 改成 `https://host:6768` 直接打不开。
     */
    fun setDefaultPort(raw: String) {
        val port = normalizePort(raw) ?: return
        val oldPort = prefs.defaultPort
        if (port == oldPort) {
            prefs.defaultPort = port
            _state.update { it.copy(defaultPort = port) }
            return
        }
        val list = prefs.hostAddresses.map { addr ->
            when {
                portOf(addr) == oldPort -> withPort(addr, port)
                portOf(addr) == null && !addr.startsWith("https://", ignoreCase = true) -> withPort(addr, port)
                else -> addr
            }
        }.distinct()
        val oldBase = normalizeBaseUrl(prefs.baseUrl)
        val newBase = when {
            portOf(oldBase) == oldPort -> withPort(oldBase, port)
            portOf(oldBase) == null && !oldBase.startsWith("https://", ignoreCase = true) -> withPort(oldBase, port)
            else -> oldBase
        }
        prefs.defaultPort = port
        prefs.hostAddresses = list
        val changed = newBase != oldBase
        if (changed) prefs.baseUrl = newBase
        _state.update {
            it.copy(
                defaultPort = port,
                hostAddresses = list,
                baseUrl = if (changed) newBase else it.baseUrl,
                addressProbes = emptyList(),
            )
        }
        if (changed) {
            api = null
            connect(silent = true)
            _state.value.currentId?.let { startSse(it) }
        }
    }

    /** 删除一个地址（只剩一个时 UI 也禁用删除）；删的是生效地址就切到表里下一个。 */
    fun removeHostAddress(raw: String) {
        val url = normalizeBaseUrl(raw)
        val list = prefs.hostAddresses.map { normalizeBaseUrl(it) }
            .filter { it.isNotBlank() && it != url }
        if (list.isEmpty()) return
        prefs.hostAddresses = list
        _state.update {
            it.copy(
                hostAddresses = list,
                addressProbes = it.addressProbes.filterNot { p -> normalizeBaseUrl(p.url) == url },
            )
        }
        if (normalizeBaseUrl(prefs.baseUrl) == url) selectHostAddress(list.first())
    }

    /** 「自动选最快」开关（F1）：只落盘，下一次测速才影响选路。 */
    fun setAutoAddress(enabled: Boolean) {
        prefs.autoAddress = enabled
        _state.update { it.copy(autoAddress = enabled) }
    }

    /**
     * 全部测速（F1）：并发 `GET /v1/health` → 写延迟徽标 → 按 [pickAddress] 决定是否切生效地址。
     * 触发点：设置页可见 / 点「全部测速」/ [saveConfig] / 回前台（见 AppRoot 的 lifecycle 观察）。
     */
    fun probeAllAddresses() {
        if (_state.value.probingAddresses) return
        val urls = _state.value.hostAddresses
            .ifEmpty { listOf(normalizeBaseUrl(prefs.baseUrl)) }
            .filter { it.isNotBlank() }
        if (urls.isEmpty()) return
        _state.update { it.copy(probingAddresses = true) }
        viewModelScope.launch {
            val probes = runCatching { probeAddresses(urls, prefs.config().token) }
                .getOrDefault(emptyList())
            _state.update { it.copy(probingAddresses = false, addressProbes = probes) }
            if (probes.isEmpty()) return@launch
            val picked = pickAddress(probes, prefs.baseUrl, prefs.autoAddress)
            if (normalizeBaseUrl(picked) != normalizeBaseUrl(prefs.baseUrl)) selectHostAddress(picked)
        }
    }

    /**
     * 「从服务器获取可用地址」（onboarding-r13）：拉 `/v1/reach`，用服务端实测的候选做建议。
     *
     * 为什么不让用户自己 `hostname -I`：新手最容易在这一步填错（docker0 地址、热点网段、多网卡）。
     * 只在**已连通**时才有意义（/v1/reach 需要令牌），旧服务端是 404 → 明确提示。
     */
    fun loadReachSuggestions() {
        if (_state.value.reachLoading) return
        if (!prefs.hasConfig()) {
            _state.update { it.copy(reachSuggestions = null, reachError = "未配置服务器地址或令牌") }
            return
        }
        _state.update { it.copy(reachLoading = true, reachError = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { ensureApi().reach() } }
            result.onSuccess { info ->
                val fresh = suggestReachAddresses(prefs.hostAddresses, info.candidates)
                _state.update {
                    it.copy(reachLoading = false, reachSuggestions = fresh, reachError = null, reachNextStep = info.nextStep)
                }
            }.onFailure { err ->
                val msg = if (err is HubHttpException && err.code == 404) {
                    "服务端不支持（需要 pi-hub ≥ 0.10.0，升级后重启 hub）"
                } else {
                    err.message ?: "获取失败"
                }
                _state.update { it.copy(reachLoading = false, reachSuggestions = null, reachError = msg, reachNextStep = null) }
            }
        }
    }

    /** 采纳一条建议：加进地址表并重新测速（不自动切换，切不切由 [probeAllAddresses] 的选路决定）。 */
    fun adoptReachSuggestion(raw: String) {
        addHostAddressEntry(raw)
        _state.update { st -> st.copy(reachSuggestions = st.reachSuggestions?.filterNot { it.url == normalizeBaseUrl(raw) }) }
        probeAllAddresses()
    }

    fun dismissReachSuggestions() {
        _state.update { it.copy(reachSuggestions = null, reachError = null, reachNextStep = null) }
    }

    /* ------------------------------ 设备配对 ------------------------------ */

    /**
     * 用电脑上显示的 6 位码配对（PLAN auth-simple §1.5）：本机生成 32 B 长期令牌 →
     * `POST /v1/pair/claim` → 令牌进 [SecretStore] → `Paired`。全程只有一次请求，没有轮询。
     */
    fun claimPairing(baseUrl: String, code: String) {
        if (pairingJob?.isActive == true) return
        val digits = code.filter { it.isDigit() }.take(6)
        if (digits.length != 6) {
            _state.update { it.copy(pairingState = PairingState.Error("配对码是 6 位数字，看电脑上显示的那一组")) }
            return
        }
        val url = withDefaultPort(normalizeBaseUrl(baseUrl), prefs.defaultPort)
        if (url.isBlank()) {
            _state.update { it.copy(pairingState = PairingState.Error("先填服务器地址")) }
            return
        }
        // 地址先落盘：配好之后立刻就能连（不必再回设置页点一次「保存」）。
        prefs.baseUrl = url
        // 配对用的地址也收进多地址表（F1）：配对完成后设置页列表里就有它。
        prefs.hostAddresses = addHostAddress(prefs.hostAddresses, url)
        _state.update {
            it.copy(
                pairingState = PairingState.Pairing,
                baseUrl = prefs.baseUrl,
                hostAddresses = prefs.hostAddresses,
                // 上一次「保存并连接」留下的红字先擦掉：否则它会与配对卡片的失败文案同时出现
                error = null,
            )
        }
        pairingJob = viewModelScope.launch {
            try {
                val token = newDeviceToken()
                val claim = withContext(Dispatchers.IO) {
                    HubApi(prefs.config()).claimPair(
                        code = digits,
                        name = prefs.deviceName,
                        platform = "android ${android.os.Build.VERSION.RELEASE}",
                        token = token,
                    )
                }
                completePairing(claim.deviceId, token, claim.deviceName ?: prefs.deviceName)
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                // 失败信息只进配对状态（卡片里渲染一处）；不写 st.error，避免同一条红字出现两遍
                _state.update { it.copy(pairingState = PairingState.Error(pairingErrorMessage(err)), error = null) }
            }
        }
    }

    private suspend fun completePairing(deviceId: String, deviceToken: String, deviceName: String) {
        prefs.deviceId = deviceId
        prefs.deviceToken = deviceToken
        prefs.deviceName = deviceName
        prefs.pairedAt = System.currentTimeMillis()
        api = null
        _state.update {
            it.copy(
                pairingState = PairingState.Paired,
                deviceId = deviceId,
                deviceName = deviceName,
                pairedAt = prefs.pairedAt,
                configured = prefs.hasConfig(),
                token = prefs.token,
            )
        }
        connect(silent = true)
    }

    fun unpairLocal() {
        pairingJob?.cancel()
        pairingJob = null
        prefs.deviceId = ""
        prefs.deviceToken = ""
        prefs.pairedAt = 0L
        api = null
        _state.update {
            it.copy(
                pairingState = PairingState.Idle,
                deviceId = "",
                pairedAt = 0L,
                configured = prefs.hasConfig(),
                serverOk = false,
                error = null,
            )
        }
        if (prefs.hasConfig()) connect(silent = true)
    }

    /** 服务端错误码 → 中文人话（PLAN auth-simple §1.2 的 claim 错误码）。 */
    private fun pairingErrorMessage(err: Throwable): String = when (err) {
        is HubHttpException -> when (err.errorCode) {
            "invalid_code" -> "配对码不对（6 位数字，看电脑上显示的那一组）"
            "code_used" -> "这个码已经用过了，在电脑上重新生成一个"
            "code_expired" -> "配对码过期了（5 分钟有效），在电脑上重新生成一个"
            "code_locked" -> "这个码输错太多次，在电脑上重新生成一个"
            "rate_limited" -> "请求太频繁（每分钟 10 次），过一会儿再试"
            "invalid_name", "invalid_platform" -> "设备名/平台被服务端拒绝，重试一次"
            else -> err.message ?: "配对失败"
        }
        is java.net.UnknownHostException -> "找不到这台电脑：检查地址和网络（同一 Wi-Fi / Tailscale）"
        is java.net.ConnectException -> "连不上 pi-hub：确认电脑上 `pi-hub serve` 在跑、地址端口对"
        // 超时/链路中断：OkHttp 的原文（`failed to connect to /1.2.3.4 (port …) from … after 12000ms`）
        // 在手机上要占两行，也不告诉人下一步做什么——换成中文短句 + 当前地址。
        is java.net.SocketTimeoutException, is java.io.InterruptedIOException ->
            "连不上 ${normalizeBaseUrl(prefs.baseUrl)}：请求超时（确认电脑上 `pi-hub serve` 在跑、地址端口对）"
        is java.io.IOException ->
            "连不上 ${normalizeBaseUrl(prefs.baseUrl)}：${err.message?.take(60) ?: "网络错误"}"
        else -> err.message ?: "配对失败"
    }

    /**
     * 401 设备鉴权错误的可操作提示（旧签名设备被吊销时仍会遇到）。
     * 其余错误返回 null，由调用方用原消息。
     */
    private fun deviceAuthHint(err: Throwable): String? {
        val http = err as? HubHttpException ?: return null
        if (http.code != 401) return null
        return when (http.errorCode) {
            "device_revoked" -> "设备已被吊销：在设置里「解除本机配对」后重新配对"
            "bad_signature" -> "电脑端开了 PI_HUB_REQUIRE_SIGNATURE=1，本机只带令牌：关掉该开关或换用主令牌"
            else -> null
        }
    }

    fun openSettings() {
        _state.update { it.copy(showSettings = true, showAbout = false, showTutorial = false, error = null) }
        // 打开设置页顺带按 isUpdateDue 做一次**静默**检查：失败只写进「关于」的结果行。
        maybeAutoCheckUpdate()
        // 缓存用量随设置页打开刷新（别让「已缓存 N 个会话」停在旧数字）
        refreshCacheStats()
    }

    /* ------------------------ 关于 / 更新检查（C6） ------------------------ */

    /** 已安装包的 versionName / versionCode（PackageManager 是运行时真值，Gradle 改了就来）。 */
    @Suppress("DEPRECATION") // getPackageInfo(String, Int) 在 33 上被弃用，但 PackageInfoCompat 还吃这个重载
    private fun initialAppInfo(): AppInfo {
        val app = getApplication<Application>()
        val pkg = runCatching { app.packageManager.getPackageInfo(app.packageName, 0) }.getOrNull()
        return AppInfo(
            versionName = pkg?.versionName ?: BuildConfig.VERSION_NAME,
            versionCode = pkg?.let { PackageInfoCompat.getLongVersionCode(it) } ?: BuildConfig.VERSION_CODE.toLong(),
            lastCheckMs = prefs.lastUpdateCheck,
            autoCheck = prefs.autoUpdate,
            interval = UpdateInterval.fromId(prefs.updateInterval),
        )
    }

    fun setAutoUpdate(enabled: Boolean) {
        prefs.autoUpdate = enabled
        _state.update { it.copy(appInfo = it.appInfo.copy(autoCheck = enabled)) }
    }

    fun setUpdateInterval(interval: UpdateInterval) {
        prefs.updateInterval = interval.id
        _state.update { it.copy(appInfo = it.appInfo.copy(interval = interval)) }
    }

    /** 「立即检查」：结果/失败原因都落到「关于」的结果行，不弹横幅。 */
    fun checkUpdate() = runUpdateCheck()

    private fun maybeAutoCheckUpdate() {
        val info = _state.value.appInfo
        if (!info.autoCheck || info.checking) return
        if (!isUpdateDue(info.lastCheckMs, info.interval, System.currentTimeMillis(), launchAtMs)) return
        runUpdateCheck()
    }

    private fun runUpdateCheck() {
        if (_state.value.appInfo.checking) return
        if (!prefs.hasConfig()) {
            _state.update { it.copy(appInfo = it.appInfo.copy(error = "未配置服务器地址或令牌")) }
            return
        }
        _state.update { it.copy(appInfo = it.appInfo.copy(checking = true, error = null)) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().update(_state.value.appInfo.versionName.ifBlank { null }) }
            }
            result.onSuccess { upd ->
                val now = System.currentTimeMillis()
                prefs.lastUpdateCheck = now
                _state.update {
                    it.copy(appInfo = it.appInfo.copy(checking = false, result = upd, error = null, lastCheckMs = now))
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(appInfo = it.appInfo.copy(checking = false, error = err.message ?: "检查失败"))
                }
            }
        }
    }

    fun closeSettings() {
        _state.update { it.copy(showSettings = false, showAbout = false, showTutorial = false) }
    }

    /** 进「关于」二级页（独立屏，不带 FLAG_SECURE，可真机截图）。 */
    fun openAbout() {
        _state.update { it.copy(showAbout = true) }
    }

    /** 关「关于」：回到设置页，不直接回聊天页。 */
    fun closeAbout() {
        _state.update { it.copy(showAbout = false) }
    }

    /** 进「使用教程」二级页（与「关于」同级，退出回设置页）。 */
    fun openTutorial() {
        _state.update { it.copy(showTutorial = true) }
    }

    fun closeTutorial() {
        _state.update { it.copy(showTutorial = false) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun refreshSessions(force: Boolean = false, quiet: Boolean = false) {
        if (!prefs.hasConfig()) return
        // 多个触发点（prompt / settled / 打开会话 / 建工作区…）会短时间连着来；
        // 5 s 内只拉一次，避免一轮对话中被反复全量列会话。
        val now = System.currentTimeMillis()
        if (!force && now - lastSessionsFetchAt < SESSIONS_THROTTLE_MS) return
        val full = _state.value.sessionsFull
        // quiet = 前台 20 s 轮询。全量档（用户按过「查看全部」）时：每轮只拉最新 50 行
        // （新鲜度 ≤20s），每 60s 才补一次 1000 行全量（保深度）。旧实现整轮降到 60s，
        // 真机实测出现 28–36s 才看到主机侧新会话（F3 边界不稳），所以改成「页刷新 + 定期全量 + 合并」。
        val wantFull = full && (!quiet || now - lastQuietFullFetchAt >= QUIET_FULL_MIN_MS)
        if (wantFull) lastQuietFullFetchAt = now
        lastSessionsFetchAt = now
        if (!quiet) _state.update { it.copy(sessionsLoading = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().sessions(limit = if (wantFull) FULL_SESSIONS_LIMIT else SESSIONS_PAGE) }
            }
            result.onSuccess { page ->
                val fresh = page.items
                // 全量档下只拉到首页（50 行）⇒ 把老行按 id 拼回去并按 updatedAt 重排，
                // 不能因为一次轻量刷新就把「查看全部」里的老会话丢掉。
                // wantFull 拉的是 1000 行上限，服务端 total 可能更大（truncated=true）：
                // 也走合并，避免用 1000 行覆盖掉之前翻页拿到的老会话。
                val list = if (full && (!wantFull || page.truncated)) mergeSessionPage(fresh, _state.value.sessions) else fresh
                rememberCwds(list)
                seedReadAtIfEmpty(list)
                _state.update {
                    it.copy(
                        sessions = list, sessionsLoading = false, serverOk = true,
                        sessionsTotal = page.total,
                        // 「全量」现在看服务端 truncated，而不是靠「本页 < pageSize」猜：
                        // total 恰好等于页大小时旧猜法会把还有更多的列表误判成已齐。
                        sessionsFull = full || !page.truncated,
                        workspaces = mergeWorkspaces(list, prefs.workspaces),
                    )
                }
                refreshHome()
            }.onFailure { err ->
                _state.update {
                    // 轮询（quiet）失败只降 serverOk，不把网络抖动写成会话页错误横幅。
                    it.copy(sessionsLoading = false, serverOk = false, error = if (quiet) it.error else err.message)
                }
            }
        }
    }

    /** 会话侧窗底部「全量」：进入二级页 / 长按多选 / 导出工作区前调一次（拉 1000 条上限）。 */
    fun loadAllSessions() {
        if (!prefs.hasConfig()) return
        if (_state.value.sessionsFull) return
        viewModelScope.launch { fetchAllSessions() }
    }

    private suspend fun fetchAllSessions() {
        // 服务端单页硬顶 1000：total 超过 1000 时靠 `before` 游标继续翻（最多 20 页 = 2 万条），
        // 直到 truncated=false / 空页 / 游标不前进。这样「全量档」才是真的全量。
        val merged = LinkedHashMap<String, SessionItem>()
        var before: String? = null
        var total = 0
        var pages = 0
        while (pages++ < 20) {
            val res = withContext(Dispatchers.IO) {
                runCatching { ensureApi().sessions(limit = FULL_SESSIONS_LIMIT, before = before) }
            }
            val page = res.getOrElse { err ->
                _state.update { it.copy(error = err.message ?: "会话列表加载失败") }
                return
            }
            page.items.forEach { merged[it.id] = it }
            total = page.total
            val next = page.items.lastOrNull()?.updatedAt
            if (!page.truncated || page.items.isEmpty() || next.isNullOrBlank() || next == before) break
            before = next
        }
        val list = merged.values.sortedWith(
            compareByDescending<SessionItem> { it.updatedMs }.thenBy { it.id },
        )
        lastSessionsFetchAt = System.currentTimeMillis()
        rememberCwds(list)
        _state.update {
            it.copy(
                sessions = list,
                sessionsTotal = if (total > 0) total else list.size,
                sessionsFull = list.size >= total || total == 0,
                sessionsLoading = false,
                workspaces = mergeWorkspaces(list, prefs.workspaces),
            )
        }
    }

    /** 把这次拿到的 cwd 记到 prefs（分页后首页只有 50 条，靠它保住老工作区不消失）。 */
    private fun rememberCwds(list: List<SessionItem>) {
        val seen = list.sortedByDescending { it.updatedMs }
            .mapNotNull { it.cwd?.takeIf { c -> c.isNotBlank() } }
        if (seen.isEmpty()) return
        prefs.knownCwds = (seen + prefs.knownCwds).distinct()
    }

    /** 记一次「最近使用的工作目录」（主界面工作目录下拉）。 */
    private fun rememberRecentCwd(path: String) {
        val p = path.trim()
        if (p.isEmpty()) return
        val next = (listOf(p) + prefs.recentCwds).distinct()
        prefs.recentCwds = next
        _state.update { it.copy(recentCwds = prefs.recentCwds) }
    }

    /** 打开一个历史会话：先拉历史，再订阅 live 流（回放段忽略）。 */
    fun openSession(session: SessionItem) {
        stopSpeaking()
        val cwd = session.cwd?.takeIf { it.isNotBlank() }
        if (cwd != null) {
            prefs.activeCwd = cwd
            rememberRecentCwd(cwd)
        }
        stopSse()
        stopLeaseLoop()
        clearUiRequests()
        resetPendingDeltas()
        lastSeq = 0L
        sseReady = CompletableDeferred()
        _state.update {
            it.copy(
                currentId = session.id,
                currentTitle = session.title,
                currentModel = session.model,
                messages = emptyList(),
                streaming = session.status == "running" || session.status == "thinking",
                statusText = null,
                loadingHistory = true,
                historyTruncated = false,
                loadingMoreHistory = false,
                historyFromCache = false,
                error = null,
                showSettings = false,
                activeCwd = cwd ?: it.activeCwd,
                serverStats = null,
                contextUsage = null,
                warnBanner = null,
                statusOverrides = emptyMap(),
                turnSelection = false,
                selectedTurnKeys = emptySet(),
                collapsedUserKeys = emptySet(),
                expandedWorkspace = null,
                editingMessageKey = null,
            )
        }
        markSessionRead(session.id)
        refreshSessions()
        refreshThinking(session.id)
        refreshStats(session.id)
        refreshCommands()
        maybePruneCache()
        sessionRaw = ArrayList()
        olderKeyFloor = 0L
        viewModelScope.launch {
            // ① 本地缓存先上屏：打开用过的会话不再先等一轮网络（用户在设置里关掉缓存就走老路径）
            if (_state.value.cacheEnabled) {
                val cached = withContext(Dispatchers.IO) {
                    runCatching { historyCache.load(session.id) }.getOrNull()
                }
                if (_state.value.currentId != session.id) return@launch
                if (cached != null && cached.raw.isNotEmpty()) {
                    applyHistory(cached.raw, hasMore = cached.hasMore, fromCache = true)
                    refreshCacheStats()
                }
            }
            // ② 再拉最新一页：与缓存的重叠段对齐后合并，缓存里更早的部分保留
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().historyPage(session.id, limit = HISTORY_PAGE) }
            }
            if (_state.value.currentId != session.id) return@launch
            result.onSuccess { page ->
                val merged = if (sessionRaw.isEmpty()) page.raw else mergeNewestPage(sessionRaw, page.raw)
                // 合并后比最新一页更长 ⇒ 本地还握着更早的消息，可以继续往上翻
                val hasMore = page.hasMore || merged.size > page.raw.size
                applyHistory(merged, hasMore = hasMore, fromCache = false)
                saveCache(session.id, merged, hasMore, page.total)
                _state.update { it.copy(serverOk = true) }
            }.onFailure { err ->
                // 有缓存就继续用缓存（只提示一行），没缓存才是真空白 + 报错
                if (sessionRaw.isEmpty()) {
                    _state.update { it.copy(loadingHistory = false, historyTruncated = false, error = err.message) }
                } else {
                    warn("拉取最新内容失败，先显示本地缓存：${err.message ?: "未知错误"}")
                }
            }
            startSse(session.id)
        }
    }

    /**
     * 用一份原始历史整体重排消息列表（key 从 1 开始）。
     * 只用于「整份替换」（打开会话 / 全量重拉）；「更早一页」走 [loadEarlier]（只插前面，已有 key 不动）。
     */
    private fun applyHistory(raw: List<String>, hasMore: Boolean, fromCache: Boolean) {
        sessionRaw = ArrayList(raw)
        olderKeyFloor = 0L
        val parsed = parseHistoryMessages(sessionRaw, 1L)
        nextKey.set((parsed.maxOfOrNull { it.key } ?: 0L) + 1)
        _state.update {
            it.copy(
                messages = parsed,
                loadingHistory = false,
                historyTruncated = hasMore,
                loadingMoreHistory = false,
                historyFromCache = fromCache,
            )
        }
    }

    /**
     * 往上翻阅时加载「更早一页」（`/history?limit=N&before=<本页最旧 entryId>`）。
     * 页边界由服务端对齐到 user 消息，所以不会把一轮的工具输入/输出拆到两页。
     * 更早的消息只插到列表**前面**且带更小的 key：[UiState.messages] 里已有条目的 key 一个不变，
     * LazyColumn 不重建它们（展开状态、滚动位置都不跳）。
     *
     * 兜底：老服务端（没有 `hasMore`）或游标失效（会话被压缩/分叉）⇒ [reloadAllHistory] 全量重拉。
     */
    fun loadEarlier() {
        val id = _state.value.currentId ?: return
        val st = _state.value
        if (st.loadingMoreHistory || !st.historyTruncated) return
        val cursor = sessionRaw.firstOrNull()?.let { rawEntryId(it) }
        _state.update { it.copy(loadingMoreHistory = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (cursor == null) null else ensureApi().historyPage(id, limit = HISTORY_PAGE, before = cursor)
                }
            }
            if (_state.value.currentId != id) return@launch
            val page = result.getOrNull()
            val stale = (result.exceptionOrNull() as? HubHttpException)?.errorCode == "stale_history_cursor"
            when {
                page == null || stale || !page.pagedSupported -> {
                    // 游标不可用/老服务端：只能全量重拉（一条都不丢，只是慢一次）
                    reloadAllHistory(id)
                }
                page.raw.isEmpty() -> {
                    _state.update { it.copy(loadingMoreHistory = false, historyTruncated = false) }
                }
                else -> applyOlderPage(id, page)
            }
        }
    }

    /** 把一页更早的历史插到列表前面（key 落在已有 key 之下，见 [planOlderKeys]）。 */
    private fun applyOlderPage(id: String, page: HubApi.HistoryPage) {
        val parsed = parseHistoryMessages(page.raw, 1L)
        val plan = planOlderKeys(parsed.size, olderKeyFloor)
        val older = parsed.mapIndexed { i, m -> m.copy(key = plan.keys[i]) }
        olderKeyFloor = plan.floor
        val nextCursor = page.nextBefore ?: page.raw.firstOrNull()?.let { rawEntryId(it) }
        sessionRaw = ArrayList(page.raw + sessionRaw)
        // 没有下页游标就没法继续翻（老会话缺 entryId）：别把「加载更早」按钮永远挂在那里
        val hasMore = page.hasMore && nextCursor != null
        _state.update {
            it.copy(
                messages = older + it.messages,
                loadingMoreHistory = false,
                historyTruncated = hasMore,
                historyFromCache = false,
                // 只增不减：MessageList 据此在「更早一页」落地后按 key 回到原来的可见偏移
                olderPagesLoaded = it.olderPagesLoaded + 1,
            )
        }
        saveCache(id, sessionRaw, hasMore, sessionRaw.size)
    }

    /** 全量重拉（老服务端 / 游标失效）：整体替换，`hasMore` 归零。 */
    private suspend fun reloadAllHistory(id: String) {
        val result = withContext(Dispatchers.IO) {
            runCatching { ensureApi().historyPage(id, limit = 0) }
        }
        if (_state.value.currentId != id) return
        result.onSuccess { page ->
            applyHistory(page.raw, hasMore = page.hasMore, fromCache = false)
            saveCache(id, page.raw, page.hasMore, page.total)
        }.onFailure { err ->
            _state.update { it.copy(loadingMoreHistory = false) }
            warn("加载更早的消息失败：${err.message ?: "未知错误"}")
        }
    }

    /** 兼容旧入口名（历史按钮曾经直呼全量重拉）。 */
    fun loadFullHistory() = loadEarlier()

    /* --------------------------- 会话本地缓存 --------------------------- */

    /** 写缓存（开关关掉就什么都不做）；IO 上写，写完刷新用量。 */
    private fun saveCache(id: String, raw: List<String>, hasMore: Boolean, total: Int) {
        if (!_state.value.cacheEnabled || raw.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { historyCache.save(id, raw, hasMore, total) } }
            refreshCacheStats()
        }
    }

    /** 刷新缓存用量（设置页）。 */
    fun refreshCacheStats() {
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) { runCatching { historyCache.stats() }.getOrDefault(CacheStats()) }
            _state.update { it.copy(cacheStats = stats) }
        }
    }

    /** 缓存开关：关掉时立刻清空已缓存内容（正文属于隐私面，不能留一半）。 */
    fun setCacheEnabled(enabled: Boolean) {
        prefs.cacheSessions = enabled
        _state.update { it.copy(cacheEnabled = enabled) }
        viewModelScope.launch {
            if (!enabled) {
                val n = withContext(Dispatchers.IO) { runCatching { historyCache.clear(0) }.getOrDefault(0) }
                _state.update { it.copy(uiNotice = if (n > 0) "已关闭本地缓存并清空 $n 个会话" else "已关闭本地缓存") }
            }
            refreshCacheStats()
        }
    }

    /** 自动清理的保留天数（0 = 不自动清理）；改小后立即按新档位清一次。 */
    fun setCacheRetentionDays(days: Int) {
        prefs.cacheRetentionDays = days
        _state.update { it.copy(cacheRetentionDays = days) }
        maybePruneCache()
    }

    /** 「立即清理」：清掉全部本地会话缓存（缓存是索引，可随时重建）。 */
    fun clearCacheNow() {
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { runCatching { historyCache.clear(0) }.getOrDefault(0) }
            _state.update { it.copy(uiNotice = if (n > 0) "已清理 $n 个会话的本地缓存" else "本地缓存已经是空的") }
            refreshCacheStats()
        }
    }

    /** 按保留档位清一次「长期没打开」的缓存（开关/档位生效时才跑）。 */
    private fun maybePruneCache() {
        val st = _state.value
        if (!st.cacheEnabled) return
        val days = st.cacheRetentionDays
        if (days <= 0) return
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { runCatching { historyCache.clear(days) }.getOrDefault(0) }
            if (n > 0) refreshCacheStats()
        }
    }

    fun newChat(workspace: String? = null) {
        stopSpeaking()
        val cwd = (workspace ?: _state.value.activeCwd).ifBlank { prefs.cwd }
        prefs.activeCwd = cwd
        stopSse()
        stopLeaseLoop()
        clearUiRequests()
        resetPendingDeltas()
        lastSeq = 0L
        nextKey.set(1L)
        sessionRaw = ArrayList()
        olderKeyFloor = 0L
        _state.update {
            it.copy(
                currentId = null, currentTitle = "", messages = emptyList(),
                streaming = false, statusText = null, error = null, loadingHistory = false,
                historyFromCache = false, historyTruncated = false, loadingMoreHistory = false,
                showSettings = false, activeCwd = cwd,
                contextUsage = null, serverStats = null, draftRestore = null,
                statusOverrides = emptyMap(),
                sessionSelection = false, selectedSessionIds = emptySet(),
                turnSelection = false, selectedTurnKeys = emptySet(),
                collapsedUserKeys = emptySet(),
                expandedWorkspace = null,
            )
        }
    }

    /**
     * 显式关闭 SSE 订阅（A2-P0-1）。events() 的读循环是阻塞 read，只 cancel 协程不会中断它，
     * 必须同时 cancel okhttp Call，否则连接与 IO 线程会一直留在后台。
     */
    private fun stopSse() {
        val session = sseSession
        sseSession = null
        session?.call?.cancel()
        session?.call = null
        sseJob?.cancel()
        sseJob = null
    }

    private fun startSse(id: String) {
        stopSse()
        val session = SseSession(id)
        sseSession = session
        sseReady = CompletableDeferred()
        var since = lastSeq
        var first = true
        sseJob = viewModelScope.launch {
            // 心跳判死：服务端每 15 s 发一帧（`: ping` + 无 id 行的 heartbeat data），
            // 75 s 没收到任何帧就是链路半开（Wi-Fi 掉/运营商 NAT 超时）——
            // 主动 cancel 本次连接，让下面按 since=lastSeq 重连。
            launch {
                while (isActive) {
                    delay(FRAME_CHECK_MS)
                    val seen = session.lastFrameAt
                    if (seen > 0 && System.currentTimeMillis() - seen > FRAME_SILENCE_MS) {
                        session.call?.cancel()
                    }
                }
            }
            while (isActive && _state.value.currentId == id) {
                val apiNow = ensureApi()
                session.lastFrameAt = System.currentTimeMillis()
                try {
                    apiNow.events(
                        id = id,
                        since = since,
                        firstConnect = first,
                        onLive = {
                            sseReady.complete(Unit)
                            first = false
                            stopLeaseLoop()
                        },
                        onEvent = { seq, obj ->
                            if (seq > lastSeq) lastSeq = seq
                            applyEvent(session, obj)
                        },
                        onFrame = { session.lastFrameAt = System.currentTimeMillis() },
                        onCallStarted = { call -> session.call = call },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 4xx（401/404/409 锁冲突）重试无意义，直接报给用户
                    if (e is HubHttpException && e.code in 400..499) {
                        _state.update {
                            it.copy(error = e.message, streaming = false, statusText = null)
                        }
                        break
                    }
                }
                session.call = null
                if (lastSeq > 0) since = lastSeq
                if (!isActive || _state.value.currentId != id) break
                // 断线：未答的扩展对话框一律作废（卡片不清会一直盖着已不存在的请求）
                clearUiRequests()
                // 断开期间续租约，别让服务端 10 min 空闲回收把长任务杀掉
                startLeaseLoop(id)
                delay(800)
            }
        }
    }

    /** SSE 断开期间每 30 s 打一次 `/lease`；回 `live:false` 说明会话已被服务端回收，停止打点。 */
    private fun startLeaseLoop(id: String) {
        if (leaseJob?.isActive == true) return
        leaseJob = viewModelScope.launch {
            while (isActive && _state.value.currentId == id) {
                val res = withContext(Dispatchers.IO) {
                    runCatching { ensureApi().lease(id) }.getOrNull()
                }
                if (res != null && !res.live) break
                delay(LEASE_INTERVAL_MS)
            }
        }
    }

    private fun stopLeaseLoop() {
        leaseJob?.cancel()
        leaseJob = null
    }

    fun addAttachment(uri: Uri, isImage: Boolean) {
        viewModelScope.launch {
            val (name, size) = withContext(Dispatchers.IO) { queryFileMeta(getApplication(), uri) }
            val st = _state.value
            val imageCount = st.attachments.count { it.isImage }
            if (isImage && imageCount >= 4) {
                _state.update { it.copy(error = "最多一次发送 4 张图片") }
                return@launch
            }
            if (!isImage && size > 32L * 1024 * 1024) {
                _state.update { it.copy(error = "文件超过 32 MB：$name") }
                return@launch
            }
            if (st.attachments.size >= 5) {
                _state.update { it.copy(error = "一次最多 5 个附件") }
                return@launch
            }
            _state.update {
                it.copy(
                    attachments = it.attachments + PendingAttachment(
                        id = it.attachments.size.toLong() + System.currentTimeMillis() % 100000,
                        uri = uri, name = name, isImage = isImage, size = size,
                    ),
                    error = null,
                )
            }
        }
    }

    fun removeAttachment(id: Long) {
        _state.update { s -> s.copy(attachments = s.attachments.filterNot { it.id == id }) }
    }

    fun speakMessage(msg: ChatMessage) {
        if (msg.text.isBlank()) return
        if (_state.value.speakingKey == msg.key) {
            stopSpeaking()
            return
        }
        startSpeaking(msg)
    }

    private fun startSpeaking(msg: ChatMessage) {
        _state.update { it.copy(speakingKey = msg.key) }
        viewModelScope.launch(Dispatchers.Main) {
            tts.speak(ttsPlainText(msg.text)) {
                _state.update { it.copy(speakingKey = null) }
            }
        }
    }

    fun stopSpeaking() {
        _state.update { it.copy(speakingKey = null) }
        ttsEngine?.stop()
    }

    fun toggleAutoRead() {
        val value = !_state.value.autoRead
        prefs.autoRead = value
        _state.update { it.copy(autoRead = value) }
        if (!value) stopSpeaking()
    }

    /** 点 user 气泡折叠 / 展开（键 = `entryId ?: 消息 key`，见 [collapseKeyOf]）。 */
    fun toggleUserCollapse(key: String) {
        if (key.isBlank()) return
        _state.update { s ->
            s.copy(
                collapsedUserKeys =
                    if (key in s.collapsedUserKeys) s.collapsedUserKeys - key
                    else s.collapsedUserKeys + key
            )
        }
    }

    /**
     * 记「这个会话刚在前台看过了」（抽屉三态图标的未读判定）：打开会话时写一次，
     * 当前会话收到 `settled` / `turn_end` 时再写一次（用户就在这个会话里，回答看完即已读）。
     */
    /**
     * 前台标记（R2 F-03）：settled/turn_end 只有在用户真的看着 App 时才算「已读」；
     * 后台 SSE 还活着不代表用户读过。MainActivity 的 repeatOnLifecycle(RESUMED) 里置位。
     */
    fun setAppResumed(resumed: Boolean) {
        appResumed = resumed
    }

    /**
     * 升级后第一次拿到列表时用各自的 `updatedMs` 播种已读表（R2 F-04）：
     * 否则本地 readAt 为空 ⇒ 所有历史会话一次性全变绿点（全未读）。
     * 只播种「表里完全没有记录」的会话，新会话仍然正常显示未读。
     */
    private fun seedReadAtIfEmpty(sessions: List<SessionItem>) {
        if (sessions.isEmpty()) return
        val cur = _state.value.readAt
        if (cur.isNotEmpty()) return
        val seeded = sessions.takeLast(READ_AT_MAX_ENTRIES).associate { it.id to it.updatedMs }
        prefs.readAt = seeded
        _state.update { it.copy(readAt = seeded) }
    }

    fun markSessionRead(id: String?) {
        val key = id?.trim().orEmpty()
        if (key.isEmpty()) return
        val cur = _state.value.readAt
        // 本机时钟可能比服务器慢几秒：用 max(now, 该会话 updatedMs) 记已读，
        // 否则「刚读完」的会话会一直挂着绿点（R2 F-04）。
        val serverMs = _state.value.sessions.firstOrNull { it.id == key }?.updatedMs ?: 0L
        val next = withReadAt(cur, key, maxOf(System.currentTimeMillis(), serverMs))
        if (next == cur) return
        prefs.readAt = next
        _state.update { it.copy(readAt = next) }
    }

    fun send(text: String) {
        val st0 = _state.value
        val atts = st0.attachments
        val typed = text.trim()
        if (typed.isEmpty() && atts.isEmpty()) return
        val body = typed.ifEmpty { if (atts.any { it.isImage }) "请看这些图片。" else "请查看附件。" }
        stopSpeaking()
        // 执行中发送（r10 F9）：不再被 streaming 挡住，改成服务端排队的 follow-up。
        // 当前流、消息列表、会话 id 一律不动——只在 SSE 里等 pi 说完再接这条。
        if (st0.streaming) {
            val id = st0.currentId
            if (id != null) enqueuePrompt(id, body, atts)
            // 会话还在建的瞬间（streaming 但 id 未定）没法排队：把文字塞回输入框，别默默吞掉。
            else _state.update { it.copy(draftRestore = text, error = "会话还在建立，请稍候再发") }
            return
        }
        // 新会话必须有工作目录：不再静默回退到个人默认路径，空就给明确提示。
        if (st0.currentId == null && st0.activeCwd.ifBlank { prefs.cwd }.isBlank()) {
            _state.update { it.copy(error = "还没有工作目录：先在设置里填默认工作目录，或从抽屉选一个工作区") }
            return
        }
        val attachmentNote = atts.joinToString("") { "\n\n📎 ${it.name}" }
        val key = nextKey.incrementAndGet()
        _state.update {
            it.copy(
                messages = it.messages + ChatMessage(key, "user", body + attachmentNote),
                attachments = emptyList(),
                streaming = true, statusText = "正在连接…", error = null,
            )
        }
        viewModelScope.launch {
            try {
                val apiNow = ensureApi()
                var id = _state.value.currentId
                if (id == null) {
                    val cwd = _state.value.activeCwd.ifBlank { prefs.cwd }
                    val created = withContext(Dispatchers.IO) { apiNow.createSession(cwd) }
                    id = created.id
                    _state.update {
                        it.copy(
                            currentId = created.id,
                            currentTitle = body.lineSequence().first().take(40),
                        )
                    }
                    startSse(id)
                }
                withTimeoutOrNull(4000) { sseReady.await() }
                val level = _state.value.thinkingLevel
                if (level.isNotBlank()) {
                    withContext(Dispatchers.IO) { runCatching { apiNow.setThinking(id, level) } }
                }
                val (promptText, images) = composePrompt(apiNow, body, atts) { status ->
                    _state.update { it.copy(statusText = status) }
                }
                withTimeoutOrNull(PROMPT_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) { apiNow.prompt(id, promptText, images) }
                } ?: run {
                    _state.update {
                        it.copy(
                            streaming = false, statusText = null,
                            error = "发送超时（${PROMPT_TIMEOUT_MS / 60_000} 分钟无响应），请检查服务端",
                        )
                    }
                    return@launch
                }
                _state.update { it.copy(statusText = "思考中…", serverOk = true) }
                refreshSessions()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        streaming = false, statusText = null,
                        messages = it.messages + ChatMessage(nextKey.incrementAndGet(), "error", e.message ?: "发送失败"),
                    )
                }
            }
        }
    }

    /** 图片/文档附件 → (promptText, images)。空闲发送与执行中排队发送共用，onStatus 由调用方决定是否显示。 */
    private suspend fun composePrompt(
        apiNow: HubApi,
        body: String,
        atts: List<PendingAttachment>,
        onStatus: (String) -> Unit,
    ): Pair<String, List<ImagePayload>> {
        if (atts.isEmpty()) return body to emptyList()
        onStatus("上传附件…")
        val imageAtts = atts.filter { it.isImage }
        val failures = ArrayList<String>()
        val images = withContext(Dispatchers.IO) {
            imageAtts.mapNotNull { att ->
                runCatching { loadImagePayload(getApplication(), att.uri) }
                    .onFailure { err ->
                        android.util.Log.e("pi-hub", "image load failed: ${att.name}", err)
                        failures += "${att.name}: ${err.message}"
                    }
                    .getOrNull()
            }
        }
        if (imageAtts.isNotEmpty() && images.isEmpty()) {
            throw IllegalStateException("图片读取失败（${failures.joinToString("; ")}）")
        }
        val docs = atts.filterNot { it.isImage }
        val paths = withContext(Dispatchers.IO) {
            docs.map { att ->
                val bytes = readBytes(getApplication(), att.uri)
                apiNow.upload(att.name, bytes)
            }
        }
        var promptText = body
        if (paths.isNotEmpty()) {
            promptText += paths.joinToString("") { "\n\n[附件] $it" }
        }
        return promptText to images
    }

    /**
     * 执行中发送（r10 F9）：POST /v1/sessions/:id/prompt，服务端把这句排进 follow-up 队列
     * （响应 disposition=queued）。**不**动 streaming/消息列表/会话，也不重建 SSE——
     * 排队的那条等 pi 说完这轮，由服务端的 user_message 事件带回界面。
     */
    private fun enqueuePrompt(id: String, body: String, atts: List<PendingAttachment>) {
        // 附件先摘下来随排队消息一起上传（与空闲发送同口径：先清输入区，失败走错误提示）。
        _state.update { it.copy(attachments = emptyList(), error = null) }
        viewModelScope.launch {
            try {
                val apiNow = ensureApi()
                val (promptText, images) = composePrompt(apiNow, body, atts) { }
                withTimeoutOrNull(PROMPT_TIMEOUT_MS) {
                    // 执行中发送：必须带 streamingBehavior=followUp，不然 pi 直接 409 prompt_rejected。
                    withContext(Dispatchers.IO) {
                        apiNow.prompt(id, promptText, images, streamingBehavior = "followUp")
                    }
                } ?: run {
                    // 排队失败不能把用户刚打的字吞掉：回填到该会话草稿（输入框由 Ui 的 draftRestore 接）。
                    _state.update {
                        it.copy(
                            draftRestore = body,
                            error = "排队发送超时（${PROMPT_TIMEOUT_MS / 60_000} 分钟无响应），请检查服务端",
                        )
                    }
                    return@launch
                }
                _state.update { it.copy(uiNotice = "已排队，等这一轮说完再发", serverOk = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 只上错误横幅 + 回填文字：往正在流的列表里插 error 气泡会打断当前回合的呈现，
                // 但用户刚打的字也不能吞（F9 复核补强）。
                _state.update { it.copy(draftRestore = body, error = e.message ?: "排队发送失败") }
            }
        }
    }

    /** 停止：先清队列拿回未发送的 steer/followUp 塞回输入框，再 abort；clear 失败就直接 abort。 */
    fun abort() {
        val id = _state.value.currentId ?: return
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                runCatching { ensureApi().clearQueue(id) }.getOrNull()
            }
            val restored = snapshot?.texts.orEmpty()
            if (restored.isNotEmpty()) {
                _state.update { it.copy(draftRestore = restored.joinToString("\n")) }
            }
            withContext(Dispatchers.IO) { runCatching { ensureApi().abort(id) } }
            commitDraftIntoMessages()
            _state.update { it.copy(streaming = false, statusText = null) }
        }
    }

    fun consumeDraftRestore() {
        _state.update { it.copy(draftRestore = null) }
    }

    fun clearWarn() {
        _state.update { it.copy(warnBanner = null) }
    }

    fun clearUiNotice() {
        _state.update { it.copy(uiNotice = null) }
    }

    /* --------------------------- 扩展 UI 对话框 --------------------------- */

    /** 队列里只显示最上面一条；答/取消/过期都从队列移除，下一条自动顶上。 */
    private fun dropUiRequest(uiId: String) {
        answeredUi += uiId
        _state.update { s -> s.copy(uiRequests = s.uiRequests.filterNot { it.uiId == uiId }) }
    }

    private fun clearUiRequests() {
        answeredUi.clear()
        _state.update { s ->
            if (s.uiRequests.isEmpty()) s else s.copy(uiRequests = emptyList())
        }
    }

    /** confirm：允许发 `{confirmed:true}`；拒绝（与取消同义）发 `{cancelled:true}`。 */
    fun confirmUiRequest(req: UiRequest, allow: Boolean) {
        answerUiRequest(req, if (allow) JSONObject().put("confirmed", true)
        else JSONObject().put("cancelled", true))
    }

    /** select / input / editor：发 `{value}`。 */
    fun submitUiValue(req: UiRequest, value: String) {
        answerUiRequest(req, JSONObject().put("value", value))
    }

    /** 取消：一律发 `{cancelled:true}`（pi 会得到 undefined / false）。 */
    fun cancelUiRequest(req: UiRequest) {
        answerUiRequest(req, JSONObject().put("cancelled", true))
    }

    /** 本地倒计时到点：只关卡片，不再发请求（pi 侧按自己的 timeout 兜底）。 */
    fun expireUiRequest(uiId: String) {
        if (_state.value.uiRequests.none { it.uiId == uiId }) return
        dropUiRequest(uiId)
    }

    private fun answerUiRequest(req: UiRequest, payload: JSONObject) {
        val id = _state.value.currentId ?: return
        dropUiRequest(req.uiId)
        viewModelScope.launch {
            val err = withContext(Dispatchers.IO) {
                runCatching { ensureApi().answerUi(id, req.uiId, payload) }.exceptionOrNull()
            } ?: return@launch
            // 409 unknown_ui_request = 服务端已把这条请求清出 pending 表（过期/已被回收）
            val msg = if (err is HubHttpException && err.errorCode == "unknown_ui_request") {
                "该请求已过期"
            } else if (err is HubHttpException && err.code == 409) {
                "该请求已过期"
            } else {
                "回答失败：${err.message}"
            }
            _state.update { it.copy(uiNotice = msg) }
        }
    }

    private fun enqueueUiRequest(e: JSONObject) {
        val uiId = e.optString("uiId").ifBlank { return }
        // 同一 uiId 重复到达（since 回放 / 重连补发）幂等去重，不重复弹卡片
        if (answeredUi.contains(uiId)) return
        if (_state.value.uiRequests.any { it.uiId == uiId }) return
        val options = ArrayList<String>()
        e.optJSONArray("options")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { options += it }
            }
        }
        val timeoutMs = if (e.isNull("timeout")) null else e.optLong("timeout", 0L).takeIf { it > 0 }
        val req = UiRequest(
            uiId = uiId,
            method = e.optString("method").ifBlank { "confirm" },
            title = e.stringOrNull("title") ?: "扩展请求",
            message = e.stringOrNull("message"),
            options = options,
            placeholder = e.stringOrNull("placeholder"),
            prefill = if (e.isNull("prefill")) null else e.optString("prefill"),
            timeoutMs = timeoutMs,
            receivedAt = System.currentTimeMillis(),
        )
        _state.update { it.copy(uiRequests = it.uiRequests + req) }
    }

    /**
     * `ui_notify`（fire-and-forget，不弹模态）：
     * notify → 底栏横幅（info/warn/error 三色）；setStatus → 底栏按键覆盖；
     * setWidget / setTitle / set_editor_text 本批忽略。
     */
    private fun applyUiNotify(e: JSONObject) {
        when (e.stringOrNull("method")) {
            "notify" -> {
                val text = listOfNotNull(e.stringOrNull("title"), e.stringOrNull("message"))
                    .joinToString("：").ifBlank { "扩展通知" }
                val level = e.stringOrNull("level") ?: e.stringOrNull("notifyType")
                _state.update { it.copy(warnBanner = text, warnLevel = bannerLevel(level)) }
            }

            "setStatus" -> {
                // 同一个 statusKey 覆盖；statusText 为空则清除该 key
                val key = e.stringOrNull("statusKey") ?: return
                val text = e.stringOrNull("statusText")
                _state.update { s ->
                    val next = s.statusOverrides.toMutableMap()
                    if (text == null) next.remove(key) else next[key] = text
                    s.copy(statusOverrides = next)
                }
            }

            // TODO: setWidget / setTitle / set_editor_text 需要 widget 区/接管标题/接管输入框，
            // 本批故意不实现，只忽略（不弹任何东西）。
            "setWidget", "setTitle", "set_editor_text" -> Unit
        }
    }

    /** notify 的 notifyType / level：info | warning | error（缺省 info）。 */
    private fun bannerLevel(level: String?): BannerLevel = when (level?.lowercase()) {
        "error", "danger" -> BannerLevel.ERROR
        "warning", "warn" -> BannerLevel.WARN
        else -> BannerLevel.INFO
    }

    fun consumeShareFile() {
        _state.update { it.copy(shareFile = null) }
    }

    /** 拉 `/v1/sessions/:id/stats`：只为底部 ctx chip 与用量弹窗，失败静默。 */
    private fun refreshStats(sessionId: String? = _state.value.currentId) {
        val id = sessionId ?: return
        if (!prefs.hasConfig()) return
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) {
                runCatching { ensureApi().stats(id) }.getOrNull()
            } ?: return@launch
            if (_state.value.currentId != id) return@launch
            _state.update { it.copy(serverStats = stats, contextUsage = stats.contextUsage) }
        }
    }

    /** slash 候选：启动/进入会话时拉一次，5 min 内不重复拉；失败静默（不弹横幅）。 */
    private fun refreshCommands() {
        if (!prefs.hasConfig()) return
        if (commandsAt > 0 && System.currentTimeMillis() - commandsAt < 5 * 60 * 1000L) return
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching { ensureApi().commands() }.getOrNull()
            } ?: return@launch
            commandsAt = System.currentTimeMillis()
            _state.update { it.copy(commands = list) }
        }
    }

    /** 导出当前会话 HTML 到 cacheDir，交给 UI 用 FileProvider 分享。 */
    fun exportCurrent() {
        val id = _state.value.currentId
        if (id == null) {
            _state.update { it.copy(warnBanner = "还没有可导出的会话", warnLevel = BannerLevel.WARN) }
            return
        }
        exportSession(id)
    }

    /**
     * 导出指定会话（r9 P0-1）。[share] = true 时导出完成后交给 UI 弹系统分享面板（`shareFile`），
     * false = 只导出到缓存目录（菜单项「导出会话（HTML）」）。分享项走 [shareSession]。
     */
    fun exportSession(id: String, share: Boolean = true) {
        if (_state.value.exporting) return
        _state.update { it.copy(exporting = true, statusText = "正在导出…", warnBanner = null) }
        viewModelScope.launch {
            val result = withTimeoutOrNull(EXPORT_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val apiNow = ensureApi()
                        val exported = apiNow.exportSession(id)
                        // GET /v1/files 已上线：直接拿导出 HTML 的字节（403/404 分开报）
                        val bytes = apiNow.download(exported.path)
                        val name = exported.path.substringAfterLast('/').ifBlank { "session-$id.html" }
                        val dir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
                        File(dir, name).apply { writeBytes(bytes) }
                    }
                }
            }
            _state.update { it.copy(exporting = false, statusText = null) }
            if (result == null) {
                _state.update {
                    it.copy(
                        warnBanner = "导出超时（${EXPORT_TIMEOUT_MS / 1000} s 无响应），请重试",
                        warnLevel = BannerLevel.WARN,
                    )
                }
                return@launch
            }
            result.onSuccess { file ->
                if (share) {
                    _state.update { it.copy(shareFile = file.absolutePath) }
                } else {
                    _state.update {
                        it.copy(
                            warnBanner = "已导出 ${file.name}（点「分享」可发送给其他应用）",
                            warnLevel = BannerLevel.INFO,
                        )
                    }
                }
            }.onFailure { err ->
                val msg = when {
                    err is HubHttpException && err.errorCode == "nothing_to_export" -> "当前会话还没有内容"
                    err is HubHttpException && err.code == 409 -> "当前会话还没有内容"
                    err is HubHttpException && err.errorCode == "path_not_allowed" ->
                        "服务端拒绝访问导出文件（路径不在上传目录内）"
                    err is HubHttpException && err.code == 403 -> "服务端拒绝访问导出文件"
                    err is HubHttpException && err.errorCode == "file_not_found" -> "服务端找不到导出文件"
                    err is HubHttpException && err.code == 404 -> "服务端找不到导出文件（可能已被清理）"
                    else -> "导出失败：${err.message}"
                }
                _state.update { it.copy(warnBanner = msg, warnLevel = BannerLevel.WARN) }
            }
        }
    }

    /**
     * 会话长按菜单的「分享」（PLAN ui-r10 F6）：导出 HTML 后直接弹系统分享面板。
     * 不新增路由：导出结果已落在 `shareFile`，由 MainScreen 的 LaunchedEffect 调 [shareExportedHtml]。
     */
    fun shareSession(id: String) = exportSession(id, share = true)

    /**
     * 会话长按菜单的「删除」（PLAN ui-r10 F6）：`DELETE /v1/sessions/:id?delete=1`（[HubApi.delete]）。
     * 二次确认在 UI 层（`DeleteSessionDialog`）；删完列表强制刷新，删的是当前会话则先清空聊天区。
     */
    fun deleteSession(id: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { ensureApi().delete(id) } }
            res.onSuccess {
                if (_state.value.currentId == id) newChat()
                _state.update { it.copy(warnBanner = "已删除会话", warnLevel = BannerLevel.INFO) }
                refreshSessions(force = true)
            }.onFailure { err ->
                _state.update {
                    it.copy(warnBanner = "删除失败：${err.message}", warnLevel = BannerLevel.ERROR)
                }
            }
        }
    }

    /**
     * 会话长按菜单的三个薄封装（r9 P0-1；契约在服务端已存在）：重命名 / 复制为新分支 / 压缩上下文。
     * 都是「一次请求 + 更新一次状态」，错误统一进橙色/红色 banner（`warnBanner`），不新开提示通道。
     */
    fun renameSession(id: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { ensureApi().rename(id, trimmed) } }
            res.onSuccess {
                _state.update {
                    it.copy(
                        warnBanner = "已重命名为「$trimmed」",
                        warnLevel = BannerLevel.INFO,
                        currentTitle = if (it.currentId == id) trimmed else it.currentTitle,
                    )
                }
                refreshSessions(force = true)
            }.onFailure { err ->
                _state.update { it.copy(warnBanner = "重命名失败：${err.message}", warnLevel = BannerLevel.ERROR) }
            }
        }
    }

    fun compactSession(id: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { ensureApi().compact(id) } }
            res.onSuccess {
                // 真正的「压缩上下文…」进度由 SSE status / compaction_end 帧驱动（applyEvent）。
                _state.update { it.copy(warnBanner = "已请求压缩上下文", warnLevel = BannerLevel.INFO) }
            }.onFailure { err ->
                _state.update { it.copy(warnBanner = "压缩失败：${err.message}", warnLevel = BannerLevel.ERROR) }
            }
        }
    }

    /** 会话长按菜单的「复制为新分支」＝ clone 当前分支（与网页「复制为新分支」同义）。 */
    fun forkSession(id: String) {
        if (_state.value.streaming) return
        _state.update { it.copy(statusText = "正在复制为新分支…", warnBanner = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { ensureApi().fork(id, null, null, clone = true) }
            }
            res.onSuccess { session ->
                if (session == null) {
                    _state.update { it.copy(statusText = null, warnBanner = "分叉被取消", warnLevel = BannerLevel.WARN) }
                } else {
                    openSession(session)
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(statusText = null, warnBanner = "分叉失败：${err.message}", warnLevel = BannerLevel.ERROR)
                }
            }
        }
    }

    fun toggleExpand(key: Long) {
        _state.update { s ->
            s.copy(messages = s.messages.map {
                if (it.key == key) it.copy(expanded = !it.expanded) else it
            })
        }
    }

    private fun applyEvent(session: SseSession, e: JSONObject) {
        val id = session.id
        // 旧连接（已被 stopSse 取消）的迟到帧整帧丢弃：它既不属于当前会话，也不该碰当前缓冲。
        if (sseSession !== session) return
        val type = e.optString("type")
        // 除流式增量以外的任何事件都是「屏障」：先把缓存的增量落地，保证顺序（text_end 会用全文覆盖，
        // 但也可能先来 tool_call/status 之类，不能让它跑到已收到的文本前面）。
        if (type != "text_delta" && type != "thinking_delta") flushPendingDeltas()
        if (_state.value.currentId != id) return
        when (type) {
            "user_message" -> {
                val text = e.optString("text")
                if (text.isBlank()) return
                if (_state.value.messages.lastOrNull()?.let { it.role == "user" && it.text == text } == true) return
                _state.update {
                    it.copy(messages = it.messages + ChatMessage(nextKey.incrementAndGet(), "user", text), streaming = true)
                }
            }

            "assistant_start" -> {
                if (_state.value.messages.lastOrNull()?.let { it.role == "assistant" && it.streaming } == true) return
                _state.update {
                    it.copy(
                        messages = it.messages + ChatMessage(nextKey.incrementAndGet(), "assistant", streaming = true),
                        streaming = true,
                    )
                }
            }

            "text_delta" -> queueDelta(session, e.optString("delta"), thinking = false)
            "thinking_delta" -> queueDelta(session, e.optString("delta"), thinking = true)

            "text_end" -> setLastAssistant(text = e.optString("text"))
            "thinking_end" -> setLastAssistant(reasoning = e.optString("text"))

            "assistant_message" -> {
                val text = e.optString("text")
                val thinking = e.optString("thinking")
                val usage = parseUsage(e.optJSONObject("usage"))
                val model = e.optString("model").takeIf { it.isNotBlank() }
                val provider = e.optString("provider").takeIf { it.isNotBlank() }
                val duration = if (e.isNull("durationMs")) null else e.optLong("durationMs")
                _state.update { s ->
                    val idx = s.messages.indexOfLast { it.role == "assistant" }
                    if (idx >= 0) {
                        val old = s.messages[idx]
                        s.copy(messages = s.messages.toMutableList().also {
                            it[idx] = old.copy(
                                text = text.ifBlank { old.text },
                                reasoning = thinking.ifBlank { old.reasoning },
                                usage = usage ?: old.usage,
                                model = model ?: old.model,
                                provider = provider ?: old.provider,
                                durationMs = duration ?: old.durationMs,
                                streaming = false,
                            )
                        })
                    } else if (text.isNotBlank()) {
                        s.copy(messages = s.messages + ChatMessage(
                            nextKey.incrementAndGet(), "assistant", text,
                            usage = usage, model = model, provider = provider, durationMs = duration,
                        ))
                    } else s
                }
                // 全文已落 messages，草稿使命结束。
                _draft.value = null
            }

            "tool_call", "tool_start" -> {
                val name = e.optString("name").ifBlank { "tool" }
                val args = toolArgsText(e.opt("args"))
                val tid = e.optString("id").ifBlank { null }
                val summary = if (args.length > 400) args.take(400) + "…" else args
                // 重连补状态帧（replay:true、无 id、不占 seq）：同 id 的工具已存在就就地复用，
                // 不能当新工具再插一张卡；不存在才重建。elapsedMs 只用来显示已运行时长。
                val replay = e.optBoolean("replay")
                val elapsed = if (e.isNull("elapsedMs")) null else e.optLong("elapsedMs")
                if (replay && tid != null) {
                    _state.update { s ->
                        val idx = s.messages.indexOfLast { it.role == "tool" && it.toolId == tid }
                        if (idx < 0) {
                            s.copy(
                                messages = s.messages + ChatMessage(
                                    nextKey.incrementAndGet(), "tool",
                                    toolId = tid, toolName = name, text = summary,
                                    toolArgs = args.takeIf { it.isNotBlank() }, elapsedMs = elapsed,
                                )
                            )
                        } else {
                            s.copy(messages = s.messages.toMutableList().also {
                                it[idx] = it[idx].copy(toolName = name, toolDone = false, elapsedMs = elapsed)
                            })
                        }
                    }
                    return
                }
                _state.update {
                    it.copy(
                        messages = it.messages + ChatMessage(
                            nextKey.incrementAndGet(), "tool",
                            toolId = tid,
                            toolName = name,
                            toolArgs = args.takeIf { it.isNotBlank() },
                            toolDone = e.optString("type") == "tool_call",
                            text = summary,
                        )
                    )
                }
            }

            "tool_progress" -> {
                // 长命令/长输出不再静默：按 toolCallId 把卡片内容换成最新 preview。
                // tool_end 之后会再覆盖一次（带 isError/最终结果），顺序天然不打架。
                val tid = e.optString("id")
                val preview = e.optString("preview")
                if (tid.isBlank()) return
                val replay = e.optBoolean("replay")
                val elapsed = if (e.isNull("elapsedMs")) null else e.optLong("elapsedMs")
                if (preview.isBlank() && !replay) return
                _state.update { s ->
                    val idx = s.messages.indexOfLast { it.role == "tool" && it.toolId == tid }
                    if (idx < 0) {
                        // 补状态帧：卡片不在（例如刚重连）就按 id 重建，不留空白工具卡
                        if (!replay) return@update s
                        s.copy(
                            messages = s.messages + ChatMessage(
                                nextKey.incrementAndGet(), "tool",
                                toolId = tid,
                                toolName = e.optString("name").ifBlank { "tool" },
                                text = preview,
                                elapsedMs = elapsed,
                            )
                        )
                    } else {
                        s.copy(messages = s.messages.toMutableList().also {
                            it[idx] = it[idx].copy(
                                text = preview.ifBlank { it[idx].text },
                                elapsedMs = elapsed ?: it[idx].elapsedMs,
                            )
                        })
                    }
                }
            }

            // data 心跳（每 15 s、无 `id:` 行、不占 seq）：只给判死用，不产生消息、不影响 lastSeq
            "heartbeat" -> Unit

            // 扩展 UI 对话框：进队列，一次只显示最上面一条
            "ui_request" -> enqueueUiRequest(e)

            // 扩展的 fire-and-forget 通知：不弹模态
            "ui_notify" -> applyUiNotify(e)

            "tool_end" -> {
                val tid = e.optString("id")
                val preview = e.optString("preview")
                // R9 P1-2：失败色与「完成 · 耗时」都靠这两帧字段，别再丢。
                val isError = e.optBoolean("isError", false)
                val durationMs = if (e.isNull("durationMs")) null else e.optLong("durationMs")
                _state.update { s ->
                    val idx = s.messages.indexOfLast { it.role == "tool" && it.toolId == tid }
                    if (idx < 0) return@update s
                    s.copy(messages = s.messages.toMutableList().also {
                        it[idx] = it[idx].copy(
                            toolDone = true,
                            text = preview.ifBlank { it[idx].text },
                            isError = isError,
                            durationMs = durationMs ?: it[idx].durationMs,
                        )
                    })
                }
            }

            "error" -> {
                val msg = e.optString("message").ifBlank { "发生错误" }
                _state.update {
                    it.copy(
                        streaming = false, statusText = null,
                        messages = it.messages + ChatMessage(nextKey.incrementAndGet(), "error", msg),
                    )
                }
            }

            "settled" -> {
                dev.pi.hub.Recomp.summary()?.let {
                    android.util.Log.d("RECOMP", "settled $it")
                    dev.pi.hub.Recomp.reset()
                }
                commitDraftIntoMessages()
                _state.update { s ->
                    s.copy(
                        streaming = false, statusText = null,
                        messages = s.messages.map {
                            if (it.role == "assistant" && it.streaming) it.copy(streaming = false) else it
                        },
                    )
                }
                if (_state.value.autoRead) {
                    _state.value.messages.lastOrNull { it.role == "assistant" && it.text.isNotBlank() }
                        ?.let { startSpeaking(it) }
                }
                if (appResumed) markSessionRead(id)
                refreshSessions()
                refreshStats(id)
            }

            // 一轮结束（pi 的 turn_end）：与 settled 同口径 —— 前台看完了，抽屉上不再算未读。
            "turn_end" -> if (appResumed) markSessionRead(id)

            "status" -> {
                val status = e.optString("status")
                val label = when (status) {
                    "running" -> "正在回答…"
                    "thinking" -> "思考中…"
                    "compacting" -> "压缩上下文…"
                    else -> null
                }
                _state.update { it.copy(statusText = label) }
            }

            "retry" -> _state.update { it.copy(statusText = "重试中…") }
            "retry_end" -> _state.update { it.copy(statusText = null) }
            "compaction_end" -> _state.update { it.copy(statusText = null) }

            // 压缩/分支摘要重试：别让用户以为卡住了
            "summarization_retry" -> {
                val phase = e.optString("phase")
                val attempt = if (e.isNull("attempt")) 0 else e.optInt("attempt", 0)
                val maxAttempts = if (e.isNull("maxAttempts")) 0 else e.optInt("maxAttempts", 0)
                val label = when {
                    phase == "finished" -> null
                    attempt > 0 && maxAttempts > 0 -> "正在压缩（重试 $attempt/$maxAttempts）"
                    else -> "正在压缩…"
                }
                _state.update { it.copy(statusText = label) }
            }

            // 扩展报错不阻断对话：橙色 banner，可手动关掉
            "extension_error" -> {
                // 服务端对缺失字段发 JSON null，optString 会给出字面量 "null"，这里滤掉
                val ext = e.stringOrNull("extensionPath")?.substringAfterLast('/') ?: "扩展"
                val err = e.stringOrNull("error") ?: "未知错误"
                val event = e.stringOrNull("event")
                val detail = if (event == null) err else "$event: $err"
                _state.update { it.copy(warnBanner = "$ext — $detail", warnLevel = BannerLevel.WARN) }
            }

            // 流式期间的累计用量（服务端 500ms 节流）：更新“生成中”气泡的 token 数
            "usage" -> {
                val usage = parseUsage(e.optJSONObject("usage")) ?: return
                _state.update { s ->
                    val idx = s.messages.indexOfLast { it.role == "assistant" }
                    if (idx < 0) return@update s
                    s.copy(messages = s.messages.toMutableList().also { it[idx] = it[idx].copy(usage = usage) })
                }
            }

            // TODO: entry_appended（扩展写入的自定义条目）本批忽略，不渲染。
            "entry_appended" -> Unit

            "thinking_level" -> {
                val level = e.optString("level")
                if (level.isNotBlank()) _state.update { it.copy(thinkingLevel = level) }
            }

            "session_renamed" -> {
                val name = e.optString("name")
                if (name.isNotBlank()) _state.update { it.copy(currentTitle = name) }
            }
        }
    }

    /**
     * 流式增量合批：每个 text_delta/thinking_delta 都换一次 UiState 会让 MainScreen（Scaffold/抽屉/底栏）
     * 整屏重组，实测流式期间 CPU 中位 ~80%。这里把增量先攒进缓冲区，最多每 [DELTA_FLUSH_MS] 落一次状态，
     * 传输层的 token 频率（~30-100/s）被压到约 30 次/秒的重组上限，且不改变最终文本。
     */
    private fun queueDelta(session: SseSession, delta: String, thinking: Boolean) {
        if (delta.isEmpty()) return
        if (perfDebug) android.util.Log.d("PIHUB_PERF", "delta n=${delta.length}")
        val interval = deltaFlushMs()
        if (interval <= 0L) {
            // A/B 对照开关：`adb shell setprop debug.pihub.deltaflush 0` = 关闭合批（老行为，逐 delta 更新）
            appendDeltaNow(session, delta, thinking)
            return
        }
        synchronized(session.lock) {
            (if (thinking) session.pendingThinking else session.pendingText).append(delta)
        }
        if (flushJob?.isActive != true) {
            flushJob = viewModelScope.launch {
                // 循环到缓冲真的空：flush 期间新到的增量不会滞留到下一次事件/屏障。
                while (isActive) {
                    delay(interval)
                    flushPendingDeltas()
                    val cur = sseSession ?: break
                    val empty = synchronized(cur.lock) {
                        cur.pendingText.isEmpty() && cur.pendingThinking.isEmpty()
                    }
                    if (empty) break
                }
            }
        }
    }

    /**
     * 把当前订阅缓冲区里攒的增量一次并进最后一条 streaming assistant 消息；空缓冲或会话已切换则丢弃。
     * 缓冲区按 [SseSession] 归属，旧连接的迟到增量不会在这里被并进新会话。
     */
    private fun flushPendingDeltas() {
        val session = sseSession ?: return
        val text: String
        val thinking: String
        synchronized(session.lock) {
            text = session.pendingText.toString()
            thinking = session.pendingThinking.toString()
            session.pendingText.setLength(0)
            session.pendingThinking.setLength(0)
        }
        if (text.isEmpty() && thinking.isEmpty()) return
        if (perfDebug) android.util.Log.d("PIHUB_PERF", "flush text=${text.length} think=${thinking.length}")
        if (_state.value.currentId != session.id) return
        // 第一条增量才需要动 UiState（补一条 streaming 占位）；之后只更新草稿 flow。
        var msg = _state.value.messages.lastOrNull { it.role == "assistant" && it.streaming }
        if (msg == null) {
            val created = ChatMessage(nextKey.incrementAndGet(), "assistant", streaming = true)
            _state.update { s ->
                s.copy(
                    messages = s.messages + created,
                    statusText = if (text.isEmpty()) s.statusText else null,
                    streaming = true,
                )
            }
            msg = created
        }
        if (text.isNotEmpty()) {
            _state.update { s -> if (s.statusText == null) s else s.copy(statusText = null) }
        }
        val key = msg.key
        val baseText = msg.text
        val baseReasoning = msg.reasoning
        _draft.update { cur ->
            val t0 = if (cur?.key == key) cur.text else baseText
            val r0 = if (cur?.key == key) cur.reasoning else baseReasoning
            StreamDraft(key, t0 + text, r0 + thinking)
        }
    }

    /** 把草稿的最终内容并回 messages（settled/abort 兜底：正常情况下 assistant_message 已经写过）。 */
    private fun commitDraftIntoMessages() {
        val d = _draft.value ?: return
        _draft.value = null
        _state.update { s ->
            s.copy(messages = s.messages.map { m ->
                if (m.key != d.key) m
                else m.copy(
                    text = d.text.ifBlank { m.text },
                    reasoning = d.reasoning.ifBlank { m.reasoning },
                    streaming = false,
                )
            })
        }
    }

    /** 关闭合批时的老路径：来一个 delta 就落一次状态（A/B 对照用）。 */
    private fun appendDeltaNow(session: SseSession, delta: String, thinking: Boolean) {
        synchronized(session.lock) {
            (if (thinking) session.pendingThinking else session.pendingText).append(delta)
        }
        flushPendingDeltas()
    }

    /** 只在可调试包打性能日志（release 静默）。 */
    private val perfDebug: Boolean
        get() = (getApplication<Application>().applicationInfo.flags and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    /** 合批间隔（ms），可由 `adb shell setprop debug.pihub.deltaflush <ms>` 覆盖；<=0 关闭合批。 */
    private fun deltaFlushMs(): Long = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val get = cls.getMethod("getLong", String::class.java, java.lang.Long.TYPE)
        (get.invoke(null, "debug.pihub.deltaflush", DELTA_FLUSH_MS) as java.lang.Long).toLong()
    }.getOrDefault(DELTA_FLUSH_MS)

    /** 丢缓冲（切会话/新建对话时），防止上一会话的增量串到新会话。 */
    private fun resetPendingDeltas() {
        sseSession?.let { session ->
            synchronized(session.lock) {
                session.pendingText.setLength(0)
                session.pendingThinking.setLength(0)
            }
        }
        flushJob?.cancel()
        flushJob = null
        _draft.value = null
    }

    fun refreshThinking(sessionId: String? = _state.value.currentId) {
        if (!prefs.hasConfig()) return
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                runCatching { ensureApi().thinking(sessionId) }.getOrNull()
            } ?: return@launch
            _state.update {
                it.copy(thinkingLevel = info.level, thinkingLevels = info.levels)
            }
        }
    }

    fun setThinkingLevel(level: String) {
        _state.update { it.copy(thinkingLevel = level) }
        val id = _state.value.currentId ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { ensureApi().setThinking(id, level) } }
        }
    }

    fun forkFromMessage(msg: ChatMessage) {
        val id = _state.value.currentId ?: return
        if (_state.value.streaming) return
        val messages = _state.value.messages
        val index = messages.indexOfFirst { it.key == msg.key }
        var userCount = 0
        var nextUserIndex: Int? = null
        if (index >= 0) {
            for (i in messages.indices) {
                if (messages[i].role != "user") continue
                if (i > index) {
                    nextUserIndex = userCount
                    break
                }
                userCount += 1
            }
        }
        // 后面还有 user 消息 → 从那条消息处分叉（保留本条回答）；
        // 已经是最新一条 → clone 当前分支（“从这里继续”）。
        val clone = index < 0 || nextUserIndex == null
        _state.update { it.copy(statusText = "正在分叉…", error = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { ensureApi().fork(id, null, nextUserIndex, clone) }
            }
            res.onSuccess { session ->
                if (session == null) {
                    _state.update { it.copy(statusText = null, error = "分叉被取消") }
                } else {
                    openSession(session)
                }
            }.onFailure { err ->
                _state.update { it.copy(statusText = null, error = err.message) }
            }
        }
    }

    /**
     * 长按消息菜单里的「编辑并发送」入口：给了 entryId 的 user 消息才开内联编辑器。
     * 生成中（streaming）不开，只给一句提示（排队语义不适用于 fork，见 PLAN ui-r11 §2 F1）。
     */
    fun startEditMessage(msg: ChatMessage) {
        val plan = editResendPlan(msg.role, msg.entryId, _state.value.streaming, forked = false)
        if (plan.mode == EditResendMode.FORK) {
            _state.update { it.copy(editingMessageKey = msg.key, error = null) }
        } else {
            _state.update { it.copy(warnBanner = plan.hint, warnLevel = BannerLevel.WARN) }
        }
    }

    fun cancelEditMessage() {
        _state.update { it.copy(editingMessageKey = null) }
    }

    /**
     * 原地编辑并发送（PLAN ui-r11 §2 F1）：在 [entryId] 上 fork 出一个新分支（**不是** clone）→
     * 切到新会话（[openSession] 内部重建 SSE，旧流由服务端 rekey）→ 立刻把编辑后的文本发出去。
     * 取消/404/超时都不吞输入：文本回到该会话的草稿，并给一行明确原因。
     */
    fun editAndResend(entryId: String?, newText: String) {
        val typed = newText.trim()
        if (typed.isEmpty()) return
        // 草稿键先记下：fork 失败时 currentId 还是老会话，文本才能回到用户刚才打字的那个输入框。
        val draftKeyBefore = draftKey()
        val plan = editResendPlan("user", entryId, _state.value.streaming, forked = false)
        if (plan.mode != EditResendMode.FORK || !plan.needFork) {
            setDraft(draftKeyBefore, typed)
            _state.update {
                it.copy(editingMessageKey = null, warnBanner = plan.hint, warnLevel = BannerLevel.WARN)
            }
            return
        }
        val id = _state.value.currentId
        if (id == null) {
            setDraft(draftKeyBefore, typed)
            _state.update {
                it.copy(
                    editingMessageKey = null,
                    warnBanner = EDIT_RESEND_NO_ENTRY_HINT,
                    warnLevel = BannerLevel.WARN,
                )
            }
            return
        }
        _state.update { it.copy(editingMessageKey = null, statusText = "正在创建分支…", warnBanner = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    withTimeoutOrNull(EDIT_FORK_TIMEOUT_MS) { ensureApi().fork(id, entryId, clone = false) }
                }
            }
            val session = res.getOrNull()
            if (session == null) {
                // null = 扩展取消或超时；404 = 老会话里这条没有 entryId，服务端不认。
                val notSupported = (res.exceptionOrNull() as? HubHttpException)?.code == 404
                val reason = if (notSupported) {
                    EDIT_RESEND_NO_ENTRY_HINT
                } else {
                    val detail = res.exceptionOrNull()?.message
                    if (detail.isNullOrBlank()) "分支没有建成（取消或超时）" else detail
                }
                setDraft(draftKeyBefore, typed)
                _state.update {
                    it.copy(
                        statusText = null,
                        error = "编辑发送失败：$reason（文本已放回输入框）",
                    )
                }
                return@launch
            }
            openSession(session)
            // 新分支已就绪：直接把编辑后的文本发出去（send 会等新的 SSE ready）。
            // 编辑发送只发这段文本：输入区挂着的附件不跟着走，发送后再放回去（不静默丢弃）。
            val pendingAttachments = _state.value.attachments
            if (pendingAttachments.isNotEmpty()) _state.update { it.copy(attachments = emptyList()) }
            send(typed)
            if (pendingAttachments.isNotEmpty()) _state.update { it.copy(attachments = it.attachments + pendingAttachments) }
        }
    }

    fun showUsage() {
        _state.update { it.copy(showUsage = true) }
    }

    fun hideUsage() {
        _state.update { it.copy(showUsage = false) }
    }

    fun selectWorkspace(path: String) {
        prefs.activeCwd = path
        rememberRecentCwd(path)
        _state.update { it.copy(activeCwd = path) }
        refreshHome()
    }

    /**
     * 路径输入框联想：列 [rawDir] 的一级目录（`/v1/workspace?path=&list=1`，契约 PLAN mobile-r6 §5）。
     * `~` 先在客户端展开；404/字段缺失/超时一律 `unsupported = true`，UI 退化为本地候选。
     */
    fun listPathDir(rawDir: String) {
        val st0 = _state.value
        if (!prefs.hasConfig()) {
            _state.update { it.copy(pathListing = PathListing(unsupported = true)) }
            return
        }
        // 输入只敲到一半（`~/pi-hu`）也要能列：把文本拆成「列哪个目录 + 段前缀过滤」。
        val (typedDir, _) = pathInputDir(rawDir, st0.home)
        val dir = resolveHomePath(typedDir, st0.home).trim()
            .ifEmpty { st0.home ?: st0.activeCwd.ifBlank { st0.cwd } }
        if (dir.isEmpty()) {
            _state.update { it.copy(pathListing = PathListing(error = "不知道主机 home，无从列目录")) }
            return
        }
        val seq = ++pathListingSeq
        _state.update { it.copy(pathListing = PathListing(dir = dir, loading = true)) }
        // 连打输入框：取消上一个待发的请求，只留最后一次（否则一长串请求排队，候选区一直转圈）。
        pathListingJob?.cancel()
        pathListingJob = viewModelScope.launch {
            delay(PATH_LISTING_DEBOUNCE_MS)
            val result = withContext(Dispatchers.IO) { runCatching { ensureApi().listWorkspace(dir) } }
            // 极少数晚到的响应：seq 已经变了就不落盘。
            if (seq != pathListingSeq) return@launch
            result.onSuccess { obj ->
                val arr = obj.optJSONArray("entries")
                val entries = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val name = o.optString("name")
                    if (name.isBlank()) null else PathEntry(name = name, isDir = o.optBoolean("isDir"))
                }
                _state.update {
                    it.copy(
                        pathListing = PathListing(
                            dir = obj.optString("path").ifBlank { dir },
                            entries = entries,
                            loading = false,
                            // 老服务端忽略 list：没有 entries 字段 ⇒ 退化本地候选
                            unsupported = arr == null,
                        ),
                    )
                }
                refreshHome(obj.optString("home").takeIf { it.isNotBlank() })
            }.onFailure { err ->
                // 404/403/401/超时都退化为本地候选，但把真实原因写出来（不冒充「老服务端」）。
                val code = (err as? HubHttpException)?.code
                val reason = when {
                    code == 404 -> "目录不存在"
                    code == 403 -> "主机拒绝访问该目录"
                    code == 401 -> "未登录主机（令牌无效）"
                    err is java.io.IOException -> "主机目录联想超时/断网"
                    else -> "主机目录联想失败"
                }
                _state.update { it.copy(pathListing = PathListing(dir = dir, loading = false, error = reason)) }
            }
        }
    }

    /** home 优先取服务端给的，否则从已知绝对路径认 `/home/<user>`（猜不到就保持 null）。 */
    private fun refreshHome(serverHome: String? = null) {
        val st0 = _state.value
        val sources = listOf(st0.cwd, st0.activeCwd) + st0.recentCwds +
            st0.workspaces.map { it.path } + st0.sessions.mapNotNull { it.cwd }
        val home = guessHome(sources, serverHome ?: st0.home) ?: return
        if (home != st0.home) _state.update { it.copy(home = home) }
    }

    /** 当前会话 / 新会话窗口的草稿键（纯函数见 [draftKeyOf]）。 */
    fun draftKey(): String = draftKeyOf(_state.value.currentId, _state.value.activeCwd, prefs.cwd)

    fun draftOf(key: String): String = _drafts.value[key].orEmpty()

    /** 写一份草稿：空白即删除（不发空行）；落盘 300ms 去抖，避免每敲一个字都写 prefs。 */
    fun setDraft(key: String, text: String) {
        val cur = _drafts.value
        val next = if (text.isBlank()) cur - key else cur + (key to text)
        if (next == cur) return
        _drafts.value = next
        draftsSaveJob?.cancel()
        draftsSaveJob = viewModelScope.launch {
            delay(300)
            prefs.drafts = _drafts.value
        }
    }

    fun clearDraft(key: String) = setDraft(key, "")

    /** 设置页字号档位：follow / small / normal / large / xlarge / xxlarge。 */
    fun setFontScale(mode: String) {
        if (mode == "follow") {
            prefs.fontScale = "follow"
            _state.update { it.copy(fontScale = "follow") }
            return
        }
        // 手动档位独立记忆（F5）：关掉「跟随系统」时回到这一档，而不是回到默认。
        prefs.fontScaleManual = mode
        prefs.fontScale = mode
        _state.update { it.copy(fontScale = mode, fontScaleManual = mode) }
    }

    /** 「跟随系统」开关（F5）：关掉时立刻应用记住的手动档位。 */
    fun setFontScaleFollow(follow: Boolean) {
        if (follow) {
            setFontScale("follow")
        } else {
            setFontScale(prefs.fontScaleManual.ifBlank { "normal" })
        }
    }

    /** 侧边栏工作区折叠/展开（持久化到 Prefs.collapsedWorkspaces）。 */
    fun toggleWorkspaceCollapsed(path: String) {
        val next = if (path in prefs.collapsedWorkspaces) prefs.collapsedWorkspaces - path
        else prefs.collapsedWorkspaces + path
        prefs.collapsedWorkspaces = next
        _state.update { it.copy(collapsedWorkspaces = next) }
    }

    /** 切换当前会话模型（底栏模型按钮）；服务端不存就只提示，不改本地状态。 */
    fun setModel(provider: String, modelId: String) {
        val id = _state.value.currentId
        if (id == null) {
            _state.update { it.copy(warnBanner = "先开一个会话再切换模型", warnLevel = BannerLevel.WARN) }
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().setModel(id, provider, modelId) }
            }
            result.onSuccess { alias ->
                _state.update { it.copy(currentModel = alias, warnBanner = "模型已切到 $alias", warnLevel = BannerLevel.INFO) }
                refreshThinking(id)
                refreshSessions(force = true)
            }.onFailure { err ->
                _state.update { it.copy(warnBanner = "切换失败：${err.message}", warnLevel = BannerLevel.ERROR) }
            }
        }
    }

    /** 底栏「插件」弹层：拉 `/v1/plugins`（主机已安装 + hub 已加载 + 接入点），再补拉模型表。 */
    fun refreshExtensions() {
        if (!prefs.hasConfig()) {
            // 没有连接参数就不发请求：不静默返回，否则弹层会停在上一次的旧列表上（A4 P0-3）。
            _state.update { it.copy(plugins = null, pluginsError = "未配置服务器地址或令牌") }
            return
        }
        // 每次打开先清空上上次的结果：失败时不能接着显示旧列表（错误优先于旧数据）。
        _state.update { it.copy(plugins = null, pluginsError = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { Pair(ensureApi().plugins(), ensureApi().models()) }
            }
            result.onSuccess { (info, models) ->
                _state.update {
                    it.copy(
                        plugins = info,
                        pluginsError = null,
                        models = models.ifEmpty { it.models },
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(pluginsError = err.message ?: "插件列表加载失败") }
            }
        }
    }

    fun addWorkspace(rawPath: String) {
        val path = rawPath.trim()
        if (path.isEmpty()) return
        viewModelScope.launch {
            val obj = withContext(Dispatchers.IO) {
                runCatching { ensureApi().checkWorkspace(path) }.getOrNull()
            }
            if (obj == null) {
                _state.update { it.copy(error = "无法校验目录") }
                return@launch
            }
            if (!obj.optBoolean("exists") || !obj.optBoolean("isDir")) {
                _state.update { it.copy(error = "目录不存在：${obj.optString("path")}") }
                return@launch
            }
            val abs = obj.optString("path")
            val saved = (prefs.workspaces + abs).distinct()
            prefs.workspaces = saved
            prefs.activeCwd = abs
            rememberRecentCwd(abs)
            _state.update {
                it.copy(
                    workspaces = mergeWorkspaces(it.sessions, saved),
                    activeCwd = abs,
                    error = null,
                )
            }
            refreshSessions(force = true)
        }
    }

    fun removeWorkspace(path: String) {
        val saved = prefs.workspaces - path
        prefs.workspaces = saved
        _state.update {
            it.copy(
                workspaces = mergeWorkspaces(it.sessions, saved),
                activeCwd = if (it.activeCwd == path) prefs.cwd else it.activeCwd,
            )
        }
    }

    /** 隐藏工作区（自定义/派生都能隐藏）：持久化到 prefs.hiddenWorkspaces，纯前端过滤。 */
    fun hideWorkspace(path: String) {
        val target = normalizeCwd(path)
        if (target.isBlank()) return
        prefs.hiddenWorkspaces = prefs.hiddenWorkspaces.map(::normalizeCwd).toSet() + target
        val fallback = if (normalizeCwd(prefs.activeCwd) == target) prefs.cwd else prefs.activeCwd
        prefs.activeCwd = fallback
        _state.update {
            it.copy(
                workspaces = mergeWorkspaces(it.sessions, prefs.workspaces),
                hiddenWorkspaces = prefs.hiddenWorkspaces.map(::normalizeCwd).distinct().sorted(),
                activeCwd = fallback,
                expandedWorkspace = null,
            )
        }
    }

    /** 取消隐藏（设置页的恢复入口）：F-4「hiddenWorkspaces 只增不减」的修复。 */
    fun unhideWorkspace(path: String) {
        val target = normalizeCwd(path)
        if (target.isBlank()) return
        prefs.hiddenWorkspaces = prefs.hiddenWorkspaces.map(::normalizeCwd).toSet() - target
        _state.update {
            it.copy(
                workspaces = mergeWorkspaces(it.sessions, prefs.workspaces),
                hiddenWorkspaces = prefs.hiddenWorkspaces.map(::normalizeCwd).distinct().sorted(),
            )
        }
    }

    fun expandWorkspace(workspace: Workspace) {
        _state.update { it.copy(expandedWorkspace = workspace) }
        // 二级页要展示该工作区全部会话：首页一页不够 → 补拉全量
        loadAllSessions()
    }

    fun closeExpandedWorkspace() {
        _state.update { it.copy(expandedWorkspace = null) }
    }

    private fun mergeWorkspaces(sessions: List<SessionItem>, saved: List<String>): List<Workspace> {
        // 分页后首页只有 50 条会话：历史上见过的 cwd 也算候选，否则老工作区会从侧边栏消失；
        // 排序与隐藏过滤都在纯函数里（F3：组内最新会话全局降序，新 cwd 自然前移）。
        return orderWorkspaces(
            sessions = sessions,
            saved = saved,
            knownCwds = prefs.knownCwds,
            active = _state.value.activeCwd,
            hidden = prefs.hiddenWorkspaces,
        )
    }

    /* ------------------------- 侧边栏会话多选 ------------------------- */

    /** 长按会话行：进入选择模式并选中该会话。 */
    fun startSessionSelection(id: String) {
        _state.update { it.copy(sessionSelection = true, selectedSessionIds = it.selectedSessionIds + id) }
        // 多选后可能全选/导出，需要一个不缺的列表
        loadAllSessions()
    }

    /** 工作区菜单「导出并分享此工作区」：先补拉全量再回捞该工作区的会话 id。 */
    fun startWorkspaceExport(path: String) {
        viewModelScope.launch {
            if (!_state.value.sessionsFull) fetchAllSessions()
            val ids = _state.value.sessions.filter { (it.cwd ?: "") == path }.map { it.id }
            if (ids.isEmpty()) {
                warn("该工作区还没有会话")
                return@launch
            }
            selectAllSessions(ids)
        }
    }

    fun toggleSessionSelection(id: String) {
        _state.update { s ->
            s.copy(
                selectedSessionIds = if (id in s.selectedSessionIds) s.selectedSessionIds - id
                else s.selectedSessionIds + id
            )
        }
    }

    fun selectAllSessions(ids: List<String>) {
        _state.update { it.copy(sessionSelection = true, selectedSessionIds = ids.toSet()) }
    }

    fun cancelSessionSelection() {
        _state.update { it.copy(sessionSelection = false, selectedSessionIds = emptySet()) }
    }

    fun deleteSelectedSessions() {
        val ids = _state.value.selectedSessionIds
        if (ids.isEmpty()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                ids.forEach { id -> runCatching { ensureApi().delete(id) } }
            }
            val cur = _state.value.currentId
            if (cur != null && ids.contains(cur)) newChat()
            _state.update { it.copy(sessionSelection = false, selectedSessionIds = emptySet()) }
            refreshSessions(force = true)
        }
    }

    /* -------------------------- 会话内轮次多选 -------------------------- */

    fun startTurnSelection(turnKey: Long) {
        _state.update { it.copy(turnSelection = true, selectedTurnKeys = it.selectedTurnKeys + turnKey) }
    }

    fun toggleTurnSelection(turnKey: Long) {
        _state.update { s ->
            s.copy(
                selectedTurnKeys = if (turnKey in s.selectedTurnKeys) s.selectedTurnKeys - turnKey
                else s.selectedTurnKeys + turnKey
            )
        }
    }

    fun selectAllTurns(keys: List<Long>) {
        _state.update { it.copy(turnSelection = true, selectedTurnKeys = keys.toSet()) }
    }

    fun cancelTurnSelection() {
        _state.update { it.copy(turnSelection = false, selectedTurnKeys = emptySet()) }
    }

    /* ----------------------------- 生成分享 ----------------------------- */

    /** 会话级分享：每个选中会话一节，正文取 /history（limit=40，单会话失败只记一行）。 */
    fun shareSelectedSessions() {
        val ids = _state.value.selectedSessionIds
        if (ids.isEmpty()) {
            warn("还没有选中会话")
            return
        }
        val picked = _state.value.sessions.filter { it.id in ids }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val apiNow = ensureApi()
                    val sb = StringBuilder("# pi-hub 会话导出\n\n")
                    picked.forEach { s ->
                        sb.append("## ").append(s.title).append("\n")
                        sb.append("- 工作区: ").append(s.cwd.orEmpty().ifBlank { "（未记录）" }).append("\n")
                        sb.append("- 会话ID: ").append(s.id).append("\n")
                        sb.append("- 最近更新: ").append(s.updatedAt.orEmpty().ifBlank { "（未记录）" }).append("\n\n")
                        val hist = runCatching { apiNow.history(s.id, limit = 40) }
                        val msgs = hist.getOrNull()
                        if (msgs == null) {
                            val why = hist.exceptionOrNull()?.message ?: "未知错误"
                            sb.append("（读取失败：").append(why).append("）\n\n")
                        } else {
                            msgs.mapNotNull { shareLineFor(it) }.forEach { sb.append(it).append("\n\n") }
                        }
                    }
                    val text = sb.toString()
                    val file = writeShareMarkdown(getApplication<Application>().cacheDir, text)
                    file.absolutePath to text
                }
            }
            result.onSuccess { (path, text) ->
                _state.update { it.copy(sharePreview = text, sharePreviewPath = path) }
            }.onFailure { err ->
                warn("生成分享内容失败：${err.message ?: "未知错误"}")
            }
        }
    }

    /** 轮次级分享：按原顺序输出选中轮，保留 markdown 原文。 */
    fun shareSelectedTurns() {
        val keys = _state.value.selectedTurnKeys
        if (keys.isEmpty()) {
            warn("还没有选中轮次")
            return
        }
        publishTurnShare(keys)
    }

    /** 单轮分享（消息长按菜单「分享此轮」）：不改多选态，直接生成预览。 */
    fun shareTurn(turnKey: Long) = publishTurnShare(setOf(turnKey))

    private fun publishTurnShare(keys: Set<Long>) {
        val st = _state.value
        val title = st.currentTitle.ifBlank { "会话" }
        val text = buildTurnShareMarkdown(title, st.messages, keys)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = writeShareMarkdown(getApplication<Application>().cacheDir, text)
                    file.absolutePath
                }
            }
            result.onSuccess { path ->
                _state.update { it.copy(sharePreview = text, sharePreviewPath = path) }
            }.onFailure { err ->
                warn("生成分享内容失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun clearSharePreview() {
        _state.update { it.copy(sharePreview = null, sharePreviewPath = null) }
    }

    private fun warn(message: String) {
        _state.update { it.copy(warnBanner = message, warnLevel = BannerLevel.WARN) }
    }

    override fun onCleared() {
        // 退到后台/进程回收也要关掉阻塞中的 SSE，否则连接会跟着进程下次启动前一直挂着。
        stopSse()
        flushJob?.cancel()
        stopLeaseLoop()
        ttsEngine?.shutdown()
        super.onCleared()
    }

    private fun JSONObject.stringOrNull(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }

    private fun setLastAssistant(text: String? = null, reasoning: String? = null) {
        _state.update { s ->
            val idx = s.messages.indexOfLast { it.role == "assistant" }
            if (idx < 0) return@update s
            val old = s.messages[idx]
            s.copy(messages = s.messages.toMutableList().also {
                it[idx] = old.copy(
                    text = text?.takeIf { t -> t.isNotBlank() } ?: old.text,
                    reasoning = reasoning?.takeIf { t -> t.isNotBlank() } ?: old.reasoning,
                )
            })
        }
        // 草稿是流式气泡的显示真源：end 事件带来的全文也要同步进去，否则气泡会回退到增量前的样子。
        if (!text.isNullOrBlank() || !reasoning.isNullOrBlank()) {
            _draft.update { d ->
                d?.copy(
                    text = text?.takeIf { it.isNotBlank() } ?: d.text,
                    reasoning = reasoning?.takeIf { it.isNotBlank() } ?: d.reasoning,
                )
            }
        }
    }

    private companion object {
        /** 服务端每 15 s 一帧心跳；连续 75 s 没任何帧即判链路半开。 */
        const val FRAME_SILENCE_MS = 75_000L
        const val FRAME_CHECK_MS = 5_000L
        /** SSE 断开期间的租约续期间隔（服务端空闲回收 10 min）。 */
        const val LEASE_INTERVAL_MS = 30_000L
        /** 抽屉首屏只拉一页（服务端支持 limit/before 游标）。 */
        const val SESSIONS_PAGE = 50
        /** 打开会话时首屏只拉最近这么多条；更早的点「加载更早」再全量替换（P0-4 懒加载）。 */
        const val HISTORY_PAGE = 60
        /** “全量”拉取上限（导出/二级页需要）。 */
        const val FULL_SESSIONS_LIMIT = 1000
        /** 会话列表刷新节流：多个事件源短时间连着触发时，5 s 内只拉一次。 */
        const val SESSIONS_THROTTLE_MS = 5_000L
        /** 全量档下前台轮询的最小间隔（见 refreshSessions 的 quiet + full）。 */
        const val QUIET_FULL_MIN_MS = 60_000L
        /** 流式增量合批间隔（≈30 fps）：压低整屏重组频率，又不让文字看起来一顿一顿。 */
        const val DELTA_FLUSH_MS = 33L
        /** prompt 的本地兜底上界（与 Api.kt 的 7 min callTimeout 对齐，防 streaming 永久卡住）。 */
        const val PROMPT_TIMEOUT_MS = 7 * 60_000L
        /** 导出（export + 下载）的本地兜底：超时就复位 exporting 并报错，不再无限「正在导出…」。 */
        const val EXPORT_TIMEOUT_MS = 120_000L
        /** 路径联想输入防抖：连打时只发最后一次目录列举请求。 */
        const val PATH_LISTING_DEBOUNCE_MS = 250L
        /** 「编辑并发送」的 fork 本地兜底：超时就把文本放回草稿，不把编辑器永远挂着。 */
        const val EDIT_FORK_TIMEOUT_MS = 30_000L
    }
}

/** 「编辑并发送」不能做时的提示：无 entryId 的老会话 / 正在生成中。 */
internal const val EDIT_RESEND_NO_ENTRY_HINT = "这条消息不支持原地编辑（老会话没有 entryId）"
internal const val EDIT_RESEND_STREAMING_HINT = "正在生成中，先停止再编辑发送"

/**
 * r11 F1「编辑并发送」的三种去向：
 * [FORK] = 可以编辑（fork 成新分支后重发）；[NOT_SUPPORTED] = 只能给提示；[DISABLED] = 生成中禁用。
 */
internal enum class EditResendMode { FORK, NOT_SUPPORTED, DISABLED }

/** [needFork] = 这条编辑还没 fork 过（false = 已经在新分支上，直接发送）；[hint] 只在不能编辑时给。 */
internal data class EditResendPlan(
    val mode: EditResendMode,
    val needFork: Boolean,
    val hint: String? = null,
)

/**
 * 长按菜单/内联编辑器能不能走「fork 这条 entryId 再发送」：只对 user 消息且带 entryId 成立。
 * 生成中一律禁用（fork 会与正在跑的这轮抢同一个会话）；老会话的 live 消息没有 entryId，只能提示。
 */
internal fun editResendPlan(
    role: String?,
    entryId: String?,
    streaming: Boolean,
    forked: Boolean,
): EditResendPlan {
    if (streaming) return EditResendPlan(EditResendMode.DISABLED, needFork = false, hint = EDIT_RESEND_STREAMING_HINT)
    if (role != "user" || entryId.isNullOrBlank()) {
        return EditResendPlan(EditResendMode.NOT_SUPPORTED, needFork = false, hint = EDIT_RESEND_NO_ENTRY_HINT)
    }
    return EditResendPlan(EditResendMode.FORK, needFork = !forked)
}

private data class ConnectData(
    val sessions: List<SessionItem>,
    val sessionsTotal: Int,
    val sessionsTruncated: Boolean,
    val models: List<ModelInfo>,
    val thinking: ThinkingInfo?,
    /** `/v1/health` 的 `version`（「关于」段显示服务端版本）；旧服务端可能没有。 */
    val serverVersion: String? = null,
)

fun workspaceName(path: String): String {
    val clean = path.trimEnd('/')
    if (clean.isEmpty()) return "其他"
    return clean.substringAfterLast('/').ifBlank { clean }
}

/**
 * 侧边栏工作区排序（PLAN ui-r10 F3，纯函数，`WorkspaceOrderTest` 覆盖）。
 *
 * 候选 = 用户保存的工作区 ∪ 主机侧见过的 cwd（`knownCwds`/本页会话的 cwd）∪ [active]，
 * 全部按「组内最新会话的 updatedMs」全局降序（没有会话的组记 0，[sortedByDescending] 稳定排序
 * 所以同新鲜度的组保持候选顺序：已保存的在前）。[hidden] 是用户显式隐藏，任何来源都不再出现。
 */
internal fun orderWorkspaces(
    sessions: List<SessionItem>,
    saved: List<String>,
    knownCwds: List<String>,
    active: String,
    hidden: Set<String>,
): List<Workspace> {
    // 归一化后再比：`/w`、`/w/`、`/w/./` 是同一个工作区（F-1）。
    val hiddenNorm = hidden.map(::normalizeCwd).toSet()
    val savedNorm = saved.map(::normalizeCwd).filter { it.isNotBlank() }
    val knownNorm = knownCwds.map(::normalizeCwd).filter { it.isNotBlank() }
    val activeNorm = normalizeCwd(active)
    val sessionCwds = sessions.mapNotNull { s -> normalizeCwd(s.cwd).takeIf { it.isNotBlank() } }
    val latest = HashMap<String, Long>()
    fun note(path: String, ms: Long) {
        if (path.isBlank()) return
        val prev = latest[path]
        if (prev == null || ms > prev) latest[path] = ms
    }
    sessions.forEach { s ->
        val cwd = normalizeCwd(s.cwd).takeIf { it.isNotBlank() } ?: return@forEach
        note(cwd, s.updatedMs)
    }
    knownNorm.forEach { note(it, 0L) }
    note(activeNorm, 0L)
    val custom = savedNorm.toSet()
    val candidates = (savedNorm + knownNorm + sessionCwds + listOf(activeNorm))
        .filter { it.isNotBlank() }
        .distinct()
        .filterNot { it in hiddenNorm }
    return candidates.sortedByDescending { latest[it] ?: 0L }
        .map { Workspace(it, workspaceName(it), it in custom) }
}

/** 把消息按「轮」分组：每条 user 消息开启一轮，后续 assistant/tool 归入该轮；key 取该轮首条消息。 */
internal fun buildTurns(messages: List<ChatMessage>): List<Pair<Long, List<ChatMessage>>> {
    val turns = ArrayList<Pair<Long, MutableList<ChatMessage>>>()
    messages.forEach { msg ->
        if (msg.role == "user" || turns.isEmpty()) {
            turns += msg.key to mutableListOf(msg)
        } else {
            turns.last().second += msg
        }
    }
    return turns.map { (key, msgs) -> key to msgs.toList() }
}

/** 展示层条目：一条消息本身，或一整段可折叠的「过程」（思考 + 工具调用/输出）。 */
internal sealed interface DisplayItem {
    val key: Long

    data class Single(val msg: ChatMessage) : DisplayItem {
        override val key: Long get() = msg.key
    }

    data class Process(val group: ProcessGroup) : DisplayItem {
        override val key: Long get() = group.key
    }
}

/**
 * 一段中间过程（参考 paseo）：思考 + 中间工具调用/输出整段折叠成**一个**标签。
 * `key` 取组内首条消息的 key（LazyColumn 稳定 key）；`active` = 这段还在长（流式中且是列表尾部）。
 * 只影响展示：messages 本身一条不丢，分叉/分享/选择仍按原消息走。
 */
internal data class ProcessGroup(
    /** LazyColumn 稳定 key：**负数命名空间**（`-首条消息 key`），与 `DisplayItem.Single` 的正数消息 key
     * 不可能撞车——正文非空的 assistant 会同时出现在组里（只贡献思考）和组外（正文），两边 key 都取自它。 */
    val key: Long,
    val messages: List<ChatMessage>,
    val toolCount: Int,
    val reasoningCount: Int,
    val active: Boolean,
    /** 该组所属轮的 key（轮首条消息 key）：轮次多选/分享按轮走，不能拿组 key 去查。 */
    val turnKey: Long = 0L,
)

/**
 * 消息列表 → 展示条目（纯函数，单测在 `ProcessGroupTest`）。
 *
 * 判定：user / error / **正文非空的 assistant** 独立成条；其余（tool、toolResult、
 * 正文为空的 assistant）归入当前过程组。尾部的 assistant（正文还空着）一律独立成条：
 * 它代表正在写的回答（思考流式可见，与旧体验一致），后面挂上工具（不再是尾部）就折进过程组。
 */
internal fun buildDisplayItems(messages: List<ChatMessage>, streaming: Boolean): List<DisplayItem> {
    val out = ArrayList<DisplayItem>()
    val pending = ArrayList<ChatMessage>()
    val lastKey = messages.lastOrNull()?.key
    var turnKey = messages.firstOrNull()?.key ?: 0L

    fun flush() {
        if (pending.isEmpty()) return
        // assistant_start 刚建出来（正文与思考都还空）：此刻它就是「正在写的回答」，
        // 不成组，否则会先闪一个空的「过程」标签。
        if (pending.all { it.role == "assistant" && it.text.isBlank() && it.reasoning.isBlank() }) {
            pending.forEach { out += DisplayItem.Single(it) }
            pending.clear()
            return
        }
        out += DisplayItem.Process(
            ProcessGroup(
                key = -pending.first().key,
                messages = pending.toList(),
                toolCount = pending.count { it.role == "tool" },
                reasoningCount = pending.count { it.reasoning.isNotBlank() },
                active = streaming && pending.last().key == lastKey,
                turnKey = turnKey,
            )
        )
        pending.clear()
    }

    messages.forEach { msg ->
        if (msg.role == "user") turnKey = msg.key
        when {
            // 工具调用 / 工具输出：折叠进当前「过程」组
            msg.role == "tool" || msg.role == "toolResult" -> pending += msg
            // 正文还空着的 assistant（含正在写的尾条）：思考流式可见，仍折在组里
            msg.role == "assistant" && msg.text.isBlank() -> pending += msg
            // 正文非空但带思考（mobile-r12 F5「主选」）：**思考进组**，正文单独成条。
            // 这样组外不再出现第二个折叠头（原来是「过程组 + 紧随其后的思考块」两个同款头）。
            msg.role == "assistant" && msg.reasoning.isNotBlank() -> {
                pending += msg
                flush()
                out += DisplayItem.Single(msg)
            }
            else -> {
                flush()
                out += DisplayItem.Single(msg)
            }
        }
    }
    flush()
    return out
}

/** 过程组静态标题：`过程 · 思考 + 3 个工具`（没有思考/工具时只显示「过程」）。 */
internal fun processLabel(group: ProcessGroup): String {
    val parts = ArrayList<String>()
    if (group.reasoningCount > 0) parts += "思考"
    if (group.toolCount > 0) parts += "${group.toolCount} 个工具"
    return if (parts.isEmpty()) "过程" else "过程 · " + parts.joinToString(" + ")
}

/**
 * 运行中的实时标题：固定前缀 `过程 · `（与结束后的 `过程 · 思考 + N 个工具` 对齐，
 * 免得结束时首字符与行宽突然跳变）+ `运行 bash…` / `思考中…`。
 */
internal fun processRunningLabel(group: ProcessGroup): String {
    val running = group.messages.lastOrNull { it.role == "tool" && !it.toolDone }
    val tail = if (running != null) "运行 ${running.toolName?.takeIf { it.isNotBlank() } ?: "tool"}…" else "思考中…"
    return "过程 · $tail"
}

/** 分享内容里单条消息对应的 markdown 行；工具调用折叠成一行，其他角色跳过。 */
internal fun shareLineFor(msg: ChatMessage): String? = when (msg.role) {
    "user" -> msg.text.trim().takeIf { it.isNotBlank() }?.let { "**你**: $it" }
    "assistant" -> msg.text.trim().takeIf { it.isNotBlank() }?.let { "**pi**: $it" }
    "tool" -> "- 工具: " + (msg.toolName?.takeIf { it.isNotBlank() } ?: "tool")
    else -> null
}

/** 轮次级分享：`# <标题> 摘录` + 按原顺序输出选中轮的原文。 */
internal fun buildTurnShareMarkdown(
    title: String,
    messages: List<ChatMessage>,
    selectedTurns: Set<Long>,
): String {
    val sb = StringBuilder("# ").append(title).append(" 摘录\n\n")
    buildTurns(messages).forEach { (turnKey, msgs) ->
        if (turnKey in selectedTurns) {
            msgs.mapNotNull { shareLineFor(it) }.forEach { sb.append(it).append("\n\n") }
        }
    }
    return sb.toString()
}

/** 把分享正文写成 `cacheDir/share/pi-hub-<yyyyMMdd-HHmmss>.md`（FileProvider 已覆盖 share/）。 */
internal fun writeShareMarkdown(cacheDir: File, text: String): File {
    val dir = File(cacheDir, "share").apply { mkdirs() }
    val stamp = java.time.LocalDateTime.now()
        .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
    return File(dir, "pi-hub-$stamp.md").apply { writeText(text) }
}
