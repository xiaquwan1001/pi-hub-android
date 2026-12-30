#!/usr/bin/env node
/**
 * 客户端的「协议自足」判据（client-intent-r1 / PLAN §1 L1）。
 *
 * 为什么存在：安卓仓的生成物（`ProtocolGenerated.kt` + `protocol-fixtures.json` + `protocol.lock.json`）
 * 由 hub 仓的生成器落盘，但**判漂移**过去只有 hub 侧的 `gen.mjs --check`；安卓仓缺席时那一步只打
 * SKIP（`protocol/bin/gen.mjs` 的 `androidReady`），于是「只有本仓」的前提下一条协议判据都没有。
 * 本脚本把 4 项判据装进客户端仓：装不装协议包、有没有同级 hub 仓，都不影响 1–3 项的自证。
 *
 * 4 项判据（全部只读，不改任何文件）：
 *   1) `protocol.lock.json` 自洽：package 名、packageVersion semver、protocolVersion 正整数、
 *      contractSha256 = 64 位小写 hex；
 *   2) `ProtocolGenerated.kt` 头 5 行注释里的 sha256 / protocolVersion = lock；
 *   3) `app/src/test/resources/protocol-fixtures.json` 的 `sha256` / `protocolVersion` = lock
 *      （字段名以生成器 `protocol/bin/gen.mjs` 产出为准：顶层是 `sha256`，不是 `contractSha256`）；
 *   4) **契约在场时**：sha256(契约文件字节) = lock.contractSha256、契约 `protocolVersion` = lock、
 *      契约包 `package.json.version` = lock.packageVersion；
 *      并且 `Api.kt` 不得残留契约已声明端点的路径字面量（按契约 path 模板归一化匹配：
 *      `:name` 占位符匹配 `$id` / `${...}` / 具体值；注释内引用不算；例外逐条写进
 *      [API_PATH_LITERAL_WHITELIST] 并写理由）。
 *      路径消费必须走 `ProtocolPaths.path("<endpoint id>", ...)`。
 *
 * 契约取数顺序（冻结，命中即停，并打印 `source=`）：
 *   `--contract <path>` > `$PI_HUB_PROTOCOL_DIR` > `../pi-hub-server/packages/protocol`
 *   —— 前两者是显式声明（指到空目录/不存在也**不**静默回落，源码里就是 `source=arg|env`）；
 *   后者是本机便利（maintenance-slim-r2 T6 起协议并入 server 仓内 packages/protocol，只为本机能跑，
 *   不构成独立 npm 依赖，见 docs/PROTOCOL-SYNC.md）。协议不再有独立发布包（元数据 `@pi-hub/protocol`）。
 *
 * 退出码（冻结）：
 *   0  = 4 项全跑且全 PASS；
 *   1  = 任一项 FAIL（含 `--require-contract` 时第 4 项的缺席）；
 *   77 = 契约缺席：1–3 已跑、第 4 项未跑（SKIP 不是 PASS，规则 30）；
 *   2  = 用法错（未知参数 / `--contract` 缺值）。
 *
 * `--selftest`：在 `mktemp -d` 里合成一份最小仓副本，跑坏样本（改 lock sha / 改 .kt 头 sha /
 * 改夹具 version / 契约 sha 不符 / Api.kt 残留端点路径字面量（无占位与带占位符）/ 无契约）并断言
 * 各自的退出码；另加基线（必绿，含注释引用与白名单文本不误报）与 `--require-contract` 升红两条；
 * 末尾补默认候选的正反控：合成兄弟仓 `../pi-hub-server/packages/protocol` ⇒ 不带 `--contract` 也 rc=0（source=sibling），
 * 把该协议目录删掉（禁用默认候选）⇒ 同一无参调用必须 rc=77 而不是 0。
 * 自测**不依赖**本机有没有契约（契约、lock 与兄弟仓都是合成的）。
 *
 * 零依赖：只用 `node:fs` / `node:path` / `node:crypto` / `node:url`。
 */
import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";
import { fileURLToPath } from "node:url";

const SELF = fileURLToPath(import.meta.url);
const REPO = path.resolve(path.dirname(SELF), "..");

const LOCK_FILE = "protocol.lock.json";
const KT_FILE = "app/src/main/java/dev/pi/hub/ProtocolGenerated.kt";
const FIXTURES_FILE = "app/src/test/resources/protocol-fixtures.json";
/** A4 承接的新落点（显式 `--protocol-verifier` 才读；默认仍读旧 app/ 路径，锁固定在仓根）。 */
const VERIFIER_KT_FILE = "protocol-verifier/src/main/kotlin/dev/pi/hub/ProtocolGenerated.kt";
const VERIFIER_FIXTURES_FILE = "protocol-verifier/src/test/resources/protocol-fixtures.json";
const API_FILE = "app/src/main/java/dev/pi/hub/Api.kt";
/** A4 批次4 并行入口（显式 `--legacy-compat`）：C 的真实消费源码；1–3 仍看 V 的生成物（`--protocol-verifier` 同语义）。 */
const COMPAT_API_FILE = "legacy-compat/src/main/java/dev/pi/hub/Api.kt";
const LOCK_PACKAGE = "@pi-hub/protocol";
const SHA_RE = /^[0-9a-f]{64}$/;
const SEMVER_RE = /^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?$/;
/** `.kt` 头注释只有 5 行是生成器写的；再往后手写的常量不该被当协议元数据解析。 */
const KT_HEADER_LINES = 5;

