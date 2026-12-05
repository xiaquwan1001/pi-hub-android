# CLIENT-AUDIT · pi-hub-android 只读审计（第三轮 / mobile-r3）

审计对象：`pi-hub-android` HEAD `89cdb3d`（工作树干净，仅 `.pi/plans/mobile-r3/` 未跟踪），
源码 `app/src/main/java/dev/pi/hub/*.kt`（Ui.kt 2794 行 / ViewModel.kt 1702 行 / Api.kt 670 行 等，合计 6126 行）。
契约源：`../pi-hub/README.md`「API / SSE 事件」表 + `../pi-hub/.pi/plans/hub-gaps/CLIENT-CONTRACT.md`，
以 `../pi-hub/src/server.mjs`（786 行）与 `../pi-hub/src/pi-session.mjs` 为准。

**方法与边界**

- 纯静态审计：读源码 + 读服务端源码 + 反编译 OkHttp 4.12.0 字节码核对一处行为；**未使用 adb**（设备归另一 lane）。
- 所有结论分清三档：**直接证据**（源码/字节码原文）｜**解释**（服务端契约直接推得）｜**静态推断**（需设备侧验证）。
- 上一轮已做并被实测证明有效的优化（流式合批 33 ms、`StreamDraft` 拆 flow、Markdown 按 block 增量、Lazy key 前缀收口）
  本轮**不重复调研**，只在 §2/§4 里标注它们的剩余缺口。

**一句话结论**：能力面上服务端 36 个路由 / 31 类 SSE 事件，客户端有 **11 个路由完全没调、6 类事件进了 `when` 之外**（明细见 §1）；
工程面上没有致命架构问题，但有 **4 条 P0**：SSE 取消不关 socket（泄漏 + 两个会话的流互相踩）、`nextKey` 跨线程竞态（Lazy key 撞车崩溃类）、
全局 `readTimeout=0`（普通请求无超时，卡死不可恢复）、token 明文 + `allowBackup=true`（可被备份/截图带出）。

---

## 1 矩阵

### 1.1 路由级（36 项）

图例：✅ 已接且有 UI 入口 ｜ ⚠ 有调用但降级/无入口 ｜ ✗ 客户端完全没有调用。

| # | 服务端 | 客户端 | 锚点 | UI 入口 | 备注 |
|---|---|---|---|---|---|
| 1 | GET `/v1/health` | ✅ | `Api.kt:181`；`ViewModel.kt:192` | 连接页/状态点 | — |
| 2 | GET `/v1/models` | ✅ | `Api.kt:183`；`ViewModel.kt:195`、`1352` | 模型弹层 `Ui.kt:948` | — |
| 3 | GET `/v1/extensions` | ✅ | `Api.kt:518`；`ViewModel.kt:1348` | 插件弹层 `Ui.kt:1020` | `extras` 有展示 `Ui.kt:1064-1071`，`source` 也展示 |
| 4 | GET `/v1/sessions?limit=&before=` | ⚠ | `Api.kt:250-281`；`ViewModel.kt:194`（limit=50）、`263/291`（limit=1000） | 抽屉 | **`before` 游标从未传**（`sessions(limit=…)` 单参调用），见 §3-6 |
| 5 | POST `/v1/sessions` | ⚠ | `Api.kt:349`；`ViewModel.kt:568` | 发送时隐式建会话 | 只传 `cwd`；`id`（续会话）/`name`/`model` 三个分支未接 |
| 6 | GET `/v1/sessions/:id` | ✗ | — | — | 会话详情/`index` 未用 |
| 7 | GET `…/:id/history?limit=` | ⚠ | `Api.kt:283`；`ViewModel.kt:366`（limit 默认 **0=全量**）、`1543`（40） | 会话页 | 无窗口化，见 §3-3 |
| 8 | GET `…/:id/events`（SSE） | ✅ | `Api.kt:542-598`；`ViewModel.kt:403-462` | 会话页 | — |
| 9 | POST `…/:id/prompt` | ⚠ | `Api.kt:365`；`ViewModel.kt:613` | 输入框 | `streamingBehavior` 未传（无排队/插话语义） |
| 10 | POST `/v1/upload` | ✅ | `Api.kt:383`；`ViewModel.kt:603-608` | 附件按钮 | — |
| 11 | POST `…/:id/steer` | ✗ | 无 | 无 | **流中插话能力缺失**（唯一选项是 abort） |
| 12 | POST `…/:id/abort` | ✅ | `Api.kt:396`；`ViewModel.kt:640` | 停止按钮 | — |
| 13 | POST `…/:id/model` | ✅ | `Api.kt:511`；`ViewModel.kt:1335` | 模型弹层 | — |
| 14 | POST `…/:id/thinking` | ✅ | `Api.kt:506`；`ViewModel.kt:581/1257` | 推理档 chip | — |
| 15 | POST `…/:id/name` | ⚠ | `Api.kt:498`（有实现） | **无入口** | `rename()` 全仓唯一一处出现，`ViewModel`/`Ui` 都不调 |
| 16 | POST `…/:id/compact` | ✗ | 无 | 无 | 手动压缩不可用 |
| 17 | POST `…/:id/lease` | ✅ | `Api.kt:413`；`ViewModel.kt:465-476` | 无（后台） | 断线期间 30 s 续租 |
| 18 | POST `…/:id/auto-compaction` | ✗ | 无 | 无 | — |
| 19 | POST `…/:id/auto-retry` | ✗ | 无 | 无 | — |
| 20 | POST `…/:id/steering-mode` | ✗ | 无 | 无 | — |
| 21 | POST `…/:id/follow-up-mode` | ✗ | 无 | 无 | — |
| 22 | POST `…/:id/ui/:uiId` | ✅ | `Api.kt:425`；`ViewModel.kt:695-712` | 模态浮层 `Ui.kt:179` | 409 `unknown_ui_request` 分得清 `ViewModel.kt:703-709` |
| 23 | GET `/v1/files?path=` | ⚠ | `Api.kt:483`；`ViewModel.kt:823` | 仅"导出分享"链路 | 不能浏览/下载任意上传文件 |
| 24 | GET `…/:id/state` | ✗ | 无 | 无 | 重连后靠事件流重建，`ready` 也丢了 |
| 25 | GET `…/:id/stats` | ✅ | `Api.kt:429`；`ViewModel.kt:788` | ctx chip / 用量弹窗 | — |
| 26 | GET `…/:id/entries` | ✗ | 无 | 无 | **压缩前历史 / 被放弃分支完全不可见** |
| 27 | GET `/v1/commands` | ✅ | `Api.kt:458`；`ViewModel.kt:801` | `/` 候选 `Ui.kt:1588` | skill/prompt/extension 用标签区分 `Ui.kt:1597-1600`；`sourceInfo` 未用 |
| 28 | POST `…/:id/queue/clear` | ✅ | `Api.kt:401`；`ViewModel.kt:634` | 停止前自动 | 拿回 steer/followUp 文本塞回输入框 |
| 29 | POST `…/:id/retry/abort` | ✗ | 无 | 无 | 自动重试等待中无法中止 |
| 30 | POST `…/:id/export` | ✅ | `Api.kt:475`；`ViewModel.kt:821` | 抽屉「导出」 | — |
| 31 | GET `…/:id/thinking` | ✅ | `Api.kt:212`；`ViewModel.kt:1245` | 推理档 chip | — |
| 32 | GET `/v1/thinking` | ✅ | `Api.kt:213`；`ViewModel.kt:196` | 连接时 | — |
| 33 | POST `…/:id/fork` | ⚠ | `Api.kt:224`；`ViewModel.kt:1284` | 气泡「分叉」按钮 `Ui.kt:1321` | **只走 `userIndex`/`clone`，`entryId` 分支是死代码**（`Api.kt:225-227`） |
| 34 | GET `/v1/workspace` | ✅ | `Api.kt:245`；`ViewModel.kt:1373` | 新建工作区 | — |
| 35 | DELETE `…/:id` | ⚠ | `Api.kt:502`；`ViewModel.kt:1491` | 多选删除 | 只发 `delete=1`（连文件删）；「只停进程」`delete=0` 无入口 |
| 36 | POST `/v1/doctor` | ✗ | 无 | 无 | — |

