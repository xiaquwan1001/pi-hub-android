#!/usr/bin/env bash
# thinking-status-r1 客户端静态验收：思考态提示上移 + 折叠提示合并 + 抽屉 footer + /help 横幅限高。
# 用法：bash .pi/plans/thinking-status-r1/check-thinking.sh [--selftest]
# 退出码：0 全过 / 1 有 FAIL / 77 有 SKIP（无 FAIL）
set -uo pipefail
SELF_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$SELF_DIR/../../.." && pwd)
UI="$REPO/app/src/main/java/dev/pi/hub/Ui.kt"

MODE=run
case "${1:-}" in
  --selftest) MODE=selftest ;;
  -h|--help) sed -n '2,4p' "${BASH_SOURCE[0]}"; exit 0 ;;
  "") ;;
  *) echo "FAIL unknown arg $1"; exit 1 ;;
esac

# 取 Kotlin 顶层函数体（"private fun X(" 行到其后首个列 0 的 "}"）
func_body() {
  awk -v pat="$2" 'index($0, pat)==1 {on=1} on {print} on && /^}/ {exit}' "$1"
}
has_weight_spacer() { grep -qF 'Spacer(Modifier.weight(1f))' <<<"${1:-}"; }

# ---- 不变量谓词：都用「函数体文本」当输入，selftest 拿好/坏样本各跑一遍 ----
p_inputbar_clean() { ! grep -q 'statusText' <<<"${1:-}"; }
p_topbar_status() {
  grep -q 'statusText: String?' <<<"${1:-}" && grep -qF 'fontSize = 10.sp' <<<"${1:-}" \
    && grep -qF 'lineHeight = 12.sp' <<<"${1:-}"
}
p_arrow_adjacent() {
  ! has_weight_spacer "${1:-}" && grep -qF 'Spacer(Modifier.width(4.dp))' <<<"${1:-}"
}
p_drawer_footer() {
  grep -qF 'heightIn(min = 48.dp)' <<<"${1:-}" && grep -qF 'navigationBarsPadding()' <<<"${1:-}"
}
p_banner_limited() {
  grep -qF 'heightIn(max =' <<<"${1:-}" && grep -qF 'verticalScroll(' <<<"${1:-}"
}

if [ "$MODE" = selftest ]; then
  tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
  cat > "$tmp/good.kt" <<'EOF'
private fun InputBar(
    value: String,
) {
}
private fun ChatTopBar(
    title: String,
    statusText: String? = null,
) {
    Column(Modifier.weight(1f)) {
        Text(title)
        Text(statusText ?: "", fontSize = 10.sp, lineHeight = 12.sp)
    }
}
private fun ProcessItem(
    group: Int,
) {
    Text("过程")
    Spacer(Modifier.width(4.dp))
}
private fun ProcessReasoning(
    msg: Int,
) {
    Text("思考")
    Spacer(Modifier.width(4.dp))
}
private fun ToolRow(msg: Int) {
    Text("tool")
    Spacer(Modifier.width(4.dp))
}
private fun DrawerContent() {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp))
}
private fun NoticeBanner(message: String) {
    Row(Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
        Text(message, modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()))
    }
}
EOF
  cat > "$tmp/bad.kt" <<'EOF'
private fun InputBar(
    statusText: String? = null,
) {
}
private fun ChatTopBar(
    title: String,
) {
    Text(title, fontSize = 16.sp)
}
private fun ProcessItem(
    group: Int,
) {
    Text("过程")
    Spacer(Modifier.weight(1f))
}
private fun ProcessReasoning(
    msg: Int,
) {
    Text("思考")
    Spacer(Modifier.weight(1f))
}
private fun ToolRow(msg: Int) {
    Text("tool")
    Spacer(Modifier.weight(1f))
}
private fun DrawerContent() {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
    }
    Row(Modifier.fillMaxWidth())
}
private fun NoticeBanner(message: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(message, modifier = Modifier.weight(1f))
    }
}
EOF
  FAIL=0
  ok() { echo "  PASS selftest $*"; }
  no() { echo "  FAIL selftest $*"; FAIL=$((FAIL+1)); }
  p_inputbar_clean "$(func_body "$tmp/good.kt" 'private fun InputBar(')" && ok "干净底栏不误红" || no "干净底栏误红"
  p_inputbar_clean "$(func_body "$tmp/bad.kt" 'private fun InputBar(')" && no "底栏有状态未判红" || ok "底栏有状态判红"
  p_topbar_status "$(func_body "$tmp/good.kt" 'private fun ChatTopBar(')" && ok "顶栏 10sp 状态不误红" || no "顶栏 10sp 状态误红"
  p_topbar_status "$(func_body "$tmp/bad.kt" 'private fun ChatTopBar(')" && no "无状态顶栏未判红" || ok "无状态顶栏判红"
  p_arrow_adjacent "$(func_body "$tmp/good.kt" 'private fun ProcessItem(')" && ok "箭头相邻不误红" || no "箭头相邻误红"
  p_arrow_adjacent "$(func_body "$tmp/bad.kt" 'private fun ProcessItem(')" && no "weight 隔开未判红" || ok "weight 隔开判红"
  p_arrow_adjacent "$(func_body "$tmp/bad.kt" 'private fun ProcessReasoning(')" && no "思考行 weight 未判红" || ok "思考行 weight 判红"
  p_arrow_adjacent "$(func_body "$tmp/bad.kt" 'private fun ToolRow(')" && no "工具行 weight 未判红" || ok "工具行 weight 判红"
  p_drawer_footer "$(func_body "$tmp/good.kt" 'private fun DrawerContent(')" && ok "抽屉 footer 不误红" || no "抽屉 footer 误红"
  p_drawer_footer "$(func_body "$tmp/bad.kt" 'private fun DrawerContent(')" && no "抽屉 footer 缺 48dp 未判红" || ok "抽屉 footer 缺 48dp 判红"
  p_banner_limited "$(func_body "$tmp/good.kt" 'private fun NoticeBanner(')" && ok "横幅限高不误红" || no "横幅限高误红"
  p_banner_limited "$(func_body "$tmp/bad.kt" 'private fun NoticeBanner(')" && no "无限高横幅未判红" || ok "无限高横幅判红"
  has_weight_spacer "" && no "空样本误红" || ok "空样本不误红"
  echo "selftest fails=$FAIL"
  [ "$FAIL" -eq 0 ] && exit 0; exit 1