const sha256 = (buf) => crypto.createHash("sha256").update(buf).digest("hex");
const readText = (file) => fs.readFileSync(file, "utf8");
const readJson = (file) => JSON.parse(readText(file));

/**
 * `Api.kt` 里允许保留的契约端点文本例外（不是请求路径）；**每条必须写理由**。
 * 命中按所在行包含 [match] 判定（整行跳过）：只放“文案里引用了路由名”这类不改路径语义的文本。
 * 非契约路径（如 `/v1/admin` 拼接前缀）不在本判据的模板集合内，本就不命中。
 */
const API_PATH_LITERAL_WHITELIST = [
  {
    match: "/v1/pair/status 显示的指纹",
    reason:
      "HubTlsPinException 的用户提示文案引用电脑端 `pi-hub token --pair` / 配对状态路由名（不是请求路径，文案与电脑端保持一致）",
  },
];

/** 去掉 Kotlin 行/块注释（字符串内的 `//`/`/*` 不算注释；换行保留，行号不变）。 */
function stripKotlinComments(src) {
  let out = "";
  let i = 0;
  let blockDepth = 0;
  let inLine = false;
  let inString = false;
  let rawString = false;
  while (i < src.length) {
    const ch = src[i];
    const next = src[i + 1];
    if (inLine) {
      if (ch === "\n") {
        inLine = false;
        out += ch;
      } else out += " ";
      i++;
      continue;
    }
    if (blockDepth > 0) {
      if (ch === "/" && next === "*") {
        blockDepth++;
        out += "  ";
        i += 2;
        continue;
      }
      if (ch === "*" && next === "/") {
        blockDepth--;
        out += "  ";
        i += 2;
        continue;
      }
      out += ch === "\n" ? "\n" : " ";
      i++;
      continue;
    }
    if (inString) {
      if (rawString) {
        if (ch === '"' && next === '"' && src[i + 2] === '"') {
          inString = false;
          rawString = false;
          out += '"""';
          i += 3;
          continue;
        }
        out += ch;
        i++;
        continue;
      }
      if (ch === "\\") {
        out += ch + (next ?? "");
        i += 2;
        continue;
      }
      if (ch === '"') {
        inString = false;
        out += ch;
        i++;
        continue;
      }
      out += ch;
      i++;
      continue;
    }
    if (ch === "'") {
      // 字符字面量（`'"'` 这种）不成对地含引号：整段照抄，不能让双引号状态错位。
      out += ch;
      i++;
      while (i < src.length) {
        const c = src[i];
        out += c;
        i++;
        if (c === "\\") {
          if (i < src.length) {
            out += src[i];
            i++;
          }
          continue;
        }
        if (c === "'" || c === "\n") break;
      }
      continue;
    }
    if (ch === "/" && next === "/") {
      inLine = true;
      out += "  ";
      i += 2;
      continue;
    }
    if (ch === "/" && next === "*") {
      blockDepth = 1;
      out += "  ";
      i += 2;
      continue;
    }
    if (ch === '"' && next === '"' && src[i + 2] === '"') {
      inString = true;
      rawString = true;
      out += '"""';
      i += 3;
      continue;
    }
    if (ch === '"') {
      inString = true;
      out += ch;
      i++;
      continue;
    }
    out += ch;
    i++;
  }
  return out;
}

const escapeRegExp = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
/** 源码侧占位符：`$id` / `${URLEncoder.encode(id, "UTF-8")}` / 具体值（含拼接时的零宽结束）。 */
const SRC_PLACEHOLDER = '(?:\\$\\{[^}]*\\}|\\$[A-Za-z_][A-Za-z0-9_]*|[^/?#"\\s]+|(?="))';

