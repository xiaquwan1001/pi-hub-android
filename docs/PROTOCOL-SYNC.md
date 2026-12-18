# 协议同步（客户端侧的自足判据）

> 真源：`protocol.lock.json` + `app/src/main/java/dev/pi/hub/ProtocolGenerated.kt`
> + `app/src/test/resources/protocol-fixtures.json`；门：`node scripts/protocol-check.mjs`
> （`client-intent-r1` L1）。契约本体在独立仓 `pi-hub-protocol` 的 `endpoints.json`（npm 包 `pi-hub-protocol`），本仓**只消费**。

## 1. 为什么客户端不再依赖同级 hub 仓

生成物由契约包 `pi-hub-protocol` 的生成器 `bin/gen.mjs` 落盘，但「生成物 ↔ 契约」过去只有服务端侧的
`gen.mjs --check` 在核；安卓仓缺席时那一步只打 `SKIP`（`androidReady`），而 `SKIP` 不是绿。
于是只有本仓时（CI、npm tarball 解包、单独 clone 安卓仓）客户端**一条协议判据都没有**。

`scripts/protocol-check.mjs` 补上的是「我这份生成物与锁一致」的自证：第 1–3 项只读本仓文件，
在没有契约的环境里照样能跑；第 4 项只在契约在场时做三方比对。同级独立仓 `../pi-hub-protocol`
只是**本机便利**（让人跑门时顺手拿到契约），不是依赖 —— CI 从 npm 装 `pi-hub-protocol` 并
用 `--require-contract` 要求 4 项真跑。

## 2. 4 项判据

| # | 判据 | 读的文件 | 缺席/不一致 |
|---|---|---|---|
| 1 | lock 自洽：`package === "pi-hub-protocol"`、`packageVersion` semver、`protocolVersion` 正整数、`contractSha256` 64 位小写 hex | `protocol.lock.json` | FAIL（第 1 项坏掉就没有比对基准，直接收口 rc=1） |
| 2 | 生成物头注释里的 `sha256`/`protocolVersion` = lock（只看头 5 行，后面是手写常量区） | `app/src/main/java/dev/pi/hub/ProtocolGenerated.kt` | FAIL |
| 3 | 夹具快照的 `sha256`/`protocolVersion` = lock（字段名以 `gen.mjs` 产出为准：顶层是 `sha256`） | `app/src/test/resources/protocol-fixtures.json` | FAIL |
| 4 | 契约在场时：`sha256(契约字节)` = `lock.contractSha256`、契约 `protocolVersion` = lock、契约旁 `package.json.version` = `lock.packageVersion` | 契约 + 同级 `package.json` | 契约缺席 ⇒ 整体 rc=77（SKIP 不是 PASS） |

## 3. 契约取数顺序（冻结）

`--contract <path>`（文件或目录） > `$PI_HUB_PROTOCOL_DIR`（目录） >
`<repo>/node_modules/pi-hub-protocol` > 套件布局兄弟仓 `../pi-hub-protocol`（取 `endpoints.json`，仅本机便利，非依赖）。
旧路径 `../pi-hub/protocol` 已随兼容软链一并删除，不再作候选。

命中的来源会打印成 `[protocol] 契约来源 source=arg|env|package|sibling <路径>` —— 「装没装」
不靠猜。前两者是**显式声明**：指到空目录/不存在时不会静默回落到后两者（否则「以为在验包，
其实在验同级仓」）。

## 4. 退出码（三态）

| rc | 含义 | 谁兜底 |
|---|---|---|
| `0` | 4 项全跑且全 PASS | `scripts/gate.sh --fast` 记 PASS |
| `1` | 任一项 FAIL；`--require-contract` 时第 4 项缺席也算 | gate 记 FAIL，CI 红 |
| `77` | 契约缺席：1–3 已跑、第 4 项未跑（**SKIP 不是 PASS**，规则 30） | `scripts/gate.sh --fast` 记 SKIP，整体退 77 |
| `2` | 用法错（未知参数 / `--contract` 缺值） | — |

`--require-contract` 把缺席的 `77` 升成 `1`：CI 的绿必须意味着「4 项真跑了」。
`--selftest` 在 `mktemp -d` 的合成副本上跑 5 组坏样本（改 lock sha / 改 `.kt` 头 sha /
改夹具 version / 契约 sha 不符 / 无契约 ⇒ 77）+ 基线必绿 + 缺席时 `--require-contract` 必红，
再加默认候选的正反控（合成兄弟仓 `../pi-hub-protocol` ⇒ 不带 `--contract` 也 rc=0、`source=sibling`；
删掉该兄弟仓 ⇒ 同一无参调用必须 rc=77 而不是 0），
每组断言退出码；自测不依赖本机有没有契约。

## 5. 升契约时的三步

1. **改契约与包版本**：契约仓 `pi-hub-protocol` 改 `endpoints.json`（改协议就同时升 `protocolVersion`），
   并升 `pi-hub-protocol/package.json` 的 `version`（`packageVersion` 的来源）。
2. **重生成**：`node pi-hub-protocol/bin/gen.mjs --write`（或包内 bin `pi-hub-protocol-gen --write`）—— 由它写 `ProtocolGenerated.kt`、夹具快照与
   android `protocol.lock.json`（**别手改产物，也别手改 lock**；漂移检查靠字节相等）。
3. **本地自证**：在本仓跑 `node scripts/protocol-check.mjs`，必须 4/4 PASS（`source=` 指向
   实际那份契约）再提交；CI 随后用 `npm i pi-hub-protocol`（当前 `^1.11.0`）+ `--require-contract` 复核。

> 本批（`client-intent-r1`）**不动契约端点**：`protocolVersion` 仍 1；`packageVersion` 由发布 lane
> 从 1.0.0 提到 1.1.0 并重发 npm 包（见下一节；当前最新为 1.11.x）。

## 6. 发版硬线：契约一变就必须重发协议包

**CI 装的是 npm 上已发布的 `pi-hub-protocol`，不是同级 `../pi-hub` 仓**，所以：

- 本地 `source=sibling` 4/4 绿 **≠** registry 绿；只证「生成物与本地契约同源」，不证「已发布包同源」。
- **`pi-hub-protocol` 的 `endpoints.json` 一变，就必须同步 bump `pi-hub-protocol/package.json` 的 `version` 并
  `npm publish`**（同时重生成 android 三件产物 + lock）；漏了这一步安卓 CI 会红 —— **红是对的，
  不是噪音**：它说明已发布包与客户端 lock 不是同一次生成。
- 反例（2026-12-14 实测）：契约在 `1.0.0` 发布后又改过，`npm i pi-hub-protocol@^1.0.0` 装到的
  tarball 内 `endpoints.json` sha = `23e3d989…`，而安卓 lock = `8c53722c…` ⇒ `--require-contract`
  rc=1。修法只能是重发协议包（本批提到 `1.1.0`），**不许**放宽 `--require-contract` 或给 CI 加 SKIP 后门。

发版顺序：契约仓 bump `pi-hub-protocol/package.json` → `npm publish` → `node pi-hub-protocol/bin/gen.mjs --write`
（落 android 产物与 lock）→ 本仓 `node scripts/protocol-check.mjs` 4/4 → 推 tag 让 CI 复核。
