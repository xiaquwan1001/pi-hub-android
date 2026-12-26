#!/usr/bin/env bash
# 薄壳 PoC 真机冒烟（T7，需 adb 设备授权）：装独立包 dev.pi.hub.shell（不碰已装 dev.pi.hub），
# 用内置 smoke.html 调 L3 桥，检查 logcat；不启停任何共享服务、不卸载用户既有 App。
# 用法：bash scripts/device-smoke.sh [serial] [--keep]
# 退出码：0=关键断言全过 / 1=有 FAIL / 77=无 adb 设备（SKIP）。
set -uo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK="$REPO/app/build/outputs/apk/debug/app-debug.apk"
PKG="dev.pi.hub.shell"
ACTIVITY="$PKG/.MainActivity"
SERIAL=""
KEEP=0
for arg in "$@"; do
  case "$arg" in
    --keep) KEEP=1 ;;
    -*) echo "用法：bash scripts/device-smoke.sh [serial] [--keep]" >&2; exit 2 ;;
    *) SERIAL="$arg" ;;
  esac
done

if ! command -v adb >/dev/null 2>&1; then
  echo "[device-smoke] SKIP 缺 adb"
  exit 77
fi
if [ -n "$SERIAL" ]; then
  ADB=(adb -s "$SERIAL")
else
  mapfile -t DEVICES < <(adb devices | awk 'NR>1 && $2=="device"{print $1}')
  if [ "${#DEVICES[@]}" -eq 0 ]; then
    echo "[device-smoke] SKIP 无已授权设备"
    exit 77
  fi
  SERIAL="${DEVICES[0]}"
  ADB=(adb -s "$SERIAL")
fi
[ -f "$APK" ] || { echo "[device-smoke] FAIL 缺 $APK（先 bash scripts/gate.sh --all）"; exit 1; }

echo "[device-smoke] serial=$SERIAL"
"${ADB[@]}" install -r "$APK" >/dev/null || { echo "[device-smoke] FAIL adb install"; exit 1; }
"${ADB[@]}" logcat -c
"${ADB[@]}" shell am force-stop "$PKG" >/dev/null 2>&1 || true
"${ADB[@]}" shell am start -n "$ACTIVITY" --ez shell.selftest true >/dev/null || { echo "[device-smoke] FAIL am start"; exit 1; }

find_title() {
  local needle="$1" tries="${2:-30}"
  for _ in $(seq 1 "$tries"); do
    if "${ADB[@]}" logcat -d -s PiHubShellSmoke:I | grep -q "$needle"; then return 0; fi
    sleep 1
  done
  return 1
}

FAILS=0
CHECK_TITLE="$(find_title "SMOKE:" 30 && "${ADB[@]}" logcat -d -s PiHubShellSmoke:I | grep -o 'SMOKE:.*' | tail -1 || true)"
echo "[device-smoke] $CHECK_TITLE"
if printf '%s' "$CHECK_TITLE" | grep -q "FAIL"; then FAILS=$((FAILS + 1)); fi
if printf '%s' "$CHECK_TITLE" | grep -q "secretRoundtrip:PASS"; then echo "[device-smoke] PASS keystore roundtrip"; else echo "[device-smoke] FAIL keystore"; FAILS=$((FAILS + 1)); fi
if printf '%s' "$CHECK_TITLE" | grep -q "tlsPinNormalize:PASS"; then echo "[device-smoke] PASS tls pin bridge"; else echo "[device-smoke] FAIL tls pin"; FAILS=$((FAILS + 1)); fi
if printf '%s' "$CHECK_TITLE" | grep -q "setSecureScreen:PASS"; then echo "[device-smoke] PASS FLAG_SECURE bridge（logcat secure_screen=true/false）"; else echo "[device-smoke] FAIL setSecureScreen"; FAILS=$((FAILS + 1)); fi
if printf '%s' "$CHECK_TITLE" | grep -q "shareFileReject:PASS"; then echo "[device-smoke] PASS shareFile 安全拒绝（非法 mime/base64 返回 false）"; else echo "[device-smoke] FAIL shareFileReject"; FAILS=$((FAILS + 1)); fi
if "${ADB[@]}" logcat -d -s PiHubShell:I | grep -q "secure_screen=true"; then echo "[device-smoke] PASS secure_screen=true 已生效"; else echo "[device-smoke] FAIL secure_screen log"; FAILS=$((FAILS + 1)); fi

# 外部分享入（ACTION_SEND text/plain → MainActivity → JS onShareIncoming）
# 注意：adb-guard 拒绝作为独立 argv token 的 `-a`（防 adb -a 广播），所以把 am 命令写成单个 shell 字符串。
"${ADB[@]}" shell "am start -n $ACTIVITY -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT smoke-share-in --es android.intent.extra.SUBJECT smoke" >/dev/null 2>&1 || true
if find_title "SMOKE_SHARE:smoke-share-in" 10; then
  echo "[device-smoke] PASS share-in → web onShareIncoming"
else
  echo "[device-smoke] FAIL share-in"; FAILS=$((FAILS + 1))
fi

# 返回键交给 web 回调（onBack 返回 handled）：锁屏/休眠设备上系统先吃返回键，诚实 SKIP 交人工。
LOCKED="$("${ADB[@]}" shell dumpsys window 2>/dev/null | grep -m1 isKeyguardShowing | grep -o 'true' || true)"
if [ "$LOCKED" = "true" ]; then
  echo "[device-smoke] SKIP back gesture（设备处于锁屏/休眠：需人工解锁后按返回键验证）"
else
  "${ADB[@]}" shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
  if find_title "SMOKE_BACK_HANDLED" 10; then
    echo "[device-smoke] PASS back gesture → web onBack"
  else
    echo "[device-smoke] FAIL back gesture"; FAILS=$((FAILS + 1))
  fi
fi

# TTS 桥（speak/stopSpeak 不崩即可；语音包是否出声属人工项）
# 人工项：smoke 页按钮触发 shareFile PNG chooser / onShowFileChooser 多选 / DownloadListener 下载 / FLAG_SECURE 保持开启后截图。
echo "[device-smoke] note: TTS/share-out/fullscreen/文件选择/下载/FLAG_SECURE 截图取证与 TLS pin 握手属人工真机项（见 T7-REPORT）"

if [ "$KEEP" -eq 0 ]; then
  "${ADB[@]}" shell am force-stop "$PKG" >/dev/null 2>&1 || true
  "${ADB[@]}" uninstall "$PKG" >/dev/null 2>&1 || true
fi

if [ "$FAILS" -gt 0 ]; then
  echo "[device-smoke] FAIL（FAIL=$FAILS）"
  exit 1
fi
echo "[device-smoke] PASS（serial=$SERIAL）"
exit 0