/** 按契约 path 模板做归一化匹配（`:name` → 源码占位符），返回 Api.kt（已剥注释）里的残留字面量。 */
function findContractPathLiterals(source, contract) {
  const code = stripKotlinComments(source);
  const endpoints = Array.isArray(contract?.endpoints) ? contract.endpoints : [];
  const hits = [];
  const seen = new Set();
  for (const endpoint of endpoints) {
    if (!endpoint || typeof endpoint.path !== "string" || !endpoint.path) continue;
    const pieces = endpoint.path.split(/:([A-Za-z][A-Za-z0-9_]*)/g);
    let pattern = "";
    for (let k = 0; k < pieces.length; k++) {
      pattern += k % 2 === 0 ? escapeRegExp(pieces[k]) : SRC_PLACEHOLDER;
    }
    pattern += "(?![A-Za-z0-9_/\\-$])";
    const re = new RegExp(pattern, "g");
    for (const m of code.matchAll(re)) {
      const lineStart = code.lastIndexOf("\n", m.index) + 1;
      const lineEndRaw = code.indexOf("\n", m.index);
      const lineEnd = lineEndRaw < 0 ? code.length : lineEndRaw;
      const lineText = code.slice(lineStart, lineEnd);
      if (API_PATH_LITERAL_WHITELIST.some((entry) => lineText.includes(entry.match))) continue;
      const line = code.slice(0, m.index).split("\n").length;
      const key = `${line}:${m[0]}`;
      if (seen.has(key)) continue;
      seen.add(key);
      hits.push({ id: endpoint.id, line, literal: m[0], lineText });
    }
  }
  return hits.sort((a, b) => a.line - b.line);
}

/**
 * 解析契约候选（不判存在性：显式声明缺失要能被报告成「缺席」而不是静默回落）。
 * @returns {{source:"arg"|"env"|"package"|"sibling", dir:string, entry:string|null}|null}
 */
function resolveContract(repo, contractArg, envDir) {
  if (contractArg) {
    const abs = path.resolve(contractArg);
    const isDir = fs.existsSync(abs) && fs.statSync(abs).isDirectory();
    return { source: "arg", dir: isDir ? abs : path.dirname(abs), entry: isDir ? null : abs };
  }
  if (envDir) return { source: "env", dir: path.resolve(envDir), entry: null };
  // 套件布局下的 server 仓内协议目录（T6 / D5：协议已并入 pi-hub-server/packages/protocol，无独立 npm 包）
  const sibling = path.resolve(repo, "..", "pi-hub-server", "packages", "protocol");
  if (fs.existsSync(path.join(sibling, "endpoints.json"))) return { source: "sibling", dir: sibling, entry: null };
  return null;
}

/**
 * 跑一次 4 项判据（不 `process.exit`：`--selftest` 要在同进程里断言退出码）。
 * @returns {{code:number, fails:string[], contractAbsent:boolean}}
 */
