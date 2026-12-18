#!/usr/bin/env bash
# android-subagent-panel-r1 静态门：子代理只读页排版（P1）+ 首次任务折叠（P2）+ android-subagent-ui-r1 去只读横幅/过程组（P4）。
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
#   P4 ⑧ steer 可用不挂「只读：子代理会话」横幅（subagentChildNote + subagentSteerAvailable(caps)）；caps 缺位保留原提示；
#      ⑨ 正文走 subagentDisplayItems（委托 buildDisplayItems）：工具/工具结果/仅思考 assistant 折进默认折叠过程组
#         （DisplayItem.Process + SubagentProcessGroup + SubagentToolRow），禁止 itemsIndexed(view.messages 平铺；
#      ⑩ 单测在册（含阴性命名「若steer可用仍挂只读横幅必红」「若工具输出平铺成顶层必红」）。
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
  # i18n 迁移后文案常量不再是硬编码字面量，必须走 Strings.t(key) getter（硬编码 CJK 由 check-i18n 挡）。
  grep -qF 'val SUBAGENT_EXPAND_TEXT: String get() = Strings.t("subagent.expand")' "$SUBAGENT_PANEL" ||
    missing="$missing 缺「展开」文案常量（SUBAGENT_EXPAND_TEXT 未走 Strings.t(subagent.expand)）"
  grep -qF 'val SUBAGENT_COLLAPSE_TEXT: String get() = Strings.t("subagent.collapse")' "$SUBAGENT_PANEL" ||
    missing="$missing 缺「收起」文案常量（SUBAGENT_COLLAPSE_TEXT 未走 Strings.t(subagent.collapse)）"
  grep -qF 'val SUBAGENT_EXPAND_TASK_DESC: String get() = Strings.t("subagent.expandTask")' "$SUBAGENT_PANEL" ||
    missing="$missing 缺「展开子代理任务」无障碍文案（SUBAGENT_EXPAND_TASK_DESC 未走 Strings.t(subagent.expandTask)）"
  grep -qF 'val SUBAGENT_COLLAPSE_TASK_DESC: String get() = Strings.t("subagent.collapseTask")' "$SUBAGENT_PANEL" ||
    missing="$missing 缺「收起子代理任务」无障碍文案（SUBAGENT_COLLAPSE_TASK_DESC 未走 Strings.t(subagent.collapseTask)）"
  STRINGS_ZH="$UI_DIR/StringsZhCn.kt"
  if [ -f "$STRINGS_ZH" ]; then
    grep -qF '"subagent.expand" to "展开"' "$STRINGS_ZH" || missing="$missing StringsZhCn 的 subagent.expand 不再是「展开」"
    grep -qF '"subagent.collapse" to "收起"' "$STRINGS_ZH" || missing="$missing StringsZhCn 的 subagent.collapse 不再是「收起」"
    grep -qF '"subagent.expandTask" to "展开子代理任务"' "$STRINGS_ZH" ||
      missing="$missing StringsZhCn 的 subagent.expandTask 不再是「展开子代理任务」"
    grep -qF '"subagent.collapseTask" to "收起子代理任务"' "$STRINGS_ZH" ||
      missing="$missing StringsZhCn 的 subagent.collapseTask 不再是「收起子代理任务」"
  else
    missing="$missing 缺 StringsZhCn.kt（subagent.* 文案键真源）"
  fi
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

# ---------- P4：android-subagent-ui-r1（去只读横幅 + 工具/元数据折叠过程组） ----------
# P4-1 steer 可用不挂只读横幅（纯函数 subagentChildNote + SubagentChildScreen 接线）
if [ -f "$SUBAGENT_PANEL" ] && [ -n "$CHILD_BODY" ]; then
  missing=""
  grep -qF 'fun subagentChildNote(note: String, steerAvailable: Boolean): String' "$SUBAGENT_PANEL" ||
    missing="$missing SubagentPanel.kt 缺纯函数 subagentChildNote(note, steerAvailable)"
  grep -qF 'if (steerAvailable) "" else note' "$SUBAGENT_PANEL" ||
    missing="$missing subagentChildNote 没在 steer 可用时返回空串（改回无条件返回 note 必红）"
  CHILD_NC=$(sed -E 's://.*$::' <<< "$CHILD_BODY" 2>/dev/null)
  grep -qF 'subagentChildNote(view.note, subagentSteerAvailable(caps))' <<< "$CHILD_NC" ||
    missing="$missing SubagentChildScreen 横幅没走 subagentChildNote(view.note, subagentSteerAvailable(caps))"
  grep -qF 'if (note.isNotBlank())' <<< "$CHILD_NC" ||
    missing="$missing 横幅没按纯函数结果 note 决定挂不挂（改回无条件 view.note 必红）"
  grep -qF 'contentDescription = note' <<< "$CHILD_NC" ||
    missing="$missing 横幅无障碍文案没用纯函数结果 note"
  grep -qF 'view.note' <<< "$CHILD_NC" || missing="$missing SubagentChildScreen 丢了 view.note 入参（check-ui #73 锚点）"
  grep -qF 'if (view.note.isNotBlank())' <<< "$CHILD_NC" &&
    missing="$missing SubagentChildScreen 又变成无条件挂 view.note（steer 可用仍挂只读横幅）"
  if [ -z "$missing" ]; then
    pass "P4-1 steer 可用时去只读横幅（subagentChildNote + subagentSteerAvailable(caps)；caps 缺位仍用原 note）"
  else
    fail "P4-1 只读横幅接线缺:$missing"
  fi
