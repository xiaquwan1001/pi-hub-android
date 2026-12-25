# SETTINGS-AUDIT: 安卓设置页布局审计（crossalign-r1 / A1，lane AA）

> 只读审计。设备 `MDX5T20730009849` 独占；**未改任何源码/测试**，只写本报告与 `/tmp/pi-hub-ui-crossalign/**`。
> 被测版本：**已装 0.14.2（versionCode 19）**，未重装（HEAD 0.14.3 只差附件改动，设置页代码相同，逐屏核对一致 → 无需 `build-slot`）。
> 测量口径：`adb -s MDX5T20730009849 shell uiautomator dump` 的语义节点 bounds（px）换算 dp；设备 density 530 → **1dp = 3.3125px**，
> 屏幕 `1200x2640` → 内容区宽 **362.3dp**（= 目标窄屏 360dp 档，见 §1.6）。
> **两个含凭据页（连接与地址 / 设备与配对）设了 FLAG_SECURE，`screencap` 返回 0 字节**（`Settings.kt:105` `SecureWindow`），
> 因此这两页**没有像素截屏**；改为用 uiautomator 语义 dump 按真实 px 重建「布局框图」（`set-02/03/15-*-layout-map.png`，图内注明「非截屏」）。
> 全部尺寸结论来自 dump 的 bounds（精度高于像素，见 §5.2）。

## 1 矩阵

### 1.1 逐页实测矩阵

