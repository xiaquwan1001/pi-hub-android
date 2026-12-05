# A1-app lane 记录（mobile-r4 Batch 1）

cwd：`~/pi-hub-suite/pi-hub-android`（唯一写者）
build-slot：`pi-hub-android:r4-app`（-j6），结束已 drop。

## 交付对照（PLAN C1/C2/C6）

| 项 | 文件 | 实现要点 |
|---|---|---|
| C1 release 签名 | `app/build.gradle.kts` + **新增** `scripts/release-android.sh` | env 只读 `PIHUB_KEYSTORE` / `PIHUB_STORE_PASSWORD` / `PIHUB_KEY_ALIAS`(默认 `mykey`) / `PIHUB_KEY_PASSWORD`；四者齐且 keystore 文件存在才 `signingConfigs.create("release")`。无论齐不齐都注册 `checkReleaseSigning`，并挂到 `packageRelease`/`bundleRelease` 的依赖上（挂 `assembleRelease` 会因为依赖先跑完而来不及拦），缺项时 `GradleException` 列出变量名 → 绝不产出 `app-release-unsigned.apk`。debug 构建不碰这条路径。 |
| C2 版本号 | `app/build.gradle.kts` | `versionCode=2` / `versionName="0.2.0"`；`buildFeatures.buildConfig=true`（`BuildConfig.VERSION_NAME/VERSION_CODE` 供「关于」段用）。 |
| C6 纯逻辑 | **新增** `app/src/main/java/dev/pi/hub/Update.kt` | `compareVersions(a,b)`（`x.y.z`+可选 `-pre`，缺段补 0、pre<正式、可容忍 `v` 前缀与解析失败）、`UpdateInterval{LAUNCH,DAILY,WEEKLY,OFF}`（id/label）、`isUpdateDue(lastChecked, interval, now, launchAtMs=null)`、`DEFAULT_AUTO_UPDATE=true`、`DEFAULT_UPDATE_INTERVAL=DAILY`。零 Android API。 |
| C6 单测 | **新增** `app/src/test/java/dev/pi/hub/UpdateTest.kt` | JUnit4，13 个用例：compareVersions 6 个（含 0.10.0>0.9.0 / pre<正式 / 相等 / 补段 / 垃圾输入）、isUpdateDue 6 个（未到 / 刚到 / off / 时钟回拨 / 启动时一次 / 从未检查）+ interval id 往返。`testImplementation("junit:junit:4.13.2")`。 |
| C4 客户端侧 | `Api.kt` | `data class UpdateChannel(current,latest,url)` + `UpdateInfo(checkedAt,source,error,server,android)` + `fun update(): UpdateInfo`（GET `/v1/update`，非 2xx→`HubHttpException`(IOException 子类)，断网→IOException，调用方降级）。`Prefs` 加 `pihub_auto_update` / `pihub_update_interval` / `pihub_last_update_check` 三个键（默认开、daily、0）。 |
| C6 状态 | `ViewModel.kt` | 新增 `AppInfo(versionName,versionCode,serverVersion,lastCheckMs,autoCheck,interval,checking,result,error)` 并挂到 `UiState.appInfo`；`installedVersion()` 走 PackageManager（`PackageInfoCompat.getLongVersionCode`，失败回退 BuildConfig）；`connect()` 顺手把 `/v1/health.version` 存进 `appInfo.serverVersion`；`openSettings()` → `maybeAutoCheckUpdate()`（按 `isUpdateDue`，`launchAtMs` = 进程启动时刻）；`checkUpdate()` 手动；`setAutoUpdate` / `setUpdateInterval` 落 prefs。**`lastCheckMs` 只在成功时推进**：失败也写时间戳的话，断网一次就要等一整个周期才再查。失败只写 `appInfo.error`（结果行红字），不弹横幅。 |
| C6 界面 | `Ui.kt` | `ConnectScreen` 底部 `HorizontalDivider` + 「关于」段（`AboutSection`）：项目地址两个可点链接（ACTION_VIEW，失败 Toast）、`客户端版本 vX (code Y)`、服务端版本（未连接/未知/`vX`）、自动检查更新 `Switch`、频率四选一 `FilterChip`（单行 `horizontalScroll`，不换行不截断；`FlowRow` 仍为零，check-ui.sh 依赖这条）、最近检查时间（本地时区 `MM-dd HH:mm` / 从未检查）、「立即检查」按钮（检查中显示进度圈）、结果行（有新版→可点开 release 页；已是最新→绿字；检查失败→红字原因）。全部沿用现有 Compose 组件与 `PiColors`，不引新库。 |
| 忽略规则 | `.gitignore` | 已有 `*.keystore` / `*.jks`，显式补 `release.keystore`（`git check-ignore -v release.keystore` 命中）。