export function runCheck({ repo, contractArg = null, envDir = null, requireContract = false, verifier = false, compat = false, log = console.log }) {
  const useVerifier = verifier || compat;
  const fails = [];
  const say = (line) => log(line);
  const fail = (line) => {
    fails.push(line);
    say(`[protocol] FAIL ${line}`);
  };
  let skipped = false;

  // ---------- 1) lock 自洽 ----------
  const lockPath = path.join(repo, LOCK_FILE);
  let lock = null;
  if (!fs.existsSync(lockPath)) {
    fail(`缺 ${LOCK_FILE}（生成物与契约的锁文件，客户端自足判据的锚）`);
  } else {
    const lockRaw = readText(lockPath);
    try {
      lock = JSON.parse(lockRaw);
    } catch (err) {
      fail(`${LOCK_FILE} 不是合法 JSON：${err.message}`);
    }
    if (lock) {
      const keys = Object.keys(lock);
      const expectedKeys = ["package", "packageVersion", "protocolVersion", "contractSha256"];
      for (const k of expectedKeys) if (!(k in lock)) fail(`${LOCK_FILE} 缺字段 ${k}`);
      for (const extra of keys.filter((k) => !expectedKeys.includes(k))) {
        fail(`${LOCK_FILE} 多出未声明字段 ${extra}`);
      }
      if (lock.package !== LOCK_PACKAGE) fail(`${LOCK_FILE} package=${JSON.stringify(lock.package)}，期望 ${LOCK_PACKAGE}`);
      if (!SEMVER_RE.test(String(lock.packageVersion ?? ""))) {
        fail(`${LOCK_FILE} packageVersion=${JSON.stringify(lock.packageVersion)} 不是 semver`);
      }
      if (!Number.isInteger(lock.protocolVersion) || lock.protocolVersion <= 0) {
        fail(`${LOCK_FILE} protocolVersion=${JSON.stringify(lock.protocolVersion)} 不是正整数`);
      }
      if (!SHA_RE.test(String(lock.contractSha256 ?? ""))) {
        fail(`${LOCK_FILE} contractSha256=${JSON.stringify(lock.contractSha256)} 不是 64 位小写 hex`);
      }
      // 规范生成内容逐字节：多字段/格式/正文漂移都算内容漂移，不能只看四字段值。
      const canonical = `${JSON.stringify(
        {
          package: lock.package,
          packageVersion: lock.packageVersion,
          protocolVersion: lock.protocolVersion,
          contractSha256: lock.contractSha256,
        },
        null,
        2,
      )}\n`;
      if (lockRaw !== canonical) {
        fail(`${LOCK_FILE} 内容与生成器规范格式逐字节不一致（多字段/顺序/空白/正文漂移）`);
      }
    }
  }
  if (!lock || fails.length) {
    // 1 项坏掉就没有可比对的基准：后面的比对只会连锁误报，直接收口。
    say(`[protocol] FAIL（第 1 项 lock 自洽未过，后续比对无基准；FAIL=${fails.length}）`);
    return { code: 1, fails, contractAbsent: false };
  }

  // ---------- 2) ProtocolGenerated.kt 头注释 + 并行副本逐字节 ----------
  const ktRel = useVerifier ? VERIFIER_KT_FILE : KT_FILE;
  const ktPath = path.join(repo, ktRel);
  if (!fs.existsSync(ktPath)) {
    fail(`缺 ${ktRel}（安卓协议常量生成物）`);
  } else {
    const header = readText(ktPath).split("\n").slice(0, KT_HEADER_LINES).join("\n");
    const sha = header.match(/sha256\s+([0-9a-f]{64})/)?.[1] ?? null;
    const version = Number(header.match(/protocolVersion\s+(\d+)/)?.[1] ?? NaN);
    if (!sha) fail(`${ktRel} 头 ${KT_HEADER_LINES} 行里找不到 sha256（生成物的来源头被删？跑 hub 的 gen.mjs --write 重生成）`);
    else if (sha !== lock.contractSha256) fail(`${ktRel} 头 sha256=${sha}，lock=${lock.contractSha256}`);
    if (!Number.isInteger(version)) fail(`${ktRel} 头 ${KT_HEADER_LINES} 行里找不到 protocolVersion`);
    else if (version !== lock.protocolVersion) fail(`${ktRel} 头 protocolVersion=${version}，lock=${lock.protocolVersion}`);
  }
  // 新旧副本并跑：显式 verifier 模式必须两边都在且逐字节一致；默认模式若新副本在场也核一致
  // （这样只改正文不改头部的漂移同样红，不再只验头部）。
  const oldKtPath = path.join(repo, KT_FILE);
  const newKtPath = path.join(repo, VERIFIER_KT_FILE);
  if (useVerifier || fs.existsSync(newKtPath)) {
    for (const [label, file] of [["旧 app KT", oldKtPath], ["protocol-verifier KT", newKtPath]]) {
      if (!fs.existsSync(file)) fail(`缺 ${label} ${path.relative(repo, file)}（新旧并行逐字节比对需要两端都在）`);
    }
    if (fs.existsSync(oldKtPath) && fs.existsSync(newKtPath) && !fs.readFileSync(oldKtPath).equals(fs.readFileSync(newKtPath))) {
      fail(`KT 新旧副本逐字节不一致（${KT_FILE} ≠ ${VERIFIER_KT_FILE}；正文漂移）`);
    }
  }

  // ---------- 3) 夹具快照 ----------
  const fixturesRel = useVerifier ? VERIFIER_FIXTURES_FILE : FIXTURES_FILE;
  const fixturesPath = path.join(repo, fixturesRel);
  if (!fs.existsSync(fixturesPath)) {
    fail(`缺 ${fixturesRel}（单测的协议夹具快照）`);
  } else {
    let fixtures = null;
    try {
      fixtures = readJson(fixturesPath);
    } catch (err) {
      fail(`${fixturesRel} 不是合法 JSON：${err.message}`);
    }
    if (fixtures) {
      const sha = fixtures.sha256;
      if (sha === undefined) fail(`${fixturesRel} 缺 sha256 字段（生成器 gen.mjs 的字段名）`);
      else if (sha !== lock.contractSha256) fail(`${fixturesRel} sha256=${sha}，lock=${lock.contractSha256}`);
      if (fixtures.protocolVersion !== lock.protocolVersion) {
        fail(`${fixturesRel} protocolVersion=${JSON.stringify(fixtures.protocolVersion)}，lock=${lock.protocolVersion}`);
      }
    }
  }
  const oldFixturesPath = path.join(repo, FIXTURES_FILE);
  const newFixturesPath = path.join(repo, VERIFIER_FIXTURES_FILE);
  if (useVerifier || fs.existsSync(newFixturesPath)) {
    for (const [label, file] of [["旧 app 夹具", oldFixturesPath], ["protocol-verifier 夹具", newFixturesPath]]) {
      if (!fs.existsSync(file)) fail(`缺 ${label} ${path.relative(repo, file)}（新旧并行逐字节比对需要两端都在）`);
    }
    if (fs.existsSync(oldFixturesPath) && fs.existsSync(newFixturesPath) &&
        !fs.readFileSync(oldFixturesPath).equals(fs.readFileSync(newFixturesPath))) {
      fail(`夹具快照新旧副本逐字节不一致（${FIXTURES_FILE} ≠ ${VERIFIER_FIXTURES_FILE}；正文漂移）`);
    }
  }
  if (useVerifier && fs.existsSync(path.join(repo, "protocol-verifier", LOCK_FILE))) {
    fail(`禁止 protocol-verifier/${LOCK_FILE}：安卓锁必须保持在仓根 ${LOCK_FILE} 原位`);
  }

  // ---------- 4) 契约在场时的三方比对 ----------
  const candidate = resolveContract(repo, contractArg, envDir);
  const contractFile = candidate ? (candidate.entry ?? path.join(candidate.dir, "endpoints.json")) : null;
  if (candidate) say(`[protocol] 契约来源 source=${candidate.source} ${contractFile}`);
  if (!candidate || !fs.existsSync(contractFile)) {
    skipped = true;
    say(
      `[protocol] SKIP 第 4 项（契约缺席：source=${candidate?.source ?? "none"} ${contractFile ?? "—"}；` +
        "1–3 项已跑，缺席不是绿）",
    );
  } else {
    const bytes = fs.readFileSync(contractFile);
    const actualSha = sha256(bytes);
    if (actualSha !== lock.contractSha256) {
      fail(`契约 sha256=${actualSha}，lock=${lock.contractSha256}（契约与生成物不是同一次生成）`);
    }
    let contract = null;
    try {
      contract = JSON.parse(bytes.toString("utf8"));
    } catch (err) {
      fail(`契约不是合法 JSON：${err.message}`);
    }
    if (contract) {
      if (contract.protocolVersion !== lock.protocolVersion) {
        fail(`契约 protocolVersion=${JSON.stringify(contract.protocolVersion)}，lock=${lock.protocolVersion}`);
      }
      // ---------- 4b) Api.kt 不得残留契约端点路径字面量（走 ProtocolPaths.path(id, ...)） ----------
      const apiRel = compat ? COMPAT_API_FILE : API_FILE;
      const apiPath = path.join(repo, apiRel);
      if (!fs.existsSync(apiPath)) {
        fail(`缺 ${apiRel}（契约在场时要核它没有残留契约端点路径字面量）`);
      } else {
        for (const hit of findContractPathLiterals(readText(apiPath), contract)) {
          fail(
            `${apiRel}:${hit.line} 残留契约端点「${hit.id}」路径字面量 ${JSON.stringify(hit.literal)}` +
              `（应改走 ProtocolPaths.path("${hit.id}", ...)）：${hit.lineText.trim()}`,
          );
        }
      }
    }
    const pkgPath = path.join(candidate.dir, "package.json");
    if (!fs.existsSync(pkgPath)) {
      fail(`契约旁缺 package.json（${pkgPath}）：无法核 packageVersion`);
    } else {
      const pkg = readJson(pkgPath);
      if (pkg.version !== lock.packageVersion) {
        fail(`${pkgPath} version=${JSON.stringify(pkg.version)}，lock=${lock.packageVersion}`);
      }
    }
  }

  if (fails.length) {
    say(`[protocol] FAIL（FAIL=${fails.length} SKIP=${skipped ? 1 : 0}）`);
    return { code: 1, fails, contractAbsent: skipped };
  }
  if (skipped) {
    if (requireContract) {
      say("[protocol] FAIL（--require-contract：契约缺席即红，绿必须意味着 4 项真跑了）");
      return { code: 1, fails: ["--require-contract 但契约缺席"], contractAbsent: true };
    }
    say(`[protocol] SKIP（1–3 PASS、第 4 项未跑；${LOCK_FILE} 与两份生成物自洽，但没核过契约本体）`);
    return { code: 77, fails, contractAbsent: true };
  }
  say(
    `[protocol] PASS（4/4 项；source=${candidate.source}；contractSha256 ${lock.contractSha256.slice(0, 12)}… ` +
      `protocolVersion ${lock.protocolVersion} packageVersion ${lock.packageVersion}）`,
  );
  return { code: 0, fails, contractAbsent: false };
}

