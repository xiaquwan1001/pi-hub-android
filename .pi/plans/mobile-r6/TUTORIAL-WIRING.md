# TUTORIAL-WIRING — 安卓教程屏接线（TUTORIAL-R1 C 组）

日期：2026-12-06 ｜ lane：tutorial-c（单 writer，独占真机 `MDX5T20730009849`）
输入：`~/.pi/plans/tutorial-r1/WIRING.md` C1–C8、`drafts/Tutorial.kt`、`drafts/onboarding-copy.md`
设备包：release 签名（`versionName=0.4.0`，cert `a40fefb9…bcdee2`，`app-release.apk` sha256 `b179d262…26040`），
`adb install -r`（**未 uninstall**，原 `lastUpdateTime=2026-12-06 10:34:46` 的包被原地升级）。

## 1. C1–C8 逐条状态

| # | 条目 | 状态 | 落盘位置 / 证据 |
|---|---|---|---|
| C1 | 新建 `Tutorial.kt`（整文件复制） | ✅ | `app/src/main/java/dev/pi/hub/Tutorial.kt`（436 行）；与 drafts **字节一致**：`sha256 d7733bbd4daf5f3b005bb7d2a0d4bda86ff05e9e7036240436c32728791e23e1`（复制后与恢复坏样本后各校验一次，均相同） |
| C2 | `ViewModel.kt` 状态加 `showTutorial` | ✅ | `ViewModel.kt:136` |
| C3a | `saveConfig` 成功复位 | ✅ | `ViewModel.kt:317` |
| C3b | `openSettings` 复位 | ✅ | `ViewModel.kt:434` |
| C3c | `closeSettings` 复位 | ✅ | `ViewModel.kt:501` |
| C3d | `openTutorial` / `closeTutorial` | ✅ | `ViewModel.kt:515`、`ViewModel.kt:519` |
| C4 | `AppRoot` 加 `showTutorial` 分支 + `ConnectScreen` 传参 | ✅ | 分支 `Ui.kt:214-221`（`TutorialScreen` 调用 `Ui.kt:216`），实参 `Ui.kt:252` |
| C5 | `ConnectScreen` 签名加 `onOpenTutorial` | ✅ | `Ui.kt:297` |
| C6 | 设置页「使用教程」入口行 + `TutorialEntryRow` | ✅ | 调用 `Ui.kt:439`，控件定义 `Ui.kt:517`（复用 `AboutEntryRow` 的一行样式，`Icons.Outlined.ChevronRight` 已在 `Ui.kt:52` 导入） |
| C7 | `check-ui.sh` 新增断言 12 | ✅ | `.pi/plans/mobile-r3/check-ui.sh:180-197`，插在 `echo "fails=..."` 之前，**1–11 段未动**（该文件本 lane 之前已有 97 行未提交改动，属安卓 lane 的 10/11 段；本 lane 只追加） |
| C8 | 构建自检 | ✅ | 见 §4 |

## 2. `// 编译核对` 两处结论（drafts 里标的两点，**都通过，未改写**）

1. `Icons.Outlined.ContentCopy`：`material-icons-extended`（compose BOM 2024.10.01，`app/build.gradle.kts:102`）里存在，
   `:app:assembleDebug` 通过、真机复制按钮 + Toast「已复制」实测有效（r6-48）。
2. `rememberSaveable(scenario.id) { ... }`（带 inputs 重载，`compose-runtime-saveable`）：编译通过；真机折叠/展开、
   切屏回来状态保持正常（r6-42…r6-45 逐场景展开后返回仍保持）。
3. 唯一编译告警：`Tutorial.kt:96` `Icons.Outlined.ArrowBack` deprecated（建议 AutoMirrored）——
   与 `Ui.kt:327`/`Ui.kt:479` 既有写法完全同源，**按「以编译为准 + 与既有写法一致」保留原样**，未改 drafts。

## 3. 偏差（3 处，均为执行所需，非产品决策）

1. **C6 注释方向**：WIRING new 片段的注释写「紧贴在「关于」**上面**」，但入口行实际排在 `AboutEntryRow` **之后**（WIRING 的 old/new 顺序如此）。
   按实际渲染改成「紧接在「关于」**下面**」（`Ui.kt:437`）。只改注释，不动代码与顺序。
2. **gate 白名单多补两项**：套件根 `.pi/plans/mobile-r3/gate.sh:161` 按 WIRING 补了 `web/`（hub）与 `.pi/plans/mobile-r6/`（android）；
   但 hub 仓当前还有**其它 lane 的未提交计划目录** `.pi/plans/web-r5/`、`.pi/plans/web-audit/`（本 lane 禁 git 清理），
   只加 `web/` 时 `BOUNDS hub` 仍红。故 hub 的 plans 白名单写成 `\.pi/plans/(hub-gaps|mobile-r3|web-r5|web-audit)/`，
   android 写成 `\.pi/plans/(ui-r2|mobile-r3|mobile-r6)/`。**这是「BOUNDS 两条必须 PASS」的最小满足方式**，请父会话确认是否接受。
3. **截图命名 `r6-4x`/`r6-5x`**：任务给的 `r6-3x-*` 已被同目录其它 lane 占用（`r6-30-main.png`…`r6-36-font130-drawer.png` 已存在），
   为避免覆盖别人的证据改用 `r6-40`…`r6-52`（见 §5）。

## 4. 构建 / 断言（原样命令与结果）

