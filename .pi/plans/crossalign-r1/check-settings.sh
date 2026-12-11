#!/usr/bin/env bash
# crossalign-r1 / A1：安卓设置页布局的静态不变量（审计 SETTINGS-AUDIT.md §1.5 落地）。
#
# 用法：
#   bash check-settings.sh              # 真检查（默认文件 app/src/main/java/dev/pi/hub/Settings.kt）
#   bash check-settings.sh --selftest   # 好样本不误红 + 6 个坏样本逐条判红
#   KT=/path/to/Settings.kt bash check-settings.sh
# 退出码：0=PASS / 1=FAIL / 77=SKIP（无 FAIL 但有跳过）
#
# 口径：每条不变量都是「一个可 grep 的谓词」，谓词函数同时被真检查与 --selftest 调用，
# 所以坏样本证明的是**真的这条判据**，不是另写的一份。
set -uo pipefail
SELF_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$SELF_DIR/../../.." && pwd)
KT=${KT:-$REPO/app/src/main/java/dev/pi/hub/Settings.kt}

MODE=run
while [ $# -gt 0 ]; do
  case "$1" in
    --selftest) MODE=selftest; shift ;;
    -h|--help) sed -n '2,10p' "${BASH_SOURCE[0]}"; exit 0 ;;
    *) KT=$1; shift ;;
  esac
done

FAILS=0; SKIPS=0
pass() { echo "PASS $*"; }
fail() { echo "FAIL $*"; FAILS=$((FAILS+1)); }

# 只扫代码：设置页的注释里会引用 `start = 2.dp` / `size(30.dp)` 这类反例，
# 全行注释（`/**`、` *`、`//`）先剔掉，判据就不会被说明文字误伤。
codeof() { grep -vE '^[[:space:]]*(\*|/\*|//|import )' "$1"; }

# grep -c 在 0 命中时仍打印 0（退出码 1），统一走这个包装避免 set -o pipefail 干扰。
cnt() { grep -c -- "$2" "$1" 2>/dev/null || true; }
# 列出所有违规行，供 FAIL 时贴证据。
hits() { grep -nE -- "$2" "$1" 2>/dev/null | head -3 | tr '\n' ' ' || true; }

# ---------- 谓词（真检查与 selftest 共用） ----------
# S1 页边距唯一：`padding(horizontal = …)` 全文件只 1 处，且是骨架的 PageMargin（页面不自加水平内缩）
s1() { [ "$(cnt "$1" 'padding(horizontal = ')" = 1 ] && grep -q 'padding(horizontal = SettingsDimens.PageMargin)' "$1"; }

# S2 无补偿缩进字面量（审计 P1-1 的根因）：2dp/4dp/10dp 缩进 + 硬编码标签列宽 + 30dp 图标按钮
s2() { [ -z "$(hits "$1" 'start = 2\.dp|horizontal = 4\.dp|horizontal = 10\.dp|width\(72\.dp\)|width\(48\.dp\)|size\(30\.dp\)')" ]; }

# S3 输入框唯一：只有 PiTextField 里那 1 处 OutlinedTextField
s3() { [ "$(cnt "$1" 'OutlinedTextField(')" = 1 ]; }

# S4 页面不直写按钮：Button( 只 2 处（主/次按钮封装内），TextButton( 只 2 处（文本/危险封装内）
s4() { [ "$(grep -cE '^\s+Button\(' "$1" || true)" = 2 ] && [ "$(grep -cE '^\s+TextButton\(' "$1" || true)" = 2 ]; }

# S5 统一最小高：可点行/按钮都走 RowMinHeight token，且没有 height(48.dp) 这种各自为政的写法
s5() { [ "$(cnt "$1" 'heightIn(min = SettingsDimens.RowMinHeight)')" -ge 6 ] && [ "$(cnt "$1" 'height(48.dp)')" = 0 ]; }

# S6 危险操作唯一组件：`color = c.danger` 只出现在 DangerTextButton 内，且被 3 处复用
s6() { [ "$(cnt "$1" 'color = c.danger')" = 1 ] && [ "$(cnt "$1" 'DangerTextButton(')" -ge 4 ]; }

# S7 二级页骨架唯一：1 处 verticalScroll；7 个页面都走 SettingsPage（1 定义 + 7 调用）
s7() { [ "$(cnt "$1" 'verticalScroll(')" = 1 ] && [ "$(cnt "$1" 'SettingsPage(')" -ge 8 ]; }

