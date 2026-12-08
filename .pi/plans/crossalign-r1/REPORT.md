# REPORT: crossalign-r1 / A1 安卓设置页重排（2026-12-07）

> 实现 lane A1。唯一改源码文件：`app/src/main/java/dev/pi/hub/Settings.kt`（`Type.kt`/`Theme.kt` **未改**；`Ui.kt`/`ViewModel.kt`/`Api.kt`/`NativeSlash.kt` 只读）。
> 依据：`SETTINGS-AUDIT.md`（5 P0 / 9 P1）。验收：`check-settings.sh`=0（14 条不变量）、`mobile-r3/check-ui.sh`=0、`assembleDebug`+`testDebugUnitTest` 绿、`gate.sh --lane android`=0。

## 1 改动摘要（一件件能 grep 到的事）

1. **一套刻度** `SettingsDimens`：`PageMargin=20`、`CardPadding=14`、`RowMinHeight=48`、`IconSlot=24`、`ListIndent=12`、`Gap={4,8,16,24,32}`、`Radius={12,14}`。页面里不再出现 2/4/10dp 补偿缩进、`width(72.dp)`、`size(30.dp)`、散写 `height(48.dp)`。
2. **每族一套构件**（审计 §1.3 的 5 套表单行 / 3 套主按钮 / 19 处 TextButton / 3 套说明文字 / 5 处导航行 / 2 处卡片 / 3 处 chip 行 / 4 处开关行 → 各 1 套）：`PiFieldRow`+`PiTextField`、`PrimaryButton`/`SecondaryButton`/`PiTextButton`/`DangerTextButton`、`HintText`（12sp/17sp，层级靠 `HintTone`）、`NavRow`+`PiClickableRow`、`PiCard`、`ChipRow`、`ToggleRow`、`SectionLabel`。危险色只剩 1 处（`DangerTextButton`），危险语义仍是「TextButton + 红字」（审计 §4.1-2 未动）。
3. **骨架**：`SettingsPage` 是全文件唯一 `padding(horizontal=…)`（20dp）与唯一 `verticalScroll`；7 页全走它。
4. 未动 §4.1 清单：`PortField` 仍 `width(110.dp)`/数字键盘/`take(5)` 且与首连页共用；分类行整行 clickable；三处 chip 行仍横滑不换行；`AdminSection` 的 `LaunchedEffect` 原位；两页 FLAG_SECURE 保留；页脚版本行保留。

## 2 P0 逐条对照（审计编号 → 改动 → 证据）

| id | 改动 | 重排后实测（uiautomator，1dp=3.3125px） | 截图 |
|---|---|---|---|
| P0-1 端口行挤压 | label 用 `widthIn(min=40.dp)`，说明下沉为控件下方整行 `HintText` | 常态 field 110×56.2dp、说明独占一行（y=1112）；特大+ label 与 field 同基线、说明仍独立一行、field 62.5dp | after-03-address-layout-map / after-12-address-xxlarge-layout-map |
| P0-2 中断会话无 maxLines | 条目 `maxLines=1`+省略号 | 常态 24.2dp/条（原 169.1dp/7 行）；特大+ 35dp/条（1 行） | after-07-admin / after-14-admin-xxlarge |
| P0-3 地址行 IconButton 29.9dp | 两个 IconButton 均 `size(RowMinHeight=48.dp)`、图标 18dp | 编辑 48×48dp、删除 48×48dp（原 29.9 / 48.0），右边缘均 1134px=342.3dp | after-03-address-layout-map |
| P0-4 按钮三族混用 | `PrimaryButton`(48dp/14dp/16sp)、`SecondaryButton`(48dp/14dp/14sp,surfaceVariant)、`PiTextButton`(13sp/48dp)、`DangerTextButton` | 「添加」40.2→48dp；「全部测速」40.2→48dp；运维两按钮 118.6×40 → 157×48 与 157.3×48（间距 8dp）；配对按钮并入主按钮 | after-03-address-layout-map / after-07-admin |
| P0-5 添加地址框 placeholder 换行 | `PiTextField` 的 placeholder `maxLines=1`+省略号 | 特大+ 105.1dp → **68.5dp**（单行），常态 56.2dp | after-12-address-xxlarge-layout-map |

P1：**P1-1** 9 条左边缘收敛为「内容线 19.9dp / 卡内 33.8dp / 地址行文本 44.1dp」（+页标题 67.9dp，见 §5-1）；**P1-2** chip 行容器 = `[66..1134]`=342.3dp，滚到底末 chip 右止 1041px=314.3dp（原 362.3dp）；**P1-3** `width(72.dp)`→`widthIn(min=72.dp)`、值列保满宽；**P1-4** 配对卡标题与摘要行同一条 58.0dp（原 55.8 vs 33.8）；**P1-5** 关于页三行同一 `NavRow`、同 19.9dp、48dp；**P1-6** 数据页首裸分割线删除；**P1-7** 属 `Ui.kt`（不在本 lane 边界，未做）；**P1-8** 间距/字号走 token，字号只剩 12/13/14/16/17/22sp；**P1-9** 说明文字唯一 `HintText`（11sp/15sp 全部并到 12sp/17sp）。