### 1.2 SSE 事件级（31 类，`ViewModel.kt:862-1108` 的 `when`）

| 事件 | 状态 | 锚点 |
|---|---|---|
| `user_message` `assistant_start` `text_delta` `thinking_delta` `text_end` `thinking_end` `assistant_message` `tool_call` `tool_start` `tool_progress` `tool_end` `settled` `status` `retry` `retry_end` `compaction_end` `summarization_retry` `extension_error` `usage` `thinking_level` `session_renamed` `heartbeat` `ui_request` | ✅ | `ViewModel.kt:863-1107` |
| `ui_notify` | ⚠ 半接 | `ViewModel.kt:745-769`：`notify` ✅、`setStatus` ✅；**`setWidget` / `setTitle` / `set_editor_text` 三方法显式丢弃**（`765-767`） |
| `entry_appended` | ⚠ 空实现 | `ViewModel.kt:1096-1097`（注释「本批忽略」，无渲染） |
| `ready` | ✗ | 掉出 `when`：重连后不再校正 name/model/status |
| `turn_end` | ✗ | 仅 `usage` 侧被 `usage` 事件覆盖，`turn_end` 本身无用 |
| `agent_end` | ✗ | 有意忽略（用 `settled`），但与契约「agent_end 之后还可能有重试」一致，属可接受 |
| `queue` | ✗ | **排队中/插话中的消息在 UI 里完全不可见**（`QueueSnapshot` 只在 abort 时用一次） |
| `closed` | ✗ | 子进程退出事件被丢；客户端只在读循环 EOF 时才健康地重连（结合 §2-1，可能永远 EOF 不了） |
| `forked` | ✗ | `server.mjs:584` 发出；客户端靠 fork 的 HTTP 200 返回值自己切会话，事件侧忽略 |

### 1.3 服务端有而客户端没接 —— 汇总（本轮计数口径）

- **完全未接路由：11 项** = `GET /v1/sessions/:id`、`POST steer`、`POST compact`、`POST auto-compaction`、
  `POST auto-retry`、`POST steering-mode`、`POST follow-up-mode`、`GET state`、`GET entries`、`POST retry/abort`、`POST /v1/doctor`。
- **完全未处理的 SSE 事件：6 项** = `ready`、`turn_end`、`agent_end`、`queue`、`closed`、`forked`。
- **半接/降级：6 项** = `before` 游标（3）／`streamingBehavior`（9）／`fork.entryId`（33）／`rename` 无入口（15）／
  `ui_notify` 三方法丢弃／`entry_appended` 空实现。

⇒ **能力缺口合计 23 项（17 硬缺口 + 6 半接）**。按用户可感知度排序，最该补的 5 个是：
`steer`+`queue`（流中插话/排队可见）、`entries`（压缩前历史与弃枝）、`ui_notify setWidget/setTitle/set_editor_text`、
`compact`+`auto-compaction`/`auto-retry` 开关、`before` 真分页。

**没有一条是「服务端已就绪但客户端连字段都没解析」的浪费**：所有未接项的共同点是「需要新的 UI 面」，
客户端目前是「一轮一问」的窄模型（`send → settled`），这也是 `steer`/`queue`/`follow-up-mode` 一整套被跳过的根因。

---

## 2 P0

> P0 判据：崩溃类、不可恢复的挂起、跨会话数据串写、凭据泄漏。共 **4 条**。

### P0-1 SSE 取消不关 socket：连接 + IO 线程泄漏，且旧连接能踩新会话的增量缓冲

- **现象**：切会话/新建对话只 `sseJob?.cancel()`，不 `call.cancel()`。`events()` 里的读循环是**阻塞** `readUtf8Line()`
  （`Api.kt:571`），协程被取消时不会打断阻塞读，`use {}` 也走不到关闭分支；服务端每 15 s 还在发 `: ping` + `heartbeat`
  （`server.mjs:273-277`），于是这条连接**永久存活**，占住一个 OkHttp `Dispatcher` 的 IO 线程。
