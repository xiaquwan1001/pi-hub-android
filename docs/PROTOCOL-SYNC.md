# 协议同步（客户端侧的自足判据）

> Web 是薄壳的业务实现。安卓验证使用仓根锁、协议生成表和单独的消费者测试，不参与 APK 打包。
>
> 真源：`protocol.lock.json` + `protocol-verifier/src/main/kotlin/dev/pi/hub/ProtocolGenerated.kt`
> + `protocol-verifier/src/test/resources/protocol-fixtures.json`；门：`node scripts/protocol-check.mjs`
> （`--require-contract`）。锁固定在仓根，消费面在 `legacy-compat/`。
> 契约本体 = `pi-hub-server/packages/protocol/endpoints.json`（maintenance-slim-r2 T6 / D5 起协议已并入 server，不再是独立仓/独立 npm 包），本仓**只消费**。

## 1. 为什么客户端不再依赖同级 hub 仓

生成物由服务端仓内协议目录 `packages/protocol/bin/gen.mjs` 生成，但「生成物 ↔ 契约」过去只有服务端侧的
`gen.mjs --check` 在核；安卓仓缺席时那一步只打 `SKIP`（`androidReady`），而 `SKIP` 不是绿。
于是只有本仓时（CI、npm tarball 解包、单独 clone 安卓仓）客户端**一条协议判据都没有**。

`scripts/protocol-check.mjs` 补上的是「我这份生成物与锁一致」的自证：第 1–3 项只读本仓文件，
在没有契约的环境里照样能跑；第 4 项只在契约在场时做三方比对。套件布局下的兄弟仓
`../pi-hub-server/packages/protocol` 只供本机跑门时顺手拿到契约（`source=sibling`），不是 npm 依赖 ——
CI 检出 `../pi-hub-server` 兄弟仓并用 `--require-contract` 要求 4 项真跑。

## 2. 4 项判据

| # | 判据 | 读的文件 | 缺席/不一致 |
|---|---|---|---|
| 1 | lock 自洽：恰四字段、`package === "@pi-hub/protocol"`、`packageVersion` semver、`protocolVersion` 正整数、`contractSha256` 64 位小写 hex，且整份内容与生成器规范格式逐字节一致（多字段/格式漂移也红） | `protocol.lock.json` | FAIL（第 1 项坏掉就没有比对基准，直接收口 rc=1） |
| 2 | 生成物头注释里的 `sha256`/`protocolVersion` = lock（只看头 5 行，正文由生成器逐字节核对） | `protocol-verifier/src/main/kotlin/dev/pi/hub/ProtocolGenerated.kt` | FAIL（缺件/头部漂移） |
| 3 | 夹具快照的 `sha256`/`protocolVersion` = lock（字段名以 `gen.mjs` 产出为准：顶层是 `sha256`） | `protocol-verifier/src/test/resources/protocol-fixtures.json` | FAIL（缺件/摘要漂移） |
| 4 | 契约在场时：`sha256(契约字节)` = `lock.contractSha256`、契约 `protocolVersion` = lock、契约旁 `package.json.version` = `lock.packageVersion` | 契约 + 同级 `package.json` | 契约缺席 ⇒ 整体 rc=77（SKIP 不是 PASS） |

## 3. 契约取数顺序（冻结）

`--contract <path>`（文件或目录） > `$PI_HUB_PROTOCOL_DIR`（目录） >
套件布局兄弟仓 `../pi-hub-server/packages/protocol`（取 `endpoints.json`，仅本机便利，非 npm 依赖）。
旧路径 `../pi-hub/protocol` 已随兼容软链一并删除，不再作候选。

命中的来源会打印成 `[protocol] 契约来源 source=arg|env|sibling <路径>` —— 「契约从哪来」
不靠猜。前两者是**显式声明**：指到空目录/不存在时不会静默回落到后两者（否则「以为在验包，
其实在验同级仓」）。

## 4. 退出码（三态）