## 3 `check-settings.sh` 不变量（14 条，三态 0/1/77）

`s1` `padding(horizontal=…)` 只 1 处且=PageMargin ｜ `s2` 无 2/4/10dp 缩进、无 `width(48/72.dp)`、无 `size(30.dp)` ｜ `s3` `OutlinedTextField(` 只 1 处 ｜ `s4` 页面不直写 `Button(`/`TextButton(`（各只 2 处封装） ｜ `s5` `heightIn(min=RowMinHeight)` ≥6 且 `height(48.dp)`=0 ｜ `s6` `color = c.danger` 只 1 处 + `DangerTextButton` ≥4 ｜ `s7` `verticalScroll`=1 且 `SettingsPage` ≥8 ｜ `s8` `horizontalScroll`=1 且 `ChipRow` ≥4 ｜ `s9` `border(1.dp`=1 且 `PiCard` ≥3 ｜ `s10` `.clickable(`=1 且 `PiClickableRow` ≥3 ｜ `s11` 字号 ⊆ 12/13/14/16/17/22sp ｜ `s12` `Spacer(Modifier.height/width(N.dp))`=0（全 token） ｜ `s13` 不直调 `Field(` 且 `PiFieldRow` ≥3 ｜ `s14` 三条左边缘 token 齐。
判据只扫代码（`codeof` 先剔注释/import），避免 KDoc 里引用的反例（`start = 2.dp`）把真检查搞红。

## 4 坏样本证明（`bash check-settings.sh --selftest`）

好样本（现文件）14 条全绿 + 7 个「好样本 + 一行违规」全部判红：
`padding(horizontal = 4.dp)`→s1/s2；`Modifier.size(30.dp)`→s2；`fontSize = 11.sp`→s11；页面直写 `Button(`→s4、`height(48.dp)`→s5；第二处 `verticalScroll(`→s7；`Spacer(Modifier.height(10.dp))`→s12；直调 `Field(`→s13。
每条先断言该行真的写进夹具（防空夹具假绿），再接谓词判红。

## 5 未做与原因

1. **二级页标题仍在 67.9dp**（审计 §1.2 想拉到 20dp）：PLAN §3 要求「返回键 + 标题同一条顶部基线」，且 `Ui.kt:540`(AboutScreen) / `Tutorial.kt:96` 两个二级页是同一骨架、不在本 lane 边界 —— 单改设置页会造成三页不一致。要 20dp 只能改成两行头，属架构级改动，**留待 L0 决定**。
2. **P1-7 抽屉底部「服务器设置」行贴边**：锚点在 `Ui.kt:3721`（N1 lane 在写），本 lane 禁改。
3. **admin「监听」值在特大+ 仍 3 行**：文本本身 45 字符 × 1.45，322dp 内最少 3 行；重排后值列宽度与重排前一致（222.5dp），标签列改 `widthIn(min)` 不再截断标签 —— 要 ≤2 行必须缩短服务端文案，属语义改动。
4. **两页无像素截图**（FLAG_SECURE，审计 §4.1-5 要求保留）：`after-03-address.png` / `after-04-pairing.png` / `after-12-address-xxlarge.png` 为 0 字节，证据改用同目录 `*-layout-map.png`（uiautomator bounds 重建，图上标注「非截屏」）。
5. 设置页 `Field()` 换成 `PiFieldRow` 后，首连页仍用 `Ui.kt` 的 `Field`（label 带 2dp）—— 那份在 N1 边界内，本 lane 只读。

## 6 证据与设备收尾

- 截图：`/tmp/pi-hub-ui-crossalign/after/`（16 张：`after-01-settings-home`、`after-03-address`、`after-04-pairing`、`after-05-display`、`after-06-data`、`after-07-admin`、`after-08-about`、`after-09-about-expanded`、`after-10-display-xxlarge`、`after-11-home-xxlarge`、`after-12-address-xxlarge`、`after-13-data-xxlarge`、`after-14-admin-xxlarge`、`after-15-display-xxlarge-chip-scrolled` + 3 张 layout-map），同名 `dump-*.xml` 是原始 bounds。
- 设备：`wm size` 仍 `1200x2640`、`wm density` 530（**未改**）；App 字号档位重排取证后已切回「跟随系统」；系统 `font_scale` 全程 1.0。
- 装包：设备上原为 release 签名 0.14.2（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`），按惯例 `uninstall` 后装 debug `0.14.3(20)` 并用 6 位码重新配对（deviceId `0c0a4b7e`，`adb reverse tcp:6768`）；**未重装 release 包**。
