package dev.pi.hub

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * [token] 是实际发出的 Bearer（设备令牌优先，见 [Prefs.config]）。
 * 简化后（PLAN auth-simple §1.5）客户端**只**带 `Authorization: Bearer <token>`，不再签名。
 */
data class HubConfig(
    val baseUrl: String,
    val token: String,
    val cwd: String,
    val deviceId: String = "",
    val deviceToken: String = "",
    /**
     * 该主机的 TLS 证书指纹（PLAN tls-pinning-r1 §2）：配对响应里的 `AB:CD:…` 原样存，空 = 不 pin
     * （http 主机 / 公网反代的域名证书）。转换与「要不要 pin」都只走 [TlsPin]，见 [tlsPinSpecFor]。
     *
     * 自签主机靠 [TlsTrust] 的「指纹即信任」通过 TLS（[buildTrustManager]），`CertificatePinner` 只是
     * 链通过后的第二道钉子 —— 自签证书在链校验阶段就被拒，光挂 pinner 连不上（tls-pinning-r3）。
     */
    val tlsFingerprint: String = "",
)

data class SessionItem(
    val id: String,
    val name: String?,
    val preview: String?,
    val cwd: String?,
    val model: String?,
    val updatedAt: String?,
    val createdAt: String?,
    val live: Boolean,
    val status: String?,
    /**
     * 服务端给这一行的收尾状态（PLAN ui-r11 §2 S）：`running` / `done` / `aborted` / `error`。
     * 老服务端没有这个字段 ⇒ null（按 done 处理，抽屉上不显示红点）。
     */
    val lastStatus: String? = null,
    /**
     * 会话行上的血缘聚合（PLAN r6-compat §3.1）：父子关系 + 来源（hub/pi）+ 交接 goal/kind。
     * 老服务端没有这个键 ⇒ null（抽屉上不画徽标、面包屑退化成只有标题）。
     */
    val lineage: SessionLineage? = null,
    /**
     * 会话级不活跃标记（dispatch-r12 §1.1）：`true` = 用户主动回收槽位 / 标记不活跃。
     * 旧服务端没有这个字段 ⇒ false（不隐藏、不误判）。
     */
    val inactive: Boolean = false,
    /**
     * 细粒度判活状态（dispatch-r12 §1.2，只增字段）：`active` / `parked` / `inactive`。
     * 旧服务端没有这个字段 ⇒ null（退回 `parked` 布尔旧口径，客户端不假造状态）。
     */
    val liveness: String? = null,
    /**
     * pi-auto 联动「待唤醒」（dispatch-r12 §1.2b）：服务端只增布尔；旧服务端给的是旧口径
     * （可能把干活中的会话也标 true），客户端显示时仍以 active 优先（见 [effectiveLiveness]）。
     */
    val parked: Boolean = false,
    /** live 行 / `session_live` 帧的流式位（旧服务端缺字段 ⇒ false）。 */
    val isStreaming: Boolean = false,
    /** live 行 / `session_live` 帧的压缩位（旧服务端缺字段 ⇒ false）。 */
    val isCompacting: Boolean = false,
    /**
     * 会话头里的工作区目录是否仍真实存在（只增字段；`false` = 已移动/已删除的旧工作区）。
     * 旧服务端缺字段 ⇒ `true`（不滤旧行为）。抽屉搜索/分组据此不把旧工作区会话当命中。
     */
    val cwdExists: Boolean = true,
) {
    /**
     * 列表标题回退链 `name → preview → 新会话`（PLAN ui-r10 F2）：没命名的会话显示首条用户发言
     * （服务端把首条用户消息放进 `preview`），绝不暴露裸 id；只取首行、去空白、超 40 字省略。
     */
    val title: String
        get() = sequenceOf(name, preview)
            .mapNotNull { raw -> raw?.lineSequence()?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() } }
            .firstOrNull()
            ?.let { if (it.length > 40) it.take(40) + "…" else it }
            ?: Strings.t("session.untitled")

    /**
     * `updatedAt` 的毫秒值：**每实例只解析一次**（drawer-jank-r1 H1）。
     * 旧实现是 getter（每次访问都 `Instant.parse` + `runCatching`），一次列表排序会解析 O(n log n) 次，
     * 全落在主线程 composition 里。`by lazy` 不是主构造参数 ⇒ 不进 data class 的 equals/hashCode/copy。
     */
    val updatedMs: Long by lazy(LazyThreadSafetyMode.NONE) {
        runCatching { Instant.parse(updatedAt).toEpochMilli() }.getOrDefault(0L)
    }
}

data class UsageInfo(
    val input: Long = 0,
    val output: Long = 0,
    val cacheRead: Long = 0,
    val cacheWrite: Long = 0,
    val reasoning: Long = 0,
    val totalTokens: Long = 0,
    val costUsd: Double = 0.0,
) {
    val cacheHitRate: Double
        get() {
            val denom = input + cacheRead + cacheWrite
            return if (denom <= 0) 0.0 else cacheRead.toDouble() / denom
        }
}

data class ModelCost(
    val input: Double = 0.0,
    val output: Double = 0.0,
    val cacheRead: Double = 0.0,
    val cacheWrite: Double = 0.0,
)

data class ModelInfo(
    val provider: String,
    val id: String,
    val name: String,
    val contextWindow: Long?,
    val reasoning: Boolean,
    val input: List<String>,
    val cost: ModelCost?,
)

data class ThinkingInfo(val level: String, val levels: List<String>, val model: String?)

/**
 * 一条**已发出**的用户附件的客户端元数据（mobile-r13 #3：发完不能只剩文字）。
 *
 * 放在 Api.kt 而不是 Attachments.kt：它只被 [ChatMessage] 持有、跟消息一起走 [SessionCache]，
 * 不碰 Android 的 Uri/Picker（Attachments.kt 的 `PendingAttachment` 是发送前的候选，带 Uri）。
 *
 * [uri] 用字符串存（`content://` 的 `toString()`）：要能写进缓存 JSON，进程重启后也不持有对象。
 * 相册来源通常拿不到持久授权 ⇒ 读不到时 UI 退化成 chip，不崩。
 * [hubPath] 是服务端 `UPLOAD_DIR` 下的绝对路径：文档来自 `composePrompt` 上传 / `[附件]` 尾注，
 * 内联图片来自协议 additive `attachments[]`（服务端把内联图片材料化后回传，attachment-cross-client-visibility-r1）。
 */
data class MessageAttachment(
    val name: String,
    val uri: String? = null,
    val isImage: Boolean = false,
    val size: Long = 0L,
    val hubPath: String? = null,
)

data class ChatMessage(
    val key: Long,
    val role: String, // user | assistant | tool | toolResult | error
    val text: String = "",
    val reasoning: String = "",
    val entryId: String? = null,
    val usage: UsageInfo? = null,
    val model: String? = null,
    val provider: String? = null,
    val durationMs: Long? = null,
    val toolId: String? = null,
    val toolName: String? = null,
    /** 工具参数段文本（`{"command":"ls"}` 归一成命令本体），展开时展示；空 = 历史没给参数。 */
    val toolArgs: String? = null,
    /** `toolResult.isError`：失败的工具卡标题染危险色（r9 P1-2）。 */
    val isError: Boolean = false,
    val toolDone: Boolean = false,
    val expanded: Boolean = false,
    val streaming: Boolean = false,
    /** 重连补状态帧里的 `elapsedMs`：工具已运行时长（前端只展示，不自己累加）。 */
    val elapsedMs: Long? = null,
    /** 这条 user 消息带出去的附件（mobile-r13 #3）：气泡里画缩略图/chip，历史重载后仍在。 */
    val attachments: List<MessageAttachment> = emptyList(),
    /**
     * 本机刚发出、还在等 `user_message` 回显确认的乐观气泡（attach-echo-r1 §3）。
     * 只有 [ViewModel.send] 追加的那条是 true；历史/刷新进来的、桌面写者回显出来的都是 false。
     */
    val pending: Boolean = false,
    /** 消息时刻（ms）：乐观气泡记本机发送时刻，被回显确认时换成服务端 `ts`；0 = 未知。 */
    val sentAtMs: Long = 0L,
    /**
     * 这条 user 行来自本机**实时流**（乐观气泡 / SSE `user_message` 追加），不是历史加载来的。
     * R9 旧服务端降级对账（[planLiveUserEntryIds]）只给 live 行补锚点，历史行不动（不伪造）。
     */
    val live: Boolean = false,
    /**
     * 服务端给的消息身份（`pi-session.mjs` / `attached-session.mjs` / `sessions-index.mjs` 同一把 key：
     * `turnIndex` 按 user 记录推进、`messageIndex` 按 assistant 记录推进）。实时帧与历史同一口径，
     * [planLiveFrame] 据此认出「同一段正文」而不重复建 item（Null = 老服务端没给/不编造）。
     */
    val turnIndex: Int? = null,
    val messageIndex: Int? = null,
    /** 服务端停止原因（`stopReason`: aborted/error/length/stop…）；null = 旧服务端/未知。 */
    val stopReason: String? = null,
    /** 上游错误原文（`errorMessage` additive）：原样展示不截断；null = 无/旧服务端。 */
    val errorMessage: String? = null,
)

data class Workspace(
    val path: String,
    val name: String,
    val custom: Boolean = false,
    /**
     * 该工作区最后一次使用时刻（毫秒）；0 = 未知。
     * 本地有会话时取组内最新会话，否则取 [ServerWorkspace.lastUsedMs]；抽屉按它分「最近 / 7 天 / 30 天」三段。
     */
    val lastUsedMs: Long = 0L,
    /** 服务端 `/v1/workspaces` 的 `inactive`（PLAN mobile-ux-r1 契约 A）；旧服务端缺字段 = false。 */
    val inactive: Boolean = false,
    /** 服务端 `/v1/workspaces` 的 `exists`（只增；false = 目录已不存在/已移动）；旧服务端缺字段 = true。 */
    val exists: Boolean = true,
)

/**
 * `GET /v1/workspaces` 的一行（PLAN workspace-search-r1 §2.1）：服务端按归一化 cwd 聚合的会话统计。
 * 它是「客户端没交互过、但服务端活跃的工作区」进抽屉与新建候选的唯一来源。
 */
data class ServerWorkspace(
    val path: String,
    val name: String,
    val sessions: Int,
    val live: Int,
    val lastUsedMs: Long,
    /** 用户主动标记的「不活跃」（PLAN mobile-ux-r1 契约 A）；旧服务端缺字段 = false。 */
    val inactive: Boolean = false,
    /** 服务端 `/v1/workspaces` 的 `exists`（只增；false = 目录已不存在/已移动）；旧服务端缺字段 = true。 */
    val exists: Boolean = true,
)

/** `POST /v1/workspaces/inactive` 的返回（契约 A）：`ok/path/inactive/stopped/failed`。 */
data class WorkspaceInactiveResult(
    val ok: Boolean,
    val path: String = "",
    val inactive: Boolean = false,
    val stopped: Int = 0,
    val failed: Int = 0,
)

/**
 * `/v1/workspaces` 的一次返回（dispatch-r11 H1）。[supported] 区分「这台主机真回了 200」与
 * 「老服务端 404」——后者的空表与「主机上真没有工作区」长得一样，拿它当裁剪依据会误删用户的工作区。
 */
data class WorkspacesPage(val workspaces: List<ServerWorkspace>, val supported: Boolean)

/** `/v1/workspace?path=<dir>&list=1` 的一级条目（PLAN mobile-r6 §5：`name` 不带路径）。 */
data class PathEntry(val name: String, val isDir: Boolean)

/**
 * 路径输入框联想状态。[dir] 是最近一次列举的目录；[unsupported] = 主机没给 `entries`
 * （老服务端）、404 或超时 ⇒ UI 退化为本地候选并标「（未开启主机目录联想）」。
 */
data class PathListing(
    val dir: String = "",
    val entries: List<PathEntry> = emptyList(),
    val loading: Boolean = false,
    /** 老服务端：响应里没有 `entries` 字段 ⇒ 候选区标「（未开启主机目录联想）」。 */
    val unsupported: Boolean = false,
    /** 具体失败原因（404/403/401/超时…）⇒ 退化为本地候选并把原因写在候选区，不假装成功。 */
    val error: String? = null,
)

/** `GET /v1/sessions/:id/stats` 的 `contextUsage`：percent 是 0–100。 */
data class ContextUsage(val tokens: Long, val contextWindow: Long, val percent: Double)

data class RemoteStats(
    val userMessages: Int = 0,
    val assistantMessages: Int = 0,
    val toolCalls: Int = 0,
    val totalMessages: Int = 0,
    val tokens: UsageInfo? = null,
    val costUsd: Double = 0.0,
    val contextUsage: ContextUsage? = null,
    /** 回合级速率（`A1-c`）：服务端没给（老 hub）就是 null，UI 不显示也不报错。 */
    val tokensPerSecond: Double? = null,
    /** 缓存命中率 0..1（`A1-c`）：服务端分母为 0 或老 hub 时为 null。 */
    val cacheHitRate: Double? = null,
)

/** `/v1/commands` 的候选命令；skill 的 name 自带 `skill:` 前缀。 */
data class SlashCommand(
    val name: String,
    val description: String?,
    val source: String,
    /** `builtin` 命令的别名（服务端 `BUILTIN_COMMANDS.aliases`）；老服务端为空。 */
    val aliases: List<String> = emptyList(),
    /** `false` = 只能在 pi 终端执行（候选不列，直接输入时显示 [hint]）。 */
    val supported: Boolean = true,
    val hint: String? = null,
    val usage: String? = null,
    /** 扩展命令的子命令表（`/v1/commands` 只增字段 `subcommands`；老服务端/缺字段/非数组 ⇒ null）。 */
    val subcommands: List<SlashSubcommand>? = null,
)

/** `/v1/commands` 的 `subcommands[]` 项：`value` 必填，`description` 可为空。 */
data class SlashSubcommand(val value: String, val description: String = "")

/** `/v1/sessions/:id/command` 的返回（native-slash-r1）：只带客户端用得到的字段。 */
data class NativeCommandResult(
    val command: String,
    val message: String? = null,
    /** `/copy` 的最后一条回答文本（客户端写进剪贴板）。 */
    val text: String? = null,
    /** `/session` 的统计（复用用量弹窗）。 */
    val stats: RemoteStats? = null,
    /** `/fork`、`/clone` 的新会话（客户端直接打开）。 */
    val session: SessionItem? = null,
    /** `/export` 生成的 HTML 路径（走现有下载链路）。 */
    val path: String? = null,
    val size: Long = 0L,
    /** `/model` 回显的模型别名。 */
    val model: String? = null,
    /** `/name` 回显的会话名。 */
    val name: String? = null,
    /** `/thinking` 回显的档位。 */
    val level: String? = null,
    /** `/clear` 清掉的排队消息条数。 */
    val removed: Int = 0,
)

/**
 * 队列快照（`queue` 事件 / `/queue/…` 回包 / `GET /queue`）：
 * [items] 为契约只增字段（queue-reorder-r1）；旧服务端没有 ⇒ null（UI 隐藏排序/切 kind 控件）。
 * [version] 同样只增（旧帧 versionKnown=false ⇒ 不参与版本合并）。
 */
data class QueueSnapshot(
    val steering: List<String>,
    val followUp: List<String>,
    val items: List<QueueItem>? = null,
    val version: Int = 0,
    val versionKnown: Boolean = false,
    val known: Boolean = true,
) {
    val texts: List<String> get() = (steering + followUp).filter { it.isNotBlank() }
}

/**
 * `queue` 事件 / `/queue/…` 回包 / `GET /v1/sessions/:id/queue` 的统一解析（queue-reorder-r1 Stage 3）：
 * `items` 存在（哪怕空数组）才算新服务端帧；缺省/为 null ⇒ `items = null`（旧帧降级）。
 */
internal fun queueSnapshotOf(obj: JSONObject): QueueSnapshot {
    fun strings(key: String): List<String> {
        val arr = obj.optJSONArray(key) ?: return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { out += it }
        return out
    }
    fun nonNullString(o: JSONObject, key: String): String? =
        if (!o.has(key) || o.isNull(key)) null else o.optString(key).takeIf { it.isNotBlank() }
    val itemsArr = if (obj.has("items") && !obj.isNull("items")) obj.optJSONArray("items") else null
    val items = itemsArr?.let { arr ->
        val out = ArrayList<QueueItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val kind = o.optString("kind")
            if (kind != QUEUE_KIND_STEERING && kind != QUEUE_KIND_FOLLOW_UP) continue
            val tagObj = if (o.has("sourceTag") && !o.isNull("sourceTag")) o.optJSONObject("sourceTag") else null
            val tag = tagObj?.let { QueueSourceTag(it.optString("source"), nonNullString(it, "kind")) }
            out += QueueItem(
                id = nonNullString(o, "id"),
                kind = kind,
                index = if (o.has("index") && !o.isNull("index")) o.optInt("index", 0) else 0,
                text = if (o.has("text") && !o.isNull("text")) o.optString("text") else "",
                source = nonNullString(o, "source") ?: QUEUE_SOURCE_UNKNOWN,
                sourceTag = tag,
                locked = o.optBoolean("locked", false),
            )
        }
        out
    }
    val versionKnown = obj.has("version") && !obj.isNull("version")
    return QueueSnapshot(
        steering = strings("steering"),
        followUp = strings("followUp"),
        items = items,
        version = if (versionKnown) obj.optInt("version", 0) else 0,
        versionKnown = versionKnown,
        known = obj.optBoolean("known", true),
    )
}

data class ExportResult(val path: String, val size: Long)

data class LeaseState(val live: Boolean, val status: String?)

/** `GET /v1/sessions/:id/state` 的读数（PLAN dispatch-r7 §2.2）：`live=false` = 会话文件在、进程没跑。 */
data class SessionState(val live: Boolean)

/**
 * `GET /v1/sessions/:id/state` 的索引字段投影（会话行 ⋮「复制会话索引信息」用）：
 * 只读同一份 `state` 快照（不 spawn）；`sessionFile` 是服务端主机上的绝对路径（live 未落盘可为 null）。
 */
data class SessionIndexState(
    val live: Boolean,
    val sessionFile: String? = null,
    val cwd: String? = null,
    val name: String? = null,
    val firstUserText: String? = null,
    val model: SessionIndexModel? = null,
    val lastActivity: String? = null,
)

/**
 * `GET/POST /v1/settings` 的解析结果（dispatch-r12 U2 活跃数量控制通道）：
 * `settings.maxLive` 是落盘值（null = 没显式写，回落生效值），`effective` 是真正生效的上限与来源。
 * 旧服务端没有 `/v1/settings`（404）⇒ 调用方降级隐藏，不崩。
 */
data class HubSettings(
    val maxLive: Int? = null,
    val effectiveValue: Int? = null,
    val effectiveSource: String? = null,
    /** 服务端允许的取值范围（缺字段按 1..32 兜底，与 settings.mjs 常量一致）。 */
    val minMaxLive: Int = 1,
    val maxMaxLive: Int = 32,
    val liveCount: Int = 0,
    val liveCap: Int? = null,
    val file: String? = null,
    val fileError: String? = null,
)

/** `POST /v1/sessions/:id/inactive` 的返回（dispatch-r12 §1.1）：`{ok,id,inactive,stopped}`。 */
data class SessionInactiveResult(
    val ok: Boolean,
    val id: String = "",
    val inactive: Boolean = false,
    val stopped: Int = 0,
)

/** `GET /v1/extensions`：本实例真正加载的扩展。 */
data class HubExtension(val path: String, val ok: Boolean, val error: String?) {
    val name: String
        get() = path.substringAfterLast('/').ifBlank { path }
}

data class ExtensionsInfo(
    val extensions: List<HubExtension>,
    val extras: List<String>,
    val source: String,
)

data class ClientIntegrationPoint(val id: String, val name: String, val source: String)

/**
 * `POST /v1/pair/claim` 的返回（PLAN auth-simple §1.2）：服务端只存 token 的 sha256，不回显 token。
 * [tlsFingerprint] = 该主机的证书指纹（PLAN tls-pinning-r1 §2），**仅 TLS 开启时**才有，明文主机是 null。
 */
data class PairClaimResult(
    val deviceId: String,
    val deviceName: String?,
    val tlsFingerprint: String? = null,
)

/** `GET /v1/devices` 的一行（主令牌才能看； revoked 后签名一律 401）。 */
data class HubDevice(
    val id: String,
    val name: String,
    val platform: String?,
    val createdAt: String?,
    val lastSeenAt: String?,
    val revoked: Boolean,
    val fingerprintShort: String?,
)

/**
 * `/v1/update` 里的一段版本说明（PLAN update-settings-r1 §2.1）：`items` 是纯文本 bullet，
 * 与 `src/changelog.mjs` 解析 `CHANGELOG.md` 的口径一致。字段可缺（旧服务端不返回）。
 */
data class ReleaseNotes(
    val version: String,
    val date: String? = null,
    val title: String? = null,
    val items: List<String> = emptyList(),
)

/**
 * `/v1/update` 的单端版本信息（PLAN mobile-r4 C4）：字段全可空，旧服务端可能给不全。
 * 更新内容三件（§2.1，全部 additive）：
 * - [currentNotes] = 服务端**本机 CHANGELOG** 里当前版本那段；
 * - [newer] = 更新可用时，比 current 新的那几段（新 → 旧）；
 * - [notes] = 客户端（android）版本的 release body 解析，null = 没取到。
 */
data class UpdateChannel(
    val current: String?,
    val latest: String?,
    val url: String?,
    val currentNotes: ReleaseNotes? = null,
    val newer: List<ReleaseNotes> = emptyList(),
    val notes: ReleaseNotes? = null,
)

/**
 * `GET /v1/update`：hub 是客户端唯一的更新源（手机不直连 GitHub）。
 * 上游失败时服务端仍回 200 + [error]，所以 [error] 非空时要按「无法确认」展示，而不是当成最新版。
 */
data class UpdateInfo(
    val checkedAt: String? = null,
    val source: String? = null,
    val error: String? = null,
    val server: UpdateChannel = UpdateChannel(null, null, null),
    val android: UpdateChannel = UpdateChannel(null, null, null),
)

/**
 * `GET /v1/reach` 的一条候选（服务端 `src/reach.mjs` 的 `candidates`）：
 * [mode] = loopback / usb / lan / tailscale / funnel；[usable] = 现在真能连；
 * [hint] 是「现在不通就先做这一步」的具体命令（给设置页直接展示）。
 */
data class ReachCandidate(
    val mode: String,
    val label: String,
    val url: String,
    val usable: Boolean,
    val hint: String,
    /** 不可用原因码：`loopback_only|no_tailscale|no_public_entry|usb_adb_required`；旧服务端 = null。 */
    val reason: String? = null,
    /** 要修的是哪一环：`listen|tailscale|adb|funnel`；旧服务端 = null。 */
    val requires: String? = null,
    /** 可直接复制的修复命令（`pi-hub install --host 0.0.0.0`）；null = 无需动作。 */
    val action: String? = null,
    /** 候选来源：`listen|interface|public`。 */
    val source: String? = null,
)

/**
 * `/v1/reach` 的 `listen`：服务端**实际**监听在哪（PLAN update-settings-r1 §2.2）。
 * 只监听回环时，局域网候选一定不可用 —— 设置页要能直接说清这件事 + 给出修复命令。
 */
data class ListenState(
    val host: String? = null,
    val port: Int? = null,
    val loopbackOnly: Boolean = false,
    val wildcard: Boolean = false,
)

/**
 * `GET /v1/reach`：这台 hub 现在能从哪些地址连上（服务端按难度排序）。
 * [firstRun] = 服务端还没配对过任何设备（客户端据此决定要不要引导用户去配对）。
 */
data class ReachInfo(
    val port: Int? = null,
    val host: String? = null,
    val listeningLoopbackOnly: Boolean = false,
    /** 服务端给的一句「现在该怎么连」（只监听回环时是 USB/Tailscale 两条路）。 */
    val nextStep: String? = null,
    val firstRun: Boolean = false,
    val listen: ListenState? = null,
    val candidates: List<ReachCandidate> = emptyList(),
)

/**
 * `/v1/admin/…`（PLAN update-settings-r1 §2.3）：服务端运维面的只读状态。
 * 所有字段都可缺：旧服务端根本没有这些路由（404 ⇒ [HubHttpException]），调用方降级成「升级 hub」。
 */
data class LiveSessionInfo(
    val id: String,
    val title: String? = null,
    val streaming: Boolean = false,
    /** 只增（重启控制台）：首条用户内容摘要 / 工作区 / 子进程 pid / 判活状态。 */
    val preview: String? = null,
    val cwd: String? = null,
    val pid: Long? = null,
    val liveness: String? = null,
    val inactive: Boolean = false,
    val meaningful: Boolean = true,
    /** 能否在重启后被重建（旧服务端缺字段 ⇒ 默认 true，对齐旧行为）。 */
    val resumeEligible: Boolean = true,
    /** 不能重建的原因：no_cwd / no_session_file / empty / inactive。 */
    val resumeSkipReason: String? = null,
)

/** 重启前 live 会话快照里的一行（`resumeAfterRestart=false` 时只提示、不重建）。 */
data class InterruptedSession(
    val sessionId: String,
    val title: String? = null,
    val cwd: String? = null,
    val wasStreaming: Boolean = false,
    val at: String? = null,
    val resumed: Boolean = false,
    /** 只增（重启控制台）：重启时是否勾选了重建 / 是否已投「继续」/ 跳过原因 / 自定义提示。 */
    val continueNotified: Boolean = false,
    val resumeSelected: Boolean = true,
    val reason: String? = null,
    val prompt: String? = null,
)

/** 一次 restart 的状态（`GET /v1/admin/restart/:id` 与 `status.restart.last` 同形）。 */
data class RestartState(
    val id: String = "",
    val state: String = "",
    val at: String? = null,
    val mode: String? = null,
    val resume: Boolean = false,
    val startedAt: String? = null,
    val resumed: Int = 0,
    val skipped: Int = 0,
    val error: String? = null,
)

/** 一次 self-update 的状态（`GET /v1/admin/update/:id` 与 `status.update.last` 同形）。 */
data class UpdateState(
    val id: String = "",
    val state: String = "",
    val at: String? = null,
    val exitCode: Int? = null,
    val logTail: String? = null,
    val error: String? = null,
)

