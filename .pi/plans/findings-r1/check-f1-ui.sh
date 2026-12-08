#!/usr/bin/env bash
# findings-r1 F1-3 / F1-4 的安卓静态断言（真机 uiautomator 取证在 DEVICE-VERIFY.md）。
#
# F1-3 `/help` 多行横幅压住顶栏：NoticeBanner 必须同时有 heightIn(max=屏高30%) 与内部纵向滚动，
#      且上限是纯函数（BannerHeightTest 钉住 797dp→239dp、≤屏高 1/3、小屏下限 72dp）。
# F1-4 抽屉「服务器设置」行被裁到 5.4dp：该行 heightIn(min=48.dp)，父 Column 给底部留白、
#      会话区用 weight(1f)（不挤压 footer），右侧地址单行省略。
#
# 用法：bash .pi/plans/findings-r1/check-f1-ui.sh   退出码 0=PASS 1=FAIL
set -uo pipefail
SELF_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$SELF_DIR/../../.." && pwd)
UI="$REPO/app/src/main/java/dev/pi/hub/Ui.kt"
TEST="$REPO/app/src/test/java/dev/pi/hub/BannerHeightTest.kt"
[ -f "$UI" ] || { echo "FAIL 缺 $UI"; exit 1; }

FAIL=0
pass() { echo "PASS $*"; }
fail() { echo "FAIL $*"; FAIL=$((FAIL + 1)); }

TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

# ---------- F1-3：横幅限高 + 可滚 ----------
awk '/private fun NoticeBanner\(/,/^\/\*\* 横幅最大高度/' "$UI" > "$TMP/banner.txt"
if grep -q 'heightIn(max = maxHeight)' "$TMP/banner.txt" \
   && grep -q 'bannerMaxHeightDp(LocalConfiguration.current.screenHeightDp)' "$TMP/banner.txt"; then
  pass "F1-3 NoticeBanner 有 heightIn(max = 屏高 30%)"
else
  fail "F1-3 NoticeBanner 没有按屏高限高（多行 /help 会盖住顶栏）"
fi
if grep -q 'verticalScroll(rememberScrollState())' "$TMP/banner.txt"; then
  pass "F1-3 NoticeBanner 内部纵向可滚（超限内容仍可读）"
else
  fail "F1-3 NoticeBanner 缺 verticalScroll（超过上限的部分看不见）"
fi
if grep -q 'heightIn(min = 48.dp)\|heightIn(min=48.dp)' "$TMP/banner.txt"; then
  fail "F1-3 NoticeBanner 加了 min 限高（单行短消息会被撑高）"
else
  pass "F1-3 只限 max，单行短消息仍按内容高度"
fi
if grep -q 'internal fun bannerMaxHeightDp(screenHeightDp: Int): Int' "$UI" \
   && grep -q 'screenHeightDp \* 30 / 100' "$UI" \
   && grep -q 'coerceAtLeast(72)' "$UI"; then
  pass "F1-3 上限是纯函数 30% 屏高（下限 72dp）"
else
  fail "F1-3 bannerMaxHeightDp 不是 30% 屏高/72dp 下限"
fi
if [ -f "$TEST" ]; then
  n_t=$(grep -c '@Test' "$TEST")
  if [ "${n_t:-0}" -ge 3 ] && grep -q 'bannerMaxHeightDp(797)' "$TEST" \
     && grep -q 'bannerMaxHeightDp(screenHeightDp) <= screenHeightDp / 3\|<= h / 3' "$TEST"; then
    pass "F1-3 单测 $n_t 条（797dp→239dp / ≤屏高 1/3 / 小屏 72dp）"
  else
    fail "F1-3 BannerHeightTest 断言不足（@Test=$n_t<3 或缺口径）"
  fi
else
  fail "F1-3 缺 $TEST"
fi

# ---------- F1-4：抽屉 footer 行高 ----------
python3 - "$UI" > "$TMP/footer.txt" <<'PY'
import sys
s = open(sys.argv[1], encoding='utf-8').read()
i = s.find('.semantics { contentDescription = "服务器设置" }')
start = s.rfind('Row(', 0, i)
end = s.find('\n            }\n', i)
print(s[start:end if end > start else i + 400])
PY
if grep -q 'heightIn(min = 48.dp)' "$TMP/footer.txt"; then
  pass "F1-4 「服务器设置」行 heightIn(min = 48.dp)"
else
  fail "F1-4 「服务器设置」行没有最小可点高度（会退回 5.4dp 被裁）"
fi
if grep -q 'maxLines = 1' "$TMP/footer.txt" && grep -q 'TextOverflow.Ellipsis' "$TMP/footer.txt" \
   && grep -q 'Modifier.weight(1f)' "$TMP/footer.txt"; then
  pass "F1-4 右侧地址单行省略（不挤掉标签、不换行撑高）"
else
  fail "F1-4 右侧地址不是单行省略"
fi
if grep -q 'fillMaxSize().navigationBarsPadding().padding(bottom = 48.dp)' "$UI"; then
  pass "F1-4 抽屉 Column 底部留 48dp（footer 落在窗口可用区内）"
else
  fail "F1-4 抽屉 Column 没给底部留白"
fi
n_weight=$(python3 - "$UI" <<'PY'
import sys
s = open(sys.argv[1], encoding='utf-8').read()
start = s.find('private fun DrawerContent(')
end = s.find('private fun ', start + 10)
body = s[start:end if end > 0 else len(s)]
print(body.count('Box(Modifier.fillMaxWidth().weight(1f))'))
PY
)
if [ "${n_weight:-0}" -ge 1 ]; then
  pass "F1-4 会话区用 weight(1f) 吃剩余高度（footer 不被挤压，$n_weight 处）"
else
  fail "F1-4 会话区没有 weight(1f)（footer 会被列表挤扁）"
fi

echo "fails=$FAIL"
[ "$FAIL" -eq 0 ] && exit 0
exit 1
