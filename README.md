# pi-hub-android

[![CI](https://github.com/xiaquwan1001/pi-hub-android/actions/workflows/ci.yml/badge.svg)](https://github.com/xiaquwan1001/pi-hub-android/actions/workflows/ci.yml)

通过 `pi-hub`（HTTP + SSE）遥控电脑上 pi agent 的安卓原生客户端：Kotlin / Jetpack Compose，无 WebView、无 Flutter、无第三方 UI 框架。
支持三档语言（跟随系统 / 简体中文 / English）与本地化日期/数字格式。

> **T7 / D10 形态说明（2026-12-27）**：目标形态是**薄壳 APK + web + L3 薄层**——web（`pi-hub-server/packages/web/`）为唯一第一方客户端业务实现，安卓退为薄壳（WebView 承载 web 同源页 + L3 平台适配：Keystore 令牌、TLS pin、外部分享入、分享卡片/分享出口、TTS、返回手势、安全区/全屏、系统语言/设备身份）。
> 本仓当前**仍是 Kotlin/Compose 原生实现并原样保留**（含原生签名链与全部安全断言）；薄壳工程在 `shell/`（D18：复用本公开仓发布 v2+，不新建仓）；**薄壳 UI 复验通过前不归档原生实现**。切换清单/回滚见 `docs/archive/maintenance-slim-r2/T7-SWITCH-CHECKLIST.md`。

- 服务端：npm `pi-hub-server`（CLI `pi-hub`）｜协议契约：内嵌 `pi-hub-server/packages/protocol/`（已并入 server）｜网页端：内嵌 `pi-hub-server/packages/web/`
- 与桌面共用同一批会话文件（`~/.pi/agent/sessions`），手机上的会话桌面 `pi --resume` 可见
- 版本以 [`CHANGELOG.md`](CHANGELOG.md) 与 [Releases](https://github.com/xiaquwan1001/pi-hub-android/releases) 为准

## 主要功能

- **会话与流式**：抽屉按工作区分组/折叠/搜索/分页、全局 SSE 实时状态、流式正文与思考折叠、停止/排队/插队、断线重连（`since` + `: live` 去重）、心跳判活。
- **消息操作**：复制/朗读/用量统计/分叉/选择文本/分享此轮/回到此处；过程块（思考、工具调用、工具输出）与系统通知均支持长按回到此处。
- **分享**：轮次/多选会话生成 Markdown（用户正文、标题去重、工具行带首段参数摘要），预览后可复制或经 `ACTION_SEND` 分享 `.md`；整会话可导出/分享 HTML。
- **排队消息**：底部「排队中消息」面板支持撤回/编辑/改序/切换插队↔排队；消息投递后本地与服务端队列影子都会清理，不再滞留。
- **附件与文件**：图片/文档多选（图片 ≤4、总计 ≤5、单文件 ≤32MB）、缩略图与图片查看器、文档上传后以 `[附件]` 路径交给 pi；正文/工具输出文件引用 chip 可下载或打开，抽屉内可浏览会话目录与上传目录。
- **工作区**：服务端工作区列表校验、自定义分组（多选目录）、工作区排序/固定/隐藏/不活跃标记、每工作区默认展示最近会话 +「查看全部」二级页。
- **连接与设置**：6 位码配对（设备令牌 Keystore 加密存储、可吊销）、多主机/地址测速与 TLS 证书指纹 pinning、工作目录历史/手动输入、主题三档、字号档位。
- **服务器运维**：重启/自更新（列出活跃会话并逐项选择是否重建 + 自定义「继续」提示）、状态卡、恢复开关；更新中显示已等待秒数，成功弹窗并展示服务端 changelog，失败/超时不弹成功；关于页可查本版与服务端更新内容。
- **扩展/插件/子代理**：`ui_request` 对话框、`ui_notify` 通知、插件三段只读总览、子代理列表面板与只读会话页（含 steer）。
- **其他**：本机 CHANGELOG 解析与版本升级一次性提示、用量弹窗（可滚动）、系统 TTS、凭据防泄漏（token 密码框/`FLAG_SECURE`/`allowBackup=false`）。

## 下载 APK

每个 `v*` tag 由 GitHub Actions 云 runner 构建签名 release APK 并挂到 Release（D18 起 v2+ 为 `shell/` 薄壳；旧 v1.x 原生包保留在历史 Release）：

<https://github.com/xiaquwan1001/pi-hub-android/releases/latest>

下载 `pi-hub-android-<tag>-release.apk` 安装（`adb install -r` 或手机上允许未知来源）。
Actions 的 `app-debug-apk` artifact 为 debug 签名，仅供自用，与 release 签名不同、不能直接覆盖。

## 从源码构建

```bash
export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest --offline -q
```

- minSdk 26 / target 35；Gradle wrapper 9.9.3、AGP 9.5.3（内置 Kotlin 2.2.21）、Compose、OkHttp（无 Room / Hilt / 导航库）。
- 首次启动填服务器地址与 token（`~/.config/pi-hub/token`），或直接用 6 位码配对；地址默认 `http://127.0.0.1:6768`，工作目录出厂为空。
- CI：`.github/workflows/ci.yml` 在 `ubuntu-latest` 跑 `assembleDebug` 并上传 artifact；推 `v*` tag 额外生成签名 Release。

## 设备配对（6 位码）

```bash
pi-hub start            # 启动 banner 打印配对码
pi-hub token --pair     # 只重新生成配对码（5 分钟、单次）
pi-hub token --devices                    # 查看已配对设备
pi-hub token --devices --revoke <id|name> # 吊销
```

手机「服务器设置 → 连接与地址」添加地址（端口写在地址里）→「设备与配对」输入 6 位码 → 完成。
服务端只存 token 哈希；手机端用 Android Keystore AES-256-GCM 加密后存私有 SharedPreferences。
解除本机配对只清手机记录；彻底作废需在电脑上 `--revoke`。主令牌仍可作为高级回退；支持 HTTPS 证书指纹 pinning。

## 使用教程与参考

- App 内「设置 → 关于与教程 → 使用教程」覆盖同 WiFi / 热点 / Tailscale / SSH 隧道 / 公网反代五种接法；电脑端 `pi-hub web --tutorial` 打开完整教程。
- 服务端部署、鉴权、协议兼容矩阵与接口文档见 [pi-hub-server](https://github.com/xiaquwan1001/pi-hub)。

## 许可

MIT。