/** `GET /v1/admin/status`：版本 / 运行时长来源 / 能否重启更新 / 中断会话 / live 会话。 */
data class AdminStatus(
    val version: String? = null,
    val startedAt: String? = null,
    val pid: Long? = null,
    /** `systemd` | `reexec`（决定重启文案：一个是 systemctl，一个是自己再 exec 一份）。 */
    val mode: String = "reexec",
    val canRestart: Boolean = false,
    val canUpdate: Boolean = false,
    /** 不能自更新的原因（`PI_HUB_ALLOW_SELF_UPDATE` 未开启）。 */
    val updateDisabledReason: String? = null,
    /** 真会执行的自更新命令（如 `npm i -g pi-hub-server@latest` / `git -C … pull --ff-only`）。 */
    val updateMethod: String? = null,
    /** 关着自更新时服务端给的主机侧命令（按实际部署方式生成，可直接复制）。 */
    val updateHint: String? = null,
    /** 重启/更新后恢复中断会话并主动发「继续」（dispatch-r17：服务端默认开，缺省按 true 对齐）。 */
    val resumeAfterRestart: Boolean = true,
    val restartInProgress: Boolean = false,
    val lastRestart: RestartState? = null,
    val updateInProgress: Boolean = false,
    val lastUpdate: UpdateState? = null,
    val interrupted: List<InterruptedSession> = emptyList(),
    val liveSessions: List<LiveSessionInfo> = emptyList(),
)

/**
 * 插件搜索的一条结果（`GET /v1/plugins/search?q=...` 的 `results[]`）。
 * [source] = 插件源（`npm:...` / `git:...` / `https://github.com/...`），安装/删除都按它定位。
 */
data class PluginSearchResult(
    val source: String,
    val name: String,
    val kind: String,
    val version: String? = null,
    val description: String? = null,
)

/** 主机侧插件条目（`/v1/plugins` 的 host 段）：只读展示 name + kind。 */
data class HostPluginEntry(
    val name: String,
    /** 来源分类文案：settings 包 / 扩展 / npm 包 / 本地包。 */
    val kind: String,
    /** 附加信息（版本、scope、路径），可空。 */
    val detail: String? = null,
    val exists: Boolean = true,
    /** 插件源（settings 包的 `source` 字段，可空）；可删除判定见 [pluginRemovableSource]。 */
    val source: String? = null,
    /** npm 直接装包（`npmPackages[]`）的 `version`（缺省/坏值 = null）；其余分组为 null。 */
    val version: String? = null,
    /** npm 直接装包是否带真实 pi 清单（只认严格布尔 true，与 web `row.hasPiManifest === true` 同口径）。 */
    val hasPiManifest: Boolean = false,
)

/**
 * `GET /v1/plugins` 的 host 段：主机上「AI 装过」的插件（只读，绝不写入）。
 *
 * 口径对齐 web（`model-plugins.js#pluginsHostCounts` / `plugin-admin.js`）与 `docs/PROTOCOL.md`：
 * - [npmPackages] = 未声明的 npm 直接装包/依赖（只读，不是 pi install 插件，不计入插件数，不可在此删除）；
 * - [settingsPackages] / [localPackages] = pi install 插件/本地包；[extensions] = 本地扩展。
 */
data class HostPlugins(
    val agentDir: String? = null,
    val settingsPackages: List<HostPluginEntry> = emptyList(),
    val extensions: List<HostPluginEntry> = emptyList(),
    val npmPackages: List<HostPluginEntry> = emptyList(),
    val localPackages: List<HostPluginEntry> = emptyList(),
    val errors: List<String> = emptyList(),
    val truncated: Boolean = false,
) {
    /**
     * 四组条目总数（含 [npmPackages]；与 web `hostTotalOf` 同口径，仅用于「主机已安装」段非空判定）。
     * 插件数请用 [pluginTotal]（npm 直接装包不计入插件数）。
     */
    val total: Int
        get() = settingsPackages.size + extensions.size + npmPackages.size + localPackages.size

    /** 插件数口径：pi install 插件/本地包 + 本地扩展（**不含** [npmPackages] 直接装包/依赖）。 */
    val pluginTotal: Int
        get() = settingsPackages.size + extensions.size + localPackages.size
}

/**
 * `/v1/plugins`（契约见 PLAN §3）：主机已安装 / 本机 hub 已加载 / 客户端接入点。
 * [legacy] = 服务端没有 `/v1/plugins`，退回 `/v1/extensions` 拼出来的一份（面板要标注「旧服务端」）。
 */
data class PluginsInfo(
    val host: HostPlugins,
    val hub: ExtensionsInfo,
    val clientIntegrationPoints: List<ClientIntegrationPoint>,
    val legacy: Boolean = false,
)

/**
 * 服务端错误响应的可操作部分：[errorCode] = `error.code`（判具体分支用），
 * [hint] = `error.hint`（§2.3 的 `PI_HUB_ALLOW_SELF_UPDATE` 未开启时，主机上要执行的命令）。
 */
class HubHttpException(
    val code: Int,
    message: String,
    val errorCode: String? = null,
    val hint: String? = null,
    /** 错误响应里的可选 `error.data`（queue-reorder-r1：409 `queue_conflict` 带 `current` 权威快照）。 */
    val data: JSONObject? = null,
    /** 契约 errorEnvelope `error.retryable`（缺字段 = null，由状态码 429/5xx 兜底）。 */
    val retryable: Boolean? = null,
    /** `error.retryAfterMs` 或 `Retry-After` 头折算的毫秒（缺字段 = null）。 */
    val retryAfterMs: Long? = null,
) : IOException(message)

/**
 * TLS 指纹 pinning 失败（PLAN tls-pinning-r1 §2）：证书与配对时记下的指纹不符。
 *
 * 单独一个 [IOException] 子类是为了**可见报错**：证书不符是安全事件，必须原样透出（[message] 自带
 * 「证书指纹不匹配」+ 电脑端核对办法），不许被调用方的「连接失败」兜底吞掉。
 */
class HubTlsPinException(val host: String, cause: Throwable) : IOException(
    Strings.t("error.client.tlsPinMismatch", "host" to host),
    cause,
)

/**
 * 地址探测的专用客户端：不参与正常请求的重试/长超时口径。
 * 真机教训（V1 实测）：复用共享连接池会捡到 adb reverse / NAT 侧已经半死的 keep-alive 连接，
 * 同一地址连测 4 次有 2 次误报「超时」。探测是廉价请求 ⇒ 池关闭 + 允许一次重连重试。
 *
 * 超时按 scheme 分档：回环/局域网 2 s 足够；公网 HTTPS（Tailscale Funnel / 反代）**光 TLS 握手**
 * 实测 1.7–10.6 s（5G 下抖动极大）、整请求 2.8–10.9 s —— 用 2 s 会把手填对的地址判成「超时」
 * （真机 V2454A 实测）。宁可多等几秒拿到真实延迟，也不要给一个会误导选路的假阴性。
 */
private val plainProbeClient: OkHttpClient by lazy { probeClient(connect = 2, read = 2, call = 4) }
private val httpsProbeClient: OkHttpClient by lazy { probeClient(connect = 8, read = 8, call = 20) }

