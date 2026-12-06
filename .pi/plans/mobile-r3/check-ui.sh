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

# ---------- mobile-r6：路径选择体验 / 抽屉冗余入口 / 长按一致 ----------
# 7) 路径展示统一走纯函数（1a/1b）：只允许一处实现 + 展示处调用
missing=""
for fn in 'internal fun shortenPath(' 'internal fun pathDisplayLabel(' 'internal fun resolveHomePath(' \
          'internal fun guessHome(' 'internal fun localPathSuggestions(' 'internal fun completeDirPath('; do
  grep -qF "$fn" "$UI" || missing="$missing ${fn#internal fun }"
done
if [ -z "$missing" ]; then pass "7 路径纯函数齐（shortenPath/pathDisplayLabel/resolveHomePath/guessHome/localPathSuggestions/completeDirPath）"; else
  fail "7 路径纯函数缺:$missing"
fi
n_disp=$(grep -cF 'pathDisplayLabel(' "$UI")
n_short=$(grep -cF 'shortenPath(' "$UI")
if [ "${n_disp:-0}" -ge 3 ] && [ "${n_short:-0}" -ge 2 ]; then
  pass "7b 展示处调用 pathDisplayLabel=$n_disp shortenPath=$n_short"
else
  fail "7b 展示处没统一走缩略函数（pathDisplayLabel=$n_disp<3 或 shortenPath=$n_short<2）"
fi

# 8) 联想候选（1c/1d）：共享输入组件 + 降级文案 + 粘贴入口
missing=""
for needle in 'private fun PathField(' 'private fun PathSuggestionList(' 'private fun PathCandidateRow(' \
              'internal fun pathInputDir(' '未开启主机目录联想' '已退化为本地候选' '粘贴路径' '点一下补全'; do
  grep -qF "$needle" "$UI" || missing="$missing $needle"
done
n_field=$(grep -cF 'PathField(' "$UI")
if [ -z "$missing" ] && [ "${n_field:-0}" -ge 3 ]; then
  pass "8 联想候选齐（PathField 调用 $n_field 处，含降级文案与粘贴入口）"
else
  fail "8 联想候选缺:$missing（PathField=$n_field<3 或组件缺失）"
fi

# 9) 抽屉里不再有「导出并分享当前会话」整行（#2）：只允许出现在标题行 ⋮ 菜单里
bad_row=$(grep -cF 'DrawerAction("导出' "$UI")
occ=$(grep -cF '导出并分享当前会话' "$UI")
in_menu=$(python3 - "$UI" <<'PYEOF'
import sys
s = open(sys.argv[1], encoding='utf-8').read()
menu = s.find('private fun DrawerOverflowMenu(')
hit = s.find('Text("导出并分享当前会话"')
print(1 if menu >= 0 and hit > menu else 0)
PYEOF
)
if [ "${bad_row:-0}" -eq 0 ] && [ "$in_menu" = 1 ]; then
  pass "9 抽屉无独立导出整行（仅标题行 ⋮ 一处）"
else
  fail "9 抽屉仍有独立导出入口（DrawerAction导出=$bad_row 文案$occ 处、首次出现位于⋮内=$in_menu）"
fi

# 10) 长按 / ⋮ 统一到一个动作浮层（#3）
AS=$(grep -cF 'private fun ActionSheet(' "$UI")
AS_CALLS=$(grep -cF 'ActionSheet(' "$UI")
WS_DUMP=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP"' EXIT
awk '/private fun WorkspaceHeader\(/,/^@Composable/' "$UI" > "$WS_DUMP"
if [ "${AS:-0}" -eq 1 ] && [ "${AS_CALLS:-0}" -ge 3 ]; then
  pass "10 动作浮层唯一（定义 1 处，调用 $AS_CALLS 处）"
else
  fail "10 动作浮层不唯一或未被复用（定义=$AS 调用=$AS_CALLS<3）"
fi
if grep -q 'DropdownMenu(' "$WS_DUMP"; then
  fail "10b 工作区头仍用 DropdownMenu（要求走 ActionSheet）"
else
  pass "10b 工作区头不再有 DropdownMenu"
fi
if grep -q 'onLongClick = onMenu' "$WS_DUMP"; then
  pass "10c 工作区头长按 → 动作浮层"
else
  fail "10c 工作区长按未接动作浮层"
fi
if grep -qF 'onLongClick = { vm.startSessionSelection' "$UI"; then
  fail "10d 会话长按仍直接进全屏选择模式"