// ---------- 自测：坏样本必须红，基线必须绿 ----------
function selftest() {
  const tmp = fs.mkdtempSync(path.join(fs.realpathSync(process.env.TMPDIR ?? "/tmp"), "protocol-check-android-"));
  const repo = path.join(tmp, "pi-hub-android");
  const contractDir = path.join(tmp, "contract");
  const siblingDir = path.join(tmp, "pi-hub-server", "packages", "protocol");
  const lockFile = path.join(repo, LOCK_FILE);
  const ktFile = path.join(repo, KT_FILE);
  const fixturesFile = path.join(repo, FIXTURES_FILE);
  const verifierKtFile = path.join(repo, VERIFIER_KT_FILE);
  const verifierFixturesFile = path.join(repo, VERIFIER_FIXTURES_FILE);
  const apiFile = path.join(repo, API_FILE);
  const compatApiFile = path.join(repo, COMPAT_API_FILE);
  const contractFile = path.join(contractDir, "endpoints.json");
  const packageFile = path.join(contractDir, "package.json");

  // 合成一份最小样本：自测不依赖本机是否装了契约（CI 里没有同级 hub 仓也能跑）。
  // 端点故意含无占位（health）与带占位符（session-detail）两种，白名单用 pair-status 验不误报。
  const contractText = `${JSON.stringify(
    {
      protocolVersion: 1,
      endpoints: [
        { id: "health", method: "GET", path: "/v1/health", auth: "device" },
        { id: "session-detail", method: "GET", path: "/v1/sessions/:id", auth: "device" },
        { id: "pair-status", method: "GET", path: "/v1/pair/status", auth: "none" },
      ],
      events: [],
      errors: [],
    },
    null,
    2,
  )}\n`;
  const contractSha = sha256(Buffer.from(contractText));
  const lockText = (sha) =>
    `${JSON.stringify(
      { package: LOCK_PACKAGE, packageVersion: "1.0.0", protocolVersion: 1, contractSha256: sha },
      null,
      2,
    )}\n`;
  const ktText = (sha) =>
    [
      "package dev.pi.hub",
      "",
      "// 由协议生成器（packages/protocol/bin/gen.mjs）生成，勿手改。",
      `// 契约：protocol/endpoints.json（sha256 ${sha}）· protocolVersion 1`,
      "// 重新生成：node protocol/bin/gen.mjs --write",
      "",
    ].join("\n");
  const fixturesText = (sha, version) =>
    `${JSON.stringify({ protocolVersion: version, sha256: sha, fixtures: [] }, null, 2)}\n`;
  const apiBaseline = [
    "package dev.pi.hub",
    "",
    "class HubApi {",
    "    // 注释里引用 /v1/health 不算契约路径字面量（剥注释后不匹配）",
    '    fun health() = req(ProtocolPaths.path("health"))',
    '    fun sessionDetail(id: String) = req(ProtocolPaths.path("session-detail", "id" to id))',
    '    fun hint() = "/v1/pair/status 显示的指纹"',
    "}",
    "",
  ].join("\n");

  fs.mkdirSync(path.dirname(ktFile), { recursive: true });
  fs.mkdirSync(path.dirname(fixturesFile), { recursive: true });
  fs.mkdirSync(path.dirname(verifierKtFile), { recursive: true });
  fs.mkdirSync(path.dirname(verifierFixturesFile), { recursive: true });
  fs.mkdirSync(contractDir, { recursive: true });
  fs.writeFileSync(lockFile, lockText(contractSha));
  fs.writeFileSync(ktFile, ktText(contractSha));
  fs.writeFileSync(fixturesFile, fixturesText(contractSha, 1));
  fs.writeFileSync(verifierKtFile, ktText(contractSha));
  fs.writeFileSync(verifierFixturesFile, fixturesText(contractSha, 1));
  fs.writeFileSync(apiFile, apiBaseline);
  fs.mkdirSync(path.dirname(compatApiFile), { recursive: true });
  fs.writeFileSync(compatApiFile, apiBaseline);
  fs.writeFileSync(contractFile, contractText);
  fs.writeFileSync(packageFile, `${JSON.stringify({ name: LOCK_PACKAGE, version: "1.0.0" }, null, 2)}\n`);

  const run = (opts = {}) => {
    const lines = [];
    const result = runCheck({ repo, log: (line) => lines.push(line), ...opts });
    return { ...result, out: lines.join("\n") };
  };
  const flip = (hex) => (hex[0] === "0" ? "1" : "0") + hex.slice(1);
  const restore = () => {
    fs.writeFileSync(lockFile, lockText(contractSha));
    fs.writeFileSync(ktFile, ktText(contractSha));
    fs.writeFileSync(fixturesFile, fixturesText(contractSha, 1));
    fs.writeFileSync(verifierKtFile, ktText(contractSha));
    fs.writeFileSync(verifierFixturesFile, fixturesText(contractSha, 1));
    fs.writeFileSync(apiFile, apiBaseline);
    fs.writeFileSync(compatApiFile, apiBaseline);
    fs.writeFileSync(contractFile, contractText);
    fs.rmSync(path.join(repo, "protocol-verifier", LOCK_FILE), { force: true });
  };

  let bad = 0;
  const expect = (name, result, want) => {
    const ok = result.code === want;
    console.log(`${ok ? "SELFTEST OK" : "SELFTEST FAIL"} ${name}（期望 rc=${want}，实际 rc=${result.code}）`);
    if (!ok) {
      bad++;
      for (const line of result.out.split("\n")) console.log(`  ${line}`);
    }
  };

  try {
    // 基线：4 项全跑且全 PASS（否则后面「坏样本必红」没有意义）。
    const baseline = run({ contractArg: contractFile });
    expect("基线（4 项全跑）", baseline, 0);
    if (!baseline.out.includes("source=arg") || !baseline.out.includes("PASS（4/4 项")) {
      console.log("SELFTEST FAIL 基线输出缺 source=arg / 4/4");
      bad++;
    }

    // ① 改 lock sha 一位 ⇒ 1
    fs.writeFileSync(lockFile, lockText(flip(contractSha)));
    expect("改 lock.contractSha256 一位", run({ contractArg: contractFile }), 1);
    restore();

    // ② 改 .kt 头 sha ⇒ 1
    fs.writeFileSync(ktFile, ktText(flip(contractSha)));
    expect("改 ProtocolGenerated.kt 头 sha256", run({ contractArg: contractFile }), 1);
    restore();

    // ③ 改夹具 protocolVersion ⇒ 1
    fs.writeFileSync(fixturesFile, fixturesText(contractSha, 2));
    expect("改 protocol-fixtures.json 的 protocolVersion", run({ contractArg: contractFile }), 1);
    restore();

    // ④ 契约字节变了（sha 对不上）⇒ 1
    fs.writeFileSync(contractFile, contractText.replace('"events": []', '"events": [ ]'));
    const shaDrift = run({ contractArg: contractFile });
    expect("契约 sha256 与 lock 不符", shaDrift, 1);
    if (!shaDrift.out.includes("契约 sha256=")) {
      console.log("SELFTEST FAIL 契约 sha 坏样本的报错没指向 sha（红了但红错地方）");
      bad++;
    }
    restore();

    // ⑤ Api.kt 残留契约端点路径字面量（无占位）⇒ 1
    fs.writeFileSync(apiFile, apiBaseline.replace('req(ProtocolPaths.path("health"))', 'req("/v1/health")'));
    const literalDrift = run({ contractArg: contractFile });
    expect("Api.kt 残留契约端点路径字面量", literalDrift, 1);
    if (!literalDrift.out.includes("残留契约端点")) {
      console.log("SELFTEST FAIL 残留字面量坏样本的报错没指向残留路径");
      bad++;
    }
    restore();

    // ⑥ Api.kt 残留带占位符的契约端点路径字面量 ⇒ 1
    fs.writeFileSync(
      apiFile,
      apiBaseline.replace('ProtocolPaths.path("session-detail", "id" to id)', '"/v1/sessions/$id"'),
    );
    expect("Api.kt 残留带占位符的路径字面量", run({ contractArg: contractFile }), 1);
    restore();

    // ⑥b 锁内容漂移：字段值仍对，但加未声明字段 / 改格式 / 多换行都必须红
    const goodLock = lockText(contractSha);
    fs.writeFileSync(lockFile, goodLock.replace(/\n}\s*$/, ',\n  "extra": true\n}\n'));
    expect("锁加未声明字段（四字段值仍对）", run({ contractArg: contractFile }), 1);
    restore();
    fs.writeFileSync(lockFile, goodLock.replace(/\n/g, "\r\n"));
    expect("锁仅格式漂移（CRLF）", run({ contractArg: contractFile }), 1);
    restore();
    fs.writeFileSync(lockFile, `${goodLock}\n`);
    expect("锁仅尾部多一个换行", run({ contractArg: contractFile }), 1);
    restore();

    // ⑥c 正文漂移：头部摘要/protocolVersion 不变，只改正文也必须红（新旧并行副本逐字节）
    fs.writeFileSync(ktFile, `${ktText(contractSha)}\n// body-drift\n`);
    const ktBody = run({ contractArg: contractFile });
    expect("KT 只改正文（头不变）", ktBody, 1);
    if (!ktBody.out.includes("逐字节不一致")) {
      console.log("SELFTEST FAIL KT 正文漂移的报错没指向逐字节不一致");
      bad++;
    }
    restore();
    fs.writeFileSync(
      fixturesFile,
      `${JSON.stringify({ protocolVersion: 1, sha256: contractSha, fixtures: [{ note: "body-drift" }] }, null, 2)}\n`,
    );
    const fxBody = run({ contractArg: contractFile });
    expect("夹具只改正文（顶层 sha256/protocolVersion 不变）", fxBody, 1);
    if (!fxBody.out.includes("逐字节不一致")) {
      console.log("SELFTEST FAIL 夹具正文漂移的报错没指向逐字节不一致");
      bad++;
    }
    restore();

    // ⑥d 显式 --protocol-verifier：默认路径仍绿；新路径缺件/正文漂移/错锁/第二份锁都红
    const vBaseline = run({ contractArg: contractFile, verifier: true });
    expect("--protocol-verifier 基线", vBaseline, 0);
    fs.rmSync(verifierKtFile);
    expect("--protocol-verifier 缺新 KT", run({ contractArg: contractFile, verifier: true }), 1);
    restore();
    fs.writeFileSync(verifierFixturesFile, `${JSON.stringify({ protocolVersion: 1, sha256: contractSha, fixtures: [{ note: "v-drift" }] }, null, 2)}\n`);
    expect("--protocol-verifier 新夹具正文漂移", run({ contractArg: contractFile, verifier: true }), 1);
    restore();
    fs.writeFileSync(verifierKtFile, `${ktText(contractSha)}\n// v-kt-drift\n`);
    expect("--protocol-verifier 新 KT 正文漂移", run({ contractArg: contractFile, verifier: true }), 1);
    restore();
    fs.writeFileSync(lockFile, lockText(flip(contractSha)));
    expect("--protocol-verifier 根锁错", run({ contractArg: contractFile, verifier: true }), 1);
    restore();
    fs.writeFileSync(path.join(repo, "protocol-verifier", LOCK_FILE), lockText(contractSha));
    expect("--protocol-verifier 出现第二份锁", run({ contractArg: contractFile, verifier: true }), 1);
    restore();

    // ⑥e 显式 --legacy-compat：第 4 项改扫 C Api.kt，1–3 取 V 生成物；默认读者不被 C 改动影响
    expect("--legacy-compat 基线", run({ contractArg: contractFile, compat: true }), 0);
    fs.writeFileSync(compatApiFile, apiBaseline.replace('req(ProtocolPaths.path("health"))', 'req("/v1/health")'));
    expect("C Api.kt 残留契约端点路径字面量（默认旧 app 仍绿）", run({ contractArg: contractFile }), 0);
    expect("--legacy-compat C Api.kt 残留契约端点路径字面量", run({ contractArg: contractFile, compat: true }), 1);
    restore();
    fs.rmSync(compatApiFile);
    expect("--legacy-compat 缺 C Api.kt", run({ contractArg: contractFile, compat: true }), 1);
    restore();
    fs.rmSync(apiFile);
    expect("--legacy-compat 在旧 app Api.kt 缺席时仍绿（不依赖 app/）", run({ contractArg: contractFile, compat: true }), 0);
    restore();

    // ⑦ 契约缺席 ⇒ 77（1–3 已跑、第 4 项未跑；SKIP 不是 PASS）
    expect("契约缺席（无 --contract / 无 env / 无候选）", run(), 77);

    // ⑧ --require-contract 时同一缺席 ⇒ 1（不是 77）：CI 的绿必须意味着 4 项真跑了
    expect("契约缺席 + --require-contract", run({ requireContract: true }), 1);

    // ⑨ 默认候选正控：套件布局下合成兄弟仓 ../pi-hub-server/packages/protocol ⇒ 不带 --contract 也 rc=0
    fs.mkdirSync(siblingDir, { recursive: true });
    fs.writeFileSync(path.join(siblingDir, "endpoints.json"), contractText);
    fs.writeFileSync(
      path.join(siblingDir, "package.json"),
      `${JSON.stringify({ name: LOCK_PACKAGE, version: "1.0.0" }, null, 2)}\n`,
    );
    const siblingRun = run();
    expect("默认候选命中兄弟仓 ../pi-hub-server/packages/protocol（无 --contract）", siblingRun, 0);
    if (!siblingRun.out.includes("source=sibling") || !siblingRun.out.includes("PASS（4/4 项")) {
      console.log("SELFTEST FAIL 兄弟仓默认解析的输出缺 source=sibling / 4/4");
      bad++;
    }

    // ⑩ 默认候选阴控：禁用兄弟仓候选（删掉 ../pi-hub-server/packages/protocol）⇒ 必须 rc=77 而不是 0
    fs.rmSync(siblingDir, { recursive: true, force: true });
    expect("禁用兄弟仓候选后无参调用", run(), 77);

    console.log(`SELFTEST ${bad === 0 ? "OK" : "FAIL"}（${bad} 组不符合预期）`);
    return bad === 0 ? 0 : 1;
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
}

