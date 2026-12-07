# LANE C：已发附件可看 + 同一条消息只渲染一遍（mobile-r13 #3 / #4）

状态：**完成（编译 + 单测 + 三道静态门全绿）**。真机截图由 L0 补。
未 commit / 未 push / 未跑 adb。

## 改了哪些文件

| 文件 | 改动 |
|---|---|
| `app/src/main/java/dev/pi/hub/Api.kt` | +147：`MessageAttachment(name, uri, isImage, size, hubPath)`、`ChatMessage.attachments`、`attachmentBodyKey()`、`attachmentsFromEchoTail()`、`attachUserAttachments()`、`withEchoPaths()`、`mergeUserEcho()`（全部纯函数，`UserEchoMergeTest` 覆盖） |
| `app/src/main/java/dev/pi/hub/SessionCache.kt` | +80：缓存 JSON 的 `attachments` 附加字段（正文键 → 附件列表）+ `patchAttachments()` 只更新索引；`CachedSession.attachments`；`encodeAttachmentIndex`/`decodeAttachmentIndex`；允许「只有附件索引、正文还没缓存」的一份缓存（新会话发完就杀进程也不丢） |
| `app/src/main/java/dev/pi/hub/ViewModel.kt` | +181/-89 中的 C 段：`send()` 乐观气泡带 `attachments`（不再拼 `📎 name`）、`rememberSentAttachments`/`persistReadPermission`/`applyHubPaths`/`persistSentAttachments`、`composePrompt` → `ComposedPrompt(text, images, docPaths)`、`"user_message"` 走 `mergeUserEcho`（按正文键升级，不再整串比）、`openSession`/`applyHistory`/`applyOlderPage`/`saveCache` 带上附件索引 |
| `app/src/main/java/dev/pi/hub/Ui.kt` | 用户气泡：图片缩略图行（点开全屏）+ 文档 `FileChipRow`（hub 优先、本地 uri 兜底、失败 Toast）+ `FullScreenImage` 挂载（`MessageItem` 的 `"user"` 分支 ~L2143-2270） |
| `app/src/main/java/dev/pi/hub/ImageViewer.kt`（新） | 235 行：`FullScreenImage`（全屏 Dialog、双指缩放 1–8x、单指平移、点空白/右上角关闭、图失效给提示不崩）、`UserAttachmentThumb`（缩略图，读不到退化成 chip）、`MessageAttachment.asFileRef()`、`openLocalAttachment()` |
| `app/src/test/java/dev/pi/hub/UserEchoMergeTest.kt`（新） | 11 条 `@Test` |
| `.pi/plans/mobile-r13/gate.sh` | 只在 `lane_c()` **末尾追加** C9–C14；C1–C8 一字未改 |

`MessageAttachment` 放 `Api.kt` 而不是 `Attachments.kt`：它只被 `ChatMessage` 持有、跟消息一起进 `SessionCache`，
不碰 Android `Uri`/Picker；`Attachments.kt` 的 `PendingAttachment` 是**发送前**的候选（带 `Uri`），两者职责不同。
把这批改动压进 `Attachments.kt` 还会跟 lane A 的文件所有权重叠。

## 三道门的退出码

```
bash .pi/plans/mobile-r13/gate.sh --lane C      → exit=0   （C1–C14 全 PASS，FAIL=0 SKIP=0）
bash .pi/plans/mobile-r13/gate.sh --lane all    → exit=0   （A1–A7 / B1–B8 / C1–C14 全 PASS）
bash .pi/plans/mobile-r3/check-ui.sh            → exit=0   （fails=0 skips=0）
```

新增断言（只增不删）：

- C9 乐观气泡带附件元数据、不再拼 `📎` 文本
- C10 全屏查看器有 `rememberTransformableState` + `transformable`（真支持手势）
- C11 用户气泡渲染 `UserAttachmentThumb`
- C12 历史重载调 `attachUserAttachments` + 有 `sentAttachments` 索引
- C13 文档附件回填 `hubPath`（`applyHubPaths`）
- C14 `UserEchoMergeTest` ≥8 条（当前 11）

