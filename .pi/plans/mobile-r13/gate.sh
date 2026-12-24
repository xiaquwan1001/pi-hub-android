#!/usr/bin/env bash
# mobile-r13 静态验收门：思考/工具行排版一致、附件多选、已发附件可查看。
# 用法：bash .pi/plans/mobile-r13/gate.sh [--lane A|B|C|all]
# 退出码：0 全过 / 1 有 FAIL / 77 有 SKIP（无 FAIL）
# 约定：只做**结构不变量**断言（能机检的部分）；编译/单测/真机截图由 lane 自己跑、L0 复核。
# 每条断言只增不删；lane 可以往自己那段追加断言。
set -uo pipefail
SELF_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$SELF_DIR/../../.." && pwd)
SRC="$REPO/app/src/main/java/dev/pi/hub"
UI="$SRC/Ui.kt"
VM="$SRC/ViewModel.kt"
API="$SRC/Api.kt"
ATT="$SRC/Attachments.kt"
CACHE="$SRC/SessionCache.kt"

LANE="all"
while [ $# -gt 0 ]; do
  case "$1" in
    --lane) LANE="${2:-all}"; shift 2 ;;
    --lane=*) LANE="${1#*=}"; shift ;;
    *) echo "用法: $0 [--lane A|B|C|all]"; exit 2 ;;
  esac
done

FAIL=0; SKIP=0
pass() { echo "PASS $*"; }
fail() { echo "FAIL $*"; FAIL=$((FAIL+1)); }
skip() { echo "SKIP $*"; SKIP=$((SKIP+1)); }

need_file() { # need_file <path> <lane>
  if [ -f "$1" ]; then return 0; fi
  fail "$2 缺文件 $1"; return 1
}

# 取一段 composable/函数体：awk 从匹配行到下一个 `^@Composable` 或 `^}`（够用即可）
dump() { awk "$1" "$2"; }

# ---------- Lane A：附件多选 ----------
lane_a() {
  echo "--- lane A 附件多选 ---"
  need_file "$UI" A || return
  if grep -q 'PickMultipleVisualMedia' "$UI"; then
    pass "A1 图片选择器用 PickMultipleVisualMedia"
  else
    fail "A1 图片选择器仍是单选（缺 PickMultipleVisualMedia）"
  fi
  if grep -q 'OpenMultipleDocuments' "$UI"; then
    pass "A2 文档选择器用 OpenMultipleDocuments"
  else
    fail "A2 文档选择器仍是单选（缺 OpenMultipleDocuments）"
  fi
  # 多选上限必须与既有配额一致：图片 4 张
  if grep -qE 'PickMultipleVisualMedia\(\s*[0-9]+' "$UI" || grep -qE 'maxItems\s*=\s*[0-9]+' "$UI"; then
    pass "A3 多选显式给了 maxItems 上限"
  else
    fail "A3 多选未显式给 maxItems 上限（会吃到系统默认/无上限）"
  fi
  # 回调必须按集合遍历入列（单个 uri 入列 = 只收第一张）
  if grep -qE '(uris|uriList|results)\??\.(let|forEach)' "$UI" && grep -q 'for (uri in' "$UI"; then
    pass "A4 多选回调逐个入列"
  elif grep -q 'uris' "$UI"; then
    pass "A4 多选回调来自 uris 集合"
  else
    fail "A4 多选回调没有处理 uri 集合"
  fi
  # 配额判定必须抽成纯函数并可单测
  if grep -rq 'fun attachmentReject' "$SRC" && [ -f "$REPO/app/src/test/java/dev/pi/hub/AttachmentLimitTest.kt" ]; then
    pass "A5 配额判定纯函数 + 单测存在"
  else
    fail "A5 缺配额纯函数 attachmentReject* 或单测 AttachmentLimitTest.kt"
  fi
  # A6（lane A 追加）：多选上限与配额常量同一个数，避免两处各写一份 4 后又漂移
  local max_items max_images
  max_items=$(grep -oE 'maxItems\s*=\s*[0-9]+' "$UI" | head -1 | grep -oE '[0-9]+')
  max_images=$(grep -rhoE 'MAX_IMAGE_ATTACHMENTS\s*=\s*[0-9]+' "$SRC" | head -1 | grep -oE '[0-9]+')
  if [ -z "$max_images" ] && grep -rqF 'MAX_IMAGE_ATTACHMENTS = ProtocolGenerated.Shared.ATTACHMENTS_MAX_IMAGES' "$SRC"; then
    # 单一真源（client-audit 02 R2）：别名指向生成物，数值从 ProtocolGenerated.kt 读
    max_images=$(grep -rhoE 'const val ATTACHMENTS_MAX_IMAGES: Int = [0-9]+' "$SRC/ProtocolGenerated.kt" | head -1 | grep -oE '[0-9]+$')
  fi
  if [ -n "$max_items" ] && [ "$max_items" = "$max_images" ]; then
    pass "A6 图片多选上限 $max_items 与 MAX_IMAGE_ATTACHMENTS 一致"
  else
    fail "A6 多选上限（${max_items:-无}）与 MAX_IMAGE_ATTACHMENTS（${max_images:-无}）不一致"
  fi
  # A7（lane A 追加）：多选回调交给 ViewModel 的批量入列，不能退回单条 addAttachment
  if grep -q 'addAttachments(uris' "$UI" && grep -q 'fun addAttachments' "$VM"; then
    pass "A7 多选回调走批量入列 addAttachments"
  else
    fail "A7 多选回调没有走批量入列 addAttachments"
  fi
}