private fun probeClient(connect: Long, read: Long, call: Long): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(connect, TimeUnit.SECONDS)
        .readTimeout(read, TimeUnit.SECONDS)
        .callTimeout(call, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        // 0 个空闲连接、1 s 后即逐出：探测绝不拿上一条链路留下的 socket。
        .connectionPool(okhttp3.ConnectionPool(0, 1, TimeUnit.SECONDS))
        .build()

/** 选探测客户端：https 走宽超时档（见 [plainProbeClient] 的注释）。 */
private fun probeClientFor(url: String): OkHttpClient =
    if (url.startsWith("https://", ignoreCase = true)) httpsProbeClient else plainProbeClient

/**
 * 主客户端该挂的 pin（PLAN tls-pinning-r1 §2）：`主机名 to pin 列表`；`null` = 什么都不挂。
 *
 * 三种不挂：http 主机（自签只在 TLS 下有意义）、该主机没存指纹、指纹解析不出来 —— 它们全部走
 * 系统信任链，与改动前行为一致（零回归）。地址解析不出主机名时也不挂（宁可不 pin 也不能
 * 拿空串去匹配）。纯函数：不碰 OkHttp，单测见 `TlsPinWiringTest`。
 */
internal fun tlsPinSpecFor(cfg: HubConfig): Pair<String, List<String>>? {
    val pins = TlsPin.pinsFor(cfg.baseUrl, listOf(cfg.tlsFingerprint))
    if (pins.isEmpty()) return null
    val host = runCatching { java.net.URL(cfg.baseUrl).host }.getOrNull()
    if (host.isNullOrBlank()) return null
    return host to pins
}

/** pinning 失败的统一出口：把 OkHttp 的 `SSLPeerUnverifiedException` 折成可见的 [HubTlsPinException]。 */
private fun tlsPinError(url: String, cause: Throwable): HubTlsPinException {
    val host = runCatching { java.net.URL(url).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: url
    return HubTlsPinException(host, cause)
}

/**
 * 多地址测速（PLAN ui-r10 F1）：对每个地址并发 `GET {url}/v1/health`，记录毫秒数或判不可达。
 * 不改服务端、不加新路由；异常一律折成 `reachable=false`，绝不抛给调用方。
 */
suspend fun probeAddresses(urls: List<String>, token: String): List<AddressProbe> =
    withContext(Dispatchers.IO) {
        coroutineScope {
            urls.map { raw ->
                val url = normalizeBaseUrl(raw)
                async {
                    val start = System.currentTimeMillis()
                    val ok = runCatching {
                        val request = Request.Builder()
                            .url("$url" + ProtocolPaths.path("health"))
                            .header("accept", "application/json")
                            .apply { if (token.isNotBlank()) header("authorization", "Bearer $token") }
                            .build()
                        probeClientFor(url).newCall(request).execute().use { it.isSuccessful }
                    }.getOrDefault(false)
                    AddressProbe(url, if (ok) System.currentTimeMillis() - start else null, ok)
                }
            }.awaitAll()
        }
    }

/**
 * 设备长期令牌的生成规则（PLAN auth-simple §1.2）：32 字节随机 → base64url 无填充 = 43 字符，
 * 正好匹配服务端 `^[A-Za-z0-9_-]{43}$`。只在配对时生成一次，之后一直复用（存 [SecretStore]）。
 */
fun newDeviceToken(): String {
    val bytes = ByteArray(32)
    SecureRandom().nextBytes(bytes)
    return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

/** 解析 `{"error":{"message","code"}}`，拿不到就退回状态码；顺带读取 E8 的 retryable/retryAfterMs。 */
private fun httpError(code: Int, raw: String, retryAfterHeader: String? = null): HubHttpException {
    val err = runCatching { JSONObject(raw).optJSONObject("error") }.getOrNull()
    val rawMsg = err?.optString("message")?.takeIf { it.isNotBlank() } ?: "HTTP $code"
    val name = err?.optString("code")?.takeIf { it.isNotBlank() }
    // `hint` = 「你得在电脑上执行这个」（§2.3 的 update 403）；原样带出去，UI 直接显示。
    val hint = err?.optString("hint")?.takeIf { it.isNotBlank() }
    // `data` = 可选结构化错误附加数据（queue-reorder-r1：409 queue_conflict 的 current 快照）。
    val data = err?.optJSONObject("data")
    // client-audit 04 E8：契约 errorEnvelope 的 retryable/retryAfterMs（body 优先，Retry-After 头兜底）。
    val retryable = if (err != null && err.has("retryable") && !err.isNull("retryable")) err.optBoolean("retryable") else null
    val bodyRetryMs = if (err != null && err.has("retryAfterMs") && !err.isNull("retryAfterMs")) {
        err.optLong("retryAfterMs").takeIf { it >= 0L }
    } else null
    val retryAfterMs = bodyRetryMs ?: parseRetryAfterHeaderMs(retryAfterHeader)
    // 429 统一提示：按等待秒数本地化（服务端 message 可能是英文/端点专有文案）。
    val msg = if (code == 429) {
        Strings.t("error.client.rateLimitedWait", "seconds" to retryAfterSeconds(retryAfterMs).toString())
    } else rawMsg
    return HubHttpException(code, msg, name, hint, data, retryable, retryAfterMs)
}

/** `org.json` 值 → 纯 Kotlin Map/List（[PiConfig.kt]/[Peek.kt] 的纯函数不吃 `org.json`，JVM 单测可直接喂夹具）。 */
internal fun jsonPlainOf(value: Any?): Any? = when (value) {
    null, JSONObject.NULL -> null
    is JSONObject -> {
        val out = LinkedHashMap<String, Any?>()
        val keys = value.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            out[key] = jsonPlainOf(value.opt(key))
        }
        out
    }
    is JSONArray -> (0 until value.length()).map { jsonPlainOf(value.opt(it)) }
    else -> value
}

/** 原生 pi 模型/网关配置端点响应 → [PiConfigView]（复用共享脱敏/归一规则）。 */
internal fun piConfigViewFromJson(obj: JSONObject): PiConfigView = piConfigViewOf(jsonPlainOf(obj))

class HubApi(@Volatile var cfg: HubConfig) {
    // readTimeout 不能是 0（无限）：服务端挂住/链路半开时 execute() 会永久阻塞（A2-P0-3）。
    private val http = OkHttpClient.Builder()
        // 只有 Bearer 令牌（PLAN auth-simple §1.5）：签名/时间戳/nonce 已全部去掉，
        // 服务端默认也不再校验它们；httpPrompt / SSE 都是它的 newBuilder()，口径一致。
        .connectTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        // 该主机存了指纹且是 https ⇒ 指纹即信任 + 钉死证书（PLAN tls-pinning-r1 §2 / tls-pinning-r3 §1）。
        // 三件事都在同一个 `tlsPinSpecFor(cfg)?.let` 里：
        // ① sslSocketFactory + buildTrustManager = 自签证书的**信任**（SPKI 指纹命中就绕过系统信任链，
        //    否则交回系统默认校验；CertificatePinner 只在链通过后才有机会跑，光挂 pin 对自签没用）；
        // ② certificatePinner = 第二道钉子（链通过后再核一遍 pin）；
        // ③ hostnameVerifier = 指纹已验过就放行主机名不匹配（自签常配 IP/内网名，pin 强于 hostname）。
        // 没指纹/http 一台不挂，于是 httpPrompt / httpDownload / SSE 的 `http.newBuilder()` 全部自动继承。
        .apply {
            tlsPinSpecFor(cfg)?.let { (host, pins) ->
                certificatePinner(
                    okhttp3.CertificatePinner.Builder().apply { pins.forEach { add(host, it) } }.build(),
                )
                sslSocketFactory(socketFactoryFor(pins), buildTrustManager(pins))
                hostnameVerifier { _, session ->
                    runCatching { session.peerCertificates.first() as X509Certificate }
                        .map { matchesPin(pins, spkiPin(it)) }
                        .getOrDefault(false)
                }
            }
        }
        .build()

    /** `prompt` 专用：服务端会一直等到这轮跑完（最长 5 min），主客户端的 60 s 不够。 */
    private val httpPrompt = http.newBuilder()
        .readTimeout(6, TimeUnit.MINUTES)
        .callTimeout(7, TimeUnit.MINUTES)
        .build()

    /**
     * 下载专用（PLAN file-download-r1 §2.3）：主客户端的 `readTimeout 30 s` 会把大文件传到一半掐断，
     * 所以读等放宽到 60 s（＝「60 s 没有新数据」的失败口径），整次调用给 10 min 上限。
     */
    private val httpDownload = http.newBuilder()
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.MINUTES)
        .build()

    private fun req(path: String, method: String = "GET", body: JSONObject? = null): Request {
        val b = Request.Builder()
            .url(cfg.baseUrl + path)
            .header("authorization", "Bearer ${cfg.token}")
            .header("accept", "application/json")
        if (body != null) {
            b.method(method, body.toString().toRequestBody("application/json".toMediaType()))
        } else {
            b.method(method, if (method == "GET") null else "".toRequestBody(null))
        }
        return b.build()
    }

    /**
     * 发一次 HTTP 请求并解析 JSON；按 E8 契约对**安全方法（GET/HEAD）**的 retryable 错误重试一次
     * （等待 retryAfterMs / Retry-After），非幂等写（prompt / create 等）绝不重试。
     */
    private fun execute(request: Request, client: OkHttpClient = http): JSONObject {
        var attempt = 0
        while (true) {
            try {
                client.newCall(request).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    val obj = runCatching { JSONObject(text) }.getOrNull()
                    if (!resp.isSuccessful) throw httpError(resp.code, text, resp.header("retry-after"))
                    return obj ?: JSONObject()
                }
            } catch (err: javax.net.ssl.SSLPeerUnverifiedException) {
                // 证书不符是安全事件：必须原样透出（[HubTlsPinException] 的 message 自带核对办法）。
                throw tlsPinError(cfg.baseUrl, err)
            } catch (err: HubHttpException) {
                val plan = planHttpRetry(
                    method = request.method,
                    status = err.code,
                    retryable = err.retryable,
                    retryAfterMs = err.retryAfterMs,
                    attempt = attempt,
                )
                if (!plan.retry) throw err
                if (plan.delayMs > 0L) Thread.sleep(plan.delayMs)
                attempt += 1
            }
        }
    }

    fun health(): JSONObject = execute(req(ProtocolPaths.path("health")))

    /**
     * `/v1/health` 的协议版本（契约 `negotiation.field = protocolVersion`，`compatible = [1]`）。
     *
     * 旧服务端没有这个字段 ⇒ 按本机版本算（只增字段不算破坏，见 docs/PROTOCOL.md「版本与弃用策略」）。
     */
    fun protocolVersion(health: JSONObject): Int =
        health.optInt("protocolVersion", ProtocolGenerated.VERSION)

    /** 同 [protocolVersion] 但缺字段/非法时回 null（版本门据此区分「旧服务端不提示」与「真的同版本」）。 */
    fun protocolVersionOrNull(health: JSONObject): Int? =
        if (health.has(PROTOCOL_VERSION_FIELD) && !health.isNull(PROTOCOL_VERSION_FIELD)) {
            health.optInt(PROTOCOL_VERSION_FIELD, -1).takeIf { it >= 0 }
        } else null

    /** `/v1/health.capabilities`（E7 能力协商）：走与 SSE 同口径的纯 JSON 扫描，缺字段/坏值 ⇒ 空集。 */
    fun healthCapabilities(health: JSONObject): Set<String> = healthCapabilitiesInfo(health).values

    /** 同 [healthCapabilities] 但保留 `supported`（PKG 内能力门区分「已知为空」与「字段缺失/未知」）。 */
    internal fun healthCapabilitiesInfo(health: JSONObject): HealthCapabilities =
        capabilitiesOf(sseStringArrayField(health.toString(), PROTOCOL_CAPABILITIES_FIELD))

    /**
     * `GET /v1/update`（见 [UpdateInfo]）。非 2xx / 断网一律抛 IOException（[HubHttpException] 也是
     * IOException 子类），由调用方降级成「无法检查」，绝不 crash。
     */
    fun update(androidVersion: String? = null): UpdateInfo {
        // 把本机版本报给 hub，服务端才知道 android.current（PLAN mobile-r4 C4）；缺省时服务端回 null。
        val v = androidVersion?.trim()?.takeIf { it.isNotEmpty() }
        val path = if (v == null) ProtocolPaths.path("update-check")
        else ProtocolPaths.path("update-check") + "?android=" + URLEncoder.encode(v, "UTF-8")
        val obj = execute(req(path))
        fun channel(o: JSONObject?): UpdateChannel = UpdateChannel(
            current = o?.optStringOrNull("current"),
            latest = o?.optStringOrNull("latest"),
            url = o?.optStringOrNull("url"),
            currentNotes = releaseNotes(o?.optJSONObject("currentNotes")),
            newer = releaseNotesList(o?.optJSONArray("newer")),
            notes = releaseNotes(o?.optJSONObject("notes")),
        )
        return UpdateInfo(
            checkedAt = obj.optStringOrNull("checkedAt"),
            source = obj.optStringOrNull("source"),
            error = obj.optStringOrNull("error"),
            server = channel(obj.optJSONObject("server")),
            android = channel(obj.optJSONObject("android")),
        )
    }

    /**
     * `GET /v1/reach`（服务端 ≥ 0.10.0）：把「这台服务器还能从哪些地址连」交给客户端，
     * 设置页据此一键加地址，不用用户自己去 `hostname -I` / `tailscale ip -4` 抄。
     * 旧服务端是 404 → [HubHttpException]，调用方降级成「旧服务端不支持」。
     */
    fun reach(): ReachInfo {
        val obj = execute(req(ProtocolPaths.path("reach")))
        val arr = obj.optJSONArray("candidates") ?: JSONArray()
        val list = ArrayList<ReachCandidate>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optStringOrNull("url") ?: continue
            list += ReachCandidate(
                mode = o.optStringOrNull("mode") ?: "",
                label = o.optStringOrNull("label") ?: "",
                url = url,
                usable = o.optBoolean("usable", false),
                hint = o.optStringOrNull("hint") ?: "",
                reason = o.optStringOrNull("reason"),
                requires = o.optStringOrNull("requires"),
                action = o.optStringOrNull("action"),
                source = o.optStringOrNull("source"),
            )
        }
        val listenObj = obj.optJSONObject("listen")
        return ReachInfo(
            port = obj.optInt("port").takeIf { it > 0 },
            host = obj.optStringOrNull("host"),
            listeningLoopbackOnly = obj.optBoolean("listeningLoopbackOnly", false),
            nextStep = obj.optStringOrNull("nextStep"),
            firstRun = obj.optBoolean("firstRun", false),
            listen = listenObj?.let {
                ListenState(
                    host = it.optStringOrNull("host"),
                    port = it.optInt("port").takeIf { p -> p > 0 },
                    loopbackOnly = it.optBoolean("loopbackOnly", false),
                    wildcard = it.optBoolean("wildcard", false),
                )
            },
            candidates = list,
        )
    }

    /* ------------------------ 服务端运维（§2.3） ------------------------ */

    /**
     * `GET /v1/admin/status`。旧服务端 404 → [HubHttpException]（调用方提示「升级 hub」）；
     * 403/401 也可能：admin 路由要 `auth.primary || auth.device`。
     */
    fun adminStatus(): AdminStatus {
        val obj = execute(req(ProtocolPaths.path("admin-status")))
        val restart = obj.optJSONObject("restart")
        val update = obj.optJSONObject("update")
        return AdminStatus(
            version = obj.optStringOrNull("version"),
            startedAt = obj.optStringOrNull("startedAt"),
            pid = obj.optLong("pid", 0L).takeIf { it > 0 },
            mode = obj.optStringOrNull("mode") ?: "reexec",
            canRestart = obj.optBoolean("canRestart", false),
            canUpdate = obj.optBoolean("canUpdate", false),
            updateDisabledReason = obj.optStringOrNull("updateDisabledReason"),
            updateMethod = obj.optStringOrNull("updateMethod"),
            updateHint = obj.optStringOrNull("updateHint"),
            // 缺省 fallback=true：服务端新旧口径默认都开（显式 false 仍以服务端返回为准）。
            resumeAfterRestart = obj.optBoolean("resumeAfterRestart", true),
            restartInProgress = restart?.optBoolean("inProgress", false) ?: false,
            lastRestart = restart?.optJSONObject("last")?.let(::parseRestartState),
            updateInProgress = update?.optBoolean("inProgress", false) ?: false,
            lastUpdate = update?.optJSONObject("last")?.let(::parseUpdateState),
            interrupted = parseInterrupted(obj.optJSONArray("interrupted")),
            liveSessions = parseLiveSessions(obj.optJSONArray("liveSessions")),
        )
    }

    /**
     * `POST /v1/admin/restart`（202 → `restartId`）。[confirm] 必须是字面量 `restart`（服务端二次确认）；
     * [resume] = 新进程要不要把 live 会话按 idle 重建并主动发「继续」（dispatch-r17 起默认 true）。
     * 失败一律抛 [HubHttpException]：409 `busy`（已有 restart/update 在跑）、403（鉴权不够）。
     */
    fun adminRestart(
        confirm: String = "restart",
        resume: Boolean = true,
        reason: String? = null,
        resumeSessions: List<String>? = null,
        resumePrompts: Map<String, String>? = null,
    ): RestartState {
        require(confirm == "restart") { Strings.t("api.adminRestartNeedsConfirm") }
        val body = JSONObject().put("confirm", confirm).put("resume", resume)
        if (!reason.isNullOrBlank()) body.put("reason", reason)
        if (resumeSessions != null) body.put("resumeSessions", JSONArray(resumeSessions))
        if (resumePrompts != null && resumePrompts.isNotEmpty()) body.put("resumePrompts", JSONObject(resumePrompts as Map<*, *>))
        val obj = execute(req(ProtocolPaths.path("admin-restart"), "POST", body))
        return RestartState(
            id = obj.optStringOrNull("restartId") ?: "",
            state = "scheduled",
            mode = obj.optStringOrNull("mode"),
            resume = obj.optBoolean("resume", resume),
        )
    }

    /** `GET /v1/admin/restart/:id`：轮询新进程是否已经把 `restart.json` 改成 `ready`。 */
    fun restartStatus(id: String): RestartState =
        parseRestartState(execute(req(ProtocolPaths.path("admin-restart-state", "id" to id))))

    /**
     * `POST /v1/admin/update`（202 → `updateId`）。服务端未开 `PI_HUB_ALLOW_SELF_UPDATE=1` 时
     * 回 403 `self_update_disabled` + `hint`（[HubHttpException.errorCode] 可判）。
     */
    fun adminUpdate(
        confirm: String = "update",
        restart: Boolean = true,
        resume: Boolean = true,
        resumeSessions: List<String>? = null,
        resumePrompts: Map<String, String>? = null,
    ): UpdateState {
        require(confirm == "update") { Strings.t("api.adminUpdateNeedsConfirm") }
        val body = JSONObject().put("confirm", confirm).put("restart", restart).put("resume", resume)
        if (resumeSessions != null) body.put("resumeSessions", JSONArray(resumeSessions))
        if (resumePrompts != null && resumePrompts.isNotEmpty()) body.put("resumePrompts", JSONObject(resumePrompts as Map<*, *>))
        val obj = execute(req(ProtocolPaths.path("admin-update"), "POST", body))
        return UpdateState(
            id = obj.optStringOrNull("updateId") ?: "",
            state = "running",
        )
    }

    /** `GET /v1/admin/update/:id`：npm 安装 + 可选重启的进度。 */
    fun updateStatus(id: String): UpdateState =
        parseUpdateState(execute(req(ProtocolPaths.path("admin-update-state", "id" to id))))

    /** `POST /v1/admin/settings`：重启后是否重建中断会话（服务端存在 `admin.json`，0600）。 */
    fun adminSetSettings(resumeAfterRestart: Boolean): Boolean {
        val obj = execute(
            req(ProtocolPaths.path("admin-settings"), "POST", JSONObject().put("resumeAfterRestart", resumeAfterRestart)),
        )
        return obj.optBoolean("resumeAfterRestart", resumeAfterRestart)
    }

    private fun parseRestartState(o: JSONObject): RestartState = RestartState(
        id = o.optStringOrNull("id") ?: "",
        state = o.optStringOrNull("state") ?: "",
        at = o.optStringOrNull("at"),
        mode = o.optStringOrNull("mode"),
        resume = o.optBoolean("resume", false),
        startedAt = o.optStringOrNull("startedAt"),
        resumed = o.optInt("resumed", 0),
        skipped = o.optInt("skipped", 0),
        error = o.optStringOrNull("error"),
    )

    private fun parseUpdateState(o: JSONObject): UpdateState = UpdateState(
        id = o.optStringOrNull("id") ?: "",
        state = o.optStringOrNull("state") ?: "",
        at = o.optStringOrNull("at"),
        exitCode = if (o.isNull("exitCode")) null else o.optInt("exitCode"),
        logTail = o.optStringOrNull("logTail"),
        error = o.optStringOrNull("error"),
    )

    private fun parseInterrupted(arr: JSONArray?): List<InterruptedSession> {
        if (arr == null) return emptyList()
        val out = ArrayList<InterruptedSession>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optStringOrNull("sessionId") ?: continue
            out += InterruptedSession(
                sessionId = id,
                title = o.optStringOrNull("title"),
                cwd = o.optStringOrNull("cwd"),
                wasStreaming = o.optBoolean("wasStreaming", false),
                at = o.optStringOrNull("at"),
                resumed = o.optBoolean("resumed", false),
                continueNotified = o.optBoolean("continueNotified", false),
                resumeSelected = o.optBoolean("resumeSelected", true),
                reason = o.optStringOrNull("reason"),
                prompt = o.optStringOrNull("prompt"),
            )
        }
        return out
    }

    private fun parseLiveSessions(arr: JSONArray?): List<LiveSessionInfo> {
        if (arr == null) return emptyList()
        val out = ArrayList<LiveSessionInfo>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optStringOrNull("id") ?: continue
            out += LiveSessionInfo(
                id = id,
                title = o.optStringOrNull("title"),
                streaming = o.optBoolean("streaming", false),
                preview = o.optStringOrNull("preview"),
                cwd = o.optStringOrNull("cwd"),
                pid = o.optLong("pid", 0L).takeIf { it > 0 },
                liveness = o.optStringOrNull("liveness"),
                inactive = o.optBoolean("inactive", false),
                meaningful = o.optBoolean("meaningful", true),
                resumeEligible = o.optBoolean("resumeEligible", true),
                resumeSkipReason = o.optStringOrNull("resumeSkipReason"),
            )
        }
        return out
    }

    /**
     * 用电脑上显示的 6 位码换长期设备令牌（PLAN auth-simple §1.2，`POST /v1/pair/claim`，无鉴权）。
     *
     * 令牌由**手机自己**生成（[newDeviceToken]）：请求体里的 `token` 是唯一一次上送，服务端只留
     * `sha256(token)`，响应不回显。失败一律抛 [HubHttpException]，错误码见 `invalid_code` /
     * `code_used` / `code_expired` / `code_locked` / `rate_limited`。
     */
    fun claimPair(code: String, name: String, platform: String, token: String): PairClaimResult {
        val body = JSONObject()
            .put("code", code.trim())
            .put("name", name.ifBlank { "Android" })
            .put("platform", platform.ifBlank { "android" })
            .put("token", token)
        val obj = execute(req(ProtocolPaths.path("pair-claim"), "POST", body))
        val deviceId = obj.optString("deviceId")
        if (deviceId.isBlank()) throw IOException(Strings.t("api.pairClaimNoDeviceId"))
        return PairClaimResult(
            deviceId = deviceId,
            deviceName = obj.optStringOrNull("deviceName"),
            // TLS 开启时才有（PLAN tls-pinning-r1 §2）：落盘后该主机就走 CertificatePinner。
            tlsFingerprint = obj.optStringOrNull("tlsFingerprint"),
        )
    }

    /** `GET /v1/devices`（要主令牌）：已配对设备列表， revoked=true 表示已吐。 */
    fun devices(): List<HubDevice> {
        val arr = execute(req(ProtocolPaths.path("devices-list"))).optJSONArray("devices") ?: return emptyList()
        val out = ArrayList<HubDevice>(arr.length())
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            out += HubDevice(
                id = d.optString("id"),
                name = d.optString("name"),
                platform = d.optStringOrNull("platform"),
                createdAt = d.optStringOrNull("createdAt"),
                lastSeenAt = d.optStringOrNull("lastSeenAt"),
                revoked = d.optBoolean("revoked"),
                fingerprintShort = d.optStringOrNull("fingerprintShort"),
            )
        }
        return out
    }

    /** `DELETE /v1/devices/:id`（要主令牌）：吊销一台设备，之后它的签名一律 401 device_revoked。 */
    fun revokeDevice(id: String) {
        execute(req(ProtocolPaths.path("devices-revoke", "id" to id), "DELETE"))
    }

    fun models(): List<ModelInfo> {
        val obj = execute(req(ProtocolPaths.path("models")))
        val arr = obj.optJSONArray("models") ?: return emptyList()
        val out = ArrayList<ModelInfo>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val cost = m.optJSONObject("cost")?.let {
                ModelCost(
                    input = it.optDouble("input", 0.0),
                    output = it.optDouble("output", 0.0),
                    cacheRead = it.optDouble("cacheRead", 0.0),
                    cacheWrite = it.optDouble("cacheWrite", 0.0),
                )
            }
            val inputs = ArrayList<String>()
            m.optJSONArray("input")?.let { a -> for (k in 0 until a.length()) inputs += a.optString(k) }
            out += ModelInfo(
                provider = m.optString("provider"),
                id = m.optString("id"),
                name = m.optString("name"),
                contextWindow = if (m.isNull("contextWindow")) null else m.optLong("contextWindow"),
                reasoning = m.optBoolean("reasoning"),
                input = inputs,
                cost = cost,
            )
        }
        return out
    }

    fun thinking(sessionId: String?): ThinkingInfo {
        val path = if (sessionId == null) ProtocolPaths.path("thinking-defaults")
        else ProtocolPaths.path("session-thinking-get", "id" to sessionId)
        val obj = execute(req(path))
        val levels = ArrayList<String>()
        obj.optJSONArray("levels")?.let { a -> for (i in 0 until a.length()) levels += a.optString(i) }
        return ThinkingInfo(
            level = obj.optString("level").ifBlank { "medium" },
            levels = levels.ifEmpty { listOf("off", "low", "medium", "high") },
            model = obj.optStringOrNull("model"),
        )
    }

    fun fork(id: String, entryId: String?, userIndex: Int? = null, clone: Boolean = false): SessionItem? {
        val body = JSONObject()
        if (clone) body.put("clone", true)
        else if (!entryId.isNullOrBlank()) body.put("entryId", entryId)
        else if (userIndex != null) body.put("userIndex", userIndex)
        val obj = execute(req(ProtocolPaths.path("session-fork", "id" to id), "POST", body))
        if (obj.optBoolean("cancelled")) return null
        val s = obj.optJSONObject("session") ?: return null
        return sessionFrom(s)
    }

    fun checkWorkspace(path: String): JSONObject {
        val encoded = URLEncoder.encode(path, "UTF-8")
        return execute(req(ProtocolPaths.path("workspace") + "?path=$encoded"))
    }

    /**
     * `GET /v1/workspaces`：服务端按归一化 cwd 聚合的工作区（会话数 / live / 最后使用）。
     * 老服务端没有这个路由（404）⇒ 返回空表而不抛（`supported = false`：UI 退化成「只有本地见过的工作区」，
     * 与升级前一致）。其他失败（断网 / 5xx / 鉴权）照常抛 IOException，由调用方静默降级。
     */
    /**
     * `GET /v1/settings`（dispatch-r12 U2）：读 hub 运行时设置 `maxLive` 软上限 + 生效值/来源 +
     * 合法范围 + 当前 live 数。旧服务端无此路由 ⇒ 404 抛 [HubHttpException]，调用方降级隐藏。
     */
    fun settingsGet(): HubSettings = settingsFrom(execute(req(ProtocolPaths.path("settings-get"))))

    /**
     * `POST /v1/settings`（dispatch-r12 U2）：写 `maxLive` 软上限（null = 清掉落盘项、回落 env/默认）。
     * 400 `invalid_max_live` / `invalid_settings`、401 等都由 [HubHttpException] 带出，调用方给文案。
     */
    fun settingsSet(maxLive: Int?): HubSettings {
        val body = JSONObject().put("maxLive", maxLive ?: JSONObject.NULL)
        return settingsFrom(execute(req(ProtocolPaths.path("settings-set"), "POST", body)))
    }

    /** `GET/POST /v1/settings` 同形响应的唯一解析口（旧服务端缺字段 ⇒ 安全缺省）。 */
    private fun settingsFrom(obj: JSONObject): HubSettings {
        val settings = obj.optJSONObject("settings")
        val effective = obj.optJSONObject("effective")
        val limits = obj.optJSONObject("limits")
        val live = obj.optJSONObject("live")
        val maxLive = settings?.takeIf { it.has("maxLive") && !it.isNull("maxLive") }?.optInt("maxLive")
        val effectiveValue = effective?.takeIf { it.has("value") && !it.isNull("value") }?.optInt("value")
        val liveCap = live?.takeIf { it.has("cap") && !it.isNull("cap") }?.optInt("cap")
        return HubSettings(
            maxLive = maxLive,
            effectiveValue = effectiveValue,
            effectiveSource = effective?.optStringOrNull("source"),
            minMaxLive = limits?.optInt("min", 0) ?: 0,
            maxMaxLive = limits?.optInt("max", 1_000_000) ?: 1_000_000,
            liveCount = live?.optInt("count", 0) ?: 0,
            liveCap = liveCap,
            file = obj.optStringOrNull("file"),
            fileError = obj.optStringOrNull("error"),
        )
    }

    /**
     * `POST /v1/sessions/:id/inactive`（dispatch-r12 §1.1）：会话级不活跃标记。
     * `inactive=true` = 回收槽位（只停进程不删文件、不发 session_deleted）；`false` = 取消标记（不 spawn）。
     * 400 `invalid_inactive` / 404 `session_not_found` 由 [HubHttpException] 带出。
     */
    /**
     * `GET /v1/pi/model-config`（client-pi-config-r1）：原生 pi 模型/网关脱敏摘要 + `rev`。
     * 403（operator 门）/ 409（`pi_config_corrupt`）等由 [HubHttpException] 带出，调用方给文案。
     */
    fun piModelConfig(): PiConfigView =
        piConfigViewFromJson(execute(req(ProtocolPaths.path("pi-model-config-get"))))

    /**
     * `PUT /v1/pi/model-config/gateway`：写某 provider 的网关 URL/API key（`body` 由纯函数
     * [buildGatewayRequest] 校验后构造）。200 回同 GET 脱敏摘要 + 新 `rev`。
     */
    fun piGatewayPut(body: JSONObject): PiConfigView =
        piConfigViewFromJson(execute(req(ProtocolPaths.path("pi-model-config-gateway-put"), "PUT", body)))

    fun sessionInactive(id: String, inactive: Boolean): SessionInactiveResult {
        val body = JSONObject().put("inactive", inactive)
        val obj = execute(req(ProtocolPaths.path("session-inactive", "id" to id), "POST", body))
        return SessionInactiveResult(
            ok = obj.optBoolean("ok"),
            id = obj.optStringOrNull("id") ?: id,
            inactive = obj.optBoolean("inactive", inactive),
            stopped = obj.optInt("stopped", 0),
        )
    }

    /**
     * `GET /v1/sessions?live=1`（dispatch-r12 §1.2 / U2）：只回当前 live 会话快照（≤ maxLive 行）。
     * 行里带 `liveness` / `parked` / `isStreaming` / `isCompacting` / `inactive`；旧服务端忽略 `live=1`
     * 会退回普通列表，调用方只展示 live 行时不至于崩。
     */
    fun liveSessions(): List<SessionItem> {
        val obj = execute(req(ProtocolPaths.path("sessions-list") + "?live=1"))
        val arr = obj.optJSONArray("sessions") ?: return emptyList()
        val out = ArrayList<SessionItem>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            out += sessionRowOf(s)
        }
        return out.distinctBy { it.id }
    }

    fun workspaces(limit: Int? = null): WorkspacesPage {
        // 与网页 sessions.js 的 `/v1/workspaces?limit=2000&hide_empty=1` 同口径：
        // 默认一次拿全量工作区并隐去空工作区；显式传 limit 仍生效（不出现双 `?`）。
        val effectiveLimit = limit ?: 2000
        val path = ProtocolPaths.path("workspaces") + "?limit=$effectiveLimit&hide_empty=1"
        val obj = try {
            execute(req(path))
        } catch (e: HubHttpException) {
            if (e.code == 404) return WorkspacesPage(emptyList(), supported = false)
            throw e
        }
        val arr = obj.optJSONArray("workspaces") ?: return WorkspacesPage(emptyList(), supported = true)
        val out = ArrayList<ServerWorkspace>(arr.length())
        for (i in 0 until arr.length()) {
            val w = arr.optJSONObject(i) ?: continue
            val dir = normalizeCwd(w.optStringOrNull("path"))
            if (dir.isBlank()) continue
            out += ServerWorkspace(
                path = dir,
                name = w.optStringOrNull("name") ?: workspaceName(dir),
                sessions = w.optInt("sessions", 0),
                live = w.optInt("live", 0),
                lastUsedMs = w.optStringOrNull("lastUsedAt")
                    ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L,
                // 契约 A：旧服务端缺 inactive 字段 ⇒ optBoolean 回落 false（不崩、不隐藏）。
                inactive = w.optBoolean("inactive", false),
                // 只增字段：旧服务端缺 exists 字段 ⇒ 默认 true（不把未知当不存在）。
                exists = w.optBoolean("exists", true),
            )
        }
        return WorkspacesPage(out, supported = true)
    }

    /**
     * `POST /v1/workspaces/inactive`（PLAN mobile-ux-r1 契约 A）：标记 / 取消工作区不活跃。
     * 鉴权同其它 v1 路由；返回 `ok/path/inactive/stopped/failed`。失败照常抛，由调用方提示。
     */
    fun setWorkspaceInactive(path: String, inactive: Boolean): WorkspaceInactiveResult {
        val body = JSONObject().put("path", path).put("inactive", inactive)
        val obj = execute(req(ProtocolPaths.path("workspaces-inactive"), "POST", body))
        return WorkspaceInactiveResult(
            ok = obj.optBoolean("ok"),
            path = obj.optStringOrNull("path") ?: path,
            inactive = obj.optBoolean("inactive", inactive),
            stopped = obj.optInt("stopped", 0),
            failed = obj.optInt("failed", 0),
        )
    }

    /**
     * `GET /v1/workspace?path=<dir>&list=1`：列一级目录/文件（契约见 PLAN mobile-r6 §5）。
     * 老服务端忽略 `list`，响应里没有 `entries`；404/超时直接抛 IOException，由调用方降级。
     */
    fun listWorkspace(path: String): JSONObject {
        val encoded = URLEncoder.encode(path, "UTF-8")
        return execute(req(ProtocolPaths.path("workspace") + "?path=$encoded&list=1"))
    }

    /** 一页会话 + 服务端全量口径（`total/truncated`；旧服务端没有时按本页大小兜底）。 */
    data class SessionPage(
        val items: List<SessionItem>,
        /** 去重后的会话数（带 `cwd` 时是该工作区口径）；旧服务端 = 本页条数。 */
        val total: Int,
        /** 本页之外还有会话（旧服务端 = 本页是否顶到 limit）。 */
        val truncated: Boolean,
    )

    /**
     * `GET /v1/sessions`：`cwd` 非空 = 只回该工作区（POSIX 归一化后精确相等，服务端 `total/truncated`
     * 随之变成组内口径）；`hideEmpty = true` 添 `hide_empty=1`，与网页组头/组内翻页同一口径（D5）。
     */
    fun sessions(
        limit: Int? = null,
        before: String? = null,
        cwd: String? = null,
        hideEmpty: Boolean = false,
    ): SessionPage {
        val q = buildList {
            if (limit != null) add("limit=$limit")
            if (!before.isNullOrBlank()) add("before=${URLEncoder.encode(before, "UTF-8")}")
            if (!cwd.isNullOrBlank()) add("cwd=${URLEncoder.encode(cwd, "UTF-8")}")
            if (hideEmpty) add("hide_empty=1")
        }
        val path = if (q.isEmpty()) ProtocolPaths.path("sessions-list")
        else ProtocolPaths.path("sessions-list") + "?" + q.joinToString("&")
        val obj = execute(req(path))
        val arr = obj.optJSONArray("sessions") ?: JSONArray()
        val out = ArrayList<SessionItem>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            out += sessionRowOf(s)
        }
        // 服务端旧版本会把同一 id 吐多次（不同项目目录下同名会话文件、
        // 子代理 artifact 被当会话：id 全变成 "transcript"）——
        // 重复 id 在 LazyColumn 里就是「Key was already used」硬崩，客户端必须自己兜底去重。
        val items = out.distinctBy { it.id }
        val hasServerFields = obj.has("total") || obj.has("truncated")
        return SessionPage(
            items = items,
            total = if (obj.has("total")) obj.optInt("total", items.size) else items.size,
            truncated = if (hasServerFields) obj.optBoolean("truncated", false)
            else (limit != null && items.size >= limit),
        )
    }

    /**
     * 服务端返回的**原始消息条数**（不是展开成 ChatMessage 的行数）。
     * 助手消息带 toolCalls 时会被展开成多行，工具结果又会并回卡片，所以两者数量不同；
     * 早期版本靠它判「是否还有更早的」，现在服务端直接给 [hasMore]（老服务端才退回这个口径）。
     *
     * [raw] 是每条消息的原始 JSON 文本：分页合并与本地缓存都按服务端原始形状做，
     * 不经过 ChatMessage（展开/并卡后无法还原成一页的边界）。
     */
    data class HistoryPage(
        val messages: List<ChatMessage>,
        val serverCount: Int,
        /** 服务端 `hasMore`：本页之外还有更早的。 */
        val hasMore: Boolean = false,
        /** 整段历史条数（老服务端不给时为 [serverCount]）。 */
        val total: Int = serverCount,
        /** 下一页游标 = 本页最旧一条的 entryId（没有更早的或没有 id 时为 null）。 */
        val nextBefore: String? = null,
        /** 服务端是否给了分页字段（老 hub 只回 `messages` ⇒ false，调用方退回全量重拉）。 */
        val pagedSupported: Boolean = false,
        val raw: List<String> = emptyList(),
        /** `?around=` 分支独有（r5 §1.2）：该条在**全文**里的下标（0 起）；老 hub / 非 around 分支为 null。 */
        val anchorIndex: Int? = null,
        /** `?around=` 分支独有：本页之外还有更早 / 更新的（可能为空 = 老 hub 没给）。 */
        val hasOlder: Boolean? = null,
        val hasNewer: Boolean? = null,
    )

    /**
     * 拉历史。`before` 非空 = 拉「更早一页」（见服务端 `sliceHistoryPage`：页边界对齐 user 消息，不拆轮）。
     * `limit=0` 表示全部（老行为，也用于 [pagedSupported] = false 时的兼容回退）。
     */
    fun historyPage(id: String, limit: Int = 0, before: String? = null): HistoryPage {
        val cursor = before?.let { "&before=" + URLEncoder.encode(it, "UTF-8") } ?: ""
        val obj = execute(req(ProtocolPaths.path("session-history", "id" to id) + "?limit=$limit$cursor"))
        val arr = obj.optJSONArray("messages")
        val raw = ArrayList<String>(arr?.length() ?: 0)
        if (arr != null) for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            raw += m.toString()
        }
        val serverCount = arr?.length() ?: 0
        return HistoryPage(
            messages = parseHistoryMessages(raw, 1L),
            serverCount = serverCount,
            hasMore = obj.optBoolean("hasMore", false),
            total = if (obj.has("total")) obj.optInt("total", serverCount) else serverCount,
            nextBefore = obj.optStringOrNull("nextBefore"),
            pagedSupported = obj.has("hasMore"),
            raw = raw,
        )
    }

    /**
     * `GET /v1/sessions/:id/history?around=<entryId>&limit=N`（r5 §1.2）：以该条为中心取前后各约
     * `limit/2` 条，用于「进度条跳到还没加载的检查点」（先取回邻域再滚过去）。
     * `around` 不在会话里 ⇒ 服务端 404 `unknown_entry`（[HubHttpException.errorCode]，调用方提示并重拉刻度）。
     */
    fun historyAround(id: String, entryId: String, limit: Int = 60): HistoryPage {
        val cursor = URLEncoder.encode(entryId, "UTF-8")
        val obj = execute(req(ProtocolPaths.path("session-history", "id" to id) + "?around=$cursor&limit=$limit"))
        val arr = obj.optJSONArray("messages")
        val raw = ArrayList<String>(arr?.length() ?: 0)
        if (arr != null) for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            raw += m.toString()
        }
        val serverCount = arr?.length() ?: 0
        return HistoryPage(
            messages = parseHistoryMessages(raw, 1L),
            serverCount = serverCount,
            hasMore = obj.optBoolean("hasMore", false),
            total = if (obj.has("total")) obj.optInt("total", serverCount) else serverCount,
            nextBefore = obj.optStringOrNull("nextBefore"),
            pagedSupported = true,
            raw = raw,
            anchorIndex = if (obj.has("anchorIndex")) obj.optInt("anchorIndex", -1).takeIf { it >= 0 } else null,
            hasOlder = if (obj.has("hasOlder")) obj.optBoolean("hasOlder", false) else null,
            hasNewer = if (obj.has("hasNewer")) obj.optBoolean("hasNewer", false) else null,
        )
    }

    fun history(id: String, limit: Int = 0): List<ChatMessage> = historyPage(id, limit).messages

    /**
     * `GET /v1/sessions/:id/marks`（r5 §1.1）：会话**全局**检查点，右侧进度条刻度的唯一真源
     * （与已加载多少页无关）。`truncated:true` = 会话超出扫描窗口，只给了窗口内刻度。
     */
    fun marks(id: String): MarksPage {
        val obj = execute(req(ProtocolPaths.path("session-marks", "id" to id)))
        val arr = obj.optJSONArray("marks") ?: JSONArray()
        val list = ArrayList<ChatMark>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val entryId = o.optStringOrNull("entryId") ?: continue
            list += ChatMark(
                entryId = entryId,
                kind = if (o.optString("kind") == "ai") TickKind.AI else TickKind.USER,
                preview = o.optStringOrNull("preview") ?: "",
                turnIndex = o.optInt("turnIndex", 0),
            )
        }
        return MarksPage(
            marks = list,
            total = if (obj.has("total")) obj.optInt("total", list.size) else list.size,
            truncated = obj.optBoolean("truncated", false),
        )
    }

    /** `/v1/sessions/:id/marks` 的响应：[marks] 按 `k` 升序（0 = 最旧），就是进度条要均分的 N 个刻度。 */
    data class MarksPage(
        val marks: List<ChatMark>,
        val total: Int = marks.size,
        val truncated: Boolean = false,
    )

    /**
     * `GET /v1/sessions/:id/entries?since=&limit=`（dispatch-r8 A2）：**原始条目**，含压缩前历史与
     * 被放弃分支（`/history` 只给当前分支的可见消息）。
     *
     * `since` = 上次的 `nextSince`（entry id 是持久游标）；`limit` 缺省 [ENTRIES_LIMIT_NONE] = 不传
     * （服务端不截断 —— 压缩前历史在最前面，取尾部 N 条正好切掉它）。
     * `409 stale_cursor` ⇒ [withStaleCursorRetry] 归零重拉**一次**，再失效就原样抛给调用方提示。
     * 非 live 会话服务端诚实回空集（**不 spawn**）：这里照实返回空页，不重试、不 spawn。
     */
    fun entries(id: String, since: String? = null, limit: Int = ENTRIES_LIMIT_NONE): SessionEntriesPage =
        withStaleCursorRetry(since) { cursor -> entriesOnce(id, cursor, limit) }

    private fun entriesOnce(id: String, since: String?, limit: Int): SessionEntriesPage {
        val q = buildList {
            if (!since.isNullOrBlank()) add("since=" + URLEncoder.encode(since, "UTF-8"))
            if (limit > 0) add("limit=$limit")
        }
        val suffix = if (q.isEmpty()) "" else "?" + q.joinToString("&")
        val obj = execute(req(ProtocolPaths.path("session-entries", "id" to id) + suffix))
        val arr = obj.optJSONArray("entries") ?: JSONArray()
        val list = ArrayList<SessionEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            sessionEntryOf(o)?.let { list += it }
        }
        return SessionEntriesPage(
            entries = list,
            leafId = obj.optStringOrNull("leafId"),
            nextSince = obj.optStringOrNull("nextSince"),
        )
    }

    /** 解析历史（实现在文件末尾的顶层函数里，读缓存时不需要 API 实例）。 */
    private fun parseHistoryMessages(raw: List<String>, keyStart: Long): List<ChatMessage> =
        dev.pi.hub.parseHistoryMessages(raw, keyStart)

    /**
     * 新建会话。[model] 非空就带 `body.model`（`provider/id`）：服务端 `POST /v1/sessions` 已支持，
     * 无会话时选的「待生效模型」靠这里落地（PLAN r13 C3）。
     */
    fun createSession(cwd: String, model: String? = null, clientRequestId: String? = null): SessionItem {
        val body = JSONObject().put("cwd", cwd)
        if (!model.isNullOrBlank()) body.put("model", model)
        // E9：建会话幂等键（同 auth+key 短窗口去重；失败不缓存）。
        if (!clientRequestId.isNullOrBlank()) body.put("clientRequestId", clientRequestId)
        val obj = execute(req(ProtocolPaths.path("sessions-create"), "POST", body))
        return sessionFrom(obj.getJSONObject("session"))
    }

    /**
     * @param streamingBehavior 执行中发送必须显式声明发送方式（服务端只认 steer/followUp，
     *   不传会被 pi 以 409 prompt_rejected 拒掉）：默认 `steer`（插队），用户切「排队」才 `followUp`。
     *   空闲发送传 null。
     */
    fun prompt(
        id: String,
        text: String,
        images: List<ImagePayload> = emptyList(),
        streamingBehavior: String? = null,
        clientMessageId: String? = null,
    ): JSONObject {
        val body = JSONObject().put("text", text)
        if (streamingBehavior != null) body.put("streamingBehavior", streamingBehavior)
        // E9：prompt 幂等键（同 (auth,session,id) 10 min 短窗口去重；失败不缓存）。
        if (!clientMessageId.isNullOrBlank()) body.put("clientMessageId", clientMessageId)
        if (images.isNotEmpty()) {
            val arr = JSONArray()
            images.forEach { img ->
                arr.put(
                    JSONObject()
                        .put("type", "image")
                        .put("data", img.base64)
                        .put("mimeType", img.mimeType)
                )
            }
            body.put("images", arr)
        }
        return execute(req(ProtocolPaths.path("session-prompt", "id" to id), "POST", body), httpPrompt)
    }

    /** 文档附件：原始二进制上传到 hub，返回电脑上的绝对路径。 */
    fun upload(name: String, bytes: ByteArray): String {
        val encoded = URLEncoder.encode(name, "UTF-8")
        val request = Request.Builder()
            .url(cfg.baseUrl + ProtocolPaths.path("upload") + "?name=$encoded")
            .header("authorization", "Bearer ${cfg.token}")
            .method("POST", bytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        val obj = execute(request)
        val path = obj.optString("path")
        if (path.isBlank()) throw IOException(Strings.t("api.uploadNoPath"))
        return path
    }

    fun abort(id: String) {
        execute(req(ProtocolPaths.path("session-abort", "id" to id), "POST", JSONObject()))
    }

    /** 停止前先把这轮排队中的 steer/followUp 拿回来，塞回输入框。 */
    fun clearQueue(id: String): QueueSnapshot {
        val obj = execute(req(ProtocolPaths.path("session-queue-clear", "id" to id), "POST", JSONObject()))
        return queueSnapshotOf(obj)
    }

    /**
     * 撤回一条排队消息（ui-r17 T4）：`POST /v1/sessions/:id/queue/remove {kind,index}`，
     * 服务端用「clear → 改一项 → 按原顺序重投」实现，返回重投后的新队列。
     */
    fun queueRemove(id: String, kind: String, index: Int): QueueSnapshot {
        val body = JSONObject().put("kind", kind).put("index", index)
        return queueSnapshotOf(execute(req(ProtocolPaths.path("session-queue-remove", "id" to id), "POST", body)))
    }

    /**
     * 编辑一条排队消息（T4）：`POST /v1/sessions/:id/queue/update {kind,index,text}`，返回新队列。
     * 当前 UI 的「编辑」走「撤回 + 回填输入框」（见 AppViewModel.queueEdit），这条留给以后的原位编辑。
     */
    fun queueUpdate(id: String, kind: String, index: Int, text: String): QueueSnapshot {
        val body = JSONObject().put("kind", kind).put("index", index).put("text", text)
        return queueSnapshotOf(execute(req(ProtocolPaths.path("session-queue-update", "id" to id), "POST", body)))
    }

    /**
     * 读当前队列快照（queue-reorder-r1 Stage 3）：`GET /v1/sessions/:id/queue`，只读、不触发 clear/不 spawn。
     * 用于 409 `queue_conflict` 无 `error.data.current` 时的回退刷新（旧服务端 404 由调用方吞掉等下一帧）。
     */
    fun queueGet(id: String): QueueSnapshot =
        queueSnapshotOf(execute(req(ProtocolPaths.path("session-queue-get", "id" to id))))

    /**
     * 改序/切 kind（queue-reorder-r1 Stage 3）：`POST /v1/sessions/:id/queue/move`。
     * 请求体由纯函数 [queueMoveRequestBody] 生成，切 kind 时省略 `to.index`（服务端按保持原相对位置钳制）。
     */
    fun queueMove(id: String, body: QueueMoveRequest): QueueSnapshot {
        val to = JSONObject().put("kind", body.toKind)
        if (!body.omitIndex && body.toIndex != null) to.put("index", body.toIndex)
        val payload = JSONObject()
            .put("id", body.itemId)
            .put("from", JSONObject().put("kind", body.fromKind).put("index", body.fromIndex))
            .put("to", to)
        body.expectedVersion?.let { payload.put("expectedVersion", it) }
        body.opId?.takeIf { it.isNotBlank() }?.let { payload.put("opId", it) }
        return queueSnapshotOf(execute(req(ProtocolPaths.path("session-queue-move", "id" to id), "POST", payload)))
    }

    /**
     * `GET /v1/sessions/:id`（peek-mode-r1）：打开会话前拿「能不能连 `/events`」的结论。
     * 返回原始 JSON（`live` + 只增字段 `viewer`），解析与判定在 [peekState]（纯函数，单测）。
     * 这是一个**只读**端点：服务端不会因为这次请求 spawn 任何进程。
     */
    fun sessionDetail(id: String): JSONObject = execute(req(ProtocolPaths.path("session-detail", "id" to id)))

    /**
     * `GET /v1/subagents?session=<id>&agents=1&limit=N`（hub v0.36.0 只增字段 `agents[]`；
     * dispatch-r6 再只增 `caps[]`）：本会话子代理的清单 —— 徽标计数与面板行是**同一份快照**
     * （不在客户端另算），steer 入口的可用性只看同一份的 `caps`。
     * 解析与降级在 [subagentRuns]/[subagentCaps]（纯函数）；旧服务端没有 `agents`/`caps` ⇒ 空表。
     */
    fun subagents(id: String, limit: Int = SUBAGENT_PANEL_LIMIT): SubagentListing {
        val sid = URLEncoder.encode(id, "UTF-8")
        val obj = execute(req(ProtocolPaths.path("subagents") + "?session=$sid&agents=1&limit=$limit"))
        return SubagentListing(
            runs = subagentRuns(obj.optJSONArray("agents")),
            caps = subagentCaps(obj.optJSONArray("caps")),
        )
    }

    /**
     * `POST /v1/subagents/:runId/steer`（dispatch-r6 §2.1，body `{session, text}`）→ `202 {accepted, runId, channel}`。
     *
     * **只发一次**：不重试、不轮询、不重投（`execute` 一次 `newCall`）。失败码由 [HubHttpException] 带出
     * （`code` = HTTP 状态、`errorCode` = `error.code`），状态码 → 文案在 [subagentSteerReply]（纯函数）。
     */
    fun steerSubagent(runId: String, sessionId: String, text: String): JSONObject =
        execute(
            req(
                subagentSteerPath(runId),
                "POST",
                JSONObject().put("session", sessionId).put("text", text),
            )
        )

    /**
     * `GET /v1/sessions/:id/state`（PLAN dispatch-r7 §2.2）：只读判「这条会话还在不在跑」，
     * **非 live 不 spawn**。响应 `{state,live}` 只读不改 —— 这里只取 `live`，`state` 是服务端快照，
     * 客户端不用它改任何本地状态（`live:false` 只表示会话文件在、进程没跑）。
     *
     * `404 unknown_session`（磁盘上也找不到了）由 [HubHttpException] 带出，调用方按「真删」处理。
     * 每次流结束只发一次：不重试、不轮询。
     */
    fun state(id: String): SessionState =
        SessionState(live = execute(req(ProtocolPaths.path("session-state", "id" to id))).optBoolean("live", false))

    /**
     * `GET /v1/sessions/:id/state` 的索引字段（会话行 ⋮「复制会话索引信息」）：同一个只读端点，
     * **非 live 不 spawn**；保留 [state] 的判活语义（流结束探测只读 `live`）。
     * `404 unknown_session` 由 [HubHttpException] 带出，调用方按失败提示。
     */
    fun indexState(id: String): SessionIndexState {
        val obj = execute(req(ProtocolPaths.path("session-state", "id" to id)))
        val state = obj.optJSONObject("state") ?: JSONObject()
        return SessionIndexState(
            live = obj.optBoolean("live", false),
            sessionFile = state.optStringOrNull("sessionFile"),
            cwd = state.optStringOrNull("cwd"),
            name = state.optStringOrNull("name"),
            firstUserText = state.optStringOrNull("firstUserText"),
            model = sessionIndexModelOf(state),
            lastActivity = state.optStringOrNull("lastActivity"),
        )
    }

    /** `state.model` 兼容字符串与 `{provider,id}` 对象（web 口径同）；其他形状按无模型处理。 */
    private fun sessionIndexModelOf(state: JSONObject): SessionIndexModel? =
        when (val raw = state.opt("model")) {
            null, JSONObject.NULL -> null
            is String -> raw.takeIf { it.isNotEmpty() }?.let { SessionIndexModel.Text(it) }
            is JSONObject -> SessionIndexModel.ProviderId(
                provider = raw.optStringOrNull("provider"),
                id = raw.optStringOrNull("id"),
            ).takeIf { it.provider != null || it.id != null }
            else -> null
        }

    /** `POST /v1/sessions/:id/lease`：只续服务端活动时间，绝不 spawn；live=false 表示已被回收。 */
    fun lease(id: String): LeaseState {
        val obj = execute(req(ProtocolPaths.path("session-lease", "id" to id), "POST", JSONObject()))
        return LeaseState(
            live = obj.optBoolean("live", false),
            status = obj.optStringOrNull("status"),
        )
    }

    /**
     * 回答扩展 UI 对话框。body 三选一：`{value}` / `{confirmed}` / `{cancelled:true}`。
     * 未知或过期的 uiId 回 409 `unknown_ui_request`（HubHttpException.errorCode）。
     */
    fun answerUi(id: String, uiId: String, payload: JSONObject) {
        execute(req(ProtocolPaths.path("session-ui-answer", "id" to id, "uiId" to uiId), "POST", payload))
    }

    /**
     * 回答 sudo bridge 请求（`POST /v1/sessions/:id/bridge/:reqId`）。body 三选一：
     * `{confirmed:boolean}` / `{password:string}` / `{cancelled:true}`；成功 `{ok:true}` 不回显密码。
     * 未知/过期/已答回 409 `unknown_bridge_request`；会话已失效回 404；密码传输门 403 `insecure_bridge_transport`。
     */
    fun answerBridge(id: String, reqId: String, payload: JSONObject) {
        execute(req(ProtocolPaths.path("session-bridge-answer", "id" to id, "reqId" to reqId), "POST", payload))
    }

    fun stats(id: String): RemoteStats =
        statsFrom(execute(req(ProtocolPaths.path("session-stats", "id" to id))).optJSONObject("stats") ?: JSONObject())

    private fun statsFrom(s: JSONObject): RemoteStats {
        val tokens = s.optJSONObject("tokens")
        val usage = if (tokens == null) null else UsageInfo(
            input = tokens.optLong("input", 0),
            output = tokens.optLong("output", 0),
            cacheRead = tokens.optLong("cacheRead", 0),
            cacheWrite = tokens.optLong("cacheWrite", 0),
            totalTokens = tokens.optLong("total", 0),
        )
        val ctx = s.optJSONObject("contextUsage")?.let { c ->
            if (c.isNull("tokens") || c.isNull("percent")) null
            else ContextUsage(
                tokens = c.optLong("tokens", 0),
                contextWindow = c.optLong("contextWindow", 0),
                percent = c.optDouble("percent", 0.0),
            )
        }
        return RemoteStats(
            userMessages = s.optInt("userMessages", 0),
            assistantMessages = s.optInt("assistantMessages", 0),
            toolCalls = s.optInt("toolCalls", 0),
            totalMessages = s.optInt("totalMessages", 0),
            tokens = usage,
            costUsd = s.optDouble("cost", 0.0),
            contextUsage = ctx,
            // A1-c：只增字段，缺失/显式 null 都当「没有」（optDouble 对缺失键返回 NaN）。
            tokensPerSecond = s.optDouble("tokensPerSecond", Double.NaN).takeIf { !it.isNaN() },
            cacheHitRate = s.optDouble("cacheHitRate", Double.NaN).takeIf { !it.isNaN() },
        )
    }

    /**
     * `POST /v1/sessions/:id/command`：执行 pi 内置斜杠命令（native-slash-r1）。
     * 400 的错误码（`unsupported_native_command` / `invalid_command_args`…）由
     * [HubHttpException.errorCode] / [HubHttpException.hint] 带出，UI 直接显示 hint。
     */
    fun runNativeCommand(id: String, text: String): NativeCommandResult {
        val obj = execute(req(ProtocolPaths.path("session-command", "id" to id), "POST", JSONObject().put("text", text)))
        return NativeCommandResult(
            command = obj.optString("command"),
            message = obj.optStringOrNull("message"),
            text = obj.optStringOrNull("text"),
            stats = obj.optJSONObject("stats")?.let { statsFrom(it) },
            session = obj.optJSONObject("session")?.let { sessionFrom(it) },
            path = obj.optStringOrNull("path"),
            size = obj.optLong("size", 0L),
            model = obj.optStringOrNull("model"),
            name = obj.optStringOrNull("name"),
            level = obj.optStringOrNull("level"),
            removed = obj.optInt("removed", 0),
        )
    }

    /** `session` 对象 → [SessionItem]（fork / 建会话 / `/fork`、`/clone` 命令共用一份解析）。 */
    private fun sessionFrom(s: JSONObject): SessionItem = SessionItem(
        id = s.optString("id"),
        name = s.optStringOrNull("name"),
        preview = null,
        cwd = normalizeCwd(s.optStringOrNull("cwd")),
        model = s.optJSONObject("model")?.optString("id") ?: s.optStringOrNull("model"),
        updatedAt = null,
        createdAt = null,
        live = true,
        status = s.optStringOrNull("status"),
        lineage = parseLineage(s.optJSONObject("lineage")),
        cwdExists = s.optBoolean("cwdExists", true),
    )

    fun commands(): List<SlashCommand> {
        val arr = execute(req(ProtocolPaths.path("commands"))).optJSONArray("commands") ?: return emptyList()
        val out = ArrayList<SlashCommand>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val name = c.optString("name")
            if (name.isBlank()) continue
            val aliases = ArrayList<String>()
            c.optJSONArray("aliases")?.let { a -> for (j in 0 until a.length()) a.optString(j).takeIf { it.isNotBlank() }?.let { aliases += it } }
            // 只增字段 `subcommands`（slash-subcommand-r1）：字符串项或 `{value, description?}` 对象；
            // 非数组/脏项由 slashArgumentCandidates 同口径过滤（这里保留原始值，不提前 trim/去重）。
            val subcommands = c.optJSONArray("subcommands")?.let { a ->
                val rows = ArrayList<SlashSubcommand>(a.length())
                for (j in 0 until a.length()) {
                    when (val item = a.opt(j)) {
                        is String -> rows += SlashSubcommand(item)
                        is JSONObject -> {
                            val value = item.opt("value") as? String ?: continue
                            val desc = item.opt("description") as? String ?: ""
                            rows += SlashSubcommand(value, desc)
                        }
                    }
                }
                rows
            }
            out += SlashCommand(
                name = name.removePrefix("/"),
                description = c.optStringOrNull("description"),
                source = c.optStringOrNull("source") ?: "extension",
                aliases = aliases,
                // 老服务端没有这个字段 ⇒ 一律当可执行（与升级前一致）
                supported = c.optBoolean("supported", true),
                hint = c.optStringOrNull("hint"),
                usage = c.optStringOrNull("usage"),
                subcommands = subcommands,
            )
        }
        return out
    }

    /** 请求服务端压缩上下文（`POST /v1/sessions/:id/compact`）；会话须在跑（否则 404）。 */
    fun compact(id: String) {
        execute(req(ProtocolPaths.path("session-compact", "id" to id), "POST", JSONObject()))
    }

    /** 服务端生成 HTML 快照；空会话回 409 `nothing_to_export`。 */
    fun exportSession(id: String): ExportResult {
        val obj = execute(req(ProtocolPaths.path("session-export", "id" to id), "POST", JSONObject()))
        val path = obj.optString("path")
        if (path.isBlank()) throw IOException(Strings.t("api.exportNoPath"))
        return ExportResult(path = path, size = obj.optLong("size", 0))
    }

    /**
     * `GET /v1/files?path=` 流式下载到 [dest]（PLAN file-download-r1 §2.3）：8 KB 一块写盘，
     * **不再** `bytes()` 整块进内存（导出一个大 HTML 就能把手机 OOM 掉）。
     *
     * [sessionId] 非空时带上 `session=`：相对路径按该会话 cwd 解析，绝对路径也必须在 cwd 或上传目录内。
     * [onProgress] 每写一块回调一次（已写字节, 总字节；服务端没给 `content-length` 时总字节为 -1）。
     * 非 2xx 一律抛 [httpError]（`path_not_allowed` / `session_files_disabled` / `file_not_found` 都在错误码里）。
     */
    fun downloadTo(
        path: String,
        sessionId: String?,
        dest: java.io.File,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): java.io.File {
        val url = buildString {
            append(cfg.baseUrl).append(ProtocolPaths.path("files")).append("?path=").append(URLEncoder.encode(path, "UTF-8"))
            if (!sessionId.isNullOrBlank()) append("&session=").append(URLEncoder.encode(sessionId, "UTF-8"))
        }
        val request = Request.Builder()
            .url(url)
            .header("authorization", "Bearer ${cfg.token}")
            .build()
        val call = httpDownload.newCall(request)
        activeDownloadCall = call
        try {
            return call.execute().use { resp -> copyToFile(resp, dest, onProgress) }
        } finally {
            activeDownloadCall = null
        }
    }

    /**
     * 正在进行的下载调用：面板「取消下载」时 [cancelDownload] 关掉它。
     * 只断 socket 是不够的 —— 不断掉的话 8 KB 循环会一直读到文件尾（大文件「取消」了还在跑）。
     */
    @Volatile
    private var activeDownloadCall: Call? = null

    /** 取消当前下载（没有下载时无操作）。 */
    fun cancelDownload() {
        activeDownloadCall?.cancel()
    }

    private fun copyToFile(
        resp: okhttp3.Response,
        dest: java.io.File,
        onProgress: ((Long, Long) -> Unit)?,
    ): java.io.File {
        if (!resp.isSuccessful) {
            val raw = runCatching { resp.body?.string() }.getOrNull().orEmpty()
            throw httpError(resp.code, raw)
        }
        val body = resp.body ?: throw IOException(Strings.t("api.emptyBody"))
        val total = body.contentLength()
        dest.parentFile?.mkdirs()
        var written = 0L
        val buffer = ByteArray(8 * 1024)
        body.byteStream().use { input ->
            dest.outputStream().use { output ->
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                    output.write(buffer, 0, n)
                    written += n
                    onProgress?.invoke(written, total)
                }
            }
        }
        return dest
    }

    /**
     * 读取 `GET /v1/files?path=` 的原始字节（已发送/历史图片的 hub-only 预览用）。
     * 有界读取（[maxBytes] 闸，防服务端异常大响应把手机 OOM），非 2xx 抛 [httpError]（403/404 都在错误码里）。
     */
    fun readFileBytes(path: String, maxBytes: Long = MAX_ATTACHMENT_BYTES): ByteArray {
        val url = cfg.baseUrl + ProtocolPaths.path("files") + "?path=" + URLEncoder.encode(path, "UTF-8")
        val request = Request.Builder()
            .url(url)
            .header("authorization", "Bearer ${cfg.token}")
            .build()
        return httpDownload.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                val raw = runCatching { resp.body?.string() }.getOrNull().orEmpty()
                throw httpError(resp.code, raw)
            }
            val body = resp.body ?: throw IOException(Strings.t("api.emptyBody"))
            val declared = body.contentLength()
            if (declared > maxBytes) throw IOException(Strings.t("attach.read.tooLarge", "limit" to "${maxBytes / (1024L * 1024L)} MB"))
            readBounded(body.byteStream(), maxBytes)
        }
    }

    /**
     * 老接口（导出分享用）：内容落到 [dest] 并返回它。走 [downloadTo] 的流式路径，行为对调用方不变
     * （返回 File 而不是 ByteArray 是为了不再把整个 HTML 读进内存）。
     */
    fun download(path: String, dest: java.io.File): java.io.File = downloadTo(path, null, dest)

    /**
     * `GET /v1/files/list`（PLAN file-download-r1 §2.2）：列一层目录。
     * [root] 非空时必须是 `uploads`（列上传目录），否则用 [sessionId] 的会话 cwd。
     * 老服务端没有这个路由 → 404 [HubHttpException]，由 UI 提示「服务端 < 0.13.1，不支持文件浏览」。
     */
    fun listFiles(
        sessionId: String?,
        root: String?,
        dir: String?,
        includeHidden: Boolean = false,
    ): FileList {
        val query = fileListQuery(sessionId, root, dir, includeHidden)
        val obj = execute(req(ProtocolPaths.path("files-list") + "?" + query))
        val entries = ArrayList<FileEntry>()
        obj.optJSONArray("entries")?.let { arr ->
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val name = e.optString("name")
                if (name.isBlank()) continue
                entries += FileEntry(
                    name = name,
                    rel = e.optString("rel").ifBlank { name },
                    isDir = e.optBoolean("isDir", false),
                    size = e.optLong("size", 0L),
                    mtime = e.optStringOrNull("mtime"),
                )
            }
        }
        return FileList(
            root = obj.optString("root"),
            dir = obj.optString("dir"),
            // mobile-r14 #6：一级子目录的上一级就是根，服务端给的是 `parent: ""`（空串），
            // 旧代码走 optStringOrNull 把空串当成 null ⇒「上级」按钮永远置灰，回不到根。
            parent = if (obj.isNull("parent")) null else obj.optString("parent"),
            entries = entries,
            truncated = obj.optBoolean("truncated", false),
        )
    }

    fun rename(id: String, name: String) {
        execute(req(ProtocolPaths.path("session-name", "id" to id), "POST", JSONObject().put("name", name)))
    }

    fun delete(id: String) {
        execute(req(ProtocolPaths.path("session-delete", "id" to id) + "?delete=1", "DELETE"))
    }

    fun setThinking(id: String, level: String) {
        execute(req(ProtocolPaths.path("session-thinking-set", "id" to id), "POST", JSONObject().put("level", level)))
    }

    /** 切换会话模型；返回服务端回显的模型 id。 */
    fun setModel(id: String, provider: String, modelId: String): String {
        val obj = execute(
            req(ProtocolPaths.path("session-model", "id" to id), "POST", JSONObject().put("provider", provider).put("modelId", modelId))
        )
        return obj.optStringOrNull("model") ?: "$provider/$modelId"
    }

    fun extensions(): ExtensionsInfo {
        val obj = execute(req(ProtocolPaths.path("extensions")))
        return extensionsFrom(obj)
    }

    private fun extensionsFrom(obj: JSONObject): ExtensionsInfo {
        // `/v1/extensions` 用 `extensions`，`/v1/plugins` 的 hub 段用 `loaded`（同一形状）
        val arr = obj.optJSONArray("extensions") ?: obj.optJSONArray("loaded") ?: JSONArray()
        val list = ArrayList<HubExtension>(arr.length())
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            list += HubExtension(
                path = e.optString("path"),
                ok = e.optBoolean("ok"),
                error = e.optStringOrNull("error"),
            )
        }
        val extras = ArrayList<String>()
        obj.optJSONArray("extras")?.let { a -> for (i in 0 until a.length()) extras += a.optString(i) }
        return ExtensionsInfo(list, extras, obj.optString("source"))
    }

    /**
     * `GET /v1/plugins`（PLAN §3）。服务端没有这个路由（旧服务端回 4xx）时回退：
     * 用 `/v1/extensions` 填 hub 段，host 段为空，并标 `legacy=true`——面板据此显式标注「旧服务端」。
     */
    fun plugins(): PluginsInfo {
        val obj = runCatching { execute(req(ProtocolPaths.path("plugins"))) }.getOrElse { err ->
            if (err is HubHttpException && err.code in 400..499) {
                return PluginsInfo(
                    host = HostPlugins(),
                    hub = extensions(),
                    clientIntegrationPoints = emptyList(),
                    legacy = true,
                )
            }
            throw err
        }
        val points = ArrayList<ClientIntegrationPoint>()
        obj.optJSONArray("clientIntegrationPoints")?.let { a ->
            for (i in 0 until a.length()) {
                val p = a.optJSONObject(i) ?: continue
                points += ClientIntegrationPoint(
                    id = p.optString("id"),
                    name = p.optString("name").ifBlank { p.optString("id") },
                    source = p.optString("source"),
                )
            }
        }
        return PluginsInfo(
            host = hostPluginsFromPlain(jsonPlainOf(obj)),
            hub = obj.optJSONObject("hub")?.let { extensionsFrom(it) } ?: extensionsFrom(JSONObject()),
            clientIntegrationPoints = points,
        )
    }

    /**
     * `GET /v1/plugins/search?q=...`（插件管理：在这台主机的服务端搜索可安装插件）。
     * 旧服务端没有这个路由 → 404 [HubHttpException]，由调用方按错误文案提示。
     */
    fun pluginSearch(query: String): List<PluginSearchResult> {
        val path = ProtocolPaths.path("plugins-search") + "?q=" + URLEncoder.encode(query, "UTF-8")
        val obj = execute(req(path))
        val arr = obj.optJSONArray("results") ?: JSONArray()
        val out = ArrayList<PluginSearchResult>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val item = pluginSearchResultOf(
                source = o.optStringOrNull("source"),
                name = o.optStringOrNull("name"),
                kind = o.optStringOrNull("kind"),
                version = o.optStringOrNull("version"),
                description = o.optStringOrNull("description"),
            ) ?: continue
            out += item
        }
        return out
    }

    /** `POST /v1/plugins/install`：在这台主机上安装插件（body `{"source": source}`）。 */
    fun pluginInstall(source: String): JSONObject =
        execute(req(ProtocolPaths.path("plugins-install"), "POST", JSONObject().put("source", source)))

    /** `POST /v1/plugins/remove`：在这台主机上删除插件（body `{"source": source}`）。 */
    fun pluginRemove(source: String): JSONObject =
        execute(req(ProtocolPaths.path("plugins-remove"), "POST", JSONObject().put("source", source)))

    /**
     * 阻塞读取 SSE。边界（回放 → 实时）的权威帧是 data `{"type":"live"}`（契约 C-CONN §2）；
     * legacy `: live` 注释帧仍兼容。firstConnect=true 时边界之前的事件全部忽略（历史回放已由 /history 渲染）。
     *
     * `gap` 帧（C-CONN §4）**可能出现在边界之前**，因此不受边界过滤，一律走 [onGap]：
     * 它的语义是「服务端回放窗口已经滚掉你的 since，没有回放」，调用方据此归零游标 + 全量重拉历史。
     *
     * `onFrame` 每读到一行（含 `: ping` 注释帧与无 `id:` 行的 data 帧）回调一次，
     * 调用方据此做静默判死；`onCallStarted` 交出 okhttp Call，判死后主动 cancel 断链。
     *
     * 这是单会话流（`session-events`）入口；读循环本身在 [readSseStream]，全局流 [globalEvents] 共用。
     * [onReplay] 只在 `firstConnect=true` 时收到 `live` 边界之前的回放帧（seq + data 已解析）：
     * 调用方按身份去重续接，不能整段丢弃（快照与连流之间的增量/收尾只存在于回放里）。
     */
    suspend fun events(
        id: String,
        since: Long,
        firstConnect: Boolean,
        onLive: (since: Long?, epoch: String?, sessionsDigest: String?) -> Unit,
        onEvent: (Long, JSONObject) -> Unit,
        onGap: (JSONObject) -> Unit = {},
        onFrame: () -> Unit = {},
        onCallStarted: (Call) -> Unit = {},
        onReplay: (Long, JSONObject) -> Unit = { _, _ -> },
    ) = readSseStream(
        pathAndQuery = ProtocolPaths.path("session-events", "id" to id) + "?since=$since",
        firstConnect = firstConnect,
        onLive = onLive,
        onEvent = onEvent,
        onGap = onGap,
        onFrame = onFrame,
        onCallStarted = onCallStarted,
        onReplay = onReplay,
    )

    /**
     * 阻塞读取**全局**事件流（契约端点 id `global-events` → `GET /v1/events`，dispatch-r13 S-LIVE/A-LIVE）。
     *
     * 不依附任何会话（不 spawn、无 `since`/seq/回放）：连接先握手 `live` 边界（`: live` 注释 +
     * data `{"type":"live","epoch":null}`）与一帧 `live_sessions` 全量快照，随后只推
     * `session_live` / `live_sessions` / `session_added` / `session_deleted`。
     * 连接 / 超时 / 认证 / 解析全部复用 [readSseStream]；`firstConnect=true` 保证边界之后才交付帧。
     */
    suspend fun globalEvents(
        onLive: (since: Long?, epoch: String?, sessionsDigest: String?) -> Unit = { _, _, _ -> },
        onEvent: (Long, JSONObject) -> Unit,
        onGap: (JSONObject) -> Unit = {},
        onFrame: () -> Unit = {},
        onCallStarted: (Call) -> Unit = {},
    ) = readSseStream(
        pathAndQuery = ProtocolPaths.path("global-events"),
        firstConnect = true,
        onLive = onLive,
        onEvent = onEvent,
        onGap = onGap,
        onFrame = onFrame,
        onCallStarted = onCallStarted,
    )

    /** [events] / [globalEvents] 共用的 SSE 读循环（路径 + 查询串由调用方按契约拼好）。 */
    private suspend fun readSseStream(
        pathAndQuery: String,
        firstConnect: Boolean,
        onLive: (since: Long?, epoch: String?, sessionsDigest: String?) -> Unit,
        onEvent: (Long, JSONObject) -> Unit,
        onGap: (JSONObject) -> Unit,
        onFrame: () -> Unit,
        onCallStarted: (Call) -> Unit,
        onReplay: ((Long, JSONObject) -> Unit)? = null,
    ) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val selfJob = coroutineContext[kotlinx.coroutines.Job]
        fun cancelled() = selfJob?.isActive == false
        val request = Request.Builder()
            .url(cfg.baseUrl + pathAndQuery)
            .header("authorization", "Bearer ${cfg.token}")
            .header("accept", "text/event-stream")
            .build()
        // 服务端每 15 s 会发 `: ping` + `data:{"type":"heartbeat"}`。读超时只当兜底上界
        // （真正的 75 s 判死在调用方按帧时间戳做，那里能主动 cancel 并带 since 重连）。
        // **callTimeout 必须清零**（r12 U-2 真因）：它是**整次 call** 的硬上界，不是单次读的；
        // 继承主客户端的 `callTimeout(60s)` ⇒ 每条 SSE 订阅满 60 s 就被 OkHttp 当成超时掐断，
        // 长工具/插队窗口正好落在 60 s 之后，重连回放又会被 `firstConnect` 边界吃掉一段 ⇒
        // 「插队那句和这一轮后面的回答永远不出现」。0 = 不限时长，寿命交由心跳判死 + 取消来管。
        val sseClient = http.newBuilder()
            .readTimeout(90, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
        val call = sseClient.newCall(request)
        onCallStarted(call)
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val raw = runCatching { resp.body?.string() }.getOrNull().orEmpty()
                    val msg = runCatching {
                        JSONObject(raw).optJSONObject("error")?.optString("message")
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                    throw HubHttpException(resp.code, msg ?: "events HTTP ${resp.code}")
                }
                val source = resp.body?.source() ?: throw IOException("empty body")
                val parser = SseStreamParser(firstConnect)
                // 回放帧单独回调（默认整段丢弃，保持老调用方/全局流口径）；会话首连要拿去续接。
                parser.replaySink = if (onReplay != null) { seq, raw ->
                    runCatching { JSONObject(raw) }.getOrNull()?.let { onReplay(seq, it) }
                } else null
                while (true) {
                    // 协程被取消（切会话/新建对话）时阻塞读不会自己返回：这里主动退出（A2-P0-1）
                    if (cancelled()) break
                    val line = source.readUtf8Line() ?: break
                    onFrame()
                    when (val frame = parser.line(line)) {
                        null -> Unit
                        is SseStreamFrame.Live -> onLive(frame.since, frame.epoch, frame.sessionsDigest)
                        is SseStreamFrame.Gap ->
                            runCatching { JSONObject(frame.raw) }.getOrNull()?.let(onGap)
                        is SseStreamFrame.Event ->
                            runCatching { JSONObject(frame.raw) }.getOrNull()?.let { onEvent(frame.seq, it) }
                    }
                }
            }
        } catch (err: javax.net.ssl.SSLPeerUnverifiedException) {
            // SSE 有自己的 Call（要清 callTimeout）走不到 execute()：同样的 pin 失败口径在这里补上。
            throw tlsPinError(cfg.baseUrl, err)
        } finally {
            // 正常断开也要走：把阻塞中的 Call 一并 cancel，socket/IO 线程不会留在后台（A2-P0-1）。
            call.cancel()
        }
    }
}