else
  pass "10d 会话长按不再直接进选择模式"
fi
if grep -qF '多选（分享 / 删除）' "$UI"; then
  pass "10e 「多选」是浮层里的一项"
else
  fail "10e 浮层里没有「多选」项"
fi

# 11) 路径纯函数单测存在且覆盖 1a/1b/1d
T="$REPO/app/src/test/java/dev/pi/hub/PathDisplayTest.kt"
if [ -f "$T" ]; then
  n_t=$(grep -c '@Test' "$T")
  missing=""
  for needle in 'shortenPath' 'pathDisplayLabel' 'resolveHomePath' 'localPathSuggestions' 'pathInputDir'; do
    grep -qF "$needle" "$T" || missing="$missing $needle"
  done
  if [ -z "$missing" ] && [ "${n_t:-0}" -ge 8 ]; then
    pass "11 路径单测 $n_t 条（shortenPath/pathDisplayLabel/resolveHomePath/localPathSuggestions 均覆盖）"
  else
    fail "11 路径单测覆盖不足（@Test=$n_t<8 或缺:$missing）"
  fi
else
  fail "11 缺 $T"
fi

# 12) 教程屏（TUTORIAL-R1）：五个网络场景 + 令牌来源 + 复制入口都在，且不引新依赖
TUT="$REPO/app/src/main/java/dev/pi/hub/Tutorial.kt"
if [ -f "$TUT" ]; then
  missing=""
  for needle in '"lan"' '"hotspot"' '"tailscale"' '"tunnel"' '"proxy"' \
                'pi-hub pair-code' 'pi-hub web-login' 'pi-hub token' \
                'adb reverse tcp:6768 tcp:6768' 'PI_HUB_TRUST_FORWARDED_FOR=1' \
                'LocalClipboardManager' 'fun TutorialScreen('; do
    grep -qF "$needle" "$TUT" || missing="$missing $needle"
  done
  [ -z "$missing" ] && pass "12 教程屏五场景齐全" || fail "12 教程屏缺:$missing"
  grep -qE '^package dev\.pi\.hub$' "$TUT" || fail "12 教程屏 package 不是 dev.pi.hub"
  if grep -qE '^import (retrofit|okhttp3\.internal|androidx\.navigation|dagger|io\.ktor)' "$TUT"; then
    fail "12 教程屏引了新依赖"
  fi
else
  fail "12 缺 $TUT"
fi

# ---------- mobile-r7 / A1-a：真·上下文菜单（锚定触点的 Popup，不是 Dialog/全屏 sheet） ----------
# 13) 菜单实现必须是 Popup：同一函数体内有 Popup + focusable，且没有 Dialog / 全屏遮罩
AS_DUMP=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP" "$AS_DUMP"' EXIT
python3 - "$UI" > "$AS_DUMP" <<'PYEOF'
import sys
lines = open(sys.argv[1], encoding='utf-8').read().split('\n')
start = next(i for i, l in enumerate(lines) if l.startswith('private fun ActionSheet('))
end = start
while lines[end] != '}':
    end += 1
print('\n'.join(lines[start:end + 1]))
PYEOF
missing=""
grep -qF 'Popup(' "$AS_DUMP" || missing="$missing Popup("
grep -qF 'properties = PopupProperties(focusable = true)' "$AS_DUMP" || missing="$missing focusable=true"
grep -qF 'popupPositionProvider' "$AS_DUMP" || missing="$missing popupPositionProvider"
bad=""
grep -qE '\bDialog\(|\bAlertDialog\(|ModalBottomSheet|fillMaxSize\(' "$AS_DUMP" && bad="Dialog/全屏遮罩"
n_touch=$(grep -cF 'class TouchMenuPositionProvider(' "$UI")
if [ -z "$missing" ] && [ -z "$bad" ] && [ "${n_touch:-0}" -eq 1 ]; then
  pass "13 菜单实现是锚定触点的 Popup（focusable=true，无 Dialog/全屏遮罩，位置钳制器 1 处）"
else
  fail "13 菜单不是锚定触点的 Popup（缺:$missing 出现:$bad 位置钳制器=$n_touch）"
fi

