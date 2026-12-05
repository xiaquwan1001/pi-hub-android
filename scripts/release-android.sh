#!/usr/bin/env bash
# 安卓 release 签名构建（PLAN mobile-r4 C1 / R2a）。
#
# 密码只从 keyring 现取、只 export 给 gradle：不 echo、不写文件、不进日志。
# 依赖 keyring 条目：app=android-release type=storepass|keypass（`secret-tool lookup` 可读）。
#
# 用法：bash scripts/release-android.sh [额外的 gradle 参数]
# 可覆盖：PIHUB_KEYSTORE（默认 $HOME/release.keystore）、PIHUB_KEY_ALIAS（默认 mykey）、
#         JAVA_HOME、ANDROID_HOME、APKSIGNER。
set -euo pipefail
umask 077

SELF_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$SELF_DIR/.." && pwd)

KEYSTORE=${PIHUB_KEYSTORE:-$HOME/release.keystore}
ALIAS=${PIHUB_KEY_ALIAS:-mykey}
export JAVA_HOME=${JAVA_HOME:-$HOME/android-dev/jdk}
export ANDROID_HOME=${ANDROID_HOME:-$HOME/android-dev/sdk}

die() { echo "release: $*" >&2; exit 1; }

[ -f "$KEYSTORE" ] || die "keystore 不存在：$KEYSTORE（用 PIHUB_KEYSTORE 指定）"
command -v secret-tool >/dev/null 2>&1 || die "缺 secret-tool（gnome-keyring / libsecret）"

# 一次性清理：Ctrl-C / 失败 / 正常结束都走 EXIT，不留临时目录。
TMPDIR_RELEASE=""
cleanup() { if [ -n "$TMPDIR_RELEASE" ]; then rm -rf "$TMPDIR_RELEASE"; fi; }
trap cleanup EXIT
trap 'exit 130' INT TERM
TMPDIR_RELEASE=$(mktemp -d) || die "无法创建临时目录"

# keyring 现取（空值 = 条目不存在，直接退出并给出条目名）
lookup_secret() { # $1 = storepass | keypass
  local value
  if ! value=$(secret-tool lookup app android-release type "$1" 2>/dev/null); then value=""; fi
  if [ -z "$value" ]; then
    die "keyring 里没有 app=android-release type=$1；先执行：secret-tool store --label='android release' app android-release type $1"
  fi
  printf '%s' "$value"
}

PIHUB_STORE_PASSWORD=$(lookup_secret storepass)
export PIHUB_STORE_PASSWORD
PIHUB_KEY_PASSWORD=$(lookup_secret keypass)
export PIHUB_KEY_PASSWORD
export PIHUB_KEYSTORE="$KEYSTORE"
export PIHUB_KEY_ALIAS="$ALIAS"

cd "$REPO"
echo "release: keystore=$KEYSTORE alias=$ALIAS（密码来自 keyring，不打印）"
./gradlew :app:assembleRelease "$@"

OUT_DIR="$REPO/app/build/outputs/apk/release"
APK=$(find "$OUT_DIR" -maxdepth 1 -name '*.apk' ! -name '*unsigned*' -print -quit 2>/dev/null || true)
[ -n "$APK" ] && [ -f "$APK" ] || die "没找到签名后的 APK（$OUT_DIR），assembleRelease 可能产出的是未签名包"

APKSIGNER=${APKSIGNER:-}
if [ -z "$APKSIGNER" ]; then
  APKSIGNER=$(ls -1d "$ANDROID_HOME"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1 || true)
fi
[ -n "$APKSIGNER" ] && [ -x "$APKSIGNER" ] || die "缺 apksigner（找 $ANDROID_HOME/build-tools/*/apksigner）"

# 只把证书信息落到临时文件，校验失败时打印，成功时也保留在临时目录里供排查（退出即删）。
CERT_OUT="$TMPDIR_RELEASE/apksigner.txt"
if ! "$APKSIGNER" verify --print-certs "$APK" >"$CERT_OUT" 2>&1; then
  echo "release: apksigner verify 失败" >&2
  cat "$CERT_OUT" >&2
  exit 1
fi

CERT_SHA256=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$CERT_OUT" | head -1)
[ -n "$CERT_SHA256" ] || die "apksigner 没给出证书 SHA-256（$CERT_OUT）"

echo "release: 签名校验通过"
echo "  apk        : $APK"
echo "  sha256     : $(sha256sum "$APK" | cut -d' ' -f1)"
echo "  cert SHA256: $CERT_SHA256"
