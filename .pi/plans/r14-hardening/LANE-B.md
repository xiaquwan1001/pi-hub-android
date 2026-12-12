# LANE-B 报告（r14-hardening H-4 / H-5）

写者：worker（lane B）。范围：`pi-hub-android` 的 `Api.kt`、`Hosts.kt`、`HostsTest.kt`、新 `PrefsMigrationTest.kt`。
未 commit / 未改版本号 / 未碰 `ViewModel.kt`、`check-ui.sh`、设备。

## 1. H-5 `decodeHosts` 坏数据逐元素容忍

`Hosts.kt`：把「整份数组一把扫描」改成**逐元素**：

- 新增 `readHostElement(text, start)`：解一个数组元素，缺 `{` / 缺 `}` / 缺 `id`/`baseUrl` 一律 `throw`；
- `decodeHosts` 的循环体对每个元素 `runCatching { readHostElement(...) }.getOrNull()` —— 坏元素只丢自己；
- 新增 `resumeAfterBadElement`：坏元素之后从哪续读。对象起头且缺 `}` 时先找下一个「以 `,` 分隔的对象起点」
  （`},{` 里的第二个 `{`）接着读，**后面完好的主机不会被前一条残片吞掉**；找不到对象起点再退回下一个 `}`；
  非对象残片跳到下一个 `,`/`]`；连 `]` 都没有 ⇒ 后面全是残片，收工。
- 保留原有语义：重复 id 保留**先出现的**（`seen.add` 在入表前）；只有「压根不是数组」或「连一个可用元素都没有」才回空表。

## 2. H-4 legacy 地址表孤儿（r13-tidy P2-d）

- 新纯函数 `decodeLegacyAddresses(raw)`：legacy 键原文 → 地址表（r13 前换行分隔 / r13 起 JSON 数组两种都认）。
- 新纯函数 `planLegacyAddressMigrationFromRaw(hasPerHost, activeHostId, legacyRaw)`：解析 + 判定一起做，
  是 `Prefs.migrateLegacyHostAddressesIfNeeded` 的**唯一决策入口**（单测测的就是它，不是影子实现）。
- `Prefs.hosts` **setter** 末尾补一次 `runCatching { migrateLegacyHostAddressesIfNeeded() }`
  （`v.isEmpty()` 时跳过）：先无令牌（启动时没主机、迁移只能保留 legacy 键）→ 后由首连页/配对建出主机，
  这条写入路径现在会把老表搬进 `addresses.<id>`。语义不变：**写成功才删 legacy，失败下次再试，幂等**。
  包 `runCatching` 是为了搬迁出错时不把刚写进去的主机档案连带弄坏。
- getter 侧零写盘（`hostAddresses` getter 仍只读；`readLegacyAddresses` 改为委托 `decodeLegacyAddresses`）。
- 调用点 2 处：`init`（启动迁移）+ `hosts` setter（建主机/改档案路径）。

## 3. 单测

- 新 `app/src/test/java/dev/pi/hub/PrefsMigrationTest.kt`：**6 条** `@Test`（有 legacy 且无 scoped ⇒ 规划出迁移项；
  无 legacy ⇒ 无动作；已有 scoped ⇒ 不覆盖；迁移落盘后再跑幂等；还没有主机 ⇒ 保留 legacy 等首连；
  legacy 解析失败 ⇒ 保留 legacy + 坏元素只丢自己）。全部真断言（`assertEquals`/`assertNull`），无空测。
- `HostsTest.kt`：35 → **40 条** `@Test`。新增 5 条 H-5 用例：
  缺 `]`（3 台全留）、中间元素缺 `{`、中间元素缺 `}`（只丢它、后续照收）、重复 id（保留先出现的且不影响其他元素）、
  数字/空对象混在好元素中间不丢整表。另把误导性的 `decodeHosts 遇坏数据整份丢弃成空表`
  改名为 `decodeHosts 非数组或无可用元素时回空表`（断言未变，仍全部成立：逐元素容忍后这些输入本就无可用元素）。

## 4. 读数

| 项 | 读数 |
|---|---|
| `:app:testDebugUnitTest`（全量） | 550 tests / 0 failures / 0 errors（54 个 XML） |
| `HostsTest` | 40 tests / 0 failures |
| `PrefsMigrationTest` | 6 tests / 0 failures |
| `bash scripts/gate.sh --fast` | rc=**0**（FAIL=0 SKIP=0） |
| `bash .pi/plans/r14-hardening/gate.sh --lane b` | rc=**0**（B1/B2/B3/B3b 全 PASS） |

> 插曲：首次跑 `scripts/gate.sh --fast` 时 #55/#58 曾红（`selectHost` 未复位 `sessionsLoading`），
> 那是 lane A 当时在改 `ViewModel.kt` 的半成品；lane A 落盘后复跑即 rc=0。lane B 未改那两个文件。

## 5. 规则 30 阴性对照（必须）

把 `decodeHosts` 临时改回「遇到坏元素就 `return emptyList()`（整表丢弃）」：

```
HostsTest > decodeHosts 非法条目混在好条目里只丢坏的那条 FAILED
HostsTest > decodeHosts null 字段的条目按坏元素丢弃 FAILED
HostsTest > H5 中间元素缺右花括号只丢该元素 FAILED
HostsTest > H5 非数组元素（数字-空对象）混在好元素中间不丢整表 FAILED
HostsTest > H5 中间元素缺左花括号只丢该元素 FAILED
HostsTest > decodeHosts 截断对象只丢自己 FAILED
HostsTest > decodeHosts 缺左花括号的残片被跳过 FAILED
40 tests completed, 7 failed        ⇒ 红（rc!=0）
```

恢复逐元素容忍后同一命令 **40 tests / 0 failures ⇒ 绿**。3 条新 H-5 用例全部参与红/绿，非空测。

此外 `gate.sh --lane b` 的 B1（要求 `decodeHosts` 函数体内有逐元素的 `runCatching`/`try`）
与该改动同源：把 `runCatching` 去掉（回到裸 `readJsonObject` == null 即中断）也会让 B1 红。

## 6. 残余风险

- `resumeAfterBadElement` 的「下一个对象起点」启发式依赖本文件写出来的扁平形状（无嵌套对象）；
  legacy 手工编辑出嵌套 `{` 时只保证「不整表丢」，不保证逐条精确恢复。
- `hosts` setter 里做迁移：`SharedPreferences.apply()` 是内存同步 + 异步落盘，读回一致；
  但若进程在 `apply` 落盘前被杀，理论上只会「下次启动再迁一次」（幂等，无副作用）。
