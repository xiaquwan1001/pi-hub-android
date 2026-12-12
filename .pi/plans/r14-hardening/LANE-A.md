# LANE-A：切主机时序 / loading 卡死（H-1/H-2，2026-12-12）

计划：`r14-hardening/PLAN.md` §1.1、§2 lane A。写入范围：`app/src/main/java/dev/pi/hub/ViewModel.kt`、
`.pi/plans/mobile-r3/check-ui.sh`（+ 本报告）。

## 1. 改了什么

| # | 位置 | 改动 |
|---|---|---|
| H-1 | `openSession` | `val epoch = hostEpoch` 提到**函数第一行**（原来在 `viewModelScope.launch` 之前、同步段之后）；两处异步回填（① 本地缓存上屏 ② `historyPage` 合并写 messages）把原来的 `epoch != hostEpoch \|\| currentId != id` 拆成两条：先 `epoch != hostEpoch` 早退（丢弃整轮，不局部刷旧主机），再 `currentId != id` 早退。 |
| H-2a | `refreshServerWorkspaces` | `if (epoch != hostEpoch) return@launch` → 先 `_state.update { it.copy(sessionsLoading = false) }` 再早退（本函数由 `refreshSessions` 的 `force` 分支发出，属于同一轮抽屉刷新，早退不复位就永远转圈）。 |
| H-2b | `openSession` 两处世代早退 | 早退前把 `loadingHistory` 归位（`openSession` 进入时置 true；切主机后丢弃回填却留 true ⇒ 历史面板永远转圈）。 |
| H-3 | `deleteHost` 零台分支 | **未改**（现状已有 `prefs.activeCwd = ""`，本次只加断言）。 |
| 静态门 | `check-ui.sh` | 新增 **#58 切主机时序**，逐函数体 awk（见 §3）；文件头计数 69 → 70、最大编号 57 → 58。 |

`selectHost` 的 `sessionsLoading = false` **没有挪到函数第一行**：它已经在切换分支的 `_state.update` 里
（紧随 `hostEpoch += 1` / `stopSse()` 之后），比「进函数就置 false」更严格——放在第一行会让两条 no-op 早退
（`?: return`、`id == activeHostId → return`）把**正在转的**抽屉 spinner 掐掉。真机 P2-a 的现场（新主机无令牌
⇒ `refreshSessions` 顶部 `if (!prefs.hasConfig()) return` 早退）已被现有复位覆盖，gate A2b / #58 ③ 绿。
另外 `UiState` 里**没有** workspaces 自己的 loading 标志（只有 `sessionsLoading` / `reachLoading` /
`adminLoading` / `fileListLoading`），抽屉 spinner 由 `sessionsLoading` 驱动（`Ui.kt:4539`），所以「对应的
loading 标志」就是 `sessionsLoading`，没有第二个可复位项。

## 2. 规则 30 阴性对照（逐条注入 → 必须红 → 恢复 → 必须绿）

注入脚本 `/tmp/r14-a-neg.sh`（改 `ViewModel.kt` 前先备份到 `/tmp/vm-lane-a.bak`，每个 case 后 `cp` 恢复并
校验 md5 = `f62e44751e1394e2f2f4e00878356dad` 回到基线）。

| case | 注入 | check-ui 读数 | 恢复后 |
|---|---|---|---|
| ① | 删 `openSession` 两处 `epoch != hostEpoch` 早退块 | rc=1，`fails=1`（`#58 … openSession 函数体内没有 epoch != hostEpoch 早退校验`），69 PASS | rc=0，`fails=0`，70 PASS |
| ② | 只删 `refreshServerWorkspaces` 世代早退里的 `sessionsLoading = false` 一行 | rc=1，`fails=1`（`#58 … refreshServerWorkspaces 世代早退没复位 sessionsLoading`）；同态 r14 gate `--lane a` rc=1，`FAIL A2` | rc=0，`fails=0`，70 PASS |
| ③ | 删 `selectHost` 的 `sessionsLoading = false` 行 | rc=1，`fails=2`（`#55 … selectHost 没重置 sessionsLoading` + `#58 … selectHost 没复位 sessionsLoading`） | rc=0，`fails=0`，70 PASS |
| ④（加做） | 删 `deleteHost` 的 `prefs.activeCwd = ""` 行 | rc=1，`fails=2`（`#55 … deleteHost 零台分支没清 prefs.activeCwd` + `#58 … deleteHost 函数体内没清 prefs.activeCwd`） | rc=0，`fails=0`，70 PASS |