// ---------- 入口 ----------
function parseArgs(argv) {
  const opts = { contractArg: null, requireContract: false, selftest: false, verifier: false, compat: false };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === "--selftest") opts.selftest = true;
    else if (arg === "--require-contract") opts.requireContract = true;
    else if (arg === "--protocol-verifier") opts.verifier = true;
    else if (arg === "--legacy-compat") opts.compat = true;
    else if (arg === "--contract") {
      opts.contractArg = argv[++i];
      if (!opts.contractArg) return { error: "--contract 需要一个路径（文件或目录）" };
    } else if (arg.startsWith("--contract=")) {
      opts.contractArg = arg.slice("--contract=".length);
      if (!opts.contractArg) return { error: "--contract= 后需要一个路径（文件或目录）" };
    } else if (arg === "-h" || arg === "--help") {
      return { help: true };
    } else {
      return { error: `未知参数：${arg}` };
    }
  }
  return opts;
}

const parsed = parseArgs(process.argv.slice(2));
if (parsed.error) {
  console.error(`[protocol] ${parsed.error}`);
  console.error("用法：node scripts/protocol-check.mjs [--contract <path>] [--require-contract] [--protocol-verifier] [--legacy-compat] [--selftest]");
  process.exit(2);
}
if (parsed.help) {
  console.log("用法：node scripts/protocol-check.mjs [--contract <path>] [--require-contract] [--protocol-verifier] [--legacy-compat] [--selftest]");
  console.log("退出码：0 全 PASS / 1 有 FAIL / 77 契约缺席（SKIP 不是 PASS）/ 2 用法错");
  process.exit(0);
}
if (parsed.selftest) process.exit(selftest());

const result = runCheck({
  repo: REPO,
  contractArg: parsed.contractArg,
  envDir: process.env.PI_HUB_PROTOCOL_DIR ?? null,
  requireContract: parsed.requireContract,
  verifier: parsed.verifier,
  compat: parsed.compat,
});
process.exit(result.code);
