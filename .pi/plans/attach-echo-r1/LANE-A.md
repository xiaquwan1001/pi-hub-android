# LANE-A：安卓端消费 attach 回声 `user_message` 并与乐观气泡去重（2026-12-12）

计划：`.pi/plans/attach-echo-r1/PLAN.md` §1/§3（服务端 lane H；客户端 lane W/A 同一套算法）。
写入范围：`app/src/main/java/dev/pi/hub/Api.kt`、`app/src/main/java/dev/pi/hub/ViewModel.kt`、
`app/src/test/java/dev/pi/hub/UserEchoPlanTest.kt`（新）、`.pi/plans/mobile-r3/check-ui.sh`（+ 本报告）。
**未动** `Settings.kt` / `ComposerPanel.kt` / `ProcessExpand.kt` / `SessionOrder.kt`，未动 `pi-hub/`，未 commit。

## 1. 改了什么

| # | 位置 | 改动 |
|---|---|---|
| A1 | `Api.kt` `ChatMessage` | 末尾追加 `pending: Boolean = false`（本机乐观气泡待确认）、`sentAtMs: Long = 0L`（消息时刻：乐观气泡记本机发送时刻，确认时换成服务端 `ts`）。默认值加在末尾 ⇒ 历史/刷新路径、全部既有单测的 `equals` 语义不变。 |
| A2 | `Api.kt` 新纯函数 `planUserEcho(messages, text, tsIso, nowMs, source)` | 回显落点判定：最近 `USER_ECHO_SCAN_MAX = 200` 条、`USER_ECHO_WINDOW_MS = 120_000` 内的 `role=="user" && pending` 且**正文键**（`attachmentBodyKey`，剥 `📎` / `[附件]` 尾注）相同 ⇒ `UserEchoPlan.Confirm(index, tsMs)`；否则 `Append`。`sentAtMs <= 0`（时刻未知）与出窗的一律跳过。`source`（`"attach"` / 缺省）**不改变判定**（两两组合行为一致）。 |
| A3 | `Api.kt` 新纯函数 `confirmUserEcho(msg, text, tsMs, index)` | 把回显并进既有气泡：展示正文剥尾注、附件回填 hub 路径、`pending = false`、`sentAtMs` 换成服务端 ts（解析不出保留原值）。`mergeUserEcho` 的「最后一条同正文键」分支改为复用它（一处口径，两条命中路径共用；r13 #4 的附件升级语义一字未改）。 |
| A4 | `ViewModel.kt` `applyEvent` 的 `"user_message"` | 先 `planUserEcho(...)`：`Confirm` ⇒ 只替换那一条（`confirmUserEcho`，列表长度不变，`streaming = true` + `userEchoTick` 与原路径一致）；否则照旧 `mergeUserEcho`（合并/追加）。回显附件索引回填逻辑保留，两条路径都会走到。 |
| A5 | `ViewModel.kt` `send` | 乐观气泡改为 `pending = true` + `sentAtMs = System.currentTimeMillis()`。`enqueuePrompt` **没有**乐观气泡（r10 F9 / r11 契约 B：这句话由事件流带回），因此无需置位（保持原样）。 |
| A6 | `check-ui.sh` | 新增 **#67**（逐函数体 awk），头注释 77 → **78 条**、最大编号 66 → **67**。 |

`Api.kt` 的 SSE 解析**不用改字段集**：帧在 `SseStreamParser` 里就是原始 JSON 文本，`applyEvent` 用
`JSONObject.optString` 直接取值（`source` / `ts`），没有事件 data class 可挂；`source` 缺省时
`optString` 返回 `""`，取 `takeIf { it.isNotBlank() }` 后按 `null` 走同一判定。

## 2. 规则 30 阴性对照（注入 → 必须红 → 恢复 → 必须绿）

基线：`Api.kt` md5 `9fa75f29022219f2fb0c7c3f60728ac4`，`ViewModel.kt` md5 `7e97dbd16c34a83f97cc9d2b7e9e656b`
（每个 case 后 `cp` 备份恢复并重跑 check-ui 确认回到基线）。