fi

FAIL=0; SKIP=0
pass() { echo "PASS $*"; }
fail() { echo "FAIL $*"; FAIL=$((FAIL+1)); }
skip() { echo "SKIP $*"; SKIP=$((SKIP+1)); }

[ -f "$UI" ] || { echo "FAIL 缺 $UI"; exit 1; }

INPUTBAR=$(func_body "$UI" 'private fun InputBar(')
TOPBAR=$(func_body "$UI" 'private fun ChatTopBar(')
PROCITEM=$(func_body "$UI" 'private fun ProcessItem(')
REASON=$(func_body "$UI" 'private fun ProcessReasoning(')
TOOLROW=$(func_body "$UI" 'private fun ToolRow(')
DRAWER=$(func_body "$UI" 'private fun DrawerContent(')
BANNER=$(func_body "$UI" 'private fun NoticeBanner(')

# 1) 底栏不再有状态行（T1）：InputBar 里不得出现 statusText
if [ -z "$INPUTBAR" ]; then
  fail "1 找不到 private fun InputBar("
elif p_inputbar_clean "$INPUTBAR"; then
  pass "1 底栏 InputBar 无 statusText（不再占一行）"
else
  fail "1 InputBar 仍有 statusText（底栏还在渲染状态行）"
fi

# 2) 顶栏接 statusText 且用 10sp / 12sp 行高（T1）
if [ -z "$TOPBAR" ]; then
  fail "2 找不到 private fun ChatTopBar("
elif p_topbar_status "$TOPBAR"; then
  pass "2 顶栏 ChatTopBar 有 statusText，状态 10sp / lineHeight 12sp"
else
  fail "2 顶栏缺 statusText 或不是 10sp/12sp（$(grep -c 'fontSize = 10.sp' <<<"$TOPBAR" || true) 处 10sp）"
fi

# 3) 调用点把 st.statusText 传给顶栏（全文件只允许这一处）
n_status=$(grep -cF 'statusText = st.statusText' "$UI")
if grep -qF 'ChatTopBar(' "$UI" && [ "${n_status:-0}" = 1 ]; then
  pass "3 调用点 statusText 只进 ChatTopBar（$n_status 处）"
else
  fail "3 调用点没有（或不止一处）把 st.statusText 传给 ChatTopBar（$n_status 处）"
fi

# 4) 四处折叠提示：箭头紧跟标签/度量，不再被 weight 推到行尾（T2）
t2bad=""
has_weight_spacer "$PROCITEM" && t2bad="$t2bad 过程组头"
has_weight_spacer "$(awk '/Text\("收起过程"/{f=1} f{print}' <<<"$PROCITEM" | head -8)" && t2bad="$t2bad 底部收起行"
has_weight_spacer "$REASON" && t2bad="$t2bad 思考子行"
if [ -n "$TOOLROW" ]; then
  has_weight_spacer "$TOOLROW" && t2bad="$t2bad 工具行"
else
  skip "4c 找不到 private fun ToolRow(（可能已改名）"
fi
if [ -z "$t2bad" ]; then
  pass "4 四处折叠提示箭头相邻（无 weight spacer）"
else
  fail "4 折叠提示仍分居左右:$t2bad"
fi
if grep -qF 'Spacer(Modifier.width(4.dp))' <<<"$PROCITEM" && grep -qF 'Spacer(Modifier.width(4.dp))' <<<"$REASON"; then
  pass "4d 箭头与文字间距 4dp"
else
  fail "4d 缺 4dp 相邻间距（箭头贴字或没写）"
fi

# 5) 抽屉底部「服务器设置」行可见高度（T3）
if [ -z "$DRAWER" ]; then
  fail "5 找不到 private fun DrawerContent("
elif p_drawer_footer "$DRAWER"; then
  pass "5 抽屉 footer 有 heightIn(min = 48.dp) + navigationBarsPadding"
else
  fail "5 抽屉 footer 仍会被窗口裁掉（缺 48dp 下限或 navigationBarsPadding）"
fi

# 6) /help 多行横幅限高 + 可滚动（T4）
if [ -z "$BANNER" ]; then
  fail "6 找不到 private fun NoticeBanner("
elif p_banner_limited "$BANNER"; then
  pass "6 NoticeBanner 有限高（屏高 30%）+ 内部 verticalScroll"
else
  fail "6 NoticeBanner 没有限高/滚动（多行会把顶栏压掉）"
fi

# 7) 限高倍数抽成纯函数并单测（T4 可回归）
if grep -qF 'internal fun bannerMaxHeightDp(' "$UI" \
   && [ -f "$REPO/app/src/test/java/dev/pi/hub/BannerHeightTest.kt" ]; then
  pass "7 bannerMaxHeightDp 有单测 BannerHeightTest"
else
  fail "7 缺 bannerMaxHeightDp 或 BannerHeightTest"
fi

echo "fails=$FAIL skips=$SKIP"
[ "$FAIL" -ne 0 ] && exit 1
[ "$SKIP" -ne 0 ] && exit 77
exit 0