# ---------- Lane B：思考行/工具行排版一致 ----------
lane_b() {
  echo "--- lane B 思考行对齐 ---"
  need_file "$UI" B || return
  local reason; reason=$(dump '/private fun ProcessReasoning\(/,/^@Composable/' "$UI")
  local tool; tool=$(dump '/private fun ToolRow\(/,/^@Composable/' "$UI")
  if [ -z "$reason" ] || [ -z "$tool" ]; then
    fail "B0 抽不到 ProcessReasoning/ToolRow 函数体（改名了就把本门同步改）"
    return
  fi
  # 专属图标 = 标题行里除展开/折叠箭头之外还画了一个图标（只看箭头不算）
  if printf '%s' "$reason" | grep -oE 'Icons\.(Outlined|Filled|Rounded)\.[A-Za-z]+' | grep -qvE 'Expand(Less|More)'; then
    pass "B1 思考行有专属图标"
  else
    fail "B1 思考行没有专属图标（用户：思考没有专属图标）"
  fi
  # 缩进与工具行同口径：两行都必须出现同一 start padding 数值
  local pad_r pad_t
  pad_r=$(printf '%s' "$reason" | grep -oE 'padding\(start = [0-9]+\.dp' | head -1)
  pad_t=$(printf '%s' "$tool" | grep -oE 'padding\(start = [0-9]+\.dp' | head -1)
  if [ -n "$pad_r" ] && [ "$pad_r" = "$pad_t" ]; then
    pass "B2 思考行与工具行左缩进一致（$pad_t）"
  else
    fail "B2 思考行/工具行左缩进不一致（思考『${pad_r:-无}』工具『${pad_t:-无}』）"
  fi
  printf '%s' "$reason" | grep -q 'ExpandLess' \
    && printf '%s' "$reason" | grep -q 'ExpandMore' \
    && pass "B3 思考行有展开/折叠箭头" \
    || fail "B3 思考行缺展开/折叠箭头"
  # 折叠语义不许被顺手改掉：手点优先 + 运行中自动展开
  printf '%s' "$reason" | grep -q 'override' \
    && printf '%s' "$reason" | grep -q 'autoShownOnce' \
    && pass "B4 折叠语义保留（override + autoShownOnce）" \
    || fail "B4 折叠语义被改（缺 override/autoShownOnce）"
  if [ -x "$REPO/.pi/plans/mobile-r3/check-ui.sh" ] || [ -f "$REPO/.pi/plans/mobile-r3/check-ui.sh" ]; then
    if bash "$REPO/.pi/plans/mobile-r3/check-ui.sh" >/tmp/r13-checkui.log 2>&1; then
      pass "B5 mobile-r3/check-ui.sh 仍为 0"
    elif [ $? -eq 77 ]; then
      skip "B5 mobile-r3/check-ui.sh 有 SKIP（无 FAIL）"
    else
      fail "B5 mobile-r3/check-ui.sh 非 0，见 /tmp/r13-checkui.log"
    fi
  else
    skip "B5 缺 mobile-r3/check-ui.sh"
  fi
  # --- lane B 追加（r13 B）：正文文字起点必须与工具行展开内容**同一个 x** ---
  # 工具行：外层行缩进 8dp + 展开内容 20dp = 28dp；思考行没有外层 8dp 包着，正文必须直接 28dp。
  # 只算「两段都 ≥1」会把 20dp vs 28dp 的错位放过去（真机第一版就是这样：思考正文比工具输出左移 8dp）。
  local body_r body_t icon_r icon_t row_t start_t
  # 思考行里有多处 padding(start=)：行头 8dp + 正文/「全文」28dp。正文起点 = 该函数里的**最大**那个。
  body_r=$(printf '%s' "$reason" | grep -oE 'padding\(start = [0-9]+\.dp' | grep -oE '[0-9]+' | sort -n | tail -1)
  row_t=$(printf '%s' "$tool" | grep -oE 'padding\(start = [0-9]+\.dp' | head -1 | grep -oE '[0-9]+')
  body_t=$(printf '%s' "$tool" | grep -oE 'padding\(start = [0-9]+\.dp' | sed -n 2p | grep -oE '[0-9]+')
  start_t=$(( ${row_t:-0} + ${body_t:-0} ))
  if [ -n "$body_r" ] && [ "$body_r" -eq "$start_t" ]; then
    pass "B6 思考正文与工具行展开内容同一文字起点（${body_r}dp = ${row_t}dp + ${body_t}dp）"
  else
    fail "B6 思考正文起点『${body_r:-无}dp』≠ 工具行展开内容起点『${start_t}dp（${row_t:-?}+${body_t:-?}）』"
  fi
  # 图标尺寸：取各行第一处 Modifier.size(...)（图标在行内先于箭头）
  icon_r=$(printf '%s' "$reason" | grep -oE 'Modifier\.size\([0-9]+\.dp\)' | head -1)
  icon_t=$(printf '%s' "$tool" | grep -oE 'Modifier\.size\([0-9]+\.dp\)' | head -1)
  if [ -n "$icon_r" ] && [ "$icon_r" = "$icon_t" ]; then
    pass "B7 思考行图标尺寸与工具行一致（$icon_r）"
  else
    fail "B7 思考行图标尺寸『${icon_r:-无}』与工具行『${icon_t:-无}』不一致"
  fi
  # 标签字号/字重：与工具行名称同一个字符串规格
  if printf '%s' "$reason" | grep -q 'fontSize = 12.sp' \
    && printf '%s' "$reason" | grep -q 'fontWeight = FontWeight.Medium'; then
    pass "B8 思考标签 12sp Medium 与工具行名称同规格"
  else
    fail "B8 思考标签不是 12sp Medium（与工具行名称不同规格）"
  fi
}