else
  fail "P4-1 缺 $SUBAGENT_PANEL 或抽不到 SubagentChildScreen"
fi

# P4-2 工具/工具结果折进默认折叠过程组（subagentDisplayItems + DisplayItem.Process + SubagentProcessGroup）
if [ -f "$SUBAGENT_PANEL" ] && [ -f "$SUBAGENT_UI" ]; then
  missing=""
  grep -qF 'fun subagentDisplayItems(' "$SUBAGENT_PANEL" ||
    missing="$missing SubagentPanel.kt 缺纯函数 subagentDisplayItems"
  grep -qF '= buildDisplayItems(messages, streaming)' "$SUBAGENT_PANEL" ||
    missing="$missing subagentDisplayItems 没委托主展示层 buildDisplayItems"
  grep -qF 'fun subagentProcessCollapsed(' "$SUBAGENT_PANEL" ||
    missing="$missing SubagentPanel.kt 缺纯函数 subagentProcessCollapsed"
  grep -qF 'fun subagentToolSummary(' "$SUBAGENT_PANEL" ||
    missing="$missing SubagentPanel.kt 缺纯函数 subagentToolSummary"
  grep -qF 'itemsIndexed(view.messages' "$SUBAGENT_UI" &&
    missing="$missing SubagentUi.kt 又改回 itemsIndexed(view.messages 平铺（工具输出成顶层裸块）"
  CHILD_NC=$(sed -E 's://.*$::' <<< "$CHILD_BODY" 2>/dev/null)
  grep -qF 'subagentDisplayItems(' <<< "$CHILD_NC" ||
    missing="$missing SubagentChildScreen 正文没走 subagentDisplayItems"
  grep -qF 'DisplayItem.Single' <<< "$CHILD_NC" ||
    missing="$missing SubagentChildScreen 没按 DisplayItem.Single 收正文消息"
  grep -qF 'DisplayItem.Process' <<< "$CHILD_NC" ||
    missing="$missing SubagentChildScreen 没按 DisplayItem.Process 分组"
  grep -qF 'SubagentProcessGroup(' <<< "$CHILD_NC" ||
    missing="$missing SubagentChildScreen 没挂 SubagentProcessGroup"
  # dispatch-r15 A-SUB R5：过程组折叠/展开态走 subagentProcessActive（未手动选择时默认折叠、
  # 在跑且为最新组自动展开、手动优先）；subagentProcessCollapsed 仍是同一真值表的取反别名。
  grep -qF 'subagentProcessActive(' <<< "$CHILD_NC" ||
    missing="$missing SubagentChildScreen 过程组展开/折叠态没走 subagentProcessActive（默认折叠/在跑展开/手动优先）"
  grep -qF 'userExpanded = processExpanded[item.group.key]' <<< "$CHILD_NC" ||
    missing="$missing 过程组展开态没读本地 remember 的 processExpanded（用户手动选择没接上）"
  grep -qF 'alive = groupAlive' <<< "$CHILD_NC" ||
    missing="$missing 过程组展开没传 alive = groupAlive（在跑自动展开失效）"
  grep -qF 'val groupAlive = view.alive &&' <<< "$CHILD_NC" ||
    missing="$missing groupAlive 没按 view.alive 判定（在跑过程组不自动展开）"
  grep -qF 'lastOrNull()?.key == lastMsgKey' <<< "$CHILD_NC" ||
    missing="$missing groupAlive 没限定「组内最后一条 == 最新消息」"
  grep -qF 'items(' <<< "$CHILD_NC" ||
    missing="$missing 列表没用 LazyColumn items(key=…) 渲染展示条目"
  PROC_BODY=$(awk '/^private fun SubagentProcessGroup\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
  PROC_NC=$(sed -E 's://.*$::' <<< "$PROC_BODY" 2>/dev/null)
  [ -n "$PROC_NC" ] || missing="$missing 抽不到 SubagentProcessGroup 函数体"
  grep -qF 'processHeaderLabel(group' <<< "$PROC_NC" ||
    missing="$missing 组头没复用 processHeaderLabel/processLabel 口径"
  grep -qF 'AnimatedVisibility(visible = expanded' <<< "$PROC_NC" ||
    missing="$missing 组体没按展开态显隐"
  grep -qF 'SubagentToolRow(' <<< "$PROC_NC" ||
    missing="$missing 组内工具行没走 SubagentToolRow"
  grep -qF 'SubagentReasoningRow(' <<< "$PROC_NC" ||
    missing="$missing 组内思考没走 SubagentReasoningRow"
  grep -qF 'if (false' <<< "$PROC_NC" && missing="$missing SubagentProcessGroup 出现 if (false 死代码"
  TOOL_BODY=$(awk '/^private fun SubagentToolRow\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
  TOOL_NC=$(sed -E 's://.*$::' <<< "$TOOL_BODY" 2>/dev/null)
  [ -n "$TOOL_NC" ] || missing="$missing 抽不到 SubagentToolRow 函数体"
  grep -qF 'subagentToolSummary(msg)' <<< "$TOOL_NC" ||
    missing="$missing 工具行没走纯函数 subagentToolSummary"
  grep -qF 'summary.name' <<< "$TOOL_NC" || missing="$missing 工具行没画工具名"
  grep -qF 'summary.state' <<< "$TOOL_NC" || missing="$missing 工具行没画完成/失败"
  grep -qF 'summary.duration' <<< "$TOOL_NC" || missing="$missing 工具行没画耗时"
  grep -qF 'summary.detail' <<< "$TOOL_NC" || missing="$missing 折叠态没画首行摘要 summary.detail"
  grep -qF 'if (expanded)' <<< "$TOOL_NC" || missing="$missing 展开态分支缺失"
  grep -qF 'argsText' <<< "$TOOL_NC" || missing="$missing 展开态没露参数 toolArgs"
  grep -qF 'outputText' <<< "$TOOL_NC" || missing="$missing 展开态没露输出 msg.text"
  grep -qF 'if (false' <<< "$TOOL_NC" && missing="$missing SubagentToolRow 出现 if (false 死代码"
  REASON_BODY=$(awk '/^private fun SubagentReasoningRow\(/{b=1} b{print} b && /^}$/{exit}' "$SUBAGENT_UI" 2>/dev/null)
  grep -qF 'MarkdownText(' <<< "$REASON_BODY" ||
    missing="$missing 思考行没用 MarkdownText"
  grep -qF 'msg.reasoning' <<< "$REASON_BODY" ||
    missing="$missing 思考行没画 reasoning"
  if [ -z "$missing" ]; then
    pass "P4-2 工具/工具结果/仅思考 assistant 折进默认折叠过程组（subagentDisplayItems + DisplayItem.Process + SubagentProcessGroup + SubagentToolRow）"
  else
    fail "P4-2 过程组折叠缺:$missing"
  fi
else
  fail "P4-2 缺 $SUBAGENT_PANEL 或 $SUBAGENT_UI"
fi

# P4-3 单测在册（P4 新用例 + 两条阴性命名 + @Test 计数下限）
if [ -f "$SUBAGENT_TEST" ]; then
  missing=""
  for a in '若steer可用仍挂只读横幅必红' '若工具输出平铺成顶层必红' '仅思考assistant进过程组不丢' \
           '空或纯user不出空过程组' '工具摘要失败耗时与兜底' '首条任务折叠预览收紧到两行'; do
    grep -qF "$a" "$SUBAGENT_TEST" || missing="$missing 缺用例「$a」"
  done
  n_t4=$(grep -c '@Test' "$SUBAGENT_TEST")
  [ "${n_t4:-0}" -ge 19 ] || missing="$missing @Test=$n_t4<19"
  if [ -z "$missing" ]; then
    pass "P4-3 SubagentPanelTest.kt 新增 P4 单测在册（$n_t4 条 ≥19，含两条阴性命名）"
  else
    fail "P4-3 P4 单测缺:$missing"
  fi
else
  fail "P4-3 缺 $SUBAGENT_TEST"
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