## `scripts/release-android.sh` 行为

1. keystore 默认 `$HOME/release.keystore`（`PIHUB_KEYSTORE` 可覆盖），alias 默认 `mykey`（`PIHUB_KEY_ALIAS`）。
2. `secret-tool lookup app android-release type storepass|keypass` 现取密码；取不到直接退出并打印**该** keyring 条目名（含 `secret-tool store` 的补救命令）。
3. 只 `export` 给 gradle：不 echo、不写文件、不进日志（脚本内也没有 `set -x`）。
4. `./gradlew :app:assembleRelease`；从 `app/build/outputs/apk/release/` 里挑**非 unsigned** 的 apk，挑不到直接失败。
5. `$ANDROID_HOME/build-tools/*/apksigner verify --print-certs`（取版本号最大的一份）；失败打印 apksigner 输出后退出 1。
6. 打印 apk 路径 + `sha256sum` + `Signer #1 certificate SHA-256 digest`。
7. 临时目录 `mktemp -d` + `trap cleanup EXIT` + `trap 'exit 130' INT TERM`：Ctrl-C / 失败 / 正常结束都不残留。

## 自跑验证（env：`JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk`）

| 命令 | 退出码 | 结果 |
|---|---|---|
| `./gradlew --max-workers 6 :app:assembleDebug :app:testDebugUnitTest` | 0 | BUILD SUCCESSFUL；`TEST-dev.pi.hub.UpdateTest.xml` = tests=13 failures=0 errors=0 |
| `bash .pi/plans/mobile-r3/check-ui.sh` | 0 | 6 PASS / 0 FAIL / 0 SKIP（无 FlowRow、InputBar 横滑、chip 顺序、插件三段、chip 高度、lazy key） |
| `PIHUB_KEYSTORE=/nonexistent ./gradlew --max-workers 6 :app:assembleRelease` | 1 | `checkReleaseSigning FAILED`，message：`release 签名缺少环境变量：PIHUB_KEYSTORE（文件不存在：/nonexistent）, PIHUB_STORE_PASSWORD, PIHUB_KEY_PASSWORD…`；`app/build/outputs/apk/release/` **不存在**（没产出未签名包） |
| `bash scripts/release-android.sh --max-workers 6` | 0 | 签名链路端到端：`app-release.apk`，sha256 `ec322de5…d4fa`，cert SHA-256 `a40fefb9…cbcdee2`（与 PLAN §1 记录一致） |
| `APKSIGNER=/bin/false bash scripts/release-android.sh` | 1 | 校验失败分支：`release: apksigner verify 失败`；`/tmp/tmp.*` 数量 before=2 after=2（临时目录已清） |

注：`--jobs` 不是本仓 Gradle wrapper 支持的参数，并发上限用 `--max-workers 6`。

## 待裁定 / 遗留

- `isUpdateDue` 的 `启动时` 档需要「本次进程启动时刻」，因此多了一个可选参数 `launchAtMs: Long? = null`（传 null = 已到期）。不改 3 参调用语义。
- 时钟回拨（`now < lastChecked`）判定为「该查了」，否则把系统时间往回调就能让检查停摆。
- 检查失败不推进 `lastCheckMs`（下次打开设置会重试）——与「失败不打扰」的取舍一致；若 L0 要求「失败也算一次」，改一行。
- `/v1/update` 由 H1 落地；本 lane 未连真机验证 UI（设备归 D1），只做了编译 + 单测 + 静态检查。

> 说明：上表的 `app-release.apk` 是验证用产物，验证后已删除（`rm -rf app/build/outputs/apk/release`）；
> 删除后重跑缺 env 场景确认 `app/build/outputs/apk/release/` 根本不会生成（exit 1，`checkReleaseSigning FAILED`）。