- **锚点**：`ViewModel.kt:333`（`openSession` 里 `sseJob?.cancel()`）、`ViewModel.kt:383`（`newChat`）、
  `ViewModel.kt:404`（`startSse` 开头再来一次）、`Api.kt:558-598`（读循环无 `isActive` 检查、无超时退出）。
  对照：只有心跳看门狗会 `activeSseCall?.cancel()`（`ViewModel.kt:417`），而 `activeSseCall` 在 `startSse` 里被新连接覆盖
  （`ViewModel.kt:439`），旧 call 的引用**从此不可达**。
- **影响**（静态推断，机制由代码确定）：
  1. 每切一次会话泄漏 1 条 TCP + 1 个 IO 线程，进程生命周期内不回收；服务端侧对应 LiveSession 也一直被这条订阅"按着"。
  2. `lastFrameAt` 是**全局单值**（`ViewModel.kt:163-164`），旧连接的心跳会持续刷新它 ⇒ 新连接真断了也判不出来（75 s 判死失效）。
  3. `pendingText/pendingThinking/pendingOwner` 也是全局单缓冲（`ViewModel.kt:150-153`）：旧连接的 `text_delta` 走到
     `queueDelta`，`pendingOwner != id` 时 `setLength(0)` 清空别人的缓冲（`ViewModel.kt:1126-1130`），
     新会话首字可能被吃掉。
  4. `applyEvent` 的 `currentId != id` 守卫在 `flushPendingDeltas()` **之后**（`ViewModel.kt:860-861`），所以守卫救不了 3。
- **建议**：把「关连接」收成一处显式的 `stopSse()`：`activeSseCall?.cancel(); sseJob?.cancel(); activeSseCall = null`，
  `openSession`/`newChat`/`onCleared` 都调它；读循环里加 `if (!isActive) break` 并 `call.cancel()` 兜底；
  `lastFrameAt` 与增量缓冲改为按 `sessionId` 归属（或每次 `startSse` 重建一个 `SseSession` 对象持有）。
- **验收**：`logcat` 加一行连接计数（`SSE open/close id`），连开 10 个会话后计数应相等；
  服务端 `GET /v1/health` 的 `liveSessions` 与实际打开数一致；`ss -tnp | grep 6768` 连接数不随切换次数增长。

### P0-2 `nextKey` 跨线程竞态 → LazyColumn 重复 key 崩溃（与服务端 id 重复同一崩溃面）

- **现象**：`nextKey` 是普通 `var`（`ViewModel.kt:147`），**IO 线程**（SSE 回调 `applyEvent`，`Api.kt:550` 起就在 `Dispatchers.IO`）
  与**主线程**（`send()`、`toggleExpand` 之外的 `send` 路径 `ViewModel.kt:557`）同时 `nextKey++`。
  自增点至少 9 处：`557 / 622 / 868 / 876 / 937 / 950 / 976 / 1021 / 1167`。
- **影响**：两个线程可以读到同一个值 ⇒ 两条 `ChatMessage` 同 key ⇒ `items(reversed, key = { it.key })`（`Ui.kt:1181`）
  抛 `IllegalArgumentException: Key … was already used`，**正是上一轮花整轮定位的那类崩溃**（`.pi/plans/ui-r2/REPORT.md` §1），
  只是这次来源在客户端。窗口很小但真实存在：`user_message` 事件与本地 `send()` 追加几乎同时发生（发送瞬间服务端就回显）。
- **建议**：`nextKey` 换成 `java.util.concurrent.atomic.AtomicLong`（或用 `synchronized`/单线程 state reducer）。
  更彻底：消息 key 改由「`seq` + 角色 + 序号」派生，或直接给 `ChatMessage` 一个 `UUID` 字段做 Lazy key。
- **验收**：`Ui.kt:1181` 的 key 来源换成原子量后，连发 50 条（含中途 abort、切会话）`logcat -b crash | grep -c FATAL` = 0；
  再加一条 debug 断言：追加消息前检查 `messages.none { it.key == newKey }`。

### P0-3 全局 `readTimeout=0`：所有普通请求没有读超时，卡住就永远不回来

- **现象**：`HubApi` 主客户端 `readTimeout(0)`（**无限**，`Api.kt:152-157`），SSE 才用 `newBuilder().readTimeout(90s)`
  （`Api.kt:558`）。`retryOnConnectionFailure(true)`、无 `callTimeout`、无 `pingInterval`。
- **影响**（静态推断）：握手成功后服务端不回包（进程被 SIGSTOP、Wi-Fi 半开、NAT 静默丢包、systemd 服务挂住），
  `execute()` 永久阻塞（`Api.kt:173`）。表现为：`send()` 卡在 `prompt` 上 `streaming=true` 一直不解除，
  连 `abort()`（`ViewModel.kt:640`）也跟着卡，用户唯一出路是杀进程；`exportCurrent` 会永远显示「正在导出…」
  （`ViewModel.kt:816` 的 `exporting` 标志无超时复位）。
  `okhttp` 的 write 超时 30 s 只保护发送阶段。
- **建议**：主客户端 `readTimeout(30s)` + `callTimeout(60s)`（对 prompt 例外：服务端本身就等到 5 min，
  见 `server.mjs:465`，所以 `prompt` 用 `newBuilder().readTimeout(6min)`）；
  SSE 客户端保持 90 s（已有心跳判死，够了）。`exporting`/`streaming` 状态加 `withTimeoutOrNull` 兜底复位。
- **验收**：断开服务端网络（`iptables` 丢包或飞行模式）后发消息，30–60 s 内 UI 出现明确错误并解除 `streaming`，
  不再是无限「思考中…」；同一场景下导出的 `exporting` 也会复位。

### P0-4 凭据：token 明文 + `allowBackup=true` + 设置页明文显示（截图/备份可带走）

