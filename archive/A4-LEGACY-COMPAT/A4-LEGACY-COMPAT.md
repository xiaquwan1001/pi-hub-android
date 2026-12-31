# A4 批次4：真实消费承接（C = `legacy-compat/`）

**范围**：把旧 `Api.kt`、`ProtocolPaths`、`ProtocolConst`、`ViewModel` 的实际调用链、依赖和源码扫描测试承接进独立模块 `legacy-compat/`（非发布、不接入 `shell/`、不接 `:app` 运行链路）。旧 `app/`、`protocol-verifier/`（A4V lane）与 `docs/archive/cross-platform/api-parity.mjs`（XAPI lane）均不改。

## 模块与构建边界

- 位置：`pi-hub-android/legacy-compat/`（`com.android.library`，`release` variant 禁用）。根 `settings.gradle.kts` 只新增一行 `include(":legacy-compat")`，不改 `:app`。
- **不依赖旧 `app/` 源码**：C 只含 `legacy-compat/src/main/java/dev/pi/hub/*.kt`，生成表通过 sourceSet 只读引用 `../protocol-verifier/src/main/kotlin/dev/pi/hub/ProtocolGenerated.kt`（单一生成物，不在 C 复制第二份）。当前 `protocol-verifier/src/main/kotlin` 只有 `ProtocolGenerated.kt`；若 A4V 后续在该目录增加其它源文件，C 需改回只过滤该文件的 sourceSet，以免编译第二份 verifier 实现。
- 无 Compose/Activity/UI 依赖：`build.gradle.kts` 仅 `lifecycle-viewmodel-ktx`、`core-ktx`、`okhttp3` 与测试 `junit:junit`。因此任何残留 Compose/UI 引用都会在编译期暴露（UI 确实被排除）。
- 生成物不复制：C 目录中不存在 `ProtocolGenerated.kt`；`verify-mirror.mjs` 会检查。

## 旧 → C 逐文件/逐函数对拍

工具：`node legacy-compat/verify-mirror.mjs --root . [--map]`（只读开发期核对，不参与 C 独立编译/测试）。

- 旧 `app/src/main/java/dev/pi/hub` 共 **112** 个 `.kt`；C 共 **74** 个 `.kt`。
- **65 个文件逐字节相同**（纯逻辑/Android 非 UI 类），包括 `ProtocolPaths.kt`、`ProtocolConst.kt`、`Strings*.kt`、`Api` 依赖的 `QueueOps/SessionCache/Hosts/...`。
- **9 个文件为旧源的行子集**（C 每个非空行都能在旧文件逐行找到，无新写/桩/生成表）：`Attachments/ChatScrollBar/Settings/Ui` 仅摘非 UI 真源码；`Api/AttachmentIntent/DrawerRows/ViewModel/WorkspaceTier` 仅因合入 A4V 批次 3 的 `// region protocol-verifier` 标记行而不再逐字节相同（C 侧不带标记，业务行与旧源一致）。分支合并后 `node legacy-compat/verify-mirror.mjs --root .` 输出 `旧 112 / C 74；逐字节相同 65；裁剪 9；排除 38`，RC 0。
  - `Attachments.kt`：删 UI 卡片/缩略图 `loadThumbnail`、`AttachmentCard` 等 Compose 代码；保留附件数据/图片解码链。
  - `ChatScrollBar.kt`：只保留 `TickKind` / `ChatMark`（数据模型，`ViewModel`/`Api` 类型依赖），删 Compose 滚动条。
  - `Settings.kt`：只保留 C 消费者用到的路由常量 `SETTINGS_SECTION_*`、`SettingsCategory`、`SETTINGS_CATEGORIES`；删全部设置页 Compose UI。
  - `Ui.kt`：只保留非 UI 纯函数/类型（状态徽标、路径函数、`Recomp`、`PagingAnchor` 等）；删全部 Compose 页面/对话框。
- **摘取声明映射（旧 文件:函数/声明 → C 文件:行）**（`--map` 输出，顶层声明）：