| case | 注入 | check-ui 读数 | 恢复后 |
|---|---|---|---|
| ① | `applyEvent` 里 `planUserEcho(` 调用改成 `planUserEchoDisabled(` | rc=1，`fails=1`（`#67 … applyEvent 的 user_message 分支没先问 planUserEcho`） | rc=0，`fails=0` |
| ② | 删 `send` 乐观气泡的 `pending = true,` 一行 | rc=1，`fails=1`（`#67 … send 追加乐观气泡时没置 pending = true`） | rc=0，`fails=0` |
| ③ | `USER_ECHO_WINDOW_MS = 120_000L` 改成 `0L` | rc=1，`fails=1`（`#67 … 缺 USER_ECHO_WINDOW_MS = 120_000L`） | rc=0，`fails=0` |

## 3. #67 谓词口径（逐函数体，不许全文件 grep）

```bash
vm_body()   { awk -v n="$1" '$0 ~ "^    (private |internal |public )?fun " n "\\(" {b=1} b{print} b && /^    }$/{exit}' "$VM"; }
pure_body() { awk -v n="$1" '$0 ~ "^(private |internal |public )?fun " n "\\(" {b=1} b{print} b && /^}$/{exit}' "$API_KT"; }
```

- `applyEvent` 体内：有 `planUserEcho(`、`is UserEchoPlan.Confirm`、`confirmUserEcho(`（删任一处 = 回显又变无条件追加）；
- `send` 体内：有 `pending = true`、`sentAtMs = System.currentTimeMillis()`；
- `planUserEcho` 体内：有 `USER_ECHO_SCAN_MAX`、`USER_ECHO_WINDOW_MS`、`!msg.pending`、`attachmentBodyKey(`；
- `confirmUserEcho` 体内：有 `pending = false`、`sentAtMs = `；
- `ChatMessage` 体内：有 `val pending: Boolean = false`、`val sentAtMs: Long = 0L`；
- `UserEchoPlanTest.kt` 在册：`@Test >= 12`，且「命中且下标正确 / 超窗 / 文本不同 / 已确认旧消息 / 空列表 /
  source 两两一致」六个用例名在场。

## 4. 门读数（导出 `JAVA_HOME=$HOME/android-dev/jdk`、`ANDROID_HOME=$HOME/android-dev/sdk`）

| 命令 | 读数 |
|---|---|
| `slots run pi-hub-android:echo-a --jobs 6 -- ./gradlew :app:testDebugUnitTest :app:assembleDebug --console=plain` | BUILD SUCCESSFUL，`tests=617 failures=0 errors=0 skipped=0`（新增 `UserEchoPlanTest` 13 条） |
| `bash .pi/plans/mobile-r3/check-ui.sh` | `fails=0 skips=0`，78 条（#67 PASS） |
| `bash .pi/plans/ui-r16/gate.sh --lane all` | `PASS（lane=all FAIL=0 SKIP=0）` |

## 5. 口径说明 / 残余风险

- **文本比较用正文键，不是裸 `trim()`**：带附件时乐观气泡只剩正文、回显带 `[附件] /path`，裸整串比必不相等
  （r13 #4 的成因）。`attachmentBodyKey(...).trim()` 对无附件的普通消息等价于 `trim()`。
- **120 s 窗口用本机时钟**（乐观气泡的发送时刻 vs 收到回显的时刻）：attach 与手机同一台机器、同一时钟，
  不赌服务端 ts 的单位/时区。服务端 `ts` 只用于把确认后的 `sentAtMs` 换成权威时刻（ISO 8601；
  解析失败保留原值）。⇒ 即使 lane H 的 `ts` 形状与预期不符，也只影响该字段，不影响去重判定。
- **重复回声**：确认后 `pending=false`，第二条同文本回声走 `mergeUserEcho` 的「最后一条同正文键」分支，
  仍是升级不追加（`UserEchoMergeTest` 既有护栏）。
- **attach tail 是 500 ms 轮询**：桌面侧落盘到手机上屏有 ≤500 ms 延迟（PLAN §4 已接受）。
- **老服务端（不发 `user_message`）**：乐观气泡 `pending` 一直为 true，界面不渲染该标志；120 s 后即使同文本
  迟到帧也不会误确认（出窗）。行为与今天一致。
- `enqueuePrompt` 这条路径**没有**乐观气泡（保持 r10/r11 语义）：回声走 `Append`，与今天一模一样。