- **现象**（4 处叠加）：
  1. `token` 存在普通 `SharedPreferences("pi-hub", MODE_PRIVATE)`（`Api.kt:618-626`），无 `EncryptedSharedPreferences`、无 Keystore。
  2. `AndroidManifest.xml:9` `android:allowBackup="true"`，且没有 `dataExtractionRules` / `fullBackupContent` ⇒
     `shared_prefs/pi-hub.xml` 会进 **ADB backup（API<31）/ 云备份 / 换机迁移**，token 随包外流。
  3. 设置页「访问令牌」本应密文显示，但 `Field(..., secret = true)`（`Ui.kt:242`）里的 `secret` 参数**在函数体内从未使用**
     （`Ui.kt:305-325`，无 `visualTransformation`/`PasswordVisualTransformation`）⇒ 真机屏幕上 **token 明文**。
     同时 `token` 走 `rememberSaveable`（`Ui.kt:204`）⇒ 进 Activity saved state（落盘的任务状态），生命周期比进程长。
  4. 全应用无 `FLAG_SECURE`（`grep -rn "FLAG_SECURE" *.kt` 无命中）⇒ 截屏/录屏/最近任务缩略图都能带出 3 里那一屏。
- **影响**：token 是 hub 的**唯一**认证因子（`server.mjs:296`），拿到即等于拿到「在你电脑上跑 pi」的权限（可读会话、发包、删会话）。
  局域网 HTTP 明文（`AndroidManifest.xml:13` `usesCleartextTraffic="true"`）让同网段嗅探也能直接截 Bearer。
- **建议**：`Field` 里接上 `secret` 分支（`PasswordVisualTransformation()` + 一个「👁 显示」开关）；
  `allowBackup="false"`（或加 `dataExtractionRules` 排除 `pi-hub.xml`）；token 迁 `EncryptedSharedPreferences`；
  设置页 `Modifier` 上加 `FLAG_SECURE`（`window.setFlags`，仅设置页/状态弹窗）；
  `usesCleartextTraffic` 收窄成 `networkSecurityConfig` 白名单（只允许局域网私有段明文）。
- **验收**：`adb shell dumpsys window | grep -i secure` 在设置页为 true；`adb backup -f /tmp/t.ab dev.pi.hub` 后
  `tar tf` 里无 `shared_prefs/pi-hub.xml`（或该文件不含 token 明文）；截图里 token 显示为 `••••`；
  `grep -c visualTransformation Ui.kt` ≥ 1。

---

## 3 P1

> P1 判据：能力缺口、可感知的性能/内存损耗、有明确收益但需要一点结构改动。共 **10 条**。

### P1-1 流中插话 / 排队整套缺失（`steer` + `queue` 事件 + `streamingBehavior` + `follow-up-mode`）

- **现象**：`send()` 在 `st0.streaming` 时**直接 return**（`ViewModel.kt:550`），输入框「停止」是唯一动作；
  `POST /steer`（`server.mjs:472`）无客户端调用；`queue` 事件掉出 `when`（`ViewModel.kt:862-1108`）；
  `queue/clear` 只在 abort 时调一次（`ViewModel.kt:634`）。
- **影响**：用户想「补一句」只能先停止整轮（丢掉后半段回答）；端到端一体的 steer 能力在手机上等于不存在。
  服务端 queue 里堆了什么，UI 完全不知道。
- **锚点**：`ViewModel.kt:550`、`Ui.kt:619-624`、`Api.kt:365`（prompt 无 `streamingBehavior`）。
- **建议**：`send()` 在 streaming 时改走 `api.steer(id, text)`（乐观插入一条 `queued` 气泡）；
  接 `queue` 事件渲染「待发队列」chip 行；`prompt` 补 `streamingBehavior` 参数（queued 语义）。
- **验收**：流式期间输入并发送，服务端 `POST /steer` 200，气泡出现「插话」标记且答案确实采纳该内容；
  `queue` 事件到达时 chip 行显示文本；abort 后文本回填输入框（现有行为不回退）。

### P1-2 `entries` 未接：压缩前历史与被放弃分支永久不可见

- **现象**：`GET /v1/sessions/:id/entries`（`server.mjs:388`，含 `since`/`limit`/`409 stale_cursor`）零调用；
  只有 `/history`（会被 compaction 抹平 + 只走当前 leaf 分支）。`entry_appended` 也是空实现（`ViewModel.kt:1097`）。
- **影响**：会话被压缩过一次后，早期的原始轮次在手机上**彻底消失**（服务端还留着）；分叉出来的弃枝同理。
  用户看到「历史变短了」无法自查。
- **锚点**：无客户端锚点（缺口）；相关：`ViewModel.kt:1096-1097`、`Api.kt:283`（history 的唯一入口）。
- **建议**：会话页加「完整历史」入口，按 `limit=200` + `nextSince` 增量拉 entries，渲染压缩标记分隔线；
  `entry_appended` 先做「未知条目折叠成一行」的最小渲染。
- **验收**：对一个已压缩会话，UI 能翻到压缩前的轮次；`409 stale_cursor` 时自动退回 `/history`（错误码已能识别，见 `Api.kt:144`）。

### P1-3 `ui_notify` 三个方法被丢弃（`setWidget` / `setTitle` / `set_editor_text`）

- **现象**：`ViewModel.kt:765-767` 显式 `Unit`（注释「本批故意不实现」）。服务端**完整透传**这三个方法的真实字段：
  `setWidget→widgetKey/widgetLines`、`setTitle→title`、`set_editor_text→text`（`pi-session.mjs:519-534`）。
- **影响**：依赖这几个 API 的扩展（进度面板、动态标题、命令预填输入框）在手机上**静默失效**——不报错、不提示，用户以为扩展坏了。
  其中 `set_editor_text` 是「扩展命令帮我填好 prompt」的唯一通道，丢掉它等于该类命令在手机上不能用。
