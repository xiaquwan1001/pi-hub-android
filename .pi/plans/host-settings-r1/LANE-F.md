# LANE-F：会话缓存按主机（PLAN host-settings-r1 §1 G8）

日期 2026-12-12 · worker lane F · 用户追加需求「安卓端会话缓存要按主机分，切主机整体切换」。

## 1 目录结构（改前 / 改后）

改前（单主机时代，扁平 + 单例）：

```
filesDir/history-cache/<sessionId>.json            # 所有主机混在一个目录
ViewModel: private val historyCache by lazy { SessionCache(getApplication()) }
```

改后（按主机一层子目录 + 每次取用现构造）：

```
filesDir/history-cache/<cacheHostDirName(hostId)>/<sessionId>.json
                        └─ 例：192.168.1.5-6768 / default / _no-host（无主机或 id 非法）
ViewModel: private val historyCache: SessionCache
             get() = newHistoryCache(prefs.activeHost.ifBlank { prefs.activeHostProfile()?.id.orEmpty() })
```

`SessionCache` 的内存态只有 `dir` / `legacyDir` 两个 `File`，不持有跨会话数据，所以「每次取用新建」不丢任何东西，
却换来切主机/删主机**不用手动重置**（口径写在 `ViewModel.kt:481-487` 的 KDoc 里）。

## 2 实现要点与调用点行号

### SessionCache.kt

| 件 | 行 | 说明 |
|---|---|---|
| `internal class SessionCache(context: Context, hostId: String)` | 45 | 目录 = `File(File(filesDir, HISTORY_CACHE_DIR), cacheHostDirName(hostId))`（46） |
| `private val legacyDir` | 49 | 扁平旧目录，只给迁移读；读写一律走 `dir` |
| `fun migrateLegacyFlat(hostCount: Int, activeHostId: String): Int` | 141 | 首次取用时调一次；整体 `runCatching`（失败只丢这一轮旧缓存）；`dst.exists()` 时不覆盖；搬完删空的 legacy 目录 |
| `internal const val NO_HOST_CACHE_DIR = "_no-host"` | 206 | 空/非法 id 的回落目录名（与任何真实 hostId 拼写不撞） |
| `internal fun cacheHostDirName(hostId: String): String` | 216 | 唯一目录名实现；白名单 `[A-Za-z0-9._-]`，其余 → `_`；全点（`.`/`..`/`...`）与空串 → `_no-host` |
| `internal fun planLegacyCacheMigration(legacyFiles, hostCount, activeHostId)` | 234 | 纯决策，不落盘 |

