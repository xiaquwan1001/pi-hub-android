# LANE-B（UI：设置三层 + 服务器运维并入主机详情）

PR：host-settings-r1 wave1 lane B。契约：套件根 `.pi/plans/host-settings-r1/PLAN.md` §2.2（lane A 已落地的 `vm.*` 形状）/
§2.3（本 lane 的交付形状）。基线 `d526186`。
本 lane **只改** `app/src/main/java/dev/pi/hub/Settings.kt`（**未改 `Ui.kt`**：`SettingsScreen` 签名与 Ui.kt 的调用点
都不用动）；不碰 `Api.kt` / `ViewModel.kt` / 测试 / `check-ui.sh` / 其他 `.pi/plans` 文件。未 `git add`。

## 1 页面结构（三层）

| 层 | 入口 | 实现 | 内容 |
|---|---|---|---|
| 1 设置首页 | `uiState.showSettings && settingsSection == null` | `SettingsHomePage` | `SETTINGS_CATEGORIES` **四项**：连接与配对 / 显示 / 数据与缓存 / 关于与教程 |
| 2 主机列表 | `settingsSection == "connection" && settingsHostId == null` | `ConnectionSettingsPage` → `HostsSection` | 每台主机一张**整卡可点**（`PiClickableRow`）的卡：名称 / 地址 / 当前徽标 / 配对徽标 / 非当前时的「使用」；下方「添加主机」表单 |
| 3 主机详情 | `settingsSection == "connection" && settingsHostId != null` | `HostSettingsPage(vm, st, hostId, addressPrefill)` | 六段（见下） |

分流点在 `ConnectionSettingsPage` 函数体内（gate B3 的判据就是它）：`val hostId = st.settingsHostId; if (hostId != null) { HostSettingsPage(...); return }`。

### 1.1 `HostSettingsPage` 段顺序（= PLAN §2.3 ①②③④⑤⑥）

1. **头部**：`名称` 输入框 + 「保存名称」(`vm.renameHost`)；生效地址（mono，折 3 行）+ 当前/非当前说明 + 非当前时「使用」
   (`vm.selectHost`) + 「当前主机」徽标；卡内最后一个按钮是 **危险入口「删除主机」**（唯一一处）。
2. **服务器地址**（地址表）：`detail.addresses` 行（`HostAddressRow`：选中/延迟徽标/编辑/删除）+ 行内编辑（`AddressEditRow`）
   + 「添加服务器地址」输入框（`maxLines = 3`，「添加」`vm.addDetailAddress`）+ 默认端口提示 + 「一键测速」
   (`vm.probeDetailAddresses`) + **「使用最快地址」只在 `detail.isActive` 时出现** + 测速汇总行 +
   `自动换线选最快` 开关（仅当前主机）+ `ReachSuggestionSection`（智能推荐，仅当前主机）。
3. **配对**：`已配对 2026-12-12 10:04` / `未配对` 徽标行 + 设备名（`detail.deviceName` / 设备 id 前 8 位）+
   未配对时直接给 6 位码表单（复用 `PairCodeForm`），已配对时给「重新配对 / 解除配对」+ 展开式重配；
   claim = `vm.claimPairingFor(hostId, code)`，unpair = `vm.unpairFor(hostId)`。
4. **连接凭据**：`访问令牌（高级 / 回退）`（`secret = true`，初值 `prefs.hostTokenOf(hostId)`，存本地 state，
   **不进 `UiState`**）+「保存令牌」`vm.setHostTokenFor(hostId, token)`；`默认工作目录` + 「保存目录」`vm.setHostCwdFor(hostId, cwd)`
   （留空或绝对路径才可保存）。
5. **服务器运维**（原独立二级页内容）：`AdminStatusCard`（原样复用）+「重载后恢复中断会话」`vm.setResumeAfterRestartFor(hostId, it)`
   + 「重启服务端」/「更新服务端」`vm.restartHubFor/updateHubFor(hostId)` + 进度行；状态/错误/进度三者都先过
   `st.adminForHost == hostId` 再显示（不把 A 的状态盖到 B）。