- **锚点**：`ViewModel.kt:745-769`；服务端字段见 `pi-session.mjs:519-534`。
- **建议**：`setStatus` 已经做了按键覆盖，`setWidget` 复用同一套（`statusOverrides` 改成 `Map<widgetKey, List<String>>`，
  底栏上方一个可折叠 widget 区）；`setTitle` 写 `currentTitle`（加 `titleOverride` 字段，`session_renamed` 优先级更低即可）；
  `set_editor_text` 写进输入框（走已有的 `draftRestore` 通道 `ViewModel.kt:646`）。
- **验收**：造一个 `ctx.ui.setTitle/setWidget/setEditorText` 的测试扩展，三项在真机分别体现为标题变化 / widget 行 / 输入框预填。

### P1-4 会话列表：首屏 50 是真的，但没有「翻页」，第 51–1000 条一次性全拉

- **现象**：首屏 `sessions(limit = SESSIONS_PAGE=50)`（`ViewModel.kt:194`、`1637`）✅；但「全量」是
  `limit = FULL_SESSIONS_LIMIT = 1000`（`ViewModel.kt:263/291`、`1639`）——**一次请求、一次全量入内存**，
  `before` 游标参数（`Api.kt:250-258` 已实现编码）从未被调用方传入。
- **影响**：`UiState.sessions` 常驻最多 1000 个 `SessionItem`（各带 preview 文本）；`workspaces` 每次刷新重算
  （`ViewModel.kt:1435-1445` 双层过滤 + 排序，O(n·m)）；触发点还不少：`openSession`(360)、`settled`(1044)、
  `setModel`(1340)、`addWorkspace`(1395)、删除后(1496)，靠 5 s 节流（`lastSessionsFetchAt`）挡。
- **锚点**：`ViewModel.kt:194 / 263 / 291 / 1435`、`Api.kt:250-281`。
- **建议**：抽屉滚到底时用 `before = 最后一行的 updatedAt` 追加一页（50 条），`sessionsFull` 只在真拉完才置 true；
  `mergeWorkspaces` 用 `remember` 或增量维护，别每次全量重排。
- **验收**：抽屉滚到底触发 `GET /v1/sessions?limit=50&before=<ISO>`（服务端访问日志可见），
  PSS 在含 500 会话的机器上不随会话总数线性增长；`sessionsFull` 在未滚到底前保持 false。

### P1-5 历史无窗口化：`history(limit=0)` 把整份会话读进内存

- **现象**：`openSession` 调 `ensureApi().history(session.id)`，`limit` 走默认 **0 = 不截断**（`Api.kt:283`，
  `ViewModel.kt:366`）。服务端 `limit` 语义是**尾部 N 条**（`server.mjs:91` `out.slice(-limit)`），
  即可以只要最近 200 条。
- **影响**：几千条消息的长会话在手机上一次性构造成 `ChatMessage`（每条带全文 + reasoning + usage），
  冷开即峰值内存；叠加 `buildTurns` 在 `Ui.kt:503` 与 `Ui.kt:1141` **算两遍**（每次 `st.messages` 变都会重算），
  以及 `_state.update { messages = messages.map { … } }` 的全量拷贝（`ViewModel.kt:1035`、`1194`、`850`）。
- **锚点**：`ViewModel.kt:366`、`Api.kt:283`、`Ui.kt:503`、`Ui.kt:1139-1145`。
- **建议**：首屏 `history(limit=200)`，向上滚到顶再拉更早（服务端目前只有 tail 语义，需要 `before` 游标或客户端按 `entryId` 截断——
  这是**服务端缺一个能力**，可先只做「最近 200 条 + 明确提示"已折叠更早内容"」）；
  `buildTurns` 结果提到一个 `remember` 里，`MainScreen` 与 `MessageList` 共用。
- **验收**：打开 2000 轮会话，`dumpsys meminfo` 的 Java heap 增长 < 现有的 1/3；`buildTurns` 每次 state 变化只跑 1 次（可用 `Recomp` 同类计数验证）。

### P1-6 图片附件：整文件读进内存（上限 64 MB），且未处理 EXIF 旋转

- **现象**：`loadImagePayload` 先 `readBytes(context, uri, 64MB)` 把原始字节全读入（`Attachments.kt:60-63`），
  再 `inJustDecodeBounds` + `inSampleSize` 解码 + `createScaledBitmap` + JPEG 82 + base64。
- **影响**：一张 50 MB 的 HEIC/全景图在低端机上可 OOM（`readBytes` 的 `readBytes()` 还会二次扩容）；
  base64 后体积再 ×1.37 常驻一次请求体。竖拍照片少了 EXIF 方向处理，方向错（pi 那边看到的是旋转前的图）。
- **锚点**：`Attachments.kt:60-63`（整读）、`Attachments.kt:66-100`（解码链路）、`ViewModel.kt:589-598`（4 张顺序处理）。
- **建议**：bounds 阶段用 `contentResolver.openInputStream` 的 `BitmapFactory.Options.inJustDecodeBounds`
  + `openInputStream` 二次读（服务端的 `loadThumbnail` 已是这种写法，`Attachments.kt:104-114` 可复用），
  只有 `sample == 0` 且文件 < 8 MB 时才整读；补 `ExifInterface` 旋转。
- **验收**：发一张 40 MB 原图，`dumpsys meminfo` 峰值增量 < 120 MB 且不崩；竖拍照片在 pi 侧方向正确。

### P1-7 `usage` 事件每 500 ms 替换整条消息 → `messages` 列表换引用 → 列表级重组 + O(n) 重算

- **现象**：`usage` 分支 `messages.toMutableList().also { it[idx] = … }`（`ViewModel.kt:1087-1093`），每 500 ms 一次
  （服务端节流，`README`「`usage` … 500 ms 节流」）。`StreamDraft` 已把正文增量拆出去了，但 **usage 又把它拉回 `UiState`**。
- **影响**：上一轮实测流式 `main=9 / list=7` 的重组数据（`.pi/plans/ui-r2/REPORT.md` §5）在长回答里会被 usage 事件打破：
  每次 usage → `st.messages` 换引用 → `Ui.kt:503` 与 `1139/1141` 两处 `remember(st.messages)` 重算 `buildTurns`（O(n)）
  → `LazyColumn` 全量 diff → 可见 item 因读 `st.*` 而重组。
