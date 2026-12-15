#!/usr/bin/env bash
# android-subagent-panel-r1 静态门：子代理只读页排版（P1）+ 首次任务折叠（P2）。
# 用法：bash .pi/plans/mobile-r3/check-subagent-panel.sh
# 退出码：0 全过 / 1 有 FAIL。
#
# 判据（PLAN §3，每条都做过「改坏必红」阴性控制，读数见 .pi/plans/android-subagent-panel-r1/B.md）：
#   P1 ① SubagentChildMessage 体内 MarkdownText( 覆盖所有消息正文（不在 `if (msg.role == "assistant")` 独占分支）；
#      ② 无 Text(msg.text / Text(body 裸正文兜底；③ 附件只走紧凑 chip 行（SubagentAttachmentRows，不铺开全文）；
#      ④ 只读红线不破（SubagentUi.kt 无网络调用 / 无 VM / 无 prefs 写，SubagentChildScreen 无输入栏/发送/停止/排队）。
#   P2 ⑤ SubagentPanel.kt 纯函数（无 Android 依赖）：首条 user 默认折叠、用户显式展开/收起、有界预览、附件有界 chip；
#      ⑥ SubagentUi.kt 有 `展开`/`收起` 可点控件（文案来自 SUBAGENT_EXPAND_TEXT / SUBAGENT_COLLAPSE_TEXT）+ 无障碍
#         contentDescription + 本地 remember 状态，且按 view.token key 重置；
#      ⑦ SubagentPanelTest.kt 覆盖正反用例（含阴性控制用例名「首条任务默认展开必红」「没有收起入口必红」）。
set -uo pipefail
SELF_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$SELF_DIR/../../.." && pwd)
UI_DIR="$REPO/app/src/main/java/dev/pi/hub"
SUBAGENT_UI="$UI_DIR/SubagentUi.kt"
SUBAGENT_PANEL="$UI_DIR/SubagentPanel.kt"
SUBAGENT_TEST="$REPO/app/src/test/java/dev/pi/hub/SubagentPanelTest.kt"

FAIL=0
pass() { echo "PASS $*"; }
fail() { echo "FAIL $*"; FAIL=$((FAIL + 1)); }

