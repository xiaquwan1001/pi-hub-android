# ui-r16 lane A（R1+R2 会话行三态徽标）

## 改动

| 文件 | 改动 |
|---|---|
| `app/src/main/java/dev/pi/hub/Ui.kt` | `statusBadge(...)` 加参数 `isNewestInWorkspace` 并按新口径重写；新增纯函数 `newestIdsByWorkspace(sessions, home)`；`SessionRow` 加 `isNewestInWorkspace`；抽屉 `DrawerContent` 与二级页 `WorkspaceSessionsOverlay` 各算一次集合、按 id 传给行 |
| `app/src/test/java/dev/pi/hub/SessionBadgeTest.kt` | 15 个 `@Test`（R1 三例 / R2 四例 / newest 四例 + 老口径保留） |
| `.pi/plans/mobile-r3/check-ui.sh` | 新增 #63（逐函数体 awk），头注释 74→75、最大编号 62→63 |

## statusBadge 新口径（高→低）

1. `lastStatus == "running"` ⇒ SPINNER（不看 `live`/`status`；R1 主修，服务端 `rowLastStatus()` 把在跑标在这里）
2. `live && status ∈ {starting,running,thinking,compacting}` ⇒ SPINNER（老服务端/瞬态兜底）
3. `lastStatus ∈ {error,aborted}` ⇒ ERROR（running 已被上面截走 ⇒ 红点只给「已结束且最后一轮异常」）
4. `isNewestInWorkspace && (lastStatus == done || null) && updatedMs > readAtMs` ⇒ UNREAD（每工作区最新一条，不追溯）
5. 否则 NONE。已读判定只用客户端 `UiState.readAt`，服务端不参与。

## 验收

- `./gradlew :app:testDebugUnitTest :app:assembleDebug`：BUILD SUCCESSFUL，594 tests / 0 failures / 0 skipped（`SessionBadgeTest` 15/0）。
- `bash .pi/plans/mobile-r3/check-ui.sh`：`fails=1 skips=0`；唯一 FAIL 是 `#55`（lane C 正在改 `Settings.kt` 的
  `SecureWindow(enabled = inHostDetail)`，R3 口径变更 ⇒ #55 的旧锚点由 lane C 同轮改写，非本 lane）。

## #63 阴性对照（每条：改坏 ⇒ FAIL，改回 ⇒ PASS）

| # | 注入 | 结果 |
|---|---|---|
| A1 | `if (last == "running") return SessionBadge.NONE` | FAIL ✓ |
| A2 | 红点判定挪到 running 之前 | FAIL ✓（行号比） |
| A3 | 绿点去掉 `isNewestInWorkspace &&` | FAIL ✓ |
| A4 | `val completed = true` | FAIL ✓ |
| A5 | `newestIdsByWorkspace(` 改名 | FAIL ✓ |
| A6 | 分组改 `s.cwd.orEmpty()`（不用 canonical） | FAIL ✓ |
| A7 | 同值去掉 id 字典序兜底 | FAIL ✓ |
| A8 | 抽屉 `emptySet<String>()` 代替集合 | FAIL ✓ |
| A9 | 调用点 `isNewestInWorkspace = true` | FAIL ✓ |
| A10a | 删掉「R2 非最新 ⇒ NONE」用例 | FAIL ✓ |
| A10b | `@Test` 只剩 13 条 | FAIL ✓ |
| A10c | 改名「R1 lastStatus=running」用例 | FAIL ✓ |

每条改回后均重新 PASS（12/12 双向下有反应）。
