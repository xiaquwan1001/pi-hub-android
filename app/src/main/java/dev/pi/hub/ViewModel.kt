package dev.pi.hub

import android.app.Application
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.pi.hub.commitSessionOrder as applySessionOrderCommit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import org.json.JSONArray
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

/** sudo bridge 请求（`kind ∈ confirm|password`；绝不包含密码/答案）。timeoutMs 已归一为默认 120s。 */
data class BridgeRequest(
    val reqId: String,
    val kind: String,
    val command: String,
    val reason: String,
    val timeoutMs: Long,
    val receivedAt: Long,
)

/** 下载任务的状态机（下载面板/横幅据此显示进度、失败原因、可取消）。 */
enum class DownloadState { RUNNING, SAVED, FAILED, CANCELLED }

/**
 * 一次下载任务（PLAN file-download-r1 §2.3）：[bytes]/[total] 驱动进度（[total] = 0 表示服务端
 * 没给 `content-length`），[localPath] 是 cache 里的落盘文件（「用其他应用打开」与 SAF 写入都用它）。
 * [needsSaf] = API 26–28：cache 已就绪，等 UI 拉起 `ACTION_CREATE_DOCUMENT` 把 Uri 交回来。
 */
data class DownloadJob(
    val name: String,
    val path: String,
    val bytes: Long = 0L,
    val total: Long = 0L,
    val state: DownloadState = DownloadState.RUNNING,
    val error: String? = null,
    val localPath: String? = null,
    val savedUri: String? = null,
    val needsSaf: Boolean = false,
    val openWhenReady: Boolean = false,
)

/**
 * 下载面板的来源：聊天里的文件 chip（[ref]），或会话文件浏览里的一行（[entry]）。
 * [entry] 非空时「保存/打开」走 [AppViewModel.downloadEntry]（它知道 `list.root + rel` 怎么拼）。
 */
data class FileSheetTarget(val ref: FileRef, val entry: FileEntry? = null)

/** 流式中的正文草稿：只在独立 flow 里更新，不进 UiState，避免每个 delta 触发整屏重组。 */
data class StreamDraft(val key: Long, val text: String, val reasoning: String)

/**
 * 行内编辑 / 回滚编辑的预填态（client-audit P0 draftEdits）：由 [AppViewModel] 按 recordKey
 * 从 `prefs.draftEdits` 恢复（fresh/stale-source 预填草稿，其余按源消息原文）；编辑器输入回写
 * 同一个 draftEdits 表（独立 20 条配额，不碰 composer 草稿）。
 */
data class EditDraftUi(
    val kind: String,
    val targetId: String,
    val text: String,
    val attachments: List<MessageAttachment> = emptyList(),
    val status: String = "missing",
    val sourceHash: String = "",
    /** 恢复提示的 i18n key（draft.restored / draft.staleSource）；null = 不挂横幅。 */
    val notice: String? = null,
)

/**
 * 一次 SSE 订阅的归属对象（A2-P0-1）：帧时间戳、增量缓冲、当前 Call 都挂在它上面。
 * 旧连接被 [AppViewModel.stopSse] 取消后，它的迟到帧既读不到新连接的缓冲，也刷新不了新连接的判死计时。
 */
private class SseSession(val id: String) {
    @Volatile
    var lastFrameAt: Long = 0L

    @Volatile
    var call: Call? = null

    /** gap 帧只触发一次全量重拉（同一连接可能连续收到多帧 gap）。 */
    val gapReload = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * 服务端 `closed` 帧的 reason（null = 本次订阅没收到过）。收到后这一轮订阅不再重连：
     * 收尾动作在 `startSse` 的「同一次流结束」分支里统一收束（PLAN dispatch-r7 §2.2）。
     */
    @Volatile
    var closedReason: String? = null

    val lock = Any()
    val pendingText = StringBuilder()
    val pendingThinking = StringBuilder()

    /** 缓冲里的增量属于哪条消息（`turnIndex/messageIndex`）：flush 补占位时用同一把身份键（P1）。 */
    var pendingTurnIndex: Int? = null
    var pendingMessageIndex: Int? = null

    /** 首连 `live` 边界之前的回放帧（seq + data）：在边界处一次性消费后清空（锁同 [lock]）。 */
    val replayFrames = ArrayList<Pair<Long, JSONObject>>()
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
 * [lastCheckMs] 记录**最近一次检查**（成功或失败都算，§2.7 P1-6）：以前只有成功才推进，
 * 于是断网时每次进设置页都重查一次；现在失败也按频率退避，「最近检查」= 上一次真发过请求的时刻。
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

/** 「已更新到 vX，改了什么」的一次性提示（§2.7 P1-6）：items = 本机 CHANGELOG 该版本的前几条。 */
data class VersionNotice(val version: String, val items: List<String> = emptyList())

data class UiState(
    val configured: Boolean = false,
    val checking: Boolean = false,
    val serverOk: Boolean = false,
    val sessions: List<SessionItem> = emptyList(),
    /**
     * 抽屉会话列表的**稳定排序**（PLAN session-order-r1 §1.1）：两次提交之间只查 [SessionOrderState.ids]，
     * 不再按实时 `updatedAt` 排，避免多工作区交替活跃时列表每次刷新都跳位。
     */
    val sessionOrder: SessionOrderState = SessionOrderState(),
    /** 最近活跃（recent 档）提交式状态：只有绿色正式汇报出现/更新才改顺序（RecentReport.kt）。 */
    val recentReport: RecentReportState = RecentReportState(),
    /**
     * 固定会话 id（有序：顺序 = 组内置顶顺序，PLAN pin-reorder-r1 §1.1）；与 [sessionOrder] 正交，
     * 固定项只在**所属工作区组内**提到前面。
     */
    val pinnedSessions: List<String> = emptyList(),
    /** 固定工作区 canonical path（有序：顺序 = 置顶区的展示顺序）。 */
    val pinnedWorkspaces: List<String> = emptyList(),
    /** 工作区自定义分组（workspace-groups-r1，X19）：本地偏好，对齐 web `pihub.workspaceGroups`。 */
    val workspaceGroups: List<WorkspaceGroupEntry> = emptyList(),
    /**
     * 抽屉工作区排序档（ui-r18 T3）：最近活跃 / 客户端交互 / 工作区体积。
     * 持久化在 prefs `drawerSortMode`；解析回落口径见 [workspaceSortModeOf]。
     */
    val workspaceSortMode: WorkspaceSortMode = WorkspaceSortMode.INTERACTION,
    /**
     * 刚由 SSE `session_added` 插入的会话（id → 本地毫秒）：抽屉给它们打 30 s 的 `new` 徐标
     * （PLAN r6-compat §3.2）。过期只靠时间戳判断，不额外发状态更新。
     */
    val recentlyAdded: Map<String, Long> = emptyMap(),
    val sessionsLoading: Boolean = false,
    /** 服务端给出的全局会话数（`/v1/sessions.total`）；旧服务端 = 当前已载入条数。 */
    val sessionsTotal: Int = 0,
    /** false = 抽屉只拉了首屏一页（50 条）；打开二级页/长按分享时补拉全量。 */
    val sessionsFull: Boolean = false,
    /**
     * 每个工作区组的组内会话分页状态（dispatch-r11 A1）：key = canonical workspace path。
     * 组内「加载更早会话」走 `GET /v1/sessions?cwd=&before=&hide_empty=1` 增量合并；
     * 缺项 = 还没翻过（UI 按服务端该组总数决定是否显示入口）。
     */
    val groupPages: Map<String, GroupPage> = emptyMap(),
    val currentId: String? = null,
    val currentTitle: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val streaming: Boolean = false,
    /**
     * 服务端回显了「用户自己发的一条」（含执行中的插队 steer）：每来一条 +1。
     *
     * r12 U-2：界面据此把列表拍回底部。插队那条**没有乐观气泡**（要靠回显），回显追加进
     * `messages` 时 LazyColumn 会锚住原来那条（reverseLayout 下新条目落在视口外），
     * 用户就以为「我发的话没了」。只在用户自己发消息的路径上递增，所以无条件贴底不算越权。
     */
    val userEchoTick: Int = 0,
    /** 执行中发送方式（r11 契约 B）：`steer` = 立即插队（默认），`followUp` = 等这轮说完；落盘在 [Prefs]。 */
    val streamingSendMode: String = STREAMING_SEND_STEER,
    val statusText: String? = null,
    val error: String? = null,
    val loadingHistory: Boolean = false,
    /** 首屏只拉了最近 HISTORY_PAGE 条，还有更早的没载入（往上翻/点按钮再拉一页）。 */
    val historyTruncated: Boolean = false,
    val loadingMoreHistory: Boolean = false,
    /** 正在拉「全部历史」做一键回到最早（`/history?limit=0`）：UI 的相关入口转圈并防重。 */
    val loadingOldest: Boolean = false,
    /**
     * 「回到最早」因超门（[FULL_MAX_ENTRIES] / [FULL_CACHE_MAX_BYTES]）被拒过的说明（内存负缓存的回显，
     * history-reach-r1 A1 复核 P2c）：非空 ⇒ UI 把入口置灰并给出原因，再点也不发 `?limit=0`。
     */
    val oldestOverGateNote: String? = null,
    /**
     * 「回到最早」已落地：每成功一次 +1。MessageList 按它做一次性滚到最旧一条
     * （滚动位置不归 ViewModel 管：listState 只在展示层）。
     */
    val scrollToOldestTick: Int = 0,
    /** 当前列表来自本地缓存（还没等网络回来）：界面上不转圈，只标一行「本地缓存」。 */
    val historyFromCache: Boolean = false,
    /**
     * 「压缩前历史」只读视图（dispatch-r8 A2）：非 null = 对话框开着。打开时拉**一次**
     * `GET /v1/sessions/:id/entries`，之后只在用户点「加载后续条目」时用 `nextSince` 续一页。
     * **没有**轮询/定时器，也不碰主聊天的窗口、刻度与滚动位置。
     */
    val sessionEntries: SessionEntriesView? = null,
    /**
     * 「回退到任意点位」选择器（rewind-any-point-r1 N6）：非 null = 弹层开着。
     * 打开时拉一次 `GET /v1/sessions/:id/entries`，可回退点由 `RewindPoints.kt#rewindPointsFromEntries` 现算。
     */
    val rewindPicker: RewindPickerState? = null,
    /** 回退二次确认弹层（长按「回退到此处」/ 选择器点选共用）：非 null 就弹确认。 */
    val rewindConfirm: RewindConfirmState? = null,
    /** 会话历史本地缓存开关 + 保留天数（0 = 不自动清理）。 */
    val cacheEnabled: Boolean = true,
    val cacheRetentionDays: Int = 7,
    /** 定期清理会话未读的间隔天数（0 = 不自动清理；只认 0/1/7/30）。 */
    val unreadClearDays: Int = 0,
    /** 缓存用量（设置页展示与「立即清理」后刷新）：**只含当前激活主机**的分目录（G8）。 */
    val cacheStats: CacheStats = CacheStats(),
    val thinkingLevel: String = "medium",
    val thinkingLevels: List<String> = listOf("off", "low", "medium", "high"),
    val models: List<ModelInfo> = emptyList(),
    /** 当前会话自己的模型别名（`provider/id`）；底栏展示走 [currentModel]。 */
    val sessionModel: String? = null,
    /** 还没会话时选的「开新会话就生效」的模型（PLAN r13 C3）；建会话成功后清空。 */
    val pendingModel: String = "",
    val workspaces: List<Workspace> = emptyList(),
    /**
     * `/v1/workspaces` 的服务端工作区汇总（会话数 / live / 最后使用）。
     * 老服务端没这个路由 ⇒ 空表，UI 退化成「只有本地见过的工作区」（与升级前一致）。
     */
    val serverWorkspaces: List<ServerWorkspace> = emptyList(),
    /**
     * 本机 `/v1/workspaces` 是否真回过 200（dispatch-r11 H1）：404 / 断网 / 刷新失败一律 false。
     * 只给 `orderWorkspaces` 的反向校验当「可信证据面」守卫用 —— false 时一份都不裁
     * （老服务端上按空表裁会把用户的工作区全删掉）。切主机时归零（`HostSwitch.kt`）。
     */
    val serverWorkspacesSupported: Boolean = false,
    /** `/v1/health.capabilities`（E7 能力协商）：旧服务端缺字段 ⇒ 空集；Known=false 表示「未知」（缺字段/未握手）。 */
    val serverCapabilities: Set<String> = emptySet(),
    /** `/v1/health.capabilities` 是否真被服务端声明（`capabilities` 数组字段在场）；能力门的未知态判据。 */
    val serverCapabilitiesKnown: Boolean = false,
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
    /** 主题模式（§2.7 P0-2）：[THEME_MODE_SYSTEM] / LIGHT / DARK；AppRoot 据此决定 PiTheme(dark=...)。 */
    val themeMode: String = THEME_MODE_SYSTEM,
    /** 语言档位（i18n-r1）：[LOCALE_MODE_FOLLOW] / ZH_CN / EN；AppRoot 据此 provides LocalStrings。 */
    val localeMode: String = LOCALE_MODE_FOLLOW,
    /** 最近使用过的 cwd（主界面「工作目录」下拉，最近使用倒序）。 */
    val recentCwds: List<String> = emptyList(),
    /** 主机 home（服务端列举响应里的 `home`，或从已知绝对路径认出的 `/home/<user>`）；路径 `~` 缩写用。 */
    val home: String? = null,
    /** 路径输入框联想状态（`/v1/workspace?path=&list=1`）；不支持/失败 ⇒ unsupported。 */
    val pathListing: PathListing = PathListing(),
    /** `/v1/plugins` 的结果（null = 没拉/失败）；三段：主机已安装 / hub 已加载 / 客户端接入点。 */
    val plugins: PluginsInfo? = null,
    val pluginsError: String? = null,
    /** 插件列表与插件管理归属哪台主机（null = 没拉过）；回调写状态前比对，防串台。 */
    val pluginsHostId: String? = null,
    val pluginsLoading: Boolean = false,
    /** 插件搜索结果（`GET /v1/plugins/search`）与搜索态。 */
    val pluginSearchResults: List<PluginSearchResult> = emptyList(),
    val pluginSearchLoading: Boolean = false,
    val pluginSearchError: String? = null,
    /** 插件安装/删除的在途态与结果提示（单飞：忙时 UI 禁用按钮）。 */
    val pluginActionBusy: Boolean = false,
    val pluginActionNotice: String? = null,
    val pluginActionError: String? = null,
    /**
     * 输入区待发附件，**按草稿键隔离**（ui-r16 R6）：键与草稿同源（[draftKeyOf]），切会话/切主机
     * 跟着换一份，新会话窗口按工作区共享。这张表是唯一真源（读写走 [attachmentsFor] /
     * [withAttachments] / [dropAttachmentsKey]）。
     */
    val attachmentsByKey: Map<String, List<PendingAttachment>> = emptyMap(),
    /**
     * [attachmentsByKey] 里「当前草稿键」那一条的视图，只给 Compose 读：每次改了键或附件表的
     * `_state.update` 都要同步（`AttachmentState` 三个扩展函数负责），不手写赋值。
     */
    val attachments: List<PendingAttachment> = emptyList(),
    /**
     * 本会话排队中的消息（ui-r17 T4）：`queue` 事件（`{steering,followUp}`）的唯一落地处。
     * 切会话/新会话必须清空（别的会话的队列不能画到当前会话上）。
     */
    val queueSteering: List<String> = emptyList(),
    val queueFollowUp: List<String> = emptyList(),
    /**
     * queue-reorder-r1 Stage 3：`queue` 帧 / 队列回包里的只增字段 `items`（null = 旧服务端没有 ⇒
     * 隐藏排序/切 kind 控件、不弹丢失面警告，走旧行为）。`index` 是该 kind 内下标。
     */
    val queueItems: List<QueueItem>? = null,
    /** 队列版本（只增字段 `version`；旧帧缺省 0 且不参与合并）。 */
    val queueVersion: Int = 0,
    /** 改序/切 kind 单飞在途（UI 禁用按钮与撤回/编辑，对齐 web P2-2）。 */
    val queueMoveBusy: Boolean = false,
    /** 首次改序/切 kind 的丢失面确认挂起（非 null ⇒ 弹确认对话框；确认/取消后清空）。 */
    val queueReorderConfirm: QueueMovePlan? = null,
    val speakingKey: Long? = null,
    val showSettings: Boolean = false,
    /** 设置首页的六类里被点开的那一类（null = 首页本身）；取值见 Settings.kt 的 SETTINGS_SECTION_*。 */
    val settingsSection: String? = null,
    /** 非空 = 正在看这台主机的详情（设置第三层）；null = 「连接与配对」的主机列表页。 */
    val settingsHostId: String? = null,
    /** 主机详情页的数据（**不含令牌**：令牌由详情页按需读 [Prefs.hostTokenOf]，不进 UiState）。 */
    val hostDetail: HostDetailState? = null,
    /** 主机列表的配对徽标：hostId → pairedAt（缺 / 0 = 未配对）。 */
    val hostPairedAt: Map<String, Long> = emptyMap(),
    /** 当前 [adminStatus] / [adminProgress] 属于哪台主机（null = 没拉过 / 没在跑）；拦串台用。 */
    val adminForHost: String? = null,
    /** 模型与网关配置（client-pi-config-r1）归属哪台主机（null = 没拉过）；回调写状态前比对，防串台。 */
    val piConfigHostId: String? = null,
    /** 这台主机的脱敏摘要 + rev（不含任何 key 明文；key 输入只在组合期本地状态里）。 */
    val piConfig: PiConfigView? = null,
    val piConfigLoading: Boolean = false,
    val piConfigSaving: Boolean = false,
    val piConfigError: String? = null,
    /** 403 = 非 operator：UI 只显示授权引导，不显示编辑控件。 */
    val piConfigForbidden: Boolean = false,
    val piConfigNotice: String? = null,
    val piConfigNoticeError: Boolean = false,
    /** 保存成功一次 +1：详情页据此清空本地 key 输入框。 */
    val piConfigSavedTick: Int = 0,
    /** 「关于」是设置页的二级页：showAbout 压栈在 showSettings 之上，关掉要回设置页而不是聊天页。 */
    val showAbout: Boolean = false,
    /** 「使用教程」与「关于」同级：同样是设置页的二级页，关掉回设置页。 */
    val showTutorial: Boolean = false,
    val baseUrl: String = "",
    /** 主机档案（r13 C4）：名称 / 地址 / 默认目录；凭据按主机分开存。 */
    val hosts: List<HostProfile> = emptyList(),
    /** 当前激活主机的 id（空串 = 一台都没有 ⇒ 首次连接页）。 */
    val activeHostId: String = "",
    /** 多地址（F1）：已保存的地址（含生效地址，首个地址之外的都靠「添加」进来）。 */
    val hostAddresses: List<String> = emptyList(),
    /** 默认端口：像改 IP 一样能单独配（http 地址没写端口就用它；https 的 443 不动）。 */
    val defaultPort: String = "6768",
    /** 激活主机的最近一次测速结果（F1/R7）：等于 [probesByHost] 里当前主机的表，空 = 还没测过。 */
    val addressProbes: List<AddressProbe> = emptyList(),
    /**
     * R7：按 `(hostId, address)` 保存的测速结果（hostId → 按规范化地址合并后的结果表）。
     * 唯一真源：详情页、切地址、刷新/重进都读它，不再让 `hostDetail.probes` 与 `addressProbes` 各存一份旧值。
     */
    val probesByHost: Map<String, List<AddressProbe>> = emptyMap(),
    val probingAddresses: Boolean = false,
    /** 自动选最快地址（F1）；关掉后只在当前地址不可达时回退。 */
    val autoAddress: Boolean = true,
    /**
     * 「智能推荐连接地址」（§2.7）：`/v1/reach` 候选 + 手机侧实测经 [recommendAddresses] 排序后的结果。
     * null = 还没请求过；空表 = 请求成功但没有候选。
     */
    val reachSuggestions: List<AddressSuggestion>? = null,
    val reachLoading: Boolean = false,
    val reachError: String? = null,
    /** 服务端的一句话建议（只监听回环时告诉用户走 USB/Tailscale），与建议地址一起展示。 */
    val reachNextStep: String? = null,
    /** 服务端实际监听在哪（`/v1/reach.listen`）；null = 旧服务端 / 还没拉过。 */
    val reachListen: ListenState? = null,
    /** B-23 首运引导：最近一次 `/v1/reach` 结果（`firstRun` 决定要不要弹；null = 还没拉到）。 */
    val firstRunReach: ReachInfo? = null,
    /** B-23 首运引导是否已被用户关闭（prefs 落盘；关闭后不再弹）。 */
    val firstRunDismissed: Boolean = false,
    /**
     * 推荐地址**自动填进**「添加地址」输入框（§2.7）：只填不落盘、不自动切换，用户可改可清。
     */
    val addressPrefill: String = "",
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
    /** sudo bridge 请求队列（独立于扩展 UI 对话框）：first 是当前显示的那条，resolved/到点自动摘除。 */
    val bridgeRequests: List<BridgeRequest> = emptyList(),
    /** 一次性提示（如「该请求已过期」），几秒后自动消失。 */
    val uiNotice: String? = null,
    /**
     * 输入区常驻的只读提示（peek-mode-r1，文案见 [peekState]）：「未运行 · 发送即启动」/
     * 「桌面正在写 · 实时跟随（只读）」/「只读（另一处打开）· 发送即接管」。空串 = 不挂提示（会话自己就是写者）。
     */
    val peekNote: String = "",
    /**
     * 当前会话的 attach relay 快照（`GET /v1/sessions/:id` 的 `session.relay`）：
     * `attachRewindAvailable = !live && 桌面 owner attach && relay.connected && ops 含 "rewind"`。
     * 流式回退/编辑时据此跳过客户端前置 `/abort`（owner handler 自己 abort+waitIdle）；
     * 切会话/新会话/切主机/接管时清零（old server 缺字段即 false，保持既有只读/409 文案）。
     */
    val attachRelayConnected: Boolean = false,
    val attachRelayOps: List<String> = emptyList(),
    val attachRewindAvailable: Boolean = false,
    /**
     * 当前会话的子代理清单（dispatch-r2 lane A1）：`GET /v1/subagents?...&agents=1` 的 `agents[]`
     * 解析结果，切会话/切主机/新会话都清空。面板行与徽标读的同一份。
     */
    val subagentRuns: List<SubagentRun> = emptyList(),
    /** 子代理徽标文案（`子代理 N 个（在跑 k）`，空串 = 不挂）；只由 [subagentBadgeText] 产出。 */
    val subagentBadge: String = "",
    /**
     * `/v1/subagents` 同一份快照里的 `caps[]`（dispatch-r6 lane A2）：含 `subagent-steer` 才允许插话。
     * 旧服务端缺字段 ⇒ 空表（入口 disabled）；收到 `409 server_no_steer` 就清空（入口退回 disabled）。
     */
    val subagentCaps: List<String> = emptyList(),
    /** 子代理列表面板（全屏覆盖层）是否打开。 */
    val subagentListOpen: Boolean = false,
    /** 打开着的子代理**只读**会话页（null = 没开）；与主聊天 `messages`/`marks` 完全隔离。 */
    val subagentView: SubagentChildView? = null,
    /** 点了折叠的 user 条目键（`entryId ?: 消息 key`，见 [collapseKeyOf]）；切会话/新建清空。 */
    val collapsedUserKeys: Set<String> = emptySet(),
    /** 本地已读时间戳（会话 id → epoch millis）：抽屉三态图标的「完成未读」绿点据此判定。 */
    val readAt: Map<String, Long> = emptyMap(),
    /**
     * 「收起全部过程」的会话 id 集合（意图 I-4，protocol-ui-unify-r1 C-U1）：prefs 键 [PROCESS_FOLDED_KEY]，
     * 坏值由 [parseProcessFolded] 吃掉（只能算「没收起过」）。按会话记，切会话自动换。
     */
    val processFoldedSessions: Set<String> = emptySet(),
    /** 每次切换 I-4 偏好 +1：MessageList 按它做一次性重算 + 回锚（与 scrollToOldestTick 同口径）。 */
    val processFoldTick: Int = 0,
    /** 停止时从队列拿回来、待塞回输入框的文本。 */
    val draftRestore: String? = null,
    /** 长按「编辑并发送」进入内联编辑态的那条消息 key（null = 没有在编辑；同一时刻只允许一条）。 */
    val editingMessageKey: Long? = null,
    /** 当前 message-edit 行内编辑的草稿预填（含 targetId=entryId 与恢复态）；null = 不在编辑。 */
    val editDraft: EditDraftUi? = null,
    /** 当前 rewind-edit 回滚重编的草稿预填；null = 无。 */
    val rewindEditDraft: EditDraftUi? = null,
    /**
     * 「更早一页」成功插到列表前面的次数（只增不减）。MessageList 用它当触发点恢复滚动锚点：
     * 全量重拉（[reloadAllHistory]，key 会重排）不算一页，不参与锚点恢复。
     */
    val olderPagesLoaded: Int = 0,
    /**
     * 会话**全局**检查点（`GET /v1/sessions/:id/marks`，PLAN r5 §0.1）：右侧进度条刻度的唯一真源，
     * 与客户端已加载多少页无关。空 = 老 hub / 还没拉到 ⇒ 进度条降级到已加载区刻度（轨道顶端超小点）。
     */
    val marks: List<ChatMark> = emptyList(),
    /** 服务端只给了扫描窗口内的刻度（超大会话）：进度条标注「旧刻度缺失」。 */
    val marksTruncated: Boolean = false,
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
    /** [pairingState] 属于哪台主机（null = 首连页/没发起过）；详情页只渲染自己那台的配对反馈。 */
    val pairingForHost: String? = null,
    val deviceId: String = "",
    val deviceName: String = "",
    /** 配对完成时刻（epoch millis；0 = 未配对）。 */
    val pairedAt: Long = 0L,
    /** 「关于」段：版本号 + 自动检查更新（C6）。 */
    val appInfo: AppInfo = AppInfo(),
    /** 本机 CHANGELOG 里**当前版本**那段（assets 解析一次；null = 没找到/没读到）。 */
    val versionNotes: ChangelogEntry? = null,
    /** 版本变化后的一次性提示（§2.7）：消费后置 null，之后不再弹。 */
    val versionNotice: VersionNotice? = null,
    /** 服务端远程更新成功后的弹窗数据（R2）：版本 + 服务端 changelog；null = 不显示。 */
    val serverUpdateNotice: ServerUpdateNotice? = null,
    /** `/v1/admin/status`（§2.3）；null = 还没拉过 / 旧服务端（原因看 [adminError]）。 */
    val adminStatus: AdminStatus? = null,
    val adminLoading: Boolean = false,
    val adminError: String? = null,
    /** 重启/更新轮询的一行进度（null = 没有在跑）。 */
    val adminProgress: String? = null,
    /** 重启/更新的**终态**提示（成功/失败都留一行，不带转圈；null = 还没有结果）。 */
    val adminNotice: String? = null,
    /** [adminNotice] 是不是失败（决定提示语气）。 */
    val adminNoticeError: Boolean = false,
    /**
     * 活跃数量控制通道（dispatch-r12 U2）：设置页「活跃会话」段的全部数据（按 hostId 隔离，
     * 旧服务端 404 ⇒ settings 为 null + error，UI 降级隐藏不崩）。
     */
    val activeSettings: ActiveSettingsState = ActiveSettingsState(),
    /** 正在/最近一次的下载任务（PLAN file-download-r1 §2.3；null = 这一轮没下过东西）。 */
    val downloadJob: DownloadJob? = null,
    /** 会话菜单「文件」打开的浏览面板是否在场。 */
    val showFileBrowser: Boolean = false,
    /** 浏览面板当前目录的一层列举（null = 还在拉/没拉成）。 */
    val fileList: FileList? = null,
    val fileListLoading: Boolean = false,
    val fileListError: String? = null,
    /** 浏览根：null = 当前会话 cwd，"uploads" = 上传目录。 */
    val fileBrowserRoot: String? = null,
    /** 下载面板当前指向的文件（null = 没开）。 */
    val fileSheet: FileSheetTarget? = null,
) {
    /**
     * 底栏模型按钮要显示的模型：有会话 = 该会话的模型；还没会话 = 回显 [pendingModel]（空则空）。
     * 这样「无会话时切模型」不会因为 currentId 为空而看着什么都没发生。
     * 派生属性，不进主构造 / `copy()`（PLAN r13 C3）。
     */
    val currentModel: String?
        get() = if (currentId == null) pendingModel.ifBlank { null } else sessionModel
}

/**
 * 主机详情页（设置第三层）的数据快照（PLAN host-settings-r1 §2.2）。
 *
 * **不带任何令牌**（PLAN §5）：主令牌/设备令牌只在详情页本地 state 里按需读一次
 * （[Prefs.hostTokenOf] / [Prefs.hostDeviceTokenOf]），不进 UiState ⇒ 不会被日志/复制/骰子带走。
 */
data class HostDetailState(
    val hostId: String,
    val label: String,
    val baseUrl: String,
    val cwd: String,
    val addresses: List<String>,
    val probes: List<AddressProbe> = emptyList(),
    val probing: Boolean = false,
    val pairedAt: Long = 0L,
    val deviceId: String = "",
    val deviceName: String = "",
    val isActive: Boolean = false,
    /** 这台主机已存的 TLS 证书指纹（`AB:CD:…`，PLAN tls-pinning-r1 §2）；空 = 不 pin / 还没填。 */
    val tlsFingerprint: String = "",
)

/**
 * 活跃数量控制通道的快照（dispatch-r12 U2）：`GET/POST /v1/settings` + `GET /v1/sessions?live=1`。
 * 每次请求都绑 [hostId]，UI 只渲染 `hostId == 当前设置主机` 的那一份（防多主机串台）。
 */
data class ActiveSettingsState(
    val hostId: String = "",
    val settings: HubSettings? = null,
    val liveSessions: List<SessionItem> = emptyList(),
    val loading: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val liveError: String? = null,
)

/** B-23 首运引导已关闭标记（与 [Prefs] 同一份 `pi-hub` 文件）：置 true 后不再弹（R-6）。 */
private const val FIRST_RUN_DISMISSED_KEY = "firstRunDismissed"

/**
 * 切主机时要写进 [UiState] 的「按主机持久化」快照（R6）：全部来自 `Prefs` 的 scoped 键
 * （唯一落点 `HostPrefs.kt`）。切主机时整份重读，本地记忆/置顶/分组/已读不再跨主机串。
 */
private data class HostScopeSnapshot(
    val recentCwds: List<String>,
    val activeCwd: String,
    val pinnedSessions: List<String>,
    val pinnedWorkspaces: List<String>,
    val workspaceGroups: List<WorkspaceGroupEntry>,
    val collapsedWorkspaces: Set<String>,
    val readAt: Map<String, Long>,
    val processFoldedSessions: Set<String>,
    val pendingModel: String,
) {
    companion object {
        fun read(prefs: Prefs): HostScopeSnapshot = HostScopeSnapshot(
            recentCwds = prefs.recentCwds,
            activeCwd = prefs.activeCwd,
            pinnedSessions = prefs.pinnedSessions,
            pinnedWorkspaces = prefs.pinnedWorkspaces,
            workspaceGroups = prefs.workspaceGroups,
            collapsedWorkspaces = prefs.collapsedWorkspaces,
            readAt = prefs.readAt,
            processFoldedSessions = prefs.processFolded,
            pendingModel = prefs.pendingModel,
        )
    }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    /**
     * 只给**全局**键用的裸 prefs 句柄（B-23 首运引导 `firstRunDismissed`）。I-4 的
     * `processFolded` 已按主机分域（R6），读写一律走 [Prefs.processFolded]（落点是 `HostPrefs.kt`）。
     */
    private val foldPrefs = app.getSharedPreferences("pi-hub", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        UiState(
            configured = prefs.hasConfig() || prefs.hosts.isNotEmpty(),
            baseUrl = prefs.baseUrl,
            token = prefs.token,
            cwd = prefs.cwd,
            pendingModel = prefs.pendingModel,
            hosts = prefs.hosts,
            activeHostId = prefs.activeHost,
            autoRead = prefs.autoRead,
            collapsedWorkspaces = prefs.collapsedWorkspaces,
            pinnedSessions = prefs.pinnedSessions,
            pinnedWorkspaces = prefs.pinnedWorkspaces,
            workspaceGroups = prefs.workspaceGroups,
            workspaceSortMode = workspaceSortModeOf(prefs.drawerSortMode),
            fontScale = prefs.fontScale,
            fontScaleManual = prefs.fontScaleManual,
            themeMode = prefs.themeMode,
            localeMode = prefs.localeMode,
            streamingSendMode = prefs.streamingSendMode,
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
            versionNotes = initialVersionNotes(),
            versionNotice = initialVersionNotice(),
            cacheEnabled = prefs.cacheSessions,
            cacheRetentionDays = prefs.cacheRetentionDays,
            unreadClearDays = prefs.unreadClearDays,
            readAt = prefs.readAt,
            processFoldedSessions = prefs.processFolded,
            firstRunDismissed = foldPrefs.getBoolean(FIRST_RUN_DISMISSED_KEY, false),
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()
    /** 稳定排序的镜像流（[UiState.sessionOrder] 的便捷读法，供非 composition 调用点用）。 */
    val orderSessions: StateFlow<SessionOrderState> = _state
        .map { it.sessionOrder }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SessionOrderState())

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
    /**
     * 全局事件流（`GET /v1/events`，dispatch-r13 A-LIVE）：与当前会话 SSE（[sseJob]）**各一条**，
     * 不依附 peek.follow / 当前会话，只吃 `live_sessions`/`session_live`/`session_added`/`session_deleted`。
     */
    private var globalSseJob: Job? = null
    /** 全局流正在读的 Call（判死/切主机时要主动 cancel，与 [SseSession.call] 同口径）。 */
    @Volatile
    private var globalSseCall: Call? = null
    /** 全局流最后一次收到帧的时刻（心跳判死用，服务端 15 s 一帧 ping）。 */
    @Volatile
    private var globalSseLastFrameAt: Long = 0L
    /** 全局流归属的主机世代（-1 = 无连接）：切主机/退出后旧流的迟到帧与重连一律作废。 */
    private var globalSseEpoch = -1
    /** 全局流 live 边界帧的 sessionsDigest 基线（E4）：摘要变化或重连后重拉会话列表。 */
    private var globalSessionsDigest: String? = null
    /** 是否已见过一次全局 live 边界（首个边界只记基线；之后即视为重连）。 */
    private var globalBoundarySeen = false
    /** E9 幂等尝试（建会话 clientRequestId / prompt clientMessageId）：失败重试复用、成功后清除。 */
    private var sessionCreateAttempt: IdempotencyAttempt? = null
    private var promptIdempotencyAttempt: IdempotencyAttempt? = null
    /** 联想请求代次（连打输入框时只应用最后一次的结果）。 */
    private var pathListingSeq = 0
    private var pathListingJob: Job? = null
    private var leaseJob: Job? = null
    /** 子代理只读会话页的 2 s 轮询（关层/父会话换了/run 跑完就 cancel）；**不是** SSE 那条 Job。 */
    private var subagentPollJob: Job? = null
    /** 只读页正文的世代号（dispatch-r4 lane A3）：打开/切换/关闭都 +1，旧回包晚到一律丢。 */
    private var subagentViewToken = 0L
    /** claim 请求在途时保存的 Job（防连点）；`null` = 当前没有配对请求。 */
    private var pairingJob: Job? = null
    private var sseReady = CompletableDeferred<Unit>()
    /** 消息 key 的唯一来源：SSE 回调在 IO 线程、send() 在主线程，必须原子取号（A2-P0-2）。 */
    private val nextKey = java.util.concurrent.atomic.AtomicLong(1L)
    private var lastSeq = 0L
    /**
     * 上次 live 帧的 `epoch`（契约 C-CONN §2 的 seq 命名空间，见 [planEpochReset]）。
     * 与 [lastSeq] **同寿命**：不挂在 [SseSession] 上——重连会重建 SseSession，而同一个 epoch 的重连
     * 不能反复把游标归零（否则每连接一次就把窗口重放一遍）。
     */
    private var liveEpoch: String? = null
    /**
     * 主机世代号（r13 复核 P2-10）：切/删/改激活主机时自增；[connect] / [refreshSessions] /
     * [refreshModels] 发起请求时捕获它，写回 `_state` 前不等就丢弃 —— 旧主机在途的响应不能
     * 盖掉新主机的会话/模型。只做这一个校验（不重构网络层）。
     */
    private var hostEpoch = 0
    /** 插件搜索/操作的请求序号（后发制人；旧响应丢弃）。 */
    private var pluginSearchSeq = 0
    private var pluginActionSeq = 0
    private var flushJob: Job? = null
    /** 流式正文草稿：MessageList 里的流式气泡单独订阅，其余 UI 不跟着变。 */
    private val _draft = MutableStateFlow<StreamDraft?>(null)
    val draft: StateFlow<StreamDraft?> = _draft.asStateFlow()
    private var commandsAt = 0L
    /** 上次拉会话列表的时刻（5 s 节流，见 SESSIONS_THROTTLE_MS）。 */
    private var lastSessionsFetchAt = 0L
    /** 抽屉搜索的有界补拉（android-search-backfill-r1）：当前搜索词 + 进度 + 链号 + 去抖 Job。 */
    private var searchBackfillQuery: String = ""
    private var searchBackfillProgress = initialSearchBackfill("")
    private var searchBackfillChain = 0
    private var searchBackfillJob: Job? = null
    /** 上次拉服务端工作区汇总的时刻（60 s 节流，见 WORKSPACES_THROTTLE_MS）。 */
    private var lastWorkspacesFetchAt = 0L
    /** 显式刷新（刷新按钮）：两边（workspaces/sessions）都回来后执行一次索引对账 + 当前排序状态更新。 */
    class ExplicitRefresh { var workspacesDone = false; var sessionsDone = false }
    private var explicitRefresh: ExplicitRefresh? = null
    private var pendingExplicitRefresh: ExplicitRefresh? = null
    /** 输入框草稿（按会话 / 工作区隔离）：内存是权威，落盘 300ms 去抖。 */
    private val _drafts = MutableStateFlow(prefs.drafts)
    val drafts: StateFlow<Map<String, String>> = _drafts.asStateFlow()
    private var draftsSaveJob: Job? = null
    /** 内容编辑草稿（message-edit / rewind-edit）：内存权威 + 300ms 去抖落 prefs.draftEdits。 */
    private val _draftEdits = MutableStateFlow(prefs.draftEdits)
    private var draftEditsSaveJob: Job? = null
    /** 前台标记（见 setAppResumed）：后台收到 settled 不算已读。 */
    private var appResumed: Boolean = true
    /**
     * 抽屉是否打开（PLAN session-order-r1 §1.2）：打开期间**不提交任何重排**，
     * C2/C3 的活动只写进 [pendingOrderRanks]，等下一次 C1/C4 才生效。
     */
    private var drawerOpen: Boolean = false
    /** 抽屉打开期间攒下的 rank（会话 id → epoch millis），提交时折进 ranks 并清空。 */
    private val pendingOrderRanks = HashMap<String, Long>()
    /** 全量档（sessionsFull）下最后一次 quiet 轮询的时刻：降到 60 s 一次（R3）。 */
    private var lastQuietFullFetchAt = 0L
    /**
     * 本地会话历史缓存（`filesDir/history-cache/<hostId>/`，开关关掉后不再读写）。
     *
     * **按激活主机取用、不缓存实例**（PLAN host-settings-r1 G8）：目录与实例都跟着 `prefs.activeHost`
     * 走，所以切主机/删主机后**不用手动重置**——下一次取用自然是新主机的缓存，不会先把上一台主机的
     * 消息画上屏。legacy 扁平缓存只在进程内**首次取用**时迁一次（幂等，失败不影响读写）。
     */
    @Volatile
    private var legacyCacheMigrationDone = false

    private val historyCache: SessionCache get() = newHistoryCache(prefs.activeHost.ifBlank { prefs.activeHostProfile()?.id.orEmpty() })

    private fun newHistoryCache(hostId: String): SessionCache {
        val cache = SessionCache(getApplication(), hostId)
        if (!legacyCacheMigrationDone) {
            legacyCacheMigrationDone = true
            runCatching { cache.migrateLegacyFlat(prefs.hosts.size, hostId) }
        }
        return cache
    }
    /**
     * 当前会话已知的服务端原始历史（按时间升序，服务端形状）。
     * 分页合并与写缓存都以它为准；[UiState.messages] 是它（+ 流式新增）展开后的展示行。
     */
    private var sessionRaw = ArrayList<String>()
    /**
     * 会话打开世代号：每次进会话/新建对话自增（切主机由 `hostEpoch` 另管）。
     * 历史/缓存加载是异步的：只有拿着**当前世代**的那一轮才能写 `messages` / 落盘缓存，
     * 否则快速退出又进入同一会话时，上一轮的旧缓存/旧快照会晚到并把新内容盖回旧值。
     */
    @Volatile
    private var historyScopeSeq = 0L
    /** 缓存写入串行化：按调用顺序落盘，防止大文件旧写入最后完成把新内容盖掉。 */
    private val cacheWriteMutex = Mutex()
    /** 当前线程正在落地首连回放帧（工具分支按 toolId 就地更新去重，不重建卡片）。 */
    private val replayApplyFlag = ThreadLocal.withInitial { false }
    /** 更早一页的 key 上界：新一页的 key 落在 `[floor-size, floor)`，已有条目的 key 不变。 */
    private var olderKeyFloor = OLDER_KEY_BASE
    /** 正在为哪个刻度拉 `history?around=`（同一目标不重复拉，拖动会连着发很多次同一个 entryId）。 */
    @Volatile
    private var loadingAroundEntry: String? = null

    /**
     * 「回到最早」的**内存负缓存**（history-reach-r1 A1 复核 P2c）：`sessionId → 超门说明`。
     * 命中就不再发 `/history?limit=0`（那个会话已经超出 1200 条 / 4 MiB 的门，重下只会再被拒一次）。
     * 只活在本次进程：重开 App 重新判一次（服务端内容可能已被压缩/截断），不落盘也不需要迁移。
     * 切主机时随 `sessionRaw` 一起清（会话 id 只在单台主机内有意义）。
     */
    private val oldestOverGate = HashMap<String, String>()

    /**
     * 当前会话的已发附件索引：「用户正文键」→ 该条消息的附件（mobile-r13 #3/#4）。
     * 内存权威，跟 [SessionCache] 一起持久化；[applyEvent] 的 `user_message` 升级与历史重载都读它。
     */
    private var sentAttachments: Map<String, List<MessageAttachment>> = emptyMap()

    /**
     * 排队消息附件登记（dispatch-r13 A-ATT / DUAL-CLIENT-ALIGN R12-1，对齐 web `state.queuedAttachments`）：
     * 会话 id → `[{text, attachments}]`（按发送顺序）。`queue` 帧/`queue/clear` 只回文本，
     * 撤回并编辑/停止取回时靠这份登记把附件原样放回输入区；纯撤回/落地/帧消失时按同文本 FIFO 消费。
     */
    private var queuedAttachments: Map<String, List<QueuedAttachmentRecord>> = emptyMap()

    /**
     * queue-reorder-r1 Stage 3：改序/切 kind 的单飞 + 操作 token（对齐 web `queueMoveInFlight`/`queueOpToken`）：
     * 同一会话同一时刻只允许一个 in-flight 队列操作；切会话 / 「撤回并编辑（全部）」/ 停止清队列作废 token，
     * 迟到的 move 回包不再把旧队列应用回来（web 复核 P2-2 同口径）。
     */
    @Volatile
    private var queueMoveInFlight = false
    @Volatile
    private var queueOpToken = 0
    private var queueOpSeq = 0

    /**
     * 当前生效的 SSE 订阅（每次 [startSse] 重建，[stopSse] 置 null）。
     * 帧时间戳/增量缓冲/正在读的 Call 都归属于它（A2-P0-1：旧连接不能串到新会话）。
     */
    @Volatile
    private var sseSession: SseSession? = null
    /**
     * 已经「发送即接管」过的会话 id（peek-mode-r1）：`prompt` 回 `claimed:true` 后本端就是写者，
     * 不能在详情（peek）晚到时再把刚接上的流停掉。每次 [openSession] 重置。
     */
    @Volatile
    private var claimedLive: String? = null
    /** 已答/已过期的 uiId：同一请求回放重新到达时幂等丢弃（SSE 回调在 IO 线程，需同步）。 */
    private val answeredUi = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
    /** 已答/已过期的 bridge reqId：同一请求回放/重连补发幂等丢弃（与 answeredUi 分开）。 */
    private val answeredBridge = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    init {
        // i18n-r1：进程启动先按「档位 + 系统语言」落一次生效 locale（纯函数/VM 的 t() 都读全局）。
        applyLocaleMode(prefs.localeMode)
        if (prefs.hasConfig()) connect(silent = true)
    }

    /** 档位 + 系统语言 → 生效 locale 并写进 [Strings]（系统语言读取走 L3 [systemLanguageTags]）。 */
    private fun applyLocaleMode(mode: String) {
        Strings.setLocale(resolveSystemLocale(mode, systemLanguageTags(getApplication())))
    }

    private fun ensureApi(): HubApi {
        val cfg = prefs.config()
        val cur = api
        if (cur != null && cur.cfg == cfg) return cur
        return HubApi(cfg).also { api = it }
    }

    fun connect(silent: Boolean = false) {
        if (!prefs.hasConfig()) {
            // 一台主机都还没有 = 首次连接页；有主机但没令牌 = 这家还没配完，回聊天页只会吃 401，
            // 所以给一条可操作 WARN 指到设置（PLAN r13 C4 + 复核 P2-6）。
            val hasHosts = prefs.hosts.isNotEmpty()
            _state.update {
                it.copy(
                    configured = hasHosts,
                    checking = false,
                    warnBanner = if (hasHosts) Strings.t("vm.warnNoToken") else it.warnBanner,
                    warnLevel = if (hasHosts) BannerLevel.WARN else it.warnLevel,
                )
            }
            return
        }
        _state.update { it.copy(configured = true, checking = true, error = null) }
        // 连上就按保留档位清一次「长期没打开」的本地缓存（开关关掉时什么都不做）
        maybePruneCache()
        // 连接目标就绪 ⇒ 全局事件流跟着起（不依赖打开会话/peek.follow）：工作区组头蓝转圈与
        // 不活跃标记在首屏/未打开会话/只读历史会话时也能实时更新（dispatch-r13 U4）。
        startGlobalSse()
        val epoch = hostEpoch
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val a = HubApi(prefs.config()).also { api = it }
                    val health = a.health()
                    val page = a.sessions(limit = SESSIONS_PAGE)
                    // 404 ⇒ supported=false，反向校验不裁；断网/5xx ⇒ 抛，整块按 onFailure 降级。
                    val ws = runCatching { a.workspaces() }
                        .getOrElse { WorkspacesPage(emptyList(), supported = false) }
                    val reach = runCatching { a.reach() }.getOrNull()
                    val caps = a.healthCapabilitiesInfo(health)
                    ConnectData(
                        sessions = page.items,
                        sessionsTotal = page.total,
                        sessionsTruncated = page.truncated,
                        models = runCatching { a.models() }.getOrDefault(emptyList()),
                        thinking = runCatching { a.thinking(null) }.getOrNull(),
                        serverVersion = health.optString("version").takeIf { it.isNotBlank() },
                        protocolVersion = a.protocolVersionOrNull(health),
                        capabilities = caps.values,
                        capabilitiesKnown = caps.supported,
                        // 新服务端：抽屉/新建候选靠它把「手机没打开过但主机上活跃」的工作区带进来。
                        // 旧服务端 404 已在 HubApi.workspaces() 里退化成空表（supported=false），失败也只静默降级。
                        serverWorkspaces = ws.workspaces,
                        serverWorkspacesSupported = ws.supported,
                        reach = reach,
                    )
                }
            }
            result.onSuccess { data ->
                if (epoch != hostEpoch) return@onSuccess
                lastWorkspacesFetchAt = System.currentTimeMillis()
                val cur = _state.value
                // 首连快照也同步建稳定排序/最近活跃基线：否则 sessionOrder 为空时组序/行序回落成
                // path 字典序 + 会话 id，升级/重启首屏会把零星测试会话/低频工作区顶到前面。
                val nextOrder = insertNewSessions(cur.sessionOrder, orderEntries(data.sessions))
                val nextRecent = commitRecentReports(
                    cur.recentReport, data.sessions, cur.readAt, cur.home, cur.currentId,
                ).state
                _state.update {
                    it.copy(
                        checking = false, serverOk = true, sessions = data.sessions,
                        sessionOrder = nextOrder,
                        recentReport = nextRecent,
                        sessionsTotal = data.sessionsTotal,
                        sessionsFull = !data.sessionsTruncated,
                        models = data.models,
                        thinkingLevel = data.thinking?.level ?: it.thinkingLevel,
                        thinkingLevels = data.thinking?.levels ?: it.thinkingLevels,
                        serverWorkspaces = data.serverWorkspaces,
                        serverWorkspacesSupported = data.serverWorkspacesSupported,
                        serverCapabilities = data.capabilities,
                        serverCapabilitiesKnown = data.capabilitiesKnown,
                        workspaces = mergeWorkspaces(
                            data.sessions,
                            prefs.workspaces,
                            data.serverWorkspaces,
                            supported = data.serverWorkspacesSupported,
                        ),
                        activeCwd = prefs.activeCwd,
                        baseUrl = prefs.baseUrl, token = prefs.token, cwd = prefs.cwd,
                        firstRunReach = data.reach ?: it.firstRunReach,
                        appInfo = it.appInfo.copy(serverVersion = data.serverVersion),
                    ).rekeyAttachments()
                }
                val negotiation = negotiateProtocol(data.protocolVersion, ProtocolGenerated.VERSION)
                if (!negotiation.compatible) {
                    val key = if (negotiation.status == ProtocolNegotiationStatus.SERVER_NEWER) "vm.warnProtocolNewer" else "vm.warnProtocolOlder"
                    _state.update {
                        it.copy(
                            warnBanner = Strings.t(key, "server" to negotiation.serverVersion, "app" to negotiation.appVersion),
                            warnLevel = BannerLevel.WARN,
                        )
                    }
                }
                refreshCommands()
                rememberCwds(data.sessions)
                seedReadAtIfEmpty(data.sessions)
                maybeAutoClearUnread()
            }.onFailure { err ->
                if (epoch != hostEpoch) return@onFailure
                // 设备令牌被吊销 / 密钥失配 / 时钟偏差：401 时给「重新配对」提示（PLAN §6 真机项）
                val authHint = deviceAuthHint(err)
                _state.update {
                    it.copy(
                        checking = false,
                        serverOk = false,
                        // 指纹不匹配是安全事件：silent（自动重连）也必须显形，否则用户只看到「一直连不上」。
                        error = authHint
                            ?: (err as? HubTlsPinException)?.message
                            ?: if (silent) null else (err.message ?: Strings.t("vm.connectFailed")),
                        baseUrl = prefs.baseUrl, token = prefs.token, cwd = prefs.cwd,
                    )
                }
            }
        }
    }

    fun saveConfig(baseUrl: String, token: String) {
        // 端口与地址分开配（用户反馈）：地址里没写端口就套上用「端口」框里那个
        val url = withDefaultPort(normalizeBaseUrl(baseUrl), prefs.defaultPort)
        if (prefs.hosts.isEmpty()) {
            // 首次连接（或删光主机后重连）：把这次输入落成第一台 default 主机，多主机列表才有内容。
            // 工作目录归主机（PLAN decouple-r3 G9）：首连页不收集，首建档案先为空，之后在主机详情里填。
            val host = HostProfile(DEFAULT_HOST_ID, labelFromUrl(url), url, cwd = "")
            prefs.hosts = listOf(host)
            prefs.activeHost = host.id
            // 激活主机变了 ⇒ 世代号自增：在途配对 claim / 列表回填必须作废（R3 复核 P2）。
            hostEpoch += 1
            prefs.token = token.trim()
            // 首连页/配对阶段写在 legacy 键上的设备令牌搬进 deviceToken.<id>（幂等）。
            prefs.adoptLegacyDeviceToken(host.id)
        } else {
            prefs.token = token.trim()
        }
        // 刚建出主机时把「启动时没有主机、只能留在 legacy 键里的地址表」搬给它（P2-d，幂等）。
        prefs.migrateLegacyHostAddressesIfNeeded()
        // 保存即把该地址收进多地址列表（F1）：下次测速/切换就在这一行里选。
        prefs.hostAddresses = addHostAddress(prefs.hostAddresses, url)
        refreshHostsMeta()
        _state.update {
            it.copy(
                token = prefs.token, cwd = prefs.cwd, hostAddresses = prefs.hostAddresses,
                hosts = prefs.hosts, activeHostId = prefs.activeHost,
                configured = prefs.hasConfig() || prefs.hosts.isNotEmpty(),
                pairingState = if (prefs.deviceToken.isNotBlank()) PairingState.Paired else it.pairingState,
                showSettings = false, showAbout = false, showTutorial = false, settingsSection = null,
            )
        }
        // 生效地址走唯一写入口（§2.7 P0-3）；silent=false：首连/手改保存要把错误显示出来。
        applyEffectiveAddress(url, silent = false)
        refreshSessions()
        probeAllAddresses()
    }

    /**
     * 生效地址的唯一写入口（§2.7 P0-3）：落盘 `prefs.baseUrl` → 重建 api → 重连 → 重订阅当前会话。
     *
     * 这段逻辑原来在 [saveConfig] / [selectHostAddress] / [updateHostAddress] / [setDefaultPort] /
     * `claimPairing` / `completePairing` 各有拷贝：漏一处就会出现「地址表里已经是新地址，实际还在连旧的」
     * （配对失败分支就是实锤）。任何改生效地址的路径都必须走这里。
     */
    private fun applyEffectiveAddress(url: String, silent: Boolean = true) {
        val normalized = normalizeBaseUrl(url)
        if (normalized.isBlank()) return
        prefs.baseUrl = normalized
        api = null
        // 地址/链路换了：全局事件流的旧连接也死在新地址上，断掉重建（由 connect 里的 startGlobalSse 按新 api 重起）。
        stopGlobalSse()
        _state.update { it.copy(baseUrl = normalized) }
        connect(silent = silent)
        // 切链路后旧 SSE 死在新地址上（典型：校园网 ↔ Tailscale 自动选路）：
        // 按 since=lastSeq 重新订阅当前会话，不丢已经收到的行，也不要求用户重开会话。
        // 本来就没有流（非 live 的 peek 会话）就不要在这里顺手连一次：/events 会 spawn。
        if (sseSession != null) _state.value.currentId?.let { startSse(it) }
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
        prefs.hostAddresses = list
        // 手动选择 = 用户接管（§2.7 P0-4 B1）：不关「自动选最快」的话，下一次探活就会把地址换回去，
        // 用户看到的是「我点了它，几秒后又自己跳回 Tailscale」。
        if (prefs.autoAddress) {
            prefs.autoAddress = false
            _state.update { it.copy(autoAddress = false) }
        }
        _state.update { it.copy(hostAddresses = list, baseUrl = url) }
        if (normalizeBaseUrl(prefs.baseUrl) != url) applyEffectiveAddress(url)
    }

    /**
     * 就地改一条地址（手滑写错 IP 的常见场景）：原地替换，生效地址跟着改并重连；
     * 改成一个已在表里的地址就等价于合并（不留重复行）。
     *
     * r13 复核 P2-11 起地址表**只属于激活主机**（`prefs.hostAddresses` 读写 `addresses.<id>`），
     * 所以这里每一行都是这台主机的；`wasActive=false` 只是「改的是备用地址，不用重连」。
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
        _state.update {
            val filtered = it.addressProbes.filterNot { p -> normalizeBaseUrl(p.url) == old }
            it.copy(
                hostAddresses = list,
                addressProbes = filtered,
                probesByHost = removeHostAddressProbes(it.probesByHost, it.activeHostId, listOf(old)),
            )
        }
        if (wasActive) applyEffectiveAddress(new)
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
        _state.update {
            it.copy(
                defaultPort = port,
                hostAddresses = list,
                addressProbes = emptyList(),
                probesByHost = if (it.activeHostId.isBlank()) it.probesByHost else it.probesByHost - it.activeHostId,
            )
        }
        if (changed) applyEffectiveAddress(newBase)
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
                probesByHost = removeHostAddressProbes(it.probesByHost, it.activeHostId, listOf(url)),
            )
        }
        if (normalizeBaseUrl(prefs.baseUrl) == url) selectHostAddress(list.first())
    }

    /** 「自动选最快」开关（F1）：只落盘，下一次测速才影响选路。 */
    fun setAutoAddress(enabled: Boolean) {
        prefs.autoAddress = enabled
        _state.update { it.copy(autoAddress = enabled) }
    }

    /* ---------------------------- 多主机（r13 C4） ---------------------------- */

    /**
     * 显式切到另一台主机（只有用户点「使用」/单选才调，PLAN C4）：写 `activeHost` → 重建 API →
     * 断开当前 SSE → 清空当前会话视图 → 重拉列表与模型。
     *
     * **不 abort 远端会话**：切走只是不再订阅，主机上那一轮该跑还是跑（切回来按 history/SSE 接上）。
     *
     * R6（user-todo-20261222）：所有「来自/关于某台主机」的持久化与内存态都在这里按 hostId 重建 ——
     * 持久化侧经 `Prefs` 的 scoped 键重读（[HostScopeSnapshot]，落点 `HostPrefs.kt`），内存派生字段
     * 整批归零/重载并登记在 `HostSwitch.kt#HOST_SCOPED_RESETS`（源码门 `HostSwitchTest` 逐条阴性控制）；
     * 在途请求靠世代号 `hostEpoch` 与 [rebuildForHost] 的 cancel/seq 作废。
     */
    fun selectHost(id: String) {
        val host = prefs.hosts.firstOrNull { it.id == id } ?: return
        if (id == _state.value.activeHostId) return
        // 切走之前先把上一台的草稿去抖落盘（否则最后一次输入还停在 300ms 窗口里，切回来就丢了）。
        // 只在旧激活主机仍留在名单里时 flush（REVIEW P1）：deleteHost 删掉激活主机后再无条件写会把
        // 被删主机的草稿表落到幸存主机（activeHostProfile() 失效退第一台）的 scope 上，覆盖它的草稿。
        draftsSaveJob?.cancel()
        draftsSaveJob = null
        draftEditsSaveJob?.cancel()
        draftEditsSaveJob = null
        if (shouldFlushDraftsOnHostSwitch(_state.value.activeHostId, prefs.hosts)) {
            prefs.drafts = _drafts.value
            prefs.draftEdits = _draftEdits.value
        }
        prefs.activeHost = id
        // 在途的旧主机响应（connect / 会话列表 / 模型表）从这一代起作废（P2-10）。
        hostEpoch += 1
        // api 必须丢掉：它缓存了旧主机的地址与凭据（ensureApi 只按 HubConfig 相等复用）。
        api = null
        invalidateQueueOps()
        stopSse()
        // 切主机：全局事件流也跟着断（旧主机的 live 帧不能落到新主机的抽屉）；新主机由 connect() 重起。
        stopGlobalSse()
        stopLeaseLoop()
        stopSubagentPoll()
        clearUiRequests()
        resetPendingDeltas()
        lastSeq = 0L
        liveEpoch = null
        sessionCreateAttempt = null
        promptIdempotencyAttempt = null
        nextKey.set(1L)
        sessionRaw = ArrayList()
        olderKeyFloor = OLDER_KEY_BASE
        oldestOverGate.clear()
        // 列表轮询的节流时间戳也归零：新主机是「全部没见过」，不能因为上一台 5 s 内刚拉过就跳过首拉。
        lastSessionsFetchAt = 0L
        lastQuietFullFetchAt = 0L
        // 统一重建（R6 D8）：作废/取消在途（目录联想、搜索补拉、下载、草稿去抖保存）+ 重载本机草稿
        // + 读出本机的按主机持久化快照（recentCwds / activeCwd / 置顶 / 分组 / 折叠 / 已读 / 过程折叠 / pendingModel）。
        val scope = rebuildForHost(id)
        _state.update {
            it.copy(
                activeHostId = id,
                baseUrl = host.baseUrl,
                cwd = host.cwd,
                // 地址表跟着主机走（P1-1）：这里读的是**这台**的 `addresses.<id>`，不再拿全局表。
                activeCwd = scope.activeCwd,
                token = prefs.token,
                serverCapabilities = emptySet(),
                serverCapabilitiesKnown = false,
                hostAddresses = addHostAddress(prefs.hostAddresses, host.baseUrl),
                configured = prefs.hasConfig() || prefs.hosts.isNotEmpty(),
                currentId = null,
                currentTitle = "",
                messages = emptyList(),
                peekNote = "",
                attachRelayConnected = false,
                attachRelayOps = emptyList(),
                attachRewindAvailable = false,
                // 快速开始的最近工作目录按主机（R6 D1）：重读本机的 recentCwds，A 的路径不再出现在 B 这里。
                recentCwds = scope.recentCwds,
                // 置顶 / 分组 / 折叠 / 已读 / 过程折叠 / 待生效模型同样按主机（R6）：从本机的 scoped 键重读。
                pinnedSessions = scope.pinnedSessions,
                pinnedWorkspaces = scope.pinnedWorkspaces,
                workspaceGroups = scope.workspaceGroups,
                collapsedWorkspaces = scope.collapsedWorkspaces,
                readAt = scope.readAt,
                processFoldedSessions = scope.processFoldedSessions,
                // 主机派生缓存 / 联想 / 弹层整批归零（R6，清单见 HostSwitch.kt#HOST_SCOPED_RESETS）。
                home = null,
                pathListing = PathListing(),
                models = emptyList(),
                thinkingLevel = "medium",
                thinkingLevels = listOf("off", "low", "medium", "high"),
                commands = emptyList(),
                plugins = null,
                pluginsError = null,
                pluginsHostId = null,
                pluginsLoading = false,
                pluginSearchResults = emptyList(),
                pluginSearchLoading = false,
                pluginSearchError = null,
                pluginActionBusy = false,
                pluginActionNotice = null,
                pluginActionError = null,
                reachSuggestions = null,
                reachLoading = false,
                reachError = null,
                reachNextStep = null,
                reachListen = null,
                addressPrefill = "",
                firstRunReach = null,
                adminStatus = null,
                adminError = null,
                adminLoading = false,
                adminProgress = null,
                adminNotice = null,
                adminNoticeError = false,
                adminForHost = null,
                piConfigHostId = null,
                piConfig = null,
                piConfigLoading = false,
                piConfigSaving = false,
                piConfigError = null,
                piConfigForbidden = false,
                piConfigNotice = null,
                piConfigNoticeError = false,
                piConfigSavedTick = 0,
                serverUpdateNotice = null,
                editDraft = null,
                rewindEditDraft = null,
                sessionEntries = null,
                rewindPicker = null,
                rewindConfirm = null,
                marks = emptyList(),
                marksTruncated = false,
                sharePreview = null,
                sharePreviewPath = null,
                shareFile = null,
                exporting = false,
                downloadJob = null,
                showFileBrowser = false,
                fileList = null,
                fileListLoading = false,
                fileListError = null,
                fileBrowserRoot = null,
                fileSheet = null,
                // 队列也是会话级（queue-reorder-r1）：切主机清空旧主机队列与挂起的改序确认。
                queueSteering = emptyList(),
                queueFollowUp = emptyList(),
                queueItems = null,
                queueVersion = 0,
                queueMoveBusy = false,
                queueReorderConfirm = null,
                // 子代理清单/面板/只读页都属于上一台主机：切主机就整批作废（不把 A 的子代理画到 B 上）。
                subagentRuns = emptyList(),
                subagentBadge = "",
                subagentCaps = emptyList(),
                subagentListOpen = false,
                subagentView = null,
                streaming = false,
                statusText = null,
                error = null,
                warnBanner = null,
                // 测速结果按主机各自保存（R7）：切到哪台就读哪台自己的表（别的台的不会串过来）。
                addressProbes = hostProbes(it.probesByHost, id),
                probingAddresses = false,
                // 上一台的在途列表从这一代起作废（P2-a）：新主机的刷新由下面 refreshSessions 起，
                // 没有令牌时它会早退，这里必须显式归位，否则抽屉永远转圈。
                sessionsLoading = false,
                // 抽屉列表本身也是主机派生的（G8 漏项，v0.27.2 修）：不清的话，切到没配对/连不上的
                // 主机时 `refreshSessions` 早退或失败，上一台的会话行会一直挂在抽屉里（用户实测
                // 「依然能看到不同主机的内容」）。清单与判据在 `HostSwitch.kt#HOST_SCOPED_RESETS`。
                sessions = emptyList(),
                sessionOrder = SessionOrderState(),
                recentReport = RecentReportState(),
                recentlyAdded = emptyMap(),
                sessionsTotal = 0,
                sessionsFull = false,
                // 组内分页游标也按主机派生（dispatch-r11 A1）：上一台的 cwd/游标不能带到新主机。
                groupPages = emptyMap(),
                serverWorkspaces = emptyList(),
                // 反向校验的可信证据面同样属于上一台（dispatch-r11 H1）：不清会把 B 的弱证据按 A 的
                // 「/v1/workspaces 回过 200」去裁。
                serverWorkspacesSupported = false,
                workspaces = emptyList(),
                loadingHistory = false,
                historyFromCache = false,
                historyTruncated = false,
                loadingMoreHistory = false,
                loadingOldest = false,
                oldestOverGateNote = null,
                scrollToOldestTick = 0,
                contextUsage = null,
                serverStats = null,
                draftRestore = null,
                sessionSelection = false,
                selectedSessionIds = emptySet(),
                turnSelection = false,
                selectedTurnKeys = emptySet(),
                expandedWorkspace = null,
                // 待生效模型按主机（R6）：重读本机存的 pendingModel，不再把上一台选的模型带过来。
                pendingModel = scope.pendingModel,
                sessionModel = null,
                // 配对按主机作用域：这台没配对过就显示「未配对」，不是上一台的状态。
                pairingState = if (prefs.deviceToken.isNotBlank()) PairingState.Paired else PairingState.Idle,
                deviceId = prefs.deviceId,
                pairedAt = prefs.pairedAt,
                // 附件跟草稿一起换键（R6）：新主机的窗口不继承上一台挂着的附件。
            ).rekeyAttachments()
        }
        connect(silent = true)
        refreshSessions(force = true)
        refreshModels()
        // 缓存用量按主机算（G8）：切完立刻换成本主机目录的统计，不让设置页挂着上一台的数字。
        refreshCacheStats()
    }

    /**
     * 切主机统一重建（R6 D8）：作废/取消所有在途的「主机派生」私有状态，重载本机草稿，返回要写进
     * [UiState] 的按主机持久化快照（[HostScopeSnapshot]）。
     *
     * 调用时序：必须在 `prefs.activeHost = id` 之后调 —— 下面每个 `prefs.*` 读的都是**新主机**的
     * scoped 键。**不**在这里写 `_state`：字段归零/重载留在 `selectHost` 的 `copy(...)` 里，源码门
     * `HostSwitch.kt#HOST_SCOPED_RESETS` 才核得到（`HostSwitchTest` 逐条删改必红）。
     */
    private fun rebuildForHost(id: String): HostScopeSnapshot {
        // 输入框联想的在途请求与结果作废（R6）：A 的目录列举不许落到 B 的 pathListing。
        pathListingJob?.cancel()
        pathListingJob = null
        pathListingSeq += 1
        // 抽屉搜索补拉同理（query/progress/链号都属于上一台）。
        searchBackfillJob?.cancel()
        searchBackfillJob = null
        searchBackfillQuery = ""
        searchBackfillProgress = initialSearchBackfill("")
        searchBackfillChain += 1
        // 命令表 5 min 缓存按主机失效（R6）：B 上不能沿用 A 的 slash 候选。
        commandsAt = 0L
        // 下载任务属于上一台的会话：断掉，别让它把旧文件路径写进新主机的 state。
        downloadJobFlow?.cancel()
        downloadJobFlow = null
        // 草稿内存权威按主机重载（R6）：先取消 300ms 去抖保存，否则上一台的草稿会被写进新主机的键。
        draftsSaveJob?.cancel()
        draftsSaveJob = null
        _drafts.value = prefs.drafts
        draftEditsSaveJob?.cancel()
        draftEditsSaveJob = null
        _draftEdits.value = prefs.draftEdits
        // 会话级内存索引（id 只在单台主机内有意义）：切主机整批作废。
        sentAttachments = emptyMap()
        queuedAttachments = emptyMap()
        pendingOrderRanks.clear()
        return HostScopeSnapshot.read(prefs)
    }

    /** 拉一次模型表（模型弹层 / 切主机用）：不依赖当前会话，无会话也能拉。 */
    fun refreshModels() {
        if (!prefs.hasConfig()) return
        val epoch = hostEpoch
        viewModelScope.launch {
            val models = withContext(Dispatchers.IO) {
                runCatching { ensureApi().models() }.getOrNull()
            } ?: return@launch
            // 旧主机的模型表不能盖到新主机上（P2-10）。
            if (epoch != hostEpoch) return@launch
            // R6：成功拿到就照写**哪怕空表** —— B 上没有模型时不能留着上一台的模型表（旧写法只在
            // non-empty 时覆盖，B 拉空/删光模型后 A 的模型会一直挂在底栏弹层里）。
            _state.update { it.copy(models = models) }
        }
    }

    /**
     * 「添加主机」：只入列表，**不切换**（点「使用」才切，PLAN C4）。
     * 名称默认取地址（[labelFromUrl]），重名自动加 ` (2)`。
     * 默认工作目录不由这个入口收（ui-r16 R3：目录归主机详情），[rawCwd] 仅给可能的脚本/旧调用留默认空值。
     */
    fun addHost(rawUrl: String, rawLabel: String, rawCwd: String = "") {
        val url = withDefaultPort(normalizeBaseUrl(rawUrl), prefs.defaultPort)
        if (url.isBlank()) return
        val list = prefs.hosts
        val label = uniqueLabel(rawLabel.trim().ifBlank { labelFromUrl(url) }, list.map { it.label })
        val resolvedCwd = resolveHomePath(rawCwd, _state.value.home).trim()
        val cwd = if (resolvedCwd.startsWith("/")) normalizeCwd(resolvedCwd) else ""
        upsertHost(HostProfile(hostIdFor(list, url), label, url, cwd))
    }

    /** 新增/更新一台主机（按 id 覆盖）；改的是当前激活主机就立即按新地址重连。 */
    fun upsertHost(host: HostProfile) {
        val list = prefs.hosts
        val previousUrl = normalizeBaseUrl(_state.value.baseUrl)
        val next = if (list.any { it.id == host.id }) list.map { if (it.id == host.id) host else it } else list + host
        prefs.hosts = next
        if (prefs.activeHost.isBlank()) prefs.activeHost = next.firstOrNull()?.id.orEmpty()
        _state.update { it.copy(hosts = next, activeHostId = prefs.activeHost) }
        val nowUrl = normalizeBaseUrl(prefs.baseUrl)
        if (host.id == prefs.activeHost && nowUrl != previousUrl) {
            // 激活主机的地址被改了：同样是「连接目标换了」，旧世代在途响应作废（P2-10）。
            hostEpoch += 1
            applyEffectiveAddress(nowUrl)
        }
        // 新增/更新主机后立刻同步配对徽标表（P2-4）：新主机缺键不能等到下次开设置才读出来。
        refreshHostsMeta()
    }

    /** 改名：只改展示名，不动连接（同一台的地址/令牌不变）。 */
    fun renameHost(id: String, label: String) {
        val list = prefs.hosts
        val host = list.firstOrNull { it.id == id } ?: return
        val name = uniqueLabel(
            label.trim().ifBlank { labelFromUrl(host.baseUrl) },
            list.filterNot { it.id == id }.map { it.label },
        )
        val next = list.map { if (it.id == id) it.copy(label = name) else it }
        prefs.hosts = next
        _state.update { it.copy(hosts = next) }
        // 改名会出现在详情页头部；开着就重算一次快照
        refreshOpenHostDetail()
    }

    /**
     * 删除一台主机（二次确认在 UI）：删激活主机按 [pickActiveAfterDelete] 回落到后一台/前一台；
     * 删到 0 台 ⇒ 清掉 legacy 镜像与凭据、`configured=false` ⇒ 回首次连接页（PLAN C4）。
     */
    fun deleteHost(id: String) {
        val list = prefs.hosts
        if (list.none { it.id == id }) return
        val nextActive = pickActiveAfterDelete(list, id, prefs.activeHost)
        val wasActive = id == prefs.activeHost
        if (wasActive) hostEpoch += 1
        prefs.hosts = list.filterNot { it.id == id }
        // R6：删一台主机 = 清掉它在本机的**全部**数据（唯一入口）：凭据 + 该 hostId 的所有 scoped prefs 键
        // （工作区/最近路径/置顶/分组/折叠/草稿/已读/过程折叠/pendingModel…）+ 按主机分的磁盘缓存目录。
        // legacy 全局键与别的台一律不动；删掉的 hostId 不会留给以后新加的主机复用。
        prefs.clearHostData(id)
        // P2：删主机连**内存残留**一起清（REVIEW）—— 被删 hostId 的草稿与附件键（`s@<id>:` / `n@<id>:`）丢干净；
        // prefs 与磁盘缓存已经由 clearHostData + clearHostCacheDirs 处理。
        _drafts.value = withoutHostDraftKeys(_drafts.value, id)
        _draftEdits.value = withoutHostDraftKeys(_draftEdits.value, id)
        _state.update {
            it.copy(attachmentsByKey = withoutHostDraftKeys(it.attachmentsByKey, id)).rekeyAttachments()
        }
        clearHostCacheDirs(id)
        // 删掉的正好是运维状态/配对徽标的归属那台：不清的话会以「别人的状态」留在 UiState 里
        // （adminProgress 残留会让另一台的「重启/更新」被永久禁用），徽标也会留个没有主机的 id。
        _state.update {
            val owned = it.adminForHost == id
            val piOwned = it.piConfigHostId == id
            val pluginsOwned = it.pluginsHostId == id
            it.copy(
                // P2（R7）：被删主机的测速结果也随主机一起丢（内存唯一真源 probesByHost 不留孤儿键）。
                probesByHost = it.probesByHost - id,
                hostPairedAt = it.hostPairedAt - id,
                pluginsHostId = if (pluginsOwned) null else it.pluginsHostId,
                plugins = if (pluginsOwned) null else it.plugins,
                pluginsError = if (pluginsOwned) null else it.pluginsError,
                pluginsLoading = if (pluginsOwned) false else it.pluginsLoading,
                pluginSearchResults = if (pluginsOwned) emptyList() else it.pluginSearchResults,
                pluginSearchLoading = if (pluginsOwned) false else it.pluginSearchLoading,
                pluginSearchError = if (pluginsOwned) null else it.pluginSearchError,
                pluginActionBusy = if (pluginsOwned) false else it.pluginActionBusy,
                pluginActionNotice = if (pluginsOwned) null else it.pluginActionNotice,
                pluginActionError = if (pluginsOwned) null else it.pluginActionError,
                adminForHost = if (owned) null else it.adminForHost,
                adminProgress = if (owned) null else it.adminProgress,
                adminNotice = if (owned) null else it.adminNotice,
                adminNoticeError = if (owned) false else it.adminNoticeError,
                serverUpdateNotice = if (owned) null else it.serverUpdateNotice,
                piConfigHostId = if (piOwned) null else it.piConfigHostId,
                piConfig = if (piOwned) null else it.piConfig,
                piConfigLoading = if (piOwned) false else it.piConfigLoading,
                piConfigSaving = if (piOwned) false else it.piConfigSaving,
                piConfigError = if (piOwned) null else it.piConfigError,
                piConfigForbidden = if (piOwned) false else it.piConfigForbidden,
                piConfigNotice = if (piOwned) null else it.piConfigNotice,
                piConfigNoticeError = if (piOwned) false else it.piConfigNoticeError,
                piConfigSavedTick = if (piOwned) 0 else it.piConfigSavedTick,
            )
        }
        // 删的正是正在看的那台：退回主机列表（详情已经没有数据源）
        if (_state.value.settingsHostId == id) closeHostSettings()
        if (nextActive.isBlank()) {
            prefs.activeHost = ""
            prefs.clearLegacyConnection()
            prefs.pendingModel = ""
            // 与 selectHost 同口径（P2-b）：不清的话重连后 connect 会把旧路径写回 state.activeCwd。
            prefs.activeCwd = ""
            api = null
            invalidateQueueOps()
            stopSse()
            stopGlobalSse()
            stopLeaseLoop()
            stopSubagentPoll()
            clearUiRequests()
            resetPendingDeltas()
            // 与 selectHost 同一套主机派生复位（R6）：在途列举/搜索/命令缓存/草稿一并作废。
            pathListingJob?.cancel()
            pathListingJob = null
            pathListingSeq += 1
            searchBackfillJob?.cancel()
            searchBackfillJob = null
            searchBackfillQuery = ""
            searchBackfillProgress = initialSearchBackfill("")
            searchBackfillChain += 1
            commandsAt = 0L
            draftsSaveJob?.cancel()
            draftsSaveJob = null
            _drafts.value = emptyMap()
            draftEditsSaveJob?.cancel()
            draftEditsSaveJob = null
            _draftEdits.value = emptyMap()
            lastSeq = 0L
            liveEpoch = null
            sessionRaw = ArrayList()
            olderKeyFloor = OLDER_KEY_BASE
            oldestOverGate.clear()
            lastSessionsFetchAt = 0L
            lastQuietFullFetchAt = 0L
            sentAttachments = emptyMap()
            queuedAttachments = emptyMap()
            pendingOrderRanks.clear()
            _state.update {
                it.copy(
                    configured = false,
                    hosts = emptyList(),
                    activeHostId = "",
                    activeCwd = "",
                    currentId = null,
                    currentTitle = "",
                    messages = emptyList(),
                    streaming = false,
                    statusText = null,
                    error = null,
                    warnBanner = null,
                    loadingHistory = false,
                    historyFromCache = false,
                    historyTruncated = false,
                    loadingMoreHistory = false,
                    contextUsage = null,
                    serverStats = null,
                    showSettings = false,
                    settingsSection = null,
                    // 删的是不是正在看的那台都要退回列表：详情数据已经没地方可读了
                    settingsHostId = null,
                    hostDetail = null,
                    pendingModel = "",
                    sessionModel = null,
                    // 主机派生状态全部归零（R6）：最后一台删掉后任何旧主机的记忆/联想/缓存都不能留在界面上。
                    recentCwds = emptyList(),
                    pinnedSessions = emptyList(),
                    pinnedWorkspaces = emptyList(),
                    workspaceGroups = emptyList(),
                    collapsedWorkspaces = emptySet(),
                    readAt = emptyMap(),
                    processFoldedSessions = emptySet(),
                    home = null,
                    pathListing = PathListing(),
                    models = emptyList(),
                    thinkingLevel = "medium",
                    thinkingLevels = listOf("off", "low", "medium", "high"),
                    commands = emptyList(),
                    plugins = null,
                    pluginsError = null,
                    pluginsHostId = null,
                    pluginsLoading = false,
                    pluginSearchResults = emptyList(),
                    pluginSearchLoading = false,
                    pluginSearchError = null,
                    pluginActionBusy = false,
                    pluginActionNotice = null,
                    pluginActionError = null,
                    reachSuggestions = null,
                    reachLoading = false,
                    reachError = null,
                    reachNextStep = null,
                    reachListen = null,
                    addressPrefill = "",
                    firstRunReach = null,
                    probesByHost = emptyMap(),
                    addressProbes = emptyList(),
                    adminStatus = null,
                    adminError = null,
                    adminLoading = false,
                    adminProgress = null,
                    adminNotice = null,
                    adminNoticeError = false,
                    adminForHost = null,
                    piConfigHostId = null,
                    piConfig = null,
                    piConfigLoading = false,
                    piConfigSaving = false,
                    piConfigError = null,
                    piConfigForbidden = false,
                    piConfigNotice = null,
                    piConfigNoticeError = false,
                    piConfigSavedTick = 0,
                    serverUpdateNotice = null,
                    sessionEntries = null,
                    rewindPicker = null,
                    rewindConfirm = null,
                    marks = emptyList(),
                    marksTruncated = false,
                    sharePreview = null,
                    sharePreviewPath = null,
                    shareFile = null,
                    exporting = false,
                    downloadJob = null,
                    showFileBrowser = false,
                    fileList = null,
                    fileListLoading = false,
                    fileListError = null,
                    fileBrowserRoot = null,
                    fileSheet = null,
                    serverOk = false,
                    pairingState = PairingState.Idle,
                    deviceId = "",
                    pairedAt = 0L,
                ).rekeyAttachments()
            }
            return
        }
        if (wasActive) {
            // activeHost 已落盘；selectHost 的「同 id 不切」检查读的是 UiState（还是被删的旧 id），不会误早退。
            selectHost(nextActive)
        } else {
            _state.update { it.copy(hosts = prefs.hosts, activeHostId = prefs.activeHost) }
        }
    }

    /** 删主机时清掉它按主机分的磁盘缓存目录（会话历史缓存 + 图片缓存，R6 D7 / G8）；失败不影响删主机。 */
    private fun clearHostCacheDirs(hostId: String) {
        val app = getApplication<Application>()
        val dirs = hostCacheDirPaths(app.filesDir, app.cacheDir, hostId)
        viewModelScope.launch(Dispatchers.IO) {
            dirs.forEach { dir -> runCatching { dir.deleteRecursively() } }
        }
    }

    /**
     * 全部测速（F1）：并发 `GET /v1/health` → 写延迟徽标 → 按 [pickAddress] 决定是否切生效地址。
     * 触发点只剩两个（§2.7 P0-4 A6）：进设置页（[openSettings]）一次 + 用户点「全部测速」/
     * [saveConfig]。原来 App ON_RESUME 的全局探活已删 —— 它是「用户没点任何东西却被切地址」的主因。
     */
    fun probeAllAddresses() {
        if (_state.value.probingAddresses) return
        // 候选集只来自**激活主机**自己那份地址表（`addresses.<id>`，P1-1）；空表才回退它的生效地址。
        val urls = _state.value.hostAddresses
            .ifEmpty { listOf(normalizeBaseUrl(prefs.baseUrl)) }
            .filter { it.isNotBlank() }
        if (urls.isEmpty()) return
        // 测速是异步的：结果回来时用户可能已经切到另一台主机。世代号变了就整轮丢弃，
        // 绝不能让 A 的最快地址写进 B 的 `prefs.baseUrl`（P1-1 的静默改写就是从这里来的）。
        val epoch = hostEpoch
        _state.update { it.copy(probingAddresses = true) }
        // 详情页开着这台主机时，测速徽标也要跟着转/落定
        _state.update { st ->
            st.copy(hostDetail = st.hostDetail?.let { d -> if (d.isActive) d.copy(probing = true) else d })
        }
        viewModelScope.launch {
            val probes = runCatching { probeAddresses(urls, prefs.config().token) }
                .getOrDefault(emptyList())
            if (epoch != hostEpoch) return@launch
            _state.update { st ->
                val byHost = mergeHostProbes(st.probesByHost, st.activeHostId, probes)
                val merged = hostProbes(byHost, st.activeHostId)
                st.copy(
                    probingAddresses = false,
                    probesByHost = byHost,
                    addressProbes = merged,
                )
            }
            refreshOpenHostDetail()
            if (probes.isEmpty()) return@launch
            val picked = pickAddress(probes, prefs.baseUrl, prefs.autoAddress)
            if (epoch != hostEpoch) return@launch
            if (normalizeBaseUrl(picked) != normalizeBaseUrl(prefs.baseUrl)) selectHostAddress(picked)
        }
    }

    /**
     * 「智能推荐连接地址」（§2.7）：拉 `/v1/reach` → 对**全部**候选做手机侧探测（复用 [probeAddresses]）
     * → [recommendAddresses] 排序 → 把默认推荐项写进 [UiState.addressPrefill]（只填输入框）。
     *
     * 为什么不自动切：PLAN §1.5 硬约束「从不静默切换生效地址」。推荐只降低「该填哪个 IP」的门槛。
     * 旧服务端是 404 → 明确提示升级（其余失败原样显示服务端/网络错误）。
     */
    fun loadReachSuggestions() {
        if (_state.value.reachLoading) return
        if (!prefs.hasConfig()) {
            _state.update { it.copy(reachSuggestions = null, reachError = Strings.t("vm.noServerConfig")) }
            return
        }
        _state.update { it.copy(reachLoading = true, reachError = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { ensureApi().reach() } }
            result.onSuccess { info ->
                val urls = info.candidates.map { normalizeBaseUrl(it.url) }.filter { it.isNotBlank() }
                val probes = if (urls.isEmpty()) {
                    emptyList()
                } else {
                    withContext(Dispatchers.IO) {
                        runCatching { probeAddresses(urls, prefs.config().token) }.getOrDefault(emptyList())
                    }
                }
                val suggestions = recommendAddresses(info.candidates, probes, prefs.baseUrl, prefs.hostAddresses)
                _state.update {
                    it.copy(
                        reachLoading = false,
                        reachSuggestions = suggestions,
                        reachError = null,
                        reachNextStep = info.nextStep,
                        reachListen = info.listen,
                        firstRunReach = info,
                        // 只把「推荐且不是当前地址」的填进输入框：推荐=当前时填了也没意义（用户在用它）。
                        addressPrefill = suggestions.firstOrNull { s -> s.recommended && !s.current }?.url ?: "",
                    )
                }
            }.onFailure { err ->
                val msg = if (err is HubHttpException && err.code == 404) {
                    Strings.t("vm.reachUnsupported")
                } else {
                    err.message ?: Strings.t("vm.fetchFailed")
                }
                _state.update { it.copy(reachLoading = false, reachSuggestions = null, reachError = msg, reachNextStep = null) }
            }
        }
    }

    /**
     * 只拉 `/v1/reach` 的 `listen`（运维卡要显示「服务端监听在哪」，但不该顺带跑一轮手机侧测速）。
     * 失败静默：运维卡本来就允许没有这一行（旧服务端还能从 `/v1/admin/status` 拿别的）。
     */
    fun loadReachListen() {
        if (!prefs.hasConfig()) return
        if (_state.value.reachLoading) return
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) { runCatching { ensureApi().reach() }.getOrNull() } ?: return@launch
            _state.update {
                it.copy(
                    reachListen = info.listen,
                    reachNextStep = info.nextStep ?: it.reachNextStep,
                    firstRunReach = info,
                )
            }
        }
    }

    /** 采纳一条建议：**只**加进地址表（§2.7 P0-4 A5：不测速、不切换）。 */
    fun adoptReachSuggestion(raw: String) {
        addHostAddressEntry(raw)
        _state.update { st -> st.copy(reachSuggestions = st.reachSuggestions?.filterNot { it.url == normalizeBaseUrl(raw) }) }
    }

    /** 「加入并切换」：用户显式点了才改生效地址（加地址 + 选用两步，各走自己的入口）。 */
    fun addAndSwitchAddress(raw: String) {
        addHostAddressEntry(raw)
        selectHostAddress(raw)
        _state.update { st -> st.copy(reachSuggestions = st.reachSuggestions?.filterNot { it.url == normalizeBaseUrl(raw) }) }
    }

    fun dismissReachSuggestions() {
        _state.update { it.copy(reachSuggestions = null, reachError = null, reachNextStep = null, reachListen = null) }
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
            _state.update { it.copy(pairingState = PairingState.Error(Strings.t("vm.pairCodeFormat"))) }
            return
        }
        val url = withDefaultPort(normalizeBaseUrl(baseUrl), prefs.defaultPort)
        if (url.isBlank()) {
            _state.update { it.copy(pairingState = PairingState.Error(Strings.t("vm.fillServerFirst"))) }
            return
        }
        // 配对用的地址只留在局部变量里（§2.7 P0-5）：输错码时不能把生效地址改了却不重连。
        // claim 在途时用户可能切主机（P1-1b）：记下发起时的世代与目标主机，写盘前比对，不等就丢弃。
        val epoch = hostEpoch
        val targetHostId = prefs.activeHostProfile()?.id.orEmpty()
        _state.update {
            it.copy(
                pairingState = PairingState.Pairing,
                pairingForHost = targetHostId.ifBlank { null },
                // 上一次「保存并连接」留下的红字先擦掉：否则它会与配对卡片的失败文案同时出现
                error = null,
            )
        }
        pairingJob = viewModelScope.launch {
            try {
                val token = newDeviceToken()
                val claim = withContext(Dispatchers.IO) {
                    HubApi(prefs.config().copy(baseUrl = url)).claimPair(
                        code = digits,
                        name = prefs.deviceName,
                        platform = devicePlatformTag(),
                        token = token,
                    )
                }
                completePairing(
                    claim.deviceId, token, claim.deviceName ?: prefs.deviceName, url, epoch, targetHostId,
                    claim.tlsFingerprint,
                )
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                // 失败信息只进配对状态（卡片里渲染一处）；不写 st.error，避免同一条红字出现两遍
                _state.update { it.copy(pairingState = PairingState.Error(pairingErrorMessage(err, url)), error = null) }
            }
        }
    }

    /**
     * 配对成功之后才落生效地址（§2.7 P0-5）：配对用的地址收进地址表并**真正**连上去
     * （[applyEffectiveAddress] 会重建 api + 重订阅 SSE，不会再出现「地址变了但 api 还是旧的」）。
     *
     * [tlsFingerprint] 与 [completePairingFor] 同口径（PLAN tls-pinning-r1 §2）：首连页配对也要把
     * 指纹落盘（否则第一次从连接页配上的主机永远不 pin），同样只在 [switchedAway] 守卫之后写。
     */
    private suspend fun completePairing(
        deviceId: String,
        deviceToken: String,
        deviceName: String,
        baseUrl: String,
        epoch: Int,
        targetHostId: String,
        tlsFingerprint: String? = null,
    ) {
        // 配对是异步的（claim 请求 + 用户可能在等的时候点了另一台「使用」）：世代或目标主机变了就
        // 整份丢弃 —— 否则 A 的地址与配对令牌会被写进 B 的档案（P1-1b，持久且不可撤销）。
        // 例外（终验 P2）：首连页起手没有主机时，`claim` 在途期间用户点了「保存连接」会建出同一地址的
        // default 主机并自增世代 —— 那不是「切走」，不能把真实成功的配对丢掉（服务端会留孤儿设备）。
        val activeHost = prefs.activeHostProfile()
        val targetStillCurrent = when {
            targetHostId.isNotBlank() -> activeHost?.id.orEmpty() == targetHostId
            activeHost == null -> true // 还没有任何主机：走下面的建档分支
            else -> pairingTargetStillCurrent(targetHostId, activeHost.id, activeHost.baseUrl, baseUrl)
        }
        val switchedAway = if (targetStillCurrent && targetHostId.isBlank()) {
            false // 首建主机/同地址保存会自增世代，这是本次配对自己造成的
        } else {
            epoch != hostEpoch || !targetStillCurrent
        }
        if (switchedAway) {
            _state.update {
                it.copy(
                    pairingState = PairingState.Idle,
                    warnBanner = Strings.t("vm.pairHostSwitched"),
                    warnLevel = BannerLevel.WARN,
                )
            }
            return
        }
        // 6 位码配对成功也是「连上一台新机器」（复核 P2-4）：没有主机档案时按 [saveConfig] 同一口径
        // 建第一台 default 主机 —— 否则两把凭据/地址会落进 legacy 键、合并页一直显示「还没有主机」。
        if (prefs.hosts.isEmpty()) {
            val url = withDefaultPort(normalizeBaseUrl(baseUrl), prefs.defaultPort)
            if (url.isNotBlank()) {
                val host = HostProfile(DEFAULT_HOST_ID, labelFromUrl(url), url, normalizeCwd(prefs.cwd))
                prefs.hosts = listOf(host)
                prefs.activeHost = host.id
            }
        }
        // 刚建出主机时把 legacy 地址表搬给它（P2-d，幂等；必须在下面的 hostAddresses 写入之前）。
        prefs.migrateLegacyHostAddressesIfNeeded()
        // 先建主机再写凭据：`deviceToken` 的 setter 按激活主机落 `deviceToken.<id>`。
        prefs.deviceId = deviceId
        prefs.deviceToken = deviceToken
        prefs.deviceName = deviceName
        prefs.pairedAt = System.currentTimeMillis()
        // 指纹跟着凭据一起落（PLAN tls-pinning-r1 §2）：首连页配对同样要 pin，空 = 明文主机不 pin。
        // 已在 [switchedAway] 守卫之后：在途期间切了主机的那份配对在上面就整份丢弃了。
        tlsFingerprint?.trim()?.takeIf { it.isNotEmpty() }?.let { prefs.setTlsFingerprint(prefs.activeHost, it) }
        prefs.hostAddresses = addHostAddress(prefs.hostAddresses, baseUrl)
        refreshHostsMeta()
        _state.update {
            it.copy(
                pairingState = PairingState.Paired,
                deviceId = deviceId,
                deviceName = deviceName,
                pairedAt = prefs.pairedAt,
                configured = prefs.hasConfig() || prefs.hosts.isNotEmpty(),
                hosts = prefs.hosts,
                activeHostId = prefs.activeHost,
                token = prefs.token,
                hostAddresses = prefs.hostAddresses,
            )
        }
        applyEffectiveAddress(baseUrl)
    }

    fun unpairLocal() {
        pairingJob?.cancel()
        pairingJob = null
        prefs.deviceId = ""
        prefs.deviceToken = ""
        prefs.pairedAt = 0L
        refreshHostsMeta()
        api = null
        _state.update {
            it.copy(
                pairingState = PairingState.Idle,
                deviceId = "",
                pairedAt = 0L,
                configured = prefs.hasConfig() || prefs.hosts.isNotEmpty(),
                serverOk = false,
                error = null,
            )
        }
        if (prefs.hasConfig()) connect(silent = true)
    }

    /**
     * 服务端错误码 → 中文人话（PLAN auth-simple §1.2 的 claim 错误码）。
     *
     * [url] = **本次配对的目标地址**（不是激活主机地址）：从非当前主机的详情页配对时，
     * 报错里说「连不上 <另一台>」会把人指错方向。
     */
    private fun pairingErrorMessage(err: Throwable, url: String): String = when (err) {
        is HubHttpException -> when (err.errorCode) {
            ProtocolConst.ERROR_INVALID_CODE -> Strings.t("error.invalid_code")
            ProtocolConst.ERROR_CODE_USED -> Strings.t("error.code_used")
            ProtocolConst.ERROR_CODE_EXPIRED -> Strings.t("error.code_expired")
            ProtocolConst.ERROR_CODE_LOCKED -> Strings.t("error.code_locked")
            ProtocolConst.ERROR_RATE_LIMITED -> Strings.t("error.rate_limited")
            ProtocolConst.ERROR_INVALID_NAME, ProtocolConst.ERROR_INVALID_PLATFORM ->
                Strings.t("error.invalid_name")
            else -> Strings.errorText(err.errorCode, err.message ?: Strings.t("error.client.pairingFailed"))
        }
        is java.net.UnknownHostException -> Strings.t("vm.connectUnknownHost")
        is java.net.ConnectException -> Strings.t("vm.connectRefused")
        // 超时/链路中断：OkHttp 的原文（`failed to connect to /1.2.3.4 (port …) from … after 12000ms`）
        // 在手机上要占两行，也不告诉人下一步做什么——换成中文短句 + 当前地址。
        is java.net.SocketTimeoutException, is java.io.InterruptedIOException ->
            Strings.t("vm.connectTimeout", "url" to normalizeBaseUrl(url))
        // TLS 指纹不符（PLAN tls-pinning-r1 §2）：安全事件，原样透出，绝不进下面的「连不上」截断分支。
        is HubTlsPinException -> err.message ?: Strings.t("vm.tlsPinMismatch")
        is java.io.IOException ->
            Strings.t("vm.connectDetail", "url" to normalizeBaseUrl(url), "detail" to (err.message?.take(60) ?: Strings.t("vm.networkError")))
        else -> err.message ?: Strings.t("error.client.pairingFailed")
    }

    /**
     * 401 设备鉴权错误的可操作提示（旧签名设备被吊销时仍会遇到）。
     * 其余错误返回 null，由调用方用原消息。
     */
    private fun deviceAuthHint(err: Throwable): String? {
        val http = err as? HubHttpException ?: return null
        if (http.code != 401) return null
        return when (http.errorCode) {
            ProtocolConst.ERROR_DEVICE_REVOKED -> Strings.t("error.device_revoked")
            ProtocolConst.ERROR_BAD_SIGNATURE -> Strings.t("error.bad_signature")
            else -> null
        }
    }

    fun openSettings() {
        _state.update {
            it.copy(showSettings = true, showAbout = false, showTutorial = false, settingsSection = null, error = null)
        }
        // 地址测速的唯一自动触发点（§2.7 P0-4 A6）：以前在 App ON_RESUME，每回前台都可能把用户
        // 手动选的地址换回去；改成「进设置页测一次」，用户能看见这一轮结果。
        probeAllAddresses()
        // 打开设置页顺带按 isUpdateDue 做一次**静默**检查：失败只写进「关于」的结果行 / 首页提示行。
        maybeAutoCheckUpdate()
        // 缓存用量随设置页打开刷新（别让「已缓存 N 个会话」停在旧数字）
        refreshCacheStats()
        // 设置首页直接挂 SettingsHostSwitcher：配对徽标进页即从 prefs 重算（缺刷新会全员「未配对」）。
        refreshHostsMeta()
    }

    /**
     * 设置首页 → 某一类二级页；[id] 见 Settings.kt 的 `SETTINGS_SECTION_*`。
     * 分类 id 只来自 `SETTINGS_CATEGORIES`（`settingsSection` 不持久化），所以这里不做旧路由归一：
     * 认不出的 id 由 SettingsScreen 的 `else ->` 落回设置首页。
     */
    fun openSettingsSection(id: String) {
        val section = id.takeIf { candidate -> SETTINGS_CATEGORIES.any { it.id == candidate } }
        // 换分类就退出第三层（主机详情只属于「连接与配对」）：否则关了设置再进会停在旧主机的详情。
        _state.update { it.copy(settingsSection = section, settingsHostId = null, hostDetail = null) }
        // 主机列表的配对徽标（pairedAt）随分类打开刷一次：配对/解除都只写 prefs，徽标要跟上。
        if (section == SETTINGS_SECTION_CONNECTION) refreshHostsMeta()
    }

    /** 二级页 → 设置首页（返回键与「‹ 设置」同一个入口）。 */
    fun closeSettingsSection() {
        // 同时退第三层：不然下次点进「连接与配对」会直接停在旧主机的详情。
        _state.update { it.copy(settingsSection = null, settingsHostId = null, hostDetail = null) }
    }

    /* ------------------ 设置第三层：主机详情（PLAN host-settings-r1 §2.2） ------------------ */

    /** 主机列表 → 某台主机的详情（第三层）：载入这一台的快照，并拉它的运维状态。 */
    fun openHostSettings(hostId: String) {
        val host = prefs.hosts.firstOrNull { it.id == hostId } ?: return
        _state.update {
            it.copy(
                settingsSection = SETTINGS_SECTION_CONNECTION,
                settingsHostId = host.id,
                hostDetail = detailFor(host),
            )
        }
        // 运维并入详情页：进来就拉这一台（旧服务端 404 → 页面提示升级，不打扰别的页）
        loadAdminStatusFor(host.id)
        refreshHostsMeta()
    }

    /** 主机详情 → 主机列表（不清 settingsSection：还在「连接与配对」里）。 */
    fun closeHostSettings() {
        _state.update { it.copy(settingsHostId = null, hostDetail = null) }
    }

    /** 主机列表 / 详情徽标：每台读一次 `pairedAt.<id>`（缺 / 0 = 未配对）。 */
    fun refreshHostsMeta() {
        val pairedAt = hostPairedAtMap(prefs.hosts) { hostId -> prefs.hostPairedAtOf(hostId) }
        _state.update { it.copy(hostPairedAt = pairedAt) }
    }

    /** 详情页快照：这一台的标签/地址/目录 + 地址表与配对态（测速结果只借激活主机那份）。 */
    private fun detailFor(host: HostProfile): HostDetailState {
        val isActive = host.id == _state.value.activeHostId
        return HostDetailState(
            hostId = host.id,
            label = host.label,
            baseUrl = normalizeBaseUrl(host.baseUrl),
            cwd = host.cwd,
            addresses = prefs.hostAddressesOf(host.id).ifEmpty { listOf(normalizeBaseUrl(host.baseUrl)) },
            // R7：每台主机按地址合并的最新结果（重进/切地址/刷新都读同一份，不再丢回旧的 addressProbes）。
            probes = hostProbes(_state.value.probesByHost, host.id),
            probing = if (isActive) _state.value.probingAddresses else (_state.value.hostDetail?.takeIf { it.hostId == host.id }?.probing == true),
            pairedAt = prefs.hostPairedAtOf(host.id),
            deviceId = prefs.hostDeviceIdOf(host.id),
            deviceName = prefs.hostDeviceNameOf(host.id),
            isActive = isActive,
            tlsFingerprint = prefs.tlsFingerprint(host.id),
        )
    }

    /** 详情页数据跟着 prefs 刷新（改名/地址/配对/解除后调）；没开着就什么都不做。 */
    private fun refreshOpenHostDetail() {
        val id = _state.value.settingsHostId ?: return
        val host = prefs.hosts.firstOrNull { it.id == id }
        _state.update { it.copy(hostDetail = host?.let { h -> detailFor(h) }) }
    }

    /** 目标主机的 API：激活主机走 [ensureApi]（复用缓存）；其它主机现建，**不**换掉全局 `api`。 */
    private fun apiFor(hostId: String): HubApi =
        if (hostId == _state.value.activeHostId) ensureApi() else HubApi(prefs.configFor(hostId))

    /** 只改档案（不动连接/SSE）：非激活主机的地址、目录变更走这里。 */
    private fun updateHostProfile(host: HostProfile) {
        prefs.hosts = prefs.hosts.map { if (it.id == host.id) host else it }
        _state.update { it.copy(hosts = prefs.hosts) }
    }

    /** 详情页地址表：添加一条（只落这一台的 `addresses.<id>`，不切生效地址）。 */
    fun addDetailAddress(raw: String) {
        val id = _state.value.settingsHostId ?: return
        if (prefs.hosts.none { it.id == id }) return
        val url = normalizeBaseUrl(withDefaultPort(raw, prefs.defaultPort))
        if (url.isBlank()) return
        val list = addHostAddress(prefs.hostAddressesOf(id), url)
        prefs.setHostAddressesOf(id, list)
        // 激活主机的地址表就是「连接与配对」那张（同一存储 `addresses.<id>`），状态跟上
        if (id == _state.value.activeHostId) _state.update { it.copy(hostAddresses = list) }
        refreshOpenHostDetail()
    }

    /** 详情页地址表：选用一条。非激活主机只改它的档案 baseUrl（不碰 api / SSE）。 */
    fun selectDetailAddress(raw: String) {
        val id = _state.value.settingsHostId ?: return
        val host = prefs.hosts.firstOrNull { it.id == id } ?: return
        val url = normalizeBaseUrl(raw)
        if (url.isBlank()) return
        val list = addHostAddress(prefs.hostAddressesOf(id), url)
        prefs.setHostAddressesOf(id, list)
        if (id == _state.value.activeHostId) {
            _state.update { it.copy(hostAddresses = list) }
            // 生效地址的唯一写入口（重建 api + 重订阅 SSE 都在里面）
            selectHostAddress(url)
        } else {
            updateHostProfile(host.copy(baseUrl = url))
        }
        refreshOpenHostDetail()
    }

    /** 详情页地址表：就地改一条（手滑写错 IP）；改的是该主机的生效地址才重连。 */
    fun editDetailAddress(old: String, next: String) {
        val id = _state.value.settingsHostId ?: return
        val host = prefs.hosts.firstOrNull { it.id == id } ?: return
        val from = normalizeBaseUrl(old)
        val to = normalizeBaseUrl(withDefaultPort(next, prefs.defaultPort))
        if (to.isBlank() || from == to) return
        // 先摘掉旧条目再加新条目：addHostAddress 负责去重与保序
        val list = addHostAddress(prefs.hostAddressesOf(id).filterNot { normalizeBaseUrl(it) == from }, to)
        if (list.isEmpty()) return
        prefs.setHostAddressesOf(id, list)
        val wasEffective = normalizeBaseUrl(host.baseUrl) == from
        if (id == _state.value.activeHostId) {
            _state.update {
                it.copy(
                    hostAddresses = list,
                    addressProbes = it.addressProbes.filterNot { p -> normalizeBaseUrl(p.url) == from },
                    probesByHost = removeHostAddressProbes(it.probesByHost, it.activeHostId, listOf(from)),
                )
            }
            if (wasEffective) applyEffectiveAddress(to)
        } else {
            _state.update { it.copy(probesByHost = removeHostAddressProbes(it.probesByHost, id, listOf(from))) }
            if (wasEffective) updateHostProfile(host.copy(baseUrl = to))
        }
        refreshOpenHostDetail()
    }

    /** 详情页地址表：删一条（删的是该主机生效地址就切到表里下一条）。 */
    fun removeDetailAddress(raw: String) {
        val id = _state.value.settingsHostId ?: return
        val host = prefs.hosts.firstOrNull { it.id == id } ?: return
        val url = normalizeBaseUrl(raw)
        val list = prefs.hostAddressesOf(id).map { normalizeBaseUrl(it) }
            .filter { it.isNotBlank() && it != url }
        if (list.isEmpty()) return
        prefs.setHostAddressesOf(id, list)
        val wasEffective = normalizeBaseUrl(host.baseUrl) == url
        if (id == _state.value.activeHostId) {
            _state.update {
                it.copy(
                    hostAddresses = list,
                    addressProbes = it.addressProbes.filterNot { p -> normalizeBaseUrl(p.url) == url },
                    probesByHost = removeHostAddressProbes(it.probesByHost, it.activeHostId, listOf(url)),
                )
            }
            if (wasEffective) selectHostAddress(list.first())
        } else {
            _state.update { it.copy(probesByHost = removeHostAddressProbes(it.probesByHost, id, listOf(url))) }
            if (wasEffective) updateHostProfile(host.copy(baseUrl = list.first()))
        }
        refreshOpenHostDetail()
    }

    /** 详情页「全部测速」：只跑这一台的地址表，结果按 (hostId,address) 合并写回唯一真源（不切生效地址）。 */
    fun probeDetailAddresses() {
        val id = _state.value.settingsHostId ?: return
        if (_state.value.hostDetail?.probing == true) return
        val urls = prefs.hostAddressesOf(id).filter { it.isNotBlank() }
        if (urls.isEmpty()) return
        val token = prefs.configFor(id).token
        viewModelScope.launch {
            _state.update {
                it.copy(hostDetail = it.hostDetail?.takeIf { d -> d.hostId == id }?.copy(probing = true) ?: it.hostDetail)
            }
            val probes = runCatching { probeAddresses(urls, token) }.getOrDefault(emptyList())
            // 串台防线：在途期间关了详情/换了目标主机 ⇒ 整轮丢弃（不写到别人家的详头上）
            if (_state.value.settingsHostId != id) return@launch
            _state.update { st ->
                // R7：按 (hostId,address) 合并写回 probesByHost（唯一真源）；激活主机同步 addressProbes，
                // 详情页快照也写合并后的该主机表 —— 切地址/刷新/重进都读同一份，不串旧值。
                val byHost = mergeHostProbes(st.probesByHost, id, probes)
                val merged = hostProbes(byHost, id)
                st.copy(
                    probesByHost = byHost,
                    addressProbes = if (id == st.activeHostId) merged else st.addressProbes,
                    hostDetail = st.hostDetail?.takeIf { d -> d.hostId == id }?.copy(probing = false, probes = merged) ?: st.hostDetail,
                )
            }
        }
    }

    /** 详情页「令牌（高级/回退）」：写 `token.<id>`；激活主机立即重建 api 并重连。 */
    fun setHostTokenFor(hostId: String, token: String) {
        if (prefs.hosts.none { it.id == hostId }) return
        prefs.setHostToken(hostId, token)
        if (hostId == _state.value.activeHostId) {
            _state.update { it.copy(token = prefs.token, configured = prefs.hasConfig() || prefs.hosts.isNotEmpty()) }
            // 走生效地址唯一入口：api 缓存的是旧凭据（ensureApi 只按 HubConfig 相等复用）⇒ 它重建 api + 重连，
            // 并在末尾按当前会话重订阅 SSE（401 停订后改对令牌，事件流要跟着活过来，不只是会话列表）。
            applyEffectiveAddress(prefs.baseUrl, silent = true)
        }
    }

    /** 详情页「令牌」输入框的初值：只读这一次明文（令牌不进 [UiState] 的原因见 [HostDetailState]）。 */
    fun hostTokenOf(hostId: String): String = prefs.hostTokenOf(hostId)

    /** 详情页「默认工作目录」：只改这一台的档案；激活主机同时重连（不重启会话）。 */
    fun setHostCwdFor(hostId: String, cwd: String) {
        if (prefs.hosts.none { it.id == hostId }) return
        val resolved = resolveHomePath(cwd, _state.value.home).trim()
        val normalized = if (resolved.startsWith("/")) normalizeCwd(resolved) else ""
        prefs.setHostCwd(hostId, normalized)
        _state.update { it.copy(hosts = prefs.hosts) }
        if (hostId == _state.value.activeHostId) {
            api = null
            _state.update { it.copy(cwd = normalized) }
            connect(silent = true)
        }
        refreshOpenHostDetail()
    }

    /**
     * 详情页「证书指纹（自签 HTTPS 用）」（PLAN tls-pinning-r1 §2）：自签主机**先有指纹才能连**，
     * 这是用户手填的唯一入口（配对请求本身也要 pin 才握手得过）。
     *
     * - 空串 = 清除（回到「不 pin」，例如换回公网反代域名证书）；
     * - `TlsPin.toPin` 解析不出来就**不写盘**（写进去只会让下次连接必然失败还看不出原因）；
     * - 激活主机写完立即重建 api（指纹是 HubConfig 的一部分，`ensureApi` 按配置相等复用，不重建不生效）。
     */
    fun setHostTlsFingerprint(hostId: String, raw: String) {
        if (prefs.hosts.none { it.id == hostId }) return
        val text = raw.trim()
        // 非法格式保持原值：宁可「没生效」也不能落一个永远连不上的值。
        if (text.isNotEmpty() && TlsPin.toPin(text) == null) return
        prefs.setTlsFingerprint(hostId, text)
        refreshOpenHostDetail()
        if (hostId == _state.value.activeHostId) {
            // 走生效地址唯一入口：`api` 缓存的是旧配置 ⇒ 它重建 api + 重连 + 重订阅 SSE，pin 立刻生效。
            applyEffectiveAddress(prefs.baseUrl, silent = true)
        }
    }

    /** 详情页「配对」：用 6 位码给**这一台**配对（地址取它的地址表首项）；不自动切主机。 */
    fun claimPairingFor(hostId: String, code: String) {
        val host = prefs.hosts.firstOrNull { it.id == hostId } ?: return
        if (pairingJob?.isActive == true) return
        val digits = code.filter { it.isDigit() }.take(6)
        if (digits.length != 6) {
            _state.update { it.copy(pairingState = PairingState.Error(Strings.t("vm.pairCodeFormat"))) }
            return
        }
        val url = withDefaultPort(normalizeBaseUrl(prefs.hostAddressesOf(host.id).firstOrNull() ?: host.baseUrl), prefs.defaultPort)
        if (url.isBlank()) {
            _state.update { it.copy(pairingState = PairingState.Error(Strings.t("vm.noHostAddress"))) }
            return
        }
        val token = newDeviceToken()
        val epoch = hostEpoch
        _state.update {
            it.copy(
                pairingState = PairingState.Pairing,
                pairingForHost = hostId,
                // 上一次「保存并连接」留下的红字先擦掉：否则与配对卡片的失败文案同时出现
                error = null,
            )
        }
        pairingJob = viewModelScope.launch {
            try {
                val claim = withContext(Dispatchers.IO) {
                    // 目标主机自己的配置（地址换成它的地址表首项）：非激活主机绝不借 api 的凭据
                    HubApi(prefs.configFor(hostId).copy(baseUrl = url)).claimPair(
                        code = digits,
                        name = prefs.hostDeviceNameOf(hostId),
                        platform = devicePlatformTag(),
                        token = token,
                    )
                }
                completePairingFor(
                    hostId, claim.deviceId, token, claim.deviceName ?: prefs.hostDeviceNameOf(hostId), url, epoch,
                    claim.tlsFingerprint,
                )
            } catch (err: CancellationException) {
                throw err
            } catch (err: Exception) {
                _state.update { it.copy(pairingState = PairingState.Error(pairingErrorMessage(err, url)), error = null) }
            }
        }
    }

    /**
     * 按主机的配对落盘（串台防线与 [completePairing] 同口径）：写盘前比对世代号与目标主机
     * 是否还在名单里，不等就整份丢弃 —— 绝不让 A 的配对令牌落进 B。
     *
     * [tlsFingerprint] = claim 响应里的证书指纹（PLAN tls-pinning-r1 §2），明文主机为 null。写入
     * **必须**在同一道世代守卫之后：在途期间切了主机就不能把 A 的指纹落给 B。用户主动重新配对
     * 拿到不同指纹时直接覆盖（那是用户自己换了证书/换了机器，允许更新）。
     */
    private fun completePairingFor(
        hostId: String,
        deviceId: String,
        deviceToken: String,
        deviceName: String,
        baseUrl: String,
        epoch: Int,
        tlsFingerprint: String? = null,
    ) {
        if (epoch != hostEpoch || prefs.hosts.none { it.id == hostId }) {
            _state.update {
                it.copy(
                    pairingState = PairingState.Idle,
                    warnBanner = Strings.t("vm.pairHostSwitched"),
                    warnLevel = BannerLevel.WARN,
                )
            }
            return
        }
        prefs.saveHostPairing(hostId, deviceId, deviceToken, deviceName, System.currentTimeMillis())
        tlsFingerprint?.trim()?.takeIf { it.isNotEmpty() }?.let { prefs.setTlsFingerprint(hostId, it) }
        val url = withDefaultPort(normalizeBaseUrl(baseUrl), prefs.defaultPort)
        if (url.isNotBlank()) {
            prefs.setHostAddressesOf(hostId, addHostAddress(prefs.hostAddressesOf(hostId), url))
        }
        refreshHostsMeta()
        if (hostId == _state.value.activeHostId) {
            // 激活主机：这对凭据就是当前连接凭据 ⇒ 重建 api 并按配对地址连上去
            api = null
            _state.update {
                it.copy(
                    pairingState = PairingState.Paired,
                    deviceId = prefs.hostDeviceIdOf(hostId),
                    deviceName = prefs.hostDeviceNameOf(hostId),
                    pairedAt = prefs.hostPairedAtOf(hostId),
                    configured = prefs.hasConfig() || prefs.hosts.isNotEmpty(),
                    token = prefs.token,
                    hostAddresses = prefs.hostAddresses,
                )
            }
            applyEffectiveAddress(url.ifBlank { prefs.baseUrl })
        }
        refreshOpenHostDetail()
    }

    /** 详情页「解除配对」：只清这一台的三键 + 设备令牌；清的是激活主机就按新状态重连。 */
    fun unpairFor(hostId: String) {
        if (prefs.hosts.none { it.id == hostId }) return
        prefs.clearHostPairing(hostId)
        refreshHostsMeta()
        if (hostId == _state.value.activeHostId) {
            pairingJob?.cancel()
            pairingJob = null
            api = null
            _state.update {
                it.copy(
                    pairingState = PairingState.Idle,
                    deviceId = "",
                    pairedAt = 0L,
                    configured = prefs.hasConfig() || prefs.hosts.isNotEmpty(),
                    serverOk = false,
                    error = null,
                )
            }
            if (prefs.hasConfig()) connect(silent = true)
        } else {
            _state.update { it.copy(hosts = prefs.hosts) }
        }
        refreshOpenHostDetail()
    }

    /** 主题模式（§2.7 P0-2）：落盘 + 立即生效（AppRoot 的 PiTheme(dark = ...) 读它）。 */
    fun setThemeMode(mode: String) {
        val normalized = when (mode) {
            THEME_MODE_LIGHT, THEME_MODE_DARK -> mode
            else -> THEME_MODE_SYSTEM
        }
        prefs.themeMode = normalized
        _state.update { it.copy(themeMode = normalized) }
    }

    /**
     * 语言档位（i18n-r1 §4.4 / §6.6）：落盘 + 立即生效（[Strings] 全局 + `UiState.localeMode`
     * 驱动 AppRoot 的 LocalStrings 重组）。桌面上已烘焙的**一次性提示**（error / warnBanner /
     * statusText / uiNotice / appInfo.error / activeSettings.error）在切档位时清空（PLAN §0.1 裁决）：
     * 它们是上一语言下的成品句子，不重算；此后产生的提示走 `Strings.t`。
     */
    fun setLocaleMode(mode: String) {
        val normalized = Strings.normalizeLocaleMode(mode)
        prefs.localeMode = normalized
        applyLocaleMode(normalized)
        _state.update {
            it.copy(
                localeMode = normalized,
                error = null,
                statusText = null,
                warnBanner = null,
                uiNotice = null,
                appInfo = it.appInfo.copy(error = null),
                activeSettings = it.activeSettings.copy(error = null),
            )
        }
    }

    /** 执行中发送方式（r11 契约 B）：`steer` = 插队（默认）/ `followUp` = 排队；落盘后输入栏 chip 立即跟着变。 */
    fun setStreamingSendMode(mode: String) {
        val normalized = normalizeStreamingSendMode(mode)
        prefs.streamingSendMode = normalized
        _state.update { it.copy(streamingSendMode = normalized) }
    }

    /** 输入栏 chip 的一键切换（插队 ⇄ 排队）：与设置页的 chips 走同一个入口。 */
    fun toggleStreamingSendMode() {
        setStreamingSendMode(
            if (_state.value.streamingSendMode == STREAMING_SEND_FOLLOW_UP) STREAMING_SEND_STEER else STREAMING_SEND_FOLLOW_UP,
        )
    }

    /** 关掉版本变化的一次性提示（§2.7 P1-6）。 */
    fun dismissVersionNotice() {
        _state.update { it.copy(versionNotice = null) }
    }

    /** 关掉服务端更新成功弹窗（R2）。 */
    fun dismissServerUpdateNotice() {
        _state.update { it.copy(serverUpdateNotice = null) }
    }

    /** B-23 首运引导「知道了/关闭」：落盘后不再弹（与 web localStorage 的 dismissed 同语义）。 */
    fun dismissFirstRunGuide() {
        foldPrefs.edit().putBoolean(FIRST_RUN_DISMISSED_KEY, true).apply()
        _state.update { it.copy(firstRunDismissed = true) }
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
            _state.update { it.copy(appInfo = it.appInfo.copy(error = Strings.t("vm.noServerConfig"))) }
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
                // 失败也推进 lastUpdateCheck（§2.7 P1-6）：以前只有成功才记，于是每次进设置页都重查一次。
                val now = System.currentTimeMillis()
                prefs.lastUpdateCheck = now
                _state.update {
                    it.copy(
                        appInfo = it.appInfo.copy(checking = false, error = err.message ?: Strings.t("update.checkFailed"), lastCheckMs = now),
                    )
                }
            }
        }
    }

    fun closeSettings() {
        // 第三层一起清：关了设置再开不该停在旧主机的详情里。
        _state.update {
            it.copy(
                showSettings = false, showAbout = false, showTutorial = false,
                settingsSection = null, settingsHostId = null, hostDetail = null,
            )
        }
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

    /** 本机 `CHANGELOG.md`（assets，gradle `copyChangelog` 生成）→ 版本段；读不到就是空表。 */
    private fun loadChangelogEntries(): List<ChangelogEntry> = runCatching {
        getApplication<Application>().assets.open("CHANGELOG.md").bufferedReader().use { parseChangelog(it.readText()) }
    }.getOrDefault(emptyList())

    /** 本版更新内容（「关于」页与一次性提示共用一份解析结果；不重复读 asset）。 */
    private fun initialVersionNotes(): ChangelogEntry? =
        notesForVersion(loadChangelogEntries(), initialVersionName())

    /**
     * 版本变化的一次性提示（§2.7 P1-6）：prefs 里的 `lastSeenVersion` 与当前 versionName 不等时
     * 生成一条「已更新到 vX，改了什么」+ 本机 CHANGELOG 的前 3 条，并**立刻**把版本写回 prefs。
     */
    private fun initialVersionNotice(): VersionNotice? {
        val version = runCatching { initialVersionName() }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        if (prefs.lastSeenVersion == version) return null
        prefs.lastSeenVersion = version
        val items = notesForVersion(loadChangelogEntries(), version)?.items?.take(3).orEmpty()
        return VersionNotice(version, items)
    }

    private fun initialVersionName(): String {
        val app = getApplication<Application>()
        val pkg = runCatching { app.packageManager.getPackageInfo(app.packageName, 0) }.getOrNull()
        return pkg?.versionName ?: BuildConfig.VERSION_NAME
    }

    /* ---------------------- 服务器运维（§2.3，按主机：PLAN host-settings-r1） ---------------------- */

    /**
     * 拉**这一台**的 `/v1/admin/status`（旧服务端 404 → 提示升级）。
     * 串台防线：回调写状态前比对 [UiState.adminForHost]，期间的响应不盖到别人身上（与 `hostEpoch` 同口径）。
     */
    fun loadAdminStatusFor(hostId: String) {
        if (prefs.hosts.none { it.id == hostId }) return
        if (hostId == _state.value.activeHostId && !prefs.hasConfig()) {
            _state.update {
                val same = it.adminForHost == hostId
                it.copy(
                    adminError = Strings.t("vm.noServerConfig"),
                    adminStatus = null,
                    adminForHost = hostId,
                    adminNotice = if (same) it.adminNotice else null,
                    adminNoticeError = if (same) it.adminNoticeError else false,
                    serverUpdateNotice = if (same) it.serverUpdateNotice else null,
                )
            }
            return
        }
        if (_state.value.adminLoading && _state.value.adminForHost == hostId) return
        _state.update {
            it.copy(
                adminLoading = true,
                adminError = null,
                adminForHost = hostId,
                // 换了一台主机：上一台的 status / progress / notice 都不能挂在这台的运维卡上（同台刷新则保留，避免闪烁）
                adminStatus = if (it.adminForHost == hostId) it.adminStatus else null,
                adminProgress = if (it.adminForHost == hostId) it.adminProgress else null,
                adminNotice = if (it.adminForHost == hostId) it.adminNotice else null,
                adminNoticeError = if (it.adminForHost == hostId) it.adminNoticeError else false,
                serverUpdateNotice = if (it.adminForHost == hostId) it.serverUpdateNotice else null,
            )
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { apiFor(hostId).adminStatus() } }
            // 串台防线：在途时用户可能已去看另一台主机的详情
            if (_state.value.adminForHost != hostId) return@launch
            result.onSuccess { status ->
                _state.update { it.copy(adminLoading = false, adminStatus = status, adminError = null) }
            }.onFailure { err ->
                _state.update {
                    it.copy(adminLoading = false, adminStatus = null, adminError = adminErrorText(err))
                }
            }
        }
    }

    /**
     * 把一步轮询结果写进 UI 状态：还在跑才显示转圈；到终态**必须**清掉 [UiState.adminProgress]
     * （否则按钮永久禁用、转圈永远不消失——2026-12-18 用户报「更新 fail 两次一直卡住没机会刷新」），
     * 结果留在 [UiState.adminNotice] / [UiState.adminNoticeError]。
     */
    private fun applyAdminStep(hostId: String, step: PollStep) {
        if (_state.value.adminForHost != hostId) return
        when {
            step.keepPolling -> _state.update {
                it.copy(adminProgress = step.message, adminNotice = null, adminNoticeError = false)
            }
            step.failed -> _state.update {
                it.copy(adminProgress = null, adminNotice = step.message, adminNoticeError = true)
            }
            else -> _state.update {
                it.copy(adminProgress = null, adminNotice = step.message, adminNoticeError = false)
            }
        }
    }

    /**
     * 重启**这一台**的服务端（§2.3）：`POST /v1/admin/restart` → 轮询 `GET /v1/admin/restart/:id` 直到
     * `state=ready`（新进程已监听）或超时。确认框在 UI 侧（列出 live 会话 + 二次确认）。
     */
    fun restartHubFor(
        hostId: String,
        resumeSessions: List<String>? = null,
        resumePrompts: Map<String, String>? = null,
    ) {
        if (prefs.hosts.none { it.id == hostId }) return
        if (hostId == _state.value.activeHostId && !prefs.hasConfig()) return
        if (_state.value.adminProgress != null && _state.value.adminForHost == hostId) return
        val resume = if (_state.value.adminForHost == hostId) {
            _state.value.adminStatus?.resumeAfterRestart ?: true
        } else {
            true
        }
        // 目标主机的 API 一次建好（非激活主机：HubApi(configFor(id))，绝不借全局 api）
        val target = apiFor(hostId)
        viewModelScope.launch {
            _state.update {
                it.copy(
                    adminProgress = Strings.t("vm.requestingRestart"),
                    adminNotice = null,
                    adminNoticeError = false,
                    adminError = null,
                    adminForHost = hostId,
                )
            }
            val posted = withContext(Dispatchers.IO) {
                runCatching {
                    target.adminRestart(
                        confirm = "restart",
                        resume = resume,
                        reason = "app",
                        resumeSessions = resumeSessions,
                        resumePrompts = resumePrompts,
                    )
                }
            }
            posted.onFailure { err ->
                if (_state.value.adminForHost != hostId) return@launch
                _state.update { it.copy(adminProgress = null, adminError = adminErrorText(err)) }
                return@launch
            }
            val id = posted.getOrThrow().id
            var attempt = 0
            while (true) {
                if (_state.value.adminForHost != hostId) return@launch
                attempt += 1
                val step = restartPollStep(attempt, null)
                applyAdminStep(hostId, step)
                if (!step.keepPolling) break
                delay(ADMIN_POLL_MS)
                val status = withContext(Dispatchers.IO) { runCatching { target.restartStatus(id) } }
                val state = status.getOrNull()?.state
                val polled = restartPollStep(attempt, state, status.exceptionOrNull()?.let(::adminErrorText))
                applyAdminStep(hostId, polled)
                if (!polled.keepPolling) break
            }
            if (_state.value.adminForHost != hostId) return@launch
            _state.update { it.copy(adminLoading = false) }
            loadAdminStatusFor(hostId)
        }
    }

    /** 更新**这一台**的服务端（§2.3）：没开 `PI_HUB_ALLOW_SELF_UPDATE` 时 403 + `hint`，原样显示。 */
    fun updateHubFor(
        hostId: String,
        resumeSessions: List<String>? = null,
        resumePrompts: Map<String, String>? = null,
    ) {
        if (prefs.hosts.none { it.id == hostId }) return
        if (hostId == _state.value.activeHostId && !prefs.hasConfig()) return
        if (_state.value.adminProgress != null && _state.value.adminForHost == hostId) return
        val resume = if (_state.value.adminForHost == hostId) {
            _state.value.adminStatus?.resumeAfterRestart ?: true
        } else {
            true
        }
        val target = apiFor(hostId)
        viewModelScope.launch {
            _state.update {
                it.copy(
                    adminProgress = Strings.t("vm.requestingUpdate"),
                    adminNotice = null,
                    adminNoticeError = false,
                    serverUpdateNotice = null,
                    adminError = null,
                    adminForHost = hostId,
                )
            }
            // R8：先问目标主机 `/v1/update`（current=服务端正在跑的版本，latest=远端最新），
            // 同版本 / 降级直接返回并提示，不 POST `/v1/admin/update`（不触发安装命令与重启）。
            val targetInfo = withContext(Dispatchers.IO) {
                runCatching { target.update(_state.value.appInfo.versionName.ifBlank { null }) }.getOrNull()
            }
            if (_state.value.adminForHost != hostId) return@launch
            val serverChannel = targetInfo?.takeIf { it.error.isNullOrBlank() }?.server
            when (serverUpdateDecision(serverChannel?.current, serverChannel?.latest)) {
                ServerUpdateAction.AlreadyCurrent -> {
                    val current = serverChannel?.current?.trim().orEmpty()
                    _state.update {
                        it.copy(
                            adminProgress = null,
                            adminNotice = Strings.t("admin.update.alreadyCurrent", "version" to current),
                            adminNoticeError = false,
                        )
                    }
                    return@launch
                }
                ServerUpdateAction.Downgrade -> {
                    _state.update {
                        it.copy(
                            adminProgress = null,
                            adminNotice = Strings.t(
                                "admin.update.downgradeSkipped",
                                "current" to serverChannel?.current?.trim().orEmpty(),
                                "latest" to serverChannel?.latest?.trim().orEmpty(),
                            ),
                            adminNoticeError = false,
                        )
                    }
                    return@launch
                }
                ServerUpdateAction.Update, ServerUpdateAction.Unknown -> Unit
            }
            val posted = withContext(Dispatchers.IO) {
                runCatching {
                    target.adminUpdate(
                        confirm = "update",
                        restart = true,
                        resume = resume,
                        resumeSessions = resumeSessions,
                        resumePrompts = resumePrompts,
                    )
                }
            }
            posted.onFailure { err ->
                if (_state.value.adminForHost != hostId) return@launch
                _state.update { it.copy(adminProgress = null, adminError = adminErrorText(err)) }
                return@launch
            }
            val id = posted.getOrThrow().id
            var attempt = 0
            var lastStep: PollStep? = null
            while (true) {
                if (_state.value.adminForHost != hostId) return@launch
                attempt += 1
                delay(ADMIN_POLL_MS)
                val status = withContext(Dispatchers.IO) { runCatching { target.updateStatus(id) } }
                val st = status.getOrNull()
                val step = updatePollStep(attempt, st?.state, status.exceptionOrNull()?.let(::adminErrorText))
                lastStep = step
                applyAdminStep(hostId, step)
                if (!step.keepPolling) break
            }
            if (_state.value.adminForHost != hostId) return@launch
            _state.update { it.copy(adminLoading = false) }
            loadAdminStatusFor(hostId)
            // R2：只有「轮询成功终态」（非失败、非继续）才拉 /v1/update 弹成功框 + 服务端 changelog；
            // 失败/超时/查询失败一律不弹（adminNotice 已由 applyAdminStep 落「更新完成」或失败原因）。
            val done = lastStep?.let { !it.failed && !it.keepPolling } == true
            if (!done) return@launch
            val info = withContext(Dispatchers.IO) {
                withTimeoutOrNull(6000) {
                    runCatching { target.update(_state.value.appInfo.versionName.ifBlank { null }) }.getOrNull()
                }
            }
            // 更新已成功：即使 /v1/update 失败/超时也弹成功提示（changelog 空表走兜底文案），
            // 否则用户又在「更新成功但没弹窗」的原始 bug 里。
            val notice = serverUpdateNoticeFrom(info, null)
            if (_state.value.adminForHost != hostId) return@launch
            _state.update { it.copy(serverUpdateNotice = notice) }
        }
    }

    /**
     * **这一台**的「重启/更新后恢复中断会话」开关（§2.4）：dispatch-r17 起默认开（恢复 idle 并主动发
     * 一条「继续」；显式关闭仍只提示不恢复）。回调写状态前同样比对 [UiState.adminForHost]。
     */
    fun setResumeAfterRestartFor(hostId: String, enabled: Boolean) {
        if (prefs.hosts.none { it.id == hostId }) return
        val target = apiFor(hostId)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { target.adminSetSettings(enabled) }
            }
            if (_state.value.adminForHost != hostId) return@launch
            result.onSuccess { saved ->
                _state.update {
                    it.copy(adminStatus = it.adminStatus?.copy(resumeAfterRestart = saved), adminError = null)
                }
            }.onFailure { err ->
                _state.update { it.copy(adminError = adminErrorText(err)) }
            }
        }
    }

    fun clearAdminProgress() {
        _state.update { it.copy(adminProgress = null) }
    }

    /* ------------------ 模型与网关配置（client-pi-config-r1，按主机） ------------------ */

    /**
     * 拉这台主机的 `GET /v1/pi/model-config`（脱敏摘要 + rev）。
     * 串台防线：异步回包写状态前比对 hostEpoch 与 [UiState.piConfigHostId]；403 置
     * [UiState.piConfigForbidden] 让 UI 显示授权引导且不显示编辑控件；旧服务端 404 给升级文案。
     */
    fun loadPiConfigFor(hostId: String, force: Boolean = false) {
        if (prefs.hosts.none { it.id == hostId }) return
        if (hostId == _state.value.activeHostId && !prefs.hasConfig()) {
            _state.update { state ->
                val same = state.piConfigHostId == hostId
                state.copy(
                    piConfigHostId = hostId,
                    piConfig = if (same) state.piConfig else null,
                    piConfigLoading = false,
                    piConfigSaving = if (same) state.piConfigSaving else false,
                    piConfigError = Strings.t("vm.noServerConfig"),
                    piConfigForbidden = false,
                    piConfigNotice = if (same) state.piConfigNotice else null,
                    piConfigNoticeError = if (same) state.piConfigNoticeError else false,
                )
            }
            return
        }
        if (!force && _state.value.piConfigLoading && _state.value.piConfigHostId == hostId) return
        val epoch = hostEpoch
        _state.update { state ->
            val same = state.piConfigHostId == hostId
            state.copy(
                piConfigHostId = hostId,
                piConfig = if (same) state.piConfig else null,
                piConfigLoading = true,
                piConfigSaving = if (same) state.piConfigSaving else false,
                piConfigError = null,
                piConfigForbidden = false,
                piConfigNotice = if (same) state.piConfigNotice else null,
                piConfigNoticeError = if (same) state.piConfigNoticeError else false,
            )
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { apiFor(hostId).piModelConfig() } }
            if (epoch != hostEpoch) return@launch
            if (_state.value.piConfigHostId != hostId) return@launch
            result.onSuccess { view ->
                _state.update { state ->
                    if (state.piConfigHostId != hostId) state
                    else state.copy(
                        piConfigLoading = false,
                        piConfig = view,
                        piConfigError = null,
                        piConfigForbidden = false,
                    )
                }
            }.onFailure { err ->
                _state.update { state ->
                    if (state.piConfigHostId != hostId) state
                    else state.copy(
                        piConfigLoading = false,
                        piConfig = null,
                        piConfigError = piConfigErrorText(err),
                        piConfigForbidden = (err as? HubHttpException)?.code == 403,
                    )
                }
            }
        }
    }

    /**
     * 保存这台主机的网关配置（`PUT /v1/pi/model-config/gateway`）。
     * [request] 是纯函数 [buildGatewayRequest] 校验后的请求体（含 rev；apiKey 只在本次请求内存里）。
     * 成功后直接用响应里的脱敏摘要 + 新 rev 刷新状态，并 +1 [UiState.piConfigSavedTick] 让 UI 清空 key 输入。
     */
    fun savePiGatewayFor(hostId: String, request: Map<String, Any?>) {
        if (prefs.hosts.none { it.id == hostId }) return
        if (_state.value.piConfigHostId != hostId) return
        if (_state.value.piConfigSaving && _state.value.piConfigHostId == hostId) return
        val epoch = hostEpoch
        val target = apiFor(hostId)
        val body = piGatewayBodyOf(request)
        _state.update { state ->
            if (state.piConfigHostId != hostId) state
            else state.copy(
                piConfigSaving = true,
                piConfigError = null,
                piConfigNotice = null,
                piConfigNoticeError = false,
            )
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { target.piGatewayPut(body) } }
            if (epoch != hostEpoch) return@launch
            if (_state.value.piConfigHostId != hostId) return@launch
            result.onSuccess { view ->
                _state.update { state ->
                    if (state.piConfigHostId != hostId) state
                    else state.copy(
                        piConfigSaving = false,
                        piConfig = view,
                        piConfigError = null,
                        piConfigForbidden = false,
                        piConfigNotice = Strings.t("piConfig.saved", "provider" to (request["provider"] as? String ?: "")),
                        piConfigNoticeError = false,
                        piConfigSavedTick = state.piConfigSavedTick + 1,
                    )
                }
            }.onFailure { err ->
                _state.update { state ->
                    if (state.piConfigHostId != hostId) state
                    else state.copy(
                        piConfigSaving = false,
                        piConfigError = piConfigErrorText(err),
                        piConfigForbidden = (err as? HubHttpException)?.code == 403,
                        piConfigNotice = null,
                        piConfigNoticeError = true,
                    )
                }
            }
        }
    }

    /** 纯校验后的请求 Map → JSON body（只带出现过的键；不含日志/落盘）。 */
    private fun piGatewayBodyOf(request: Map<String, Any?>): JSONObject {
        val body = JSONObject()
        body.put("rev", request["rev"] as? String ?: "")
        body.put("provider", request["provider"] as? String ?: "")
        body.put("baseUrl", request["baseUrl"] as? String ?: "")
        (request["apiKey"] as? String)?.let { body.put("apiKey", it) }
        if (request["clearKey"] == true) body.put("clearKey", true)
        (request["api"] as? String)?.let { body.put("api", it) }
        val models = request["models"] as? List<*>
        if (models != null) {
            val arr = JSONArray()
            for (raw in models) {
                val id = ((raw as? Map<*, *>)?.get("id") as? String).orEmpty()
                arr.put(JSONObject().put("id", id))
            }
            body.put("models", arr)
        }
        return body
    }

    /* ------------------ 活跃数量控制通道（dispatch-r12 U2，按主机） ------------------ */

    /**
     * 拉这台主机的 `GET /v1/settings`（maxLive/生效值/范围/live 数）+ `GET /v1/sessions?live=1`（活跃清单）。
     * 串台防线：回调前比对 `activeSettings.hostId == hostId`；旧服务端 404/401 只降级成 error（UI 隐藏不崩）。
     */
    fun loadActiveSettingsFor(hostId: String, force: Boolean = false) {
        if (prefs.hosts.none { it.id == hostId }) return
        if (hostId == _state.value.activeHostId && !prefs.hasConfig()) {
            _state.update {
                it.copy(activeSettings = ActiveSettingsState(hostId = hostId, error = Strings.t("vm.noServerConfig")))
            }
            return
        }
        val cur = _state.value.activeSettings
        if (!force && cur.loading && cur.hostId == hostId) return
        _state.update { state ->
            val same = state.activeSettings.hostId == hostId
            state.copy(
                activeSettings = ActiveSettingsState(
                    hostId = hostId,
                    settings = if (same) state.activeSettings.settings else null,
                    liveSessions = if (same) state.activeSettings.liveSessions else emptyList(),
                    loading = true,
                    saving = if (same) state.activeSettings.saving else false,
                ),
            )
        }
        val epoch = hostEpoch
        viewModelScope.launch {
            val settingsResult = withContext(Dispatchers.IO) { runCatching { apiFor(hostId).settingsGet() } }
            val liveResult = withContext(Dispatchers.IO) { runCatching { apiFor(hostId).liveSessions() } }
            if (epoch != hostEpoch) return@launch
            if (_state.value.activeSettings.hostId != hostId) return@launch
            val settings = settingsResult.getOrNull()
            val loadedLive = liveResult.getOrNull()
            _state.update { state ->
                val prev = state.activeSettings
                state.copy(
                    activeSettings = prev.copy(
                        hostId = hostId,
                        settings = settings ?: prev.settings,
                        liveSessions = loadedLive ?: prev.liveSessions,
                        loading = false,
                        error = settingsResult.exceptionOrNull()?.let { activeSettingsErrorText(it) }
                            ?: if (settings != null) null else prev.error,
                        liveError = liveResult.exceptionOrNull()?.let { activeSettingsErrorText(it) }
                            ?: if (loadedLive != null) null else prev.liveError,
                    ),
                )
            }
        }
    }

    /**
     * 改这台主机的 `maxLive` 软上限（`POST /v1/settings {maxLive}`）：先按 `limits.min/max` 本地校验，
     * 成功后刷新计数/清单；401 / 400 / 404 文案走 [activeSettingsErrorText]。
     */
    fun setMaxLiveFor(hostId: String, maxLive: Int?) {
        if (prefs.hosts.none { it.id == hostId }) return
        val cur = _state.value.activeSettings
        if (cur.hostId != hostId) return
        val min = cur.settings?.minMaxLive ?: 0
        val max = cur.settings?.maxMaxLive ?: 1_000_000
        if (maxLive != null && (maxLive < min || maxLive > max)) {
            _state.update {
                it.copy(activeSettings = it.activeSettings.copy(error = Strings.t("vm.maxLiveRange", "min" to min, "max" to max)))
            }
            return
        }
        if (cur.saving) return
        viewModelScope.launch {
            _state.update { state ->
                if (state.activeSettings.hostId != hostId) state
                else state.copy(activeSettings = state.activeSettings.copy(saving = true, error = null))
            }
            val result = withContext(Dispatchers.IO) { runCatching { apiFor(hostId).settingsSet(maxLive) } }
            if (_state.value.activeSettings.hostId != hostId) return@launch
            result.onSuccess { saved ->
                _state.update { state ->
                    state.copy(
                        activeSettings = state.activeSettings.copy(settings = saved, saving = false, error = null),
                        warnBanner = Strings.t("vm.maxLiveSaved", "value" to (saved.effectiveValue ?: "-"), "source" to (saved.effectiveSource ?: Strings.t("common.unknown"))),
                        warnLevel = BannerLevel.INFO,
                    )
                }
                loadActiveSettingsFor(hostId, force = true)
            }.onFailure { err ->
                _state.update { state ->
                    state.copy(
                        activeSettings = state.activeSettings.copy(saving = false, error = activeSettingsErrorText(err)),
                    )
                }
            }
        }
    }

    /**
     * 会话级不活跃标记（`POST /v1/sessions/:id/inactive {inactive}`，dispatch-r12 U1）：
     * `inactive=true` = 回收槽位（服务端只 stop 不删文件）；`false` = 取消标记。
     * 成功刷新会话列表（重算徽标）与活跃控制（倒数/清单）；失败只提示。
     */
    fun setSessionInactiveFor(hostId: String, id: String, inactive: Boolean) {
        if (prefs.hosts.none { it.id == hostId }) return
        if (id.isBlank()) return
        if (hostId == _state.value.activeHostId && !prefs.hasConfig()) {
            warn(Strings.t("vm.noServerConfig"))
            return
        }
        val epoch = hostEpoch
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { apiFor(hostId).sessionInactive(id, inactive) }
            }
            if (epoch != hostEpoch) return@launch
            result.onFailure { err ->
                _state.update {
                    it.copy(
                        warnBanner = (if (inactive) Strings.t("vm.reclaimFailedPrefix") else Strings.t("vm.unmarkInactiveFailedPrefix")) +
                            activeSettingsErrorText(err),
                        warnLevel = BannerLevel.ERROR,
                    )
                }
                return@launch
            }
            if (hostId == _state.value.activeHostId) refreshSessions(force = true)
            if (_state.value.activeSettings.hostId == hostId) {
                loadActiveSettingsFor(hostId, force = true)
            }
            _state.update {
                it.copy(
                    warnBanner = if (inactive) Strings.t("vm.reclaimed") else Strings.t("vm.unmarkedInactive"),
                    warnLevel = BannerLevel.INFO,
                )
            }
        }
    }

    /** 当前激活主机的会话不活跃标记入口（抽屉会话菜单调用），按主机路由到 [setSessionInactiveFor]。 */
    fun setSessionInactive(id: String, inactive: Boolean) {
        setSessionInactiveFor(_state.value.activeHostId, id, inactive)
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    /**
     * 抽屉「刷新会话列表」按钮（android-jump-refresh-r1 F4）：一次刷新同时拉服务端工作区与会话。
     * 先 workspaces 再 sessions：`refreshSessions(force = true)` 内部也会发一次非 force 的
     * `refreshServerWorkspaces()`，此时 60 s 节流刚被这里刷新 ⇒ 立刻早退，不会再打一次接口。
     * 不改 `refreshSessions` 既有节流 / 世代校验 / 排序语义。
     */
    fun refreshDrawer(force: Boolean = true) {
        val refresh = ExplicitRefresh()
        explicitRefresh = refresh
        pendingExplicitRefresh = refresh
        refreshServerWorkspaces(force = force)
        refreshSessions(force = force)
    }

    fun refreshSessions(force: Boolean = false, quiet: Boolean = false) {
        val explicit = if (force) pendingExplicitRefresh else null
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
        // 服务端工作区汇总顺带刷（自带 60 s 节流、失败静默）：抽屉分段与新建候选要它。
        if (force) refreshServerWorkspaces()
        if (!quiet) _state.update { it.copy(sessionsLoading = true) }
        val epoch = hostEpoch
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().sessions(limit = if (wantFull) FULL_SESSIONS_LIMIT else SESSIONS_PAGE) }
            }
            result.onSuccess { page ->
                // 切主机前的在途列表不能写进新主机的抽屉（P2-10）；但这一轮留下的 loading 要归位
                // （P2-a：否则抽屉空列表永远转圈）。
                if (epoch != hostEpoch) {
                    if (!quiet) _state.update { it.copy(sessionsLoading = false) }
                    return@onSuccess
                }
                val fresh = page.items
                // 全量档下只拉到首页（50 行）⇒ 把老行按 id 拼回去并按 updatedAt 重排，
                // 不能因为一次轻量刷新就把「查看全部」里的老会话丢掉。
                // wantFull 拉的是 1000 行上限，服务端 total 可能更大（truncated=true）：
                // 也走合并，避免用 1000 行覆盖掉之前翻页拿到的老会话。
                // 搜索补拉载入的更早窗口也不能被一次首屏刷新冲掉（对齐 web 的 upsert 合并）。
                val keepOlderWindow = (full && (!wantFull || page.truncated)) || searchBackfillQuery.isNotBlank()
                val list = if (keepOlderWindow) mergeSessionPage(fresh, _state.value.sessions) else fresh
                rememberCwds(list)
                seedReadAtIfEmpty(list)
                val workspaces = mergeWorkspaces(list, prefs.workspaces)
                val cur = _state.value
                // 「全量」现在看服务端 truncated，而不是靠「本页 < pageSize」猜：
                // total 恰好等于页大小时旧猜法会把还有更多的列表误判成已齐。
                val nextFull = full || !page.truncated
                // drawer-jank-r1 H2（防御性，**不是**卡顿主修复：MutableStateFlow 本身对等值写入不发射）：
                // 内容一字未变的 quiet 轮询提前返回，省掉 update 之前那一堆主线程 prep
                // （mergeWorkspaces / orderEntries / refreshHome），1000 行档实测 ~14 ms。
                if (quiet && cur.serverOk && !cur.sessionsLoading &&
                    list == cur.sessions && workspaces == cur.workspaces &&
                    cur.sessionsTotal == page.total && cur.sessionsFull == nextFull
                ) {
                    finishExplicitRefresh(explicit, epoch)
                    return@onSuccess
                }
                // C5（session-order-r1 §1.2）：集合变了只插入/删除，其余会话相对顺序不变。
                val nextOrder = insertNewSessions(cur.sessionOrder, orderEntries(list))
                val nextRecent = commitRecentReports(cur.recentReport, list, cur.readAt, cur.home, cur.currentId).state
                _state.update {
                    it.copy(
                        sessions = list, sessionsLoading = false, serverOk = true,
                        sessionsTotal = page.total,
                        // 「全量」看服务端 truncated（total 恰好等于页大小时猜不出来）：见 nextFull。
                        sessionsFull = full || !page.truncated,
                        // 非全量刷新把列表换成新首屏 ⇒ 组内分页游标作废（否则下一次 before 跳过中间行）。
                        groupPages = if (keepOlderWindow) cur.groupPages else emptyMap(),
                        workspaces = workspaces,
                        sessionOrder = nextOrder,
                        recentReport = nextRecent,
                    )
                }
                refreshHome()
                maybeAutoClearUnread()
                finishExplicitRefresh(explicit, epoch)
            }.onFailure { err ->
                if (epoch != hostEpoch) {
                    if (!quiet) _state.update { it.copy(sessionsLoading = false) }
                    finishExplicitRefresh(explicit, epoch)
                    return@onFailure
                }
                _state.update {
                    // 轮询（quiet）失败只降 serverOk，不把网络抖动写成会话页错误横幅。
                    it.copy(sessionsLoading = false, serverOk = false, error = if (quiet) it.error else err.message)
                }
                finishExplicitRefresh(explicit, epoch)
            }
        }
    }

    /**
     * `GET /v1/workspaces`（PLAN workspace-search-r1 §2.2）：只更新服务端工作区，不碰会话列表。
     *
     * 60 s 节流：这个接口要全盘扫一遍会话文件，抽屉打开 / 回前台这类 `force` 刷新不该每次都打。
     * 失败静默（老服务端 404 已在 [HubApi.workspaces] 里退化成空表且 `supported=false`；
     * 断网/5xx 只当作本回没拿到，并把 `serverWorkspacesSupported` 也回 false ⇒ 反向校验不裁）。
     */
    private fun refreshServerWorkspaces(force: Boolean = false) {
        val explicit = if (force) pendingExplicitRefresh else null
        if (!prefs.hasConfig()) return
        val now = System.currentTimeMillis()
        if (!force && now - lastWorkspacesFetchAt < WORKSPACES_THROTTLE_MS) return
        lastWorkspacesFetchAt = now
        val epoch = hostEpoch
        viewModelScope.launch {
            val page = withContext(Dispatchers.IO) {
                runCatching { ensureApi().workspaces() }.getOrNull()
            }
            // 旧主机的服务端工作区不能写进新主机（P2-c），且早退也要把抽屉的 sessionsLoading 归位
            // （H-2 / P2-a）：本函数由 refreshSessions 的 force 分支发出，属于同一轮抽屉刷新。
            if (epoch != hostEpoch) {
                _state.update { it.copy(sessionsLoading = false) }
                markExplicitStep(explicit, workspaces = true, epoch = epoch)
                return@launch
            }
            if (page == null) {
                // 本回没拿到（断网/5xx）：保留上一轮列表，但明确「证据面不可信」⇒ 一份都不裁。
                _state.update { it.copy(serverWorkspacesSupported = false) }
                markExplicitStep(explicit, workspaces = true, epoch = epoch)
                return@launch
            }
            _state.update {
                it.copy(
                    serverWorkspaces = page.workspaces,
                    serverWorkspacesSupported = page.supported,
                    workspaces = mergeWorkspaces(
                        it.sessions,
                        prefs.workspaces,
                        page.workspaces,
                        supported = page.supported,
                    ),
                )
            }
            markExplicitStep(explicit, workspaces = true, epoch = epoch)
        }
    }

    private fun finishExplicitRefresh(refresh: ExplicitRefresh?, epoch: Int) {
        markExplicitStep(refresh, sessions = true, epoch = epoch)
    }

    private fun markExplicitStep(refresh: ExplicitRefresh?, workspaces: Boolean = false, sessions: Boolean = false, epoch: Int) {
        if (refresh == null || explicitRefresh !== refresh) return
        if (workspaces) refresh.workspacesDone = true
        if (sessions) refresh.sessionsDone = true
        if (!refresh.workspacesDone || !refresh.sessionsDone) return
        explicitRefresh = null
        pendingExplicitRefresh = null
        if (epoch != hostEpoch) return
        applyExplicitWorkspaceRefresh()
    }

    /** 刷新按钮落地：剔除失效/其它主机目录索引 + 按当前排序档更新工作区排序状态。 */
    private fun applyExplicitWorkspaceRefresh() {
        val st = _state.value
        val rec = reconcileWorkspaceIndexForRefresh(
            saved = prefs.workspaces,
            knownCwds = prefs.knownCwds,
            hidden = prefs.hiddenWorkspaces,
            pinned = prefs.pinnedWorkspaces,
            collapsed = prefs.collapsedWorkspaces,
            groups = prefs.workspaceGroups,
            recent = prefs.recentCwds,
            serverCwds = st.serverWorkspaces.map { it.path },
            sessionCwds = st.sessions.mapNotNull { it.cwd },
            activeCwd = st.activeCwd.ifBlank { st.cwd },
            home = st.home,
            // 断网/5xx（refreshServerWorkspaces 回 null）与旧服务端（page.supported=false）都会把
            // 这个标志置 false ⇒ 本回不可信、跳过破坏性裁剪；可信时仍照常裁剪。
            trusted = st.serverWorkspacesSupported,
        )
        prefs.workspaces = rec.saved
        prefs.knownCwds = rec.knownCwds
        prefs.hiddenWorkspaces = rec.hidden
        prefs.pinnedWorkspaces = rec.pinned
        prefs.collapsedWorkspaces = rec.collapsed
        prefs.workspaceGroups = rec.groups
        prefs.recentCwds = rec.recent
        if (rec.activeCwd != st.activeCwd) prefs.activeCwd = rec.activeCwd
        val recentCommit = commitRecentReports(st.recentReport, st.sessions, st.readAt, st.home, st.currentId)
        _state.update {
            it.copy(
                workspaces = mergeWorkspaces(it.sessions, prefs.workspaces, it.serverWorkspaces, it.home, it.serverWorkspacesSupported),
                workspaceGroups = prefs.workspaceGroups,
                pinnedWorkspaces = prefs.pinnedWorkspaces,
                hiddenWorkspaces = prefs.hiddenWorkspaces.map(::normalizeCwd).distinct().sorted(),
                collapsedWorkspaces = prefs.collapsedWorkspaces,
                recentCwds = prefs.recentCwds,
                activeCwd = rec.activeCwd,
                recentReport = recentCommit.state,
            )
        }
    }

    /**
     * 抽屉搜索的有界补拉入口（android-search-backfill-r1，对齐 web `sessions.js#scheduleSearchBackfill`）：
     * 输入变化时起一条新链（旧链定时器/在飞请求作废），游标从已载入窗口最后一行接；
     * 停顿 [SEARCH_BACKFILL_DEBOUNCE_MS] 后一页一请求，直到 [nextSearchBackfill] 说不补了。
     */
    fun scheduleSearchBackfill(query: String) {
        searchBackfillJob?.cancel()
        searchBackfillChain += 1
        val q = query.trim()
        searchBackfillQuery = q
        if (q.isEmpty() || !prefs.hasConfig()) {
            searchBackfillProgress = initialSearchBackfill("")
            return
        }
        val chain = searchBackfillChain
        val epoch = hostEpoch
        searchBackfillProgress = initialSearchBackfill(q, lastSearchCursor(_state.value.sessions))
        if (!nextSearchBackfill(searchBackfillProgress).proceed) return
        searchBackfillJob = viewModelScope.launch {
            delay(SEARCH_BACKFILL_DEBOUNCE_MS)
            runSearchBackfill(chain, epoch)
        }
    }

    /** 补拉链主体：每次拉一页整页并进 sessions（不只命中行：保住 `before` 游标连续性）。 */
    private suspend fun runSearchBackfill(chain: Int, epoch: Int) {
        while (chain == searchBackfillChain && epoch == hostEpoch) {
            if (!nextSearchBackfill(searchBackfillProgress).proceed) return
            val page = withContext(Dispatchers.IO) {
                runCatching {
                    ensureApi().sessions(
                        limit = SEARCH_BACKFILL_PAGE_SIZE,
                        before = searchBackfillProgress.cursor,
                        hideEmpty = true,
                    )
                }
            }.getOrNull()
            if (chain != searchBackfillChain || epoch != hostEpoch) return
            if (page == null) {
                searchBackfillProgress = searchBackfillProgress.copy(stopped = true, reason = "error")
                return
            }
            val knownIds = _state.value.sessions.map { it.id }
            searchBackfillProgress = recordSearchBackfillPage(searchBackfillProgress, page.items, knownIds).progress
            if (page.items.isNotEmpty()) {
                rememberCwds(page.items)
                _state.update { st ->
                    val list = mergeSessionPage(page.items, st.sessions)
                    val nextOrder = insertNewSessions(st.sessionOrder, orderEntries(list))
                    st.copy(
                        sessions = list,
                        sessionOrder = nextOrder,
                        // 搜索补拉新载入的行同步进 recentReport（否则 RECENT 档短暂落到组尾）。
                        recentReport = commitRecentReports(st.recentReport, list, st.readAt, st.home, st.currentId).state,
                        workspaces = mergeWorkspaces(list, prefs.workspaces),
                    )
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

    /**
     * 抽屉工作区组内的「加载更早会话」（dispatch-r11 A1 / D5）：按 `cwd` 精确翻该组，游标 `before`
     * 是本组已载入最旧一条的 `updatedAt`，`hideEmpty = true` 与网页组头/组内翻页同一口径。
     * 返回的一页按 id 增量合并进 [UiState.sessions]（幂等、不撞 LazyColumn 的 `s-<id>` key）。
     */
    fun loadOlderSessions(cwd: String) {
        if (!prefs.hasConfig()) return
        val home = _state.value.home
        val path = canonicalWorkspacePath(cwd, home).ifBlank { normalizeCwd(cwd) }
        if (path.isBlank()) return
        val cur = _state.value.groupPages[path]
        if (cur?.loading == true || cur?.exhausted == true) return
        val before = cur?.cursor ?: groupOldestCursor(_state.value.sessions, path, home)
        _state.update {
            it.copy(
                groupPages = it.groupPages + (
                    path to GroupPage(
                        cursor = before,
                        total = cur?.total ?: 0,
                        loading = true,
                        exhausted = false,
                    )
                )
            )
        }
        val epoch = hostEpoch
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    ensureApi().sessions(
                        limit = SESSIONS_PAGE,
                        before = before,
                        cwd = path,
                        hideEmpty = true,
                    )
                }
            }
            // 切主机后在途回包整轮丢弃（P2-10）；新主机的 groupPages 已在 selectHost 归零。
            if (epoch != hostEpoch) return@launch
            val page = result.getOrNull()
            if (page == null) {
                val err = result.exceptionOrNull()
                _state.update { st ->
                    val prev = st.groupPages[path] ?: GroupPage()
                    st.copy(
                        groupPages = st.groupPages + (path to prev.copy(loading = false)),
                        error = err?.message ?: Strings.t("vm.sessionListLoadFailed"),
                    )
                }
                return@launch
            }
            rememberCwds(page.items)
            _state.update { st ->
                val list = mergeSessionPage(page.items, st.sessions)
                val oldestInPage = page.items.lastOrNull()?.updatedAt?.takeIf { it.isNotBlank() }
                val stuck = oldestInPage != null && oldestInPage == before
                val exhausted = page.items.isEmpty() || !page.truncated || stuck
                val nextOrder = insertNewSessions(st.sessionOrder, orderEntries(list))
                st.copy(
                    sessions = list,
                    sessionOrder = nextOrder,
                    // 组内翻页新载入的行同步进 recentReport（纯提交式：工具/进度不改顺序，仅补录新行）。
                    recentReport = commitRecentReports(st.recentReport, list, st.readAt, st.home, st.currentId).state,
                    groupPages = st.groupPages + (
                        path to GroupPage(
                            cursor = oldestInPage ?: before,
                            total = page.total,
                            loading = false,
                            exhausted = exhausted,
                        )
                    ),
                    workspaces = mergeWorkspaces(list, prefs.workspaces),
                )
            }
        }
    }

    private suspend fun fetchAllSessions() {
        val epoch = hostEpoch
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
                if (epoch != hostEpoch) {
                    _state.update { it.copy(sessionsLoading = false) }
                    return
                }
                _state.update { it.copy(error = err.message ?: Strings.t("vm.sessionListLoadFailed")) }
                return
            }
            // 翻页途中切了主机：整轮丢弃（P2-c），loading 归位（P2-a）。
            if (epoch != hostEpoch) {
                _state.update { it.copy(sessionsLoading = false) }
                return
            }
            page.items.forEach { merged[it.id] = it }
            total = page.total
            val next = page.items.lastOrNull()?.updatedAt
            if (!page.truncated || page.items.isEmpty() || next.isNullOrBlank() || next == before) break
            before = next
        }
        // updatedMs 每实例只解析一次（drawer-jank-r1 H1），再按 (时间, id) 定序。
        val list = merged.values
            .map { s -> s to s.updatedMs }
            .sortedWith(compareByDescending<Pair<SessionItem, Long>> { it.second }.thenBy { it.first.id })
            .map { it.first }
        if (epoch != hostEpoch) {
            _state.update { it.copy(sessionsLoading = false) }
            return
        }
        lastSessionsFetchAt = System.currentTimeMillis()
        rememberCwds(list)
        _state.update {
            it.copy(
                sessions = list,
                recentReport = commitRecentReports(it.recentReport, list, it.readAt, it.home, it.currentId).state,
                sessionsTotal = if (total > 0) total else list.size,
                sessionsFull = list.size >= total || total == 0,
                sessionsLoading = false,
                // 全量列表已含全部会话 ⇒ 组内分页游标/到底标记不再适用。
                groupPages = emptyMap(),
                workspaces = mergeWorkspaces(list, prefs.workspaces),
            )
        }
        maybeAutoClearUnread()
    }

    /** 把这次拿到的 cwd 记到 prefs（分页后首页只有 50 条，靠它保住老工作区不消失）。 */
    private fun rememberCwds(list: List<SessionItem>) {
        // 先一次性取键再排（drawer-jank-r1 H1：别让 selector 在 n log n 次比较里重复取值）。
        val seen = list.map { it to it.updatedMs }
            .sortedByDescending { it.second }
            .mapNotNull { it.first.cwd?.takeIf { c -> c.isNotBlank() } }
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

    /**
     * 按 id 打开会话（血缘徽标 / 面包屑的跳转入口，PLAN r6-compat §3）。
     * 优先用已载入的会话行（带 cwd/title）；父/子被翻出窗口（不在 [UiState.sessions]）时退化成
     * 「只有 id」的占位行（标题显示「新会话」）——历史和 live 流都是按 id 拉的，不靠这些展示字段。
     */
    fun openSessionById(id: String?) {
        val key = id?.trim().orEmpty()
        if (key.isEmpty()) return
        val known = _state.value.sessions.firstOrNull { it.id == key }
        if (known != null) {
            openSession(known)
            return
        }
        openSession(
            SessionItem(
                id = key,
                name = null,
                preview = null,
                cwd = null,
                model = null,
                updatedAt = null,
                createdAt = null,
                live = false,
                status = null,
            )
        )
    }

    /**
     * 打开一个历史会话（PLAN mobile-ux-r1 契约 A 自动复活）：若该会话所在工作区被标记不活跃，
     * 先 `POST /v1/workspaces/inactive {inactive:false}` 再按原路径打开；POST 失败/超时不阻断打开。
     *
     * dispatch-r12 U1：会话级不活跃标记同理——打开已标记 `inactive` 的会话前先
     * `POST /v1/sessions/:id/inactive {inactive:false}` 复活（失败/超时同样不阻断打开）。
     */
    fun openSession(session: SessionItem) {
        val epoch = hostEpoch
        val st = _state.value
        val revivePath = inactiveWorkspacePathOf(st.workspaces, st.serverWorkspaces, session.cwd, st.home)
        val reviveSession = session.inactive
        if ((revivePath != null || reviveSession) && prefs.hasConfig()) {
            viewModelScope.launch {
                withTimeoutOrNull(REVIVE_INACTIVE_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) {
                        if (revivePath != null) {
                            runCatching { ensureApi().setWorkspaceInactive(revivePath, inactive = false) }
                        }
                        if (reviveSession) {
                            runCatching { ensureApi().sessionInactive(session.id, inactive = false) }
                        }
                    }
                }
                if (epoch != hostEpoch) return@launch
                openSessionNow(session)
                if (revivePath != null) refreshServerWorkspaces(force = true)
                if (reviveSession) refreshSessions(force = true)
            }
            return
        }
        openSessionNow(session)
    }

    /** [openSession] 的实现体（历史 + live 流）。 */
    private fun openSessionNow(session: SessionItem) {
        // 世代号进函数时记（与 fetchAllSessions 同口径，H-1）：历史回填是一段异步写 messages，
        // 切走主机后旧主机的历史/缓存一律丢弃，不许「先刷一半旧的再换新的」。
        // openSeq 另管「同一会话快速重进」：旧一轮的缓存/历史响应不得盖回新一轮刚刷出的最新内容。
        val epoch = hostEpoch
        val openSeq = ++historyScopeSeq
        stopSpeaking()
        val cwd = session.cwd?.takeIf { it.isNotBlank() }
        if (cwd != null) {
            prefs.activeCwd = cwd
            rememberRecentCwd(cwd)
        }
        invalidateQueueOps()
        stopSse()
        stopLeaseLoop()
        // peek-mode-r1：「发送即接管」的标记属于上一个会话，打开新会话时清零
        stopSubagentPoll()
        claimedLive = null
        clearUiRequests()
        resetPendingDeltas()
        lastSeq = 0L
        liveEpoch = null
        sseReady = CompletableDeferred()
        _state.update {
            it.copy(
                currentId = session.id,
                currentTitle = session.title,
                sessionModel = session.model,
                messages = emptyList(),
                streaming = session.status == "running" || session.status == "thinking",
                statusText = null,
                loadingHistory = true,
                historyTruncated = false,
                loadingMoreHistory = false,
                loadingOldest = false,
                oldestOverGateNote = oldestOverGate[session.id],
                scrollToOldestTick = 0,
                historyFromCache = false,
                // 刻度是**全局**的（服务端 marks）：换会话必须清掉，否则会拿上一个会话的刻度去映射
                marks = emptyList(),
                marksTruncated = false,
                error = null,
                peekNote = "",
                attachRelayConnected = false,
                attachRelayOps = emptyList(),
                attachRewindAvailable = false,
                // 子代理清单/面板/只读页都属于上一个会话：可能还在 2 s 轮询，一并收掉。
                subagentRuns = emptyList(),
                subagentBadge = "",
                subagentCaps = emptyList(),
                subagentListOpen = false,
                subagentView = null,
                showSettings = false,
                activeCwd = cwd ?: it.activeCwd,
                serverStats = null,
                contextUsage = null,
                warnBanner = null,
                turnSelection = false,
                selectedTurnKeys = emptySet(),
                collapsedUserKeys = emptySet(),
                expandedWorkspace = null,
                editingMessageKey = null,
                editDraft = null,
                rewindEditDraft = null,
                rewindPicker = null,
                rewindConfirm = null,
                // 附件按草稿键换（R6）：A 挂着的附件不会出现在 B 的输入区。
                // 排队消息是**会话级**的：换了会话先清空，等新会话的 queue 事件再填（T4）。
                queueSteering = emptyList(),
                queueFollowUp = emptyList(),
                queueItems = null,
                queueVersion = 0,
                queueMoveBusy = false,
                queueReorderConfirm = null,
            ).rekeyAttachments()
        }
        markSessionRead(session.id)
        refreshSessions()
        refreshThinking(session.id)
        refreshStats(session.id)
        refreshMarks(session.id)
        // 子代理可见性（dispatch-r2 lane A1）：徽标/面板的数据源，与历史并行拉，失败不影响聊天。
        refreshSubagentRuns()
        refreshCommands()
        maybePruneCache()
        sessionRaw = ArrayList()
        olderKeyFloor = OLDER_KEY_BASE
        loadingAroundEntry = null
        sentAttachments = emptyMap()
        viewModelScope.launch {
            // peek-mode-r1：`/v1/sessions/:id` 与历史并行拿。「能不能连 /events」必须先定下来：
            // 非 live 会话连 /events 会让 hub `requireLive()` spawn 一个 pi 并抢 owner —— 只想看一眼时
            // 不该付这个代价（手机端因此被挤成 409 attached_read_only）。拿不到就当「不连」。
            val peekDeferred = async(Dispatchers.IO) {
                runCatching { ensureApi().sessionDetail(session.id) }.getOrNull()
            }
            // ① 本地缓存先上屏：打开用过的会话不再先等一轮网络（用户在设置里关掉缓存就走老路径）
            if (_state.value.cacheEnabled) {
                val cached = withContext(Dispatchers.IO) {
                    runCatching { historyCache.load(session.id) }.getOrNull()
                }
                // 世代不等 ⇒ 整轮丢弃，且必须先把 loadingHistory 归位（H-2：早退跳过复位就会永远转圈）。
                if (epoch != hostEpoch) {
                    _state.update { it.copy(loadingHistory = false) }
                    return@launch
                }
                if (openSeq != historyScopeSeq || _state.value.currentId != session.id) return@launch
                if (cached != null) {
                    // 附件索引先落地：下面的历史（缓存或网络）都要按它把附件贴回 user 气泡
                    sentAttachments = cached.attachments
                }
                if (cached != null && cached.raw.isNotEmpty()) {
                    applyHistory(cached.raw, hasMore = cached.hasMore, fromCache = true)
                    refreshCacheStats()
                }
            }
            // ② 再拉最新一页：与缓存的重叠段对齐后合并，缓存里更早的部分保留
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().historyPage(session.id, limit = HISTORY_PAGE) }
            }
            if (epoch != hostEpoch) {
                _state.update { it.copy(loadingHistory = false) }
                return@launch
            }
            if (openSeq != historyScopeSeq || _state.value.currentId != session.id) return@launch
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
                    warn(Strings.t("vm.refreshFailedCache", "detail" to (err.message ?: Strings.t("error.client.unknown"))))
                }
            }
            // 历史落地后再落 peek 结论（切走了就不落）。期间如果用户已经「发送即接管」过
            // （claimedLive = 本会话），就不要再把刚接上的流停掉：peek 只是打开那一刻的快照。
            // `follow` = live 或活桌面写者（attach 零 spawn）：后者不能不发，否则看不到桌面在写的内容。
            val peek = peekStateFrom(peekDeferred.await())
            if (epoch != hostEpoch || openSeq != historyScopeSeq || _state.value.currentId != session.id) return@launch
            if (claimedLive == session.id) return@launch
            _state.update {
                it.copy(
                    peekNote = peek.note,
                    attachRelayConnected = peek.relayConnected,
                    attachRelayOps = peek.relayOps,
                    attachRewindAvailable = peek.rewindAvailable,
                )
            }
            if (peek.follow) startSse(session.id) else stopSse()
        }
    }

    /**
     * 子代理可见性（dispatch-r2 lane A1）：拉当前会话的子代理清单（徽标与面板行是同一份快照）。
     * 失败 / 旧服务端没有 `agents[]` ⇒ 静默降级成空表（徽标隐藏），不弹错误：这只是辅助信息。
     */
    fun refreshSubagentRuns() {
        val id = _state.value.currentId ?: return
        val epoch = hostEpoch
        viewModelScope.launch { fetchSubagentRuns(id, epoch) }
    }

    /**
     * 拉一次清单并落进 state（[refreshSubagentRuns] 与 [openSubagents] 共用同一条路）。
     *
     * 失败 / 旧服务端没有 `agents[]` ⇒ 空表（徽标隐藏）；世代或会话换了 ⇒ `null`（**不写**状态，
     * 别把 A 会话的清单盖到 B 上）。
     */
    private suspend fun fetchSubagentRuns(id: String, epoch: Int): List<SubagentRun>? {
        val listing = withContext(Dispatchers.IO) {
            runCatching { ensureApi().subagents(id) }.getOrNull()
        }
        if (epoch != hostEpoch || _state.value.currentId != id) return null
        val runs = listing?.runs ?: emptyList()
        _state.update {
            it.copy(
                subagentRuns = runs,
                subagentBadge = subagentBadgeText(runs),
                // 清单与能力位同一份快照：缺 caps（旧服务端）⇒ 空表 ⇒ steer 入口 disabled。
                subagentCaps = listing?.caps ?: emptyList(),
            )
        }
        return runs
    }

    /**
     * 「＋」面板「子代理」行的入口（dispatch-r5 lane A1，`TODO-2026-12-13 §0t`）：**一步直达**。
     *
     * 先补拉一次清单（面板里的状态是活的），再按 [subagentEntryPlan] 走：有能打开的 run ⇒ 直接进只读
     * 会话页（复用 [openSubagentSession]，不新开第二条轮询）；一个都没有（空表 / 旧服务端 / 子会话未落盘）
     * ⇒ 才开列表覆盖层看空态。视图内返回 / 切行仍走既有路径，列表覆盖层本身保留。
     */
    fun openSubagents() {
        val id = _state.value.currentId ?: return
        val epoch = hostEpoch
        viewModelScope.launch {
            val runs = fetchSubagentRuns(id, epoch) ?: return@launch
            val plan = subagentEntryPlan(runs)
            val run = runs.firstOrNull { it.runId == plan.runId }
            if (plan.mode == SUBAGENT_ENTRY_VIEW && run != null) {
                openSubagentSession(run)
                return@launch
            }
            _state.update { it.copy(subagentListOpen = true) }
        }
    }

    fun closeSubagentList() {
        _state.update { it.copy(subagentListOpen = false) }
    }

    /**
     * 打开子代理**只读**会话页（criterion ②③）：只发 `GET /v1/sessions/<child>/history`。
     * **不**连 SSE（子会话写路径服务端一律 409 `read_only_session`，客户端连试都不试）、
     * **不**切 [UiState.currentId]（= `state.sessionId` 那条路）、**不**碰主聊天的 `messages` / 刻度。
     * run 还活着才每 2 s 轮询一次（[subagentPollIntervalMs]），跑完了只拉第一屏。
     */
    fun openSubagentSession(run: SubagentRun) {
        val childId = run.childSessionId?.takeIf { it.isNotBlank() } ?: return
        val parent = _state.value.currentId ?: return
        showSubagentChild(run, childId, parent, nextSubagentToken(subagentViewToken))
        // 视图内列表要能点：进来时再补拉一次清单（行状态/在跑标记是活的）
        refreshSubagentRuns()
    }

    /**
     * 视图内列表点另一行 = **就地换正文**（dispatch-r4 lane A3）：同一层覆盖层不关不重进。
     *
     * 判据全在 [subagentChildSwitchPlan] 里（unknown_run / no_subagents / already_open / no_child_session ⇒ `ok = false` = 什么都不做，
     * 既不重发请求也不重启轮询）。换的时候：停旧轮询（不留双轮询）→ 换新世代号（旧回包晚到不许
     * 画进新行）→ 按新 run 画正文。**不**动 `currentId` / 父会话草稿与流。
     */
    fun switchSubagentSession(run: SubagentRun) {
        val parent = _state.value.currentId ?: return
        val selected = _state.value.subagentView?.runId
        val plan = subagentChildSwitchPlan(
            runs = _state.value.subagentRuns,
            runId = run.runId,
            selectedRunId = selected,
            previousToken = subagentViewToken,
        )
        if (!plan.ok) return
        showSubagentChild(run, plan.childSessionId, parent, plan.token)
    }

    /** 打开/切换共用的一条路：停旧轮询 → 落新世代号 → 换正文 → 起**一条**新轮询。 */
    private fun showSubagentChild(run: SubagentRun, childId: String, parent: String, token: Long) {
        stopSubagentPoll()
        subagentViewToken = token
        _state.update {
            it.copy(
                subagentListOpen = false,
                subagentView = SubagentChildView(
                    childSessionId = childId,
                    parentSessionId = parent,
                    title = run.label,
                    meta = subagentMetaText(run),
                    alive = run.alive,
                    // 旧 hub 的子会话 detail 可能缺 `readOnly` 字段 ⇒ 缺省（null）仍按只读。
                    note = subagentReadOnlyNote(readOnly = null),
                    runId = run.runId,
                    token = token,
                ),
            )
        }
        subagentPollJob = viewModelScope.launch { pollSubagentChild(childId, parent, token) }
    }

    /** 关掉只读页：停轮询、丢正文（下次打开重新拉；与 web `closeChildSession` 同口径）。 */
    fun closeSubagentSession() {
        stopSubagentPoll()
        // 关也换世代：万一还有一条没被 cancel 掉的协程在飞，它的回包也不能写回任何一层
        subagentViewToken = nextSubagentToken(subagentViewToken)
        _state.update { it.copy(subagentView = null) }
    }

    private fun stopSubagentPoll() {
        subagentPollJob?.cancel()
        subagentPollJob = null
    }

    /** steer 输入框改动：只落在子代理层（[SubagentChildView.steerDraft]），**不碰**父会话草稿。 */
    fun setSubagentSteerDraft(text: String) {
        _state.update { st -> st.copy(subagentView = st.subagentView?.copy(steerDraft = text)) }
    }

    /**
     * 发一次子代理插话（dispatch-r6 lane A2，PLAN §2.1/§2.3）：**只发一次** `POST /v1/subagents/<runId>/steer`。
     *
     * 闸门是纯函数 [subagentSteerPlan]（没能力位 ⇒ 根本不发）；回包统一映射成 [SubagentSteerReply]：
     * `202` ⇒ 行内「已发送」并清空输入；`409 server_no_steer` ⇒ 丢掉能力位（入口退回 disabled）；
     * `409 not_alive` / `400 invalid_text` / `404 unknown_run` / 其它带码 ⇒ 只写行内提示，草稿不动。
     * 红线照旧（上一批 A2）：不开 SSE、不切 [UiState.currentId]、不碰父会话 `messages`/草稿/队列。
     */
    fun sendSubagentSteer() {
        val parent = _state.value.currentId ?: return
        val view = _state.value.subagentView ?: return
        if (view.parentSessionId != parent) return
        if (view.steerSending) return // 防连点：一发在飞就丢后续点击（绝不多发一条）
        val steerable = subagentRunSteerable(_state.value.subagentRuns, view.runId)
        val plan = subagentSteerPlan(_state.value.subagentCaps, view.runId, parent, view.steerDraft, steerable)
        if (!plan.ok) {
            val hint = when (plan.reason) {
                SUBAGENT_EMPTY_TEXT_REASON -> SUBAGENT_STEER_INVALID_TEXT_TEXT
                SUBAGENT_UNKNOWN_RUN_REASON -> SUBAGENT_STEER_UNKNOWN_RUN_TEXT
                SUBAGENT_NO_STEER_REASON -> SUBAGENT_STEER_DISABLED_TEXT
                SUBAGENT_NOT_STEERABLE_REASON -> SUBAGENT_STEER_NOT_STEERABLE_TEXT
                else -> Strings.t("subagent.steer.reason", "reason" to plan.reason)
            }
            _state.update { st -> st.copy(subagentView = st.subagentView?.copy(steerHint = hint)) }
            return
        }
        val epoch = hostEpoch
        val runId = view.runId
        val text = view.steerDraft
        _state.update { st ->
            st.copy(subagentView = st.subagentView?.copy(steerSending = true, steerHint = ""))
        }
        viewModelScope.launch {
            val reply = withContext(Dispatchers.IO) {
                runCatching { ensureApi().steerSubagent(runId, parent, text) }.fold(
                    onSuccess = { subagentSteerReply(202) },
                    onFailure = { err ->
                        if (err is HubHttpException) subagentSteerReply(err.code, err.errorCode)
                        else subagentSteerReply(0)
                    },
                )
            }
            if (epoch != hostEpoch) return@launch
            _state.update { st ->
                st.copy(
                    subagentCaps = if (reply.dropCapability) emptyList() else st.subagentCaps,
                    subagentView = st.subagentView?.takeIf { it.runId == runId }?.let { v ->
                        v.copy(
                            steerSending = false,
                            steerDraft = if (reply.clearInput) "" else v.steerDraft,
                            steerHint = reply.text,
                        )
                    } ?: st.subagentView,
                )
            }
        }
    }

    /**
     * 只读页的取数循环：先拉一次，之后**仅当** run 还活着才每 2 s 再拉（[subagentPollIntervalMs]）。
     * 内容没变就不写 state（指纹 [subagentHistorySignature]）：每 2 s 整块重画会把用户正读的正文掀掉。
     * 每一步都先比世代号 [token]：切到另一行之后，上一行迟到的回包一律丢（不许画进新行）。
     */
    private suspend fun pollSubagentChild(childId: String, parent: String, token: Long) {
        val epoch = hostEpoch
        var signature: String? = null
        while (true) {
            if (token != subagentViewToken) return
            val view = _state.value.subagentView ?: return
            if (!subagentChildAttached(view.childSessionId == childId, parent, _state.value.currentId)) return
            val page = withContext(Dispatchers.IO) {
                runCatching { ensureApi().historyPage(childId, limit = SUBAGENT_HISTORY_LIMIT) }
            }
            if (epoch != hostEpoch || token != subagentViewToken) return
            val now = _state.value.subagentView ?: return
            if (now.childSessionId != childId || now.parentSessionId != parent) return
            page.onSuccess { p ->
                val sig = subagentHistorySignature(p.raw)
                if (sig != signature) {
                    signature = sig
                    val messages = parseHistoryMessages(p.raw, 1L)
                    _state.update { st ->
                        st.copy(
                            subagentView = st.subagentView
                                ?.takeIf { it.childSessionId == childId }
                                ?.copy(messages = messages, loading = false, error = null)
                                ?: st.subagentView,
                        )
                    }
                }
            }.onFailure { err ->
                _state.update { st ->
                    st.copy(
                        subagentView = st.subagentView
                            ?.takeIf { it.childSessionId == childId }
                            ?.copy(loading = false, error = err.message ?: Strings.t("error.client.unknown"))
                            ?: st.subagentView,
                    )
                }
            }
            val interval = subagentPollIntervalMs(attached = true, alive = view.alive) ?: return
            delay(interval)
        }
    }

    /**
     * 用一份原始历史整体重排消息列表（key 从 1 开始）。
     * 只用于「整份替换」（打开会话 / 全量重拉）；「更早一页」走 [loadEarlier]（只插前面，已有 key 不动）。
     */
    private fun applyHistory(raw: List<String>, hasMore: Boolean, fromCache: Boolean) {
        sessionRaw = ArrayList(raw)
        olderKeyFloor = OLDER_KEY_BASE
        val parsed = attachUserAttachments(parseHistoryMessages(sessionRaw, 1L), sentAttachments)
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
        val epoch = hostEpoch
        val openSeq = historyScopeSeq
        val cursor = sessionRaw.firstOrNull()?.let { rawEntryId(it) }
        _state.update { it.copy(loadingMoreHistory = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (cursor == null) null else ensureApi().historyPage(id, limit = HISTORY_PAGE, before = cursor)
                }
            }
            if (epoch != hostEpoch || openSeq != historyScopeSeq || _state.value.currentId != id) return@launch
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

    /**
     * 把一页更早的历史插到列表前面：去重与 key（落在已有 key 之下）都在纯函数 `planOlderPage` 里，
     * 这里只做落地（raw 侧同一把 entryId 去重，缓存不会把同一段再喂回分页）。
     */
    private fun applyOlderPage(id: String, page: HubApi.HistoryPage) {
        val parsed = attachUserAttachments(parseHistoryMessages(page.raw, 1L), sentAttachments)
        val plan = planOlderPage(existing = _state.value.messages, page = parsed, floor = olderKeyFloor)
        olderKeyFloor = plan.floor
        val nextCursor = page.nextBefore ?: page.raw.firstOrNull()?.let { rawEntryId(it) }
        sessionRaw = ArrayList(mergeRawAround(sessionRaw, page.raw, placeOlder = true))
        // 没有下页游标就没法继续翻（老会话缺 entryId）：别把「加载更早」按钮永远挂在那里
        val hasMore = page.hasMore && nextCursor != null
        _state.update {
            it.copy(
                messages = plan.messages,
                loadingMoreHistory = false,
                historyTruncated = hasMore,
                historyFromCache = false,
                // 只增不减：MessageList 据此在「更早一页」落地后按 key 回到原来的可见偏移
                // （整页都是重复内容时列表没变，不必记一次落地）
                olderPagesLoaded = if (plan.added > 0) it.olderPagesLoaded + 1 else it.olderPagesLoaded,
            )
        }
        saveCache(id, sessionRaw, hasMore, sessionRaw.size)
    }

    /** 全量重拉（老服务端 / 游标失效）：整体替换，`hasMore` 归零。 */
    private suspend fun reloadAllHistory(id: String) {
        val epoch = hostEpoch
        val openSeq = historyScopeSeq
        val result = withContext(Dispatchers.IO) {
            runCatching { ensureApi().historyPage(id, limit = 0) }
        }
        if (epoch != hostEpoch || openSeq != historyScopeSeq || _state.value.currentId != id) return
        result.onSuccess { page ->
            applyHistory(page.raw, hasMore = page.hasMore, fromCache = false)
            saveCache(id, page.raw, page.hasMore, page.total)
        }.onFailure { err ->
            _state.update { it.copy(loadingMoreHistory = false) }
            warn(Strings.t("vm.loadEarlierFailed", "detail" to (err.message ?: Strings.t("error.client.unknown"))))
        }
    }

    /** 兼容旧入口名（历史按钮曾经直呼全量重拉）。 */
    fun loadFullHistory() = loadEarlier()

    /**
     * 拉会话的**全局刻度**（`/v1/sessions/:id/marks`，PLAN r5 §1.1）：右侧进度条刻度的唯一真源。
     * 失败（老 hub 404 / 断网）保持旧值不报错 —— 进度条会降级到已加载区刻度并在 UI 上标识。
     */
    fun refreshMarks(id: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().marks(id) }
            }
            if (_state.value.currentId != id) return@launch
            result.onSuccess { page ->
                _state.update { it.copy(marks = page.marks, marksTruncated = page.truncated) }
            }
        }
    }

    /**
     * 进度条跳到了**还没加载**的刻度（PLAN r5 §0.1 的「必须能触发懒加载」）：按位置拉
     * `history?around=<entryId>&limit=` 并把邻域并进 [UiState.messages]，落地后进度条按 entryId 补一次滚动。
     *
     * `404 unknown_entry` ⇒ 提示「该检查点已不存在」并重拉刻度（服务端已没有这一条，时刻表过期了）。
     */
    fun loadAround(entryId: String) {
        val id = _state.value.currentId ?: return
        if (entryId.isBlank() || loadingAroundEntry == entryId) return
        val epoch = hostEpoch
        val openSeq = historyScopeSeq
        loadingAroundEntry = entryId
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().historyAround(id, entryId, HISTORY_PAGE) }
            }
            if (epoch != hostEpoch || openSeq != historyScopeSeq || _state.value.currentId != id) return@launch
            loadingAroundEntry = null
            val page = result.getOrNull()
            if (page == null) {
                val err = result.exceptionOrNull()
                val code = (err as? HubHttpException)?.errorCode
                warn(
                    if (code == "unknown_entry") Strings.t("error.unknown_entry")
                    else Strings.t(
                        "error.client.loadAroundFailed",
                        "message" to (err?.message ?: Strings.t("error.client.unknown")),
                    ),
                )
                if (code == "unknown_entry") refreshMarks(id)
                return@launch
            }
            if (page.raw.isEmpty()) return@launch
            applyAroundPage(id, page)
        }
    }

    /**
     * `around` 一页并进已加载列表。口径与 [applyOlderPage] 一致：**已有条目的 key 一个不变**
     * （LazyColumn 不重建它们，展开态/滚动位置都不跳），新条目按 entryId 去重后按页内顺序插入。
     *
     * [fullLoad] = 这是一份**全量**（`?limit=0`，[loadOldest] 用）：它之后没有「更早」了，所以
     * `historyTruncated` 以服务端的 `hasMore` 为准，不再用「补上了更旧一段 ⇒ 可能还有」的估法。
     * 合并语义共用（绝不整段替换丢中间段）。
     */
    private fun applyAroundPage(id: String, page: HubApi.HistoryPage, fullLoad: Boolean = false) {
        val st = _state.value
        val parsed = attachUserAttachments(parseHistoryMessages(page.raw, 1L), sentAttachments)
        // 已加载区是「从尾部往前的连续一段」⇒ 它的全局起点可由 `total - 已加载条数` 估出来。
        // 页面整段都落在这之前、且与已加载区没有交集 ⇒ 走「整段前置」（跳到很久以前的刻度，最常见）。
        val loadedStart = (page.total - sessionRaw.size).coerceAtLeast(0)
        val pageStart = page.anchorIndex ?: loadedStart
        val pageEnd = pageStart + page.raw.size
        val loadedIds = sessionRaw.mapNotNull(::rawEntryId).toHashSet()
        val overlaps = page.raw.any { raw -> rawEntryId(raw)?.let { it in loadedIds } == true }
        val placeOlder = sessionRaw.isEmpty() || (!overlaps && pageEnd < loadedStart)
        val plan = planAroundMerge(
            existing = st.messages,
            page = parsed,
            placeOlder = placeOlder,
            nextKey = { nextKey.getAndIncrement() },
        )
        if (plan.added == 0) return
        val hasMore = when {
            fullLoad -> page.hasMore
            plan.extendsOlder -> page.hasOlder ?: st.historyTruncated
            else -> st.historyTruncated
        }
        sessionRaw = ArrayList(sessionRawAfterAround(sessionRaw, page.raw, fullLoad, placeOlder))
        _state.update {
            it.copy(
                messages = plan.messages,
                historyTruncated = hasMore,
                historyFromCache = false,
            )
        }
        saveCache(id, sessionRaw, hasMore, sessionRaw.size, full = fullLoad)
    }

    /**
     * 一键回到最早（history-reach-r1 A1）：一次 `?limit=0` 把整段历史拉下来，走 [applyAroundPage] 的
     * **合并**语义（已有条目的 key 一个不变，不整段替换、不丢中间段），落地后由 UI 的
     * [UiState.scrollToOldestTick] 滚到最旧一条。
     *
     * 体积门 [FULL_MAX_ENTRIES] / [FULL_CACHE_MAX_BYTES]（[cacheWritable]）：超门就不吃这份全量，
     * 保持现有分页状态并给一行说明（用户仍可逐页「加载更早」，只是不一次拉到手机上）。
     */
    fun loadOldest() {
        val id = _state.value.currentId ?: return
        val st = _state.value
        if (st.loadingOldest || st.loadingMoreHistory) return
        // 负缓存命中（P2c）：这个会话上次已经超门，不再发 `/history?limit=0`，只把说明条再出一遍。
        // UI 侧同时把入口置灰（[UiState.oldestOverGateNote]），这里兼底护住其他调用方。
        val decision = planOldestRequest(oldestOverGate[id])
        if (!decision.load) {
            _state.update { it.copy(oldestOverGateNote = decision.note) }
            decision.note?.let(::warn)
            return
        }
        _state.update { it.copy(loadingOldest = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().historyPage(id, limit = 0) }
            }
            // 世代/会话换过：这份全量属于上一个会话，整轮丢弃（但要把转圈归位）。
            if (_state.value.currentId != id) {
                _state.update { it.copy(loadingOldest = false) }
                return@launch
            }
            val page = result.getOrNull()
            if (page == null) {
                _state.update { it.copy(loadingOldest = false) }
                warn(Strings.t("vm.jumpOldestFailed", "detail" to (result.exceptionOrNull()?.message ?: Strings.t("error.client.unknown"))))
                return@launch
            }
            val total = maxOf(page.total, page.raw.size)
            val bytes = rawPayloadBytes(page.raw)
            if (!cacheWritable(bytes, total)) {
                // 记进内存负缓存：本进程内再点「↑ 最早」直接出说明条，不重下这份超门全量（P2c）。
                val note = oldestGateNote(total, bytes)
                oldestOverGate[id] = note
                _state.update { it.copy(loadingOldest = false, oldestOverGateNote = note) }
                warn(note)
                return@launch
            }
            applyAroundPage(id, page, fullLoad = true)
            _state.update {
                it.copy(
                    loadingOldest = false,
                    scrollToOldestTick = it.scrollToOldestTick + 1,
                    // 全量落地后没有更早的了；`applyAroundPage` 在「一条都没新增」时早退，这里兜住。
                    historyTruncated = if (page.hasMore) it.historyTruncated else false,
                )
            }
        }
    }

    /* --------------------------- 压缩前历史（原始条目，只读） --------------------------- */

    /**
     * 打开「压缩前历史」只读视图（dispatch-r8 A2）：`GET /v1/sessions/:id/entries`，**只在打开时拉一次**。
     *
     * 为什么要这条路由：`/history` 只给当前分支的可见消息，被压缩掉的与被放弃的分支只有 `get_entries`
     * 看得到（`pi-hub/docs/PROTOCOL.md:164`）。本函数**不**改 `messages` / `historyTruncated` / 刻度语义，
     * 也不碰 SSE：主聊天那条流完全不受影响。
     */
    fun openSessionEntries(id: String) {
        if (id.isBlank()) return
        _state.update { it.copy(sessionEntries = SessionEntriesView(sessionId = id, loading = true)) }
        loadEntriesPage(id, since = null)
    }

    /** 「加载后续条目」：用上一页的 `nextSince` 续一页（entry id 是持久游标）；没有游标就不再请求。 */
    fun loadMoreSessionEntries() {
        val view = _state.value.sessionEntries ?: return
        if (view.loading || view.loadingMore) return
        val cursor = view.nextSince ?: return
        _state.update { it.copy(sessionEntries = view.copy(loadingMore = true)) }
        loadEntriesPage(view.sessionId, since = cursor)
    }

    fun closeSessionEntries() {
        _state.update { it.copy(sessionEntries = null) }
    }

    /** 一次 `entries` 读（IO 上）：归零重拉一次的口径在 [HubApi.entries] → [withStaleCursorRetry] 里。 */
    private fun loadEntriesPage(id: String, since: String?) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().entries(id, since) }
            }
            _state.update { st ->
                // 视图关了/换了会话：迟到回包整份丢弃（但它自己那份 loading 已经随视图一起没了）。
                val view = st.sessionEntries?.takeIf { it.sessionId == id } ?: return@update st
                result.fold(
                    onSuccess = { page ->
                        val merged = mergeEntries(
                            SessionEntriesPage(view.entries, view.leafId, view.nextSince),
                            page,
                        )
                        st.copy(
                            sessionEntries = view.copy(
                                entries = merged.entries,
                                leafId = merged.leafId,
                                nextSince = merged.nextSince,
                                loading = false,
                                loadingMore = false,
                                error = null,
                            )
                        )
                    },
                    onFailure = { err ->
                        st.copy(
                            sessionEntries = view.copy(
                                loading = false,
                                loadingMore = false,
                                error = entriesErrorText(err),
                            )
                        )
                    },
                )
            }
        }
    }

    /** 读原始条目失败的提示：游标失效**只归零重拉一次**（重拉仍失败才到这里）；404 = 会话被删。 */
    private fun entriesErrorText(err: Throwable): String = when {
        isStaleCursor(err) -> Strings.t("vm.staleCursor")
        (err as? HubHttpException)?.code == 404 -> Strings.t("vm.sessionGone")
        else -> Strings.t("vm.fetchRawFailed", "detail" to (err.message ?: Strings.t("error.client.unknown")))
    }

    /* --------------------------- 回退到任意点位（rewind-any-point-r1 N6） --------------------------- */

    /**
     * 打开「回退到任意点位」选择器：拉一次 `GET /v1/sessions/:id/entries`（全量、不传 limit），
     * 把原始条目传成 [RewindEntry]（纯解析 `parseRewindEntries`，坏行跳过），可回退点由
     * `RewindPoints.kt#rewindPointsFromEntries` 现算（默认只列活动路径）。
     * 不改主聊天 messages / 刻度 / SSE，也不自动发送任何消息。
     */
    fun openRewindPicker(id: String? = null) {
        val sid = id?.trim()?.takeIf { it.isNotEmpty() } ?: _state.value.currentId ?: return
        _state.update { it.copy(rewindPicker = RewindPickerState(sessionId = sid, loading = true)) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { ensureApi().entries(sid) } }
            _state.update { st ->
                // 选择器关了/换了会话：迟到回包整份丢弃。
                val view = st.rewindPicker?.takeIf { it.sessionId == sid } ?: return@update st
                result.fold(
                    onSuccess = { page ->
                        st.copy(
                            rewindPicker = view.copy(
                                entries = parseRewindEntries(page.entries.map { it.raw }),
                                leafId = page.leafId,
                                loading = false,
                                error = null,
                            )
                        )
                    },
                    onFailure = { err ->
                        val detail = (err as? HubHttpException)?.hint ?: err.message
                        st.copy(
                            rewindPicker = view.copy(
                                loading = false,
                                error = Strings.t(
                                    "rewind.pickerError",
                                    "message" to (detail ?: Strings.t("error.client.unknown")),
                                ),
                            )
                        )
                    },
                )
            }
        }
    }

    /** 「显示旧分支点位」开关：只切开关重算（不重新拉网络）。 */
    fun toggleRewindIncludeBranches() {
        _state.update { st ->
            val view = st.rewindPicker ?: return@update st
            st.copy(rewindPicker = view.copy(includeOffPath = !view.includeOffPath))
        }
    }

    /** 「显示全部条目」开关（记账/设置条目，rewind-fidelity-r1）：只切开关重算（不重新拉网络）。 */
    fun toggleRewindIncludeAll() {
        _state.update { st ->
            val view = st.rewindPicker ?: return@update st
            st.copy(rewindPicker = view.copy(includeAll = !view.includeAll))
        }
    }

    fun closeRewindPicker() {
        _state.update { it.copy(rewindPicker = null) }
    }

    fun cancelRewindConfirm() {
        _state.update { it.copy(rewindConfirm = null) }
    }

    /**
     * 请求二次确认（长按「回退到此处」/ 选择器点选共用）：先过纯判据 [rewindConfirmPlan]，
     * disabled 只给提示不弹层；可确认就落 `UiState.rewindConfirm` 交给 `RewindConfirmDialog`。
     * 流式中（D1）也给确认层，只是 `plan.abortFirst=true` —— 确认后由 [rewindToEntry] 先 abort 再 `/tree`。
     */
    fun requestRewindConfirm(entryId: String?, warning: String? = null) {
        val target = entryId?.trim().orEmpty()
        val plan = rewindConfirmPlan(
            streaming = _state.value.streaming,
            readOnly = false,
            hasEntry = target.isNotEmpty(),
            warning = warning,
            attachRewind = _state.value.attachRewindAvailable,
        )
        if (plan.action != RewindConfirmAction.CONFIRM) {
            val key = plan.messageKey ?: "rewind.confirmNoEntry"
            _state.update {
                it.copy(warnBanner = Strings.t(key), warnLevel = BannerLevel.WARN, rewindConfirm = null)
            }
            return
        }
        _state.update {
            it.copy(rewindConfirm = RewindConfirmState(entryId = target, warn = plan.warn), warnBanner = null)
        }
    }

    /**
     * 长按/右键「回到此处」直达入口（assistant 行、过程块（思考/工具调用）与已进入对话的系统通知共用）：
     * 入口统一过 [rewindHereEntryId]；无 entryId（旧会话 / 流式中尚未落盘的 live 行）⇒ [rewindConfirmPlan] 给 `rewind.confirmNoEntry`。
     * R9：旧服务端 live user 行还没带回 entryId 时，先按需拉最新一页 history 对账（[reconcileLiveUserEntryIds]），
     * 配上了就用新锚点；仍配不上（真老会话/非 live 行）照旧 `rewind.confirmNoEntry` 诚实提示，不编造。
     * 确认后走 [confirmRewindEntry] → [rewindToEntry]（同会话 `/tree <entryId>`，不 fork/不自动 send）。
     */
    fun startRewindHere(msg: ChatMessage) {
        val anchored = rewindHereEntryId(msg.entryId)
        if (anchored != null) {
            requestRewindConfirm(anchored)
            return
        }
        viewModelScope.launch {
            reconcileLiveUserEntryIds()
            val refreshed = _state.value.messages.firstOrNull { it.key == msg.key } ?: msg
            requestRewindConfirm(rewindHereEntryId(refreshed.entryId))
        }
    }

    /** 确认弹层的「回退」：关确认层并执行 [rewindToEntry]。 */
    fun confirmRewindEntry(entryId: String?) {
        _state.update { it.copy(rewindConfirm = null) }
        rewindToEntry(entryId)
    }

    /**
     * 回退到任意点位（rewind-any-point-r1 N6）：走既有内置 `/tree <entryId>`（[rewindCommandText]）
     * 在**同一会话**原地换叶 → 重载 `/history` → [applyHistory] + [saveCache]。
     *
     * 口径：不 fork、不 `openSession`、不自动 send（纯回退）；失败不吞（`rewind.failed` + hint/message，
     * 不谎报换叶失败）；流式中（D1）先 [abortAndAwaitSettled]（abort 端点 → 等非 streaming），
     * abort 失败/等不到 settled 就用 `rewind.confirmBusy` 诚实提示并**不**发 `/tree`。
     */
    fun rewindToEntry(entryId: String?) {
        val target = entryId?.trim().orEmpty()
        val plan = rewindConfirmPlan(
            streaming = _state.value.streaming,
            readOnly = false,
            hasEntry = target.isNotEmpty(),
            attachRewind = _state.value.attachRewindAvailable,
        )
        if (plan.action != RewindConfirmAction.CONFIRM) {
            val key = plan.messageKey ?: "rewind.confirmNoEntry"
            _state.update { it.copy(warnBanner = Strings.t(key), warnLevel = BannerLevel.WARN) }
            return
        }
        val id = _state.value.currentId
        if (id == null) {
            _state.update {
                it.copy(warnBanner = Strings.t("rewind.confirmNoEntry"), warnLevel = BannerLevel.WARN)
            }
            return
        }
        val epoch = hostEpoch
        _state.update {
            it.copy(
                editingMessageKey = null,
                editDraft = null,
                rewindEditDraft = null,
                statusText = Strings.t("vm.rewinding"),
                warnBanner = null,
                error = null,
            )
        }
        viewModelScope.launch {
            // D1：流式中先 abort 当前 run、等至非 streaming/settled，再发 /tree（不再死拒）；
            // abort 失败/等不到 settled ⇒ 诚实提示（rewind.confirmBusy），不假装已停下。
            if (plan.abortFirst && !abortAndAwaitSettled(id)) {
                _state.update {
                    it.copy(
                        statusText = null,
                        warnBanner = Strings.t("rewind.confirmBusy"),
                        warnLevel = BannerLevel.WARN,
                    )
                }
                return@launch
            }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    withTimeoutOrNull(REWIND_TIMEOUT_MS) {
                        ensureApi().runNativeCommand(id, rewindCommandText(target))
                    }
                }
            }
            val result = res.getOrNull()
            if (result == null) {
                val err = res.exceptionOrNull()
                val reason = when {
                    err is HubHttpException && err.errorCode == "attached_read_only" ->
                        Strings.t("rewind.confirmReadOnly")
                    err is HubHttpException -> err.hint ?: err.message
                    !err?.message.isNullOrBlank() -> err.message!!
                    else -> Strings.t("error.client.unknown")
                }
                _state.update {
                    it.copy(statusText = null, error = Strings.t("rewind.failed", "message" to reason))
                }
                return@launch
            }
            // 等回包期间切了主机/会话：不能把结果落到别的会话上。
            if (epoch != hostEpoch || _state.value.currentId != id) return@launch
            val refreshed = withContext(Dispatchers.IO) {
                runCatching { ensureApi().historyPage(id, limit = 0) }
            }
            if (epoch != hostEpoch || _state.value.currentId != id) return@launch
            refreshed.onSuccess { page ->
                applyHistory(page.raw, hasMore = page.hasMore, fromCache = false)
                saveCache(id, page.raw, page.hasMore, page.total)
                _state.update {
                    it.copy(
                        statusText = null,
                        rewindPicker = null,
                        rewindConfirm = null,
                        uiNotice = Strings.t("rewind.done"),
                    )
                }
            }.onFailure { err ->
                // /tree 已成功（换叶已生效）：刷新失败只提示，不谎报「回退失败」。
                val detail = (err as? HubHttpException)?.hint ?: err.message
                _state.update {
                    it.copy(
                        statusText = null,
                        rewindPicker = null,
                        rewindConfirm = null,
                        uiNotice = Strings.t("rewind.done"),
                        warnBanner = Strings.t(
                            "vm.refreshFailedCache",
                            "detail" to (detail ?: Strings.t("error.client.unknown")),
                        ),
                        warnLevel = BannerLevel.WARN,
                    )
                }
            }
        }
    }

    /* --------------------------- 会话本地缓存 --------------------------- */

    /**
     * 写缓存（开关关掉就什么都不做）；IO 上写，写完刷新用量。附件索引一并写。
     *
     * 两个并发防线：① 每次调用捕获当时的会话世代（[historyScopeSeq]），旧一轮会话滞后的写入
     * 不得把新一轮刚拉到的内容盖回旧值；② 写入串行化（[cacheWriteMutex]），避免大文件旧写入
     * 最后完成把新内容覆盖掉。
     */
    private fun saveCache(id: String, raw: List<String>, hasMore: Boolean, total: Int, full: Boolean = false) {
        if (!_state.value.cacheEnabled) return
        val attachments = sentAttachments
        if (raw.isEmpty() && attachments.isEmpty()) return
        // 全量的体积/条数门（history-reach-r1 A1）：超门**不覆盖**已有缓存（那份只有已加载页，
        // 够首屏用），绝不用一份 5MB 的正文把旧文件顶掉。
        if (full && !cacheWritable(rawPayloadBytes(raw), raw.size)) return
        val epoch = hostEpoch
        val openSeq = historyScopeSeq
        val payload = ArrayList(raw)
        viewModelScope.launch {
            cacheWriteMutex.withLock {
                if (epoch != hostEpoch || openSeq != historyScopeSeq) return@withLock
                withContext(Dispatchers.IO) {
                    runCatching { historyCache.save(id, payload, hasMore, total, attachments) }
                    // 每次写完都按 LRU 压回预算（§HistoryPaging#CACHE_LRU_MAX_BYTES）——**不只全量写**：
                    // 逐页写单份很小，但一份份累起来照样能把 32 MiB 预算超出去（P2b 复核）。
                    // 删只删「最久没打开」的，刚写完的这份（keep = id）永远不删。
                    runCatching { historyCache.pruneLru(id) }
                }
            }
            refreshCacheStats()
        }
    }

    /** 刷新缓存用量（设置页）：只统计**当前激活主机**的目录（实例按主机取，见 [historyCache]）。 */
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
                _state.update { it.copy(uiNotice = if (n > 0) Strings.t("vm.cacheClosedCleared", "n" to n) else Strings.t("vm.cacheClosed")) }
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

    /** 「立即清理」：清掉**当前主机**的全部本地会话缓存（缓存是索引，可随时重建；其他主机的目录不动）。 */
    fun clearCacheNow() {
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { runCatching { historyCache.clear(0) }.getOrDefault(0) }
            _state.update { it.copy(uiNotice = if (n > 0) Strings.t("vm.cacheCleared", "n" to n) else Strings.t("vm.cacheEmpty")) }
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
        invalidateQueueOps()
        stopSse()
        stopLeaseLoop()
        stopSubagentPoll()
        clearUiRequests()
        resetPendingDeltas()
        lastSeq = 0L
        liveEpoch = null
        // peek-mode-r1：「发送即接管」标记与只读提示都属于上一个会话；新会话窗口两者都清零
        claimedLive = null
        historyScopeSeq++
        nextKey.set(1L)
        sessionRaw = ArrayList()
        olderKeyFloor = OLDER_KEY_BASE
        _state.update {
            it.copy(
                currentId = null, currentTitle = if (cwd.isNotBlank()) workspaceName(cwd) else "", messages = emptyList(),
                peekNote = "",
                attachRelayConnected = false,
                attachRelayOps = emptyList(),
                attachRewindAvailable = false,
                // 队列属于上一个会话（queue-reorder-r1）：回新会话窗口清空并作废挂起的改序回调。
                queueSteering = emptyList(),
                queueFollowUp = emptyList(),
                queueItems = null,
                queueVersion = 0,
                queueMoveBusy = false,
                queueReorderConfirm = null,
                subagentRuns = emptyList(),
                subagentBadge = "",
                subagentCaps = emptyList(),
                subagentListOpen = false,
                subagentView = null,
                streaming = false, statusText = null, error = null, loadingHistory = false,
                historyFromCache = false, historyTruncated = false, loadingMoreHistory = false,
                loadingOldest = false, scrollToOldestTick = 0, oldestOverGateNote = null,
                showSettings = false, activeCwd = cwd,
                contextUsage = null, serverStats = null, draftRestore = null,
                sessionSelection = false, selectedSessionIds = emptySet(),
                turnSelection = false, selectedTurnKeys = emptySet(),
                collapsedUserKeys = emptySet(),
                expandedWorkspace = null,
                editingMessageKey = null,
                editDraft = null,
                rewindEditDraft = null,
                // 回「新会话窗口」按工作区键取附件（与草稿同口径），同一项目切回来附件还在。
            ).rekeyAttachments()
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

    /**
     * 建立/保持**全局**事件流（`GET /v1/events`，契约 id `global-events`，dispatch-r13 S-LIVE/A-LIVE）。
     *
     * 为什么不挂在 [startSse] 上：U4 的根因就是全局 live 帧只投递给「已有一条 per-session SSE」的
     * 客户端，而安卓只在 `peek.follow` 的当前会话才 [startSse]。这里起一条**不依附任何会话**的流：
     * 首屏、没开会话、只读打开历史会话时也收 `live_sessions` 快照与 `session_live`/`session_added`/
     * `session_deleted`，工作区组头蓝转圈与不活跃标记（[workspaceGroupIndicator]）才能实时变。
     *
     * 与 per-session SSE 各一条、互不 cancel；同一帧从两条流都到达也无害：
     * [applyLiveFrameToSessions] / [reduceLiveRows] 无变化时返回同一实例，`StateFlow` 相等不发射。
     * 幂等：同一主机世代已有活连接就直接返回；`hostEpoch` 变了旧流自断。
     */
    private fun startGlobalSse() {
        if (!prefs.hasConfig()) return
        if (globalSseJob?.isActive == true && globalSseEpoch == hostEpoch) return
        stopGlobalSse()
        globalSseEpoch = hostEpoch
        globalSseJob = viewModelScope.launch {
            // 心跳判死（与 startSse 同口径）：服务端每 15 s 一帧 ping，75 s 没帧 ⇒ 主动 cancel 重连。
            launch {
                while (isActive) {
                    delay(FRAME_CHECK_MS)
                    val seen = globalSseLastFrameAt
                    if (seen > 0 && System.currentTimeMillis() - seen > FRAME_SILENCE_MS) {
                        globalSseCall?.cancel()
                    }
                }
            }
            var fails = 0
            while (isActive && globalSseEpoch == hostEpoch) {
                val apiNow = ensureApi()
                globalSseLastFrameAt = System.currentTimeMillis()
                // 一次连接可能连发两帧 Live（`: live` 注释 + data live）：边界只处理第一次，
                // 第二帧（data live）的 sessionsDigest 补给基线（不重复重拉）。
                var boundaryHandled = false
                val handleLive: (Long?, String?, String?) -> Unit = { _, _, digest ->
                    if (!boundaryHandled) {
                        boundaryHandled = true
                        val plan = planGlobalLiveSync(globalSessionsDigest, digest, reconnect = globalBoundarySeen)
                        globalSessionsDigest = plan.nextDigest
                        globalBoundarySeen = true
                        // E4：摘要变化或重连后重拉会话列表（外部 TUI 新建的会话不在推送集合里）。
                        if (plan.reload) refreshSessions(quiet = true)
                    } else if (digest != null) {
                        globalSessionsDigest = digest
                    }
                }
                try {
                    // 全局流无 since/seq/回放：每次重连只要新的边界 + live_sessions 快照。
                    apiNow.globalEvents(
                        onLive = handleLive,
                        onEvent = { _, obj -> applyGlobalEvent(obj) },
                        onFrame = { globalSseLastFrameAt = System.currentTimeMillis() },
                        onCallStarted = { call -> globalSseCall = call },
                    )
                    fails = 0
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val code = (e as? HubHttpException)?.code
                    android.util.Log.w("pi-hub-sse", Strings.t("vm.log.globalEventsDisconnected", "code" to code, "detail" to (e.message ?: "")))
                    // 旧服务端没有全局端点（404）⇒ 静默停订（per-session SSE 照旧），不报错。
                    if (shouldGiveUp(code)) break
                }
                globalSseCall = null
                if (!isActive || globalSseEpoch != hostEpoch) break
                fails++
                if (fails >= SSE_MAX_FAILS) break
                delay(sseBackoffMs(fails))
            }
        }
    }

    /** 断开全局事件流（切主机/删光主机/退后台/进程回收）；只收自己那条，不碰 per-session SSE。 */
    private fun stopGlobalSse() {
        globalSseEpoch = -1
        globalSseCall?.cancel()
        globalSseCall = null
        globalSseJob?.cancel()
        globalSseJob = null
    }

    /**
     * 全局事件流（`GET /v1/events`）一帧的分流：只认四类全局帧（[globalFrameKind]），其余一律忽略。
     * 全局流不投递会话增量，所以**不碰** messages / streaming / lastSeq / 用户输入缓冲（不串会话消息）；
     * 四类帧都复用 per-session SSE 那份处理器（[onLiveStatusFrame] / [onSessionAdded] / [onSessionDeleted]）。
     */
    private fun applyGlobalEvent(e: JSONObject) {
        when (globalFrameKind(e.optString("type"))) {
            GlobalFrameKind.LIVE, GlobalFrameKind.SNAPSHOT -> onLiveStatusFrame(e)
            GlobalFrameKind.ADDED -> onSessionAdded(e)
            GlobalFrameKind.DELETED -> onSessionDeleted(e)
            GlobalFrameKind.IGNORED -> Unit
        }
    }

    /**
     * 「发送即接管」（peek-mode-r1）：`prompt` 成功 ⇒ 本端是写者。收掉只读提示，没流就把流接上。
     * 幂等：已经有同一会话的流时只收提示行，不重建连接（双流会让 seq 去重看到双源）。
     */
    private fun claimLive(id: String) {
        claimedLive = id
        if (_state.value.peekNote.isNotEmpty() || _state.value.attachRewindAvailable || _state.value.attachRelayConnected) {
            _state.update {
                it.copy(
                    peekNote = "",
                    attachRelayConnected = false,
                    attachRelayOps = emptyList(),
                    attachRewindAvailable = false,
                )
            }
        }
        if (sseSession?.id != id) startSse(id)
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
            // 连续失败次数：只用来做退避与「彻底连不上」的收口，不影响正常重连。
            var fails = 0
            while (isActive && _state.value.currentId == id) {
                val apiNow = ensureApi()
                session.lastFrameAt = System.currentTimeMillis()
                synchronized(session.lock) { session.replayFrames.clear() }
                // 一次连接可能连发两帧 Live（`: live` 注释 + data live）；边界/回放/游标只处理第一次。
                var boundaryDone = false
                try {
                    apiNow.events(
                        id = id,
                        since = since,
                        firstConnect = first,
                        onReplay = { seq, obj ->
                            // 首连 `live` 边界前的回放帧：不能整段丢弃（快照与连流之间的增量/收尾只在这里）。
                            if (first) synchronized(session.lock) { session.replayFrames.add(seq to obj) }
                        },
                        onLive = { _, nextEpoch, _ ->
                            // 契约 C-CONN §2（`docs/PROTOCOL.md` 「命名空间」）：`live.epoch` 变了 = 服务端换了
                            // seq 命名空间（hub 重启 / 会话对象重建）⇒ 游标必须归零，不得再按旧 seq 去重。
                            val prevEpoch = liveEpoch
                            val hasEpoch = !nextEpoch.isNullOrBlank()
                            val epochChanged = hasEpoch && prevEpoch != null && nextEpoch != prevEpoch
                            if (!boundaryDone) {
                                boundaryDone = true
                                if (epochChanged) resetQueueForEpoch(id)
                                val nextSeq = planEpochReset(liveEpoch, nextEpoch, lastSeq)
                                if (!nextEpoch.isNullOrBlank()) liveEpoch = nextEpoch
                                if (nextSeq != lastSeq) {
                                    lastSeq = nextSeq
                                    since = nextSeq
                                    android.util.Log.w(
                                        "pi-hub-sse",
                                        Strings.t("vm.log.epochReset", "epoch" to liveEpoch, "since" to since),
                                    )
                                }
                                if (first) {
                                    val replay = synchronized(session.lock) {
                                        session.replayFrames.toList().also { session.replayFrames.clear() }
                                    }
                                    if (replay.isNotEmpty()) {
                                        applyReplayFrames(session, replay)
                                        val replaySeq = replay.maxOf { it.first }
                                        if (replaySeq > lastSeq) {
                                            lastSeq = replaySeq
                                            since = replaySeq
                                        }
                                    }
                                }
                                // 订阅边界后拉一次权威队列快照：补齐 queue_update 丢失/首连回放被筛选/ring 滚掉/
                                // hub 重启后 shadow version 重置的场景（旧服务端 404 静默跳过）。
                                if (!queueMoveInFlight) syncQueueSnapshot(id)
                                sseReady.complete(Unit)
                                first = false
                                // 连接真的活了：退避计数归零（契约 C-CONN §5）。
                                fails = 0
                                stopLeaseLoop()
                            } else if (hasEpoch && nextEpoch != prevEpoch) {
                                // 第二帧（data live 带 epoch）只补 epoch：首连首次观测到 epoch 时绝不能把
                                // 刚由回放推进的 lastSeq 归零；真 epoch 变化才归零并重拉权威队列。
                                liveEpoch = nextEpoch
                                if (prevEpoch != null) {
                                    lastSeq = 0L
                                    since = 0L
                                    resetQueueForEpoch(id)
                                    if (!queueMoveInFlight) syncQueueSnapshot(id)
                                    android.util.Log.w(
                                        "pi-hub-sse",
                                        Strings.t("vm.log.epochReset", "epoch" to liveEpoch, "since" to since),
                                    )
                                }
                            }
                        },
                        onEvent = { seq, obj ->
                            if (seq > lastSeq) lastSeq = seq
                            applyEvent(session, obj)
                        },
                        onGap = { gap ->
                            // 契约 C-CONN §4：服务端不回放 ring，只给 gap + live(since=latestSeq)。
                            // 老游标指向的事件已滑出窗口 ⇒ 归零到窗口末端（= 随后 live.since），
                            // 否则紧接着的重连会拿一个必然再 gap 的 since 去撞。
                            val latestSeq = gap.optLong("latestSeq", 0L)
                            lastSeq = latestSeq
                            since = latestSeq
                            android.util.Log.w(
                                "pi-hub-sse",
                                Strings.t("vm.log.gapOutOfWindow", "since" to gap.optLong("since", -1L), "oldest" to gap.optLong("oldestSeq", -1L), "latest" to latestSeq) +
                                    " oldest=${gap.optLong("oldestSeq", -1L)} latest=$latestSeq",
                            )
                            // 全量重拉该会话历史（复用 reloadAllHistory 的 `/history?limit=0`，不新增端点）。
                            if (session.gapReload.compareAndSet(false, true)) {
                                viewModelScope.launch { reloadAllHistory(id) }
                            }
                        },
                        onFrame = { session.lastFrameAt = System.currentTimeMillis() },
                        onCallStarted = { call -> session.call = call },
                    )
                    fails = 0
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // r12 U-2：静默吞异常曾让「SSE 早被掐断」完全查不出来（长工具/插队窗口丢整段
                    // 增量，界面上只表现为「我发的话没出现」）。这里一律落一条警告，退避重连。
                    val code = (e as? HubHttpException)?.code
                    android.util.Log.w("pi-hub-sse", Strings.t("vm.log.eventsDisconnected", "code" to code, "since" to since, "detail" to (e.message ?: "")))
                    // 只有「凭据/会话真没了」才停订；409 锁冲突之类最多是暂时的，退避重连。
                    // （旧口径把整个 400..499 都 break ⇒ 一次 409 就永久停订，此后不再有任何增量。）
                    if (shouldGiveUp(code)) {
                        _state.update {
                            it.copy(error = e.message, streaming = false, statusText = null)
                        }
                        break
                    }
                }
                session.call = null
                if (lastSeq > 0) since = lastSeq
                if (!isActive || _state.value.currentId != id) break
                // 服务端 `closed` 帧（PLAN dispatch-r7 §2.2）：它**不关流**，是上面 onSessionClosed 自己
                // cancel 的。这条会话已经结束，不能进退避重连，也不该报「连不上」。
                val closedReason = session.closedReason
                if (closedReason != null) {
                    // 这一帧只结算一次：复核结论为「还活着 ⇒ 重连」时，别拿旧 reason 在下一轮再判一遍。
                    session.closedReason = null
                    val pending = closedFrameDecision(closedReason)
                    // reason=deleted 还要复核：服务端 stop 路径也发这个 reason（见 StreamEnd.kt）。
                    val action = if (pending == StreamEndAction.VerifyDeleted) {
                        deletedProbeDecision(probeSessionState(id))
                    } else {
                        pending
                    }
                    applyStreamEnd(session, id, action)
                    if (action != StreamEndAction.Reconnect) break
                } else {
                    // 读循环自己结束（EOF / IOException）：打**一次** `/state` 分清「会话没在跑」与「网络断」。
                    val action = streamEndProbeDecision(probeSessionState(id))
                    applyStreamEnd(session, id, action)
                    if (action == StreamEndAction.Idle || action == StreamEndAction.Deleted) break
                }
                // 断线：未答的扩展对话框一律作废（卡片不清会一直盖着已不存在的请求）
                clearUiRequests()
                // 断开期间续租约，别让服务端 10 min 空闲回收把长任务杀掉
                startLeaseLoop(id)
                fails++
                // 退避：2s → 4s → 8s → 封顶 10s（base × 2^(n-1)，契约 C-CONN §5）；连续 20 次仍连不上就报一次错收口。
                if (fails >= SSE_MAX_FAILS) {
                    _state.update {
                        it.copy(error = Strings.t("vm.eventStreamPaused", "n" to fails))
                    }
                    break
                }
                delay(sseBackoffMs(fails))
            }
        }
    }

    /**
     * 首连回放帧落地：先由纯函数 [planReplayFrames] 按当前历史筛掉重复/旧分支帧，
     * 再按原顺序走 [applyEvent]（replay=true ⇒ 工具按 toolId 就地更新、不重建卡片）。
     */
    private fun applyReplayFrames(session: SseSession, frames: List<Pair<Long, JSONObject>>) {
        if (frames.isEmpty()) return
        if (_state.value.currentId != session.id) return
        val events = frames.map { (_, obj) -> replayEventOf(obj) }
        val keep = planReplayFrames(_state.value.messages, events).toHashSet()
        replayApplyFlag.set(true)
        try {
            for (i in frames.indices) {
                if (i in keep) applyEvent(session, frames[i].second)
            }
        } finally {
            replayApplyFlag.set(false)
        }
    }

    /** 从已解析的回放帧 JSON 取参与筛选的字段（JSONObject 解析留在这里，纯逻辑单测不依赖 org.json）。 */
    private fun replayEventOf(e: JSONObject): ReplayEvent = ReplayEvent(
        type = e.optString("type"),
        text = e.optString("text"),
        delta = e.optString("delta"),
        thinking = e.optString("thinking"),
        turnIndex = e.intOrNull("turnIndex"),
        messageIndex = e.intOrNull("messageIndex"),
        entryId = e.stringOrNull("entryId"),
    )

    /**
     * SSE `closed`（PLAN dispatch-r7 §2.2）：只记账 + 主动 cancel 本次 Call。
     *
     * 实测：服务端发完 `closed` **不关流**（临时 hub 上 closed 之后 `: ping` 照发，读数见
     * `archive/dispatch-r7/A1.md`）⇒ 不主动收就一直挂着（判死计时照刷），界面永远停在「正在回答…」。
     * 真正的收尾在 [startSse] 的「同一次流结束」分支里做（reason=deleted 还要先打一次 `/state` 复核）。
     */
    private fun onSessionClosed(session: SseSession, reason: String) {
        session.closedReason = reason
        session.call?.cancel()
    }

    /**
     * 一次 `/state` 读数（PLAN dispatch-r7 §2.2）：**只在一次流结束时打一次**，不轮询、不重试。
     * 超时按失败算（读数不可信 ⇒ 调用方保留现状，不拿半截结论去改 UI）。
     */
    private suspend fun probeSessionState(id: String): SessionStateProbe =
        withTimeoutOrNull(STREAM_END_PROBE_TIMEOUT_MS) {
            withContext(Dispatchers.IO) { runCatching { ensureApi().state(id) } }.fold(
                onSuccess = { if (it.live) SessionStateProbe.Live else SessionStateProbe.Idle },
                onFailure = { err ->
                    if ((err as? HubHttpException)?.code == 404) SessionStateProbe.Missing else SessionStateProbe.Failed
                },
            )
        } ?: SessionStateProbe.Failed

    /**
     * 一条流结束后的收尾（动作来自 StreamEnd.kt 的纯函数）：只改状态/提示，**不**重连、**不**发新请求。
     * [StreamEndAction.Reconnect] / [StreamEndAction.Unknown] 什么都不改：退避重连由 [startSse] 现有循环接手。
     */
    private fun applyStreamEnd(session: SseSession, id: String, action: StreamEndAction) {
        when (action) {
            // 只是被停（会话文件还在）：保留行、顶栏「已结束」；**不**显示「连接断开」也不退避重连。
            StreamEndAction.Ended -> {
                stopLeaseLoop()
                endSubscription(session)
                _state.update {
                    if (it.currentId != id) it else it.copy(streaming = false, statusText = STREAM_END_TEXT_ENDED)
                }
            }
            // 会话没在跑：输入区挂「未运行 · 发送即启动」（同一语义只有这一份文案常量）。
            StreamEndAction.Idle -> {
                stopLeaseLoop()
                endSubscription(session)
                _state.update {
                    if (it.currentId != id) it
                    else it.copy(streaming = false, statusText = null, peekNote = PEEK_NOTE_IDLE)
                }
            }
            StreamEndAction.Deleted -> dropDeletedSession(session, id)
            StreamEndAction.VerifyDeleted, StreamEndAction.Reconnect, StreamEndAction.Unknown -> Unit
        }
    }

    /**
     * 本次订阅到此为止（不再重连）：把归属对象摘掉，别让 [claimLive] / 下一次 [startSse] 以为流还在
     * （否则「发送即接管」不会重新接流，用户发出去的话就永远没有回应）。
     * 只摘归属 + cancel Call，**不** cancel [sseJob]：本函数就跑在它里面。
     */
    private fun endSubscription(session: SseSession) {
        if (sseSession === session) sseSession = null
        session.call?.cancel()
        session.call = null
    }

    /**
     * 真删（`/state` 404，或 `closed`+deleted 复核确认）：抽屉摘行 + 一次性 INFO 提示；删的是当前
     * 会话 ⇒ 回空视图（复用 [newChat]，收流/清缓冲/清子代理都在里面）。**不**弹重试/错误（PLAN §2.1）。
     */
    private fun dropDeletedSession(session: SseSession, id: String) {
        val wasCurrent = _state.value.currentId == id
        endSubscription(session)
        _state.update { it.dropAttachmentsOfSessions(listOf(id)) }
        if (wasCurrent) newChat()
        stopLeaseLoop()
        _state.update { st ->
            val next = removeSessionRow(st.sessions, id)
            if (next === st.sessions) {
                st.copy(warnBanner = STREAM_END_TEXT_DELETED, warnLevel = BannerLevel.INFO)
            } else {
                st.copy(
                    sessions = next,
                    // 顺序表也吃「集合变化」：消失的 id 由 insertNewSessions 连带 ranks 一起摘掉。
                    sessionOrder = insertNewSessions(st.sessionOrder, orderEntries(next)),
                    // recentReport 同样按现存行清理：被删 id 从 order/ranks/seenReports 摘掉。
                    recentReport = commitRecentReports(st.recentReport, next, st.readAt, st.home, st.currentId).state,
                    sessionsTotal = remainingSessionTotal(st.sessionsTotal),
                    recentlyAdded = st.recentlyAdded - id,
                    warnBanner = STREAM_END_TEXT_DELETED,
                    warnLevel = BannerLevel.INFO,
                )
            }
        }
    }

    /**
     * SSE `session_deleted`（PLAN dispatch-r7 §2.1，dispatch-r8 A2 消费）：别的客户端真删了会话。
     *
     * 两条路径，都**不**重连、**不**弹错误：
     *   - 删的正是本流所在会话（`sseSession` 命中）⇒ 走 [dropDeletedSession]：摘行 + 回空视图 + 收流；
     *   - 删的是别的一条（本流是另一会话）⇒ [dropDeletedSessionRow]：只摘行，不碰当前流与消息。
     */
    private fun onSessionDeleted(e: JSONObject) {
        val id = deletedFrameSessionId(e.optString("id")) ?: return
        val stream = sseSession?.takeIf { it.id == id }
        if (stream != null) dropDeletedSession(stream, id) else dropDeletedSessionRow(id)
    }

    /**
     * `session_deleted` 里「删的不是当前会话」的那一半：只摘行 + 一次性 INFO 提示。
     *
     * 与 [dropDeletedSession] 共用同一份文案常量 [STREAM_END_TEXT_DELETED]；区别只在**不**碰流、
     * **不**调 [newChat]（别的会话被删，当前会话照旧），行不在列表里就什么都不改（不出无关提示）。
     */
    private fun dropDeletedSessionRow(id: String) {
        _state.update { st ->
            val next = removeSessionRow(st.sessions, id)
            if (next === st.sessions) {
                st
            } else {
                st.copy(
                    sessions = next,
                    // 顺序表也吃「集合变化」：消失的 id 由 insertNewSessions 连带 ranks 一起摘掉。
                    sessionOrder = insertNewSessions(st.sessionOrder, orderEntries(next)),
                    // recentReport 同样按现存行清理：被删 id 从 order/ranks/seenReports 摘掉。
                    recentReport = commitRecentReports(st.recentReport, next, st.readAt, st.home, st.currentId).state,
                    sessionsTotal = remainingSessionTotal(st.sessionsTotal),
                    recentlyAdded = st.recentlyAdded - id,
                    warnBanner = STREAM_END_TEXT_DELETED,
                    warnLevel = BannerLevel.INFO,
                )
            }
        }
    }

    /**
     * 全局 live 状态帧（dispatch-r12 §1.2b）：`session_live` / `live_sessions` 经纯函数 [parseLiveStatusFrame]
     * 解析后，同时 patch 抽屉 `sessions` 行与设置页「活跃会话」的 live 清单（[reduceLiveRows]），
     * 并把 `live.count` 跟着清单长度重算（live:false 删行会倒数）。未知帧/缺 id ⇒ 整帧忽略。
     */
    private fun onLiveStatusFrame(e: JSONObject) {
        val raw = e.toString()
        _state.update { applyLiveStatusFrameToState(it, raw) }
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

    /**
     * 系统选择器回传的多个 Uri（多选）：先读元数据，再按 [planAttachmentAdds] 逐条入列。
     * 分类只看入口 `isImage`（不猜扩展名）；超限的只跳过该条（不连坐整批已合格的）；
     * `plan.error` 是 i18n key，这里经 [attachmentReject] 翻成本地化文案（`fileTooLarge` 取首个被拒候选 name）。
     */
    fun addAttachments(uris: List<Uri>, isImage: Boolean) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val metas = withContext(Dispatchers.IO) { uris.map { queryFileMeta(getApplication(), it) } }
            val st = _state.value
            val existing = st.pendingAttachments()
            val plan = planAttachmentAdds(
                existingImageCount = existing.count { it.isImage },
                existingTotalCount = existing.size,
                candidates = metas.map { (name, size) -> AttachmentCandidate(isImage, size, name) },
            )
            val firstRejectedName = plan.rejected.firstOrNull()?.let { metas[it.index].first }.orEmpty()
            val rejectText = plan.error?.let { attachmentReject(it, firstRejectedName) }
            if (plan.accepted.isEmpty()) {
                _state.update { it.copy(error = rejectText) }
                return@launch
            }
            _state.update { s ->
                val current = s.pendingAttachments()
                val added = plan.accepted.map { i ->
                    val (name, size) = metas[i]
                    PendingAttachment(
                        id = current.size.toLong() + i + System.currentTimeMillis() % 100000,
                        uri = uris[i], name = name, isImage = isImage, size = size,
                    )
                }
                // 收下成功时清掉上一轮错误（与单条时代一致）；有拒绝就把首个拒绝文案留着
                s.setPendingAttachments(current + added).copy(error = rejectText)
            }
        }
    }

    fun removeAttachment(id: Long) {
        // 只动当前草稿键那一份：别的会话的附件不受影响（R6）。
        _state.update { s -> s.setPendingAttachments(s.pendingAttachments().filterNot { it.id == id }) }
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
        // dispatch-r13 A-LIVE（U4）：退后台断开全局事件流（不白烧电/连接），回前台重新连一次 ——
        // 重连即拿到新的 live_sessions 快照，后台期间的变化一次补上；per-session SSE 不受影响。
        if (resumed) startGlobalSse() else stopGlobalSse()
        // C4（PLAN session-order-r1 §1.2）：回前台与「抽屉打开」同口径，重新提交一次顺序。
        // 抽屉正开着时按 §1.2 的硬约束只挂 pending，不把用户正在看的列表挪走。
        if (resumed && !drawerOpen) commitSessionOrder()
    }

    /* ------------------------- 会话列表稳定排序（session-order-r1） ------------------------- */

    /**
     * 记录抽屉开关（C1 的前置；Ui.kt 的 `LaunchedEffect(drawerState.isOpen)` 调用）。
     * 关闭**不立刻提交**：打开期间攒的 pendingRank 等下一次 C1/C4 才生效。
     */
    fun setDrawerOpen(open: Boolean) {
        drawerOpen = open
    }

    /**
     * 提交一次稳定顺序（C1 抽屉打开 / C4 回前台；C2/C3 走 [noteSessionActivity]）。
     * 只改 `ids`/`ranks`，不动 `sessions`；顺序没变时不发那次 `_state.update`。
     */
    fun commitSessionOrder() {
        val st = _state.value
        val now = System.currentTimeMillis()
        val next = applySessionOrderCommit(
            prev = st.sessionOrder,
            sessions = orderEntries(st.sessions),
            pendingRanks = pendingOrderRanks.toMap(),
            // ui-r16 R4：打开会话不再进排序 —— 组内顺序只按活跃时间（streaming 豁免迟滞）。
            streamingIds = streamingSessionIds(st.sessions),
            nowMs = now,
        )
        pendingOrderRanks.clear()
        if (next == st.sessionOrder) return
        _state.update { it.copy(sessionOrder = next) }
    }

    /**
     * C2/C3：本会话刚有有效活动（自己发消息被服务端接受 / 这一轮 `settled`）。
     * 抽屉开着时只把 rank 挂进 pending（PLAN §1.2：正在看的列表不许跳）。
     */
    fun noteSessionActivity(id: String?) {
        val key = id?.trim().orEmpty()
        if (key.isEmpty()) return
        pendingOrderRanks[key] = maxOf(pendingOrderRanks[key] ?: 0L, System.currentTimeMillis())
        if (drawerOpen) return
        commitSessionOrder()
    }

    /** 排序视图：只带 id / rankMs / canonical 工作区（纯 Kotlin，见 SessionOrder.kt）。 */
    private fun orderEntries(sessions: List<SessionItem>): List<OrderSession> {
        val home = _state.value.home
        return sessions.map { OrderSession(id = it.id, rankMs = it.updatedMs, group = canonicalWorkspacePath(it.cwd, home)) }
    }

    /** 正在跑的会话（PLAN §1.3.2）：组内豁免迟滞，直接上浮。 */
    private fun streamingSessionIds(sessions: List<SessionItem>): Set<String> {
        val ids = sessions.filter {
            it.status == "running" || it.status == "thinking" || (it.live && it.lastStatus == "running")
        }.mapTo(HashSet()) { it.id }
        if (_state.value.streaming) _state.value.currentId?.let { ids += it }
        return ids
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

    /** 顶部「一键已读」：把当前列表里所有会话标成本地已读（只动 readAt）。 */
    fun markAllSessionsRead() {
        val st = _state.value
        val entries = st.sessions.map { it.id to it.updatedMs }
        val next = withAllReadAt(st.readAt, entries, System.currentTimeMillis())
        if (next != st.readAt) {
            prefs.readAt = next
            _state.update { it.copy(readAt = next) }
        }
        // drawer-toolbar-parity-r1：结果提示改由抽屉工具栏的短暂悬浮气泡（drawer.markAllRead.done，
        // 对齐 web toast）展示，不再写 uiNotice 常驻横幅（那是服务端提示通道，且会长期占一行）。
    }

    /** 定期清理会话未读的档位（0 = 关闭）；从关闭切到开启时从此刻起算，不立刻清空现有未读。 */
    fun setUnreadClearDays(days: Int) {
        val next = normalizeUnreadClearDays(days)
        val prev = _state.value.unreadClearDays
        prefs.unreadClearDays = next
        if (next > 0 && (prev <= 0 || prefs.lastUnreadClearAt <= 0L)) {
            prefs.lastUnreadClearAt = System.currentTimeMillis()
        }
        _state.update { it.copy(unreadClearDays = next) }
        maybeAutoClearUnread()
    }

    /** 到期检查：把当前所有会话标为本地已读并推进计时（只在会话列表存在/到期时动作）。 */
    private fun maybeAutoClearUnread() {
        val st = _state.value
        val days = st.unreadClearDays
        if (days <= 0) return
        val now = System.currentTimeMillis()
        val last = prefs.lastUnreadClearAt
        if (last <= 0L) {
            prefs.lastUnreadClearAt = now
            return
        }
        if (!unreadClearDue(last, days, now)) return
        prefs.lastUnreadClearAt = now
        val next = withAllReadAt(st.readAt, st.sessions.map { it.id to it.updatedMs }, now)
        if (next != st.readAt) {
            prefs.readAt = next
            _state.update { it.copy(readAt = next) }
        }
    }

    /**
     * E7 能力门（真消费 `health.capabilities`）：服务端已声明 capabilities 且不含 `prompt-idempotency`
     * ⇒ 不发 clientMessageId；含该能力或未知（旧服务端 / 首连尚未拿到 health）⇒ 保持发送。
     */
    private fun promptClientMessageId(key: String): String? {
        val st = _state.value
        return key.takeIf {
            capabilityGateAllows(st.serverCapabilitiesKnown, st.serverCapabilities, PROTOCOL_CAP_PROMPT_IDEMPOTENCY)
        }
    }

    fun send(text: String) {
        val st0 = _state.value
        val atts = st0.pendingAttachments()
        val typed = text.trim()
        if (typed.isEmpty() && atts.isEmpty()) return
        val body = typed.ifEmpty { if (atts.any { it.isImage }) Strings.t("vm.defaultImagePrompt") else Strings.t("vm.defaultAttachmentPrompt") }
        stopSpeaking()
        // pi 内置/扩展斜杠命令（native-slash-r1 + client-audit P0-2）：在「乐观气泡 / 建会话 / 排队」之前分流，
        // 因为命令不是发给模型的用户消息。带附件时不当命令；命令表没拉到时 route 返回 null，行为不回归。
        if (typed.startsWith("/") && atts.isEmpty()) {
            val route = nativeSlashRoute(typed, st0.commands)
            if (route != null) {
                runNativeSlash(route.parsed, typed)
                return
            }
        }
        // 执行中发送（r10 F9 + r11 契约 B）：不被 streaming 挡住，按发送模式接进这一轮
        // （默认插队 steer，显式「排队」才 follow-up）。当前流、消息列表、会话 id 一律不动。
        if (st0.streaming) {
            val id = st0.currentId
            if (id != null) enqueuePrompt(id, body, atts)
            // 会话还在建的瞬间（streaming 但 id 未定）没法排队：把文字塞回输入框，别默默吞掉。
            else _state.update { it.copy(draftRestore = text, error = Strings.t("vm.sessionNotReady")) }
            return
        }
        // 新会话必须有工作目录：不再静默回退到个人默认路径，空就给明确提示。
        // 目录归每台主机（PLAN decouple-r3 G9）：提示指向主机详情与抽屉工作区，不再指向「设置里的默认工作目录」。
        if (st0.currentId == null && st0.activeCwd.ifBlank { prefs.cwd }.isBlank()) {
            _state.update { it.copy(error = Strings.t("vm.noWorkdir")) }
            return
        }
        // 附件元数据留在客户端（mobile-r13 #3）：乐观气泡直接带上去，气泡里画缩略图/chip，
        // 不再拼 `📎 name` 文本（那是 #4 双渲染的成因之一：与服务端 `[附件] /path` 回显永远不相等）。
        val sentMeta = rememberSentAttachments(body, atts)
        val key = nextKey.incrementAndGet()
        // 本机乐观气泡：挂 `pending` 等 `user_message` 回显确认（attach-echo-r1 §3）。
        // 桌面写者与 spawn 的回显都会先撞上它 ⇒ 只确认这条，不开第二个气泡。
        val optimistic = ChatMessage(
            key, "user", body,
            attachments = sentMeta,
            pending = true,
            sentAtMs = System.currentTimeMillis(),
            live = true,
        )
        _state.update {
            it.copy(
                messages = it.messages + optimistic,
                streaming = true, statusText = Strings.t("vm.statusConnecting"), error = null,
            ).setPendingAttachments(emptyList())
        }
        viewModelScope.launch {
            try {
                val apiNow = ensureApi()
                var id = _state.value.currentId
                if (id == null) {
                    val cwd = _state.value.activeCwd.ifBlank { prefs.cwd }
                    // 无会话时选的模型（r13 C3）随建会话一起落生效：服务端 POST /v1/sessions 支持 body.model。
                    val pending = _state.value.pendingModel.takeIf { it.isNotBlank() }
                    // E9：建会话幂等键（同 cwd+model 的失败重试复用；成功后清除）。
                    val createSignature = "$cwd\n${pending.orEmpty()}"
                    val createAttempt = resolveIdempotencyAttempt(sessionCreateAttempt, createSignature) {
                        newClientId("android-create")
                    }
                    sessionCreateAttempt = createAttempt
                    val created = withContext(Dispatchers.IO) {
                        apiNow.createSession(cwd, pending, clientRequestId = createAttempt.key)
                    }
                    sessionCreateAttempt = clearIdempotencyAttempt(sessionCreateAttempt, createAttempt.key)
                    id = created.id
                    prefs.pendingModel = ""
                    _state.update {
                        it.copy(
                            currentId = created.id,
                            currentTitle = body.lineSequence().first().take(40),
                            sessionModel = created.model ?: pending,
                            pendingModel = "",
                        ).rekeyAttachments()
                    }
                    startSse(id)
                }
                // 没有流（非 live 的 peek 会话）就没必要等「流就绪」：那 4 s 只是白等，服务端没有要回的流。
                if (sseSession != null) withTimeoutOrNull(4000) { sseReady.await() }
                val level = _state.value.thinkingLevel
                // `POST /thinking` 是写路径：非 live 会话会 404 not_live（peek 不该把它拉起来），
                // 记下失败，等 prompt 真的把会话认领起来（claimed）再补一次。
                var thinkingFailed = false
                if (level.isNotBlank()) {
                    thinkingFailed = withContext(Dispatchers.IO) {
                        !runCatching { apiNow.setThinking(id, level) }.isSuccess
                    }
                }
                val composed = composePrompt(apiNow, body, atts) { status ->
                    _state.update { it.copy(statusText = status) }
                }
                // 文档已上传 ⇒ 把 hub 路径回填到索引与气泡（chip 点开走现有下载/打开链路）
                applyHubPaths(body, atts, composed.docPaths)
                persistSentAttachments(id)
                // E9：每条新消息一个 clientMessageId；失败/超时后重发同一条（同会话+正文）复用同 id。
                val promptSignature = "$id\n${composed.text}"
                val promptAttempt = resolveIdempotencyAttempt(promptIdempotencyAttempt, promptSignature) {
                    newClientId("android-msg")
                }
                promptIdempotencyAttempt = promptAttempt
                withTimeoutOrNull(PROMPT_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) {
                        apiNow.prompt(id, composed.text, composed.images, clientMessageId = promptClientMessageId(promptAttempt.key))
                    }
                } ?: run {
                    _state.update {
                        it.copy(
                            streaming = false, statusText = null,
                            error = Strings.t("vm.sendTimeout", "min" to (PROMPT_TIMEOUT_MS / 60_000)),
                        )
                    }
                    return@launch
                }
                promptIdempotencyAttempt = clearIdempotencyAttempt(promptIdempotencyAttempt, promptAttempt.key)
                // peek-mode-r1：服务端回 `claimed:true` = 这条写已被接住（可能刚把活 viewer 指针 auto-upgrade 成
                // owner）⇒ 本端从此是写者：收掉只读提示、接上流（已实时就不重连）。
                claimLive(id)
                if (thinkingFailed && level.isNotBlank()) {
                    withContext(Dispatchers.IO) { runCatching { apiNow.setThinking(id, level) } }
                }
                _state.update { it.copy(statusText = Strings.t("vm.statusThinking"), serverOk = true) }
                // C2（session-order-r1 §1.2）：自己发的消息被服务端接受 ⇒ 本会话必须立刻上浮。
                noteSessionActivity(id)
                refreshSessions()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        streaming = false, statusText = null,
                        messages = it.messages + ChatMessage(nextKey.incrementAndGet(), "error", e.message ?: Strings.t("vm.sendFailed")),
                    )
                }
            }
        }
    }

    /**
     * 执行内置斜杠命令（native-slash-r1 §1.3）：unsupported 直接提示，supported 调 `/command`。
     * **不**把命令文本加进 messages（那不是用户发言），失败走 error/notice 通道。
     */
    private fun runNativeSlash(parsed: NativeSlash, text: String) {
        val cmd = parsed.cmd
        if (!cmd.supported) {
            _state.update { it.copy(error = cmd.hint ?: Strings.t("vm.slashNotOnPhone", "cmd" to cmd.name)) }
            return
        }
        if (cmd.name == "help") {
            _state.update { it.copy(uiNotice = nativeHelpText(_state.value.commands)) }
            return
        }
        val id = _state.value.currentId
        if (id == null) {
            _state.update { it.copy(error = Strings.t("vm.slashNeedSession", "cmd" to cmd.name)) }
            return
        }
        _state.update { it.copy(error = null) }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { ensureApi().runNativeCommand(id, text) }
            }
            outcome.onSuccess { result -> applyNativeResult(id, result) }
                .onFailure { err ->
                    // 400 的 errorCode/hint 是契约：hint 优于 message（中文说明）
                    val msg = if (err is HubHttpException) err.hint ?: err.message else err.message
                    _state.update { it.copy(error = Strings.t("vm.slashFailed", "cmd" to cmd.name, "detail" to msg)) }
                }
        }
    }

    /** 命令结果落地：text→剪贴板 / session→打开新会话 / path→下载 / stats→用量弹窗 / 其余 uiNotice。 */
    private suspend fun applyNativeResult(id: String, result: NativeCommandResult) {
        result.text?.let { copied ->
            copyToClipboard(getApplication(), copied)
            _state.update { it.copy(uiNotice = result.message ?: Strings.t("vm.copiedLastReply")) }
            return
        }
        result.session?.let { created ->
            openSession(created)
            refreshSessions(force = true, quiet = true)
            _state.update { it.copy(uiNotice = result.message ?: Strings.t("vm.newSessionCreated")) }
            return
        }
        if (!result.path.isNullOrBlank()) {
            downloadExportedFile(result.path)
            return
        }
        result.stats?.let { stats ->
            _state.update {
                it.copy(
                    serverStats = stats,
                    contextUsage = stats.contextUsage,
                    showUsage = true,
                    uiNotice = result.message,
                )
            }
            return
        }
        when (result.command) {
            "model" -> {
                val model = result.model
                if (model != null) {
                    _state.update { it.copy(sessionModel = model) }
                    refreshThinking(id)
                } else {
                    // 无参 `/model`（V-2）：服务端回 `{current, list}`，只显示「当前模型 X」等于把
                    // 可选清单丢了。[NativeCommandResult] 不解析 `list`，这里用既有的 `GET /v1/models`
                    // 取同一份模型表（与网页从 `result.list` 取的是同一批模型）。
                    refreshThinking(id)
                    val models = withContext(Dispatchers.IO) {
                        runCatching { ensureApi().models() }.getOrDefault(emptyList())
                    }
                    val aliases = models.map { "${it.provider}/${it.id}" }
                    _state.update { it.copy(uiNotice = nativeModelListText(result.message, aliases)) }
                    return
                }
            }
            "thinking" -> {
                result.level?.let { level -> _state.update { it.copy(thinkingLevel = level) } }
                refreshThinking(id)
            }
            "name" -> {
                result.name?.let { name -> _state.update { it.copy(currentTitle = name) } }
                refreshSessions(force = true, quiet = true)
            }
            "session" -> refreshStats(id)
        }
        _state.update { it.copy(uiNotice = result.message ?: Strings.t("vm.commandExecuted", "cmd" to result.command)) }
    }

    /** `/export`：服务端已落盘，这里只走现有流式下载（大 HTML 不整块进内存）。 */
    private suspend fun downloadExportedFile(remotePath: String) {
        val name = remotePath.substringAfterLast('/').ifBlank { "session.html" }
        _state.update { it.copy(exporting = true, statusText = Strings.t("vm.statusDownloadingExport")) }
        val outcome = withContext(Dispatchers.IO) {
            runCatching {
                val apiNow = ensureApi()
                val dir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
                apiNow.downloadTo(remotePath, null, File(dir, name))
            }
        }
        _state.update { it.copy(exporting = false, statusText = null) }
        outcome.onSuccess { file ->
            _state.update {
                it.copy(
                    shareFile = file.absolutePath,
                    warnBanner = Strings.t("vm.exported", "name" to file.name),
                    warnLevel = BannerLevel.INFO,
                )
            }
        }.onFailure { err ->
            _state.update { it.copy(warnBanner = Strings.t("vm.exportDownloadFailed", "detail" to err.message), warnLevel = BannerLevel.ERROR) }
        }
    }

    /**
     * 会话行 ⋮「复制会话索引信息」（对齐 web `actions.js#copySessionInfo(id)`）：
     * 并行现拉 `/state`（sessionFile/cwd/name/firstUserText/model/lastActivity）与 `/stats`（消息数），
     * 单个请求失败可空，缺失字段回落到列表行已有快照；文本口径 = [sessionResumeInfoText]（与 web 逐字同文）。
     * 年龄优先取列表行 `updatedAt`（文件 mtime，与 pi TUI 列表同口径），缺失才回落 `/state.lastActivity`。
     */
    fun copySessionIndexInfo(id: String) {
        if (id.isBlank()) {
            Toast.makeText(getApplication(), Strings.t("ui.sessionInfoCopyFailed"), Toast.LENGTH_SHORT).show()
            return
        }
        val row = _state.value.sessions.find { it.id == id }
        viewModelScope.launch {
            val stateRead = async(Dispatchers.IO) { runCatching { ensureApi().indexState(id) }.getOrNull() }
            val statsRead = async(Dispatchers.IO) { runCatching { ensureApi().stats(id) }.getOrNull() }
            val snap = stateRead.await()
            val stats = statsRead.await()
            val title = listOfNotNull(row?.name, row?.preview, snap?.name, snap?.firstUserText)
                .firstOrNull { it.isNotBlank() }.orEmpty()
            val text = sessionResumeInfoText(
                SessionIndexInfo(
                    id = id,
                    title = title,
                    cwd = snap?.cwd ?: row?.cwd.orEmpty(),
                    file = snap?.sessionFile.orEmpty(),
                    messages = stats?.totalMessages,
                    model = snap?.model
                        ?: row?.model?.takeIf { it.isNotBlank() }?.let { SessionIndexModel.Text(it) },
                    updatedAt = row?.updatedAt ?: snap?.lastActivity.orEmpty(),
                ),
            )
            // 成功反馈走统一 copyToClipboard（Android 13+ 由系统剪贴板预览兜底，不再重复自弹 Toast）；失败才提示。
            val copied = copyToClipboard(getApplication(), text, Strings.t("ui.sessionInfoCopied"))
            if (!copied) {
                Toast.makeText(getApplication(), Strings.t("ui.sessionInfoCopyFailed"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** 图片/文档附件 → (promptText, images)。空闲发送与执行中排队发送共用，onStatus 由调用方决定是否显示。 */
    /** [composePrompt] 的结果：发给服务端的文本 + 内联图片 + 文档上传后的 hub 路径（与文档附件同序）。 */
    private data class ComposedPrompt(
        val text: String,
        val images: List<ImagePayload>,
        val docPaths: List<String> = emptyList(),
    )

    /** 图片/文档附件 → [ComposedPrompt]。空闲发送与执行中排队发送共用，onStatus 由调用方决定是否显示。 */
    private suspend fun composePrompt(
        apiNow: HubApi,
        body: String,
        atts: List<PendingAttachment>,
        onStatus: (String) -> Unit,
    ): ComposedPrompt {
        if (atts.isEmpty()) return ComposedPrompt(body, emptyList())
        onStatus(Strings.t("vm.statusUploading"))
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
            throw IllegalStateException(Strings.t("vm.imageReadFailed", "detail" to failures.joinToString("; ")))
        }
        val docs = atts.filterNot { it.isImage }
        val paths = withContext(Dispatchers.IO) {
            docs.map { att ->
                // 撤回编辑/回滚编辑重挂的文档已带 hub 路径（R12-1）：直接复用，不再重新上传。
                val existing = att.hubPath?.takeIf { it.isNotBlank() }
                if (existing != null) existing else {
                    val bytes = readBytes(getApplication(), att.uri)
                    apiNow.upload(att.name, bytes)
                }
            }
        }
        var promptText = body
        if (paths.isNotEmpty()) {
            promptText += paths.joinToString("") { ("\n\n" + Strings.t("protocol.attachmentPrefix") + " $it") }
        }
        return ComposedPrompt(promptText, images, paths)
    }

    /**
     * 把这批附件的元数据记进当前会话的索引（正文键 → 附件），返回给乐观气泡用的一份。
     * `uri` 存 `toString()`：要写进缓存 JSON，进程重启后也不持对象。
     */
    private fun rememberSentAttachments(body: String, atts: List<PendingAttachment>): List<MessageAttachment> {
        if (atts.isEmpty()) {
            // N3：没有附件也必须删掉同正文键的旧索引（不能早退保留旧图，否则同文本回显/历史会贴回已撤回图片）。
            sentAttachments = withSentAttachments(sentAttachments, body, emptyList())
            return emptyList()
        }
        atts.forEach { persistReadPermission(it.uri) }
        val meta = atts.map {
            MessageAttachment(
                name = it.name,
                uri = it.uri.toString().takeIf { s -> s.isNotBlank() },
                isImage = it.isImage,
                size = it.size,
                hubPath = it.hubPath,
            )
        }
        sentAttachments = withSentAttachments(sentAttachments, body, meta)
        return meta
    }

    /**
     * N3：清掉这些正文键的已发附件索引（撤回/编辑/全部编辑/停止取回、编辑重发旧正文、排队失败回滚），
     * 并同步落盘（空表也要写，防止缓存里留着旧图）。
     */
    private fun forgetSentAttachments(id: String, texts: List<String>) {
        val next = forgetSentAttachmentsForTexts(sentAttachments, texts)
        if (next == sentAttachments) return
        sentAttachments = next
        persistSentAttachments(id)
    }

    /**
     * 尽量把这批 Uri 的读权限变成**跨进程重启**有效的（`OpenDocument` 来源可以，相册 PickVisualMedia
     * 通常不给持久授权）。拿不到只是重启后缩略图降级成 chip，**绝不当失败**（catch 后忽略）。
     */
    private fun persistReadPermission(uri: Uri) {
        runCatching {
            getApplication<Application>().contentResolver
                .takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * 文档上传成功后把 hub 路径回填到索引与**最后一条** user 气泡（[paths] 与文档附件同序）。
     * 按本地 uri 匹配，不按文件名（同名文件能同时选上）。
     */
    private fun applyHubPaths(body: String, atts: List<PendingAttachment>, paths: List<String>) {
        if (paths.isEmpty()) return
        val docs = atts.filterNot { it.isImage }
        val byUri = docs.mapIndexedNotNull { i, att ->
            paths.getOrNull(i)?.let { att.uri.toString() to it }
        }.toMap()
        if (byUri.isEmpty()) return
        fun patch(list: List<MessageAttachment>) =
            list.map { m -> if (m.hubPath != null) m else byUri[m.uri]?.let { m.copy(hubPath = it) } ?: m }
        val key = attachmentBodyKey(body)
        sentAttachments = sentAttachments.mapValues { (k, v) -> if (k == key) patch(v) else v }
        _state.update { s ->
            val idx = s.messages.indexOfLast { it.role == "user" && attachmentBodyKey(it.text) == key }
            if (idx < 0) {
                s
            } else {
                s.copy(messages = s.messages.toMutableList().also { it[idx] = it[idx].copy(attachments = patch(it[idx].attachments)) })
            }
        }
    }

    /** 附件索引落盘（跟着会话缓存走；缓存关掉就不写，和正文一个口径）。空表也写：清索引要同步清缓存。 */
    private fun persistSentAttachments(id: String) {
        if (id.isBlank() || !_state.value.cacheEnabled) return
        val index = sentAttachments
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { historyCache.patchAttachments(id, index) } }
            refreshCacheStats()
        }
    }

    /**
     * 执行中发送（r10 F9 + r11 契约 B）：POST /v1/sessions/:id/prompt，带上用户选的发送方式
     * （默认 `steer` = 插队，立即生效；显式「排队」= `followUp`，等这轮说完）。两种都不动
     * streaming/消息列表/会话，也不重建 SSE——这句话由服务端的事件流带回界面。
     */
    private fun enqueuePrompt(id: String, body: String, atts: List<PendingAttachment>) {
        // 附件先摘下来随排队消息一起上传（与空闲发送同口径：先清输入区，失败走错误提示）。
        // 清的只是**当前草稿键**那一份（R6）：别的会话排着队的附件不动。
        _state.update { it.copy(error = null).setPendingAttachments(emptyList()) }
        val sendMode = _state.value.streamingSendMode
        viewModelScope.launch {
            try {
                val apiNow = ensureApi()
                // 排队这条路没有乐观气泡：索引先记上，等 user_message 回显到达时按正文键把附件挂上去
                rememberSentAttachments(body, atts)
                val composed = composePrompt(apiNow, body, atts) { }
                applyHubPaths(body, atts, composed.docPaths)
                persistSentAttachments(id)
                // E9：排队发送同样带 clientMessageId（同会话+正文+发送模式失败重试复用）。
                val promptSignature = "$id\n${composed.text}\n$sendMode"
                val promptAttempt = resolveIdempotencyAttempt(promptIdempotencyAttempt, promptSignature) {
                    newClientId("android-msg")
                }
                promptIdempotencyAttempt = promptAttempt
                val response = withTimeoutOrNull(PROMPT_TIMEOUT_MS) {
                    // 执行中发送：必须带 streamingBehavior（服务端只认 steer/followUp，不传 409 prompt_rejected）。
                    withContext(Dispatchers.IO) {
                        apiNow.prompt(
                            id,
                            composed.text,
                            composed.images,
                            streamingBehavior = sendMode,
                            clientMessageId = promptClientMessageId(promptAttempt.key),
                        )
                    }
                }
                if (response == null) {
                    // 发送失败不能把用户刚打的字/附件吞掉：回填到该会话草稿（输入框由 Ui 的 draftRestore 接）。
                    // N3：排队没成功 ⇒ 回滚刚记的附件索引（否则已撤回/未入队的图片还会被同文本回显贴回）。
                    forgetSentAttachments(id, listOf(body))
                    _state.update {
                        it.copy(
                            draftRestore = body,
                            error = Strings.t("vm.sendTimeout", "min" to (PROMPT_TIMEOUT_MS / 60_000)),
                        )
                    }
                    restorePendingAttachments(atts)
                    return@launch
                }
                promptIdempotencyAttempt = clearIdempotencyAttempt(promptIdempotencyAttempt, promptAttempt.key)
                // 真的进了队列才登记附件（对齐 web composer.js：`disposition === "queued"`）；
                // `queue` 帧只带文本，撤回编辑时靠这份登记把附件放回输入区（R12-1）。
                if (response.optString("disposition") == "queued") {
                    val entries = attachPendingHubPaths(atts, composed.docPaths).map { it.toQueuedEntry() }
                    queuedAttachments = recordQueuedAttachments(queuedAttachments, id, composed.text, entries)
                }
                _state.update {
                    it.copy(
                        uiNotice = if (sendMode == STREAMING_SEND_FOLLOW_UP) Strings.t("vm.queuedNotice") else Strings.t("vm.steeredNotice"),
                        serverOk = true,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 只上错误横幅 + 回填文字：往正在流的列表里插 error 气泡会打断当前回合的呈现，
                // 但用户刚打的字/附件也不能吞（F9 复核补强）。
                forgetSentAttachments(id, listOf(body))
                _state.update { it.copy(draftRestore = body, error = e.message ?: Strings.t("vm.sendWhileRunningFailed")) }
                restorePendingAttachments(atts)
            }
        }
    }

    /** 发送/取回失败时把附件放回当前草稿键的输入区（restored 在前，不覆盖已有附件）。 */
    private fun restorePendingAttachments(atts: List<PendingAttachment>) {
        if (atts.isEmpty()) return
        _state.update { s ->
            s.setPendingAttachments(mergePendingAttachments(s.pendingAttachments(), atts))
        }
    }

    /* ---------- queue-reorder-r1 Stage 3：改序 / 切 kind（乐观 + 单飞 + 409/500 回滚） ---------- */

    /** 当前 UiState → 队列快照（items 存在时 version 视为已知：新服务端 items/version 同帧到达）。 */
    private fun currentQueueSnapshot(st: UiState = _state.value): QueueSnapshot =
        QueueSnapshot(
            steering = st.queueSteering,
            followUp = st.queueFollowUp,
            items = st.queueItems,
            version = st.queueVersion,
            versionKnown = st.queueItems != null,
            known = true,
        )

    private fun queueRowsOf(snapshot: QueueSnapshot): List<QueueItem> =
        queueItemsOf(snapshot.steering, snapshot.followUp, snapshot.items)

    private fun nextQueueOpId(): String {
        queueOpSeq += 1
        return "android-${System.currentTimeMillis().toString(36)}-$queueOpSeq"
    }

    /** 作废改序/切 kind 的操作 token（切会话 / 清队列 / 切主机都调；迟到回包据此丢弃）。 */
    private fun invalidateQueueOps() {
        queueOpToken += 1
        queueMoveInFlight = false
    }

    private fun applyQueueSnapshotToState(sid: String, snapshot: QueueSnapshot, reconcileAttachments: Boolean) {
        val rows = queueRowsOf(snapshot)
        if (reconcileAttachments) queuedAttachments = reconcileQueuedAttachmentsInMap(queuedAttachments, sid, rows)
        _state.update {
            if (it.currentId != sid) it else it.copy(
                queueSteering = snapshot.steering,
                queueFollowUp = snapshot.followUp,
                queueItems = snapshot.items,
                queueVersion = snapshot.version,
            )
        }
    }

    /** epoch 变化（hub 重启/会话重建）时清本地队列版本基线：新 shadow version 从 1 重新计数。 */
    private fun resetQueueForEpoch(id: String) {
        _state.update {
            if (it.currentId != id) it else it.copy(
                queueSteering = emptyList(),
                queueFollowUp = emptyList(),
                queueItems = null,
                queueVersion = 0,
            )
        }
    }

    /**
     * 拉服务端权威队列快照并与本地合并（SSE 边界 / epoch 变化 / settled 时调）：
     * - `known:false`（服务端影子还没观测过队列）不覆盖本地状态，避免把临时值误清空；
     * - [resetVersion] 用于 epoch 变化（hub 重启后 shadow version 从 1 重新计数），否则仍按版本单调丢弃旧帧；
     * - 改序/切 kind 在飞或已切走会话时丢弃本次回包。
     */
    private fun syncQueueSnapshot(id: String, resetVersion: Boolean = false) {
        viewModelScope.launch {
            val fetched = withContext(Dispatchers.IO) {
                runCatching { ensureApi().queueGet(id) }.getOrNull()
            } ?: return@launch
            if (!fetched.known) return@launch
            if (_state.value.currentId != id || queueMoveInFlight) return@launch
            val prevState = _state.value
            val prev = currentQueueSnapshot(prevState)
            val merged = applyQueueSnapshot(prev, fetched, inFlight = queueMoveInFlight, resetVersion = resetVersion)
            if (merged.stale) return@launch
            val next = merged.snapshot
            if (fetched.items != null) {
                queuedAttachments = reconcileQueuedAttachmentsInMap(queuedAttachments, id, queueRowsOf(next))
            } else {
                val removed = removedQueueTexts(
                    prevState.queueSteering, prevState.queueFollowUp, next.steering, next.followUp,
                )
                if (removed.isNotEmpty()) queuedAttachments = dropQueuedAttachments(queuedAttachments, id, removed)
            }
            _state.update {
                if (it.currentId != id) it else it.copy(
                    queueSteering = next.steering,
                    queueFollowUp = next.followUp,
                    queueItems = next.items,
                    queueVersion = next.version,
                )
            }
        }
    }

    /**
     * 改序/切 kind（对齐 web `runQueueMove`）：
     *  - 旧服务端（无 items）直接返回（新控件不展示也不弹警告）；in-flight 单飞忽略；
     *  - `toIndex == null` 表示切 kind（请求省略 `to.index`，本地乐观用 `toggleKindTarget` 同一钳制公式）；
     *  - 首次改序/切 kind 先弹丢失面确认（`queueReorderConfirm`，可记「不再提示」）；确认后乐观重排 →
     *    `POST /queue/move` + `expectedVersion`/`opId` → 200 收敛；409 `queue_conflict` 优先用
     *    `error.data.current` 回滚/刷新，无 data 回退 `GET /queue`；500/网络错回滚 + 提示。
     */
    fun queueMove(id: String, toKind: String, toIndex: Int?) {
        val sid = _state.value.currentId ?: return
        if (queueMoveInFlight) return
        val st = _state.value
        if (!queueSupportsReorder(st.queueItems)) return
        val rows = queueRowsOf(currentQueueSnapshot(st))
        val item = rows.firstOrNull { it.id == id } ?: return
        val plan = if (toIndex == null) {
            if (toKind == item.kind) return
            toggleKindPlan(rows, id)
        } else {
            movePlan(rows, id, toKind, toIndex)
        }
        if (plan == null || plan.noop) return
        if (!prefs.queueReorderWarned) {
            _state.update { it.copy(queueReorderConfirm = plan) }
            return
        }
        runQueueMove(sid, plan)
    }

    /** 丢失面确认对话框：确认后按勾选记住「不再提示」（prefs），再发 move；取消则什么都不做。 */
    fun confirmQueueReorder(dontAsk: Boolean) {
        val plan = _state.value.queueReorderConfirm ?: return
        val sid = _state.value.currentId
        _state.update { it.copy(queueReorderConfirm = null) }
        if (sid == null) return
        if (dontAsk) prefs.queueReorderWarned = true
        // 弹窗期间队列可能已被其它客户端/消费改变：按当前行重新算一次计划（id 不在了就放弃，不拿旧快照乐观覆盖）。
        val rows = queueRowsOf(currentQueueSnapshot())
        val fresh = if (plan.omitIndex) toggleKindPlan(rows, plan.id) else movePlan(rows, plan.id, plan.toKind, plan.toIndex)
        if (fresh == null || fresh.noop) return
        runQueueMove(sid, fresh)
    }

    fun cancelQueueReorder() {
        _state.update { it.copy(queueReorderConfirm = null) }
    }

    private fun runQueueMove(sid: String, plan: QueueMovePlan) {
        viewModelScope.launch {
            if (_state.value.currentId != sid) return@launch
            if (queueMoveInFlight) return@launch
            val st = _state.value
            if (!queueSupportsReorder(st.queueItems)) return@launch
            val prev = currentQueueSnapshot(st)
            val token = ++queueOpToken
            queueMoveInFlight = true
            val optimistic = queueWithRows(prev, plan.next)
            queuedAttachments = reconcileQueuedAttachmentsInMap(queuedAttachments, sid, plan.next)
            _state.update {
                if (it.currentId != sid) it else it.copy(
                    queueSteering = optimistic.steering,
                    queueFollowUp = optimistic.followUp,
                    queueItems = optimistic.items,
                    queueVersion = optimistic.version,
                    queueMoveBusy = true,
                )
            }
            val body = queueMoveRequestBody(plan, prev.version.takeIf { prev.versionKnown }, nextQueueOpId())
            try {
                val result = withContext(Dispatchers.IO) { runCatching { ensureApi().queueMove(sid, body) } }
                // 切会话 / 清队列 / 切主机后回包迟到：丢弃（不把旧队列应用回来）。
                if (token != queueOpToken || _state.value.currentId != sid) return@launch
                val q = result.getOrNull()
                if (q != null) {
                    val merged = applyQueueSnapshot(currentQueueSnapshot(), q, inFlight = false)
                    if (!merged.stale) applyQueueSnapshotToState(sid, merged.snapshot, reconcileAttachments = true)
                } else {
                    val err = result.exceptionOrNull()
                    // 先回滚到操作前（附件登记按 id 回到操作前顺序）。
                    applyQueueSnapshotToState(sid, prev, reconcileAttachments = true)
                    val http = err as? HubHttpException
                    when (http?.errorCode) {
                        ProtocolConst.ERROR_QUEUE_CONFLICT -> {
                            val current = http.data?.optJSONObject("current")?.let { queueSnapshotOf(it) }
                            if (current != null) {
                                val merged = applyQueueSnapshot(currentQueueSnapshot(), current, inFlight = false)
                                if (!merged.stale) applyQueueSnapshotToState(sid, merged.snapshot, reconcileAttachments = true)
                            } else {
                                val refreshed = withContext(Dispatchers.IO) {
                                    runCatching { ensureApi().queueGet(sid) }.getOrNull()
                                }
                                if (token == queueOpToken && _state.value.currentId == sid &&
                                    refreshed != null && refreshed.items != null
                                ) {
                                    val merged = applyQueueSnapshot(currentQueueSnapshot(), refreshed, inFlight = false)
                                    if (!merged.stale) applyQueueSnapshotToState(sid, merged.snapshot, reconcileAttachments = true)
                                }
                            }
                            _state.update { it.copy(uiNotice = Strings.t("queue.conflictRefreshed")) }
                        }
                        ProtocolConst.ERROR_QUEUE_ENTRY_NOT_MOVABLE ->
                            _state.update { it.copy(uiNotice = Strings.t("queue.notMovable")) }
                        // 复核 P2-4：known:false（hub 重启/影子重建）用 id 改序被 400 拒绝 → 刷新快照降级。
                        ProtocolConst.ERROR_INVALID_QUEUE_MOVE -> {
                            val refreshed = withContext(Dispatchers.IO) {
                                runCatching { ensureApi().queueGet(sid) }.getOrNull()
                            }
                            if (token == queueOpToken && _state.value.currentId == sid &&
                                refreshed != null && refreshed.items != null
                            ) {
                                val merged = applyQueueSnapshot(currentQueueSnapshot(), refreshed, inFlight = false)
                                if (!merged.stale) applyQueueSnapshotToState(sid, merged.snapshot, reconcileAttachments = true)
                            }
                            _state.update { it.copy(uiNotice = Strings.t("queue.snapshotRefreshed")) }
                        }
                        else -> _state.update {
                            it.copy(
                                uiNotice = Strings.t(
                                    "queue.moveFailed",
                                    "message" to (err?.message ?: Strings.t("error.client.unknown")),
                                ),
                            )
                        }
                    }
                }
            } finally {
                if (token == queueOpToken) {
                    queueMoveInFlight = false
                    _state.update { if (it.currentId != sid) it else it.copy(queueMoveBusy = false) }
                }
            }
        }
    }

    /**
     * 撤回一条排队消息（T4）：服务端返回重投后的新队列，直接覆盖本地。
     * 失败只给 INFO 横幅（队列没变，用户还能再点一次）。
     */
    fun queueRemove(kind: String, index: Int) {
        val id = _state.value.currentId ?: return
        if (queueMoveInFlight) return
        val prevState = _state.value
        val prevSteering = prevState.queueSteering
        val prevFollowUp = prevState.queueFollowUp
        val prev = currentQueueSnapshot(prevState)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().queueRemove(id, kind, index) }
            }
            if (_state.value.currentId != id) return@launch
            result.onSuccess { q ->
                val merged = applyQueueSnapshot(prev, q, inFlight = false)
                val next = if (merged.stale) prev else merged.snapshot
                val removed = removedQueueTexts(prevSteering, prevFollowUp, next.steering, next.followUp)
                val fallback = queuedMessages(prevSteering, prevFollowUp)
                    .firstOrNull { it.kind == kind && it.index == index }?.text
                val removedTexts = removed.ifEmpty { listOfNotNull(fallback) }
                queuedAttachments = dropQueuedAttachments(queuedAttachments, id, removedTexts)
                forgetSentAttachments(id, removedTexts)
                if (q.items != null) {
                    queuedAttachments = reconcileQueuedAttachmentsInMap(queuedAttachments, id, queueRowsOf(next))
                }
                _state.update {
                    it.copy(
                        queueSteering = next.steering,
                        queueFollowUp = next.followUp,
                        queueItems = next.items,
                        queueVersion = next.version,
                    )
                }
            }.onFailure { e ->
                _state.update { it.copy(uiNotice = Strings.t("vm.queueRecallFailed", "detail" to (e.message ?: Strings.t("error.client.unknown")))) }
            }
        }
    }

    /**
     * 编辑一条排队消息（T4）：从队列撤回，再把原文回填输入框（用户改完自己发）。
     * 走既有的 [draftRestore] 通道（与「停止时取回队列文本」同一个落点），不新造状态。
     * queue-parity-r1：回填文本走 [dequeuePlan] 纯函数（剥掉 `[附件]` 尾注），与 web 同口径。
     */
    fun queueEdit(kind: String, index: Int, text: String) {
        val id = _state.value.currentId ?: return
        if (queueMoveInFlight) return
        val prevState = _state.value
        val prevSteering = prevState.queueSteering
        val prevFollowUp = prevState.queueFollowUp
        val prev = currentQueueSnapshot(prevState)
        viewModelScope.launch {
            val records = queuedAttachmentSnapshot(queuedAttachments, id)
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().queueRemove(id, kind, index) }
            }
            if (_state.value.currentId != id) return@launch
            result.onSuccess { q ->
                val merged = applyQueueSnapshot(prev, q, inFlight = false)
                val next = if (merged.stale) prev else merged.snapshot
                val draft = draftOf(draftKey())
                val plan = dequeuePlan(listOf(text), emptyList(), draft, records)
                val removed = removedQueueTexts(prevSteering, prevFollowUp, next.steering, next.followUp)
                val removedTexts = removed.ifEmpty { listOf(text) }
                queuedAttachments = dropQueuedAttachments(queuedAttachments, id, removedTexts)
                forgetSentAttachments(id, removedTexts)
                if (q.items != null) {
                    queuedAttachments = reconcileQueuedAttachmentsInMap(queuedAttachments, id, queueRowsOf(next))
                }
                restorePendingAttachments(restoredPendingAttachments(plan))
                _state.update {
                    it.copy(
                        queueSteering = next.steering,
                        queueFollowUp = next.followUp,
                        queueItems = next.items,
                        queueVersion = next.version,
                        draftRestore = plan.text,
                        uiNotice = Strings.t("vm.queueRecalled", "n" to plan.count),
                    )
                }
            }.onFailure { e ->
                _state.update { it.copy(uiNotice = Strings.t("vm.queueEditFailed", "detail" to (e.message ?: Strings.t("error.client.unknown")))) }
            }
        }
    }

    /**
     * 「撤回并编辑（全部）」（queue-parity-r1，对齐 web `state.js#dequeueAll`）：
     * `POST /queue/clear` 一次取回全部队列 → 本地队列清空 → [dequeuePlan] 把队列文本拼在当前草稿**之前**
     * （`\n\n` 分隔、逐条剥掉 `[附件]` 尾注）塞进 [draftRestore]，由输入框的 LaunchedEffect 并入草稿。
     * 0 条不动队列/输入框，只给一句提示。
     */
    fun queueEditAll() {
        val prevState = _state.value
        val id = prevState.currentId ?: return
        val prevTexts = queuedMessages(prevState.queueSteering, prevState.queueFollowUp).map { it.text }
        // web 复核 P2-2 同口径：整队取回先作废在途改序 token（迟到的 move 回包不得把旧队列应用回来）。
        invalidateQueueOps()
        _state.update { it.copy(queueMoveBusy = false, queueReorderConfirm = null) }
        viewModelScope.launch {
            val records = queuedAttachmentSnapshot(queuedAttachments, id)
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().clearQueue(id) }
            }
            if (_state.value.currentId != id) return@launch
            result.onSuccess { q ->
                val draft = draftOf(draftKey())
                val plan = dequeuePlan(q.steering, q.followUp, draft, records)
                val removedTexts = records.map { it.text }.ifEmpty { prevTexts }
                if (plan.count == 0) {
                    // N3 根因 3：服务端队列已空 ⇒ 本次登记快照同样作废（不留可被同文本再认领的旧图）。
                    queuedAttachments = dropQueuedAttachments(queuedAttachments, id, removedTexts)
                    forgetSentAttachments(id, prevTexts.ifEmpty { removedTexts })
                    _state.update { it.copy(uiNotice = Strings.t("vm.queueNothingToRecall")) }
                    return@onSuccess
                }
                queuedAttachments = dropQueuedAttachments(queuedAttachments, id, removedTexts)
                forgetSentAttachments(id, prevTexts.ifEmpty { removedTexts })
                restorePendingAttachments(restoredPendingAttachments(plan))
                _state.update {
                    it.copy(
                        queueSteering = emptyList(),
                        queueFollowUp = emptyList(),
                        queueItems = q.items,
                        queueVersion = q.version,
                        draftRestore = plan.text,
                        uiNotice = Strings.t("vm.queueRecalled", "n" to plan.count),
                    )
                }
            }.onFailure { e ->
                _state.update { it.copy(uiNotice = Strings.t("vm.queueRecallFailed", "detail" to (e.message ?: Strings.t("error.client.unknown")))) }
            }
        }
    }

    /** 停止：先清队列拿回未发送的 steer/followUp 塞回输入框，再 abort；clear 失败就直接 abort。 */
    fun abort() {
        val prevState = _state.value
        val id = prevState.currentId ?: return
        val prevTexts = queuedMessages(prevState.queueSteering, prevState.queueFollowUp).map { it.text }
        invalidateQueueOps()
        _state.update { it.copy(queueMoveBusy = false, queueReorderConfirm = null) }
        viewModelScope.launch {
            val records = queuedAttachmentSnapshot(queuedAttachments, id)
            val snapshot = withContext(Dispatchers.IO) {
                runCatching { ensureApi().clearQueue(id) }.getOrNull()
            }
            // queue-parity-r1：与「撤回并编辑（全部）」共用 [dequeuePlan] 纯函数（steering 在前、
            // followUp 在后、`\n\n` 分隔、排在当前草稿之前、剥掉 `[附件]` 尾注）；服务端队列已清，本地同步清。
            val draft = draftOf(draftKey())
            val plan = if (records.isEmpty()) {
                dequeuePlan(snapshot?.steering.orEmpty(), snapshot?.followUp.orEmpty(), draft)
            } else {
                dequeuePlan(snapshot?.steering.orEmpty(), snapshot?.followUp.orEmpty(), draft, records)
            }
            if (snapshot != null) {
                // N3：停止取回 = 清队列已成功 ⇒ 登记与已发附件索引都要收口（0 条分支也清掉陈旧快照）。
                val removedTexts = records.map { it.text }.ifEmpty { prevTexts }
                queuedAttachments = dropQueuedAttachments(queuedAttachments, id, removedTexts)
                forgetSentAttachments(id, prevTexts.ifEmpty { removedTexts })
            }
            if (plan.count > 0) {
                restorePendingAttachments(restoredPendingAttachments(plan))
                _state.update {
                    it.copy(
                        draftRestore = plan.text,
                        queueSteering = emptyList(),
                        queueFollowUp = emptyList(),
                        queueItems = snapshot?.items,
                        queueVersion = snapshot?.version ?: it.queueVersion,
                    )
                }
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

    /** 队列里只显示最上面一条；答/取消/过期都走 `uiRequestApply` 同一状态机，下一条自动顶上。 */
    private fun applyUiQueueOp(op: String, uiId: String) {
        val next = uiRequestApply(_state.value.uiRequests.map { it.uiId }, answeredUi.toList(), op, uiId)
        answeredUi.clear()
        answeredUi.addAll(next.answered)
        val keep = next.queue.toSet()
        _state.update { s -> s.copy(uiRequests = s.uiRequests.filter { keep.contains(it.uiId) }) }
    }

    private fun dropUiRequest(uiId: String) {
        applyUiQueueOp("answer", uiId)
    }

    private fun clearUiRequests() {
        answeredUi.clear()
        answeredBridge.clear()
        _state.update { s ->
            if (s.uiRequests.isEmpty() && s.bridgeRequests.isEmpty()) s
            else s.copy(uiRequests = emptyList(), bridgeRequests = emptyList())
        }
    }

    /** confirm：允许发 `{confirmed:true}`；拒绝发 `{confirmed:false}`（`{cancelled:true}` 只表示取消/关闭）。 */
    fun confirmUiRequest(req: UiRequest, allow: Boolean) {
        val payload = uiRequestPayload("confirm", if (allow) "allow" else "reject") ?: return
        answerUiRequest(req, payload)
    }

    /** select / input / editor：一律发 `{value}`。 */
    fun submitUiValue(req: UiRequest, value: String) {
        val payload = uiRequestPayload(req.method, "submit", value) ?: return
        answerUiRequest(req, payload)
    }

    /** 取消/关闭：发 `{cancelled:true}`（pi 会得到 undefined / false）。 */
    fun cancelUiRequest(req: UiRequest) {
        val payload = uiRequestPayload(req.method, "cancel") ?: return
        answerUiRequest(req, payload)
    }

    /** 本地倒计时到点：只关卡片，不再发请求（pi 侧按自己的 timeout 兜底）。 */
    fun expireUiRequest(uiId: String) {
        if (_state.value.uiRequests.none { it.uiId == uiId }) return
        applyUiQueueOp("expire", uiId)
    }

    private fun uiPayloadJson(payload: Map<String, Any?>): JSONObject {
        val obj = JSONObject()
        for ((key, value) in payload) obj.put(key, value)
        return obj
    }

    private fun answerUiRequest(req: UiRequest, payload: Map<String, Any?>) {
        val id = _state.value.currentId ?: return
        val body = uiPayloadJson(payload)
        dropUiRequest(req.uiId)
        viewModelScope.launch {
            val err = withContext(Dispatchers.IO) {
                runCatching { ensureApi().answerUi(id, req.uiId, body) }.exceptionOrNull()
            } ?: return@launch
            // 409 unknown_ui_request = 服务端已把这条请求清出 pending 表（过期/已被回收）
            val key = if (err is HubHttpException) uiRequestErrorKey(err.code, err.errorCode) else null
            val msg = if (key != null) {
                Strings.t("error.unknown_ui_request")
            } else {
                Strings.t("vm.answerFailed", "detail" to err.message)
            }
            _state.update { it.copy(uiNotice = msg) }
        }
    }

    private fun enqueueUiRequest(e: JSONObject) {
        val uiId = e.optString("uiId").ifBlank { return }
        // 同一 uiId 重复到达（since 回放 / 重连补发）幂等去重，不重复弹卡片
        val before = _state.value.uiRequests
        val next = uiRequestApply(before.map { it.uiId }, answeredUi.toList(), "enqueue", uiId)
        if (next.queue.size == before.size) return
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
            title = e.stringOrNull("title") ?: Strings.t("vm.extensionRequest"),
            message = e.stringOrNull("message"),
            options = options,
            placeholder = e.stringOrNull("placeholder"),
            prefill = if (e.isNull("prefill")) null else e.optString("prefill"),
            timeoutMs = timeoutMs,
            receivedAt = System.currentTimeMillis(),
        )
        _state.update { it.copy(uiRequests = it.uiRequests + req) }
    }

    /* --------------------------- sudo bridge 请求 --------------------------- */

    /** 队列只显示队首；答/取消/过期/resolved 都走同一状态机（与 uiRequests 分开，不混用 Overlay）。 */
    private fun applyBridgeQueueOp(op: String, reqId: String) {
        val next = uiRequestApply(_state.value.bridgeRequests.map { it.reqId }, answeredBridge.toList(), op, reqId)
        answeredBridge.clear()
        answeredBridge.addAll(next.answered)
        val keep = next.queue.toSet()
        _state.update { s -> s.copy(bridgeRequests = s.bridgeRequests.filter { keep.contains(it.reqId) }) }
    }

    private fun dismissBridgeRequest(reqId: String) {
        applyBridgeQueueOp("answer", reqId)
    }

    /** confirm：允许发 `{confirmed:true}`；拒绝发 `{confirmed:false}`。 */
    fun confirmBridgeRequest(req: BridgeRequest, allow: Boolean) {
        val payload = bridgeRequestPayload("confirm", if (allow) "allow" else "reject") ?: return
        answerBridgeRequest(req, payload)
    }

    /** password：发 `{password}`；空串不提交（服务端要求 1..1024）。 */
    fun submitBridgePassword(req: BridgeRequest, password: String) {
        val payload = bridgeRequestPayload("password", "submit", password) ?: return
        answerBridgeRequest(req, payload)
    }

    /** 取消/关闭：发 `{cancelled:true}`。 */
    fun cancelBridgeRequest(req: BridgeRequest) {
        val payload = bridgeRequestPayload(req.kind, "cancel") ?: return
        answerBridgeRequest(req, payload)
    }

    /** 本地倒计时到点：只关卡片并提示，不发送伪造答案（hub TTL 兜底）。 */
    fun expireBridgeRequest(reqId: String) {
        if (_state.value.bridgeRequests.none { it.reqId == reqId }) return
        applyBridgeQueueOp("expire", reqId)
        _state.update { it.copy(uiNotice = Strings.t("bridge.expired")) }
    }

    private fun answerBridgeRequest(req: BridgeRequest, payload: Map<String, Any?>) {
        val id = _state.value.currentId ?: return
        val body = uiPayloadJson(payload)
        dismissBridgeRequest(req.reqId)
        viewModelScope.launch {
            val err = withContext(Dispatchers.IO) {
                runCatching { ensureApi().answerBridge(id, req.reqId, body) }.exceptionOrNull()
            } ?: return@launch
            val key = if (err is HubHttpException) bridgeRequestErrorKey(err.code, err.errorCode) else null
            val msg = if (key != null) Strings.t(key) else Strings.t("bridge.answerFailed", "detail" to err.message)
            _state.update { it.copy(uiNotice = msg) }
        }
    }

    private fun enqueueBridgeRequest(e: JSONObject) {
        val reqId = e.optString("reqId").ifBlank { return }
        val kind = e.optString("kind")
        if (kind != "confirm" && kind != "password") return
        val before = _state.value.bridgeRequests
        val next = uiRequestApply(before.map { it.reqId }, answeredBridge.toList(), "enqueue", reqId)
        if (next.queue.size == before.size) return
        val rawTimeout = if (e.isNull("timeout")) null else e.optLong("timeout")
        val req = BridgeRequest(
            reqId = reqId,
            kind = kind,
            command = e.optString("command"),
            reason = e.optString("reason"),
            timeoutMs = bridgeRequestTimeoutMs(rawTimeout),
            receivedAt = System.currentTimeMillis(),
        )
        _state.update { it.copy(bridgeRequests = it.bridgeRequests + req) }
    }

    /** SSE `bridge_resolved`：立即移除同 reqId（也支持 resolved 先于 request 回放：记入已处理防重弹）。 */
    private fun resolveBridgeRequest(e: JSONObject) {
        val reqId = e.optString("reqId").ifBlank { return }
        dismissBridgeRequest(reqId)
    }

    /**
     * `ui_notify`（fire-and-forget，不弹模态）：
     * notify → 底栏横幅（info/warn/error 三色）；
     * setStatus / setWidget / setTitle / set_editor_text **未实现**（不静默改状态、不弹东西）。
     */
    private fun applyUiNotify(e: JSONObject) {
        when (e.stringOrNull("method")) {
            "notify" -> {
                val text = listOfNotNull(e.stringOrNull("title"), e.stringOrNull("message"))
                    .joinToString("：").ifBlank { Strings.t("vm.extensionNotice") }
                val level = e.stringOrNull("level") ?: e.stringOrNull("notifyType")
                _state.update { it.copy(warnBanner = text, warnLevel = bannerLevel(level)) }
            }

            // setStatus / setWidget / setTitle / set_editor_text 需要底栏常驻行、widget 区、
            // 接管标题、接管输入框 —— 本批**故意不实现**，只忽略（不弹任何东西、不写死状态）。
            // P1-3：以前 setStatus 会写一个没人读的 `statusOverrides` 表（写了就扔），已删。
            "setStatus", "setWidget", "setTitle", "set_editor_text" -> Unit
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

    /**
     * slash 候选：启动/进入会话时拉一次，5 min 内不重复拉；失败静默（不弹横幅）。
     * R6：缓存时间戳 `commandsAt` 随主机作废（`rebuildForHost` 归零），回包还要过 `hostEpoch` 世代校验 ——
     * 上一台的在途命令表不许盖到新主机（否则 B 上会冒出 A 的 slash 命令）。
     */
    private fun refreshCommands() {
        if (!prefs.hasConfig()) return
        if (commandsAt > 0 && System.currentTimeMillis() - commandsAt < 5 * 60 * 1000L) return
        val epoch = hostEpoch
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching { ensureApi().commands() }.getOrNull()
            } ?: return@launch
            if (epoch != hostEpoch) return@launch
            commandsAt = System.currentTimeMillis()
            _state.update { it.copy(commands = list) }
        }
    }

    /**
     * 导出指定会话（r9 P0-1）。[share] = true 时导出完成后交给 UI 弹系统分享面板（`shareFile`），
     * false = 只导出到缓存目录（菜单项「导出会话（HTML）」）。分享项走 [shareSession]。
     */
    fun exportSession(id: String, share: Boolean = true) {
        if (_state.value.exporting) return
        _state.update { it.copy(exporting = true, statusText = Strings.t("vm.statusExporting"), warnBanner = null) }
        viewModelScope.launch {
            val result = withTimeoutOrNull(EXPORT_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val apiNow = ensureApi()
                        val exported = apiNow.exportSession(id)
                        // 流式写盘（file-download-r1）：大 HTML 不再整块进内存（403/404 分开报）
                        val name = exported.path.substringAfterLast('/').ifBlank { "session-$id.html" }
                        val dir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
                        apiNow.downloadTo(exported.path, null, File(dir, name))
                    }
                }
            }
            _state.update { it.copy(exporting = false, statusText = null) }
            if (result == null) {
                _state.update {
                    it.copy(
                        warnBanner = Strings.t("vm.exportTimeout", "sec" to (EXPORT_TIMEOUT_MS / 1000)),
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
                            warnBanner = Strings.t("vm.exported", "name" to file.name),
                            warnLevel = BannerLevel.INFO,
                        )
                    }
                }
            }.onFailure { err ->
                val msg = when {
                    err is HubHttpException && err.errorCode == "nothing_to_export" ->
                        Strings.t("error.nothing_to_export")
                    err is HubHttpException && err.code == 409 -> Strings.t("error.nothing_to_export")
                    err is HubHttpException && err.errorCode == "path_not_allowed" ->
                        Strings.t("error.client.exportPathNotAllowed")
                    err is HubHttpException && err.code == 403 -> Strings.t("error.client.exportForbidden403")
                    err is HubHttpException && err.errorCode == "file_not_found" ->
                        Strings.t("error.client.exportFileNotFound")
                    err is HubHttpException && err.code == 404 ->
                        Strings.t("error.client.exportFileNotFoundCleaned")
                    else -> Strings.t(
                        "error.client.exportFailed",
                        "message" to (err.message ?: Strings.t("error.client.unknown")),
                    )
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

    // ---------- file-download-r1：聊天里的文件 chip / 会话文件浏览（PLAN §2.3） ----------

    /** 下载任务的协程句柄：再次下载/取消时先把它断掉，不让旧任务把状态改回去。 */
    private var downloadJobFlow: Job? = null

    /** 浏览列表的请求句柄：连点目录时只应用最后一次结果。 */
    private var fileListJob: Job? = null

    /** 聊天里的文件 chip（[FileRef]）→ 下载面板。 */
    fun downloadRef(ref: FileRef, openWhenReady: Boolean = false) =
        startDownload(ref.path, ref.name, openWhenReady)

    /** 打开下载面板（聊天 chip 点进来）：清掉上一份任务，面板从「未下载」开始。 */
    fun openFileSheet(ref: FileRef) {
        downloadJobFlow?.cancel()
        downloadJobFlow = null
        _state.update { it.copy(fileSheet = FileSheetTarget(ref), downloadJob = null) }
    }

    /** 浏览列表里点文件：拼出绝对路径后开同一个面板（[entry] 一并带着，动作走 [downloadEntry]）。 */
    fun openEntrySheet(entry: FileEntry) {
        val path = absolutePathFor(entry)
        downloadJobFlow?.cancel()
        downloadJobFlow = null
        _state.update {
            it.copy(
                fileSheet = FileSheetTarget(FileRef(raw = path, path = path, name = entry.name), entry),
                downloadJob = null,
            )
        }
    }

    /** 关面板：清掉任务与目标（cache 里的文件留着，下次点击重新下）。 */
    fun closeFileSheet() {
        downloadJobFlow?.cancel()
        downloadJobFlow = null
        _state.update { it.copy(fileSheet = null, downloadJob = null) }
    }

    /** 行内文件的绝对路径：列举根（cwd 或上传目录）+ 相对路径；没列表时退回 [FileEntry.rel]。 */
    private fun absolutePathFor(entry: FileEntry): String =
        _state.value.fileList?.absolutePathOf(entry) ?: entry.rel

    /**
     * 浏览列里的文件（[FileEntry]）：下载要发**绝对路径**（`list.root + rel`），
     * 因为上传目录根的相对路径在服务端只会按会话 cwd 解析。
     */
    fun downloadEntry(entry: FileEntry, openWhenReady: Boolean = false) {
        startDownload(absolutePathFor(entry), entry.name, openWhenReady)
    }

    /** 面板「取消」/切会话：断掉在飞的请求，任务落成 CANCELLED（不弹错误横幅）。 */
    fun cancelDownload() {
        // 先断 socket（大文件只 cancel 协程不够：8 KB 循环还会读到文件尾），再取消协程
        runCatching { api?.cancelDownload() }
        downloadJobFlow?.cancel()
        downloadJobFlow = null
        _state.update { st ->
            val job = st.downloadJob ?: return@update st
            st.copy(downloadJob = job.copy(state = DownloadState.CANCELLED, needsSaf = false))
        }
    }

    /** 面板「保存到下载」：已下到 cache 就直接落盘，否则重新下（下完会自动落盘）。 */
    fun saveSheetFile() {
        val target = _state.value.fileSheet ?: return
        val job = _state.value.downloadJob
        if (job != null && job.path == target.ref.path && job.localPath != null) {
            saveDownloaded()
        } else if (target.entry != null) {
            downloadEntry(target.entry)
        } else {
            downloadRef(target.ref)
        }
    }

    /**
     * 面板「用其他应用打开」：cache 里已有就直接返回本地路径（UI 拿去起 ACTION_VIEW）；
     * 没下过就开一个 `openWhenReady` 任务并返回 null（下完 UI 的 LaunchedEffect 负责开）。
     */
    fun openSheetFileWithOtherApp(): String? {
        val target = _state.value.fileSheet ?: return null
        val job = _state.value.downloadJob
        if (job != null && job.path == target.ref.path) job.localPath?.let { return it }
        if (target.entry != null) downloadEntry(target.entry, openWhenReady = true)
        else downloadRef(target.ref, openWhenReady = true)
        return null
    }

    /** 「用其他应用打开」已经弹过了：只清标记，不让重组重复开 Activity。 */
    fun consumeDownloadOpen() {
        _state.update { st ->
            val job = st.downloadJob ?: return@update st
            st.copy(downloadJob = job.copy(openWhenReady = false))
        }
    }

    /**
     * 一次下载：先流式写 cacheDir/downloads（进度进 `downloadJob`），成后再按 SDK 落盘（见
     * [saveDownloaded]）。失败文案覆盖 PLAN 要求的四类：403 越界 / 403 关闭开关 / 404 / 60 s 超时。
     */
    private fun startDownload(path: String, name: String, openWhenReady: Boolean) {
        downloadJobFlow?.cancel()
        _state.update {
            it.copy(
                downloadJob = DownloadJob(name = name, path = path, openWhenReady = openWhenReady),
            )
        }
        val app = getApplication<Application>()
        val sessionId = _state.value.currentId
        downloadJobFlow = viewModelScope.launch {
            val dest = withContext(Dispatchers.IO) { cacheDownloadFile(app, name) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    ensureApi().downloadTo(path, sessionId, dest) { written, total ->
                        _state.update { st ->
                            val job = st.downloadJob ?: return@update st
                            st.copy(
                                downloadJob = job.copy(
                                    bytes = written,
                                    total = if (total > 0) total else 0L,
                                ),
                            )
                        }
                    }
                }
            }
            result.onSuccess { file ->
                // 取消过的任务不许再翻成 SAVED（cancel 只置状态，读循环可能刚好读完最后一个块）
                if (!isActive) return@onSuccess
                _state.update { st ->
                    val job = st.downloadJob ?: return@update st
                    st.copy(
                        downloadJob = job.copy(
                            state = DownloadState.SAVED,
                            localPath = file.absolutePath,
                            bytes = file.length(),
                        ),
                    )
                }
                // 「用其他应用打开」只要 cache，不往公共「下载」再存一份
                if (!openWhenReady) saveDownloaded()
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                val msg = downloadErrorMessage(err, name)
                _state.update { st ->
                    val job = st.downloadJob ?: return@update st
                    st.copy(
                        downloadJob = job.copy(state = DownloadState.FAILED, error = msg, needsSaf = false),
                        warnBanner = msg,
                        warnLevel = BannerLevel.WARN,
                    )
                }
            }
        }
    }

    /**
     * 把已下到 cache 的文件落盘（PLAN §1.1）：API 29+ 直存 `MediaStore.Downloads/pi-hub`，
     * 26–28 只能让 UI 拉 SAF 选位置（把 `needsSaf` 置起，Uri 回传到 [writeDownloadedTo]）。
     */
    fun saveDownloaded() {
        val job = _state.value.downloadJob ?: return
        val local = job.localPath ?: return
        val file = File(local)
        if (needsSafPicker()) {
            _state.update { it.copy(downloadJob = job.copy(needsSaf = true)) }
            return
        }
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { saveDownloadToMediaStore(getApplication(), file, job.name) }
            }
            saved.onSuccess { uri ->
                _state.update { st ->
                    st.copy(
                        downloadJob = st.downloadJob?.copy(savedUri = uri.toString(), needsSaf = false),
                        warnBanner = Strings.t("vm.savedToDownloads", "name" to job.name),
                        warnLevel = BannerLevel.INFO,
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        downloadJob = it.downloadJob?.copy(
                            state = DownloadState.FAILED,
                            error = Strings.t("vm.saveDownloadFailed", "detail" to err.message),
                            needsSaf = false,
                        ),
                        warnBanner = Strings.t("vm.saveDownloadFailed", "detail" to err.message),
                        warnLevel = BannerLevel.WARN,
                    )
                }
            }
        }
    }

    /** 26–28 的 SAF 回传：把 cache 文件写进用户选的 [uri]，成功后弹「已保存到下载」。 */
    fun writeDownloadedTo(uri: Uri) {
        val job = _state.value.downloadJob ?: return
        val local = job.localPath ?: return
        viewModelScope.launch {
            val written = withContext(Dispatchers.IO) {
                runCatching { writeFileToUri(getApplication(), File(local), uri) }
            }
            written.onSuccess {
                _state.update {
                    it.copy(
                        downloadJob = it.downloadJob?.copy(savedUri = uri.toString(), needsSaf = false),
                        warnBanner = Strings.t("vm.savedToDownloads", "name" to job.name),
                        warnLevel = BannerLevel.INFO,
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        downloadJob = it.downloadJob?.copy(
                            state = DownloadState.FAILED,
                            error = Strings.t("vm.saveUriFailed", "detail" to err.message),
                            needsSaf = false,
                        ),
                    )
                }
            }
        }
    }

    /** 下载失败的一句话文案（PLAN §2.3 的四个分支 + 其余兜底），面板与横幅共用。 */
    private fun downloadErrorMessage(err: Throwable, name: String): String = when {
        err is HubHttpException && err.errorCode == "path_not_allowed" ->
            Strings.t("error.client.downloadPathNotAllowed")
        err is HubHttpException && err.errorCode == "session_files_disabled" ->
            Strings.t("error.session_files_disabled")
        err is HubHttpException && (err.errorCode == "file_not_found" || err.code == 404) ->
            Strings.t("error.client.downloadFileNotFound", "name" to name)
        err is HubHttpException && err.errorCode == "not_a_file" ->
            Strings.t("error.not_a_file", "name" to name)
        err is java.net.SocketTimeoutException -> Strings.t("error.client.downloadTimeout")
        err is HubHttpException && err.code == 403 ->
            Strings.t("error.client.downloadForbidden403", "name" to name)
        err is java.io.IOException && err.message.isNullOrBlank() -> Strings.t("error.client.downloadInterrupted")
        else -> Strings.t(
            "error.client.downloadFailed",
            "message" to (err.message ?: err.javaClass.simpleName),
        )
    }

    /** 会话菜单「文件」：打开浏览面板，默认列表当前会话 cwd。 */
    fun openFileBrowser() {
        _state.update { it.copy(showFileBrowser = true, fileBrowserRoot = null) }
        loadFiles(dir = null, root = null)
    }

    fun closeFileBrowser() {
        fileListJob?.cancel()
        fileListJob = null
        _state.update {
            it.copy(
                showFileBrowser = false,
                fileList = null,
                fileListError = null,
                fileListLoading = false,
            )
        }
    }

    /**
     * 列一层目录（PLAN §2.2）：[root] = null 列当前会话 cwd（会话 id 必填），`"uploads"` 列上传目录。
     * [dir] = 相对目录（空/null = 根）；`.git` 由服务端过滤。
     */
    fun loadFiles(dir: String? = null, root: String? = null) {
        val id = _state.value.currentId
        if (id == null && root.isNullOrBlank()) {
            _state.update {
                it.copy(
                    fileListLoading = false,
                    fileListError = Strings.t("vm.fileBrowserNoSession"),
                )
            }
            return
        }
        fileListJob?.cancel()
        _state.update {
            it.copy(fileListLoading = true, fileListError = null, fileBrowserRoot = root)
        }
        fileListJob = viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { ensureApi().listFiles(id, root, dir) }
            }
            res.onSuccess { list ->
                _state.update { it.copy(fileList = list, fileListLoading = false, fileListError = null) }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _state.update {
                    it.copy(fileListLoading = false, fileListError = fileListErrorMessage(err))
                }
            }
        }
    }

    /** 浏览失败文案：老服务端（无此路由）必须说清是版本问题，不能只说「加载失败」。 */
    private fun fileListErrorMessage(err: Throwable): String = when {
        err is HubHttpException && err.code == 404 -> Strings.t("vm.fileBrowserUnsupported")
        err is HubHttpException && err.errorCode == "session_files_disabled" ->
            Strings.t("error.client.browseSessionFilesDisabled")
        err is HubHttpException && err.errorCode == "path_not_allowed" ->
            Strings.t("error.client.browsePathNotAllowed")
        err is HubHttpException && err.errorCode == "invalid_dir" -> Strings.t("error.invalid_dir")
        err is HubHttpException && err.code == 400 -> Strings.t("vm.fileBrowserNoCwd")
        err is java.net.SocketTimeoutException -> Strings.t("vm.fileBrowserTimeout")
        else -> Strings.t("vm.fileBrowserFailed", "detail" to err.message)
    }

    /**
     * 会话长按菜单的「删除」（PLAN ui-r10 F6）：`DELETE /v1/sessions/:id?delete=1`（[HubApi.delete]）。
     * 二次确认在 UI 层（`DeleteSessionDialog`）；删完列表强制刷新，删的是当前会话则先清空聊天区。
     * 附件按会话 id 存（R6）：删掉的会话不留那一份（先清，否则 `newChat()` 后它已不在表里也无所谓）。
     */
    fun deleteSession(id: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { ensureApi().delete(id) } }
            res.onSuccess {
                _state.update { it.dropAttachmentsOfSessions(listOf(id)) }
                if (_state.value.currentId == id) newChat()
                _state.update { it.copy(warnBanner = Strings.t("vm.sessionDeleted"), warnLevel = BannerLevel.INFO) }
                refreshSessions(force = true)
            }.onFailure { err ->
                _state.update {
                    it.copy(warnBanner = Strings.t("vm.deleteFailed", "detail" to err.message), warnLevel = BannerLevel.ERROR)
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
                        warnBanner = Strings.t("vm.renamed", "name" to trimmed),
                        warnLevel = BannerLevel.INFO,
                        currentTitle = if (it.currentId == id) trimmed else it.currentTitle,
                    )
                }
                refreshSessions(force = true)
            }.onFailure { err ->
                _state.update { it.copy(warnBanner = Strings.t("vm.renameFailed", "detail" to err.message), warnLevel = BannerLevel.ERROR) }
            }
        }
    }

    fun compactSession(id: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { ensureApi().compact(id) } }
            res.onSuccess {
                // 真正的「压缩上下文…」进度由 SSE status / compaction_end 帧驱动（applyEvent）。
                _state.update { it.copy(warnBanner = Strings.t("vm.compactRequested"), warnLevel = BannerLevel.INFO) }
            }.onFailure { err ->
                _state.update { it.copy(warnBanner = Strings.t("vm.compactFailed", "detail" to err.message), warnLevel = BannerLevel.ERROR) }
            }
        }
    }

    /** 会话长按菜单的「复制为新分支」＝ clone 当前分支（与网页「复制为新分支」同义）。 */
    fun forkSession(id: String) {
        if (_state.value.streaming) return
        _state.update { it.copy(statusText = Strings.t("vm.forkingBranch"), warnBanner = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { ensureApi().fork(id, null, null, clone = true) }
            }
            res.onSuccess { session ->
                if (session == null) {
                    _state.update { it.copy(statusText = null, warnBanner = Strings.t("vm.forkCancelled"), warnLevel = BannerLevel.WARN) }
                } else {
                    openSession(session)
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(statusText = null, warnBanner = Strings.t("vm.forkFailed", "detail" to err.message), warnLevel = BannerLevel.ERROR)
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

    /**
     * SSE `session_added`（PLAN r6-compat §3.2）：新会话（create/fork/handoff）出现时其它客户端也能
     * 当场看到。只动**列表**：插入/置顶新行 + 30 s `new` 徐标；**不切会话、不碰 messages 与滚动**。
     * `reason:"handoff"` 只在事件会话的 cwd 与当前观察工作区一致时给一条「交棒已建立：父 → 新」提示
     * （dispatch-r17 B②：跨工作区不弹全局横幅）。
     */
    private fun onSessionAdded(e: JSONObject) {
        val row = e.optJSONObject("session") ?: return
        val item = sessionRowOf(row)
        if (item.id.isBlank()) return
        // 行里没带聚合血缘时（旧服务端/精简行）用平铺的 parentSessionId 兜底：会话头写的就是 pi 原生派生。
        // dispatch-r17 B①：JSON null 不得被 optString 变成字面量 "null"（造伪血缘 / 404 unknown session null）。
        val parentId = item.lineage?.parentId ?: sessionAddedParentId(e.optStringOrNull("parentSessionId"))
        val lineage = addedSessionLineage(item.lineage, parentId)
        val fresh = item.copy(lineage = lineage)
        val reason = e.optString("reason")
        val now = System.currentTimeMillis()
        _state.update { st ->
            val (next, recent) = mergeAddedSession(
                sessions = st.sessions,
                recent = st.recentlyAdded,
                row = fresh,
                nowMs = now,
                maxRecent = RECENTLY_ADDED_MAX,
            )
            val notice = if (reason == "handoff" && shouldNoticeHandoff(
                    eventCwd = fresh.cwd,
                    currentId = st.currentId,
                    sessions = st.sessions,
                    activeCwd = st.activeCwd,
                    hostCwd = st.cwd,
                    home = st.home,
                )
            ) {
                handoffNoticeText(
                    parentTitle = st.sessions.firstOrNull { it.id == lineage?.parentId }?.title,
                    parentId = lineage?.parentId,
                    childTitle = fresh.title,
                )
            } else {
                st.uiNotice
            }
            st.copy(
                sessions = next,
                // 新行要真能出现在组首：顺序表也得插进去，否则 `orderIndex` 里没它会掉到组尾。
                sessionOrder = insertNewSessions(st.sessionOrder, orderEntries(next)),
                recentReport = commitRecentReports(st.recentReport, next, st.readAt, st.home, st.currentId).state,
                sessionsTotal = if (next.size == st.sessions.size) st.sessionsTotal else st.sessionsTotal + 1,
                recentlyAdded = recent,
                uiNotice = notice,
            )
        }
    }

    private fun applyEvent(session: SseSession, e: JSONObject) {
        val id = session.id
        // 旧连接（已被 stopSse 取消）的迟到帧整帧丢弃：它既不属于当前会话，也不该碰当前缓冲。
        if (sseSession !== session) return
        val type = e.optString("type")
        // dispatch-r11 dup 取证（2026-12-14）：逐帧一行，debug 包才打。采：`adb logcat -s PIHUB_FRAME`。
        // 目的：分辨「同一 message 建了两次」与「两条不同 message 正文一样」——两者修法不同。
        // 关：`adb shell setprop debug.pihub.frames 0`。
        if (frameDebugEnabled()) frameLog(e, type, applied = false)
        // 新会话广播是**全局**事件（不是本会话的增量）：在「当前会话」判定之前处理，
        // 否则它会被下面的 early-return 吃掉，抽屉里就看不到 handoff/fork 刚派生出的那一条。
        if (type == ProtocolConst.EVENT_SESSION_ADDED) {
            onSessionAdded(e)
            return
        }
        // 除流式增量以外的任何事件都是「屏障」：先把缓存的增量落地，保证顺序（text_end 会用全文覆盖，
        // 但也可能先来 tool_call/status 之类，不能让它跑到已收到的文本前面）。
        if (type != ProtocolConst.EVENT_TEXT_DELTA && type != ProtocolConst.EVENT_THINKING_DELTA) {
            flushPendingDeltas()
        }
        // 另一个客户端真删了一条会话也是**全局**事件：它说的是「抽屉集合变了」，与本流所在的会话无关，
        // 必须判在下一行的「当前会话」早退**之前**（PLAN dispatch-r10 §2 A1）。旧形状把它留在 when(type)
        // 里 ⇒ 删的不是当前会话时整帧被 apply 前的 early-return 吞掉，抽屉行只能等 20 s 列表刷新。
        // `session_added` 已在上面单独处理（它要建行，等不了屏障），所以这里只剩删除帧。
        if (isGlobalSessionFrame(type)) {
            onSessionDeleted(e)
            return
        }
        // dispatch-r12 §1.2b：全局 live 状态帧（`session_live` 增量 / `live_sessions` 快照）也是全局事件，
        // 同样必须在「当前会话」早退之前分流（补丁可能属于任意一条 live 会话/抽屉行）。
        if (type == ProtocolConst.EVENT_SESSION_LIVE || type == ProtocolConst.EVENT_LIVE_SESSIONS) {
            onLiveStatusFrame(e)
            return
        }
        if (_state.value.currentId != id) return
        when (type) {
            ProtocolConst.EVENT_USER_MESSAGE -> {
                val text = e.optString("text")
                // R9：协议 additive `entryId`（`user_message` 带 id）—— 带到就立即写进确认/新增的 user 行；
                // 旧服务端没这个字段 ⇒ null，走 [reconcileLiveUserEntryIds] 按需对账（不伪造锚点）。
                val entryId = e.optStringOrNull("entryId")
                // 协议 additive `attachments[]`（attachment-cross-client-visibility-r1 方案 A）：
                // 纯图消息可能 text="" 但带附件；只有空文本且无附件才真的丢弃。
                val evAttachments = attachmentsFromJsonArray(e.optJSONArray("attachments"))
                if (text.isBlank() && evAttachments.isEmpty()) return
                // attach 模式的桌面写者也会回显用户消息（hub 侧补发，`source:"attach"`；spawn 路径本来就有）。
                // 两条都先问一句「这是我刚发出去的那条吗」：命中 ⇒ 只确认乐观气泡（`pending=false`，不开第二条），
                // 未命中（桌面手敲 / 插件注入 / 排队那句）⇒ 照旧合并追加。
                val before = _state.value.messages
                val echo = planUserEcho(
                    messages = before,
                    text = text,
                    tsIso = e.optString("ts").takeIf { it.isNotBlank() },
                    nowMs = System.currentTimeMillis(),
                    source = e.optString("source").takeIf { it.isNotBlank() },
                    attachments = evAttachments,
                )
                // 去重/升级看**剥掉附件尾注后的正文键**（`attachmentBodyKey`），不再整串比：
                // 乐观气泡只剩正文、回显带 `[附件] /path`，整串比必不相等 ⇒ 同一条消息两条气泡（r13 #4）。
                val after: List<ChatMessage> = if (echo is UserEchoPlan.Confirm) {
                    val old = before[echo.index]
                    val confirmed = confirmUserEcho(old, text, echo.tsMs, sentAttachments, evAttachments, entryId)
                    if (confirmed == old) before else before.toMutableList().also { it[echo.index] = confirmed }
                } else {
                    mergeUserEcho(before, text, nextKey.incrementAndGet(), sentAttachments, evAttachments, entryId)
                }
                if (after !== before) {
                    // userEchoTick：让列表无条件拍回底部（见 UiState 注释；插队那句没有乐观气泡）
                    _state.update { it.copy(messages = after, streaming = true, userEchoTick = it.userEchoTick + 1) }
                }
                // 回显里带回了附件而本地索引没有（跨端发送/缓存被清/关掉）⇒ 补一份进索引，重载历史时仍在
                val incomingKey = attachmentBodyKey(text)
                if (incomingKey !in sentAttachments) {
                    val derived = evAttachments.ifEmpty { attachmentsFromEchoTail(text) }
                    if (derived.isNotEmpty()) {
                        sentAttachments = sentAttachments + (incomingKey to derived)
                        _state.value.currentId?.let { persistSentAttachments(it) }
                    }
                }
                // R5：user_message 到达即证明对应排队项已投递 ⇒ 本地清队列与附件登记，不依赖随后 queue 帧
                // （老服务端/漏帧也不会让已发出的消息留在暂存区）。改序提交在途时保守跳过，交由权威帧对账。
                if (!queueMoveInFlight) {
                    val q = _state.value
                    val cleanup = removeDeliveredQueuedText(q.queueSteering, q.queueFollowUp, q.queueItems, text)
                    if (cleanup.removedTexts.isNotEmpty()) {
                        queuedAttachments = dropQueuedAttachments(queuedAttachments, id, cleanup.removedTexts)
                        _state.update {
                            it.copy(
                                queueSteering = cleanup.steering,
                                queueFollowUp = cleanup.followUp,
                                queueItems = cleanup.items,
                            )
                        }
                    }
                }
            }

            ProtocolConst.EVENT_ASSISTANT_START -> {
                // 身份去重（P1）：已有同 (turnIndex, messageIndex) 的 assistant ⇒ 不再新建第二条
                val frame = liveFrameOf(e, LiveFrameType.AssistantStart, streaming = true)
                _state.update { s ->
                    val plan = planLiveFrame(s.messages, frame, nextKey = { nextKey.incrementAndGet() })
                    when (plan.outcome) {
                        LiveOutcome.Unchanged -> s
                        LiveOutcome.Added -> s.copy(messages = plan.messages, streaming = true)
                        else -> s.copy(messages = plan.messages)
                    }
                }
            }

            // 增量只入缓冲（合批）；归属消息的身份一起记下，flush 补占位时用同一把 key。
            ProtocolConst.EVENT_TEXT_DELTA -> queueDelta(
                session, e.optString("delta"), thinking = false,
                turnIndex = e.intOrNull("turnIndex"), messageIndex = e.intOrNull("messageIndex"),
            )
            ProtocolConst.EVENT_THINKING_DELTA -> queueDelta(
                session, e.optString("delta"), thinking = true,
                turnIndex = e.intOrNull("turnIndex"), messageIndex = e.intOrNull("messageIndex"),
            )

            ProtocolConst.EVENT_TEXT_END -> applyTextEnd(e, thinking = false)
            ProtocolConst.EVENT_THINKING_END -> applyTextEnd(e, thinking = true)

            ProtocolConst.EVENT_ASSISTANT_MESSAGE -> {
                // 身份去重 + 就地更新/追加都走纯 reducer（`LiveFramePlan.kt`）。
                val frame = liveFrameOf(
                    e, LiveFrameType.AssistantMessage,
                    text = e.optString("text"), thinking = e.optString("thinking"), streaming = false,
                ).copy(
                    usage = parseUsage(e.optJSONObject("usage")),
                    model = e.optString("model").takeIf { it.isNotBlank() },
                    provider = e.optString("provider").takeIf { it.isNotBlank() },
                    durationMs = if (e.isNull("durationMs")) null else e.optLong("durationMs"),
                )
                _state.update { s ->
                    val plan = planLiveFrame(s.messages, frame, nextKey = { nextKey.incrementAndGet() })
                    if (plan.messages === s.messages) s else s.copy(messages = plan.messages)
                }
                // 全文已落 messages，草稿使命结束。
                _draft.value = null
                // 取证：只给「正文帧」打应用后的复盘行（同正文条数 / 末条 assistant 身份）
                if (frameDebugEnabled()) frameLog(e, type, applied = true)
            }

            ProtocolConst.EVENT_TOOL_CALL, ProtocolConst.EVENT_TOOL_START -> {
                val name = e.optString("name").ifBlank { "tool" }
                val args = toolArgsText(e.opt("args"))
                val tid = e.optString("id").ifBlank { null }
                val summary = if (args.length > 400) args.take(400) + "…" else args
                // 同一 tool id 只保留一张卡：`tool_call`（声明）→ `tool_start`（执行）→ `tool_end`（完成）
                // 以及重连回放/补状态都就地复用；以前 live tool_call/tool_start 各插一张，前一张永远
                // 停在「完成」但没有 durationMs（用户看到的就是有的工具卡不显示用时）。
                val elapsed = if (e.isNull("elapsedMs")) null else e.optLong("elapsedMs")
                if (tid != null) {
                    _state.update { s ->
                        val idx = s.messages.indexOfLast { it.role == "tool" && it.toolId == tid }
                        if (idx < 0) {
                            s.copy(
                                messages = s.messages + ChatMessage(
                                    nextKey.incrementAndGet(), "tool",
                                    toolId = tid, toolName = name, text = summary,
                                    toolArgs = args.takeIf { it.isNotBlank() },
                                    toolDone = false, elapsedMs = elapsed,
                                )
                            )
                        } else {
                            s.copy(messages = s.messages.toMutableList().also {
                                val old = it[idx]
                                // 已落定的工具（历史/已收到 tool_end）不被回放或迟到帧退回未完成态。
                                it[idx] = if (old.toolDone) {
                                    old.copy(toolName = name, elapsedMs = elapsed ?: old.elapsedMs)
                                } else {
                                    old.copy(
                                        toolName = name,
                                        toolArgs = args.takeIf { it.isNotBlank() } ?: old.toolArgs,
                                        text = old.text.ifBlank { summary },
                                        toolDone = false,
                                        elapsedMs = elapsed ?: old.elapsedMs,
                                    )
                                }
                            })
                        }
                    }
                    return
                }
                _state.update {
                    it.copy(
                        messages = it.messages + ChatMessage(
                            nextKey.incrementAndGet(), "tool",
                            toolName = name,
                            toolArgs = args.takeIf { it.isNotBlank() },
                            toolDone = false,
                            text = summary,
                        )
                    )
                }
            }

            ProtocolConst.EVENT_TOOL_PROGRESS -> {
                // 长命令/长输出不再静默：按 toolCallId 把卡片内容换成最新 preview。
                // tool_end 之后会再覆盖一次（带 isError/最终结果），顺序天然不打架。
                val tid = e.optString("id")
                val preview = e.optString("preview")
                if (tid.isBlank()) return
                val replayEvent = replayApplyFlag.get() == true || e.optBoolean("replay")
                val elapsed = if (e.isNull("elapsedMs")) null else e.optLong("elapsedMs")
                if (preview.isBlank() && !replayEvent) return
                _state.update { s ->
                    val idx = s.messages.indexOfLast { it.role == "tool" && it.toolId == tid }
                    if (idx < 0) {
                        // 补状态帧：卡片不在（例如刚重连）就按 id 重建，不留空白工具卡
                        if (!replayEvent) return@update s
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
            ProtocolConst.EVENT_HEARTBEAT -> Unit

            // 服务端说这条会话结束了（停/删/回收）：它**不关流**，必须自己收；
            // 文案与摘行由 StreamEnd.kt 的纯函数定（PLAN dispatch-r7 §2.2）。
            ProtocolConst.EVENT_CLOSED -> onSessionClosed(session, e.optString("reason"))

            // 另一个客户端真删了一条会话（PLAN dispatch-r7 §2.1 / dispatch-r8 A2）：摘行 + 一次性
            // INFO 提示；删的正是当前会话 ⇒ 回空视图。**不**重连、**不**弹错误横幅。
            // 正常路径走不到这一支（上面 isGlobalSessionFrame 已提前分流，PLAN dispatch-r10 §2 A1）；
            // 留着是兜底：全局判据被收窄时这里仍能只救「当前会话被删」这一半。
            ProtocolConst.EVENT_SESSION_DELETED -> onSessionDeleted(e)

            // 扩展 UI 对话框：进队列，一次只显示最上面一条
            ProtocolConst.EVENT_UI_REQUEST -> enqueueUiRequest(e)

            // sudo bridge 请求：独立队列（confirm / 掩码密码），resolved 立即 dismiss
            ProtocolConst.EVENT_BRIDGE_REQUEST -> enqueueBridgeRequest(e)
            ProtocolConst.EVENT_BRIDGE_RESOLVED -> resolveBridgeRequest(e)

            // 扩展的 fire-and-forget 通知：不弹模态
            ProtocolConst.EVENT_UI_NOTIFY -> applyUiNotify(e)

            ProtocolConst.EVENT_TOOL_END -> {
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

            ProtocolConst.EVENT_ERROR -> {
                val msg = e.optString("message").ifBlank { Strings.t("vm.extensionError") }
                _state.update {
                    it.copy(
                        streaming = false, statusText = null,
                        messages = it.messages + ChatMessage(nextKey.incrementAndGet(), "error", msg),
                    )
                }
            }

            ProtocolConst.EVENT_SETTLED -> {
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
                // 首连回放里的旧 settled 不触发自动朗读（否则每次打开会话都会重读旧回答）。
                if (_state.value.autoRead && replayApplyFlag.get() != true) {
                    _state.value.messages.lastOrNull { it.role == "assistant" && it.text.isNotBlank() }
                        ?.let { startSpeaking(it) }
                }
                if (appResumed) markSessionRead(id)
                // C3（session-order-r1 §1.2）：一轮真正结束 = 「有效活跃」；抽屉开着时只挂 pending。
                noteSessionActivity(id)
                refreshSessions()
                refreshStats(id)
                // R9：旧服务端 `user_message` 帧不带 entryId ⇒ 轮收口（含 abort）后按需拉最新一页 history 对账；
                // 已带 entryId / 没 live 无 id 行 ⇒ 零请求（[needsLiveUserEntryIds]）。
                if (needsLiveUserEntryIds(_state.value.messages)) {
                    viewModelScope.launch { reconcileLiveUserEntryIds() }
                }
                // 轮收口后对一次权威队列快照：queue_update 丢失/滞后时已投递项不会一直挂在排队面板。
                if (!queueMoveInFlight) syncQueueSnapshot(id)
            }

            // 一轮结束（pi 的 turn_end）：与 settled 同口径 —— 前台看完了，抽屉上不再算未读。
            ProtocolConst.EVENT_TURN_END -> if (appResumed) markSessionRead(id)

            // ui-r17 T4：排队消息（服务端 pi-session 透传 pi 的 queue_update）。面板据此列「撤回/编辑」。
            // queue-reorder-r1 Stage 3：新帧带 items/version → version 合并 + 附件按 id 对账重排；
            // 旧服务端帧（无 items）保留原文本差口径并置 items=null（UI 隐藏新控件）。
            ProtocolConst.EVENT_QUEUE -> {
                val frame = queueSnapshotOf(e)
                val prevState = _state.value
                val prev = currentQueueSnapshot(prevState)
                val merged = applyQueueSnapshot(prev, frame, inFlight = queueMoveInFlight)
                if (!merged.stale) {
                    val next = merged.snapshot
                    if (frame.items != null) {
                        queuedAttachments = reconcileQueuedAttachmentsInMap(queuedAttachments, id, queueRowsOf(next))
                    } else {
                        // 队列帧消失的项（已落地/被撤回）：按同文本 FIFO 消费附件登记（对齐 web applyQueueFrame）。
                        val removed = removedQueueTexts(
                            prevState.queueSteering, prevState.queueFollowUp, next.steering, next.followUp,
                        )
                        if (removed.isNotEmpty()) queuedAttachments = dropQueuedAttachments(queuedAttachments, id, removed)
                    }
                    _state.update {
                        it.copy(
                            queueSteering = next.steering,
                            queueFollowUp = next.followUp,
                            queueItems = next.items,
                            queueVersion = next.version,
                        )
                    }
                }
            }

            ProtocolConst.EVENT_STATUS -> {
                val status = e.optString("status")
                val label = when (status) {
                    "running" -> Strings.t("vm.statusAnswering")
                    "thinking" -> Strings.t("vm.statusThinking")
                    "compacting" -> Strings.t("vm.statusCompacting")
                    else -> null
                }
                // 边界后的权威状态快照带 isStreaming：补上它，避免「这一轮已在连流前结束」时
                // 本地还停在 streaming=true（看起来像卡住）。缺该字段的实时 status 帧保持原值。
                val streamingNow = if (e.isNull("isStreaming")) null else e.optBoolean("isStreaming")
                _state.update { it.copy(statusText = label, streaming = streamingNow ?: it.streaming) }
            }

            ProtocolConst.EVENT_RETRY -> _state.update { it.copy(statusText = Strings.t("vm.statusRetrying")) }
            ProtocolConst.EVENT_RETRY_END -> _state.update { it.copy(statusText = null) }
            ProtocolConst.EVENT_COMPACTION_END -> _state.update { it.copy(statusText = null) }

            // 压缩/分支摘要重试：别让用户以为卡住了
            ProtocolConst.EVENT_SUMMARIZATION_RETRY -> {
                val phase = e.optString("phase")
                val attempt = if (e.isNull("attempt")) 0 else e.optInt("attempt", 0)
                val maxAttempts = if (e.isNull("maxAttempts")) 0 else e.optInt("maxAttempts", 0)
                val label = when {
                    phase == "finished" -> null
                    attempt > 0 && maxAttempts > 0 -> Strings.t("vm.compactingRetry", "attempt" to attempt, "max" to maxAttempts)
                    else -> Strings.t("vm.statusCompactingNow")
                }
                _state.update { it.copy(statusText = label) }
            }

            // 扩展报错不阻断对话：橙色 banner，可手动关掉
            ProtocolConst.EVENT_EXTENSION_ERROR -> {
                // 服务端对缺失字段发 JSON null，optString 会给出字面量 "null"，这里滤掉
                val ext = e.stringOrNull("extensionPath")?.substringAfterLast('/') ?: Strings.t("vm.extensionFallback")
                val err = e.stringOrNull("error") ?: Strings.t("error.client.unknown")
                val event = e.stringOrNull("event")
                val detail = if (event == null) err else "$event: $err"
                _state.update { it.copy(warnBanner = "$ext — $detail", warnLevel = BannerLevel.WARN) }
            }

            // 流式期间的累计用量（服务端 500ms 节流）：更新“生成中”气泡的 token 数
            ProtocolConst.EVENT_USAGE -> {
                val usage = parseUsage(e.optJSONObject("usage")) ?: return
                _state.update { s ->
                    val idx = s.messages.indexOfLast { it.role == "assistant" }
                    if (idx < 0) return@update s
                    s.copy(messages = s.messages.toMutableList().also { it[idx] = it[idx].copy(usage = usage) })
                }
            }

            // TODO: entry_appended（扩展写入的自定义条目）本批忽略，不渲染。
            ProtocolConst.EVENT_ENTRY_APPENDED -> Unit

            ProtocolConst.EVENT_THINKING_LEVEL -> {
                val level = e.optString("level")
                if (level.isNotBlank()) _state.update { it.copy(thinkingLevel = level) }
            }

            ProtocolConst.EVENT_SESSION_RENAMED -> {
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
    private fun queueDelta(
        session: SseSession,
        delta: String,
        thinking: Boolean,
        turnIndex: Int? = null,
        messageIndex: Int? = null,
    ) {
        if (delta.isEmpty()) return
        if (perfDebug) android.util.Log.d("PIHUB_PERF", "delta n=${delta.length}")
        val interval = deltaFlushMs()
        if (interval <= 0L) {
            // A/B 对照开关：`adb shell setprop debug.pihub.deltaflush 0` = 关闭合批（老行为，逐 delta 更新）
            appendDeltaNow(session, delta, thinking, turnIndex, messageIndex)
            return
        }
        synchronized(session.lock) {
            (if (thinking) session.pendingThinking else session.pendingText).append(delta)
            recordPendingIdentity(session, turnIndex, messageIndex)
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
     *
     * P1：补占位不再用 `lastOrNull { streaming }`（两个线程各看一次就会各建一条 item），而是走
     * [planLiveFrame] 的身份判据，**查找/建占位在同一次 `_state.update` 里**（CAS 重试 ⇒ 并发的两次
     * flush 只有先落地的那次建 item，后一次在同一份 state 上按同身份命中它）。
     */
    private fun flushPendingDeltas() {
        val session = sseSession ?: return
        val text: String
        val thinking: String
        val turnIndex: Int?
        val messageIndex: Int?
        synchronized(session.lock) {
            text = session.pendingText.toString()
            thinking = session.pendingThinking.toString()
            turnIndex = session.pendingTurnIndex
            messageIndex = session.pendingMessageIndex
            session.pendingText.setLength(0)
            session.pendingThinking.setLength(0)
            session.pendingTurnIndex = null
            session.pendingMessageIndex = null
        }
        if (text.isEmpty() && thinking.isEmpty()) return
        if (perfDebug) android.util.Log.d("PIHUB_PERF", "flush text=${text.length} think=${thinking.length}")
        if (_state.value.currentId != session.id) return
        // 占位收敛：第一条增量才需要动 UiState（补一条 streaming 占位）；之后只更新草稿 flow。
        val placeholderFrame = LiveFrame(
            type = LiveFrameType.AssistantStart,
            turnIndex = turnIndex,
            messageIndex = messageIndex,
        )
        var targetKey: Long? = null
        _state.update { s ->
            val plan = planLiveFrame(s.messages, placeholderFrame, nextKey = { nextKey.incrementAndGet() })
            if (plan.targetKey != null) targetKey = plan.targetKey
            val statusText = if (text.isEmpty()) s.statusText else null
            when {
                plan.targetKey == null -> s
                plan.messages === s.messages -> if (statusText == s.statusText) s else s.copy(statusText = statusText)
                else -> s.copy(messages = plan.messages, statusText = statusText, streaming = true)
            }
        }
        val key = targetKey ?: return
        val base = _state.value.messages.firstOrNull { it.key == key } ?: return
        _draft.update { cur ->
            val t0 = if (cur?.key == key) cur.text else base.text
            val r0 = if (cur?.key == key) cur.reasoning else base.reasoning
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
    private fun appendDeltaNow(
        session: SseSession,
        delta: String,
        thinking: Boolean,
        turnIndex: Int? = null,
        messageIndex: Int? = null,
    ) {
        synchronized(session.lock) {
            (if (thinking) session.pendingThinking else session.pendingText).append(delta)
            recordPendingIdentity(session, turnIndex, messageIndex)
        }
        flushPendingDeltas()
    }

    /** 缓冲里的增量归于哪条消息（两字段齐了才记：半把 key 不拿来做身份判据）。 */
    private fun recordPendingIdentity(session: SseSession, turnIndex: Int?, messageIndex: Int?) {
        if (turnIndex != null && messageIndex != null) {
            session.pendingTurnIndex = turnIndex
            session.pendingMessageIndex = messageIndex
        }
    }

    /** 只在可调试包打性能日志（release 静默）。 */
    private val perfDebug: Boolean
        get() = (getApplication<Application>().applicationInfo.flags and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    /**
     * 帧级取证日志开关（dispatch-r11 dup）：debug 包默认开，`debug.pihub.frames=0` 可关。
     * 与 [perfDebug] 同形（都不是 release 可观测项）。
     */
    private fun frameDebugEnabled(): Boolean {
        if (!perfDebug) return false
        return runCatching {
            val cls = Class.forName("android.os.SystemProperties")
            val get = cls.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, "debug.pihub.frames", "1") as String) != "0"
        }.getOrDefault(true)
    }

    /**
     * 一行一帧：身份字段 + （applied 时）应用后的同正文条数与末条 assistant 状态。
     *
     * 关键字段：`turnIndex/messageIndex/blockIndex` 是服务端给的 UI 身份（`pi-session.mjs` 与 attach 侧都发），
     * `seq` 在 data 层不一定有（SSE 的 `id:` 行才带，解析层未透传）⇒ 真实值缺失时打 -1，不编。
     */
    private fun frameLog(ev: JSONObject, type: String, applied: Boolean) {
        runCatching {
            val text = ev.optString("text")
            val delta = ev.optString("delta")
            val body = if (text.isNotBlank()) text else delta
            val tag = "t=${ev.optInt("turnIndex", -1)} m=${ev.optInt("messageIndex", -1)}" +
                " b=${ev.optInt("blockIndex", -1)} seq=${ev.optInt("seq", -1)}" +
                " replay=${eFlag(ev, "replay")} len=${body.length}"
            if (!applied) {
                android.util.Log.d("PIHUB_FRAME", "<- $type $tag")
                return@runCatching
            }
            val msgs = _state.value.messages
            val dup = if (body.isBlank()) 0 else msgs.count { it.role == "assistant" && it.text == body }
            val last = msgs.lastOrNull { it.role == "assistant" }
            android.util.Log.d(
                "PIHUB_FRAME",
                "=> $type $tag | msgs=${msgs.size} lastKey=${last?.key ?: -1}" +
                    " lastStreaming=${last?.streaming} sameText=$dup" +
                    " draftKey=${_draft.value?.key ?: -1}",
            )
        }
    }

    private fun eFlag(ev: JSONObject, name: String): String =
        if (ev.optBoolean(name)) "1" else "0"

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
                session.pendingTurnIndex = null
                session.pendingMessageIndex = null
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
        // 已经是最新一条 → clone 当前分支（"从这里继续"）。
        val clone = index < 0 || nextUserIndex == null
        // 分叉锚点（PLAN `fork-anchor-r1` §1）：`userIndex` 是「会话内全局第几条 user 消息」，而这里数的是
        // **已载入窗口**里的下标——历史截断时两者不等（窗口靠前的提问会被数成 0 ⇒ 服务端取到会话第一条
        // user 消息，用户报的「从第一次对话开头直接分叉」）。所以拿得到 `entryId` 就只发 `entryId`。
        val nextUser = if (index >= 0) messages.drop(index + 1).firstOrNull { it.role == "user" } else null
        val anchor = forkAnchorPlan(
            hasEntryId = nextUser?.entryId?.isNotBlank() == true,
            entryId = nextUser?.entryId,
            historyTruncated = _state.value.historyTruncated,
            userIndex = nextUserIndex,
            clone = clone,
        )
        val (forkEntryId, forkUserIndex) = when (anchor) {
            is ForkAnchor.ByEntryId -> anchor.entryId to null
            is ForkAnchor.ByUserIndex -> null to anchor.userIndex
            ForkAnchor.Clone -> null to null
            ForkAnchor.RefuseHistoryTruncated -> {
                _state.update { it.copy(error = FORK_ANCHOR_TRUNCATED_HINT) }
                return
            }
            ForkAnchor.RefuseNoAnchor -> {
                _state.update { it.copy(error = FORK_ANCHOR_MISSING_HINT) }
                return
            }
        }
        _state.update { it.copy(statusText = Strings.t("vm.forking"), error = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { ensureApi().fork(id, forkEntryId, forkUserIndex, clone = anchor is ForkAnchor.Clone) }
            }
            res.onSuccess { session ->
                if (session == null) {
                    _state.update { it.copy(statusText = null, error = Strings.t("vm.forkCancelled")) }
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
     * D1（R9）：生成中不再死拒 —— 先 abort 当前 run、等至非 streaming/settled 后立刻开编辑器
     * （abort 失败/超时用 `rewind.confirmBusy` 诚实提示）；非流式且已带 entryId ⇒ 无需刷新直接开。
     * 旧服务端 live user 行帧里没带 entryId 时先按需拉最新一页 history 对账（[reconcileLiveUserEntryIds]），
     * 仍无锚点（真老会话 / 非 user 行）照旧给 `vm.editResendNoEntryHint`，不编造。
     */
    fun startEditMessage(msg: ChatMessage) {
        if (!_state.value.streaming && msg.role == "user" && !msg.entryId.isNullOrBlank()) {
            openMessageEdit(msg)
            return
        }
        if (msg.role != "user") {
            val plan = editResendPlan(msg.role, msg.entryId, _state.value.streaming, rewound = false)
            _state.update { it.copy(warnBanner = plan.hint, warnLevel = BannerLevel.WARN) }
            return
        }
        viewModelScope.launch {
            // D1：生成中先 abort 当前 run、等 settled；失败/超时就地诚实提示，不开一个站不住的编辑器。
            // attach relay rewind 可用时跳过前置 abort（`/tree` 由 owner handler 自己 abort+waitIdle）。
            if (_state.value.streaming && !_state.value.attachRewindAvailable) {
                val id = _state.value.currentId
                if (id == null || !abortAndAwaitSettled(id)) {
                    _state.update {
                        it.copy(warnBanner = Strings.t("rewind.confirmBusy"), warnLevel = BannerLevel.WARN)
                    }
                    return@launch
                }
            }
            // R9：旧服务端还没把 entryId 带回来 ⇒ 按需对账（已有 id 零请求）
            reconcileLiveUserEntryIds()
            val refreshed = _state.value.messages.firstOrNull { it.key == msg.key } ?: msg
            val plan = editResendPlan(
                refreshed.role,
                refreshed.entryId,
                _state.value.streaming,
                rewound = false,
                attachRewind = _state.value.attachRewindAvailable,
            )
            if (plan.mode == EditResendMode.REWIND) {
                val entryId = refreshed.entryId?.trim().orEmpty()
                val draft = buildEditDraftUi("message-edit", entryId, refreshed.text, refreshed.attachments)
                _state.update { it.copy(editingMessageKey = refreshed.key, editDraft = draft, error = null) }
            } else {
                _state.update { it.copy(warnBanner = plan.hint, warnLevel = BannerLevel.WARN) }
            }
        }
    }

    /** 进入 message-edit 行内编辑：先按 recordKey 读 draftEdits 预填（fresh/stale-source 用草稿，其余用原文）。 */
    private fun openMessageEdit(msg: ChatMessage) {
        val entryId = msg.entryId?.trim().orEmpty()
        val draft = buildEditDraftUi("message-edit", entryId, msg.text, msg.attachments)
        _state.update { it.copy(editingMessageKey = msg.key, editDraft = draft, error = null) }
    }

    fun cancelEditMessage() {
        val draft = _state.value.editDraft
        if (draft != null) dropEditDraft("message-edit", draft.targetId)
        _state.update { it.copy(editingMessageKey = null, editDraft = null) }
    }

    /** 回滚重编（rewind-edit）入口：读草稿并预填（与 message-edit 共享底层，只差 kind/targetRef）。 */
    fun openRewindEditDraft(entryId: String?, sourceText: String, sourceAttachments: List<MessageAttachment>) {
        val target = entryId?.trim().orEmpty()
        if (target.isEmpty()) return
        val draft = buildEditDraftUi("rewind-edit", target, sourceText, sourceAttachments)
        _state.update { it.copy(rewindEditDraft = draft) }
    }

    fun cancelRewindEditDraft() {
        val draft = _state.value.rewindEditDraft
        if (draft != null) dropEditDraft("rewind-edit", draft.targetId)
        _state.update { it.copy(rewindEditDraft = null) }
    }

    /**
     * 原地编辑并发送（PLAN ui-r11 §2 F1；hub-rewind-tree-r1 android lane）：
     * 在 [entryId] 上走内置 `/tree <entryId>`（同会话原地换叶，**不** fork、不换 session id/文件）→
     * 按服务端活动路径重载当前会话历史 → 在同一会话把编辑后的文本发出去。
     * 失败（409 busy / 400 锚点或扩展缺失 / 网络 / 超时）都不吞输入：文本回到该会话草稿，
     * 给一行明确原因，不发 prompt、不切会话（保留既有失败回填语义）。
     */
    fun editAndResend(entryId: String?, newText: String, attachments: List<MessageAttachment> = emptyList()) {
        val typed = newText.trim()
        if (typed.isEmpty()) return
        // 草稿键先记下：回滚失败时 currentId 还是这个会话，文本才能回到用户刚才打字的那个输入框。
        val draftKeyBefore = draftKey()
        val targetEntryId = entryId?.trim().orEmpty()
        // N3：记下被编辑消息的正文键 —— 编辑重发成功后清掉它的已发附件索引（旧图不随历史/同文本回显复现）。
        val oldText = _state.value.messages
            .firstOrNull { it.role == "user" && it.entryId != null && it.entryId == entryId?.trim() }
            ?.text
        // 编辑器里保留的附件（dispatch-r13 A-ATT）：编辑重发随原文一起带上；失败时回填输入区。
        val editPending = pendingAttachmentsOf(attachments)
        val plan = editResendPlan("user", entryId, _state.value.streaming, rewound = false, attachRewind = _state.value.attachRewindAvailable)
        if (plan.mode != EditResendMode.REWIND || !plan.needRewind) {
            setDraft(draftKeyBefore, typed)
            restorePendingAttachments(editPending)
            dropEditDraftsForTarget(draftKeyBefore, targetEntryId)
            _state.update {
                it.copy(editingMessageKey = null, editDraft = null, rewindEditDraft = null, warnBanner = plan.hint, warnLevel = BannerLevel.WARN)
            }
            return
        }
        val id = _state.value.currentId
        if (id == null) {
            setDraft(draftKeyBefore, typed)
            restorePendingAttachments(editPending)
            dropEditDraftsForTarget(draftKeyBefore, targetEntryId)
            _state.update {
                it.copy(
                    editingMessageKey = null,
                    editDraft = null,
                    rewindEditDraft = null,
                    warnBanner = EDIT_RESEND_NO_ENTRY_HINT,
                    warnLevel = BannerLevel.WARN,
                )
            }
            return
        }
        val epoch = hostEpoch
        _state.update {
            it.copy(editingMessageKey = null, editDraft = null, rewindEditDraft = null, statusText = Strings.t("vm.rewinding"), warnBanner = null)
        }
        viewModelScope.launch {
            // D1：提交时仍在生成中 ⇒ 先 abort 当前 run、等至非 streaming/settled 再发 /tree；
            // abort 失败/等超时就把文本放回输入框并诚实提示（不往还在跑的轮次上发 /tree）。
            if (plan.abortFirst && !abortAndAwaitSettled(id)) {
                setDraft(draftKeyBefore, typed)
                restorePendingAttachments(editPending)
                dropEditDraftsForTarget(draftKeyBefore, targetEntryId)
                _state.update {
                    it.copy(
                        statusText = null,
                        warnBanner = Strings.t("rewind.confirmBusy"),
                        warnLevel = BannerLevel.WARN,
                    )
                }
                return@launch
            }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    withTimeoutOrNull(EDIT_REWIND_TIMEOUT_MS) {
                        ensureApi().runNativeCommand(id, editRewindCommand(targetEntryId))
                    }
                }
            }
            val result = res.getOrNull()
            if (result == null) {
                // null = 超时；HubHttpException = 409 busy/unsupported、400 invalid_command_args 或网络错误。
                val err = res.exceptionOrNull()
                val reason = when {
                    err is HubHttpException && err.code == 404 -> EDIT_RESEND_NO_ENTRY_HINT
                    err is HubHttpException -> err.hint ?: err.message
                    !err?.message.isNullOrBlank() -> err.message!!
                    else -> Strings.t("vm.editNoResponse")
                }
                setDraft(draftKeyBefore, typed)
                restorePendingAttachments(editPending)
                dropEditDraftsForTarget(draftKeyBefore, targetEntryId)
                _state.update {
                    it.copy(
                        statusText = null,
                        error = Strings.t("vm.editSendFailed", "reason" to reason),
                    )
                }
                return@launch
            }
            // 等回包期间切了主机/会话：不能把结果落到别的会话上，文本仍回原会话草稿。
            if (epoch != hostEpoch || _state.value.currentId != id) {
                setDraft(draftKeyBefore, typed)
                dropEditDraftsForTarget(draftKeyBefore, targetEntryId)
                return@launch
            }
            // 同会话原地换叶：session id 不变（不 openSession），只重载当前会话历史。
            val refreshed = withContext(Dispatchers.IO) {
                runCatching { ensureApi().historyPage(id, limit = 0) }
            }
            if (epoch != hostEpoch || _state.value.currentId != id) {
                setDraft(draftKeyBefore, typed)
                dropEditDraftsForTarget(draftKeyBefore, targetEntryId)
                return@launch
            }
            refreshed.onSuccess { page ->
                applyHistory(page.raw, hasMore = page.hasMore, fromCache = false)
                saveCache(id, page.raw, page.hasMore, page.total)
            }
            // /tree 已成功：历史刷新失败也不能吞掉编辑后的文本，照常在当前会话发送。
            // N3：先清旧正文键的已发附件索引（新正文的索引由 send 重记；同文本重发带新附件也不受影响）。
            if (oldText != null) forgetSentAttachments(id, listOf(oldText))
            // 编辑保留的附件临时挂到当前草稿键上交给 send 消费，发完把原输入区的附件还原回去。
            val savedPending = _state.value.pendingAttachments()
            _state.update { it.setPendingAttachments(editPending) }
            send(typed)
            _state.update { it.setPendingAttachments(savedPending) }
            // 发送成功：删这条编辑草稿（message-edit / rewind-edit 都清）。
            dropEditDraftsForTarget(draftKeyBefore, targetEntryId)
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
        _state.update { it.copy(activeCwd = path).rekeyAttachments() }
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
            _state.update { it.copy(pathListing = PathListing(error = Strings.t("vm.unknownHome"))) }
            return
        }
        val seq = ++pathListingSeq
        // R6：目录列举结果属于某台主机 —— 世代号进函数时记下，切主机/删主机后旧回包一律丢弃
        // （否则 A 在途的 entries 会落进 B 的 pathListing，联想出 B 上不存在的子目录）。
        val epoch = hostEpoch
        _state.update { it.copy(pathListing = PathListing(dir = dir, loading = true)) }
        // 连打输入框：取消上一个待发的请求，只留最后一次（否则一长串请求排队，候选区一直转圈）。
        pathListingJob?.cancel()
        pathListingJob = viewModelScope.launch {
            delay(PATH_LISTING_DEBOUNCE_MS)
            val result = withContext(Dispatchers.IO) { runCatching { ensureApi().listWorkspace(dir) } }
            // 极少数晚到的响应：seq 变了（又敲了新输入）或换了主机（hostEpoch 变了）都不落盘。
            if (seq != pathListingSeq || epoch != hostEpoch) return@launch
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
                    code == 404 -> Strings.t("vm.dirSuggest.notFound")
                    code == 403 -> Strings.t("vm.dirSuggest.forbidden")
                    code == 401 -> Strings.t("vm.dirSuggest.unauthorized")
                    err is java.io.IOException -> Strings.t("vm.dirSuggest.timeout")
                    else -> Strings.t("vm.dirSuggest.failed")
                }
                _state.update { it.copy(pathListing = PathListing(dir = dir, loading = false, error = reason)) }
            }
        }
    }

    /**
     * 服务端 home 确认后清掉「别台 home」的缓存路径（用户 2026-12-22 反馈：同一主机档案换了机器/用户名后，
     * `/home/xuqianhui/...` 旧路径仍留在联想与工作区里，当前主机 home 是 `/home/xuqianhui1001`）。
     * 只删 `/home/<other>`、`/Users/<other>`、`/root` 这类明确属于另一 home 根的项；`/srv`、`/tmp`、`~/...`
     * 与当前 home 下的路径原样保留（由 server 校验，不误删）。
     */
    private fun pruneForeignHomeCaches(home: String) {
        val oldWorkspaces = prefs.workspaces
        val prunedWorkspaces = pruneForeignHomePaths(oldWorkspaces, home)
        if (prunedWorkspaces != oldWorkspaces) prefs.workspaces = prunedWorkspaces
        val oldRecent = prefs.recentCwds
        val prunedRecent = pruneForeignHomePaths(oldRecent, home)
        if (prunedRecent != oldRecent) prefs.recentCwds = prunedRecent
        val oldKnown = prefs.knownCwds
        val prunedKnown = pruneForeignHomePaths(oldKnown, home)
        if (prunedKnown != oldKnown) prefs.knownCwds = prunedKnown
        val oldPinned = prefs.pinnedWorkspaces
        val prunedPinned = pruneForeignHomePaths(oldPinned, home)
        if (prunedPinned != oldPinned) prefs.pinnedWorkspaces = prunedPinned
        val oldHidden = prefs.hiddenWorkspaces
        val prunedHidden = pruneForeignHomeSet(oldHidden, home)
        if (prunedHidden != oldHidden) prefs.hiddenWorkspaces = prunedHidden
        val oldCollapsed = prefs.collapsedWorkspaces
        val prunedCollapsed = pruneForeignHomeSet(oldCollapsed, home)
        if (prunedCollapsed != oldCollapsed) prefs.collapsedWorkspaces = prunedCollapsed
        val oldGroups = prefs.workspaceGroups
        val prunedGroups = pruneForeignHomeGroups(oldGroups, home)
        if (prunedGroups != oldGroups) prefs.workspaceGroups = prunedGroups
        if (isForeignHomePath(prefs.activeCwd, home)) prefs.activeCwd = ""
        if (isForeignHomePath(prefs.cwd, home)) prefs.cwd = ""
    }

    /** home 优先取服务端给的，否则从已知绝对路径认 `/home/<user>`（猜不到就保持 null）。 */
    private fun refreshHome(serverHome: String? = null) {
        val st0 = _state.value
        val sources = listOf(st0.cwd, st0.activeCwd) + st0.recentCwds +
            st0.workspaces.map { it.path } + st0.sessions.mapNotNull { it.cwd }
        val home = guessHome(sources, serverHome ?: st0.home) ?: return
        if (home != st0.home) {
            pruneForeignHomeCaches(home)
            // home 晚到（服务端 /v1/workspace 或从会话路径猜出）时必须重算工作区：
            // 否则早先按 home=null 生成的 `~/x` 与后来的 `/home/<user>/x` 会同时留在抽屉里（#9 重复）。
            _state.update {
                it.copy(
                    home = home,
                    cwd = prefs.cwd,
                    activeCwd = prefs.activeCwd,
                    recentCwds = prefs.recentCwds,
                    workspaces = mergeWorkspaces(it.sessions, prefs.workspaces, it.serverWorkspaces, home),
                    workspaceGroups = prefs.workspaceGroups,
                    pinnedWorkspaces = prefs.pinnedWorkspaces,
                    hiddenWorkspaces = prefs.hiddenWorkspaces.map(::normalizeCwd).distinct().sorted(),
                    collapsedWorkspaces = prefs.collapsedWorkspaces,
                )
            }
        } else if (serverHome != null) {
            // 同一 home 也可能只是缓存里有别台路径（例如升级/换机后首次连上）：server 明确给了 home 就清一遍。
            pruneForeignHomeCaches(home)
            _state.update {
                it.copy(
                    cwd = prefs.cwd,
                    activeCwd = prefs.activeCwd,
                    recentCwds = prefs.recentCwds,
                    workspaces = mergeWorkspaces(it.sessions, prefs.workspaces, it.serverWorkspaces, home),
                    workspaceGroups = prefs.workspaceGroups,
                    pinnedWorkspaces = prefs.pinnedWorkspaces,
                    hiddenWorkspaces = prefs.hiddenWorkspaces.map(::normalizeCwd).distinct().sorted(),
                    collapsedWorkspaces = prefs.collapsedWorkspaces,
                )
            }
        }
    }

    /* -------------------- 附件按草稿键隔离（ui-r16 R6） -------------------- */

    /** 当前草稿键：草稿与附件共用这一个口径（纯函数见 [draftKeyOf]）；**带激活主机维度**（R6 D6）。 */
    private fun draftKeyOf(st: UiState): String = draftKeyOf(st.activeHostId, st.currentId, st.activeCwd, prefs.cwd)

    /** 当前键的附件。**不要读 [UiState.attachments]**：那是给 Compose 的视图字段，可能落后一拍。 */
    private fun UiState.pendingAttachments(): List<PendingAttachment> =
        attachmentsFor(attachmentsByKey, draftKeyOf(this))

    /** 写当前键的附件，同时刷新 UI 读的那个视图字段。 */
    private fun UiState.setPendingAttachments(next: List<PendingAttachment>): UiState {
        val key = draftKeyOf(this)
        val map = withAttachments(attachmentsByKey, key, next)
        return copy(attachmentsByKey = map, attachments = attachmentsFor(map, key))
    }

    /**
     * 会话被删 ⇒ 它那份附件也删（R6），键与草稿同源（`s:<id>`）。批量删除（多选 / 整个工作区）
     * 共用；正看着其中某个键时视图一起清空。
     */
    private fun UiState.dropAttachmentsOfSessions(ids: Collection<String>): UiState {
        val host = activeHostId
        val map = ids.fold(attachmentsByKey) { acc, id -> dropAttachmentsKey(acc, draftKeyOf(host, id, "", "")) }
        return copy(attachmentsByKey = map, attachments = attachmentsFor(map, draftKeyOf(this)))
    }

    /**
     * 换了 [UiState.currentId] / [UiState.activeCwd] 之后重挂视图：附件表不动，只把 `attachments`
     * 换成新键那一条（A 的附件不会出现在 B）。所有改这两个字段的 `_state.update` 末尾都要调。
     */
    private fun UiState.rekeyAttachments(): UiState =
        copy(attachments = attachmentsFor(attachmentsByKey, draftKeyOf(this)))

    /** 当前会话 / 新会话窗口的草稿键（纯函数见 [draftKeyOf]）。 */
    fun draftKey(): String = draftKeyOf(_state.value)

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

    /* -------------------- 内容编辑草稿（draftEdits：message-edit / rewind-edit） -------------------- */

    private var editDraftSeq: Long = 0L

    /** 草稿记录里只存文档 {name,path}（不落盘图片位图/本地 uri，N3 口径）。 */
    private fun draftEditAttachmentsOf(list: List<MessageAttachment>): List<DraftEditAttachment> =
        list.filter { !it.isImage }
            .map { DraftEditAttachment(name = it.name, path = it.hubPath.orEmpty()) }
            .filter { it.name.isNotBlank() || it.path.isNotBlank() }

    /** 草稿里的文档附件 → 编辑器附件条目（path 空 = 老式 📎 name）。 */
    private fun restoreDraftEditAttachments(list: List<DraftEditAttachment>): List<MessageAttachment> =
        list.map { MessageAttachment(name = it.name, hubPath = it.path.takeIf { p -> p.isNotBlank() }, isImage = false) }

    /** 读一条编辑草稿并定初始文本/附件（fresh/stale-source 预填草稿；其余走原文）。 */
    private fun buildEditDraftUi(
        kind: String,
        targetId: String,
        sourceText: String,
        sourceAttachments: List<MessageAttachment>,
    ): EditDraftUi {
        val key = draftRecordKey(draftKey(), kind, targetId)
        val record = key?.let { _draftEdits.value[it]?.let { raw -> parseDraftEditRecord(raw) } }
        val status = draftStatus(
            record,
            DraftEditSource(exists = true, text = sourceText, onActivePath = true),
            System.currentTimeMillis(),
        )
        if (status.status == "expired" && key != null) dropContentEditDraft(key)
        val useDraft = (status.status == DRAFT_STATUS_FRESH || status.status == DRAFT_STATUS_STALE_SOURCE) && record != null
        val notice = if (status.status == DRAFT_STATUS_FRESH) "draft.restored"
            else if (status.status == DRAFT_STATUS_STALE_SOURCE) "draft.staleSource"
            else null
        return EditDraftUi(
            kind = kind,
            targetId = targetId,
            text = if (useDraft) record!!.text else sourceText,
            attachments = if (useDraft) restoreDraftEditAttachments(record!!.attachments) else sourceAttachments,
            status = status.status,
            sourceHash = draftSourceHash(sourceText),
            notice = notice,
        )
    }

    /** 写当前编辑草稿（UI 每次输入/改附件调用）：内存立即更新，prefs 300ms 去抖。 */
    fun setEditDraftDraft(kind: String, text: String, attachments: List<MessageAttachment>) {
        val st = _state.value
        val current = if (kind == "rewind-edit") st.rewindEditDraft else st.editDraft
        if (current == null || current.kind != kind) return
        val targetId = current.targetId
        if (targetId.isBlank()) return
        if (text.length > DRAFT_EDIT_MAX_TEXT) return
        val key = draftRecordKey(draftKey(), kind, targetId) ?: return
        val sessionId = st.currentId.orEmpty()
        if (sessionId.isEmpty()) return
        // 与 web inline-edit.js persistNow 同口径：正文空白且无附件才删草稿
        if (text.isBlank() && attachments.isEmpty()) {
            dropContentEditDraft(key)
            return
        }
        val record = DraftEditRecord(
            kind = kind,
            sessionId = sessionId,
            targetId = targetId,
            text = text,
            attachments = draftEditAttachmentsOf(attachments),
            sourceHash = current.sourceHash,
            onPathAtSave = true,
            savedAt = System.currentTimeMillis(),
            seq = ++editDraftSeq,
        )
        val payload = encodeDraftEditRecord(record)
        if (payload.isEmpty()) {
            dropContentEditDraft(key)
            return
        }
        val next = LinkedHashMap<String, String>(_draftEdits.value)
        next.remove(key)
        next[key] = payload
        val values = next.entries.toList()
        val capped = LinkedHashMap<String, String>()
        val from = maxOf(0, values.size - DRAFT_EDIT_MAX_ENTRIES)
        for (i in from until values.size) capped[values[i].key] = values[i].value
        _draftEdits.value = capped
        persistDraftEditsSoon()
    }

    private fun dropContentEditDraft(recordKey: String) {
        if (recordKey.isBlank()) return
        val cur = _draftEdits.value
        if (!cur.containsKey(recordKey)) return
        _draftEdits.value = cur - recordKey
        persistDraftEditsSoon()
    }

    private fun dropEditDraft(kind: String, targetId: String) {
        val key = draftRecordKey(draftKey(), kind, targetId) ?: return
        dropContentEditDraft(key)
    }

    /** 发送成功/失败回填后清两本账（message-edit 与 rewind-edit）。 */
    private fun dropEditDraftsForTarget(draftKeyBefore: String, targetId: String) {
        if (targetId.isBlank()) return
        for (kind in listOf("message-edit", "rewind-edit")) {
            val key = draftRecordKey(draftKeyBefore, kind, targetId) ?: continue
            dropContentEditDraft(key)
        }
    }

    private fun persistDraftEditsSoon() {
        draftEditsSaveJob?.cancel()
        draftEditsSaveJob = viewModelScope.launch {
            delay(300)
            prefs.draftEdits = _draftEdits.value
        }
    }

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

    /**
     * 固定 / 取消固定会话（PLAN pin-reorder-r1 P-1）：写回 Prefs 并立刻重排（[UiState.pinnedSessions]
     * 变了抽屉就重算组内顺序）。不动当前打开的对话、不动 SSE。
     */
    fun togglePinSession(id: String) {
        val next = togglePinned(_state.value.pinnedSessions, id)
        prefs.pinnedSessions = next
        _state.update { it.copy(pinnedSessions = next) }
    }

    /**
     * 固定 / 取消固定工作区：写盘用 canonical path（与 [canonicalWorkspacePath] 同口径），
     * 所以重命名/删除工作区后旧固定项只会在抽屉里变成普通项，不会报错。
     */
    fun togglePinWorkspace(path: String) {
        val canonical = canonicalWorkspacePath(path, _state.value.home)
        if (canonical.isBlank()) return
        val next = togglePinned(_state.value.pinnedWorkspaces, canonical)
        prefs.pinnedWorkspaces = next
        _state.update { it.copy(pinnedWorkspaces = next) }
    }

    /**
     * 抽屉工作区排序三档循环切换（ui-r18 T3）：最近活跃 → 客户端交互 → 工作区体积 → 最近活跃。
     * 唯一真源是 prefs，先写盘再回状态（重启 App 保留用户选择）。
     */
    fun cycleWorkspaceSortMode() {
        val next = nextWorkspaceSortMode(_state.value.workspaceSortMode)
        prefs.drawerSortMode = next.id
        _state.update { it.copy(workspaceSortMode = next) }
    }

    // ---------- 工作区自定义分组（workspace-groups-r1，X19）：唯一写入口 = saveWorkspaceGroups ----------

    /** 写回分组（归一化 → prefs → state）：所有分组动作都走这一处。 */
    fun saveWorkspaceGroups(groups: List<WorkspaceGroupEntry>) {
        val next = normalizeWorkspaceGroups(groups)
        prefs.workspaceGroups = next
        _state.update { it.copy(workspaceGroups = next) }
    }

    fun newWorkspaceGroup(name: String) {
        saveWorkspaceGroups(createWorkspaceGroup(_state.value.workspaceGroups, name))
    }

    /**
     * N4（user-todo-20261220-r2 X49）：新建分组并直接把所选目录登记为分组工作区。
     * 逐条 `checkWorkspace` 校验存在且 isDir（任一无效 ⇒ 写 `drawer.groupBadDir` 提示且不建组、不落盘）；
     * 全部通过后写 `prefs.workspaceGroups`（剥旧组/去重/归一）+ 登记 `prefs.workspaces` + 清
     * `prefs.hiddenWorkspaces` 同路径；`onCreated(newGroupId)` 供 UI 切到新组 tab（D-N4-1）。
     * 不切当前会话/草稿（统一口径 §3）。
     */
    fun newWorkspaceGroupWithPaths(name: String, rawPaths: List<String>, onCreated: (String) -> Unit = {}) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val home = _state.value.home
            val picked = cleanGroupPaths(rawPaths.map { canonicalWorkspacePath(it, home) })
            for (path in picked) {
                val obj = withContext(Dispatchers.IO) {
                    runCatching { ensureApi().checkWorkspace(path) }.getOrNull()
                }
                if (obj == null || !obj.optBoolean("exists") || !obj.optBoolean("isDir")) {
                    _state.update { it.copy(error = Strings.t("drawer.groupBadDir", "path" to path)) }
                    return@launch
                }
            }
            val before = _state.value.workspaceGroups
            val next = createWorkspaceGroupWithPaths(before, name, picked)
            val newId = newGroupIdSince(before, next)
            saveWorkspaceGroups(next)
            val savedLocal = localWorkspacesWithAdded(prefs.workspaces, picked)
            prefs.workspaces = savedLocal
            val hidden = prefs.hiddenWorkspaces.map(::normalizeCwd).filterNot { it in picked }.distinct().sorted()
            prefs.hiddenWorkspaces = hidden.toSet()
            _state.update {
                it.copy(
                    workspaces = mergeWorkspaces(it.sessions, savedLocal, it.serverWorkspaces, it.home),
                    hiddenWorkspaces = hidden,
                    error = null,
                )
            }
            if (newId.isNotEmpty()) onCreated(newId)
        }
    }

    fun renameGroup(id: String, name: String) {
        saveWorkspaceGroups(renameWorkspaceGroup(_state.value.workspaceGroups, id, name))
    }

    fun removeGroup(id: String) {
        saveWorkspaceGroups(deleteWorkspaceGroup(_state.value.workspaceGroups, id))
    }

    fun reorderGroup(id: String, delta: Int) {
        saveWorkspaceGroups(moveWorkspaceGroup(_state.value.workspaceGroups, id, delta))
    }

    /** 把工作区移到指定分组（`groupId` 空 = 移出到未分组）；路径先 canonical 化与 pinnedWorkspaces 同口径。 */
    fun assignWorkspaceToGroup(path: String, groupId: String) {
        val canonical = canonicalWorkspacePath(path, _state.value.home)
        if (canonical.isBlank()) return
        saveWorkspaceGroups(moveWorkspaceToGroup(_state.value.workspaceGroups, canonical, groupId))
    }

    /**
     * 批量移动工作区到指定分组（web-group-ux-r2 D9 `moveWorkspacesToGroup` 同源）：
     * 路径先 canonical 化，再走纯函数（幂等/批量剥旧组/去重；`groupId` 空 = 移出）→ `saveWorkspaceGroups` 单入口。
     */
    fun assignWorkspacesToGroup(paths: List<String>, groupId: String) {
        val home = _state.value.home
        val canonical = paths.map { canonicalWorkspacePath(it, home) }.filter { it.isNotBlank() }
        if (canonical.isEmpty()) return
        saveWorkspaceGroups(moveWorkspacesToGroup(_state.value.workspaceGroups, canonical, groupId))
    }

    /**
     * 切换模型（底栏模型按钮）。有会话 = 立即切（服务端 `/model`）；**还没会话** = 记成「待生效」
     * （PLAN r13 C3）：落盘 [Prefs.pendingModel]，下次建会话时随 `POST /v1/sessions` 的 `body.model` 带上，
     * 不再逼用户先硬开一个会话、也不再弹 WARN。
     */
    fun setModel(provider: String, modelId: String) {
        val alias = "$provider/$modelId"
        val id = _state.value.currentId
        if (id == null) {
            prefs.pendingModel = alias
            _state.update {
                it.copy(
                    pendingModel = alias,
                    warnBanner = Strings.t("vm.modelSelected", "alias" to alias),
                    warnLevel = BannerLevel.INFO,
                )
            }
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().setModel(id, provider, modelId) }
            }
            result.onSuccess { switched ->
                prefs.pendingModel = ""
                _state.update {
                    it.copy(
                        sessionModel = switched,
                        pendingModel = "",
                        warnBanner = Strings.t("vm.modelSwitched", "model" to switched),
                        warnLevel = BannerLevel.INFO,
                    )
                }
                refreshThinking(id)
                refreshSessions(force = true)
            }.onFailure { err ->
                _state.update { it.copy(warnBanner = Strings.t("vm.switchFailed", "detail" to err.message), warnLevel = BannerLevel.ERROR) }
            }
        }
    }

    /**
     * 拉某台主机的 `/v1/plugins`（主机已安装 + hub 已加载 + 接入点）；激活主机再补拉模型表。
     * [hostId] 缺省 = 当前激活主机（模型弹层沿用无参调用）。
     */
    fun refreshExtensions(hostId: String = _state.value.activeHostId) {
        if ((hostId.isNotBlank() && prefs.hosts.none { it.id == hostId }) ||
            (hostId == _state.value.activeHostId && !prefs.hasConfig())) {
            // 没有连接参数就不发请求：不静默返回，否则弹层会停在上一次的旧列表上（A4 P0-3）。
            _state.update {
                it.copy(
                    plugins = null,
                    pluginsError = Strings.t("vm.noServerConfig"),
                    pluginsLoading = false,
                    pluginsHostId = hostId.ifBlank { it.pluginsHostId },
                )
            }
            return
        }
        val sameHost = _state.value.pluginsHostId == hostId
        // 每次打开先清空上上次的结果：失败时不能接着显示旧列表（错误优先于旧数据）。
        _state.update {
            it.copy(
                pluginsHostId = hostId,
                pluginsLoading = true,
                plugins = null,
                pluginsError = null,
                // 切主机才清搜索/操作提示；同一台刷新保留安装/删除提示。
                pluginSearchResults = if (sameHost) it.pluginSearchResults else emptyList(),
                pluginSearchLoading = if (sameHost) it.pluginSearchLoading else false,
                pluginSearchError = if (sameHost) it.pluginSearchError else null,
                pluginActionBusy = if (sameHost) it.pluginActionBusy else false,
                pluginActionNotice = if (sameHost) it.pluginActionNotice else null,
                pluginActionError = if (sameHost) it.pluginActionError else null,
            )
        }
        // R6：插件三段信息属于某台主机（已安装插件 / hub 已加载 / 接入点）—— 回包按世代丢弃。
        val epoch = hostEpoch
        val activeHost = hostId == _state.value.activeHostId
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val api = apiFor(hostId)
                    Pair(api.plugins(), if (activeHost) api.models() else emptyList())
                }
            }
            if (epoch != hostEpoch) return@launch
            if (_state.value.pluginsHostId != hostId) return@launch
            result.onSuccess { (info, models) ->
                _state.update {
                    if (it.pluginsHostId != hostId) it else it.copy(
                        plugins = info,
                        pluginsError = null,
                        pluginsLoading = false,
                        // 非激活主机的插件页不能覆盖当前主机的模型表。
                        models = if (hostId == it.activeHostId) models.ifEmpty { it.models } else it.models,
                    )
                }
            }.onFailure { err ->
                _state.update {
                    if (it.pluginsHostId != hostId) it else it.copy(
                        pluginsLoading = false,
                        plugins = null,
                        pluginsError = err.message ?: Strings.t("vm.pluginsLoadFailed"),
                    )
                }
            }
        }
    }

    /** 插件操作/搜索错误 → 本地化文案（403 / 409 / 404 / 400 / 5xx / 网络）。 */
    private fun pluginErrorText(err: Throwable, fallbackKey: String): String {
        val http = err as? HubHttpException
        if (http != null) {
            val key = pluginErrorKey(http.code, http.errorCode)
            if (key != null) return Strings.t(key)
            if (http.code in 500..599) return Strings.t(fallbackKey)
            return http.hint ?: http.message ?: Strings.t(fallbackKey)
        }
        if (err is java.io.IOException) return Strings.t("settings.plugins.errNetwork")
        return err.message ?: Strings.t(fallbackKey)
    }

    /** 在 [hostId] 上搜索插件（`GET /v1/plugins/search?q=`）；结果只落到这台主机的插件页。 */
    fun pluginSearch(hostId: String, query: String) {
        val q = query.trim()
        if (q.isEmpty() || prefs.hosts.none { it.id == hostId }) return
        if (hostId == _state.value.activeHostId && !prefs.hasConfig()) {
            _state.update {
                it.copy(
                    pluginsHostId = hostId,
                    pluginSearchLoading = false,
                    pluginSearchResults = emptyList(),
                    pluginSearchError = Strings.t("vm.noServerConfig"),
                )
            }
            return
        }
        pluginSearchSeq += 1
        val seq = pluginSearchSeq
        val epoch = hostEpoch
        _state.update {
            val same = it.pluginsHostId == hostId
            it.copy(
                pluginsHostId = hostId,
                pluginSearchLoading = true,
                pluginSearchError = null,
                pluginSearchResults = emptyList(),
                pluginActionBusy = if (same) it.pluginActionBusy else false,
                pluginActionNotice = if (same) it.pluginActionNotice else null,
                pluginActionError = if (same) it.pluginActionError else null,
            )
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { apiFor(hostId).pluginSearch(q) } }
            if (epoch != hostEpoch) return@launch
            if (_state.value.pluginsHostId != hostId || seq != pluginSearchSeq) return@launch
            result.onSuccess { results ->
                _state.update {
                    if (it.pluginsHostId != hostId || seq != pluginSearchSeq) it else it.copy(
                        pluginSearchLoading = false,
                        pluginSearchResults = results,
                        pluginSearchError = null,
                    )
                }
            }.onFailure { err ->
                _state.update {
                    if (it.pluginsHostId != hostId || seq != pluginSearchSeq) it else it.copy(
                        pluginSearchLoading = false,
                        pluginSearchResults = emptyList(),
                        pluginSearchError = pluginErrorText(err, "settings.plugins.errSearch"),
                    )
                }
            }
        }
    }

    /** 清掉这台主机的搜索结果与搜索错误（输入框清空时调）。 */
    fun pluginClearSearch(hostId: String) {
        if (_state.value.pluginsHostId != hostId) return
        pluginSearchSeq += 1
        _state.update {
            if (it.pluginsHostId != hostId) it else it.copy(
                pluginSearchResults = emptyList(),
                pluginSearchLoading = false,
                pluginSearchError = null,
            )
        }
    }

    /** 清掉这台主机的插件操作提示/错误（关闭提示时调）。 */
    fun pluginClearActionNotice(hostId: String) {
        if (_state.value.pluginsHostId != hostId) return
        _state.update {
            if (it.pluginsHostId != hostId) it else it.copy(
                pluginActionNotice = null,
                pluginActionError = null,
            )
        }
    }

    /** 在 [hostId] 上安装插件（确认框在 UI 侧）；成功后刷新这台主机的 `/v1/plugins`。 */
    fun pluginInstall(hostId: String, source: String) = runPluginAction(hostId, source, install = true)

    /** 在 [hostId] 上删除插件（确认框在 UI 侧）；成功后刷新这台主机的 `/v1/plugins`。 */
    fun pluginRemove(hostId: String, source: String) = runPluginAction(hostId, source, install = false)

    /** 安装/删除共用的单飞动作：hostEpoch + pluginsHostId + 请求序号三重防串台。 */
    private fun runPluginAction(hostId: String, source: String, install: Boolean) {
        val src = source.trim()
        if (src.isEmpty() || prefs.hosts.none { it.id == hostId }) return
        if (hostId == _state.value.activeHostId && !prefs.hasConfig()) {
            _state.update {
                it.copy(
                    pluginsHostId = hostId,
                    pluginActionBusy = false,
                    pluginActionNotice = null,
                    pluginActionError = Strings.t("vm.noServerConfig"),
                )
            }
            return
        }
        if (_state.value.pluginActionBusy && _state.value.pluginsHostId == hostId) return
        pluginActionSeq += 1
        val seq = pluginActionSeq
        val epoch = hostEpoch
        val fallbackKey = if (install) "settings.plugins.errInstall" else "settings.plugins.errRemove"
        _state.update {
            val same = it.pluginsHostId == hostId
            it.copy(
                pluginsHostId = hostId,
                pluginActionBusy = true,
                pluginActionNotice = null,
                pluginActionError = null,
                pluginSearchResults = if (same) it.pluginSearchResults else emptyList(),
                pluginSearchLoading = if (same) it.pluginSearchLoading else false,
                pluginSearchError = if (same) it.pluginSearchError else null,
            )
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val api = apiFor(hostId)
                    if (install) api.pluginInstall(src) else api.pluginRemove(src)
                }
            }
            if (epoch != hostEpoch) return@launch
            if (_state.value.pluginsHostId != hostId || seq != pluginActionSeq) return@launch
            result.onSuccess {
                _state.update {
                    if (it.pluginsHostId != hostId || seq != pluginActionSeq) it else it.copy(
                        pluginActionBusy = false,
                        pluginActionError = null,
                        pluginActionNotice = Strings.t(
                            if (install) "settings.plugins.actionInstalled" else "settings.plugins.actionRemoved",
                            "source" to src,
                        ),
                    )
                }
                refreshExtensions(hostId)
            }.onFailure { err ->
                _state.update {
                    if (it.pluginsHostId != hostId || seq != pluginActionSeq) it else it.copy(
                        pluginActionBusy = false,
                        pluginActionError = pluginErrorText(err, fallbackKey),
                    )
                }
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
                _state.update { it.copy(error = Strings.t("vm.cannotValidateDir")) }
                return@launch
            }
            if (!obj.optBoolean("exists") || !obj.optBoolean("isDir")) {
                _state.update { it.copy(error = Strings.t("vm.dirNotFound", "path" to obj.optString("path"))) }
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
                ).rekeyAttachments()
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
            ).rekeyAttachments()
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
            ).rekeyAttachments()
        }
    }

    /**
     * 工作区「标记为不活跃 / 取消不活跃标记」（PLAN mobile-ux-r1 契约 A）。
     *
     * 标记 = `POST /v1/workspaces/inactive {inactive:true}`（服务端停掉该工作区 live 会话、不删文件）；
     * 若 `activeCwd` 属于该工作区 ⇒ 回落别的目录并走 [newChat] 回新对话界面；最后强制刷新工作区 + 会话。
     * 取消 = `POST ... {inactive:false}` 后刷新。失败只提示，不改本地状态。
     */
    fun setWorkspaceInactive(rawPath: String, inactive: Boolean) {
        val st = _state.value
        val target = canonicalWorkspacePath(rawPath, st.home).ifBlank { rawPath.trim() }
        if (target.isBlank()) return
        if (!prefs.hasConfig()) {
            warn(Strings.t("vm.noServerConfig"))
            return
        }
        val epoch = hostEpoch
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ensureApi().setWorkspaceInactive(target, inactive) }
            }
            if (epoch != hostEpoch) return@launch
            result.onFailure { err ->
                _state.update {
                    it.copy(
                        warnBanner = (if (inactive) Strings.t("vm.markInactiveFailedPrefix") else Strings.t("vm.unmarkInactiveFailedPrefix")) +
                            (err.message ?: Strings.t("error.client.unknown")),
                        warnLevel = BannerLevel.ERROR,
                    )
                }
                return@launch
            }
            if (inactive) {
                val cur = _state.value
                if (canonicalWorkspacePath(cur.activeCwd, cur.home) == target) {
                    val fallback = inactiveCwdFallback(prefs.cwd, cur.workspaces, target, cur.home)
                    prefs.activeCwd = fallback
                    _state.update { it.copy(activeCwd = fallback) }
                    newChat(fallback)
                }
            }
            refreshServerWorkspaces(force = true)
            refreshSessions(force = true)
            warn(if (inactive) Strings.t("vm.markedInactive") else Strings.t("vm.unmarkedInactive"))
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

    private fun mergeWorkspaces(
        sessions: List<SessionItem>,
        saved: List<String>,
        server: List<ServerWorkspace> = _state.value.serverWorkspaces,
        home: String? = _state.value.home,
        // 复核 P2-2（dispatch-r11 H1）：`_state.value.serverWorkspacesSupported` 在本函数被调用的那一拍还是**旧值**
        // （`it.copy(supported = 新, workspaces = mergeWorkspaces(...))` 的参数先求值）⇒ 必须由调用方把新值传进来。
        supported: Boolean = _state.value.serverWorkspacesSupported,
    ): List<Workspace> {
        // 分页后首页只有 50 条会话：历史上见过的 cwd 也算候选，否则老工作区会从侧边栏消失；
        // 排序与隐藏过滤都在纯函数里（F3：组内最新会话全局降序，新 cwd 自然前移）。
        // 服务端汇总（PLAN workspace-search-r1 §2.2）再多给两类候选：手机从没打开过但在主机上活跃的
        // 工作区，以及它们真实的最后使用时间（决定抽屉里「最近 / 7 天 / 30 天」三段）。
        val ordered = orderWorkspaces(
            sessions = sessions,
            saved = saved,
            knownCwds = prefs.knownCwds,
            active = _state.value.activeCwd,
            hidden = prefs.hiddenWorkspaces,
            serverCwds = server.map { it.path },
            serverLastUsed = server.associate { it.path to it.lastUsedMs },
            home = home,
            serverWorkspacesSupported = supported,
        )
        // 契约 A：inactive 只信服务端 `/v1/workspaces`（旧服务端缺字段 ⇒ 空集 ⇒ 全 false）。
        val inactive = inactiveWorkspacePaths(server, home)
        // 只增字段：服务端说目录已不存在（exists=false）的工作区标到 Workspace 上（旧服务端缺字段 = true）。
        val missing = server.filter { !it.exists }
            .map { canonicalWorkspacePath(it.path, home).ifBlank { it.path } }
            .toSet()
        if (inactive.isEmpty() && missing.isEmpty()) return ordered
        return ordered.map { ws ->
            val path = canonicalWorkspacePath(ws.path, home)
            val nextInactive = if (path in inactive) true else ws.inactive
            val nextExists = if (path in missing) false else ws.exists
            if (nextInactive == ws.inactive && nextExists == ws.exists) ws else ws.copy(inactive = nextInactive, exists = nextExists)
        }
    }

    /* ------------------------- 侧边栏会话多选 ------------------------- */

    /** 长按会话行：进入选择模式并选中该会话。 */
    fun startSessionSelection(id: String) {
        _state.update { s ->
            val next = if (id.isBlank()) s.selectedSessionIds else s.selectedSessionIds + id
            s.copy(sessionSelection = next.isNotEmpty(), selectedSessionIds = next)
        }
        // 多选后可能全选/导出，需要一个不缺的列表
        loadAllSessions()
    }

    /** 工作区菜单「导出并分享此工作区」：先补拉全量再回捞该工作区的会话 id。 */
    fun startWorkspaceExport(path: String) {
        viewModelScope.launch {
            if (!_state.value.sessionsFull) fetchAllSessions()
            val ids = _state.value.sessions.filter { (it.cwd ?: "") == path }.map { it.id }
            if (ids.isEmpty()) {
                warn(Strings.t("vm.workspaceNoSessions"))
                return@launch
            }
            selectAllSessions(ids)
        }
    }

    /** 工作区菜单「分享」（B-19 action-id `share`）：选中该工作区全部会话并直接出分享预览。 */
    fun shareWorkspace(path: String) {
        viewModelScope.launch {
            if (!_state.value.sessionsFull) fetchAllSessions()
            val ids = _state.value.sessions.filter { (it.cwd ?: "") == path }.map { it.id }
            if (ids.isEmpty()) {
                warn(Strings.t("vm.workspaceNoSessions"))
                return@launch
            }
            selectAllSessions(ids)
            shareSelectedSessions()
        }
    }

    fun toggleSessionSelection(id: String) {
        _state.update { s ->
            val next = toggledSelection(id, s.selectedSessionIds)
            s.copy(
                sessionSelection = sessionSelectionAfterToggle(s.sessionSelection, next),
                selectedSessionIds = next,
            )
        }
    }

    fun selectAllSessions(ids: List<String>) {
        _state.update { s ->
            val next = selectAllTargets(ids)
            s.copy(sessionSelection = next.isNotEmpty(), selectedSessionIds = next)
        }
    }

    fun cancelSessionSelection() {
        _state.update { it.copy(sessionSelection = false, selectedSessionIds = emptySet()) }
    }

    fun deleteSelectedSessions() {
        val ids = _state.value.selectedSessionIds
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                ids.filter { id -> runCatching { ensureApi().delete(id) }.isSuccess }
            }
            _state.update { it.dropAttachmentsOfSessions(deleted) }
            if (deleted.isNotEmpty()) queuedAttachments = queuedAttachments - deleted.toSet()
            val cur = _state.value.currentId
            if (cur != null && ids.contains(cur)) newChat()
            _state.update { it.copy(sessionSelection = false, selectedSessionIds = emptySet()) }
            refreshSessions(force = true)
        }
    }

    /**
     * 整个工作区删除（mobile-r14 #4）：**删会话 + 移入口，不碰磁盘目录/文件**。
     *
     * 先补拉全量会话（分页只拿了首页）；按 canonical path 找出该工作区的所有会话逐个删
     * （404/409 不中断，最后一次性汇报）；再清 prefs 里的四个来源（保存项 / knownCwds /
     * hiddenWorkspaces / recentCwds），当前会话被删则回新对话，最后强制刷一次列表。
     */
    fun deleteWorkspace(path: String) {
        val home = _state.value.home
        val target = canonicalWorkspacePath(path, home)
        if (target.isBlank()) return
        viewModelScope.launch {
            if (!_state.value.sessionsFull) fetchAllSessions()
            val ids = workspaceSessionIds(_state.value.sessions, target, home)
            val failed = ArrayList<String>()
            withContext(Dispatchers.IO) {
                ids.forEach { id ->
                    runCatching { ensureApi().delete(id) }
                        .onFailure { failed += id }
                }
            }
            val plan = workspaceDeletePlan(
                path = target,
                home = home,
                saved = prefs.workspaces,
                knownCwds = prefs.knownCwds,
                hidden = prefs.hiddenWorkspaces,
                recent = prefs.recentCwds,
            )
            prefs.workspaces = plan.workspaces
            prefs.knownCwds = plan.knownCwds
            prefs.hiddenWorkspaces = plan.hidden
            prefs.recentCwds = plan.recent
            val leavesActive = canonicalWorkspacePath(prefs.activeCwd, home) == target
            if (leavesActive) {
                // 兜底顺序：默认 cwd → 剩下最新用过的那个工作区 → 空（让用户自己选）。
                // 只退回 prefs.cwd 会在它为空时把用户留在「还没有工作目录」的死状态里。
                prefs.activeCwd = prefs.cwd.ifBlank {
                    mergeWorkspaces(_state.value.sessions, prefs.workspaces).firstOrNull()?.path.orEmpty()
                }
            }
            val cur = _state.value.currentId
            queuedAttachments = queuedAttachments - (ids - failed.toSet()).toSet()
            _state.update {
                it.copy(
                    workspaces = mergeWorkspaces(it.sessions, prefs.workspaces),
                    hiddenWorkspaces = prefs.hiddenWorkspaces.map(::normalizeCwd).distinct().sorted(),
                    recentCwds = prefs.recentCwds,
                    activeCwd = prefs.activeCwd,
                    expandedWorkspace = null,
                ).dropAttachmentsOfSessions(ids - failed.toSet())
            }
            if (cur != null && ids.contains(cur)) newChat()
            refreshSessions(force = true)
            val okCount = ids.size - failed.size
            warn(
                if (failed.isEmpty()) Strings.t("vm.sessionsDeletedAll", "n" to okCount)
                else Strings.t("vm.sessionsDeletedPartial", "ok" to okCount, "failed" to failed.size)
            )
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
            warn(Strings.t("vm.noSessionSelected"))
            return
        }
        val picked = _state.value.sessions.filter { it.id in ids }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val apiNow = ensureApi()
                    val sb = StringBuilder(Strings.t("vm.share.sessionExportTitle"))
                    picked.forEach { s ->
                        sb.append("## ").append(s.title).append("\n")
                        sb.append(Strings.t("vm.share.fieldWorkspace")).append(s.cwd.orEmpty().ifBlank { Strings.t("vm.share.unrecorded") }).append("\n")
                        sb.append(Strings.t("vm.share.fieldSessionId")).append(s.id).append("\n")
                        sb.append(Strings.t("vm.share.fieldUpdated")).append(s.updatedAt.orEmpty().ifBlank { Strings.t("vm.share.unrecorded") }).append("\n\n")
                        val hist = runCatching { apiNow.history(s.id, limit = 40) }
                        val msgs = hist.getOrNull()
                        if (msgs == null) {
                            val why = hist.exceptionOrNull()?.message ?: Strings.t("error.client.unknown")
                            sb.append(Strings.t("vm.share.readFailed")).append(why).append("）\n\n")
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
                warn(Strings.t("vm.shareFailed", "detail" to (err.message ?: Strings.t("error.client.unknown"))))
            }
        }
    }

    /** 轮次级分享：按原顺序输出选中轮，保留 markdown 原文。 */
    fun shareSelectedTurns() {
        val keys = _state.value.selectedTurnKeys
        if (keys.isEmpty()) {
            warn(Strings.t("vm.noTurnSelected"))
            return
        }
        publishTurnShare(keys)
    }

    /** 单轮分享（消息长按菜单「分享此轮」）：不改多选态，直接生成预览。 */
    fun shareTurn(turnKey: Long) = publishTurnShare(setOf(turnKey))

    private fun publishTurnShare(keys: Set<Long>) {
        val st = _state.value
        val title = st.currentTitle.ifBlank { Strings.t("vm.share.sessionFallbackTitle") }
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
                warn(Strings.t("vm.shareFailed", "detail" to (err.message ?: Strings.t("error.client.unknown"))))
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
        stopGlobalSse()
        flushJob?.cancel()
        stopLeaseLoop()
        ttsEngine?.shutdown()
        super.onCleared()
    }

    private fun JSONObject.stringOrNull(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }

    /** 缺失/`null` ⇒ null（不用 0 冒充：`turnIndex:0` 是合法值）。 */
    private fun JSONObject.intOrNull(name: String): Int? =
        if (isNull(name)) null else optInt(name)

    /** 从一帧 JSON 抽 [LiveFrame] 的身份与载荷（纯 reducer 的入口，见 `LiveFramePlan.kt`）。 */
    private fun liveFrameOf(
        e: JSONObject,
        type: LiveFrameType,
        text: String = "",
        thinking: String = "",
        delta: String = "",
        streaming: Boolean = true,
    ): LiveFrame = LiveFrame(
        type = type,
        turnIndex = e.intOrNull("turnIndex"),
        messageIndex = e.intOrNull("messageIndex"),
        entryId = e.stringOrNull("entryId"),
        text = text,
        delta = delta,
        thinking = thinking,
        stopReason = e.stringOrNull("stopReason"),
        errorMessage = e.stringOrNull("errorMessage"),
        streaming = streaming,
    )

    /**
     * `text_end` / `thinking_end`：把整块正文（或思考）**覆盖**到目标 assistant 上（不是 append）。
     *
     * 目标由 [planLiveFrame] 按身份键找（P1：不再无条件写「最后一条 assistant」）；草稿是流式气泡的
     * 显示真源，end 事件带来的全文也要同步进去，否则气泡会回退到增量前的样子。
     */
    private fun applyTextEnd(e: JSONObject, thinking: Boolean) {
        val text = e.optString("text")
        val frame = liveFrameOf(
            e,
            if (thinking) LiveFrameType.ThinkingEnd else LiveFrameType.TextEnd,
            text = text,
        )
        _state.update { s ->
            val plan = planLiveFrame(s.messages, frame, nextKey = { nextKey.incrementAndGet() })
            if (plan.messages === s.messages) s else s.copy(messages = plan.messages)
        }
        if (text.isNotBlank()) {
            _draft.update { d ->
                d?.copy(
                    text = if (thinking) d.text else text,
                    reasoning = if (thinking) text else d.reasoning,
                )
            }
        }
    }

    /**
     * 旧服务端降级对账（R9，对齐 web `actions.js#reconcileLiveEntryIds`）：
     * 拉**最新一页** history（`limit=HISTORY_PAGE`，不是全量）→ [planLiveUserEntryIds] 把 entryId 配回
     * live 且仍无 id 的 user 行。有 id / 没 live 无 id 行的会话零请求（[needsLiveUserEntryIds]）；
     * 失败静默 0（保留「缺 entryId ⇒ 诚实提示」的降级，不编造锚点，也不动队列/附件）。
     */
    private suspend fun reconcileLiveUserEntryIds(): Int {
        val id = _state.value.currentId ?: return 0
        if (!needsLiveUserEntryIds(_state.value.messages)) return 0
        val epoch = hostEpoch
        val page = withContext(Dispatchers.IO) {
            runCatching { ensureApi().historyPage(id, limit = HISTORY_PAGE) }
        }.getOrNull() ?: return 0
        if (epoch != hostEpoch || _state.value.currentId != id) return 0
        var filled = 0
        _state.update { cur ->
            if (cur.currentId != id) return@update cur
            val next = planLiveUserEntryIds(cur.messages, page.messages)
            if (next === cur.messages) return@update cur
            filled = next.indices.count { i -> next[i].entryId != cur.messages[i].entryId }
            cur.copy(messages = next)
        }
        return filled
    }

    /**
     * D1（2026-12-22 父会话裁定）：流式中回退/编辑先 `POST /abort`，再等至非 streaming（SSE `settled`
     * 或本地已收尾）。返回 false = abort 请求失败（且仍在流式）/ 等不到 settled / 中途切了主机或会话 ——
     * 调用方必须给诚实提示，绝不能继续发 `/tree`。
     */
    private suspend fun abortAndAwaitSettled(id: String): Boolean {
        val epoch = hostEpoch
        val res = withContext(Dispatchers.IO) { runCatching { ensureApi().abort(id) } }
        // abort 请求失败但已经不在流式（settled 帧先到）⇒ 还是可以继续
        if (res.isFailure && _state.value.streaming) return false
        val deadline = System.currentTimeMillis() + REWIND_ABORT_SETTLE_TIMEOUT_MS
        while (_state.value.streaming) {
            if (epoch != hostEpoch || _state.value.currentId != id) return false
            if (System.currentTimeMillis() >= deadline) return false
            delay(REWIND_ABORT_POLL_MS)
        }
        return epoch == hostEpoch && _state.value.currentId == id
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
        /** [UiState.recentlyAdded] 的条数上限（只用于展示，超出的最旧条目丢掉）。 */
        const val RECENTLY_ADDED_MAX = 20
        /** `/v1/workspaces` 节流：它要全盘扫一遍会话，不能跟着 5 s 的会话刷新一起打。 */
        const val WORKSPACES_THROTTLE_MS = 60_000L
        /** 打开 inactive 工作区会话前自动复活 POST 的最长等待（失败/超时不阻断打开）。 */
        const val REVIVE_INACTIVE_TIMEOUT_MS = 2_000L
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
        /** 「编辑并发送」的回滚本地兜底：超时就把文本放回草稿，不把编辑器永远挂着。 */
        const val EDIT_REWIND_TIMEOUT_MS = 30_000L
        /** 「回退到任意点位」`/tree` 的本地兜底：超时给明确失败提示，不把状态栏永远挂着。 */
        const val REWIND_TIMEOUT_MS = 30_000L
        /** D1：流式中回退/编辑先 abort，等 settled 的上限与轮询间隔（超时就诚实提示，不假称已停）。 */
        const val REWIND_ABORT_SETTLE_TIMEOUT_MS = 10_000L
        const val REWIND_ABORT_POLL_MS = 50L
    }
}

/** 「编辑并发送」不能做时的提示：无 entryId 的老会话 / 非 user 行。 */
internal val EDIT_RESEND_NO_ENTRY_HINT: String get() = Strings.t("vm.editResendNoEntryHint")

/**
 * 「分叉」拿不到可信锚点时的提示（PLAN `fork-anchor-r1` §1：`userIndex` 只在历史完整时可信）。
 *
 * 为什么要拒绝而不是照旧发一个下标：截断历史里数出来的下标不是全局下标，服务端会据此取到
 * **会话第一条** user 消息 ⇒ 用户看到的是一次「成功但落点错」的分叉（比报错更坏）。
 */
internal val FORK_ANCHOR_TRUNCATED_HINT: String get() = Strings.t("vm.forkAnchorTruncatedHint")
internal val FORK_ANCHOR_MISSING_HINT: String get() = Strings.t("vm.forkAnchorMissingHint")

/**
 * r11 F1「编辑并发送」的两种去向（hub-rewind-tree-r1 起改为同会话原地换叶）：
 * [REWIND] = 可以编辑（`/tree <entryId>` 回到这条提问前再重发）；[NOT_SUPPORTED] = 只能给提示。
 * 流式中不再归为第三种「禁用」（D1/R9）：由 [EditResendPlan.abortFirst] 标识先 abort 再继续。
 */
internal enum class EditResendMode { REWIND, NOT_SUPPORTED }

/**
 * [needRewind] = 这条编辑还没回滚过（false = 已经在目标叶上，直接发送）；[hint] 只在不能编辑时给；
 * [abortFirst]（D1/R9）= 点击/提交时会话还在流式，先 abort 当前 run、等 settled 再开编辑器/发 `/tree`；
 * `attachRewind=true` 时不标 `abortFirst`（`/tree` 由 owner handler 自己 abort+waitIdle）。
 */
internal data class EditResendPlan(
    val mode: EditResendMode,
    val needRewind: Boolean,
    val hint: String? = null,
    val abortFirst: Boolean = false,
)

/**
 * 长按菜单/内联编辑器能不能走「`/tree <entryId>` 同会话换叶再发送」：只对 user 消息且带 entryId 成立。
 * 流式中（D1）不再死拒：带 entryId 的 user 行给 REWIND + `abortFirst=true`（客户端先 abort 等 settled）；
 * 桌面 owner attach 且 relay rewind 可用时 `attachRewind=true` ⇒ `abortFirst=false`（跳过前置 abort）；
 * 老会话的 live 消息没有 entryId，只能提示。
 */
internal fun editResendPlan(
    role: String?,
    entryId: String?,
    streaming: Boolean,
    rewound: Boolean,
    attachRewind: Boolean = false,
): EditResendPlan {
    if (role != "user" || entryId.isNullOrBlank()) {
        return EditResendPlan(EditResendMode.NOT_SUPPORTED, needRewind = false, hint = EDIT_RESEND_NO_ENTRY_HINT)
    }
    return EditResendPlan(
        EditResendMode.REWIND,
        needRewind = !rewound,
        abortFirst = streaming && !rewound && !attachRewind,
    )
}

/**
 * 「编辑并发送」发给 hub 的同会话换叶命令（hub-rewind-tree-r1 §5.4 零协议变更：复用既有
 * `POST /v1/sessions/:id/command` 的 builtin `/tree <entryId>`；不用 `/fork`，不换 session id）。
 */
internal fun editRewindCommand(entryId: String): String = "/tree ${entryId.trim()}"

private data class ConnectData(
    val sessions: List<SessionItem>,
    val sessionsTotal: Int,
    val sessionsTruncated: Boolean,
    val models: List<ModelInfo>,
    val thinking: ThinkingInfo?,
    /** `/v1/health` 的 `version`（「关于」段显示服务端版本）；旧服务端可能没有。 */
    val serverVersion: String? = null,
    /**
     * `/v1/health` 的 `protocolVersion`（契约 `negotiation.field`；旧服务端缺字段 = 本机版本）。
     * 高于本机 [ProtocolGenerated.VERSION] ⇒ 对面契约比 App 新，给一条可操作的升级提示。
     */
    val protocolVersion: Int? = null,
    /** `/v1/health.capabilities`（E7 能力协商；缺字段/旧服务端 ⇒ supported=false + 空集）。 */
    val capabilities: Set<String> = emptySet(),
    val capabilitiesKnown: Boolean = false,
    /** `/v1/workspaces` 的聚合结果（旧服务端 404 ⇒ 空表，UI 退化为只靠本地线索）。 */
    val serverWorkspaces: List<ServerWorkspace> = emptyList(),
    /** 本机 `/v1/workspaces` 是否真回了 200（反向校验的可信证据面守卫，见 [reverseWorkspaceCheck]）。 */
    val serverWorkspacesSupported: Boolean = false,
    /** B-23 首运引导：`/v1/reach`（失败/旧服务端为 null，不阻断连接）。 */
    val reach: ReachInfo? = null,
)

fun workspaceName(path: String): String {
    val clean = path.trimEnd('/')
    if (clean.isEmpty()) return Strings.t("vm.workspaceOther")
    return clean.substringAfterLast('/').ifBlank { clean }
}

/**
 * 侧边栏工作区排序（PLAN ui-r10 F3，纯函数，`WorkspaceOrderTest` 覆盖）。
 *
 * 候选 = 用户保存的工作区 ∪ 主机侧见过的 cwd（`knownCwds`/本页会话的 cwd）∪ [active]
 * ∪ 服务端汇总的 cwd（[serverCwds]：手机没打开过、但主机上活跃的工作区）。
 * 全部按「组内最新会话的 updatedMs」全局降序（没有本地会话时取服务端 [serverLastUsed]；
 * 两者都没有记 0，[sortedByDescending] 稳定排序所以同新鲜度的组保持候选顺序：已保存的在前）。
 * [hidden] 是用户显式隐藏，任何来源都不再出现。
 *
 * 每行的 [Workspace.lastUsedMs] 就是这个已解析的时间：抽屉拿它分「最近 / 7 天 / 30 天」，
 * 都不用再猜（未知保持 0 ⇒ 归 RECENT）。
 *
 * [serverWorkspacesSupported] = 本机 `/v1/workspaces` 真回过 200：只有它为真时才对弱证据做
 * 「本机归属确认」（[reverseWorkspaceCheck]，dispatch-r11 H1）；默认 false = 不裁，
 * 老服务端 404 / 离线 / 刷新失败一律退回旧行为（宁可多显示，不可误删）。
 */
internal fun orderWorkspaces(
    sessions: List<SessionItem>,
    saved: List<String>,
    knownCwds: List<String>,
    active: String,
    hidden: Set<String>,
    serverCwds: List<String> = emptyList(),
    serverLastUsed: Map<String, Long> = emptyMap(),
    home: String? = null,
    serverWorkspacesSupported: Boolean = false,
): List<Workspace> {
    // 归一化后再比：`/w`、`/w/`、`/w/./` 是同一个工作区（F-1）；
    // mobile-r14 #9 再把 `~/w` 用 home 展开（canonical）——否则同一目录会出现两行。
    fun canon(raw: String?): String {
        val path = canonicalWorkspacePath(raw, home)
        // 别台 home 的旧缓存（换机器/用户名变化后残留）不进入工作区候选；refreshHome 也会从 prefs 清掉。
        return if (isForeignHomePath(path, home)) "" else path
    }
    // hidden 也走两步：F-1 归一化（normalizeCwd）+ `~` 展开（canonical），与其它来源同口径。
    val hiddenNorm = hidden.map(::normalizeCwd).toSet().map { canonicalWorkspacePath(it, home) }.toSet()
    val savedNorm = saved.map(::canon).filter { it.isNotBlank() }
    val knownNorm = knownCwds.map(::canon).filter { it.isNotBlank() }
    val serverNorm = serverCwds.map(::canon).filter { it.isNotBlank() }
    val activeNorm = canon(active)
    val sessionCwds = sessions.mapNotNull { s -> canon(s.cwd).takeIf { it.isNotBlank() } }
    val serverUsed = HashMap<String, Long>()
    serverLastUsed.forEach { (raw, ms) ->
        val path = canon(raw)
        if (path.isBlank() || ms <= 0L) return@forEach
        val prev = serverUsed[path]
        if (prev == null || ms > prev) serverUsed[path] = ms
    }
    val latest = HashMap<String, Long>()
    fun note(path: String, ms: Long) {
        if (path.isBlank()) return
        val prev = latest[path]
        if (prev == null || ms > prev) latest[path] = ms
    }
    sessions.forEach { s ->
        val cwd = canon(s.cwd).takeIf { it.isNotBlank() } ?: return@forEach
        note(cwd, s.updatedMs)
    }
    knownNorm.forEach { note(it, 0L) }
    note(activeNorm, 0L)
    fun lastUsed(path: String): Long {
        // 本地有会话就用会话时间；只有服务端知道时（手机没打开过）才用服务端的 lastUsedAt。
        val local = latest[path] ?: 0L
        return if (local > 0L) local else serverUsed[path] ?: 0L
    }
    val custom = savedNorm.toSet()
    val candidates = reverseWorkspaceCheck(
        candidates = (savedNorm + knownNorm + sessionCwds + serverNorm + listOf(activeNorm))
            .filter { it.isNotBlank() }
            .distinct()
            .filterNot { it in hiddenNorm },
        custom = custom,
        sessionCwds = sessionCwds.toSet(),
        serverCwds = serverNorm.toSet(),
        activeCwd = activeNorm,
        serverWorkspacesSupported = serverWorkspacesSupported,
    )
    // 先取一次 lastUsed 再排（drawer-jank-r1 H1：selector 预取，避免比较阶段反复查表）。
    return candidates.map { it to lastUsed(it) }
        .sortedByDescending { it.second }
        .map { (path, ms) -> Workspace(path, workspaceName(path), path in custom, ms) }
}

/**
 * 工作区里的会话 id（mobile-r14 #4，纯函数，单测 `WorkspaceDeleteTest`）：
 * 两侧都过 [canonicalWorkspacePath]，`~/work` 与 `/home/me/work` 算同一组；空 path 不命中任何会话。
 */
internal fun workspaceSessionIds(sessions: List<SessionItem>, path: String, home: String?): List<String> {
    val target = canonicalWorkspacePath(path, home)
    if (target.isBlank()) return emptyList()
    return sessions.filter { canonicalWorkspacePath(it.cwd, home) == target }.map { it.id }
}

/**
 * 删除工作区后 prefs 四个来源的清理结果（mobile-r14 #4，纯函数）。
 * 只移**入口**（保存项 / 见过的 cwd / 隐藏项 / 最近使用），不删磁盘目录/文件 —— 列表里的
 * 旧字符串原样保留，命中的那几条按 canonical 比对后移除。
 */
internal data class WorkspaceDeletePlan(
    val workspaces: List<String>,
    val knownCwds: List<String>,
    val hidden: Set<String>,
    val recent: List<String>,
)

internal fun workspaceDeletePlan(
    path: String,
    home: String?,
    saved: List<String>,
    knownCwds: List<String>,
    hidden: Set<String>,
    recent: List<String>,
): WorkspaceDeletePlan {
    val target = canonicalWorkspacePath(path, home)
    if (target.isBlank()) return WorkspaceDeletePlan(saved, knownCwds, hidden, recent)
    fun keep(list: List<String>) = list.filterNot { canonicalWorkspacePath(it, home) == target }
    return WorkspaceDeletePlan(
        workspaces = keep(saved),
        knownCwds = keep(knownCwds),
        hidden = hidden.filterNot { canonicalWorkspacePath(it, home) == target }.toSet(),
        recent = keep(recent),
    )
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
 * `key` 见 [processGroupKey]（LazyColumn 稳定 key）；`active` = 这段还在长（流式中且是列表尾部）。
 * 只影响展示：messages 本身一条不丢，分叉/分享/选择仍按原消息走。
 */
internal data class ProcessGroup(
    /** LazyColumn 稳定 key（[processGroupKey]）：**负数命名空间**，与 `DisplayItem.Single` 的正数消息 key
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
 * 过程组的 LazyColumn 稳定 key（PLAN r5 §0.2 / AUDIT S1'「组 key 不稳定是唯一结构性跳源」）。
 *
 * 组身份 = 「哪一轮 + 轮内第几段」，两者都**不随内容增减而变**：
 * - 旧口径 `key = -pending.first().key`（组内首条消息 key）：更早一页并进当前组时首条换成更旧的那条
 *   ⇒ key 变 ⇒ 行被销毁重建、`AnimatedVisibility` 重新展开、高度突变（「退一整轮」的根因之一）；
 * - 「组内最新一条」同样不行：同一轮里再接一条工具/思考就又换 key（流式期间每来一条都换）。
 *
 * 编码：`-((turnKey shl 10) or 轮内序号)`——低价 10 bit 给轮内序号（同一轮最多 1024 段，远超实际），
 * 高位保持轮与轮之间不相交；负数命名空间保证与消息 key 不撞。
 */internal fun processGroupKey(turnKey: Long, ordinalInTurn: Int): Long =
    -((turnKey shl 10) or (ordinalInTurn.toLong() and 0x3FF))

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
    // 轮内第几段过程组（PLAN r5 §0.2 的稳定 key）：同一轮可以有多个组，光靠 turnKey 会撞 key。
    var turnOrdinal = 0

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
                key = processGroupKey(turnKey, turnOrdinal),
                messages = pending.toList(),
                toolCount = pending.count { it.role == "tool" },
                reasoningCount = pending.count { it.reasoning.isNotBlank() },
                active = streaming && pending.last().key == lastKey,
                turnKey = turnKey,
            )
        )
        turnOrdinal++
        pending.clear()
    }

    messages.forEach { msg ->
        if (msg.role == "user") {
            // 先把上一轮的过程组收尾（用**上一轮**的 turnKey），再开新轮：顺序反了组会拿到下一轮的轮 key。
            flush()
            turnKey = msg.key
            turnOrdinal = 0
        }
        when {
            // 工具调用 / 工具输出：折叠进当前「过程」组
            msg.role == "tool" || msg.role == "toolResult" -> pending += msg
            // R5：终态问题（error/aborted/length）的空正文 assistant 独立成条，不折进过程组（否则终止条被折叠隐藏）
            msg.role == "assistant" && msg.text.isBlank() && hasTerminationNotice(msg) -> {
                flush()
                out += DisplayItem.Single(msg)
            }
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
    // r12 U-3：「正在写」占位。尾条还是 user、且这一轮还在跑（模型还没吐第一个 token）时，
    // 界面上原本什么都没有 —— 顶栏写着「思考中…」，气泡区一片空白，看着像卡死
    // （用户 2026-12-11 16:32 截图；同一段链路的口径分析见 R-FIRSTTURN-STREAM.md）。
    // 补一条空 assistant（渲染成点点点）；真 assistant_start 一到就把这条替掉。
    if (streaming && messages.lastOrNull()?.role == "user") {
        out += DisplayItem.Single(
            ChatMessage(key = PENDING_ASSISTANT_KEY, role = "assistant", streaming = true),
        )
    }
    return out
}

/**
 * 尾条 user 的「正在写」占位条目的 key（[buildDisplayItems] 用）。
 * 与 [processGroupKey] 的负数命名空间错开：那个是 `-((turnKey shl 10) or ordinal)`，这里取最小值，永不撞车。
 */
internal const val PENDING_ASSISTANT_KEY = Long.MIN_VALUE

/**
 * 过程组标题（纯函数，跨端 X7 对齐，与 web 逐字相同）：
 * `过程 · 思考 ${reasoningCount} 轮、调用工具 ${toolCount} 次`（缺省/0 也显式写 0）。
 * 旧口径「过程 · 思考 + N 个工具」「过程 · 已折叠」「过程 · 思考中…」「过程 · 运行 bash…」已废。
 */
internal fun processLabel(group: ProcessGroup): String =
    Strings.t("vm.processGroupTitle", "reasoning" to group.reasoningCount, "tools" to group.toolCount)

/**
 * 消息终止/错误收尾提示文案（R5；纯函数，单测 `ProcessGroupTest` / `StringsTest`）。
 * 与 web `model-blocks.js#terminationNotice` 同口径：`aborted` / `error` / `length`，
 * `errorMessage` 原文逐字保留不截断；正常 stop/旧数据 ⇒ null（不打扰）。
 */
internal fun terminationNoticeText(message: ChatMessage): String? {
    val detail = message.errorMessage?.trim().orEmpty()
    val stop = message.stopReason.orEmpty()
    return when {
        stop == "aborted" ->
            if (detail.isNotEmpty()) Strings.t("ui.terminationAborted", "message" to detail)
            else Strings.t("ui.terminationAbortedNoMessage")
        stop == "length" || stop == "max_tokens" ->
            if (detail.isNotEmpty()) Strings.t("ui.terminationLengthDetail", "message" to detail)
            else Strings.t("ui.terminationLength")
        stop == "error" || detail.isNotEmpty() ->
            if (detail.isNotEmpty()) Strings.t("ui.terminationError", "message" to detail)
            else Strings.t("ui.terminationErrorNoMessage")
        else -> null
    }
}

/** 终止条是否该用错误色（error/length/仅 errorMessage）；aborted 用次要色。 */
internal fun terminationNoticeIsError(message: ChatMessage): Boolean {
    val stop = message.stopReason.orEmpty()
    return stop == "error" || stop == "length" || stop == "max_tokens" ||
        (!message.errorMessage.isNullOrBlank() && stop != "aborted")
}

/**
 * 组头文案（纯函数，单测 `DisplayKeyTest`）。
 *
 * 运行中/定稿、折叠/展开**同一计数文案**：[userCollapsed] 与 [ProcessGroup.active] 只影响
 * 箭头/展开态/转圈，不影响文案；计数随流式新块实时增长。
 */
@Suppress("UNUSED_PARAMETER")
internal fun processHeaderLabel(group: ProcessGroup, userCollapsed: Boolean): String = processLabel(group)

/** 运行中标题（保留签名给既有调用方）：与定稿/折叠态同一计数文案，不再有 `思考中…`/`运行 bash…`。 */
internal fun processRunningLabel(group: ProcessGroup): String = processLabel(group)

/**
 * 流式草稿覆盖后的过程组（实时计数，单测 `ProcessGroupTest`）。
 *
 * 合批期间思考增量只写 `_draft`（[StreamDraft]），messages 里的 streaming 占位要等
 * `thinking_end` / `assistant_message` 才落 reasoning；组头若只数 messages，思考块流式进行中
 * 会少 1 轮（卡在「思考 0 轮」直到块结束）。这里按草稿实时补上这一轮：`draft.key` 必须正好是
 * 组内那条 streaming assistant 且 messages 里还没落 reasoning（定稿后不重复计）。
 */
internal fun liveProcessGroup(group: ProcessGroup, draft: StreamDraft?): ProcessGroup {
    if (draft == null || draft.reasoning.isBlank()) return group
    val live = group.messages.lastOrNull { it.role == "assistant" && it.streaming && it.key == draft.key }
        ?: return group
    if (live.reasoning.isNotBlank()) return group
    return group.copy(reasoningCount = group.reasoningCount + 1)
}

/** 把分享正文写成 `cacheDir/share/pi-hub-<yyyyMMdd-HHmmss>.md`（FileProvider 已覆盖 share/）。 */
internal fun writeShareMarkdown(cacheDir: File, text: String): File {
    val dir = File(cacheDir, "share").apply { mkdirs() }
    val stamp = java.time.LocalDateTime.now()
        .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
    return File(dir, "pi-hub-$stamp.md").apply { writeText(text) }
}

/* ------------------------- SSE 重连常量与判据（契约 decouple-r2 C-CONN §5） ------------------------- */

/**
 * 重连退避：第 n 次连续失败等 `min(RECONNECT_BASE_MS × 2^(n-1), RECONNECT_MAX_MS)`
 * （序列 2/4/8/10/10s）。收到 data `live`（连接恢复）后计数归零；连续 [SSE_MAX_FAILS] 次报错收口。
 */
internal const val RECONNECT_BASE_MS = 2_000L
internal const val RECONNECT_MAX_MS = 10_000L
/** 连续失败上限：沿用旧口径（≈1 分钟）收口并提示「切走再回来会重试」。 */
internal const val SSE_MAX_FAILS = 20

/**
 * 一次流结束后那发 `GET /v1/sessions/:id/state` 的上限（PLAN dispatch-r7 §2.2）。
 * 只影响这一次读数：超时 = 读数不可信 ⇒ 保留现状（现有退避），**不**重试、**不**轮询。
 * 沿用主客户端的 callTimeout 最长等 60 s 会把「会话没在跑」的文案拖到一分钟之后，所以单独卡 5 s。
 */
internal const val STREAM_END_PROBE_TIMEOUT_MS = 5_000L

/** 第 [fails] 次连续失败后的等待毫秒（fails 从 1 起；封顶 [RECONNECT_MAX_MS]，2 的幂不溢出）。 */
internal fun sseBackoffMs(fails: Int): Long {
    val shift = (fails - 1).coerceIn(0, 16)
    return minOf(RECONNECT_MAX_MS, RECONNECT_BASE_MS shl shift)
}

/**
 * 是否停止重连（契约 C-CONN §5）：401/403/404 = 凭据或会话真没了，退避重连没有意义。
 * 其他 4xx（如 409 锁冲突）与网络异常都是暂时的，照旧退避重试。
 */
internal fun shouldGiveUp(code: Int?): Boolean {
    if (code == 401 || code == 403 || code == 404) return true
    return false
}

/**
 * 一帧 `session_live` / `live_sessions`（原始 JSON 文本 [raw]）应用到 [UiState]（纯函数，
 * dispatch-r13 A-LIVE 从 [onLiveStatusFrame] 抽出）：抽屉 `sessions` 行 + 设置页「活跃会话」
 * 清单（[reduceLiveRows]）+ `liveCount` 一并重算。
 *
 * 为什么单独抽出来：org.json 在 JVM 单测里是桩，喂原始文本才能断言「**没有当前会话 / 没有
 * per-session SSE** 时收到全局帧依旧更新活跃清单与组头数据源」（全局流与 per-session SSE 共用）。
 * 未知帧 / 缺 id ⇒ 返回同一实例（幂等，不产生无意义的状态发射）。
 */
internal fun applyLiveStatusFrameToState(st: UiState, raw: String): UiState {
    val frame = parseLiveStatusFrame(raw) ?: return st
    val nextSessions = applyLiveFrameToSessions(st.sessions, frame)
    val aset = st.activeSettings
    val patchActive = aset.hostId == st.activeHostId && (aset.settings != null || frame is LiveStatusFrame.Snapshot)
    val nextLive = if (patchActive) reduceLiveRows(aset.liveSessions, frame) else aset.liveSessions
    val settings = aset.settings
    val nextSettings = if (patchActive && settings != null) settings.copy(liveCount = nextLive.size) else settings
    val nextActive = if (patchActive) aset.copy(liveSessions = nextLive, settings = nextSettings) else aset
    // 最近活跃：只有绿色正式汇报出现/更新才改变 recentReport；工具调用/流式中间帧只改行状态。
    val nextRecent = commitRecentReports(st.recentReport, nextSessions, st.readAt, st.home, st.currentId).state
    if (nextSessions === st.sessions && nextActive === aset && nextRecent == st.recentReport) return st
    return st.copy(sessions = nextSessions, activeSettings = nextActive, recentReport = nextRecent)
}
