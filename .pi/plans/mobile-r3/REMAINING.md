# REMAINING · pi-hub-android（第三轮未做项，2026-12-05）

> 来源：`.pi/plans/mobile-r3/CLIENT-AUDIT.md` §3 P1 + `UI-AUDIT.md` §3/§4 + `GESTURE-REF.md`。
> 本批已修 A2 的 4 条 P0、UI-AUDIT 的 P0-1/P0-3/P0-4 与降噪/去重 7 项。以下为未做项。

| 编号 | 事项 | 影响 | 建议 |
|---|---|---|---|
| A2-P1-1 | 流中插话/排队 UI 未接（`steer` + `queue` 事件 + `follow-up-mode`；服务端本轮已加 `/follow-up`） | 只能等本轮结束再发 | 输入框加「插话/排队」双态 |
| A2-P1-2 | `entries` 未接：压缩前历史与被放弃分支不可见 | 长会话看不到压缩前内容 | 接 `GET /v1/sessions/:id/entries` |
| A2-P1-3 | `ui_notify` 的 `setWidget`/`setTitle`/`set_editor_text` 被丢弃 | 扩展状态/小部件不显示 | 分别映射到底栏 status 覆盖、标题、输入框文本 |
| A2-P1-4 | 抽屉只有首屏 50，没有翻页（第 51–1000 一次性全拉） | 大库时补拉慢 | 用 `before=updatedAt` 游标分页 |
| A2-P1-5 | 历史只做 `limit=60` + 「全部加载」，无窗口化/上滑翻页 | 超长会话仍要一次全拉 | 服务端加 `before=<entryId>` 后做窗口 |
| A2-P1-6 | 图片附件整文件进内存（≤64 MB），未处理 EXIF 旋转 | 大图内存峰值、方向错 | 流式解码 + EXIF |
| A2-P1-7 | `usage` 每 500 ms 替换整条消息 → 列表换引用、列表级重组 | 流式期间 CPU 仍有优化空间（A3 实测中位 ~82%） | 用量单独 flow，不进 messages |
| A2-P1-8 | TTS 整篇无分段进度；`tick()` 在 `speak()` 失败时提前 `onDone` | 长文朗读状态不准 | 分段状态机 |
| A2-P1-9 | `HubApi` 可能重复实例化（各一套 OkHttp 线程池） | 线程/连接池浪费 | 单例 |
| A2-P1-10 | `closed` 事件未处理、无 `GET /state` 兜底 | 重连语义靠读循环 EOF | 接 `closed` + 拉 state |

UI/手势（`UI-AUDIT.md`、`GESTURE-REF.md`）未做项：
- chip 行右侧渐隐提示（横滑可发现性）；模型 chip 显示短名（现为截断别名）。
- 长按菜单里补「重命名 / 置顶」（参考 App 有；服务端已有 name 字段）。
- 抽屉侧滑关闭阈值比参考 App「黏」（`ModalNavigationDrawer` 内部策略，无公开参数）——不改。
- 弹层可拖拽关闭：参考 App 也没有，无对齐对象——不改。
- 设置页 token 仍走 `rememberSaveable`（进 Activity saved state）；`EncryptedSharedPreferences` 未引（本批不引依赖）。
- `usesCleartextTraffic` 未收窄成 `networkSecurityConfig` 白名单（需按实际网段配置）。
- 底栏 chip 未减到 3 个（参考 App 是 2 个塞输入框内）；本批按用户要求保留 4 个 + 横滑。
