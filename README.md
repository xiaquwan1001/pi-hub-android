# pi-hub-android

[![CI](https://github.com/xiaquwan1001/pi-hub-android/actions/workflows/ci.yml/badge.svg)](https://github.com/xiaquwan1001/pi-hub-android/actions/workflows/ci.yml)

最小化的安卓客户端：通过 `pi-hub`（HTTP + SSE）访问电脑上的 pi agent。UI 对齐 DeepSeek 原生 App
（输入框/用户气泡/流式正文/深度思考折叠/抽屉历史），不含 WebView、不含 Flutter、无第三方 UI 框架。
支持三档语言（跟随系统 / 简体中文 / English）与本地化格式化。

- 服务端：npm `pi-hub-server`（CLI `pi-hub`；`pi-hub start` 起 hub，默认 `127.0.0.1:6768`，token 在 `~/.config/pi-hub/token`）
- 协议：契约包 `pi-hub-protocol`（`endpoints.json`：80 端点 / 38 SSE 事件 / 121 错误码；生成物与 `protocol.lock.json` 由生成器同步）
- 与桌面共用同一批会话文件（`~/.pi/agent/sessions`），手机上开的会话桌面 `pi --resume` 可见

## 功能（当前）

| 模块 | 状态 |
|---|---|
| 连接配置（地址 / token / 工作目录） | ✅ 存 SharedPreferences |
| 会话抽屉：按今天/昨天/更早分组、live 绿点、长按删除 | ✅ |
| 新建对话（首条消息时创建会话，pi 自动命名） | ✅ |
| 历史读取（文件 / live 两种来源，工具调用合并成卡片） | ✅ |
| 中间过程整体折叠（思考 + 工具调用合成一个「过程」标签，正文在外） | ✅ 过程组标题统一「过程 · 思考 N 轮、调用工具 M 次」（0.44.0+） |
| 悬浮 pill 显隐（0.52.0） | ✅ 「↑ 最早 / ↓ 最新」跟最近一次真实滚动方向走（上滚只弹最早、下滚只弹最新；贴底/跟随/未滚动收起）；「收起本轮」仅当展开过程组处于视口中部时显示 |
| 语言（i18n） | ✅ 设置「语言」三档：跟随系统 / 简体中文 / English（默认跟随系统；持久化 `Prefs.localeMode` 全局键）；切档即时生效；`Strings*.kt` 键表 + 回退链（当前表 → zh-CN → key）；服务端错误按 `error.<code>` 本地化；日期/数字/百分比/金额/文件大小/相对时间走 `LocaleFormat.kt`（与 web 同口径）；用户可见面硬编码 CJK 清零 |
| 全局 SSE（`GET /v1/events`） | ✅ 工作区组头实时状态（生成中蓝色转圈 / 未读绿点）；`live_sessions` 快照 + `session_live` 增量 |
| 流式正文 + 思考折叠 + 停止 | ✅ |
| Markdown：标题 / 粗斜体 / 行内代码 / 代码块 / 列表 / 引用 / 表格 / 链接 | ✅ 轻量自研渲染器 |
| 复制回答 | ✅ |
| 断线重连（SSE `since` + `: live` 边界去重） | ✅ |
| 推理强度（`get_available_thinking_levels` / `set_thinking_level`，逐会话） | ✅ |
| 用量统计弹窗（token/费用/缓存命中率/平均 tok/s/计费策略） | ✅ |
| 分叉会话（消息级 fork + 最新消息 clone） | ✅ |
| 侧边栏搜索（标题/预览/路径） | ✅ |
| 工作区（添加/移除/隐藏、按 cwd 分组、工作区内新建对话） | ✅ |
| 工作区 ⋮ 全量菜单（新对话/查看全部/导出分享/复制路径/移除或隐藏） | ✅ 所有工作区都有（含派生的与「未分类」） |
| 活跃会话 / 会话级不活跃（0.47.0） | ✅ 设置页「活跃会话」读 `maxLive`（`0` = 不限）、写 `POST /v1/settings`、活跃清单逐行回收槽位；会话标记不活跃（只 stop 不删文件）/ 打开前复活 |
| 每工作区只列最近 3–7 个会话 + 「查看全部 N 个会话 ›」二级页 | ✅ 条数按会话量与是否当前工作区决定，搜索时不再截断 |
| 选择模式分享（会话级 / 轮次级） | ✅ 侧边栏长按会话或工作区菜单「导出并分享」；会话内点某一轮进轮次选择；生成 markdown + 预览 + ACTION_SEND |
| 系统 TTS 朗读（逐条点读 / 自动朗读开关，分句入队、可打断） | ✅ |
| 附件：相册图片（压到长边 1568px base64 走 `prompt.images`） | ✅ |
| 附件：任意文档（上传到 hub，prompt 里追加 `[附件] <绝对路径>`） | ✅ |
| 上下文占用（`/stats` 的 `contextUsage`） | ✅ 底栏 `ctx N%`（>70 橙 / >85 红），点开复用同一个用量弹窗 |
| slash 命令补全（`/v1/commands`） | ✅ `/` 触发候选（≤8），skill/prompt/extension 三色角标，5 min 客户端缓存 |
| 停止 = 先清队列再 abort（`/queue/clear`） | ✅ 待发文本回填输入框，clear 失败直接 abort |
| 导出并分享（`/export` + `GET /v1/files`） | ✅ 落 cacheDir → FileProvider → `ACTION_SEND`（8 KB 流式，不再整块进内存） |
| 文件下载 chip（聊天正文/工具输出里的路径） | ✅ 点开下载面板：保存到「下载/pi-hub」/ 用其他应用打开 / 复制路径（Android 10+ 走 MediaStore，8–9 走 SAF） |
| 会话文件浏览（`/v1/files/list`） | ✅ 抽屉 ⋮ →「文件」：会话目录逐层 + 「上传目录」切换，点文件即下载面板；老服务端明说「不支持」 |
| 扩展 UI 对话框（`ui_request`） | ✅ 浮层四型 confirm/select/input/editor（editor 用 `prefill` 预填、带倒计时、`409` 提示已过期、uiId 幂等队列） |
| 扩展通知（`ui_notify`） | ✅ notify → 三色 banner；setStatus/setWidget/setTitle/set_editor_text 明确忽略（未实现，不静默改状态） |
| 工具实时进度 / 实时 token（`tool_progress` / `usage`） | ✅ 工具卡片按 `toolCallId` 替换预览；生成中气泡实时 token |
| 链路心跳判死（`heartbeat` data 帧） | ✅ 75 s 无帧 → cancel 当前流并按 `since=lastSeq` 重连 |
| 断线租约（`/lease`，30 s） | ✅ SSE 断开期间保活，`live:false` 自动停止打点 |
| 真机点验批次二（对话框 / 通知 / 分享） | ⬜ 待装包人工点验 |
| 会话列表分页（首屏 50 条 + 5 s 节流 + 全量按需补拉） | ✅ 服务端 `limit/before` 游标；二级页/长按多选/导出工作区前补拉全量；LazyList key 前缀收口（`ws-`/`s-`/`more-`/`wsall-`）+ `check-lazy-keys.sh` |
| 会话 id 唯一性（防 LazyColumn 重复 key 硬崩） | ✅ 客户端 `distinctBy { it.id }` 兜底；服务端 `/v1/sessions` 去重 + 过滤子代理 artifact 幽灵行 |
| 抽屉头部随滚动逐级收起（只留搜索行常驻） | ✅ 阈值驱动 `AnimatedVisibility`，列表状态不丢 |
| 连接状态三色点（绿/黄/红 + 点开看地址/Token 掩码/最近错误） | ✅ 挪到抽屉底部「服务器设置」行；顶部不再有连接文案 |
| 自动朗读开关（顶栏图标，两态） | ✅ 从侧边栏移出 |
| 工作区层级缩进 + 折叠（▼/▶，状态持久化） | ✅ 折叠项不进 ⋮ 菜单 |
| 主界面「工作目录」可交互（最近 8 个 + 手动输入） | ✅ 点选即切工作区；`Prefs.recentCwds` |
| 主题三档（跟随系统 / 浅色 / 深色） | ✅ `Prefs.themeMode` → `AppRoot` 的 `PiTheme(dark = ...)`；设置「显示」页切换 |
| 字号（跟随系统 + 小/标准/大/特大/特大+） | ✅ 只缩放 sp（`Density(density, fontScale)`），dp 布局不变；`Prefs.fontScale` |
| 设置归类（六类首页 + 二级页） | ✅ 连接与地址（添加服务器 / 一键测速 / 自动换线选最快 / 保存连接）/ 设备与配对 / 显示 / 数据与缓存 / 服务器运维 / 关于与教程；设置页 composable 在 `Settings.kt` |
| 本版更新内容 + 更新后一次性提示 | ✅ 本机 `CHANGELOG.md`（gradle `copyChangelog` → assets）解析；`lastSeenVersion` 变化时弹一次前 3 条 |
| 服务端运维（重启/更新/中断会话） | ✅ `/v1/admin/{status,restart,update,settings}`；重启前列出 live 会话 + 二次确认 + 轮询；**恢复中断会话默认开**（0.50.0+，`settings.resumeAfterRestart=false` 显式关仍生效）；终态必清进度不卡死 |
| 智能推荐连接地址 | ✅ `/v1/reach` 全量候选 + 手机侧实测 → 纯函数 `recommendAddresses`；推荐项自动填输入框，**不自动切** |
| 底栏模型切换（按 provider 分组，显示上下文窗口/推理标记） | ✅ `POST /v1/sessions/:id/model`；chip 显示当前模型别名 |
| 底栏 chip 行（ctx → 推理 → 模型 → 插件） | ✅ 单行 `horizontalScroll` 不换行（窄屏/特大字号可拖到最后一项） |
| 底栏「插件」弹层（三段只读） | ✅ `GET /v1/plugins`：**主机已安装（只读）**（settings 包/扩展/npm/本地包，含 `errors`）/ **本机 hub 已加载**（ok/error + 启动参数 + 来源）/ **客户端接入点**；旧服务端回退 `/v1/extensions` 并标注「旧服务端」 |
| 凭据与截图防护 | ✅ token 输入框默认 `PasswordVisualTransformation` + 眼睛切换；`allowBackup="false"`；设置页 `FLAG_SECURE`（退出即 remove） |
| SSE 连接生命周期 | ✅ `stopSse()` 统一 cancel 阻塞中的 Call（切会话/新建对话/onCleared）；帧时间戳与增量缓冲按订阅（`SseSession`）归属 |
| 请求超时 | ✅ 主客户端 `readTimeout 30s` + `callTimeout 60s`；`prompt` 单独 6 min/7 min；导出 120 s 兜底复位 |
| 消息手势（对齐参考 App） | ✅ 单击无动作；长按 400ms 弹锚定菜单（复制全文/朗读/用量统计/分叉会话/选择此轮/分享此轮），常驻图标已移除 |
| 历史懒加载 | ✅ 打开会话只拉最近 60 条，列表顶部「加载更早的消息」再全量替换（不整页转圈） |
| 设置页返回键 | ✅ 设置首页 `BackHandler` 回聊天页、二级页回设置首页；首连页不拦返回键 |
| 抽屉返回键语义（打开时按返回 = 关抽屉） | ✅ `BackHandler(enabled = drawerState.isOpen)` |
| 语音识别、后台通知 | ⬜ 未做（识别用输入法） |

## 截图

真机（ELS-AN00，1200×2640）实拍，历史截图（版本 `v0.2.0`；当前 0.55.x 的语言设置、悬浮 pill 等界面以实际构建为准）：

| 会话页（Markdown 表格） | 会话抽屉（多工作区） | 关于页（版本 / 更新检查） | 搜索会话 |
|---|---|---|---|
| ![](docs/screenshots/01-chat.png) | ![](docs/screenshots/02-drawer.png) | ![](docs/screenshots/03-about.png) | ![](docs/screenshots/04-search.png) |

## 下载 APK（Release）

每个 `v*` tag 由 GitHub Actions 云 runner 构建**签名 release APK** 并挂到 Release：

<https://github.com/xiaquwan1001/pi-hub-android/releases/latest>

下载 `pi-hub-android-<tag>-release.apk`，`adb install -r` 或手机上直接安装（需允许安装未知来源）。
每次 CI 的 `app-debug-apk` artifact 也能从 Actions 页面下载（debug 签名，仅供自用；与 release 签名不同，不能直接覆盖）。

版本与 tag、`versionName` 三者一一对应，**以 [`CHANGELOG.md`](CHANGELOG.md) 与 Releases 页为准**
（本 README 校订时为 **v0.57.1**，versionCode 88）；发版时先改 `app/build.gradle.kts` 的 `versionName/versionCode`，再打同名 tag。

## 从源码构建

```bash
./gradlew :app:assembleDebug          # 需要 JDK 17+ 与 Android SDK（compileSdk 35）
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
```

Gradle wrapper 固定 **9.9.3**（`gradle/wrapper/gradle-wrapper.properties`，带 sha256 校验），
AGP **9.5.3**（要求 Gradle ≥9.6、build-tools ≥36.0.0）。AGP 9 自带 Kotlin 编译（built-in Kotlin）：
`org.jetbrains.kotlin.android` 插件已从构建里移除，只保留 compose 编译器插件（2.2.21，它的版本
同时把内置 KGP 对齐到 2.2.21）；`android.kotlinOptions{}` 也已移除，jvmTarget 跟随
`compileOptions.targetCompatibility`（17）。compileSdk / targetSdk 仍是 35，升级不动运行时行为。

minSdk 26 / target 35 / Compose + OkHttp（无 Room、无 Hilt、无导航库）。
首次启动填服务器地址与 token（`~/.config/pi-hub/token`），或直接写
`/data/data/dev.pi.hub/shared_prefs/pi-hub.xml`（调试用）；推荐用「6 位码配对」（见下节）而不是手抄令牌。
地址默认 `http://127.0.0.1:6768`（出厂值不含任何内网 IP），工作目录出厂为空——
新会话必须先选工作区或在设置里填默认目录，不会静默落到某个个人路径。

## 使用教程（App 内）

「设置 → 关于与教程 → 使用教程 ›」是一个独立二级屏（不含 token/地址，可截图）：五种网络
（同 WiFi / 手机热点 / Tailscale / SSH 隧道 / 公网反代）各一张可折叠卡片，写清
**电脑做什么 → 手机填什么（地址里直接带端口）→ 怎么配对（6 位码 / 一次性码 / 主令牌）→ 连不上怎么查**，
命令等宽显示、点右侧图标即复制。电脑侧的完整版（含 systemd、反代、换端口）用 `pi-hub web --tutorial` 打开。

## 设备配对（6 位码，一次交互）

不再靠「把长期令牌抄到手机上」，也不用 SSH 里批准：电脑上 `pi-hub start` 时屏幕/终端会显示
一个 **6 位配对码**（`pi-hub token --pair` 可再生成，5 分钟内有效、只能用一次）。
手机输码 → 手机自己生成 32 字节长期令牌 → `POST /v1/pair/claim` 换回设备记录，完事。
之后每个请求只带 `Authorization: Bearer <令牌>`，**不再有签名、时间戳、nonce**
（旧签名设备与旧路由在服务端仍保留，旧版 App 还能用）。

1. 电脑上（任选一种拿码）：

   ```bash
   pi-hub start            # 启动 banner 里直接打印「配对码 123456」
   pi-hub token --pair     # 只要码，不要重启服务
   ```

2. 手机「服务器设置 → 连接与地址」添加地址（端口写在地址里）→「设备与配对」卡片输入这 6 位码 → 点「配对」。
   成功即变「已配对」，立刻可用；同一个码再输一次会提示「这个码已经用过了」。
3. 管理与吊销：

   ```bash
   pi-hub token --devices                    # 已配对设备（id / name / platform / lastSeenAt / 是否吊销）
   pi-hub token --devices --revoke <id|name> # 吊销；手机下一次请求即 401 device_revoked，需重新配对
   ```

补充说明：

- 令牌对服务端是**哈希**存储（`devices.json` 里只有 `tokenSha256`，没有明文、没有公钥）。
- 手机上令牌用 Android Keystore 的 AES-256-GCM 密钥（别名 `pi-hub-secret-key`）加密后
  存私有 SharedPreferences（键 `deviceToken`，前缀 `enc:v1:`）；解密失败视为未配对并清键，不会崩溃。
- 主令牌（`~/.config/pi-hub/token`）仍然有效且只带 Bearer，curl / CI / 旧客户端不受影响；
  「设置 → 设备与配对 → 访问令牌（高级 / 回退）」就是它——配对出问题还能连回来，不会被锁在外面。
- 「解除本机配对」只清手机上的 `deviceId` / `deviceToken`；服务端 `~/.config/pi-hub/devices.json`
  里的记录还在，要彻底作废得在电脑上 `pi-hub token --devices --revoke <id>`。
- 卸载重装/清数据 = Keystore 密钥丢失，已存令牌解不开，重新配对即可。
- 默认走明文 HTTP（安全边界是 Tailscale/WireGuard/反代）；服务端 `pi-hub install --tls-init` / `--tls-cert`
  可开 HTTPS，客户端按配对载荷里的 `tlsFingerprint` 做证书指纹 pinning。

## CI

`.github/workflows/ci.yml` 只跑 GitHub 云 runner（`ubuntu-latest`，不挂自建 runner）：
JDK 21（temurin）+ `gradle/actions/setup-gradle@v6`（action 一律 node24 major，避免
"Node.js 20 is deprecated" 注解），SDK 用 runner 预装的（缺 `platforms;android-35` 或
`build-tools;36.0.0` 时用 sdkmanager 补），执行 `./gradlew :app:assembleDebug --no-daemon`，
上传 `app-debug.apk` artifact。
推 `v*` tag 时额外建 Release 并附上 `pi-hub-android-<tag>.apk`。
`concurrency` 同一 ref 去重、`timeout-minutes: 30`；云端不跑真机测试。

## 推理强度 / 用量 / 分叉 / 工作区

- **推理强度**：底部 chip 显示当前档位（关闭/最低/低/中/高/极高/最大），档位来自
  `get_available_thinking_levels`，切换即 `set_thinking_level`；打开会话时用
  `GET /v1/sessions/:id/thinking` 取该会话实际档位，无会话时用 `GET /v1/thinking` 的默认值。
- **用量统计**：每条回答的操作行有统计按钮，弹窗展示模型/单价（USD per 1M）、轮数与 LLM 调用数、
  输入/输出/总 token、缓存命中数与命中率、费用、平均生成速率（输出 tokens ÷ 生成耗时）、
  平均每轮输出、上下文窗口。历史会话的 usage 来自会话文件，live 会话来自 `assistant_message` 事件。
- **工作区列举与二级页**：`workspacePreviewLimit(total, active)` 决定每个工作区默认展示几条
  （`total≤3` 全给；`≤5→3`、`≤10→4`、`≤20→5`、`≤35→6`、其余 7；当前工作区 +1，封顶 7），
  超出时组末出现「查看全部 N 个会话 ›」，点进全屏二级页（状态 `UiState.expandedWorkspace`，可返回）。
  搜索命中的会话**不截断**。
- **选择模式**：长按会话行 → 会话级选择（顶部 `已选 N / 全选 / 取消`，底部 `生成分享内容 / 删除选中 / 取消`；
  长按不再直接删除）。会话内点某一轮 → 轮次级选择（2dp primary 描边 + 对勾）。两种都生成 markdown
  （会话级取 `/history?limit=40`，工具调用折叠成 `- 工具: name`；轮次级保留原文），先弹「待分享内容」预览
  （分享/复制/取消），文件落 `cacheDir/share/`。
- **分叉**：回答下方分叉按钮。后面还有 user 消息时调 `fork`（`userIndex` 由服务端用
  `get_fork_messages` 解析），新会话保留到本条回答；已是最新回答时调 `clone` 复制整个分支。
  新会话名追加 `· 分支`，原会话不受影响。
- **工作区**：抽屉「新建工作区」填电脑绝对路径（服务端 `GET /v1/workspace` 校验存在且是目录）；
  会话按 cwd 分组，工作区行 `+` 直接在该目录开新对话；自定义工作区可用 ⋮ 移除。

## 语音朗读（TTS）

- 纯系统 API `android.speech.tts.TextToSpeech`，无插件、无网络；中文优先、回退系统语言。
- 每条助手消息下有喇叭按钮：再点一次 = 停止；抽屉里有「自动朗读回答」开关（持久化）。
- 长文本按句切块（3200 字符/块）入队，`QUEUE_ADD` 顺序播放；`AudioFocus` 用
  `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`，不打断用户音乐。
- 朗读前把 markdown 转纯文本（去标题/列表/链接/表格语法，保留代码内容）。

## 附件

- **图片**：系统照片选择器（Android 13+ Photo Picker，旧版走 DocumentsUI）→ 应用内解码压缩
  （长边 ≤1568、JPEG 82）→ `prompt.images` base64。一次最多 4 张。
- **文档**：任意文件 ≤32 MB → `POST /v1/upload` 落盘到电脑
  `~/.cache/pi-hub/uploads/` → prompt 末尾追加 `[附件] /abs/path`，agent 用 `read` 工具读取。
- 输入框左侧回形针 → 图片/文件；发送前可移除；图片显示缩略图。
- **下载入口**：回答正文与工具输出里的文件路径会变成一行小 chip，点开就能保存到手机「下载/pi-hub」
  或用其他应用打开；另外抽屉 ⋮ →「文件」可浏览当前会话目录与上传目录（服务端需 ≥ 0.13.1）。
- 厂商坑：华为相册的 ContentProvider 对同一 URI 第二次 `openInputStream` 会返回 null
  （`decodeStream` 也不能 seek），所以图片先整块读进内存，再 `decodeByteArray` 两次。

## 关键实现点

0. **心跳与补状态**：服务端每 15 s 发一条无 `id:` 的 `data:{"type":"heartbeat"}`（不占 `seq`），
   客户端 75 s 无任何帧判链路半开并主动重连；重连（`since>0`）时服务端会先补发仍在校工具的
   `tool_start`/`tool_progress`（带 `replay:true,elapsedMs`），按 `id` 复用卡片、不重复插入。
1. **SSE 去重**：首次订阅 `since=0` 时服务端会回放环形缓冲；服务端在回放后写 `: live` 注释行，
   客户端在它之前忽略所有事件（历史已由 `/history` 渲染）。断线重连用 `since=最后 seq`，回放全部应用。
2. **反向列表**：`LazyColumn(reverseLayout = true)`，第 0 项是底部；长回答流式增长时仍贴底
   （正向列表 `scrollToItem(lastIndex)` 只能对齐到超长消息的顶部）。
3. **live 会话历史**：`/history` 对 live 会话走 RPC `get_messages`，服务端已规整成
   `{role,text,thinking,toolCallId,toolCalls,ts}`，与文件读取形状一致。
4. **工具噪音**：历史里成对的 `toolCall`/`toolResult` 合并为一张可展开卡片（按 `toolCallId` 配对）；
   `tool_end` 用 preview 覆盖。展示层 `buildDisplayItems()` 把「思考 + 中间工具」折成一个「过程」标签，
   正文在标签外——纯函数、单测见 `ProcessGroupTest`。
5. **传输安全**：默认明文 HTTP（客户端 `usesCleartextTraffic="true"`），出门请用 Tailscale/WireGuard；
   服务端开 TLS 后客户端走证书指纹 pinning。
6. **凭据与截图**：token 存私有 `SharedPreferences` 且 `allowBackup="false"`（不随备份/换机迁移外流）；
   设置页输框默认密文 + 眼睛切换，该页 `FLAG_SECURE`（退出即 remove，不会把会话页也变安全窗口）。
   `EncryptedSharedPreferences`（需引 `androidx.security-crypto`）记入下一轮，本版未引依赖。
   设备令牌用 Android Keystore（AES-256-GCM）加密后存私有 SharedPreferences，明文不落盘（见「设备配对」）。

## 已验证（P40 Pro / Android 12 / 1200×2640）

- 连接 `127.0.0.1:6768`（USB 网络共享），会话列表 200 条、抽屉分组正确
- 打开历史会话渲染 user 气泡 / assistant markdown / 工具卡片
- 新对话首句创建会话 → 流式逐字增长 → settle → 会话出现在抽屉（live 绿点）
- 停止按钮发出 `abort`，正文停在当前位置并出现复制按钮
- 长回答（表格 + 代码块）流式期间自动贴底，表格正常渲染
- 服务端 4xx（会话锁 409）以红色横幅显示具体原因（`open in another pi process ...`），不无限重连
- 朗读：手动点读短回答 / 自动朗读开关朗读长回答；系统 TTS 实际合成并播放（`AudioPlayerStateMonitor` 可见）
- 图片附件：照片选择器 → 缩略图 → 发送 → 模型正确描述图片内容
- 文档附件：`pi-note.txt` → hub 落盘日志 → 模型读到 `hello attachment`