# ---------- Lane C：已发送附件可查看 ----------
lane_c() {
  echo "--- lane C 已发附件可看 ---"
  need_file "$API" C || return
  if grep -qE 'val attachments: *List<' "$API"; then
    pass "C1 ChatMessage 带附件字段"
  else
    fail "C1 ChatMessage 没有附件字段（发完就看不见）"
  fi
  if grep -q 'attachments' "$SRC/SessionCache.kt"; then
    pass "C2 SessionCache 持久化附件"
  else
    fail "C2 SessionCache 未持久化附件（重进会话又丢了）"
  fi
  if [ -f "$SRC/ImageViewer.kt" ] && grep -q 'FullScreenImage' "$SRC/ImageViewer.kt"; then
    pass "C3 存在全屏图片查看器"
  else
    fail "C3 缺 ImageViewer.kt/FullScreenImage（图片只能看缩略图）"
  fi
  if grep -q 'FullScreenImage' "$UI"; then
    pass "C4 UI 里接入了全屏查看"
  else
    fail "C4 UI 未接入全屏查看"
  fi
  # 文档必须有可点的查看入口（chip / 打开文件），不能只剩一行文本链接
  if grep -qE 'FileChipRow|onOpenFile|openHubFile' "$UI"; then
    pass "C5 文档附件有打开入口"
  else
    fail "C5 文档附件没有打开入口（只有链接文本）"
  fi
  # C6 带附件发送时同一条消息被渲染两遍（乐观气泡 + 服务端 user_message 回显文本不同→去重失效）
  if grep -rqE 'fun (attachmentBodyKey|stripAttachmentTail)' "$SRC"; then
    pass "C6 有附件尾注剥离纯函数"
  else
    fail "C6 缺附件尾注剥离（📎/[附件]）纯函数 ⇒ 回显去重按整串比必失败"
  fi
  if [ -f "$REPO/app/src/test/java/dev/pi/hub/UserEchoMergeTest.kt" ]; then
    pass "C7 回显去重单测存在"
  else
    fail "C7 缺 UserEchoMergeTest.kt（双渲染回归无护栏）"
  fi
  # 去重不得再是「整串相等」这一条（那是双渲染的成因）
  # backlog-p2-r1 lane A1 / N4（父会话裁定 A）：该分支标签已改走 `ProtocolConst.EVENT_USER_MESSAGE`，
  # 这里只把 grep/awk 的锚点从裸字面量同步成常量（意图与判据一字未动）。
  c8_hits=$(awk '/ProtocolConst.EVENT_USER_MESSAGE ->/,/^            }/' "$VM" | grep -c 'attachmentBodyKey' || true)
  if grep -q 'ProtocolConst.EVENT_USER_MESSAGE ->' "$VM" && [ "${c8_hits:-0}" -gt 0 ]; then
    pass "C8 user_message 去重走剥离后的正文键"
  else
    fail "C8 user_message 去重没有走剥离后的正文键（仍是整串相等）"
  fi
  # --- lane C 追加（r13 C）：附件元数据随消息走完整链路（乐观气泡 → 回显升级 → 缓存 → 渲染） ---
  # C9：send() 的乐观气泡必须带附件元数据，且不再拼 📎 文本尾注（那是双渲染的第二个成因）
  # 判据只看**行为**（send 里那条乐观气泡带 `attachments = sentMeta`），不锁代码格式：
  # 调用早就是多行写的，旧的单行正则 `ChatMessage\(key, "user", body, attachments = ` 会永远红（假红）。
  # 注意 `set -o pipefail`：`awk | grep -q` 会因 grep 提前退出把 awk 打成 SIGPIPE(141) ⇒ 假红。
  # 用 `grep -c`（读完整个输入）再比数。
  send_opt_atts=$(awk '/fun send\(/,/^    }$/' "$VM" | grep -c 'attachments = sentMeta,' || true)
  if grep -q 'rememberSentAttachments' "$VM" && [ "${send_opt_atts:-0}" -gt 0 ]; then
    pass "C9 乐观气泡带附件元数据、不再拼 📎 文本"
  else
    fail "C9 乐观气泡还是只带文本（无 attachments）或仍在拼 📎 尾注"
  fi
  # C10：全屏查看器真支持手势（双指缩放 + 平移），不只是弹一张图
  if grep -q 'rememberTransformableState' "$SRC/ImageViewer.kt" && grep -q 'transformable' "$SRC/ImageViewer.kt"; then
    pass "C10 全屏查看器支持缩放/平移手势"
  else
    fail "C10 全屏查看器没有缩放/平移手势（rememberTransformableState/transformable）"
  fi
  # C11：用户气泡真的把已发图片画成缩略图（不是只存了字段不用）
  if grep -q 'UserAttachmentThumb' "$UI"; then
    pass "C11 用户气泡渲染已发图片缩略图"
  else
    fail "C11 用户气泡没渲染缩略图（附件元数据存了但没画）"
  fi
  # C12：历史重载/缓存读回时按正文键把附件贴回（只看是否调用了纯函数）
  if grep -q 'attachUserAttachments' "$VM" && grep -q 'sentAttachments' "$VM"; then
    pass "C12 历史重载按正文键贴回附件"
  else
    fail "C12 历史重载没有贴回附件（切会话/重开后附件又丢）"
  fi
  # C13：文档 chip 的 hub 路径要真回填（上传成功后写进附件元数据）
  if grep -q 'applyHubPaths' "$VM" && grep -q 'hubPath' "$VM"; then
    pass "C13 文档附件回填 hubPath"
  else
    fail "C13 文档附件没有回填 hubPath（chip 点开无处可去）"
  fi
  # C14：回显合并的回归用例够数（≥8 条），别只留一个空文件
  if [ -f "$REPO/app/src/test/java/dev/pi/hub/UserEchoMergeTest.kt" ]; then
    local ncase; ncase=$(grep -c '@Test' "$REPO/app/src/test/java/dev/pi/hub/UserEchoMergeTest.kt")
    if [ "${ncase:-0}" -ge 8 ]; then
      pass "C14 回显合并单测 ≥8 条（$ncase）"
    else
      fail "C14 回显合并单测只有 ${ncase:-0} 条（要求 ≥8）"
    fi
  else
    fail "C14 缺 UserEchoMergeTest.kt"
  fi
}

case "$LANE" in
  A) lane_a ;;
  B) lane_b ;;
  C) lane_c ;;
  all) lane_a; lane_b; lane_c ;;
  *) echo "未知 lane: $LANE"; exit 2 ;;
esac

echo
echo "FAIL=$FAIL SKIP=$SKIP"
[ "$FAIL" -gt 0 ] && exit 1
[ "$SKIP" -gt 0 ] && exit 77
exit 0
