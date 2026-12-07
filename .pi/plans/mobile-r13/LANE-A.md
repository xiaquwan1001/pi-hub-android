# LANE A — 附件多选（mobile-r13 #2）

状态：**PASS**（`gate.sh --lane A` exit 0，单测 7/7，`assembleDebug` 成功）
日期：2026-12-07　writer：lane A（父会话 L0 做真机，不复用本 lane 的设备）

## 用户反馈 → 改动

反馈 #2「选附件一次只能选一个」：两个 `ActivityResultContracts` 都是单选契约，回调也只收单个 uri。
改为多选契约 + 批量入列，配额口径保持不变（图片 ≤4 张 / 单文件 ≤32 MB / 一次附件 ≤5 个）。

## 改了什么

| 文件 | 关键位置 | 改动 |
|---|---|---|
| `app/src/main/java/dev/pi/hub/Ui.kt` | L921-928（picker launcher 段） | `imagePicker`：`PickVisualMedia()` → `PickMultipleVisualMedia(maxItems = 4)`，回调 `uris -> vm.addAttachments(uris, true)`；`filePicker`：`OpenDocument()` → `OpenMultipleDocuments()`，回调 `uris -> vm.addAttachments(uris, false)`。`onAddImage`/`onAddFile` 的 `launch(...)` 调用点（L1058/L1060 附近）**未改**：契约类型换了，launch 入参形状不变（`PickVisualMediaRequest(ImageOnly)` / `arrayOf("*/*")`）。 |
| `app/src/main/java/dev/pi/hub/ViewModel.kt` | L1609-1641 | `addAttachment(uri, isImage)`（逐条，超限直接 return）→ `addAttachments(uris, isImage)`（批量）：先一次性读出全部 `queryFileMeta`，交给 `planAttachmentAdds` 决策，再按 `plan.accepted` 下标构造 `PendingAttachment` 入列；`error = plan.error`（无拒绝时清空，与旧行为一致）。旧单体函数已删除（`Ui.kt` 是唯一调用点，避免单条/批量两套口径）。 |
| `app/src/main/java/dev/pi/hub/Attachments.kt` | L40-90（新增段，紧跟 `PendingAttachment`） | 配额常量 `MAX_ATTACHMENTS=5` / `MAX_IMAGE_ATTACHMENTS=4` / `MAX_ATTACHMENT_BYTES=32MB`；纯值 `AttachmentCandidate(isImage,size,name)`；`attachmentReject(imageCount,totalCount,isImage,size,name): String?`（单条判定，返回错误文案或 null）；`planAttachmentAdds(existingImageCount,existingTotalCount,candidates): AttachmentPlan`（逐条判定、超限跳过、不连坐、`error` 取首个拒绝原因）。 |
| `app/src/test/java/dev/pi/hub/AttachmentLimitTest.kt` | 新增，7 条 | 第 5 张图被拒 / 第 6 个附件被拒 / >32 MB 文档被拒（32 MB 整好放行）/ 全合法逐个收下且保序 / 超剩余配额收能收的 + 首个原因 / 单个超限不连坐整批 / 图片与总附件同时超限只报图片原因。 |
| `.pi/plans/mobile-r13/gate.sh` | lane_a() 末尾 | **只追加** A6（`maxItems` 数字与 `MAX_IMAGE_ATTACHMENTS` 一致，防两处 4 漂移）、A7（多选回调走 `addAttachments(uris` 且 VM 有该函数）。既有 A1-A5 一字未动。 |

### 设计偏差（1 处，需 L0 知悉）

PLAN 里给的样例签名是 `attachmentReject(existing: List<PendingAttachment>, ...)`。`PendingAttachment` 持有
Android `Uri`，纯 JVM 单测无法构造（`Uri.parse` 在无 Robolectric 的 `testImplementation junit` 下会
`not mocked`），所以签名取**已抽出的计数** `(imageCount, totalCount, isImage, size, name)`，
`pending → 计数`由 ViewModel 用 `count { it.isImage }` / `size` 现算。批量侧同理用
`AttachmentCandidate`（纯值）+ 返回下标，这样「逐个收下、保序、不连坐」都可机检。
约束与语义（含错误文案）与旧代码逐字一致，未扩大范围。

## 验证（全部真跑）

```
build-slot take pi-hub-android:r13-A --jobs 6            → TAKE id=185159-1273869-pi-hub-android_r13-A（drop 已执行）
./gradlew --console=plain :app:testDebugUnitTest \
    --tests 'dev.pi.hub.AttachmentLimitTest'             → BUILD SUCCESSFUL，tests=7 failures=0
./gradlew --console=plain :app:assembleDebug             → BUILD SUCCESSFUL
./gradlew --console=plain :app:testDebugUnitTest（全量）  → BUILD SUCCESSFUL，257 tests / 0 failures
bash .pi/plans/mobile-r13/gate.sh --lane A               → exit=0（PASS A1-A7，FAIL=0 SKIP=0）
bash .pi/plans/mobile-r3/check-ui.sh                     → exit=0（fails=0 skips=0）
```

APK：`app/build/outputs/apk/debug/app-debug.apk`，18,842,448 B（18 M），Dec 7 18:52。

## 未做 / 风险

- 未跑真机（adb 归 L0）：多选面板一次挑 5 张（超 4 上限）的实际交互、以及华为相册
  `PickMultipleVisualMedia` 是否落到 `ACTION_SYSTEM_FALLBACK_PICK_IMAGES`，需 L0 用
  `MDX5T20730009849` 截图取证（`/tmp/pi-hub-ui-r3/r13-A-*.png`）。
- `maxItems = 4` 是字面量（`ActivityResultContracts` 只接受数字上限），与
  `MAX_IMAGE_ATTACHMENTS` 的一致性由 gate A6 守着；改任一处必须同时改另一处。
- 批量读元数据是 `Dispatchers.IO` 上一次 `map`（每个 uri 一次 ContentResolver query）；
  一次最多几个 uri，耗时无感，未做进度提示。