/**
 * 一帧 SSE 的结算结果（契约 C-CONN §2/§4）。
 *
 * [Gap]/[Event] 只带 data 正文原文：本类**不碰 org.json**（JVM 单测里 android.jar 的 org.json 是桩，
 * 调方法即抛），JSONObject 解析留在 [Api.events] 的读循环里。
 */
internal sealed interface SseStreamFrame {
    /**
     * 边界建立：data `{"type":"live","since":…,"epoch":…}`（权威）或 legacy 注释 `: live`。
     *
     * [since]/[epoch] 是契约 C-CONN §2 的命名空间字段（`docs/PROTOCOL.md`「命名空间」：`live.epoch`
     * 变了 = 服务端换了 seq 命名空间 ⇒ 客户端必须把游标归零）。老服务端/legacy 注释帧不给 ⇒ 诚实 null
     * （不编造；调用方见 [planEpochReset]）。
     */
    data class Live(
        val since: Long? = null,
        val epoch: String? = null,
        /** 全局流 `live` 边界帧的会话摘要（契约 `connection.globalStream.cursorField`；无则 null）。 */
        val sessionsDigest: String? = null,
    ) : SseStreamFrame

    /** 回放窗口已滚掉客户端游标（`{"type":"gap",…}`）：无回放，调用方必须归零游标 + 全量重拉。 */
    data class Gap(val raw: String) : SseStreamFrame