- **锚点**：`ViewModel.kt:1087-1093`、`Ui.kt:503`、`Ui.kt:1139-1145`、`ViewModel.kt:1032-1039`（settled 也整表 map）。
- **建议**：把「流式气泡的 usage」也放进 `StreamDraft`（加 `usage` 字段），只在 `assistant_message`/`settled` 落一次 `messages`；
  `buildTurns` 提到 `MainScreen` 算一次、`MessageList` 收参数。
- **验收**：`setprop debug.pihub.recomp 1` 跑 900 词回答，`RECOMP settled main=… list=…` 的 list 计数应接近 1（现在会 ≈ 回答秒数×2）。

### P1-8 TTS：整篇朗读无分段进度，且 `tick()` 在 `speak()` 失败时会提前触发 `onDone`

- **现象**：`speakChunks` 里若 `engine.speak(...) != SUCCESS` 立刻 `tick()`（`Tts.kt:88-92`），
  会从 `remaining` 里扣掉一条并未入队的句子；若第一句就失败，`remaining` 归零 → `onDone` 提前回调
  → `speakingKey` 被清，UI 认为读完。队列本身没有长度上限：20 KB 回答切成 ~7 段全部 `QUEUE_ADD` 进引擎。
- **影响**：朗读中途个别段失败时，UI 的喇叭图标状态与实际播放脱钩；长文朗读无法暂停/跳段（只有 stop）。
  属体验瑕疵，非崩溃。
- **锚点**：`Tts.kt:70-107`、`ViewModel.kt:525-537`。
- **建议**：`tick()` 只在 `onDone/onError` 回调里调；`speak()` 失败时改用「补发一次 `QUEUE_FLUSH` 空串」策略并记一次 error；
  长文按段懒入队（一次 2 段，播完再补），顺带能做「下一段」。
- **验收**：构造一个第 1 段必失败的场景（`setLanguage` 不支持），UI 不应显示「读完了」；20 KB 回答朗读时 `dumpsys audio` 队列长度 ≤ 3。

### P1-9 `HubApi` 实例会被重复创建（各自一套 OkHttp 线程/连接池）

- **现象**：`connect()` 里 `HubApi(prefs.config()).also { api = it }`（`ViewModel.kt:191`）与 `ensureApi()`（`175-180`）
  各自 `HubApi(...)`；`saveConfig` 置 `api = null`（`232`）后再 `connect()` + `refreshSessions()`（`236-237`）会连开两次。
  每次 `HubApi` 构造一个新的 `OkHttpClient`（`Api.kt:152`），旧实例的 idle 连接与 `Dispatcher` 线程要等 GC + 5 min 空闲才回收。
- **影响**：设置页反复「保存并连接」可堆积若干 idling 线程/连接；不是泄漏（最终回收），但会短暂抬高 fd/线程数。
- **锚点**：`ViewModel.kt:175-180 / 191 / 232-237`、`Api.kt:152-157`。
- **建议**：`HubApi` 只改 `cfg`（已有 `@Volatile var cfg`），`OkHttpClient` 提成 `companion object` 单例；`saveConfig` 不置 null。
- **验收**：连点 10 次「保存并连接」，`adb shell dumpsys | grep "OkHttp"` 或 `ps -T` 的线程数不增长。

### P1-10 `closed` 事件不处理 + 无 `GET /state` 兜底：重连语义全靠"读循环 EOF"

- **现象**：`closed`（子进程退出，`server.mjs` 事件表）掉出 `when`；客户端重连的唯一触发是 `events()` 返回/抛错
  （`ViewModel.kt:441-460`）。而服务端在子进程退出后**并不关 SSE 连接**（`server.mjs:260-284` 只挂 `req/res close` 清理）。
- **影响**：结合 P0-1，子进程死了以后客户端可能一直**连着一条不发事件的旧流**，UI 停在「生成中」（`streaming=true`），
  只有 75 s 心跳判死能救——而心跳判死又可能被 P0-1 里的旧连接刷着 `lastFrameAt` 而失效。
- **锚点**：`ViewModel.kt:862-1108`（无 `closed` 分支）、`Api.kt:558`（90 s 读超时是最后兜底）、`server.mjs:260-284`。
- **建议**：接 `closed` → 立刻 `stopSse()` + 弹一次「会话已断开，正在重建」+ 用 `POST /sessions {id}` 或 `GET /state` 确认。
- **验收**：服务端 `kill` 掉 pi 子进程，客户端 3 s 内出现明确提示并自动重建，而不是等 75–90 s。

---

## 4 不改/不值得改

逐条给出「为什么现在不该动」，避免下一轮返工。

1. **OkHttp 连接池 / Dispatcher 默认值**：`Api.kt:152-157` 没配 `ConnectionPool`/`Dispatcher`，用 OkHttp 默认
   （5 个 idling 连接、5 min；maxRequests 64 / per-host 5）。本场景是「1 台服务器 + 1 条 SSE + 偶发 REST」，
   默认值完全够；调它没有可测收益。**唯一该改的是 `readTimeout`（P0-3）**。
2. **SSE 每次重连 `http.newBuilder().build()`（`Api.kt:558`）**：怀疑「每次新建客户端会漏连接池」是**错**的。
   反编译 `okhttp-4.12.0.jar` 的 `OkHttpClient$Builder(OkHttpClient)` 字节码确认：构造函数直接
   `putfield dispatcher ← okHttpClient.dispatcher()`、`putfield connectionPool ← okHttpClient.connectionPool()`
   ——**引用共享**，不新建池。所以这里只多一次轻量对象分配，不值得改成缓存 client。
3. **`StreamDraft` 拆 flow + 33 ms 合批**：上一轮已实测（jank 33.6–45.7% → 8.8–12.5%，`main=9/list=7`），
   本轮不应重做；剩余收益只在 usage 事件（P1-7），别顺手重构消息模型。
