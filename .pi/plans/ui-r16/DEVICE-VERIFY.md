# ui-r16 真机取证（P40 Pro `MDX5T20730009849`，2026-12-12）

- 实装：`pi-hub-android v0.25.1 / versionCode 47`（CI signed release，`install -r` 覆盖，保数据与 token）。
  核对：`adb -s MDX5T20730009849 shell dumpsys package dev.pi.hub | grep version` → `versionCode=47` / `versionName=0.25.1`。
- 截图/UI 树：`/tmp/pi-hub-ui-r3/r16-*.png|.xml`（本文件所有「证据」列都指这里）。
- 崩溃：`adb -s MDX5T20730009849 logcat -d | grep -iE "FATAL|AndroidRuntime"` → **0 行**。

| # | 判据 | 实测 | 证据 |
|---|---|---|---|
| R3-a | 选主机列表层**可截屏**（旧版是 FLAG_SECURE） | PASS：`screencap -p` 出图 169,618 B（1200×2640） | `r16-06-conn-list.png` |
| R3-b | 列表层**没有**「默认目录」输入（只名称/地址） | PASS：UI 树里 `text` 只出现主机名与地址两栏，无「默认目录」「默认工作区」节点 | `r16-06-conn-list.xml` |
| R3-c | 主机详情仍为隐私页（不可截屏） | PASS（预期行为）：同法 `screencap` 得 **0 字节**，`screencap-err.txt` 记报错 | `r16-07-host-detail.png`(0 B) / `r16-07-host-detail.xml` |
| R5-a | 底部输入栏默认**一行**（左模式键 / 右发送，不再竖排三格） | PASS：模式键 `bounds=(41,2454,200,2486)`（32 dp 高），文本域同一行 `y≈2474–2486` | `r16-02-input-bar.png`、`r16-main-dump.xml` |
| R5-b | `＋` 是浮在输入框上沿的圆钮，点开面板在**上方**展开 | PASS：`扩展面板` 命中框 `(1008,2382,1167,2486)`（上沿抬高 ~30 dp）；点开后 图片/文件/推理强度/模型/插件 五项在输入栏上方 | `r16-10-sessionA-plus.png`、`r16-10-plus.xml`、`r16-03-plus-panel.png` |
| R6 | 附件按**会话**隔离 | PASS：会话 A 挂 `pi-note.txt`（缩略行在输入栏上方）→ 切到 B：UI 树中 `pi-note` 0 命中 → 切回 A：`pi-note.txt` 再次出现 | `r16-21-attach-A.png`、`r16-22-attach-B-absent.png`、`r16-23-attach-A-back.png` |
| R1 | 正在干活（无最终报告）的会话在列表里是**转圈**，不是红点 | PASS：新发一句 `run sleep 60 then answer OK` 后立刻开抽屉，该行行尾为蓝色转圈图标（无红点） | `r16-30-running-badge.png` |
| R2 | 每个工作区只给**最新那一条**已完成会话绿点，旧的不追溯 | PASS：`pi-plugins` 工作区展开后，只有最上面（4 分钟前）那条带绿点，下面 4 条（16 分钟 / 2 小时 / 3 小时 / handoff）全部无点 | `r16-04-drawer.png` |
| R4 | 只「点开看一眼」不得改变组内/组间顺序 | PASS：同一工作区点开中间一条再返回，抽屉 UI 树中会话行文本顺序前后逐行一致（4 分钟/16 分钟/2 小时/3 小时/handoff），工作区顺序也未变 | `r16-04-drawer.xml` vs `r16-08-drawer.xml` |
| R7 | 过程卡片折叠后仍「会写」 | **未取证**：本轮无法稳定复现（见下） | — |

## 未闭环

- **R7（折叠的过程卡片「还是会写」）**：当前实现里折叠态用 `AnimatedVisibility(visible = expanded)`，组体不参与
  布局；`processHeaderLabel(..., userCollapsed = turnCollapsed || expandOverride == false)` 也保证组头文案在折叠后
  不再变。需要在现场看一眼「哪个元素还在长」才能定位：是 **组头徽标/字数在变**、还是 **折叠后正文区仍在追加**、
  还是 **回答正文（设计上就在组外）继续流式**。请用户提供一张折叠状态下的截图或复现步骤（发一条会跑多个工具的长任务，
  中途点「收起过程」）。
- **attach 回声（pi-hub v0.32.2）在真机上的效果**需要生产 hub 重启后才有事件（当前进程仍是 v0.32.0，`5 live`）。
  重启会打断别人的 pi 会话 ⇒ 留给用户拍板，不在本批动手。
