# pi-hub-android

最小化的安卓客户端：通过 `pi-hub`（HTTP + SSE）访问电脑上的 pi agent。UI 对齐 DeepSeek 原生 App
（输入框/用户气泡/流式正文/深度思考折叠/抽屉历史），不含 WebView、不含 Flutter、无第三方 UI 框架。

- 服务端：`~/src/pi-hub`（`node bin/pi-hub.mjs serve`，默认 `0.0.0.0:6768`，Bearer token）
- 协议：`GET /v1/sessions`、`/history`、`/events`(SSE)，`POST /sessions|prompt|abort|thinking|name`，`DELETE`
- 与桌面共用同一批会话文件（`~/.pi/agent/sessions`），手机上开的会话桌面 `pi --resume` 可见

## 功能（当前）

| 模块 | 状态 |
|---|---|
| 连接配置（地址 / token / 工作目录） | ✅ 存 SharedPreferences |
| 会话抽屉：按今天/昨天/更早分组、live 绿点、长按删除 | ✅ |
| 新建对话（首条消息时创建会话，pi 自动命名） | ✅ |
| 历史读取（文件 / live 两种来源，工具调用合并成卡片） | ✅ |
| 流式正文 + 思考折叠 + 停止 | ✅ |
| Markdown：标题 / 粗斜体 / 行内代码 / 代码块 / 列表 / 引用 / 表格 / 链接 | ✅ 轻量自研渲染器 |
| 复制回答 | ✅ |
| 断线重连（SSE `since` + `: live` 边界去重） | ✅ |
| 语音（TTS/STT）、后台通知、附件、多模型切换 | ⬜ 未做 |

## 截图

| 首页 | 会话抽屉 | Markdown/表格 | 流式 |
|---|---|---|---|
| ![](docs/screenshots/01-home.png) | ![](docs/screenshots/02-drawer.png) | ![](docs/screenshots/03-markdown-table.png) | ![](docs/screenshots/04-streaming.png) |

## 构建 / 安装

```bash
export JAVA_HOME=$HOME/android-dev/jdk
export ANDROID_HOME=$HOME/android-dev/sdk
$HOME/.gradle/wrapper/dists/gradle-8.14.3-bin/*/gradle-8.14.3/bin/gradle :app:assembleDebug
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
```

minSdk 26 / target 35 / Compose + OkHttp（无 Room、无 Hilt、无导航库）。
首次启动填服务器地址与 token（`~/.config/pi-hub/token`），或直接写
`/data/data/dev.pi.hub/shared_prefs/pi-hub.xml`（调试用）。

## 关键实现点

1. **SSE 去重**：首次订阅 `since=0` 时服务端会回放环形缓冲；服务端在回放后写 `: live` 注释行，
   客户端在它之前忽略所有事件（历史已由 `/history` 渲染）。断线重连用 `since=最后 seq`，回放全部应用。
2. **反向列表**：`LazyColumn(reverseLayout = true)`，第 0 项是底部；长回答流式增长时仍贴底
   （正向列表 `scrollToItem(lastIndex)` 只能对齐到超长消息的顶部）。
3. **live 会话历史**：`/history` 对 live 会话走 RPC `get_messages`，服务端已规整成
   `{role,text,toolCalls,ts}`，与文件读取形状一致。
4. **工具噪音**：历史里成对的 `toolCall`/`toolResult` 合并为一张可展开卡片；`tool_end` 用 preview 覆盖。
5. **明文 HTTP**：daemon 无 TLS，客户端 `usesCleartextTraffic="true"`；出门请用 Tailscale/WireGuard。

## 已验证（P40 Pro / Android 12 / 1200×2640）

- 连接 `192.168.42.97:6768`（USB 网络共享），会话列表 200 条、抽屉分组正确
- 打开历史会话渲染 user 气泡 / assistant markdown / 工具卡片
- 新对话首句创建会话 → 流式逐字增长 → settle → 会话出现在抽屉（live 绿点）
- 停止按钮发出 `abort`，正文停在当前位置并出现复制按钮
- 长回答（表格 + 代码块）流式期间自动贴底，表格正常渲染
- 服务端 4xx（会话锁 409）以红色横幅显示具体原因（`open in another pi process ...`），不无限重连
