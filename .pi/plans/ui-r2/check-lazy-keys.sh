#!/usr/bin/env bash
# LazyList key 收口静态检查：Ui.kt 里所有 item(key = ...) / items(..., key = ...) 的 key 表达式
# 都必须带命名空间前缀，否则同一个 LazyColumn 里两个列表出现相同 id 时会抛
# IllegalArgumentException: Key "..." was already used。
# 用法：bash .pi/plans/ui-r2/check-lazy-keys.sh   （路径按脚本自身位置推仓库根）
# 退出码：全部带前缀 → 0；发现裸 it.id 之类无前缀写法 → 1（并打印行号）。
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
UI_KT="$REPO_ROOT/app/src/main/java/dev/pi/hub/Ui.kt"

if [ ! -f "$UI_KT" ]; then
    echo "FAIL: 找不到 $UI_KT" >&2
    exit 1
fi

# 白名单：抽屉工作区头 ws- / 抽屉会话 s- / 抽屉"查看全部" more- / 工作区全量会话页 wsall- mdl-，
# 以及消息列表本身就以 Long message key 作 key 的 it.key。
WHITELIST='ws- s- more- wsall- mdl-'

# 逐行抽出 "key = " 之后的实参：可为 "..." 字面量，也可为 { ... } 形式的 lambda。
key_exprs() {
    awk '
    {
        line = $0
        p = index(line, "key = ")
        if (p == 0) next
        rest = substr(line, p + 6)
        out = ""
        depth = 0
        quoted = 0
        n = length(rest)
        for (i = 1; i <= n; i++) {
            ch = substr(rest, i, 1)
            if (quoted) {
                if (ch == "\"") quoted = 0
                out = out ch
                continue
            }
            if (ch == "\"") { quoted = 1; out = out ch; continue }
            if (ch == "{" || ch == "(") depth++
            else if (ch == "}" || ch == ")") {
                if (depth == 0) break
                depth--
                out = out ch
                if (depth == 0) break
                continue
            }
            else if (ch == "," && depth == 0) break
            out = out ch
        }
        gsub(/^[ \t]+|[ \t]+$/, "", out)
        print NR "\t" out
    }' "$UI_KT"
}

total=0
bad=0
while IFS=$'\t' read -r lineno expr; do
    [ -z "${lineno:-}" ] && continue
    total=$((total + 1))
    # 去掉 lambda 外壳 { } 与首尾空白/引号，得到真正的 key 值表达式。
    inner="$(printf '%s' "$expr" | sed -e 's/^{[[:space:]]*//' -e 's/[[:space:]]*}$//' -e 's/^"//' -e 's/"$//')"
    inner="$(printf '%s' "$inner" | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//')"
    printf 'L%-5s key = %s\n' "$lineno" "$inner"
    ok=0
    for prefix in $WHITELIST; do
        case "$inner" in
            "$prefix"*) ok=1 ;;
        esac
    done
    case "$inner" in
        "it.key") ok=1 ;;
        # ui-r17 T3：抽屉行序列来自纯函数 drawerRows()，每个 DrawerRow.key 自带同一套前缀（见 DrawerRows.kt）。
        "row.key") ok=1 ;;
    esac
    if [ "$ok" -ne 1 ]; then
        printf '  ^ FAIL L%s: key 没有命名空间前缀（允许前缀：%s，或消息列表的 it.key），同 id 撞车会抛 Key was already used\n' \
            "$lineno" "$WHITELIST" >&2
        bad=$((bad + 1))
    fi
done < <(key_exprs)

echo "---"
echo "检查 $UI_KT"
echo "共 $total 处 item/items key，不合规 $bad 处"
if [ "$bad" -ne 0 ]; then
    exit 1
fi
echo "OK：全部 key 均带前缀"
