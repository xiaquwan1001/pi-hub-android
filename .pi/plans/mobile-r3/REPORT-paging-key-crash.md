# 长会话「点进去闪退」根因与修复（mobile-r16）

日期：2026-12-10　设备：P40 Pro `MDX5T20730009849`　APK：v0.17.2（versionCode 27）

## 1. 现象与误判排除

- 现象：抽屉里 9 小时前那条会话（`网页版命令为空的时候abort没法撤回…`）点进去闪退，用户怀疑断电把会话文件写坏了。
- 会话文件核对（`~/.pi/agent/sessions/--home-xuqianhui-pi-hub-suite--/2026-12-09T14-06-22-666Z_ff50fb42-….jsonl`）：
  481 行全为合法 JSON、结尾有换行、entryId 无重复 ⇒ **文件没坏**（`python3 -c 'json.loads'` 逐行校验 0 失败）。
- 真机 logcat（crash 前复现）：

```
FATAL EXCEPTION: main  Process: dev.pi.hub
java.lang.IllegalArgumentException: Key "13" was already used.
  … LazyLayoutMeasureScopeImpl.measure → LazyListMeasureKt.measureLazyList
```

## 2. 根因

`planOlderKeys(size, floor)` 原先以 `floor = 0` 起步，更早一页的 key 是 `-size .. -1`（负数）。
展示层把「过程」折叠组的 LazyColumn key 定义成 `-组内首条消息 key`（靠正负号把组 key 与消息 key 分开）。
更早页 key 一旦为负，组 key 就变成 `1..size` 的**正数**，与首屏消息 key `1..n` 直接重叠 ⇒ 同一列表里出现两个 key=13 ⇒ Compose 抛异常闪退。

单测复现（修复前）：首屏 13 条 + 更早页 13 条 ⇒ 展示项 key = `[13, 1, -2, 13]`（重复 13）。

## 3. 修复

`HistoryPaging.kt`：

```kotlin
internal const val OLDER_KEY_BASE = 1L shl 52          // 远大于 1..n 与 nextKey 计数
internal fun planOlderKeys(size: Int, floor: Long = OLDER_KEY_BASE): OlderKeyPlan
```

`ViewModel.kt`：`olderKeyFloor` 初值/重置（openSession、applyHistory、newChat 三处 + 字段初值）由 `0L` 改为 `OLDER_KEY_BASE`。
⇒ 消息 key 恒正（`1..n` 或 `OLDER_KEY_BASE-…`）、组 key 恒负，命名空间不再相交；列表顺序仍由列表位置决定，分页不重建已有条目。

回归单测（`HistoryPagingTest`）：

- `olderKeysLiveAboveTheFirstPageRange`：更早页 key 全为正、≥ 1e6、< `OLDER_KEY_BASE`。
- `secondOlderPageGoesBelowFirstPage`：第二页整体低于第一页。
- `prependingOlderPageKeepsDisplayKeysUnique`：首屏 13 条 + 更早页 13 条，断言展示层 key 两两不同、
  单条为正、过程组为负且不落进消息 key 集合。

## 4. 真机验收

- `./gradlew :app:testDebugUnitTest` 全绿（含上述 3 条）。
- `bash .pi/plans/mobile-r3/check-ui.sh` → `fails=0 skips=0`。
- 装机后（v0.17.2）对该会话：打开 → 连续上翻 20 次到顶（触发更早页加载）→ 关抽屉再点进 ×3，
  `pidof dev.pi.hub` 始终在，logcat `FATAL` 计数 0。
- 截图：`/tmp/pi-hub-ui-r3/r3-fix-0{1..3}.png`；修复前崩溃现场：`r3-crash-0{5,6}.png` + `crash-logcat.txt`。
