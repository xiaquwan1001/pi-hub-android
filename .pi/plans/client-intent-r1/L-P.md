# L-P 报告：客户端协议独立（client-intent-r1 L1）

- lane：`L-P`（worker）；仓：`pi-hub-android`；日期：2026-12-14
- 文件域（只碰这 4 个）：`scripts/protocol-check.mjs`（新）、`scripts/gate.sh`、`.github/workflows/ci.yml`、`docs/PROTOCOL-SYNC.md`（新）
- 未触碰：`app/src/**`、`CHANGELOG.md`、`app/build.gradle.kts`、`protocol.lock.json`、`ProtocolGenerated.kt`、
  `.pi/plans/mobile-r3/check-ui.sh`、hub 仓 `protocol/package.json`；未跑 gradle。

## 1. 新增判据清单（`scripts/protocol-check.mjs`，零依赖：node:fs / node:path / node:crypto / node:url）

| # | 判据 | 读的数 | 失败口径 |
|---|---|---|---|
| 1 | lock 自洽：`package==="pi-hub-protocol"`、`packageVersion` semver、`protocolVersion` 正整数、`contractSha256` 64 位小写 hex | `protocol.lock.json` | FAIL（第 1 项坏 ⇒ 直接收口 rc=1，不做连锁误报） |
| 2 | `.kt` 头 5 行的 `sha256` / `protocolVersion` = lock | `app/src/main/java/dev/pi/hub/ProtocolGenerated.kt` | FAIL |
| 3 | 夹具的 `sha256` / `protocolVersion` = lock | `app/src/test/resources/protocol-fixtures.json` | FAIL |
| 4 | 契约在场时：`sha256(契约字节)` = `lock.contractSha256`、契约 `protocolVersion` = lock、契约旁 `package.json.version` = `lock.packageVersion` | 契约（+ 同级 package.json） | 契约缺席 ⇒ rc=77；在场但任一不符 ⇒ rc=1 |

口径说明（与 PLAN 字面的一处对齐）：夹具顶层字段**实测是 `sha256`**（`protocol/bin/gen.mjs` 产出），
不是 PLAN §1 写的 `contractSha256`；判据按生成器字段名取 `sha256`，缺字段即 FAIL 并提示字段名。

## 2. 取数来源实测（`source=arg|env|package|sibling`）

| 场景 | 命令 | 打印 | rc |
|---|---|---|---|
| 同级 hub 仓（本机默认） | `node scripts/protocol-check.mjs` | `source=sibling /home/xuqianhui/pi-hub-suite/pi-hub/protocol/endpoints.json`；`PASS（4/4 项…packageVersion 1.1.0）` | 0 |
| npm 包（模拟 CI，本地打 1.1.0 tarball 装进临时 prefix） | `npm i --no-save --prefix "$T/proto" pi-hub-protocol-1.1.0.tgz` → `PI_HUB_PROTOCOL_DIR=$T/proto/node_modules/pi-hub-protocol node scripts/protocol-check.mjs --require-contract` | `source=env …/node_modules/pi-hub-protocol/endpoints.json`；`PASS（4/4 项…packageVersion 1.1.0）` | 0 |
| 仓内 `node_modules`（复制最小仓副本验证顺序） | 同上但无 env | `source=package …/node_modules/pi-hub-protocol/endpoints.json`；PASS 4/4 | 0 |
| 显式 `--contract`（文件） | `--contract ../pi-hub/protocol/endpoints.json` | `source=arg …`；PASS 4/4 | 0 |
| 显式 `--contract`（目录） | `--contract ../pi-hub/protocol` | `source=arg`；PASS 4/4 | 0 |

优先级实测：`--contract` > `$PI_HUB_PROTOCOL_DIR` > `<repo>/node_modules` > `../pi-hub/protocol`；
显式声明指到空目录/不存在时**不回落**（打印 `source=env|arg` 后按缺席处理）。

## 3. `--selftest`：5 组坏样本 + 基线 + `--require-contract` 升红（全部断言退出码）

