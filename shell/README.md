# pi-hub-android/shell（薄壳客户端，D18 起复用公开仓）

> 状态：**D18 起复用公开仓 `xiaquwan1001/pi-hub-android` 发布**（不新建仓；v2+ tag 由本目录 `shell/` 出薄壳签名 APK）。按 `docs/maintenance-slim-r2/DECISIONS.md` **D10/D18**：web（`pi-hub-server/packages/web/`）是唯一第一方客户端业务实现；安卓为薄壳 APK + L3 薄层。
> 本目录**不内嵌/不复制** web 业务源码；原生 Compose 实现保留 v1.x 历史/Release，薄壳 UI 复验通过前不归档。切换/回滚见 `docs/archive/maintenance-slim-r2/T7-SWITCH-CHECKLIST.md`。

## 做什么

- `MainActivity.kt`：单个 WebView，加载用户配置的服务器同源页面；只允许同源导航，跨源交外部浏览器。**首次安装/无保存地址时显示原生主机地址配置页**（`BaseUrlPolicy.kt` 归一并校验 http/https + host；不再硬编码 `127.0.0.1` 默认），连接失败（主框架 `onReceivedError`）回到配置页可改地址重试；地址来源优先级：intent extra `shell.baseUrl` → 已保存地址 → 首配页。
- `ShellBridge.kt`：唯一 JS 桥（`PiHubNative`），**恰好 16 个** L3 方法（`shell-check.mjs` S1 锁死）：
  `platformTag` · `sdkInt` · `languageTags` · `secretRead` · `secretWrite` · `tlsPins` · `setTlsPins` · `insets` · `shareText` · `shareMarkdown` · `shareFile` · `speak` · `stopSpeak` · `takePendingShare` · `setFullscreen` · `setSecureScreen`
- `MainActivity.kt`：`onShowFileChooser`（系统文档选择器，多选/按 accept 过滤，无存储权限）、`DownloadListener`（仅 http/https，DownloadManager 落 `Downloads/pi-hub/` + Cookie 头）、`setSecureScreen`（按页 `FLAG_SECURE` 开关）。
- `SecretStore.kt`：AndroidKeyStore AES-256-GCM（`enc:v1:` 密文）令牌存储，语义与 `pi-hub-android/SecretStore.kt` 一致。
- `TlsPin.kt` / `TlsTrust.kt`：指纹归一 + SPKI 指纹匹配（与旧端同公式）；`WebViewClient.onReceivedSslError` 仅 pin 命中才 `proceed()`，否则 `cancel()`（fail-closed）。
- `TtsEngine.kt` / `TtsChunk.kt`：系统 TTS（分句/打断/音频焦点），语义与旧端同口径。
- `ShareOut.kt`：文本 / markdown / 白名单 MIME 文件或 PNG（`shareFile(filename,mime,base64Data)`，`cache/share` + FileProvider）系统分享出口；文件名消毒、base64 严格校验与 8MB 上限。
- `assets/shell-shim.js`：极薄 JS 垫片（`window.PiHubShell`，返回/分享入回调、CSS 安全区变量），无业务逻辑。
- **承载面唯一性（S10，T9 收口）**：`ui_request` 的 `masked/sensitive` 密码框由服务器同源 web（`pi-hub-server/packages/web/ui-request.js`）渲染为 `type=password`；薄壳 Kotlin+assets 零 `ui_request`/`session-ui-answer`/密码渲染旁路、assets 不内嵌 web 副本、不依赖旧原生 `pi-hub-android` 工程。
- `assets/smoke.html` / `smoke.js`：真机冒烟页，只调 L3 桥并把结果写 `document.title`/console（落 logcat）。

## 怎么验证

```bash
export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
bash scripts/gate.sh --static     # 静态门 + 10 组坏样本自证（node scripts/shell-check.mjs [--selftest]）
bash scripts/gate.sh --fast       # + :app:testDebugUnitTest
bash scripts/gate.sh --all        # + :app:assembleDebug（产出 debug APK）
bash scripts/device-smoke.sh      # 可选 serial；有 adb 设备时装独立包 dev.pi.hub.shell 冒烟后卸载
```

- 工具链与 `pi-hub-android` 同一条（AGP 9.5.3 / Gradle 9.9.3 / JDK 17+；`build.gradle.kts` 把内置 Kotlin 对齐到 2.2.21，与既有缓存/CI 同版本）。
- 独立包名 `dev.pi.hub.shell`：真机验证与已装 `dev.pi.hub` 共存，不覆盖用户 App、不启停共享服务。
- 真机锁屏/休眠时返回键由系统先吃，脚本诚实 SKIP；TTS 依赖设备语音包，分享 chooser/TLS pin 握手/全屏/防截屏属人工项（见 `docs/archive/maintenance-slim-r2/T7-REPORT.md` §3.4 vivo 实测记录）。

## 签名与分发（正式包只由 CI 出）