6. **危险区**：`if (confirmDelete) AlertDialog("删除主机", …)` —— 入口是第 1 段的危险按钮（危险动作只留一处按钮），
   文言沿用 r13 C4 主机列表那份（删最后一台回首连页）；确认后 `vm.deleteHost(hostId)` + `vm.closeHostSettings()`。

进页动作：`LaunchedEffect(hostId) { vm.loadAdminStatusFor(hostId) }`（`openHostSettings` 里也有一份，见 §6 说明）、
`LaunchedEffect(hostId, detail?.isActive) { if (active) vm.loadReachListen() }`（`/v1/reach.listen` 是实例级信息，
非当前主机不拉，避免把别的机器的监听态串过来）。

### 1.2 三层返回键 + 安全窗口

`SettingsScreen` 里三个 `BackHandler`，同一时刻只有一个 `enabled`：

| 作用域 | enabled | 动作 |
|---|---|---|
| 主机详情 | `section == CONNECTION && settingsHostId != null` | `vm.closeHostSettings()` → 回主机列表 |
| 二级页 | `section != null && !inHostDetail` | `vm.closeSettingsSection()` → 回设置首页 |
| 设置首页 | `section == null` | `vm.closeSettings()` → 回聊天页 |

`SecureWindow(enabled = section == SETTINGS_SECTION_CONNECTION)` **不动**：覆盖主机列表与主机详情两层（详情页有令牌明文）。

## 2 调用到的 `vm.*`（全部按 PLAN §2.2 签名；已与 lane A 落地的 ViewModel.kt 对齐）

路由：`openHostSettings(id)` / `closeHostSettings()`；既有 `openSettingsSection(id)` / `closeSettingsSection()` / `closeSettings()` / `selectHost(id)` / `renameHost(id,label)` / `addHost(...)` / `deleteHost(id)` / `refreshHostsMeta()`（VM 内部调）。

详情页动作：`addDetailAddress(raw)`、`selectDetailAddress(raw)`、`editDetailAddress(old,next)`、`removeDetailAddress(raw)`、
`probeDetailAddresses()`、`setHostTokenFor(hostId,token)`、`setHostCwdFor(hostId,cwd)`、`claimPairingFor(hostId,code)`、
`unpairFor(hostId)`、`loadAdminStatusFor(hostId)`、`restartHubFor(hostId)`、`updateHubFor(hostId)`、
`setResumeAfterRestartFor(hostId,enabled)`。

沿用（非本 lane 新增）：`setAutoAddress` / `loadReachSuggestions` / `adoptReachSuggestion` / `addAndSwitchAddress` /
`dismissReachSuggestions` / `loadReachListen`。

读状态：`st.settingsHostId`、`st.hostDetail`（`HostDetailState`，不含令牌）、`st.hostPairedAt[hostId]`、`st.adminStatus` /
`st.adminError` / `st.adminProgress` + `st.adminForHost`（归属比对）、`st.reach*`、`st.defaultPort`、`st.autoAddress`、
`st.pairingState`、`st.addressPrefill`、`st.home`。
直接读 `Prefs.hostTokenOf(hostId)`（`remember { Prefs(appContext) }`，只读不写）—— 见 §6 说明。

**缺失的 vm 函数：无。**

## 3 文案/结构变更（lane C 同步 `check-ui.sh` 用）

新增锚点（详情页）：`服务器地址`、`配对`、`未配对` / `已配对 <时间>`、`设备名：`、`解除配对`、`重新配对`、
`连接凭据`、`访问令牌（高级 / 回退）`、`保存令牌`、`默认工作目录`、`保存目录`、`服务器运维`、`重启服务端`、`更新服务端`、
`重载后恢复中断会话`、`删除主机`、`主机设置`（页标题）、`点主机卡片进去看…`。

删除/搬走的文案：`「连接与配对」页的「保存连接」主按钮`（拆成详情页的 保存名称 / 保存令牌 / 保存目录）、
`SectionLabel("服务器地址")` 不再是激活主机口径（改为 `detail.addresses`）、主机行内的 `改名` / `删除` 文本按钮、
`主机改名` 对话框标题（改名改成详情页的 `名称` 字段 + `保存名称`）、独立页标题 `服务器运维`（现在是详情页的段标签）。
分类副标题：`连接与配对` → `主机 / 地址 / 配对 / 令牌 / 重启与更新`
（**不能用「服务器运维」四个字**：gate B1 用这个子串判「独立运维分类还在不在」，PLAN §4）。

