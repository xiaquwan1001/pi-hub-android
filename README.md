# pi-hub-android

[![CI](https://github.com/xiaquwan1001/pi-hub-android/actions/workflows/ci.yml/badge.svg)](https://github.com/xiaquwan1001/pi-hub-android/actions/workflows/ci.yml)

**当前 v2+ 正式包来自 [shell/](shell/README.md)**，用 WebView 加载 [pi-hub-server](https://github.com/xiaquwan1001/pi-hub) 同源网页。会话、工作区、命令和消息操作由服务端随附的 Web 实现；APK 提供系统分享、文件选择、下载、TTS、Keystore、TLS 错误处理、返回手势与安全区等平台适配。

首次打开填写手机可达的服务器地址。登录时可在主机运行 `pi-hub web --no-open`，在手机登录页输入链接中 `#code=` 后的 8 位一次性码（2 分钟内使用一次）。不要把链接或登录凭据发给他人。登录凭据是 HttpOnly 会话 Cookie，Keystore 中保存的是登录状态标记，不是旧原生设备令牌。

旧版 [app/](app/) 是 Kotlin / Compose 客户端，保留作迁移对照和回退，包名不同，不会自动转移登录状态。

- 服务端：npm `pi-hub-server`（CLI `pi-hub`）｜协议契约：内嵌 `pi-hub-server/packages/protocol/`（已并入 server）｜网页端：内嵌 `pi-hub-server/packages/web/`
- 与桌面共用同一批会话文件（`~/.pi/agent/sessions`），手机上的会话桌面 `pi --resume` 可见
- 版本以 [`CHANGELOG.md`](CHANGELOG.md) 与 [Releases](https://github.com/xiaquwan1001/pi-hub-android/releases) 为准

## 旧原生端功能对照（非 v2 验收清单）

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
同名 `.sha256` 用于校验下载。`app-debug-apk` 是旧原生调试产物，不是 v2 正式包。

## 从源码构建 v2 薄壳

```bash
export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
cd shell
bash scripts/gate.sh --all
```

minSdk 26 / target 35。正式包由 [Shell Release](.github/workflows/shell-release.yml) 在云端签名并检查 APK 图标。debug 与正式版包名相同、签名不同，不可互相覆盖。

## 旧原生端设备配对（6 位码，非 v2 登录码）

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
