# 真机验收 · mobile-r4 D1（README 样图 / 关于页 / 更新检查）

- 时间：2026-12-05 16:08–16:21（本地）
- 设备：`<serial>`（ELS-AN00，`wm size` 1200×2640，density 530dpi，`adb -s <serial>`）
- 服务端：仓库 HEAD 未提交工作树（`pi-hub`，`version 0.3.0`）起在 `127.0.0.1:6769`，
  `PI_CODING_AGENT_SESSION_DIR=/tmp/pi-hub-r4/sessions`、`PI_HUB_CONFIG_DIR=/tmp/pi-hub-r4/config`；
  手机侧 `adb reverse tcp:6768 tcp:6769`，App 里 `baseUrl = http://127.0.0.1:6768`（脱敏：无内网 IP / 无真实家目录）。
- 演示数据：3 个工作区 `alpha` / `beta` / `gamma`（`/tmp/pi-hub-r4/demo-ws/*`），会话文件为**种子 jsonl**
  （`/tmp/pi-hub-ui-r4/mkseed.py` 生成，标题/预览/两轮问答都在文件里），因此截图内容可复现、不依赖真跑模型，也不含私人项目名。

## 1 安装与版本

| 项 | 值 |
|---|---|
| 构建 | `build-slot run pi-hub-android:r4-d1 --jobs 6 -- ./gradlew --max-workers 6 :app:assembleDebug :app:testDebugUnitTest` → exit 0（13 用例全绿） |
| 签名构建 | `bash scripts/release-android.sh --max-workers 6` → exit 0；`apksigner verify` 通过 |
| 安装 | release APK（`app-release.apk`，sha256 `84ce0f80…02901`，cert SHA-256 `a40fefb9…cbcdee2`），`install -r` Success |
| 版本 | `dumpsys package dev.pi.hub`：`versionName=0.2.0`、`versionCode=2`、`lastUpdateTime=2026-12-05 16:19:51` |

> 说明：设备上原有包是 A1 lane 用 release 签名验证时装的，签名与 debug 不一致（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`），
> 因此本轮改用 **release 签名包**安装，未清数据（配对/设置保留）。debug APK md5 `7f208adc…4fbf` 仅用于单测侧，未装设备。

## 2 关于页字段（`uiautomator dump` 断言，dump 存 `/tmp/pi-hub-ui-r4/r4-about.xml`）

路径：抽屉 → 服务器设置 →「关于 ›」。

| 字段 | dump 实测 |
|---|---|
| 标题 | `关于` |
| 项目地址（服务端） | `https://github.com/xiaquwan1001/pi-hub` |
| 项目地址（客户端） | `https://github.com/xiaquwan1001/pi-hub-android` |
| 客户端版本 | `v0.2.0 (code 2)` |
| 服务端版本 | `v0.3.0`（`/v1/health.version`） |
| 自动检查更新 | Switch，默认开（截图为开） |
| 检查频率 | `启动时 / 每天 / 每周 / 关闭` 四选一，默认「每天」 |
| 最近检查 | `12-05 16:20`（点「立即检查」后刷新） |
| 立即检查 | 按钮可点，检查中显示进度圈（未截图中态） |
| 结果行 | `已是最新（v0.2.0）`（绿字） |

## 3 更新检查端到端（hub 唯一更新源）

`GET /v1/update?android=0.2.0`（本机，hub 侧返回；上游 source=`github`，缓存 1 h）：

```json
{ "checkedAt":"2026-12-05T08:14:53.982Z", "source":"github", "error":null,
  "server":  {"current":"0.3.0","latest":"0.2.0","url":"https://github.com/xiaquwan1001/pi-hub/releases/latest"},
  "android": {"current":"0.2.0","latest":"0.1.0","url":"https://github.com/xiaquwan1001/pi-hub-android/releases/latest"} }
```

- 客户端现在会把本机版本作为 `?android=` 报给 hub（本轮补的接线：`Api.update(androidVersion)` + `ViewModel.checkUpdate`），
  因此 `android.current` 不再是 `null`（修前实测为 `null`）。
- 手机不直连 GitHub：结果行来自 hub 的 200 响应；断网/hub 不可达时只显示「检查失败/无法检查」，不崩（单测 + 本轮手测）。

## 4 截图（落 `pi-hub-android/docs/screenshots/`，README 引用）

| 文件 | 内容 | 断言点 | sha256 |
|---|---|---|---|
| `01-chat.png` | 会话页：两轮问答 + Markdown 表格（3 行 2 列） | 表格渲染、用户/助手气泡、底栏 chip 单行、`ctx`/`推理`/模型/插件 | `bb96541f…f8d971` |
| `02-drawer.png` | 会话抽屉：3 个工作区 + 会话标题/预览 + 底部「服务器设置 127.0.0.1:6768」 | 工作区分组、会话预览、设置入口 | `1f87352a…e8edf6` |
| `03-about.png` | 关于页全字段（项目地址 / 双端版本 / 开关 / 频率 / 最近检查 / 结果行） | §2 全部字段 | `784a65b2…fdea6d` |
| `04-search.png` | 抽屉搜索 `Node` → 只剩 gamma「命名建议」一条 | 过滤生效、`没有匹配的会话` 反例（`zzz`）本轮手测过 | `0e7d6ed6…4a17e6d` |

截图均 PNG 1200×2640，单张 < 300 KB；`grep -E '<serial>|/home/<user>'` 在 README/docs 为 0 命中（gate `--lane readme` 复核）。

## 5 本轮踩到的坑（复现要点）

1. **种子会话必须放在成对的目录名 + 非 live**：pi 按 `--`+`cwd 用 - 连接`+`--` 编码查会话文件；最初目录名少了尾部 `--`，
   pi 找不到 → `creating a new session with that id`，App 打开就是空会话。改名后 `resume` 正常，历史从文件读得出。
2. `adb reverse` 会在 adb server 重启后丢失（本轮装包后丢失一次），表现为 App「未连接服务器」+ 抽屉「还没有会话」；
   重跑 `adb reverse tcp:6768 tcp:6769` 即恢复，不必重新配对。
3. 设置页带 `FLAG_SECURE`（截图全黑），「关于」拆成独立二级页才可截图 —— 与 C6 的设计一致，样图只取关于页。

## 6 未做 / 留给后续

- 未截「有新版」状态（需要上游 latest > 当前版本；本轮 latest 0.1.0 < 0.2.0，不能伪造），只用单测覆盖 `compareVersions` 与结果行分支。
- 流式输出截图未重拍（旧 `04-streaming.png` 已删，本轮以表格会话替代）。
- Web UI（`/`）的手机浏览器截图属 R3/H1 侧，不在 D1 边界。