| 页面 | 控件 | 现状锚点(Settings.kt:行) | 实测问题 | 目标规格 | 截图 |
|---|---|---|---|---|---|
| 设置首页 | 页骨架（返回键 + 标题） | Settings.kt:216 / Settings.kt:218 | 标题文字左边缘 **67.9dp**，内容行左边缘 23.8dp，页脚 20.0dp → 同屏 3 条基线 | 标题与内容同一条 20dp 内容线（TopAppBar 内 title 从 20dp 起，返回键用 48dp 槽位但标题 -8dp 补偿） | set-01-settings-home.png |
| 设置首页 | SettingsCategoryRow（6 行） | Settings.kt:180-184 | 行容器 19.9dp 起、行内文字 23.8dp（`padding(horizontal = 4.dp)`）；页脚 `Pi Hub v0.14.2` 无此 4dp → 首页内两套缩进 | 行内 padding 归零，缩进统一由骨架给（20dp）；整行 clickable 不变 | set-01-settings-home.png / set-11-home-xxlarge.png |
| 设置首页 | 分类行高度 | Settings.kt:183 | 行高 64.3dp（≥48 ✓）；xxlarge 下 82.4dp ✓ | 保持 minHeight 48dp + 自然增高 | set-11-home-xxlarge.png |
| 连接与地址 | 页标题 / SectionLabel | Settings.kt:236 | `服务器地址` 左边缘 **22.0dp**（`padding(start = 2.dp)`），正文行 20.0dp | 删掉 label 的 2dp 补偿；label 与内容同 20dp | set-02-address-layout-map.png（FLAG_SECURE，框图非截屏） |
| 连接与地址 | HostAddressRow（5 行地址） | Settings.kt:1083-1087 | 行内左边缘 **29.9dp**（icon，`padding(horizontal = 10.dp)`），文字 54.0dp；行高 48.0dp ✓；**右侧末个 IconButton 右边缘 341.4dp，行容器 342.3dp，而相邻按钮 342.3dp** → 右边缘参差 | 行容器右边缘与按钮族同一条 342.3dp(=20dp 页边距)；行内左 padding 与卡片内 14dp 对齐 | set-02-address-layout-map.png |
| 连接与地址 | 地址行两个 IconButton | Settings.kt:1105-1110（`size(30.dp)`） | 同一行两个相同控件实测宽度 **29.9dp（编辑）vs 48.0dp（删除）**（min-touch-target 只给末个补到边界）→ 点按区不一致，29.9dp < 48dp | 显式 `IconButton(Modifier.size(48.dp))` + 内层 16dp 图标；两者同宽 | set-02-address-layout-map.png |
| 连接与地址 | 添加地址行（输入框 + 「添加」） | Settings.kt:305 / Settings.kt:315 | 输入框 56.2dp 高 ✓；「添加」TextButton 实测 **40.2dp 高、58.0dp 宽**（< 48dp） | 表单行内的次按钮统一 48dp 高（`heightIn(min = 48.dp)`） | set-02-address-layout-map.png |
| 连接与地址 | 端口行（label + PortField + 说明） | Settings.kt:343-353 / Settings.kt:344 / Settings.kt:432 | 常态：label 20.0dp、PortField 110.0dp 宽 56.2dp 高、说明 187.8dp 起 —— 一行勉强放下；**xxlarge 下说明换 3 行（高 70.0dp），PortField 62.5dp 高，label 与控件基线错开 ~9dp** | 说明文字改为控件下方整行（不与控件同行）；label 用 4dp 栅格列宽（40dp）而不是硬编码 48dp | set-02-address-layout-map.png / set-15-address-xxlarge-layout-map.png |
| 连接与地址 | 保存并连接（主按钮） | Settings.kt:393-400 | `fillMaxWidth().height(48.dp)`、shape 14dp、16sp ✓ 达标 | 唯一主按钮样式（PrimaryButton） | set-02-address-layout-map.png |
| 连接与地址 | 智能推荐连接地址（ReachSuggestionSection） | Settings.kt:458-465 / Settings.kt:492 | 「智能推荐连接地址」TextButton 40.2dp 高；每条候选块 `padding(vertical = 6.dp)` 自成一段，与上/下正文间距 6/10/16 混用 | 候选卡统一 `PiRow`/卡片容器 + 段间距 token（8/16） | set-02-address-layout-map.png |
| 设备与配对 | DevicePairingCard 头 / 摘要行 | Settings.kt:1163-1168 / Settings.kt:1171 | 卡内文字两条基线：卡片标题 **55.8dp**（icon 15dp + spacer 7dp）、摘要行 **33.8dp** → 同一张卡片内 22dp 错位 | 卡内首行与后续行同一条内边距线（14dp），icon 用 16dp 槽位不额外挤出行首缩进 | set-03-pairing-layout-map.png |
| 设备与配对 | 重新配对 / 解除本机配对 | Settings.kt:1207-1212 | 两个 TextButton 均 48.0dp 高 ✓，左 33.8dp / 右止 328.5dp（卡内边距 14dp ✓） | 保留；抽 `DangerTextButton` 只封装红色语义 | set-03-pairing-layout-map.png |
| 设备与配对 | 访问令牌 / 默认工作目录（Field） | Ui.kt:689 | 用 `Field()`：label 22.0dp（含 start=2dp）+ 输入框全宽 322.4dp、56.2dp 高 ✓；但页面里同时存在**卡片组（33.8dp）与裸 Field 组（22.0dp）两种行首** | 页面统一「分组卡片」或统一「裸行」，不许一张卡 + 两行裸字段混排 | set-03-pairing-layout-map.png |
| 设备与配对 | 配对按钮（PairCodeForm） | Settings.kt:1264-1270 | 与主按钮**不同族**：无 `height`、shape **12dp**、字号 14sp（主按钮 48dp/14dp/16sp） | 并入 PrimaryButton（唯一 48dp/14dp 圆角/16sp） | set-03-pairing-layout-map.png |
| 显示 | SectionLabel vs chips vs 说明 | Settings.kt:236 / Settings.kt:646 | `主题` 22.0dp、chips 19.9dp、说明 19.9dp → 同页 2 条基线 | label 与内容同 20dp（删 2dp） | set-04-display.png |
| 显示 | 字号档位 chip 行（横滑） | Settings.kt:692 | 常态 5 个 chip 恰好吃满（末 chip 右边缘 333.6dp ✓）；**xxlarge 下末 chip「特大+」右边缘 362.3dp，越过 342.3dp 页边距 20dp，压到屏幕物理边** | chip 行 `contentPadding(end = 20.dp)` 保留页边距，右端不越线 | set-09-display-xxlarge.png |
| 数据与缓存 | SessionCacheSection | Settings.kt:1298-1302 | 页面**首元素是 HorizontalDivider**（`Settings.kt:1299`），紧跟页标题 8dp → 标题下立刻一条横线，与其他页无此线不一致；其余行首 19.9dp 齐 |  divider 归入「分组卡」或删除；页首统一 12dp 空白 | set-05-data.png |
| 数据与缓存 | 自动清理 chip 行 | Settings.kt:1322 | 常态末 chip 右止 309.4dp ✓；xxlarge 下末 chip 越线到 **362.3dp**（同 §显示） | 同 chip 行右 contentPadding | set-12-data-xxlarge.png |
| 数据与缓存 | 已缓存 … + 立即清理 | Settings.kt:1349 | 文字 245.4dp + 按钮 48.0dp 高 ✓；xxlarge 下文字 221.3dp、按钮 101.1dp 高仍 48dp ✓ | 保持（唯一达标的次按钮） | set-12-data-xxlarge.png |
| 服务器运维 | AdminStatusCard 整体 | Settings.kt:861-866 | 卡片 `border + RoundedCornerShape(14.dp)`、内 `padding(14.dp)`；与配对卡结构逐字重复但常量不同（`spacedBy(6)` vs `spacedBy(8)`） | 抽 `PiCard(spacing = 8.dp)` 唯一实现 | set-06-admin.png |
| 服务器运维 | AdminRow 标签列 | Settings.kt:910-911 | 标签列硬编码 `width(72.dp)`；xxlarge 下 4 字标签实测占满 72.2dp（0 余量），值列被压到 222.5dp → 「监听」值换 **3 行（105.1dp）**、「重启方式」换 2 行 | 标签列改 `widthIn(min = 72.dp)` + 值列换行；或窄屏/大字号改上下两行 | set-06-admin.png / set-10-admin-xxlarge.png |
| 服务器运维 | 中断会话列表 | Settings.kt:893-900 | 会话标题**无 maxLines**：单条实测 **169.1dp（7 行）**，把状态卡撑成一堵字墙（见截图） | `maxLines = 1` + ellipsis，或 `maxLines = 2` + 「查看全部」 | set-06-admin.png |
| 服务器运维 | 重启服务端 / 更新服务端 | Settings.kt:813-825 | 两个**裸 Button + 固定无 height**（视觉 40dp，触摸区靠 min-target 补到 48dp）；主按钮族应是 48dp；两个按钮并排各 118.6dp、间距 10dp（非 8/16 栅格） | 主/次按钮统一 48dp 高，间距 8dp，左对齐 20dp | set-08-admin-buttons.png |
| 服务器运维 | 「重载后恢复中断会话」开关行 | Settings.kt:793-808 | 行首 19.9dp ✓、Switch 右止 342.3dp ✓、文本 262.3dp 宽（换 2 行）→ 达标，可作为行栅格参考实现 | 抽 `ToggleRow(title, caption, checked)` 复用 | set-06-admin.png |
| 关于与教程 | 本版更新内容行 | Settings.kt:971-974 | `padding(vertical = 10.dp)` → 行高 48.0dp；关于行/教程行用 `vertical = 12.dp` → 48.3dp：同行族两种内边距 | 行内边距统一 12dp（minHeight 48dp） | set-07-about.png |
| 关于与教程 | AboutEntryRow / TutorialEntryRow | Settings.kt:1032-1036 / Settings.kt:1051-1055 | 行文字左边缘 **19.9dp**，与首页分类行（23.8dp）不一致；两行代码 6 行几乎逐字重复 | 抽 `NavRow(title, trailingText, onClick)` 一份 | set-07-about.png |
| 关于与教程 | 展开后的更新条目 | Settings.kt:988-993 | 条目 `lineHeight = 17.sp`、无缩进层级（`·` 前缀代替缩进）→ xxlarge 下条目与标题同左边缘，层级不可辨 | 列表项缩进 12dp + 首行悬挂缩进 | set-13-about-expanded.png |
| 抽屉入口 | 「服务器设置」行 | Ui.kt:3719-3727 | 语义 bounds `[0,2468][1034,2486]`，行高被窗口底部裁到 **18px**；截图显示该行贴屏幕底边、无下留白 | 抽屉底部行加 `navigationBarsPadding()`，与设置页骨架同口径 | set-14-drawer-entry.png |

### 1.2 左边缘对齐线（这是「缩进不一」的量化答案）

一次普通字号扫描，设置页共出现 **9 条不同的文字左边缘基线**（dp）：

| 左边缘 | 来源 | 锚点 |
|---|---|---|
| 20.0 | `SettingsPage` 页边距 20dp（页脚、数据页、运维页正文、关于页各行、按钮） | Settings.kt:216 |
| 22.0 | `SectionLabel` 的 `start = 2.dp`；`Field` 的 label；手写说明文字 | Settings.kt:236, Ui.kt:702 |
| 23.8 | `SettingsCategoryRow` 的 `horizontal = 4.dp` | Settings.kt:183 |
| 32.0 | `TextButton` / `IconButton` 的内容内缩（全部测速、智能推荐、返回图标） | Settings.kt:357, Settings.kt:460 |
| 33.8 | 卡片内 14dp（AdminRow label、配对卡摘要行） | Settings.kt:866, Settings.kt:1168 |
| 35.9 | `OutlinedTextField` 内部 16dp、`FilterChip` 内部（添加地址、chips） | Settings.kt:305, Settings.kt:646 |
| 54.0 | 地址行 icon 16dp + 8dp 后 | Settings.kt:1096 |
| 55.8 | 配对卡标题（icon 15dp + spacer 7dp） | Settings.kt:1171 |
| 67.9 | 二级页标题（48dp IconButton 之后） | Settings.kt:218 |

