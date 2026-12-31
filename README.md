# pi-hub-android

[![CI](https://github.com/xiaquwan1001/pi-hub-android/actions/workflows/ci.yml/badge.svg)](https://github.com/xiaquwan1001/pi-hub-android/actions/workflows/ci.yml)

**当前 v2+ 正式包来自 [shell/](shell/README.md)**，用 WebView 加载 [pi-hub-server](https://github.com/xiaquwan1001/pi-hub) 同源网页。会话、工作区、命令和消息操作由服务端随附的 Web 实现；APK 提供系统分享、文件选择、下载、TTS、Keystore、TLS 错误处理、返回手势与安全区等平台适配。

首次打开填写手机可达的服务器地址。登录时可在主机运行 `pi-hub web --no-open`，在手机登录页输入链接中 `#code=` 后的 8 位一次性码（2 分钟内使用一次）。不要把链接或登录凭据发给他人。登录凭据是 HttpOnly 会话 Cookie，Keystore 中保存的是登录状态标记，不是旧原生设备令牌。

从 v1 升级时请在薄壳重新登录。旧设备授权独立，不会自动撤销。

- 服务端：npm `pi-hub-server`（CLI `pi-hub`）｜协议契约：内嵌 `pi-hub-server/packages/protocol/`（已并入 server）｜网页端：内嵌 `pi-hub-server/packages/web/`
- 与桌面共用同一批会话文件（`~/.pi/agent/sessions`），手机上的会话桌面 `pi --resume` 可见
- 版本以 [`CHANGELOG.md`](CHANGELOG.md) 与 [Releases](https://github.com/xiaquwan1001/pi-hub-android/releases) 为准

## 下载 APK

每个 `v*` tag 由 GitHub Actions 云 runner 构建签名 release APK 并挂到 Release（D18 起 v2+ 为 `shell/` 薄壳；旧 v1.x 原生包保留在历史 Release）：

<https://github.com/xiaquwan1001/pi-hub-android/releases/latest>

下载 `pi-hub-android-<tag>-release.apk` 安装（`adb install -r` 或手机上允许未知来源）。
同名 `.sha256` 用于校验下载。

## 从源码构建 v2 薄壳

```bash
export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
cd shell
bash scripts/gate.sh --all
```

minSdk 26 / target 35。正式包由 [Shell Release](.github/workflows/shell-release.yml) 在云端签名并检查 APK 图标。debug 与正式版包名相同、签名不同，不可互相覆盖。

## 协议验证

在仓根运行，契约来自并排检出的 [服务端](https://github.com/xiaquwan1001/pi-hub)（目录名 `pi-hub-server`）。

```bash
node scripts/protocol-check.mjs --require-contract
node ../pi-hub-server/packages/protocol/bin/gen.mjs --check
./gradlew :protocol-verifier:test :legacy-compat:testDebugUnitTest
```

[协议验证模块](protocol-verifier/) 持有唯一的 Kotlin 生成表和夹具快照；[消费者测试模块](legacy-compat/) 是 Android library，不产出 APK。详见[协议同步说明](docs/PROTOCOL-SYNC.md)。

## 使用教程与参考

- 电脑端 `pi-hub web --tutorial` 打开完整教程。
- 服务端部署、鉴权、协议兼容矩阵与接口文档见 [pi-hub-server](https://github.com/xiaquwan1001/pi-hub)。

## 许可

MIT。