    /** 边界之后的事件（含无 `id:` 的心跳帧，seq = -1）。 */
    data class Event(val seq: Long, val raw: String) : SseStreamFrame
}

/**
 * SSE 行 → 帧（纯逻辑：无 OkHttp、无 org.json，JUnit 直接喂行文本）。
 *
 * - 边界（契约 C-CONN §2）：data `{"type":"live"}` 是**权威**边界；注释帧 `: live` 只作 legacy 兼容
 *   （SSE 的注释帧是可选实现细节，不能当唯一判据）。firstConnect=false 时一开始就在边界后（历史已由 /history 渲染）。
 * - `gap`（C-CONN §4）：出现在边界**之前**也必须交付，所以 gap 判定在边界过滤之外——否则客户端会静默丢一段。
 * - 边界之前的普通 data 帧（历史回放）丢弃；`id:` 只对它后面那帧有效。
 */
internal class SseStreamParser(firstConnect: Boolean) {
    private var boundarySeen = !firstConnect
    private val data = StringBuilder()
    private var eventId = -1L

    /** 首连回放帧的接收口（null = 边界前事件整段丢弃，默认口径）。 */
    var replaySink: ((Long, String) -> Unit)? = null

    /** 喂一行（不含换行符）；帧在空行（SSE 分帧行）处结算，每行最多结算一帧。 */
    fun line(line: String): SseStreamFrame? = when {
        line.isEmpty() -> endFrame()
        line.startsWith(":") -> commentFrame(line)
        line.startsWith("id:") -> {
            eventId = line.substring(3).trim().toLongOrNull() ?: -1L
            null
        }
        line.startsWith("data:") -> {
            data.append(line.substring(5).trim())
            null
        }
        // `event:` / `retry:` 等：契约不发，老客户端口径是忽略未知字段，不破坏后续帧。
        else -> null
    }

    private fun commentFrame(line: String): SseStreamFrame? {
        if (boundarySeen || !line.contains("live")) return null
        boundarySeen = true
        // legacy 注释帧没有 data 正文 ⇒ 两个字段都缺失
        return SseStreamFrame.Live(since = null, epoch = null)
    }

    private fun endFrame(): SseStreamFrame? {
        val seq = eventId
        eventId = -1L
        if (data.isEmpty()) return null
        val raw = data.toString()
        data.setLength(0)
        when (sseFrameType(raw)) {
            // 帧类型名来自契约生成物（decouple-r3 A2）：改名从这里红，不在客户端静默失配。
            ProtocolGenerated.GAP_FRAME -> return SseStreamFrame.Gap(raw) // 边界前也要交付
            ProtocolGenerated.BOUNDARY_FRAME -> {
                boundarySeen = true
                return SseStreamFrame.Live(
                    since = sseLongField(raw, "since"),
                    epoch = sseStringField(raw, "epoch")?.takeIf { it.isNotBlank() },
                    sessionsDigest = sseStringField(raw, "sessionsDigest")?.takeIf { it.isNotBlank() },
                )
            }
            else -> return if (boundarySeen) {
                SseStreamFrame.Event(seq, raw)
            } else {
                replaySink?.invoke(seq, raw)
                null
            }
        }
    }
}

/**
 * 取一帧 data 正文的**顶层**字符串字段 [name] 的值；非对象/非法 JSON/无该键/值不是字符串 ⇒ null。
 *
 * 为什么手扫而不用 org.json：单测要直接调本函数（见 [SseStreamParser]）；只认契约发得出来的形状
 * （顶层字段）：嵌套同名键、字符串值里的 `"type"` 都不会误命中，只线性扫一遍字符。
 */
internal fun sseStringField(raw: String, name: String): String? =
    sseTopLevelField(raw, name)?.takeIf { it.quoted }?.text

/** 顶层**数字**字段（`since` 这类）；带引号的字符串/非数字 ⇒ null（不编造）。 */
internal fun sseLongField(raw: String, name: String): Long? =
    sseTopLevelField(raw, name)?.takeIf { !it.quoted }?.text?.toLongOrNull()

/** 取一帧 data 正文的顶层 `"type"` 值；非对象/非法 JSON/无 type ⇒ null（调用方当普通帧处理）。 */
internal fun sseFrameType(raw: String): String? = sseStringField(raw, "type")

/**
 * 取一帧 data 正文顶层 `"name":["a","b"]` 的字符串数组（契约 `health.capabilities`）。
 * 与 [sseStringField] 同一套手扫口径（不碰 org.json，JVM 单测可直调）：缺失/非数组/非法⇒ null；
 * 数组内的非字符串元素跳过（不把坏值当能力位）。
 */
internal fun sseStringArrayField(raw: String, name: String): List<String>? {
    var depth = 0
    var i = 0
    while (i < raw.length) {
        val c = raw[i]
        if (c == '"') {
            val end = stringEnd(raw, i + 1)
            if (end < 0) return null
            val token = raw.substring(i + 1, end)
            i = end + 1
            if (depth != 1 || token != name) continue
            var j = i
            while (j < raw.length && raw[j].isWhitespace()) j++
            if (j >= raw.length || raw[j] != ':') continue
            j++
            while (j < raw.length && raw[j].isWhitespace()) j++
            if (j >= raw.length || raw[j] != '[') return null
            val out = ArrayList<String>()
            var k = j + 1
            while (k < raw.length) {
                while (k < raw.length && (raw[k].isWhitespace() || raw[k] == ',')) k++
                if (k >= raw.length) return null
                if (raw[k] == ']') return out
                if (raw[k] == '"') {
                    val valueEnd = stringEnd(raw, k + 1)
                    if (valueEnd < 0) return null
                    out.add(raw.substring(k + 1, valueEnd))
                    k = valueEnd + 1
                    continue
                }
                // 数组里出现非字符串元素：跳过一个裸 token（不当作能力位）
                var skip = k
                while (skip < raw.length && raw[skip] != ',' && raw[skip] != ']' && raw[skip] != '"') skip++
                if (skip == k) return null
                k = skip
            }
            return null
        }
        when (c) {
            '{', '[' -> depth++
            '}', ']' -> depth--
        }
        i++
    }
    return null
}

private data class SseField(val text: String, val quoted: Boolean)

/** 顶层字段的原始值：[quoted] 区分 `"live"`（字符串）与 `90`（数字/bare）。 */
private fun sseTopLevelField(raw: String, name: String): SseField? {
    var depth = 0
    var i = 0
    while (i < raw.length) {
        val c = raw[i]
        if (c == '"') {
            val end = stringEnd(raw, i + 1)
            if (end < 0) return null
            val token = raw.substring(i + 1, end)
            i = end + 1
            if (depth != 1) continue
            var j = i
            while (j < raw.length && raw[j].isWhitespace()) j++
            if (j >= raw.length || raw[j] != ':') continue
            if (token != name) continue
            j++
            while (j < raw.length && raw[j].isWhitespace()) j++
            if (j >= raw.length) return null
            if (raw[j] == '"') {
                val valueEnd = stringEnd(raw, j + 1)
                if (valueEnd < 0) return null
                return SseField(raw.substring(j + 1, valueEnd), quoted = true)
            }
            var k = j
            while (k < raw.length && raw[k] != ',' && raw[k] != '}' && !raw[k].isWhitespace()) k++
            return SseField(raw.substring(j, k), quoted = false)
        }
        when (c) {
            '{', '[' -> depth++
            '}', ']' -> depth--
        }
        i++
    }
    return null
}

/**
 * `live.epoch` 变了该怎么办（契约 C-CONN §2；纯函数，单测 `EpochResetTest`）。
 *
 * 返回这帧 live 之后该用的游标：
 * - 新 `epoch` 非空且与上次不同（含**首次**拿到非空）⇒ `0`：服务端换了 seq 命名空间（hub 重启 /
 *   会话对象重建），旧游标对新命名空间毫无意义，必须归零（后续重连带 `since=0` 重新订阅窗口）；
 * - 同 epoch ⇒ [lastSeq] 原样（正常重连不能反复要窗口）；
 * - 新帧缺 epoch（老服务端 / legacy 注释帧）⇒ [lastSeq] 原样（缺字段不能当「变了」乱归零）。
 */
internal fun planEpochReset(prevEpoch: String?, nextEpoch: String?, lastSeq: Long): Long {
    val next = nextEpoch?.takeIf { it.isNotBlank() } ?: return lastSeq
    val prev = prevEpoch?.takeIf { it.isNotBlank() }
    return if (next == prev) lastSeq else 0L
}

/** [raw] 中从 [start] 起找未转义的 `"` 下标；没找到返回 -1（非法 JSON ⇒ 该帧当普通帧忽略）。 */
private fun stringEnd(raw: String, start: Int): Int {
    var k = start
    while (k < raw.length) {
        when (raw[k]) {
            '\\' -> k += 2
            '"' -> return k
            else -> k++
        }
    }
    return -1
}

/**
 * 工具参数 → 展示文本：只有一个 `command` 键时直接给命令本体（与网页 `toolInputText` 同口径），
 * 其余形状给缩进 JSON。契约已下发 `toolCalls[].args`（R9 P1-2），缺字段时返回空串。
 * 顶层函数（不是 [Api] 方法）：历史解析与 SSE `tool_start` 两处都要用。
 */
internal fun toolArgsText(raw: Any?): String {
    if (raw == null || raw == JSONObject.NULL) return ""
    val obj = when (raw) {
        is JSONObject -> raw
        is String -> {
            val s = raw.trim()
            if (s.isEmpty()) return ""
            runCatching { JSONObject(s) }.getOrNull() ?: return s
        }
        else -> return raw.toString()
    }
    if (obj.length() == 1 && obj.opt("command") is String) return obj.optString("command")
    return obj.toString(2)
}

fun parseUsage(obj: JSONObject?): UsageInfo? {
    if (obj == null) return null
    // pi 的 usage.cost 是对象；契约里的 SSE usage 写的是数字，两种都吃。
    val cost = obj.optJSONObject("cost")?.optDouble("total", 0.0) ?: obj.optDouble("cost", 0.0)
    return UsageInfo(
        input = obj.optLong("input", 0),
        output = obj.optLong("output", 0),
        cacheRead = obj.optLong("cacheRead", 0),
        cacheWrite = obj.optLong("cacheWrite", 0),
        reasoning = obj.optLong("reasoning", 0),
        totalTokens = obj.optLong("totalTokens", 0),
        costUsd = cost,
    )
}

internal fun JSONObject.optStringOrNull(name: String): String? =
    if (isNull(name)) null else optString(name).takeIf { it.isNotEmpty() }

/** 缺失/`null` 一律 null（不用 0 冒充：`turnIndex:0` 是合法值）。 */
private fun JSONObject.optIntOrNull(name: String): Int? =
    if (isNull(name)) null else optInt(name)

/** 会话行的嵌套 `lineage` 对象 → [SessionLineage]；父/子都没有时返回 null（不占位置）。 */
private fun parseLineage(o: JSONObject?): SessionLineage? {
    if (o == null) return null
    val children = ArrayList<String>()
    o.optJSONArray("childIds")?.let { arr ->
        for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { children += it }
    }
    val lineage = SessionLineage(
        parentId = o.optStringOrNull("parentId"),
        childIds = children,
        relation = o.optStringOrNull("relation"),
        source = o.optStringOrNull("source"),
        at = o.optStringOrNull("at"),
        depth = o.optInt("depth", 0),
        goal = o.optStringOrNull("goal"),
        kind = o.optStringOrNull("kind"),
    )
    return lineage.takeIf { !it.isEmpty }
}

/**
 * `get_entries` 的一条 → [SessionEntry]（dispatch-r8 A2）。没有 `id` 的记录**跳过**（游标要靠它，
 * 服务端也不可能给出无 id 的条目），预览只做字段投影（正文首行 ≤60 字 + `…`）。
 */
internal fun sessionEntryOf(o: JSONObject): SessionEntry? {
    val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
    return SessionEntry(
        id = id,
        type = o.optString("type").ifBlank { "entry" },
        preview = entryTextPreview(o),
        raw = o.toString(),
    )
}

/**
 * 条目的一行摘要：`message.content` 的文本块（字符串或 `[{type:"text",text}]`）首行；
 * 压缩摘要 / 被放弃分支摘要取 `summary` 字段；都没有 ⇒ 空串（列表只显示类型标签，不编内容）。
 */
private fun entryTextPreview(o: JSONObject): String {
    val text = when (val content = o.optJSONObject("message")?.opt("content")) {
        is String -> content
        is JSONArray -> (0 until content.length()).mapNotNull { i ->
            content.optJSONObject(i)?.takeIf { it.optString("type") == "text" }?.optString("text")
        }.joinToString(" ")
        else -> o.optString("summary")
    }
    val line = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return ""
    return if (line.length > ENTRY_PREVIEW_MAX) line.take(ENTRY_PREVIEW_MAX) + "…" else line
}

/** 预览单行上限（字）：超出截断加 `…`，只读列表一行放得下。 */
internal const val ENTRY_PREVIEW_MAX = 60

/**
 * `/v1/sessions` 与 `session_added` 广播里的一行会话（形状相同，[SessionItem.lineage] 一起解析）。
 * 老服务端只有平铺 `parentId`/`handedOffTo`（那时候只由 `handoffs.json` 写出来 = 交接）⇒ 兜底成
 * `relation:handoff` / `source:hub`，别让升级中的两端把已有血缘画丢。
 */
internal fun sessionRowOf(s: JSONObject): SessionItem = SessionItem(
    id = s.optString("id"),
    name = s.optStringOrNull("name"),
    preview = s.optStringOrNull("preview"),
    cwd = normalizeCwd(s.optStringOrNull("cwd")),
    // 旧服务端会把整份 model 对象塞进这里（客户端 optString 会拿到 JSON 文本），兜底成 provider/id
    model = s.optJSONObject("model")?.let { m ->
        listOf(m.optString("provider"), m.optString("id")).filter { it.isNotBlank() }.joinToString("/")
            .ifBlank { null }
    } ?: s.optStringOrNull("model"),
    updatedAt = s.optStringOrNull("updatedAt"),
    createdAt = s.optStringOrNull("createdAt"),
    live = s.optBoolean("live"),
    status = s.optStringOrNull("status"),
    lastStatus = s.optStringOrNull("lastStatus"),
    inactive = s.optBoolean("inactive", false),
    // 旧服务端没有 liveness / parked / isStreaming / isCompacting：按缺省值降级（不编造状态）。
    liveness = normalizeLiveness(s.optStringOrNull("liveness")),
    parked = s.optBoolean("parked", false),
    isStreaming = s.optBoolean("isStreaming", false),
    isCompacting = s.optBoolean("isCompacting", false),
    lineage = parseLineage(s.optJSONObject("lineage"))
        ?: s.optStringOrNull("parentId")?.let {
            SessionLineage(parentId = it, relation = "handoff", source = "hub")
        },
    cwdExists = s.optBoolean("cwdExists", true),
)

/**
 * `/v1/update` 里的一段版本说明：[version] 缺了就当没给（null），不编造版本号；
 * `items` 不是数组/元素为空时跳过 —— 旧服务端可能根本没有这三个字段。
 */
private fun releaseNotes(o: JSONObject?): ReleaseNotes? {
    if (o == null) return null
    val version = o.optStringOrNull("version") ?: return null
    val items = ArrayList<String>()
    val arr = o.optJSONArray("items")
    if (arr != null) {
        for (i in 0 until arr.length()) {
            arr.optString(i).takeIf { it.isNotBlank() }?.let { items += it }
        }
    }
    return ReleaseNotes(
        version = version,
        date = o.optStringOrNull("date"),
        title = o.optStringOrNull("title"),
        items = items,
    )
}

private fun releaseNotesList(arr: JSONArray?): List<ReleaseNotes> {
    if (arr == null) return emptyList()
    val out = ArrayList<ReleaseNotes>(arr.length())
    for (i in 0 until arr.length()) {
        releaseNotes(arr.optJSONObject(i))?.let { out += it }
    }
    return out
}

/**
 * 「已读时间戳」表（PLAN ui-r11 E2）：会话 id → 本地已读的 epoch millis（抽屉三态图标据此判未读）。
 * 会话可能成千上万，表必须封顶，只留最近读过的 [READ_AT_MAX_ENTRIES] 条。
 *
 * 与 [encodeDrafts] 同一套手写编码（`key \t 毫秒`，键里的 `\` / `\n` / `\t` / `\r` 转义）：
 * `org.json` 在 JVM 单测里是空桩，纯字符串才能离线测。
 */
internal const val READ_AT_MAX_ENTRIES = 200

internal fun encodeReadAt(map: Map<String, Long>): String {
    if (map.isEmpty()) return ""
    val kept = map.entries
        .filter { it.key.isNotBlank() && it.value > 0L }
        .sortedByDescending { it.value }
        .take(READ_AT_MAX_ENTRIES)
        .sortedBy { it.key }
    return kept.joinToString("\n") { (k, v) -> "${escapeLineField(k)}\t$v" }
}

internal fun decodeReadAt(raw: String): Map<String, Long> {
    if (raw.isBlank()) return emptyMap()
    val out = LinkedHashMap<String, Long>()
    for (line in raw.split("\n")) {
        val i = line.indexOf('\t')
        if (i <= 0) continue
        val key = unescapeLineField(line.substring(0, i))
        val ms = line.substring(i + 1).trim().toLongOrNull() ?: continue
        if (key.isNotEmpty() && ms > 0L) out[key] = ms
    }
    return out
}

/** 一键已读：把所有会话记成已读（时间戳取 max(now, 该会话 updatedMs, 旧值)，旧值不倒退），纯函数便于单测。 */
internal fun withAllReadAt(
    map: Map<String, Long>,
    sessions: List<Pair<String, Long>>,
    nowMs: Long,
): Map<String, Long> {
    var out = map
    for ((id, updatedMs) in sessions) {
        val key = id.trim()
        if (key.isEmpty()) continue
        val prev = out[key] ?: 0L
        out = withReadAt(out, key, maxOf(nowMs, updatedMs, prev))
    }
    return out
}