**目标：文字左边缘只允许 3 条** —— 内容线 20dp、卡片/分组内容线 34dp(=20+14)、地址行文本线 54dp（仅 HostAddressRow，且由 20+10+16+8 显式推导）。其余全部归零（删 `start = 2.dp`、`horizontal = 4.dp`、`10.dp`）。

### 1.3 组件重复实现清单（现状有几套写法）

| 组件族 | 现有套数 | 位置 | 拟抽 composable（签名） |
|---|---|---|---|
| 表单行（label + 输入框） | **5 处 / 4 种排布** | `Field` Ui.kt:689（label 13sp + 16dp 内缩、56dp 高）；添加地址行 Settings.kt:305（Row + weight(1f) + 次按钮）；行内编辑 Settings.kt:262（Row + weight + 保存 + 取消）；端口行 Settings.kt:343（硬编码 48dp 标签列 + 110dp 固定宽）；配对码 Settings.kt:1247（22sp 居中 + letterSpacing 6sp） | `PiFieldRow(label: String?, value, onChange, placeholder, secret = false, leadingLabelWidth: Dp? = null, trailing: @Composable (() -> Unit)? = null)`；`PiTextField(value, onChange, singleLine, mono, textAlign)` 一份，`PortField` 复用它的 `width(110.dp)` 变体 |
| 主按钮 | **3 种 / 4 处** | 48dp+14dp+16sp：Settings.kt:393、Settings.kt:625（**逐字重复**）；fillMaxWidth+12dp+14sp+无 height：Settings.kt:1264；intrinsic+12dp+14sp：Settings.kt:813 | `PrimaryButton(text: String, onClick, enabled = true, loading = false, modifier = Modifier)`（内部 `heightIn(min = 48.dp)` + `RoundedCornerShape(14.dp)` + 16sp）；`SecondaryButton(...)` 同参数（`containerColor = c.surfaceVariant`） |
| 次按钮（TextButton） | **19 处，字号 12/13/14 三种，颜色 2 种（默认 primary / 显式 secondary）** | Settings.kt:275,282,315,357,460,465,526,532,536,540,747,783,954,956,1154,1160,1207,1211,1349 | `PiTextButton(text, onClick, enabled, tone: Tone = Primary)`，字号唯一 13sp，`heightIn(min = 48.dp)` |
| 危险按钮 | **3 处，均「TextButton + 红字」** | 确认重启 Settings.kt:954；解除本机配对 Settings.kt:1211；解除配对确认 Settings.kt:1154 | `DangerTextButton(text, onClick)`（只封装 `color = c.danger`，**不改填充语义**，见 §4.1） |
| 说明文字 / caption | **3 套**（11sp+lineHeight15+start2dp；12sp+lineHeight17+start2dp；12sp+无 lineHeight） | Settings.kt:331,338,375,474,478,488 / Settings.kt:1160 附近 / Settings.kt:861 内多处 | `HintText(text, tone: Tone = Secondary, modifier)`；字号 12sp、lineHeight 17sp、无额外缩进 |
| 可点整行（导航行） | **5 处 / 4 种内边距** | 分类行 Settings.kt:180-184（h4/v12）；本版更新内容 Settings.kt:971-974（v10）；AboutEntryRow Settings.kt:1032-1036（v12）；TutorialEntryRow Settings.kt:1051-1055（v12，逐字重复）；HostAddressRow Settings.kt:1083-1087（h10/v8） | `NavRow(title, subtitle: String? = null, trailingText: String? = null, onClick)` + `PiClickableRow(Modifier.defaultMinSize(minHeight = 48.dp))` |
| 卡片容器 | **2 处**（结构相同常量不同） | AdminStatusCard Settings.kt:861-866（`spacedBy(6)`）；DevicePairingCard Settings.kt:1163-1168（`spacedBy(8)`） | `PiCard(padding: Dp = 14.dp, spacing: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit)` |
| 横滑 chip 行 | **3 处逐字重复** | Settings.kt:646（主题）、Settings.kt:692（字号）、Settings.kt:1322（清理档位） | `ChipRow(contentPadding: PaddingValues = PaddingValues(horizontal = 0.dp))`：统一 `horizontalScroll + spacedBy(8.dp) + 右端 20dp contentPadding` |
| 开关行 | **4 处** | 自动选最快 Settings.kt:358-366；跟随系统（字号）Settings.kt:680-687；本地缓存 Settings.kt:1302-1317；重载后恢复 Settings.kt:793-808 | `ToggleRow(title, caption: String? = null, checked, onCheckedChange, enabled = true)` |
| 文本字号 / 间距 token | 字号 **8 种 sp**（10/11/12/13/14/15/16/17，共 101 处 `fontSize =`）；竖向 Spacer **9 种**（2/6/8/10/12/14/16/20/32，32 处）；横向 Spacer **5 种**（4/6/7/8/10，15 处）；圆角 **3 种**（12dp×12、14dp×6、6dp×1） | Settings.kt 全文 | `SettingsDimens`：`PageMargin=20.dp`、`CardPadding=14.dp`、`RowMinHeight=48.dp`、`Gap={4,8,16}.dp`、`Radius={12,14}.dp`；字号 token `Caption=12 / Body=13 / Title=14 / SectionLabel=13 / Header=17` |

### 1.4 目标规格（可直接实现，不得放宽）

1. **页边距**：唯一 20dp（`SettingsDimens.PageMargin`）；滚动容器内**只允许一层**水平 padding（禁止「骨架 20dp + 页面内再 4/10dp」）。
2. **行栅格**：三种列型 —— `Label`（宽 40dp、右对齐或左对齐固定）、`Control`（吃剩余、`weight(1f)`）、`Wide`（全宽 322.4dp@362dp 屏）。同一页内所有行首对齐同一条内容线；说明文字**永远在控件下方**，不与控件同行（解决 §2-3 的端口行 3 行挤压）。
3. **按钮族**：主 / 次 / 危险三类，高度一律 `heightIn(min = 48.dp)`；圆角 14dp（主）/12dp（次）；主按钮文案 16sp、次 13sp；页底主按钮 `fillMaxWidth()`，行内次按钮 intrinsic；同类按钮并排间距 8dp。
4. **可点行最小高度 48dp**：所有 `.clickable` 行 `defaultMinSize(minHeight = 48.dp)`；行内 IconButton 一律 `size(48.dp)`（图标 16–18dp），**禁止 30dp**。
5. **说明文字换行规则**：`maxLines` 不限、`lineHeight = 17.sp`、宽度受父容器约束（不给 `width()`）；错误/长文案换行时**不得改变同行控件的宽度**；会话标题类动态文本一律 `maxLines = 1 + TextOverflow.Ellipsis`（唯一例外：可展开的说明卡 `maxLines = 3`）。
6. **二级页骨架**：返回键 + 标题同一顶部基线（标题与内容同 20dp 内容线）；每页只有一个 `verticalScroll`；页首 12dp 空白、页尾 32dp；页首不出现裸 `HorizontalDivider`。
7. **间距刻度**：只允许 4/8/16/24dp（`Gap` token）；段内 4–8dp、段间 16dp、页间 24dp。
8. **字号刻度**：只允许 12/13/14/16/17/22sp 六个值；删除 10sp、11sp、15sp 混用。

