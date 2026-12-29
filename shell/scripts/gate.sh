#!/usr/bin/env bash
# 薄壳 PoC 单入口门（T7）：静态门 + JVM 单测 + debug APK 构建。
# 用法：bash scripts/gate.sh [--static|--fast|--all]
#   --static : 只跑 shell-check.mjs（含 --selftest 阴控）
#   --fast   : 静态门 + :app:testDebugUnitTest（默认）
#   --all    : 以上 + :app:assembleDebug（产出 debug APK，供真机冒烟）
# 退出码：0=PASS / 1=FAIL / 77=环境前提缺失（JAVA_HOME/ANDROID_HOME 缺，没跑不是绿）。
set -uo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO" || exit 1

MODE="fast"
case "${1:-}" in
  "" | --fast) MODE="fast" ;;
  --static) MODE="static" ;;
  --all) MODE="all" ;;
  -h | --help)
    sed -n '2,8p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
    exit 0
    ;;
  *)
    echo "用法：bash scripts/gate.sh [--static|--fast|--all]" >&2
    exit 2
    ;;
esac

FAILS=0
SKIPS=0
pass() { echo "[shell-gate] PASS $*"; }
fail() { echo "[shell-gate] FAIL $*"; FAILS=$((FAILS + 1)); }
skip() { echo "[shell-gate] SKIP $*"; SKIPS=$((SKIPS + 1)); }

run_step() {
  local name="$1" secs="$2"
  shift 2
  local out rc
  out="$(timeout -k 10 "$secs" "$@" 2>&1)"
  rc=$?
  if [ "$rc" -eq 0 ]; then
    pass "$name"
  elif [ "$rc" -eq 77 ]; then
    skip "$name（rc=77）"
  else
    fail "$name（rc=$rc）"
    printf '%s\n' "$out" | tail -n 20 | sed 's/^/[shell-gate]   /'
  fi
}

echo "[shell-gate] mode=$MODE repo=$REPO"

if ! command -v node >/dev/null 2>&1; then
  skip "shell-check（node 不在 PATH）"
else
  run_step "shell-check（静态门）" 60 node scripts/shell-check.mjs
  run_step "shell-check:selftest" 120 node scripts/shell-check.mjs --selftest
fi

if [ "$MODE" != "--static" ] && [ "$MODE" != "static" ]; then
  if [ -z "${JAVA_HOME:-}" ] || [ -z "${ANDROID_HOME:-}" ]; then
    skip "gradle（JAVA_HOME/ANDROID_HOME 未设：没跑不是绿）"
  elif [ ! -x "./gradlew" ]; then
    skip "gradle（./gradlew 不可执行）"
  else
    run_step "gradle testDebugUnitTest" 600 ./gradlew :app:testDebugUnitTest --offline --console=plain -q
    if [ "$MODE" = "all" ]; then
      run_step "gradle assembleDebug" 900 ./gradlew :app:assembleDebug --offline --console=plain -q
      run_step "launcher icon (APK)" 60 bash scripts/check-apk-icon.sh app/build/outputs/apk/debug/app-debug.apk
    fi
  fi
fi

if [ "$FAILS" -gt 0 ]; then
  echo "[shell-gate] FAIL（mode=$MODE FAIL=$FAILS SKIP=$SKIPS）"
  exit 1
fi
if [ "$SKIPS" -gt 0 ]; then
  echo "[shell-gate] SKIP（mode=$MODE FAIL=0 SKIP=$SKIPS）"
  exit 77
fi
echo "[shell-gate] PASS（mode=$MODE FAIL=0 SKIP=0）"
exit 0
