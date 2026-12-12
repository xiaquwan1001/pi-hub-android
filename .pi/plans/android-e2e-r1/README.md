# android-e2e-r1：配对 → 连 hub → 新建会话 → 流式增量 → 停止 → 重连 since 去重

真机可重跑的端到端，针对**隔离的临时 hub**（临时 config/upload/session 目录 + 自动空闲端口），
不碰生产 `pi-hub.service`、不碰真实会话库（`~/.pi/agent/sessions`）。
设备侧用 `atouch`（内核 uinput 触摸通道）+ `adb`，hub 侧用 Node 的 HTTP/SSE。

```bash
bash .pi/plans/android-e2e-r1/run.sh                 # 构建 + 排队拿 dev-lease + 跑
bash .pi/plans/android-e2e-r1/run.sh --keep          # 保留临时根（$TMPDIR/pi-hub-e2e-*：hub.log、截图）
NO_BUILD=1 bash .pi/plans/android-e2e-r1/run.sh      # 复用现有 app-debug.apk
```

退出码：`0=PASS / 1=FAIL / 3=设备被占（slots 透传）/ 77=环境缺失（无设备、无 atouch、无 APK）`。

## 为什么落点是 atouch 驱动脚本，而不是 `app/src/androidTest` / 纯 flow JSON

| 方案 | 能做到 | 卡在哪 |
|---|---|---|
| `androidTest`（JVM+设备 instrumentation） | Compose UI 交互、断言 | ①配对码在**主机侧**生成、hub 在主机侧起停；instrumentation 进程里没有 Node，也没有 `adb reverse` 的权限；②要断言 SSE 帧的 `seq`/`since` 语义，得在主机侧开第二条 HTTP 连接；③跨仓（hub 在 `../pi-hub`）的临时实例生命周期不属于 Gradle 任务。做出来会是「测试进程 + 宿主机脚本」两截，比直接脚本更脆。 |
| 纯 `atouch flow` JSON | 逐步点击/断言/截图 | flow 没有「输入任意 ASCII 文本」的 step（只有 `key`），也没有 HTTP 断言；配对码是运行时变量，flow 文件不能带参。 |
| **atouch 驱动脚本（本目录）** | 主机侧起隔离 hub、生成配对码、`adb reverse`、atouch 逐步操作、HTTP/SSE 断言 | 需要 Python3（atouch 本身已要求）+ 一台在位设备；不适合云 CI，定位就是「真机门」。 |

**裁定**：落点 = `.pi/plans/android-e2e-r1/` 的 atouch 驱动脚本（`e2e.py` + `run.sh`）；
`androidTest` 只保留现有 JVM 单测（`app/src/test`），不新增 `app/src/androidTest`。
纯 flow JSON 留给「无变量、无协议断言」的静态 UI 回归（已有 `check-ui.sh` 的静态面）。

## 覆盖的六步与断言

| 步 | 动作 | 判据 |
|---|---|---|
| 1 配对码 | 隔离 hub `token --pair` 生成 6 位码；App 首连页输入 | 界面出现「已配对」；`/v1/devices` 有该设备（hub 侧状态隐含在后续鉴权通过） |
| 2 连 hub | `adb reverse tcp:<port>`，App 填 `http://127.0.0.1:<port>` 并「连接」 | 进入主界面（出现「新对话」/空态） |
| 3 新建会话 | 「新对话」→ 切换工作目录 → 手动输入 `/tmp/.../ws` → 发送第一句 | hub `/v1/sessions?live=1` 出现 `cwd=<ws>` 的会话 |
| 4 流式增量 | 提示词要求只回 `PIHUB_E2E_OK` | SSE 收到 **≥2 帧 `text_delta`**、`seq` 单调、有 `turn_end/agent_end`；界面出现标记串 |
| 5 停止 | 第二句要求数到 200；出现增量后点「停止」 | live 快照回到 `status=idle` 且 `isStreaming=false` |
| 6 重连 since 去重 | ①协议层：以 `since=<last_seq>` 重连 | 收到 `live` 边界帧；2 s 内**没有** `seq <= last_seq` 的帧 |
|  | ②客户端：`am force-stop` 后重启，从抽屉重开会话 | 回答标记在 UI 树里只出现 **1 次**（不重复气泡） |

## 隔离与安全

- hub 环境：`PI_HUB_CONFIG_DIR / PI_HUB_UPLOAD_DIR / PI_CODING_AGENT_SESSION_DIR` 全指临时根，
  `PI_HUB_HOST=127.0.0.1`、自动端口、`PI_HUB_WEB=off`。**不覆盖 HOME**（pi 还要用真实模型配置）。
- 设备：`adb reverse` 只加本端口，结束时 `--remove`；`pm clear dev.pi.hub`（测试机专用，会清 App 配置）；
  IME 在本轮临时禁用（避免软键盘推移 Compose 布局），结束时按 `enabled_input_methods` 原值恢复。
- 只杀自己记录的 hub 子进程 pid（不 `pkill`）。设备租约由 `slots run --dev` 申请/释放。
- 真机上是**真 pi** 跑两小轮（不会替换成假 pi）：这是「流式增量」判据的意义所在；提示词都短，
  第二轮回合在出增量后立即停止。

## 已知限制

- 需要模型网关可用（pi 真跑）；网关 429/额度耗尽会表现为第 4 步超时，属环境失败不是代码失败。
- 会话标题取首条用户消息；若客户端改了标题策略，第 6 步的「抽屉点标题」需要同步（脚本里用 marker 匹配）。
- 不适合放进云 CI（没有真机）；本地由 `run.sh` 的 `slots` 闸门保证独占。
