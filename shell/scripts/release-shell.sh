#!/usr/bin/env bash
# 薄壳 release 签名构建（本地与 CI 同口径；密码/keystore 只从 keyring 现取，不落盘、不打印、不进日志）。
#
# 依赖 keyring 条目（GNOME keyring / libsecret，`secret-tool lookup` 可读）：
#   app=shell-release type=storepass     keystore store 密码
#   app=shell-release type=keypass       key 密码
#   app=shell-release type=keystore-b64  release keystore 文件的 base64 单行串
#
# 用法：bash scripts/release-shell.sh [额外的 gradle 参数]
# 可覆盖：PIHUB_SHELL_KEYSTORE（已有 keystore 文件路径，优先于 keyring 里的 base64）、
#         PIHUB_SHELL_KEY_ALIAS（默认 pihub-shell）、JAVA_HOME、ANDROID_HOME、APKSIGNER。
#
# 说明：keystore 只在本脚本的临时目录里 materialize（0600，EXIT trap 清理）；
# 若 PIHUB_SHELL_KEYSTORE 指向已存在文件，则直接用它（仍从 keyring 取密码）。
set -euo pipefail
umask 077

SELF_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$SELF_DIR/.." && pwd)

export JAVA_HOME=${JAVA_HOME:-$HOME/android-dev/jdk}
export ANDROID_HOME=${ANDROID_HOME:-$HOME/android-dev/sdk}
ALIAS=${PIHUB_SHELL_KEY_ALIAS:-pihub-shell}

die() { echo "release-shell: $*" >&2; exit 1; }

command -v secret-tool >/dev/null 2>&1 || die "缺 secret-tool（gnome-keyring / libsecret）"

TMPDIR_RELEASE=""
cleanup() { if [ -n "$TMPDIR_RELEASE" ]; then rm -rf "$TMPDIR_RELEASE"; fi; }
trap cleanup EXIT
trap 'exit 130' INT TERM
TMPDIR_RELEASE=$(mktemp -d) || die "无法创建临时目录"

lookup_secret() { # $1 = storepass | keypass | keystore-b64
  local value
  if ! value=$(timeout 20 secret-tool lookup app shell-release type "$1" 2>/dev/null); then value=""; fi
  if [ -z "$value" ]; then
    die "keyring 里没有 app=shell-release type=$1；先执行 secret-tool store --label='pi-hub-shell release' app shell-release type $1"
  fi
  printf '%s' "$value"
}

PIHUB_SHELL_STORE_PASSWORD=$(lookup_secret storepass)
export PIHUB_SHELL_STORE_PASSWORD
PIHUB_SHELL_KEY_PASSWORD=$(lookup_secret keypass)
export PIHUB_SHELL_KEY_PASSWORD
export PIHUB_SHELL_KEY_ALIAS="$ALIAS"

if [ -n "${PIHUB_SHELL_KEYSTORE:-}" ] && [ -f "$PIHUB_SHELL_KEYSTORE" ]; then
  KS="$PIHUB_SHELL_KEYSTORE"
  KS_SOURCE="env"
else
  KS="$TMPDIR_RELEASE/pihub-shell-release.keystore"
  lookup_secret keystore-b64 | base64 -d >"$KS" || die "keyring 里的 keystore-b64 解码失败"
  chmod 600 "$KS"
  KS_SOURCE="keyring"
fi
export PIHUB_SHELL_KEYSTORE="$KS"

cd "$REPO"
echo "release-shell: alias=$ALIAS keystore=$KS_SOURCE（密码与 keystore 来自 keyring，不打印）"
./gradlew :app:assembleRelease "$@"

OUT_DIR="$REPO/app/build/outputs/apk/release"
APK=$(find "$OUT_DIR" -maxdepth 1 -name '*.apk' ! -name '*unsigned*' -print -quit 2>/dev/null || true)
[ -n "$APK" ] && [ -f "$APK" ] || die "没找到签名后的 APK（$OUT_DIR），assembleRelease 可能产出的是未签名包"

APKSIGNER=${APKSIGNER:-}
if [ -z "$APKSIGNER" ]; then
  APKSIGNER=$(ls -1d "$ANDROID_HOME"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1 || true)
fi
[ -n "$APKSIGNER" ] && [ -x "$APKSIGNER" ] || die "缺 apksigner（找 $ANDROID_HOME/build-tools/*/apksigner）"

CERT_OUT="$TMPDIR_RELEASE/apksigner.txt"
if ! "$APKSIGNER" verify --print-certs "$APK" >"$CERT_OUT" 2>&1; then
  echo "release-shell: apksigner verify 失败" >&2
  cat "$CERT_OUT" >&2
  exit 1
fi

CERT_SHA256=$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$CERT_OUT" | head -1)
[ -n "$CERT_SHA256" ] || die "apksigner 没给出证书 SHA-256（$CERT_OUT）"

echo "release-shell: 签名校验通过"
echo "  apk        : $APK"
echo "  sha256     : $(sha256sum "$APK" | cut -d' ' -f1)"
echo "  cert SHA256: $CERT_SHA256"