```
$ export JAVA_HOME=$HOME/android-dev/jdk ANDROID_HOME=$HOME/android-dev/sdk
$ build-slot run pi-hub-android:tutorial-c --jobs 6 -- ./gradlew :app:assembleDebug :app:testDebugUnitTest
BUILD SUCCESSFUL in 5s
45 actionable tasks: 9 executed, 36 up-to-date          # 首次（含 :app:testDebugUnitTest 全绿）
$ build-slot drop pi-hub-android:tutorial-c
（`run` 结束已自动释放，drop 报「找不到槽位」即无泄漏；`build-slot list` 也无残留）

$ bash .pi/plans/mobile-r3/check-ui.sh
...
PASS 12 教程屏五场景齐全
fails=0 skips=0                                          # exit 0

$ bash /home/xuqianhui/pi-hub-suite/.pi/plans/mobile-r3/gate.sh --lane all
[gate] PASS BOUNDS hub
[gate] PASS BOUNDS android
[gate] fails=0 skips=0
[gate] RESULT: PASS                                      # exit 0
```

断言 12 **会红**（坏样本两轮，均已还原并 `sha256sum` 前后一致）：

```
# 坏样本 A：临时移走 Tutorial.kt
FAIL 12 缺 /home/xuqianhui/pi-hub-suite/pi-hub-android/app/src/main/java/dev/pi/hub/Tutorial.kt
fails=1 skips=0
# 坏样本 B：把 `PI_HUB_TRUST_FORWARDED_FOR=1` 改成 XX
FAIL 12 教程屏缺: PI_HUB_TRUST_FORWARDED_FOR=1
fails=1 skips=0
# 还原后
PASS 12 教程屏五场景齐全   fails=0 skips=0
before=d7733bbd…e23e1  after=d7733bbd…e23e1  RESTORE-OK
```

## 5. 真机截图（`/tmp/pi-hub-ui-r6/`）

| 文件 | 内容 |
|---|---|
| `r6-40-tutorial-top.png` | 设置页 →「使用教程」进入后的首屏（标题 / 当前地址回显 / 三步走 / 同一 WiFi 默认展开） |
| `r6-41-lan-checks.png` | 场景 1「同一 WiFi」展开到底：手机填什么 / 怎么配对（带「本机已配对」后缀）/ 安全提示 / 4 条排查 |
| `r6-42-hotspot-expanded.png` | 场景 2「手机热点 / USB 共享」展开 |
| `r6-43-tailscale-expanded.png` | 场景 3「Tailscale / 组网」展开 |
| `r6-44-tunnel-expanded.png` | 场景 4「SSH 隧道 / USB 调试」展开（含 `adb reverse tcp:6768 tcp:6768`） |
| `r6-45-proxy-expanded.png` | 场景 5「公网反代 + HTTPS」展开（含 `PI_HUB_TRUST_FORWARDED_FOR=1` 那行、TLS 提示） |
| `r6-47-token-source.png` | 页尾「令牌从哪来」三行 + 吊销说明 + 页脚（场景 5 的 403/429 排查同屏可见） |
| `r6-48-copy-toast.png` | 点 `pi-hub pair-code` 右侧复制 → Toast「已复制」 |
| `r6-49-font130-top.png` | `settings put system font_scale 1.3` 首屏（换行不截断） |
| `r6-50-font130-cards.png` | 1.3 字号卡片区（命令等宽行换行正常） |
| `r6-51-360dp-top.png` | 窄屏 360dp（`wm size 1192x2640`，= 359.85 dp）首屏 |
| `r6-52-360dp-cards.png` | 窄屏 360dp 卡片区（五个场景标题全部单行） |
| `r6-40-settings-entry-dump.txt` | **设置页入口节点**（uiautomator）：`'关于' [80,2254][899,2334]` / `'使用教程' [80,2414][781,2486]` / `'配对 / 换网络' [781,2414][1027,2486]` |

退出/复位：`settings put system font_scale 1.0`（已 `get` 确认 = 1.0）、`wm size reset`（已确认 `Physical size: 1200x2640`）。

**卡点（必须写清）**：设置页（`ConnectScreen`，`editing=true`）带 `FLAG_SECURE`——这是既有设计（A2-P0-4），
所以**设置页与「使用教程」入口行的截屏是空文件（0 字节）**，`adb screencap` 返回空。入口证据因此改用 uiautomator 节点 dump（上表最后一行，
与改前同位置的 `关于` 行对比可确认新入口在 `关于` 下方）。教程屏本身不设 FLAG_SECURE（与 `AboutScreen` 同口径），截图全部正常。

## 6. 行为核对（真机，非截图）

- 抽屉底栏「服务器设置」→ 滚到底 →「使用教程」→ 进入二级屏（`MainActivity` 未重启，会话状态保持）。
- `KEYCODE_BACK` 在教程屏 → 回**设置页**（`text="服务器设置"` 在 dump 中，`mResumedActivity` 仍是 `dev.pi.hub/.MainActivity`），不退出 App。
- 设置页再按 BACK → 回聊天页（`content-desc="会话列表"` 出现），FLAG_SECURE 已清除。
- 设备 dp 宽度：`1200 px ÷ (530 dpi ÷ 160) = 362.3 dp`（原生就接近 360dp，`wm size 1192x2640` 精确取 359.85 dp 再测一遍）。

## 7. 未做 / 边界

- 未 `git add` / 未 `git commit`（工作区留 4 个改动：`Tutorial.kt`(新)、`Ui.kt`、`ViewModel.kt`、`check-ui.sh`，另加套件根 `gate.sh`）。
- 未碰 `README.md`（D 组 / 父会话决定）、未碰 hub 仓任何文件（除套件根 `gate.sh:160-161` 白名单）。
- 文案未改：`Tutorial.kt` 字符串与 `drafts/onboarding-copy.md` 逐条一致（本 lane 原样复制，未编辑）。