# ---------- P1：所有角色正文走主会话同一 MarkdownText ----------
if [ -f "$SUBAGENT_UI" ]; then
  MSG_BODY=$(awk '/^private fun SubagentChildMessage\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
  missing=""
  [ -f "$SUBAGENT_PANEL" ] || missing="$missing 缺 SubagentPanel.kt（折叠/排版纯函数）"
  [ -f "$SUBAGENT_TEST" ] || missing="$missing 缺 SubagentPanelTest.kt（纯函数单测）"
  [ -n "$MSG_BODY" ] || missing="$missing 抽不到 SubagentChildMessage 函数体"
  grep -qF 'MarkdownText(' <<< "$MSG_BODY" || missing="$missing SubagentChildMessage 没用 MarkdownText"
  grep -qF 'text = body,' <<< "$MSG_BODY" || missing="$missing MarkdownText 的 text 不是统一正文 body"
  grep -qF 'streaming = msg.streaming' <<< "$MSG_BODY" || missing="$missing 流式 text 没走同一 MarkdownText"
  grep -qF 'if (msg.role == "assistant")' <<< "$MSG_BODY" &&
    missing="$missing 仍有 assistant 独占的 Text/Markdown 分支（user/tool 会退化成裸文本）"
  grep -qF 'Text(msg.text' <<< "$MSG_BODY" && missing="$missing 仍有裸 Text(msg.text"
  grep -qF 'Text(body' <<< "$MSG_BODY" && missing="$missing 正文用裸 Text(body（应走 MarkdownText）"
  grep -qF 'SubagentAttachmentRows(' <<< "$MSG_BODY" || missing="$missing 附件没走紧凑 chip 行 SubagentAttachmentRows"
  if [ -z "$missing" ]; then
    pass "P1-1 SubagentChildMessage 所有角色正文统一走 MarkdownText（无 assistant 独占分支 / 无裸 Text 兜底）"
  else
    fail "P1-1 排版归一缺:$missing"
  fi
else
  fail "P1-1 缺 $SUBAGENT_UI"
fi

# P1-2：全文件不再有裸 Text(msg.text
if [ -f "$SUBAGENT_UI" ] && ! grep -qF 'Text(msg.text' "$SUBAGENT_UI"; then
  pass "P1-2 SubagentUi.kt 全文件无裸 Text(msg.text"
else
  fail "P1-2 SubagentUi.kt 仍有裸 Text(msg.text（markdown 符号裸露）"
fi

# P1-3：附件紧凑行（只画 种类 + 单行文件名，不铺开正文；折叠态有界）
ATT_ROWS=$(awk '/^private fun SubagentAttachmentRows\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
missing=""
[ -n "$ATT_ROWS" ] || missing="$missing 抽不到 SubagentAttachmentRows"
grep -qF 'subagentVisibleAttachments(attachments, collapsed)' <<< "$ATT_ROWS" ||
  missing="$missing 折叠态附件没走有界纯函数 subagentVisibleAttachments"
grep -qF 'chip.kind' <<< "$ATT_ROWS" || missing="$missing chip 没画种类"
grep -qF 'chip.label' <<< "$ATT_ROWS" || missing="$missing chip 没画文件名"
grep -qF 'maxLines = 1' <<< "$ATT_ROWS" || missing="$missing chip 文件名没单行省略"
grep -qF 'MarkdownText(' <<< "$ATT_ROWS" && missing="$missing 附件行里铺开了 Markdown 全文"
if [ -z "$missing" ]; then
  pass "P1-3 附件渲染为紧凑 chip 行（种类 + 单行文件名；折叠态有界，不铺开全文）"
else
  fail "P1-3 附件紧凑行缺:$missing"
fi

# ---------- P2：首条任务默认折叠 + 展开/收起控件 ----------
# P2-1 纯函数（无 Android 依赖）
if [ -f "$SUBAGENT_PANEL" ]; then
  missing=""
  grep -qE '^import (android|androidx)\.' "$SUBAGENT_PANEL" && missing="$missing SubagentPanel.kt 引了 Android 依赖（单测跑不了）"
  for fn in 'fun subagentFirstUserIndex(' 'fun subagentUserCollapsed(' 'fun subagentFoldPreview(' \
            'fun subagentUserFold(' 'fun subagentMessageFold(' 'fun subagentAttachmentChips(' \
            'fun subagentVisibleAttachments(' 'fun subagentAttachmentSummary('; do
    grep -qF "$fn" "$SUBAGENT_PANEL" || missing="$missing 缺纯函数 ${fn#fun }"
  done
  grep -qF 'const val SUBAGENT_EXPAND_TEXT = "展开"' "$SUBAGENT_PANEL" || missing="$missing 缺「展开」文案常量"
  grep -qF 'const val SUBAGENT_COLLAPSE_TEXT = "收起"' "$SUBAGENT_PANEL" || missing="$missing 缺「收起」文案常量"
  grep -qF 'const val SUBAGENT_EXPAND_TASK_DESC = "展开子代理任务"' "$SUBAGENT_PANEL" ||
    missing="$missing 缺「展开子代理任务」无障碍文案"
  grep -qF 'const val SUBAGENT_COLLAPSE_TASK_DESC = "收起子代理任务"' "$SUBAGENT_PANEL" ||
    missing="$missing 缺「收起子代理任务」无障碍文案"
  MAXC=$(sed -n 's/^const val SUBAGENT_PREVIEW_MAX_CHARS = \([0-9][0-9]*\)$/\1/p' "$SUBAGENT_PANEL" | head -1)
  if [ -z "$MAXC" ] || [ "$MAXC" -le 0 ] || [ "$MAXC" -gt 120 ]; then
    missing="$missing 折叠预览字符上界 SUBAGENT_PREVIEW_MAX_CHARS=${MAXC:-缺}（须 ≤120 ≈4 视觉行，否则折叠态仍占满屏）"
  fi
  COLLAPSED_BODY=$(awk '/^fun subagentUserCollapsed\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_PANEL" 2>/dev/null)
  grep -qF 'null -> isFirstUser' <<< "$COLLAPSED_BODY" ||
    missing="$missing 首条 user（isFirstUser）不再默认折叠（null -> isFirstUser 缺失）"
  if [ -z "$missing" ]; then
    pass "P2-1 SubagentPanel.kt 纯函数齐（无 Android 依赖；首条 user 默认折叠 + 有界预览 + 附件有界 chip + 展开/收起文案常量）"
  else
    fail "P2-1 折叠纯函数缺:$missing"
  fi
else
  fail "P2-1 缺 $SUBAGENT_PANEL"
fi

# P2-2 SubagentUi.kt：展开/收起可点控件 + 无障碍 + 本地 remember 状态（按 view.token 重置）
# 独立复核 P2-4：必须在**函数体**内断言并剔注释，防「注释里塞 token / if (false && …) 死代码」假绿。
missing=""
MSG_NC=$(sed -E 's://.*$::' <<< "$MSG_BODY" 2>/dev/null)
CHILD_BODY=$(awk '/^internal fun SubagentChildScreen\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
CHILD_NC=$(sed -E 's://.*$::' <<< "$CHILD_BODY" 2>/dev/null)
grep -qF 'if (false' <<< "$MSG_NC" && missing="$missing SubagentChildMessage 出现 if (false 死代码（折叠控件假绿）"
grep -qF 'if (fold.collapsible' <<< "$MSG_NC" || missing="$missing SubagentChildMessage 没按 fold.collapsible 画控件"
grep -qF 'fold.toggleLabel' <<< "$MSG_NC" || missing="$missing SubagentChildMessage 没画 展开/收起 文案（fold.toggleLabel）"
grep -qF 'fold.toggleDescription' <<< "$MSG_NC" || missing="$missing SubagentChildMessage 没接 展开/收起 的 contentDescription"
grep -qF 'contentDescription = fold.toggleDescription' <<< "$MSG_NC" ||
  missing="$missing 展开/收起 控件缺无障碍 contentDescription"
grep -qF '.clickable(onClick = onToggleFold)' <<< "$MSG_NC" || missing="$missing 展开/收起 控件不可点（没有 onClick）"
grep -qF 'onToggleFold = { userExpanded[msg.key] = fold.collapsed }' <<< "$CHILD_NC" ||
  missing="$missing 点击没切换本地展开态"
grep -qF 'remember(view.token) { mutableStateMapOf' <<< "$CHILD_NC" ||
  missing="$missing 展开态不是按 view.token key 的本地 remember（切换子代理会继承上一份）"
if [ -z "$missing" ]; then
  pass "P2-2 SubagentUi.kt 有 展开/收起 可点控件 + contentDescription + 本地 remember(view.token) 状态（函数体内断言，剔注释）"
else
  fail "P2-2 折叠控件缺:$missing"
fi

# P2-3 单测在册（首条默认折叠 / 展开 / 收起 / 非首条默认 + 两条阴性控制）
if [ -f "$SUBAGENT_TEST" ]; then
  missing=""
  for a in '首条任务默认折叠' '首条短任务不画无效展开控件' '展开后返回全文并给收起入口' '点击收起后回到有界预览' \
           '非首条短user消息默认展开且无折叠控件' '非首条长文本或带附件可手动折叠' \
           '首条任务默认展开必红' '没有收起入口必红'; do
    grep -qF "$a" "$SUBAGENT_TEST" || missing="$missing 缺用例「$a」"
  done
  n_t=$(grep -c '@Test' "$SUBAGENT_TEST")
  [ "${n_t:-0}" -ge 8 ] || missing="$missing @Test=$n_t<8"
  if [ -z "$missing" ]; then
    pass "P2-3 SubagentPanelTest.kt 单测 $n_t 条（首条默认折叠/展开/收起/非首条默认 + 阴性控制「首条任务默认展开必红」「没有收起入口必红」）"
  else
    fail "P2-3 折叠单测缺:$missing"
  fi
else
  fail "P2-3 缺 $SUBAGENT_TEST"
fi

# ---------- 只读红线：SubagentUi.kt 不发请求 / 不碰 VM / 不写 prefs ----------
missing=""
for n in 'ensureApi(' 'HubApi' 'execute(' 'steerSubagent(' 'startSse' 'EventSource' 'SSE' \
         'runCatching' 'viewModelScope' 'historyPage(' '.post(' 'vm.' 'Prefs' 'SharedPreferences' '.edit()'; do
  grep -qF "$n" "$SUBAGENT_UI" && missing="$missing SubagentUi.kt 出现「$n」"
done
if [ -z "$missing" ]; then
  pass "P3-1 只读红线：SubagentUi.kt 无网络调用 / 无 VM 写动作 / 无 prefs 写（折叠态纯本地）"
else
  fail "P3-1 只读红线被破:$missing"
fi

CHILD_BODY=$(awk '/^internal fun SubagentChildScreen\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
missing=""
[ -n "$CHILD_BODY" ] || missing="$missing 抽不到 SubagentChildScreen 函数体"
for n in 'InputBar(' 'onStop' 'abort(' 'prompt(' 'sendMessage(' 'queue'; do
  grep -qF "$n" <<< "$CHILD_BODY" && missing="$missing 只读页出现写入口「$n」"
done
grep -qF 'onSend = onSteerSend' <<< "$CHILD_BODY" || missing="$missing steer 缝（onSend = onSteerSend）被删"
if [ -z "$missing" ]; then
  pass "P3-2 只读页结构不回归（无输入栏/发送/停止/排队；唯一 steer 缝仍是 onSend = onSteerSend）"
else
  fail "P3-2 只读页结构回归:$missing"
fi

echo "fails=$FAIL"
[ "$FAIL" -ne 0 ] && exit 1
exit 0