`cacheHostDirName` 的安全性：结果永远**单层**（`/`、`\` 都被映射成 `_`），`..` 走「全点」分支被替换，
所以 `../`、`..\..\x` 之类的输入既不能穿越、也不会映射成 `.`/`..`（单测 `SessionCacheHostTest.缓存目录穿越` 钉住）。

### 迁移口径：为什么多主机时不搬

扁平文件名里**只有 sessionId，没有主机信息**。多主机场景（`hostCount > 1`）下 A 与 B 完全可能各有一个同名会话，
把旧文件塞进激活主机目录就是往 B 里画 A 的消息 —— 比「丢掉旧缓存」（缓存只是索引，打开会话会从网络重建）坏得多。
所以 `planLegacyCacheMigration` 的判定是：

- `hostCount > 1` ⇒ 空表（不搬，遗留文件原地不动，永远不会被读写命中）；
- `activeHostId` 空白（一台主机都没有）⇒ 空表（没有归属，等有主机再说）；
- 否则（单主机时代的唯一那台，归属无歧义）⇒ 搬全部非空、非子目录、`*.json` 的名字。

幂等：`legacyFiles` 是**实时目录列举**的结果，搬完再算一次是空表（`hostCount>1` 的忽略分支同理天然幂等；
`dst.exists()` 的旧文件继续跳过）。迁移只在进程内首次取用缓存时跑（`legacyCacheMigrationDone`），
所以不会每次取用都扫一遍目录。

### ViewModel.kt

| 行 | 调用点 | 口径 |
|---|---|---|
| 489 | `@Volatile private var legacyCacheMigrationDone` | 进程内只迁一次 |
| 491 | `private val historyCache: SessionCache get() = newHistoryCache(prefs.activeHost.ifBlank { … })` | **带激活主机 id**，不再 `by lazy` |
| 493-501 | `newHistoryCache(hostId)` | 新建实例 + 首次 `migrateLegacyFlat(prefs.hosts.size, hostId)` |
| 2210 | `openSession` 读缓存先上屏 | 走 getter（当前主机） |
| 2443 | `saveCache` 写缓存 | 同上；`maybePruneCache` 语义不变 |
| 2452 | `refreshCacheStats` | `stats()` 只数当前主机目录 |
| 2463 / 2480 | `setCacheEnabled(false)` / `clearCacheNow` | `clear(0)` 只清当前主机目录 |
| 2493 | `maybePruneCache` | 保留天数淘汰只作用于当前主机（自动淘汰语义不变） |
| 3158 | `persistSentAttachments` | `patchAttachments` 只写当前主机（r14「打开即刷新 mtime」不变） |
| 867 | `selectHost` 末尾新增 `refreshCacheStats()` | 切主机后统计立刻跟着换（沿用既有刷新方式，无新轮询） |

`CacheStats` 的 KDoc 改成「**只含当前激活主机**的分目录」（`ViewModel.kt:184`），不留混算分支。

### Settings.kt「数据与缓存」

- `SessionCacheSection`（1950）：caption 点明「关掉会清空已缓存内容（只清当前主机）」（1963）；
  用量三行改成「当前主机还没有缓存 / 当前主机已缓存 N 个会话 · …」（1982-1984）；KDoc 说明按主机分目录（1946）。
- 不做新轮询：`openSettings()`（打开设置页）与 `selectHost()`（切主机）各刷一次，沿用既有 `refreshCacheStats`。

## 3 新增单测

`app/src/test/java/dev/pi/hub/SessionCacheHostTest.kt`：**8 个 `@Test` / 25 处真断言**（gate F3b 要求 ≥4 / ≥2×）。

| 测试 | 断言点 |
|---|---|
| `cacheHostDirName 合法 id 原样保留` | 真实 hostId（`192.168.1.5-6768`、`default`）映射后不变；首尾空白被 trim |
| `cacheHostDirName 空与纯点回落统一目录` | `""` / `"   "` / `.` / `..` / `...` → `_no-host` |
| `cacheHostDirName 非法字符映射成下划线且永远是单层名字` | `/`、空格、`:`、`\` → `_`；结果不含 `/`、`\` |
| `cacheHostDirName 挡住目录穿越` | `../etc`、`a/../../b`、`..\..\x` 等 5 个输入：不含分隔符、不等于 `.`/`..`、非空 |
| `单主机时把全部旧 json 搬进激活主机目录` | `hostCount=1` 全搬；`hostCount=0`（已建档唯一那台）也搬 |
| `多主机时一律不搬` | `hostCount=2` / `7` → 空表 |
| `没有激活主机时不搬` | `activeHostId=""` / `"   "` → 空表 |
| `搬完再算一次是空表且跳过非 json 与临时文件` | 空表 → 空表（幂等）；`.tmp`/`.txt`/目录名/`..` 被过滤 |

## 4 gate 读数（本机实跑）

```
bash .pi/plans/host-settings-r1/gate.sh --lane f
  PASS F1 缓存目录不再扁平
  PASS F2 historyCache 不再 lazy 单例
  PASS F2b historyCache 取用带激活主机 id
  PASS F3b SessionCacheHostTest 有 8 个测试 / 25 处真断言（≥2×）
  PASS F4 数据与缓存页标明只算当前主机
  PASS F5 check-ui 有 #60（缓存按主机）
  PASS F6 :app:compileDebugKotlin 通过
  [host-settings-r1] FAIL=0 SKIP=0 lane=f   rc=0

