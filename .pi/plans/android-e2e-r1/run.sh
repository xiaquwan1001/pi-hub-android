#!/usr/bin/env bash
# pi-hub 真机端到端 —— 唯一入口。资源（CPU/设备）由 slots 统一申请与释放。
#
#   bash .pi/plans/android-e2e-r1/run.sh                 # 构建 + 真机跑（会排队等 dev-lease）
#   bash .pi/plans/android-e2e-r1/run.sh --keep          # 保留临时 hub 根与截图
#   NO_BUILD=1 bash .pi/plans/android-e2e-r1/run.sh      # 复用现有 debug APK
#
# 退出码：0=PASS / 1=FAIL / 3=设备被占（slots）/ 77=环境缺失（无设备、无 atouch、APK 不存在）。
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$HERE/../../.." && pwd)          # …/pi-hub-android
SUITE=$(cd "$REPO/.." && pwd)               # …/pi-hub-suite
SERIAL=${SERIAL:-${PI_ADB_SERIAL:-MDX5T20730009849}}

if ! command -v slots >/dev/null 2>&1; then
  echo "SKIP 77：slots 不在 PATH（资源闸门是唯一入口）" >&2
  exit 77
fi

# 设备纪律（全局规则 11）：只挡**真机任务**，不挡纯 CPU 的 gate（Median 的 fast/strict 不碰设备）。
# 判据：① dev-lease 被占；② 有别的 lane 的 atouch/device 脚本在跑。
# 不用裸关键词（`Median:r*`）—— 纯 CPU 的 `slots run Median:r26-gate-fast` 也会命中，导致永远 BUSY。
busy=""
if ! slots check --dev >/dev/null 2>&1; then
  busy="dev-lease 被占用：$(slots check --dev 2>&1 | head -1)"
fi
devproc=$(ps -eo pid,args | grep -E "atouch_check\.sh|gate-r12\.sh device" | grep -v "grep -E" | grep -v "run.sh" || true)
if [ -n "$devproc" ]; then
  busy="${busy}${busy:+；}另一条真机脚本在跑："$'\n'"$(printf '%s\n' "$devproc" | head -3)"
fi
if [ -n "$busy" ]; then
  echo "BUSY 3：$busy" >&2
  exit 3
fi

exec slots run pi-hub-android:android-e2e --jobs 6 --dev --dev-wait 1800 --serial "$SERIAL" -- \
  bash -c '
    set -euo pipefail
    cd "'"$SUITE"'"
    if [ "${NO_BUILD:-0}" != "1" ]; then
      export JAVA_HOME=${JAVA_HOME:-$HOME/android-dev/jdk}
      export ANDROID_HOME=${ANDROID_HOME:-$HOME/android-dev/sdk}
      ( cd "'"$REPO"'" && ./gradlew :app:assembleDebug --console=plain -q )
    fi
    exec python3 "'"$HERE"'/e2e.py" --serial "'"$SERIAL"'" "$@"
  ' slot-run "$@"