| 旧 文件:行 | 声明 | C 文件:行 |
|---|---|---|
| `Attachments.kt:46` | `PendingAttachment` | `Attachments.kt:18` |
| `Attachments.kt:61` | `toQueuedEntry` | `Attachments.kt:33` |
| `Attachments.kt:64` | `toPendingAttachment` | `Attachments.kt:36` |
| `Attachments.kt:75` | `messageAttachmentToPending` | `Attachments.kt:47` |
| `Attachments.kt:89` | `pendingAttachmentsOf` | `Attachments.kt:61` |
| `Attachments.kt:100` | `restoredPendingAttachments` | `Attachments.kt:72` |
| `Attachments.kt:109` | `mergePendingAttachments` | `Attachments.kt:81` |
| `Attachments.kt:122` | `attachPendingHubPaths` | `Attachments.kt:94` |
| `Attachments.kt:142` | `attachmentReject` | `Attachments.kt:114` |
| `Attachments.kt:155` | `attachmentsFor` | `Attachments.kt:127` |
| `Attachments.kt:158` | `withAttachments` | `Attachments.kt:130` |
| `Attachments.kt:165` | `dropAttachmentsKey` | `Attachments.kt:137` |
| `Attachments.kt:167` | `ImagePayload` | `Attachments.kt:139` |
| `Attachments.kt:169` | `queryFileMeta` | `Attachments.kt:141` |
| `Attachments.kt:185` | `readBytes` | `Attachments.kt:157` |
| `Attachments.kt:192` | `loadImagePayload` | `Attachments.kt:164` |
| `Attachments.kt:233` | `applyExifOrientation` | `Attachments.kt:205` |
| `ChatScrollBar.kt:167` | `TickKind` | `ChatScrollBar.kt:4` |
| `ChatScrollBar.kt:181` | `ChatMark` | `ChatScrollBar.kt:10` |
| `Settings.kt:120–124` | `SETTINGS_SECTION_*`（5 个） | `Settings.kt:5–9` |
| `Settings.kt:165` | `SettingsCategory` | `Settings.kt:15` |
| `Settings.kt:173` | `SETTINGS_CATEGORIES` | `Settings.kt:23` |
| `Ui.kt:6872` | `workspacePreviewLimit` | `Ui.kt:3` |
| `Ui.kt:7107` | `WorkspaceGroup` | `Ui.kt:17` |
| `Ui.kt:8334` | `SessionBadge` | `Ui.kt:23` |
| `Ui.kt:8412` | `statusBadge` | `Ui.kt:25` |
| `Ui.kt:8443` | `newestIdsByWorkspace` | `Ui.kt:56` |
| `Ui.kt:8839` | `shortenPath` | `Ui.kt:72` |
| `Ui.kt:8849` | `pathLeaf` | `Ui.kt:82` |
| `Ui.kt:8860` | `pathDisplayLabel` | `Ui.kt:93` |
| `Ui.kt:8881` | `resolveHomePath` | `Ui.kt:114` |
| `Ui.kt:8896` | `pathInputDir` | `Ui.kt:129` |
| `Ui.kt:8917` | `guessHome` | `Ui.kt:150` |
| `Ui.kt:226` | `Recomp` | `Ui.kt:161` |
| `Ui.kt:4905` | `PagingAnchor` | `Ui.kt:188` |
| `Ui.kt:4918` | `pagingAnchorAppliesTo` | `Ui.kt:201` |
| `Ui.kt:4927` | `anchorAfterPrepend` | `Ui.kt:210` |

## 排除清单（38 个旧文件未进 C）与“不在消费者调用链”依据

依据：① C 模块在**无旧 `app/` 源码**时独立编译/测试通过，说明这些文件不被 `Api.kt`/`ProtocolPaths`/`ProtocolConst`/`ViewModel` 的 C 编译闭包引用；② 下列文件原职责为 Compose/Android UI 渲染或仅被 UI 层消费的纯界面判据；`ProtocolGenerated.kt` 由 V 的单一生成物替代。排除清单同时钉在 `verify-mirror.mjs` 的 `EXCLUDED`。

- **Compose/Android UI（14）**：`DialogScroll.kt`、`FileBrowser.kt`、`HostDirBrowser.kt`、`ImageViewer.kt`、`Insets.kt`、`MainActivity.kt`、`Markdown.kt`、`PiConfigPanel.kt`、`SelectableText.kt`、`ShareCardRender.kt`、`SubagentUi.kt`、`Tutorial.kt`、`Theme.kt`、`Type.kt`。
- **仅 UI 层使用的纯函数/常量（23）**：`CodeBlockCopy.kt`、`ComposerPanel.kt`、`DrawerSearch.kt`、`DrawerTopBar.kt`、`ExpandAnchor.kt`、`FirstRun.kt`、`FollowGate.kt`、`JumpControls.kt`、`LiveSlot.kt`、`MenuPlacement.kt`、`MessageMenu.kt`、`ProcessViewport.kt`、`RunCollapse.kt`、`ServerStatus.kt`、`SessionActions.kt`、`SettingsRegistry.kt`、`ShareCard.kt`、`Stats.kt`、`SubagentPanel.kt`、`TouchTargets.kt`、`TurnActions.kt`、`WorkspaceHeader.kt`、`WorkspaceMenu.kt`。
- **生成物（1）**：`ProtocolGenerated.kt` 只在 `protocol-verifier/src/main/kotlin/dev/pi/hub/ProtocolGenerated.kt`。