4. **Markdown 解析**：`Markdown.kt:262-263` 已做按 block 的增量缓存（`MarkdownBlockCache.blocksFor`，
   只重解析末尾变化段）+ `Ui.kt:269` 按 `key(index, block)` 复用 AnnotatedString，且带 `mdverify` 自检开关。
   再优化属边际收益，且极易引入渲染不一致。
5. **LazyList key**：`Ui.kt:952/960/1181/2051/2066/2077/2726` 全部显式带 key，且有静态检查
   `.pi/plans/ui-r2/check-lazy-keys.sh`（7 处，合规 0）。唯一要动的是 key **来源**（P0-2 的 `nextKey`），不是 key 形式。
6. **心跳/轮询定时器**：`FRAME_CHECK_MS=5s`（`ViewModel.kt:1633`）、`LEASE_INTERVAL_MS=30s`（`1635`）、
   `SESSIONS_THROTTLE_MS=5s`（`1641`）、`DELTA_FLUSH_MS=33`（`1643`）——量级都对（服务端心跳 15 s、空闲回收 10 min）。
   别为了省电再把 lease 拉长（会撞 10 min 回收）；真正的问题在连接**没关**（P0-1），不是间隔。
7. **`token` 掩码展示（状态弹窗）**：`Ui.kt:2168-2170` 已经做 `前4…后4`，这块是对的；
   P0-4 要修的是**设置页输入框**和**备份/截图**，别把这里也改掉。
8. **剪贴板复制**：`CopyButton`（`Ui.kt:1363` 附近）与「复制工作区路径」（`Ui.kt:2401`）都是用户显式点击，
   不构成泄漏面；不需要 undo/自动清空。真要说，可在 Android 13+ 依赖系统自带的剪贴板隐私提示。
9. **TTS 音频焦点/断句**：`TtsEngine` 的 `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` + 按句切 3200 字（`Tts.kt:110-165`）
   是合理实现，除 P1-8 的 `tick()` 边界外不必重写。
10. **`distinctBy { it.id }` 兜底（`Api.kt:279`）**：上一轮的服务端修复已从源头去重，这行现在是**冗余但便宜**的防御，
    保留（旧服务端兼容）。同理 `model` 的 JSON 对象兜底（`Api.kt:265-270`）。
11. **`usesCleartextTraffic="true"` 全开**：单独看不值得大改（hub 无 TLS 是已知限制，见 `../pi-hub/README.md`「限制」），
    但**必须**与 P0-4 的备份/截图问题一起评估——真要动就换成 `networkSecurityConfig` 私有段白名单，别为此引入 TLS。

---

## 5 证据

### 5.1 锚点清单（全部 file:line，共 40+ 处，核心 20 处）

| 编号 | 锚点 | 支撑的结论 |
|---|---|---|
| A1 | `app/src/main/java/dev/pi/hub/ViewModel.kt:147` | `nextKey` 普通 `var`，跨线程自增（P0-2 直接证据） |
| A2 | `…/ViewModel.kt:557,622,868,876,937,950,976,1021,1167` | 9 处 `nextKey++`，主线程与 IO 线程都有 |
| A3 | `…/ViewModel.kt:333,383,404` | `sseJob?.cancel()` 三处，均无 `activeSseCall?.cancel()`（P0-1） |
| A4 | `…/ViewModel.kt:417,439,452` | 只有看门狗 cancel；`activeSseCall` 被新连接覆盖，旧 call 不可达 |
| A5 | `…/ViewModel.kt:150-153,1126-1130` | 全局单缓冲 `pendingText/Owner`，跨会话互踩 |
| A6 | `…/ViewModel.kt:860-861` | `flushPendingDeltas()` 在 `currentId` 守卫**之前** |
| A7 | `…/ViewModel.kt:163-164` | `lastFrameAt` 全局单值（心跳串台） |
| A8 | `…/Api.kt:152-157` | `readTimeout(0)` 无限（P0-3 直接证据） |
| A9 | `…/Api.kt:558` | SSE 才 90 s 读超时（顺序反了） |
| A10 | `…/Api.kt:542-598` | `events()`：`withContext(IO)` + 阻塞 `readUtf8Line` 循环，无 `isActive` 检查 |
| A11 | `…/Api.kt:618-626` | token 明文 `SharedPreferences`（P0-4） |
| A12 | `app/src/main/AndroidManifest.xml:9` | `allowBackup="true"`，无 `dataExtractionRules` |
| A13 | `app/src/main/AndroidManifest.xml:13` | `usesCleartextTraffic="true"` |
| A14 | `…/Ui.kt:242` + `305-325` | `secret=true` 传入，`Field` 内未使用（P0-4 直接证据） |
| A15 | `…/Ui.kt:204` | token 进 `rememberSaveable`（Activity saved state） |
| A16 | `…/Ui.kt:1181` / `2051,2066,2077,2726` | LazyList key（`it.key` / 前缀收口） |
| A17 | `…/Ui.kt:503,1139-1145` | `buildTurns` 每 state 变化算两遍（P1-5/P1-7） |
| A18 | `…/ViewModel.kt:366` + `Api.kt:283` | `history(limit=0)` 全量（P1-5） |
| A19 | `…/Attachments.kt:60-63,66-100` | 64 MB 整读 + 解码链路（P1-6） |
| A20 | `…/ViewModel.kt:745-769` | `ui_notify` 三方法 `Unit`（P1-3 直接证据） |
| A21 | `…/ViewModel.kt:1096-1097` | `entry_appended` 空实现 |
| A22 | `…/ViewModel.kt:550` | streaming 时 `send()` 直接 return（P1-1） |
| A23 | `…/ViewModel.kt:1284` + `Api.kt:225-227` | fork 只走 `userIndex/clone`，`entryId` 死代码 |
| A24 | `…/ViewModel.kt:194,263,291,1637,1639` | 首屏 50 / 全量 1000，无 `before` |
| A25 | `…/ViewModel.kt:191,232-237` + `Api.kt:152` | 重复 `HubApi`/`OkHttpClient` 实例（P1-9） |
| A26 | `…/Tts.kt:88-92,70-107` | `speak()` 失败即 `tick()`（P1-8） |
| A27 | `…/Markdown.kt:262-263,244-250` | 增量解析 + `mdverify`（§4-4 不改依据） |