实跑 `check-ui.sh`（在当前工作区含 lane A 改动时）剩 2 红，都是本 lane 的结构变更导致、需 lane C 改谓词：
- `#39`：`st.probingAddresses -> "测速中…"` / `text = if (st.probingAddresses) "测速中…" else "一键测速"` /
  `text = "保存连接",` —— 地址表现在是**按主机**的 `detail.probing` / `detail.addresses`（页面里已无 `保存连接` 按钮）。
  同一脚本里 `append("已测 $total 个地址：${reachable.size} 个可达")`、`title = "自动换线选最快"`、`Icons.Outlined.Info`、
  `推荐是怎么算出来的？`、`placeholder = "添加服务器地址",`、`不带端口的 http 地址会用 :` 都仍在原位，不用改。
- `#55`：`合并页四段顺序 主机→地址(AddressSection(vm, st, addressPrefill))→配对(DevicePairingCard()→保存连接`
  —— `AddressSection` 已删（并入详情页 ②），四段顺序不再成立；建议改为断言新三层：
  `HostsSection(vm, st)` 里 `openHostSettings(`、`ConnectionSettingsPage` 里 `st.settingsHostId` 分流、
  `HostSettingsPage(` 里五段锚点、`SETTINGS_CATEGORIES` 四项。（`SettingsPage(title = "连接与配对"`、`SectionLabel("主机")`、
  `vm.selectHost(host.id)`、`SecureWindow(enabled = section == SETTINGS_SECTION_CONNECTION)` 仍全部保留。）

## 4 gate 实跑读数（`bash .pi/plans/host-settings-r1/gate.sh --lane b`）

```
PASS B1 SETTINGS_CATEGORIES 四项
PASS B1 无独立「服务器运维」分类
PASS B2 SETTINGS_SECTION_ADMIN 已删
PASS B2 AdminSettingsPage 已删
PASS B2 HostSettingsPage 存在
PASS B3 ConnectionSettingsPage 按 settingsHostId 分流到主机详情
PASS B4 HostsSection 卡片调 openHostSettings(hostId)
PASS B5 详情页五段齐全（含配对态）
PASS B6 BackHandler ≥3 层
SKIP B7 编译未跑（JAVA_HOME/ANDROID_HOME/gradlew 缺）
[host-settings-r1] FAIL=0 SKIP=1 lane=b   （退出码 77 = SKIP，不是绿）
```

B7 由 L0 统一跑 `:app:compileDebugKotlin`（本 lane 按任务书不跑 gradle）。静态断言之外的自查：
花括号/圆括号平衡（361/361、881/881）、所有 `vm.*` 与 `st.*` 名字对 lane A 落地的 `ViewModel.kt` / `Api.kt` 逐个核对过。

## 5 阴性对照（规则 30：注入坏值必红，改回即绿）

每条都是「临时改坏 `Settings.kt` → 跑 `gate.sh --lane b` → 从备份还原」，实跑结果：