`node scripts/protocol-check.mjs --selftest`（合成 `mktemp -d` 最小仓，契约/lock 都是合成的，不依赖本机有无契约）：

```
SELFTEST OK 基线（4 项全跑）（期望 rc=0，实际 rc=0）
SELFTEST OK 改 lock.contractSha256 一位（期望 rc=1，实际 rc=1）
SELFTEST OK 改 ProtocolGenerated.kt 头 sha256（期望 rc=1，实际 rc=1）
SELFTEST OK 改 protocol-fixtures.json 的 protocolVersion（期望 rc=1，实际 rc=1）
SELFTEST OK 契约 sha256 与 lock 不符（期望 rc=1，实际 rc=1）
SELFTEST OK 契约缺席（无 --contract / 无 env / 无候选）（期望 rc=77，实际 rc=77）
SELFTEST OK 契约缺席 + --require-contract（期望 rc=1，实际 rc=1）
SELFTEST OK（0 组不符合预期）
```
（⇒ `rc=0`。契约 sha 坏样本另带一条断言：报错文案必须指向 `契约 sha256=`，避免「红了但红错地方」。）

## 4. 三态回归实测（真仓，注入-复原）

| 注入 | 命令 | rc | 读到的 FAIL |
|---|---|---|---|
| lock sha 改一位 | `node scripts/protocol-check.mjs`（文件已复原） | 1 | `.kt 头 sha256=8c53722c…，lock=1c53722c…` |
| `.kt` 头 sha 改一位 | 同上 | 1 | `.kt 头 sha256=3c53722c…，lock=8c53722c…` |
| 夹具 `protocolVersion` 改 2 | 同上 | 1 | `protocol-fixtures.json protocolVersion=2，lock=1` |
| 契约副本尾部加一字节 | `--contract /tmp/pc-contract/endpoints.json` | 1 | `契约 sha256=845f92f7…，lock=8c53722c…` |
| 契约藏起来（env 指空目录） | `PI_HUB_PROTOCOL_DIR=$(mktemp -d) node scripts/protocol-check.mjs` | **77** | 1–3 PASS、第 4 项 SKIP |
| 同上 + `--require-contract` | 同上加 flag | **1** | `--require-contract：契约缺席即红` |
| 同上经聚合门 | `PI_HUB_PROTOCOL_DIR=$(mktemp -d) bash scripts/gate.sh --fast` | **77** | `[android-gate] SKIP（mode=fast FAIL=0 SKIP=1）` |
| 复原后 | `node scripts/protocol-check.mjs` | 0 | `PASS（4/4 项；source=sibling…）` |

注入后逐文件复原；`git status` 里 `protocol.lock.json` / `.kt` / 夹具**无残留改动**（见 §6）。
用法错实测：`--contract` 缺值 ⇒ rc=2；`--bogus` ⇒ rc=2；`--help` ⇒ rc=0。

## 5. 接线

### `scripts/gate.sh --fast`（三态照现有 `pass/skip/fail`）

```bash
if command -v node >/dev/null 2>&1; then
  run_gate "protocol-check（lock / ProtocolGenerated.kt / 夹具 / 契约三方）" node scripts/protocol-check.mjs
else
  skip "protocol-check（node 不在 PATH：缺环境退 77 不是绿）"
fi
```
`run_gate` 已把子门 rc=77 记 **SKIP**（`SKIPS+1`，整体退 77），不记 PASS。
实测：本机 `bash scripts/gate.sh --fast` ⇒ `PASS（mode=fast FAIL=0 SKIP=0）`、rc=0；契约藏起来 ⇒ `SKIP=1`、rc=77。
（`--help` 的 `sed -n '2,18p'` 随注释新增两行改为 `2,19p`，避免截断「汇总行」那一行。）

### CI `.github/workflows/ci.yml`（assemble job 的 unit-test 段之前）

