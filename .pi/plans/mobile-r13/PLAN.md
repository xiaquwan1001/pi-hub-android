# mobile-r13：渲染一致性 + 附件多选 + 已发附件查看

用户三条真机反馈（2026-12-07 截图 `/tmp/pi-hub-ui-r3/r13-*`，原图见会话）：

1. **思考行与工具行排版不一致**：过程组里工具行有专属图标 + 8dp 缩进 + 右侧「完成 · 850ms」+ 折叠箭头；
   思考行是 0 缩进裸文本「思考 1237 字」，没有图标，层级看不出父/子。
2. **附件一次只能选一个**：`ActivityResultContracts.PickVisualMedia()` / `OpenDocument()` 都是单选契约。
3. **已发送的附件看不见**：图片发完只剩气泡文字（客户端不保留 URI），文档只有 `[附件] /path` 文本链接；
   没有缩略图、没有全屏查看、没有点开文件的入口。
4. **带附件发送时同一条消息渲染两遍**（以下几种情况均已定位，归 lane C）：
   - 乐观气泡文本 = `body + "\n\n📎 name"`（`ViewModel.kt:1744`+`1751`）；
   - 服务端 `user_message` 回显文本 = `body + "\n\n[附件] /path"`（`composePrompt` `L1836`）；
   - `user_message` 去重是**整串相等**（`ViewModel.kt:2525`）⇒ 两条都留下，一条带路径链接、一条只有 📎 文件名。

## Lane 表（**串行**执行，一个 writer 一个时间）

| lane | 边界（文件所有权） | gate | 依赖 | 资源槽 |
|---|---|---|---|---|
| A 附件多选 | `Ui.kt`（picker launcher 段 ~L915-935 / ~L1050-1060）、`ViewModel.kt`（`addAttachment` ~L1611）、`Attachments.kt`、新增 `app/src/test/java/dev/pi/hub/AttachmentLimitTest.kt` | `bash .pi/plans/mobile-r13/gate.sh --lane A` | 无 | `build-slot pi-hub-android:r13-A --jobs 6` |
| B 思考行对齐 | `Ui.kt`（`ProcessReasoning`/`ToolRow` ~L2468-2810）、`.pi/plans/mobile-r3/check-ui.sh`（只增断言） | `bash .pi/plans/mobile-r13/gate.sh --lane B` + `bash .pi/plans/mobile-r3/check-ui.sh` | 无 | 同上 `:r13-B` |
| C 已发附件可看 | `Api.kt`（`ChatMessage` 加附件字段）、`ViewModel.kt`（`composePrompt` 回填 + 用户气泡渲染数据 + `user_message` 去重）、`Ui.kt`（用户消息气泡 + 全屏查看器）、`SessionCache.kt`（持久化）、新增 `ImageViewer.kt`、`app/src/test/java/dev/pi/hub/UserEchoMergeTest.kt` | `bash .pi/plans/mobile-r13/gate.sh --lane C` | 无（与 A/B 文件区域不相交，但**仍串行**避免 Ui.kt 冲突） | 同上 `:r13-C` |

**设备独占**：writer 只做「编译 + 单测」，真机截图由 L0（父会话）串行做，一次一个 lane。

## 验收

- 每条 lane：`assembleDebug` 成功 + 新增单测绿 + `gate.sh --lane X` 退出码 0。
- 全量：`bash .pi/plans/mobile-r13/gate.sh --lane all` 0；`bash .pi/plans/mobile-r3/check-ui.sh` 0。
- 真机：华为 ELS-AN00 `MDX5T20730009849`，截图落 `/tmp/pi-hub-ui-r3/r13-{A,B,C}-*.png`，
  证据写 `DEVICE-VERIFY.md` 追加一节。

## 设计决定（L0 已定，不由 lane 改）

- A：图片用 `PickMultipleVisualMedia(maxItems = 4)`，文档用 `OpenMultipleDocuments`；仍受既有上限约束
  （一次最多 5 个附件、图片最多 4 张、单文件 32 MB），超限只在**回传后**按序收下能收的并给出提示，不回退成单选。
- B：思考行与工具行同一视觉规格：专属图标（`Icons.Outlined.Psychology`）+ 与工具行一致左缩进 + 同款右侧度量与折叠箭头。
  不改折叠语义（手点优先、运行中自动展开、底部收起入口）。
- C：附件元数据（`PendingAttachment` 的 name/uri/isImage/size）随用户消息一起留在客户端（内存 + `SessionCache` 持久化），
  用户气泡里渲染成缩略图/chip：图片点开全屏可缩放查看，文档 chip 复用现有 file 打开链路（hub 文件浏览/下载）。
  服务端协议不改。
- C（双渲染）：新增纯函数 `attachmentBodyKey(text)` —— 剥掉尾部的 `📎 name` 行与 `[附件] /path` 行，只留用户正文；
  `user_message` 到达时若最后一条 user 气泡的 `attachmentBodyKey` 与之相等，就**升级**那条（换成服务端正文 + 挂上附件元数据），
  不再追加第二条。判定按正文键，不看整串。
