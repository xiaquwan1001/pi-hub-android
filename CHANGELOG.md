# 变更记录（pi-hub-android）

> 一个 tag = 一个可安装版本；`v*` tag 会触发 CI 出**签名 release APK** 并挂到 GitHub Release
> （资产名 `pi-hub-android-<tag>-release.apk`，见 `.github/workflows/ci.yml`）。
> `versionCode` 单调递增、`versionName` 与 tag 同名（去掉 `v`）——两者都在 `app/build.gradle.kts` 里。
> 版本号对不上时以**本文件 + tag** 为准：先改 `versionName/versionCode`，再打 tag。

## v0.5.0 — 2026-12-06（versionCode 6）

「过程」折叠 + 路径联想 + 统一触点菜单 + 使用教程屏。客户端侧共 6 个提交：
`ce16403` `9dfd5a9` `d216f6e` `a78053f` `9d9ec62` `70a4831`。

**新功能**
- 思考 + 中间工具调用折叠成一个「过程」标签，正文汇报在标签外（`ce16403`，单测 `ProcessGroupTest.kt`）
- 路径选择：`~` 缩写、两行候选（末段加粗 + 缩写父目录）、`PathField` 输入联想
  （服务端 `GET /v1/workspace?path=…&list=1` 一级列举，404/403/401/超时分别退化本地候选）、
  纯函数 `shortenPath/pathDisplayLabel/resolveHomePath/localPathSuggestions`（单测 15 条）（`9d9ec62`）
- 使用教程屏：五种网络（同 WiFi / 热点 / Tailscale / SSH 隧道 / 公网反代）+ 配对步骤 + 排查，命令可点复制（`9d9ec62`）
- 会话/工作区/消息气泡的菜单统一成**锚定触点的 Popup**（`TouchMenuPositionProvider` 钳制在窗口内、
  `focusable` 点外部/返回键即销毁），不再是全屏 `Dialog`（`70a4831`，单测 `ContextMenuPositionTest.kt`）
- 统计面板显示 `tok/s` 与缓存命中率（消费服务端 `/stats` 新增的 `tokensPerSecond` / `cacheHitRate`，缺失不显示）（`70a4831`）

**修复**
- 抽屉底部「导出并分享当前会话」不再单占一行，收进标题行 ⋮（`a78053f`）
- 1.3 字号下抽屉底栏与 baseUrl 重叠（`9d9ec62`）

**行为决策（写下来免得被当成漏做）**
- 会话行**不加**右侧 ⋮：长按为唯一菜单入口（与工作区「长按 = ⋮」语义对齐）
- 消息气泡菜单锚定在触点（不再固定在气泡顶部）
- 不做工具专用卡（bash/read/diff 分卡）：只渲染 pi 原生给的工具名 + 参数 + 输出 + 错误态

**验收**：`check-ui.sh` 16 条断言 0 失败；`testDebugUnitTest` 44 条全绿；
套件根 `gate.sh --lane all` PASS；真机 `MDX5T20730009849` release 同签名覆盖安装（配对保留）。

## v0.4.0 — 2026-12-05（versionCode 5）

构建链升级：AGP 9.5.3 + Gradle 9.9.3（built-in Kotlin，移除 `kotlin-android` 插件，只留 compose 编译器插件）；
CI action 升到 node24 major（`f04e315` `6af37f1`）。**无用户可见功能变更**——所以上一版安装到 v0.4.0
的升级里看不到新特性是正常的。

## v0.3.1 / v0.3.0 / v0.2.0 / v0.1.0

历史版本，细节见各 tag 的 commit 与 GitHub Release 说明（`gh release view v0.3.1`）。