# 14) 四处调用点齐全：会话长按 / 工作区长按 / 工作区 ⋮ / 消息气泡长按
n_track=$(grep -cF 'trackPressPoint(' "$UI")          # 1 处定义 + 4 处触点
n_sheet=$(grep -cF 'ActionSheet(' "$UI")              # 1 处定义 + 4 处调用
n_sess=$(grep -cF 'onSessionMenu: (SessionItem, IntOffset) -> Unit' "$UI")
n_ws=$(grep -cF 'onWorkspaceMenu: (Workspace, Int, IntOffset) -> Unit' "$UI")
n_msg=$(grep -cF 'messageMenuActions(' "$UI")         # 1 处定义 + 2 处调用（用户/助手气泡）
n_tail=$(grep -cF 'onOpenMenu(press.tail())' "$UI")
n_long=$(grep -cF 'onLongClick = { onLongClick(press.lastPress) }' "$UI")
if [ "$n_track" -ge 5 ] && [ "$n_sheet" -ge 5 ] && [ "$n_sess" -eq 2 ] && [ "$n_ws" -ge 1 ] \
   && [ "$n_msg" -ge 3 ] && [ "$n_tail" -ge 1 ] && [ "$n_long" -ge 1 ]; then
  pass "14 四处触点齐全（trackPressPoint=$n_track ActionSheet=$n_sheet 会话回调=$n_sess 工作区回调=$n_ws 消息菜单=$n_msg ⋮=$n_tail 会话长按=$n_long）"
else
  fail "14 上下文菜单调用点不全（trackPressPoint=$n_track<5 ActionSheet=$n_sheet<5 会话回调=$n_sess≠2 工作区回调=$n_ws 消息菜单=$n_msg<3 ⋮=$n_tail 会话长按=$n_long）"
fi

# 15) 全仓没有「长按 → 全屏/模态菜单」的路径，消息长按必须落在共享菜单上
bad=""
grep -qF 'onLongClick = { vm.startSessionSelection' "$UI" && bad="$bad 会话长按直进选择模式"
grep -qF 'onLongClick = { onSessionMenu(' "$UI" && bad="$bad 会话长按未带触点"
grep -q 'ModalBottomSheet' "$UI" && bad="$bad ModalBottomSheet"
n_msg_long=$(grep -cF 'onLongClick = { menuOpen = true }' "$UI")
if [ -z "$bad" ] && [ "${n_msg_long:-0}" -ge 2 ]; then
  pass "15 无长按直进全屏/模态（消息气泡长按开菜单 $n_msg_long 处）"
else
  fail "15 仍有长按直进全屏/模态的路径:$bad（消息长按 $n_msg_long<2）"
fi

# ---------- mobile-r7 / A1-c：/stats 的回合级速率字段（只增，缺失不显示） ----------
API="$REPO/app/src/main/java/dev/pi/hub/Api.kt"
missing=""
for needle in 'val tokensPerSecond: Double? = null' 'val cacheHitRate: Double? = null' \
              'optDouble("tokensPerSecond"' 'optDouble("cacheHitRate"'; do
  grep -qF "$needle" "$API" || missing="$missing $needle"
done
n_use=$(grep -cF 'server.tokensPerSecond?.let' "$UI")
n_use2=$(grep -cF 'server.cacheHitRate?.let' "$UI")
if [ -z "$missing" ] && [ "$n_use" -eq 1 ] && [ "$n_use2" -eq 1 ]; then
  pass "16 速率字段可选（可空解析 + 统计面板 ?.let 各 1 处，缺失不显示）"
else
  fail "16 速率字段接线不全（缺:$missing tokensPerSecond?.let=$n_use cacheHitRate?.let=$n_use2）"
fi


# ---------- mobile-r9 / A2：跨端一致性（PLAN .pi/plans/r9-consistency） ----------
THEME="$REPO/app/src/main/java/dev/pi/hub/Theme.kt"
VM="$REPO/app/src/main/java/dev/pi/hub/ViewModel.kt"
FMT="$REPO/app/src/test/java/dev/pi/hub/FormatTimeTest.kt"

# 17) 会话长按菜单 ≥5 项，且含「重命名 / 复制为新分支 / 导出会话 / 压缩上下文 / 多选」四动作用全
SESS_DUMP=$(mktemp)
trap 'rm -f "$INPUTBAR_DUMP" "$WS_DUMP" "$AS_DUMP" "$SESS_DUMP"' EXIT
python3 - "$UI" > "$SESS_DUMP" <<'PYEOF'
import sys
s = open(sys.argv[1], encoding='utf-8').read()
start = s.find('is ActionSheetTarget.SessionTarget -> ActionSheet(')
end = s.find('is ActionSheetTarget.WorkspaceTarget -> ActionSheet(', start)
print(s[start:end if end > start else len(s)])
PYEOF
n_sess_actions=$(grep -cF 'SheetAction(' "$SESS_DUMP")
missing=""
for label in '"重命名"' '"复制为新分支"' '"导出会话（HTML）"' '"压缩上下文"' '"多选（分享 / 删除）"'; do
  grep -qF "SheetAction($label" "$SESS_DUMP" || missing="$missing $label"