- **正式包只由 GitHub Actions 云 runner 出**（公开仓 `.github/workflows/shell-release.yml`，tag `v*` 触发；v2+ 为薄壳）；签名材料（keystore/密码）只在 GitHub secrets 与本地 env，绝不入库（`.gitignore` 已忽略 `*.jks` / `*.keystore` / `keystore.properties` 等）。
- **包名与签名**：debug 与 release 同为 `dev.pi.hub.shell`（与原生 `dev.pi.hub` 可共存）。debug 包用本机 debug 签名，**不可覆盖安装**在正式签名包上（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`）；装过 debug 包的设备要先 `adb uninstall dev.pi.hub.shell` 再装正式包。
- **缺 secrets 的安全语义**：tag 触发时若 4 个 secrets 任一缺失，workflow 只发 notice / step summary 并**跳过**构建与上传——不会把 debug 包或未签名包当正式包发布。

### keyring 与 GitHub secrets

签名材料（keystore / 密码）**只存 keyring 与 GitHub secrets**，不在仓库/磁盘留明文（本地 `release-shell.sh` 临时物化、退出即删）：

- keyring（`secret-tool lookup app shell-release type <type>`）：
  - `storepass` / `keypass`（keystore/key 密码，同一 PKCS12 口径）
  - `keystore-b64`（keystore 文件 base64 单行串）
- GitHub 公开仓 `xiaquwan1001/pi-hub-android` 的 4 个 secrets 用 `gh secret set` 从 keyring 现值写入（不落盘）：

```bash
secret-tool lookup app shell-release type keystore-b64 | gh secret set PIHUB_SHELL_KEYSTORE_B64 -R xiaquwan1001/pi-hub-android
secret-tool lookup app shell-release type storepass | gh secret set PIHUB_SHELL_STORE_PASSWORD -R xiaquwan1001/pi-hub-android
secret-tool lookup app shell-release type keypass | gh secret set PIHUB_SHELL_KEY_PASSWORD -R xiaquwan1001/pi-hub-android
printf '%s' pihub-shell | gh secret set PIHUB_SHELL_KEY_ALIAS -R xiaquwan1001/pi-hub-android
```

### 所需 GitHub secrets（公开仓 `pi-hub-android`）

| secret | 含义 |
|---|---|
| `PIHUB_SHELL_KEYSTORE_B64` | release keystore 文件的 base64 单行串（`base64 -w0 <file>`；macOS 用 `base64 -i <file>`） |
| `PIHUB_SHELL_STORE_PASSWORD` | keystore store 密码 |
| `PIHUB_SHELL_KEY_PASSWORD` | key 密码 |
| `PIHUB_SHELL_KEY_ALIAS` | key alias（gradle 缺省 `mykey`，但 CI 要求显式提供） |

### 本地出包（与 CI 同口径，只在本地验证）

```bash
export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
bash scripts/release-shell.sh --no-daemon   # 从 keyring 现取 keystore/密码 → assembleRelease → apksigner verify
ls app/build/outputs/apk/release/app-release.apk
```

（也可手动 export CI 同名 env `PIHUB_SHELL_*` 直接 `./gradlew :app:assembleRelease`；但推荐用脚本，避免明文密码进 shell 历史。）

# 验证签名证书（打印指纹与 DN）
APKSIGNER=$(ls -1d "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
"$APKSIGNER" verify --print-certs app/build/outputs/apk/release/app-release.apk
```

缺任一 env 时 `assembleRelease` 会被 `checkReleaseSigning` 明确拦下（列缺失变量名）；`assembleDebug` 与单测不受影响。

### tag 发布流程

```bash
# 1) 打 tag 前 bump shell/app/build.gradle.kts 的 versionCode / versionName（与 tag 对齐）
# 2) 在公开仓 pi-hub-android 打 tag 并推送（CI 出签名包并传 Release）
git tag v2.0.0
git push origin v2.0.0
```

- Release tag：`vX.Y.Z`（D18 起大版本 `v2.0.0` 标记薄壳变迁；旧原生为 v1.x）；asset：`pi-hub-android-vX.Y.Z-release.apk` + `.sha256`。
- CI 步骤：`shell/` 下 `./gradlew :app:testDebugUnitTest :app:assembleRelease` → `apksigner verify --print-certs` → `sha256sum` → `gh release create/upload`（`permissions: contents: write`）。
- 分支/PR 只跑 debug：`./gradlew :app:testDebugUnitTest :app:assembleDebug`，不触发签名。

### 人工待办

1. **keyring 备份**：`app=shell-release type=keystore-b64`（及密码）是正式签名材料的唯一副本，请由维护者离线备份（丢失将无法覆盖升级已装正式包）；已配置好 keyring 条目与 GitHub secrets（2026-12-26）。
2. 首次正式 tag 前在真机确认 release 包与 `dev.pi.hub` 并存/迁移行为（见 `docs/archive/maintenance-slim-r2/T7-SWITCH-CHECKLIST.md` §B-1）；装过 debug 包需先卸载 `dev.pi.hub.shell` 再装正式包。

## 边界与未完成（切换前置）

- L3 缺口（附件选择 `onShowFileChooser`、下载 `DownloadListener`、PNG/文件分享 `shareFile`、按页 `FLAG_SECURE` `setSecureScreen`）已由任务 `t-20261226-4e03b4` 补齐；web 侧消费（`t-20261226-58c599`）接线与真机全链路取证仍在切换前置中。
- TLS pin 边界已裁定 **D15**：仅覆盖 TLS 错误路径（自签/握手错误主机 fail-closed）；系统 CA 证书主机靠 Android 信任库，无旧端 `CertificatePinner` 等价第二道钉子（不引入原生网络层，不宣称等价）。
- 正式签名/发布链已就位（`.github/workflows/shell-release.yml` + 上节「签名与分发」）；D18 后 secrets 配到公开仓 `pi-hub-android`，打 `v2.0.0` tag 才会出正式包。
