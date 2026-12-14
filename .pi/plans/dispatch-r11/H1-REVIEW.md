# dispatch-r11 波 1 · 安卓 lane H1 独立复核（review-r11）

> 复核者：独立 reviewer（不改产品代码，不续轮）。仓 `/home/xuqianhui/pi-hub-suite/pi-hub-android`（master，改动未提交）。
> 口径来源：`/home/xuqianhui/pi-hub-suite/.pi/plans/dispatch-r11/PLAN.md` §0 D1 /§2「反向校验守卫」/§3；worker 报告 `H1.md`。
> 数字全部自跑，不引用 H1.md 的读数。

## 1. 越界核对（自跑 `git status --short` / `git diff --stat`）

```
 M .pi/plans/mobile-r3/check-ui.sh                  | 100 +++++
 M app/src/main/java/dev/pi/hub/Api.kt              |  60 +++--
 M app/src/main/java/dev/pi/hub/HostSwitch.kt       |   3 +
 M app/src/main/java/dev/pi/hub/ProtocolGenerated.kt|   2 +-      (生成物)
 M app/src/main/java/dev/pi/hub/ViewModel.kt        |  58 +++--
 M app/src/test/resources/protocol-fixtures.json    |   2 +-      (生成物)
 M protocol.lock.json                               |   2 +-      (生成物)
?? .pi/plans/dispatch-r11/H1.md                      (允许)
?? app/src/main/java/dev/pi/hub/HostScope.kt         (允许，36 行)
?? app/src/test/java/dev/pi/hub/WorkspaceHostScopeTest.kt (允许，10 条)
```

- **`Ui.kt` 未改**（git status 无该文件）。无 `app/build.gradle.kts` / CHANGELOG / `scripts/gate.sh` 改动。
- 三个生成物只差 3 处：`ProtocolGenerated.kt:4` sha256、`protocol-fixtures.json:3` sha256、`protocol.lock.json:5` contractSha256，**「夹具差集」= 空**（`fixtures` 数组无任何增删）；`protocolVersion` 仍为 1。
- 三处新 sha256 = `8c53722c…c8a1`，与 `pi-hub/protocol/endpoints.json` 当前实测 `sha256sum` **一致** ⇒ 是父会话 S1 合入后的正确生成物，非本 lane 越界。
- **越界清单：空。**

## 2. 独立读数

| 命令 | 我的读数 |
|---|---|
| `slots run pi-hub-android:review-r11 --jobs 6 -- ./gradlew :app:testDebugUnitTest --rerun-tasks`（BUILD SUCCESSFUL） | `tests=776 failures=0 errors=0 skipped=0`（XML 汇总；基线 776，含新类 10 条） |
| `bash .pi/plans/mobile-r3/check-ui.sh` | `fails=0 skips=0`，`grep -c '^PASS'` = **100**，最大编号 #88 |
| `bash scripts/gate.sh --fast` | `[android-gate] PASS（mode=fast FAIL=0 SKIP=0）` |
| `bash .pi/plans/dispatch-r11/gate.sh --lane h1` | 首跑 `FAIL rc=3`（slots 被 `y700-elden:r99-T134-*` 占满 26/26）；等位后复跑 **`fails=0 skips=0`**（check-ui / gate --fast / 单测 三绿） |

## 3. 三条阴对（自造，复原后 md5 与 `git diff --stat` 逐字比对一致）

| # | 注入 | check-ui | 单测（`--tests dev.pi.hub.WorkspaceHostScopeTest`） |
|---|---|---|---|
| a | `HostScope.kt` 删 `if (!serverWorkspacesSupported) return candidates` | `FAIL #88 … 缺「404/离线一律不裁」守卫`（fails=1） | `serverOk=false 时别机的弱证据一律不裁…` FAILED（10 tests, 1 failed） |
| b | `it in custom \|\| it in owned` → `it in owned` | `FAIL #88 … 会把 custom 保存项一起裁`（fails=1） | `custom 保存项没有会话也不裁…` FAILED（10 tests, 1 failed） |
| c | `Api.kt` setter → `putString("workspaces", …)` | `FAIL #88 … setter 没走 identityKey … 还有全局键读写`（fails=1） | `三个 setter 只落 hostId 分域键…` FAILED（H1.md §4 记「—」，实为双红） |

复原核验：`HostScope.kt 6e597b27…`、`Api.kt 937a49df…`、`ViewModel.kt be0e66ad…` 与备份字节一致；`git diff --stat` 回到 7 文件 200+/27-；复原后全量单测 776/0/0/0、check-ui 100 PASS 复跑复现。

## 4. 重点审查项逐条