## 构建与单测

```
build-slot take pi-hub-android:r13-C → id=192812-2784546-pi-hub-android_r13-C（-j6）
./gradlew :app:testDebugUnitTest  → BUILD SUCCESSFUL，268 tests / 0 failed（其中 UserEchoMergeTest 11 条）
./gradlew :app:assembleDebug      → BUILD SUCCESSFUL
app-debug.apk = 18,872,726 B（≈18.0 MB）
build-slot drop 192812-2784546-pi-hub-android_r13-C
```

## 双渲染：修复前后各长什么样

**修复前**（用户反馈 #4）：带文档附件发一句「看这个」。
客户端立刻插一条乐观气泡，文本是 `看这个\n\n📎 report.pdf`；服务端 `user_message` 回显文本是
`看这个\n\n[附件] /home/u/uploads/report.pdf`。`user_message` 去重是**整串相等**，两串不等 ⇒ 两条都留下：
一条只有 `📎 report.pdf` 文字，一条只有 `[附件] /path` 链接，中间还可能隔着一个空的 assistant 占位。
另外图片发完只剩「📎 xxx.jpg」一行字（本地 URI 用完就扔、也不落缓存），文档只剩一行路径文本，点不动。

**修复后**：

- 客户端乐观气泡文本就是用户正文（不再拼 `📎 name`），附件元数据挂在 `ChatMessage.attachments` 上：
  图片画成 72dp 缩略图（点了全屏，双指缩放 1–8x + 单指平移 + 点空白关闭），文档画成文件名 chip。
- `user_message` 到达时先算双方 `attachmentBodyKey`（剥掉尾部 `📎 name` 与 `[附件] /path` 行及其前面的空行，
  只留正文）：和最后一条 user 气泡的键相等 ⇒ **升级**那一条（正文换成剥过尾注的正文、回填 `hubPath`、
  保留本地 `attachments`），列表条数不变；键不同才追加。没有附件的普通消息行为不变（整串相等即丢）。
- 气泡里不再出现 `[附件] /path` 文本：路径变成了可点的文档 chip —— 有 `hubPath` 走 `vm.openFileSheet(FileRef(...))`
  （现有下载/打开链路），没有 `hubPath` 但有本地 uri 就用系统「打开方式」直接开，两样都没有（或本地 uri 已失效）
  弹一句「附件已失效，无法打开：<文件名>」，不静默、不崩。
- 附件元数据随会话缓存持久化（同一份 `<id>.json` 的 `attachments` 字段，服务端协议不动）：切会话再回来、
  重开 App，图片缩略图与文档 chip 都还在；连索引都没有的老会话，文档还能从回显文本里的 `[附件] /path`
  推出来（`attachmentsFromEchoTail`），不会退回到「只剩一行路径」。

## 残余风险

1. **URI 持久化**：`takePersistableUriPermission` 在 `PickVisualMedia`（相册）来源上通常拿不到持久授权
   （`OpenMultipleDocuments` 可以）。拿不到时进程重启后缩略图降级成文件名 chip、点开弹「图片已失效」——不崩。
2. 附件索引以**用户正文**为键：同一条会话里两次发送**完全相同的正文**带不同附件，只有最后一次的附件会留在索引里
   （缓存被清后重载时可能贴错）。真机上顺序发的两条气泡各自携带自己的 `attachments`，展示不受影响。
3. 用户正文里若真的以 `📎 xxx` / `[附件] /path` 结尾，展示时会被当成尾注剥掉（只影响展示文本，
   `sessionRaw` 里的服务端原文不动）。
4. 首条历史消息 `user` 展示文本被剥过尾注 ⇒「复制」/「编辑并发送」拿到的是正文（不含路径），这是期望行为。