| 断言 | 注入的坏值 | 结果 |
|---|---|---|
| B1 四项 | 分类表里加第 5 项 `SettingsCategory(SETTINGS_SECTION_DISPLAY, "多余分类", …)` | **红** `B1 SETTINGS_CATEGORIES 不是四项（实际 5）` |
| B1 无「服务器运维」 | 副标题改回 `主机 / 地址 / 配对 / 令牌 / 服务器运维` | **红** `B1 分类里仍有「服务器运维」` |
| B2 常量已删 | 加回 `internal const val SETTINGS_SECTION_ADMIN = "admin"` | **红** `B2 SETTINGS_SECTION_ADMIN 仍被引用` |
| B2 独立页已删 | 加回 `private fun AdminSettingsPage(...)` | **红** `B2 AdminSettingsPage 仍在` |
| B3 三层分流 | `val hostId = st.settingsHostId` → `null as String?` | **红** `B3 ConnectionSettingsPage 没有 settingsHostId 分流` |
| B4 卡片可点 | `PiClickableRow(onClick = { vm.openHostSettings(host.id) })` → `onClick = { }` | **红** `B4 HostsSection 里没有 openHostSettings(` |
| B5 锚点「访问令牌」 | 标签 `访问令牌（高级 / 回退）` → `长期令牌` | **红** `B5 详情页缺锚点「访问令牌」` |
| B5 锚点「重启服务端」 | `"重启服务端"` → `"重启"` | **红** `B5 详情页缺锚点「重启服务端」` |
| B5 配对态文案 | 徽标 `已配对 …/未配对` + 两处「已配对时只带设备令牌…」摘要 + ④ 段「只在未配对 / 回退时用」全部改写 | **红** `B5 详情页没显示配对成功与否`（单改徽标**不会**红：正文里还有「已配对时只带设备令牌」这类正常文案；gate 是子串判据，见下） |
| B6 三层返回 | 删掉 `BackHandler(enabled = inHostDetail)` 那一行 | **红** `B6 BackHandler 只有 2 个（三层返回没接）` |

副作用修正（做阴性对照时暴露的两个「假绿」并已修掉，避免注释替代码过关）：
- `ConnectionSettingsPage` 与 `HostSettingsPage` 里原本有几处**注释**含 `settingsHostId` / `访问令牌` / `默认工作目录` /
  `已配对时间` / `删除主机` / `重载后恢复中断会话`，会让 gate 的子串判据命中注释（改坏代码仍绿）。已把这些注释改写掉，
  现在这些锚点在对应函数体里**只出现在真实 UI 文案/标识符**中（上表就是改完之后的结果）。
- 唯一有意保留的多处命中：`已配对` / `未配对` 在详情页既是状态徽标也是正文说明（「已配对时只带设备令牌…」），
  所以 B5 的配对态阴性对照必须连正文一起改才会红（见上表最后第二行）。

## 6 与 PLAN 的偏差 / 需要复核的点

1. **`HostSettingsPage` 多一个默认参数**：`HostSettingsPage(vm, st, hostId, addressPrefill = "")`。PLAN 写的是三参；
   第 4 参只是把 `SettingsScreen` 已有的 `addressPrefill`（`UiState.addressPrefill`，智能推荐自动填「添加地址」框）
   透传到详情页，默认值使它仍可按三参调用。**没有改 `Ui.kt`**（`SettingsScreen` 签名保持原样）。
2. **令牌初值的读取入口**：PLAN §2.3 要求「初值 `prefs.hostTokenOf(hostId)`」，但 UI 侧没有 `Prefs` 的现成入口
   （`AppViewModel.prefs` 是 private）。本 lane 用 `remember { Prefs(LocalContext.current.applicationContext) }`
   建**只读**第二个实例取一次明文进 `rememberSaveable`（`Prefs.init` 的两次 legacy 迁移是幂等且进程内已跑过）。
   若 lane A/复核更希望「UI 不许 new Prefs」，加一个 `fun hostTokenOf(hostId: String): String` 到 `AppViewModel`
   即可一行替换（本 lane 不擅自改 `ViewModel.kt`）。
3. **`st.pairingState` 被详情页复用**：`HostDetailState` 里没有「配对中 / 配对失败」字段（PLAN 未定义），
   6 位码表单的 busy/error 状态仍取全局 `st.pairingState`（与首连页同一份）。配对**结果**（是否已配对、pairedAt、
   设备名）走 `detail.*`，所以按主机是准的；只有「正在配对…/失败原因」这一行是全局态。若要按主机隔离，需要 lane A
   在 `HostDetailState` 加字段（本 lane 不擅自动契约）。
4. **运维状态拉两次**：`openHostSettings` 已经调 `loadAdminStatusFor`，详情页 `LaunchedEffect(hostId)` 又拉一次
   （任务书要求「进页拉一次」，也保证 `hostId` 变了页面自己会刷）。若嫌重复，删页面里那行即可（不影响 gate）。
5. **删除确认按钮的文案**：沿用旧 `HostsSection` 的 `DangerTextButton("删除")`；宿主标签仍是 `删除主机`（标题 + 头部按钮）。