### 1.5 `check-settings.sh` 静态不变量候选（≥5，全部可 grep 判定）

| # | 不变量 | 判据（`rg`/`grep`） | 现状值 |
|---|---|---|---|
| S1 | `Settings.kt` 内 `padding(horizontal = ...)` 只允许 1 处（骨架 20dp） | `rg -c 'padding\(horizontal = ' Settings.kt` ≤ 1 且值集合 ⊆ {`20.dp`} | 3 处（Settings.kt:183,216,1087）→ FAIL |
| S2 | 不允许 2dp 补偿缩进：`padding(start = 2.dp)` 计数为 0 | `rg -c 'start = 2\.dp' Settings.kt` == 0 | 7 处 → FAIL |
| S3 | `Settings.kt` 内不直写 `OutlinedTextField(`（只允许 `Field`/`PiTextField`） | `rg -c 'OutlinedTextField\(' Settings.kt` == 0（`PortField` 改为调 `PiTextField`） | 4 处（262/305/417/1247）→ FAIL |
| S4 | 不直写 `Button(`：只允许 `PrimaryButton(`/`SecondaryButton(`/`DangerTextButton(` | `rg -c '^\s+Button\(' Settings.kt` == 0 | 5 处（393/625/813/820/1264）→ FAIL |
| S5 | 所有按钮显式最小高：`heightIn(min = 48.dp)` 计数 ≥ 主按钮调用数，且 `rg -c 'Button\(' + TextButton 数 == 封装 count` | `rg -c 'heightIn\(min = 48\.dp\)' Settings.kt` ≥ 8 | 0 → FAIL |
| S6 | 字号集合受控：`fontSize = NN.sp` 的取值 ⊆ {12,13,14,16,17,22} | `rg -o 'fontSize = [0-9]+\.sp' Settings.kt \| sort -u` | 含 10/11/15 → FAIL |
| S7 | 竖向间距受控：`Spacer(Modifier.height(N.dp)` 的 N ⊆ {4,8,16,24,32} | 同上 | 含 2/6/10/12/14/20 → FAIL |
| S8 | 二级页骨架唯一：`verticalScroll(` 计数 == 1，且 `SettingsPage(` 调用数 == 6+1 | `rg -c 'verticalScroll\(' Settings.kt` == 1 | 1 ✓（可作正向断言） |
| S9 | 可点行必带最小高：`.clickable` 计数 == `defaultMinSize(minHeight = 48.dp)` 所在行上下文计数 | `rg -c '\.clickable' Settings.kt` == `rg -c 'NavRow\(\|PiClickableRow\('` | 5 vs 0 → FAIL |
| S10 | 不出现裸 `size(30.dp)` 的 IconButton | `rg -c 'Modifier\.size\(30\.dp\)' Settings.kt` == 0 | 2 处（1105/1109）→ FAIL |
| S11 | chip 行唯一实现：`horizontalScroll(` 计数 == 1（在 `ChipRow` 内） | `rg -c 'horizontalScroll\(' Settings.kt` == 1（import 行除外） | 3 处（646/692/1322）→ FAIL |
| S12 | 卡片唯一实现：`border(1.dp` + `RoundedCornerShape(14.dp)` 字面量只出现在 `PiCard` 内 | `rg -c 'border\(1\.dp' Settings.kt` == 1 | 2 处（864/1166）→ FAIL |

> 建议 `check-settings.sh` 采用「S1–S7、S9–S12 必须为 0 违规 + S8 正向断言」，并把本表写成脚本内的 `check()` 数组；`--selftest` 用一份好样本（含 `PiCard`/`ChipRow` 的实现文件）验证不误红。

### 1.6 窄屏与特大字号复测记录（问题 3）

- **窄屏**：`adb -s MDX5T20730009849 shell wm size` → `Physical size: 1200x2640`（无 override），`wm density` → `530` ⇒ 内容宽 **362.3dp**，已落在 A1 的 360dp 目标档，**因此全程未改 `wm size`**（收尾核实仍为 `Physical size: 1200x2640`）。
- **特大字号**：用 **App 自身档位**（`显示 → 字号 → 关闭「跟随系统」→ 特大+`），系数 `Type.kt:20` = **1.45×**（不是系统 `font_scale`；系统值全程 `1.0` 未改，收尾复核 `settings get system font_scale` = `1.0`）。
  收尾已把字号切回「跟随系统」（复核：显示页 chip 行消失、文字行高回到 24.2dp）。
- **换行 / 截断 / 半宽控件清单（xxlarge 实测）**：
  1. 连接与地址 · 添加地址输入框：**105.1dp 高**（常态 56.2dp），placeholder 换 2 行（73.1dp）——`singleLine = true` 只管 value 不管 placeholder（Settings.kt:305）。
  2. 连接与地址 · 端口行说明：**3 行 70.0dp**，把 PortField 挤在同一行（Settings.kt:343-353）。
  3. 服务器运维 · 监听值：**3 行 105.1dp**；重启方式 2 行；标签列 72dp 满宽无余量（Settings.kt:910）。
  4. 服务器运维 · 中断会话条目：常态 169.1dp / 7 行（Settings.kt:893）。
  5. 显示 / 数据与缓存 · chip 行末 chip：右边缘 **362.3dp 越 20dp 页边距**（Settings.kt:692 / Settings.kt:1322）。
  6. 设备与配对 · 摘要行「已配对 · ELS-AN00 · …」+ 时间：150.9 + 143.7 = 294.6dp，**恰好等于卡内可用宽 294.6dp，零间隙**（Settings.kt:1190-1205）——再大 1 档即碰撞/省略。
  7. 设备与配对 · 已配对说明：2 行 74.3dp（可接受，但行首 22.0dp 与卡内 33.8dp 不一致）。

## 2 问题清单

每条：现象 → 锚点 → 影响 → 建议 → 验收。

