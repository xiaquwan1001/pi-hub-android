# REMAINING · pi-hub-android（真未做项，2026-12-14 重写）

> 旧版是 2026-12-05 快照，**已整体过期**（其中「插话/排队 UI」「抽屉游标分页」「长按菜单重命名/置顶」都已在
> v0.31–v0.33 落地）。本版按 2026-12-14 工作区实读重写；每条都能指回 file:line 或计划文件。
> 人卡项（真机取证、仅真机可见的现象）单独放 §3，不计入可派单队列。

## 1. 未做（可派单）

| 编号 | 事项 | 证据（现状） | 影响 | 判据方向 |
|---|---|---|---|---|
| R-1 | `/v1/sessions/:id/entries` 未接：压缩前历史与被放弃分支在安卓端不可见 | `grep '/entries' app/src` 零命中；服务端就绪 `pi-hub/src/server.mjs:2146-2165`、契约 `pi-hub/docs/PROTOCOL.md:164` | 长会话看不到压缩前内容 | `since` 追加 + `409 stale_cursor` 归零重拉的纯函数单测；`protocol` 里 `session-entries.clients` 补 android |
| R-2 | `closed` 事件与 `GET /v1/sessions/:id/state` 兜底未接 | `ViewModel.kt:4476` 的 `when(type)` 无 `closed`；`Api.kt` 无 `/state` | 分不清「会话被停/删」与「网络断」；只能等读循环 EOF | 裁决表纯函数（closed/deleted/ended/Eof+state）+ check-ui 新判据；**dispatch-r7 lane A1 在做** |
| R-3 | `ui_notify` 的 `setStatus` / `setWidget` / `setTitle` / `set_editor_text` 被丢弃 | `ViewModel.kt:3919-3922`（注释写明「本批故意不实现」），只有 `notify` 接了 | 扩展状态/小部件/接管标题与输入框不显示 | 需先定**裁决表**（哪些接管、冲突时谁赢、退出时如何还原），再派；不是纯接线 |
| R-4 | TTS 无分段进度（分句入队已完成，`onStart` 仍是 `Unit`） | `Tts.kt:42` `onStart = Unit`、:73-116 `speakChunks`/`tick` | 长文朗读时进度不准（「提前 onDone」那半已修） | 先有 TTS 单测基建（可注入的 `UtteranceProgressListener`），再断言分段计数 |
| R-5 | 图片附件整文件进内存、未处理 EXIF 旋转 | `grep -r ExifInterface app/src` 零命中 | 大图内存峰值、方向错 | 流式解码 + EXIF 方向；需要真图夹具 |
| R-6 | `usesCleartextTraffic="true"` 未收窄成 `networkSecurityConfig` | `app/src/main/AndroidManifest.xml:13` | 明文流量全放行 | 按实际网段写白名单 + 明文被拒的阴性样本 |
| R-7 | chip 行右侧渐隐提示；模型 chip 显示短名（现为截断别名） | 旧条目，`Ui.kt` chip 行未见渐隐 | 横滑可发现性 | 截图/几何判据（`helper dump` 中心点） |
| R-8 | 设置页 token 走 `rememberSaveable`（进 Activity saved state） | `Settings.kt` token 字段；未引 `EncryptedSharedPreferences` | 进程间泄露面 | 需先决定是否引依赖（用户口径） |

## 2. 已裁决「不做」（保留理由，避免重复讨论）

| 项 | 理由 |
|---|---|
| `HubApi` 改单例 | 现状是**每主机一套**（`ViewModel.kt:1991` 注释「目标主机的 API 一次建好，绝不借全局 api」）；真单例会在换主机时串 token。旧 REMAINING 的建议与现行设计冲突。 |
| 抽屉侧滑关闭阈值调「不黏」 | `ModalNavigationDrawer` 内部策略，无公开参数 |
| 弹层可拖拽关闭 | 参考 App 也没有，无对齐对象 |
| 底栏 chip 减到 3 个 | 用户明确要求保留 4 个 + 横滑 |

## 3. 卡人工（不许自行重试）

| 项 | 现状 |
|---|---|
| 真机 E2E（peek / steer / 三态状态点 / 只读子代理页） | `adb devices` 空、`lsusb` 只有 MTP 枚举 `12d1:107e`；需人重新打开 USB 调试/重插 |
| 安卓 v0.29.0+ 的 UI 变化真机截图 | 同上；`/tmp/pi-hub-ui-peek/verify_peek.py` 可复用 |