> 注：上述“纯函数/常量”仍留旧 `app/` 与旧测试/UI 门使用；批次 5（UI/规范）再逐条映射，不在本批删除或降级。

## 承接的消费者测试（C 内，`legacy-compat/src/test/java/dev/pi/hub`）

| 旧测试 | C 测试 | 变化 | 断言/覆盖 |
|---|---|---|---|
| `ProtocolPathsTest.kt` | 同名逐字节 | 无 | 端点路径拼装、URL 编码、缺/多/重参、端点 id 全集 |
| `SharedConstantsTest.kt` | 同名逐字节 | 无 | 共享限额/别名指向生成物 |
| `StringsTest.kt` | 同名逐字节 | 无 | 中英键表、占位符、缺键回退、error.<code> ⊂ ERROR_CODES、基准文案 |
| `ProtocolClientTest.kt` | 同名 | 仅 `repoFile` 改锚定 C 模块 + V 生成表（不回落旧 app） | 协商、重试、幂等键、全局流摘要、源码接线锚点 |
| `N4ProtocolLiteralTest.kt` | 同名 | 同上（源扫描 `ViewModel.kt`/`ProtocolConst.kt`/V `ProtocolGenerated.kt`） | 事件/错误分支零裸字面量、`applyEvent`/错误码分支走常量 |

离线 `:legacy-compat:testDebugUnitTest` 执行 5 类 **52** 测试（0 失败/0 跳过）。其余旧测试按 PREP 留在旧 `app/` 或归批次 3/5，不删不改断言。

## 并行接入的门（不改默认旧读者）

所有入口采用显式开关，默认仍读旧 `app/`（双跑）：

| 入口 | 新增并行开关/文件 | 默认读者 |
|---|---|---|
| `S/scripts/check-protocol.mjs` | `--legacy-compat`（扫 C `Api.kt`+事件/错误分支+`ProtocolConst`；生成表取 V；`--strict` 缺 C 源码 77；selftest 增加 C 基线/缺件/未知 id/常量漂移/生成表漂移/无 app 独立性） | 旧 `app/` |
| `S/scripts/gate.sh` | `step_protocol_compat` 调 `--strict --legacy-compat`；缺 C/V 源码按 SKIP 77 记，不当 PASS | 旧 `protocol` 步骤保留 |
| `A/scripts/protocol-check.mjs` | `--legacy-compat`（第 4 项扫 C `Api.kt` 路径字面量，1–3 取 V；selftest 增加 C 残留/缺件/无旧 app 仍绿） | 旧 `app/` |
| `A/scripts/api-scan-compat.mjs` | 独立平行 API 扫描（C + Web vs 内嵌 `endpoints.json`；`--selftest` 6 组坏/好样本；缺 C 77、缺契约 1、不回退旧仓） | `api-parity.mjs` 保留（XAPI 独占） |
| `A/scripts/compat-account.mjs` | 分账生成（本目录 `docs/A4-LEGACY-COMPAT-ACCOUNT.md`） | — |
| `S/scripts/check-platform-boundary.mjs` | `--legacy-compat` + `platform-boundary-whitelist-android-compat.txt`（与 `A/legacy-compat/platform-whitelist.txt` 集合一致；selftest 增 C 白名单绿/越界红） | 旧 android 白名单 |
| `A/scripts/platform-layer-check.mjs` | `--legacy-compat`（C 目录 + C 白名单 + C 比值基线 10609/28794=36.8%） | 旧 `app/` 基线 19.2% |
| `S/scripts/check-reuse.mjs` | `--legacy-compat`（C 目录；重复出口/唯一符号/剪贴板旁路；selftest 增 C 绿/重复红） | 旧 `app/` |
| `P/bin/check-i18n-common.mjs` | `--legacy-compat`（读 C 两表；selftest 同模式） | 旧 `app/` |
| `S/scripts/check-i18n.mjs` | `--shared --legacy-compat` 读 C 两表 | 旧 `app/` |
| `A/scripts/check-i18n.mjs` | `--android --legacy-compat`（C 表 + V `ERROR_CODES` + CJK 棘轮） | 旧 `app/` |

