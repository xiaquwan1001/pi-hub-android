# android-e2e-r1 报告（真机端到端）

日期：2026-12-13 · 设备：P40 Pro `MDX5T20730009849`（ELS-AN00 / Android 12 / SDK 31）
· 客户端：`pi-hub-android` HEAD（debug APK，`versionName 0.27.1`）
· 服务端：`pi-hub` 工作区（v0.34.1 基线）· **隔离 hub**：临时 config/session 目录 + 端口 53053、`PI_HUB_WEB=off`

## 1 结论

**21/21 PASS**（`bash .pi/plans/android-e2e-r1/run.sh --keep`，日志 `/tmp/e2e-run16.log`）。

| 步骤 | 判据 | 实测读数 |
|---|---|---|
| 隔离 hub 启动 | 临时根、非 6768 端口 | `listening on http://127.0.0.1:53053`，root=`$TMPDIR/pi-hub-e2e-giehls9o`（本机 `~/.cache/pi-tmp/`） |
| 配对码 | 6 位码 → App「已配对」 | code `215839`；填入后 app 自动建档并进主界面 |
| 连 hub | `adb reverse` + 主界面 | reverse `tcp:53053`；主界面出现（`/v1/sessions` 200） |
| 新建会话 | `/v1/sessions?live=1` 有 `cwd=<ws>` | id=`19a4309f-d786-4eb7-9d8b-5459a528cf82`，cwd=`…/ws` |
| 流式增量 | SSE 帧 + UI 出现回答 | 31 帧（`text_delta` 2、`turn_end`、`assistant_message`）；UI 出现 `PIHUBE2EOK` |
| 停止 | 第二轮流式中点「停止」 | live 回 `status=idle`、`isStreaming=false`；停止轮 SSE 141 帧 |
| 重连 since | `since=167` 重连 | 收到 `live` 边界帧 `since=167`；2 s 内 `seq<=167` 的回放 **0** 条 |
| 客户端去重 | 重启 App 重开会话 | `PIHUBE2EOK` 在 UI 树里出现 **1 次**（不重复气泡） |

seq 单调：首轮 28 条带 seq 帧严格递增。两轮都是**真 pi**（`spawn pi --mode rpc`），会话文件 10 行。

## 2 复跑

```bash
bash .pi/plans/android-e2e-r1/run.sh            # slots 拿 dev-lease + 构建 + 跑
bash .pi/plans/android-e2e-r1/run.sh --keep     # 留现场（hub.log / 截图）
NO_BUILD=1 bash .pi/plans/android-e2e-r1/run.sh # 复用 debug APK
```

退出码 `0/1/3/77`；设备被别的真机 lane 占用时脚本直接 `exit 3`（不抢设备）。

## 3 证据

- 日志：`/tmp/e2e-run16.log`（21 行 PASS 全量）
- 截图：本目录 `e2e-01-connected.png`（配对+连接后）、`e2e-02-after-reconnect.png`（重启重连后）
- 隔离证据：hub 的 `sessions/` 只在 `$TMPDIR/pi-hub-e2e-*` 临时根，生产 `~/.pi/agent/sessions` 未写入；结束时 `adb reverse --remove`

## 4 复跑时的已知坑（已在脚本里处理）

| 坑 | 处理 |
|---|---|
| `pm clear` 后首启弹「已更新到 vX」模态框（无 EditText） | `dismiss_dialogs()` 点「知道了」 |
| 配对码输入框按占位文案定位会点到上方提示段落 | 按屏幕纵序取**第二个 EditText** |
| `配对`/`发送`/`停止` 用子串匹配会点到「设备配对」「运行中发送方式」 | 一律 `exact=True` |
| 思考卡片把助手回答挤出视口，`uiautomator` 只列屏内 | 断言前 `fling` 滚到底 |
| Compose 弹出菜单是独立窗口（focus=`弹出式窗口`） | 焦点守卫把它当自己人，不重新拉起 |
| SSE 客户端读超时会把 response 标死 | 读超时给 300 s（一整轮） |
| 设备已被别的 lane 占用（其脚本未必走 dev-lease） | `run.sh` 预检 + `slots run --dev` 排队 |