# S8 chip 行唯一：1 处 horizontalScroll；三处 chip 行都走 ChipRow
s8() { [ "$(cnt "$1" 'horizontalScroll(')" = 1 ] && [ "$(cnt "$1" 'ChipRow')" -ge 4 ]; }

# S9 卡片唯一：1dp 描边 + 14dp 圆角只在 PiCard 内，且被两张卡复用（`PiCard {` 无括号，按名字计数）
s9() { [ "$(cnt "$1" 'border(1.dp')" = 1 ] && [ "$(cnt "$1" 'PiCard')" -ge 3 ]; }

# S10 可点整行唯一：1 处手写 clickable（PiClickableRow），导航行与地址行都复用它
s10() { [ "$(cnt "$1" '\.clickable(')" = 1 ] && [ "$(cnt "$1" 'PiClickableRow(')" -ge 3 ]; }

# S11 字号受控：fontSize 字面量 ⊆ {12,13,14,16,17,22}sp（删掉 10/11/15sp 混用）
s11() {
  local v x
  v=$(grep -oE 'fontSize = [0-9]+\.sp' "$1" 2>/dev/null | grep -oE '[0-9]+' | sort -u | tr '\n' ' ')
  [ -n "${v// /}" ] || return 1
  for x in $v; do case "$x" in 12|13|14|16|17|22) ;; *) return 1 ;; esac; done
}

# S12 间距受控：Spacer 的 height/width 一律走 token（禁止 2/6/10/12/14/20dp 散写）
s12() { [ -z "$(hits "$1" 'Spacer\(Modifier\.(height|width)\([0-9]+')" ]; }

# S13 表单行唯一：Settings.kt 不再直调 Ui.kt 的 Field(（那份 label 带 2dp 补偿），只走 PiFieldRow
s13() { [ "$(grep -cE '(^|[^A-Za-z])Field\(' "$1" || true)" = 0 ] && [ "$(cnt "$1" 'PiFieldRow(')" -ge 3 ]; }

# S15 FLAG_SECURE 只留「设备与配对」：地址是「往哪连」不是凭据（vivo 真机：整页被当隐私内容无法截屏，
# 报障/对地址只能靠 uiautomator；只有含 token/deviceId 的那页才进安全窗口）
s15() {
  local line
  line=$(grep -F 'SecureWindow(enabled' "$1" | tr -d '\n')
  [ -n "$line" ] && [[ "$line" == *SETTINGS_SECTION_PAIRING* ]] && [[ "$line" != *SETTINGS_SECTION_ADDRESS* ]]
}

PREDICATES="s1 s2 s3 s4 s5 s6 s7 s8 s9 s10 s11 s12 s13 s15"
DESC_s1="页边距唯一（padding(horizontal) 只 1 处 = SettingsDimens.PageMargin）"
DESC_s2="无补偿缩进字面量（2dp/4dp/10dp、width 48/72dp、size(30.dp) 全为 0）"
DESC_s3="输入框唯一（OutlinedTextField 只 1 处，在 PiTextField 内）"
DESC_s4="页面不直写按钮（Button/TextButton 只在封装内，各 2 处）"
DESC_s5="统一最小高（heightIn(min = RowMinHeight) ≥6 处，height(48.dp) 为 0）"
DESC_s6="危险操作走统一 danger 组件（color = c.danger 只 1 处 + DangerTextButton ≥4）"
DESC_s7="二级页骨架唯一（verticalScroll 1 处，7 个页面都走 SettingsPage）"
DESC_s8="chip 行唯一（horizontalScroll 1 处，ChipRow ≥4 处）"
DESC_s9="卡片唯一（border(1.dp 只 1 处，PiCard ≥3 处）"
DESC_s10="可点整行唯一（.clickable 只 1 处，PiClickableRow ≥3 处）"
DESC_s11="字号受控（fontSize ⊆ 12/13/14/16/17/22sp）"
DESC_s12="间距受控（Spacer height/width 只走 token，无散写字面量）"
DESC_s13="表单行唯一（不直调 Field(，PiFieldRow ≥3 处）"
DESC_s15="FLAG_SECURE 只设「设备与配对」（地址页可真机截图）"

label() { local n=$1; eval "echo \"\$DESC_$n\""; }