1. **缩进九条线（根因）**
   现象：同一 App 设置页出现 9 条文字左边缘（20.0/22.0/23.8/32.0/33.8/35.9/54.0/55.8/67.9 dp，见 §1.2）。
   锚点：`Settings.kt:236`（`start = 2.dp`）、`Settings.kt:183`（`horizontal = 4.dp`）、`Settings.kt:218`（标题在 48dp 图标之后）、`Settings.kt:1087`（`horizontal = 10.dp`）。
   影响：用户主观感受「缩进不一/视觉混乱」的直接来源；重排成本也很高（每加一行都要选一条线）。
   建议：删掉所有 2dp/4dp/10dp 补偿；`SectionLabel` 与 `Field` 的 label 归零；标题改 `TopAppBar` 让 title 从 20dp 内容线起；`HostAddressRow` 的 10dp 并入 14dp 卡片内边距。
   验收：S1、S2 不变量 = 0；截图对比左边缘只有 20/34/54 三条。
   证据：set-01-settings-home.png（页脚 20dp vs 行 23.8dp vs 标题 67.9dp 肉眼可辨）。

2. **按钮三族不统一 + 两处主按钮逐字重复**
   现象：主按钮 48dp/14dp/16sp（Settings.kt:393、Settings.kt:625），配对按钮 40dp/12dp/14sp（Settings.kt:1264），运维两按钮 40dp/12dp/14sp/intrinsic（Settings.kt:813、Settings.kt:820），次按钮 19 处字号 12/13/14 混杂。
   锚点：Settings.kt:393、Settings.kt:625、Settings.kt:813、Settings.kt:1264。
   影响：同一屏出现 3 种按钮高度，点按手感与视觉权重不一致；A1 明确要求「输入框与主/次按钮同族」。
   建议：抽 `PrimaryButton/SecondaryButton/PiTextButton/DangerTextButton`，内部 `heightIn(min = 48.dp)` + 统一 shape/字号（§1.3）。
   验收：S4、S5 = 0；真机每页按钮高度均 ≥48dp（uiautomator 复核 clickable 高度）。
   证据：set-08-admin-buttons.png（两个 118.6dp 宽、40dp 视觉高的小按钮）、set-06-admin.png。

3. **端口行：说明文字与控件同行 → xxlarge 下 3 行挤压**
   现象：常态勉强一行（label 48 + PortField 110 + 10 + 说明 154.6dp）；xxlarge 下说明变 **3 行 70dp**，控件 62.5dp，label 与控件基线错开约 9dp。
   锚点：`Settings.kt:343-353`（`Text("端口", Modifier.width(48.dp))`）、`Settings.kt:432`（`width(110.dp)`）。
   影响：A1「长说明不许把同行控件挤成多行或半宽」直接违反。
   建议：说明下沉为控件下方 `HintText`；label 列改 `widthIn(min = 40.dp)`；`PortField` 宽度保留 110dp（见 §4.1，不改）。
   验收：xxlarge 下端口行高度 ≤ 常态 +8dp，说明单行或双行且不与控件同行；截图对比。
   证据：§1.6 第 2 条（dump-11-address-xxlarge.xml）。

4. **监听/重启方式值列被 72dp 标签列压成 3 行**
   现象：`AdminRow` label `width(72.dp)` 硬编码；xxlarge 下「监听」值 105.1dp（3 行），「重启方式」2 行（70dp）。
   锚点：`Settings.kt:910-911`。
   影响：状态卡在特大字号下变成窄条文字流；label 列在大字号下 0 余量（72.2dp 实测满宽）。
   建议：`widthIn(min = 72.dp)` + `weight` 值列；或窄屏/大字号时切换为上下两行（`PiRowStacked`）。
   验收：xxlarge 下每个 AdminRow ≤ 2 行且 label 不被截断。
   证据：set-10-admin-xxlarge.png、dump-14-admin-xxlarge.xml。

5. **中断会话条目无 maxLines → 单条 169dp 撑爆状态卡**
   现象：`status.interrupted.take(5)` 直接把标题全文渲染，实测单条 **169.1dp（7 行）**，整卡高 1000dp+。
   锚点：`Settings.kt:893-900`。
   影响：状态卡从「速览」变成「阅读器」，用户找不到下面的开关与按钮（§set-06-admin.png 中按钮几乎被推出屏）。
   建议：`maxLines = 1` + `TextOverflow.Ellipsis`（点击进会话详情）。
   验收：任意会话标题下卡内单条高度 == 一行（≈24.2dp@normal）。
   证据：set-06-admin.png。

6. **chip 行右端越过页边距（正规/特大字号）**
   现象：xxlarge 下「特大+」「30 天未用」末 chip 右边缘 **362.3dp**（屏幕物理边），超页边距 20dp；常态末 chip 333.6/309.4dp 才对齐。
   锚点：`Settings.kt:692`、`Settings.kt:1322`、`Settings.kt:646`（三处 `horizontalScroll` 无 contentPadding）。
   影响：末 chip 贴边（无视觉呼吸），且与同页其他行的 342.3dp 右边缘不一致。
   建议：`ChipRow` 统一 `contentPadding = PaddingValues(end = 20.dp)`（配合骨架 0 内 padding 的方案）。
   验收：任意字号下 chip 行末元素右边缘 ≤ 342.3dp。
   证据：set-09-display-xxlarge.png、set-12-data-xxlarge.png。

7. **输入框 placeholder 在 xxlarge 下换行 → 输入框从 56.2dp 涨到 105.1dp**
   现象：添加地址行 field 高度 105.1dp，内部 placeholder 2 行（73.1dp）。
   锚点：`Settings.kt:305-312`（`singleLine = true` 但 `placeholder` 无 maxLines）。
   影响：一行变两行高，输入框与右侧「添加」按钮高度失配；这一行也是「控件跨行」的用户可见来源。
   建议：`placeholder = { PiPlaceholder(text, maxLines = 1, overflow = Ellipsis) }`。
   验收：xxlarge 下所有 OutlinedTextField 高度 ≤ 62.5dp（单行 + 大字号留白）。
   证据：dump-11-address-xxlarge.xml（`[66,1471][885,1576]` 高 105.1dp）。

8. **地址行尾部图标：30dp 按钮 + 右侧参差**
   现象：编辑 IconButton 宽 **29.9dp**、删除 IconButton 宽 **48.0dp**（同款控件两种点按区）；行右止 341.4dp vs 相邻按钮 342.3dp。
   锚点：`Settings.kt:1105-1110`（`Modifier.size(30.dp)`）。
   影响：<48dp 点按区（A1 硬指标）；右侧对齐线参差 1dp 级误差在暗色高对比下可辨。
   建议：`IconButton(Modifier.size(48.dp))`，图标 16dp；行右 padding 归零。
   验收：S10 = 0；两个图标点击区实测 48×48dp。
   证据：dump-02-address.xml / dump-11-address-xxlarge.xml。