done
if [ "${n_sess_actions:-0}" -ge 5 ] && [ -z "$missing" ]; then
  pass "17 会话长按菜单 $n_sess_actions 项（重命名/复制为新分支/导出/压缩/多选 齐）"
else
  fail "17 会话长按菜单项不足（SheetAction=$n_sess_actions<5 或缺:$missing）"
fi

# 18) 工具卡三类字段：耗时 / 失败色 / 参数段，一路从契约透传到渲染
missing=""
grep -qF 'val toolArgs: String? = null' "$API" || missing="$missing Api.toolArgs"
grep -qF 'val isError: Boolean = false' "$API" || missing="$missing Api.isError"
grep -qF 'toolArgsText(' "$API" || missing="$missing toolArgsText"
grep -qF 'isError = e.optBoolean("isError"' "$VM" || missing="$missing VM.tool_end.isError"
grep -qF 'durationMs = durationMs ?: it[idx].durationMs' "$VM" || missing="$missing VM.tool_end.durationMs"
grep -qF 'formatDurationLabel(' "$UI" || missing="$missing Ui.formatDurationLabel"
grep -qF '"完成"' "$UI" || missing="$missing Ui.完成"
grep -qF '"失败"' "$UI" || missing="$missing Ui.失败"
grep -qF '"参数"' "$UI" || missing="$missing Ui.参数段"
grep -qF 'msg.toolArgs' "$UI" || missing="$missing Ui.toolArgs渲染"
if [ -z "$missing" ]; then
  pass "18 工具卡字段透传齐（durationMs/isError/toolArgs → 完成·耗时/失败红/参数段）"
else
  fail "18 工具卡字段透传缺:$missing"
fi

# 19) 会话菜单三步流程的契约 + ViewModel 薄封装各存在
missing=""
grep -qF '/name"' "$API" || missing="$missing POST /name"
grep -qF '/compact"' "$API" || missing="$missing POST /compact"
grep -qF '/export"' "$API" || missing="$missing POST /export"
for fn in 'fun renameSession(' 'fun compactSession(' 'fun exportSession(' 'fun forkSession('; do
  grep -qF "$fn" "$VM" || missing="$missing $fn"
done
if [ -z "$missing" ]; then
  pass "19 会话菜单三步流程齐（rename/compact/export/fork：契约 + ViewModel）"
else
  fail "19 会话菜单流程缺:$missing"
fi

# 20) 深色 token 与网页 CSS 一致：背景 / 主色 / 危险色三值逐字相同
missing=""
grep -qF 'background = Color(0xFF0F1115)' "$THEME" || missing="$missing bg#0f1115"
grep -qF 'primary = Color(0xFF5AA9FF)' "$THEME" || missing="$missing accent#5aa9ff"
grep -qF 'danger = Color(0xFFFF6B6B)' "$THEME" || missing="$missing danger#ff6b6b"
grep -qF 'surface = Color(0xFF151922)' "$THEME" || missing="$missing bg-soft#151922"
if [ -z "$missing" ]; then
  pass "20 深色 token 对齐网页（bg #0f1115 / accent #5aa9ff / danger #ff6b6b / surface #151922）"
else
  fail "20 深色 token 未对齐:$missing"
fi

# 21) 会话行相对时间：纯函数 + 单测
if grep -qF 'internal fun formatTimeRel(' "$UI" && grep -qF 'formatTimeRel(' "$UI" \
   && [ -f "$FMT" ] && grep -qF 'formatTimeRel(' "$FMT"; then
  pass "21 相对时间纯函数 formatTimeRel + 单测存在"
else
  fail "21 相对时间纯函数/单测缺失（Ui.kt formatTimeRel 或 FormatTimeTest.kt）"
fi

echo "fails=$FAIL skips=$SKIP"
[ "$FAIL" -ne 0 ] && exit 1
[ "$SKIP" -ne 0 ] && exit 77
exit 0