/** 定期清理会话未读的档位（天；0 = 不自动清理）。只认 0/1/7/30，坏值回落 0。 */
internal val UNREAD_CLEAR_DAY_OPTIONS = listOf(0, 1, 7, 30)
internal fun normalizeUnreadClearDays(value: Int): Int =
    if (value in UNREAD_CLEAR_DAY_OPTIONS) value else 0

internal const val UNREAD_CLEAR_DAY_MS = 86_400_000L

/**
 * 定期清理是否到期（纯函数）：intervalDays<=0 或从未启动（lastClearMs<=0）都不触发；
 * 跨过 intervalDays 天即到期（now 往前调也不触发，结果确定）。
 */
internal fun unreadClearDue(lastClearMs: Long, intervalDays: Int, nowMs: Long): Boolean {
    if (intervalDays <= 0 || lastClearMs <= 0L) return false
    return nowMs >= lastClearMs && nowMs - lastClearMs >= intervalDays * UNREAD_CLEAR_DAY_MS
}

/** 记一条已读时间戳（纯函数：调用方负责落盘）。空 id 忽略；超上限丢最早的。 */
internal fun withReadAt(map: Map<String, Long>, id: String, nowMs: Long): Map<String, Long> {
    val key = id.trim()
    if (key.isEmpty()) return map
    val next = LinkedHashMap(map)
    next[key] = nowMs
    if (next.size <= READ_AT_MAX_ENTRIES) return next
    return next.entries
        .sortedByDescending { it.value }
        .take(READ_AT_MAX_ENTRIES)
        .sortedBy { it.key }
        .associateTo(LinkedHashMap()) { it.key to it.value }
}

// 行式键值转义（原 escapeReadAt/unescapeReadAt）已收敛到 JsonText.kt：escapeLineField/unescapeLineField。

/** 主题三档（PLAN update-settings-r1 §2.7 P0-2）：`system` = 跟随系统深浅色。 */
const val THEME_MODE_SYSTEM = "system"
const val THEME_MODE_LIGHT = "light"
const val THEME_MODE_DARK = "dark"

/** 语言三档（i18n-r1 §0.1，两端同值）：`follow` = 跟随系统，`zh-CN` / `en` 固定。 */
const val LOCALE_MODE_FOLLOW = "follow"
const val LOCALE_MODE_ZH_CN = "zh-CN"
const val LOCALE_MODE_EN = "en"

/**
 * 执行中发送方式（r11-boot-steer 契约 B）：`steer` = 立即插队（默认，pi TUI 原生语义），
 * `followUp` = 等这一轮说完再发（旧行为，留作显式切换）。服务端 `readStreamingBehavior` 只认这两个值。
 */
const val STREAMING_SEND_STEER = "steer"
const val STREAMING_SEND_FOLLOW_UP = "followUp"

/** 坏值/缺省一律按 `steer`（插队）：多端默认语义一致，配置损坏不该悄悄退回排队。 */
internal fun normalizeStreamingSendMode(value: String?): String =
    if (value == STREAMING_SEND_FOLLOW_UP) STREAMING_SEND_FOLLOW_UP else STREAMING_SEND_STEER

class Prefs(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("pi-hub", Context.MODE_PRIVATE)
    /** 令牌类敏感值走 Keystore 加密（同一份 prefs 文件，键名不变）。 */
    private val secrets = SecretStore(context)
    /**
     * 获得共享的用户数据块（[ScopedKv] 的最小适配）：`HostScopedPrefs` 只认这 7 个方法，
     * 所以纯逻辑能在 JVM 单测里用内存假块跑（见 `HostPrefsIsolationTest`）。
     */
    private val kv = object : ScopedKv {
        override fun contains(key: String): Boolean = p.contains(key)
        override fun getString(key: String): String = p.getString(key, "") ?: ""
        override fun putString(key: String, value: String) {
            p.edit().putString(key, value).apply()
        }
        override fun getStringSet(key: String): Set<String> = p.getStringSet(key, emptySet())?.toSet() ?: emptySet()
        override fun putStringSet(key: String, value: Set<String>) {
            p.edit().putStringSet(key, value).apply()
        }
        override fun allKeys(): Set<String> = p.all.keys.toSet()
        override fun remove(key: String) {
            p.edit().remove(key).apply()
        }
    }
    /**
     * 统一按主机分域层（user-todo-20261222 R6，唯一落点 [HostScopedPrefs]）：所有 [PrefScope.HOST]
     * 键（最近路径/草稿/置顶/分组/已读/过程折叠/pendingModel/工作区…）都只能经它读写，不再直接摸 p。
     */
    private val scoped = HostScopedPrefs(
        kv = kv,
        hostId = { activeHostIdOrNull() },
        hostCount = { hosts.size },
        firstHostId = { hosts.firstOrNull()?.id },
    )

    init {
        // 单主机时代 → 主机档案（PLAN r13 C4）：在 ViewModel 读 configured/baseUrl 之前跑完。
        migrateLegacyHostIfNeeded()
        // 地址表也改成每主机一份（r13 复核 P1-1）：legacy 全局表要搬给激活主机，否则切主机后地址串台。
        migrateLegacyHostAddressesIfNeeded()
    }

    /** 主机档案（r13 C4）：prefs 键 `hosts` 是一份 JSON 数组（见 [encodeHosts] / [decodeHosts]）。 */
    var hosts: List<HostProfile>
        get() = decodeHosts(p.getString(HOSTS_KEY, ""))
        set(v) {
            p.edit().putString(HOSTS_KEY, encodeHosts(v)).apply()
            // 建主机/改档案也是写入路径（r14 H-4，r13 复核 P2-d）：启动时还没有主机的那次迁移只能保留
            // legacy 地址键，后来才由首连页/配对建出主机时没人再搬 ⇒ 老表成孤儿。这里补一次幂等迁移
            // （成功才删 legacy，失败下次写入再试；`[]` = 删到 0 台，没什么可搬。）
            // 包 runCatching：搬迁出错不能把刚写进去的主机档案连带弄丢（legacy 键还在，下次再试）。
            if (v.isNotEmpty()) runCatching { migrateLegacyHostAddressesIfNeeded() }
        }

    /** 当前激活主机的 id；空串 = 一台都没有（首次连接页）。 */
    var activeHost: String
        get() = p.getString(ACTIVE_HOST_KEY, "") ?: ""
        set(v) = p.edit().putString(ACTIVE_HOST_KEY, v).apply()

    /** 生效主机：`activeHost` 指向的主机，id 失效时退到列表第一台（配置不至于整份变空）。 */
    fun activeHostProfile(): HostProfile? = activeHostOf(hosts)

    /** 名单里挑生效主机（单一拼写：[activeHostProfile] 与 [hostScope] 共用）。 */
    private fun activeHostOf(list: List<HostProfile>): HostProfile? =
        list.firstOrNull { it.id == activeHost } ?: list.firstOrNull()

    /**
     * 一次读 hosts 拿两样东西：激活主机 id + 主机台数。
     * 身份键的 legacy 回落要靠台数判定（只有一台才允许回落），分开取会把同一份 JSON 解两遍。
     */
    private fun hostScope(): Pair<String?, Int> {
        val list = hosts
        return activeHostOf(list)?.id to list.size
    }

    /**
     * 访问令牌按主机分开存（r13 C4）：`token.<id>`；设备令牌同样 `deviceToken.<id>`（SecretStore）。
     * r13-fixups R13-2 起主令牌也走 SecretStore（同一份 prefs 文件、键名不变，值一律 `enc:v1:` 密文）。
     */
    fun hostToken(id: String): String = secrets.read("token.$id")
    fun hostDeviceToken(id: String): String = secrets.read("deviceToken.$id")

    /** 该主机的主令牌（PLAN host-settings-r1 §2.1）：详情页「令牌（高级/回退）」按需读一次，不进 UiState。 */
    fun hostTokenOf(hostId: String): String = hostToken(hostId)

    /** 该主机的设备令牌（配对凭据）；空 = 这台没配对过。 */
    fun hostDeviceTokenOf(hostId: String): String = hostDeviceToken(hostId)

    /**
     * 写该主机的主令牌（`token.<id>`，SecretStore 密文）。激活主机重建 api 由调用方
     * （[AppViewModel.setHostTokenFor]）负责：Prefs 不认识网络层。
     */
    fun setHostToken(hostId: String, token: String) {
        if (hostId.isBlank()) return
        secrets.write("token.$hostId", token.trim())
    }

    /**
     * 配对成功落盘（PLAN host-settings-r1 §2.1）：`deviceId.<id>` / `deviceName.<id>` / `pairedAt.<id>`
     * 与 `deviceToken.<id>`（SecretStore）四键一起写，**只**动这一台。
     */
    fun saveHostPairing(hostId: String, deviceId: String, deviceToken: String, deviceName: String, pairedAt: Long) {
        if (hostId.isBlank()) return
        p.edit()
            .putString(PrefsKeys.scoped("deviceId", hostId), deviceId)
            .putString(PrefsKeys.scoped("deviceName", hostId), deviceName)
            .putLong(PrefsKeys.scoped("pairedAt", hostId), pairedAt)
            .apply()
        secrets.write(PrefsKeys.scoped("deviceToken", hostId), deviceToken.trim())
    }

    /**
     * 该主机的 TLS 证书指纹（PLAN tls-pinning-r1 §2）：键 `tlsFingerprint.<id>`，服务端 `AB:CD:…` 原样存，
     * 空 = 该主机不 pin（没走 TLS / 公网反代）。指纹是公开值，不加密。
     */
    fun tlsFingerprint(hostId: String): String =
        p.getString(PrefsKeys.scoped("tlsFingerprint", hostId), "") ?: ""

    /** 写该主机的 TLS 指纹（配对成功时由调用方给；非配对路径不改，见 PLAN §2「指纹变更」）。 */
    fun setTlsFingerprint(hostId: String, raw: String) {
        if (hostId.isBlank()) return
        p.edit().putString(PrefsKeys.scoped("tlsFingerprint", hostId), raw.trim()).apply()
    }

    /** 解除配对：只清这一台的三键 + TLS 指纹 + 设备令牌（主令牌保留：那是「高级/回退」手工填的）。 */
    fun clearHostPairing(hostId: String) {
        if (hostId.isBlank()) return
        clearHostIdentity(hostId)
        secrets.write(PrefsKeys.scoped("deviceToken", hostId), "")
    }

    /** 激活主机 id（没有主机时 null）；身份三键与主令牌都用它做键名后缀。 */
    private fun activeHostIdOrNull(): String? = activeHostProfile()?.id

    /** 身份键名：有主机 ⇒ `<base>.<hostId>`，没有主机 ⇒ legacy `<base>`（见 [PrefsKeys.scoped]）。 */
    private fun identityKey(base: String): String = PrefsKeys.scoped(base, activeHostIdOrNull())

    /** 读身份键：本主机的键为空**且只有一台主机**时**只读**回落 legacy 键（永不写回，legacy 值留给旧 APK）。 */
    private fun identityString(base: String): String {
        val (hostId, hostCount) = hostScope()
        val scoped = p.getString(PrefsKeys.scoped(base, hostId), "") ?: ""
        if (!PrefsKeys.shouldReadLegacy(hostId, scoped.isEmpty(), hostCount)) return scoped
        return p.getString(base, "") ?: ""
    }

    /** 同 [identityString]，Long 版：0 视为「该主机没这个值」⇒ 单主机时回落 legacy。 */
    private fun identityLong(base: String): Long {
        val (hostId, hostCount) = hostScope()
        val scoped = p.getLong(PrefsKeys.scoped(base, hostId), 0L)
        if (!PrefsKeys.shouldReadLegacy(hostId, scoped == 0L, hostCount)) return scoped
        return p.getLong(base, 0L)
    }

    /** 按**指定**主机读身份键（host-settings-r1 §2.1）：口径同 [identityString]，目标主机由调用方给。 */
    private fun hostScopedString(hostId: String, base: String): String {
        val scoped = p.getString(PrefsKeys.scoped(base, hostId), "") ?: ""
        if (!PrefsKeys.shouldReadLegacy(hostId, scoped.isEmpty(), hosts.size)) return scoped
        return p.getString(base, "") ?: ""
    }

    /** 按主机分域的多行路径键（dispatch-r11 H1）：薄委托到 [HostScopedPrefs.lines]（唯一落点在 HostPrefs.kt）。 */
    private fun scopedLines(base: String): List<String> = scoped.lines(base)

    /** 同 [scopedLines]，`StringSet` 版（`hiddenWorkspaces` / `collapsedWorkspaces`）：委托 [HostScopedPrefs.pathSet]。 */
    private fun scopedPathSet(base: String): Set<String> = scoped.pathSet(base)

    /** 同 [hostScopedString]，Long 版：0 视为「该主机没这个值」⇒ 单主机时回落 legacy。 */
    private fun hostScopedLong(hostId: String, base: String): Long {
        val scoped = p.getLong(PrefsKeys.scoped(base, hostId), 0L)
        if (!PrefsKeys.shouldReadLegacy(hostId, scoped == 0L, hosts.size)) return scoped
        return p.getLong(base, 0L)
    }

    /** 该主机的服务端分配设备 id（`deviceId.<id>`；单主机且本机键为空时允许 legacy 回落）。 */
    fun hostDeviceIdOf(hostId: String): String = hostScopedString(hostId, "deviceId")

    /** 该主机的配对设备名（`deviceName.<id>`；空 ⇒ 机型，与 [deviceName] 同口径）。 */
    fun hostDeviceNameOf(hostId: String): String =
        hostScopedString(hostId, "deviceName").ifBlank { Build.MODEL ?: "Android" }

    /** 该主机的配对完成时刻（`pairedAt.<id>`；0 = 未配对）。 */
    fun hostPairedAtOf(hostId: String): Long = hostScopedLong(hostId, "pairedAt")

    /**
     * 生效地址：有主机时就是激活主机的地址（多主机后这里不再是唯一的真源）；一台都没有时退回
     * legacy 键（首连页回填用）。写入同时更新激活主机档案 + legacy 镜像 —— 地址表/测速/配对
     * 仍然只认这一个入口（[AppViewModel.applyEffectiveAddress]）。
     */
    var baseUrl: String
        get() = activeHostProfile()?.baseUrl?.takeIf { it.isNotBlank() }
            ?: (p.getString("baseUrl", DEFAULT_BASE_URL) ?: "")
        set(v) {
            p.edit().putString("baseUrl", v).apply()
            val host = activeHostProfile() ?: return
            hosts = hosts.map { if (it.id == host.id) it.copy(baseUrl = v) else it }
        }

    /**
     * 主令牌（高级/回退）：键 `token` / `token.<id>` 与 r13 C4 同形，值走 [SecretStore]（R13-2）。
     * 旧版本直存的明文由 `SecretStore.read` 的「非 `enc:v1:` 前缀 ⇒ 当明文并立刻改写密文」分支迁移
     * （`SecretStore.kt:40-46`）；解不开（Keystore 被清）⇒ 空串 ⇒ 视为要重新输入，不崩也不覆盖。
     */
    var token: String
        get() = secrets.read(PrefsKeys.scoped("token", activeHostIdOrNull()))
        set(v) = secrets.write(PrefsKeys.scoped("token", activeHostIdOrNull()), v)

    /**
     * 服务端配对时分配的设备 id（只用于界面展示与吊销对照，不再当请求头发送）。
     * r13-fixups R13-1 起按主机：有主机读写 `deviceId.<hostId>`，没有主机读写 legacy `deviceId`。
     */
    var deviceId: String
        get() = identityString("deviceId")
        set(v) = p.edit().putString(identityKey("deviceId"), v).apply()

    /**
     * 设备令牌：配对时本机生成、Keystore 加密后存 prefs（PLAN auth-simple §1.6，明文不落盘）。
     * r13 C4 起按主机分开：`deviceToken.<id>` ⇒ 换主机 = 换凭据（没配对过的就是未配对）。
     */
    var deviceToken: String
        get() = activeHostProfile()?.let { hostDeviceToken(it.id) } ?: secrets.read(SecretStore.DEFAULT_KEY)
        set(v) {
            val host = activeHostProfile()
            if (host == null) secrets.write(SecretStore.DEFAULT_KEY, v.trim())
            else secrets.write("deviceToken.${host.id}", v.trim())
        }

    /** 配对时上报给服务端的设备名（展示用；默认机型）；键同 [deviceId] 按主机。 */
    var deviceName: String
        get() = identityString("deviceName").ifBlank { Build.MODEL ?: "Android" }
        set(v) = p.edit().putString(identityKey("deviceName"), v).apply()

    /** 配对完成时刻（epoch millis；0 = 该主机未配对）；键同 [deviceId] 按主机。 */
    var pairedAt: Long
        get() = identityLong("pairedAt")
        set(v) = p.edit().putLong(identityKey("pairedAt"), v).apply()

    /**
     * 默认工作目录：不再预设个人路径（出厂值是空，由用户/工作区选择决定）。
     * 有主机时是激活主机自己的目录（每台机器路径不同，不能串）；没有主机时退回 legacy 键。
     */
    var cwd: String
        get() = activeHostProfile()?.cwd ?: (p.getString("cwd", "") ?: "")
        set(v) {
            p.edit().putString("cwd", v).apply()
            val host = activeHostProfile() ?: return
            hosts = hosts.map { if (it.id == host.id) it.copy(cwd = v) else it }
        }

    /**
     * 改某台主机的默认目录（档案字段，PLAN host-settings-r1 §2.1）：激活主机同时镜像 legacy `cwd`
     * （回退旧 APK 仍可用）；是否重连由调用方（[AppViewModel.setHostCwdFor]）决定。
     */
    fun setHostCwd(hostId: String, cwd: String) {
        val host = hosts.firstOrNull { it.id == hostId } ?: return
        if (host.cwd == cwd) return
        hosts = hosts.map { if (it.id == hostId) it.copy(cwd = cwd) else it }
        if (hostId == activeHostProfile()?.id) p.edit().putString("cwd", cwd).apply()
    }
    var autoRead: Boolean
        get() = p.getBoolean("autoRead", false)
        set(v) = p.edit().putBoolean("autoRead", v).apply()
    /**
     * 激活主机当前选用的工作目录（**按主机分域**，R6）：每台各自记住，切走再切回来不丢；
     * 没选过 ⇒ 回落到该主机档案的 `cwd`（`cwd` 也按主机）。
     */
    var activeCwd: String
        get() = scoped.raw("activeCwd")?.takeIf { it.isNotBlank() } ?: cwd
        set(v) = scoped.putString("activeCwd", v)
    /** 用户保存的工作区路径（按主机分域：键 `workspaces.<hostId>`；见 [scopedLines]）。 */
    var workspaces: List<String>
        get() = scopedLines("workspaces")
        set(v) = p.edit().putString(identityKey("workspaces"), v.joinToString("\n")).apply()

    /** 从侧边栏「隐藏」的工作区路径（含从 cwd 派生出来的非自定义工作区；键 `hiddenWorkspaces.<hostId>`）。 */
    var hiddenWorkspaces: Set<String>
        get() = scopedPathSet("hiddenWorkspaces")
        set(v) = p.edit().putStringSet(identityKey("hiddenWorkspaces"), v.toSet()).apply()

    /**
     * 见过的会话 cwd（最近使用倒序，上限 24）。抽屉改成分页后首页只有 50 条会话，
     * 靠这份缓存保证「只有老会话的工作区」不会从侧边栏消失。
     */
    var knownCwds: List<String>
        get() = scopedLines("knownCwds")
        set(v) = p.edit().putString(identityKey("knownCwds"), v.distinct().take(24).joinToString("\n")).apply()

    /**
     * 最近使用过的工作目录（主界面「工作目录」下拉，最近使用倒序，上限 8）。
     * **按主机分域**（R6 D1）：路径属于某台主机（`/home/x` 在另一台上通常不存在），跨主机「参考价值」
     * 只会误导用户（2026-12-22 用户反馈的快速开始串台根因）。旧全局键一次性迁给首个主机。
     */
    var recentCwds: List<String>
        get() = scoped.lines("recentCwds")
        set(v) = scoped.putLines("recentCwds", v.distinct().take(8))

    /** 固定会话 id（有序：顺序 = 抽屉里的置顶顺序，PLAN pin-reorder-r1 §1.1）；**按主机**（会话 id 只在单台内有意义）。 */
    var pinnedSessions: List<String>
        get() = parsePinned(scoped.string("pinnedSessions"))
        set(v) = scoped.putString("pinnedSessions", serializePinned(v))

    /** 固定工作区 canonical path（有序；与 `canonicalWorkspacePath()` 同口径）；**按主机**（路径属于某台主机）。 */
    var pinnedWorkspaces: List<String>
        get() = parsePinned(scoped.string("pinnedWorkspaces"))
        set(v) = scoped.putString("pinnedWorkspaces", serializePinned(v))

    /** 工作区自定义分组（workspace-groups-r1，X19）：本地偏好 JSON；**按主机**（组里存的是主机绝对路径）。 */
    var workspaceGroups: List<WorkspaceGroupEntry>
        get() = parseWorkspaceGroups(scoped.string("workspaceGroups"))
        set(v) = scoped.putString("workspaceGroups", serializeWorkspaceGroups(v))

    /** 侧边栏折叠的工作区路径；**按主机**（折叠的是某台的路径）。 */
    var collapsedWorkspaces: Set<String>
        get() = scoped.pathSet("collapsedWorkspaces")
        set(v) = scoped.putPathSet("collapsedWorkspaces", v.toSet())

    /**
     * 抽屉工作区排序档（ui-r18 T3）：`recent` / `interaction` / `size`，坏值/缺失回落默认 interaction
     * （解析与回落口径只走 `workspaceSortModeOf`，不在各处重复）。
     */
    var drawerSortMode: String
        get() = workspaceSortModeOf(p.getString("drawerSortMode", null)).id
        set(v) = p.edit().putString("drawerSortMode", workspaceSortModeOf(v).id).apply()

    /**
     * 输入框草稿（按主机 + 会话 / 工作区隔离，见 [draftKeyOf]）：key → 正文。
     * 存储键 `drafts.<hostId>`；legacy 全局 `drafts` 键（旧的无主机键形）在首个主机首次读取时
     * **改写成带 hostId 的键**后搬过来（R6 D5；legacy 保留只读、不再写）。多主机时 legacy 不回落。
     */
    var drafts: Map<String, String>
        get() {
            val hostId = activeHostIdOrNull()
            val raw = scoped.raw("drafts") { legacy ->
                encodeDrafts(migrateDraftKeysForHost(decodeDrafts(legacy), hostId))
            } ?: ""
            return decodeDrafts(raw)
        }
        set(v) = scoped.putString("drafts", encodeDrafts(v))

    /**
     * Content edit drafts (`draftEdits` table: recordKey -> JSON payload v1; cap 20 independent of
     * composer `drafts`). Host-scoped key `draftEdits.<hostId>`, same codec as `drafts` (B-32/X45 zero
     * change: `encodeDrafts`/`decodeDrafts` untouched; new table has its own cap constant).
     */
    var draftEdits: Map<String, String>
        get() = decodeDraftEdits(scoped.string("draftEdits"))
        set(v) = scoped.putString("draftEdits", encodeDraftEdits(v))

    /** 会话已读时间戳（会话 id → epoch millis，见 [encodeReadAt]）：抽屉的「完成未读」绿点判定用；**按主机**。 */
    var readAt: Map<String, Long>
        get() = decodeReadAt(scoped.string("readAt"))
        set(v) = scoped.putString("readAt", encodeReadAt(v))

    /**
     * 「收起全部过程」的会话 id 集合（意图 I-4，协议键 [PROCESS_FOLDED_KEY]）：**按主机**（R6）——
     * 会话 id 只在单台主机内有意义；编码/解析沿用 `ProcessFold.kt` 的纯函数。
     */
    var processFolded: Set<String>
        get() = parseProcessFolded(scoped.string(PROCESS_FOLDED_KEY))
        set(v) = scoped.putString(PROCESS_FOLDED_KEY, encodeProcessFolded(v))

    /** 定期清理会话未读的间隔天数（0 = 不自动清理；只认 0/1/7/30）。 */
    var unreadClearDays: Int
        get() = normalizeUnreadClearDays(p.getInt("unreadClearDays", 0))
        set(v) = p.edit().putInt("unreadClearDays", normalizeUnreadClearDays(v)).apply()

    /** 上一次定期清理会话未读的时刻（0 = 还没启动过计时）。 */
    var lastUnreadClearAt: Long
        get() = p.getLong("lastUnreadClearAt", 0L)
        set(v) = p.edit().putLong("lastUnreadClearAt", v).apply()

    /** 字号档位：follow / small / normal / large / xlarge / xxlarge。 */
    var fontScale: String
        get() = p.getString("fontScale", "follow") ?: "follow"
        set(v) = p.edit().putString("fontScale", v).apply()

    /**
     * 手动字号档位（PLAN ui-r10 F5）：与「跟随系统」开关分开记忆 —— 关掉开关时回到这里，
     * 所以在 follow 期间改档位也要写它。默认 normal。
     */
    var fontScaleManual: String
        get() = p.getString("fontScaleManual", "normal") ?: "normal"
        set(v) = p.edit().putString("fontScaleManual", v).apply()

    /**
     * 主题模式（§2.7 P0-2）：[THEME_MODE_SYSTEM] / [THEME_MODE_LIGHT] / [THEME_MODE_DARK]。
     * 存字符串而不是 enum 名字：以后加档位（如「纯黑」）不会把用户已选的档位弄丢。
     */
    var themeMode: String
        get() = p.getString("themeMode", THEME_MODE_SYSTEM)?.ifBlank { THEME_MODE_SYSTEM } ?: THEME_MODE_SYSTEM
        set(v) = p.edit().putString("themeMode", v.trim().ifBlank { THEME_MODE_SYSTEM }).apply()

    /**
     * 语言档位（i18n-r1）：[LOCALE_MODE_FOLLOW] / [LOCALE_MODE_ZH_CN] / [LOCALE_MODE_EN]。
     * **全局键**（按客户端偏好存，不走 [PrefsKeys.scoped]）：语言不是某台主机的配置。
     * 坏值/缺省一律归一为 [LOCALE_MODE_FOLLOW]（默认档）。
     */
    var localeMode: String
        get() = Strings.normalizeLocaleMode(p.getString("localeMode", LOCALE_MODE_FOLLOW) ?: LOCALE_MODE_FOLLOW)
        set(v) = p.edit().putString("localeMode", Strings.normalizeLocaleMode(v)).apply()

    /**
     * queue-reorder-r1 Stage 3：首次改序/切 kind 的丢失面确认警告已勾「不再提示」
     * （对齐 web localStorage `pihub.queueReorderWarned`）。
     */
    var queueReorderWarned: Boolean
        get() = p.getBoolean("queueReorderWarned", false)
        set(v) = p.edit().putBoolean("queueReorderWarned", v).apply()

    /**
     * 上次已经看过「本版更新内容」的 versionName（§2.7 P1-6）：与当前版本不等时弹**一次**
     * 「已更新到 vX，改了什么」。写完就落盘 ⇒ 同版本只提示一次。
     */
    var lastSeenVersion: String
        get() = p.getString("lastSeenVersion", "") ?: ""
        set(v) = p.edit().putString("lastSeenVersion", v).apply()

    /**
     * 一个主机的多个地址（PLAN ui-r10 F1）：normalizeBaseUrl 后存、去重，含当前生效地址。
     *
     * r13 复核 P1-1 起**每主机一份**（`addresses.<hostId>`，JSON 数组）：测速/自动选路只改激活主机
     * 自己的地址，绝不能把 A 的地址写进 B。一台主机都没有（首次连接页）时读 legacy 全局键。
     */
    var hostAddresses: List<String>
        get() {
            val host = activeHostProfile() ?: return readLegacyAddresses()
            return decodeAddresses(p.getString(ADDRESSES_KEY_PREFIX + host.id, ""))
        }
        set(v) {
            val normalized = v.map { normalizeBaseUrl(it) }.filter { it.isNotBlank() }.distinct()
            val host = activeHostProfile() ?: return p.edit()
                .putString(LEGACY_ADDRESSES_KEY, encodeAddresses(normalized))
                .apply()
            p.edit().putString(ADDRESSES_KEY_PREFIX + host.id, encodeAddresses(normalized)).apply()
        }

    /** legacy 全局表在 r13 前是换行分隔，之后（首连页）写的是 JSON 数组：两种都认（[decodeLegacyAddresses]）。 */
    private fun readLegacyAddresses(): List<String> = decodeLegacyAddresses(p.getString(LEGACY_ADDRESSES_KEY, ""))

    /**
     * 该主机的地址表（PLAN host-settings-r1 §2.1）：`addresses.<id>` 空时回落该主机档案的 baseUrl
     * （详情页要能显示「现在连的是哪一条」）。多主机时绝不借别台的表。
     */
    fun hostAddressesOf(hostId: String): List<String> {
        val stored = decodeAddresses(p.getString(ADDRESSES_KEY_PREFIX + hostId, ""))
        if (stored.isNotEmpty()) return stored
        val base = hosts.firstOrNull { it.id == hostId }?.baseUrl?.takeIf { it.isNotBlank() } ?: return emptyList()
        return listOf(normalizeBaseUrl(base))
    }

    /** 写该主机的地址表（normalize + 去重 + 保序）；不碰激活主机，也不碰别的台。 */
    fun setHostAddressesOf(hostId: String, list: List<String>) {
        if (hostId.isBlank()) return
        val normalized = list.map { normalizeBaseUrl(it) }.filter { it.isNotBlank() }.distinct()
        p.edit().putString(ADDRESSES_KEY_PREFIX + hostId, encodeAddresses(normalized)).apply()
    }

    /** 自动选最快地址（F1）：默认开；关掉后只在当前地址不可达时回退。 */
    var autoAddress: Boolean
        get() = p.getBoolean("autoAddress", true)
        set(v) = p.edit().putBoolean("autoAddress", v).apply()

    /**
     * 默认端口（用户反馈：端口应该像 IP 一样能单独配）。
     * 只对「没写端口的 http 地址」生效；https 地址不补（443 由 scheme 隐含）。
     */
    var defaultPort: String
        get() = p.getString("defaultPort", "6768")?.ifBlank { "6768" } ?: "6768"
        set(v) = p.edit().putString("defaultPort", v.trim()).apply()

    /**
     * 该主机的连接配置（PLAN host-settings-r1 §2.1）：地址 / 令牌 / 设备身份 / 默认目录都只看这一台。
     * `hostId` 在名单里找不到（主机被删 / 空串）⇒ 退化为生效主机口径；一台主机都没有 ⇒ legacy 键。
     */
    fun configFor(hostId: String): HubConfig {
        val host = hosts.firstOrNull { it.id == hostId } ?: activeHostProfile()
        if (host != null) {
            val device = hostDeviceToken(host.id).trim()
            return HubConfig(
                baseUrl = normalizeBaseUrl(host.baseUrl),
                // 设备令牌优先（PLAN auth-simple §1.5）；没有设备令牌时退回主令牌（同样只带 Bearer）。
                token = device.ifBlank { hostToken(host.id).trim() },
                cwd = host.cwd.trim(),
                deviceId = hostDeviceIdOf(host.id).trim(),
                deviceToken = device,
                tlsFingerprint = tlsFingerprint(host.id),
            )
        }
        // legacy 无主机分支（首次连接页）：一台主机都没有 ⇒ 五项都还是单主机时代的全局键。
        val legacyDevice = deviceToken.trim()
        return HubConfig(
            baseUrl = normalizeBaseUrl(baseUrl),
            token = legacyDevice.ifBlank { token.trim() },
            cwd = cwd.trim(),
            deviceId = deviceId.trim(),
            deviceToken = legacyDevice,
            // legacy 分支只在「一台主机都没有」时走到 ⇒ 没有主机身份就没有指纹键，不 pin。
            // 有主机时 `config()` 走的是上面那支（`configFor(activeHost.id)`），指纹在那里填。
            tlsFingerprint = "",
        )
    }

    /** 生效主机的连接配置：唯一实现走 [configFor]（两份实现一改就漂）。 */
    fun config(): HubConfig {
        return configFor(activeHostProfile()?.id.orEmpty())
    }

    /** 自动检查更新开关（PLAN mobile-r4 C6）：默认开。 */
    var autoUpdate: Boolean
        get() = p.getBoolean("pihub_auto_update", DEFAULT_AUTO_UPDATE)
        set(v) = p.edit().putBoolean("pihub_auto_update", v).apply()

    /** 检查频率的 id（见 [UpdateInterval]）；存字符串是为了以后加档位不丢用户选择。 */
    var updateInterval: String
        get() = p.getString("pihub_update_interval", DEFAULT_UPDATE_INTERVAL.id) ?: DEFAULT_UPDATE_INTERVAL.id
        set(v) = p.edit().putString("pihub_update_interval", v).apply()

    /** 上次成功检查更新的时刻（epoch millis；0 = 从没查过）。 */
    var lastUpdateCheck: Long
        get() = p.getLong("pihub_last_update_check", 0L)
        set(v) = p.edit().putLong("pihub_last_update_check", v).apply()

    /** 有服务器地址 + 任一令牌（设备令牌或主令牌）就能连；一台主机都没有 = 首次连接页。 */
    fun hasConfig(): Boolean {
        val host = activeHostProfile() ?: return (p.getString("baseUrl", DEFAULT_BASE_URL) ?: "").isNotBlank() &&
            (token.isNotBlank() || secrets.read(SecretStore.DEFAULT_KEY).isNotBlank())
        return host.baseUrl.isNotBlank() &&
            (hostToken(host.id).isNotBlank() || hostDeviceToken(host.id).isNotBlank())
    }

    /** 删主机时顺手清掉它的两把凭据（都在 SecretStore 里）、身份三键与它自己的地址表。 */
    fun clearHostSecrets(id: String) {
        p.edit().remove("token.$id").remove(ADDRESSES_KEY_PREFIX + id).apply()
        secrets.write("deviceToken.$id", "")
        clearHostIdentity(id)
    }

    /**
     * 删一台主机时清掉它的**全部**按主机数据（R6，唯一入口，`deleteHost` 只调这里）：
     * - [clearHostSecrets]：令牌 / 设备令牌 / 地址表 / 身份三键 / TLS 指纹；
     * - 该 hostId 的**所有** scoped prefs 键（`<base>.<hostId>`：工作区 / 最近路径 / 置顶 / 分组 / 折叠 /
     *   草稿 / 已读 / 过程折叠 / activeCwd / pendingModel …，[hostScopedKeysOf] 收口，不再逐键列名单）；
     * - legacy 全局键与别的台一律不动（回退旧 APK 仍可用）。磁盘缓存目录由 `deleteHost` 按
     *   [hostCacheDirPaths] 一并删除。
     */
    fun clearHostData(id: String) {
        if (id.isBlank()) return
        clearHostSecrets(id)
        scoped.clearHost(id)
    }

    /** 激活主机的 scope id（空串 = 没有主机）；图片缓存等按主机分目录的地方用它。 */
    fun activeHostScopeId(): String = activeHostProfile()?.id.orEmpty()

    /**
     * 清一台主机的身份三键（R13-1）与 TLS 指纹（tls-pinning-r1）；键形与 [identityKey] 一致（`<base>.<hostId>`）。
     * 只动这台主机的 scoped 键：legacy `<base>` 不删（回退旧 APK 仍可用）。
     * 解除配对与删主机都走这里，所以指纹跟着配对凭据一起消失（不会再钉一台已忘记的主机）。
     */
    fun clearHostIdentity(id: String) {
        p.edit()
            .remove("deviceId.${id}")
            .remove("deviceName.${id}")
            .remove("pairedAt.${id}")
            .remove(PrefsKeys.scoped("tlsFingerprint", id))
            .apply()
    }

    /** 删到 0 台主机时清掉 legacy 镜像，`hasConfig()` 立刻回落成「首次连接页」。 */
    fun clearLegacyConnection() {
        // legacy 键的清理：无主机时 `PrefsKeys.scoped("token", null)` 就是 legacy `token` 键本身。
        p.edit().remove("baseUrl").remove(PrefsKeys.scoped("token", null)).apply()
        secrets.write(SecretStore.DEFAULT_KEY, "")
    }

    /**
     * 首次连接建 default 主机后，把配对阶段写在 legacy 键上的设备令牌搬进 `deviceToken.<id>`
     * （幂等；写成功才清 legacy，避免把用户的配对弄丢）。
     */
    fun adoptLegacyDeviceToken(id: String) {
        if (hostDeviceToken(id).isNotBlank()) return
        val legacy = runCatching { secrets.read(SecretStore.DEFAULT_KEY) }.getOrDefault("")
        if (legacy.isBlank()) return
        runCatching {
            secrets.write("deviceToken.$id", legacy)
            if (hostDeviceToken(id) == legacy) secrets.write(SecretStore.DEFAULT_KEY, "")
        }
    }

    /**
     * 单主机时代的三件套 → 第一台 default 主机（PLAN r13 C4，一次性且幂等）。
     * 决策在 [planLegacyHostMigration]（纯函数，有单测）；这里只负责落盘。
     * 凭据与地址搬成功才清 legacy 键，失败下次启动再试。
     */
    private fun migrateLegacyHostIfNeeded() {
        val plan = planLegacyHostMigration(
            hosts = hosts,
            legacyBaseUrl = p.getString("baseUrl", "") ?: "",
            legacyCwd = p.getString("cwd", "") ?: "",
            legacyToken = runCatching { secrets.read("token") }.getOrDefault(""),
            legacyDeviceToken = runCatching { secrets.read(SecretStore.DEFAULT_KEY) }.getOrDefault(""),
            defaultPort = defaultPort,
        ) ?: return
        val host = plan.host
        val moved = runCatching {
            hosts = listOf(host)
            activeHost = host.id
            if (plan.token.isNotBlank()) secrets.write("token.${host.id}", plan.token)
            if (plan.deviceToken.isNotBlank()) secrets.write("deviceToken.${host.id}", plan.deviceToken)
            val tokenOk = plan.token.isBlank() || hostToken(host.id) == plan.token
            val deviceOk = plan.deviceToken.isBlank() || hostDeviceToken(host.id) == plan.deviceToken
            tokenOk && deviceOk
        }.getOrDefault(false)
        if (!moved) {
            p.edit().remove(HOSTS_KEY).remove(ACTIVE_HOST_KEY).apply()
            return
        }
        p.edit().remove("token").apply()
        secrets.write(SecretStore.DEFAULT_KEY, "")
    }

    /**
     * legacy 全局地址表 → 激活主机的 `addresses.<id>`（一次性且幂等，决策在
     * [planLegacyAddressMigration]）。写成功才删 legacy 键；还没有主机就保留它等首连。
     *
     * 除 `init` 外，`hosts` 的写入路径（建主机/改档案）在末尾也调一次：那种情况下启动时还没有主机、
     * 迁移只能保留 legacy 键；迁移成功才删 legacy、失败下次再试，幂等所以重复调无副作用（r14 H-4）。
     */
    fun migrateLegacyHostAddressesIfNeeded() {
        val hasPerHost = p.all.keys.any { it.startsWith(ADDRESSES_KEY_PREFIX) }
        val plan = planLegacyAddressMigrationFromRaw(
            anyPerHostAddresses = hasPerHost,
            activeHostId = activeHostProfile()?.id.orEmpty(),
            legacyRaw = p.getString(LEGACY_ADDRESSES_KEY, ""),
        ) ?: return
        p.edit()
            .putString(ADDRESSES_KEY_PREFIX + plan.first, encodeAddresses(plan.second))
            .remove(LEGACY_ADDRESSES_KEY)
            .apply()
    }

    /**
     * 会话历史本地缓存开关（默认开）：关掉后不再读写缓存，已缓存的也在下次打开时清掉。
     * 缓存里是会话正文，属于隐私面 ⇒ 用户必须能整体关掉。
     */
    var cacheSessions: Boolean
        get() = p.getBoolean("pihub_cache_sessions", true)
        set(v) = p.edit().putBoolean("pihub_cache_sessions", v).apply()

    /** 缓存保留天数：0 = 不自动清理（只手动清），默认 7 天。 */
    var cacheRetentionDays: Int
        get() = p.getInt("pihub_cache_retention_days", DEFAULT_CACHE_RETENTION_DAYS)
        set(v) = p.edit().putInt("pihub_cache_retention_days", v).apply()

    /** 执行中发送方式（r11 契约 B）：默认 `steer`（插队），显式切「排队」才 `followUp`；跨启动保持。 */
    var streamingSendMode: String
        get() = normalizeStreamingSendMode(p.getString("streamingSendMode", STREAMING_SEND_STEER))
        set(v) = p.edit().putString("streamingSendMode", normalizeStreamingSendMode(v)).apply()

    /**
     * 无会话时选的模型（PLAN r13 C3）：`provider/id`，空 = 没选。建会话成功即清空；
     * 跨启动保留，用户选完模型先去开工作目录/重启 App 也不会丢。
     */
    var pendingModel: String
        get() = scoped.string("pendingModel")
        set(v) = scoped.putString("pendingModel", v.trim())

    private companion object {
        const val DEFAULT_CACHE_RETENTION_DAYS = 7
        const val HOSTS_KEY = "hosts"
        const val ACTIVE_HOST_KEY = "activeHost"
        const val LEGACY_ADDRESSES_KEY = "hostAddresses"
        const val ADDRESSES_KEY_PREFIX = "addresses."
        const val DEFAULT_BASE_URL = "http://127.0.0.1:6768"
    }
}