9. **配对卡内两条基线（55.8dp vs 33.8dp）**
   现象：卡标题行有 15dp icon + 7dp spacer，第二行起 0 icon → 卡内 22dp 错位。
   锚点：`Settings.kt:1171`（`Spacer(Modifier.width(7.dp))`）、`Settings.kt:1168`（`padding(14.dp)`）。
   影响：同一卡片内两段文字不共线，是「对齐不一致」的典型样例。
   建议：卡内统一 14dp 内边距，icon 用 16dp 方形槽位并让所有行从同一 x 起（icon 只在标题行，摘要行加等宽 spacer 或直接取消 icon）。
   验收：卡内所有文本左边缘相同（1dp 容差）。
   证据：dump-03-pairing.xml（185 vs 112 px）、dump-12-pairing-xxlarge.xml。

10. **关于页两种行内边距 + 与首页分类行不同缩进**
    现象：更新内容行 `vertical = 10.dp`（48.0dp 高）、关于/教程行 `vertical = 12.dp`（48.3dp）；关于/教程行文字 19.9dp，而分类行文字 23.8dp。
    锚点：`Settings.kt:971-974`、`Settings.kt:1032-1036`、`Settings.kt:1051-1055`。
    影响：三个「可点导航行」三套写法，实现 lane 无从对齐。
    建议：抽 `NavRow(...)`，行内 `vertical = 12.dp`，左边缘 == 内容线。
    验收：S9 = 0；关于页三行高度差 ≤ 0.5dp。
    证据：set-07-about.png、set-13-about-expanded.png。

11. **数据与缓存页首一条裸分割线**
    现象：`SessionCacheSection` 以 `HorizontalDivider` 开头（Settings.kt:1299），紧跟页标题 8dp 空白 → 标题下立刻一条横线；其他 5 个二级页没有。
    锚点：`Settings.kt:1299`。
    影响：二级页骨架外观不一致（同一骨架却有两种首屏）。
    建议：把分割线并入「分组卡片」头部，或页首统一 12dp 空白 + 无分割线。
    验收：二级页骨架截图两两对比首元素一致。
    证据：set-05-data.png。

12. **抽屉底部「服务器设置」入口行贴边被裁**
    现象：语义 bounds `[0,2468][1034,2486]`（可视高 18px），截图显示该行紧贴屏幕底边。
    锚点：`Ui.kt:3719-3727`、`Ui.kt:3721`（`.clickable { onSettings() }` 无 `navigationBarsPadding`）。
    影响：设置入口可点区被系统手势区侵占（复核后仍能点到，但边缘体验差）。
    建议：抽屉底部行加 `navigationBarsPadding()` + `defaultMinSize(minHeight = 48.dp)`。
    验收：该行语义高度 ≥ 48dp（≈159px），且与屏幕底边留出导航栏高度。
    证据：set-14-drawer-entry.png、dump-14-drawer.xml。

13. **按钮并排间距 / 段间距无刻度**
    现象：竖向 Spacer 9 种取值（2/6/8/10/12/14/16/20/32）、横向 5 种（4/6/7/8/10）；运维两按钮间距 10dp。
    锚点：`Settings.kt` 全文（如 `Settings.kt:819` `Spacer(Modifier.width(10.dp))`、`Settings.kt:302` `height(6.dp)`）。
    影响：垂直节奏不稳（同类段落间距 6/8/10/14 混用），是「视觉混乱」的第二个来源。
    建议：`SettingsDimens.Gap` = {4,8,16,24}；段内 4，行间 8，段间 16，页间 24。
    验收：S7 = 0。
    证据：set-05-data.png / set-06-admin.png 段间距肉眼不一致。

14. **说明文字三套（字号/行高/缩进）**
    现象：11sp+15sp+2dp、12sp+17sp+2dp、12sp+17sp+0dp 三种并存在同一页。
    锚点：`Settings.kt:331`、`Settings.kt:338`、`Settings.kt:375`、`Settings.kt:478`。
    影响：同一页「说明文字」看起来像三个层级；11sp 在 1.45× 下是 15.95sp，接近正文 13sp，层级混乱。
    建议：`HintText` 单一实现（12sp/17sp/无缩进）；需要强调用 tone（Secondary/Warn/Danger）而非字号。
    验收：S6 = 0（字号集合受控）。
    证据：dump-02-address.xml、dump-11-address-xxlarge.xml。

## 3 P0/P1

**P0（影响可用性 / 违反 A1 硬指标，必须在重排中修掉）—— 5 条**

| id | 问题 | 关键锚点 | 判据 |
|---|---|---|---|
| P0-1 | 端口行说明与控件同行 → xxlarge 3 行挤压、基线错位 | Settings.kt:343-353 | 同行控件被挤成多行（A1 明文禁止） |
| P0-2 | 中断会话条目无 maxLines，单条 169.1dp / 7 行撑爆状态卡 | Settings.kt:893-900 | 「长文案换行不挤压控件」被反例击穿；关键按钮被推出首屏 |
| P0-3 | 地址行 IconButton 29.9dp（<48dp 点按区）且同款两控件宽度 29.9 vs 48.0 | Settings.kt:1105-1110 | A1「所有可点击行最小高度 48dp」 |
| P0-4 | 按钮三族混用（48dp/14dp/16sp vs 40dp/12dp/14sp），主按钮两处逐字重复 | Settings.kt:393, 625, 813, 1264 | A1「输入框与主/次按钮同族」「各样式唯一」 |
| P0-5 | 添加地址输入框在 xxlarge 下 105.1dp（placeholder 换行） | Settings.kt:305-312 | A1「不许把控件挤成多行/半宽」 |

**P1（一致性 / 观感 / 未来易错）—— 9 条**

| id | 问题 | 关键锚点 |
|---|---|---|
| P1-1 | 9 条左边缘基线（2dp/4dp/10dp 补偿缩进） | Settings.kt:236, 183, 218, 1087 |
| P1-2 | chip 行末元素越过 20dp 页边距（xxlarge 下 362.3dp） | Settings.kt:646, 692, 1322 |
| P1-3 | AdminRow 72dp 硬编码标签列 → 大字号值列 3 行 | Settings.kt:910-911 |
| P1-4 | 配对卡内 22dp 基线错位（icon+7dp spacer） | Settings.kt:1171 |
| P1-5 | 关于页导航行 4 套内边距 / 两套缩进 | Settings.kt:973, 1032, 1051 |
| P1-6 | 数据与缓存页首裸分割线（骨架不一致） | Settings.kt:1299 |
| P1-7 | 抽屉底部「服务器设置」行贴边/被裁 | Ui.kt:3721 |
| P1-8 | 间距与字号无刻度（9 种竖向 spacer、8 种字号） | Settings.kt 全文 |
| P1-9 | 说明文字三套写法（11/12sp × 15/17sp × 有无 2dp） | Settings.kt:331, 338, 375, 478 |