### 5.2 服务端侧证据（用于判定"服务端有"）

| 锚点 | 内容 |
|---|---|
| `../pi-hub/src/server.mjs:294-755` | 36 条路由的 `if (method … url.pathname …)` 全量清单 |
| `../pi-hub/src/server.mjs:472-478` | `POST /steer` 存在且 200 |
| `../pi-hub/src/server.mjs:388-406` | `GET entries`：`since`/`limit`/`409 stale_cursor`/`nextSince` |
| `../pi-hub/src/server.mjs:605-639` | `compact` / `auto-compaction` / `auto-retry` / `steering-mode` / `follow-up-mode` |
| `../pi-hub/src/server.mjs:91` | history `limit` 是**尾部 N 条**（`out.slice(-limit)`） |
| `../pi-hub/src/server.mjs:197-224` | `mergedSessions`：`before` 严格小于 + 去重 |
| `../pi-hub/src/server.mjs:260-284` | SSE：15 s 心跳、`: live` 边界、`closed` 不主动断连 |
| `../pi-hub/src/server.mjs:453-469` | prompt 支持 `streamingBehavior`，命令超时 5 min |
| `../pi-hub/src/pi-session.mjs:512-535` | `ui_notify` 透传 `widgetLines/title/text`（P1-3 的服务端依据） |
| `../pi-hub/src/server.mjs:584` | `forked` 事件 |
| `../pi-hub/README.md`「API / SSE 事件」两表 | 契约基线 |
| `../pi-hub/.pi/plans/hub-gaps/CLIENT-CONTRACT.md:12,13,17` | commands 的 source 取值、entries 形状、sessions limit/before 语义 |

### 5.3 字节码证据（OkHttp 4.12.0，用于纠正"每次 newBuilder 漏连接池"的错误怀疑）

```
$ $HOME/android-dev/jdk/bin/javap -p -c 'okhttp3/OkHttpClient$Builder.class'
  public okhttp3.OkHttpClient$Builder(okhttp3.OkHttpClient);
    …
    13: invokevirtual  Method okhttp3/OkHttpClient.dispatcher:()Lokhttp3/Dispatcher;
    16: putfield       Field dispatcher:Lokhttp3/Dispatcher;
    21: invokevirtual  Method okhttp3/OkHttpClient.connectionPool:()Lokhttp3/ConnectionPool;
    24: putfield       Field connectionPool:Lokhttp3/ConnectionPool;
```
⇒ `newBuilder()` **共享** dispatcher 与 connectionPool（§4-2 的直接证据）。

### 5.4 已验证/未验证清单（诚实分档）

**直接证据（源码原文，无需设备）**：P0-2（A1/A2）、P0-4 的 1/2/3/4（A11–A15）、
P1-3（A20 + 服务端 `pi-session.mjs:512-535`）、P1-6（A19）、§4-2（5.3 字节码）、§4-4（A27）、§4-5（A16）。

**解释（服务端契约 + 客户端代码直接推得，逻辑闭环）**：§1 全部矩阵格、P1-1、P1-4、P1-5、§1.3 的 23 项计数。

**静态推断（机制成立，但影响量级需设备验证；本 lane 禁用 adb）**：
P0-1（泄漏条数/线程数、心跳串台的实测表现）、P0-3（真实断网下的挂起时长）、
P1-7（list 重组计数会从 7 涨到"回答秒数×2"）、P1-9（线程/fd 增量）、P1-10（`closed` 后多久才恢复）。

**已知未能验证的点（写下来而不是猜）**：
1. `sseJob.cancel()` 是否真的不关闭 socket —— 取决于 OkHttp/协程对"取消时阻塞在读"的处理，属 Java 阻塞 IO 的通用行为，
   代码里没有 `call.cancel()` 兜底，我按"不关闭"计；**设备侧一招可证**：切会话后 `ss -tnp` 看 6768 连接数。
2. `set_editor_text` 在本机实际有哪些扩展会用 —— 只核对了服务端透传，未核对具体扩展（`better-custom-provider` 不用这些 API）。
3. `loadImagePayload` 的 64 MB 整读在目标机型（华为）上的实际 OOM 阈值 —— 未实测，峰值估算基于 `readBytes` 的两倍扩容行为。
4. `history` 无窗口化对"最长会话"的实际影响 —— 没数用户具体会话条数（`~/.pi/agent/sessions` 未枚举，属另一 lane 的数据面）。

### 5.5 复现命令（设备 lane 可直接用）

```bash
# P0-1：切会话后连接是否收敛
adb -s <serial> shell "ss -tnp | grep -c 6768"      # 切 10 次会话前后对比

# P0-2：重复 key
adb -s <serial> logcat -b crash -d | grep -c 'was already used'

# P0-3：断网挂起
adb -s … shell "svc wifi disable"   # 或服务端 iptables DROP
# 观察 30–60 s 内是否出现错误横幅并解除 streaming

# P0-4：备份是否带走 token
adb -s … backup -f /tmp/pi.tab dev.pi.hub && tar tf /tmp/pi.tab | grep pi-hub.xml
# 截图里 token 是否掩码：
adb -s … shell screencap -p /sdcard/t.png

# P1-7：重组计数（现有开关）
adb -s … shell setprop debug.pihub.recomp 1 && adb -s … logcat -s RECOMP

# P1-4：是否真的在用 before 游标
# 服务端访问日志里应出现 /v1/sessions?limit=50&before=…
```

---

### 附：本轮没做、也不建议下一轮做的

- 不重跑上一轮的流式 A/B（`deltaflush 0/33` 已固化在代码里，A21–A23 之外的结论稳定）。
- 不为未接的能力（`steer`/`entries`/`widget`）先做"空 UI 占位"——每个都要先定交互，属于产品决策，不是审计结论。
- 不碰 `ui-r2` 的 check 脚本与 Lazy key 形式（§4-5）。