### 需 XAPI lane 配合的改动清单（本批不改 `api-parity.mjs` / 其 selftest）

1. `docs/archive/cross-platform/api-parity.mjs` 增加 C 路径开关（如 `--legacy-compat`）：`ANDROID_DIR` 改指 `legacy-compat/src/main/java/dev/pi/hub`，`ANDROID_ENTRY` 改指 C `Api.kt`，并保留 `--root` 下缺客户端 77、缺契约 1 的判据。
2. 其 `--selftest` 合成仓增加 C 布局（无 `app/` 目录也能跑），补 C 未知 id / 错路径 / 缺 C 77 / 缺契约 1 的正反控；默认 `app/` 布局保持不变。
3. `docs/archive/cross-platform/gate.sh --lane api` 并列增加 C 模式一步（或读取本仓 `pi-hub-android/scripts/api-scan-compat.mjs` 的等价结果），不得以旧 `app/` 通过掩盖 C 漂移。
4. 后续切读者时，`api-parity` 默认目录切到 C，并去掉旧 `app/` 兜底；本批不切。

## 分账与 WebView 实际入口

见 `docs/A4-LEGACY-COMPAT-ACCOUNT.md`（由 `node scripts/compat-account.mjs --root . --out docs/A4-LEGACY-COMPAT-ACCOUNT.md` 生成）：
- 95 个端点逐 ID 列旧 `app/Api.kt` 调用 → C `Api.kt` 调用（两文件业务行一致，仅差 A4V 批次 3 的 `// region protocol-verifier` 标记行）、参数键（源码 `.put/opt/add` ∪ 契约 `request.fields`）、`packages/web`（WebView 实际入口）调用的文件:行/函数。
- 40 个事件、150 个错误码的 `ViewModel.kt` `ProtocolConst.*` 分支位置（旧/C 同源同字节）与 Web 引用计数。
- 分账：Web 消费 57 条、C/旧 Api 消费 63 条、仅 Web 8 条、仅旧/C 14 条（仅旧/C 是旧原生端/管理面专用，仍保留旧 `app/` 与 C 并行；不改 `clients`/scope/例外）。

## 离线验证命令与结果（本隔离套件）

`JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk GRADLE_RO_DEP_CACHE=$HOME/.gradle/caches GRADLE_USER_HOME=<临时目录> <gradle-9.9.3 发行版> --offline --no-daemon ...`（临时 GRADLE_USER_HOME 在 `.tmp-tests`，不写用户缓存/不联网；`GRADLE_RO_DEP_CACHE` 需指向含 `modules-2` 的父目录，按任务写 `.../modules-2` 时 Gradle 报布局不符并停用只读缓存）。
- `:legacy-compat:compileDebugKotlin`：PASS。
- `:legacy-compat:testDebugUnitTest`：PASS（52 tests，5 classes，XML 见 `legacy-compat/build/test-results/testDebugUnitTest/`）。
- 无 `app/` 源码独立编译/测试：PASS（复制根构建文件 + `legacy-compat/` + `protocol-verifier/` + 锁到临时目录，settings 去掉 `:app`，离线 `compileDebugKotlin` + `testDebugUnitTest` 通过）。
- `:app:testDebugUnitTest`：见批次总体验收记录（未改 `:app`；离线依赖缓存可用）。

## 未覆盖 / 后续

- 不切默认读者：`check-protocol`/`protocol-check`/旁路门仍默认读旧 `app/`；切换按 A4-PREP 分批另提交。
- `api-parity.mjs` 与 `--lane api` 由 XAPI lane 独占，本批只交独立平行入口 `api-scan-compat.mjs` + 配合清单，未改 `api-parity.mjs`/其 selftest。
- `protocol-verifier` 的 JVM 夹具/流协议（批次 3）及 UI/规范/parity（批次 5）、CI/签名（批次 6/7）不在本批；`check-ui-intents`/`check-behavior-intents` 仍读旧 `app/`（D12 advisory）。
- 壳 L3 独立验证不变（`shell/` 未改，`shell/scripts/gate.sh --all` 另行验收）。

## 回退

- 三份独立仓按各自提交逆序回退：删除 `legacy-compat/`、撤根 `settings.gradle.kts` 的 `include(":legacy-compat")` 一行、撤各脚本并行开关/新增 C 白名单与文档；旧 `app/`、`protocol-verifier/`、`api-parity.mjs` 未改，无数据/协议/发布面变化。