/* ------------------- mobile-r13 #3/#4：用户消息的附件尾注与回显合并 ------------------- */

/** 客户端乐观气泡的附件尾注前缀（`send()` 曾经拼的 `📎 name`）；现在只用于**剥**，不再拼。 */
private const val ATTACHMENT_THUMB_PREFIX = "📎"

/**
 * 服务端回显里文档附件的尾注前缀（`composePrompt` 交给 `prompt` 的 `[附件] /path`）。
 * **协议冻结**：两表同值（`protocol.attachmentPrefix`），绝不随 locale 翻译。
 */
private val ATTACHMENT_PATH_PREFIX: String get() = Strings.t("protocol.attachmentPrefix")

private fun isAttachmentTailLine(line: String): Boolean {
    val t = line.trim()
    if (t.startsWith(ATTACHMENT_PATH_PREFIX)) return true
    return t == ATTACHMENT_THUMB_PREFIX || t.startsWith("$ATTACHMENT_THUMB_PREFIX ")
}

/**
 * 用户消息的「正文键」：剥掉尾部的 `📎 name` 行与 `[附件] /path` 行（连同它们前面的空行），只留正文。
 *
 * 同一条消息在客户端乐观气泡与服务端回显里文本不同（一个拼文件名、一个拼路径），整串比永远不等
 * ⇒ 气泡渲染两遍。按这个键比，两边都归一成用户正文（mobile-r13 #4）。
 * 只剥**尾部**：正文中间行着 `📎`/`[附件]` 的内容原样保留。
 */
internal fun attachmentBodyKey(text: String): String {
    val lines = text.lines()
    var end = lines.size
    var stripped = false
    while (end > 0) {
        val line = lines[end - 1]
        if (isAttachmentTailLine(line)) {
            end--
            stripped = true
            continue
        }
        // 尾注前面的空行是拼接产物，一起剥；正文自己的行尾空行不动（stripped 为假时立刻停）
        if (stripped && line.isBlank()) {
            end--
            continue
        }
        break
    }
    return lines.subList(0, end).joinToString("\n")
}

/**
 * 把一条发送的附件元数据写进「正文键 → 附件」索引（N3，2026-12-20）：
 * 没有附件也要**删掉旧键**，不能早退保留旧图 —— 否则之后同文本回显/历史/重开 App 会把已撤回的图片贴回来。
 */
internal fun withSentAttachments(
    index: Map<String, List<MessageAttachment>>,
    body: String,
    meta: List<MessageAttachment>,
): Map<String, List<MessageAttachment>> {
    val key = attachmentBodyKey(body)
    return if (meta.isEmpty()) index - key else index + (key to meta)
}

/**
 * 从「正文键 → 附件」索引删掉这些正文对应的键（N3）：撤回/编辑/全部编辑/停止取回的文字，
 * 以及编辑重发前的旧正文键。已发图片随撤回消失 —— 之后同文本回显/历史/reopen 不再把旧图贴回。
 */
internal fun forgetSentAttachmentsForTexts(
    index: Map<String, List<MessageAttachment>>,
    texts: List<String>,
): Map<String, List<MessageAttachment>> {
    if (index.isEmpty() || texts.isEmpty()) return index
    val keys = texts.map { attachmentBodyKey(it) }.toSet()
    return index - keys
}

/**
 * 图片附件扩展名（与 web `attachments.js#IMAGE_EXT` / 服务端 `attachments.mjs` 同口径）。
 * `[附件] path` 与历史 `attachments[]` 的 isImage 判定共用这一份，不各写一份名单（attachment-cross-client-visibility-r1）。
 */
private val IMAGE_ATTACHMENT_EXTS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "avif", "svg", "heic", "heif")

/** 文件名/路径是否图片（只看扩展名；空/无扩展名 = false）。 */
internal fun isImageAttachmentPath(path: String?): Boolean {
    val base = path?.trim()?.substringAfterLast('/')?.substringAfterLast('\\') ?: return false
    val at = base.lastIndexOf('.')
    if (at <= 0 || at == base.length - 1) return false
    return base.substring(at + 1).lowercase() in IMAGE_ATTACHMENT_EXTS
}

/**
 * 服务端 `attachments[]` 的一条 → [MessageAttachment]（纯函数，JVM 可测；不碰 org.json）。
 * `isImage = type=="image" || mimeType 以 image/ 开头 || 图片扩展名`；`path` 存进 [MessageAttachment.hubPath]；
 * `name` 缺省取路径末段；`name`/`path` 都空 = 坏条目，返回 null 由调用方跳过。
 */
internal fun serverAttachmentOf(
    type: String?,
    name: String?,
    path: String?,
    mimeType: String? = null,
): MessageAttachment? {
    val p = path?.trim().orEmpty()
    val n = name?.trim().orEmpty().ifBlank { p.substringAfterLast('/').ifBlank { p } }
    if (n.isBlank() && p.isBlank()) return null
    val t = type?.trim()?.lowercase().orEmpty()
    val mime = mimeType?.trim()?.lowercase().orEmpty()
    val isImage = t == "image" || mime.startsWith("image/") || isImageAttachmentPath(p) || isImageAttachmentPath(n)
    return MessageAttachment(
        name = n,
        uri = null,
        isImage = isImage,
        size = 0L,
        hubPath = p.ifBlank { null },
    )
}

/** 服务端 `attachments` JSON 数组 → [MessageAttachment] 列表（跳过坏条目，按 path/name 去重）。 */
internal fun attachmentsFromJsonArray(arr: JSONArray?): List<MessageAttachment> {
    if (arr == null || arr.length() == 0) return emptyList()
    val raw = ArrayList<MessageAttachment>(arr.length())
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        serverAttachmentOf(
            type = o.optStringOrNull("type"),
            name = o.optStringOrNull("name"),
            path = o.optStringOrNull("path"),
            mimeType = o.optStringOrNull("mimeType"),
        )?.let { raw += it }
    }
    return dedupeAttachments(raw)
}

/** 按 hubPath 去重（无 path 的旧条目按 name 去重），保持原序。 */
private fun dedupeAttachments(items: List<MessageAttachment>): List<MessageAttachment> {
    if (items.size <= 1) return items
    val seen = HashSet<String>()
    val out = ArrayList<MessageAttachment>(items.size)
    for (att in items) {
        val key = att.hubPath?.takeIf { it.isNotBlank() }?.let { "p:$it" }
            ?: "n:${att.name}"
        if (seen.add(key)) out += att
    }
    return out
}

/**
 * 本地附件索引（有 `content://` uri 缩略图）∪ 服务端 `attachments[]` / `[附件]` 尾注：
 * 按 hubPath/name 精确配对，再按图片/文档顺序 1:1 配对，**本地 uri 优先**、只补回服务端 hubPath；
 * 远端独有条目（另一台设备发送 / 本地无索引）追加。同一消息的图片/文档顺序两端各自稳定，配对不串位。
 */
internal fun mergeUserAttachments(
    local: List<MessageAttachment>,
    remote: List<MessageAttachment>,
): List<MessageAttachment> {
    if (local.isEmpty()) return dedupeAttachments(remote)
    if (remote.isEmpty()) return local
    val outList = local.toMutableList()
    val used = BooleanArray(remote.size)
    // 1) 精确匹配：hubPath 相同或 name 相同 ⇒ 保留本地条目（有 uri），只把缺失的 hubPath 补上
    for (li in outList.indices) {
        val l = outList[li]
        val ri = remote.indices.firstOrNull { i ->
            !used[i] && (
                (!l.hubPath.isNullOrBlank() && l.hubPath == remote[i].hubPath) ||
                    (l.name.isNotBlank() && l.name == remote[i].name)
                )
        } ?: continue
        used[ri] = true
        val r = remote[ri]
        if (l.hubPath.isNullOrBlank() && !r.hubPath.isNullOrBlank()) {
            outList[li] = l.copy(hubPath = r.hubPath)
        }
    }
    // 2) 同类顺序配对：本地无 hubPath 的图片/文档与未配对的远端同类条目逐张对齐
    //    （服务端可能给材料化图片另起 att-<hash>.png 名字，不能只靠 name 相等）
    for (imageKind in listOf(true, false)) {
        val localSlots = outList.indices.filter { i ->
            outList[i].isImage == imageKind && outList[i].hubPath.isNullOrBlank()
        }
        val remoteSlots = remote.indices.filter { i -> !used[i] && remote[i].isImage == imageKind }
        for ((k, li) in localSlots.withIndex()) {
            val ri = remoteSlots.getOrNull(k) ?: break
            used[ri] = true
            val r = remote[ri]
            val hub = r.hubPath
            if (!hub.isNullOrBlank()) {
                val item = outList[li]
                outList[li] = item.copy(hubPath = hub)
            }
        }
    }
    // 3) 远端独有条目（跨端/桌面写者、本地缓存被清）
    for (ri in remote.indices) if (!used[ri]) outList += remote[ri]
    return dedupeAttachments(outList)
}

/**
 * 从服务端回显文本里推断附件（`[附件] /path` 行）。
 *
 * 本地缓存被清掉/关掉时，路径是唯一还能点开的入口：没有索引就退回这里，名字取路径末段；
 * 按扩展名判图片（`.png`/`.jpg`… ⇒ isImage=true，attach 模式的图片尾注也能进查看器），不再恒 false。
 */
internal fun attachmentsFromEchoTail(text: String): List<MessageAttachment> =
    text.lines()
        .map { it.trim() }
        .filter { it.startsWith("$ATTACHMENT_PATH_PREFIX ") }
        .map { it.removePrefix("$ATTACHMENT_PATH_PREFIX ").trim() }
        .filter { it.isNotEmpty() }
        .map { path ->
            MessageAttachment(
                name = path.substringAfterLast('/').ifBlank { path },
                uri = null,
                isImage = isImageAttachmentPath(path),
                size = 0L,
                hubPath = path,
            )
        }

/**
 * 把附件元数据贴回历史里的 user 消息，并把服务端尾注从**展示**文本里剥掉（正文存 `sessionRaw`，不丢）。
 * [index] 是当前会话的「正文键 → 附件」索引（内存 + [SessionCache]）；消息自身带服务端结构化
 * `attachments[]`（方案 A）时与本地索引合并、本地 uri 优先，没结构化字段（旧服务端）才退回尾注。
 */
internal fun attachUserAttachments(
    messages: List<ChatMessage>,
    index: Map<String, List<MessageAttachment>>,
): List<ChatMessage> = messages.map { msg ->
    if (msg.role != "user") {
        msg
    } else {
        val key = attachmentBodyKey(msg.text)
        val remote = msg.attachments.ifEmpty { attachmentsFromEchoTail(msg.text) }
        val merged = mergeUserAttachments(index[key].orEmpty(), remote)
        if (merged.isEmpty() && msg.text == key) msg else msg.copy(text = key, attachments = merged)
    }
}