终态 `ViewModel.kt` md5 = 基线 `f62e44751e1394e2f2f4e00878356dad`（阴性对照没有残留写入）。

## 3. #58 谓词口径（逐函数体，不许全文件 grep）

```bash
vm_fn_body() {
  awk -v n="$1" '$0 ~ "^    (private |internal |public )?(suspend |inline )*fun " n "\\(" {b=1} b{print} b && /^    }$/{exit}' "$VM"
}
```

- ① `fetchAllSessions` / `refreshServerWorkspaces` / `openSession` 三个函数体内都要有 `!= hostEpoch`（真比对，
  不是光出现 `hostEpoch`——否则阴性对照①会因为 `val epoch = hostEpoch` 也绿）。
- ② 前两个函数体内同时有 `sessionsLoading = false`。
- ③ `selectHost` 函数体内有 `sessionsLoading = false`。
- ④ `deleteHost` 函数体内有 `prefs.activeCwd = ""`。

**为什么必须逐函数体**：`r14 gate.sh` 原 `dump_fn` 用 `index($0,"fun openSession")` 子串匹配，实际取到的是
`openSessionById`（同理 `fun selectHost` → `selectHostAddress`），一开始报出的 A1/A2b 假红就是这么来的；
已由 L0 在 `gate.sh` 里锚定成 `fun <名字>(`（lane A 未动过 gate.sh）。本脚本的 `vm_fn_body` 从第一天就锚定
声明行，且 `[ -z "$body" ] && continue` 之外另有「抽不到函数体」判据（五个函数名先统一验证可抽）。

## 4. 门读数（导出 `JAVA_HOME=$HOME/android-dev/jdk`、`ANDROID_HOME=$HOME/android-dev/sdk`）

| 命令 | 读数 |
|---|---|
| `slots run pi-hub-android:r14-a --jobs 6 -- ./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL；`tests=550 failures=0 errors=0 skipped=0`（xml 汇总；含 lane B 并行改动） |
| `bash .pi/plans/mobile-r3/check-ui.sh` | rc=0，`fails=0 skips=0`，**70 PASS** |
| `bash scripts/gate.sh --fast` | rc=0，`PASS（mode=fast FAIL=0 SKIP=0）` |
| `bash /home/xuqianhui/pi-hub-suite/.pi/plans/r14-hardening/gate.sh --lane a` | rc=0，`PASS（FAIL=0 SKIP=0 lane=a）`（A1/A2/A3/A4/A4b 全 PASS） |

## 5. 残余风险 / 给 L0 的话

1. `refreshServerWorkspaces` 的复位是「旧世代在途任务把 `sessionsLoading` 归零」：极端时序下（旧任务晚于新主机
   的 `refreshSessions` 才落）会把新主机刚点亮的 spinner 提前熄掉——只是一帧观感，列表随即到达；与
   `fetchAllSessions` 既有同款处理一致。
2. `openSession` 的 `currentId != id` 早退**不**复位 `loadingHistory`（故意的：那说明用户已打开另一个会话，
   新的 `openSession` 已把它置 true）。
3. 本 lane 未加单测（PLAN §2 限定只写两文件；H-2 的「纯函数单测」落在 lane B 的 `PrefsMigrationTest`）。
4. 未 commit / 未改版本号 / 未碰 Api.kt·Hosts.kt（lane B）/ 未碰设备与 systemd。