# ---------- --selftest：好样本不误红 + 坏样本逐条判红 ----------
if [ "$MODE" = selftest ]; then
  if [ ! -f "$KT" ]; then fail "selftest 缺被测文件 $KT"; exit 1; fi
  tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
  codeof "$KT" > "$tmp/good.kt"
  # 每个坏样本 = 好样本 + 一行违规；先断言这行真的写进去了（避免"空夹具假绿"）
  mutate() { cp "$tmp/good.kt" "$tmp/$1"; printf '%s\n' "$2" >> "$tmp/$1"; grep -qF -- "$2" "$tmp/$1" || fail "selftest 夹具 $1 写入失败"; }
  mutate bad-horizontal.kt '            .padding(horizontal = 4.dp),'
  mutate bad-size30.kt '    IconButton(onClick = {}, modifier = Modifier.size(30.dp)) { Text("x") }'
  mutate bad-font.kt '    Text("x", fontSize = 11.sp)'
  mutate bad-button.kt '    Button(onClick = {}, modifier = Modifier.height(48.dp)) { Text("x") }'
  mutate bad-vscroll.kt '    Column(Modifier.verticalScroll(rememberScrollState())) { }'
  mutate bad-spacer.kt '    Spacer(Modifier.height(10.dp))'
  mutate bad-field.kt '    Field("标签", "", {}, placeholder = "x")'
  mutate bad-secure.kt '    SecureWindow(enabled = section == SETTINGS_SECTION_ADDRESS)'

  for p in $PREDICATES; do
    if "$p" "$tmp/good.kt"; then pass "selftest 好样本不误红（$p $(label "$p")）"; else fail "selftest 好样本误红（$p $(label "$p")）—— 先修真文件再跑 selftest"; fi
  done
  expect_red() {
    if "$2" "$1"; then fail "selftest $3 未判红（$2）"; else pass "selftest $3 判红（$2）"; fi
  }
  expect_red "$tmp/bad-horizontal.kt" s1 "空行缩进改为 horizontal=4.dp"
  expect_red "$tmp/bad-horizontal.kt" s2 "horizontal=4.dp 字面量"
  expect_red "$tmp/bad-size30.kt"  s2 "IconButton size(30.dp)"
  expect_red "$tmp/bad-font.kt"    s11 "fontSize = 11.sp"
  expect_red "$tmp/bad-button.kt"  s4 "页面直写 Button("
  expect_red "$tmp/bad-button.kt"  s5 "height(48.dp) 各自为政"
  expect_red "$tmp/bad-vscroll.kt" s7 "第二处 verticalScroll("
  expect_red "$tmp/bad-spacer.kt"  s12 "Spacer(Modifier.height(10.dp))"
  expect_red "$tmp/bad-field.kt"   s13 "直调 Ui.kt 的 Field("
  expect_red "$tmp/bad-secure.kt"  s15 "地址页又被塞回 FLAG_SECURE"
  echo "[check-settings] selftest 完成（真检查与 selftest 共用谓词）fails=$FAILS"
  [ "$FAILS" -eq 0 ] && exit 0
  exit 1
fi

# ---------- 真检查 ----------
if [ ! -f "$KT" ]; then fail "缺 $KT"; echo "fails=$FAILS skips=$SKIPS"; exit 1; fi
CODE=$(mktemp); trap 'rm -f "$CODE"' EXIT
codeof "$KT" > "$CODE"
echo "[check-settings] $KT（只扫代码，注释已剔除）"
for p in $PREDICATES; do
  if "$p" "$CODE"; then pass "$p $(label "$p")"; else fail "$p $(label "$p")"; fi
done

# 附加正向断言（不存在就 SKIP，不冒充通过）：三条左边缘线的实现都在
LEFTEDGE_NEEDLES="SettingsDimens.PageMargin SettingsDimens.CardPadding SettingsDimens.IconSlot"
miss=""
for n in $LEFTEDGE_NEEDLES; do grep -qF "$n" "$CODE" || miss="$miss $n"; done
if [ -z "$miss" ]; then
  pass "s14 三条左边缘线 token 齐（PageMargin/CardPadding/IconSlot）"
else
  fail "s14 左边缘 token 缺:$miss"
fi

# s15 已并入 PREDICATES（真检查与 selftest 共用）

echo "fails=$FAILS skips=$SKIPS"
[ "$FAILS" -ne 0 ] && exit 1
[ "$SKIPS" -ne 0 ] && exit 77
exit 0