> 计数：**P0 = 5，P1 = 9，合计 14 条**。§2 保留 14 条对应明细（1↔P1-1，2↔P0-4，3↔P0-1，4↔P1-3，5↔P0-2，6↔P1-2，7↔P0-5，8↔P0-3，9↔P1-4，10↔P1-5，11↔P1-6，12↔P1-7，13↔P1-8，14↔P1-9）。

## 4 不改/风险

### 4.1 不要动（有意为之，实现 lane 过度重排会破坏语义）

1. **`PortField` 与地址编辑共用一份实现**（`Settings.kt:410-433`，`internal`，首连页也调）：`width(110.dp)`、数字键盘、`take(5)` 截断、非法输入不落盘 —— 都是刻意行为，**不要为了「全宽统一」把它改成 `fillMaxWidth()`**，也不要合并进 `Field`（Field 有 secret 眼睛与 password 键盘）。
2. **危险色语义**：`c.danger` 只用于「删除地址 / 解除配对 / 确认重启 / 不可用原因 / 缓存开关被关」等不可逆或错误提示（`Settings.kt:954`、`Settings.kt:1211`、`Settings.kt:1154`、`Settings.kt:351`）。**不要**把危险按钮改成红底填充（本 App 的危险操作一律「TextButton + 红字」），也不要给普通次按钮套 danger 色。
3. **设置首页分类行整行 clickable**（`Settings.kt:180-184`）：点行任意位置进二级页是对的（rip 目标齐整 + 高度 64.3dp），右侧 `ChevronRight` 是**装饰不是按钮**，不要加独立点击或改成 trailing IconButton。
4. **二级页不用 `TopAppBar` 的现状**（`Settings.kt:218` 自绘 Row）：可以改，但必须保住 `BackHandler` 两级返回（`Settings.kt:107-108`：首页→聊天、二级页→首页）与 `statusBarsPadding/navigationBarsPadding`；**不要引入 material3 TopAppBar 的 elevation/滚动行为**（会把固定返回键变成可滚走）。
5. **FLAG_SECURE 只在「连接与地址 / 设备与配对」两页**（`Settings.kt:99-105`）：这两页**截图必黑/0 字节**不是 bug，是安全设计；实现 lane 与 V lane 都不要为了「截图」去掉 secure 标志。
6. **已配对时隐藏 6 位码输入框**（`Settings.kt:1215-1225`，F4 设计）：不要为了「表单整齐」恢复常显输入框。
7. **三处横滑 chip 行不换行**（字号 5 档 / 主题 3 档 / 清理 3 档）：窄屏必须横滑，**不要改 FlowRow**（会改变底栏 chip 的既定口径，`Settings.kt:691` 注释已声明「与底栏 chip 同口径」）；只补右端 contentPadding。
8. **`AdminSection` 进页才拉状态**（`Settings.kt:766-769` `LaunchedEffect`）：与布局无关，重排时不要挪走。
9. **设置首页页脚 `Pi Hub vX (code N)`**（`Settings.kt:165-169`）：信息用途，保留；重排时把它并入内容线（20dp）即可，**不要删**。

### 4.2 风险与已知缺口

- **两个 secure 页无截图**：本报告的「连接与地址 / 设备与配对」结论全部来自 uiautomator 语义 dump。若 V lane 需要并排图，只能由实现 lane 在 debug 构建里临时去掉 FLAG_SECURE（不建议），或接受 dump 数值作为证据。
- **测量精度**：dp 由 px/3.3125 换算，1dp ≈ 3.31px；所有 dp 值误差 ≤ ±0.5dp。文本 bounds 含行高（如 12sp 行高 24.2dp），**不代表行容器高度**；行容器高度一律引用 `clickable=true` 节点的 bounds。
- **本次中断会话数据随服务端变化**：169.1dp 那条是当时最长标题的实测值，实现 lane 复测时数值会变，**判据应改为「单条 ≤ 1 行」而不是具体 dp**。
- **`wm size` 未改**（设备本身 362.3dp ≈ 360dp 目标档）：若实现 lane 想验证「更窄 320dp」，需另测（320dp 下端口行与 chip 行会更早溢出，届时 §1.4 的行栅格方案要能扛住）。
- **A1 未覆盖的相邻面**：首连页 `ConnectScreen` 复用 `PortField`/`Field`/`DevicePairingCard`/`FontScaleSection`（`Settings.kt:410`、`Ui.kt:689`、`Settings.kt:1136`、`Settings.kt:672` 均 `internal`），**改这些公共 composable 会同时改首连页**；实现 lane 每改一个 `internal` 组件都要顺手截首连页图。

## 5 证据

### 5.1 截图（`/tmp/pi-hub-ui-crossalign/`，15 张：12 张像素实拍 + 3 张 uiautomator bounds 重建框图）

| 文件 | 页面 | 用途 |
|---|---|---|
| set-01-settings-home.png | 设置首页（常态） | 三条左边缘（页脚 20.0 / 行 23.8 / 标题 67.9dp） |
| set-04-display.png | 显示（常态） | `主题` label 22.0dp vs chips/说明 19.9dp |
| set-05-data.png | 数据与缓存（常态） | 页首裸分割线；行首齐 |
| set-06-admin.png | 服务器运维（常态） | 中断条目 169.1dp 字墙；监听值换行 |
| set-07-about.png | 关于与教程（常态） | 三行导航行两套内边距/两套缩进 |
| set-08-admin-buttons.png | 服务器运维（滚到底） | 重启/更新两按钮 118.6dp 宽、40dp 视觉高 |
| set-09-display-xxlarge.png | 显示（特大+ 1.45×） | 末 chip 越页边距至 362.3dp |
| set-10-admin-xxlarge.png | 服务器运维（特大+） | 监听值 3 行、重启方式 2 行、标签列满宽 |
| set-11-home-xxlarge.png | 设置首页（特大+） | 分类行 82.4dp 高，缩进不变 |
| set-12-data-xxlarge.png | 数据与缓存（特大+） | 「30 天未用」chip 越线 |
| set-13-about-expanded.png | 关于与教程（展开更新内容） | 条目无缩进层级 |
| set-14-drawer-entry.png | 抽屉底部入口 | 「服务器设置」行贴屏幕底边 |
| set-02-address-layout-map.png | 连接与地址（bounds 重建框图） | 地址行 19.9/54.0dp、编辑按钮 29.9dp、端口行三段、说明 22.0dp |
| set-03-pairing-layout-map.png | 设备与配对（bounds 重建框图） | 卡内 55.8dp vs 33.8dp 两条基线、裸 Field 22.0dp |
| set-15-address-xxlarge-layout-map.png | 连接与地址 · 特大+（框图） | 端口行说明 3 行、添加框 105.1dp |