1. **① 单主机回落 legacy 条件**：`PrefsKeys.shouldReadLegacy = hostId 非空 && scoped 缺失 && hostCount<=1`（`PrefsKeys.kt:24-25`），`hostScope()` 的 hostId 为 null 只在 `hosts` 为空时出现（`Api.kt:2231-2241`，`activeHostOf` 会回落 firstOrNull）。⇒ **双主机时 legacy 一律不读，A/B 不串台**；无主机时 scoped 键就是 legacy 键，读一条不重复。
2. **② 写侧 null 时写哪**：`identityKey(base)` → `PrefsKeys.scoped(base, null)` = legacy 键，且此时读侧也落在同一键 ⇒ 读写自洽，不会「写全局、读分域」。≥1 台主机时 hostId 恒非空（`activeHostOf` 回落 firstOrNull）⇒ **不存在「有主机却写全局键」的污染路径**；与既有 `deviceId`/`token` 同形。
3. **③ 判空用 contains**：`scopedLines`/`scopedPathSet` 都用 `!p.contains(scopedKey)`（`Api.kt:2339/2351`），setter 写空串/空集合都会建键 ⇒ 删光后不回落 legacy（`workspaceDeletePlan` 的删除语义不被复活）。已由单测 + check-ui `p.contains(` 断言钉住。
4. **④ 404/网络/离线三态**：`HubApi.workspaces()` 只把 404 转 `supported=false`，其余异常（含 401/5xx/TLS/断网，`execute` 直接抛，`Api.kt:682-693`）照抛；连接路径 `runCatching{}.getOrElse{WorkspacesPage(emptyList(), false) }`（`ViewModel.kt:659-661`）；`refreshServerWorkspaces` 本回 null ⇒ 显式 `serverWorkspacesSupported=false` 并保留旧列表（`:2217-2222`）。⇒ 三态**都不裁**，符合冻结契约。
5. **⑤ 切主机归零**：`HostSwitch.kt:28-30` 登记 + `selectHost` 内 `serverWorkspacesSupported = false`（`ViewModel.kt:969-972`）；`HostSwitchTest` 源码断言覆盖（776 全绿）。新字段无第二个宿主入口需要清（两处 `prefs.activeHost = host.id` 都是「从 0 台建第一台」，此时 flag 本就 false）。
6. **⑥ 性能**：`reverseWorkspaceCheck` 每次 `orderWorkspaces` 建 2 个 `toSet()` 并一次 filter，量级 = 会话行（≤50）+ 服务端工作区（≤500），相对既有的 `sortedByDescending` 与 `canonicalWorkspacePath` 映射可忽略；无新 IO、无新分配热点。

## 5. Findings

**P1 — 加第二台主机后，第一台（升级前）的 legacy 工作区/隐藏项/hiddenCwds 永久看不到**
`Api.kt:2335-2353`（scopedLines/scopedPathSet）+ `PrefsKeys.kt:24-25`（`hostCount<=1` 才回落）。
证据：全仓无 `workspaces`/`knownCwds`/`hiddenWorkspaces` 的 legacy→firstHost 迁移（`grep migrate` 只有 host/addresses/cache 三条）；`rememberCwds`（`ViewModel.kt:2295-2302`）只把「当前页 cwds + 分域已知」写回，**不会把 legacy 那份灌进 `knownCwds.<A>`**。可复现路径：0.36 用户在 A 上有一批「会话不在首页 50 条」的老工作区（正是 `knownCwds` 存在的理由）以及若干 `hiddenWorkspaces` ⇒ 升级后加第二台主机 ⇒ A 的抽屉丢老工作区、已隐藏项**重新出现**；若 A 是 404 老服务端，`serverCwds` 也补不回来（`supported=false`，反向校验不裁但也没有证据面）。H1.md §5.1 只承认「手建且无会话的 workspaces」，低估了 `knownCwds`/`hiddenWorkspaces` 的影响面。
最小修法：`hosts` 从 1→2 的那一次做一次幂等拷贝（`legacy base` 若 `base.<firstHostId>` 不存在则复制），约 15 行；不改则须在 PLAN 里显式记这笔用户可见代价。（本条属 PLAN §2 冻结的「单主机回落」口径，故我不把它算成 lane 违约，需父会话裁决是否本轮补。）

**P2 — `mergeWorkspaces` 在同一个 `_state.update` 里读到的是**旧** `serverWorkspacesSupported`（晚一拍）**
`ViewModel.kt:685-690`（connect）与 `:2225-2231`（refreshServerWorkspaces）：
`it.copy(serverWorkspacesSupported = <new>, workspaces = mergeWorkspaces(...))` 中 `mergeWorkspaces` 内部读 `_state.value.serverWorkspacesSupported`（`:5703`），即副本参数求值时的旧值。
后果：flag 从 false→true 的那一拍**不会裁**（fail-open，不会误删），必须等下一次（≥60 s 节流后的）workspaces 刷新才生效；方向安全但与 H1.md「连接时即生效」的描述不同。
最小修法：把 flag 作为参数传进 `mergeWorkspaces(..., supported = data.serverWorkspacesSupported)`，或 update 前先 `val support = ...` 并用它构造。

**P2 — 服务端 `/v1/workspaces` 默认上限 500，超限时 `supported=true` 仍会裁掉第 501+ 个工作区**
`pi-hub/src/workspaces.mjs:72`（`clampLimit` 默认 500）、`Api.kt:1020`（客户端不带 `limit`）。单主机工作区 >500 时，其 `knownCwds` 弱证据（第 501+ 名）会被误裁 ⇒ 抽屉偶发少行（有会话来源的会回来，纯弱证据的不回来）。极罕见；最小修法：`serverWorkspaces.size == 上限` 时保守不裁，或让 `WorkspacesPage` 带上 `truncated`。

**P2（报告准确性）** H1.md §4 阴对 c 的单测列写「—」，实测该变异**同时**红 `三个 setter 只落 hostId 分域键，getter 走带 legacy 回落的 helper`（复核补记；不影响结论）。另 #88 PASS 文案写「6 组矩阵」而单测实为 10 条（6 组 = 矩阵分组数，非条数），易被误读。

## 6. Verdict

**OK with notes。** 结构性修复（三键分域 + 判空用 contains + 双主机不回落 legacy）与兜底（两道守卫 + custom/activeCwd 例外 + 切主机归零）与 PLAN §2 冻结契约逐条对上；776/0/0/0、check-ui 100 PASS fails=0、gate --fast PASS、dispatch-r11 gate `--lane h1` fails=0；三条阴对各自 check-ui + 单测双红、复原字节一致。
**P1（legacy→firstHost 迁移缺失）**需父会话裁决：要么本轮补 ~15 行幂等迁移，要么在 PLAN/CHANGELOG 里把这笔用户可见代价写清（当前 H1.md §5.1 的表述偏窄）。
