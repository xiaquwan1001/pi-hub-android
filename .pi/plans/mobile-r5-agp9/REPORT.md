# REPORT: 安卓仓升 AGP 9 / Gradle 9 并发 v0.4.0 — 2026-12-05

## 为什么升

`pi-hub-android` 的 CI 在 action 升到 node24 major 之后还剩一条 annotation：
`Gradle 8.14.3 is out of date: consider updating to the latest Gradle version`。
根因是 Gradle 8.14.x 已 EOL，而 AGP 8.13 不支持 Gradle 9 —— 只能一起升。

## 版本变化

| | 旧 | 新 | 依据 |
|---|---|---|---|
| AGP | 8.13.0 | **9.5.3** | Google Maven `maven-metadata.xml` 上 9.x 最新稳定（9.6 只有 alpha） |
| Gradle wrapper | 8.14.3 | **9.9.3** | AGP 9.5 要求 Gradle ≥9.6.0；9.9.3 是当前 stable（含 sha256 校验） |
| Kotlin 编译 | `org.jetbrains.kotlin.android` 2.2.21 | **AGP built-in Kotlin** | AGP 9 起 KGP 插件不再允许自行 apply |
| compose 编译器插件 | 2.2.21 | 2.2.21（不变） | 它同时把内置 KGP 对齐到 2.2.21 |
| build-tools | 35.0.0 | **36.0.0**（AGP 9.5 最低要求） | CI 里显式补装 |
| compileSdk / targetSdk | 35 / 35 | **35 / 35（不动）** | 升 SDK 会改运行时行为（edge-to-edge 等），不在本批目标内 |
| versionCode / versionName | 4 / 0.3.1 | **5 / 0.4.0** | 本批发版 |

## 代码改动（4 个文件）

1. `build.gradle.kts`：AGP 9.5.3；删掉 `org.jetbrains.kotlin.android`（AGP 9 上会报
   `Cannot add extension with name 'kotlin'`）。
2. `app/build.gradle.kts`：
   - 删掉 `id("org.jetbrains.kotlin.android")`（同一条 built-in Kotlin 迁移）；
   - 删掉 `kotlinOptions { jvmTarget = "17" }`（AGP 9 移除该 DSL；jvmTarget 默认取
     `compileOptions.targetCompatibility`=17，编译产物口径不变）；
   - `val checkReleaseSigning by tasks.registering` → `tasks.register(...)`：Gradle 9 已废弃该委托语法
     （Gradle 10 移除），`--warning-mode all` 里它是**唯一一条来自本仓脚本**的 deprecation；
   - versionCode 5 / versionName 0.4.0。
3. `gradle/wrapper/gradle-wrapper.properties`：distributionUrl 9.9.3 + 对应 sha256
   （`4f2135b7…b1e4b`，取自 services.gradle.org 官方 sha256；wrapper jar 版本无关，未动）。
4. `.github/workflows/ci.yml`：SDK 补装条件改成「缺 `platforms;android-35` **或** `build-tools;36.0.0`」，
   两个 job 都改（否则 runner 预装 SDK 里没有 36.0.0 时 AGP 会静默自行下载）。

## 本机实测（Linux，JDK 21.0.9 / SDK platforms android-36 + build-tools 36.0.0）

```bash
export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
./gradlew :app:assembleDebug :app:testDebugUnitTest --no-daemon   # BUILD SUCCESSFUL
bash .pi/plans/mobile-r3/check-ui.sh                              # fails=0 skips=0
bash scripts/release-android.sh --no-daemon                        # 签名校验通过
```

- release APK `app/build/outputs/apk/release/app-release.apk`
  - sha256 `7c187c9081f77406500eb4d51a332c78cec5ce8da5d3613b75f53ab21e0037f5`
  - 证书 SHA-256 `a40fefb9f10ceae91e786ecb9ccfe2f0699731a3f5b4ea7834f71cca5cbcdee2`（与既有发布同一把钥匙 → 覆盖安装成功）
- `--warning-mode all` 剩余的唯一一条是 AGP 自己的
  `Configuration.setVisible(boolean)`（Gradle 11 才移除，属插件侧，不在本仓）。

## 真机验收（HUAWEI ELS-AN00 / MDX5T20730009849，release APK 覆盖安装）

| 判据 | 命令 | 结果 |
|---|---|---|
| 版本落地 | `adb -s … shell dumpsys package dev.pi.hub \| grep version` | `versionCode=5` `versionName=0.4.0` `lastUpdateTime=2026-12-05 22:30:19` |
| 能启动、UI 正常 | 启动后截图 | `/tmp/pi-hub-ui-r3/r3-agp9-01-launch.png`（空态 + 底栏 chip）、`r3-agp9-02-drawer.png`（抽屉 + 工作区列表） |
| 真的连上 hub | 设置页 `uiautomator dump` | 文本含 `已连接`、`https://xuqianhui.tail7a2807.ts.net`、`配对于 2026-12-05 19:51` |
| 关于段版本 | 同上 | `关于` `v0.4.0` |
| 无崩溃 | `adb logcat -b crash` | `FATAL EXCEPTION` 计数 0 |

注：验收中段 `adb exec-out screencap` 开始返回 0 字节，logcat 里是
`SurfaceFlinger: FB is protected: PERMISSION_DENIED`（设备上有受保护图层，非本 App），
所以设置页/关于页改用 `uiautomator dump` 取文本证据，不影响上述判据。

## 剩余 / 已知

- CI 的 `assembleRelease` 只有在推 `v*` tag 且有 4 个签名 secret 时才跑（secret 已配齐），
  本地签名构建是同一套 env 注入路径的先验验证。
- AGP 9 自带 Kotlin 默认 KGP 2.2.10；本仓靠 compose 插件把 KGP 固定到 2.2.21，升级 Kotlin 时
  要一起动这两个版本号。
- `setVisible` deprecation 只能等 AGP 修（已在 9.5.0-alpha09 处理过一版，9.5.3 仍有其它调用点）。