/**
 * `user_message` 回显与已有气泡的合并（纯函数，单测在 `UserEchoMergeTest`）。
 *
 * 最后一条是 user 且正文键（[attachmentBodyKey]）相同 ⇒ **就地升级**那条（正文换成回显正文、
 * 附件回填），不追加第二条；文本整串相等时也照旧丢掉（没有附件的普通消息就是这条路）。
 * 正文键不同（两条不同的发言）⇒ 照常追加，绝不误并。
 * [attachments] 是事件/历史里的服务端结构化附件清单（默认空 = 兼容旧帧，仍从尾注推断）。
 * [entryId] 是 `user_message` 帧的 additive `entryId`（R9）：带到时立即写进确认/新增的 user 行，
 * 旧服务端（帧里没这个字段）默认 null ⇒ 行为与旧版一字不差。
 */
internal fun mergeUserEcho(
    messages: List<ChatMessage>,
    text: String,
    newKey: Long,
    index: Map<String, List<MessageAttachment>> = emptyMap(),
    attachments: List<MessageAttachment> = emptyList(),
    entryId: String? = null,
): List<ChatMessage> {
    val last = messages.lastOrNull()
    if (last != null && last.role == "user" &&
        (last.text == text || attachmentBodyKey(last.text) == attachmentBodyKey(text))
    ) {
        val merged = confirmUserEcho(last, text, index = index, attachments = attachments, entryId = entryId)
        // 重复帧（内容一字未变）原样返回：调用方据此不再发一次状态更新
        return if (merged == last) messages else messages.dropLast(1) + merged
    }
    val incomingKey = attachmentBodyKey(text)
    val remote = attachments.ifEmpty { attachmentsFromEchoTail(text) }
    val merged = mergeUserAttachments(index[incomingKey].orEmpty(), remote)
    // 尾注剥掉后的展示正文；没有附件时原样展示（普通消息一个字都不改）
    val display = if (merged.isEmpty()) text else incomingKey
    return messages + ChatMessage(
        newKey, "user", display,
        entryId = echoEntryId(entryId),
        attachments = merged,
        live = true,
    )
}

/**
 * 把一条回显正文并进**既有**的 user 气泡：展示正文剥掉附件尾注、附件回填 hub 路径，
 * 并把本机乐观气泡的待确认标记收掉（[ChatMessage.pending] = false，时刻换成服务端 `ts`）。
 *
 * `user_message` 的两条命中路径共用这一处口径：[planUserEcho] 确认「刚发出去那条」，
 * [mergeUserEcho] 升级「最后一条」（排队发送没有乐观气泡，靠它按正文键并回去）。
 * 附件合并以**本地 uri 优先**（乐观气泡的缩略图不丢），服务端 `attachments[]`（或旧尾注）只补 hubPath。
 * [entryId]（R9 additive）：带到就把锚点写进这条 user 行；没带（旧服务端）保留原值不抹。
 */
internal fun confirmUserEcho(
    msg: ChatMessage,
    text: String,
    tsMs: Long = 0L,
    index: Map<String, List<MessageAttachment>> = emptyMap(),
    attachments: List<MessageAttachment> = emptyList(),
    entryId: String? = null,
): ChatMessage {
    val incomingKey = attachmentBodyKey(text)
    val remote = attachments.ifEmpty { attachmentsFromEchoTail(text) }
    val local = msg.attachments.ifEmpty { index[incomingKey].orEmpty() }
    val merged = mergeUserAttachments(local, remote)
    val display = if (merged.isEmpty()) text else incomingKey
    return msg.copy(
        text = display,
        entryId = echoEntryId(entryId) ?: msg.entryId,
        attachments = merged,
        pending = false,
        // 解析不出的 ts（旧服务端/本地时钟）保留原值，别把时刻清成 0
        sentAtMs = if (tsMs > 0L) tsMs else msg.sentAtMs,
    )
}

/**
 * 一条 `user_message` 回显该落在哪儿（纯函数，单测在 `UserEchoPlanTest`）。
 *
 * attach-echo-r1 §3 的客户端去重：桌面 TUI 是写者时 hub 只跟随，桌面手敲/插件注入的话也会回显；
 * 本机刚发出去的那条在界面上已有乐观气泡，回显只能**确认**它，绝不允许同一句话两个气泡。
 */
internal sealed interface UserEchoPlan {
    /** 命中一条未确认的乐观气泡：[index] 是它在消息列表里的位置，[tsMs] 是服务端 `ts`（解析不出 = 0）。 */
    data class Confirm(val index: Int, val tsMs: Long) : UserEchoPlan

    /** 没有可确认的乐观气泡（桌面手敲 / 插件注入 / 排队那句）：照常新增一条。 */
    data object Append : UserEchoPlan
}

/** 只看最近这么多条气泡：更早的同一句话是用户真的又发了一遍，不许误确认。 */
internal const val USER_ECHO_SCAN_MAX = 200

/** 只看最近这么久（ms）的乐观气泡：防止很久以前相同的一句话被迟到帧误确认。 */
internal const val USER_ECHO_WINDOW_MS = 120_000L

/** 回显的 `ts`（ISO 8601）→ 毫秒；缺省/非法 = 0（调用方保留原时刻）。 */
internal fun echoTsMs(tsIso: String?): Long {
    val iso = tsIso?.takeIf { it.isNotBlank() } ?: return 0L
    return runCatching { java.time.Instant.parse(iso) }.getOrNull()?.toEpochMilli() ?: 0L
}

/**
 * `user_message` 回显的去重判据：在最近 [USER_ECHO_SCAN_MAX] 条、[USER_ECHO_WINDOW_MS] 毫秒内
 * 找 `role == user && pending` 且正文键（[attachmentBodyKey]，剥掉 `📎` / `[附件]` 尾注）相同的乐观气泡。
 * 命中 ⇒ 只确认那一条（不新增），未命中 ⇒ 交给调用方追加。
 *
 * 文本比较用正文键而不是整串：带附件时乐观气泡与服务端回显的尾注写法不同（r13 #4）。
 * `source`（`"attach"` = 桌面写者补发；缺省 = spawn 路径）**不改变判定** —— 两个客户端同一套算法，
 * 参数留在签名里是为了让调用点与单测显式对齐这个「两两组合行为一致」的约束。
 */
internal fun planUserEcho(
    messages: List<ChatMessage>,
    text: String,
    tsIso: String? = null,
    nowMs: Long = 0L,
    source: String? = null,
    attachments: List<MessageAttachment> = emptyList(),
): UserEchoPlan {
    val incoming = attachmentBodyKey(text).trim()
    val first = maxOf(0, messages.size - USER_ECHO_SCAN_MAX)
    for (i in messages.indices.reversed()) {
        if (i < first) break
        val msg = messages[i]
        if (msg.role != "user" || !msg.pending) continue
        // 时刻未知（0）或已经出窗 ⇒ 不参与确认（继续往前看：更早的只会更旧）
        if (msg.sentAtMs <= 0L || nowMs - msg.sentAtMs > USER_ECHO_WINDOW_MS) continue
        if (attachmentBodyKey(msg.text).trim() == incoming) {
            return UserEchoPlan.Confirm(i, echoTsMs(tsIso))
        }
    }
    return UserEchoPlan.Append
}

/** `user_message` 帧里的 `entryId`（R9 additive）：trim 后非空才算；缺省/空白/旧服务端 ⇒ null。 */
internal fun echoEntryId(entryId: String?): String? =
    entryId?.trim()?.takeIf { it.isNotEmpty() }

/**
 * 这条消息列表里还有没有「live 但没 entryId」的 user 行（R9 旧服务端降级对账的**唯一**请求判据）。
 * true 才去拉最新一页 history 对账；全带 entryId / 纯历史会话（`live=false`）⇒ false（零请求，避免每轮重拉）。
 */
internal fun needsLiveUserEntryIds(messages: List<ChatMessage>): Boolean =
    messages.any { it.role == "user" && it.live && it.entryId.isNullOrBlank() }

/**
 * 旧服务端（`user_message` 帧不带 `entryId`）的降级对账（纯函数，R9；对齐 web `rewind-pending.js#planLiveEntryIds`）：
 * 把 `/history` 最新一页（已解析的 [history]，含 `entryId` 的 user 行）按「trim 后的正文键相同」从后往前
 * 配回 **live 且仍无 id** 的 user 行（同文本多条按「新配新」倒序消费，顺序不乱）。
 *
 * - 纯 Kotlin（不依赖 org.json）⇒ JVM 单测可直接跑；JSON 解析在调用方（`historyPage` 已解好）。
 * - 只配 `live == true` 的行：历史加载来的老会话行（`live=false`）不补 —— 缺 id 是会话文件本身没有，不伪造；
 * - 已有 `entryId` 的行与历史消息不参与（`used` 先收全部既有 id，不覆盖既有锚点）；
 * - 正文键为空（纯附件消息）不配对（空文本会互相误配，宁可如实保持无锚点）；
 * - 不碰队列/附件/其它 role；没配上时原样返回同一个 list 实例（调用方据此跳过状态更新）。
 */
internal fun planLiveUserEntryIds(
    messages: List<ChatMessage>,
    history: List<ChatMessage>,
): List<ChatMessage> {
    if (messages.isEmpty() || history.isEmpty()) return messages
    val users = history.filter { it.role == "user" }
    if (users.isEmpty()) return messages
    val used = HashSet<String>()
    for (m in messages) echoEntryId(m.entryId)?.let { used += it }
    val out = messages.toMutableList()
    var changed = false
    for (i in messages.indices.reversed()) {
        val msg = messages[i]
        if (msg.role != "user" || !msg.live || !msg.entryId.isNullOrBlank()) continue
        val key = attachmentBodyKey(msg.text).trim()
        if (key.isEmpty()) continue
        for (j in users.indices.reversed()) {
            val hm = users[j]
            val id = echoEntryId(hm.entryId) ?: continue
            if (id in used) continue
            if (attachmentBodyKey(hm.text).trim() != key) continue
            used += id
            out[i] = msg.copy(entryId = id)
            changed = true
            break
        }
    }
    return if (changed) out else messages
}

/**
 * 一条历史 assistant 消息解析后的保序块（服务端 `blocks` 的已解码形态）。
 * `type`: "text" | "thinking" | "toolCall"；thinking 的正文复用 [text] 键（与服务端投影同口径）。
 */
internal data class HistoryBlock(
    val type: String,
    val text: String = "",
    val toolId: String? = null,
    val toolName: String? = null,
    val toolArgs: String? = null,
)

/**
 * 把一条历史 assistant 消息的保序块展开成展示行（纯函数，单测 `HistoryBlocksTest`）。
 *
 * 口径（dispatch-r14 A-PROCESS U1）：
 * - 按 [blocks] 顺序输出：连续 text/thinking 合并成同一条 assistant（文字进 text、思考进 reasoning），
 *   toolCall 各自成一条已完成的 tool 行；正文之后的 tool 必须排在 assistant 之后，不能被折回正文前的旧过程组；
 * - 空块/空白正文忽略；key 从 [keyStart] 起递增，返回 (行列表, 下一个 key)；
 * - **entryId 归属**（rewind-entry，长按「回到此处」用）：thinking 块没有独立 entry，随 assistant 行；
 *   toolCall 块同样没有独立 entry id，tool 行承接所属 assistant message 的 `entryId`（[assistant] 模板）——
 *   两者回退都落到该 assistant 条目（pi 原生 `landing:"at"`）。
 */
internal fun historyAssistantRows(
    keyStart: Long,
    blocks: List<HistoryBlock>,
    assistant: ChatMessage = ChatMessage(key = 0L, role = "assistant"),
): Pair<List<ChatMessage>, Long> {
    val rows = ArrayList<ChatMessage>()
    var key = keyStart
    val textParts = ArrayList<String>()
    val reasoningParts = ArrayList<String>()
    fun flushAssistant() {
        if (textParts.isEmpty() && reasoningParts.isEmpty()) return
        rows += assistant.copy(
            key = key++,
            text = textParts.joinToString("\n"),
            reasoning = reasoningParts.joinToString("\n"),
        )
        textParts.clear()
        reasoningParts.clear()
    }
    for (b in blocks) {
        when (b.type) {
            "text" -> if (b.text.isNotBlank()) textParts += b.text
            "thinking" -> if (b.text.isNotBlank()) reasoningParts += b.text
            "toolCall" -> {
                flushAssistant()
                rows += ChatMessage(
                    key++, "tool",
                    // toolCall 块在会话树里没有自己的 entry id：锚定所属 assistant message 的 entryId，
                    // 长按「回到此处」才有点位可回（缺 entryId 时保持 null，UI 走诚实的「无点位」提示）。
                    entryId = assistant.entryId,
                    toolId = b.toolId,
                    toolName = b.toolName ?: "tool",
                    toolArgs = b.toolArgs?.takeIf { it.isNotBlank() },
                    toolDone = true,
                )
            }
        }
    }
    flushAssistant()
    // R5：空正文的 error/aborted 终态行不能丢（91% 错误记录 content 为空）；tool-only 则在末尾追加承接行，
    // 把所属 assistant 的 stopReason/errorMessage 带到界面。旧数据（无终态字段）不多造空行。
    if (rows.none { it.role == "assistant" } && hasTerminationNotice(assistant)) {
        rows += assistant.copy(key = key++, text = "", reasoning = "")
    }
    return rows to key
}

/** 终态停止原因（R5）：aborted/error/length 等需要向用户展示收尾提示的值。 */
internal fun isTerminationStop(stopReason: String?): Boolean =
    stopReason == "aborted" || stopReason == "error" || stopReason == "length" || stopReason == "max_tokens"

/** 这条消息是否有需要展示的终止/错误收尾（stopReason 命中或带非空 errorMessage；旧数据 false）。 */
internal fun hasTerminationNotice(message: ChatMessage): Boolean =
    isTerminationStop(message.stopReason) || !message.errorMessage.isNullOrBlank()

/**
 * 无 `blocks` 的旧服务端/旧夹具：把 text/thinking 放在前、toolCalls 放在后的旧字段装成保序块。
 * 顺序与 web/新版一致：先 assistant(text/thinking)，再各条 tool（dispatch-r14 A-PROCESS U1）。
 */
internal fun legacyHistoryBlocks(
    text: String,
    thinking: String,
    toolCalls: List<HistoryBlock> = emptyList(),
): List<HistoryBlock> = buildList {
    if (thinking.isNotBlank()) add(HistoryBlock("thinking", text = thinking))
    if (text.isNotBlank()) add(HistoryBlock("text", text = text))
    addAll(toolCalls)
}

/**
 * user 历史行保留判据（纯函数）：有正文或有附件（纯图片消息 `text=""` 不再丢）；
 * 空文本且无附件仍丢弃（旧口径不变）。
 */
internal fun shouldKeepHistoryUserMessage(text: String, attachments: List<MessageAttachment>): Boolean =
    text.isNotBlank() || attachments.isNotEmpty()

/** 历史 user 行 → ChatMessage（保留判据的唯一出口，JVM 可测）；应丢弃时返回 null。 */
internal fun historyUserMessageOf(
    key: Long,
    text: String,
    entryId: String? = null,
    attachments: List<MessageAttachment> = emptyList(),
): ChatMessage? = if (shouldKeepHistoryUserMessage(text, attachments)) {
    ChatMessage(
        key,
        "user",
        text,
        entryId = entryId,
        attachments = mergeUserAttachments(emptyList(), attachments),
    )
} else null

/**
 * 把服务端历史（原始 JSON 文本，按时间升序）解析成展示用行。
 * `keyStart` 只影响分配出来的 key 起点：分页往前插入时一次性重排成更小的 key（见 ViewModel.loadEarlier）。
 * 放在顶层（不在 HubApi 里）：读本地缓存时没有 API 实例，也要能解析。
 */
internal fun parseHistoryMessages(raw: List<String>, keyStart: Long = 1L): List<ChatMessage> {
    val out = ArrayList<ChatMessage>()
    var key = keyStart
    for (s in raw) {
        val m = runCatching { JSONObject(s) }.getOrNull() ?: continue
        val role = m.optString("role")
        val entryId = m.optStringOrNull("entryId")
        val usage = parseUsage(m.optJSONObject("usage"))
        val model = m.optStringOrNull("model")
        val provider = m.optStringOrNull("provider")
        val durationMs = if (m.isNull("durationMs")) null else m.optLong("durationMs")
        var text = m.optString("text")
        var thinking = m.optString("thinking")
        var calls = m.optJSONArray("toolCalls")
        if (text.isBlank() && calls == null) {
            // 兼容 pi RPC get_messages 的原始 content 数组形状
            val content = m.optJSONArray("content")
            if (content != null) {
                val parts = ArrayList<String>()
                val thinkParts = ArrayList<String>()
                val tc = ArrayList<JSONObject>()
                for (k in 0 until content.length()) {
                    val b = content.optJSONObject(k) ?: continue
                    when (b.optString("type")) {
                        "text" -> b.optString("text").takeIf { it.isNotBlank() }?.let { parts += it }
                        "thinking" -> b.optString("thinking").takeIf { it.isNotBlank() }?.let { thinkParts += it }
                        "toolCall" -> tc += b
                    }
                }
                text = parts.joinToString("\n")
                if (thinking.isBlank()) thinking = thinkParts.joinToString("\n")
                if (tc.isNotEmpty()) calls = JSONArray(tc)
            }
        }
        val toolCallId = m.optStringOrNull("toolCallId")
        when (role) {
            "user" -> {
                // 协议 additive attachments[]（attachment-cross-client-visibility-r1 方案 A）：
                // 服务端把内联图片材料化 + 文档尾注合并成结构化清单；纯图消息 text="" 也保留。
                val attachments = attachmentsFromJsonArray(m.optJSONArray("attachments"))
                historyUserMessageOf(key, text, entryId, attachments)?.let {
                    out += it
                    key++
                }
            }
            "assistant" -> {
                // 优先按服务端保序 `blocks` 展开；缺省（旧服务端/旧夹具）走旧字段但保持同一顺序口径：
                // 先 assistant(text/thinking)，再 toolCalls 的 tool 行（U1：反过来会把正文后的 tool 折进旧组）。
                val blocksJson = m.optJSONArray("blocks")
                val blocks = ArrayList<HistoryBlock>()
                if (blocksJson != null) {
                    for (j in 0 until blocksJson.length()) {
                        val b = blocksJson.optJSONObject(j) ?: continue
                        when (val type = b.optString("type")) {
                            "text", "thinking" -> blocks += HistoryBlock(type, text = b.optString("text"))
                            "toolCall" -> blocks += HistoryBlock(
                                type = type,
                                toolId = b.optStringOrNull("id"),
                                toolName = b.optStringOrNull("name"),
                                toolArgs = toolArgsText(b.opt("args")).takeIf { it.isNotBlank() },
                            )
                        }
                    }
                }
                if (blocks.isEmpty()) {
                    val toolBlocks = ArrayList<HistoryBlock>()
                    if (calls != null) {
                        for (j in 0 until calls.length()) {
                            val c = calls.optJSONObject(j) ?: continue
                            toolBlocks += HistoryBlock(
                                type = "toolCall",
                                toolId = c.optStringOrNull("id"),
                                toolName = c.optStringOrNull("name"),
                                toolArgs = toolArgsText(c.opt("args")).takeIf { it.isNotBlank() },
                            )
                        }
                    }
                    blocks += legacyHistoryBlocks(text, thinking, toolBlocks)
                }
                val template = ChatMessage(
                    key = 0L, role = "assistant",
                    entryId = entryId, usage = usage, model = model,
                    provider = provider, durationMs = durationMs,
                    turnIndex = m.optIntOrNull("turnIndex"), messageIndex = m.optIntOrNull("messageIndex"),
                    stopReason = m.optStringOrNull("stopReason"), errorMessage = m.optStringOrNull("errorMessage"),
                )
                val (rows, nextKey) = historyAssistantRows(key, blocks, template)
                out += rows
                key = nextKey
            }
            "toolResult" -> if (text.isNotBlank()) {
                // 按 toolCallId 并回对应的工具卡片（没有 id 的旧会话才回落到「上一个工具」），
                // 避免一张工具卡片只有一个工具却有多个结果时全部堆到最后一行。
                val idx = when {
                    toolCallId != null -> out.indexOfLast { it.role == "tool" && it.toolId == toolCallId }
                    else -> out.indexOfLast { it.role == "tool" }
                }
                val toolName = m.optStringOrNull("toolName")
                val isError = m.optBoolean("isError", false)
                val resultMs = if (m.isNull("durationMs")) null else m.optLong("durationMs")
                if (idx >= 0) {
                    val done = out[idx]
                    // 结果并回工具卡：entryId 保持工具行已有的「所属 assistant message」锚点，不覆盖。
                    out[idx] = done.copy(
                        text = text,
                        toolName = done.toolName ?: toolName,
                        durationMs = resultMs ?: done.durationMs,
                        isError = isError,
                        toolDone = true,
                    )
                } else {
                    // 独立 toolResult 行（没并回工具卡）：它自己是会话树里的 message 条目，
                    // 回退落点 = 该条目自身（pi 原生 `landing:"at"`）。
                    out += ChatMessage(
                        key++, "toolResult", text,
                        entryId = entryId,
                        toolName = toolName, durationMs = resultMs, isError = isError, toolDone = true,
                    )
                }
            }
        }
    }
    return out
}

/** `org.json` 已摊成 Map/List 后的字符串取值（对齐 `optString`：缺失/null → ""，数字/布尔转串）。 */
private fun plainJsonString(value: Any?): String = when (value) {
    null -> ""
    is String -> value
    is Number, is Boolean -> value.toString()
    else -> ""
}

/** 对齐 `optStringOrNull`：缺失/null/空串 → null。 */
private fun plainJsonStringOrNull(value: Any?): String? = plainJsonString(value).takeIf { it.isNotEmpty() }

/** 对齐 `optBoolean(name, default)`：严格布尔，或字符串 "true"/"false"，其余回落默认值。 */
private fun plainJsonBoolean(value: Any?, default: Boolean): Boolean = when (value) {
    is Boolean -> value
    is String -> when (value.lowercase()) {
        "true" -> true
        "false" -> false
        else -> default
    }
    else -> default
}

/** 数组里的对象项（非数组/坏项跳过，不抛）。 */
private fun plainJsonObjects(value: Any?): List<Map<*, *>> =
    (value as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()

/**
 * `GET /v1/plugins` 响应（[jsonPlainOf] 摊成 Map/List）的 host 段纯解析（只读，不含 hub/adapter）。
 *
 * 口径与 web `model-plugins.js#pluginsHostCounts` / `plugin-admin.js` 对齐：
 * - `settingsPackages` = pi install 插件（保留 source/可删判定）；`localPackages` = 本地包（只读）；
 * - `extensions` = 本地扩展（agentDir/extensions）；
 * - `npmPackages` = npm 直接装包/依赖（只读，保留 `version` 与严格布尔 `hasPiManifest`，不计入 [HostPlugins.pluginTotal]）。
 * 坏字段（非数组/非对象/坏布尔/缺 name）稳定降级，不抛。
 */
internal fun hostPluginsFromPlain(raw: Any?): HostPlugins {
    val obj = raw as? Map<*, *> ?: return HostPlugins()
    val hostObj = obj["host"] as? Map<*, *> ?: emptyMap<String, Any?>()
    val errors = ArrayList<String>()
    for (item in obj["errors"] as? List<*> ?: emptyList<Any?>()) {
        val e = item as? Map<*, *> ?: continue
        val path = plainJsonString(e["path"])
        val msg = plainJsonString(e["error"])
        errors += if (path.isBlank()) msg else "$path: $msg"
    }
    val settings = ArrayList<HostPluginEntry>()
    for (e in plainJsonObjects(hostObj["settingsPackages"])) {
        val source = plainJsonString(e["source"]).ifBlank { plainJsonString(e["name"]) }
        settings += HostPluginEntry(
            name = source.ifBlank { Strings.t("common.untitled") },
            kind = Strings.t("plugin.kind.settings"),
            detail = plainJsonStringOrNull(e["scope"]),
            exists = plainJsonBoolean(e["exists"], true),
            source = source.ifBlank { null },
        )
    }
    val ext = ArrayList<HostPluginEntry>()
    for (e in plainJsonObjects(hostObj["extensions"])) {
        val path = plainJsonString(e["path"])
        ext += HostPluginEntry(
            name = plainJsonStringOrNull(e["name"]) ?: path.substringAfterLast('/').ifBlank { path },
            kind = Strings.t("plugin.kind.extensionPrefix") + (plainJsonStringOrNull(e["kind"]) ?: "unknown"),
            detail = path,
            exists = plainJsonBoolean(e["exists"], true),
        )
    }
    val npm = ArrayList<HostPluginEntry>()
    for (e in plainJsonObjects(hostObj["npmPackages"])) {
        val version = plainJsonStringOrNull(e["version"])
        npm += HostPluginEntry(
            name = plainJsonString(e["name"]).ifBlank { Strings.t("common.untitled") },
            kind = Strings.t("plugin.kind.npm"),
            detail = version,
            version = version,
            hasPiManifest = e["hasPiManifest"] == true,
        )
    }
    val local = ArrayList<HostPluginEntry>()
    for (e in plainJsonObjects(hostObj["localPackages"])) {
        val path = plainJsonString(e["path"])
        local += HostPluginEntry(
            name = plainJsonStringOrNull(e["name"]) ?: path.substringAfterLast('/').ifBlank { path },
            kind = Strings.t("plugin.kind.local"),
            detail = path,
        )
    }
    return HostPlugins(
        agentDir = plainJsonStringOrNull(hostObj["agentDir"]),
        settingsPackages = settings,
        extensions = ext,
        npmPackages = npm,
        localPackages = local,
        errors = errors,
        truncated = plainJsonBoolean(hostObj["truncated"], false),
    )
}

/**
 * npm 直接装包行副标题：`v<version> · 含 pi 清单（未加入 settings.packages）` 或 `v<version> · 普通 npm 包/库`；
 * 无版本时只给清单标注（版本空/坏值不伪造成 vnull）。与 web `plugin-admin.js` 同字段同键。
 */
internal fun npmPackageDetail(version: String?, hasPiManifest: Boolean): String =
    listOfNotNull(
        version?.trim()?.takeIf { it.isNotEmpty() }?.let { "v$it" },
        Strings.t(if (hasPiManifest) "settings.plugins.hasPiManifest" else "settings.plugins.npmLibrary"),
    ).joinToString(" · ")