**替代证据（非截屏，已标注）**：`set-02-address-layout-map.png`、`set-03-pairing-layout-map.png`、`set-15-address-xxlarge-layout-map.png` —— 用 uiautomator bounds 按真实 px 重建的布局框图（`/tmp/pi-hub-ui-crossalign/map.py` 生成，标题栏写明「非截屏」），叠加 20.0dp / 342.3dp 页边距参考线。

**真正缺失**：`set-02-address.png`、`set-03-pairing.png` 两张**像素截屏** —— 两页 FLAG_SECURE，`adb -s MDX5T20730009849 exec-out screencap -p` 与 `shell screencap -p /sdcard/s.png` 均产出 **0 字节**（实测）；对应证据为 `dump-02-address.xml`、`dump-11-address-xxlarge.xml`、`dump-03-pairing.xml`、`dump-12-pairing-xxlarge.xml`（同目录）。

### 5.2 uiautomator dump（原始测量数据）

`dump-01-home.xml`、`dump-02-address.xml`、`dump-03-pairing.xml`、`dump-04-display.xml`、`dump-05-data.xml`、`dump-06-admin.xml`、`dump-07-about.xml`、`dump-08-admin-bottom.xml`、`dump-09-display-xxlarge.xml`、`dump-11-address-xxlarge.xml`、`dump-12-pairing-xxlarge.xml`、`dump-13-data-xxlarge.xml`、`dump-14-admin-xxlarge.xml`、`dump-15-about-expanded-xxlarge.xml`、`dump-14-drawer.xml`、`cur-restore2.xml`（字号恢复后复核）。

关键原始读数（px，530dpi）：

- 页边距：`[66,181][225,340]`（返回键 48dp）、正文 x0=66 → 19.9dp ⇒ `Settings.kt:216` 的 `padding(horizontal = 20.dp)` ✓
- SectionLabel：`服务器地址 [73,367]` → 22.0dp（66 + 2dp×3.31=6.6 ≈ 73）⇒ `Settings.kt:236`
- 分类行文字：`连接与地址 [79,407]` → 23.8dp（66 + 4dp）⇒ `Settings.kt:183`
- 地址行：容器 `[66,464][1134,623]` 高 159px = **48.0dp** ✓；icon `[99,517]`；文字 `[179,504]`；编辑按钮 `[873,464][972,623]`（**宽 99px = 29.9dp**）；删除按钮 `[972,464][1131,623]`（**宽 159px = 48.0dp**）⇒ `Settings.kt:1105-1110`
- 「添加」TextButton：`[942,1359][1134,1492]` → 58.0 × **40.2dp** ⇒ `Settings.kt:315`
- 「全部测速」：`[66,1757][321,1890]` → **40.2dp** 高 ⇒ `Settings.kt:357`
- 「立即清理」：`[879,935][1134,983]` → **48.0dp** 高（同族次按钮另一种高度）⇒ `Settings.kt:1349`
- PortField：`[225,1538][589,1724]` → **110.0dp × 56.2dp** ⇒ `Settings.kt:432`
- 重新配对 / 解除：`[112,627][367,675]`、`[747,627][1088,675]` → 均 48.0dp 高 ⇒ `Settings.kt:1207`
- 配对卡标题 / 摘要：`[185,413]`（55.8dp）vs `[112,520]`（33.8dp）⇒ `Settings.kt:1171`
- AdminRow：label `[112,567][351,591]`（宽 72.2dp）、value `[351,567][1088,591]`（222.5dp）⇒ `Settings.kt:910`
- 中断条目：`[112,1488][1088,2048]` → **169.1dp** ⇒ `Settings.kt:893`
- xxlarge chip：`[992,1166][1200,1214]` → 右边缘 **362.3dp**（越 342.3dp 页边距 20dp）⇒ `Settings.kt:692`
- xxlarge 添加地址框：`[66,1471][885,1576]` → **105.1dp** 高 ⇒ `Settings.kt:305`
- 抽屉入口：`[0,2468][1034,2486]` → 可视高 18px ⇒ `Ui.kt:3721`

### 5.3 命令（可复现）

```bash
export PATH=$PATH:$HOME/android-dev/sdk/platform-tools
D=MDX5T20730009849
adb -s $D shell input keyevent KEYCODE_WAKEUP
adb -s $D shell input swipe 600 2100 600 500 150
adb -s $D shell am start -n dev.pi.hub/.MainActivity
adb -s $D shell uiautomator dump /sdcard/w.xml && adb -s $D pull /sdcard/w.xml /tmp/pi-hub-ui-crossalign/dump.xml
adb -s $D exec-out screencap -p > /tmp/pi-hub-ui-crossalign/set-NN-page.png   # secure 页返回 0 字节
adb -s $D shell wm size            # Physical size: 1200x2640（全程未改）
adb -s $D shell wm density         # Physical density: 530
adb -s $D shell settings get system font_scale   # 1.0（全程未改）
adb -s $D shell dumpsys package dev.pi.hub | grep versionName   # versionName=0.14.2 versionCode=19
```

静态锚点复核：

```bash
cd ~/pi-hub-suite/pi-hub-android/app/src/main/java/dev/pi/hub
rg -n 'padding\(|height\(|width\(|Modifier.fillMaxWidth' Settings.kt      # §1.2/§1.3 全量锚点来源
rg -c 'padding\(horizontal = ' Settings.kt      # 3  → S1 现状
rg -c 'start = 2\.dp' Settings.kt               # 7  → S2 现状
rg -c 'OutlinedTextField\(' Settings.kt         # 4  → S3 现状
rg -c '^\s+Button\(' Settings.kt                # 5  → S4 现状
rg -o 'fontSize = [0-9]+\.sp' Settings.kt | sort -u   # 10/11/12/13/14/15/16/17 → S6 现状
rg -c 'horizontalScroll\(' Settings.kt          # 3  → S11 现状
rg -c 'border\(1\.dp' Settings.kt               # 2  → S12 现状
```

### 5.4 收尾自检（设备状态已恢复）

- `wm size` → `Physical size: 1200x2640`（无 override，未被修改）；`wm density` → `530`。
- `settings get system font_scale` → `1.0`（系统字号从未改动）；App 字号档位已从「特大+」切回「跟随系统」（复核 dump：字符行高回到 24.2dp、字号 chip 行消失）。
- 未安装/未卸载任何 APK（全程使用已装 0.14.2）；未启动 `build-slot`（判断不需要构建，见文首）。
- 源码/测试零改动（本报告是唯一新增文件）。
