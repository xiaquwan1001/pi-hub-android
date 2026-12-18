#!/usr/bin/env bash
# android 仓单入口门（r13-fixups R13-4b）：一个命令跑完本仓所有可机检的判据，退出码 0/1/77。
#
# 口径：只跑**既有**的静态门 + （--all 时的）编译与单测。本脚本不新增任何断言——
# 断言只活在各自的门里（check-ui.sh / mobile-r13/gate.sh），这里只负责聚合与三态汇总：
#   --fast（缺省）：bash .pi/plans/mobile-r3/check-ui.sh
#                + bash .pi/plans/mobile-r13/gate.sh --lane all
#                + node scripts/protocol-check.mjs（客户端协议自足；契约缺席 rc=77 ⇒ SKIP）
#                + node scripts/platform-layer-check.mjs（A5 平台导入白名单 + 纯逻辑占比棘轮）
#                + node <suite>/pi-hub-server/scripts/check-platform-boundary.mjs --side android --root <suite>
#                  （A7 平台 API 白名单隔离；脚本在兄弟仓 pi-hub-server，缺席 ⇒ SKIP 不是绿）
#   --all：以上全部 + ./gradlew :app:testDebugUnitTest :app:assembleDebug --console=plain
#
# 为什么 77 不是绿：JAVA_HOME 未设 / ANDROID_HOME 缺失 / gradlew 不可执行时，编译单测这一步
# 根本没有发生——「没跑」不是「跑过且全绿」。规则 30：SKIP 永远不许记成 PASS，所以此时整体
# 退 77（灰），调用方（CI / L0 复核）必须能凭退出码分辨绿与灰。
#
# slots 由调用方负责：本脚本不自己 take slots、不管理资源闸门。真实编译请这样包：
#   slots run pi-hub-android:<任务> --jobs 6 -- bash scripts/gate.sh --all
# （gradle 全量构建留给发布 lane；日常验收用 --fast 即可。）
#
# 汇总行：[android-gate] PASS|FAIL|SKIP（mode=<fast|all> FAIL=n SKIP=m）
set -uo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ROOT="${PI_HUB_SUITE_ROOT:-$(cd "$REPO/.." && pwd)}"
BOUNDARY_SCRIPT="$ROOT/pi-hub-server/scripts/check-platform-boundary.mjs"
cd "$REPO" || exit 1

MODE="fast"
case "${1:-}" in
  "" | --fast) MODE="fast" ;;
  --all) MODE="all" ;;
  -h | --help)
    sed -n '2,19p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
    exit 0
    ;;
  *)
    echo "用法：bash scripts/gate.sh [--fast|--all]" >&2
    exit 2
    ;;
esac

FAILS=0
SKIPS=0
pass() { echo "[android-gate] PASS $*"; }
fail() { echo "[android-gate] FAIL $*"; FAILS=$((FAILS + 1)); }
skip() { echo "[android-gate] SKIP $*"; SKIPS=$((SKIPS + 1)); }

# run_gate <name> <cmd...>：子门 rc=0/77 有语义，其余一律 FAIL。
# 任一门 FAIL 不中断——继续跑完剩下的门，最后统一汇总（故意不用 set -e）。
run_gate() {
  local name="$1"
  shift
  local out rc
  out="$("$@" 2>&1)"
  rc=$?
  printf '%s\n' "$out"
  case "$rc" in
    0) pass "$name" ;;
    77) skip "$name（rc=77：子门 SKIP 不是绿）" ;;
    *) fail "$name（rc=$rc）" ;;
  esac
}

# 编译+单测：环境前提缺失 ⇒ SKIP（77），不是 FAIL 也不是 PASS。
# 不自己 take slots——资源闸门归调用方（见文件头）。
step_gradle() {
  if [ -z "${JAVA_HOME:-}" ]; then
    skip "gradle（JAVA_HOME 未设：缺环境退 77 不是绿）"
    return
  fi
  if [ -z "${ANDROID_HOME:-}" ]; then
    skip "gradle（ANDROID_HOME 未设：缺环境退 77 不是绿）"
    return
  fi
  if [ ! -x "./gradlew" ]; then
    skip "gradle（./gradlew 不可执行：缺环境退 77 不是绿）"
    return
  fi
  local out rc
  out="$(./gradlew :app:testDebugUnitTest :app:assembleDebug --console=plain 2>&1)"
  rc=$?
  if [ "$rc" -eq 0 ]; then
    pass "gradle testDebugUnitTest+assembleDebug"
  else
    fail "gradle testDebugUnitTest+assembleDebug（rc=$rc）"
    printf '%s\n' "$out" | tail -n 30 | sed 's/^/[android-gate]   /'
  fi
}

echo "[android-gate] mode=$MODE repo=$REPO"

run_gate "check-ui（mobile-r3/r6…r15 静态门）" bash .pi/plans/mobile-r3/check-ui.sh
run_gate "check-subagent-panel（子代理只读页排版/折叠）" bash .pi/plans/mobile-r3/check-subagent-panel.sh
run_gate "mobile-r13 静态门" bash .pi/plans/mobile-r13/gate.sh --lane all

# 协议自足（client-intent-r1 L1）：只看本仓的 lock/生成物/夹具，契约在场时再核三方。
# 契约缺席时子门 rc=77 ⇒ 上面 run_gate 记 SKIP（不是 PASS）；CI 用 --require-contract 把 77 升红。
if command -v node >/dev/null 2>&1; then
  run_gate "protocol-check（lock / ProtocolGenerated.kt / 夹具 / 契约三方）" node scripts/protocol-check.mjs
  # A5 平台边界棘轮（PLAN-IMPL P0-1）：与 check-ui.sh 并列，P1 平台导入白名单 + P2 纯逻辑占比 ≥ 19.2%。
  run_gate "platform-layer-check（A5 平台导入白名单 + 纯逻辑占比棘轮）" node scripts/platform-layer-check.mjs
  # A7 平台 API 白名单隔离（PLAN-IMPL2）：android 侧 OS 级 API 必须落在白名单（20 条理由），其余未登记命中 ⇒ FAIL。
  # 脚本在兄弟仓 pi-hub-server（suite 布局）；找不到就 SKIP（77），不许当 PASS。
  if [ -f "$BOUNDARY_SCRIPT" ]; then
    run_gate "platform-boundary（A7 平台 API 白名单隔离，android 侧）" node "$BOUNDARY_SCRIPT" --side android --root "$ROOT"
  else
    skip "platform-boundary（找不到兄弟仓脚本 $BOUNDARY_SCRIPT：缺环境退 77 不是绿）"
  fi
else
  skip "protocol-check（node 不在 PATH：缺环境退 77 不是绿）"
  skip "platform-layer-check（node 不在 PATH：缺环境退 77 不是绿）"
  skip "platform-boundary（node 不在 PATH：缺环境退 77 不是绿）"
fi

if [ "$MODE" = "all" ]; then
  step_gradle
fi

if [ "$FAILS" -gt 0 ]; then
  echo "[android-gate] FAIL（mode=$MODE FAIL=$FAILS SKIP=$SKIPS）"
  exit 1
elif [ "$SKIPS" -gt 0 ]; then
  echo "[android-gate] SKIP（mode=$MODE FAIL=0 SKIP=$SKIPS）"
  exit 77
else
  echo "[android-gate] PASS（mode=$MODE FAIL=0 SKIP=0）"
  exit 0
fi