| rc | 含义 | 谁兜底 |
|---|---|---|
| `0` | 4 项全跑且全 PASS | 协议 CI 记 PASS；薄壳门单独运行 |
| `1` | 任一项 FAIL；`--require-contract` 时第 4 项缺席也算 | gate 记 FAIL，CI 红 |
| `77` | 契约缺席：1–3 已跑、第 4 项未跑（**SKIP 不是 PASS**，规则 30） | `scripts/protocol-check.mjs` 退 77（不记 PASS） |
| `2` | 用法错（未知参数 / `--contract` 缺值） | — |

`--require-contract` 把缺席的 `77` 升成 `1`：CI 的绿必须意味着「4 项真跑了」。
`--selftest` 在 `mktemp -d` 的合成副本上跑坏样本（改 lock sha / 改 `.kt` 头 sha / 改夹具 version /
契约 sha 不符 / 锁加未声明字段·CRLF·多换行 / 无契约 ⇒ 77 /
缺 KT·缺夹具·夹具摘要错·第二份锁·C Api.kt 残留路径）+ 基线必绿 +
缺席时 `--require-contract` 必红，再加默认候选的正反控（合成兄弟仓 `../pi-hub-server/packages/protocol`
⇒ 不带 `--contract` 也 rc=0、`source=sibling`；删掉该兄弟仓 ⇒ 同一无参调用必须 rc=77 而不是 0），
每组断言退出码；自测不依赖本机有没有契约。

**生成物正文检查**：生成物与夹具唯一位于 `protocol-verifier/`，锁固定在仓根；
`protocol-verifier/protocol.lock.json` 出现即红。完整生成物/夹具逐字节同步由服务端仓
`node packages/protocol/bin/gen.mjs --check` 与 `check-compat` 核验。安卓 CI 也从兄弟仓运行生成器逐字节检查两锁与三件产物。

## 5. 升契约时的三步

1. **改契约与版本**：服务端仓 `pi-hub-server/packages/protocol` 改 `endpoints.json`（破坏性变更才升 `protocolVersion`），
   并升 `packages/protocol/package.json` 的 `version`（`packageVersion` 的来源；该文件是 private 元数据，不是独立发布包）。
2. **重生成**：`node pi-hub-server/packages/protocol/bin/gen.mjs --write`（或服务端 `scripts/gen-protocol.mjs --write` 转发壳）——
   由它写 `ProtocolGenerated.kt`、夹具快照与 android `protocol.lock.json`（**别手改产物，也别手改 lock**；漂移检查靠字节相等）。
3. **本地自证**：在本仓跑 `node scripts/protocol-check.mjs --require-contract` 和
   `node ../pi-hub-server/packages/protocol/bin/gen.mjs --check`，4/4 PASS 且三件产物与两锁逐字节同步再提交。

> 本节为历史入口记录（`client-intent-r1`）；T6 后协议不再独立发 npm 包，`packageVersion` 仍随
> `packages/protocol/package.json` 递增并随 server 同仓提交。

## 6. 发版硬线：契约一变就必须同步客户端生成物与 lock

**T6（D5）后不存在独立 npm 协议包**：协议真源在 `pi-hub-server/packages/protocol/`，
安卓 CI 检出 `../pi-hub-server` 兄弟仓并 `--require-contract`（契约缺席即红，不许退化成 SKIP）；所以：

- 本地 `source=sibling` 4/4 绿只证「生成物与本地契约同源」；推送前必须确认生成物/lock 已随契约
  同一次 `gen.mjs --write` 落地。
- **`packages/protocol/endpoints.json` 一变，就必须同步 bump `packages/protocol/package.json` 的 `version`
  并重生成 Web 和 Android 的三件产物 + 两份 lock**；漏了这一步安卓 CI 会红 —— **红是对的，不是噪音**：
  它说明契约与客户端 lock 不是同一次生成。
- 反例（2026-12-14 实测）：契约改动后没同步发布/重生成，`--require-contract` 读到旧契约 sha ≠ android lock
  ⇒ rc=1。修法只能是同步重生成，**不许**放宽 `--require-contract` 或给 CI 加 SKIP 后门。

发版顺序：服务端仓 bump `packages/protocol/package.json` → `node packages/protocol/bin/gen.mjs --write`
（落 android 产物与 lock）→ 本仓 `node scripts/protocol-check.mjs` 4/4 → 推 tag 让 CI 复核。