```yaml
      # 客户端协议自足（client-intent-r1 L1）：从 npm 装协议包，绿必须意味着 4 项判据真跑了。
      # 不用同级 `../pi-hub` 仓（CI 里没有），也不许退化成 77 ⇒ `--require-contract`。
      # 装的是**已发布包**，不是同级仓：本地 sibling 绿 ≠ registry 绿，契约一变就必须重发协议包。
      - name: Protocol self-sufficiency (client-side)
        run: |
          set -euo pipefail
          npm i --no-save --prefix "$RUNNER_TEMP/proto" pi-hub-protocol@^1.1.0
          PI_HUB_PROTOCOL_DIR="$RUNNER_TEMP/proto/node_modules/pi-hub-protocol" \
            node scripts/protocol-check.mjs --require-contract
```

### `docs/PROTOCOL-SYNC.md`

4 项判据表、取数顺序（含 `source=`）、退出码三态（0/1/77/2 + `--require-contract` 升红）、
升契约三步（改契约与包版本 → `gen.mjs --write` → 本地 4/4）、**§6 发版硬线**：契约一变必须 bump
`protocol/package.json` + `npm publish`，否则安卓 CI 红（红是对的），且「本地 sibling 绿 ≠ registry 绿」。

## 6. 影响面 / 工作区核对

`git status --short`（本 lane 新增/改动）：

```
 M .github/workflows/ci.yml
 M scripts/gate.sh
?? docs/PROTOCOL-SYNC.md
?? scripts/protocol-check.mjs
```
（同仓另有 `L-A` 的 `app/src/main/java/dev/pi/hub/Ui.kt`、`RunCollapse.kt`、`RunCollapseTest.kt`、
`.pi/plans/mobile-r3/check-ui.sh`，以及发布 lane 已重生成的 `protocol.lock.json`（`packageVersion` 1.1.0），
都不是本 lane 写的；`gate --fast` 读到的 check-ui 已含 L-A 的改动并通过。）

## 7. 裁决记录（父会话 2026-12-14，need_decision → A）

实测发现按原任务书 `pi-hub-protocol@^1.0.0` 接 CI 会直接红：
- registry 的 `pi-hub-protocol@1.0.0`（2026-12-13 发布）tarball 内 `endpoints.json` sha = `23e3d989…`；
- 契约在 2026-12-14（hub `36797b6`）又改过，安卓 lock 现指 `8c53722c…`；
- 现场读数：`npm i …@^1.0.0` + `--require-contract` ⇒ `rc=1`，报 `契约 sha256=23e3d989…，lock=8c53722c…`。
  （不是判据误报：`source=sibling` 4/4 绿、契约字节哈希与 lock 完全一致。）

父会话裁决 = **A 修根因**：`protocol/package.json` 已提到 `1.1.0` 并由父会话重发 npm 包；本 lane 据此把
CI 版本范围改成 `^1.1.0`、`--require-contract` 保留、不加 SKIP 后门，并在文档写清发版硬线。
用本地 `npm pack` 出的 **1.1.0** tarball 走一遍 CI 的 env 分支已验绿（§2）。

## 8. 遗留风险

1. **registry 侧 `pi-hub-protocol@1.1.0` 尚未发布**（实测 `npm view pi-hub-protocol versions` 仍是
   `['0.0.0-stage','1.0.0']`）。发布前本 CI 步骤会红（`npm i …@^1.1.0` 解析不到版本）——这是裁决 A 的
   已知前序条件，父会话收口发版前请先 `npm publish protocol/`（我未执行、也未改 hub 的 protocol/package.json）。
2. CI 只在 GitHub 云 runner 上真跑；本 lane 不跑 gradle、不推 tag，CI 的首次真绿要等 push/tag run 后
   `gh run watch` 复核。
3. 判据 4 要求契约旁有 `package.json`：只解出 `endpoints.json` 的非常规安装（例如手工拷单个文件）会
   FAIL（无法核 `packageVersion`）——这是有意的「缺一不可」，若将来出现这种用法需先补 package.json。
4. 夹具字段名是 `sha256`（生成器真源）；PLAN §1 的 `contractSha256` 是笔误口径，后续文档别混用两个名字。

verdict: **PASS（L1 协议独立已落地并接线；唯一前序条件 = 父会话把 pi-hub-protocol@1.1.0 发到 npm，发布后 CI 才可能真绿）**