bash .pi/plans/host-settings-r1/gate.sh --lane all
  PASS C2 testDebugUnitTest 全绿（tests=566 failures=0）     # 558 基线 + 本 lane 8 条
  PASS C3 check-ui.sh = 0
  PASS C4 android scripts/gate.sh --fast = 0
  PASS C5 pi-hub scripts/gate.sh --fast = 0
  PASS D1/D2/D3（沿用 lane D 取证：26 行读数 / 16 帧 / 设备在位）
  PASS F1/F2/F2b/F3b/F4/F5/F6
  [host-settings-r1] FAIL=0 SKIP=0 lane=all   rc=0

bash pi-hub-android/.pi/plans/mobile-r3/check-ui.sh
  PASS #60 会话缓存按主机（…）
  fails=0 skips=0      # 72 条断言，最大编号 60（改前 71 / 59）
```

## 5 阴性对照（注入坏值必红；在 `/tmp/hsr1-neg` 全仓副本上做，基线 = 绿）

副本做法：`cp -a pi-hub-android` + `.pi/plans/host-settings-r1` 到 `/tmp/hsr1-neg`（去 `build`/`.git`），
`unset JAVA_HOME ANDROID_HOME` 让编译走 SKIP（SKIP ≠ 绿，只看目标断言是否 FAIL）。

| # | 注入 | 读数 |
|---|---|---|
| 1 | `dir` 改回 `File(context.filesDir, "history-cache")` | `FAIL F1 SessionCache 仍用扁平目录…` + `FAIL #60 …仍用扁平目录`，gate_rc=1 / checkui_rc=1 |
| 2 | `historyCache` 改回 `by lazy { SessionCache(getApplication(), prefs.activeHost) }` | `FAIL F2 historyCache 仍是 lazy 单例` + `FAIL #60 仍是 lazy 单例`，rc=1/1 |
| 3 | `migrateLegacyFlat` 里 `planLegacyCacheMigration(...)` → `names`（决策与落盘分叉） | gate F3 只管存在性 ⇒ 仍 PASS（真阴性缺口），**check-ui `FAIL #60 migrateLegacyFlat 没走 planLegacyCacheMigration`** |
| 4 | 去掉 Settings 里 3 处「当前主机」文案 | `FAIL F4 数据与缓存页没标明缓存归属` + `FAIL #60 …没标明缓存归属`，rc=1/1 |
| 5 | `newHistoryCache` 里删掉 `migrateLegacyFlat(` 调用 | gate 仍绿（同上缺口），`FAIL #60 newHistoryCache 没调 migrateLegacyFlat` |
| 6 | `SessionCache(context: Context)` 去掉 hostId 参数 | `FAIL #60 SessionCache 构造缺 hostId 参数`（checkui_rc=1） |
| 7 | 单测削成 2 个 `@Test`、每测 1 断言 | `FAIL F3b SessionCacheHostTest 测试/断言不足（tests=2 asserts=2）`，gate_rc=1 |
| 8 | 纯函数注入（真跑单测）：`cacheHostDirName` 直接 `return hostId` + `hostCount>1` 时 `return legacyFiles` | `:app:testDebugUnitTest --tests SessionCacheHostTest` → `8 tests completed, 5 failed`（`tests=8 failures=5`）；恢复后 `failures=0` |

说明：3/5 是 gate.sh 的既有口径缺口（F3 只判函数存在、不判调用点），只读 gate 会漏；#60 把调用点也钉住了。
gate.sh 属 L0 文件，本 lane 不改（按任务书「不要改 gate.sh」），此处如实记录。

## 6 约束与未改动项

- 不碰设备、不跑 adb；不并发跑 gradle；未 `git add`/`commit`。
- `gate.sh`、LANE-A/B/C/E.md、REVIEW.md 未改。
- `patchAttachments` / `remove` / `maybePruneCache` / r14「打开即刷新 mtime」语义均未变（只换目录来源）。
- 风险：`legacyCacheMigrationDone` 一旦置真，本进程内不再重试迁移（迁移失败 = 这一进程用不到旧缓存）；
  下次启动会再试（幂等），可接受。
