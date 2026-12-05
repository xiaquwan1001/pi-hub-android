#!/usr/bin/env bash
# B2 客户端静态验收：底栏 chip 单行横滑 + 插件面板三段语义 + LazyList key。
# 用法：bash .pi/plans/mobile-r3/check-ui.sh
# 退出码：0 全过 / 1 有 FAIL / 77 有 SKIP（无 FAIL）
set -uo pipefail
SELF_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$SELF_DIR/../../.." && pwd)
UI="$REPO/app/src/main/java/dev/pi/hub/Ui.kt"
[ -f "$UI" ] || { echo "FAIL 缺 $UI"; exit 1; }

FAIL=0; SKIP=0
pass() { echo "PASS $*"; }
fail() { echo "FAIL $*"; FAIL=$((FAIL+1)); }
skip() { echo "SKIP $*"; SKIP=$((SKIP+1)); }

# 1) FlowRow 只允许出现在底栏 chip 之外的合法处：本仓当前仅 InputBar 一处在用，
#    要求底栏改成单行横滑后全文件不再出现 FlowRow。
if grep -q 'FlowRow' "$UI"; then
  fail "1 底栏仍用 FlowRow（要求单行横滑，不得换行）: $(grep -n 'FlowRow' "$UI" | head -3 | tr '\n' ' ')"
else
  pass "1 无 FlowRow（单行约束）"
fi

# 2) InputBar 里有 horizontalScroll（chip 行）
# InputBar 本体先落到临时文件再 grep：`awk ... | grep -q` 在 `set -o pipefail` 下会因为
# grep 命中即退出、awk 继续写已关闭管道拿到 SIGPIPE(141) 而把整条 pipeline 判成失败。
INPUTBAR_DUMP=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP"' EXIT
awk '/private fun InputBar\(/,/^@Composable/' "$UI" > "$INPUTBAR_DUMP"

if grep -q 'horizontalScroll' "$INPUTBAR_DUMP"; then
  pass "2 InputBar 存在 horizontalScroll"
else
  fail "2 InputBar 缺 horizontalScroll（chip 行无法横滑）"
fi

# 3) chip 顺序：ctx → 推理 → 模型 → 插件（按源码出现位置单调递增）
pos=$(python3 - "$UI" <<'PY'
import sys,re
s=open(sys.argv[1],encoding='utf-8').read()
start=s.find('private fun InputBar(')
end=s.find('\n@Composable', start+10)
body=s[start:end if end>0 else len(s)]
needles=['ctx ','"推理 ','modelChipLabel(','Text("插件"']
out=[]
for n in needles:
    i=body.find(n)
    out.append(str(i))
print(' '.join(out))
PY
)
read -r p1 p2 p3 p4 <<<"$pos"
if [ "$p1" -ge 0 ] && [ "$p1" -lt "$p2" ] && [ "$p2" -lt "$p3" ] && [ "$p3" -lt "$p4" ]; then
  pass "3 chip 顺序 ctx→推理→模型→插件（$p1<$p2<$p3<$p4）"
else
  fail "3 chip 顺序不符（ctx=$p1 推理=$p2 模型=$p3 插件=$p4）"
fi

# 4) 插件面板三段语义标题（B1 契约 §3）；未实现记 SKIP 不记 PASS
missing=""
for t in '主机已安装' '本机 hub 已加载' '客户端接入点'; do
  grep -q "$t" "$UI" || missing="$missing $t"
done
if [ -z "${missing:-}" ]; then pass "4 插件面板三段标题齐"; else
  if grep -q '主机已安装' "$UI"; then fail "4 插件面板缺段标题:$missing"; else skip "4 插件面板三段标题未实现（B1 契约落地前）"; fi
fi

# 5) 横滑行的可点区域高度（>=40dp 的 padding/height 声明存在）
if grep -Eq 'vertical = 7\.dp|vertical = 8\.dp|heightIn\(min = 40' "$INPUTBAR_DUMP"; then
  pass "5 chip 行可点高度声明存在"
else
  skip "5 未能静态判定 chip 高度（需真机 uiautomator）"
fi

# 6) LazyList key 检查沿用上一轮脚本
LK="$REPO/.pi/plans/ui-r2/check-lazy-keys.sh"
if [ -f "$LK" ]; then
  if bash "$LK" >/tmp/check-ui-lazyk.log 2>&1; then pass "6 lazy key 检查"; else fail "6 lazy key 检查 exit=$? log=/tmp/check-ui-lazyk.log"; fi
else
  skip "6 缺 check-lazy-keys.sh"
fi

echo "fails=$FAIL skips=$SKIP"
[ "$FAIL" -ne 0 ] && exit 1
[ "$SKIP" -ne 0 ] && exit 77
exit 0
